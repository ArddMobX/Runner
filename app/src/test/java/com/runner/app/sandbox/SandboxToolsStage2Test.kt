package com.runner.app.sandbox

import com.runner.app.tools.ToolDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

class SandboxToolsStage2Test {

    @Test
    fun sandboxTools_areInCoreToolsAndNotDangerous() {
        assertEquals(
            setOf("sandbox_run_python", "sandbox_list_files", "sandbox_read_file", "sandbox_write_file"),
            ToolDispatcher.SANDBOX_TOOL_NAMES
        )
        for (tool in ToolDispatcher.SANDBOX_TOOL_NAMES) {
            assertTrue("$tool must be in CORE_TOOL_NAMES", tool in ToolDispatcher.CORE_TOOL_NAMES)
            assertFalse("$tool must not require dangerous confirmation gate", ToolDispatcher.isCriticalOperation(tool))
        }
    }

    @Test
    fun stageLocalFileAndStream_deduplicatesIdenticalAndSuffixesCollisions() {
        val tempRoot = Files.createTempDirectory("runner_stage2_input_").toFile()
        try {
            val mgr = SandboxWorkspaceManager(File(tempRoot, "workspaces"))
            val ws = mgr.workspaceForSession("chat-10")

            val src1 = File(tempRoot, "sales.csv").apply { writeText("a,b\n1,2\n") }
            val staged1 = mgr.stageLocalFile(ws, src1, "../evil/sales.csv")
            assertNotNull(staged1)
            assertEquals("input/sales.csv", staged1!!.relativePath)
            assertEquals("text/csv", staged1.mimeType)

            // Same file staged again should reuse without creating sales_2.csv
            val stagedRepeat = mgr.stageLocalFile(ws, src1, "sales.csv")
            assertEquals("input/sales.csv", stagedRepeat!!.relativePath)

            // Different content with same filename gets _2 suffix instead of overwriting
            val src2 = File(tempRoot, "sales_new.csv").apply { writeText("a,b\n10,20\n30,40\n") }
            val staged2 = mgr.stageLocalFile(ws, src2, "sales.csv")
            assertEquals("input/sales_2.csv", staged2!!.relativePath)

            // Stream staging respects size limit and writes valid file
            val tooLarge = mgr.stageStream(
                ws,
                ByteArrayInputStream(ByteArray(2048) { 7 }),
                "huge.bin",
                maxFileBytes = 1024L
            )
            assertNull("File exceeding maxFileBytes must be skipped", tooLarge)

            val smallStream = mgr.stageStream(
                ws,
                ByteArrayInputStream("hello stream".toByteArray()),
                "note.txt",
                maxFileBytes = 1024L
            )
            assertNotNull(smallStream)
            assertEquals("input/note.txt", smallStream!!.relativePath)

            val note = SandboxTools.formatStagedAttachmentsNote(listOf(staged1, staged2))
            assertTrue(note.contains("input/sales.csv"))
            assertTrue(note.contains("input/sales_2.csv"))
            assertTrue(note.contains("INPUT_DIR"))
        } finally {
            SandboxWorkspaceManager.deleteTreeSafely(tempRoot)
        }
    }

    @Test
    fun readAndWriteTextFile_enforcesInputReadOnlyAndBoundsOutput() {
        val tempRoot = Files.createTempDirectory("runner_stage2_rw_").toFile()
        try {
            val mgr = SandboxWorkspaceManager(tempRoot)
            val ws = mgr.workspaceForSession("chat-11")

            // Bare filename defaults safely into work/
            val w1 = mgr.writeTextFile(ws, "helper.py", "print(123)\n")
            assertTrue(w1 is SandboxWorkspaceManager.WriteFileOutcome.Written)
            assertEquals("work/helper.py", (w1 as SandboxWorkspaceManager.WriteFileOutcome.Written).relativePath)

            // Writing into output/ works and supports append
            val w2 = mgr.writeTextFile(ws, "output/report.md", "# Title\n")
            assertTrue(w2 is SandboxWorkspaceManager.WriteFileOutcome.Written)
            val w3 = mgr.writeTextFile(ws, "output/report.md", "Row 1\n", append = true)
            assertTrue(w3 is SandboxWorkspaceManager.WriteFileOutcome.Written)

            // input/ and tmp/ are write-protected
            val blockedInput = mgr.writeTextFile(ws, "input/hacked.csv", "x")
            assertTrue(blockedInput is SandboxWorkspaceManager.WriteFileOutcome.Error)
            val blockedTmp = mgr.writeTextFile(ws, "tmp/x.txt", "x")
            assertTrue(blockedTmp is SandboxWorkspaceManager.WriteFileOutcome.Error)
            val blockedTraversal = mgr.writeTextFile(ws, "work/../../escape.txt", "x")
            assertTrue(blockedTraversal is SandboxWorkspaceManager.WriteFileOutcome.Error)

            // Reading text file with truncation works
            val readOk = mgr.readTextFile(ws, "output/report.md", maxChars = 1024)
            assertTrue(readOk is SandboxWorkspaceManager.ReadFileOutcome.Text)
            val textRes = readOk as SandboxWorkspaceManager.ReadFileOutcome.Text
            assertEquals("# Title\nRow 1\n", textRes.content)
            assertFalse(textRes.truncated)

            // Binary file detection
            File(ws.outputDir, "chart.png").writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x01))
            val readBin = mgr.readTextFile(ws, "output/chart.png")
            assertTrue(readBin is SandboxWorkspaceManager.ReadFileOutcome.Binary)
            assertEquals("image/png", (readBin as SandboxWorkspaceManager.ReadFileOutcome.Binary).mimeType)

            // List workspace files excludes tmp/
            File(ws.tmpDir, "scratch.tmp").writeText("ignored")
            val listed = mgr.listWorkspaceFiles(ws, subdir = "all")
            val rels = listed.map { it.relativePath }
            assertTrue(rels.contains("work/helper.py"))
            assertTrue(rels.contains("output/report.md"))
            assertTrue(rels.contains("output/chart.png"))
            assertFalse(rels.any { it.startsWith("tmp/") })
        } finally {
            SandboxWorkspaceManager.deleteTreeSafely(tempRoot)
        }
    }

    @Test
    fun formatExecResult_includesStdoutStderrTimeoutAndArtifacts() {
        val okRes = PythonExecResult(
            exitCode = 0,
            stdout = "Total: 42\n",
            stderr = "",
            durationMs = 85L,
            outputArtifacts = listOf(
                SandboxArtifact(
                    relativePath = "output/chart.png",
                    absolutePath = "/tmp/output/chart.png",
                    name = "chart.png",
                    sizeBytes = 15_360L,
                    lastModifiedMs = 1L,
                    mimeType = "image/png"
                )
            )
        )
        val formattedOk = SandboxTools.formatExecResult(okRes)
        assertTrue(formattedOk.contains("OK (85 мс)"))
        assertTrue(formattedOk.contains("Total: 42"))
        assertTrue(formattedOk.contains("output/chart.png"))
        assertTrue(formattedOk.contains("image/png"))

        val timedOutRes = PythonExecResult(
            exitCode = -1,
            stdout = "",
            stderr = "",
            durationMs = 30_000L,
            timedOut = true,
            workerRestarted = true,
            errorMessage = "Python execution timed out"
        )
        val formattedTimeout = SandboxTools.formatExecResult(timedOutRes)
        assertTrue(formattedTimeout.contains("таймаут"))
        assertTrue(formattedTimeout.contains(":sandbox"))
    }
}
