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
        assertNull(resolveSettingsAction(8, diagnosticsAvailable = false))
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
