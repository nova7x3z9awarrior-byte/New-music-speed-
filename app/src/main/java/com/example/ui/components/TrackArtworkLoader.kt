package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.memory.MemoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.io.File

/**
 * Unique request key per audio track so two tracks in the same folder or with
 * "<unknown>" album metadata never collide on Android MediaStore's album_id URI.
 */
data class TrackArtworkRequest(
    val trackUri: String?,
    val fallbackAlbumArtUri: String? = null
)

object TrackArtworkLoader {
    @Volatile
    private var cachedLoader: ImageLoader? = null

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
        val trackKey = data.trackUri?.takeIf { it.isNotBlank() }.orEmpty()
        val fallbackKey = data.fallbackAlbumArtUri?.takeIf { it.isNotBlank() }.orEmpty()
        if (trackKey.isEmpty() && fallbackKey.isEmpty()) return null
        return "track_art:$trackKey|$fallbackKey"
    }
}

private class TrackArtworkFetcher(
    private val context: Context,
    private val data: TrackArtworkRequest
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val trackUriStr = data.trackUri?.takeIf { it.isNotBlank() }
        if (trackUriStr != null) {
            extractEmbeddedBitmap(trackUriStr)?.let { bitmap ->
                return DrawableResult(
                    drawable = BitmapDrawable(context.resources, bitmap),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            }
        }
        val fallbackStr = data.fallbackAlbumArtUri?.takeIf { it.isNotBlank() }
        if (fallbackStr != null) {
            loadFallbackBitmap(fallbackStr)?.let { bitmap ->
                return DrawableResult(
                    drawable = BitmapDrawable(context.resources, bitmap),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            }
        }
        return null
    }

    private fun extractEmbeddedBitmap(uriStr: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(uriStr)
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

    private fun loadFallbackBitmap(artUriStr: String): Bitmap? {
        return try {
            val uri = Uri.parse(artUriStr)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: return null

            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) return null

            var inSampleSize = 1
            val maxDim = maxOf(rawW, rawH)
            while (maxDim / (inSampleSize * 2) >= 280) {
                inSampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (_: Throwable) {
            null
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
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    class Factory(private val context: Context) : Fetcher.Factory<TrackArtworkRequest> {
        override fun create(
            data: TrackArtworkRequest,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher? {
            if (data.trackUri.isNullOrBlank() && data.fallbackAlbumArtUri.isNullOrBlank()) return null
            return TrackArtworkFetcher(context, data)
        }
    }
}
