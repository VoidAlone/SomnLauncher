package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

@Composable
internal fun LauncherShell(
    state: LauncherState,
    surface: LauncherSurface,
    onSpaceChange: (SpaceId) -> Unit,
    content: @Composable () -> Unit
) {
    val space = state.space(surface)
    val active = state.logicalFocus == surface
    SomnBackdrop(state.backdropSettings, space) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(SomnSpacing.Screen)
        ) {
            ShellHeader(space, surface, active)
            SpaceNavigation(space, state.spaceConfiguration(surface).order, onSpaceChange)
            Text(
                state.status,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SomnColors.RaisedPanel)
                    .padding(horizontal = SomnSpacing.Panel, vertical = SomnSpacing.Small),
                color = SomnColors.MutedText,
                fontFamily = SomnTypographyRoles.Status.fontFamily,
                fontSize = SomnTypographyRoles.Status.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(SomnSpacing.Standard))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                content()
            }
            Spacer(Modifier.height(SomnSpacing.Standard))
            Text(
                "L1/R1 [/] SPACE   ↑↓ SELECT   A CONFIRM   Y/F FOCUS",
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SomnColors.RaisedPanel)
                    .padding(SomnSpacing.Compact),
                color = SomnColors.MutedText,
                fontFamily = SomnTypographyRoles.CommandHint.fontFamily,
                fontSize = SomnTypographyRoles.CommandHint.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ShellHeader(space: SpaceId, surface: LauncherSurface, active: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .border(SomnBorderTokens.StandardWidth, SomnColors.Accent)
            .background(SomnColors.Panel)
            .padding(horizontal = SomnSpacing.Panel, vertical = SomnSpacing.Standard),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "SOMN // ${space.title}",
            color = SomnColors.Accent,
            fontFamily = SomnTypographyRoles.ShellTitle.fontFamily,
            fontWeight = SomnTypographyRoles.ShellTitle.fontWeight
        )
        Spacer(Modifier.weight(1f))
        Text(
            "${surface.name} ${if (active) "● FOCUSED" else "○ READY"}",
            color = if (active) SomnSelectionTokens.FocusedStatus else SomnSelectionTokens.ReadyStatus,
            fontFamily = SomnTypographyRoles.ShellStatus.fontFamily,
            fontWeight = SomnTypographyRoles.ShellStatus.fontWeight,
            fontSize = SomnTypographyRoles.ShellStatus.fontSize
        )
    }
}

@Composable
private fun SpaceNavigation(
    space: SpaceId,
    order: List<SpaceId>,
    onSpaceChange: (SpaceId) -> Unit
) {
    Row(Modifier.fillMaxWidth().background(SomnColors.RaisedPanel)) {
        order.forEach { tab ->
            val selected = tab == space
            Text(
                tab.title,
                modifier = Modifier
                    .weight(1f)
                    .background(if (selected) SomnSelectionTokens.Background else Color.Transparent)
                    .clickable { onSpaceChange(tab) }
                    .padding(vertical = SomnSpacing.Standard),
                color = if (selected) SomnColors.Accent else SomnColors.MutedText,
                fontFamily = SomnTypographyRoles.Navigation.fontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                fontSize = SomnTypographyRoles.Navigation.fontSize
            )
        }
    }
}
