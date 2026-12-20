package com.runner.app.data

import com.runner.app.util.tr
import java.util.Locale
import java.util.UUID

/**
 * Типы действий UI-макроса (Обучение показом / Teach by Demonstration).
 */
enum class MacroActionType(val wireName: String) {
    OPEN_APP("open_app"),
    CLICK("click"),
    LONG_CLICK("long_click"),
    TYPE_TEXT("type_text"),
    SCROLL("scroll"),
    BACK("back"),
    HOME("home"),
    WAIT("wait");

    fun localizedLabel(): String = when (this) {
        OPEN_APP -> tr("Открыть приложение", "Open app")
        CLICK -> tr("Нажатие", "Tap")
        LONG_CLICK -> tr("Долгое нажатие", "Long press")
        TYPE_TEXT -> tr("Ввод текста", "Type text")
        SCROLL -> tr("Прокрутка", "Scroll")
        BACK -> tr("Назад", "Back")
        HOME -> tr("Домой", "Home")
        WAIT -> tr("Пауза", "Wait")
    }

    companion object {
        fun fromWireName(raw: String?): MacroActionType {
            val clean = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return entries.firstOrNull { it.wireName == clean || it.name.equals(clean, ignoreCase = true) }
                ?: CLICK
        }
    }
}

/**
 * Параметр скомпилированного макроса (например, `contact`, `message`, `query`).
 * Подставляется в шаблоны `{{key}}` в шагах перед воспроизведением.
 */
data class MacroParam(
    val key: String,
    val label: String,
    val defaultValue: String = ""
)

/**
 * Один шаг записанного или скомпилированного UI-макроса.
 * Хранит максимально надёжные идентификаторы (`viewId`, `text`, `contentDesc`,
 * относительные координаты `0f..1f`), чтобы детерминированно воспроизводиться без LLM.
 */
data class MacroStep(
    val type: MacroActionType,
    val packageName: String = "",
    val viewId: String = "",
    val text: String = "",
    val contentDesc: String = "",
    val className: String = "",
    val relX: Float? = null,
    val relY: Float? = null,
    val inputValue: String = "",
    val scrollDirection: String = "",
    val waitMs: Long = 0L,
    val note: String = ""
) {
    /** Короткое понятное описание шага для UI и оверлея воспроизведения. */
    fun displaySummary(): String {
        if (note.isNotBlank()) return note.trim()
        return when (type) {
            MacroActionType.OPEN_APP -> {
                val app = packageName.substringAfterLast('.').ifBlank { packageName }
                tr("Открыть $app", "Open $app")
            }
            MacroActionType.CLICK -> {
                val target = primaryLabel()
                if (target.isNotEmpty()) tr("Нажать «$target»", "Tap \"$target\"")
                else tr("Нажать на элемент", "Tap element")
            }
            MacroActionType.LONG_CLICK -> {
                val target = primaryLabel()
                if (target.isNotEmpty()) tr("Удерживать «$target»", "Long-press \"$target\"")
                else tr("Удерживать элемент", "Long-press element")
            }
            MacroActionType.TYPE_TEXT -> {
                val preview = inputValue.take(32)
                if (preview.isNotEmpty()) tr("Ввести «$preview»", "Type \"$preview\"")
                else tr("Ввести текст", "Type text")
            }
            MacroActionType.SCROLL -> {
                val dir = scrollDirection.ifBlank { "down" }
                val localizedDir = when (dir.lowercase(Locale.ROOT)) {
                    "up" -> tr("вверх", "up")
                    "left" -> tr("влево", "left")
                    "right" -> tr("вправо", "right")
                    else -> tr("вниз", "down")
                }
                tr("Прокрутить $localizedDir", "Scroll $localizedDir")
            }
            MacroActionType.BACK -> tr("Нажать «Назад»", "Press Back")
            MacroActionType.HOME -> tr("Перейти «Домой»", "Go Home")
            MacroActionType.WAIT -> {
                val sec = ((waitMs.coerceAtLeast(100L)) / 1000.0)
                tr(
                    "Подождать ${String.format(Locale.US, "%.1f", sec)} с",
                    "Wait ${String.format(Locale.US, "%.1f", sec)}s"
                )
            }
        }
    }

    fun primaryLabel(): String = when {
        text.isNotBlank() -> text.trim().take(36)
        contentDesc.isNotBlank() -> contentDesc.trim().take(36)
        viewId.isNotBlank() -> viewId.substringAfterLast('/').substringAfterLast(':').take(32)
        else -> ""
    }

    /** Есть ли у шага семантические якоря (viewId/текст/описание), а не только координаты. */
    fun hasSemanticAnchor(): Boolean =
        viewId.isNotBlank() || text.isNotBlank() || contentDesc.isNotBlank()
}

/**
 * Сохранённый пользовательский UI-макрос.
 */
data class UiMacro(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val commandName: String,
    val description: String = "",
    val startPackage: String = "",
    val params: List<MacroParam> = emptyList(),
    val steps: List<MacroStep> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val lastRunAt: Long = 0L,
    val runCount: Int = 0
)

/**
 * Утилиты нормализации слагов команд (`/macro <slug>`) и подстановки параметров `{{key}}`.
 */
object MacroParamResolver {

    private val PLACEHOLDER_REGEX = Regex("""\{\{\s*([a-zA-Z0-9_]+)\s*\}\}""")
    private val KEY_VALUE_REGEX = Regex("""([a-zA-Z0-9_]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|(\S+))""")
    private val TOKEN_REGEX = Regex(""""([^"]*)"|'([^']*)'|(\S+)""")

    private val TRANSLIT = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d",
        'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
        'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n",
        'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t",
        'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "",
        'э' to "e", 'ю' to "yu", 'я' to "ya"
    )

    /** Приводит имя макроса к аккуратному ASCII-слагу (`[a-z0-9_]{2,28}`). */
    fun sanitizeSlug(raw: String, fallback: String = "macro"): String {
        val sb = StringBuilder()
        var lastUnderscore = false
        for (ch in raw.trim().lowercase(Locale.ROOT)) {
            val mapped = TRANSLIT[ch]
            if (mapped != null) {
                if (mapped.isNotEmpty()) {
                    sb.append(mapped)
                    lastUnderscore = false
                }
            } else if (ch in 'a'..'z' || ch in '0'..'9') {
                sb.append(ch)
                lastUnderscore = false
            } else if (!lastUnderscore && sb.isNotEmpty()) {
                sb.append('_')
                lastUnderscore = true
            }
        }
        val clean = sb.toString().trim('_').take(28)
        return if (clean.length >= 2) clean else fallback
    }

    /** Гарантирует уникальность слага среди уже сохранённых макросов. */
    fun uniqueSlug(base: String, existingSlugs: Set<String>): String {
        val clean = sanitizeSlug(base)
        if (clean !in existingSlugs) return clean
        var suffix = 2
        while ("${clean}_$suffix" in existingSlugs) {
            suffix++
        }
        return "${clean}_$suffix"
    }

    /** Подставляет значения параметров вместо `{{key}}` в шаблонной строке. */
    fun substitute(template: String, values: Map<String, String>): String {
        if (template.isEmpty() || !template.contains("{{")) return template
        return PLACEHOLDER_REGEX.replace(template) { match ->
            val key = match.groupValues[1]
            values[key] ?: match.value
        }
    }

    /** Подставляет параметры в поля шага (`inputValue`, `text`, `contentDesc`, `note`). */
    fun resolveStep(step: MacroStep, values: Map<String, String>): MacroStep {
        if (values.isEmpty()) return step
        return step.copy(
            text = substitute(step.text, values),
            contentDesc = substitute(step.contentDesc, values),
            inputValue = substitute(step.inputValue, values),
            note = substitute(step.note, values)
        )
    }

    /** Извлекает список уникальных ключей `{{key}}`, встречающихся в шагах макроса. */
    fun extractPlaceholders(steps: List<MacroStep>): List<String> {
        val keys = LinkedHashSet<String>()
        for (step in steps) {
            for (field in listOf(step.inputValue, step.text, step.contentDesc)) {
                if (!field.contains("{{")) continue
                PLACEHOLDER_REGEX.findAll(field).forEach { m ->
                    val key = m.groupValues[1].trim()
                    if (key.isNotEmpty()) keys += key
                }
            }
        }
        return keys.toList()
    }

    /**
     * Разбирает аргументы команды `/macro <slug> ...`:
     * - Поддерживает именованные `key=value` / `key="два слова"`
     * - Если макрос имеет 1 параметр и передана просто строка без `=`, подставляет её в этот параметр
     * - Для нескольких позиционных аргументов раскладывает их по порядку `params`
     * - Незаданные параметры заполняет `defaultValue`.
     */
    fun parseCommandArgs(rawArgs: String, params: List<MacroParam>): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (p in params) {
            if (p.defaultValue.isNotEmpty()) {
                result[p.key] = p.defaultValue
            }
        }
        val trimmed = rawArgs.trim()
        if (trimmed.isEmpty() || params.isEmpty()) return result

        val kvMatches = KEY_VALUE_REGEX.findAll(trimmed).toList()
        if (kvMatches.isNotEmpty()) {
            for (m in kvMatches) {
                val key = m.groupValues[1]
                val value = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
                result[key] = value
            }
            return result
        }

        if (params.size == 1) {
            val unquoted = trimmed
                .removeSurrounding("\"")
                .removeSurrounding("'")
            result[params[0].key] = unquoted
            return result
        }

        val tokens = TOKEN_REGEX.findAll(trimmed).map { m ->
            m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
        }.toList()
        for (i in params.indices) {
            if (i < tokens.size) {
                result[params[i].key] = tokens[i]
            }
        }
        return result
    }
}

/**
 * Pure-Kotlin JSON-кодек для [UiMacro], [MacroParam] и [MacroStep].
 * Не зависит от `org.json`, поэтому одинаково работает на Android и в pure-JVM юнит-тестах.
 */
object MacroJsonCodec {

    fun encodeList(macros: List<UiMacro>): String = buildString {
        append('[')
        macros.forEachIndexed { idx, macro ->
            if (idx > 0) append(',')
            appendMacro(this, macro)
        }
        append(']')
    }

    fun encodeMacro(macro: UiMacro): String = buildString {
        appendMacro(this, macro)
    }

    fun decodeList(json: String): List<UiMacro> {
        val parsed = MiniJsonParser(json).parseValueOrNull() as? List<*> ?: return emptyList()
        return parsed.mapNotNull { item ->
            (item as? Map<*, *>)?.let { parseMacroMap(it) }
        }
    }

    fun decodeMacro(json: String): UiMacro? {
        val parsed = MiniJsonParser(json).parseValueOrNull() as? Map<*, *> ?: return null
        return parseMacroMap(parsed)
    }

    internal fun parseObjectMap(json: String): Map<String, Any?>? {
        @Suppress("UNCHECKED_CAST")
        return MiniJsonParser(json).parseValueOrNull() as? Map<String, Any?>
    }

    private fun appendMacro(sb: StringBuilder, m: UiMacro) {
        sb.append('{')
        appendField(sb, "id", m.id, first = true)
        appendField(sb, "name", m.name)
        appendField(sb, "commandName", m.commandName)
        appendField(sb, "description", m.description)
        appendField(sb, "startPackage", m.startPackage)
        sb.append(",\"params\":[")
        m.params.forEachIndexed { i, p ->
            if (i > 0) sb.append(',')
            sb.append('{')
            appendField(sb, "key", p.key, first = true)
            appendField(sb, "label", p.label)
            appendField(sb, "defaultValue", p.defaultValue)
            sb.append('}')
        }
        sb.append("],\"steps\":[")
        m.steps.forEachIndexed { i, s ->
            if (i > 0) sb.append(',')
            appendStep(sb, s)
        }
        sb.append("],\"createdAt\":").append(m.createdAt)
        sb.append(",\"lastRunAt\":").append(m.lastRunAt)
        sb.append(",\"runCount\":").append(m.runCount)
        sb.append('}')
    }

    private fun appendStep(sb: StringBuilder, s: MacroStep) {
        sb.append('{')
        appendField(sb, "type", s.type.wireName, first = true)
        if (s.packageName.isNotEmpty()) appendField(sb, "packageName", s.packageName)
        if (s.viewId.isNotEmpty()) appendField(sb, "viewId", s.viewId)
        if (s.text.isNotEmpty()) appendField(sb, "text", s.text)
        if (s.contentDesc.isNotEmpty()) appendField(sb, "contentDesc", s.contentDesc)
        if (s.className.isNotEmpty()) appendField(sb, "className", s.className)
        if (s.relX != null && s.relX.isFinite()) {
            sb.append(",\"relX\":").append(String.format(Locale.US, "%.4f", s.relX))
        }
        if (s.relY != null && s.relY.isFinite()) {
            sb.append(",\"relY\":").append(String.format(Locale.US, "%.4f", s.relY))
        }
        if (s.inputValue.isNotEmpty()) appendField(sb, "inputValue", s.inputValue)
        if (s.scrollDirection.isNotEmpty()) appendField(sb, "scrollDirection", s.scrollDirection)
        if (s.waitMs > 0L) sb.append(",\"waitMs\":").append(s.waitMs)
        if (s.note.isNotEmpty()) appendField(sb, "note", s.note)
        sb.append('}')
    }

    private fun appendField(sb: StringBuilder, key: String, value: String, first: Boolean = false) {
        if (!first) sb.append(',')
        sb.append('"').append(escapeJson(key)).append("\":\"").append(escapeJson(value)).append('"')
    }

    private fun escapeJson(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (ch.code < 0x20) {
                    append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    append(ch)
                }
            }
        }
    }

    private fun parseMacroMap(map: Map<*, *>): UiMacro? {
        val name = map.str("name").ifBlank { return null }
        val commandName = MacroParamResolver.sanitizeSlug(
            map.str("commandName").ifBlank { name }
        )
        val rawParams = map["params"] as? List<*> ?: emptyList<Any?>()
        val params = rawParams.mapNotNull { entry ->
            val pm = entry as? Map<*, *> ?: return@mapNotNull null
            val key = pm.str("key").trim()
            if (key.isEmpty()) return@mapNotNull null
            MacroParam(
                key = key,
                label = pm.str("label").ifBlank { key },
                defaultValue = pm.str("defaultValue")
            )
        }
        val rawSteps = map["steps"] as? List<*> ?: emptyList<Any?>()
        val steps = rawSteps.mapNotNull { entry ->
            val sm = entry as? Map<*, *> ?: return@mapNotNull null
            parseStepMap(sm)
        }
        return UiMacro(
            id = map.str("id").ifBlank { UUID.randomUUID().toString() },
            name = name,
            commandName = commandName,
            description = map.str("description"),
            startPackage = map.str("startPackage"),
            params = params,
            steps = steps,
            createdAt = map.long("createdAt", System.currentTimeMillis()),
            lastRunAt = map.long("lastRunAt", 0L),
            runCount = map.long("runCount", 0L).toInt().coerceAtLeast(0)
        )
    }

    internal fun parseStepMap(sm: Map<*, *>): MacroStep {
        val type = MacroActionType.fromWireName(sm.str("type"))
        return MacroStep(
            type = type,
            packageName = sm.str("packageName"),
            viewId = sm.str("viewId"),
            text = sm.str("text"),
            contentDesc = sm.str("contentDesc"),
            className = sm.str("className"),
            relX = sm.floatOrNull("relX")?.coerceIn(0f, 1f),
            relY = sm.floatOrNull("relY")?.coerceIn(0f, 1f),
            inputValue = sm.str("inputValue"),
            scrollDirection = sm.str("scrollDirection"),
            waitMs = sm.long("waitMs", 0L).coerceIn(0L, 10_000L),
            note = sm.str("note")
        )
    }

    private fun Map<*, *>.str(key: String): String =
        (this[key] as? String)?.trim() ?: ""

    private fun Map<*, *>.long(key: String, default: Long): Long = when (val v = this[key]) {
        is Number -> v.toLong()
        is String -> v.trim().toLongOrNull() ?: default
        else -> default
    }

    private fun Map<*, *>.floatOrNull(key: String): Float? = when (val v = this[key]) {
        is Number -> v.toFloat().takeIf { it.isFinite() }
        is String -> v.trim().toFloatOrNull()?.takeIf { it.isFinite() }
        else -> null
    }
}

/**
 * Минималистичный pure-Kotlin JSON-парсер (RFC 8259) без зависимости от Android `org.json`.
 */
private class MiniJsonParser(private val src: String) {
    private var pos = 0

    fun parseValueOrNull(): Any? {
        return try {
            skipWs()
            if (pos >= src.length) null else parseValue()
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseValue(): Any? {
        skipWs()
        if (pos >= src.length) throw IllegalArgumentException("Unexpected EOF")
        return when (val ch = src[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> expectLiteral("true", true)
            'f' -> expectLiteral("false", false)
            'n' -> expectLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> throw IllegalArgumentException("Unexpected char '$ch' at $pos")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        pos++ // '{'
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return map
        }
        while (pos < src.length) {
            skipWs()
            if (pos >= src.length || src[pos] != '"') throw IllegalArgumentException("Expected key at $pos")
            val key = parseString()
            skipWs()
            if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
            pos++
            val value = parseValue()
            map[key] = value
            skipWs()
            if (pos < src.length && src[pos] == ',') {
                pos++
                continue
            }
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            throw IllegalArgumentException("Expected ',' or '}' at $pos")
        }
        throw IllegalArgumentException("Unterminated object")
    }

    private fun parseArray(): List<Any?> {
        pos++ // '['
        val list = ArrayList<Any?>()
        skipWs()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return list
        }
        while (pos < src.length) {
            list += parseValue()
            skipWs()
            if (pos < src.length && src[pos] == ',') {
                pos++
                continue
            }
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            throw IllegalArgumentException("Expected ',' or ']' at $pos")
        }
        throw IllegalArgumentException("Unterminated array")
    }

    private fun parseString(): String {
        pos++ // '"'
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            if (ch == '"') return sb.toString()
            if (ch == '\\') {
                if (pos >= src.length) throw IllegalArgumentException("Bad escape")
                when (val esc = src[pos++]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (pos + 4 > src.length) throw IllegalArgumentException("Bad unicode escape")
                        val hex = src.substring(pos, pos + 4)
                        sb.append(hex.toInt(16).toChar())
                        pos += 4
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (src[pos] == '-') pos++
        while (pos < src.length && src[pos] in '0'..'9') pos++
        var isFloat = false
        if (pos < src.length && src[pos] == '.') {
            isFloat = true
            pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        val token = src.substring(start, pos)
        return if (isFloat) token.toDouble() else token.toLongOrNull() ?: token.toDouble()
    }

    private fun expectLiteral(expected: String, result: Any?): Any? {
        if (!src.startsWith(expected, pos)) throw IllegalArgumentException("Expected $expected at $pos")
        pos += expected.length
        return result
    }

    private fun skipWs() {
        while (pos < src.length && src[pos] <= ' ') pos++
    }
}
