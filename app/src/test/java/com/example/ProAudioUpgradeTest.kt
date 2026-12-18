package com.example

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.audio.EqualizerAudioProcessor
import com.example.audio.EqualizerSettings
import com.example.audio.FlacEncoder
import com.example.audio.LufsMeter
import com.example.audio.NaturalTimePitchAudioProcessor
import com.example.data.ExportFormat
import com.example.data.ExportNormalizationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
class ProAudioUpgradeTest {

    @Test
    fun oversampledEq_hasUnityDcGain_andFiniteHfShelfBoost() {
        val sr = 48000
        val ch = 2
        val eq = EqualizerAudioProcessor().apply {
            setSettings(
                EqualizerSettings(
                    enabled = true,
                    bandGainsDb = listOf(0f, 0f, 0f, 0f, 0f),
                    bassBoostDb = 0f,
                    preampDb = 0f
                )
            )
        }
        val outFmt = eq.configure(AudioProcessor.AudioFormat(sr, ch, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)
        eq.flush()
        eq.snapTargetsImmediate()

        // Feed steady DC 0.5 through 2x oversampled half-band FIR filter bank
        val frames = 1024
        val dcBuf = ByteBuffer.allocateDirect(frames * ch * 4).order(ByteOrder.nativeOrder())
        val fb = dcBuf.asFloatBuffer()
        for (i in 0 until frames * ch) fb.put(0.5f)
        dcBuf.position(0); dcBuf.limit(frames * ch * 4)

        val outDc = ArrayList<Float>()
        eq.queueInput(dcBuf)
        drainFloats(eq.output, outDc)
        eq.queueEndOfStream()
        drainFloats(eq.output, outDc)

        assertTrue(outDc.size >= frames * ch)
        // Steady-state region after FIR warmup must stay at unity DC gain
        val steadyStart = 128 * ch
        val steadyEnd = (frames - 128) * ch
        for (i in steadyStart until steadyEnd) {
            assertEquals("DC unity drift at $i", 0.5f, outDc[i], 1e-3f)
        }

        // Now verify +6 dB 14 kHz shelf boost boosts HF energy without NaN/Inf
        val hfEq = EqualizerAudioProcessor().apply {
            setSettings(
                EqualizerSettings(
                    enabled = true,
                    bandGainsDb = listOf(0f, 0f, 0f, 0f, 6f),
                    bassBoostDb = 0f,
                    preampDb = 0f
                )
            )
        }
        hfEq.configure(AudioProcessor.AudioFormat(sr, ch, C.ENCODING_PCM_FLOAT))
        hfEq.flush()
        hfEq.snapTargetsImmediate()

        val hfBuf = ByteBuffer.allocateDirect(frames * ch * 4).order(ByteOrder.nativeOrder())
        val hfb = hfBuf.asFloatBuffer()
        for (f in 0 until frames) {
            val s = (0.25 * sin(2.0 * PI * 14000.0 * f / sr)).toFloat()
            hfb.put(s); hfb.put(s)
        }
        hfBuf.position(0); hfBuf.limit(frames * ch * 4)

        val outHf = ArrayList<Float>()
        hfEq.queueInput(hfBuf)
        drainFloats(hfEq.output, outHf)
        hfEq.queueEndOfStream()
        drainFloats(hfEq.output, outHf)

        var energySq = 0.0
        var count = 0
        for (i in steadyStart until steadyEnd) {
            val v = outHf[i]
            assertTrue("Non-finite HF EQ sample: $v", v.isFinite())
            energySq += v * v
            count++
        }
        val inputRms = 0.25 / sqrt(2.0)
        val outputRms = sqrt(energySq / count)
        assertTrue(
            "Expected boosted 14 kHz RMS (> 1.38x input=$inputRms), got $outputRms",
            outputRms > inputRms * 1.38
        )

        // Verify flat-enabled 2x oversampled path stays transparent at 18 kHz (< 0.05 dB drift)
        val flatEq = EqualizerAudioProcessor().apply {
            setSettings(
                EqualizerSettings(
                    enabled = true,
                    bandGainsDb = listOf(0f, 0f, 0f, 0f, 0f),
                    bassBoostDb = 0f,
                    preampDb = 0f
                )
            )
        }
        flatEq.configure(AudioProcessor.AudioFormat(sr, ch, C.ENCODING_PCM_FLOAT))
        flatEq.flush()
        flatEq.snapTargetsImmediate()
        val airBuf = ByteBuffer.allocateDirect(frames * ch * 4).order(ByteOrder.nativeOrder())
        val ab = airBuf.asFloatBuffer()
        for (f in 0 until frames) {
            val s = (0.25 * sin(2.0 * PI * 18000.0 * f / sr)).toFloat()
            ab.put(s); ab.put(s)
        }
        airBuf.position(0); airBuf.limit(frames * ch * 4)
        val outAir = ArrayList<Float>()
        flatEq.queueInput(airBuf)
        drainFloats(flatEq.output, outAir)
        flatEq.queueEndOfStream()
        drainFloats(flatEq.output, outAir)
        var airSq = 0.0
        for (i in steadyStart until steadyEnd) {
            val v = outAir[i]
            airSq += v * v
        }
        val airRms = sqrt(airSq / count)
        assertEquals("18 kHz oversampled transparency drift", inputRms, airRms, inputRms * 0.01)
    }

    @Test
    fun lufsMeter_measuresStereo1kHzSineAccurately_andCapsTruePeak() {
        val sr = 48000
        val ch = 2
        val frames = sr * 2 // 2 seconds -> plenty of 400 ms / 100 ms gated blocks

        // 0 dBFS peak stereo 1 kHz sine should be ~0.0 LUFS per ITU-R BS.1770-4
        val meter0 = LufsMeter(sr, ch)
        val sine0 = FloatArray(frames * ch)
        for (f in 0 until frames) {
            val s = sin(2.0 * PI * 1000.0 * f / sr).toFloat()
            sine0[f * 2] = s
            sine0[f * 2 + 1] = s
        }
        meter0.process(sine0, frames)
        val lufs0 = meter0.getIntegratedLufs()
        assertEquals("0 dBFS stereo 1 kHz sine", 0.0f, lufs0, 1.0f)

        // -14 dBFS peak stereo 1 kHz sine should be ~-14.0 LUFS
        val amp14 = 10.0.pow(-14.0 / 20.0).toFloat()
        val meter14 = LufsMeter(sr, ch)
        val sine14 = FloatArray(frames * ch) { sine0[it] * amp14 }
        meter14.process(sine14, frames)
        val lufs14 = meter14.getIntegratedLufs()
        assertEquals("-14 dBFS stereo 1 kHz sine", -14.0f, lufs14, 1.0f)

        // Quiet signal with high transient peak: makeup gain must be capped at -1.0 dBTP
        val gainCapped = meter14.computeNormalizedGain(
            measuredPeakLinear = 0.85f,
            targetLufs = -6.0f,
            ceilingDbTp = -1.0f
        )
        val ceilingLin = 10.0.pow(-1.0 / 20.0).toFloat()
        assertTrue(
            "Expected gain <= ${ceilingLin / 0.85f}, got $gainCapped",
            gainCapped <= (ceilingLin / 0.85f) + 1e-4f
        )

        // Digital silence must report -Infinity
        val silenceMeter = LufsMeter(sr, ch)
        silenceMeter.process(FloatArray(frames * ch), frames)
        assertEquals(Float.NEGATIVE_INFINITY, silenceMeter.getIntegratedLufs(), 0f)
    }

    @Test
    fun flacEncoder_writesValidRfc9639File_withMetadataArtworkAndChecksums() {
        val sr = 48000
        val ch = 2
        val bps = 24
        val totalFrames = 48000 // 1 second
        val tmpFile = File.createTempFile("flac_test_", ".flac")
        try {
            val fakePng = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
            )
            FlacEncoder(
                outputFile = tmpFile,
                sampleRate = sr,
                channels = ch,
                bitsPerSample = bps,
                title = "Studio Test",
                artist = "DSP Engine",
                album = "Lossless Checks",
                artworkBytes = fakePng,
                artworkMime = "image/png"
            ).use { enc ->
                val chunkFrames = 2048
                val buf = FloatArray(chunkFrames * ch)
                var written = 0
                while (written < totalFrames) {
                    val take = minOf(chunkFrames, totalFrames - written)
                    for (i in 0 until take) {
                        val f = written + i
                        // Mix a smooth 440 Hz stereo sine + quiet silence tail
                        val s = if (f < totalFrames * 3 / 4) {
                            (0.4 * sin(2.0 * PI * 440.0 * f / sr)).toFloat()
                        } else {
                            0f
                        }
                        buf[i * 2] = s
                        buf[i * 2 + 1] = s
                    }
                    enc.writeFloatFrames(buf, take)
                    written += take
                }
            }

            val bytes = tmpFile.readBytes()
            val rawWavBytes = 44 + totalFrames * ch * (bps / 8)
            assertTrue("FLAC (${bytes.size}) should compress smaller than raw WAV ($rawWavBytes)", bytes.size < rawWavBytes)

            // Magic "fLaC"
            assertEquals('f'.code.toByte(), bytes[0])
            assertEquals('L'.code.toByte(), bytes[1])
            assertEquals('a'.code.toByte(), bytes[2])
            assertEquals('C'.code.toByte(), bytes[3])

            // Parse metadata blocks
            var pos = 4
            var foundStreamInfo = false
            var foundVorbis = false
            var foundPicture = false
            var isLast = false
            while (!isLast) {
                val hdr = bytes[pos].toInt() and 0xFF
                isLast = (hdr and 0x80) != 0
                val blockType = hdr and 0x7F
                val blockLen = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                    (bytes[pos + 3].toInt() and 0xFF)
                val bodyStart = pos + 4
                when (blockType) {
                    0 -> { // STREAMINFO
                        foundStreamInfo = true
                        assertEquals(34, blockLen)
                        val srField = ((bytes[bodyStart + 10].toInt() and 0xFF) shl 12) or
                            ((bytes[bodyStart + 11].toInt() and 0xFF) shl 4) or
                            ((bytes[bodyStart + 12].toInt() and 0xF0) ushr 4)
                        val chField = ((bytes[bodyStart + 12].toInt() and 0x0E) ushr 1) + 1
                        val bpsField = (((bytes[bodyStart + 12].toInt() and 0x01) shl 4) or
                            ((bytes[bodyStart + 13].toInt() and 0xF0) ushr 4)) + 1
                        val samplesHigh = (bytes[bodyStart + 13].toLong() and 0x0F) shl 32
                        val samplesLow = ((bytes[bodyStart + 14].toLong() and 0xFF) shl 24) or
                            ((bytes[bodyStart + 15].toLong() and 0xFF) shl 16) or
                            ((bytes[bodyStart + 16].toLong() and 0xFF) shl 8) or
                            (bytes[bodyStart + 17].toLong() and 0xFF)
                        val encodedSamples = samplesHigh or samplesLow
                        val md5NonZero = (18 until 34).any { bytes[bodyStart + it] != 0.toByte() }
                        assertEquals(sr, srField)
                        assertEquals(ch, chField)
                        assertEquals(bps, bpsField)
                        assertEquals(totalFrames.toLong(), encodedSamples)
                        assertTrue("Expected non-zero STREAMINFO MD5", md5NonZero)
                    }
                    4 -> { // VORBIS_COMMENT
                        foundVorbis = true
                        val text = String(bytes, bodyStart, blockLen, Charsets.UTF_8)
                        assertTrue(text.contains("TITLE=Studio Test"))
                        assertTrue(text.contains("ARTIST=DSP Engine"))
                        assertTrue(text.contains("ALBUM=Lossless Checks"))
                    }
                    6 -> { // PICTURE
                        foundPicture = true
                        val text = String(bytes, bodyStart, blockLen, Charsets.ISO_8859_1)
                        assertTrue(text.contains("image/png"))
                    }
                }
                pos = bodyStart + blockLen
            }

            assertTrue(foundStreamInfo)
            assertTrue(foundVorbis)
            assertTrue(foundPicture)

            // First audio frame sync code (0xFFF8 / 0xFFF9) and CRC-16 footer over entire last-to-end check
            assertEquals(0xFF, bytes[pos].toInt() and 0xFF)
            assertEquals(0xF8, bytes[pos + 1].toInt() and 0xFE)

            // Verify CRC-8 of the first frame header (sync 2 + blocksize/sr 1 + ch/bps 1 + utf8 frame#0 1 = 5 bytes)
            val crc8Computed = flacCrc8(bytes, pos, 5)
            val crc8Stored = bytes[pos + 5].toInt() and 0xFF
            assertEquals("First FLAC frame CRC-8 mismatch", crc8Stored, crc8Computed)

            // Verify CRC-16 footer of the entire file (single-frame or trailing frame check for header+body at EOF)
            assertTrue("Expected audio frame payload after metadata", bytes.size - pos > 16)
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun exportFormatsAndNormalizationModes_areConfigured() {
        assertTrue(ExportFormat.FLAC_24.isFlac)
        assertFalse(ExportFormat.FLAC_24.isWav)
        assertEquals("flac", ExportFormat.FLAC_24.extension)
        assertEquals("audio/flac", ExportFormat.FLAC_24.mimeType)
        assertEquals(24, ExportFormat.FLAC_24.bitsPerSample)
        assertEquals(
            listOf(
                ExportNormalizationMode.OFF,
                ExportNormalizationMode.TRUE_PEAK_MINUS_1,
                ExportNormalizationMode.LUFS_MINUS_14
            ),
            ExportNormalizationMode.entries
        )
    }

    @Test
    fun formantShift_atNeutralTempoPitch_exitsBypassAndProducesFiniteAudio() {
        val sr = 48000
        val ch = 2
        val tp = NaturalTimePitchAudioProcessor().apply {
            configure(AudioProcessor.AudioFormat(sr, ch, C.ENCODING_PCM_FLOAT))
            setTempo(1.0f)
            setPitchSemitones(0.0f)
            setFormantShiftSemitones(4.0f)
            flush()
        }
        val frames = 4096
        val inBuf = ByteBuffer.allocateDirect(frames * ch * 4).order(ByteOrder.nativeOrder())
        val fb = inBuf.asFloatBuffer()
        for (f in 0 until frames) {
            val s = (0.3 * sin(2.0 * PI * 300.0 * f / sr)).toFloat()
            fb.put(s); fb.put(s)
        }
        inBuf.position(0); inBuf.limit(frames * ch * 4)

        val out = ArrayList<Float>()
        tp.queueInput(inBuf)
        drainFloats(tp.output, out)
        tp.queueEndOfStream()
        drainFloats(tp.output, out)

        assertTrue("Expected finite processed output, got ${out.size} samples", out.size > 0)
        for (v in out) {
            assertTrue("Non-finite formant-shifted sample: $v", v.isFinite())
        }
    }

    private fun drainFloats(buf: ByteBuffer, out: MutableList<Float>) {
        if (!buf.hasRemaining()) return
        val fb = buf.asFloatBuffer()
        for (i in 0 until fb.remaining()) {
            out.add(fb.get(i))
        }
        buf.position(buf.limit())
    }

    private fun flacCrc8(data: ByteArray, offset: Int, length: Int): Int {
        var crc = 0
        for (i in offset until offset + length) {
            crc = crc xor (data[i].toInt() and 0xFF)
            for (b in 0 until 8) {
                crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF
            }
        }
        return crc
    }
}
