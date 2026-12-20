package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.data.InstructionProfile
import com.runner.app.data.ReasoningEffort
import com.runner.app.tools.ShizukuBridge
import com.runner.app.tools.ShizukuState
import com.runner.app.tools.ShizukuStatus
import com.runner.app.ui.commands.SlashCommandGroup
import com.runner.app.ui.commands.SlashCommands
import com.runner.app.ui.components.CalloutKind
import com.runner.app.ui.components.ClipboardSnippet
import com.runner.app.ui.components.MentionParser
import com.runner.app.ui.parseTransferredSummaryBanner
import com.runner.app.util.AppLanguage
import com.runner.app.util.AppLocale
import com.runner.app.util.PluralUtils
import com.runner.app.util.PrefatoryText
import com.runner.app.util.tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppLocalizationTest {

    @After
    fun tearDown() {
        // Всегда возвращаем русскую локаль, чтобы не влиять на другие JVM-тесты.
        AppLocale.apply(AppLanguage.RUSSIAN)
    }

    @Test
    fun appLanguage_fromCode_parsesKnownAndFallsBack() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromCode("system"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromCode("ru"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode("EN"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromCode("unknown"))
        assertEquals(AppLanguage.RUSSIAN, AppLanguage.fromCode(null))
    }

    @Test
    fun resolveIsEnglish_respectsExplicitAndSystemLocale() {
        assertFalse(AppLocale.resolveIsEnglish(AppLanguage.RUSSIAN, Locale.US))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.ENGLISH, Locale.forLanguageTag("ru-RU")))
        assertFalse(AppLocale.resolveIsEnglish(AppLanguage.SYSTEM, Locale.forLanguageTag("ru-RU")))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.SYSTEM, Locale.US))
        assertTrue(AppLocale.resolveIsEnglish(AppLanguage.SYSTEM, Locale.GERMANY))
    }

    @Test
    fun tr_switchesDynamicallyBetweenRussianAndEnglish() {
        AppLocale.apply(AppLanguage.RUSSIAN)
        assertEquals("Настройки", tr("Настройки", "Settings"))
        assertEquals("ru", AppLocale.activeLocale().language)

        AppLocale.apply(AppLanguage.ENGLISH)
        assertEquals("Settings", tr("Настройки", "Settings"))
        assertEquals("en", AppLocale.activeLocale().language)
    }

    @Test
    fun pluralUtils_formatsRussianAndEnglishCorrectly() {
        AppLocale.apply(AppLanguage.RUSSIAN)
        assertEquals("1 файл", PluralUtils.files(1))
        assertEquals("2 файла", PluralUtils.files(2))
        assertEquals("5 файлов", PluralUtils.files(5))
        assertEquals("1 шаг", PluralUtils.steps(1))
        assertEquals("3 шага", PluralUtils.steps(3))

        AppLocale.apply(AppLanguage.ENGLISH)
        assertEquals("1 file", PluralUtils.files(1))
        assertEquals("2 files", PluralUtils.files(2))
        assertEquals("0 files", PluralUtils.files(0))
        assertEquals("1 step", PluralUtils.steps(1))
        assertEquals("3 steps", PluralUtils.steps(3))
        assertEquals("1 command", PluralUtils.commands(1))
        assertEquals("4 commands", PluralUtils.commands(4))
    }

    @Test
    fun systemPrompt_appendsEnglishNoteOnlyWhenEnglishActive() {
        AppLocale.apply(AppLanguage.RUSSIAN)
        val ruPrompt = AppSettings.buildFinalSystemPrompt("")
        assertFalse(ruPrompt.contains(AppSettings.ENGLISH_RESPONSE_NOTE))

        AppLocale.apply(AppLanguage.ENGLISH)
        val enPrompt = AppSettings.buildFinalSystemPrompt("")
        assertTrue(enPrompt.contains(AppSettings.ENGLISH_RESPONSE_NOTE))
    }

    @Test
    fun builtInProfilesAndReasoningEffort_localizeCleanly() {
        val defaultProfile = AppSettings.DEFAULT_PROFILES.first { it.id == AppSettings.DEFAULT_PROFILE_ID }
        val customProfile = InstructionProfile(
            id = "custom_1",
            title = "Мой профиль",
            instructions = "Пиши как техлид",
            isBuiltIn = false
        )

        AppLocale.apply(AppLanguage.RUSSIAN)
        assertEquals("Стандартный", defaultProfile.localizedTitle())
        assertEquals("Мой профиль", customProfile.localizedTitle())
        assertEquals("Быстро и экономно по токенам", ReasoningEffort.LOW.localizedSubtitle())

        AppLocale.apply(AppLanguage.ENGLISH)
        assertEquals("Default", defaultProfile.localizedTitle())
        assertEquals("Мой профиль", customProfile.localizedTitle())
        assertFalse(ReasoningEffort.LOW.localizedSubtitle().any { it in '\u0400'..'\u04FF' })
        assertTrue(ReasoningEffort.HIGH.localizedSubtitle().isNotBlank())
    }

    @Test
    fun slashCommandsAndCallouts_localizeDynamically() {
        val helpCmd = SlashCommands.all.first { it.name == "help" }

        AppLocale.apply(AppLanguage.RUSSIAN)
        assertEquals("Помощь", helpCmd.title)
        assertEquals("Задача", SlashCommandGroup.TASK.label)
        assertEquals("Заметка", CalloutKind.NOTE.displayTitle)
        assertEquals("Совет", CalloutKind.TIP.displayTitle)

        AppLocale.apply(AppLanguage.ENGLISH)
        assertEquals("Help", helpCmd.title)
        assertEquals("Task", SlashCommandGroup.TASK.label)
        assertEquals("Note", CalloutKind.NOTE.displayTitle)
        assertEquals("Tip", CalloutKind.TIP.displayTitle)
        assertEquals("Warning", CalloutKind.WARNING.displayTitle)
        assertEquals("Caution", CalloutKind.CAUTION.displayTitle)
    }

    @Test
    fun transferredSummaryBanner_supportsBothRussianAndEnglish() {
        AppLocale.apply(AppLanguage.ENGLISH)
        val enRaw = "Started a new chat with summary from \"Project Audit\":\n\n- Fixed bug"
        val parsedEn = parseTransferredSummaryBanner(enRaw)
        assertNotNull(parsedEn)
        assertEquals("Context from \"Project Audit\"", parsedEn!!.title)
        assertEquals("- Fixed bug", parsedEn.markdownBody)

        val ruRaw = "Открыт новый чат со сводкой из «Старый чат»:\n\n- Всё готово"
        val parsedRuInEnUi = parseTransferredSummaryBanner(ruRaw)
        assertNotNull(parsedRuInEnUi)
        assertEquals("Context from \"Старый чат\"", parsedRuInEnUi!!.title)
    }

    @Test
    fun clipboardBlocks_composeAndExtractInBothLanguages() {
        assertTrue(MentionParser.matchesClipboardMention("clipboard"))
        assertTrue(MentionParser.matchesClipboardMention("буфер"))

        AppLocale.apply(AppLanguage.ENGLISH)
        val composedEn = MentionParser.composePromptWithClipboard(
            rawPrompt = "Explain this",
            snippets = listOf(ClipboardSnippet(id = "1", text = "https://example.com"))
        )
        assertTrue(composedEn.contains("[Clipboard]"))
        assertEquals(listOf("https://example.com"), MentionParser.extractClipboardBlocks(composedEn))

        val ruBlocks = MentionParser.extractClipboardBlocks("[Буфер обмена]\nhello world\n[/Буфер обмена]")
        assertEquals(listOf("hello world"), ruBlocks)
    }

    @Test
    fun shizukuStatusAndPrefatoryText_workInEnglish() {
        AppLocale.apply(AppLanguage.ENGLISH)
        val readyText = ShizukuBridge.formatUserFacingStatus(
            status = ShizukuStatus(
                installed = true,
                binderAlive = true,
                permissionGranted = true,
                state = ShizukuState.READY,
                uid = 2000
            ),
            termuxFallbackAvailable = false
        )
        assertTrue(readyText.contains("Connected directly"))
        assertTrue(readyText.contains("ADB"))

        assertTrue(PrefatoryText.isPrefatory("Let me check the files…"))
        assertTrue(PrefatoryText.isPrefatory("Opening Settings"))
        assertFalse(PrefatoryText.isPrefatory("Done, updated the file successfully."))
    }
}
