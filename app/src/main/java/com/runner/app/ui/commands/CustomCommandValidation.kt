package com.runner.app.ui.commands

import com.runner.app.util.tr

/**
 * Проверка и разворачивание своих команд.
 *
 * Имя живёт отдельно от промпта: по нему команда находится в палитре, а
 * шаблон может быть каким угодно длинным.
 */
object CustomCommandValidation {

    const val MAX_NAME_LENGTH = 24
    const val MAX_DESCRIPTION_LENGTH = 160
    const val MAX_ARGS_HINT_LENGTH = 60
    const val MAX_PROMPT_LENGTH = 8_000

    private val NAME_PATTERN = Regex("^[a-z][a-z0-9_-]{0,23}$")

    fun normalizeName(raw: String): String =
        raw.trim().removePrefix("/").lowercase()

    fun validateName(raw: String): String? {
        val name = normalizeName(raw)
        return when {
            name.isEmpty() -> tr("Введите имя команды", "Enter a command name")
            !NAME_PATTERN.matches(name) -> tr(
                "Имя: латиница, цифры, _ и -, до $MAX_NAME_LENGTH символов, начинается с буквы",
                "Use letters, digits, _ or -, up to $MAX_NAME_LENGTH chars, starting with a letter"
            )
            SlashCommands.find(name) != null -> tr(
                "Имя /$name уже занято встроенной командой",
                "/$name is reserved by a built-in command"
            )
            else -> null
        }
    }

    fun validatePrompt(raw: String): String? = when {
        raw.isBlank() -> tr("Промпт не может быть пустым", "Prompt cannot be empty")
        raw.length > MAX_PROMPT_LENGTH -> tr(
            "Промпт длиннее $MAX_PROMPT_LENGTH символов",
            "Prompt exceeds $MAX_PROMPT_LENGTH characters"
        )
        else -> null
    }

    /**
     * Подставляет текст после команды.
     *
     * Если в шаблоне есть {{args}}, он заменяется. Если плейсхолдера нет,
     * аргументы добавляются в конец отдельным блоком, чтобы не потерялись.
     */
    fun expandPrompt(template: String, args: String): String {
        val cleanTemplate = template.trim()
        val cleanArgs = args.trim()
        return when {
            cleanTemplate.contains("{{args}}") ->
                cleanTemplate.replace("{{args}}", cleanArgs).trim()
            cleanArgs.isEmpty() -> cleanTemplate
            else -> cleanTemplate + "\n\n" + cleanArgs
        }
    }
}
