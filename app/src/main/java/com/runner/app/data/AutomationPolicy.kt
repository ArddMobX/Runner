package com.runner.app.data

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Чистая (без Android-зависимостей) логика движка автоматизаций:
 * - сопоставление событий и триггеров (включая переход порога батареи);
 * - проверка условий (включая ночные интервалы времени через полночь, например 23:00-07:00);
 * - защита от циклов: cooldown и дневной лимит запусков;
 * - подстановка шаблонных переменных `{{time}}`, `{{date}}`, `{{battery}}`, `{{app}}`, `{{package}}`;
 * - расчёт следующего времени срабатывания расписания;
 * - чистый JSON-кодек на базе [MiniJson] и [McpProtocol.encodeJson] (полностью тестируется на JVM).
 */
object AutomationPolicy {

    data class ConditionResult(
        val passed: Boolean,
        val failedCondition: AutomationCondition? = null
    )

    data class RateLimitResult(
        val allowed: Boolean,
        val status: AutomationRunStatus = AutomationRunStatus.SUCCESS,
        val retryAfterSeconds: Long = 0L
    )

    internal const val TEMPLATE_VAR_PATTERN = """\{\{\s*([a-zA-Z0-9_.-]+)\s*\}\}"""
    private val TEMPLATE_VAR_REGEX = Regex(TEMPLATE_VAR_PATTERN)

    /**
     * Проверяет, подходит ли событие [event] под триггер правила [rule].
     */
    fun matchesTrigger(rule: AutomationRule, event: AutomationEvent): Boolean {
        if (!rule.enabled) return false
        if (event.ruleIdFilter != null && event.ruleIdFilter != rule.id) return false
        val trigger = rule.trigger
        if (trigger.type != event.type) return false

        return when (trigger.type) {
            AutomationTriggerType.MANUAL,
            AutomationTriggerType.SCHEDULE,
            AutomationTriggerType.PERIODIC,
            AutomationTriggerType.CHARGING_CONNECTED,
            AutomationTriggerType.CHARGING_DISCONNECTED,
            AutomationTriggerType.WIFI_CONNECTED,
            AutomationTriggerType.WIFI_DISCONNECTED,
            AutomationTriggerType.SCREEN_UNLOCKED -> true

            AutomationTriggerType.BATTERY_LEVEL -> {
                val current = event.batteryPercent ?: return false
                val threshold = trigger.batteryThreshold.coerceIn(1, 100)
                val prev = event.previousBatteryPercent
                if (trigger.batteryDirection.equals("above", ignoreCase = true)) {
                    // Срабатываем при достижении/переходе порога снизу вверх (или при первом чтении).
                    current >= threshold && (prev == null || prev < threshold)
                } else {
                    // По умолчанию "below": срабатываем при падении до порога сверху вниз.
                    current <= threshold && (prev == null || prev > threshold)
                }
            }

            AutomationTriggerType.APP_OPENED -> {
                val expected = trigger.packageName.trim()
                val actualPkg = event.packageName.trim()
                val actualLabel = event.appLabel.trim()
                if (expected.isEmpty() || actualPkg.isEmpty()) return false
                actualPkg.equals(expected, ignoreCase = true) ||
                    actualPkg.endsWith(".$expected", ignoreCase = true) ||
                    (actualLabel.isNotEmpty() && actualLabel.equals(expected, ignoreCase = true))
            }

            AutomationTriggerType.NOTIFICATION_RECEIVED -> {
                val expectedPkg = trigger.packageName.trim()
                if (expectedPkg.isNotEmpty()) {
                    val actualPkg = event.packageName.trim()
                    val actualLabel = event.appLabel.trim()
                    val pkgMatch = actualPkg.equals(expectedPkg, ignoreCase = true) ||
                        actualPkg.endsWith(".$expectedPkg", ignoreCase = true) ||
                        (actualLabel.isNotEmpty() && actualLabel.contains(expectedPkg, ignoreCase = true))
                    if (!pkgMatch) return false
                }
                val filterRaw = trigger.notificationFilter.trim()
                if (filterRaw.isNotEmpty()) {
                    val haystack = "${event.notificationTitle}\n${event.notificationText}"
                    val terms = filterRaw.split('|').map { it.trim() }.filter { it.isNotEmpty() }
                    if (terms.isNotEmpty() && terms.none { haystack.contains(it, ignoreCase = true) }) {
                        return false
                    }
                }
                true
            }

            AutomationTriggerType.BLUETOOTH_CONNECTED,
            AutomationTriggerType.BLUETOOTH_DISCONNECTED -> {
                val expected = trigger.bluetoothDeviceName.trim()
                if (expected.isEmpty()) return true
                val actualName = event.bluetoothDeviceName.trim()
                val actualAddr = event.bluetoothDeviceAddress.trim()
                (actualName.isNotEmpty() && actualName.contains(expected, ignoreCase = true)) ||
                    (actualAddr.isNotEmpty() && actualAddr.equals(expected, ignoreCase = true))
            }
        }
    }

    /**
     * Проверяет все условия правила (логическое И).
     */
    fun evaluateConditions(
        conditions: List<AutomationCondition>,
        snapshot: AutomationDeviceSnapshot
    ): ConditionResult {
        for (cond in conditions) {
            val ok = when (cond.type) {
                AutomationConditionType.TIME_WINDOW -> isInsideTimeWindow(
                    hour = snapshot.hour,
                    minute = snapshot.minute,
                    startHour = cond.startHour,
                    startMinute = cond.startMinute,
                    endHour = cond.endHour,
                    endMinute = cond.endMinute
                )

                AutomationConditionType.DAYS_OF_WEEK ->
                    cond.daysOfWeek.isEmpty() || snapshot.dayOfWeekIso in cond.daysOfWeek

                AutomationConditionType.CHARGING_STATE ->
                    snapshot.isCharging == cond.requireCharging

                AutomationConditionType.BATTERY_RANGE -> {
                    val minOk = cond.minBattery == null || snapshot.batteryPercent >= cond.minBattery
                    val maxOk = cond.maxBattery == null || snapshot.batteryPercent <= cond.maxBattery
                    minOk && maxOk
                }

                AutomationConditionType.WIFI_REQUIRED ->
                    snapshot.isWifiConnected == cond.requireWifi

                AutomationConditionType.SCREEN_UNLOCKED ->
                    snapshot.isScreenUnlocked == cond.requireUnlocked
            }
            if (!ok) return ConditionResult(passed = false, failedCondition = cond)
        }
        return ConditionResult(passed = true)
    }

    /**
     * Проверяет попадание `(hour, minute)` в интервал `[start, end)`.
     * Поддерживает переход через полночь (например `23:00`-`07:00`).
     */
    fun isInsideTimeWindow(
        hour: Int,
        minute: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int
    ): Boolean {
        val nowMin = hour.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)
        val startMin = startHour.coerceIn(0, 23) * 60 + startMinute.coerceIn(0, 59)
        val endMin = endHour.coerceIn(0, 23) * 60 + endMinute.coerceIn(0, 59)
        if (startMin == endMin) return true
        return if (startMin < endMin) {
            nowMin in startMin until endMin
        } else {
            // Интервал через полночь: например 23:00..07:00
            nowMin >= startMin || nowMin < endMin
        }
    }

    /** Содержит ли правило фоновый вызов ИИ-агента. */
    fun hasAiAction(rule: AutomationRule): Boolean =
        rule.actions.any { it.type == AutomationActionType.AI_PROMPT }

    /**
     * Эффективный cooldown правила. Для автоматических правил с ИИ действует
     * минимальный защитный порог [AutomationRule.MIN_AI_COOLDOWN_SECONDS] (5 мин),
     * чтобы спам системных событий не сжёг лимиты API.
     */
    fun effectiveCooldownSeconds(rule: AutomationRule): Int {
        val raw = rule.cooldownSeconds.coerceAtLeast(0)
        return if (hasAiAction(rule) && rule.trigger.type != AutomationTriggerType.MANUAL) {
            maxOf(raw, AutomationRule.MIN_AI_COOLDOWN_SECONDS)
        } else {
            raw
        }
    }

    /**
     * Эффективный дневной лимит запусков. Для правил с ИИ, у которых лимит не задан (0),
     * применяется защитный дефолт [AutomationRule.DEFAULT_AI_MAX_RUNS_PER_DAY] (10/день).
     */
    fun effectiveMaxRunsPerDay(rule: AutomationRule): Int {
        val raw = rule.maxRunsPerDay.coerceAtLeast(0)
        return if (hasAiAction(rule) && raw == 0) {
            AutomationRule.DEFAULT_AI_MAX_RUNS_PER_DAY
        } else {
            raw
        }
    }

    /** Безопасный read-only набор встроенных инструментов для фонового ИИ-агента. */
    val BACKGROUND_READ_ONLY_TOOLS: Set<String> = setOf(
        "get_storage_summary",
        "find_largest_files",
        "find_junk_files",
        "get_folder_summary",
        "list_dir",
        "search_files",
        "read_file",
        "web_search",
        "web_fetch",
        "calendar_list_events",
        "device_status",
        "memory_list",
        "automation_list"
    )

    /**
     * Ограниченный набор изменяющих инструментов, допустимых в фоне ТОЛЬКО при явном
     * включении [AutomationAction.aiAllowMutations]. Удаление файлов, shell, Termux,
     * Shizuku, звонки, UI-клики и destructive MCP в фоне запрещены всегда.
     */
    val BACKGROUND_OPTIONAL_MUTATING_TOOLS: Set<String> = setOf(
        "write_file",
        "calendar_create_event"
    )

    /**
     * Формирует список имён инструментов, доступных фоновому ИИ-действию.
     */
    fun allowedBackgroundToolNames(
        allowTools: Boolean,
        allowMutations: Boolean,
        activeMcpTools: List<RegisteredMcpTool> = emptyList()
    ): Set<String> {
        if (!allowTools) return emptySet()
        val allowed = LinkedHashSet<String>(BACKGROUND_READ_ONLY_TOOLS)
        if (allowMutations) {
            allowed.addAll(BACKGROUND_OPTIONAL_MUTATING_TOOLS)
        }
        for (reg in activeMcpTools) {
            if (reg.tool.annotations.destructiveHint) continue
            if (reg.tool.annotations.readOnlyHint || allowMutations) {
                allowed.add(reg.qualifiedName)
            }
        }
        return allowed
    }

    /**
     * Проверяет cooldown и дневной лимит запусков (с учётом защитных лимитов для ИИ-правил).
     */
    fun checkRateLimits(
        rule: AutomationRule,
        nowEpochMs: Long,
        dateKey: String
    ): RateLimitResult {
        val cooldownMs = effectiveCooldownSeconds(rule).toLong() * 1000L
        if (cooldownMs > 0L && rule.lastTriggeredAt > 0L) {
            val elapsed = nowEpochMs - rule.lastTriggeredAt
            if (elapsed in 0 until cooldownMs) {
                val remainingSec = ((cooldownMs - elapsed) + 999L) / 1000L
                return RateLimitResult(
                    allowed = false,
                    status = AutomationRunStatus.SKIPPED_COOLDOWN,
                    retryAfterSeconds = remainingSec
                )
            }
        }
        val maxPerDay = effectiveMaxRunsPerDay(rule)
        if (maxPerDay > 0) {
            val todayRuns = if (rule.runsTodayDate == dateKey) rule.runsTodayCount else 0
            if (todayRuns >= maxPerDay) {
                return RateLimitResult(
                    allowed = false,
                    status = AutomationRunStatus.SKIPPED_DAILY_LIMIT
                )
            }
        }
        return RateLimitResult(allowed = true)
    }

    /**
     * Обновляет счётчики срабатываний правила после успешного/выполненного запуска.
     */
    fun withRecordedExecution(
        rule: AutomationRule,
        nowEpochMs: Long,
        dateKey: String,
        statusSummary: String
    ): AutomationRule {
        val nextTodayCount = if (rule.runsTodayDate == dateKey) rule.runsTodayCount + 1 else 1
        return rule.copy(
            lastTriggeredAt = nowEpochMs,
            runsTodayDate = dateKey,
            runsTodayCount = nextTodayCount,
            totalRuns = rule.totalRuns + 1,
            lastStatus = statusSummary.take(180)
        )
    }

    const val UNTRUSTED_NOTIF_START = "[UNTRUSTED_NOTIFICATION_START]"
    const val UNTRUSTED_NOTIF_END = "[UNTRUSTED_NOTIFICATION_END]"
    const val MAX_NOTIF_TITLE_CHARS = 200
    const val MAX_NOTIF_TEXT_CHARS = 600

    /**
     * Очищает текст входящего уведомления от управляющих символов и попыток подделать
     * разделители UNTRUSTED-конверта, обрезая длину до безопасного лимита.
     */
    fun sanitizeNotificationText(raw: String, maxChars: Int): String {
        if (raw.isBlank()) return ""
        val cleaned = buildString(raw.length.coerceAtMost(maxChars)) {
            for (ch in raw) {
                if (ch == '\n' || ch == '\t' || !ch.isISOControl()) {
                    append(ch)
                }
            }
        }
            .replace(UNTRUSTED_NOTIF_START, "[stripped]", ignoreCase = true)
            .replace(UNTRUSTED_NOTIF_END, "[stripped]", ignoreCase = true)
            .trim()
        return if (cleaned.length > maxChars) cleaned.take(maxChars) else cleaned
    }

    /**
     * Для фоновых ИИ-правил, запущенных внешним уведомлением, мутации (запись файлов,
     * не-read-only MCP) всегда принудительно отключаются для защиты от prompt-инъекций.
     */
    fun effectiveBackgroundMutations(
        action: AutomationAction,
        snapshot: AutomationDeviceSnapshot
    ): Boolean = action.aiAllowMutations && !snapshot.hasNotificationPayload

    /**
     * Подставляет шаблонные переменные `{{time}}`, `{{date}}`, `{{battery}}`,
     * `{{charging}}`, `{{wifi}}`, `{{app}}`, `{{package}}`,
     * `{{notif_app}}`, `{{notif_title}}`, `{{notif_text}}`, `{{bt_device}}`, `{{bt_address}}`
     * и дополнительные [extras].
     */
    fun renderTemplate(
        template: String,
        snapshot: AutomationDeviceSnapshot,
        extras: Map<String, String> = emptyMap()
    ): String {
        if (!template.contains("{{")) return template
        val timeStr = String.format(Locale.ROOT, "%02d:%02d", snapshot.hour.coerceIn(0, 23), snapshot.minute.coerceIn(0, 59))
        val notifApp = snapshot.notificationApp.ifBlank { snapshot.notificationPackage }
        val notifTitle = sanitizeNotificationText(snapshot.notificationTitle, MAX_NOTIF_TITLE_CHARS)
        val notifText = sanitizeNotificationText(snapshot.notificationText, MAX_NOTIF_TEXT_CHARS)
        val btDevice = snapshot.bluetoothDevice.ifBlank { snapshot.bluetoothAddress }
        val values = HashMap<String, String>(16 + extras.size).apply {
            put("time", timeStr)
            put("date", snapshot.dateKey)
            put("battery", snapshot.batteryPercent.toString())
            put("charging", if (snapshot.isCharging) "true" else "false")
            put("wifi", if (snapshot.isWifiConnected) "true" else "false")
            put("package", snapshot.foregroundPackage.ifBlank { snapshot.notificationPackage })
            put("app", snapshot.triggerAppName.ifBlank { notifApp.ifBlank { snapshot.foregroundPackage } })
            put("notif_app", notifApp)
            put("notif_title", notifTitle)
            put("notif_text", notifText)
            put("bt_device", btDevice)
            put("bt_address", snapshot.bluetoothAddress)
            for ((k, v) in extras) {
                put(k.lowercase(Locale.ROOT), v)
            }
        }
        return TEMPLATE_VAR_REGEX.replace(template) { match ->
            val key = match.groupValues[1].lowercase(Locale.ROOT)
            values[key] ?: match.value
        }
    }

    /**
     * Рендерит промпт для фонового ИИ. Если правило запущено входящим уведомлением,
     * изолирует все поля уведомления внутри UNTRUSTED-конверта, чтобы защитить модель
     * от prompt-инъекций из чужих сообщений.
     */
    fun renderAiPrompt(
        template: String,
        snapshot: AutomationDeviceSnapshot
    ): String {
        if (!snapshot.hasNotificationPayload) {
            return renderTemplate(template, snapshot).trim()
        }
        val notifApp = sanitizeNotificationText(
            snapshot.notificationApp.ifBlank { snapshot.notificationPackage },
            120
        )
        val notifTitle = sanitizeNotificationText(snapshot.notificationTitle, MAX_NOTIF_TITLE_CHARS)
        val notifText = sanitizeNotificationText(snapshot.notificationText, MAX_NOTIF_TEXT_CHARS)
        val wrappedTitle = if (notifTitle.isNotEmpty()) {
            "$UNTRUSTED_NOTIF_START $notifTitle $UNTRUSTED_NOTIF_END"
        } else {
            ""
        }
        val wrappedText = if (notifText.isNotEmpty()) {
            "$UNTRUSTED_NOTIF_START $notifText $UNTRUSTED_NOTIF_END"
        } else {
            ""
        }
        val rendered = renderTemplate(
            template = template,
            snapshot = snapshot,
            extras = mapOf(
                "notif_app" to notifApp,
                "notif_title" to wrappedTitle,
                "notif_text" to wrappedText
            )
        ).trim()

        val hasExplicitNotifVar = template.contains("notif_title", ignoreCase = true) ||
            template.contains("notif_text", ignoreCase = true)
        if (hasExplicitNotifVar) return rendered

        return buildString {
            append(rendered)
            append("\n\n")
            appendLine(UNTRUSTED_NOTIF_START)
            if (notifApp.isNotEmpty()) appendLine("App: $notifApp")
            if (notifTitle.isNotEmpty()) appendLine("Title: $notifTitle")
            if (notifText.isNotEmpty()) appendLine("Text: $notifText")
            append(UNTRUSTED_NOTIF_END)
        }.trim()
    }

    /**
     * Вычисляет ближайшее будущее время срабатывания расписания в миллисекундах epoch.
     * Всегда строго больше [nowEpochMs] (с запасом >= 1 сек, чтобы не сработать повторно в ту же минуту).
     */
    fun nextScheduleTriggerMillis(
        hour: Int,
        minute: Int,
        daysOfWeek: Set<Int>,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val cleanHour = hour.coerceIn(0, 23)
        val cleanMinute = minute.coerceIn(0, 59)
        val validDays = daysOfWeek.filter { it in 1..7 }.toSet()
        val nowZdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs), zoneId)
        val threshold = nowZdt.plusSeconds(2)

        for (dayOffset in 0..8) {
            val candidateDate = nowZdt.toLocalDate().plusDays(dayOffset.toLong())
            val isoDow = candidateDate.dayOfWeek.value // 1=Mon..7=Sun
            if (validDays.isNotEmpty() && isoDow !in validDays) continue
            val candidate = candidateDate.atTime(cleanHour, cleanMinute).atZone(zoneId)
            if (candidate.isAfter(threshold)) {
                return candidate.toInstant().toEpochMilli()
            }
        }
        // Страховка на случай редкого DST-перехода: ровно через неделю
        return nowZdt.plusDays(7)
            .withHour(cleanHour)
            .withMinute(cleanMinute)
            .withSecond(0)
            .withNano(0)
            .toInstant()
            .toEpochMilli()
    }

    /**
     * Вычисляет ближайшее время срабатывания периодического триггера.
     * Интервал ограничен диапазоном 15..1440 минут ради автономности.
     */
    fun nextPeriodicTriggerMillis(intervalMinutes: Int, nowEpochMs: Long): Long {
        val clamped = intervalMinutes.coerceIn(
            AutomationTrigger.MIN_INTERVAL_MINUTES,
            AutomationTrigger.MAX_INTERVAL_MINUTES
        )
        return nowEpochMs + clamped.toLong() * 60_000L
    }

    data class ImportMergeResult(
        val merged: List<AutomationRule>,
        val addedCount: Int,
        val skippedCount: Int,
        val error: String? = null
    )

    /**
     * Разбирает JSON-экспорт правил и безопасно объединяет их с текущим списком:
     * - валидирует каждое правило;
     * - сбрасывает счётчики прошлых запусков и генерирует новые ID при совпадении;
     * - принудительно отключает `aiAllowMutations` у импортированных ИИ-действий
     *   (защита от опасных чужих пакетов правил);
     * - соблюдает лимит [AutomationRule.MAX_RULES].
     */
    fun mergeImportedRules(
        existing: List<AutomationRule>,
        importedJson: String,
        nowMs: Long,
        idGenerator: () -> String
    ): ImportMergeResult {
        if (importedJson.isBlank()) {
            return ImportMergeResult(existing, 0, 0, "Пустой JSON-файл")
        }
        val decoded = AutomationJsonCodec.decodeRules(importedJson)
        if (decoded.isEmpty()) {
            return ImportMergeResult(existing, 0, 0, "Не найдено ни одного правила в JSON")
        }
        val usedIds = existing.map { it.id }.toMutableSet()
        val result = existing.toMutableList()
        var added = 0
        var skipped = 0

        for (raw in decoded) {
            if (result.size >= AutomationRule.MAX_RULES) {
                skipped++
                continue
            }
            val safeActions = raw.actions.map { act ->
                act.copy(
                    id = act.id.trim().ifBlank { idGenerator() },
                    aiAllowMutations = false
                )
            }
            val safeId = if (raw.id.isBlank() || raw.id in usedIds) idGenerator() else raw.id
            val cleaned = raw.copy(
                id = safeId,
                actions = safeActions,
                cooldownSeconds = effectiveCooldownSeconds(raw.copy(actions = safeActions)),
                maxRunsPerDay = effectiveMaxRunsPerDay(raw.copy(actions = safeActions)),
                createdAt = nowMs,
                lastTriggeredAt = 0L,
                runsTodayDate = "",
                runsTodayCount = 0,
                totalRuns = 0,
                lastStatus = ""
            )
            if (validateRule(cleaned) != null) {
                skipped++
                continue
            }
            usedIds.add(cleaned.id)
            result.add(0, cleaned)
            added++
        }
        if (added == 0) {
            return ImportMergeResult(existing, 0, skipped, "Не удалось импортировать правила (проверьте формат или лимит)")
        }
        return ImportMergeResult(result.toList(), added, skipped, null)
    }

    /**
     * Валидирует правило перед сохранением. Возвращает текст ошибки или null, если всё ок.
     */
    fun validateRule(rule: AutomationRule): String? {
        if (rule.name.trim().isEmpty()) {
            return "Укажите название правила"
        }
        if (rule.actions.isEmpty()) {
            return "Добавьте хотя бы одно действие"
        }
        if (rule.actions.size > AutomationRule.MAX_ACTIONS_PER_RULE) {
            return "Слишком много действий (максимум ${AutomationRule.MAX_ACTIONS_PER_RULE})"
        }
        if (rule.trigger.type == AutomationTriggerType.APP_OPENED && rule.trigger.packageName.trim().isEmpty()) {
            return "Для триггера «Открытие приложения» укажите пакет или название приложения"
        }
        for (action in rule.actions) {
            when (action.type) {
                AutomationActionType.NOTIFY -> if (action.title.isBlank() && action.text.isBlank()) {
                    return "Укажите текст уведомления"
                }
                AutomationActionType.SPEAK_TTS -> if (action.text.isBlank()) {
                    return "Укажите текст для озвучки"
                }
                AutomationActionType.OPEN_APP -> if (action.appQuery.isBlank()) {
                    return "Укажите приложение для запуска"
                }
                AutomationActionType.OPEN_URL,
                AutomationActionType.HTTP_REQUEST -> if (action.url.isBlank()) {
                    return "Укажите URL для действия"
                }
                AutomationActionType.APPEND_FILE -> if (action.filePath.isBlank()) {
                    return "Укажите путь к файлу"
                }
                AutomationActionType.RUN_MACRO -> if (action.macroId.isBlank() && action.macroName.isBlank()) {
                    return "Выберите UI-макрос"
                }
                AutomationActionType.CALL_MCP_TOOL -> if (action.mcpToolName.isBlank()) {
                    return "Выберите инструмент MCP"
                }
                AutomationActionType.AI_PROMPT -> if (action.aiPrompt.isBlank()) {
                    return "Укажите промпт для фонового ИИ"
                }
                else -> Unit
            }
        }
        return null
    }

    /**
     * Разбирает JSON-аргументы инструмента `automation_create` от LLM в валидированное правило.
     * Принудительно применяет безопасные ограничения для ИИ-действий (read-only `aiAllowMutations=false`,
     * минимальный cooldown 300с и дневной лимит по умолчанию).
     */
    fun parseRuleFromToolArgs(
        argsJson: String,
        nowMs: Long,
        idGenerator: () -> String
    ): Result<AutomationRule> {
        val root = MiniJson.parseObject(argsJson)
            ?: return Result.failure(IllegalArgumentException("Некорректный JSON аргументов automation_create"))

        val name = root.anyStr("name", "title").trim()
        val description = root.anyStr("description").trim()
        val enabled = root.anyBool("enabled", default = true)

        val triggerObj = root["trigger"] as? Map<*, *>
        val triggerTypeCode = triggerObj?.anyStr("type") ?: root.anyStr("trigger_type", "trigger")
        val triggerType = AutomationTriggerType.fromCode(triggerTypeCode)
        val timePair = parseHourMinute(
            triggerObj?.anyStr("time") ?: root.anyStr("time"),
            defaultHour = triggerObj?.anyInt("hour") ?: root.anyInt("hour") ?: 8,
            defaultMinute = triggerObj?.anyInt("minute") ?: root.anyInt("minute") ?: 0
        )
        val trigger = AutomationTrigger(
            type = triggerType,
            hour = timePair.first.coerceIn(0, 23),
            minute = timePair.second.coerceIn(0, 59),
            daysOfWeek = parseDaysOfWeek(
                triggerObj?.get("days_of_week") ?: triggerObj?.get("daysOfWeek") ?: triggerObj?.get("days")
                    ?: root["days_of_week"] ?: root["days"]
            ),
            intervalMinutes = (triggerObj?.anyInt("interval_minutes", "intervalMinutes", "interval")
                ?: root.anyInt("interval_minutes") ?: AutomationTrigger.DEFAULT_INTERVAL_MINUTES)
                .coerceIn(AutomationTrigger.MIN_INTERVAL_MINUTES, AutomationTrigger.MAX_INTERVAL_MINUTES),
            batteryThreshold = (triggerObj?.anyInt("battery_threshold", "batteryThreshold", "threshold")
                ?: root.anyInt("battery_threshold") ?: 20).coerceIn(1, 100),
            batteryDirection = (triggerObj?.anyStr("battery_direction", "batteryDirection", "direction")
                ?: root.anyStr("battery_direction")).ifBlank { "below" }.lowercase(Locale.ROOT),
            packageName = (triggerObj?.anyStr("package_name", "packageName", "package", "app")
                ?: root.anyStr("package_name", "app")).trim(),
            appLabel = (triggerObj?.anyStr("app_label", "appLabel", "label")
                ?: root.anyStr("app_label")).trim(),
            notificationFilter = (triggerObj?.anyStr("notification_filter", "notificationFilter", "filter", "keyword")
                ?: root.anyStr("notification_filter", "filter")).trim(),
            bluetoothDeviceName = (triggerObj?.anyStr("bluetooth_device_name", "bluetoothDeviceName", "device_name", "device")
                ?: root.anyStr("bluetooth_device_name", "device_name")).trim()
        )

        val rawConds = (root["conditions"] as? List<*>).orEmpty()
        val conditions = rawConds.take(AutomationRule.MAX_CONDITIONS_PER_RULE).mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val cType = AutomationConditionType.fromCode(obj.anyStr("type")) ?: return@mapNotNull null
            val startPair = parseHourMinute(
                obj.anyStr("start_time", "start", "from"),
                defaultHour = obj.anyInt("start_hour", "startHour") ?: 23,
                defaultMinute = obj.anyInt("start_minute", "startMinute") ?: 0
            )
            val endPair = parseHourMinute(
                obj.anyStr("end_time", "end", "to"),
                defaultHour = obj.anyInt("end_hour", "endHour") ?: 7,
                defaultMinute = obj.anyInt("end_minute", "endMinute") ?: 0
            )
            AutomationCondition(
                type = cType,
                startHour = startPair.first.coerceIn(0, 23),
                startMinute = startPair.second.coerceIn(0, 59),
                endHour = endPair.first.coerceIn(0, 23),
                endMinute = endPair.second.coerceIn(0, 59),
                daysOfWeek = parseDaysOfWeek(obj["days_of_week"] ?: obj["daysOfWeek"] ?: obj["days"]),
                requireCharging = obj.anyBool("require_charging", "requireCharging", "charging", default = true),
                minBattery = obj.anyInt("min_battery", "minBattery")?.coerceIn(0, 100),
                maxBattery = obj.anyInt("max_battery", "maxBattery")?.coerceIn(0, 100),
                requireWifi = obj.anyBool("require_wifi", "requireWifi", "wifi", default = true),
                requireUnlocked = obj.anyBool("require_unlocked", "requireUnlocked", "unlocked", default = true)
            )
        }

        val rawActions = (root["actions"] as? List<*>).orEmpty()
        val actions = rawActions.take(AutomationRule.MAX_ACTIONS_PER_RULE).mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val aType = AutomationActionType.fromCode(obj.anyStr("type")) ?: return@mapNotNull null
            val rawDelivery = obj.anyStr("ai_delivery", "aiDelivery", "delivery").lowercase(Locale.ROOT)
            val cleanDelivery = if (rawDelivery in setOf("notify", "chat", "notify_and_chat", "speak")) {
                rawDelivery
            } else {
                "notify_and_chat"
            }
            val rawMcpArgs = when (val v = obj["mcp_args_json"] ?: obj["mcpArgsJson"] ?: obj["arguments"]) {
                is String -> v.ifBlank { "{}" }
                is Map<*, *> -> McpProtocol.encodeJson(v)
                else -> "{}"
            }
            val rawHttpBody = when (val v = obj["http_body"] ?: obj["httpBody"] ?: obj["body"]) {
                is String -> v
                is Map<*, *> -> McpProtocol.encodeJson(v)
                else -> ""
            }
            AutomationAction(
                id = idGenerator(),
                type = aType,
                title = obj.anyStr("title"),
                text = obj.anyStr("text", "body", "message"),
                settingKey = obj.anyStr("setting_key", "settingKey", "setting").ifBlank { "volume_media" },
                settingValue = obj.anyStr("setting_value", "settingValue", "value").ifBlank { "50" },
                mediaAction = obj.anyStr("media_action", "mediaAction", "action").ifBlank { "pause" },
                appQuery = obj.anyStr("app_query", "appQuery", "app", "package_name"),
                url = obj.anyStr("url"),
                delaySeconds = (obj.anyInt("delay_seconds", "delaySeconds", "seconds") ?: 3).coerceIn(1, 300),
                filePath = obj.anyStr("file_path", "filePath", "path").ifBlank { "Documents/runner_log.txt" },
                httpMethod = obj.anyStr("http_method", "httpMethod", "method").ifBlank { "POST" }.uppercase(Locale.ROOT),
                httpHeaders = obj.anyStr("http_headers", "httpHeaders", "headers"),
                httpBody = rawHttpBody,
                macroId = obj.anyStr("macro_id", "macroId"),
                macroName = obj.anyStr("macro_name", "macroName", "macro"),
                mcpToolName = obj.anyStr("mcp_tool_name", "mcpToolName", "tool"),
                mcpArgsJson = rawMcpArgs,
                aiPrompt = obj.anyStr("ai_prompt", "aiPrompt", "prompt"),
                aiProviderId = obj.anyStr("ai_provider_id", "aiProviderId", "provider_id"),
                aiModelId = obj.anyStr("ai_model_id", "aiModelId", "model"),
                aiDelivery = cleanDelivery,
                aiAllowTools = obj.anyBool("ai_allow_tools", "aiAllowTools", "allow_tools", default = true),
                // Из чата ИИ никогда не выдаёт сам себе права на мутации в фоне.
                // При желании пользователь включит этот тумблер вручную в редакторе правила.
                aiAllowMutations = false
            )
        }

        val hasAi = actions.any { it.type == AutomationActionType.AI_PROMPT }
        val rawCooldown = root.anyInt("cooldown_seconds", "cooldownSeconds", "cooldown")
            ?: if (hasAi) AutomationRule.MIN_AI_COOLDOWN_SECONDS else AutomationRule.DEFAULT_COOLDOWN_SECONDS
        val safeCooldown = if (hasAi && trigger.type != AutomationTriggerType.MANUAL) {
            rawCooldown.coerceIn(AutomationRule.MIN_AI_COOLDOWN_SECONDS, AutomationRule.MAX_COOLDOWN_SECONDS)
        } else {
            rawCooldown.coerceIn(0, AutomationRule.MAX_COOLDOWN_SECONDS)
        }
        val rawDaily = root.anyInt("max_runs_per_day", "maxRunsPerDay") ?: 0
        val safeDaily = if (hasAi) {
            if (rawDaily <= 0) AutomationRule.DEFAULT_AI_MAX_RUNS_PER_DAY else rawDaily.coerceIn(1, 50)
        } else {
            rawDaily.coerceAtLeast(0)
        }

        val rule = AutomationRule(
            id = idGenerator(),
            name = name,
            description = description,
            enabled = enabled,
            trigger = trigger,
            conditions = conditions,
            actions = actions,
            cooldownSeconds = safeCooldown,
            maxRunsPerDay = safeDaily,
            createdAt = nowMs
        )
        val validationError = validateRule(rule)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        return Result.success(rule)
    }

    /** Короткое человекочитаемое описание правила (для превью подтверждения и `automation_list`). */
    fun summarizeRule(rule: AutomationRule): String = buildString {
        val trig = when (rule.trigger.type) {
            AutomationTriggerType.MANUAL -> "вручную"
            AutomationTriggerType.SCHEDULE -> {
                val t = formatTime(rule.trigger.hour, rule.trigger.minute)
                val d = if (rule.trigger.daysOfWeek.isEmpty()) "ежедневно" else "дни ${rule.trigger.daysOfWeek.sorted().joinToString(",")}"
                "расписание $t ($d)"
            }
            AutomationTriggerType.PERIODIC -> "каждые ${rule.trigger.intervalMinutes} мин"
            AutomationTriggerType.CHARGING_CONNECTED -> "зарядка подключена"
            AutomationTriggerType.CHARGING_DISCONNECTED -> "зарядка отключена"
            AutomationTriggerType.BATTERY_LEVEL -> {
                val op = if (rule.trigger.batteryDirection == "above") ">=" else "<="
                "батарея $op ${rule.trigger.batteryThreshold}%"
            }
            AutomationTriggerType.APP_OPENED -> "открытие ${rule.trigger.appLabel.ifBlank { rule.trigger.packageName }}"
            AutomationTriggerType.WIFI_CONNECTED -> "Wi-Fi подключён"
            AutomationTriggerType.WIFI_DISCONNECTED -> "Wi-Fi отключён"
            AutomationTriggerType.NOTIFICATION_RECEIVED -> {
                val app = rule.trigger.appLabel.ifBlank { rule.trigger.packageName }.ifBlank { "любое приложение" }
                val flt = rule.trigger.notificationFilter.takeIf { it.isNotBlank() }?.let { " («$it»)" }.orEmpty()
                "уведомление: $app$flt"
            }
            AutomationTriggerType.BLUETOOTH_CONNECTED -> {
                val dev = rule.trigger.bluetoothDeviceName.ifBlank { "любое устройство" }
                "Bluetooth подключён: $dev"
            }
            AutomationTriggerType.BLUETOOTH_DISCONNECTED -> {
                val dev = rule.trigger.bluetoothDeviceName.ifBlank { "любое устройство" }
                "Bluetooth отключён: $dev"
            }
            AutomationTriggerType.SCREEN_UNLOCKED -> "разблокировка экрана"
        }
        append("Триггер: ").append(trig)
        if (rule.conditions.isNotEmpty()) {
            append("\nУсловий: ").append(rule.conditions.size)
        }
        append("\nДействия:")
        rule.actions.forEachIndexed { idx, a ->
            append("\n  ").append(idx + 1).append(". ")
            when (a.type) {
                AutomationActionType.NOTIFY -> append("Уведомление «${a.title.ifBlank { a.text }.take(60)}»")
                AutomationActionType.SPEAK_TTS -> append("Озвучить «${a.text.take(60)}»")
                AutomationActionType.DEVICE_SETTING -> append("Настройка ${a.settingKey} = ${a.settingValue}")
                AutomationActionType.MEDIA_CONTROL -> append("Медиа: ${a.mediaAction}")
                AutomationActionType.OPEN_APP -> append("Открыть приложение: ${a.appQuery}")
                AutomationActionType.OPEN_URL -> append("Открыть URL: ${a.url}")
                AutomationActionType.WAIT_DELAY -> append("Пауза ${a.delaySeconds}с")
                AutomationActionType.APPEND_FILE -> append("Дописать в ${a.filePath}")
                AutomationActionType.HTTP_REQUEST -> append("HTTP ${a.httpMethod} ${a.url}")
                AutomationActionType.RUN_MACRO -> append("UI-макрос: ${a.macroName.ifBlank { a.macroId }}")
                AutomationActionType.CALL_MCP_TOOL -> append("MCP: ${a.mcpToolName}")
                AutomationActionType.AI_PROMPT -> {
                    val mode = if (a.aiAllowMutations) "с записью" else if (a.aiAllowTools) "read-only" else "без тулов"
                    append("ИИ ($mode, ${a.aiDelivery}): «${a.aiPrompt.take(70)}»")
                }
            }
        }
        append("\nЗащита: пауза ${effectiveCooldownSeconds(rule)}с")
        val daily = effectiveMaxRunsPerDay(rule)
        if (daily > 0) append(", лимит $daily/день")
    }

    private fun parseHourMinute(raw: String, defaultHour: Int, defaultMinute: Int): Pair<Int, Int> {
        val clean = raw.trim()
        if (clean.contains(':')) {
            val parts = clean.split(':')
            val h = parts.getOrNull(0)?.trim()?.toIntOrNull()
            val m = parts.getOrNull(1)?.trim()?.toIntOrNull()
            if (h != null && m != null) return h to m
        }
        return defaultHour to defaultMinute
    }

    private fun parseDaysOfWeek(raw: Any?): Set<Int> {
        val out = LinkedHashSet<Int>()
        when (raw) {
            is List<*> -> for (item in raw) {
                parseSingleDay(item)?.let { out.add(it) }
            }
            is String -> {
                val lower = raw.trim().lowercase(Locale.ROOT)
                when (lower) {
                    "weekdays", "будни", "mon-fri", "пн-пт" -> out.addAll(listOf(1, 2, 3, 4, 5))
                    "weekend", "weekends", "выходные", "сб-вс" -> out.addAll(listOf(6, 7))
                    "daily", "everyday", "ежедневно" -> Unit
                    else -> lower.split(',', ' ', ';').forEach { tok -> parseSingleDay(tok)?.let { out.add(it) } }
                }
            }
        }
        return out
    }

    private fun parseSingleDay(raw: Any?): Int? = when (raw) {
        is Number -> raw.toInt().takeIf { it in 1..7 }
        is String -> when (raw.trim().lowercase(Locale.ROOT)) {
            "1", "mon", "monday", "пн" -> 1
            "2", "tue", "tuesday", "вт" -> 2
            "3", "wed", "wednesday", "ср" -> 3
            "4", "thu", "thursday", "чт" -> 4
            "5", "fri", "friday", "пт" -> 5
            "6", "sat", "saturday", "сб" -> 6
            "7", "sun", "sunday", "вс" -> 7
            else -> null
        }
        else -> null
    }

    private fun Map<*, *>.anyStr(vararg keys: String): String {
        for (k in keys) {
            val v = this[k]
            if (v is String && v.isNotBlank()) return v
            if (v is Number || v is Boolean) return v.toString()
        }
        return ""
    }

    private fun Map<*, *>.anyInt(vararg keys: String): Int? {
        for (k in keys) {
            when (val v = this[k]) {
                is Number -> return v.toInt()
                is String -> v.trim().toIntOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun Map<*, *>.anyBool(vararg keys: String, default: Boolean): Boolean {
        for (k in keys) {
            when (val v = this[k]) {
                is Boolean -> return v
                is String -> {
                    if (v.equals("true", ignoreCase = true)) return true
                    if (v.equals("false", ignoreCase = true)) return false
                }
            }
        }
        return default
    }

    fun formatTime(hour: Int, minute: Int): String =
        String.format(Locale.ROOT, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
}

/**
 * Pure-Kotlin JSON-кодек для правил и журнала автоматизаций.
 * Не зависит от `org.json`, поэтому полностью работает в JVM юнит-тестах.
 */
object AutomationJsonCodec {

    fun encodeRules(rules: List<AutomationRule>): String {
        val list = rules.map { rule ->
            linkedMapOf<String, Any?>(
                "id" to rule.id,
                "name" to rule.name,
                "description" to rule.description,
                "enabled" to rule.enabled,
                "trigger" to encodeTrigger(rule.trigger),
                "conditions" to rule.conditions.map { encodeCondition(it) },
                "actions" to rule.actions.map { encodeAction(it) },
                "cooldownSeconds" to rule.cooldownSeconds,
                "maxRunsPerDay" to rule.maxRunsPerDay,
                "createdAt" to rule.createdAt,
                "lastTriggeredAt" to rule.lastTriggeredAt,
                "runsTodayDate" to rule.runsTodayDate,
                "runsTodayCount" to rule.runsTodayCount,
                "totalRuns" to rule.totalRuns,
                "lastStatus" to rule.lastStatus
            )
        }
        return McpProtocol.encodeJson(linkedMapOf("version" to 1, "rules" to list))
    }

    fun decodeRules(json: String): List<AutomationRule> {
        val root = MiniJson.parseObject(json) ?: return emptyList()
        val rawList = root["rules"] as? List<*> ?: return emptyList()
        return rawList.mapNotNull { item ->
            val obj = item as? Map<*, *> ?: return@mapNotNull null
            decodeRule(obj)
        }
    }

    fun encodeLogs(logs: List<AutomationRunLog>): String {
        val list = logs.map { log ->
            linkedMapOf<String, Any?>(
                "id" to log.id,
                "ruleId" to log.ruleId,
                "ruleName" to log.ruleName,
                "timestampMs" to log.timestampMs,
                "triggerSummary" to log.triggerSummary,
                "status" to log.status.code,
                "summary" to log.summary,
                "durationMs" to log.durationMs
            )
        }
        return McpProtocol.encodeJson(linkedMapOf("version" to 1, "logs" to list))
    }

    fun decodeLogs(json: String): List<AutomationRunLog> {
        val root = MiniJson.parseObject(json) ?: return emptyList()
        val rawList = root["logs"] as? List<*> ?: return emptyList()
        return rawList.mapNotNull { item ->
            val obj = item as? Map<*, *> ?: return@mapNotNull null
            val id = obj.str("id")
            val ruleId = obj.str("ruleId")
            if (id.isBlank() || ruleId.isBlank()) return@mapNotNull null
            AutomationRunLog(
                id = id,
                ruleId = ruleId,
                ruleName = obj.str("ruleName"),
                timestampMs = obj.lng("timestampMs", 0L),
                triggerSummary = obj.str("triggerSummary"),
                status = AutomationRunStatus.fromCode(obj.str("status")),
                summary = obj.str("summary"),
                durationMs = obj.lng("durationMs", 0L)
            )
        }
    }

    private fun encodeTrigger(t: AutomationTrigger): Map<String, Any?> = linkedMapOf(
        "type" to t.type.code,
        "hour" to t.hour,
        "minute" to t.minute,
        "daysOfWeek" to t.daysOfWeek.sorted(),
        "intervalMinutes" to t.intervalMinutes,
        "batteryThreshold" to t.batteryThreshold,
        "batteryDirection" to t.batteryDirection,
        "packageName" to t.packageName,
        "appLabel" to t.appLabel,
        "notificationFilter" to t.notificationFilter,
        "bluetoothDeviceName" to t.bluetoothDeviceName
    )

    private fun decodeTrigger(obj: Map<*, *>?): AutomationTrigger {
        if (obj == null) return AutomationTrigger()
        return AutomationTrigger(
            type = AutomationTriggerType.fromCode(obj.str("type")),
            hour = obj.int("hour", 8).coerceIn(0, 23),
            minute = obj.int("minute", 0).coerceIn(0, 59),
            daysOfWeek = obj.intSet("daysOfWeek").filter { it in 1..7 }.toSet(),
            intervalMinutes = obj.int("intervalMinutes", AutomationTrigger.DEFAULT_INTERVAL_MINUTES)
                .coerceIn(AutomationTrigger.MIN_INTERVAL_MINUTES, AutomationTrigger.MAX_INTERVAL_MINUTES),
            batteryThreshold = obj.int("batteryThreshold", 20).coerceIn(1, 100),
            batteryDirection = obj.str("batteryDirection", "below"),
            packageName = obj.str("packageName"),
            appLabel = obj.str("appLabel"),
            notificationFilter = obj.str("notificationFilter"),
            bluetoothDeviceName = obj.str("bluetoothDeviceName")
        )
    }

    private fun encodeCondition(c: AutomationCondition): Map<String, Any?> = linkedMapOf(
        "type" to c.type.code,
        "startHour" to c.startHour,
        "startMinute" to c.startMinute,
        "endHour" to c.endHour,
        "endMinute" to c.endMinute,
        "daysOfWeek" to c.daysOfWeek.sorted(),
        "requireCharging" to c.requireCharging,
        "minBattery" to c.minBattery,
        "maxBattery" to c.maxBattery,
        "requireWifi" to c.requireWifi,
        "requireUnlocked" to c.requireUnlocked
    )

    private fun decodeCondition(obj: Map<*, *>): AutomationCondition? {
        val type = AutomationConditionType.fromCode(obj.str("type")) ?: return null
        return AutomationCondition(
            type = type,
            startHour = obj.int("startHour", 23).coerceIn(0, 23),
            startMinute = obj.int("startMinute", 0).coerceIn(0, 59),
            endHour = obj.int("endHour", 7).coerceIn(0, 23),
            endMinute = obj.int("endMinute", 0).coerceIn(0, 59),
            daysOfWeek = obj.intSet("daysOfWeek").filter { it in 1..7 }.toSet(),
            requireCharging = obj.bool("requireCharging", true),
            minBattery = obj.optInt("minBattery")?.coerceIn(0, 100),
            maxBattery = obj.optInt("maxBattery")?.coerceIn(0, 100),
            requireWifi = obj.bool("requireWifi", true),
            requireUnlocked = obj.bool("requireUnlocked", true)
        )
    }

    private fun encodeAction(a: AutomationAction): Map<String, Any?> = linkedMapOf(
        "id" to a.id,
        "type" to a.type.code,
        "title" to a.title,
        "text" to a.text,
        "settingKey" to a.settingKey,
        "settingValue" to a.settingValue,
        "mediaAction" to a.mediaAction,
        "appQuery" to a.appQuery,
        "url" to a.url,
        "delaySeconds" to a.delaySeconds,
        "filePath" to a.filePath,
        "httpMethod" to a.httpMethod,
        "httpHeaders" to a.httpHeaders,
        "httpBody" to a.httpBody,
        "macroId" to a.macroId,
        "macroName" to a.macroName,
        "mcpToolName" to a.mcpToolName,
        "mcpArgsJson" to a.mcpArgsJson,
        "aiPrompt" to a.aiPrompt,
        "aiProviderId" to a.aiProviderId,
        "aiModelId" to a.aiModelId,
        "aiDelivery" to a.aiDelivery,
        "aiAllowTools" to a.aiAllowTools,
        "aiAllowMutations" to a.aiAllowMutations
    )

    private fun decodeAction(obj: Map<*, *>): AutomationAction? {
        val type = AutomationActionType.fromCode(obj.str("type")) ?: return null
        return AutomationAction(
            id = obj.str("id"),
            type = type,
            title = obj.str("title"),
            text = obj.str("text"),
            settingKey = obj.str("settingKey", "volume_media"),
            settingValue = obj.str("settingValue", "50"),
            mediaAction = obj.str("mediaAction", "pause"),
            appQuery = obj.str("appQuery"),
            url = obj.str("url"),
            delaySeconds = obj.int("delaySeconds", 3).coerceIn(1, 300),
            filePath = obj.str("filePath", "Documents/runner_log.txt"),
            httpMethod = obj.str("httpMethod", "POST"),
            httpHeaders = obj.str("httpHeaders"),
            httpBody = obj.str("httpBody"),
            macroId = obj.str("macroId"),
            macroName = obj.str("macroName"),
            mcpToolName = obj.str("mcpToolName"),
            mcpArgsJson = obj.str("mcpArgsJson", "{}"),
            aiPrompt = obj.str("aiPrompt"),
            aiProviderId = obj.str("aiProviderId"),
            aiModelId = obj.str("aiModelId"),
            aiDelivery = obj.str("aiDelivery", "notify_and_chat"),
            aiAllowTools = obj.bool("aiAllowTools", true),
            aiAllowMutations = obj.bool("aiAllowMutations", false)
        )
    }

    private fun decodeRule(obj: Map<*, *>): AutomationRule? {
        val id = obj.str("id").trim()
        val name = obj.str("name").trim()
        if (id.isEmpty() || name.isEmpty()) return null
        val conditions = (obj["conditions"] as? List<*>)
            .orEmpty()
            .mapNotNull { (it as? Map<*, *>)?.let(::decodeCondition) }
        val actions = (obj["actions"] as? List<*>)
            .orEmpty()
            .mapNotNull { (it as? Map<*, *>)?.let(::decodeAction) }
        return AutomationRule(
            id = id,
            name = name,
            description = obj.str("description"),
            enabled = obj.bool("enabled", true),
            trigger = decodeTrigger(obj["trigger"] as? Map<*, *>),
            conditions = conditions,
            actions = actions,
            cooldownSeconds = obj.int("cooldownSeconds", AutomationRule.DEFAULT_COOLDOWN_SECONDS)
                .coerceIn(0, AutomationRule.MAX_COOLDOWN_SECONDS),
            maxRunsPerDay = obj.int("maxRunsPerDay", 0).coerceAtLeast(0),
            createdAt = obj.lng("createdAt", 0L),
            lastTriggeredAt = obj.lng("lastTriggeredAt", 0L),
            runsTodayDate = obj.str("runsTodayDate"),
            runsTodayCount = obj.int("runsTodayCount", 0).coerceAtLeast(0),
            totalRuns = obj.int("totalRuns", 0).coerceAtLeast(0),
            lastStatus = obj.str("lastStatus")
        )
    }

    private fun Map<*, *>.str(key: String, default: String = ""): String =
        (this[key] as? String) ?: default

    private fun Map<*, *>.bool(key: String, default: Boolean): Boolean =
        (this[key] as? Boolean) ?: default

    private fun Map<*, *>.int(key: String, default: Int): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<*, *>.optInt(key: String): Int? =
        (this[key] as? Number)?.toInt()

    private fun Map<*, *>.lng(key: String, default: Long): Long =
        (this[key] as? Number)?.toLong() ?: default

    private fun Map<*, *>.intSet(key: String): Set<Int> =
        (this[key] as? List<*>)
            .orEmpty()
            .mapNotNull { (it as? Number)?.toInt() }
            .toSet()
}
