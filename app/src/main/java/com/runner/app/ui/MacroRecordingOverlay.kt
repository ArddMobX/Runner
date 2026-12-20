package com.runner.app.ui

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.runner.app.data.SettingsStore
import com.runner.app.data.ThemeConfig
import com.runner.app.data.ThemeStore
import com.runner.app.service.MacroRecorder
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.ui.theme.RunnerTheme
import com.runner.app.ui.theme.StatusError
import com.runner.app.ui.theme.StatusWarning
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.AppLocale
import com.runner.app.util.PluralUtils
import com.runner.app.util.tr

/**
 * Компактная перетаскиваемая плашка записи демонстрации (Teach by Demonstration).
 * Показывает индикатор записи, счётчик шагов, последнее действие и кнопки
 * «Отменить шаг», «Пауза», «Готово» и «Отмена».
 */
object MacroRecordingOverlay {

    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var lifecycleOwner: RecorderOverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    fun show(context: Context) {
        if (!Settings.canDrawOverlays(context)) return
        val appCtx = context.applicationContext
        mainHandler.post {
            if (composeView != null) return@post
            if (!Settings.canDrawOverlays(appCtx)) return@post
            runCatching { AppLocale.apply(SettingsStore(appCtx).load().appLanguage) }

            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            windowManager = wm

            val owner = RecorderOverlayLifecycleOwner()
            owner.performRestore()
            owner.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_START)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            lifecycleOwner = owner

            val displayMetrics = appCtx.resources.displayMetrics
            val density = displayMetrics.density
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                },
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (16 * density).toInt()
                y = (72 * density).toInt()
            }
            layoutParams = params

            val view = ComposeView(appCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setContent {
                    val themeStore = remember(appCtx) { ThemeStore(appCtx) }
                    val themeConfig by themeStore.themeFlow.collectAsState(initial = ThemeConfig())
                    RunnerTheme(themeConfig = themeConfig) {
                        RecordingPillContent(
                            onUndo = { MacroRecorder.undoLastStep() },
                            onTogglePause = {
                                if (MacroRecorder.state.value.isPaused) {
                                    MacroRecorder.resume()
                                } else {
                                    MacroRecorder.pause()
                                }
                            },
                            onFinish = { MacroRecorder.finishRecording(returnToApp = true) },
                            onCancel = { MacroRecorder.cancelRecording(returnToApp = true) }
                        )
                    }
                }
            }

            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var isDragging = false
            val touchSlop = ViewConfiguration.get(appCtx).scaledTouchSlop

            view.setOnTouchListener { _, event ->
                val p = layoutParams ?: return@setOnTouchListener false
                val curWm = windowManager ?: return@setOnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = p.x
                        initialY = p.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        isDragging = false
                        false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - initialTouchX
                        val dy = event.rawY - initialTouchY
                        if (!isDragging && (dx * dx + dy * dy > touchSlop * touchSlop)) {
                            isDragging = true
                        }
                        if (isDragging) {
                            val maxX = (screenWidth - view.width).coerceAtLeast(0)
                            val maxY = (screenHeight - view.height - (40 * density).toInt()).coerceAtLeast(0)
                            p.x = (initialX + dx).toInt().coerceIn(0, maxX)
                            p.y = (initialY + dy).toInt().coerceIn((24 * density).toInt(), maxY.coerceAtLeast((24 * density).toInt()))
                            runCatching { curWm.updateViewLayout(view, p) }
                            true
                        } else {
                            false
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val wasDragging = isDragging
                        isDragging = false
                        wasDragging
                    }
                    else -> false
                }
            }

            try {
                wm.addView(view, params)
                composeView = view
            } catch (_: Throwable) {
                owner.destroy()
                lifecycleOwner = null
                layoutParams = null
            }
        }
    }

    fun dismiss() {
        mainHandler.post {
            val view = composeView
            val wm = windowManager
            if (view != null && wm != null) {
                runCatching { wm.removeView(view) }
            }
            composeView = null
            layoutParams = null
            lifecycleOwner?.destroy()
            lifecycleOwner = null
            windowManager = null
        }
    }

    private class RecorderOverlayLifecycleOwner :
        LifecycleOwner,
        ViewModelStoreOwner,
        SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val store = ViewModelStore()
        private val savedStateController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore: ViewModelStore get() = store
        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun performRestore() {
            savedStateController.performRestore(null)
        }

        fun handleLifecycleEvent(event: Lifecycle.Event) {
            registry.handleLifecycleEvent(event)
        }

        fun destroy() {
            runCatching {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
            store.clear()
        }
    }
}

@Composable
private fun RecordingPillContent(
    onUndo: () -> Unit,
    onTogglePause: () -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit
) {
    val state by MacroRecorder.state.collectAsState()
    val pulseTransition = rememberInfiniteTransition(label = "rec_dot_pulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_dot_alpha"
    )

    val stepCount = MacroRecorder.liveStepCount()
    val subtitle = state.lastNotice.ifBlank {
        if (state.isPaused) {
            tr("Запись на паузе", "Recording paused")
        } else {
            tr("Повторите действия в приложении", "Perform actions in your app")
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(
            width = 1.dp,
            color = if (state.isPaused) {
                StatusWarning.copy(alpha = 0.55f)
            } else {
                StatusError.copy(alpha = 0.45f)
            }
        ),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .alpha(if (state.isPaused) 1f else dotAlpha)
                    .clip(CircleShape)
                    .background(if (state.isPaused) StatusWarning else StatusError)
            )

            Column(
                modifier = Modifier.widthIn(min = 100.dp, max = 168.dp)
            ) {
                Text(
                    text = if (state.isPaused) {
                        tr("Пауза · ${PluralUtils.steps(stepCount)}", "Paused · ${PluralUtils.steps(stepCount)}")
                    } else {
                        tr("Запись · ${PluralUtils.steps(stepCount)}", "Rec · ${PluralUtils.steps(stepCount)}")
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.micro,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (stepCount > 0) {
                PillIconButton(
                    icon = RunnerIcons.Undo,
                    contentDescription = tr("Отменить шаг", "Undo step"),
                    onClick = onUndo
                )
            }

            PillIconButton(
                icon = if (state.isPaused) RunnerIcons.PlayArrow else RunnerIcons.Pause,
                contentDescription = if (state.isPaused) tr("Продолжить", "Resume") else tr("Пауза", "Pause"),
                onClick = onTogglePause
            )

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onFinish)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = RunnerIcons.StopFilled,
                        contentDescription = tr("Остановить и сохранить", "Stop and save"),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(1.dp))

            PillIconButton(
                icon = RunnerIcons.Close,
                contentDescription = tr("Отмена", "Cancel"),
                onClick = onCancel
            )
        }
    }
}

@Composable
private fun PillIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp)
        )
    }
}
