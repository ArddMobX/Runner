package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.data.WinterThemeMode
import com.runner.app.data.WinterThemePolicy
import com.runner.app.ui.components.SnowWaveSurface
import com.runner.app.ui.components.winterPaletteForSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WinterThemeTest {

    @Test
    fun winterThemeMode_parsesCodesAndDefaultsToAuto() {
        assertEquals(WinterThemeMode.OFF, WinterThemeMode.fromCode("off"))
        assertEquals(WinterThemeMode.AUTO, WinterThemeMode.fromCode("auto"))
        assertEquals(WinterThemeMode.ON, WinterThemeMode.fromCode("ON"))
        assertEquals(WinterThemeMode.AUTO, WinterThemeMode.fromCode(null))
        assertEquals(WinterThemeMode.AUTO, WinterThemeMode.fromCode("invalid"))
        assertEquals(WinterThemeMode.AUTO, AppSettings().winterThemeMode)
    }

    @Test
    fun winterThemePolicy_respectsOffOnAndSeasonalAutoWindow() {
        assertFalse(WinterThemePolicy.isActive(WinterThemeMode.OFF, monthOneBased = 12))
        assertFalse(WinterThemePolicy.isActive(WinterThemeMode.OFF, monthOneBased = 1))

        assertTrue(WinterThemePolicy.isActive(WinterThemeMode.ON, monthOneBased = 7))
        assertTrue(WinterThemePolicy.isActive(WinterThemeMode.ON, monthOneBased = 12))

        assertTrue(WinterThemePolicy.isActive(WinterThemeMode.AUTO, monthOneBased = 12))
        assertTrue(WinterThemePolicy.isActive(WinterThemeMode.AUTO, monthOneBased = 1))
        assertFalse(WinterThemePolicy.isActive(WinterThemeMode.AUTO, monthOneBased = 2))
        assertFalse(WinterThemePolicy.isActive(WinterThemeMode.AUTO, monthOneBased = 7))
        assertFalse(WinterThemePolicy.isActive(WinterThemeMode.AUTO, monthOneBased = 11))
    }

    @Test
    fun winterPalette_adaptsDistinctlyForDarkAndLightSurfaces() {
        val dark = winterPaletteForSurface(isDark = true)
        val light = winterPaletteForSurface(isDark = false)

        assertNull(dark.moundOutline)
        assertNotNull(light.moundOutline)
        assertTrue(dark.crystalColor != light.crystalColor)
        assertTrue(dark.frostCrystal != light.frostCrystal)
        assertTrue(dark.moundBottom != light.moundBottom)
    }

    @Test
    fun snowWaveSurface_propagatesWaveSmoothlyAndSettlesToRest() {
        val wave = SnowWaveSurface(nodeCount = 20)
        // Импульс скорости НЕ телепортирует высоту в кадре 0!
        wave.impulse(normalizedCenter = 0.25f, velocityDpPerSec = 45f, spreadNorm = 0.12f)
        assertEquals(0f, wave.sample(0.25f), 0.0001f)

        // После нескольких кадров гребень плавно поднимается, а волна доходит до соседних точек.
        var stillActive = false
        repeat(6) { stillActive = wave.step(0.016f) }
        assertTrue(stillActive)
        assertTrue(wave.sample(0.25f) > 0.5f)
        // Границы всегда приклеены к основанию.
        assertEquals(0f, wave.heights.first(), 0.0001f)
        assertEquals(0f, wave.heights.last(), 0.0001f)

        // Через ~2 секунды волна полностью успокаивается (0% CPU в покое).
        var running = true
        repeat(150) {
            if (running) running = wave.step(0.016f)
        }
        assertFalse(running)
        assertEquals(0f, wave.sample(0.25f), 0.001f)
    }
}
