package com.runner.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class SandboxWorkspaceManagerTest {

    @Test
    fun sanitizeSessionId_stripsUnsafeCharactersAndBoundsLength() {
        assertEquals("default", SandboxWorkspaceManager.sanitizeSessionId(""))
        assertEquals("default", SandboxWorkspaceManager.sanitizeSessionId("   "))
        assertEquals("chat_42", SandboxWorkspaceManager.sanitizeSessionId("chat_42"))
        assertFalse(SandboxWorkspaceManager.sanitizeSessionId("../../etc/passwd").contains(".."))
        assertFalse(SandboxWorkspaceManager.sanitizeSessionId("../../etc/passwd").contains("/"))
        assertEquals(64, SandboxWorkspaceManager.sanitizeSessionId("a".repeat(120)).length)
    }

    @Test
    fun workspaceAndResolveSafePath_isolateSessionAndBlockTraversal() {
        val tempRoot = Files.createTempDirectory("runner_py_ws_").toFile()
        try {
            val mgr = SandboxWorkspaceManager(tempRoot)
            val ws = mgr.workspaceForSession("chat-1")
            assertTrue(ws.inputDir.isDirectory)
            assertTrue(ws.workDir.isDirectory)
            assertTrue(ws.outputDir.isDirectory)
            assertTrue(ws.tmpDir.isDirectory)

            val okFile = mgr.resolveSafePath(ws, "output/report.xlsx")
            assertTrue(okFile.absolutePath.startsWith(ws.rootDir.canonicalPath))

            val blockedPaths = listOf(
                "",
                "/",
                "/etc/passwd",
                "../other_session/secret.txt",
                "work/../../escape.txt",
                "output/bad\u0000name.txt"
            )
            for (bad in blockedPaths) {
                try {
                    mgr.resolveSafePath(ws, bad)
                    fail("Expected IOException for path: $bad")
                } catch (_: IOException) {
                    // Expected
                }
            }

            // Symlink pointing outside workspace must also be rejected
            val outsideFile = File(tempRoot, "outside.txt").apply { writeText("secret") }
            val evilLink = File(ws.workDir, "link_out.txt").toPath()
            Files.createSymbolicLink(evilLink, outsideFile.toPath())
            try {
                mgr.resolveSafePath(ws, "work/link_out.txt")
                fail("Expected IOException for symlink escaping workspace")
            } catch (_: IOException) {
                // Expected
            }
        } finally {
            SandboxWorkspaceManager.deleteTreeSafely(tempRoot)
        }
    }

    @Test
    fun outputDiff_detectsCreatedAndModifiedArtifactsWithMimeTypes() {
        val tempRoot = Files.createTempDirectory("runner_py_diff_").toFile()
        try {
            val mgr = SandboxWorkspaceManager(tempRoot)
            val ws = mgr.workspaceForSession("chat-2")

            val existing = File(ws.outputDir, "old.txt").apply { writeText("unchanged") }
            val before = mgr.snapshotOutput(ws)

            val png = File(ws.outputDir, "chart.png").apply { writeBytes(ByteArray(128) { 1 }) }
            val xlsx = File(ws.outputDir, "nested/table.xlsx").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(256) { 2 })
            }
            // Touch existing file with new content
            existing.writeText("updated content longer")

            val diff = mgr.diffOutput(ws, before)
            assertEquals(3, diff.size)

            val byName = diff.associateBy { it.name }
            assertEquals("image/png", byName["chart.png"]?.mimeType)
            assertEquals(128L, byName["chart.png"]?.sizeBytes)
            assertEquals("output/chart.png", byName["chart.png"]?.relativePath)
            assertEquals(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                byName["table.xlsx"]?.mimeType
            )
            assertEquals("output/nested/table.xlsx", byName["table.xlsx"]?.relativePath)
            assertEquals("text/plain", byName["old.txt"]?.mimeType)

            assertEquals(listOf("chat-2"), mgr.listSessionIds())
            assertTrue(mgr.totalStorageBytes() >= png.length() + xlsx.length() + existing.length())

            mgr.clearSession("chat-2")
            assertTrue(mgr.listSessionIds().isEmpty())
            assertEquals(0L, mgr.totalStorageBytes())
        } finally {
            SandboxWorkspaceManager.deleteTreeSafely(tempRoot)
        }
    }

    @Test
    fun deleteTreeSafely_doesNotFollowSymlinkTargets() {
        val tempRoot = Files.createTempDirectory("runner_py_del_").toFile()
        try {
            val victim = File(tempRoot, "keep_me.txt").apply { writeText("important") }
            val folder = File(tempRoot, "to_delete").apply { mkdirs() }
            Files.createSymbolicLink(File(folder, "ref.txt").toPath(), victim.toPath())

            SandboxWorkspaceManager.deleteTreeSafely(folder)

            assertFalse(folder.exists())
            assertTrue("Symlink target must remain intact", victim.isFile)
            assertEquals("important", victim.readText())
        } finally {
            SandboxWorkspaceManager.deleteTreeSafely(tempRoot)
        }
    }
}
