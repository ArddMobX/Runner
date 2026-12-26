package com.runner.app.data

/**
 * Тип триггера автоматизации.
 */
enum class AutomationTriggerType(val code: String) {
    MANUAL("manual"),
    SCHEDULE("schedule"),
    PERIODIC("periodic"),
    CHARGING_CONNECTED("charging_connected"),
    CHARGING_DISCONNECTED("charging_disconnected"),
    BATTERY_LEVEL("battery_level"),
    APP_OPENED("app_opened"),
    WIFI_CONNECTED("wifi_connected"),
    WIFI_DISCONNECTED("wifi_disconnected"),
    NOTIFICATION_RECEIVED("notification_received"),
    BLUETOOTH_CONNECTED("bluetooth_connected"),
    BLUETOOTH_DISCONNECTED("bluetooth_disconnected"),
    SCREEN_UNLOCKED("screen_unlocked");

    companion object {
        fun fromCode(code: String?): AutomationTriggerType =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

/**
 * Описание триггера правила.
 * Поля вне выбранного [type] игнорируются, что делает JSON компактным и совместимым.
 */
data class AutomationTrigger(
    val type: AutomationTriggerType = AutomationTriggerType.MANUAL,
    /** Час (0..23) для [AutomationTriggerType.SCHEDULE]. */
    val hour: Int = 8,
    /** Минута (0..59) для [AutomationTriggerType.SCHEDULE]. */
    val minute: Int = 0,
    /** Дни недели ISO-8601 (1=Пн .. 7=Вс). Пустое множество = каждый день. */
    val daysOfWeek: Set<Int> = emptySet(),
    /** Период повторения в минутах (15..1440) для [AutomationTriggerType.PERIODIC]. */
    val intervalMinutes: Int = DEFAULT_INTERVAL_MINUTES,
    /** Порог батареи (1..100) для [AutomationTriggerType.BATTERY_LEVEL]. */
    val batteryThreshold: Int = 20,
    /** Направление пересечения порога: `"below"` (<=) или `"above"` (>=). */
    val batteryDirection: String = "below",
    /** Имя пакета (или часть имени) для [AutomationTriggerType.APP_OPENED] и [AutomationTriggerType.NOTIFICATION_RECEIVED]. */
    val packageName: String = "",
    /** Читаемое название приложения для UI. */
    val appLabel: String = "",
    /** Фильтр по тексту уведомления (регистронезависимо, можно через `|` для ИЛИ) для [AutomationTriggerType.NOTIFICATION_RECEIVED]. */
    val notificationFilter: String = "",
    /** Имя или MAC-адрес Bluetooth-устройства (пусто = любое устройство) для Bluetooth-триггеров. */
    val bluetoothDeviceName: String = ""
) {
    companion object {
        const val MIN_INTERVAL_MINUTES = 15
        const val DEFAULT_INTERVAL_MINUTES = 60
        const val MAX_INTERVAL_MINUTES = 1440
    }
}

/**
 * Тип условия (ограничителя), которое должно выполняться в момент срабатывания триггера.
 */
enum class AutomationConditionType(val code: String) {
    TIME_WINDOW("time_window"),
    DAYS_OF_WEEK("days_of_week"),
    CHARGING_STATE("charging_state"),
    BATTERY_RANGE("battery_range"),
    WIFI_REQUIRED("wifi_required"),
    SCREEN_UNLOCKED("screen_unlocked");

    companion object {
        fun fromCode(code: String?): AutomationConditionType? =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
    }
}

data class AutomationCondition(
    val type: AutomationConditionType,
    val startHour: Int = 23,
    val startMinute: Int = 0,
    val endHour: Int = 7,
    val endMinute: Int = 0,
    /** ISO-8601 (1=Пн .. 7=Вс). */
    val daysOfWeek: Set<Int> = emptySet(),
    val requireCharging: Boolean = true,
    val minBattery: Int? = null,
    val maxBattery: Int? = null,
    val requireWifi: Boolean = true,
    val requireUnlocked: Boolean = true
)

/**
 * Тип действия в цепочке автоматизации (нативные действия, UI-макрос, MCP, HTTP и фоновый ИИ-агент).
 */
enum class AutomationActionType(val code: String) {
    NOTIFY("notify"),
    SPEAK_TTS("speak_tts"),
    DEVICE_SETTING("device_setting"),
    MEDIA_CONTROL("media_control"),
    OPEN_APP("open_app"),
    OPEN_URL("open_url"),
    WAIT_DELAY("wait_delay"),
    APPEND_FILE("append_file"),
    HTTP_REQUEST("http_request"),
    RUN_MACRO("run_macro"),
    CALL_MCP_TOOL("call_mcp_tool"),
    AI_PROMPT("ai_prompt");

    companion object {
        fun fromCode(code: String?): AutomationActionType? =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
    }
}

data class AutomationAction(
    val id: String = "",
    val type: AutomationActionType,
    val title: String = "",
    val text: String = "",
    /** Ключ параметра для [AutomationActionType.DEVICE_SETTING]: volume_media, dnd, brightness и т.д. */
    val settingKey: String = "volume_media",
    val settingValue: String = "50",
    /** Действие для [AutomationActionType.MEDIA_CONTROL]: play, pause, toggle, next, previous, stop, mute, unmute. */
    val mediaAction: String = "pause",
    /** Пакет или название приложения для [AutomationActionType.OPEN_APP]. */
    val appQuery: String = "",
    /** URL для [AutomationActionType.OPEN_URL] или [AutomationActionType.HTTP_REQUEST]. */
    val url: String = "",
    /** Задержка в секундах (1..300) для [AutomationActionType.WAIT_DELAY]. */
    val delaySeconds: Int = 3,
    /** Путь к файлу для [AutomationActionType.APPEND_FILE]. */
    val filePath: String = "Documents/runner_log.txt",
    /** HTTP-метод для [AutomationActionType.HTTP_REQUEST]: GET или POST. */
    val httpMethod: String = "POST",
    val httpHeaders: String = "",
    val httpBody: String = "",
    /** ID и имя UI-макроса для [AutomationActionType.RUN_MACRO]. */
    val macroId: String = "",
    val macroName: String = "",
    /** Квалифицированное имя (`mcp__...`) и JSON-аргументы для [AutomationActionType.CALL_MCP_TOOL]. */
    val mcpToolName: String = "",
    val mcpArgsJson: String = "{}",
    /** Промпт для [AutomationActionType.AI_PROMPT] (поддерживает `{{time}}`, `{{battery}}`, `{{app}}`, `{{notif_title}}`, `{{notif_text}}`, `{{bt_device}}`). */
    val aiPrompt: String = "",
    /** ID провайдера для фонового ИИ (пусто = активный провайдер). */
    val aiProviderId: String = "",
    /** ID модели для фонового ИИ (пусто = выбранная модель провайдера). */
    val aiModelId: String = "",
    /** Доставка ответа ИИ: `"notify"`, `"chat"`, `"notify_and_chat"`, `"speak"`. */
    val aiDelivery: String = "notify_and_chat",
    /** Разрешить фоновому ИИ использовать read-only инструменты (календарь, файлы, веб, read-only MCP). */
    val aiAllowTools: Boolean = true,
    /** Явное разрешение на запись файлов / non-destructive MCP в фоне (по умолчанию false = read-only). */
    val aiAllowMutations: Boolean = false
)

/**
 * Правило автоматизации: триггер, условия и действия.
 */
data class AutomationRule(
    val id: String,
    val name: String,
    val description: String = "",
    val enabled: Boolean = true,
    val trigger: AutomationTrigger = AutomationTrigger(),
    val conditions: List<AutomationCondition> = emptyList(),
    val actions: List<AutomationAction> = emptyList(),
    /** Минимальная пауза между срабатываниями одного правила (сек). */
    val cooldownSeconds: Int = DEFAULT_COOLDOWN_SECONDS,
    /** Дневной лимит запусков (0 = без лимита для нативных; для ИИ-правил применяется защитный дефолт). */
    val maxRunsPerDay: Int = 0,
    val createdAt: Long = 0L,
    val lastTriggeredAt: Long = 0L,
    val runsTodayDate: String = "",
    val runsTodayCount: Int = 0,
    val totalRuns: Int = 0,
    val lastStatus: String = ""
) {
    companion object {
        const val DEFAULT_COOLDOWN_SECONDS = 60
        const val MIN_AI_COOLDOWN_SECONDS = 300
        const val DEFAULT_AI_MAX_RUNS_PER_DAY = 10
        const val MAX_COOLDOWN_SECONDS = 86_400
        const val MAX_ACTIONS_PER_RULE = 15
        const val MAX_CONDITIONS_PER_RULE = 8
        const val MAX_RULES = 60
    }
}

enum class AutomationRunStatus(val code: String) {
    SUCCESS("success"),
    SKIPPED_CONDITION("skipped_condition"),
    SKIPPED_COOLDOWN("skipped_cooldown"),
    SKIPPED_DAILY_LIMIT("skipped_daily_limit"),
    ERROR("error");

    companion object {
        fun fromCode(code: String?): AutomationRunStatus =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: SUCCESS
    }
}

/**
 * Запись в журнале срабатываний автоматизаций.
 */
data class AutomationRunLog(
    val id: String,
    val ruleId: String,
    val ruleName: String,
    val timestampMs: Long,
    val triggerSummary: String,
    val status: AutomationRunStatus,
    val summary: String,
    val durationMs: Long = 0L
)

/**
 * Pure-Kotlin снимок состояния устройства в момент проверки правила.
 * Используется и в реальном рантайме Android, и в чистых JVM юнит-тестах.
 */
data class AutomationDeviceSnapshot(
    val nowEpochMs: Long,
    val hour: Int,
    val minute: Int,
    /** ISO-8601: 1 = Пн .. 7 = Вс. */
    val dayOfWeekIso: Int,
    /** Формат `yyyy-MM-dd` в локальной таймзоне. */
    val dateKey: String,
    val isCharging: Boolean = false,
    val batteryPercent: Int = 100,
    val isWifiConnected: Boolean = false,
    val isScreenUnlocked: Boolean = true,
    val foregroundPackage: String = "",
    val triggerAppName: String = "",
    val notificationPackage: String = "",
    val notificationApp: String = "",
    val notificationTitle: String = "",
    val notificationText: String = "",
    val bluetoothDevice: String = "",
    val bluetoothAddress: String = ""
) {
    val hasNotificationPayload: Boolean
        get() = notificationPackage.isNotBlank() ||
            notificationTitle.isNotBlank() ||
            notificationText.isNotBlank()
}

/**
 * Событие, поступившее в движок автоматизаций.
 */
data class AutomationEvent(
    val type: AutomationTriggerType,
    val ruleIdFilter: String? = null,
    val packageName: String = "",
    val appLabel: String = "",
    val batteryPercent: Int? = null,
    val previousBatteryPercent: Int? = null,
    val notificationTitle: String = "",
    val notificationText: String = "",
    val bluetoothDeviceName: String = "",
    val bluetoothDeviceAddress: String = ""
)

/**
 * Готовый шаблон правила для добавления в 1 тап.
 */
data class AutomationTemplate(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val subtitleRu: String,
    val subtitleEn: String,
    val buildRule: (id: String, nowMs: Long) -> AutomationRule
)

/**
 * Компактное уведомление в чате после создания или правки правила агентом
 * с быстрыми действиями (тест, переход в /auto, переход к недостающему разрешению).
 */
data class AutomationSavedBanner(
    val eventId: Long,
    val ruleId: String,
    val ruleName: String,
    val isUpdated: Boolean,
    val triggerSummary: String,
    val missingPermission: AutomationPolicy.MissingPermissionKind? = null
)
