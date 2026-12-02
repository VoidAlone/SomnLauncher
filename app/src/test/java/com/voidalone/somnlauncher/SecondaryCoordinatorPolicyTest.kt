package com.voidalone.somnlauncher

import android.view.Display
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecondaryCoordinatorPolicyTest {
    @Test
    fun overlappingRecreationKeepsReplacementAfterOldUnregisters() {
        val registry = SecondaryHostRegistry()
        val old = Any()
        val replacement = Any()
        registry.updateTopology(4, SecondaryDisplayPowerState.ON)

        registry.registerActivity(old, SecondaryActivityRole.EXPLICIT_WORKSPACE, 4)
        registry.registerActivity(replacement, SecondaryActivityRole.EXPLICIT_WORKSPACE, 4)
        registry.unregister(old)

        assertTrue(registry.summary().activityPresent)
        assertEquals(SecondaryActivityRole.EXPLICIT_WORKSPACE, registry.summary().preferredActivityRole)
    }

    @Test
    fun nativePrecedenceRetiresEverySameDisplayExplicitHost() {
        val registry = SecondaryHostRegistry()
        val first = Any()
        val second = Any()
        val otherDisplay = Any()
        registry.registerActivity(first, SecondaryActivityRole.EXPLICIT_WORKSPACE, 4)
        registry.registerActivity(second, SecondaryActivityRole.EXPLICIT_WORKSPACE, 4)
        registry.registerActivity(otherDisplay, SecondaryActivityRole.EXPLICIT_WORKSPACE, 9)

        val result = registry.registerActivity(Any(), SecondaryActivityRole.NATIVE_SECONDARY_HOME, 4)

        assertTrue(result.accepted)
        assertEquals(setOf(first, second), result.tokensToRetire.toSet())
        assertFalse(result.tokensToRetire.contains(otherDisplay))
    }

    @Test
    fun staleUnregisterCannotClearReplacementNativeHost() {
        val registry = SecondaryHostRegistry()
        val old = Any()
        val replacement = Any()
        registry.updateTopology(4, SecondaryDisplayPowerState.ON)
        registry.registerActivity(old, SecondaryActivityRole.NATIVE_SECONDARY_HOME, 4)
        registry.registerActivity(replacement, SecondaryActivityRole.NATIVE_SECONDARY_HOME, 4)

        registry.unregister(old)

        assertTrue(registry.summary().activityPresent)
        assertEquals(SecondaryActivityRole.NATIVE_SECONDARY_HOME, registry.summary().preferredActivityRole)
        assertFalse(registry.summary().restorationPending)
    }

    @Test
    fun staleHostOnOldDisplayDoesNotRewriteCandidateRouting() {
        val registry = SecondaryHostRegistry()
        registry.updateTopology(4, SecondaryDisplayPowerState.ON)
        registry.registerActivity(Any(), SecondaryActivityRole.EXPLICIT_WORKSPACE, 4)

        val replaced = registry.updateTopology(9, SecondaryDisplayPowerState.ON)

        assertEquals(9, replaced.candidateDisplayId)
        assertFalse(replaced.activityPresent)
        assertEquals(null, replaced.preferredHostDisplayId)
    }

    @Test
    fun nativeDestructionMarksDeferredRestorationWithoutLaunchAction() {
        val registry = SecondaryHostRegistry()
        val native = Any()
        registry.updateTopology(4, SecondaryDisplayPowerState.ON)
        registry.registerActivity(native, SecondaryActivityRole.NATIVE_SECONDARY_HOME, 4)

        registry.unregister(native)

        assertTrue(registry.summary().restorationPending)
        assertFalse(registry.summary().activityPresent)
    }

    @Test
    fun genericAndThorOffToOnUseSameSafeRestorationPolicy() {
        val genericOff = classifySecondaryDisplayPower(true, Display.STATE_OFF)
        val genericOn = classifySecondaryDisplayPower(true, Display.STATE_ON)
        val thorOff = applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 1)
        val thorOn = applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 2)

        assertTrue(shouldRestoreSecondaryOnPowerTransition(genericOff, genericOn, SecondaryBehavior.ACTIVE, true, true, false))
        assertTrue(shouldRestoreSecondaryOnPowerTransition(thorOff, thorOn, SecondaryBehavior.ACTIVE, true, true, false))
        assertFalse(shouldRestoreSecondaryOnPowerTransition(thorOff, thorOn, SecondaryBehavior.ACTIVE, true, false, false))
        assertFalse(shouldRestoreSecondaryOnPowerTransition(thorOff, thorOn, SecondaryBehavior.IDLE, true, true, false))
        assertFalse(shouldRestoreSecondaryOnPowerTransition(thorOff, thorOn, SecondaryBehavior.ACTIVE, true, true, true))
    }

    @Test
    fun oldPresentationCallbackCannotClearReplacement() {
        val old = Any()
        val replacement = Any()

        assertFalse(shouldClearPresentation(replacement, old))
        assertTrue(shouldClearPresentation(replacement, replacement))
    }

    @Test
    fun primaryRoleRecomputesFromLatestIntentAndDefaultStatus() {
        assertEquals(LauncherHostRole.PRIMARY_HOME, decidePrimaryHostRole(true, false))
        assertEquals(LauncherHostRole.PRIMARY_HOME, decidePrimaryHostRole(false, true))
        assertEquals(LauncherHostRole.PRIMARY_APP_FALLBACK, decidePrimaryHostRole(false, false))
    }
}
