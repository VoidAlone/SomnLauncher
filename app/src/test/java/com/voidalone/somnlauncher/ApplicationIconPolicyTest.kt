package com.voidalone.somnlauncher

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApplicationIconPolicyTest {
    @Test
    fun cacheKeyIncludesEveryExactRequestDimension() {
        val base = ApplicationIconCacheKey("pkg/.Main", 0, 24, 320, 7L)

        assertFalse(base == base.copy(componentIdentity = "pkg/.Other"))
        assertFalse(base == base.copy(userIdentity = 10))
        assertFalse(base == base.copy(targetSizePx = 32))
        assertFalse(base == base.copy(densityDpi = 480))
        assertFalse(base == base.copy(packageEpoch = 8L))
        assertEquals(base, base.copy())
    }

    @Test
    fun packageEpochInvalidationIsLocalAndCoalescesUntilCatalogAck() {
        val authority = ApplicationIconEpochAuthority()
        val packageA = ApplicationIconPackageIdentity("package.a", 0)
        val packageB = ApplicationIconPackageIdentity("package.b", 0)

        assertEquals(0L, authority.epoch(packageA))
        assertEquals(0L, authority.epoch(packageB))
        assertTrue(authority.invalidate(packageA))
        assertEquals(1L, authority.epoch(packageA))
        assertEquals(0L, authority.epoch(packageB))
        assertFalse(authority.invalidate(packageA))
        assertEquals(1L, authority.epoch(packageA))
        assertTrue(authority.isPending(packageA))

        authority.acknowledgeCatalogRefresh()
        assertTrue(authority.invalidate(packageA))
        assertEquals(2L, authority.epoch(packageA))
    }

    @Test
    fun catalogMetadataRefreshDoesNotChangeIconRequestIdentity() {
        val packageIdentity = ApplicationIconPackageIdentity("package.a", 10)
        val before = applicationIconCacheKey("package.a/.Main", packageIdentity, 32, 320, 4L)
        // Labels and catalog timestamps are intentionally absent from this loader-owned identity.
        val after = applicationIconCacheKey("package.a/.Main", packageIdentity, 32, 320, 4L)

        assertEquals(before, after)
    }

    @Test
    fun pendingPackageEpochAcknowledgesOnceAfterCoalescedCallbacks() = runBlocking {
        val authority = ApplicationIconEpochAuthority()
        val identity = ApplicationIconPackageIdentity("package.a", 0)
        assertTrue(authority.invalidate(identity))
        val epoch = authority.epoch(identity)
        val waiting = async {
            authority.awaitAcknowledged(identity, epoch)
            "ready"
        }
        yield()
        assertFalse(waiting.isCompleted)
        assertFalse(authority.invalidate(identity))

        authority.acknowledgeCatalogRefresh()

        assertEquals("ready", waiting.await())
    }

    @Test
    fun rowGeometryMatchesCompactAndRegularPolicy() {
        assertEquals(ApplicationRowGeometry(24, 32), applicationRowGeometry(compact = true))
        assertEquals(ApplicationRowGeometry(32, 52), applicationRowGeometry(compact = false))
    }

    @Test
    fun byteLruUsesAccessOrder() {
        val cache = ByteBoundedLruCache<String, String>(maximumBytes = 2) { 1 }
        cache.put("a", "A")
        cache.put("b", "B")
        assertEquals("A", cache["a"])

        cache.put("c", "C")

        assertTrue("a" in cache.keys())
        assertFalse("b" in cache.keys())
        assertTrue("c" in cache.keys())
    }

    @Test
    fun identicalInflightLoadsAreCoalesced() = runBlocking {
        val scope = testScope()
        val store = stringStore(scope)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val first = async {
            store.load("icon") {
                calls += 1
                started.complete(Unit)
                release.await()
                "bitmap"
            }
        }
        started.await()
        val second = async { store.load("icon") { error("must coalesce") } }
        release.complete(Unit)

        assertEquals("bitmap", first.await())
        assertEquals("bitmap", second.await())
        assertEquals(1, calls)
        assertEquals(0, store.inFlightCount())
        scope.cancel()
    }

    @Test
    fun ownerPublishesSuccessAfterEveryWaiterCancels() = runBlocking {
        val scope = testScope()
        val store = stringStore(scope)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val abandoned = async {
            store.load("icon") {
                calls += 1
                started.complete(Unit)
                release.await()
                "bitmap"
            }
        }
        started.await()
        abandoned.cancelAndJoin()
        release.complete(Unit)
        awaitCondition { store.inFlightCount() == 0 }

        assertTrue("icon" in store.cachedKeys())
        assertEquals("bitmap", store.load("icon") { error("success was not published") })
        assertEquals(1, calls)
        scope.cancel()
    }

    @Test
    fun ownerPublishesBoundedFailureAfterEveryWaiterCancels() = runBlocking {
        val scope = testScope()
        val store = CoalescingLoadStore<String, String>(
            scope,
            maximumBytes = 100,
            sizeOf = String::length,
            maximumFailures = 1
        )
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val abandoned = async {
            store.load("failed") {
                started.complete(Unit)
                release.await()
                null
            }
        }
        started.await()
        abandoned.cancelAndJoin()
        release.complete(Unit)
        awaitCondition { store.inFlightCount() == 0 }

        assertTrue(store.hasFailure("failed"))
        assertEquals(1, store.failureCount())
        assertNull(store.load("failed") { "must not retry negative cache" })
        assertNull(store.load("new-failure") { null })
        assertEquals(1, store.failureCount())
        assertFalse(store.hasFailure("failed"))
        scope.cancel()
    }

    @Test
    fun invalidatingOneKeyDoesNotDisturbUnrelatedInflightWork() = runBlocking {
        val scope = testScope()
        val store = stringStore(scope)
        val aStarted = CompletableDeferred<Unit>()
        val bStarted = CompletableDeferred<Unit>()
        val aRelease = CompletableDeferred<Unit>()
        val bRelease = CompletableDeferred<Unit>()
        var bCalls = 0
        val a = async {
            store.load("package-a/icon") {
                aStarted.complete(Unit)
                aRelease.await()
                "a"
            }
        }
        val b = async {
            store.load("package-b/icon") {
                bCalls += 1
                bStarted.complete(Unit)
                bRelease.await()
                "b"
            }
        }
        aStarted.await()
        bStarted.await()

        assertTrue(store.invalidateWhere { it.startsWith("package-a/") })
        val secondB = async { store.load("package-b/icon") { error("B must remain coalesced") } }
        bRelease.complete(Unit)

        assertNull(a.await())
        assertEquals("b", b.await())
        assertEquals("b", secondB.await())
        assertEquals(1, bCalls)
        assertTrue("package-b/icon" in store.cachedKeys())
        scope.cancel()
    }

    @Test
    fun noOpPruneDoesNotRestartRetainedInflightWork() = runBlocking {
        val scope = testScope()
        val store = stringStore(scope)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val first = async {
            store.load("retained") {
                calls += 1
                started.complete(Unit)
                release.await()
                "bitmap"
            }
        }
        started.await()

        assertFalse(store.invalidateWhere { it == "removed" })
        val second = async { store.load("retained") { error("retained work restarted") } }
        release.complete(Unit)

        assertEquals("bitmap", first.await())
        assertEquals("bitmap", second.await())
        assertEquals(1, calls)
        scope.cancel()
    }

    @Test
    fun clearReleasesActiveWorkAndAllowsFreshRequest() = runBlocking {
        val scope = testScope()
        val store = stringStore(scope)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val active = async {
            store.load("icon") {
                started.complete(Unit)
                release.await()
                "stale"
            }
        }
        started.await()

        store.clear()

        assertNull(active.await())
        assertEquals(0, store.inFlightCount())
        assertTrue(store.cachedKeys().isEmpty())
        assertEquals(0, store.failureCount())
        assertEquals("fresh", store.load("icon") { "fresh" })
        scope.cancel()
    }

    @Test
    fun preCancelledOwnerScopeCannotLeaveDeadInflightEntry() = runBlocking {
        val scope = testScope()
        scope.cancel()
        val store = stringStore(scope)

        assertNull(store.load("icon") { "must not run" })
        assertEquals(0, store.inFlightCount())
        assertTrue(store.cachedKeys().isEmpty())
        assertEquals(0, store.failureCount())
    }

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun stringStore(scope: CoroutineScope) =
        CoalescingLoadStore<String, String>(scope, 100, String::length)

    private suspend fun awaitCondition(condition: () -> Boolean) {
        withTimeout(1_000L) {
            while (!condition()) yield()
        }
    }
}
