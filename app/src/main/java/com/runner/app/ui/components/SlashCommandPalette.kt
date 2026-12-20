package com.runner.app.ui.components
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.ui.commands.SlashCommand
import com.runner.app.ui.commands.SlashCommandGroup
import com.runner.app.util.AppLocale
import com.runner.app.util.tr

/**
 * Палитра команд над полем ввода.
 *
 * Показывается, пока пользователь набирает первое слово после слэша.
 * Во время работы агента недоступные команды остаются в списке, но гаснут:
 * так видно, что команда есть, и понятно, почему она не сработает.
 */
@Composable
fun SlashCommandPalette(
    commands: List<SlashCommand>,
    isRunning: Boolean,
    onPick: (SlashCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            0.7.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("КОМАНДЫ", "COMMANDS"),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.micro,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.9.sp,
                    modifier = Modifier.weight(1f)
                )
                if (isRunning) {
                    Text(
                        text = tr("сейчас только /stop и /help", "only /stop and /help while running"),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                contentPadding = PaddingValues(bottom = 6.dp)
            ) {
                items(commands, key = { it.name }) { command ->
                    val enabled = !isRunning || command.availableWhileRunning
                    CommandPaletteRow(
                        command = command,
                        enabled = enabled,
                        onClick = { onPick(command) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CommandPaletteRow(
    command: SlashCommand,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RunnerShapes.small)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "/",
                color = MaterialTheme.colorScheme.primary,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        val argsHint = formatSlashCommandArgsHint(command)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = command.invocation,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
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
                fontSize = TypeScale.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun formatSlashCommandGroupLabel(group: SlashCommandGroup): String = when (group) {
    SlashCommandGroup.TASK -> tr(group.label, "Task")
    SlashCommandGroup.CHAT -> tr(group.label, "Chat")
    SlashCommandGroup.MODES -> tr(group.label, "Modes")
    SlashCommandGroup.CUSTOM -> tr(group.label, "Custom")
    SlashCommandGroup.HELP -> tr(group.label, "Help")
}

internal fun formatSlashCommandDescription(command: SlashCommand): String {
    if (!AppLocale.isEnglish || command.isCustom) return command.description
    return when (command.name) {
        "help" -> "Show all commands"
        "new" -> "Start a fresh chat"
        "plan" -> "Create a plan before executing"
        "search" -> "Search the web and answer directly"
        "model" -> "Switch provider or model"
        "live" -> "Toggle Live Mode"
        "stop" -> "Stop the current task"
        "status" -> "Provider, model, context, and active modes"
        "tools" -> "Show tools currently available to the agent"
        "undo" -> "Undo the last reversible action"
        "rename" -> "Rename the current chat"
        "sessions" -> "Open saved chat history"
        "compact" -> "Replace history with a concise summary"
        "export" -> "Export chat as Markdown"
        "diff" -> "Show file changes from this session"
        "fork" -> "Duplicate chat and continue in a branch"
        "init" -> "Create RUNNER.md in the working folder"
        "readonly" -> "Disable file changes and shell commands"
        "dryrun" -> "Plan first without making changes"
        "think" -> "Enable model reasoning"
        else -> command.description
    }
}

internal fun formatSlashCommandArgsHint(command: SlashCommand): String? {
    val raw = command.argsHint ?: return null
    if (!AppLocale.isEnglish || command.isCustom) return raw
    return when (command.name) {
        "plan" -> "task"
        "search" -> "query"
        "rename" -> "new name"
        "compact" -> "what to keep"
        else -> raw
    }
}
