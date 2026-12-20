package com.runner.app.ui.components
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.tools.ToolDispatcher.ToolSummary
import com.runner.app.ui.commands.CommandToolsInfo
import com.runner.app.util.tr

/**
 * Список /tools: только то, что реально доступно агенту в текущем режиме.
 * Описания берутся из схем инструментов, поэтому список не расходится с API.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandToolsSheet(
    info: CommandToolsInfo,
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
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tr("Инструменты", "Tools"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.title,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = tr("${info.tools.size} из ${info.total}", "${info.tools.size} of ${info.total}"),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (info.hiddenCount > 0) {
                    tr(
                        "Активны сейчас. Остальные агент подключит сам, если понадобятся.",
                        "Active now. The agent will enable others on demand."
                    )
                } else {
                    tr(
                        "Активны сейчас. Это весь набор для текущего режима.",
                        "Active now. Full toolset for the current mode."
                    )
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(info.tools, key = { it.name }) { tool ->
                    ToolSummaryRow(tool)
                }
                if (info.hiddenCount > 0) {
                    item(key = "hidden_tools_note") {
                        Text(
                            text = tr(
                                "Ещё ${info.hiddenCount} доступны агенту по запросу.",
                                "${info.hiddenCount} more available on demand."
                            ),
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolSummaryRow(tool: ToolSummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tool.name,
                color = MaterialTheme.colorScheme.primary,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            if (tool.liveOnly) {
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = "LIVE",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier
                        .clip(RunnerShapes.tiny)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Text(
            text = tool.description,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.caption,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
