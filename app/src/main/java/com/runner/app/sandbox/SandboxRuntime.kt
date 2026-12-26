package com.runner.app.sandbox

import java.io.File

/**
 * Архитектура Linux-песочницы, сопоставленная с ABI Android и архивами Alpine Linux.
 */
enum class SandboxArch(
    val alpineArch: String,
    val androidAbi: String,
    val elfMachine: Int
) {
    AARCH64(alpineArch = "aarch64", androidAbi = "arm64-v8a", elfMachine = 0x00B7),
    X86_64(alpineArch = "x86_64", androidAbi = "x86_64", elfMachine = 0x003E),
    ARMV7(alpineArch = "armv7", androidAbi = "armeabi-v7a", elfMachine = 0x0028);

    companion object {
        /**
         * Определяет архитектуру по первым 20 байтам заголовка ELF (поле e_machine).
         * Это гарантирует совпадение архитектуры скачиваемого rootfs с тем libproot.so,
         * который Android фактически распаковал в nativeLibraryDir.
         */
        fun detectFromElfHeader(header: ByteArray): SandboxArch? {
            if (header.size < 20) return null
            if (header[0] != 0x7F.toByte() ||
                header[1] != 'E'.code.toByte() ||
                header[2] != 'L'.code.toByte() ||
                header[3] != 'F'.code.toByte()
            ) {
                return null
            }
            // Поддерживаем только little-endian (EI_DATA == 1).
            if (header[5] != 1.toByte()) return null
            val machine = (header[18].toInt() and 0xFF) or ((header[19].toInt() and 0xFF) shl 8)
            return values().firstOrNull { it.elfMachine == machine }
        }

        fun fromAndroidAbi(abi: String): SandboxArch? = when (abi.lowercase()) {
            "arm64-v8a", "aarch64" -> AARCH64
            "x86_64" -> X86_64
            "armeabi-v7a", "armeabi", "armv7" -> ARMV7
            else -> null
        }
    }
}

/**
 * Зафиксированный релиз alpine-minirootfs с проверенными контрольными суммами SHA-256.
 */
data class AlpineReleaseSpec(
    val version: String,
    val branch: String,
    val arch: SandboxArch,
    val fileName: String,
    val expectedSizeBytes: Long,
    val sha256: String,
    val mirrorUrls: List<String>
) {
    companion object {
        const val ALPINE_VERSION = "3.25.1"
        const val ALPINE_BRANCH = "v3.25"

        fun forArch(arch: SandboxArch): AlpineReleaseSpec {
            val fileName = "alpine-minirootfs-$ALPINE_VERSION-${arch.alpineArch}.tar.gz"
            val mirrors = listOf(
                "https://dl-cdn.alpinelinux.org/alpine/$ALPINE_BRANCH/releases/${arch.alpineArch}/$fileName",
                "https://uk.alpinelinux.org/alpine/$ALPINE_BRANCH/releases/${arch.alpineArch}/$fileName"
            )
            return when (arch) {
                SandboxArch.AARCH64 -> AlpineReleaseSpec(
                    version = ALPINE_VERSION,
                    branch = ALPINE_BRANCH,
                    arch = arch,
                    fileName = fileName,
                    expectedSizeBytes = 4_048_131L,
                    sha256 = "ec3045bc27d4fdb0a6f4405f7f8a71058477832225c03f853f062e949d442964",
                    mirrorUrls = mirrors
                )
                SandboxArch.X86_64 -> AlpineReleaseSpec(
                    version = ALPINE_VERSION,
                    branch = ALPINE_BRANCH,
                    arch = arch,
                    fileName = fileName,
                    expectedSizeBytes = 3_722_961L,
                    sha256 = "b1382140c8e6c1b83d2aa7a1e2f1ea96d049110e9e75f79ea64af63ec0fa5a53",
                    mirrorUrls = mirrors
                )
                SandboxArch.ARMV7 -> AlpineReleaseSpec(
                    version = ALPINE_VERSION,
                    branch = ALPINE_BRANCH,
                    arch = arch,
                    fileName = fileName,
                    expectedSizeBytes = 3_198_979L,
                    sha256 = "8613f913a130001b88e2477f6c032da5c170eb7854aff9a5f3e25c6225235469",
                    mirrorUrls = mirrors
                )
            }
        }
    }
}

data class SandboxExecRequest(
    val command: String,
    val workingDir: String = "/root",
    val timeoutSeconds: Int = 30,
    val extraEnv: Map<String, String> = emptyMap(),
    val extraBinds: List<Pair<File, String>> = emptyList(),
    val maxOutputBytes: Int = 64 * 1024,
    val disableSeccomp: Boolean = false
)

data class SandboxExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val timedOut: Boolean = false,
    val truncated: Boolean = false,
    val errorMessage: String? = null
) {
    val isSuccess: Boolean
        get() = exitCode == 0 && !timedOut && errorMessage == null
}

data class SandboxStatus(
    val prootAvailable: Boolean,
    val loaderAvailable: Boolean,
    val tallocAvailable: Boolean,
    val shmemAvailable: Boolean,
    val arch: SandboxArch?,
    val rootfsInstalled: Boolean,
    val alpineRelease: String?,
    val rootfsSizeBytes: Long,
    val nativeLibDir: String,
    val rootfsDir: String
) {
    val nativeBinariesReady: Boolean
        get() = prootAvailable && loaderAvailable && tallocAvailable && shmemAvailable && arch != null

    val isReady: Boolean
        get() = nativeBinariesReady && rootfsInstalled
}

enum class SandboxInstallPhase {
    DOWNLOADING,
    VERIFYING,
    EXTRACTING,
    CONFIGURING
}

data class SandboxInstallProgress(
    val phase: SandboxInstallPhase,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val entriesExtracted: Int = 0
) {
    val fraction: Float?
        get() = if (phase == SandboxInstallPhase.DOWNLOADING && totalBytes > 0L) {
            (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

data class SandboxSelfTestStep(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val passed: Boolean,
    val detail: String,
    val durationMs: Long
)

data class SandboxSelfTestReport(
    val passed: Boolean,
    val usedSeccompFallback: Boolean,
    val arch: String,
    val alpineRelease: String?,
    val androidVersion: String,
    val totalDurationMs: Long,
    val steps: List<SandboxSelfTestStep>,
    val rawLog: String
)

/**
 * Общий контракт движка Linux-песочницы.
 * Позволяет подключать PRoot+Alpine, Termux или удаленный бэкенд под единым API.
 */
interface SandboxRuntime {
    val id: String

    fun inspectStatus(): SandboxStatus

    suspend fun install(
        onProgress: (SandboxInstallProgress) -> Unit = {}
    ): Result<SandboxStatus>

    suspend fun exec(request: SandboxExecRequest): SandboxExecResult

    suspend fun uninstall(): Result<Unit>

    suspend fun runSelfTest(disableSeccomp: Boolean = false): SandboxSelfTestReport
}
