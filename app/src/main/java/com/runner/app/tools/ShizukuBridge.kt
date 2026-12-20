package com.runner.app.tools

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Surface
import com.runner.app.service.ShizukuExecProtocol
import com.runner.app.service.ShizukuExecResult
import com.runner.app.service.ShizukuShellUserService
import com.runner.app.shizuku.IShizukuShellService
import com.runner.app.util.tr
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Транспорт, через который Runner выполняет системные команды Shizuku.
 */
enum class ShizukuTransport {
    NONE,
    NATIVE_BINDER,
    TERMUX_RISH
}

/**
 * Текущее состояние прямого Shizuku Binder API.
 */
enum class ShizukuState {
    NOT_INSTALLED,
    SERVICE_NOT_RUNNING,
    PRE_V11_UNSUPPORTED,
    PERMISSION_REQUIRED,
    READY
}

/**
 * Снимок состояния Shizuku для UI настроек и проверок перед запуском команд.
 */
data class ShizukuStatus(
    val installed: Boolean = false,
    val binderAlive: Boolean = false,
    val permissionGranted: Boolean = false,
    val preV11: Boolean = false,
    val state: ShizukuState = ShizukuState.NOT_INSTALLED,
    val uid: Int? = null
) {
    val isNativeReady: Boolean get() = state == ShizukuState.READY

    val privilegeLabel: String?
        get() = when (uid) {
            0 -> "Root (uid 0)"
            2000 -> "ADB (uid 2000)"
            null -> null
            else -> "uid $uid"
        }
}

/**
 * Прямой Shizuku-мост на базе официального Binder API (`UserService`).
 *
 * Основной путь — прямой `IShizukuShellService` без Termux и `rish`.
 * Если прямой доступ не выдан (или Shizuku старой версии < v11), но у пользователя
 * настроен Termux-мост, сохраняется резервный путь через `rish` в Termux.
 */
object ShizukuBridge {

    private const val TAG = "ShizukuBridge"
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val USER_SERVICE_TAG = "runner_shizuku_shell"
    private const val PERMISSION_REQUEST_CODE = 0x5255 // "RU"
    private const val BIND_TIMEOUT_MS = 8_000L
    private const val MAX_SHOWN_OUTPUT = 16_000
    private val ANSI_ESCAPES = Regex("\u001B\\[[0-9;]*[A-Za-z]")

    private val initialized = AtomicBoolean(false)
    private val bindMutex = Mutex()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var boundService: IShizukuShellService? = null

    @Volatile
    private var boundConnection: ServiceConnection? = null

    @Volatile
    private var boundArgs: Shizuku.UserServiceArgs? = null

    @Volatile
    private var cachedUid: Int? = null

    @Volatile
    private var pendingPermissionCallback: ((Boolean) -> Unit)? = null

    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        appContext?.let { refreshStatus(it) }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        clearBoundServiceState()
        appContext?.let { refreshStatus(it) }
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode != PERMISSION_REQUEST_CODE) return@OnRequestPermissionResultListener
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            appContext?.let { refreshStatus(it) }
            val callback = pendingPermissionCallback
            pendingPermissionCallback = null
            callback?.invoke(granted)
        }

    /**
     * Регистрирует слушатели Shizuku Binder (идемпотентно).
     * Вызывается из `RunnerApp.onCreate()` и лениво при первом обращении.
     */
    fun init(context: Context) {
        ensureListenersRegistered(context)
        refreshStatusInternal(context)
    }

    private fun ensureListenersRegistered(context: Context) {
        appContext = context.applicationContext
        if (initialized.compareAndSet(false, true)) {
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
            }.onFailure { e ->
                Log.w(TAG, "Не удалось зарегистрировать слушатели Shizuku: ${e.message}")
                initialized.set(false)
            }
        }
    }

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: Exception) {
        false
    }

    /**
     * Обновляет и возвращает актуальное состояние прямого Shizuku Binder API.
     */
    fun refreshStatus(context: Context): ShizukuStatus {
        ensureListenersRegistered(context)
        return refreshStatusInternal(context)
    }

    private fun refreshStatusInternal(context: Context): ShizukuStatus {
        appContext = context.applicationContext
        val installed = isInstalled(context)
        val binderAlive = safePingBinder()
        val preV11 = if (binderAlive) safeIsPreV11() else false
        val permissionGranted = if (binderAlive && !preV11) safeCheckPermission() else false
        if (!binderAlive) {
            cachedUid = null
        }
        val state = evaluateState(
            installed = installed,
            binderAlive = binderAlive,
            preV11 = preV11,
            permissionGranted = permissionGranted
        )
        val snapshot = ShizukuStatus(
            installed = installed,
            binderAlive = binderAlive,
            permissionGranted = permissionGranted,
            preV11 = preV11,
            state = state,
            uid = if (state == ShizukuState.READY) cachedUid else null
        )
        _status.value = snapshot
        return snapshot
    }

    fun isNativeReady(context: Context): Boolean = refreshStatus(context).isNativeReady

    /**
     * Запрашивает у пользователя системное разрешение Shizuku в один тап.
     * Возвращает `false`, если сервис Shizuku не запущен, устарел или разрешение
     * заблокировано навсегда («Больше не спрашивать» — тогда нужно выдать в Shizuku).
     */
    fun requestPermission(
        context: Context,
        onResult: ((Boolean) -> Unit)? = null
    ): Boolean {
        val current = refreshStatus(context)
        if (!current.binderAlive || current.preV11) {
            return false
        }
        if (current.permissionGranted) {
            onResult?.invoke(true)
            return true
        }
        val permanentlyDenied = runCatching { Shizuku.shouldShowRequestPermissionRationale() }
            .getOrDefault(false)
        if (permanentlyDenied) {
            return false
        }
        pendingPermissionCallback = onResult
        return runCatching {
            Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
            true
        }.getOrElse {
            pendingPermissionCallback = null
            false
        }
    }

    /**
     * Проверяет, готов ли Shizuku-мост к выполнению команд до показа диалога подтверждения.
     * Возвращает `null`, если всё готово (либо прямой Binder, либо резервный Termux + rish),
     * иначе понятную ошибку для пользователя.
     */
    fun preflightError(
        context: Context,
        shizukuEnabled: Boolean,
        termuxEnabled: Boolean
    ): String? {
        val nativeStatus = refreshStatus(context)
        val termuxInstalled = TermuxBridge.isInstalled(context)
        return buildPreFlightError(
            shizukuEnabled = shizukuEnabled,
            nativeStatus = nativeStatus,
            termuxEnabled = termuxEnabled,
            termuxInstalled = termuxInstalled
        )
    }

    /**
     * Читаемый статус для экрана настроек и поиска по настройкам.
     */
    fun userFacingStatus(context: Context, termuxEnabled: Boolean = false): String {
        val current = refreshStatus(context)
        val fallbackAvailable = termuxEnabled && TermuxBridge.isInstalled(context)
        return formatUserFacingStatus(current, fallbackAvailable)
    }

    /**
     * Отключает удалённый процесс `UserService` (например, когда пользователь выключил
     * тумблер Shizuku в настройках).
     */
    fun unbind(context: Context? = null) {
        val args = boundArgs
        val conn = boundConnection
        clearBoundServiceState()
        if (args != null && conn != null) {
            runCatching { Shizuku.unbindUserService(args, conn, true) }
        }
        context?.let { refreshStatus(it) }
    }

    /**
     * Выполняет shell-команду с привилегиями Shizuku (ADB shell / root).
     *
     * Порядок выбора транспорта:
     * 1. Прямой Shizuku Binder API (`UserService`) — работает без Termux и `rish`.
     * 2. Резервный путь через `rish` в Termux, если прямой доступ не готов, но Termux-мост включён.
     */
    suspend fun run(
        context: Context,
        command: String,
        timeoutSeconds: Int,
        termuxEnabled: Boolean = false,
        shouldStop: () -> Boolean = { false }
    ): String {
        if (command.isBlank()) return tr("Ошибка: команда не задана.", "Error: command is empty.")

        val nativeStatus = refreshStatus(context)
        val termuxInstalled = TermuxBridge.isInstalled(context)
        val transport = selectTransport(
            nativeState = nativeStatus.state,
            shizukuInstalled = nativeStatus.installed,
            termuxEnabled = termuxEnabled,
            termuxInstalled = termuxInstalled
        )

        return when (transport) {
            ShizukuTransport.NATIVE_BINDER -> {
                val nativeOutcome = runNative(
                    context = context,
                    command = command,
                    timeoutSeconds = timeoutSeconds,
                    shouldStop = shouldStop
                )
                if (nativeOutcome != null) {
                    nativeOutcome
                } else if (termuxEnabled && termuxInstalled) {
                    Log.w(TAG, "Прямой Binder недоступен, пробую резервный путь через rish в Termux")
                    runViaTermuxRish(context, command, timeoutSeconds, shouldStop)
                } else {
                    tr(
                        "Не удалось подключиться к Shizuku UserService. Откройте приложение Shizuku, " +
                                "убедитесь, что сервис запущен, и проверьте разрешение для Runner.",
                        "Failed to connect to Shizuku UserService. Open Shizuku, make sure the service is running, " +
                                "and verify Runner's permission."
                    )
                }
            }

            ShizukuTransport.TERMUX_RISH -> {
                runViaTermuxRish(context, command, timeoutSeconds, shouldStop)
            }

            ShizukuTransport.NONE -> {
                buildPreFlightError(
                    shizukuEnabled = true,
                    nativeStatus = nativeStatus,
                    termuxEnabled = termuxEnabled,
                    termuxInstalled = termuxInstalled
                ) ?: tr("Shizuku недоступен.", "Shizuku is unavailable.")
            }
        }
    }

    private suspend fun runNative(
        context: Context,
        command: String,
        timeoutSeconds: Int,
        shouldStop: () -> Boolean
    ): String? {
        if (shouldStop()) return tr("Остановлено пользователем.", "Stopped by user.")
        val service = getOrBindService(context) ?: return null
        val taskId = UUID.randomUUID().toString()
        val safeTimeout = timeoutSeconds.coerceIn(5, ShizukuShellUserService.MAX_TIMEOUT_SECONDS)

        return try {
            val payload = withContext(Dispatchers.IO) {
                coroutineScope {
                    val stopWatcher = launch {
                        while (true) {
                            if (shouldStop()) {
                                runCatching { service.cancelTask(taskId) }
                                break
                            }
                            delay(150L)
                        }
                    }
                    try {
                        service.execCommand(taskId, command, safeTimeout)
                    } finally {
                        stopWatcher.cancel()
                    }
                }
            }
            val decoded = ShizukuExecProtocol.decode(payload)
            formatNativeResult(decoded, safeTimeout)
        } catch (e: Exception) {
            Log.w(TAG, "Сбой вызова Shizuku UserService: ${e.message}")
            clearBoundServiceState()
            refreshStatus(context)
            null
        }
    }

    /**
     * Выполняет системную команду напрямую через Shizuku UserService и возвращает
     * сырой [ShizukuExecResult] (для внутренних механизмов вроде виртуального дисплея).
     */
    suspend fun runRawCommand(
        context: Context,
        command: String,
        timeoutSeconds: Int = 15,
        shouldStop: () -> Boolean = { false }
    ): ShizukuExecResult? {
        val service = getOrBindService(context) ?: return null
        val safeTimeout = timeoutSeconds.coerceIn(1, ShizukuShellUserService.MAX_TIMEOUT_SECONDS)
        val taskId = UUID.randomUUID().toString()
        return try {
            val payload = withContext(Dispatchers.IO) {
                coroutineScope {
                    val stopWatcher = launch {
                        while (true) {
                            if (shouldStop()) {
                                runCatching { service.cancelTask(taskId) }
                                break
                            }
                            delay(120L)
                        }
                    }
                    try {
                        service.execCommand(taskId, command, safeTimeout)
                    } finally {
                        stopWatcher.cancel()
                    }
                }
            }
            ShizukuExecProtocol.decode(payload)
        } catch (e: Exception) {
            Log.w(TAG, "Сбой системной команды Shizuku: ${e.message}")
            clearBoundServiceState()
            refreshStatus(context)
            null
        }
    }

    /**
     * Создаёт виртуальный дисплей в привилегированном процессе Shizuku (uid=2000/0).
     * Возвращает `displayId` (> 0) либо `-1`, если создание не удалось.
     */
    suspend fun createVirtualDisplay(
        context: Context,
        width: Int,
        height: Int,
        densityDpi: Int,
        surface: Surface?
    ): Int {
        val service = getOrBindService(context) ?: return -1
        return withContext(Dispatchers.IO) {
            runCatching {
                service.createVirtualDisplay(width, height, densityDpi, surface)
            }.getOrDefault(-1)
        }
    }

    /** Переключает Surface активного виртуального дисплея (например, на TextureView PiP-превью). */
    fun setVirtualDisplaySurface(surface: Surface?) {
        val svc = boundService ?: return
        runCatching { svc.setVirtualDisplaySurface(surface) }
    }

    /** Освобождает виртуальный дисплей в Shizuku UserService. */
    fun destroyVirtualDisplay() {
        val svc = boundService ?: return
        runCatching { svc.destroyVirtualDisplay() }
    }

    private suspend fun getOrBindService(context: Context): IShizukuShellService? {
        val current = boundService
        if (current != null && runCatching { current.asBinder().pingBinder() }.getOrDefault(false)) {
            return current
        }
        return bindMutex.withLock {
            val doubleCheck = boundService
            if (doubleCheck != null && runCatching { doubleCheck.asBinder().pingBinder() }.getOrDefault(false)) {
                return@withLock doubleCheck
            }
            clearBoundServiceState()
            if (!safePingBinder() || safeIsPreV11() || !safeCheckPermission()) {
                return@withLock null
            }

            val appCtx = context.applicationContext
            val args = Shizuku.UserServiceArgs(
                ComponentName(appCtx.packageName, ShizukuShellUserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shizuku_shell")
                .tag(USER_SERVICE_TAG)
                .version(appVersionCode(appCtx))
                .debuggable(isDebuggable(appCtx))

            val deferred = CompletableDeferred<IShizukuShellService?>()
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    val alive = binder != null && runCatching { binder.pingBinder() }.getOrDefault(false)
                    if (!alive) {
                        deferred.complete(null)
                        return
                    }
                    val svc = IShizukuShellService.Stub.asInterface(binder)
                    boundService = svc
                    boundConnection = this
                    boundArgs = args
                    runCatching { cachedUid = svc.uid }
                    refreshStatus(appCtx)
                    deferred.complete(svc)
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    if (boundConnection === this) {
                        clearBoundServiceState()
                    }
                    if (!deferred.isCompleted) {
                        deferred.complete(null)
                    }
                }
            }

            val startedBind = runCatching {
                Shizuku.bindUserService(args, connection)
                true
            }.getOrElse { e ->
                Log.w(TAG, "Shizuku.bindUserService не удался: ${e.message}")
                false
            }
            if (!startedBind) return@withLock null

            val service = withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() }
            if (service == null) {
                runCatching { Shizuku.unbindUserService(args, connection, false) }
            }
            service
        }
    }

    private suspend fun runViaTermuxRish(
        context: Context,
        command: String,
        timeoutSeconds: Int,
        shouldStop: () -> Boolean
    ): String {
        // rish может быть в PATH или лежать в домашней папке Termux.
        val wrapped = buildString {
            append("if command -v rish >/dev/null 2>&1; then RISH=rish; ")
            append("elif [ -x \"\$HOME/rish\" ]; then RISH=\"\$HOME/rish\"; ")
            append("else echo RISH_NOT_FOUND; exit 127; fi\n")
            append("RISH_APPLICATION_ID=com.termux \"\$RISH\" -c ")
            append(shellQuote(command))
        }
        val output = TermuxBridge.run(
            context,
            wrapped,
            timeoutSeconds,
            label = "Shizuku (rish)",
            shouldStop = shouldStop
        )
        if (output.contains("RISH_NOT_FOUND")) {
            return tr(
                "Прямой доступ Shizuku не выдан, а резервный rish не найден в Termux. " +
                        "Откройте Настройки → Мосты и доступ → «Выдать доступ Shizuku» (Termux больше не нужен).",
                "Direct Shizuku access isn't granted and fallback rish wasn't found in Termux. " +
                        "Open Settings → Bridges & access → \"Grant Shizuku access\" (Termux is no longer required)."
            )
        }
        return output
    }

    private fun clearBoundServiceState() {
        boundService = null
        boundConnection = null
        boundArgs = null
        cachedUid = null
    }

    private fun safePingBinder(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    private fun safeIsPreV11(): Boolean = runCatching { Shizuku.isPreV11() }.getOrDefault(false)

    private fun safeCheckPermission(): Boolean = runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    private fun appVersionCode(context: Context): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    }.getOrDefault(1)

    private fun isDebuggable(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    // --- Чистые тестируемые функции выбора транспорта и форматирования ---

    internal fun evaluateState(
        installed: Boolean,
        binderAlive: Boolean,
        preV11: Boolean,
        permissionGranted: Boolean
    ): ShizukuState = when {
        !installed -> ShizukuState.NOT_INSTALLED
        !binderAlive -> ShizukuState.SERVICE_NOT_RUNNING
        preV11 -> ShizukuState.PRE_V11_UNSUPPORTED
        !permissionGranted -> ShizukuState.PERMISSION_REQUIRED
        else -> ShizukuState.READY
    }

    internal fun selectTransport(
        nativeState: ShizukuState,
        shizukuInstalled: Boolean,
        termuxEnabled: Boolean,
        termuxInstalled: Boolean
    ): ShizukuTransport = when {
        nativeState == ShizukuState.READY -> ShizukuTransport.NATIVE_BINDER
        shizukuInstalled && termuxEnabled && termuxInstalled -> ShizukuTransport.TERMUX_RISH
        else -> ShizukuTransport.NONE
    }

    internal fun buildPreFlightError(
        shizukuEnabled: Boolean,
        nativeStatus: ShizukuStatus,
        termuxEnabled: Boolean,
        termuxInstalled: Boolean
    ): String? {
        if (!shizukuEnabled) {
            return tr(
                "Ошибка: Shizuku-мост выключен. Включите его в настройках агента.",
                "Error: Shizuku bridge is disabled. Enable it in Agent settings."
            )
        }
        val transport = selectTransport(
            nativeState = nativeStatus.state,
            shizukuInstalled = nativeStatus.installed,
            termuxEnabled = termuxEnabled,
            termuxInstalled = termuxInstalled
        )
        if (transport != ShizukuTransport.NONE) return null

        return when (nativeStatus.state) {
            ShizukuState.NOT_INSTALLED ->
                tr(
                    "Ошибка: Shizuku не установлен. Установите Shizuku (shizuku.rikka.app) и запустите сервис.",
                    "Error: Shizuku is not installed. Install Shizuku (shizuku.rikka.app) and start the service."
                )

            ShizukuState.SERVICE_NOT_RUNNING ->
                tr(
                    "Ошибка: сервис Shizuku не запущен. Откройте приложение Shizuku и запустите его " +
                            "через беспроводную отладку или root.",
                    "Error: Shizuku service is not running. Open Shizuku and start it via Wireless debugging or root."
                )

            ShizukuState.PRE_V11_UNSUPPORTED ->
                tr(
                    "Ошибка: установлена устаревшая версия Shizuku (ниже v11). Обновите Shizuku " +
                            "или включите Termux-мост для резервного пути через rish.",
                    "Error: outdated Shizuku version (< v11). Update Shizuku or enable the Termux bridge for the rish fallback."
                )

            ShizukuState.PERMISSION_REQUIRED ->
                tr(
                    "Ошибка: у Runner нет разрешения Shizuku. Откройте Настройки → Мосты и доступ → " +
                            "«Выдать доступ» (Termux не требуется).",
                    "Error: Runner doesn't have Shizuku permission. Open Settings → Bridges & access → " +
                            "\"Grant access\" (Termux is not required)."
                )

            ShizukuState.READY -> null
        }
    }

    internal fun formatUserFacingStatus(
        status: ShizukuStatus,
        termuxFallbackAvailable: Boolean
    ): String = when (status.state) {
        ShizukuState.READY -> {
            val priv = status.privilegeLabel?.let { " · $it" }.orEmpty()
            tr("Подключён напрямую (Binder API$priv)", "Connected directly (Binder API$priv)")
        }

        ShizukuState.PERMISSION_REQUIRED -> {
            if (termuxFallbackAvailable) {
                tr("Запущен · нужен прямой доступ (резерв: rish)", "Running · direct access needed (fallback: rish)")
            } else {
                tr("Shizuku запущен · нужен доступ для Runner", "Shizuku running · access needed for Runner")
            }
        }

        ShizukuState.SERVICE_NOT_RUNNING -> {
            if (termuxFallbackAvailable) {
                tr("Сервис Shizuku не запущен (резерв: rish)", "Shizuku service not running (fallback: rish)")
            } else {
                tr("Установлен, но сервис не запущен", "Installed, service not running")
            }
        }

        ShizukuState.PRE_V11_UNSUPPORTED -> {
            if (termuxFallbackAvailable) {
                tr("Старый Shizuku (< v11), резерв через rish", "Outdated Shizuku (< v11), fallback via rish")
            } else {
                tr("Устаревшая версия Shizuku (нужна v11+)", "Outdated Shizuku (v11+ required)")
            }
        }

        ShizukuState.NOT_INSTALLED -> tr("Shizuku не установлен", "Shizuku not installed")
    }

    internal fun formatNativeResult(
        result: ShizukuExecResult,
        timeoutSeconds: Int
    ): String {
        val clean = ANSI_ESCAPES.replace(result.output, "").trim()
        val shown = clean.take(MAX_SHOWN_OUTPUT)
        if (result.cancelled) {
            return buildString {
                append(tr("Остановлено пользователем.", "Stopped by user."))
                if (shown.isNotBlank()) {
                    append("\nSTDOUT:\n```\n").append(shown).append("\n```")
                }
            }
        }
        if (result.timedOut) {
            return buildString {
                append(
                    tr(
                        "Ошибка: команда Shizuku превысила таймаут ($timeoutSeconds сек) и была остановлена.",
                        "Error: Shizuku command timed out (${timeoutSeconds}s) and was stopped."
                    )
                )
                if (shown.isNotBlank()) {
                    append(tr("\nЧастичный вывод:\n```\n", "\nPartial output:\n```\n")).append(shown).append("\n```")
                }
            }
        }
        return buildString {
            append(tr("Выполнено (код ${result.exitCode}) [Shizuku]:", "Done (exit ${result.exitCode}) [Shizuku]:"))
            if (shown.isNotBlank()) {
                append("\nSTDOUT:\n```\n").append(shown).append("\n```")
            } else {
                append(tr("\n[Вывод пуст]", "\n[No output]"))
            }
            if (clean.length > shown.length || result.truncated) {
                append(tr("\n[Вывод обрезан по лимиту]", "\n[Output truncated]"))
            }
        }
    }

    /** Оборачивает произвольную строку в безопасные одинарные кавычки shell. */
    internal fun shellQuote(raw: String): String =
        "'" + raw.replace("'", "'\\''") + "'"
}
