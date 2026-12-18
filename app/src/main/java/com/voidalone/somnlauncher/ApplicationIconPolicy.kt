package com.voidalone.somnlauncher

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.CompletableDeferred

/** Pure row geometry policy shared by Compose tokens and focused JVM tests. */
internal data class ApplicationRowGeometry(
    val iconSizeDp: Int,
    val minimumHeightDp: Int
)

internal fun applicationRowGeometry(compact: Boolean): ApplicationRowGeometry =
    if (compact) {
        ApplicationRowGeometry(iconSizeDp = 24, minimumHeightDp = 32)
    } else {
        ApplicationRowGeometry(iconSizeDp = 32, minimumHeightDp = 52)
    }

/** Every field that can change the exact launcher-activity icon belongs in the cache key. */
internal data class ApplicationIconCacheKey(
    val componentIdentity: String,
    val userIdentity: Int,
    val targetSizePx: Int,
    val densityDpi: Int,
    val packageEpoch: Long,
    val iconPackEpoch: Long = 0L
)

internal data class ApplicationIconPackageIdentity(
    val packageName: String,
    val userIdentity: Int
)

/**
 * Process-memory package epochs. The first callback in a pending refresh wave invalidates
 * immediately; later callbacks coalesce until successful catalog publication acknowledges it.
 */
internal class ApplicationIconEpochAuthority {
    private data class PendingEpoch(
        val epoch: Long,
        val acknowledged: CompletableDeferred<Unit> = CompletableDeferred()
    )

    private val epochs = mutableMapOf<ApplicationIconPackageIdentity, MutableLongState>()
    private val pending = mutableMapOf<ApplicationIconPackageIdentity, PendingEpoch>()

    @Synchronized
    fun epoch(identity: ApplicationIconPackageIdentity): Long =
        epochs.getOrPut(identity) { mutableLongStateOf(0L) }.longValue

    @Synchronized
    fun invalidate(identity: ApplicationIconPackageIdentity): Boolean {
        if (identity in pending) return false
        val state = epochs.getOrPut(identity) { mutableLongStateOf(0L) }
        state.longValue += 1
        pending[identity] = PendingEpoch(state.longValue)
        return true
    }

    fun acknowledgeCatalogRefresh() {
        val acknowledgements = synchronized(this) {
            pending.values.map { it.acknowledged }.also { pending.clear() }
        }
        acknowledgements.forEach { it.complete(Unit) }
    }

    suspend fun awaitAcknowledged(identity: ApplicationIconPackageIdentity, epoch: Long) {
        val acknowledgement = synchronized(this) {
            pending[identity]?.takeIf { it.epoch == epoch }?.acknowledged
        }
        acknowledgement?.await()
    }

    @Synchronized
    internal fun isPending(identity: ApplicationIconPackageIdentity): Boolean =
        identity in pending.keys
}

internal fun applicationIconCacheKey(
    componentIdentity: String,
    packageIdentity: ApplicationIconPackageIdentity,
    targetSizePx: Int,
    densityDpi: Int,
    packageEpoch: Long,
    iconPackEpoch: Long = 0L
) = ApplicationIconCacheKey(
    componentIdentity = componentIdentity,
    userIdentity = packageIdentity.userIdentity,
    targetSizePx = targetSizePx,
    densityDpi = densityDpi,
    packageEpoch = packageEpoch,
    iconPackEpoch = iconPackEpoch
)
