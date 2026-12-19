package com.runner.app

import androidx.compose.ui.graphics.Color
import com.runner.app.ui.ChatMessage
import com.runner.app.ui.MessageRole
import com.runner.app.ui.components.renderInlineMarkdown
import com.runner.app.ui.formatDuration
import com.runner.app.ui.formatResponseStatsParts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiRedesignStage3Test {

    @Test
    fun `renderInlineMarkdown uses custom neutral colors for inline code when provided`() {
        val neutralBg = Color(0xFF2B2B2B)
        val neutralFg = Color(0xFFE6E6E6)
        val annotated = renderInlineMarkdown(
            text = "Встреча: `Вторник 13.20` и [ссылка](https://example.com).",
            primaryColor = Color(0xFFD8A464),
            secondaryColor = Color(0xFF80CBC4),
            codeBackgroundColor = neutralBg,
            codeTextColor = neutralFg
        )

        val codeSpan = annotated.spanStyles.firstOrNull { it.item.background == neutralBg }
        assertTrue(codeSpan != null)
        assertEquals(neutralFg, codeSpan!!.item.color)
        assertTrue(annotated.spanStyles.any { it.item.color == Color(0xFFD8A464) })
    }

    @Test
    fun `formatResponseStatsParts formats clean stats without clock emoji and filters absurd provider usage`() {
        val cleanMsg = ChatMessage(
            role = MessageRole.ASSISTANT,
            content = "Привет! Чем помочь?",
            durationMs = 3_500L,
            promptTokens = 5_713,
            completionTokens = 6,
            tokensPerSecond = 42.4
        )
        val parts = formatResponseStatsParts(cleanMsg)
        assertEquals(3, parts.size)
        assertEquals(formatDuration(3_500L), parts[0])
        assertFalse(parts[0].contains("⏱"))
        assertEquals("5\u00A0713→6 ток.", parts[1])
        assertEquals("42 т/с", parts[2])

        val absurdMsg = ChatMessage(
            role = MessageRole.ASSISTANT,
            content = "Ок",
            durationMs = 900L,
            promptTokens = 100,
            completionTokens = 17_000,
            tokensPerSecond = 9_000.0
        )
        val filteredParts = formatResponseStatsParts(absurdMsg)
        assertEquals(listOf("900 мс"), filteredParts)

        val emptyMsg = ChatMessage(role = MessageRole.ASSISTANT, content = "Привет")
        assertTrue(formatResponseStatsParts(emptyMsg).isEmpty())
    }
}
