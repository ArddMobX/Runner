package com.runner.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.ui.theme.GoogleSansDisplay
import com.runner.app.ui.theme.MotionSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val EXPRESSIVE_BLOB_SEGMENTS = 72

/**
 * Вычисляет нормализованный радиус [0.75f..1.15f] M3 Expressive-подложки под углом [angleRad]:
 * - [morphProgress] = 0f — мягкий скруглённый квадрат (сквиркл);
 * - [morphProgress] = 1f — мягкий 8-лепестковый фестон в стиле Material 3 Expressive.
 */
internal fun computeExpressiveBlobRadius(angleRad: Float, morphProgress: Float): Float {
    val t = morphProgress.coerceIn(0f, 1f)
    val squircle = 1f + 0.068f * cos(4.0 * angleRad).toFloat()
    val scallop = 1f + 0.095f * cos(8.0 * angleRad).toFloat()
    return (squircle * (1f - t) + scallop * t).coerceIn(0.75f, 1.15f)
}

/**
 * Фирменная живая монограмма Runner во время генерации ответа:
 * статичная чёткая буква «R» внутри плавно вращающейся и морфящейся
 * Material 3 Expressive-подложки (сквиркл ↔ 8-лепестковый контур).
 *
 * Анимация читает [State] в фазе отрисовки (Canvas / graphicsLayer) без
 * лишних рекомпозиций и уважает [MotionSettings.enabled].
 */
@Composable
fun RunnerGeneratingMark(
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val rotationState: State<Float>?
    val morphState: State<Float>?
    val breathScaleState: State<Float>?
    val letterAlphaState: State<Float>?

    if (MotionSettings.enabled) {
        val transition = rememberInfiniteTransition(label = "runner_generating_mark")
        rotationState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "runner_blob_rotation"
        )
        morphState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "runner_blob_morph"
        )
        breathScaleState = transition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "runner_blob_breath"
        )
        letterAlphaState = transition.animateFloat(
            initialValue = 0.84f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "runner_letter_alpha"
        )
    } else {
        rotationState = null
        morphState = null
        breathScaleState = null
        letterAlphaState = null
    }

    val blobPath = remember { Path() }
    val fillTint = color.copy(alpha = 0.20f)
    val strokeTint = color.copy(alpha = 0.36f)
    val letterSp = (size.value * 0.50f).coerceAtLeast(11f).sp

    Box(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = rotationState?.value ?: 0f
                    val s = breathScaleState?.value ?: 1f
                    scaleX = s
                    scaleY = s
                }
        ) {
            val morph = morphState?.value ?: 0.7f
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val baseRadius = (minOf(this.size.width, this.size.height) / 2f) * 0.86f

            blobPath.reset()
            for (step in 0 until EXPRESSIVE_BLOB_SEGMENTS) {
                val angle = (2.0 * PI * step / EXPRESSIVE_BLOB_SEGMENTS).toFloat()
                val r = baseRadius * computeExpressiveBlobRadius(angle, morph)
                val x = cx + r * cos(angle.toDouble()).toFloat()
                val y = cy + r * sin(angle.toDouble()).toFloat()
                if (step == 0) {
                    blobPath.moveTo(x, y)
                } else {
                    blobPath.lineTo(x, y)
                }
            }
            blobPath.close()

            drawPath(path = blobPath, color = fillTint)
            drawPath(
                path = blobPath,
                color = strokeTint,
                style = Stroke(width = 0.9.dp.toPx())
            )
        }

        Text(
            text = "R",
            fontFamily = GoogleSansDisplay,
            fontWeight = FontWeight.Bold,
            fontSize = letterSp,
            color = color,
            modifier = Modifier.graphicsLayer {
                alpha = letterAlphaState?.value ?: 1f
            }
        )
    }
}
