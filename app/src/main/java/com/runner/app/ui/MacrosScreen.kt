package com.runner.app.ui

import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.MacroCompiler
import com.runner.app.data.MacroParam
import com.runner.app.data.MacroParamResolver
import com.runner.app.data.MacroStep
import com.runner.app.data.UiMacro
import com.runner.app.service.MacroRecorder
import com.runner.app.service.RunnerAccessibilityService
import com.runner.app.ui.components.LivePermissionSheet
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.StatusError
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.PluralUtils
import com.runner.app.util.tr

/**
 * Экран «Макросы» (Обучение показом / Teach by Demonstration).
 *
 * Позволяет записать сценарий руками поверх любого приложения, скомпилировать
 * его один раз с помощью ИИ в параметризованный макрос и запускать повторно
 * детерминированно без траты токенов (с self-healing через Live-агент при сбое).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MacrosScreen(
    viewModel: MainViewModel,
    onRunStarted: () -> Unit = {}
) {
    val macros by viewModel.uiMacros.collectAsState()
    val isRunning by viewModel.isRunning.collectAsState()
    val context = LocalContext.current

    var showPermissionSheet by remember { mutableStateOf(false) }
    var pendingAfterPermissions by remember { mutableStateOf<(() -> Unit)?>(null) }
    var runParamTarget by remember { mutableStateOf<UiMacro?>(null) }
    var editTarget by remember { mutableStateOf<UiMacro?>(null) }
    var deleteTarget by remember { mutableStateOf<UiMacro?>(null) }

    fun ensureLivePermissions(action: () -> Unit) {
        val hasAccessibility = RunnerAccessibilityService.isEnabled(context)
        val hasOverlay = Settings.canDrawOverlays(context)
        if (hasAccessibility && hasOverlay) {
            action()
        } else {
            pendingAfterPermissions = action
            showPermissionSheet = true
        }
    }

    fun launchMacro(macro: UiMacro, params: Map<String, String>) {
        if (isRunning) {
            Toast.makeText(
                context,
                tr("Сначала дождитесь завершения текущей задачи", "Wait for the current task to finish first"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        ensureLivePermissions {
            viewModel.runUiMacro(macro, params)
            onRunStarted()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = tr(
                "Покажите сценарий руками один раз — Runner запомнит шаги и сможет повторять их без траты токенов. Если интерфейс поменяется, Live-агент сам подхватит и починит шаг.",
                "Walk through a task once — Runner records the steps and replays them deterministically with zero tokens. If the UI changes, Live agent takes over to self-heal."
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.label,
            lineHeight = 19.sp
        )
        Text(
            text = tr(
                "Запуск из чата: /macro имя [параметры] · Запись: /macro record",
                "Run from chat: /macro name [args] · Record: /macro record"
            ),
            color = MaterialTheme.colorScheme.outline,
            fontSize = TypeScale.caption,
            lineHeight = 16.sp
        )

        Button(
            onClick = {
                ensureLivePermissions {
                    MacroRecorder.startRecording(context, goHome = true)
                }
            },
            shape = RunnerShapes.pill,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onPrimary)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(tr("Записать макрос", "Record macro"))
        }

        if (macros.isEmpty()) {
            Surface(
                shape = RunnerShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = tr("Макросов пока нет", "No macros yet"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tr(
                            "Нажмите «Записать макрос», откройте нужное приложение и пройдите действия как обычно. Когда закончите, нажмите «Стоп» на плавающей плашке (или кнопку громкости).",
                            "Tap \"Record macro\", open your target app, and perform the steps normally. Tap Stop on the floating pill (or press Volume) when finished."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 17.sp
                    )
                }
            }
        } else {
            macros.forEach { macro ->
                MacroCard(
                    macro = macro,
                    onRun = {
                        if (macro.params.isNotEmpty()) {
                            runParamTarget = macro
                        } else {
                            launchMacro(macro, emptyMap())
                        }
                    },
                    onEdit = { editTarget = macro },
                    onDelete = { deleteTarget = macro }
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showPermissionSheet) {
        LivePermissionSheet(
            onDismiss = {
                showPermissionSheet = false
                pendingAfterPermissions = null
            },
            onAllGranted = {
                showPermissionSheet = false
                val next = pendingAfterPermissions
                pendingAfterPermissions = null
                next?.invoke()
            }
        )
    }

    val paramMacro = runParamTarget
    if (paramMacro != null) {
        RunMacroParamsSheet(
            macro = paramMacro,
            onDismiss = { runParamTarget = null },
            onRun = { values ->
                runParamTarget = null
                launchMacro(paramMacro, values)
            }
        )
    }

    val editingMacro = editTarget
    if (editingMacro != null) {
        MacroEditorSheet(
            initial = editingMacro,
            existingSlugs = macros.filter { it.id != editingMacro.id }.map { it.commandName }.toSet(),
            onDismiss = { editTarget = null },
            onSave = { updated ->
                viewModel.saveUiMacro(updated)
                editTarget = null
                Toast.makeText(
                    context,
                    tr("Макрос сохранён", "Macro saved"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    val toDelete = deleteTarget
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(tr("Удалить макрос?", "Delete macro?")) },
            text = {
                Text(
                    tr(
                        "Макрос «${toDelete.name}» (/macro ${toDelete.commandName}) будет удалён.",
                        "Macro \"${toDelete.name}\" (/macro ${toDelete.commandName}) will be deleted."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteUiMacro(toDelete.id)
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
private fun MacroCard(
    macro: UiMacro,
    onRun: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = macro.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "/macro ${macro.commandName} · ${PluralUtils.steps(macro.steps.size)}" +
                            if (macro.runCount > 0) {
                                tr(" · запусков: ${macro.runCount}", " · runs: ${macro.runCount}")
                            } else {
                                ""
                            },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    onClick = onRun,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = RunnerIcons.PlayArrow,
                            contentDescription = tr("Запустить", "Run"),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = RunnerIcons.Edit,
                        contentDescription = tr("Изменить", "Edit"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = RunnerIcons.Delete,
                        contentDescription = tr("Удалить", "Delete"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (macro.description.isNotBlank()) {
                Text(
                    text = macro.description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (macro.params.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    macro.params.forEach { param ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "{${param.key}}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.micro,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Шторка, открывающаяся автоматически сразу после завершения записи демонстрации:
 * позволяет удалить случайные шаги, опционально описать цель, скомпилировать
 * макрос с ИИ (один раз) или мгновенно сохранить детерминированно без токенов.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacroReviewAndCompileSheet(
    rawSteps: List<MacroStep>,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onSaved: (UiMacro) -> Unit
) {
    val context = LocalContext.current
    val existingMacros by viewModel.uiMacros.collectAsState()
    val providers by viewModel.providers.collectAsState()
    val hasApiKey = providers.any { it.apiKey.isNotBlank() }

    var steps by remember(rawSteps) { mutableStateOf(rawSteps) }
    var userHint by remember { mutableStateOf("") }
    var isCompiling by remember { mutableStateOf(false) }
    var compiledDraft by remember { mutableStateOf<UiMacro?>(null) }
    var usedAiNotice by remember { mutableStateOf<String?>(null) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { if (!isCompiling) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        val draft = compiledDraft
        if (draft == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = tr(
                        "Запись завершена · ${PluralUtils.steps(steps.size)}",
                        "Recording finished · ${PluralUtils.steps(steps.size)}"
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                OutlinedTextField(
                    value = userHint,
                    onValueChange = { userHint = it },
                    label = {
                        Text(
                            tr(
                                "Название или цель (необязательно)",
                                "Title or goal (optional)"
                            )
                        )
                    },
                    placeholder = {
                        Text(
                            tr(
                                "Например: написать сообщение контакту в Telegram",
                                "e.g. Send a message to a Telegram contact"
                            )
                        )
                    },
                    singleLine = true,
                    enabled = !isCompiling,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RunnerShapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        steps.forEachIndexed { idx, step ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}. ${step.displaySummary()}",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.caption,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (steps.size > 1 && !isCompiling) {
                                    IconButton(
                                        onClick = {
                                            steps = steps.filterIndexed { i, _ -> i != idx }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = RunnerIcons.Close,
                                            contentDescription = tr("Удалить шаг", "Remove step"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isCompiling) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = tr(
                                "Модель выделяет параметры и собирает макрос…",
                                "Compiling steps into a parameterized macro…"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                } else {
                    if (hasApiKey) {
                        Button(
                            onClick = {
                                isCompiling = true
                                viewModel.compileRecordedMacro(
                                    rawSteps = steps,
                                    userHint = userHint
                                ) { macro, compiledByAi ->
                                    isCompiling = false
                                    compiledDraft = macro
                                    usedAiNotice = if (compiledByAi) {
                                        tr(
                                            "Скомпилировано с ИИ — проверьте название и параметры",
                                            "Compiled with AI — review name and parameters"
                                        )
                                    } else {
                                        tr(
                                            "Собрано локально (модель не ответила)",
                                            "Built locally (model unavailable)"
                                        )
                                    }
                                }
                            },
                            enabled = steps.isNotEmpty(),
                            shape = RunnerShapes.pill,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("Скомпилировать с ИИ", "Compile with AI"))
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val existingSlugs = existingMacros.map { it.commandName }.toSet()
                            val local = MacroCompiler.buildDeterministicFallback(
                                rawSteps = steps,
                                userHint = userHint,
                                existingSlugs = existingSlugs
                            )
                            compiledDraft = local
                            usedAiNotice = tr(
                                "Собрано локально без расхода токенов",
                                "Built locally with 0 tokens"
                            )
                        },
                        enabled = steps.isNotEmpty(),
                        shape = RunnerShapes.pill,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (hasApiKey) {
                                tr("Сохранить без ИИ", "Save without AI")
                            } else {
                                tr("Продолжить и сохранить", "Continue and save")
                            }
                        )
                    }

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(tr("Отменить запись", "Discard recording"))
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        } else {
            // Экран финального подтверждения имени, команды и параметров перед сохранением
            var name by remember(draft) { mutableStateOf(draft.name) }
            var slug by remember(draft) { mutableStateOf(draft.commandName) }
            var description by remember(draft) { mutableStateOf(draft.description) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Сохранить макрос", "Save macro"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                usedAiNotice?.let { notice ->
                    Text(
                        text = notice,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Название", "Name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = slug,
                    onValueChange = { slug = it },
                    label = { Text(tr("Команда (/macro ...)", "Command (/macro ...)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(tr("Описание", "Description")) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                if (draft.params.isNotEmpty()) {
                    Text(
                        text = tr(
                            "Параметры: ${draft.params.joinToString(", ") { "{${it.key}}" }}",
                            "Parameters: ${draft.params.joinToString(", ") { "{${it.key}}" }}"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Surface(
                    shape = RunnerShapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        draft.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. ${step.displaySummary()}",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.caption
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { compiledDraft = null },
                        shape = RunnerShapes.pill,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("Назад", "Back"))
                    }
                    Button(
                        onClick = {
                            val cleanName = name.trim().ifBlank { draft.name }
                            val saved = viewModel.saveUiMacro(
                                draft.copy(
                                    name = cleanName,
                                    commandName = MacroParamResolver.sanitizeSlug(slug.ifBlank { cleanName }),
                                    description = description.trim()
                                )
                            )
                            Toast.makeText(
                                context,
                                tr("Сохранён макрос /macro ${saved.commandName}", "Saved /macro ${saved.commandName}"),
                                Toast.LENGTH_SHORT
                            ).show()
                            onSaved(saved)
                        },
                        shape = RunnerShapes.pill,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("Сохранить", "Save"))
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunMacroParamsSheet(
    macro: UiMacro,
    onDismiss: () -> Unit,
    onRun: (Map<String, String>) -> Unit
) {
    val values = remember(macro.id) {
        mutableStateMapOf<String, String>().apply {
            macro.params.forEach { put(it.key, it.defaultValue) }
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = macro.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (macro.description.isNotBlank()) {
                Text(
                    text = macro.description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }

            macro.params.forEach { param ->
                OutlinedTextField(
                    value = values[param.key].orEmpty(),
                    onValueChange = { values[param.key] = it },
                    label = { Text(param.label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = { onRun(values.toMap()) },
                shape = RunnerShapes.pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Icon(
                    imageVector = RunnerIcons.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Запустить макрос", "Run macro"))
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MacroEditorSheet(
    initial: UiMacro,
    existingSlugs: Set<String>,
    onDismiss: () -> Unit,
    onSave: (UiMacro) -> Unit
) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var slug by remember(initial.id) { mutableStateOf(initial.commandName) }
    var description by remember(initial.id) { mutableStateOf(initial.description) }
    var steps by remember(initial.id) { mutableStateOf(initial.steps) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = tr("Редактировать макрос", "Edit macro"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(tr("Название", "Name")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = slug,
                onValueChange = { slug = it },
                label = { Text(tr("Команда (/macro ...)", "Command (/macro ...)")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(tr("Описание", "Description")) },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = tr("Шаги (${steps.size})", "Steps (${steps.size})"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.Medium
            )

            Surface(
                shape = RunnerShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    steps.forEachIndexed { idx, step ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${step.displaySummary()}",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.caption,
                                modifier = Modifier.weight(1f)
                            )
                            if (steps.size > 1) {
                                IconButton(
                                    onClick = { steps = steps.filterIndexed { i, _ -> i != idx } },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = RunnerIcons.Close,
                                        contentDescription = tr("Удалить шаг", "Remove step"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RunnerShapes.pill,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(tr("Отмена", "Cancel"))
                }
                Button(
                    onClick = {
                        val cleanName = name.trim().ifBlank { initial.name }
                        val usedKeys = MacroParamResolver.extractPlaceholders(steps).toSet()
                        val filteredParams: List<MacroParam> = initial.params.filter { it.key in usedKeys }
                        onSave(
                            initial.copy(
                                name = cleanName,
                                commandName = MacroParamResolver.uniqueSlug(slug.ifBlank { cleanName }, existingSlugs),
                                description = description.trim(),
                                params = filteredParams,
                                steps = steps
                            )
                        )
                    },
                    enabled = steps.isNotEmpty(),
                    shape = RunnerShapes.pill,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(tr("Сохранить", "Save"))
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
