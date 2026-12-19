package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.data.SettingsStore
import com.runner.app.ui.components.formatComposerFolderLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiRedesignStage2Test {

    @Test
    fun `terminalAmbientEnabled defaults to false`() {
        assertFalse(AppSettings().terminalAmbientEnabled)
    }

    @Test
    fun `resolveTerminalAmbientMigration turns off legacy default once and preserves manual opt in`() {
        assertFalse(SettingsStore.resolveTerminalAmbientMigration(rawEnabled = true, alreadyMigrated = false))
        assertFalse(SettingsStore.resolveTerminalAmbientMigration(rawEnabled = false, alreadyMigrated = false))
        assertTrue(SettingsStore.resolveTerminalAmbientMigration(rawEnabled = true, alreadyMigrated = true))
        assertFalse(SettingsStore.resolveTerminalAmbientMigration(rawEnabled = false, alreadyMigrated = true))
    }

    @Test
    fun `formatComposerFolderLabel returns compact default and clean folder names`() {
        assertEquals("Память", formatComposerFolderLabel(""))
        assertEquals("Память", formatComposerFolderLabel("   "))
        assertEquals("Download", formatComposerFolderLabel("/storage/emulated/0/Download"))
        assertEquals("Work", formatComposerFolderLabel("/storage/emulated/0/Documents/Work/"))
    }
}
