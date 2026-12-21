package com.example.audio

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
 * Studio 8x8 Fast Walsh-Hadamard FDN Reverb AudioProcessor.
 *
 * Upgrades over Schroeder parallel comb-allpass:
 * - Orthogonal 8x8 Walsh-Hadamard Feedback Delay Network (FDN) across 8 mutually-prime
 *   delay lines with exponential echo density buildup and zero metallic ringing.
 * - Dual-rate incommensurate LFO delay modulation (0.43 Hz & 0.71 Hz) with linear interpolation
 *   on 4 FDN channels to eliminate modal flutter on sustained vocals and synths.
 * - Fix for rapid preset switching: pre-delay crossfade updates cleanly even mid-transition.
 * - Unity-calibrated gain staging so high wet mixes & deep bass never duck or pump the dry signal.
 * - Zero-CPU bit-exact bypass when disabled + 155 Hz wet HPF + 7.8 kHz warmth LPF + TPDF dither.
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
    private var currentFeedback = 0.74f
    private var currentDamp1 = 0.25f
    private var currentDamp2 = 0.75f
    private var currentWidth = 0.85f
    private var hasDirtyLines = false

    private var preDelayL = FloatArray(0)
    private var preDelayR = FloatArray(0)
    private var preDelayWriteIdx = 0
    private var preDelayLen = 1
    private var activePreDelaySamples = 308
    private var crossfadePreDelayFrom = 308
    private var crossfadeTotalSamples = 512
    private var crossfadeRemaining = 0

    // 4 incommensurate LFO phases (indexed into LFO_TABLE_SIZE) to smooth FDN modal resonances
    private var lfoPhaseA = 0f
    private var lfoPhaseB = LFO_TABLE_SIZE * 0.27f
    private var lfoPhaseC = LFO_TABLE_SIZE * 0.53f
    private var lfoPhaseD = LFO_TABLE_SIZE * 0.79f
    private var lfoIncA = 0.01f
    private var lfoIncB = 0.016f
    private var lfoIncC = 0.013f
    private var lfoIncD = 0.020f

    // 155 Hz wet input high-pass filter state
    private var hpCoeff = 0.978f
    private var hpPrevInL = 0f
    private var hpPrevOutL = 0f
    private var hpPrevInR = 0f
    private var hpPrevOutR = 0f

    // 7.8 kHz wet output analog warmth low-pass filter state
    private var wetWarmCoeff = 0.6f
    private var wetWarmStateL = 0f
    private var wetWarmStateR = 0f

    // 8 mutually-prime FDN delay lines + 1-pole damping state
    private var fdnLines = Array(8) { FloatArray(0) }
    private var fdnIdx = IntArray(8)
    private var fdnDampStore = FloatArray(8)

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
        currentFeedback = 0.56f + customRoomSize * 0.37f
        currentDamp1 = p.damping * 0.52f
        currentDamp2 = 1f - currentDamp1
        currentWidth = p.width
        activePreDelaySamples = preDelayForPreset(p)
        crossfadePreDelayFrom = activePreDelaySamples
        crossfadeRemaining = 0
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
        val maxPreDelaySamples = (sampleRate * 0.050f).roundToInt().coerceAtLeast(112)
        preDelayL = FloatArray(maxPreDelaySamples)
        preDelayR = FloatArray(maxPreDelaySamples)
        preDelayLen = maxPreDelaySamples
        crossfadeTotalSamples = (sampleRate * 0.011f).roundToInt().coerceIn(256, 2048)

        hpCoeff = exp(-2.0 * PI * 155.0 / sampleRate).toFloat().coerceIn(0.80f, 0.995f)
        wetWarmCoeff = exp(-2.0 * PI * 7800.0 / sampleRate).toFloat().coerceIn(0.05f, 0.92f)
        lfoIncA = ((0.43 * LFO_TABLE_SIZE) / sampleRate.toDouble()).toFloat()
        lfoIncB = ((0.71 * LFO_TABLE_SIZE) / sampleRate.toDouble()).toFloat()
        lfoIncC = ((0.57 * LFO_TABLE_SIZE) / sampleRate.toDouble()).toFloat()
        lfoIncD = ((0.89 * LFO_TABLE_SIZE) / sampleRate.toDouble()).toFloat()

        for (i in FDN_PRIME_TUNINGS.indices) {
            val len = (FDN_PRIME_TUNINGS[i] * scale).roundToInt().coerceAtLeast(32)
            fdnLines[i] = FloatArray(len)
        }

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
        val targetFeedback = 0.56f + customRoomSize * 0.37f
        val targetDamp1 = p.damping * 0.52f
        val targetWidth = p.width
        val targetPreDelay = preDelayForPreset(p)
        if (targetPreDelay != activePreDelaySamples) {
            if (crossfadeRemaining > 0 && crossfadeTotalSamples > 0) {
                val mix = crossfadeRemaining.toFloat() / crossfadeTotalSamples.toFloat()
                val maxPre = ((preDelayLen * 3) / 5).coerceAtLeast(1)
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
            targetFeedback = targetFeedback,
            targetDamp1 = targetDamp1,
            targetWidth = targetWidth,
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
        val tailFrames = min(sampleRate, (sampleRate * 0.65f).roundToInt()).coerceAtLeast(256)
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
        val targetFeedback = 0.56f + customRoomSize * 0.37f
        val targetDamp1 = p.damping * 0.52f

        val outBuffer = replaceOutputBuffer(usableBytes)
        processScratchFrames(
            frames = tailFrames,
            chCount = chCount,
            invShort = 1f / 32768f,
            targetWet = 0f,
            targetDry = 0f,
            targetFeedback = targetFeedback,
            targetDamp1 = targetDamp1,
            targetWidth = p.width,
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
            ReverbPreset.ROOM -> 0.007f
            ReverbPreset.PLATE -> 0.012f
            ReverbPreset.HALL -> 0.017f
            ReverbPreset.CATHEDRAL -> 0.023f
        }
        val maxPre = ((preDelayLen * 3) / 5).coerceAtLeast(1)
        return (sampleRate * ms).roundToInt().coerceIn(1, maxPre)
    }

    private fun processScratchFrames(
        frames: Int,
        chCount: Int,
        invShort: Float,
        targetWet: Float,
        targetDry: Float,
        targetFeedback: Float,
        targetDamp1: Float,
        targetWidth: Float,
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
        if (pdCap < 4 || len0 == 0) return
        var pdWrite = preDelayWriteIdx.coerceIn(0, pdCap - 1)
        val maxIdx = pdCap - 1
        val maxPrimary = (maxIdx - 1).coerceAtLeast(1)
        val safePreDelay = preDelaySamples.coerceIn(1, maxPrimary)
        val earlySamples = ((safePreDelay * 13) / 8).coerceIn((safePreDelay + 1).coerceAtMost(maxIdx), maxIdx)
        val oldPreDelay = crossfadePreDelayFrom.coerceIn(1, maxPrimary)
        val oldEarly = ((oldPreDelay * 13) / 8).coerceIn((oldPreDelay + 1).coerceAtMost(maxIdx), maxIdx)
        var cfRem = crossfadeRemaining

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
        var fb = currentFeedback
        var dp1 = currentDamp1
        var dp2 = currentDamp2
        var width = currentWidth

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

        var sIdx = 0
        for (f in 0 until frames) {
            if (!isTailDrain) {
                wet += (targetWet - wet) * 0.004f
                dry += (targetDry - dry) * 0.004f
            }
            fb += (targetFeedback - fb) * 0.005f
            dp1 += (targetDamp1 - dp1) * 0.005f
            dp2 = 1f - dp1
            width += (targetWidth - width) * 0.005f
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

            // Pre-delay + early reflection tap with smooth crossfade on preset switch
            var pdRead1 = pdWrite - safePreDelay
            if (pdRead1 < 0) pdRead1 += pdCap
            var pdRead2 = pdWrite - earlySamples
            if (pdRead2 < 0) pdRead2 += pdCap
            var erL = pdL[pdRead1] * 0.76f + pdR[pdRead2] * 0.24f
            var erR = pdR[pdRead1] * 0.76f + pdL[pdRead2] * 0.24f
            if (cfRem > 0) {
                var o1 = pdWrite - oldPreDelay; if (o1 < 0) o1 += pdCap
                var o2 = pdWrite - oldEarly; if (o2 < 0) o2 += pdCap
                val oldErL = pdL[o1] * 0.76f + pdR[o2] * 0.24f
                val oldErR = pdR[o1] * 0.76f + pdL[o2] * 0.24f
                val mix = cfRem / cfTotalF
                erL = erL * (1f - mix) + oldErL * mix
                erR = erR * (1f - mix) + oldErR * mix
                cfRem--
            }
            pdL[pdWrite] = dryL
            pdR[pdWrite] = dryR
            pdWrite++
            if (pdWrite >= pdCap) pdWrite = 0

            // 155 Hz wet input high-pass keeps kick drums clean & punchy
            val hpL = erL - hpInL + hpR * hpOutL
            hpInL = erL
            hpOutL = hpL
            val hpRight = erR - hpInR + hpR * hpOutR
            hpInR = erR
            hpOutR = hpRight

            // 4 incommensurate LFO read modulators via precomputed LUT for zero metallic ringing & low CPU
            lfoA += stepA; if (lfoA >= LFO_TABLE_SIZE_F) lfoA -= LFO_TABLE_SIZE_F
            lfoB += stepB; if (lfoB >= LFO_TABLE_SIZE_F) lfoB -= LFO_TABLE_SIZE_F
            lfoC += stepC; if (lfoC >= LFO_TABLE_SIZE_F) lfoC -= LFO_TABLE_SIZE_F
            lfoD += stepD; if (lfoD >= LFO_TABLE_SIZE_F) lfoD -= LFO_TABLE_SIZE_F
            val idxA = lfoA.toInt()
            val idxB = lfoB.toInt()
            val idxC = lfoC.toInt()
            val idxD = lfoD.toInt()
            val modA = LFO_MOD_TABLE[idxA] + (lfoA - idxA) * (LFO_MOD_TABLE[idxA + 1] - LFO_MOD_TABLE[idxA])
            val modB = LFO_MOD_TABLE[idxB] + (lfoB - idxB) * (LFO_MOD_TABLE[idxB + 1] - LFO_MOD_TABLE[idxB])
            val modC = LFO_MOD_TABLE[idxC] + (lfoC - idxC) * (LFO_MOD_TABLE[idxC + 1] - LFO_MOD_TABLE[idxC])
            val modD = LFO_MOD_TABLE[idxD] + (lfoD - idxD) * (LFO_MOD_TABLE[idxD + 1] - LFO_MOD_TABLE[idxD])
            val modIntA = modA.toInt(); val fracA = modA - modIntA
            val modIntB = modB.toInt(); val fracB = modB - modIntB
            val modIntC = modC.toInt(); val fracC = modC - modIntC
            val modIntD = modD.toInt(); val fracD = modD - modIntD

            var m0A = i0 - modIntA; if (m0A < 0) m0A += len0
            var m0B = m0A - 1; if (m0B < 0) m0B += len0
            val tap0 = d0[m0A] + fracA * (d0[m0B] - d0[m0A])

            var m1A = i1 - modIntB; if (m1A < 0) m1A += len1
            var m1B = m1A - 1; if (m1B < 0) m1B += len1
            val tap1 = d1Buf[m1A] + fracB * (d1Buf[m1B] - d1Buf[m1A])

            var m2A = i2 - modIntC; if (m2A < 0) m2A += len2
            var m2B = m2A - 1; if (m2B < 0) m2B += len2
            val tap2 = d2Buf[m2A] + fracC * (d2Buf[m2B] - d2Buf[m2A])

            var m3A = i3 - modIntD; if (m3A < 0) m3A += len3
            var m3B = m3A - 1; if (m3B < 0) m3B += len3
            val tap3 = d3Buf[m3A] + fracD * (d3Buf[m3B] - d3Buf[m3A])

            val tap4 = d4[i4]
            val tap5 = d5[i5]
            val tap6 = d6[i6]
            val tap7 = d7[i7]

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

            val h0 = b0 + b4; val h1 = b1 + b5; val h2 = b2 + b6; val h3 = b3 + b7
            val h4 = b0 - b4; val h5 = b1 - b5; val h6 = b2 - b6; val h7 = b3 - b7

            val fbGain = fb * HADAMARD_NORM
            val mid = (hpL + hpRight) * 0.5f
            val side = (hpL - hpRight) * 0.5f

            d0[i0] = h0 * fbGain + hpL * 0.36f + DENORMAL_GUARD
            d1Buf[i1] = h1 * fbGain + hpRight * 0.36f + DENORMAL_GUARD
            d2Buf[i2] = h2 * fbGain + mid * 0.36f + DENORMAL_GUARD
            d3Buf[i3] = h3 * fbGain + side * 0.36f + DENORMAL_GUARD
            d4[i4] = h4 * fbGain - hpL * 0.32f + DENORMAL_GUARD
            d5[i5] = h5 * fbGain - hpRight * 0.32f + DENORMAL_GUARD
            d6[i6] = h6 * fbGain + (hpL * 0.7f + hpRight * 0.3f) * 0.32f + DENORMAL_GUARD
            d7[i7] = h7 * fbGain + (hpRight * 0.7f - hpL * 0.3f) * 0.32f + DENORMAL_GUARD

            if (++i0 >= len0) i0 = 0
            if (++i1 >= len1) i1 = 0
            if (++i2 >= len2) i2 = 0
            if (++i3 >= len3) i3 = 0
            if (++i4 >= len4) i4 = 0
            if (++i5 >= len5) i5 = 0
            if (++i6 >= len6) i6 = 0
            if (++i7 >= len7) i7 = 0

            // Decorrelated orthogonal stereo output taps
            val outL = (ds0 - ds1 + ds2 - ds3 + ds4 - ds5 + ds6 - ds7) * 0.35f
            val outR = (ds0 + ds1 - ds2 - ds3 + ds4 + ds5 - ds6 - ds7) * 0.35f

            warmL = warmL * warmA + (outL + hpL * 0.08f) * warmB
            warmR = warmR * warmA + (outR + hpRight * 0.08f) * warmB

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
                    // Preserve surround channels 2..N-1 untouched (scaled only on tail drain)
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
        currentFeedback = fb
        currentDamp1 = dp1
        currentDamp2 = dp2
        currentWidth = width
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
        scratchShorts = ShortArray(0)
        scratchFloats = FloatArray(0)
        clearDelayLines()
    }

    private fun clearDelayLines() {
        preDelayL.fill(0f)
        preDelayR.fill(0f)
        preDelayWriteIdx = 0
        crossfadeRemaining = 0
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
        private const val WET_SCALE = 0.92f
        private val FDN_PRIME_TUNINGS = intArrayOf(613, 739, 887, 1061, 1277, 1493, 1741, 2017)
        private val LFO_MOD_TABLE = FloatArray(LFO_TABLE_SIZE + 1) { i ->
            ((sin(2.0 * PI * (i and (LFO_TABLE_SIZE - 1)) / LFO_TABLE_SIZE.toDouble()) + 1.0) * 1.15).toFloat()
        }
    }
}
