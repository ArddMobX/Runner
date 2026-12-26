package com.runner.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.sandbox.PythonSandboxClient
import com.runner.app.sandbox.PythonSandboxStatus
import com.runner.app.sandbox.PythonSelfTestReport
import com.runner.app.sandbox.SandboxWorkspaceManager
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.Spacing
import com.runner.app.ui.theme.StatusError
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.StatusWarning
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Экран состояния и самопроверки встроенной Python-песочницы (Chaquopy в процессе :sandbox).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PythonSandboxScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember(context.applicationContext) {
        PythonSandboxClient.getInstance(context.applicationContext)
    }

    var status by remember { mutableStateOf<PythonSandboxStatus?>(null) }
    var isLoadingStatus by remember { mutableStateOf(true) }
    var isTesting by remember { mutableStateOf(false) }
    var isClearing by remember { mutableStateOf(false) }
    var selfTestReport by remember { mutableStateOf<PythonSelfTestReport?>(null) }
    var showRawLog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val busy = isLoadingStatus || isTesting || isClearing

    suspend fun refreshStatus() {
        isLoadingStatus = true
        status = client.inspectStatus()
        isLoadingStatus = false
    }

    LaunchedEffect(client) {
        refreshStatus()
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(
            context,
            tr("Отчет скопирован", "Report copied"),
            Toast.LENGTH_SHORT
        ).show()
    }

    val currentStatus = status

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Text(
            text = tr(
                "Встроенная среда Python 3.12 работает из коробки в отдельном процессе :sandbox. Не требует root, скачиваний и сторонних приложений.",
                "Built-in Python 3.12 runs out of the box in an isolated :sandbox process. Requires no root, downloads, or external apps."
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.label,
            lineHeight = 18.sp
        )

        // Карточка состояния
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RunnerShapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = RunnerIcons.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing.sm))
                    Text(
                        text = tr("Python-песочница", "Python sandbox"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.title,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    PythonStatusBadge(status = currentStatus, loading = isLoadingStatus)
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )

                PythonMetricRow(
                    label = tr("Интерпретатор", "Interpreter"),
                    value = when {
                        currentStatus == null -> tr("Запуск...", "Starting...")
                        currentStatus.ready -> "Python ${currentStatus.pythonVersion} (${currentStatus.machine})"
                        else -> tr("Недоступен", "Unavailable")
                    },
                    valueColor = when {
                        currentStatus == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        currentStatus.ready -> StatusSuccess
                        else -> StatusError
                    }
                )
                PythonMetricRow(
                    label = tr("Изоляция процесса", "Process isolation"),
                    value = when {
                        currentStatus == null -> tr("Проверка...", "Checking...")
                        currentStatus.ready && currentStatus.workerPid != currentStatus.mainPid ->
                            ":sandbox (PID ${currentStatus.workerPid})"
                        else -> tr("Не активна", "Inactive")
                    }
                )
                PythonMetricRow(
                    label = tr("Файлы сессий", "Session workspaces"),
                    value = if (currentStatus == null) {
                        tr("Проверка...", "Checking...")
                    } else {
                        tr(
                            "Папок: ${currentStatus.workspaceCount} · ${formatPythonSandboxBytes(currentStatus.totalWorkspaceBytes)}",
                            "Folders: ${currentStatus.workspaceCount} · ${formatPythonSandboxBytes(currentStatus.totalWorkspaceBytes)}"
                        )
                    }
                )

                if (!currentStatus?.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = StatusError.copy(alpha = 0.12f),
                        shape = RunnerShapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = currentStatus?.errorMessage.orEmpty(),
                            color = StatusError,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(Spacing.md)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(Spacing.xs))

                Button(
                    enabled = !busy,
                    onClick = {
                        isTesting = true
                        scope.launch {
                            val report = client.runSelfTest()
                            selfTestReport = report
                            isTesting = false
                            refreshStatus()
                        }
                    },
                    shape = RunnerShapes.pill,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(Spacing.sm))
                        Text(
                            text = tr("Проверяю среду...", "Running self-test..."),
                            fontSize = TypeScale.body,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(
                            imageVector = RunnerIcons.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(Spacing.sm))
                        Text(
                            text = tr("Проверить среду", "Run self-test"),
                            fontSize = TypeScale.body,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilledTonalButton(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { client.forceRestartWorker() }
                                refreshStatus()
                                Toast.makeText(
                                    context,
                                    tr("Процесс :sandbox перезапущен", ":sandbox worker restarted"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        shape = RunnerShapes.pill,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(Spacing.xs))
                        Text(
                            text = tr("Перезапуск", "Restart"),
                            fontSize = TypeScale.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        enabled = !busy && (currentStatus?.workspaceCount ?: 0) > 0,
                        onClick = { showClearConfirm = true },
                        shape = RunnerShapes.pill,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                        border = BorderStroke(1.dp, StatusError.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(Spacing.xs))
                        Text(
                            text = tr("Очистить", "Clear files"),
                            fontSize = TypeScale.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Встроенные библиотеки
        val libs = currentStatus?.packages.orEmpty()
        if (libs.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RunnerShapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    Text(
                        text = tr("Встроенные библиотеки", "Built-in libraries"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = tr(
                            "Доступны сразу без установки: графики, изображения, Excel, PDF, разбор HTML/YAML и HTTP-запросы.",
                            "Available out of the box: charts, images, Excel, PDF, HTML/YAML parsing, and HTTP requests."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 16.sp
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        libs.forEach { lib ->
                            val tint = if (lib.available) StatusSuccess else StatusError
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RunnerShapes.pill,
                                border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (lib.available) RunnerIcons.Check else RunnerIcons.Close,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    val label = if (lib.version.isNotBlank()) {
                                        "${lib.name} ${lib.version}"
                                    } else {
                                        lib.name
                                    }
                                    Text(
                                        text = label,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = TypeScale.micro,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Отчет самопроверки
        val report = selfTestReport
        AnimatedVisibility(
            visible = report != null,
            enter = MotionTokens.expandSectionEnter(),
            exit = MotionTokens.expandSectionExit()
        ) {
            if (report != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RunnerShapes.large,
                    border = BorderStroke(
                        1.dp,
                        if (report.passed) {
                            StatusSuccess.copy(alpha = 0.45f)
                        } else {
                            StatusError.copy(alpha = 0.45f)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(Spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = if (report.passed) RunnerIcons.CheckCircle else RunnerIcons.Error,
                                contentDescription = null,
                                tint = if (report.passed) StatusSuccess else StatusError,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(Spacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (report.passed) {
                                        tr("Все проверки пройдены", "All checks passed")
                                    } else {
                                        tr("Проверка завершилась с ошибкой", "Self-test failed")
                                    },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Python ${report.pythonVersion} · ${report.totalDurationMs} ms",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = TypeScale.caption
                                )
                            }
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )

                        report.steps.forEach { step ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = if (step.passed) RunnerIcons.Check else RunnerIcons.Close,
                                    contentDescription = null,
                                    tint = if (step.passed) StatusSuccess else StatusError,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(Spacing.sm))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = tr(step.titleRu, step.titleEn),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = TypeScale.label,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${step.durationMs} ms",
                                            color = MaterialTheme.colorScheme.outline,
                                            fontSize = TypeScale.micro
                                        )
                                    }
                                    if (step.detail.isNotBlank()) {
                                        Text(
                                            text = step.detail,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = TypeScale.micro,
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 15.sp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilledTonalButton(
                                onClick = { copyToClipboard("Runner Python Sandbox Self-Test", report.rawLog) },
                                shape = RunnerShapes.pill
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(Spacing.xs))
                                Text(
                                    text = tr("Скопировать отчет", "Copy report"),
                                    fontSize = TypeScale.label,
                                    maxLines = 1
                                )
                            }
                            TextButton(onClick = { showRawLog = !showRawLog }) {
                                Text(
                                    text = if (showRawLog) {
                                        tr("Скрыть лог", "Hide log")
                                    } else {
                                        tr("Полный лог", "Full log")
                                    },
                                    fontSize = TypeScale.label
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = showRawLog,
                            enter = MotionTokens.expandSectionEnter(),
                            exit = MotionTokens.expandSectionExit()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RunnerShapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(Spacing.md)
                            ) {
                                Text(
                                    text = report.rawLog,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.micro,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(Spacing.md))
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            shape = RunnerShapes.extraLarge,
            title = {
                Text(tr("Очистить файлы песочницы?", "Clear sandbox files?"))
            },
            text = {
                Text(
                    tr(
                        "Будут удалены временные и сгенерированные файлы из всех рабочих папок /workspace. Сам Python останется встроенным и готовым к работе.",
                        "Temporary and generated files in all /workspace folders will be deleted. Python itself stays built in and ready."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        isClearing = true
                        scope.launch {
                            withContext(Dispatchers.IO) { client.clearAllWorkspaces() }
                            isClearing = false
                            refreshStatus()
                            Toast.makeText(
                                context,
                                tr("Рабочие папки очищены", "Workspaces cleared"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusError,
                        contentColor = Color.White
                    ),
                    shape = RunnerShapes.pill
                ) {
                    Text(tr("Очистить", "Clear"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

@Composable
private fun PythonStatusBadge(
    status: PythonSandboxStatus?,
    loading: Boolean
) {
    val (label, tint) = when {
        loading && status == null -> tr("Запуск", "Starting") to StatusWarning
        status == null -> tr("Проверка", "Checking") to MaterialTheme.colorScheme.onSurfaceVariant
        status.ready -> tr("Готова", "Ready") to StatusSuccess
        else -> tr("Ошибка", "Error") to StatusError
    }
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RunnerShapes.pill
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = TypeScale.micro,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs)
        )
    }
}

@Composable
private fun PythonMetricRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.caption,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = TypeScale.caption,
            fontWeight = FontWeight.Medium
        )
    }
}

internal fun formatPythonSandboxBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    return when {
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

internal fun pythonSandboxSummary(context: Context): String {
    val mgr = SandboxWorkspaceManager(context)
    val count = mgr.listSessionIds().size
    return if (count == 0) {
        tr("Готова из коробки · Python 3.12", "Ready out of the box · Python 3.12")
    } else {
        tr("Python 3.12 · Сессий: $count", "Python 3.12 · Sessions: $count")
    }
}
