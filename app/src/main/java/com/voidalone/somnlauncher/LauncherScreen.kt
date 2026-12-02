package com.voidalone.somnlauncher

import androidx.compose.runtime.Composable

@Composable
fun LauncherScreen(
    state: LauncherState,
    surface: LauncherSurface,
    onSelect: (Int) -> Unit,
    onSelectAndActivate: (Int) -> Unit,
    onActivate: () -> Unit,
    onPageChange: (PageId) -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleFocus: () -> Unit
) {
    LauncherShell(
        state = state,
        surface = surface,
        onPageChange = onPageChange
    ) {
        when (state.page(surface)) {
            PageId.HOME -> HomePage(state, surface, onSelectAndActivate)
            PageId.APPLICATIONS -> ApplicationsPage(
                state,
                surface,
                onSelect,
                onActivate,
                onRetryDiscovery,
                onToggleFocus
            )
            PageId.SETTINGS -> SettingsPage(state, surface, onSelectAndActivate)
        }
    }
}
