package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.data.InstructionProfile
import com.runner.app.ui.SettingsInitialSection
import com.runner.app.ui.SettingsRoute
import com.runner.app.ui.buildInitialSettingsStack
import com.runner.app.ui.components.formatActiveProfileBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UiDrawerAndNavigationStage3Test {

    @Test
    fun `formatActiveProfileBadge hides default profile and shows custom or preset titles`() {
        val profiles = AppSettings.DEFAULT_PROFILES + InstructionProfile(
            id = "dev",
            title = "  Код-ревью  ",
            instructions = "Проверяй диффы строго"
        )

        assertNull(formatActiveProfileBadge(profiles, AppSettings.DEFAULT_PROFILE_ID))
        assertEquals("Краткий", formatActiveProfileBadge(profiles, "brief"))
        assertEquals("Код-ревью", formatActiveProfileBadge(profiles, "dev"))
        assertNull(formatActiveProfileBadge(profiles, "missing_id"))
    }

    @Test
    fun `buildInitialSettingsStack routes directly to drawer shortcuts and preserves provider deep link`() {
        assertEquals(
            listOf(SettingsRoute.Root),
            buildInitialSettingsStack(null, SettingsInitialSection.ROOT)
        )
        assertEquals(
            listOf(SettingsRoute.Commands),
            buildInitialSettingsStack(null, SettingsInitialSection.COMMANDS)
        )
        assertEquals(
            listOf(SettingsRoute.AgentBehavior),
            buildInitialSettingsStack(null, SettingsInitialSection.PROFILES)
        )
        assertEquals(
            listOf(SettingsRoute.Trash),
            buildInitialSettingsStack(null, SettingsInitialSection.TRASH)
        )
        assertEquals(
            listOf(SettingsRoute.Usage),
            buildInitialSettingsStack(null, SettingsInitialSection.USAGE)
        )
        assertEquals(
            listOf(
                SettingsRoute.Root,
                SettingsRoute.Providers,
                SettingsRoute.ProviderEdit("gemini")
            ),
            buildInitialSettingsStack("gemini", SettingsInitialSection.TRASH)
        )
    }
}
