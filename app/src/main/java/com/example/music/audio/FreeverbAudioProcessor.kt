package com.example.music.audio

import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Studio-grade 8x8 Fast Walsh-Hadamard FDN Algorithmic Reverb AudioProcessor.
 *
 * Realistic acoustic architecture:
 * - Multi-tap stereo Early Reflection cluster from the pre-delay buffer gives true spatial
 *   depth and room size cues for Room, Plate, Hall, and Cathedral presets.
 * - 3-stage cascaded prime-length Schroeder all-pass input diffusers per channel turn sharp
 *   transients (drums, claps, consonants) into a smooth, dense wash before the main tank.
 * - True RT60-calibrated per-line feedback gains across 8 mutually-prime FDN delay lines so
 *   every delay line decays harmoniously together instead of shorter lines dying out early.
 * - Sample-rate-scaled incommensurate LFO modulation across all 8 tank lines eliminates
 *   metallic ringing and modal flutter while staying transparent on sustained vocals.
 * - Zero-CPU bit-exact bypass when disabled + 135 Hz wet HPF + 8.2 kHz warmth LPF + TPDF dither.
 */
@OptIn(UnstableApi::class)
class FreeverbAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var reverbEnabled: Boolean = false

    @Volatile
    private var preset: ReverbPreset = ReverbPreset.ROOM

    @Volatile
    private var customWetMix: Float = ReverbPreset.ROOM.wetMix

    @Volatile
    private var customDryMix: Float = ReverbPreset.ROOM.dryMix

    @Volatile
    private var customRoomSize: Float = ReverbPreset.ROOM.roomSize

    private var sampleRate = 44100
    private var channels = 2
    private var isFloatEncoding = false
    private var bytesPerFrame = 4

    private var currentWet = 0f
    private var currentDry = 1f
    private var currentRt60Sec = 1.2f
    private var currentDamp1 = 0.22f
    private var currentDamp2 = 0.78f
    private var currentWidth = 0.85f
    private var currentDiffusion = 0.68f
    private var hasDirtyLines = false

    // Pre-delay + multi-tap early reflections buffer
    private var preDelayL = FloatArray(0)
    private var preDelayR = FloatArray(0)
    private var preDelayWriteIdx = 0
    private var preDelayLen = 1
    private var activePreDelaySamples = 352
    private var crossfadePreDelayFrom = 352
    private var crossfadeTotalSamples = 512
    private var crossfadeRemaining = 0

    // Early reflection tap offsets scaled to sampleRate
    private var erTap1 = 220
    private var erTap2 = 410
    private var erTap3 = 690
    private var erTap4 = 980

    // 3-stage cascaded stereo input all-pass diffusers
    private var apL0 = FloatArray(0); private var apL1 = FloatArray(0); private var apL2 = FloatArray(0)
    private var apR0 = FloatArray(0); private var apR1 = FloatArray(0); private var apR2 = FloatArray(0)
    private var apIdxL0 = 0; private var apIdxL1 = 0; private var apIdxL2 = 0
    private var apIdxR0 = 0; private var apIdxR1 = 0; private var apIdxR2 = 0

    // 4 incommensurate LFO phases (indexed into LFO_TABLE_SIZE) shared with offsets across all 8 lines
    private var lfoPhaseA = 0f
    private var lfoPhaseB = LFO_TABLE_SIZE * 0.27f
    private var lfoPhaseC = LFO_TABLE_SIZE * 0.53f
    private var lfoPhaseD = LFO_TABLE_SIZE * 0.79f
    private var lfoIncA = 0.01f
    private var lfoIncB = 0.016f
    private var lfoIncC = 0.013f
    private var lfoIncD = 0.020f
    private var modDepthSamples = 3.6f

    // 135 Hz wet input high-pass filter state
    private var hpCoeff = 0.981f
    private var hpPrevInL = 0f
    private var hpPrevOutL = 0f
    private var hpPrevInR = 0f
    private var hpPrevOutR = 0f

    // 8.2 kHz wet output analog warmth low-pass filter state
    private var wetWarmCoeff = 0.31f
    private var wetWarmStateL = 0f
    private var wetWarmStateR = 0f

    // 8 mutually-prime FDN delay lines + per-line RT60 feedback + 1-pole damping state
    private var fdnLines = Array(8) { FloatArray(0) }
    private var fdnIdx = IntArray(8)
    private var fdnDampStore = FloatArray(8)
    private var fdnFeedbackGains = FloatArray(8) { 0.78f }
    private var lastFeedbackRt60 = -1f

    @Volatile
    private var ditherEnabled = true

    private var scratchShorts = ShortArray(0)
    private var scratchFloats = FloatArray(0)
    private var ditherSeedL: Int = 0x3C6E_F35F
    private var ditherSeedR: Int = 0x9E37_79B9.toInt()

    fun setDitherEnabled(enabled: Boolean) {
        ditherEnabled = enabled
    }

    fun setReverb(enabled: Boolean, preset: ReverbPreset) {
        setReverb(
            enabled = enabled,
            preset = preset,
            wetMix = preset.wetMix,
            dryMix = preset.dryMix,
            roomSize = preset.roomSize
        )
    }

    fun setReverb(
        enabled: Boolean,
        preset: ReverbPreset,
        wetMix: Float,
        dryMix: Float,
        roomSize: Float
    ) {
        this.reverbEnabled = enabled
        this.preset = preset
        this.customWetMix = wetMix.coerceIn(0f, 1f)
        this.customDryMix = dryMix.coerceIn(0f, 1f)
        this.customRoomSize = roomSize.coerceIn(0.05f, 0.98f)
    }

    fun snapTargetsImmediate() {
        val p = preset
        currentWet = if (reverbEnabled) customWetMix * WET_SCALE else 0f
        currentDry = if (reverbEnabled) customDryMix else 1f
        currentRt60Sec = rt60ForRoomSize(customRoomSize)
        updatePerLineFeedbackGains(currentRt60Sec)
        currentDamp1 = p.damping * 0.46f
        currentDamp2 = 1f - currentDamp1
        currentWidth = p.width
        currentDiffusion = diffusionForPreset(p)
        activePreDelaySamples = preDelayForPreset(p)
        crossfadePreDelayFrom = activePreDelaySamples
        crossfadeRemaining = 0
    }

    /**
     * Maps normalized roomSize (0.05..0.98) smoothly to physical RT60 decay time in seconds:
     * Room (~0.44) -> ~0.72s, Plate (~0.64) -> ~1.45s, Hall (~0.76) -> ~2.20s, Cathedral (~0.90) -> ~3.65s.
     */
    private fun rt60ForRoomSize(roomSize: Float): Float {
        val r = roomSize.coerceIn(0.05f, 0.98f)
        return (0.28f + r * r * 4.15f).coerceIn(0.28f, 4.40f)
    }

    private fun diffusionForPreset(p: ReverbPreset): Float = when (p) {
        ReverbPreset.ROOM -> 0.62f
        ReverbPreset.PLATE -> 0.74f
        ReverbPreset.HALL -> 0.68f
        ReverbPreset.CATHEDRAL -> 0.71f
    }

    private fun updatePerLineFeedbackGains(rt60Sec: Float) {
        if (abs(rt60Sec - lastFeedbackRt60) < 0.004f) return
        lastFeedbackRt60 = rt60Sec
        val sr = sampleRate.coerceAtLeast(8000).toDouble()
        val denom = (rt60Sec.coerceAtLeast(0.20f).toDouble()) * sr
        for (i in 0 until 8) {
            val lineLen = fdnLines[i].size
            if (lineLen > 0) {
                // Exact exponential decay: -60 dB = ln(1000) ≈ 6.907755
                val g = exp(-6.907755 * lineLen.toDouble() / denom).toFloat()
                fdnFeedbackGains[i] = g.coerceIn(0.25f, 0.968f)
            } else {
                fdnFeedbackGains[i] = 0.72f
            }
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }

        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        } catch (_: Throwable) {
        }

        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        isFloatEncoding = encoding == C.ENCODING_PCM_FLOAT
        bytesPerFrame = channels * if (isFloatEncoding) 4 else 2

        val scale = sampleRate / 44100.0
        val maxPreDelaySamples = (sampleRate * 0.075f).roundToInt().coerceAtLeast(160)
        preDelayL = FloatArray(maxPreDelaySamples)
        preDelayR = FloatArray(maxPreDelaySamples)
        preDelayLen = maxPreDelaySamples
        crossfadeTotalSamples = (sampleRate * 0.012f).roundToInt().coerceIn(256, 2048)

        erTap1 = (0.0053 * sampleRate).roundToInt().coerceIn(16, maxPreDelaySamples - 4)
        erTap2 = (0.0117 * sampleRate).roundToInt().coerceIn(erTap1 + 4, maxPreDelaySamples - 3)
        erTap3 = (0.0193 * sampleRate).roundToInt().coerceIn(erTap2 + 4, maxPreDelaySamples - 2)
        erTap4 = (0.0289 * sampleRate).roundToInt().coerceIn(erTap3 + 4, maxPreDelaySamples - 1)

        // 3 prime-length stereo all-pass input diffusers (slightly staggered L/R for natural width)
        apL0 = FloatArray((149 * scale).roundToInt().coerceAtLeast(16))
        apL1 = FloatArray((269 * scale).roundToInt().coerceAtLeast(24))
        apL2 = FloatArray((389 * scale).roundToInt().coerceAtLeast(32))
        apR0 = FloatArray((163 * scale).roundToInt().coerceAtLeast(16))
        apR1 = FloatArray((283 * scale).roundToInt().coerceAtLeast(24))
        apR2 = FloatArray((401 * scale).roundToInt().coerceAtLeast(32))

        hpCoeff = exp(-2.0 * PI * 135.0 / sampleRate).toFloat().coerceIn(0.80f, 0.995f)
        wetWarmCoeff = exp(-2.0 * PI * 8200.0 / sampleRate).toFloat().coerceIn(0.05f, 0.92f)
        lfoIncA = ((0.37 * LFO_TABLE_SIZE) / sampleRate.toDouble()).toFloat()
        lfoIncB = ((0.61 * LFO_TABLE_SIZE) / sampleRate.toDouble()).toFloat()
        lfoIncC = ((0.47 * LFO_TABLE_SIZE) / sampleRate.toDouble()).toFloat()
        lfoIncD = ((0.79 * LFO_TABLE_SIZE) / sampleRate.toDouble()).toFloat()
        // Subtle +-0.08ms excursion (approx +-3.6 samples at 44.1 kHz) smooths resonances without pitch wobble
        modDepthSamples = (3.6f * scale.toFloat()).coerceIn(1.5f, 12f)

        for (i in FDN_PRIME_TUNINGS.indices) {
            val len = (FDN_PRIME_TUNINGS[i] * scale).roundToInt().coerceAtLeast(48)
            fdnLines[i] = FloatArray(len)
        }
        lastFeedbackRt60 = -1f

        val initialSamples = 8192 * channels
        if (isFloatEncoding) {
            scratchFloats = FloatArray(initialSamples)
            scratchShorts = ShortArray(0)
        } else {
            scratchShorts = ShortArray(initialSamples)
            scratchFloats = FloatArray(0)
        }

        clearDelayLines()
        snapTargetsImmediate()
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return super.isActive()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val frames = remaining / bytesPerFrame
        if (frames <= 0) return
        val usableBytes = frames * bytesPerFrame

        val enabled = reverbEnabled
        val p = preset

        if (!enabled && currentWet < 0.0002f) {
            currentWet = 0f
            currentDry = 1f
            if (hasDirtyLines) {
                clearDelayLines()
            }
            val outBuffer = replaceOutputBuffer(usableBytes)
            val oldLimit = inputBuffer.limit()
            inputBuffer.limit(inputBuffer.position() + usableBytes)
            outBuffer.put(inputBuffer)
            inputBuffer.limit(oldLimit)
            outBuffer.flip()
            return
        }

        hasDirtyLines = true
        val chCount = channels
        val totalSamples = frames * chCount
        val invShort = 1f / 32768f

        if (isFloatEncoding) {
            ensureFloatScratch(totalSamples)
            inputBuffer.asFloatBuffer().get(scratchFloats, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + usableBytes)
        } else {
            ensureShortScratch(totalSamples)
            inputBuffer.asShortBuffer().get(scratchShorts, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + usableBytes)
        }

        val targetWet = if (enabled) customWetMix * WET_SCALE else 0f
        val targetDry = if (enabled) customDryMix else 1f
        val targetRt60 = rt60ForRoomSize(customRoomSize)
        val targetDamp1 = p.damping * 0.46f
        val targetWidth = p.width
        val targetDiffusion = diffusionForPreset(p)
        val targetPreDelay = preDelayForPreset(p)
        if (targetPreDelay != activePreDelaySamples) {
            if (crossfadeRemaining > 0 && crossfadeTotalSamples > 0) {
                val mix = crossfadeRemaining.toFloat() / crossfadeTotalSamples.toFloat()
                val maxPre = (preDelayLen - erTap4 - 4).coerceAtLeast(1)
                crossfadePreDelayFrom = (activePreDelaySamples * (1f - mix) + crossfadePreDelayFrom * mix)
                    .roundToInt()
                    .coerceIn(1, maxPre)
            } else {
                crossfadePreDelayFrom = activePreDelaySamples
            }
            activePreDelaySamples = targetPreDelay
            crossfadeRemaining = crossfadeTotalSamples
        }

        val outBuffer = replaceOutputBuffer(usableBytes)
        processScratchFrames(
            frames = frames,
            chCount = chCount,
            invShort = invShort,
            targetWet = targetWet,
            targetDry = targetDry,
            targetRt60 = targetRt60,
            targetDamp1 = targetDamp1,
            targetWidth = targetWidth,
            targetDiffusion = targetDiffusion,
            preDelaySamples = activePreDelaySamples,
            isTailDrain = false
        )

        if (isFloatEncoding) {
            outBuffer.asFloatBuffer().put(scratchFloats, 0, totalSamples)
        } else {
            outBuffer.asShortBuffer().put(scratchShorts, 0, totalSamples)
        }
        outBuffer.position(0)
        outBuffer.limit(usableBytes)
    }

    override fun onQueueEndOfStream() {
        if (!reverbEnabled || !hasDirtyLines || currentWet < 0.001f) return
        val chCount = channels
        val tailSeconds = (0.75f + rt60ForRoomSize(customRoomSize) * 0.80f).coerceIn(0.8f, 3.5f)
        val tailFrames = min((sampleRate * 3.5f).roundToInt(), (sampleRate * tailSeconds).roundToInt()).coerceAtLeast(256)
        val totalSamples = tailFrames * chCount
        val usableBytes = tailFrames * bytesPerFrame

        if (isFloatEncoding) {
            ensureFloatScratch(totalSamples)
            scratchFloats.fill(0f, 0, totalSamples)
        } else {
            ensureShortScratch(totalSamples)
            scratchShorts.fill(0, 0, totalSamples)
        }

        val p = preset
        val targetRt60 = rt60ForRoomSize(customRoomSize)
        val targetDamp1 = p.damping * 0.46f

        val outBuffer = replaceOutputBuffer(usableBytes)
        processScratchFrames(
            frames = tailFrames,
            chCount = chCount,
            invShort = 1f / 32768f,
            targetWet = 0f,
            targetDry = 0f,
            targetRt60 = targetRt60,
            targetDamp1 = targetDamp1,
            targetWidth = p.width,
            targetDiffusion = diffusionForPreset(p),
            preDelaySamples = activePreDelaySamples,
            isTailDrain = true
        )

        if (isFloatEncoding) {
            outBuffer.asFloatBuffer().put(scratchFloats, 0, totalSamples)
        } else {
            outBuffer.asShortBuffer().put(scratchShorts, 0, totalSamples)
        }
        outBuffer.position(0)
        outBuffer.limit(usableBytes)
        clearDelayLines()
    }

    private fun preDelayForPreset(p: ReverbPreset): Int {
        val ms = when (p) {
            ReverbPreset.ROOM -> 0.008f
            ReverbPreset.PLATE -> 0.004f
            ReverbPreset.HALL -> 0.022f
            ReverbPreset.CATHEDRAL -> 0.036f
        }
        val maxPre = (preDelayLen - erTap4 - 4).coerceAtLeast(1)
        return (sampleRate * ms).roundToInt().coerceIn(1, maxPre)
    }

    private fun processScratchFrames(
        frames: Int,
        chCount: Int,
        invShort: Float,
        targetWet: Float,
        targetDry: Float,
        targetRt60: Float,
        targetDamp1: Float,
        targetWidth: Float,
        targetDiffusion: Float,
        preDelaySamples: Int,
        isTailDrain: Boolean
    ) {
        val d0 = fdnLines[0]; val d1Buf = fdnLines[1]; val d2Buf = fdnLines[2]; val d3Buf = fdnLines[3]
        val d4 = fdnLines[4]; val d5 = fdnLines[5]; val d6 = fdnLines[6]; val d7 = fdnLines[7]

        val len0 = d0.size; val len1 = d1Buf.size; val len2 = d2Buf.size; val len3 = d3Buf.size
        val len4 = d4.size; val len5 = d5.size; val len6 = d6.size; val len7 = d7.size

        var i0 = fdnIdx[0]; var i1 = fdnIdx[1]; var i2 = fdnIdx[2]; var i3 = fdnIdx[3]
        var i4 = fdnIdx[4]; var i5 = fdnIdx[5]; var i6 = fdnIdx[6]; var i7 = fdnIdx[7]

        var ds0 = fdnDampStore[0]; var ds1 = fdnDampStore[1]; var ds2 = fdnDampStore[2]; var ds3 = fdnDampStore[3]
        var ds4 = fdnDampStore[4]; var ds5 = fdnDampStore[5]; var ds6 = fdnDampStore[6]; var ds7 = fdnDampStore[7]

        val pdL = preDelayL
        val pdR = preDelayR
        val pdCap = minOf(preDelayLen, pdL.size, pdR.size)
        if (pdCap < 16 || len0 == 0 || apL0.isEmpty()) return
        var pdWrite = preDelayWriteIdx.coerceIn(0, pdCap - 1)
        val maxPrimary = (pdCap - 2).coerceAtLeast(1)
        val safePreDelay = preDelaySamples.coerceIn(1, maxPrimary)
        val oldPreDelay = crossfadePreDelayFrom.coerceIn(1, maxPrimary)
        val t1 = erTap1.coerceIn(1, pdCap - 1)
        val t2 = erTap2.coerceIn(1, pdCap - 1)
        val t3 = erTap3.coerceIn(1, pdCap - 1)
        val t4 = erTap4.coerceIn(1, pdCap - 1)
        var cfRem = crossfadeRemaining

        val al0 = apL0; val al1 = apL1; val al2 = apL2
        val ar0 = apR0; val ar1 = apR1; val ar2 = apR2
        val alLen0 = al0.size; val alLen1 = al1.size; val alLen2 = al2.size
        val arLen0 = ar0.size; val arLen1 = ar1.size; val arLen2 = ar2.size
        var iaL0 = apIdxL0; var iaL1 = apIdxL1; var iaL2 = apIdxL2
        var iaR0 = apIdxR0; var iaR1 = apIdxR1; var iaR2 = apIdxR2

        val hpR = hpCoeff
        var hpInL = hpPrevInL
        var hpOutL = hpPrevOutL
        var hpInR = hpPrevInR
        var hpOutR = hpPrevOutR

        val warmA = wetWarmCoeff
        val warmB = 1f - warmA
        var warmL = wetWarmStateL
        var warmR = wetWarmStateR

        var wet = currentWet
        var dry = currentDry
        var rt60 = currentRt60Sec
        var dp1 = currentDamp1
        var dp2 = currentDamp2
        var width = currentWidth
        var diff = currentDiffusion

        val fadeStart = (frames * 0.65f).toInt()
        val fadeSpan = max(1, frames - fadeStart)
        val floats = scratchFloats
        val shorts = scratchShorts
        val useFloat = isFloatEncoding
        val applyDither = ditherEnabled
        var seedL = ditherSeedL
        var seedR = ditherSeedR
        val cfTotalF = crossfadeTotalSamples.coerceAtLeast(1).toFloat()
        var lfoA = lfoPhaseA
        var lfoB = lfoPhaseB
        var lfoC = lfoPhaseC
        var lfoD = lfoPhaseD
        val stepA = lfoIncA
        val stepB = lfoIncB
        val stepC = lfoIncC
        val stepD = lfoIncD
        val depth = modDepthSamples
        val fbArr = fdnFeedbackGains

        var sIdx = 0
        for (f in 0 until frames) {
            if (!isTailDrain) {
                wet += (targetWet - wet) * 0.004f
                dry += (targetDry - dry) * 0.004f
            }
            if ((f and 31) == 0) {
                rt60 += (targetRt60 - rt60) * 0.14f
                updatePerLineFeedbackGains(rt60)
            }
            dp1 += (targetDamp1 - dp1) * 0.005f
            dp2 = 1f - dp1
            width += (targetWidth - width) * 0.005f
            diff += (targetDiffusion - diff) * 0.005f
            val wet1 = (1f + width) * 0.5f
            val wet2 = (1f - width) * 0.5f

            val dryL: Float
            val dryR: Float
            if (isTailDrain) {
                dryL = 0f
                dryR = 0f
            } else if (chCount == 1) {
                val m = if (useFloat) floats[f] else shorts[f] * invShort
                dryL = m
                dryR = m
            } else {
                if (useFloat) {
                    dryL = floats[sIdx]
                    dryR = floats[sIdx + 1]
                } else {
                    dryL = shorts[sIdx] * invShort
                    dryR = shorts[sIdx + 1] * invShort
                }
            }

            // Pre-delay + 4-tap asymmetric stereo early reflection cluster
            var pdRead = pdWrite - safePreDelay
            if (pdRead < 0) pdRead += pdCap
            var pdInL = pdL[pdRead]
            var pdInR = pdR[pdRead]
            if (cfRem > 0) {
                var oRead = pdWrite - oldPreDelay; if (oRead < 0) oRead += pdCap
                val mix = cfRem / cfTotalF
                pdInL = pdInL * (1f - mix) + pdL[oRead] * mix
                pdInR = pdInR * (1f - mix) + pdR[oRead] * mix
                cfRem--
            }
            var r1 = pdWrite - t1; if (r1 < 0) r1 += pdCap
            var r2 = pdWrite - t2; if (r2 < 0) r2 += pdCap
            var r3 = pdWrite - t3; if (r3 < 0) r3 += pdCap
            var r4 = pdWrite - t4; if (r4 < 0) r4 += pdCap
            val earlyRefL = pdL[r1] * 0.30f - pdR[r2] * 0.22f + pdL[r3] * 0.16f - pdR[r4] * 0.11f
            val earlyRefR = pdR[r1] * 0.28f + pdL[r2] * 0.23f - pdR[r3] * 0.15f + pdL[r4] * 0.12f

            pdL[pdWrite] = dryL
            pdR[pdWrite] = dryR
            pdWrite++
            if (pdWrite >= pdCap) pdWrite = 0

            // 135 Hz wet input high-pass keeps kick drums clean & punchy
            val hpInSampleL = pdInL + earlyRefL * 0.35f
            val hpL = hpInSampleL - hpInL + hpR * hpOutL
            hpInL = hpInSampleL
            hpOutL = hpL

            val hpInSampleR = pdInR + earlyRefR * 0.35f
            val hpRight = hpInSampleR - hpInR + hpR * hpOutR
            hpInR = hpInSampleR
            hpOutR = hpRight

            // 3-stage cascaded Schroeder all-pass input diffusers create smooth, grain-free echo density
            var xL = hpL
            var bufL = al0[iaL0]
            var yL = -xL * diff + bufL
            al0[iaL0] = xL + bufL * diff + DENORMAL_GUARD
            if (++iaL0 >= alLen0) iaL0 = 0
            xL = yL

            bufL = al1[iaL1]
            yL = -xL * diff + bufL
            al1[iaL1] = xL + bufL * diff + DENORMAL_GUARD
            if (++iaL1 >= alLen1) iaL1 = 0
            xL = yL

            bufL = al2[iaL2]
            yL = -xL * diff + bufL
            al2[iaL2] = xL + bufL * diff + DENORMAL_GUARD
            if (++iaL2 >= alLen2) iaL2 = 0
            val diffL = yL

            var xR = hpRight
            var bufR = ar0[iaR0]
            var yR = -xR * diff + bufR
            ar0[iaR0] = xR + bufR * diff + DENORMAL_GUARD
            if (++iaR0 >= arLen0) iaR0 = 0
            xR = yR

            bufR = ar1[iaR1]
            yR = -xR * diff + bufR
            ar1[iaR1] = xR + bufR * diff + DENORMAL_GUARD
            if (++iaR1 >= arLen1) iaR1 = 0
            xR = yR

            bufR = ar2[iaR2]
            yR = -xR * diff + bufR
            ar2[iaR2] = xR + bufR * diff + DENORMAL_GUARD
            if (++iaR2 >= arLen2) iaR2 = 0
            val diffR = yR

            // 4 incommensurate LFO modulators applied across all 8 lines (0..depth*2 samples)
            lfoA += stepA; if (lfoA >= LFO_TABLE_SIZE_F) lfoA -= LFO_TABLE_SIZE_F
            lfoB += stepB; if (lfoB >= LFO_TABLE_SIZE_F) lfoB -= LFO_TABLE_SIZE_F
            lfoC += stepC; if (lfoC >= LFO_TABLE_SIZE_F) lfoC -= LFO_TABLE_SIZE_F
            lfoD += stepD; if (lfoD >= LFO_TABLE_SIZE_F) lfoD -= LFO_TABLE_SIZE_F

            val idxA = lfoA.toInt()
            val idxB = lfoB.toInt()
            val idxC = lfoC.toInt()
            val idxD = lfoD.toInt()
            val sA = (LFO_SIN_TABLE[idxA] + (lfoA - idxA) * (LFO_SIN_TABLE[idxA + 1] - LFO_SIN_TABLE[idxA])) * depth
            val sB = (LFO_SIN_TABLE[idxB] + (lfoB - idxB) * (LFO_SIN_TABLE[idxB + 1] - LFO_SIN_TABLE[idxB])) * depth
            val sC = (LFO_SIN_TABLE[idxC] + (lfoC - idxC) * (LFO_SIN_TABLE[idxC + 1] - LFO_SIN_TABLE[idxC])) * depth
            val sD = (LFO_SIN_TABLE[idxD] + (lfoD - idxD) * (LFO_SIN_TABLE[idxD + 1] - LFO_SIN_TABLE[idxD])) * depth

            val baseOff = depth * 1.05f
            val mod0 = baseOff + sA; val mod1 = baseOff + sB; val mod2 = baseOff + sC; val mod3 = baseOff + sD
            val mod4 = baseOff - sA; val mod5 = baseOff - sB; val mod6 = baseOff - sC; val mod7 = baseOff - sD

            val mi0 = mod0.toInt(); val mf0 = mod0 - mi0
            var aIdx0 = i0 - mi0; if (aIdx0 < 0) aIdx0 += len0
            var bIdx0 = aIdx0 - 1; if (bIdx0 < 0) bIdx0 += len0
            val tap0 = d0[aIdx0] + mf0 * (d0[bIdx0] - d0[aIdx0])

            val mi1 = mod1.toInt(); val mf1 = mod1 - mi1
            var aIdx1 = i1 - mi1; if (aIdx1 < 0) aIdx1 += len1
            var bIdx1 = aIdx1 - 1; if (bIdx1 < 0) bIdx1 += len1
            val tap1 = d1Buf[aIdx1] + mf1 * (d1Buf[bIdx1] - d1Buf[aIdx1])

            val mi2 = mod2.toInt(); val mf2 = mod2 - mi2
            var aIdx2 = i2 - mi2; if (aIdx2 < 0) aIdx2 += len2
            var bIdx2 = aIdx2 - 1; if (bIdx2 < 0) bIdx2 += len2
            val tap2 = d2Buf[aIdx2] + mf2 * (d2Buf[bIdx2] - d2Buf[aIdx2])

            val mi3 = mod3.toInt(); val mf3 = mod3 - mi3
            var aIdx3 = i3 - mi3; if (aIdx3 < 0) aIdx3 += len3
            var bIdx3 = aIdx3 - 1; if (bIdx3 < 0) bIdx3 += len3
            val tap3 = d3Buf[aIdx3] + mf3 * (d3Buf[bIdx3] - d3Buf[aIdx3])

            val mi4 = mod4.toInt(); val mf4 = mod4 - mi4
            var aIdx4 = i4 - mi4; if (aIdx4 < 0) aIdx4 += len4
            var bIdx4 = aIdx4 - 1; if (bIdx4 < 0) bIdx4 += len4
            val tap4 = d4[aIdx4] + mf4 * (d4[bIdx4] - d4[aIdx4])

            val mi5 = mod5.toInt(); val mf5 = mod5 - mi5
            var aIdx5 = i5 - mi5; if (aIdx5 < 0) aIdx5 += len5
            var bIdx5 = aIdx5 - 1; if (bIdx5 < 0) bIdx5 += len5
            val tap5 = d5[aIdx5] + mf5 * (d5[bIdx5] - d5[aIdx5])

            val mi6 = mod6.toInt(); val mf6 = mod6 - mi6
            var aIdx6 = i6 - mi6; if (aIdx6 < 0) aIdx6 += len6
            var bIdx6 = aIdx6 - 1; if (bIdx6 < 0) bIdx6 += len6
            val tap6 = d6[aIdx6] + mf6 * (d6[bIdx6] - d6[aIdx6])

            val mi7 = mod7.toInt(); val mf7 = mod7 - mi7
            var aIdx7 = i7 - mi7; if (aIdx7 < 0) aIdx7 += len7
            var bIdx7 = aIdx7 - 1; if (bIdx7 < 0) bIdx7 += len7
            val tap7 = d7[aIdx7] + mf7 * (d7[bIdx7] - d7[aIdx7])

            // 1-pole HF damping inside each FDN branch
            ds0 = tap0 * dp2 + ds0 * dp1
            ds1 = tap1 * dp2 + ds1 * dp1
            ds2 = tap2 * dp2 + ds2 * dp1
            ds3 = tap3 * dp2 + ds3 * dp1
            ds4 = tap4 * dp2 + ds4 * dp1
            ds5 = tap5 * dp2 + ds5 * dp1
            ds6 = tap6 * dp2 + ds6 * dp1
            ds7 = tap7 * dp2 + ds7 * dp1

            // Orthogonal Fast Walsh-Hadamard 8x8 butterfly
            val a0 = ds0 + ds1; val a1 = ds0 - ds1
            val a2 = ds2 + ds3; val a3 = ds2 - ds3
            val a4 = ds4 + ds5; val a5 = ds4 - ds5
            val a6 = ds6 + ds7; val a7 = ds6 - ds7

            val b0 = a0 + a2; val b1 = a1 + a3; val b2 = a0 - a2; val b3 = a1 - a3
            val b4 = a4 + a6; val b5 = a5 + a7; val b6 = a4 - a6; val b7 = a5 - a7

            val h0 = (b0 + b4) * HADAMARD_NORM; val h1 = (b1 + b5) * HADAMARD_NORM
            val h2 = (b2 + b6) * HADAMARD_NORM; val h3 = (b3 + b7) * HADAMARD_NORM
            val h4 = (b0 - b4) * HADAMARD_NORM; val h5 = (b1 - b5) * HADAMARD_NORM
            val h6 = (b2 - b6) * HADAMARD_NORM; val h7 = (b3 - b7) * HADAMARD_NORM

            val inL = diffL * 0.66f
            val inR = diffR * 0.66f
            val mid = (inL + inR) * 0.5f
            val side = (inL - inR) * 0.5f

            d0[i0] = h0 * fbArr[0] + inL * 0.52f + DENORMAL_GUARD
            d1Buf[i1] = h1 * fbArr[1] - inR * 0.52f + DENORMAL_GUARD
            d2Buf[i2] = h2 * fbArr[2] + (inL * 0.65f + inR * 0.35f) * 0.52f + DENORMAL_GUARD
            d3Buf[i3] = h3 * fbArr[3] - (inR * 0.65f + inL * 0.35f) * 0.52f + DENORMAL_GUARD
            d4[i4] = h4 * fbArr[4] + mid * 0.52f + DENORMAL_GUARD
            d5[i5] = h5 * fbArr[5] - (inL * 0.80f - inR * 0.20f) * 0.48f + DENORMAL_GUARD
            d6[i6] = h6 * fbArr[6] + (inR * 0.80f + inL * 0.20f) * 0.48f + DENORMAL_GUARD
            d7[i7] = h7 * fbArr[7] + side * 0.48f + DENORMAL_GUARD

            if (++i0 >= len0) i0 = 0
            if (++i1 >= len1) i1 = 0
            if (++i2 >= len2) i2 = 0
            if (++i3 >= len3) i3 = 0
            if (++i4 >= len4) i4 = 0
            if (++i5 >= len5) i5 = 0
            if (++i6 >= len6) i6 = 0
            if (++i7 >= len7) i7 = 0

            // Decorrelated stereo tank output blended smoothly with real early reflection taps
            val tankL = (ds0 - ds1 + ds2 - ds3 + ds4 - ds5 + ds6 - ds7) * 0.36f
            val tankR = (ds0 + ds1 - ds2 - ds3 + ds4 + ds5 - ds6 - ds7) * 0.36f

            warmL = warmL * warmA + (tankL + earlyRefL * 0.42f) * warmB
            warmR = warmR * warmA + (tankR + earlyRefR * 0.42f) * warmB

            val tailGain = if (isTailDrain && f >= fadeStart) {
                1f - (f - fadeStart).toFloat() / fadeSpan
            } else 1f

            if (chCount == 1) {
                val monoWet = (warmL + warmR) * 0.5f
                val outSample = (dryL * dry + monoWet * wet) * tailGain
                if (useFloat) {
                    floats[f] = softProtect(outSample)
                } else if (applyDither) {
                    seedL = seedL xor (seedL shl 13)
                    seedL = seedL xor (seedL ushr 17)
                    seedL = seedL xor (seedL shl 5)
                    val tpdf = ((seedL and 0xFFFF) - ((seedL ushr 16) and 0xFFFF)) * (1f / 65536f)
                    shorts[f] = (softProtect(outSample) * 32767f + tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
                } else {
                    shorts[f] = (softProtect(outSample) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                }
            } else {
                val rawL = (dryL * dry + (warmL * wet1 + warmR * wet2) * wet) * tailGain
                val rawR = (dryR * dry + (warmR * wet1 + warmL * wet2) * wet) * tailGain

                if (useFloat) {
                    floats[sIdx] = softProtect(rawL)
                    floats[sIdx + 1] = softProtect(rawR)
                    if (isTailDrain && chCount > 2) {
                        for (extra in 2 until chCount) floats[sIdx + extra] = 0f
                    }
                } else if (applyDither) {
                    val finalL = softProtect(rawL)
                    val finalR = softProtect(rawR)
                    seedL = seedL xor (seedL shl 13)
                    seedL = seedL xor (seedL ushr 17)
                    seedL = seedL xor (seedL shl 5)
                    val tpdfL = ((seedL and 0xFFFF) - ((seedL ushr 16) and 0xFFFF)) * (1f / 65536f)

                    seedR = seedR xor (seedR shl 13)
                    seedR = seedR xor (seedR ushr 17)
                    seedR = seedR xor (seedR shl 5)
                    val tpdfR = ((seedR and 0xFFFF) - ((seedR ushr 16) and 0xFFFF)) * (1f / 65536f)

                    shorts[sIdx] = (finalL * 32767f + tpdfL).roundToInt().coerceIn(-32768, 32767).toShort()
                    shorts[sIdx + 1] = (finalR * 32767f + tpdfR).roundToInt().coerceIn(-32768, 32767).toShort()
                    if (isTailDrain && chCount > 2) {
                        for (extra in 2 until chCount) shorts[sIdx + extra] = 0
                    }
                } else {
                    shorts[sIdx] = (softProtect(rawL) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                    shorts[sIdx + 1] = (softProtect(rawR) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                    if (isTailDrain && chCount > 2) {
                        for (extra in 2 until chCount) shorts[sIdx + extra] = 0
                    }
                }
                sIdx += chCount
            }
        }

        fdnIdx[0] = i0; fdnIdx[1] = i1; fdnIdx[2] = i2; fdnIdx[3] = i3
        fdnIdx[4] = i4; fdnIdx[5] = i5; fdnIdx[6] = i6; fdnIdx[7] = i7

        fdnDampStore[0] = ds0; fdnDampStore[1] = ds1; fdnDampStore[2] = ds2; fdnDampStore[3] = ds3
        fdnDampStore[4] = ds4; fdnDampStore[5] = ds5; fdnDampStore[6] = ds6; fdnDampStore[7] = ds7

        apIdxL0 = iaL0; apIdxL1 = iaL1; apIdxL2 = iaL2
        apIdxR0 = iaR0; apIdxR1 = iaR1; apIdxR2 = iaR2

        preDelayWriteIdx = pdWrite
        crossfadeRemaining = cfRem
        lfoPhaseA = lfoA
        lfoPhaseB = lfoB
        lfoPhaseC = lfoC
        lfoPhaseD = lfoD
        hpPrevInL = hpInL
        hpPrevOutL = hpOutL
        hpPrevInR = hpInR
        hpPrevOutR = hpOutR
        wetWarmStateL = warmL
        wetWarmStateR = warmR
        ditherSeedL = seedL
        ditherSeedR = seedR
        currentWet = wet
        currentDry = dry
        currentRt60Sec = rt60
        currentDamp1 = dp1
        currentDamp2 = dp2
        currentWidth = width
        currentDiffusion = diff
    }

    override fun onFlush() {
        clearDelayLines()
        snapTargetsImmediate()
    }

    override fun onReset() {
        for (i in fdnLines.indices) {
            fdnLines[i] = FloatArray(0)
        }
        preDelayL = FloatArray(0)
        preDelayR = FloatArray(0)
        preDelayLen = 1
        apL0 = FloatArray(0); apL1 = FloatArray(0); apL2 = FloatArray(0)
        apR0 = FloatArray(0); apR1 = FloatArray(0); apR2 = FloatArray(0)
        scratchShorts = ShortArray(0)
        scratchFloats = FloatArray(0)
        clearDelayLines()
    }

    private fun clearDelayLines() {
        preDelayL.fill(0f)
        preDelayR.fill(0f)
        preDelayWriteIdx = 0
        crossfadeRemaining = 0
        apL0.fill(0f); apL1.fill(0f); apL2.fill(0f)
        apR0.fill(0f); apR1.fill(0f); apR2.fill(0f)
        apIdxL0 = 0; apIdxL1 = 0; apIdxL2 = 0
        apIdxR0 = 0; apIdxR1 = 0; apIdxR2 = 0
        hpPrevInL = 0f
        hpPrevOutL = 0f
        hpPrevInR = 0f
        hpPrevOutR = 0f
        wetWarmStateL = 0f
        wetWarmStateR = 0f
        for (i in fdnLines.indices) {
            fdnLines[i].fill(0f)
            fdnIdx[i] = 0
            fdnDampStore[i] = 0f
        }
        hasDirtyLines = false
    }

    private fun softProtect(x: Float): Float {
        if (abs(x) <= 0.96f) return x
        return when {
            x > 0.96f -> 0.96f + 0.04f * ((x - 0.96f) / (1f + abs(x - 0.96f)))
            else -> -0.96f - 0.04f * ((-x - 0.96f) / (1f + abs(-x - 0.96f)))
        }.coerceIn(-1f, 1f)
    }

    private fun ensureShortScratch(requiredSamples: Int) {
        if (requiredSamples <= scratchShorts.size) return
        scratchShorts = ShortArray(max(requiredSamples, scratchShorts.size * 2))
    }

    private fun ensureFloatScratch(requiredSamples: Int) {
        if (requiredSamples <= scratchFloats.size) return
        scratchFloats = FloatArray(max(requiredSamples, scratchFloats.size * 2))
    }

    companion object {
        private const val LFO_TABLE_SIZE = 1024
        private const val LFO_TABLE_SIZE_F = 1024f
        private const val HADAMARD_NORM = 0.35355338f // 1 / sqrt(8)
        private const val DENORMAL_GUARD = 1e-18f
        private const val WET_SCALE = 1.25f
        private val FDN_PRIME_TUNINGS = intArrayOf(907, 1091, 1303, 1559, 1847, 2179, 2557, 2971)
        private val LFO_SIN_TABLE = FloatArray(LFO_TABLE_SIZE + 1) { i ->
            sin(2.0 * PI * (i and (LFO_TABLE_SIZE - 1)) / LFO_TABLE_SIZE.toDouble()).toFloat()
        }
    }
}
