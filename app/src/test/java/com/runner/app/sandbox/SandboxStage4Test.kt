package com.runner.app.sandbox

import com.runner.app.data.AutomationPolicy
import com.runner.app.ui.commands.SlashCommandParser
import com.runner.app.ui.commands.SlashCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SandboxStage4Test {

    @Test
    fun inspectSessionWorkspace_doesNotCreateFoldersForUnusedSession() {
        val baseDir = Files.createTempDirectory("sandbox_stage4_unused").toFile()
        try {
            val mgr = SandboxWorkspaceManager(baseDir)
            val snap = mgr.inspectSessionWorkspace("never_used_session")
            assertEquals(0, snap.totalFiles)
            assertEquals(0L, snap.totalBytes)
            assertFalse(File(baseDir, "never_used_session").exists())
            assertEquals(0, mgr.countSessionFiles("never_used_session"))
            assertFalse(File(baseDir, "never_used_session").exists())
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun inspectSessionWorkspace_listsAndSortsSectionsAndIgnoresTmp() {
        val baseDir = Files.createTempDirectory("sandbox_stage4_inspect").toFile()
        try {
            val mgr = SandboxWorkspaceManager(baseDir)
            val ws = mgr.workspaceForSession("chat-42")

            val inputFile = File(ws.inputDir, "sales.csv").apply { writeText("a,b\n1,2\n") }
            val workFile = File(ws.workDir, "calc.py").apply { writeText("print(1)\n") }
            val oldOut = File(ws.outputDir, "old.png").apply {
                writeBytes(ByteArray(128) { 1 })
                setLastModified(1_700_000_000_000L)
            }
            val newOut = File(ws.outputDir, "fresh.xlsx").apply {
                writeBytes(ByteArray(256) { 2 })
                setLastModified(1_700_000_500_000L)
            }
            File(ws.tmpDir, "mpl_cache.tmp").writeText("ignore me")

            val snap = mgr.inspectSessionWorkspace("chat-42")
            assertEquals(4, snap.totalFiles)
            assertEquals(2, snap.outputFiles.size)
            assertEquals(1, snap.inputFiles.size)
            assertEquals(1, snap.workFiles.size)
            assertEquals("fresh.xlsx", snap.outputFiles[0].name)
            assertEquals("old.png", snap.outputFiles[1].name)
            assertEquals(
                inputFile.length() + workFile.length() + oldOut.length() + newOut.length(),
                snap.totalBytes
            )

            val art = snap.outputFiles[0].toSandboxArtifact()
            assertEquals("output/fresh.xlsx", art.relativePath)
            assertEquals(newOut.canonicalPath, File(art.absolutePath).canonicalPath)
            assertEquals(256L, art.sizeBytes)
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun deleteWorkspaceFile_andClearSection_enforceSafetyAndPruneEmptyDirs() {
        val baseDir = Files.createTempDirectory("sandbox_stage4_delete").toFile()
        try {
            val mgr = SandboxWorkspaceManager(baseDir)
            val ws = mgr.workspaceForSession("chat-del")

            val nestedDir = File(ws.workDir, "pkg/sub").apply { mkdirs() }
            val nestedFile = File(nestedDir, "helper.py").apply { writeText("x = 1") }
            val keepInput = File(ws.inputDir, "data.txt").apply { writeText("keep") }
            val out1 = File(ws.outputDir, "a.png").apply { writeBytes(byteArrayOf(1, 2)) }
            val out2 = File(ws.outputDir, "b.html").apply { writeText("<h1>ok</h1>") }
            val tmpFile = File(ws.tmpDir, "temp.txt").apply { writeText("tmp") }

            assertFalse(mgr.deleteWorkspaceFile(ws, "../outside.txt"))
            assertFalse(mgr.deleteWorkspaceFile(ws, "tmp/temp.txt"))
            assertTrue(tmpFile.exists())

            assertTrue(mgr.deleteWorkspaceFile(ws, "work/pkg/sub/helper.py"))
            assertFalse(nestedFile.exists())
            assertFalse(File(ws.workDir, "pkg").exists())
            assertTrue(ws.workDir.isDirectory)

            val cleared = mgr.clearWorkspaceSection(ws, "output")
            assertEquals(2, cleared)
            assertFalse(out1.exists())
            assertFalse(out2.exists())
            assertTrue(ws.outputDir.isDirectory)
            assertTrue(keepInput.exists())
            assertEquals(1, mgr.countSessionFiles("chat-del"))
        } finally {
            baseDir.deleteRecursively()
        }
    }

    @Test
    fun slashCommands_registersWorkspaceAndAliasesUniquely() {
        for (invocation in listOf("/workspace", "/sandbox", "/ws", "/py")) {
            val parsed = SlashCommandParser.parse(invocation)
            assertNotNull("Expected slash command for $invocation", parsed)
            assertEquals("workspace", parsed!!.command.name)
            assertTrue(parsed.command.availableWhileRunning)
        }
        val allNames = SlashCommands.all.flatMap { listOf(it.name) + it.aliases }
        assertEquals(allNames.size, allNames.distinct().size)
    }

    @Test
    fun automationPolicy_gatesPythonSandboxBehindAllowMutations() {
        val ro = AutomationPolicy.allowedBackgroundToolNames(
            allowTools = true,
            allowMutations = false
        )
        for (tool in SandboxTools.TOOL_NAMES) {
            assertFalse("Read-only background rules must not expose $tool", tool in ro)
        }

        val mut = AutomationPolicy.allowedBackgroundToolNames(
            allowTools = true,
            allowMutations = true
        )
        for (tool in SandboxTools.TOOL_NAMES) {
            assertTrue("Opt-in mutation background rules should expose $tool", tool in mut)
        }
        assertFalse("delete_file" in mut)
        assertFalse("run_shell_command" in mut)
    }
}
