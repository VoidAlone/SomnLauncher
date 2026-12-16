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
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

@Composable
internal fun SelectableAction(
    index: Int,
    selected: Int,
    title: String,
    detail: String,
    onSelectAndActivate: (Int) -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val active = index == selected
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = SomnSpacing.Tight)
            .border(
                SomnBorderTokens.StandardWidth,
                if (active) colors.focusBorder else colors.border,
                appearance.itemShape
            )
            .background(if (active) colors.selection else Color.Transparent, appearance.itemShape)
            .clickable { onSelectAndActivate(index) }
            .padding(SomnSpacing.Comfortable)
    ) {
        Text(
            if (active) "▶ " else "  ",
            color = colors.accent
        )
        Column {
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
        }
    }
}

@Composable
internal fun InfoLine(label: String, value: String) {
    val colors = LocalSomnAppearance.current.colors
    Row(Modifier.fillMaxWidth().padding(vertical = SomnSpacing.HairlineInset)) {
        Text(
            label,
            color = colors.mutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
        Spacer(Modifier.weight(1f))
        Text(
            value,
            color = colors.primaryText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
    }
}

@Composable
internal fun MessagePanel(
    message: String,
    color: Color,
    onClick: (() -> Unit)? = null
) {
    val modifier = if (onClick == null) {
        Modifier.fillMaxSize().padding(SomnSpacing.Message)
    } else {
        Modifier.fillMaxSize().clickable(onClick = onClick).padding(SomnSpacing.Message)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            message,
            color = color,
            fontFamily = SomnTypographyRoles.Message.fontFamily,
            fontWeight = SomnTypographyRoles.Message.fontWeight
        )
    }
}

@Composable
internal fun ActionLine(
    label: String,
    binding: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = SomnSpacing.Tight)
            .border(
                SomnBorderTokens.StandardWidth,
                if (enabled) colors.enabledActionBorder else colors.disabledActionBorder,
                appearance.itemShape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = SomnSpacing.Standard, vertical = SomnSpacing.ActionVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = if (enabled) colors.primaryText else colors.mutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
        Spacer(Modifier.weight(1f))
        Text(
            binding,
            color = if (enabled) colors.attention else colors.mutedText,
            fontFamily = SomnTypographyRoles.CommandHint.fontFamily,
            fontSize = SomnTypographyRoles.CommandHint.fontSize
        )
    }
}

internal fun secondarySurfaceLabel(state: LauncherState): String = when {
    state.secondaryActivityRole == SecondaryActivityRole.NATIVE_SECONDARY_HOME -> "NATIVE HOME"
    state.secondaryActivityRole == SecondaryActivityRole.EXPLICIT_WORKSPACE -> "EXPLICIT WORKSPACE"
    state.fallbackPresentationPresent -> "PRESENTATION FALLBACK"
    else -> "NOT PRESENT"
}

internal fun secondaryDisplayLabel(state: LauncherState): String =
    when (state.secondaryDisplayPowerState) {
        SecondaryDisplayPowerState.ON -> "ON (${state.secondaryDisplayId ?: "—"})"
        SecondaryDisplayPowerState.OFF -> "OFF (${state.secondaryDisplayId ?: "—"})"
        SecondaryDisplayPowerState.UNAVAILABLE -> "UNAVAILABLE"
    }
