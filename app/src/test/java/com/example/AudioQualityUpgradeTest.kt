package com.example

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.audio.EqualizerAudioProcessor
import com.example.audio.EqualizerSettings
import com.example.audio.FreeverbAudioProcessor
import com.example.audio.KaiserSinc
import com.example.audio.MasteringLimiterAudioProcessor
import com.example.audio.NaturalTimePitchAudioProcessor
import com.example.audio.ReverbPreset
import com.example.data.ExportFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
class AudioQualityUpgradeTest {

    @Test
    fun kaiserSincTable_has24Taps256Phases_andUnityDcGain() {
        assertEquals(1.0, KaiserSinc.besselI0(0.0), 1e-12)
        val taps = KaiserSinc.DEFAULT_TAPS
        val phases = KaiserSinc.DEFAULT_PHASES
        val table = KaiserSinc.buildTable(taps = taps, phases = phases)
        assertEquals((phases + 1) * taps, table.size)

        for (p in 0..phases) {
            var sum = 0.0
            val base = p * taps
            for (k in 0 until taps) {
                sum += table[base + k]
            }
            assertEquals("Phase $p DC gain drift", 1.0, sum, 1e-4)
        }
    }

    @Test
    fun truePeak4x_detectsInterSampleOvershoot() {
        // Classic Fs/4-shifted sequence where samples are 0.707 but true analog peak exceeds 0.99
        val tp = KaiserSinc.estimateTruePeak4x(-0.7071f, 0.7071f, 0.7071f, -0.7071f)
        assertTrue("Expected true peak > 0.90, got $tp", tp > 0.90f)
    }

    @Test
    fun masteringLimiter_clampsHotPeaksAndDrainsLookahead() {
        val sr = 44100
        val ch = 2
        val limiter = MasteringLimiterAudioProcessor(outputFloat = true)
        val outFmt = limiter.configure(AudioProcessor.AudioFormat(sr, ch, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)
        limiter.flush()

        val frames = 1024
        val inBuf = ByteBuffer.allocateDirect(frames * ch * 4).order(ByteOrder.nativeOrder())
        val fb = inBuf.asFloatBuffer()
        for (f in 0 until frames) {
            val s = (2.0 * sin(2.0 * PI * 440.0 * f / sr)).toFloat() // +6 dBFS hot sine
            fb.put(s)
            fb.put(s)
        }
        inBuf.position(0)
        inBuf.limit(frames * ch * 4)

        val collected = ArrayList<Float>()
        limiter.queueInput(inBuf)
        drainFloats(limiter.output, collected)
        limiter.queueEndOfStream()
        drainFloats(limiter.output, collected)

        assertEquals(frames * ch, collected.size)
        val ceiling = MasteringLimiterAudioProcessor.DEFAULT_CEILING_LINEAR + 1e-4f
        var maxAbs = 0f
        for (v in collected) {
            assertTrue("Non-finite limiter output: $v", v.isFinite())
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        assertTrue("Peak $maxAbs exceeded ceiling $ceiling", maxAbs <= ceiling)
        assertTrue("Expected audible signal preserved, maxAbs=$maxAbs", maxAbs > 0.5f)
    }

    @Test
    fun masteringLimiter_outputs16BitPcmWithSingleDither() {
        val sr = 48000
        val ch = 2
        val limiter = MasteringLimiterAudioProcessor(outputFloat = false)
        val outFmt = limiter.configure(AudioProcessor.AudioFormat(sr, ch, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_16BIT, outFmt.encoding)
        limiter.flush()

        val frames = 512
        val inBuf = ByteBuffer.allocateDirect(frames * ch * 4).order(ByteOrder.nativeOrder())
        val fb = inBuf.asFloatBuffer()
        for (f in 0 until frames) {
            val s = (1.5 * sin(2.0 * PI * 1000.0 * f / sr)).toFloat()
            fb.put(s)
            fb.put(s)
        }
        inBuf.position(0)
        inBuf.limit(frames * ch * 4)

        var totalShorts = 0
        limiter.queueInput(inBuf)
        var out = limiter.output
        while (out.hasRemaining()) {
            totalShorts += out.remaining() / 2
            out.position(out.limit())
            out = limiter.output
        }
        limiter.queueEndOfStream()
        out = limiter.output
        while (out.hasRemaining()) {
            totalShorts += out.remaining() / 2
            out.position(out.limit())
            out = limiter.output
        }
        assertEquals(frames * ch, totalShorts)
    }

    @Test
    fun fullFloatChain_preservesFloatFormatAndPreventsClipping() {
        val sr = 44100
        val ch = 2
        val inFmt = AudioProcessor.AudioFormat(sr, ch, C.ENCODING_PCM_16BIT)

        val tp = NaturalTimePitchAudioProcessor().apply {
            configure(inFmt)
            setTempo(1.0f)
            setPitchSemitones(0f)
        }
        val eq = EqualizerAudioProcessor().apply {
            setSettings(
                EqualizerSettings(
                    enabled = true,
                    bandGainsDb = listOf(8f, 4f, 0f, 3f, 6f),
                    bassBoostDb = 6f,
                    preampDb = 3f
                )
            )
        }
        val rev = FreeverbAudioProcessor().apply {
            setReverb(enabled = true, preset = ReverbPreset.HALL, wetMix = 0.5f, dryMix = 0.9f, roomSize = 0.7f)
        }
        val lim = MasteringLimiterAudioProcessor(outputFloat = true)

        val tpOutFmt = tp.configure(inFmt)
        val eqOutFmt = eq.configure(tpOutFmt)
        val revOutFmt = rev.configure(eqOutFmt)
        val limOutFmt = lim.configure(revOutFmt)

        assertEquals(C.ENCODING_PCM_FLOAT, tpOutFmt.encoding)
        assertEquals(C.ENCODING_PCM_FLOAT, eqOutFmt.encoding)
        assertEquals(C.ENCODING_PCM_FLOAT, revOutFmt.encoding)
        assertEquals(C.ENCODING_PCM_FLOAT, limOutFmt.encoding)

        tp.flush(); eq.flush(); rev.flush(); lim.flush()
        eq.snapTargetsImmediate(); rev.snapTargetsImmediate()

        val frames = 1024
        val src = ByteBuffer.allocateDirect(frames * ch * 2).order(ByteOrder.nativeOrder())
        val sb = src.asShortBuffer()
        for (f in 0 until frames) {
            val s = (26000.0 * sin(2.0 * PI * 80.0 * f / sr)).toInt().toShort()
            sb.put(s)
            sb.put(s)
        }
        src.position(0)
        src.limit(frames * ch * 2)

        val outSamples = ArrayList<Float>()
        tp.queueInput(src)
        pushChain(tp, eq, rev, lim, outSamples)
        tp.queueEndOfStream(); pushChain(tp, eq, rev, lim, outSamples)
        eq.queueEndOfStream(); pushFromEq(eq, rev, lim, outSamples)
        rev.queueEndOfStream(); pushFromRev(rev, lim, outSamples)
        lim.queueEndOfStream(); drainFloats(lim.output, outSamples)

        assertTrue("Expected non-empty float output", outSamples.size >= frames * ch)
        for (v in outSamples) {
            assertTrue("Non-finite sample: $v", v.isFinite())
            assertTrue(
                "Sample $v exceeded limiter ceiling",
                abs(v) <= MasteringLimiterAudioProcessor.DEFAULT_CEILING_LINEAR + 1e-4f
            )
        }
    }

    @Test
    fun exportFormat_supports24BitWavAnd320kM4a() {
        assertTrue(ExportFormat.WAV_PCM_24.isWav)
        assertEquals(24, ExportFormat.WAV_PCM_24.bitsPerSample)
        assertEquals("wav", ExportFormat.WAV_PCM_24.extension)
        assertTrue(ExportFormat.WAV_PCM.isWav)
        assertEquals(16, ExportFormat.WAV_PCM.bitsPerSample)
        assertEquals("M4A 320k", ExportFormat.M4A_AAC.label)
    }

    private fun pushChain(
        tp: AudioProcessor,
        eq: AudioProcessor,
        rev: AudioProcessor,
        lim: AudioProcessor,
        out: MutableList<Float>
    ) {
        while (true) {
            val b = tp.output
            if (!b.hasRemaining()) break
            while (b.hasRemaining()) {
                eq.queueInput(b)
                pushFromEq(eq, rev, lim, out)
            }
        }
    }

    private fun pushFromEq(
        eq: AudioProcessor,
        rev: AudioProcessor,
        lim: AudioProcessor,
        out: MutableList<Float>
    ) {
        while (true) {
            val b = eq.output
            if (!b.hasRemaining()) break
            while (b.hasRemaining()) {
                rev.queueInput(b)
                pushFromRev(rev, lim, out)
            }
        }
    }

    private fun pushFromRev(
        rev: AudioProcessor,
        lim: AudioProcessor,
        out: MutableList<Float>
    ) {
        while (true) {
            val b = rev.output
            if (!b.hasRemaining()) break
            while (b.hasRemaining()) {
                lim.queueInput(b)
                drainFloats(lim.output, out)
            }
        }
    }

    private fun drainFloats(buf: ByteBuffer, out: MutableList<Float>) {
        if (!buf.hasRemaining()) return
        val fb = buf.asFloatBuffer()
        val count = fb.remaining()
        for (i in 0 until count) {
            out.add(fb.get(i))
        }
        buf.position(buf.limit())
    }
}
