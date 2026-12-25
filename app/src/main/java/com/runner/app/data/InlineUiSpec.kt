package com.runner.app.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Тональность бейджа или карточки в нативном виджете чата.
 */
enum class InlineUiTone {
    DEFAULT,
    ACCENT,
    POSITIVE,
    WARNING,
    NEGATIVE;

    companion object {
        fun from(raw: String?): InlineUiTone = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "accent", "primary", "info", "blue" -> ACCENT
            "positive", "success", "good", "green", "ok" -> POSITIVE
            "warning", "warn", "amber", "yellow" -> WARNING
            "negative", "error", "danger", "bad", "red" -> NEGATIVE
            else -> DEFAULT
        }
    }
}

enum class InlineChartType {
    BAR,
    LINE,
    PROGRESS;

    companion object {
        fun from(raw: String?): InlineChartType = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "line", "sparkline", "trend" -> LINE
            "progress", "horizontal", "hbar", "percent" -> PROGRESS
            else -> BAR
        }
    }
}

data class InlineCardItem(
    val label: String,
    val value: String,
    val detail: String = "",
    val badge: String = "",
    val tone: InlineUiTone = InlineUiTone.DEFAULT
)

data class InlineChartPoint(
    val label: String,
    val value: Double,
    val detail: String = ""
)

data class InlineChecklistItem(
    val id: String,
    val label: String,
    val detail: String = "",
    val checked: Boolean = false
)

data class InlineCalcInput(
    val id: String,
    val label: String,
    val min: Double,
    val max: Double,
    val step: Double,
    val defaultValue: Double,
    val unit: String = ""
)

data class InlineCalcOutput(
    val label: String,
    val formula: String,
    val unit: String = "",
    val decimals: Int = 2,
    val highlight: Boolean = false
)

data class InlineActionButton(
    val label: String,
    /** "send" — отправить [payload] в чат; "copy" — скопировать в буфер обмена. */
    val action: String = "send",
    val payload: String,
    val primary: Boolean = false
)

sealed class InlineUiBlock {
    abstract val title: String
    abstract val subtitle: String

    data class Cards(
        override val title: String,
        override val subtitle: String = "",
        val items: List<InlineCardItem>,
        val columns: Int = 2
    ) : InlineUiBlock()

    data class Chart(
        override val title: String,
        override val subtitle: String = "",
        val chartType: InlineChartType = InlineChartType.BAR,
        val unit: String = "",
        val points: List<InlineChartPoint>
    ) : InlineUiBlock()

    data class Checklist(
        override val title: String,
        override val subtitle: String = "",
        val items: List<InlineChecklistItem>
    ) : InlineUiBlock()

    data class Calculator(
        override val title: String,
        override val subtitle: String = "",
        val inputs: List<InlineCalcInput>,
        val outputs: List<InlineCalcOutput>
    ) : InlineUiBlock()

    data class Actions(
        override val title: String,
        override val subtitle: String = "",
        val buttons: List<InlineActionButton>
    ) : InlineUiBlock()
}

/**
 * Готовый распарсенный документ для нативного Compose-рендеринга прямо внутри сообщения.
 * Может содержать один виджет или композицию из нескольких блоков (до [MAX_BLOCKS]).
 */
data class InlineUiDocument(
    val title: String = "",
    val subtitle: String = "",
    val blocks: List<InlineUiBlock>,
    val footerActions: List<InlineActionButton> = emptyList()
)

/**
 * Чистый (без Android-зависимостей) парсер JSON-описаний `runner-ui`.
 *
 * Почему собственный мини-парсер вместо org.json:
 * - unit-тесты на JVM запускаются без Android-заглушек;
 * - мягко прощает мелкие огрехи LLM (хвостовые запятые, лишние пробелы);
 * - гарантирует жёсткие лимиты по размеру и глубине, чтобы битый ответ модели
 *   никогда не вешал UI и безопасно откатывался к обычному кодовому блоку.
 */
object InlineUiParser {

    const val MAX_JSON_CHARS = 32_768
    const val MAX_BLOCKS = 4
    const val MAX_ITEMS_PER_BLOCK = 16
    const val MAX_ACTIONS = 6
    const val MAX_TEXT_CHARS = 240

    private val SUPPORTED_LANGUAGES = setOf("runner-ui", "runner_ui", "runnerui", "ui", "widget")

    fun isInlineUiLanguage(language: String): Boolean =
        language.trim().lowercase(Locale.ROOT) in SUPPORTED_LANGUAGES

    fun parse(rawJson: String): InlineUiDocument? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_JSON_CHARS) return null
        if (!trimmed.startsWith("{")) return null

        val root = MiniJson.parseObject(trimmed) ?: return null
        val docTitle = root.str("title", maxLen = 100)
        val docSubtitle = root.str("subtitle", maxLen = 180)
        val footerActions = parseActionsList(root.arr("actions"))

        val rawBlocks = root.arr("blocks")
        if (rawBlocks != null) {
            val parsed = rawBlocks.mapNotNull { entry ->
                (entry as? Map<*, *>)?.let { parseBlock(it) }
            }.take(MAX_BLOCKS)
            if (parsed.isEmpty() && footerActions.isEmpty()) return null
            val finalBlocks = if (parsed.isEmpty()) {
                listOf(InlineUiBlock.Actions(docTitle, docSubtitle, footerActions))
            } else {
                parsed
            }
            return InlineUiDocument(
                title = docTitle,
                subtitle = docSubtitle,
                blocks = finalBlocks,
                footerActions = if (parsed.isEmpty()) emptyList() else footerActions
            )
        }

        val single = parseBlock(root) ?: return null
        val blockFooter = if (single is InlineUiBlock.Actions) emptyList() else footerActions
        return InlineUiDocument(
            title = "",
            subtitle = "",
            blocks = listOf(single),
            footerActions = blockFooter
        )
    }

    private fun parseBlock(obj: Map<*, *>): InlineUiBlock? {
        val type = obj.str("type", maxLen = 32).lowercase(Locale.ROOT)
        val title = obj.str("title", maxLen = 100)
        val subtitle = obj.str("subtitle", maxLen = 180)

        return when (type) {
            "cards", "compare", "metrics", "stats", "kpi" -> {
                val rawItems = obj.arr("items") ?: obj.arr("cards") ?: return null
                val items = rawItems.mapNotNull { item ->
                    val map = item as? Map<*, *> ?: return@mapNotNull null
                    val label = map.str("label", maxLen = 80).ifEmpty { map.str("title", maxLen = 80) }
                    val value = map.str("value", maxLen = 120)
                    if (label.isEmpty() && value.isEmpty()) return@mapNotNull null
                    InlineCardItem(
                        label = label,
                        value = value,
                        detail = map.str("detail", maxLen = MAX_TEXT_CHARS)
                            .ifEmpty { map.str("description", maxLen = MAX_TEXT_CHARS) },
                        badge = map.str("badge", maxLen = 40),
                        tone = InlineUiTone.from(map.str("tone", maxLen = 24))
                    )
                }.take(MAX_ITEMS_PER_BLOCK)
                if (items.isEmpty()) return null
                val explicitCols = obj.num("columns")?.toInt()
                val layout = obj.str("layout", maxLen = 16).lowercase(Locale.ROOT)
                val columns = when {
                    layout == "list" -> 1
                    explicitCols != null -> explicitCols.coerceIn(1, 2)
                    items.size == 1 -> 1
                    else -> 2
                }
                InlineUiBlock.Cards(title = title, subtitle = subtitle, items = items, columns = columns)
            }

            "chart", "graph", "plot", "bars" -> {
                val rawPoints = obj.arr("points") ?: obj.arr("series") ?: obj.arr("data") ?: return null
                val points = rawPoints.mapNotNull { item ->
                    val map = item as? Map<*, *> ?: return@mapNotNull null
                    val label = map.str("label", maxLen = 40).ifEmpty { map.str("x", maxLen = 40) }
                    val value = map.num("value") ?: map.num("y") ?: return@mapNotNull null
                    if (!value.isFinite()) return@mapNotNull null
                    InlineChartPoint(
                        label = label.ifEmpty { "•" },
                        value = value,
                        detail = map.str("detail", maxLen = 120)
                    )
                }.take(MAX_ITEMS_PER_BLOCK)
                if (points.isEmpty()) return null
                val chartType = InlineChartType.from(
                    obj.str("chartType", maxLen = 20)
                        .ifEmpty { obj.str("chart_type", maxLen = 20) }
                        .ifEmpty { obj.str("style", maxLen = 20) }
                )
                InlineUiBlock.Chart(
                    title = title,
                    subtitle = subtitle,
                    chartType = chartType,
                    unit = obj.str("unit", maxLen = 16),
                    points = points
                )
            }

            "checklist", "todo", "tasks" -> {
                val rawItems = obj.arr("items") ?: obj.arr("tasks") ?: return null
                val items = rawItems.mapIndexedNotNull { idx, entry ->
                    when (entry) {
                        is String -> {
                            val label = sanitizeInlineText(entry, MAX_TEXT_CHARS)
                            if (label.isEmpty()) null
                            else InlineChecklistItem(id = "item_$idx", label = label)
                        }
                        is Map<*, *> -> {
                            val label = entry.str("label", maxLen = MAX_TEXT_CHARS)
                                .ifEmpty { entry.str("text", maxLen = MAX_TEXT_CHARS) }
                            if (label.isEmpty()) null
                            else InlineChecklistItem(
                                id = entry.str("id", maxLen = 40).ifEmpty { "item_$idx" },
                                label = label,
                                detail = entry.str("detail", maxLen = MAX_TEXT_CHARS),
                                checked = entry.bool("checked") ?: entry.bool("done") ?: false
                            )
                        }
                        else -> null
                    }
                }.take(MAX_ITEMS_PER_BLOCK)
                if (items.isEmpty()) return null
                InlineUiBlock.Checklist(title = title, subtitle = subtitle, items = items)
            }

            "calculator", "sliders", "interactive", "formula" -> {
                val rawInputs = obj.arr("inputs") ?: obj.arr("sliders") ?: return null
                val rawOutputs = obj.arr("outputs") ?: obj.arr("results") ?: return null
                val inputs = rawInputs.mapIndexedNotNull { idx, entry ->
                    val map = entry as? Map<*, *> ?: return@mapIndexedNotNull null
                    val id = map.str("id", maxLen = 32)
                        .ifEmpty { map.str("name", maxLen = 32) }
                        .ifEmpty { "x$idx" }
                    if (!VALID_VAR_NAME.matches(id)) return@mapIndexedNotNull null
                    val label = map.str("label", maxLen = 80).ifEmpty { id }
                    val minVal = map.num("min") ?: 0.0
                    val maxVal = map.num("max") ?: 100.0
                    if (!minVal.isFinite() || !maxVal.isFinite() || maxVal <= minVal) return@mapIndexedNotNull null
                    val rawStep = map.num("step") ?: ((maxVal - minVal) / 100.0)
                    val step = if (rawStep.isFinite() && rawStep > 0.0) rawStep else (maxVal - minVal) / 100.0
                    val defVal = (map.num("default") ?: map.num("value") ?: minVal)
                        .let { if (it.isFinite()) it.coerceIn(minVal, maxVal) else minVal }
                    InlineCalcInput(
                        id = id,
                        label = label,
                        min = minVal,
                        max = maxVal,
                        step = step,
                        defaultValue = defVal,
                        unit = map.str("unit", maxLen = 16)
                    )
                }.take(8)
                val outputs = rawOutputs.mapNotNull { entry ->
                    val map = entry as? Map<*, *> ?: return@mapNotNull null
                    val label = map.str("label", maxLen = 80)
                    val formula = map.str("formula", maxLen = 200)
                        .ifEmpty { map.str("expr", maxLen = 200) }
                    if (label.isEmpty() || formula.isEmpty()) return@mapNotNull null
                    InlineCalcOutput(
                        label = label,
                        formula = formula,
                        unit = map.str("unit", maxLen = 16),
                        decimals = (map.num("decimals")?.toInt() ?: 2).coerceIn(0, 6),
                        highlight = map.bool("highlight") ?: false
                    )
                }.take(8)
                if (inputs.isEmpty() || outputs.isEmpty()) return null
                InlineUiBlock.Calculator(
                    title = title,
                    subtitle = subtitle,
                    inputs = inputs,
                    outputs = outputs
                )
            }

            "actions", "buttons", "choices" -> {
                val buttons = parseActionsList(obj.arr("buttons") ?: obj.arr("actions") ?: obj.arr("items"))
                if (buttons.isEmpty()) return null
                InlineUiBlock.Actions(title = title, subtitle = subtitle, buttons = buttons)
            }

            else -> null
        }
    }

    private fun parseActionsList(raw: List<*>?): List<InlineActionButton> {
        if (raw == null) return emptyList()
        return raw.mapNotNull { entry ->
            when (entry) {
                is String -> {
                    val text = sanitizeInlineText(entry, 80)
                    if (text.isEmpty()) null else InlineActionButton(label = text, action = "send", payload = text)
                }
                is Map<*, *> -> {
                    val label = entry.str("label", maxLen = 64).ifEmpty { entry.str("title", maxLen = 64) }
                    val payload = entry.str("payload", maxLen = 400)
                        .ifEmpty { entry.str("text", maxLen = 400) }
                        .ifEmpty { entry.str("message", maxLen = 400) }
                        .ifEmpty { label }
                    if (label.isEmpty() || payload.isEmpty()) return@mapNotNull null
                    val action = when (entry.str("action", maxLen = 16).lowercase(Locale.ROOT)) {
                        "copy" -> "copy"
                        else -> "send"
                    }
                    val style = entry.str("style", maxLen = 16).lowercase(Locale.ROOT)
                    InlineActionButton(
                        label = label,
                        action = action,
                        payload = payload,
                        primary = style == "primary" || entry.bool("primary") == true
                    )
                }
                else -> null
            }
        }.take(MAX_ACTIONS)
    }

    private val VALID_VAR_NAME = Regex("""^[A-Za-z_][A-Za-z0-9_]*$""")

    private fun sanitizeInlineText(raw: String, maxLen: Int): String {
        val clean = raw.replace('\r', ' ').replace('\n', ' ').trim()
        return if (clean.length <= maxLen) clean else clean.take(maxLen - 1).trimEnd() + "…"
    }

    private fun Map<*, *>.str(key: String, maxLen: Int = MAX_TEXT_CHARS): String {
        val value = this[key] ?: return ""
        val asText = when (value) {
            is String -> value
            is Number -> formatCompactNumber(value.toDouble())
            is Boolean -> value.toString()
            else -> return ""
        }
        return sanitizeInlineText(asText, maxLen)
    }

    private fun Map<*, *>.num(key: String): Double? = when (val value = this[key]) {
        is Number -> value.toDouble()
        is String -> value.trim().replace(',', '.').toDoubleOrNull()
        else -> null
    }

    private fun Map<*, *>.bool(key: String): Boolean? = when (val value = this[key]) {
        is Boolean -> value
        is String -> when (value.trim().lowercase(Locale.ROOT)) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> null
        }
        else -> null
    }

    private fun Map<*, *>.arr(key: String): List<*>? = this[key] as? List<*>

    fun formatCompactNumber(value: Double, maxDecimals: Int = 2): String {
        if (!value.isFinite()) return "—"
        val rounded = if (maxDecimals <= 0) {
            round(value)
        } else {
            val scale = 10.0.pow(maxDecimals)
            round(value * scale) / scale
        }
        val normalized = if (rounded == -0.0) 0.0 else rounded
        val longVal = normalized.toLong()
        if (abs(normalized - longVal.toDouble()) < 1e-9) {
            return longVal.toString()
        }
        return String.format(Locale.US, "%.${maxDecimals}f", normalized)
            .trimEnd('0')
            .trimEnd('.')
    }
}

/**
 * Безопасный вычислитель арифметических формул для нативных калькуляторов.
 *
 * Поддерживает `+ - * / ^`, унарный знак, скобки, переменные и безопасные функции
 * (`min`, `max`, `round`, `floor`, `ceil`, `abs`, `sqrt`, `pow`, `clamp`).
 * Не исполняет код, ограничен по длине выражения и глубине рекурсии.
 */
object SafeMathEvaluator {

    private const val MAX_EXPR_LENGTH = 256
    private const val MAX_DEPTH = 32

    fun evaluate(expression: String, variables: Map<String, Double>): Double? {
        if (expression.isBlank() || expression.length > MAX_EXPR_LENGTH) return null
        val parser = Parser(expression, variables)
        return try {
            val result = parser.parseExpression(0)
            parser.skipSpaces()
            if (!parser.isAtEnd() || !result.isFinite()) null else result
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(
        private val src: String,
        private val vars: Map<String, Double>
    ) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipSpaces() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun parseExpression(depth: Int): Double {
            if (depth > MAX_DEPTH) error("depth")
            var left = parseTerm(depth + 1)
            while (true) {
                skipSpaces()
                when {
                    match('+') -> left += parseTerm(depth + 1)
                    match('-') -> left -= parseTerm(depth + 1)
                    else -> return left
                }
            }
        }

        private fun parseTerm(depth: Int): Double {
            if (depth > MAX_DEPTH) error("depth")
            var left = parsePower(depth + 1)
            while (true) {
                skipSpaces()
                when {
                    match('*') -> left *= parsePower(depth + 1)
                    match('/') -> {
                        val right = parsePower(depth + 1)
                        if (right == 0.0) return Double.NaN
                        left /= right
                    }
                    else -> return left
                }
            }
        }

        private fun parsePower(depth: Int): Double {
            if (depth > MAX_DEPTH) error("depth")
            val base = parseUnary(depth + 1)
            skipSpaces()
            return if (match('^')) {
                val exp = parsePower(depth + 1)
                base.pow(exp)
            } else {
                base
            }
        }

        private fun parseUnary(depth: Int): Double {
            if (depth > MAX_DEPTH) error("depth")
            skipSpaces()
            return when {
                match('+') -> parseUnary(depth + 1)
                match('-') -> -parseUnary(depth + 1)
                else -> parsePrimary(depth + 1)
            }
        }

        private fun parsePrimary(depth: Int): Double {
            if (depth > MAX_DEPTH) error("depth")
            skipSpaces()
            if (isAtEnd()) error("eof")
            val ch = src[pos]
            if (ch == '(') {
                pos++
                val value = parseExpression(depth + 1)
                skipSpaces()
                if (!match(')')) error("missing )")
                return value
            }
            if (ch.isDigit() || ch == '.') {
                return parseNumber()
            }
            if (ch.isLetter() || ch == '_') {
                val ident = parseIdentifier()
                skipSpaces()
                if (match('(')) {
                    val args = mutableListOf<Double>()
                    skipSpaces()
                    if (!match(')')) {
                        while (true) {
                            args += parseExpression(depth + 1)
                            skipSpaces()
                            if (match(')')) break
                            if (!match(',')) error("expected ,")
                            if (args.size > 4) error("too many args")
                        }
                    }
                    return evalFunction(ident.lowercase(Locale.ROOT), args)
                }
                return when (ident.lowercase(Locale.ROOT)) {
                    "pi" -> Math.PI
                    "e" -> Math.E
                    else -> vars[ident] ?: error("unknown var $ident")
                }
            }
            error("unexpected char $ch")
        }

        private fun evalFunction(name: String, args: List<Double>): Double = when (name) {
            "abs" -> abs(args.single())
            "sqrt" -> sqrt(args.single())
            "round" -> round(args.single())
            "floor" -> floor(args.single())
            "ceil" -> ceil(args.single())
            "min" -> {
                require(args.size >= 2)
                args.reduce { a, b -> min(a, b) }
            }
            "max" -> {
                require(args.size >= 2)
                args.reduce { a, b -> max(a, b) }
            }
            "pow" -> {
                require(args.size == 2)
                args[0].pow(args[1])
            }
            "clamp" -> {
                require(args.size == 3)
                args[0].coerceIn(args[1], args[2])
            }
            else -> error("unknown fn $name")
        }

        private fun parseNumber(): Double {
            val start = pos
            var seenDot = false
            while (pos < src.length) {
                val c = src[pos]
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                    pos++
                } else {
                    break
                }
            }
            return src.substring(start, pos).toDouble()
        }

        private fun parseIdentifier(): String {
            val start = pos
            while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) {
                pos++
            }
            return src.substring(start, pos)
        }

        private fun match(expected: Char): Boolean {
            if (pos < src.length && src[pos] == expected) {
                pos++
                return true
            }
            return false
        }
    }
}

/**
 * Компактный чистый Kotlin JSON-парсер без зависимости от android/org.json.
 * Поддерживает объекты, массивы, строки с Unicode/escape-последовательностями,
 * числа, boolean, null и хвостовые запятые.
 */
internal object MiniJson {
    private const val MAX_DEPTH = 24

    fun parseObject(src: String): Map<*, *>? {
        val reader = Reader(src)
        return try {
            val value = reader.readValue(0)
            reader.skipWhitespace()
            if (reader.hasMore()) null else value as? Map<*, *>
        } catch (_: Exception) {
            null
        }
    }

    private class Reader(private val src: String) {
        private var pos = 0

        fun hasMore(): Boolean = pos < src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun readValue(depth: Int): Any? {
            if (depth > MAX_DEPTH) error("depth")
            skipWhitespace()
            if (!hasMore()) error("eof")
            return when (src[pos]) {
                '{' -> readObject(depth + 1)
                '[' -> readArray(depth + 1)
                '"' -> readString()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                '-', in '0'..'9' -> readNumber()
                else -> error("unexpected ${src[pos]}")
            }
        }

        private fun readObject(depth: Int): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (peek('}')) { // прощаем хвостовую запятую от LLM
                    pos++
                    return map
                }
                if (!peek('"')) error("expected key")
                val key = readString()
                skipWhitespace()
                if (!consume(':')) error("expected :")
                val value = readValue(depth)
                map[key] = value
                skipWhitespace()
                when {
                    consume(',') -> continue
                    consume('}') -> return map
                    else -> error("expected , or }")
                }
            }
        }

        private fun readArray(depth: Int): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                skipWhitespace()
                if (peek(']')) { // прощаем хвостовую запятую
                    pos++
                    return list
                }
                list += readValue(depth)
                skipWhitespace()
                when {
                    consume(',') -> continue
                    consume(']') -> return list
                    else -> error("expected , or ]")
                }
            }
        }

        private fun readString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) error("eof escape")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) error("bad unicode")
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            error("unterminated string")
        }

        private fun readNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (peek('.')) {
                isFloat = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (peek('e') || peek('E')) {
                isFloat = true
                pos++
                if (peek('+') || peek('-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLongOrNull() ?: token.toDouble()
        }

        private fun expect(lit: String) {
            if (!src.startsWith(lit, pos)) error("expected $lit")
            pos += lit.length
        }

        private fun peek(c: Char): Boolean = pos < src.length && src[pos] == c

        private fun consume(c: Char): Boolean {
            if (peek(c)) {
                pos++
                return true
            }
            return false
        }
    }
}

/**
 * Палитра текущей темы Runner, пробрасываемая в inline HTML/SVG мини-приложения
 * в виде CSS-переменных `--runner-*` и объекта `window.RunnerBridge.getTheme()`.
 */
data class WebAppThemePalette(
    val bg: String = "#0E1014",
    val surface: String = "#171A21",
    val surfaceAlt: String = "#20242E",
    val text: String = "#EDEDEF",
    val muted: String = "#9AA2B1",
    val accent: String = "#7AA2F7",
    val onAccent: String = "#0B1020",
    val border: String = "#2C3240",
    val isDark: Boolean = true
)

/**
 * Чистая (без Android-зависимостей) политика подготовки встроенных HTML/SVG
 * мини-приложений: заголовок, проброс CSS-переменных темы, JS-мост `window.RunnerBridge`
 * и санитизация сообщений от виджета обратно в чат.
 */
object WebAppRuntimePolicy {

    const val MIN_INLINE_HEIGHT_DP = 160
    const val DEFAULT_INLINE_HEIGHT_DP = 260
    const val MAX_INLINE_HEIGHT_DP = 440

    const val MAX_BRIDGE_SEND_CHARS = 1_000
    const val MAX_BRIDGE_COPY_CHARS = 4_000
    const val MAX_BRIDGE_TOAST_CHARS = 140

    private val TITLE_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val HEAD_OPEN_REGEX = Regex("""<head[^>]*>""", RegexOption.IGNORE_CASE)
    private val HTML_OPEN_REGEX = Regex("""<html[^>]*>""", RegexOption.IGNORE_CASE)

    fun extractTitle(markup: String, isSvg: Boolean): String {
        if (!isSvg) {
            val match = TITLE_REGEX.find(markup)
            val raw = match?.groupValues?.getOrNull(1)
                ?.let { HTML_TAG_REGEX.replace(it, " ") }
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                .orEmpty()
            if (raw.isNotEmpty()) {
                return if (raw.length <= 42) raw else raw.take(41).trimEnd() + "…"
            }
        }
        return if (isSvg) "SVG" else "HTML"
    }

    fun clampInlineHeightDp(requestedPx: Int): Int =
        requestedPx.coerceIn(MIN_INLINE_HEIGHT_DP, MAX_INLINE_HEIGHT_DP)

    fun sanitizeBridgeText(raw: String?, maxChars: Int): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                if (ch == '\n' || ch == '\r' || ch == '\t' || ch >= ' ') {
                    append(ch)
                }
            }
        }.trim()
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars)
    }

    /**
     * Формирует самодостаточный HTML с CSS-переменными темы Runner и безопасным
     * JS-мостом `window.RunnerBridge`.
     */
    fun buildThemedHtml(
        body: String,
        isSvg: Boolean,
        palette: WebAppThemePalette,
        includeBridgeShim: Boolean = true
    ): String {
        val injection = buildHeadInjection(palette, includeBridgeShim, isSvg)

        if (isSvg) {
            return buildString {
                appendLine("<!DOCTYPE html>")
                appendLine("<html><head>")
                appendLine("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">")
                appendLine(injection)
                appendLine("<style>")
                appendLine("  html, body { margin: 0; padding: 8px; height: 100%; background: var(--runner-surface); }")
                appendLine("  body { display: flex; align-items: center; justify-content: center; }")
                appendLine("  svg { max-width: 100%; max-height: 100%; width: auto; height: auto; }")
                appendLine("</style>")
                append("</head><body>")
                append(body)
                append("</body></html>")
            }
        }

        val trimmed = body.trimStart()
        val isFullDoc = trimmed.startsWith("<!doctype", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true)

        if (!isFullDoc) {
            return buildString {
                appendLine("<!DOCTYPE html>")
                appendLine("<html><head>")
                appendLine("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">")
                appendLine(injection)
                append("</head><body>")
                append(body)
                append("</body></html>")
            }
        }

        val viewportTag = if (body.contains("name=\"viewport\"", ignoreCase = true) ||
            body.contains("name='viewport'", ignoreCase = true)
        ) {
            ""
        } else {
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">"
        }

        val headMatch = HEAD_OPEN_REGEX.find(body)
        if (headMatch != null) {
            val insertPos = headMatch.range.last + 1
            return body.substring(0, insertPos) + "\n" + viewportTag + "\n" + injection + "\n" +
                body.substring(insertPos)
        }

        val htmlMatch = HTML_OPEN_REGEX.find(body)
        if (htmlMatch != null) {
            val insertPos = htmlMatch.range.last + 1
            return body.substring(0, insertPos) + "\n<head>$viewportTag\n$injection</head>\n" +
                body.substring(insertPos)
        }

        return "<head>$viewportTag\n$injection</head>\n$body"
    }

    private fun buildHeadInjection(
        palette: WebAppThemePalette,
        includeBridgeShim: Boolean,
        isSvg: Boolean
    ): String {
        val colorScheme = if (palette.isDark) "dark" else "light"
        val themeCss = """
            <style id="runner-theme-vars">
              :root {
                color-scheme: $colorScheme;
                --runner-bg: ${palette.bg};
                --runner-surface: ${palette.surface};
                --runner-surface-alt: ${palette.surfaceAlt};
                --runner-text: ${palette.text};
                --runner-muted: ${palette.muted};
                --runner-accent: ${palette.accent};
                --runner-on-accent: ${palette.onAccent};
                --runner-border: ${palette.border};
                --runner-radius: 12px;
                --bg: ${palette.bg};
                --surface: ${palette.surface};
                --text: ${palette.text};
                --muted: ${palette.muted};
                --accent: ${palette.accent};
                --border: ${palette.border};
              }
              *, *::before, *::after { box-sizing: border-box; }
              body {
                margin: ${if (isSvg) "0" else "12px"};
                background: var(--runner-surface);
                color: var(--runner-text);
                font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                font-size: 14px;
                line-height: 1.45;
              }
              button, input, select, textarea { font-family: inherit; }
            </style>
        """.trimIndent()

        if (!includeBridgeShim) return themeCss

        val themeJson = """{"bg":"${palette.bg}","surface":"${palette.surface}","surfaceAlt":"${palette.surfaceAlt}","text":"${palette.text}","muted":"${palette.muted}","accent":"${palette.accent}","onAccent":"${palette.onAccent}","border":"${palette.border}","isDark":${palette.isDark}}"""
        val bridgeJs = """
            <script id="runner-bridge-shim">
              (function() {
                if (window.RunnerBridge) return;
                var theme = $themeJson;
                function nativeCall(method, arg) {
                  try {
                    if (window.__RunnerNativeBridge && typeof window.__RunnerNativeBridge[method] === "function") {
                      if (arg === undefined) return window.__RunnerNativeBridge[method]();
                      return window.__RunnerNativeBridge[method](arg);
                    }
                  } catch (e) {}
                }
                window.RunnerBridge = Object.freeze({
                  sendMessage: function(text) { nativeCall("sendMessage", String(text == null ? "" : text)); },
                  copy: function(text) { nativeCall("copy", String(text == null ? "" : text)); },
                  toast: function(text) { nativeCall("toast", String(text == null ? "" : text)); },
                  expand: function() { nativeCall("expand"); },
                  setHeight: function(px) {
                    var n = Math.round(Number(px) || 0);
                    if (n > 0) nativeCall("setHeight", n);
                  },
                  getTheme: function() { return Object.assign({}, theme); }
                });
                var lastReported = 0;
                function reportHeight() {
                  try {
                    var b = document.body;
                    var d = document.documentElement;
                    if (!b || !d) return;
                    var h = Math.max(b.scrollHeight || 0, d.scrollHeight || 0);
                    if (h > 40 && Math.abs(h - lastReported) >= 8) {
                      lastReported = h;
                      nativeCall("setHeight", Math.round(h));
                    }
                  } catch (e) {}
                }
                window.addEventListener("load", function() {
                  reportHeight();
                  setTimeout(reportHeight, 120);
                  if (typeof ResizeObserver !== "undefined" && document.body) {
                    try {
                      new ResizeObserver(function() { reportHeight(); }).observe(document.body);
                    } catch (e) {}
                  }
                });
              })();
            </script>
        """.trimIndent()

        return "$themeCss\n$bridgeJs"
    }

    /** Короткая инструкция в системный промпт агента об использовании нативных виджетов и мини-приложений. */
    val SYSTEM_PROMPT_GUIDANCE: String =
        "ВИЗУАЛЬНЫЕ ВИДЖЕТЫ В ЧАТЕ: для сравнений, графиков, чек-листов, интерактивных калькуляторов со слайдерами или кнопок быстрого выбора " +
            "можешь вставлять компактный JSON-блок ```runner-ui``` (рендерится нативно без WebView): " +
            "{\"type\":\"cards|chart|checklist|calculator|actions\", \"title\":\"...\", ...}. " +
            "Поля: cards -> items:[{label,value,detail?,badge?,tone?:accent|positive|warning|negative}]; " +
            "chart -> chartType?:bar|line|progress, unit?, points:[{label,value,detail?}]; " +
            "checklist -> items:[{label,detail?,checked?}]; " +
            "calculator -> inputs:[{id,label,min,max,step,default,unit?}], outputs:[{label,formula,unit?,decimals?,highlight?}] (в formula: + - * / ^, min/max/round/sqrt/pow/clamp); " +
            "actions -> buttons:[{label,action?:send|copy,payload,primary?}]; " +
            "комбинирование: {\"title\":\"...\",\"blocks\":[...],\"actions\":[...]}. " +
            "Для сложных симуляций, игр и интерактивных диаграмм используй самодостаточный ```html``` или ```svg``` — " +
            "в них доступны CSS-переменные темы (--runner-bg, --runner-surface, --runner-text, --runner-muted, --runner-accent, --runner-border) " +
            "и JS-мост window.RunnerBridge ({sendMessage, copy, toast, expand, setHeight, getTheme}). " +
            "Используй виджеты только там, где визуал или интерактив реально помогают ответу."
}
