package com.runner.app.ui.components
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.util.tr

/** Тёплый бежевый для главной кнопки: единственное место, где он уместен. */
private val BeigeButton = Color(0xFFD9C7A7)
private val BeigeButtonText = Color(0xFF2A2418)

/**
 * Предупреждение о рисках при первом запуске. Показывается один раз,
 * закрыть можно только кнопкой: это не баннер, а согласие.
 */
@Composable
fun DisclaimerDialog(onAccept: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Dialog(
        onDismissRequest = { },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(
                animationSpec = MotionTokens.fluidTween(MotionTokens.DurationFast)
            ) + scaleIn(
                initialScale = 0.92f,
                animationSpec = MotionTokens.fluidSpring()
            )
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                ),
                shape = RunnerShapes.large,
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .padding(vertical = 24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = tr("Перед началом", "Before you start"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.headline,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    DisclaimerPoint(
                        tr(
                            "Агент работает с файлами на вашем устройстве: читает их, " +
                                    "перемещает, удаляет и выполняет команды в системе.",
                            "The agent works with files on your device: reading, " +
                                    "moving, deleting, and running system commands."
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    DisclaimerPoint(
                        tr(
                            "Решения принимает модель, и она может ошибиться. " +
                                    "Иногда агент делает не то, что вы просили.",
                            "Decisions are made by an AI model and it can make mistakes. " +
                                    "Sometimes the agent may not do what you intended."
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    DisclaimerPoint(
                        tr(
                            "Сохраните копию важных данных. Проверяйте то, что просите " +
                                    "удалить или переместить.",
                            "Back up important data and double-check anything you ask to " +
                                    "move or delete."
                        )
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = onAccept,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RunnerShapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BeigeButton,
                            contentColor = BeigeButtonText
                        )
                    ) {
                        Text(
                            text = tr("Понятно", "Got it"),
                            fontSize = TypeScale.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = tr(
                            "Нажимая кнопку, вы подтверждаете, что понимаете эти риски.",
                            "By continuing, you acknowledge these risks."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun DisclaimerPoint(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        )
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.label,
            lineHeight = 19.sp
        )
    }
}
