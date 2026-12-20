package com.runner.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
import com.runner.app.MainActivity
import com.runner.app.data.SettingsStore
import com.runner.app.data.ThemeConfig
import com.runner.app.data.ThemeStore
import com.runner.app.service.VirtualDisplayManager
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.ui.theme.RunnerTheme
import com.runner.app.ui.theme.StatusError
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.StatusWarning
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.AppLocale
import com.runner.app.util.tr

/**
 * Компактное перетаскиваемое PiP-окошко с живым превью фонового виртуального дисплея.
 *
 * Позволяет спокойно пользоваться основным экраном телефона, видя в углу,
 * что делает Live-агент в фоне, ставить его на паузу, подтверждать рискованные
 * шаги или свернуть превью в мини-пилюлю (при сворачивании Surface отключается).
 */
object VirtualDisplayPreviewOverlay {

    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var lifecycleOwner: PreviewLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val isCollapsedState = mutableStateOf(false)
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    @Volatile
    private var active: Boolean = false

    fun isActive(): Boolean = active

    fun show(context: Context) {
        if (!Settings.canDrawOverlays(context)) {
            active = false
            return
        }
        val appCtx = context.applicationContext
        VirtualDisplayManager.dismissPreviewHook = { dismiss() }
        LiveAgentManager.previewOverlayActiveCheck = { isActive() }
        active = true

        mainHandler.post {
            if (composeView != null) return@post
            if (!Settings.canDrawOverlays(appCtx)) {
                active = false
                return@post
            }
            runCatching { AppLocale.apply(SettingsStore(appCtx).load().appLanguage) }
            isCollapsedState.value = false

            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            windowManager = wm

            val owner = PreviewLifecycleOwner()
            owner.performRestore()
            owner.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_START)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            lifecycleOwner = owner

            val dm = appCtx.resources.displayMetrics
            val density = dm.density
            val screenWidth = dm.widthPixels
            val screenHeight = dm.heightPixels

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
                x = (screenWidth - (176 * density).toInt()).coerceAtLeast((12 * density).toInt())
                y = (88 * density).toInt()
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
                        VirtualDisplayPipCard(
                            isCollapsed = isCollapsedState.value,
                            onToggleCollapse = {
                                val next = !isCollapsedState.value
                                isCollapsedState.value = next
                                if (next) {
                                    VirtualDisplayManager.detachPreviewSurface()
                                }
                            },
                            onPause = { LiveAgentManager.pause() },
                            onResume = { LiveAgentManager.resumeExecution() },
                            onStop = {
                                LiveAgentManager.stop(tr("Остановлено пользователем", "Stopped by user"))
                            },
                            onConfirm = { LiveAgentManager.confirmPendingAction(true) },
                            onCancelConfirm = { LiveAgentManager.confirmPendingAction(false) },
                            onOpenRunner = { openRunner(appCtx) },
                            onDismiss = { dismiss() }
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
                            val maxY = (screenHeight - view.height - (32 * density).toInt()).coerceAtLeast(0)
                            p.x = (initialX + dx).toInt().coerceIn(0, maxX)
                            p.y = (initialY + dy).toInt().coerceIn(
                                (24 * density).toInt(),
                                maxY.coerceAtLeast((24 * density).toInt())
                            )
                            runCatching { curWm.updateViewLayout(view, p) }
                            true
                        } else {
                            false
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val dragged = isDragging
                        isDragging = false
                        dragged
                    }
                    else -> false
                }
            }

            try {
                wm.addView(view, params)
                composeView = view
            } catch (_: Throwable) {
                active = false
                owner.destroy()
                lifecycleOwner = null
                layoutParams = null
            }
        }
    }

    fun dismiss() {
        active = false
        VirtualDisplayManager.detachPreviewSurface()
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

    private fun openRunner(context: Context) {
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

    private class PreviewLifecycleOwner :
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
private fun VirtualDisplayPipCard(
    isCollapsed: Boolean,
    onToggleCollapse: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onConfirm: () -> Unit,
    onCancelConfirm: () -> Unit,
    onOpenRunner: () -> Unit,
    onDismiss: () -> Unit
) {
    val liveState by LiveAgentManager.stateFlow.collectAsState()
    val vdState by VirtualDisplayManager.state.collectAsState()

    val statusDotColor = when {
        liveState.status == LiveAgentManager.StepStatus.ERROR -> StatusError
        liveState.isPaused -> StatusWarning
        liveState.isExecuting -> StatusSuccess
        liveState.isFinished -> StatusSuccess
        else -> MaterialTheme.colorScheme.outline
    }

    val confirmPrompt = liveState.confirmationPrompt
    val showExpanded = !isCollapsed || confirmPrompt != null

    if (!showExpanded) {
        // Компактная пилюля в свёрнутом состоянии
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .clickable(onClick = onToggleCollapse)
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Text(
                    text = if (liveState.stepIndex > 0) {
                        tr("Фон · #${liveState.stepIndex}", "BG · #${liveState.stepIndex}")
                    } else {
                        tr("Фон", "BG")
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium
                )
                if (liveState.isExecuting) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(StatusError.copy(alpha = 0.16f))
                            .clickable(onClick = onStop),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = RunnerIcons.StopFilled,
                            contentDescription = tr("Стоп", "Stop"),
                            tint = StatusError,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
        return
    }

    val aspectRatio = remember(vdState.width, vdState.height) {
        if (vdState.width > 0 && vdState.height > 0) {
            (vdState.width.toFloat() / vdState.height.toFloat()).coerceIn(0.42f, 0.72f)
        } else {
            0.5f
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = 8.dp,
        modifier = Modifier.width(164.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            // Шапка PiP-окошка
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (vdState.isActive) {
                        tr("Фон #${vdState.displayId}", "BG #${vdState.displayId}")
                    } else {
                        tr("Фон Live", "BG Live")
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                PipSmallIconButton(
                    icon = RunnerIcons.KeyboardArrowDown,
                    contentDescription = tr("Свернуть", "Minimize"),
                    onClick = onToggleCollapse
                )
                Spacer(modifier = Modifier.width(4.dp))
                if (liveState.isExecuting) {
                    PipSmallIconButton(
                        icon = RunnerIcons.StopFilled,
                        contentDescription = tr("Стоп", "Stop"),
                        tint = StatusError,
                        onClick = onStop
                    )
                } else {
                    PipSmallIconButton(
                        icon = RunnerIcons.Close,
                        contentDescription = tr("Закрыть", "Close"),
                        onClick = onDismiss
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Область превью виртуального дисплея
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (vdState.isActive && vdState.supportsSurfacePreview) {
                    VirtualDisplaySurfaceView(modifier = Modifier.fillMaxSize())
                } else {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.TouchApp,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = if (vdState.isActive) {
                                tr("Дисплей #${vdState.displayId}", "Display #${vdState.displayId}")
                            } else {
                                tr("Завершено", "Finished")
                            },
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Подтверждение рискованного шага прямо в PiP-окошке
            if (confirmPrompt != null) {
                Text(
                    text = confirmPrompt,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancelConfirm,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                    ) {
                        Text(tr("Нет", "No"), fontSize = 11.sp)
                    }
                    Button(
                        onClick = onConfirm,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                    ) {
                        Text(tr("Да", "Yes"), fontSize = 11.sp)
                    }
                }
            } else {
                // Строка статуса + быстрые кнопки Пауза / В Runner
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenRunner)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = liveState.stepDescription.ifBlank {
                            tr("Работа в фоне…", "Running in background…")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (liveState.isExecuting) {
                        Spacer(modifier = Modifier.width(4.dp))
                        PipSmallIconButton(
                            icon = if (liveState.isPaused) RunnerIcons.PlayArrow else RunnerIcons.Pause,
                            contentDescription = if (liveState.isPaused) tr("Продолжить", "Resume") else tr("Пауза", "Pause"),
                            onClick = { if (liveState.isPaused) onResume() else onPause() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VirtualDisplaySurfaceView(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val surfaceHolder = remember { mutableStateOf<Surface?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            VirtualDisplayManager.detachPreviewSurface()
            runCatching { surfaceHolder.value?.release() }
            surfaceHolder.value = null
        }
    }

    AndroidView(
        factory = {
            TextureView(context).apply {
                isOpaque = true
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        runCatching { surfaceHolder.value?.release() }
                        val newSurface = Surface(st)
                        surfaceHolder.value = newSurface
                        VirtualDisplayManager.attachPreviewSurface(newSurface)
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        VirtualDisplayManager.detachPreviewSurface()
                        runCatching { surfaceHolder.value?.release() }
                        surfaceHolder.value = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier
    )
}

@Composable
private fun PipSmallIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(13.dp)
        )
    }
}
