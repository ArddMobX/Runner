package com.runner.app.service

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Process as AndroidProcess
import android.view.Surface
import androidx.annotation.Keep
import com.runner.app.shizuku.IShizukuShellService
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Распакованный результат удалённого выполнения команды в Shizuku UserService.
 */
data class ShizukuExecResult(
    val exitCode: Int,
    val timedOut: Boolean,
    val cancelled: Boolean,
    val truncated: Boolean,
    val output: String
)

/**
 * Компактный текстовый протокол поверх Binder-строки,
 * не зависящий от содержимого вывода команды.
 */
object ShizukuExecProtocol {
    private const val HEADER_PREFIX = "RUNNER_SHIZUKU_V1:"

    fun encode(result: ShizukuExecResult): String = buildString(result.output.length + 48) {
        append(HEADER_PREFIX)
        append(result.exitCode).append(':')
        append(if (result.timedOut) '1' else '0').append(':')
        append(if (result.cancelled) '1' else '0').append(':')
        append(if (result.truncated) '1' else '0')
        append('\n')
        append(result.output)
    }

    fun decode(payload: String): ShizukuExecResult {
        if (!payload.startsWith(HEADER_PREFIX)) {
            return ShizukuExecResult(
                exitCode = -1,
                timedOut = false,
                cancelled = false,
                truncated = false,
                output = payload
            )
        }
        val newlineIdx = payload.indexOf('\n')
        val header = if (newlineIdx >= 0) payload.substring(HEADER_PREFIX.length, newlineIdx) else payload.substring(HEADER_PREFIX.length)
        val body = if (newlineIdx >= 0) payload.substring(newlineIdx + 1) else ""
        val parts = header.split(':')
        if (parts.size < 4) {
            return ShizukuExecResult(
                exitCode = -1,
                timedOut = false,
                cancelled = false,
                truncated = false,
                output = body
            )
        }
        return ShizukuExecResult(
            exitCode = parts[0].toIntOrNull() ?: -1,
            timedOut = parts[1] == "1",
            cancelled = parts[2] == "1",
            truncated = parts[3] == "1",
            output = body
        )
    }
}

/**
 * Привилегированный Shizuku UserService: запускается самим сервером Shizuku
 * в отдельном процессе (с правами ADB shell uid=2000 или root uid=0).
 *
 * Не держит зависимостей от Application/Room/ViewModel и не работает в фоне
 * после отключения от Runner (`daemon(false)`).
 */
@Keep
class ShizukuShellUserService @Keep constructor(
    private val serviceContext: Context? = null
) : IShizukuShellService.Stub() {

    @Keep
    constructor() : this(null)

    private val runningProcesses = ConcurrentHashMap<String, Process>()
    private val cancelledTasks = ConcurrentHashMap.newKeySet<String>()
    private val displayLock = Any()
    private var activeVirtualDisplay: VirtualDisplay? = null

    override fun destroy() {
        destroyVirtualDisplay()
        runningProcesses.values.forEach { proc ->
            runCatching { proc.destroyForcibly() }
        }
        runningProcesses.clear()
        cancelledTasks.clear()
        exitProcess(0)
    }

    override fun getUid(): Int = AndroidProcess.myUid()

    override fun createVirtualDisplay(
        width: Int,
        height: Int,
        densityDpi: Int,
        surface: Surface?
    ): Int = synchronized(displayLock) {
        releaseVirtualDisplayLocked()
        val ctx = serviceContext ?: return@synchronized -1
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            ?: return@synchronized -1
        val safeW = width.coerceIn(360, 1440)
        val safeH = height.coerceIn(640, 2560)
        val safeDpi = densityDpi.coerceIn(120, 480)

        // Пробуем от максимально функциональных флагов (как у scrcpy --new-display)
        // к более консервативным, если прошивка Android 15 ограничивает TRUSTED.
        val flagCandidates = intArrayOf(
            VD_FLAG_PUBLIC or VD_FLAG_OWN_CONTENT_ONLY or VD_FLAG_SUPPORTS_TOUCH or
                VD_FLAG_ROTATES_WITH_CONTENT or VD_FLAG_DESTROY_CONTENT_ON_REMOVAL or
                VD_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS or VD_FLAG_TRUSTED,
            VD_FLAG_PUBLIC or VD_FLAG_OWN_CONTENT_ONLY or VD_FLAG_SUPPORTS_TOUCH or
                VD_FLAG_ROTATES_WITH_CONTENT or VD_FLAG_DESTROY_CONTENT_ON_REMOVAL or
                VD_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS,
            VD_FLAG_PUBLIC or VD_FLAG_OWN_CONTENT_ONLY or VD_FLAG_SUPPORTS_TOUCH,
            VD_FLAG_PUBLIC or VD_FLAG_PRESENTATION
        )

        for (flags in flagCandidates) {
            val created = runCatching {
                dm.createVirtualDisplay(
                    VIRTUAL_DISPLAY_NAME,
                    safeW,
                    safeH,
                    safeDpi,
                    surface,
                    flags
                )
            }.getOrNull()
            if (created != null) {
                val id = runCatching { created.display.displayId }.getOrDefault(-1)
                if (id > 0) {
                    activeVirtualDisplay = created
                    return@synchronized id
                }
                runCatching { created.release() }
            }
        }
        -1
    }

    override fun setVirtualDisplaySurface(surface: Surface?) {
        synchronized(displayLock) {
            runCatching { activeVirtualDisplay?.surface = surface }
        }
    }

    override fun destroyVirtualDisplay() {
        synchronized(displayLock) {
            releaseVirtualDisplayLocked()
        }
    }

    override fun getVirtualDisplayId(): Int = synchronized(displayLock) {
        runCatching { activeVirtualDisplay?.display?.displayId }.getOrNull() ?: -1
    }

    private fun releaseVirtualDisplayLocked() {
        runCatching { activeVirtualDisplay?.release() }
        activeVirtualDisplay = null
    }

    override fun cancelTask(taskId: String?) {
        val key = taskId?.takeIf { it.isNotBlank() } ?: return
        cancelledTasks.add(key)
        runningProcesses[key]?.let { proc ->
            runCatching { proc.destroyForcibly() }
        }
    }

    override fun execCommand(taskId: String?, command: String?, timeoutSeconds: Int): String {
        val safeCommand = command?.trim().orEmpty()
        if (safeCommand.isEmpty()) {
            return ShizukuExecProtocol.encode(
                ShizukuExecResult(
                    exitCode = -1,
                    timedOut = false,
                    cancelled = false,
                    truncated = false,
                    output = "Команда не задана."
                )
            )
        }
        val key = taskId?.takeIf { it.isNotBlank() } ?: "task_${System.nanoTime()}"
        val safeTimeout = timeoutSeconds.coerceIn(1, MAX_TIMEOUT_SECONDS)

        if (cancelledTasks.remove(key)) {
            return ShizukuExecProtocol.encode(
                ShizukuExecResult(
                    exitCode = -1,
                    timedOut = false,
                    cancelled = true,
                    truncated = false,
                    output = ""
                )
            )
        }

        val shellBin = if (File("/system/bin/sh").canExecute()) "/system/bin/sh" else "sh"
        var process: Process? = null
        try {
            val builder = ProcessBuilder(shellBin, "-c", safeCommand)
                .redirectErrorStream(true)
            process = builder.start()
            runningProcesses[key] = process

            // На случай, если cancelTask успел прийти в окно между стартом и регистрацией.
            if (cancelledTasks.contains(key)) {
                runCatching { process.destroyForcibly() }
            }

            val outputBuffer = ByteArrayOutputStream()
            var truncated = false
            val readerThread = Thread {
                try {
                    process.inputStream.use { stream ->
                        val chunk = ByteArray(4096)
                        while (true) {
                            val read = stream.read(chunk)
                            if (read < 0) break
                            val remaining = MAX_OUTPUT_BYTES - outputBuffer.size()
                            if (remaining > 0) {
                                val toWrite = minOf(read, remaining)
                                outputBuffer.write(chunk, 0, toWrite)
                                if (toWrite < read) truncated = true
                            } else {
                                truncated = true
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Поток закрыт при отмене или таймауте процесса.
                }
            }.apply {
                name = "shizuku-reader-$key"
                isDaemon = true
                start()
            }

            val finished = process.waitFor(safeTimeout.toLong(), TimeUnit.SECONDS)
            val wasCancelled = cancelledTasks.contains(key)
            val timedOut = !finished && !wasCancelled

            if (!finished) {
                runCatching { process.destroyForcibly() }
            }
            runCatching { readerThread.join(1500L) }

            val exitCode = if (finished) {
                runCatching { process.exitValue() }.getOrDefault(-1)
            } else {
                -1
            }

            val rawOutput = String(outputBuffer.toByteArray(), StandardCharsets.UTF_8)
            return ShizukuExecProtocol.encode(
                ShizukuExecResult(
                    exitCode = exitCode,
                    timedOut = timedOut,
                    cancelled = wasCancelled,
                    truncated = truncated,
                    output = rawOutput
                )
            )
        } catch (e: Exception) {
            return ShizukuExecProtocol.encode(
                ShizukuExecResult(
                    exitCode = -1,
                    timedOut = false,
                    cancelled = cancelledTasks.contains(key),
                    truncated = false,
                    output = "Ошибка запуска процесса: ${e.message ?: e.javaClass.simpleName}"
                )
            )
        } finally {
            runningProcesses.remove(key)
            cancelledTasks.remove(key)
            process?.let { proc ->
                if (proc.isAlive) {
                    runCatching { proc.destroyForcibly() }
                }
            }
        }
    }

    companion object {
        // Ограничиваем объём ответа по Binder (~192 КБ), чтобы не упереться в лимит транзакции 1 МБ.
        internal const val MAX_OUTPUT_BYTES = 192 * 1024
        internal const val MAX_TIMEOUT_SECONDS = 300
        private const val VIRTUAL_DISPLAY_NAME = "RunnerLiveBg"
        private const val VD_FLAG_PUBLIC = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
        private const val VD_FLAG_PRESENTATION = DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
        private const val VD_FLAG_OWN_CONTENT_ONLY = DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
        private const val VD_FLAG_SUPPORTS_TOUCH = 1 shl 6
        private const val VD_FLAG_ROTATES_WITH_CONTENT = 1 shl 7
        private const val VD_FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
        private const val VD_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS = 1 shl 9
        private const val VD_FLAG_TRUSTED = 1 shl 10
    }
}
