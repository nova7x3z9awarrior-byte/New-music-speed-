package com.example.audio

import java.io.ByteArrayOutputStream
import java.io.File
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

    fun writeM4aMetadata(mp4File: File, meta: ExportSourceMetadata): Boolean {
        val hasAny = meta.title.isNotBlank() ||
            !meta.artist.isNullOrBlank() ||
            !meta.album.isNullOrBlank() ||
            !meta.albumArtist.isNullOrBlank() ||
            !meta.genre.isNullOrBlank() ||
            !meta.year.isNullOrBlank() ||
            (meta.artworkBytes != null && meta.artworkBytes.isNotEmpty())
        if (!hasAny || !mp4File.exists() || mp4File.length() < 16L) return false

        return try {
            val udtaBox = buildUdtaBox(meta) ?: return false
            val fileLen = mp4File.length()
            if (fileLen > Int.MAX_VALUE.toLong()) return false

            val topBoxes = parseFileBoxes(mp4File, fileLen)
            val moovBox = topBoxes.firstOrNull { it.type == "moov" } ?: return false
            val moovPayloadSize = moovBox.end - moovBox.contentStart
            if (moovPayloadSize <= 0L || moovPayloadSize > 64L * 1024L * 1024L) return false
            val mdatBox = topBoxes.firstOrNull { it.type == "mdat" }

            val moovBytes = ByteArray(moovPayloadSize.toInt())
            RandomAccessFile(mp4File, "r").use { raf ->
                raf.seek(moovBox.contentStart)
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
            val moovSizeDelta = rawNewMoovPayload.size.toLong() - moovPayloadSize

            val finalMoovPayload = if (mdatBox != null && moovBox.start < mdatBox.start && moovSizeDelta != 0L) {
                shiftChunkOffsetsInMoov(rawNewMoovPayload, moovSizeDelta) ?: return false
            } else {
                rawNewMoovPayload
            }
            val newMoovBox = makeBox("moov", finalMoovPayload)

            val tempOut = File(mp4File.parentFile ?: mp4File.absoluteFile.parentFile, "${mp4File.name}.meta.tmp")
            try {
                val copyBuf = ByteArray(64 * 1024)
                RandomAccessFile(mp4File, "r").use { src ->
                    tempOut.outputStream().buffered(64 * 1024).use { dst ->
                        for (box in topBoxes) {
                            if (box.type == "moov") {
                                dst.write(newMoovBox)
                            } else {
                                src.seek(box.start)
                                var remaining = box.end - box.start
                                while (remaining > 0L) {
                                    val toRead = minOf(remaining, copyBuf.size.toLong()).toInt()
                                    val read = src.read(copyBuf, 0, toRead)
                                    if (read <= 0) break
                                    dst.write(copyBuf, 0, read)
                                    remaining -= read.toLong()
                                }
                            }
                        }
                        dst.flush()
                    }
                }
                if (tempOut.length() > 16L) {
                    if (mp4File.delete() && tempOut.renameTo(mp4File)) {
                        return true
                    }
                    tempOut.copyTo(mp4File, overwrite = true)
                    tempOut.delete()
                    return true
                }
                tempOut.delete()
                false
            } catch (_: Throwable) {
                try { tempOut.delete() } catch (_: Throwable) {}
                false
            }
        } catch (_: Throwable) {
            false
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

                val totalRiffLen = (raf.length() - 8L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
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

    private data class FileMp4Box(
        val type: String,
        val start: Long,
        val contentStart: Long,
        val end: Long
    )

    private fun parseFileBoxes(file: File, fileEnd: Long): List<FileMp4Box> {
        val list = mutableListOf<FileMp4Box>()
        val hdr = ByteArray(16)
        RandomAccessFile(file, "r").use { raf ->
            var pos = 0L
            while (pos + 8L <= fileEnd) {
                raf.seek(pos)
                raf.readFully(hdr, 0, 8)
                val size32 = readUInt32(hdr, 0)
                val type = String(hdr, 4, 4, Charsets.US_ASCII)
                var headerSize = 8L
                val boxSizeLong = when (size32) {
                    0L -> fileEnd - pos
                    1L -> {
                        if (pos + 16L > fileEnd) break
                        raf.readFully(hdr, 8, 8)
                        headerSize = 16L
                        readInt64(hdr, 8)
                    }
                    else -> size32
                }
                if (boxSizeLong < headerSize || pos + boxSizeLong > fileEnd) break
                val boxEnd = pos + boxSizeLong
                list.add(FileMp4Box(type, pos, pos + headerSize, boxEnd))
                pos = boxEnd
            }
        }
        return list
    }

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
                            if (updated < 0L || updated > 0xFFFFFFFFL) return false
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
                    if (!shiftChunkOffsetsRecursive(bytes, box.contentStart, box.end, delta)) return false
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
