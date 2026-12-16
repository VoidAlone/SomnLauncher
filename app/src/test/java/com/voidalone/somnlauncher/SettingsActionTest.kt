package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsActionTest {
    @Test
    fun releaseOrderingContainsBackdropControlsWithoutDiagnostics() {
        assertEquals(
            listOf(
                SomnSettingsAction.OPEN_APPLICATIONS,
                SomnSettingsAction.CYCLE_APPEARANCE,
                SomnSettingsAction.TOGGLE_IMMERSIVE,
                SomnSettingsAction.OPEN_CONTROLS,
                SomnSettingsAction.CYCLE_APPS_DRAWER_LAYOUT,
                SomnSettingsAction.CYCLE_APPS_SELECTION_PANEL,
                SomnSettingsAction.CHOOSE_BACKDROP,
                SomnSettingsAction.CLEAR_BACKDROP,
                SomnSettingsAction.FOCAL_LEFT,
                SomnSettingsAction.FOCAL_RIGHT,
                SomnSettingsAction.FOCAL_UP,
                SomnSettingsAction.FOCAL_DOWN,
                SomnSettingsAction.RESET_FOCAL
            ),
            orderedSettingsActions(diagnosticsAvailable = false)
        )
        assertNull(resolveSettingsAction(13, diagnosticsAvailable = false))
    }

    @Test
    fun immersiveActionIsAvailableWithoutApplications() {
        assertEquals(
            SomnSettingsAction.TOGGLE_IMMERSIVE,
            resolveSettingsAction(1, diagnosticsAvailable = false, applicationsEnabled = false)
        )
    }

    @Test
    fun controlsActionIsAvailableWithoutApplications() {
        assertEquals(
            SomnSettingsAction.OPEN_CONTROLS,
            resolveSettingsAction(2, diagnosticsAvailable = false, applicationsEnabled = false)
        )
    }

    @Test
    fun appearanceIsAvailableWithoutApplicationsAndDefaultsToTerminalPerSurface() {
        assertEquals(
            SomnSettingsAction.CYCLE_APPEARANCE,
            orderedSettingsActions(diagnosticsAvailable = false, applicationsEnabled = false).first()
        )
        val themes = LauncherThemes(secondary = LauncherTheme.fromStableId("soft"))
        assertEquals(LauncherTheme.TERMINAL, themes[LauncherSurface.PRIMARY])
        assertEquals(LauncherTheme.SOFT, themes[LauncherSurface.SECONDARY])
        assertEquals(LauncherTheme.SOFT, themes[LauncherSurface.PRIMARY].next())
        assertEquals(LauncherTheme.TERMINAL, themes[LauncherSurface.SECONDARY].next())
        assertEquals(LauncherTheme.TERMINAL, LauncherTheme.fromStableId("unknown"))
        assertEquals(LauncherTheme.TERMINAL, LauncherTheme.fromStableId(null))
    }

    @Test
    fun debugOrderingAppendsDiagnosticsAndResolvesSameModel() {
        val actions = orderedSettingsActions(diagnosticsAvailable = true)

        assertEquals(SomnSettingsAction.OPEN_DIAGNOSTICS, actions.last())
        assertEquals(
            SomnSettingsAction.OPEN_DIAGNOSTICS,
            resolveSettingsAction(actions.lastIndex, diagnosticsAvailable = true)
        )
    }
}
