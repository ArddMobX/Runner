package com.runner.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.runner.app.data.AutomationAction
import com.runner.app.data.AutomationActionType
import com.runner.app.data.AutomationCondition
import com.runner.app.data.AutomationConditionType
import com.runner.app.data.AutomationPolicy
import com.runner.app.data.AutomationRule
import com.runner.app.data.AutomationRunLog
import com.runner.app.data.AutomationRunStatus
import com.runner.app.data.AutomationStore
import com.runner.app.data.AutomationTrigger
import com.runner.app.data.AutomationTriggerType
import com.runner.app.data.McpToolRegistry
import com.runner.app.data.Provider
import com.runner.app.data.UiMacro
import com.runner.app.service.AutomationDiagnosticsSnapshot
import com.runner.app.service.AutomationRuntime
import com.runner.app.service.AutomationShortcuts
import com.runner.app.service.RunnerNotificationListenerService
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
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val MAX_IMPORT_BYTES = 1_048_576

/**
 * Экран «Автоматизации» (правила: триггер, условия, действия; локальные и с фоновым ИИ).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutomationsScreen(
    viewModel: MainViewModel,
    onOpenBuilderChat: () -> Unit = {}
) {
    val rules by viewModel.automationRules.collectAsState()
    val logs by viewModel.automationLogs.collectAsState()
    val testingIds by viewModel.automationTestingIds.collectAsState()
    val quickTileRuleId by viewModel.automationQuickTileRuleId.collectAsState()
    val macros by viewModel.uiMacros.collectAsState()
    val mcpServers by viewModel.mcpServers.collectAsState()
    val providers by viewModel.providers.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = правила, 1 = журнал
    var showEditor by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<AutomationRule?>(null) }
    var deleteTarget by remember { mutableStateOf<AutomationRule?>(null) }
    var diagnosticsExpanded by remember { mutableStateOf(false) }

    var diagnostics by remember { mutableStateOf(AutomationRuntime.collectDiagnostics(context)) }
    val hasAccessibility = diagnostics.accessibilityEnabled
    val hasNotificationAccess = diagnostics.notificationListenerEnabled
    val hasBluetoothConnect = diagnostics.bluetoothConnectGranted

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        diagnostics = AutomationRuntime.collectDiagnostics(context)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        diagnostics = AutomationRuntime.collectDiagnostics(context)
        if (!granted) {
            openAppNotificationSettings(context)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val count = rules.size
        val payload = viewModel.exportAutomationRulesJson()
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: error(tr("Не удалось открыть файл для записи", "Could not open output stream"))
                    out.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                }
            }
            val msg = if (result.isSuccess) {
                tr("Экспортировано правил: $count", "Exported rules: $count")
            } else {
                tr(
                    "Ошибка экспорта: ${result.exceptionOrNull()?.message ?: "unknown"}",
                    "Export failed: ${result.exceptionOrNull()?.message ?: "unknown"}"
                )
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val readRes = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error(tr("Не удалось открыть файл", "Could not open file"))
                    input.use { stream ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = stream.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_IMPORT_BYTES) {
                                error(tr("Файл больше 1 МБ", "File exceeds 1 MB limit"))
                            }
                            out.write(buf, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                }
            }
            if (readRes.isFailure) {
                Toast.makeText(
                    context,
                    readRes.exceptionOrNull()?.message ?: tr("Ошибка чтения файла", "Failed to read file"),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            val merge = viewModel.importAutomationRulesJson(readRes.getOrThrow())
            val msg = when {
                merge.error != null -> merge.error
                merge.skippedCount > 0 -> tr(
                    "Импортировано: ${merge.addedCount}, пропущено: ${merge.skippedCount}",
                    "Imported: ${merge.addedCount}, skipped: ${merge.skippedCount}"
                )
                else -> tr(
                    "Импортировано правил: ${merge.addedCount}",
                    "Imported rules: ${merge.addedCount}"
                )
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                diagnostics = AutomationRuntime.collectDiagnostics(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activeCount = remember(rules) { rules.count { it.enabled } }
    val needsAccessibilityHint = remember(rules, hasAccessibility) {
        rules.any { it.enabled && it.trigger.type == AutomationTriggerType.APP_OPENED } && !hasAccessibility
    }
    val needsNotificationHint = remember(rules, hasNotificationAccess) {
        rules.any { it.enabled && it.trigger.type == AutomationTriggerType.NOTIFICATION_RECEIVED } && !hasNotificationAccess
    }
    val needsBluetoothHint = remember(rules, hasBluetoothConnect) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            rules.any {
                it.enabled && (
                    it.trigger.type == AutomationTriggerType.BLUETOOTH_CONNECTED ||
                        it.trigger.type == AutomationTriggerType.BLUETOOTH_DISCONNECTED
                    )
            } && !hasBluetoothConnect
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = tr(
                "Правила из триггера, условий и действий: системные команды без токенов, UI-макросы, MCP и фоновый ИИ. Правила также можно создавать прямо в чате.",
                "Rules built from trigger, conditions, and actions: zero-token system commands, UI macros, MCP, and background AI. You can also create rules from chat."
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.label,
            lineHeight = 18.sp
        )
        Text(
            text = tr(
                "Активно: $activeCount из ${rules.size} · Вход: /auto · Переменные: {{time}}, {{battery}}, {{app}}, {{notif_text}}, {{bt_device}}",
                "Active: $activeCount of ${rules.size} · Open: /auto · Vars: {{time}}, {{battery}}, {{app}}, {{notif_text}}, {{bt_device}}"
            ),
            color = MaterialTheme.colorScheme.outline,
            fontSize = TypeScale.caption,
            lineHeight = 16.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                shape = RunnerShapes.pill,
                label = {
                    Text(
                        tr("Правила (${rules.size})", "Rules (${rules.size})"),
                        fontSize = TypeScale.caption
                    )
                }
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                shape = RunnerShapes.pill,
                label = {
                    Text(
                        tr("Журнал (${logs.size})", "Log (${logs.size})"),
                        fontSize = TypeScale.caption
                    )
                }
            )
        }

        if (selectedTab == 0) {
            if (needsAccessibilityHint) {
                PermissionWarningBanner(
                    text = tr(
                        "Для триггера «Открытие приложения» включите Спецвозможности Runner.",
                        "Enable Runner Accessibility Service for \"App opened\" triggers."
                    ),
                    actionLabel = tr("Открыть", "Open"),
                    onAction = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                    }
                )
            }
            if (needsNotificationHint) {
                PermissionWarningBanner(
                    text = tr(
                        "Для триггера «Уведомление» включите доступ к уведомлениям для Runner.",
                        "Enable Notification Access for Runner to use \"Notification\" triggers."
                    ),
                    actionLabel = tr("Включить", "Enable"),
                    onAction = { RunnerNotificationListenerService.openSettings(context) }
                )
            }
            if (needsBluetoothHint) {
                PermissionWarningBanner(
                    text = tr(
                        "Для определения имени Bluetooth-устройства выдайте разрешение Bluetooth.",
                        "Grant Bluetooth permission so rules can read connected device names."
                    ),
                    actionLabel = tr("Разрешить", "Allow"),
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    }
                )
            }

            Button(
                onClick = {
                    val started = viewModel.startAutomationBuilderSession()
                    if (started) {
                        onOpenBuilderChat()
                    } else {
                        Toast.makeText(
                            context,
                            tr("Дождитесь завершения текущего ответа агента", "Wait for the current agent response to finish"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                shape = RunnerShapes.pill,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = RunnerIcons.SmartToy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
                Text(tr("Создать с агентом", "Create with agent"))
            }

            FilledTonalButton(
                onClick = {
                    editingRule = null
                    showEditor = true
                },
                shape = RunnerShapes.pill,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = RunnerIcons.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
                Text(tr("Создать вручную", "Create manually"))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                OutlinedButton(
                    onClick = { exportLauncher.launch("runner-automations.json") },
                    enabled = rules.isNotEmpty(),
                    shape = RunnerShapes.pill,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = RunnerIcons.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Экспорт JSON", "Export JSON"),
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    shape = RunnerShapes.pill,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = RunnerIcons.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Импорт JSON", "Import JSON"),
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AutomationDiagnosticsCard(
                diagnostics = diagnostics,
                expanded = diagnosticsExpanded,
                onToggleExpanded = { diagnosticsExpanded = !diagnosticsExpanded },
                onOpenBattery = { AutomationRuntime.openBatteryOptimizationSettings(context) },
                onOpenExactAlarm = { AutomationRuntime.openExactAlarmSettings(context) },
                onOpenNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openAppNotificationSettings(context)
                    }
                },
                onOpenNotificationAccess = { RunnerNotificationListenerService.openSettings(context) },
                onOpenAccessibility = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    }
                },
                onRequestBluetooth = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                }
            )

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = tr("Шаблоны", "Templates"),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AutomationStore.TEMPLATES.forEach { tpl ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                editingRule = tpl.buildRule(
                                    UUID.randomUUID().toString(),
                                    System.currentTimeMillis()
                                )
                                showEditor = true
                            },
                            shape = RunnerShapes.pill,
                            label = {
                                Text(tr(tpl.titleRu, tpl.titleEn), fontSize = TypeScale.caption)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = RunnerIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        )
                    }
                }
            }

            if (rules.isEmpty()) {
                Surface(
                    shape = RunnerShapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.height(Spacing.sm))
                        Text(
                            text = tr("Автоматизаций пока нет", "No automations yet"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(Spacing.xs))
                        Text(
                            text = tr(
                                "Нажмите «Создать с агентом», выберите шаблон сверху или настройте правило вручную. Любое правило можно проверить кнопкой «Тест».",
                                "Tap \"Create with agent\", pick a template above, or configure a rule manually. Any rule can be checked right away with Test."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            lineHeight = 17.sp
                        )
                    }
                }
            } else {
                rules.forEach { rule ->
                    val boundToTile = rule.id == quickTileRuleId
                    AutomationRuleCard(
                        rule = rule,
                        isTesting = rule.id in testingIds,
                        isBoundToTile = boundToTile,
                        onToggle = { enabled -> viewModel.toggleAutomationRule(rule.id, enabled) },
                        onTest = {
                            viewModel.testAutomationRule(rule.id, bypassConditions = true) { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onEditWithAgent = {
                            val started = viewModel.startAutomationBuilderSession(editRuleId = rule.id)
                            if (started) {
                                onOpenBuilderChat()
                            } else {
                                Toast.makeText(
                                    context,
                                    tr("Дождитесь завершения текущего ответа агента", "Wait for the current agent response to finish"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onPinShortcut = {
                            val ok = AutomationShortcuts.pinRuleShortcut(context, rule)
                            Toast.makeText(
                                context,
                                if (ok) {
                                    tr("Запрос на ярлык отправлен лаунчеру", "Shortcut pin request sent to launcher")
                                } else {
                                    tr("Лаунчер не поддерживает закрепление ярлыков", "Launcher does not support pinned shortcuts")
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onToggleQuickTile = {
                            val nextId = if (boundToTile) null else rule.id
                            viewModel.setAutomationQuickTileRule(nextId)
                            Toast.makeText(
                                context,
                                if (nextId != null) {
                                    tr("Назначено на плитку шторки", "Bound to Quick Settings tile")
                                } else {
                                    tr("Снято с плитки шторки", "Unbound from Quick Settings tile")
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onEdit = {
                            editingRule = rule
                            showEditor = true
                        },
                        onDelete = { deleteTarget = rule }
                    )
                }
            }
        } else {
            // Вкладка «Журнал»
            if (logs.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { viewModel.clearAutomationLogs() },
                        shape = RunnerShapes.pill
                    ) {
                        Text(
                            text = tr("Очистить журнал", "Clear log"),
                            color = StatusError,
                            fontSize = TypeScale.caption
                        )
                    }
                }
                logs.forEach { log ->
                    AutomationLogCard(log = log)
                }
            } else {
                Surface(
                    shape = RunnerShapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Article,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = tr("Журнал срабатываний пуст", "Run log is empty"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(Spacing.xs))
                        Text(
                            text = tr(
                                "Здесь появятся все срабатывания, пропуски по условиям и результаты тестовых запусков.",
                                "All triggers, skipped conditions, and manual test runs will appear here."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(Spacing.xl))
    }

    if (showEditor) {
        val activeMcpTools = remember(mcpServers) { McpToolRegistry.activeTools() }
        val readyProviders = remember(providers) { providers.filter { it.isReady } }
        AutomationRuleEditorSheet(
            initial = editingRule,
            macros = macros,
            mcpToolNames = activeMcpTools.map { it.qualifiedName to "${it.server.name}: ${it.tool.name}" },
            readyProviders = readyProviders,
            onDismiss = { showEditor = false },
            onSave = { rule ->
                val error = viewModel.saveAutomationRule(rule)
                if (error != null) {
                    Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                } else {
                    showEditor = false
                    Toast.makeText(
                        context,
                        tr("Правило сохранено", "Rule saved"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RunnerShapes.extraLarge,
            title = { Text(tr("Удалить правило?", "Delete rule?")) },
            text = {
                Text(
                    tr(
                        "Правило «${target.name}» будет удалено и перестанет срабатывать.",
                        "Rule \"${target.name}\" will be deleted and will stop triggering."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteAutomationRule(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(tr("Удалить", "Delete"), color = StatusError)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationRuleCard(
    rule: AutomationRule,
    isTesting: Boolean,
    isBoundToTile: Boolean,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onEditWithAgent: () -> Unit,
    onPinShortcut: () -> Unit,
    onToggleQuickTile: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var showMoreMenu by remember { mutableStateOf(false) }

    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (rule.enabled) 1f else 0.65f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = triggerIcon(rule.trigger.type),
                    contentDescription = null,
                    tint = if (rule.enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = rule.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (AutomationPolicy.hasAiAction(rule)) {
                            AutoBadge(
                                text = "AI",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (isBoundToTile) {
                            AutoBadge(
                                text = tr("Плитка", "Tile"),
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                    Text(
                        text = formatTriggerBadge(rule.trigger),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle
                )
            }

            if (rule.conditions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    rule.conditions.forEach { cond ->
                        AutoBadge(
                            text = formatConditionShort(cond),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                rule.actions.forEachIndexed { idx, action ->
                    Text(
                        text = "${idx + 1}. ${formatActionShort(action)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (rule.totalRuns > 0 || rule.lastStatus.isNotBlank()) {
                Text(
                    text = buildString {
                        append(tr("Запусков: ${rule.totalRuns}", "Runs: ${rule.totalRuns}"))
                        if (rule.lastStatus.isNotBlank()) {
                            append(" · ").append(rule.lastStatus)
                        }
                    },
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.micro,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RunnerShapes.pill,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    onClick = onTest,
                    enabled = !isTesting
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = Spacing.md, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = RunnerIcons.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = tr("Тест", "Test"),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = TypeScale.caption,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Box {
                    IconButton(onClick = { showMoreMenu = true }) {
                        Icon(
                            imageVector = RunnerIcons.MoreVert,
                            contentDescription = tr("Ещё", "More"),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RunnerShapes.medium
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = tr("Изменить с агентом", "Edit with agent"),
                                    fontSize = TypeScale.label
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = RunnerIcons.SmartToy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onEditWithAgent()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = tr("Ярлык на рабочий стол", "Pin to home screen"),
                                    fontSize = TypeScale.label
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = RunnerIcons.PushPin,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onPinShortcut()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isBoundToTile) {
                                        tr("Убрать с плитки шторки", "Unbind Quick Settings tile")
                                    } else {
                                        tr("Назначить на плитку шторки", "Bind to Quick Settings tile")
                                    },
                                    fontSize = TypeScale.label
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = RunnerIcons.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onToggleQuickTile()
                            }
                        )
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = RunnerIcons.Edit,
                        contentDescription = tr("Редактировать", "Edit"),
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = RunnerIcons.Delete,
                        contentDescription = tr("Удалить", "Delete"),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AutomationLogCard(log: AutomationRunLog) {
    val timeFmt = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()) }
    val (statusLabel, badgeBg, badgeFg) = when (log.status) {
        AutomationRunStatus.SUCCESS -> Triple(
            tr("OK", "OK"),
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        AutomationRunStatus.SKIPPED_CONDITION -> Triple(
            tr("Условие", "Condition"),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        AutomationRunStatus.SKIPPED_COOLDOWN -> Triple(
            tr("Пауза", "Cooldown"),
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        AutomationRunStatus.SKIPPED_DAILY_LIMIT -> Triple(
            tr("Лимит", "Limit"),
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        AutomationRunStatus.ERROR -> Triple(
            tr("Ошибка", "Error"),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = log.ruleName.ifBlank { log.ruleId },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                AutoBadge(text = statusLabel, containerColor = badgeBg, contentColor = badgeFg)
            }
            Text(
                text = "${timeFmt.format(Date(log.timestampMs))} · ${log.triggerSummary}" +
                    if (log.durationMs > 0L) " · ${log.durationMs} мс" else "",
                color = MaterialTheme.colorScheme.outline,
                fontSize = TypeScale.micro
            )
            if (log.summary.isNotBlank()) {
                Text(
                    text = log.summary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun AutoBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RunnerShapes.pill,
        color = containerColor
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = TypeScale.micro,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xxs)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AutomationRuleEditorSheet(
    initial: AutomationRule?,
    macros: List<UiMacro>,
    mcpToolNames: List<Pair<String, String>>,
    readyProviders: List<Provider>,
    onDismiss: () -> Unit,
    onSave: (AutomationRule) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var cooldownText by remember(initial) {
        mutableStateOf((initial?.cooldownSeconds ?: AutomationRule.DEFAULT_COOLDOWN_SECONDS).toString())
    }
    var maxPerDayText by remember(initial) {
        mutableStateOf(initial?.maxRunsPerDay?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var trigger by remember(initial) {
        mutableStateOf(initial?.trigger ?: AutomationTrigger(type = AutomationTriggerType.SCHEDULE))
    }
    var intervalText by remember(initial) {
        mutableStateOf(
            (initial?.trigger?.intervalMinutes ?: AutomationTrigger.DEFAULT_INTERVAL_MINUTES).toString()
        )
    }
    var conditions by remember(initial) {
        mutableStateOf(initial?.conditions.orEmpty())
    }
    var actions by remember(initial) {
        mutableStateOf(
            initial?.actions?.takeIf { it.isNotEmpty() } ?: listOf(
                AutomationAction(
                    id = UUID.randomUUID().toString(),
                    type = AutomationActionType.NOTIFY,
                    title = tr("Автоматизация", "Automation"),
                    text = tr("Выполнено в {{time}} (заряд {{battery}}%)", "Executed at {{time}} (battery {{battery}}%)")
                )
            )
        )
    }
    var showAppPicker by remember { mutableStateOf(false) }
    var showBtPicker by remember { mutableStateOf(false) }
    val btPickerPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showBtPicker = true
        } else {
            Toast.makeText(
                context,
                tr("Нет разрешения на чтение Bluetooth-устройств", "Bluetooth devices permission denied"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val draft = remember(initial, name, cooldownText, maxPerDayText, trigger, conditions, actions) {
        (initial ?: AutomationRule(
            id = UUID.randomUUID().toString(),
            name = "",
            createdAt = System.currentTimeMillis()
        )).copy(
            name = name.trim(),
            trigger = trigger,
            conditions = conditions,
            actions = actions,
            cooldownSeconds = cooldownText.toIntOrNull()?.coerceIn(0, AutomationRule.MAX_COOLDOWN_SECONDS)
                ?: AutomationRule.DEFAULT_COOLDOWN_SECONDS,
            maxRunsPerDay = maxPerDayText.toIntOrNull()?.coerceAtLeast(0) ?: 0
        )
    }
    val validationError = remember(draft) { AutomationPolicy.validateRule(draft) }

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
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.lg)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(
                text = if (initial != null && initial.createdAt > 0L) {
                    tr("Редактировать правило", "Edit rule")
                } else {
                    tr("Новое правило", "New rule")
                },
                fontSize = TypeScale.title,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(tr("Название правила", "Rule name")) },
                placeholder = { Text(tr("Например: Ночной режим", "E.g., Night mode")) },
                shape = RunnerShapes.small,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                OutlinedTextField(
                    value = cooldownText,
                    onValueChange = { cooldownText = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text(tr("Пауза (сек)", "Cooldown (s)")) },
                    shape = RunnerShapes.small,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = maxPerDayText,
                    onValueChange = { maxPerDayText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text(tr("Лимит/день (0 = нет)", "Max/day (0 = none)")) },
                    shape = RunnerShapes.small,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // 1. ТРИГГЕР
            Text(
                text = tr("1. Триггер (когда запускать)", "1. Trigger (when to run)"),
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                AutomationTriggerType.entries.forEach { tType ->
                    FilterChip(
                        selected = trigger.type == tType,
                        onClick = { trigger = trigger.copy(type = tType) },
                        shape = RunnerShapes.pill,
                        label = { Text(triggerTypeLabel(tType), fontSize = TypeScale.caption) }
                    )
                }
            }

            when (trigger.type) {
                AutomationTriggerType.SCHEDULE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        OutlinedTextField(
                            value = trigger.hour.toString(),
                            onValueChange = { raw ->
                                val h = raw.filter { it.isDigit() }.take(2).toIntOrNull()
                                if (h != null) trigger = trigger.copy(hour = h.coerceIn(0, 23))
                                else if (raw.isEmpty()) trigger = trigger.copy(hour = 0)
                            },
                            label = { Text(tr("Час (0-23)", "Hour (0-23)")) },
                            shape = RunnerShapes.small,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = trigger.minute.toString(),
                            onValueChange = { raw ->
                                val m = raw.filter { it.isDigit() }.take(2).toIntOrNull()
                                if (m != null) trigger = trigger.copy(minute = m.coerceIn(0, 59))
                                else if (raw.isEmpty()) trigger = trigger.copy(minute = 0)
                            },
                            label = { Text(tr("Минута (0-59)", "Minute (0-59)")) },
                            shape = RunnerShapes.small,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = tr("Дни недели (пусто = каждый день)", "Days of week (empty = daily)"),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.caption
                    )
                    WeekdaySelectorRow(
                        selected = trigger.daysOfWeek,
                        onChange = { trigger = trigger.copy(daysOfWeek = it) }
                    )
                }

                AutomationTriggerType.PERIODIC -> {
                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() }.take(4)
                            intervalText = clean
                            val mins = clean.toIntOrNull()
                            if (mins != null) {
                                trigger = trigger.copy(
                                    intervalMinutes = mins.coerceIn(
                                        AutomationTrigger.MIN_INTERVAL_MINUTES,
                                        AutomationTrigger.MAX_INTERVAL_MINUTES
                                    )
                                )
                            }
                        },
                        label = {
                            Text(
                                tr(
                                    "Интервал в минутах (${AutomationTrigger.MIN_INTERVAL_MINUTES}-${AutomationTrigger.MAX_INTERVAL_MINUTES})",
                                    "Interval in minutes (${AutomationTrigger.MIN_INTERVAL_MINUTES}-${AutomationTrigger.MAX_INTERVAL_MINUTES})"
                                )
                            )
                        },
                        shape = RunnerShapes.small,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                    ) {
                        listOf(
                            15 to tr("15 мин", "15m"),
                            30 to tr("30 мин", "30m"),
                            60 to tr("1 ч", "1h"),
                            180 to tr("3 ч", "3h"),
                            360 to tr("6 ч", "6h")
                        ).forEach { (mins, label) ->
                            FilterChip(
                                selected = trigger.intervalMinutes == mins,
                                onClick = {
                                    intervalText = mins.toString()
                                    trigger = trigger.copy(intervalMinutes = mins)
                                },
                                shape = RunnerShapes.pill,
                                label = { Text(label, fontSize = TypeScale.caption) }
                            )
                        }
                    }
                    Text(
                        text = tr(
                            "Повторяется через планировщик Android. Минимум 15 мин, максимум 24 ч.",
                            "Repeats via Android scheduler. Minimum 15 min, maximum 24h."
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro,
                        lineHeight = 15.sp
                    )
                }

                AutomationTriggerType.BATTERY_LEVEL -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = trigger.batteryThreshold.toString(),
                            onValueChange = { raw ->
                                val pct = raw.filter { it.isDigit() }.take(3).toIntOrNull()
                                if (pct != null) trigger = trigger.copy(batteryThreshold = pct.coerceIn(1, 100))
                            },
                            label = { Text(tr("Порог (%)", "Threshold (%)")) },
                            shape = RunnerShapes.small,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = trigger.batteryDirection != "above",
                            onClick = { trigger = trigger.copy(batteryDirection = "below") },
                            shape = RunnerShapes.pill,
                            label = { Text("<= %", fontSize = TypeScale.caption) }
                        )
                        FilterChip(
                            selected = trigger.batteryDirection == "above",
                            onClick = { trigger = trigger.copy(batteryDirection = "above") },
                            shape = RunnerShapes.pill,
                            label = { Text(">= %", fontSize = TypeScale.caption) }
                        )
                    }
                }

                AutomationTriggerType.APP_OPENED -> {
                    OutlinedTextField(
                        value = trigger.packageName,
                        onValueChange = { trigger = trigger.copy(packageName = it, appLabel = "") },
                        label = { Text(tr("Пакет или название приложения", "App package or name")) },
                        placeholder = { Text("com.google.android.youtube") },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { showAppPicker = true },
                        shape = RunnerShapes.pill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(RunnerIcons.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Выбрать из установленных приложений", "Pick installed app"))
                    }
                }

                AutomationTriggerType.NOTIFICATION_RECEIVED -> {
                    OutlinedTextField(
                        value = trigger.packageName,
                        onValueChange = { trigger = trigger.copy(packageName = it, appLabel = "") },
                        label = { Text(tr("Приложение (пусто = любое)", "App package or name (empty = any)")) },
                        placeholder = { Text("org.telegram.messenger") },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { showAppPicker = true },
                        shape = RunnerShapes.pill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(RunnerIcons.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Выбрать приложение", "Pick app"))
                    }
                    OutlinedTextField(
                        value = trigger.notificationFilter,
                        onValueChange = { trigger = trigger.copy(notificationFilter = it) },
                        label = { Text(tr("Фильтр по тексту (через | для ИЛИ)", "Text filter (use | for OR)")) },
                        placeholder = { Text(tr("срочно|важно|код", "urgent|code|otp")) },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = tr(
                            "Переменные: {{notif_app}}, {{notif_title}}, {{notif_text}}. Для ИИ текст уведомления всегда изолируется в UNTRUSTED-блок (только чтение).",
                            "Vars: {{notif_app}}, {{notif_title}}, {{notif_text}}. Notification text passed to AI is always isolated in a read-only UNTRUSTED block."
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro,
                        lineHeight = 15.sp
                    )
                }

                AutomationTriggerType.BLUETOOTH_CONNECTED,
                AutomationTriggerType.BLUETOOTH_DISCONNECTED -> {
                    OutlinedTextField(
                        value = trigger.bluetoothDeviceName,
                        onValueChange = { trigger = trigger.copy(bluetoothDeviceName = it) },
                        label = { Text(tr("Имя или MAC устройства (пусто = любое)", "Device name or MAC (empty = any)")) },
                        placeholder = { Text("AirPods / Sony WH-1000XM5") },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            if (AutomationRuntime.hasBluetoothConnectPermission(context)) {
                                showBtPicker = true
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                btPickerPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                            }
                        },
                        shape = RunnerShapes.pill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(RunnerIcons.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("Выбрать из сопряжённых устройств", "Pick paired Bluetooth device"))
                    }
                    Text(
                        text = tr(
                            "В действиях доступны переменные {{bt_device}} и {{bt_address}}.",
                            "Actions can use {{bt_device}} and {{bt_address}} variables."
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro,
                        lineHeight = 15.sp
                    )
                }

                AutomationTriggerType.SCREEN_UNLOCKED -> {
                    Text(
                        text = tr(
                            "Срабатывает при разблокировке экрана устройства. Чтобы правило не запускалось слишком часто, настройте паузу выше.",
                            "Triggers when the device screen is unlocked. Configure a cooldown above to limit frequency."
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro,
                        lineHeight = 15.sp
                    )
                }

                else -> Unit
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // 2. УСЛОВИЯ
            Text(
                text = tr("2. Условия (необязательно)", "2. Conditions (optional)"),
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            conditions.forEachIndexed { idx, cond ->
                ConditionEditorCard(
                    condition = cond,
                    onChange = { updated ->
                        conditions = conditions.toMutableList().also { it[idx] = updated }
                    },
                    onRemove = {
                        conditions = conditions.toMutableList().also { it.removeAt(idx) }
                    }
                )
            }
            if (conditions.size < AutomationRule.MAX_CONDITIONS_PER_RULE) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    AutomationConditionType.entries.forEach { cType ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                conditions = conditions + AutomationCondition(type = cType)
                            },
                            shape = RunnerShapes.pill,
                            label = { Text("+ ${conditionTypeLabel(cType)}", fontSize = TypeScale.caption) }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // 3. ДЕЙСТВИЯ
            Text(
                text = tr("3. Действия (выполняются по порядку)", "3. Actions (run in sequence)"),
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            actions.forEachIndexed { idx, action ->
                ActionEditorCard(
                    index = idx,
                    action = action,
                    macros = macros,
                    mcpToolNames = mcpToolNames,
                    readyProviders = readyProviders,
                    canMoveUp = idx > 0,
                    canRemove = actions.size > 1,
                    onMoveUp = {
                        val copy = actions.toMutableList()
                        val item = copy.removeAt(idx)
                        copy.add(idx - 1, item)
                        actions = copy
                    },
                    onChange = { updated ->
                        actions = actions.toMutableList().also { it[idx] = updated }
                    },
                    onRemove = {
                        actions = actions.toMutableList().also { it.removeAt(idx) }
                    }
                )
            }
            if (actions.size < AutomationRule.MAX_ACTIONS_PER_RULE) {
                Text(
                    text = tr("Добавить действие:", "Add action:"),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    AutomationActionType.entries.forEach { aType ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                actions = actions + defaultActionFor(aType, macros, mcpToolNames)
                                if (aType == AutomationActionType.AI_PROMPT) {
                                    if ((cooldownText.toIntOrNull() ?: 0) < AutomationRule.MIN_AI_COOLDOWN_SECONDS) {
                                        cooldownText = AutomationRule.MIN_AI_COOLDOWN_SECONDS.toString()
                                    }
                                    if ((maxPerDayText.toIntOrNull() ?: 0) <= 0) {
                                        maxPerDayText = AutomationRule.DEFAULT_AI_MAX_RUNS_PER_DAY.toString()
                                    }
                                }
                            },
                            shape = RunnerShapes.pill,
                            label = { Text("+ ${actionTypeLabel(aType)}", fontSize = TypeScale.caption) }
                        )
                    }
                }
            }

            if (AutomationPolicy.hasAiAction(draft)) {
                Text(
                    text = tr(
                        "Защита ИИ: минимальная пауза ${AutomationPolicy.effectiveCooldownSeconds(draft)}с и дневной лимит ${AutomationPolicy.effectiveMaxRunsPerDay(draft)}/день.",
                        "AI safeguards: min cooldown ${AutomationPolicy.effectiveCooldownSeconds(draft)}s and daily cap ${AutomationPolicy.effectiveMaxRunsPerDay(draft)}/day."
                    ),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.micro,
                    lineHeight = 15.sp
                )
            }

            if (validationError != null) {
                Text(
                    text = validationError,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = TypeScale.caption
                )
            }

            Button(
                onClick = { onSave(draft) },
                enabled = validationError == null,
                shape = RunnerShapes.pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.xs)
            ) {
                Icon(RunnerIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Сохранить правило", "Save rule"))
            }
        }
    }

    if (showAppPicker) {
        InstalledAppPickerDialog(
            context = context,
            onDismiss = { showAppPicker = false },
            onSelect = { pkg, label ->
                trigger = trigger.copy(packageName = pkg, appLabel = label)
                showAppPicker = false
            }
        )
    }

    if (showBtPicker) {
        PairedBluetoothPickerDialog(
            context = context,
            onDismiss = { showBtPicker = false },
            onSelect = { deviceName ->
                trigger = trigger.copy(bluetoothDeviceName = deviceName)
                showBtPicker = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekdaySelectorRow(
    selected: Set<Int>,
    onChange: (Set<Int>) -> Unit
) {
    val labels = listOf(
        1 to tr("Пн", "Mo"),
        2 to tr("Вт", "Tu"),
        3 to tr("Ср", "We"),
        4 to tr("Чт", "Th"),
        5 to tr("Пт", "Fr"),
        6 to tr("Сб", "Sa"),
        7 to tr("Вс", "Su")
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        labels.forEach { (dayNum, label) ->
            val active = dayNum in selected
            FilterChip(
                selected = active,
                onClick = {
                    val next = if (active) selected - dayNum else selected + dayNum
                    onChange(next)
                },
                shape = RunnerShapes.pill,
                label = { Text(label, fontSize = TypeScale.caption) }
            )
        }
    }
}

@Composable
private fun ConditionEditorCard(
    condition: AutomationCondition,
    onChange: (AutomationCondition) -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = conditionTypeLabel(condition.type),
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                    Icon(RunnerIcons.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }

            when (condition.type) {
                AutomationConditionType.TIME_WINDOW -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        OutlinedTextField(
                            value = condition.startHour.toString(),
                            onValueChange = { v ->
                                v.filter { it.isDigit() }.take(2).toIntOrNull()?.let {
                                    onChange(condition.copy(startHour = it.coerceIn(0, 23)))
                                }
                            },
                            label = { Text(tr("От (ч)", "From h")) },
                            shape = RunnerShapes.small,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = condition.endHour.toString(),
                            onValueChange = { v ->
                                v.filter { it.isDigit() }.take(2).toIntOrNull()?.let {
                                    onChange(condition.copy(endHour = it.coerceIn(0, 23)))
                                }
                            },
                            label = { Text(tr("До (ч)", "To h")) },
                            shape = RunnerShapes.small,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                AutomationConditionType.DAYS_OF_WEEK -> {
                    WeekdaySelectorRow(
                        selected = condition.daysOfWeek,
                        onChange = { onChange(condition.copy(daysOfWeek = it)) }
                    )
                }
                AutomationConditionType.CHARGING_STATE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        FilterChip(
                            selected = condition.requireCharging,
                            onClick = { onChange(condition.copy(requireCharging = true)) },
                            shape = RunnerShapes.pill,
                            label = { Text(tr("На зарядке", "Charging"), fontSize = TypeScale.caption) }
                        )
                        FilterChip(
                            selected = !condition.requireCharging,
                            onClick = { onChange(condition.copy(requireCharging = false)) },
                            shape = RunnerShapes.pill,
                            label = { Text(tr("От батареи", "On battery"), fontSize = TypeScale.caption) }
                        )
                    }
                }
                AutomationConditionType.BATTERY_RANGE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        OutlinedTextField(
                            value = condition.minBattery?.toString().orEmpty(),
                            onValueChange = { v ->
                                val num = v.filter { it.isDigit() }.take(3).toIntOrNull()?.coerceIn(0, 100)
                                onChange(condition.copy(minBattery = num))
                            },
                            label = { Text(tr("Мин %", "Min %")) },
                            shape = RunnerShapes.small,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = condition.maxBattery?.toString().orEmpty(),
                            onValueChange = { v ->
                                val num = v.filter { it.isDigit() }.take(3).toIntOrNull()?.coerceIn(0, 100)
                                onChange(condition.copy(maxBattery = num))
                            },
                            label = { Text(tr("Макс %", "Max %")) },
                            shape = RunnerShapes.small,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                AutomationConditionType.WIFI_REQUIRED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        FilterChip(
                            selected = condition.requireWifi,
                            onClick = { onChange(condition.copy(requireWifi = true)) },
                            shape = RunnerShapes.pill,
                            label = { Text(tr("Wi-Fi включён", "Wi-Fi on"), fontSize = TypeScale.caption) }
                        )
                        FilterChip(
                            selected = !condition.requireWifi,
                            onClick = { onChange(condition.copy(requireWifi = false)) },
                            shape = RunnerShapes.pill,
                            label = { Text(tr("Без Wi-Fi", "No Wi-Fi"), fontSize = TypeScale.caption) }
                        )
                    }
                }
                AutomationConditionType.SCREEN_UNLOCKED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        FilterChip(
                            selected = condition.requireUnlocked,
                            onClick = { onChange(condition.copy(requireUnlocked = true)) },
                            shape = RunnerShapes.pill,
                            label = { Text(tr("Разблокирован", "Unlocked"), fontSize = TypeScale.caption) }
                        )
                        FilterChip(
                            selected = !condition.requireUnlocked,
                            onClick = { onChange(condition.copy(requireUnlocked = false)) },
                            shape = RunnerShapes.pill,
                            label = { Text(tr("Заблокирован", "Locked"), fontSize = TypeScale.caption) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionEditorCard(
    index: Int,
    action: AutomationAction,
    macros: List<UiMacro>,
    mcpToolNames: List<Pair<String, String>>,
    readyProviders: List<Provider>,
    canMoveUp: Boolean,
    canRemove: Boolean,
    onMoveUp: () -> Unit,
    onChange: (AutomationAction) -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${index + 1}. ${actionTypeLabel(action.type)}",
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (canMoveUp) {
                    IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
                        Icon(RunnerIcons.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
                if (canRemove) {
                    IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                        Icon(RunnerIcons.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }

            when (action.type) {
                AutomationActionType.NOTIFY -> {
                    OutlinedTextField(
                        value = action.title,
                        onValueChange = { onChange(action.copy(title = it)) },
                        label = { Text(tr("Заголовок", "Title")) },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = action.text,
                        onValueChange = { onChange(action.copy(text = it)) },
                        label = { Text(tr("Текст ({{time}}, {{battery}}, {{app}})", "Body ({{time}}, {{battery}}, {{app}})")) },
                        shape = RunnerShapes.small,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AutomationActionType.SPEAK_TTS -> {
                    OutlinedTextField(
                        value = action.text,
                        onValueChange = { onChange(action.copy(text = it)) },
                        label = { Text(tr("Фраза для озвучки", "Text to speak")) },
                        shape = RunnerShapes.small,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AutomationActionType.DEVICE_SETTING -> {
                    val settingKeys = listOf(
                        "volume_media" to tr("Медиа %", "Media %"),
                        "volume_ring" to tr("Звонок %", "Ring %"),
                        "volume_alarm" to tr("Будильник %", "Alarm %"),
                        "brightness" to tr("Яркость %", "Brightness"),
                        "dnd" to "DND",
                        "ringer_mode" to tr("Звук", "Ringer")
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                    ) {
                        settingKeys.forEach { (key, label) ->
                            FilterChip(
                                selected = action.settingKey == key,
                                onClick = {
                                    val defaultVal = when (key) {
                                        "dnd" -> "priority"
                                        "ringer_mode" -> "vibrate"
                                        else -> "50"
                                    }
                                    onChange(action.copy(settingKey = key, settingValue = defaultVal))
                                },
                                shape = RunnerShapes.pill,
                                label = { Text(label, fontSize = TypeScale.micro) }
                            )
                        }
                    }
                    when (action.settingKey) {
                        "dnd" -> {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                            ) {
                                listOf("off", "priority", "alarms", "total_silence").forEach { v ->
                                    FilterChip(
                                        selected = action.settingValue == v,
                                        onClick = { onChange(action.copy(settingValue = v)) },
                                        shape = RunnerShapes.pill,
                                        label = { Text(v, fontSize = TypeScale.micro) }
                                    )
                                }
                            }
                        }
                        "ringer_mode" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("normal", "vibrate", "silent").forEach { v ->
                                    FilterChip(
                                        selected = action.settingValue == v,
                                        onClick = { onChange(action.copy(settingValue = v)) },
                                        shape = RunnerShapes.pill,
                                        label = { Text(v, fontSize = TypeScale.micro) }
                                    )
                                }
                            }
                        }
                        else -> {
                            OutlinedTextField(
                                value = action.settingValue,
                                onValueChange = { onChange(action.copy(settingValue = it)) },
                                label = {
                                    Text(
                                        if (action.settingKey == "brightness") {
                                            tr("Значение (0-100 или auto)", "Value (0-100 or auto)")
                                        } else {
                                            tr("Процент (0-100)", "Percent (0-100)")
                                        }
                                    )
                                },
                                shape = RunnerShapes.small,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                AutomationActionType.MEDIA_CONTROL -> {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                    ) {
                        listOf("play", "pause", "toggle", "next", "previous", "stop", "mute", "unmute").forEach { m ->
                            FilterChip(
                                selected = action.mediaAction == m,
                                onClick = { onChange(action.copy(mediaAction = m)) },
                                shape = RunnerShapes.pill,
                                label = { Text(m, fontSize = TypeScale.micro) }
                            )
                        }
                    }
                }

                AutomationActionType.OPEN_APP -> {
                    OutlinedTextField(
                        value = action.appQuery,
                        onValueChange = { onChange(action.copy(appQuery = it)) },
                        label = { Text(tr("Название или пакет приложения", "App name or package")) },
                        placeholder = { Text("YouTube / com.spotify.music") },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AutomationActionType.OPEN_URL -> {
                    OutlinedTextField(
                        value = action.url,
                        onValueChange = { onChange(action.copy(url = it)) },
                        label = { Text("URL") },
                        placeholder = { Text("https://example.com") },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AutomationActionType.WAIT_DELAY -> {
                    OutlinedTextField(
                        value = action.delaySeconds.toString(),
                        onValueChange = { v ->
                            val s = v.filter { it.isDigit() }.take(3).toIntOrNull()
                            if (s != null) onChange(action.copy(delaySeconds = s.coerceIn(1, 300)))
                        },
                        label = { Text(tr("Пауза в секундах (1-300)", "Delay seconds (1-300)")) },
                        shape = RunnerShapes.small,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AutomationActionType.APPEND_FILE -> {
                    OutlinedTextField(
                        value = action.filePath,
                        onValueChange = { onChange(action.copy(filePath = it)) },
                        label = { Text(tr("Путь к файлу", "File path")) },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = action.text,
                        onValueChange = { onChange(action.copy(text = it)) },
                        label = { Text(tr("Строка для записи", "Line to append")) },
                        placeholder = { Text("{{date}} {{time}} | battery {{battery}}%") },
                        shape = RunnerShapes.small,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AutomationActionType.HTTP_REQUEST -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("GET", "POST", "PUT").forEach { m ->
                            FilterChip(
                                selected = action.httpMethod.equals(m, ignoreCase = true),
                                onClick = { onChange(action.copy(httpMethod = m)) },
                                shape = RunnerShapes.pill,
                                label = { Text(m, fontSize = TypeScale.micro) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = action.url,
                        onValueChange = { onChange(action.copy(url = it)) },
                        label = { Text("Webhook URL") },
                        placeholder = { Text("http://192.168.1.10:5678/webhook/...") },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!action.httpMethod.equals("GET", ignoreCase = true)) {
                        OutlinedTextField(
                            value = action.httpBody,
                            onValueChange = { onChange(action.copy(httpBody = it)) },
                            label = { Text(tr("JSON тело (необязательно)", "JSON body (optional)")) },
                            placeholder = { Text("""{"battery":"{{battery}}","time":"{{time}}"}""") },
                            shape = RunnerShapes.small,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                AutomationActionType.RUN_MACRO -> {
                    if (macros.isEmpty()) {
                        Text(
                            text = tr("Нет записанных UI-макросов. Сначала запишите макрос в разделе «Макросы».", "No UI macros yet. Record one in Macros first."),
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                        ) {
                            macros.forEach { m ->
                                FilterChip(
                                    selected = action.macroId == m.id,
                                    onClick = { onChange(action.copy(macroId = m.id, macroName = m.name)) },
                                    shape = RunnerShapes.pill,
                                    label = { Text(m.name, fontSize = TypeScale.micro) }
                                )
                            }
                        }
                    }
                }

                AutomationActionType.CALL_MCP_TOOL -> {
                    if (mcpToolNames.isEmpty()) {
                        Text(
                            text = tr("Нет активных MCP-инструментов. Подключите сервер в разделе «MCP-серверы» (/mcp).", "No active MCP tools. Connect a server in MCP servers (/mcp)."),
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                        ) {
                            mcpToolNames.take(16).forEach { (qualName, display) ->
                                FilterChip(
                                    selected = action.mcpToolName == qualName,
                                    onClick = { onChange(action.copy(mcpToolName = qualName)) },
                                    shape = RunnerShapes.pill,
                                    label = { Text(display, fontSize = TypeScale.micro, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = action.mcpArgsJson,
                        onValueChange = { onChange(action.copy(mcpArgsJson = it)) },
                        label = { Text(tr("JSON аргументы", "JSON arguments")) },
                        placeholder = { Text("{}") },
                        shape = RunnerShapes.small,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AutomationActionType.AI_PROMPT -> {
                    OutlinedTextField(
                        value = action.aiPrompt,
                        onValueChange = { onChange(action.copy(aiPrompt = it)) },
                        label = { Text(tr("Промпт для ИИ ({{time}}, {{date}}, {{battery}})", "AI prompt ({{time}}, {{date}}, {{battery}})")) },
                        placeholder = { Text(tr("Собери краткий план дня по календарю…", "Summarize today's calendar events…")) },
                        shape = RunnerShapes.small,
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = tr("Доставка ответа:", "Deliver result to:"),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                    ) {
                        listOf(
                            "notify_and_chat" to tr("Пуш + чат", "Push + chat"),
                            "notify" to tr("Только пуш", "Push only"),
                            "chat" to tr("В новый чат", "New chat"),
                            "speak" to tr("Озвучить", "Speak TTS")
                        ).forEach { (code, label) ->
                            FilterChip(
                                selected = action.aiDelivery == code,
                                onClick = { onChange(action.copy(aiDelivery = code)) },
                                shape = RunnerShapes.pill,
                                label = { Text(label, fontSize = TypeScale.micro) }
                            )
                        }
                    }
                    Text(
                        text = tr("Провайдер (необязательно):", "Provider (optional):"),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                    ) {
                        FilterChip(
                            selected = action.aiProviderId.isBlank(),
                            onClick = { onChange(action.copy(aiProviderId = "", aiModelId = "")) },
                            shape = RunnerShapes.pill,
                            label = { Text(tr("Активный", "Active"), fontSize = TypeScale.micro) }
                        )
                        readyProviders.forEach { p ->
                            FilterChip(
                                selected = action.aiProviderId == p.id,
                                onClick = { onChange(action.copy(aiProviderId = p.id)) },
                                shape = RunnerShapes.pill,
                                label = { Text(p.name, fontSize = TypeScale.micro, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = action.aiModelId,
                        onValueChange = { onChange(action.copy(aiModelId = it)) },
                        label = { Text(tr("Модель (пусто = модель провайдера)", "Model override (blank = provider default)")) },
                        shape = RunnerShapes.small,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Text(
                            text = tr("Инструменты чтения (календарь, файлы, веб, MCP)", "Read-only tools (calendar, files, web, MCP)"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = action.aiAllowTools,
                            onCheckedChange = { allow ->
                                onChange(action.copy(aiAllowTools = allow, aiAllowMutations = if (allow) action.aiAllowMutations else false))
                            }
                        )
                    }
                    AnimatedVisibility(
                        visible = action.aiAllowTools,
                        enter = MotionTokens.expandSectionEnter(),
                        exit = MotionTokens.expandSectionExit()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Разрешить запись (write_file, non-destructive MCP)", "Allow writes (write_file, non-destructive MCP)"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = TypeScale.caption
                                )
                                Text(
                                    text = tr("По умолчанию выкл (read-only). Удаление и shell в фоне всегда запрещены.", "Off by default (read-only). Delete and shell are always blocked in background."),
                                    color = MaterialTheme.colorScheme.outline,
                                    fontSize = TypeScale.micro
                                )
                            }
                            Switch(
                                checked = action.aiAllowMutations,
                                onCheckedChange = { onChange(action.copy(aiAllowMutations = it)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledAppPickerDialog(
    context: Context,
    onDismiss: () -> Unit,
    onSelect: (packageName: String, label: String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val installedApps = remember(context) {
        runCatching {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            resolved.mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                val label = ri.loadLabel(pm).toString().trim().ifBlank { pkg }
                pkg to label
            }.distinctBy { it.first }.sortedBy { it.second.lowercase(Locale.getDefault()) }
        }.getOrDefault(emptyList())
    }
    val filtered = remember(installedApps, query) {
        val q = query.trim()
        if (q.isEmpty()) installedApps.take(50)
        else installedApps.filter { (pkg, label) ->
            label.contains(q, ignoreCase = true) || pkg.contains(q, ignoreCase = true)
        }.take(50)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RunnerShapes.extraLarge,
        title = { Text(tr("Выбрать приложение", "Pick app")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(tr("Поиск…", "Search…")) },
                    shape = RunnerShapes.small,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                ) {
                    filtered.forEach { (pkg, label) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RunnerShapes.small)
                                .clickable { onSelect(pkg, label) }
                                .padding(vertical = 7.dp, horizontal = 6.dp)
                        ) {
                            Text(
                                text = label,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.label,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = pkg,
                                color = MaterialTheme.colorScheme.outline,
                                fontSize = TypeScale.micro,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Закрыть", "Close"))
            }
        }
    )
}

private fun defaultActionFor(
    type: AutomationActionType,
    macros: List<UiMacro>,
    mcpToolNames: List<Pair<String, String>>
): AutomationAction = when (type) {
    AutomationActionType.NOTIFY -> AutomationAction(
        id = UUID.randomUUID().toString(),
        type = type,
        title = tr("Автоматизация", "Automation"),
        text = tr("Сработало в {{time}}", "Triggered at {{time}}")
    )
    AutomationActionType.RUN_MACRO -> {
        val first = macros.firstOrNull()
        AutomationAction(
            id = UUID.randomUUID().toString(),
            type = type,
            macroId = first?.id.orEmpty(),
            macroName = first?.name.orEmpty()
        )
    }
    AutomationActionType.CALL_MCP_TOOL -> AutomationAction(
        id = UUID.randomUUID().toString(),
        type = type,
        mcpToolName = mcpToolNames.firstOrNull()?.first.orEmpty(),
        mcpArgsJson = "{}"
    )
    AutomationActionType.AI_PROMPT -> AutomationAction(
        id = UUID.randomUUID().toString(),
        type = type,
        aiPrompt = tr(
            "Сейчас {{time}} ({{date}}). Сделай короткую сводку по моему календарю на сегодня.",
            "It is {{time}} ({{date}}). Give me a brief summary of today's calendar."
        ),
        aiDelivery = "notify_and_chat",
        aiAllowTools = true,
        aiAllowMutations = false
    )
    else -> AutomationAction(id = UUID.randomUUID().toString(), type = type)
}

@Composable
private fun PermissionWarningBanner(
    text: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = RunnerIcons.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontSize = TypeScale.caption,
                lineHeight = 16.sp,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RunnerShapes.pill,
                color = MaterialTheme.colorScheme.error,
                onClick = onAction
            ) {
                Text(
                    text = actionLabel,
                    color = MaterialTheme.colorScheme.onError,
                    fontSize = TypeScale.micro,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun PairedBluetoothPickerDialog(
    context: Context,
    onDismiss: () -> Unit,
    onSelect: (deviceName: String) -> Unit
) {
    val devices = remember(context) { AutomationRuntime.listPairedBluetoothDevices(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RunnerShapes.extraLarge,
        title = { Text(tr("Сопряжённые устройства", "Paired devices")) },
        text = {
            if (devices.isEmpty()) {
                Text(
                    text = tr(
                        "Нет сопряжённых Bluetooth-устройств или Bluetooth выключен. Можно ввести имя вручную.",
                        "No paired Bluetooth devices found or Bluetooth is off. You can type a name manually."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 17.sp
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                ) {
                    devices.forEach { (name, addr) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RunnerShapes.small)
                                .clickable { onSelect(name) }
                                .padding(vertical = 8.dp, horizontal = 6.dp)
                        ) {
                            Text(
                                text = name,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.label,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (addr.isNotBlank() && addr != name) {
                                Text(
                                    text = addr,
                                    color = MaterialTheme.colorScheme.outline,
                                    fontSize = TypeScale.micro,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Закрыть", "Close"))
            }
        }
    )
}

@Composable
private fun AutomationDiagnosticsCard(
    diagnostics: AutomationDiagnosticsSnapshot,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenExactAlarm: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onRequestBluetooth: () -> Unit
) {
    val allOk = diagnostics.passedCount == diagnostics.totalCount
    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (allOk) RunnerIcons.CheckCircle else RunnerIcons.Warning,
                    contentDescription = null,
                    tint = if (allOk) StatusSuccess else StatusWarning,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Диагностика фона", "Background diagnostics"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (allOk) {
                            tr("Все системные разрешения готовы", "All background permissions ready")
                        } else {
                            tr(
                                "Готово ${diagnostics.passedCount} из ${diagnostics.totalCount} · нажмите для проверки",
                                "${diagnostics.passedCount} of ${diagnostics.totalCount} ready · tap to inspect"
                            )
                        },
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro
                    )
                }
                AutoBadge(
                    text = "${diagnostics.passedCount}/${diagnostics.totalCount}",
                    containerColor = if (allOk) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (allOk) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Icon(
                    imageVector = if (expanded) RunnerIcons.KeyboardArrowDown else RunnerIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    DiagnosticRow(
                        title = tr("Без ограничений батареи", "Unrestricted battery"),
                        subtitle = tr("Чтобы Android не останавливал фоновые правила", "Keeps background rules alive in Doze"),
                        ok = diagnostics.ignoringBatteryOptimizations,
                        actionLabel = tr("Открыть", "Open"),
                        onAction = onOpenBattery
                    )
                    DiagnosticRow(
                        title = tr("Точные будильники", "Exact alarms"),
                        subtitle = tr("Точный запуск расписаний и интервалов", "Exact timing for schedules and intervals"),
                        ok = diagnostics.canScheduleExactAlarms,
                        actionLabel = tr("Открыть", "Open"),
                        onAction = onOpenExactAlarm
                    )
                    DiagnosticRow(
                        title = tr("Показ уведомлений", "Post notifications"),
                        subtitle = tr("Для действий «Уведомление» и ответов ИИ", "Needed for Notify actions and AI alerts"),
                        ok = diagnostics.notificationsAllowed,
                        actionLabel = tr("Включить", "Enable"),
                        onAction = onOpenNotifications
                    )
                    DiagnosticRow(
                        title = tr("Доступ к уведомлениям", "Notification access"),
                        subtitle = tr("Для триггера «Уведомление»", "Needed for incoming Notification triggers"),
                        ok = diagnostics.notificationListenerEnabled,
                        actionLabel = tr("Включить", "Enable"),
                        onAction = onOpenNotificationAccess
                    )
                    DiagnosticRow(
                        title = tr("Спецвозможности", "Accessibility service"),
                        subtitle = tr("Для триггера «Приложение» и UI-макросов", "Needed for App opened triggers and UI macros"),
                        ok = diagnostics.accessibilityEnabled,
                        actionLabel = tr("Открыть", "Open"),
                        onAction = onOpenAccessibility
                    )
                    DiagnosticRow(
                        title = tr("Bluetooth-устройства", "Bluetooth devices"),
                        subtitle = tr("Для имени устройства в BT-триггерах", "Reads device names for BT triggers"),
                        ok = diagnostics.bluetoothConnectGranted,
                        actionLabel = tr("Разрешить", "Allow"),
                        onAction = onRequestBluetooth
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(
    title: String,
    subtitle: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (ok) RunnerIcons.CheckCircle else RunnerIcons.Warning,
            contentDescription = null,
            tint = if (ok) StatusSuccess else StatusWarning,
            modifier = Modifier.size(16.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.outline,
                fontSize = TypeScale.micro,
                lineHeight = 14.sp
            )
        }
        if (ok) {
            Text(
                text = "OK",
                color = StatusSuccess,
                fontSize = TypeScale.micro,
                fontWeight = FontWeight.Medium
            )
        } else {
            Surface(
                shape = RunnerShapes.pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                onClick = onAction
            ) {
                Text(
                    text = actionLabel,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = TypeScale.micro,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

private fun openAppNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

@Composable
private fun triggerIcon(type: AutomationTriggerType): ImageVector = when (type) {
    AutomationTriggerType.MANUAL -> RunnerIcons.PlayCircle
    AutomationTriggerType.SCHEDULE -> RunnerIcons.Schedule
    AutomationTriggerType.PERIODIC -> RunnerIcons.Refresh
    AutomationTriggerType.CHARGING_CONNECTED,
    AutomationTriggerType.CHARGING_DISCONNECTED,
    AutomationTriggerType.BATTERY_LEVEL -> RunnerIcons.Tune
    AutomationTriggerType.APP_OPENED -> RunnerIcons.TouchApp
    AutomationTriggerType.WIFI_CONNECTED,
    AutomationTriggerType.WIFI_DISCONNECTED -> RunnerIcons.NetworkCheck
    AutomationTriggerType.NOTIFICATION_RECEIVED -> RunnerIcons.ChatBubble
    AutomationTriggerType.BLUETOOTH_CONNECTED,
    AutomationTriggerType.BLUETOOTH_DISCONNECTED -> RunnerIcons.GraphicEq
    AutomationTriggerType.SCREEN_UNLOCKED -> RunnerIcons.Visibility
}

private fun triggerTypeLabel(type: AutomationTriggerType): String = when (type) {
    AutomationTriggerType.MANUAL -> tr("Вручную", "Manual")
    AutomationTriggerType.SCHEDULE -> tr("Расписание", "Schedule")
    AutomationTriggerType.PERIODIC -> tr("Интервал", "Periodic")
    AutomationTriggerType.CHARGING_CONNECTED -> tr("Зарядка вкл", "Charger in")
    AutomationTriggerType.CHARGING_DISCONNECTED -> tr("Зарядка выкл", "Charger out")
    AutomationTriggerType.BATTERY_LEVEL -> tr("Батарея %", "Battery %")
    AutomationTriggerType.APP_OPENED -> tr("Приложение", "App opened")
    AutomationTriggerType.WIFI_CONNECTED -> tr("Wi-Fi вкл", "Wi-Fi on")
    AutomationTriggerType.WIFI_DISCONNECTED -> tr("Wi-Fi выкл", "Wi-Fi off")
    AutomationTriggerType.NOTIFICATION_RECEIVED -> tr("Уведомление", "Notification")
    AutomationTriggerType.BLUETOOTH_CONNECTED -> tr("BT вкл", "BT connected")
    AutomationTriggerType.BLUETOOTH_DISCONNECTED -> tr("BT выкл", "BT disconnected")
    AutomationTriggerType.SCREEN_UNLOCKED -> tr("Разблокировка", "Unlock")
}

private fun conditionTypeLabel(type: AutomationConditionType): String = when (type) {
    AutomationConditionType.TIME_WINDOW -> tr("Время", "Time window")
    AutomationConditionType.DAYS_OF_WEEK -> tr("Дни недели", "Weekdays")
    AutomationConditionType.CHARGING_STATE -> tr("Зарядка", "Charging")
    AutomationConditionType.BATTERY_RANGE -> tr("Батарея %", "Battery %")
    AutomationConditionType.WIFI_REQUIRED -> "Wi-Fi"
    AutomationConditionType.SCREEN_UNLOCKED -> tr("Экран", "Screen")
}

private fun actionTypeLabel(type: AutomationActionType): String = when (type) {
    AutomationActionType.NOTIFY -> tr("Уведомление", "Notify")
    AutomationActionType.SPEAK_TTS -> tr("Озвучить", "Speak TTS")
    AutomationActionType.DEVICE_SETTING -> tr("Настройка", "Setting")
    AutomationActionType.MEDIA_CONTROL -> tr("Медиа", "Media")
    AutomationActionType.OPEN_APP -> tr("Приложение", "Open app")
    AutomationActionType.OPEN_URL -> tr("Ссылка", "Open URL")
    AutomationActionType.WAIT_DELAY -> tr("Пауза", "Delay")
    AutomationActionType.APPEND_FILE -> tr("В файл", "Append file")
    AutomationActionType.HTTP_REQUEST -> "HTTP"
    AutomationActionType.RUN_MACRO -> tr("UI-макрос", "UI macro")
    AutomationActionType.CALL_MCP_TOOL -> "MCP"
    AutomationActionType.AI_PROMPT -> tr("ИИ-агент", "AI agent")
}

private fun formatTriggerBadge(t: AutomationTrigger): String = when (t.type) {
    AutomationTriggerType.MANUAL -> tr("Ручной запуск", "Manual trigger")
    AutomationTriggerType.SCHEDULE -> {
        val time = AutomationPolicy.formatTime(t.hour, t.minute)
        val days = if (t.daysOfWeek.isEmpty()) tr("ежедневно", "daily") else formatDaysShort(t.daysOfWeek)
        tr("Расписание · $time ($days)", "Schedule · $time ($days)")
    }
    AutomationTriggerType.PERIODIC -> formatIntervalBadge(t.intervalMinutes)
    AutomationTriggerType.CHARGING_CONNECTED -> tr("Когда подключена зарядка", "When charger connected")
    AutomationTriggerType.CHARGING_DISCONNECTED -> tr("Когда отключена зарядка", "When charger disconnected")
    AutomationTriggerType.BATTERY_LEVEL -> {
        val op = if (t.batteryDirection == "above") ">=" else "<="
        tr("Когда батарея $op ${t.batteryThreshold}%", "When battery $op ${t.batteryThreshold}%")
    }
    AutomationTriggerType.APP_OPENED -> {
        val app = t.appLabel.ifBlank { t.packageName }
        tr("При открытии: $app", "When opened: $app")
    }
    AutomationTriggerType.WIFI_CONNECTED -> tr("Когда подключён Wi-Fi", "When Wi-Fi connected")
    AutomationTriggerType.WIFI_DISCONNECTED -> tr("Когда отключён Wi-Fi", "When Wi-Fi disconnected")
    AutomationTriggerType.NOTIFICATION_RECEIVED -> {
        val app = t.appLabel.ifBlank { t.packageName }.ifBlank { tr("любое приложение", "any app") }
        val flt = t.notificationFilter.takeIf { it.isNotBlank() }?.let { " · «$it»" }.orEmpty()
        tr("Уведомление: $app$flt", "Notification: $app$flt")
    }
    AutomationTriggerType.BLUETOOTH_CONNECTED -> {
        val dev = t.bluetoothDeviceName.ifBlank { tr("любое устройство", "any device") }
        tr("Bluetooth подключён: $dev", "Bluetooth connected: $dev")
    }
    AutomationTriggerType.BLUETOOTH_DISCONNECTED -> {
        val dev = t.bluetoothDeviceName.ifBlank { tr("любое устройство", "any device") }
        tr("Bluetooth отключён: $dev", "Bluetooth disconnected: $dev")
    }
    AutomationTriggerType.SCREEN_UNLOCKED -> tr("При разблокировке экрана", "When screen unlocked")
}

private fun formatIntervalBadge(intervalMinutes: Int): String {
    val clamped = intervalMinutes.coerceIn(
        AutomationTrigger.MIN_INTERVAL_MINUTES,
        AutomationTrigger.MAX_INTERVAL_MINUTES
    )
    return if (clamped % 60 == 0) {
        val hours = clamped / 60
        if (hours == 1) tr("Каждый 1 ч", "Every 1h") else tr("Каждые $hours ч", "Every ${hours}h")
    } else {
        tr("Каждые $clamped мин", "Every $clamped min")
    }
}

private fun formatConditionShort(c: AutomationCondition): String = when (c.type) {
    AutomationConditionType.TIME_WINDOW ->
        "${AutomationPolicy.formatTime(c.startHour, c.startMinute)}-${AutomationPolicy.formatTime(c.endHour, c.endMinute)}"
    AutomationConditionType.DAYS_OF_WEEK -> formatDaysShort(c.daysOfWeek)
    AutomationConditionType.CHARGING_STATE ->
        if (c.requireCharging) tr("На зарядке", "Charging") else tr("От батареи", "On battery")
    AutomationConditionType.BATTERY_RANGE -> buildString {
        append(tr("Батарея ", "Battery "))
        c.minBattery?.let { append(">=$it% ") }
        c.maxBattery?.let { append("<=$it%") }
    }.trim()
    AutomationConditionType.WIFI_REQUIRED ->
        if (c.requireWifi) tr("С Wi-Fi", "Wi-Fi on") else tr("Без Wi-Fi", "No Wi-Fi")
    AutomationConditionType.SCREEN_UNLOCKED ->
        if (c.requireUnlocked) tr("Разблокирован", "Unlocked") else tr("Заблокирован", "Locked")
}

private fun formatActionShort(a: AutomationAction): String = when (a.type) {
    AutomationActionType.NOTIFY -> "${tr("Уведомление", "Notify")}: ${a.title.ifBlank { a.text }}"
    AutomationActionType.SPEAK_TTS -> "${tr("Озвучить", "Speak")}: ${a.text.take(40)}"
    AutomationActionType.DEVICE_SETTING -> "${a.settingKey} = ${a.settingValue}"
    AutomationActionType.MEDIA_CONTROL -> "${tr("Медиа", "Media")}: ${a.mediaAction}"
    AutomationActionType.OPEN_APP -> "${tr("Открыть", "Open")}: ${a.appQuery}"
    AutomationActionType.OPEN_URL -> "${tr("Ссылка", "URL")}: ${a.url}"
    AutomationActionType.WAIT_DELAY -> tr("Пауза ${a.delaySeconds}с", "Wait ${a.delaySeconds}s")
    AutomationActionType.APPEND_FILE -> "${tr("Записать в", "Append")}: ${a.filePath}"
    AutomationActionType.HTTP_REQUEST -> "HTTP ${a.httpMethod} ${a.url}"
    AutomationActionType.RUN_MACRO -> "${tr("Макрос", "Macro")}: ${a.macroName.ifBlank { a.macroId }}"
    AutomationActionType.CALL_MCP_TOOL -> "MCP: ${a.mcpToolName}"
    AutomationActionType.AI_PROMPT -> "${tr("ИИ", "AI")} (${a.aiDelivery}): ${a.aiPrompt.take(50)}"
}

private fun formatDaysShort(days: Set<Int>): String {
    val map = mapOf(
        1 to tr("Пн", "Mo"),
        2 to tr("Вт", "Tu"),
        3 to tr("Ср", "We"),
        4 to tr("Чт", "Th"),
        5 to tr("Пт", "Fr"),
        6 to tr("Сб", "Sa"),
        7 to tr("Вс", "Su")
    )
    return days.sorted().mapNotNull { map[it] }.joinToString(",")
}
