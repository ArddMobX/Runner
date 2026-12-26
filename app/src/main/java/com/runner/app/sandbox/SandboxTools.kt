package com.runner.app.sandbox

import android.content.Context
import android.net.Uri
import com.runner.app.data.ChatAttachment
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Инструменты встроенной Python-песочницы для агента Runner:
 * - sandbox_run_python: запуск Python 3.12 в изолированном процессе :sandbox;
 * - sandbox_list_files: список файлов в /workspace (input/, work/, output/);
 * - sandbox_read_file: чтение текстовых файлов из /workspace;
 * - sandbox_write_file: запись скриптов и данных в work/ или output/.
 */
object SandboxTools {

    const val TOOL_RUN_PYTHON = "sandbox_run_python"
    const val TOOL_LIST_FILES = "sandbox_list_files"
    const val TOOL_READ_FILE = "sandbox_read_file"
    const val TOOL_WRITE_FILE = "sandbox_write_file"

    val TOOL_NAMES: Set<String> = setOf(
        TOOL_RUN_PYTHON,
        TOOL_LIST_FILES,
        TOOL_READ_FILE,
        TOOL_WRITE_FILE
    )

    /**
     * Короткая инструкция для системного промпта агента (добавляется в обычный чат).
     */
    const val SYSTEM_PROMPT_GUIDANCE: String =
        "ВСТРОЕННАЯ PYTHON-ПЕСОЧНИЦА (работает из коробки в изолированном процессе :sandbox):\n" +
            "- Доступны инструменты: sandbox_run_python, sandbox_list_files, sandbox_read_file, sandbox_write_file.\n" +
            "- Python 3.12 уже включает библиотеки: pillow (PIL), matplotlib (Agg), numpy, openpyxl, pypdf, beautifulsoup4 (bs4), requests, pyyaml, tabulate, а также всю стандартную библиотеку.\n" +
            "- Используй sandbox_run_python для точных расчетов, статистики, разбора CSV/JSON/Excel/PDF, генерации графиков (matplotlib -> PNG), обработки изображений (PIL), создания таблиц Excel (.xlsx), HTML-отчетов и архивов.\n" +
            "- Каждый чат имеет изолированную папку /workspace: прикрепленные пользователем файлы и фото автоматически попадают в INPUT_DIR (input/), рабочая директория скрипта это WORK_DIR (work/), итоговые файлы для пользователя сохраняй в OUTPUT_DIR (os.path.join(OUTPUT_DIR, 'name.ext')).\n" +
            "- Для графиков matplotlib всегда используй headless-режим (MPLBACKEND=Agg уже выставлен) и сохраняй результат через fig.savefig(os.path.join(OUTPUT_DIR, '...png')).\n" +
            "- После создания файлов в OUTPUT_DIR назови их точные имена и кратко опиши результат."

    /**
     * Пробрасывает прикрепленные файлы и фото пользователя в /workspace/input/ текущей сессии.
     */
    fun stageAttachmentsForSession(
        context: Context,
        sessionId: String,
        attachments: List<ChatAttachment>,
        cachedImagePaths: List<String>
    ): List<SandboxWorkspaceManager.StagedInputFile> {
        if (attachments.isEmpty() && cachedImagePaths.isEmpty()) return emptyList()
        val mgr = SandboxWorkspaceManager(context)
        val workspace = mgr.workspaceForSession(sessionId)
        val staged = mutableListOf<SandboxWorkspaceManager.StagedInputFile>()

        for (att in attachments) {
            val item = try {
                val path = att.path.trim()
                if (path.startsWith("content://")) {
                    context.contentResolver.openInputStream(Uri.parse(path))?.use { stream ->
                        mgr.stageStream(workspace, stream, att.name)
                    }
                } else {
                    val file = File(path)
                    mgr.stageLocalFile(workspace, file, att.name)
                }
            } catch (_: Exception) {
                null
            }
            if (item != null) staged.add(item)
        }

        cachedImagePaths.forEachIndexed { idx, imgPath ->
            val file = File(imgPath)
            val ext = file.extension.takeIf { it.isNotBlank() }?.lowercase(Locale.US) ?: "jpg"
            val preferredName = "image_${idx + 1}.$ext"
            val item = runCatching {
                mgr.stageLocalFile(workspace, file, preferredName)
            }.getOrNull()
            if (item != null) staged.add(item)
        }

        return staged
    }

    /**
     * Формирует короткую справку для модели о файлах, готовых в /workspace/input/.
     */
    fun formatStagedAttachmentsNote(
        staged: List<SandboxWorkspaceManager.StagedInputFile>
    ): String {
        if (staged.isEmpty()) return ""
        return buildString {
            appendLine("[Файлы вложений также доступны в Python-песочнице (/workspace/input/)]")
            for (item in staged) {
                append("- ")
                append(item.relativePath)
                append(" (")
                append(formatSize(item.sizeBytes))
                append(", ")
                append(item.mimeType)
                appendLine(")")
            }
            append("В коде открывай их через os.path.join(INPUT_DIR, '<имя_файла>').")
        }
    }

    /**
     * Выполняет один из инструментов `sandbox_*` в контексте конкретной сессии чата.
     */
    suspend fun execute(
        toolName: String,
        args: JSONObject,
        context: Context,
        sessionId: String,
        shouldStop: () -> Boolean = { false },
        onOutputArtifacts: (List<SandboxArtifact>) -> Unit = {}
    ): String {
        val cleanName = toolName.substringAfterLast(":")
        if (shouldStop()) {
            return "Выполнение прервано пользователем."
        }
        val client = PythonSandboxClient.getInstance(context)
        val mgr = client.workspaceManager
        val workspace = mgr.workspaceForSession(sessionId)

        return when (cleanName) {
            TOOL_RUN_PYTHON -> executeRunPython(client, args, sessionId, shouldStop, onOutputArtifacts)
            TOOL_LIST_FILES -> executeListFiles(mgr, workspace, args)
            TOOL_READ_FILE -> executeReadFile(mgr, workspace, args)
            TOOL_WRITE_FILE -> executeWriteFile(mgr, workspace, args, onOutputArtifacts)
            else -> "Неизвестный инструмент песочницы: $cleanName"
        }
    }

    private suspend fun executeRunPython(
        client: PythonSandboxClient,
        args: JSONObject,
        sessionId: String,
        shouldStop: () -> Boolean,
        onOutputArtifacts: (List<SandboxArtifact>) -> Unit
    ): String {
        val code = args.optString("code", "")
        if (code.isBlank()) {
            return "Ошибка: параметр code не может быть пустым."
        }
        if (args.optBoolean("reset_worker", false)) {
            client.forceRestartWorker()
        }
        if (shouldStop()) {
            return "Выполнение прервано пользователем."
        }
        val timeout = args.optInt("timeout_seconds", PythonExecRequest.DEFAULT_TIMEOUT_SECONDS)
            .coerceIn(PythonExecRequest.MIN_TIMEOUT_SECONDS, 120)
        val result = client.execute(
            PythonExecRequest(
                sessionId = sessionId,
                code = code,
                timeoutSeconds = timeout
            )
        )
        if (result.outputArtifacts.isNotEmpty()) {
            onOutputArtifacts(result.outputArtifacts)
        }
        return formatExecResult(result)
    }

    private fun executeListFiles(
        mgr: SandboxWorkspaceManager,
        workspace: SandboxWorkspaceLayout,
        args: JSONObject
    ): String {
        val subdir = args.optString("subdir", "all").trim().ifBlank { "all" }
        val limit = args.optInt("limit", 100).coerceIn(1, 200)
        val entries = mgr.listWorkspaceFiles(workspace, subdir = subdir, limit = limit)
        if (entries.isEmpty()) {
            return "В /workspace ($subdir) пока нет файлов."
        }
        return buildString {
            appendLine("Файлы в /workspace ($subdir, всего ${entries.size}):")
            for (e in entries) {
                append("- ")
                append(e.relativePath)
                append(" (")
                append(formatSize(e.sizeBytes))
                append(", ")
                append(e.mimeType)
                appendLine(")")
            }
        }.trimEnd()
    }

    private fun executeReadFile(
        mgr: SandboxWorkspaceManager,
        workspace: SandboxWorkspaceLayout,
        args: JSONObject
    ): String {
        val path = args.optString("path", "").trim()
        if (path.isBlank()) {
            return "Ошибка: укажите path (например, input/data.csv или output/result.txt)."
        }
        val maxChars = args.optInt("max_chars", SandboxWorkspaceManager.DEFAULT_READ_MAX_CHARS)
            .coerceIn(512, SandboxWorkspaceManager.MAX_READ_CHARS)
        return when (val outcome = mgr.readTextFile(workspace, path, maxChars)) {
            is SandboxWorkspaceManager.ReadFileOutcome.Text -> buildString {
                appendLine("Файл: ${outcome.relativePath} (${formatSize(outcome.sizeBytes)})")
                if (outcome.truncated) {
                    appendLine("[Показаны первые ${outcome.content.length} из ${outcome.totalChars} символов]")
                }
                append(outcome.content)
            }
            is SandboxWorkspaceManager.ReadFileOutcome.Binary ->
                "Файл ${outcome.relativePath} бинарный (${outcome.mimeType}, ${formatSize(outcome.sizeBytes)}). " +
                    "Для его разбора используй sandbox_run_python (например, openpyxl, pypdf или PIL)."
            is SandboxWorkspaceManager.ReadFileOutcome.Error ->
                "Ошибка чтения: ${outcome.message}"
        }
    }

    private fun executeWriteFile(
        mgr: SandboxWorkspaceManager,
        workspace: SandboxWorkspaceLayout,
        args: JSONObject,
        onOutputArtifacts: (List<SandboxArtifact>) -> Unit
    ): String {
        val path = args.optString("path", "").trim()
        if (path.isBlank()) {
            return "Ошибка: укажите path (например, work/helper.py или output/report.html)."
        }
        val content = args.optString("content", "")
        val append = args.optBoolean("append", false)
        return when (val outcome = mgr.writeTextFile(workspace, path, content, append = append)) {
            is SandboxWorkspaceManager.WriteFileOutcome.Written -> {
                if (outcome.relativePath.startsWith("output/")) {
                    val file = runCatching { mgr.resolveSafePath(workspace, outcome.relativePath) }.getOrNull()
                    if (file != null && file.isFile) {
                        onOutputArtifacts(
                            listOf(
                                SandboxArtifact(
                                    relativePath = outcome.relativePath,
                                    absolutePath = file.absolutePath,
                                    name = file.name,
                                    sizeBytes = file.length(),
                                    lastModifiedMs = file.lastModified(),
                                    mimeType = SandboxWorkspaceManager.guessMimeType(file.name)
                                )
                            )
                        )
                    }
                }
                val verb = if (outcome.appended) "Дописано в" else "Сохранено:"
                "$verb ${outcome.relativePath} (${formatSize(outcome.sizeBytes)})."
            }
            is SandboxWorkspaceManager.WriteFileOutcome.Error ->
                "Ошибка записи: ${outcome.message}"
        }
    }

    internal fun formatExecResult(result: PythonExecResult): String = buildString {
        append("Python sandbox: ")
        when {
            result.timedOut -> append("таймаут (${result.durationMs} мс, процесс :sandbox перезапущен)")
            result.isSuccess -> append("OK (${result.durationMs} мс)")
            else -> append("ошибка, exit=${result.exitCode} (${result.durationMs} мс)")
        }
        if (result.truncated) {
            append(" [вывод обрезан]")
        }
        appendLine()

        if (!result.errorMessage.isNullOrBlank()) {
            appendLine("Ошибка: ${result.errorMessage}")
        }
        if (result.stdout.isNotBlank()) {
            appendLine("stdout:")
            appendLine(result.stdout.trimEnd())
        }
        if (result.stderr.isNotBlank()) {
            appendLine("stderr:")
            appendLine(result.stderr.trimEnd())
        }
        if (result.outputArtifacts.isNotEmpty()) {
            appendLine("Созданы/обновлены файлы в output/:")
            for (art in result.outputArtifacts) {
                append("- ")
                append(art.relativePath)
                append(" (")
                append(formatSize(art.sizeBytes))
                append(", ")
                append(art.mimeType)
                appendLine(")")
            }
        }
        if (result.stdout.isBlank() && result.stderr.isBlank() && result.errorMessage.isNullOrBlank() && result.outputArtifacts.isEmpty()) {
            append("(пустой вывод)")
        }
    }.trimEnd()

    internal fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
