package com.runner.app.ui.components

import com.runner.app.util.tr
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Прикреплённый через `@clipboard` / `@буфер` фрагмент из буфера обмена.
 * Отображается аккуратным чипом над полем ввода вместо простыни текста в самом поле.
 */
data class ClipboardSnippet(
    val id: String = UUID.randomUUID().toString(),
    val text: String
) {
    val charCount: Int get() = text.length

    val preview: String
        get() = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?.take(42)
            .orEmpty()
            .ifBlank { tr("Текст из буфера", "Clipboard text") }
}

/** Найденный активный триггер `@...` под курсором в поле ввода. */
data class ActiveMention(
    val startIndex: Int,
    val endIndex: Int,
    val query: String
)

/** Кандидат файла или папки из рабочей директории для палитры `@`. */
data class WorkspaceMentionEntry(
    val path: String,
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

object MentionParser {

    const val CLIPBOARD_BLOCK_START = "[Буфер обмена]"
    const val CLIPBOARD_BLOCK_END = "[/Буфер обмена]"
    private const val CLIPBOARD_BLOCK_START_EN = "[Clipboard]"
    private const val CLIPBOARD_BLOCK_END_EN = "[/Clipboard]"
    private const val MAX_CLIPBOARD_SNIPPET_CHARS = 24_000
    private const val MAX_SCAN_DEPTH = 2
    private const val MAX_VISITED_ENTRIES = 400

    /**
     * Ищет активный триггер `@query` перед позицией курсора [cursorPos].
     *
     * Триггер срабатывает только если перед `@` начало строки или пробел,
     * а между `@` и курсором нет пробелов. Email-адреса (`user@gmail.com`)
     * палитру не вызывают.
     */
    fun findActiveMention(text: String, cursorPos: Int = text.length): ActiveMention? {
        if (text.isEmpty()) return null
        val safeCursor = cursorPos.coerceIn(0, text.length)
        var i = safeCursor - 1
        while (i >= 0) {
            val ch = text[i]
            if (ch.isWhitespace()) return null
            if (ch == '@') {
                val boundaryOk = i == 0 || text[i - 1].isWhitespace()
                if (!boundaryOk) return null
                return ActiveMention(
                    startIndex = i,
                    endIndex = safeCursor,
                    query = text.substring(i + 1, safeCursor)
                )
            }
            i--
        }
        return null
    }

    /** Заменяет активный `@...` на [replacement] и возвращает `(новыйТекст, новаяПозицияКурсора)`. */
    fun replaceMention(
        text: String,
        mention: ActiveMention,
        replacement: String
    ): Pair<String, Int> {
        val start = mention.startIndex.coerceIn(0, text.length)
        val end = mention.endIndex.coerceIn(start, text.length)
        val before = text.substring(0, start)
        val after = text.substring(end)
        val combined = if (replacement.isEmpty()) {
            // Убираем лишний двойной пробел при удалении `@query` (например, после выбора чипа).
            if (before.endsWith(" ") && after.startsWith(" ")) {
                before + after.removePrefix(" ")
            } else {
                before + after
            }
        } else {
            before + replacement + after
        }
        val newCursor = (start + replacement.length).coerceIn(0, combined.length)
        return combined to newCursor
    }

    /** Подходит ли введённый после `@` запрос под системную подсказку `@clipboard` / `@буфер`. */
    fun matchesClipboardMention(query: String): Boolean {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return true
        return "clipboard".startsWith(q) ||
                "буфер".startsWith(q) ||
                "буферобмена".startsWith(q) ||
                "clip".startsWith(q)
    }

    /** Собирает финальный текст сообщения с приложенными чипами буфера обмена. */
    fun composePromptWithClipboard(
        rawPrompt: String,
        snippets: List<ClipboardSnippet>
    ): String {
        val trimmed = rawPrompt.trim()
        if (snippets.isEmpty()) return trimmed
        val startTag = tr(CLIPBOARD_BLOCK_START, CLIPBOARD_BLOCK_START_EN)
        val endTag = tr(CLIPBOARD_BLOCK_END, CLIPBOARD_BLOCK_END_EN)
        val blocks = snippets.joinToString("\n\n") { snippet ->
            val body = snippet.text.take(MAX_CLIPBOARD_SNIPPET_CHARS)
            "$startTag\n$body\n$endTag"
        }
        return if (trimmed.isEmpty()) {
            tr(
                "Посмотри содержимое буфера обмена:\n\n$blocks",
                "Review the clipboard contents:\n\n$blocks"
            )
        } else {
            "$trimmed\n\n$blocks"
        }
    }

    /** Извлекает содержимое блоков `[Буфер обмена] ... [/Буфер обмена]` (и `[Clipboard]`), чтобы пометить их как недоверенные. */
    fun extractClipboardBlocks(text: String): List<String> {
        val pairs = listOf(
            CLIPBOARD_BLOCK_START to CLIPBOARD_BLOCK_END,
            CLIPBOARD_BLOCK_START_EN to CLIPBOARD_BLOCK_END_EN
        )
        if (pairs.none { (startTag, _) -> text.contains(startTag) }) return emptyList()
        val results = mutableListOf<Pair<Int, String>>()
        for ((startTag, endTag) in pairs) {
            var searchFrom = 0
            while (searchFrom < text.length) {
                val start = text.indexOf(startTag, searchFrom)
                if (start < 0) break
                val bodyStart = start + startTag.length
                val end = text.indexOf(endTag, bodyStart)
                if (end < 0) break
                val body = text.substring(bodyStart, end).trim()
                if (body.isNotEmpty()) results += start to body
                searchFrom = end + endTag.length
            }
        }
        return results.sortedBy { it.first }.map { it.second }
    }

    /**
     * Быстрый ограниченный обход рабочей папки для палитры `@` (вызывать на `Dispatchers.IO`).
     * Пропускает скрытые директории (включая `.runner-trash`) и ранжирует совпадения по префиксу.
     */
    fun scanWorkspaceMentions(
        rootPath: String,
        query: String,
        maxResults: Int = 18
    ): List<WorkspaceMentionEntry> {
        val effectiveRoot = rootPath.trim().ifBlank { "/storage/emulated/0" }
        val rootDir = File(effectiveRoot)
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()

        val q = query.trim().lowercase(Locale.ROOT)
        val collected = mutableListOf<WorkspaceMentionEntry>()
        var visited = 0

        fun walk(dir: File, relativePrefix: String, depth: Int) {
            if (visited >= MAX_VISITED_ENTRIES || depth > MAX_SCAN_DEPTH) return
            val children = try {
                dir.listFiles()
            } catch (_: Exception) {
                null
            } ?: return

            val sorted = children.sortedWith(
                compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) }
            )
            for (child in sorted) {
                if (visited >= MAX_VISITED_ENTRIES) break
                val name = child.name
                if (name.startsWith(".")) continue
                visited++

                val rel = if (relativePrefix.isEmpty()) name else "$relativePrefix/$name"
                val isDir = child.isDirectory
                val matches = q.isEmpty() ||
                        name.lowercase(Locale.ROOT).contains(q) ||
                        rel.lowercase(Locale.ROOT).contains(q)
                if (matches) {
                    collected += WorkspaceMentionEntry(
                        path = child.absolutePath,
                        relativePath = rel,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else runCatching { child.length() }.getOrDefault(0L)
                    )
                }
                if (isDir && depth < MAX_SCAN_DEPTH) {
                    walk(child, rel, depth + 1)
                }
            }
        }

        walk(rootDir, "", depth = 0)

        if (q.isEmpty()) {
            return collected.take(maxResults)
        }
        return collected
            .sortedWith(
                compareBy<WorkspaceMentionEntry> {
                    val lowerName = it.name.lowercase(Locale.ROOT)
                    when {
                        lowerName == q -> 0
                        lowerName.startsWith(q) -> 1
                        it.relativePath.lowercase(Locale.ROOT).startsWith(q) -> 2
                        else -> 3
                    }
                }.thenByDescending { it.isDirectory }
                    .thenBy { it.relativePath.length }
                    .thenBy { it.relativePath.lowercase(Locale.ROOT) }
            )
            .take(maxResults)
    }
}
