package com.runner.app.sandbox

import com.runner.app.tools.ToolDispatcher
import com.runner.app.ui.ChatMessage
import com.runner.app.ui.MessageRole
import com.runner.app.ui.compactPythonPreview
import com.runner.app.ui.formatActionRunHeadline
import com.runner.app.ui.formatActionRunHeadlineParts
import com.runner.app.ui.formatToolStepDisplay
import com.runner.app.ui.looksLikeToolError
import com.runner.app.util.AppLanguage
import com.runner.app.util.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SandboxStage3Test {

    @Before
    fun resetLocale() {
        AppLocale.apply(AppLanguage.RUSSIAN)
    }

    @Test
    fun artifactCodec_roundTripsSpecialCharsAndUnicode() {
        val items = listOf(
            SandboxArtifact(
                relativePath = "output/график \"продаж\" 2026.png",
                absolutePath = "/data/user/0/com.runner.app/files/python_sandbox/workspaces/s1/output/график \"продаж\" 2026.png",
                name = "график \"продаж\" 2026.png",
                sizeBytes = 48_320L,
                lastModifiedMs = 1_766_000_111_000L,
                mimeType = "image/png"
            ),
            SandboxArtifact(
                relativePath = "output/sub/report\\1.xlsx",
                absolutePath = "/data/user/0/com.runner.app/files/python_sandbox/workspaces/s1/output/sub/report\\1.xlsx",
                name = "report\\1.xlsx",
                sizeBytes = 12_500L,
                lastModifiedMs = 1_766_000_222_000L,
                mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            )
        )

        val encoded = SandboxArtifactCodec.encode(items)
        assertNotNull(encoded)
        val decoded = SandboxArtifactCodec.decode(encoded)
        assertEquals(items, decoded)
    }

    @Test
    fun artifactCodec_deduplicatesKeepingLatestVersion() {
        val v1 = SandboxArtifact(
            relativePath = "output/chart.png",
            absolutePath = "/tmp/ws/output/chart.png",
            name = "chart.png",
            sizeBytes = 10_000L,
            lastModifiedMs = 1000L,
            mimeType = "image/png"
        )
        val other = SandboxArtifact(
            relativePath = "output/table.xlsx",
            absolutePath = "/tmp/ws/output/table.xlsx",
            name = "table.xlsx",
            sizeBytes = 5_000L,
            lastModifiedMs = 1500L,
            mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
        val v2 = v1.copy(sizeBytes = 24_500L, lastModifiedMs = 2000L)

        val deduped = SandboxArtifactCodec.deduplicateLatest(listOf(v1, other, v2))
        assertEquals(2, deduped.size)
        assertEquals("output/chart.png", deduped[0].relativePath)
        assertEquals(24_500L, deduped[0].sizeBytes)
        assertEquals(2000L, deduped[0].lastModifiedMs)
        assertEquals("output/table.xlsx", deduped[1].relativePath)
    }

    @Test
    fun artifactCodec_handlesEmptyAndMalformedJsonSafely() {
        assertNull(SandboxArtifactCodec.encode(emptyList()))
        assertEquals(emptyList<SandboxArtifact>(), SandboxArtifactCodec.decode(null))
        assertEquals(emptyList<SandboxArtifact>(), SandboxArtifactCodec.decode(""))
        assertEquals(emptyList<SandboxArtifact>(), SandboxArtifactCodec.decode("not-json"))
        assertEquals(emptyList<SandboxArtifact>(), SandboxArtifactCodec.decode("[{broken"))
    }

    @Test
    fun artifactCodec_classifiesAllCommonTypes() {
        fun art(name: String, mime: String = SandboxWorkspaceManager.guessMimeType(name)) =
            SandboxArtifact("output/$name", "/ws/output/$name", name, 100L, 1L, mime)

        assertEquals(SandboxArtifactKind.IMAGE, SandboxArtifactCodec.classify(art("plot.png")))
        assertEquals(SandboxArtifactKind.IMAGE, SandboxArtifactCodec.classify(art("photo.jpg")))
        assertEquals(SandboxArtifactKind.IMAGE, SandboxArtifactCodec.classify(art("frame.webp")))
        assertEquals(SandboxArtifactKind.WEB_PREVIEW, SandboxArtifactCodec.classify(art("dashboard.html")))
        assertEquals(SandboxArtifactKind.WEB_PREVIEW, SandboxArtifactCodec.classify(art("diagram.svg")))
        assertEquals(SandboxArtifactKind.SPREADSHEET, SandboxArtifactCodec.classify(art("data.xlsx")))
        assertEquals(SandboxArtifactKind.SPREADSHEET, SandboxArtifactCodec.classify(art("data.csv")))
        assertEquals(SandboxArtifactKind.DOCUMENT, SandboxArtifactCodec.classify(art("summary.pdf")))
        assertEquals(SandboxArtifactKind.DOCUMENT, SandboxArtifactCodec.classify(art("notes.md")))
        assertEquals(SandboxArtifactKind.DATA_CODE, SandboxArtifactCodec.classify(art("result.json")))
        assertEquals(SandboxArtifactKind.ARCHIVE, SandboxArtifactCodec.classify(art("bundle.zip")))
        assertEquals(SandboxArtifactKind.OTHER, SandboxArtifactCodec.classify(art("model.bin")))
    }

    @Test
    fun artifactActions_sanitizesExportFileNamesAndBuildsWebPreview() {
        assertEquals("report_2026.xlsx", SandboxArtifactActions.sanitizeExportFileName("../../report:2026.xlsx"))
        assertEquals("artifact.bin", SandboxArtifactActions.sanitizeExportFileName("   ...   "))

        val tempDir = Files.createTempDirectory("sandbox_stage3_test").toFile()
        try {
            val htmlFile = File(tempDir, "report.html").apply {
                writeText("<!doctype html><html><body><h1>Hi</h1></body></html>", Charsets.UTF_8)
            }
            val htmlArt = SandboxArtifact(
                relativePath = "output/report.html",
                absolutePath = htmlFile.absolutePath,
                name = "report.html",
                sizeBytes = htmlFile.length(),
                lastModifiedMs = htmlFile.lastModified(),
                mimeType = "text/html"
            )
            val preview = SandboxArtifactActions.buildWebPreviewSource(htmlArt)
            assertNotNull(preview)
            assertEquals("report.html", preview!!.title)
            assertEquals(htmlFile.absolutePath, preview.filePath)
            assertFalse(preview.isSvg)
            assertTrue(preview.rawCode.orEmpty().contains("<h1>Hi</h1>"))

            val pngFile = File(tempDir, "chart.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val pngArt = SandboxArtifact(
                relativePath = "output/chart.png",
                absolutePath = pngFile.absolutePath,
                name = "chart.png",
                sizeBytes = pngFile.length(),
                lastModifiedMs = pngFile.lastModified(),
                mimeType = "image/png"
            )
            assertNull(SandboxArtifactActions.buildWebPreviewSource(pngArt))

            val missingArt = htmlArt.copy(absolutePath = File(tempDir, "missing.html").absolutePath)
            assertNull(SandboxArtifactActions.buildWebPreviewSource(missingArt))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun looksLikeToolError_andSummarizeResult_handlePythonSandboxOutputs() {
        val okOutput = """
            Python sandbox: OK (420 мс)
            stdout:
            42
            Созданы/обновлены файлы в output/:
            - output/chart.png (12.4 KB, image/png)
            - output/table.xlsx (8.1 KB, application/vnd.openxmlformats-officedocument.spreadsheetml.sheet)
        """.trimIndent()
        assertFalse(looksLikeToolError(okOutput))
        assertEquals("2 файла", ToolDispatcher.summarizeResult(okOutput))

        val okPlain = "Python sandbox: OK (120 мс)\nstdout:\nHello"
        assertFalse(looksLikeToolError(okPlain))
        assertEquals("OK", ToolDispatcher.summarizeResult(okPlain))

        val errOutput = "Python sandbox: ошибка, exit=1 (95 мс)\nstderr:\nValueError: bad data"
        assertTrue(looksLikeToolError(errOutput))
        assertEquals("ошибка, код 1", ToolDispatcher.summarizeResult(errOutput))

        val timeoutOutput = "Python sandbox: таймаут (30000 мс, процесс :sandbox перезапущен)"
        assertTrue(looksLikeToolError(timeoutOutput))
        assertEquals("таймаут", ToolDispatcher.summarizeResult(timeoutOutput))
    }

    @Test
    fun timelineFormatting_rendersPythonSandboxStepsAndHeadlinesCleanly() {
        assertEquals(
            "x = np.linspace(0, 10, 200)",
            compactPythonPreview("import numpy as np\nimport matplotlib.pyplot as plt\nx = np.linspace(0, 10, 200)\n")
        )
        assertEquals(
            "График синуса",
            compactPythonPreview("import math\n# График синуса\nprint(math.sin(1))")
        )

        val runningPy = ChatMessage(
            role = MessageRole.TOOL_EXECUTION,
            content = "Выполняю Python",
            toolName = SandboxTools.TOOL_RUN_PYTHON,
            toolArgs = """{"code":"import math\nprint(math.factorial(20))"}""",
            isRunning = true
        )
        val runningDisplay = formatToolStepDisplay(runningPy)
        assertEquals("Выполняет Python", runningDisplay.verb)
        assertEquals("print(math.factorial(20))", runningDisplay.target)
        assertTrue(runningDisplay.isCodeTarget)

        val donePy = runningPy.copy(
            isRunning = false,
            toolOutput = "Python sandbox: OK (85 мс)\nstdout:\n2432902008176640000"
        )
        assertEquals("Выполнил Python print(math.factorial(20))", formatToolStepDisplay(donePy).plainText())

        val listMsg = ChatMessage(
            role = MessageRole.TOOL_EXECUTION,
            content = "Файлы песочницы",
            toolName = SandboxTools.TOOL_LIST_FILES,
            toolArgs = """{"subdir":"output"}""",
            isRunning = false
        )
        assertEquals("Проверил output/", formatToolStepDisplay(listMsg).plainText())

        val readMsg = ChatMessage(
            role = MessageRole.TOOL_EXECUTION,
            content = "Чтение файла",
            toolName = SandboxTools.TOOL_READ_FILE,
            toolArgs = """{"path":"input/sales.csv"}""",
            isRunning = false
        )
        assertEquals("Прочитал в песочнице sales.csv", formatToolStepDisplay(readMsg).plainText())

        val writeMsg = ChatMessage(
            role = MessageRole.TOOL_EXECUTION,
            content = "Запись файла",
            toolName = SandboxTools.TOOL_WRITE_FILE,
            toolArgs = """{"path":"output/report.html","content":"<h1>OK</h1>"}""",
            isRunning = false
        )
        assertEquals("Сохранил в песочнице report.html", formatToolStepDisplay(writeMsg).plainText())

        val headline = formatActionRunHeadline(listOf(readMsg, donePy, writeMsg))
        assertEquals("Выполнил Python, прочитал sales.csv, изменил report.html", headline)
        assertTrue(formatActionRunHeadlineParts(listOf(donePy, donePy)).joinToString("") { it.text }.contains("2 скрипта Python"))
    }
}
