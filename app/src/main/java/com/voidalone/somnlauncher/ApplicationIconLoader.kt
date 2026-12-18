package com.voidalone.somnlauncher

import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.UserHandle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.math.min
import kotlin.math.roundToInt

private const val ICON_CACHE_BYTES = 4 * 1024 * 1024
private const val ICON_FAILURE_CACHE_ENTRIES = 128

/** Process-scoped exact launcher-activity icon owner. */
class ApplicationIconLoader internal constructor(
    private val launcherApps: LauncherApps
) {
    private val loadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = CoalescingLoadStore<ApplicationIconCacheKey, Bitmap>(
        scope = loadScope,
        maximumBytes = ICON_CACHE_BYTES,
        sizeOf = Bitmap::getAllocationByteCount,
        maximumFailures = ICON_FAILURE_CACHE_ENTRIES
    )
    private val packageEpochs = ApplicationIconEpochAuthority()
    private data class IconSource(val epoch: Long = 0, val pack: LoadedAppIconPack? = null)
    private var iconSource by mutableStateOf(IconSource())

    var globalCacheEpoch by mutableLongStateOf(0L)
        private set

    internal suspend fun load(
        app: LauncherApp,
        request: ApplicationIconCacheKey
    ): Bitmap? {
        if (request.targetSizePx <= 0) return null
        val source = iconSource
        if (request.iconPackEpoch != source.epoch) return null
        val packageIdentity = app.iconPackageIdentity()
        return store.load(request) {
            // Reset the placeholder immediately, but resolve once the coalesced catalog refresh
            // confirms the replacement is queryable.
            packageEpochs.awaitAcknowledged(packageIdentity, request.packageEpoch)
            val packed = try {
                source.pack?.drawable(app.componentKey, request.densityDpi)
                    ?.let { rasterizeIcon(it, request.targetSizePx) }
            } catch (_: RuntimeException) {
                // A pack resource may be broken or missing. Still show the stock icon.
                null
            }
            if (packed != null) return@load packed
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(app.component)
            val activity = launcherApps.resolveActivity(intent, app.user)
                ?.takeIf { it.componentName == app.component && it.user == app.user }
                ?: return@load null
            rasterizeIcon(activity.getIcon(request.densityDpi), request.targetSizePx)
        }
    }

    internal fun requestIdentity(
        app: LauncherApp,
        targetSizePx: Int,
        densityDpi: Int
    ): ApplicationIconCacheKey {
        val packageIdentity = app.iconPackageIdentity()
        return applicationIconCacheKey(
            componentIdentity = app.componentKey,
            packageIdentity = packageIdentity,
            targetSizePx = targetSizePx,
            densityDpi = densityDpi,
            packageEpoch = packageEpochs.epoch(packageIdentity),
            iconPackEpoch = iconSource.epoch
        )
    }

    internal fun setIconPack(pack: LoadedAppIconPack?) {
        val previous = iconSource
        if (previous.pack === pack) return
        val epoch = previous.epoch + 1
        iconSource = IconSource(epoch, pack)
        store.invalidateWhere { it.iconPackEpoch != epoch }
    }

    /** Called synchronously from every package callback before catalog refresh debounce. */
    fun invalidatePackages(packageNames: Collection<String>, user: UserHandle) {
        if (packageNames.isEmpty()) return
        val userIdentity = exactUserIdentifier(user)
        packageNames.toSet().forEach { packageName ->
            val identity = ApplicationIconPackageIdentity(packageName, userIdentity)
            if (!packageEpochs.invalidate(identity)) return@forEach
            store.invalidateWhere {
                it.userIdentity == userIdentity &&
                    ComponentName.unflattenFromString(it.componentIdentity)?.packageName == packageName
            }
        }
    }

    /** Remove only components absent from the latest successful catalog. */
    fun pruneToCatalog(apps: List<LauncherApp>) {
        val retained = apps.mapTo(hashSetOf()) {
            it.componentKey to it.iconPackageIdentity().userIdentity
        }
        store.invalidateWhere {
            (it.componentIdentity to it.userIdentity) !in retained
        }
    }

    fun acknowledgeCatalogRefresh() {
        packageEpochs.acknowledgeCatalogRefresh()
    }

    fun clear() {
        store.clear()
        globalCacheEpoch += 1
    }
}

private fun LauncherApp.iconPackageIdentity() =
    ApplicationIconPackageIdentity(component.packageName, exactUserIdentifier(user))

private fun rasterizeIcon(drawable: Drawable, targetSizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(targetSizePx, targetSizePx, Bitmap.Config.ARGB_8888)
    val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: targetSizePx
    val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: targetSizePx
    val scale = min(targetSizePx.toFloat() / width, targetSizePx.toFloat() / height)
    val drawnWidth = (width * scale).roundToInt().coerceAtLeast(1)
    val drawnHeight = (height * scale).roundToInt().coerceAtLeast(1)
    val left = (targetSizePx - drawnWidth) / 2
    val top = (targetSizePx - drawnHeight) / 2
    drawable.setBounds(left, top, left + drawnWidth, top + drawnHeight)
    drawable.draw(Canvas(bitmap))
    return bitmap
}
