package com.voidalone.somnlauncher

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class AppsDrawerLayout(val stableId: String, val title: String) {
    CURRENT("current", "Current"),
    RAIL_LIST("rail_list", "Rail + List"),
    RAIL_GRID("rail_grid", "Rail + Grid");

    fun next(): AppsDrawerLayout = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStableId(id: String?): AppsDrawerLayout =
            entries.firstOrNull { it.stableId == id } ?: CURRENT
    }
}

internal data class AppsDrawerLayouts(
    val primary: AppsDrawerLayout = AppsDrawerLayout.CURRENT,
    val secondary: AppsDrawerLayout = AppsDrawerLayout.CURRENT
) {
    operator fun get(surface: LauncherSurface): AppsDrawerLayout =
        when (surface) {
            LauncherSurface.PRIMARY -> primary
            LauncherSurface.SECONDARY -> secondary
        }
}

internal enum class AppsFolderPickerPosition(val stableId: String, val title: String) {
    AUTO("auto", "Auto"),
    SIDE_RAIL("side_rail", "Side rail"),
    BOTTOM_STRIP("bottom_strip", "Bottom strip");

    fun next(): AppsFolderPickerPosition = entries[(ordinal + 1) % entries.size]

    fun resolve(layout: AppsDrawerLayout, fitsRail: Boolean): AppsFolderPickerPlacement =
        when {
            this == BOTTOM_STRIP -> AppsFolderPickerPlacement.BOTTOM_STRIP
            fitsRail && (this == SIDE_RAIL || layout != AppsDrawerLayout.CURRENT) ->
                AppsFolderPickerPlacement.SIDE_RAIL
            else -> AppsFolderPickerPlacement.HEADER_BUTTON
        }

    companion object {
        fun fromStableId(id: String?): AppsFolderPickerPosition =
            entries.firstOrNull { it.stableId == id } ?: AUTO
    }
}

internal enum class AppsFolderPickerPlacement { HEADER_BUTTON, SIDE_RAIL, BOTTOM_STRIP }

internal data class AppsFolderPickerPositions(
    val primary: AppsFolderPickerPosition = AppsFolderPickerPosition.AUTO,
    val secondary: AppsFolderPickerPosition = AppsFolderPickerPosition.AUTO
) {
    operator fun get(surface: LauncherSurface): AppsFolderPickerPosition = when (surface) {
        LauncherSurface.PRIMARY -> primary
        LauncherSurface.SECONDARY -> secondary
    }
}

internal enum class AppsSelectionPanel(val stableId: String, val title: String) {
    AUTO("auto", "Auto"),
    COMPACT_BAR("compact_bar", "Compact bar"),
    HIDDEN("hidden", "Hidden");

    fun next(): AppsSelectionPanel = entries[(ordinal + 1) % entries.size]

    fun showsInspector(isWide: Boolean): Boolean = this == AUTO && isWide

    companion object {
        fun fromStableId(id: String?): AppsSelectionPanel =
            entries.firstOrNull { it.stableId == id } ?: AUTO
    }
}

internal data class AppsSelectionPanels(
    val primary: AppsSelectionPanel = AppsSelectionPanel.AUTO,
    val secondary: AppsSelectionPanel = AppsSelectionPanel.AUTO
) {
    operator fun get(surface: LauncherSurface): AppsSelectionPanel =
        when (surface) {
            LauncherSurface.PRIMARY -> primary
            LauncherSurface.SECONDARY -> secondary
        }
}

internal class AppsDrawerLayoutPreferences(context: Context) {
    private val store = context.applicationContext.somnPreferences
    val layouts = store.data.map {
        AppsDrawerLayouts(
            primary = AppsDrawerLayout.fromStableId(it[PRIMARY]),
            secondary = AppsDrawerLayout.fromStableId(it[SECONDARY])
        )
    }.distinctUntilChanged()

    val selectionPanels = store.data.map {
        AppsSelectionPanels(
            primary = AppsSelectionPanel.fromStableId(it[PRIMARY_SELECTION_PANEL]),
            secondary = AppsSelectionPanel.fromStableId(it[SECONDARY_SELECTION_PANEL])
        )
    }.distinctUntilChanged()

    val folderPickerPositions = store.data.map {
        AppsFolderPickerPositions(
            primary = AppsFolderPickerPosition.fromStableId(it[PRIMARY_FOLDER_PICKER_POSITION]),
            secondary = AppsFolderPickerPosition.fromStableId(it[SECONDARY_FOLDER_PICKER_POSITION])
        )
    }.distinctUntilChanged()

    suspend fun cycle(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> PRIMARY
            LauncherSurface.SECONDARY -> SECONDARY
        }
        store.edit { it[key] = AppsDrawerLayout.fromStableId(it[key]).next().stableId }
    }

    suspend fun cycleSelectionPanel(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> PRIMARY_SELECTION_PANEL
            LauncherSurface.SECONDARY -> SECONDARY_SELECTION_PANEL
        }
        store.edit { it[key] = AppsSelectionPanel.fromStableId(it[key]).next().stableId }
    }

    suspend fun cycleFolderPickerPosition(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> PRIMARY_FOLDER_PICKER_POSITION
            LauncherSurface.SECONDARY -> SECONDARY_FOLDER_PICKER_POSITION
        }
        store.edit { it[key] = AppsFolderPickerPosition.fromStableId(it[key]).next().stableId }
    }

    private companion object {
        val PRIMARY = stringPreferencesKey("apps_drawer_layout_primary")
        val SECONDARY = stringPreferencesKey("apps_drawer_layout_secondary")
        val PRIMARY_SELECTION_PANEL = stringPreferencesKey("apps_selection_panel_primary")
        val SECONDARY_SELECTION_PANEL = stringPreferencesKey("apps_selection_panel_secondary")
        val PRIMARY_FOLDER_PICKER_POSITION = stringPreferencesKey("apps_folder_picker_position_primary")
        val SECONDARY_FOLDER_PICKER_POSITION = stringPreferencesKey("apps_folder_picker_position_secondary")
    }
}
