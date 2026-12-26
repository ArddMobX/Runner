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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.sandbox.AlpineReleaseSpec
import com.runner.app.sandbox.ProotAlpineRuntime
import com.runner.app.sandbox.SandboxExecRequest
import com.runner.app.sandbox.SandboxExecResult
import com.runner.app.sandbox.SandboxInstallPhase
import com.runner.app.sandbox.SandboxInstallProgress
import com.runner.app.sandbox.SandboxSelfTestReport
import com.runner.app.sandbox.SandboxStatus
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
 * Экран управления и самопроверки встроенной Linux-песочницы (PRoot + Alpine Linux).
 */
@Composable
fun LinuxSandboxScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val appSettings by viewModel.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val runtime = remember(context.applicationContext) {
        ProotAlpineRuntime(context.applicationContext)
    }

    var status by remember { mutableStateOf<SandboxStatus?>(null) }
    var isInstalling by remember { mutableStateOf(false) }
    var installProgress by remember { mutableStateOf<SandboxInstallProgress?>(null) }
    var isTesting by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var isRunningCustom by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var selfTestReport by remember { mutableStateOf<SandboxSelfTestReport?>(null) }
    var showRawLog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var customCommand by remember {
        mutableStateOf("uname -a && cat /etc/alpine-release && id")
    }
    var customResult by remember { mutableStateOf<SandboxExecResult?>(null) }

    val busy = isInstalling || isTesting || isDeleting || isRunningCustom

    LaunchedEffect(runtime) {
        status = withContext(Dispatchers.IO) { runtime.inspectStatus() }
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
    val downloadMbText = remember(currentStatus?.arch) {
        val spec = currentStatus?.arch?.let { AlpineReleaseSpec.forArch(it) }
        val bytes = spec?.expectedSizeBytes ?: 4_048_131L
        String.format(Locale.US, "%.1f", bytes / (1024.0 * 1024.0))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Text(
            text = tr(
                "Встроенная изолированная среда Alpine Linux на базе PRoot. Работает локально на устройстве без root и сторонних приложений.",
                "Built-in isolated Alpine Linux environment powered by PRoot. Runs locally on device without root or external apps."
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.label,
            lineHeight = 18.sp
        )

        // Карточка состояния песочницы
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
                        imageVector = RunnerIcons.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing.sm))
                    Text(
                        text = tr("Alpine Linux (PRoot)", "Alpine Linux (PRoot)"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.title,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    SandboxStatusBadge(status = currentStatus)
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )

                val archLabel = currentStatus?.arch?.let { "${it.androidAbi} / ${it.alpineArch}" }
                    ?: tr("Определяется...", "Detecting...")
                SandboxMetricRow(
                    label = tr("Архитектура", "Architecture"),
                    value = archLabel
                )
                SandboxMetricRow(
                    label = tr("Нативный движок", "Native engine"),
                    value = when {
                        currentStatus == null -> tr("Проверка...", "Checking...")
                        currentStatus.nativeBinariesReady -> tr("PRoot готов", "PRoot ready")
                        else -> tr("Бинарники не найдены", "Binaries missing")
                    },
                    valueColor = when {
                        currentStatus == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        currentStatus.nativeBinariesReady -> StatusSuccess
                        else -> StatusError
                    }
                )
                SandboxMetricRow(
                    label = tr("Образ системы", "Rootfs image"),
                    value = when {
                        currentStatus == null -> tr("Проверка...", "Checking...")
                        currentStatus.rootfsInstalled -> {
                            val rel = currentStatus.alpineRelease ?: AlpineReleaseSpec.ALPINE_VERSION
                            "Alpine $rel · ${formatSandboxBytes(currentStatus.rootfsSizeBytes)}"
                        }
                        else -> tr(
                            "Не установлен (скачать ~$downloadMbText МБ)",
                            "Not installed (download ~$downloadMbText MB)"
                        )
                    }
                )

                // Прогресс установки
                AnimatedVisibility(
                    visible = isInstalling && installProgress != null,
                    enter = MotionTokens.expandSectionEnter(),
                    exit = MotionTokens.expandSectionExit()
                ) {
                    val prog = installProgress
                    if (prog != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = Spacing.xs),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                        ) {
                            Text(
                                text = formatInstallProgressLabel(prog),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium
                            )
                            val frac = prog.fraction
                            if (frac != null) {
                                LinearProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RunnerShapes.pill)
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RunnerShapes.pill)
                                )
                            }
                        }
                    }
                }

                // Ошибка операции
                AnimatedVisibility(
                    visible = !actionError.isNullOrBlank(),
                    enter = MotionTokens.expandSectionEnter(),
                    exit = MotionTokens.expandSectionExit()
                ) {
                    Surface(
                        color = StatusError.copy(alpha = 0.12f),
                        shape = RunnerShapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.xs)
                    ) {
                        Text(
                            text = actionError.orEmpty(),
                            color = StatusError,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(Spacing.md)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(Spacing.xs))

                // Основные кнопки действий
                if (currentStatus?.rootfsInstalled != true) {
                    Button(
                        enabled = !busy && currentStatus?.nativeBinariesReady == true,
                        onClick = {
                            actionError = null
                            selfTestReport = null
                            customResult = null
                            isInstalling = true
                            scope.launch {
                                val res = runtime.install { progress ->
                                    installProgress = progress
                                }
                                isInstalling = false
                                installProgress = null
                                res.onSuccess { updated ->
                                    status = updated
                                    Toast.makeText(
                                        context,
                                        tr("Alpine Linux установлен", "Alpine Linux installed"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    actionError = err.message ?: err.javaClass.simpleName
                                }
                            }
                        },
                        shape = RunnerShapes.pill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isInstalling) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(Spacing.sm))
                            Text(tr("Установка...", "Installing..."), fontSize = TypeScale.body)
                        } else {
                            Icon(
                                imageVector = RunnerIcons.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(Spacing.sm))
                            Text(
                                text = tr(
                                    "Установить Alpine (~$downloadMbText МБ)",
                                    "Install Alpine (~$downloadMbText MB)"
                                ),
                                fontSize = TypeScale.body
                            )
                        }
                    }
                } else {
                    Button(
                        enabled = !busy,
                        onClick = {
                            actionError = null
                            isTesting = true
                            scope.launch {
                                val report = runtime.runSelfTest(
                                    disableSeccomp = appSettings.sandboxDisableSeccomp
                                )
                                isTesting = false
                                selfTestReport = report
                                if (report.usedSeccompFallback && !appSettings.sandboxDisableSeccomp) {
                                    viewModel.updateSettings(
                                        appSettings.copy(sandboxDisableSeccomp = true)
                                    )
                                }
                                status = withContext(Dispatchers.IO) { runtime.inspectStatus() }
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
                            Text(tr("Проверяю среду...", "Running self-test..."), fontSize = TypeScale.body)
                        } else {
                            Icon(
                                imageVector = RunnerIcons.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(Spacing.sm))
                            Text(tr("Проверить среду", "Run self-test"), fontSize = TypeScale.body)
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilledTonalButton(
                            enabled = !busy,
                            onClick = {
                                actionError = null
                                selfTestReport = null
                                customResult = null
                                isInstalling = true
                                scope.launch {
                                    val res = runtime.install { progress ->
                                        installProgress = progress
                                    }
                                    isInstalling = false
                                    installProgress = null
                                    res.onSuccess { updated ->
                                        status = updated
                                        Toast.makeText(
                                            context,
                                            tr("Среда переустановлена", "Environment reinstalled"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        actionError = err.message ?: err.javaClass.simpleName
                                    }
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
                            Text(tr("Переустановить", "Reinstall"), fontSize = TypeScale.label)
                        }

                        OutlinedButton(
                            enabled = !busy,
                            onClick = { showDeleteConfirm = true },
                            shape = RunnerShapes.pill,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                            border = BorderStroke(1.dp, StatusError.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(Spacing.xs))
                            Text(tr("Удалить среду", "Remove"), fontSize = TypeScale.label)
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
                                    text = "${report.totalDurationMs} ms · ${report.arch}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = TypeScale.caption
                                )
                            }
                        }

                        if (report.usedSeccompFallback) {
                            Surface(
                                color = StatusWarning.copy(alpha = 0.14f),
                                shape = RunnerShapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr(
                                        "PRoot автоматически переключился в совместимый режим без seccomp (PROOT_NO_SECCOMP=1). Настройка сохранена.",
                                        "PRoot automatically switched to no-seccomp compatibility mode (PROOT_NO_SECCOMP=1). Setting saved."
                                    ),
                                    color = StatusWarning,
                                    fontSize = TypeScale.caption,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(Spacing.sm)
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
                                onClick = { copyToClipboard("Runner Sandbox Self-Test", report.rawLog) },
                                shape = RunnerShapes.pill
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(Spacing.xs))
                                Text(tr("Скопировать отчет", "Copy report"), fontSize = TypeScale.label)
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

        // Совместимость и ручной запуск тестовой команды (для проверки Этапа 0 на устройстве)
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Совместимый режим (без seccomp)", "Compatibility mode (no seccomp)"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = tr(
                                "Передает PROOT_NO_SECCOMP=1. Включайте, если ядро устройства завершает PRoot с SIGSYS.",
                                "Sets PROOT_NO_SECCOMP=1. Enable if the device kernel kills PRoot with SIGSYS."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(Spacing.sm))
                    Switch(
                        checked = appSettings.sandboxDisableSeccomp,
                        enabled = !busy,
                        onCheckedChange = { checked ->
                            viewModel.updateSettings(
                                appSettings.copy(sandboxDisableSeccomp = checked)
                            )
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                if (currentStatus?.rootfsInstalled == true) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
                    Text(
                        text = tr("Пробная команда в Alpine", "Test command in Alpine"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                    OutlinedTextField(
                        value = customCommand,
                        onValueChange = { customCommand = it },
                        enabled = !busy,
                        singleLine = false,
                        maxLines = 3,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        placeholder = {
                            Text(
                                text = "apk add --no-cache python3 && python3 --version",
                                fontSize = TypeScale.caption
                            )
                        },
                        shape = RunnerShapes.small,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            enabled = !busy && customCommand.isNotBlank(),
                            onClick = {
                                isRunningCustom = true
                                customResult = null
                                scope.launch {
                                    val res = runtime.exec(
                                        SandboxExecRequest(
                                            command = customCommand.trim(),
                                            timeoutSeconds = 60,
                                            disableSeccomp = appSettings.sandboxDisableSeccomp
                                        )
                                    )
                                    isRunningCustom = false
                                    customResult = res
                                    status = withContext(Dispatchers.IO) { runtime.inspectStatus() }
                                }
                            },
                            shape = RunnerShapes.pill
                        ) {
                            if (isRunningCustom) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(Spacing.xs))
                                Text(tr("Выполняю...", "Running..."), fontSize = TypeScale.label)
                            } else {
                                Icon(
                                    imageVector = RunnerIcons.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(Spacing.xs))
                                Text(tr("Выполнить", "Run"), fontSize = TypeScale.label)
                            }
                        }

                        if (customResult != null) {
                            TextButton(
                                onClick = {
                                    val r = customResult ?: return@TextButton
                                    val text = buildString {
                                        appendLine("$ ${customCommand.trim()}")
                                        appendLine("exit=${r.exitCode} (${r.durationMs} ms)")
                                        if (r.stdout.isNotBlank()) appendLine(r.stdout.trim())
                                        if (r.stderr.isNotBlank()) appendLine(r.stderr.trim())
                                        if (!r.errorMessage.isNullOrBlank()) appendLine(r.errorMessage)
                                    }.trim()
                                    copyToClipboard("Sandbox Output", text)
                                }
                            ) {
                                Text(tr("Копировать", "Copy"), fontSize = TypeScale.label)
                            }
                        }
                    }

                    val execRes = customResult
                    if (execRes != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RunnerShapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .padding(Spacing.md)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                Text(
                                    text = "exit=${execRes.exitCode} · ${execRes.durationMs} ms" +
                                        if (execRes.timedOut) " · timeout" else "",
                                    color = if (execRes.isSuccess) StatusSuccess else StatusError,
                                    fontSize = TypeScale.micro,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val outputText = buildString {
                                    if (execRes.stdout.isNotBlank()) append(execRes.stdout.trimEnd())
                                    if (execRes.stderr.isNotBlank()) {
                                        if (isNotEmpty()) append("\n")
                                        append(execRes.stderr.trimEnd())
                                    }
                                    if (!execRes.errorMessage.isNullOrBlank()) {
                                        if (isNotEmpty()) append("\n")
                                        append(execRes.errorMessage)
                                    }
                                }.ifBlank { tr("(пустой вывод)", "(empty output)") }
                                Text(
                                    text = outputText,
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

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            shape = RunnerShapes.extraLarge,
            title = {
                Text(tr("Удалить Linux-песочницу?", "Remove Linux sandbox?"))
            },
            text = {
                Text(
                    tr(
                        "Образ Alpine Linux и все установленные внутри него пакеты будут удалены с устройства. При необходимости среду можно скачать заново.",
                        "The Alpine Linux rootfs and all packages installed inside it will be deleted from this device. You can reinstall it anytime."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        isDeleting = true
                        actionError = null
                        scope.launch {
                            val res = runtime.uninstall()
                            isDeleting = false
                            res.onSuccess {
                                selfTestReport = null
                                customResult = null
                                status = withContext(Dispatchers.IO) { runtime.inspectStatus() }
                                Toast.makeText(
                                    context,
                                    tr("Среда удалена", "Sandbox removed"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                actionError = err.message ?: err.javaClass.simpleName
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusError,
                        contentColor = Color.White
                    ),
                    shape = RunnerShapes.pill
                ) {
                    Text(tr("Удалить", "Remove"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

@Composable
private fun SandboxStatusBadge(status: SandboxStatus?) {
    val (label, tint) = when {
        status == null -> tr("Проверка", "Checking") to MaterialTheme.colorScheme.onSurfaceVariant
        !status.nativeBinariesReady -> tr("Недоступна", "Unavailable") to StatusError
        status.rootfsInstalled -> tr("Готова", "Ready") to StatusSuccess
        else -> tr("Не установлена", "Not installed") to StatusWarning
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
private fun SandboxMetricRow(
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

private fun formatInstallProgressLabel(progress: SandboxInstallProgress): String = when (progress.phase) {
    SandboxInstallPhase.DOWNLOADING -> {
        val done = formatSandboxBytes(progress.bytesDownloaded)
        val total = formatSandboxBytes(progress.totalBytes)
        tr("Загрузка Alpine: $done / $total", "Downloading Alpine: $done / $total")
    }
    SandboxInstallPhase.VERIFYING -> tr("Проверка SHA-256...", "Verifying SHA-256...")
    SandboxInstallPhase.EXTRACTING -> tr(
        "Распаковка образа (${progress.entriesExtracted})...",
        "Extracting rootfs (${progress.entriesExtracted})..."
    )
    SandboxInstallPhase.CONFIGURING -> tr("Настройка DNS и /etc...", "Configuring DNS and /etc...")
}

internal fun formatSandboxBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    return when {
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

/**
 * Быстрая O(1)-проверка статуса песочницы для строки в меню настроек
 * без обхода дерева файлов rootfs на главном потоке.
 */
internal fun linuxSandboxSummary(context: Context): String {
    val rootfs = java.io.File(context.filesDir, "sandbox/rootfs")
    val busybox = java.io.File(rootfs, "bin/busybox")
    if (!busybox.isFile) {
        return tr("Не установлена · Alpine (PRoot)", "Not installed · Alpine (PRoot)")
    }
    val release = runCatching {
        java.io.File(rootfs, "etc/alpine-release").takeIf { it.isFile }?.readText()?.trim()
    }.getOrNull().orEmpty().ifEmpty { AlpineReleaseSpec.ALPINE_VERSION }
    return tr("Установлена · Alpine $release", "Installed · Alpine $release")
}

