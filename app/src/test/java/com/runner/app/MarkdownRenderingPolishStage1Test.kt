package com.runner.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.runner.app.ui.components.CalloutKind
import com.runner.app.ui.components.INLINE_CODE_TAG
import com.runner.app.ui.components.exportTableToPlainText
import com.runner.app.ui.components.parseBlockquoteCallout
import com.runner.app.ui.components.renderInlineMarkdown
import com.runner.app.ui.components.shouldUseInlineChips
import com.runner.app.ui.components.sliceCodeForCollapse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownRenderingPolishStage1Test {

    @Test
    fun `inline code renders uniformly with INLINE_CODE_TAG and normal weight inside bold`() {
        assertFalse(shouldUseInlineChips("Проектная (`charge_full_design`): 4000 мАч"))

        val annotated = renderInlineMarkdown(
            text = "**Счётчик заряда (`charge_counter`):** 1527 мАч и *(`Discharging`)*",
            primaryColor = Color(0xFFD8A464),
            secondaryColor = Color(0xFF80CBC4),
            codeBackgroundColor = Color.Transparent,
            codeTextColor = Color.White
        )

        assertEquals("Счётчик заряда (charge_counter): 1527 мАч и (Discharging)", annotated.text)

        val codeRanges = annotated.getStringAnnotations(INLINE_CODE_TAG, 0, annotated.length)
        assertEquals(2, codeRanges.size)
        assertEquals("charge_counter", annotated.text.substring(codeRanges[0].start, codeRanges[0].end))
        assertEquals("Discharging", annotated.text.substring(codeRanges[1].start, codeRanges[1].end))

        val codeSpans = annotated.spanStyles.filter { it.start == codeRanges[0].start && it.end == codeRanges[0].end }
        assertTrue(codeSpans.any { it.item.fontWeight == FontWeight.Normal && it.item.fontStyle == FontStyle.Normal })
        // При Color.Transparent фон рисуется через drawBehind, а не острым SpanStyle.background.
        assertTrue(codeSpans.all { it.item.background == Color.Unspecified })
    }

    @Test
    fun `html br tags become newlines outside inline code and stay literal inside backticks`() {
        val annotated = renderInlineMarkdown(
            text = "Строка 1<br> Строка 2<br/>Строка 3<BR />и тег `<br>` в коде"
        )
        assertEquals("Строка 1\nСтрока 2\nСтрока 3\nи тег <br> в коде", annotated.text)
    }

    @Test
    fun `parseBlockquoteCallout recognizes all GitHub alert kinds and ignores plain quotes`() {
        val tip = parseBlockquoteCallout("[!TIP]\nИспользуй `shizuku_run` для системных команд.")
        assertNotNull(tip)
        assertEquals(CalloutKind.TIP, tip!!.kind)
        assertEquals("Используй `shizuku_run` для системных команд.", tip.body)

        val warn = parseBlockquoteCallout("[!warning]\nНе удаляй системные файлы.")
        assertNotNull(warn)
        assertEquals(CalloutKind.WARNING, warn!!.kind)
        assertEquals("Не удаляй системные файлы.", warn.body)

        assertEquals(CalloutKind.NOTE, parseBlockquoteCallout("[!NOTE]\nТекст")?.kind)
        assertEquals(CalloutKind.IMPORTANT, parseBlockquoteCallout("[!IMPORTANT]\nТекст")?.kind)
        assertEquals(CalloutKind.CAUTION, parseBlockquoteCallout("[!CAUTION]\nТекст")?.kind)

        assertNull(parseBlockquoteCallout("Обычная цитата без маркера."))
        assertNull(parseBlockquoteCallout("[!UNKNOWN]\nТекст"))
    }

    @Test
    fun `sliceCodeForCollapse keeps short blocks and slices long blocks cleanly`() {
        val shortCode = (1..20).joinToString("\n") { "line $it" }
        val (shortPreview, shortHidden) = sliceCodeForCollapse(shortCode, maxLines = 26)
        assertEquals(shortCode, shortPreview)
        assertEquals(0, shortHidden)

        val longCode = (1..40).joinToString("\n") { "line $it" }
        val (longPreview, longHidden) = sliceCodeForCollapse(longCode, maxLines = 26)
        assertEquals(26, longPreview.lines().size)
        assertEquals(14, longHidden)
    }

    @Test
    fun `exportTableToPlainText formats readable lines and cleans br tags`() {
        val plain = exportTableToPlainText(
            headers = listOf("Параметр", "Значение"),
            rows = listOf(
                listOf("Заряд", "62%<br>Разряжается"),
                listOf("Циклы", "282")
            )
        )
        assertEquals(
            "Параметр | Значение\nЗаряд | 62% / Разряжается\nЦиклы | 282",
            plain
        )
    }
}
