package com.runner.app.service

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.runner.app.MainActivity
import com.runner.app.data.MacroActionType
import com.runner.app.data.MacroCompiler
import com.runner.app.data.MacroStep
import com.runner.app.ui.MacroRecordingOverlay
import com.runner.app.util.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import kotlin.math.abs

/**
 * Событие взаимодействия, очищенное от Android-зависимостей (для чистых JVM-тестов
 * и безопасной буферизации без удержания `AccessibilityNodeInfo`).
 */
data class RecordedEventSample(
    val kind: Kind,
    val packageName: String,
    val viewId: String = "",
    val text: String = "",
    val contentDesc: String = "",
    val className: String = "",
    val relX: Float? = null,
    val relY: Float? = null,
    val inputValue: String = "",
    val scrollDirection: String = "",
    val isPassword: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
) {
    enum class Kind {
        WINDOW_CHANGED,
        CLICK,
        LONG_CLICK,
        TEXT_CHANGED,
        SCROLLED
    }
}

/**
 * Рекордер демонстрации пользователя (Teach by Demonstration).
 *
 * Слушает события от [RunnerAccessibilityService] только пока [isRecording] == true,
 * пропускает чувствительные приложения и поля пароля, склеивает посимвольный набор
 * текста и серии скроллов в аккуратные шаги и возвращает пользователя в Runner после «Стоп».
 */
object MacroRecorder {

    private const val MAX_RECORDED_STEPS = 40
    private const val SCROLL_COALESCE_MS = 750L
    private const val DUPLICATE_CLICK_MS = 280L
    private val WHITESPACE = Regex("\\s+")

    /** Типичные пакеты системных лаунчеров, которые не должны плодить лишние OPEN_APP. */
    private val LAUNCHER_MARKERS = listOf(
        "launcher",
        "trebuchet",
        "miui.home",
        "sec.android.app.launcher",
        "nexuslauncher",
        "pixel.launcher",
        "quickstep",
        "home"
    )

    data class State(
        val isRecording: Boolean = false,
        val isPaused: Boolean = false,
        val steps: List<MacroStep> = emptyList(),
        val lastNotice: String = "",
        /** Заполняется при нажатии «Стоп», чтобы UI автоматически открыл окно компиляции/сохранения. */
        val pendingReviewSteps: List<MacroStep>? = null
    )

    private val lock = Any()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    private var isPaused: Boolean = false

    @Volatile
    private var appContextRef: Context? = null

    private var ownPackageName: String = "com.runner.app"
    private var lastForegroundPackage: String = ""
    private var lastScrollAtMs: Long = 0L
    private var lastScrollDir: String = ""
    private var lastClickAtMs: Long = 0L
    private var lastClickKey: String = ""
    private var pendingTypeStep: MacroStep? = null

    /** Быстрая проверка для `onAccessibilityEvent` (O(1), без аллокаций). */
    fun isRecordingActive(): Boolean = isRecording && !isPaused

    fun startRecording(context: Context, goHome: Boolean = true) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            appContextRef = appCtx
            ownPackageName = appCtx.packageName
            lastForegroundPackage = ""
            lastScrollAtMs = 0L
            lastScrollDir = ""
            lastClickAtMs = 0L
            lastClickKey = ""
            pendingTypeStep = null
            isRecording = true
            isPaused = false
            _state.value = State(
                isRecording = true,
                isPaused = false,
                steps = emptyList(),
                lastNotice = "",
                pendingReviewSteps = null
            )
        }
        MacroRecordingOverlay.show(appCtx)
        if (goHome) {
            runCatching {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appCtx.startActivity(homeIntent)
            }
        }
    }

    /** Внутренний старт для pure-JVM юнит-тестов без Android Context. */
    internal fun startForTest(ownPackage: String = "com.runner.app") {
        synchronized(lock) {
            appContextRef = null
            ownPackageName = ownPackage
            lastForegroundPackage = ""
            lastScrollAtMs = 0L
            lastScrollDir = ""
            lastClickAtMs = 0L
            lastClickKey = ""
            pendingTypeStep = null
            isRecording = true
            isPaused = false
            _state.value = State(isRecording = true)
        }
    }

    fun pause() {
        synchronized(lock) {
            if (!isRecording || isPaused) return
            flushPendingTypeLocked()
            isPaused = true
            _state.update { it.copy(isPaused = true) }
        }
    }

    fun resume() {
        synchronized(lock) {
            if (!isRecording || !isPaused) return
            isPaused = false
            _state.update { it.copy(isPaused = false) }
        }
    }

    fun undoLastStep() {
        synchronized(lock) {
            if (!isRecording) return
            if (pendingTypeStep != null) {
                pendingTypeStep = null
                _state.update {
                    it.copy(lastNotice = tr("Последний ввод отменён", "Last input undone"))
                }
                return
            }
            val current = _state.value.steps
            if (current.isEmpty()) return
            _state.update {
                it.copy(
                    steps = current.dropLast(1),
                    lastNotice = tr("Последний шаг удалён", "Last step removed")
                )
            }
        }
    }

    /** Отменяет запись без сохранения и возвращает в Runner. */
    fun cancelRecording(returnToApp: Boolean = true) {
        val ctx = synchronized(lock) {
            isRecording = false
            isPaused = false
            pendingTypeStep = null
            _state.value = State()
            appContextRef
        }
        if (ctx != null) {
            MacroRecordingOverlay.dismiss()
        }
        if (returnToApp && ctx != null) {
            bringRunnerToFront(ctx)
        }
    }

    /** Завершает запись, сохраняет очищенные шаги в `pendingReviewSteps` и открывает Runner. */
    fun finishRecording(returnToApp: Boolean = true): List<MacroStep> {
        val (cleaned, ctx) = synchronized(lock) {
            if (!isRecording) return@synchronized emptyList<MacroStep>() to appContextRef
            flushPendingTypeLocked()
            val raw = _state.value.steps
            val cleanedSteps = MacroCompiler.cleanRawSteps(raw)
            isRecording = false
            isPaused = false
            _state.value = State(
                isRecording = false,
                isPaused = false,
                steps = cleanedSteps,
                pendingReviewSteps = cleanedSteps.takeIf { it.isNotEmpty() }
            )
            cleanedSteps to appContextRef
        }
        if (ctx != null) {
            MacroRecordingOverlay.dismiss()
        }
        if (returnToApp && ctx != null) {
            bringRunnerToFront(ctx)
        }
        return cleaned
    }

    fun clearPendingReview() {
        _state.update { it.copy(pendingReviewSteps = null) }
    }

    /** Обрабатывает сырое Android `AccessibilityEvent` из [RunnerAccessibilityService]. */
    fun onAccessibilityEvent(
        event: AccessibilityEvent,
        screenWidth: Int,
        screenHeight: Int
    ) {
        if (!isRecordingActive()) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank()) return

        val kind = when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> RecordedEventSample.Kind.WINDOW_CHANGED
            AccessibilityEvent.TYPE_VIEW_CLICKED -> RecordedEventSample.Kind.CLICK
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> RecordedEventSample.Kind.LONG_CLICK
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> RecordedEventSample.Kind.TEXT_CHANGED
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> RecordedEventSample.Kind.SCROLLED
            else -> return
        }

        val source: AccessibilityNodeInfo? = runCatching { event.source }.getOrNull()
        try {
            val isPassword = event.isPassword || (source?.isPassword == true)
            val viewId = source?.viewIdResourceName?.trim().orEmpty()
            val className = simplifyClassName(source?.className?.toString() ?: event.className?.toString())
            val eventText = event.text
                .mapNotNull { it?.toString()?.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            val nodeText = normalizeText(source?.text?.toString())
                .ifBlank { extractFirstDescendantText(source) }
                .ifBlank { normalizeText(eventText) }
            val contentDesc = normalizeText(source?.contentDescription?.toString())
                .ifBlank { normalizeText(event.contentDescription?.toString()) }

            var relX: Float? = null
            var relY: Float? = null
            if (source != null && screenWidth > 0 && screenHeight > 0) {
                val rect = Rect()
                source.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    relX = (rect.exactCenterX() / screenWidth.toFloat()).coerceIn(0f, 1f)
                    relY = (rect.exactCenterY() / screenHeight.toFloat()).coerceIn(0f, 1f)
                }
            }

            val inputValue = if (kind == RecordedEventSample.Kind.TEXT_CHANGED) {
                if (isPassword) "" else normalizeText(source?.text?.toString()).ifBlank { normalizeText(eventText) }
            } else {
                ""
            }

            val scrollDirection = if (kind == RecordedEventSample.Kind.SCROLLED) {
                inferScrollDirection(event)
            } else {
                ""
            }

            recordSample(
                RecordedEventSample(
                    kind = kind,
                    packageName = pkg,
                    viewId = viewId,
                    text = nodeText,
                    contentDesc = contentDesc,
                    className = className,
                    relX = relX,
                    relY = relY,
                    inputValue = inputValue,
                    scrollDirection = scrollDirection,
                    isPassword = isPassword,
                    timestampMs = System.currentTimeMillis()
                )
            )
        } finally {
            @Suppress("DEPRECATION")
            runCatching { source?.recycle() }
        }
    }

    /** Pure-Kotlin ядро фильтрации и склейки событий (напрямую покрывается юнит-тестами). */
    internal fun recordSample(sample: RecordedEventSample) {
        synchronized(lock) {
            if (!isRecording || isPaused) return
            val pkg = sample.packageName.trim()
            if (pkg.isEmpty() || pkg == ownPackageName) return

            // Никогда не записываем банки, менеджеры паролей и 2FA.
            if (RunnerAccessibilityService.isSensitivePackageName(pkg)) {
                _state.update {
                    it.copy(
                        lastNotice = tr(
                            "Чувствительное приложение пропущено",
                            "Sensitive app skipped"
                        )
                    )
                }
                return
            }

            // Пропускаем клавиатуры, SystemUI, шторки и системные диалоги.
            if (RunnerAccessibilityService.isTargetLockExemptPackage(pkg)) return

            if (sample.isPassword) {
                flushPendingTypeLocked()
                _state.update {
                    it.copy(
                        lastNotice = tr(
                            "Поле пароля не записывается",
                            "Password field skipped"
                        )
                    )
                }
                return
            }

            val isLauncher = isLauncherPackage(pkg)

            when (sample.kind) {
                RecordedEventSample.Kind.WINDOW_CHANGED -> {
                    if (isLauncher) {
                        lastForegroundPackage = pkg
                        return
                    }
                    if (pkg != lastForegroundPackage) {
                        flushPendingTypeLocked()
                        lastForegroundPackage = pkg
                        val currentSteps = _state.value.steps
                        val last = currentSteps.lastOrNull()
                        val alreadyInPkg = last != null && last.packageName == pkg
                        if (!alreadyInPkg && currentSteps.size < MAX_RECORDED_STEPS) {
                            appendStepLocked(
                                MacroStep(
                                    type = MacroActionType.OPEN_APP,
                                    packageName = pkg
                                )
                            )
                        }
                    }
                }

                RecordedEventSample.Kind.CLICK,
                RecordedEventSample.Kind.LONG_CLICK -> {
                    if (isLauncher) return
                    flushPendingTypeLocked()
                    ensureOpenAppStepLocked(pkg)

                    val actionType = if (sample.kind == RecordedEventSample.Kind.LONG_CLICK) {
                        MacroActionType.LONG_CLICK
                    } else {
                        MacroActionType.CLICK
                    }
                    val clickKey = "${actionType.wireName}|$pkg|${sample.viewId}|${sample.text}|${sample.contentDesc}"
                    if (clickKey == lastClickKey && (sample.timestampMs - lastClickAtMs) < DUPLICATE_CLICK_MS) {
                        return
                    }
                    lastClickKey = clickKey
                    lastClickAtMs = sample.timestampMs

                    if (_state.value.steps.size < MAX_RECORDED_STEPS) {
                        appendStepLocked(
                            MacroStep(
                                type = actionType,
                                packageName = pkg,
                                viewId = sample.viewId,
                                text = sample.text.take(80),
                                contentDesc = sample.contentDesc.take(80),
                                className = sample.className,
                                relX = sample.relX,
                                relY = sample.relY
                            )
                        )
                    }
                }

                RecordedEventSample.Kind.TEXT_CHANGED -> {
                    if (isLauncher) return
                    val typed = sample.inputValue.trim()
                    if (typed.isEmpty()) return
                    ensureOpenAppStepLocked(pkg)

                    val existing = pendingTypeStep
                    val sameField = existing != null &&
                        existing.packageName == pkg &&
                        (
                            (existing.viewId.isNotEmpty() && existing.viewId == sample.viewId) ||
                                (existing.viewId.isEmpty() && sample.viewId.isEmpty() &&
                                    coordsClose(existing.relX, existing.relY, sample.relX, sample.relY))
                            )

                    val updatedStep = MacroStep(
                        type = MacroActionType.TYPE_TEXT,
                        packageName = pkg,
                        viewId = sample.viewId.ifBlank { existing?.viewId.orEmpty() },
                        contentDesc = sample.contentDesc.ifBlank { existing?.contentDesc.orEmpty() }.take(80),
                        className = sample.className.ifBlank { "EditText" },
                        relX = sample.relX ?: existing?.relX,
                        relY = sample.relY ?: existing?.relY,
                        inputValue = typed.take(300)
                    )

                    if (existing != null && !sameField) {
                        flushPendingTypeLocked()
                    }
                    pendingTypeStep = updatedStep
                    _state.update {
                        it.copy(lastNotice = updatedStep.displaySummary())
                    }
                }

                RecordedEventSample.Kind.SCROLLED -> {
                    if (isLauncher) return
                    flushPendingTypeLocked()
                    ensureOpenAppStepLocked(pkg)

                    val dir = sample.scrollDirection.ifBlank { "down" }
                    if (dir == lastScrollDir && (sample.timestampMs - lastScrollAtMs) < SCROLL_COALESCE_MS) {
                        lastScrollAtMs = sample.timestampMs
                        return
                    }
                    lastScrollDir = dir
                    lastScrollAtMs = sample.timestampMs

                    if (_state.value.steps.size < MAX_RECORDED_STEPS) {
                        appendStepLocked(
                            MacroStep(
                                type = MacroActionType.SCROLL,
                                packageName = pkg,
                                viewId = sample.viewId,
                                scrollDirection = dir
                            )
                        )
                    }
                }
            }
        }
    }

    /** Возвращает количество записанных шагов, включая текущий незафиксированный ввод текста. */
    fun liveStepCount(): Int = synchronized(lock) {
        _state.value.steps.size + if (pendingTypeStep != null) 1 else 0
    }

    private fun ensureOpenAppStepLocked(pkg: String) {
        if (lastForegroundPackage != pkg) {
            lastForegroundPackage = pkg
            val steps = _state.value.steps
            val last = steps.lastOrNull()
            if ((last == null || last.packageName != pkg) && steps.size < MAX_RECORDED_STEPS) {
                appendStepLocked(MacroStep(type = MacroActionType.OPEN_APP, packageName = pkg))
            }
        }
    }

    private fun flushPendingTypeLocked() {
        val pending = pendingTypeStep ?: return
        pendingTypeStep = null
        if (pending.inputValue.isBlank()) return
        if (_state.value.steps.size < MAX_RECORDED_STEPS) {
            appendStepLocked(pending)
        }
    }

    private fun appendStepLocked(step: MacroStep) {
        _state.update { current ->
            current.copy(
                steps = current.steps + step,
                lastNotice = step.displaySummary()
            )
        }
    }

    private fun coordsClose(x1: Float?, y1: Float?, x2: Float?, y2: Float?): Boolean {
        if (x1 == null || y1 == null || x2 == null || y2 == null) return true
        return abs(x1 - x2) < 0.08f && abs(y1 - y2) < 0.08f
    }

    private fun isLauncherPackage(pkg: String): Boolean {
        val lower = pkg.lowercase(Locale.ROOT)
        return LAUNCHER_MARKERS.any { lower.contains(it) }
    }

    private fun normalizeText(raw: String?): String =
        raw.orEmpty().replace(WHITESPACE, " ").trim()

    private fun extractFirstDescendantText(node: AccessibilityNodeInfo?, depth: Int = 0): String {
        if (node == null || depth > 2) return ""
        val count = node.childCount.coerceAtMost(8)
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            try {
                if (child.isPassword) continue
                val t = normalizeText(child.text?.toString())
                if (t.isNotEmpty()) return t
                val d = normalizeText(child.contentDescription?.toString())
                if (d.isNotEmpty()) return d
                val nested = extractFirstDescendantText(child, depth + 1)
                if (nested.isNotEmpty()) return nested
            } finally {
                @Suppress("DEPRECATION")
                runCatching { child.recycle() }
            }
        }
        return ""
    }

    private fun inferScrollDirection(event: AccessibilityEvent): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val dy = event.scrollDeltaY
            val dx = event.scrollDeltaX
            if (abs(dy) >= abs(dx) && dy != 0) {
                return if (dy > 0) "down" else "up"
            }
            if (dx != 0) {
                return if (dx > 0) "right" else "left"
            }
        }
        return "down"
    }

    private fun simplifyClassName(fullClass: String?): String {
        if (fullClass.isNullOrBlank()) return "View"
        return when {
            fullClass.contains("Button") -> "Button"
            fullClass.contains("EditText") || fullClass.contains("TextInput") -> "EditText"
            fullClass.contains("TextView") -> "TextView"
            fullClass.contains("ImageView") -> "Image"
            fullClass.contains("CheckBox") -> "CheckBox"
            fullClass.contains("Switch") -> "Switch"
            fullClass.contains("ScrollView") || fullClass.contains("RecyclerView") -> "List"
            else -> fullClass.substringAfterLast('.')
        }
    }

    private fun bringRunnerToFront(context: Context) {
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            context.startActivity(intent)
        }
    }
}
