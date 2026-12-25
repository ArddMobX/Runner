package com.runner.app.ui

import android.widget.Toast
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.MemoryCategory
import com.runner.app.data.UserMemoryPolicy
import com.runner.app.data.db.UserMemoryEntity
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.tr
import kotlinx.coroutines.launch

/**
 * Экран управления долговременной памятью о пользователе.
 *
 * Позволяет просматривать, искать, добавлять, редактировать, временно
 * отключать и удалять факты, которые автоматически подставляются в системный
 * промпт новых и текущих диалогов (с жёстким лимитом по размеру).
 */
@Composable
fun MemoryScreen(viewModel: MainViewModel) {
    val memories by viewModel.userMemories.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<MemoryCategory?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<UserMemoryEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<UserMemoryEntity?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    val profileTitles = remember(settings.instructionProfiles) {
        settings.instructionProfiles.associate { it.id to it.title }
    }
    val activeProfileId = settings.activeInstructionProfileId
    val activeProfileTitle = profileTitles[activeProfileId]
        ?: tr("Текущий профиль", "Current profile")

    val activeCount = remember(memories, activeProfileId) {
        memories.count { it.enabled && (it.profileId.isEmpty() || it.profileId == activeProfileId) }
    }

    val filtered = remember(memories, searchQuery, selectedCategory) {
        val q = searchQuery.trim()
        memories.filter { item ->
            val catOk = selectedCategory == null ||
                MemoryCategory.fromCode(item.category) == selectedCategory
            val queryOk = q.isEmpty() ||
                item.content.contains(q, ignoreCase = true) ||
                item.category.contains(q, ignoreCase = true) ||
                MemoryCategory.fromCode(item.category).label.contains(q, ignoreCase = true)
            catOk && queryOk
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
                "Факты, предпочтения и пути к папкам, которые агент помнит между чатами.",
                "Facts, preferences, and folder paths the agent remembers across chats."
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.label,
            lineHeight = 18.sp
        )
        Text(
            text = tr(
                "Активных для профиля «$activeProfileTitle»: $activeCount (всего ${memories.size}/${UserMemoryPolicy.MAX_STORED_ITEMS}). " +
                    "В промпт попадает до ${UserMemoryPolicy.MAX_PROMPT_ITEMS} свежих фактов; можно быстро добавить через /memory.",
                "Active for \"$activeProfileTitle\": $activeCount (total ${memories.size}/${UserMemoryPolicy.MAX_STORED_ITEMS}). " +
                    "Up to ${UserMemoryPolicy.MAX_PROMPT_ITEMS} recent facts enter the prompt; quick-add with /memory."
            ),
            color = MaterialTheme.colorScheme.outline,
            fontSize = TypeScale.caption,
            lineHeight = 16.sp
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    editing = null
                    showEditor = true
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = RunnerIcons.Add,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(tr("Добавить факт", "Add fact"))
            }

            if (memories.isNotEmpty()) {
                TextButton(onClick = { showClearAllConfirm = true }) {
                    Text(
                        text = tr("Очистить", "Clear all"),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (memories.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(tr("Поиск по памяти…", "Search memory…")) },
                leadingIcon = {
                    Icon(
                        imageVector = RunnerIcons.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = RunnerIcons.Close,
                                contentDescription = tr("Очистить поиск", "Clear search"),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text(tr("Все", "All"), fontSize = TypeScale.caption) }
                )
                MemoryCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            selectedCategory = if (selectedCategory == category) null else category
                        },
                        label = { Text(category.label, fontSize = TypeScale.caption) }
                    )
                }
            }
        }

        if (memories.isEmpty()) {
            Surface(
                shape = RunnerShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    0.7.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = RunnerIcons.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = tr("Память пока пуста", "No saved facts yet"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tr(
                            "Например: «Бэкапы храню в Documents/Backup» или «Отвечай кратко и по делу». " +
                                "Агент может запоминать факты сам, когда ты просишь его об этом.",
                            "For example: \"Keep backups in Documents/Backup\" or \"Reply concisely\". " +
                                "The agent can also save facts automatically when you ask."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 16.sp
                    )
                }
            }
        } else if (filtered.isEmpty()) {
            Surface(
                shape = RunnerShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    0.7.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = tr("По фильтру ничего не найдено", "No facts match the current filter"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            filtered.forEach { item ->
                val scopeLabel = if (item.profileId.isEmpty()) {
                    tr("Все профили", "All profiles")
                } else {
                    profileTitles[item.profileId] ?: tr("Профиль", "Profile")
                }
                MemoryFactCard(
                    item = item,
                    scopeLabel = scopeLabel,
                    onToggle = { enabled -> viewModel.setUserMemoryEnabled(item.id, enabled) },
                    onEdit = {
                        editing = item
                        showEditor = true
                    },
                    onDelete = { deleteTarget = item }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showEditor) {
        MemoryEditorSheet(
            item = editing,
            activeProfileId = activeProfileId,
            activeProfileTitle = activeProfileTitle,
            profileTitles = profileTitles,
            onDismiss = {
                showEditor = false
                editing = null
            },
            onSave = { content, category, profileId ->
                viewModel.saveUserMemory(
                    content = content,
                    category = category,
                    profileId = profileId,
                    existingId = editing?.id,
                    showBanner = false
                )
            },
            onSaved = {
                showEditor = false
                editing = null
                Toast.makeText(
                    context,
                    tr("Факт сохранён", "Fact saved"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(tr("Удалить факт?", "Delete fact?")) },
            text = {
                Text(
                    text = target.content,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteUserMemory(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text(tr("Удалить", "Delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = { Text(tr("Очистить всю память?", "Clear all memory?")) },
            text = {
                Text(
                    tr(
                        "Будут удалены все сохранённые факты (${memories.size}). История чатов не изменится.",
                        "All saved facts (${memories.size}) will be permanently removed. Chat history won't be affected."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllUserMemories()
                        showClearAllConfirm = false
                        Toast.makeText(
                            context,
                            tr("Память очищена", "Memory cleared"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(tr("Очистить", "Clear"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

@Composable
private fun MemoryFactCard(
    item: UserMemoryEntity,
    scopeLabel: String,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val category = MemoryCategory.fromCode(item.category)
    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.7.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.enabled) 1f else 0.62f)
    ) {
        Column(
            modifier = Modifier.padding(start = 13.dp, end = 8.dp, top = 10.dp, bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = item.content,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    lineHeight = 20.sp,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp, end = 8.dp)
                )
                Switch(
                    checked = item.enabled,
                    onCheckedChange = onToggle
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MemoryBadgePill(
                    text = category.label,
                    highlighted = true
                )
                Spacer(modifier = Modifier.width(6.dp))
                MemoryBadgePill(
                    text = scopeLabel,
                    highlighted = false
                )
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = RunnerIcons.Edit,
                        contentDescription = tr("Изменить", "Edit"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = RunnerIcons.Delete,
                        contentDescription = tr("Удалить", "Delete"),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MemoryBadgePill(
    text: String,
    highlighted: Boolean
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Text(
            text = text,
            color = if (highlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryEditorSheet(
    item: UserMemoryEntity?,
    activeProfileId: String,
    activeProfileTitle: String,
    profileTitles: Map<String, String>,
    onDismiss: () -> Unit,
    onSave: suspend (content: String, category: MemoryCategory, profileId: String) -> String?,
    onSaved: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var content by remember(item?.id) { mutableStateOf(item?.content.orEmpty()) }
    var category by remember(item?.id) {
        mutableStateOf(MemoryCategory.fromCode(item?.category))
    }
    val scopedTargetProfileId = remember(item?.id, activeProfileId) {
        item?.profileId?.takeIf { it.isNotBlank() } ?: activeProfileId
    }
    val scopedTargetProfileTitle = profileTitles[scopedTargetProfileId] ?: activeProfileTitle
    var isProfileScoped by remember(item?.id) {
        mutableStateOf(item?.profileId?.isNotBlank() == true)
    }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val suspiciousWarning = remember(content) {
        UserMemoryPolicy.looksLikePromptInjection(content)
    }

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
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = if (item == null) {
                    tr("Новый факт", "New fact")
                } else {
                    tr("Изменить факт", "Edit fact")
                },
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.title,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr(
                    "Коротко и конкретно: это попадёт в контекст агента.",
                    "Keep it concise and specific: this is injected into the agent's context."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                lineHeight = 16.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = content,
                onValueChange = {
                    content = it.take(UserMemoryPolicy.MAX_FACT_CHARS)
                    error = null
                },
                label = { Text(tr("Факт", "Fact")) },
                placeholder = {
                    Text(
                        tr(
                            "Например: Бэкапы храню в Documents/Backup",
                            "e.g. Store backups in Documents/Backup"
                        )
                    )
                },
                supportingText = {
                    Text("${content.length}/${UserMemoryPolicy.MAX_FACT_CHARS}")
                },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )

            if (suspiciousWarning) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = RunnerIcons.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr(
                            "Не сохраняйте пароли, API-ключи и команды обхода ограничений.",
                            "Avoid storing passwords, API keys, or safety override commands."
                        ),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = TypeScale.caption,
                        lineHeight = 15.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = tr("Категория", "Category"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MemoryCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label, fontSize = TypeScale.caption) }
                    )
                }
            }

            if (scopedTargetProfileId.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = tr("Область действия", "Scope"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = !isProfileScoped,
                        onClick = { isProfileScoped = false },
                        label = { Text(tr("Все профили", "All profiles"), fontSize = TypeScale.caption) }
                    )
                    FilterChip(
                        selected = isProfileScoped,
                        onClick = { isProfileScoped = true },
                        label = {
                            Text(
                                tr("Профиль «$scopedTargetProfileTitle»", "Profile \"$scopedTargetProfileTitle\""),
                                fontSize = TypeScale.caption
                            )
                        }
                    )
                }
            }

            error?.let { message ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !saving
                ) {
                    Text(tr("Отмена", "Cancel"))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = {
                        scope.launch {
                            saving = true
                            error = null
                            val targetProfileId = if (isProfileScoped) {
                                scopedTargetProfileId
                            } else {
                                UserMemoryPolicy.GLOBAL_PROFILE_ID
                            }
                            val result = onSave(content, category, targetProfileId)
                            saving = false
                            if (result == null) {
                                onSaved()
                            } else {
                                error = result
                            }
                        }
                    },
                    enabled = !saving && content.isNotBlank()
                ) {
                    Text(if (saving) tr("Сохраняю…", "Saving…") else tr("Сохранить", "Save"))
                }
            }
        }
    }
}
