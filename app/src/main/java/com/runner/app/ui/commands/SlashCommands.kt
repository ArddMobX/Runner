package com.runner.app.ui.commands

import com.runner.app.util.AppLocale
import com.runner.app.util.tr

/** Группа команд для палитры и шторки помощи. */
enum class SlashCommandGroup {
    TASK,
    CHAT,
    MODES,
    CUSTOM,
    HELP;

    val label: String
        get() = when (this) {
            TASK -> tr("Задача", "Task")
            CHAT -> tr("Чат", "Chat")
            MODES -> tr("Режимы", "Modes")
            CUSTOM -> tr("Свои", "Custom")
            HELP -> tr("Справка", "Help")
        }
}

/**
 * Команда поля ввода.
 *
 * Это действие приложения, а не промпт: команда выполняется до отправки
 * сообщения и не попадает в контекст модели. Поэтому локальные команды
 * не засоряют историю и не стоят токенов.
 */
class SlashCommand(
    val name: String,
    title: String,
    description: String,
    val group: SlashCommandGroup,
    argsHint: String? = null,
    val aliases: List<String> = emptyList(),
    /** Команда с обязательным аргументом не выполнится без него. */
    val requiresArgs: Boolean = false,
    /** Разрешена ли команда, пока агент работает. */
    val availableWhileRunning: Boolean = false,
    /** Своя команда из настроек, а не встроенная. */
    val isCustom: Boolean = false,
    /** Шаблон промпта для своей команды. */
    val promptTemplate: String? = null,
    private val titleEn: String = title,
    private val descriptionEn: String = description,
    private val argsHintEn: String? = argsHint
) {
    private val titleRu: String = title
    private val descriptionRu: String = description
    private val argsHintRu: String? = argsHint

    val title: String get() = tr(titleRu, titleEn)
    val description: String get() = tr(descriptionRu, descriptionEn)
    val argsHint: String? get() = if (AppLocale.isEnglish) argsHintEn else argsHintRu

    val invocation: String get() = "/$name"

    /**
     * Нужно ли после выбора команды оставить поле открытым для аргументов.
     * Свои команды всегда дают дописать аргументы, даже если они не обязательны.
     */
    val takesArgs: Boolean
        get() = requiresArgs || !argsHint.isNullOrBlank() || isCustom

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SlashCommand) return false
        return name == other.name &&
                titleRu == other.titleRu &&
                titleEn == other.titleEn &&
                descriptionRu == other.descriptionRu &&
                descriptionEn == other.descriptionEn &&
                group == other.group &&
                argsHintRu == other.argsHintRu &&
                argsHintEn == other.argsHintEn &&
                aliases == other.aliases &&
                requiresArgs == other.requiresArgs &&
                availableWhileRunning == other.availableWhileRunning &&
                isCustom == other.isCustom &&
                promptTemplate == other.promptTemplate
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + titleRu.hashCode()
        result = 31 * result + descriptionRu.hashCode()
        result = 31 * result + group.hashCode()
        result = 31 * result + (argsHintRu?.hashCode() ?: 0)
        result = 31 * result + aliases.hashCode()
        result = 31 * result + requiresArgs.hashCode()
        result = 31 * result + availableWhileRunning.hashCode()
        result = 31 * result + isCustom.hashCode()
        result = 31 * result + (promptTemplate?.hashCode() ?: 0)
        return result
    }

    override fun toString(): String =
        "SlashCommand(name='$name', title='$title', group=$group)"
}

/** Разобранная команда: имя уже найдено в реестре, аргументы очищены. */
data class ParsedSlashCommand(
    val command: SlashCommand,
    val args: String
)

object SlashCommands {

    /**
     * Порядок здесь же порядок в палитре. Первыми идут команды, которые
     * чаще всего нужны с пустого поля ввода.
     */
    val all: List<SlashCommand> = listOf(
        SlashCommand(
            name = "help",
            title = "Помощь",
            titleEn = "Help",
            description = "Показать все команды",
            descriptionEn = "Show all commands",
            group = SlashCommandGroup.HELP,
            aliases = listOf("?"),
            availableWhileRunning = true
        ),
        SlashCommand(
            name = "new",
            title = "Новый чат",
            titleEn = "New chat",
            description = "Начать разговор с чистого листа",
            descriptionEn = "Start a fresh conversation",
            group = SlashCommandGroup.CHAT
        ),
        SlashCommand(
            name = "plan",
            title = "План",
            titleEn = "Plan",
            description = "Составить план перед выполнением",
            descriptionEn = "Create a step-by-step plan first",
            group = SlashCommandGroup.TASK,
            argsHint = "задача",
            argsHintEn = "task",
            requiresArgs = true
        ),
        SlashCommand(
            name = "search",
            title = "Поиск",
            titleEn = "Search",
            description = "Найти в интернете и сразу ответить",
            descriptionEn = "Search the web and answer directly",
            group = SlashCommandGroup.TASK,
            argsHint = "запрос",
            argsHintEn = "query",
            requiresArgs = true
        ),
        SlashCommand(
            name = "model",
            title = "Модель",
            titleEn = "Model",
            description = "Выбрать провайдера и модель",
            descriptionEn = "Choose provider and model",
            group = SlashCommandGroup.MODES
        ),
        SlashCommand(
            name = "live",
            title = "Live",
            titleEn = "Live",
            description = "Включить или выключить Live-режим",
            descriptionEn = "Toggle Live screen-control mode",
            group = SlashCommandGroup.MODES
        ),
        SlashCommand(
            name = "macro",
            title = "Макрос",
            titleEn = "Macro",
            description = "Записать или запустить UI-макрос (без токенов)",
            descriptionEn = "Record or run a UI macro (zero tokens)",
            group = SlashCommandGroup.TASK,
            argsHint = "имя | record",
            argsHintEn = "name | record"
        ),
        SlashCommand(
            name = "stop",
            title = "Стоп",
            titleEn = "Stop",
            description = "Остановить текущую задачу",
            descriptionEn = "Stop the current task",
            group = SlashCommandGroup.TASK,
            availableWhileRunning = true
        ),
        SlashCommand(
            name = "status",
            title = "Статус",
            titleEn = "Status",
            description = "Провайдер, модель, контекст и режимы",
            descriptionEn = "Provider, model, context, and modes",
            group = SlashCommandGroup.HELP
        ),
        SlashCommand(
            name = "tools",
            title = "Инструменты",
            titleEn = "Tools",
            description = "Что доступно агенту сейчас",
            descriptionEn = "Tools currently available to the agent",
            group = SlashCommandGroup.HELP
        ),
        SlashCommand(
            name = "undo",
            title = "Отменить",
            titleEn = "Undo",
            description = "Отменить последнюю обратимую операцию",
            descriptionEn = "Undo the last reversible action",
            group = SlashCommandGroup.TASK
        ),
        SlashCommand(
            name = "rename",
            title = "Переименовать",
            titleEn = "Rename",
            description = "Задать текущему чату новое имя",
            descriptionEn = "Set a new title for this chat",
            group = SlashCommandGroup.CHAT,
            argsHint = "новое имя",
            argsHintEn = "new title",
            requiresArgs = true
        ),
        SlashCommand(
            name = "sessions",
            title = "Чаты",
            titleEn = "Chats",
            description = "Открыть список сохранённых чатов",
            descriptionEn = "Open saved chats",
            group = SlashCommandGroup.CHAT
        ),
        SlashCommand(
            name = "compact",
            title = "Сжать контекст",
            titleEn = "Compact context",
            description = "Заменить историю короткой сводкой",
            descriptionEn = "Replace history with a brief summary",
            group = SlashCommandGroup.CHAT,
            argsHint = "что сохранить",
            argsHintEn = "what to keep"
        ),
        SlashCommand(
            name = "export",
            title = "Экспорт",
            titleEn = "Export",
            description = "Сохранить чат в Markdown",
            descriptionEn = "Save chat as Markdown",
            group = SlashCommandGroup.CHAT
        ),
        SlashCommand(
            name = "diff",
            title = "Изменения",
            titleEn = "Changes",
            description = "Показать изменения файлов за сессию",
            descriptionEn = "Show file changes from this session",
            group = SlashCommandGroup.CHAT
        ),
        SlashCommand(
            name = "fork",
            title = "Ветка",
            titleEn = "Fork",
            description = "Создать копию чата и продолжить в ней",
            descriptionEn = "Duplicate this chat and continue there",
            group = SlashCommandGroup.CHAT
        ),
        SlashCommand(
            name = "init",
            title = "Инструкции проекта",
            titleEn = "Project instructions",
            description = "Создать RUNNER.md в рабочей папке",
            descriptionEn = "Create RUNNER.md in the working folder",
            group = SlashCommandGroup.CHAT
        ),
        SlashCommand(
            name = "memory",
            title = "Память",
            titleEn = "Memory",
            description = "Открыть память или запомнить факт",
            descriptionEn = "Open user memory or save a fact",
            group = SlashCommandGroup.CHAT,
            argsHint = "факт (или пусто)",
            argsHintEn = "fact (or empty)",
            aliases = listOf("память", "mem"),
            availableWhileRunning = true
        ),
        SlashCommand(
            name = "mcp",
            title = "MCP-серверы",
            titleEn = "MCP servers",
            description = "Подключить внешние MCP-инструменты (HTTP/SSE)",
            descriptionEn = "Manage external MCP tool servers (HTTP/SSE)",
            group = SlashCommandGroup.CHAT,
            aliases = listOf("мцп"),
            availableWhileRunning = true
        ),
        SlashCommand(
            name = "auto",
            title = "Автоматизации",
            titleEn = "Automations",
            description = "Правила: триггеры, условия и действия",
            descriptionEn = "Rules: triggers, conditions, and actions",
            group = SlashCommandGroup.CHAT,
            aliases = listOf("авто", "automation", "rules"),
            availableWhileRunning = true
        ),
        SlashCommand(
            name = "workspace",
            title = "Файлы песочницы",
            titleEn = "Sandbox workspace",
            description = "Файлы /workspace текущего чата (input, work, output)",
            descriptionEn = "Current chat /workspace files (input, work, output)",
            group = SlashCommandGroup.CHAT,
            aliases = listOf("sandbox", "ws", "py"),
            availableWhileRunning = true
        ),
        SlashCommand(
            name = "readonly",
            title = "Только чтение",
            titleEn = "Read-only",
            description = "Запретить изменения файлов и shell",
            descriptionEn = "Block file edits and shell commands",
            group = SlashCommandGroup.MODES
        ),
        SlashCommand(
            name = "dryrun",
            title = "Сухой прогон",
            titleEn = "Dry run",
            description = "Сначала план, без изменений",
            descriptionEn = "Preview changes without applying them",
            group = SlashCommandGroup.MODES
        ),
        SlashCommand(
            name = "think",
            title = "Думать",
            titleEn = "Think",
            description = "Включить размышления модели",
            descriptionEn = "Enable model reasoning",
            group = SlashCommandGroup.MODES
        )
    )

    /** Поиск по имени и алиасам. Регистр не важен, слэш можно не убирать. */
    fun find(nameOrAlias: String): SlashCommand? = findIn(all, nameOrAlias)

    fun findIn(commands: List<SlashCommand>, nameOrAlias: String): SlashCommand? {
        val clean = nameOrAlias.trim().removePrefix("/").lowercase()
        if (clean.isEmpty()) return null
        return commands.firstOrNull { command ->
            command.name == clean || command.aliases.any { it.lowercase() == clean }
        }
    }
}

/**
 * Разбор команд и подсказки для палитры.
 *
 * Правила намеренно строгие: команда должна начинаться со слэша и занимать
 * первое слово целиком. Путь вида /storage/emulated/0 не считается командой
 * и уходит модели как обычный текст.
 */
object SlashCommandParser {

    private val COMMAND_PATTERN = Regex("^/([^\\s/]+)(?:\\s+([\\s\\S]*))?$")

    fun parse(
        text: String,
        commands: List<SlashCommand> = SlashCommands.all
    ): ParsedSlashCommand? {
        val trimmed = text.trim()
        if (!trimmed.startsWith("/")) return null

        val match = COMMAND_PATTERN.matchEntire(trimmed) ?: return null
        val command = SlashCommands.findIn(commands, match.groupValues[1]) ?: return null
        return ParsedSlashCommand(command, match.groupValues[2].trim())
    }

    /**
     * Команды для палитры. Показываем только пока вводится первое слово:
     * после пробела начинаются аргументы, и палитра больше не нужна.
     */
    fun paletteMatches(
        text: String,
        commands: List<SlashCommand> = SlashCommands.all
    ): List<SlashCommand> {
        if (!text.startsWith("/")) return emptyList()
        if (text.any { it.isWhitespace() }) return emptyList()

        val query = text.removePrefix("/").lowercase()
        if (query.isEmpty()) return commands

        return commands.filter { command ->
            command.name.startsWith(query) ||
                    command.aliases.any { alias -> alias.lowercase().startsWith(query) }
        }
    }
}

/**
 * Запрос агенту, собранный из команды.
 *
 * В промпт уходит только текст после команды. Сама строка /plan или /search
 * в контекст модели не попадает: она управляет флагами хода, а не является
 * сообщением пользователя.
 */
data class SlashCommandAgentRequest(
    val prompt: String,
    val forceSearch: Boolean = false,
    val forcePlan: Boolean = false
)

object SlashCommandRequests {

    fun from(command: SlashCommand, args: String): SlashCommandAgentRequest? {
        command.promptTemplate?.let { template ->
            val prompt = CustomCommandValidation.expandPrompt(template, args)
            return prompt.takeIf { it.isNotBlank() }?.let { SlashCommandAgentRequest(it) }
        }

        val prompt = args.trim()
        if (prompt.isEmpty()) return null
        return when (command.name) {
            "plan" -> SlashCommandAgentRequest(prompt, forcePlan = true)
            "search" -> SlashCommandAgentRequest(prompt, forceSearch = true)
            else -> null
        }
    }
}
