package com.runner.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.runner.app.data.ReasoningEffort
import com.runner.app.data.ResolvedReasoningEffort
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.tr
import kotlin.math.roundToInt

/**
 * Сдержанный цвет индикатора Effort:
 * - Minimal / Low / Medium — контрастный спокойный тон;
 * - High — основной тон текста;
 * - Extra High / Max — деликатный акцент темы.
 */
@Composable
fun effortTintColor(effort: ReasoningEffort): Color = when {
    effort.isAccent -> MaterialTheme.colorScheme.primary
    effort == ReasoningEffort.HIGH -> MaterialTheme.colorScheme.onSurface
    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
}

/** Преобразует нормализованную позицию ползунка [0f..1f] в индекс ближайшего уровня размышлений. */
internal fun resolveEffortIndexForFraction(fraction: Float, count: Int): Int {
    if (count <= 1) return 0
    return (fraction.coerceIn(0f, 1f) * (count - 1)).roundToInt().coerceIn(0, count - 1)
}

/** Преобразует индекс уровня размышлений в нормализованную позицию ползунка [0f..1f]. */
internal fun effortFractionForIndex(index: Int, count: Int): Float {
    if (count <= 1) return 1f
    return (index.coerceIn(0, count - 1).toFloat() / (count - 1).toFloat()).coerceIn(0f, 1f)
}

/**
 * Современная нижняя шторка выбора уровня размышлений с тактильным ползунком
 * в стиле ChatGPT / Codex.
 * Показывает только реально поддерживаемые текущей моделью уровни.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReasoningEffortMenu(
    expanded: Boolean,
    supportedEfforts: List<ReasoningEffort>,
    activeEffort: ReasoningEffort?,
    isMandatory: Boolean,
    onSelect: (ReasoningEffort) -> Unit,
    onDismiss: () -> Unit
) {
    if (!expanded || supportedEfforts.isEmpty()) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val initialIndex = supportedEfforts.indexOf(activeEffort).takeIf { it >= 0 } ?: 0
    var selectedIndex by remember(supportedEfforts) { mutableIntStateOf(initialIndex) }

    LaunchedEffect(activeEffort, supportedEfforts) {
        val synced = supportedEfforts.indexOf(activeEffort)
        if (synced >= 0) {
            selectedIndex = synced
        }
    }

    val currentEffort = supportedEfforts.getOrElse(selectedIndex) { supportedEfforts.first() }
    val isAccentLevel = currentEffort.isDeep || currentEffort.isAccent

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RunnerShapes.sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Уровень размышлений", "Reasoning effort"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.headline,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (isMandatory) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr("Модель всегда использует размышления", "This model always uses reasoning"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                EffortActiveBadge(effort = currentEffort)
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (supportedEfforts.size > 1) {
                EffortStepperSlider(
                    efforts = supportedEfforts,
                    selectedIndex = selectedIndex,
                    onIndexPreview = { nextIdx ->
                        if (nextIdx != selectedIndex) {
                            selectedIndex = nextIdx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(supportedEfforts[nextIdx])
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            val winterThemeActive = LocalWinterThemeActive.current
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .winterFrostCorners(
                        enabled = winterThemeActive,
                        cornerRadius = 18.dp,
                        corners = FrostCorners.TOP_RIGHT,
                        intensity = 0.80f
                    ),
                shape = RunnerShapes.large,
                color = if (isAccentLevel) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
                }
            ) {
                AnimatedContent(
                    targetState = currentEffort,
                    transitionSpec = { MotionTokens.contentSwapTransition() },
                    label = "effort_subtitle"
                ) { effort ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    if (effort == ReasoningEffort.NONE) {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (effort == ReasoningEffort.NONE) {
                                Box(
                                    modifier = Modifier
                                        .width(10.dp)
                                        .height(2.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                            } else {
                                EffortLevelBars(
                                    activeBars = effort.bars,
                                    activeColor = MaterialTheme.colorScheme.primary,
                                    inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = effort.localizedTitle(),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.label,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = effort.localizedSubtitle(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onDismiss,
                shape = RunnerShapes.pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = tr("Готово", "Done"),
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun EffortActiveBadge(effort: ReasoningEffort) {
    val isAccent = effort.isDeep || effort.isAccent
    val bgColor by animateColorAsState(
        targetValue = when {
            effort == ReasoningEffort.NONE -> MaterialTheme.colorScheme.surfaceContainerHigh
            isAccent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "effort_badge_bg"
    )
    val fgColor by animateColorAsState(
        targetValue = when {
            effort == ReasoningEffort.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
            isAccent -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "effort_badge_fg"
    )

    Surface(
        shape = RunnerShapes.pill,
        color = bgColor
    ) {
        AnimatedContent(
            targetState = effort,
            transitionSpec = { MotionTokens.contentSwapTransition() },
            label = "effort_badge_content"
        ) { target ->
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (target != ReasoningEffort.NONE) {
                    EffortLevelBars(
                        activeBars = target.bars,
                        activeColor = fgColor,
                        inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
                    )
                }
                Text(
                    text = target.localizedTitle(),
                    color = fgColor,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Тактильный дискретный ползунок уровня размышлений в стиле ChatGPT / Codex:
 * тянется пальцем с примагничиванием и перещёлкивается тапом по делению.
 */
@Composable
private fun EffortStepperSlider(
    efforts: List<ReasoningEffort>,
    selectedIndex: Int,
    onIndexPreview: (Int) -> Unit
) {
    val density = LocalDensity.current
    val trackHeight = 46.dp
    val thumbSize = 38.dp
    val thumbInsetPx = with(density) { 4.dp.toPx() }
    val thumbSizePx = with(density) { thumbSize.toPx() }

    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(effortFractionForIndex(selectedIndex, efforts.size)) }

    val snappedFraction = effortFractionForIndex(selectedIndex, efforts.size)
    val animatedFraction by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else snappedFraction,
        animationSpec = MotionTokens.spatialFast(),
        label = "effort_slider_fraction"
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.07f else 1f,
        animationSpec = MotionTokens.spatialFast(),
        label = "effort_thumb_scale"
    )

    val currentEffort = efforts.getOrElse(selectedIndex) { efforts.first() }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val thumbBg by animateColorAsState(
        targetValue = if (currentEffort == ReasoningEffort.NONE) {
            MaterialTheme.colorScheme.outline
        } else {
            primaryColor
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "effort_thumb_bg"
    )
    val fillAlpha by animateFloatAsState(
        targetValue = when {
            currentEffort == ReasoningEffort.NONE -> 0.14f
            currentEffort.isAccent -> 0.42f
            currentEffort.isDeep -> 0.34f
            else -> 0.24f
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "effort_fill_alpha"
    )

    fun xToFraction(xPx: Float): Float {
        val usable = (trackWidthPx - thumbSizePx - thumbInsetPx * 2f).coerceAtLeast(1f)
        return ((xPx - thumbInsetPx - thumbSizePx / 2f) / usable).coerceIn(0f, 1f)
    }

    val winterThemeActive = LocalWinterThemeActive.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RunnerShapes.pill)
                .winterFrostCorners(
                    enabled = winterThemeActive,
                    cornerRadius = 23.dp,
                    corners = FrostCorners.ALL_SUBTLE,
                    intensity = 0.80f
                )
                .onSizeChanged { size -> trackWidthPx = size.width.toFloat() }
                .pointerInput(efforts) {
                    detectTapGestures { offset ->
                        val frac = xToFraction(offset.x)
                        val idx = resolveEffortIndexForFraction(frac, efforts.size)
                        dragFraction = effortFractionForIndex(idx, efforts.size)
                        onIndexPreview(idx)
                    }
                }
                .pointerInput(efforts) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val frac = xToFraction(offset.x)
                            dragFraction = frac
                            onIndexPreview(resolveEffortIndexForFraction(frac, efforts.size))
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val frac = xToFraction(change.position.x)
                            dragFraction = frac
                            onIndexPreview(resolveEffortIndexForFraction(frac, efforts.size))
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.height / 2f
                // Базовый трек
                drawRoundRect(
                    color = trackColor,
                    cornerRadius = CornerRadius(radius, radius)
                )

                val usable = (size.width - thumbSizePx - thumbInsetPx * 2f).coerceAtLeast(1f)
                val thumbCenterX = thumbInsetPx + thumbSizePx / 2f + usable * animatedFraction

                // Активная градиентная полоса заполнения
                val fillWidth = (thumbCenterX + thumbSizePx / 2f + thumbInsetPx).coerceIn(size.height, size.width)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = fillAlpha * 0.65f),
                            primaryColor.copy(alpha = fillAlpha)
                        ),
                        startX = 0f,
                        endX = fillWidth
                    ),
                    size = Size(fillWidth, size.height),
                    cornerRadius = CornerRadius(radius, radius)
                )

                // Точки-насечки для каждого поддерживаемого уровня
                val dotRadius = 2.6.dp.toPx()
                efforts.indices.forEach { i ->
                    val dotFrac = effortFractionForIndex(i, efforts.size)
                    val cx = thumbInsetPx + thumbSizePx / 2f + usable * dotFrac
                    val isPassed = i <= selectedIndex
                    drawCircle(
                        color = if (isPassed) {
                            primaryColor.copy(alpha = 0.55f)
                        } else {
                            onSurfaceVariant.copy(alpha = 0.35f)
                        },
                        radius = dotRadius,
                        center = Offset(cx, size.height / 2f)
                    )
                }
            }

            // Пружинный круглый ползунок (thumb)
            val usablePx = (trackWidthPx - thumbSizePx - thumbInsetPx * 2f).coerceAtLeast(0f)
            val thumbLeftPx = (thumbInsetPx + usablePx * animatedFraction).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbLeftPx, 0) }
                    .size(thumbSize)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .clip(CircleShape)
                    .background(thumbBg),
                contentAlignment = Alignment.Center
            ) {
                if (currentEffort == ReasoningEffort.NONE) {
                    Box(
                        modifier = Modifier
                            .width(11.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                    )
                } else {
                    EffortLevelBars(
                        activeBars = currentEffort.bars,
                        activeColor = onPrimaryColor,
                        inactiveColor = onPrimaryColor.copy(alpha = 0.36f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Кликабельные подписи уровней строго под насечками
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            efforts.forEachIndexed { index, effort ->
                val isSelected = index == selectedIndex
                val labelText = effort.localizedShortLabel()
                Text(
                    text = labelText,
                    color = when {
                        isSelected && (effort.isDeep || effort.isAccent) -> MaterialTheme.colorScheme.primary
                        isSelected -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    },
                    fontSize = TypeScale.caption,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RunnerShapes.pill)
                        .clickable { onIndexPreview(index) }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
    }
}

/**
 * Компактная строка выбора Effort внутри шторки моделей (появляется только для
 * моделей с поддержкой Effort — так уровень можно включить обратно даже из NONE).
 */
@Composable
fun ReasoningEffortStrip(
    resolved: ResolvedReasoningEffort,
    onSelect: (ReasoningEffort) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!resolved.isSupported) return
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr("Уровень размышлений", "Reasoning effort"),
                color = MaterialTheme.colorScheme.outline,
                fontSize = TypeScale.micro,
                fontWeight = FontWeight.Medium
            )
            if (resolved.isMandatory) {
                Text(
                    text = tr("всегда вкл.", "always on"),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f),
                    fontSize = TypeScale.micro
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            resolved.supportedEfforts.forEach { effort ->
                val selected = effort == resolved.activeEffort
                val tint = when {
                    selected -> MaterialTheme.colorScheme.primary
                    effort == ReasoningEffort.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> effortTintColor(effort)
                }
                Row(
                    modifier = Modifier
                        .clip(RunnerShapes.pill)
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
                            }
                        )
                        .semantics(mergeDescendants = true) { role = Role.Button }
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(effort)
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (effort != ReasoningEffort.NONE) {
                        EffortLevelBars(
                            activeBars = effort.bars,
                            activeColor = tint,
                            inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                    }
                    Text(
                        text = effort.localizedShortLabel(),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontSize = TypeScale.caption,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
