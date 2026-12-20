package com.runner.app.ui.components
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.ui.commands.SlashCommand
import com.runner.app.ui.commands.SlashCommandGroup
import com.runner.app.ui.commands.SlashCommands
import com.runner.app.util.AppLocale
import com.runner.app.util.tr

/**
 * Полная справка по командам. Открывается через /help или /?.
 *
 * Список сгруппирован по смыслу, а не по алфавиту: так проще найти нужное
 * действие, когда команда нужна впервые.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlashCommandHelpSheet(
    commands: List<SlashCommand> = SlashCommands.all,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f),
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
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = tr("Команды", "Commands"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.title,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr(
                    "Начни сообщение со слэша. Во время задачи доступны только /stop и /help.",
                    "Start a message with a slash. While a task is running, only /stop and /help are available."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                SlashCommandGroup.values().forEach { group ->
                    val groupCommands = commands.filter { it.group == group }
                    if (groupCommands.isNotEmpty()) {
                        item(key = "group_${group.name}") {
                            Text(
                                text = formatSlashCommandGroupLabel(group).uppercase(AppLocale.activeLocale()),
                                color = MaterialTheme.colorScheme.outline,
                                fontSize = TypeScale.micro,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.9.sp,
                                modifier = Modifier.padding(top = 10.dp, bottom = 3.dp)
                            )
                        }
                        items(groupCommands, key = { it.name }) { command ->
                            CommandHelpRow(command)
                        }
                    }
                }
                item(key = "custom_hint") {
                    Text(
                        text = tr(
                            "Свои команды добавляются в Настройки, раздел «Свои команды».",
                            "Add custom commands in Settings → Custom commands."
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.caption,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(top = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CommandHelpRow(command: SlashCommand) {
    val argsHint = formatSlashCommandArgsHint(command)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row {
                Text(
                    text = command.invocation,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
                if (!argsHint.isNullOrBlank()) {
                    Text(
                        text = " $argsHint",
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.caption,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Text(
                text = formatSlashCommandDescription(command),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
        }
    }
}
