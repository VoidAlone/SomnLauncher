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
import androidx.compose.ui.Modifier

@Composable
internal fun SettingsPage(
    state: LauncherState,
    surface: LauncherSurface,
    onSelectAndActivate: (Int) -> Unit
) {
    val selected = state.selection(surface)
    ResponsiveTwoPane(
        firstWeight = 1.15f,
        secondWeight = 1f,
        first = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(SomnBorderTokens.StandardWidth, SomnColors.Border)
                    .background(SomnColors.Panel)
                    .padding(SomnSpacing.Screen)
            ) {
                Text(
                    "SHELL STATE",
                    color = SomnColors.Accent,
                    fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
                    fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
                )
                Spacer(Modifier.height(SomnSpacing.Comfortable))
                InfoLine("LOGICAL FOCUS", state.logicalFocus.name)
                InfoLine("SECONDARY DISPLAY", secondaryDisplayLabel(state))
                InfoLine("SECONDARY SURFACE", secondarySurfaceLabel(state))
                InfoLine("PRIMARY PAGE", state.page(LauncherSurface.PRIMARY).title)
                InfoLine("SECONDARY PAGE", state.page(LauncherSurface.SECONDARY).title)
                Spacer(Modifier.height(SomnSpacing.Panel))
                Text(
                    "Configuration persistence is pending. Page and selection state currently live for this launcher session.",
                    color = SomnColors.MutedText,
                    fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                    fontSize = SomnTypographyRoles.Metadata.fontSize
                )
            }
        },
        second = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(SomnBorderTokens.StandardWidth, SomnColors.Border)
                    .background(SomnColors.Panel)
                    .padding(SomnSpacing.Screen)
            ) {
                Text(
                    "ACTIONS",
                    color = SomnColors.Accent,
                    fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
                    fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
                )
                Spacer(Modifier.height(SomnSpacing.Compact))
                SelectableAction(
                    0,
                    selected,
                    "OPEN APPLICATIONS",
                    "Switch this surface",
                    onSelectAndActivate
                )
                if (state.diagnosticsAvailable) {
                    SelectableAction(
                        1,
                        selected,
                        "OPEN DIAGNOSTICS",
                        "Display and input probe",
                        onSelectAndActivate
                    )
                }
            }
        }
    )
}
