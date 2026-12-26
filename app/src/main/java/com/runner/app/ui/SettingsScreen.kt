package com.runner.app.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import com.runner.app.util.CrashReportManager
import android.service.voice.VoiceInteractionService
import com.runner.app.service.RunnerVoiceInteractionService
import androidx.compose.runtime.DisposableEffect
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.runner.app.util.StoragePathUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runner.app.data.AppSettings
import com.runner.app.data.AppThemeMode
import com.runner.app.data.ColorSource
import com.runner.app.data.WinterThemeMode
import com.runner.app.data.WinterThemePolicy
import com.runner.app.ui.components.FrostCorners
import com.runner.app.ui.components.LocalWinterThemeActive
import com.runner.app.ui.components.WinterThemePreviewCard
import com.runner.app.ui.components.winterFrostCorners
import com.runner.app.service.RunnerAccessibilityService
import com.runner.app.ui.theme.SecondaryMint
import com.runner.app.data.ConnectionTestResult
import com.runner.app.data.ConnectionDiagnosis
import com.runner.app.data.Provider
import com.runner.app.data.ProviderFallbackPolicy
import com.runner.app.data.ProviderStore
import com.runner.app.data.RateLimitStore
import com.runner.app.data.ThemeConfig
import com.runner.app.tools.RootChecker
import com.runner.app.tools.ShizukuBridge
import com.runner.app.tools.ShizukuState
import com.runner.app.tools.ShellLog
import com.runner.app.tools.TermuxBridge
import com.runner.app.tools.ToolDispatcher
import com.runner.app.tools.TrashStore
import com.runner.app.ui.components.DONATE_GITHUB_REPO
import com.runner.app.ui.components.DONATE_TG_CHANNEL
import com.runner.app.ui.components.DONATE_TIKTOK
import com.runner.app.ui.components.BrandLogoOrMonogram
import com.runner.app.ui.components.ProviderLogos
import com.runner.app.ui.components.RunnerIcons
import com.runner.app.ui.components.openExternalUrl
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.runner.app.ui.theme.GoogleSans
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.StatusSuccess
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.Spacing
import com.runner.app.ui.theme.StatusWarning
import com.runner.app.ui.theme.TypeScale
import com.runner.app.ui.theme.accessibleMinHeight
import com.runner.app.ui.theme.bounceClick
import com.runner.app.ui.theme.bounceOnPress
import com.runner.app.util.AppLanguage
import com.runner.app.util.AppLocale
import com.runner.app.util.PluralUtils
import com.runner.app.util.tr
import kotlinx.coroutines.launch
import java.net.URI
import java.util.Locale
import kotlin.math.roundToInt

enum class SettingsInitialSection {
    ROOT,
    COMMANDS,
    MACROS,
    MEMORY,
    MCP,
    AUTOMATIONS,
    PROFILES,
    TRASH,
    USAGE
}

internal sealed interface SettingsRoute {
    data object Root : SettingsRoute
    data object Providers : SettingsRoute
    data class ProviderEdit(val providerId: String) : SettingsRoute
    data object AgentBehavior : SettingsRoute
    data object AgentTools : SettingsRoute
    data object AgentWorkspace : SettingsRoute
    data object Commands : SettingsRoute
    data object Macros : SettingsRoute
    data object Memory : SettingsRoute
    data object Mcp : SettingsRoute
    data object Automations : SettingsRoute
    data object PythonSandbox : SettingsRoute
    data object Access : SettingsRoute
    data object Security : SettingsRoute
    data object Appearance : SettingsRoute
    data object Network : SettingsRoute
    data object Diagnostics : SettingsRoute
    data object Data : SettingsRoute
    data object Usage : SettingsRoute
    data object About : SettingsRoute

    /** Журнал обратимых операций: удаления и перемещения. */
    data object Trash : SettingsRoute

    /** Журнал shell-команд: выполненные и отклонённые. */
    data object ShellLog : SettingsRoute
}

/** Строит стартовый стек навигации настроек для прямого входа из чата или бокового меню. */
internal fun buildInitialSettingsStack(
    initialProviderId: String?,
    initialSection: SettingsInitialSection
): List<SettingsRoute> = when {
    !initialProviderId.isNullOrBlank() -> listOf(
        SettingsRoute.Root,
        SettingsRoute.Providers,
        SettingsRoute.ProviderEdit(initialProviderId)
    )
    initialSection == SettingsInitialSection.COMMANDS -> listOf(SettingsRoute.Commands)
    initialSection == SettingsInitialSection.MACROS -> listOf(SettingsRoute.Macros)
    initialSection == SettingsInitialSection.MEMORY -> listOf(SettingsRoute.Memory)
    initialSection == SettingsInitialSection.MCP -> listOf(SettingsRoute.Mcp)
    initialSection == SettingsInitialSection.AUTOMATIONS -> listOf(SettingsRoute.Automations)
    initialSection == SettingsInitialSection.PROFILES -> listOf(SettingsRoute.AgentBehavior)
    initialSection == SettingsInitialSection.TRASH -> listOf(SettingsRoute.Trash)
    initialSection == SettingsInitialSection.USAGE -> listOf(SettingsRoute.Usage)
    else -> listOf(SettingsRoute.Root)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onBackClick: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onOpenAppSettings: () -> Unit = {},
    onOpenSupport: () -> Unit = {},
    initialProviderId: String? = null,
    initialSection: SettingsInitialSection = SettingsInitialSection.ROOT
) {
    var routeStack by remember(initialProviderId, initialSection) {
        mutableStateOf(buildInitialSettingsStack(initialProviderId, initialSection))
    }
    val route = routeStack.lastOrNull() ?: SettingsRoute.Root

    fun navigateTo(target: SettingsRoute) {
        if (routeStack.lastOrNull() != target) {
            routeStack = routeStack + target
        }
    }

    val goBack: () -> Unit = {
        if (routeStack.size > 1) {
            routeStack = routeStack.dropLast(1)
        } else {
            onBackClick()
        }
    }

    BackHandler(enabled = routeStack.size > 1) { goBack() }

    val title = when (route) {
        SettingsRoute.Root -> tr("Настройки", "Settings")
        SettingsRoute.Providers -> tr("Провайдеры", "Providers")
        is SettingsRoute.ProviderEdit -> tr("Провайдер", "Provider")
        SettingsRoute.AgentBehavior -> tr("Поведение", "Behavior")
        SettingsRoute.AgentTools -> tr("Инструменты и доступ", "Tools & access")
        SettingsRoute.AgentWorkspace -> tr("Рабочая папка", "Working folder")
        SettingsRoute.Commands -> tr("Свои команды", "Custom commands")
        SettingsRoute.Macros -> tr("Макросы", "Macros")
        SettingsRoute.Memory -> tr("Память о пользователе", "User memory")
        SettingsRoute.Mcp -> tr("MCP-серверы", "MCP servers")
        SettingsRoute.Automations -> tr("Автоматизации", "Automations")
        SettingsRoute.PythonSandbox -> tr("Python-песочница", "Python sandbox")
        SettingsRoute.Access -> tr("Доступы", "Permissions")
        SettingsRoute.Security -> tr("Безопасность", "Security")
        SettingsRoute.Appearance -> tr("Внешний вид", "Appearance")
        SettingsRoute.Network -> tr("Сеть и прокси", "Network & proxy")
        SettingsRoute.Diagnostics -> tr("Диагностика", "Diagnostics")
        SettingsRoute.Data -> tr("Данные", "Data")
        SettingsRoute.Usage -> tr("Расход и лимиты", "Usage & limits")
        SettingsRoute.About -> tr("О приложении", "About")
        SettingsRoute.Trash -> tr("Корзина", "Trash")
        SettingsRoute.ShellLog -> tr("Журнал команд", "Command log")
    }

    val backInteractionSource = remember { MutableInteractionSource() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    AnimatedContent(
                        targetState = title to routeStack.size,
                        transitionSpec = {
                            MotionTokens.sharedAxisTitleTransition(
                                forward = targetState.second >= initialState.second
                            )
                        },
                        contentKey = { it.first },
                        label = "settings_title"
                    ) { (animatedTitle, _) ->
                        Text(
                            text = animatedTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = goBack,
                        interactionSource = backInteractionSource,
                        modifier = Modifier.bounceOnPress(backInteractionSource)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.ArrowBack,
                            contentDescription = tr("Назад", "Back"),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.surface
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .imePadding()
        ) {
            AnimatedContent(
                targetState = route to routeStack.size,
                transitionSpec = {
                    MotionTokens.sharedAxisXTransition(
                        forward = targetState.second >= initialState.second
                    )
                },
                contentKey = { it.first },
                modifier = Modifier.fillMaxSize(),
                label = "settings_route"
            ) { (current, _) ->
                when (current) {
                    SettingsRoute.Root -> SettingsRoot(
                        viewModel = viewModel,
                        onOpenSupport = onOpenSupport,
                        onNavigate = { navigateTo(it) }
                    )

                    SettingsRoute.Providers -> ProvidersList(viewModel) { navigateTo(SettingsRoute.ProviderEdit(it)) }

                    is SettingsRoute.ProviderEdit -> ProviderEditScreen(
                        viewModel = viewModel,
                        providerId = current.providerId,
                        onDeleted = {
                            routeStack = if (routeStack.size > 1) {
                                routeStack.dropLast(1)
                            } else {
                                listOf(SettingsRoute.Root, SettingsRoute.Providers)
                            }
                        }
                    )

                    SettingsRoute.AgentBehavior -> AgentBehaviorSettings(viewModel)
                    SettingsRoute.AgentTools -> AgentToolsSettings(viewModel) { navigateTo(it) }
                    SettingsRoute.AgentWorkspace -> AgentWorkspaceSettings(viewModel)

                    SettingsRoute.Commands -> CustomCommandsScreen(viewModel)
                    SettingsRoute.Macros -> MacrosScreen(
                        viewModel = viewModel,
                        onRunStarted = onBackClick
                    )
                    SettingsRoute.Memory -> MemoryScreen(viewModel)
                    SettingsRoute.Mcp -> McpScreen(viewModel)
                    SettingsRoute.Automations -> AutomationsScreen(
                        viewModel = viewModel,
                        onOpenBuilderChat = onBackClick
                    )
                    SettingsRoute.PythonSandbox -> PythonSandboxScreen()

                    SettingsRoute.Access -> AccessSettings(viewModel, onOpenStorageSettings, onOpenAppSettings)

                    SettingsRoute.Security -> SecuritySettings(viewModel)

                    SettingsRoute.Appearance -> AppearanceSettings(viewModel)
                    SettingsRoute.Network -> NetworkSettings(viewModel)
                    SettingsRoute.Diagnostics -> DiagnosticsSettings { navigateTo(it) }
                    SettingsRoute.Data -> DataSettings(viewModel) { navigateTo(it) }
                    SettingsRoute.Usage -> UsageSettings(viewModel)
                    SettingsRoute.About -> AboutSettings(viewModel, onOpenSupport)

                    SettingsRoute.Trash -> TrashListScreen(viewModel)

                    SettingsRoute.ShellLog -> ShellLogScreen()
                }
            }
        }
    }
}


private data class SearchableSetting(
    val title: String,
    val section: String,
    val description: String,
    val keywords: String = "",
    val icon: ImageVector? = null,
    val route: SettingsRoute? = null,
    val onClick: (() -> Unit)? = null
)

@Composable
private fun SettingsRoot(
    viewModel: MainViewModel,
    onOpenSupport: () -> Unit,
    onNavigate: (SettingsRoute) -> Unit
) {
    val providers by viewModel.providers.collectAsState()
    val activeProvider by viewModel.activeProvider.collectAsState()
    val appSettings by viewModel.settings.collectAsState()
    val hasStorage by viewModel.hasStoragePermission.collectAsState()
    val hasContacts by viewModel.hasContactsPermission.collectAsState()
    val hasCall by viewModel.hasCallPermission.collectAsState()
    val hasAudio by viewModel.hasAudioPermission.collectAsState()
    val allPermissionsGranted = hasStorage && hasContacts && hasCall && hasAudio
    val securitySummary = when {
        appSettings.secureScreenMode && appSettings.hideNotificationPreviews ->
            tr("Экран и уведомления защищены", "Screen & notifications protected")
        appSettings.secureScreenMode || appSettings.hideNotificationPreviews ->
            tr("Часть защиты включена", "Partially protected")
        else -> tr("Всё выключено", "Off")
    }
    val customCommands by viewModel.customCommands.collectAsState()
    val uiMacros by viewModel.uiMacros.collectAsState()
    val userMemories by viewModel.userMemories.collectAsState()
    val mcpServers by viewModel.mcpServers.collectAsState()
    val mcpActiveToolCount = remember(mcpServers) {
        mcpServers.filter { it.enabled }.sumOf { it.tools.size }
    }
    val automationRules by viewModel.automationRules.collectAsState()
    val activeAutomationCount = remember(automationRules) {
        automationRules.count { it.enabled }
    }
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var showLanguageSheet by remember { mutableStateOf(false) }
    val activeModelLogo = remember(
        activeProvider?.activeModel,
        activeProvider?.id,
        activeProvider?.name,
        activeProvider?.baseUrl
    ) {
        activeProvider?.let { p ->
            ProviderLogos.forModelOrProvider(
                modelId = p.activeModel,
                providerId = p.id,
                providerName = p.name,
                baseUrl = p.baseUrl
            )
        }
    }

    val searchableItems = listOf(
        SearchableSetting(
            title = tr("Провайдеры и ключи", "Providers & keys"),
            section = tr("Провайдеры", "Providers"),
            description = tr(
                "Готово: ${providers.count { it.isReady }} · Активен: ${activeProvider?.name ?: "не выбран"}",
                "Ready: ${providers.count { it.isReady }} · Active: ${activeProvider?.name ?: "none"}"
            ),
            icon = RunnerIcons.VpnKey,
            route = SettingsRoute.Providers
        ),
        SearchableSetting(
            title = tr("Модель", "Model"),
            section = tr("Провайдеры", "Providers"),
            description = formatModelName(activeProvider?.activeModel.orEmpty()).ifEmpty {
                tr("Выбрать модель", "Select model")
            },
            icon = activeModelLogo ?: RunnerIcons.Layers,
            route = SettingsRoute.Providers
        ),
        SearchableSetting(
            title = tr("Авто-переключение провайдера", "Auto-fallback provider"),
            section = tr("Провайдеры", "Providers"),
            description = if (appSettings.autoFallbackEnabled) {
                tr("Включено · резерв при 429, 402 и 5xx", "Enabled · backup on 429, 402, and 5xx")
            } else {
                tr("Выключено · переключение при сбое", "Off · switch on failure")
            },
            icon = RunnerIcons.Refresh,
            route = SettingsRoute.Providers
        ),
        SearchableSetting(
            title = tr("Щадящий режим для бесплатных API", "Free API gentle mode"),
            section = tr("Провайдеры", "Providers"),
            description = if (appSettings.freeApiGentleMode) {
                tr("Включён · экономия RPM и TPM", "Enabled · saves RPM and TPM")
            } else {
                tr("Выключен · обычные лимиты запросов", "Off · standard request limits")
            },
            icon = RunnerIcons.Tune,
            route = SettingsRoute.Providers
        ),
        SearchableSetting(
            title = tr("Профили инструкций", "Instruction profiles"),
            section = tr("Агент · Поведение", "Agent · Behavior"),
            description = tr(
                "Пресеты системного промпта и свои инструкции",
                "System prompt presets and custom instructions"
            ),
            icon = RunnerIcons.Terminal,
            route = SettingsRoute.AgentBehavior
        ),
        SearchableSetting(
            title = tr("Температура и лимиты", "Temperature & limits"),
            section = tr("Агент · Поведение", "Agent · Behavior"),
            description = "${appSettings.temperature} · ${if (appSettings.maxSteps == 0) tr("Без лимита", "Unlimited") else formatStepsCount(appSettings.maxSteps)}",
            icon = RunnerIcons.Tune,
            route = SettingsRoute.AgentBehavior
        ),
        SearchableSetting(
            title = tr("Планирование шагов", "Step planning"),
            section = tr("Агент · Поведение", "Agent · Behavior"),
            description = if (appSettings.planningEnabled) tr("Включено", "On") else tr("Выключено", "Off"),
            icon = RunnerIcons.CheckCircle,
            route = SettingsRoute.AgentBehavior
        ),
        SearchableSetting(
            title = tr("Бюджет контекста", "Context budget"),
            section = tr("Агент · Поведение", "Agent · Behavior"),
            description = when {
                appSettings.contextBudgetChars >= 1_000_000 -> tr(
                    "${appSettings.contextBudgetChars / 1_000_000}M символов",
                    "${appSettings.contextBudgetChars / 1_000_000}M chars"
                )
                else -> tr(
                    "${appSettings.contextBudgetChars / 1000}K символов",
                    "${appSettings.contextBudgetChars / 1000}K chars"
                )
            },
            icon = RunnerIcons.Tune,
            route = SettingsRoute.AgentBehavior
        ),
        SearchableSetting(
            title = tr("Рабочая папка проекта", "Project working folder"),
            section = tr("Агент · Рабочая папка", "Agent · Working folder"),
            description = appSettings.defaultWorkingDir.takeIf { it.isNotBlank() } ?: tr("Вся память", "All storage"),
            icon = RunnerIcons.FolderSpecial,
            route = SettingsRoute.AgentWorkspace
        ),
        SearchableSetting(
            title = tr("Подтверждения и сухой прогон", "Confirmations & dry run"),
            section = tr("Агент · Инструменты", "Agent · Tools"),
            description = if (appSettings.confirmDangerous) {
                tr("Подтверждение опасных действий", "Confirm dangerous actions")
            } else {
                tr("Без подтверждений", "No confirmations")
            },
            icon = RunnerIcons.Warning,
            route = SettingsRoute.AgentTools
        ),
        SearchableSetting(
            title = tr("Shell, root и мосты", "Shell, root & bridges"),
            section = tr("Агент · Инструменты", "Agent · Tools"),
            description = tr("Shell, root, Termux и Shizuku", "Shell, root, Termux, and Shizuku"),
            icon = RunnerIcons.Terminal,
            route = SettingsRoute.AgentTools
        ),
        SearchableSetting(
            title = tr("Termux-мост", "Termux bridge"),
            section = tr("Агент · Инструменты", "Agent · Tools"),
            description = TermuxBridge.status(context),
            icon = RunnerIcons.Terminal,
            route = SettingsRoute.AgentTools
        ),
        SearchableSetting(
            title = tr("Shizuku-мост", "Shizuku bridge"),
            section = tr("Агент · Инструменты", "Agent · Tools"),
            description = ShizukuBridge.userFacingStatus(context, appSettings.termuxEnabled),
            icon = RunnerIcons.Terminal,
            route = SettingsRoute.AgentTools
        ),
        SearchableSetting(
            title = tr("Python-песочница", "Python sandbox"),
            section = tr("Агент", "Agent"),
            description = pythonSandboxSummary(context),
            keywords = "python chaquopy sandbox песочница питон графики matplotlib pillow excel pdf",
            icon = RunnerIcons.Code,
            route = SettingsRoute.PythonSandbox
        ),
        SearchableSetting(
            title = tr("Журнал shell-команд", "Shell command log"),
            section = tr("Агент · Инструменты", "Agent · Tools"),
            description = tr("Выполненные и отклонённые команды", "Executed and blocked commands"),
            icon = RunnerIcons.Terminal,
            route = SettingsRoute.ShellLog
        ),
        SearchableSetting(
            title = tr("Свои команды", "Custom commands"),
            section = tr("Агент", "Agent"),
            description = if (customCommands.isEmpty()) {
                tr("Нет команд", "No commands")
            } else {
                tr("Сохранено: ${PluralUtils.commands(customCommands.size)}", "Saved: ${formatCommandsCount(customCommands.size)}")
            },
            icon = RunnerIcons.Terminal,
            route = SettingsRoute.Commands
        ),
        SearchableSetting(
            title = tr("Макросы (обучение показом)", "Macros (teach by demo)"),
            section = tr("Агент", "Agent"),
            description = if (uiMacros.isEmpty()) {
                tr("Запись сценариев без траты токенов", "Record UI workflows with zero tokens")
            } else {
                tr("Сохранено: ${uiMacros.size}", "Saved: ${uiMacros.size}")
            },
            keywords = "макросы обучение показом запись teach demonstration macro record self-healing",
            icon = RunnerIcons.PlayCircle,
            route = SettingsRoute.Macros
        ),
        SearchableSetting(
            title = tr("Память о пользователе", "User memory"),
            section = tr("Агент", "Agent"),
            description = if (userMemories.isEmpty()) {
                tr("Факты и предпочтения между чатами", "Facts & preferences across chats")
            } else {
                tr("Сохранено фактов: ${userMemories.size}", "Saved facts: ${userMemories.size}")
            },
            keywords = "память факты предпочтения запомнить memory remember facts profile",
            icon = RunnerIcons.Psychology,
            route = SettingsRoute.Memory
        ),
        SearchableSetting(
            title = tr("MCP-серверы", "MCP servers"),
            section = tr("Агент", "Agent"),
            description = if (mcpServers.isEmpty()) {
                tr("Внешние инструменты по HTTP/SSE", "External HTTP/SSE tool servers")
            } else {
                tr(
                    "Серверов: ${mcpServers.size} · Инструментов: $mcpActiveToolCount",
                    "Servers: ${mcpServers.size} · Tools: $mcpActiveToolCount"
                )
            },
            keywords = "mcp мцп серверы инструменты tools sse http context7 home assistant n8n",
            icon = RunnerIcons.Functions,
            route = SettingsRoute.Mcp
        ),
        SearchableSetting(
            title = tr("Автоматизации", "Automations"),
            section = tr("Агент", "Agent"),
            description = if (automationRules.isEmpty()) {
                tr("Триггеры, условия и действия", "Triggers, conditions, and actions")
            } else {
                tr(
                    "Активно: $activeAutomationCount из ${automationRules.size}",
                    "Active: $activeAutomationCount of ${automationRules.size}"
                )
            },
            keywords = "автоматизации правила триггеры расписание macrodroid tasker battery wifi auto",
            icon = RunnerIcons.Schedule,
            route = SettingsRoute.Automations
        ),
        SearchableSetting(
            title = tr("Разрешения и доступы", "Permissions & access"),
            section = tr("Доступы", "Permissions"),
            description = if (allPermissionsGranted) {
                tr("Все разрешения выданы", "All permissions granted")
            } else {
                tr("Требуется настройка", "Setup required")
            },
            icon = RunnerIcons.FolderOpen,
            route = SettingsRoute.Access
        ),
        SearchableSetting(
            title = tr("Разметка экрана Set-of-Mark (SoM)", "Set-of-Mark (SoM) overlay"),
            section = tr("Доступы · Live-режим", "Permissions · Live mode"),
            description = if (appSettings.liveSetOfMarkEnabled) {
                tr("Включена · бирки #id поверх скриншотов", "On · #id tags over screenshots")
            } else {
                tr("Выключена · только текстовое дерево", "Off · text hierarchy only")
            },
            icon = RunnerIcons.Visibility,
            route = SettingsRoute.Access
        ),
        SearchableSetting(
            title = tr("Фоновый Live на виртуальном дисплее", "Background Live virtual display"),
            section = tr("Доступы · Live-режим", "Permissions · Live mode"),
            description = if (appSettings.liveVirtualDisplayEnabled) {
                tr("Включён · Shizuku + PiP-превью", "On · Shizuku + PiP preview")
            } else {
                tr("Выключен · работа на основном экране", "Off · runs on main screen")
            },
            keywords = "виртуальный дисплей фон pip virtual display background shizuku",
            icon = RunnerIcons.Layers,
            route = SettingsRoute.Access
        ),
        SearchableSetting(
            title = tr("Безопасность", "Security"),
            section = tr("Безопасность", "Security"),
            description = securitySummary,
            icon = RunnerIcons.Security,
            route = SettingsRoute.Security
        ),
        SearchableSetting(
            title = tr("Скрывать в недавних (FLAG_SECURE)", "Hide in recents (FLAG_SECURE)"),
            section = tr("Безопасность", "Security"),
            description = if (appSettings.secureScreenMode) tr("Включено", "On") else tr("Выключено", "Off"),
            icon = RunnerIcons.VisibilityOff,
            route = SettingsRoute.Security
        ),
        SearchableSetting(
            title = tr("Скрывать текст в уведомлениях", "Hide notification content"),
            section = tr("Безопасность", "Security"),
            description = if (appSettings.hideNotificationPreviews) tr("Включено", "On") else tr("Выключено", "Off"),
            icon = RunnerIcons.VisibilityOff,
            route = SettingsRoute.Security
        ),
        SearchableSetting(
            title = tr("Язык", "Language"),
            section = tr("Внешний вид", "Appearance"),
            description = languageLabel(appSettings.appLanguage),
            keywords = "Язык Language English Русский перевод locale",
            icon = RunnerIcons.Public,
            onClick = { showLanguageSheet = true }
        ),
        SearchableSetting(
            title = tr("Зимнее оформление", "Winter theme"),
            section = tr("Внешний вид", "Appearance"),
            description = when (appSettings.winterThemeMode) {
                WinterThemeMode.OFF -> tr("Выключено", "Off")
                WinterThemeMode.AUTO -> tr("Авто (декабрь–январь)", "Auto (Dec–Jan)")
                WinterThemeMode.ON -> tr("Включено", "On")
            },
            keywords = "снег новый год зима иней лёд snow winter holiday frost new year",
            icon = RunnerIcons.FormatPaint,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Тема и AMOLED", "Theme & AMOLED"),
            section = tr("Внешний вид", "Appearance"),
            description = tr(
                "Тёмная/светлая тема, динамический цвет, чистый чёрный",
                "Dark/light mode, dynamic color, true black"
            ),
            icon = RunnerIcons.FormatPaint,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Масштаб текста", "Text size"),
            section = tr("Внешний вид", "Appearance"),
            description = "${(appSettings.textScale * 100).roundToInt()}%",
            icon = RunnerIcons.Tune,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Детали вызовов инструментов", "Tool call details"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.showToolDetails) tr("Показываются", "Shown") else tr("Скрыты", "Hidden"),
            icon = RunnerIcons.Terminal,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Статистика ответов", "Response stats"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.showStats) tr("Показывается", "Shown") else tr("Скрыта", "Hidden"),
            icon = RunnerIcons.Tune,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Плавные анимации", "Smooth animations"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.motionEnabled) tr("Включены", "On") else tr("Выключены", "Off"),
            icon = RunnerIcons.PlayCircle,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Улучшенная доступность", "Enhanced accessibility"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.accessibilityEnhanced) {
                tr("Крупные зоны нажатия включены", "Larger touch targets enabled")
            } else {
                tr("Выключена", "Off")
            },
            icon = RunnerIcons.TouchApp,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Классический вид чата", "Classic chat look"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.chatClassicLook) {
                tr("Включён", "On")
            } else {
                tr("Новый спокойный вид", "Modern minimal look")
            },
            icon = RunnerIcons.ChatBubble,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Не гасить экран во время работы", "Keep screen on while running"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.keepScreenOnWhileRunning) {
                tr("Включено", "On")
            } else {
                tr("Стандартный таймаут", "System timeout")
            },
            icon = RunnerIcons.Visibility,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Enter отправляет сообщение", "Enter sends message"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.sendOnEnter) {
                tr("Enter отправляет", "Enter sends")
            } else {
                tr("Enter переносит строку", "Enter inserts newline")
            },
            icon = RunnerIcons.Edit,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Уведомления о завершении задач", "Task completion notifications"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.notifyOnCompletion) tr("Включены", "On") else tr("Выключены", "Off"),
            icon = RunnerIcons.SmartToy,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Озвучка ответов (TTS)", "Read responses aloud (TTS)"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.autoSpeakResponses) {
                tr("Автоозвучка включена", "Auto-read enabled")
            } else {
                tr("Только по кнопке", "Manual button only")
            },
            icon = RunnerIcons.VolumeUp,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Полировка диктовки моделью", "Polish dictation with model"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.voicePolishWithModel) {
                tr("Текущая модель уточняет пунктуацию после записи", "Active model refines punctuation after recording")
            } else {
                tr("Только локальная пунктуация без запросов к API", "Local punctuation only, no API calls")
            },
            icon = RunnerIcons.Mic,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Вибрация и тактильный отклик", "Haptics & vibration"),
            section = tr("Внешний вид", "Appearance"),
            description = if (appSettings.hapticEnabled) tr("Включена", "On") else tr("Выключена", "Off"),
            icon = RunnerIcons.Tune,
            route = SettingsRoute.Appearance
        ),
        SearchableSetting(
            title = tr("Сеть и прокси", "Network & proxy"),
            section = tr("Сеть", "Network"),
            description = if (appSettings.reverseProxyUrl.isBlank()) {
                tr("Прямое подключение", "Direct connection")
            } else {
                appSettings.reverseProxyUrl
            },
            icon = RunnerIcons.Refresh,
            route = SettingsRoute.Network
        ),
        SearchableSetting(
            title = tr("Таймауты сети", "Network timeouts"),
            section = tr("Сеть", "Network"),
            description = tr(
                "Подключение ${appSettings.connectTimeoutSeconds}с · Ответ ${appSettings.responseTimeoutSeconds}с",
                "Connect ${appSettings.connectTimeoutSeconds}s · Response ${appSettings.responseTimeoutSeconds}s"
            ),
            icon = RunnerIcons.Tune,
            route = SettingsRoute.Network
        ),
        SearchableSetting(
            title = tr("Кастомные заголовки", "Custom headers"),
            section = tr("Сеть", "Network"),
            description = if (appSettings.customHeaders.isNotBlank()) tr("Заданы", "Configured") else tr("Не заданы", "None"),
            icon = RunnerIcons.Terminal,
            route = SettingsRoute.Network
        ),
        SearchableSetting(
            title = tr("Диагностика и отчёт", "Diagnostics & crash report"),
            section = tr("Диагностика", "Diagnostics"),
            description = tr("Отчёт о сбое и журнал shell", "Crash report and shell log"),
            icon = RunnerIcons.BugReport,
            route = SettingsRoute.Diagnostics
        ),
        SearchableSetting(
            title = tr("Корзина удалённых файлов", "Deleted files trash"),
            section = tr("Данные", "Data"),
            description = tr("Восстановление файлов и очистка", "Restore or permanently delete files"),
            icon = RunnerIcons.Undo,
            route = SettingsRoute.Data
        ),
        SearchableSetting(
            title = tr("Расход и лимиты", "Usage & limits"),
            section = tr("Данные", "Data"),
            description = tr("Токены, запросы и баланс провайдера", "Tokens, requests, and provider balance"),
            icon = RunnerIcons.NetworkCheck,
            route = SettingsRoute.Usage
        ),
        SearchableSetting(
            title = tr("Поддержать проект", "Support the project"),
            section = tr("О приложении", "About"),
            description = tr("TON и Telegram Stars", "TON and Telegram Stars"),
            icon = RunnerIcons.Favorite,
            route = SettingsRoute.About
        ),
        SearchableSetting(
            title = tr("Telegram-канал", "Telegram channel"),
            section = tr("О приложении", "About"),
            description = tr("@runner_agent: новости разработки", "@runner_agent: development updates"),
            icon = RunnerIcons.Telegram,
            onClick = { openExternalUrl(context, DONATE_TG_CHANNEL) }
        ),
        SearchableSetting(
            title = "TikTok",
            section = tr("О приложении", "About"),
            description = "@runner_agent",
            icon = RunnerIcons.MusicNote,
            onClick = { openExternalUrl(context, DONATE_TIKTOK) }
        ),
        SearchableSetting(
            title = tr("Сбросить все настройки", "Reset all settings"),
            section = tr("О приложении", "About"),
            description = tr("К заводским значениям", "Restore defaults"),
            icon = RunnerIcons.RestartAlt,
            route = SettingsRoute.About
        )
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        // Поле поиска настроек
        BasicTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RunnerShapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    RunnerShapes.medium
                )
                .winterFrostCorners(
                    enabled = LocalWinterThemeActive.current,
                    cornerRadius = 16.dp,
                    corners = FrostCorners.TOP_RIGHT,
                    intensity = 0.85f
                ),
            textStyle = TextStyle(
                fontFamily = GoogleSans,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label
            ),
            singleLine = true,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = RunnerIcons.Search,
                        contentDescription = tr("Поиск", "Search"),
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = tr("Поиск по настройкам…", "Search settings…"),
                                color = MaterialTheme.colorScheme.outline,
                                fontSize = TypeScale.label
                            )
                        }
                        innerTextField()
                    }
                    AnimatedVisibility(
                        visible = searchQuery.isNotEmpty(),
                        enter = MotionTokens.floatingRevealEnter(),
                        exit = MotionTokens.floatingRevealExit()
                    ) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Close,
                                contentDescription = tr("Очистить", "Clear"),
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        )

        val trimmedQuery = searchQuery.trim()
        AnimatedContent(
            targetState = trimmedQuery.isNotEmpty(),
            transitionSpec = { MotionTokens.contentSwapTransition() },
            label = "settings_root_search"
        ) { searching ->
        if (searching) {
            val matches = remember(trimmedQuery, searchableItems, AppLocale.isEnglish) {
                searchableItems.filter {
                    it.title.contains(trimmedQuery, ignoreCase = true) ||
                    it.section.contains(trimmedQuery, ignoreCase = true) ||
                    it.description.contains(trimmedQuery, ignoreCase = true) ||
                    it.keywords.contains(trimmedQuery, ignoreCase = true)
                }
            }

            if (matches.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr(
                            "Ничего не найдено по запросу «$trimmedQuery»",
                            "No results for \"$trimmedQuery\""
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = TypeScale.label
                    )
                }
            } else {
                SettingsGroup(tr("Найдено (${matches.size})", "Results (${matches.size})")) {
                    matches.forEachIndexed { index, item ->
                        if (index > 0) SettingsDivider()
                        SettingsRow(
                            label = item.title,
                            value = "${item.section} · ${item.description}",
                            onClick = {
                                if (item.route != null) {
                                    onNavigate(item.route)
                                } else {
                                    item.onClick?.invoke()
                                    searchQuery = ""
                                }
                            },
                            icon = item.icon
                        )
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            // Обзор: только статусы и короткие переходы, без простыни тумблеров.
            SettingsGroup(tr("Провайдеры", "Providers")) {
            val readyCount = providers.count { it.isReady }
            SettingsRow(
                label = tr("Провайдеры и ключи", "Providers & keys"),
                value = tr(
                    "Готово: $readyCount · Активен: ${activeProvider?.name ?: "не выбран"}",
                    "Ready: $readyCount · Active: ${activeProvider?.name ?: "none"}"
                ),
                onClick = { onNavigate(SettingsRoute.Providers) },
                icon = RunnerIcons.VpnKey
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Модель", "Model"),
                value = formatModelName(activeProvider?.activeModel.orEmpty()).ifEmpty {
                    tr("Выбрать модель", "Select model")
                },
                onClick = { onNavigate(SettingsRoute.Providers) },
                icon = activeModelLogo ?: RunnerIcons.Layers
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Сеть и прокси", "Network & proxy"),
                value = if (appSettings.reverseProxyUrl.isBlank()) {
                    tr(
                        "Прямое подключение · ${appSettings.connectTimeoutSeconds}/${appSettings.responseTimeoutSeconds} с",
                        "Direct · ${appSettings.connectTimeoutSeconds}/${appSettings.responseTimeoutSeconds}s"
                    )
                } else {
                    appSettings.reverseProxyUrl
                },
                onClick = { onNavigate(SettingsRoute.Network) },
                icon = RunnerIcons.Refresh
            )
        }

        SettingsGroup(tr("Агент", "Agent")) {
            SettingsRow(
                label = tr("Поведение", "Behavior"),
                value = "${appSettings.temperature} · " +
                        if (appSettings.maxSteps == 0) tr("Без лимита", "Unlimited") else formatStepsCount(appSettings.maxSteps),
                onClick = { onNavigate(SettingsRoute.AgentBehavior) },
                icon = RunnerIcons.Tune
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Инструменты и доступ", "Tools & access"),
                value = if (appSettings.readOnlyMode) {
                    tr("Только чтение", "Read-only")
                } else if (appSettings.confirmDangerous) {
                    tr("Подтверждения включены", "Confirmations on")
                } else {
                    tr("Без подтверждений", "No confirmations")
                },
                onClick = { onNavigate(SettingsRoute.AgentTools) },
                icon = RunnerIcons.Terminal
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Рабочая папка", "Working folder"),
                value = appSettings.defaultWorkingDir
                    .takeIf { it.isNotBlank() }
                    ?.trimEnd('/')
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotEmpty() }
                    ?: tr("Вся память", "All storage"),
                onClick = { onNavigate(SettingsRoute.AgentWorkspace) },
                icon = RunnerIcons.FolderSpecial
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Свои команды", "Custom commands"),
                value = if (customCommands.isEmpty()) tr("Нет команд", "No commands") else formatCommandsCount(customCommands.size),
                onClick = { onNavigate(SettingsRoute.Commands) },
                icon = RunnerIcons.Terminal
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Макросы", "Macros"),
                value = if (uiMacros.isEmpty()) {
                    tr("Обучение показом", "Teach by demo")
                } else {
                    tr("Сохранено: ${uiMacros.size}", "Saved: ${uiMacros.size}")
                },
                onClick = { onNavigate(SettingsRoute.Macros) },
                icon = RunnerIcons.PlayCircle
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Память о пользователе", "User memory"),
                value = run {
                    val activeCount = userMemories.count {
                        it.enabled && (it.profileId.isEmpty() || it.profileId == appSettings.activeInstructionProfileId)
                    }
                    if (userMemories.isEmpty()) {
                        tr("Пусто", "Empty")
                    } else {
                        tr("Активно: $activeCount из ${userMemories.size}", "Active: $activeCount of ${userMemories.size}")
                    }
                },
                onClick = { onNavigate(SettingsRoute.Memory) },
                icon = RunnerIcons.Psychology
            )
            SettingsDivider()
            SettingsRow(
                label = tr("MCP-серверы", "MCP servers"),
                value = if (mcpServers.isEmpty()) {
                    tr("Не подключены", "None")
                } else {
                    tr(
                        "Серверов: ${mcpServers.size} · Инстр.: $mcpActiveToolCount",
                        "Servers: ${mcpServers.size} · Tools: $mcpActiveToolCount"
                    )
                },
                onClick = { onNavigate(SettingsRoute.Mcp) },
                icon = RunnerIcons.Functions
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Автоматизации", "Automations"),
                value = if (automationRules.isEmpty()) {
                    tr("Нет правил", "No rules")
                } else {
                    tr(
                        "Активно: $activeAutomationCount из ${automationRules.size}",
                        "Active: $activeAutomationCount of ${automationRules.size}"
                    )
                },
                onClick = { onNavigate(SettingsRoute.Automations) },
                icon = RunnerIcons.Schedule
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Python-песочница", "Python sandbox"),
                value = pythonSandboxSummary(context),
                onClick = { onNavigate(SettingsRoute.PythonSandbox) },
                icon = RunnerIcons.Code
            )
        }

        SettingsGroup(tr("Доступы", "Permissions")) {
            SettingsRow(
                label = tr("Разрешения и доступы", "Permissions & access"),
                value = if (allPermissionsGranted) tr("все выданы", "all granted") else tr("настроить", "setup needed"),
                valueColor = if (allPermissionsGranted) StatusSuccess else StatusWarning,
                onClick = { onNavigate(SettingsRoute.Access) },
                icon = RunnerIcons.FolderOpen
            )
        }

        SettingsGroup(tr("Безопасность", "Security")) {
            SettingsRow(
                label = tr("Защита экрана и уведомлений", "Screen & notification privacy"),
                value = securitySummary,
                onClick = { onNavigate(SettingsRoute.Security) },
                icon = RunnerIcons.Security
            )
        }

        SettingsGroup(tr("Внешний вид", "Appearance")) {
            SettingsRow(
                label = tr("Язык", "Language"),
                value = languageLabel(appSettings.appLanguage),
                onClick = { showLanguageSheet = true },
                icon = RunnerIcons.Public
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Тема, голос и интерфейс", "Theme, voice & interface"),
                value = tr("Тема, озвучка, вибрация, подсказки", "Theme, TTS, haptics, suggestions"),
                onClick = { onNavigate(SettingsRoute.Appearance) },
                icon = RunnerIcons.FormatPaint
            )
        }

        SettingsGroup(tr("Данные", "Data")) {
            SettingsRow(
                label = tr("Расход и лимиты", "Usage & limits"),
                value = tr("Токены, запросы и баланс", "Tokens, requests & balance"),
                onClick = { onNavigate(SettingsRoute.Usage) },
                icon = RunnerIcons.NetworkCheck
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Корзина файлов", "Trash"),
                value = tr("Восстановление и очистка", "Restore & empty"),
                onClick = { onNavigate(SettingsRoute.Data) },
                icon = RunnerIcons.Undo
            )
        }

        SettingsGroup(tr("Диагностика", "Diagnostics")) {
            SettingsRow(
                label = tr("Диагностика и журналы", "Diagnostics & logs"),
                value = tr("Отчёт о сбое и журнал shell", "Crash report & shell log"),
                onClick = { onNavigate(SettingsRoute.Diagnostics) },
                icon = RunnerIcons.BugReport
            )
        }

        SettingsGroup(tr("О приложении", "About")) {
            SettingsRow(
                label = tr("Поддержать проект", "Support the project"),
                value = "TON · Telegram",
                onClick = onOpenSupport,
                icon = RunnerIcons.Favorite
            )
            SettingsDivider()
            SettingsRow(
                label = tr("О приложении и сброс", "About & reset"),
                value = if (viewModel.appVersion.isNotBlank()) "v${viewModel.appVersion}" else "Runner",
                onClick = { onNavigate(SettingsRoute.About) },
                icon = RunnerIcons.Info
            )
        }
            }
        }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showLanguageSheet) {
        LanguagePickerSheet(
            selected = appSettings.appLanguage,
            onSelect = { lang ->
                AppLocale.apply(lang)
                viewModel.updateSettings(appSettings.copy(appLanguage = lang))
                showLanguageSheet = false
            },
            onDismiss = { showLanguageSheet = false }
        )
    }
}
@Composable
private fun AboutSettings(viewModel: MainViewModel, onOpenSupport: () -> Unit) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        SettingsGroup(tr("О проекте", "About")) {
            SettingsRow(
                label = tr("Поддержать проект", "Support the project"),
                value = "TON · Telegram",
                onClick = onOpenSupport,
                icon = RunnerIcons.Favorite
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Telegram-канал", "Telegram channel"),
                value = "@runner_agent",
                onClick = { openExternalUrl(context, DONATE_TG_CHANNEL) },
                icon = RunnerIcons.Telegram
            )
            SettingsDivider()
            SettingsRow(
                label = "TikTok",
                value = "@runner_agent",
                onClick = { openExternalUrl(context, DONATE_TIKTOK) },
                icon = RunnerIcons.MusicNote
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Исходный код на GitHub", "Source code on GitHub"),
                value = "ArddMobX/Runner",
                onClick = { openExternalUrl(context, DONATE_GITHUB_REPO) },
                icon = RunnerIcons.Code
            )
        }

        SettingsGroup(tr("Сброс", "Reset")) {
            var showResetDialog by remember { mutableStateOf(false) }

            SettingsRow(
                label = tr("Сбросить все настройки", "Reset all settings"),
                value = tr("К заводским значениям", "Restore defaults"),
                valueColor = MaterialTheme.colorScheme.error,
                onClick = { showResetDialog = true },
                icon = RunnerIcons.RestartAlt
            )

            if (showResetDialog) {
                AlertDialog(
                    onDismissRequest = { showResetDialog = false },
                    title = {
                        Text(
                            text = tr("Сбросить настройки?", "Reset settings?"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    text = {
                        Text(
                            text = tr(
                                "Все параметры приложения вернутся к исходным заводским значениям. API-ключи провайдеров и история чатов не будут удалены.",
                                "All app settings will be restored to defaults. Provider API keys and chat history won't be deleted."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.body
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                viewModel.resetSettingsToDefault()
                                showResetDialog = false
                            }
                        ) {
                            Text(
                                text = tr("Сбросить", "Reset"),
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showResetDialog = false }) {
                            Text(
                                text = tr("Отмена", "Cancel"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RunnerShapes.large
                )
            }
        }
    }
}
@Composable
private fun DataSettings(
    viewModel: MainViewModel,
    onNavigate: (SettingsRoute) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        TrashSettings(viewModel, onNavigate)
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun DiagnosticsSettings(onNavigate: (SettingsRoute) -> Unit) {
    val context = LocalContext.current
    var showReportPreviewDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        SettingsGroup(tr("Диагностика и отчёт о сбоях", "Diagnostics & crash report")) {
            SettingsRow(
                label = tr("Отчёт о сбое и неполадках", "Diagnostic report"),
                value = tr("Скопировать в буфер", "Copy to clipboard"),
                onClick = {
                    CrashReportManager.copyReport(
                        context,
                        tr("Отчёт вызван пользователем из настроек", "Report requested by user from settings")
                    )
                },
                icon = RunnerIcons.BugReport
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Просмотр отчёта", "View report"),
                value = tr("Открыть текст", "Open text"),
                onClick = {
                    showReportPreviewDialog = true
                },
                icon = RunnerIcons.Article
            )
        }

        if (showReportPreviewDialog) {
            val reportText = remember(AppLocale.isEnglish) {
                CrashReportManager.buildReport(context, tr("Диагностический отчёт", "Diagnostic report"))
            }
            AlertDialog(
                onDismissRequest = { showReportPreviewDialog = false },
                title = {
                    Text(
                        text = tr("Диагностический отчёт", "Diagnostic report"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .clip(RunnerShapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        SelectionContainer {
                            Text(
                                text = reportText,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 16.sp
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText(tr("Отчёт о сбое Runner", "Runner crash report"), reportText)
                            )
                            Toast.makeText(
                                context,
                                tr("Отчёт скопирован в буфер", "Report copied"),
                                Toast.LENGTH_SHORT
                            ).show()
                            showReportPreviewDialog = false
                        }
                    ) {
                        Text(
                            text = tr("Скопировать", "Copy"),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showReportPreviewDialog = false }) {
                        Text(
                            text = tr("Закрыть", "Close"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RunnerShapes.large
            )
        }

        SettingsGroup(tr("Журналы", "Logs")) {
            SettingsRow(
                label = tr("Журнал shell-команд", "Shell command log"),
                value = tr("выполненные и отклонённые", "executed & blocked"),
                onClick = { onNavigate(SettingsRoute.ShellLog) },
                icon = RunnerIcons.Terminal
            )
        }
    }
}

@Composable
private fun SecuritySettings(viewModel: MainViewModel) {
    val appSettings by viewModel.settings.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        SettingsGroup(tr("Экран и уведомления", "Screen & notifications")) {
            SecurityToggleRow(
                title = tr("Скрывать в недавних приложениях", "Hide in recent apps"),
                description = tr(
                    "Блокирует скриншоты и скрывает экран в списке задач",
                    "Blocks screenshots and hides app preview in recents"
                ),
                checked = appSettings.secureScreenMode,
                onCheckedChange = {
                    viewModel.updateSettings(appSettings.copy(secureScreenMode = it))
                }
            )
            SettingsDivider()
            SecurityToggleRow(
                title = tr("Скрывать текст в уведомлениях", "Hide notification content"),
                description = tr(
                    "Без названий чатов и ответов в шторке уведомлений",
                    "Hides chat titles and reply previews in notifications"
                ),
                checked = appSettings.hideNotificationPreviews,
                onCheckedChange = {
                    viewModel.updateSettings(appSettings.copy(hideNotificationPreviews = it))
                }
            )
        }

        SettingsGroup(tr("Отчёты и приватность", "Reports & privacy")) {
            Text(
                text = tr(
                    "Ключи, заголовки Authorization и пароли вырезаются из отчётов автоматически.",
                    "API keys, Authorization headers, and passwords are redacted from reports automatically."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SecurityToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.body
            )
            Text(
                text = description,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = runnerSwitchColors()
        )
    }
}

@Composable
private fun NetworkSettings(viewModel: MainViewModel) {
    val appSettings by viewModel.settings.collectAsState()
    val activeProvider by viewModel.activeProvider.collectAsState()
    val connectionState by viewModel.connectionTestState.collectAsState()
    val context = LocalContext.current
    var proxyUrl by remember { mutableStateOf(appSettings.reverseProxyUrl) }
    var lastPersistedProxy by remember { mutableStateOf(appSettings.reverseProxyUrl) }
    LaunchedEffect(appSettings.reverseProxyUrl) {
        if (appSettings.reverseProxyUrl != lastPersistedProxy) {
            proxyUrl = appSettings.reverseProxyUrl
            lastPersistedProxy = appSettings.reverseProxyUrl
        }
    }
    val isValidProxy = remember(proxyUrl) { isValidHttpUrl(proxyUrl) }

    fun onProxyInputChanged(raw: String) {
        proxyUrl = raw
        val trimmed = raw.trim()
        if (isPersistableReverseProxyUrl(trimmed) && trimmed != appSettings.reverseProxyUrl) {
            lastPersistedProxy = trimmed
            viewModel.updateSettings(appSettings.copy(reverseProxyUrl = trimmed))
        }
    }

    // VPN или другая сеть включилась, пока открыт экран: перепроверяем сами,
    // но только если предыдущая проверка не удалась или её ещё не было.
    DisposableEffect(context) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        if (manager == null) {
            onDispose { }
        } else {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val state = viewModel.connectionTestState.value
                    if (!state.isTesting && state.result?.isSuccess != true) {
                        viewModel.testConnection()
                    }
                }
            }
            try {
                manager.registerDefaultNetworkCallback(callback)
            } catch (_: Exception) {
                // На некоторых прошивках колбэк недоступен. Ручная кнопка остаётся.
            }
            onDispose {
                try {
                    manager.unregisterNetworkCallback(callback)
                } catch (_: Exception) {
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        SettingsGroup(tr("Сеть и прокси", "Network & proxy")) {
            // 1. Поле Reverse Proxy
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Прокси-сервер (Reverse Proxy)", "Reverse proxy"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(8.dp))
                BasicTextField(
                    value = proxyUrl,
                    onValueChange = { onProxyInputChanged(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RunnerShapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            RunnerShapes.small
                        ),
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = TypeScale.label),
                    singleLine = true,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { innerTextField ->
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (proxyUrl.isEmpty()) {
                                    Text(
                                        text = "https://my-proxy.workers.dev/v1",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = TypeScale.label
                                    )
                                }
                                innerTextField()
                            }

                            // Точка статуса валидности адреса
                            if (proxyUrl.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isValidProxy) StatusSuccess else MaterialTheme.colorScheme.error
                                        )
                                )
                            }

                            IconButton(
                                onClick = {
                                    val text = readClipboard(context).trim()
                                    if (text.isNotBlank()) {
                                        onProxyInputChanged(text)
                                    }
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.ContentPaste,
                                    contentDescription = tr("Вставить из буфера", "Paste from clipboard"),
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        proxyUrl.isBlank() -> tr(
                            "Если задан, запросы идут через него вместо прямого Base URL.",
                            "When set, requests route through this URL instead of the provider Base URL."
                        )
                        isValidProxy -> tr("Адрес корректен и сохранён.", "Valid URL saved.")
                        else -> tr(
                            "Нужен полный адрес вида https://host/path (несохранённый черновик)",
                            "Enter a full URL like https://host/path (unsaved draft)"
                        )
                    },
                    color = if (proxyUrl.isNotBlank() && !isValidProxy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                    fontSize = TypeScale.caption
                )
            }

            SettingsDivider()

            // 2. Проверка соединения: статус и триггер - единый виджет.
            // Тап по плашке запускает проверку заново, отдельная кнопка не нужна.
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Проверка соединения", "Connection test"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (proxyUrl.isNotBlank()) {
                        tr(
                            "Проверка соединения с ${activeProvider?.name ?: "API"} через прокси-сервер",
                            "Testing connection to ${activeProvider?.name ?: "API"} via proxy"
                        )
                    } else {
                        tr(
                            "Проверка соединения с ${activeProvider?.name ?: "API"}",
                            "Testing connection to ${activeProvider?.name ?: "API"}"
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
                Spacer(modifier = Modifier.height(10.dp))
                ConnectionStatusWidget(
                    isTesting = connectionState.isTesting,
                    result = connectionState.result,
                    onCheck = { viewModel.testConnection() }
                )
            }

            SettingsDivider()

            // 3a. Таймаут подключения
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("Таймаут подключения", "Connect timeout"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tr("${appSettings.connectTimeoutSeconds} с", "${appSettings.connectTimeoutSeconds} s"),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Время на установку сетевого соединения с сервером",
                        "Time allowed to establish a network connection"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = AppSettings.CONNECT_TIMEOUT_PRESETS.map { sec -> sec to tr("${sec}с", "${sec}s") },
                    selected = appSettings.connectTimeoutSeconds,
                    onSelect = { viewModel.updateSettings(appSettings.copy(connectTimeoutSeconds = it)) }
                )
            }

            SettingsDivider()

            // 3b. Таймаут ответа
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("Таймаут ответа", "Response timeout"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tr("${appSettings.responseTimeoutSeconds} с", "${appSettings.responseTimeoutSeconds} s"),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Ожидание ответа и генерации токенов моделью",
                        "Time allowed while waiting for the model response"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = AppSettings.RESPONSE_TIMEOUT_PRESETS.map { sec -> sec to tr("${sec}с", "${sec}s") },
                    selected = appSettings.responseTimeoutSeconds,
                    onSelect = { viewModel.updateSettings(appSettings.copy(responseTimeoutSeconds = it)) }
                )
            }

            // 4. Кастомные заголовки (Custom Headers)
            val customHeaders = appSettings.customHeaders
            var showSecrets by remember { mutableStateOf(false) }

            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Кастомные заголовки (Headers)", "Custom headers"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = tr(
                                "Cloudflare Access, X-Api-Key. Заголовок Authorization здесь заменяет ключ выбранного провайдера.",
                                "Cloudflare Access, X-Api-Key. Setting Authorization here overrides the active provider's key."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showSecrets = !showSecrets },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = if (showSecrets) RunnerIcons.VisibilityOff else RunnerIcons.Visibility,
                                contentDescription = if (showSecrets) {
                                    tr("Скрыть секреты", "Hide secrets")
                                } else {
                                    tr("Показать секреты", "Show secrets")
                                },
                                tint = if (showSecrets) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = {
                                val text = readClipboard(context)
                                if (text.isNotBlank()) {
                                    val current = if (customHeaders.isBlank()) text.trim() else "${customHeaders.trim()}\n${text.trim()}"
                                    viewModel.updateSettings(appSettings.copy(customHeaders = current))
                                }
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.ContentPaste,
                                contentDescription = tr("Вставить заголовки из буфера", "Paste headers from clipboard"),
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                BasicTextField(
                    value = customHeaders,
                    onValueChange = {
                        viewModel.updateSettings(appSettings.copy(customHeaders = it))
                    },
                    visualTransformation = if (showSecrets) VisualTransformation.None else remember { SecretHeadersVisualTransformation() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RunnerShapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            RunnerShapes.small
                        )
                        .padding(12.dp),
                    textStyle = TextStyle(
                        // Свой текст ярче подсказки: это содержимое, а не подпись
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.caption,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 16.sp
                    ),
                    minLines = 3,
                    maxLines = 6,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { innerTextField ->
                        Box {
                            if (customHeaders.isEmpty()) {
                                Text(
                                    text = "CF-Access-Client-Id: xxx\nCF-Access-Client-Secret: yyy\nX-Custom-Auth: zzz",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    fontSize = TypeScale.caption,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 16.sp
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = tr(
                        "Формат: Header: Value (по одной строке) или JSON-объект.",
                        "Format: Header: Value (one per line) or a JSON object."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }
        }

    }
}
@Composable
private fun AppearanceSettings(viewModel: MainViewModel) {
    val appSettings by viewModel.settings.collectAsState()
    val themeConfig by viewModel.themeConfig.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionRefreshTick by remember { mutableStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                permissionRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        permissionRefreshTick++
        if (isGranted) {
            viewModel.updateSettings(appSettings.copy(notifyOnCompletion = true))
        } else {
            Toast.makeText(
                context,
                tr("Требуется разрешение на отправку уведомлений", "Notification permission is required"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        SettingsGroup(tr("Язык", "Language")) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Язык интерфейса", "App language"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Переключается мгновенно без перезапуска приложения",
                        "Switches instantly without restarting the app"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = listOf(
                        AppLanguage.SYSTEM to tr("Системный", "System"),
                        AppLanguage.RUSSIAN to "Русский",
                        AppLanguage.ENGLISH to "English"
                    ),
                    selected = appSettings.appLanguage,
                    onSelect = { lang ->
                        AppLocale.apply(lang)
                        viewModel.updateSettings(appSettings.copy(appLanguage = lang))
                    }
                )
            }
        }

        SettingsGroup(tr("Тема", "Theme")) {
            ThemeSettingsContent(
                themeConfig = themeConfig,
                onModeChange = { viewModel.setThemeMode(it) },
                onSourceChange = { viewModel.setColorSource(it) },
                onSeedColorChange = { viewModel.setCustomSeedColor(it) },
                onAmoledChange = { viewModel.setAmoled(it) }
            )
        }

        SettingsGroup(tr("Интерфейс", "Interface")) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Масштаб текста", "Text size"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = AppSettings.TEXT_SCALES.map { scale ->
                        scale to "${(scale * 100).roundToInt()}%"
                    },
                    selected = appSettings.textScale,
                    onSelect = { viewModel.updateSettings(appSettings.copy(textScale = it)) }
                )
            }
            SettingsDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Детали вызовов инструментов", "Tool call details"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr("Показывать аргументы и результат инструментов", "Show tool arguments and output"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.showToolDetails,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(showToolDetails = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Статистика ответов", "Response stats"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr("Тайминги, токены и скорость ответа", "Timing, tokens, and generation speed"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.showStats,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(showStats = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Плавные анимации", "Smooth animations"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr(
                            "Пружинные переходы экранов и карточек. Выключите для полного отключения",
                            "Spring transitions for screens and cards. Turn off to disable motion"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.motionEnabled,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(motionEnabled = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Улучшенная доступность", "Enhanced accessibility"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr("Крупные зоны нажатия и подсказки для TalkBack", "Larger touch targets and TalkBack labels"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.accessibilityEnhanced,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(accessibilityEnhanced = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Классический вид чата", "Classic chat look"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr("Вернуть прежний пустой экран и оформление сообщений", "Restore the classic empty screen and message styling"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.chatClassicLook,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(chatClassicLook = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Не гасить экран во время работы", "Keep screen on while running"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr("Экран остаётся включённым, пока агент выполняет шаги задачи", "Prevents sleep while the agent is executing steps"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.keepScreenOnWhileRunning,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(keepScreenOnWhileRunning = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Enter отправляет сообщение", "Enter sends message"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.sendOnEnter) {
                            tr(
                                "Enter отправляет запрос, Shift+Enter переносит строку",
                                "Enter sends the message, Shift+Enter inserts a newline"
                            )
                        } else {
                            tr(
                                "Enter переносит строку, отправка по кнопке со стрелкой",
                                "Enter inserts a newline; tap the send button to submit"
                            )
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.sendOnEnter,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(sendOnEnter = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            val notificationsPermissionGranted = remember(context, permissionRefreshTick) {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Уведомления о завершении задач", "Task completion notifications"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = when {
                            !appSettings.notifyOnCompletion -> tr("Уведомления выключены", "Notifications off")
                            !notificationsPermissionGranted -> tr(
                                "Включены, но разрешение не выдано: уведомления не придут",
                                "Enabled, but permission isn't granted so notifications won't appear"
                            )
                            else -> tr(
                                "Системное уведомление, если приложение свёрнуто или требуется подтверждение",
                                "System notification when the app is in the background or needs approval"
                            )
                        },
                        color = if (appSettings.notifyOnCompletion && !notificationsPermissionGranted) {
                            StatusWarning
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.notifyOnCompletion,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val hasPermission = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!hasPermission) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    return@Switch
                                }
                            }
                            viewModel.updateSettings(appSettings.copy(notifyOnCompletion = true))
                        } else {
                            viewModel.updateSettings(appSettings.copy(notifyOnCompletion = false))
                        }
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Терминальный фон", "Terminal ambient background"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr(
                            "Символы кода и терминала мягко парят на фоне главного экрана",
                            "Subtle floating terminal glyphs behind the empty chat screen"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.terminalAmbientEnabled,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(terminalAmbientEnabled = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tr("Зимнее оформление", "Winter theme"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body
                )
                Text(
                    text = tr(
                        "Кристальные снежинки, морозный иней и живые сугробики на поле ввода. «Авто» включается в декабре–январе.",
                        "Crystal snowflakes, frost accents, and lively snow mounds on the input bar. Auto enables in Dec–Jan."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
                WinterThemePreviewCard(
                    active = WinterThemePolicy.isActive(appSettings.winterThemeMode)
                )
                SegmentedChips(
                    options = listOf(
                        WinterThemeMode.OFF to tr("Выкл", "Off"),
                        WinterThemeMode.AUTO to tr("Авто", "Auto"),
                        WinterThemeMode.ON to tr("Вкл", "On")
                    ),
                    selected = appSettings.winterThemeMode,
                    onSelect = { mode ->
                        viewModel.updateSettings(appSettings.copy(winterThemeMode = mode))
                    }
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Подсказки сценариев", "Prompt suggestions"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr("Отображать быстрые сценарии над полем ввода", "Show quick prompts above the input bar"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.showPromptSuggestions,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(showPromptSuggestions = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Подсказки после ответа", "Follow-up suggestions"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = tr(
                            "Контекстные чипы под последним ответом. По умолчанию выключены.",
                            "Contextual reply chips below the latest message. Off by default."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.showFollowUpSuggestions,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(showFollowUpSuggestions = it))
                    },
                    colors = runnerSwitchColors()
                )
            }

            if (appSettings.showPromptSuggestions) {
                SettingsDivider()
                CustomSuggestionsManager(
                    customSuggestions = appSettings.customPromptSuggestions,
                    onAddSuggestion = { newSuggestion ->
                        val updated = mergeUniqueSuggestion(
                            existing = appSettings.customPromptSuggestions,
                            candidate = newSuggestion
                        )
                        if (updated.size == appSettings.customPromptSuggestions.size) {
                            Toast.makeText(
                                context,
                                tr("Такой сценарий уже добавлен", "This prompt is already added"),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            viewModel.updateSettings(appSettings.copy(customPromptSuggestions = updated))
                        }
                    },
                    onRemoveSuggestion = { indexToRemove ->
                        val updated = appSettings.customPromptSuggestions.toMutableList().apply {
                            if (indexToRemove in indices) removeAt(indexToRemove)
                        }
                        viewModel.updateSettings(appSettings.copy(customPromptSuggestions = updated))
                    }
                )
            }
        }

        TtsSettingsCard(viewModel = viewModel, appSettings = appSettings)

        VibrationSettingsCard(viewModel = viewModel, appSettings = appSettings)

    }
}
@Composable
private fun ApiQuickGuideCard() {
    var isExpanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = MotionTokens.spatialFast(),
        label = "guide_chevron"
    )
    val context = LocalContext.current

    Surface(
        shape = RunnerShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RunnerShapes.small)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = RunnerIcons.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Где взять API-ключ и как настроить?", "How to get an API key & set up"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tr("Простая инструкция и ссылки", "Quick guide and links"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Icon(
                    imageVector = RunnerIcons.KeyboardArrowDown,
                    contentDescription = if (isExpanded) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand"),
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(rotation)
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        thickness = 0.8.dp
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tr("Что такое API-ключ?", "What is an API key?"),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = TypeScale.label,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = tr(
                            "Ключ доступа к API провайдера. Runner отправляет запросы напрямую: без посредников и общей очереди.",
                            "Your personal access key for an AI provider. Runner sends requests directly with no middlemen or shared queues."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tr("Где взять ключ:", "Where to get a key:"),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = TypeScale.label,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // 1. Google Gemini
                    Surface(
                        shape = RunnerShapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("1. Google Gemini (Бесплатно)", "1. Google Gemini (Free tier)"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.label,
                                    fontWeight = FontWeight.Medium
                                )
                                TextButton(
                                    onClick = { openExternalUrl(context, "https://aistudio.google.com/app/apikey") },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(tr("Получить ключ", "Get key"), fontSize = TypeScale.caption)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = RunnerIcons.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Text(
                                text = tr(
                                    "Перейдите в Google AI Studio, войдите через Google и нажмите «Create API key». Бесплатных лимитов хватает с запасом для большинства задач.",
                                    "Open Google AI Studio, sign in with Google, and click \"Create API key\". The free tier covers most everyday tasks."
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    // 2. Groq
                    Surface(
                        shape = RunnerShapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("2. Groq (Ультрабыстро и бесплатно)", "2. Groq (Ultra-fast & free)"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.label,
                                    fontWeight = FontWeight.Medium
                                )
                                TextButton(
                                    onClick = { openExternalUrl(context, "https://console.groq.com/keys") },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(tr("Получить ключ", "Get key"), fontSize = TypeScale.caption)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = RunnerIcons.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Text(
                                text = tr(
                                    "Отличный вариант для быстрого старта: молниеносные открытые модели (Llama 3.3, Qwen) без оплаты.",
                                    "Great for getting started: ultra-fast open models (Llama 3.3, Qwen) with a free tier."
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    // 3. OpenRouter
                    Surface(
                        shape = RunnerShapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("3. OpenRouter (Сотни моделей)", "3. OpenRouter (Hundreds of models)"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = TypeScale.label,
                                    fontWeight = FontWeight.Medium
                                )
                                TextButton(
                                    onClick = { openExternalUrl(context, "https://openrouter.ai/keys") },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(tr("Получить ключ", "Get key"), fontSize = TypeScale.caption)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = RunnerIcons.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Text(
                                text = tr(
                                    "Один ключ OpenRouter открывает доступ ко многим моделям: Claude, GPT, DeepSeek, Llama. У некоторых есть бесплатная версия с суффиксом :free.",
                                    "One OpenRouter key unlocks Claude, GPT, DeepSeek, Llama, and more. Many models offer free variants ending in :free."
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tr("Что делать дальше:", "Next steps:"),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = TypeScale.label,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = tr(
                            "1. Скопируйте полученный ключ.\n" +
                                    "2. Выберите нужного провайдера в списке ниже (например, Gemini или Groq).\n" +
                                    "3. Вставьте ключ в поле «API-ключ» и нажмите «Сделать активным».\n" +
                                    "4. Готово! Агент начнёт отвечать в чате через настроенную модель.",
                            "1. Copy your API key.\n" +
                                    "2. Pick a provider below (e.g. Gemini or Groq).\n" +
                                    "3. Paste the key into \"API key\" and tap \"Set as active\".\n" +
                                    "4. Done! Runner will reply using that model."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ProvidersList(
    viewModel: MainViewModel,
    onEdit: (String) -> Unit
) {
    val providers by viewModel.providers.collectAsState()
    val activeProviderId by viewModel.activeProviderId.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        ApiQuickGuideCard()

        SettingsGroup {
            providers.forEachIndexed { index, provider ->
                if (index > 0) SettingsDivider()
                val providerLogo = remember(provider.id, provider.name, provider.baseUrl) {
                    ProviderLogos.forProvider(provider.id, provider.name, provider.baseUrl)
                }
                val providerMonogram = remember(provider.name, provider.baseUrl) {
                    ProviderLogos.monogramFor(providerName = provider.name, baseUrl = provider.baseUrl)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEdit(provider.id) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RunnerShapes.small)
                            .background(
                                if (provider.id == activeProviderId) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                            .border(
                                BorderStroke(
                                    1.dp,
                                    if (provider.id == activeProviderId) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                ),
                                RunnerShapes.small
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        BrandLogoOrMonogram(
                            logo = providerLogo,
                            monogram = providerMonogram,
                            tint = if (provider.id == activeProviderId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            iconSize = 16.dp,
                            fontSize = 10.sp
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = provider.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val keyPoolHint = if (provider.allApiKeys.size > 1) {
                            tr(" · ${provider.allApiKeys.size} кл.", " · ${provider.allApiKeys.size} keys")
                        } else {
                            ""
                        }
                        Text(
                            text = formatModelName(provider.activeModel) + keyPoolHint,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (provider.id == activeProviderId) {
                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.tiny)
                                .background(StatusSuccess.copy(alpha = 0.12f))
                                .border(BorderStroke(1.dp, StatusSuccess.copy(alpha = 0.25f)), RunnerShapes.tiny)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = tr("Активен", "Active"),
                                color = StatusSuccess,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else if (!provider.isReady) {
                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.tiny)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .border(
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                    RunnerShapes.tiny
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = tr("Не настроен", "Not set up"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption
                            )
                        }
                    } else if (provider.isLocalEndpoint) {
                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.tiny)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                                .border(
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                                    RunnerShapes.tiny
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = tr("Локальный", "Local"),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = RunnerIcons.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // Кнопка в стиле карточек списка: та же ширина, фон и рамка.
        // Голая строка без фона терялась в пустоте под списком.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RunnerShapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(
                    BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    ),
                    RunnerShapes.medium
                )
                .clickable {
                    val id = "custom_${System.currentTimeMillis()}"
                    viewModel.saveProvider(
                        Provider(id = id, name = tr("Новый провайдер", "New provider"), baseUrl = "")
                    )
                    onEdit(id)
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = RunnerIcons.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = tr("Добавить провайдера", "Add provider"),
                color = MaterialTheme.colorScheme.primary,
                fontSize = TypeScale.body,
                fontWeight = FontWeight.Medium
            )
        }

        AutoFallbackSettingsCard(viewModel = viewModel)

        FreeApiGentleModeCard(viewModel = viewModel)

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = tr("Готовые пресеты (локальные и бесплатные)", "Presets (local & free tiers)"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.caption,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 2.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProviderStore.PRESETS.forEach { preset ->
                val alreadyAdded = providers.any { it.baseUrl == preset.baseUrl || it.id == preset.id }
                val category = ProviderStore.presetCategory(preset)
                val badgeText = when (category) {
                    ProviderStore.PresetCategory.LOCAL -> tr("Локально", "Local")
                    ProviderStore.PresetCategory.FREE_TIER -> "Free"
                    ProviderStore.PresetCategory.CLOUD -> null
                }
                Box(
                    modifier = Modifier
                        .clip(RunnerShapes.small)
                        .background(
                            if (alreadyAdded) MaterialTheme.colorScheme.surfaceContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        .border(
                            BorderStroke(
                                1.dp,
                                if (alreadyAdded) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            ),
                            RunnerShapes.small
                        )
                        .clickable {
                            // Пресет уже есть в списке - открываем его,
                            // а не плодим второй провайдер с тем же адресом.
                            val existing = providers.firstOrNull {
                                it.baseUrl == preset.baseUrl || it.id == preset.id
                            }
                            if (existing != null) {
                                onEdit(existing.id)
                                return@clickable
                            }
                            viewModel.saveProvider(preset.copy(apiKey = ""))
                            onEdit(preset.id)
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = preset.name,
                            color = if (alreadyAdded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            fontSize = TypeScale.caption,
                            fontWeight = FontWeight.Medium
                        )
                        if (badgeText != null) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RunnerShapes.tiny)
                                    .background(
                                        if (category == ProviderStore.PresetCategory.LOCAL) {
                                            StatusSuccess.copy(alpha = 0.14f)
                                        } else {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        }
                                    )
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = badgeText,
                                    color = if (category == ProviderStore.PresetCategory.LOCAL) {
                                        StatusSuccess
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    fontSize = TypeScale.micro,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FreeApiGentleModeCard(viewModel: MainViewModel) {
    val appSettings by viewModel.settings.collectAsState()
    SettingsGroup(tr("Экономия лимитов", "Rate-limit saver")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.setFreeApiGentleMode(!appSettings.freeApiGentleMode) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Щадящий режим для бесплатных API", "Free API gentle mode"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tr(
                        "Пропускает лишний авто-план, ужимает контекст (24K) и схемы инструментов, делает короткую паузу между шагами. На локальные серверы не влияет.",
                        "Skips extra auto-planning, caps context (24K) and tool schemas, and paces multi-step loops. Does not slow down local servers."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = appSettings.freeApiGentleMode,
                onCheckedChange = { viewModel.setFreeApiGentleMode(it) },
                colors = runnerSwitchColors()
            )
        }
    }
}

@Composable
private fun AutoFallbackSettingsCard(viewModel: MainViewModel) {
    val appSettings by viewModel.settings.collectAsState()
    val providers by viewModel.providers.collectAsState()
    val activeProviderId by viewModel.activeProviderId.collectAsState()
    val cooldowns by RateLimitStore.cooldowns.collectAsState()
    val modelCooldowns by RateLimitStore.modelCooldowns.collectAsState()
    val keyCooldowns by RateLimitStore.keyCooldowns.collectAsState()

    val normalizedOrder = remember(providers, appSettings.fallbackProviderOrder) {
        ProviderFallbackPolicy.normalizeOrder(providers, appSettings.fallbackProviderOrder)
    }
    val byId = remember(providers) { providers.associateBy { it.id } }
    val readyBackups = remember(normalizedOrder, byId, activeProviderId) {
        normalizedOrder.mapNotNull { id ->
            val p = byId[id]
            if (p != null && p.id != activeProviderId && p.isReady && p.activeModel.isNotBlank()) p else null
        }
    }
    val nowMs = System.currentTimeMillis()
    val activeCooldownEntries = cooldowns.values.filter { it.isActive(nowMs) }
    val activeModelCooldownEntries = modelCooldowns.values.filter { it.isActive(nowMs) }
    val activeKeyCooldownEntries = keyCooldowns.values.filter { it.isActive(nowMs) }
    val totalActiveCooldowns =
        activeCooldownEntries.size + activeModelCooldownEntries.size + activeKeyCooldownEntries.size

    SettingsGroup(tr("Резервное переключение", "Auto-fallback")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.setAutoFallbackEnabled(!appSettings.autoFallbackEnabled) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Авто-переключение при сбое", "Auto-fallback on failure"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tr(
                        "При 429/401/402/503 сначала переключит ключ из пула, затем запасную модель, а потом следующий резервный провайдер.",
                        "On 429/401/402/503, rotates API key first, then tries a backup model, then falls over to the next backup provider."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = appSettings.autoFallbackEnabled,
                onCheckedChange = { viewModel.setAutoFallbackEnabled(it) },
                colors = runnerSwitchColors()
            )
        }

        if (appSettings.autoFallbackEnabled) {
            SettingsDivider()
            if (readyBackups.isEmpty()) {
                Text(
                    text = tr(
                        "Внутри активного провайдера авто-переключение моделей уже работает (цепочка и пул ключей настраиваются в карточке провайдера). Добавьте ещё одного провайдера для резерва между разными API.",
                        "Intra-provider model fallback is already active (configure its order and key pool in the provider screen). Add another provider to also enable cross-provider backup."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            } else {
                var priorityCounter = 0
                readyBackups.forEachIndexed { index, backup ->
                    if (index > 0) SettingsDivider()
                    val included = backup.id !in appSettings.fallbackExcludedProviderIds
                    if (included) priorityCounter++
                    val priorityBadge = if (included) "#$priorityCounter" else "—"
                    val cooldown = cooldowns[backup.id]?.takeIf { it.isActive(nowMs) }
                    val backupKeyCooldowns = activeKeyCooldownEntries.filter { it.providerId == backup.id }
                    val backupModelCooldowns = activeModelCooldownEntries.filter { it.providerId == backup.id }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.toggleProviderInFallback(backup.id, !included) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RunnerShapes.tiny)
                                .background(
                                    if (included) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                                .border(
                                    BorderStroke(
                                        1.dp,
                                        if (included) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    ),
                                    RunnerShapes.tiny
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (included) {
                                Icon(
                                    imageVector = RunnerIcons.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Box(
                            modifier = Modifier
                                .clip(RunnerShapes.tiny)
                                .background(
                                    if (included) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = priorityBadge,
                                color = if (included) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = backup.name,
                                color = if (included) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.body,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val backupKeySuffix = if (backup.allApiKeys.size > 1) {
                                tr(" · ${backup.allApiKeys.size} кл.", " · ${backup.allApiKeys.size} keys")
                            } else {
                                ""
                            }
                            Text(
                                text = formatModelName(backup.activeModel) + backupKeySuffix,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            when {
                                cooldown != null -> {
                                    val remainingSec = ((cooldown.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                                    Text(
                                        text = tr(
                                            "Пауза ~${remainingSec} с · ${cooldown.reason}",
                                            "Cooldown ~${remainingSec}s · ${cooldown.reason}"
                                        ),
                                        color = StatusWarning,
                                        fontSize = TypeScale.caption,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                backupKeyCooldowns.isNotEmpty() -> {
                                    Text(
                                        text = tr(
                                            "Ключей на паузе: ${backupKeyCooldowns.size} из ${backup.allApiKeys.size}",
                                            "Keys on cooldown: ${backupKeyCooldowns.size} of ${backup.allApiKeys.size}"
                                        ),
                                        color = StatusWarning,
                                        fontSize = TypeScale.caption,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                backupModelCooldowns.isNotEmpty() -> {
                                    val firstMc = backupModelCooldowns.first()
                                    val remainingSec = ((firstMc.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                                    Text(
                                        text = if (backupModelCooldowns.size == 1) {
                                            tr(
                                                "Пауза модели ${formatModelName(firstMc.modelId)} (~${remainingSec} с)",
                                                "Model cooldown: ${formatModelName(firstMc.modelId)} (~${remainingSec}s)"
                                            )
                                        } else {
                                            tr(
                                                "На паузе моделей: ${backupModelCooldowns.size}",
                                                "${backupModelCooldowns.size} models on cooldown"
                                            )
                                        },
                                        color = StatusWarning,
                                        fontSize = TypeScale.caption,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (readyBackups.size > 1) {
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = { viewModel.moveFallbackProvider(backup.id, -1) },
                                enabled = index > 0,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.ArrowUpward,
                                    contentDescription = tr("Выше в приоритете", "Move up"),
                                    tint = if (index > 0) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.moveFallbackProvider(backup.id, +1) },
                                enabled = index < readyBackups.lastIndex,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.ArrowDownward,
                                    contentDescription = tr("Ниже в приоритете", "Move down"),
                                    tint = if (index < readyBackups.lastIndex) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (totalActiveCooldowns > 0) {
            SettingsDivider()
            if (activeKeyCooldownEntries.isNotEmpty()) {
                val keySummaryRu = activeKeyCooldownEntries.take(2).joinToString(", ") { kc ->
                    val sec = ((kc.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                    "${kc.keyMasked.ifEmpty { kc.providerId }} (~${sec} с)"
                }
                val keySummaryEn = activeKeyCooldownEntries.take(2).joinToString(", ") { kc ->
                    val sec = ((kc.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                    "${kc.keyMasked.ifEmpty { kc.providerId }} (~${sec}s)"
                }
                val suffix = if (activeKeyCooldownEntries.size > 2) " +${activeKeyCooldownEntries.size - 2}" else ""
                Text(
                    text = tr(
                        "Ключи на паузе: $keySummaryRu$suffix",
                        "Keys on cooldown: $keySummaryEn$suffix"
                    ),
                    color = StatusWarning,
                    fontSize = TypeScale.caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp)
                )
            }
            if (activeModelCooldownEntries.isNotEmpty()) {
                val summaryRu = activeModelCooldownEntries.take(2).joinToString(", ") { mc ->
                    val sec = ((mc.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                    "${formatModelName(mc.modelId)} (~${sec} с)"
                }
                val summaryEn = activeModelCooldownEntries.take(2).joinToString(", ") { mc ->
                    val sec = ((mc.remainingMillis(nowMs) + 999L) / 1000L).coerceAtLeast(1L)
                    "${formatModelName(mc.modelId)} (~${sec}s)"
                }
                val suffix = if (activeModelCooldownEntries.size > 2) {
                    " +${activeModelCooldownEntries.size - 2}"
                } else {
                    ""
                }
                Text(
                    text = tr(
                        "Модели на паузе: $summaryRu$suffix",
                        "Models on cooldown: $summaryEn$suffix"
                    ),
                    color = StatusWarning,
                    fontSize = TypeScale.caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = if (activeKeyCooldownEntries.isNotEmpty()) 4.dp else 10.dp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.clearProviderCooldowns() }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = RunnerIcons.Refresh,
                    contentDescription = null,
                    tint = StatusWarning,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr(
                        "Сбросить активные паузы ($totalActiveCooldowns)",
                        "Reset active cooldowns ($totalActiveCooldowns)"
                    ),
                    color = StatusWarning,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun AgentBehaviorSettings(viewModel: MainViewModel) {
    val appSettings by viewModel.settings.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        SettingsGroup {
            InstructionProfilesField(
                viewModel = viewModel,
                appSettings = appSettings
            )

            SettingsDivider()


            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Температура", "Temperature"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingSlider(
                    value = appSettings.temperature,
                    onValueChange = {
                        // Округляем до десятых: 0.1 в float даёт хвост вида 0.30000000000000004
                        viewModel.updateSettings(
                            appSettings.copy(temperature = (it * 10).roundToInt() / 10f)
                        )
                    },
                    valueRange = AppSettings.TEMPERATURE_RANGE,
                    steps = 14,
                    valueLabel = { String.format(Locale.US, "%.1f", it) },
                    endDecimals = 1
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = tr("Ниже: предсказуемее. Выше: креативнее.", "Lower: more deterministic. Higher: more creative."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }

            SettingsDivider()

            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Лимит шагов", "Step limit"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingSlider(
                    value = appSettings.maxSteps.toFloat(),
                    onValueChange = {
                        viewModel.updateSettings(appSettings.copy(maxSteps = it.roundToInt()))
                    },
                    valueRange = AppSettings.STEPS_RANGE.first.toFloat()..
                            AppSettings.STEPS_RANGE.last.toFloat(),
                    // 12 значений = 11 интервалов, в терминах слайдера это steps = 10
                    steps = AppSettings.STEPS_RANGE.last - AppSettings.STEPS_RANGE.first - 1,
                    valueLabel = { formatStepsCount(it.roundToInt()) },
                    endDecimals = 0
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = AppSettings.STEPS_PRESETS.map { it to "$it" },
                    selected = appSettings.maxSteps,
                    onSelect = { viewModel.updateSettings(appSettings.copy(maxSteps = it)) }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = tr(
                        "Сколько раз модель может вызвать инструменты в одной задаче.",
                        "Maximum tool calls the model can make in a single task."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }

            SettingsDivider()

            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Лимит токенов на ответ", "Max output tokens"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = AppSettings.MAX_OUTPUT_TOKENS_PRESETS.map { limit ->
                        limit to if (limit == 0) tr("Авто", "Auto") else "${limit / 1024}K"
                    },
                    selected = appSettings.maxOutputTokens,
                    onSelect = { viewModel.updateSettings(appSettings.copy(maxOutputTokens = it)) }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (appSettings.maxOutputTokens == 0) {
                        tr(
                            "Ограничение выключено: длина ответа определяется провайдером.",
                            "No limit set: response length is determined by the provider."
                        )
                    } else {
                        tr(
                            "Максимум ${appSettings.maxOutputTokens} токенов в одном ответе модели (max_tokens).",
                            "Up to ${appSettings.maxOutputTokens} tokens per model response (max_tokens)."
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }

            SettingsDivider()

            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Лимит токенов на задачу", "Max tokens per task"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = AppSettings.MAX_TASK_TOKENS_PRESETS.map { limit ->
                        limit to if (limit == 0) tr("Авто", "Auto") else "${limit / 1000}K"
                    },
                    selected = appSettings.maxTaskTokens,
                    onSelect = { viewModel.updateSettings(appSettings.copy(maxTaskTokens = it)) }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (appSettings.maxTaskTokens == 0) {
                        tr(
                            "Суммарный расход токенов не ограничен.",
                            "Total token usage per task is unlimited."
                        )
                    } else {
                        tr(
                            "Если шаги задачи суммарно превысят ${appSettings.maxTaskTokens} токенов, агент остановится для защиты баланса.",
                            "The agent stops once total task usage exceeds ${appSettings.maxTaskTokens} tokens to protect your balance."
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }

            SettingsDivider()

            // Бюджет контекста: сколько истории реально уходит в запрос.
            // Старые реплики отбрасываются целиком, вместе с ответами инструментов.
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Бюджет контекста", "Context budget"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Сколько истории диалога уходит в запрос. Старые шаги отбрасываются, " +
                                "хвост и системный промпт сохраняются.",
                        "How much conversation history is sent with each request. Older turns are trimmed while keeping recent messages and the system prompt."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = AppSettings.CONTEXT_BUDGET_PRESETS.map { budget ->
                        budget to when {
                            budget >= 1_000_000 -> "${budget / 1_000_000}M"
                            else -> "${budget / 1000}K"
                        }
                    },
                    selected = appSettings.contextBudgetChars,
                    onSelect = { viewModel.updateSettings(appSettings.copy(contextBudgetChars = it)) }
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Планирование шагов", "Step planning"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.planningEnabled) {
                            tr(
                                "Модель сначала составляет план, исполнение после подтверждения",
                                "Model creates a plan first and waits for approval before executing"
                            )
                        } else {
                            tr(
                                "Выключено: агент выполняет задачу сразу",
                                "Off: agent executes tasks immediately"
                            )
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.planningEnabled,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(planningEnabled = it))
                    },
                    colors = runnerSwitchColors()
                )
            }
        }
    }
}
@Composable
private fun AgentWorkspaceSettings(viewModel: MainViewModel) {
    val appSettings by viewModel.settings.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        SettingsGroup {
            WorkingDirField(
                currentDir = appSettings.defaultWorkingDir,
                autoApprove = appSettings.autoApproveInWorkingDir,
                onDirChange = { viewModel.updateSettings(appSettings.copy(defaultWorkingDir = it)) },
                onAutoApproveChange = { viewModel.updateSettings(appSettings.copy(autoApproveInWorkingDir = it)) }
            )
        }
    }
}
@Composable
private fun AgentToolsSettings(viewModel: MainViewModel, onNavigate: (SettingsRoute) -> Unit) {
    val appSettings by viewModel.settings.collectAsState()
    var showShellNoConfirmWarning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var rootStatus by remember { mutableStateOf(RootChecker.lastStatus) }
    var rootChecking by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        SettingsGroup {
            // Главный переключатель подтверждений. Выключение снимает диалог
            // для всех опасных действий, поэтому рядом предупреждение, а не
            // тихий тумблер.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Спрашивать перед опасными действиями", "Ask before dangerous actions"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.confirmDangerous) {
                            tr("Удаление, запись, shell и запуск ждут подтверждения", "Delete, write, shell, and launches require approval")
                        } else {
                            tr("Не спрашивает вообще: всё выполняется сразу", "No prompts: all actions run immediately")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.confirmDangerous,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(confirmDangerous = it))
                    },
                    colors = runnerSwitchColors()
                )
            }
            if (!appSettings.confirmDangerous) {
                Surface(
                    color = StatusWarning.copy(alpha = 0.12f),
                    shape = RunnerShapes.small,
                    border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(11.dp),
                        verticalAlignment = Alignment.Top
                    ) {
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
                            text = tr(
                                "Агент будет удалять и перезаписывать файлы, выполнять команды " +
                                        "оболочки и запускать приложения без вопросов. Удаление и " +
                                        "перемещение уходят в журнал и их можно вернуть, а перезапись, " +
                                        "копирование и команды отменить нечем.",
                                "The agent will delete and overwrite files, run shell commands, " +
                                        "and launch apps without asking. Deletes and moves can be " +
                                        "undone from Trash, but overwrites, copies, and shell commands cannot."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            SettingsDivider()

            // Режим «только чтение»: жёсткая блокировка вместо подтверждений.
            // Нужен, когда агент работает с недоверенными файлами или на модели,
            // которая обучается на промптах, - тогда менять данные нельзя вообще.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Только чтение", "Read-only mode"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.readOnlyMode) {
                            tr("Агент только читает и анализирует: действия запрещены", "Agent can only read and analyze; changes are blocked")
                        } else {
                            tr("Выключено: агент может менять файлы", "Off: agent can modify files")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.readOnlyMode,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(readOnlyMode = it))
                    },
                    colors = runnerSwitchColors()
                )
            }
            if (appSettings.readOnlyMode) {
                Text(
                    text = tr(
                        "Удаление, запись, перемещение, архивы, shell, буфер и запуск " +
                                "приложений будут отклоняться без диалога. Чтение, поиск и " +
                                "аналитика работают как обычно.",
                        "Deletes, writes, moves, archives, shell, clipboard writes, and app " +
                                "launches are blocked automatically. Reading, searching, and " +
                                "analysis work normally."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                )
            }

            SettingsDivider()

            // Сухой прогон: сначала показать, что будет сделано, и только потом
            // делать. Стоит второго прогона, поэтому включается осознанно.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Сначала сухой прогон", "Dry run first"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.dryRunFirst) {
                            tr("Рискованные задачи агент сначала только описывает", "Agent previews risky tasks before making changes")
                        } else {
                            tr("Выключено: агент выполняет задачу сразу", "Off: agent executes tasks directly")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.dryRunFirst,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(dryRunFirst = it))
                    },
                    colors = runnerSwitchColors()
                )
            }
            if (appSettings.dryRunFirst) {
                Text(
                    text = tr(
                        "Агент прочитает и посчитает, но ничего не изменит, а затем " +
                                "предложит выполнить задачу. Касается только задач, меняющих " +
                                "данные: прогон удваивает расход запросов к провайдеру.",
                        "The agent inspects files without changing anything, then asks to " +
                                "apply the changes. Applies only to mutating tasks and uses " +
                                "roughly twice as many API requests."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                )
            }

            SettingsDivider()

            // Экономия лимита токенов. Схемы всех инструментов уходят в каждом
            // запросе, поэтому набор можно сузить до нужного.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Объявлять только нужные инструменты", "Prune unused tool schemas"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.pruneTools) {
                            tr("Набор сужается по плану, остальное подключается по ходу", "Sends only tools needed for the plan; loads more on demand")
                        } else {
                            tr("Выключено: в каждом запросе уходят все схемы", "Off: all tool schemas are sent with every request")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.pruneTools,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(pruneTools = it))
                    },
                    colors = runnerSwitchColors()
                )
            }
            if (appSettings.pruneTools) {
                Text(
                    text = tr(
                        "Схемы инструментов занимают заметную часть запроса, поэтому " +
                                "их список сужается до чтения и того, что назвал утверждённый " +
                                "план. Если понадобится что-то ещё, агент подключит это сам. " +
                                "Без плана список не сужается, иначе инструмента может " +
                                "не оказаться в нужный момент.",
                        "Tool schemas use a sizable share of input tokens, so only read " +
                                "tools and those mentioned in the approved plan are included. " +
                                "Extra tools are loaded on demand. Without a plan, all tools stay enabled."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Спрашивать каждый шаг", "Confirm every step"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.confirmEveryStep) {
                            tr("Спрашивать каждый шаг", "Ask before every step")
                        } else {
                            tr("Только опасные действия", "Dangerous actions only")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.confirmEveryStep,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(confirmEveryStep = it))
                    },
                    colors = runnerSwitchColors()
                )
            }
            if (appSettings.confirmEveryStep) {
                Text(
                    text = tr(
                        "Безопасные чтение и поиск тоже будут ждать подтверждения.",
                        "Safe read and search operations will also wait for approval."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                )
            }

            if (appSettings.approvedOperationSignatures.isNotEmpty()) {
                SettingsDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Запомненные разрешения", "Remembered approvals"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body
                        )
                        Text(
                            text = tr(
                                "Действий без повторного подтверждения: ${appSettings.approvedOperationSignatures.size}",
                                "Auto-approved actions: ${appSettings.approvedOperationSignatures.size}"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                    TextButton(
                        onClick = {
                            viewModel.updateSettings(
                                appSettings.copy(approvedOperationSignatures = emptySet())
                            )
                        }
                    ) {
                        Text(
                            text = tr("Забыть", "Clear"),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = TypeScale.label
                        )
                    }
                }
            }

            SettingsDivider()

            // Файловые инструменты заперты в /storage/emulated/0, а sh -c эту
            // песочницу обходит. По умолчанию обход выключен: команды вроде
            // df -h и ls /sdcard работают, а /data, /system и /proc - нет.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Shell вне памяти", "Shell outside storage"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.shellOutsideStorage) {
                            tr("Командам доступны любые пути", "Commands can access any path")
                        } else {
                            tr("Только внутри /storage/emulated/0", "Restricted to /storage/emulated/0")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.shellOutsideStorage,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(shellOutsideStorage = it))
                    },
                    colors = runnerSwitchColors()
                )
            }
            if (appSettings.shellOutsideStorage) {
                Text(
                    text = tr(
                        "Команды shell смогут читать системные разделы и данные других приложений. " +
                                "Включайте только для конкретной задачи.",
                        "Shell commands can access system partitions and other paths. " +
                                "Enable only when needed for a specific task."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                )
            }

            SettingsDivider()

            // Root - не «ещё один доступ», а принципиально другой уровень риска:
            // su обходит и песочницу путей, и права приложения, и именно так
            // произошёл инцидент со стиранием данных. Поэтому отдельный тумблер
            // и постоянная защита: pm clear, uninstall, wipe, mkfs и dd на
            // устройство запрещены даже при включённом root.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Root-команды (su)", "Root commands (su)"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.allowRootShell) {
                            tr("Каждое su-действие выполняется после подтверждения", "Every su command still requires confirmation")
                        } else {
                            tr("Команды с su отклоняются", "Commands using su are blocked")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.allowRootShell,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(allowRootShell = it))
                    },
                    colors = runnerSwitchColors()
                )
            }
            if (appSettings.allowRootShell) {
                Text(
                    text = tr(
                        "Команды с su получат права суперпользователя и смогут менять систему. " +
                                "Катастрофические команды (pm clear, uninstall, wipe, mkfs, запись на диск) " +
                                "заблокированы навсегда и при этом тумблере. Выключайте, когда доступ не нужен.",
                        "Commands using su run with superuser privileges and can modify the system. " +
                                "Destructive commands (pm clear, uninstall, wipe, mkfs, raw disk writes) " +
                                "remain permanently blocked. Turn off when not needed."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 4.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isRootUnchecked = rootStatus == "не проверялся" ||
                        rootStatus.equals("not checked", ignoreCase = true)
                val displayRootStatus = if (rootStatus == "не проверялся") {
                    tr("не проверялся", "not checked")
                } else {
                    rootStatus
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Статус root: $displayRootStatus", "Root status: $displayRootStatus"),
                        color = when {
                            rootStatus.contains("uid=0") -> StatusSuccess
                            !isRootUnchecked -> StatusWarning
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = TypeScale.caption
                    )
                    Text(
                        text = tr(
                            "Проверка запускает su -c id. Root-менеджер может показать запрос.",
                            "Runs su -c id. Your root manager may show a prompt."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.micro
                    )
                }
                TextButton(
                    enabled = !rootChecking,
                    onClick = {
                        rootChecking = true
                        scope.launch {
                            rootStatus = RootChecker.check()
                            rootChecking = false
                        }
                    }
                ) {
                    Text(
                        text = if (rootChecking) tr("Проверяю…", "Checking…") else tr("Проверить root", "Check root"),
                        fontSize = TypeScale.caption
                    )
                }
            }

            SettingsDivider()

            // Shell без подтверждения: отдельный тумблер, чтобы можно было
            // доверять командам, но оставить вопросы для удаления и записи.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Shell без подтверждения", "Run shell without confirmation"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body
                    )
                    Text(
                        text = if (appSettings.shellNoConfirm) {
                            tr("Команды выполняются сразу", "Commands run immediately")
                        } else {
                            tr("Каждая команда спрашивает разрешение", "Every command asks for approval")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.shellNoConfirm,
                    onCheckedChange = { checked ->
                        if (checked) {
                            showShellNoConfirmWarning = true
                        } else {
                            viewModel.updateSettings(
                                appSettings.copy(shellNoConfirm = false)
                            )
                        }
                    },
                    colors = runnerSwitchColors()
                )
            }
            if (appSettings.shellNoConfirm) {
                Text(
                    text = tr(
                        "Команды shell запускаются сразу, без шторки подтверждения. " +
                                "Абсолютные запреты (pm clear, удаление данных приложений), root-гейт, " +
                                "режим «только чтение» и сухой прогон остаются. Включайте только " +
                                "если понимаете риск.",
                        "Shell commands run immediately without an approval sheet. " +
                                "Hard blocks (pm clear, app data deletion), root gate, " +
                                "read-only mode, and dry run still apply. Enable only if you accept the risk."
                    ),
                    color = StatusWarning,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                )
            }

            SettingsDivider()

            // Журнал: что агент пытался выполнить в shell и чем это закончилось.
            // Нужен, чтобы разбирать инциденты по фактам, а не по памяти модели.
            SettingsRow(
                label = tr("Журнал команд", "Command log"),
                value = tr("выполненные и отклонённые", "executed & blocked"),
                onClick = { onNavigate(SettingsRoute.ShellLog) },
                icon = RunnerIcons.Terminal
            )
            SettingsDivider()
            SettingsRow(
                label = tr("Python-песочница", "Python sandbox"),
                value = pythonSandboxSummary(LocalContext.current),
                onClick = { onNavigate(SettingsRoute.PythonSandbox) },
                icon = RunnerIcons.Code
            )
        }

        BridgeSettings(viewModel, appSettings)

        WebSearchSettings(viewModel, appSettings)

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showShellNoConfirmWarning) {
        AlertDialog(
            onDismissRequest = { showShellNoConfirmWarning = false },
            title = { Text(tr("Выполнять shell без подтверждения?", "Run shell without confirmation?")) },
            text = {
                Text(
                    tr(
                        "Все shell-команды будут запускаться сразу. Запреты вроде pm clear " +
                                "и удаления данных приложений, root-команды, режим «только чтение» " +
                                "и сухой прогон остаются. Включайте, только если понимаете риск.",
                        "All shell commands will run immediately. Hard blocks like pm clear " +
                                "and app data deletion, root checks, read-only mode, and dry run " +
                                "still apply. Enable only if you understand the risk."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateSettings(appSettings.copy(shellNoConfirm = true))
                        showShellNoConfirmWarning = false
                    }
                ) {
                    Text(tr("Включить", "Enable"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showShellNoConfirmWarning = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

/**
 * Мосты в Termux и Shizuku. Это отдельный уровень доступа: команды уходят
 * не в песочницу Android, а в полноценное окружение Termux.
 */
@Composable
private fun BridgeSettings(
    viewModel: MainViewModel,
    appSettings: AppSettings
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var bridgeRefreshTick by remember { mutableStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                bridgeRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val termuxInstalled = remember(context, bridgeRefreshTick) { TermuxBridge.isInstalled(context) }
    val termuxPermission = remember(context, bridgeRefreshTick) { TermuxBridge.hasRunCommandPermission(context) }
    val termuxStatusText = remember(context, bridgeRefreshTick, AppLocale.isEnglish) { TermuxBridge.status(context) }
    val shizukuStatus by ShizukuBridge.status.collectAsState()
    LaunchedEffect(context, bridgeRefreshTick) {
        ShizukuBridge.refreshStatus(context)
    }
    val shizukuInstalled = shizukuStatus.installed
    val shizukuStatusText = remember(shizukuStatus, appSettings.termuxEnabled, termuxInstalled, AppLocale.isEnglish) {
        ShizukuBridge.formatUserFacingStatus(
            status = shizukuStatus,
            termuxFallbackAvailable = appSettings.termuxEnabled && termuxInstalled
        )
    }
    var showTermuxWarning by remember { mutableStateOf(false) }
    var showShizukuWarning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var termuxTesting by remember { mutableStateOf(false) }
    var shizukuTesting by remember { mutableStateOf(false) }

    fun launchPackage(packageName: String) {
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } else {
                Toast.makeText(context, tr("Приложение не найдено", "App not found"), Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(context, tr("Не удалось открыть приложение", "Could not open app"), Toast.LENGTH_SHORT).show()
        }
    }

    SettingsGroup(tr("Мосты и доступ", "Bridges & access")) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Termux-мост", "Termux bridge"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = termuxStatusText,
                        color = if (termuxInstalled && termuxPermission) {
                            StatusSuccess
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.termuxEnabled,
                    onCheckedChange = { checked ->
                        if (checked) {
                            showTermuxWarning = true
                        } else {
                            viewModel.updateSettings(
                                appSettings.copy(termuxEnabled = false)
                            )
                        }
                    },
                    colors = runnerSwitchColors()
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = tr(
                    "Даёт pkg, apt, python, ffmpeg и настоящий bash. Нужен Termux " +
                            "с F-Droid или GitHub, allow-external-apps=true в termux.properties " +
                            "и разрешение Runner «Run commands in Termux environment».",
                    "Provides pkg, apt, python, ffmpeg, and a full bash shell. Requires Termux " +
                            "from F-Droid or GitHub, allow-external-apps=true in termux.properties, " +
                            "and Runner's \"Run commands in Termux environment\" permission."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                lineHeight = 16.sp
            )
            AnimatedVisibility(
                visible = appSettings.termuxEnabled,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Text(
                    text = tr(
                        "Команды Termux могут ставить пакеты и менять файлы Termux " +
                                "и общей памяти. Абсолютные запреты и защита данных приложений " +
                                "всё равно действуют.",
                        "Termux commands can install packages and modify files in Termux " +
                                "and shared storage. Hard blocks and app data protections still apply."
                    ),
                    color = StatusWarning,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    enabled = !termuxTesting,
                    onClick = {
                        termuxTesting = true
                        scope.launch {
                            val result = TermuxBridge.run(
                                context,
                                "echo RUNNER_TERMUX_OK",
                                timeoutSeconds = 15
                            )
                            termuxTesting = false
                            Toast.makeText(
                                context,
                                if (result.contains("RUNNER_TERMUX_OK")) {
                                    tr("Termux-мост работает", "Termux bridge works")
                                } else {
                                    result.take(400)
                                },
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                ) {
                    Text(
                        text = if (termuxTesting) tr("Проверяю…", "Testing…") else tr("Проверить", "Test"),
                        fontSize = TypeScale.label
                    )
                }
                if (termuxInstalled) {
                    TextButton(onClick = { launchPackage(TermuxBridge.TERMUX_PACKAGE) }) {
                        Text(tr("Открыть Termux", "Open Termux"), fontSize = TypeScale.label)
                    }
                }
                TextButton(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                            Toast.makeText(
                                context,
                                tr("Откройте настройки приложения вручную", "Open app settings manually"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text(tr("Разрешения Runner", "App permissions"), fontSize = TypeScale.label)
                }
            }
        }

        SettingsDivider()

        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Shizuku-мост", "Shizuku bridge"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = shizukuStatusText,
                        color = when (shizukuStatus.state) {
                            ShizukuState.READY -> StatusSuccess
                            ShizukuState.PERMISSION_REQUIRED -> StatusWarning
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = TypeScale.caption
                    )
                }
                Switch(
                    checked = appSettings.shizukuEnabled,
                    onCheckedChange = { checked ->
                        if (checked) {
                            showShizukuWarning = true
                        } else {
                            ShizukuBridge.unbind(context)
                            viewModel.updateSettings(
                                appSettings.copy(shizukuEnabled = false)
                            )
                        }
                    },
                    colors = runnerSwitchColors()
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = tr(
                    "ADB-команды напрямую через Shizuku Binder API без Termux: " +
                            "pm, am, settings, cmd. Если прямой доступ не выдан, сохраняется " +
                            "резервный путь через rish в Termux.",
                    "Runs ADB commands directly via Shizuku Binder API without Termux: " +
                            "pm, am, settings, cmd. Falls back to rish in Termux if direct access isn't granted."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                lineHeight = 16.sp
            )
            AnimatedVisibility(
                visible = appSettings.shizukuEnabled,
                enter = MotionTokens.expandSectionEnter(),
                exit = MotionTokens.expandSectionExit()
            ) {
                Text(
                    text = tr(
                        "Команды выполняются с ADB-правами и могут менять системные " +
                                "настройки и приложения. Включайте только для конкретной задачи.",
                        "Commands run with ADB privileges and can modify system settings " +
                                "and apps. Enable only when needed."
                    ),
                    color = StatusWarning,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (shizukuStatus.state == ShizukuState.PERMISSION_REQUIRED) {
                    TextButton(
                        onClick = {
                            val requested = ShizukuBridge.requestPermission(context) { granted ->
                                bridgeRefreshTick++
                                Toast.makeText(
                                    context,
                                    if (granted) {
                                        tr("Доступ Shizuku выдан", "Shizuku access granted")
                                    } else {
                                        tr("Доступ Shizuku отклонён", "Shizuku access denied")
                                    },
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            if (!requested) {
                                Toast.makeText(
                                    context,
                                    tr(
                                        "Выдайте разрешение для Runner внутри приложения Shizuku",
                                        "Grant permission to Runner inside the Shizuku app"
                                    ),
                                    Toast.LENGTH_LONG
                                ).show()
                                launchPackage(ShizukuBridge.SHIZUKU_PACKAGE)
                            }
                        }
                    ) {
                        Text(tr("Выдать доступ", "Grant access"), fontSize = TypeScale.label)
                    }
                }
                TextButton(
                    enabled = !shizukuTesting,
                    onClick = {
                        shizukuTesting = true
                        scope.launch {
                            val result = ShizukuBridge.run(
                                context,
                                "id",
                                timeoutSeconds = 15,
                                termuxEnabled = appSettings.termuxEnabled
                            )
                            shizukuTesting = false
                            bridgeRefreshTick++
                            val modeHint = if (result.contains("Shizuku (rish)")) {
                                tr("через rish", "via rish")
                            } else {
                                tr("напрямую (Binder API)", "directly via Binder API")
                            }
                            Toast.makeText(
                                context,
                                if (result.contains("uid=")) {
                                    tr("Shizuku-мост работает $modeHint", "Shizuku bridge works $modeHint")
                                } else {
                                    result.take(400)
                                },
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                ) {
                    Text(
                        text = if (shizukuTesting) tr("Проверяю…", "Testing…") else tr("Проверить", "Test"),
                        fontSize = TypeScale.label
                    )
                }
                if (shizukuInstalled) {
                    TextButton(onClick = { launchPackage(ShizukuBridge.SHIZUKU_PACKAGE) }) {
                        Text(tr("Открыть Shizuku", "Open Shizuku"), fontSize = TypeScale.label)
                    }
                }
            }
        }
    }

    if (showTermuxWarning) {
        AlertDialog(
            onDismissRequest = { showTermuxWarning = false },
            title = { Text(tr("Включить Termux-мост?", "Enable Termux bridge?")) },
            text = {
                Text(
                    tr(
                        "Runner сможет выполнять команды в окружении Termux: pkg, apt, python, " +
                                "ffmpeg. Это не песочница Android, поэтому команды видят пакеты " +
                                "и файлы Termux. Нужны Termux с F-Droid или GitHub, " +
                                "allow-external-apps=true и разрешение Runner " +
                                "«Run commands in Termux environment».",
                        "Runner will be able to run commands inside Termux: pkg, apt, python, " +
                                "ffmpeg. This runs outside the Android sandbox and can access Termux " +
                                "packages and files. Requires Termux from F-Droid or GitHub, " +
                                "allow-external-apps=true, and the \"Run commands in Termux environment\" permission."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateSettings(appSettings.copy(termuxEnabled = true))
                        showTermuxWarning = false
                    }
                ) {
                    Text(tr("Включить", "Enable"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTermuxWarning = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }

    if (showShizukuWarning) {
        AlertDialog(
            onDismissRequest = { showShizukuWarning = false },
            title = { Text(tr("Включить Shizuku-мост?", "Enable Shizuku bridge?")) },
            text = {
                Text(
                    tr(
                        "Команды будут выполняться с ADB-правами напрямую через Shizuku Binder API " +
                                "(без Termux). Это даёт pm, am, settings, cmd и управление системой.",
                        "Commands will run with ADB privileges directly via Shizuku Binder API " +
                                "(without Termux). This enables pm, am, settings, cmd, and system controls."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateSettings(
                            appSettings.copy(shizukuEnabled = true)
                        )
                        showShizukuWarning = false
                        // Если сервис Shizuku уже запущен, сразу предложим выдать доступ в один тап.
                        val current = ShizukuBridge.refreshStatus(context)
                        if (current.state == ShizukuState.PERMISSION_REQUIRED) {
                            ShizukuBridge.requestPermission(context) {
                                bridgeRefreshTick++
                            }
                        }
                    }
                ) {
                    Text(tr("Включить", "Enable"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showShizukuWarning = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

/**
 * Настройка веб-поиска. Без ключа работает DuckDuckGo; ключ Tavily делает
 * результаты стабильнее. Ключ хранится в зашифрованном виде.
 */
@Composable
private fun WebSearchSettings(
    viewModel: MainViewModel,
    appSettings: AppSettings
) {
    var keyDraft by remember(appSettings.webSearchApiKey) {
        mutableStateOf(appSettings.webSearchApiKey)
    }
    var keyVisible by remember { mutableStateOf(false) }
    val hasChanges = keyDraft.trim() != appSettings.webSearchApiKey

    SettingsGroup(tr("Веб-поиск", "Web search")) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = RunnerIcons.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr("Поиск в интернете", "Internet search"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr(
                    "Агент ищет и читает страницы в интернете. " +
                            "Без настройки используется DuckDuckGo. Ключ Tavily (1000 запросов " +
                            "в месяц бесплатно) делает выдачу стабильнее.",
                    "Lets the agent search and read web pages. Uses DuckDuckGo by default. " +
                            "A Tavily API key (1,000 free searches/month) improves reliability."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                lineHeight = 16.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(tr("Ключ Tavily (необязательно)", "Tavily API key (optional)"), fontSize = TypeScale.label) },
                placeholder = { Text("tvly-…", fontSize = TypeScale.label) },
                singleLine = true,
                visualTransformation = if (keyVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { keyVisible = !keyVisible }) {
                        Icon(
                            imageVector = if (keyVisible) {
                                RunnerIcons.VisibilityOff
                            } else {
                                RunnerIcons.Visibility
                            },
                            contentDescription = if (keyVisible) {
                                tr("Скрыть ключ", "Hide key")
                            } else {
                                tr("Показать ключ", "Show key")
                            },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                },
                shape = RunnerShapes.small
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr(
                        "Ключ шифруется на устройстве и никуда не уходит.",
                        "Encrypted on this device and never shared."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    modifier = Modifier.weight(1f)
                )
                if (appSettings.webSearchApiKey.isNotBlank()) {
                    TextButton(
                        onClick = {
                            keyDraft = ""
                            viewModel.updateSettings(
                                appSettings.copy(webSearchApiKey = "")
                            )
                        }
                    ) {
                        Text(
                            text = tr("Убрать", "Remove"),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = TypeScale.label
                        )
                    }
                }
                TextButton(
                    onClick = {
                        viewModel.updateSettings(
                            appSettings.copy(webSearchApiKey = keyDraft.trim())
                        )
                    },
                    enabled = hasChanges
                ) {
                    Text(tr("Сохранить", "Save"), fontSize = TypeScale.label)
                }
            }
        }
    }
}

/**
 * Журнал обратимых операций: что в нём лежит, сколько хранить и как откатить.
 *
 * Раздел появился вместе с обратимым удалением, а затем в него добавились
 * перемещения: у них файлы не теряются, но разложенное агентом по папкам
 * руками уже не собрать. Срок хранения - обещание, которое должно где-то
 * проверяться, а размер нужно видеть: иначе корзина тихо занимает память,
 * которую пользователь считает свободной.
 */
@Composable
private fun TrashSettings(viewModel: MainViewModel, onNavigate: (SettingsRoute) -> Unit) {
    val trash by viewModel.trashState.collectAsState()
    val appSettings by viewModel.settings.collectAsState()
    var confirmEmpty by remember { mutableStateOf(false) }

    // Содержимое корзины меняется только действиями пользователя, поэтому
    // читаем его при входе на экран, а не держим в постоянном наблюдателе.
    LaunchedEffect(Unit) { viewModel.refreshTrash() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            color = StatusWarning.copy(alpha = 0.10f),
            shape = RunnerShapes.small,
            border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.30f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(11.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = RunnerIcons.Warning,
                    contentDescription = null,
                    tint = StatusWarning,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(9.dp))
                Text(
                    text = tr(
                        "Удаление и перемещение обратимы. Удалённое занимает место, " +
                                "пока его не вернут или не очистят; перемещённое просто лежит " +
                                "на новом месте.",
                        "Deletes and moves are reversible. Deleted items use storage until " +
                                "restored or emptied; moved files stay in their new locations."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
            }
        }

        SettingsGroup {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = RunnerIcons.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Корзина", "Trash"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = when {
                        trash.loading -> tr("Читаю журнал…", "Loading trash…")
                        trash.count == 0 -> tr(
                            "Пусто. Здесь будут появляться удалённое, перемещённое и перезаписанное.",
                            "Empty. Deleted, moved, and overwritten files will appear here."
                        )
                        else -> buildString {
                            append(tr("Удалено: ${trash.deletions.size}", "Deleted: ${trash.deletions.size}"))
                            if (trash.totalBytes > 0) {
                                append(" (")
                                append(ToolDispatcher.formatFileSize(trash.totalBytes))
                                append(")")
                            }
                            append(tr(" · Перемещено: ${trash.moves.size}", " · Moved: ${trash.moves.size}"))
                            if (trash.overwrites.isNotEmpty()) {
                                append(tr(" · Перезаписано: ${trash.overwrites.size}", " · Overwritten: ${trash.overwrites.size}"))
                            }
                        }
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
            }

            SettingsDivider()

            SettingsRow(
                label = tr("Список записей", "Items"),
                value = if (trash.count == 0) {
                    tr("пусто", "empty")
                } else {
                    formatEntriesCount(trash.count)
                },
                onClick = { onNavigate(SettingsRoute.Trash) },
                icon = RunnerIcons.Undo
            )

            SettingsDivider()

            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Хранить записи", "Retention period"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedChips(
                    options = AppSettings.TRASH_RETENTION_PRESETS.map { days ->
                        days to if (days == 0) tr("Всегда", "Forever") else tr("$days д", "${days}d")
                    },
                    selected = appSettings.trashRetentionDays,
                    onSelect = { days ->
                        viewModel.updateSettings(appSettings.copy(trashRetentionDays = days))
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = tr(
                        "По истечении срока записи исчезают при следующем запуске. " +
                                "Удалённое и перезаписанное стирается безвозвратно, " +
                                "а перемещённое теряет возможность откатить.",
                        "Expired entries are cleared on next launch. Deleted and overwritten " +
                                "files are permanently removed, and moves can no longer be undone."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }

            SettingsDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = { viewModel.restoreAllFromTrash() },
                    enabled = trash.count > 0,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = RunnerIcons.Undo,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Вернуть всё", "Restore all"), fontSize = TypeScale.label)
                }
                TextButton(
                    onClick = { confirmEmpty = true },
                    enabled = trash.count > 0,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = tr("Очистить", "Empty"),
                        fontSize = TypeScale.label,
                        color = if (trash.count > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }
            }
        }
    }

    // Очистка корзины - единственное безвозвратное действие в приложении,
    // поэтому спрашиваем подтверждение, а не делаем по одному тапу.
    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(tr("Очистить корзину?", "Empty trash?")) },
            text = {
                Text(
                    tr(
                        "Удалённое и старые версии перезаписанных файлов будут стёрты навсегда, " +
                                "вернуть их больше не получится. " +
                                "Сейчас в корзине ${PluralUtils.files(trash.deletedFileCount)} " +
                                "общим размером ${ToolDispatcher.formatFileSize(trash.totalBytes)}.\n\n" +
                                "Файлы, которые агент переместил, останутся на своих новых " +
                                "местах, но откатить эти перемещения станет нельзя.",
                        "Deleted files and previous versions of overwritten files will be " +
                                "permanently erased. Trash currently holds ${formatFilesCount(trash.deletedFileCount)} " +
                                "totaling ${ToolDispatcher.formatFileSize(trash.totalBytes)}.\n\n" +
                                "Moved files will remain in their new locations, but those moves " +
                                "can no longer be undone."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEmpty = false
                        viewModel.emptyTrash()
                    }
                ) {
                    Text(tr("Удалить навсегда", "Delete permanently"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

/**
 * Список записей журнала: что именно удалено и перемещено, когда и откуда,
 * с возможностью вернуть по одной.
 *
 * Раньше в настройках был только счётчик - по нему нельзя понять, что лежит
 * в корзине, а значит и решить, возвращать ли.
 */
@Composable
private fun TrashListScreen(viewModel: MainViewModel) {
    val trash by viewModel.trashState.collectAsState()
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmRestoreAll by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refreshTrash() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when {
            trash.loading -> Text(
                text = tr("Читаю журнал…", "Loading trash…"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.label
            )

            trash.count == 0 -> Text(
                text = tr(
                    "Журнал пуст. Удалённое, перемещённое и перезаписанное будет появляться здесь.",
                    "Trash is empty. Deleted, moved, and overwritten files will appear here."
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.label,
                lineHeight = 18.sp
            )

            else -> {
                Text(
                    text = buildString {
                        append(tr("Удалено: ${trash.deletions.size}", "Deleted: ${trash.deletions.size}"))
                        if (trash.totalBytes > 0) {
                            append(" (")
                            append(ToolDispatcher.formatFileSize(trash.totalBytes))
                            append(")")
                        }
                        append(tr(" · Перемещено: ${trash.moves.size}", " · Moved: ${trash.moves.size}"))
                        if (trash.overwrites.isNotEmpty()) {
                            append(tr(" · Перезаписано: ${trash.overwrites.size}", " · Overwritten: ${trash.overwrites.size}"))
                        }
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )

                SettingsGroup {
                    trash.entries.forEachIndexed { index, entry ->
                        if (index > 0) SettingsDivider()
                        TrashEntryRow(entry) { viewModel.restoreFromTrash(entry.id) }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = { confirmRestoreAll = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("Вернуть всё", "Restore all"), fontSize = TypeScale.label)
                    }
                    TextButton(
                        onClick = { confirmEmpty = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = tr("Очистить", "Empty"),
                            fontSize = TypeScale.label,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (confirmRestoreAll) {
        AlertDialog(
            onDismissRequest = { confirmRestoreAll = false },
            title = { Text(tr("Вернуть всё?", "Restore all?")) },
            text = {
                Text(
                    tr(
                        "Удалённое вернётся на исходные места, перемещённое отправится обратно туда, " +
                                "откуда его взяли, а файлы с перезаписью получат обратно прежнее " +
                                "содержимое. Если место занято, файл получит новое имя.",
                        "Deleted files will return to their original paths, moved files will " +
                                "move back, and overwritten files will recover their previous " +
                                "contents. If a path is already taken, the restored file gets a new name."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRestoreAll = false
                        viewModel.restoreAllFromTrash()
                    }
                ) {
                    Text(tr("Вернуть", "Restore"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestoreAll = false }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(tr("Очистить журнал?", "Empty trash?")) },
            text = {
                Text(
                    tr(
                        "Удалённое и старые версии перезаписанных файлов будут стёрты " +
                                "навсегда, вернуть их больше не получится. Перемещённые файлы " +
                                "останутся на новых местах, но откатить эти перемещения станет нельзя.",
                        "Deleted files and previous versions of overwritten files will be " +
                                "permanently erased. Moved files will remain in their new locations, " +
                                "but those moves can no longer be undone."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEmpty = false
                        viewModel.emptyTrash()
                    }
                ) {
                    Text(tr("Удалить навсегда", "Delete permanently"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }
}

/**
 * Журнал shell-команд: что агент пытался выполнить и чем это закончилось.
 *
 * Появился после инцидента со стиранием данных приложений: разбираться было
 * нечем - выполненные команды нигде не сохранялись. Показывает и отказы:
 * попытка опасной команды - такой же факт, как её выполнение.
 */
@Composable
private fun ShellLogScreen() {
    val context = LocalContext.current
    // Читаем при входе и по кнопке обновления: изменения приходят от действий
    // агента, а наблюдателя за файлом в проекте нет.
    var entries by remember { mutableStateOf(ShellLog.read(context)) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = tr(
                "Что агент пытался выполнить в shell и чем это закончилось. " +
                        "Хранятся последние 100 записей; файл не покидает устройство.",
                "Commands the agent ran or attempted in shell, with their outcomes. " +
                        "Keeps the last 100 entries locally on this device."
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.caption,
            lineHeight = 17.sp
        )

        if (entries.isEmpty()) {
            Text(
                text = tr("Журнал пуст.", "Log is empty."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.label
            )
        } else {
            SettingsGroup {
                entries.forEach { entry ->
                    Text(
                        text = entry,
                        color = if (
                            entry.contains("ОТКАЗ") ||
                            entry.contains("DENIED", ignoreCase = true) ||
                            entry.contains("BLOCKED", ignoreCase = true)
                        ) {
                            StatusWarning
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontSize = TypeScale.caption,
                        lineHeight = 16.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = { entries = ShellLog.read(context) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(tr("Обновить", "Refresh"), fontSize = TypeScale.label)
                }
                TextButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = tr("Очистить", "Clear"),
                        fontSize = TypeScale.label,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(tr("Очистить журнал?", "Clear log?")) },
            text = {
                Text(
                    tr(
                        "Записи о командах будут стёрты. Это только следы выполнения: " +
                                "сами операции и корзина не затрагиваются.",
                        "Command log entries will be cleared. This only removes the log; " +
                                "executed operations and Trash are not affected."
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        ShellLog.clear(context)
                        entries = emptyList()
                    }
                ) {
                    Text(tr("Очистить", "Clear"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }
}

/** Одна запись журнала: вид операции, имя объекта, когда и откуда. */
@Composable
private fun TrashEntryRow(entry: TrashStore.TrashEntry, onRestore: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when (entry.kind) {
                    TrashStore.EntryKind.MOVE -> tr("ПЕРЕМЕЩЕНИЕ", "MOVE")
                    TrashStore.EntryKind.OVERWRITE -> tr("ПЕРЕЗАПИСЬ", "OVERWRITE")
                    TrashStore.EntryKind.DELETE -> tr("УДАЛЕНИЕ", "DELETE")
                },
                color = if (entry.isMove) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                fontSize = TypeScale.micro,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = trashEntryTitle(entry),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = trashEntrySubtitle(entry),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onRestore) {
            Text(tr("Вернуть", "Restore"), fontSize = TypeScale.label)
        }
    }
}

private fun trashEntryTitle(entry: TrashStore.TrashEntry): String =
    if (entry.items.size == 1) {
        entry.items.first().name
    } else {
        formatObjectsCount(entry.items.size)
    }

private fun trashEntrySubtitle(entry: TrashStore.TrashEntry): String {
    val first = entry.items.firstOrNull() ?: return TrashStore.formatDate(entry.at)
    val date = TrashStore.formatDate(entry.at)

    if (entry.isOverwrite) {
        return if (entry.items.size == 1) {
            tr(
                "$date · версия до перезаписи · ${folderOf(first.originalPath)}",
                "$date · backup before overwrite · ${folderOf(first.originalPath)}"
            )
        } else {
            tr("$date · старые версии файлов", "$date · previous file versions")
        }
    }
    if (!entry.isMove) {
        return if (entry.items.size == 1) {
            tr("$date · из ${folderOf(first.originalPath)}", "$date · from ${folderOf(first.originalPath)}")
        } else {
            tr("$date · из разных папок", "$date · from multiple folders")
        }
    }
    return if (entry.items.size == 1) {
        "$date · ${folderOf(first.originalPath)} → ${folderOf(first.currentPath)}"
    } else {
        tr("$date · разложено по папкам", "$date · organized into folders")
    }
}

/** Папка пути без java.io.File: нужен только текст до последнего слэша. */
private fun folderOf(path: String): String {
    val cut = path.lastIndexOf('/')
    if (cut <= 0) return path
    return path.substring(0, cut)
}

/**
 * Профили системных инструкций: переключение между пресетами («Краткий», «Подробный», «Осторожный»)
 * в 1 тап, редактирование инструкций и создание собственных профилей.
 */
@Composable
private fun InstructionProfilesField(
    viewModel: MainViewModel,
    appSettings: AppSettings
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newProfileTitle by remember { mutableStateOf("") }
    var newProfileInstructions by remember { mutableStateOf("") }

    val activeProfile = appSettings.instructionProfiles.firstOrNull { it.id == appSettings.activeInstructionProfileId }
        ?: appSettings.instructionProfiles.firstOrNull()
        ?: AppSettings.DEFAULT_PROFILES.first()
    val defaultBuiltInInstructions = AppSettings.DEFAULT_PROFILES
        .firstOrNull { it.id == activeProfile.id }
        ?.instructions
    val displayedInstructions = if (
        activeProfile.isBuiltIn &&
        defaultBuiltInInstructions != null &&
        activeProfile.instructions == defaultBuiltInInstructions
    ) {
        activeProfile.localizedInstructions()
    } else {
        activeProfile.instructions
    }

    Column(modifier = Modifier.padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = tr("Профили инструкций", "Instruction profiles"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = tr("Быстрое переключение поведения агента", "Quickly switch agent behavior"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }
            if (displayedInstructions.isNotBlank()) {
                TextButton(
                    onClick = { viewModel.updateActiveProfileInstructions("") },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = tr("Очистить", "Clear"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.label
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Ряд профилей: чипы пресетов и кнопка создания
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            appSettings.instructionProfiles.forEach { profile ->
                val isSelected = profile.id == appSettings.activeInstructionProfileId
                val border = if (isSelected) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
                val bgColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                }
                val textColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }

                Surface(
                    shape = RunnerShapes.large,
                    color = bgColor,
                    border = border,
                    modifier = Modifier.bounceClick { viewModel.selectInstructionProfile(profile.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = profile.localizedTitle(),
                            fontSize = TypeScale.label,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = textColor
                        )
                        if (!profile.isBuiltIn && isSelected) {
                            Icon(
                                imageVector = RunnerIcons.Close,
                                contentDescription = tr("Удалить профиль", "Delete profile"),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { viewModel.deleteInstructionProfile(profile.id) }
                            )
                        }
                    }
                }
            }

            // Кнопка "+ Новый"
            Surface(
                shape = RunnerShapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.bounceClick { showCreateDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = RunnerIcons.Add,
                        contentDescription = tr("Новый профиль", "New profile"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = tr("Новый", "New"),
                        fontSize = TypeScale.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Поле ввода инструкций активного профиля
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RunnerShapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    RunnerShapes.small
                )
        ) {
            BasicTextField(
                value = displayedInstructions,
                onValueChange = { viewModel.updateActiveProfileInstructions(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 96.dp)
                    .padding(12.dp),
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    lineHeight = 19.sp
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { innerTextField ->
                    if (displayedInstructions.isEmpty()) {
                        Text(
                            text = when (activeProfile.id) {
                                "standard" -> tr(
                                    "Без дополнительных инструкций. Задайте свои правила, если нужно…",
                                    "No extra instructions. Add custom rules if needed…"
                                )
                                "brief" -> tr(
                                    "Отвечает коротко и по делу, без вступлений…",
                                    "Replies concisely and straight to the point…"
                                )
                                "detailed" -> tr(
                                    "Объясняет шаги и ход рассуждений…",
                                    "Explains steps and reasoning in detail…"
                                )
                                "cautious" -> tr(
                                    "Переспрашивает перед действиями…",
                                    "Double-checks and warns before taking actions…"
                                )
                                else -> tr(
                                    "Инструкции для профиля «${activeProfile.localizedTitle()}»…",
                                    "Instructions for \"${activeProfile.localizedTitle()}\"…"
                                )
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            fontSize = TypeScale.label,
                            lineHeight = 19.sp
                        )
                    }
                    innerTextField()
                }
            )
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                newProfileTitle = ""
                newProfileInstructions = ""
            },
            title = { Text(tr("Новый профиль инструкций", "New instruction profile")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newProfileTitle,
                        onValueChange = { newProfileTitle = it },
                        label = { Text(tr("Название профиля", "Profile name")) },
                        placeholder = { Text(tr("Например: Кодинг / Переводчик / Эксперт", "e.g. Coding / Translator / Reviewer")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newProfileInstructions,
                        onValueChange = { newProfileInstructions = it },
                        label = { Text(tr("Инструкции", "Instructions")) },
                        placeholder = { Text(tr("Правила и стиль поведения агента…", "Rules and behavior style for the agent…")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 80.dp),
                        maxLines = 6
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newProfileTitle.isNotBlank()) {
                            viewModel.addInstructionProfile(newProfileTitle, newProfileInstructions)
                            showCreateDialog = false
                            newProfileTitle = ""
                            newProfileInstructions = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text(tr("Создать", "Create"))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    newProfileTitle = ""
                    newProfileInstructions = ""
                }) {
                    Text(tr("Отмена", "Cancel"))
                }
            }
        )
    }
}

@Composable
private fun TtsSettingsCard(
    viewModel: MainViewModel,
    appSettings: AppSettings
) {
    val availableVoices by viewModel.availableVoices.collectAsState()

    SettingsGroup(tr("Голос и диктовка", "Voice & dictation")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Полировать диктовку моделью", "Polish dictation with model"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body
                )
                Text(
                    text = if (appSettings.voicePolishWithModel) {
                        tr(
                            "После завершения записи текущая модель уточнит пунктуацию",
                            "Active model refines punctuation after recording finishes"
                        )
                    } else {
                        tr(
                            "Непрерывная запись и базовая пунктуация работают локально",
                            "Continuous recording and basic punctuation run locally"
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }
            Switch(
                checked = appSettings.voicePolishWithModel,
                onCheckedChange = {
                    viewModel.updateSettings(appSettings.copy(voicePolishWithModel = it))
                },
                colors = runnerSwitchColors()
            )
        }

        SettingsDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Озвучивать ответы голосом (TTS)", "Read responses aloud (TTS)"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body
                )
                Text(
                    text = if (appSettings.autoSpeakResponses) {
                        tr("Агент автоматически читает ответы вслух", "Automatically reads responses aloud")
                    } else {
                        tr("Озвучка только по кнопке у сообщений", "Read aloud only when tapping the message button")
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }
            Switch(
                checked = appSettings.autoSpeakResponses,
                onCheckedChange = {
                    viewModel.updateSettings(appSettings.copy(autoSpeakResponses = it))
                },
                colors = runnerSwitchColors()
            )
        }

        SettingsDivider()

        // Скорость речи
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = tr("Скорость речи", "Speech rate"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.body,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(10.dp))
            SegmentedChips(
                options = AppSettings.TTS_SPEED_PRESETS.map { speed ->
                    speed to "${speed}x"
                },
                selected = appSettings.ttsSpeed,
                onSelect = {
                    viewModel.updateSettings(appSettings.copy(ttsSpeed = it))
                }
            )
        }

        SettingsDivider()

        // Высота тона речи
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = tr("Высота тона речи", "Speech pitch"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.body,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(10.dp))
            SegmentedChips(
                options = listOf(
                    0.8f to tr("Низкий", "Low"),
                    1.0f to tr("Обычный", "Normal"),
                    1.2f to tr("Высокий", "High")
                ),
                selected = appSettings.ttsPitch,
                onSelect = {
                    viewModel.updateSettings(appSettings.copy(ttsPitch = it))
                }
            )
        }

        // Выбор системного голоса (если доступен список)
        if (availableVoices.isNotEmpty()) {
            SettingsDivider()
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = tr("Голос озвучки", "Voice"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isDefSelected = appSettings.ttsVoiceName.isBlank()
                    Surface(
                        shape = RunnerShapes.large,
                        color = if (isDefSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = if (isDefSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.bounceClick { viewModel.updateSettings(appSettings.copy(ttsVoiceName = "")) }
                    ) {
                        Text(
                            text = tr("По умолчанию", "Default"),
                            fontSize = TypeScale.caption,
                            color = if (isDefSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    availableVoices.forEach { voice ->
                        val isSelected = appSettings.ttsVoiceName == voice.name
                        Surface(
                            shape = RunnerShapes.large,
                            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.bounceClick { viewModel.updateSettings(appSettings.copy(ttsVoiceName = voice.name)) }
                        ) {
                            Text(
                                text = voice.displayName,
                                fontSize = TypeScale.caption,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        SettingsDivider()

        // Кнопка «Прослушать пример»
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr("Проверить звучание", "Test voice"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label
            )
            val previewInteractionSource = remember { MutableInteractionSource() }
            OutlinedButton(
                onClick = { viewModel.previewTtsVoice() },
                interactionSource = previewInteractionSource,
                modifier = Modifier.bounceOnPress(previewInteractionSource),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = RunnerIcons.VolumeUp,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Слушать пример", "Play sample"), fontSize = TypeScale.label)
            }
        }
    }
}

@Composable
private fun VibrationSettingsCard(
    viewModel: MainViewModel,
    appSettings: AppSettings
) {
    val context = LocalContext.current
    SettingsGroup(tr("Вибрация и тактильный отклик", "Haptics & vibration")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Тактильный отклик (вибрация)", "Haptic feedback"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body
                )
                Text(
                    text = if (appSettings.hapticEnabled) {
                        tr("Вибрация включена для ключевых событий", "Enabled for key actions and events")
                    } else {
                        tr("Вибрация полностью отключена", "Completely turned off")
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption
                )
            }
            Switch(
                checked = appSettings.hapticEnabled,
                onCheckedChange = {
                    viewModel.updateSettings(appSettings.copy(hapticEnabled = it))
                    if (it) viewModel.testHaptic(appSettings.hapticIntensity)
                },
                colors = runnerSwitchColors()
            )
        }

        SettingsDivider()
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = tr("Сила вибрации", "Intensity"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.body,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(10.dp))
            SegmentedChips(
                options = listOf(
                    1 to tr("Слабая", "Light"),
                    2 to tr("Средняя", "Medium"),
                    3 to tr("Сильная", "Strong")
                ),
                selected = appSettings.hapticIntensity,
                onSelect = {
                    if (!appSettings.hapticEnabled) {
                        viewModel.updateSettings(appSettings.copy(hapticEnabled = true, hapticIntensity = it))
                    } else {
                        viewModel.updateSettings(appSettings.copy(hapticIntensity = it))
                    }
                    viewModel.testHaptic(it)
                }
            )
            Spacer(modifier = Modifier.height(12.dp))
            var isHapticTestRunning by remember { mutableStateOf(false) }
            LaunchedEffect(isHapticTestRunning) {
                if (isHapticTestRunning) {
                    kotlinx.coroutines.delay(3000L)
                    isHapticTestRunning = false
                }
            }
            Button(
                onClick = {
                    if (isHapticTestRunning) {
                        viewModel.stopHapticTest()
                        isHapticTestRunning = false
                    } else {
                        if (!appSettings.hapticEnabled) {
                            viewModel.updateSettings(appSettings.copy(hapticEnabled = true))
                        }
                        val hasVib = viewModel.hapticManager.hasVibrator()
                        if (hasVib) {
                            Toast.makeText(
                                context,
                                tr("Тест вибрации запущен (3 сек)…", "Testing vibration (3s)…"),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                tr("На устройстве нет вибромотора", "This device has no vibrator"),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        viewModel.testHaptic3Seconds(appSettings.hapticIntensity)
                        isHapticTestRunning = true
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RunnerShapes.small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isHapticTestRunning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (isHapticTestRunning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.primary
                ),
                border = BorderStroke(0.6.dp, if (isHapticTestRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            ) {
                Text(
                    text = if (isHapticTestRunning) {
                        tr("Остановить тест вибрации", "Stop vibration test")
                    } else {
                        tr("Тест вибрации (3 сек)", "Test vibration (3s)")
                    },
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (appSettings.hapticEnabled) {
            SettingsDivider()

            Text(
                text = tr("События для вибрации", "Haptic events"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 4.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Отправка сообщения", "Message sent"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = appSettings.hapticOnSend,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(hapticOnSend = it))
                        if (it) viewModel.testHaptic(appSettings.hapticIntensity)
                    },
                    colors = runnerSwitchColors()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Завершение задачи", "Task completed"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = appSettings.hapticOnComplete,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(hapticOnComplete = it))
                        if (it) viewModel.testHaptic(appSettings.hapticIntensity)
                    },
                    colors = runnerSwitchColors()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Запрос подтверждения (план или операция)", "Approval prompt (plan or action)"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = appSettings.hapticOnConfirm,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(hapticOnConfirm = it))
                        if (it) viewModel.testHaptic(appSettings.hapticIntensity)
                    },
                    colors = runnerSwitchColors()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Ошибка при выполнении", "Execution error"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = appSettings.hapticOnError,
                    onCheckedChange = {
                        viewModel.updateSettings(appSettings.copy(hapticOnError = it))
                        if (it) viewModel.testHaptic(appSettings.hapticIntensity)
                    },
                    colors = runnerSwitchColors()
                )
            }
        }
    }
}

@Composable
private fun WorkingDirField(
    currentDir: String,
    autoApprove: Boolean,
    onDirChange: (String) -> Unit,
    onAutoApproveChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var showManualPathDialog by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val resolved = StoragePathUtils.uriToStoragePath(uri)
            if (resolved != null) {
                onDirChange(resolved)
            } else {
                Toast.makeText(
                    context,
                    tr(
                        "Не удалось определить путь к папке. Выберите папку в основной памяти или введите путь вручную.",
                        "Could not resolve folder path. Pick a folder in primary storage or enter the path manually."
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Column(modifier = Modifier.padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Рабочая папка проекта", "Project working folder"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = if (currentDir.isNotBlank()) {
                        currentDir
                    } else {
                        tr("Не выбрана (/storage/emulated/0)", "Not set (/storage/emulated/0)")
                    },
                    color = if (currentDir.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    fontFamily = if (currentDir.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (currentDir.isNotBlank()) {
                IconButton(
                    onClick = { onDirChange("") },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = RunnerIcons.Close,
                        contentDescription = tr("Сбросить папку", "Reset folder"),
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { folderPickerLauncher.launch(null) },
                modifier = Modifier.weight(1f),
                shape = RunnerShapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = RunnerIcons.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Обзор…", "Browse…"),
                    fontSize = TypeScale.label,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            OutlinedButton(
                onClick = { showManualPathDialog = true },
                modifier = Modifier.weight(1f),
                shape = RunnerShapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = RunnerIcons.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Ввести путь", "Enter path"),
                    fontSize = TypeScale.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = tr(
                "Агент считает эту папку корневой для проекта: относительные пути резолвятся от неё, а команды shell выполняются внутри неё.",
                "Used as the project root: relative paths resolve from here and shell commands run inside this folder."
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = TypeScale.caption
        )

        if (currentDir.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RunnerShapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = tr("Автономный режим в папке", "Auto-approve in folder"),
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "Не запрашивать подтверждения на операции внутри этой папки",
                            "Skip confirmation prompts for operations inside this folder"
                        ),
                        fontSize = TypeScale.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoApprove,
                    onCheckedChange = onAutoApproveChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
    }

    if (showManualPathDialog) {
        var manualPath by remember { mutableStateOf(currentDir) }
        AlertDialog(
            onDismissRequest = { showManualPathDialog = false },
            title = {
                Text(
                    text = tr("Путь к рабочей папке", "Working folder path"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column {
                    Text(
                        text = tr("Укажите путь внутри /storage/emulated/0", "Enter a path inside /storage/emulated/0"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.label
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualPath,
                        onValueChange = { manualPath = it },
                        singleLine = true,
                        placeholder = { Text("/storage/emulated/0/Projects/MyApp", fontSize = TypeScale.caption) },
                        textStyle = TextStyle(fontSize = TypeScale.label, fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDirChange(manualPath.trim())
                        showManualPathDialog = false
                    }
                ) {
                    Text(tr("Сохранить", "Save"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualPathDialog = false }) {
                    Text(tr("Отмена", "Cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RunnerShapes.large
        )
    }
}

/**
 * Компактный сегментный переключатель: равные сегменты, выбранный залит
 * сплошным primary с текстом onPrimary. Раньше активный отличался только
 * тонкой рамкой и оттенком 14% - на свету было не понять, что включено.
 */
@Composable
private fun <T> SegmentedChips(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    isEnabled: (T) -> Boolean = { true }
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val enabled = isEnabled(value)
            val shape = RunnerShapes.small

            // Перетекание цвета вместо рывка: переключатель читается как один
            // контрол, а не как набор независимых кнопок
            val background by animateColorAsState(
                targetValue = when {
                    !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.3f)
                    active -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
                },
                animationSpec = MotionTokens.effectsFast(),
                label = "segment_background"
            )
            val labelColor by animateColorAsState(
                targetValue = when {
                    !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    active -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = MotionTokens.effectsFast(),
                label = "segment_label"
            )
            val borderColor by animateColorAsState(
                targetValue = when {
                    !enabled -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
                    active -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                },
                animationSpec = MotionTokens.effectsFast(),
                label = "segment_border"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = accessibleMinHeight())
                    .clip(shape)
                    .background(background)
                    .border(BorderStroke(1.dp, borderColor), shape)
                    .clickable(enabled = enabled) { onSelect(value) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = labelColor,
                    fontSize = TypeScale.caption,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Единый слайдер настроек: трек 3dp с засечками по шагам, бегунок 14dp
 * с кольцом цвета фона, снизу - границы диапазона и текущее значение по центру.
 *
 * Раньше температура и лимит шагов выглядели по-разному (гладкая полоска против
 * засечек, значение сбоку против подписи снизу), хотя это один и тот же контрол.
 */
@Composable
private fun SettingSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: (Float) -> String,
    endDecimals: Int = 0
) {
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val intervals = (steps + 1).coerceAtLeast(1)
    val stepSize = span / intervals
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val thumbSize = 14.dp
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    fun snap(raw: Float): Float {
        val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
        val snapped = valueRange.start +
                Math.round((clamped - valueRange.start) / stepSize) * stepSize
        return snapped.coerceIn(valueRange.start, valueRange.endInclusive)
    }

    fun formatEnd(edge: Float): String =
        String.format(Locale.US, "%.${endDecimals}f", edge)

    Column(modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .pointerInput(valueRange, steps) {
                    val trackWidth = size.width.toFloat().coerceAtLeast(1f)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        currentOnValueChange(
                            snap(valueRange.start + (down.position.x / trackWidth) * span)
                        )
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            currentOnValueChange(
                                snap(valueRange.start + (change.position.x / trackWidth) * span)
                            )
                            change.consume()
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            val availableWidth = maxWidth - thumbSize

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            )

            Box(
                modifier = Modifier
                    .width(availableWidth * fraction + thumbSize / 2)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )

            // Засечки по шагам: для больших диапазонов прореживаем, чтобы не сливались
            val tickStep = when {
                intervals > 60 -> 10
                intervals > 30 -> 5
                else -> 1
            }
            for (index in 0..intervals) {
                if (index % tickStep != 0 && index != intervals) continue
                val tickFraction = index.toFloat() / intervals
                val isPassed = tickFraction <= fraction + 0.001f
                val isMajor = index == 0 || index == intervals || index % (tickStep * 2) == 0
                Box(
                    modifier = Modifier
                        .offset(x = availableWidth * tickFraction + (thumbSize - 2.dp) / 2)
                        .size(width = 2.dp, height = if (isMajor) 9.dp else 5.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(
                            if (isPassed) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            }
                        )
                )
            }

            Box(
                modifier = Modifier
                    .offset(x = availableWidth * fraction)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatEnd(valueRange.start),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = valueLabel(value),
                color = MaterialTheme.colorScheme.primary,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = formatEnd(valueRange.endInclusive),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

/**
 * Маскирует значения секретов (Authorization, *-Secret, *-Key, *-Token) символами •
 * Сохраняет длину 1-в-1, чтобы курсор и редактирование работали без искажения смещений.
 */
private class SecretHeadersVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val original = text.text
        if (original.isEmpty()) return TransformedText(text, OffsetMapping.Identity)

        val masked = buildString {
            val lines = original.split("\n")
            lines.forEachIndexed { lineIndex, line ->
                if (lineIndex > 0) append("\n")

                val colonIndex = line.indexOf(':')
                if (colonIndex > 0) {
                    val keyPart = line.substring(0, colonIndex)
                    if (isSecretHeaderName(keyPart)) {
                        append(keyPart)
                        append(':')
                        val valuePart = line.substring(colonIndex + 1)
                        var inQuotes = false
                        var quoteStart = -1
                        var quoteEnd = -1
                        val firstNonSpace = valuePart.indexOfFirst { !it.isWhitespace() }
                        if (firstNonSpace >= 0 && valuePart[firstNonSpace] == '"') {
                            val lastQuote = valuePart.lastIndexOf('"')
                            if (lastQuote > firstNonSpace) {
                                inQuotes = true
                                quoteStart = firstNonSpace
                                quoteEnd = lastQuote
                            }
                        }

                        if (inQuotes) {
                            for (i in valuePart.indices) {
                                if (i <= quoteStart || i >= quoteEnd || valuePart[i].isWhitespace()) {
                                    append(valuePart[i])
                                } else {
                                    append('•')
                                }
                            }
                        } else {
                            for (ch in valuePart) {
                                if (ch.isWhitespace()) {
                                    append(ch)
                                } else {
                                    append('•')
                                }
                            }
                        }
                    } else {
                        append(line)
                    }
                } else {
                    append(line)
                }
            }
        }

        return TransformedText(AnnotatedString(masked), OffsetMapping.Identity)
    }

    private fun isSecretHeaderName(name: String): Boolean {
        val clean = name.trim().removeSurrounding("\"").lowercase()
        return clean == "authorization" ||
                clean.endsWith("-secret") || clean.endsWith("_secret") || clean == "secret" ||
                clean.endsWith("-key") || clean.endsWith("_key") || clean == "key" ||
                clean.endsWith("-token") || clean.endsWith("_token") || clean == "token"
    }
}

/** Доступы, без которых Live-режим не работает. */
private data class LiveAccess(
    val accessibility: Boolean,
    val overlay: Boolean
)

private fun readLiveAccess(context: Context): LiveAccess = LiveAccess(
    accessibility = RunnerAccessibilityService.isEnabled(context),
    overlay = android.provider.Settings.canDrawOverlays(context)
)

/**
 * Статус доступов Live-режима, пересчитываемый при возврате из системных
 * настроек: `remember(context)` считал его один раз, и экран продолжал
 * показывать «служба отключена» после включения спецвозможностей.
 */
@Composable
private fun rememberLiveAccess(): LiveAccess {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var access by remember { mutableStateOf(readLiveAccess(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                access = readLiveAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return access
}

@Composable
private fun AccessSettings(
    viewModel: MainViewModel,
    onOpenStorageSettings: () -> Unit,
    onOpenAppSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val appSettings by viewModel.settings.collectAsState()
    val hasStorage by viewModel.hasStoragePermission.collectAsState()
    val hasContacts by viewModel.hasContactsPermission.collectAsState()
    val hasCall by viewModel.hasCallPermission.collectAsState()
    val hasAudio by viewModel.hasAudioPermission.collectAsState()
    val hasPhoneAccess = hasContacts && hasCall

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Файлы и память
        SettingsGroup(tr("Файлы и память", "Files & storage")) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (hasStorage) {
                            RunnerIcons.CheckCircle
                        } else {
                            RunnerIcons.Error
                        },
                        contentDescription = null,
                        tint = if (hasStorage) StatusSuccess else StatusWarning,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (hasStorage) {
                            tr("Доступ ко всем файлам выдан", "All files access granted")
                        } else {
                            tr("Доступ к файлам не выдан", "File access not granted")
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = tr(
                        "Нужен, чтобы агент читал, перемещал и анализировал файлы. " +
                                "Включите «Доступ ко всем файлам» на системном экране.",
                        "Required for the agent to read, move, and analyze files. " +
                                "Enable \"All files access\" in Android settings."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        onOpenStorageSettings()
                        viewModel.checkAllPermissions()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RunnerShapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = tr("Настройки доступа к памяти", "Storage access settings"),
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 2. Телефон и контакты
        SettingsGroup(tr("Телефонные звонки и контакты", "Phone calls & contacts")) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (hasPhoneAccess) {
                            RunnerIcons.CheckCircle
                        } else {
                            RunnerIcons.Error
                        },
                        contentDescription = null,
                        tint = if (hasPhoneAccess) StatusSuccess else StatusWarning,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = when {
                            hasPhoneAccess -> tr("Доступ к звонкам и контактам выдан", "Calls & contacts access granted")
                            hasContacts && !hasCall -> tr(
                                "Доступ к контактам выдан (звонки через диалер)",
                                "Contacts granted (calls open dialer)"
                            )
                            !hasContacts && hasCall -> tr(
                                "Звонки разрешены, контакты не выданы",
                                "Calls allowed, contacts not granted"
                            )
                            else -> tr("Разрешения не выданы", "Permissions not granted")
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = tr(
                        "Нужно, чтобы агент звонил по вашим просьбам («Позвони маме») " +
                                "и искал контакты в телефонной книге.",
                        "Lets the agent place calls on request (\"Call Mom\") " +
                                "and look up contacts in your address book."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        onOpenAppSettings()
                        viewModel.checkAllPermissions()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RunnerShapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = tr("Открыть настройки разрешений", "Open permission settings"),
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 3. Микрофон и голос
        SettingsGroup(tr("Голосовой ввод (микрофон)", "Voice input (microphone)")) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (hasAudio) {
                            RunnerIcons.CheckCircle
                        } else {
                            RunnerIcons.Error
                        },
                        contentDescription = null,
                        tint = if (hasAudio) StatusSuccess else StatusWarning,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (hasAudio) {
                            tr("Доступ к микрофону выдан", "Microphone access granted")
                        } else {
                            tr("Доступ к микрофону не выдан", "Microphone access not granted")
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = tr(
                        "Нужен для распознавания голосовых команд и диктовки сообщений через кнопку микрофона.",
                        "Required for voice commands and dictating messages with the microphone button."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        onOpenAppSettings()
                        viewModel.checkAllPermissions()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RunnerShapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = tr("Открыть настройки разрешений", "Open permission settings"),
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 4. Системный цифровой ассистент Android
        val checkAssistantActive = remember(context) {
            {
                val comp = ComponentName(context, RunnerVoiceInteractionService::class.java)
                val isViaActive = try {
                    VoiceInteractionService.isActiveService(context, comp)
                } catch (_: Exception) {
                    false
                }
                val isRoleHeld = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val roleManager = context.getSystemService(RoleManager::class.java)
                    roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
                } else false
                val currentAssistant = try {
                    android.provider.Settings.Secure.getString(context.contentResolver, "assistant")
                } catch (_: Exception) {
                    null
                }
                isViaActive || isRoleHeld || currentAssistant?.contains(context.packageName) == true
            }
        }

        var isAssistantActive by remember { mutableStateOf(checkAssistantActive()) }

        val openSystemAssistantSettings = remember(context) {
            {
                val specificIntent = Intent("android.settings.VOICE_INPUT_SETTINGS").apply {
                    component = ComponentName(
                        "com.android.settings",
                        "com.android.settings.Settings\$ManageAssistActivity"
                    )
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val targetIntent = when {
                    specificIntent.resolveActivity(context.packageManager) != null -> specificIntent
                    Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS).resolveActivity(context.packageManager) != null -> {
                        Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).resolveActivity(context.packageManager) != null -> {
                        Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                    }
                    else -> Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                }
                try {
                    Toast.makeText(
                        context,
                        tr("Выберите Runner в списке цифровых помощников", "Select Runner from the digital assistants list"),
                        Toast.LENGTH_LONG
                    ).show()
                    context.startActivity(targetIntent)
                } catch (_: Exception) {
                    try {
                        context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        })
                    } catch (_: Exception) {}
                }
            }
        }

        val assistantRoleLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult()
        ) {
            val active = checkAssistantActive()
            isAssistantActive = active
            if (!active) {
                // Если OEM-оболочка (Xiaomi/Vivo/OnePlus) вернула RESULT_CANCELED без открытия диалога,
                // сразу перенаправляем в системные настройки ассистента с подсказкой
                openSystemAssistantSettings()
            }
        }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    isAssistantActive = checkAssistantActive()
                    viewModel.checkAllPermissions()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        LaunchedEffect(Unit) {
            isAssistantActive = checkAssistantActive()
        }

        var showAssistantBetaWarningDialog by remember { mutableStateOf(false) }

        SettingsGroup(
            title = tr("Системный помощник Android", "Android default assistant"),
            badgeText = tr("БЕТА", "BETA"),
            badgeColor = MaterialTheme.colorScheme.tertiary,
            badgeContainerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Surface(
                    shape = RunnerShapes.small,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp).padding(top = 1.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tr(
                                "Бета-версия: на некоторых прошивках (MIUI/HyperOS, ColorOS, OneUI) вызов помощника жестом или скриншоты экрана могут работать нестабильно.",
                                "Beta: gesture invocation or screen capture may be unstable on some ROMs (MIUI/HyperOS, ColorOS, OneUI)."
                            ),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isAssistantActive) RunnerIcons.CheckCircle else RunnerIcons.SmartToy,
                        contentDescription = null,
                        tint = if (isAssistantActive) StatusSuccess else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isAssistantActive) {
                            tr("Runner назначен цифровым помощником", "Runner is your default assistant")
                        } else {
                            tr("Вызов помощника жестом или кнопкой", "Launch with gesture or button")
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (isAssistantActive) {
                        tr(
                            "Жест свайпа из угла экрана или долгое нажатие кнопки питания вызывают панель Runner поверх любого приложения.",
                            "Swipe from a bottom corner or long-press the power button to open Runner over any app."
                        )
                    } else {
                        tr(
                            "Позволяет вызывать Runner долгим удержанием кнопки питания, свайпом из нижнего угла экрана или кнопкой Домой поверх любого приложения.",
                            "Lets you launch Runner over any app by long-pressing power, swiping from a bottom corner, or holding Home."
                        )
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.label,
                    lineHeight = 18.sp
                )

                if (!isAssistantActive) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RunnerShapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = tr("Инструкция для назначения:", "How to set up:"),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = TypeScale.caption,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = tr(
                                    "1. Нажмите кнопку ниже\n2. Ознакомьтесь с предупреждением о бета-версии\n3. В системном списке выберите «Runner»",
                                    "1. Tap the button below\n2. Review the beta notice\n3. Select \"Runner\" in system settings"
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        if (isAssistantActive) {
                            openSystemAssistantSettings()
                        } else {
                            showAssistantBetaWarningDialog = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RunnerShapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isAssistantActive) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (isAssistantActive) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    )
                ) {
                    Text(
                        text = if (isAssistantActive) {
                            tr("Настройки помощника в системе", "System assistant settings")
                        } else {
                            tr("Назначить помощником по умолчанию", "Set as default assistant")
                        },
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (!isAssistantActive) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { openSystemAssistantSettings() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr("Открыть системный раздел «Помощник»", "Open system Assistant settings"),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = TypeScale.label
                        )
                    }
                }
            }
        }

        if (showAssistantBetaWarningDialog) {
            AlertDialog(
                onDismissRequest = { showAssistantBetaWarningDialog = false },
                icon = {
                    Icon(
                        imageVector = RunnerIcons.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = tr("Бета-версия помощника", "Assistant beta"),
                        fontWeight = FontWeight.Bold,
                        fontSize = TypeScale.title
                    )
                },
                text = {
                    Text(
                        text = tr(
                            "Runner как системный помощник пока в бете. На MIUI/HyperOS, ColorOS и OneUI жест вызова или захват экрана могут работать нестабильно. Можно попробовать сейчас и в любой момент вернуть штатный помощник.",
                            "Runner as the system assistant is currently in beta. On MIUI/HyperOS, ColorOS, and OneUI, gestures or screen capture may be unstable. You can switch back to your previous assistant anytime."
                        ),
                        fontSize = TypeScale.label,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showAssistantBetaWarningDialog = false
                            var launchedPrompt = false
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                val roleManager = context.getSystemService(RoleManager::class.java)
                                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && !roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                                    try {
                                        val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
                                        assistantRoleLauncher.launch(intent)
                                        launchedPrompt = true
                                    } catch (_: Exception) {
                                        launchedPrompt = false
                                    }
                                }
                            }
                            if (!launchedPrompt) {
                                openSystemAssistantSettings()
                            }
                        }
                    ) {
                        Text(tr("Продолжить", "Continue"), fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAssistantBetaWarningDialog = false }) {
                        Text(tr("Отмена", "Cancel"))
                    }
                }
            )
        }

        // 5. Live-режим: Автопилот по экрану (БЕТА)
        var showFullAccessWarning by remember { mutableStateOf(false) }

        SettingsGroup(
            title = tr("Live-режим (Автопилот по экрану)", "Live mode (On-screen autopilot)"),
            badgeText = tr("БЕТА", "BETA"),
            badgeColor = MaterialTheme.colorScheme.primary,
            badgeContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Surface(
                    shape = RunnerShapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp).padding(top = 1.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tr(
                                "Бета: агент управляет приложениями через службу специальных возможностей. Не используйте на экранах ввода паролей и в платёжных приложениях.",
                                "Beta: controls apps via Android Accessibility Service. Do not use on password screens or payment apps."
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                val liveAccess = rememberLiveAccess()
                val hasAccessibility = liveAccess.accessibility
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (hasAccessibility) RunnerIcons.CheckCircle else RunnerIcons.Error,
                        contentDescription = null,
                        tint = if (hasAccessibility) StatusSuccess else StatusWarning,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (hasAccessibility) {
                            tr("Служба специальных возможностей активна", "Accessibility service active")
                        } else {
                            tr("Служба специальных возможностей отключена", "Accessibility service disabled")
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Позволяет агенту анализировать экран и совершать физические нажатия и жесты.",
                        "Lets the agent inspect the screen and perform taps and gestures."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                val hasOverlay = liveAccess.overlay
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (hasOverlay) RunnerIcons.CheckCircle else RunnerIcons.Error,
                        contentDescription = null,
                        tint = if (hasOverlay) StatusSuccess else StatusWarning,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (hasOverlay) {
                            tr("Наложение поверх окон разрешено", "Display over other apps allowed")
                        } else {
                            tr("Отображение поверх окон запрещено", "Display over other apps not allowed")
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Нужно для плавающего кружка управления и визуализации тачей.",
                        "Required for the floating control pill and touch indicators."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )

                if (!hasAccessibility || !hasOverlay) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            if (!hasAccessibility) {
                                try {
                                    context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                                } catch (_: Exception) {}
                            } else if (!hasOverlay) {
                                try {
                                    context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                                } catch (_: Exception) {}
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RunnerShapes.small
                    ) {
                        Text(
                            text = if (!hasAccessibility) {
                                tr("Включить специальные возможности", "Enable Accessibility service")
                            } else {
                                tr("Разрешить наложение поверх окон", "Allow display over apps")
                            },
                            fontSize = TypeScale.label,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                SettingsDivider()
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = tr("Лимит шагов в Live", "Live step limit"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tr(
                        "Сколько шагов модель может сделать в одной Live-задаче. " +
                                "«∞» значит без ограничения: задачу остановит только кнопка «Стоп», " +
                                "завершение или срабатывание защиты от зацикливания.",
                        "Maximum steps per Live task. \"∞\" means unlimited: stops only " +
                                "when completed, stopped manually, or caught by loop detection."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                SegmentedChips(
                    options = listOf(
                        0 to "∞",
                        25 to "25",
                        50 to "50",
                        100 to "100"
                    ),
                    selected = appSettings.liveMaxSteps,
                    onSelect = {
                        viewModel.updateSettings(appSettings.copy(liveMaxSteps = it))
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))
                SettingsDivider()
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Подтверждать каждый шаг", "Confirm every step"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr(
                                "Спрашивать перед каждым тапом, вводом и прокруткой. Несовместимо с полным доступом.",
                                "Ask before every tap, input, and scroll. Mutually exclusive with full access."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = appSettings.liveConfirmEveryStep,
                        onCheckedChange = { checked ->
                            viewModel.updateSettings(
                                appSettings.copy(
                                    liveConfirmEveryStep = checked,
                                    liveFullAccess = if (checked) false else appSettings.liveFullAccess
                                )
                            )
                        },
                        colors = runnerSwitchColors()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                SettingsDivider()
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Полный доступ (без подтверждений)", "Full access (no confirmations)"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr(
                                "Выполнять рискованные действия без запроса подтверждения на плавающей карточке.",
                                "Run risky on-screen actions without confirmation on the floating card."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = appSettings.liveFullAccess,
                        onCheckedChange = { checked ->
                            if (checked) {
                                showFullAccessWarning = true
                            } else {
                                viewModel.updateSettings(appSettings.copy(liveFullAccess = false))
                            }
                        },
                        colors = runnerSwitchColors()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                SettingsDivider()
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Разметка экрана Set-of-Mark", "Set-of-Mark screen overlay"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr(
                                "Рисует бирки #1, #2, #3 поверх скриншота для vision-модели — " +
                                        "помогает точно кликать в WebView, картах и кнопках без текста (Android 11+).",
                                "Draws #1, #2, #3 badges on screenshots for vision models — " +
                                        "improves tap accuracy on WebViews, maps, and icon-only buttons (Android 11+)."
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = appSettings.liveSetOfMarkEnabled,
                        onCheckedChange = { checked ->
                            viewModel.updateSettings(appSettings.copy(liveSetOfMarkEnabled = checked))
                        },
                        colors = runnerSwitchColors()
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    thickness = 0.5.dp
                )

                val shizukuStatus by ShizukuBridge.status.collectAsState()
                val vdSupported = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
                val vdReady = vdSupported && appSettings.shizukuEnabled && shizukuStatus.isNativeReady

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr(
                                "Фоновый виртуальный дисплей (Shizuku)",
                                "Background virtual display (Shizuku)"
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                !vdSupported -> tr(
                                    "Требуется Android 11 или выше.",
                                    "Requires Android 11 or higher."
                                )
                                !appSettings.shizukuEnabled || !shizukuStatus.isNativeReady -> tr(
                                    "Запускает приложения и клики в фоновом дисплее, пока вы пользуетесь телефоном. Нужен активный Shizuku (Binder API).",
                                    "Runs apps and taps on a background display while you keep using your phone. Requires active Shizuku (Binder API)."
                                )
                                else -> tr(
                                    "Shizuku готов — агент будет запускать приложения на отдельном виртуальном экране, не мешая основному.",
                                    "Shizuku is ready — agent will launch apps on a separate virtual screen without interrupting your main screen."
                                )
                            },
                            color = if (vdReady || !appSettings.liveVirtualDisplayEnabled) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                StatusWarning
                            },
                            fontSize = TypeScale.caption,
                            lineHeight = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = appSettings.liveVirtualDisplayEnabled,
                        enabled = vdSupported,
                        onCheckedChange = { checked ->
                            viewModel.updateSettings(appSettings.copy(liveVirtualDisplayEnabled = checked))
                        },
                        colors = runnerSwitchColors()
                    )
                }

                if (appSettings.liveVirtualDisplayEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr(
                                    "Плавающее превью-окошко (PiP)",
                                    "Floating preview window (PiP)"
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.body,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "Показывает компактное живое превью виртуального экрана с кнопками паузы и остановки поверх приложений.",
                                    "Shows a compact live preview of the virtual screen with pause and stop controls over other apps."
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption,
                                lineHeight = 16.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = appSettings.liveVirtualDisplayPreview,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings(appSettings.copy(liveVirtualDisplayPreview = checked))
                            },
                            colors = runnerSwitchColors()
                        )
                    }
                }
            }
        }

        if (showFullAccessWarning) {
            AlertDialog(
                onDismissRequest = { showFullAccessWarning = false },
                icon = {
                    Icon(
                        imageVector = RunnerIcons.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = tr("Включить полный доступ?", "Enable full access?"),
                        fontWeight = FontWeight.Bold,
                        fontSize = TypeScale.title
                    )
                },
                text = {
                    Text(
                        text = tr(
                            "В режиме полного доступа агент сможет подтверждать диалоговые окна и совершать действия без ручного одобрения на экране. Используйте с осторожностью.",
                            "With full access enabled, the agent can confirm dialogs and perform actions without manual on-screen approval. Use with caution."
                        ),
                        fontSize = TypeScale.label,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.updateSettings(
                                appSettings.copy(
                                    liveFullAccess = true,
                                    liveConfirmEveryStep = false
                                )
                            )
                            showFullAccessWarning = false
                        }
                    ) {
                        Text(tr("Включить", "Enable"), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showFullAccessWarning = false }) {
                        Text(tr("Отмена", "Cancel"))
                    }
                }
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 6. Автоматизации: уведомления и Bluetooth
        var hasNotificationListener by remember {
            mutableStateOf(com.runner.app.service.RunnerNotificationListenerService.isEnabled(context))
        }
        var hasBluetoothConnect by remember {
            mutableStateOf(com.runner.app.service.AutomationRuntime.hasBluetoothConnectPermission(context))
        }
        val btPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) {
            hasBluetoothConnect = com.runner.app.service.AutomationRuntime.hasBluetoothConnectPermission(context)
        }
        DisposableEffect(lifecycleOwner) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    hasNotificationListener = com.runner.app.service.RunnerNotificationListenerService.isEnabled(context)
                    hasBluetoothConnect = com.runner.app.service.AutomationRuntime.hasBluetoothConnectPermission(context)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        SettingsGroup(title = tr("Автоматизации: триггеры", "Automations: triggers")) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (hasNotificationListener) RunnerIcons.CheckCircle else RunnerIcons.Error,
                        contentDescription = null,
                        tint = if (hasNotificationListener) StatusSuccess else StatusWarning,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (hasNotificationListener) {
                            tr("Доступ к уведомлениям включён", "Notification access enabled")
                        } else {
                            tr("Доступ к уведомлениям отключён", "Notification access disabled")
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = TypeScale.body,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Нужен только для правил по входящим уведомлениям. Текст для фонового ИИ изолируется в UNTRUSTED-блок (только чтение).",
                        "Needed only for incoming notification rules. Text passed to background AI is isolated in an UNTRUSTED read-only block."
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { com.runner.app.service.RunnerNotificationListenerService.openSettings(context) },
                    shape = RunnerShapes.pill,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (hasNotificationListener) {
                            tr("Настройки доступа к уведомлениям", "Notification access settings")
                        } else {
                            tr("Включить доступ к уведомлениям", "Enable notification access")
                        },
                        fontSize = TypeScale.label,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(modifier = Modifier.height(12.dp))
                    SettingsDivider()
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (hasBluetoothConnect) RunnerIcons.CheckCircle else RunnerIcons.Error,
                            contentDescription = null,
                            tint = if (hasBluetoothConnect) StatusSuccess else StatusWarning,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (hasBluetoothConnect) {
                                tr("Доступ к Bluetooth-устройствам разрешён", "Bluetooth devices access allowed")
                            } else {
                                tr("Доступ к Bluetooth-устройствам не выдан", "Bluetooth devices access not granted")
                            },
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tr(
                            "Позволяет определять имя подключённых наушников, часов или авто в правилах автоматизации.",
                            "Lets automations read connected headset, watch, or car Bluetooth device names."
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 16.sp
                    )
                    if (!hasBluetoothConnect) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                            shape = RunnerShapes.pill,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = tr("Разрешить доступ к Bluetooth", "Allow Bluetooth access"),
                                fontSize = TypeScale.label,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String? = null,
    badgeText: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.primary,
    badgeContainerColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
    titleIcon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column {
        if (title != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = Spacing.xs, bottom = Spacing.sm)
            ) {
                if (titleIcon != null) {
                    Icon(
                        imageVector = titleIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(Spacing.xs))
                }
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = TypeScale.caption,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.2.sp,
                    modifier = Modifier.semantics { heading() }
                )
                if (badgeText != null) {
                    Spacer(modifier = Modifier.width(Spacing.sm))
                    Surface(
                        shape = RunnerShapes.tiny,
                        color = badgeContainerColor,
                        border = BorderStroke(0.5.dp, badgeColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = badgeText,
                            color = badgeColor,
                            fontSize = TypeScale.micro,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(
                                horizontal = Spacing.xs + 2.dp,
                                vertical = 2.dp
                            )
                        )
                    }
                }
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(
                0.6.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            ),
            shape = RunnerShapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    mono: Boolean = false,
    valueColor: Color = Color.Unspecified,
    icon: ImageVector? = null
) {
    val resolvedValueColor = if (valueColor != Color.Unspecified) valueColor else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { role = Role.Button }
            .clickable { onClick() }
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RunnerShapes.small)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                    .border(
                        BorderStroke(
                            0.6.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        ),
                        RunnerShapes.small
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(Spacing.md))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.body
            )
            Spacer(modifier = Modifier.height(Spacing.xxs))
            Text(
                text = value,
                color = resolvedValueColor,
                fontSize = TypeScale.caption,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = RunnerIcons.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), thickness = 0.5.dp)
}

/**
 * Статус проверки связи + триггер в одном виджете: тап по плашке запускает
 * проверку заново. Состояния: ожидание (приглашение), тест (спиннер),
 * результат (цветной бейдж - успех/доступен/ошибка вроде 403).
 */
@Composable
private fun ConnectionStatusWidget(
    isTesting: Boolean,
    result: ConnectionTestResult?,
    onCheck: () -> Unit
) {
    val diagnosis = remember(result, AppLocale.isEnglish) { ConnectionDiagnosis.of(result) }
    val errorColor = MaterialTheme.colorScheme.error
    val bg = when {
        isTesting -> MaterialTheme.colorScheme.surfaceContainerHighest
        result == null -> MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        result.isSuccess -> StatusSuccess.copy(alpha = 0.12f)
        result.isReachable -> StatusWarning.copy(alpha = 0.12f)
        else -> errorColor.copy(alpha = 0.12f)
    }
    val border = when {
        isTesting -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        result == null -> MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
        result.isSuccess -> StatusSuccess.copy(alpha = 0.35f)
        result.isReachable -> StatusWarning.copy(alpha = 0.35f)
        else -> errorColor.copy(alpha = 0.35f)
    }
    val accent = when {
        isTesting -> MaterialTheme.colorScheme.outline
        result == null -> MaterialTheme.colorScheme.primary
        result.isSuccess -> StatusSuccess
        result.isReachable -> StatusWarning
        else -> errorColor
    }
    val shape = RunnerShapes.small

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(BorderStroke(1.dp, border), shape)
            .clickable(enabled = !isTesting) { onCheck() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            when {
                isTesting -> CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )

                result == null -> Icon(
                    imageVector = RunnerIcons.NetworkCheck,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )

                else -> Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        isTesting -> tr("Проверка…", "Testing…")
                        result == null -> tr("Проверить соединение", "Test connection")
                        result.isSuccess -> result.message
                        else -> diagnosis?.title ?: result.message
                    },
                    color = if (result == null && !isTesting) MaterialTheme.colorScheme.onSurface else accent,
                    fontSize = TypeScale.label,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isTesting && result == null) {
                    Text(
                        text = tr("Нажмите, чтобы запустить проверку соединения", "Tap to test the connection"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption
                    )
                } else if (!isTesting && diagnosis != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = diagnosis.detail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.caption,
                        lineHeight = 16.sp
                    )
                }
            }

            if (!isTesting) {
                Icon(
                    imageVector = RunnerIcons.Refresh,
                    contentDescription = if (result == null) null else tr("Проверить заново", "Test again"),
                    tint = accent.copy(alpha = 0.75f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

internal fun isValidHttpUrl(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isBlank()) return false
    return try {
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase()
        (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    } catch (e: Exception) {
        false
    }
}

internal fun isPersistableReverseProxyUrl(value: String): Boolean {
    val trimmed = value.trim()
    return trimmed.isEmpty() || isValidHttpUrl(trimmed)
}

internal fun mergeUniqueSuggestion(existing: List<String>, candidate: String): List<String> {
    val clean = candidate.trim()
    if (clean.isEmpty()) return existing
    val normalizedExisting = existing.map { it.trim().lowercase(Locale.ROOT) }.toSet()
    if (clean.lowercase(Locale.ROOT) in normalizedExisting) return existing
    return existing + clean
}

private fun readClipboard(context: Context): String {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = manager.primaryClip ?: return ""
    if (clip.itemCount <= 0) return ""
    return clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
}

@Composable
private fun runnerSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
)

@Composable
private fun ThemeSettingsContent(
    themeConfig: ThemeConfig,
    onModeChange: (AppThemeMode) -> Unit,
    onSourceChange: (ColorSource) -> Unit,
    onSeedColorChange: (Int) -> Unit,
    onAmoledChange: (Boolean) -> Unit
) {
    var showColorPicker by remember { mutableStateOf(false) }
    val isDynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Column(modifier = Modifier.padding(14.dp)) {
        // 1. Режим: Системная / Светлая / Тёмная
        Text(
            text = tr("Режим", "Theme mode"),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = TypeScale.body,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(10.dp))
        SegmentedChips(
            options = listOf(
                AppThemeMode.SYSTEM to tr("Системная", "System"),
                AppThemeMode.LIGHT to tr("Светлая", "Light"),
                AppThemeMode.DARK to tr("Тёмная", "Dark")
            ),
            selected = themeConfig.themeMode,
            onSelect = onModeChange
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Источник цвета: Обои / Свой цвет
        Text(
            text = tr("Источник цвета", "Color source"),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = TypeScale.body,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(10.dp))
        SegmentedChips(
            options = listOf(
                ColorSource.DYNAMIC to tr("Обои", "Wallpaper"),
                ColorSource.CUSTOM to tr("Свой цвет", "Custom")
            ),
            // Без Android 12+ «Обои» недоступны - показываем выбранным «Свой цвет».
            selected = if (isDynamicAvailable) themeConfig.colorSource else ColorSource.CUSTOM,
            onSelect = onSourceChange,
            isEnabled = { it != ColorSource.DYNAMIC || isDynamicAvailable }
        )

        if (!isDynamicAvailable) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr("«Обои» недоступны: требуется Android 12+", "Wallpaper color requires Android 12+"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
        }

        // 3. Палитра из 10-12 цветов + кастомный пикер
        if (themeConfig.colorSource == ColorSource.CUSTOM || !isDynamicAvailable) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = tr("Палитра акцента", "Accent color"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(10.dp))

            val presets = ThemeConfig.PRESET_COLORS
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presets.take(6).forEach { colorInt ->
                        ColorCircle(
                            colorInt = colorInt,
                            isSelected = themeConfig.colorSource == ColorSource.CUSTOM && themeConfig.customSeedColor == colorInt,
                            onClick = { onSeedColorChange(colorInt) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presets.drop(6).take(5).forEach { colorInt ->
                        ColorCircle(
                            colorInt = colorInt,
                            isSelected = themeConfig.colorSource == ColorSource.CUSTOM && themeConfig.customSeedColor == colorInt,
                            onClick = { onSeedColorChange(colorInt) }
                        )
                    }
                    // Кнопка кастомного пикера (плюс / палитра)
                    val isCustomPickerActive = themeConfig.colorSource == ColorSource.CUSTOM &&
                            !presets.contains(themeConfig.customSeedColor)
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (isCustomPickerActive) Color(themeConfig.customSeedColor)
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                            .border(
                                BorderStroke(
                                    if (isCustomPickerActive) 2.dp else 1.dp,
                                    if (isCustomPickerActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                CircleShape
                            )
                            .clickable { showColorPicker = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Add,
                            contentDescription = tr("Выбрать свой цвет", "Pick custom color"),
                            tint = if (isCustomPickerActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }

    SettingsDivider()

    // 4. Тумблер «AMOLED чёрный»
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tr("AMOLED чёрный", "AMOLED black"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.body
            )
            Text(
                text = tr("В тёмной теме чистый чёрный фон (#000000)", "Pure black (#000000) background in dark mode"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
        }
        Switch(
            checked = themeConfig.isAmoled,
            onCheckedChange = onAmoledChange,
            colors = runnerSwitchColors()
        )
    }

    if (showColorPicker) {
        CustomColorPickerDialog(
            initialColor = themeConfig.customSeedColor,
            onDismiss = { showColorPicker = false },
            onApply = {
                onSeedColorChange(it)
                showColorPicker = false
            }
        )
    }
}

@Composable
private fun ColorCircle(
    colorInt: Int,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val color = Color(colorInt)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                BorderStroke(
                    if (isSelected) 2.5.dp else 1.dp,
                    if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.2f)
                ),
                CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            Icon(
                imageVector = RunnerIcons.Check,
                contentDescription = null,
                tint = if (isColorDark(colorInt)) Color.White else Color.Black,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun isColorDark(colorInt: Int): Boolean {
    val r = (colorInt shr 16) and 0xFF
    val g = (colorInt shr 8) and 0xFF
    val b = colorInt and 0xFF
    return (0.299 * r + 0.587 * g + 0.114 * b) < 128
}

/**
 * Интерактивная полоса цветовой гаммы (0..360 градусов) с плавным бегунком.
 */
@Composable
private fun ColorSpectrumBar(
    hue: Float,
    onHueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbSize = 22.dp
    val hueGradient = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Color(0xFFFF0000), // 0 Red
                Color(0xFFFFFF00), // 60 Yellow
                Color(0xFF00FF00), // 120 Green
                Color(0xFF00FFFF), // 180 Cyan
                Color(0xFF0000FF), // 240 Blue
                Color(0xFFFF00FF), // 300 Magenta
                Color(0xFFFF0000)  // 360 Red
            )
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(Unit) {
                val trackWidth = size.width.toFloat().coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val fraction = (down.position.x / trackWidth).coerceIn(0f, 1f)
                    onHueChange(fraction * 360f)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        val f = (change.position.x / trackWidth).coerceIn(0f, 1f)
                        onHueChange(f * 360f)
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val fraction = (hue / 360f).coerceIn(0f, 1f)
        val availableWidth = maxWidth - thumbSize

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RunnerShapes.small)
                .background(hueGradient)
                .border(
                    BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    RunnerShapes.small
                )
        )

        val currentHueColor = remember(hue) {
            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
        }

        Box(
            modifier = Modifier
                .offset(x = availableWidth * fraction)
                .size(thumbSize)
                .clip(CircleShape)
                .background(currentHueColor)
                .border(BorderStroke(2.dp, Color.White), CircleShape)
        )
    }
}

/**
 * Интерактивная полоса насыщенности (0.05f..1.0f) с живым градиентом оттенка.
 */
@Composable
private fun ColorSaturationBar(
    hue: Float,
    saturation: Float,
    brightness: Float,
    onSaturationChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbSize = 22.dp
    val startColor = remember(hue, brightness) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.08f, brightness)))
    }
    val endColor = remember(hue, brightness) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1.0f, brightness)))
    }
    val satGradient = remember(startColor, endColor) {
        Brush.horizontalGradient(listOf(startColor, endColor))
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(Unit) {
                val trackWidth = size.width.toFloat().coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val fraction = (down.position.x / trackWidth).coerceIn(0.08f, 1f)
                    onSaturationChange(fraction)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        val f = (change.position.x / trackWidth).coerceIn(0.08f, 1f)
                        onSaturationChange(f)
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val fraction = ((saturation - 0.08f) / (1f - 0.08f)).coerceIn(0f, 1f)
        val availableWidth = maxWidth - thumbSize

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RunnerShapes.small)
                .background(satGradient)
                .border(
                    BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    RunnerShapes.small
                )
        )

        val currentSatColor = remember(hue, saturation, brightness) {
            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
        }

        Box(
            modifier = Modifier
                .offset(x = availableWidth * fraction)
                .size(thumbSize)
                .clip(CircleShape)
                .background(currentSatColor)
                .border(BorderStroke(2.dp, Color.White), CircleShape)
        )
    }
}

/**
 * Диалог выбора акцентного цвета через живую гамму спектра.
 * Никакого нейрослопа: точная инструментальная палитра с бегунком и превью в реальном времени.
 */
@Composable
private fun CustomColorPickerDialog(
    initialColor: Int,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit
) {
    val hsv = remember(initialColor) {
        val arr = FloatArray(3)
        android.graphics.Color.colorToHSV(initialColor, arr)
        arr
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(if (hsv[1] < 0.15f) 0.8f else hsv[1]) }
    var brightness by remember { mutableFloatStateOf(if (hsv[2] < 0.3f) 0.9f else hsv[2]) }

    val currentColorInt = remember(hue, saturation, brightness) {
        android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness))
    }
    val currentColor = remember(currentColorInt) { Color(currentColorInt) }
    val hexCode = remember(currentColorInt) {
        String.format("#%06X", 0xFFFFFF and currentColorInt)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("Свой цвет темы", "Custom accent color"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.headline,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Живое превью акцента
                Surface(
                    shape = RunnerShapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(currentColor)
                                .border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Акцент Runner", "Runner accent"),
                                color = currentColor,
                                fontSize = TypeScale.bodyLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = hexCode,
                                color = MaterialTheme.colorScheme.outline,
                                fontSize = TypeScale.caption,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                // Гамма оттенка (Hue Spectrum)
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("Оттенок (гамма)", "Hue"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.label,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${hue.toInt()}°",
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    ColorSpectrumBar(
                        hue = hue,
                        onHueChange = { hue = it }
                    )
                }

                // Насыщенность (Saturation)
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("Насыщенность", "Saturation"),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.label,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${(saturation * 100).toInt()}%",
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.caption,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    ColorSaturationBar(
                        hue = hue,
                        saturation = saturation,
                        brightness = brightness,
                        onSaturationChange = { saturation = it }
                    )
                }

                // Быстрые пресеты для удобства
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        0xFF90CAF9.toInt(), // Ice Blue
                        0xFF80CBC4.toInt(), // Mint
                        0xFFFFB74D.toInt(), // Amber
                        0xFFFF8A80.toInt(), // Coral
                        0xFFB388FF.toInt(), // Violet
                        0xFFA5D6A7.toInt()  // Emerald
                    ).forEach { presetInt ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(presetInt))
                                .border(
                                    BorderStroke(
                                        if (currentColorInt == presetInt) 2.dp else 0.5.dp,
                                        if (currentColorInt == presetInt) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    CircleShape
                                )
                                .clickable {
                                    val arr = FloatArray(3)
                                    android.graphics.Color.colorToHSV(presetInt, arr)
                                    hue = arr[0]
                                    saturation = arr[1]
                                    brightness = arr[2]
                                }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(currentColorInt) }) {
                Text(tr("Применить", "Apply"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Отмена", "Cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RunnerShapes.large
    )
}

/**
 * Управление пользовательскими быстрыми сценариями.
 */
@Composable
private fun CustomSuggestionsManager(
    customSuggestions: List<String>,
    onAddSuggestion: (String) -> Unit,
    onRemoveSuggestion: (Int) -> Unit
) {
    var newPromptText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = tr("Пользовательские сценарии", "Custom suggestions"),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = TypeScale.label,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(6.dp))

        if (customSuggestions.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                customSuggestions.forEachIndexed { idx, item ->
                    Surface(
                        shape = RunnerShapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = RunnerIcons.ChatBubble,
                                contentDescription = null,
                                tint = SecondaryMint,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = item,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.label,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(
                                onClick = { onRemoveSuggestion(idx) },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.Close,
                                    contentDescription = tr("Удалить сценарий", "Remove suggestion"),
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Строка добавления нового сценария
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicTextField(
                value = newPromptText,
                onValueChange = { newPromptText = it },
                singleLine = true,
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = TypeScale.label
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .clip(RunnerShapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
                    .border(
                        BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        RunnerShapes.small
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                decorationBox = { innerTextField ->
                    if (newPromptText.isEmpty()) {
                        Text(
                            text = tr("Например: Проверить заряд батареи", "e.g. Check battery level"),
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = TypeScale.label
                        )
                    }
                    innerTextField()
                }
            )

            IconButton(
                onClick = {
                    val clean = newPromptText.trim()
                    if (clean.isNotBlank()) {
                        onAddSuggestion(clean)
                        newPromptText = ""
                    }
                },
                enabled = newPromptText.isNotBlank(),
                modifier = Modifier
                    .size(38.dp)
                    .clip(RunnerShapes.small)
                    .background(
                        if (newPromptText.isNotBlank()) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
            ) {
                Icon(
                    imageVector = RunnerIcons.Add,
                    contentDescription = tr("Добавить", "Add"),
                    tint = if (newPromptText.isNotBlank()) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun languageLabel(language: AppLanguage): String = when (language) {
    AppLanguage.SYSTEM -> tr("Системный", "System")
    AppLanguage.RUSSIAN -> "Русский"
    AppLanguage.ENGLISH -> "English"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguagePickerSheet(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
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
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = tr("Язык интерфейса", "App language"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.title,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr(
                    "Переключается мгновенно без перезапуска приложения",
                    "Switches instantly without restarting the app"
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.caption
            )
            Spacer(modifier = Modifier.height(14.dp))

            val options = listOf(
                Triple(
                    AppLanguage.SYSTEM,
                    tr("Системный", "System"),
                    tr("Как в настройках Android", "Match Android system language")
                ),
                Triple(
                    AppLanguage.RUSSIAN,
                    "Русский",
                    tr("Интерфейс и ответы на русском", "Russian interface and responses")
                ),
                Triple(
                    AppLanguage.ENGLISH,
                    "English",
                    tr("Интерфейс и ответы на английском", "English interface and responses")
                )
            )

            SettingsGroup {
                options.forEachIndexed { index, (lang, title, subtitle) ->
                    if (index > 0) SettingsDivider()
                    val isSelected = lang == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(lang) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontSize = TypeScale.body,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(
                                text = subtitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.caption
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = RunnerIcons.Check,
                                contentDescription = tr("Выбрано", "Selected"),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatStepsCount(count: Int): String =
    tr(PluralUtils.steps(count), if (count == 1) "1 step" else "$count steps")

private fun formatCommandsCount(count: Int): String =
    tr(PluralUtils.commands(count), if (count == 1) "1 command" else "$count commands")

private fun formatFilesCount(count: Int): String =
    tr(PluralUtils.files(count), if (count == 1) "1 file" else "$count files")

private fun formatEntriesCount(count: Int): String =
    tr(
        PluralUtils.pluralize(count, "запись", "записи", "записей"),
        if (count == 1) "1 item" else "$count items"
    )

private fun formatObjectsCount(count: Int): String =
    tr(
        PluralUtils.pluralize(count, "объект", "объекта", "объектов"),
        if (count == 1) "1 item" else "$count items"
    )

