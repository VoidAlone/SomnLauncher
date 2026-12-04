package com.voidalone.somnlauncher

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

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
            Box(Modifier.weight(1f).fillMaxWidth()) {
                content()
                TransientStatus(
                    status = state.status,
                    revision = state.statusRevision,
                    expiresAtNanos = state.statusExpiresAtNanos,
                    surfaceIsActive = active,
                    modifier = Modifier.align(Alignment.TopEnd)
                )
            }
            SpatialNavigator(
                space = space,
                order = state.spaceConfiguration(surface).order,
                surface = surface,
                active = active,
                onSpaceChange = onSpaceChange
            )
        }
    }
}

@Composable
private fun TransientStatus(
    status: String,
    revision: Int,
    expiresAtNanos: Long,
    surfaceIsActive: Boolean,
    modifier: Modifier = Modifier
) {
    var visible by remember(revision, expiresAtNanos) {
        mutableStateOf(status.isNotBlank() && remainingStatusMillis(expiresAtNanos) > 0L)
    }
    LaunchedEffect(revision, expiresAtNanos) {
        val remaining = remainingStatusMillis(expiresAtNanos)
        if (remaining > 0L) delay(remaining)
        visible = false
    }
    AnimatedVisibility(
        visible = surfaceIsActive && visible,
        modifier = modifier
            .padding(SomnSpacing.Small)
            .widthIn(max = 320.dp),
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Text(
            status,
            modifier = Modifier
                .border(SomnBorderTokens.StandardWidth, SomnColors.Border)
                .background(SomnColors.RaisedPanel)
                .pointerInput(revision) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                }
                .padding(horizontal = SomnSpacing.Panel, vertical = SomnSpacing.Compact),
            color = SomnColors.PrimaryText,
            fontFamily = SomnTypographyRoles.Status.fontFamily,
            fontSize = SomnTypographyRoles.Status.fontSize,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpatialNavigator(
    space: SpaceId,
    order: List<SpaceId>,
    surface: LauncherSurface,
    active: Boolean,
    onSpaceChange: (SpaceId) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .border(
                SomnBorderTokens.StandardWidth,
                if (active) SomnColors.Attention else SomnColors.Border
            )
            .background(SomnColors.RaisedPanel),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            Modifier
                .widthIn(min = 84.dp)
                .heightIn(min = SomnDensityTokens.ChromeTouchTarget)
                .padding(horizontal = SomnSpacing.Panel),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Text(
                surface.name,
                color = SomnColors.PrimaryText,
                fontFamily = SomnTypographyRoles.Navigation.fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = SomnTypographyRoles.Navigation.fontSize,
                maxLines = 1
            )
            Text(
                if (active) "● FOCUSED" else "○ READY",
                color = if (active) {
                    SomnSelectionTokens.FocusedStatus
                } else {
                    SomnSelectionTokens.ReadyStatus
                },
                fontFamily = SomnTypographyRoles.CommandHint.fontFamily,
                fontSize = SomnTypographyRoles.CommandHint.fontSize,
                maxLines = 1
            )
        }
        order.forEach { tab ->
            val selected = tab == space
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(if (selected) SomnSelectionTokens.Background else Color.Transparent)
                    .border(
                        if (selected) SomnBorderTokens.StandardWidth else SomnBorderTokens.NoWidth,
                        if (selected) SomnSelectionTokens.Border else Color.Transparent
                    )
                    .clickable { onSpaceChange(tab) }
                    .heightIn(min = SomnDensityTokens.ChromeTouchTarget),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    tab.title,
                    modifier = Modifier.padding(horizontal = SomnSpacing.Small),
                    color = if (selected) SomnColors.Accent else SomnColors.MutedText,
                    fontFamily = SomnTypographyRoles.Navigation.fontFamily,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    fontSize = SomnTypographyRoles.Navigation.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
