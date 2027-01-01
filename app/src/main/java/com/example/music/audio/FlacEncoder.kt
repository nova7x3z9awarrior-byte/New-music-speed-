package com.example.music.audio

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Pure-Kotlin RFC 9639 compliant streaming FLAC encoder supporting 16-bit mono/stereo PCM,
 * Vorbis Comment metadata tags, optional Picture (cover art) blocks, FIXED order 0..4 + Rice
 * compression with VERBATIM fallback, CRC-8 frame headers, CRC-16 frame footers, and MD5 verification.
 */
internal class FlacEncoder(
    private val outputFile: File,
    private val sampleRate: Int,
    private val channels: Int,
    meta: ExportSourceMetadata?
) {
    init {
        require(sampleRate in 1..655_350) { "Unsupported FLAC sample rate: $sampleRate" }
        require(channels in 1..2) { "Unsupported FLAC channel count: $channels" }
    }

    private val md5 = MessageDigest.getInstance("MD5")
    private val out = BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024)

    private val pendingSamples = IntArray(BLOCK_SIZE * channels)
    private var pendingFrames = 0
    private var totalFrames = 0L
    private var frameNumber = 0L
    private var minFrameBytes = Int.MAX_VALUE
    private var maxFrameBytes = 0
    private var closed = false

    // Reusable per-frame scratch buffers to avoid allocations during streaming export
    private val chBuf0 = IntArray(BLOCK_SIZE)
    private val chBuf1 = IntArray(BLOCK_SIZE)
    private val sideBuf = IntArray(BLOCK_SIZE)
    private val res0 = IntArray(BLOCK_SIZE)
    private val res1 = IntArray(BLOCK_SIZE)
    private val res2 = IntArray(BLOCK_SIZE)
    private val res3 = IntArray(BLOCK_SIZE)
    private val res4 = IntArray(BLOCK_SIZE)
    private val bitWriter = BitWriter()

    init {
        writeHeader(meta)
    }

    fun writePcm16(pcm16: ByteBuffer) {
        if (closed || !pcm16.hasRemaining()) return
        val frameBytes = channels * 2
        val availableFrames = pcm16.remaining() / frameBytes
        if (availableFrames <= 0) return

        val sb = pcm16.asShortBuffer()
        var f = 0
        while (f < availableFrames) {
            val space = BLOCK_SIZE - pendingFrames
            val toCopy = minOf(space, availableFrames - f)
            var dst = pendingFrames * channels
            for (i in 0 until toCopy) {
                for (c in 0 until channels) {
                    val sample = sb.get().toInt()
                    pendingSamples[dst++] = sample
                    md5.update((sample and 0xFF).toByte())
                    md5.update(((sample ushr 8) and 0xFF).toByte())
                }
            }
            pendingFrames += toCopy
            totalFrames += toCopy
            f += toCopy

            if (pendingFrames == BLOCK_SIZE) {
                emitFrame(BLOCK_SIZE)
                pendingFrames = 0
            }
        }
        pcm16.position(pcm16.position() + availableFrames * frameBytes)
    }

    fun finish(): Long {
        if (closed) return totalFrames
        try {
            if (pendingFrames > 0) {
                emitFrame(pendingFrames)
                pendingFrames = 0
            }
            out.flush()
            out.close()

            if (totalFrames > 0L) {
                patchStreamInfo()
            }
        } finally {
            closed = true
        }
        return totalFrames
    }

    fun closeQuietly() {
        try {
            out.close()
        } catch (_: Throwable) {
        }
    }

    private fun writeHeader(meta: ExportSourceMetadata?) {
        // Magic marker
        out.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))

        val vorbisPayload = meta?.let { buildVorbisCommentPayload(it) }
        val picturePayload = meta?.artworkBytes
            ?.takeIf { it.isNotEmpty() && it.size <= MAX_ARTWORK_BYTES }
            ?.let { buildPicturePayload(it) }

        val hasVorbis = vorbisPayload != null
        val hasPicture = picturePayload != null

        // STREAMINFO (always 34 bytes, patched on finish)
        writeMetadataBlockHeader(
            type = 0,
            isLast = !hasVorbis && !hasPicture,
            length = 34
        )
        out.write(buildStreamInfoBytes(ByteArray(16)))

        if (vorbisPayload != null) {
            writeMetadataBlockHeader(
                type = 4,
                isLast = !hasPicture,
                length = vorbisPayload.size
            )
            out.write(vorbisPayload)
        }
        if (picturePayload != null) {
            writeMetadataBlockHeader(
                type = 6,
                isLast = true,
                length = picturePayload.size
            )
            out.write(picturePayload)
        }
    }

    private fun writeMetadataBlockHeader(type: Int, isLast: Boolean, length: Int) {
        val first = (if (isLast) 0x80 else 0) or (type and 0x7F)
        out.write(first)
        out.write((length ushr 16) and 0xFF)
        out.write((length ushr 8) and 0xFF)
        out.write(length and 0xFF)
    }

    private fun buildStreamInfoBytes(md5Digest: ByteArray): ByteArray {
        val b = ByteArray(34)
        // min/max blocksize = BLOCK_SIZE
        b[0] = ((BLOCK_SIZE ushr 8) and 0xFF).toByte()
        b[1] = (BLOCK_SIZE and 0xFF).toByte()
        b[2] = ((BLOCK_SIZE ushr 8) and 0xFF).toByte()
        b[3] = (BLOCK_SIZE and 0xFF).toByte()

        val minFr = if (minFrameBytes == Int.MAX_VALUE) 0 else minFrameBytes.coerceAtMost(0xFFFFFF)
        val maxFr = maxFrameBytes.coerceAtMost(0xFFFFFF)
        b[4] = ((minFr ushr 16) and 0xFF).toByte()
        b[5] = ((minFr ushr 8) and 0xFF).toByte()
        b[6] = (minFr and 0xFF).toByte()
        b[7] = ((maxFr ushr 16) and 0xFF).toByte()
        b[8] = ((maxFr ushr 8) and 0xFF).toByte()
        b[9] = (maxFr and 0xFF).toByte()

        // 20-bit sampleRate | 3-bit (channels-1) | 5-bit (bps-1) | 36-bit totalSamples
        val bpsMinus1 = 15L // 16-bit
        val packed = ((sampleRate.toLong() and 0xFFFFFL) shl 44) or
            (((channels - 1).toLong() and 0x7L) shl 41) or
            ((bpsMinus1 and 0x1FL) shl 36) or
            (totalFrames and 0xF_FFFF_FFFFL)
        for (i in 0 until 8) {
            b[10 + i] = ((packed ushr (56 - i * 8)) and 0xFFL).toByte()
        }
        System.arraycopy(md5Digest, 0, b, 18, 16)
        return b
    }

    private fun patchStreamInfo() {
        val digest = md5.digest()
        val infoBytes = buildStreamInfoBytes(digest)
        RandomAccessFile(outputFile, "rw").use { raf ->
            raf.seek(8L) // "fLaC" (4) + STREAMINFO header (4)
            raf.write(infoBytes)
        }
    }

    private fun buildVorbisCommentPayload(meta: ExportSourceMetadata): ByteArray? {
        val tags = buildList {
            meta.title.takeIf { it.isNotBlank() }?.let { add("TITLE=$it") }
            meta.artist?.takeIf { it.isNotBlank() }?.let { add("ARTIST=$it") }
            meta.album?.takeIf { it.isNotBlank() }?.let { add("ALBUM=$it") }
            meta.albumArtist?.takeIf { it.isNotBlank() }?.let { add("ALBUMARTIST=$it") }
            meta.genre?.takeIf { it.isNotBlank() }?.let { add("GENRE=$it") }
            meta.year?.takeIf { it.isNotBlank() }?.let { add("DATE=$it") }
        }
        if (tags.isEmpty()) return null

        val vendor = "Music Speed FLAC".toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream(256)
        writeLeInt(baos, vendor.size)
        baos.write(vendor)
        writeLeInt(baos, tags.size)
        for (t in tags) {
            val bytes = t.toByteArray(Charsets.UTF_8)
            if (baos.size() + 4 + bytes.size > 0xFFF000) break
            writeLeInt(baos, bytes.size)
            baos.write(bytes)
        }
        return baos.toByteArray()
    }

    private fun buildPicturePayload(img: ByteArray): ByteArray? {
        val isPng = img.size >= 8 &&
            img[0] == 0x89.toByte() &&
            img[1] == 0x50.toByte() &&
            img[2] == 0x4E.toByte() &&
            img[3] == 0x47.toByte()
        val mime = (if (isPng) "image/png" else "image/jpeg").toByteArray(Charsets.US_ASCII)
        val totalLen = 32 + mime.size + img.size
        if (totalLen > 0xFFFFFF) return null

        val baos = ByteArrayOutputStream(totalLen)
        writeBeInt(baos, 3) // Cover (front)
        writeBeInt(baos, mime.size)
        baos.write(mime)
        writeBeInt(baos, 0) // description
        writeBeInt(baos, 0) // width
        writeBeInt(baos, 0) // height
        writeBeInt(baos, 0) // depth
        writeBeInt(baos, 0) // colors
        writeBeInt(baos, img.size)
        baos.write(img)
        return baos.toByteArray()
    }

    private fun emitFrame(frames: Int) {
        if (channels == 1) {
            System.arraycopy(pendingSamples, 0, chBuf0, 0, frames)
        } else {
            var p = 0
            for (i in 0 until frames) {
                val l = pendingSamples[p++]
                val r = pendingSamples[p++]
                chBuf0[i] = l
                chBuf1[i] = r
                sideBuf[i] = l - r
            }
        }

        val chAssign: Int
        val sub1: IntArray
        val sub1Bps: Int
        if (channels == 1) {
            chAssign = 0
            sub1 = chBuf1 // unused
            sub1Bps = 16
        } else {
            // Choose independent L/R vs Left-Side stereo (L, L-R) by first-order residual energy
            var indepDiffSum = 0L
            var sideDiffSum = 0L
            for (i in 1 until frames) {
                indepDiffSum += abs(chBuf1[i] - chBuf1[i - 1])
                sideDiffSum += abs(sideBuf[i] - sideBuf[i - 1])
            }
            if (sideDiffSum < indepDiffSum) {
                chAssign = 8 // Left-Side stereo: ch0 is 16-bit L, ch1 is 17-bit (L-R)
                sub1 = sideBuf
                sub1Bps = 17
            } else {
                chAssign = 1 // Independent L, R
                sub1 = chBuf1
                sub1Bps = 16
            }
        }

        bitWriter.reset()

        // Frame header
        bitWriter.writeBits(0x3FFE, 14) // sync
        bitWriter.writeBits(0, 1) // reserved
        bitWriter.writeBits(0, 1) // blocking strategy: 0 = fixed blocksize

        val bsCode = if (frames == 4096) 0xC else 0x7
        val srCode = sampleRateHeaderCode(sampleRate)
        bitWriter.writeBits(bsCode, 4)
        bitWriter.writeBits(srCode, 4)
        bitWriter.writeBits(chAssign, 4)
        bitWriter.writeBits(4, 3) // 4 -> 16 bps
        bitWriter.writeBits(0, 1) // reserved

        writeUtf8Number(bitWriter, frameNumber)
        frameNumber++

        if (bsCode == 0x7) {
            bitWriter.writeBits(frames - 1, 16)
        }
        // srCode == 0 uses STREAMINFO sampleRate so no extra header bytes are emitted for custom rates

        val crc8 = computeCrc8(bitWriter.data, bitWriter.byteLength())
        bitWriter.writeBits(crc8, 8)

        // Subframes
        encodeSubframe(bitWriter, chBuf0, frames, 16)
        if (channels == 2) {
            encodeSubframe(bitWriter, sub1, frames, sub1Bps)
        }

        bitWriter.alignToByte()
        val crc16 = computeCrc16(bitWriter.data, bitWriter.byteLength())
        bitWriter.writeBits((crc16 ushr 8) and 0xFF, 8)
        bitWriter.writeBits(crc16 and 0xFF, 8)

        val frameLen = bitWriter.byteLength()
        if (frameLen < minFrameBytes) minFrameBytes = frameLen
        if (frameLen > maxFrameBytes) maxFrameBytes = frameLen
        out.write(bitWriter.data, 0, frameLen)
    }

    private fun encodeSubframe(bw: BitWriter, samples: IntArray, n: Int, bps: Int) {
        // 1. Check CONSTANT
        val s0 = samples[0]
        var allEqual = true
        for (i in 1 until n) {
            if (samples[i] != s0) {
                allEqual = false
                break
            }
        }
        if (allEqual) {
            bw.writeBits(0, 1) // zero padding
            bw.writeBits(0, 6) // type 0: CONSTANT
            bw.writeBits(0, 1) // no wasted bits
            bw.writeSignedBits(s0, bps)
            return
        }

        // 2. Try FIXED predictor orders 0..4 and pick best order + Rice coding vs VERBATIM
        val verbatimTotalBits = 8 + n * bps
        if (n <= 4) {
            emitVerbatimSubframe(bw, samples, n, bps)
            return
        }

        var bestOrder = 0
        var bestAbsSum = Long.MAX_VALUE
        val resArrays = arrayOf(res0, res1, res2, res3, res4)

        for (order in 0..4) {
            if (n <= order) break
            val res = resArrays[order]
            var sum = 0L
            when (order) {
                0 -> for (i in 0 until n) {
                    val r = samples[i]
                    res[i] = r
                    sum += abs(r)
                }
                1 -> for (i in 1 until n) {
                    val r = samples[i] - samples[i - 1]
                    res[i] = r
                    sum += abs(r)
                }
                2 -> for (i in 2 until n) {
                    val r = samples[i] - 2 * samples[i - 1] + samples[i - 2]
                    res[i] = r
                    sum += abs(r)
                }
                3 -> for (i in 3 until n) {
                    val r = samples[i] - 3 * samples[i - 1] + 3 * samples[i - 2] - samples[i - 3]
                    res[i] = r
                    sum += abs(r)
                }
                4 -> for (i in 4 until n) {
                    val r = samples[i] - 4 * samples[i - 1] + 6 * samples[i - 2] - 4 * samples[i - 3] + samples[i - 4]
                    res[i] = r
                    sum += abs(r)
                }
            }
            if (sum < bestAbsSum) {
                bestAbsSum = sum
                bestOrder = order
            }
        }

        val bestRes = resArrays[bestOrder]

        // Pick largest valid partition order p in 0..4 where n is divisible by 2^p and partitionSize > bestOrder
        var bestP = 0
        for (p in 4 downTo 1) {
            val partCount = 1 shl p
            if ((n and (partCount - 1)) == 0 && (n ushr p) > bestOrder) {
                bestP = p
                break
            }
        }

        val partCount = 1 shl bestP
        val partSize = n ushr bestP
        val riceParams = IntArray(partCount)
        var useRice2 = false

        // Pass 1: determine Rice parameter k for every partition and whether Rice2 (5-bit param) is needed.
        for (pIdx in 0 until partCount) {
            val start = if (pIdx == 0) bestOrder else pIdx * partSize
            val end = (pIdx + 1) * partSize
            var sumAbs = 0L
            for (i in start until end) {
                sumAbs += abs(bestRes[i].toLong())
            }
            val count = (end - start).coerceAtLeast(1)
            val mean = sumAbs.toDouble() / count
            var k = 0
            while ((1L shl k) < mean && k < 28) {
                k++
            }
            k = k.coerceIn(0, 28)
            riceParams[pIdx] = k
            if (k >= 15) useRice2 = true
        }

        // Pass 2: compute exact bit count using 64-bit Longs and consistent Rice parameter width.
        val paramBits = if (useRice2) 5 else 4
        var estFixedBits = 8L + bestOrder.toLong() * bps.toLong() + 6L
        var fallbackToVerbatim = false
        val verbatimTotalBitsLong = verbatimTotalBits.toLong()

        for (pIdx in 0 until partCount) {
            val k = riceParams[pIdx]
            val start = if (pIdx == 0) bestOrder else pIdx * partSize
            val end = (pIdx + 1) * partSize
            var partBits = paramBits.toLong()
            for (i in start until end) {
                val r = bestRes[i].toLong()
                val folded = if (r >= 0L) r shl 1 else ((-r) shl 1) - 1L
                val q = folded ushr k
                if (q > MAX_RICE_QUOTIENT) {
                    fallbackToVerbatim = true
                    break
                }
                partBits += q + 1L + k.toLong()
            }
            if (fallbackToVerbatim) break
            estFixedBits += partBits
            if (estFixedBits >= verbatimTotalBitsLong) {
                fallbackToVerbatim = true
                break
            }
        }

        if (fallbackToVerbatim || estFixedBits >= verbatimTotalBitsLong) {
            emitVerbatimSubframe(bw, samples, n, bps)
            return
        }

        // Emit FIXED subframe
        bw.writeBits(0, 1)
        bw.writeBits(8 + bestOrder, 6) // FIXED order 0..4 -> type 8..12
        bw.writeBits(0, 1) // no wasted bits
        for (i in 0 until bestOrder) {
            bw.writeSignedBits(samples[i], bps)
        }

        val codingMethod = if (useRice2) 1 else 0
        bw.writeBits(codingMethod, 2)
        bw.writeBits(bestP, 4)

        for (pIdx in 0 until partCount) {
            val k = riceParams[pIdx]
            bw.writeBits(k, paramBits)
            val start = if (pIdx == 0) bestOrder else pIdx * partSize
            val end = (pIdx + 1) * partSize
            val remMask = (1L shl k) - 1L
            for (i in start until end) {
                val r = bestRes[i].toLong()
                val folded = if (r >= 0L) r shl 1 else ((-r) shl 1) - 1L
                val q = (folded ushr k).toInt()
                val rem = (folded and remMask).toInt()
                bw.writeUnary(q)
                if (k > 0) {
                    bw.writeBits(rem, k)
                }
            }
        }
    }

    private fun emitVerbatimSubframe(bw: BitWriter, samples: IntArray, n: Int, bps: Int) {
        bw.writeBits(0, 1)
        bw.writeBits(1, 6) // type 1: VERBATIM
        bw.writeBits(0, 1) // no wasted bits
        for (i in 0 until n) {
            bw.writeSignedBits(samples[i], bps)
        }
    }

    private fun sampleRateHeaderCode(rate: Int): Int = when (rate) {
        88200 -> 1
        176400 -> 2
        192000 -> 3
        8000 -> 4
        16000 -> 5
        22050 -> 6
        24000 -> 7
        32000 -> 8
        44100 -> 9
        48000 -> 10
        96000 -> 11
        else -> 0 // Read from STREAMINFO
    }

    private fun writeUtf8Number(bw: BitWriter, v: Long) {
        if (v < 0x80L) {
            bw.writeBits(v.toInt(), 8)
            return
        }
        val bytesNeeded = when {
            v < 0x800L -> 2
            v < 0x10000L -> 3
            v < 0x200000L -> 4
            v < 0x4000000L -> 5
            v < 0x80000000L -> 6
            else -> 7
        }
        val firstMask = (0xFF shl (8 - bytesNeeded)) and 0xFF
        val lowShift = (bytesNeeded - 1) * 6
        bw.writeBits(firstMask or ((v ushr lowShift).toInt()), 8)
        for (i in bytesNeeded - 2 downTo 0) {
            bw.writeBits(0x80 or (((v ushr (i * 6)) and 0x3FL).toInt()), 8)
        }
    }

    private fun writeLeInt(baos: ByteArrayOutputStream, v: Int) {
        baos.write(v and 0xFF)
        baos.write((v ushr 8) and 0xFF)
        baos.write((v ushr 16) and 0xFF)
        baos.write((v ushr 24) and 0xFF)
    }

    private fun writeBeInt(baos: ByteArrayOutputStream, v: Int) {
        baos.write((v ushr 24) and 0xFF)
        baos.write((v ushr 16) and 0xFF)
        baos.write((v ushr 8) and 0xFF)
        baos.write(v and 0xFF)
    }

    private class BitWriter {
        var data = ByteArray(BLOCK_SIZE * 6 + 64)
            private set
        private var bytePos = 0
        private var bitBuf = 0L
        private var bitCount = 0

        fun reset() {
            bytePos = 0
            bitBuf = 0L
            bitCount = 0
        }

        private fun ensureCapacity(extraBytes: Int) {
            val needed = bytePos + extraBytes + 16
            if (needed > data.size) {
                data = data.copyOf(maxOf(needed, data.size * 2))
            }
        }

        fun writeBits(value: Int, count: Int) {
            if (count <= 0) return
            val masked = value.toLong() and ((1L shl count) - 1L)
            bitBuf = (bitBuf shl count) or masked
            bitCount += count
            if (bitCount >= 8) {
                ensureCapacity((bitCount ushr 3) + 2)
                while (bitCount >= 8) {
                    val shift = bitCount - 8
                    data[bytePos++] = ((bitBuf ushr shift) and 0xFFL).toByte()
                    bitCount -= 8
                    bitBuf = if (bitCount == 0) 0L else bitBuf and ((1L shl bitCount) - 1L)
                }
            }
        }

        fun writeSignedBits(value: Int, count: Int) {
            writeBits(value, count)
        }

        fun writeUnary(zeros: Int) {
            var rem = zeros
            while (rem >= 24) {
                writeBits(0, 24)
                rem -= 24
            }
            if (rem > 0) {
                writeBits(0, rem)
            }
            writeBits(1, 1)
        }

        fun alignToByte() {
            if (bitCount > 0) {
                ensureCapacity(1)
                val shift = 8 - bitCount
                data[bytePos++] = ((bitBuf shl shift) and 0xFFL).toByte()
                bitBuf = 0L
                bitCount = 0
            }
        }

        fun byteLength(): Int = bytePos
    }

    companion object {
        private const val BLOCK_SIZE = 4096
        private const val MAX_ARTWORK_BYTES = 8 * 1024 * 1024
        private const val MAX_RICE_QUOTIENT = 1024L

        private val CRC8_TABLE = IntArray(256).apply {
            for (i in 0 until 256) {
                var crc = i
                for (b in 0 until 8) {
                    crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x07) else (crc shl 1)
                }
                this[i] = crc and 0xFF
            }
        }

        private val CRC16_TABLE = IntArray(256).apply {
            for (i in 0 until 256) {
                var crc = i shl 8
                for (b in 0 until 8) {
                    crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x8005) else (crc shl 1)
                }
                this[i] = crc and 0xFFFF
            }
        }

        internal fun computeCrc8(bytes: ByteArray, length: Int): Int {
            var crc = 0
            for (i in 0 until length) {
                crc = CRC8_TABLE[crc xor (bytes[i].toInt() and 0xFF)]
            }
            return crc and 0xFF
        }

        internal fun computeCrc16(bytes: ByteArray, length: Int): Int {
            var crc = 0
            for (i in 0 until length) {
                val idx = ((crc ushr 8) xor (bytes[i].toInt() and 0xFF)) and 0xFF
                crc = ((crc shl 8) xor CRC16_TABLE[idx]) and 0xFFFF
            }
            return crc and 0xFFFF
        }
    }
}
