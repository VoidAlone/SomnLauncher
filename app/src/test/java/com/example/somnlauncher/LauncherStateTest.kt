package com.example.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherStateTest {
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
    fun idleOrLosingSecondaryReturnsFocusToPrimary() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)

        state.updateSecondaryBehavior(SecondaryBehavior.IDLE)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        state.activate(LauncherSurface.SECONDARY)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)

        state.updateSecondaryBehavior(SecondaryBehavior.ACTIVE)
        state.activate(LauncherSurface.SECONDARY)
        state.updateDisplays(null)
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
    fun yCannotFocusSecondaryWhileIdle() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.updateSecondaryBehavior(SecondaryBehavior.IDLE)

        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)

        state.toggleSecondaryBehavior()
        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
    }

    @Test
    fun pageLocalSelectionSurvivesPageChanges() {
        val state = LauncherState()
        state.select(LauncherSurface.PRIMARY, 1)
        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 2)
        state.setPage(LauncherSurface.PRIMARY, PageId.HOME)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        assertEquals(2, state.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun primaryAndSecondaryPageStateRemainIndependent() {
        val state = LauncherState()

        state.setPage(LauncherSurface.PRIMARY, PageId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 2)
        state.setPage(LauncherSurface.SECONDARY, PageId.HOME)
        state.select(LauncherSurface.SECONDARY, 1)

        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.PRIMARY))
        assertEquals(2, state.selection(LauncherSurface.PRIMARY))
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
        val state = LauncherState()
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
    fun backDoesNotTransferLogicalFocus() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)

        state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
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
        assertEquals(PageId.HOME, state.page(LauncherSurface.PRIMARY))
        assertEquals(PageId.APPLICATIONS, state.page(LauncherSurface.SECONDARY))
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
    fun requestedActiveBecomesEffectivelyIdleWhileDisplayIsOff() {
        val state = LauncherState()
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setPage(LauncherSurface.SECONDARY, PageId.SETTINGS)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        assertEquals(SecondaryBehavior.ACTIVE, state.requestedSecondaryBehavior)
        assertEquals(SecondaryBehavior.IDLE, state.effectiveSecondaryBehavior)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(PageId.SETTINGS, state.page(LauncherSurface.SECONDARY))
        assertFalse(state.secondaryDisplayUsable)
        assertFalse(state.secondaryLaunchEligible)
    }

    @Test
    fun displayReturningOnRestoresRequestedActiveWithoutStealingFocus() {
        val state = LauncherState()
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        state.updateDisplays(4, SecondaryDisplayPowerState.ON)

        assertEquals(SecondaryBehavior.ACTIVE, state.requestedSecondaryBehavior)
        assertEquals(SecondaryBehavior.ACTIVE, state.effectiveSecondaryBehavior)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertTrue(state.secondaryLaunchEligible)
    }

    @Test
    fun requestedIdleRemainsIdleAcrossDisplayPowerCycle() {
        val state = LauncherState()
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.updateSecondaryBehavior(SecondaryBehavior.IDLE)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        state.toggleSecondaryBehavior()
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)

        assertEquals(SecondaryBehavior.IDLE, state.requestedSecondaryBehavior)
        assertEquals(SecondaryBehavior.IDLE, state.effectiveSecondaryBehavior)
        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertFalse(state.secondaryLaunchEligible)
    }

    @Test
    fun thorModeOverrideTransitionsPreserveRequestAndDoNotRestoreFocus() {
        val state = LauncherState()
        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 0))
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 1))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(SecondaryBehavior.ACTIVE, state.requestedSecondaryBehavior)
        assertEquals(SecondaryBehavior.IDLE, state.effectiveSecondaryBehavior)

        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 2))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(SecondaryBehavior.ACTIVE, state.effectiveSecondaryBehavior)
    }
}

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
