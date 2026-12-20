package com.runner.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.accessibleTouchSize
import com.runner.app.ui.theme.bounceClick
import com.runner.app.util.tr

/**
 * Кнопка переключения Live-режима (автопилот по экрану) в верхнем правом углу.
 * В неактивном состоянии — спокойный тональный круг без обводки в тон ModelChip;
 * в активном — деликатный акцент темы.
 */
@Composable
fun LiveModeTopButton(
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        } else {
            Color.Transparent
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "live_border"
    )

    val backgroundColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "live_bg"
    )

    val iconColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "live_icon"
    )

    Box(
        modifier = modifier
            .size(accessibleTouchSize(36.dp))
            .clip(CircleShape)
            .background(backgroundColor)
            .border(if (isActive) 1.dp else 0.dp, borderColor, CircleShape)
            .bounceClick(scaleDown = 0.92f) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = RunnerIcons.TouchApp,
            contentDescription = if (isActive) {
                tr("Live-режим активен (автопилот)", "Live mode active (autopilot)")
            } else {
                tr("Включить Live-режим", "Enable Live mode")
            },
            tint = iconColor,
            modifier = Modifier.size(19.dp)
        )
    }
}
