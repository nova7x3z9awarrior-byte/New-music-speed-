package com.example

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.audio.DspQualityMode
import com.example.audio.FreeverbAudioProcessor
import com.example.audio.NaturalTimePitchAudioProcessor
import com.example.audio.ReverbPreset
import com.example.ui.screens.fractionToPitch
import com.example.ui.screens.fractionToTempo
import com.example.ui.screens.pitchToFraction
import com.example.ui.screens.tempoToFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class DspAudioProcessorTest {

    private fun generateStereoSinePcm16(
        sampleRate: Int,
        frames: Int,
        freqHz: Double = 440.0
    ): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * freqHz * i / sampleRate) * 0.5 * 32767.0).toInt().toShort()
            buf.putShort(s)
            buf.putShort(s)
        }
        buf.flip()
        return buf
    }

    private fun drainProcessor(processor: AudioProcessor): List<Short> {
        val samples = mutableListOf<Short>()
        while (true) {
            val out = processor.output
            if (!out.hasRemaining()) break
            while (out.remaining() >= 2) {
                samples.add(out.getShort())
            }
        }
        return samples
    }

    @Test
    fun timePitchProcessor_tempoAndPitchMaintainExpectedFrameRatios() {
        val sampleRate = 44100
        val inputFrames = sampleRate // 1.0 second
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)

        // 1. Slow down to 50% -> ~2.0x output samples
        val slowProc = NaturalTimePitchAudioProcessor()
        slowProc.configure(format)
        slowProc.flush()
        slowProc.setQualityMode(DspQualityMode.SMOOTH_LOW_END)
        slowProc.setTempo(0.50f)
        slowProc.setPitchSemitones(0f)

        val chunkSizeFrames = 2048
        val fullInput = generateStereoSinePcm16(sampleRate, inputFrames)
        val slowOut = mutableListOf<Short>()
        while (fullInput.hasRemaining()) {
            val bytes = minOf(fullInput.remaining(), chunkSizeFrames * 4)
            val slice = fullInput.slice().order(ByteOrder.nativeOrder())
            slice.limit(bytes)
            fullInput.position(fullInput.position() + bytes)
            slowProc.queueInput(slice)
            slowOut.addAll(drainProcessor(slowProc))
        }
        slowProc.queueEndOfStream()
        slowOut.addAll(drainProcessor(slowProc))

        val slowRatio = (slowOut.size / 2.0) / inputFrames
        assertTrue("Expected ~2.0x frames for 50% tempo, got $slowRatio", slowRatio in 1.75..2.25)

        // 2. Pitch shift +7 semitones at 100% tempo -> ~1.0x output samples
        val pitchProc = NaturalTimePitchAudioProcessor()
        pitchProc.configure(format)
        pitchProc.flush()
        pitchProc.setTempo(1.0f)
        pitchProc.setPitchSemitones(7.0f)

        val pitchIn = generateStereoSinePcm16(sampleRate, inputFrames, freqHz = 220.0)
        val pitchOut = mutableListOf<Short>()
        while (pitchIn.hasRemaining()) {
            val bytes = minOf(pitchIn.remaining(), chunkSizeFrames * 4)
            val slice = pitchIn.slice().order(ByteOrder.nativeOrder())
            slice.limit(bytes)
            pitchIn.position(pitchIn.position() + bytes)
            pitchProc.queueInput(slice)
            pitchOut.addAll(drainProcessor(pitchProc))
        }
        pitchProc.queueEndOfStream()
        pitchOut.addAll(drainProcessor(pitchProc))

        val pitchRatio = (pitchOut.size / 2.0) / inputFrames
        assertTrue("Expected ~1.0x duration for +7st at 100% tempo, got $pitchRatio", pitchRatio in 0.85..1.15)
        assertTrue("Output should contain non-zero signal", pitchOut.any { abs(it.toInt()) > 1000 })
    }

    @Test
    fun reverbProcessor_producesCleanStereoOutputForAllPresets() {
        val format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        val reverb = FreeverbAudioProcessor()
        reverb.configure(format)
        reverb.flush()

        for (preset in ReverbPreset.entries) {
            reverb.setReverb(enabled = true, preset = preset)
            val input = generateStereoSinePcm16(44100, 4096, freqHz = 330.0)
            reverb.queueInput(input)
            val out = drainProcessor(reverb)
            assertEquals("Reverb must preserve frame count", 4096 * 2, out.size)
            assertTrue("Reverb output must be audible", out.any { abs(it.toInt()) > 100 })
        }
    }

    @Test
    fun sliderMapping_roundTripsAccurately() {
        assertEquals(0.5f, tempoToFraction(100f), 0.001f)
        assertEquals(100f, fractionToTempo(0.5f), 0.01f)
        assertEquals(25f, fractionToTempo(0f), 0.01f)
        assertEquals(200f, fractionToTempo(1f), 0.01f)

        assertEquals(0.5f, pitchToFraction(0f), 0.001f)
        assertEquals(0f, fractionToPitch(0.5f), 0.01f)
        assertEquals(-12f, fractionToPitch(0f), 0.01f)
        assertEquals(12f, fractionToPitch(1f), 0.01f)
    }

    @Test
    fun timePitchProcessor_neutralReentryMidStreamDrainsSmoothly() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val proc = NaturalTimePitchAudioProcessor()
        proc.configure(format)
        proc.flush()

        proc.setTempo(1.25f)
        proc.setPitchSemitones(3.0f)
        val part1 = generateStereoSinePcm16(sampleRate, sampleRate / 2, 330.0)
        proc.queueInput(part1)
        val out1 = drainProcessor(proc)
        assertTrue("Expected processed audio in phase 1", out1.isNotEmpty())

        // Switch back to neutral 100% / 0.00 mid-stream
        proc.setTempo(1.0f)
        proc.setPitchSemitones(0.0f)
        val part2 = generateStereoSinePcm16(sampleRate, sampleRate / 2, 440.0)
        proc.queueInput(part2)
        val out2 = drainProcessor(proc)
        proc.queueEndOfStream()
        val tail = drainProcessor(proc)
        assertTrue("Expected clean neutral transition output", (out2.size + tail.size) > sampleRate / 2)
    }

    @Test
    fun reverbProcessor_monoFastPathPreservesFrames() {
        val format = AudioProcessor.AudioFormat(44100, 1, C.ENCODING_PCM_16BIT)
        val reverb = FreeverbAudioProcessor()
        reverb.configure(format)
        reverb.flush()
        reverb.setReverb(enabled = true, preset = ReverbPreset.HALL)

        val buf = ByteBuffer.allocateDirect(4096 * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until 4096) {
            val s = (sin(2.0 * PI * 330.0 * i / 44100) * 0.5 * 32767.0).toInt().toShort()
            buf.putShort(s)
        }
        buf.flip()
        reverb.queueInput(buf)
        val out = drainProcessor(reverb)
        assertEquals("Mono reverb must preserve sample count", 4096, out.size)
        assertTrue("Mono reverb output must be non-silent", out.any { abs(it.toInt()) > 100 })
    }
}

