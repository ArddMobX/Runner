package com.runner.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

/**
 * Процесс-синглтон хранилища правил автоматизации и журнала срабатываний.
 *
 * Правила и журнал сохраняются атомарно через `.tmp`-файл в `filesDir/automations/`.
 * Единый экземпляр на процесс гарантирует, что `MainViewModel`, `AutomationReceiver`
 * и `RunnerAccessibilityService` всегда видят актуальное состояние без рассинхрона.
 */
class AutomationStore private constructor(context: Context) {

    private val appCtx = context.applicationContext
    private val storageDir = File(appCtx.filesDir, "automations")
    private val rulesFile = File(storageDir, "rules.json")
    private val logsFile = File(storageDir, "logs.json")
    private val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _rules = MutableStateFlow<List<AutomationRule>>(emptyList())
    val rules: StateFlow<List<AutomationRule>> = _rules.asStateFlow()

    private val _logs = MutableStateFlow<List<AutomationRunLog>>(emptyList())
    val logs: StateFlow<List<AutomationRunLog>> = _logs.asStateFlow()

    private val _quickTileRuleId = MutableStateFlow<String?>(null)
    val quickTileRuleId: StateFlow<String?> = _quickTileRuleId.asStateFlow()

    init {
        _rules.value = loadRulesFromDisk()
        _logs.value = loadLogsFromDisk()
        val savedTileId = prefs.getString(KEY_QS_TILE_RULE_ID, null)?.trim()?.ifBlank { null }
        _quickTileRuleId.value = savedTileId?.takeIf { id -> _rules.value.any { it.id == id } }
    }

    fun allRules(): List<AutomationRule> = _rules.value

    fun findById(id: String): AutomationRule? = _rules.value.firstOrNull { it.id == id }

    fun findByIdOrName(query: String): AutomationRule? {
        val clean = query.trim()
        if (clean.isEmpty()) return null
        val list = _rules.value
        return list.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            ?: list.firstOrNull { it.id.startsWith(clean, ignoreCase = true) }
            ?: list.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            ?: list.firstOrNull { it.name.contains(clean, ignoreCase = true) }
    }

    fun getQuickTileRule(): AutomationRule? {
        val id = _quickTileRuleId.value ?: return null
        return findById(id)
    }

    fun setQuickTileRuleId(ruleId: String?) = synchronized(lock) {
        val clean = ruleId?.trim()?.ifBlank { null }
        val valid = clean?.takeIf { id -> _rules.value.any { it.id == id } }
        prefs.edit().apply {
            if (valid == null) remove(KEY_QS_TILE_RULE_ID) else putString(KEY_QS_TILE_RULE_ID, valid)
        }.apply()
        _quickTileRuleId.value = valid
    }

    fun exportRulesJson(): String = synchronized(lock) {
        AutomationJsonCodec.encodeRules(_rules.value)
    }

    fun importRulesJson(json: String): AutomationPolicy.ImportMergeResult = synchronized(lock) {
        val merge = AutomationPolicy.mergeImportedRules(
            existing = _rules.value,
            importedJson = json,
            nowMs = System.currentTimeMillis(),
            idGenerator = { UUID.randomUUID().toString() }
        )
        if (merge.error == null && merge.addedCount > 0) {
            persistAtomic(rulesFile, AutomationJsonCodec.encodeRules(merge.merged))
            _rules.value = merge.merged
        }
        merge
    }

    fun upsert(rule: AutomationRule): AutomationRule = synchronized(lock) {
        val current = _rules.value.toMutableList()
        val clean = rule.copy(
            id = rule.id.trim().ifBlank { UUID.randomUUID().toString() },
            name = rule.name.trim(),
            description = rule.description.trim(),
            cooldownSeconds = rule.cooldownSeconds.coerceIn(0, AutomationRule.MAX_COOLDOWN_SECONDS),
            maxRunsPerDay = rule.maxRunsPerDay.coerceAtLeast(0),
            createdAt = if (rule.createdAt > 0L) rule.createdAt else System.currentTimeMillis()
        )
        val idx = current.indexOfFirst { it.id == clean.id }
        if (idx >= 0) {
            current[idx] = clean
        } else {
            current.add(0, clean)
        }
        val capped = current.take(AutomationRule.MAX_RULES)
        persistAtomic(rulesFile, AutomationJsonCodec.encodeRules(capped))
        _rules.value = capped
        clean
    }

    fun setEnabled(ruleId: String, enabled: Boolean): AutomationRule? = synchronized(lock) {
        val target = _rules.value.firstOrNull { it.id == ruleId } ?: return@synchronized null
        val updated = target.copy(enabled = enabled)
        upsert(updated)
    }

    fun delete(ruleId: String): Boolean = synchronized(lock) {
        val current = _rules.value
        val updated = current.filterNot { it.id == ruleId }
        if (updated.size == current.size) return@synchronized false
        persistAtomic(rulesFile, AutomationJsonCodec.encodeRules(updated))
        _rules.value = updated
        if (_quickTileRuleId.value == ruleId) {
            prefs.edit().remove(KEY_QS_TILE_RULE_ID).apply()
            _quickTileRuleId.value = null
        }
        true
    }

    fun updateRuntimeStats(
        ruleId: String,
        transform: (AutomationRule) -> AutomationRule
    ): AutomationRule? = synchronized(lock) {
        val current = _rules.value.toMutableList()
        val idx = current.indexOfFirst { it.id == ruleId }
        if (idx < 0) return@synchronized null
        val updated = transform(current[idx])
        current[idx] = updated
        persistAtomic(rulesFile, AutomationJsonCodec.encodeRules(current))
        _rules.value = current.toList()
        updated
    }

    fun appendLog(entry: AutomationRunLog) = synchronized(lock) {
        val updated = (listOf(entry) + _logs.value).take(MAX_LOGS)
        persistAtomic(logsFile, AutomationJsonCodec.encodeLogs(updated))
        _logs.value = updated
    }

    fun clearLogs() = synchronized(lock) {
        persistAtomic(logsFile, AutomationJsonCodec.encodeLogs(emptyList()))
        _logs.value = emptyList()
    }

    private fun loadRulesFromDisk(): List<AutomationRule> = synchronized(lock) {
        if (!rulesFile.exists()) return@synchronized emptyList()
        runCatching {
            AutomationJsonCodec.decodeRules(rulesFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    private fun loadLogsFromDisk(): List<AutomationRunLog> = synchronized(lock) {
        if (!logsFile.exists()) return@synchronized emptyList()
        runCatching {
            AutomationJsonCodec.decodeLogs(logsFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    private fun persistAtomic(target: File, content: String) {
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            val tmp = File(storageDir, "${target.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val MAX_LOGS = 100
        private const val PREFS_NAME = "runner_automations_prefs"
        private const val KEY_QS_TILE_RULE_ID = "qs_tile_rule_id"

        @Volatile
        private var instance: AutomationStore? = null

        fun get(context: Context): AutomationStore =
            instance ?: synchronized(this) {
                instance ?: AutomationStore(context.applicationContext).also { instance = it }
            }

        val TEMPLATES: List<AutomationTemplate> = listOf(
            AutomationTemplate(
                id = "morning_ai_briefing",
                titleRu = "Утренняя ИИ-сводка (08:30)",
                titleEn = "Morning AI briefing (08:30)",
                subtitleRu = "Будни 08:30: ИИ читает календарь и шлёт план в пуш и чат",
                subtitleEn = "Weekdays 08:30: AI reads calendar and sends a plan to push and chat",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Утренняя ИИ-сводка",
                        description = "В будни в 08:30 ИИ проверяет события календаря на сегодня и присылает короткий план дня",
                        enabled = true,
                        trigger = AutomationTrigger(
                            type = AutomationTriggerType.SCHEDULE,
                            hour = 8,
                            minute = 30,
                            daysOfWeek = setOf(1, 2, 3, 4, 5)
                        ),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.AI_PROMPT,
                                aiPrompt = "Сейчас {{time}} ({{date}}), заряд батареи {{battery}}%. " +
                                    "Проверь календарь на сегодня (calendar_list_events) и коротко, в 3-5 пунктах, перечисли главные дела со временем.",
                                aiDelivery = "notify_and_chat",
                                aiAllowTools = true,
                                aiAllowMutations = false
                            )
                        ),
                        cooldownSeconds = 300,
                        maxRunsPerDay = 3,
                        createdAt = nowMs
                    )
                }
            ),
            AutomationTemplate(
                id = "evening_ai_digest",
                titleRu = "Вечерняя ИИ-сводка (21:00)",
                titleEn = "Evening AI digest (21:00)",
                subtitleRu = "Ежедневно 21:00: ИИ смотрит планы на завтра",
                subtitleEn = "Daily 21:00: AI checks tomorrow's schedule",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Вечерняя ИИ-сводка",
                        description = "Каждый вечер в 21:00 ИИ проверяет завтрашние события и даёт краткую сводку",
                        enabled = true,
                        trigger = AutomationTrigger(
                            type = AutomationTriggerType.SCHEDULE,
                            hour = 21,
                            minute = 0
                        ),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.AI_PROMPT,
                                aiPrompt = "Сейчас вечер {{time}} ({{date}}), заряд {{battery}}%. " +
                                    "Посмотри события календаря на завтра и в 3-4 строках напиши, что запланировано. Если заряд ниже 40%, напомни поставить телефон на зарядку.",
                                aiDelivery = "notify_and_chat",
                                aiAllowTools = true,
                                aiAllowMutations = false
                            )
                        ),
                        cooldownSeconds = 300,
                        maxRunsPerDay = 3,
                        createdAt = nowMs
                    )
                }
            ),
            AutomationTemplate(
                id = "night_charge_dnd",
                titleRu = "Ночной режим на зарядке",
                titleEn = "Night DND on charge",
                subtitleRu = "Зарядка в 23:00-07:00: Не беспокоить и громкость 10%",
                subtitleEn = "Charging 23:00-07:00: DND and media volume 10%",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Ночной режим на зарядке",
                        description = "Включает «Не беспокоить» и снижает громкость медиа ночью на зарядке",
                        enabled = true,
                        trigger = AutomationTrigger(type = AutomationTriggerType.CHARGING_CONNECTED),
                        conditions = listOf(
                            AutomationCondition(
                                type = AutomationConditionType.TIME_WINDOW,
                                startHour = 23,
                                startMinute = 0,
                                endHour = 7,
                                endMinute = 0
                            )
                        ),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.DEVICE_SETTING,
                                settingKey = "dnd",
                                settingValue = "priority"
                            ),
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.DEVICE_SETTING,
                                settingKey = "volume_media",
                                settingValue = "10"
                            ),
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.NOTIFY,
                                title = "Ночной режим включён",
                                text = "Не беспокоить активно, заряд {{battery}}% ({{time}})"
                            )
                        ),
                        cooldownSeconds = 300,
                        createdAt = nowMs
                    )
                }
            ),
            AutomationTemplate(
                id = "low_battery_alert",
                titleRu = "Низкий заряд < 15%",
                titleEn = "Low battery < 15%",
                subtitleRu = "Батарея <= 15%: пауза медиа и уведомление",
                subtitleEn = "Battery <= 15%: pause media and notify",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Низкий заряд батареи",
                        description = "Предупреждает и ставит медиа на паузу при падении заряда до 15%",
                        enabled = true,
                        trigger = AutomationTrigger(
                            type = AutomationTriggerType.BATTERY_LEVEL,
                            batteryThreshold = 15,
                            batteryDirection = "below"
                        ),
                        conditions = listOf(
                            AutomationCondition(
                                type = AutomationConditionType.CHARGING_STATE,
                                requireCharging = false
                            )
                        ),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.MEDIA_CONTROL,
                                mediaAction = "pause"
                            ),
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.NOTIFY,
                                title = "Низкий заряд ({{battery}}%)",
                                text = "Медиа на паузе ({{time}}), подключи зарядку."
                            )
                        ),
                        cooldownSeconds = 1800,
                        createdAt = nowMs
                    )
                }
            ),
            AutomationTemplate(
                id = "morning_schedule",
                titleRu = "Утренний подъём (08:00)",
                titleEn = "Morning routine (08:00)",
                subtitleRu = "Будни 08:00: выключить DND и громкость звонка 70%",
                subtitleEn = "Weekdays 08:00: DND off and ring volume 70%",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Утренний подъём",
                        description = "В будни в 08:00 отключает «Не беспокоить» и возвращает громкость",
                        enabled = true,
                        trigger = AutomationTrigger(
                            type = AutomationTriggerType.SCHEDULE,
                            hour = 8,
                            minute = 0,
                            daysOfWeek = setOf(1, 2, 3, 4, 5)
                        ),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.DEVICE_SETTING,
                                settingKey = "dnd",
                                settingValue = "off"
                            ),
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.DEVICE_SETTING,
                                settingKey = "volume_ring",
                                settingValue = "70"
                            ),
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.NOTIFY,
                                title = "Доброе утро",
                                text = "Сейчас {{time}}, заряд батареи {{battery}}%."
                            )
                        ),
                        cooldownSeconds = 60,
                        createdAt = nowMs
                    )
                }
            ),
            AutomationTemplate(
                id = "youtube_volume",
                titleRu = "Громкость для YouTube",
                titleEn = "YouTube volume preset",
                subtitleRu = "Открыл YouTube: громкость медиа 50%",
                subtitleEn = "Open YouTube: set media volume to 50%",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Громкость для YouTube",
                        description = "При открытии YouTube ставит громкость медиа на 50%",
                        enabled = true,
                        trigger = AutomationTrigger(
                            type = AutomationTriggerType.APP_OPENED,
                            packageName = "com.google.android.youtube",
                            appLabel = "YouTube"
                        ),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.DEVICE_SETTING,
                                settingKey = "volume_media",
                                settingValue = "50"
                            )
                        ),
                        cooldownSeconds = 120,
                        createdAt = nowMs
                    )
                }
            ),
            AutomationTemplate(
                id = "wifi_home_hook",
                titleRu = "Wi-Fi: уведомление или MCP",
                titleEn = "Wi-Fi: notify or MCP",
                subtitleRu = "Подключение к Wi-Fi: можно добавить MCP или webhook",
                subtitleEn = "On Wi-Fi connect: add MCP tool or webhook",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Подключение к Wi-Fi",
                        description = "Срабатывает при подключении Wi-Fi (добавь действие MCP или HTTP-webhook)",
                        enabled = true,
                        trigger = AutomationTrigger(type = AutomationTriggerType.WIFI_CONNECTED),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.NOTIFY,
                                title = "Wi-Fi подключён",
                                text = "Сеть активна в {{time}}, заряд {{battery}}%."
                            )
                        ),
                        cooldownSeconds = 300,
                        createdAt = nowMs
                    )
                }
            ),
            AutomationTemplate(
                id = "bt_headphones_volume",
                titleRu = "Bluetooth-наушники: громкость 65%",
                titleEn = "Bluetooth headphones: volume 65%",
                subtitleRu = "Подключение Bluetooth: выставить громкость медиа 65%",
                subtitleEn = "Bluetooth connected: set media volume to 65%",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Громкость Bluetooth-наушников",
                        description = "При подключении Bluetooth-устройства выставляет громкость медиа 65%",
                        enabled = true,
                        trigger = AutomationTrigger(
                            type = AutomationTriggerType.BLUETOOTH_CONNECTED,
                            bluetoothDeviceName = ""
                        ),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.DEVICE_SETTING,
                                settingKey = "volume_media",
                                settingValue = "65"
                            ),
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.NOTIFY,
                                title = "Bluetooth подключён",
                                text = "Устройство: {{bt_device}}, громкость медиа 65%."
                            )
                        ),
                        cooldownSeconds = 60,
                        createdAt = nowMs
                    )
                }
            ),
            AutomationTemplate(
                id = "notif_ai_summary",
                titleRu = "Важное уведомление (ИИ)",
                titleEn = "Important notification (AI)",
                subtitleRu = "Уведомление со словами «срочно|важно|код»: краткий разбор от ИИ",
                subtitleEn = "Notification matching urgent/code: brief AI summary",
                buildRule = { id, nowMs ->
                    AutomationRule(
                        id = id,
                        name = "Разбор важных уведомлений",
                        description = "При входящем уведомлении по фильтру ИИ кратко выделяет суть (только чтение)",
                        enabled = true,
                        trigger = AutomationTrigger(
                            type = AutomationTriggerType.NOTIFICATION_RECEIVED,
                            packageName = "",
                            notificationFilter = "срочно|важно|код"
                        ),
                        actions = listOf(
                            AutomationAction(
                                id = UUID.randomUUID().toString(),
                                type = AutomationActionType.AI_PROMPT,
                                aiPrompt = "Пришло уведомление из {{notif_app}} в {{time}}. " +
                                    "Заголовок: {{notif_title}}. Текст: {{notif_text}}. " +
                                    "Коротко в 1-2 предложениях выдели суть и что нужно сделать.",
                                aiDelivery = "notify_and_chat",
                                aiAllowTools = false,
                                aiAllowMutations = false
                            )
                        ),
                        cooldownSeconds = 300,
                        maxRunsPerDay = 10,
                        createdAt = nowMs
                    )
                }
            )
        )
    }
}
