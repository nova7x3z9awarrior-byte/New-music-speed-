package com.example.music.audio

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class ExportSourceMetadata(
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val year: String? = null,
    val artworkBytes: ByteArray? = null
)

/**
 * Writes standard metadata and embedded cover art into exported M4A (MP4 iTunes-style ilst)
 * and WAV (RIFF LIST/INFO) files so exported songs retain tags and artwork.
 */
internal object AudioMetadataInjector {

    private data class TopLevelBoxSpan(
        val type: String,
        val start: Long,
        val headerSize: Int,
        val end: Long
    )

    fun writeM4aMetadata(mp4File: File, meta: ExportSourceMetadata): Boolean {
        val hasAny = meta.title.isNotBlank() ||
            !meta.artist.isNullOrBlank() ||
            !meta.album.isNullOrBlank() ||
            !meta.albumArtist.isNullOrBlank() ||
            !meta.genre.isNullOrBlank() ||
            !meta.year.isNullOrBlank() ||
            (meta.artworkBytes != null && meta.artworkBytes.isNotEmpty())
        if (!hasAny || !mp4File.exists() || mp4File.length() < 16L) return false

        var tempOut: File? = null
        return try {
            val udtaBox = buildUdtaBox(meta) ?: return false
            val fileLen = mp4File.length()
            val topBoxes = mutableListOf<TopLevelBoxSpan>()
            var moovSpan: TopLevelBoxSpan? = null
            var mdatSpan: TopLevelBoxSpan? = null

            RandomAccessFile(mp4File, "r").use { raf ->
                val hdr = ByteArray(16)
                var pos = 0L
                while (pos + 8L <= fileLen) {
                    raf.seek(pos)
                    val readHdr = raf.read(hdr, 0, 8)
                    if (readHdr < 8) break
                    val size32 = readUInt32(hdr, 0)
                    val type = String(hdr, 4, 4, Charsets.US_ASCII)
                    var headerSize = 8
                    val boxSizeLong = when (size32) {
                        0L -> fileLen - pos
                        1L -> {
                            if (pos + 16L > fileLen) break
                            val readExt = raf.read(hdr, 8, 8)
                            if (readExt < 8) break
                            headerSize = 16
                            readInt64(hdr, 8)
                        }
                        else -> size32
                    }
                    if (boxSizeLong < headerSize || pos + boxSizeLong > fileLen) break
                    val span = TopLevelBoxSpan(type, pos, headerSize, pos + boxSizeLong)
                    topBoxes.add(span)
                    if (type == "moov" && moovSpan == null) moovSpan = span
                    if (type == "mdat" && mdatSpan == null) mdatSpan = span
                    pos = span.end
                }
            }

            val moovBox = moovSpan ?: return false
            val moovPayloadLenLong = moovBox.end - (moovBox.start + moovBox.headerSize)
            if (moovPayloadLenLong <= 0L || moovPayloadLenLong > 32L * 1024L * 1024L) return false

            val moovBytes = ByteArray(moovPayloadLenLong.toInt())
            RandomAccessFile(mp4File, "r").use { raf ->
                raf.seek(moovBox.start + moovBox.headerSize)
                raf.readFully(moovBytes)
            }

            val moovChildren = parseBoxes(moovBytes, 0, moovBytes.size)
            val moovPayloadWithoutUdta = ByteArrayOutputStream(moovBytes.size)
            for (child in moovChildren) {
                if (child.type != "udta") {
                    moovPayloadWithoutUdta.write(moovBytes, child.start, child.end - child.start)
                }
            }
            val rawNewMoovPayload = moovPayloadWithoutUdta.toByteArray() + udtaBox
            val newMoovHeaderSize = if (rawNewMoovPayload.size.toLong() + 8L > 0xFFFF_FFFFL) 16L else 8L
            val moovSizeDelta = (rawNewMoovPayload.size.toLong() + newMoovHeaderSize) - (moovBox.end - moovBox.start)

            val finalMoovPayload = if (mdatSpan != null && moovBox.start < mdatSpan.start && moovSizeDelta != 0L) {
                shiftChunkOffsetsInMoov(rawNewMoovPayload, moovSizeDelta) ?: return false
            } else {
                rawNewMoovPayload
            }
            val newMoovBox = makeBox("moov", finalMoovPayload)

            val parentDir = mp4File.parentFile ?: mp4File.absoluteFile.parentFile
            val outFile = File.createTempFile("m4a_tag_", ".tmp", parentDir)
            tempOut = outFile

            val copyBuf = ByteArray(64 * 1024)
            RandomAccessFile(mp4File, "r").use { raf ->
                FileOutputStream(outFile).use { fos ->
                    for (box in topBoxes) {
                        if (box.type == "moov" && box.start == moovBox.start) {
                            fos.write(newMoovBox)
                        } else {
                            raf.seek(box.start)
                            var remaining = box.end - box.start
                            while (remaining > 0L) {
                                val chunk = minOf(remaining, copyBuf.size.toLong()).toInt()
                                val n = raf.read(copyBuf, 0, chunk)
                                if (n <= 0) break
                                fos.write(copyBuf, 0, n)
                                remaining -= n
                            }
                        }
                    }
                }
            }

            if (!outFile.renameTo(mp4File)) {
                outFile.inputStream().use { inp ->
                    FileOutputStream(mp4File).use { fos ->
                        inp.copyTo(fos)
                    }
                }
                outFile.delete()
            }
            tempOut = null
            true
        } catch (_: Throwable) {
            false
        } finally {
            try { tempOut?.delete() } catch (_: Throwable) {}
        }
    }

    fun appendWavInfoChunk(wavFile: File, meta: ExportSourceMetadata): Boolean {
        val entries = buildList {
            meta.title.takeIf { it.isNotBlank() }?.let { add("INAM" to it) }
            meta.artist?.takeIf { it.isNotBlank() }?.let { add("IART" to it) }
            meta.album?.takeIf { it.isNotBlank() }?.let { add("IPRD" to it) }
            meta.genre?.takeIf { it.isNotBlank() }?.let { add("IGNR" to it) }
            meta.year?.takeIf { it.isNotBlank() }?.let { add("ICRD" to it) }
        }
        if (entries.isEmpty() || !wavFile.exists() || wavFile.length() < 44L) return false

        return try {
            val infoContent = ByteArrayOutputStream()
            infoContent.write("INFO".toByteArray(Charsets.US_ASCII))
            for ((tag, value) in entries) {
                val strBytes = value.toByteArray(Charsets.UTF_8) + byteArrayOf(0)
                val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                header.put(tag.toByteArray(Charsets.US_ASCII))
                header.putInt(strBytes.size)
                infoContent.write(header.array())
                infoContent.write(strBytes)
                if ((strBytes.size and 1) != 0) {
                    infoContent.write(0)
                }
            }
            val listPayload = infoContent.toByteArray()
            val listHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            listHeader.put("LIST".toByteArray(Charsets.US_ASCII))
            listHeader.putInt(listPayload.size)

            RandomAccessFile(wavFile, "rw").use { raf ->
                if (raf.length() % 2L != 0L) {
                    raf.seek(raf.length())
                    raf.write(0)
                }
                raf.seek(raf.length())
                raf.write(listHeader.array())
                raf.write(listPayload)

                val totalRiffLen = (raf.length() - 8L).coerceIn(0L, 0xFFFF_FFFFL).toInt()
                val sizeBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                sizeBuf.putInt(totalRiffLen)
                raf.seek(4L)
                raf.write(sizeBuf.array())
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private data class Mp4Box(
        val type: String,
        val start: Int,
        val contentStart: Int,
        val end: Int
    )

    private fun parseBoxes(bytes: ByteArray, start: Int, end: Int): List<Mp4Box> {
        val list = mutableListOf<Mp4Box>()
        var pos = start
        while (pos + 8 <= end) {
            val size32 = readUInt32(bytes, pos)
            val type = String(bytes, pos + 4, 4, Charsets.US_ASCII)
            var headerSize = 8
            val boxSizeLong = when (size32) {
                0L -> (end - pos).toLong()
                1L -> {
                    if (pos + 16 > end) break
                    headerSize = 16
                    readInt64(bytes, pos + 8)
                }
                else -> size32
            }
            if (boxSizeLong < headerSize || pos + boxSizeLong > end) break
            val boxEnd = (pos + boxSizeLong).toInt()
            list.add(Mp4Box(type, pos, pos + headerSize, boxEnd))
            pos = boxEnd
        }
        return list
    }

    private fun shiftChunkOffsetsInMoov(moovPayload: ByteArray, delta: Long): ByteArray? {
        val copy = moovPayload.copyOf()
        return if (shiftChunkOffsetsRecursive(copy, 0, copy.size, delta)) copy else null
    }

    private fun shiftChunkOffsetsRecursive(bytes: ByteArray, start: Int, end: Int, delta: Long): Boolean {
        val boxes = parseBoxes(bytes, start, end)
        for (box in boxes) {
            when (box.type) {
                "stco" -> {
                    val base = box.contentStart
                    if (base + 8 <= box.end) {
                        val count = readUInt32(bytes, base + 4).toInt()
                        var entryPos = base + 8
                        for (i in 0 until count) {
                            if (entryPos + 4 > box.end) break
                            val cur = readUInt32(bytes, entryPos)
                            val updated = cur + delta
                            if (updated < 0L || updated > 0xFFFF_FFFFL) return false
                            writeInt32(bytes, entryPos, updated.toInt())
                            entryPos += 4
                        }
                    }
                }
                "co64" -> {
                    val base = box.contentStart
                    if (base + 8 <= box.end) {
                        val count = readUInt32(bytes, base + 4).toInt()
                        var entryPos = base + 8
                        for (i in 0 until count) {
                            if (entryPos + 8 > box.end) break
                            val cur = readInt64(bytes, entryPos)
                            val updated = cur + delta
                            if (updated < 0L) return false
                            writeInt64(bytes, entryPos, updated)
                            entryPos += 8
                        }
                    }
                }
                "trak", "mdia", "minf", "stbl" -> {
                    if (!shiftChunkOffsetsRecursive(bytes, box.contentStart, box.end, delta)) {
                        return false
                    }
                }
            }
        }
        return true
    }

    private fun buildUdtaBox(meta: ExportSourceMetadata): ByteArray? {
        val ilstChildren = ByteArrayOutputStream()
        meta.title.takeIf { it.isNotBlank() }?.let { ilstChildren.write(makeTextAtom("\u00A9nam", it)) }
        meta.artist?.takeIf { it.isNotBlank() }?.let { ilstChildren.write(makeTextAtom("\u00A9ART", it)) }
        meta.album?.takeIf { it.isNotBlank() }?.let { ilstChildren.write(makeTextAtom("\u00A9alb", it)) }
        meta.albumArtist?.takeIf { it.isNotBlank() }?.let { ilstChildren.write(makeTextAtom("aART", it)) }
        meta.genre?.takeIf { it.isNotBlank() }?.let { ilstChildren.write(makeTextAtom("\u00A9gen", it)) }
        meta.year?.takeIf { it.isNotBlank() }?.let { ilstChildren.write(makeTextAtom("\u00A9day", it)) }
        meta.artworkBytes?.takeIf { it.isNotEmpty() }?.let { img ->
            val dataType = if (isPng(img)) 14 else 13
            ilstChildren.write(makeTypedAtom("covr", dataType, img))
        }

        val ilstPayload = ilstChildren.toByteArray()
        if (ilstPayload.isEmpty()) return null

        val hdlrPayload = ByteBuffer.allocate(25).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0) // version + flags (4)
            putInt(0) // pre_defined (4)
            put("mdir".toByteArray(Charsets.US_ASCII)) // handler_type (4)
            put("appl".toByteArray(Charsets.US_ASCII)) // reserved[0] (4)
            putInt(0) // reserved[1] (4)
            putInt(0) // reserved[2] (4)
            put(0) // empty name null-terminator (1)
        }.array()

        val hdlrBox = makeBox("hdlr", hdlrPayload)
        val ilstBox = makeBox("ilst", ilstPayload)

        val metaPayload = ByteArrayOutputStream().apply {
            write(ByteArray(4)) // FullBox version + flags
            write(hdlrBox)
            write(ilstBox)
        }.toByteArray()

        val metaBox = makeBox("meta", metaPayload)
        return makeBox("udta", metaBox)
    }

    private fun makeTextAtom(fourCc: String, value: String): ByteArray {
        return makeTypedAtom(fourCc, 1, value.toByteArray(Charsets.UTF_8))
    }

    private fun makeTypedAtom(fourCc: String, dataType: Int, valueBytes: ByteArray): ByteArray {
        val dataPayload = ByteBuffer.allocate(8 + valueBytes.size).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(dataType) // version(0) + 24-bit type
            putInt(0) // locale
            put(valueBytes)
        }.array()
        val dataBox = makeBox("data", dataPayload)
        return makeBox(fourCc, dataBox)
    }

    private fun makeBox(type: String, payload: ByteArray): ByteArray {
        val fourCc = type.toByteArray(Charsets.ISO_8859_1)
        require(fourCc.size == 4) { "Invalid box type: $type" }
        val buf = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(8 + payload.size)
        buf.put(fourCc)
        buf.put(payload)
        return buf.array()
    }

    private fun isPng(bytes: ByteArray): Boolean {
        return bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
    }

    private fun readUInt32(b: ByteArray, offset: Int): Long {
        return ((b[offset].toLong() and 0xFF) shl 24) or
            ((b[offset + 1].toLong() and 0xFF) shl 16) or
            ((b[offset + 2].toLong() and 0xFF) shl 8) or
            (b[offset + 3].toLong() and 0xFF)
    }

    private fun readInt64(b: ByteArray, offset: Int): Long {
        return ((b[offset].toLong() and 0xFF) shl 56) or
            ((b[offset + 1].toLong() and 0xFF) shl 48) or
            ((b[offset + 2].toLong() and 0xFF) shl 40) or
            ((b[offset + 3].toLong() and 0xFF) shl 32) or
            ((b[offset + 4].toLong() and 0xFF) shl 24) or
            ((b[offset + 5].toLong() and 0xFF) shl 16) or
            ((b[offset + 6].toLong() and 0xFF) shl 8) or
            (b[offset + 7].toLong() and 0xFF)
    }

    private fun writeInt32(b: ByteArray, offset: Int, value: Int) {
        b[offset] = ((value ushr 24) and 0xFF).toByte()
        b[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        b[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        b[offset + 3] = (value and 0xFF).toByte()
    }

    private fun writeInt64(b: ByteArray, offset: Int, value: Long) {
        b[offset] = ((value ushr 56) and 0xFF).toByte()
        b[offset + 1] = ((value ushr 48) and 0xFF).toByte()
        b[offset + 2] = ((value ushr 40) and 0xFF).toByte()
        b[offset + 3] = ((value ushr 32) and 0xFF).toByte()
        b[offset + 4] = ((value ushr 24) and 0xFF).toByte()
        b[offset + 5] = ((value ushr 16) and 0xFF).toByte()
        b[offset + 6] = ((value ushr 8) and 0xFF).toByte()
        b[offset + 7] = (value and 0xFF).toByte()
    }
}
