package com.runner.app.ui.commands

import com.runner.app.data.FileChangeKind
import com.runner.app.data.WebSource
import com.runner.app.ui.ChatMessage
import com.runner.app.ui.MessageRole
import com.runner.app.util.PluralUtils
import com.runner.app.util.SecretRedactor
import com.runner.app.util.tr

/**
 * Собирает Markdown для /export.
 *
 * В экспорт идут реплики пользователя, ответы модели, планы и сводки
 * инструментов. Служебные баннеры и полные выводы инструментов не тянем:
 * файл должен читаться, а не весить мегабайты.
 */
object ChatMarkdownExporter {

    fun build(
        title: String,
        providerName: String,
        modelName: String,
        messages: List<ChatMessage>
    ): String {
        val visible = messages.filter { it.role != MessageRole.SYSTEM_INFO }
        if (visible.isEmpty()) return ""

        val markdown = buildString {
            append("# ").append(escapeHeadingLine(title.ifBlank { tr("Чат Runner", "Runner Chat") })).append("\n\n")
            if (providerName.isNotBlank() || modelName.isNotBlank()) {
                append(tr("Провайдер: ", "Provider: "))
                    .append(escapeMarkdownText(providerName.ifBlank { tr("не выбран", "not selected") }))
                    .append("  \n")
                append(tr("Модель: ", "Model: "))
                    .append(escapeMarkdownText(modelName.ifBlank { tr("не выбрана", "not selected") }))
                    .append("\n\n")
            }
            append("---\n")

            visible.forEach { message ->
                when (message.role) {
                    MessageRole.USER -> {
                        val hasUserContent = message.content.isNotBlank() ||
                            message.imageUris.isNotEmpty() ||
                            message.attachments.isNotEmpty()
                        if (hasUserContent) {
                            append(tr("\n## Пользователь\n", "\n## User\n"))
                            if (message.content.isNotBlank()) {
                                append("\n").append(message.content.trim()).append("\n")
                            }
                            if (message.imageUris.isNotEmpty()) {
                                val imgCount = message.imageUris.size
                                append(
                                    tr(
                                        "\nВложения: $imgCount изображений.\n",
                                        "\nAttachments: ${PluralUtils.pluralEn(imgCount, "image", "images")}.\n"
                                    )
                                )
                            }
                            if (message.attachments.isNotEmpty()) {
                                append(tr("\nФайлы:\n", "\nFiles:\n"))
                                message.attachments.forEach { attachment ->
                                    append("- ").append(escapeMarkdownText(attachment.name)).append('\n')
                                }
                            }
                        }
                    }

                    MessageRole.ASSISTANT -> {
                        if (message.content.isNotBlank()) {
                            append(tr("\n## Ассистент\n\n", "\n## Assistant\n\n"))
                            append(message.content.trim()).append("\n")
                        }
                    }

                    MessageRole.NARRATION -> {
                        if (message.content.isNotBlank()) {
                            append("\n> ")
                            append(message.content.trim().lineSequence().joinToString("\n> "))
                            append("\n")
                        }
                    }

                    MessageRole.PLAN -> {
                        if (message.content.isNotBlank()) {
                            append(tr("\n## План\n\n", "\n## Plan\n\n"))
                            append(message.content.trim()).append("\n")
                        }
                    }

                    MessageRole.TOOL_EXECUTION -> {
                        val toolName = message.toolName
                            ?.substringAfterLast(':')
                            ?.takeIf { it.isNotBlank() }
                        if (toolName != null) {
                            append(tr("\n### Инструмент ", "\n### Tool ")).append(inlineCodeSpan(toolName)).append("\n\n")
                            val body = message.toolSummary
                                ?.takeIf { it.isNotBlank() }
                                ?: message.content.takeIf { it.isNotBlank() }
                            if (body != null) {
                                append(body.trim()).append("\n")
                            }
                            appendSources(message.sources)
                        }
                    }

                    MessageRole.SYSTEM_INFO -> Unit
                }
            }

            val changes = messages.flatMap { it.fileChanges }
            if (changes.isNotEmpty()) {
                append(tr("\n## Файлы\n\n", "\n## Files\n\n"))
                changes.forEach { change ->
                    append("- ").append(inlineCodeSpan(change.displayPath)).append(": ")
                    append(changeAction(change.kind))
                    if (change.itemCount > 1) {
                        append(" (")
                            .append(
                                tr(
                                    "${change.itemCount} файлов",
                                    PluralUtils.pluralEn(change.itemCount, "file", "files")
                                )
                            )
                            .append(")")
                    }
                    if (change.linesAdded > 0 || change.linesRemoved > 0) {
                        append(" (+").append(change.linesAdded)
                        append("/-").append(change.linesRemoved).append(")")
                    }
                    append("\n")
                }
            }
        }.trimEnd() + "\n"
        return SecretRedactor.redact(markdown)
    }

    private fun changeAction(kind: FileChangeKind): String = when (kind) {
        FileChangeKind.CREATED -> tr("создан", "created")
        FileChangeKind.MODIFIED -> tr("изменён", "modified")
        FileChangeKind.DELETED -> tr("удалён", "deleted")
        FileChangeKind.MOVED -> tr("перемещён", "moved")
        FileChangeKind.COPIED -> tr("скопирован", "copied")
        FileChangeKind.DIR_CREATED -> tr("создана папка", "folder created")
    }

    private fun StringBuilder.appendSources(sources: List<WebSource>) {
        if (sources.isEmpty()) return
        append(tr("\nИсточники:\n", "\nSources:\n"))
        sources.forEach { source ->
            val label = source.title.ifBlank { source.domain.ifBlank { source.url } }
            append("- [")
            append(escapeMarkdownLinkLabel(label))
            append("](")
            append(escapeMarkdownLinkUrl(source.url))
            append(")\n")
        }
    }

    private fun escapeHeadingLine(raw: String): String =
        escapeMarkdownText(raw.replace(Regex("[\r\n]+"), " ").trim())

    private fun escapeMarkdownText(raw: String): String {
        val singleLine = raw.replace(Regex("[\r\n]+"), " ")
        val sb = StringBuilder(singleLine.length + 8)
        for (ch in singleLine) {
            when (ch) {
                '\\', '*', '_', '`', '[', ']', '<', '>' -> {
                    sb.append('\\').append(ch)
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun escapeMarkdownLinkLabel(raw: String): String =
        escapeMarkdownText(raw)

    private fun escapeMarkdownLinkUrl(raw: String): String =
        raw.trim()
            .replace(" ", "%20")
            .replace("\r", "")
            .replace("\n", "")
            .replace("(", "%28")
            .replace(")", "%29")

    private fun inlineCodeSpan(raw: String): String {
        val singleLine = raw.replace(Regex("[\r\n]+"), " ")
        var maxRun = 0
        var run = 0
        for (ch in singleLine) {
            if (ch == '`') {
                run++
                if (run > maxRun) maxRun = run
            } else {
                run = 0
            }
        }
        val fence = "`".repeat(maxRun + 1)
        val needsPadding = singleLine.startsWith('`') || singleLine.endsWith('`') ||
            (singleLine.startsWith(' ') && singleLine.endsWith(' ') && singleLine.isNotBlank())
        return if (needsPadding) "$fence $singleLine $fence" else "$fence$singleLine$fence"
    }
}
