package com.voidalone.somnlauncher

import androidx.compose.runtime.Composable

@Composable
fun LauncherScreen(
    state: LauncherState,
    applicationIconLoader: ApplicationIconLoader,
    surface: LauncherSurface,
    onSelectApplication: (String) -> Unit,
    onSelectAndActivateSetting: (Int) -> Unit,
    onActivate: () -> Unit,
    onSpaceChange: (SpaceId) -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleFocus: () -> Unit,
    onApplicationsQueryChange: (String) -> Unit,
    onSearchTouch: () -> Unit,
    onConsumeImeRequest: (Long) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit
) {
    LauncherShell(
        state = state,
        surface = surface,
        onSpaceChange = onSpaceChange
    ) {
        when (state.space(surface)) {
            SpaceId.AMBIENT -> AmbientPage()
            SpaceId.APPLICATIONS -> ApplicationsPage(
                state,
                applicationIconLoader,
                surface,
                onSelectApplication,
                onActivate,
                onRetryDiscovery,
                onToggleFocus,
                onApplicationsQueryChange,
                onSearchTouch,
                onConsumeImeRequest,
                onTextInputActiveChanged
            )
            SpaceId.SETTINGS -> SettingsPage(state, surface, onSelectAndActivateSetting)
        }
    }
}
