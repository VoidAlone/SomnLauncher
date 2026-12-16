package com.voidalone.somnlauncher

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable

@Composable
fun LauncherScreen(
    state: LauncherState,
    applicationIconLoader: ApplicationIconLoader,
    applicationsViewportRegistry: ApplicationsViewportRegistry,
    applicationsViewportOwner: ApplicationsViewportOwner,
    applicationsViewportHostActive: Boolean,
    applicationsViewportHostEpoch: Long,
    applicationsViewportTouchActive: Boolean,
    applicationsViewportTouchEpoch: Long,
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
    onTextInputActiveChanged: (Boolean) -> Unit,
    allowSystemWallpaper: Boolean = false
) {
    val applicationsListState = rememberLazyListState()
    LauncherShell(
        state = state,
        surface = surface,
        allowSystemWallpaper = allowSystemWallpaper,
        onSpaceChange = onSpaceChange
    ) {
        when (state.space(surface)) {
            SpaceId.AMBIENT -> AmbientPage()
            SpaceId.APPLICATIONS -> ApplicationsPage(
                state,
                applicationIconLoader,
                applicationsViewportRegistry,
                applicationsViewportOwner,
                applicationsListState,
                applicationsViewportHostActive &&
                    (surface == LauncherSurface.PRIMARY || state.secondaryInteractive),
                if (surface == LauncherSurface.SECONDARY) {
                    applicationsViewportHostEpoch to state.secondaryTopologyRevision
                } else {
                    applicationsViewportHostEpoch
                },
                applicationsViewportTouchActive,
                applicationsViewportTouchEpoch,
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
