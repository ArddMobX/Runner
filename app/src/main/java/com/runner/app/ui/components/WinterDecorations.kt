package com.runner.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.runner.app.ui.theme.MotionSettings
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Спокойная палитра зимних элементов, адаптированная под тёмную, AMOLED и светлую темы.
 * Не перекрашивает пользовательскую тему и не создаёт кислотных неоновых бликов.
 */
internal data class WinterPalette(
    val snowCore: Color,
    val snowRim: Color,
    val frostGlow: Color,
    val frostHairline: Color,
    val flakeAlphaScale: Float,
    val cornerGlowAlpha: Float
)

internal fun winterPaletteForSurface(isDark: Boolean): WinterPalette = if (isDark) {
    WinterPalette(
        snowCore = Color(0xFFF2F6FB),
        snowRim = Color(0xFFD5E6F7),
        frostGlow = Color(0xFFCDE3F7),
        frostHairline = Color(0xFFE4F0FC),
        flakeAlphaScale = 1.0f,
        cornerGlowAlpha = 0.06f
    )
} else {
    WinterPalette(
        snowCore = Color(0xFFE3EEF9),
        snowRim = Color(0xFFBDD4EA),
        frostGlow = Color(0xFF9AC2E6),
        frostHairline = Color(0xFFA9C8E4),
        flakeAlphaScale = 0.92f,
        cornerGlowAlpha = 0.10f
    )
}

private data class SnowFlake(
    var xNorm: Float,
    var yNorm: Float,
    val radiusPx: Float,
    val fallSpeed: Float,
    val swayFreq: Float,
    val swayAmp: Float,
    val phase: Float,
    val baseAlpha: Float,
    val depthLayer: Int // 0 — дальний лёгкий слой, 1 — ближний чуть крупнее
)

/**
 * Деликатный атмосферный снегопад и лёгкий морозный иней по верхним углам экрана.
 *
 * Особенности:
 * - Рисуется на одном лёгком Canvas **под** сообщениями на низкой прозрачности — текст и код
 *   остаются полностью контрастными.
 * - Поддерживает живую микро-физику: при отправке сообщения ([gustSignal]) снежинки ловят
 *   короткий мягкий порыв ветра и плавно возвращаются в спокойный полёт.
 * - Полностью замирает в фоне (ON_PAUSE) и при выключенных анимациях ([MotionSettings.enabled]).
 */
@Composable
fun WinterSnowfallBackground(
    enabled: Boolean,
    isEmptyChat: Boolean,
    gustSignal: Int = 0,
    modifier: Modifier = Modifier
) {
    if (!enabled) return

    val density = LocalDensity.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = remember(isDark) { winterPaletteForSurface(isDark) }
    val lifecycleOwner = LocalLifecycleOwner.current

    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val flakes = remember(density) {
        val rnd = Random(2026)
        List(TOTAL_FLAKES) { idx ->
            val near = idx % 3 == 0
            val radiusDp = if (near) {
                1.85f + rnd.nextFloat() * 1.45f
            } else {
                0.95f + rnd.nextFloat() * 0.95f
            }
            SnowFlake(
                xNorm = rnd.nextFloat(),
                yNorm = rnd.nextFloat(),
                radiusPx = radiusDp * density.density,
                fallSpeed = if (near) {
                    0.000038f + rnd.nextFloat() * 0.000024f
                } else {
                    0.000018f + rnd.nextFloat() * 0.000014f
                },
                swayFreq = 0.55f + rnd.nextFloat() * 0.75f,
                swayAmp = if (near) 0.011f else 0.0055f,
                phase = rnd.nextFloat() * 6.283f,
                baseAlpha = if (near) {
                    0.13f + rnd.nextFloat() * 0.11f
                } else {
                    0.055f + rnd.nextFloat() * 0.065f
                },
                depthLayer = if (near) 1 else 0
            )
        }
    }

    var gustImpulse by remember { mutableFloatStateOf(0f) }
    var lastGustSeen by remember { mutableStateOf(gustSignal) }
    LaunchedEffect(gustSignal) {
        if (gustSignal != lastGustSeen) {
            lastGustSeen = gustSignal
            if (MotionSettings.enabled) {
                gustImpulse = 1f
            }
        }
    }

    var elapsedSec by remember { mutableFloatStateOf(0f) }
    var animTick by remember { mutableLongStateOf(1L) }

    LaunchedEffect(enabled, MotionSettings.enabled, isResumed, flakes) {
        if (!MotionSettings.enabled || !isResumed) {
            animTick = 1L
            return@LaunchedEffect
        }
        var prevNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (prevNanos == 0L) {
                    prevNanos = frameNanos
                    animTick = frameNanos
                    return@withFrameNanos
                }
                val dtMs = ((frameNanos - prevNanos) / 1_000_000f).coerceIn(0f, 64f)
                prevNanos = frameNanos
                val dtSec = dtMs / 1000f
                elapsedSec += dtSec

                val currentGust = gustImpulse
                if (currentGust > 0.002f) {
                    gustImpulse = currentGust * exp(-dtSec * 2.3f)
                } else if (currentGust != 0f) {
                    gustImpulse = 0f
                }

                val windShiftX = currentGust * dtSec * 0.09f
                val gustFallBoost = 1f + currentGust * 0.65f

                for (i in flakes.indices) {
                    val f = flakes[i]
                    val layerFactor = if (f.depthLayer == 1) 1.0f else 0.55f
                    f.yNorm += f.fallSpeed * dtMs * gustFallBoost
                    f.xNorm += windShiftX * layerFactor
                    if (f.yNorm > 1.04f) {
                        f.yNorm = -0.04f
                        f.xNorm = ((f.xNorm + 0.37f) % 1f + 1f) % 1f
                    }
                    if (f.xNorm > 1.04f) f.xNorm -= 1.08f
                    if (f.xNorm < -0.04f) f.xNorm += 1.08f
                }
                animTick = frameNanos
            }
        }
    }

    Canvas(modifier = modifier) {
        // Привязываем draw-фазу к кадрам без лишней рекомпозиции дерева.
        if (animTick == Long.MIN_VALUE) return@Canvas
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // 1. Едва заметный морозный иней в верхних углах экрана
        val glowAlpha = palette.cornerGlowAlpha * if (isEmptyChat) 1.0f else 0.58f
        val cornerRadius = w * 0.62f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.frostGlow.copy(alpha = glowAlpha),
                    Color.Transparent
                ),
                center = Offset(0f, 0f),
                radius = cornerRadius
            ),
            radius = cornerRadius,
            center = Offset(0f, 0f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.frostGlow.copy(alpha = glowAlpha * 0.85f),
                    Color.Transparent
                ),
                center = Offset(w, 0f),
                radius = cornerRadius * 0.9f
            ),
            radius = cornerRadius * 0.9f,
            center = Offset(w, 0f)
        )

        // 2. Два слоя мягких снежных частиц (в активном чате приглушены, чтобы не мешать чтению)
        val visibleCount = if (isEmptyChat) TOTAL_FLAKES else CHAT_FLAKES
        val chatDim = if (isEmptyChat) 1.0f else 0.56f
        val time = elapsedSec

        for (i in 0 until visibleCount) {
            val f = flakes[i]
            val sway = sin(time * f.swayFreq + f.phase) * f.swayAmp
            val cx = ((f.xNorm + sway) * w).coerceIn(-12f, w + 12f)
            val cy = f.yNorm * h

            // Мягкое затухание у самого нижнего края (за полем ввода)
            val bottomFade = if (f.yNorm > 0.86f) {
                ((1.0f - f.yNorm) / 0.14f).coerceIn(0f, 1f)
            } else {
                1f
            }
            val alpha = (f.baseAlpha * palette.flakeAlphaScale * chatDim * bottomFade).coerceIn(0f, 0.35f)
            if (alpha <= 0.005f) continue

            if (f.depthLayer == 1) {
                // Мягкий пушистый ореол у ближних частиц
                drawCircle(
                    color = palette.snowRim.copy(alpha = alpha * 0.32f),
                    radius = f.radiusPx * 1.85f,
                    center = Offset(cx, cy)
                )
            }
            drawCircle(
                color = palette.snowCore.copy(alpha = alpha),
                radius = f.radiusPx,
                center = Offset(cx, cy)
            )
        }
    }
}

private const val TOTAL_FLAKES = 34
private const val CHAT_FLAKES = 20

/**
 * Деликатная органическая «снежная шапка» и морозный блик вдоль верхнего скруглённого
 * края капсулы поля ввода ([ChatInputBar]) или пилюли выбора модели ([ModelChip]).
 *
 * Повторяет точную геометрию скругления контейнера через [clipPath], поэтому
 * никогда не вылезает за границы и не перекрывает текст или кнопки.
 */
fun Modifier.winterSnowCap(
    enabled: Boolean,
    cornerRadius: Dp = 28.dp,
    maxThickness: Dp = 4.8.dp,
    subtle: Boolean = false
): Modifier = if (!enabled) {
    this
} else {
    composed {
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val palette = remember(isDark) { winterPaletteForSurface(isDark) }
        val snowPath = remember { Path() }
        val clipRoundPath = remember { Path() }

        drawWithContent {
            drawContent()

            val w = size.width
            val h = size.height
            if (w <= 4f || h <= 4f) return@drawWithContent

            val rPx = cornerRadius.toPx().coerceAtMost(minOf(w, h) / 2f)
            val thickPx = maxThickness.toPx().coerceAtMost(h * 0.24f)
            val alphaScale = if (subtle) 0.72f else 1.0f

            clipRoundPath.reset()
            clipRoundPath.addRoundRect(
                RoundRect(
                    rect = Rect(0f, 0f, w, h),
                    cornerRadius = CornerRadius(rPx, rPx)
                )
            )

            clipPath(clipRoundPath) {
                // Органическая плавная линия снега по верхнему краю (кубические Безье)
                snowPath.reset()
                snowPath.moveTo(0f, 0f)
                snowPath.lineTo(w, 0f)
                snowPath.lineTo(w, thickPx * 0.34f)
                snowPath.cubicTo(
                    w * 0.86f, thickPx * 0.95f,
                    w * 0.72f, thickPx * 0.42f,
                    w * 0.54f, thickPx * 0.82f
                )
                snowPath.cubicTo(
                    w * 0.36f, thickPx * 1.12f,
                    w * 0.18f, thickPx * 0.45f,
                    0f, thickPx * 0.40f
                )
                snowPath.close()

                val snowBrush = Brush.verticalGradient(
                    colors = listOf(
                        palette.snowCore.copy(alpha = (if (isDark) 0.62f else 0.82f) * alphaScale),
                        palette.snowRim.copy(alpha = (if (isDark) 0.28f else 0.42f) * alphaScale),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = thickPx * 1.18f
                )
                drawPath(path = snowPath, brush = snowBrush)

                // Тонкая «хрустальная» кромка инея по самому верху
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            palette.frostHairline.copy(alpha = (if (isDark) 0.38f else 0.55f) * alphaScale),
                            palette.snowCore.copy(alpha = (if (isDark) 0.46f else 0.68f) * alphaScale),
                            palette.frostHairline.copy(alpha = (if (isDark) 0.34f else 0.50f) * alphaScale),
                            Color.Transparent
                        )
                    ),
                    topLeft = Offset(0f, 0f),
                    size = androidx.compose.ui.geometry.Size(w, 1.1.dp.toPx())
                )

                // Пара едва заметных морозных искорок на гребне сугробика
                if (!subtle && w > 120.dp.toPx()) {
                    val sparkAlpha = (if (isDark) 0.52f else 0.68f) * alphaScale
                    drawCircle(
                        color = palette.snowCore.copy(alpha = sparkAlpha),
                        radius = 1.05.dp.toPx(),
                        center = Offset(w * 0.27f, thickPx * 0.36f)
                    )
                    drawCircle(
                        color = palette.snowCore.copy(alpha = sparkAlpha * 0.85f),
                        radius = 0.9.dp.toPx(),
                        center = Offset(w * 0.69f, thickPx * 0.32f)
                    )
                    drawCircle(
                        color = palette.frostHairline.copy(alpha = sparkAlpha * 0.7f),
                        radius = 0.8.dp.toPx(),
                        center = Offset(w * 0.84f, thickPx * 0.40f)
                    )
                }
            }
        }
    }
}
