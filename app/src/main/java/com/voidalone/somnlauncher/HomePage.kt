package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun HomePage(
    state: LauncherState,
    surface: LauncherSurface,
    onSelectAndActivate: (Int) -> Unit
) {
    val backdropRendered = LocalSomnBackdropRendered.current
    val clock by produceState(initialValue = formatTime()) {
        while (true) {
            value = formatTime()
            delay(30_000)
        }
    }
    ResponsiveTwoPane(
        firstWeight = 1.25f,
        secondWeight = 1f,
        first = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(SomnBorderTokens.StandardWidth, SomnColors.Border)
                    .background(SomnBackdropTokens.panel(backdropRendered, configuredAlpha = 0.84f))
                    .padding(SomnSpacing.Spacious)
            ) {
                Text(
                    clock,
                    color = SomnColors.Accent,
                    fontFamily = SomnTypographyRoles.Clock.fontFamily,
                    fontWeight = SomnTypographyRoles.Clock.fontWeight,
                    fontSize = SomnTypographyRoles.Clock.fontSize
                )
                Text(
                    SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(Date()),
                    color = SomnColors.MutedText,
                    fontFamily = SomnTypographyRoles.MonospaceBody.fontFamily
                )
                Spacer(Modifier.height(SomnSpacing.Section))
                InfoLine("SURFACE", surface.name)
                InfoLine(
                    "DISPLAY",
                    if (surface == LauncherSurface.PRIMARY) {
                        state.primaryDisplayId.toString()
                    } else {
                        secondaryDisplayLabel(state)
                    }
                )
                InfoLine("LOGICAL FOCUS", state.logicalFocus.name)
                InfoLine("APPLICATIONS", state.apps.size.toString())
                InfoLine("SECONDARY DISPLAY", secondaryDisplayLabel(state))
                InfoLine("SECONDARY SURFACE", secondarySurfaceLabel(state))
            }
        },
        second = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(SomnBorderTokens.StandardWidth, SomnColors.Border)
                    .background(SomnBackdropTokens.panel(backdropRendered, configuredAlpha = 0.84f))
                    .padding(SomnSpacing.Screen)
            ) {
                Text(
                    "SHORTCUTS",
                    color = SomnColors.Accent,
                    fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
                    fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
                )
                Spacer(Modifier.height(SomnSpacing.Comfortable))
                SelectableAction(
                    0,
                    state.selection(surface),
                    "APPLICATIONS",
                    "Browse and launch installed apps",
                    onSelectAndActivate
                )
                SelectableAction(
                    1,
                    state.selection(surface),
                    "SETTINGS",
                    "Inspect shell and display state",
                    onSelectAndActivate
                )
                Spacer(Modifier.height(SomnSpacing.Comfortable))
                Text(
                    "Use ↑↓ + A or touch a shortcut.",
                    color = SomnColors.MutedText,
                    fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                    fontSize = SomnTypographyRoles.Metadata.fontSize
                )
            }
        }
    )
}

private fun formatTime(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
