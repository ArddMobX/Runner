package com.runner.app.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.McpProtocol
import com.runner.app.data.McpServerConfig
import com.runner.app.data.McpServerStore
import com.runner.app.data.McpToolInfo
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.Spacing
import com.runner.app.ui.theme.StatusError
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.tr
import java.util.UUID

/**
 * Экран управления MCP-серверами (Model Context Protocol).
 *
 * Позволяет подключать удалённые и локальные (LAN/Termux) MCP-серверы поверх
 * Streamable HTTP и HTTP+SSE, просматривать их инструменты, обновлять схемы
 * и настраивать подтверждение вызовов.
 */
@Composable
fun McpScreen(viewModel: MainViewModel) {
    val servers by viewModel.mcpServers.collectAsState()
    val syncingIds by viewModel.mcpSyncingIds.collectAsState()
    val context = LocalContext.current

    var showEditor by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<McpServerConfig?>(null) }
    var editingHint by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<McpServerConfig?>(null) }

    val activeServerCount = remember(servers) { servers.count { it.enabled && it.tools.isNotEmpty() } }
    val activeToolCount = remember(servers) {
        servers.filter { it.enabled }.sumOf { it.tools.size }.coerceAtMost(McpProtocol.MAX_TOTAL_ACTIVE_TOOLS)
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
                "Подключение внешних инструментов по протоколу MCP (Streamable HTTP и SSE): документация, умный дом, n8n, локальные серверы.",
                "Connect external tools over MCP (Streamable HTTP and SSE): docs, smart home, n8n, or local servers."
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.label,
            lineHeight = 18.sp
        )
        Text(
            text = tr(
                "Активно серверов: $activeServerCount из ${servers.size} · Инструментов в чате: $activeToolCount/${McpProtocol.MAX_TOTAL_ACTIVE_TOOLS} · Вход: /mcp",
                "Active servers: $activeServerCount of ${servers.size} · Tools in chat: $activeToolCount/${McpProtocol.MAX_TOTAL_ACTIVE_TOOLS} · Open: /mcp"
            ),
            color = MaterialTheme.colorScheme.outline,
            fontSize = TypeScale.caption,
            lineHeight = 16.sp
        )

        Button(
            onClick = {
                editingServer = null
                editingHint = ""
                showEditor = true
            },
            shape = RunnerShapes.pill,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.xs)
        ) {
            Icon(
                imageVector = RunnerIcons.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(Spacing.sm))
            Text(tr("Добавить MCP-сервер", "Add MCP server"))
        }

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
                McpServerStore.TEMPLATES.forEach { template ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            editingServer = McpServerConfig(
                                id = UUID.randomUUID().toString(),
                                name = template.name,
                                url = template.url,
                                enabled = true,
                                requireConfirmation = template.defaultRequireConfirmation
                            )
                            editingHint = tr(template.descriptionRu, template.descriptionEn)
                            showEditor = true
                        },
                        shape = RunnerShapes.pill,
                        label = {
                            Text(template.name, fontSize = TypeScale.caption)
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

        if (servers.isEmpty()) {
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
                        imageVector = RunnerIcons.Functions,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.height(Spacing.sm))
                    Text(
                        text = tr("MCP-серверы пока не добавлены", "No MCP servers yet"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(Spacing.xs))
                    Text(
                        text = tr(
                            "Можно начать с шаблона «Context7 Docs» сверху (публичный, без ключа) или добавить свой сервер: Home Assistant, n8n или локальный в Termux.",
                            "Start with the \"Context7 Docs\" template above (public, no key needed) or add your own server such as Home Assistant, n8n, or local Termux."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 17.sp
                    )
                }
            }
        } else {
            servers.forEach { server ->
                McpServerCard(
                    server = server,
                    isSyncing = server.id in syncingIds,
                    onToggle = { enabled -> viewModel.toggleMcpServer(server.id, enabled) },
                    onSync = {
                        viewModel.syncMcpServer(server.id) { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onEdit = {
                        editingServer = server
                        editingHint = ""
                        showEditor = true
                    },
                    onDelete = { deleteTarget = server }
                )
            }
        }

        Spacer(modifier = Modifier.height(Spacing.xl))
    }

    if (showEditor) {
        McpServerEditorSheet(
            initial = editingServer,
            templateHint = editingHint,
            onDismiss = { showEditor = false },
            onSave = { config, syncNow ->
                showEditor = false
                viewModel.saveMcpServer(config, syncAfter = syncNow) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                if (!syncNow) {
                    Toast.makeText(
                        context,
                        tr("Сервер сохранён", "Server saved"),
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
            title = { Text(tr("Удалить MCP-сервер?", "Delete MCP server?")) },
            text = {
                Text(
                    tr(
                        "Сервер «${target.name}» и его сохранённый токен будут удалены.",
                        "Server \"${target.name}\" and its saved token will be removed."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteMcpServer(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(
                        text = tr("Удалить", "Delete"),
                        color = StatusError
                    )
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

@Composable
private fun McpServerCard(
    server: McpServerConfig,
    isSyncing: Boolean,
    onToggle: (Boolean) -> Unit,
    onSync: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember(server.id) { mutableStateOf(false) }

    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.5.dp,
            if (server.lastError.isNotBlank()) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (server.enabled) 1f else 0.65f)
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
                    imageVector = if (server.isLocalEndpoint) RunnerIcons.Terminal else RunnerIcons.Public,
                    contentDescription = null,
                    tint = if (server.enabled) {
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
                            text = server.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (server.isLocalEndpoint) {
                            McpPillBadge(
                                text = "LAN",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Text(
                        text = server.url,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = server.enabled,
                    onCheckedChange = onToggle
                )
            }

            // Статус синхронизации / ошибки / кол-ва инструментов
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    isSyncing -> {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = tr("Подключаюсь и загружаю инструменты…", "Connecting & listing tools…"),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = TypeScale.caption
                        )
                    }
                    server.lastError.isNotBlank() -> {
                        Icon(
                            imageVector = RunnerIcons.Error,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = server.lastError,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = TypeScale.caption,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    server.tools.isNotEmpty() -> {
                        Icon(
                            imageVector = RunnerIcons.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = tr("Инструментов: ${server.tools.size}", "Tools: ${server.tools.size}"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                        McpPillBadge(
                            text = if (server.requireConfirmation) {
                                tr("Подтверждение", "Confirm")
                            } else {
                                tr("Автовызов", "Auto-run")
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (server.authToken.isNotBlank()) {
                            Icon(
                                imageVector = RunnerIcons.Key,
                                contentDescription = tr("С токеном", "Authenticated"),
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    else -> {
                        Icon(
                            imageVector = RunnerIcons.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = tr("Нажмите «Обновить», чтобы загрузить инструменты", "Tap Refresh to sync tools"),
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption
                        )
                    }
                }
            }

            // Панель действий карточки
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (server.tools.isNotEmpty()) {
                    TextButton(
                        onClick = { expanded = !expanded },
                        shape = RunnerShapes.pill
                    ) {
                        Icon(
                            imageVector = if (expanded) {
                                RunnerIcons.KeyboardArrowDown
                            } else {
                                RunnerIcons.KeyboardArrowRight
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(Spacing.xs))
                        Text(
                            text = if (expanded) {
                                tr("Скрыть инструменты", "Hide tools")
                            } else {
                                tr("Показать инструменты (${server.tools.size})", "Show tools (${server.tools.size})")
                            },
                            fontSize = TypeScale.caption
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onSync,
                    enabled = !isSyncing
                ) {
                    Icon(
                        imageVector = RunnerIcons.Refresh,
                        contentDescription = tr("Обновить список инструментов", "Refresh tools"),
                        modifier = Modifier.size(19.dp)
                    )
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

            AnimatedVisibility(
                visible = expanded && server.tools.isNotEmpty(),
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
                    server.tools.forEach { tool ->
                        McpToolItemRow(server = server, tool = tool)
                    }
                }
            }
        }
    }
}

@Composable
private fun McpToolItemRow(
    server: McpServerConfig,
    tool: McpToolInfo
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = tool.name,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            when {
                tool.annotations.destructiveHint -> McpPillBadge(
                    text = tr("опасный", "destructive"),
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
                tool.annotations.readOnlyHint -> McpPillBadge(
                    text = tr("чтение", "read-only"),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                McpProtocol.requiresConfirmation(server, tool) -> McpPillBadge(
                    text = tr("запрос", "confirm"),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (tool.description.isNotBlank()) {
            Text(
                text = tool.description,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.micro,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun McpPillBadge(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun McpServerEditorSheet(
    initial: McpServerConfig?,
    templateHint: String,
    onDismiss: () -> Unit,
    onSave: (McpServerConfig, syncNow: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember(initial) { mutableStateOf(initial?.url.orEmpty()) }
    var authToken by remember(initial) { mutableStateOf(initial?.authToken.orEmpty()) }
    var customHeaders by remember(initial) { mutableStateOf(initial?.customHeaders.orEmpty()) }
    var requireConfirmation by remember(initial) {
        mutableStateOf(initial?.requireConfirmation ?: true)
    }
    var showToken by remember { mutableStateOf(false) }

    val canSave = url.trim().isNotEmpty()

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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (initial != null && initial.lastSyncedAt > 0L) {
                    tr("Настройка MCP-сервера", "Edit MCP server")
                } else {
                    tr("Новый MCP-сервер", "New MCP server")
                },
                fontSize = TypeScale.title,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (templateHint.isNotBlank()) {
                Text(
                    text = templateHint,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(tr("Название", "Name")) },
                placeholder = { Text("Context7 Docs / Home Assistant") },
                shape = RunnerShapes.small,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(tr("URL сервера (HTTP или SSE)", "Server URL (HTTP or SSE)")) },
                placeholder = { Text("https://mcp.context7.com/mcp") },
                shape = RunnerShapes.small,
                supportingText = {
                    Text(
                        tr(
                            "Поддерживаются Streamable HTTP (/mcp) и legacy SSE (/sse), включая локальные IP в Wi-Fi и 127.0.0.1.",
                            "Supports Streamable HTTP (/mcp) and legacy SSE (/sse), including LAN IPs and 127.0.0.1."
                        ),
                        fontSize = TypeScale.micro
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = authToken,
                onValueChange = { authToken = it },
                label = { Text(tr("Токен авторизации (необязательно)", "Auth token (optional)")) },
                placeholder = { Text("Bearer token / API key") },
                shape = RunnerShapes.small,
                visualTransformation = if (showToken) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { showToken = !showToken }) {
                        Icon(
                            imageVector = if (showToken) {
                                RunnerIcons.VisibilityOff
                            } else {
                                RunnerIcons.Visibility
                            },
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                },
                supportingText = {
                    Text(
                        tr(
                            "Отправляется как Authorization: Bearer <токен> и хранится в Android Keystore.",
                            "Sent as Authorization: Bearer <token> and stored encrypted in Android Keystore."
                        ),
                        fontSize = TypeScale.micro
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = customHeaders,
                onValueChange = { customHeaders = it },
                label = { Text(tr("Доп. заголовки (необязательно)", "Extra headers (optional)")) },
                placeholder = { Text("X-Api-Key: ...") },
                shape = RunnerShapes.small,
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Спрашивать подтверждение", "Ask before calling tools"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tr(
                            "Инструменты read-only выполняются сразу, destructive всегда требуют подтверждения.",
                            "Read-only tools run immediately; destructive tools always ask for approval."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 15.sp
                    )
                }
                Switch(
                    checked = requireConfirmation,
                    onCheckedChange = { requireConfirmation = it }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                OutlinedButton(
                    onClick = {
                        val config = buildConfig(initial, name, url, authToken, customHeaders, requireConfirmation)
                        onSave(config, false)
                    },
                    enabled = canSave,
                    shape = RunnerShapes.pill,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(tr("Сохранить", "Save"))
                }
                Button(
                    onClick = {
                        val config = buildConfig(initial, name, url, authToken, customHeaders, requireConfirmation)
                        onSave(config, true)
                    },
                    enabled = canSave,
                    shape = RunnerShapes.pill,
                    modifier = Modifier.weight(1.3f)
                ) {
                    Icon(
                        imageVector = RunnerIcons.NetworkCheck,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Сохранить и проверить", "Save & connect"))
                }
            }
        }
    }
}

private fun buildConfig(
    initial: McpServerConfig?,
    name: String,
    url: String,
    authToken: String,
    customHeaders: String,
    requireConfirmation: Boolean
): McpServerConfig = (initial ?: McpServerConfig(
    id = UUID.randomUUID().toString(),
    name = "",
    url = ""
)).copy(
    name = name.trim(),
    url = url.trim(),
    authToken = authToken.trim(),
    customHeaders = customHeaders.trim(),
    requireConfirmation = requireConfirmation
)
