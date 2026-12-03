package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherEntryRoutingTest {
    @Test
    fun lowerDisplayIconEntryRetainsExplicitWorkspaceCompatibility() {
        val decision = decideLauncherEntryTarget(17, displayIsValid = true, primaryDisplayId = 0)

        assertEquals(LauncherEntryTarget.SECONDARY, decision.target)
        assertEquals("valid_non_primary_display", decision.reason)
    }

    @Test
    fun primaryOrAmbiguousDisplayRoutesPrimary() {
        assertEquals(LauncherEntryTarget.PRIMARY, decideLauncherEntryTarget(0, true, 0).target)
        assertEquals(LauncherEntryTarget.PRIMARY, decideLauncherEntryTarget(null, false, 0).target)
        assertEquals(LauncherEntryTarget.PRIMARY, decideLauncherEntryTarget(17, false, 0).target)
    }
}
