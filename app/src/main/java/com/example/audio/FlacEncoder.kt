package com.example.audio

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin RFC 9639 Lossless FLAC Encoder (16-bit & 24-bit, mono & stereo).
 *
 * Works deterministically on every Android API level (24–36) without relying on device-specific
 * `MediaMuxer` FLAC support. Includes:
 * - `STREAMINFO` metadata block with exact sample count, block/frame size bounds, and MD5 digest.
 * - `VORBIS_COMMENT` metadata block (`TITLE`, `ARTIST`, `ALBUM`, `ENCODER`).
 * - `PICTURE` metadata block (embedded JPEG/PNG cover art).
 * - Stereo Mid/Side & Left/Right adaptive coding, `CONSTANT`, `VERBATIM`, and `FIXED` orders 0–4
 *   with optimal 4-bit / 5-bit partitioned Golomb-Rice entropy coding.
 * - Exact RFC 9639 CRC-8 frame header and CRC-16 frame footer checksums.
 */
class FlacEncoder(
    private val outputFile: File,
    private val sampleRate: Int,
    private val channels: Int,
    private val bitsPerSample: Int = 24,
    private val title: String? = null,
    private val artist: String? = null,
    private val album: String? = null,
    private val artworkBytes: ByteArray? = null,
    private val artworkMime: String? = null
) : Closeable {

    init {
        require(sampleRate in 1..655350) { "Unsupported FLAC sample rate: $sampleRate" }
        require(channels in 1..2) { "FlacEncoder supports mono or stereo channels" }
        require(bitsPerSample == 16 || bitsPerSample == 24) { "Unsupported FLAC bit depth: $bitsPerSample" }
    }

    private val raf = RandomAccessFile(outputFile, "rw").also { it.setLength(0L) }
    private val md5 = MessageDigest.getInstance("MD5")
    private var md5Scratch = ByteArray(BLOCK_SIZE * channels * (bitsPerSample / 8))

    private var totalSamples = 0L
    private var frameNumber = 0L
    private var minBlockSize = Int.MAX_VALUE
    private var maxBlockSize = 0
    private var minFrameSize = Int.MAX_VALUE
    private var maxFrameSize = 0

    private val pendingSamples = Array(channels) { IntArray(BLOCK_SIZE) }
    private val midScratch = IntArray(BLOCK_SIZE)
    private val sideScratch = IntArray(BLOCK_SIZE)
    private val candidatesScratch = LongArray(BLOCK_SIZE)
    private val zigzagScratch = LongArray(BLOCK_SIZE)
    private val bestResidualsScratch = LongArray(BLOCK_SIZE)
    private val partParamsScratch = Array(5) { IntArray(1 shl it) }
    private val bestParamsScratch = IntArray(16)
    private val frameBitWriter = BitWriter(BLOCK_SIZE * channels * (bitsPerSample / 8) + 256)
    private var pendingFrames = 0
    private var closed = false
    private var streamInfoOffset = 0L

    init {
        // Magic "fLaC"
        raf.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))
        // Placeholder STREAMINFO block (1-byte header + 34-byte body)
        streamInfoOffset = raf.filePointer
        raf.write(ByteArray(38))

        val validArt = artworkBytes?.takeIf {
            it.isNotEmpty() && !artworkMime.isNullOrBlank() && it.size <= MAX_PICTURE_BYTES
        }
        writeVorbisComment(isLast = validArt == null)
        if (validArt != null) {
            writePictureBlock(validArt, artworkMime!!, isLast = true)
        }
    }

    /** Writes interleaved 32-bit float PCM frames in [-1.0, 1.0]. */
    fun writeFloatFrames(interleaved: FloatArray, frames: Int, gain: Float = 1.0f) {
        if (closed || frames <= 0) return
        val maxVal = if (bitsPerSample == 24) 8388607f else 32767f
        val minInt = if (bitsPerSample == 24) -8388608 else -32768
        val maxInt = if (bitsPerSample == 24) 8388607 else 32767

        var srcIdx = 0
        var remaining = frames
        while (remaining > 0) {
            val space = BLOCK_SIZE - pendingFrames
            val take = min(space, remaining)
            val dstStart = pendingFrames
            if (channels == 1) {
                val c0 = pendingSamples[0]
                for (i in 0 until take) {
                    val v = (interleaved[srcIdx++] * gain).coerceIn(-1f, 1f)
                    c0[dstStart + i] = (v * maxVal).roundToInt().coerceIn(minInt, maxInt)
                }
            } else {
                val c0 = pendingSamples[0]
                val c1 = pendingSamples[1]
                for (i in 0 until take) {
                    val l = (interleaved[srcIdx] * gain).coerceIn(-1f, 1f)
                    val r = (interleaved[srcIdx + 1] * gain).coerceIn(-1f, 1f)
                    c0[dstStart + i] = (l * maxVal).roundToInt().coerceIn(minInt, maxInt)
                    c1[dstStart + i] = (r * maxVal).roundToInt().coerceIn(minInt, maxInt)
                    srcIdx += 2
                }
            }
            pendingFrames += take
            remaining -= take
            if (pendingFrames == BLOCK_SIZE) {
                flushBlock()
            }
        }
    }

    fun finish() {
        if (closed) return
        if (pendingFrames > 0) {
            flushBlock()
        }
        val finalMinBlock = if (minBlockSize == Int.MAX_VALUE) 0 else minBlockSize
        val finalMinFrame = if (minFrameSize == Int.MAX_VALUE) 0 else minFrameSize
        val digest = md5.digest()

        val endPos = raf.filePointer
        raf.seek(streamInfoOffset)
        val header = ByteArray(38)
        header[0] = 0x00 // isLast = 0 (VORBIS_COMMENT follows), type = 0 (STREAMINFO)
        header[1] = 0x00
        header[2] = 0x00
        header[3] = 34

        var p = 4
        // min/max block size
        header[p++] = ((finalMinBlock ushr 8) and 0xFF).toByte()
        header[p++] = (finalMinBlock and 0xFF).toByte()
        header[p++] = ((maxBlockSize ushr 8) and 0xFF).toByte()
        header[p++] = (maxBlockSize and 0xFF).toByte()
        // min/max frame size (24-bit)
        header[p++] = ((finalMinFrame ushr 16) and 0xFF).toByte()
        header[p++] = ((finalMinFrame ushr 8) and 0xFF).toByte()
        header[p++] = (finalMinFrame and 0xFF).toByte()
        header[p++] = ((maxFrameSize ushr 16) and 0xFF).toByte()
        header[p++] = ((maxFrameSize ushr 8) and 0xFF).toByte()
        header[p++] = (maxFrameSize and 0xFF).toByte()
        // sampleRate (20b) | channels-1 (3b) | bps-1 (5b) | totalSamples (36b)
        val sr = sampleRate.toLong()
        val chMinus1 = (channels - 1).toLong()
        val bpsMinus1 = (bitsPerSample - 1).toLong()
        val packed = (sr shl 44) or (chMinus1 shl 41) or (bpsMinus1 shl 36) or (totalSamples and 0xFFFFFFFFFL)
        for (shift in 56 downTo 0 step 8) {
            header[p++] = ((packed ushr shift) and 0xFFL).toByte()
        }
        System.arraycopy(digest, 0, header, p, 16)
        raf.write(header)
        raf.seek(endPos)
        raf.close()
        closed = true
    }

    override fun close() {
        if (!closed) {
            finish()
        }
    }

    private fun writeVorbisComment(isLast: Boolean) {
        val comments = ArrayList<String>(4)
        if (!title.isNullOrBlank()) comments.add("TITLE=$title")
        if (!artist.isNullOrBlank()) comments.add("ARTIST=$artist")
        if (!album.isNullOrBlank()) comments.add("ALBUM=$album")
        comments.add("ENCODER=Music Speed")

        val body = ByteArrayOutputStream(256)
        val vendor = "Music Speed FLAC".toByteArray(StandardCharsets.UTF_8)
        writeInt32LE(body, vendor.size)
        body.write(vendor)
        writeInt32LE(body, comments.size)
        for (c in comments) {
            val bytes = c.toByteArray(StandardCharsets.UTF_8)
            writeInt32LE(body, bytes.size)
            body.write(bytes)
        }
        writeMetadataBlock(type = 4, isLast = isLast, payload = body.toByteArray())
    }

    private fun writePictureBlock(art: ByteArray, mime: String, isLast: Boolean) {
        val body = ByteArrayOutputStream(art.size + 64)
        val mimeBytes = mime.toByteArray(StandardCharsets.US_ASCII)
        writeInt32BE(body, 3) // Cover (front)
        writeInt32BE(body, mimeBytes.size)
        body.write(mimeBytes)
        writeInt32BE(body, 0) // description length
        writeInt32BE(body, 0) // width
        writeInt32BE(body, 0) // height
        writeInt32BE(body, 0) // color depth
        writeInt32BE(body, 0) // indexed colors
        writeInt32BE(body, art.size)
        body.write(art)
        writeMetadataBlock(type = 6, isLast = isLast, payload = body.toByteArray())
    }

    private fun writeMetadataBlock(type: Int, isLast: Boolean, payload: ByteArray) {
        val len = payload.size
        require(len <= MAX_METADATA_BLOCK_BYTES) {
            "FLAC metadata block type $type exceeds 24-bit limit: $len bytes"
        }
        val hdr = ByteArray(4)
        hdr[0] = ((if (isLast) 0x80 else 0x00) or (type and 0x7F)).toByte()
        hdr[1] = ((len ushr 16) and 0xFF).toByte()
        hdr[2] = ((len ushr 8) and 0xFF).toByte()
        hdr[3] = (len and 0xFF).toByte()
        raf.write(hdr)
        raf.write(payload)
    }

    private fun flushBlock() {
        val n = pendingFrames
        if (n <= 0) return

        // Update MD5 using raw interleaved signed LE bytes
        val bytesPerSample = bitsPerSample / 8
        val md5Bytes = n * channels * bytesPerSample
        if (md5Scratch.size < md5Bytes) md5Scratch = ByteArray(md5Bytes)
        var mp = 0
        for (i in 0 until n) {
            for (ch in 0 until channels) {
                val s = pendingSamples[ch][i]
                md5Scratch[mp++] = (s and 0xFF).toByte()
                md5Scratch[mp++] = ((s ushr 8) and 0xFF).toByte()
                if (bytesPerSample == 3) {
                    md5Scratch[mp++] = ((s ushr 16) and 0xFF).toByte()
                }
            }
        }
        md5.update(md5Scratch, 0, md5Bytes)

        val frameLen = encodeFrameIntoWriter(n, frameNumber)
        raf.write(frameBitWriter.buffer, 0, frameLen)

        if (n < minBlockSize) minBlockSize = n
        if (n > maxBlockSize) maxBlockSize = n
        if (frameLen < minFrameSize) minFrameSize = frameLen
        if (frameLen > maxFrameSize) maxFrameSize = frameLen
        totalSamples += n.toLong()
        frameNumber++
        pendingFrames = 0
    }

    private fun encodeFrameIntoWriter(n: Int, frameIdx: Long): Int {
        val bw = frameBitWriter
        bw.reset()
        val headerStart = bw.byteCount

        // Choose independent L/R vs mid/side for stereo
        var channelAssignment = 0 // mono
        var sub0: IntArray = pendingSamples[0]
        var sub1: IntArray? = null
        var bps0 = bitsPerSample
        var bps1 = bitsPerSample

        if (channels == 2) {
            val l = pendingSamples[0]
            val r = pendingSamples[1]
            val indCost = estimateBestSubframeCost(l, n, bitsPerSample) +
                estimateBestSubframeCost(r, n, bitsPerSample)

            val mid = midScratch
            val side = sideScratch
            for (i in 0 until n) {
                val lv = l[i]
                val rv = r[i]
                mid[i] = (lv + rv) shr 1 // arithmetic shift preserves exact FLAC mid/side math
                side[i] = lv - rv
            }
            val msCost = estimateBestSubframeCost(mid, n, bitsPerSample) +
                estimateBestSubframeCost(side, n, bitsPerSample + 1)

            if (msCost < indCost) {
                channelAssignment = 10 // mid/side stereo
                sub0 = mid
                sub1 = side
                bps0 = bitsPerSample
                bps1 = bitsPerSample + 1
            } else {
                channelAssignment = 1 // independent stereo
                sub0 = l
                sub1 = r
            }
        }

        // Frame sync (14b) + reserved (1b=0) + blocking strategy (1b=0 fixed)
        bw.writeBits(0x3FFE, 14)
        bw.writeBits(0, 1)
        bw.writeBits(0, 1)

        // Blocksize code
        val bsCode = if (n == 4096) 0x0C else 0x07
        bw.writeBits(bsCode, 4)

        // Sample rate code (0x00 = read from STREAMINFO)
        val srCode = sampleRateCode(sampleRate)
        bw.writeBits(srCode, 4)

        // Channel assignment
        bw.writeBits(channelAssignment, 4)

        // Sample size code
        val bpsCode = if (bitsPerSample == 16) 4 else 6
        bw.writeBits(bpsCode, 3)

        // Reserved bit
        bw.writeBits(0, 1)

        // UTF-8 coded frame number
        bw.writeUtf8Number(frameIdx)

        // Uncommon blocksize (n - 1) stored as 16-bit BE
        if (bsCode == 0x07) {
            bw.writeBits(n - 1, 16)
        }

        // CRC-8 over frame header
        val headerCrc = crc8(bw.buffer, headerStart, bw.byteCount - headerStart)
        bw.writeBits(headerCrc, 8)

        // Encode subframes
        encodeSubframe(bw, sub0, n, bps0)
        if (sub1 != null) {
            encodeSubframe(bw, sub1, n, bps1)
        }

        bw.alignToByte()

        // CRC-16 over entire frame
        val frameCrc = crc16(bw.buffer, headerStart, bw.byteCount - headerStart)
        bw.writeBits(frameCrc, 16)

        return bw.byteCount
    }

    private fun estimateBestSubframeCost(samples: IntArray, n: Int, bps: Int): Long {
        if (isConstant(samples, n)) return (8 + bps).toLong()
        var best = (8L + n.toLong() * bps) // VERBATIM cost
        val maxOrder = min(4, n - 1)
        for (order in 0..maxOrder) {
            val resCount = n - order
            var sumAbs = 0L
            for (i in order until n) {
                sumAbs += abs(computeFixedResidual(samples, i, order))
            }
            val avg = sumAbs / max(1, resCount)
            val k = optimalRiceParam(avg)
            val estBits = 8L + order.toLong() * bps + 6L +
                resCount.toLong() * (k + 2L)
            if (estBits < best) best = estBits
        }
        return best
    }

    private fun encodeSubframe(bw: BitWriter, samples: IntArray, n: Int, bps: Int) {
        if (isConstant(samples, n)) {
            bw.writeBits(0x00, 8) // 0 | type=000000 (CONSTANT) | wasted=0
            bw.writeSignedLong(samples[0].toLong(), bps)
            return
        }

        val verbatimBits = 8L + n.toLong() * bps
        var bestOrder = -1
        var bestPartOrder = 0
        var bestBits = verbatimBits

        val maxOrder = min(4, n - 1)
        val candidates = candidatesScratch
        val zigzags = zigzagScratch
        val bestRes = bestResidualsScratch
        var bestResCount = 0
        val bestParams = bestParamsScratch
        var bestNumParts = 0
        for (order in 0..maxOrder) {
            val resCount = n - order
            for (i in order until n) {
                val r = computeFixedResidual(samples, i, order)
                candidates[i - order] = r
                zigzags[i - order] = zigzag(r)
            }
            var chosenPartOrder = 0
            var chosenBits = Long.MAX_VALUE
            var chosenParams: IntArray? = null
            var chosenNumParts = 0

            val maxPart = min(4, trailingZeros(n))
            for (po in 0..maxPart) {
                val numParts = 1 shl po
                val partLen = n ushr po
                if (partLen <= order) break
                val params = partParamsScratch[po]
                var partMethodBits = 2L + 4L // residual coding method + partition order
                var useRice2 = false
                var ok = true
                for (p in 0 until numParts) {
                    val start = if (p == 0) 0 else p * partLen - order
                    val len = if (p == 0) partLen - order else partLen
                    if (start + len > resCount || len <= 0) {
                        ok = false
                        break
                    }
                    var sumAbs = 0L
                    for (j in start until start + len) {
                        sumAbs += abs(candidates[j])
                    }
                    val k = optimalRiceParam(sumAbs / max(1, len)).coerceIn(0, 30)
                    params[p] = k
                    if (k >= 15) useRice2 = true
                    partMethodBits += if (k >= 15) 5L else 4L
                    // Calculate exact bit cost of this partition using cached zigzag values
                    var pBits = 0L
                    for (j in start until start + len) {
                        val q = zigzags[j] ushr k
                        if (q > MAX_UNARY_QUOTIENT) {
                            ok = false
                            break
                        }
                        pBits += q + 1L + k
                    }
                    if (!ok) break
                    partMethodBits += pBits
                }
                if (!ok) continue
                // Add +1 bit per partition if any partition requires 5-bit Rice2 header
                if (useRice2) {
                    for (p in 0 until numParts) {
                        if (params[p] < 15) partMethodBits += 1L
                    }
                }
                val totalOrderBits = 8L + order.toLong() * bps + partMethodBits
                if (totalOrderBits < chosenBits) {
                    chosenBits = totalOrderBits
                    chosenPartOrder = po
                    chosenParams = params
                    chosenNumParts = numParts
                }
            }

            if (chosenParams != null && chosenBits < bestBits) {
                bestBits = chosenBits
                bestOrder = order
                bestPartOrder = chosenPartOrder
                bestNumParts = chosenNumParts
                System.arraycopy(chosenParams, 0, bestParams, 0, chosenNumParts)
                System.arraycopy(zigzags, 0, bestRes, 0, resCount)
                bestResCount = resCount
            }
        }

        if (bestOrder < 0 || bestNumParts <= 0 || bestResCount <= 0) {
            // VERBATIM subframe
            bw.writeBits(0x02, 8) // 0 | type=000001 (VERBATIM) | wasted=0
            for (i in 0 until n) {
                bw.writeSignedLong(samples[i].toLong(), bps)
            }
            return
        }

        // FIXED subframe
        val subframeType = 0x08 or bestOrder
        bw.writeBits(subframeType shl 1, 8) // 0 | type | wasted=0
        for (i in 0 until bestOrder) {
            bw.writeSignedLong(samples[i].toLong(), bps)
        }

        var useRice2 = false
        for (p in 0 until bestNumParts) {
            if (bestParams[p] >= 15) {
                useRice2 = true
                break
            }
        }
        val paramBits = if (useRice2) 5 else 4
        bw.writeBits(if (useRice2) 1 else 0, 2) // 00 = Rice (4-bit), 01 = Rice2 (5-bit)
        bw.writeBits(bestPartOrder, 4)

        val partLen = n ushr bestPartOrder
        for (p in 0 until bestNumParts) {
            val k = bestParams[p]
            bw.writeBits(k, paramBits)
            val start = if (p == 0) 0 else p * partLen - bestOrder
            val len = if (p == 0) partLen - bestOrder else partLen
            for (j in start until start + len) {
                val u = bestRes[j]
                val q = (u ushr k).toInt()
                val rem = if (k == 0) 0L else u and ((1L shl k) - 1L)
                bw.writeUnary(q)
                if (k > 0) {
                    bw.writeBitsLong(rem, k)
                }
            }
        }
    }

    private fun computeFixedResidual(s: IntArray, i: Int, order: Int): Long {
        val x = s[i].toLong()
        return when (order) {
            0 -> x
            1 -> x - s[i - 1].toLong()
            2 -> x - 2L * s[i - 1].toLong() + s[i - 2].toLong()
            3 -> x - 3L * s[i - 1].toLong() + 3L * s[i - 2].toLong() - s[i - 3].toLong()
            else -> x - 4L * s[i - 1].toLong() + 6L * s[i - 2].toLong() - 4L * s[i - 3].toLong() + s[i - 4].toLong()
        }
    }

    private fun isConstant(samples: IntArray, n: Int): Boolean {
        val first = samples[0]
        for (i in 1 until n) {
            if (samples[i] != first) return false
        }
        return true
    }

    private fun zigzag(r: Long): Long = if (r >= 0L) r shl 1 else ((-r shl 1) - 1L)

    private fun optimalRiceParam(avgAbs: Long): Int {
        var v = avgAbs
        var k = 0
        while (v > 1L && k < 30) {
            v = v ushr 1
            k++
        }
        return k
    }

    private fun trailingZeros(x: Int): Int {
        if (x == 0) return 0
        var v = x
        var c = 0
        while ((v and 1) == 0) {
            v = v ushr 1
            c++
        }
        return c
    }

    private fun sampleRateCode(sr: Int): Int = when (sr) {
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
        else -> 0
    }

    private fun writeInt32LE(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun writeInt32BE(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private class BitWriter(initialCapacity: Int) {
        var buffer = ByteArray(initialCapacity.coerceAtLeast(256))
        var byteCount = 0
        private var bitBuf = 0L
        private var bitCount = 0

        fun reset() {
            byteCount = 0
            bitBuf = 0L
            bitCount = 0
        }

        fun writeBits(value: Int, count: Int) {
            writeBitsLong(value.toLong() and ((1L shl count) - 1L), count)
        }

        fun writeSignedLong(value: Long, count: Int) {
            val mask = if (count >= 64) -1L else (1L shl count) - 1L
            writeBitsLong(value and mask, count)
        }

        fun writeBitsLong(value: Long, count: Int) {
            if (count <= 0) return
            var rem = count
            while (rem > 0) {
                val space = 64 - bitCount
                val take = min(space, rem)
                val shift = rem - take
                val mask = if (take >= 64) -1L else (1L shl take) - 1L
                val chunk = (value ushr shift) and mask
                bitBuf = (bitBuf shl take) or chunk
                bitCount += take
                rem -= take
                while (bitCount >= 8) {
                    bitCount -= 8
                    pushByte(((bitBuf ushr bitCount) and 0xFFL).toInt())
                }
            }
        }

        fun writeUnary(zeros: Int) {
            var rem = zeros
            while (rem >= 32) {
                writeBitsLong(0L, 32)
                rem -= 32
            }
            if (rem > 0) {
                writeBitsLong(0L, rem)
            }
            writeBitsLong(1L, 1)
        }

        fun writeUtf8Number(v: Long) {
            when {
                v < 0x80L -> writeBits(v.toInt(), 8)
                v < 0x800L -> {
                    writeBits(0xC0 or ((v ushr 6).toInt() and 0x1F), 8)
                    writeBits(0x80 or (v.toInt() and 0x3F), 8)
                }
                v < 0x10000L -> {
                    writeBits(0xE0 or ((v ushr 12).toInt() and 0x0F), 8)
                    writeBits(0x80 or ((v ushr 6).toInt() and 0x3F), 8)
                    writeBits(0x80 or (v.toInt() and 0x3F), 8)
                }
                v < 0x200000L -> {
                    writeBits(0xF0 or ((v ushr 18).toInt() and 0x07), 8)
                    writeBits(0x80 or ((v ushr 12).toInt() and 0x3F), 8)
                    writeBits(0x80 or ((v ushr 6).toInt() and 0x3F), 8)
                    writeBits(0x80 or (v.toInt() and 0x3F), 8)
                }
                else -> {
                    writeBits(0xF8 or ((v ushr 24).toInt() and 0x03), 8)
                    writeBits(0x80 or ((v ushr 18).toInt() and 0x3F), 8)
                    writeBits(0x80 or ((v ushr 12).toInt() and 0x3F), 8)
                    writeBits(0x80 or ((v ushr 6).toInt() and 0x3F), 8)
                    writeBits(0x80 or (v.toInt() and 0x3F), 8)
                }
            }
        }

        fun alignToByte() {
            if (bitCount > 0) {
                val pad = 8 - bitCount
                writeBitsLong(0L, pad)
            }
        }

        private fun pushByte(b: Int) {
            if (byteCount >= buffer.size) {
                buffer = buffer.copyOf(buffer.size * 2)
            }
            buffer[byteCount++] = b.toByte()
        }
    }

    companion object {
        const val BLOCK_SIZE = 4096
        private const val MAX_UNARY_QUOTIENT = 4096L
        private const val MAX_METADATA_BLOCK_BYTES = 0xFFFFFF
        private const val MAX_PICTURE_BYTES = 15 * 1024 * 1024

        private val CRC8_TABLE = IntArray(256) { i ->
            var c = i
            repeat(8) {
                c = if ((c and 0x80) != 0) ((c shl 1) xor 0x07) and 0xFF else (c shl 1) and 0xFF
            }
            c
        }

        private val CRC16_TABLE = IntArray(256) { i ->
            var c = i shl 8
            repeat(8) {
                c = if ((c and 0x8000) != 0) ((c shl 1) xor 0x8005) and 0xFFFF else (c shl 1) and 0xFFFF
            }
            c
        }

        fun crc8(data: ByteArray, offset: Int, length: Int): Int {
            var crc = 0
            for (i in offset until offset + length) {
                crc = CRC8_TABLE[crc xor (data[i].toInt() and 0xFF)]
            }
            return crc
        }

        fun crc16(data: ByteArray, offset: Int, length: Int): Int {
            var crc = 0
            for (i in offset until offset + length) {
                crc = ((crc shl 8) xor CRC16_TABLE[((crc ushr 8) xor (data[i].toInt() and 0xFF)) and 0xFF]) and 0xFFFF
            }
            return crc
        }
    }
}
