package com.runner.app.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.Locale

/**
 * Язык интерфейса Runner.
 * - [SYSTEM] — подстраивается под системную локаль Android (русский для `ru`, английский для остальных).
 * - [RUSSIAN] — всегда русский.
 * - [ENGLISH] — всегда английский.
 */
enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    RUSSIAN("ru"),
    ENGLISH("en");

    companion object {
        fun fromCode(raw: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: RUSSIAN
    }
}

/**
 * Реактивный переключатель языка приложения на базе Compose `mutableStateOf`.
 *
 * Позволяет мгновенно переключать язык во всём интерфейсе, ViewModel,
 * уведомлениях, голосовом вводе и промпте модели без пересоздания Activity.
 */
object AppLocale {
    /** true — активен английский интерфейс; false — русский. */
    var isEnglish by mutableStateOf(false)

    var selectedLanguage by mutableStateOf(AppLanguage.RUSSIAN)
        private set

    fun resolveIsEnglish(
        language: AppLanguage,
        systemLocale: Locale = Locale.getDefault()
    ): Boolean = when (language) {
        AppLanguage.RUSSIAN -> false
        AppLanguage.ENGLISH -> true
        AppLanguage.SYSTEM -> !systemLocale.language.equals("ru", ignoreCase = true)
    }

    fun apply(
        language: AppLanguage,
        systemLocale: Locale = Locale.getDefault()
    ) {
        selectedLanguage = language
        isEnglish = resolveIsEnglish(language, systemLocale)
    }

    fun activeLocale(): Locale =
        if (isEnglish) Locale.US else Locale.forLanguageTag("ru-RU")
}

/** Возвращает строку на текущем языке интерфейса Runner (реактивно внутри Compose). */
fun tr(ru: String, en: String): String = if (AppLocale.isEnglish) en else ru

/**
 * Синхронизирует [AppLocale] с настройкой пользователя и перечитывает системную локаль
 * при возврате приложения на передний план.
 */
@Composable
fun ApplyLanguageSetting(language: AppLanguage) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, language) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                AppLocale.apply(language)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    SideEffect {
        AppLocale.apply(language)
    }
}
