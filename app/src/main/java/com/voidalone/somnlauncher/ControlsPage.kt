package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

internal enum class ControlsShortcut(val label: String, val binding: String) {
    NAVIGATE("Navigate", "D-pad / Arrow keys / WASD"),
    OPEN("Open / confirm", "A / Enter / Space / D-pad center"),
    OPTIONS("Apps: options", "Select / Menu / Shift+F10"),
    BACK("Back", "B / Esc / Android Back"),
    SPACES("Previous / next space", "L1 / R1 or [ / ]"),
    FOLDERS("Previous / next Apps folder", "L2 / R2"),
    PICKER("Apps: folder picker", "Start / F8"),
    SEARCH("Apps: search", "X / Ctrl+F"),
    DISPLAY("Switch display focus", "Y / F"),
    POINTER_OPEN("Open an app", "Tap or left-click it"),
    POINTER_OPTIONS("Options for an app", "Touch and hold or right-click it")
}

internal fun LazyListScope.controlsReference(selectedRow: Int) {
    itemsIndexed(ControlsShortcut.entries) { index, shortcut ->
        val appearance = LocalSomnAppearance.current
        val colors = appearance.colors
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
