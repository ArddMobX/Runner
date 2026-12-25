package com.runner.app.data

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Чистая (без Android-зависимостей) логика движка автоматизаций:
 * - сопоставление событий и триггеров (включая переход порога батареи);
 * - проверка условий (включая ночные интервалы времени через полночь, например 23:00–07:00);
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

    private val TEMPLATE_VAR_REGEX = Regex("""\{\{\s*([a-zA-Z0-9_.-]+)\s*}}""")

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
            AutomationTriggerType.CHARGING_CONNECTED,
            AutomationTriggerType.CHARGING_DISCONNECTED,
            AutomationTriggerType.WIFI_CONNECTED,
            AutomationTriggerType.WIFI_DISCONNECTED -> true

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
     * Поддерживает переход через полночь (например `23:00`–`07:00`).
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

    /**
     * Проверяет cooldown и дневной лимит запусков.
     */
    fun checkRateLimits(
        rule: AutomationRule,
        nowEpochMs: Long,
        dateKey: String
    ): RateLimitResult {
        val cooldownMs = rule.cooldownSeconds.coerceAtLeast(0).toLong() * 1000L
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
        if (rule.maxRunsPerDay > 0) {
            val todayRuns = if (rule.runsTodayDate == dateKey) rule.runsTodayCount else 0
            if (todayRuns >= rule.maxRunsPerDay) {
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

    /**
     * Подставляет шаблонные переменные `{{time}}`, `{{date}}`, `{{battery}}`,
     * `{{charging}}`, `{{wifi}}`, `{{app}}`, `{{package}}` и дополнительные [extras].
     */
    fun renderTemplate(
        template: String,
        snapshot: AutomationDeviceSnapshot,
        extras: Map<String, String> = emptyMap()
    ): String {
        if (!template.contains("{{")) return template
        val timeStr = String.format(Locale.ROOT, "%02d:%02d", snapshot.hour.coerceIn(0, 23), snapshot.minute.coerceIn(0, 59))
        val values = HashMap<String, String>(12 + extras.size).apply {
            put("time", timeStr)
            put("date", snapshot.dateKey)
            put("battery", snapshot.batteryPercent.toString())
            put("charging", if (snapshot.isCharging) "true" else "false")
            put("wifi", if (snapshot.isWifiConnected) "true" else "false")
            put("package", snapshot.foregroundPackage)
            put("app", snapshot.triggerAppName.ifBlank { snapshot.foregroundPackage })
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
                else -> Unit
            }
        }
        return null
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
        "batteryThreshold" to t.batteryThreshold,
        "batteryDirection" to t.batteryDirection,
        "packageName" to t.packageName,
        "appLabel" to t.appLabel
    )

    private fun decodeTrigger(obj: Map<*, *>?): AutomationTrigger {
        if (obj == null) return AutomationTrigger()
        return AutomationTrigger(
            type = AutomationTriggerType.fromCode(obj.str("type")),
            hour = obj.int("hour", 8).coerceIn(0, 23),
            minute = obj.int("minute", 0).coerceIn(0, 59),
            daysOfWeek = obj.intSet("daysOfWeek").filter { it in 1..7 }.toSet(),
            batteryThreshold = obj.int("batteryThreshold", 20).coerceIn(1, 100),
            batteryDirection = obj.str("batteryDirection", "below"),
            packageName = obj.str("packageName"),
            appLabel = obj.str("appLabel")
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
        "mcpArgsJson" to a.mcpArgsJson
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
            mcpArgsJson = obj.str("mcpArgsJson", "{}")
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
