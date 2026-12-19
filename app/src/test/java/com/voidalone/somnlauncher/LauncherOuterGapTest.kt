package com.voidalone.somnlauncher

import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LauncherOuterGapTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun firstStepUsesDisplayThemeAndOverridesPersistIndependently() = runBlocking {
        val file = temporaryFolder.root.resolve("appearance.preferences_pb")
        val primary = LauncherSurface.PRIMARY
        val secondary = LauncherSurface.SECONDARY
        val firstJob = Job()
        try {
            val preferences = AppearancePreferences(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + firstJob)) { file }
            )
            assertEquals(LauncherOuterGaps(), preferences.outerGaps.first())
            preferences.cycleTheme(primary)
            preferences.adjustOuterGap(primary, OuterGapAdjustment.DECREASE)
            preferences.adjustOuterGap(secondary, OuterGapAdjustment.INCREASE)
            assertEquals(LauncherOuterGaps(2, 14), preferences.outerGaps.first())
            preferences.adjustOuterGap(primary, OuterGapAdjustment.DECREASE)
            preferences.cycleTheme(primary)
            assertEquals(LauncherOuterGaps(0, 14), preferences.outerGaps.first())
            preferences.adjustOuterGap(secondary, OuterGapAdjustment.RESET)
        } finally {
            firstJob.cancelAndJoin()
        }

        val secondJob = Job()
        try {
            val preferences = AppearancePreferences(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + secondJob)) { file }
            )
            assertEquals(LauncherOuterGaps(primary = 0), preferences.outerGaps.first())
        } finally {
            secondJob.cancelAndJoin()
        }
    }

    @Test
    fun stepsClampAtBoundsAndResetDoesNotSelectANumericValue() {
        val decrease = OuterGapAdjustment.DECREASE
        val increase = OuterGapAdjustment.INCREASE
        assertEquals(0, decrease.apply(0, 12))
        assertEquals(2, increase.apply(0, 12))
        assertEquals(16, increase.apply(16, 4))
        assertEquals(14, decrease.apply(16, 4))
        assertEquals(null, OuterGapAdjustment.RESET.apply(12, 12))
    }

    @Test
    fun viewportUsesEffectiveInsetRatherThanThemeOrRawOverride() {
        val state = LauncherState()
        val primary = LauncherSurface.PRIMARY
        val secondary = LauncherSurface.SECONDARY
        val terminal = state.applicationsViewportMeasurementIdentity(primary)
        assertEquals(12.dp, terminal.shellInset)
        state.updateLauncherOuterGaps(LauncherOuterGaps(primary = 12))
        state.updateLauncherThemes(LauncherThemes(primary = LauncherTheme.SOFT))
        assertEquals(terminal, state.applicationsViewportMeasurementIdentity(primary))
        state.updateLauncherOuterGaps(LauncherOuterGaps(primary = 0))
        assertEquals(0.dp, state.applicationsViewportMeasurementIdentity(primary).shellInset)
        assertEquals(12.dp, state.applicationsViewportMeasurementIdentity(secondary).shellInset)
        state.updateLauncherOuterGaps(LauncherOuterGaps())
        assertEquals(4.dp, state.applicationsViewportMeasurementIdentity(primary).shellInset)
    }
}
