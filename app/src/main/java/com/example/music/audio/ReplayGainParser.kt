package com.example.music.audio

import android.content.Context
import android.net.Uri
import android.util.Log
import android.util.LruCache
import java.io.File
import java.io.InputStream
import kotlin.math.pow

/**
 * Lightweight parser for embedded ReplayGain (ID3v2 / Vorbis / Opus R128) loudness tags.
 * Returns a linear playback volume multiplier clamped to prevent clipping (<= 1.0f).
 */
object ReplayGainParser {
    private const val TAG = "ReplayGainParser"
    private val gainCache = LruCache<String, Float>(256)
    private val dbRegex = Regex("([-+]?\\d+(?:\\.\\d+)?)\\s*dB", RegexOption.IGNORE_CASE)
    private val r128Regex = Regex("R128_TRACK_GAIN[=\\s]+([-+]?\\d+)", RegexOption.IGNORE_CASE)
    private val rgRegex = Regex("REPLAYGAIN_TRACK_GAIN\\x00?=?\\s*([-+]?\\d+(?:\\.\\d+)?)\\s*dB", RegexOption.IGNORE_CASE)

    fun clearCache() {
        synchronized(gainCache) {
            gainCache.evictAll()
        }
    }

    fun readTrackVolumeMultiplier(context: Context, uri: Uri?): Float {
        if (uri == null) return 1f
        val key = uri.toString()
        synchronized(gainCache) {
            gainCache.get(key)?.let { return it }
        }
        val gainDb = try {
            val stream: InputStream = if (uri.scheme == "file" && uri.path != null) {
                val f = File(uri.path!!)
                if (!f.exists() || !f.canRead()) return 1f
                f.inputStream()
            } else {
                context.contentResolver.openInputStream(uri) ?: return 1f
            }
            stream.use { input ->
                val maxRead = 192 * 1024
                val buf = ByteArray(maxRead)
                var total = 0
                while (total < maxRead) {
                    val read = input.read(buf, total, maxRead - total)
                    if (read <= 0) break
                    total += read
                }
                if (total <= 16) null else parseGainDbFromHeader(buf, total)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed reading ReplayGain tag for $key", t)
            null
        }

        val linear = if (gainDb != null && gainDb.isFinite()) {
            // Apply attenuation safely; clamp <= 1.0f on ExoPlayer's 0..1 volume scalar to prevent clipping.
            val clampedDb = gainDb.coerceIn(-18f, 0f)
            10.0.pow(clampedDb / 20.0).toFloat().coerceIn(0.15f, 1.0f)
        } else {
            1.0f
        }
        synchronized(gainCache) {
            gainCache.put(key, linear)
        }
        return linear
    }

    private fun parseGainDbFromHeader(buf: ByteArray, len: Int): Float? {
        // Scan ASCII representation of header tags for Vorbis/Opus/ID3v2 TXXX loudness entries
        val headerText = String(buf, 0, len, Charsets.ISO_8859_1)

        rgRegex.find(headerText)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { return it }

        // Opus / R128 stores gain in Q7.8 fixed point (1/256 dB), relative to -23 LUFS
        r128Regex.find(headerText)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { raw ->
            return (raw / 256f) + 5f // normalize roughly toward ReplayGain -18 LUFS target
        }

        val idx = headerText.indexOf("REPLAYGAIN_TRACK_GAIN", ignoreCase = true)
        if (idx >= 0) {
            val end = (idx + 64).coerceAtMost(headerText.length)
            dbRegex.find(headerText.substring(idx, end))?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let {
                return it
            }
        }
        return null
    }
}
