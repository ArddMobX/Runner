package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.service.VirtualDisplayCommands
import com.runner.app.ui.LiveAgentManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualDisplayStage5Test {

    @After
    fun tearDown() {
        LiveAgentManager.previewOverlayActiveCheck = { false }
        LiveAgentManager.setVirtualDisplayId(null)
    }

    @Test
    fun calculateSpec_scalesPortraitPreservingAspectAndEvenHeight() {
        val spec = VirtualDisplayCommands.calculateSpec(1080, 2400, 420)
        assertEquals(720, spec.width)
        assertEquals(1600, spec.height)
        assertEquals(0, spec.height % 2)
        assertTrue(spec.densityDpi in 200..360)

        // Альбомные размеры нормализуются в портретный виртуальный дисплей.
        val fromLandscape = VirtualDisplayCommands.calculateSpec(2400, 1080, 420)
        assertEquals(spec, fromLandscape)
    }

    @Test
    fun commandBuilders_quoteSafelyAndFormatDisplayFlags() {
        val compCmd = VirtualDisplayCommands.buildAmStartComponentCommand(
            displayId = 3,
            componentFlatName = "org.telegram.messenger/.DefaultIcon"
        )
        assertEquals(
            "am start --display 3 -W -f 0x10000000 -n 'org.telegram.messenger/.DefaultIcon'",
            compCmd
        )

        val urlCmd = VirtualDisplayCommands.buildAmStartUrlCommand(
            displayId = 2,
            url = "https://example.com/?a=1&b='test';rm -rf /"
        )
        assertTrue(urlCmd.startsWith("am start --display 2 -f 0x10000000 -a android.intent.action.VIEW -d "))
        // Одинарная кавычка экранирована через '\"'\"', метасимволы оболочки изолированы.
        assertTrue(urlCmd.contains("'\"'\"'test'\"'\"'"))

        assertEquals("input -d 2 tap 350 780", VirtualDisplayCommands.buildInputTapCommand(2, 349.6f, 780.2f))
        assertEquals("input -d 2 tap 0 0", VirtualDisplayCommands.buildInputTapCommand(2, Float.NaN, -50f))
        assertEquals(
            "input -d 2 swipe 120 400 120 400 650",
            VirtualDisplayCommands.buildInputLongPressCommand(2, 120f, 400f)
        )
        assertEquals(
            "input -d 2 swipe 360 1200 360 400 280",
            VirtualDisplayCommands.buildInputSwipeCommand(2, 360f, 1200f, 360f, 400f)
        )
        assertEquals("input -d 2 keyevent 4", VirtualDisplayCommands.buildInputKeyEventCommand(2, 4))
    }

    @Test
    fun parseSecondaryDisplayIds_extractsOnlyNonDefaultIds() {
        val sampleDumpsys = """
            DISPLAY MANAGER (dumpsys display)
              mDisplayId=0
              DisplayDeviceInfo{"Built-in Screen": uniqueId="local:0", displayId=0}
              mDisplayId=2
              DisplayDeviceInfo{"Overlay #1": displayId=3}
              Display #5: state=ON
        """.trimIndent()

        val ids = VirtualDisplayCommands.parseSecondaryDisplayIds(sampleDumpsys)
        assertEquals(setOf(2, 3, 5), ids)
        assertFalse(0 in ids)
        assertTrue(VirtualDisplayCommands.parseSecondaryDisplayIds("").isEmpty())
    }

    @Test
    fun settingsDefaultsAndLiveAgentVirtualDisplayState_behaveCleanly() {
        val defaults = AppSettings()
        assertFalse(defaults.liveVirtualDisplayEnabled)
        assertTrue(defaults.liveVirtualDisplayPreview)

        assertNull(LiveAgentManager.stateFlow.value.virtualDisplayId)
        LiveAgentManager.setVirtualDisplayId(4)
        assertEquals(4, LiveAgentManager.stateFlow.value.virtualDisplayId)
        LiveAgentManager.setVirtualDisplayId(null)
        assertNull(LiveAgentManager.stateFlow.value.virtualDisplayId)
    }
}
