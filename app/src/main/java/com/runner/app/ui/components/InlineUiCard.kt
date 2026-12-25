package com.runner.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.InlineActionButton
import com.runner.app.data.InlineCardItem
import com.runner.app.data.InlineChartType
import com.runner.app.data.InlineUiBlock
import com.runner.app.data.InlineUiDocument
import com.runner.app.data.InlineUiParser
import com.runner.app.data.InlineUiTone
import com.runner.app.data.SafeMathEvaluator
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.StatusWarning
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.tr
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Контекст интерактивных виджетов и живых мини-приложений в ленте чата.
 * Пробрасывается из `ChatScreen` в `MarkdownView` без раздувания сигнатур промежуточных компонентов.
 */
data class InlineUiHost(
    val enabled: Boolean = false,
    val isRunning: Boolean = false,
    val onSendMessage: (String) -> Unit = {},
    val onOpenPreview: (WebPreviewSource) -> Unit = {},
    /** Ключ единственного активного inline-WebView в ленте (защита от OOM на Android). */
    val activeWebViewKey: String? = null,
    val onActivateWebView: (String?) -> Unit = {}
)

val LocalInlineUiHost = compositionLocalOf { InlineUiHost() }

/**
 * Компактная заглушка, пока блок `runner-ui` ещё достримливается от модели.
 */
@Composable
fun InlineUiStreamingPlaceholder(
    label: String = tr("Собираю виджет…", "Building widget…"),
    modifier: Modifier = Modifier
) {
    DisableSelection {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RunnerShapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                0.7.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label
                )
            }
        }
    }
}

/**
 * Нативный Compose-рендерер документа `runner-ui`: ноль WebView, мгновенный
 * отклик и автоматическая адаптация под тему Runner (включая Dynamic Color и AMOLED).
 */
@Composable
fun InlineUiCard(
    document: InlineUiDocument,
    rawJson: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val host = LocalInlineUiHost.current
    var showSource by remember(rawJson) { mutableStateOf(false) }

    val topTitle = document.title.ifBlank {
        if (document.blocks.size == 1) document.blocks.first().title else ""
    }
    val topSubtitle = document.subtitle.ifBlank {
        if (document.blocks.size == 1) document.blocks.first().subtitle else ""
    }
    val hideSingleBlockHeader = document.blocks.size == 1 && document.title.isBlank()

    DisableSelection {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RunnerShapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                0.8.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = RunnerIcons.Layers,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = topTitle.ifBlank { tr("Интерактивный виджет", "Interactive widget") },
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (topSubtitle.isNotBlank()) {
                            Text(
                                text = topSubtitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = { showSource = !showSource },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Code,
                            contentDescription = if (showSource) {
                                tr("Показать виджет", "Show widget")
                            } else {
                                tr("Показать JSON", "Show JSON")
                            },
                            tint = if (showSource) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (showSource) {
                    Surface(
                        shape = RunnerShapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = rawJson.trim(),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = { copyToClipboard(context, rawJson.trim()) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Text(tr("Копировать JSON", "Copy JSON"), fontSize = TypeScale.micro)
                                }
                            }
                        }
                    }
                } else {
                    document.blocks.forEachIndexed { idx, block ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                thickness = 0.6.dp
                            )
                        }
                        val showBlockHeader = !(idx == 0 && hideSingleBlockHeader)
                        when (block) {
                            is InlineUiBlock.Cards -> CardsBlockView(block, showBlockHeader)
                            is InlineUiBlock.Chart -> ChartBlockView(block, showBlockHeader)
                            is InlineUiBlock.Checklist -> ChecklistBlockView(block, showBlockHeader, host, context)
                            is InlineUiBlock.Calculator -> CalculatorBlockView(block, showBlockHeader)
                            is InlineUiBlock.Actions -> ActionsBlockView(
                                title = if (showBlockHeader) block.title else "",
                                subtitle = if (showBlockHeader) block.subtitle else "",
                                buttons = block.buttons,
                                host = host,
                                context = context
                            )
                        }
                    }

                    if (document.footerActions.isNotEmpty()) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            thickness = 0.6.dp
                        )
                        ActionsBlockView(
                            title = "",
                            subtitle = "",
                            buttons = document.footerActions,
                            host = host,
                            context = context
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockSectionHeader(title: String, subtitle: String) {
    if (title.isBlank() && subtitle.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun CardsBlockView(
    block: InlineUiBlock.Cards,
    showHeader: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeader) BlockSectionHeader(block.title, block.subtitle)
        val rows = block.items.chunked(block.columns.coerceIn(1, 2))
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { item ->
                    MetricCardTile(
                        item = item,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (block.columns == 2 && rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MetricCardTile(
    item: InlineCardItem,
    modifier: Modifier = Modifier
) {
    val accent = toneColor(item.tone)
    val tileBorder = if (item.tone == InlineUiTone.DEFAULT) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    } else {
        accent.copy(alpha = 0.42f)
    }
    Surface(
        modifier = modifier,
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
        border = BorderStroke(0.6.dp, tileBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (item.label.isNotBlank()) {
                    Text(
                        text = item.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (item.badge.isNotBlank()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = item.badge,
                            color = accent,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (item.value.isNotBlank()) {
                Text(
                    text = item.value,
                    color = if (item.tone == InlineUiTone.DEFAULT) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        accent
                    },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 21.sp
                )
            }
            if (item.detail.isNotBlank()) {
                Text(
                    text = item.detail,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun ChartBlockView(
    block: InlineUiBlock.Chart,
    showHeader: Boolean
) {
    var selectedIdx by remember(block) { mutableIntStateOf(block.points.lastIndex.coerceAtLeast(0)) }
    val selected = block.points.getOrNull(selectedIdx) ?: block.points.first()
    val maxVal = remember(block.points) {
        block.points.maxOfOrNull { abs(it.value) }?.coerceAtLeast(1e-6) ?: 1.0
    }
    val minVal = remember(block.points) {
        block.points.minOfOrNull { it.value } ?: 0.0
    }
    val maxRaw = remember(block.points) {
        block.points.maxOfOrNull { it.value } ?: 1.0
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeader) BlockSectionHeader(block.title, block.subtitle)

        when (block.chartType) {
            InlineChartType.PROGRESS -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    block.points.forEachIndexed { idx, pt ->
                        val ratio = (pt.value.coerceAtLeast(0.0) / maxVal).toFloat().coerceIn(0f, 1f)
                        val isSel = idx == selectedIdx
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RunnerShapes.small)
                                .clickable { selectedIdx = idx }
                                .padding(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = pt.label,
                                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.caption,
                                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = formatValueWithUnit(pt.value, block.unit),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.caption,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(ratio)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (isSel) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                        )
                                )
                            }
                        }
                    }
                }
            }

            InlineChartType.BAR -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(136.dp)
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    block.points.forEachIndexed { idx, pt ->
                        val ratio = (pt.value.coerceAtLeast(0.0) / maxVal).toFloat().coerceIn(0.05f, 1f)
                        val isSel = idx == selectedIdx
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RunnerShapes.small)
                                .clickable { selectedIdx = idx },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Text(
                                text = InlineUiParser.formatCompactNumber(pt.value, 1),
                                color = if (isSel) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = 10.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .weight(1f),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(ratio)
                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                        .background(
                                            if (isSel) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                                        )
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = pt.label,
                                color = if (isSel) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = 10.5.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            InlineChartType.LINE -> {
                val primaryColor = MaterialTheme.colorScheme.primary
                val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                val dotHalo = MaterialTheme.colorScheme.surfaceContainerLow

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RunnerShapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val pts = block.points
                        val span = max(maxRaw - minVal, 1e-6)
                        val padY = 8.dp.toPx()
                        val usableH = (size.height - padY * 2).coerceAtLeast(1f)
                        val stepX = if (pts.size <= 1) 0f else size.width / (pts.size - 1)

                        for (g in 0..2) {
                            val y = padY + usableH * (g / 2f)
                            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                        }

                        val coords = pts.mapIndexed { idx, p ->
                            val x = if (pts.size == 1) size.width / 2f else idx * stepX
                            val norm = ((p.value - minVal) / span).toFloat().coerceIn(0f, 1f)
                            val y = padY + usableH * (1f - norm)
                            Offset(x, y)
                        }

                        if (coords.size >= 2) {
                            val fillPath = Path().apply {
                                moveTo(coords.first().x, size.height)
                                coords.forEach { lineTo(it.x, it.y) }
                                lineTo(coords.last().x, size.height)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(primaryColor.copy(alpha = 0.28f), Color.Transparent)
                                )
                            )
                            val strokePath = Path().apply {
                                moveTo(coords.first().x, coords.first().y)
                                coords.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                            drawPath(
                                path = strokePath,
                                color = primaryColor,
                                style = Stroke(
                                    width = 2.4.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        coords.forEachIndexed { idx, offset ->
                            val isSel = idx == selectedIdx
                            if (isSel) {
                                drawCircle(primaryColor.copy(alpha = 0.24f), radius = 8.dp.toPx(), center = offset)
                                drawCircle(dotHalo, radius = 5.dp.toPx(), center = offset)
                                drawCircle(primaryColor, radius = 3.6.dp.toPx(), center = offset)
                            } else {
                                drawCircle(primaryColor, radius = 2.8.dp.toPx(), center = offset)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    block.points.forEachIndexed { idx, pt ->
                        val isSel = idx == selectedIdx
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedIdx = idx }
                        ) {
                            Text(
                                text = pt.label,
                                color = if (isSel) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Интерактивная сводка по выбранной точке
        Surface(
            shape = RunnerShapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selected.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                    if (selected.detail.isNotBlank()) {
                        Text(
                            text = selected.detail,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = 11.sp
                        )
                    }
                }
                Text(
                    text = formatValueWithUnit(selected.value, block.unit),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ChecklistBlockView(
    block: InlineUiBlock.Checklist,
    showHeader: Boolean,
    host: InlineUiHost,
    context: Context
) {
    val checkedState = remember(block) {
        mutableStateMapOf<String, Boolean>().apply {
            block.items.forEach { put(it.id, it.checked) }
        }
    }
    val doneCount = block.items.count { checkedState[it.id] == true }
    val progress = if (block.items.isEmpty()) 0f else doneCount.toFloat() / block.items.size

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showHeader) BlockSectionHeader(block.title, block.subtitle)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Text(
                text = "$doneCount/${block.items.size}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.Medium
            )
        }

        block.items.forEach { item ->
            val checked = checkedState[item.id] == true
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RunnerShapes.small)
                    .clickable { checkedState[item.id] = !checked }
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { checkedState[item.id] = it },
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.label,
                        color = if (checked) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                        fontSize = TypeScale.label,
                        lineHeight = 18.sp
                    )
                    if (item.detail.isNotBlank()) {
                        Text(
                            text = item.detail,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = {
                    val md = block.items.joinToString("\n") { item ->
                        val mark = if (checkedState[item.id] == true) "x" else " "
                        "- [$mark] ${item.label}"
                    }
                    copyToClipboard(context, md)
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text(tr("Скопировать", "Copy"), fontSize = TypeScale.caption)
            }
            if (host.enabled) {
                TextButton(
                    onClick = {
                        if (host.isRunning) {
                            Toast.makeText(
                                context,
                                tr("Дождитесь завершения текущего ответа", "Wait for the current response to finish"),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            val summary = buildString {
                                if (block.title.isNotBlank()) appendLine(block.title)
                                block.items.forEach { item ->
                                    val mark = if (checkedState[item.id] == true) "[x]" else "[ ]"
                                    appendLine("$mark ${item.label}")
                                }
                            }.trim()
                            host.onSendMessage(summary)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(tr("Отправить статус", "Send progress"), fontSize = TypeScale.caption)
                }
            }
        }
    }
}

@Composable
private fun CalculatorBlockView(
    block: InlineUiBlock.Calculator,
    showHeader: Boolean
) {
    val values = remember(block) {
        mutableStateMapOf<String, Double>().apply {
            block.inputs.forEach { put(it.id, it.defaultValue) }
        }
    }
    val hasChanges = block.inputs.any { input ->
        val cur = values[input.id] ?: input.defaultValue
        abs(cur - input.defaultValue) > input.step * 0.25
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeader) BlockSectionHeader(block.title, block.subtitle)

        // Результаты вычисляются локально на 60fps без обращений к LLM
        val outputsRows = block.outputs.chunked(if (block.outputs.size == 1) 1 else 2)
        outputsRows.forEach { rowOutputs ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowOutputs.forEach { out ->
                    val evaluated = SafeMathEvaluator.evaluate(out.formula, values)
                    val formatted = if (evaluated != null) {
                        val num = InlineUiParser.formatCompactNumber(evaluated, out.decimals)
                        if (out.unit.isNotBlank()) "$num ${out.unit}" else num
                    } else {
                        "—"
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RunnerShapes.medium,
                        color = if (out.highlight) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                        },
                        border = BorderStroke(
                            0.6.dp,
                            if (out.highlight) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            }
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = out.label,
                                color = if (out.highlight) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = TypeScale.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatted,
                                color = if (out.highlight) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (rowOutputs.size == 1 && block.outputs.size > 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        // Ползунки параметров
        block.inputs.forEach { input ->
            val current = values[input.id] ?: input.defaultValue
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = input.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatValueWithUnit(current, input.unit),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Slider(
                    value = current.toFloat().coerceIn(input.min.toFloat(), input.max.toFloat()),
                    onValueChange = { raw ->
                        val snapped = if (input.step > 0.0) {
                            val steps = ((raw.toDouble() - input.min) / input.step).roundToInt()
                            (input.min + steps * input.step).coerceIn(input.min, input.max)
                        } else {
                            raw.toDouble().coerceIn(input.min, input.max)
                        }
                        values[input.id] = snapped
                    },
                    valueRange = input.min.toFloat()..input.max.toFloat(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (hasChanges) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        block.inputs.forEach { values[it.id] = it.defaultValue }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Icon(
                        imageVector = RunnerIcons.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("Сбросить", "Reset"), fontSize = TypeScale.caption)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionsBlockView(
    title: String,
    subtitle: String,
    buttons: List<InlineActionButton>,
    host: InlineUiHost,
    context: Context
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BlockSectionHeader(title, subtitle)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            buttons.forEach { btn ->
                val onClick: () -> Unit = {
                    if (btn.action == "copy") {
                        copyToClipboard(context, btn.payload)
                    } else if (!host.enabled) {
                        copyToClipboard(context, btn.payload)
                    } else if (host.isRunning) {
                        Toast.makeText(
                            context,
                            tr("Дождитесь завершения текущего ответа", "Wait for the current response to finish"),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        host.onSendMessage(btn.payload)
                    }
                }
                if (btn.primary) {
                    Button(
                        onClick = onClick,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(btn.label, fontSize = TypeScale.caption)
                    }
                } else if (btn.action == "copy") {
                    OutlinedButton(
                        onClick = onClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(btn.label, fontSize = TypeScale.caption)
                    }
                } else {
                    FilledTonalButton(
                        onClick = onClick,
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(btn.label, fontSize = TypeScale.caption)
                    }
                }
            }
        }
    }
}

@Composable
private fun toneColor(tone: InlineUiTone): Color = when (tone) {
    InlineUiTone.ACCENT -> MaterialTheme.colorScheme.primary
    InlineUiTone.POSITIVE -> StatusSuccess
    InlineUiTone.WARNING -> StatusWarning
    InlineUiTone.NEGATIVE -> MaterialTheme.colorScheme.error
    InlineUiTone.DEFAULT -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun formatValueWithUnit(value: Double, unit: String): String {
    val num = InlineUiParser.formatCompactNumber(value, 2)
    return if (unit.isNotBlank()) "$num $unit" else num
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Runner", text))
    Toast.makeText(context, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show()
}
