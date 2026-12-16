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
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)

        state.touchSelectSetting(LauncherSurface.PRIMARY, 1)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun activeSecondaryTouchChangesSpaceAndTakesLogicalFocus() {
        val state = activeSecondaryState()

        state.touchSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)

        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
    }

    @Test
    fun secondaryTouchWhileOffUnavailableOrMissingSurfaceCannotAct() {
        val off = activeSecondaryState(diagnosticsAvailable = true)
        off.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        off.select(LauncherSurface.SECONDARY, 1)
        val offSelection = off.selection(LauncherSurface.SECONDARY)
        off.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        assertFalse(off.touchSelectSetting(LauncherSurface.SECONDARY, 2))
        assertEquals(LauncherSurface.PRIMARY, off.logicalFocus)
        assertEquals(offSelection, off.selection(LauncherSurface.SECONDARY))
        assertFalse(off.touchActivate(LauncherSurface.SECONDARY))

        val unavailable = activeSecondaryState()
        val unavailableSpace = unavailable.space(LauncherSurface.SECONDARY)
        unavailable.updateDisplays(null)
        assertFalse(unavailable.touchSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS))
        assertEquals(unavailableSpace, unavailable.space(LauncherSurface.SECONDARY))

        val missingSurface = LauncherState().apply { updateDisplays(4) }
        assertFalse(missingSurface.touchSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS))
        assertEquals(LauncherSurface.PRIMARY, missingSurface.logicalFocus)
    }

    @Test
    fun controllerNavigationContinuesFromTouchedSurfaceSelection() {
        val state = activeSecondaryState(diagnosticsAvailable = true)
        state.touchSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.touchSelectSetting(LauncherSurface.SECONDARY, 0)

        state.navigate(LauncherCommand.DOWN)

        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
    }

    @Test
    fun knownCatalogRemainsUsableThroughRefreshFailure() {
        val state = LauncherState()
        val apps = listOf(testApp("A"), testApp("B"))
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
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
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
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
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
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
    fun defaultSpaceOrdersAnchorsAndMovementAreIndependentAndClamped() {
        val state = LauncherState()

        assertEquals(
            listOf(SpaceId.AMBIENT, SpaceId.APPLICATIONS, SpaceId.SETTINGS),
            state.spaceConfiguration(LauncherSurface.PRIMARY).order
        )
        assertEquals(SpaceId.AMBIENT, state.spaceConfiguration(LauncherSurface.PRIMARY).anchor)
        assertEquals(
            listOf(SpaceId.APPLICATIONS, SpaceId.AMBIENT, SpaceId.SETTINGS),
            state.spaceConfiguration(LauncherSurface.SECONDARY).order
        )
        assertEquals(SpaceId.APPLICATIONS, state.spaceConfiguration(LauncherSurface.SECONDARY).anchor)
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))

        state.changeSpace(LauncherSurface.PRIMARY, -1)
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.PRIMARY))
        state.changeSpace(LauncherSurface.PRIMARY, 1)
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))

        state.changeSpace(LauncherSurface.SECONDARY, 1)
        state.changeSpace(LauncherSurface.SECONDARY, 1)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
    }

    @Test
    fun customOrdersAnchorsAndDirectNavigationRemainSurfaceLocal() {
        val state = LauncherState(
            primaryConfigurationInput = SpaceConfigurationInput(
                listOf("settings", "applications"),
                "settings"
            ),
            secondaryConfigurationInput = SpaceConfigurationInput(
                listOf("ambient", "settings"),
                "ambient"
            )
        )

        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.SECONDARY))
        state.changeSpace(LauncherSurface.PRIMARY, 1)
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.SECONDARY))
        assertFalse(state.setSpace(LauncherSurface.PRIMARY, SpaceId.AMBIENT))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.PRIMARY))
    }

    @Test
    fun omittedApplicationsIsRemovedFromSettingsActions() {
        val state = LauncherState(
            diagnosticsAvailable = true,
            primaryConfigurationInput = SpaceConfigurationInput(
                orderedSpaceIds = listOf("ambient", "settings"),
                anchorSpaceId = "ambient"
            )
        )

        assertFalse(
            SomnSettingsAction.OPEN_APPLICATIONS in
                state.settingsActions(LauncherSurface.PRIMARY)
        )
    }

    @Test
    fun malformedStableIdConfigurationIsRepairedDeterministically() {
        assertEquals(
            SpaceConfiguration(
                order = listOf(SpaceId.SETTINGS, SpaceId.APPLICATIONS),
                anchor = SpaceId.SETTINGS
            ),
            normalizeSpaceConfiguration(
                SpaceConfigurationInput(
                    orderedSpaceIds = listOf("unknown", "settings", "settings", "applications"),
                    anchorSpaceId = "ambient"
                )
            )
        )
        assertEquals(
            SpaceConfiguration(
                order = listOf(SpaceId.AMBIENT, SpaceId.APPLICATIONS, SpaceId.SETTINGS),
                anchor = SpaceId.AMBIENT
            ),
            normalizeSpaceConfiguration(
                SpaceConfigurationInput(emptyList(), anchorSpaceId = "missing")
            )
        )
        assertEquals(
            SpaceConfiguration(
                order = listOf(SpaceId.APPLICATIONS, SpaceId.SETTINGS),
                anchor = SpaceId.APPLICATIONS
            ),
            normalizeSpaceConfiguration(
                SpaceConfigurationInput(
                    orderedSpaceIds = listOf("applications", "settings"),
                    anchorSpaceId = null
                )
            )
        )
    }

    @Test
    fun homeTargetsOnlyReceivingSurfaceAndRepeatedHomeIsIdempotent() {
        val state = activeSecondaryState(diagnosticsAvailable = true)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 2)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.SECONDARY, 1)

        state.handleHome(LauncherSurface.SECONDARY)

        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(2, state.surfaceState(LauncherSurface.PRIMARY).settingsSelection)
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals(1, state.surfaceState(LauncherSurface.SECONDARY).settingsSelection)
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)

        val secondaryBeforeRepeat = state.surfaceState(LauncherSurface.SECONDARY)
        state.handleHome(LauncherSurface.SECONDARY)
        assertEquals(secondaryBeforeRepeat, state.surfaceState(LauncherSurface.SECONDARY))

        state.handleHome(LauncherSurface.PRIMARY)
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun rejectedSecondaryHomeDoesNotMutateHiddenSpaceStateOrFocus() {
        val off = activeSecondaryState()
        off.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        off.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        off.handleHome(LauncherSurface.SECONDARY)

        assertEquals(LauncherSurface.PRIMARY, off.logicalFocus)
        assertEquals(SpaceId.SETTINGS, off.space(LauncherSurface.SECONDARY))
        assertEquals("Secondary display is off", off.status)

        val unavailable = activeSecondaryState()
        unavailable.setSpace(LauncherSurface.SECONDARY, SpaceId.AMBIENT)
        unavailable.updateDisplays(null)

        unavailable.handleHome(LauncherSurface.SECONDARY)

        assertEquals(LauncherSurface.PRIMARY, unavailable.logicalFocus)
        assertEquals(SpaceId.AMBIENT, unavailable.space(LauncherSurface.SECONDARY))
        assertEquals("No secondary display is available", unavailable.status)
    }

    @Test
    fun repeatedIdenticalStatusEventsStillAdvanceTransientRevision() {
        val state = LauncherState()

        state.updateStatus("Same message")
        val firstRevision = state.statusRevision
        val firstExpiry = state.statusExpiresAtNanos
        state.updateStatus("Same message")

        assertEquals("Same message", state.status)
        assertEquals(firstRevision + 1, state.statusRevision)
        assertTrue(state.statusExpiresAtNanos >= firstExpiry)
        assertEquals(
            TRANSIENT_STATUS_DURATION_MILLIS,
            remainingStatusMillis(
                expiresAtNanos = nextStatusExpiryNanos(nowNanos = 1_000L),
                nowNanos = 1_000L
            )
        )
        assertEquals(0L, remainingStatusMillis(expiresAtNanos = 500L, nowNanos = 1_000L))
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
    fun interactiveSpaceLocalSelectionSurvivesSpaceChanges() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.showApps(listOf(testApp("A"), testApp("B")))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun primaryAndSecondarySpaceStateRemainIndependent() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.showApps(listOf(testApp("A"), testApp("B")))

        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.select(LauncherSurface.SECONDARY, 1)

        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
    }

    @Test
    fun ambientHasNoHiddenSelectionForDirectionalInput() {
        val state = LauncherState()

        state.select(LauncherSurface.PRIMARY, 1)
        state.navigate(LauncherCommand.DOWN, LauncherSurface.PRIMARY)

        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.PRIMARY))
        assertEquals(0, state.selection(LauncherSurface.PRIMARY))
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
    fun backAtTopLevelSpaceIsLocalAndConsumed() {
        val state = activeSecondaryState()
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.APPLICATIONS)

        assertEquals(
            BackOutcome.CONSUMED_AT_ROOT,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.SECONDARY,
                LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
            ).outcome
        )
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
    }

    @Test
    fun launcherRootsConsumeBackButOrdinaryPrimaryAppMayExit() {
        val state = LauncherState()
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.AMBIENT)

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
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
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
    fun semanticBackReceivedByPrimaryTargetsLogicalSecondaryWithoutChangingSpaces() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.APPLICATIONS)
        state.activate(LauncherSurface.SECONDARY)

        val result = state.handleBack(
            BackOrigin.SEMANTIC_INPUT,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.SECONDARY, result.targetSurface)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertFalse(result.finishReceiver)
    }

    @Test
    fun semanticBackReceivedBySecondaryTargetsLogicalPrimaryWithoutChangingSpaces() {
        val state = LauncherState()
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.APPLICATIONS)

        val result = state.handleBack(
            BackOrigin.SEMANTIC_INPUT,
            LauncherSurface.SECONDARY,
            LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
        )

        assertEquals(LauncherSurface.PRIMARY, result.targetSurface)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertFalse(result.finishReceiver)
    }

    @Test
    fun systemBackTargetsReceiverDespiteOppositeLogicalFocus() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.APPLICATIONS)
        state.activate(LauncherSurface.SECONDARY)

        val result = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.PRIMARY, result.targetSurface)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
    }

    @Test
    fun androidSystemBackCannotFocusIneligibleSecondaryReceiver() {
        val state = activeSecondaryState()
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        val result = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.SECONDARY,
            LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
        )

        assertEquals(LauncherSurface.SECONDARY, result.targetSurface)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun remoteSemanticRootBackCannotExitPrimaryFallbackReceiver() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.AMBIENT)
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
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.SECONDARY, 1)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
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
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.SECONDARY, 1)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(null)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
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
        release.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        release.select(LauncherSurface.PRIMARY, 1)
        assertEquals(8, release.settingsActions(LauncherSurface.PRIMARY).size)
        assertEquals(1, release.selection(LauncherSurface.PRIMARY))

        val debug = LauncherState(diagnosticsAvailable = true)
        debug.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        debug.select(LauncherSurface.PRIMARY, 1)
        assertEquals(9, debug.settingsActions(LauncherSurface.PRIMARY).size)
        assertEquals(1, debug.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun applicationQueriesAndSelectionsAreIndependentPerSurface() {
        val state = activeSecondaryState()
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.showApps(listOf(alpha, beta))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)

        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "alpha")
        state.updateApplicationsQuery(LauncherSurface.SECONDARY, "beta")

        assertEquals(listOf(alpha), state.projectedApps(LauncherSurface.PRIMARY))
        assertEquals(listOf(beta), state.projectedApps(LauncherSurface.SECONDARY))
        assertEquals(alpha.componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(beta.componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)
    }

    @Test
    fun applicationsControllerMovesBetweenSearchAndProjectedList() {
        val state = LauncherState()
        val apps = listOf(testApp("Alpha"), testApp("Beta"), testApp("Gamma"))
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "a")

        state.navigate(LauncherCommand.UP, LauncherSurface.PRIMARY)
        assertEquals(
            ApplicationsInteractionTarget.SEARCH,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )
        assertEquals(null, state.applicationsState(LauncherSurface.PRIMARY).pendingImeRequestRevision)

        state.navigate(LauncherCommand.DOWN, LauncherSurface.PRIMARY)
        assertEquals(
            ApplicationsInteractionTarget.LIST,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )
        state.navigate(LauncherCommand.DOWN, LauncherSurface.PRIMARY)
        assertEquals(apps[1].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        state.navigate(LauncherCommand.UP, LauncherSurface.PRIMARY)
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
    }

    @Test
    fun applicationHomeNormalizesOnlyTargetLandingEvenWhenMovingThere() {
        val state = activeSecondaryState()
        state.showApps(listOf(testApp("Alpha"), testApp("Beta")))
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.updateApplicationsQuery(LauncherSurface.SECONDARY, "beta")
        state.touchSearch(LauncherSurface.SECONDARY)
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "alpha")

        state.handleHome(LauncherSurface.SECONDARY)

        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals("", state.applicationsState(LauncherSurface.SECONDARY).query)
        assertEquals(
            ApplicationsInteractionTarget.LIST,
            state.applicationsState(LauncherSurface.SECONDARY).interactionTarget
        )
        assertEquals(null, state.applicationsState(LauncherSurface.SECONDARY).pendingImeRequestRevision)
        assertEquals("alpha", state.applicationsState(LauncherSurface.PRIMARY).query)
    }

    @Test
    fun applicationsBackUnwindsSearchThenQueryBeforeFallbackCanExit() {
        val state = LauncherState(
            primaryConfigurationInput = SpaceConfigurationInput(
                orderedSpaceIds = listOf("applications"),
                anchorSpaceId = "applications"
            )
        )
        state.showApps(listOf(testApp("Alpha"), testApp("Beta")))
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "beta")
        state.touchSearch(LauncherSurface.PRIMARY)

        val searchBack = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_APP_FALLBACK
        )
        assertEquals(BackOutcome.LOCAL_UNWIND, searchBack.outcome)
        assertEquals("beta", state.applicationsState(LauncherSurface.PRIMARY).query)
        assertEquals(
            ApplicationsInteractionTarget.LIST,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )

        val queryBack = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_APP_FALLBACK
        )
        assertEquals(BackOutcome.LOCAL_UNWIND, queryBack.outcome)
        assertEquals("", state.applicationsState(LauncherSurface.PRIMARY).query)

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
    fun touchUsesStableIdentityAndRejectsIneligibleSecondaryWithoutMutation() {
        val state = activeSecondaryState()
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.showApps(listOf(alpha, beta))

        assertTrue(state.touchSelect(LauncherSurface.SECONDARY, beta.componentKey))
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertEquals(beta.componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        val before = state.applicationsState(LauncherSurface.SECONDARY)
        assertFalse(state.touchSelect(LauncherSurface.SECONDARY, alpha.componentKey))
        assertFalse(state.touchSearch(LauncherSurface.SECONDARY))
        assertEquals(before, state.applicationsState(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun confirmInSearchRequestsImeWithoutHostEffect() {
        val state = LauncherState()
        state.showApps(listOf(testApp("Alpha")))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.navigate(LauncherCommand.UP, LauncherSurface.PRIMARY)
        val before = state.applicationsState(LauncherSurface.PRIMARY).imeRequestRevision

        assertEquals(
            ApplicationsConfirmResult.IME_REQUESTED,
            state.confirmApplications(LauncherSurface.PRIMARY)
        )
        assertEquals(
            before + 1,
            state.applicationsState(LauncherSurface.PRIMARY).imeRequestRevision
        )
    }

    @Test
    fun shoulderNavigationPreservesQueryButCannotReplayImeRequest() {
        val state = LauncherState()
        state.showApps(listOf(testApp("Alpha"), testApp("Beta")))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "beta")
        state.touchSearch(LauncherSurface.PRIMARY)
        assertTrue(state.applicationsState(LauncherSurface.PRIMARY).pendingImeRequestRevision != null)

        state.navigate(LauncherCommand.PREVIOUS_SPACE, LauncherSurface.PRIMARY)
        state.navigate(LauncherCommand.NEXT_SPACE, LauncherSurface.PRIMARY)

        assertEquals("beta", state.applicationsState(LauncherSurface.PRIMARY).query)
        assertEquals(
            ApplicationsInteractionTarget.SEARCH,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )
        assertEquals(null, state.applicationsState(LauncherSurface.PRIMARY).pendingImeRequestRevision)
    }

    @Test
    fun logicalFocusJumpUsesIndependentSurfaceViewportCapacities() {
        val state = activeSecondaryState()
        val apps = List(12) { testApp("App$it") }
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        val registry = ApplicationsViewportRegistry()
        val primaryOwner = registry.registerOwner(LauncherSurface.PRIMARY)
        val secondaryOwner = registry.registerOwner(LauncherSurface.SECONDARY)
        val identity = ApplicationsProjectionIdentity.of(apps.map(LauncherApp::componentKey))
        registry.activate(LauncherSurface.PRIMARY, primaryOwner)
        registry.activate(LauncherSurface.SECONDARY, secondaryOwner)
        registry.publish(
            LauncherSurface.PRIMARY,
            primaryOwner,
            stateViewport(identity, fullyVisibleRows = 2)
        )
        registry.publish(
            LauncherSurface.SECONDARY,
            secondaryOwner,
            stateViewport(identity, fullyVisibleRows = 5)
        )

        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[3].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)

        assertTrue(state.activate(LauncherSurface.SECONDARY))
        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[3].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(apps[7].componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)
    }

    @Test
    fun validIdlePublicationSurvivesSameOwnerActivationAndIsConsumedByJump() {
        val state = LauncherState()
        val apps = List(6) { testApp("App$it") }
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        val identity = ApplicationsProjectionIdentity.of(apps.map(LauncherApp::componentKey))
        val generation = ApplicationsViewportGeneration.next()
        val registry = ApplicationsViewportRegistry()
        val owner = registry.registerOwner(LauncherSurface.PRIMARY)
        val viewport = stateViewport(identity, 3, generation)

        registry.activate(LauncherSurface.PRIMARY, owner)
        registry.activate(LauncherSurface.PRIMARY, owner, generation)
        registry.publish(LauncherSurface.PRIMARY, owner, viewport, generation)
        registry.activate(LauncherSurface.PRIMARY, owner)

        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[4].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(null, registry.current(LauncherSurface.PRIMARY, identity))
        val request = state.applicationsState(LauncherSurface.PRIMARY).navigationRequest

        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(request, state.applicationsState(LauncherSurface.PRIMARY).navigationRequest)

        registry.publish(
            LauncherSurface.PRIMARY,
            owner,
            viewport.copy(visibleRows = viewport.visibleRows.map { row ->
                row.copy(componentKey = identity.componentKeys[row.index + 3], index = row.index + 3)
            }),
            generation
        )
        navigateFromLogicalFocus(state, LauncherCommand.LEFT, registry)
        assertEquals(apps[1].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
    }

    @Test
    fun applicationsJumpHasNoFallbackAndSearchOrNoResultsAreNoOps() {
        val state = LauncherState()
        val apps = listOf(testApp("Alpha"), testApp("Beta"), testApp("Gamma"))
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)

        state.navigate(LauncherCommand.RIGHT, LauncherSurface.PRIMARY)
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)

        val identity = ApplicationsProjectionIdentity.of(apps.map(LauncherApp::componentKey))
        val viewport = stateViewport(identity, fullyVisibleRows = 2)
        state.navigate(LauncherCommand.UP, LauncherSurface.PRIMARY)
        state.navigate(LauncherCommand.RIGHT, LauncherSurface.PRIMARY, viewport)
        assertEquals(
            ApplicationsInteractionTarget.SEARCH,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)

        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "missing")
        state.navigate(LauncherCommand.DOWN, LauncherSurface.PRIMARY)
        state.navigate(LauncherCommand.RIGHT, LauncherSurface.PRIMARY, viewport)
        assertEquals(null, state.selectedApp(LauncherSurface.PRIMARY))
    }

    @Test
    fun applicationsJumpResolvesFilteredTargetByStableIdentity() {
        val state = LauncherState()
        val apps = listOf(
            testApp("Alpha"),
            testApp("Beta"),
            testApp("Betamax"),
            testApp("Gamma")
        )
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "beta")
        val filtered = state.projectedApps(LauncherSurface.PRIMARY)
        val identity = ApplicationsProjectionIdentity.of(filtered.map(LauncherApp::componentKey))

        state.navigate(
            LauncherCommand.RIGHT,
            LauncherSurface.PRIMARY,
            stateViewport(identity, fullyVisibleRows = 1)
        )

        assertEquals(apps[2].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
    }

    @Test
    fun secondaryTopologyRevisionFencesOffOnEvenWhenFinalTopologyMatches() {
        val state = LauncherState()

        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        val beforeOff = state.secondaryTopologyRevision
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)

        assertEquals(beforeOff + 2, state.secondaryTopologyRevision)
        assertEquals(SecondaryDisplayPowerState.ON, state.secondaryDisplayPowerState)

        state.updateSecondaryActivity(
            present = true,
            role = SecondaryActivityRole.NATIVE_SECONDARY_HOME
        )
        assertEquals(beforeOff + 2, state.secondaryTopologyRevision)
    }
}

private fun stateViewport(
    identity: ApplicationsProjectionIdentity,
    fullyVisibleRows: Int,
    generation: ApplicationsViewportGeneration = ApplicationsViewportGeneration.INITIAL
): ApplicationsViewportObservation =
    checkNotNull(
        applicationsViewportObservation(
            expectedProjection = identity,
            viewportStartOffset = 0,
            viewportEndOffset = fullyVisibleRows * 10,
            totalItemsCount = identity.size,
            visibleRows = List(fullyVisibleRows.coerceAtMost(identity.size)) { index ->
                ApplicationsVisibleRow(identity.componentKeys[index], index, index * 10, 10)
            },
            isScrollInProgress = false,
            generation = generation
        )
    )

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
    componentKey = "test.pkg.$name/test.$name",
    packageName = "test.pkg.$name"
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
