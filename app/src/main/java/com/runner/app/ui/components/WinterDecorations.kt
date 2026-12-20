package com.runner.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.runner.app.ui.theme.MotionSettings
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Чистая контрастная палитра зимнего оформления под тёмную, AMOLED и светлую темы.
 * Без мутных серых градиентов — только чистый снег и хрустальные снежинки.
 */
internal data class WinterPalette(
    val crystalColor: Color,
    val dotColor: Color,
    val moundTop: Color,
    val moundBottom: Color,
    val moundHighlight: Color,
    val moundShadow: Color,
    val moundOutline: Color?,
    val flakeAlphaScale: Float
)

internal fun winterPaletteForSurface(isDark: Boolean): WinterPalette = if (isDark) {
    WinterPalette(
        crystalColor = Color(0xFFFFFFFF),
        dotColor = Color(0xFFF3F8FF),
        moundTop = Color(0xFFFFFFFF),
        moundBottom = Color(0xFFD6E4F2),
        moundHighlight = Color(0xFFFFFFFF),
        moundShadow = Color(0x55000000),
        moundOutline = null,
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
        flakeAlphaScale = 0.85f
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
    val isCrystal: Boolean,
    var rotationRad: Float,
    val rotationSpeed: Float
)

/**
 * Сквозной снегопад в стиле Telegram (`SnowflakesEffect`):
 * - Идёт от самого верхнего края экрана (включая область шапки) без жёстких границ и серого тумана.
 * - ~28% частиц — аккуратные вращающиеся 6-лучевые кристаллические снежинки,
 *   ~72% — чёткие белые микро-снежинки разного размера без мутных серых ореолов.
 * - При отправке сообщения ([gustSignal]) снег ловит лёгкий порыв ветра.
 * - Полностью замирает в фоне (`ON_PAUSE`) и при выключенных анимациях (`MotionSettings`).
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
        val rnd = Random(2027)
        List(TOTAL_FLAKES) { idx ->
            val crystal = idx < CRYSTAL_COUNT
            val radiusDp = if (crystal) {
                4.2f + rnd.nextFloat() * 3.4f
            } else {
                1.05f + rnd.nextFloat() * 1.55f
            }
            SnowFlake(
                xNorm = rnd.nextFloat(),
                yNorm = rnd.nextFloat(),
                radiusPx = radiusDp * density.density,
                fallSpeed = if (crystal) {
                    0.000030f + rnd.nextFloat() * 0.000022f
                } else {
                    0.000022f + rnd.nextFloat() * 0.000030f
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
        if (animTick == Long.MIN_VALUE) return@Canvas
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // В активной переписке оставляем меньше частиц и приглушаем их, чтобы текст читался идеально.
        val visibleCount = if (isEmptyChat) TOTAL_FLAKES else CHAT_FLAKES
        val chatDim = if (isEmptyChat) 1.0f else 0.42f
        val time = elapsedSec
        val strokePx = 1.05.dp.toPx()

        for (i in 0 until visibleCount) {
            val f = flakes[i]
            val sway = sin(time * f.swayFreq + f.phase) * f.swayAmp
            val cx = ((f.xNorm + sway) * w).coerceIn(-16f, w + 16f)
            val cy = f.yNorm * h

            val topFade = if (f.yNorm < 0.04f) (f.yNorm / 0.04f).coerceIn(0f, 1f) else 1f
            val bottomFade = if (f.yNorm > 0.88f) ((1.0f - f.yNorm) / 0.12f).coerceIn(0f, 1f) else 1f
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

/** Рисует аккуратную 6-лучевую хрустальную снежинку с тонкими боковыми веточками. */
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

private const val CRYSTAL_COUNT = 14
private const val TOTAL_FLAKES = 48
private const val CHAT_FLAKES = 24

private data class SnowDustMote(
    var active: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var life: Float = 0f,
    var maxLife: Float = 0.55f,
    var radiusPx: Float = 2f
)

/**
 * Объёмные органические сугробики, лежащие **снаружи поверх верхней кромки** поля ввода
 * (`ChatInputBar`), с мягкой нижней тенью и живой реакцией на печать:
 *
 * - На каждое нажатие клавиши (наблюдается изолированно через `snapshotFlow`,
 *   не вызывая перекомпозицию поля ввода и чата!) сугробики упруго подпрыгивают
 *   на пружине (`Spring.DampingRatioMediumBouncy`) и с их гребней слетает 2–3 крошечные
 *   искры снежной пыльцы.
 * - При отправке сообщения ([sendPulse]) сугробики мягко встряхиваются сильнее.
 * - При выключенных анимациях ([MotionSettings.enabled]) сугробики лежат спокойно без движения.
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

    // Упругое вертикальное подпрыгивание (0 = покой, 1 = пик подпрыгивания)
    val bounceAnim = remember { Animatable(0f) }
    // Небольшой поперечный сдвиг-покачивание (чередуется влево/вправо на нажатиях)
    val tiltAnim = remember { Animatable(0f) }

    // Пул крошечных пылинок снега, взлетающих с гребня при печати (0 аллокаций в кадре)
    val dustPool = remember { Array(MAX_DUST_MOTES) { SnowDustMote() } }
    var dustCursor by remember { mutableStateOf(0) }
    var dustActive by remember { mutableStateOf(false) }
    var dustTick by remember { mutableLongStateOf(0L) }
    var lastCanvasWidth by remember { mutableFloatStateOf(0f) }
    var lastSpawnMs by remember { mutableLongStateOf(0L) }
    var tiltSign by remember { mutableFloatStateOf(1f) }
    val rnd = remember { Random(991) }

    fun spawnDustBurst(count: Int, strong: Boolean) {
        val w = lastCanvasWidth
        if (w <= 40f) return
        val topBaseY = 6.dp.value * density.density
        repeat(count) {
            val mote = dustPool[dustCursor % MAX_DUST_MOTES]
            dustCursor = (dustCursor + 1) % MAX_DUST_MOTES
            // Спавним пыльцу строго с гребней левого или правого сугробика
            val fromLeftMound = rnd.nextBoolean()
            val normX = if (fromLeftMound) {
                0.14f + rnd.nextFloat() * 0.25f
            } else {
                0.65f + rnd.nextFloat() * 0.21f
            }
            mote.active = true
            mote.x = w * normX
            mote.y = topBaseY - (1.5f + rnd.nextFloat() * 2.5f) * density.density
            val speedScale = if (strong) 1.45f else 1.0f
            mote.vx = (rnd.nextFloat() - 0.5f) * 38f * density.density * speedScale
            mote.vy = -(22f + rnd.nextFloat() * 28f) * density.density * speedScale
            mote.life = 0f
            mote.maxLife = if (strong) 0.52f + rnd.nextFloat() * 0.25f else 0.36f + rnd.nextFloat() * 0.20f
            mote.radiusPx = (0.95f + rnd.nextFloat() * 0.95f) * density.density
        }
        dustActive = true
    }

    // Изолированно слушаем изменения длины текста без рекомпозиции ChatInputBar
    LaunchedEffect(enabled) {
        var prevLen = textLengthProvider()
        snapshotFlow { textLengthProvider() }
            .distinctUntilChanged()
            .collect { newLen ->
                val delta = newLen - prevLen
                prevLen = newLen
                if (delta == 0 || !MotionSettings.enabled) return@collect

                val nowMs = System.currentTimeMillis()
                val strong = kotlin.math.abs(delta) > 4
                val impulse = if (strong) 1.0f else 0.68f
                tiltSign = -tiltSign

                launch {
                    bounceAnim.snapTo(impulse)
                    bounceAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                launch {
                    tiltAnim.snapTo(tiltSign * (if (strong) 1f else 0.55f))
                    tiltAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }
                if (nowMs - lastSpawnMs >= 75L) {
                    lastSpawnMs = nowMs
                    spawnDustBurst(count = if (strong) 4 else 2, strong = strong)
                }
            }
    }

    // Мягкий взмах сугробиков при отправке сообщения
    var lastSendPulse by remember { mutableStateOf(sendPulse) }
    LaunchedEffect(sendPulse) {
        if (sendPulse != lastSendPulse) {
            lastSendPulse = sendPulse
            if (MotionSettings.enabled) {
                launch {
                    bounceAnim.snapTo(1.15f)
                    bounceAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                spawnDustBurst(count = 6, strong = true)
            }
        }
    }

    // Цикл физики снежной пыльцы работает ТОЛЬКО пока в воздухе есть живые пылинки (0% CPU в покое)
    LaunchedEffect(dustActive, MotionSettings.enabled) {
        if (!dustActive || !MotionSettings.enabled) return@LaunchedEffect
        var prevNanos = 0L
        while (true) {
            var anyAlive = false
            withFrameNanos { frameNanos ->
                if (prevNanos == 0L) {
                    prevNanos = frameNanos
                    dustTick = frameNanos
                    anyAlive = true
                    return@withFrameNanos
                }
                val dtSec = ((frameNanos - prevNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                prevNanos = frameNanos
                val gravity = 98f * density.density
                for (m in dustPool) {
                    if (!m.active) continue
                    m.life += dtSec
                    if (m.life >= m.maxLife) {
                        m.active = false
                        continue
                    }
                    m.vy += gravity * dtSec
                    m.x += m.vx * dtSec
                    m.y += m.vy * dtSec
                    anyAlive = true
                }
                dustTick = frameNanos
            }
            if (!anyAlive) {
                dustActive = false
                break
            }
        }
    }

    val leftMoundPath = remember { Path() }
    val rightMoundPath = remember { Path() }
    val miniPatchPath = remember { Path() }
    val shadowPath = remember { Path() }

    Canvas(modifier = modifier) {
        if (dustTick == Long.MIN_VALUE) return@Canvas
        val w = size.width
        if (w <= 40f) return@Canvas
        lastCanvasWidth = w

        // Линия верхней границы рамки поля ввода (над ней оставлен запас 6.dp для подъёма сугроба)
        val borderY = 6.dp.toPx()
        val bounce = bounceAnim.value
        val tilt = tiltAnim.value
        val liftPx = bounce * 3.0.dp.toPx()
        val shiftX = tilt * 1.4.dp.toPx()
        val stretchY = 1f + bounce * 0.16f

        // 1. Левый основной пухлый сугробик (x: 10% .. 43%)
        drawSnowMound(
            path = leftMoundPath,
            shadowPath = shadowPath,
            startX = w * 0.10f + shiftX,
            endX = w * 0.43f + shiftX,
            borderY = borderY - liftPx,
            crestHeight = 4.6.dp.toPx() * stretchY,
            drapeDepth = 4.6.dp.toPx(),
            asymmetry = 0.44f,
            palette = palette
        )

        // 2. Правый аккуратный сугробик (x: 61% .. 88%)
        drawSnowMound(
            path = rightMoundPath,
            shadowPath = shadowPath,
            startX = w * 0.61f + shiftX * 0.85f,
            endX = w * 0.88f + shiftX * 0.85f,
            borderY = borderY - liftPx * 0.82f,
            crestHeight = 3.8.dp.toPx() * stretchY,
            drapeDepth = 4.0.dp.toPx(),
            asymmetry = 0.56f,
            palette = palette
        )

        // 3. Крошечная снежная «заплатка» в просвете для естественности (x: 47% .. 55%)
        drawSnowMound(
            path = miniPatchPath,
            shadowPath = shadowPath,
            startX = w * 0.475f + shiftX * 0.6f,
            endX = w * 0.555f + shiftX * 0.6f,
            borderY = borderY - liftPx * 0.55f,
            crestHeight = 2.1.dp.toPx() * stretchY,
            drapeDepth = 2.4.dp.toPx(),
            asymmetry = 0.50f,
            palette = palette
        )

        // 4. Взлетающая снежная пыльца при наборе текста
        for (m in dustPool) {
            if (!m.active) continue
            val progress = (m.life / m.maxLife).coerceIn(0f, 1f)
            val alpha = ((1f - progress) * (1f - progress) * 0.90f).coerceIn(0f, 0.90f)
            if (alpha <= 0.02f) continue
            drawCircle(
                color = palette.moundTop.copy(alpha = alpha),
                radius = m.radiusPx * (1f - progress * 0.35f),
                center = Offset(m.x, m.y)
            )
        }
    }
}

/**
 * Рисует один объёмный пухлый сугробик с мягкой тенью снизу, плавной двухволновой
 * формой сверху и чистым светлым гребнем.
 */
private fun DrawScope.drawSnowMound(
    path: Path,
    shadowPath: Path,
    startX: Float,
    endX: Float,
    borderY: Float,
    crestHeight: Float,
    drapeDepth: Float,
    asymmetry: Float,
    palette: WinterPalette
) {
    val span = endX - startX
    if (span <= 8f) return

    val peak1X = startX + span * (asymmetry * 0.72f)
    val peak2X = startX + span * (asymmetry + (1f - asymmetry) * 0.52f)
    val dipX = startX + span * (asymmetry + 0.08f)

    fun buildMoundInto(target: Path, yOffset: Float) {
        val base = borderY + yOffset
        target.reset()
        // Левый мягко скруглённый край, сидящий прямо на верхней рамке
        target.moveTo(startX, base + drapeDepth * 0.12f)
        // Верхний пухлый гребень (двойной естественный холмик)
        target.cubicTo(
            startX + span * 0.08f, base - crestHeight * 0.98f,
            peak1X - span * 0.06f, base - crestHeight * 1.10f,
            dipX, base - crestHeight * 0.64f
        )
        target.cubicTo(
            peak2X - span * 0.04f, base - crestHeight * 0.92f,
            endX - span * 0.09f, base - crestHeight * 0.75f,
            endX, base + drapeDepth * 0.14f
        )
        // Мягко «стекающая» нижняя кромка поверх рамки
        target.cubicTo(
            endX - span * 0.12f, base + drapeDepth * 0.88f,
            endX - span * 0.28f, base + drapeDepth * 0.35f,
            startX + span * 0.56f, base + drapeDepth * 0.92f
        )
        target.cubicTo(
            startX + span * 0.36f, base + drapeDepth * 1.12f,
            startX + span * 0.16f, base + drapeDepth * 0.32f,
            startX, base + drapeDepth * 0.12f
        )
        target.close()
    }

    // 1. Тонкая контактная тень под сугробом — даёт ощущение реального объёма на рамке
    buildMoundInto(shadowPath, yOffset = 1.6.dp.toPx())
    drawPath(path = shadowPath, color = palette.moundShadow)

    // 2. Тело сугроба с чистым снежным градиентом (яркий белый гребень -> прохладный низ)
    buildMoundInto(path, yOffset = 0f)
    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            palette.moundTop.copy(alpha = 0.96f),
            palette.moundBottom.copy(alpha = 0.92f)
        ),
        startY = borderY - crestHeight,
        endY = borderY + drapeDepth
    )
    drawPath(path = path, brush = fillBrush)

    // 3. Деликатный контур на светлой теме, чтобы белый снег не сливался с белым фоном
    palette.moundOutline?.let { outlineColor ->
        drawPath(
            path = path,
            color = outlineColor.copy(alpha = 0.72f),
            style = Stroke(width = 0.7.dp.toPx())
        )
    }
}

private const val MAX_DUST_MOTES = 18
