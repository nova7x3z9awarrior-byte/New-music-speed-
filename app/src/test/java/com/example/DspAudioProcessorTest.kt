package com.example

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.audio.DspQualityMode
import com.example.audio.EqualizerAudioProcessor
import com.example.audio.EqualizerSettings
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
    fun timePitchProcessor_pitchDownAndTempoDownProduceCleanSignal() {
        val sampleRate = 44100
        val inputFrames = sampleRate
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val chunkSizeFrames = 2048

        fun runCase(tempo: Float, pitchSt: Float, mode: DspQualityMode): Pair<Double, Double> {
            val proc = NaturalTimePitchAudioProcessor()
            proc.configure(format)
            proc.flush()
            proc.setQualityMode(mode)
            proc.setTempo(tempo)
            proc.setPitchSemitones(pitchSt)

            val input = generateStereoSinePcm16(sampleRate, inputFrames, freqHz = 220.0)
            val output = mutableListOf<Short>()
            while (input.hasRemaining()) {
                val bytes = minOf(input.remaining(), chunkSizeFrames * 4)
                val slice = input.slice().order(ByteOrder.nativeOrder())
                slice.limit(bytes)
                input.position(input.position() + bytes)
                proc.queueInput(slice)
                output.addAll(drainProcessor(proc))
            }
            proc.queueEndOfStream()
            output.addAll(drainProcessor(proc))

            val ratio = (output.size / 2.0) / inputFrames
            var sumSq = 0.0
            for (s in output) {
                val v = s / 32768.0
                sumSq += v * v
            }
            val rms = kotlin.math.sqrt(sumSq / output.size.coerceAtLeast(1))
            return ratio to rms
        }

        val (pitchDownRatio, pitchDownRms) = runCase(1.0f, -5.0f, DspQualityMode.SMOOTH_LOW_END)
        assertTrue("Expected ~1.0x duration for -5st at 100% tempo, got $pitchDownRatio", pitchDownRatio in 0.88..1.12)
        assertTrue("Expected strong clean RMS on pitch-down, got $pitchDownRms", pitchDownRms > 0.20)

        val (tempoDownRatio, tempoDownRms) = runCase(0.65f, 0.0f, DspQualityMode.SMOOTH_LOW_END)
        assertTrue("Expected ~1.54x duration for 65% tempo, got $tempoDownRatio", tempoDownRatio in 1.38..1.72)
        assertTrue("Expected strong clean RMS on tempo-down, got $tempoDownRms", tempoDownRms > 0.20)

        val (comboRatio, comboRms) = runCase(0.75f, -4.0f, DspQualityMode.HIGH_PRECISION)
        assertTrue("Expected ~1.33x duration for 75% tempo & -4st, got $comboRatio", comboRatio in 1.18..1.48)
        assertTrue("Expected strong clean RMS on combined slow+low, got $comboRms", comboRms > 0.20)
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

    @Test
    fun phaseLockedVocoder_maintainsPitchFrequencyAndSmoothEnvelopeWithoutFlutter() {
        val sampleRate = 44100
        val inputFrames = sampleRate // 1.0s
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val chunkSizeFrames = 2048

        // Test 1: Pitch down -12st (440Hz -> ~220Hz) at 100% tempo
        val procDown = NaturalTimePitchAudioProcessor()
        procDown.configure(format)
        procDown.flush()
        procDown.setQualityMode(DspQualityMode.SMOOTH_LOW_END)
        procDown.setTempo(1.0f)
        procDown.setPitchSemitones(-12.0f)

        val input440 = generateStereoSinePcm16(sampleRate, inputFrames, freqHz = 440.0)
        val outDown = mutableListOf<Short>()
        while (input440.hasRemaining()) {
            val bytes = minOf(input440.remaining(), chunkSizeFrames * 4)
            val slice = input440.slice().order(ByteOrder.nativeOrder())
            slice.limit(bytes)
            input440.position(input440.position() + bytes)
            procDown.queueInput(slice)
            outDown.addAll(drainProcessor(procDown))
        }
        procDown.queueEndOfStream()
        outDown.addAll(drainProcessor(procDown))

        val totalOutFrames = outDown.size / 2
        val midStart = totalOutFrames / 4
        val midEnd = (totalOutFrames * 3) / 4

        // Estimate fundamental via positive zero crossings on L channel in steady state
        var zeroCrossings = 0
        for (f in midStart until midEnd) {
            val prev = outDown[(f - 1) * 2].toInt()
            val curr = outDown[f * 2].toInt()
            if (prev <= 0 && curr > 0) zeroCrossings++
        }
        val estFreqHz = zeroCrossings.toDouble() * sampleRate / (midEnd - midStart)
        assertTrue("Expected ~220Hz for -12st from 440Hz, got $estFreqHz Hz", estFreqHz in 210.0..230.0)

        // Verify steady-state envelope has zero WSOLA 30Hz amplitude flutter (block RMS variation < 6%)
        val blockFrames = 1024
        val blockRmsList = mutableListOf<Double>()
        var f = midStart
        while (f + blockFrames <= midEnd) {
            var sumSq = 0.0
            for (k in 0 until blockFrames) {
                val s = outDown[(f + k) * 2] / 32768.0
                sumSq += s * s
            }
            blockRmsList.add(kotlin.math.sqrt(sumSq / blockFrames))
            f += blockFrames
        }
        val minRms = blockRmsList.minOrNull() ?: 0.0
        val maxRms = blockRmsList.maxOrNull() ?: 0.0
        val avgRms = blockRmsList.average()
        assertTrue("Expected clean audible RMS (> 0.25), got $avgRms", avgRms > 0.25)
        val rippleRatio = (maxRms - minRms) / avgRms
        assertTrue("Expected smooth envelope without flutter (< 0.05), got $rippleRatio", rippleRatio < 0.05)

        // Test 2: Tempo down 65% in HIGH_PRECISION keeps exact frequency & stereo balance
        val procSlow = NaturalTimePitchAudioProcessor()
        procSlow.configure(format)
        procSlow.flush()
        procSlow.setQualityMode(DspQualityMode.HIGH_PRECISION)
        procSlow.setTempo(0.65f)
        procSlow.setPitchSemitones(0.0f)

        val input330 = generateStereoSinePcm16(sampleRate, inputFrames, freqHz = 330.0)
        val outSlow = mutableListOf<Short>()
        while (input330.hasRemaining()) {
            val bytes = minOf(input330.remaining(), chunkSizeFrames * 4)
            val slice = input330.slice().order(ByteOrder.nativeOrder())
            slice.limit(bytes)
            input330.position(input330.position() + bytes)
            procSlow.queueInput(slice)
            outSlow.addAll(drainProcessor(procSlow))
        }
        procSlow.queueEndOfStream()
        outSlow.addAll(drainProcessor(procSlow))

        val slowFrames = outSlow.size / 2
        val sMidStart = slowFrames / 4
        val sMidEnd = (slowFrames * 3) / 4
        var slowCrossings = 0
        var stereoDiffSq = 0.0
        for (i in sMidStart until sMidEnd) {
            val prev = outSlow[(i - 1) * 2].toInt()
            val currL = outSlow[i * 2].toInt()
            val currR = outSlow[i * 2 + 1].toInt()
            if (prev <= 0 && currL > 0) slowCrossings++
            val d = (currL - currR) / 32768.0
            stereoDiffSq += d * d
        }
        val slowFreq = slowCrossings.toDouble() * sampleRate / (sMidEnd - sMidStart)
        val stereoDriftRms = kotlin.math.sqrt(stereoDiffSq / (sMidEnd - sMidStart))
        assertTrue("Expected ~330Hz when slowing to 65%, got $slowFreq Hz", slowFreq in 320.0..340.0)
        assertTrue("Expected stereo phase coherence (L-R drift < 0.01), got $stereoDriftRms", stereoDriftRms < 0.01)
    }

    @Test
    fun reverbWithMidStreamPitchAndTempoSweep_doesNotStallOrDropFrames() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val timePitch = NaturalTimePitchAudioProcessor()
        val reverb = FreeverbAudioProcessor()

        timePitch.configure(format)
        timePitch.flush()
        reverb.configure(format)
        reverb.flush()

        reverb.setReverb(enabled = true, preset = ReverbPreset.HALL)
        timePitch.setQualityMode(DspQualityMode.SMOOTH_LOW_END)
        timePitch.setTempo(1.0f)
        timePitch.setPitchSemitones(0.0f)

        val chunkFrames = 2048
        val totalChunks = 30 // ~1.4s total audio
        val allReverbOut = mutableListOf<Short>()

        for (c in 0 until totalChunks) {
            // Mid-stream transitions with Reverb ON:
            // chunks 0..5: neutral bypass (100% / 0st)
            // chunks 6..13: pitch -3.5st at 100% tempo (tests bypassHistory seeding!)
            // chunks 14..21: pitch +2.5st & tempo 85%
            // chunks 22..29: back to neutral 100% / 0st
            when (c) {
                6 -> {
                    timePitch.setPitchSemitones(-3.5f)
                }
                14 -> {
                    timePitch.setTempo(0.85f)
                    timePitch.setPitchSemitones(2.5f)
                }
                22 -> {
                    timePitch.setTempo(1.0f)
                    timePitch.setPitchSemitones(0.0f)
                }
            }

            val input = generateStereoSinePcm16(sampleRate, chunkFrames, freqHz = 330.0)
            timePitch.queueInput(input)
            val stretched = drainProcessor(timePitch)

            // Every chunk after initial pre-fill should emit audio continuously without stalls
            if (c >= 2) {
                assertTrue("Expected continuous frames at chunk $c with reverb+pitch change", stretched.isNotEmpty())
            }

            if (stretched.isNotEmpty()) {
                val pcmOut = ByteBuffer.allocateDirect(stretched.size * 2).order(ByteOrder.nativeOrder())
                for (s in stretched) pcmOut.putShort(s)
                pcmOut.flip()
                reverb.queueInput(pcmOut)
                allReverbOut.addAll(drainProcessor(reverb))
            }
        }

        timePitch.queueEndOfStream()
        val tail = drainProcessor(timePitch)
        if (tail.isNotEmpty()) {
            val pcmTail = ByteBuffer.allocateDirect(tail.size * 2).order(ByteOrder.nativeOrder())
            for (s in tail) pcmTail.putShort(s)
            pcmTail.flip()
            reverb.queueInput(pcmTail)
            allReverbOut.addAll(drainProcessor(reverb))
        }
        reverb.queueEndOfStream()
        allReverbOut.addAll(drainProcessor(reverb))

        val totalFrames = allReverbOut.size / 2
        assertTrue("Expected full continuous output frames with reverb + sweep, got $totalFrames", totalFrames > sampleRate)

        // Ensure no silent dropout chunk (>= 512 consecutive near-zero frames) in steady state
        var zeroRun = 0
        var maxZeroRun = 0
        for (f in 2048 until totalFrames - 2048) {
            val amp = abs(allReverbOut[f * 2].toInt())
            if (amp < 15) {
                zeroRun++
                if (zeroRun > maxZeroRun) maxZeroRun = zeroRun
            } else {
                zeroRun = 0
            }
        }
        assertTrue("Detected silent stall run of $maxZeroRun frames during Reverb + Pitch/Tempo change", maxZeroRun < 512)
    }

    @Test
    fun timePitchProcessor_monoAudioSeekFlushAndPitchProducesCleanSignal() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT)
        val proc = NaturalTimePitchAudioProcessor()
        proc.configure(format)
        proc.flush()
        proc.setTempo(1.20f)
        proc.setPitchSemitones(-3.0f)

        fun generateMono(frames: Int): ByteBuffer {
            val b = ByteBuffer.allocateDirect(frames * 2).order(ByteOrder.nativeOrder())
            for (i in 0 until frames) {
                val s = (sin(2.0 * PI * 330.0 * i / sampleRate) * 0.5 * 32767.0).toInt().toShort()
                b.putShort(s)
            }
            b.flip()
            return b
        }

        proc.queueInput(generateMono(16384))
        val outBeforeSeek = drainProcessor(proc)
        assertTrue("Expected mono audio output before seek", outBeforeSeek.isNotEmpty())

        // Simulate seek/fast-forward flush on a mono recording
        proc.flush()
        proc.queueInput(generateMono(22050))
        val outAfterSeek = mutableListOf<Short>()
        outAfterSeek.addAll(drainProcessor(proc))
        proc.queueEndOfStream()
        outAfterSeek.addAll(drainProcessor(proc))

        assertTrue("Expected healthy mono audio after seek flush", outAfterSeek.size > 15000)
        assertTrue("Mono output after seek must be audible", outAfterSeek.any { abs(it.toInt()) > 1000 })
    }

    @Test
    fun equalizerProcessor_flatBypassIsBitExactAndBoostIncreasesRms() {
        val sampleRate = 44100
        val frames = 4096
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val eq = EqualizerAudioProcessor()
        eq.configure(format)
        eq.flush()

        val dryInput = generateStereoSinePcm16(sampleRate, frames, freqHz = 80.0)
        val dryCopy = dryInput.duplicate().order(ByteOrder.nativeOrder())
        val expectedSamples = mutableListOf<Short>()
        while (dryCopy.remaining() >= 2) expectedSamples.add(dryCopy.getShort())

        // Disabled -> bit-exact pass-through
        eq.setSettings(EqualizerSettings(enabled = false, bandGainsDb = listOf(9f, 0f, 0f, 0f, 0f)))
        eq.queueInput(dryInput)
        val bypassOut = drainProcessor(eq)
        assertEquals("Disabled EQ must be bit-exact pass-through", expectedSamples, bypassOut)

        // Enable +9 dB low-band & +3 dB preamp with immediate snap
        eq.setSettings(
            EqualizerSettings(
                enabled = true,
                bandGainsDb = listOf(9f, 3f, 0f, 0f, 0f),
                bassBoostDb = 4f,
                preampDb = 2f
            )
        )
        eq.snapTargetsImmediate()
        eq.queueInput(generateStereoSinePcm16(sampleRate, frames, freqHz = 80.0))
        val boostedOut = drainProcessor(eq)
        assertEquals(frames * 2, boostedOut.size)

        val dryPeak = expectedSamples.maxOf { abs(it.toInt()) }
        val boostedPeak = boostedOut.drop(frames / 2).maxOf { abs(it.toInt()) }
        assertTrue(
            "Boosted low-end EQ peak ($boostedPeak) should exceed dry peak ($dryPeak)",
            boostedPeak > dryPeak
        )
    }

    @Test
    fun timePitchProcessor_formantPreservationAndSnapTargetsImmediateProduceInstantAudio() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val proc = NaturalTimePitchAudioProcessor()
        proc.configure(format)
        proc.flush()
        proc.setQualityMode(DspQualityMode.HIGH_PRECISION)
        proc.setPreserveFormants(true)
        proc.setTempo(0.82f)
        proc.setPitchSemitones(-4.5f)
        proc.snapTargetsImmediate()

        val input = generateStereoSinePcm16(sampleRate, sampleRate / 2, freqHz = 261.63)
        proc.queueInput(input)
        val firstChunk = drainProcessor(proc)
        proc.queueEndOfStream()
        val tail = drainProcessor(proc)
        val combined = firstChunk + tail

        assertTrue("Expected audible formant-preserved output", combined.any { abs(it.toInt()) > 1500 })
        // Verify no excessive silent gap at the start after snapTargetsImmediate()
        val firstAudibleIdx = combined.indexOfFirst { abs(it.toInt()) > 200 }
        assertTrue("Audio should emerge promptly after snapTargetsImmediate(), got idx=$firstAudibleIdx", firstAudibleIdx in 0..8192)
    }

    @Test
    fun reverbProcessor_customMixRoomSizeAndMidStreamPresetSwitchStaySmooth() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val reverb = FreeverbAudioProcessor()
        reverb.configure(format)
        reverb.flush()

        reverb.setReverb(
            enabled = true,
            preset = ReverbPreset.ROOM,
            wetMix = 0.28f,
            dryMix = 0.85f,
            roomSize = 0.52f
        )
        reverb.snapTargetsImmediate()

        val out1 = mutableListOf<Short>()
        reverb.queueInput(generateStereoSinePcm16(sampleRate, 4096, freqHz = 330.0))
        out1.addAll(drainProcessor(reverb))
        assertEquals(4096 * 2, out1.size)

        // Switch preset and mix mid-stream (tests crossfade pre-delay without clicks/NaNs)
        reverb.setReverb(
            enabled = true,
            preset = ReverbPreset.CATHEDRAL,
            wetMix = 0.65f,
            dryMix = 0.60f,
            roomSize = 0.92f
        )
        val out2 = mutableListOf<Short>()
        reverb.queueInput(generateStereoSinePcm16(sampleRate, 4096, freqHz = 330.0))
        out2.addAll(drainProcessor(reverb))
        assertEquals(4096 * 2, out2.size)
        assertTrue("Expected rich audible reverb output after preset crossfade", out2.any { abs(it.toInt()) > 200 })
    }

    @Test
    fun reverbWithPitchDecreaseAndSweep_maintainsContinuousRmsWithoutFadeDip() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val timePitch = NaturalTimePitchAudioProcessor()
        val reverb = FreeverbAudioProcessor()

        timePitch.configure(format)
        timePitch.flush()
        reverb.configure(format)
        reverb.flush()

        reverb.setReverb(
            enabled = true,
            preset = ReverbPreset.HALL,
            wetMix = 0.45f,
            dryMix = 0.85f,
            roomSize = 0.82f
        )
        reverb.snapTargetsImmediate()
        timePitch.setQualityMode(DspQualityMode.SMOOTH_LOW_END)
        timePitch.setPreserveFormants(true)
        timePitch.setTempo(1.0f)
        timePitch.setPitchSemitones(0.0f)

        val chunkFrames = 2048
        val chunkRmsList = mutableListOf<Double>()

        // 40 chunks (~1.85s): start neutral with reverb ON, step pitch down to -8st,
        // decrease tempo to 75%, sweep back across +2st and down to 0st without flushing.
        for (c in 0 until 40) {
            when (c) {
                6 -> timePitch.setPitchSemitones(-3.0f)
                12 -> timePitch.setPitchSemitones(-8.0f)
                18 -> timePitch.setTempo(0.75f)
                26 -> timePitch.setPitchSemitones(2.0f)
                33 -> {
                    timePitch.setTempo(1.0f)
                    timePitch.setPitchSemitones(0.0f)
                }
            }

            val input = generateStereoSinePcm16(sampleRate, chunkFrames, freqHz = 330.0)
            timePitch.queueInput(input)
            val tpOut = drainProcessor(timePitch)
            if (tpOut.isNotEmpty()) {
                val pcm = ByteBuffer.allocateDirect(tpOut.size * 2).order(ByteOrder.nativeOrder())
                for (s in tpOut) pcm.putShort(s)
                pcm.flip()
                reverb.queueInput(pcm)
                val rvOut = drainProcessor(reverb)
                if (rvOut.isNotEmpty()) {
                    var sumSq = 0.0
                    for (s in rvOut) {
                        val v = s / 32768.0
                        sumSq += v * v
                    }
                    chunkRmsList.add(kotlin.math.sqrt(sumSq / rvOut.size))
                }
            }
        }

        // Steady state chunks (skip first chunk ramp-up) must never dip near silence (< 0.12 RMS)
        assertTrue("Expected >= 30 active chunks, got ${chunkRmsList.size}", chunkRmsList.size >= 30)
        val minChunkRms = chunkRmsList.drop(2).minOrNull() ?: 0.0
        assertTrue(
            "Detected RMS fade-dip during live Reverb + Pitch decrease/sweep (minRms=$minChunkRms)",
            minChunkRms > 0.12
        )

        // Verify continuous media duration tracking remains positive and proportional
        val trackedMediaUs = timePitch.getMediaDuration(1_000_000L)
        assertTrue("Expected valid tracked media duration, got $trackedMediaUs", trackedMediaUs in 600_000L..1_300_000L)
    }

    @Test
    fun reverbProcessor_highWetMixMaintainsHeadroomWithoutHardClipping() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val reverb = FreeverbAudioProcessor()
        reverb.configure(format)
        reverb.flush()

        reverb.setReverb(
            enabled = true,
            preset = ReverbPreset.CATHEDRAL,
            wetMix = 1.0f,
            dryMix = 1.0f,
            roomSize = 1.0f
        )
        reverb.snapTargetsImmediate()

        val allOut = mutableListOf<Short>()
        for (c in 0 until 12) {
            if (c == 6) {
                reverb.setReverb(
                    enabled = true,
                    preset = ReverbPreset.HALL,
                    wetMix = 1.0f,
                    dryMix = 0.8f,
                    roomSize = 0.9f
                )
            }
            reverb.queueInput(generateStereoSinePcm16(sampleRate, 2048, freqHz = 280.0))
            allOut.addAll(drainProcessor(reverb))
        }
        assertTrue("Expected non-empty high-wet reverb output", allOut.size >= 12 * 2048 * 2)
        // Soft headroom prevents sustained hard-rail clipping (32767/-32768) even at max wet + dry
        val clippedSamples = allOut.count { abs(it.toInt()) >= 32766 }
        assertTrue("Too many rail-clipped samples ($clippedSamples / ${allOut.size})", clippedSamples < allOut.size / 100)
    }

    @Test
    fun signalsmithVocoder_preservesStereoPanningAndPhaseCoherence() {
        val sampleRate = 44100
        val inputFrames = sampleRate // 1.0s
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val proc = NaturalTimePitchAudioProcessor()
        proc.configure(format)
        proc.flush()
        proc.setQualityMode(DspQualityMode.HIGH_PRECISION)
        proc.setTempo(0.70f)
        proc.setPitchSemitones(5.0f)
        proc.snapTargetsImmediate()

        val buf = ByteBuffer.allocateDirect(inputFrames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until inputFrames) {
            val t = i.toDouble() / sampleRate
            val l = (0.45 * sin(2.0 * PI * 330.0 * t) + 0.20 * sin(2.0 * PI * 660.0 * t)) * 32767.0
            val r = (0.18 * sin(2.0 * PI * 330.0 * t + 0.35) + 0.09 * sin(2.0 * PI * 660.0 * t + 0.35)) * 32767.0
            buf.putShort(l.toInt().coerceIn(-32768, 32767).toShort())
            buf.putShort(r.toInt().coerceIn(-32768, 32767).toShort())
        }
        buf.flip()

        val out = mutableListOf<Short>()
        val chunkBytes = 2048 * 4
        while (buf.hasRemaining()) {
            val bytes = minOf(buf.remaining(), chunkBytes)
            val slice = buf.slice().order(ByteOrder.nativeOrder())
            slice.limit(bytes)
            buf.position(buf.position() + bytes)
            proc.queueInput(slice)
            out.addAll(drainProcessor(proc))
        }
        proc.queueEndOfStream()
        out.addAll(drainProcessor(proc))

        val outFrames = out.size / 2
        val start = outFrames / 5
        val end = (outFrames * 4) / 5
        var sumLSq = 0.0
        var sumRSq = 0.0
        for (f in start until end) {
            val l = out[f * 2] / 32768.0
            val r = out[f * 2 + 1] / 32768.0
            sumLSq += l * l
            sumRSq += r * r
        }
        val n = (end - start).coerceAtLeast(1)
        val rmsL = kotlin.math.sqrt(sumLSq / n)
        val rmsR = kotlin.math.sqrt(sumRSq / n)

        assertTrue("Expected strong left channel RMS, got $rmsL", rmsL > 0.20)
        assertTrue("Expected strong right channel RMS, got $rmsR", rmsR > 0.08)
        val lrRatio = rmsL / rmsR
        assertTrue("Expected L/R panning ratio (~2.35) preserved without stereo collapse, got $lrRatio", lrRatio in 1.7..3.1)
    }

    @Test
    fun signalsmithVocoder_preservesTransientAttacksOnSlowStretch() {
        val sampleRate = 44100
        val inputFrames = sampleRate // 1.0s with 3 sharp drum-like impulses
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
        val proc = NaturalTimePitchAudioProcessor()
        proc.configure(format)
        proc.flush()
        proc.setQualityMode(DspQualityMode.SMOOTH_LOW_END)
        proc.setTempo(0.65f)
        proc.setPitchSemitones(0.0f)
        proc.snapTargetsImmediate()

        val buf = ByteBuffer.allocateDirect(inputFrames * 4).order(ByteOrder.nativeOrder())
        val hitPositions = listOf(11025, 22050, 33075)
        for (i in 0 until inputFrames) {
            var sample = 0.07 * sin(2.0 * PI * 220.0 * i / sampleRate)
            for (hit in hitPositions) {
                val d = i - hit
                if (d in 0 until 450) {
                    val env = kotlin.math.exp(-d / 85.0)
                    sample += 0.78 * env * sin(2.0 * PI * 1400.0 * d / sampleRate)
                }
            }
            val s = (sample * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
            buf.putShort(s)
            buf.putShort(s)
        }
        buf.flip()

        val out = mutableListOf<Short>()
        val chunkBytes = 2048 * 4
        while (buf.hasRemaining()) {
            val bytes = minOf(buf.remaining(), chunkBytes)
            val slice = buf.slice().order(ByteOrder.nativeOrder())
            slice.limit(bytes)
            buf.position(buf.position() + bytes)
            proc.queueInput(slice)
            out.addAll(drainProcessor(proc))
        }
        proc.queueEndOfStream()
        out.addAll(drainProcessor(proc))

        val outFrames = out.size / 2
        val ratio = outFrames.toDouble() / inputFrames
        assertTrue("Expected ~1.54x duration at 65% tempo, got $ratio", ratio in 1.38..1.72)

        val peakAmp = out.maxOf { abs(it.toInt()) } / 32768.0
        var sumSq = 0.0
        for (i in 0 until outFrames) {
            val v = out[i * 2] / 32768.0
            sumSq += v * v
        }
        val overallRms = kotlin.math.sqrt(sumSq / outFrames.coerceAtLeast(1))
        val crestFactor = peakAmp / overallRms.coerceAtLeast(1e-6)
        assertTrue("Expected sharp transient peak > 0.40, got $peakAmp", peakAmp > 0.40)
        assertTrue("Expected high crest factor (> 3.2) showing preserved transients without smearing, got $crestFactor", crestFactor > 3.2)
    }

    @Test
    fun signalsmithVocoder_preservesFormantsAndCrossfadesLiveFromBypass() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)

        fun generateVowelChunk(frames: Int, startFrameOffset: Int): ByteBuffer {
            val b = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until frames) {
                val t = (startFrameOffset + i).toDouble() / sampleRate
                // Synthetic vocal vowel: f0=150Hz with formant peaks around 450Hz & 1500Hz
                val s = (0.14 * sin(2.0 * PI * 150.0 * t) +
                    0.30 * sin(2.0 * PI * 450.0 * t) +
                    0.18 * sin(2.0 * PI * 600.0 * t) +
                    0.22 * sin(2.0 * PI * 1500.0 * t) +
                    0.12 * sin(2.0 * PI * 1650.0 * t)) * 32767.0
                val v = s.toInt().coerceIn(-32768, 32767).toShort()
                b.putShort(v)
                b.putShort(v)
            }
            b.flip()
            return b
        }

        // 1. Extreme +7st and -7st formant-preserved vocal passes
        for (semitones in listOf(7.0f, -7.0f)) {
            val proc = NaturalTimePitchAudioProcessor()
            proc.configure(format)
            proc.flush()
            proc.setQualityMode(DspQualityMode.HIGH_PRECISION)
            proc.setPreserveFormants(true)
            proc.setTempo(1.0f)
            proc.setPitchSemitones(semitones)
            proc.snapTargetsImmediate()

            val out = mutableListOf<Short>()
            for (c in 0 until 16) {
                proc.queueInput(generateVowelChunk(2048, c * 2048))
                out.addAll(drainProcessor(proc))
            }
            proc.queueEndOfStream()
            out.addAll(drainProcessor(proc))

            val outRatio = (out.size / 2.0) / (16 * 2048)
            assertTrue("Expected ~1.0x output length for ${semitones}st formant pass, got $outRatio", outRatio in 0.88..1.12)
            var sumSq = 0.0
            for (s in out) {
                val v = s / 32768.0
                sumSq += v * v
            }
            val rms = kotlin.math.sqrt(sumSq / out.size.coerceAtLeast(1))
            assertTrue("Expected strong formant-preserved vocal RMS (> 0.16) at ${semitones}st, got $rms", rms > 0.16)
        }

        // 2. Live neutral bypass -> -5st vocoder transition with 384-frame smooth crossfade
        val liveProc = NaturalTimePitchAudioProcessor()
        liveProc.configure(format)
        liveProc.flush()
        liveProc.setPreserveFormants(true)
        liveProc.setTempo(1.0f)
        liveProc.setPitchSemitones(0.0f)

        val liveOut = mutableListOf<Short>()
        for (c in 0 until 24) {
            if (c == 8) {
                liveProc.setPitchSemitones(-5.0f)
            }
            liveProc.queueInput(generateVowelChunk(2048, c * 2048))
            liveOut.addAll(drainProcessor(liveProc))
        }
        liveProc.queueEndOfStream()
        liveOut.addAll(drainProcessor(liveProc))

        val totalFrames = liveOut.size / 2
        assertTrue("Expected full continuous frames across live bypass->vocoder switch, got $totalFrames", totalFrames > 20 * 2048)

        // Ensure no silent dropout or sample jump > 0.55 across consecutive frames in steady audio
        var maxSampleStep = 0
        var zeroRun = 0
        var maxZeroRun = 0
        for (f in 1 until totalFrames - 1024) {
            val prev = liveOut[(f - 1) * 2].toInt()
            val curr = liveOut[f * 2].toInt()
            val step = abs(curr - prev)
            if (step > maxSampleStep) maxSampleStep = step
            if (abs(curr) < 12) {
                zeroRun++
                if (zeroRun > maxZeroRun) maxZeroRun = zeroRun
            } else {
                zeroRun = 0
            }
        }
        assertTrue("Detected dropout run of $maxZeroRun frames during live bypass->vocoder transition", maxZeroRun < 256)
        assertTrue("Detected abrupt click/discontinuity (maxStep=$maxSampleStep) across crossfade", maxSampleStep < 18000)
    }

    @Test
    fun equalizerProcessor_floatModePreservesHeadroomAndSelectiveStages() {
        val sampleRate = 44100
        val frames = 4096
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT)
        val eq = EqualizerAudioProcessor()
        eq.configure(format)
        eq.flush()

        eq.setSettings(
            EqualizerSettings(
                enabled = true,
                bandGainsDb = listOf(12f, 0f, 0f, 0f, 0f),
                bassBoostDb = 0f,
                preampDb = 3f
            )
        )
        eq.snapTargetsImmediate()

        val inBuf = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 60.0 * i / sampleRate) * 0.70).toFloat()
            inBuf.putFloat(s)
            inBuf.putFloat(s)
        }
        inBuf.flip()

        eq.queueInput(inBuf)
        val outBuf = eq.output
        var maxFloat = 0f
        while (outBuf.remaining() >= 4) {
            val v = abs(outBuf.getFloat())
            if (v > maxFloat) maxFloat = v
        }
        assertTrue(
            "Float mode EQ should preserve headroom above 1.0 instead of pre-clipping (maxFloat=$maxFloat)",
            maxFloat > 1.15f && maxFloat <= 4.0f
        )
    }

    @Test
    fun timePitchProcessor_linkedVarispeedAndShortClipEosWorkCleanly() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)

        // 1. Varispeed fast-path: tempo == pitchFactor (1.25x tempo, +3.863st -> pitchFactor 1.25)
        val varispeedProc = NaturalTimePitchAudioProcessor()
        varispeedProc.configure(format)
        varispeedProc.flush()
        varispeedProc.setTempo(1.25f)
        varispeedProc.setPitchFactor(1.25f)
        varispeedProc.snapTargetsImmediate()

        val inFrames = sampleRate // 1.0s
        val inBuf = generateStereoSinePcm16(sampleRate, inFrames, freqHz = 440.0)
        val outVar = mutableListOf<Short>()
        while (inBuf.hasRemaining()) {
            val bytes = minOf(inBuf.remaining(), 2048 * 4)
            val slice = inBuf.slice().order(ByteOrder.nativeOrder())
            slice.limit(bytes)
            inBuf.position(inBuf.position() + bytes)
            varispeedProc.queueInput(slice)
            outVar.addAll(drainProcessor(varispeedProc))
        }
        varispeedProc.queueEndOfStream()
        outVar.addAll(drainProcessor(varispeedProc))

        val varRatio = (outVar.size / 2.0) / inFrames
        assertTrue("Expected ~0.80x duration for 1.25x varispeed, got $varRatio", varRatio in 0.74..0.86)

        // Estimate shifted frequency (~440 * 1.25 = 550 Hz)
        val outFrames = outVar.size / 2
        val start = outFrames / 4
        val end = (outFrames * 3) / 4
        var zc = 0
        for (f in start until end) {
            if (outVar[(f - 1) * 2] <= 0 && outVar[f * 2] > 0) zc++
        }
        val estFreq = zc.toDouble() * sampleRate / (end - start)
        assertTrue("Expected ~550Hz for 1.25x varispeed from 440Hz, got $estFreq", estFreq in 530.0..570.0)

        // 2. Short clip (< 100ms) with live quality mode toggle mid-stream
        val shortProc = NaturalTimePitchAudioProcessor()
        shortProc.configure(format)
        shortProc.flush()
        shortProc.setQualityMode(DspQualityMode.SMOOTH_LOW_END)
        shortProc.setTempo(0.80f)
        shortProc.setPitchSemitones(-3.0f)
        shortProc.snapTargetsImmediate()
        shortProc.queueInput(generateStereoSinePcm16(sampleRate, 2048, freqHz = 330.0))
        shortProc.setQualityMode(DspQualityMode.HIGH_PRECISION)
        shortProc.queueInput(generateStereoSinePcm16(sampleRate, 2048, freqHz = 330.0))
        val outShort = mutableListOf<Short>()
        outShort.addAll(drainProcessor(shortProc))
        shortProc.queueEndOfStream()
        outShort.addAll(drainProcessor(shortProc))

        assertTrue("Short clip must produce audible output without dropping frames", outShort.size / 2 >= 3200)
        assertTrue("Short clip must contain clean non-zero signal", outShort.any { abs(it.toInt()) > 1000 })
    }
}



