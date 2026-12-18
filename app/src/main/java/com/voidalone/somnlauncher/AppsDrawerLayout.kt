package com.voidalone.somnlauncher

import android.content.Context
import androidx.compose.ui.graphics.Color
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

internal enum class AppsItemFill(val stableId: String, val title: String) {
    THEME_DEFAULT("theme_default", "Theme default"),
    SUBTLE("subtle", "Subtle"),
    NONE("none", "None");

    fun next(): AppsItemFill = entries[(ordinal + 1) % entries.size]

    fun itemColor(raisedPanel: Color, selection: Color, grid: Boolean, selected: Boolean): Color =
        if (selected) selection else when (this) {
            THEME_DEFAULT -> if (grid) raisedPanel else Color.Transparent
            SUBTLE -> raisedPanel.copy(alpha = raisedPanel.alpha * 0.24f)
            NONE -> Color.Transparent
        }

    companion object {
        fun fromStableId(id: String?): AppsItemFill =
            entries.firstOrNull { it.stableId == id } ?: THEME_DEFAULT
    }
}

internal data class AppsItemFills(
    val primary: AppsItemFill = AppsItemFill.THEME_DEFAULT,
    val secondary: AppsItemFill = AppsItemFill.THEME_DEFAULT
) {
    operator fun get(surface: LauncherSurface): AppsItemFill = when (surface) {
        LauncherSurface.PRIMARY -> primary
        LauncherSurface.SECONDARY -> secondary
    }
}

internal enum class FolderStripStyle(val stableId: String, val title: String) {
    LABELS("labels", "Labels"),
    ADAPTIVE_DOTS("adaptive_dots", "Adaptive dots"),
    SEMANTIC_DOTS("semantic_dots", "Semantic dots"),
    COMPACT_TABS("compact_tabs", "Compact tabs");

    fun next(): FolderStripStyle = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStableId(id: String?): FolderStripStyle =
            entries.firstOrNull { it.stableId == id } ?: LABELS
    }
}

internal data class FolderStripStyles(
    val primary: FolderStripStyle = FolderStripStyle.LABELS,
    val secondary: FolderStripStyle = FolderStripStyle.LABELS
) {
    operator fun get(surface: LauncherSurface): FolderStripStyle = when (surface) {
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

    val itemFills = store.data.map {
        AppsItemFills(
            primary = AppsItemFill.fromStableId(it[PRIMARY_ITEM_FILL]),
            secondary = AppsItemFill.fromStableId(it[SECONDARY_ITEM_FILL])
        )
    }.distinctUntilChanged()

    val folderStripStyles = store.data.map {
        FolderStripStyles(
            primary = FolderStripStyle.fromStableId(it[PRIMARY_FOLDER_STRIP_STYLE]),
            secondary = FolderStripStyle.fromStableId(it[SECONDARY_FOLDER_STRIP_STYLE])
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

    suspend fun cycleItemFill(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> PRIMARY_ITEM_FILL
            LauncherSurface.SECONDARY -> SECONDARY_ITEM_FILL
        }
        store.edit { it[key] = AppsItemFill.fromStableId(it[key]).next().stableId }
    }

    suspend fun cycleFolderStripStyle(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> PRIMARY_FOLDER_STRIP_STYLE
            LauncherSurface.SECONDARY -> SECONDARY_FOLDER_STRIP_STYLE
        }
        store.edit { it[key] = FolderStripStyle.fromStableId(it[key]).next().stableId }
    }

    private companion object {
        val PRIMARY = stringPreferencesKey("apps_drawer_layout_primary")
        val SECONDARY = stringPreferencesKey("apps_drawer_layout_secondary")
        val PRIMARY_SELECTION_PANEL = stringPreferencesKey("apps_selection_panel_primary")
        val SECONDARY_SELECTION_PANEL = stringPreferencesKey("apps_selection_panel_secondary")
        val PRIMARY_FOLDER_PICKER_POSITION = stringPreferencesKey("apps_folder_picker_position_primary")
        val SECONDARY_FOLDER_PICKER_POSITION = stringPreferencesKey("apps_folder_picker_position_secondary")
        val PRIMARY_ITEM_FILL = stringPreferencesKey("apps_item_fill_primary")
        val SECONDARY_ITEM_FILL = stringPreferencesKey("apps_item_fill_secondary")
        val PRIMARY_FOLDER_STRIP_STYLE = stringPreferencesKey("apps_folder_strip_style_primary")
        val SECONDARY_FOLDER_STRIP_STYLE = stringPreferencesKey("apps_folder_strip_style_secondary")
    }
}
