package com.runner.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.runner.app.sandbox.PythonSandboxClient
import com.runner.app.sandbox.SandboxArtifactActions
import com.runner.app.sandbox.SandboxArtifactCodec
import com.runner.app.sandbox.SandboxArtifactKind
import com.runner.app.sandbox.SandboxTools
import com.runner.app.sandbox.SandboxWorkspaceManager
import com.runner.app.sandbox.SaveArtifactOutcome
import com.runner.app.ui.theme.RobotoMono
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.Spacing
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.TypeScale
import com.runner.app.ui.theme.bounceClick
import com.runner.app.util.AppLocale
import com.runner.app.util.PluralUtils
import com.runner.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class WorkspaceFilterTab {
    ALL,
    OUTPUT,
    INPUT,
    WORK
}

private data class WorkspaceTextPreviewState(
    val entry: SandboxWorkspaceManager.WorkspaceFileEntry,
    val content: String,
    val truncated: Boolean,
    val totalChars: Int
)

/**
 * Мини-проводник `/workspace` текущего чата (input/, work/, output/).
 * Позволяет просматривать, сохранять, делиться, загружать файлы в input/
 * и очищать рабочую папку или перезапускать процесс `:sandbox`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SandboxWorkspaceSheet(
    sessionId: String,
    onOpenImagePreview: (List<String>, Int) -> Unit,
    onOpenWebPreview: (WebPreviewSource) -> Unit,
    onWorkspaceChanged: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val workspaceManager = remember(context) { SandboxWorkspaceManager(context.applicationContext) }

    var snapshot by remember(sessionId) {
        mutableStateOf(SandboxWorkspaceManager.WorkspaceSessionSnapshot(sessionId = sessionId))
    }
    var loading by remember(sessionId) { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var activeTab by remember { mutableStateOf(WorkspaceFilterTab.ALL) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var textPreview by remember { mutableStateOf<WorkspaceTextPreviewState?>(null) }
    var restartingWorker by remember { mutableStateOf(false) }

    LaunchedEffect(sessionId, reloadNonce) {
        loading = true
        snapshot = withContext(Dispatchers.IO) {
            workspaceManager.inspectSessionWorkspace(sessionId)
        }
        loading = false
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val staged = withContext(Dispatchers.IO) {
                runCatching {
                    val displayName = queryUriDisplayName(context, uri) ?: "upload.bin"
                    val layout = workspaceManager.workspaceForSession(sessionId)
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        workspaceManager.stageStream(layout, stream, displayName)
                    }
                }.getOrNull()
            }
            if (staged != null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                Toast.makeText(
                    context,
                    tr("Добавлено в ${staged.relativePath}", "Added to ${staged.relativePath}"),
                    Toast.LENGTH_SHORT
                ).show()
                reloadNonce++
                onWorkspaceChanged()
            } else {
                Toast.makeText(
                    context,
                    tr(
                        "Не удалось добавить файл (возможно, пустой или больше 25 МБ)",
                        "Failed to add file (empty or larger than 25 MB)"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val visibleEntries = remember(snapshot, activeTab) {
        when (activeTab) {
            WorkspaceFilterTab.ALL -> snapshot.allFiles
            WorkspaceFilterTab.OUTPUT -> snapshot.outputFiles
            WorkspaceFilterTab.INPUT -> snapshot.inputFiles
            WorkspaceFilterTab.WORK -> snapshot.workFiles
        }
    }
    val visibleImagePaths = remember(visibleEntries) {
        visibleEntries
            .filter { SandboxArtifactCodec.classify(it.toSandboxArtifact()) == SandboxArtifactKind.IMAGE }
            .map { it.absolutePath }
            .filter { it.isNotBlank() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
        shape = RunnerShapes.sheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.lg)
        ) {
            // Заголовок и быстрые действия
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RunnerShapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = RunnerIcons.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Файлы песочницы", "Sandbox workspace"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.title,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = if (snapshot.totalFiles == 0) {
                        tr("Папка /workspace текущего чата", "Current chat /workspace folder")
                    } else {
                        val filesText = if (AppLocale.isEnglish) {
                            if (snapshot.totalFiles == 1) "1 file" else "${snapshot.totalFiles} files"
                        } else {
                            PluralUtils.files(snapshot.totalFiles)
                        }
                        "$filesText · ${SandboxTools.formatSize(snapshot.totalBytes)}"
                    }
                    Text(
                        text = subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        reloadNonce++
                        onWorkspaceChanged()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = RunnerIcons.Refresh,
                        contentDescription = tr("Обновить", "Refresh"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (snapshot.totalFiles > 0) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showClearConfirm = true
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Delete,
                            contentDescription = tr("Очистить /workspace", "Clear /workspace"),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing.md))

            // Вкладки-фильтры секций
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                WorkspaceFilterChip(
                    label = tr("Все (${snapshot.totalFiles})", "All (${snapshot.totalFiles})"),
                    selected = activeTab == WorkspaceFilterTab.ALL,
                    onClick = { activeTab = WorkspaceFilterTab.ALL }
                )
                WorkspaceFilterChip(
                    label = tr("Вывод (${snapshot.outputFiles.size})", "output (${snapshot.outputFiles.size})"),
                    selected = activeTab == WorkspaceFilterTab.OUTPUT,
                    onClick = { activeTab = WorkspaceFilterTab.OUTPUT }
                )
                WorkspaceFilterChip(
                    label = tr("Вход (${snapshot.inputFiles.size})", "input (${snapshot.inputFiles.size})"),
                    selected = activeTab == WorkspaceFilterTab.INPUT,
                    onClick = { activeTab = WorkspaceFilterTab.INPUT }
                )
                WorkspaceFilterChip(
                    label = tr("Работа (${snapshot.workFiles.size})", "work (${snapshot.workFiles.size})"),
                    selected = activeTab == WorkspaceFilterTab.WORK,
                    onClick = { activeTab = WorkspaceFilterTab.WORK }
                )
            }

            Spacer(modifier = Modifier.height(Spacing.md))

            // Содержимое списка или пустое состояние
            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            } else if (visibleEntries.isEmpty()) {
                WorkspaceEmptyCard(
                    activeTab = activeTab,
                    hasAnyFiles = snapshot.totalFiles > 0
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    contentPadding = PaddingValues(bottom = Spacing.sm)
                ) {
                    items(visibleEntries, key = { "${it.relativePath}_${it.lastModifiedMs}" }) { entry ->
                        WorkspaceFileRowCard(
                            entry = entry,
                            showSectionTag = activeTab == WorkspaceFilterTab.ALL,
                            onOpen = {
                                val artifact = entry.toSandboxArtifact()
                                val kind = SandboxArtifactCodec.classify(artifact)
                                when (kind) {
                                    SandboxArtifactKind.IMAGE -> {
                                        val idx = visibleImagePaths.indexOf(artifact.absolutePath).coerceAtLeast(0)
                                        if (visibleImagePaths.isNotEmpty()) {
                                            onOpenImagePreview(visibleImagePaths, idx)
                                        }
                                    }
                                    SandboxArtifactKind.WEB_PREVIEW -> {
                                        val preview = SandboxArtifactActions.buildWebPreviewSource(artifact)
                                        if (preview != null) {
                                            onOpenWebPreview(preview)
                                        } else {
                                            SandboxArtifactActions.openArtifact(context, artifact)
                                        }
                                    }
                                    else -> {
                                        scope.launch {
                                            val outcome = withContext(Dispatchers.IO) {
                                                val layout = workspaceManager.workspaceForSession(sessionId)
                                                workspaceManager.readTextFile(layout, entry.relativePath, maxChars = 48_000)
                                            }
                                            when (outcome) {
                                                is SandboxWorkspaceManager.ReadFileOutcome.Text -> {
                                                    textPreview = WorkspaceTextPreviewState(
                                                        entry = entry,
                                                        content = outcome.content,
                                                        truncated = outcome.truncated,
                                                        totalChars = outcome.totalChars
                                                    )
                                                }
                                                else -> SandboxArtifactActions.openArtifact(context, artifact)
                                            }
                                        }
                                    }
                                }
                            },
                            onDelete = {
                                scope.launch {
                                    val deleted = withContext(Dispatchers.IO) {
                                        val layout = workspaceManager.workspaceForSession(sessionId)
                                        workspaceManager.deleteWorkspaceFile(layout, entry.relativePath)
                                    }
                                    if (deleted) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        reloadNonce++
                                        onWorkspaceChanged()
                                    } else {
                                        Toast.makeText(
                                            context,
                                            tr("Не удалось удалить файл", "Failed to delete file"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing.md))
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                thickness = 0.5.dp
            )
            Spacer(modifier = Modifier.height(Spacing.md))

            // Нижняя панель быстрых действий
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WorkspaceActionPill(
                    icon = RunnerIcons.Add,
                    label = tr("Загрузить в input/", "Upload to input/"),
                    primary = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        uploadLauncher.launch(arrayOf("*/*"))
                    }
                )
                WorkspaceActionPill(
                    icon = RunnerIcons.RestartAlt,
                    label = if (restartingWorker) {
                        tr("Сброс...", "Restarting...")
                    } else {
                        tr("Сброс Python", "Restart Python")
                    },
                    enabled = !restartingWorker,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        restartingWorker = true
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    PythonSandboxClient.getInstance(context.applicationContext).forceRestartWorker()
                                }
                            }
                            restartingWorker = false
                            Toast.makeText(
                                context,
                                tr("Процесс :sandbox перезапущен", ":sandbox worker restarted"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RunnerShapes.extraLarge,
            title = {
                Text(
                    text = tr("Очистить /workspace?", "Clear /workspace?"),
                    fontSize = TypeScale.title,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = tr(
                        "Все файлы в input/, work/ и output/ этого чата будут удалены. Сохраненные в Загрузки копии останутся.",
                        "All files in input/, work/, and output/ for this chat will be deleted. Copies saved to Downloads will remain."
                    ),
                    fontSize = TypeScale.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                workspaceManager.clearSession(sessionId)
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            reloadNonce++
                            onWorkspaceChanged()
                            Toast.makeText(
                                context,
                                tr("Рабочая папка чата очищена", "Chat workspace cleared"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text(
                        text = tr("Очистить", "Clear"),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }

    textPreview?.let { preview ->
        SandboxFileTextPreviewDialog(
            state = preview,
            onOpenExternal = {
                SandboxArtifactActions.openArtifact(context, preview.entry.toSandboxArtifact())
            },
            onDismiss = { textPreview = null }
        )
    }
}

@Composable
private fun WorkspaceFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RunnerShapes.pill,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (selected) {
            null
        } else {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        },
        modifier = Modifier
            .clip(RunnerShapes.pill)
            .semantics(mergeDescendants = true) { role = Role.Tab }
            .bounceClick(scaleDown = 0.94f, onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontSize = TypeScale.caption,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 7.dp)
        )
    }
}

@Composable
private fun WorkspaceEmptyCard(
    activeTab: WorkspaceFilterTab,
    hasAnyFiles: Boolean
) {
    Surface(
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = RunnerIcons.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(Spacing.sm))
            Text(
                text = if (hasAnyFiles) {
                    tr("В этой секции пока пусто", "No files in this section")
                } else {
                    tr("В /workspace пока нет файлов", "No files in /workspace yet")
                },
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.body,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(Spacing.xs))
            val hint = when {
                activeTab == WorkspaceFilterTab.OUTPUT -> tr(
                    "Сюда попадают графики, Excel, PDF и HTML, созданные Python-скриптами.",
                    "Charts, Excel, PDF, and HTML files generated by Python scripts appear here."
                )
                activeTab == WorkspaceFilterTab.INPUT -> tr(
                    "Сюда автоматически попадают прикрепленные файлы из чата и загрузки вручную.",
                    "Chat attachments and manual uploads are staged here."
                )
                activeTab == WorkspaceFilterTab.WORK -> tr(
                    "Рабочая директория для промежуточных скриптов и расчетов агента.",
                    "Working directory for intermediate scripts and calculations."
                )
                else -> tr(
                    "Прикрепите файл в чат, загрузите в input/ или попросите агента посчитать данные и построить график на Python.",
                    "Attach a file in chat, upload to input/, or ask the agent to analyze data and build a chart with Python."
                )
            }
            Text(
                text = hint,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun WorkspaceFileRowCard(
    entry: SandboxWorkspaceManager.WorkspaceFileEntry,
    showSectionTag: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val artifact = remember(entry) { entry.toSandboxArtifact() }
    val extension = remember(entry.name) {
        entry.name.substringAfterLast('.', "").lowercase(Locale.US)
    }
    var saving by remember(entry.absolutePath) { mutableStateOf(false) }
    var justSaved by remember(entry.absolutePath) { mutableStateOf(false) }

    LaunchedEffect(justSaved) {
        if (justSaved) {
            delay(2200L)
            justSaved = false
        }
    }

    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunnerShapes.medium)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpen()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AttachmentBadge(name = entry.name, size = 34.dp)
            Spacer(modifier = Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildString {
                    if (showSectionTag) {
                        append(entry.section)
                        append("/ · ")
                    }
                    append(attachmentTypeName(extension))
                    append(" · ")
                    append(SandboxTools.formatSize(entry.sizeBytes))
                }
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(Spacing.xs))
            WorkspaceRowIconButton(
                icon = if (justSaved) RunnerIcons.Check else RunnerIcons.ArrowDownward,
                contentDescription = tr("Сохранить в Загрузки", "Save to Downloads"),
                tint = if (justSaved) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                enabled = !saving,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    saving = true
                    scope.launch {
                        val outcome = SandboxArtifactActions.saveToDownloads(context, artifact)
                        saving = false
                        when (outcome) {
                            is SaveArtifactOutcome.Saved -> {
                                justSaved = true
                                Toast.makeText(
                                    context,
                                    tr(
                                        "Сохранено в ${outcome.displayLocation}",
                                        "Saved to ${outcome.displayLocation}"
                                    ),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            is SaveArtifactOutcome.Error -> {
                                Toast.makeText(context, outcome.message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            )
            WorkspaceRowIconButton(
                icon = RunnerIcons.ArrowUpward,
                contentDescription = tr("Поделиться", "Share"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    SandboxArtifactActions.shareArtifact(context, artifact)
                }
            )
            WorkspaceRowIconButton(
                icon = RunnerIcons.Delete,
                contentDescription = tr("Удалить", "Delete"),
                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun WorkspaceRowIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .then(
                if (enabled) Modifier.bounceClick(scaleDown = 0.90f, onClick = onClick)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint.copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun WorkspaceActionPill(
    icon: ImageVector,
    label: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val container = if (primary) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = if (primary) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Surface(
        shape = RunnerShapes.pill,
        color = container.copy(alpha = if (enabled) 1f else 0.55f),
        modifier = modifier
            .clip(RunnerShapes.pill)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .then(
                if (enabled) Modifier.bounceClick(scaleDown = 0.95f, onClick = onClick)
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = content,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SandboxFileTextPreviewDialog(
    state: WorkspaceTextPreviewState,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val ext = remember(state.entry.name) {
        state.entry.name.substringAfterLast('.', "text").lowercase(Locale.US)
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val highlighted = remember(state.content, ext, isDark) {
        highlightCodeSyntax(code = state.content, language = ext, isDarkTheme = isDark)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            shape = RunnerShapes.large,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.82f)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.sm, bottom = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.entry.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${state.entry.relativePath} · ${SandboxTools.formatSize(state.entry.sizeBytes)}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.micro,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText(state.entry.name, state.content))
                            Toast.makeText(context, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.ContentCopy,
                            contentDescription = tr("Копировать", "Copy"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenExternal,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.OpenInNew,
                            contentDescription = tr("Открыть в приложении", "Open in app"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Close,
                            contentDescription = tr("Закрыть", "Close"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    thickness = 0.5.dp
                )
                if (state.truncated) {
                    Text(
                        text = tr(
                            "Показаны первые ${state.content.length} из ${state.totalChars} символов",
                            "Showing first ${state.content.length} of ${state.totalChars} chars"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.micro,
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 6.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(Spacing.md)
                ) {
                    Text(
                        text = highlighted,
                        fontFamily = RobotoMono,
                        fontSize = TypeScale.caption,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

private fun queryUriDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
    }
}.getOrNull()
