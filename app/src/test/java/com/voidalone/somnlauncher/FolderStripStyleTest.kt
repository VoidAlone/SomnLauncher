package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderStripStyleTest {
    @Test
    fun cyclesThroughThreeIconStylesAndPreservesExistingDefault() {
        val labels = FolderStripStyle.LABELS
        val adaptive = FolderStripStyle.ADAPTIVE_DOTS
        val semantic = FolderStripStyle.SEMANTIC_DOTS
        val tabs = FolderStripStyle.COMPACT_TABS
        assertEquals(adaptive, labels.next())
        assertEquals(semantic, adaptive.next())
        assertEquals(tabs, semantic.next())
        assertEquals(labels, tabs.next())
        assertEquals(labels, FolderStripStyle.fromStableId(null))
        assertEquals(labels, FolderStripStyle.fromStableId("unknown"))
        for (style in FolderStripStyle.entries) {
            assertEquals(style, FolderStripStyle.fromStableId(style.stableId))
        }
    }

    @Test
    fun usesBuiltInIconsAndFallsBackForCustomNames() {
        assertEquals(R.drawable.ic_folder_strip_all, folderStripIcon(null))
        assertEquals(R.drawable.ic_folder_strip_games, folderStripIcon("  GAMES "))
        assertEquals(R.drawable.ic_folder_strip_games, folderStripIcon("Emulators"))
        assertEquals(R.drawable.ic_folder_strip_media, folderStripIcon("Media"))
        assertEquals(R.drawable.ic_folder_strip_utilities, folderStripIcon("Tools"))
        assertEquals(R.drawable.ic_folder_strip_system, folderStripIcon("System"))
        assertEquals(R.drawable.ic_folder_strip_folder, folderStripIcon("My favorites"))
    }

    @Test
    fun onlyTheVisibleAdaptiveLabelChangesTheAffectedDisplaysMeasurement() {
        val state = LauncherState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val topMeasurement = state.applicationsViewportMeasurementIdentity(top)
        val bottomMeasurement = state.applicationsViewportMeasurementIdentity(bottom)
        state.updateFolderStripStyles(FolderStripStyles(secondary = FolderStripStyle.ADAPTIVE_DOTS))
        assertEquals(FolderStripStyle.LABELS, state.folderStripStyles[top])
        assertEquals(FolderStripStyle.ADAPTIVE_DOTS, state.folderStripStyles[bottom])
        assertEquals(bottomMeasurement, state.applicationsViewportMeasurementIdentity(bottom))

        state.updateAppsFolderPickerPositions(
            AppsFolderPickerPositions(secondary = AppsFolderPickerPosition.BOTTOM_STRIP)
        )
        assertEquals(
            bottomMeasurement.copy(
                folderPickerPosition = AppsFolderPickerPosition.BOTTOM_STRIP,
                adaptiveStripLabel = true
            ),
            state.applicationsViewportMeasurementIdentity(bottom)
        )
        assertEquals(topMeasurement, state.applicationsViewportMeasurementIdentity(top))
    }
}
