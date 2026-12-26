package com.runner.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.runner.app.sandbox.SandboxArtifact
import com.runner.app.sandbox.SandboxArtifactActions
import com.runner.app.sandbox.SandboxArtifactCodec
import com.runner.app.sandbox.SandboxArtifactKind
import com.runner.app.sandbox.SandboxTools
import com.runner.app.sandbox.SaveArtifactOutcome
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.Spacing
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.TypeScale
import com.runner.app.ui.theme.bounceClick
import com.runner.app.util.ImageUtils
import com.runner.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Список карточек артефактов из /workspace/output/ прямо в ленте чата.
 *
 * - PNG / JPG / WEBP: встроенное превью с открытием в полноэкранном Lightbox по тапу;
 * - HTML / SVG: карточка с кнопкой «Превью» в встроенном WebPreviewDialog;
 * - XLSX / PDF / CSV / JSON / ZIP и прочие файлы: карточка с бейджем типа и кнопками
 *   «Открыть», «Сохранить» (Download/Runner/) и «Поделиться».
 */
@Composable
fun SandboxArtifactList(
    artifacts: List<SandboxArtifact>,
    onOpenImagePreview: (List<String>, Int) -> Unit,
    onOpenWebPreview: (WebPreviewSource) -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanArtifacts = remember(artifacts) { SandboxArtifactCodec.deduplicateLatest(artifacts) }
    if (cleanArtifacts.isEmpty()) return

    val imageArtifactPaths = remember(cleanArtifacts) {
        cleanArtifacts
            .filter { SandboxArtifactCodec.classify(it) == SandboxArtifactKind.IMAGE }
            .map { it.absolutePath }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        cleanArtifacts.forEach { artifact ->
            val kind = remember(artifact.name, artifact.mimeType) {
                SandboxArtifactCodec.classify(artifact)
            }
            if (kind == SandboxArtifactKind.IMAGE) {
                val imageIndex = remember(imageArtifactPaths, artifact.absolutePath) {
                    imageArtifactPaths.indexOf(artifact.absolutePath).coerceAtLeast(0)
                }
                SandboxImageArtifactCard(
                    artifact = artifact,
                    onClickImage = {
                        if (imageArtifactPaths.isNotEmpty()) {
                            onOpenImagePreview(imageArtifactPaths, imageIndex)
                        }
                    }
                )
            } else {
                SandboxFileArtifactCard(
                    artifact = artifact,
                    kind = kind,
                    onOpenWebPreview = onOpenWebPreview
                )
            }
        }
    }
}

private sealed interface ArtifactPreviewBitmapState {
    data object Loading : ArtifactPreviewBitmapState
    data class Ready(val bitmap: ImageBitmap) : ArtifactPreviewBitmapState
    data object Missing : ArtifactPreviewBitmapState
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SandboxImageArtifactCard(
    artifact: SandboxArtifact,
    onClickImage: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var saving by remember(artifact.absolutePath) { mutableStateOf(false) }
    var justSaved by remember(artifact.absolutePath) { mutableStateOf(false) }

    LaunchedEffect(justSaved) {
        if (justSaved) {
            delay(2500L)
            justSaved = false
        }
    }

    val previewState = produceState<ArtifactPreviewBitmapState>(
        initialValue = ArtifactPreviewBitmapState.Loading,
        key1 = artifact.absolutePath,
        key2 = artifact.lastModifiedMs,
        key3 = artifact.sizeBytes
    ) {
        value = withContext(Dispatchers.IO) {
            val file = File(artifact.absolutePath)
            if (!file.isFile) {
                ArtifactPreviewBitmapState.Missing
            } else {
                val decoded = ImageUtils.decodeOrientedBitmap(
                    context = context,
                    uriOrPath = file.absolutePath,
                    maxDimension = 1440
                )
                if (decoded != null) {
                    ArtifactPreviewBitmapState.Ready(decoded.asImageBitmap())
                } else {
                    ArtifactPreviewBitmapState.Missing
                }
            }
        }
    }

    val extension = remember(artifact.name) {
        artifact.name.substringAfterLast('.', "").lowercase(Locale.US)
    }
    val fileAvailable = previewState.value !is ArtifactPreviewBitmapState.Missing

    Surface(
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.6.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(Spacing.sm)) {
            when (val state = previewState.value) {
                is ArtifactPreviewBitmapState.Ready -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RunnerShapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .border(
                                BorderStroke(
                                    0.5.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                ),
                                RunnerShapes.medium
                            )
                            .semantics { role = Role.Image }
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClickImage()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = state.bitmap,
                            contentDescription = artifact.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 300.dp)
                        )
                    }
                }

                ArtifactPreviewBitmapState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RunnerShapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                ArtifactPreviewBitmapState.Missing -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RunnerShapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.BrokenImage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tr("Файл удален из рабочей области", "File removed from workspace"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing.sm))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AttachmentBadge(name = artifact.name, size = 30.dp)
                Spacer(modifier = Modifier.width(Spacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artifact.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${attachmentTypeName(extension)} · ${SandboxTools.formatSize(artifact.sizeBytes)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.micro,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (fileAvailable) {
                Spacer(modifier = Modifier.height(Spacing.sm))
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    ArtifactActionPill(
                        icon = RunnerIcons.Visibility,
                        label = tr("Просмотр", "Preview"),
                        primary = true,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onClickImage()
                        }
                    )
                    ArtifactActionPill(
                        icon = if (justSaved) RunnerIcons.Check else RunnerIcons.ArrowDownward,
                        label = when {
                            saving -> tr("Сохраняю...", "Saving...")
                            justSaved -> tr("Сохранено", "Saved")
                            else -> tr("Сохранить", "Save")
                        },
                        iconTintOverride = if (justSaved) StatusSuccess else null,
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
                    ArtifactActionPill(
                        icon = RunnerIcons.ArrowUpward,
                        label = tr("Поделиться", "Share"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            SandboxArtifactActions.shareArtifact(context, artifact)
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SandboxFileArtifactCard(
    artifact: SandboxArtifact,
    kind: SandboxArtifactKind,
    onOpenWebPreview: (WebPreviewSource) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var saving by remember(artifact.absolutePath) { mutableStateOf(false) }
    var justSaved by remember(artifact.absolutePath) { mutableStateOf(false) }

    LaunchedEffect(justSaved) {
        if (justSaved) {
            delay(2500L)
            justSaved = false
        }
    }

    val fileExists = remember(artifact.absolutePath, artifact.lastModifiedMs, artifact.sizeBytes) {
        SandboxArtifactActions.artifactExists(artifact)
    }
    val extension = remember(artifact.name) {
        artifact.name.substringAfterLast('.', "").lowercase(Locale.US)
    }
    val isWebPreview = kind == SandboxArtifactKind.WEB_PREVIEW

    val openPrimary: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (isWebPreview) {
            val preview = SandboxArtifactActions.buildWebPreviewSource(artifact)
            if (preview != null) {
                onOpenWebPreview(preview)
            } else {
                SandboxArtifactActions.openArtifact(context, artifact)
            }
        } else {
            SandboxArtifactActions.openArtifact(context, artifact)
        }
    }

    Surface(
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.6.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunnerShapes.large)
            .then(
                if (fileExists) Modifier.clickable(onClick = openPrimary) else Modifier
            )
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AttachmentBadge(name = artifact.name, size = 34.dp)
                Spacer(modifier = Modifier.width(Spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artifact.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = if (fileExists) {
                        "${attachmentTypeName(extension)} · ${SandboxTools.formatSize(artifact.sizeBytes)}"
                    } else {
                        tr("Файл удален из рабочей области", "File removed from workspace")
                    }
                    Text(
                        text = subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (fileExists) {
                Spacer(modifier = Modifier.height(Spacing.sm))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    ArtifactActionPill(
                        icon = if (isWebPreview) RunnerIcons.PlayCircle else RunnerIcons.OpenInNew,
                        label = if (isWebPreview) {
                            tr("Превью", "Preview")
                        } else {
                            tr("Открыть", "Open")
                        },
                        primary = true,
                        onClick = openPrimary
                    )
                    ArtifactActionPill(
                        icon = if (justSaved) RunnerIcons.Check else RunnerIcons.ArrowDownward,
                        label = when {
                            saving -> tr("Сохраняю...", "Saving...")
                            justSaved -> tr("Сохранено", "Saved")
                            else -> tr("Сохранить", "Save")
                        },
                        iconTintOverride = if (justSaved) StatusSuccess else null,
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
                    ArtifactActionPill(
                        icon = RunnerIcons.ArrowUpward,
                        label = tr("Поделиться", "Share"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            SandboxArtifactActions.shareArtifact(context, artifact)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtifactActionPill(
    icon: ImageVector,
    label: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    iconTintOverride: Color? = null,
    onClick: () -> Unit
) {
    val containerColor = if (primary) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (primary) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val effectiveTint = iconTintOverride ?: contentColor

    Surface(
        shape = RunnerShapes.pill,
        color = containerColor.copy(alpha = if (enabled) 1f else 0.55f),
        modifier = Modifier
            .clip(RunnerShapes.pill)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .then(
                if (enabled) Modifier.bounceClick(scaleDown = 0.94f, onClick = onClick)
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = effectiveTint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                color = contentColor,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
