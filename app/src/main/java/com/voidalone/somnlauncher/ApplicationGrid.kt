package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first

@Composable
internal fun ApplicationGrid(
    state: LauncherState,
    applicationIconLoader: ApplicationIconLoader,
    applications: ApplicationsState,
    projectedApps: List<LauncherApp>,
    compact: Boolean,
    softGrid: Boolean,
    gridState: LazyGridState,
    surface: LauncherSurface,
    viewportRegistry: ApplicationsViewportRegistry,
    viewportOwner: ApplicationsViewportOwner,
    viewportEnabled: Boolean,
    viewportEnvironmentIdentity: Any,
    viewportTouchActive: Boolean,
    viewportTouchEpoch: Long,
    layoutIdentity: Any,
    fadeClippedEdges: Boolean,
    onAppItemAction: (LauncherApp, AppItemAction) -> Unit
) {
    val projection = ApplicationsProjectionIdentity.of(projectedApps.map(LauncherApp::componentKey))
    val measurement = state.applicationsViewportMeasurementIdentity(surface)
    val generation = remember(
        projection, measurement, layoutIdentity, viewportEnabled, viewportEnvironmentIdentity
    ) { ApplicationsViewportGeneration.next() }
    // Only use layoutInfo once the grid for this generation has actually been placed.
    var placedSize by remember(generation) { mutableStateOf<IntSize?>(null) }
    val selectedKey = applications.selectedComponentKey
    val itemFill = state.appsItemFills[surface]
    val selectionIdentity = selectedKey to projection
    val navigation = applications.navigationRequest
    var acknowledgedNavigation by remember(viewportOwner, surface) { mutableStateOf(navigation) }
    var acknowledgedTouchEpoch by remember(viewportOwner, surface) {
        mutableStateOf(viewportTouchEpoch)
    }
    var touchSuppressedSelection by remember(viewportOwner, surface) {
        mutableStateOf<Pair<String?, ApplicationsProjectionIdentity>?>(null)
    }

    DisposableEffect(viewportRegistry, viewportOwner, surface, generation) {
        if (viewportEnabled) viewportRegistry.activate(surface, viewportOwner, generation)
        onDispose { viewportRegistry.deactivate(surface, viewportOwner, generation) }
    }
    LaunchedEffect(viewportRegistry, viewportOwner, surface, generation, gridState) {
        if (!viewportEnabled) return@LaunchedEffect
        snapshotFlow {
            gridState.layoutInfo.takeIf { it.matchesPlacement(placedSize, projection) }
                ?.let { ApplicationsGridGeometry(generation, projection, measurement, it.maxSpan) }
        }.collect { viewportRegistry.publishGrid(surface, viewportOwner, generation, it) }
    }

    fun selectionStillCurrent() =
        selectionStillMatches(state, surface, selectedKey, projection, navigation) &&
            state.appsDrawerLayouts[surface] == AppsDrawerLayout.RAIL_GRID &&
            state.applicationsViewportMeasurementIdentity(surface) == measurement

    var revealStaged by remember(selectionIdentity, navigation, generation, placedSize) {
        mutableStateOf(false)
    }
    SideEffect {
        if (navigation !is ApplicationsNavigationRequest.RevealGridSelection ||
            navigation === acknowledgedNavigation ||
            !viewportEnabled || viewportTouchActive || acknowledgedTouchEpoch != viewportTouchEpoch ||
            gridState.isScrollInProgress
        ) return@SideEffect

        val layout = gridState.layoutInfo
        if (!layout.matchesPlacement(placedSize, projection) || !selectionStillCurrent()) return@SideEffect
        val item = layout.visibleItemsInfo.firstOrNull { it.key == selectedKey } ?: return@SideEffect
        val target = layout.targetRowOffset(item, navigation.verticalDirection)
        // Stage selection and viewport together, just as with list centering.
        if ((item.offset.y > target && gridState.canScrollForward) ||
            (item.offset.y < target && gridState.canScrollBackward)
        ) {
            gridState.requestScrollToItem(item.index, -target)
        }
        revealStaged = true
        touchSuppressedSelection = null
        acknowledgedNavigation = navigation
    }

    LaunchedEffect(selectionIdentity, navigation, generation, placedSize, viewportTouchEpoch, gridState) {
        val pending = navigation.takeUnless { it === acknowledgedNavigation }
        if (acknowledgedTouchEpoch != viewportTouchEpoch || viewportTouchActive) {
            acknowledgedTouchEpoch = viewportTouchEpoch
            touchSuppressedSelection = selectionIdentity
            // Do not interrupt a drag or re-reveal an old selection when touch ends.
            if (viewportTouchActive || pending !is ApplicationsNavigationRequest.ResetToTop) {
                acknowledgedNavigation = navigation
                return@LaunchedEffect
            }
        }
        if (!viewportEnabled) {
            acknowledgedNavigation = navigation
            return@LaunchedEffect
        }
        if (revealStaged) return@LaunchedEffect
        if (pending == null && touchSuppressedSelection == selectionIdentity) return@LaunchedEffect
        val index = projection.componentKeys.indexOf(selectedKey)
        if (index < 0) return@LaunchedEffect
        val layout = snapshotFlow { gridState.layoutInfo }
            .first { it.matchesPlacement(placedSize, projection) }
        if (!selectionStillCurrent()) return@LaunchedEffect

        if (pending is ApplicationsNavigationRequest.ResetToTop) {
            if (pending.projection != projection) return@LaunchedEffect
            if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0 ||
                gridState.isScrollInProgress
            ) gridState.scrollToItem(0)
        } else {
            val direction = (pending as? ApplicationsNavigationRequest.RevealGridSelection)?.verticalDirection
            val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (item == null) {
                val row = index / layout.maxSpan
                val crossedCenter = when (direction) {
                    LauncherCommand.DOWN -> row > layout.visibleItemsInfo.maxOf { it.row }
                    LauncherCommand.UP -> row < layout.visibleItemsInfo.minOf { it.row }
                    else -> false
                }
                gridState.scrollToItem(index)
                if (!selectionStillCurrent()) return@LaunchedEffect
                if (crossedCenter) {
                    val landed = gridState.layoutInfo
                    val destination = landed.visibleItemsInfo.firstOrNull { it.key == selectedKey }
                    if (destination != null) {
                        val target = applicationsCenteredRowOffset(
                            landed.viewportStartOffset, landed.viewportEndOffset, landed.rowHeight(destination)
                        )
                        val delta = destination.offset.y - target
                        if (delta != 0) gridState.scrollBy(delta.toFloat())
                    }
                }
            } else {
                val delta = item.offset.y - layout.targetRowOffset(item, direction)
                if (delta != 0) gridState.scrollBy(delta.toFloat())
            }
        }
        touchSuppressedSelection = null
        acknowledgedNavigation = navigation
    }

    key(generation) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            modifier = Modifier.fillMaxSize()
                .onGloballyPositioned { placedSize = it.size }
                .then(if (fadeClippedEdges) Modifier.fadeClippedGridEdges(gridState) else Modifier),
            state = gridState,
            contentPadding = PaddingValues(SomnSpacing.Standard),
            horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Standard),
            verticalArrangement = Arrangement.spacedBy(SomnSpacing.Standard)
        ) {
            items(projectedApps, key = LauncherApp::componentKey) { app ->
                key(app.user) {
                    ApplicationTile(
                        app, applicationIconLoader, compact, softGrid, itemFill, app.componentKey == selectedKey
                    ) {
                        onAppItemAction(app, it)
                    }
                }
            }
        }
    }
}

private fun LazyGridLayoutInfo.rowHeight(item: LazyGridItemInfo): Int =
    visibleItemsInfo.fold(item.size.height) { height, candidate ->
        if (candidate.row == item.row) maxOf(height, candidate.size.height) else height
    }

private fun LazyGridLayoutInfo.targetRowOffset(item: LazyGridItemInfo, direction: LauncherCommand?): Int =
    applicationsGridRowTargetOffset(
        viewportStartOffset, viewportEndOffset, item.offset.y, rowHeight(item), direction
    )

private fun Modifier.fadeClippedGridEdges(state: LazyGridState): Modifier = drawWithCache {
    val fadeDepth = 14.dp.toPx().coerceAtMost(size.height)
    val bottomFadeStart = size.height - fadeDepth
    val topMask = Brush.verticalGradient(
        listOf(Color.Black, Color.Transparent),
        startY = 0f,
        endY = fadeDepth
    )
    val bottomMask = Brush.verticalGradient(
        listOf(Color.Transparent, Color.Black),
        startY = bottomFadeStart,
        endY = size.height
    )
    val bounds = Rect(Offset.Zero, size)
    val paint = Paint()
    onDrawWithContent {
        val layout = state.layoutInfo
        val start = layout.viewportStartOffset
        val end = layout.viewportEndOffset
        val clippedTop = if (state.canScrollBackward) {
            layout.visibleItemsInfo.firstOrNull {
                it.row >= 0 && it.offset.y < start && it.offset.y + it.size.height > start
            }
        } else null
        val clippedBottom = if (state.canScrollForward) {
            layout.visibleItemsInfo.firstOrNull {
                it.row >= 0 && it.offset.y < end && it.offset.y + it.size.height > end
            }
        } else null
        if ((clippedTop == null && clippedBottom == null) || fadeDepth <= 0f) {
            drawContent()
        } else {
            // Only erase grid pixels, leaving the drawer surface and wallpaper beneath untouched.
            val canvas = drawContext.canvas
            canvas.saveLayer(bounds, paint)
            try {
                drawContent()
                if (clippedTop != null) {
                    val visibleHeight = clippedTop.offset.y + clippedTop.size.height - start
                    val height = minOf(fadeDepth, visibleHeight.toFloat())
                    drawRect(topMask, size = Size(size.width, height), blendMode = BlendMode.DstOut)
                }
                if (clippedBottom != null) {
                    val top = maxOf(bottomFadeStart, size.height - (end - clippedBottom.offset.y))
                    drawRect(
                        bottomMask,
                        topLeft = Offset(0f, top),
                        size = Size(size.width, size.height - top),
                        blendMode = BlendMode.DstOut
                    )
                }
            } finally {
                canvas.restore()
            }
        }
    }
}

private fun LazyGridLayoutInfo.matchesPlacement(
    placedSize: IntSize?,
    projection: ApplicationsProjectionIdentity
): Boolean = viewportSize == placedSize && viewportSize.width > 0 && viewportSize.height > 0 &&
    maxSpan > 0 && totalItemsCount == projection.size && visibleItemsInfo.isNotEmpty() &&
    visibleItemsInfo.all {
        projection.componentKeys.getOrNull(it.index) == it.key &&
            it.row == it.index / maxSpan && it.column == it.index % maxSpan
    }

@Composable
private fun ApplicationTile(
    app: LauncherApp,
    applicationIconLoader: ApplicationIconLoader,
    compact: Boolean,
    softGrid: Boolean,
    itemFill: AppsItemFill,
    selected: Boolean,
    onAction: (AppItemAction) -> Unit
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                itemFill.itemColor(colors.raisedPanel, colors.selection, grid = true, selected = selected),
                appearance.itemShape
            )
            .border(
                if (selected) SomnBorderTokens.StandardWidth else SomnBorderTokens.NoWidth,
                if (selected) colors.focusBorder else Color.Transparent,
                appearance.itemShape
            )
            .appItemActions(selected, onAction)
            .padding(SomnSpacing.Standard),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SomnSpacing.Small)
    ) {
        val rowIconSize = SomnApplicationRowTokens.iconSize(compact)
        // Spend the space from the second label line on a larger icon.
        val iconSize = if (softGrid) rowIconSize + 20.dp else rowIconSize
        ApplicationIcon(app, applicationIconLoader, iconSize)
        Text(
            app.label,
            modifier = Modifier.fillMaxWidth(),
            color = if (selected) colors.primaryText else colors.listText,
            fontFamily = if (softGrid) FontFamily.SansSerif else SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            letterSpacing = if (softGrid) 0.sp else TextUnit.Unspecified,
            textAlign = TextAlign.Center,
            minLines = if (softGrid) 1 else 2,
            maxLines = if (softGrid) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
