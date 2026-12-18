package com.voidalone.somnlauncher

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlin.math.abs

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
    val appearance = LocalSomnAppearance.current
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

    val cursorFrame = remember(generation, gridState) { GridCursorFrame() }
    var glideInFlight by remember(generation, gridState) { mutableStateOf<GridGlide?>(null) }
    // Sample once per request; reading live offsets in composition would replan on every frame.
    val glide = remember(selectionIdentity, navigation, generation, placedSize, viewportTouchEpoch, viewportTouchActive) {
        val direction = (navigation as? ApplicationsNavigationRequest.RevealGridSelection)?.direction
        if (direction == null || navigation === acknowledgedNavigation || !viewportEnabled ||
            viewportTouchActive || acknowledgedTouchEpoch != viewportTouchEpoch ||
            (gridState.isScrollInProgress && glideInFlight == null)
        ) null else {
            val layout = gridState.layoutInfo
            if (layout.matchesPlacement(placedSize, projection)) {
                layout.planGlide(selectedKey, direction, cursorFrame.bounds, glideInFlight)
            } else null
        }
    }
    var glideFinished by remember(navigation, glide) { mutableStateOf(false) }
    var glideProgress by remember(navigation, glide) { mutableFloatStateOf(0f) }

    var revealStaged by remember(selectionIdentity, navigation, generation, placedSize) {
        mutableStateOf(false)
    }
    SideEffect {
        if (navigation !is ApplicationsNavigationRequest.RevealGridSelection ||
            navigation === acknowledgedNavigation || glide != null ||
            !viewportEnabled || viewportTouchActive || acknowledgedTouchEpoch != viewportTouchEpoch ||
            gridState.isScrollInProgress
        ) return@SideEffect

        val layout = gridState.layoutInfo
        if (!layout.matchesPlacement(placedSize, projection) || !selectionStillCurrent()) return@SideEffect
        val item = layout.visibleItemsInfo.firstOrNull { it.key == selectedKey } ?: return@SideEffect
        val target = layout.targetRowOffset(item, navigation.direction)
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

    LaunchedEffect(selectionIdentity, navigation, generation, placedSize, viewportTouchEpoch, viewportTouchActive, gridState) {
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
        if (glide != null && pending is ApplicationsNavigationRequest.RevealGridSelection &&
            selectionStillCurrent()
        ) {
            glideInFlight = glide
            try {
                // A new selection cancels this effect and plans from the current offset.
                val item = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == selectedKey }
                if (item != null) {
                    val distance = (item.offset.y - glide.rowTarget).toFloat()
                    val spec = tween<Float>(100, easing = LinearOutSlowInEasing)
                    if (distance == 0f) {
                        // A cursor-only glide shouldn't acquire the grid's touch-scroll lock.
                        animate(0f, 1f, animationSpec = spec) { progress, _ ->
                            glideProgress = progress
                        }
                    } else {
                        gridState.scroll {
                            var consumed = 0f
                            animate(0f, 1f, animationSpec = spec) { progress, _ ->
                                consumed += scrollBy(distance * progress - consumed)
                                glideProgress = progress
                            }
                        }
                    }
                }
                touchSuppressedSelection = null
                acknowledgedNavigation = navigation
            } finally {
                if (glideInFlight === glide) glideInFlight = null
                glideFinished = true
            }
            return@LaunchedEffect
        }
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
            val direction = (pending as? ApplicationsNavigationRequest.RevealGridSelection)?.direction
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
                .drawGridCursor(appearance, cursorFrame) {
                    if (glide != null && !glideFinished) lerp(glide.from, glide.to, glideProgress)
                    else gridState.layoutInfo.cursorBounds(selectedKey)
                }
                .then(if (fadeClippedEdges) Modifier.fadeClippedGridEdges(gridState) else Modifier),
            state = gridState,
            contentPadding = PaddingValues(SomnSpacing.Standard),
            horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Standard),
            verticalArrangement = Arrangement.spacedBy(SomnSpacing.Standard)
        ) {
            items(projectedApps, key = LauncherApp::componentKey) { app ->
                key(app.user) {
                    ApplicationTile(
                        app, applicationIconLoader, compact, softGrid, itemFill,
                        selected = app.componentKey == selectedKey
                    ) {
                        onAppItemAction(app, it)
                    }
                }
            }
        }
    }
}

// Keep the last drawn position, so a held/reversed input starts from the visible cursor,
// not from the previous request's (possibly unreached) destination.
private class GridCursorFrame(var bounds: Rect? = null)

private data class GridGlide(val row: Int, val rowTarget: Int, val from: Rect, val to: Rect)

private fun LazyGridLayoutInfo.planGlide(
    selectedKey: String?,
    direction: LauncherCommand,
    from: Rect?,
    previousGlide: GridGlide?
): GridGlide? {
    if (from == null) return null
    val item = visibleItemsInfo.firstOrNull { it.key == selectedKey } ?: return null
    val rowHeight = rowHeight(item)
    val target = if (direction == LauncherCommand.LEFT || direction == LauncherCommand.RIGHT) {
        // A side step may finish vertical movement already in flight, but never starts it.
        val carried = previousGlide?.takeIf { it.row == item.row }?.rowTarget
        if (carried == null && targetRowOffset(item, direction) != item.offset.y) return null
        carried ?: item.offset.y
    } else {
        targetRowOffset(item, direction)
    }
    val delta = item.offset.y - target
    // Keep distant recoveries immediate; animate normal travel, including at either end.
    val travelLimit = 2 * (rowHeight + mainAxisItemSpacing)
    if (rowHeight > viewportEndOffset - viewportStartOffset || abs(delta) > travelLimit) return null
    val edge = if (delta > 0) visibleItemsInfo.lastOrNull { it.index == totalItemsCount - 1 }
        else visibleItemsInfo.firstOrNull { it.index == 0 }
    val available = when {
        delta == 0 || edge == null -> null
        delta > 0 -> edge.offset.y + rowHeight(edge) + afterContentPadding - viewportEndOffset
        else -> -edge.offset.y
    }
    val clampedDelta = applicationsGridClampedScroll(delta, available)
    val rowTarget = item.offset.y - clampedDelta
    val to = cursorBounds(item, rowTarget)
    if ((clampedDelta == 0 && to == from) || abs(from.top - to.top) > travelLimit ||
        abs(from.left - to.left) > 2 * (item.size.width + mainAxisItemSpacing)
    ) return null
    return GridGlide(item.row, rowTarget, from, to)
}

private fun LazyGridLayoutInfo.cursorBounds(key: String?): Rect? =
    visibleItemsInfo.firstOrNull { it.key == key }?.let { cursorBounds(it, it.offset.y) }

private fun LazyGridLayoutInfo.cursorBounds(item: LazyGridItemInfo, rowTop: Int): Rect {
    val padding = -viewportStartOffset
    // Lazy item offsets exclude the content padding (the grid uses the same inset on all sides).
    return Rect(
        Offset((item.offset.x + padding).toFloat(), (rowTop + padding).toFloat()),
        Size(item.size.width.toFloat(), item.size.height.toFloat())
    )
}

private fun Modifier.drawGridCursor(
    appearance: SomnAppearance,
    frame: GridCursorFrame,
    cursorBounds: () -> Rect?
): Modifier = drawWithCache {
    val width = SomnBorderTokens.StandardWidth.toPx()
    val tint = appearance.colors.selection.copy(alpha = 0.28f)
    onDrawWithContent {
        drawContent()
        val bounds = cursorBounds()
        frame.bounds = bounds
        if (bounds == null || bounds.width <= width || bounds.height <= width) return@onDrawWithContent
        clipRect {
            translate(bounds.left + width / 2, bounds.top + width / 2) {
                val outline = appearance.itemShape.createOutline(
                    Size(bounds.width - width, bounds.height - width), layoutDirection, this
                )
                drawOutline(outline, tint)
                drawOutline(outline, appearance.colors.focusBorder, style = Stroke(width))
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
                itemFill.itemColor(colors.raisedPanel, colors.selection, grid = true, selected = false),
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
            color = colors.listText,
            fontFamily = if (softGrid) FontFamily.SansSerif else SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize,
            letterSpacing = if (softGrid) 0.sp else TextUnit.Unspecified,
            textAlign = TextAlign.Center,
            minLines = if (softGrid) 1 else 2,
            maxLines = if (softGrid) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
