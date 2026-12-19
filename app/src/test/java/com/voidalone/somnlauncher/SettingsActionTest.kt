package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsActionTest {
    @Test
    fun releaseShowsCategoriesAndDebugAppendsDiagnostics() {
        val root = listOf(
            SomnSettingsAction.OPEN_APPEARANCE,
            SomnSettingsAction.OPEN_DRAWER,
            SomnSettingsAction.OPEN_DISPLAY,
            SomnSettingsAction.OPEN_CONTROLS
        )
        assertEquals(root, orderedSettingsActions(diagnosticsAvailable = false))
        assertEquals(
            root + SomnSettingsAction.OPEN_DIAGNOSTICS,
            orderedSettingsActions(diagnosticsAvailable = true)
        )
    }

    @Test
    fun appearanceContainsThemeCornerStyleOuterGapAndAllBackdropActions() {
        assertEquals(
            listOf(
                SomnSettingsAction.BACK_TO_SETTINGS,
                SomnSettingsAction.CYCLE_APPEARANCE,
                SomnSettingsAction.CYCLE_CORNER_STYLE,
                SomnSettingsAction.ADJUST_OUTER_GAP,
                SomnSettingsAction.CYCLE_APP_ICON_PACK,
                SomnSettingsAction.CHOOSE_BACKDROP,
                SomnSettingsAction.CLEAR_BACKDROP,
                SomnSettingsAction.FOCAL_LEFT,
                SomnSettingsAction.FOCAL_RIGHT,
                SomnSettingsAction.FOCAL_UP,
                SomnSettingsAction.FOCAL_DOWN,
                SomnSettingsAction.RESET_FOCAL
            ),
            orderedSettingsActions(diagnosticsAvailable = true, category = SettingsCategory.APPEARANCE)
        )
    }

    @Test
    fun horizontalInputStepsOnlyWhileOuterGapIsSelected() {
        val surface = LauncherSurface.PRIMARY
        val state = LauncherState()
        val left = LauncherCommand.LEFT
        val right = LauncherCommand.RIGHT
        assertNull(state.selectedOuterGapStep(surface, left))
        state.touchSpace(surface, SpaceId.SETTINGS)
        assertNull(state.selectedOuterGapStep(surface, right))
        state.openSettingsCategory(surface, SettingsCategory.APPEARANCE)
        assertNull(state.selectedOuterGapStep(surface, right)) // Theme
        val index = state.settingsActions(surface).indexOf(SomnSettingsAction.ADJUST_OUTER_GAP)
        state.touchSelectSetting(surface, index)
        assertEquals(OuterGapAdjustment.DECREASE, state.selectedOuterGapStep(surface, left))
        assertEquals(OuterGapAdjustment.INCREASE, state.selectedOuterGapStep(surface, right))
        assertNull(state.selectedOuterGapStep(surface, LauncherCommand.DOWN))
        state.navigate(LauncherCommand.DOWN, surface)
        assertNull(state.selectedOuterGapStep(surface, left))
    }

    @Test
    fun drawerAndDisplayContainTheirPreferences() {
        assertEquals(
            listOf(
                SomnSettingsAction.BACK_TO_SETTINGS,
                SomnSettingsAction.CYCLE_APPS_DRAWER_LAYOUT,
                SomnSettingsAction.CYCLE_APPS_SELECTION_PANEL,
                SomnSettingsAction.CYCLE_APPS_FOLDER_PICKER_POSITION,
                SomnSettingsAction.CYCLE_APPS_ITEM_FILL,
                SomnSettingsAction.CYCLE_FOLDER_STRIP_STYLE
            ),
            orderedSettingsActions(diagnosticsAvailable = false, category = SettingsCategory.DRAWER)
        )
        assertEquals(
            listOf(SomnSettingsAction.BACK_TO_SETTINGS, SomnSettingsAction.TOGGLE_IMMERSIVE),
            orderedSettingsActions(diagnosticsAvailable = false, category = SettingsCategory.DISPLAY)
        )
    }

    @Test
    fun onlyDrawerIsOmittedWithoutApplications() {
        assertEquals(
            listOf(
                SomnSettingsAction.OPEN_APPEARANCE,
                SomnSettingsAction.OPEN_DISPLAY,
                SomnSettingsAction.OPEN_CONTROLS
            ),
            orderedSettingsActions(diagnosticsAvailable = false, applicationsEnabled = false)
        )
    }

    @Test
    fun themeDefaultsToTerminalPerSurface() {
        val themes = LauncherThemes(secondary = LauncherTheme.fromStableId("soft"))
        assertEquals(LauncherTheme.TERMINAL, themes[LauncherSurface.PRIMARY])
        assertEquals(LauncherTheme.SOFT, themes[LauncherSurface.SECONDARY])
        assertEquals(LauncherTheme.SOFT, themes[LauncherSurface.PRIMARY].next())
        assertEquals(LauncherTheme.TERMINAL, themes[LauncherSurface.SECONDARY].next())
        assertEquals(LauncherTheme.TERMINAL, LauncherTheme.fromStableId("unknown"))
        assertEquals(LauncherTheme.TERMINAL, LauncherTheme.fromStableId(null))
    }
}
