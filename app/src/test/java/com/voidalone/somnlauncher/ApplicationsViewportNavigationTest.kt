package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ApplicationsViewportNavigationTest {
    @Test
    fun centersUsingActualRowHeightAndAlignsAnOversizedRowToTheStart() {
        assertEquals(76, applicationsCenteredRowOffset(0, 200, 48))
        assertEquals(56, applicationsCenteredRowOffset(-20, 180, 48))
        assertEquals(0, applicationsCenteredRowOffset(0, 48, 48))
        assertEquals(-20, applicationsCenteredRowOffset(-20, 30, 60))
    }

    @Test
    fun gridOnlyPushesTheViewportAfterCrossingCenterInTheDirectionOfTravel() {
        fun target(top: Int, direction: LauncherCommand?) =
            applicationsGridRowTargetOffset(-10, 190, top, 60, direction)

        assertEquals(20, target(20, LauncherCommand.DOWN))
        assertEquals(60, target(60, LauncherCommand.DOWN))
        assertEquals(60, target(100, LauncherCommand.DOWN))
        assertEquals(100, target(100, LauncherCommand.UP))
        assertEquals(60, target(20, LauncherCommand.UP))
        assertEquals(100, target(100, LauncherCommand.RIGHT)) // Horizontal navigation only reveals.
        assertEquals(130, target(155, null))
        assertEquals(-10, target(-25, null))
    }

    @Test
    fun gridGlideKeepsOnlyTheScrollAvailableAtEitherEnd() {
        assertEquals(19, applicationsGridClampedScroll(70, 19))
        assertEquals(-19, applicationsGridClampedScroll(-70, 19))
        assertEquals(0, applicationsGridClampedScroll(-70, 0))
        assertEquals(0, applicationsGridClampedScroll(70, -3))
        assertEquals(70, applicationsGridClampedScroll(70, null))
    }

    private val projection = identity(10)

    @Test
    fun viewportJumpsMoveByHalfTheFullRowsAndKeepSelectionAtItsHeight() {
        val longer = identity(15)
        val complete = observation(
            longer,
            0,
            40,
            rows = rows(2 to 0, 3 to 10, 4 to 20, 5 to 30)
        )
        val partialEdges = observation(
            longer,
            0,
            42,
            rows = rows(5 to -5, 6 to 5, 7 to 15, 8 to 25, 9 to 35)
        )

        assertEquals(
            ApplicationsViewportLanding(4, 0, "app-4"),
            applicationsViewportLanding(longer, complete, "app-2", ApplicationsViewportDirection.RIGHT)
        )
        assertEquals(
            ApplicationsViewportLanding(6, 5, "app-7"),
            applicationsViewportLanding(longer, partialEdges, "app-6", ApplicationsViewportDirection.RIGHT)
        )
        assertEquals(
            ApplicationsViewportLanding(4, 5, "app-7"),
            applicationsViewportLanding(longer, partialEdges, "app-8", ApplicationsViewportDirection.LEFT)
        )
        assertEquals(
            ApplicationsViewportLanding(6, 5, "app-10"),
            applicationsViewportLanding(longer, partialEdges, "app-9", ApplicationsViewportDirection.RIGHT)
        )
    }

    @Test
    fun offscreenSelectionJumpsFromViewportMidpointInEitherDirection() {
        val viewport = observation(
            projection, 0, 40, rows(3 to 0, 4 to 10, 5 to 20, 6 to 30)
        )
        assertEquals(
            ApplicationsViewportLanding(5, 0, "app-7"),
            applicationsViewportLanding(projection, viewport, "app-0", ApplicationsViewportDirection.RIGHT)
        )
        assertEquals(
            ApplicationsViewportLanding(1, 0, "app-3"),
            applicationsViewportLanding(projection, viewport, "app-9", ApplicationsViewportDirection.LEFT)
        )
    }

    @Test
    fun intersectingViewportWithNoFullRowUsesOneAndNoIntersectionDoesNothing() {
        val oversized = observation(
            projection,
            0,
            20,
            rows = listOf(ApplicationsVisibleRow("app-4", 4, -5, 30))
        )
        val outside = observation(
            projection,
            0,
            20,
            rows = listOf(ApplicationsVisibleRow("app-4", 4, 20, 10))
        )

        assertEquals(
            ApplicationsViewportLanding(5, 5, "app-5"),
            applicationsViewportLanding(
                projection,
                oversized,
                "app-4",
                ApplicationsViewportDirection.RIGHT
            )
        )
        assertNull(
            applicationsViewportLanding(
                projection,
                outside,
                "app-4",
                ApplicationsViewportDirection.RIGHT
            )
        )
        assertNull(
            applicationsViewportLanding(
                projection,
                observation(projection, 0, 20, emptyList()),
                "app-4",
                ApplicationsViewportDirection.RIGHT
            )
        )
    }

    @Test
    fun viewportLandingClampsAtBothEndsAndRequiresSelection() {
        val short = identity(2)
        val shortViewport = observation(short, 0, 50, rows(0 to 0, 1 to 10))
        val viewport = observation(projection, 0, 35, rows(6 to 0, 7 to 10, 8 to 20, 9 to 30))
        val end = observation(projection, 0, 35, rows(6 to -5, 7 to 5, 8 to 15, 9 to 25))
        val nearStart = observation(projection, 0, 35, rows(0 to -5, 1 to 5, 2 to 15, 3 to 25))
        assertNull(
            applicationsViewportLanding(short, shortViewport, "app-0", ApplicationsViewportDirection.RIGHT)
        )
        assertEquals(
            ApplicationsViewportLanding(6, 5, "app-9"),
            applicationsViewportLanding(projection, viewport, "app-9", ApplicationsViewportDirection.RIGHT)
        )
        assertEquals(
            ApplicationsViewportLanding(0, 0, "app-0"),
            applicationsViewportLanding(projection, nearStart, "app-1", ApplicationsViewportDirection.LEFT)
        )
        assertNull(
            applicationsViewportLanding(projection, end, "app-8", ApplicationsViewportDirection.RIGHT)
        )
        assertNull(
            applicationsViewportLanding(
                projection, observation(projection, 0, 35, rows(0 to 0, 1 to 10, 2 to 20, 3 to 30)),
                "app-1", ApplicationsViewportDirection.LEFT
            )
        )
        assertNull(
            applicationsViewportLanding(projection, viewport, null, ApplicationsViewportDirection.RIGHT)
        )
        assertNull(
            applicationsViewportLanding(projection, viewport, "missing", ApplicationsViewportDirection.RIGHT)
        )
    }

    @Test
    fun filteredStableKeysWorkButMismatchAndSameSizeReorderAreRejected() {
        val filtered = ApplicationsProjectionIdentity.of(listOf("alpha", "gamma", "omega"))
        val viewport = observation(
            filtered,
            0,
            20,
            listOf(
                ApplicationsVisibleRow("alpha", 0, 0, 10),
                ApplicationsVisibleRow("gamma", 1, 10, 10)
            )
        )
        assertEquals(
            ApplicationsViewportLanding(1, 0, "gamma"),
            applicationsViewportLanding(
                filtered,
                viewport,
                "alpha",
                ApplicationsViewportDirection.RIGHT
            )
        )

        val reordered = ApplicationsProjectionIdentity.of(listOf("gamma", "alpha", "omega"))
        assertNull(
            applicationsViewportLanding(
                reordered,
                viewport,
                "alpha",
                ApplicationsViewportDirection.RIGHT
            )
        )
        assertNull(
            applicationsViewportObservation(
                expectedProjection = reordered,
                viewportStartOffset = 0,
                viewportEndOffset = 20,
                totalItemsCount = 3,
                visibleRows = viewport!!.visibleRows,
                isScrollInProgress = false
            )
        )
    }

    @Test
    fun invalidEmptyAndScrollingMeasurementsDoNotJump() {
        assertNull(
            applicationsViewportObservation(
                projection,
                0,
                0,
                projection.size,
                emptyList(),
                false
            )
        )
        assertNull(
            applicationsViewportObservation(
                projection,
                0,
                20,
                projection.size - 1,
                emptyList(),
                false
            )
        )
        val scrolling = observation(
            projection,
            0,
            20,
            rows(0 to 0, 1 to 10),
            scrolling = true
        )
        assertNull(
            applicationsViewportLanding(
                projection,
                scrolling,
                "app-0",
                ApplicationsViewportDirection.RIGHT
            )
        )
    }

    @Test
    fun publicationRequiresCurrentLayoutGenerationAndIdleTouchState() {
        val generation = ApplicationsViewportGeneration.next()
        val staleGeneration = ApplicationsViewportGeneration.next()
        val visible = rows(0 to 0, 1 to 10)
        val currentEvidence = ApplicationsViewportLayoutEvidence(generation, 100, 20)

        assertNull(
            applicationsCurrentViewportObservation(
                projection,
                generation,
                ApplicationsViewportLayoutEvidence(staleGeneration, 100, 20),
                0,
                20,
                projection.size,
                visible,
                isScrollInProgress = false,
                isTouchActive = false
            )
        )
        assertNull(
            applicationsCurrentViewportObservation(
                projection,
                generation,
                currentEvidence,
                0,
                30,
                projection.size,
                visible,
                isScrollInProgress = false,
                isTouchActive = false
            )
        )
        assertNull(
            applicationsCurrentViewportObservation(
                projection,
                generation,
                currentEvidence,
                0,
                20,
                projection.size,
                visible,
                isScrollInProgress = false,
                isTouchActive = true
            )
        )
        assertNull(
            applicationsCurrentViewportObservation(
                projection,
                generation,
                currentEvidence,
                0,
                20,
                projection.size,
                visible,
                isScrollInProgress = true,
                isTouchActive = false
            )
        )
        assertEquals(
            generation,
            applicationsCurrentViewportObservation(
                projection,
                generation,
                currentEvidence,
                0,
                20,
                projection.size,
                visible,
                isScrollInProgress = false,
                isTouchActive = false
            )?.generation
        )
    }

    @Test
    fun revealTriggerIgnoresVisibleRowMovementButTracksSelectionProjectionAndLayout() {
        val base = ApplicationsRevealTrigger("app-0", projection, "layout-a")

        assertEquals(base, base.copy())
        assertEquals(false, base == base.copy(selectedComponentKey = "app-1"))
        assertEquals(false, base == base.copy(projectionIdentity = identity(9)))
        assertEquals(false, base == base.copy(layoutIdentity = "layout-b"))
    }

    @Test
    fun revealPolicyHandlesFullClippedOffscreenAndOversizedRows() {
        val full = observation(
            projection,
            0,
            30,
            listOf(ApplicationsVisibleRow("app-2", 2, 10, 10))
        )
        assertSame(
            ApplicationsSelectionReveal.None,
            applicationsSelectionReveal(projection, full, "app-2")
        )

        val topClipped = observation(
            projection,
            0,
            30,
            listOf(ApplicationsVisibleRow("app-2", 2, -4, 10))
        )
        assertEquals(
            ApplicationsSelectionReveal.ScrollBy(-4),
            applicationsSelectionReveal(projection, topClipped, "app-2")
        )

        val bottomClipped = observation(
            projection,
            0,
            30,
            listOf(ApplicationsVisibleRow("app-2", 2, 25, 10))
        )
        assertEquals(
            ApplicationsSelectionReveal.ScrollBy(5),
            applicationsSelectionReveal(projection, bottomClipped, "app-2")
        )
        assertEquals(
            ApplicationsSelectionReveal.ScrollToItem(2),
            applicationsSelectionReveal(
                projection,
                observation(projection, 0, 30, rows(0 to 0)),
                "app-2"
            )
        )
        assertEquals(
            ApplicationsSelectionReveal.AlignStart(2),
            applicationsSelectionReveal(
                projection,
                observation(
                    projection,
                    0,
                    30,
                    listOf(ApplicationsVisibleRow("app-2", 2, -5, 40))
                ),
                "app-2"
            )
        )
    }

    @Test
    fun registrySlotsAreIndependentOwnerSafeAndNullInvalidates() {
        val registry = ApplicationsViewportRegistry()
        val primaryOwner = registry.registerOwner(LauncherSurface.PRIMARY)
        val oldSecondaryOwner = registry.registerOwner(LauncherSurface.SECONDARY)
        val primary = observation(projection, 0, 20, rows(0 to 0))
        val secondary = observation(projection, 0, 40, rows(0 to 0, 1 to 10))

        registry.activate(LauncherSurface.PRIMARY, primaryOwner)
        registry.activate(LauncherSurface.SECONDARY, oldSecondaryOwner)
        registry.publish(LauncherSurface.PRIMARY, primaryOwner, primary)
        registry.publish(LauncherSurface.SECONDARY, oldSecondaryOwner, secondary)
        assertEquals(primary, registry.current(LauncherSurface.PRIMARY, projection))
        assertEquals(secondary, registry.current(LauncherSurface.SECONDARY, projection))
        assertNull(
            registry.current(
                LauncherSurface.PRIMARY,
                ApplicationsProjectionIdentity.of(
                    projection.componentKeys.toMutableList().apply {
                        this[0] = projection.componentKeys[1]
                        this[1] = projection.componentKeys[0]
                    }
                )
            )
        )

        val newSecondaryOwner = registry.registerOwner(LauncherSurface.SECONDARY)
        assertNull(registry.current(LauncherSurface.SECONDARY, projection))
        registry.activate(LauncherSurface.SECONDARY, oldSecondaryOwner)
        registry.publish(LauncherSurface.SECONDARY, oldSecondaryOwner, secondary)
        registry.deactivate(LauncherSurface.SECONDARY, oldSecondaryOwner)
        registry.unregisterOwner(LauncherSurface.SECONDARY, oldSecondaryOwner)
        assertNull(registry.current(LauncherSurface.SECONDARY, projection))

        registry.activate(LauncherSurface.SECONDARY, newSecondaryOwner)
        registry.publish(LauncherSurface.SECONDARY, newSecondaryOwner, secondary)
        assertEquals(secondary, registry.current(LauncherSurface.SECONDARY, projection))
        registry.publish(LauncherSurface.SECONDARY, oldSecondaryOwner, null)
        assertEquals(secondary, registry.current(LauncherSurface.SECONDARY, projection))
        registry.publish(LauncherSurface.SECONDARY, newSecondaryOwner, null)
        assertNull(registry.current(LauncherSurface.SECONDARY, projection))
        assertEquals(primary, registry.current(LauncherSurface.PRIMARY, projection))
    }

    @Test
    fun registryRejectsStaleGenerationAndInvalidatesTouchImmediately() {
        val registry = ApplicationsViewportRegistry()
        val owner = registry.registerOwner(LauncherSurface.PRIMARY)
        val first = ApplicationsViewportGeneration.next()
        val second = ApplicationsViewportGeneration.next()
        val firstObservation = observation(
            projection,
            0,
            20,
            rows(0 to 0),
            generation = first
        )
        val secondObservation = observation(
            projection,
            0,
            20,
            rows(0 to 0),
            generation = second
        )

        registry.activate(LauncherSurface.PRIMARY, owner)
        registry.activate(LauncherSurface.PRIMARY, owner, first)
        registry.publish(LauncherSurface.PRIMARY, owner, firstObservation, first)
        assertEquals(firstObservation, registry.current(LauncherSurface.PRIMARY, projection))

        registry.invalidate(LauncherSurface.PRIMARY, owner, first)
        assertNull(registry.current(LauncherSurface.PRIMARY, projection))

        registry.activate(LauncherSurface.PRIMARY, owner, second)
        registry.publish(LauncherSurface.PRIMARY, owner, firstObservation, first)
        assertNull(registry.current(LauncherSurface.PRIMARY, projection))
        registry.publish(LauncherSurface.PRIMARY, owner, secondObservation, second)
        assertEquals(secondObservation, registry.current(LauncherSurface.PRIMARY, projection))
    }

    @Test
    fun stoppedHostCannotPublishAndRestartRequiresFreshGenerationPublication() {
        val registry = ApplicationsViewportRegistry()
        val owner = registry.registerOwner(LauncherSurface.SECONDARY)
        val beforeStop = ApplicationsViewportGeneration.next()
        val afterRestart = ApplicationsViewportGeneration.next()
        val staleObservation = observation(
            projection,
            0,
            20,
            rows(0 to 0),
            generation = beforeStop
        )
        val resumedObservation = observation(
            projection,
            0,
            20,
            rows(0 to 0),
            generation = afterRestart
        )

        registry.activate(LauncherSurface.SECONDARY, owner, beforeStop)
        registry.publish(
            LauncherSurface.SECONDARY,
            owner,
            staleObservation,
            beforeStop
        )
        assertEquals(
            staleObservation,
            registry.current(LauncherSurface.SECONDARY, projection)
        )

        registry.deactivate(LauncherSurface.SECONDARY, owner)
        registry.publish(
            LauncherSurface.SECONDARY,
            owner,
            staleObservation,
            beforeStop
        )
        assertNull(registry.current(LauncherSurface.SECONDARY, projection))

        registry.activate(LauncherSurface.SECONDARY, owner, afterRestart)
        assertNull(registry.current(LauncherSurface.SECONDARY, projection))
        registry.publish(
            LauncherSurface.SECONDARY,
            owner,
            staleObservation,
            beforeStop
        )
        assertNull(registry.current(LauncherSurface.SECONDARY, projection))
        registry.publish(
            LauncherSurface.SECONDARY,
            owner,
            resumedObservation,
            afterRestart
        )
        assertEquals(
            resumedObservation,
            registry.current(LauncherSurface.SECONDARY, projection)
        )
    }

    @Test
    fun topologyInvalidationRejectsPreOffObservationUntilFreshActivation() {
        val registry = ApplicationsViewportRegistry()
        val owner = registry.registerOwner(LauncherSurface.SECONDARY)
        val beforeOff = ApplicationsViewportGeneration.next()
        val afterOn = ApplicationsViewportGeneration.next()
        val staleObservation = observation(
            projection,
            0,
            20,
            rows(0 to 0),
            generation = beforeOff
        )
        val currentObservation = observation(
            projection,
            0,
            20,
            rows(0 to 0),
            generation = afterOn
        )

        registry.activate(LauncherSurface.SECONDARY, owner, beforeOff)
        registry.publish(
            LauncherSurface.SECONDARY,
            owner,
            staleObservation,
            beforeOff
        )
        registry.invalidateSurface(LauncherSurface.SECONDARY)
        registry.publish(
            LauncherSurface.SECONDARY,
            owner,
            staleObservation,
            beforeOff
        )
        assertNull(registry.current(LauncherSurface.SECONDARY, projection))

        registry.activate(LauncherSurface.SECONDARY, owner, afterOn)
        assertNull(registry.current(LauncherSurface.SECONDARY, projection))
        registry.publish(
            LauncherSurface.SECONDARY,
            owner,
            currentObservation,
            afterOn
        )
        assertEquals(
            currentObservation,
            registry.current(LauncherSurface.SECONDARY, projection)
        )
    }
}

private fun identity(size: Int) =
    ApplicationsProjectionIdentity.of(List(size) { "app-$it" })

private fun rows(vararg indexesAndOffsets: Pair<Int, Int>) =
    indexesAndOffsets.map { (index, offset) ->
        ApplicationsVisibleRow("app-$index", index, offset, 10)
    }

private fun observation(
    projection: ApplicationsProjectionIdentity,
    start: Int,
    end: Int,
    rows: List<ApplicationsVisibleRow>,
    scrolling: Boolean = false,
    generation: ApplicationsViewportGeneration = ApplicationsViewportGeneration.INITIAL
): ApplicationsViewportObservation? =
    applicationsViewportObservation(
        expectedProjection = projection,
        viewportStartOffset = start,
        viewportEndOffset = end,
        totalItemsCount = projection.size,
        visibleRows = rows,
        isScrollInProgress = scrolling,
        generation = generation
    )
