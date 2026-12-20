package com.runner.app.data

import com.runner.app.util.AppLocale
import com.runner.app.util.tr
import java.util.Locale

/**
 * Компилятор записанной демонстрации в чистый параметризованный [UiMacro].
 *
 * Два режима:
 * 1. **С ИИ (one-shot):** модель один раз очищает шум, предлагает понятное название,
 *    выделяет динамические значения (`inputValue` / поисковые запросы / контакты)
 *    в параметры `{{key}}` и возвращает строгий JSON с сохранением точных `viewId` и координат.
 * 2. **Без ИИ ([buildDeterministicFallback]):** мгновенная локальная очистка дубликатов
 *    и шума с нулевым расходом токенов.
 */
object MacroCompiler {

    /**
     * Локальная очистка сырой ленты шагов: убирает подряд идущие дубликаты
     * `OPEN_APP` на тот же пакет и пустые шаги ввода.
     */
    fun cleanRawSteps(rawSteps: List<MacroStep>): List<MacroStep> {
        val out = mutableListOf<MacroStep>()
        for (step in rawSteps) {
            if (step.type == MacroActionType.TYPE_TEXT && step.inputValue.isBlank()) continue
            if (step.type == MacroActionType.OPEN_APP) {
                if (step.packageName.isBlank()) continue
                val prev = out.lastOrNull()
                if (prev != null && prev.type == MacroActionType.OPEN_APP && prev.packageName == step.packageName) {
                    continue
                }
            }
            // Если пользователь тапнул по EditText и сразу начал в него печатать,
            // убираем лишний дублирующий клик в тот же viewId — TYPE_TEXT сам сфокусирует поле.
            if (step.type == MacroActionType.TYPE_TEXT && out.isNotEmpty()) {
                val prev = out.last()
                val sameField = prev.type == MacroActionType.CLICK &&
                    prev.packageName == step.packageName &&
                    (
                        (prev.viewId.isNotEmpty() && prev.viewId == step.viewId) ||
                            (prev.className == "EditText" && prev.relX != null && step.relX != null &&
                                kotlin.math.abs(prev.relX - step.relX) < 0.08f &&
                                kotlin.math.abs((prev.relY ?: 0f) - (step.relY ?: 0f)) < 0.08f)
                        )
                if (sameField) {
                    out.removeAt(out.lastIndex)
                }
            }
            out += step
        }
        return out
    }

    /**
     * Строит системный и пользовательский промпт для одноразовой компиляции макроса моделью.
     */
    fun buildCompilePrompt(
        rawSteps: List<MacroStep>,
        userHint: String = "",
        existingSlugs: Set<String> = emptySet()
    ): Pair<String, String> {
        val cleaned = cleanRawSteps(rawSteps)
        val systemPrompt = if (AppLocale.isEnglish) {
            """
            You compile a recorded Android UI demonstration into a clean, deterministic, parameterized macro.
            Return ONLY a single valid JSON object (no markdown fences, no commentary).

            Required JSON schema:
            {
              "name": "Short human title (2-5 words)",
              "commandName": "short_ascii_slug",
              "description": "One concise sentence describing what this macro does",
              "params": [
                {"key": "param_key", "label": "Human label", "defaultValue": "recorded example"}
              ],
              "steps": [
                {
                  "sourceIndex": 0,
                  "type": "open_app|click|long_click|type_text|scroll|back|home|wait",
                  "inputValue": "optional templated text like {{message}}",
                  "text": "optional templated target text if dynamic, otherwise keep exact",
                  "note": "Short human label for this step"
                }
              ]
            }

            Rules:
            - ALWAYS keep "sourceIndex" pointing to the original step index (0-based) so exact packageName, viewId, contentDesc, className, relX, relY are preserved verbatim.
            - Remove obvious accidental taps or duplicate back-to-back noise, but NEVER invent nonexistent steps or change viewIds/packages.
            - Extract variable user input (typed messages, search queries, recipient names) into "params" and reference them with {{key}}. Keep static UI buttons (like "Search", "Send", "Settings") literal.
            - Write name, description, param labels, and step notes in crisp natural English.
            """.trimIndent()
        } else {
            """
            Ты компилируешь записанную пользователем демонстрацию действий на Android в чистый детерминированный параметризованный макрос.
            Верни ТОЛЬКО один валидный JSON-объект (без markdown-обёрток ``` и без пояснений).

            Схема JSON:
            {
              "name": "Короткое понятное название (2-5 слов)",
              "commandName": "short_ascii_slug",
              "description": "Одно короткое предложение, что делает макрос",
              "params": [
                {"key": "param_key", "label": "Подпись параметра", "defaultValue": "значение из записи"}
              ],
              "steps": [
                {
                  "sourceIndex": 0,
                  "type": "open_app|click|long_click|type_text|scroll|back|home|wait",
                  "inputValue": "текст для ввода или шаблон {{message}}",
                  "text": "текст элемента или шаблон {{contact}}, если он динамический",
                  "note": "Короткое понятное описание шага"
                }
              ]
            }

            Правила:
            - ОБЯЗАТЕЛЬНО указывай "sourceIndex" (индекс исходного шага с 0), чтобы точные packageName, viewId, contentDesc, className, relX, relY сохранились без искажений.
            - Можно убрать явный шум и случайные дублирующиеся нажатия, но НЕ выдумывай новые шаги и не меняй packageName/viewId.
            - Переменные пользовательские значения (введённый текст, поисковые запросы, имена контактов) вынеси в "params" и подставь через {{key}}. Статичные кнопки интерфейса («Поиск», «Отправить», «Настройки») оставляй как есть.
            - Названия, описания, подписи параметров и note пиши естественно и кратко по-русски.
            """.trimIndent()
        }

        val stepsJson = buildString {
            appendLine("[")
            cleaned.forEachIndexed { index, step ->
                append("  {\"index\": ").append(index)
                append(", \"type\": \"").append(step.type.wireName).append("\"")
                if (step.packageName.isNotEmpty()) append(", \"packageName\": \"").append(escape(step.packageName)).append("\"")
                if (step.viewId.isNotEmpty()) append(", \"viewId\": \"").append(escape(step.viewId)).append("\"")
                if (step.text.isNotEmpty()) append(", \"text\": \"").append(escape(step.text)).append("\"")
                if (step.contentDesc.isNotEmpty()) append(", \"contentDesc\": \"").append(escape(step.contentDesc)).append("\"")
                if (step.className.isNotEmpty()) append(", \"className\": \"").append(escape(step.className)).append("\"")
                if (step.inputValue.isNotEmpty()) append(", \"inputValue\": \"").append(escape(step.inputValue)).append("\"")
                if (step.scrollDirection.isNotEmpty()) append(", \"scrollDirection\": \"").append(escape(step.scrollDirection)).append("\"")
                if (step.relX != null && step.relY != null) {
                    append(String.format(Locale.US, ", \"rel\": [%.3f, %.3f]", step.relX, step.relY))
                }
                append("}")
                if (index < cleaned.lastIndex) append(",")
                appendLine()
            }
            append("]")
        }

        val userPrompt = buildString {
            if (userHint.isNotBlank()) {
                appendLine(tr("Цель сценария от пользователя: ${userHint.trim()}", "User goal hint: ${userHint.trim()}"))
                appendLine()
            }
            if (existingSlugs.isNotEmpty()) {
                appendLine(
                    tr(
                        "Занятые имена команд (выбери другое): ${existingSlugs.take(20).joinToString(", ")}",
                        "Taken command slugs (pick another): ${existingSlugs.take(20).joinToString(", ")}"
                    )
                )
                appendLine()
            }
            appendLine(tr("Записанные шаги:", "Recorded steps:"))
            append(stepsJson)
        }

        return systemPrompt to userPrompt
    }

    /**
     * Парсит ответ LLM и мёржит с исходными шагами по `sourceIndex`,
     * гарантируя сохранность `viewId`, `packageName`, `relX`, `relY`.
     * Если JSON битый — аккуратно откатывается на [buildDeterministicFallback].
     */
    fun parseCompiledResponse(
        llmResponse: String,
        rawSteps: List<MacroStep>,
        userHint: String = "",
        existingSlugs: Set<String> = emptySet()
    ): UiMacro {
        val cleaned = cleanRawSteps(rawSteps)
        val extracted = extractJsonObject(llmResponse)
        val map = extracted?.let { MacroJsonCodec.parseObjectMap(it) }
            ?: return buildDeterministicFallback(cleaned, userHint, existingSlugs)

        val fallback = buildDeterministicFallback(cleaned, userHint, existingSlugs)
        val name = (map["name"] as? String)?.trim().orEmpty().ifBlank { fallback.name }
        val rawSlug = (map["commandName"] as? String)?.trim().orEmpty().ifBlank { name }
        val slug = MacroParamResolver.uniqueSlug(rawSlug, existingSlugs)
        val description = (map["description"] as? String)?.trim().orEmpty().ifBlank { fallback.description }

        val parsedParams = (map["params"] as? List<*>)?.mapNotNull { entry ->
            val pm = entry as? Map<*, *> ?: return@mapNotNull null
            val key = MacroParamResolver.sanitizeSlug((pm["key"] as? String).orEmpty(), fallback = "")
            if (key.isEmpty()) return@mapNotNull null
            MacroParam(
                key = key,
                label = (pm["label"] as? String)?.trim().orEmpty().ifBlank { key },
                defaultValue = (pm["defaultValue"] as? String)?.trim().orEmpty()
            )
        }.orEmpty().distinctBy { it.key }

        val rawCompiledSteps = (map["steps"] as? List<*>)?.mapNotNull { entry ->
            val sm = entry as? Map<*, *> ?: return@mapNotNull null
            val srcIdx = when (val v = sm["sourceIndex"] ?: sm["index"]) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
            val base = if (srcIdx != null && srcIdx in cleaned.indices) {
                cleaned[srcIdx]
            } else {
                MacroJsonCodec.parseStepMap(sm)
            }
            val llmType = (sm["type"] as? String)?.let { MacroActionType.fromWireName(it) } ?: base.type
            val llmInput = (sm["inputValue"] as? String)?.takeIf { it.isNotEmpty() } ?: base.inputValue
            val llmText = (sm["text"] as? String)?.takeIf { it.isNotEmpty() } ?: base.text
            val llmNote = (sm["note"] as? String)?.trim().orEmpty().ifBlank { base.note }
            val llmScroll = (sm["scrollDirection"] as? String)?.trim().orEmpty().ifBlank { base.scrollDirection }
            val llmWait = when (val w = sm["waitMs"]) {
                is Number -> w.toLong().coerceIn(0L, 10_000L)
                else -> base.waitMs
            }
            base.copy(
                type = llmType,
                text = llmText,
                inputValue = llmInput,
                scrollDirection = llmScroll,
                waitMs = llmWait,
                note = llmNote
            )
        }.orEmpty()

        val finalSteps = if (rawCompiledSteps.isNotEmpty()) rawCompiledSteps else fallback.steps
        val usedKeys = MacroParamResolver.extractPlaceholders(finalSteps).toSet()
        // Оставляем только реально используемые параметры + добавляем недостающие плейсхолдеры.
        val mergedParams = buildList {
            val added = mutableSetOf<String>()
            for (p in parsedParams) {
                if (p.key in usedKeys && added.add(p.key)) add(p)
            }
            for (key in usedKeys) {
                if (added.add(key)) add(MacroParam(key = key, label = key))
            }
        }

        val startPkg = finalSteps.firstOrNull { it.packageName.isNotBlank() }?.packageName
            ?: fallback.startPackage

        return UiMacro(
            name = name,
            commandName = slug,
            description = description,
            startPackage = startPkg,
            params = mergedParams,
            steps = finalSteps
        )
    }

    /**
     * Мгновенное детерминированное сохранение макроса без обращения к LLM (0 токенов).
     * Автоматически выносит непустые шаги `TYPE_TEXT` в параметры `text_1`, `text_2`, ...
     */
    fun buildDeterministicFallback(
        rawSteps: List<MacroStep>,
        userHint: String = "",
        existingSlugs: Set<String> = emptySet()
    ): UiMacro {
        val cleaned = cleanRawSteps(rawSteps)
        val firstPkg = cleaned.firstOrNull { it.packageName.isNotBlank() }?.packageName.orEmpty()
        val appShort = firstPkg.substringAfterLast('.').replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
        }

        val params = mutableListOf<MacroParam>()
        var textCounter = 0
        val parameterizedSteps = cleaned.map { step ->
            if (step.type == MacroActionType.TYPE_TEXT && step.inputValue.isNotBlank() && !step.inputValue.contains("{{")) {
                textCounter++
                val key = if (textCounter == 1) "text" else "text_$textCounter"
                val label = if (textCounter == 1) {
                    tr("Текст", "Text")
                } else {
                    tr("Текст $textCounter", "Text $textCounter")
                }
                params += MacroParam(key = key, label = label, defaultValue = step.inputValue)
                step.copy(
                    inputValue = "{{$key}}",
                    note = step.note.ifBlank { tr("Ввести {{$key}}", "Type {{$key}}") }
                )
            } else {
                step.copy(note = step.note.ifBlank { step.displaySummary() })
            }
        }

        val defaultName = when {
            userHint.isNotBlank() -> userHint.trim().take(42)
            appShort.isNotBlank() -> tr("Сценарий $appShort", "$appShort macro")
            else -> tr("Новый макрос", "New macro")
        }
        val slug = MacroParamResolver.uniqueSlug(defaultName, existingSlugs)
        val description = when {
            userHint.isNotBlank() -> userHint.trim()
            appShort.isNotBlank() -> tr(
                "Записанный сценарий в $appShort (${parameterizedSteps.size} шагов)",
                "Recorded workflow in $appShort (${parameterizedSteps.size} steps)"
            )
            else -> tr(
                "Записанный сценарий (${parameterizedSteps.size} шагов)",
                "Recorded workflow (${parameterizedSteps.size} steps)"
            )
        }

        return UiMacro(
            name = defaultName,
            commandName = slug,
            description = description,
            startPackage = firstPkg,
            params = params,
            steps = parameterizedSteps
        )
    }

    /** Извлекает первый сбалансированный JSON-объект из ответа модели (убирая ```json ... ```). */
    internal fun extractJsonObject(raw: String): String? {
        val stripped = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = stripped.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until stripped.length) {
            val ch = stripped[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return stripped.substring(start, i + 1)
                    }
                }
            }
        }
        return null
    }

    private fun escape(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", " ")
        .replace("\r", " ")
}
