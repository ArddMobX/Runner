package com.runner.app

import com.runner.app.service.ShizukuExecProtocol
import com.runner.app.service.ShizukuExecResult
import com.runner.app.tools.ShizukuBridge
import com.runner.app.tools.ShizukuState
import com.runner.app.tools.ShizukuStatus
import com.runner.app.tools.ShizukuTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuBridgeTest {

    @Test
    fun shellQuoteWrapsSimpleCommand() {
        assertEquals("'pkg update'", ShizukuBridge.shellQuote("pkg update"))
    }

    @Test
    fun shellQuoteEscapesSingleQuotes() {
        assertEquals(
            "'echo '\\''hi'\\'''",
            ShizukuBridge.shellQuote("echo 'hi'")
        )
    }

    @Test
    fun evaluateStateCoversAllLifecycleStates() {
        assertEquals(
            ShizukuState.NOT_INSTALLED,
            ShizukuBridge.evaluateState(
                installed = false,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false
            )
        )
        assertEquals(
            ShizukuState.SERVICE_NOT_RUNNING,
            ShizukuBridge.evaluateState(
                installed = true,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false
            )
        )
        assertEquals(
            ShizukuState.PRE_V11_UNSUPPORTED,
            ShizukuBridge.evaluateState(
                installed = true,
                binderAlive = true,
                preV11 = true,
                permissionGranted = false
            )
        )
        assertEquals(
            ShizukuState.PERMISSION_REQUIRED,
            ShizukuBridge.evaluateState(
                installed = true,
                binderAlive = true,
                preV11 = false,
                permissionGranted = false
            )
        )
        assertEquals(
            ShizukuState.READY,
            ShizukuBridge.evaluateState(
                installed = true,
                binderAlive = true,
                preV11 = false,
                permissionGranted = true
            )
        )
    }

    @Test
    fun selectTransportPrefersNativeWithoutTermuxAndFallsBackToRish() {
        // Прямой Binder работает полностью без Termux.
        assertEquals(
            ShizukuTransport.NATIVE_BINDER,
            ShizukuBridge.selectTransport(
                nativeState = ShizukuState.READY,
                shizukuInstalled = true,
                termuxEnabled = false,
                termuxInstalled = false
            )
        )
        // Даже если Termux включён, приоритет у прямого Binder API.
        assertEquals(
            ShizukuTransport.NATIVE_BINDER,
            ShizukuBridge.selectTransport(
                nativeState = ShizukuState.READY,
                shizukuInstalled = true,
                termuxEnabled = true,
                termuxInstalled = true
            )
        )
        // Если прямой доступ ещё не выдан, но Termux-мост активен — фолбэк на rish.
        assertEquals(
            ShizukuTransport.TERMUX_RISH,
            ShizukuBridge.selectTransport(
                nativeState = ShizukuState.PERMISSION_REQUIRED,
                shizukuInstalled = true,
                termuxEnabled = true,
                termuxInstalled = true
            )
        )
        // Без прямого доступа и без Termux — транспорт отсутствует.
        assertEquals(
            ShizukuTransport.NONE,
            ShizukuBridge.selectTransport(
                nativeState = ShizukuState.PERMISSION_REQUIRED,
                shizukuInstalled = true,
                termuxEnabled = false,
                termuxInstalled = false
            )
        )
    }

    @Test
    fun preflightAllowsNativeWithoutTermuxAndExplainsMissingPermission() {
        val readyStatus = ShizukuStatus(
            installed = true,
            binderAlive = true,
            permissionGranted = true,
            preV11 = false,
            state = ShizukuState.READY,
            uid = 2000
        )
        assertNull(
            ShizukuBridge.buildPreFlightError(
                shizukuEnabled = true,
                nativeStatus = readyStatus,
                termuxEnabled = false,
                termuxInstalled = false
            )
        )
        assertEquals("ADB (uid 2000)", readyStatus.privilegeLabel)
        assertTrue(
            ShizukuBridge.formatUserFacingStatus(readyStatus, termuxFallbackAvailable = false)
                .contains("Binder API")
        )

        val needPermStatus = ShizukuStatus(
            installed = true,
            binderAlive = true,
            permissionGranted = false,
            preV11 = false,
            state = ShizukuState.PERMISSION_REQUIRED
        )
        val err = ShizukuBridge.buildPreFlightError(
            shizukuEnabled = true,
            nativeStatus = needPermStatus,
            termuxEnabled = false,
            termuxInstalled = false
        )
        assertNotNull(err)
        assertTrue(err!!.contains("разрешения Shizuku"))
        assertFalse(err.contains("нужен Termux"))

        // Если Shizuku-мост выключен, ошибка всегда явная.
        val disabledErr = ShizukuBridge.buildPreFlightError(
            shizukuEnabled = false,
            nativeStatus = readyStatus,
            termuxEnabled = true,
            termuxInstalled = true
        )
        assertNotNull(disabledErr)
        assertTrue(disabledErr!!.contains("выключен"))
    }

    @Test
    fun execProtocolRoundTripsMultilineAndColonContainingOutput() {
        val original = ShizukuExecResult(
            exitCode = 0,
            timedOut = false,
            cancelled = false,
            truncated = true,
            output = "uid=2000(shell) gid=2000(shell)\npackage:com.runner.app:1\nline:with:colons"
        )
        val encoded = ShizukuExecProtocol.encode(original)
        val decoded = ShizukuExecProtocol.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun formatNativeResultStripsAnsiHandlesTimeoutAndCancellation() {
        val ok = ShizukuBridge.formatNativeResult(
            ShizukuExecResult(
                exitCode = 0,
                timedOut = false,
                cancelled = false,
                truncated = false,
                output = "\u001B[32muid=2000(shell)\u001B[0m\n"
            ),
            timeoutSeconds = 30
        )
        assertTrue(ok.contains("Выполнено (код 0) [Shizuku]:"))
        assertTrue(ok.contains("uid=2000(shell)"))
        assertFalse(ok.contains("\u001B["))

        val timeout = ShizukuBridge.formatNativeResult(
            ShizukuExecResult(
                exitCode = -1,
                timedOut = true,
                cancelled = false,
                truncated = false,
                output = "partial log"
            ),
            timeoutSeconds = 15
        )
        assertTrue(timeout.contains("таймаут (15 сек)"))
        assertTrue(timeout.contains("partial log"))

        val cancelled = ShizukuBridge.formatNativeResult(
            ShizukuExecResult(
                exitCode = -1,
                timedOut = false,
                cancelled = true,
                truncated = false,
                output = ""
            ),
            timeoutSeconds = 30
        )
        assertEquals("Остановлено пользователем.", cancelled)
    }
}
