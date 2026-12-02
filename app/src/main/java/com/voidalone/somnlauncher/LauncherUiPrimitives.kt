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
    val active = index == selected
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = SomnSpacing.Tight)
            .border(
                SomnBorderTokens.StandardWidth,
                if (active) SomnSelectionTokens.Border else SomnColors.Border
            )
            .background(if (active) SomnSelectionTokens.Background else Color.Transparent)
            .clickable { onSelectAndActivate(index) }
            .padding(SomnSpacing.Comfortable)
    ) {
        Text(
            if (active) "▶ " else "  ",
            color = SomnSelectionTokens.Indicator
        )
        Column {
            Text(
                title,
                color = SomnColors.PrimaryText,
                fontFamily = SomnTypographyRoles.ActionTitle.fontFamily,
                fontWeight = SomnTypographyRoles.ActionTitle.fontWeight,
                fontSize = SomnTypographyRoles.ActionTitle.fontSize
            )
            Text(
                detail,
                color = SomnColors.MutedText,
                fontFamily = SomnTypographyRoles.CommandHint.fontFamily,
                fontSize = SomnTypographyRoles.CommandHint.fontSize
            )
        }
    }
}

@Composable
internal fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = SomnSpacing.HairlineInset)) {
        Text(
            label,
            color = SomnColors.MutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
        Spacer(Modifier.weight(1f))
        Text(
            value,
            color = SomnColors.PrimaryText,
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
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = SomnSpacing.Tight)
            .border(
                SomnBorderTokens.StandardWidth,
                if (enabled) SomnColors.EnabledActionBorder else SomnColors.DisabledActionBorder
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = SomnSpacing.Standard, vertical = SomnSpacing.ActionVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = if (enabled) SomnColors.PrimaryText else SomnColors.MutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
        Spacer(Modifier.weight(1f))
        Text(
            binding,
            color = if (enabled) SomnColors.Attention else SomnColors.MutedText,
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
