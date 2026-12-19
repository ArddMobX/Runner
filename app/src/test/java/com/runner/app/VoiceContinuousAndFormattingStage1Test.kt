package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.util.VoiceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceContinuousAndFormattingStage1Test {

    @Test
    fun `looksLikeQuestion detects Russian and English questions and ignores commands`() {
        assertTrue(VoiceManager.looksLikeQuestion("как найти тяжелые файлы"))
        assertTrue(VoiceManager.looksLikeQuestion("можно ли сделать это без API"))
        assertTrue(VoiceManager.looksLikeQuestion("работает ли непрерывная запись"))
        assertTrue(VoiceManager.looksLikeQuestion("Почему сервер вернул ошибку"))
        assertTrue(VoiceManager.looksLikeQuestion("how does continuous voice mode work"))

        assertFalse(VoiceManager.looksLikeQuestion("открой настройки и проверь сеть"))
        assertFalse(VoiceManager.looksLikeQuestion("проверь папку загрузок"))
        assertFalse(VoiceManager.looksLikeQuestion("привет"))
    }

    @Test
    fun `formatVoiceUtterance capitalizes inserts safe commas and adds terminal punctuation`() {
        val statement = VoiceManager.formatVoiceUtterance(
            raw = "  хочу сделать так чтобы запись не выключалась но не тратила лишние токены  ",
            finalize = true
        )
        assertEquals(
            "Хочу сделать так, чтобы запись не выключалась, но не тратила лишние токены.",
            statement
        )

        val question = VoiceManager.formatVoiceUtterance(
            raw = "можно ли убрать синие иконки на пустом экране",
            finalize = true
        )
        assertEquals("Можно ли убрать синие иконки на пустом экране?", question)

        val shortGreeting = VoiceManager.formatVoiceUtterance(raw = "привет", finalize = true)
        assertEquals("Привет", shortGreeting)

        val draftPartial = VoiceManager.formatVoiceUtterance(
            raw = "проверь логи в папке",
            finalize = false
        )
        assertEquals("Проверь логи в папке", draftPartial)
    }

    @Test
    fun `formatVoiceUtterance respects existing STT punctuation and fixes spacing`() {
        val fromSystemStt = VoiceManager.formatVoiceUtterance(
            raw = "привет , проверь логи . потом открой отчет",
            finalize = true
        )
        assertEquals("Привет, проверь логи. Потом открой отчет.", fromSystemStt)
    }

    @Test
    fun `mergeVoiceTranscript preserves draft combines pause segments and deduplicates repeats`() {
        val merged = VoiceManager.mergeVoiceTranscript(
            initialPrefix = "Задача:",
            committedSegments = listOf(
                "проверь папку загрузок",
                "проверь папку загрузок",
                "можно ли удалить старые архивы"
            ),
            activePartial = "оставь только свежие документы",
            finalize = false
        )
        assertEquals(
            "Задача: Проверь папку загрузок. Можно ли удалить старые архивы? Оставь только свежие документы",
            merged
        )

        val finalized = VoiceManager.mergeVoiceTranscript(
            initialPrefix = "",
            committedSegments = listOf(
                "сделай так чтобы микрофон не выключался при паузе",
                "а когда я закончу расставь запятые"
            ),
            activePartial = "",
            finalize = true
        )
        assertEquals(
            "Сделай так, чтобы микрофон не выключался при паузе. А когда я закончу расставь запятые.",
            finalized
        )
    }

    @Test
    fun `mergeVoiceTranscript ignores duplicate active partial matching last segment`() {
        val merged = VoiceManager.mergeVoiceTranscript(
            initialPrefix = "",
            committedSegments = listOf("проверь свободное место"),
            activePartial = "Проверь свободное место.",
            finalize = false
        )
        assertEquals("Проверь свободное место", merged)
    }

    @Test
    fun `shouldPolishVoiceTranscript checks toggle provider and minimum utterance length`() {
        assertFalse(AppSettings().voicePolishWithModel)
        assertFalse(
            VoiceManager.shouldPolishVoiceTranscript(
                text = "Длинное предложение для проверки полировки текста.",
                polishEnabled = false,
                hasProvider = true
            )
        )
        assertFalse(
            VoiceManager.shouldPolishVoiceTranscript(
                text = "Длинное предложение для проверки полировки текста.",
                polishEnabled = true,
                hasProvider = false
            )
        )
        assertFalse(
            VoiceManager.shouldPolishVoiceTranscript(
                text = "Привет мир",
                polishEnabled = true,
                hasProvider = true
            )
        )
        assertTrue(
            VoiceManager.shouldPolishVoiceTranscript(
                text = "Проверь пожалуйста папку загрузок и удали дубликаты",
                polishEnabled = true,
                hasProvider = true
            )
        )
    }

    @Test
    fun `sanitizePolishedVoiceReply unwraps quotes and rejects hallucinated answers`() {
        val original = "Проверь пожалуйста папку загрузок и если там есть дубликаты удали их."
        assertEquals(
            "Проверь, пожалуйста, папку загрузок, и, если там есть дубликаты, удали их.",
            VoiceManager.sanitizePolishedVoiceReply(
                original = original,
                reply = "«Проверь, пожалуйста, папку загрузок, и, если там есть дубликаты, удали их.»"
            )
        )
        assertEquals(
            "Проверь, пожалуйста, папку загрузок, и если там есть дубликаты, удали их.",
            VoiceManager.sanitizePolishedVoiceReply(
                original = original,
                reply = "```\nПроверь, пожалуйста, папку загрузок, и если там есть дубликаты, удали их.\n```"
            )
        )
        // Если модель вместо корректуры начала отвечать длинной инструкцией — отбрасываем.
        assertNull(
            VoiceManager.sanitizePolishedVoiceReply(
                original = "Как проверить свободное место на телефоне?",
                reply = "Чтобы проверить свободное место на телефоне, откройте Настройки -> Хранилище и посмотрите разбивку по категориям файлов, кэшу и приложениям."
            )
        )
        assertNull(VoiceManager.sanitizePolishedVoiceReply(original, "   "))
        assertNull(VoiceManager.sanitizePolishedVoiceReply(original, "Ок."))
    }
}
