package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.data.WinterThemeMode
import com.runner.app.data.WinterThemePolicy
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
        assertTrue(dark.moundBottom != light.moundBottom)
    }
}
