package com.runner.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProotCommandBuilderTest {

    private fun sampleConfig(
        disableSeccomp: Boolean = false,
        extraEnv: Map<String, String> = emptyMap(),
        workingDir: String = "/root"
    ): ProotLaunchConfig = ProotLaunchConfig(
        prootBinary = File("/app/lib/arm64/libproot.so"),
        loaderBinary = File("/app/lib/arm64/libproot-loader.so"),
        nativeLibDir = File("/app/lib/arm64"),
        rootfsDir = File("/data/files/sandbox/rootfs"),
        hostTmpDir = File("/data/files/sandbox/tmp"),
        hostShmDir = File("/data/files/sandbox/shm"),
        prootTmpDir = File("/data/files/sandbox/proot-tmp"),
        l2sDir = File("/data/files/sandbox/l2s"),
        request = SandboxExecRequest(
            command = "echo hello",
            workingDir = workingDir,
            extraEnv = extraEnv,
            disableSeccomp = disableSeccomp
        )
    )

    @Test
    fun buildArgv_includesCoreProotFlagsAndIsolatedGuestEnv() {
        val argv = ProotCommandBuilder.buildArgv(
            sampleConfig(
                extraEnv = mapOf(
                    "PYTHONUNBUFFERED" to "1",
                    "LD_PRELOAD" to "/evil.so",
                    "PROOT_LOADER" to "/evil",
                    "BAD KEY" to "x"
                )
            )
        )

        assertEquals("/app/lib/arm64/libproot.so", argv[0])
        assertTrue(argv.contains("--kill-on-exit"))
        assertTrue(argv.contains("--link2symlink"))
        assertTrue(argv.contains("--sysvipc"))
        assertTrue(argv.contains("-L"))
        assertTrue(argv.contains("--change-id=0:0"))
        assertTrue(argv.contains("--rootfs=/data/files/sandbox/rootfs"))
        assertTrue(argv.contains("--cwd=/root"))
        assertTrue(argv.contains("--bind=/data/files/sandbox/tmp:/tmp"))
        assertTrue(argv.contains("--bind=/data/files/sandbox/shm:/dev/shm"))

        val envIdx = argv.indexOf("/usr/bin/env")
        assertTrue(envIdx > 0)
        assertEquals("-i", argv[envIdx + 1])
        assertTrue(argv.contains("PYTHONUNBUFFERED=1"))
        assertFalse(argv.any { it.startsWith("LD_PRELOAD=") })
        assertFalse(argv.any { it.startsWith("PROOT_LOADER=") })
        assertFalse(argv.any { it.startsWith("BAD KEY=") })

        assertEquals(listOf("/bin/sh", "-c", "echo hello"), argv.takeLast(3))
    }

    @Test
    fun buildHostEnv_setsProotVarsAndStripsLdPreloadAndTermux() {
        val inherited = mapOf(
            "PATH" to "/system/bin",
            "LD_PRELOAD" to "/data/data/com.termux/files/usr/lib/libtermux-exec.so",
            "TERMUX_VERSION" to "0.118",
            "PROOT_NO_SECCOMP" to "1"
        )
        val envDefault = ProotCommandBuilder.buildHostEnv(sampleConfig(disableSeccomp = false), inherited)
        assertEquals("/app/lib/arm64/libproot-loader.so", envDefault["PROOT_LOADER"])
        assertEquals("/data/files/sandbox/proot-tmp", envDefault["PROOT_TMP_DIR"])
        assertEquals("/data/files/sandbox/l2s", envDefault["PROOT_L2S_DIR"])
        assertEquals("/app/lib/arm64", envDefault["LD_LIBRARY_PATH"])
        assertNull(envDefault["LD_PRELOAD"])
        assertNull(envDefault["TERMUX_VERSION"])
        assertNull(envDefault["PROOT_NO_SECCOMP"])

        val envNoSeccomp = ProotCommandBuilder.buildHostEnv(sampleConfig(disableSeccomp = true), inherited)
        assertEquals("1", envNoSeccomp["PROOT_NO_SECCOMP"])
    }

    @Test
    fun looksLikeSeccompFailure_distinguishesSeccompFromNormalErrors() {
        val sigsys = SandboxExecResult(exitCode = 159, stdout = "", stderr = "", durationMs = 10)
        val msgErr = SandboxExecResult(
            exitCode = 1,
            stdout = "",
            stderr = "To workaround it, set the env. variable PROOT_NO_SECCOMP to 1.",
            durationMs = 10
        )
        val normalErr = SandboxExecResult(exitCode = 1, stdout = "", stderr = "file not found", durationMs = 10)
        val ok = SandboxExecResult(exitCode = 0, stdout = "ok", stderr = "", durationMs = 10)

        assertTrue(ProotCommandBuilder.looksLikeSeccompFailure(sigsys))
        assertTrue(ProotCommandBuilder.looksLikeSeccompFailure(msgErr))
        assertFalse(ProotCommandBuilder.looksLikeSeccompFailure(normalErr))
        assertFalse(ProotCommandBuilder.looksLikeSeccompFailure(ok))
    }

    @Test
    fun sanitizeGuestWorkingDir_rejectsRelativeOrInvalidPaths() {
        assertEquals("/root", ProotCommandBuilder.sanitizeGuestWorkingDir(""))
        assertEquals("/root", ProotCommandBuilder.sanitizeGuestWorkingDir("relative/path"))
        assertEquals("/workspace", ProotCommandBuilder.sanitizeGuestWorkingDir("/workspace"))
    }
}
