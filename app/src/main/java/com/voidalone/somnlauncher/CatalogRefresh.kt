package com.voidalone.somnlauncher

enum class DiscoveryState { IDLE, LOADING, READY, ERROR }

data class CatalogLoadTicket(val generation: Long, val reason: String)

data class CatalogLoadCompletion(
    val publish: Boolean,
    val next: CatalogLoadTicket? = null
)

/**
 * Small synchronized authority for coalescing catalog loads. A refresh arriving during a load
 * invalidates that result and starts one follow-up generation with all reasons coalesced.
 */
class CatalogRefreshAuthority {
    var state: DiscoveryState = DiscoveryState.IDLE
        private set
    private var generation = 0L
    private var active: CatalogLoadTicket? = null
    private val pendingReasons = linkedSetOf<String>()

    @Synchronized
    fun request(reason: String, invalidateActive: Boolean = false): CatalogLoadTicket? {
        if (active != null) {
            if (invalidateActive) pendingReasons += reason
            return null
        }
        if (state == DiscoveryState.READY && !invalidateActive) return null
        return start(reason)
    }

    /** Immediately invalidates an active generation; idle callers may retain their debounce. */
    @Synchronized
    fun queueRefreshDuringLoad(reason: String): Boolean {
        if (active == null) return false
        pendingReasons += reason
        return true
    }

    @Synchronized
    fun complete(ticket: CatalogLoadTicket, success: Boolean): CatalogLoadCompletion {
        if (active != ticket) return CatalogLoadCompletion(publish = false)
        active = null
        if (pendingReasons.isNotEmpty()) {
            val reason = pendingReasons.joinToString("+")
            pendingReasons.clear()
            return CatalogLoadCompletion(publish = false, next = start(reason))
        }
        state = if (success) DiscoveryState.READY else DiscoveryState.ERROR
        return CatalogLoadCompletion(publish = true)
    }

    @Synchronized
    fun currentGeneration(): Long = generation

    private fun start(reason: String): CatalogLoadTicket {
        state = DiscoveryState.LOADING
        return CatalogLoadTicket(++generation, reason).also { active = it }
    }
}
