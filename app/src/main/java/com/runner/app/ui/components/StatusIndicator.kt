package com.runner.app.ui.components
import com.runner.app.ui.theme.TypeScale

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.ui.theme.MotionSettings
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RobotoMono
import com.runner.app.ui.theme.SecondaryMint
import com.runner.app.util.tr
import kotlinx.coroutines.delay

/**
 * Деликатная пульсирующая точка статуса (status pulsing dot) с фирменным акцентом Runner (Mint / Ice Blue).
 * Выполняется аппаратно через graphicsLayer (нулевой оверхед на рекомпозицию).
 */
@Composable
fun StatusPulsingDot(
    modifier: Modifier = Modifier,
    color: Color = SecondaryMint,
    dotSize: Dp = 6.dp
) {
    val pulseScaleState: State<Float>?
    val pulseAlphaState: State<Float>?
    if (MotionSettings.enabled) {
        val infiniteTransition = rememberInfiniteTransition(label = "status_dot_pulse")
        pulseScaleState = infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 2.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 1200,
                    easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse_scale"
        )
        pulseAlphaState = infiniteTransition.animateFloat(
            initialValue = 0.5f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 1200,
                    easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse_alpha"
        )
    } else {
        pulseScaleState = null
        pulseAlphaState = null
    }

    Box(
        modifier = modifier.size(16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (pulseScaleState != null && pulseAlphaState != null) {
            // Внешняя расходящаяся волна: читаем State в фазе отрисовки (graphicsLayer),
            // не вызывая рекомпозицию на каждый кадр.
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        val scale = pulseScaleState.value
                        scaleX = scale
                        scaleY = scale
                        alpha = pulseAlphaState.value
                    }
                    .background(color, CircleShape)
            )
        }
        // Центральное ядро индикатора
        Box(
            modifier = Modifier
                .size(dotSize)
                .background(color, CircleShape)
        )
    }
}

/**
 * Живая плашка статуса агента с фирменной монограммой «R» и плавным crossfade текста.
 */
@Composable
fun AgentStatusIndicator(
    status: String?,
    modifier: Modifier = Modifier,
    dotColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") dotSize: Dp = 6.dp,
    markSize: Dp = 26.dp,
    height: Dp = 36.dp,
    horizontalPadding: Dp = 18.dp,
    /** Начало хода: если задано, справа тикает прошедшее время. */
    startedAt: Long? = null
) {
    val elapsedSeconds = rememberElapsedSeconds(startedAt)
    val accent = if (dotColor == Color.Unspecified) MaterialTheme.colorScheme.primary else dotColor
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RunnerGeneratingMark(size = markSize, color = accent)
        Spacer(modifier = Modifier.width(10.dp))
        Crossfade(
            targetState = if (status.isNullOrBlank()) tr("Думает…", "Thinking…") else status,
            animationSpec = MotionTokens.fluidTween(MotionTokens.DurationFast),
            label = "status_text_crossfade",
            modifier = Modifier.weight(1f)
        ) { text ->
            Text(
                text = text,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                }
            )
        }
        if (elapsedSeconds != null) {
            val formattedElapsed = formatElapsed(elapsedSeconds)
            val elapsedDescription = tr("Прошло $formattedElapsed", "Elapsed $formattedElapsed")
            Text(
                text = formattedElapsed,
                color = MaterialTheme.colorScheme.outline,
                fontSize = TypeScale.caption,
                fontFamily = RobotoMono,
                maxLines = 1,
                modifier = Modifier.semantics {
                    contentDescription = elapsedDescription
                }
            )
        }
    }
}

/**
 * Тикающий счётчик с начала хода. Отдельный composable, чтобы обновлялась
 * только эта строка, а не весь экран чата.
 */
@Composable
private fun rememberElapsedSeconds(startedAt: Long?): Int? {
    if (startedAt == null) return null
    var seconds by remember(startedAt) {
        mutableIntStateOf(((System.currentTimeMillis() - startedAt) / 1000).toInt().coerceAtLeast(0))
    }
    LaunchedEffect(startedAt) {
        while (true) {
            seconds = ((System.currentTimeMillis() - startedAt) / 1000).toInt().coerceAtLeast(0)
            delay(1000)
        }
    }
    return seconds
}

private fun formatElapsed(totalSeconds: Int): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
