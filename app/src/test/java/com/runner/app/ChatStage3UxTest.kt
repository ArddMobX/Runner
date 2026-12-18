package com.runner.app

import com.runner.app.ui.components.ContextualSuggestions
import com.runner.app.ui.components.LiveHintKind
import com.runner.app.ui.components.VoiceGestureOutcome
import com.runner.app.ui.components.computeSwipeRevealOffset
import com.runner.app.ui.components.evaluateVoiceSwipe
import com.runner.app.ui.components.formatVoiceDuration
import com.runner.app.ui.components.shouldLockOnQuickRelease
import com.runner.app.ui.components.shouldTriggerMessageSwipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChatStage3UxTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // --- Hold-to-Talk жесты ---

    @Test
    fun `evaluateVoiceSwipe cancels on left drag past threshold`() {
        val outcome = evaluateVoiceSwipe(
            dragX = -90f,
            dragY = -12f,
            cancelThresholdPx = 84f,
            lockThresholdPx = 68f
        )
        assertEquals(VoiceGestureOutcome.CANCEL, outcome)
    }

    @Test
    fun `evaluateVoiceSwipe locks on upward drag past threshold`() {
        val outcome = evaluateVoiceSwipe(
            dragX = -15f,
            dragY = -75f,
            cancelThresholdPx = 84f,
            lockThresholdPx = 68f
        )
        assertEquals(VoiceGestureOutcome.LOCK, outcome)
    }

    @Test
    fun `evaluateVoiceSwipe resolves diagonal dominance cleanly`() {
        assertEquals(
            VoiceGestureOutcome.CANCEL,
            evaluateVoiceSwipe(dragX = -110f, dragY = -80f, cancelThresholdPx = 84f, lockThresholdPx = 68f)
        )
        assertEquals(
            VoiceGestureOutcome.LOCK,
            evaluateVoiceSwipe(dragX = -85f, dragY = -120f, cancelThresholdPx = 84f, lockThresholdPx = 68f)
        )
    }

    @Test
    fun `evaluateVoiceSwipe ignores small or opposite drags`() {
        assertEquals(
            VoiceGestureOutcome.NONE,
            evaluateVoiceSwipe(dragX = -40f, dragY = -30f, cancelThresholdPx = 84f, lockThresholdPx = 68f)
        )
        assertEquals(
            VoiceGestureOutcome.NONE,
            evaluateVoiceSwipe(dragX = 120f, dragY = 90f, cancelThresholdPx = 84f, lockThresholdPx = 68f)
        )
    }

    @Test
    fun `shouldLockOnQuickRelease distinguishes quick tap from hold`() {
        assertTrue(shouldLockOnQuickRelease(0L))
        assertTrue(shouldLockOnQuickRelease(180L))
        assertTrue(shouldLockOnQuickRelease(319L))
        assertFalse(shouldLockOnQuickRelease(320L))
        assertFalse(shouldLockOnQuickRelease(2500L))
    }

    @Test
    fun `formatVoiceDuration formats seconds into m ss`() {
        assertEquals("0:00", formatVoiceDuration(-5))
        assertEquals("0:00", formatVoiceDuration(0))
        assertEquals("0:07", formatVoiceDuration(7))
        assertEquals("1:05", formatVoiceDuration(65))
        assertEquals("12:34", formatVoiceDuration(754))
    }

    // --- Живые подсказки на пустом экране ---

    @Test
    fun `extractFirstHttpUrl parses clean and embedded urls trimming trailing punctuation`() {
        assertEquals(
            "https://example.com/path?x=1&y=2",
            ContextualSuggestions.extractFirstHttpUrl("https://example.com/path?x=1&y=2")
        )
        assertEquals(
            "https://kotlinlang.org/docs/home.html",
            ContextualSuggestions.extractFirstHttpUrl("Посмотри статью: https://kotlinlang.org/docs/home.html, очень полезно!")
        )
        assertEquals(
            "https://habr.com/ru/articles/123456/",
            ContextualSuggestions.extractFirstHttpUrl("Источник (https://habr.com/ru/articles/123456/).")
        )
        assertEquals(
            "http://localhost:8080/api",
            ContextualSuggestions.extractFirstHttpUrl("Запущено на http://localhost:8080/api;")
        )
    }

    @Test
    fun `extractFirstHttpUrl ignores non-http text and malformed hosts`() {
        assertNull(ContextualSuggestions.extractFirstHttpUrl(""))
        assertNull(ContextualSuggestions.extractFirstHttpUrl("просто заметка без ссылок"))
        assertNull(ContextualSuggestions.extractFirstHttpUrl("ftp://files.example.com/archive.zip"))
        assertNull(ContextualSuggestions.extractFirstHttpUrl("https://abc"))
    }

    @Test
    fun `formatDownloadHintTitle uses Russian plural forms`() {
        assertEquals("Разобрать Download (1 файл)", ContextualSuggestions.formatDownloadHintTitle(1))
        assertEquals("Разобрать Download (3 файла)", ContextualSuggestions.formatDownloadHintTitle(3))
        assertEquals("Разобрать Download (18 файлов)", ContextualSuggestions.formatDownloadHintTitle(18))
        assertEquals("Разобрать Download (21 файл)", ContextualSuggestions.formatDownloadHintTitle(21))
    }

    @Test
    fun `detectDownloadFilesHint respects storage permission threshold and hidden files`() {
        val dir = tempFolder.newFolder("Download")
        File(dir, ".nomedia").writeText("")
        File(dir, ".cache").writeText("")
        File(dir, "doc1.pdf").writeText("a")
        File(dir, "doc2.pdf").writeText("b")

        // Меньше 3 видимых файлов -> не показываем шумный чип
        assertNull(ContextualSuggestions.detectDownloadFilesHint(hasStoragePermission = true, downloadDir = dir))

        File(dir, "photo.jpg").writeText("c")
        File(dir, "archive.zip").writeText("d")

        // Без разрешения на хранилище -> null
        assertNull(ContextualSuggestions.detectDownloadFilesHint(hasStoragePermission = false, downloadDir = dir))

        // С разрешением и 4 видимыми файлами -> живой чип, скрытые не считаются
        val hint = ContextualSuggestions.detectDownloadFilesHint(hasStoragePermission = true, downloadDir = dir)
        assertNotNull(hint)
        assertEquals(LiveHintKind.DOWNLOAD_FILES, hint!!.kind)
        assertEquals("Разобрать Download (4 файла)", hint.title)
        assertTrue(hint.prompt.contains("4 файла"))
    }

    // --- Быстрый свайп по сообщению в чате ---

    @Test
    fun `computeSwipeRevealOffset ignores right drag and applies rubber band left`() {
        assertEquals(0f, computeSwipeRevealOffset(0f, 60f), 0.001f)
        assertEquals(0f, computeSwipeRevealOffset(25f, 60f), 0.001f)
        assertEquals(-30f, computeSwipeRevealOffset(-30f, 60f), 0.001f)
        assertEquals(-60f, computeSwipeRevealOffset(-60f, 60f), 0.001f)

        val overDragged = computeSwipeRevealOffset(-110f, 60f)
        assertTrue(overDragged < -60f)
        assertTrue(overDragged >= -75f) // capped at 1.25 * maxRevealPx

        val extremeDrag = computeSwipeRevealOffset(-1000f, 60f)
        assertEquals(-75f, extremeDrag, 0.001f)
    }

    @Test
    fun `shouldTriggerMessageSwipe checks negative threshold`() {
        assertFalse(shouldTriggerMessageSwipe(0f, 44f))
        assertFalse(shouldTriggerMessageSwipe(-43.9f, 44f))
        assertTrue(shouldTriggerMessageSwipe(-44f, 44f))
        assertTrue(shouldTriggerMessageSwipe(-70f, 44f))
        assertFalse(shouldTriggerMessageSwipe(50f, 44f))
    }
}
