package com.example.music.ui.components

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Log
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
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Unique request key per audio track so two tracks in the same folder or with
 * missing/shared album metadata never share or display unrelated artwork.
 */
data class TrackArtworkRequest(
    val trackUri: String?,
    val maxSizePx: Int = 280
)

object TrackArtworkLoader {
    private const val TAG = "TrackArtworkLoader"
    @Volatile
    private var cachedLoader: ImageLoader? = null
    private val missingArtworkCache = LruCache<String, Boolean>(192)
    private val artworkAspectRatioCache = LruCache<String, Float>(256)
    private val firstArtworkCache = LruCache<String, String>(256)

    fun getCachedAspectRatio(trackUri: String?): Float? {
        val key = trackUri?.takeIf { it.isNotBlank() } ?: return null
        return synchronized(artworkAspectRatioCache) {
            artworkAspectRatioCache.get(key)
        }
    }

    internal fun putCachedAspectRatio(trackUri: String, ratio: Float) {
        if (trackUri.isBlank() || ratio <= 0f) return
        synchronized(artworkAspectRatioCache) {
            artworkAspectRatioCache.put(trackUri, ratio.coerceIn(0.45f, 2.4f))
        }
    }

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

    fun clearAllCaches() {
        synchronized(missingArtworkCache) {
            missingArtworkCache.evictAll()
        }
        synchronized(artworkAspectRatioCache) {
            artworkAspectRatioCache.evictAll()
        }
        synchronized(firstArtworkCache) {
            firstArtworkCache.evictAll()
        }
        cachedLoader?.memoryCache?.clear()
    }

    fun trimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                cachedLoader?.memoryCache?.clear()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                cachedLoader?.memoryCache?.trimMemory(level)
            }
        }
    }

    /**
     * Resolves the first candidate track URI that actually contains embedded artwork,
     * caching both hits and misses ("") by [cacheKey] so scrolling album/artist/playlist
     * lists stays smooth and falls back cleanly to icons when none have artwork.
     */
    suspend fun findFirstArtworkUri(
        context: Context,
        cacheKey: String,
        candidateUris: List<String>
    ): String? {
        if (candidateUris.isEmpty()) return null
        val normalizedKey = "$cacheKey|${candidateUris.firstOrNull().orEmpty()}|${candidateUris.size}"
        synchronized(firstArtworkCache) {
            val cached = firstArtworkCache.get(normalizedKey)
            if (cached != null) return cached.ifEmpty { null }
        }
        val appContext = context.applicationContext
        return withContext(Dispatchers.IO) {
            val found = candidateUris.take(10).firstOrNull { uri ->
                uri.isNotBlank() &&
                    !isKnownMissing(uri) &&
                    extractEmbeddedPictureBytes(appContext, uri) != null
            }
            synchronized(firstArtworkCache) {
                firstArtworkCache.put(normalizedKey, found.orEmpty())
            }
            found
        }
    }

    suspend fun prefetchPlayerArtwork(context: Context, trackUri: String?) {
        val key = trackUri?.takeIf { it.isNotBlank() } ?: return
        val appContext = context.applicationContext
        try {
            // Warm HD artwork directly into Coil's memory cache so Full Player renders frame-0 crisp
            val request = coil.request.ImageRequest.Builder(appContext)
                .data(TrackArtworkRequest(trackUri = key, maxSizePx = 1080))
                .build()
            get(appContext).enqueue(request)
        } catch (t: Throwable) {
            Log.w(TAG, "Prefetch artwork enqueue failed for $key", t)
        }
    }

    /**
     * Extracts embedded artwork bytes only after verifying via lightweight container/tag
     * header inspection that an embedded image actually exists, preventing repeated native
     * MediaMetadataRetrieverJNI error logs on artwork-less audio tracks.
     */
    fun extractEmbeddedPictureBytes(context: Context, uriStr: String): ByteArray? {
        if (uriStr.isBlank() || isKnownMissing(uriStr)) return null
        val appContext = context.applicationContext
        val uri = uriStr.toUri()
        if (!hasLikelyEmbeddedArtwork(appContext, uri)) {
            markMissing(uriStr)
            return null
        }

        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && uri.path != null) {
                val file = File(uri.path!!)
                if (!file.exists() || !file.canRead()) {
                    markMissing(uriStr)
                    return null
                }
                retriever.setDataSource(file.absolutePath)
            } else {
                retriever.setDataSource(appContext, uri)
            }
            val pic = retriever.embeddedPicture
            if (pic == null || pic.isEmpty()) {
                markMissing(uriStr)
                null
            } else {
                clearMissing(uriStr)
                pic
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Embedded picture extraction failed for $uriStr", t)
            markMissing(uriStr)
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun hasLikelyEmbeddedArtwork(context: Context, uri: android.net.Uri): Boolean {
        val stream = try {
            if (uri.scheme == "file" && uri.path != null) {
                val f = File(uri.path!!)
                if (!f.exists() || !f.canRead()) return false
                f.inputStream()
            } else {
                context.contentResolver.openInputStream(uri) ?: return false
            }
        } catch (_: Throwable) {
            return false
        }

        return stream.use { input ->
            try {
                val header = ByteArray(12)
                val n = readAtMost(input, header, 12)
                if (n < 4) return@use false

                // 1. MP3 / ID3v2
                if (header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte() && n >= 10) {
                    val version = header[3].toInt() and 0xFF
                    val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                        ((header[7].toInt() and 0x7F) shl 14) or
                        ((header[8].toInt() and 0x7F) shl 7) or
                        (header[9].toInt() and 0x7F)
                    if (tagSize <= 0) return@use false
                    val scanLen = tagSize.coerceAtMost(1024 * 1024)
                    val tagBuf = ByteArray(scanLen)
                    val readTag = readAtMost(input, tagBuf, scanLen)
                    return@use scanId3ForPicture(tagBuf, readTag, version)
                }

                // 2. Raw MPEG/ADTS sync (no ID3v2 header -> no embedded picture)
                if ((header[0].toInt() and 0xFF) == 0xFF && (header[1].toInt() and 0xE0) == 0xE0) {
                    return@use false
                }

                // 3. FLAC
                if (header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                    header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
                ) {
                    var offset = 4
                    val firstTail = header.copyOfRange(4, n)
                    val blockBuf = ByteArray(4)
                    var posInTail = 0
                    fun nextBlockHeader(): Boolean {
                        var filled = 0
                        while (filled < 4 && posInTail < firstTail.size) {
                            blockBuf[filled++] = firstTail[posInTail++]
                        }
                        while (filled < 4) {
                            val b = input.read()
                            if (b < 0) return false
                            blockBuf[filled++] = b.toByte()
                        }
                        return true
                    }
                    var guard = 0
                    while (guard++ < 128 && nextBlockHeader()) {
                        val b0 = blockBuf[0].toInt() and 0xFF
                        val isLast = (b0 and 0x80) != 0
                        val blockType = b0 and 0x7F
                        if (blockType == 6) return@use true // PICTURE block
                        val len = ((blockBuf[1].toInt() and 0xFF) shl 16) or
                            ((blockBuf[2].toInt() and 0xFF) shl 8) or
                            (blockBuf[3].toInt() and 0xFF)
                        if (isLast || len < 0) return@use false
                        val toSkip = len.toLong()
                        var skipped = 0L
                        while (skipped < toSkip) {
                            if (posInTail < firstTail.size) {
                                val avail = (firstTail.size - posInTail).toLong().coerceAtMost(toSkip - skipped).toInt()
                                posInTail += avail
                                skipped += avail
                            } else {
                                val s = input.skip(toSkip - skipped)
                                if (s > 0L) {
                                    skipped += s
                                } else {
                                    val ch = input.read()
                                    if (ch < 0) return@use false
                                    skipped++
                                }
                            }
                        }
                        offset += 4 + len
                    }
                    return@use false
                }

                // 4. MP4 / M4A container (ftyp box)
                if (n >= 8 && header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                    header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
                ) {
                    return@use scanMp4ForCovr(header, n, input)
                }

                // 5. OGG Vorbis / Opus
                if (header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() &&
                    header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte()
                ) {
                    val buf = ByteArray(65536)
                    System.arraycopy(header, 0, buf, 0, n)
                    val extra = readAtMost(input, buf, buf.size - n, offset = n)
                    val total = n + extra
                    return@use containsAscii(buf, total, "METADATA_BLOCK_PICTURE") ||
                        containsAscii(buf, total, "COVERART")
                }

                // 6. RIFF / WAVE
                if (n >= 12 && header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                    header[8] == 'W'.code.toByte() && header[9] == 'A'.code.toByte() &&
                    header[10] == 'V'.code.toByte() && header[11] == 'E'.code.toByte()
                ) {
                    return@use false
                }

                true
            } catch (_: Throwable) {
                true
            }
        }
    }

    private fun readAtMost(
        input: java.io.InputStream,
        buf: ByteArray,
        maxBytes: Int,
        offset: Int = 0
    ): Int {
        var total = 0
        while (total < maxBytes) {
            val r = input.read(buf, offset + total, maxBytes - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun skipBytes(input: java.io.InputStream, count: Long): Boolean {
        var remaining = count
        while (remaining > 0L) {
            val s = input.skip(remaining)
            if (s > 0L) {
                remaining -= s
            } else {
                if (input.read() < 0) return false
                remaining--
            }
        }
        return true
    }

    private fun scanId3ForPicture(buf: ByteArray, len: Int, version: Int): Boolean {
        var idx = 0
        if (version == 2) {
            while (idx + 6 <= len) {
                val b0 = buf[idx].toInt() and 0xFF
                if (b0 == 0) return false
                if (buf[idx] == 'P'.code.toByte() && buf[idx + 1] == 'I'.code.toByte() && buf[idx + 2] == 'C'.code.toByte()) {
                    return true
                }
                val frameSize = ((buf[idx + 3].toInt() and 0xFF) shl 16) or
                    ((buf[idx + 4].toInt() and 0xFF) shl 8) or
                    (buf[idx + 5].toInt() and 0xFF)
                if (frameSize <= 0) return false
                idx += 6 + frameSize
            }
            return false
        }

        while (idx + 10 <= len) {
            val b0 = buf[idx].toInt() and 0xFF
            if (b0 == 0) return false
            if (buf[idx] == 'A'.code.toByte() && buf[idx + 1] == 'P'.code.toByte() &&
                buf[idx + 2] == 'I'.code.toByte() && buf[idx + 3] == 'C'.code.toByte()
            ) {
                return true
            }
            val sizeBe = ((buf[idx + 4].toInt() and 0xFF) shl 24) or
                ((buf[idx + 5].toInt() and 0xFF) shl 16) or
                ((buf[idx + 6].toInt() and 0xFF) shl 8) or
                (buf[idx + 7].toInt() and 0xFF)
            val sizeSync = ((buf[idx + 4].toInt() and 0x7F) shl 21) or
                ((buf[idx + 5].toInt() and 0x7F) shl 14) or
                ((buf[idx + 6].toInt() and 0x7F) shl 7) or
                (buf[idx + 7].toInt() and 0x7F)
            val frameSize = if (version >= 4) sizeSync else sizeBe
            if (frameSize <= 0 || idx + 10 + frameSize > len) {
                return containsAscii(buf, len, "APIC")
            }
            idx += 10 + frameSize
        }
        return false
    }

    private fun scanMp4ForCovr(header: ByteArray, headerLen: Int, input: java.io.InputStream): Boolean {
        val ftypSize = ((header[0].toInt() and 0xFF) shl 24) or
            ((header[1].toInt() and 0xFF) shl 16) or
            ((header[2].toInt() and 0xFF) shl 8) or
            (header[3].toInt() and 0xFF)
        if (ftypSize < 8 || ftypSize > 4096) return true
        val remainingFtyp = ftypSize - headerLen
        if (remainingFtyp > 0 && !skipBytes(input, remainingFtyp.toLong())) return false

        val boxHdr = ByteArray(8)
        var boxes = 0
        while (boxes++ < 64) {
            if (readAtMost(input, boxHdr, 8) < 8) return false
            var boxSize = ((boxHdr[0].toLong() and 0xFFL) shl 24) or
                ((boxHdr[1].toLong() and 0xFFL) shl 16) or
                ((boxHdr[2].toLong() and 0xFFL) shl 8) or
                (boxHdr[3].toLong() and 0xFFL)
            val isMoov = boxHdr[4] == 'm'.code.toByte() && boxHdr[5] == 'o'.code.toByte() &&
                boxHdr[6] == 'o'.code.toByte() && boxHdr[7] == 'v'.code.toByte()
            var hdrBytes = 8L
            if (boxSize == 1L) {
                val ext = ByteArray(8)
                if (readAtMost(input, ext, 8) < 8) return false
                boxSize = 0L
                for (i in 0 until 8) {
                    boxSize = (boxSize shl 8) or (ext[i].toLong() and 0xFFL)
                }
                hdrBytes = 16L
            } else if (boxSize == 0L) {
                return false
            }
            val payloadSize = boxSize - hdrBytes
            if (payloadSize < 0L) return false
            if (isMoov) {
                if (payloadSize > 4L * 1024L * 1024L) return true
                val moovBuf = ByteArray(payloadSize.toInt())
                val got = readAtMost(input, moovBuf, moovBuf.size)
                return containsAscii(moovBuf, got, "covr")
            }
            if (!skipBytes(input, payloadSize)) return false
        }
        return false
    }

    private fun containsAscii(buf: ByteArray, len: Int, needle: String): Boolean {
        val target = needle.toByteArray(Charsets.US_ASCII)
        if (target.isEmpty() || len < target.size) return false
        val limit = len - target.size
        outer@ for (i in 0..limit) {
            for (j in target.indices) {
                if (buf[i + j] != target[j]) continue@outer
            }
            return true
        }
        return false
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
        val pic = TrackArtworkLoader.extractEmbeddedPictureBytes(context, trackUriStr) ?: return null
        val bitmap = TrackArtworkLoader.decodeDownsampledBitmap(pic, targetMaxPx = data.maxSizePx)
            ?: return null
        if (bitmap.width > 0 && bitmap.height > 0) {
            TrackArtworkLoader.putCachedAspectRatio(
                trackUriStr,
                bitmap.width.toFloat() / bitmap.height.toFloat()
            )
        }
        return DrawableResult(
            drawable = bitmap.toDrawable(context.resources),
            isSampled = true,
            dataSource = DataSource.DISK
        )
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
