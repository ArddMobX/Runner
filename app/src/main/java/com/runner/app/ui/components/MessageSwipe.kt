package com.runner.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.runner.app.ui.theme.MotionTokens
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Рассчитывает мягкое резиновое смещение сообщения при свайпе влево (отрицательное X).
 */
internal fun computeSwipeRevealOffset(rawDragX: Float, maxRevealPx: Float): Float {
    if (rawDragX >= 0f || maxRevealPx <= 0f) return 0f
    val mag = -rawDragX
    val damped = if (mag <= maxRevealPx) {
        mag
    } else {
        maxRevealPx + (mag - maxRevealPx) * 0.22f
    }
    return -damped.coerceAtMost(maxRevealPx * 1.25f)
}

internal fun shouldTriggerMessageSwipe(offsetX: Float, triggerThresholdPx: Float): Boolean =
    triggerThresholdPx > 0f && offsetX <= -triggerThresholdPx

/**
 * Быстрый свайп влево по сообщению в чате (редактирование / ветвление):
 * - Не мешает тапам и долгим нажатиям (`down` не поглощается).
 * - Не мешает вертикальному скроллу `LazyColumn` и системному свайпу назад (вправо).
 * - Уступает горизонтально прокручиваемым блокам кода, таблицам и галерее изображений
 *   (`change.isConsumed` проверяется после обработки детьми).
 */
@Composable
fun SwipeableMessageWrapper(
    enabled: Boolean,
    icon: ImageVector,
    contentDescription: String,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        Box(modifier = modifier.fillMaxWidth()) { content() }
        return
    }

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxRevealPx = remember(density) { with(density) { 58.dp.toPx() } }
    val triggerThresholdPx = remember(density) { with(density) { 44.dp.toPx() } }
    val offsetX = remember { Animatable(0f) }
    val latestOnTrigger by rememberUpdatedState(onTrigger)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(enabled, maxRevealPx, triggerThresholdPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var accumDx = 0f
                    var accumDy = 0f
                    var lastOffset = 0f
                    var locked = false
                    var hapticFired = false
                    var releasedNormally = false
                    val touchSlop = viewConfiguration.touchSlop

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (locked) change.consume()
                            releasedNormally = true
                            break
                        }
                        if (change.isConsumed) {
                            break
                        }
                        val delta = change.positionChange()
                        if (!locked) {
                            accumDx += delta.x
                            accumDy += delta.y
                            if (abs(accumDy) > touchSlop && abs(accumDy) >= abs(accumDx) * 0.8f) {
                                break
                            }
                            if (accumDx > touchSlop) {
                                break
                            }
                            if (accumDx < -touchSlop && abs(accumDx) > abs(accumDy) * 1.5f) {
                                locked = true
                                change.consume()
                                lastOffset = computeSwipeRevealOffset(accumDx + touchSlop, maxRevealPx)
                                val snap = lastOffset
                                scope.launch { offsetX.snapTo(snap) }
                            }
                        } else {
                            change.consume()
                            accumDx += delta.x
                            lastOffset = computeSwipeRevealOffset(accumDx + touchSlop, maxRevealPx)
                            val snap = lastOffset
                            scope.launch { offsetX.snapTo(snap) }
                            val crossed = shouldTriggerMessageSwipe(lastOffset, triggerThresholdPx)
                            if (crossed && !hapticFired) {
                                hapticFired = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (!crossed && hapticFired) {
                                hapticFired = false
                            }
                        }
                    }

                    if (locked) {
                        val shouldFire = releasedNormally && shouldTriggerMessageSwipe(lastOffset, triggerThresholdPx)
                        scope.launch {
                            offsetX.animateTo(0f, animationSpec = MotionTokens.fluidSpring())
                        }
                        if (shouldFire) {
                            latestOnTrigger()
                        }
                    }
                }
            }
    ) {
        val progress = if (triggerThresholdPx > 0f) {
            (-offsetX.value / triggerThresholdPx).coerceIn(0f, 1f)
        } else {
            0f
        }
        if (progress > 0.04f) {
            val active = progress >= 1f
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .size(34.dp)
                    .graphicsLayer {
                        val scale = 0.65f + 0.35f * progress + if (active) 0.08f else 0f
                        scaleX = scale
                        scaleY = scale
                        alpha = progress
                    }
                    .clip(CircleShape)
                    .background(
                        if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    )
                    .border(
                        BorderStroke(
                            0.8.dp,
                            if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            }
                        ),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = if (active) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
        ) {
            content()
        }
    }
}
