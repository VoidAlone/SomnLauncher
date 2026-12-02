package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherEntryRoutingTest {
    @Test
    fun validNonPrimaryDisplayRoutesSecondary() {
        assertEquals(
            LauncherEntryTarget.SECONDARY,
            decideLauncherEntryTarget(17, displayIsValid = true, primaryDisplayId = 0).target
        )
    }

    @Test
    fun primaryOrAmbiguousDisplayRoutesPrimary() {
        assertEquals(LauncherEntryTarget.PRIMARY, decideLauncherEntryTarget(0, true, 0).target)
        assertEquals(LauncherEntryTarget.PRIMARY, decideLauncherEntryTarget(null, false, 0).target)
        assertEquals(LauncherEntryTarget.PRIMARY, decideLauncherEntryTarget(17, false, 0).target)
    }
}
