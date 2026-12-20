package com.runner.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.runner.app.ui.theme.MotionSettings
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale
import com.runner.app.ui.theme.bounceClick
import com.runner.app.util.ImageUtils
import com.runner.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** Вычисляет безопасные границы панорамирования при масштабе [scale], чтобы фото не улетало за экран. */
internal fun computeZoomedPanBounds(
    scale: Float,
    containerWidth: Float,
    containerHeight: Float
): Pair<Float, Float> {
    if (scale <= 1f || containerWidth <= 0f || containerHeight <= 0f) {
        return 0f to 0f
    }
    val maxX = ((scale - 1f) * containerWidth) / 2f
    val maxY = ((scale - 1f) * containerHeight) / 2f
    return maxX to maxY
}

/** Переключает масштаб по двойному тапу между 1x и 2.5x. */
internal fun toggleDoubleTapScale(currentScale: Float): Float =
    if (currentScale > 1.25f) 1f else 2.5f

/** Возвращает true, если вертикальный свайп должен закрыть просмотрщик фото. */
internal fun shouldDismissOnVerticalDrag(
    dragY: Float,
    thresholdPx: Float,
    scale: Float
): Boolean = scale <= 1.05f && thresholdPx > 0f && abs(dragY) >= thresholdPx

/**
 * Полноэкранный просмотрщик прикреплённых фотографий (Lightbox):
 * - pinch-to-zoom двумя пальцами и двойной тап `2.5x`;
 * - перелистывание свайпом, если фото несколько (`1 / N`);
 * - закрытие свайпом вниз или кнопкой `✕`;
 * - быстрая кнопка «Поделиться / Открыть».
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageLightboxDialog(
    imagePaths: List<String>,
    initialIndex: Int = 0,
    onDismiss: () -> Unit
) {
    if (imagePaths.isEmpty()) return

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }

    val safeInitial = initialIndex.coerceIn(0, imagePaths.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial) { imagePaths.size }
    var activePageZoomed by remember { mutableStateOf(false) }
    var dismissDragY by remember { mutableFloatStateOf(0f) }
    var entered by remember { mutableStateOf(!MotionSettings.enabled) }

    LaunchedEffect(Unit) {
        entered = true
    }

    LaunchedEffect(pagerState.currentPage) {
        activePageZoomed = false
        dismissDragY = 0f
    }

    val enterAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = MotionTokens.effectsFast(),
        label = "lightbox_enter_alpha"
    )
    val enterScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.92f,
        animationSpec = MotionTokens.spatialDefault(),
        label = "lightbox_enter_scale"
    )
    val backdropAlpha by animateFloatAsState(
        targetValue = (1f - (abs(dismissDragY) / (dismissThresholdPx * 2.2f))).coerceIn(0.35f, 0.96f),
        animationSpec = MotionTokens.effectsFast(),
        label = "lightbox_backdrop"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha * enterAlpha))
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !activePageZoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = enterScale
                        scaleY = enterScale
                        alpha = enterAlpha
                    }
            ) { page ->
                ZoomableLightboxPage(
                    path = imagePaths[page],
                    dismissThresholdPx = dismissThresholdPx,
                    onZoomChanged = { zoomed ->
                        if (pagerState.currentPage == page) {
                            activePageZoomed = zoomed
                        }
                    },
                    onDismissDragChanged = { dy ->
                        if (pagerState.currentPage == page) {
                            dismissDragY = dy
                        }
                    },
                    onDismiss = onDismiss
                )
            }

            // Верхняя панель: закрыть, счётчик страниц и поделиться
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LightboxActionCircle(
                    icon = RunnerIcons.Close,
                    contentDescription = tr("Закрыть просмотр", "Close preview"),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                    }
                )

                if (imagePaths.size > 1) {
                    Surface(
                        shape = RunnerShapes.pill,
                        color = Color.Black.copy(alpha = 0.56f)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${imagePaths.size}",
                            color = Color.White,
                            fontSize = TypeScale.caption,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                LightboxActionCircle(
                    icon = RunnerIcons.OpenInNew,
                    contentDescription = tr("Поделиться фото", "Share photo"),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val currentPath = imagePaths.getOrNull(pagerState.currentPage)
                        if (currentPath != null) {
                            shareLightboxImage(context, currentPath)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun LightboxActionCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.56f))
            .semantics(mergeDescendants = true) { role = Role.Button }
            .bounceClick(scaleDown = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

private sealed interface LightboxImageState {
    data object Loading : LightboxImageState
    data class Ready(val bitmap: ImageBitmap) : LightboxImageState
    data object Failed : LightboxImageState
}

@Composable
private fun ZoomableLightboxPage(
    path: String,
    dismissThresholdPx: Float,
    onZoomChanged: (Boolean) -> Unit,
    onDismissDragChanged: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val imageState = produceState<LightboxImageState>(
        initialValue = LightboxImageState.Loading,
        key1 = path
    ) {
        value = withContext(Dispatchers.IO) {
            val decoded = ImageUtils.decodeOrientedBitmap(context, path, maxDimension = 2048)
            if (decoded != null) {
                LightboxImageState.Ready(decoded.asImageBitmap())
            } else {
                LightboxImageState.Failed
            }
        }
    }

    var scale by remember(path) { mutableFloatStateOf(1f) }
    var offset by remember(path) { mutableStateOf(Offset.Zero) }
    var dismissY by remember(path) { mutableFloatStateOf(0f) }
    var isGesturing by remember(path) { mutableStateOf(false) }
    var containerWidth by remember { mutableFloatStateOf(0f) }
    var containerHeight by remember { mutableFloatStateOf(0f) }

    val animatedScale by animateFloatAsState(
        targetValue = scale,
        animationSpec = MotionTokens.spatialFast(),
        label = "lightbox_scale"
    )
    val animatedDismissY by animateFloatAsState(
        targetValue = dismissY,
        animationSpec = MotionTokens.spatialFast(),
        label = "lightbox_dismiss_y"
    )

    val effectiveScale = if (isGesturing) scale else animatedScale
    val effectiveDismissY = if (isGesturing) dismissY else animatedDismissY

    LaunchedEffect(scale) {
        onZoomChanged(scale > 1.05f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { sz ->
                containerWidth = sz.width.toFloat()
                containerHeight = sz.height.toFloat()
            }
            .pointerInput(path) {
                detectTapGestures(
                    onDoubleTap = {
                        val next = toggleDoubleTapScale(scale)
                        scale = next
                        if (next <= 1.05f) {
                            offset = Offset.Zero
                        }
                    }
                )
            }
            .pointerInput(path, dismissThresholdPx) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var verticalDismissLocked = false
                    var horizontalPagerLocked = false
                    var accDx = 0f
                    var accDy = 0f

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pressed.size >= 2) {
                            isGesturing = true
                            verticalDismissLocked = false
                            dismissY = 0f
                            onDismissDragChanged(0f)
                            val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                            val (maxX, maxY) = computeZoomedPanBounds(newScale, containerWidth, containerHeight)
                            scale = newScale
                            offset = if (newScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                )
                            }
                            pressed.forEach { it.consume() }
                        } else if (scale > 1.05f) {
                            isGesturing = true
                            val (maxX, maxY) = computeZoomedPanBounds(scale, containerWidth, containerHeight)
                            offset = Offset(
                                x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                            )
                            pressed.forEach { it.consume() }
                        } else {
                            accDx += panChange.x
                            accDy += panChange.y
                            if (!verticalDismissLocked && !horizontalPagerLocked) {
                                if (abs(accDy) > touchSlop && abs(accDy) > abs(accDx) * 1.25f) {
                                    verticalDismissLocked = true
                                } else if (abs(accDx) > touchSlop && abs(accDx) >= abs(accDy)) {
                                    horizontalPagerLocked = true
                                }
                            }
                            if (verticalDismissLocked) {
                                isGesturing = true
                                dismissY += panChange.y
                                onDismissDragChanged(dismissY)
                                pressed.forEach { it.consume() }
                            }
                        }
                    }

                    isGesturing = false
                    if (scale < 1.02f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                    if (shouldDismissOnVerticalDrag(dismissY, dismissThresholdPx, scale)) {
                        onDismiss()
                    } else {
                        dismissY = 0f
                        onDismissDragChanged(0f)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when (val state = imageState.value) {
            is LightboxImageState.Ready -> {
                Image(
                    bitmap = state.bitmap,
                    contentDescription = tr("Просмотр фотографии", "Photo preview"),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = effectiveScale
                            scaleY = effectiveScale
                            translationX = offset.x
                            translationY = offset.y + effectiveDismissY
                        }
                )
            }
            LightboxImageState.Loading -> {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp)
                )
            }
            LightboxImageState.Failed -> {
                Icon(
                    imageVector = RunnerIcons.BrokenImage,
                    contentDescription = tr("Изображение недоступно", "Image unavailable"),
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(44.dp)
                )
            }
        }
    }
}

private fun shareLightboxImage(context: Context, pathOrUri: String) {
    try {
        val shareUri: Uri = if (pathOrUri.startsWith("content://")) {
            Uri.parse(pathOrUri)
        } else {
            val cleanPath = if (pathOrUri.startsWith("file://")) {
                Uri.parse(pathOrUri).path.orEmpty()
            } else {
                pathOrUri
            }
            val file = File(cleanPath)
            if (!file.exists()) {
                Toast.makeText(context, tr("Файл изображения не найден", "Image file not found"), Toast.LENGTH_SHORT).show()
                return
            }
            val authority = "${context.packageName}.fileprovider"
            runCatching {
                FileProvider.getUriForFile(context, authority, file)
            }.getOrElse {
                val shareDir = File(context.cacheDir, "chat_images").apply { mkdirs() }
                val ext = file.extension.ifBlank { "jpg" }
                val copy = File(shareDir, "share_${System.currentTimeMillis()}.$ext")
                file.copyTo(copy, overwrite = true)
                FileProvider.getUriForFile(context, authority, copy)
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, tr("Поделиться фото", "Share photo"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        Toast.makeText(context, tr("Не удалось открыть фото", "Couldn't open photo"), Toast.LENGTH_SHORT).show()
    }
}
