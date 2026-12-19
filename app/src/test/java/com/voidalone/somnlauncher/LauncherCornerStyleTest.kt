package com.voidalone.somnlauncher

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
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

class LauncherCornerStyleTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun cornerStyleCyclesAndPersistsIndependentlyPerDisplay() = runBlocking {
        val file = temporaryFolder.root.resolve("appearance.preferences_pb")
        val primary = LauncherSurface.PRIMARY
        val secondary = LauncherSurface.SECONDARY
        val firstJob = Job()
        try {
            val preferences = AppearancePreferences(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + firstJob)) { file }
            )
            assertEquals(LauncherCornerStyles(), preferences.cornerStyles.first())

            preferences.cycleTheme(primary)
            preferences.cycleCornerStyle(primary)
            assertEquals(
                LauncherCornerStyles(primary = LauncherCornerStyle.SQUARE),
                preferences.cornerStyles.first()
            )
            preferences.cycleCornerStyle(primary)
            preferences.cycleCornerStyle(secondary)
            assertEquals(
                LauncherCornerStyles(LauncherCornerStyle.ROUNDED, LauncherCornerStyle.SQUARE),
                preferences.cornerStyles.first()
            )
            preferences.cycleCornerStyle(primary)
        } finally {
            firstJob.cancelAndJoin()
        }

        val secondJob = Job()
        try {
            val preferences = AppearancePreferences(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + secondJob)) { file }
            )
            assertEquals(LauncherCornerStyles(secondary = LauncherCornerStyle.SQUARE), preferences.cornerStyles.first())
            assertEquals(LauncherThemes(primary = LauncherTheme.SOFT), preferences.themes.first())
        } finally {
            secondJob.cancelAndJoin()
        }
    }

    @Test
    fun missingOrUnknownCornerStyleFallsBackToPreset() {
        assertEquals(LauncherCornerStyle.PRESET, LauncherCornerStyle.fromStableId(null))
        assertEquals(LauncherCornerStyle.PRESET, LauncherCornerStyle.fromStableId("unknown"))
    }

    @Test
    fun presetKeepsOriginalShapesAndOverridesOnlyChangeShapeTokens() {
        val terminal = LauncherTheme.TERMINAL.appearance()
        assertEquals(RectangleShape, terminal.panelShape)
        assertEquals(RectangleShape, terminal.itemShape)
        assertEquals(RoundedCornerShape(8.dp), terminal.navigatorTabShape)

        val soft = LauncherTheme.SOFT.appearance()
        assertEquals(RoundedCornerShape(12.dp), soft.panelShape)
        assertEquals(RoundedCornerShape(7.dp), soft.itemShape)
        assertEquals(RoundedCornerShape(9.dp), soft.navigatorTabShape)

        for (theme in LauncherTheme.entries) {
            val preset = theme.appearance()
            assertEquals(preset, theme.appearance(LauncherCornerStyle.PRESET))
            assertEquals(
                preset.copy(
                    panelShape = RectangleShape,
                    itemShape = RectangleShape,
                    navigatorTabShape = RectangleShape
                ),
                theme.appearance(LauncherCornerStyle.SQUARE)
            )
            assertEquals(
                preset.copy(
                    panelShape = soft.panelShape,
                    itemShape = soft.itemShape,
                    navigatorTabShape = soft.navigatorTabShape
                ),
                theme.appearance(LauncherCornerStyle.ROUNDED)
            )
        }
    }
}
