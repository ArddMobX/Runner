package com.runner.app.ui.components
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.ui.theme.RobotoMono
import com.runner.app.ui.theme.SecondaryMint
import com.runner.app.util.CrashReportManager
import com.runner.app.util.tr
import com.runner.app.ui.components.RunnerIcons

const val DONATE_TON_ADDRESS = "UQBEzktkHEnVK8XTGztXfNcOWtdONyskFeb3u48lWfzZ-t6V"
const val DONATE_TG_CHANNEL = "https://t.me/runner_agent"
const val DONATE_TIKTOK = "https://www.tiktok.com/@runner_agent"
const val DONATE_GITHUB_REPO = "https://github.com/ArddMobX/Runner"

/**
 * Шторка поддержки проекта: Telegram-канал и звёзды, криптокошелёк TON и репозиторий GitHub.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportSheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RunnerShapes.sheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(32.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            // Заголовок
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RunnerShapes.small)
                        .background(SecondaryMint.copy(alpha = 0.12f))
                        .border(BorderStroke(1.dp, SecondaryMint.copy(alpha = 0.3f)), RunnerShapes.small),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = RunnerIcons.Favorite,
                        contentDescription = null,
                        tint = SecondaryMint,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Поддержать Runner", "Support Runner"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.title,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = tr("Развитие и поддержка проекта", "Project development & support"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = tr(
                    "Runner полностью открыт и бесплатен. Поддержка помогает развивать проект и выпускать новые версии.",
                    "Runner is completely open-source and free. Your support helps maintain the project and ship new releases."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.label,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Карточка 1: Telegram & Звёзды
            SupportItemCard(
                title = tr("Telegram-канал и Звёзды", "Telegram Channel & Stars"),
                subtitle = "@runner_agent",
                description = tr(
                    "Новости проекта, релизы и возможность отправить звёзды к постам",
                    "Release notes, updates, and Telegram Stars on posts"
                ),
                icon = RunnerIcons.Telegram,
                iconTint = Color(0xFF29B6F6),
                actionIcon = RunnerIcons.OpenInNew,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    openExternalUrl(context, DONATE_TG_CHANNEL)
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Карточка 2: TON (The Open Network)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RunnerShapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        RunnerShapes.medium
                    )
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RunnerShapes.small)
                            .background(Color(0xFF0098EA).copy(alpha = 0.15f))
                            .border(BorderStroke(1.dp, Color(0xFF0098EA).copy(alpha = 0.3f)), RunnerShapes.small),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Ton,
                            contentDescription = null,
                            tint = Color(0xFF0098EA),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TON (The Open Network)",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Tonkeeper · Telegram Wallet · USDT (TON)",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RunnerShapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                            RunnerShapes.small
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            copyToClipboard(context, DONATE_TON_ADDRESS, tr("Адрес TON скопирован в буфер", "TON address copied"))
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = DONATE_TON_ADDRESS,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.caption,
                        fontFamily = RobotoMono,
                        lineHeight = 16.sp
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        copyToClipboard(context, DONATE_TON_ADDRESS, tr("Адрес TON скопирован в буфер", "TON address copied"))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                    shape = RunnerShapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = RunnerIcons.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Скопировать адрес TON", "Copy TON address"),
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Карточка 3: GitHub проект
            SupportItemCard(
                title = tr("GitHub проект", "GitHub Repository"),
                subtitle = "ArddMobX/Runner",
                description = tr(
                    "Поставить звёздочку ★ репозиторию или посмотреть исходный код",
                    "Star ★ the repository or browse the source code"
                ),
                icon = RunnerIcons.Code,
                iconTint = MaterialTheme.colorScheme.onSurface,
                actionIcon = RunnerIcons.OpenInNew,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    openExternalUrl(context, DONATE_GITHUB_REPO)
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Карточка 4: Отчёт о сбоях и диагностика
            SupportItemCard(
                title = tr("Отчёт о сбоях и диагностика", "Crash Report & Diagnostics"),
                subtitle = tr("Сводка для разработчика", "Developer summary"),
                description = tr(
                    "Скопировать в буфер информацию об устройстве, ошибках и последних системных событиях",
                    "Copy device info, errors, and recent system events to clipboard"
                ),
                icon = RunnerIcons.BugReport,
                iconTint = Color(0xFFFFB74D),
                actionIcon = RunnerIcons.ContentCopy,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    CrashReportManager.copyReport(
                        context,
                        tr("Диагностический отчёт из меню поддержки", "Diagnostic report from support menu")
                    )
                }
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SupportItemCard(
    title: String,
    subtitle: String,
    description: String,
    icon: ImageVector,
    iconTint: Color,
    actionIcon: ImageVector,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunnerShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                RunnerShapes.medium
            )
            .clickable { onClick() }
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RunnerShapes.small)
                    .background(iconTint.copy(alpha = 0.12f))
                    .border(BorderStroke(1.dp, iconTint.copy(alpha = 0.25f)), RunnerShapes.small),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = TypeScale.caption
                )
            }
            Icon(
                imageVector = actionIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = description,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.caption,
            lineHeight = 17.sp
        )
    }
}

fun openExternalUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, tr("Не удалось открыть ссылку", "Couldn't open link"), Toast.LENGTH_SHORT).show()
    }
}

private fun copyToClipboard(context: Context, text: String, message: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("Runner", text))
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}
