package com.voidalone.somnlauncher

import androidx.compose.runtime.Composable

@Composable
fun LauncherScreen(
    state: LauncherState,
    surface: LauncherSurface,
    onSelect: (Int) -> Unit,
    onSelectAndActivate: (Int) -> Unit,
    onActivate: () -> Unit,
    onSpaceChange: (SpaceId) -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleFocus: () -> Unit
) {
    LauncherShell(
        state = state,
        surface = surface,
        onSpaceChange = onSpaceChange
    ) {
        when (state.space(surface)) {
            SpaceId.AMBIENT -> HomePage(state, surface, onSelectAndActivate)
            SpaceId.APPLICATIONS -> ApplicationsPage(
                state,
                surface,
                onSelect,
                onActivate,
                onRetryDiscovery,
                onToggleFocus
            )
            SpaceId.SETTINGS -> SettingsPage(state, surface, onSelectAndActivate)
        }
    }
}
