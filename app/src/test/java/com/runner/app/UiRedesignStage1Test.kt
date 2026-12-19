package com.runner.app

import com.runner.app.ui.CONTEXT_BADGE_MIN_VISIBLE_PERCENT
import com.runner.app.ui.ContextUsage
import com.runner.app.ui.computeMediaPreviewSizeDp
import com.runner.app.ui.formatContextUsageSummary
import com.runner.app.ui.parseTransferredSummaryBanner
import com.runner.app.ui.shouldShowContextBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiRedesignStage1Test {

    @Test
    fun `shouldShowContextBadge hides low usage and appears from threshold`() {
        assertEquals(65, CONTEXT_BADGE_MIN_VISIBLE_PERCENT)
        assertFalse(shouldShowContextBadge(ContextUsage(usedChars = 0, budgetChars = 100_000)))
        assertFalse(shouldShowContextBadge(ContextUsage(usedChars = 1_000, budgetChars = 100_000)))
        assertFalse(shouldShowContextBadge(ContextUsage(usedChars = 64_900, budgetChars = 100_000)))

        assertTrue(shouldShowContextBadge(ContextUsage(usedChars = 65_000, budgetChars = 100_000)))
        assertTrue(shouldShowContextBadge(ContextUsage(usedChars = 76_000, budgetChars = 100_000)))
        assertTrue(shouldShowContextBadge(ContextUsage(usedChars = 95_000, budgetChars = 100_000)))
    }

    @Test
    fun `parseTransferredSummaryBanner extracts title and markdown body`() {
        val raw = "Открыт новый чат со сводкой из «Ветка: привет»:\n\n" +
            "* Пользователь прислал скриншот с `Aleksandr`.\n" +
            "* Встреча во вторник в 13:20."

        val parsed = parseTransferredSummaryBanner(raw)
        assertNotNull(parsed)
        assertEquals("Контекст из «Ветка: привет»", parsed!!.title)
        assertTrue(parsed.markdownBody.startsWith("* Пользователь прислал скриншот"))
        assertTrue(parsed.markdownBody.contains("`Aleksandr`"))
    }

    @Test
    fun `parseTransferredSummaryBanner handles missing source name and ignores regular notices`() {
        val fallback = parseTransferredSummaryBanner("Открыт новый чат со сводкой:\n\nКраткий итог.")
        assertNotNull(fallback)
        assertEquals("Перенесённый контекст", fallback!!.title)
        assertEquals("Краткий итог.", fallback.markdownBody)

        assertNull(parseTransferredSummaryBanner("Контекст сжат до краткой сводки."))
        assertNull(parseTransferredSummaryBanner("Ошибка сервера (429): превышен лимит"))
        assertNull(parseTransferredSummaryBanner("Открыт новый чат со сводкой из «Чат»:\n\n   "))
    }

    @Test
    fun `formatContextUsageSummary formats Russian decimal comma and grouped thousands`() {
        val sample = formatContextUsageSummary(usedChars = 9_114, budgetChars = 600_000)
        assertEquals("8,9 КБ из 586 КБ · ~2\u00A0278 ток.", sample)
        assertFalse(Regex("\\d\\.\\d").containsMatchIn(sample))

        val empty = formatContextUsageSummary(usedChars = 0, budgetChars = 102_400)
        assertEquals("0,0 КБ из 100 КБ · ~0 ток.", empty)

        val large = formatContextUsageSummary(usedChars = 1_536_000, budgetChars = 2_048_000)
        assertEquals("1500,0 КБ из 2\u00A0000 КБ · ~384\u00A0000 ток.", large)
    }

    @Test
    fun `computeMediaPreviewSizeDp preserves proportions and clamps extreme ratios`() {
        val (portraitW, portraitH) = computeMediaPreviewSizeDp(1080, 2400)
        assertEquals(224f, portraitH, 0.01f)
        assertTrue(portraitW in 135f..145f)

        val (landscapeW, landscapeH) = computeMediaPreviewSizeDp(1920, 1080)
        assertEquals(224f, landscapeW, 0.01f)
        assertTrue(landscapeH in 130f..145f)

        val (squareW, squareH) = computeMediaPreviewSizeDp(1000, 1000)
        assertEquals(224f, squareW, 0.01f)
        assertEquals(224f, squareH, 0.01f)

        val (fallbackW, fallbackH) = computeMediaPreviewSizeDp(0, -10)
        assertEquals(180f, fallbackW, 0.01f)
        assertEquals(180f, fallbackH, 0.01f)
    }
}
