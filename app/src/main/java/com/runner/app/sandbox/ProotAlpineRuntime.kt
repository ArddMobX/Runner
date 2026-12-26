package com.runner.app.sandbox

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Движок встроенной Linux-песочницы на базе PRoot + Alpine Linux.
 *
 * Нативные бинарники (libproot.so, libproot-loader.so, libtalloc.so, libandroid-shmem.so)
 * поставляются внутри APK в nativeLibraryDir (useLegacyPackaging = true), а легковесный
 * образ alpine-minirootfs (~3.5-4 МБ) скачивается по запросу с проверкой SHA-256 и
 * хранится в приватном каталоге filesDir/sandbox/.
 */
class ProotAlpineRuntime(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : SandboxRuntime {

    override val id: String = "proot-alpine"

    private val lifecycleMutex = Mutex()

    private val nativeLibDir: File
        get() = File(context.applicationInfo.nativeLibraryDir)

    private val sandboxBaseDir: File
        get() = File(context.filesDir, "sandbox")

    private val rootfsDir: File
        get() = File(sandboxBaseDir, "rootfs")

    private val stagingRootfsDir: File
        get() = File(sandboxBaseDir, "rootfs.staging")

    private val hostTmpDir: File
        get() = File(sandboxBaseDir, "tmp")

    private val hostShmDir: File
        get() = File(sandboxBaseDir, "shm")

    private val prootTmpDir: File
        get() = File(sandboxBaseDir, "proot-tmp")

    private val l2sDir: File
        get() = File(sandboxBaseDir, "l2s")

    private val sysdataDir: File
        get() = File(sandboxBaseDir, "sysdata")

    private val downloadsCacheDir: File
        get() = File(context.cacheDir, "sandbox-downloads")

    private val prootBin: File get() = File(nativeLibDir, "libproot.so")
    private val loaderBin: File get() = File(nativeLibDir, "libproot-loader.so")
    private val tallocLib: File get() = File(nativeLibDir, "libtalloc.so")
    private val shmemLib: File get() = File(nativeLibDir, "libandroid-shmem.so")

    override fun inspectStatus(): SandboxStatus {
        val prootExists = prootBin.isFile
        val loaderExists = loaderBin.isFile
        val tallocExists = tallocLib.isFile
        val shmemExists = shmemLib.isFile
        val arch = detectArch()

        val busybox = File(rootfsDir, "bin/busybox")
        val shFile = File(rootfsDir, "bin/sh")
        val releaseFile = File(rootfsDir, "etc/alpine-release")
        val installed = rootfsDir.isDirectory && busybox.isFile && (shFile.exists() || java.nio.file.Files.isSymbolicLink(shFile.toPath()))
        val release = if (releaseFile.isFile) {
            runCatching { releaseFile.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val sizeBytes = if (installed) {
            TarGzExtractor.computeTreeSizeBytes(rootfsDir)
        } else {
            0L
        }

        return SandboxStatus(
            prootAvailable = prootExists,
            loaderAvailable = loaderExists,
            tallocAvailable = tallocExists,
            shmemAvailable = shmemExists,
            arch = arch,
            rootfsInstalled = installed,
            alpineRelease = release,
            rootfsSizeBytes = sizeBytes,
            nativeLibDir = nativeLibDir.absolutePath,
            rootfsDir = rootfsDir.absolutePath
        )
    }

    override suspend fun install(
        onProgress: (SandboxInstallProgress) -> Unit
    ): Result<SandboxStatus> = withContext(Dispatchers.IO) {
        lifecycleMutex.withLock {
            runCatching {
                val preStatus = inspectStatus()
                if (!preStatus.nativeBinariesReady) {
                    throw IOException(
                        "Native PRoot binaries missing in ${nativeLibDir.absolutePath} " +
                            "(proot=${preStatus.prootAvailable}, loader=${preStatus.loaderAvailable}, " +
                            "talloc=${preStatus.tallocAvailable}, shmem=${preStatus.shmemAvailable}, " +
                            "arch=${preStatus.arch})"
                    )
                }
                val arch = preStatus.arch
                    ?: throw IOException("Unsupported device architecture: ${Build.SUPPORTED_ABIS.joinToString()}")
                val spec = AlpineReleaseSpec.forArch(arch)

                downloadsCacheDir.mkdirs()
                val archiveFile = File(downloadsCacheDir, "${spec.fileName}.part")
                if (archiveFile.exists()) {
                    archiveFile.delete()
                }

                try {
                    val actualSha = downloadWithMirrorFallback(spec, archiveFile, onProgress)
                    onProgress(
                        SandboxInstallProgress(
                            phase = SandboxInstallPhase.VERIFYING,
                            bytesDownloaded = archiveFile.length(),
                            totalBytes = spec.expectedSizeBytes
                        )
                    )
                    if (!actualSha.equals(spec.sha256, ignoreCase = true)) {
                        throw IOException(
                            "SHA-256 mismatch for ${spec.fileName}: expected ${spec.sha256}, got $actualSha"
                        )
                    }

                    sandboxBaseDir.mkdirs()
                    TarGzExtractor.deleteTreeSafely(stagingRootfsDir)
                    stagingRootfsDir.mkdirs()

                    onProgress(
                        SandboxInstallProgress(
                            phase = SandboxInstallPhase.EXTRACTING,
                            entriesExtracted = 0
                        )
                    )
                    TarGzExtractor.extract(archiveFile, stagingRootfsDir) { count ->
                        if (count == 1 || count % 25 == 0) {
                            onProgress(
                                SandboxInstallProgress(
                                    phase = SandboxInstallPhase.EXTRACTING,
                                    entriesExtracted = count
                                )
                            )
                        }
                    }

                    onProgress(SandboxInstallProgress(phase = SandboxInstallPhase.CONFIGURING))
                    configureInitialRootfs(stagingRootfsDir)

                    // Атомарная замена: старый rootfs удаляется только после полной распаковки нового.
                    TarGzExtractor.deleteTreeSafely(rootfsDir)
                    if (!stagingRootfsDir.renameTo(rootfsDir)) {
                        throw IOException("Failed to move staging rootfs into ${rootfsDir.absolutePath}")
                    }
                    ensureHostSupportDirs()
                    writeResolvConf(rootfsDir)
                    ensureFakeProcStubs()

                    inspectStatus()
                } finally {
                    archiveFile.delete()
                    if (stagingRootfsDir.exists()) {
                        TarGzExtractor.deleteTreeSafely(stagingRootfsDir)
                    }
                }
            }
        }
    }

    override suspend fun uninstall(): Result<Unit> = withContext(Dispatchers.IO) {
        lifecycleMutex.withLock {
            runCatching {
                TarGzExtractor.deleteTreeSafely(sandboxBaseDir)
                TarGzExtractor.deleteTreeSafely(downloadsCacheDir)
            }
        }
    }

    override suspend fun exec(request: SandboxExecRequest): SandboxExecResult =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val status = inspectStatus()
            if (!status.nativeBinariesReady) {
                return@withContext SandboxExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    durationMs = System.currentTimeMillis() - startMs,
                    errorMessage = "PRoot native binaries are not available for this device"
                )
            }
            if (!status.rootfsInstalled) {
                return@withContext SandboxExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    durationMs = System.currentTimeMillis() - startMs,
                    errorMessage = "Alpine Linux rootfs is not installed"
                )
            }

            ensureHostSupportDirs()
            writeResolvConf(rootfsDir)
            val fakeProcBindings = collectNeededFakeProcBindings()

            val launchConfig = ProotLaunchConfig(
                prootBinary = prootBin,
                loaderBinary = loaderBin,
                nativeLibDir = nativeLibDir,
                rootfsDir = rootfsDir,
                hostTmpDir = hostTmpDir,
                hostShmDir = hostShmDir,
                prootTmpDir = prootTmpDir,
                l2sDir = l2sDir,
                request = request,
                fakeProcBindings = fakeProcBindings,
                bindDevUrandomAsRandom = File("/dev/urandom").exists(),
                bindProcSelfFd = File("/proc/self/fd").exists()
            )

            val argv = ProotCommandBuilder.buildArgv(launchConfig)
            val pb = ProcessBuilder(argv)
            pb.directory(rootfsDir)
            val hostEnv = ProotCommandBuilder.buildHostEnv(launchConfig, pb.environment())
            pb.environment().clear()
            pb.environment().putAll(hostEnv)

            val process = try {
                pb.start()
            } catch (e: Exception) {
                return@withContext SandboxExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = e.message.orEmpty(),
                    durationMs = System.currentTimeMillis() - startMs,
                    errorMessage = "Failed to start PRoot: ${e.javaClass.simpleName}: ${e.message}"
                )
            }

            try {
                // Закрываем stdin, чтобы команды не зависали в ожидании ввода.
                runCatching { process.outputStream.close() }

                val maxBytes = request.maxOutputBytes.coerceIn(4 * 1024, 512 * 1024)
                val timeoutSec = request.timeoutSeconds.coerceIn(3, 300)

                val (stdoutPair, stderrPair, timedOut, exitCode) = coroutineScope {
                    val outDeferred = async(Dispatchers.IO) {
                        readBounded(process.inputStream, maxBytes)
                    }
                    val errDeferred = async(Dispatchers.IO) {
                        readBounded(process.errorStream, maxBytes)
                    }

                    val finished = try {
                        process.waitFor(timeoutSec.toLong(), TimeUnit.SECONDS)
                    } catch (e: InterruptedException) {
                        process.destroyForcibly()
                        throw CancellationException("Sandbox command interrupted")
                    }

                    if (!finished) {
                        process.destroyForcibly()
                        runCatching { process.waitFor(2, TimeUnit.SECONDS) }
                    }
                    val code = if (finished) process.exitValue() else -1
                    val outRes = outDeferred.await()
                    val errRes = errDeferred.await()
                    QuadResult(outRes, errRes, !finished, code)
                }

                SandboxExecResult(
                    exitCode = exitCode,
                    stdout = stdoutPair.first,
                    stderr = stderrPair.first,
                    durationMs = System.currentTimeMillis() - startMs,
                    timedOut = timedOut,
                    truncated = stdoutPair.second || stderrPair.second,
                    errorMessage = if (timedOut) "Command timed out after ${timeoutSec}s" else null
                )
            } catch (ce: CancellationException) {
                process.destroyForcibly()
                throw ce
            } catch (e: Exception) {
                process.destroyForcibly()
                SandboxExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = e.message.orEmpty(),
                    durationMs = System.currentTimeMillis() - startMs,
                    errorMessage = "${e.javaClass.simpleName}: ${e.message}"
                )
            } finally {
                if (process.isAlive) {
                    process.destroyForcibly()
                }
            }
        }

    override suspend fun runSelfTest(disableSeccomp: Boolean): SandboxSelfTestReport =
        withContext(Dispatchers.IO) {
            val totalStart = System.currentTimeMillis()
            val status = inspectStatus()
            val androidInfo = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
                "${Build.MANUFACTURER} ${Build.MODEL}"
            val archLabel = status.arch?.let { "${it.androidAbi} / ${it.alpineArch}" }
                ?: Build.SUPPORTED_ABIS.joinToString(",")

            val log = StringBuilder()
            log.appendLine("Runner Linux Sandbox Self-Test (Stage 0)")
            log.appendLine("Device: $androidInfo")
            log.appendLine("Arch: $archLabel")
            log.appendLine("Alpine: ${status.alpineRelease ?: "not installed"}")
            log.appendLine("Native lib dir: ${status.nativeLibDir}")
            log.appendLine("Binaries: proot=${status.prootAvailable}, loader=${status.loaderAvailable}, talloc=${status.tallocAvailable}, shmem=${status.shmemAvailable}")
            log.appendLine("Initial seccomp mode: ${if (disableSeccomp) "disabled (PROOT_NO_SECCOMP=1)" else "enabled (default)"}")
            log.appendLine()

            if (!status.isReady) {
                val msg = if (!status.nativeBinariesReady) {
                    "Native PRoot binaries missing"
                } else {
                    "Alpine rootfs is not installed"
                }
                log.appendLine("[FAIL] Preflight: $msg")
                return@withContext SandboxSelfTestReport(
                    passed = false,
                    usedSeccompFallback = false,
                    arch = archLabel,
                    alpineRelease = status.alpineRelease,
                    androidVersion = androidInfo,
                    totalDurationMs = System.currentTimeMillis() - totalStart,
                    steps = listOf(
                        SandboxSelfTestStep(
                            id = "preflight",
                            titleRu = "Проверка готовности",
                            titleEn = "Preflight check",
                            passed = false,
                            detail = msg,
                            durationMs = 0L
                        )
                    ),
                    rawLog = log.toString().trim()
                )
            }

            var effectiveNoSeccomp = disableSeccomp
            var usedSeccompFallback = false
            val steps = mutableListOf<SandboxSelfTestStep>()

            // Шаг 1: базовый запуск PRoot + Alpine (uname, id, /etc/alpine-release).
            val bootCmd = "echo ALPINE=\$(cat /etc/alpine-release) && echo UNAME=\$(uname -srm) && echo ID=\$(id -u):\$(id -g)"
            var bootRes = exec(
                SandboxExecRequest(
                    command = bootCmd,
                    timeoutSeconds = 20,
                    disableSeccomp = effectiveNoSeccomp
                )
            )
            if (!effectiveNoSeccomp && ProotCommandBuilder.looksLikeSeccompFailure(bootRes)) {
                log.appendLine("[WARN] Step 1 failed with possible seccomp issue (exit=${bootRes.exitCode}), retrying with PROOT_NO_SECCOMP=1...")
                val retryRes = exec(
                    SandboxExecRequest(
                        command = bootCmd,
                        timeoutSeconds = 20,
                        disableSeccomp = true
                    )
                )
                if (retryRes.isSuccess) {
                    effectiveNoSeccomp = true
                    usedSeccompFallback = true
                    bootRes = retryRes
                }
            }
            val bootPassed = bootRes.isSuccess &&
                bootRes.stdout.contains("ALPINE=") &&
                bootRes.stdout.contains("ID=0:0")
            steps.add(
                SandboxSelfTestStep(
                    id = "boot",
                    titleRu = "Запуск PRoot и Alpine",
                    titleEn = "PRoot + Alpine boot",
                    passed = bootPassed,
                    detail = formatStepDetail(bootRes),
                    durationMs = bootRes.durationMs
                )
            )
            appendStepLog(log, "1. PRoot + Alpine boot", bootRes, bootPassed)

            // Если базовый запуск не сработал, остальные шаги бессмысленны.
            if (!bootPassed) {
                return@withContext SandboxSelfTestReport(
                    passed = false,
                    usedSeccompFallback = usedSeccompFallback,
                    arch = archLabel,
                    alpineRelease = status.alpineRelease,
                    androidVersion = androidInfo,
                    totalDurationMs = System.currentTimeMillis() - totalStart,
                    steps = steps,
                    rawLog = log.toString().trim()
                )
            }

            // Шаг 2: чтение, запись, chmod +x и запуск скрипта в /tmp.
            val fsCmd = """
                set -e
                f=/tmp/runner_selftest.sh
                printf '#!/bin/sh\necho RUNNER_FS_OK\n' > "${'$'}f"
                chmod +x "${'$'}f"
                "${'$'}f"
                rm -f "${'$'}f"
            """.trimIndent()
            val fsRes = exec(
                SandboxExecRequest(
                    command = fsCmd,
                    timeoutSeconds = 15,
                    disableSeccomp = effectiveNoSeccomp
                )
            )
            val fsPassed = fsRes.isSuccess && fsRes.stdout.contains("RUNNER_FS_OK")
            steps.add(
                SandboxSelfTestStep(
                    id = "fs",
                    titleRu = "Файлы и запуск скрипта в /tmp",
                    titleEn = "File R/W & script exec in /tmp",
                    passed = fsPassed,
                    detail = formatStepDetail(fsRes),
                    durationMs = fsRes.durationMs
                )
            )
            appendStepLog(log, "2. File R/W & exec", fsRes, fsPassed)

            // Шаг 3: проверка эмуляции hardlink (--link2symlink), критичной для apk/pip/git.
            val linkCmd = """
                set -e
                rm -f /tmp/l2s_a /tmp/l2s_b
                echo LINK_OK > /tmp/l2s_a
                ln /tmp/l2s_a /tmp/l2s_b
                cat /tmp/l2s_b
                rm -f /tmp/l2s_a /tmp/l2s_b
            """.trimIndent()
            val linkRes = exec(
                SandboxExecRequest(
                    command = linkCmd,
                    timeoutSeconds = 15,
                    disableSeccomp = effectiveNoSeccomp
                )
            )
            val linkPassed = linkRes.isSuccess && linkRes.stdout.contains("LINK_OK")
            steps.add(
                SandboxSelfTestStep(
                    id = "link2symlink",
                    titleRu = "Эмуляция hardlink (--link2symlink)",
                    titleEn = "Hardlink emulation (--link2symlink)",
                    passed = linkPassed,
                    detail = formatStepDetail(linkRes),
                    durationMs = linkRes.durationMs
                )
            )
            appendStepLog(log, "3. Hardlink emulation", linkRes, linkPassed)

            // Шаг 4: проверка изоляции окружения (Android LD_PRELOAD / PROOT_* не утекли).
            val envCmd = "env | grep -E '^(LD_PRELOAD|LD_LIBRARY_PATH|PROOT_|ANDROID_ROOT)=' || echo ENV_CLEAN"
            val envRes = exec(
                SandboxExecRequest(
                    command = envCmd,
                    timeoutSeconds = 15,
                    disableSeccomp = effectiveNoSeccomp
                )
            )
            val envPassed = envRes.isSuccess && envRes.stdout.contains("ENV_CLEAN")
            steps.add(
                SandboxSelfTestStep(
                    id = "env",
                    titleRu = "Изоляция окружения",
                    titleEn = "Guest env isolation",
                    passed = envPassed,
                    detail = formatStepDetail(envRes),
                    durationMs = envRes.durationMs
                )
            )
            appendStepLog(log, "4. Env isolation", envRes, envPassed)

            // Шаг 5: DNS, TLS и apk update (реальная сетевая проверка менеджера пакетов Alpine).
            val apkCmd = "apk --version && apk update"
            val apkRes = exec(
                SandboxExecRequest(
                    command = apkCmd,
                    timeoutSeconds = 40,
                    disableSeccomp = effectiveNoSeccomp
                )
            )
            val apkPassed = apkRes.isSuccess && apkRes.stdout.contains("apk-tools")
            steps.add(
                SandboxSelfTestStep(
                    id = "apk_net",
                    titleRu = "Сеть, DNS и apk update",
                    titleEn = "Network, DNS & apk update",
                    passed = apkPassed,
                    detail = formatStepDetail(apkRes),
                    durationMs = apkRes.durationMs
                )
            )
            appendStepLog(log, "5. Network, DNS & apk update", apkRes, apkPassed)

            val allPassed = steps.all { it.passed }
            log.appendLine("Result: ${if (allPassed) "ALL PASSED" else "FAILED"} (seccomp_fallback=$usedSeccompFallback)")

            SandboxSelfTestReport(
                passed = allPassed,
                usedSeccompFallback = usedSeccompFallback,
                arch = archLabel,
                alpineRelease = status.alpineRelease,
                androidVersion = androidInfo,
                totalDurationMs = System.currentTimeMillis() - totalStart,
                steps = steps,
                rawLog = log.toString().trim()
            )
        }

    private fun detectArch(): SandboxArch? {
        if (prootBin.isFile) {
            val elfHeader = runCatching {
                FileInputStream(prootBin).use { fis ->
                    val buf = ByteArray(20)
                    val n = fis.read(buf)
                    if (n == 20) buf else null
                }
            }.getOrNull()
            if (elfHeader != null) {
                SandboxArch.detectFromElfHeader(elfHeader)?.let { return it }
            }
        }
        for (abi in Build.SUPPORTED_ABIS) {
            SandboxArch.fromAndroidAbi(abi)?.let { return it }
        }
        return null
    }

    private suspend fun downloadWithMirrorFallback(
        spec: AlpineReleaseSpec,
        targetFile: File,
        onProgress: (SandboxInstallProgress) -> Unit
    ): String {
        var lastError: Exception? = null
        for (url in spec.mirrorUrls) {
            try {
                return downloadFileWithSha256(url, spec.expectedSizeBytes, targetFile, onProgress)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
                targetFile.delete()
            }
        }
        throw IOException(
            "Failed to download ${spec.fileName} from all mirrors: ${lastError?.message}",
            lastError
        )
    }

    private suspend fun downloadFileWithSha256(
        url: String,
        fallbackTotalBytes: Long,
        targetFile: File,
        onProgress: (SandboxInstallProgress) -> Unit
    ): String = coroutineScope {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Runner-Android-Sandbox/1.0")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} downloading $url")
            }
            val body = response.body ?: throw IOException("Empty response body for $url")
            val contentLength = body.contentLength().takeIf { it > 0L } ?: fallbackTotalBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastReported = 0L

            onProgress(
                SandboxInstallProgress(
                    phase = SandboxInstallPhase.DOWNLOADING,
                    bytesDownloaded = 0L,
                    totalBytes = contentLength
                )
            )

            body.byteStream().use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        if (!isActive) throw CancellationException("Download cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        downloaded += n
                        if (downloaded - lastReported >= 64 * 1024L || downloaded == contentLength) {
                            lastReported = downloaded
                            onProgress(
                                SandboxInstallProgress(
                                    phase = SandboxInstallPhase.DOWNLOADING,
                                    bytesDownloaded = downloaded,
                                    totalBytes = contentLength
                                )
                            )
                        }
                    }
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    private fun configureInitialRootfs(rootDir: File) {
        File(rootDir, "root").mkdirs()
        File(rootDir, "tmp").mkdirs()
        File(rootDir, "workspace").mkdirs()
        File(rootDir, "etc").mkdirs()

        val hostsFile = File(rootDir, "etc/hosts")
        if (!hostsFile.exists() || hostsFile.length() == 0L) {
            hostsFile.writeText(
                "127.0.0.1 localhost runner-sandbox\n::1 localhost ip6-localhost ip6-loopback\n"
            )
        }
        writeResolvConf(rootDir)
    }

    private fun ensureHostSupportDirs() {
        sandboxBaseDir.mkdirs()
        hostTmpDir.mkdirs()
        hostShmDir.mkdirs()
        prootTmpDir.mkdirs()
        l2sDir.mkdirs()
        sysdataDir.mkdirs()
    }

    private fun writeResolvConf(rootDir: File) {
        val dnsServers = collectSystemDnsServers()
        val lines = buildString {
            appendLine("# Generated by Runner Linux Sandbox")
            for (ip in dnsServers) {
                appendLine("nameserver $ip")
            }
        }
        val etcDir = File(rootDir, "etc")
        if (!etcDir.exists()) etcDir.mkdirs()
        val resolv = File(etcDir, "resolv.conf")
        val existing = runCatching { if (resolv.isFile) resolv.readText() else null }.getOrNull()
        if (existing != lines) {
            runCatching { resolv.writeText(lines) }
        }
    }

    private fun collectSystemDnsServers(): List<String> {
        val result = LinkedHashSet<String>()
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val linkProps = if (network != null) cm.getLinkProperties(network) else null
            linkProps?.dnsServers?.forEach { addr ->
                val host = addr.hostAddress?.substringBefore('%')
                if (!host.isNullOrBlank() && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                    result.add(host)
                }
            }
        } catch (_: Exception) {
            // Резервные публичные DNS добавим ниже.
        }
        // Всегда держим надежные публичные DNS в резерве.
        result.add("1.1.1.1")
        result.add("8.8.8.8")
        return result.take(4)
    }

    private fun ensureFakeProcStubs() {
        sysdataDir.mkdirs()
        writeStubIfMissing(
            File(sysdataDir, "loadavg"),
            "0.12 0.08 0.04 1/128 512\n"
        )
        writeStubIfMissing(
            File(sysdataDir, "uptime"),
            "1200.00 2400.00\n"
        )
        writeStubIfMissing(
            File(sysdataDir, "version"),
            "Linux version 6.6.0-runner-sandbox (runner@android) #1 SMP PREEMPT\n"
        )
        writeStubIfMissing(
            File(sysdataDir, "vmstat"),
            "nr_free_pages 65536\nnr_inactive_anon 1024\nnr_active_anon 4096\n"
        )
        writeStubIfMissing(
            File(sysdataDir, "stat"),
            buildString {
                appendLine("cpu  1000 10 500 50000 50 0 10 0 0 0")
                val cpus = Runtime.getRuntime().availableProcessors().coerceIn(1, 16)
                for (i in 0 until cpus) {
                    appendLine("cpu$i 120 1 60 6200 6 0 1 0 0 0")
                }
                appendLine("intr 10000")
                appendLine("ctxt 50000")
                appendLine("btime 1700000000")
                appendLine("processes 500")
                appendLine("procs_running 1")
                appendLine("procs_blocked 0")
            }
        )
    }

    private fun collectNeededFakeProcBindings(): List<Pair<File, String>> {
        ensureFakeProcStubs()
        val candidates = listOf("loadavg", "uptime", "version", "vmstat", "stat")
        val binds = mutableListOf<Pair<File, String>>()
        for (name in candidates) {
            val hostProc = File("/proc/$name")
            val readable = try {
                hostProc.isFile && hostProc.canRead() && FileInputStream(hostProc).use { it.read() >= 0 }
            } catch (_: Exception) {
                false
            }
            if (!readable) {
                val stub = File(sysdataDir, name)
                if (stub.isFile) {
                    binds.add(stub to "/proc/$name")
                }
            }
        }
        return binds
    }

    private fun writeStubIfMissing(file: File, content: String) {
        if (!file.isFile || file.length() == 0L) {
            runCatching { file.writeText(content) }
        }
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): Pair<String, Boolean> {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        var truncated = false
        try {
            stream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (total < maxBytes) {
                        val toWrite = minOf(n, maxBytes - total)
                        out.write(buf, 0, toWrite)
                        total += toWrite
                        if (toWrite < n) truncated = true
                    } else {
                        truncated = true
                    }
                }
            }
        } catch (_: Exception) {
            // Поток закрыт при остановке процесса
        }
        return out.toString(Charsets.UTF_8.name()) to truncated
    }

    private fun formatStepDetail(result: SandboxExecResult): String {
        val body = buildString {
            if (result.stdout.isNotBlank()) append(result.stdout.trim())
            if (result.stderr.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(result.stderr.trim())
            }
            if (!result.errorMessage.isNullOrBlank()) {
                if (isNotEmpty()) append("\n")
                append(result.errorMessage)
            }
        }.trim()
        val summary = if (body.isEmpty()) "exit=${result.exitCode}" else body
        return if (summary.length > 260) summary.take(260) + "..." else summary
    }

    private fun appendStepLog(
        log: StringBuilder,
        title: String,
        result: SandboxExecResult,
        passed: Boolean
    ) {
        log.appendLine("[${if (passed) "OK" else "FAIL"}] $title (exit=${result.exitCode}, ${result.durationMs} ms)")
        if (result.stdout.isNotBlank()) {
            log.appendLine("  stdout: ${result.stdout.trim().replace("\n", " | ").take(400)}")
        }
        if (result.stderr.isNotBlank()) {
            log.appendLine("  stderr: ${result.stderr.trim().replace("\n", " | ").take(400)}")
        }
        if (!result.errorMessage.isNullOrBlank()) {
            log.appendLine("  error: ${result.errorMessage}")
        }
    }

    private data class QuadResult(
        val stdout: Pair<String, Boolean>,
        val stderr: Pair<String, Boolean>,
        val timedOut: Boolean,
        val exitCode: Int
    )

    companion object {
        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
