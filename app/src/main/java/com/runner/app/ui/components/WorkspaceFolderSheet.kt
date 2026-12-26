package com.runner.app.ui.components
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.util.StoragePathUtils
import com.runner.app.util.tr
import java.io.File
import com.runner.app.ui.components.RunnerIcons

/**
 * Компактная плашка над полем ввода чата, отображающая выбранную рабочую папку агента.
 */
@Composable
fun WorkspaceFolderBar(
    workingDir: String,
    autoApprove: Boolean,
    onOpenFolderSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val hasFolder = workingDir.isNotBlank()
    val folderName = if (hasFolder) {
        StoragePathUtils.getFolderDisplayName(workingDir)
    } else {
        tr("Вся память", "All storage")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenFolderSheet()
            },
            shape = RunnerShapes.medium,
            color = if (hasFolder) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)
            },
            border = BorderStroke(
                1.dp,
                if (hasFolder) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (hasFolder) RunnerIcons.Folder else RunnerIcons.FolderOpen,
                    contentDescription = tr("Рабочая папка", "Working folder"),
                    tint = if (hasFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(14.dp)
                )

                Text(
                    text = folderName,
                    color = if (hasFolder) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    fontWeight = if (hasFolder) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (hasFolder && autoApprove) {
                    Text(
                        text = tr("· Без подтверждений", "· Auto-approve"),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = TypeScale.caption,
                        fontWeight = FontWeight.Medium
                    )
                }

                Icon(
                    imageVector = RunnerIcons.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * Шторка детальной настройки рабочей папки агента и параметров автономности для неё.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceFolderSheet(
    workingDir: String,
    autoApprove: Boolean,
    sandboxFileCount: Int = 0,
    onOpenSandboxWorkspace: (() -> Unit)? = null,
    onWorkingDirChange: (String) -> Unit,
    onAutoApproveChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showManualPathDialog by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val resolved = StoragePathUtils.uriToStoragePath(uri)
            if (resolved != null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onWorkingDirChange(resolved)
            } else {
                Toast.makeText(
                    context,
                    tr(
                        "Не удалось определить путь к папке. Выберите папку в основной памяти или введите путь вручную.",
                        "Couldn't resolve folder path. Pick a folder in internal storage or enter the path manually."
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            // Заголовок
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = RunnerIcons.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = tr("Рабочая папка проекта", "Working folder"),
                    fontSize = TypeScale.headline,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = tr(
                    "Агент считает эту папку рабочей. Относительные пути и файловые команды будут привязаны к ней.",
                    "The agent treats this folder as its workspace. Relative paths and file commands will run here."
                ),
                fontSize = TypeScale.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Карточка текущей выбранной папки
            val hasFolder = workingDir.isNotBlank()
            Surface(
                shape = RunnerShapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (hasFolder) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RunnerShapes.medium)
                            .background(
                                if (hasFolder) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (hasFolder) RunnerIcons.Folder else RunnerIcons.Storage,
                            contentDescription = null,
                            tint = if (hasFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasFolder) {
                                StoragePathUtils.getFolderDisplayName(workingDir)
                            } else {
                                tr("Вся память", "All storage")
                            },
                            fontSize = TypeScale.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (hasFolder) workingDir else tr("Вся память (/storage/emulated/0)", "All storage (/storage/emulated/0)"),
                            fontSize = TypeScale.caption,
                            fontFamily = FontFamily.Monospace,
                            color = if (hasFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (hasFolder) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onWorkingDirChange("")
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Close,
                                contentDescription = tr("Сбросить папку", "Reset folder"),
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Кнопки выбора
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        folderPickerLauncher.launch(null)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RunnerShapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = RunnerIcons.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Выбрать папку", "Choose folder"),
                        fontSize = TypeScale.label,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showManualPathDialog = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RunnerShapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = RunnerIcons.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Ввести путь", "Enter path"),
                        fontSize = TypeScale.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Раздел параметров папки (Автономный режим)
            Surface(
                shape = RunnerShapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = tr("Без подтверждений в папке", "Auto-approve in this folder"),
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tr(
                                "Не спрашивать подтверждения на файловые операции внутри этой папки. Агент сможет сам создавать и менять проект. Shell-команды и пути за пределами папки всё равно требуют подтверждения.",
                                "Skip confirmation prompts for file actions inside this folder so the agent can create and edit files freely. Shell commands and paths outside this folder still require confirmation."
                            ),
                            fontSize = TypeScale.caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }

                    Switch(
                        checked = autoApprove,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAutoApproveChange(it)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            if (onOpenSandboxWorkspace != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onOpenSandboxWorkspace()
                    },
                    shape = RunnerShapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        0.6.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Файлы Python-песочницы (/workspace)", "Python sandbox files (/workspace)"),
                                fontSize = TypeScale.body,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (sandboxFileCount > 0) {
                                    tr("Файлов в этом чате: $sandboxFileCount", "Files in this chat: $sandboxFileCount")
                                } else {
                                    tr("Открыть input/, work/ и output/ чата", "Browse chat input/, work/, and output/")
                                },
                                fontSize = TypeScale.caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = RunnerIcons.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }

    if (showManualPathDialog) {
        var inputPath by remember(workingDir) { mutableStateOf(workingDir) }
        AlertDialog(
            onDismissRequest = { showManualPathDialog = false },
            title = { Text(tr("Ввести путь к папке", "Enter folder path")) },
            text = {
                Column {
                    Text(
                        text = tr(
                            "Укажите абсолютный путь на устройстве, например:\n/storage/emulated/0/Download/MyProject",
                            "Enter an absolute path on the device, for example:\n/storage/emulated/0/Download/MyProject"
                        ),
                        fontSize = TypeScale.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = inputPath,
                        onValueChange = { inputPath = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("/storage/emulated/0/Download") },
                        textStyle = TextStyle(fontSize = TypeScale.label, fontFamily = FontFamily.Monospace)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = inputPath.trim()
                        if (trimmed.isEmpty() || File(trimmed).exists()) {
                            onWorkingDirChange(trimmed)
                            showManualPathDialog = false
                        } else {
                            Toast.makeText(
                                context,
                                tr("Папка не найдена. Путь сохранён.", "Folder not found. Path saved anyway."),
                                Toast.LENGTH_SHORT
                            ).show()
                            onWorkingDirChange(trimmed)
                            showManualPathDialog = false
                        }
                    }
                ) {
                    Text(tr("Сохранить", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualPathDialog = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}
