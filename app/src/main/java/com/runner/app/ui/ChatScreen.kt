package com.runner.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.AppSettings
import com.runner.app.data.AutomationPolicy
import com.runner.app.data.AutomationSavedBanner
import com.runner.app.data.FileChange
import com.runner.app.data.FileChangeKind
import com.runner.app.data.MemorySavedBanner
import com.runner.app.data.ReasoningEffort
import com.runner.app.data.ReasoningEffortPolicy
import com.runner.app.data.ResolvedReasoningEffort
import com.runner.app.data.WebSource
import kotlinx.coroutines.delay
import com.runner.app.tools.ToolDispatcher
import com.runner.app.tools.TrashStore
import com.runner.app.ui.commands.CommandStatusInfo
import com.runner.app.ui.commands.CommandToolsInfo
import com.runner.app.ui.commands.SlashCommand
import com.runner.app.ui.commands.SlashCommandAgentRequest
import com.runner.app.ui.commands.SlashCommandRequests
import com.runner.app.ui.commands.SlashCommands
import com.runner.app.ui.commands.toSlashCommand
import com.runner.app.util.CrashReportManager
import com.runner.app.data.ChatAttachment
import com.runner.app.ui.components.AgentStatusIndicator
import com.runner.app.ui.components.AttachmentBadge
import com.runner.app.ui.components.AudioPreviewPlayer
import com.runner.app.ui.components.ChatInputBar
import com.runner.app.ui.components.CommandStatusSheet
import com.runner.app.ui.components.CommandToolsSheet
import com.runner.app.ui.components.ConnectionCheckDialog
import com.runner.app.ui.components.ContextualSuggestions
import com.runner.app.ui.components.ImageLightboxDialog
import com.runner.app.ui.components.LiveEmptyHint
import com.runner.app.ui.components.LiveHintKind
import com.runner.app.ui.components.MarkdownView
import com.runner.app.ui.components.SwipeableMessageWrapper
import com.runner.app.service.AutomationRuntime
import com.runner.app.service.RunnerAccessibilityService
import com.runner.app.service.RunnerNotificationListenerService
import com.runner.app.ui.components.LiveModeTopButton
import com.runner.app.ui.components.LivePermissionSheet
import com.runner.app.ui.components.ModelPickerSheet
import com.runner.app.ui.components.PreviewButton
import com.runner.app.ui.components.BrandLogoOrMonogram
import com.runner.app.ui.components.EffortLevelBars
import com.runner.app.ui.components.ProviderLogos
import com.runner.app.ui.components.ReasoningEffortMenu
import com.runner.app.ui.components.RunnerGeneratingMark
import com.runner.app.ui.components.effortTintColor
import com.runner.app.ui.components.SlashCommandHelpSheet
import com.runner.app.ui.components.StatusPulsingDot
import com.runner.app.ui.components.ToolOutputView
import com.runner.app.ui.components.InlineUiHost
import com.runner.app.ui.components.LocalInlineUiHost
import com.runner.app.sandbox.SandboxArtifactCodec
import com.runner.app.sandbox.SandboxTools
import com.runner.app.ui.components.SandboxArtifactList
import com.runner.app.ui.components.SandboxWorkspaceSheet
import com.runner.app.ui.components.WebPreviewDialog
import com.runner.app.ui.components.WebPreviewSource
import com.runner.app.ui.components.attachmentTypeName
import com.runner.app.ui.components.findFirstFencedWebMiniAppKey
import com.runner.app.ui.components.findWebPreviewInMarkdown
import com.runner.app.ui.components.findWebPreviewInToolCall
import com.runner.app.ui.components.hasFencedWebMiniApp
import com.runner.app.data.MacroParamResolver
import com.runner.app.data.WinterThemePolicy
import com.runner.app.service.MacroRecorder
import com.runner.app.ui.components.FrostCorners
import com.runner.app.ui.components.LocalWinterThemeActive
import com.runner.app.ui.components.WinterSnowfallBackground
import com.runner.app.ui.components.rememberChatInputState
import com.runner.app.ui.components.winterFrostCorners
import androidx.compose.ui.graphics.Brush
import com.runner.app.ui.components.TerminalAmbientBackground
import com.runner.app.ui.components.WorkspaceFolderSheet
import com.runner.app.ui.theme.GoogleSans
import com.runner.app.ui.theme.GoogleSansDisplay
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.MotionSettings
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.Spacing
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.StatusWarning
import com.runner.app.ui.theme.TypeScale
import com.runner.app.ui.theme.accessibleMinHeight
import com.runner.app.ui.theme.accessibleTouchSize
import com.runner.app.util.DocumentExtractor
import com.runner.app.util.ImageUtils
import com.runner.app.util.PrefatoryText
import com.runner.app.ui.theme.bounceClick
import com.runner.app.ui.theme.bounceOnPress
import com.runner.app.ui.theme.scrollToItemRespectingMotion
import com.runner.app.util.AppLocale
import com.runner.app.util.PluralUtils
import com.runner.app.util.SharePayload
import com.runner.app.util.tr
import com.runner.app.ui.components.RunnerIcons

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    viewModel: MainViewModel,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProvider: (String?) -> Unit = { onOpenSettings() },
    onOpenMacros: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenMcp: () -> Unit = {},
    onOpenAutomations: () -> Unit = {},
    onOpenStorageSettings: () -> Unit
) {
    val messages by viewModel.messages.collectAsState()
    val streamingText by viewModel.streamingText.collectAsState()
    val streamingReasoning by viewModel.streamingReasoning.collectAsState()
    val streamStartedAt by viewModel.streamStartedAt.collectAsState()
    val isRunning by viewModel.isRunning.collectAsState()
    val hasStreaming = streamingText.isNotBlank()
    val chatItems = remember(messages, isRunning, hasStreaming) {
        groupChatItems(
            messages,
            activeTurn = isRunning || hasStreaming
        )
    }
    val currentStatus by viewModel.currentStatus.collectAsState()
    val liveState by LiveAgentManager.stateFlow.collectAsState()
    val provider by viewModel.activeProvider.collectAsState()
    val providers by viewModel.providers.collectAsState()
    val activeProviderId by viewModel.activeProviderId.collectAsState()
    val modelsLoadingFor by viewModel.modelsLoadingFor.collectAsState()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsState()
    // Тап мимо шторки или «назад» сворачивает подтверждение в компактную
    // плашку, а не отклоняет операцию. Новый запрос снова раскрывает шторку.
    var confirmationCollapsed by remember(pendingConfirmation?.id) {
        mutableStateOf(false)
    }
    val pendingPlan by viewModel.pendingPlan.collectAsState()
    val connectionState by viewModel.connectionTestState.collectAsState()
    val hasStoragePermission by viewModel.hasStoragePermission.collectAsState()
    val appSettings by viewModel.settings.collectAsState()
    val winterThemeActive = remember(appSettings.winterThemeMode) {
        WinterThemePolicy.isActive(appSettings.winterThemeMode)
    }
    var snowGustSignal by remember { mutableStateOf(0) }
    val currentSessionId by viewModel.currentSessionId.collectAsState()
    val currentSessionTitle by viewModel.currentSessionTitle.collectAsState()
    val customCommands by viewModel.customCommands.collectAsState()
    val isListening by viewModel.isListening.collectAsState()
    val rmsLevel by viewModel.rmsLevel.collectAsState()
    val isSpeaking by viewModel.isSpeaking.collectAsState()
    val activeUtteranceId by viewModel.activeUtteranceId.collectAsState()
    val queuedMessages by viewModel.queuedMessages.collectAsState()
    val recentMemoryBanner by viewModel.recentMemoryBanner.collectAsState()
    val isAutomationBuilderMode by viewModel.isAutomationBuilderMode.collectAsState()
    val automationBuilderTargetRuleName by viewModel.automationBuilderTargetRuleName.collectAsState()
    val recentAutomationBanner by viewModel.recentAutomationBanner.collectAsState()
    val automationTestingIds by viewModel.automationTestingIds.collectAsState()
    val contextUsage by viewModel.contextUsage.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val autoBtPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshAutomationBannerPermissions()
    }
    val autoNotifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshAutomationBannerPermissions()
        if (!granted) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }
    DisposableEffect(lifecycleOwner, recentAutomationBanner?.eventId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && recentAutomationBanner?.missingPermission != null) {
                viewModel.refreshAutomationBannerPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Журнал нужен в шапке: кнопка «Отменить последнее» показывает самую свежую
    // обратимую операцию, и она же — самая заметная.
    val trashState by viewModel.trashState.collectAsState()
    val lastUndoable = trashState.entries.firstOrNull()
    var undoCandidate by remember { mutableStateOf<TrashStore.TrashEntry?>(null) }

    val inputState = rememberChatInputState()
    val pendingSharedIntake by viewModel.pendingSharedIntake.collectAsState()
    LaunchedEffect(pendingSharedIntake?.id) {
        val payload = pendingSharedIntake ?: return@LaunchedEffect
        if (payload.text.isNotBlank()) {
            inputState.setText(SharePayload.mergeIntoDraft(inputState.text, payload.text))
        }
        if (payload.imageUris.isNotEmpty()) {
            inputState.addImages(payload.imageUris)
        }
        if (payload.files.isNotEmpty()) {
            inputState.addFiles(payload.files)
        }
        if (payload.rejectedCount > 0) {
            Toast.makeText(
                context,
                tr(
                    "Часть файлов не добавлена (неподдерживаемый формат или > 15 МБ): ${payload.rejectedCount}",
                    "Some shared files were skipped (unsupported format or > 15 MB): ${payload.rejectedCount}"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
        viewModel.consumeSharedIntake(payload.id)
    }
    val isEnglish = AppLocale.isEnglish
    val allCommands = remember(customCommands, isEnglish) {
        // Своя команда не должна перекрывать встроенную, даже если в базе
        // когда-то окажется старая запись с занятым именем.
        val reserved = SlashCommands.all
            .flatMap { listOf(it.name) + it.aliases }
            .toSet()
        SlashCommands.all + customCommands
            .filter { it.name.lowercase() !in reserved }
            .map { it.toSlashCommand() }
    }
    var showModelPicker by remember { mutableStateOf(false) }
    var showFolderSheet by remember { mutableStateOf(false) }
    var showSandboxWorkspaceSheet by remember { mutableStateOf(false) }
    val sandboxWorkspaceFileCount by viewModel.sandboxWorkspaceFileCount.collectAsState()
    var showContextSheet by remember { mutableStateOf(false) }
    var retryProviderChoices by remember { mutableStateOf<List<com.runner.app.data.Provider>>(emptyList()) }
    var userMessageActionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var lightboxImages by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    val listState = rememberLazyListState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val rootView = LocalView.current

    fun dismissIme() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(rootView.windowToken, 0)
    }

    // Снимаем фокус и закрываем IME до сворачивания Activity в фон (Live-режим):
    // иначе BasicTextField успевает попасть в onGloballyPositioned с живым hasFocus
    // в момент обрыва IME-сессии и роняет CursorAnchorInfoController с NPE (b/313010266).
    fun dismissImeAndMoveToBack() {
        dismissIme()
        val activity = context as? android.app.Activity ?: return
        rootView.post {
            if (!activity.isFinishing && !activity.isDestroyed) {
                activity.moveTaskToBack(true)
            }
        }
    }
    val dismissImeOnScrollUp = remember(keyboardController, focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && available.y > 4f) {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.checkAllPermissions()
            viewModel.startVoiceInput(
                onPartialResult = { partial -> inputState.setText(partial) },
                onFinalResult = { final -> inputState.setText(final) },
                onError = { error -> Toast.makeText(context, error, Toast.LENGTH_SHORT).show() },
                initialText = inputState.text,
                onPolishedResult = { rawFinal, polished ->
                    if (inputState.text == rawFinal) {
                        inputState.setText(polished)
                    }
                }
            )
        } else {
            Toast.makeText(
                context,
                tr("Для голосового ввода нужен доступ к микрофону", "Microphone permission is required for voice input"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // Живое превью HTML/SVG: источник появляется из ответа модели или из write_file
    var previewSource by remember { mutableStateOf<WebPreviewSource?>(null) }
    // Пул на 1 активный inline-WebView в ленте (защита Android от OOM).
    var activeInlineWebViewKey by remember(currentSessionId) { mutableStateOf<String?>(null) }
    var lastAutoActivatedWebMsgId by remember(currentSessionId) { mutableStateOf<String?>(null) }
    LaunchedEffect(messages, isRunning, currentSessionId) {
        if (isRunning) return@LaunchedEffect
        val latest = messages.lastOrNull {
            it.role == MessageRole.ASSISTANT && it.content.isNotBlank()
        } ?: return@LaunchedEffect
        if (latest.id != lastAutoActivatedWebMsgId) {
            lastAutoActivatedWebMsgId = latest.id
            findFirstFencedWebMiniAppKey(latest.content)?.let { key ->
                activeInlineWebViewKey = key
            }
        }
    }
    // Шторка источников веб-поиска: null — закрыта.
    var sourcesSheet by remember { mutableStateOf<List<WebSource>?>(null) }
    // Шторка файловых изменений с диффами.
    var changesSheet by remember { mutableStateOf<List<FileChange>?>(null) }
    var showLivePermissionSheet by remember { mutableStateOf(false) }
    var showCommandHelp by remember { mutableStateOf(false) }
    var statusSheet by remember { mutableStateOf<CommandStatusInfo?>(null) }
    var toolsSheet by remember { mutableStateOf<CommandToolsInfo?>(null) }
    var showConnectionCheck by remember { mutableStateOf(false) }
    var showInputEffortMenu by remember { mutableStateOf(false) }
    val effortState = remember(provider, appSettings.reasoningEffort) {
        ReasoningEffortPolicy.resolve(
            provider = provider,
            savedEffort = appSettings.reasoningEffort
        )
    }

    val isEmptyChat = messages.isEmpty()
    val scope = rememberCoroutineScope()

    fun buildStatusInfo(): CommandStatusInfo {
        val modelId = provider?.activeModel.orEmpty()
        val modelLabel = provider?.models
            ?.firstOrNull { it.id == modelId }
            ?.label
            ?.takeIf { it.isNotBlank() }
        val modes = buildList {
            if (appSettings.liveModeEnabled) add("Live")
            if (appSettings.readOnlyMode) add(tr("Только чтение", "Read-only"))
            if (appSettings.dryRunFirst) add(tr("Сухой прогон", "Dry run"))
            if (inputState.webSearch) add(tr("Поиск", "Search"))
            if (effortState.isSupported) {
                effortState.activeEffort?.takeIf { it.isActive }?.let {
                    add(tr("Думать (${it.shortLabel})", "Think (${it.shortLabel})"))
                }
            } else if (inputState.think) {
                add(tr("Думать", "Think"))
            }
        }.ifEmpty { listOf(tr("Обычный", "Standard")) }.joinToString(", ")
        val lastStats = messages.lastOrNull {
            it.role == MessageRole.ASSISTANT &&
                    ((it.promptTokens ?: 0) > 0 || (it.completionTokens ?: 0) > 0)
        }
        val tools = viewModel.currentToolSummaries()
        return CommandStatusInfo(
            sessionTitle = currentSessionTitle.ifBlank { tr("Новый чат", "New chat") },
            providerName = provider?.name?.takeIf { it.isNotBlank() } ?: tr("не выбран", "not selected"),
            modelName = modelLabel ?: modelId.ifBlank { tr("не выбрана", "not selected") },
            modes = modes,
            workingDir = appSettings.defaultWorkingDir.ifBlank { tr("не задана", "not set") },
            contextChars = viewModel.currentContextChars(),
            contextBudgetChars = appSettings.contextBudgetChars,
            activeTools = tools.size,
            totalTools = viewModel.availableToolCount(),
            promptTokens = lastStats?.promptTokens?.takeIf { it > 0 },
            completionTokens = lastStats?.completionTokens?.takeIf { it > 0 }
        )
    }

    fun buildToolsInfo(): CommandToolsInfo {
        val tools = viewModel.currentToolSummaries()
        return CommandToolsInfo(
            tools = tools,
            total = viewModel.availableToolCount()
        )
    }

    fun sendAgentRequest(request: SlashCommandAgentRequest) {
        if (appSettings.liveModeEnabled) {
            dismissIme()
        }
        val started = viewModel.sendMessage(
            prompt = request.prompt,
            images = inputState.selectedImages,
            forceSearch = request.forceSearch || inputState.webSearch,
            forceThinking = if (effortState.isSupported) false else inputState.think,
            forcePlan = request.forcePlan,
            files = inputState.selectedFiles
        )
        // Вложения уже ушли в запрос, в поле им делать нечего.
        inputState.clear()
        if (started && appSettings.liveModeEnabled) {
            dismissImeAndMoveToBack()
        }
    }

    fun shareMarkdown(markdown: String) {
        val title = currentSessionTitle.ifBlank { tr("Чат Runner", "Runner chat") }
        val safeName = title
            .replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "chat" }
        try {
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportsDir, "${safeName}_${System.currentTimeMillis()}.md")
            file.writeText(markdown)
            // В кэше держим только свежие выгрузки, чтобы он не рос годами.
            exportsDir.listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?.drop(10)
                ?.forEach { it.delete() }

            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                // text/plain понимают почти все приложения, а расширение .md
                // сохраняет формат файла.
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newUri(context.contentResolver, title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, tr("Экспорт чата", "Export chat"))
            if (context !is android.app.Activity) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Toast.makeText(
                context,
                tr(
                    "Не удалось открыть экспорт: ${e.message ?: "нет приложения"}",
                    "Couldn't export chat: ${e.message ?: "no app available"}"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /**
     * Локальные команды не уходят в модель: они меняют состояние приложения
     * и показывают короткий результат тостом. Неизвестный слэш сюда не
     * попадает, его отправляет обычный путь сообщения.
     */
    fun runSlashCommand(command: SlashCommand, args: String): Boolean {
        if (isRunning && !command.availableWhileRunning) {
            Toast.makeText(
                context,
                tr("Дождитесь завершения задачи или нажмите /stop", "Wait for the current task to finish or run /stop"),
                Toast.LENGTH_SHORT
            ).show()
            return true
        }

        return when (command.name) {
            "help" -> {
                showCommandHelp = true
                true
            }
            "new" -> {
                if (messages.none { it.role != MessageRole.SYSTEM_INFO }) {
                    Toast.makeText(context, tr("Текущий чат уже пуст", "Current chat is already empty"), Toast.LENGTH_SHORT).show()
                } else {
                    LiveAgentManager.reset()
                    // Новый чат не должен тянуть за собой вложения из старого.
                    inputState.clear()
                    viewModel.startNewChat()
                }
                true
            }
            "plan", "search" -> {
                val request = SlashCommandRequests.from(command, args)
                if (request == null) {
                    val usage = buildString {
                        append(command.invocation)
                        command.argsHint?.takeIf { it.isNotBlank() }?.let {
                            append(' ').append(it)
                        }
                    }
                    Toast.makeText(
                        context,
                        tr("Использование: $usage", "Usage: $usage"),
                        Toast.LENGTH_SHORT
                    ).show()
                    false
                } else {
                    sendAgentRequest(request)
                    true
                }
            }
            "sessions" -> {
                onOpenDrawer()
                true
            }
            "compact" -> {
                viewModel.compactContext(args)
                true
            }
            "export" -> {
                val markdown = viewModel.buildChatMarkdown()
                if (markdown.isBlank()) {
                    Toast.makeText(context, tr("В чате пока нечего экспортировать", "Nothing to export yet"), Toast.LENGTH_SHORT).show()
                    false
                } else {
                    shareMarkdown(markdown)
                    true
                }
            }
            "diff" -> {
                val changes = messages.flatMap { it.fileChanges }
                if (changes.isEmpty()) {
                    Toast.makeText(context, tr("В этом чате не было изменений файлов", "No file changes in this chat"), Toast.LENGTH_SHORT).show()
                    false
                } else {
                    changesSheet = changes
                    true
                }
            }
            "fork" -> {
                viewModel.forkCurrentChat()
                true
            }
            "init" -> {
                when {
                    appSettings.defaultWorkingDir.isBlank() -> {
                        Toast.makeText(
                            context,
                            tr("Сначала выбери рабочую папку проекта", "Select a project folder first"),
                            Toast.LENGTH_SHORT
                        ).show()
                        false
                    }
                    appSettings.readOnlyMode -> {
                        Toast.makeText(context, tr("Режим только чтения включён", "Read-only mode is on"), Toast.LENGTH_SHORT).show()
                        false
                    }
                    else -> {
                        viewModel.createProjectInstructions()
                        true
                    }
                }
            }
            "memory" -> {
                val cleanFact = args.trim()
                if (cleanFact.isEmpty()) {
                    onOpenMemory()
                } else {
                    viewModel.saveUserMemoryFromSlash(cleanFact) { err ->
                        Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                    }
                }
                true
            }
            "mcp" -> {
                onOpenMcp()
                true
            }
            "auto" -> {
                onOpenAutomations()
                true
            }
            "workspace" -> {
                showSandboxWorkspaceSheet = true
                true
            }
            "status" -> {
                statusSheet = buildStatusInfo()
                true
            }
            "tools" -> {
                toolsSheet = buildToolsInfo()
                true
            }
            "rename" -> {
                val cleanArgs = args.trim()
                val sessionId = currentSessionId
                when {
                    cleanArgs.isEmpty() -> {
                        Toast.makeText(
                            context,
                            tr("Использование: /rename новое имя", "Usage: /rename new name"),
                            Toast.LENGTH_SHORT
                        ).show()
                        false
                    }
                    sessionId == null -> {
                        Toast.makeText(context, tr("Нет активного чата", "No active chat"), Toast.LENGTH_SHORT).show()
                        true
                    }
                    else -> {
                        viewModel.renameSession(sessionId, cleanArgs)
                        Toast.makeText(context, tr("Чат переименован", "Chat renamed"), Toast.LENGTH_SHORT).show()
                        true
                    }
                }
            }
            "model" -> {
                if (pendingConfirmation != null || pendingPlan != null) {
                    Toast.makeText(
                        context,
                        tr("Сначала ответь на план или подтверждение", "Respond to the pending plan or confirmation first"),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    showModelPicker = true
                }
                true
            }
            "live" -> {
                if (appSettings.liveModeEnabled) {
                    viewModel.updateAppSettings { copy(liveModeEnabled = false) }
                    LiveAgentManager.reset()
                    Toast.makeText(context, tr("Live выключен", "Live mode off"), Toast.LENGTH_SHORT).show()
                } else {
                    val hasAccessibility = RunnerAccessibilityService.isEnabled(context)
                    val hasOverlay = android.provider.Settings.canDrawOverlays(context)
                    if (hasAccessibility && hasOverlay) {
                        viewModel.updateAppSettings { copy(liveModeEnabled = true) }
                        Toast.makeText(context, tr("Live включён", "Live mode on"), Toast.LENGTH_SHORT).show()
                    } else {
                        showLivePermissionSheet = true
                    }
                }
                true
            }
            "macro" -> {
                val cleanArgs = args.trim()
                when {
                    cleanArgs.isEmpty() -> {
                        onOpenMacros()
                        true
                    }
                    cleanArgs.equals("record", ignoreCase = true) ||
                        cleanArgs.equals("запись", ignoreCase = true) -> {
                        val hasAccessibility = RunnerAccessibilityService.isEnabled(context)
                        val hasOverlay = android.provider.Settings.canDrawOverlays(context)
                        if (hasAccessibility && hasOverlay) {
                            dismissIme()
                            rootView.post {
                                MacroRecorder.startRecording(context, goHome = true)
                            }
                        } else {
                            showLivePermissionSheet = true
                        }
                        true
                    }
                    else -> {
                        val firstToken = cleanArgs.substringBefore(' ').trim()
                        val restArgs = cleanArgs.substringAfter(' ', missingDelimiterValue = "").trim()
                        val macro = viewModel.findUiMacro(firstToken)
                        if (macro == null) {
                            Toast.makeText(
                                context,
                                tr("Макрос «$firstToken» не найден", "Macro \"$firstToken\" not found"),
                                Toast.LENGTH_SHORT
                            ).show()
                            false
                        } else {
                            val hasAccessibility = RunnerAccessibilityService.isEnabled(context)
                            val hasOverlay = android.provider.Settings.canDrawOverlays(context)
                            if (hasAccessibility && hasOverlay) {
                                val resolved = MacroParamResolver.parseCommandArgs(restArgs, macro.params)
                                viewModel.runUiMacro(macro, resolved)
                            } else {
                                showLivePermissionSheet = true
                            }
                            true
                        }
                    }
                }
            }
            "readonly" -> {
                val enabled = !appSettings.readOnlyMode
                viewModel.updateAppSettings { copy(readOnlyMode = enabled) }
                Toast.makeText(
                    context,
                    if (enabled) tr("Только чтение включено", "Read-only mode on") else tr("Только чтение выключено", "Read-only mode off"),
                    Toast.LENGTH_SHORT
                ).show()
                true
            }
            "dryrun" -> {
                val enabled = !appSettings.dryRunFirst
                viewModel.updateAppSettings { copy(dryRunFirst = enabled) }
                Toast.makeText(
                    context,
                    if (enabled) tr("Сухой прогон включён", "Dry run on") else tr("Сухой прогон выключен", "Dry run off"),
                    Toast.LENGTH_SHORT
                ).show()
                true
            }
            "think" -> {
                inputState.think = !inputState.think
                Toast.makeText(
                    context,
                    if (inputState.think) tr("Думать включено", "Thinking on") else tr("Думать выключено", "Thinking off"),
                    Toast.LENGTH_SHORT
                ).show()
                true
            }
            "stop" -> {
                if (isRunning) {
                    viewModel.stopGeneration()
                } else {
                    Toast.makeText(context, tr("Сейчас нечего останавливать", "Nothing is running"), Toast.LENGTH_SHORT).show()
                }
                true
            }
            "undo" -> {
                val entry = lastUndoable
                if (entry == null) {
                    Toast.makeText(context, tr("Нечего отменять", "Nothing to undo"), Toast.LENGTH_SHORT).show()
                    false
                } else {
                    undoCandidate = entry
                    true
                }
            }
            else -> {
                val request = SlashCommandRequests.from(command, args)
                if (request == null) {
                    false
                } else {
                    sendAgentRequest(request)
                    true
                }
            }
        }
    }

    // Плеер и синтез речи глушим при уходе с экрана:
    // иначе они продолжат звучать поверх других экранов
    DisposableEffect(Unit) {
        onDispose {
            AudioPreviewPlayer.stop()
            viewModel.stopSpeaking()
            viewModel.stopVoiceInput()
        }
    }

    // Лента не должна выдёргивать пользователя наверх, если он читает
    // историю. Держим низ только когда он и так был внизу.
    var stickToBottom by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        var previousIndex = -1
        var previousOffset = -1
        snapshotFlow {
            Triple(
                listState.isScrollInProgress,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }.collect { (scrolling, index, offset) ->
            if (scrolling) {
                // Пользователь ушёл вверх: больше не тащим его вниз.
                val movedBack = index < previousIndex ||
                        (index == previousIndex && offset < previousOffset)
                if (movedBack) stickToBottom = false
            }
            previousIndex = index
            previousOffset = offset
            val info = listState.layoutInfo
            val lastVisibleInfo = info.visibleItemsInfo.lastOrNull()
            val atBottom = info.totalItemsCount > 0 && lastVisibleInfo != null && (
                lastVisibleInfo.index >= info.totalItemsCount - 1 ||
                    (lastVisibleInfo.index == info.totalItemsCount - 2 &&
                        lastVisibleInfo.offset + lastVisibleInfo.size <= info.viewportEndOffset + 48)
            )
            if (!scrolling && atBottom) stickToBottom = true
        }
    }
    val hasActiveToolInFeed = !appSettings.chatClassicLook &&
        (chatItems.lastOrNull { it is ChatListItem.TaskActivity } as? ChatListItem.TaskActivity)
            ?.messages
            ?.any { it.role == MessageRole.TOOL_EXECUTION && it.isRunning } == true
    val showBottomStatus = if (appSettings.chatClassicLook) {
        isRunning
    } else {
        shouldShowBottomStatusIndicator(
            isRunning = isRunning,
            hasActiveToolInFeed = hasActiveToolInFeed,
            streamingText = streamingText
        )
    }
    val showFeedGeneratingRow = !appSettings.chatClassicLook && showBottomStatus
    val bottomAnchorIndex = chatItems.size + (if (hasStreaming || showFeedGeneratingRow) 1 else 0)
    LaunchedEffect(chatItems.size, hasStreaming, showFeedGeneratingRow) {
        if (stickToBottom && (chatItems.isNotEmpty() || hasStreaming || showFeedGeneratingRow)) {
            listState.scrollToItem(bottomAnchorIndex)
        }
    }
    // Стрим растёт каждые 50 мс. Скроллим к нижнему якорю, чтобы длинный
    // ответ держался у нижней границы экрана, а не прыгал к своему началу.
    LaunchedEffect(streamingText.length) {
        if (stickToBottom && streamingText.isNotEmpty() && (chatItems.isNotEmpty() || hasStreaming)) {
            listState.scrollToItem(bottomAnchorIndex)
        }
    }

    if (showLivePermissionSheet) {
        LivePermissionSheet(
            onDismiss = { showLivePermissionSheet = false },
            onAllGranted = {
                viewModel.updateAppSettings { copy(liveModeEnabled = true) }
            }
        )
    }

    if (showModelPicker && pendingConfirmation == null) {
        ModelPickerSheet(
            providers = providers,
            activeProviderId = activeProviderId,
            loadingProviderId = modelsLoadingFor,
            favoriteModels = appSettings.favoriteModels,
            onToggleFavorite = { providerId, model ->
                viewModel.toggleFavoriteModel(providerId, model)
            },
            onSelectModel = { providerId, model ->
                viewModel.selectModel(providerId, model)
                showModelPicker = false
            },
            onRefresh = { providerId -> viewModel.refreshModels(providerId) },
            onOpenProviderSettings = {
                showModelPicker = false
                onOpenSettings()
            },
            onDismiss = { showModelPicker = false },
            reasoningEffort = appSettings.reasoningEffort,
            onSelectReasoningEffort = { viewModel.setReasoningEffort(it) }
        )
    }

    if (retryProviderChoices.isNotEmpty()) {
        RetryProviderSheet(
            providers = retryProviderChoices,
            onSelect = { alt ->
                retryProviderChoices = emptyList()
                val started = viewModel.retryLastUserOnProvider(
                    providerId = alt.id,
                    forceSearch = inputState.webSearch,
                    forceThinking = if (effortState.isSupported) false else inputState.think
                )
                if (started) {
                    Toast.makeText(
                        context,
                        tr("Повторяю через ${alt.name}…", "Retrying with ${alt.name}…"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { retryProviderChoices = emptyList() }
        )
    }

    userMessageActionTarget?.let { target ->
        UserMessageActionsSheet(
            message = target,
            canFork = !isRunning,
            onFork = {
                userMessageActionTarget = null
                viewModel.forkFromMessage(target.id)
            },
            onCopy = {
                userMessageActionTarget = null
                val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                manager.setPrimaryClip(ClipData.newPlainText(tr("Сообщение", "Message"), target.content))
                Toast.makeText(context, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show()
            },
            onEdit = {
                userMessageActionTarget = null
                inputState.setText(target.content)
            },
            onRetry = {
                userMessageActionTarget = null
                viewModel.retryFromUserMessage(
                    target.id,
                    forceSearch = inputState.webSearch,
                    forceThinking = if (effortState.isSupported) false else inputState.think
                )
            },
            onDismiss = { userMessageActionTarget = null }
        )
    }

    lightboxImages?.let { (paths, initialIndex) ->
        ImageLightboxDialog(
            imagePaths = paths,
            initialIndex = initialIndex,
            onDismiss = { lightboxImages = null }
        )
    }

    if (showContextSheet) {
        ContextUsageSheet(
            usage = contextUsage,
            isRunning = isRunning,
            onCompact = {
                showContextSheet = false
                viewModel.compactContext()
            },
            onNewChatWithSummary = {
                showContextSheet = false
                viewModel.startNewChatWithSummary()
            },
            onDismiss = { showContextSheet = false }
        )
    }

    if (showFolderSheet && pendingConfirmation == null) {
        WorkspaceFolderSheet(
            workingDir = appSettings.defaultWorkingDir,
            autoApprove = appSettings.autoApproveInWorkingDir,
            sandboxFileCount = sandboxWorkspaceFileCount,
            onOpenSandboxWorkspace = { showSandboxWorkspaceSheet = true },
            onWorkingDirChange = { viewModel.updateSettings(appSettings.copy(defaultWorkingDir = it)) },
            onAutoApproveChange = { viewModel.updateSettings(appSettings.copy(autoApproveInWorkingDir = it)) },
            onDismiss = { showFolderSheet = false }
        )
    }

    if (showSandboxWorkspaceSheet && pendingConfirmation == null) {
        SandboxWorkspaceSheet(
            sessionId = currentSessionId ?: "default",
            onOpenImagePreview = { paths, idx -> lightboxImages = paths to idx },
            onOpenWebPreview = { source -> previewSource = source },
            onWorkspaceChanged = { viewModel.refreshSandboxWorkspaceCount() },
            onDismiss = { showSandboxWorkspaceSheet = false }
        )
    }

    pendingConfirmation?.let { request ->
        if (!confirmationCollapsed) {
            ConfirmationBottomSheet(
                request = request,
                classicLook = appSettings.chatClassicLook,
                onCollapse = { confirmationCollapsed = true },
                onConfirm = { selected, remember ->
                    viewModel.resolveConfirmation(true, selected, remember)
                },
                onReject = { viewModel.resolveConfirmation(false) }
            )
        }
    }

    val showStoragePrompt by viewModel.showStoragePrompt.collectAsState()
    if (showStoragePrompt) {
        StoragePromptSheet(
            onGrant = {
                onOpenStorageSettings()
                viewModel.dismissStoragePrompt()
            },
            onLater = { viewModel.dismissStoragePrompt() }
        )
    }

    previewSource?.let { source ->
        WebPreviewDialog(
            source = source,
            onDismiss = { previewSource = null },
            onSendMessage = { prompt -> viewModel.sendMessage(prompt) },
            isRunning = isRunning
        )
    }

    sourcesSheet?.let { sources ->
        WebSourcesSheet(
            sources = sources,
            onDismiss = { sourcesSheet = null },
            onOpenSource = { source ->
                sourcesSheet = null
                try {
                    val uri = Uri.parse(source.url.trim())
                    val scheme = uri.scheme?.lowercase()
                    if ((scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()) {
                        val intent = Intent(Intent.ACTION_VIEW, uri)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    } else {
                        Toast.makeText(context, tr("Недопустимая ссылка", "Invalid link"), Toast.LENGTH_SHORT).show()
                    }
                } catch (_: Exception) {
                    Toast.makeText(context, tr("Не удалось открыть ссылку", "Couldn't open link"), Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    changesSheet?.let { changes ->
        FileChangesSheet(
            changes = changes,
            onDismiss = { changesSheet = null }
        )
    }

    if (showCommandHelp) {
        SlashCommandHelpSheet(
            commands = allCommands,
            onDismiss = { showCommandHelp = false }
        )
    }

    statusSheet?.let { info ->
        CommandStatusSheet(
            info = info,
            onDismiss = { statusSheet = null }
        )
    }

    toolsSheet?.let { info ->
        CommandToolsSheet(
            info = info,
            onDismiss = { toolsSheet = null }
        )
    }

    if (showConnectionCheck) {
        ConnectionCheckDialog(
            providerName = provider?.name ?: tr("Провайдер не настроен", "No provider configured"),
            state = connectionState,
            onCheck = { viewModel.testConnection() },
            onOpenSettings = {
                showConnectionCheck = false
                onOpenSettings()
            },
            onDismiss = { showConnectionCheck = false }
        )
    }

    undoCandidate?.let { entry ->
        AlertDialog(
            onDismissRequest = { undoCandidate = null },
            title = {
                Text(
                    when {
                        entry.isMove -> tr("Отменить перемещение?", "Undo move?")
                        entry.isOverwrite -> tr("Вернуть прежнюю версию?", "Restore previous version?")
                        else -> tr("Вернуть из корзины?", "Restore from trash?")
                    }
                )
            },
            text = {
                Text(
                    buildString {
                        append(
                            if (entry.items.size == 1) {
                                entry.items.first().name
                            } else {
                                tr(
                                    PluralUtils.pluralize(
                                        entry.items.size, "объект", "объекта", "объектов"
                                    ),
                                    "${entry.items.size} items"
                                )
                            }
                        )
                        append("\n\n")
                        when {
                            entry.isMove ->
                                append(
                                    tr(
                                        "Объекты вернутся туда, откуда их взяли. Если место занято, файл получит новое имя.",
                                        "Items will return to their original location. If a path is taken, the file will be renamed."
                                    )
                                )
                            entry.isOverwrite ->
                                append(
                                    tr(
                                        "Прежнее содержимое файла будет записано поверх текущего. Текущий текст будет потерян.",
                                        "The previous file content will overwrite the current version. Current changes will be lost."
                                    )
                                )
                            else ->
                                append(
                                    tr(
                                        "Объекты вернутся на исходные места. Если место занято, файл получит новое имя.",
                                        "Items will return to their original locations. If a path is taken, the file will be renamed."
                                    )
                                )
                        }
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = entry.id
                        undoCandidate = null
                        viewModel.restoreFromTrash(id)
                    }
                ) {
                    Text(tr("Отменить", "Undo"))
                }
            },
            dismissButton = {
                TextButton(onClick = { undoCandidate = null }) {
                    Text(tr("Оставить", "Keep"))
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (winterThemeActive) {
            WinterSnowfallBackground(
                enabled = true,
                isEmptyChat = isEmptyChat,
                gustSignal = snowGustSignal,
                modifier = Modifier.fillMaxSize()
            )
        }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    val drawerInteractionSource = remember { MutableInteractionSource() }
                    IconButton(
                        onClick = onOpenDrawer,
                        interactionSource = drawerInteractionSource,
                        modifier = Modifier.bounceOnPress(drawerInteractionSource)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Menu,
                            contentDescription = tr("Чаты", "Chats"),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                title = {
                    // Название — как в списке провайдера: сначала ищем label
                    // выбранной модели, иначе форматируем raw ID. Логотип
                    // по-прежнему строится по raw ID внутри ModelChip.
                    val activeModelId = provider?.activeModel.orEmpty()
                    val activeModelLabel = provider?.models
                        ?.firstOrNull { it.id == activeModelId }
                        ?.label?.takeIf { it.isNotBlank() }
                    ModelChip(
                        providerId = provider?.id.orEmpty(),
                        providerName = provider?.name ?: tr("Провайдер", "Provider"),
                        providerBaseUrl = provider?.baseUrl.orEmpty(),
                        modelName = activeModelId.ifBlank { tr("модель не выбрана", "no model selected") },
                        displayName = activeModelLabel.orEmpty(),
                        hasKey = provider?.isReady == true,
                        isLoading = modelsLoadingFor != null,
                        effortState = effortState,
                        onSelectEffort = { viewModel.setReasoningEffort(it) },
                        onClick = { showModelPicker = true }
                    )
                },
                actions = {
                    val showSandboxBadge = sandboxWorkspaceFileCount > 0 && !appSettings.liveModeEnabled
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSandboxBadge,
                        enter = if (MotionSettings.enabled) {
                            fadeIn(MotionTokens.effectsFast()) + expandHorizontally(MotionTokens.spatialFast())
                        } else {
                            EnterTransition.None
                        },
                        exit = if (MotionSettings.enabled) {
                            fadeOut(MotionTokens.effectsFast()) + shrinkHorizontally(MotionTokens.spatialFast())
                        } else {
                            ExitTransition.None
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RunnerShapes.pill,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .clip(RunnerShapes.pill)
                                    .semantics(mergeDescendants = true) { role = Role.Button }
                                    .bounceClick(scaleDown = 0.92f) {
                                        showSandboxWorkspaceSheet = true
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = RunnerIcons.Terminal,
                                        contentDescription = tr("Файлы песочницы", "Sandbox workspace"),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = sandboxWorkspaceFileCount.toString(),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontSize = TypeScale.micro,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                    }
                    val showContextPill = !isEmptyChat && shouldShowContextBadge(contextUsage)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showContextPill,
                        enter = if (MotionSettings.enabled) {
                            fadeIn(MotionTokens.effectsFast()) + expandHorizontally(MotionTokens.spatialFast())
                        } else {
                            EnterTransition.None
                        },
                        exit = if (MotionSettings.enabled) {
                            fadeOut(MotionTokens.effectsFast()) + shrinkHorizontally(MotionTokens.spatialFast())
                        } else {
                            ExitTransition.None
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ContextUsageBadge(
                                usage = contextUsage,
                                onClick = { showContextSheet = true }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                    }
                    // Быстрое создание нового чата из шапки (стандарт современных чат-клиентов)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isEmptyChat && !isRunning,
                        enter = if (MotionSettings.enabled) {
                            fadeIn(MotionTokens.effectsFast()) + expandHorizontally(MotionTokens.spatialFast())
                        } else {
                            EnterTransition.None
                        },
                        exit = if (MotionSettings.enabled) {
                            fadeOut(MotionTokens.effectsFast()) + shrinkHorizontally(MotionTokens.spatialFast())
                        } else {
                            ExitTransition.None
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(accessibleTouchSize(36.dp))
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f))
                                    .bounceClick(scaleDown = 0.92f) {
                                        LiveAgentManager.reset()
                                        inputState.clear()
                                        viewModel.startNewChat()
                                    }
                                    .semantics(mergeDescendants = true) { role = Role.Button },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.Add,
                                    contentDescription = tr("Новый чат", "New chat"),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                    }
                    // Индикатор режима: без него отклонённые операции выглядят
                    // как поломка агента, а не как включённая пользователем защита.
                    // Кнопка переключения Live-режима (автопилот по экрану)
                    LiveModeTopButton(
                        isActive = appSettings.liveModeEnabled,
                        onClick = {
                            if (appSettings.liveModeEnabled) {
                                viewModel.updateAppSettings { copy(liveModeEnabled = false) }
                                LiveAgentManager.reset()
                            } else {
                                val hasAccessibility = RunnerAccessibilityService.isEnabled(context)
                                val hasOverlay = android.provider.Settings.canDrawOverlays(context)
                                if (hasAccessibility && hasOverlay) {
                                    viewModel.updateAppSettings { copy(liveModeEnabled = true) }
                                } else {
                                    showLivePermissionSheet = true
                                }
                            }
                        }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    androidx.compose.animation.AnimatedVisibility(
                        visible = appSettings.readOnlyMode,
                        enter = if (MotionSettings.enabled) {
                            fadeIn(MotionTokens.effectsFast()) + expandHorizontally(MotionTokens.spatialFast())
                        } else {
                            EnterTransition.None
                        },
                        exit = if (MotionSettings.enabled) {
                            fadeOut(MotionTokens.effectsFast()) + shrinkHorizontally(MotionTokens.spatialFast())
                        } else {
                            ExitTransition.None
                        }
                    ) {
                        ReadOnlyBadge()
                    }
                    // Отмена последней обратимой операции. Операция уже была
                    // подтверждена один раз, поэтому кнопка одна и без лишних тапов —
                    // но диалог нужен: одна запись может вернуть десятки файлов.
                    var lastVisibleUndo by remember { mutableStateOf(lastUndoable) }
                    if (lastUndoable != null) {
                        lastVisibleUndo = lastUndoable
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = lastUndoable != null,
                        enter = if (MotionSettings.enabled) {
                            fadeIn(MotionTokens.effectsFast()) + expandHorizontally(MotionTokens.spatialFast())
                        } else {
                            EnterTransition.None
                        },
                        exit = if (MotionSettings.enabled) {
                            fadeOut(MotionTokens.effectsFast()) + shrinkHorizontally(MotionTokens.spatialFast())
                        } else {
                            ExitTransition.None
                        }
                    ) {
                        lastVisibleUndo?.let { entry ->
                            val undoInteractionSource = remember { MutableInteractionSource() }
                            IconButton(
                                onClick = { undoCandidate = entry },
                                interactionSource = undoInteractionSource,
                                modifier = Modifier.bounceOnPress(undoInteractionSource)
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.Undo,
                                    contentDescription = tr("Отменить последнюю операцию", "Undo last action"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = when {
                        !winterThemeActive -> MaterialTheme.colorScheme.background
                        isEmptyChat -> Color.Transparent
                        else -> MaterialTheme.colorScheme.background.copy(alpha = 0.86f)
                    },
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        containerColor = Color.Transparent
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (appSettings.terminalAmbientEnabled && isEmptyChat && !appSettings.liveModeEnabled) {
                TerminalAmbientBackground(
                    enabled = true,
                    isLiveMode = false,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .consumeWindowInsets(paddingValues)
                    .imePadding()
            ) {
                AnimatedVisibility(
                    visible = appSettings.liveModeEnabled,
                    enter = MotionTokens.expandSectionEnter(),
                    exit = MotionTokens.expandSectionExit()
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        shape = RunnerShapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr(
                                    "Live-режим: агент видит экран и выполняет жесты автономно",
                                    "Live mode: agent sees your screen and acts autonomously"
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                AnimatedVisibility(
                    visible = isAutomationBuilderMode && !appSettings.liveModeEnabled,
                    enter = MotionTokens.expandSectionEnter(),
                    exit = MotionTokens.expandSectionExit()
                ) {
                    val editName = automationBuilderTargetRuleName
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RunnerShapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (!editName.isNullOrBlank()) {
                                    tr("Правка: $editName", "Editing: $editName")
                                } else {
                                    tr(
                                        "Конструктор правил · агент соберёт автоматизацию по описанию",
                                        "Rule builder · agent configures automations from your prompt"
                                    )
                                },
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RunnerShapes.pill,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = onOpenAutomations
                            ) {
                                Text(
                                    text = "/auto",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = TypeScale.micro,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                shape = RunnerShapes.pill,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = { viewModel.exitAutomationBuilderMode() }
                            ) {
                                Text(
                                    text = tr("Выйти", "Exit"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = TypeScale.micro,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                AnimatedContent(
                    targetState = isEmptyChat,
                    transitionSpec = { MotionTokens.contentSwapTransition() },
                    modifier = Modifier.weight(1f),
                    label = "chat_empty_vs_feed"
                ) { empty ->
                if (empty) {
                    if (isAutomationBuilderMode) {
                        AutomationBuilderEmptyState(
                            targetRuleName = automationBuilderTargetRuleName,
                            onSuggestion = { inputState.setText(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (appSettings.chatClassicLook) {
                        ClassicEmptyChatState(
                            settings = appSettings,
                            sessionId = currentSessionId,
                            hasStoragePermission = hasStoragePermission,
                            onSuggestion = { inputState.setText(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        EmptyChatState(
                            settings = appSettings,
                            hasStoragePermission = hasStoragePermission,
                            onSuggestion = { inputState.setText(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(
                        LocalDensity provides Density(
                            LocalDensity.current.density,
                            LocalDensity.current.fontScale * appSettings.textScale
                        ),
                        LocalInlineUiHost provides InlineUiHost(
                            enabled = true,
                            isRunning = isRunning,
                            onSendMessage = { prompt -> viewModel.sendMessage(prompt) },
                            onOpenPreview = { source -> previewSource = source },
                            activeWebViewKey = activeInlineWebViewKey,
                            onActivateWebView = { key -> activeInlineWebViewKey = key }
                        )
                    ) {
                        // Серии одинаковых вызовов схлопываем в один аккордеон,
                        // чтобы «Выполняю команду...» не захламляли экран.
                        val lastUserMessageId = remember(messages) { findLastUserMessageId(messages) }
                        val lastUserTimestamp = remember(messages) {
                            messages.lastOrNull { it.role == MessageRole.USER }?.timestamp ?: 0L
                        }
                        val lastAssistantMessageId = remember(messages) {
                            messages.lastOrNull { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }?.id
                        }
                        val canShowFollowUps = !isRunning && streamingText.isNullOrBlank() &&
                                pendingPlan == null && pendingConfirmation == null &&
                                appSettings.showFollowUpSuggestions
                        val feedBackground = MaterialTheme.colorScheme.background
                        Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .nestedScroll(dismissImeOnScrollUp),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 56.dp),
                            verticalArrangement = Arrangement.spacedBy(Spacing.md)
                        ) {
                            items(
                                chatItems,
                                key = {
                                    when (it) {
                                        is ChatListItem.Single -> it.message.id
                                        is ChatListItem.TaskActivity ->
                                            "turn_${it.turnId.ifBlank { "start" }}_${it.messages.first().id}"
                                    }
                                }
                            ) { item ->
                                // Никакого animateItemPlacement: на каждом
                                // шаге агента он превращал ленту в дергающийся
                                // список. Стабильные ключи важнее анимации.
                                Box {
                                    when (item) {
                                        is ChatListItem.Single -> MessageItem(
                                            message = item.message,
                                            isLastUserMessage = item.message.id == lastUserMessageId,
                                            isLastAssistantMessage = (item.message.id == lastAssistantMessageId) && canShowFollowUps,
                                            // Старые ответы остаются финальными и
                                            // во время нового хода. Внутри активного
                                            // хода кнопок нет до его завершения.
                                            isFinalAnswer = item.message.role == MessageRole.ASSISTANT &&
                                                    (
                                                            item.message.timestamp < lastUserTimestamp ||
                                                                    (!isRunning && streamingText.isBlank())
                                                            ),
                                            onFollowUpClick = { prompt -> viewModel.sendMessage(prompt) },
                                            showToolDetails = appSettings.showToolDetails,
                                            showStats = appSettings.showStats,
                                            classicLook = appSettings.chatClassicLook,
                                            planAwaitingId = pendingPlan?.id,
                                            isSpeaking = isSpeaking,
                                            activeUtteranceId = activeUtteranceId,
                                            onToggleSpeak = { id, text -> viewModel.toggleSpeakMessage(id, text) },
                                            onApprovePlan = { viewModel.resolvePlan(true) },
                                            onRejectPlan = { viewModel.resolvePlan(false) },
                                            onEditMessage = { inputState.setText(it) },
                                            canFork = !isRunning,
                                            onForkMessage = { viewModel.forkFromMessage(it) },
                                            onRetryMessage = {
                                                viewModel.retryFromUserMessage(
                                                    it,
                                                    forceSearch = inputState.webSearch,
                                                    forceThinking = if (effortState.isSupported) false else inputState.think
                                                )
                                            },
                                            onUndoTrash = { viewModel.restoreFromTrash(it) },
                                            onOpenPreview = { previewSource = it },
                                            onOpenSources = { sourcesSheet = it },
                                            onOpenUserActions = { userMessageActionTarget = it },
                                            onOpenImagePreview = { paths, idx -> lightboxImages = paths to idx },
                                            onAction = { action ->
                                                when (action) {
                                                    MessageAction.OPEN_SETTINGS -> onOpenSettings()
                                                    MessageAction.OPEN_PROVIDER -> onOpenProvider(activeProviderId.ifBlank { null })
                                                    MessageAction.OPEN_MODELS -> showModelPicker = true
                                                    MessageAction.GRANT_STORAGE -> onOpenStorageSettings()
                                                    MessageAction.EXECUTE_DRY_RUN -> viewModel.confirmDryRun()
                                                    MessageAction.TEST_CONNECTION -> {
                                                        showConnectionCheck = true
                                                        viewModel.testConnection()
                                                    }
                                                    MessageAction.RETRY_OTHER_PROVIDER -> {
                                                        val alternatives = viewModel.alternativeReadyProviders()
                                                        when {
                                                            alternatives.size == 1 -> {
                                                                val alt = alternatives.first()
                                                                val started = viewModel.retryLastUserOnProvider(
                                                                    providerId = alt.id,
                                                                    forceSearch = inputState.webSearch,
                                                                    forceThinking = if (effortState.isSupported) false else inputState.think
                                                                )
                                                                if (started) {
                                                                    Toast.makeText(
                                                                        context,
                                                                        tr("Повторяю через ${alt.name}…", "Retrying with ${alt.name}…"),
                                                                        Toast.LENGTH_SHORT
                                                                    ).show()
                                                                }
                                                            }
                                                            alternatives.size > 1 -> {
                                                                retryProviderChoices = alternatives
                                                            }
                                                            else -> {
                                                                Toast.makeText(
                                                                    context,
                                                                    tr(
                                                                        "Настройте ещё одного провайдера для быстрого повтора",
                                                                        "Add another provider for quick retry"
                                                                    ),
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                                onOpenSettings()
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        )

                                        is ChatListItem.TaskActivity -> TaskActivityCard(
                                            messages = item.messages,
                                            showDetails = appSettings.showToolDetails,
                                            showStats = appSettings.showStats,
                                            classicLook = appSettings.chatClassicLook,
                                            planAwaitingId = pendingPlan?.id,
                                            isRunning = isRunning,
                                            isActiveTurn = isRunning && (
                                                    item.turnId == lastUserMessageId ||
                                                            (lastUserMessageId == null && item === chatItems.lastOrNull())
                                                    ),
                                            isStreamingAnswer = hasStreaming,
                                            onUndoTrash = { viewModel.restoreFromTrash(it) },
                                            onOpenPreview = { previewSource = it },
                                            onOpenSources = { sourcesSheet = it },
                                            onOpenChanges = { changesSheet = it },
                                            onOpenImagePreview = { paths, idx -> lightboxImages = paths to idx },
                                            onApprovePlan = { viewModel.resolvePlan(true) },
                                            onRejectPlan = { viewModel.resolvePlan(false) }
                                        )
                                    }
                                }
                            }

                            if (showFeedGeneratingRow) {
                                item(key = "generating_feed_status") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    ) {
                                        AgentStatusIndicator(
                                            status = currentStatus,
                                            startedAt = if (liveState.isExecuting) null else streamStartedAt,
                                            markSize = 28.dp,
                                            height = 40.dp,
                                            horizontalPadding = 0.dp
                                        )
                                        if (streamingReasoning.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            LiveReasoningBlock(
                                                reasoning = streamingReasoning,
                                                classicLook = false
                                            )
                                        }
                                    }
                                }
                            }

                            if (streamingText.isNotBlank()) {
                                item(key = "streaming") {
                                    StreamingBubble(
                                        text = streamingText,
                                        classicLook = appSettings.chatClassicLook
                                    )
                                }
                            }

                            item(key = "bottom_anchor") {
                                Spacer(modifier = Modifier.height(1.dp))
                            }
                        }
                        // Мягкий вертикальный edge-fade: сообщения плавно растворяются у шапки и над полем ввода
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(feedBackground, Color.Transparent)
                                    )
                                )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, feedBackground)
                                    )
                                )
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !stickToBottom && chatItems.isNotEmpty(),
                            enter = MotionTokens.floatingRevealEnter(),
                            exit = MotionTokens.floatingRevealExit(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                        ) {
                            ScrollToBottomButton(
                                onClick = {
                                    stickToBottom = true
                                    scope.launch {
                                        listState.scrollToItemRespectingMotion(bottomAnchorIndex)
                                    }
                                }
                            )
                        }
                        }
                    }
                }
                }
            }

            var pendingCrashReport by remember { mutableStateOf(CrashReportManager.hasPendingCrashReport(context)) }
            AnimatedVisibility(
                visible = pendingCrashReport,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                CrashReportBanner(
                    onCopy = {
                        val report = CrashReportManager.getPendingCrashReport(context)
                        if (report != null) {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText(tr("Отчёт о сбое Runner", "Runner crash report"), report))
                            Toast.makeText(
                                context,
                                tr("Отчёт о сбое скопирован в буфер", "Crash report copied"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        CrashReportManager.clearPendingCrashReport(context)
                        pendingCrashReport = false
                    },
                    onDismiss = {
                        CrashReportManager.clearPendingCrashReport(context)
                        pendingCrashReport = false
                    }
                )
            }

            AnimatedVisibility(
                visible = !hasStoragePermission,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                PermissionBanner(onOpenSettings = onOpenStorageSettings)
            }

            AnimatedVisibility(
                visible = appSettings.chatClassicLook && showBottomStatus,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Column {
                    AgentStatusIndicator(
                        status = currentStatus,
                        startedAt = if (liveState.isExecuting) null else streamStartedAt
                    )
                    if (streamingText.isBlank() && streamingReasoning.isNotBlank()) {
                        LiveReasoningBlock(
                            reasoning = streamingReasoning,
                            classicLook = appSettings.chatClassicLook
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = liveState.isExecuting,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                LiveTaskStrip(
                    state = liveState,
                    startedAt = streamStartedAt,
                    onOpenActivity = {
                        if (chatItems.isNotEmpty()) {
                            scope.launch {
                                listState.scrollToItemRespectingMotion(chatItems.lastIndex)
                            }
                        }
                    },
                    onStop = { viewModel.stopGeneration() }
                )
            }

            var lastPendingConfirmation by remember { mutableStateOf(pendingConfirmation) }
            if (pendingConfirmation != null) {
                lastPendingConfirmation = pendingConfirmation
            }
            AnimatedVisibility(
                visible = confirmationCollapsed && pendingConfirmation != null,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                lastPendingConfirmation?.let { request ->
                    PendingConfirmationBar(
                        request = request,
                        onExpand = { confirmationCollapsed = false },
                        onConfirm = {
                            viewModel.resolveConfirmation(true, null, false)
                        },
                        onReject = { viewModel.resolveConfirmation(false) }
                    )
                }
            }

            var lastMemoryBanner by remember { mutableStateOf<MemorySavedBanner?>(null) }
            if (recentMemoryBanner != null) {
                lastMemoryBanner = recentMemoryBanner
            }
            LaunchedEffect(recentMemoryBanner?.eventId) {
                val activeId = recentMemoryBanner?.eventId ?: return@LaunchedEffect
                delay(12_000L)
                if (recentMemoryBanner?.eventId == activeId) {
                    viewModel.dismissMemoryBanner()
                }
            }
            AnimatedVisibility(
                visible = recentMemoryBanner != null,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                lastMemoryBanner?.let { banner ->
                    MemorySavedBannerBar(
                        banner = banner,
                        onOpenMemory = {
                            viewModel.dismissMemoryBanner()
                            onOpenMemory()
                        },
                        onUndo = {
                            viewModel.undoSavedMemory(banner)
                            Toast.makeText(
                                context,
                                tr("Сохранение в память отменено", "Memory entry undone"),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onDismiss = { viewModel.dismissMemoryBanner() }
                    )
                }
            }

            var lastAutomationBanner by remember { mutableStateOf<AutomationSavedBanner?>(null) }
            if (recentAutomationBanner != null) {
                lastAutomationBanner = recentAutomationBanner
            }
            LaunchedEffect(recentAutomationBanner?.eventId, recentAutomationBanner?.missingPermission) {
                val activeBanner = recentAutomationBanner ?: return@LaunchedEffect
                if (activeBanner.missingPermission != null) return@LaunchedEffect
                delay(30_000L)
                if (recentAutomationBanner?.eventId == activeBanner.eventId) {
                    viewModel.dismissAutomationBanner()
                }
            }
            AnimatedVisibility(
                visible = recentAutomationBanner != null,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                lastAutomationBanner?.let { banner ->
                    AutomationSavedBannerBar(
                        banner = banner,
                        isTesting = banner.ruleId in automationTestingIds,
                        onTest = {
                            viewModel.testAutomationRule(banner.ruleId, bypassConditions = true) { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenAutomations = {
                            viewModel.dismissAutomationBanner()
                            onOpenAutomations()
                        },
                        onFixPermission = { kind ->
                            when (kind) {
                                AutomationPolicy.MissingPermissionKind.ACCESSIBILITY -> {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                }
                                AutomationPolicy.MissingPermissionKind.NOTIFICATION_LISTENER -> {
                                    RunnerNotificationListenerService.openSettings(context)
                                }
                                AutomationPolicy.MissingPermissionKind.BLUETOOTH_CONNECT -> {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        autoBtPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    }
                                }
                                AutomationPolicy.MissingPermissionKind.POST_NOTIFICATIONS -> {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        autoNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        }
                                    }
                                }
                                AutomationPolicy.MissingPermissionKind.EXACT_ALARMS -> {
                                    AutomationRuntime.openExactAlarmSettings(context)
                                }
                                AutomationPolicy.MissingPermissionKind.BATTERY_OPTIMIZATION -> {
                                    AutomationRuntime.openBatteryOptimizationSettings(context)
                                }
                            }
                        },
                        onDismiss = { viewModel.dismissAutomationBanner() }
                    )
                }
            }

            AnimatedVisibility(
                visible = queuedMessages.isNotEmpty(),
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                QueuedMessagesBar(
                    items = queuedMessages,
                    isRunning = isRunning,
                    onRemove = { viewModel.removeQueuedMessage(it) },
                    onRunNow = { viewModel.runNextQueuedMessageNow() }
                )
            }

            ChatInputBar(
                inputState = inputState,
                isRunning = isRunning,
                isListening = isListening,
                rmsLevel = rmsLevel,
                sendOnEnter = appSettings.sendOnEnter,
                placeholder = when {
                    appSettings.liveModeEnabled -> tr("Что сделать на экране…", "What should I do on screen…")
                    isAutomationBuilderMode && !automationBuilderTargetRuleName.isNullOrBlank() ->
                        tr("Что поменять в правиле…", "What should change in this rule…")
                    isAutomationBuilderMode -> tr("Опишите правило…", "Describe a rule…")
                    else -> tr("Задать задачу…", "Ask anything…")
                },
                isLiveMode = appSettings.liveModeEnabled,
                workingDir = appSettings.defaultWorkingDir,
                autoApproveInWorkingDir = appSettings.autoApproveInWorkingDir,
                winterThemeActive = winterThemeActive,
                winterSendPulse = snowGustSignal,
                onOpenFolderSheet = { showFolderSheet = true },
                onQueue = { text, images, files ->
                    if (winterThemeActive) snowGustSignal++
                    viewModel.enqueueMessage(
                        prompt = text,
                        images = images,
                        files = files,
                        forceSearch = inputState.webSearch,
                        forceThinking = if (effortState.isSupported) false else inputState.think
                    )
                },
                onSend = { text, images, files ->
                    if (winterThemeActive) snowGustSignal++
                    val started = viewModel.sendMessage(
                        text,
                        images,
                        forceSearch = inputState.webSearch,
                        forceThinking = if (effortState.isSupported) false else inputState.think,
                        files = files
                    )
                    if (started && appSettings.liveModeEnabled) {
                        dismissImeAndMoveToBack()
                    }
                    started
                },
                onStop = { viewModel.stopGeneration() },
                thinkActiveOverride = if (effortState.isSupported) effortState.showPill else null,
                onToggleThinkOverride = if (effortState.isSupported) {
                    {
                        when {
                            !effortState.showPill -> viewModel.enableReasoningEffort()
                            effortState.canDisable -> viewModel.setReasoningEffort(ReasoningEffort.NONE)
                            else -> showInputEffortMenu = true
                        }
                    }
                } else {
                    null
                },
                onLongClickThink = if (effortState.isSupported) {
                    { showInputEffortMenu = true }
                } else {
                    null
                },
                thinkMenu = if (effortState.isSupported) {
                    {
                        ReasoningEffortMenu(
                            expanded = showInputEffortMenu,
                            supportedEfforts = effortState.supportedEfforts,
                            activeEffort = effortState.activeEffort,
                            isMandatory = effortState.isMandatory,
                            onSelect = { selected ->
                                viewModel.setReasoningEffort(selected)
                            },
                            onDismiss = { showInputEffortMenu = false }
                        )
                    }
                } else {
                    null
                },
                commands = allCommands,
                onCommand = { command, args -> runSlashCommand(command, args) },
                onStartListening = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        viewModel.startVoiceInput(
                            onPartialResult = { partial -> inputState.setText(partial) },
                            onFinalResult = { final -> inputState.setText(final) },
                            onError = { error -> Toast.makeText(context, error, Toast.LENGTH_SHORT).show() },
                            initialText = inputState.text,
                            onPolishedResult = { rawFinal, polished ->
                                if (inputState.text == rawFinal) {
                                    inputState.setText(polished)
                                }
                            }
                        )
                    } else {
                        dismissIme()
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onStopListening = { viewModel.stopVoiceInput() },
                onCancelListening = { viewModel.cancelVoiceInput() }
            )
        }
        }
    }
    }
}

/** Человекочитаемое имя модели: отсекает префиксы models/, вендоров и технические суффиксы. */
fun formatModelName(raw: String): String {
    if (raw.isBlank() ||
        raw.equals("модель не выбрана", ignoreCase = true) ||
        raw.equals("no model selected", ignoreCase = true)
    ) {
        return tr("Выбрать модель", "Select model")
    }
    var name = raw.trim()
    if (name.startsWith("models/")) {
        name = name.removePrefix("models/")
    }
    if (name.contains('/')) {
        name = name.substringAfter('/')
    }
    name = name.removeSuffix(":free")
    name = name.removeSuffix("-instruct")
    name = name.removeSuffix("-versatile")
    name = name.removeSuffix("-preview")
    name = name.removeSuffix("-latest")

    val parts = name.split('-', '_', ' ').filter { it.isNotBlank() }
    val formatted = parts.map { part ->
        when (part.lowercase()) {
            "gpt" -> "GPT"
            "llama" -> "Llama"
            "gemini" -> "Gemini"
            "claude" -> "Claude"
            "deepseek" -> "DeepSeek"
            "qwen" -> "Qwen"
            "mistral" -> "Mistral"
            "flash" -> "Flash"
            "lite" -> "Lite"
            "pro" -> "Pro"
            "mini" -> "Mini"
            "oss" -> "OSS"
            else -> {
                if (part.matches(Regex("^[0-9]+[bB]$"))) {
                    part.uppercase()
                } else if (part.matches(Regex("^[0-9]+o$"))) {
                    part
                } else {
                    part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                }
            }
        }
    }.joinToString(" ")

    return formatted.ifBlank { raw }
}

/**
 * Компактный чип-селектор модели в шапке в стиле Codex:
 * [логотип + имя модели ⌄] и (только если модель поддерживает Effort и уровень != None)
 * интегрированный правый сегмент [полоски + High] с быстрым меню уровней.
 */
@Composable
private fun ModelChip(
    providerId: String,
    providerName: String,
    modelName: String,
    hasKey: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    /** Готовое название из списка провайдера; пусто — форматируем modelName. */
    displayName: String = "",
    providerBaseUrl: String = "",
    effortState: ResolvedReasoningEffort = ResolvedReasoningEffort.Unsupported,
    onSelectEffort: (ReasoningEffort) -> Unit = {}
) {
    val isEnglish = AppLocale.isEnglish
    val cleanModel = remember(displayName, modelName, isEnglish) {
        val raw = displayName.ifBlank { modelName }
        formatModelName(raw)
    }
    val brandLogo = remember(modelName, providerId, providerName, providerBaseUrl) {
        ProviderLogos.forModelOrProvider(
            modelId = modelName,
            providerId = providerId,
            providerName = providerName,
            baseUrl = providerBaseUrl
        )
    }
    val brandMonogram = remember(modelName, providerName, providerBaseUrl) {
        ProviderLogos.monogramFor(
            modelId = modelName,
            providerName = providerName,
            baseUrl = providerBaseUrl
        )
    }

    val showEffort = effortState.showPill
    var showEffortMenu by remember { mutableStateOf(false) }
    var lastVisibleEffort by remember { mutableStateOf<ReasoningEffort?>(null) }
    if (effortState.activeEffort != null && effortState.activeEffort != ReasoningEffort.NONE) {
        lastVisibleEffort = effortState.activeEffort
    }
    if (!effortState.isSupported && showEffortMenu) {
        showEffortMenu = false
    }

    val winterThemeActive = LocalWinterThemeActive.current
    Row(
        modifier = Modifier
            .clip(RunnerShapes.pill)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f))
            .winterFrostCorners(
                enabled = winterThemeActive,
                cornerRadius = 22.dp,
                corners = FrostCorners.TOP,
                intensity = 0.85f
            )
            .heightIn(min = accessibleMinHeight())
            .animateContentSize(animationSpec = MotionTokens.spatialFast()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .semantics(mergeDescendants = true) { role = Role.Button }
                .bounceClick(scaleDown = 0.96f, onClick = onClick)
                .padding(
                    start = 11.dp,
                    end = if (showEffort) 7.dp else 11.dp,
                    top = 6.dp,
                    bottom = 6.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandLogoOrMonogram(
                logo = brandLogo,
                monogram = brandMonogram,
                tint = when {
                    !hasKey -> StatusWarning
                    brandLogo != null -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.primary
                },
                iconSize = 15.dp,
                fontSize = 9.5.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            AnimatedContent(
                targetState = cleanModel,
                transitionSpec = { MotionTokens.sharedAxisTitleTransition(forward = true) },
                label = "model_chip_name",
                modifier = Modifier.weight(1f, fill = false)
            ) { animatedModel ->
                Text(
                    text = animatedModel,
                    color = if (hasKey) MaterialTheme.colorScheme.onSurface else StatusWarning,
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(3.dp))
            AnimatedContent(
                targetState = isLoading,
                transitionSpec = { MotionTokens.iconSwapTransition() },
                label = "model_chip_loading"
            ) { loading ->
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.6.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = RunnerIcons.KeyboardArrowDown,
                        contentDescription = tr("Выбрать модель", "Select model"),
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showEffort,
            enter = if (MotionSettings.enabled) {
                fadeIn(MotionTokens.effectsFast()) + expandHorizontally(MotionTokens.spatialFast())
            } else {
                EnterTransition.None
            },
            exit = if (MotionSettings.enabled) {
                fadeOut(MotionTokens.effectsFast()) + shrinkHorizontally(MotionTokens.spatialFast())
            } else {
                ExitTransition.None
            }
        ) {
            val effort = effortState.activeEffort?.takeIf { it.isActive }
                ?: lastVisibleEffort
                ?: return@AnimatedVisibility
            val effortTint = effortTintColor(effort)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(0.8.dp)
                        .height(14.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
                )
                Box {
                    Row(
                        modifier = Modifier
                            .semantics(mergeDescendants = true) { role = Role.Button }
                            .bounceClick(scaleDown = 0.94f) { showEffortMenu = true }
                            .padding(start = 8.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EffortLevelBars(
                            activeBars = effort.bars,
                            activeColor = effortTint,
                            inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = effort.shortLabel,
                            color = effortTint,
                            fontSize = TypeScale.caption,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }

    ReasoningEffortMenu(
        expanded = showEffortMenu,
        supportedEfforts = effortState.supportedEfforts,
        activeEffort = effortState.activeEffort,
        isMandatory = effortState.isMandatory,
        onSelect = { selected -> onSelectEffort(selected) },
        onDismiss = { showEffortMenu = false }
    )
}


/**
 * Пустой чат: спокойная центрированная типографика и ряд подсказок
 * над полем ввода. Никаких случайных приветствий и градиентных
 * заставок, которые мешают начать работу.
 */
@Composable
private fun EmptyChatState(
    settings: AppSettings,
    hasStoragePermission: Boolean = false,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLive = settings.liveModeEnabled
    val liveContext = LocalContext.current
    val liveHints = rememberLiveEmptyHints(
        hasStoragePermission = hasStoragePermission,
        isLiveMode = isLive
    )

    val defaultSuggestions = listOf(
        EmptyStateSuggestion(
            icon = RunnerIcons.Delete,
            title = tr("Найти мусор", "Clean junk"),
            prompt = tr(
                "Найди мусор: кэш, пустые папки и временные файлы",
                "Find junk files: cache, empty folders, and temporary files"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.VideoLibrary,
            title = tr("Тяжёлые файлы", "Large files"),
            prompt = tr(
                "Найди файлы тяжелее 50 МБ: видео, архивы и загрузки",
                "Find files larger than 50 MB: videos, archives, and downloads"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.FolderOpen,
            title = tr("Разобрать Download", "Sort Downloads"),
            prompt = tr(
                "Разбери папку Download: архивы и свежие файлы",
                "Organize the Download folder: archives and recent files"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.ContentPaste,
            title = tr("Буфер обмена", "Clipboard"),
            prompt = tr("Прочитай буфер обмена", "Read the clipboard")
        )
    )

    val liveSuggestions = listOf(
        EmptyStateSuggestion(
            icon = RunnerIcons.Visibility,
            title = tr("Что на экране?", "What's on screen?"),
            prompt = tr(
                "Посмотри на экран и подробно опиши, что сейчас открыто",
                "Look at the screen and describe what's currently open"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.Settings,
            title = tr("Настройки системы", "System settings"),
            prompt = tr(
                "Открой настройки телефона и проверь статус сети",
                "Open phone settings and check network status"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.Telegram,
            title = tr("Поиск в Telegram", "Search Telegram"),
            prompt = tr(
                "Открой Telegram и найди последний чат",
                "Open Telegram and find the latest chat"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.Info,
            title = tr("Проверить заряд и сеть", "Battery & Wi-Fi"),
            prompt = tr(
                "Проверь уровень заряда батареи и статус Wi-Fi",
                "Check battery level and Wi-Fi status"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.Public,
            title = tr("Погода в браузере", "Check weather"),
            prompt = tr(
                "Открой браузер и найди прогноз погоды на сегодня",
                "Open the browser and check today's weather forecast"
            )
        )
    )

    val allSuggestions: List<EmptyStateSuggestion> = if (isLive) {
        liveSuggestions
    } else {
        val custom = deduplicateCustomPrompts(
            defaultPrompts = defaultSuggestions.map { it.prompt },
            customPrompts = settings.customPromptSuggestions
        ).map { promptText ->
            EmptyStateSuggestion(
                icon = RunnerIcons.ChatBubble,
                title = if (promptText.length > 24) {
                    promptText.take(24).trimEnd() + "…"
                } else {
                    promptText
                },
                prompt = promptText
            )
        }
        mergeWithLiveHints(liveHints, defaultSuggestions, custom)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.weight(1f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Спокойный знак вместо крупного градиентного логотипа:
            // пустой чат не должен выглядеть как рекламный экран.
            Text(
                text = "RUNNER",
                fontFamily = GoogleSans,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp
            )
            Spacer(modifier = Modifier.height(18.dp))
            AnimatedContent(
                targetState = isLive,
                transitionSpec = { MotionTokens.contentSwapTransition() },
                label = "empty_state_mode_copy"
            ) { live ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (live) {
                            tr("Что сделать на экране?", "What should I do on screen?")
                        } else {
                            tr("Чем помочь?", "What can I help with?")
                        },
                        fontFamily = GoogleSansDisplay,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.4).sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (live) {
                            tr("Агент видит экран и выполняет действия", "The agent sees your screen and takes actions")
                        } else {
                            tr("Файлы, команды, поиск и память в одном чате", "Files, commands, search, and memory in one chat")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.body,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        if (settings.showPromptSuggestions && allSuggestions.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(allSuggestions, key = { (it.liveHintKind?.name ?: "") + "_" + it.title + "_" + it.prompt }) { suggestion ->
                    EmptyStateChip(
                        suggestion = suggestion,
                        onClick = {
                            val resolved = if (suggestion.liveHintKind == LiveHintKind.CLIPBOARD_URL) {
                                ContextualSuggestions.resolveClipboardUrlPrompt(liveContext, suggestion.prompt)
                            } else {
                                suggestion.prompt
                            }
                            onSuggestion(resolved)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun AutomationBuilderEmptyState(
    targetRuleName: String? = null,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isEditing = !targetRuleName.isNullOrBlank()
    val builderSuggestions = if (isEditing) {
        listOf(
            EmptyStateSuggestion(
                icon = RunnerIcons.Schedule,
                title = tr("Изменить время", "Change time"),
                prompt = tr("Перенеси время запуска этого правила на ", "Change this rule's trigger time to ")
            ),
            EmptyStateSuggestion(
                icon = RunnerIcons.Tune,
                title = tr("Добавить условие", "Add condition"),
                prompt = tr("Добавь к этому правилу условие: только по будням", "Add a condition to this rule: weekdays only")
            ),
            EmptyStateSuggestion(
                icon = RunnerIcons.Add,
                title = tr("Добавить действие", "Add action"),
                prompt = tr("Добавь к этому правилу ещё одно действие: ", "Add another action to this rule: ")
            ),
            EmptyStateSuggestion(
                icon = RunnerIcons.PlayArrow,
                title = tr("Протестировать", "Test rule"),
                prompt = tr("Протестируй это правило сейчас", "Test this rule now")
            )
        )
    } else {
        listOf(
            EmptyStateSuggestion(
                icon = RunnerIcons.Schedule,
                title = tr("Ночной режим", "Night mode"),
                prompt = tr(
                    "Каждый день в 23:00 ставь яркость на 15% и включай Не беспокоить",
                    "Every day at 23:00 set brightness to 15% and turn on Do Not Disturb"
                )
            ),
            EmptyStateSuggestion(
                icon = RunnerIcons.GraphicEq,
                title = tr("В машине по BT", "Car Bluetooth"),
                prompt = tr(
                    "Когда подключаюсь к Bluetooth в машине, ставь громкость медиа на 80% и открывай навигатор",
                    "When my car Bluetooth connects, set media volume to 80% and open navigation"
                )
            ),
            EmptyStateSuggestion(
                icon = RunnerIcons.ChatBubble,
                title = tr("Важные пуши", "Urgent alerts"),
                prompt = tr(
                    "Если приходит уведомление из Telegram со словами срочно или код, озвучивай его вслух",
                    "When a Telegram notification contains urgent or code, read it aloud"
                )
            ),
            EmptyStateSuggestion(
                icon = RunnerIcons.Lightbulb,
                title = tr("Утренний план", "Morning briefing"),
                prompt = tr(
                    "Каждый будний день в 8:30 проверяй мой календарь и присылай короткий план дня",
                    "Every weekday at 8:30 check my calendar and send a short daily summary"
                )
            )
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.weight(1f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (isEditing) {
                    tr("ПРАВКА ПРАВИЛА", "EDIT RULE")
                } else {
                    tr("КОНСТРУКТОР ПРАВИЛ", "RULE BUILDER")
                },
                fontFamily = GoogleSans,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = if (isEditing) {
                    targetRuleName.orEmpty()
                } else {
                    tr("Что автоматизируем?", "What should we automate?")
                },
                fontFamily = GoogleSansDisplay,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.4).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isEditing) {
                    tr(
                        "Опиши словами или голосом, что поменять: время, триггер, условия или действия.",
                        "Describe by text or voice what to change: time, trigger, conditions, or actions."
                    )
                } else {
                    tr(
                        "Опиши правило словами или голосом: когда запускать и что делать. Агент сам подберёт настройки.",
                        "Describe the rule by text or voice: when it runs and what it does. The agent will configure it."
                    )
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.body,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(builderSuggestions, key = { "auto_builder_${isEditing}_" + it.title }) { suggestion ->
                EmptyStateChip(
                    suggestion = suggestion,
                    onClick = { onSuggestion(suggestion.prompt) }
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

/**
 * Прежний пустой экран. Включается тумблером «Классический вид чата»:
 * случайное приветствие, крупный знак и мягкое появление.
 */
private val CLASSIC_GREETING_TEMPLATES = listOf(
    "Чем заняться?",
    "Готов к работе",
    "Что делаем сегодня?",
    "Жду задачу",
    "Готов выполнять",
    "Какой план?",
    "В вашем распоряжении",
    "Система в строю",
    "На связи",
    "Слушаю вас",
    "Что оптимизируем?",
    "Разберёмся с файлами?",
    "Готов к запуску",
    "Терминал наготове",
    "Что запустим?"
)

private val CLASSIC_LIVE_GREETING_TEMPLATES = listOf(
    "Что сделать на экране?",
    "Автопилот наготове",
    "Какое приложение открыть?",
    "Что найти или нажать?",
    "Жду задачу по экрану",
    "Готов к действиям в системе"
)

private val CLASSIC_GREETING_TEMPLATES_EN = listOf(
    "What's the plan?",
    "Ready",
    "What can I help with?",
    "Standing by",
    "Ready to run",
    "Where do we start?",
    "At your command",
    "Systems ready",
    "Online",
    "Listening",
    "What are we building?",
    "Need help with files?",
    "Ready to go",
    "Terminal ready",
    "What's next?"
)

private val CLASSIC_LIVE_GREETING_TEMPLATES_EN = listOf(
    "What should I do on screen?",
    "Autopilot ready",
    "Which app should I open?",
    "What should I find or tap?",
    "Ready for screen tasks",
    "Ready to navigate"
)

@Composable
private fun ClassicEmptyChatState(
    settings: AppSettings,
    sessionId: String?,
    hasStoragePermission: Boolean = false,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLive = settings.liveModeEnabled
    val isEnglish = AppLocale.isEnglish
    val liveContext = LocalContext.current
    val liveHints = rememberLiveEmptyHints(
        hasStoragePermission = hasStoragePermission,
        isLiveMode = isLive
    )
    val templates = if (isLive) {
        if (isEnglish) CLASSIC_LIVE_GREETING_TEMPLATES_EN else CLASSIC_LIVE_GREETING_TEMPLATES
    } else {
        if (isEnglish) CLASSIC_GREETING_TEMPLATES_EN else CLASSIC_GREETING_TEMPLATES
    }
    val greetingIndex = remember(sessionId, isLive) {
        templates.indices.random()
    }
    val greeting = templates[greetingIndex % templates.size]

    val context = LocalContext.current
    var resumeTrigger by remember { mutableStateOf(0) }
    val activity = context as? androidx.activity.ComponentActivity
    DisposableEffect(activity) {
        if (activity == null) return@DisposableEffect onDispose {}
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                resumeTrigger++
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
        }
    }

    val titleAlpha = remember { Animatable(0f) }
    val titleOffsetY = remember { Animatable(14f) }
    val titleScale = remember { Animatable(0.96f) }
    val greetingAlpha = remember { Animatable(0f) }
    val greetingOffsetY = remember { Animatable(10f) }

    LaunchedEffect(sessionId, resumeTrigger, MotionSettings.enabled) {
        if (!MotionSettings.enabled) {
            titleAlpha.snapTo(1f)
            titleOffsetY.snapTo(0f)
            titleScale.snapTo(1f)
            greetingAlpha.snapTo(1f)
            greetingOffsetY.snapTo(0f)
            return@LaunchedEffect
        }
        titleAlpha.snapTo(0f)
        titleOffsetY.snapTo(14f)
        titleScale.snapTo(0.96f)
        greetingAlpha.snapTo(0f)
        greetingOffsetY.snapTo(10f)
        launch {
            titleAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 550,
                    easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                )
            )
        }
        launch {
            titleOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = 650,
                    easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                )
            )
        }
        launch {
            titleScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 650,
                    easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                )
            )
        }
        launch {
            kotlinx.coroutines.delay(80L)
            greetingAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 500,
                    easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                )
            )
        }
        launch {
            kotlinx.coroutines.delay(80L)
            greetingOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = 600,
                    easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                )
            )
        }
    }

    val defaultSuggestions = listOf(
        EmptyStateSuggestion(
            icon = RunnerIcons.Delete,
            title = tr("Очистить кэш", "Clean cache"),
            prompt = tr(
                "Найди мусор: кэш, пустые папки и временные файлы",
                "Find junk files: cache, empty folders, and temporary files"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.VideoLibrary,
            title = tr("Тяжёлые файлы", "Large files"),
            prompt = tr(
                "Найди файлы тяжелее 50 МБ: видео, архивы и загрузки",
                "Find files larger than 50 MB: videos, archives, and downloads"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.FolderOpen,
            title = tr("Разобрать Download", "Sort Downloads"),
            prompt = tr(
                "Разбери папку Download: архивы и свежие файлы",
                "Organize the Download folder: archives and recent files"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.ContentPaste,
            title = tr("Буфер обмена", "Clipboard"),
            prompt = tr("Прочитай буфер обмена", "Read the clipboard")
        )
    )

    val liveSuggestions = listOf(
        EmptyStateSuggestion(
            icon = RunnerIcons.Visibility,
            title = tr("Что на экране?", "What's on screen?"),
            prompt = tr(
                "Посмотри на экран и подробно опиши, что сейчас открыто",
                "Look at the screen and describe what's currently open"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.Settings,
            title = tr("Настройки системы", "System settings"),
            prompt = tr(
                "Открой настройки телефона и проверь статус сети",
                "Open phone settings and check network status"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.Telegram,
            title = tr("Поиск в Telegram", "Search Telegram"),
            prompt = tr(
                "Открой Telegram и найди последний чат",
                "Open Telegram and find the latest chat"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.Info,
            title = tr("Проверить заряд и сеть", "Battery & Wi-Fi"),
            prompt = tr(
                "Проверь уровень заряда батареи и статус Wi-Fi",
                "Check battery level and Wi-Fi status"
            )
        ),
        EmptyStateSuggestion(
            icon = RunnerIcons.Public,
            title = tr("Погода в браузере", "Check weather"),
            prompt = tr(
                "Открой браузер и найди прогноз погоды на сегодня",
                "Open the browser and check today's weather forecast"
            )
        )
    )

    val allSuggestions: List<EmptyStateSuggestion> = if (isLive) {
        liveSuggestions
    } else {
        val custom = deduplicateCustomPrompts(
            defaultPrompts = defaultSuggestions.map { it.prompt },
            customPrompts = settings.customPromptSuggestions
        ).map { promptText ->
            EmptyStateSuggestion(
                icon = RunnerIcons.ChatBubble,
                title = promptText.take(24),
                prompt = promptText
            )
        }
        mergeWithLiveHints(liveHints, defaultSuggestions, custom)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.weight(1f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isLive) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.graphicsLayer {
                        alpha = titleAlpha.value
                        translationY = titleOffsetY.value * density
                        scaleX = titleScale.value
                        scaleY = titleScale.value
                    }
                ) {
                    Text(
                        text = "RUNNER",
                        fontFamily = GoogleSans,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 6.sp,
                        style = TextStyle(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                                )
                            ),
                            textAlign = TextAlign.Center
                        )
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Surface(
                        shape = RunnerShapes.small,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        border = BorderStroke(
                            0.8.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "LIVE",
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "RUNNER",
                    fontFamily = GoogleSansDisplay,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp,
                    modifier = Modifier.graphicsLayer {
                        alpha = titleAlpha.value
                        translationY = titleOffsetY.value * density
                        scaleX = titleScale.value
                        scaleY = titleScale.value
                    },
                    style = TextStyle(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                            )
                        ),
                        textAlign = TextAlign.Center
                    )
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = greetingAlpha.value
                        translationY = greetingOffsetY.value * density
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = greeting,
                    fontFamily = GoogleSansDisplay,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (isLive) {
                        tr(
                            "Агент видит экран и автономно выполняет действия перед вашими глазами",
                            "The agent sees your screen and acts autonomously"
                        )
                    } else {
                        tr(
                            "Спросите о файлах, памяти или выберите сценарий",
                            "Ask about files, storage, or pick a prompt"
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.body,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        if (settings.showPromptSuggestions && allSuggestions.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(allSuggestions, key = { (it.liveHintKind?.name ?: "") + "_" + it.title + "_" + it.prompt }) { suggestion ->
                    EmptyStateChip(
                        suggestion = suggestion,
                        onClick = {
                            val resolved = if (suggestion.liveHintKind == LiveHintKind.CLIPBOARD_URL) {
                                ContextualSuggestions.resolveClipboardUrlPrompt(liveContext, suggestion.prompt)
                            } else {
                                suggestion.prompt
                            }
                            onSuggestion(resolved)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

internal fun deduplicateCustomPrompts(
    defaultPrompts: List<String>,
    customPrompts: List<String>
): List<String> {
    val seen = defaultPrompts
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .toMutableSet()
    val result = mutableListOf<String>()
    for (raw in customPrompts) {
        val clean = raw.trim()
        if (clean.isEmpty()) continue
        if (seen.add(clean.lowercase())) {
            result += clean
        }
    }
    return result
}

@Composable
private fun rememberLiveEmptyHints(
    hasStoragePermission: Boolean,
    isLiveMode: Boolean
): List<LiveEmptyHint> {
    if (isLiveMode) return emptyList()
    val context = LocalContext.current
    var resumeNonce by remember { mutableIntStateOf(0) }
    val activity = context as? androidx.activity.ComponentActivity
    DisposableEffect(activity) {
        if (activity == null) return@DisposableEffect onDispose {}
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                resumeNonce++
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    var hints by remember { mutableStateOf<List<LiveEmptyHint>>(emptyList()) }
    val isEnglish = AppLocale.isEnglish
    LaunchedEffect(hasStoragePermission, resumeNonce, isEnglish) {
        hints = withContext(Dispatchers.IO) {
            ContextualSuggestions.collectLiveEmptyHints(context, hasStoragePermission)
        }
    }
    return hints
}

@Composable
private fun mergeWithLiveHints(
    liveHints: List<LiveEmptyHint>,
    baseSuggestions: List<EmptyStateSuggestion>,
    customSuggestions: List<EmptyStateSuggestion>
): List<EmptyStateSuggestion> {
    val hasDownloadLive = liveHints.any { it.kind == LiveHintKind.DOWNLOAD_FILES }
    val hasClipboardLive = liveHints.any { it.kind == LiveHintKind.CLIPBOARD_URL }
    val liveChips = liveHints.map { hint ->
        EmptyStateSuggestion(
            icon = when (hint.kind) {
                LiveHintKind.CLIPBOARD_URL -> RunnerIcons.Public
                LiveHintKind.DOWNLOAD_FILES -> RunnerIcons.FolderOpen
            },
            title = hint.title,
            prompt = hint.prompt,
            liveHintKind = hint.kind
        )
    }
    val filteredBase = baseSuggestions.filterNot { item ->
        (hasDownloadLive && item.title.contains("Download", ignoreCase = true)) ||
                (hasClipboardLive && (
                    item.title.contains("Буфер", ignoreCase = true) ||
                        item.title.contains("Clipboard", ignoreCase = true)
                    ))
    }
    return (liveChips + filteredBase + customSuggestions).distinctBy {
        it.liveHintKind?.name ?: (it.title.lowercase() + "_" + it.prompt.lowercase())
    }
}

private data class EmptyStateSuggestion(
    val icon: ImageVector,
    val title: String,
    val prompt: String,
    val liveHintKind: LiveHintKind? = null
)

/**
 * Спокойная пилюля-подсказка пустого экрана:
 * обычные сценарии — нейтральный тональный слой; живые контекстные подсказки
 * (например, папка Download или ссылка в буфере) — деликатный акцент текущей темы.
 */
@Composable
private fun EmptyStateChip(
    suggestion: EmptyStateSuggestion,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isLiveHint = suggestion.liveHintKind != null

    val handleClick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }

    Row(
        modifier = modifier
            .heightIn(min = accessibleMinHeight())
            .clip(RunnerShapes.pill)
            .bounceClick(scaleDown = 0.96f, onClick = handleClick)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick {
                    handleClick()
                    true
                }
            }
            .background(
                if (isLiveHint) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
                }
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = suggestion.icon,
            contentDescription = null,
            tint = if (isLiveHint) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = suggestion.title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = TypeScale.label,
            fontWeight = if (isLiveHint) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** Кнопка возврата к последнему сообщению, когда пользователь ушёл в историю. */
@Composable
private fun ScrollToBottomButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(accessibleTouchSize(40.dp)),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = RunnerIcons.KeyboardArrowDown,
                contentDescription = tr("К последнему сообщению", "Scroll to bottom"),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Мелкая иконка действия под сообщением: копировать, изменить, заново. */
@Composable
private fun MessageActionIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val handleClick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
    Box(
        modifier = Modifier
            .size(accessibleTouchSize(36.dp))
            .clip(CircleShape)
            .bounceClick(scaleDown = 0.88f, onClick = handleClick)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick {
                    handleClick()
                    true
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            modifier = Modifier.size(17.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
    message: ChatMessage,
    isLastUserMessage: Boolean = false,
    isLastAssistantMessage: Boolean = false,
    isFinalAnswer: Boolean = false,
    canFork: Boolean = false,
    onFollowUpClick: (String) -> Unit = {},
    showToolDetails: Boolean,
    showStats: Boolean,
    classicLook: Boolean = false,
    planAwaitingId: String?,
    isSpeaking: Boolean = false,
    activeUtteranceId: String? = null,
    onToggleSpeak: (String, String) -> Unit = { _, _ -> },
    onApprovePlan: () -> Unit,
    onRejectPlan: () -> Unit,
    onEditMessage: (String) -> Unit,
    onRetryMessage: (String) -> Unit,
    onForkMessage: (String) -> Unit = {},
    onUndoTrash: (String) -> Unit,
    onOpenPreview: (WebPreviewSource) -> Unit,
    onOpenSources: (List<WebSource>) -> Unit,
    onOpenUserActions: (ChatMessage) -> Unit = {},
    onOpenImagePreview: (List<String>, Int) -> Unit = { _, _ -> },
    onAction: (MessageAction) -> Unit
) {
    val canSwipeEdit = message.role == MessageRole.USER && message.content.isNotBlank()
    val canSwipeFork = message.role == MessageRole.ASSISTANT &&
            canFork &&
            isFinalAnswer &&
            message.content.isNotBlank() &&
            !PrefatoryText.isPrefatory(message.content)

    SwipeableMessageWrapper(
        enabled = canSwipeEdit || canSwipeFork,
        icon = if (canSwipeEdit) RunnerIcons.Edit else RunnerIcons.Layers,
        contentDescription = if (canSwipeEdit) tr("Изменить сообщение", "Edit message") else tr("Ветка отсюда", "Branch from here"),
        onTrigger = {
            if (canSwipeEdit) {
                onEditMessage(message.content)
            } else if (canSwipeFork) {
                onForkMessage(message.id)
            }
        }
    ) {
        MessageItemContent(
            message = message,
            isLastUserMessage = isLastUserMessage,
            isLastAssistantMessage = isLastAssistantMessage,
            isFinalAnswer = isFinalAnswer,
            canFork = canFork,
            onFollowUpClick = onFollowUpClick,
            showToolDetails = showToolDetails,
            showStats = showStats,
            classicLook = classicLook,
            planAwaitingId = planAwaitingId,
            isSpeaking = isSpeaking,
            activeUtteranceId = activeUtteranceId,
            onToggleSpeak = onToggleSpeak,
            onApprovePlan = onApprovePlan,
            onRejectPlan = onRejectPlan,
            onEditMessage = onEditMessage,
            onRetryMessage = onRetryMessage,
            onForkMessage = onForkMessage,
            onUndoTrash = onUndoTrash,
            onOpenPreview = onOpenPreview,
            onOpenSources = onOpenSources,
            onOpenUserActions = onOpenUserActions,
            onOpenImagePreview = onOpenImagePreview,
            onAction = onAction
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItemContent(
    message: ChatMessage,
    @Suppress("UNUSED_PARAMETER") isLastUserMessage: Boolean = false,
    isLastAssistantMessage: Boolean = false,
    isFinalAnswer: Boolean = false,
    canFork: Boolean = false,
    onFollowUpClick: (String) -> Unit = {},
    showToolDetails: Boolean,
    showStats: Boolean,
    classicLook: Boolean = false,
    planAwaitingId: String?,
    isSpeaking: Boolean = false,
    activeUtteranceId: String? = null,
    onToggleSpeak: (String, String) -> Unit = { _, _ -> },
    onApprovePlan: () -> Unit,
    onRejectPlan: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onEditMessage: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onRetryMessage: (String) -> Unit,
    onForkMessage: (String) -> Unit = {},
    onUndoTrash: (String) -> Unit,
    onOpenPreview: (WebPreviewSource) -> Unit,
    onOpenSources: (List<WebSource>) -> Unit,
    onOpenUserActions: (ChatMessage) -> Unit = {},
    onOpenImagePreview: (List<String>, Int) -> Unit = { _, _ -> },
    onAction: (MessageAction) -> Unit
) {
    when (message.role) {
        MessageRole.USER -> {
            val haptic = LocalHapticFeedback.current

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End
            ) {
                val bubbleShape = RunnerShapes.userBubble
                val maxBubbleWidth = (LocalConfiguration.current.screenWidthDp * 0.82f).dp
                val hasTextOrAttachments = message.content.isNotBlank() || message.attachments.isNotEmpty()
                val openActionsOnClick: () -> Unit = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenUserActions(message)
                }
                val openActionsOnLongClick: () -> Unit = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOpenUserActions(message)
                }

                Box(
                    modifier = Modifier.widthIn(max = maxBubbleWidth)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        if (message.imageUris.isNotEmpty()) {
                            MessageImageGrid(
                                imagePaths = message.imageUris,
                                maxWidth = maxBubbleWidth,
                                onImageClick = { index ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenImagePreview(message.imageUris, index)
                                },
                                onLongClick = openActionsOnLongClick
                            )
                            if (hasTextOrAttachments) {
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }

                        if (hasTextOrAttachments) {
                            Box(
                                modifier = Modifier
                                    .clip(bubbleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = openActionsOnClick,
                                        onLongClick = openActionsOnLongClick,
                                        onLongClickLabel = tr("Действия с сообщением", "Message actions")
                                    )
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Column {
                                    if (message.content.isNotBlank()) {
                                        Text(
                                            text = message.content,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                    }
                                    if (message.attachments.isNotEmpty()) {
                                        if (message.content.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(7.dp))
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            message.attachments.forEach { attachment ->
                                                UserAttachmentCard(attachment)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        MessageRole.ASSISTANT -> {
            val context = LocalContext.current
            Column(
                modifier = Modifier
                    .then(
                        if (classicLook) Modifier.fillMaxWidth(0.96f)
                        else Modifier.fillMaxWidth()
                    )
                    .padding(vertical = 2.dp)
            ) {
                // Если модель вернула размышления, показываем их даже без
                // включённой статистики: режим «Думать» должен быть виден.
                // Совсем короткие «Думал 58 мс» считаем шумом.
                val reasoning = message.reasoningText
                val reasoningMs = message.reasoningMs ?: 0L
                val showReasoning = !reasoning.isNullOrBlank() &&
                        (showStats ||
                                reasoningMs >= MIN_VISIBLE_REASONING_MS ||
                                reasoning.length > 200)
                if (showReasoning) {
                    ReasoningBlock(
                        reasoning = reasoning,
                        reasoningMs = message.reasoningMs,
                        classicLook = classicLook
                    )
                }

                MarkdownView(text = message.content)

                // Если модель выдала HTML/SVG без code-fence (raw HTML), оставляем кнопку превью;
                // fenced ```html / ```svg уже рендерятся встроенной карточкой InlineWebAppCard выше.
                val preview = remember(message.content) {
                    if (hasFencedWebMiniApp(message.content)) null
                    else findWebPreviewInMarkdown(message.content)
                }
                if (preview != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    PreviewButton(
                        label = tr("Открыть превью ${preview.title}", "Preview ${preview.title}"),
                        onClick = { onOpenPreview(preview) }
                    )
                }

                if (message.sandboxArtifacts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(Spacing.sm))
                    SandboxArtifactList(
                        artifacts = message.sandboxArtifacts,
                        onOpenImagePreview = onOpenImagePreview,
                        onOpenWebPreview = onOpenPreview
                    )
                }

                val hasContent = message.content.isNotBlank()
                // Кнопки живут только у настоящего финального ответа.
                // Реплики внутри хода и временный текст стрима их не получают.
                val canActOnContent = hasContent &&
                        isFinalAnswer &&
                        !PrefatoryText.isPrefatory(message.content)
                val hasStats = showStats && (message.durationMs != null || message.tokensPerSecond != null || message.promptTokens != null || message.completionTokens != null)

                if (canActOnContent || hasStats) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canActOnContent) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val isCurrentSpeaking = isSpeaking && activeUtteranceId == message.id
                                @Suppress("DEPRECATION")
                                val volumeIcon = RunnerIcons.VolumeUp
                                MessageActionIcon(
                                    icon = if (isCurrentSpeaking) RunnerIcons.Stop else volumeIcon,
                                    label = if (isCurrentSpeaking) tr("Остановить", "Stop") else tr("Озвучить", "Read aloud"),
                                    onClick = { onToggleSpeak(message.id, message.content) }
                                )
                                MessageActionIcon(
                                    icon = RunnerIcons.ContentCopy,
                                    label = tr("Копировать", "Copy"),
                                    onClick = {
                                        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        manager.setPrimaryClip(ClipData.newPlainText(tr("Ответ", "Response"), message.content))
                                        Toast.makeText(context, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show()
                                    }
                                )
                                if (canFork) {
                                    MessageActionIcon(
                                        icon = RunnerIcons.Layers,
                                        label = tr("Ветка отсюда", "Branch from here"),
                                        onClick = { onForkMessage(message.id) }
                                    )
                                }
                                if (message.isError) {
                                    MessageActionIcon(
                                        icon = RunnerIcons.BugReport,
                                        label = tr("Отчёт о сбое", "Crash report"),
                                        onClick = {
                                            CrashReportManager.copyReport(
                                                context,
                                                tr("Ответ ассистента с ошибкой: ${message.content}", "Assistant error response: ${message.content}")
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        if (hasStats) {
                            if (canActOnContent) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            ResponseStats(
                                message = message,
                                modifier = Modifier.padding(start = if (canActOnContent) 8.dp else 0.dp)
                            )
                        }
                    }
                }

                if (isLastAssistantMessage && canActOnContent) {
                    val isEnglish = AppLocale.isEnglish
                    val followUps = remember(message.content, isEnglish) {
                        SmartFollowUpGenerator.generate(message.content)
                    }
                    if (followUps.isNotEmpty()) {
                        SmartFollowUpRow(
                            suggestions = followUps,
                            onSelect = onFollowUpClick
                        )
                    }
                }
            }
        }

        MessageRole.TOOL_EXECUTION -> ToolCard(
            message = message,
            showDetails = showToolDetails,
            showStats = showStats,
            classicLook = classicLook,
            onUndoTrash = onUndoTrash,
            onOpenPreview = onOpenPreview,
            onOpenSources = onOpenSources,
            onOpenImagePreview = onOpenImagePreview
        )

        MessageRole.NARRATION -> NarrationRow(text = message.content)

        MessageRole.PLAN -> PlanCard(
            message = message,
            awaitingDecision = message.id == planAwaitingId,
            onApprove = onApprovePlan,
            onReject = onRejectPlan
        )

        MessageRole.SYSTEM_INFO -> {
            val isEnglish = AppLocale.isEnglish
            val transferredSummary = remember(message.content, message.isError, message.action, isEnglish) {
                if (!message.isError && message.action == null) {
                    parseTransferredSummaryBanner(message.content)
                } else {
                    null
                }
            }
            if (transferredSummary != null) {
                TransferredSummaryCard(data = transferredSummary)
            } else {
                NoticeBanner(
                    text = message.content,
                    isError = message.isError,
                    action = message.action,
                    onAction = onAction
                )
            }
        }
    }
}

/**
 * Вычисляет аккуратные пропорциональные размеры превью одиночного фото в чате,
 * чтобы длинные скриншоты или широкие фото не превращались в микроквадрат с пустой рамкой.
 */
internal fun computeMediaPreviewSizeDp(
    imageWidth: Int,
    imageHeight: Int,
    maxWidthDp: Float = 224f,
    maxHeightDp: Float = 224f,
    minSideDp: Float = 120f
): Pair<Float, Float> {
    if (imageWidth <= 0 || imageHeight <= 0) {
        return 180f to 180f
    }
    val rawRatio = imageWidth.toFloat() / imageHeight.toFloat()
    val ratio = rawRatio.coerceIn(0.62f, 1.65f)
    return if (ratio >= 1f) {
        val w = maxWidthDp
        val h = (w / ratio).coerceIn(minSideDp, maxHeightDp)
        w to h
    } else {
        val h = maxHeightDp
        val w = (h * ratio).coerceIn(minSideDp, maxWidthDp)
        w to h
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageImageGrid(
    imagePaths: List<String>,
    maxWidth: androidx.compose.ui.unit.Dp,
    onImageClick: (Int) -> Unit,
    onLongClick: () -> Unit
) {
    if (imagePaths.size == 1) {
        SingleMessageImage(
            path = imagePaths.first(),
            maxWidth = maxWidth.coerceAtMost(224.dp),
            onClick = { onImageClick(0) },
            onLongClick = onLongClick
        )
    } else {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(imagePaths) { index, path ->
                MessageImageItem(
                    path = path,
                    onClick = { onImageClick(index) },
                    onLongClick = onLongClick
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SingleMessageImage(
    path: String,
    maxWidth: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val imageState = produceState<ChatImageLoadState>(
        initialValue = ChatImageLoadState.Loading,
        key1 = path
    ) {
        value = withContext(Dispatchers.IO) {
            val bitmap = ImageUtils.decodeOrientedBitmap(context, path, maxDimension = 720)
            if (bitmap != null) {
                ChatImageLoadState.Ready(
                    bitmap = bitmap.asImageBitmap(),
                    width = bitmap.width,
                    height = bitmap.height
                )
            } else {
                ChatImageLoadState.Failed
            }
        }
    }

    val borderStroke = BorderStroke(
        0.6.dp,
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    )
    val clickModifier = Modifier.combinedClickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = tr("Действия с сообщением", "Message actions")
    )

    when (val state = imageState.value) {
        is ChatImageLoadState.Ready -> {
            val (wDp, hDp) = computeMediaPreviewSizeDp(
                imageWidth = state.width,
                imageHeight = state.height,
                maxWidthDp = maxWidth.value,
                maxHeightDp = 224f
            )
            Image(
                bitmap = state.bitmap,
                contentDescription = tr("Прикреплённое фото", "Attached image"),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(wDp.dp)
                    .height(hDp.dp)
                    .clip(RunnerShapes.media)
                    .border(borderStroke, RunnerShapes.media)
                    .then(clickModifier)
            )
        }
        ChatImageLoadState.Loading -> {
            Box(
                modifier = Modifier
                    .size(164.dp)
                    .clip(RunnerShapes.media)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(borderStroke, RunnerShapes.media),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        ChatImageLoadState.Failed -> {
            Box(
                modifier = Modifier
                    .size(144.dp)
                    .clip(RunnerShapes.media)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(borderStroke, RunnerShapes.media)
                    .then(clickModifier),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = RunnerIcons.BrokenImage,
                    contentDescription = tr("Изображение недоступно", "Image unavailable"),
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageImageItem(
    path: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val imageState = produceState<ChatImageLoadState>(
        initialValue = ChatImageLoadState.Loading,
        key1 = path
    ) {
        value = withContext(Dispatchers.IO) {
            val bitmap = ImageUtils.decodeOrientedBitmap(context, path, maxDimension = 480)
            if (bitmap != null) {
                ChatImageLoadState.Ready(
                    bitmap = bitmap.asImageBitmap(),
                    width = bitmap.width,
                    height = bitmap.height
                )
            } else {
                ChatImageLoadState.Failed
            }
        }
    }

    val tileShape = RunnerShapes.medium
    val borderStroke = BorderStroke(
        0.6.dp,
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    )
    val clickModifier = Modifier.combinedClickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = tr("Действия с сообщением", "Message actions")
    )

    when (val state = imageState.value) {
        is ChatImageLoadState.Ready -> {
            Image(
                bitmap = state.bitmap,
                contentDescription = tr("Прикреплённое фото", "Attached image"),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(128.dp)
                    .clip(tileShape)
                    .border(borderStroke, tileShape)
                    .then(clickModifier)
            )
        }
        ChatImageLoadState.Loading -> {
            Box(
                modifier = Modifier
                    .size(128.dp)
                    .clip(tileShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(borderStroke, tileShape),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
        }
        ChatImageLoadState.Failed -> {
            Box(
                modifier = Modifier
                    .size(128.dp)
                    .clip(tileShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(borderStroke, tileShape)
                    .then(clickModifier),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = RunnerIcons.BrokenImage,
                    contentDescription = tr("Изображение недоступно", "Image unavailable"),
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

private sealed interface ChatImageLoadState {
    data object Loading : ChatImageLoadState
    data class Ready(val bitmap: ImageBitmap, val width: Int, val height: Int) : ChatImageLoadState
    data object Failed : ChatImageLoadState
}

/**
 * Вложение в сообщении пользователя: имя, тип и размер. Нажатие открывает
 * файл в приложении, которое выбрано по умолчанию для этого типа.
 */
@Composable
private fun UserAttachmentCard(attachment: ChatAttachment) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val extension = attachment.extension
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunnerShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
            .border(
                BorderStroke(
                    0.5.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                ),
                RunnerShapes.medium
            )
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                openAttachment(context, attachment)
            }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AttachmentBadge(name = attachment.name, size = 30.dp)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = attachment.name,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = attachmentTypeName(extension) + " · " +
                        DocumentExtractor.formatSize(attachment.sizeBytes),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.micro,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = RunnerIcons.OpenInNew,
            contentDescription = tr("Открыть файл", "Open file"),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(14.dp)
        )
    }
}

private fun openAttachment(context: Context, attachment: ChatAttachment) {
    try {
        val file = File(attachment.path)
        val uri = when {
            file.isFile -> FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            attachment.path.startsWith("content://") -> Uri.parse(attachment.path)
            else -> Uri.parse(attachment.path)
        }
        val mime = attachment.mime.ifBlank { "*/*" }
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        Toast.makeText(
            context,
            tr("Не удалось найти приложение для этого файла", "No app found to open this file"),
            Toast.LENGTH_SHORT
        ).show()
    }
}

/** Форматирует компактную телеметрию ответа без лишних символов и шума. */
internal fun formatResponseStatsParts(message: ChatMessage): List<String> = buildList {
    message.durationMs?.let { add(formatDuration(it)) }
    // Провайдеры иногда отдают usage, который не сходится с реальным
    // ответом: 17k completion-токенов на пару строк и 9000 т/с.
    // Такие цифры не показываем, иначе статистика выглядит как бред.
    val prompt = message.promptTokens?.takeIf { it in 1..2_000_000 }
    val completion = message.completionTokens?.takeIf { tokens ->
        tokens in 1..100_000 && tokens <= maxOf(512, message.content.length)
    }
    if (prompt != null && completion != null) {
        if (AppLocale.isEnglish) {
            add("${formatGroupedInt(prompt, ',')}→${formatGroupedInt(completion, ',')} tok")
        } else {
            add("${formatGroupedInt(prompt)}→${formatGroupedInt(completion)} ток.")
        }
    }
    message.tokensPerSecond
        ?.takeIf { it in 0.1..300.0 }
        ?.let {
            add(
                tr(
                    "%.0f т/с".format(java.util.Locale.US, it),
                    "%.0f tok/s".format(java.util.Locale.US, it)
                )
            )
        }
}

/** Спокойная строка телеметрии под ответом: время, токены и скорость генерации. */
@Composable
private fun ResponseStats(
    message: ChatMessage,
    modifier: Modifier = Modifier
) {
    val isEnglish = AppLocale.isEnglish
    val summary = remember(
        message.durationMs,
        message.promptTokens,
        message.completionTokens,
        message.tokensPerSecond,
        message.content.length,
        isEnglish
    ) {
        formatResponseStatsParts(message).joinToString(" · ")
    }
    if (summary.isEmpty()) return

    Text(
        text = summary,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
        fontSize = TypeScale.micro,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * Закреплённая строка Live-задачи над полем ввода: шаг, время, «Лента», «Стоп».
 * Плавающая карточка остаётся для паузы и работы поверх других приложений.
 */
@Composable
private fun LiveTaskStrip(
    state: LiveAgentManager.State,
    startedAt: Long?,
    onOpenActivity: () -> Unit,
    onStop: () -> Unit
) {
    var elapsedSeconds by remember(state.isExecuting) { mutableIntStateOf(0) }
    LaunchedEffect(startedAt, state.isExecuting) {
        if (startedAt == null) {
            elapsedSeconds = 0
            return@LaunchedEffect
        }
        while (true) {
            elapsedSeconds = ((System.currentTimeMillis() - startedAt) / 1000)
                .toInt()
                .coerceAtLeast(0)
            kotlinx.coroutines.delay(1000)
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RunnerShapes.medium,
        border = BorderStroke(
            0.7.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPulsingDot(dotSize = 5.dp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Live",
                color = MaterialTheme.colorScheme.primary,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = tr(
                    " · шаг ${state.stepIndex.coerceAtLeast(1)}",
                    " · step ${state.stepIndex.coerceAtLeast(1)}"
                ),
                color = MaterialTheme.colorScheme.outline,
                fontSize = TypeScale.caption,
                maxLines = 1
            )
            if (state.isPaused) {
                Text(
                    text = tr(" · пауза", " · paused"),
                    color = StatusWarning,
                    fontSize = TypeScale.caption,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = formatTimelineElapsed(elapsedSeconds * 1000L),
                color = MaterialTheme.colorScheme.outline,
                fontSize = TypeScale.micro,
                fontFamily = FontFamily.Monospace
            )
            TextButton(
                onClick = onOpenActivity,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(tr("К ленте", "View feed"), fontSize = TypeScale.caption)
            }
            Button(
                onClick = onStop,
                shape = RunnerShapes.small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text(
                    text = tr("Стоп", "Stop"),
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * Живой хвост размышлений, пока модель думает.
 *
 * Не раскрывается и не копит историю: это индикатор прогресса, а не архив.
 * Показываем последние строки, чтобы было видно, что работа идёт.
 */
@Composable
private fun LiveReasoningBlock(reasoning: String, classicLook: Boolean = false) {
    val tail = remember(reasoning) { reasoning.takeLast(700).trim() }
    if (tail.isEmpty()) return
    if (!classicLook) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 24.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = tail,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                fontSize = TypeScale.caption,
                lineHeight = 16.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        return
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RunnerShapes.medium,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 2.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = RunnerIcons.Lightbulb,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Размышления", "Thinking"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tail,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                fontSize = TypeScale.caption,
                lineHeight = 16.sp,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Размышления thinking-модели: счётчик на виду, процесс — под катом. */
@Composable
private fun ReasoningBlock(
    reasoning: String?,
    reasoningMs: Long?,
    classicLook: Boolean = false
) {
    if (reasoning.isNullOrBlank()) return
    if (!classicLook) {
        InlineThoughtDisclosure(
            reasoning = reasoning,
            reasoningMs = reasoningMs,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        return
    }

    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.spatialFast(),
        label = "reasoning_chevron"
    )

    val expandedStateDesc = if (expanded) tr("Развёрнуто", "Expanded") else tr("Свёрнуто", "Collapsed")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RunnerShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(
                if (classicLook) {
                    Modifier.border(
                        BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        RunnerShapes.medium
                    )
                } else {
                    Modifier
                }
            )
            .animateContentSize(animationSpec = MotionTokens.fluidSpring())
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = expandedStateDesc
            }
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (reasoningMs != null && reasoningMs > 0) {
                    RunnerIcons.Schedule
                } else {
                    RunnerIcons.Lightbulb
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (reasoningMs != null && reasoningMs > 0) {
                    tr("Думал ${formatDuration(reasoningMs)}", "Thought for ${formatDuration(reasoningMs)}")
                } else {
                    tr("Размышления", "Thinking")
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = RunnerIcons.KeyboardArrowDown,
                contentDescription = if (expanded) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand"),
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = rotation }
            )
        }

        if (expanded) {
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = reasoning,
                color = MaterialTheme.colorScheme.outline,
                fontSize = TypeScale.caption,
                lineHeight = 17.sp
            )
        }
    }
}

/** Компактная длительность: 480 мс, 2.4 с, 1 мин 12 с. */
internal fun formatDuration(millis: Long): String = when {
    millis < 1000L -> tr("$millis мс", "$millis ms")
    millis < 60_000L -> if (AppLocale.isEnglish) {
        "%.1f s".format(java.util.Locale.US, millis / 1000.0)
    } else {
        "%.1f с".format(millis / 1000.0)
    }
    else -> {
        val totalSeconds = millis / 1000
        tr(
            "${totalSeconds / 60} мин ${totalSeconds % 60} с",
            "${totalSeconds / 60}m ${totalSeconds % 60}s"
        )
    }
}

@Composable
private fun StreamingBubble(text: String, classicLook: Boolean = false) {
    Column(
        modifier = Modifier
            .then(
                if (classicLook) Modifier.fillMaxWidth(0.96f)
                else Modifier.fillMaxWidth()
            )
            .padding(vertical = 2.dp)
    ) {
        if (!classicLook) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                RunnerGeneratingMark(size = 24.dp)
            }
        }
        MarkdownView(text = text, isStreaming = true)
    }
}

/** Абсолютные пути из результата тула (строки resolved_path[:_src|_dst]: ...). */
/**
 * Карточка плана шагов: нумерованные шаги + кнопки утверждения.
 * После решения кнопки гаснут (awaitingDecision=false), карточка остаётся историей.
 */
@Composable
internal fun PlanCard(
    message: ChatMessage,
    awaitingDecision: Boolean,
    stepStates: List<PlanStepState> = emptyList(),
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val steps = remember(message.content) { parsePlanStepsUi(message.content) }
    val successCriteria = remember(message.content) {
        message.content.lineSequence()
            .map { it.trim() }
            .firstOrNull {
                it.contains("Критерий успеха", ignoreCase = true) ||
                    it.contains("Success criteria", ignoreCase = true) ||
                    it.contains("Success criterion", ignoreCase = true)
            }
            ?.substringAfter(':', "")
            ?.trim()
            .orEmpty()
    }

    // Пока план ждёт решения — раскрыт, иначе его нельзя осознанно утвердить.
    // После решения сворачивается в одну строку, чтобы не занимать пол-экрана.
    var expanded by remember(message.id) { mutableStateOf(awaitingDecision) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.spatialFast(),
        label = "plan_chevron"
    )
    LaunchedEffect(awaitingDecision) {
        if (!awaitingDecision) expanded = false
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        shape = RunnerShapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            val expandedStateDesc = if (expanded) tr("Развёрнуто", "Expanded") else tr("Свёрнуто", "Collapsed")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        stateDescription = expandedStateDesc
                    }
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = RunnerIcons.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr("План действий", "Action plan"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = tr(
                        PluralUtils.steps(steps.size),
                        if (steps.size == 1) "1 step" else "${steps.size} steps"
                    ),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = RunnerIcons.KeyboardArrowDown,
                    contentDescription = if (expanded) tr("Свернуть", "Collapse") else tr("Показать шаги", "Show steps"),
                    tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = rotation }
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
                Spacer(modifier = Modifier.height(8.dp))

                if (steps.isEmpty()) {
                    Text(
                        text = message.content,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.label,
                        lineHeight = 18.sp
                    )
                } else {
                    steps.forEachIndexed { i, step ->
                        val state = stepStates.getOrNull(i)
                        val numberColor = when (state) {
                            PlanStepState.DONE -> StatusSuccess
                            PlanStepState.FAILED -> MaterialTheme.colorScheme.error
                            PlanStepState.RUNNING -> StatusWarning
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val textColor = when (state) {
                            PlanStepState.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
                            PlanStepState.FAILED -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = when (state) {
                                    PlanStepState.DONE -> "✓"
                                    PlanStepState.FAILED -> "!"
                                    else -> "${i + 1}."
                                },
                                color = numberColor,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(22.dp)
                            )
                            Text(
                                text = step,
                                color = textColor,
                                fontSize = TypeScale.label,
                                lineHeight = 18.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (successCriteria.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = tr("Критерий успеха: $successCriteria", "Success criteria: $successCriteria"),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = TypeScale.caption,
                        lineHeight = 17.sp
                    )
                }
                }
            }

            AnimatedVisibility(
                visible = awaitingDecision,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onApprove()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RunnerShapes.medium
                    ) {
                        Text(tr("Утвердить", "Approve"), fontSize = TypeScale.label)
                    }
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReject()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = RunnerShapes.medium
                    ) {
                        Text(tr("Отклонить", "Reject"), fontSize = TypeScale.label)
                    }
                }
                }
            }
        }
    }
}

/** Те же правила, что у парсера модели: строки "N. ..." / "N) ...". */
internal fun parsePlanStepsUi(text: String): List<String> {
    val stepRegex = Regex("""^\s*\d+[.)]\s*(.+?)\s*$""")
    return text.lines()
        .mapNotNull { line -> stepRegex.find(line)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } }
}

/** Имя инструмента из строки плана: "1. write_file - записать скрипт". */
internal fun parsePlanStepTools(text: String): List<String> {
    val stepRegex = Regex("""^\s*\d+[.)]\s*([A-Za-z_][A-Za-z0-9_]*)\s*(?:[-—:]|$)""")
    return text.lines().mapNotNull { line ->
        stepRegex.find(line)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
    }
}

internal enum class PlanStepState { PENDING, RUNNING, DONE, FAILED }

/**
 * Сопоставляет шаги плана с реальными вызовами по порядку. Это приближение,
 * но оно честно показывает, где агент находится, вместо безликого «Ход задачи».
 */
internal fun computePlanStepStates(
    planTools: List<String>,
    toolMessages: List<ChatMessage>
): List<PlanStepState> {
    if (planTools.isEmpty()) return emptyList()
    var cursor = 0
    return planTools.map { tool ->
        var matchIndex = -1
        for (index in cursor until toolMessages.size) {
            val name = toolMessages[index].toolName?.substringAfterLast(':')
            if (name == tool) {
                matchIndex = index
                break
            }
        }
        if (matchIndex < 0) {
            PlanStepState.PENDING
        } else {
            cursor = matchIndex + 1
            val message = toolMessages[matchIndex]
            when {
                message.isRunning -> PlanStepState.RUNNING
                message.isError || message.isDeclined -> PlanStepState.FAILED
                else -> PlanStepState.DONE
            }
        }
    }
}

internal fun formatPlanHeaderSubtitle(
    planStepsCount: Int,
    stepStates: List<PlanStepState>,
    planAwaiting: Boolean,
    isActiveTurn: Boolean
): String? {
    if (planStepsCount <= 0) return null
    val stepsLabel = tr(
        PluralUtils.steps(planStepsCount),
        if (planStepsCount == 1) "1 step" else "$planStepsCount steps"
    )
    if (planAwaiting) {
        return tr("Ожидает утверждения · $stepsLabel", "Awaiting approval · $stepsLabel")
    }
    if (stepStates.isEmpty()) {
        return if (isActiveTurn) {
            tr("Выполняется план · $stepsLabel", "Running plan · $stepsLabel")
        } else {
            tr("План · $stepsLabel", "Plan · $stepsLabel")
        }
    }
    val current = stepStates.indexOfFirst { it != PlanStepState.DONE }
    return if (current < 0) {
        tr("План выполнен", "Plan complete")
    } else {
        tr("Шаг ${current + 1} из $planStepsCount", "Step ${current + 1} of $planStepsCount")
    }
}

/** Ниже этого порога «Думал N мс» считаем шумом и не показываем. */
internal const val MIN_VISIBLE_REASONING_MS = 1_000L

/**
 * Элемент ленты чата: одиночное сообщение либо лента хода задачи
 * (план, реплики модели и вызовы инструментов).
 */
internal sealed interface ChatListItem {
    data class Single(val message: ChatMessage) : ChatListItem

    /**
     * [turnId] — id сообщения пользователя, к которому относится ход.
     * Ключ ленты не должен меняться, пока ход живёт: иначе LazyColumn
     * пересоздаёт карточку и лента дёргается.
     */
    data class TaskActivity(
        val messages: List<ChatMessage>,
        val turnId: String = ""
    ) : ChatListItem
}

/**
 * Находит ID последнего сообщения пользователя в диалоге,
 * чтобы показывать быстрые действия только для него.
 */
internal fun findLastUserMessageId(messages: List<ChatMessage>): String? =
    messages.findLast { it.role == MessageRole.USER }?.id

/**
 * Собирает ленту по ходам пользователя.
 *
 * Всё, что произошло между двумя сообщениями пользователя, показывается
 * одной карточкой «Ход задачи»: план, комментарии модели, вызовы инструментов
 * и промежуточные ответы. Отдельным сообщением остаётся только последний
 * содержательный ответ ассистента, у которого есть кнопки копирования,
 * озвучки и повторной генерации.
 *
 * Раньше любой ASSISTANT разрывал группу, поэтому один длинный ход
 * рассыпался на десяток карточек с независимыми «Итог · N действий».
 */
internal fun groupChatItems(
    messages: List<ChatMessage>,
    activeTurn: Boolean = false
): List<ChatListItem> {
    val out = mutableListOf<ChatListItem>()
    var index = 0
    var turnId = "start"
    while (index < messages.size) {
        val message = messages[index]
        if (message.role == MessageRole.USER) {
            turnId = message.id
            out += ChatListItem.Single(message)
            index++
            continue
        }

        val turn = mutableListOf<ChatMessage>()
        while (index < messages.size && messages[index].role != MessageRole.USER) {
            turn += messages[index]
            index++
        }
        // Пока ход выполняется, не вынимаем из него «финальный ответ».
        // Иначе реплика живёт отдельным сообщением, а потом переезжает
        // в карточку хода: кнопки копирования появляются и исчезают,
        // а лента прыгает на ровном месте.
        val isLastTurn = index >= messages.size
        if (isLastTurn && activeTurn) {
            appendActiveTurn(turn, turnId, out)
        } else {
            appendTurn(turn, turnId, out)
        }
    }
    return out
}

/**
 * Раскладывает один ход на карточку активности и финальный ответ.
 * SYSTEM_INFO остаётся отдельной плашкой и не попадает в карточку хода.
 */
private fun appendTurn(
    turn: List<ChatMessage>,
    turnId: String,
    out: MutableList<ChatListItem>
) {
    if (turn.isEmpty()) return
    var segment = mutableListOf<ChatMessage>()
    for (message in turn) {
        if (message.role == MessageRole.SYSTEM_INFO) {
            appendSegment(segment, turnId, out)
            segment = mutableListOf()
            out += ChatListItem.Single(message)
        } else {
            segment += message
        }
    }
    appendSegment(segment, turnId, out)
}

/**
 * Активный ход целиком остаётся карточкой: финальный ответ ещё не наступил,
 * даже если модель уже написала текст и собирается вызвать инструмент.
 */
private fun appendActiveTurn(
    turn: List<ChatMessage>,
    turnId: String,
    out: MutableList<ChatListItem>
) {
    if (turn.isEmpty()) return
    var segment = mutableListOf<ChatMessage>()
    for (message in turn) {
        if (message.role == MessageRole.SYSTEM_INFO) {
            if (segment.isNotEmpty()) {
                out += ChatListItem.TaskActivity(segment.toList(), turnId)
                segment = mutableListOf()
            }
            out += ChatListItem.Single(message)
        } else {
            segment += message
        }
    }
    if (segment.isNotEmpty()) {
        out += ChatListItem.TaskActivity(segment, turnId)
    }
}

/**
 * Внутри сегмента ищем последний содержательный ответ ассистента, после
 * которого уже не было действий. Это и есть финальный ответ хода.
 */
private fun appendSegment(
    segment: List<ChatMessage>,
    turnId: String,
    out: MutableList<ChatListItem>
) {
    val meaningful = segment.filterNot {
        it.role == MessageRole.ASSISTANT && it.content.isBlank() && it.reasoningText.isNullOrBlank()
    }
    if (meaningful.isEmpty()) return

    val lastActivityIndex = meaningful.indexOfLast {
        it.role == MessageRole.PLAN ||
                it.role == MessageRole.NARRATION ||
                it.role == MessageRole.TOOL_EXECUTION
    }
    var finalIndex = -1
    for (index in meaningful.indices.reversed()) {
        val message = meaningful[index]
        if (message.role == MessageRole.ASSISTANT &&
            message.content.isNotBlank() &&
            !PrefatoryText.isPrefatory(message.content) &&
            index > lastActivityIndex
        ) {
            finalIndex = index
            break
        }
    }

    if (finalIndex < 0) {
        out += ChatListItem.TaskActivity(meaningful, turnId)
        return
    }

    val activity = meaningful.subList(0, finalIndex)
    if (activity.isNotEmpty()) {
        out += ChatListItem.TaskActivity(activity.toList(), turnId)
    }
    out += ChatListItem.Single(meaningful[finalIndex])

    val trailing = meaningful.subList(finalIndex + 1, meaningful.size)
    if (trailing.isNotEmpty()) {
        appendSegment(trailing, turnId, out)
    }
}

/** Подпись кнопки отмены: вид операции виден прямо на кнопке. */
internal fun undoLabel(ref: TrashStore.UndoRef): String = when (ref.kind) {
    TrashStore.EntryKind.MOVE -> tr("Отменить перемещение", "Undo move")
    TrashStore.EntryKind.OVERWRITE -> tr("Отменить перезапись", "Undo overwrite")
    TrashStore.EntryKind.DELETE -> tr("Отменить удаление", "Undo delete")
}

/**
 * Карточка одного хода задачи: план, комментарии и действия идут одной
 * непрерывной лентой. Счётчик действий один раз показывается в «Итоге»,
 * а не в заголовке и не под каждым шагом.
 */
@Composable
private fun TaskActivityCard(
    messages: List<ChatMessage>,
    showDetails: Boolean,
    showStats: Boolean,
    classicLook: Boolean = false,
    planAwaitingId: String?,
    isRunning: Boolean,
    isActiveTurn: Boolean,
    isStreamingAnswer: Boolean = false,
    onUndoTrash: (String) -> Unit,
    onOpenPreview: (WebPreviewSource) -> Unit,
    onOpenSources: (List<WebSource>) -> Unit,
    onOpenChanges: (List<FileChange>) -> Unit,
    onOpenImagePreview: (List<String>, Int) -> Unit = { _, _ -> },
    onApprovePlan: () -> Unit,
    onRejectPlan: () -> Unit
) {
    if (!classicLook) {
        AgentTurnView(
            messages = messages,
            showDetails = showDetails,
            showStats = showStats,
            planAwaitingId = planAwaitingId,
            isRunning = isRunning,
            isActiveTurn = isActiveTurn,
            isStreamingAnswer = isStreamingAnswer,
            onUndoTrash = onUndoTrash,
            onOpenPreview = onOpenPreview,
            onOpenSources = onOpenSources,
            onOpenChanges = onOpenChanges,
            onOpenImagePreview = onOpenImagePreview,
            onApprovePlan = onApprovePlan,
            onRejectPlan = onRejectPlan
        )
        return
    }
    val toolMessages = remember(messages) { messages.filter { it.role == MessageRole.TOOL_EXECUTION } }
    val allSandboxArtifacts = remember(toolMessages) {
        SandboxArtifactCodec.deduplicateLatest(toolMessages.flatMap { it.sandboxArtifacts })
    }
    val planMessage = remember(messages) { messages.firstOrNull { it.role == MessageRole.PLAN } }
    val planSteps = remember(planMessage?.content) {
        planMessage?.let { parsePlanStepsUi(it.content) }.orEmpty()
    }
    val planTools = remember(planMessage?.content) {
        planMessage?.let { parsePlanStepTools(it.content) }.orEmpty()
    }
    val stepStates = remember(planTools, toolMessages) {
        computePlanStepStates(planTools, toolMessages)
    }
    val allChanges = remember(messages) { messages.flatMap { it.fileChanges } }
    val distinctSources = remember(toolMessages) {
        toolMessages.flatMap { it.sources }.distinctBy { it.url }.size
    }
    val failedSteps = remember(toolMessages) {
        toolMessages.filter { it.isError || it.isDeclined }
    }
    val reasoningText = remember(messages) {
        messages
            .filter { it.role == MessageRole.ASSISTANT }
            .mapNotNull { it.reasoningText?.takeIf { text -> text.isNotBlank() } }
            .joinToString("\n\n")
    }
    val reasoningMs = remember(messages) {
        messages
            .filter { it.role == MessageRole.ASSISTANT }
            .sumOf { it.reasoningMs ?: 0L }
    }
    val showReasoning = reasoningText.isNotBlank() &&
            (showStats ||
                    reasoningMs >= MIN_VISIBLE_REASONING_MS ||
                    reasoningText.length > 200)
    val actionCount = toolMessages.size
    val hasError = toolMessages.any { it.isError }
    val hasDeclined = toolMessages.any { it.isDeclined }
    val anyRunning = toolMessages.any { it.isRunning }
    val planAwaiting = messages.any { it.role == MessageRole.PLAN && it.id == planAwaitingId }
    val showTotals = actionCount > 0 || allChanges.isNotEmpty() ||
            failedSteps.isNotEmpty() || isActiveTurn
    // Ход без инструментов (только план или комментарий) раскрываем сразу:
    // иначе от него останется пустая строка.
    var expanded by remember(messages.first().id) {
        mutableStateOf(isActiveTurn || planAwaiting || toolMessages.isEmpty())
    }
    // Раскрыта весь ход, а не отдельный инструмент. Раньше здесь был
    // anyRunning: между командами он становился false, карточка успевала
    // схлопнуться и снова раскрыться, отсюда были прыжки.
    LaunchedEffect(isActiveTurn, planAwaiting, toolMessages.isEmpty()) {
        expanded = isActiveTurn || planAwaiting || toolMessages.isEmpty()
    }

    val startedAt = remember(messages) { messages.firstOrNull()?.timestamp ?: 0L }
    var elapsedMs by remember(messages.first().id) {
        mutableStateOf(currentActivityElapsed(messages, startedAt, isActiveTurn))
    }
    LaunchedEffect(messages, isActiveTurn, isRunning) {
        // Таймер идёт весь ход, а не только пока крутится конкретный
        // инструмент. Между командами агент думает, и время не должно
        // замирать и снова стартовать.
        if (isActiveTurn && isRunning) {
            while (true) {
                elapsedMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0)
                kotlinx.coroutines.delay(1000)
            }
        } else {
            elapsedMs = currentActivityElapsed(messages, startedAt, false)
        }
    }

    val shape = RunnerShapes.medium
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f),
        shape = shape,
        border = if (classicLook) {
            BorderStroke(
                0.6.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            val expandedStateDesc = if (expanded) tr("Развёрнуто", "Expanded") else tr("Свёрнуто", "Collapsed")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RunnerShapes.small)
                    // Пока план ждёт решения, прятать его нельзя: кнопки
                    // утверждения находятся внутри.
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        stateDescription = expandedStateDesc
                    }
                    .clickable(enabled = !planAwaiting) { expanded = !expanded }
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                hasError -> MaterialTheme.colorScheme.error
                                planAwaiting -> StatusWarning
                                hasDeclined -> StatusWarning
                                isActiveTurn || anyRunning -> MaterialTheme.colorScheme.primary
                                else -> StatusSuccess
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = tr("Ход задачи", "Task activity"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                    val planSubtitle = formatPlanHeaderSubtitle(
                        planStepsCount = planSteps.size,
                        stepStates = stepStates,
                        planAwaiting = planAwaiting,
                        isActiveTurn = isActiveTurn
                    )
                    if (planSubtitle != null) {
                        Text(
                            text = planSubtitle,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.micro
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (classicLook || elapsedMs >= 1_000L) {
                    Text(
                        text = formatTimelineElapsed(elapsedMs),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                val classicChevronRotation by animateFloatAsState(
                    targetValue = if (expanded) 180f else 0f,
                    animationSpec = MotionTokens.spatialFast(),
                    label = "classic_activity_chevron"
                )
                Icon(
                    imageVector = RunnerIcons.KeyboardArrowDown,
                    contentDescription = if (expanded) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand"),
                    tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = classicChevronRotation }
                )
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(4.dp))
                if (showReasoning) {
                    ReasoningBlock(
                        reasoning = reasoningText,
                        reasoningMs = reasoningMs.takeIf { it > 0 },
                        classicLook = classicLook
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                messages.forEach { message ->
                    when (message.role) {
                        MessageRole.PLAN -> PlanCard(
                            message = message,
                            awaitingDecision = message.id == planAwaitingId,
                            stepStates = stepStates,
                            onApprove = onApprovePlan,
                            onReject = onRejectPlan
                        )

                        MessageRole.NARRATION -> NarrationRow(text = message.content)

                        MessageRole.ASSISTANT -> CommentaryBlock(text = message.content)

                        MessageRole.TOOL_EXECUTION -> TimelineStepRow(
                            message = message,
                            showDetails = showDetails,
                            showStats = showStats,
                            onUndoTrash = onUndoTrash,
                            onOpenPreview = onOpenPreview,
                            onOpenSources = onOpenSources,
                            onOpenChanges = onOpenChanges
                        )

                        else -> Unit
                    }
                }
            } else if (toolMessages.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                toolMessages.take(3).forEach { message ->
                    CompactActionLine(message = message)
                }
                if (toolMessages.size > 3) {
                    val remaining = toolMessages.size - 3
                    Text(
                        text = tr(
                            "Ещё ${PluralUtils.actions(remaining)}",
                            "+$remaining more ${if (remaining == 1) "action" else "actions"}"
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.micro,
                        modifier = Modifier.padding(start = 15.dp, top = 1.dp, bottom = 2.dp)
                    )
                }
            }

            if (showTotals) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    thickness = 0.5.dp
                )
                Spacer(modifier = Modifier.height(4.dp))
                TaskTotalsRow(
                    changes = allChanges,
                    isActiveTurn = isActiveTurn,
                    actionCount = actionCount,
                    sourcesCount = distinctSources,
                    failedSteps = failedSteps,
                    onOpenChanges = { onOpenChanges(allChanges) }
                )
            }

            if (allSandboxArtifacts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(Spacing.sm))
                SandboxArtifactList(
                    artifacts = allSandboxArtifacts,
                    onOpenImagePreview = onOpenImagePreview,
                    onOpenWebPreview = onOpenPreview
                )
            }
        }
    }
}

/** Время хода: от первого сообщения до последнего завершённого действия. */
private fun currentActivityElapsed(
    messages: List<ChatMessage>,
    startedAt: Long,
    running: Boolean
): Long {
    if (startedAt <= 0L) return 0L
    val end = if (running) {
        System.currentTimeMillis()
    } else {
        val last = messages.lastOrNull() ?: return 0L
        last.timestamp + (last.toolDurationMs ?: 0L)
    }
    return (end - startedAt).coerceAtLeast(0L)
}

internal fun formatTimelineElapsed(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/** Короткая реплика модели внутри хода задачи. */
@Composable
private fun NarrationRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = RunnerIcons.ChatBubble,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(top = 1.dp)
                .size(13.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.label,
            lineHeight = 17.sp,
            fontStyle = FontStyle.Italic,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Свёрнутая строка действия внутри хода. Без вложенного раскрытия:
 * раскрывается вся карточка, а не отдельный шаг.
 */
@Composable
private fun CompactActionLine(message: ChatMessage) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolStatusIcon(message)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = message.content.ifBlank { message.toolName ?: tr("Действие", "Action") },
                color = if (message.isDeclined) {
                    MaterialTheme.colorScheme.outline
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontSize = TypeScale.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val summary = when {
                message.isRunning -> tr("выполняется…", "running…")
                !message.toolSummary.isNullOrBlank() -> message.toolSummary
                else -> null
            }
            if (summary != null) {
                Text(
                    text = summary,
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Промежуточная реплика модели внутри хода. Это не финальный ответ,
 * поэтому здесь нет копирования и озвучки.
 */
@Composable
private fun CommentaryBlock(text: String) {
    if (text.isBlank()) return
    val compact = text.length <= 240 && !text.contains("```") && !text.contains("|")
    if (compact) {
        NarrationRow(text = text)
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 2.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            MarkdownView(text = text)
        }
    }
}

/** Один шаг хода: действие, результат и раскрываемые детали. */
@Composable
private fun TimelineStepRow(
    message: ChatMessage,
    showDetails: Boolean,
    showStats: Boolean,
    onUndoTrash: (String) -> Unit,
    onOpenPreview: (WebPreviewSource) -> Unit,
    onOpenSources: (List<WebSource>) -> Unit,
    onOpenChanges: (List<FileChange>) -> Unit
) {
    val context = LocalContext.current
    val cleanTool = remember(message.toolName) {
        message.toolName?.substringAfterLast(':')?.trim().orEmpty()
    }
    val isSandboxCodeTool = cleanTool == SandboxTools.TOOL_RUN_PYTHON ||
        cleanTool == SandboxTools.TOOL_WRITE_FILE
    var detailsExpanded by remember(message.id) { mutableStateOf(false) }
    val hasDetails = (showDetails || isSandboxCodeTool) && (
            !message.toolArgs.isNullOrBlank() || !message.toolOutput.isNullOrBlank()
            )
    val undoRef = remember(message.toolOutput) {
        TrashStore.undoRefFromOutput(message.toolOutput)
    }
    val preview = remember(message.toolArgs, message.toolOutput) {
        findWebPreviewInToolCall(
            toolName = message.toolName.orEmpty(),
            args = message.toolArgs,
            output = message.toolOutput
        )
    }
    val shape = RunnerShapes.small
    val runningBackground = if (message.isRunning) {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
    } else {
        Color.Transparent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(runningBackground)
            .padding(horizontal = 4.dp, vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .clickable(enabled = hasDetails && !message.isRunning) {
                    detailsExpanded = !detailsExpanded
                }
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolStatusIcon(message)
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message.content,
                    color = if (message.isDeclined) {
                        MaterialTheme.colorScheme.outline
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = TypeScale.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val hasChanges = message.fileChanges.isNotEmpty()
                val detailLine = buildString {
                    if (!hasChanges && !message.toolSummary.isNullOrBlank()) append(message.toolSummary)
                    if (showStats && !message.isRunning && message.toolDurationMs != null) {
                        if (isNotEmpty()) append(" · ")
                        append(formatDuration(message.toolDurationMs))
                    }
                    if (message.isRunning) {
                        if (isNotEmpty()) append(" · ")
                        append(tr("выполняется…", "running…"))
                    }
                }
                if (detailLine.isNotBlank()) {
                    Text(
                        text = detailLine,
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (hasDetails && !message.isRunning) {
                Icon(
                    imageVector = RunnerIcons.KeyboardArrowDown,
                    contentDescription = if (detailsExpanded) tr("Свернуть", "Collapse") else tr("Детали", "Details"),
                    tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = if (detailsExpanded) 180f else 0f }
                )
            }
        }

        if (message.fileChanges.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            message.fileChanges.forEach { change ->
                ChangeLine(
                    change = change,
                    onClick = if (change.diff.isNullOrBlank()) {
                        null
                    } else {
                        { onOpenChanges(message.fileChanges) }
                    }
                )
            }
        }

        if (message.sources.isNotEmpty()) {
            Spacer(modifier = Modifier.height(5.dp))
            WebSourcesRow(
                sources = message.sources,
                onClick = { onOpenSources(message.sources) }
            )
        }

        if (undoRef != null) {
            Spacer(modifier = Modifier.height(5.dp))
            UndoTrashButton(
                label = undoLabel(undoRef),
                onClick = { onUndoTrash(undoRef.entryId) }
            )
        }

        if (preview != null) {
            Spacer(modifier = Modifier.height(5.dp))
            PreviewButton(
                label = tr("Открыть превью ${preview.title}", "Preview ${preview.title}"),
                onClick = { onOpenPreview(preview) }
            )
        }

        if (detailsExpanded && hasDetails) {
            Spacer(modifier = Modifier.height(7.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(7.dp))
            if (isSandboxCodeTool) {
                SandboxToolExpandedDetails(message = message)
            } else {
                if (!message.toolArgs.isNullOrBlank() && message.toolArgs != "{}") {
                    Text(
                        text = tr("Аргументы", "Arguments"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = message.toolArgs,
                        fontFamily = FontFamily.Monospace,
                        fontSize = TypeScale.caption,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                if (!message.toolOutput.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("Результат", "Output"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                manager.setPrimaryClip(
                                    ClipData.newPlainText(tr("Результат инструмента", "Tool output"), message.toolOutput)
                                )
                                Toast.makeText(context, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.ContentCopy,
                                contentDescription = tr("Копировать", "Copy"),
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    ToolOutputView(output = message.toolOutput)
                }
            }
        }
    }
}

/**
 * Свёрнутая строка вызова инструмента: «Сканирую Download · 143 файла».
 * Технические детали — только по нажатию.
 */
@Composable
private fun ToolCard(
    message: ChatMessage,
    showDetails: Boolean,
    showStats: Boolean,
    classicLook: Boolean = false,
    onUndoTrash: (String) -> Unit,
    onOpenPreview: (WebPreviewSource) -> Unit,
    onOpenSources: (List<WebSource>) -> Unit,
    onOpenImagePreview: (List<String>, Int) -> Unit = { _, _ -> }
) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val cleanTool = remember(message.toolName) {
        message.toolName?.substringAfterLast(':')?.trim().orEmpty()
    }
    val isSandboxCodeTool = cleanTool == SandboxTools.TOOL_RUN_PYTHON ||
        cleanTool == SandboxTools.TOOL_WRITE_FILE
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.spatialFast(),
        label = "chevron_rotation"
    )
    val hasDetails = (showDetails || isSandboxCodeTool) && (
            !message.toolArgs.isNullOrBlank() || !message.toolOutput.isNullOrBlank()
            )

    // Лёгкая плашка-аккордеон: едва заметный фон, волосяная рамка,
    // свернутый текст 12.5sp. Раскрытие — по тапу на всю строку.
    val compactShape = RunnerShapes.small
    val expandedStateDesc = if (expanded) tr("Развёрнуто", "Expanded") else tr("Свёрнуто", "Collapsed")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(compactShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f))
            .then(
                if (classicLook) {
                    Modifier.border(
                        BorderStroke(
                            0.5.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        ),
                        compactShape
                    )
                } else {
                    Modifier
                }
            )
            .animateContentSize(animationSpec = MotionTokens.fluidSpring())
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = expandedStateDesc
            }
            .clickable(enabled = hasDetails && !message.isRunning) { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolStatusIcon(message)
                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = message.content,
                    color = if (message.isDeclined) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (!message.toolSummary.isNullOrBlank()) {
                    Text(
                        text = "· ${message.toolSummary}",
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }

                // Время самой операции: сразу видно, что было узким местом — диск или сеть
                if (showStats && !message.isRunning && message.toolDurationMs != null) {
                    Text(
                        text = "· ${formatDuration(message.toolDurationMs)}",
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.8f),
                        fontSize = TypeScale.micro,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }

                // Раньше здесь стоял Spacer с weight(1f), а второй weight висел на заголовке —
                // ширина делилась пополам, и статус обрезался на пустом месте.
                Spacer(modifier = Modifier.width(6.dp))

                if (hasDetails && !message.isRunning) {
                    Icon(
                        imageVector = RunnerIcons.KeyboardArrowDown,
                        contentDescription = if (expanded) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand"),
                        tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                        modifier = Modifier
                            .size(14.dp)
                            .graphicsLayer { rotationZ = rotation }
                    )
                }
            }

            // Возврат из корзины виден прямо в свёрнутой карточке. Прятать
            // исправление ошибки за лишний тап — ровно то, чего не хватало
            // безвозвратному удалению.
            val undoRef = remember(message.toolOutput) {
                TrashStore.undoRefFromOutput(message.toolOutput)
            }
            if (undoRef != null) {
                Spacer(modifier = Modifier.height(7.dp))
                UndoTrashButton(
                    label = undoLabel(undoRef),
                    onClick = { onUndoTrash(undoRef.entryId) }
                )
            }

            // Источники веб-поиска: строка на виду, без раскрытия карточки.
            if (message.sources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                WebSourcesRow(
                    sources = message.sources,
                    onClick = { onOpenSources(message.sources) }
                )
            }

            if (expanded && hasDetails) {
                Spacer(modifier = Modifier.height(9.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
                Spacer(modifier = Modifier.height(8.dp))

                if (isSandboxCodeTool) {
                    SandboxToolExpandedDetails(message = message)
                } else {
                    if (!message.toolArgs.isNullOrBlank() && message.toolArgs != "{}") {
                        Text(
                            text = tr("Аргументы", "Arguments"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = message.toolArgs,
                            fontFamily = FontFamily.Monospace,
                            fontSize = TypeScale.caption,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.outline
                        )
                        Spacer(modifier = Modifier.height(9.dp))
                    }

                    if (!message.toolOutput.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("Результат", "Output"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    manager.setPrimaryClip(
                                        ClipData.newPlainText(tr("Результат инструмента", "Tool output"), message.toolOutput)
                                    )
                                    Toast.makeText(context, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.ContentCopy,
                                    contentDescription = tr("Копировать", "Copy"),
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        ToolOutputView(output = message.toolOutput)
                    }
                }
            }

            // Превью показываем и в свёрнутой карточке: агент только что создал
            // страницу, и лишний тап для её открытия ни к чему
            val preview = remember(message.toolArgs, message.toolOutput) {
                findWebPreviewInToolCall(
                    toolName = message.toolName.orEmpty(),
                    args = message.toolArgs,
                    output = message.toolOutput
                )
            }
            if (preview != null) {
                Spacer(modifier = Modifier.height(8.dp))
                PreviewButton(
                    label = tr("Открыть превью ${preview.title}", "Preview ${preview.title}"),
                    onClick = { onOpenPreview(preview) }
                )
            }

            if (message.sandboxArtifacts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(Spacing.sm))
                SandboxArtifactList(
                    artifacts = message.sandboxArtifacts,
                    onOpenImagePreview = onOpenImagePreview,
                    onOpenWebPreview = onOpenPreview
                )
            }
        }
    }
}

/** Компактная строка изменения под шагом: «Создан script.py · +42 · 2.1 KB». */
@Composable
private fun ChangeLine(
    change: FileChange,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunnerShapes.tiny)
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = changeIcon(change.kind),
            contentDescription = null,
            tint = changeColor(change.kind),
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = changeLabel(change),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (onClick != null) {
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = tr("Показать", "View"),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                fontSize = TypeScale.micro,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/** Итог хода: «Итог · 7 действий · 16 источников», файлы и замечания. */
@Composable
private fun TaskTotalsRow(
    changes: List<FileChange>,
    isActiveTurn: Boolean,
    actionCount: Int,
    sourcesCount: Int,
    failedSteps: List<ChatMessage>,
    onOpenChanges: () -> Unit
) {
    val totals = remember(changes) { changeTotals(changes) }
    val hasFailed = failedSteps.isNotEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isActiveTurn) {
                StatusPulsingDot(dotSize = 5.dp)
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (hasFailed) StatusWarning else StatusSuccess)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = when {
                        isActiveTurn -> tr("В работе", "In progress")
                        hasFailed -> tr("Итог с замечаниями", "Finished with issues")
                        else -> tr("Итог", "Summary")
                    },
                    color = if (!isActiveTurn && hasFailed) {
                        StatusWarning
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.Medium
                )
                val meta = buildList {
                    if (actionCount > 0) {
                        add(
                            tr(
                                PluralUtils.actions(actionCount),
                                if (actionCount == 1) "1 action" else "$actionCount actions"
                            )
                        )
                    }
                    if (sourcesCount > 0) {
                        add(
                            tr(
                                PluralUtils.sources(sourcesCount),
                                if (sourcesCount == 1) "1 source" else "$sourcesCount sources"
                            )
                        )
                    }
                }
                if (meta.isNotEmpty()) {
                    Text(
                        text = " · ${meta.joinToString(" · ")}",
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }
            if (changes.any { !it.diff.isNullOrBlank() }) {
                TextButton(
                    onClick = onOpenChanges,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = tr("Изменения", "Changes"),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = TypeScale.caption
                    )
                }
            }
        }

        if (changes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = RunnerIcons.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(13.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = fileTotalsText(totals),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (hasFailed) {
            Spacer(modifier = Modifier.height(3.dp))
            val errors = failedSteps.filter { it.isError }
            val declined = failedSteps.filter { it.isDeclined }
            val label = when {
                errors.isNotEmpty() && declined.isNotEmpty() -> tr("Замечания", "Issues")
                errors.isNotEmpty() -> tr("Ошибки", "Errors")
                else -> tr("Отклонено", "Declined")
            }
            val names = failedSteps.take(3).joinToString("; ") { failedStepLabel(it) }
            val suffix = if (failedSteps.size > 3) {
                tr(" и ещё ${failedSteps.size - 3}", " and ${failedSteps.size - 3} more")
            } else {
                ""
            }
            Text(
                text = "$label: $names$suffix",
                color = StatusWarning,
                fontSize = TypeScale.caption,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class ChangeTotals(
    val created: Int,
    val modified: Int,
    val deleted: Int,
    val moved: Int,
    val copied: Int,
    val added: Int,
    val removed: Int
)

/** Сводка по файлам: создание зеленеет, удаление краснеет, правки янтарные. */
@Composable
private fun fileTotalsText(totals: ChangeTotals): AnnotatedString {
    val createdColor = StatusSuccess
    val modifiedColor = StatusWarning
    val deletedColor = MaterialTheme.colorScheme.error
    val movedColor = MaterialTheme.colorScheme.primary
    return buildAnnotatedString {
        append(tr("Файлы: ", "Files: "))
        var first = true
        fun next() {
            if (!first) append(" · ")
            first = false
        }
        if (totals.created > 0) {
            next()
            withStyle(SpanStyle(color = createdColor)) {
                append(tr("создано ${totals.created}", "created ${totals.created}"))
            }
        }
        if (totals.modified > 0) {
            next()
            withStyle(SpanStyle(color = modifiedColor)) {
                append(tr("изменено ${totals.modified}", "modified ${totals.modified}"))
            }
        }
        if (totals.deleted > 0) {
            next()
            withStyle(SpanStyle(color = deletedColor)) {
                append(tr("удалено ${totals.deleted}", "deleted ${totals.deleted}"))
            }
        }
        if (totals.moved > 0) {
            next()
            withStyle(SpanStyle(color = movedColor)) {
                append(tr("перемещено ${totals.moved}", "moved ${totals.moved}"))
            }
        }
        if (totals.copied > 0) {
            next()
            withStyle(SpanStyle(color = movedColor)) {
                append(tr("скопировано ${totals.copied}", "copied ${totals.copied}"))
            }
        }
        if (totals.added > 0 || totals.removed > 0) {
            next()
            if (totals.added > 0) {
                withStyle(SpanStyle(color = createdColor)) {
                    append("+${totals.added}")
                }
            }
            if (totals.added > 0 && totals.removed > 0) append(" ")
            if (totals.removed > 0) {
                withStyle(SpanStyle(color = deletedColor)) {
                    append("-${totals.removed}")
                }
            }
        }
    }
}

/** Человеческая подпись упавшего шага вместо безликого «Выполняю команду». */
private fun failedStepLabel(step: ChatMessage): String {
    val summary = step.toolSummary?.takeIf {
        it.isNotBlank() &&
            !it.startsWith("Выполнено", ignoreCase = true) &&
            !it.startsWith("Done", ignoreCase = true) &&
            !it.startsWith("Completed", ignoreCase = true)
    }
    if (summary != null) return summary

    val rawName = step.toolName?.substringAfterLast(':')?.takeIf { it.isNotBlank() }
    return when (rawName) {
        "run_shell_command" -> tr("shell-команда", "shell command")
        "write_file" -> tr("запись файла", "file write")
        "delete_file" -> tr("удаление файла", "file delete")
        "move_file" -> tr("перемещение файла", "file move")
        "copy_file" -> tr("копирование файла", "file copy")
        "create_dir" -> tr("создание папки", "folder creation")
        "ui_click", "ui_long_click", "ui_type", "ui_scroll", "ui_global_action" ->
            tr("действие на экране", "screen action")
        "web_search" -> tr("поиск в сети", "web search")
        "web_fetch" -> tr("чтение страницы", "page fetch")
        null -> tr("действие", "action")
        else -> rawName
    }
}

private fun changeTotals(changes: List<FileChange>): ChangeTotals {
    var created = 0
    var modified = 0
    var deleted = 0
    var moved = 0
    var copied = 0
    var added = 0
    var removed = 0
    changes.forEach { change ->
        when (change.kind) {
            FileChangeKind.CREATED, FileChangeKind.DIR_CREATED -> created += change.itemCount
            FileChangeKind.MODIFIED -> modified += change.itemCount
            FileChangeKind.DELETED -> deleted += change.itemCount
            FileChangeKind.MOVED -> moved += change.itemCount
            FileChangeKind.COPIED -> copied += change.itemCount
        }
        added += change.linesAdded
        removed += change.linesRemoved
    }
    return ChangeTotals(created, modified, deleted, moved, copied, added, removed)
}

@Composable
internal fun changeIcon(kind: FileChangeKind): ImageVector = when (kind) {
    FileChangeKind.CREATED -> RunnerIcons.Add
    FileChangeKind.MODIFIED -> RunnerIcons.Edit
    FileChangeKind.DELETED -> RunnerIcons.Delete
    FileChangeKind.MOVED -> RunnerIcons.FolderOpen
    FileChangeKind.COPIED -> RunnerIcons.ContentCopy
    FileChangeKind.DIR_CREATED -> RunnerIcons.Folder
}

@Composable
internal fun changeColor(kind: FileChangeKind): Color = when (kind) {
    FileChangeKind.CREATED, FileChangeKind.DIR_CREATED -> StatusSuccess
    FileChangeKind.MODIFIED -> MaterialTheme.colorScheme.primary
    FileChangeKind.DELETED -> StatusWarning
    FileChangeKind.MOVED, FileChangeKind.COPIED -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun changeLabel(change: FileChange): String {
    val name = change.displayPath
    val base = when (change.kind) {
        FileChangeKind.CREATED -> if (change.itemCount == 1) {
            tr("Создан $name", "Created $name")
        } else {
            tr("Создано ${PluralUtils.files(change.itemCount)}", "Created ${change.itemCount} files")
        }
        FileChangeKind.MODIFIED -> if (change.itemCount == 1) {
            tr("Изменён $name", "Modified $name")
        } else {
            tr("Изменено ${PluralUtils.files(change.itemCount)}", "Modified ${change.itemCount} files")
        }
        FileChangeKind.DELETED -> if (change.itemCount == 1) {
            tr("Удалён $name", "Deleted $name")
        } else {
            tr("Удалено ${PluralUtils.files(change.itemCount)}", "Deleted ${change.itemCount} files")
        }
        FileChangeKind.MOVED -> if (change.itemCount == 1) {
            tr("Перемещён $name", "Moved $name")
        } else {
            tr("Перемещено ${PluralUtils.files(change.itemCount)}", "Moved ${change.itemCount} files")
        }
        FileChangeKind.COPIED -> tr("Скопирован $name", "Copied $name")
        FileChangeKind.DIR_CREATED -> tr("Создана папка $name", "Created folder $name")
    }
    val numbers = buildList {
        if (change.linesAdded > 0) add("+${change.linesAdded}")
        if (change.linesRemoved > 0) add("−${change.linesRemoved}")
    }
    val size = change.bytes
        ?.takeIf { it > 0 }
        ?.let { ToolDispatcher.formatFileSize(it) }
    return buildString {
        append(base)
        if (numbers.isNotEmpty()) {
            append(" · ")
            append(numbers.joinToString(" "))
        }
        if (size != null) {
            append(" · ")
            append(size)
        }
    }
}

/** Шторка изменений: по карточке на файл, внутри — построчный diff. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileChangesSheet(
    changes: List<FileChange>,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val totalFiles = changes.sumOf { it.itemCount }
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
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Изменения", "Changes"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.title,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = tr(
                        PluralUtils.files(totalFiles),
                        if (totalFiles == 1) "1 file" else "$totalFiles files"
                    ),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr(
                    "Красным — удалённые строки, зелёным — добавленные.",
                    "Red for removed lines, green for added."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(changes) { change ->
                    FileChangeCard(change = change)
                }
            }
        }
    }
}

@Composable
private fun FileChangeCard(change: FileChange) {
    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            0.7.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = changeIcon(change.kind),
                    contentDescription = null,
                    tint = changeColor(change.kind),
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = changeLabel(change),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    if (change.itemCount > 1) {
                        Text(
                            text = change.displayPath,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            val diff = change.diff
            if (!diff.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RunnerShapes.small,
                    border = BorderStroke(
                        0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = diffAnnotated(diff),
                        fontFamily = FontFamily.Monospace,
                        fontSize = TypeScale.caption,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else if (change.kind == FileChangeKind.MODIFIED) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = tr(
                        "Построчный diff недоступен: файл слишком большой или не читается.",
                        "Line diff unavailable: file is too large or unreadable."
                    ),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun diffAnnotated(diff: String): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(diff, colors) {
        buildAnnotatedString {
            val lines = diff.lines()
            lines.forEachIndexed { index, line ->
                val color = when {
                    line.startsWith("+") -> StatusSuccess
                    line.startsWith("-") -> colors.error
                    line.startsWith("…") -> colors.outline
                    else -> colors.onSurfaceVariant
                }
                withStyle(SpanStyle(color = color)) { append(line) }
                if (index != lines.lastIndex) append("\n")
            }
        }
    }
}

/**
 * Строка источников под карточкой веб-поиска: «5 источников · lenta.ru · habr.com».
 * Тап открывает шторку. Домены важнее номеров: человек узнаёт сайт до клика.
 */
@Composable
internal fun WebSourcesRow(
    sources: List<WebSource>,
    onClick: () -> Unit
) {
    val domains = remember(sources) {
        sources.map { it.domain }.filter { it.isNotBlank() }.distinct().take(3)
    }
    val shape = RunnerShapes.small
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
            .border(
                BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = RunnerIcons.Public,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = tr(
                PluralUtils.sources(sources.size),
                if (sources.size == 1) "1 source" else "${sources.size} sources"
            ),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = TypeScale.label,
            fontWeight = FontWeight.Medium
        )
        if (domains.isNotEmpty()) {
            Text(
                text = " · ${domains.joinToString(" · ")}",
                color = MaterialTheme.colorScheme.outline,
                fontSize = TypeScale.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = RunnerIcons.KeyboardArrowRight,
            contentDescription = tr("Открыть источники", "Open sources"),
            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.8f),
            modifier = Modifier.size(15.dp)
        )
    }
}

/** Шторка источников: карточки с доменом, заголовком и сниппетом. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebSourcesSheet(
    sources: List<WebSource>,
    onDismiss: () -> Unit,
    onOpenSource: (WebSource) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Источники", "Sources"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.title,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = tr(
                        PluralUtils.sources(sources.size),
                        if (sources.size == 1) "1 source" else "${sources.size} sources"
                    ),
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr(
                    "Нажмите на карточку, чтобы открыть страницу в браузере.",
                    "Tap a card to open the page in your browser."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(sources) { source ->
                    WebSourceCard(
                        source = source,
                        onClick = { onOpenSource(source) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WebSourceCard(
    source: WebSource,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            0.7.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = source.domain.take(1).uppercase(),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.title.ifBlank { source.domain },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = source.domain,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    fontSize = TypeScale.caption,
                    fontFamily = FontFamily.Monospace
                )
                if (source.snippet.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = source.snippet,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 16.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = RunnerIcons.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/**
 * Компактный индикатор режима «только чтение».
 *
 * Нужен именно в шапке: когда агент отказывается удалять или запускать,
 * без пометки это выглядит как поломка, а не как защита, которую включил сам
 * пользователь.
 */
@Composable
private fun ReadOnlyBadge() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        shape = RunnerShapes.tiny,
        modifier = Modifier.padding(end = 2.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = RunnerIcons.Visibility,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = tr("чтение", "read-only"),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontSize = TypeScale.micro,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * Возврат удалённого из корзины.
 *
 * Стоит прямо в карточке операции, свёрнутой по умолчанию: смысл корзины в том,
 * чтобы исправление ошибки было в один тап, а не в три.
 */
@Composable
internal fun UndoTrashButton(label: String, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val shape = RunnerShapes.small
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
            .border(
                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
                shape
            )
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = RunnerIcons.Undo,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = label,
                color = MaterialTheme.colorScheme.primary,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
internal fun ToolStatusIcon(message: ChatMessage) {
    // Компактный статус: маленькая точка вместо иконки 15dp.
    // Зелёная — успех, красная — ошибка, серая — отклонено/ожидание.
    when {
        message.isRunning -> CircularProgressIndicator(
            modifier = Modifier.size(11.dp),
            strokeWidth = 1.6.dp,
            color = MaterialTheme.colorScheme.primary
        )

        else -> {
            val dotColor = when {
                message.isDeclined -> MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                message.isError -> MaterialTheme.colorScheme.error
                else -> StatusSuccess
            }
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

/** Баннер вместо текстовой ошибки: объясняет, что делать, и даёт кнопку. */
private fun getErrorHint(text: String): String? {
    val lower = text.lowercase()
    return when {
        lower.contains("(401)") || lower.contains("401") ->
            tr(
                "Ключ не подходит выбранному провайдеру. Проверьте, что он от этого сервиса и что Base URL совпадает. Заголовок Authorization, если он задан, заменяет ключ.",
                "The API key doesn't match this provider. Make sure it belongs to this service and the Base URL is right. A custom Authorization header overrides the key."
            )
        lower.contains("(403)") || lower.contains("403") ->
            tr(
                "Провайдер запретил доступ: возможно, закончились средства, у ключа нет прав к этой модели или нужен VPN.",
                "Access denied by the provider: you may be out of credits, lack access to this model, or need a VPN."
            )
        lower.contains("(404)") || lower.contains("404") ->
            tr(
                "Проверьте Base URL: возможно, в адресе опечатка или провайдер убрал эту модель.",
                "Check the Base URL for typos, or switch to another model if this one was removed."
            )
        lower.contains("(429)") || lower.contains("429") ->
            tr(
                "Превышен лимит запросов или исчерпан баланс. Подождите пару минут или смените модель.",
                "Rate limit or quota exceeded. Wait a couple of minutes or switch models."
            )
        lower.contains("500") || lower.contains("502") || lower.contains("503") || lower.contains("504") ->
            tr(
                "Провайдер временно недоступен. Повторите запрос позже.",
                "The provider is temporarily unavailable. Try again shortly."
            )
        lower.contains("(400)") || lower.contains("400") || lower.contains("bad request") ->
            tr(
                "Провайдер отклонил запрос. Проверьте выбранную модель и параметры генерации.",
                "The provider rejected the request. Check the selected model and generation parameters."
            )
        lower.contains("авторизац") || lower.contains("unauthorized") ||
            lower.contains("api key") || lower.contains("ключ") ->
            tr(
                "Ключ не подходит выбранному провайдеру. Проверьте, что он от этого сервиса и что Base URL совпадает. Заголовок Authorization, если он задан, заменяет ключ.",
                "The API key doesn't match this provider. Make sure it belongs to this service and the Base URL is right. A custom Authorization header overrides the key."
            )
        lower.contains("доступ запрещ") || lower.contains("forbidden") || lower.contains("access denied") ->
            tr(
                "Провайдер запретил доступ: возможно, закончились средства, у ключа нет прав к этой модели или нужен VPN.",
                "Access denied by the provider: you may be out of credits, lack access to this model, or need a VPN."
            )
        lower.contains("не найден") || lower.contains("not found") ||
            lower.contains("модел") || lower.contains("model") ->
            tr(
                "Проверьте Base URL: возможно, в адресе опечатка или провайдер убрал эту модель.",
                "Check the Base URL for typos, or switch to another model if this one was removed."
            )
        lower.contains("лимит") || lower.contains("rate limit") ||
            lower.contains("too many requests") || lower.contains("quota") ->
            tr(
                "Превышен лимит запросов или исчерпан баланс. Подождите пару минут или смените модель.",
                "Rate limit or quota exceeded. Wait a couple of minutes or switch models."
            )
        lower.contains("сервер") || lower.contains("overloaded") ||
            lower.contains("перегруж") || lower.contains("service unavailable") ->
            tr(
                "Провайдер временно недоступен. Повторите запрос позже.",
                "The provider is temporarily unavailable. Try again shortly."
            )
        lower.contains("таймаут") || lower.contains("timeout") || lower.contains("timed out") ||
            lower.contains("сеть") || lower.contains("network") || lower.contains("connection") ->
            tr(
                "Нет связи с провайдером. Проверьте интернет, VPN или настройки прокси-сервера.",
                "Can't reach the provider. Check your internet connection, VPN, or proxy settings."
            )
        else -> null
    }
}

/** Разобранные данные карточки перенесённого контекста из другого чата. */
internal data class TransferredSummaryBannerData(
    val title: String,
    val markdownBody: String
)

/**
 * Распознаёт системное сообщение вида «Открыт новый чат со сводкой из «…»:\n\n<markdown>»,
 * чтобы показать его сворачиваемой тональной карточкой с настоящим рендером Markdown.
 */
internal fun parseTransferredSummaryBanner(text: String): TransferredSummaryBannerData? {
    val trimmed = text.trim()
    val isKnownPrefix = trimmed.startsWith("Открыт новый чат со сводкой") ||
        trimmed.startsWith("Started a new chat with summary", ignoreCase = true) ||
        trimmed.startsWith("New chat with summary", ignoreCase = true)
    if (!isKnownPrefix) return null
    val splitIdx = trimmed.indexOf("\n\n")
    if (splitIdx <= 0) return null
    val headerLine = trimmed.substring(0, splitIdx).trim().removeSuffix(":")
    val body = trimmed.substring(splitIdx + 2).trim()
    if (body.isBlank()) return null
    val sourceName = (
        Regex("«([^»]+)»").find(headerLine)
            ?: Regex("\"([^\"]+)\"").find(headerLine)
            ?: Regex("“([^”]+)”").find(headerLine)
        )?.groupValues?.getOrNull(1)?.trim().orEmpty()
    val title = if (sourceName.isNotEmpty()) {
        tr("Контекст из «$sourceName»", "Context from \"$sourceName\"")
    } else {
        tr("Перенесённый контекст", "Transferred context")
    }
    return TransferredSummaryBannerData(title = title, markdownBody = body)
}

/**
 * Сворачиваемая карточка перенесённой сводки: спокойный тональный блок с Markdown-рендером
 * вместо жёлтого предупреждения с сырыми звёздочками и бэктиками.
 */
@Composable
private fun TransferredSummaryCard(data: TransferredSummaryBannerData) {
    val haptic = LocalHapticFeedback.current
    var expanded by remember(data.markdownBody) { mutableStateOf(true) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.spatialFast(),
        label = "summary_chevron"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.5.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        expanded = !expanded
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = RunnerIcons.Article,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = data.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = RunnerIcons.KeyboardArrowDown,
                    contentDescription = if (expanded) tr("Свернуть сводку", "Collapse summary") else tr("Развернуть сводку", "Expand summary"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        MarkdownView(text = data.markdownBody)
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeBanner(
    text: String,
    isError: Boolean,
    action: MessageAction?,
    onAction: (MessageAction) -> Unit
) {
    val accent = if (isError) MaterialTheme.colorScheme.error else StatusWarning
    val isEnglish = AppLocale.isEnglish
    val hint = if (isError) remember(text, isEnglish) { getErrorHint(text) } else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RunnerShapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(BorderStroke(0.6.dp, accent.copy(alpha = 0.28f)), RunnerShapes.large)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = if (isError) RunnerIcons.Error else RunnerIcons.Info,
                contentDescription = null,
                tint = accent,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(15.dp)
            )
            Spacer(modifier = Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    lineHeight = 18.sp
                )
                if (hint != null) {
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = hint,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        fontSize = TypeScale.caption,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        if (action != null || isError) {
            val context = LocalContext.current
            Row(
                modifier = Modifier.padding(start = 24.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (action != null) {
                    val label = when (action) {
                        MessageAction.OPEN_SETTINGS -> tr("Открыть настройки", "Open settings")
                        MessageAction.OPEN_PROVIDER -> tr("Открыть провайдера", "Open provider")
                        MessageAction.OPEN_MODELS -> tr("Сменить модель", "Change model")
                        MessageAction.GRANT_STORAGE -> tr("Выдать доступ", "Grant access")
                        MessageAction.EXECUTE_DRY_RUN -> tr("Выполнить", "Run")
                        MessageAction.TEST_CONNECTION -> tr("Проверить соединение", "Test connection")
                        MessageAction.RETRY_OTHER_PROVIDER -> tr("Повторить на другом провайдере", "Retry on another provider")
                    }
                    TextButton(onClick = { onAction(action) }) {
                        Text(label, color = MaterialTheme.colorScheme.primary, fontSize = TypeScale.label)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                if (isError) {
                    TextButton(
                        onClick = {
                            CrashReportManager.copyReport(
                                context,
                                tr("Системное уведомление: $text", "System notice: $text")
                            )
                        }
                    ) {
                        Icon(
                            imageVector = RunnerIcons.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            tr("Скопировать отчёт", "Copy report"),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = TypeScale.label
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CrashReportBanner(onCopy: () -> Unit, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RunnerShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)), RunnerShapes.medium)
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = RunnerIcons.BugReport,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tr("Предыдущий запуск завершился сбоем", "Last session crashed"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = tr("Скопируйте отчёт и передайте разработчику", "Copy the report and share it with the developer"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
        }
        TextButton(
            onClick = onCopy,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = RunnerIcons.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(tr("Отчёт", "Report"), fontSize = TypeScale.caption, color = MaterialTheme.colorScheme.primary)
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = RunnerIcons.Close,
                contentDescription = tr("Закрыть", "Close"),
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
private fun PermissionBanner(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RunnerShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(BorderStroke(1.dp, StatusWarning.copy(alpha = 0.35f)), RunnerShapes.medium)
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = RunnerIcons.Warning,
            contentDescription = null,
            tint = StatusWarning,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(9.dp))
        Text(
            text = tr("Нужен доступ ко всем файлам", "All files access required"),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = TypeScale.label,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onOpenSettings) {
            Text(tr("Выдать доступ", "Grant access"), color = MaterialTheme.colorScheme.primary, fontSize = TypeScale.label)
        }
    }
}

/**
 * Подтверждение деструктивной операции с превью того, что именно будет затронуто.
 */
/**
 * First-run плашка разрешений: один раз при входе без прав предлагаем выдать
 * «Доступ ко всем файлам» (системный экран — тумблер в приложении право не даёт).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoragePromptSheet(
    onGrant: () -> Unit,
    onLater: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onLater,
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
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RunnerShapes.medium)
                        .background(StatusWarning.copy(alpha = 0.12f))
                        .border(
                            BorderStroke(1.dp, StatusWarning.copy(alpha = 0.30f)),
                            RunnerShapes.medium
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = RunnerIcons.Warning,
                        contentDescription = null,
                        tint = StatusWarning,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Доступ ко всем файлам", "All files access"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.title,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tr(
                            "Нужен, чтобы агент читал и раскладывал файлы",
                            "Needed for the agent to read and organize files"
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.label
                    )
                }
            }

            Text(
                text = tr(
                    "Без него файловые инструменты не сработают. Право выдаётся только в системных настройках. Кнопка ниже их откроет.",
                    "File tools won't work without it. Android requires granting this in system settings. The button below opens them."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.label,
                lineHeight = 19.sp
            )

            Button(
                onClick = onGrant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RunnerShapes.medium
            ) {
                Text(tr("Выдать доступ", "Grant access"), fontSize = TypeScale.body, fontWeight = FontWeight.Medium)
            }

            TextButton(
                onClick = onLater,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(tr("Позже", "Later"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = TypeScale.label)
            }
        }
    }
}

/**
 * Свёрнутое подтверждение: шторка ушла, но операция не отклонена.
 * Тап по плашке возвращает полную шторку.
 */
@Composable
private fun PendingConfirmationBar(
    request: ConfirmationRequest,
    onExpand: () -> Unit,
    onConfirm: () -> Unit,
    onReject: () -> Unit
) {
    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, StatusWarning.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clickable(onClick = onExpand)
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = RunnerIcons.Warning,
                contentDescription = null,
                tint = StatusWarning,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Ожидает подтверждения", "Awaiting confirmation"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = request.title,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onReject,
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text(
                    text = tr("Отклонить", "Decline"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }
            Button(
                // Если внутри список файлов с галочками, из компактной
                // плашки нельзя разрешать всё вслепую. Сначала раскрываем.
                onClick = { if (request.items.isNotEmpty()) onExpand() else onConfirm() },
                shape = RunnerShapes.medium,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text(
                    text = if (request.items.isNotEmpty()) tr("Проверить", "Review") else tr("Разрешить", "Allow"),
                    fontSize = TypeScale.caption
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmationBottomSheet(
    request: ConfirmationRequest,
    classicLook: Boolean = false,
    onCollapse: () -> Unit,
    onConfirm: (Set<String>?, Boolean) -> Unit,
    onReject: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // Складываем шторку, но не отклоняем операцию. Отклонение — только
    // отдельной кнопкой, иначе случайный тап по фону убивает задачу.
    fun collapse() {
        scope.launch {
            try {
                sheetState.hide()
            } catch (_: Exception) {
                // Шторка уже могла закрыться сама после свайпа или «назад».
            } finally {
                onCollapse()
            }
        }
    }

    // Список объектов с галочками: по умолчанию отмечено всё
    var selectedIds by remember(request.id) {
        mutableStateOf(request.items.map { it.id }.toSet())
    }
    // «Больше не спрашивать» действует только на это конкретное действие:
    // разрешение открыть YouTube не отменяет вопрос при удалении папки.
    var remember by remember(request.id) { mutableStateOf(false) }
    val hasItems = request.items.isNotEmpty()
    val allSelected = !hasItems || selectedIds.size == request.items.size

    ModalBottomSheet(
        onDismissRequest = { collapse() },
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
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.title,
                        fontWeight = FontWeight.Medium
                    )
                    if (classicLook) {
                        Text(
                            text = tr("Подтверждение операции", "Action confirmation"),
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.label
                        )
                    }
                }
                IconButton(onClick = { collapse() }) {
                    Icon(
                        imageVector = RunnerIcons.KeyboardArrowDown,
                        contentDescription = tr("Свернуть подтверждение", "Collapse confirmation"),
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            if (classicLook) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RunnerShapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = request.details,
                        fontFamily = FontFamily.Monospace,
                        fontSize = TypeScale.caption,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (request.preview.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                        shape = RunnerShapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = request.preview,
                            fontFamily = FontFamily.Monospace,
                            fontSize = TypeScale.caption,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RunnerShapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = request.details,
                            fontFamily = FontFamily.Monospace,
                            fontSize = TypeScale.caption,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (request.preview.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                thickness = 0.5.dp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = request.preview,
                                fontFamily = FontFamily.Monospace,
                                fontSize = TypeScale.caption,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = RunnerIcons.Warning,
                    contentDescription = null,
                    tint = StatusWarning,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp)
                )
                Spacer(modifier = Modifier.width(9.dp))
                Text(
                    text = request.warning,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label,
                    lineHeight = 18.sp
                )
            }

            // Список с галочками: пользователь снимает то, что удалять не нужно
            if (hasItems) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("Что удалить", "Items to delete"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = tr("${selectedIds.size} из ${request.items.size}", "${selectedIds.size} of ${request.items.size}"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RunnerShapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        request.items.forEach { item ->
                            val checked = item.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedIds = if (checked) {
                                            selectedIds - item.id
                                        } else {
                                            selectedIds + item.id
                                        }
                                    }
                                    .padding(end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedIds = if (isChecked) {
                                            selectedIds + item.id
                                        } else {
                                            selectedIds - item.id
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = MaterialTheme.colorScheme.primary,
                                        checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                                        uncheckedColor = MaterialTheme.colorScheme.outline
                                    )
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = TypeScale.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.detail.isNotBlank()) {
                                        Text(
                                            text = item.detail,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = TypeScale.caption,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Запоминание конкретного действия. Показываем только когда его
            // есть смысл запоминать: удаление папки со списком файлов —
            // разовое действие, повторять его «молча» опасно. И только если
            // операция вообще опознаваема: иначе подпись пустая и галочка
            // разрешила бы все вызовы инструмента разом.
            if (!hasItems && request.canRemember) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RunnerShapes.medium)
                        .clickable { remember = !remember }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = remember,
                        onCheckedChange = { remember = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                            checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                            uncheckedColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Больше не спрашивать это действие", "Don't ask again for this action"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.label
                        )
                        Text(
                            text = tr(
                                "Повтор этой же операции пойдёт без подтверждения. " +
                                    "Другие действия всё равно спросят.",
                                "Repeating this exact action won't prompt again. " +
                                    "Other actions will still ask."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RunnerShapes.medium
                ) {
                    Text(tr("Отклонить", "Decline"), fontSize = TypeScale.body)
                }

                Button(
                    onClick = { onConfirm(if (hasItems) selectedIds else null, remember) },
                    enabled = !hasItems || selectedIds.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        disabledContentColor = MaterialTheme.colorScheme.outline
                    ),
                    shape = RunnerShapes.medium
                ) {
                    Text(
                        text = when {
                            !hasItems -> tr("Разрешить", "Allow")
                            allSelected -> tr("Удалить все", "Delete all")
                            else -> tr(
                                "Удалить ${PluralUtils.files(selectedIds.size)}",
                                if (selectedIds.size == 1) "Delete 1 file" else "Delete ${selectedIds.size} files"
                            )
                        },
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

/**
 * Умный генератор контекстных подсказок следующих шагов (Smart Follow-up Pills) под финальным ответом ассистента.
 * Анализирует структуру ответа (код, таблицы, пути, ошибки, сравнения) и выдает 2-3 релевантных действия.
 */
object SmartFollowUpGenerator {
    fun generate(content: String): List<String> {
        val trimmed = content.trim()
        if (trimmed.length < 15) return emptyList()

        val suggestions = mutableListOf<String>()

        val hasCode = trimmed.contains("```")
        val hasTable = trimmed.contains("|") && trimmed.contains("---")
        val hasPaths = trimmed.contains("/storage/") || trimmed.contains("/sdcard/") ||
            Regex("""\.(kt|py|sh|json|txt|md|zip|tar|apk|png|jpg)\b""").containsMatchIn(trimmed)
        val lastLines = trimmed.lines().takeLast(3).map { it.trim() }
        val endsWithQuestion = lastLines.any { it.endsWith("?") }
        val hasError = trimmed.contains("ошибк", ignoreCase = true) ||
            trimmed.contains("error", ignoreCase = true) ||
            trimmed.contains("exception", ignoreCase = true) ||
            trimmed.contains("failed", ignoreCase = true) ||
            trimmed.contains("исправ", ignoreCase = true)
        val isComparison = trimmed.contains("сравнен", ignoreCase = true) ||
            trimmed.contains("преимуществ", ignoreCase = true) ||
            trimmed.contains("отличи", ignoreCase = true) ||
            trimmed.contains("compar", ignoreCase = true) ||
            trimmed.contains("pros and cons", ignoreCase = true) ||
            trimmed.contains("difference", ignoreCase = true) ||
            trimmed.contains("vs", ignoreCase = true)
        val isGuide = trimmed.contains("шаг 1", ignoreCase = true) ||
            trimmed.contains("инструкци", ignoreCase = true) ||
            trimmed.contains("step 1", ignoreCase = true) ||
            trimmed.contains("instructions", ignoreCase = true) ||
            Regex("""^\d+\.\s+""", RegexOption.MULTILINE).containsMatchIn(trimmed)

        when {
            hasCode -> {
                suggestions.add(tr("Объяснить код пошагово", "Explain step by step"))
                suggestions.add(tr("Оптимизировать код", "Optimize this code"))
                suggestions.add(tr("Добавить обработку ошибок", "Add error handling"))
            }
            hasTable -> {
                suggestions.add(tr("Сравнить подробнее", "Compare in detail"))
                suggestions.add(tr("Какой вариант лучше?", "Which option is best?"))
                suggestions.add(tr("Сохранить в файл", "Save to file"))
            }
            hasError -> {
                suggestions.add(tr("Как это исправить?", "How do I fix this?"))
                suggestions.add(tr("Показать рабочий пример", "Show a working example"))
                suggestions.add(tr("В чём причина ошибки?", "What caused this error?"))
            }
            hasPaths -> {
                suggestions.add(tr("Показать подробности о файлах", "Show file details"))
                suggestions.add(tr("Что ещё здесь можно сделать?", "What else can we do here?"))
                suggestions.add(tr("Сохранить результат", "Save results"))
            }
            isComparison -> {
                suggestions.add(tr("Какой вариант выбрать?", "Which should I choose?"))
                suggestions.add(tr("Сравнить по скорости и ресурсам", "Compare speed & resources"))
                suggestions.add(tr("Показать пример использования", "Show usage example"))
            }
            isGuide -> {
                suggestions.add(tr("Что делать дальше?", "What's next?"))
                suggestions.add(tr("Показать пример реализации", "Show an example"))
                suggestions.add(tr("Какие могут быть сложности?", "What are the gotchas?"))
            }
            endsWithQuestion -> {
                suggestions.add(tr("Да, продолжи", "Yes, continue"))
                suggestions.add(tr("Расскажи подробнее", "Tell me more"))
                suggestions.add(tr("Предложи другой вариант", "Suggest another option"))
            }
        }

        return suggestions.distinct().take(3)
    }
}

@Composable
private fun SmartFollowUpRow(
    suggestions: List<String>,
    onSelect: (String) -> Unit
) {
    if (suggestions.isEmpty()) return

    val haptic = LocalHapticFeedback.current

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(suggestions) { suggestion ->
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(suggestion)
                },
                shape = RunnerShapes.pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.62f)
            ) {
                Text(
                    text = suggestion,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/** Минимальный процент заполнения контекста, начиная с которого бейдж появляется в шапке. */
internal const val CONTEXT_BADGE_MIN_VISIBLE_PERCENT = 65

/** Показываем индикатор заполнения контекста в шапке только когда бюджет реально начинает расходоваться. */
internal fun shouldShowContextBadge(usage: ContextUsage): Boolean =
    usage.usedChars > 0 && usage.percent >= CONTEXT_BADGE_MIN_VISIBLE_PERCENT

/** Живой компактный пилюльный индикатор заполнения бюджета контекста в шапке чата. */
@Composable
private fun ContextUsageBadge(
    usage: ContextUsage,
    onClick: () -> Unit
) {
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accent = when {
        usage.isCritical -> MaterialTheme.colorScheme.error
        usage.isWarning -> if (isDarkSurface) StatusWarning else Color(0xFFB45309)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val containerColor = when {
        usage.isCritical -> MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
        usage.isWarning -> accent.copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
    }

    Surface(
        onClick = onClick,
        shape = RunnerShapes.pill,
        color = containerColor,
        modifier = Modifier
            .heightIn(min = accessibleTouchSize(36.dp))
            .semantics(mergeDescendants = true) {
                role = Role.Button
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = "${usage.percent}%",
                color = accent,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/** Форматирует объём контекста в русской нотации с десятичной запятой и разрядами. */
internal fun formatContextUsageSummary(usedChars: Int, budgetChars: Int): String {
    val safeUsed = usedChars.coerceAtLeast(0)
    val safeBudget = budgetChars.coerceAtLeast(1)
    val usedKb = safeUsed / 1024f
    val budgetKb = kotlin.math.round(safeBudget / 1024f).toInt().coerceAtLeast(1)
    val approxTokens = if (safeUsed > 0) (safeUsed / 4).coerceAtLeast(1) else 0
    if (AppLocale.isEnglish) {
        val usedKbEn = String.format(java.util.Locale.US, "%.1f", usedKb)
        val budgetEn = formatGroupedInt(budgetKb, ',')
        val tokensEn = formatGroupedInt(approxTokens, ',')
        return "$usedKbEn KB of $budgetEn KB · ~$tokensEn tok"
    }
    val usedKbStr = String.format(java.util.Locale.US, "%.1f", usedKb).replace('.', ',')
    val budgetStr = formatGroupedInt(budgetKb)
    val tokensStr = formatGroupedInt(approxTokens)
    return "$usedKbStr КБ из $budgetStr КБ · ~$tokensStr ток."
}

private fun formatGroupedInt(value: Int, separator: Char = '\u00A0'): String {
    val digits = value.coerceAtLeast(0).toString()
    if (digits.length <= 3) return digits
    val sb = StringBuilder(digits.length + digits.length / 3)
    val firstGroupLen = digits.length % 3
    var index = 0
    if (firstGroupLen > 0) {
        sb.append(digits, 0, firstGroupLen)
        index = firstGroupLen
    }
    while (index < digits.length) {
        if (sb.isNotEmpty()) sb.append(separator)
        sb.append(digits, index, index + 3)
        index += 3
    }
    return sb.toString()
}

/** Нижняя шторка памяти диалога с быстрыми действиями сжатия и переноса сводки. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContextUsageSheet(
    usage: ContextUsage,
    isRunning: Boolean,
    onCompact: () -> Unit,
    onNewChatWithSummary: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accent = when {
        usage.isCritical -> MaterialTheme.colorScheme.error
        usage.isWarning -> if (isDarkSurface) StatusWarning else Color(0xFFB45309)
        else -> MaterialTheme.colorScheme.primary
    }
    val badgeBg = when {
        usage.isCritical -> MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
        usage.isWarning -> accent.copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val isEnglish = AppLocale.isEnglish
    val summaryLine = remember(usage.usedChars, usage.budgetChars, isEnglish) {
        formatContextUsageSummary(usage.usedChars, usage.budgetChars)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Память диалога", "Context window"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.headline,
                    fontWeight = FontWeight.SemiBold
                )
                Surface(
                    shape = RunnerShapes.pill,
                    color = badgeBg
                ) {
                    Text(
                        text = "${usage.percent}%",
                        color = accent,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((usage.percent / 100f).coerceIn(0.02f, 1f))
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = summaryLine,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.label
            )

            if (usage.isCritical || usage.isWarning) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (usage.isCritical) {
                        tr(
                            "Старые сообщения скоро начнут обрезаться автоматически.",
                            "Older messages will soon be trimmed automatically."
                        )
                    } else {
                        tr(
                            "Занято больше 75% бюджета — можно сжать историю заранее.",
                            "Over 75% full — you can compact history early."
                        )
                    },
                    color = accent,
                    fontSize = TypeScale.caption,
                    lineHeight = 17.sp
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = onCompact,
                enabled = !isRunning,
                shape = RunnerShapes.pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = tr("Сжать историю", "Compact history"),
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            FilledTonalButton(
                onClick = onNewChatWithSummary,
                enabled = !isRunning,
                shape = RunnerShapes.pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = tr("Новый чат со сводкой", "New chat with summary"),
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/** Нижняя шторка действий со своим сообщением в чате (вместо выпадающего меню поверх ленты). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UserMessageActionsSheet(
    message: ChatMessage,
    canFork: Boolean,
    onFork: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val isEnglish = AppLocale.isEnglish
    val previewText = remember(message.content, message.imageUris.size, message.attachments.size, isEnglish) {
        val clean = message.content.trim().replace(Regex("\\s+"), " ")
        when {
            clean.isNotEmpty() -> clean
            message.imageUris.isNotEmpty() -> tr(
                PluralUtils.pluralize(message.imageUris.size, "фото", "фото", "фото"),
                if (message.imageUris.size == 1) "1 photo" else "${message.imageUris.size} photos"
            )
            message.attachments.isNotEmpty() -> tr(
                PluralUtils.files(message.attachments.size),
                if (message.attachments.size == 1) "1 file" else "${message.attachments.size} files"
            )
            else -> tr("Сообщение", "Message")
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
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RunnerShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.58f)
            ) {
                Text(
                    text = previewText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canFork) {
                    MessageSheetActionRow(
                        icon = RunnerIcons.Layers,
                        label = tr("Ветка отсюда", "Branch from here"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFork()
                        }
                    )
                }
                if (message.content.isNotBlank()) {
                    MessageSheetActionRow(
                        icon = RunnerIcons.ContentCopy,
                        label = tr("Копировать", "Copy"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCopy()
                        }
                    )
                    MessageSheetActionRow(
                        icon = RunnerIcons.Edit,
                        label = tr("Изменить", "Edit"),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEdit()
                        }
                    )
                }
                MessageSheetActionRow(
                    icon = RunnerIcons.Refresh,
                    label = tr("Повторить", "Retry"),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRetry()
                    }
                )
            }
        }
    }
}

@Composable
private fun MessageSheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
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
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.body,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/** Нижняя шторка быстрого повтора последнего запроса через другого настроенного провайдера. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RetryProviderSheet(
    providers: List<com.runner.app.data.Provider>,
    onSelect: (com.runner.app.data.Provider) -> Unit,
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
                text = tr("Повторить на другом провайдере", "Retry on another provider"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.headline,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                providers.forEach { alt ->
                    val brandLogo = remember(alt.activeModel, alt.id, alt.name, alt.baseUrl) {
                        ProviderLogos.forModelOrProvider(
                            modelId = alt.activeModel,
                            providerId = alt.id,
                            providerName = alt.name,
                            baseUrl = alt.baseUrl
                        )
                    }
                    val monogram = remember(alt.activeModel, alt.name, alt.baseUrl) {
                        ProviderLogos.monogramFor(
                            modelId = alt.activeModel,
                            providerName = alt.name,
                            baseUrl = alt.baseUrl
                        )
                    }
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(alt)
                        },
                        shape = RunnerShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BrandLogoOrMonogram(
                                logo = brandLogo,
                                monogram = monogram,
                                tint = if (brandLogo != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                iconSize = 18.dp,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = alt.name,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.body,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatModelName(alt.activeModel),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = TypeScale.caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = RunnerIcons.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Панель сообщений в очереди над `ChatInputBar` — запускаются сразу после завершения текущего хода. */
@Composable
private fun QueuedMessagesBar(
    items: List<QueuedMessage>,
    isRunning: Boolean,
    onRemove: (String) -> Unit,
    onRunNow: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isRunning) {
                        tr(
                            "В очереди (${items.size}) · запустится после текущего хода",
                            "Queued (${items.size}) · runs next"
                        )
                    } else {
                        tr(
                            "В очереди (${items.size}) · приостановлено",
                            "Queued (${items.size}) · paused"
                        )
                    },
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = TypeScale.micro,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!isRunning) {
                    TextButton(
                        onClick = onRunNow,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Text(tr("Запустить", "Run now"), fontSize = TypeScale.micro)
                    }
                }
            }
            items.forEach { queued ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RunnerShapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.62f))
                        .padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val preview = buildString {
                        val firstLine = queued.prompt.lineSequence()
                            .map { it.trim() }
                            .firstOrNull { it.isNotEmpty() }
                            .orEmpty()
                        if (firstLine.isNotEmpty()) append(firstLine)
                        val extra = buildList {
                            if (queued.images.isNotEmpty()) {
                                add(tr("фото: ${queued.images.size}", "photos: ${queued.images.size}"))
                            }
                            if (queued.files.isNotEmpty()) {
                                add(tr("файлы: ${queued.files.size}", "files: ${queued.files.size}"))
                            }
                        }
                        if (extra.isNotEmpty()) {
                            if (isNotEmpty()) append(" · ")
                            append(extra.joinToString(", "))
                        }
                    }.ifBlank { tr("Сообщение в очереди", "Queued message") }

                    Text(
                        text = preview,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { onRemove(queued.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Close,
                            contentDescription = tr("Убрать из очереди", "Remove from queue"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Компактная плашка «Запомнил: … [Отменить]» над полем ввода.
 * Появляется после тихого сохранения факта агентом или командой `/memory`.
 */
@Composable
private fun MemorySavedBannerBar(
    banner: MemorySavedBanner,
    onOpenMemory: () -> Unit,
    onUndo: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.84f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 11.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = RunnerIcons.Psychology,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        append(tr("Запомнил: ", "Remembered: "))
                    }
                    append(banner.content)
                },
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clip(RunnerShapes.small)
                    .clickable(onClick = onOpenMemory)
                    .padding(vertical = 2.dp)
            )
            TextButton(
                onClick = onUndo,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(26.dp)
            ) {
                Text(
                    text = tr("Отменить", "Undo"),
                    fontSize = TypeScale.micro,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = RunnerIcons.Close,
                    contentDescription = tr("Скрыть", "Dismiss"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationSavedBannerBar(
    banner: AutomationSavedBanner,
    isTesting: Boolean,
    onTest: () -> Unit,
    onOpenAutomations: () -> Unit,
    onFixPermission: (AutomationPolicy.MissingPermissionKind) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = RunnerIcons.CheckCircle,
                    contentDescription = null,
                    tint = StatusSuccess,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            ) {
                                append(
                                    if (banner.isUpdated) {
                                        tr("Обновлено: ", "Updated: ")
                                    } else {
                                        tr("Создано: ", "Created: ")
                                    }
                                )
                            }
                            append(banner.ruleName)
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (banner.triggerSummary.isNotBlank()) {
                        Text(
                            text = banner.triggerSummary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.micro,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = RunnerIcons.Close,
                        contentDescription = tr("Скрыть", "Dismiss"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RunnerShapes.pill,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    onClick = onTest,
                    enabled = !isTesting
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(
                                strokeWidth = 1.8.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                        } else {
                            Icon(
                                imageVector = RunnerIcons.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = tr("Протестировать", "Test"),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = TypeScale.micro,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Surface(
                    shape = RunnerShapes.pill,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    onClick = onOpenAutomations
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = tr("Открыть в /auto", "Open in /auto"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.micro,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                banner.missingPermission?.let { kind ->
                    Surface(
                        shape = RunnerShapes.pill,
                        color = MaterialTheme.colorScheme.errorContainer,
                        onClick = { onFixPermission(kind) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = missingPermissionActionLabel(kind),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontSize = TypeScale.micro,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun missingPermissionActionLabel(kind: AutomationPolicy.MissingPermissionKind): String = when (kind) {
    AutomationPolicy.MissingPermissionKind.ACCESSIBILITY ->
        tr("Включить Спецвозможности", "Enable Accessibility")
    AutomationPolicy.MissingPermissionKind.NOTIFICATION_LISTENER ->
        tr("Доступ к уведомлениям", "Notification access")
    AutomationPolicy.MissingPermissionKind.BLUETOOTH_CONNECT ->
        tr("Разрешить Bluetooth", "Allow Bluetooth")
    AutomationPolicy.MissingPermissionKind.POST_NOTIFICATIONS ->
        tr("Разрешить пуши", "Allow notifications")
    AutomationPolicy.MissingPermissionKind.EXACT_ALARMS ->
        tr("Точные будильники", "Exact alarms")
    AutomationPolicy.MissingPermissionKind.BATTERY_OPTIMIZATION ->
        tr("Снять лимит батареи", "Unrestrict battery")
}

