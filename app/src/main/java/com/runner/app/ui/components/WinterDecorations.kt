package com.runner.app.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.runner.app.ui.theme.MotionSettings
import com.runner.app.util.tr
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Активно ли сезонное зимнее оформление в текущем дереве Compose.
 * Предоставляется в `MainActivity` на основе `WinterThemePolicy.isActive(appSettings.winterThemeMode)`.
 */
val LocalWinterThemeActive = compositionLocalOf { false }

/**
 * Чистая контрастная палитра зимнего оформления под тёмную, AMOLED и светлую темы.
 */
internal data class WinterPalette(
    val crystalColor: Color,
    val dotColor: Color,
    val moundTop: Color,
    val moundBottom: Color,
    val moundHighlight: Color,
    val moundShadow: Color,
    val moundOutline: Color?,
    val frostCrystal: Color,
    val frostRim: Color,
    val flakeAlphaScale: Float
)

internal fun winterPaletteForSurface(isDark: Boolean): WinterPalette = if (isDark) {
    WinterPalette(
        crystalColor = Color(0xFFFFFFFF),
        dotColor = Color(0xFFF3F8FF),
        moundTop = Color(0xFFFFFFFF),
        moundBottom = Color(0xFFD6E4F2),
        moundHighlight = Color(0xFFFFFFFF),
        moundShadow = Color(0x5A000000),
        moundOutline = null,
        frostCrystal = Color(0xFFD6ECFF),
        frostRim = Color(0xFFC4E3FF),
        flakeAlphaScale = 1.0f
    )
} else {
    WinterPalette(
        crystalColor = Color(0xFF6B99C8),
        dotColor = Color(0xFF7FAAD6),
        moundTop = Color(0xFFFFFFFF),
        moundBottom = Color(0xFFE3EFFA),
        moundHighlight = Color(0xFFFFFFFF),
        moundShadow = Color(0x2A234060),
        moundOutline = Color(0xFFB5CEE8),
        frostCrystal = Color(0xFF6B9FD0),
        frostRim = Color(0xFF7CB0DE),
        flakeAlphaScale = 0.85f
    )
}

/**
 * 1D пружинно-массовая волна (закон Гука + связывание соседних узлов) для мягкого
 * живого гребня сугроба.
 *
 * В отличие от `snapTo` всей фигуры целиком, основание сугроба остаётся неподвижно
 * приклеенным к рамке поля ввода, а по верхнему контуру пробегает настоящая упругая
 * волна с мягким перегибом и естественным затуханием. Pure-Kotlin (покрыто JVM-тестами).
 */
internal class SnowWaveSurface(
    val nodeCount: Int = 20,
    private val tension: Float = 165f,
    private val damping: Float = 8.6f,
    private val neighborSpread: Float = 0.24f
) {
    val heights = FloatArray(nodeCount)
    val velocities = FloatArray(nodeCount)
    private val leftDeltas = FloatArray(nodeCount)
    private val rightDeltas = FloatArray(nodeCount)

    /** Передаёт плавный гауссов импульс скорости в область [normalizedCenter] (`0f..1f`). */
    fun impulse(
        normalizedCenter: Float,
        velocityDpPerSec: Float,
        spreadNorm: Float = 0.14f
    ) {
        val center = normalizedCenter.coerceIn(0.05f, 0.95f)
        val sigmaSq = (spreadNorm.coerceAtLeast(0.04f)).let { it * it }
        for (i in 1 until nodeCount - 1) {
            val u = i.toFloat() / (nodeCount - 1).toFloat()
            val d = u - center
            val weight = exp(-(d * d) / (2f * sigmaSq))
            if (weight > 0.02f) {
                velocities[i] = (velocities[i] + velocityDpPerSec * weight).coerceIn(-120f, 120f)
            }
        }
    }

    /**
     * Продвигает физику на [dtSec]. Возвращает `true`, пока волна ещё движется,
     * и `false`, когда сугроб полностью успокоился (позволяет остановить цикл кадров).
     */
    fun step(dtSec: Float): Boolean {
        val clampedDt = dtSec.coerceIn(0.001f, 0.032f)
        // Разбиваем длинный кадр на 2 подшага для полной стабильности пружин
        val subSteps = if (clampedDt > 0.017f) 2 else 1
        val hDt = clampedDt / subSteps
        var maxEnergy = 0f

        repeat(subSteps) {
            for (i in 1 until nodeCount - 1) {
                val acc = -tension * heights[i] - damping * velocities[i]
                velocities[i] += acc * hDt
                heights[i] = (heights[i] + velocities[i] * hDt).coerceIn(-4.2f, 5.8f)
            }
            // Распространение волны к соседним узлам
            repeat(2) {
                for (i in 1 until nodeCount - 1) {
                    leftDeltas[i] = neighborSpread * (heights[i] - heights[i - 1])
                    rightDeltas[i] = neighborSpread * (heights[i] - heights[i + 1])
                }
                for (i in 1 until nodeCount - 1) {
                    if (i > 1) velocities[i - 1] += leftDeltas[i] * 28f * hDt
                    if (i < nodeCount - 2) velocities[i + 1] += rightDeltas[i] * 28f * hDt
                }
            }
            heights[0] = 0f
            velocities[0] = 0f
            heights[nodeCount - 1] = 0f
            velocities[nodeCount - 1] = 0f
        }

        for (i in 1 until nodeCount - 1) {
            val e = abs(heights[i]) + abs(velocities[i]) * 0.04f
            if (e > maxEnergy) maxEnergy = e
        }
        if (maxEnergy < 0.018f) {
            heights.fill(0f)
            velocities.fill(0f)
            return false
        }
        return true
    }

    /** Линейная интерполяция смещения гребня в точке `u` (`0f..1f`). */
    fun sample(u: Float): Float {
        val clamped = u.coerceIn(0f, 1f)
        val scaled = clamped * (nodeCount - 1)
        val i0 = scaled.toInt().coerceIn(0, nodeCount - 1)
        val i1 = (i0 + 1).coerceIn(0, nodeCount - 1)
        val t = scaled - i0
        return heights[i0] * (1f - t) + heights[i1] * t
    }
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
    val isCrystal: Boolean,
    var rotationRad: Float,
    val rotationSpeed: Float
)

/**
 * Сквозной снегопад в стиле Telegram (`SnowflakesEffect`):
 * вращающиеся 6-лучевые хрустальные снежинки + чёткие белые микро-снежинки
 * без мутных серых ореолов и без обрезки под шапкой.
 */
@Composable
fun WinterSnowfallBackground(
    enabled: Boolean,
    isEmptyChat: Boolean,
    gustSignal: Int = 0,
    flakeCountOverride: Int? = null,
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

    val totalPool = flakeCountOverride ?: TOTAL_FLAKES
    val crystalCount = (totalPool * 0.30f).toInt().coerceAtLeast(3)

    val flakes = remember(density, totalPool) {
        val rnd = Random(2027 + totalPool)
        List(totalPool) { idx ->
            val crystal = idx < crystalCount
            val radiusDp = if (crystal) {
                4.0f + rnd.nextFloat() * 3.4f
            } else {
                1.05f + rnd.nextFloat() * 1.50f
            }
            SnowFlake(
                xNorm = rnd.nextFloat(),
                yNorm = rnd.nextFloat(),
                radiusPx = radiusDp * density.density,
                fallSpeed = if (crystal) {
                    0.000030f + rnd.nextFloat() * 0.000022f
                } else {
                    0.000022f + rnd.nextFloat() * 0.000028f
                },
                swayFreq = 0.55f + rnd.nextFloat() * 0.70f,
                swayAmp = if (crystal) 0.014f else 0.008f,
                phase = rnd.nextFloat() * 6.283f,
                baseAlpha = if (crystal) {
                    0.34f + rnd.nextFloat() * 0.34f
                } else {
                    0.24f + rnd.nextFloat() * 0.42f
                },
                isCrystal = crystal,
                rotationRad = rnd.nextFloat() * 6.283f,
                rotationSpeed = (if (idx % 2 == 0) 1f else -1f) * (0.28f + rnd.nextFloat() * 0.42f)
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
                    gustImpulse = currentGust * exp(-dtSec * 2.4f)
                } else if (currentGust != 0f) {
                    gustImpulse = 0f
                }

                val windShiftX = currentGust * dtSec * 0.10f
                val gustFallBoost = 1f + currentGust * 0.60f

                for (i in flakes.indices) {
                    val f = flakes[i]
                    val layerFactor = if (f.isCrystal) 1.0f else 0.72f
                    f.yNorm += f.fallSpeed * dtMs * gustFallBoost
                    f.xNorm += windShiftX * layerFactor
                    if (f.isCrystal) {
                        f.rotationRad += f.rotationSpeed * dtSec * (1f + currentGust * 1.4f)
                    }
                    if (f.yNorm > 1.05f) {
                        f.yNorm = -0.05f
                        f.xNorm = ((f.xNorm + 0.37f) % 1f + 1f) % 1f
                    }
                    if (f.xNorm > 1.05f) f.xNorm -= 1.10f
                    if (f.xNorm < -0.05f) f.xNorm += 1.10f
                }
                animTick = frameNanos
            }
        }
    }

    Canvas(modifier = modifier) {
        if (animTick == Long.MIN_VALUE) return@Canvas
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val visibleCount = if (isEmptyChat || flakeCountOverride != null) {
            flakes.size
        } else {
            minOf(CHAT_FLAKES, flakes.size)
        }
        val chatDim = if (isEmptyChat || flakeCountOverride != null) 1.0f else 0.42f
        val time = elapsedSec
        val strokePx = 1.05.dp.toPx()

        for (i in 0 until visibleCount) {
            val f = flakes[i]
            val sway = sin(time * f.swayFreq + f.phase) * f.swayAmp
            val cx = ((f.xNorm + sway) * w).coerceIn(-16f, w + 16f)
            val cy = f.yNorm * h

            val topFade = if (f.yNorm < 0.05f) (f.yNorm / 0.05f).coerceIn(0f, 1f) else 1f
            val bottomFade = if (f.yNorm > 0.86f) ((1.0f - f.yNorm) / 0.14f).coerceIn(0f, 1f) else 1f
            val alpha = (f.baseAlpha * palette.flakeAlphaScale * chatDim * topFade * bottomFade)
                .coerceIn(0f, 0.78f)
            if (alpha <= 0.01f) continue

            if (f.isCrystal) {
                drawCrystalSnowflake(
                    center = Offset(cx, cy),
                    radius = f.radiusPx,
                    rotationRad = f.rotationRad,
                    color = palette.crystalColor.copy(alpha = alpha),
                    strokeWidth = strokePx * (f.radiusPx / (6.0.dp.toPx())).coerceIn(0.75f, 1.15f)
                )
            } else {
                drawCircle(
                    color = palette.dotColor.copy(alpha = alpha),
                    radius = f.radiusPx,
                    center = Offset(cx, cy)
                )
            }
        }
    }
}

private fun DrawScope.drawCrystalSnowflake(
    center: Offset,
    radius: Float,
    rotationRad: Float,
    color: Color,
    strokeWidth: Float
) {
    val branchOriginFrac = 0.58f
    val branchLen = radius * 0.34f
    val branchAngle = (42.0 * PI / 180.0).toFloat()

    for (arm in 0 until 6) {
        val angle = rotationRad + arm * (PI.toFloat() / 3f)
        val dx = cos(angle)
        val dy = sin(angle)
        val tip = Offset(center.x + dx * radius, center.y + dy * radius)

        drawLine(
            color = color,
            start = center,
            end = tip,
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        val bx = center.x + dx * radius * branchOriginFrac
        val by = center.y + dy * radius * branchOriginFrac
        val bOrigin = Offset(bx, by)

        val leftAngle = angle + branchAngle
        val rightAngle = angle - branchAngle
        drawLine(
            color = color,
            start = bOrigin,
            end = Offset(bx + cos(leftAngle) * branchLen, by + sin(leftAngle) * branchLen),
            strokeWidth = strokeWidth * 0.82f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = bOrigin,
            end = Offset(bx + cos(rightAngle) * branchLen, by + sin(rightAngle) * branchLen),
            strokeWidth = strokeWidth * 0.82f,
            cap = StrokeCap.Round
        )
    }
}

private const val TOTAL_FLAKES = 48
private const val CHAT_FLAKES = 24

private data class AirySnowPuff(
    var active: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var phase: Float = 0f,
    var life: Float = 0f,
    var maxLife: Float = 0.72f,
    var radiusPx: Float = 2f
)

/**
 * Мягкие живые сугробики на верхнем крае поля ввода (`ChatInputBar`) на базе
 * 1D пружинно-массовой волны ([SnowWaveSurface]):
 *
 * - Основание сугробиков **всегда приклеено к рамке** (не прыгает в воздух жёсткой картонкой).
 * - На каждое нажатие клавиши по верхнему гребню пробегает плавная органическая волна
 *   (с естественным перегибом и сжатием), а с точки волны вспархивают лёгкие невесомые
 *   снежные пушинки с сопротивлением воздуха.
 * - В покое (когда волна и пыльца улеглись) цикл кадров останавливается полностью (0% CPU).
 */
@Composable
fun ComposerSnowCapOverlay(
    enabled: Boolean,
    textLengthProvider: () -> Int,
    sendPulse: Int = 0,
    modifier: Modifier = Modifier
) {
    if (!enabled) return

    val density = LocalDensity.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = remember(isDark) { winterPaletteForSurface(isDark) }

    val wave = remember { SnowWaveSurface(nodeCount = 22) }
    val puffs = remember { Array(MAX_PUFF_MOTES) { AirySnowPuff() } }
    var puffCursor by remember { mutableStateOf(0) }
    var simRunning by remember { mutableStateOf(false) }
    var frameTick by remember { mutableLongStateOf(0L) }
    var lastCanvasWidth by remember { mutableFloatStateOf(0f) }
    var lastPuffSpawnMs by remember { mutableLongStateOf(0L) }
    var waveImpactCursor by remember { mutableFloatStateOf(0.22f) }
    val rnd = remember { Random(991) }

    fun spawnAiryPuff(normX: Float, count: Int, strong: Boolean) {
        val w = lastCanvasWidth
        if (w <= 40f) return
        val topBaseY = 7.dp.value * density.density
        repeat(count) {
            val p = puffs[puffCursor % MAX_PUFF_MOTES]
            puffCursor = (puffCursor + 1) % MAX_PUFF_MOTES
            val jitter = (rnd.nextFloat() - 0.5f) * 0.14f
            val px = w * (normX + jitter).coerceIn(0.11f, 0.88f)
            val speedScale = if (strong) 1.35f else 1.0f
            p.active = true
            p.x = px
            p.y = topBaseY - (2.2f + rnd.nextFloat() * 2.5f) * density.density
            p.vx = (rnd.nextFloat() - 0.5f) * 26f * density.density * speedScale
            p.vy = -(16f + rnd.nextFloat() * 22f) * density.density * speedScale
            p.phase = rnd.nextFloat() * 6.28f
            p.life = 0f
            p.maxLife = if (strong) 0.72f + rnd.nextFloat() * 0.30f else 0.52f + rnd.nextFloat() * 0.28f
            p.radiusPx = (0.95f + rnd.nextFloat() * 1.15f) * density.density
        }
    }

    // Изолированно наблюдаем ввод текста — ноль перекомпозиций ChatInputBar!
    LaunchedEffect(enabled) {
        var prevLen = textLengthProvider()
        snapshotFlow { textLengthProvider() }
            .distinctUntilChanged()
            .collect { newLen ->
                val delta = newLen - prevLen
                prevLen = newLen
                if (delta == 0 || !MotionSettings.enabled) return@collect

                val strong = abs(delta) > 4
                // Плавно смещаем точку волны вдоль сугробиков, как ритм пальцев
                waveImpactCursor = when {
                    waveImpactCursor < 0.36f -> waveImpactCursor + 0.14f
                    waveImpactCursor < 0.62f -> 0.70f
                    waveImpactCursor < 0.80f -> waveImpactCursor + 0.09f
                    else -> 0.18f
                }
                val impactX = waveImpactCursor
                val vel = if (delta > 0) {
                    if (strong) 54f else 34f
                } else {
                    -26f // при Backspace гребень мягко «приседает» и отпружинивает
                }
                wave.impulse(normalizedCenter = impactX, velocityDpPerSec = vel, spreadNorm = if (strong) 0.16f else 0.11f)
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastPuffSpawnMs >= 65L) {
                    lastPuffSpawnMs = nowMs
                    spawnAiryPuff(normX = impactX, count = if (strong) 5 else 3, strong = strong)
                }
                simRunning = true
            }
    }

    var lastSendPulse by remember { mutableStateOf(sendPulse) }
    LaunchedEffect(sendPulse) {
        if (sendPulse != lastSendPulse) {
            lastSendPulse = sendPulse
            if (MotionSettings.enabled) {
                wave.impulse(normalizedCenter = 0.26f, velocityDpPerSec = 62f, spreadNorm = 0.18f)
                wave.impulse(normalizedCenter = 0.74f, velocityDpPerSec = 52f, spreadNorm = 0.16f)
                spawnAiryPuff(normX = 0.28f, count = 4, strong = true)
                spawnAiryPuff(normX = 0.74f, count = 4, strong = true)
                simRunning = true
            }
        }
    }

    // Физика волны и пушинок работает только пока есть энергия движения (0% CPU в покое)
    LaunchedEffect(simRunning, MotionSettings.enabled) {
        if (!simRunning || !MotionSettings.enabled) return@LaunchedEffect
        var prevNanos = 0L
        while (true) {
            var keepAlive = false
            withFrameNanos { frameNanos ->
                if (prevNanos == 0L) {
                    prevNanos = frameNanos
                    frameTick = frameNanos
                    keepAlive = true
                    return@withFrameNanos
                }
                val dtSec = ((frameNanos - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.036f)
                prevNanos = frameNanos

                val waveAlive = wave.step(dtSec)
                var puffsAlive = false
                // Мягкое сопротивление воздуха + очень лёгкая гравитация = невесомая снежная пудра
                val airDrag = exp(-dtSec * 3.1f)
                val gentleGravity = 26f * density.density
                for (p in puffs) {
                    if (!p.active) continue
                    p.life += dtSec
                    if (p.life >= p.maxLife) {
                        p.active = false
                        continue
                    }
                    p.vx *= airDrag
                    p.vy = p.vy * airDrag + gentleGravity * dtSec
                    val flutter = sin(p.life * 9.5f + p.phase) * 9f * density.density
                    p.x += (p.vx + flutter) * dtSec
                    p.y += p.vy * dtSec
                    puffsAlive = true
                }
                keepAlive = waveAlive || puffsAlive
                frameTick = frameNanos
            }
            if (!keepAlive) {
                simRunning = false
                break
            }
        }
    }

    val moundPath = remember { Path() }
    val shadowPath = remember { Path() }

    Canvas(modifier = modifier) {
        if (frameTick == Long.MIN_VALUE) return@Canvas
        val w = size.width
        if (w <= 40f) return@Canvas
        lastCanvasWidth = w

        val borderY = 7.dp.toPx()
        val dpPx = 1.dp.toPx()

        // 1. Левый основной пухлый сугробик (x: 9% .. 44%) — основание приклеено к borderY!
        drawWaveSnowMound(
            path = moundPath,
            shadowPath = shadowPath,
            totalWidth = w,
            startNorm = 0.09f,
            endNorm = 0.44f,
            borderY = borderY,
            baseCrestHeightPx = 4.6f * dpPx,
            drapeDepthPx = 4.6f * dpPx,
            wave = wave,
            dpPx = dpPx,
            palette = palette
        )

        // 2. Правый сугробик (x: 60% .. 89%)
        drawWaveSnowMound(
            path = moundPath,
            shadowPath = shadowPath,
            totalWidth = w,
            startNorm = 0.60f,
            endNorm = 0.89f,
            borderY = borderY,
            baseCrestHeightPx = 3.9f * dpPx,
            drapeDepthPx = 4.0f * dpPx,
            wave = wave,
            dpPx = dpPx,
            palette = palette
        )

        // 3. Маленькая живая снежная полоска в просвете (x: 47.5% .. 55.5%)
        drawWaveSnowMound(
            path = moundPath,
            shadowPath = shadowPath,
            totalWidth = w,
            startNorm = 0.475f,
            endNorm = 0.555f,
            borderY = borderY,
            baseCrestHeightPx = 2.2f * dpPx,
            drapeDepthPx = 2.4f * dpPx,
            wave = wave,
            dpPx = dpPx,
            palette = palette
        )

        // 4. Невесомые снежные пушинки в воздухе
        for (p in puffs) {
            if (!p.active) continue
            val t = (p.life / p.maxLife).coerceIn(0f, 1f)
            val fadeIn = (t / 0.14f).coerceIn(0f, 1f)
            val fadeOut = (1f - t) * (1f - t)
            val alpha = (fadeIn * fadeOut * 0.92f).coerceIn(0f, 0.92f)
            if (alpha <= 0.02f) continue
            drawCircle(
                color = palette.moundTop.copy(alpha = alpha),
                radius = p.radiusPx * (1f - t * 0.25f),
                center = Offset(p.x, p.y)
            )
        }
    }
}

/**
 * Строит мягкий сугробик с **неподвижным приклеенным основанием** и плавно
 * колеблющимся верхним гребнем, сэмплируемым из 1D пружинной волны [wave].
 */
private fun DrawScope.drawWaveSnowMound(
    path: Path,
    shadowPath: Path,
    totalWidth: Float,
    startNorm: Float,
    endNorm: Float,
    borderY: Float,
    baseCrestHeightPx: Float,
    drapeDepthPx: Float,
    wave: SnowWaveSurface,
    dpPx: Float,
    palette: WinterPalette
) {
    val startX = totalWidth * startNorm
    val endX = totalWidth * endNorm
    val span = endX - startX
    if (span <= 8f) return

    val segments = 10
    fun crestYAt(stepIdx: Int, baseLineY: Float): Pair<Float, Float> {
        val t = stepIdx.toFloat() / segments.toFloat() // 0..1 внутри сугроба
        val u = startNorm + (endNorm - startNorm) * t  // 0..1 по ширине поля ввода
        val x = startX + span * t
        // Органическая огибающая с двумя мягкими холмиками, плавно сходящая в 0 на краях
        val envelope = sin(t * PI.toFloat())
        val twoLobe = 0.78f + 0.24f * sin(t * PI.toFloat() * 2.15f + 0.35f)
        val staticHeight = baseCrestHeightPx * envelope * twoLobe
        // Пружинная волна сильнее действует на гребень и гасится к закреплённым краям
        val waveDelta = wave.sample(u) * dpPx * envelope
        val crestLift = (staticHeight + waveDelta).coerceAtLeast(0.4f * dpPx * envelope)
        return x to (baseLineY - crestLift)
    }

    fun buildInto(target: Path, yOffset: Float) {
        val base = borderY + yOffset
        target.reset()
        target.moveTo(startX, base + drapeDepthPx * 0.10f)

        // Верхний живой гребень: гладкие квадратичные кривые через середины отрезков
        var prev = crestYAt(0, base)
        for (i in 1..segments) {
            val curr = crestYAt(i, base)
            val midX = (prev.first + curr.first) * 0.5f
            val midY = (prev.second + curr.second) * 0.5f
            @Suppress("DEPRECATION")
            target.quadraticBezierTo(prev.first, prev.second, midX, midY)
            prev = curr
        }
        target.lineTo(endX, base + drapeDepthPx * 0.12f)

        // Нижняя кромка: ВСЕГДА приклеена к borderY (не отрывается при волне!)
        target.cubicTo(
            endX - span * 0.14f, base + drapeDepthPx * 0.85f,
            endX - span * 0.30f, base + drapeDepthPx * 0.34f,
            startX + span * 0.56f, base + drapeDepthPx * 0.90f
        )
        target.cubicTo(
            startX + span * 0.36f, base + drapeDepthPx * 1.08f,
            startX + span * 0.15f, base + drapeDepthPx * 0.30f,
            startX, base + drapeDepthPx * 0.10f
        )
        target.close()
    }

    // Контактная тень под нижней кромкой
    buildInto(shadowPath, yOffset = 1.6f * dpPx)
    drawPath(path = shadowPath, color = palette.moundShadow)

    // Основное тело сугроба
    buildInto(path, yOffset = 0f)
    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            palette.moundTop.copy(alpha = 0.96f),
            palette.moundBottom.copy(alpha = 0.92f)
        ),
        startY = borderY - baseCrestHeightPx * 1.6f,
        endY = borderY + drapeDepthPx
    )
    drawPath(path = path, brush = fillBrush)

    palette.moundOutline?.let { outline ->
        drawPath(
            path = path,
            color = outline.copy(alpha = 0.72f),
            style = Stroke(width = 0.7f * dpPx)
        )
    }
}

/**
 * Компактный статичный пухлый сугробик сверху на кнопке (например, «+ Новый чат» в дравере).
 */
@Composable
fun PillSnowMoundOverlay(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = remember(isDark) { winterPaletteForSurface(isDark) }
    val wave = remember { SnowWaveSurface(nodeCount = 12) }
    val moundPath = remember { Path() }
    val shadowPath = remember { Path() }

    Canvas(modifier = modifier) {
        val w = size.width
        if (w <= 30f) return@Canvas
        val dpPx = 1.dp.toPx()
        val borderY = 5.dp.toPx()
        drawWaveSnowMound(
            path = moundPath,
            shadowPath = shadowPath,
            totalWidth = w,
            startNorm = 0.16f,
            endNorm = 0.62f,
            borderY = borderY,
            baseCrestHeightPx = 3.5f * dpPx,
            drapeDepthPx = 3.4f * dpPx,
            wave = wave,
            dpPx = dpPx,
            palette = palette
        )
    }
}

private const val MAX_PUFF_MOTES = 24

/** Какие уголки карточки украшаются кристаллическим инеем. */
enum class FrostCorners {
    TOP,
    BOTTOM,
    TOP_RIGHT,
    ALL_SUBTLE
}

/**
 * AGSL-шейдер процедурного кристаллического инея для Android 13+ (API 33+):
 * рисует тонкую искристую зернистую текстуру инея строго по уголкам карточки,
 * без мутного серого тумана и без захода на центральный текст.
 */
private const val WINTER_FROST_AGSL = """
    uniform float2 resolution;
    uniform float4 cornerMask; // x=TL, y=TR, z=BL, w=BR (0 or 1)
    uniform float3 frostColor;
    uniform float intensity;

    float hash21(float2 p) {
        p = fract(p * float2(123.34, 456.21));
        p += dot(p, p + 45.32);
        return fract(p.x * p.y);
    }

    float vnoise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float2 u = f * f * (3.0 - 2.0 * f);
        float a = hash21(i);
        float b = hash21(i + float2(1.0, 0.0));
        float c = hash21(i + float2(0.0, 1.0));
        float d = hash21(i + float2(1.0, 1.0));
        return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
    }

    half4 main(float2 fragCoord) {
        float2 p = fragCoord;
        float minDim = max(min(resolution.x, resolution.y), 24.0);
        float reach = min(minDim * 0.72, 110.0);

        float dTL = length(p) / reach;
        float dTR = length(float2(resolution.x - p.x, p.y)) / reach;
        float dBL = length(float2(p.x, resolution.y - p.y)) / reach;
        float dBR = length(float2(resolution.x - p.x, resolution.y - p.y)) / reach;

        float mTL = (1.0 - smoothstep(0.08, 1.0, dTL)) * cornerMask.x;
        float mTR = (1.0 - smoothstep(0.08, 1.0, dTR)) * cornerMask.y;
        float mBL = (1.0 - smoothstep(0.08, 1.0, dBL)) * cornerMask.z;
        float mBR = (1.0 - smoothstep(0.08, 1.0, dBR)) * cornerMask.w;
        float mask = clamp(max(max(mTL, mTR), max(mBL, mBR)), 0.0, 1.0);
        if (mask <= 0.005) return half4(0.0);

        // Двухслойный кристаллический шум: крупные ледяные грани + мелкие искры инея
        float n1 = vnoise(p * 0.11);
        float n2 = vnoise(p * 0.28 + float2(7.3, 13.1));
        float crystal = smoothstep(0.42, 0.88, n1 * 0.65 + n2 * 0.35);
        float alpha = mask * (0.28 + crystal * 0.72) * intensity;

        return half4(half3(frostColor) * half(alpha), half(alpha));
    }
"""

/**
 * Деликатный кристаллический иней по уголкам карточки/пилюли:
 * - На Android 13+ (API 33+) рисует GPU-текстуру инея через AGSL `RuntimeShader`.
 * - На всех версиях Android поверх добавляет тонкие векторные морозные веточки-кристаллы
 *   (0.75–0.95 dp) и еле заметную ледяную грань вдоль угла. Не перекрывает текст.
 */
fun Modifier.winterFrostCorners(
    enabled: Boolean,
    cornerRadius: Dp = 20.dp,
    corners: FrostCorners = FrostCorners.TOP,
    intensity: Float = 1.0f
): Modifier = if (!enabled) {
    this
} else {
    composed {
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val palette = remember(isDark) { winterPaletteForSurface(isDark) }
        val clipRoundPath = remember { Path() }
        val runtimeShader = remember {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                createFrostShaderOrNull()
            } else {
                null
            }
        }

        val (tl, tr, bl, br) = when (corners) {
            FrostCorners.TOP -> listOf(1f, 1f, 0f, 0f)
            FrostCorners.BOTTOM -> listOf(0f, 0f, 1f, 1f)
            FrostCorners.TOP_RIGHT -> listOf(0f, 1f, 0f, 0f)
            FrostCorners.ALL_SUBTLE -> listOf(1f, 1f, 1f, 1f)
        }

        drawWithContent {
            drawContent()

            val w = size.width
            val h = size.height
            if (w <= 12f || h <= 12f) return@drawWithContent

            val rPx = cornerRadius.toPx().coerceAtMost(minOf(w, h) / 2f)
            val scale = intensity.coerceIn(0.25f, 1.35f) *
                if (corners == FrostCorners.ALL_SUBTLE) 0.72f else 1.0f

            clipRoundPath.reset()
            clipRoundPath.addRoundRect(
                RoundRect(
                    rect = Rect(0f, 0f, w, h),
                    cornerRadius = CornerRadius(rPx, rPx)
                )
            )

            clipPath(clipRoundPath) {
                // 1. AGSL GPU кристаллический иней по углам (Android 13+)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runtimeShader != null) {
                    applyFrostShaderUniforms(
                        shader = runtimeShader,
                        width = w,
                        height = h,
                        tl = tl,
                        tr = tr,
                        bl = bl,
                        br = br,
                        color = palette.frostCrystal,
                        intensity = (if (isDark) 0.19f else 0.16f) * scale
                    )
                    drawRect(brush = ShaderBrush(runtimeShader))
                }

                // 2. Тонкие кристаллические веточки инея в выбранных углах (работает на всех Android)
                val branchMax = minOf(minOf(w, h) * 0.42f, 24.dp.toPx())
                val branchAlpha = (if (isDark) 0.38f else 0.34f) * scale
                val crystalColor = palette.frostCrystal.copy(alpha = branchAlpha)
                val strokePx = 0.85.dp.toPx()

                if (tl > 0.5f) {
                    drawCornerFrostFerns(
                        origin = Offset(2.dp.toPx(), 2.dp.toPx()),
                        baseAngleDeg = 42f,
                        length = branchMax,
                        color = crystalColor,
                        strokeWidth = strokePx
                    )
                }
                if (tr > 0.5f) {
                    drawCornerFrostFerns(
                        origin = Offset(w - 2.dp.toPx(), 2.dp.toPx()),
                        baseAngleDeg = 138f,
                        length = branchMax,
                        color = crystalColor,
                        strokeWidth = strokePx
                    )
                }
                if (bl > 0.5f) {
                    drawCornerFrostFerns(
                        origin = Offset(2.dp.toPx(), h - 2.dp.toPx()),
                        baseAngleDeg = -42f,
                        length = branchMax * 0.92f,
                        color = crystalColor,
                        strokeWidth = strokePx
                    )
                }
                if (br > 0.5f) {
                    drawCornerFrostFerns(
                        origin = Offset(w - 2.dp.toPx(), h - 2.dp.toPx()),
                        baseAngleDeg = -138f,
                        length = branchMax * 0.92f,
                        color = crystalColor,
                        strokeWidth = strokePx
                    )
                }

                // 3. Едва заметная морозная окантовка по скруглённой рамке
                drawRoundRect(
                    color = palette.frostRim.copy(alpha = (if (isDark) 0.22f else 0.26f) * scale),
                    cornerRadius = CornerRadius(rPx, rPx),
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createFrostShaderOrNull(): RuntimeShader? =
    runCatching { RuntimeShader(WINTER_FROST_AGSL) }.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun applyFrostShaderUniforms(
    shader: RuntimeShader,
    width: Float,
    height: Float,
    tl: Float,
    tr: Float,
    bl: Float,
    br: Float,
    color: Color,
    intensity: Float
) {
    shader.setFloatUniform("resolution", width, height)
    shader.setFloatUniform("cornerMask", tl, tr, bl, br)
    shader.setFloatUniform("frostColor", color.red, color.green, color.blue)
    shader.setFloatUniform("intensity", intensity)
}

/** Рисует изящный тройной пучок кристаллов инея, растущий из угла рамки внутрь. */
private fun DrawScope.drawCornerFrostFerns(
    origin: Offset,
    baseAngleDeg: Float,
    length: Float,
    color: Color,
    strokeWidth: Float
) {
    val rays = floatArrayOf(-24f, 0f, 24f)
    val lenScales = floatArrayOf(0.68f, 1.0f, 0.64f)
    val subAngleRad = (38.0 * PI / 180.0).toFloat()

    for (idx in rays.indices) {
        val rad = ((baseAngleDeg + rays[idx]) * PI / 180.0).toFloat()
        val l = length * lenScales[idx]
        val dx = cos(rad)
        val dy = sin(rad)
        val end = Offset(origin.x + dx * l, origin.y + dy * l)

        drawLine(
            color = color.copy(alpha = color.alpha * if (idx == 1) 1.0f else 0.72f),
            start = origin,
            end = end,
            strokeWidth = strokeWidth * if (idx == 1) 1.0f else 0.80f,
            cap = StrokeCap.Round
        )

        // Два маленьких боковых ледяных усика на главном и боковых лучах
        val twigCount = if (idx == 1) 2 else 1
        for (t in 1..twigCount) {
            val frac = if (twigCount == 2) 0.42f + t * 0.22f else 0.56f
            val bx = origin.x + dx * l * frac
            val by = origin.y + dy * l * frac
            val bStart = Offset(bx, by)
            val twigLen = l * (0.28f - t * 0.04f)
            val twigColor = color.copy(alpha = color.alpha * 0.68f)

            val a1 = rad + subAngleRad
            val a2 = rad - subAngleRad
            drawLine(
                color = twigColor,
                start = bStart,
                end = Offset(bx + cos(a1) * twigLen, by + sin(a1) * twigLen),
                strokeWidth = strokeWidth * 0.72f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = twigColor,
                start = bStart,
                end = Offset(bx + cos(a2) * twigLen, by + sin(a2) * twigLen),
                strokeWidth = strokeWidth * 0.72f,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Компактная живая превью-карточка для раздела «Зимнее оформление» в Настройках:
 * показывает реальные снежинки, иней и мини-сугробик (по тапу по превью сугробик
 * реагирует мягкой волной).
 */
@Composable
fun WinterThemePreviewCard(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    var tapPulse by remember { mutableStateOf(0) }
    val shape = RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.background)
            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), shape)
            .winterFrostCorners(enabled = active, cornerRadius = 16.dp, corners = FrostCorners.TOP, intensity = 0.9f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active
            ) { tapPulse++ }
    ) {
        if (active) {
            WinterSnowfallBackground(
                enabled = true,
                isEmptyChat = true,
                gustSignal = tapPulse,
                flakeCountOverride = 16,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Мини-имитация поля ввода с живым сугробиком внизу превью
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
                .width(184.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (active) 5.dp else 0.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                    .border(
                        0.6.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        RoundedCornerShape(14.dp)
                    )
                    .winterFrostCorners(
                        enabled = active,
                        cornerRadius = 14.dp,
                        corners = FrostCorners.BOTTOM,
                        intensity = 0.7f
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (active) {
                        tr("Нажми для волны…", "Tap to ripple…")
                    } else {
                        tr("Оформление выключено", "Theme off")
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            if (active) {
                ComposerSnowCapOverlay(
                    enabled = true,
                    textLengthProvider = { tapPulse },
                    sendPulse = 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .align(Alignment.TopCenter)
                )
            }
        }
    }
}
