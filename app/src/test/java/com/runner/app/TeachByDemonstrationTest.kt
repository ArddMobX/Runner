package com.runner.app

import com.runner.app.data.MacroActionType
import com.runner.app.data.MacroCompiler
import com.runner.app.data.MacroJsonCodec
import com.runner.app.data.MacroParam
import com.runner.app.data.MacroParamResolver
import com.runner.app.data.MacroStep
import com.runner.app.data.UiMacro
import com.runner.app.service.MacroElementMatcher
import com.runner.app.service.MacroNodeSnapshot
import com.runner.app.service.MacroPlayResult
import com.runner.app.service.MacroPlayer
import com.runner.app.service.MacroRecorder
import com.runner.app.service.RecordedEventSample
import com.runner.app.ui.commands.SlashCommandParser
import com.runner.app.util.AppLanguage
import com.runner.app.util.AppLocale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachByDemonstrationTest {

    @After
    fun tearDown() {
        try {
            MacroRecorder.cancelRecording(returnToApp = false)
        } finally {
            AppLocale.apply(AppLanguage.RUSSIAN)
        }
    }

    @Test
    fun macroJsonCodec_roundTripsComplexMacroAccurately() {
        val original = UiMacro(
            id = "macro-1",
            name = "Написать в Telegram",
            commandName = "tg_send",
            description = "Открывает чат с \"контактом\" и отправляет текст",
            startPackage = "org.telegram.messenger",
            params = listOf(
                MacroParam(key = "contact", label = "Контакт", defaultValue = "Алиса"),
                MacroParam(key = "message", label = "Сообщение", defaultValue = "Привет!")
            ),
            steps = listOf(
                MacroStep(type = MacroActionType.OPEN_APP, packageName = "org.telegram.messenger"),
                MacroStep(
                    type = MacroActionType.CLICK,
                    packageName = "org.telegram.messenger",
                    viewId = "org.telegram.messenger:id/search_button",
                    contentDesc = "Поиск",
                    className = "Image",
                    relX = 0.9125f,
                    relY = 0.0650f,
                    note = "Открыть поиск"
                ),
                MacroStep(
                    type = MacroActionType.TYPE_TEXT,
                    packageName = "org.telegram.messenger",
                    viewId = "org.telegram.messenger:id/search_input",
                    inputValue = "{{contact}}"
                )
            ),
            createdAt = 1_700_000_000_000L,
            lastRunAt = 1_700_000_500_000L,
            runCount = 4
        )

        val encoded = MacroJsonCodec.encodeList(listOf(original))
        val decoded = MacroJsonCodec.decodeList(encoded)

        assertEquals(1, decoded.size)
        val restored = decoded.first()
        assertEquals(original.id, restored.id)
        assertEquals(original.name, restored.name)
        assertEquals(original.commandName, restored.commandName)
        assertEquals(original.description, restored.description)
        assertEquals(original.params, restored.params)
        assertEquals(original.steps.size, restored.steps.size)
        assertEquals(original.steps[1].viewId, restored.steps[1].viewId)
        assertEquals(0.9125f, restored.steps[1].relX!!, 0.001f)
        assertEquals(original.runCount, restored.runCount)
    }

    @Test
    fun paramResolver_handlesTransliterationUniqueSlugsAndArgsParsing() {
        assertEquals("napisat_mame", MacroParamResolver.sanitizeSlug("Написать маме!"))
        assertEquals(
            "tg_send_2",
            MacroParamResolver.uniqueSlug("tg_send", setOf("tg_send"))
        )

        val params = listOf(
            MacroParam("contact", "Contact", "DefaultContact"),
            MacroParam("text", "Text", "Hi")
        )
        val named = MacroParamResolver.parseCommandArgs("contact=\"Иван Петров\" text='Буду через 10 мин'", params)
        assertEquals("Иван Петров", named["contact"])
        assertEquals("Буду через 10 мин", named["text"])

        val positional = MacroParamResolver.parseCommandArgs("Алиса \"Готово\"", params)
        assertEquals("Алиса", positional["contact"])
        assertEquals("Готово", positional["text"])

        val single = MacroParamResolver.parseCommandArgs("курс доллара сегодня", listOf(MacroParam("query", "Query")))
        assertEquals("курс доллара сегодня", single["query"])
    }

    @Test
    fun macroRecorder_coalescesTypingSkipsPasswordsAndSensitiveApps() {
        MacroRecorder.startForTest(ownPackage = "com.runner.app")

        // Runner и клавиатура игнорируются
        MacroRecorder.recordSample(RecordedEventSample(RecordedEventSample.Kind.CLICK, "com.runner.app", text = "Стоп"))
        MacroRecorder.recordSample(RecordedEventSample(RecordedEventSample.Kind.CLICK, "com.google.android.inputmethod.latin", text = "a"))

        // Банк игнорируется
        MacroRecorder.recordSample(RecordedEventSample(RecordedEventSample.Kind.CLICK, "ru.sberbankmobile", text = "Перевод"))

        // Реальное приложение: открылось -> клик на поиск -> набор по буквам -> поле пароля (пропуск) -> клик отправить
        MacroRecorder.recordSample(RecordedEventSample(RecordedEventSample.Kind.WINDOW_CHANGED, "org.telegram.messenger", timestampMs = 1000))
        MacroRecorder.recordSample(
            RecordedEventSample(
                kind = RecordedEventSample.Kind.CLICK,
                packageName = "org.telegram.messenger",
                viewId = "org.telegram.messenger:id/search_input",
                className = "EditText",
                timestampMs = 1500
            )
        )
        MacroRecorder.recordSample(
            RecordedEventSample(
                kind = RecordedEventSample.Kind.TEXT_CHANGED,
                packageName = "org.telegram.messenger",
                viewId = "org.telegram.messenger:id/search_input",
                inputValue = "Ал",
                timestampMs = 1600
            )
        )
        MacroRecorder.recordSample(
            RecordedEventSample(
                kind = RecordedEventSample.Kind.TEXT_CHANGED,
                packageName = "org.telegram.messenger",
                viewId = "org.telegram.messenger:id/search_input",
                inputValue = "Алиса",
                timestampMs = 1700
            )
        )
        // Поле пароля не должно попасть в запись
        MacroRecorder.recordSample(
            RecordedEventSample(
                kind = RecordedEventSample.Kind.TEXT_CHANGED,
                packageName = "org.telegram.messenger",
                viewId = "org.telegram.messenger:id/pass",
                inputValue = "secret123",
                isPassword = true,
                timestampMs = 1800
            )
        )
        // Два быстрых скролла вниз должны склеиться в один
        MacroRecorder.recordSample(
            RecordedEventSample(
                kind = RecordedEventSample.Kind.SCROLLED,
                packageName = "org.telegram.messenger",
                scrollDirection = "down",
                timestampMs = 2000
            )
        )
        MacroRecorder.recordSample(
            RecordedEventSample(
                kind = RecordedEventSample.Kind.SCROLLED,
                packageName = "org.telegram.messenger",
                scrollDirection = "down",
                timestampMs = 2300
            )
        )

        val steps = MacroRecorder.finishRecording(returnToApp = false)
        // OPEN_APP -> (клик в EditText убран т.к. сразу TYPE_TEXT в тот же viewId) -> TYPE_TEXT("Алиса") -> SCROLL("down")
        assertEquals(3, steps.size)
        assertEquals(MacroActionType.OPEN_APP, steps[0].type)
        assertEquals("org.telegram.messenger", steps[0].packageName)
        assertEquals(MacroActionType.TYPE_TEXT, steps[1].type)
        assertEquals("Алиса", steps[1].inputValue)
        assertEquals(MacroActionType.SCROLL, steps[2].type)
        assertEquals("down", steps[2].scrollDirection)
    }

    @Test
    fun macroCompiler_mergesLlmJsonPreservingExactViewIdsAndCoordinates() {
        val raw = listOf(
            MacroStep(type = MacroActionType.OPEN_APP, packageName = "org.telegram.messenger"),
            MacroStep(
                type = MacroActionType.TYPE_TEXT,
                packageName = "org.telegram.messenger",
                viewId = "org.telegram.messenger:id/msg_input",
                relX = 0.42f,
                relY = 0.92f,
                inputValue = "Привет"
            ),
            MacroStep(
                type = MacroActionType.CLICK,
                packageName = "org.telegram.messenger",
                viewId = "org.telegram.messenger:id/send_btn",
                contentDesc = "Отправить",
                relX = 0.93f,
                relY = 0.92f
            )
        )

        val llmReply = """
            ```json
            {
              "name": "Отправить в Telegram",
              "commandName": "tg_msg",
              "description": "Отправляет сообщение в открытом чате Telegram",
              "params": [
                {"key": "message", "label": "Текст сообщения", "defaultValue": "Привет"}
              ],
              "steps": [
                {"sourceIndex": 0, "type": "open_app", "note": "Открыть Telegram"},
                {"sourceIndex": 1, "type": "type_text", "inputValue": "{{message}}", "note": "Ввести сообщение"},
                {"sourceIndex": 2, "type": "click", "note": "Нажать «Отправить»"}
              ]
            }
            ```
        """.trimIndent()

        val compiled = MacroCompiler.parseCompiledResponse(llmReply, raw)
        assertEquals("Отправить в Telegram", compiled.name)
        assertEquals("tg_msg", compiled.commandName)
        assertEquals(1, compiled.params.size)
        assertEquals("message", compiled.params.first().key)
        assertEquals(3, compiled.steps.size)
        // Исходные viewId и координаты сохранены без потерь!
        assertEquals("org.telegram.messenger:id/msg_input", compiled.steps[1].viewId)
        assertEquals("{{message}}", compiled.steps[1].inputValue)
        assertEquals(0.42f, compiled.steps[1].relX!!, 0.001f)
        assertEquals("org.telegram.messenger:id/send_btn", compiled.steps[2].viewId)
        assertEquals("Отправить", compiled.steps[2].contentDesc)

        // При мусорном ответе модели срабатывает чистый локальный фолбэк.
        val fallback = MacroCompiler.parseCompiledResponse("not json at all", raw, userHint = "Тест")
        assertEquals("Тест", fallback.name)
        assertEquals(1, fallback.params.size)
        assertEquals("{{text}}", fallback.steps[1].inputValue)
    }

    @Test
    fun elementMatcher_distinguishesListItemsAndAvoidsBlindFallbackForLabeledButtons() {
        val listNodes = listOf(
            MacroNodeSnapshot(id = 1, viewId = "app:id/chat_title", text = "Боб", isClickable = true, centerY = 300f),
            MacroNodeSnapshot(id = 2, viewId = "app:id/chat_title", text = "Алиса", isClickable = true, centerY = 600f),
            MacroNodeSnapshot(id = 3, viewId = "app:id/send", description = "Отправить", isClickable = true, centerY = 2100f)
        )

        val aliceStep = MacroStep(
            type = MacroActionType.CLICK,
            packageName = "app",
            viewId = "app:id/chat_title",
            text = "Алиса",
            relX = 0.3f,
            relY = 0.25f
        )
        val matched = MacroElementMatcher.findBestMatch(aliceStep, listNodes)
        assertNotNull(matched)
        assertEquals(2, matched!!.nodeId)

        // Если «Виктор» отсутствует на экране, матчер НЕ должен кликать по Бобу/Алисе по тому же viewId!
        val missingContactStep = aliceStep.copy(text = "Виктор")
        assertNull(MacroElementMatcher.findBestMatch(missingContactStep, listNodes))
        assertFalse(MacroElementMatcher.canFallbackToCoordinates(missingContactStep, "app"))

        // Безымянная иконка (без viewId/text/desc) в том же приложении может использовать относительные координаты.
        val unlabeledIconStep = MacroStep(
            type = MacroActionType.CLICK,
            packageName = "app",
            relX = 0.85f,
            relY = 0.12f
        )
        assertTrue(MacroElementMatcher.canFallbackToCoordinates(unlabeledIconStep, "app"))
        assertFalse(MacroElementMatcher.canFallbackToCoordinates(unlabeledIconStep, "other.app"))
    }

    @Test
    fun selfHealingPromptAndSlashCommand_workInBothLanguages() {
        val parsed = SlashCommandParser.parse("/macro tg_msg привет")
        assertNotNull(parsed)
        assertEquals("macro", parsed!!.command.name)
        assertEquals("tg_msg привет", parsed.args)

        val failure = MacroPlayResult.NeedsSelfHealing(
            macro = UiMacro(name = "Telegram Msg", commandName = "tg_msg", description = "Send message"),
            failedStepIndex = 1,
            totalSteps = 3,
            failedStep = MacroStep(type = MacroActionType.CLICK, text = "Отправить"),
            reason = "Element not found",
            completedDescriptions = listOf("Open Telegram"),
            remainingSteps = listOf(MacroStep(type = MacroActionType.CLICK, text = "Отправить")),
            resolvedParams = emptyMap()
        )

        AppLocale.apply(AppLanguage.RUSSIAN)
        val ruPrompt = MacroPlayer.buildSelfHealingPrompt(failure)
        assertTrue(ruPrompt.contains("self-healing"))
        assertTrue(ruPrompt.contains("2/3"))

        AppLocale.apply(AppLanguage.ENGLISH)
        val enPrompt = MacroPlayer.buildSelfHealingPrompt(failure)
        assertTrue(enPrompt.contains("Self-healing macro"))
        assertTrue(enPrompt.contains("ui_inspect"))
        assertEquals("Macro", parsed.command.title)
    }
}
