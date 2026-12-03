package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropPreferencesTest {
    @Test
    fun persistedValuesMapAndClamp() {
        val settings = mapBackdropPreferences(
            uri = "  content://images/backdrop  ",
            focalX = -2f,
            focalY = 3f
        )

        assertEquals("content://images/backdrop", settings.uri)
        assertEquals(0f, settings.focalX)
        assertEquals(1f, settings.focalY)
    }

    @Test
    fun missingOrInvalidValuesUseSafeDefaults() {
        val settings = mapBackdropPreferences(" ", Float.NaN, Float.POSITIVE_INFINITY)

        assertNull(settings.uri)
        assertEquals(DEFAULT_FOCAL_POINT, settings.focalX)
        assertEquals(DEFAULT_FOCAL_POINT, settings.focalY)
    }

    @Test
    fun grantReleasePlanningNeverReleasesRetainedUri() {
        val old = "content://images/old"
        val new = "content://images/new"

        assertNull(grantToReleaseAfterSuccessfulPersistence(old, old))
        assertEquals(old, grantToReleaseAfterSuccessfulPersistence(old, new))
        assertEquals(old, grantToReleaseAfterSuccessfulPersistence(old, null))
        assertNull(grantToReleaseAfterFailedPersistence(old, old, newDurableGrant = true))
        assertEquals(new, grantToReleaseAfterFailedPersistence(old, new, newDurableGrant = true))
        assertNull(grantToReleaseAfterFailedPersistence(old, new, newDurableGrant = false))
    }

    @Test
    fun focalCropKeepsTargetVisibleAndClampsAtEdges() {
        assertEquals(-500, focalCropOffset(childSize = 2000, viewportSize = 1000, focalPoint = 0.5f))
        assertEquals(0, focalCropOffset(childSize = 2000, viewportSize = 1000, focalPoint = 0f))
        assertEquals(-1000, focalCropOffset(childSize = 2000, viewportSize = 1000, focalPoint = 1f))
        assertEquals(100, focalCropOffset(childSize = 800, viewportSize = 1000, focalPoint = 0f))
    }

    @Test
    fun decodeSizeIsBoundedAndPreservesAspectRatio() {
        val size = boundedDecodeSize(12_000, 8_000, 1920, 1080)

        assertEquals(1.5f, size.width.toFloat() / size.height, 0.01f)
        assertTrue(size.width <= 3072)
        assertTrue(size.width.toLong() * size.height <= 6_000_000L)
    }
}
