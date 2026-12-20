package com.runner.app.service

import android.content.Context
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.Surface
import com.runner.app.tools.ShizukuBridge
import com.runner.app.util.CrashReportManager
import com.runner.app.util.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/**
 * Параметры разрешения и плотности фонового виртуального дисплея.
 */
data class VirtualDisplaySpec(
    val width: Int,
    val height: Int,
    val densityDpi: Int
)

/**
 * Pure-Kotlin генератор безопасных shell-команд и парсер `dumpsys display`
 * для фонового виртуального дисплея (напрямую покрывается JVM юнит-тестами).
 */
object VirtualDisplayCommands {

    private val DISPLAY_ID_PATTERNS = listOf(
        Regex("""\bmDisplayId=(\d+)"""),
        Regex("""\bdisplayId=(\d+)"""),
        Regex("""Display\s+#(\d+)""")
    )

    /**
     * Подбирает компактное портретное разрешение виртуального дисплея, сохраняя
     * пропорции основного экрана (720px по ширине — чёткий UI при минимальной нагрузке на GPU).
     */
    fun calculateSpec(mainWidth: Int, mainHeight: Int, mainDpi: Int): VirtualDisplaySpec {
        val safeW = mainWidth.coerceAtLeast(360)
        val safeH = mainHeight.coerceAtLeast(640)
        val portraitW = minOf(safeW, safeH)
        val portraitH = maxOf(safeW, safeH)

        val targetW = 720
        val aspect = portraitH.toFloat() / portraitW.toFloat()
        val rawH = (targetW * aspect).roundToInt()
        // Делаем высоту чётной (требуется некоторыми GPU-энкодерами) и в разумных границах.
        val targetH = ((rawH / 2) * 2).coerceIn(1080, 1680)
        val scale = targetW.toFloat() / portraitW.toFloat()
        val safeDpi = if (mainDpi > 0) (mainDpi * scale).roundToInt() else 280
        val targetDpi = safeDpi.coerceIn(200, 360)

        return VirtualDisplaySpec(width = targetW, height = targetH, densityDpi = targetDpi)
    }

    /** Безопасное экранирование аргумента для POSIX `/system/bin/sh` в одинарных кавычках. */
    fun shellQuote(raw: String): String = "'" + raw.replace("'", "'\"'\"'") + "'"

    /** Команда запуска Activity на конкретном `displayId`. */
    fun buildAmStartComponentCommand(displayId: Int, componentFlatName: String): String =
        "am start --display $displayId -W -f 0x10000000 -n ${shellQuote(componentFlatName.trim())}"

    /** Команда запуска пакета через launcher-интент на конкретном `displayId`. */
    fun buildAmStartPackageCommand(displayId: Int, packageName: String): String =
        "am start --display $displayId -W -f 0x10000000 -a android.intent.action.MAIN " +
            "-c android.intent.category.LAUNCHER ${shellQuote(packageName.trim())}"

    /** Команда открытия URL на конкретном `displayId`. */
    fun buildAmStartUrlCommand(displayId: Int, url: String): String =
        "am start --display $displayId -f 0x10000000 -a android.intent.action.VIEW -d ${shellQuote(url.trim())}"

    /** Команда тапа по координатам на конкретном `displayId`. */
    fun buildInputTapCommand(displayId: Int, x: Float, y: Float): String {
        val ix = if (x.isFinite()) x.roundToInt().coerceAtLeast(0) else 0
        val iy = if (y.isFinite()) y.roundToInt().coerceAtLeast(0) else 0
        return "input -d $displayId tap $ix $iy"
    }

    /** Команда долгого нажатия (удержание свайпом на месте) на конкретном `displayId`. */
    fun buildInputLongPressCommand(displayId: Int, x: Float, y: Float, durationMs: Int = 650): String {
        val ix = if (x.isFinite()) x.roundToInt().coerceAtLeast(0) else 0
        val iy = if (y.isFinite()) y.roundToInt().coerceAtLeast(0) else 0
        val dur = durationMs.coerceIn(400, 1500)
        return "input -d $displayId swipe $ix $iy $ix $iy $dur"
    }

    /** Команда свайпа/прокрутки на конкретном `displayId`. */
    fun buildInputSwipeCommand(
        displayId: Int,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Int = 280
    ): String {
        val sx = if (x1.isFinite()) x1.roundToInt().coerceAtLeast(0) else 0
        val sy = if (y1.isFinite()) y1.roundToInt().coerceAtLeast(0) else 0
        val ex = if (x2.isFinite()) x2.roundToInt().coerceAtLeast(0) else 0
        val ey = if (y2.isFinite()) y2.roundToInt().coerceAtLeast(0) else 0
        val dur = durationMs.coerceIn(80, 1500)
        return "input -d $displayId swipe $sx $sy $ex $ey $dur"
    }

    /** Команда нажатия системной клавиши (Back = 4, Home = 3, Enter = 66) на `displayId`. */
    fun buildInputKeyEventCommand(displayId: Int, keyCode: Int): String =
        "input -d $displayId keyevent $keyCode"

    /** Извлекает все вторичные `displayId` (> 0) из вывода `dumpsys display`. */
    fun parseSecondaryDisplayIds(dumpsysOutput: String): Set<Int> {
        if (dumpsysOutput.isBlank()) return emptySet()
        val ids = linkedSetOf<Int>()
        for (pattern in DISPLAY_ID_PATTERNS) {
            pattern.findAll(dumpsysOutput).forEach { match ->
                val id = match.groupValues.getOrNull(1)?.toIntOrNull()
                if (id != null && id > 0) ids += id
            }
        }
        return ids
    }
}

/**
 * Координатор фонового виртуального дисплея для Live-режима (через Shizuku).
 *
 * Создаёт отдельный виртуальный экран через [ShizukuBridge] (`uid=2000`/`0`),
 * маршрутизирует туда `am start --display <id>` и `input -d <id>`,
 * передаёт живой `Surface` в компактное PiP-превью и гарантированно
 * освобождает дисплей по завершении/остановке задачи.
 */
object VirtualDisplayManager {

    private const val TAG = "VirtualDisplayManager"

    enum class Strategy {
        NONE,
        SHIZUKU_BINDER,
        OVERLAY_DISPLAY_SETTINGS
    }

    data class State(
        val isActive: Boolean = false,
        val displayId: Int = Display.DEFAULT_DISPLAY,
        val width: Int = 0,
        val height: Int = 0,
        val densityDpi: Int = 0,
        val strategy: Strategy = Strategy.NONE,
        val supportsSurfacePreview: Boolean = false,
        val lastError: String? = null
    )

    private val mutex = Mutex()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile
    private var offscreenReader: ImageReader? = null

    @Volatile
    private var savedOverlaySetting: String? = null

    @Volatile
    private var lastContext: Context? = null

    /** Хук закрытия PiP-превью (устанавливается из UI, не тянет Looper в JVM-тесты). */
    internal var dismissPreviewHook: () -> Unit = {}

    /** Текущий активный `displayId` (> 0) или `Display.DEFAULT_DISPLAY` (0), если фоновый режим не активен. */
    val activeDisplayId: Int
        get() {
            val s = _state.value
            return if (s.isActive && s.displayId > Display.DEFAULT_DISPLAY) {
                s.displayId
            } else {
                Display.DEFAULT_DISPLAY
            }
        }

    val isActive: Boolean
        get() = activeDisplayId != Display.DEFAULT_DISPLAY

    /**
     * Создаёт виртуальный дисплей для текущей Live-сессии.
     * Возвращает активное [State] либо `null`, если условия не выполнены
     * (Android < 11, Shizuku не готов, либо прошивка запретила создание дисплея).
     */
    suspend fun acquire(context: Context): State? = mutex.withLock {
        val current = _state.value
        if (current.isActive && current.displayId > Display.DEFAULT_DISPLAY) {
            return@withLock current
        }

        val appCtx = context.applicationContext
        lastContext = appCtx

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val err = tr(
                "Фоновый виртуальный дисплей требует Android 11 или выше",
                "Background virtual display requires Android 11 or higher"
            )
            _state.value = State(lastError = err)
            return@withLock null
        }

        val shizukuStatus = ShizukuBridge.refreshStatus(appCtx)
        if (!shizukuStatus.isNativeReady) {
            val err = tr(
                "Для фонового дисплея нужен активный прямой Shizuku Binder API",
                "Background display requires active direct Shizuku Binder API"
            )
            _state.value = State(lastError = err)
            return@withLock null
        }

        val metrics = appCtx.resources.displayMetrics
        val spec = VirtualDisplayCommands.calculateSpec(
            mainWidth = metrics.widthPixels,
            mainHeight = metrics.heightPixels,
            mainDpi = metrics.densityDpi
        )

        // Стратегия A: нативный VirtualDisplay в процессе Shizuku UserService (с живым Surface для PiP).
        val reader = runCatching {
            ImageReader.newInstance(spec.width, spec.height, PixelFormat.RGBA_8888, 2)
        }.getOrNull()
        val binderDisplayId = if (reader != null) {
            ShizukuBridge.createVirtualDisplay(
                context = appCtx,
                width = spec.width,
                height = spec.height,
                densityDpi = spec.densityDpi,
                surface = reader.surface
            )
        } else {
            -1
        }

        if (binderDisplayId > Display.DEFAULT_DISPLAY) {
            offscreenReader = reader
            val active = State(
                isActive = true,
                displayId = binderDisplayId,
                width = spec.width,
                height = spec.height,
                densityDpi = spec.densityDpi,
                strategy = Strategy.SHIZUKU_BINDER,
                supportsSurfacePreview = true
            )
            _state.value = active
            CrashReportManager.log(
                TAG,
                "Создан виртуальный дисплей #$binderDisplayId (${spec.width}x${spec.height}@${spec.densityDpi}dpi, Binder)"
            )
            return@withLock active
        }

        runCatching { reader?.close() }

        // Стратегия B (резерв): системный overlay_display_devices через Shizuku shell.
        val fallbackId = acquireViaOverlaySettings(appCtx, spec)
        if (fallbackId > Display.DEFAULT_DISPLAY) {
            val active = State(
                isActive = true,
                displayId = fallbackId,
                width = spec.width,
                height = spec.height,
                densityDpi = spec.densityDpi,
                strategy = Strategy.OVERLAY_DISPLAY_SETTINGS,
                supportsSurfacePreview = false
            )
            _state.value = active
            CrashReportManager.log(
                TAG,
                "Создан виртуальный дисплей #$fallbackId (${spec.width}x${spec.height}@${spec.densityDpi}dpi, overlay_settings)"
            )
            return@withLock active
        }

        val err = tr(
            "Прошивка не позволила создать виртуальный дисплей",
            "Device firmware blocked virtual display creation"
        )
        _state.value = State(lastError = err)
        Log.w(TAG, err)
        null
    }

    /** Подключает живой Surface из TextureView PiP-превью к виртуальному дисплею. */
    fun attachPreviewSurface(surface: Surface?) {
        val s = _state.value
        if (!s.isActive || s.strategy != Strategy.SHIZUKU_BINDER) return
        val target = surface ?: offscreenReader?.surface
        ShizukuBridge.setVirtualDisplaySurface(target)
    }

    /** Возвращает рендер на оффскрин-Surface при сворачивании/закрытии PiP-окна. */
    fun detachPreviewSurface() {
        val s = _state.value
        if (!s.isActive || s.strategy != Strategy.SHIZUKU_BINDER) return
        ShizukuBridge.setVirtualDisplaySurface(offscreenReader?.surface)
    }

    /** Гарантированно освобождает виртуальный дисплей и восстанавливает системные настройки. */
    suspend fun release(context: Context? = null) = mutex.withLock {
        val prev = _state.value
        dismissPreviewHook()
        if (!prev.isActive) {
            cleanupOffscreenReader()
            return@withLock
        }

        val ctx = context?.applicationContext ?: lastContext
        when (prev.strategy) {
            Strategy.SHIZUKU_BINDER -> {
                ShizukuBridge.destroyVirtualDisplay()
            }
            Strategy.OVERLAY_DISPLAY_SETTINGS -> {
                if (ctx != null) {
                    restoreOverlaySetting(ctx)
                }
            }
            Strategy.NONE -> Unit
        }

        cleanupOffscreenReader()
        _state.value = State()
        CrashReportManager.log(TAG, "Виртуальный дисплей #${prev.displayId} освобождён")
    }

    /** Запускает приложение внутри виртуального дисплея через `am start --display <id>`. */
    suspend fun launchPackageOnDisplay(
        context: Context,
        packageName: String,
        displayId: Int = activeDisplayId
    ): Result<String> {
        if (displayId <= Display.DEFAULT_DISPLAY) {
            return Result.failure(IllegalStateException("Virtual display is not active"))
        }
        val pkg = packageName.trim()
        if (pkg.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty package name"))
        }
        if (RunnerAccessibilityService.isSensitivePackageName(pkg)) {
            return Result.failure(
                SecurityException(
                    tr(
                        "Запуск чувствительного приложения ($pkg) заблокирован.",
                        "Launching sensitive app ($pkg) is blocked."
                    )
                )
            )
        }

        val launchComponent = runCatching {
            context.packageManager.getLaunchIntentForPackage(pkg)?.component?.flattenToShortString()
        }.getOrNull()

        val cmd = if (!launchComponent.isNullOrBlank()) {
            VirtualDisplayCommands.buildAmStartComponentCommand(displayId, launchComponent)
        } else {
            VirtualDisplayCommands.buildAmStartPackageCommand(displayId, pkg)
        }
        val res = ShizukuBridge.runRawCommand(context, cmd, timeoutSeconds = 12)
            ?: return Result.failure(IllegalStateException("Shizuku unavailable"))
        return if (res.exitCode == 0 && !res.output.contains("Error:", ignoreCase = true)) {
            Result.success(res.output.trim())
        } else {
            Result.failure(IllegalStateException(res.output.trim().ifBlank { "am start failed (code ${res.exitCode})" }))
        }
    }

    /** Открывает URL внутри виртуального дисплея через `am start --display <id> -a VIEW`. */
    suspend fun launchUrlOnDisplay(
        context: Context,
        url: String,
        displayId: Int = activeDisplayId
    ): Result<String> {
        if (displayId <= Display.DEFAULT_DISPLAY) {
            return Result.failure(IllegalStateException("Virtual display is not active"))
        }
        val cmd = VirtualDisplayCommands.buildAmStartUrlCommand(displayId, url)
        val res = ShizukuBridge.runRawCommand(context, cmd, timeoutSeconds = 12)
            ?: return Result.failure(IllegalStateException("Shizuku unavailable"))
        return if (res.exitCode == 0 && !res.output.contains("Error:", ignoreCase = true)) {
            Result.success(res.output.trim())
        } else {
            Result.failure(IllegalStateException(res.output.trim().ifBlank { "am start url failed" }))
        }
    }

    suspend fun injectTap(context: Context, displayId: Int, x: Float, y: Float): Boolean {
        val cmd = VirtualDisplayCommands.buildInputTapCommand(displayId, x, y)
        val res = ShizukuBridge.runRawCommand(context, cmd, timeoutSeconds = 8)
        return res != null && res.exitCode == 0
    }

    suspend fun injectLongPress(context: Context, displayId: Int, x: Float, y: Float): Boolean {
        val cmd = VirtualDisplayCommands.buildInputLongPressCommand(displayId, x, y)
        val res = ShizukuBridge.runRawCommand(context, cmd, timeoutSeconds = 8)
        return res != null && res.exitCode == 0
    }

    suspend fun injectSwipe(
        context: Context,
        displayId: Int,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Int = 280
    ): Boolean {
        val cmd = VirtualDisplayCommands.buildInputSwipeCommand(displayId, x1, y1, x2, y2, durationMs)
        val res = ShizukuBridge.runRawCommand(context, cmd, timeoutSeconds = 8)
        return res != null && res.exitCode == 0
    }

    suspend fun injectKeyEvent(context: Context, displayId: Int, keyCode: Int): Boolean {
        val cmd = VirtualDisplayCommands.buildInputKeyEventCommand(displayId, keyCode)
        val res = ShizukuBridge.runRawCommand(context, cmd, timeoutSeconds = 8)
        return res != null && res.exitCode == 0
    }

    private suspend fun acquireViaOverlaySettings(
        context: Context,
        spec: VirtualDisplaySpec
    ): Int {
        val beforeDump = ShizukuBridge.runRawCommand(context, "dumpsys display | grep -E 'mDisplayId=|displayId='", 8)
            ?.output.orEmpty()
        val beforeIds = VirtualDisplayCommands.parseSecondaryDisplayIds(beforeDump)

        val prevSetting = ShizukuBridge.runRawCommand(context, "settings get global overlay_display_devices", 6)
            ?.output?.trim().orEmpty()
        savedOverlaySetting = prevSetting

        val modeSpec = "${spec.width}x${spec.height}/${spec.densityDpi}"
        val putRes = ShizukuBridge.runRawCommand(
            context,
            "settings put global overlay_display_devices ${VirtualDisplayCommands.shellQuote(modeSpec)}",
            8
        )
        if (putRes == null || putRes.exitCode != 0) {
            savedOverlaySetting = null
            return -1
        }

        repeat(8) {
            delay(320L)
            val afterDump = ShizukuBridge.runRawCommand(context, "dumpsys display | grep -E 'mDisplayId=|displayId='", 8)
                ?.output.orEmpty()
            val afterIds = VirtualDisplayCommands.parseSecondaryDisplayIds(afterDump)
            val created = (afterIds - beforeIds).maxOrNull()
            if (created != null && created > Display.DEFAULT_DISPLAY) {
                return created
            }
        }

        restoreOverlaySetting(context)
        return -1
    }

    private suspend fun restoreOverlaySetting(context: Context) {
        val orig = savedOverlaySetting
        savedOverlaySetting = null
        val cmd = if (orig.isNullOrBlank() || orig == "null") {
            "settings delete global overlay_display_devices"
        } else {
            "settings put global overlay_display_devices ${VirtualDisplayCommands.shellQuote(orig)}"
        }
        ShizukuBridge.runRawCommand(context, cmd, 6)
    }

    private fun cleanupOffscreenReader() {
        runCatching { offscreenReader?.close() }
        offscreenReader = null
    }
}
