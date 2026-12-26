package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.memory.MemoryCache
import coil.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Unique request key per audio track so two tracks in the same folder or with
 * missing/shared album metadata never share or display unrelated artwork.
 */
data class TrackArtworkRequest(
    val trackUri: String?,
    val maxSizePx: Int = 280
)

/**
 * Two-tone ambient gradient extracted strictly from a track's own embedded artwork.
 */
data class ArtworkAmbientPalette(
    val topColor: Color,
    val bottomColor: Color
)

object TrackArtworkLoader {
    @Volatile
    private var cachedLoader: ImageLoader? = null
    private val missingArtworkCache = LruCache<String, Boolean>(192)
    private val ambientPaletteCache = LruCache<String, ArtworkAmbientPalette>(64)

    internal fun isKnownMissing(uriKey: String): Boolean = synchronized(missingArtworkCache) {
        missingArtworkCache.get(uriKey) == true
    }

    internal fun markMissing(uriKey: String) {
        synchronized(missingArtworkCache) {
            missingArtworkCache.put(uriKey, true)
        }
    }

    internal fun clearMissing(uriKey: String) {
        synchronized(missingArtworkCache) {
            missingArtworkCache.remove(uriKey)
        }
    }

    internal fun getCachedPalette(uriKey: String): ArtworkAmbientPalette? =
        synchronized(ambientPaletteCache) { ambientPaletteCache.get(uriKey) }

    internal fun putCachedPalette(uriKey: String, palette: ArtworkAmbientPalette) {
        synchronized(ambientPaletteCache) { ambientPaletteCache.put(uriKey, palette) }
    }

    fun clearAllCaches() {
        synchronized(missingArtworkCache) {
            missingArtworkCache.evictAll()
        }
        synchronized(ambientPaletteCache) {
            ambientPaletteCache.evictAll()
        }
        cachedLoader?.memoryCache?.clear()
    }

    suspend fun extractAmbientPalette(
        context: Context,
        trackUri: String?
    ): ArtworkAmbientPalette? {
        val key = trackUri?.takeIf { it.isNotBlank() } ?: return null
        getCachedPalette(key)?.let { return it }
        if (isKnownMissing(key)) return null

        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                val uri = key.toUri()
                if (uri.scheme == "file" && uri.path != null) {
                    val file = File(uri.path!!)
                    if (!file.exists() || !file.canRead()) return@withContext null
                    retriever.setDataSource(file.absolutePath)
                } else {
                    retriever.setDataSource(appContext, uri)
                }
                val pic = retriever.embeddedPicture ?: run {
                    markMissing(key)
                    return@withContext null
                }
                if (pic.isEmpty()) return@withContext null
                val tiny = decodeDownsampledBitmap(pic, targetMaxPx = 24) ?: return@withContext null
                val palette = computeAmbientPalette(tiny)
                tiny.recycle()
                putCachedPalette(key, palette)
                palette
            } catch (_: Throwable) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun computeAmbientPalette(bitmap: Bitmap): ArtworkAmbientPalette {
        val w = bitmap.width
        val h = bitmap.height
        var topR = 0L; var topG = 0L; var topB = 0L; var topW = 0L
        var botR = 0L; var botG = 0L; var botB = 0L; var botW = 0L

        val midY = h / 2
        for (y in 0 until h) {
            for (x in 0 until w) {
                val px = bitmap.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val sat = maxC - minC
                // Favor rich chromatic pixels over pure black/white borders
                val weight = 1L + (sat * 2L) / 255L + (if (maxC in 28..235) 1L else 0L)
                if (y < midY) {
                    topR += r * weight; topG += g * weight; topB += b * weight; topW += weight
                } else {
                    botR += r * weight; botG += g * weight; botB += b * weight; botW += weight
                }
            }
        }

        val c1 = toneDownForDarkBackdrop(
            r = if (topW > 0) (topR / topW).toInt() else 44,
            g = if (topW > 0) (topG / topW).toInt() else 44,
            b = if (topW > 0) (topB / topW).toInt() else 48,
            targetMax = 0.50f,
            boostSat = 1.25f
        )
        val c2 = toneDownForDarkBackdrop(
            r = if (botW > 0) (botR / botW).toInt() else 26,
            g = if (botW > 0) (botG / botW).toInt() else 26,
            b = if (botW > 0) (botB / botW).toInt() else 30,
            targetMax = 0.30f,
            boostSat = 1.15f
        )
        return ArtworkAmbientPalette(topColor = c1, bottomColor = c2)
    }

    private fun toneDownForDarkBackdrop(
        r: Int,
        g: Int,
        b: Int,
        targetMax: Float,
        boostSat: Float
    ): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(r, g, b, hsv)
        hsv[1] = (hsv[1] * boostSat).coerceIn(0f, 0.78f)
        hsv[2] = hsv[2].coerceIn(0.18f, targetMax)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    internal fun decodeDownsampledBitmap(bytes: ByteArray, targetMaxPx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var inSampleSize = 1
        val maxDim = maxOf(rawW, rawH)
        while (maxDim / (inSampleSize * 2) >= targetMaxPx) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun get(context: Context): ImageLoader {
        val existing = cachedLoader
        if (existing != null) return existing
        val appContext = context.applicationContext
        return synchronized(this) {
            cachedLoader ?: ImageLoader.Builder(appContext)
                .crossfade(true)
                .fetcherDispatcher(Dispatchers.IO.limitedParallelism(3))
                .decoderDispatcher(Dispatchers.Default.limitedParallelism(2))
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(0.18)
                        .build()
                }
                .components {
                    add(TrackArtworkKeyer())
                    add(TrackArtworkFetcher.Factory(appContext))
                }
                .build()
                .also { cachedLoader = it }
        }
    }
}

private class TrackArtworkKeyer : Keyer<TrackArtworkRequest> {
    override fun key(data: TrackArtworkRequest, options: Options): String? {
        val trackKey = data.trackUri?.takeIf { it.isNotBlank() } ?: return null
        val bucket = if (data.maxSizePx > 320) "hd" else "sm"
        return "track_art:$bucket:$trackKey"
    }
}

private class TrackArtworkFetcher(
    private val context: Context,
    private val data: TrackArtworkRequest
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val trackUriStr = data.trackUri?.takeIf { it.isNotBlank() } ?: return null
        if (TrackArtworkLoader.isKnownMissing(trackUriStr)) return null
        val bitmap = extractEmbeddedBitmap(trackUriStr, data.maxSizePx) ?: run {
            TrackArtworkLoader.markMissing(trackUriStr)
            return null
        }
        TrackArtworkLoader.clearMissing(trackUriStr)
        return DrawableResult(
            drawable = bitmap.toDrawable(context.resources),
            isSampled = true,
            dataSource = DataSource.DISK
        )
    }

    private fun extractEmbeddedBitmap(uriStr: String, targetMaxPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = uriStr.toUri()
            if (uri.scheme == "file" && uri.path != null) {
                val file = File(uri.path!!)
                if (!file.exists() || !file.canRead()) return null
                retriever.setDataSource(file.absolutePath)
            } else {
                retriever.setDataSource(context, uri)
            }
            val pic = retriever.embeddedPicture ?: return null
            if (pic.isEmpty()) return null
            TrackArtworkLoader.decodeDownsampledBitmap(pic, targetMaxPx = targetMaxPx)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<TrackArtworkRequest> {
        override fun create(
            data: TrackArtworkRequest,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher? {
            if (data.trackUri.isNullOrBlank()) return null
            return TrackArtworkFetcher(context, data)
        }
    }
}
