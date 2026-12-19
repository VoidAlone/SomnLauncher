package com.voidalone.somnlauncher

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun LauncherShell(
    state: LauncherState,
    surface: LauncherSurface,
    allowSystemWallpaper: Boolean,
    activityWindow: Boolean,
    onSpaceChange: (SpaceId) -> Unit,
    overlay: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val space = state.space(surface)
    val active = state.logicalFocus == surface
    val appearance = state.launcherThemes[surface].appearance(state.launcherCornerStyles[surface])
    // Older decor already fits the content. For enforced edge-to-edge, respect the
    // visible insets (including IME) without taking space for hidden bars.
    val contentInsets = if (activityWindow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        Modifier.safeDrawingPadding()
    } else {
        Modifier
    }
    CompositionLocalProvider(LocalSomnAppearance provides appearance) {
        SomnBackdrop(state.backdropSettings, space, allowSystemWallpaper) {
            Box(Modifier.fillMaxSize().then(contentInsets)) {
                Column(Modifier.fillMaxSize().padding(state.effectiveShellInset(surface))) {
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
                    if (space == SpaceId.APPLICATIONS) {
                        Spacer(Modifier.height(SomnSpacing.PaneGap))
                    }
                    SpatialNavigator(
                        space = space,
                        order = state.spaceConfiguration(surface).order,
                        active = active,
                        secondaryInteractive = state.secondaryInteractive,
                        onSpaceChange = onSpaceChange
                    )
                }
                overlay()
            }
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
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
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
                .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
                .background(colors.raisedPanel, appearance.panelShape)
                .pointerInput(revision) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                }
                .padding(horizontal = SomnSpacing.Panel, vertical = SomnSpacing.Compact),
            color = colors.primaryText,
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
    active: Boolean,
    secondaryInteractive: Boolean,
    onSpaceChange: (SpaceId) -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val tabShape = appearance.navigatorTabShape
    val soft = appearance.softNavigator
    val tabIndication = somnItemIndication()
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (soft) colors.panel else colors.raisedPanel, appearance.panelShape)
            .then(if (soft) {
                Modifier.drawBehind {
                    val inset = SomnSpacing.Screen.toPx().coerceAtMost(size.width / 2)
                    val stroke = SomnBorderTokens.StandardWidth.toPx()
                    drawLine(
                        colors.border,
                        start = Offset(inset, stroke / 2),
                        end = Offset(size.width - inset, stroke / 2),
                        strokeWidth = stroke
                    )
                }
            } else Modifier)
            .padding(horizontal = SomnSpacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!soft) {
            FocusIndicator(
                active = active,
                modifier = Modifier
                    .padding(horizontal = SomnSpacing.Small)
                    .width(SomnSpacing.Section)
                    .height(SomnDensityTokens.ChromeTouchTarget - SomnSpacing.Comfortable)
            )
        }
        order.forEach { tab ->
            val isSelected = tab == space
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = SomnDensityTokens.ChromeTouchTarget)
                    .clickable(interactionSource = null, indication = tabIndication) {
                        onSpaceChange(tab)
                    }
                    .then(if (soft) Modifier.semantics { selected = isSelected } else Modifier)
                    .padding(
                        horizontal = SomnSpacing.Small,
                        vertical = SomnSpacing.Small
                    )
                    .clip(tabShape)
                    .background(
                        when {
                            isSelected -> colors.selection
                            soft -> Color.Transparent
                            else -> colors.panel
                        }
                    )
                    .then(if (soft && isSelected && active && secondaryInteractive) {
                        Modifier.border(
                            SomnBorderTokens.StandardWidth,
                            colors.focusBorder,
                            tabShape
                        )
                    } else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    navigatorLabel(tab),
                    modifier = Modifier.padding(horizontal = SomnSpacing.Compact),
                    color = if (isSelected) colors.primaryText else colors.mutedText,
                    fontFamily = SomnTypographyRoles.Navigation.fontFamily,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    fontSize = SomnTypographyRoles.Navigation.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun FocusIndicator(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val indicatorShape = RoundedCornerShape(SomnSpacing.Comfortable)
    Box(
        modifier = modifier
            .clip(indicatorShape)
            .background(
                if (active) colors.accent.copy(alpha = 0.16f)
                else Color.Transparent
            )
            .border(
                SomnBorderTokens.StandardWidth,
                if (active) colors.focusBorder.copy(alpha = 0.45f)
                else colors.border,
                indicatorShape
            ),
        contentAlignment = Alignment.Center
    ) {}
}

private fun navigatorLabel(space: SpaceId): String = when (space) {
    SpaceId.AMBIENT -> "Home"
    SpaceId.APPLICATIONS -> "Apps"
    SpaceId.SETTINGS -> "Settings"
}
