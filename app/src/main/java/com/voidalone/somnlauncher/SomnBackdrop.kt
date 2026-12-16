package com.voidalone.somnlauncher

import android.app.WallpaperManager
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val MAX_DECODE_DIMENSION = 3072
private const val MAX_DECODE_PIXELS = 6_000_000L
private const val BACKDROP_CACHE_KILOBYTES = 24 * 1024

internal val LocalSomnBackdropRendered = staticCompositionLocalOf { false }

internal fun Context.supportsSystemWallpaper(): Boolean = runCatching {
    getSystemService(WallpaperManager::class.java)?.isWallpaperSupported == true
}.getOrDefault(false)

@Composable
internal fun SomnBackdrop(
    settings: BackdropSettings,
    space: SpaceId,
    allowSystemWallpaper: Boolean,
    content: @Composable () -> Unit
) {
    val appearance = LocalSomnAppearance.current
    // A selected image owns the backdrop even while loading or if decoding fails.
    val showSystemWallpaper = allowSystemWallpaper && settings.uri == null
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(
                if (showSystemWallpaper) appearance.scrim(space)
                else appearance.colors.canvas
            )
    ) {
        val density = LocalDensity.current
        val viewportWidth = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val viewportHeight = with(density) { maxHeight.roundToPx() }.coerceAtLeast(1)
        val resolver = LocalContext.current.contentResolver
        val bitmap by produceState<Bitmap?>(
            initialValue = null,
            key1 = settings.uri,
            key2 = viewportWidth,
            key3 = viewportHeight
        ) {
            value = null
            val uri = settings.uri ?: return@produceState
            value = withContext(Dispatchers.IO) {
                BackdropBitmapLoader.load(resolver, uri, viewportWidth, viewportHeight)
            }
        }

        val customBitmap = bitmap.takeIf { settings.uri != null }
        customBitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = FocalPointAlignment(settings.focalX, settings.focalY)
            )
        }
        val backdropRendered = customBitmap != null
        if (backdropRendered) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(appearance.scrim(space))
            )
        }
        CompositionLocalProvider(LocalSomnBackdropRendered provides (backdropRendered || showSystemWallpaper)) {
            content()
        }
    }
}

internal fun focalCropOffset(childSize: Int, viewportSize: Int, focalPoint: Float): Int {
    if (childSize <= viewportSize) return (viewportSize - childSize) / 2
    val focal = normalizeFocalPoint(focalPoint)
    return (viewportSize / 2f - childSize * focal)
        .roundToInt()
        .coerceIn(viewportSize - childSize, 0)
}

private class FocalPointAlignment(
    private val focalX: Float,
    private val focalY: Float
) : Alignment {
    override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection): IntOffset =
        IntOffset(
            x = focalCropOffset(size.width, space.width, focalX),
            y = focalCropOffset(size.height, space.height, focalY)
        )
}

internal data class DecodeSize(val width: Int, val height: Int)

internal fun boundedDecodeSize(
    sourceWidth: Int,
    sourceHeight: Int,
    viewportWidth: Int,
    viewportHeight: Int
): DecodeSize {
    if (sourceWidth <= 0 || sourceHeight <= 0) return DecodeSize(1, 1)
    val coverScale = max(
        viewportWidth.coerceAtLeast(1).toFloat() / sourceWidth,
        viewportHeight.coerceAtLeast(1).toFloat() / sourceHeight
    ) * 1.25f
    val dimensionScale = min(
        MAX_DECODE_DIMENSION.toFloat() / sourceWidth,
        MAX_DECODE_DIMENSION.toFloat() / sourceHeight
    )
    val pixelScale = sqrt(MAX_DECODE_PIXELS.toDouble() / (sourceWidth.toLong() * sourceHeight).toDouble()).toFloat()
    val scale = min(1f, min(coverScale, min(dimensionScale, pixelScale))).coerceAtLeast(1f / max(sourceWidth, sourceHeight))
    return DecodeSize(
        width = (sourceWidth * scale).roundToInt().coerceIn(1, MAX_DECODE_DIMENSION),
        height = (sourceHeight * scale).roundToInt().coerceIn(1, MAX_DECODE_DIMENSION)
    )
}

private object BackdropBitmapLoader {
    private val cache = object : LruCache<String, Bitmap>(BACKDROP_CACHE_KILOBYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount / 1024
    }

    fun load(
        resolver: ContentResolver,
        uriString: String,
        viewportWidth: Int,
        viewportHeight: Int
    ): Bitmap? = runCatching {
        val sizeBucketWidth = ((viewportWidth + 255) / 256) * 256
        val sizeBucketHeight = ((viewportHeight + 255) / 256) * 256
        val key = "$uriString@$sizeBucketWidth,$sizeBucketHeight"
        cache.get(key)?.takeUnless(Bitmap::isRecycled)?.let { return it }

        val source = ImageDecoder.createSource(resolver, Uri.parse(uriString))
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val target = boundedDecodeSize(
                info.size.width,
                info.size.height,
                sizeBucketWidth,
                sizeBucketHeight
            )
            decoder.setTargetSize(target.width, target.height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
        }
        cache.put(key, decoded)
        decoded
    }.getOrNull()
}
