package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.flow.first

@Composable
internal fun SettingsPage(
    state: LauncherState,
    surface: LauncherSurface,
    activityWindow: Boolean,
    onSelectAndActivate: (Int, OuterGapAdjustment?) -> Unit
) {
    val category = state.surfaceState(surface).settingsCategory
    val actions = state.settingsActions(surface)
    val selected = state.selection(surface)
    val firstListIndex = if (category == null) 0 else 1 // Back stays above the list.
    val selectedRow = selected - firstListIndex
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val rootList = rememberLazyListState()
    key(category) {
        val list = if (category == null) rootList else rememberLazyListState()
        LaunchedEffect(selectedRow) {
            if (selectedRow < 0) return@LaunchedEffect
            val layout = snapshotFlow { list.layoutInfo }.first { it.totalItemsCount > 0 }
            val item = layout.visibleItemsInfo.firstOrNull { it.index == selectedRow }
            when {
                item == null -> list.scrollToItem(selectedRow)
                item.offset < layout.viewportStartOffset ->
                    list.animateScrollBy((item.offset - layout.viewportStartOffset).toFloat())
                item.offset + item.size > layout.viewportEndOffset ->
                    list.animateScrollBy((item.offset + item.size - layout.viewportEndOffset).toFloat())
                else -> Unit
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.fillMaxSize()
                    .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
                    .background(
                        appearance.panel(LocalSomnBackdropRendered.current, configuredAlpha = 0.96f),
                        appearance.panelShape
                    )
                    .padding(horizontal = SomnSpacing.Standard, vertical = SomnSpacing.Small)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = SomnSpacing.Tight),
                    horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Standard),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (category != null) {
                        val backSelected = selected == 0
                        Box(
                            Modifier.heightIn(min = SomnDensityTokens.ChromeTouchTarget)
                                .border(
                                    SomnBorderTokens.StandardWidth,
                                    if (backSelected) colors.focusBorder else colors.border,
                                    appearance.itemShape
                                )
                                .background(
                                    if (backSelected) colors.selection else Color.Transparent,
                                    appearance.itemShape
                                )
                                .clickable(role = Role.Button) { onSelectAndActivate(0, null) }
                                .padding(horizontal = SomnSpacing.Standard),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("‹ Back", color = colors.primaryText, fontSize = SomnTypographyRoles.Metadata.fontSize)
                        }
                    }
                    Text(
                        category?.title ?: "Settings",
                        Modifier.weight(1f),
                        color = colors.accent,
                        fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
                        fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
                    )
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
                    if (category == SettingsCategory.CONTROLS) {
                        controlsReference(selectedRow)
                    } else {
                        itemsIndexed(actions.drop(firstListIndex), key = { _, action -> action.name }) { row, action ->
                            val index = row + firstListIndex
                            val (title, detail) = settingsActionCopy(
                                action, state.backdropSettings, state.appsDrawerLayouts[surface],
                                state.appsSelectionPanels[surface], state.appsFolderPickerPositions[surface],
                                state.appsItemFills[surface], state.folderStripStyles[surface],
                                state.launcherThemes[surface], state.launcherCornerStyles[surface],
                                state.launcherOuterGaps[surface],
                                state.appIconPackSettings,
                                state.immersiveModes[surface], activityWindow
                            )
                            if (action == SomnSettingsAction.ADJUST_OUTER_GAP) {
                                OuterGapRow(
                                    selected = index == selected,
                                    title = title,
                                    detail = detail,
                                    effectiveGapDp = state.effectiveShellInset(surface).value.toInt(),
                                    usesPreset = state.launcherOuterGaps[surface] == null,
                                    onAdjust = { onSelectAndActivate(index, it) }
                                )
                            } else {
                                SelectableAction(index, selected, title, detail) { onSelectAndActivate(it, null) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OuterGapRow(
    selected: Boolean,
    title: String,
    detail: String,
    effectiveGapDp: Int,
    usesPreset: Boolean,
    onAdjust: (OuterGapAdjustment) -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Row(
        Modifier.fillMaxWidth()
            .padding(top = SomnSpacing.Tight)
            .border(
                SomnBorderTokens.StandardWidth,
                if (selected) colors.focusBorder else colors.border,
                appearance.itemShape
            )
            .background(if (selected) colors.selection else Color.Transparent, appearance.itemShape)
            .padding(SomnSpacing.Comfortable)
    ) {
        Text(if (selected) "▶ " else "  ", color = colors.accent)
        Column(verticalArrangement = Arrangement.spacedBy(SomnSpacing.Tight)) {
            Text(
                title,
                color = colors.primaryText,
                fontFamily = SomnTypographyRoles.ActionTitle.fontFamily,
                fontWeight = SomnTypographyRoles.ActionTitle.fontWeight,
                fontSize = SomnTypographyRoles.ActionTitle.fontSize
            )
            Text(
                detail,
                color = colors.mutedText,
                fontFamily = SomnTypographyRoles.CommandHint.fontFamily,
                fontSize = SomnTypographyRoles.CommandHint.fontSize
            )
            Row(horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Small)) {
                OuterGapButton("−", "Decrease outer gap", effectiveGapDp > MIN_OUTER_GAP_DP) {
                    onAdjust(OuterGapAdjustment.DECREASE)
                }
                OuterGapButton("+", "Increase outer gap", effectiveGapDp < MAX_OUTER_GAP_DP) {
                    onAdjust(OuterGapAdjustment.INCREASE)
                }
                OuterGapButton("Preset", "Reset outer gap to preset", !usesPreset) {
                    onAdjust(OuterGapAdjustment.RESET)
                }
            }
        }
    }
}

@Composable
private fun OuterGapButton(label: String, actionLabel: String, enabled: Boolean, onClick: () -> Unit) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Box(
        Modifier.widthIn(min = SomnDensityTokens.ChromeTouchTarget)
            .heightIn(min = SomnDensityTokens.ChromeTouchTarget)
            .border(
                SomnBorderTokens.StandardWidth,
                if (enabled) colors.enabledActionBorder else colors.disabledActionBorder,
                appearance.itemShape
            )
            .clickable(enabled = enabled, onClickLabel = actionLabel, role = Role.Button, onClick = onClick)
            .padding(horizontal = SomnSpacing.Standard),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = if (enabled) colors.primaryText else colors.mutedText,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
    }
}

private fun settingsActionCopy(
    action: SomnSettingsAction,
    settings: BackdropSettings,
    drawerLayout: AppsDrawerLayout,
    selectionPanel: AppsSelectionPanel,
    folderPickerPosition: AppsFolderPickerPosition,
    itemFill: AppsItemFill,
    folderStripStyle: FolderStripStyle,
    theme: LauncherTheme,
    cornerStyle: LauncherCornerStyle,
    outerGapDp: Int?,
    iconPacks: AppIconPackSettings,
    immersive: Boolean,
    activityWindow: Boolean
): Pair<String, String> = when (action) {
    SomnSettingsAction.OPEN_APPEARANCE -> "Appearance" to "Theme, app icons, and Somn backdrop"
    SomnSettingsAction.OPEN_DRAWER -> "Drawer" to "Apps layout, folders, and item appearance"
    SomnSettingsAction.OPEN_DISPLAY -> "Display" to "Immersive mode"
    SomnSettingsAction.OPEN_CONTROLS -> "Controls" to "Controller, keyboard, and touch shortcuts"
    SomnSettingsAction.BACK_TO_SETTINGS -> "Back" to "Return to Settings"
    SomnSettingsAction.CYCLE_APPEARANCE -> "Theme" to
        "${theme.title} • Activate to switch this display"
    SomnSettingsAction.CYCLE_CORNER_STYLE -> "Corner style" to
        "${cornerStyle.title} • Activate to switch this display"
    SomnSettingsAction.ADJUST_OUTER_GAP -> {
        val value = outerGapDp?.let { "$it dp" } ?: "Preset (${theme.appearance().shellInset.value.toInt()} dp)"
        "Outer gap" to "$value • ←/→ Adjust • A/Enter Reset"
    }
    SomnSettingsAction.CYCLE_APP_ICON_PACK -> "App icons" to iconPacks.detail
    SomnSettingsAction.TOGGLE_IMMERSIVE -> "Immersive mode" to when {
        !activityWindow -> "${if (immersive) "On" else "Off"} • Applies in Somn activities only"
        immersive -> "On • Swipe an edge to show Android bars"
        else -> "Off • Hide Android bars on this display"
    }
    SomnSettingsAction.CYCLE_APPS_DRAWER_LAYOUT -> "Apps drawer layout" to
        "${drawerLayout.title} • Activate to switch this display"
    SomnSettingsAction.CYCLE_APPS_SELECTION_PANEL -> "Apps selection panel" to
        "${selectionPanel.title} • Activate to switch this display"
    SomnSettingsAction.CYCLE_APPS_FOLDER_PICKER_POSITION -> "Folder picker position" to
        "${folderPickerPosition.title} • Activate to switch this display"
    SomnSettingsAction.CYCLE_APPS_ITEM_FILL -> "App item fill" to
        "${itemFill.title} • Idle tiles and rows on this display"
    SomnSettingsAction.CYCLE_FOLDER_STRIP_STYLE -> "Folder strip style" to
        "${folderStripStyle.title} • Used with the Bottom strip picker"
    SomnSettingsAction.CHOOSE_BACKDROP -> "Choose Somn backdrop" to "Select one static image"
    SomnSettingsAction.CLEAR_BACKDROP -> "Clear backdrop" to
        if (settings.uri == null) "Solid fallback already active" else "Return to solid fallback"
    SomnSettingsAction.FOCAL_LEFT -> "Focal point left" to "Bias the crop left"
    SomnSettingsAction.FOCAL_RIGHT -> "Focal point right" to "Bias the crop right"
    SomnSettingsAction.FOCAL_UP -> "Focal point up" to "Bias the crop up"
    SomnSettingsAction.FOCAL_DOWN -> "Focal point down" to "Bias the crop down"
    SomnSettingsAction.RESET_FOCAL -> "Reset focal point" to
        "Center the crop • Current: %.2f, %.2f".format(settings.focalX, settings.focalY)
    SomnSettingsAction.OPEN_DIAGNOSTICS -> "Diagnostics" to "Display and input probe"
}
