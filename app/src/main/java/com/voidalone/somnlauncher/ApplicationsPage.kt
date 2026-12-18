package com.voidalone.somnlauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first

@Composable
internal fun ApplicationsPage(
    state: LauncherState,
    applicationIconLoader: ApplicationIconLoader,
    viewportRegistry: ApplicationsViewportRegistry,
    viewportOwner: ApplicationsViewportOwner,
    listState: LazyListState,
    gridState: LazyGridState,
    viewportEnabled: Boolean,
    viewportEnvironmentIdentity: Any,
    viewportTouchActive: Boolean,
    viewportTouchEpoch: Long,
    surface: LauncherSurface,
    onAppItemAction: (LauncherApp, AppItemAction) -> Unit,
    onActivate: () -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleFocus: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearchTouch: () -> Unit,
    onConsumeImeRequest: (Long) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit,
    menuOpen: Boolean
) {
    val applications = state.applicationsState(surface)
    val projectedApps = state.projectedApps(surface)
    val configuration = LocalConfiguration.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val drawerLayout = state.appsDrawerLayouts[surface]
        val softGrid = drawerLayout == AppsDrawerLayout.RAIL_GRID &&
            state.launcherThemes[surface] == LauncherTheme.SOFT
        val selectionPanel = state.appsSelectionPanels[surface]
        val pickerPlacement = state.appsFolderPickerPositions[surface].resolve(
            drawerLayout, fitsRail = maxWidth >= 320.dp
        )
        val wide = maxWidth >= SomnDensityTokens.WideBreakpoint
        val compact = maxHeight < SomnDensityTokens.CompactHeightBreakpoint
        val layoutIdentity = listOf(
            drawerLayout,
            selectionPanel,
            pickerPlacement,
            maxWidth,
            maxHeight,
            configuration.orientation,
            configuration.densityDpi,
            configuration.fontScale
        )
        val results: @Composable (Modifier) -> Unit = { modifier ->
            ApplicationsResultsFrame(
                state = state,
                applications = applications,
                resultCount = projectedApps.size,
                compact = compact,
                softGrid = softGrid,
                showFoldersButton = pickerPlacement == AppsFolderPickerPlacement.HEADER_BUTTON,
                showCollectionStrip = pickerPlacement == AppsFolderPickerPlacement.BOTTOM_STRIP,
                modifier = modifier,
                surface = surface,
                onRetryDiscovery = onRetryDiscovery,
                onQueryChange = onQueryChange,
                onSearchTouch = onSearchTouch,
                onConsumeImeRequest = onConsumeImeRequest,
                onTextInputActiveChanged = onTextInputActiveChanged,
                menuOpen = menuOpen
            ) {
                if (drawerLayout == AppsDrawerLayout.RAIL_GRID) {
                    ApplicationGrid(
                        state, applicationIconLoader, applications, projectedApps, compact, softGrid,
                        gridState, surface, viewportRegistry, viewportOwner, viewportEnabled,
                        viewportEnvironmentIdentity, viewportTouchActive, viewportTouchEpoch,
                        layoutIdentity,
                        fadeClippedEdges = softGrid && pickerPlacement == AppsFolderPickerPlacement.BOTTOM_STRIP,
                        onAppItemAction = onAppItemAction
                    )
                } else {
                    ApplicationList(
                        state, applicationIconLoader, applications, projectedApps, compact,
                        listState, surface, viewportRegistry, viewportOwner, viewportEnabled,
                        viewportEnvironmentIdentity, viewportTouchActive, viewportTouchEpoch,
                        layoutIdentity, onAppItemAction
                    )
                }
            }
        }
        AppsResultsPresentation(
            state = state,
            surface = surface,
            selectionPanel = selectionPanel,
            wide = wide,
            onActivate = onActivate,
            onOptions = { state.toggleAppContextMenu(surface) },
            onToggleFocus = onToggleFocus
        ) { modifier ->
            when (pickerPlacement) {
                AppsFolderPickerPlacement.SIDE_RAIL ->
                    Row(modifier, horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Standard)) {
                        AppsCollectionRail(state, surface, applications)
                        results(Modifier.weight(1f).fillMaxHeight())
                    }
                AppsFolderPickerPlacement.BOTTOM_STRIP,
                AppsFolderPickerPlacement.HEADER_BUTTON -> results(modifier)
            }
        }
    }
}

/** All drawer layouts share the same selection controls. */
@Composable
private fun AppsResultsPresentation(
    state: LauncherState,
    surface: LauncherSurface,
    selectionPanel: AppsSelectionPanel,
    wide: Boolean,
    onActivate: () -> Unit,
    onOptions: () -> Unit,
    onToggleFocus: () -> Unit,
    results: @Composable (Modifier) -> Unit
) {
    if (selectionPanel == AppsSelectionPanel.HIDDEN) {
        results(Modifier.fillMaxSize())
    } else if (selectionPanel.showsInspector(wide)) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Panel)
        ) {
            results(Modifier.weight(1.6f).fillMaxHeight())
            SelectionPane(
                state,
                surface,
                Modifier.weight(1f).fillMaxHeight(),
                onActivate,
                onOptions,
                onToggleFocus
            )
        }
    } else {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(SomnSpacing.Standard)
        ) {
            results(Modifier.weight(1f).fillMaxWidth())
            CompactSelectionBar(state, surface, onActivate, onOptions)
        }
    }
}

@Composable
private fun AppsCollectionRail(
    state: LauncherState,
    surface: LauncherSurface,
    applications: ApplicationsState
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val activeFolder = applications.folderName.takeIf { applications.folderSearch == null }
    LazyColumn(
        Modifier
            .width(88.dp)
            .fillMaxHeight()
            .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
            .background(colors.raisedPanel, appearance.panelShape)
            .then(if (appearance.panelShape != RectangleShape) Modifier.clip(appearance.panelShape) else Modifier)
            .selectableGroup()
    ) {
        item(key = 1) {
            AppsCollectionItem(
                "All Apps", activeFolder == null,
                onSelect = { state.touchChooseAppCollection(surface, null) }
            )
        }
        items(state.appFolders, key = AppFolder::name) { folder ->
            AppsCollectionItem(
                folder.name, activeFolder == folder.name,
                onSelect = { state.touchChooseAppCollection(surface, folder.name) },
                onOptions = { state.touchOpenAppFolderActions(surface, folder.name) }
            )
        }
    }
}

@Composable
private fun AppsCollectionStrip(
    state: LauncherState,
    surface: LauncherSurface,
    applications: ApplicationsState
) {
    val folders = state.appFolders
    val plainLabels = state.launcherThemes[surface] == LauncherTheme.SOFT
    val activeFolder = applications.folderName.takeIf { applications.folderSearch == null }
    val selectedIndex = folders.indexOfFirst { it.name == activeFolder } + 1
    val stripState = rememberLazyListState()
    LaunchedEffect(activeFolder, selectedIndex) {
        val layout = snapshotFlow { stripState.layoutInfo }.first {
            it.totalItemsCount > selectedIndex && it.viewportEndOffset > it.viewportStartOffset
        }
        val item = layout.visibleItemsInfo.firstOrNull {
            it.index == selectedIndex && it.key == (activeFolder ?: 1)
        }
        if (item == null || item.offset < layout.viewportStartOffset ||
            item.offset + item.size > layout.viewportEndOffset
        ) {
            stripState.scrollToItem(selectedIndex)
        }
    }
    LazyRow(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = SomnSpacing.Compact, vertical = SomnSpacing.Small)
            .height(SomnDensityTokens.ChromeTouchTarget)
            .selectableGroup(),
        state = stripState,
        horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Standard, Alignment.CenterHorizontally)
    ) {
        item(key = 1) {
            AppsCollectionItem(
                "All Apps", activeFolder == null, chip = true, plainLabel = plainLabels,
                onSelect = { state.touchChooseAppCollection(surface, null) }
            )
        }
        items(folders, key = AppFolder::name) { folder ->
            AppsCollectionItem(
                folder.name, activeFolder == folder.name, chip = true, plainLabel = plainLabels,
                onSelect = { state.touchChooseAppCollection(surface, folder.name) },
                onOptions = { state.touchOpenAppFolderActions(surface, folder.name) }
            )
        }
    }
}

@Composable
private fun AppsCollectionItem(
    label: String,
    selected: Boolean,
    chip: Boolean = false,
    plainLabel: Boolean = false,
    onSelect: () -> Unit,
    onOptions: (() -> Unit)? = null
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val size = if (chip) {
        Modifier.widthIn(min = SomnDensityTokens.ChromeTouchTarget, max = 180.dp)
            .fillMaxHeight()
    } else {
        Modifier.fillMaxWidth().heightIn(min = SomnDensityTokens.ChromeTouchTarget)
    }
    val chrome = if (plainLabel) Modifier else Modifier
        .background(
            when {
                selected -> colors.selection
                chip -> colors.raisedPanel
                else -> Color.Transparent
            },
            appearance.itemShape
        )
        .border(
            if (selected || chip) SomnBorderTokens.StandardWidth else SomnBorderTokens.NoWidth,
            when {
                selected -> colors.focusBorder
                chip -> colors.border
                else -> Color.Transparent
            },
            appearance.itemShape
        )
    Box(
        size
            .then(chrome)
            .semantics { this.selected = selected }
            .combinedClickable(
                interactionSource = null,
                indication = somnItemIndication(),
                role = Role.Tab,
                onLongClickLabel = if (onOptions != null) "Folder options" else null,
                onLongClick = onOptions,
                onClick = onSelect
            )
            .mouseItemClicks(onPrimaryClick = onSelect, onSecondaryClick = onOptions)
            .padding(
                horizontal = if (chip) SomnSpacing.Panel else SomnSpacing.Compact,
                vertical = if (chip) 0.dp else SomnSpacing.Compact
            ),
        contentAlignment = if (chip) Alignment.Center else Alignment.CenterStart
    ) {
        Text(
            label,
            color = when {
                selected -> colors.accent
                plainLabel -> colors.mutedText
                else -> colors.listText
            },
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize,
            maxLines = if (chip) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
        if (plainLabel && selected) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = SomnSpacing.ActionVertical)
                    .size(width = 20.dp, height = 2.dp)
                    .background(colors.accent, appearance.itemShape)
            )
        }
    }
}

@Composable
private fun ApplicationList(
    state: LauncherState,
    applicationIconLoader: ApplicationIconLoader,
    applications: ApplicationsState,
    projectedApps: List<LauncherApp>,
    compact: Boolean,
    listState: LazyListState,
    surface: LauncherSurface,
    viewportRegistry: ApplicationsViewportRegistry,
    viewportOwner: ApplicationsViewportOwner,
    viewportEnabled: Boolean,
    viewportEnvironmentIdentity: Any,
    viewportTouchActive: Boolean,
    viewportTouchEpoch: Long,
    layoutIdentity: Any,
    onAppItemAction: (LauncherApp, AppItemAction) -> Unit
) {
    val projectionIdentity = ApplicationsProjectionIdentity.of(
        projectedApps.map(LauncherApp::componentKey)
    )
    val selectedComponentKey = applications.selectedComponentKey
    val itemFill = state.appsItemFills[surface]
    val navigationRequest = applications.navigationRequest
    val selectionIdentity = selectedComponentKey to projectionIdentity
    val measurementIdentity = state.applicationsViewportMeasurementIdentity(surface)
    val measurementGeneration = remember(
        projectionIdentity,
        measurementIdentity,
        layoutIdentity,
        viewportEnabled,
        viewportEnvironmentIdentity
    ) {
        ApplicationsViewportGeneration.next()
    }
    var layoutEvidence by remember(measurementGeneration) {
        mutableStateOf<ApplicationsListLayoutEvidence?>(null)
    }
    var acknowledgedTouchEpoch by remember(viewportOwner, surface) {
        mutableStateOf(viewportTouchEpoch)
    }
    var acknowledgedNavigation by remember(viewportOwner, surface) {
        mutableStateOf(navigationRequest)
    }
    var touchSuppressedSelection by remember(viewportOwner, surface) {
        mutableStateOf<Pair<String?, ApplicationsProjectionIdentity>?>(null)
    }
    DisposableEffect(
        measurementGeneration,
        viewportEnabled,
        viewportRegistry,
        viewportOwner,
        surface
    ) {
        if (viewportEnabled) {
            viewportRegistry.activate(
                surface,
                viewportOwner,
                measurementGeneration
            )
        } else {
            viewportRegistry.deactivate(surface, viewportOwner)
        }
        onDispose {
            if (viewportEnabled) {
                viewportRegistry.deactivate(
                    surface,
                    viewportOwner,
                    measurementGeneration
                )
            }
        }
    }
    LaunchedEffect(
        measurementGeneration,
        viewportEnabled,
        viewportTouchEpoch,
        viewportRegistry,
        viewportOwner,
        surface,
        listState
    ) {
        if (!viewportEnabled) {
            viewportRegistry.invalidate(surface, viewportOwner, measurementGeneration)
            return@LaunchedEffect
        }
        snapshotFlow {
            ApplicationsPublicationSnapshot(
                viewport = listState.applicationsViewportSnapshot(),
                layoutEvidence = layoutEvidence,
                touchActive = viewportTouchActive
            )
        }.collect { snapshot ->
            val observation = snapshot.currentObservation(
                projectionIdentity,
                measurementGeneration
            )
            viewportRegistry.publish(
                surface,
                viewportOwner,
                observation,
                measurementGeneration
            )
        }
    }
    val revealTrigger = ApplicationsRevealTrigger(
        selectedComponentKey = selectedComponentKey,
        projectionIdentity = projectionIdentity,
        layoutIdentity = layoutIdentity to layoutEvidence?.placement
    )
    fun selectionStillCurrent() = selectionStillMatches(
        state, surface, selectedComponentKey, projectionIdentity, navigationRequest
    ) && state.appsDrawerLayouts[surface] != AppsDrawerLayout.RAIL_GRID &&
        state.applicationsViewportMeasurementIdentity(surface) == measurementIdentity

    // Stage known destinations while applying the highlight change, before layout.
    // Centering needs a measured row; a page jump already carries an exact scroll position.
    var scrollStaged by remember(revealTrigger, navigationRequest, measurementGeneration) {
        mutableStateOf(false)
    }
    SideEffect {
        if (navigationRequest === acknowledgedNavigation ||
            !viewportEnabled || viewportTouchActive || acknowledgedTouchEpoch != viewportTouchEpoch ||
            !selectionStillCurrent()
        ) return@SideEffect
        if (navigationRequest !is ApplicationsNavigationRequest.CenterSelection &&
            (navigationRequest !is ApplicationsNavigationRequest.LandViewport ||
                navigationRequest.generation != measurementGeneration)
        ) return@SideEffect

        val observation = ApplicationsPublicationSnapshot(
            viewport = listState.applicationsViewportSnapshot(),
            layoutEvidence = layoutEvidence,
            touchActive = false
        ).currentObservation(projectionIdentity, measurementGeneration) ?: return@SideEffect
        if (navigationRequest is ApplicationsNavigationRequest.LandViewport) {
            val landing = navigationRequest.landing
            listState.requestScrollToItem(landing.firstVisibleIndex, landing.scrollOffset)
        } else {
            val row = observation.visibleRows.firstOrNull { it.componentKey == selectedComponentKey }
                ?: return@SideEffect
            val centeredOffset = applicationsCenteredRowOffset(
                observation.viewportStartOffset, observation.viewportEndOffset, row.size
            )
            if (row.offset != centeredOffset) listState.requestScrollToItem(row.index, -centeredOffset)
        }
        scrollStaged = true
        touchSuppressedSelection = null
        acknowledgedNavigation = navigationRequest
    }
    LaunchedEffect(
        revealTrigger,
        navigationRequest,
        measurementGeneration,
        viewportTouchEpoch,
        viewportEnabled,
        surface,
        listState
    ) {
        val pendingNavigation = navigationRequest.takeIf { it !== acknowledgedNavigation }
        if (acknowledgedTouchEpoch != viewportTouchEpoch || viewportTouchActive) {
            acknowledgedTouchEpoch = viewportTouchEpoch
            touchSuppressedSelection = selectionIdentity
            // Touch wins while active. Back can still land if touch-up and Back share a frame.
            if (viewportTouchActive || pendingNavigation !is ApplicationsNavigationRequest.ResetToTop) {
                acknowledgedNavigation = navigationRequest
                return@LaunchedEffect
            }
        }
        if (!viewportEnabled) {
            acknowledgedNavigation = navigationRequest
            return@LaunchedEffect
        }
        if (scrollStaged) return@LaunchedEffect
        val centerSelection = pendingNavigation is ApplicationsNavigationRequest.CenterSelection
        val viewportLanding = (pendingNavigation as? ApplicationsNavigationRequest.LandViewport)
            ?.takeIf { it.generation == measurementGeneration }?.landing
        if (pendingNavigation is ApplicationsNavigationRequest.ResetToTop) {
            if (pendingNavigation.projection != projectionIdentity || !selectionStillCurrent()) {
                return@LaunchedEffect
            }
            // At rest at the top there is nothing to invalidate or scroll.
            val needsScroll = listState.firstVisibleItemIndex != 0 ||
                listState.firstVisibleItemScrollOffset != 0 || listState.isScrollInProgress
            if (needsScroll && viewportRegistry.invalidate(surface, viewportOwner, measurementGeneration)) {
                listState.scrollToItem(0, 0)
            }
            touchSuppressedSelection = null
            acknowledgedNavigation = navigationRequest
            return@LaunchedEffect
        }
        // A layout-only update after touch must not reveal the old selection again.
        if (!centerSelection && viewportLanding == null &&
            touchSuppressedSelection == selectionIdentity
        ) return@LaunchedEffect
        touchSuppressedSelection = null
        val observation = snapshotFlow {
            ApplicationsPublicationSnapshot(
                viewport = listState.applicationsViewportSnapshot(),
                layoutEvidence = layoutEvidence,
                touchActive = viewportTouchActive
            ).currentObservation(projectionIdentity, measurementGeneration)
        }.first { it != null } ?: return@LaunchedEffect
        if (!selectionStillCurrent()) return@LaunchedEffect
        if (viewportLanding != null) {
            listState.scrollToItem(viewportLanding.firstVisibleIndex, viewportLanding.scrollOffset)
            acknowledgedNavigation = navigationRequest
            return@LaunchedEffect
        }
        if (centerSelection) {
            val index = projectionIdentity.componentKeys.indexOf(selectedComponentKey)
            if (index < 0) return@LaunchedEffect
            // Jump only when needed, then center using the row's actual measured size.
            // Non-animated scrolling lets rapid repeats converge on the latest selection.
            if (observation.visibleRows.none { it.index == index }) {
                listState.scrollToItem(index)
                if (!selectionStillCurrent()) return@LaunchedEffect
            }
            val layout = listState.layoutInfo
            val row = layout.visibleItemsInfo.firstOrNull {
                it.index == index && it.key == selectedComponentKey
            } ?: return@LaunchedEffect
            val centeredOffset = applicationsCenteredRowOffset(
                layout.viewportStartOffset, layout.viewportEndOffset, row.size
            )
            val delta = row.offset - centeredOffset
            if (delta != 0) listState.scrollBy(delta.toFloat())
            acknowledgedNavigation = navigationRequest
            return@LaunchedEffect
        }
        when (
            val reveal = applicationsSelectionReveal(
                projectionIdentity,
                observation,
                selectedComponentKey
            )
        ) {
            ApplicationsSelectionReveal.None -> Unit
            is ApplicationsSelectionReveal.ScrollBy ->
                listState.scrollBy(reveal.pixels.toFloat())
            is ApplicationsSelectionReveal.ScrollToItem ->
                listState.scrollToItem(reveal.index)
            is ApplicationsSelectionReveal.AlignStart ->
                listState.scrollToItem(reveal.index, 0)
        }
    }
    key(measurementGeneration) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { coordinates ->
                    val position = coordinates.positionInRoot()
                    layoutEvidence = ApplicationsListLayoutEvidence(
                        generation = measurementGeneration,
                        width = coordinates.size.width,
                        height = coordinates.size.height,
                        x = position.x,
                        y = position.y
                    )
                },
            state = listState
        ) {
            items(projectedApps, key = LauncherApp::componentKey) { app ->
                val catalogIndex = state.apps.indexOfFirst {
                    it.componentKey == app.componentKey
                }.coerceAtLeast(0)
                key(app.user) {
                    ApplicationRow(
                        app = app,
                        applicationIconLoader = applicationIconLoader,
                        catalogIndex = catalogIndex,
                        isSelected = app.componentKey == applications.selectedComponentKey,
                        itemFill = itemFill,
                        compact = compact,
                        compactDisambiguator = if (
                            compact && projectedApps.count {
                                it.label.equals(app.label, ignoreCase = true) &&
                                    it.packageName == app.packageName
                            } > 1
                        ) {
                            app.component.shortClassName.removePrefix(".")
                        } else {
                            null
                        },
                        onAppItemAction = onAppItemAction
                    )
                }
            }
        }
    }
}

@Composable
private fun ApplicationsResultsFrame(
    state: LauncherState,
    applications: ApplicationsState,
    resultCount: Int,
    compact: Boolean,
    softGrid: Boolean,
    showFoldersButton: Boolean,
    showCollectionStrip: Boolean,
    modifier: Modifier,
    surface: LauncherSurface,
    onRetryDiscovery: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearchTouch: () -> Unit,
    onConsumeImeRequest: (Long) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit,
    menuOpen: Boolean,
    results: @Composable () -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val backdropRendered = LocalSomnBackdropRendered.current
    val frame = appearance.resultsWallpaperAlpha?.let { alpha ->
        modifier
            .clip(appearance.panelShape)
            .background(appearance.panel(backdropRendered, alpha))
    } ?: if (showCollectionStrip) {
        modifier.background(colors.panel, appearance.panelShape)
    } else {
        modifier
    }
    val frameBorder = if (softGrid) colors.border.copy(alpha = 0.45f) else colors.border
    Column(frame.border(SomnBorderTokens.StandardWidth, frameBorder, appearance.panelShape)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ApplicationSearch(
                modifier = Modifier.weight(1f),
                applications = applications,
                resultCount = resultCount,
                totalCount = if (applications.query.isEmpty()) resultCount else state.apps.size,
                compact = compact,
                softGrid = softGrid,
                onQueryChange = onQueryChange,
                onSearchTouch = onSearchTouch,
                onConsumeImeRequest = onConsumeImeRequest,
                onTextInputActiveChanged = onTextInputActiveChanged,
                inputSuspended = menuOpen
            )
        }
        if (showFoldersButton) {
            val collectionLabel = when {
                applications.folderSearch != null -> "All Apps (search)"
                else -> applications.folderName ?: "All Apps"
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = SomnDensityTokens.ChromeTouchTarget)
                    .background(colors.raisedPanel)
                    .clickable { state.browseAppFolders(surface) }
                    .padding(
                        horizontal = SomnSpacing.Panel,
                        vertical = if (compact) {
                            SomnDensityTokens.CompactListHeaderVertical
                        } else {
                            SomnDensityTokens.ListHeaderVertical
                        }
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Folders: $collectionLabel",
                    modifier = Modifier.weight(1f),
                    color = colors.accent,
                    fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                    fontSize = SomnTypographyRoles.Metadata.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.loading && state.apps.isEmpty() ->
                    MessagePanel("SCANNING CURRENT USER…", colors.attention)
                state.error != null && state.apps.isEmpty() ->
                    MessagePanel(
                        "ERROR // ${state.error} • TOUCH / A TO RETRY",
                        colors.error,
                        onRetryDiscovery
                    )
                resultCount == 0 && applications.folderName != null &&
                    applications.folderSearch == null ->
                    MessagePanel("NO AVAILABLE APPS IN THIS FOLDER", colors.mutedText)
                state.apps.isEmpty() ->
                    MessagePanel("NO LAUNCHABLE APPLICATIONS FOUND", colors.mutedText)
                resultCount == 0 ->
                    MessagePanel("NO APPLICATIONS MATCH THIS SEARCH", colors.mutedText)
                else -> results()
            }
        }
        if (showCollectionStrip) {
            AppsCollectionStrip(state, surface, applications)
        }
    }
}

private data class ApplicationsViewportSnapshot(
    val viewportStartOffset: Int,
    val viewportEndOffset: Int,
    val totalItemsCount: Int,
    val visibleRows: List<RawApplicationsVisibleRow>,
    val isScrollInProgress: Boolean
)

private data class ApplicationsPublicationSnapshot(
    val viewport: ApplicationsViewportSnapshot,
    val layoutEvidence: ApplicationsListLayoutEvidence?,
    val touchActive: Boolean
)

private data class ApplicationsListLayoutEvidence(
    val generation: ApplicationsViewportGeneration,
    val width: Int,
    val height: Int,
    val x: Float,
    val y: Float
) {
    val placement: ApplicationsListPlacement
        get() = ApplicationsListPlacement(width, height, x, y)
}

private data class ApplicationsListPlacement(
    val width: Int,
    val height: Int,
    val x: Float,
    val y: Float
)

private data class RawApplicationsVisibleRow(
    val componentKey: String?,
    val index: Int,
    val offset: Int,
    val size: Int
)

private fun LazyListState.applicationsViewportSnapshot(): ApplicationsViewportSnapshot {
    val layout = layoutInfo
    return ApplicationsViewportSnapshot(
        viewportStartOffset = layout.viewportStartOffset,
        viewportEndOffset = layout.viewportEndOffset,
        totalItemsCount = layout.totalItemsCount,
        visibleRows = layout.visibleItemsInfo.map { item ->
            RawApplicationsVisibleRow(
                componentKey = item.key as? String,
                index = item.index,
                offset = item.offset,
                size = item.size
            )
        },
        isScrollInProgress = isScrollInProgress
    )
}

private fun ApplicationsPublicationSnapshot.currentObservation(
    projectionIdentity: ApplicationsProjectionIdentity,
    generation: ApplicationsViewportGeneration
): ApplicationsViewportObservation? {
    val evidence = layoutEvidence ?: return null
    val rows = viewport.visibleRows.mapNotNull { row ->
        row.componentKey?.let {
            ApplicationsVisibleRow(it, row.index, row.offset, row.size)
        }
    }
    if (rows.size != viewport.visibleRows.size) return null
    return applicationsCurrentViewportObservation(
        expectedProjection = projectionIdentity,
        generation = generation,
        layoutEvidence = ApplicationsViewportLayoutEvidence(
            generation = evidence.generation,
            width = evidence.width,
            height = evidence.height
        ),
        viewportStartOffset = viewport.viewportStartOffset,
        viewportEndOffset = viewport.viewportEndOffset,
        totalItemsCount = viewport.totalItemsCount,
        visibleRows = rows,
        isScrollInProgress = viewport.isScrollInProgress,
        isTouchActive = touchActive
    )
}

internal fun selectionStillMatches(
    state: LauncherState,
    surface: LauncherSurface,
    selectedComponentKey: String?,
    projectionIdentity: ApplicationsProjectionIdentity,
    navigationRequest: ApplicationsNavigationRequest?
): Boolean {
    if (state.space(surface) != SpaceId.APPLICATIONS ||
        (surface == LauncherSurface.SECONDARY && !state.secondaryInteractive)
    ) return false
    val current = state.applicationsState(surface)
    return current.selectedComponentKey == selectedComponentKey &&
        current.navigationRequest === navigationRequest &&
        ApplicationsProjectionIdentity.of(
            state.projectedApps(surface).map(LauncherApp::componentKey)
        ) == projectionIdentity
}

@Composable
private fun ApplicationRow(
    app: LauncherApp,
    applicationIconLoader: ApplicationIconLoader,
    catalogIndex: Int,
    isSelected: Boolean,
    itemFill: AppsItemFill,
    compact: Boolean,
    compactDisambiguator: String?,
    onAppItemAction: (LauncherApp, AppItemAction) -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SomnApplicationRowTokens.minimumHeight(compact))
            .background(
                itemFill.itemColor(colors.raisedPanel, colors.selection, grid = false, selected = isSelected),
                appearance.itemShape
            )
            .border(
                if (isSelected) SomnBorderTokens.StandardWidth else SomnBorderTokens.NoWidth,
                if (isSelected) colors.focusBorder else Color.Transparent,
                appearance.itemShape
            )
            .appItemActions(isSelected) { onAppItemAction(app, it) }
            .padding(
                horizontal = SomnSpacing.Comfortable,
                vertical = if (compact) {
                    SomnDensityTokens.CompactListRowVertical
                } else {
                    SomnDensityTokens.ListRowVertical
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (isSelected) "▶" else " ",
            color = colors.accent,
            fontFamily = SomnTypographyRoles.MonospaceBody.fontFamily
        )
        Text(
            (catalogIndex + 1).toString().padStart(3, '0'),
            Modifier.padding(horizontal = SomnSpacing.Standard),
            color = if (isSelected) colors.attention else colors.mutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
        ApplicationIcon(
            app = app,
            applicationIconLoader = applicationIconLoader,
            iconSize = SomnApplicationRowTokens.iconSize(compact)
        )
        Spacer(Modifier.width(SomnSpacing.Comfortable))
        Column(Modifier.weight(1f)) {
            Text(
                if (compactDisambiguator == null) app.label
                else "${app.label} · $compactDisambiguator",
                color = if (isSelected) colors.primaryText else colors.listText,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!compact) {
                Text(
                    app.component.flattenToShortString(),
                    color = colors.mutedText,
                    fontFamily = SomnTypographyRoles.TinyMetadata.fontFamily,
                    fontSize = SomnTypographyRoles.TinyMetadata.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun ApplicationIcon(
    app: LauncherApp,
    applicationIconLoader: ApplicationIconLoader,
    iconSize: androidx.compose.ui.unit.Dp
) {
    val globalCacheEpoch = applicationIconLoader.globalCacheEpoch
    val targetSizePx = with(LocalDensity.current) { iconSize.roundToPx() }
    val densityDpi = LocalConfiguration.current.densityDpi
    val requestIdentity = applicationIconLoader.requestIdentity(app, targetSizePx, densityDpi)

    // A new keyed group creates null state during this composition, before replacement I/O starts.
    key(requestIdentity, globalCacheEpoch) {
        ApplicationIconRequest(app, applicationIconLoader, iconSize, requestIdentity)
    }
}

@Composable
private fun ApplicationIconRequest(
    app: LauncherApp,
    applicationIconLoader: ApplicationIconLoader,
    iconSize: androidx.compose.ui.unit.Dp,
    requestIdentity: ApplicationIconCacheKey
) {
    var bitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(Unit) {
        bitmap = applicationIconLoader.load(app, requestIdentity)
    }
    val renderedBitmap = bitmap
    if (renderedBitmap == null) {
        val appearance = LocalSomnAppearance.current
        Box(
            Modifier
                .size(iconSize)
                .background(appearance.colors.raisedPanel, appearance.itemShape)
                .border(SomnBorderTokens.StandardWidth, appearance.colors.border, appearance.itemShape)
        )
    } else {
        Image(
            bitmap = renderedBitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun SelectionPane(
    state: LauncherState,
    surface: LauncherSurface,
    modifier: Modifier,
    onActivate: () -> Unit,
    onOptions: () -> Unit,
    onToggleFocus: () -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val panel = appearance.panel(LocalSomnBackdropRendered.current, configuredAlpha = 0.94f)
    val app = state.selectedApp(surface)
    Column(
        modifier
            .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
            .background(panel, appearance.panelShape)
            .padding(SomnSpacing.Panel)
    ) {
        Text(
            "SELECTION",
            color = colors.accent,
            fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
            fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
        )
        Spacer(Modifier.height(SomnSpacing.Compact))
        Text(
            app?.label ?: "Nothing selected",
            color = colors.primaryText,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            app?.component?.flattenToShortString() ?: "—",
            color = colors.mutedText,
            fontFamily = SomnTypographyRoles.SmallMetadata.fontFamily,
            fontSize = SomnTypographyRoles.SmallMetadata.fontSize,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.weight(1f))
        ActionLine("OPEN", "A / ENTER", app != null, onActivate)
        ActionLine("OPTIONS", "SQUARE / SELECT", app != null, onOptions)
        ActionLine("LOGICAL FOCUS", "Y / F", true, onToggleFocus)
    }
}

@Composable
private fun CompactSelectionBar(
    state: LauncherState,
    surface: LauncherSurface,
    onActivate: () -> Unit,
    onOptions: () -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val panel = appearance.panel(LocalSomnBackdropRendered.current, configuredAlpha = 0.94f)
    val app = state.selectedApp(surface)
    Row(
        Modifier
            .fillMaxWidth()
            .border(SomnBorderTokens.StandardWidth, colors.border, appearance.panelShape)
            .background(panel, appearance.panelShape)
            .padding(SomnSpacing.Standard),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                app?.label ?: "Nothing selected",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                app?.component?.flattenToShortString() ?: "—",
                color = colors.mutedText,
                fontFamily = SomnTypographyRoles.TinyMetadata.fontFamily,
                fontSize = SomnTypographyRoles.TinyMetadata.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        CompactSelectionAction("OPTIONS", app != null, onOptions)
        Spacer(Modifier.width(SomnSpacing.Small))
        CompactSelectionAction("OPEN", app != null, onActivate)
    }
}

@Composable
private fun CompactSelectionAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Box(
        Modifier
            .border(SomnBorderTokens.StandardWidth, colors.compactActionBorder, appearance.itemShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = SomnSpacing.Spacious, vertical = SomnSpacing.Comfortable)
    ) {
        Text(
            label,
            color = if (enabled) colors.accent else colors.mutedText,
            fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
            fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
        )
    }
}
