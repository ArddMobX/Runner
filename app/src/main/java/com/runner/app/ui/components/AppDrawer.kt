package com.runner.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.InstructionProfile
import com.runner.app.data.db.SessionEntity
import com.runner.app.ui.theme.GoogleSans
import com.runner.app.ui.theme.GoogleSansDisplay
import com.runner.app.ui.theme.MotionSettings
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale
import com.runner.app.ui.theme.bounceClick
import com.runner.app.ui.theme.bounceOnPress
import com.runner.app.util.AppLocale
import com.runner.app.util.tr
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Секции истории. Заголовки неброские — они разделяют, а не кричат. */
private enum class SessionGroup(val title: String) {
    TODAY("Сегодня"),
    YESTERDAY("Вчера"),
    LAST_WEEK("Предыдущие 7 дней"),
    OLDER("Ранее");

    fun localizedTitle(): String = when (this) {
        TODAY -> tr("Сегодня", "Today")
        YESTERDAY -> tr("Вчера", "Yesterday")
        LAST_WEEK -> tr("Предыдущие 7 дней", "Previous 7 days")
        OLDER -> tr("Ранее", "Older")
    }
}

private fun groupOf(timestamp: Long, zone: ZoneId): SessionGroup {
    val date = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        date == today -> SessionGroup.TODAY
        date == today.minusDays(1) -> SessionGroup.YESTERDAY
        date.isAfter(today.minusDays(8)) -> SessionGroup.LAST_WEEK
        else -> SessionGroup.OLDER
    }
}

/**
 * Компактная метка времени для строки истории: сегодня — «14:32»,
 * вчера — «Вчера», в пределах недели — день («пн»), в этом году — «5 мая»,
 * старше — «12.03.24».
 */
private fun formatSessionTime(timestamp: Long, zone: ZoneId): String {
    val zoned = Instant.ofEpochMilli(timestamp).atZone(zone)
    val date = zoned.toLocalDate()
    val today = LocalDate.now(zone)
    val locale = AppLocale.activeLocale()
    return when {
        date == today ->
            DateTimeFormatter.ofPattern("HH:mm").withZone(zone).format(Instant.ofEpochMilli(timestamp))
        date == today.minusDays(1) -> tr("Вчера", "Yesterday")
        date.isAfter(today.minusDays(8)) ->
            DateTimeFormatter.ofPattern("EEE", locale).withZone(zone).format(Instant.ofEpochMilli(timestamp))
        date.year == today.year ->
            DateTimeFormatter.ofPattern("d MMM", locale).withZone(zone).format(Instant.ofEpochMilli(timestamp))
        else ->
            DateTimeFormatter.ofPattern("dd.MM.yy").withZone(zone).format(Instant.ofEpochMilli(timestamp))
    }
}

/** Возвращает компактный бейдж активного профиля для бокового меню (пусто для стандартного). */
internal fun formatActiveProfileBadge(
    profiles: List<InstructionProfile>,
    activeProfileId: String
): String? {
    val active = profiles.firstOrNull { it.id == activeProfileId } ?: return null
    if (active.id == com.runner.app.data.AppSettings.DEFAULT_PROFILE_ID) return null
    return active.localizedTitle().trim().takeIf { it.isNotEmpty() }
}

/**
 * Современное боковое меню в стиле ChatGPT / Gemini:
 * - шапка со сворачиваемым поиском `🔍`;
 * - верхний блок быстрого доступа (Команды, Профили, Корзина, Статистика);
 * - чистая плоская история чатов (действия по long-press);
 * - нижняя панель под большой палец: круглая кнопка Настроек слева и пилюля «+ Новый чат» справа.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawerContent(
    sessions: List<SessionEntity>,
    currentSessionId: String?,
    isDrawerOpen: Boolean = true,
    query: String,
    /** id сессии → строка, в которой нашлось совпадение (поиск идёт и по тексту). */
    snippets: Map<String, String> = emptyMap(),
    onQueryChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onTogglePinSession: (String, Boolean) -> Unit,
    activeProfileBadge: String? = null,
    macrosCount: Int = 0,
    memoryCount: Int = 0,
    mcpToolsCount: Int = 0,
    automationsCount: Int = 0,
    trashCount: Int = 0,
    onOpenCommands: () -> Unit = {},
    onOpenMacros: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenMcp: () -> Unit = {},
    onOpenAutomations: () -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onOpenUsage: () -> Unit = {},
    onOpenSettings: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var searchExpanded by remember { mutableStateOf(query.isNotEmpty()) }
    var sessionToRename by remember { mutableStateOf<SessionEntity?>(null) }
    var sessionToDelete by remember { mutableStateOf<SessionEntity?>(null) }
    var actionSession by remember { mutableStateOf<SessionEntity?>(null) }

    LaunchedEffect(query) {
        if (query.isNotEmpty()) {
            searchExpanded = true
        }
    }

    // При закрытии бокового меню сворачиваем поле поиска, чтобы при следующем открытии
    // клавиатура не выскакивала сама собой.
    LaunchedEffect(isDrawerOpen) {
        if (!isDrawerOpen && searchExpanded) {
            if (query.isNotEmpty()) onQueryChange("")
            searchExpanded = false
        }
    }

    val isEnglish = AppLocale.isEnglish
    val zone = remember { ZoneId.systemDefault() }
    val pinnedSessions = remember(sessions) { sessions.filter { it.isPinned } }
    val restSessions = remember(sessions) { sessions.filterNot { it.isPinned } }
    val grouped = remember(restSessions, zone) {
        restSessions.groupBy { groupOf(it.updatedAt, zone) }
    }

    val winterThemeActive = LocalWinterThemeActive.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .winterFrostCorners(
                enabled = winterThemeActive,
                cornerRadius = 28.dp,
                corners = FrostCorners.TOP_RIGHT,
                intensity = 0.85f
            )
    ) {
        // Шапка: «Runner» + круглая кнопка поиска (с тихим снегом зимой)
        Box(modifier = Modifier.fillMaxWidth()) {
            if (winterThemeActive && isDrawerOpen) {
                WinterSnowfallBackground(
                    enabled = true,
                    isEmptyChat = true,
                    flakeCountOverride = 12,
                    modifier = Modifier.matchParentSize()
                )
            }
            DrawerHeader(
                searchExpanded = searchExpanded,
                query = query,
                onExpandSearch = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    searchExpanded = true
                },
                onCollapseSearch = {
                    if (query.isNotEmpty()) onQueryChange("")
                    searchExpanded = false
                },
                onQueryChange = onQueryChange
            )
        }

        // Верхний блок быстрого доступа — скрывается, пока идёт активный поиск по чатам
        AnimatedVisibility(
            visible = query.isBlank(),
            enter = MotionTokens.expandSectionEnter(),
            exit = MotionTokens.expandSectionExit()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    DrawerShortcutRow(
                        icon = RunnerIcons.Terminal,
                        label = tr("Команды", "Commands"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenCommands()
                        }
                    )
                    DrawerShortcutRow(
                        icon = RunnerIcons.PlayCircle,
                        label = tr("Макросы", "Macros"),
                        badge = if (macrosCount > 0) macrosCount.toString() else null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenMacros()
                        }
                    )
                    DrawerShortcutRow(
                        icon = RunnerIcons.Tune,
                        label = tr("Профили", "Profiles"),
                        badge = activeProfileBadge,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenProfiles()
                        }
                    )
                    DrawerShortcutRow(
                        icon = RunnerIcons.Psychology,
                        label = tr("Память", "Memory"),
                        badge = if (memoryCount > 0) memoryCount.toString() else null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenMemory()
                        }
                    )
                    DrawerShortcutRow(
                        icon = RunnerIcons.Functions,
                        label = tr("MCP-серверы", "MCP servers"),
                        badge = if (mcpToolsCount > 0) mcpToolsCount.toString() else null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenMcp()
                        }
                    )
                    DrawerShortcutRow(
                        icon = RunnerIcons.Schedule,
                        label = tr("Автоматизации", "Automations"),
                        badge = if (automationsCount > 0) automationsCount.toString() else null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenAutomations()
                        }
                    )
                    DrawerShortcutRow(
                        icon = RunnerIcons.Delete,
                        label = tr("Корзина", "Trash"),
                        badge = if (trashCount > 0) trashCount.toString() else null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenTrash()
                        }
                    )
                    DrawerShortcutRow(
                        icon = RunnerIcons.GraphicEq,
                        label = tr("Статистика", "Usage"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenUsage()
                        }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                    thickness = 0.5.dp
                )
            }
        }

        // История чатов: плавная смена «пусто ↔ список» и анимация перемещения при закреплении/удалении
        AnimatedContent(
            targetState = sessions.isEmpty(),
            transitionSpec = { MotionTokens.contentSwapTransition() },
            modifier = Modifier.weight(1f),
            label = "drawer_sessions_state"
        ) { empty ->
        if (empty) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (query.isBlank()) tr("Чатов пока нет", "No chats yet") else tr("Ничего не найдено", "Nothing found"),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.label
                )
            }
        } else {
            val motionEnabled = MotionSettings.enabled
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (pinnedSessions.isNotEmpty()) {
                    item(key = "header_pinned") {
                        Text(
                            text = tr("ЗАКРЕПЛЁННЫЕ", "PINNED"),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.78f),
                            fontSize = TypeScale.micro,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp,
                            modifier = Modifier
                                .then(
                                    if (motionEnabled) {
                                        Modifier.animateItemPlacement(MotionTokens.spatialDefault())
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(start = 20.dp, top = 14.dp, bottom = 6.dp)
                        )
                    }

                    itemsIndexed(pinnedSessions, key = { _, it -> "pinned_${it.id}" }) { _, session ->
                        SessionRow(
                            session = session,
                            isCurrent = session.id == currentSessionId,
                            snippet = snippets[session.id],
                            timeLabel = remember(session.id, session.updatedAt, isEnglish) {
                                formatSessionTime(session.updatedAt, zone)
                            },
                            onOpen = { onOpenSession(session.id) },
                            onLongPress = { actionSession = session },
                            modifier = if (motionEnabled) {
                                Modifier.animateItemPlacement(MotionTokens.spatialDefault())
                            } else {
                                Modifier
                            }
                        )
                    }
                }

                SessionGroup.values().forEach { group ->
                    val groupSessions = grouped[group].orEmpty()
                    if (groupSessions.isEmpty()) return@forEach

                    item(key = "header_${group.name}") {
                        Text(
                            text = group.localizedTitle().uppercase(AppLocale.activeLocale()),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.78f),
                            fontSize = TypeScale.micro,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp,
                            modifier = Modifier
                                .then(
                                    if (motionEnabled) {
                                        Modifier.animateItemPlacement(MotionTokens.spatialDefault())
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(start = 20.dp, top = 14.dp, bottom = 6.dp)
                        )
                    }

                    itemsIndexed(groupSessions, key = { _, it -> it.id }) { _, session ->
                        SessionRow(
                            session = session,
                            isCurrent = session.id == currentSessionId,
                            snippet = snippets[session.id],
                            timeLabel = remember(session.id, session.updatedAt, isEnglish) {
                                formatSessionTime(session.updatedAt, zone)
                            },
                            onOpen = { onOpenSession(session.id) },
                            onLongPress = { actionSession = session },
                            modifier = if (motionEnabled) {
                                Modifier.animateItemPlacement(MotionTokens.spatialDefault())
                            } else {
                                Modifier
                            }
                        )
                    }
                }

                item(key = "drawer_bottom_spacer") {
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
            thickness = 0.5.dp
        )

        // Нижняя панель под большой палец: Настройки (слева) и «+ Новый чат» (справа)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f))
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .bounceClick(scaleDown = 0.90f) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenSettings()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = RunnerIcons.Settings,
                    contentDescription = tr("Настройки", "Settings"),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                    modifier = Modifier.size(20.dp)
                )
            }

            Box {
                Row(
                    modifier = Modifier
                        .padding(top = if (winterThemeActive) 5.dp else 0.dp)
                        .height(44.dp)
                        .clip(RunnerShapes.pill)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .semantics(mergeDescendants = true) { role = Role.Button }
                        .bounceClick(scaleDown = 0.94f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNewChat()
                        }
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = RunnerIcons.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Новый чат", "New chat"),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                if (winterThemeActive) {
                    PillSnowMoundOverlay(
                        enabled = true,
                        modifier = Modifier
                            .matchParentSize()
                    )
                }
            }
        }
    }

    actionSession?.let { session ->
        SessionActionsSheet(
            session = session,
            timeLabel = remember(session.id, session.updatedAt, isEnglish) {
                formatSessionTime(session.updatedAt, zone)
            },
            onTogglePin = {
                actionSession = null
                onTogglePinSession(session.id, !session.isPinned)
            },
            onRename = {
                actionSession = null
                sessionToRename = session
            },
            onDelete = {
                actionSession = null
                sessionToDelete = session
            },
            onDismiss = { actionSession = null }
        )
    }

    sessionToRename?.let { session ->
        RenameSessionDialog(
            session = session,
            onDismiss = { sessionToRename = null },
            onConfirm = { newTitle ->
                onRenameSession(session.id, newTitle)
                sessionToRename = null
            }
        )
    }

    sessionToDelete?.let { session ->
        val displayTitle = session.title.ifBlank { tr("Без названия", "Untitled") }
        AlertDialog(
            onDismissRequest = { sessionToDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(tr("Удалить чат?", "Delete chat?"), color = MaterialTheme.colorScheme.onSurface, fontSize = TypeScale.title) },
            text = {
                Text(
                    text = tr(
                        "«$displayTitle» и вся его история будут удалены.",
                        "\"$displayTitle\" and its entire history will be deleted."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteSession(session.id)
                    sessionToDelete = null
                }) {
                    Text(tr("Удалить", "Delete"), color = MaterialTheme.colorScheme.error, fontSize = TypeScale.body)
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToDelete = null }) {
                    Text(tr("Отмена", "Cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = TypeScale.body)
                }
            }
        )
    }
}

@Composable
private fun DrawerHeader(
    searchExpanded: Boolean,
    query: String,
    onExpandSearch: () -> Unit,
    onCollapseSearch: () -> Unit,
    onQueryChange: (String) -> Unit
) {
    AnimatedContent(
        targetState = searchExpanded,
        transitionSpec = { MotionTokens.contentSwapTransition() },
        label = "drawer_header_search",
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 14.dp, top = 20.dp, bottom = 12.dp)
    ) { searching ->
        if (searching) {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                runCatching { focusRequester.requestFocus() }
            }
            SlimSearchBar(
                query = query,
                onQueryChange = onQueryChange,
                onClose = onCollapseSearch,
                focusRequester = focusRequester
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Runner",
                    fontFamily = GoogleSansDisplay,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f))
                        .semantics(mergeDescendants = true) { role = Role.Button }
                        .bounceClick(scaleDown = 0.90f, onClick = onExpandSearch),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = RunnerIcons.Search,
                        contentDescription = tr("Поиск по чатам", "Search chats"),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerShortcutRow(
    icon: ImageVector,
    label: String,
    badge: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunnerShapes.large)
            .bounceClick(scaleDown = 0.97f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = TypeScale.body,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badge.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RunnerShapes.pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
            ) {
                Text(
                    text = badge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.micro,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/** Быстрая нижняя шторка переключения профиля инструкций агента прямо из бокового меню. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstructionProfileQuickSheet(
    profiles: List<InstructionProfile>,
    activeProfileId: String,
    onSelectProfile: (InstructionProfile) -> Unit,
    onManageProfiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RunnerShapes.sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = tr("Профили инструкций", "Instruction profiles"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.headline,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                profiles.forEach { profile ->
                    val selected = profile.id == activeProfileId
                    val subtitle = profile.localizedInstructions().trim().ifBlank {
                        tr("Базовое поведение агента", "Default agent behavior")
                    }
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectProfile(profile)
                        },
                        shape = RunnerShapes.large,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.localizedTitle(),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.body,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = subtitle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = TypeScale.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Spacer(modifier = Modifier.width(10.dp))
                                Icon(
                                    imageVector = RunnerIcons.Check,
                                    contentDescription = tr("Активный профиль", "Active profile"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onManageProfiles()
                },
                shape = RunnerShapes.pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text(
                    text = tr("Настроить профили", "Manage profiles"),
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/** Плоская строка истории: активный чат выделяется тональной плашкой, действия — по долгому нажатию. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(
    session: SessionEntity,
    isCurrent: Boolean,
    timeLabel: String,
    snippet: String? = null,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isLiveSession = remember(session.title, session.contextJson) {
        session.title.startsWith("⚡ Live") || session.title.contains("Live") || session.contextJson.contains("\"ui_")
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 1.5.dp)
    ) {
        val itemBg by animateColorAsState(
            targetValue = if (isCurrent) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            } else {
                Color.Transparent
            },
            animationSpec = MotionTokens.effectsFast(),
            label = "session_row_bg"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .bounceOnPress(interactionSource, scaleDown = 0.975f)
                .clip(RunnerShapes.large)
                .background(itemBg)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onOpen,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    },
                    onLongClickLabel = tr("Действия с чатом", "Chat actions")
                )
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (session.isPinned || isLiveSession) {
                Icon(
                    imageVector = if (session.isPinned) RunnerIcons.PushPin else RunnerIcons.TouchApp,
                    contentDescription = if (session.isPinned) tr("Закреплено", "Pinned") else tr("Live-сессия", "Live session"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(9.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                val isEnglish = AppLocale.isEnglish
                val cleanTitle = remember(session.title, isEnglish) {
                    if (session.title.startsWith("⚡ Live: ")) {
                        session.title.removePrefix("⚡ Live: ").trim().ifBlank { tr("Live-сессия", "Live session") }
                    } else {
                        session.title.ifBlank { tr("Без названия", "Untitled") }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = cleanTitle,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                        },
                        fontSize = TypeScale.body,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isLiveSession) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RunnerShapes.pill,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Live",
                                fontSize = TypeScale.micro,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                if (!snippet.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = snippet,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.micro,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = timeLabel,
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.72f)
                },
                fontSize = TypeScale.micro,
                maxLines = 1
            )
        }
    }
}

/** Нижняя шторка действий с чатом (открывается по долгому нажатию на строку истории). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionActionsSheet(
    session: SessionEntity,
    timeLabel: String,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val isEnglish = AppLocale.isEnglish
    val cleanTitle = remember(session.title, isEnglish) {
        if (session.title.startsWith("⚡ Live: ")) {
            session.title.removePrefix("⚡ Live: ").trim().ifBlank { tr("Live-сессия", "Live session") }
        } else {
            session.title.ifBlank { tr("Без названия", "Untitled") }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RunnerShapes.sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = cleanTitle,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.title,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (session.isPinned) tr("Закреплён · $timeLabel", "Pinned · $timeLabel") else timeLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )

            Spacer(modifier = Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DrawerSheetActionRow(
                    icon = RunnerIcons.PushPin,
                    label = if (session.isPinned) tr("Открепить", "Unpin") else tr("Закрепить", "Pin"),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePin()
                    }
                )
                DrawerSheetActionRow(
                    icon = RunnerIcons.Edit,
                    label = tr("Переименовать", "Rename"),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRename()
                    }
                )
                DrawerSheetActionRow(
                    icon = RunnerIcons.Delete,
                    label = tr("Удалить", "Delete"),
                    isDestructive = true,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
private fun DrawerSheetActionRow(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val containerColor = if (isDestructive) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.11f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
    }
    val contentColor = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val iconBg = if (isDestructive) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
    }

    Surface(
        onClick = onClick,
        shape = RunnerShapes.large,
        color = containerColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = TypeScale.body,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun RenameSessionDialog(
    session: SessionEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var title by remember(session.id) { mutableStateOf(session.title) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(tr("Переименовать чат", "Rename chat"), color = MaterialTheme.colorScheme.onSurface, fontSize = TypeScale.title) },
        text = {
            TextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RunnerShapes.medium,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                    unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(title) }) {
                Text(tr("Сохранить", "Save"), color = MaterialTheme.colorScheme.primary, fontSize = TypeScale.body)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Отмена", "Cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = TypeScale.body)
            }
        }
    )
}

/**
 * Пилюльная строка поиска чатов с быстрым закрытием (появляется по нажатию на лупу в шапке).
 */
@Composable
private fun SlimSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp),
        shape = RunnerShapes.pill,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = RunnerIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = tr("Поиск по чатам", "Search chats"),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.label
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = GoogleSans,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Normal
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = RunnerIcons.Close,
                    contentDescription = tr("Закрыть поиск", "Close search"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
