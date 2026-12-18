package com.runner.app.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Проверка root без побочных эффектов.
 *
 * su может быть в PATH, в /system/bin, /system/xbin или в Magisk. Проверяем
 * `su -c id` с таймаутом: root-менеджер может показать запрос, а может
 * молча отказать. Результат кэшируется для карты возможностей.
 */
object RootChecker {

    private const val MAX_OUTPUT_CHARS = 4096

    @Volatile
    var lastStatus: String = "не проверялся"
        private set

    fun isRootOutput(output: String): Boolean =
        Regex("""\buid=0\b""").containsMatchIn(output)

    suspend fun check(): String = withContext(Dispatchers.IO) {
        val su = findSu() ?: return@withContext setStatus("su не найден")
        val result = try {
            runProcessWithTimeout(listOf(su, "-c", "id"), timeoutSeconds = 5)
        } catch (e: Exception) {
            return@withContext setStatus("ошибка su: ${e.localizedMessage}")
        } ?: return@withContext setStatus("su не ответил за 5 сек")

        val output = result.trim()
        val status = when {
            output.isBlank() -> "su не вернул вывод"
            isRootOutput(output) -> "root работает (uid=0)"
            else -> "su ответил, но uid не 0: ${output.take(80)}"
        }
        setStatus(status)
    }

    /**
     * Запускает процесс и читает stdout/stderr параллельно ожиданию завершения,
     * чтобы исключить deadlock при переполнении буфера pipe до [Process.waitFor].
     * Возвращает `null`, если процесс не завершился за [timeoutSeconds].
     */
    internal fun runProcessWithTimeout(command: List<String>, timeoutSeconds: Long): String? {
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val buffer = StringBuilder()
        val reader = thread(start = true, isDaemon = true, name = "runner-root-read") {
            try {
                process.inputStream.bufferedReader().use { br ->
                    val chunk = CharArray(512)
                    while (true) {
                        val read = br.read(chunk)
                        if (read < 0) break
                        synchronized(buffer) {
                            val remaining = MAX_OUTPUT_CHARS - buffer.length
                            if (remaining > 0) {
                                buffer.append(chunk, 0, minOf(read, remaining))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            reader.join(300)
            return null
        }
        reader.join(500)
        return synchronized(buffer) { buffer.toString() }
    }

    private fun findSu(): String? {
        val fromPath = try {
            val text = runProcessWithTimeout(
                listOf("/system/bin/sh", "-c", "command -v su"),
                timeoutSeconds = 3
            ).orEmpty().trim()
            text.lineSequence().firstOrNull { it.startsWith("/") }
        } catch (_: Exception) {
            null
        }
        if (!fromPath.isNullOrBlank() && File(fromPath).canExecute()) return fromPath

        return listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su"
        ).firstOrNull { File(it).canExecute() }
    }

    private fun setStatus(value: String): String {
        lastStatus = value
        return value
    }
}
