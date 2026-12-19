package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.util.SetOfMarkOverlay
import com.runner.app.util.SomCandidate
import com.runner.app.util.SomRect
import com.runner.app.util.SomVisionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetOfMarkOverlayTest {

    @Test
    fun `selectSomCandidates filters backdrops slivers and prioritizes unlabeled controls`() {
        val screenW = 1080
        val screenH = 2400
        val candidates = listOf(
            // Полноэкранный скролл-контейнер должен отброситься, если есть кнопки.
            SomCandidate(1, SomRect(0, 0, 1080, 2350), false, false, true, null, false),
            // Обычная неинтерактивная подпись — пропускается.
            SomCandidate(2, SomRect(40, 100, 400, 160), false, false, false, null, true),
            // Микро-элемент < 12px — пропускается.
            SomCandidate(3, SomRect(10, 10, 18, 18), true, false, false, null, false),
            // Вне экрана — пропускается.
            SomCandidate(4, SomRect(1200, 100, 1300, 180), true, false, false, null, true),
            // Кнопка с текстом.
            SomCandidate(5, SomRect(50, 300, 350, 400), true, false, false, null, true),
            // Иконка без подписи (WebView / карта) — высокий приоритет.
            SomCandidate(6, SomRect(900, 100, 1020, 220), true, false, false, null, false),
            // Поле ввода — высший приоритет.
            SomCandidate(7, SomRect(50, 500, 1000, 620), true, true, false, null, false)
        )

        val selected = SetOfMarkOverlay.selectSomCandidates(candidates, screenW, screenH, maxMarks = 2)
        // Из 3 валидных (5, 6, 7) при лимите 2 должны остаться поле ввода (#7) и безымянная иконка (#6).
        assertEquals(listOf(6, 7), selected.map { it.elementId })

        val allValid = SetOfMarkOverlay.selectSomCandidates(candidates, screenW, screenH, maxMarks = 10)
        assertEquals(listOf(5, 6, 7), allValid.map { it.elementId })
    }

    @Test
    fun `computeSomMarks scales bounds clamps inside bitmap and avoids badge overlap`() {
        val (targetW, targetH) = SetOfMarkOverlay.computeTargetSize(1080, 2400, 1080)
        assertEquals(486, targetW)
        assertEquals(1080, targetH)

        // Три плотные иконки на одном и том же левом верхнем краю тулбара.
        val denseButtons = listOf(
            SomCandidate(10, SomRect(0, 0, 120, 120), true, false, false, null, false),
            SomCandidate(11, SomRect(8, 8, 128, 128), true, false, false, null, false),
            SomCandidate(12, SomRect(16, 16, 136, 136), true, false, false, null, false)
        )

        val marks = SetOfMarkOverlay.computeSomMarks(
            candidates = denseButtons,
            screenWidth = 1080,
            screenHeight = 2400,
            bitmapWidth = targetW,
            bitmapHeight = targetH
        )
        assertEquals(3, marks.size)
        for (mark in marks) {
            assertTrue(mark.badgeRect.left >= 0)
            assertTrue(mark.badgeRect.top >= 0)
            assertTrue(mark.badgeRect.right <= targetW)
            assertTrue(mark.badgeRect.bottom <= targetH)
        }
        // Бирки не должны полностью накладываться друг на друга.
        assertFalse(marks[0].badgeRect.intersects(marks[1].badgeRect))
        assertFalse(marks[1].badgeRect.intersects(marks[2].badgeRect))
        assertFalse(marks[0].badgeRect.intersects(marks[2].badgeRect))
    }

    @Test
    fun `somVisionPolicy distinguishes vision text-only models and 400 image errors`() {
        assertTrue(AppSettings().liveSetOfMarkEnabled)

        assertTrue(SomVisionPolicy.likelySupportsVision("gemini-4-helium"))
        assertTrue(SomVisionPolicy.likelySupportsVision("openai/gpt-4o-mini"))
        assertTrue(SomVisionPolicy.likelySupportsVision("anthropic/claude-sonnet-4"))
        assertTrue(SomVisionPolicy.likelySupportsVision("qwen/qwen2.5-vl-72b-instruct"))

        assertFalse(SomVisionPolicy.likelySupportsVision("deepseek-chat"))
        assertFalse(SomVisionPolicy.likelySupportsVision("deepseek-reasoner"))
        assertFalse(SomVisionPolicy.likelySupportsVision("llama-3.3-70b-versatile"))
        assertFalse(SomVisionPolicy.likelySupportsVision("o3-mini"))

        assertTrue(
            SomVisionPolicy.isVisionUnsupportedError(
                "HTTP 400: No endpoints found that support image input for this model"
            )
        )
        assertTrue(
            SomVisionPolicy.isVisionUnsupportedError(
                "Invalid request: image_url is not supported"
            )
        )
        assertFalse(SomVisionPolicy.isVisionUnsupportedError("HTTP 429: rate limit exceeded"))
        assertFalse(SomVisionPolicy.isVisionUnsupportedError("Таймаут подключения к серверу"))
    }

    @Test
    fun `isSomTaggedMessage distinguishes SoM screenshots from regular user photos`() {
        val caption = SetOfMarkOverlay.buildSomCaption(14)
        assertTrue(caption.startsWith(SetOfMarkOverlay.SOM_MESSAGE_PREFIX))
        assertTrue(caption.contains("14"))

        // Наш SoM-скриншот распознаётся для последующей очистки на новом шаге.
        assertTrue(
            SetOfMarkOverlay.isSomTaggedMessage(
                role = "user",
                textParts = listOf(caption),
                hasImagePart = true
            )
        )
        // Обычное фото, приложенное пользователем, НЕ помечается как SoM и не удаляется.
        assertFalse(
            SetOfMarkOverlay.isSomTaggedMessage(
                role = "user",
                textParts = listOf("Что на этом фото?"),
                hasImagePart = true
            )
        )
        // Уже очищенное текстовое сообщение (без image_url) больше не считается активным SoM.
        assertFalse(
            SetOfMarkOverlay.isSomTaggedMessage(
                role = "user",
                textParts = listOf(caption),
                hasImagePart = false
            )
        )
        assertFalse(
            SetOfMarkOverlay.isSomTaggedMessage(
                role = "assistant",
                textParts = listOf(caption),
                hasImagePart = true
            )
        )
    }
}
