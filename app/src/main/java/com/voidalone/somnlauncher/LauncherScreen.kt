package com.voidalone.somnlauncher

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable

@Composable
internal fun LauncherScreen(
    state: LauncherState,
    applicationIconLoader: ApplicationIconLoader,
    applicationsViewportRegistry: ApplicationsViewportRegistry,
    applicationsViewportOwner: ApplicationsViewportOwner,
    applicationsViewportHostActive: Boolean,
    applicationsViewportHostEpoch: Long,
    applicationsViewportTouchActive: Boolean,
    applicationsViewportTouchEpoch: Long,
    surface: LauncherSurface,
    onAppItemAction: (LauncherApp, AppItemAction) -> Unit,
    onSelectAndActivateSetting: (Int) -> Unit,
    onActivate: () -> Unit,
    onSpaceChange: (SpaceId) -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleFocus: () -> Unit,
    onApplicationsQueryChange: (String) -> Unit,
    onSearchTouch: () -> Unit,
    onConsumeImeRequest: (Long) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit,
    onAppContextAction: (AppContextAction) -> Unit,
    onAppFolderChoice: (AppFolderChoice) -> Unit,
    allowSystemWallpaper: Boolean = false,
    activityWindow: Boolean = true
) {
    val applicationsListState = rememberLazyListState()
    val applicationsGridState = rememberLazyGridState()
    val menu = state.appContextMenu?.takeIf { it.source == surface }
    val picker = state.appFolderPicker?.takeIf { it.surface == surface }
    LauncherShell(
        state = state,
        surface = surface,
        allowSystemWallpaper = allowSystemWallpaper,
        activityWindow = activityWindow,
        onSpaceChange = onSpaceChange,
        overlay = {
            if (menu != null) {
                AppContextOverlay(
                    menu = menu,
                    actions = state.appContextActions(),
                    isEnabled = state::appContextActionEnabled,
                    onAction = onAppContextAction,
                    onDismiss = { state.dismissAppContextMenu(surface) }
                )
            }
            if (picker != null) {
                AppFolderOverlay(
                    picker = picker,
                    folders = state.appFolders,
                    onDraftChange = {
                        val current = state.appFolderPicker
                        if (current?.surface == surface && !current.saving && current.draft != null) {
                            state.updateAppFolderPicker(current.copy(draft = it, error = null))
                        }
                    },
                    onTextInputActiveChanged = onTextInputActiveChanged,
                    onChoice = onAppFolderChoice,
                    onDismiss = {
                        if (state.appFolderPicker?.saving == false) state.dismissAppFolderPicker(surface)
                    }
                )
            }
        }
    ) {
        when (state.space(surface)) {
            SpaceId.AMBIENT -> AmbientPage()
            SpaceId.APPLICATIONS -> ApplicationsPage(
                state,
                applicationIconLoader,
                applicationsViewportRegistry,
                applicationsViewportOwner,
                applicationsListState,
                applicationsGridState,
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
                onAppItemAction,
                onActivate,
                onRetryDiscovery,
                onToggleFocus,
                onApplicationsQueryChange,
                onSearchTouch,
                onConsumeImeRequest,
                onTextInputActiveChanged,
                menuOpen = menu != null || picker != null
            )
            SpaceId.SETTINGS -> SettingsPage(state, surface, activityWindow, onSelectAndActivateSetting)
        }
    }
}
