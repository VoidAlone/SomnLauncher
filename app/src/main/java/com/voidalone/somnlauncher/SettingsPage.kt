package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

@Composable
internal fun SettingsPage(
    state: LauncherState,
    surface: LauncherSurface,
    activityWindow: Boolean,
    onSelectAndActivate: (Int) -> Unit
) {
    val controlsRow = state.surfaceState(surface).controlsRow
    if (controlsRow != null) {
        ControlsPage(controlsRow) {
            if (state.touchActivate(surface)) state.closeControls(surface)
        }
        return
    }
    val backdropRendered = LocalSomnBackdropRendered.current
    val selected = state.selection(surface)
    val actions = state.settingsActions(surface)
    val listState = rememberLazyListState()
    LaunchedEffect(selected, actions.size) {
        if (actions.isNotEmpty()) listState.animateScrollToItem(selected)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= SomnDensityTokens.WideBreakpoint) {
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Panel)
            ) {
                Box(Modifier.weight(1.15f)) {
                    SettingsStatusPanel(state, backdropRendered, Modifier.fillMaxWidth())
                }
                Box(Modifier.weight(1f)) {
                    SettingsActionsPanel(
                        state,
                        surface,
                        actions,
                        selected,
                        backdropRendered,
                        Modifier.fillMaxWidth(),
                        listState,
                        activityWindow,
                        onSelectAndActivate
                    )
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(SomnSpacing.Panel)
            ) {
                CompactSettingsStatusPanel(state, backdropRendered, Modifier.fillMaxWidth())
                SettingsActionsPanel(
                    state,
                    surface,
                    actions,
                    selected,
                    backdropRendered,
                    Modifier.weight(1f).fillMaxWidth(),
                    listState,
                    activityWindow,
                    onSelectAndActivate
                )
            }
        }
    }
}

@Composable
private fun CompactSettingsStatusPanel(
    state: LauncherState,
    backdropRendered: Boolean,
    modifier: Modifier
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Row(
        modifier
            .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
            .background(appearance.panel(backdropRendered, configuredAlpha = 0.96f), appearance.panelShape)
            .padding(horizontal = SomnSpacing.Comfortable, vertical = SomnSpacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "STATE",
            color = colors.accent,
            fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
            fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
        )
        Spacer(Modifier.width(SomnSpacing.Comfortable))
        Text(
            "DISPLAY ${secondaryDisplayLabel(state)} • " +
                "${if (state.backdropSettings.uri == null) "SOLID" else "IMAGE"} • " +
                "FOCAL %.2f, %.2f".format(state.backdropSettings.focalX, state.backdropSettings.focalY),
            modifier = Modifier.weight(1f),
            color = colors.primaryText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun SettingsStatusPanel(
    state: LauncherState,
    backdropRendered: Boolean,
    modifier: Modifier
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Column(
        modifier
            .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
            .background(appearance.panel(backdropRendered, configuredAlpha = 0.96f), appearance.panelShape)
            .padding(SomnSpacing.Screen)
    ) {
        Text(
            "SHELL STATE",
            color = colors.accent,
            fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
            fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
        )
        Spacer(Modifier.height(SomnSpacing.Comfortable))
        InfoLine("LOGICAL FOCUS", state.logicalFocus.name)
        InfoLine("SECONDARY DISPLAY", secondaryDisplayLabel(state))
        InfoLine("SECONDARY SURFACE", secondarySurfaceLabel(state))
        InfoLine("PRIMARY SPACE", state.space(LauncherSurface.PRIMARY).title)
        InfoLine("SECONDARY SPACE", state.space(LauncherSurface.SECONDARY).title)
        InfoLine("BACKDROP", if (state.backdropSettings.uri == null) "SOLID" else "STATIC IMAGE")
        InfoLine(
            "FOCAL POINT",
            "%.2f, %.2f".format(state.backdropSettings.focalX, state.backdropSettings.focalY)
        )
        Spacer(Modifier.height(SomnSpacing.Panel))
        Text(
            "Backdrop URI and normalized focal point persist across launcher sessions. Display IDs and shell navigation remain runtime state.",
            color = colors.mutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
    }
}

@Composable
private fun SettingsActionsPanel(
    state: LauncherState,
    surface: LauncherSurface,
    actions: List<SomnSettingsAction>,
    selected: Int,
    backdropRendered: Boolean,
    modifier: Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState,
    activityWindow: Boolean,
    onSelectAndActivate: (Int) -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Column(
        modifier
            .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
            .background(appearance.panel(backdropRendered, configuredAlpha = 0.96f), appearance.panelShape)
            .padding(SomnSpacing.Screen)
    ) {
        Text(
            "ACTIONS",
            color = colors.accent,
            fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
            fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
        )
        Spacer(Modifier.height(SomnSpacing.Compact))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState
        ) {
            itemsIndexed(actions) { index, action ->
                val (title, detail) = settingsActionCopy(
                    action, state.backdropSettings, state.appsDrawerLayouts[surface],
                    state.appsSelectionPanels[surface], state.launcherThemes[surface],
                    state.immersiveModes[surface], activityWindow
                )
                SelectableAction(
                    index,
                    selected,
                    title,
                    detail,
                    onSelectAndActivate
                )
            }
        }
    }
}

private fun settingsActionCopy(
    action: SomnSettingsAction,
    settings: BackdropSettings,
    drawerLayout: AppsDrawerLayout,
    selectionPanel: AppsSelectionPanel,
    theme: LauncherTheme,
    immersive: Boolean,
    activityWindow: Boolean
): Pair<String, String> = when (action) {
    SomnSettingsAction.OPEN_APPLICATIONS -> "OPEN APPLICATIONS" to "Switch this surface"
    SomnSettingsAction.CYCLE_APPEARANCE -> "APPEARANCE" to
        "${theme.title} • Activate to switch this display"
    SomnSettingsAction.TOGGLE_IMMERSIVE -> "IMMERSIVE MODE" to when {
        !activityWindow -> "${if (immersive) "On" else "Off"} • Applies in Somn activities only"
        immersive -> "On • Swipe an edge to show Android bars"
        else -> "Off • Hide Android bars on this display"
    }
    SomnSettingsAction.OPEN_CONTROLS -> "CONTROLS" to "Controller, keyboard, and touch shortcuts"
    SomnSettingsAction.CYCLE_APPS_DRAWER_LAYOUT -> "APPS DRAWER LAYOUT" to
        "${drawerLayout.title} • Activate to switch this surface"
    SomnSettingsAction.CYCLE_APPS_SELECTION_PANEL -> "APPS SELECTION PANEL" to
        "${selectionPanel.title} • Activate to switch this surface"
    SomnSettingsAction.CHOOSE_BACKDROP -> "CHOOSE BACKDROP" to "Select one static image"
    SomnSettingsAction.CLEAR_BACKDROP -> "CLEAR BACKDROP" to
        if (settings.uri == null) "Solid fallback already active" else "Return to solid fallback"
    SomnSettingsAction.FOCAL_LEFT -> "FOCAL X −" to "Bias horizontal crop left"
    SomnSettingsAction.FOCAL_RIGHT -> "FOCAL X +" to "Bias horizontal crop right"
    SomnSettingsAction.FOCAL_UP -> "FOCAL Y −" to "Bias vertical crop up"
    SomnSettingsAction.FOCAL_DOWN -> "FOCAL Y +" to "Bias vertical crop down"
    SomnSettingsAction.RESET_FOCAL -> "RESET FOCAL POINT" to "Center at 0.50, 0.50"
    SomnSettingsAction.OPEN_DIAGNOSTICS -> "OPEN DIAGNOSTICS" to "Display and input probe"
}
