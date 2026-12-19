package com.voidalone.somnlauncher

import androidx.compose.ui.unit.Dp
import java.util.concurrent.atomic.AtomicLong

data class ApplicationsViewportGeneration(val value: Long) {
    companion object {
        val INITIAL = ApplicationsViewportGeneration(0)
        private val nextValue = AtomicLong(1)

        fun next(): ApplicationsViewportGeneration =
            ApplicationsViewportGeneration(nextValue.getAndIncrement())
    }
}

class ApplicationsViewportOwner internal constructor(
    internal val token: Any,
    internal val lease: Long
)

/** Exact ordered identity of the rendered Applications projection. */
class ApplicationsProjectionIdentity private constructor(componentKeys: List<String>) {
    val componentKeys: List<String> = componentKeys.toList()
    val size: Int get() = componentKeys.size

    override fun equals(other: Any?): Boolean =
        other is ApplicationsProjectionIdentity && componentKeys == other.componentKeys

    override fun hashCode(): Int = componentKeys.hashCode()

    override fun toString(): String = "ApplicationsProjectionIdentity($componentKeys)"

    companion object {
        fun of(componentKeys: List<String>) =
            ApplicationsProjectionIdentity(componentKeys)
    }
}

internal data class ApplicationsViewportMeasurementIdentity(
    val query: String,
    val catalog: List<LauncherApp>,
    val collection: String?,
    val folderPickerPosition: AppsFolderPickerPosition,
    val shellInset: Dp,
    val adaptiveStripLabel: Boolean = false
)

internal fun LauncherState.applicationsViewportMeasurementIdentity(
    surface: LauncherSurface
): ApplicationsViewportMeasurementIdentity {
    val applications = applicationsState(surface)
    return ApplicationsViewportMeasurementIdentity(
        query = applications.query,
        catalog = apps,
        collection = applications.folderName.takeIf { applications.folderSearch == null },
        folderPickerPosition = appsFolderPickerPositions[surface],
        shellInset = effectiveShellInset(surface),
        adaptiveStripLabel = appsFolderPickerPositions[surface] == AppsFolderPickerPosition.BOTTOM_STRIP &&
            folderStripStyles[surface] == FolderStripStyle.ADAPTIVE_DOTS
    )
}

internal data class ApplicationsGridGeometry(
    val generation: ApplicationsViewportGeneration,
    val projection: ApplicationsProjectionIdentity,
    val measurement: ApplicationsViewportMeasurementIdentity,
    val columns: Int
)

/** Grid navigation is row-major and never wraps at a horizontal edge. */
internal fun applicationsGridDestination(
    index: Int,
    count: Int,
    columns: Int,
    command: LauncherCommand
): Int? {
    if (columns <= 0 || index !in 0 until count) return null
    val column = index % columns
    return when (command) {
        LauncherCommand.LEFT -> (index - 1).takeIf { column > 0 }
        LauncherCommand.RIGHT -> (index + 1).takeIf { column < columns - 1 && it < count }
        LauncherCommand.UP -> (index - columns).takeIf { it >= 0 }
        LauncherCommand.DOWN -> if (index / columns < (count - 1) / columns) {
            index + columns.coerceAtMost(count - 1 - index)
        } else {
            null
        }
        else -> null
    }
}

data class ApplicationsVisibleRow(
    val componentKey: String,
    val index: Int,
    val offset: Int,
    val size: Int
)

/** Target leading-edge position; a row too tall to center starts at the viewport edge. */
internal fun applicationsCenteredRowOffset(viewportStart: Int, viewportEnd: Int, rowSize: Int): Int =
    viewportStart + (viewportEnd - viewportStart - rowSize).coerceAtLeast(0) / 2

/** The cursor can travel up to center; only push the viewport in the direction of travel. */
internal fun applicationsGridRowTargetOffset(
    viewportStart: Int,
    viewportEnd: Int,
    rowTop: Int,
    rowSize: Int,
    verticalDirection: LauncherCommand?
): Int {
    val lastFullyVisibleTop = (viewportEnd - rowSize).coerceAtLeast(viewportStart)
    val centeredTop = applicationsCenteredRowOffset(viewportStart, viewportEnd, rowSize)
    return when (verticalDirection) {
        LauncherCommand.DOWN -> rowTop.coerceIn(viewportStart, centeredTop)
        LauncherCommand.UP -> rowTop.coerceIn(centeredTop, lastFullyVisibleTop)
        else -> rowTop.coerceIn(viewportStart, lastFullyVisibleTop)
    }
}

/** A measured content edge limits travel; an offscreen edge cannot clamp a near-row glide. */
internal fun applicationsGridClampedScroll(delta: Int, available: Int?): Int {
    if (available == null) return delta
    val room = available.coerceAtLeast(0)
    return delta.coerceIn(-room, room)
}

data class ApplicationsViewportLayoutEvidence(
    val generation: ApplicationsViewportGeneration,
    val width: Int,
    val height: Int
)

data class ApplicationsViewportObservation(
    val generation: ApplicationsViewportGeneration,
    val projectionIdentity: ApplicationsProjectionIdentity,
    val viewportStartOffset: Int,
    val viewportEndOffset: Int,
    val visibleRows: List<ApplicationsVisibleRow>,
    val isScrollInProgress: Boolean
) {
    val viewportExtent: Int get() = viewportEndOffset - viewportStartOffset
}

fun applicationsViewportObservation(
    expectedProjection: ApplicationsProjectionIdentity,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    totalItemsCount: Int,
    visibleRows: List<ApplicationsVisibleRow>,
    isScrollInProgress: Boolean,
    generation: ApplicationsViewportGeneration = ApplicationsViewportGeneration.INITIAL
): ApplicationsViewportObservation? {
    if (viewportEndOffset <= viewportStartOffset ||
        totalItemsCount != expectedProjection.size
    ) {
        return null
    }
    if (visibleRows.any { row ->
            row.size <= 0 ||
                row.index !in expectedProjection.componentKeys.indices ||
                expectedProjection.componentKeys[row.index] != row.componentKey
        }
    ) {
        return null
    }
    return ApplicationsViewportObservation(
        generation = generation,
        projectionIdentity = expectedProjection,
        viewportStartOffset = viewportStartOffset,
        viewportEndOffset = viewportEndOffset,
        visibleRows = visibleRows.toList(),
        isScrollInProgress = isScrollInProgress
    )
}

fun applicationsCurrentViewportObservation(
    expectedProjection: ApplicationsProjectionIdentity,
    generation: ApplicationsViewportGeneration,
    layoutEvidence: ApplicationsViewportLayoutEvidence?,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    totalItemsCount: Int,
    visibleRows: List<ApplicationsVisibleRow>,
    isScrollInProgress: Boolean,
    isTouchActive: Boolean
): ApplicationsViewportObservation? {
    val evidence = layoutEvidence ?: return null
    if (evidence.generation != generation ||
        evidence.width <= 0 ||
        evidence.height <= 0 ||
        viewportEndOffset - viewportStartOffset != evidence.height ||
        isScrollInProgress ||
        isTouchActive
    ) {
        return null
    }
    return applicationsViewportObservation(
        expectedProjection = expectedProjection,
        viewportStartOffset = viewportStartOffset,
        viewportEndOffset = viewportEndOffset,
        totalItemsCount = totalItemsCount,
        visibleRows = visibleRows,
        isScrollInProgress = false,
        generation = generation
    )
}

enum class ApplicationsViewportDirection { LEFT, RIGHT }

data class ApplicationsViewportLanding(
    val firstVisibleIndex: Int,
    val scrollOffset: Int,
    val selectedComponentKey: String
)

fun applicationsViewportLanding(
    expectedProjection: ApplicationsProjectionIdentity,
    observation: ApplicationsViewportObservation?,
    selectedComponentKey: String?,
    direction: ApplicationsViewportDirection
): ApplicationsViewportLanding? {
    if (observation == null ||
        observation.projectionIdentity != expectedProjection ||
        observation.isScrollInProgress
    ) {
        return null
    }
    val selectedIndex = expectedProjection.componentKeys.indexOf(selectedComponentKey)
    if (selectedIndex < 0) return null

    val intersecting = observation.visibleRows.filter { row ->
        rowEnd(row) > observation.viewportStartOffset.toLong() &&
            row.offset < observation.viewportEndOffset
    }
    val first = intersecting.minByOrNull(ApplicationsVisibleRow::index) ?: return null
    val fullRowCount = intersecting.count { row ->
        row.offset >= observation.viewportStartOffset &&
            rowEnd(row) <= observation.viewportEndOffset
    }
    // The Apps LazyColumn has uniform rows with no spacing or content padding.
    val rowSize = first.size.toLong()
    val extent = observation.viewportExtent.toLong()
    val currentTop = first.index * rowSize + observation.viewportStartOffset - first.offset
    val jumpRows = (fullRowCount / 2).coerceAtLeast(1)
    val deltaRows = if (direction == ApplicationsViewportDirection.RIGHT) jumpRows else -jumpRows
    val lastTop = (expectedProjection.size * rowSize - extent).coerceAtLeast(0)
    val top = (currentTop + deltaRows * rowSize).coerceIn(0, lastTop)
    if (top == currentTop) return null
    // A touch scroll can leave the selection behind; then start from the visible midpoint.
    val anchorIndex = if (intersecting.any { it.index == selectedIndex }) {
        selectedIndex
    } else {
        ((currentTop + extent / 2) / rowSize).toInt()
    }
    val destinationIndex = (anchorIndex + deltaRows).coerceIn(expectedProjection.componentKeys.indices)
    return ApplicationsViewportLanding(
        firstVisibleIndex = (top / rowSize).toInt(),
        scrollOffset = (top % rowSize).toInt(),
        selectedComponentKey = expectedProjection.componentKeys[destinationIndex]
    )
}

sealed interface ApplicationsSelectionReveal {
    data object None : ApplicationsSelectionReveal
    data class ScrollBy(val pixels: Int) : ApplicationsSelectionReveal
    data class ScrollToItem(val index: Int) : ApplicationsSelectionReveal
    data class AlignStart(val index: Int) : ApplicationsSelectionReveal
}

data class ApplicationsRevealTrigger(
    val selectedComponentKey: String?,
    val projectionIdentity: ApplicationsProjectionIdentity,
    val layoutIdentity: Any
)

fun applicationsSelectionReveal(
    expectedProjection: ApplicationsProjectionIdentity,
    observation: ApplicationsViewportObservation?,
    selectedComponentKey: String?
): ApplicationsSelectionReveal {
    if (observation == null ||
        observation.projectionIdentity != expectedProjection ||
        observation.isScrollInProgress
    ) {
        return ApplicationsSelectionReveal.None
    }
    val selectedIndex = expectedProjection.componentKeys.indexOf(selectedComponentKey)
    if (selectedIndex < 0) return ApplicationsSelectionReveal.None
    val row = observation.visibleRows.firstOrNull {
        it.index == selectedIndex && it.componentKey == selectedComponentKey
    } ?: return ApplicationsSelectionReveal.ScrollToItem(selectedIndex)
    val rowEnd = rowEnd(row)
    if (row.size > observation.viewportExtent) {
        return ApplicationsSelectionReveal.AlignStart(selectedIndex)
    }
    if (row.offset >= observation.viewportStartOffset &&
        rowEnd <= observation.viewportEndOffset.toLong()
    ) {
        return ApplicationsSelectionReveal.None
    }
    if (rowEnd <= observation.viewportStartOffset ||
        row.offset >= observation.viewportEndOffset
    ) {
        return ApplicationsSelectionReveal.ScrollToItem(selectedIndex)
    }
    return if (row.offset < observation.viewportStartOffset) {
        ApplicationsSelectionReveal.ScrollBy(row.offset - observation.viewportStartOffset)
    } else {
        ApplicationsSelectionReveal.ScrollBy(
            (rowEnd - observation.viewportEndOffset).toInt()
        )
    }
}

private fun rowEnd(row: ApplicationsVisibleRow): Long =
    row.offset.toLong() + row.size.toLong()

/**
 * Process-local viewport slots. Activating a replacement owner invalidates the old measurement;
 * stale owners cannot publish or clear the replacement.
 */
class ApplicationsViewportRegistry {
    private data class OwnerAuthority(
        val token: Any,
        val lease: Long
    )

    private data class Slot(
        val owner: ApplicationsViewportOwner,
        val generation: ApplicationsViewportGeneration,
        val observation: ApplicationsViewportObservation?,
        val gridGeometry: ApplicationsGridGeometry? = null
    )

    private val nextOwnerLease = AtomicLong(1)
    private val authorities = mutableMapOf<LauncherSurface, OwnerAuthority>()
    private val slots = mutableMapOf<LauncherSurface, Slot>()

    @Synchronized
    fun registerOwner(
        surface: LauncherSurface,
        token: Any = Any()
    ): ApplicationsViewportOwner {
        val owner = ApplicationsViewportOwner(token, nextOwnerLease.getAndIncrement())
        authorities[surface] = OwnerAuthority(owner.token, owner.lease)
        slots.remove(surface)
        return owner
    }

    @Synchronized
    fun unregisterOwner(surface: LauncherSurface, owner: ApplicationsViewportOwner) {
        if (!isAuthoritative(surface, owner)) return
        authorities.remove(surface)
        slots.remove(surface)
    }

    @Synchronized
    fun activate(surface: LauncherSurface, owner: ApplicationsViewportOwner) {
        if (!isAuthoritative(surface, owner)) return
        if (slots[surface]?.owner === owner) return
        slots[surface] = Slot(owner, ApplicationsViewportGeneration.INITIAL, null)
    }

    @Synchronized
    fun activate(
        surface: LauncherSurface,
        owner: ApplicationsViewportOwner,
        generation: ApplicationsViewportGeneration
    ) {
        if (!isAuthoritative(surface, owner)) return
        val slot = slots[surface]
        if (slot?.owner === owner && slot.generation == generation) return
        slots[surface] = Slot(owner, generation, null)
    }

    @Synchronized
    fun publish(
        surface: LauncherSurface,
        owner: ApplicationsViewportOwner,
        observation: ApplicationsViewportObservation?,
        generation: ApplicationsViewportGeneration =
            observation?.generation ?: ApplicationsViewportGeneration.INITIAL
    ) {
        val slot = slots[surface] ?: return
        if (slot.owner !== owner || slot.generation != generation) return
        slots[surface] = slot.copy(observation = observation)
    }

    @Synchronized
    internal fun publishGrid(
        surface: LauncherSurface,
        owner: ApplicationsViewportOwner,
        generation: ApplicationsViewportGeneration,
        geometry: ApplicationsGridGeometry?
    ) {
        val slot = slots[surface] ?: return
        if (slot.owner !== owner || slot.generation != generation) return
        slots[surface] = slot.copy(gridGeometry = geometry?.takeIf {
            it.generation == generation && it.columns > 0
        })
    }

    @Synchronized
    fun invalidate(
        surface: LauncherSurface,
        owner: ApplicationsViewportOwner,
        generation: ApplicationsViewportGeneration
    ): Boolean {
        val slot = slots[surface] ?: return false
        if (slot.owner !== owner || slot.generation != generation) return false
        slots[surface] = slot.copy(observation = null)
        return true
    }

    @Synchronized
    fun invalidate(surface: LauncherSurface, owner: ApplicationsViewportOwner) {
        val slot = slots[surface] ?: return
        if (slot.owner !== owner) return
        slots[surface] = slot.copy(observation = null)
    }

    @Synchronized
    fun deactivate(surface: LauncherSurface, owner: ApplicationsViewportOwner) {
        if (slots[surface]?.owner === owner) slots.remove(surface)
    }

    @Synchronized
    fun deactivate(
        surface: LauncherSurface,
        owner: ApplicationsViewportOwner,
        generation: ApplicationsViewportGeneration
    ) {
        val slot = slots[surface]
        if (slot?.owner === owner && slot.generation == generation) slots.remove(surface)
    }

    /** Process topology authority uses this when a logical surface itself changes validity. */
    @Synchronized
    fun invalidateSurface(surface: LauncherSurface) {
        slots.remove(surface)
    }

    @Synchronized
    fun current(
        surface: LauncherSurface,
        expectedProjection: ApplicationsProjectionIdentity
    ): ApplicationsViewportObservation? =
        slots[surface]?.observation?.takeIf {
            it.projectionIdentity == expectedProjection &&
                it.generation == slots[surface]?.generation
        }

    @Synchronized
    internal fun currentGridColumns(
        surface: LauncherSurface,
        expectedProjection: ApplicationsProjectionIdentity,
        expectedMeasurement: ApplicationsViewportMeasurementIdentity
    ): Int? = slots[surface]?.let { slot ->
        slot.gridGeometry?.takeIf {
            it.generation == slot.generation &&
                it.projection == expectedProjection &&
                it.measurement == expectedMeasurement
        }?.columns
    }

    /** A second press must wait for the landing's layout publication, not reuse the old rows. */
    @Synchronized
    fun consume(surface: LauncherSurface, observation: ApplicationsViewportObservation) {
        val slot = slots[surface] ?: return
        if (slot.observation === observation) slots[surface] = slot.copy(observation = null)
    }

    private fun isAuthoritative(
        surface: LauncherSurface,
        owner: ApplicationsViewportOwner
    ): Boolean {
        val authority = authorities[surface] ?: return false
        return authority.token === owner.token && authority.lease == owner.lease
    }
}
