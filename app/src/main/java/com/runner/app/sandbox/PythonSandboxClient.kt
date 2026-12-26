package com.runner.app.sandbox

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Process
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Клиент изолированной Python-песочницы для главного процесса Runner.
 *
 * Управляет жизненным циклом [SandboxWorkerService] в процессе `:sandbox`:
 * - лениво поднимает сервис при первом обращении;
 * - гарантирует жесткий таймаут через `Process.killProcess(workerPid)`, даже если
 *   Python-код ушел в бесконечный цикл;
 * - автоматически отслеживает новые файлы в `/workspace/output/`.
 */
class PythonSandboxClient(
    context: Context
) {
    private val appContext = context.applicationContext
    val workspaceManager = SandboxWorkspaceManager(appContext)

    private val execMutex = Mutex()
    private val connectionLock = Any()

    @Volatile
    private var worker: ISandboxWorker? = null

    @Volatile
    private var workerPid: Int = -1

    @Volatile
    private var activeConnection: ServiceConnection? = null

    @Volatile
    private var pendingBind: CompletableDeferred<ISandboxWorker>? = null

    @Volatile
    private var isExecuting: Boolean = false

    suspend fun inspectStatus(): PythonSandboxStatus = withContext(Dispatchers.IO) {
        val mainPid = Process.myPid()
        val sessions = workspaceManager.listSessionIds()
        val storageBytes = workspaceManager.totalStorageBytes()

        execMutex.withLock {
            try {
                val (svc, pid) = ensureConnected()
                val raw = withTimeout(BIND_TIMEOUT_MS) {
                    svc.runtimeInfoJson
                }
                val json = JSONObject(raw)
                val err = json.optString("error", "").takeIf { it.isNotBlank() }
                if (err != null) {
                    return@withLock PythonSandboxStatus(
                        ready = false,
                        pythonVersion = "",
                        implementation = "",
                        machine = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
                        mainPid = mainPid,
                        workerPid = pid,
                        packages = emptyList(),
                        workspaceCount = sessions.size,
                        totalWorkspaceBytes = storageBytes,
                        errorMessage = err
                    )
                }

                val packages = parseLibraries(json.optJSONArray("packages"))
                PythonSandboxStatus(
                    ready = true,
                    pythonVersion = json.optString("pythonVersion", "3.12"),
                    implementation = json.optString("implementation", "CPython"),
                    machine = json.optString("machine", Build.SUPPORTED_ABIS.firstOrNull().orEmpty()),
                    mainPid = mainPid,
                    workerPid = json.optInt("pid", pid),
                    packages = packages,
                    workspaceCount = sessions.size,
                    totalWorkspaceBytes = storageBytes
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                PythonSandboxStatus(
                    ready = false,
                    pythonVersion = "",
                    implementation = "",
                    machine = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
                    mainPid = mainPid,
                    workerPid = -1,
                    packages = emptyList(),
                    workspaceCount = sessions.size,
                    totalWorkspaceBytes = storageBytes,
                    errorMessage = "${e.javaClass.simpleName}: ${e.message}"
                )
            }
        }
    }

    suspend fun execute(request: PythonExecRequest): PythonExecResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val timeoutSec = request.timeoutSeconds.coerceIn(
            PythonExecRequest.MIN_TIMEOUT_SECONDS,
            PythonExecRequest.MAX_TIMEOUT_SECONDS
        )
        val workspace = workspaceManager.workspaceForSession(request.sessionId)
        val beforeOutput = workspaceManager.snapshotOutput(workspace)

        val payloadJson = JSONObject().apply {
            put("code", request.code)
            put("workspaceDir", workspace.rootDir.absolutePath)
            put("inputDir", workspace.inputDir.absolutePath)
            put("workDir", workspace.workDir.absolutePath)
            put("outputDir", workspace.outputDir.absolutePath)
            put("tmpDir", workspace.tmpDir.absolutePath)
            put("maxOutputChars", request.maxOutputChars.coerceIn(4096, 256 * 1024))
            if (request.extraEnv.isNotEmpty()) {
                val envObj = JSONObject()
                request.extraEnv.forEach { (k, v) -> envObj.put(k, v) }
                put("env", envObj)
            }
        }.toString()

        execMutex.withLock {
            val (svc, pid) = try {
                ensureConnected()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                return@withLock PythonExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    durationMs = System.currentTimeMillis() - startMs,
                    errorMessage = "Failed to connect to :sandbox process: ${e.message}"
                )
            }

            isExecuting = true
            try {
                val rawResponse = coroutineScope {
                    val callDeferred = async(Dispatchers.IO) {
                        svc.executeJson(payloadJson)
                    }
                    try {
                        withTimeout(timeoutSec * 1000L) {
                            callDeferred.await()
                        }
                    } catch (_: TimeoutCancellationException) {
                        killAndResetWorker(pid)
                        runCatching { withTimeoutOrNull(1500L) { callDeferred.await() } }
                        return@coroutineScope null
                    } catch (ce: CancellationException) {
                        killAndResetWorker(pid)
                        throw ce
                    }
                }

                if (rawResponse == null) {
                    val artifacts = workspaceManager.diffOutput(workspace, beforeOutput)
                    return@withLock PythonExecResult(
                        exitCode = -1,
                        stdout = "",
                        stderr = "",
                        durationMs = System.currentTimeMillis() - startMs,
                        timedOut = true,
                        workerRestarted = true,
                        errorMessage = "Python execution timed out after ${timeoutSec}s (:sandbox restarted)",
                        outputArtifacts = artifacts
                    )
                }

                val json = JSONObject(rawResponse)
                val artifacts = workspaceManager.diffOutput(workspace, beforeOutput)
                PythonExecResult(
                    exitCode = json.optInt("exitCode", -1),
                    stdout = json.optString("stdout", ""),
                    stderr = json.optString("stderr", ""),
                    durationMs = json.optLong("durationMs", System.currentTimeMillis() - startMs),
                    timedOut = false,
                    truncated = json.optBoolean("truncated", false),
                    errorMessage = json.optString("error", "").takeIf { it.isNotBlank() && it != "null" },
                    outputArtifacts = artifacts
                )
            } catch (_: DeadObjectException) {
                resetConnectionOnly()
                PythonExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    durationMs = System.currentTimeMillis() - startMs,
                    workerRestarted = true,
                    errorMessage = "Sandbox process was stopped or terminated and will restart on next run"
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                PythonExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    durationMs = System.currentTimeMillis() - startMs,
                    errorMessage = "${e.javaClass.simpleName}: ${e.message}"
                )
            } finally {
                isExecuting = false
            }
        }
    }

    /**
     * Немедленно прерывает только активно выполняющийся Python-скрипт (кнопка «Стоп» в чате),
     * не трогая простаивающий процесс :sandbox.
     */
    fun cancelIfRunning() {
        if (isExecuting) {
            killAndResetWorker(workerPid)
        }
    }

    /**
     * Принудительно завершает процесс :sandbox (например, при ручном перезапуске).
     */
    fun forceRestartWorker() {
        killAndResetWorker(workerPid)
    }

    fun clearAllWorkspaces() {
        workspaceManager.clearAllWorkspaces()
    }

    /**
     * Полная 5-шаговая самопроверка встроенной Python-песочницы на реальном устройстве:
     * 1. Запуск Python 3.12 в отдельном процессе :sandbox (проверка PID изоляции).
     * 2. Чтение/запись файла и автоматическое обнаружение артефакта в output/.
     * 3. Рендеринг реального графика Matplotlib (Agg) и проверка PNG через Pillow.
     * 4. Создание Excel (.xlsx) через OpenPyXL и импорт PyPDF, BS4, Requests, YAML, Tabulate.
     * 5. Проверка жесткого таймаута (бесконечный цикл -> перезапуск :sandbox -> восстановление).
     */
    suspend fun runSelfTest(): PythonSelfTestReport = withContext(Dispatchers.IO) {
        val totalStart = System.currentTimeMillis()
        val mainPid = Process.myPid()
        val androidInfo = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · " +
            "${Build.MANUFACTURER} ${Build.MODEL}"
        val sessionId = "_selftest"
        workspaceManager.clearSession(sessionId)

        val log = StringBuilder()
        log.appendLine("Runner Python Sandbox Self-Test (Stage 1)")
        log.appendLine("Device: $androidInfo")
        log.appendLine("Main PID: $mainPid")

        val steps = mutableListOf<PythonSelfTestStep>()
        var pidAfter = -1

        try {
            // Шаг 1: Python 3.12 и проверка изоляции PID
            val statusStart = System.currentTimeMillis()
            val status = inspectStatus()
            val statusDuration = System.currentTimeMillis() - statusStart
            val pythonVersion = status.pythonVersion.ifBlank { "unknown" }
            val pidBefore = status.workerPid
            val step1Ok = status.ready && status.workerPid > 0 && status.workerPid != mainPid
            val step1Detail = if (step1Ok) {
                "Python ${status.pythonVersion} (${status.machine}) · workerPid=${status.workerPid} != mainPid=$mainPid"
            } else {
                status.errorMessage ?: "workerPid=${status.workerPid}, mainPid=$mainPid"
            }
            steps.add(
                PythonSelfTestStep(
                    id = "runtime",
                    titleRu = "Запуск Python в :sandbox",
                    titleEn = "Python runtime in :sandbox",
                    passed = step1Ok,
                    detail = step1Detail,
                    durationMs = statusDuration
                )
            )
            log.appendLine("[${if (step1Ok) "OK" else "FAIL"}] 1. Runtime: $step1Detail ($statusDuration ms)")

            if (!step1Ok) {
                return@withContext PythonSelfTestReport(
                    passed = false,
                    pythonVersion = pythonVersion,
                    androidVersion = androidInfo,
                    mainPid = mainPid,
                    workerPidBefore = pidBefore,
                    workerPidAfterTimeout = pidAfter,
                    totalDurationMs = System.currentTimeMillis() - totalStart,
                    steps = steps,
                    rawLog = log.toString().trim()
                )
            }

            // Шаг 2: Файлы и артефакт в output/
            val fsRes = execute(
                PythonExecRequest(
                    sessionId = sessionId,
                    timeoutSeconds = 15,
                    code = """
                        import os, json
                        out_path = os.path.join(OUTPUT_DIR, "hello.json")
                        with open(out_path, "w", encoding="utf-8") as f:
                            json.dump({"status": "ok", "sum": sum(range(1, 101))}, f)
                        with open(out_path, "r", encoding="utf-8") as f:
                            data = json.load(f)
                        print(f"SUM={data['sum']} CWD={os.getcwd()}")
                    """.trimIndent()
                )
            )
            val step2Ok = fsRes.isSuccess &&
                fsRes.stdout.contains("SUM=5050") &&
                fsRes.outputArtifacts.any { it.name == "hello.json" && it.sizeBytes > 0L }
            val step2Detail = buildStepDetail(fsRes, "artifacts=${fsRes.outputArtifacts.map { it.name }}")
            steps.add(
                PythonSelfTestStep(
                    id = "workspace",
                    titleRu = "Рабочая папка и артефакты",
                    titleEn = "Workspace & output artifacts",
                    passed = step2Ok,
                    detail = step2Detail,
                    durationMs = fsRes.durationMs
                )
            )
            log.appendLine("[${if (step2Ok) "OK" else "FAIL"}] 2. Workspace: $step2Detail (${fsRes.durationMs} ms)")

            // Шаг 3: График Matplotlib + проверка через Pillow
            val chartRes = execute(
                PythonExecRequest(
                    sessionId = sessionId,
                    timeoutSeconds = 25,
                    code = """
                        import os
                        import matplotlib
                        matplotlib.use("Agg")
                        import matplotlib.pyplot as plt
                        from PIL import Image

                        fig, ax = plt.subplots(figsize=(3, 2), dpi=100)
                        ax.plot([1, 2, 3, 4], [2, 5, 3, 8])
                        ax.set_title("Runner Sandbox")
                        chart_path = os.path.join(OUTPUT_DIR, "chart.png")
                        fig.savefig(chart_path)
                        plt.close(fig)

                        with Image.open(chart_path) as img:
                            print(f"PNG={img.size[0]}x{img.size[1]} mode={img.mode}")
                    """.trimIndent()
                )
            )
            val step3Ok = chartRes.isSuccess &&
                chartRes.stdout.contains("PNG=300x200") &&
                chartRes.outputArtifacts.any { it.name == "chart.png" && it.sizeBytes > 500L }
            val step3Detail = buildStepDetail(chartRes, "artifacts=${chartRes.outputArtifacts.map { "${it.name}(${it.sizeBytes}B)" }}")
            steps.add(
                PythonSelfTestStep(
                    id = "graphics",
                    titleRu = "Графики (Matplotlib + Pillow)",
                    titleEn = "Charts (Matplotlib + Pillow)",
                    passed = step3Ok,
                    detail = step3Detail,
                    durationMs = chartRes.durationMs
                )
            )
            log.appendLine("[${if (step3Ok) "OK" else "FAIL"}] 3. Graphics: $step3Detail (${chartRes.durationMs} ms)")

            // Шаг 4: Excel (OpenPyXL) и ключевые библиотеки (PyPDF, BS4, Requests, YAML, Tabulate)
            val libsRes = execute(
                PythonExecRequest(
                    sessionId = sessionId,
                    timeoutSeconds = 20,
                    code = """
                        import os
                        import openpyxl
                        import pypdf
                        import bs4
                        import requests
                        import yaml
                        import tabulate

                        wb = openpyxl.Workbook()
                        ws = wb.active
                        ws.append(["Item", "Value"])
                        ws.append(["Runner", 42])
                        xlsx_path = os.path.join(OUTPUT_DIR, "report.xlsx")
                        wb.save(xlsx_path)

                        wb2 = openpyxl.load_workbook(xlsx_path)
                        val = wb2.active["B2"].value
                        parsed_yaml = yaml.safe_load("ok: true")
                        soup = bs4.BeautifulSoup("<p>hi</p>", "html.parser")
                        tbl = tabulate.tabulate([["a", 1]], headers=["k", "v"])
                        print(f"XLSX={val} YAML={parsed_yaml['ok']} BS4={soup.p.text} LIBS_OK")
                    """.trimIndent()
                )
            )
            val step4Ok = libsRes.isSuccess &&
                libsRes.stdout.contains("XLSX=42") &&
                libsRes.stdout.contains("LIBS_OK") &&
                libsRes.outputArtifacts.any { it.name == "report.xlsx" && it.sizeBytes > 500L }
            val step4Detail = buildStepDetail(libsRes, "artifacts=${libsRes.outputArtifacts.map { it.name }}")
            steps.add(
                PythonSelfTestStep(
                    id = "documents",
                    titleRu = "Документы и библиотеки",
                    titleEn = "Documents & built-in libraries",
                    passed = step4Ok,
                    detail = step4Detail,
                    durationMs = libsRes.durationMs
                )
            )
            log.appendLine("[${if (step4Ok) "OK" else "FAIL"}] 4. Documents: $step4Detail (${libsRes.durationMs} ms)")

            // Шаг 5: Жесткий таймаут и автовосстановление процесса :sandbox
            val timeoutStart = System.currentTimeMillis()
            val hangRes = execute(
                PythonExecRequest(
                    sessionId = sessionId,
                    timeoutSeconds = 2,
                    code = "while True:\n    pass"
                )
            )
            val recoverRes = execute(
                PythonExecRequest(
                    sessionId = sessionId,
                    timeoutSeconds = 15,
                    code = "import os; print(f'RECOVERED_PID={os.getpid()}')"
                )
            )
            val timeoutDuration = System.currentTimeMillis() - timeoutStart
            val recoveredPid = Regex("RECOVERED_PID=(\\d+)")
                .find(recoverRes.stdout)
                ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
            pidAfter = recoveredPid
            val step5Ok = hangRes.timedOut &&
                recoverRes.isSuccess &&
                recoveredPid > 0 &&
                recoveredPid != pidBefore
            val step5Detail = "timeout=${hangRes.timedOut} (${hangRes.durationMs}ms), " +
                "recovery=${recoverRes.isSuccess}, newPid=$recoveredPid (old=$pidBefore)"
            steps.add(
                PythonSelfTestStep(
                    id = "timeout_recovery",
                    titleRu = "Защита от зависания и рестарт",
                    titleEn = "Timeout kill & worker recovery",
                    passed = step5Ok,
                    detail = step5Detail,
                    durationMs = timeoutDuration
                )
            )
            log.appendLine("[${if (step5Ok) "OK" else "FAIL"}] 5. Timeout recovery: $step5Detail ($timeoutDuration ms)")

            val allPassed = steps.all { it.passed }
            log.appendLine("Result: ${if (allPassed) "ALL PASSED" else "FAILED"}")

            PythonSelfTestReport(
                passed = allPassed,
                pythonVersion = pythonVersion,
                androidVersion = androidInfo,
                mainPid = mainPid,
                workerPidBefore = pidBefore,
                workerPidAfterTimeout = pidAfter,
                totalDurationMs = System.currentTimeMillis() - totalStart,
                steps = steps,
                rawLog = log.toString().trim()
            )
        } finally {
            workspaceManager.clearSession(sessionId)
        }
    }

    private suspend fun ensureConnected(): Pair<ISandboxWorker, Int> {
        val existing = worker
        if (existing != null && existing.asBinder().isBinderAlive) {
            val pid = workerPid.takeIf { it > 0 } ?: runCatching { existing.pid }.getOrDefault(-1)
            if (pid > 0) {
                workerPid = pid
                return existing to pid
            }
        }

        val deferred = synchronized(connectionLock) {
            val current = worker
            if (current != null && current.asBinder().isBinderAlive) {
                return@synchronized CompletableDeferred(current)
            }
            val inFlight = pendingBind
            if (inFlight != null && !inFlight.isCompleted) {
                return@synchronized inFlight
            }

            val nextDeferred = CompletableDeferred<ISandboxWorker>()
            pendingBind = nextDeferred

            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    val iface = ISandboxWorker.Stub.asInterface(service)
                    synchronized(connectionLock) {
                        worker = iface
                        pendingBind?.complete(iface)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    synchronized(connectionLock) {
                        worker = null
                        workerPid = -1
                    }
                }

                override fun onBindingDied(name: ComponentName?) {
                    synchronized(connectionLock) {
                        worker = null
                        workerPid = -1
                        pendingBind?.completeExceptionally(IllegalStateException("Sandbox binding died"))
                        pendingBind = null
                    }
                }
            }

            activeConnection = conn
            val intent = Intent(appContext, SandboxWorkerService::class.java)
            val bound = appContext.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            if (!bound) {
                activeConnection = null
                pendingBind = null
                nextDeferred.completeExceptionally(IllegalStateException("bindService(SandboxWorkerService) returned false"))
            }
            nextDeferred
        }

        val connected = withTimeout(BIND_TIMEOUT_MS) {
            deferred.await()
        }
        val pid = runCatching { connected.pid }.getOrDefault(-1)
        workerPid = pid
        return connected to pid
    }

    private fun killAndResetWorker(pidToKill: Int) {
        resetConnectionOnly()
        if (pidToKill > 0 && pidToKill != Process.myPid()) {
            runCatching { Process.killProcess(pidToKill) }
        }
    }

    private fun resetConnectionOnly() {
        val connToUnbind = synchronized(connectionLock) {
            val old = activeConnection
            activeConnection = null
            worker = null
            workerPid = -1
            pendingBind?.cancel()
            pendingBind = null
            old
        }
        if (connToUnbind != null) {
            runCatching { appContext.unbindService(connToUnbind) }
        }
    }

    private fun parseLibraries(array: JSONArray?): List<PythonLibraryInfo> {
        if (array == null) return emptyList()
        val list = mutableListOf<PythonLibraryInfo>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list.add(
                PythonLibraryInfo(
                    name = obj.optString("name", ""),
                    importName = obj.optString("importName", ""),
                    role = obj.optString("role", ""),
                    available = obj.optBoolean("available", false),
                    version = obj.optString("version", "")
                )
            )
        }
        return list
    }

    private fun buildStepDetail(res: PythonExecResult, extra: String): String {
        val parts = mutableListOf<String>()
        if (res.stdout.isNotBlank()) parts.add(res.stdout.trim().replace("\n", " | "))
        if (res.stderr.isNotBlank()) parts.add("stderr: " + res.stderr.trim().replace("\n", " | "))
        if (!res.errorMessage.isNullOrBlank()) parts.add(res.errorMessage)
        if (extra.isNotBlank()) parts.add(extra)
        val joined = parts.joinToString(" · ")
        return if (joined.length > 260) joined.take(260) + "..." else joined
    }

    companion object {
        private const val BIND_TIMEOUT_MS = 12_000L

        @Volatile
        private var instance: PythonSandboxClient? = null

        fun getInstance(context: Context): PythonSandboxClient =
            instance ?: synchronized(this) {
                instance ?: PythonSandboxClient(context.applicationContext).also { instance = it }
            }
    }
}
