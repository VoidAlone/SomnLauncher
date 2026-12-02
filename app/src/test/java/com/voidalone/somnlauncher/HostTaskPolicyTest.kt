package com.voidalone.somnlauncher

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.view.Display
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostTaskPolicyTest {
    @Test
    fun explicitWorkspaceActionUsesPermanentPackageIdentity() {
        assertEquals(
            "com.voidalone.somnlauncher.action.EXPLICIT_SECONDARY_WORKSPACE",
            ACTION_EXPLICIT_SECONDARY_WORKSPACE
        )
    }

    @Test
    fun aynThorIdentityIsExplicitAndInjectable() {
        assertTrue(isRecognizedAynThor(DisplayDeviceIdentity("AYN", "AYN Thor", "kalama")))
        assertFalse(isRecognizedAynThor(DisplayDeviceIdentity("AYN", "Other", "kalama")))
        assertFalse(isRecognizedAynThor(DisplayDeviceIdentity("Other", "AYN Thor", "kalama")))
    }

    @Test
    fun genericDevicesIgnoreThorMode() {
        assertEquals(
            SecondaryDisplayPowerState.ON,
            applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, recognizedAynThor = false, oemMode = 1)
        )
    }

    @Test
    fun thorModeOneDisablesSecondaryWhileZeroAndTwoEnableIt() {
        assertEquals(SecondaryDisplayPowerState.ON, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 0))
        assertEquals(SecondaryDisplayPowerState.OFF, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 1))
        assertEquals(SecondaryDisplayPowerState.ON, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 2))
    }

    @Test
    fun thorUnknownModeFallsBackToPublicState() {
        assertEquals(SecondaryDisplayPowerState.ON, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, null))
        assertEquals(SecondaryDisplayPowerState.ON, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 99))
        assertEquals(SecondaryDisplayPowerState.OFF, applySecondaryPanelPolicy(SecondaryDisplayPowerState.OFF, true, 0))
    }

    @Test
    fun displayPowerClassifierOnlyTreatsFullyOnAsInteractive() {
        assertEquals(SecondaryDisplayPowerState.UNAVAILABLE, classifySecondaryDisplayPower(false, null))
        assertEquals(SecondaryDisplayPowerState.ON, classifySecondaryDisplayPower(true, Display.STATE_ON))
        assertEquals(SecondaryDisplayPowerState.OFF, classifySecondaryDisplayPower(true, Display.STATE_OFF))
        assertEquals(SecondaryDisplayPowerState.OFF, classifySecondaryDisplayPower(true, Display.STATE_DOZE))
        assertEquals(SecondaryDisplayPowerState.OFF, classifySecondaryDisplayPower(true, Display.STATE_DOZE_SUSPEND))
        assertEquals(SecondaryDisplayPowerState.OFF, classifySecondaryDisplayPower(true, Display.STATE_ON_SUSPEND))
        assertEquals(SecondaryDisplayPowerState.OFF, classifySecondaryDisplayPower(true, Display.STATE_UNKNOWN))
    }

    @Test
    fun secondaryHostRequiresAValidNonPrimaryDisplay() {
        assertTrue(isEligibleSecondaryHostDisplay(4, primaryDisplayId = 0, displayIsValid = true))
        assertFalse(isEligibleSecondaryHostDisplay(0, primaryDisplayId = 0, displayIsValid = true))
        assertFalse(isEligibleSecondaryHostDisplay(null, primaryDisplayId = 0, displayIsValid = false))
        assertFalse(isEligibleSecondaryHostDisplay(4, primaryDisplayId = 0, displayIsValid = false))
    }

    @Test
    fun initialSecondaryHostAlsoRequiresDisplayOn() {
        assertTrue(isInitialSecondaryHostEligible(4, 0, true, SecondaryDisplayPowerState.ON))
        assertFalse(isInitialSecondaryHostEligible(4, 0, true, SecondaryDisplayPowerState.OFF))
        assertFalse(isInitialSecondaryHostEligible(0, 0, true, SecondaryDisplayPowerState.ON))
    }

    @Test
    fun diagnosticsUsesAnIsolatedReusableTaskIntent() {
        assertEquals(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            diagnosticsLaunchFlags()
        )
    }

    @Test
    fun diagnosticsAvailabilityFollowsOnlyTheDebuggableFlag() {
        assertTrue(isDiagnosticsAvailable(ApplicationInfo.FLAG_DEBUGGABLE))
        assertTrue(isDiagnosticsAvailable(ApplicationInfo.FLAG_DEBUGGABLE or ApplicationInfo.FLAG_ALLOW_BACKUP))
        assertFalse(isDiagnosticsAvailable(0))
        assertFalse(isDiagnosticsAvailable(ApplicationInfo.FLAG_ALLOW_BACKUP))
    }

    @Test
    fun homeIntentCategoriesChooseOnlyTheirPhysicalSurface() {
        assertTrue(
            isHomeIntentForSurface(
                Intent.ACTION_MAIN,
                setOf(Intent.CATEGORY_HOME),
                LauncherSurface.PRIMARY
            )
        )
        assertTrue(
            isHomeIntentForSurface(
                Intent.ACTION_MAIN,
                setOf(Intent.CATEGORY_SECONDARY_HOME),
                LauncherSurface.SECONDARY
            )
        )
        assertFalse(
            isHomeIntentForSurface(
                Intent.ACTION_VIEW,
                setOf(Intent.CATEGORY_HOME),
                LauncherSurface.PRIMARY
            )
        )
        assertFalse(
            isHomeIntentForSurface(
                Intent.ACTION_MAIN,
                setOf(Intent.CATEGORY_LAUNCHER),
                LauncherSurface.SECONDARY
            )
        )
    }
}
