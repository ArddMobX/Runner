package com.runner.app.util

import kotlin.math.abs

/**
 * Утилиты склонения русских числительных:
 * 1 шаг, 2 шага, 5 шагов
 * 1 действие, 2 действия, 5 действий
 * 1 файл, 2 файла, 5 файлов
 */
object PluralUtils {

    fun pluralWord(count: Int, one: String, few: String, many: String): String {
        val n = abs(count)
        val rem100 = n % 100
        val rem10 = n % 10
        return when {
            rem100 in 11..19 -> many
            rem10 == 1 -> one
            rem10 in 2..4 -> few
            else -> many
        }
    }

    fun pluralize(count: Int, one: String, few: String, many: String): String {
        return "$count ${pluralWord(count, one, few, many)}"
    }

    fun pluralWordEn(count: Int, singular: String, plural: String): String {
        return if (abs(count) == 1) singular else plural
    }

    fun pluralEn(count: Int, singular: String, plural: String): String {
        return "$count ${pluralWordEn(count, singular, plural)}"
    }

    fun pluralize(
        count: Int,
        one: String,
        few: String,
        many: String,
        enOne: String,
        enMany: String
    ): String {
        return if (AppLocale.isEnglish) {
            pluralEn(count, enOne, enMany)
        } else {
            pluralize(count, one, few, many)
        }
    }

    fun steps(count: Int): String = pluralize(count, "шаг", "шага", "шагов", "step", "steps")
    fun actions(count: Int): String = pluralize(count, "действие", "действия", "действий", "action", "actions")
    fun models(count: Int): String = pluralize(count, "модель", "модели", "моделей", "model", "models")
    fun files(count: Int): String = pluralize(count, "файл", "файла", "файлов", "file", "files")
    fun commands(count: Int): String = pluralize(count, "команда", "команды", "команд", "command", "commands")
    fun sources(count: Int): String = pluralize(count, "источник", "источника", "источников", "source", "sources")
}
