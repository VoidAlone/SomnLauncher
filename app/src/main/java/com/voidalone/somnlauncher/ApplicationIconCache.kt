package com.voidalone.somnlauncher

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Small access-order byte LRU; values are dropped without manually recycling them. */
internal class ByteBoundedLruCache<K, V>(
    private val maximumBytes: Int,
    private val sizeOf: (V) -> Int
) {
    private val values = LinkedHashMap<K, V>(16, 0.75f, true)
    private var currentBytes = 0

    @Synchronized
    operator fun get(key: K): V? = values[key]

    @Synchronized
    fun put(key: K, value: V) {
        values.put(key, value)?.let { currentBytes -= sizeOf(it) }
        currentBytes += sizeOf(value)
        trim()
    }

    @Synchronized
    fun removeWhere(predicate: (K) -> Boolean): Boolean {
        var removed = false
        val iterator = values.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (predicate(entry.key)) {
                currentBytes -= sizeOf(entry.value)
                iterator.remove()
                removed = true
            }
        }
        return removed
    }

    @Synchronized
    fun clear() {
        values.clear()
        currentBytes = 0
    }

    @Synchronized
    fun keys(): Set<K> = values.keys.toSet()

    private fun trim() {
        val iterator = values.entries.iterator()
        while (currentBytes > maximumBytes && iterator.hasNext()) {
            currentBytes -= sizeOf(iterator.next().value)
            iterator.remove()
        }
    }
}

/**
 * Shared cache/load authority. The owner job publishes and removes its entry independently of
 * waiters, so disposing every row cannot abandon a completed value outside bounded storage.
 */
internal class CoalescingLoadStore<K, V>(
    private val scope: CoroutineScope,
    maximumBytes: Int,
    sizeOf: (V) -> Int,
    private val maximumFailures: Int = 128
) {
    private class Pending<V> {
        val result = CompletableDeferred<V?>()
        lateinit var job: Job
    }

    private val cache = ByteBoundedLruCache<K, V>(maximumBytes, sizeOf)
    private val failures = LinkedHashMap<K, Unit>(16, 0.75f, true)
    private val inFlight = mutableMapOf<K, Pending<V>>()

    suspend fun load(key: K, block: suspend () -> V?): V? {
        val pending = synchronized(this) {
            cache[key]?.let { return it }
            if (failures[key] != null) return null
            inFlight[key] ?: createPending(key, block)
        }
        return pending.result.await()
    }

    /**
     * Invalidates only matching keys. Matching owner jobs are detached before cancellation, so
     * their completion cannot remove or publish over a replacement request for the same key.
     */
    fun invalidateWhere(predicate: (K) -> Boolean): Boolean {
        val detached: List<Pending<V>>
        val removed: Boolean
        synchronized(this) {
            var changed = cache.removeWhere(predicate)
            changed = failures.keys.removeAll(predicate) || changed
            val matching = inFlight.filterKeys(predicate)
            if (matching.isNotEmpty()) {
                changed = true
                matching.keys.forEach(inFlight::remove)
            }
            detached = matching.values.toList()
            removed = changed
        }
        detached.forEach {
            it.result.complete(null)
            it.job.cancel("Icon request invalidated")
        }
        return removed
    }

    /** Clears bounded storage and releases every active owner job. */
    fun clear() {
        val detached: List<Pending<V>>
        synchronized(this) {
            cache.clear()
            failures.clear()
            detached = inFlight.values.toList()
            inFlight.clear()
        }
        detached.forEach {
            it.result.complete(null)
            it.job.cancel("Icon cache cleared")
        }
    }

    @Synchronized
    internal fun inFlightCount(): Int = inFlight.size

    internal fun cachedKeys(): Set<K> = cache.keys()

    @Synchronized
    internal fun failureCount(): Int = failures.size

    @Synchronized
    internal fun hasFailure(key: K): Boolean = failures.containsKey(key)

    private fun createPending(key: K, block: suspend () -> V?): Pending<V> {
        val pending = Pending<V>()
        pending.job = scope.launch(start = CoroutineStart.LAZY) {
            val loaded = try {
                block()
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                null
            }
            publishFromOwner(key, pending, loaded)
        }
        // Insert before observing/starting the job: an already-cancelled owner scope may invoke
        // completion synchronously.
        inFlight[key] = pending
        pending.job.invokeOnCompletion { cause ->
            if (cause != null) detachCancelledOwner(key, pending)
        }
        pending.job.start()
        return pending
    }

    private fun publishFromOwner(key: K, pending: Pending<V>, value: V?) {
        val publish = synchronized(this) {
            if (inFlight[key] !== pending) return@synchronized false
            inFlight.remove(key)
            if (value == null) {
                failures[key] = Unit
                while (failures.size > maximumFailures) {
                    failures.remove(failures.entries.first().key)
                }
            } else {
                cache.put(key, value)
            }
            true
        }
        pending.result.complete(if (publish) value else null)
    }

    private fun detachCancelledOwner(key: K, pending: Pending<V>) {
        synchronized(this) {
            if (inFlight[key] === pending) inFlight.remove(key)
        }
        pending.result.complete(null)
    }
}
