package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogRefreshAuthorityTest {
    @Test
    fun concurrentInitialCallersShareOneLoad() {
        val authority = CatalogRefreshAuthority()

        val first = authority.request("first")
        val second = authority.request("second")

        assertNotNull(first)
        assertNull(second)
        assertEquals(DiscoveryState.LOADING, authority.state)
        assertTrue(authority.complete(first!!, success = true).publish)
        assertEquals(DiscoveryState.READY, authority.state)
    }

    @Test
    fun callbackImmediatelyInvalidatesActiveLoadAndCreatesExactlyOneFollowUp() {
        val authority = CatalogRefreshAuthority()
        val first = authority.request("initial")!!

        assertTrue(authority.queueRefreshDuringLoad("package_added"))
        assertTrue(authority.queueRefreshDuringLoad("package_changed"))
        val completion = authority.complete(first, success = true)

        assertFalse(completion.publish)
        val next = completion.next!!
        assertEquals(2L, next.generation)
        assertTrue(next.reason.contains("package_added"))
        assertTrue(next.reason.contains("package_changed"))
        assertTrue(authority.complete(next, success = true).publish)
        assertEquals(DiscoveryState.READY, authority.state)
        assertEquals(2L, authority.currentGeneration())
    }

    @Test
    fun idleCallbackCanRemainDebouncedBySessionPolicy() {
        val authority = CatalogRefreshAuthority()

        assertFalse(authority.queueRefreshDuringLoad("package_added"))
        assertEquals(DiscoveryState.IDLE, authority.state)
        assertEquals(0L, authority.currentGeneration())
    }

    @Test
    fun failureMovesToRetryableErrorAndOldGenerationCannotPublish() {
        val authority = CatalogRefreshAuthority()
        val failed = authority.request("initial")!!

        assertTrue(authority.complete(failed, success = false).publish)
        assertEquals(DiscoveryState.ERROR, authority.state)

        val retry = authority.request("retry")!!
        assertEquals(2L, retry.generation)
        assertFalse(authority.complete(failed, success = true).publish)
        assertTrue(authority.complete(retry, success = true).publish)
        assertEquals(DiscoveryState.READY, authority.state)
    }
}
