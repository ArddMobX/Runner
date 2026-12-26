package com.runner.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * Прогоняет реальный Python-раннер app/src/main/python/runner_sandbox.py под системным python3,
 * проверяя контракт JSON, ограничение вывода, SystemExit, трассировку исключений и работу в OUTPUT_DIR.
 */
class RunnerSandboxPythonHarnessTest {

    private fun locatePythonDir(): File? {
        val candidates = listOf(
            File("src/main/python"),
            File("app/src/main/python")
        )
        return candidates.firstOrNull { File(it, "runner_sandbox.py").isFile }
    }

    private fun hasPython3(): Boolean = try {
        val p = ProcessBuilder("python3", "--version").start()
        p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0
    } catch (_: Exception) {
        false
    }

    @Test
    fun runnerSandboxPy_executesCapturesTruncatesAndHandlesErrors() {
        assumeTrue("python3 not available on test host", hasPython3())
        val pyDir = locatePythonDir()
        assertTrue("Could not find runner_sandbox.py", pyDir != null)

        val tempRoot = Files.createTempDirectory("runner_harness_test_").toFile()
        try {
            val driver = """
                import json, os, sys
                sys.path.insert(0, sys.argv[1])
                import runner_sandbox

                info = json.loads(runner_sandbox.get_runtime_info())
                assert info["pythonVersion"], "missing pythonVersion"
                assert isinstance(info["packages"], list) and len(info["packages"]) >= 8

                ws = sys.argv[2]
                base_req = {
                    "workspaceDir": ws,
                    "inputDir": os.path.join(ws, "input"),
                    "workDir": os.path.join(ws, "work"),
                    "outputDir": os.path.join(ws, "output"),
                    "tmpDir": os.path.join(ws, "tmp"),
                    "maxOutputChars": 2048,
                }

                # 1. Normal execution + file output
                r1 = json.loads(runner_sandbox.execute_script(json.dumps({
                    **base_req,
                    "code": "import os\nopen(os.path.join(OUTPUT_DIR, 'out.txt'), 'w').write('ok')\nprint('HELLO_42')"
                })))
                assert r1["exitCode"] == 0, r1
                assert "HELLO_42" in r1["stdout"], r1
                assert not r1["truncated"], r1
                assert os.path.isfile(os.path.join(ws, "output", "out.txt"))

                # 2. Output truncation guard
                r2 = json.loads(runner_sandbox.execute_script(json.dumps({
                    **base_req,
                    "maxOutputChars": 1024,
                    "code": "print('A' * 5000)"
                })))
                assert r2["exitCode"] == 0, r2
                assert r2["truncated"] is True, r2
                assert len(r2["stdout"]) <= 1024, len(r2["stdout"])

                # 3. Unhandled exception reports exitCode=1 + traceback
                r3 = json.loads(runner_sandbox.execute_script(json.dumps({
                    **base_req,
                    "code": "1 / 0"
                })))
                assert r3["exitCode"] == 1, r3
                assert "ZeroDivisionError" in r3["stderr"], r3
                assert "ZeroDivisionError" in (r3["error"] or ""), r3

                # 4. SystemExit code preservation
                r4 = json.loads(runner_sandbox.execute_script(json.dumps({
                    **base_req,
                    "code": "import sys; sys.exit(7)"
                })))
                assert r4["exitCode"] == 7, r4

                print("HARNESS_ALL_OK")
            """.trimIndent()

            val proc = ProcessBuilder("python3", "-B", "-c", driver, pyDir!!.absolutePath, tempRoot.absolutePath)
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader().readText()
            assertTrue("python3 harness test timed out", proc.waitFor(20, TimeUnit.SECONDS))
            assertEquals("Harness test failed:\n$output", 0, proc.exitValue())
            assertTrue("Expected HARNESS_ALL_OK, got:\n$output", output.contains("HARNESS_ALL_OK"))
        } finally {
            SandboxWorkspaceManager.deleteTreeSafely(tempRoot)
        }
    }
}
