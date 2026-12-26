package com.runner.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.util.Log
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.core.view.WindowCompat
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.runner.app.data.WinterThemePolicy
import com.runner.app.service.MacroRecorder
import com.runner.app.ui.ChatScreen
import com.runner.app.ui.components.LocalWinterThemeActive
import com.runner.app.ui.MacroReviewAndCompileSheet
import com.runner.app.ui.LiveAgentManager
import com.runner.app.ui.LiveFloatingOverlay
import com.runner.app.ui.MainViewModel
import com.runner.app.ui.OnboardingWizard
import com.runner.app.util.CrashReportManager
import com.runner.app.ui.SettingsInitialSection
import com.runner.app.ui.SettingsScreen
import com.runner.app.ui.components.AppDrawerContent
import com.runner.app.ui.components.DisclaimerDialog
import com.runner.app.ui.components.InstructionProfileQuickSheet
import com.runner.app.ui.components.SupportSheet
import com.runner.app.ui.components.formatActiveProfileBadge
import com.runner.app.ui.theme.ApplyAccessibilitySetting
import com.runner.app.ui.theme.ApplyMotionSetting
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RunnerTheme
import com.runner.app.ui.theme.closeRespectingMotion
import com.runner.app.ui.theme.openRespectingMotion
import com.runner.app.util.ApplyLanguageSetting
import com.runner.app.util.SharePayload
import com.runner.app.util.tr
import kotlinx.coroutines.launch

private enum class Screen {
    CHAT,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var showingCrashDialog: Boolean = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        if (!showingCrashDialog) {
            viewModel.checkAllPermissions()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge включает синхронную анимацию WindowInsetsAnimation (IME):
        // поле ввода плавно едет вместе с выезжающей клавиатурой без резкого скачка.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        CrashReportManager.init(applicationContext)

        // Если прошлый запуск упал, показываем стек нативным диалогом,
        // а не запускаем Compose и не трогаем ленивую MainViewModel: иначе
        // приложение повторно упадёт в onStart/onResume при сбое в init ViewModel.
        val pendingCrash = CrashReportManager.getPendingCrashReport(this)
        if (pendingCrash != null) {
            showingCrashDialog = true
            showCrashReportDialog(pendingCrash)
            return
        }

        handleIntent(intent)
        maybeRequestInitialPermissions()
        setContent {
            val themeConfig by viewModel.themeConfig.collectAsState()
            RunnerTheme(themeConfig = themeConfig) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation(viewModel = viewModel)
                }
            }
        }
    }

    private fun maybeRequestInitialPermissions() {
        val permissions = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.RECORD_AUDIO)
        }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.READ_CONTACTS)
        }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.CALL_PHONE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val prefs = getSharedPreferences("runner_permissions", Context.MODE_PRIVATE)
        val requestedOnce = prefs.getBoolean("initial_permissions_requested", false)
        if (!requestedOnce && permissions.isNotEmpty()) {
            prefs.edit().putBoolean("initial_permissions_requested", true).apply()
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    override fun onStart() {
        super.onStart()
        if (showingCrashDialog) return
        viewModel.setAppInForeground(true)
    }

    override fun onStop() {
        super.onStop()
        if (showingCrashDialog) return
        viewModel.setAppInForeground(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (showingCrashDialog) return
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val shortcutRuleId = com.runner.app.service.AutomationShortcuts.extractVerifiedRuleId(this, intent)
        if (!shortcutRuleId.isNullOrBlank()) {
            viewModel.testAutomationRule(shortcutRuleId, bypassConditions = true) { msg ->
                Toast.makeText(this, msg.take(120), Toast.LENGTH_SHORT).show()
            }
            return
        }
        val sessionId = intent?.getStringExtra("SESSION_ID")
        if (!sessionId.isNullOrBlank()) {
            viewModel.openSession(sessionId)
        }
        val shared = SharePayload.extractFromIntent(this, intent)
        if (shared != null) {
            viewModel.enqueueSharedIntake(shared)
        }
    }

    override fun onResume() {
        super.onResume()
        if (showingCrashDialog) return
        // Пользователь мог вернуться с системного экрана выдачи прав
        viewModel.checkAllPermissions()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Не гасим плавающий оверлей Live-режима при повороте экрана или
        // выгрузке Activity системой, пока Live-задача ещё выполняется.
        if (isFinishing && !isChangingConfigurations && !LiveAgentManager.isExecuting) {
            LiveFloatingOverlay.dismiss()
        }
    }

    /**
     * Нативный диалог с прошлым стеком. Специально без Compose и без
     * кастомных шрифтов: если падение связано с ними, экран всё равно
     * должен открыться и дать скопировать отчёт.
     */
    private fun showCrashReportDialog(report: String) {
        val text = TextView(this).apply {
            text = report
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(32, 24, 32, 24)
        }
        val scroll = ScrollView(this).apply { addView(text) }
        var finished = false

        val dialog = AlertDialog.Builder(this)
            .setTitle(tr("Runner упал в прошлый раз", "Runner crashed last time"))
            .setView(scroll)
            .setPositiveButton(tr("Скопировать", "Copy")) { _, _ ->
                finished = true
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Runner crash", report))
                CrashReportManager.clearPendingCrashReport(this)
                recreate()
            }
            .setNeutralButton(tr("Поделиться", "Share")) { _, _ ->
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, report)
                }
                startActivity(Intent.createChooser(send, tr("Отправить отчёт", "Share crash report")))
            }
            .setNegativeButton(tr("Продолжить", "Continue")) { _, _ ->
                finished = true
                CrashReportManager.clearPendingCrashReport(this)
                recreate()
            }
            .setOnCancelListener {
                finished = true
                CrashReportManager.clearPendingCrashReport(this)
                recreate()
            }
            .create()

        // «Поделиться» закрывает диалог, но приложение не должно остаться
        // на пустом экране: после отправки перезапускаем уже обычный UI.
        dialog.setOnDismissListener {
            if (!finished) {
                CrashReportManager.clearPendingCrashReport(this)
                recreate()
            }
        }
        dialog.show()
    }
}

@Composable
fun AppNavigation(viewModel: MainViewModel) {
    var currentScreen by remember { mutableStateOf(Screen.CHAT) }
    var pendingProviderId by remember { mutableStateOf<String?>(null) }
    var pendingSettingsSection by remember { mutableStateOf(SettingsInitialSection.ROOT) }
    var showSupportSheet by remember { mutableStateOf(false) }
    var showProfilesSheet by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val rootView = LocalView.current

    fun dismissIme() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(rootView.windowToken, 0)
    }

    val sessions by viewModel.sessions.collectAsState()
    val currentSessionId by viewModel.currentSessionId.collectAsState()
    val sessionsQuery by viewModel.sessionsQuery.collectAsState()
    val searchSnippets by viewModel.searchSnippets.collectAsState()
    val providers by viewModel.providers.collectAsState()
    val trashState by viewModel.trashState.collectAsState()
    val uiMacros by viewModel.uiMacros.collectAsState()
    val userMemories by viewModel.userMemories.collectAsState()
    val mcpServers by viewModel.mcpServers.collectAsState()
    val automationRules by viewModel.automationRules.collectAsState()
    val recorderState by MacroRecorder.state.collectAsState()
    val pendingSharedIntake by viewModel.pendingSharedIntake.collectAsState()

    LaunchedEffect(pendingSharedIntake?.id) {
        if (pendingSharedIntake != null && currentScreen != Screen.CHAT) {
            currentScreen = Screen.CHAT
        }
    }

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            viewModel.refreshTrash()
        }
    }

    // Скрываем системную клавиатуру при любом открытии/закрытии шторки (и по кнопке,
    // и при начале свайпа от левого края), не мешая поиску внутри уже открытого меню.
    LaunchedEffect(drawerState) {
        var previousOffset = Float.NaN
        snapshotFlow {
            Triple(drawerState.currentValue, drawerState.targetValue, drawerState.currentOffset)
        }.collect { (current, target, offset) ->
            val startedDraggingFromClosed =
                current == DrawerValue.Closed &&
                    !previousOffset.isNaN() &&
                    !offset.isNaN() &&
                    (offset - previousOffset) > 6f
            if (startedDraggingFromClosed || target != current) {
                dismissIme()
            }
            previousOffset = offset
        }
    }

    // При переходе между чатом и настройками клавиатура тоже уходит без задержки.
    LaunchedEffect(currentScreen) {
        dismissIme()
    }

    // Системный Back на экране настроек возвращает в чат, а не сворачивает приложение:
    // без обработчика backstack пуст и системный экран считает экран единственным.
    BackHandler(enabled = currentScreen == Screen.SETTINGS) {
        pendingProviderId = null
        pendingSettingsSection = SettingsInitialSection.ROOT
        currentScreen = Screen.CHAT
    }

    // Предупреждение о рисках показываем один раз, до всего остального
    val appSettings by viewModel.settings.collectAsState()
    ApplyLanguageSetting(appSettings.appLanguage)
    ApplyMotionSetting(appSettings.motionEnabled)
    ApplyAccessibilitySetting(appSettings.accessibilityEnhanced)
    if (!appSettings.disclaimerAccepted) {
        DisclaimerDialog(
            onAccept = {
                viewModel.updateSettings(appSettings.copy(disclaimerAccepted = true))
            }
        )
    }

    // Экран не гаснет во время выполнения задачи агентом
    val isRunning by viewModel.isRunning.collectAsState()
    val keepScreenOn = appSettings.keepScreenOnWhileRunning
    DisposableEffect(isRunning, keepScreenOn) {
        val window = (context as? Activity)?.window
        if (isRunning && keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Скрытие в недавних задачах и блокировка скриншотов (FLAG_SECURE)
    val secureScreen = appSettings.secureScreenMode
    DisposableEffect(secureScreen) {
        val window = (context as? Activity)?.window
        if (secureScreen) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    // Мастер первого запуска: показываем только когда нет ни одного настроенного провайдера.
    val hasConfiguredProvider = providers.any { it.isReady }
    var onboardingVisible by remember { mutableStateOf(false) }
    LaunchedEffect(
        appSettings.disclaimerAccepted,
        appSettings.onboardingCompleted,
        hasConfiguredProvider
    ) {
        if (appSettings.onboardingCompleted) {
            onboardingVisible = false
        } else if (appSettings.disclaimerAccepted && !hasConfiguredProvider) {
            onboardingVisible = true
        }
    }
    if (onboardingVisible) {
        OnboardingWizard(
            viewModel = viewModel,
            onDone = {
                onboardingVisible = false
                viewModel.updateAppSettings { copy(onboardingCompleted = true) }
                if (providers.none { it.isReady }) {
                    Toast.makeText(
                        context,
                        tr("Ключ можно добавить позже в настройках", "You can add an API key later in Settings"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
        return
    }

    // Переход экранов по Material Shared Axis X на тягучей пружине.
    // При выключенных анимациях (или системном флаге) срабатывает мгновенно.
    val winterThemeActive = remember(appSettings.winterThemeMode) {
        WinterThemePolicy.isActive(appSettings.winterThemeMode)
    }
    CompositionLocalProvider(LocalWinterThemeActive provides winterThemeActive) {
    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = {
            MotionTokens.sharedAxisXTransition(forward = targetState == Screen.SETTINGS)
        },
        label = "screen_shared_axis"
    ) { screen ->
        when (screen) {
            Screen.CHAT -> ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = Color.Black.copy(alpha = 0.72f),
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        drawerTonalElevation = 0.dp,
                        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
                        windowInsets = WindowInsets.statusBars,
                        modifier = Modifier.width(312.dp)
                    ) {
                        AppDrawerContent(
                            sessions = sessions,
                            currentSessionId = currentSessionId,
                            isDrawerOpen = drawerState.isOpen,
                            query = sessionsQuery,
                            snippets = searchSnippets,
                            onQueryChange = { viewModel.setSessionsQuery(it) },
                            onNewChat = {
                                if (!isRunning) {
                                    LiveAgentManager.reset()
                                }
                                viewModel.startNewChat()
                                scope.launch { drawerState.closeRespectingMotion() }
                            },
                            onOpenSession = { sessionId ->
                                if (!isRunning) {
                                    LiveAgentManager.reset()
                                }
                                viewModel.openSession(sessionId)
                                scope.launch { drawerState.closeRespectingMotion() }
                            },
                            onRenameSession = { sessionId, title ->
                                viewModel.renameSession(sessionId, title)
                            },
                            onDeleteSession = { viewModel.deleteSession(it) },
                            onTogglePinSession = { sessionId, pinned ->
                                viewModel.togglePinSession(sessionId, pinned)
                            },
                            activeProfileBadge = formatActiveProfileBadge(
                                profiles = appSettings.instructionProfiles,
                                activeProfileId = appSettings.activeInstructionProfileId
                            ),
                            macrosCount = uiMacros.size,
                            memoryCount = userMemories.count {
                                it.enabled && (it.profileId.isEmpty() || it.profileId == appSettings.activeInstructionProfileId)
                            },
                            mcpToolsCount = mcpServers.filter { it.enabled }.sumOf { it.tools.size },
                            automationsCount = automationRules.count { it.enabled },
                            trashCount = trashState.count,
                            onOpenCommands = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                pendingProviderId = null
                                pendingSettingsSection = SettingsInitialSection.COMMANDS
                                currentScreen = Screen.SETTINGS
                            },
                            onOpenMacros = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                pendingProviderId = null
                                pendingSettingsSection = SettingsInitialSection.MACROS
                                currentScreen = Screen.SETTINGS
                            },
                            onOpenMemory = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                pendingProviderId = null
                                pendingSettingsSection = SettingsInitialSection.MEMORY
                                currentScreen = Screen.SETTINGS
                            },
                            onOpenMcp = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                pendingProviderId = null
                                pendingSettingsSection = SettingsInitialSection.MCP
                                currentScreen = Screen.SETTINGS
                            },
                            onOpenAutomations = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                pendingProviderId = null
                                pendingSettingsSection = SettingsInitialSection.AUTOMATIONS
                                currentScreen = Screen.SETTINGS
                            },
                            onOpenProfiles = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                showProfilesSheet = true
                            },
                            onOpenTrash = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                pendingProviderId = null
                                pendingSettingsSection = SettingsInitialSection.TRASH
                                currentScreen = Screen.SETTINGS
                            },
                            onOpenUsage = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                pendingProviderId = null
                                pendingSettingsSection = SettingsInitialSection.USAGE
                                currentScreen = Screen.SETTINGS
                            },
                            onOpenSettings = {
                                scope.launch { drawerState.closeRespectingMotion() }
                                pendingProviderId = null
                                pendingSettingsSection = SettingsInitialSection.ROOT
                                currentScreen = Screen.SETTINGS
                            }
                        )
                    }
            }
        ) {
            ChatScreen(
                viewModel = viewModel,
                onOpenDrawer = {
                    dismissIme()
                    scope.launch { drawerState.openRespectingMotion() }
                },
                onOpenSettings = {
                    pendingProviderId = null
                    pendingSettingsSection = SettingsInitialSection.ROOT
                    currentScreen = Screen.SETTINGS
                },
                onOpenProvider = { providerId ->
                    pendingProviderId = providerId
                    pendingSettingsSection = SettingsInitialSection.ROOT
                    currentScreen = Screen.SETTINGS
                },
                onOpenMacros = {
                    pendingProviderId = null
                    pendingSettingsSection = SettingsInitialSection.MACROS
                    currentScreen = Screen.SETTINGS
                },
                onOpenMemory = {
                    pendingProviderId = null
                    pendingSettingsSection = SettingsInitialSection.MEMORY
                    currentScreen = Screen.SETTINGS
                },
                onOpenMcp = {
                    pendingProviderId = null
                    pendingSettingsSection = SettingsInitialSection.MCP
                    currentScreen = Screen.SETTINGS
                },
                onOpenAutomations = {
                    pendingProviderId = null
                    pendingSettingsSection = SettingsInitialSection.AUTOMATIONS
                    currentScreen = Screen.SETTINGS
                },
                onOpenStorageSettings = { openStorageSettings(context) }
            )
        }

            Screen.SETTINGS -> SettingsScreen(
                viewModel = viewModel,
                onBackClick = {
                    pendingProviderId = null
                    pendingSettingsSection = SettingsInitialSection.ROOT
                    currentScreen = Screen.CHAT
                },
                initialProviderId = pendingProviderId,
                initialSection = pendingSettingsSection,
                onOpenStorageSettings = { openStorageSettings(context) },
                onOpenAppSettings = { openAppSettings(context) },
                onOpenSupport = { showSupportSheet = true }
            )
        }
    }

    if (showProfilesSheet) {
        InstructionProfileQuickSheet(
            profiles = appSettings.instructionProfiles,
            activeProfileId = appSettings.activeInstructionProfileId,
            onSelectProfile = { profile ->
                showProfilesSheet = false
                viewModel.updateAppSettings { copy(activeInstructionProfileId = profile.id) }
                Toast.makeText(
                    context,
                    tr("Профиль: ${profile.title}", "Profile: ${profile.title}"),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onManageProfiles = {
                showProfilesSheet = false
                pendingProviderId = null
                pendingSettingsSection = SettingsInitialSection.PROFILES
                currentScreen = Screen.SETTINGS
            },
            onDismiss = { showProfilesSheet = false }
        )
    }

    if (showSupportSheet) {
        SupportSheet(onDismiss = { showSupportSheet = false })
    }

    val recordedReviewSteps = recorderState.pendingReviewSteps
    if (recordedReviewSteps != null) {
        MacroReviewAndCompileSheet(
            rawSteps = recordedReviewSteps,
            viewModel = viewModel,
            onDismiss = { MacroRecorder.clearPendingReview() },
            onSaved = { MacroRecorder.clearPendingReview() }
        )
    }
    }
}

/**
 * Открывает системный экран настроек приложения (разрешения, микрофон, контакты, телефон).
 */
fun openAppSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        // Кнопка «открыть настройки» ничего не делает — это стоит видеть в логе.
        Log.w("RunnerSettings", "не удалось открыть системные настройки", e)
    }
}

/**
 * Открывает системный экран «Доступ ко всем файлам».
 * Тумблер в приложении право не выдаёт — только этот экран.
 */
fun openStorageSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            )
        } catch (e: Exception) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    } else {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        )
    }
}
