package com.runner.app

import com.runner.app.ui.ContextUsage
import com.runner.app.ui.components.ClipboardSnippet
import com.runner.app.ui.components.MentionParser
import com.runner.app.ui.components.canQueueMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ChatStage2FeaturesTest {

    @Test
    fun activeMentionDetectsTriggersAndIgnoresEmails() {
        val atOnly = MentionParser.findActiveMention("@")
        assertNotNull(atOnly)
        assertEquals(0, atOnly!!.startIndex)
        assertEquals("", atOnly.query)

        val midWord = MentionParser.findActiveMention("проверь @Download/rep")
        assertNotNull(midWord)
        assertEquals("Download/rep", midWord!!.query)

        val russian = MentionParser.findActiveMention("вставь @буфер")
        assertNotNull(russian)
        assertEquals("буфер", russian!!.query)

        assertNull(MentionParser.findActiveMention("почта user@gmail.com"))
        assertNull(MentionParser.findActiveMention("@clip "))

        val middleCursor = MentionParser.findActiveMention("посмотри @read и ответь", cursorPos = 14)
        assertNotNull(middleCursor)
        assertEquals("read", middleCursor!!.query)
    }

    @Test
    fun replaceMentionHandlesInsertAndCleanRemoval() {
        val text = "проверь @rep и ответь"
        val mention = MentionParser.findActiveMention(text, cursorPos = 12)!!
        val (replaced, cursor) = MentionParser.replaceMention(text, mention, "report.pdf ")
        assertEquals("проверь report.pdf  и ответь", replaced)
        assertEquals(19, cursor)

        val (removed, cursorAfterRemove) = MentionParser.replaceMention(text, mention, "")
        assertEquals("проверь и ответь", removed)
        assertEquals(8, cursorAfterRemove)
    }

    @Test
    fun clipboardMentionMatchingAndBlocksWork() {
        assertTrue(MentionParser.matchesClipboardMention(""))
        assertTrue(MentionParser.matchesClipboardMention("clip"))
        assertTrue(MentionParser.matchesClipboardMention("CLIPBOARD"))
        assertTrue(MentionParser.matchesClipboardMention("буф"))
        assertTrue(MentionParser.matchesClipboardMention("буфер"))
        assertFalse(MentionParser.matchesClipboardMention("readme"))

        val snippet = ClipboardSnippet(text = "secret-line\nsecond-line")
        val composed = MentionParser.composePromptWithClipboard("Разбери", listOf(snippet))
        assertTrue(composed.contains("Разбери"))
        assertEquals(listOf("secret-line\nsecond-line"), MentionParser.extractClipboardBlocks(composed))

        val onlyClip = MentionParser.composePromptWithClipboard("", listOf(snippet))
        assertTrue(onlyClip.startsWith("Посмотри содержимое буфера обмена:"))
        assertEquals(listOf("secret-line\nsecond-line"), MentionParser.extractClipboardBlocks(onlyClip))
    }

    @Test
    fun scanWorkspaceMentionsSkipsHiddenAndRanksPrefixes() {
        val tempRoot = Files.createTempDirectory("runner_mention_test").toFile()
        try {
            File(tempRoot, ".runner-trash").apply { mkdirs() }.let {
                File(it, "secret.txt").writeText("hidden")
            }
            File(tempRoot, "readme.md").writeText("# hi")
            File(tempRoot, "my_readme_copy.txt").writeText("copy")
            val sub = File(tempRoot, "docs").apply { mkdirs() }
            File(sub, "report.pdf").writeText("pdf")

            val all = MentionParser.scanWorkspaceMentions(tempRoot.absolutePath, "")
            assertTrue(all.none { it.relativePath.contains(".runner-trash") })
            assertTrue(all.any { it.name == "docs" && it.isDirectory })
            assertTrue(all.any { it.relativePath == "docs/report.pdf" })

            val filtered = MentionParser.scanWorkspaceMentions(tempRoot.absolutePath, "read")
            assertEquals("readme.md", filtered.first().name)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun canQueueMessageRespectsFlags() {
        assertTrue(canQueueMessage(hasContent = true, isRunning = true, isListening = false, allowQueue = true))
        assertFalse(canQueueMessage(hasContent = false, isRunning = true, isListening = false, allowQueue = true))
        assertFalse(canQueueMessage(hasContent = true, isRunning = false, isListening = false, allowQueue = true))
        assertFalse(canQueueMessage(hasContent = true, isRunning = true, isListening = true, allowQueue = true))
        assertFalse(canQueueMessage(hasContent = true, isRunning = true, isListening = false, allowQueue = false))
    }

    @Test
    fun contextUsageThresholdsWork() {
        val empty = ContextUsage(usedChars = 0, budgetChars = 100_000)
        assertEquals(0, empty.percent)
        assertFalse(empty.isWarning)
        assertFalse(empty.isCritical)

        val mid = ContextUsage(usedChars = 50_000, budgetChars = 100_000)
        assertEquals(50, mid.percent)
        assertFalse(mid.isWarning)
        assertFalse(mid.isCritical)

        val warn = ContextUsage(usedChars = 76_000, budgetChars = 100_000)
        assertEquals(76, warn.percent)
        assertTrue(warn.isWarning)
        assertFalse(warn.isCritical)

        val crit = ContextUsage(usedChars = 95_000, budgetChars = 100_000)
        assertEquals(95, crit.percent)
        assertFalse(crit.isWarning)
        assertTrue(crit.isCritical)

        val overflow = ContextUsage(usedChars = 250_000, budgetChars = 100_000)
        assertEquals(100, overflow.percent)
        assertTrue(overflow.isCritical)
    }
}
