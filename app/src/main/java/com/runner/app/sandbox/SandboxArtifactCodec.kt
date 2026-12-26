package com.runner.app.sandbox

import java.util.Locale

/**
 * Тип артефакта из /workspace/output/ для выбора карточки и превью в чате.
 */
enum class SandboxArtifactKind {
    IMAGE,
    WEB_PREVIEW,
    SPREADSHEET,
    DOCUMENT,
    DATA_CODE,
    ARCHIVE,
    OTHER
}

/**
 * Чистый JVM-кодек для сериализации и классификации артефактов Python-песочницы.
 * Не зависит от Android org.json, поэтому одинаково работает на устройстве и в JVM-тестах.
 */
object SandboxArtifactCodec {

    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private val WEB_EXTENSIONS = setOf("html", "htm", "svg")
    private val SPREADSHEET_EXTENSIONS = setOf("xlsx", "xls", "csv", "tsv")
    private val DOCUMENT_EXTENSIONS = setOf("pdf", "docx", "doc", "odt", "pptx", "md", "markdown", "txt")
    private val DATA_CODE_EXTENSIONS = setOf("json", "yaml", "yml", "xml", "py", "sql", "log", "js", "ts", "css")
    private val ARCHIVE_EXTENSIONS = setOf("zip", "tar", "gz", "tgz")

    /**
     * Определяет категорию артефакта по расширению и MIME-типу.
     */
    fun classify(artifact: SandboxArtifact): SandboxArtifactKind {
        val ext = artifact.name.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = artifact.mimeType.lowercase(Locale.US)
        return when {
            ext in WEB_EXTENSIONS || mime == "text/html" || mime == "image/svg+xml" ->
                SandboxArtifactKind.WEB_PREVIEW
            ext in IMAGE_EXTENSIONS || (mime.startsWith("image/") && mime != "image/svg+xml") ->
                SandboxArtifactKind.IMAGE
            ext in SPREADSHEET_EXTENSIONS ->
                SandboxArtifactKind.SPREADSHEET
            ext in DOCUMENT_EXTENSIONS || mime == "application/pdf" ->
                SandboxArtifactKind.DOCUMENT
            ext in DATA_CODE_EXTENSIONS || mime == "application/json" ->
                SandboxArtifactKind.DATA_CODE
            ext in ARCHIVE_EXTENSIONS || mime == "application/zip" ->
                SandboxArtifactKind.ARCHIVE
            else ->
                SandboxArtifactKind.OTHER
        }
    }

    /**
     * Убирает дубликаты артефактов с одинаковым relativePath, оставляя самую свежую версию
     * в порядке последнего обновления (чтобы перезаписанный график не дублировался в ленте).
     */
    fun deduplicateLatest(artifacts: List<SandboxArtifact>): List<SandboxArtifact> {
        if (artifacts.size <= 1) return artifacts
        val ordered = LinkedHashMap<String, SandboxArtifact>(artifacts.size)
        for (art in artifacts) {
            val key = art.relativePath.ifBlank { art.absolutePath }
            if (key.isNotBlank()) {
                ordered[key] = art
            }
        }
        return ordered.values.toList()
    }

    /**
     * Кодирует список артефактов в компактный JSON-массив для хранения в Room.
     */
    fun encode(artifacts: List<SandboxArtifact>): String? {
        val clean = deduplicateLatest(artifacts)
        if (clean.isEmpty()) return null
        return buildString {
            append('[')
            clean.forEachIndexed { index, art ->
                if (index > 0) append(',')
                append('{')
                appendJsonField("relativePath", art.relativePath)
                append(',')
                appendJsonField("absolutePath", art.absolutePath)
                append(',')
                appendJsonField("name", art.name)
                append(',')
                append("\"sizeBytes\":")
                append(art.sizeBytes.coerceAtLeast(0L))
                append(',')
                append("\"lastModifiedMs\":")
                append(art.lastModifiedMs.coerceAtLeast(0L))
                append(',')
                appendJsonField("mimeType", art.mimeType)
                append('}')
            }
            append(']')
        }
    }

    /**
     * Декодирует JSON-массив артефактов из Room. На битом JSON возвращает пустой список.
     */
    fun decode(raw: String?): List<SandboxArtifact> {
        if (raw.isNullOrBlank()) return emptyList()
        val parsed = runCatching { MiniJsonReader(raw).readArtifactArray() }.getOrNull() ?: return emptyList()
        return deduplicateLatest(parsed)
    }

    private fun StringBuilder.appendJsonField(key: String, value: String) {
        append('"')
        appendJsonEscaped(key)
        append("\":\"")
        appendJsonEscaped(value)
        append('"')
    }

    private fun StringBuilder.appendJsonEscaped(value: String) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        append(String.format(Locale.US, "\\u%04x", ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
        }
    }

    private class MiniJsonReader(private val text: String) {
        private var pos = 0

        fun readArtifactArray(): List<SandboxArtifact> {
            skipWhitespace()
            if (pos >= text.length || text[pos] != '[') return emptyList()
            pos++
            val result = mutableListOf<SandboxArtifact>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return result
            }
            while (pos < text.length) {
                skipWhitespace()
                val obj = readObject()
                if (obj != null) {
                    val absolutePath = (obj["absolutePath"] as? String)?.trim().orEmpty()
                    val relativePath = (obj["relativePath"] as? String)?.trim().orEmpty()
                    val name = (obj["name"] as? String)?.trim().orEmpty()
                        .ifBlank { relativePath.substringAfterLast('/') }
                        .ifBlank { absolutePath.substringAfterLast('/') }
                    if (absolutePath.isNotEmpty() && name.isNotEmpty()) {
                        val mimeType = (obj["mimeType"] as? String)?.trim().orEmpty()
                            .ifBlank { SandboxWorkspaceManager.guessMimeType(name) }
                        val sizeBytes = (obj["sizeBytes"] as? Long)?.coerceAtLeast(0L) ?: 0L
                        val lastModifiedMs = (obj["lastModifiedMs"] as? Long)?.coerceAtLeast(0L) ?: 0L
                        result.add(
                            SandboxArtifact(
                                relativePath = relativePath.ifBlank { "output/$name" },
                                absolutePath = absolutePath,
                                name = name,
                                sizeBytes = sizeBytes,
                                lastModifiedMs = lastModifiedMs,
                                mimeType = mimeType
                            )
                        )
                    }
                }
                skipWhitespace()
                if (pos >= text.length) break
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        break
                    }
                    else -> break
                }
            }
            return result
        }

        private fun readObject(): Map<String, Any?>? {
            skipWhitespace()
            if (pos >= text.length || text[pos] != '{') {
                skipValue()
                return null
            }
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (pos < text.length) {
                skipWhitespace()
                val key = readString() ?: break
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') break
                pos++
                skipWhitespace()
                val value = readValue()
                map[key] = value
                skipWhitespace()
                if (pos >= text.length) break
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        break
                    }
                    else -> break
                }
            }
            return map
        }

        private fun readValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) return null
            return when (text[pos]) {
                '"' -> readString()
                '{', '[' -> {
                    skipValue()
                    null
                }
                't' -> {
                    if (text.startsWith("true", pos)) {
                        pos += 4
                        true
                    } else {
                        skipLiteral()
                        null
                    }
                }
                'f' -> {
                    if (text.startsWith("false", pos)) {
                        pos += 5
                        false
                    } else {
                        skipLiteral()
                        null
                    }
                }
                'n' -> {
                    if (text.startsWith("null", pos)) {
                        pos += 4
                    } else {
                        skipLiteral()
                    }
                    null
                }
                else -> readLong()
            }
        }

        private fun readString(): String? {
            if (pos >= text.length || text[pos] != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= text.length) return sb.toString()
                        when (val esc = text[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (pos + 4 <= text.length) {
                                    val hex = text.substring(pos, pos + 4).toIntOrNull(16)
                                    if (hex != null) {
                                        sb.append(hex.toChar())
                                        pos += 4
                                    }
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun readLong(): Long? {
            val start = pos
            if (pos < text.length && text[pos] == '-') pos++
            while (pos < text.length && text[pos].isDigit()) pos++
            if (pos < text.length && (text[pos] == '.' || text[pos] == 'e' || text[pos] == 'E')) {
                while (pos < text.length && text[pos] !in ",}] \t\r\n") pos++
                return text.substring(start, pos).toDoubleOrNull()?.toLong()
            }
            return text.substring(start, pos).toLongOrNull()
        }

        private fun skipValue() {
            skipWhitespace()
            if (pos >= text.length) return
            when (text[pos]) {
                '"' -> readString()
                '{' -> {
                    pos++
                    var depth = 1
                    while (pos < text.length && depth > 0) {
                        when (text[pos]) {
                            '"' -> readString()
                            '{' -> { depth++; pos++ }
                            '}' -> { depth--; pos++ }
                            else -> pos++
                        }
                    }
                }
                '[' -> {
                    pos++
                    var depth = 1
                    while (pos < text.length && depth > 0) {
                        when (text[pos]) {
                            '"' -> readString()
                            '[' -> { depth++; pos++ }
                            ']' -> { depth--; pos++ }
                            else -> pos++
                        }
                    }
                }
                else -> skipLiteral()
            }
        }

        private fun skipLiteral() {
            while (pos < text.length && text[pos] !in ",}] \t\r\n") pos++
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }
}
