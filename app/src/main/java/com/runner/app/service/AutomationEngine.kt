package com.runner.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.KeyguardManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.runner.app.data.AutomationAction
import com.runner.app.data.AutomationActionType
import com.runner.app.data.AutomationCondition
import com.runner.app.data.AutomationConditionType
import com.runner.app.data.AutomationDeviceSnapshot
import com.runner.app.data.AutomationEvent
import com.runner.app.data.AutomationPolicy
import com.runner.app.data.AutomationRule
import com.runner.app.data.AutomationRunLog
import com.runner.app.data.AutomationRunStatus
import com.runner.app.data.AutomationStore
import com.runner.app.data.AutomationTriggerType
import com.runner.app.data.MacroStore
import com.runner.app.data.McpClient
import com.runner.app.data.McpServerStore
import com.runner.app.data.McpToolRegistry
import com.runner.app.data.SettingsStore
import com.runner.app.tools.SystemTools
import com.runner.app.tools.ToolDispatcher
import com.runner.app.util.CrashReportManager
import com.runner.app.util.SecretRedactor
import com.runner.app.util.TaskNotificationManager
import com.runner.app.util.UrlSanitizer
import com.runner.app.util.tr
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class AutomationDiagnosticsSnapshot(
    val ignoringBatteryOptimizations: Boolean,
    val canScheduleExactAlarms: Boolean,
    val notificationsAllowed: Boolean,
    val notificationListenerEnabled: Boolean,
    val accessibilityEnabled: Boolean,
    val bluetoothConnectGranted: Boolean
) {
    val passedCount: Int
        get() = listOf(
            ignoringBatteryOptimizations,
            canScheduleExactAlarms,
            notificationsAllowed,
            notificationListenerEnabled,
            accessibilityEnabled,
            bluetoothConnectGranted
        ).count { it }

    val totalCount: Int get() = 6

    fun toPermissionFlags(): AutomationPolicy.PermissionFlags = AutomationPolicy.PermissionFlags(
        ignoringBatteryOptimizations = ignoringBatteryOptimizations,
        canScheduleExactAlarms = canScheduleExactAlarms,
        notificationsAllowed = notificationsAllowed,
        notificationListenerEnabled = notificationListenerEnabled,
        accessibilityEnabled = accessibilityEnabled,
        bluetoothConnectGranted = bluetoothConnectGranted
    )
}

/**
 * Рантайм-оркестратор автоматизаций Runner.
 *
 * Инициализируется идемпотентно из [com.runner.app.RunnerApp.onCreate],
 * [RunnerAccessibilityService.onServiceConnected] и [RunnerNotificationListenerService.onListenerConnected]:
 * - регистрирует динамические слушатели зарядки, батареи, Wi-Fi, Bluetooth и разблокировки экрана;
 * - синхронизирует расписания и периодические правила через [AutomationScheduler];
 * - принимает события смены активного приложения и входящих уведомлений;
 * - оценивает условия, соблюдает cooldown/лимиты и последовательно выполняет цепочку действий.
 */
object AutomationRuntime {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val runningRuleIds = ConcurrentHashMap.newKeySet<String>()
    private val recentBtEvents = ConcurrentHashMap<String, Long>()

    @Volatile
    private var lastForegroundPackage: String = ""

    @Volatile
    private var lastBatteryPercent: Int? = null

    @Volatile
    private var lastPowerEventAtMs: Long = 0L

    @Volatile
    private var lastPowerConnected: Boolean? = null

    @Volatile
    private var lastWifiConnected: Boolean? = null

    @Volatile
    private var lastUnlockEventAtMs: Long = 0L

    private val IGNORED_FOREGROUND_PACKAGES = setOf(
        "com.android.systemui",
        "android",
        "com.google.android.inputmethod.latin",
        "com.samsung.android.honeyboard",
        "com.touchtype.swiftkey"
    )

    private val DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)

    fun start(context: Context) {
        val appCtx = context.applicationContext
        if (!started.compareAndSet(false, true)) return

        // Подгружаем MCP-серверы в реестр, если приложение стартовало в фоне без открытия MainActivity.
        runCatching {
            if (McpToolRegistry.servers.value.isEmpty()) {
                McpToolRegistry.updateServers(McpServerStore(appCtx).loadServers())
            }
        }

        AutomationScheduler.syncAll(appCtx)
        registerBatteryAndPowerReceiver(appCtx)
        registerWifiCallback(appCtx)
        registerBluetoothReceiver(appCtx)
        registerScreenUnlockReceiver(appCtx)
    }

    /** Собирает сводку готовности фоновых автоматизаций и системных разрешений. */
    fun collectDiagnostics(context: Context): AutomationDiagnosticsSnapshot {
        val appCtx = context.applicationContext
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = runCatching {
            pm?.isIgnoringBatteryOptimizations(appCtx.packageName) == true
        }.getOrDefault(false)
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val canExact = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            true
        } else {
            runCatching { am?.canScheduleExactAlarms() == true }.getOrDefault(false)
        }
        return AutomationDiagnosticsSnapshot(
            ignoringBatteryOptimizations = ignoringBattery,
            canScheduleExactAlarms = canExact,
            notificationsAllowed = TaskNotificationManager.canPostNotifications(appCtx),
            notificationListenerEnabled = RunnerNotificationListenerService.isEnabled(appCtx),
            accessibilityEnabled = RunnerAccessibilityService.isEnabled(appCtx),
            bluetoothConnectGranted = hasBluetoothConnectPermission(appCtx)
        )
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val primary = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            context.startActivity(primary)
            true
        }.getOrDefault(false)
        if (!launched) {
            openAppDetailsSettings(context)
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return
        }
        openAppDetailsSettings(context)
    }

    private fun openAppDetailsSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    /** Вызывается из [RunnerAccessibilityService] при открытии окна другого приложения. */
    fun onAppForegrounded(context: Context, packageName: String) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty() || cleanPkg in IGNORED_FOREGROUND_PACKAGES) return
        if (cleanPkg == lastForegroundPackage) return
        lastForegroundPackage = cleanPkg

        val appCtx = context.applicationContext
        val rules = AutomationStore.get(appCtx).allRules()
        if (rules.none { it.enabled && it.trigger.type == AutomationTriggerType.APP_OPENED }) return

        scope.launch {
            val label = resolveAppLabel(appCtx, cleanPkg)
            dispatchEvent(
                appCtx,
                AutomationEvent(
                    type = AutomationTriggerType.APP_OPENED,
                    packageName = cleanPkg,
                    appLabel = label
                )
            )
        }
    }

    /** Вызывается из [RunnerNotificationListenerService] при поступлении внешнего уведомления. */
    fun onNotificationPosted(
        context: Context,
        packageName: String,
        title: String,
        text: String
    ) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty() || cleanPkg == context.packageName) return
        val appCtx = context.applicationContext
        scope.launch {
            val label = resolveAppLabel(appCtx, cleanPkg)
            dispatchEvent(
                appCtx,
                AutomationEvent(
                    type = AutomationTriggerType.NOTIFICATION_RECEIVED,
                    packageName = cleanPkg,
                    appLabel = label,
                    notificationTitle = title,
                    notificationText = text
                )
            )
        }
    }

    /** Проверяет наличие разрешения на чтение подключённых Bluetooth-устройств. */
    fun hasBluetoothConnectPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Возвращает список сопряжённых Bluetooth-устройств (имя -> MAC-адрес) для выбора в редакторе. */
    @SuppressLint("MissingPermission")
    fun listPairedBluetoothDevices(context: Context): List<Pair<String, String>> {
        if (!hasBluetoothConnectPermission(context)) return emptyList()
        return runCatching {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: return emptyList()
            val bonded = manager.adapter?.bondedDevices.orEmpty()
            bonded.mapNotNull { dev ->
                val addr = dev.address?.trim().orEmpty()
                val name = runCatching { dev.name?.trim().orEmpty() }.getOrDefault("")
                if (name.isEmpty() && addr.isEmpty()) null
                else (name.ifBlank { addr }) to addr
            }.distinctBy { it.second.ifBlank { it.first } }
                .sortedBy { it.first.lowercase(Locale.getDefault()) }
        }.getOrDefault(emptyList())
    }

    /** Вызывается из [AutomationReceiver] по срабатыванию будильника расписания или периодического правила. */
    suspend fun onScheduleAlarm(context: Context, ruleId: String) {
        val appCtx = context.applicationContext
        val store = AutomationStore.get(appCtx)
        val rule = store.findById(ruleId) ?: return
        // Сразу перевыставляем будильник на следующее срабатывание, даже если условия не прошли.
        AutomationScheduler.scheduleRule(appCtx, rule)
        val triggerType = if (rule.trigger.type == AutomationTriggerType.PERIODIC) {
            AutomationTriggerType.PERIODIC
        } else {
            AutomationTriggerType.SCHEDULE
        }
        dispatchEvent(
            appCtx,
            AutomationEvent(
                type = triggerType,
                ruleIdFilter = ruleId
            )
        )
    }

    suspend fun onPowerChanged(context: Context, connected: Boolean) {
        val now = System.currentTimeMillis()
        // Дедупликация между статическим и динамическим ресиверами (в пределах 2 сек).
        if (lastPowerConnected == connected && (now - lastPowerEventAtMs) < 2_000L) return
        lastPowerConnected = connected
        lastPowerEventAtMs = now

        val type = if (connected) {
            AutomationTriggerType.CHARGING_CONNECTED
        } else {
            AutomationTriggerType.CHARGING_DISCONNECTED
        }
        dispatchEvent(context.applicationContext, AutomationEvent(type = type))
    }

    /**
     * Ручной запуск / кнопка «Тест» из UI / ярлык / плитка.
     * При [bypassRateLimits] = true игнорирует cooldown и дневной лимит, а при [bypassConditions] = true пропускает и условия.
     */
    suspend fun runRuleManually(
        context: Context,
        ruleId: String,
        bypassConditions: Boolean = false,
        bypassRateLimits: Boolean = true
    ): AutomationRunLog? {
        val appCtx = context.applicationContext
        val rule = AutomationStore.get(appCtx).findById(ruleId) ?: return null
        val snapshot = captureDeviceSnapshot(appCtx)
        return executeRule(
            context = appCtx,
            rule = rule,
            snapshot = snapshot,
            triggerSummary = tr("Ручной запуск", "Manual run"),
            bypassConditions = bypassConditions,
            bypassRateLimits = bypassRateLimits
        )
    }

    private suspend fun dispatchEvent(context: Context, event: AutomationEvent) {
        val store = AutomationStore.get(context)
        val matching = store.allRules().filter { AutomationPolicy.matchesTrigger(it, event) }
        if (matching.isEmpty()) return

        val snapshot = captureDeviceSnapshot(
            context = context,
            event = event
        )
        val triggerLabel = triggerSummary(event)
        for (rule in matching) {
            executeRule(
                context = context,
                rule = rule,
                snapshot = snapshot,
                triggerSummary = triggerLabel,
                bypassConditions = false,
                bypassRateLimits = false
            )
        }
    }

    private suspend fun executeRule(
        context: Context,
        rule: AutomationRule,
        snapshot: AutomationDeviceSnapshot,
        triggerSummary: String,
        bypassConditions: Boolean,
        bypassRateLimits: Boolean
    ): AutomationRunLog {
        val store = AutomationStore.get(context)
        val startedAt = System.currentTimeMillis()

        if (!bypassRateLimits) {
            val rate = AutomationPolicy.checkRateLimits(rule, snapshot.nowEpochMs, snapshot.dateKey)
            if (!rate.allowed) {
                val msg = when (rate.status) {
                    AutomationRunStatus.SKIPPED_COOLDOWN -> tr(
                        "Пропущено: пауза ещё ${rate.retryAfterSeconds} сек",
                        "Skipped: cooldown (${rate.retryAfterSeconds}s left)"
                    )
                    AutomationRunStatus.SKIPPED_DAILY_LIMIT -> tr(
                        "Пропущено: достигнут дневной лимит (${AutomationPolicy.effectiveMaxRunsPerDay(rule)})",
                        "Skipped: daily limit reached (${AutomationPolicy.effectiveMaxRunsPerDay(rule)})"
                    )
                    else -> tr("Пропущено по лимиту", "Skipped by rate limit")
                }
                val log = AutomationRunLog(
                    id = UUID.randomUUID().toString(),
                    ruleId = rule.id,
                    ruleName = rule.name,
                    timestampMs = startedAt,
                    triggerSummary = triggerSummary,
                    status = rate.status,
                    summary = msg
                )
                store.appendLog(log)
                return log
            }
        }

        if (!bypassConditions && rule.conditions.isNotEmpty()) {
            val condEval = AutomationPolicy.evaluateConditions(rule.conditions, snapshot)
            if (!condEval.passed) {
                val failedText = condEval.failedCondition?.let(::describeConditionShort)
                    ?: tr("условие не выполнено", "condition not met")
                val msg = tr("Пропущено по условию: $failedText", "Skipped (condition not met: $failedText)")
                val log = AutomationRunLog(
                    id = UUID.randomUUID().toString(),
                    ruleId = rule.id,
                    ruleName = rule.name,
                    timestampMs = startedAt,
                    triggerSummary = triggerSummary,
                    status = AutomationRunStatus.SKIPPED_CONDITION,
                    summary = msg
                )
                store.appendLog(log)
                return log
            }
        }

        if (!runningRuleIds.add(rule.id)) {
            val log = AutomationRunLog(
                id = UUID.randomUUID().toString(),
                ruleId = rule.id,
                ruleName = rule.name,
                timestampMs = startedAt,
                triggerSummary = triggerSummary,
                status = AutomationRunStatus.SKIPPED_COOLDOWN,
                summary = tr("Правило уже выполняется", "Rule is already running")
            )
            store.appendLog(log)
            return log
        }

        return try {
            val stepOutputs = ArrayList<String>(rule.actions.size)
            var hadError = false
            for (action in rule.actions) {
                val stepRes = AutomationActionExecutor.execute(context, rule, action, snapshot)
                if (stepRes.isError) hadError = true
                if (stepRes.message.isNotBlank()) {
                    stepOutputs.add(stepRes.message)
                }
            }
            val durationMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            val summary = stepOutputs.joinToString(" · ").ifBlank {
                tr("Выполнено действий: ${rule.actions.size}", "Executed ${rule.actions.size} actions")
            }.take(320)
            val status = if (hadError) AutomationRunStatus.ERROR else AutomationRunStatus.SUCCESS

            store.updateRuntimeStats(rule.id) { current ->
                AutomationPolicy.withRecordedExecution(
                    rule = current,
                    nowEpochMs = startedAt,
                    dateKey = snapshot.dateKey,
                    statusSummary = summary
                )
            }
            val log = AutomationRunLog(
                id = UUID.randomUUID().toString(),
                ruleId = rule.id,
                ruleName = rule.name,
                timestampMs = startedAt,
                triggerSummary = triggerSummary,
                status = status,
                summary = summary,
                durationMs = durationMs
            )
            store.appendLog(log)
            CrashReportManager.log("Automation", "${rule.name} [$status]: $summary")
            log
        } catch (e: Exception) {
            val err = SecretRedactor.redact(e.message.orEmpty()).ifBlank { e.javaClass.simpleName }
            val log = AutomationRunLog(
                id = UUID.randomUUID().toString(),
                ruleId = rule.id,
                ruleName = rule.name,
                timestampMs = startedAt,
                triggerSummary = triggerSummary,
                status = AutomationRunStatus.ERROR,
                summary = tr("Ошибка: $err", "Error: $err"),
                durationMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            )
            store.appendLog(log)
            log
        } finally {
            runningRuleIds.remove(rule.id)
        }
    }

    private fun registerBatteryAndPowerReceiver(context: Context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent?) {
                val action = intent?.action ?: return
                when (action) {
                    Intent.ACTION_POWER_CONNECTED -> scope.launch {
                        onPowerChanged(context, connected = true)
                    }
                    Intent.ACTION_POWER_DISCONNECTED -> scope.launch {
                        onPowerChanged(context, connected = false)
                    }
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                        if (level < 0 || scale <= 0) return
                        val pct = ((level * 100) / scale).coerceIn(0, 100)
                        val prev = lastBatteryPercent
                        if (prev == pct) return
                        lastBatteryPercent = pct
                        if (prev == null) return // Пропускаем стартовый sticky-интент.

                        val hasBatteryRules = AutomationStore.get(context).allRules().any {
                            it.enabled && it.trigger.type == AutomationTriggerType.BATTERY_LEVEL
                        }
                        if (!hasBatteryRules) return
                        scope.launch {
                            dispatchEvent(
                                context,
                                AutomationEvent(
                                    type = AutomationTriggerType.BATTERY_LEVEL,
                                    batteryPercent = pct,
                                    previousBatteryPercent = prev
                                )
                            )
                        }
                    }
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    private fun registerWifiCallback(context: Context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        lastWifiConnected = isWifiCurrentlyConnected(cm)
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val wasConnected = lastWifiConnected == true
                lastWifiConnected = true
                if (wasConnected) return // Пропускаем начальное состояние при регистрации.
                scope.launch {
                    dispatchEvent(context, AutomationEvent(type = AutomationTriggerType.WIFI_CONNECTED))
                }
            }

            override fun onLost(network: Network) {
                // Проверяем, не осталось ли другой активной Wi-Fi сети.
                val stillWifi = isWifiCurrentlyConnected(cm)
                val wasConnected = lastWifiConnected == true
                lastWifiConnected = stillWifi
                if (!wasConnected || stillWifi) return
                scope.launch {
                    dispatchEvent(context, AutomationEvent(type = AutomationTriggerType.WIFI_DISCONNECTED))
                }
            }
        }
        runCatching { cm.registerNetworkCallback(request, callback) }
    }

    @SuppressLint("MissingPermission")
    private fun registerBluetoothReceiver(context: Context) {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent?) {
                val action = intent?.action ?: return
                val triggerType = when (action) {
                    BluetoothDevice.ACTION_ACL_CONNECTED -> AutomationTriggerType.BLUETOOTH_CONNECTED
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> AutomationTriggerType.BLUETOOTH_DISCONNECTED
                    else -> return
                }
                val hasBtRules = AutomationStore.get(context).allRules().any {
                    it.enabled && it.trigger.type == triggerType
                }
                if (!hasBtRules) return

                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                val address = runCatching { device?.address?.trim().orEmpty() }.getOrDefault("")
                val name = if (hasBluetoothConnectPermission(context)) {
                    runCatching { device?.name?.trim().orEmpty() }.getOrDefault("")
                } else {
                    ""
                }

                val now = System.currentTimeMillis()
                val key = "${triggerType.code}:${address.ifBlank { name }}"
                val prevAt = recentBtEvents[key]
                if (prevAt != null && (now - prevAt) < 3_000L) return
                recentBtEvents[key] = now

                scope.launch {
                    dispatchEvent(
                        context,
                        AutomationEvent(
                            type = triggerType,
                            bluetoothDeviceName = name.ifBlank { address },
                            bluetoothDeviceAddress = address
                        )
                    )
                }
            }
        }
        runCatching {
            // Защищённые системные broadcast-события стека Bluetooth приходят из процесса com.android.bluetooth.
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }
    }

    private fun registerScreenUnlockReceiver(context: Context) {
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent?) {
                if (intent?.action != Intent.ACTION_USER_PRESENT) return
                val now = System.currentTimeMillis()
                if (now - lastUnlockEventAtMs < 3_000L) return
                lastUnlockEventAtMs = now

                val hasUnlockRules = AutomationStore.get(context).allRules().any {
                    it.enabled && it.trigger.type == AutomationTriggerType.SCREEN_UNLOCKED
                }
                if (!hasUnlockRules) return
                scope.launch {
                    dispatchEvent(context, AutomationEvent(type = AutomationTriggerType.SCREEN_UNLOCKED))
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    fun captureDeviceSnapshot(
        context: Context,
        event: AutomationEvent? = null
    ): AutomationDeviceSnapshot {
        val nowMs = System.currentTimeMillis()
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isCharging = plugged != 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val isWifi = cm?.let(::isWifiCurrentlyConnected) ?: false

        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isUnlocked = km?.let { !it.isKeyguardLocked } ?: true

        val isNotifEvent = event?.type == AutomationTriggerType.NOTIFICATION_RECEIVED
        val fgPkg = if (!isNotifEvent && !event?.packageName.isNullOrBlank()) {
            event!!.packageName
        } else {
            lastForegroundPackage
        }
        val fgLabel = if (!isNotifEvent && !event?.appLabel.isNullOrBlank()) {
            event!!.appLabel
        } else if (fgPkg.isNotBlank()) {
            resolveAppLabel(context, fgPkg)
        } else {
            ""
        }

        val notifPkg = if (isNotifEvent) event?.packageName.orEmpty() else ""
        val notifApp = if (isNotifEvent) {
            event?.appLabel.orEmpty().ifBlank { if (notifPkg.isNotBlank()) resolveAppLabel(context, notifPkg) else "" }
        } else {
            ""
        }

        return AutomationDeviceSnapshot(
            nowEpochMs = nowMs,
            hour = zdt.hour,
            minute = zdt.minute,
            dayOfWeekIso = zdt.dayOfWeek.value,
            dateKey = zdt.format(DATE_FORMATTER),
            isCharging = isCharging,
            batteryPercent = batteryPct,
            isWifiConnected = isWifi,
            isScreenUnlocked = isUnlocked,
            foregroundPackage = fgPkg,
            triggerAppName = fgLabel,
            notificationPackage = notifPkg,
            notificationApp = notifApp,
            notificationTitle = if (isNotifEvent) event?.notificationTitle.orEmpty() else "",
            notificationText = if (isNotifEvent) event?.notificationText.orEmpty() else "",
            bluetoothDevice = event?.bluetoothDeviceName.orEmpty(),
            bluetoothAddress = event?.bluetoothDeviceAddress.orEmpty()
        )
    }

    private fun isWifiCurrentlyConnected(cm: ConnectivityManager): Boolean = runCatching {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    private fun resolveAppLabel(context: Context, packageName: String): String = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(packageName, android.content.pm.PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, 0)
        }
        pm.getApplicationLabel(info).toString()
    }.getOrDefault("")

    private fun triggerSummary(event: AutomationEvent): String = when (event.type) {
        AutomationTriggerType.MANUAL -> tr("Вручную", "Manual")
        AutomationTriggerType.SCHEDULE -> tr("Расписание", "Schedule")
        AutomationTriggerType.PERIODIC -> tr("По интервалу", "Periodic")
        AutomationTriggerType.CHARGING_CONNECTED -> tr("Зарядка подключена", "Charger connected")
        AutomationTriggerType.CHARGING_DISCONNECTED -> tr("Зарядка отключена", "Charger disconnected")
        AutomationTriggerType.BATTERY_LEVEL -> tr(
            "Батарея ${event.batteryPercent ?: ""}%",
            "Battery ${event.batteryPercent ?: ""}%"
        )
        AutomationTriggerType.APP_OPENED -> tr(
            "Открыто: ${event.appLabel.ifBlank { event.packageName }}",
            "Opened: ${event.appLabel.ifBlank { event.packageName }}"
        )
        AutomationTriggerType.WIFI_CONNECTED -> tr("Wi-Fi подключён", "Wi-Fi connected")
        AutomationTriggerType.WIFI_DISCONNECTED -> tr("Wi-Fi отключён", "Wi-Fi disconnected")
        AutomationTriggerType.NOTIFICATION_RECEIVED -> tr(
            "Уведомление: ${event.appLabel.ifBlank { event.packageName }}",
            "Notification: ${event.appLabel.ifBlank { event.packageName }}"
        )
        AutomationTriggerType.BLUETOOTH_CONNECTED -> tr(
            "BT подключён: ${event.bluetoothDeviceName.ifBlank { event.bluetoothDeviceAddress }}",
            "BT connected: ${event.bluetoothDeviceName.ifBlank { event.bluetoothDeviceAddress }}"
        )
        AutomationTriggerType.BLUETOOTH_DISCONNECTED -> tr(
            "BT отключён: ${event.bluetoothDeviceName.ifBlank { event.bluetoothDeviceAddress }}",
            "BT disconnected: ${event.bluetoothDeviceName.ifBlank { event.bluetoothDeviceAddress }}"
        )
        AutomationTriggerType.SCREEN_UNLOCKED -> tr("Разблокировка экрана", "Screen unlocked")
    }

    private fun describeConditionShort(cond: AutomationCondition): String = when (cond.type) {
        AutomationConditionType.TIME_WINDOW ->
            "${AutomationPolicy.formatTime(cond.startHour, cond.startMinute)}-${AutomationPolicy.formatTime(cond.endHour, cond.endMinute)}"
        AutomationConditionType.DAYS_OF_WEEK -> tr("день недели", "day of week")
        AutomationConditionType.CHARGING_STATE ->
            if (cond.requireCharging) tr("на зарядке", "charging") else tr("от батареи", "on battery")
        AutomationConditionType.BATTERY_RANGE -> tr("уровень батареи", "battery range")
        AutomationConditionType.WIFI_REQUIRED ->
            if (cond.requireWifi) tr("нужен Wi-Fi", "Wi-Fi required") else tr("без Wi-Fi", "no Wi-Fi")
        AutomationConditionType.SCREEN_UNLOCKED ->
            if (cond.requireUnlocked) tr("экран разблокирован", "screen unlocked") else tr("экран заблокирован", "screen locked")
    }
}

/**
 * Исполнитель отдельных действий автоматизации.
 */
object AutomationActionExecutor {

    data class ActionOutcome(
        val message: String,
        val isError: Boolean = false
    )

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun execute(
        context: Context,
        rule: AutomationRule,
        action: AutomationAction,
        snapshot: AutomationDeviceSnapshot
    ): ActionOutcome {
        return when (action.type) {
            AutomationActionType.NOTIFY -> {
                val title = AutomationPolicy.renderTemplate(action.title.ifBlank { rule.name }, snapshot)
                val body = AutomationPolicy.renderTemplate(action.text, snapshot)
                val sent = TaskNotificationManager.notifyAutomation(context, rule.id, title, body)
                if (sent) {
                    ActionOutcome(tr("Уведомление отправлено", "Notification sent"))
                } else {
                    ActionOutcome(
                        tr("Нет разрешения на уведомления", "Notification permission missing"),
                        isError = true
                    )
                }
            }

            AutomationActionType.SPEAK_TTS -> {
                val text = AutomationPolicy.renderTemplate(action.text, snapshot).trim()
                if (text.isEmpty()) {
                    ActionOutcome(tr("Пустой текст для озвучки", "Empty TTS text"), isError = true)
                } else {
                    val ok = speakOneShot(context, text)
                    if (ok) {
                        ActionOutcome(tr("Озвучено", "Spoken"))
                    } else {
                        ActionOutcome(tr("Не удалось озвучить текст", "TTS failed"), isError = true)
                    }
                }
            }

            AutomationActionType.DEVICE_SETTING -> {
                val settings = SettingsStore(context).load()
                val args = JSONObject().apply {
                    put("setting", action.settingKey)
                    put("value", AutomationPolicy.renderTemplate(action.settingValue, snapshot))
                }
                val res = SystemTools.setDeviceSetting(args, context, settings.shizukuEnabled)
                val err = res.startsWith("Ошибка", ignoreCase = true) ||
                    res.startsWith("Error", ignoreCase = true) ||
                    res.startsWith("Missing permission", ignoreCase = true)
                ActionOutcome(res, isError = err)
            }

            AutomationActionType.MEDIA_CONTROL -> {
                val args = JSONObject().apply {
                    put("action", action.mediaAction)
                }
                val res = SystemTools.mediaControl(args, context)
                val err = res.startsWith("Ошибка", ignoreCase = true) ||
                    res.startsWith("Error", ignoreCase = true)
                ActionOutcome(res, isError = err)
            }

            AutomationActionType.OPEN_APP -> {
                val query = AutomationPolicy.renderTemplate(action.appQuery, snapshot).trim()
                openApp(context, query)
            }

            AutomationActionType.OPEN_URL -> {
                val rawUrl = AutomationPolicy.renderTemplate(action.url, snapshot).trim()
                val cleanUrl = UrlSanitizer.sanitizeBaseUrl(rawUrl)
                if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
                    !cleanUrl.startsWith("https://", ignoreCase = true)
                ) {
                    ActionOutcome(tr("Некорректная ссылка: $rawUrl", "Invalid URL: $rawUrl"), isError = true)
                } else {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(cleanUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        ActionOutcome(tr("Открыл ссылку", "Opened URL"))
                    }.getOrElse { e ->
                        ActionOutcome(tr("Не удалось открыть ссылку: ${e.message}", "Failed to open URL: ${e.message}"), isError = true)
                    }
                }
            }

            AutomationActionType.WAIT_DELAY -> {
                val secs = action.delaySeconds.coerceIn(1, 300)
                delay(secs * 1000L)
                ActionOutcome(tr("Пауза ${secs}с", "Waited ${secs}s"))
            }

            AutomationActionType.APPEND_FILE -> withContext(Dispatchers.IO) {
                val path = AutomationPolicy.renderTemplate(action.filePath, snapshot).trim()
                val line = AutomationPolicy.renderTemplate(action.text, snapshot)
                if (path.isEmpty()) {
                    return@withContext ActionOutcome(tr("Не указан путь к файлу", "File path is empty"), isError = true)
                }
                runCatching {
                    val file: File = ToolDispatcher.resolvePath(path)
                    file.parentFile?.mkdirs()
                    file.appendText(line.trimEnd('\n') + "\n", Charsets.UTF_8)
                    ActionOutcome(tr("Дописано в ${file.name}", "Appended to ${file.name}"))
                }.getOrElse { e ->
                    ActionOutcome(tr("Ошибка записи файла: ${e.message}", "File write error: ${e.message}"), isError = true)
                }
            }

            AutomationActionType.HTTP_REQUEST -> withContext(Dispatchers.IO) {
                executeHttpRequest(action, snapshot)
            }

            AutomationActionType.RUN_MACRO -> {
                if (!snapshot.isScreenUnlocked) {
                    return ActionOutcome(
                        tr("UI-макрос пропущен: экран заблокирован", "UI macro skipped: screen is locked"),
                        isError = true
                    )
                }
                val macroStore = MacroStore(context)
                val macro = action.macroId.takeIf { it.isNotBlank() }?.let { macroStore.findById(it) }
                    ?: macroStore.findByCommandOrName(action.macroName)
                    ?: return ActionOutcome(
                        tr("UI-макрос не найден", "UI macro not found"),
                        isError = true
                    )
                when (val result = MacroPlayer.play(context = context, macro = macro, paramValues = emptyMap())) {
                    is MacroPlayResult.Completed -> {
                        macroStore.recordRun(macro.id)
                        ActionOutcome(tr("Макрос «${macro.name}» выполнен (${result.executedSteps} ш.)", "Macro \"${macro.name}\" completed (${result.executedSteps} steps)"))
                    }
                    is MacroPlayResult.NeedsSelfHealing -> ActionOutcome(
                        tr("Макрос «${macro.name}» остановился на шаге ${result.failedStepIndex + 1}", "Macro \"${macro.name}\" stopped at step ${result.failedStepIndex + 1}"),
                        isError = true
                    )
                    is MacroPlayResult.SecurityBlocked -> ActionOutcome(result.reason, isError = true)
                    is MacroPlayResult.Stopped -> ActionOutcome(result.reason)
                    is MacroPlayResult.Error -> ActionOutcome(result.message, isError = true)
                }
            }

            AutomationActionType.CALL_MCP_TOOL -> {
                if (McpToolRegistry.servers.value.isEmpty()) {
                    McpToolRegistry.updateServers(McpServerStore(context).loadServers())
                }
                val reg = McpToolRegistry.resolve(action.mcpToolName)
                    ?: return ActionOutcome(
                        tr("MCP-инструмент «${action.mcpToolName}» не найден или сервер отключён", "MCP tool \"${action.mcpToolName}\" not found or disabled"),
                        isError = true
                    )
                val renderedArgs = AutomationPolicy.renderTemplate(action.mcpArgsJson.ifBlank { "{}" }, snapshot)
                val settings = SettingsStore(context).load()
                val outcome = McpClient.callTool(
                    server = reg.server,
                    rawToolName = reg.tool.name,
                    argumentsJson = renderedArgs,
                    connectTimeoutSeconds = settings.connectTimeoutSeconds,
                    readTimeoutSeconds = settings.responseTimeoutSeconds.coerceAtLeast(30)
                )
                val short = outcome.text.replace('\n', ' ').trim().take(120)
                ActionOutcome(
                    message = if (outcome.isError) {
                        tr("MCP ошибка (${reg.tool.name}): $short", "MCP error (${reg.tool.name}): $short")
                    } else {
                        "MCP ${reg.tool.name}: ${short.ifBlank { "OK" }}"
                    },
                    isError = outcome.isError
                )
            }

            AutomationActionType.AI_PROMPT -> AutomationAiRunner.execute(context, rule, action, snapshot)
        }
    }

    private fun openApp(context: Context, query: String): ActionOutcome {
        if (query.isBlank()) {
            return ActionOutcome(tr("Не указано приложение", "App not specified"), isError = true)
        }
        val pm = context.packageManager
        val directIntent = pm.getLaunchIntentForPackage(query)
        val launchIntent = directIntent ?: run {
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
            val match = resolved.firstOrNull { ri ->
                val label = ri.loadLabel(pm).toString()
                val pkg = ri.activityInfo?.packageName.orEmpty()
                label.equals(query, ignoreCase = true) ||
                    pkg.equals(query, ignoreCase = true) ||
                    label.contains(query, ignoreCase = true)
            }
            match?.activityInfo?.packageName?.let { pm.getLaunchIntentForPackage(it) }
        } ?: return ActionOutcome(
            tr("Приложение «$query» не найдено", "App \"$query\" not found"),
            isError = true
        )

        return runCatching {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            ActionOutcome(tr("Открыл $query", "Opened $query"))
        }.getOrElse { e ->
            ActionOutcome(tr("Не удалось открыть $query: ${e.message}", "Failed to open $query: ${e.message}"), isError = true)
        }
    }

    private fun executeHttpRequest(
        action: AutomationAction,
        snapshot: AutomationDeviceSnapshot
    ): ActionOutcome {
        val rawUrl = AutomationPolicy.renderTemplate(action.url, snapshot).trim()
        val cleanUrl = UrlSanitizer.sanitizeBaseUrl(rawUrl)
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            return ActionOutcome(tr("Некорректный HTTP URL", "Invalid HTTP URL"), isError = true)
        }

        val method = action.httpMethod.trim().uppercase(Locale.ROOT).let {
            if (it == "GET" || it == "POST" || it == "PUT") it else "POST"
        }
        val builder = Request.Builder().url(cleanUrl)
        if (action.httpHeaders.isNotBlank()) {
            for (line in action.httpHeaders.lineSequence()) {
                val idx = line.indexOf(':')
                if (idx <= 0) continue
                val name = UrlSanitizer.sanitizeHeaderValue(line.substring(0, idx))
                val value = UrlSanitizer.sanitizeHeaderValue(
                    AutomationPolicy.renderTemplate(line.substring(idx + 1), snapshot)
                )
                if (name.isNotEmpty() && value.isNotEmpty()) {
                    runCatching { builder.header(name, value) }
                }
            }
        }
        if (method == "GET") {
            builder.get()
        } else {
            val bodyText = AutomationPolicy.renderTemplate(action.httpBody, snapshot)
            builder.method(method, bodyText.toRequestBody(JSON_MEDIA_TYPE))
        }

        return runCatching {
            httpClient.newCall(builder.build()).execute().use { resp ->
                val respSnippet = SecretRedactor.redact(resp.body?.string().orEmpty().take(120)).trim()
                if (resp.isSuccessful) {
                    ActionOutcome("HTTP ${resp.code}${if (respSnippet.isNotEmpty()) ": $respSnippet" else ""}")
                } else {
                    ActionOutcome("HTTP ${resp.code}${if (respSnippet.isNotEmpty()) ": $respSnippet" else ""}", isError = true)
                }
            }
        }.getOrElse { e ->
            val msg = SecretRedactor.redact(e.message.orEmpty()).ifBlank { e.javaClass.simpleName }
            ActionOutcome(tr("HTTP ошибка: $msg", "HTTP error: $msg"), isError = true)
        }
    }

    internal suspend fun speakOneShot(context: Context, text: String): Boolean {
        val done = CompletableDeferred<Boolean>()
        var ttsRef: TextToSpeech? = null
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val utteranceId = "auto_${UUID.randomUUID()}"
            lateinit var tts: TextToSpeech
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    done.complete(false)
                    runCatching { tts.shutdown() }
                    return@TextToSpeech
                }
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) {
                        done.complete(true)
                        mainHandler.post { runCatching { tts.shutdown() } }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        done.complete(false)
                        mainHandler.post { runCatching { tts.shutdown() } }
                    }
                })
                val res = tts.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                if (res != TextToSpeech.SUCCESS) {
                    done.complete(false)
                    runCatching { tts.shutdown() }
                }
            }
            ttsRef = tts
        }
        val completed = withTimeoutOrNull(15_000L) { done.await() }
        if (completed == null) {
            mainHandler.post { runCatching { ttsRef?.stop(); ttsRef?.shutdown() } }
            return false
        }
        return completed
    }
}
