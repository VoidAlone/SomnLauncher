package com.voidalone.somnlauncher

import android.content.ComponentName
import android.os.UserHandle
import sun.misc.Unsafe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherStateTest {
    @Test
    fun primaryTouchSelectsAndTakesLogicalFocus() {
        val state = activeSecondaryState()
        state.activate(LauncherSurface.SECONDARY)

        state.touchSelect(LauncherSurface.PRIMARY, 1)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun activeSecondaryTouchChangesPageAndTakesLogicalFocus() {
        val state = activeSecondaryState()

        state.touchPage(LauncherSurface.SECONDARY, PageId.SETTINGS)

        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.SECONDARY))
    }

    @Test
    fun secondaryTouchWhileOffUnavailableOrMissingSurfaceCannotAct() {
        val off = activeSecondaryState(diagnosticsAvailable = true)
        off.setPage(LauncherSurface.SECONDARY, PageId.SETTINGS)
        off.select(LauncherSurface.SECONDARY, 1)
        val offSelection = off.selection(LauncherSurface.SECONDARY)
        off.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        assertFalse(off.touchSelect(LauncherSurface.SECONDARY, 2))
        assertEquals(LauncherSurface.PRIMARY, off.logicalFocus)
        assertEquals(offSelection, off.selection(LauncherSurface.SECONDARY))
        assertFalse(off.touchActivate(LauncherSurface.SECONDARY))

        val unavailable = activeSecondaryState()
        val unavailablePage = unavailable.page(LauncherSurface.SECONDARY)
        unavailable.updateDisplays(null)
        assertFalse(unavailable.touchPage(LauncherSurface.SECONDARY, PageId.SETTINGS))
        assertEquals(unavailablePage, unavailable.page(LauncherSurface.SECONDARY))

        val missingSurface = LauncherState().apply { updateDisplays(4) }
        assertFalse(missingSurface.touchPage(LauncherSurface.SECONDARY, PageId.SETTINGS))
        assertEquals(LauncherSurface.PRIMARY, missingSurface.logicalFocus)
    }

    @Test
    fun controllerNavigationContinuesFromTouchedSurfaceSelection() {
        val state = activeSecondaryState(diagnosticsAvailable = true)
        state.touchPage(LauncherSurface.SECONDARY, PageId.SETTINGS)
        state.touchSelect(LauncherSurface.SECONDARY, 0)

        state.navigate(LauncherCommand.DOWN)

        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
    }

    @Test
    fun knownCatalogRemainsUsableThroughRefreshFailure() {
        val state = LauncherState()
        val apps = listOf(testApp("A"), testApp("B"))
        state.showApps(apps)
        state.setPage(LauncherSurface.PRIMARY, PageId.APPLICATIONS)
        state.select(LauncherSurface.PRIMARY, 1)

        state.beginDiscovery()
        assertEquals(apps, state.apps)
        assertEquals("B", state.selectedApp(LauncherSurface.PRIMARY)?.label)
        state.showError("refresh failed")

        assertEquals(apps, state.apps)
        assertEquals("B", state.selectedApp(LauncherSurface.PRIMARY)?.label)
        assertEquals(null, state.error)
        assertFalse(state.canRetryDiscovery)
    }

    @Test
    fun initialFailureIsEmptyAndRetryable() {
        val state = LauncherState()

        state.beginDiscovery()
        state.showError("initial failed")

        assertTrue(state.apps.isEmpty())
        assertEquals("initial failed", state.error)
        assertTrue(state.canRetryDiscovery)
    }

    @Test
    fun showAppsPreservesEachSurfaceComponentAcrossReorder() {
        val state = LauncherState()
        val a = testApp("A")
        val b = testApp("B")
        val c = testApp("C")
        state.showApps(listOf(a, b, c))
        state.setPage(LauncherSurface.PRIMARY, PageId.APPLICATIONS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.select(LauncherSurface.SECONDARY, 2)

        state.showApps(listOf(testApp("C"), testApp("A"), testApp("B")))

        assertEquals(b.componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(2, state.selection(LauncherSurface.PRIMARY))
        assertEquals(c.componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)
        assertEquals(0, state.selection(LauncherSurface.SECONDARY))
    }

    @Test
    fun showAppsClampsGracefullyWhenSelectedComponentsDisappear() {
        val state = LauncherState()
        state.showApps(listOf(testApp("A"), testApp("B"), testApp("C")))
        state.setPage(LauncherSurface.PRIMARY, PageId.APPLICATIONS)
        state.select(LauncherSurface.PRIMARY, 2)
        state.select(LauncherSurface.SECONDARY, 1)

        val remaining = testApp("D")
        state.showApps(listOf(remaining))

        assertEquals(0, state.selection(LauncherSurface.PRIMARY))
        assertEquals(0, state.selection(LauncherSurface.SECONDARY))
        assertEquals(remaining.componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(remaining.componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)
    }

    @Test
    fun pageDeckIsIndependentAndClamped() {
        val state = LauncherState()

        assertEquals(PageId.HOME, state.page(LauncherSurface.PRIMARY))
        assertEquals(PageId.APPLICATIONS, state.page(LauncherSurface.SECONDARY))

        state.changePage(LauncherSurface.PRIMARY, -1)
        assertEquals(PageId.HOME, state.page(LauncherSurface.PRIMARY))
        state.changePage(LauncherSurface.PRIMARY, 1)
        assertEquals(PageId.APPLICATIONS, state.page(LauncherSurface.PRIMARY))
        assertEquals(PageId.APPLICATIONS, state.page(LauncherSurface.SECONDARY))

        state.changePage(LauncherSurface.SECONDARY, 1)
        state.changePage(LauncherSurface.SECONDARY, 1)
        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.SECONDARY))
    }

    @Test
    fun losingSecondaryPowerOrSurfaceReturnsFocusToPrimary() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        state.activate(LauncherSurface.SECONDARY)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)

        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.activate(LauncherSurface.SECONDARY)
        state.updateSecondaryActivity(false)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun secondaryHomePresenceDoesNotChangeLogicalFocus() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.NATIVE_SECONDARY_HOME)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun yRequiresAnOnDisplayAndPresentSecondarySurface() {
        val state = LauncherState()
        state.updateDisplays(4)

        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)

        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
    }

    @Test
    fun pageLocalSelectionSurvivesPageChanges() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.select(LauncherSurface.PRIMARY, 1)
        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.setPage(LauncherSurface.PRIMARY, PageId.HOME)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun primaryAndSecondaryPageStateRemainIndependent() {
        val state = LauncherState(diagnosticsAvailable = true)

        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.setPage(LauncherSurface.SECONDARY, PageId.HOME)
        state.select(LauncherSurface.SECONDARY, 1)

        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.PRIMARY))
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
        assertEquals(PageId.HOME, state.page(LauncherSurface.SECONDARY))
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
    }

    @Test
    fun secondaryActivityRoleIsPresenceStateNotVisibilityState() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)

        assertTrue(state.secondaryActivityPresent)
        assertEquals(SecondaryActivityRole.EXPLICIT_WORKSPACE, state.secondaryActivityRole)

        // Stopping beneath another display task does not call this transition; only destruction does.
        state.updateSecondaryActivity(false)
        assertFalse(state.secondaryActivityPresent)
        assertEquals(null, state.secondaryActivityRole)
    }

    @Test
    fun backFromNestedPageReturnsReceivingSurfaceHomeOnly() {
        val state = activeSecondaryState()
        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        state.setPage(LauncherSurface.SECONDARY, PageId.APPLICATIONS)

        assertEquals(
            BackOutcome.NAVIGATED_TO_HOME,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.SECONDARY,
                LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
            ).outcome
        )
        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.PRIMARY))
        assertEquals(PageId.HOME, state.page(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
    }

    @Test
    fun launcherRootsConsumeBackButOrdinaryPrimaryAppMayExit() {
        val state = LauncherState()
        state.setPage(LauncherSurface.SECONDARY, PageId.HOME)

        assertEquals(
            BackOutcome.CONSUMED_AT_ROOT,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.PRIMARY,
                LauncherHostRole.PRIMARY_HOME
            ).outcome
        )
        assertEquals(
            BackOutcome.CONSUMED_AT_ROOT,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.SECONDARY,
                LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
            ).outcome
        )
        assertEquals(
            BackOutcome.EXIT_HOST,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.PRIMARY,
                LauncherHostRole.PRIMARY_APP_FALLBACK
            ).outcome
        )
    }

    @Test
    fun androidSystemBackTransfersFocusToEligibleReceiver() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)

        state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun semanticBackReceivedByPrimaryNavigatesLogicalSecondaryOnly() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        state.setPage(LauncherSurface.SECONDARY, PageId.APPLICATIONS)
        state.activate(LauncherSurface.SECONDARY)

        val result = state.handleBack(
            BackOrigin.SEMANTIC_INPUT,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.SECONDARY, result.targetSurface)
        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.PRIMARY))
        assertEquals(PageId.HOME, state.page(LauncherSurface.SECONDARY))
        assertFalse(result.finishReceiver)
    }

    @Test
    fun semanticBackReceivedBySecondaryNavigatesLogicalPrimaryOnly() {
        val state = LauncherState()
        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        state.setPage(LauncherSurface.SECONDARY, PageId.APPLICATIONS)

        val result = state.handleBack(
            BackOrigin.SEMANTIC_INPUT,
            LauncherSurface.SECONDARY,
            LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
        )

        assertEquals(LauncherSurface.PRIMARY, result.targetSurface)
        assertEquals(PageId.HOME, state.page(LauncherSurface.PRIMARY))
        assertEquals(PageId.APPLICATIONS, state.page(LauncherSurface.SECONDARY))
        assertFalse(result.finishReceiver)
    }

    @Test
    fun systemBackTargetsReceiverDespiteOppositeLogicalFocus() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        state.setPage(LauncherSurface.SECONDARY, PageId.APPLICATIONS)
        state.activate(LauncherSurface.SECONDARY)

        val result = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.PRIMARY, result.targetSurface)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(PageId.HOME, state.page(LauncherSurface.PRIMARY))
        assertEquals(PageId.APPLICATIONS, state.page(LauncherSurface.SECONDARY))
    }

    @Test
    fun androidSystemBackCannotFocusIneligibleSecondaryReceiver() {
        val state = activeSecondaryState()
        state.setPage(LauncherSurface.SECONDARY, PageId.SETTINGS)
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        val result = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.SECONDARY,
            LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
        )

        assertEquals(LauncherSurface.SECONDARY, result.targetSurface)
        assertEquals(PageId.HOME, state.page(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun remoteSemanticRootBackCannotExitPrimaryFallbackReceiver() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setPage(LauncherSurface.SECONDARY, PageId.HOME)
        state.activate(LauncherSurface.SECONDARY)

        val result = state.handleBack(
            BackOrigin.SEMANTIC_INPUT,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_APP_FALLBACK
        )

        assertEquals(LauncherSurface.SECONDARY, result.targetSurface)
        assertEquals(BackOutcome.CONSUMED_AT_ROOT, result.outcome)
        assertFalse(result.finishReceiver)
    }

    @Test
    fun nativeSecondaryPresenceTakesPrecedenceOverExplicitWorkspace() {
        val registry = SecondaryHostRegistry()
        registry.updateTopology(4, SecondaryDisplayPowerState.ON)
        registry.registerActivity(Any(), SecondaryActivityRole.EXPLICIT_WORKSPACE, 4)
        registry.registerActivity(Any(), SecondaryActivityRole.NATIVE_SECONDARY_HOME, 4)

        assertEquals(SecondaryActivityRole.NATIVE_SECONDARY_HOME, registry.summary().preferredActivityRole)
    }

    @Test
    fun offForcesPrimaryAndBlocksLaunchWhilePreservingSecondaryState() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setPage(LauncherSurface.SECONDARY, PageId.SETTINGS)
        state.select(LauncherSurface.SECONDARY, 1)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.SECONDARY))
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
        assertFalse(state.secondaryDisplayUsable)
        assertFalse(state.secondaryInteractive)
        assertFalse(state.secondaryLaunchEligible)
    }

    @Test
    fun unavailableForcesPrimaryAndBlocksLaunchWhilePreservingSecondaryState() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setPage(LauncherSurface.SECONDARY, PageId.SETTINGS)
        state.select(LauncherSurface.SECONDARY, 1)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(null)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.SECONDARY))
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
        assertFalse(state.secondaryInteractive)
        assertFalse(state.secondaryLaunchEligible)
    }

    @Test
    fun displayReturningOnRestoresEligibilityWithoutStealingFocus() {
        val state = LauncherState()
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        state.updateDisplays(4, SecondaryDisplayPowerState.ON)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertTrue(state.secondaryInteractive)
        assertTrue(state.secondaryLaunchEligible)
    }

    @Test
    fun onDisplayWithoutSurfaceRemainsIneligibleUntilSurfaceReturns() {
        val state = LauncherState()
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.updateSecondaryActivity(false)

        assertFalse(state.secondaryInteractive)
        assertFalse(state.secondaryLaunchEligible)
        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)

        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)

        assertTrue(state.secondaryInteractive)
        assertTrue(state.secondaryLaunchEligible)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun thorModeTransitionsUsePhysicalStateAndDoNotRestoreFocus() {
        val state = LauncherState()
        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 0))
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 1))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertFalse(state.secondaryLaunchEligible)

        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 2))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertTrue(state.secondaryLaunchEligible)
    }

    @Test
    fun settingsActionCountAndSelectionMatchDiagnosticsAvailability() {
        val release = LauncherState(diagnosticsAvailable = false)
        release.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        release.select(LauncherSurface.PRIMARY, 1)
        assertEquals(1, release.settingsActionCount)
        assertEquals(0, release.selection(LauncherSurface.PRIMARY))

        val debug = LauncherState(diagnosticsAvailable = true)
        debug.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        debug.select(LauncherSurface.PRIMARY, 1)
        assertEquals(2, debug.settingsActionCount)
        assertEquals(1, debug.selection(LauncherSurface.PRIMARY))
    }
}

private fun activeSecondaryState(diagnosticsAvailable: Boolean = false): LauncherState =
    LauncherState(diagnosticsAvailable).apply {
    updateDisplays(4)
    updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
}

private val testUser: UserHandle by lazy {
    unsafe.allocateInstance(UserHandle::class.java) as UserHandle
}

private val unsafe: Unsafe by lazy {
    Unsafe::class.java.getDeclaredField("theUnsafe")
        .apply { isAccessible = true }
        .get(null) as Unsafe
}

private fun testApp(name: String) = LauncherApp(
    label = name,
    component = unsafe.allocateInstance(ComponentName::class.java) as ComponentName,
    user = testUser,
    componentKey = "test.pkg.$name/test.$name"
)

private fun LauncherState.updateDisplays(
    displayId: Int?,
    powerState: SecondaryDisplayPowerState =
        if (displayId == null) SecondaryDisplayPowerState.UNAVAILABLE else SecondaryDisplayPowerState.ON
) {
    consumeSecondarySummary(
        secondaryTopology.copy(
            candidateDisplayId = displayId,
            candidatePowerState = if (displayId == null) SecondaryDisplayPowerState.UNAVAILABLE else powerState
        )
    )
}

private fun LauncherState.updateSecondaryActivity(present: Boolean, role: SecondaryActivityRole? = null) {
    consumeSecondarySummary(
        secondaryTopology.copy(
            activityPresent = present,
            preferredActivityRole = if (present) role else null,
            preferredHostDisplayId = if (present) secondaryDisplayId else null,
            preferredHostLifecycle = if (present) SecondaryHostLifecycle.CREATED else null
        )
    )
}
