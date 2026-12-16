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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp

internal enum class ControlsShortcut(val label: String, val binding: String) {
    NAVIGATE("Navigate", "D-pad / Arrow keys / WASD"),
    OPEN("Open / confirm", "A / Enter / Space / D-pad center"),
    OPTIONS("Apps: options", "Select / Menu / Shift+F10"),
    BACK("Back", "B / Esc / Android Back"),
    SPACES("Previous / next space", "L1 / R1 or [ / ]"),
    FOLDERS("Previous / next Apps folder", "L2 / R2"),
    PICKER("Apps: folder picker", "Start"),
    SEARCH("Apps: search", "X / Ctrl+F"),
    DISPLAY("Switch display focus", "Y / F"),
    POINTER_OPEN("Open an app", "Tap or left-click it"),
    POINTER_OPTIONS("Options for an app", "Touch and hold or right-click it")
}

@Composable
internal fun ControlsPage(selectedRow: Int, onReturn: () -> Unit) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val list = rememberLazyListState(initialFirstVisibleItemIndex = selectedRow)
    LaunchedEffect(selectedRow) {
        val layout = list.layoutInfo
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
    Column(
        Modifier.fillMaxSize()
            .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
            .background(
                appearance.panel(LocalSomnBackdropRendered.current, configuredAlpha = 0.96f),
                appearance.panelShape
            )
            .padding(horizontal = SomnSpacing.Screen, vertical = SomnSpacing.Small)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Panel),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.heightIn(min = SomnDensityTokens.ChromeTouchTarget)
                    .border(SomnBorderTokens.StandardWidth, colors.border, appearance.itemShape)
                    .clickable(role = Role.Button, onClick = onReturn)
                    .padding(horizontal = SomnSpacing.Standard),
                contentAlignment = Alignment.Center
            ) {
                Text("‹ Back to Settings", color = colors.primaryText, fontSize = 13.sp)
            }
            Text(
                "CONTROLS",
                color = colors.accent,
                fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
                fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
            itemsIndexed(ControlsShortcut.entries) { index, shortcut ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(
                            if (index == selectedRow) colors.selection else Color.Transparent,
                            appearance.itemShape
                        )
                        .padding(horizontal = SomnSpacing.Standard, vertical = SomnSpacing.ActionVertical),
                    horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Comfortable)
                ) {
                    Text(
                        shortcut.label,
                        Modifier.weight(0.4f),
                        color = colors.mutedText,
                        fontSize = 13.sp
                    )
                    Text(
                        shortcut.binding,
                        Modifier.weight(0.6f),
                        color = colors.primaryText,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}
