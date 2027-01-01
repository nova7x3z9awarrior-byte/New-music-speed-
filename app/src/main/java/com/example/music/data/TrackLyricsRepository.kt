package com.example.music.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Extracts real embedded lyrics (ID3v2 USLT/SYLT, MP4 ©lyr, FLAC/OGG Vorbis comments)
 * or sibling .lrc sidecar files when present. Returns null if no lyrics exist for the track.
 */
object TrackLyricsRepository {

    private val lyricsCache = LruCache<String, TrackLyrics>(64)
    private val noLyricsSet = LinkedHashSet<String>()
    private val cacheLock = Any()

    private val lrcLineRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val lrcMetaTagRegex = Regex("""^\[(?:ti|ar|al|au|length|by|re|ve|id):.*]$""", RegexOption.IGNORE_CASE)
    private val lrcOffsetRegex = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)

    suspend fun loadLyricsForTrack(context: Context, track: AudioTrackItem): TrackLyrics? =
        withContext(Dispatchers.IO) {
            val cacheKey = "${track.id}|${track.uri}|${track.sizeBytes}"
            synchronized(cacheLock) {
                lyricsCache.get(cacheKey)?.let { return@withContext it }
                if (cacheKey in noLyricsSet) return@withContext null
            }

            val parsed = runCatching {
                val sidecarText = loadSiblingLrcText(context, track)
                if (!sidecarText.isNullOrBlank()) {
                    parseLyricsText(sidecarText)
                } else {
                    extractEmbeddedLyrics(context, track)
                }
            }.getOrNull()

            synchronized(cacheLock) {
                if (parsed != null && parsed.lines.isNotEmpty()) {
                    lyricsCache.put(cacheKey, parsed)
                } else {
                    if (noLyricsSet.size > 256) {
                        noLyricsSet.clear()
                    }
                    noLyricsSet.add(cacheKey)
                }
            }
            parsed
        }

    fun invalidateTrackCache(trackId: String) {
        synchronized(cacheLock) {
            val snapshotKeys = lyricsCache.snapshot().keys
            snapshotKeys.filter { it.startsWith("$trackId|") }.forEach { lyricsCache.remove(it) }
            noLyricsSet.removeAll { it.startsWith("$trackId|") }
        }
    }

    internal fun parseLyricsText(rawText: String): TrackLyrics? {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isBlank()) return null

        var offsetMs = 0L
        val rawLines = normalized.split('\n')
        val syncedEntries = mutableListOf<LyricLine>()
        var hasTimestampedLines = false

        for (raw in rawLines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val offsetMatch = lrcOffsetRegex.matchEntire(trimmed)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            if (lrcMetaTagRegex.matches(trimmed)) continue

            val matches = lrcLineRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                hasTimestampedLines = true
                val textStart = matches.last().range.last + 1
                val cleanText = trimmed.substring(textStart).trim()
                if (cleanText.isNotEmpty()) {
                    for (m in matches) {
                        val min = m.groupValues[1].toLongOrNull() ?: 0L
                        val sec = m.groupValues[2].toLongOrNull() ?: 0L
                        val fracStr = m.groupValues[3]
                        val fracMs = when (fracStr.length) {
                            0 -> 0L
                            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                            else -> (fracStr.take(3).toLongOrNull() ?: 0L)
                        }
                        val totalMs = ((min * 60L + sec) * 1000L + fracMs - offsetMs).coerceAtLeast(0L)
                        syncedEntries.add(LyricLine(timeMs = totalMs, text = cleanText))
                    }
                }
            }
        }

        if (hasTimestampedLines && syncedEntries.isNotEmpty()) {
            val sorted = syncedEntries.sortedBy { it.timeMs ?: 0L }
            return TrackLyrics(lines = sorted, isSynced = true)
        }

        val plainLines = rawLines
            .map { it.trim() }
            .filter { it.isNotEmpty() && !lrcMetaTagRegex.matches(it) }
            .map { LyricLine(timeMs = null, text = it) }
        return if (plainLines.isNotEmpty()) TrackLyrics(lines = plainLines, isSynced = false) else null
    }

    private fun loadSiblingLrcText(context: Context, track: AudioTrackItem): String? {
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return null
        if (uri.scheme == "file" && uri.path != null) {
            val audioFile = File(uri.path!!)
            val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
            if (lrcFile.exists() && lrcFile.canRead() && lrcFile.length() in 1L..512_000L) {
                return runCatching { lrcFile.readText(Charsets.UTF_8) }.getOrNull()
            }
        } else if (uri.scheme == "content") {
            @Suppress("DEPRECATION")
            val filePath = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Audio.Media.DATA),
                    null,
                    null,
                    null
                )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
            if (!filePath.isNullOrBlank()) {
                val audioFile = File(filePath)
                val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
                if (lrcFile.exists() && lrcFile.canRead() && lrcFile.length() in 1L..512_000L) {
                    return runCatching { lrcFile.readText(Charsets.UTF_8) }.getOrNull()
                }
                // Scoped storage fallback via MediaStore.Files
                val baseNameLrc = "${audioFile.nameWithoutExtension}.lrc"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val filesUri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
                    val lrcUri = runCatching {
                        context.contentResolver.query(
                            filesUri,
                            arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DATA),
                            "${MediaStore.Files.FileColumns.DISPLAY_NAME} = ?",
                            arrayOf(baseNameLrc),
                            null
                        )?.use { c ->
                            while (c.moveToNext()) {
                                val dataIdx = c.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                                val candPath = if (dataIdx >= 0) c.getString(dataIdx) else null
                                if (candPath == lrcFile.absolutePath || candPath.isNullOrBlank()) {
                                    val id = c.getLong(0)
                                    return@use Uri.withAppendedPath(filesUri, id.toString())
                                }
                            }
                            null
                        }
                    }.getOrNull()
                    if (lrcUri != null) {
                        return runCatching {
                            context.contentResolver.openInputStream(lrcUri)?.use { stream ->
                                stream.readNBytesUpTo(262_144).toString(Charsets.UTF_8)
                            }
                        }.getOrNull()
                    }
                }
            }
        }
        return null
    }

    private fun extractEmbeddedLyrics(context: Context, track: AudioTrackItem): TrackLyrics? {
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return null
        val streamProvider: () -> InputStream? = {
            if (uri.scheme == "file" && uri.path != null) {
                runCatching { File(uri.path!!).inputStream() }.getOrNull()
            } else {
                runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            }
        }

        val header = streamProvider()?.use { it.readNBytesUpTo(64) } ?: return null
        if (header.size < 12) return null

        // 1. ID3v2 header ("ID3")
        if (header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()) {
            streamProvider()?.use { stream ->
                parseId3v2Lyrics(stream)?.let { return it }
            }
        }

        // 2. FLAC header ("fLaC")
        if (header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() && header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()) {
            streamProvider()?.use { stream ->
                parseFlacLyrics(stream)?.let { return it }
            }
        }

        // 3. OGG header ("OggS")
        if (header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() && header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte()) {
            streamProvider()?.use { stream ->
                parseOggVorbisCommentLyrics(stream)?.let { return it }
            }
        }

        // 4. MP4 / M4A ("ftyp" at offset 4)
        if (header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() && header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()) {
            val fileObj = if (uri.scheme == "file" && uri.path != null) File(uri.path!!) else null
            if (fileObj != null && fileObj.exists()) {
                parseMp4LyricsFromFile(fileObj)?.let { return it }
            } else {
                streamProvider()?.use { stream ->
                    parseMp4LyricsFromStream(stream)?.let { return it }
                }
            }
        }

        return null
    }

    private fun parseId3v2Lyrics(stream: InputStream): TrackLyrics? {
        val header = stream.readExact(10) ?: return null
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) return null
        val majorVersion = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagSize = readSynchsafeInt(header, 6).coerceAtMost(4 * 1024 * 1024)
        if (tagSize <= 0) return null

        val rawTag = stream.readExact(tagSize) ?: return null
        val tagData = if ((flags and 0x80) != 0) removeId3Unsync(rawTag) else rawTag

        var offset = 0
        // Skip extended header if present
        if ((flags and 0x40) != 0 && tagData.size >= 4) {
            val extSize = if (majorVersion >= 4) readSynchsafeInt(tagData, 0) else readBigEndianInt(tagData, 0) + 4
            offset += extSize.coerceAtLeast(0)
        }

        var unsyncedText: String? = null
        var syncedLines: List<LyricLine>? = null

        val frameHeaderSize = if (majorVersion == 2) 6 else 10
        while (offset + frameHeaderSize <= tagData.size) {
            if (tagData[offset].toInt() == 0) break // padding
            val frameId: String
            val frameSize: Int
            if (majorVersion == 2) {
                frameId = String(tagData, offset, 3, StandardCharsets.US_ASCII)
                frameSize = ((tagData[offset + 3].toInt() and 0xFF) shl 16) or
                    ((tagData[offset + 4].toInt() and 0xFF) shl 8) or
                    (tagData[offset + 5].toInt() and 0xFF)
            } else {
                frameId = String(tagData, offset, 4, StandardCharsets.US_ASCII)
                frameSize = if (majorVersion >= 4) {
                    readSynchsafeInt(tagData, offset + 4)
                } else {
                    readBigEndianInt(tagData, offset + 4)
                }
            }
            offset += frameHeaderSize
            if (frameSize <= 0 || offset + frameSize > tagData.size) break

            if (frameId == "USLT" || frameId == "ULT") {
                decodeId3Uslt(tagData, offset, frameSize)?.let { text ->
                    if (unsyncedText.isNullOrBlank()) unsyncedText = text
                }
            } else if (frameId == "SYLT" || frameId == "SLT") {
                val parsedSylt = decodeId3Sylt(tagData, offset, frameSize)
                if (parsedSylt.isNotEmpty() && syncedLines == null) {
                    syncedLines = parsedSylt
                }
            }
            offset += frameSize
        }

        if (!unsyncedText.isNullOrBlank()) {
            val parsedUslt = parseLyricsText(unsyncedText!!)
            if (parsedUslt != null && parsedUslt.isSynced) return parsedUslt
            if (!syncedLines.isNullOrEmpty()) return TrackLyrics(lines = syncedLines, isSynced = true)
            return parsedUslt
        }
        if (!syncedLines.isNullOrEmpty()) {
            return TrackLyrics(lines = syncedLines, isSynced = true)
        }
        return null
    }

    private fun decodeId3Uslt(data: ByteArray, start: Int, len: Int): String? {
        if (len <= 5) return null
        val encoding = data[start].toInt() and 0xFF
        // Skip encoding(1) + language(3)
        val payloadStart = start + 4
        val end = start + len
        if (payloadStart >= end) return null

        val descEnd = findNullTerminator(data, payloadStart, end, encoding)
        val textStart = when {
            descEnd < 0 -> payloadStart
            encoding == 1 || encoding == 2 -> (descEnd + 2).coerceAtMost(end)
            else -> (descEnd + 1).coerceAtMost(end)
        }
        if (textStart >= end) return null
        return decodeId3TextBytes(data, textStart, end - textStart, encoding).trim().takeIf { it.isNotBlank() }
    }

    private fun decodeId3Sylt(data: ByteArray, start: Int, len: Int): List<LyricLine> {
        if (len <= 7) return emptyList()
        val encoding = data[start].toInt() and 0xFF
        val timeFormat = data[start + 4].toInt() and 0xFF
        if (timeFormat != 2) return emptyList() // only milliseconds format is directly mappable
        val end = start + len
        var pos = start + 6
        val descEnd = findNullTerminator(data, pos, end, encoding)
        pos = when {
            descEnd < 0 -> return emptyList()
            encoding == 1 || encoding == 2 -> (descEnd + 2).coerceAtMost(end)
            else -> (descEnd + 1).coerceAtMost(end)
        }
        val lines = mutableListOf<LyricLine>()
        val currentLine = StringBuilder()
        var currentLineStartMs: Long? = null

        while (pos < end) {
            val termPos = findNullTerminator(data, pos, end, encoding)
            if (termPos < 0) break
            val syllable = decodeId3TextBytes(data, pos, termPos - pos, encoding)
            val nextPos = if (encoding == 1 || encoding == 2) termPos + 2 else termPos + 1
            if (nextPos + 4 > end) break
            val tsMs = ((data[nextPos].toLong() and 0xFF) shl 24) or
                ((data[nextPos + 1].toLong() and 0xFF) shl 16) or
                ((data[nextPos + 2].toLong() and 0xFF) shl 8) or
                (data[nextPos + 3].toLong() and 0xFF)
            pos = nextPos + 4

            if (syllable.startsWith("\n") || syllable.startsWith("\r")) {
                val built = currentLine.toString().trim()
                if (built.isNotEmpty()) {
                    lines.add(LyricLine(timeMs = currentLineStartMs ?: tsMs, text = built))
                }
                currentLine.clear()
                currentLineStartMs = tsMs
                currentLine.append(syllable.trimStart('\r', '\n'))
            } else {
                if (currentLineStartMs == null) currentLineStartMs = tsMs
                currentLine.append(syllable)
            }
        }
        val trailing = currentLine.toString().trim()
        if (trailing.isNotEmpty()) {
            lines.add(LyricLine(timeMs = currentLineStartMs ?: 0L, text = trailing))
        }
        return lines.sortedBy { it.timeMs ?: 0L }
    }

    private fun parseFlacLyrics(stream: InputStream): TrackLyrics? {
        val marker = stream.readExact(4) ?: return null
        if (String(marker, StandardCharsets.US_ASCII) != "fLaC") return null
        var isLast = false
        while (!isLast) {
            val hdr = stream.readExact(4) ?: break
            val b0 = hdr[0].toInt() and 0xFF
            isLast = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val length = ((hdr[1].toInt() and 0xFF) shl 16) or
                ((hdr[2].toInt() and 0xFF) shl 8) or
                (hdr[3].toInt() and 0xFF)
            if (length <= 0 || length > 4 * 1024 * 1024) break
            if (blockType == 4) { // VORBIS_COMMENT
                val commentBytes = stream.readExact(length) ?: break
                extractVorbisCommentLyrics(commentBytes, 0)?.let { return parseLyricsText(it) }
                return null
            } else {
                skipFully(stream, length.toLong())
            }
        }
        return null
    }

    private fun parseOggVorbisCommentLyrics(stream: InputStream): TrackLyrics? {
        val chunk = stream.readNBytesUpTo(131_072)
        val vorbisMarker = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
        val opusMarker = "OpusTags".toByteArray(StandardCharsets.US_ASCII)
        val vIdx = indexOfBytes(chunk, vorbisMarker)
        if (vIdx >= 0) {
            extractVorbisCommentLyrics(chunk, vIdx + vorbisMarker.size)?.let { return parseLyricsText(it) }
        }
        val oIdx = indexOfBytes(chunk, opusMarker)
        if (oIdx >= 0) {
            extractVorbisCommentLyrics(chunk, oIdx + opusMarker.size)?.let { return parseLyricsText(it) }
        }
        return null
    }

    private fun extractVorbisCommentLyrics(data: ByteArray, startOffset: Int): String? {
        var pos = startOffset
        if (pos + 4 > data.size) return null
        val vendorLen = readLittleEndianInt(data, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > data.size) return null
        pos += vendorLen
        val count = readLittleEndianInt(data, pos)
        pos += 4
        if (count <= 0 || count > 500) return null

        var synced: String? = null
        var unsynced: String? = null
        for (i in 0 until count) {
            if (pos + 4 > data.size) break
            val len = readLittleEndianInt(data, pos)
            pos += 4
            if (len <= 0 || pos + len > data.size) break
            val entry = String(data, pos, len, StandardCharsets.UTF_8)
            pos += len
            val eqIdx = entry.indexOf('=')
            if (eqIdx > 0) {
                val key = entry.substring(0, eqIdx).trim().uppercase()
                val value = entry.substring(eqIdx + 1).trim()
                if (value.isNotEmpty()) {
                    when (key) {
                        "SYNCEDLYRICS" -> if (synced == null) synced = value
                        "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS" -> if (unsynced == null) unsynced = value
                    }
                }
            }
        }
        return synced ?: unsynced
    }

    private fun parseMp4LyricsFromFile(file: File): TrackLyrics? {
        file.inputStream().use { stream ->
            return parseMp4LyricsFromStream(stream)
        }
    }

    private fun parseMp4LyricsFromStream(stream: InputStream): TrackLyrics? {
        val maxRead = 4 * 1024 * 1024
        val bytes = stream.readNBytesUpTo(maxRead)
        // Search for ilst ©lyr atom signature (`©` = 0xA9, 'l', 'y', 'r')
        val lyrMarker = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())
        var searchFrom = 0
        while (searchFrom < bytes.size) {
            val idx = indexOfBytes(bytes, lyrMarker, searchFrom)
            if (idx < 4) break
            val atomSize = readBigEndianInt(bytes, idx - 4)
            if (atomSize in 16..512_000 && idx - 4 + atomSize <= bytes.size) {
                // Inside ©lyr atom look for 'data' sub-atom
                var subPos = idx + 4
                val atomEnd = idx - 4 + atomSize
                while (subPos + 16 <= atomEnd) {
                    val subSize = readBigEndianInt(bytes, subPos)
                    val subType = String(bytes, subPos + 4, 4, StandardCharsets.US_ASCII)
                    if (subSize < 16 || subPos + subSize > atomEnd) break
                    if (subType == "data" && subSize > 16) {
                        val dataType = readBigEndianInt(bytes, subPos + 8)
                        val textBytesStart = subPos + 16
                        val textBytesLen = subSize - 16
                        val charset = if (dataType == 2) StandardCharsets.UTF_16BE else StandardCharsets.UTF_8
                        val raw = String(bytes, textBytesStart, textBytesLen, charset).trim()
                        if (raw.isNotBlank()) return parseLyricsText(raw)
                    }
                    subPos += subSize
                }
            }
            searchFrom = idx + 4
        }
        return null
    }

    private fun readSynchsafeInt(b: ByteArray, offset: Int): Int {
        if (offset + 4 > b.size) return 0
        return ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)
    }

    private fun readBigEndianInt(b: ByteArray, offset: Int): Int {
        if (offset + 4 > b.size) return 0
        return ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)
    }

    private fun readLittleEndianInt(b: ByteArray, offset: Int): Int {
        if (offset + 4 > b.size) return 0
        return (b[offset].toInt() and 0xFF) or
            ((b[offset + 1].toInt() and 0xFF) shl 8) or
            ((b[offset + 2].toInt() and 0xFF) shl 16) or
            ((b[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun removeId3Unsync(src: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(src.size)
        var i = 0
        while (i < src.size) {
            val b = src[i].toInt() and 0xFF
            out.write(b)
            if (b == 0xFF && i + 1 < src.size && src[i + 1].toInt() == 0x00) {
                i += 2
            } else {
                i++
            }
        }
        return out.toByteArray()
    }

    private fun findNullTerminator(data: ByteArray, start: Int, end: Int, encoding: Int): Int {
        return if (encoding == 1 || encoding == 2) {
            var i = start
            while (i + 1 < end) {
                if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i
                i += 2
            }
            -1
        } else {
            var i = start
            while (i < end) {
                if (data[i].toInt() == 0) return i
                i++
            }
            -1
        }
    }

    private fun decodeId3TextBytes(data: ByteArray, offset: Int, len: Int, encoding: Int): String {
        if (len <= 0) return ""
        val charset: Charset = when (encoding) {
            1 -> StandardCharsets.UTF_16
            2 -> StandardCharsets.UTF_16BE
            3 -> StandardCharsets.UTF_8
            else -> StandardCharsets.ISO_8859_1
        }
        return String(data, offset, len, charset).replace("\u0000", "")
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, start: Int = 0): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in start..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun InputStream.readExact(count: Int): ByteArray? {
        val buf = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = read(buf, read, count - read)
            if (n < 0) return if (read == count) buf else null
            read += n
        }
        return buf
    }

    private fun InputStream.readNBytesUpTo(maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buf.size, maxBytes - total)
            val n = read(buf, 0, toRead)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private fun skipFully(stream: InputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped <= 0L) {
                if (stream.read() < 0) break
                remaining -= 1L
            } else {
                remaining -= skipped
            }
        }
    }
}
