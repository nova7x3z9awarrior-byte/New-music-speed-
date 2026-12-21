package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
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
import java.io.File

/**
 * Unique request key per audio track so two tracks in the same folder or with
 * missing/shared album metadata never share or display unrelated artwork.
 */
data class TrackArtworkRequest(
    val trackUri: String?
)

object TrackArtworkLoader {
    @Volatile
    private var cachedLoader: ImageLoader? = null
    private val missingArtworkCache = LruCache<String, Boolean>(192)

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
                        .maxSizePercent(0.15)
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
        return "track_art:$trackKey"
    }
}

private class TrackArtworkFetcher(
    private val context: Context,
    private val data: TrackArtworkRequest
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val trackUriStr = data.trackUri?.takeIf { it.isNotBlank() } ?: return null
        if (TrackArtworkLoader.isKnownMissing(trackUriStr)) return null
        val bitmap = extractEmbeddedBitmap(trackUriStr) ?: run {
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

    private fun extractEmbeddedBitmap(uriStr: String): Bitmap? {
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
            decodeDownsampledBitmap(pic, targetMaxPx = 280)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun decodeDownsampledBitmap(bytes: ByteArray, targetMaxPx: Int): Bitmap? {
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
