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
 * Studio Stereo Algorithmic Reverb AudioProcessor (Enhanced Moorer/Schroeder + Early Reflections + LFO Tail Diffusion).
 *
 * Upgrades:
 * - Zero-CPU bit-exact bypass when disabled
 * - Live continuous Wet Mix, Dry Mix & Room Size controls alongside Room/Hall/Plate/Cathedral presets
 * - Click-free pre-delay crossfading when switching reverb presets mid-track
 * - Subtle modulated allpass diffusion eliminates metallic comb ringing on Hall/Cathedral tails
 * - 155 Hz wet high-pass filter keeps kick drums and sub-bass punchy instead of boomy
 * - True stereo cross-fed comb banks + analog warmth 7.8 kHz wet damping low-pass + TPDF dither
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
    private var currentFeedback = 0.7f
    private var currentDamp1 = 0.4f
    private var currentDamp2 = 0.6f
    private var currentWidth = 0.85f
    private var hasDirtyLines = false

    private var preDelayL = FloatArray(0)
    private var preDelayR = FloatArray(0)
    private var preDelayWriteIdx = 0
    private var preDelayLen = 1
    private var activePreDelaySamples = 308
    private var crossfadePreDelayFrom = 308
    private var crossfadeRemaining = 0

    // Subtle LFO modulation on first stereo comb read tap to remove metallic tail ringing
    private var lfoPhase = 0.0
    private var lfoInc = 0.0001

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

    private var combsL = Array(8) { FloatArray(0) }
    private var combsR = Array(8) { FloatArray(0) }
    private var combIdxL = IntArray(8)
    private var combIdxR = IntArray(8)
    private var combStoreL = FloatArray(8)
    private var combStoreR = FloatArray(8)

    private var allpassL = Array(4) { FloatArray(0) }
    private var allpassR = Array(4) { FloatArray(0) }
    private var allpassIdxL = IntArray(4)
    private var allpassIdxR = IntArray(4)

    private var scratchShorts = ShortArray(0)
    private var scratchFloats = FloatArray(0)
    private var ditherSeed: Int = 0x3C6E_F35F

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
        currentFeedback = 0.66f + customRoomSize * 0.30f
        currentDamp1 = p.damping * 0.44f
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
        val spread = (STEREO_SPREAD * scale).roundToInt().coerceAtLeast(1)

        val maxPreDelaySamples = (sampleRate * 0.048f).roundToInt().coerceAtLeast(96)
        preDelayL = FloatArray(maxPreDelaySamples)
        preDelayR = FloatArray(maxPreDelaySamples)
        preDelayLen = maxPreDelaySamples

        hpCoeff = exp(-2.0 * PI * 155.0 / sampleRate).toFloat().coerceIn(0.80f, 0.995f)
        wetWarmCoeff = exp(-2.0 * PI * 7800.0 / sampleRate).toFloat().coerceIn(0.05f, 0.92f)
        lfoInc = (2.0 * PI * 0.62) / sampleRate.toDouble()

        for (i in COMB_TUNINGS.indices) {
            val lenL = (COMB_TUNINGS[i] * scale).roundToInt().coerceAtLeast(1)
            val lenR = lenL + spread
            combsL[i] = FloatArray(lenL)
            combsR[i] = FloatArray(lenR)
        }
        for (i in ALLPASS_TUNINGS.indices) {
            val lenL = (ALLPASS_TUNINGS[i] * scale).roundToInt().coerceAtLeast(1)
            val lenR = lenL + spread
            allpassL[i] = FloatArray(lenL)
            allpassR[i] = FloatArray(lenR)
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
        return inputAudioFormat != AudioProcessor.AudioFormat.NOT_SET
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
        val targetFeedback = 0.66f + customRoomSize * 0.30f
        val targetDamp1 = p.damping * 0.44f
        val targetWidth = p.width
        val targetPreDelay = preDelayForPreset(p)
        if (targetPreDelay != activePreDelaySamples && crossfadeRemaining <= 0) {
            crossfadePreDelayFrom = activePreDelaySamples
            activePreDelaySamples = targetPreDelay
            crossfadeRemaining = 512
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
        val targetFeedback = 0.66f + customRoomSize * 0.30f
        val targetDamp1 = p.damping * 0.44f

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
        return (sampleRate * ms).roundToInt().coerceIn(1, (preDelayLen * 3) / 5)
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
        val cL0 = combsL[0]; val cL1 = combsL[1]; val cL2 = combsL[2]; val cL3 = combsL[3]
        val cL4 = combsL[4]; val cL5 = combsL[5]; val cL6 = combsL[6]; val cL7 = combsL[7]
        val cR0 = combsR[0]; val cR1 = combsR[1]; val cR2 = combsR[2]; val cR3 = combsR[3]
        val cR4 = combsR[4]; val cR5 = combsR[5]; val cR6 = combsR[6]; val cR7 = combsR[7]

        val lenL0 = cL0.size; val lenL1 = cL1.size; val lenL2 = cL2.size; val lenL3 = cL3.size
        val lenL4 = cL4.size; val lenL5 = cL5.size; val lenL6 = cL6.size; val lenL7 = cL7.size
        val lenR0 = cR0.size; val lenR1 = cR1.size; val lenR2 = cR2.size; val lenR3 = cR3.size
        val lenR4 = cR4.size; val lenR5 = cR5.size; val lenR6 = cR6.size; val lenR7 = cR7.size

        var ciL0 = combIdxL[0]; var ciL1 = combIdxL[1]; var ciL2 = combIdxL[2]; var ciL3 = combIdxL[3]
        var ciL4 = combIdxL[4]; var ciL5 = combIdxL[5]; var ciL6 = combIdxL[6]; var ciL7 = combIdxL[7]
        var ciR0 = combIdxR[0]; var ciR1 = combIdxR[1]; var ciR2 = combIdxR[2]; var ciR3 = combIdxR[3]
        var ciR4 = combIdxR[4]; var ciR5 = combIdxR[5]; var ciR6 = combIdxR[6]; var ciR7 = combIdxR[7]

        var csL0 = combStoreL[0]; var csL1 = combStoreL[1]; var csL2 = combStoreL[2]; var csL3 = combStoreL[3]
        var csL4 = combStoreL[4]; var csL5 = combStoreL[5]; var csL6 = combStoreL[6]; var csL7 = combStoreL[7]
        var csR0 = combStoreR[0]; var csR1 = combStoreR[1]; var csR2 = combStoreR[2]; var csR3 = combStoreR[3]
        var csR4 = combStoreR[4]; var csR5 = combStoreR[5]; var csR6 = combStoreR[6]; var csR7 = combStoreR[7]

        val aL0 = allpassL[0]; val aL1 = allpassL[1]; val aL2 = allpassL[2]; val aL3 = allpassL[3]
        val aR0 = allpassR[0]; val aR1 = allpassR[1]; val aR2 = allpassR[2]; val aR3 = allpassR[3]
        val alenL0 = aL0.size; val alenL1 = aL1.size; val alenL2 = aL2.size; val alenL3 = aL3.size
        val alenR0 = aR0.size; val alenR1 = aR1.size; val alenR2 = aR2.size; val alenR3 = aR3.size
        var aiL0 = allpassIdxL[0]; var aiL1 = allpassIdxL[1]; var aiL2 = allpassIdxL[2]; var aiL3 = allpassIdxL[3]
        var aiR0 = allpassIdxR[0]; var aiR1 = allpassIdxR[1]; var aiR2 = allpassIdxR[2]; var aiR3 = allpassIdxR[3]

        val pdL = preDelayL
        val pdR = preDelayR
        val pdCap = preDelayLen
        var pdWrite = preDelayWriteIdx
        val earlySamples = ((preDelaySamples * 13) / 8).coerceIn(preDelaySamples + 1, pdCap - 1)
        val oldPreDelay = crossfadePreDelayFrom.coerceIn(1, pdCap - 1)
        val oldEarly = ((oldPreDelay * 13) / 8).coerceIn(oldPreDelay + 1, pdCap - 1)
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
        var d1 = currentDamp1
        var d2 = currentDamp2
        var width = currentWidth

        val fadeStart = (frames * 0.65f).toInt()
        val fadeSpan = max(1, frames - fadeStart)
        val floats = scratchFloats
        val shorts = scratchShorts
        val useFloat = isFloatEncoding
        var seed = ditherSeed
        var lfoP = lfoPhase
        val lfoStep = lfoInc

        if (chCount == 1) {
            for (f in 0 until frames) {
                if (!isTailDrain) {
                    wet += (targetWet - wet) * 0.004f
                    dry += (targetDry - dry) * 0.004f
                }
                fb += (targetFeedback - fb) * 0.005f
                d1 += (targetDamp1 - d1) * 0.005f
                d2 = 1f - d1

                val dryM = if (isTailDrain) 0f else if (useFloat) floats[f] else shorts[f] * invShort
                var pdRead1 = pdWrite - preDelaySamples
                if (pdRead1 < 0) pdRead1 += pdCap
                var pdRead2 = pdWrite - earlySamples
                if (pdRead2 < 0) pdRead2 += pdCap
                var erM = pdL[pdRead1] * 0.78f + pdL[pdRead2] * 0.22f
                if (cfRem > 0) {
                    var o1 = pdWrite - oldPreDelay; if (o1 < 0) o1 += pdCap
                    var o2 = pdWrite - oldEarly; if (o2 < 0) o2 += pdCap
                    val oldErM = pdL[o1] * 0.78f + pdL[o2] * 0.22f
                    val mix = cfRem / 512f
                    erM = erM * (1f - mix) + oldErM * mix
                    cfRem--
                }
                pdL[pdWrite] = dryM
                pdWrite++
                if (pdWrite >= pdCap) pdWrite = 0

                val hp = erM - hpInL + hpR * hpOutL
                hpInL = erM
                hpOutL = hp
                val inM = hp * FIXED_GAIN + 1e-18f

                lfoP += lfoStep
                if (lfoP > 2.0 * PI) lfoP -= 2.0 * PI
                val modShift = ((sin(lfoP) + 1.0) * 1.25).toFloat()
                val modInt = modShift.toInt()
                val modFrac = modShift - modInt
                var idxModA = ciL0 - modInt; if (idxModA < 0) idxModA += lenL0
                var idxModB = idxModA - 1; if (idxModB < 0) idxModB += lenL0
                val s0Mod = cL0[idxModA] + modFrac * (cL0[idxModB] - cL0[idxModA])
                val s0 = cL0[ciL0]; csL0 = s0Mod * d2 + csL0 * d1; cL0[ciL0] = inM + csL0 * fb; ciL0 = if (++ciL0 >= lenL0) 0 else ciL0

                val s1 = cL1[ciL1]; csL1 = s1 * d2 + csL1 * d1; cL1[ciL1] = inM + csL1 * fb; ciL1 = if (++ciL1 >= lenL1) 0 else ciL1
                val s2 = cL2[ciL2]; csL2 = s2 * d2 + csL2 * d1; cL2[ciL2] = inM + csL2 * fb; ciL2 = if (++ciL2 >= lenL2) 0 else ciL2
                val s3 = cL3[ciL3]; csL3 = s3 * d2 + csL3 * d1; cL3[ciL3] = inM + csL3 * fb; ciL3 = if (++ciL3 >= lenL3) 0 else ciL3
                val s4 = cL4[ciL4]; csL4 = s4 * d2 + csL4 * d1; cL4[ciL4] = inM + csL4 * fb; ciL4 = if (++ciL4 >= lenL4) 0 else ciL4
                val s5 = cL5[ciL5]; csL5 = s5 * d2 + csL5 * d1; cL5[ciL5] = inM + csL5 * fb; ciL5 = if (++ciL5 >= lenL5) 0 else ciL5
                val s6 = cL6[ciL6]; csL6 = s6 * d2 + csL6 * d1; cL6[ciL6] = inM + csL6 * fb; ciL6 = if (++ciL6 >= lenL6) 0 else ciL6
                val s7 = cL7[ciL7]; csL7 = s7 * d2 + csL7 * d1; cL7[ciL7] = inM + csL7 * fb; ciL7 = if (++ciL7 >= lenL7) 0 else ciL7
                var outL = s0 + s1 + s2 + s3 + s4 + s5 + s6 + s7

                var ab = aL0[aiL0]; aL0[aiL0] = outL + ab * 0.5f; outL = ab - outL; aiL0 = if (++aiL0 >= alenL0) 0 else aiL0
                ab = aL1[aiL1]; aL1[aiL1] = outL + ab * 0.5f; outL = ab - outL; aiL1 = if (++aiL1 >= alenL1) 0 else aiL1
                ab = aL2[aiL2]; aL2[aiL2] = outL + ab * 0.5f; outL = ab - outL; aiL2 = if (++aiL2 >= alenL2) 0 else aiL2
                ab = aL3[aiL3]; aL3[aiL3] = outL + ab * 0.5f; outL = ab - outL; aiL3 = if (++aiL3 >= alenL3) 0 else aiL3

                warmL = warmL * warmA + (outL + erM * 0.08f) * warmB
                val tailGain = if (isTailDrain && f >= fadeStart) {
                    1f - (f - fadeStart).toFloat() / fadeSpan
                } else 1f
                val outSample = softClip((dryM * dry + warmL * wet) * tailGain)
                if (useFloat) {
                    floats[f] = outSample
                } else {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val tpdf = ((seed and 0xFFFF) - ((seed ushr 16) and 0xFFFF)) * (1f / 65536f)
                    shorts[f] = (outSample * 32767f + tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
                }
            }
        } else {
            var sIdx = 0
            for (f in 0 until frames) {
                if (!isTailDrain) {
                    wet += (targetWet - wet) * 0.004f
                    dry += (targetDry - dry) * 0.004f
                }
                fb += (targetFeedback - fb) * 0.005f
                d1 += (targetDamp1 - d1) * 0.005f
                d2 = 1f - d1
                width += (targetWidth - width) * 0.005f
                val wet1 = (1f + width) * 0.5f
                val wet2 = (1f - width) * 0.5f

                val dryL: Float
                val dryR: Float
                if (isTailDrain) {
                    dryL = 0f
                    dryR = 0f
                } else if (useFloat) {
                    dryL = floats[sIdx]
                    dryR = floats[sIdx + 1]
                } else {
                    dryL = shorts[sIdx] * invShort
                    dryR = shorts[sIdx + 1] * invShort
                }

                var pdRead1 = pdWrite - preDelaySamples
                if (pdRead1 < 0) pdRead1 += pdCap
                var pdRead2 = pdWrite - earlySamples
                if (pdRead2 < 0) pdRead2 += pdCap
                var erL = pdL[pdRead1] * 0.78f + pdR[pdRead2] * 0.22f
                var erR = pdR[pdRead1] * 0.78f + pdL[pdRead2] * 0.22f
                if (cfRem > 0) {
                    var o1 = pdWrite - oldPreDelay; if (o1 < 0) o1 += pdCap
                    var o2 = pdWrite - oldEarly; if (o2 < 0) o2 += pdCap
                    val oldErL = pdL[o1] * 0.78f + pdR[o2] * 0.22f
                    val oldErR = pdR[o1] * 0.78f + pdL[o2] * 0.22f
                    val mix = cfRem / 512f
                    erL = erL * (1f - mix) + oldErL * mix
                    erR = erR * (1f - mix) + oldErR * mix
                    cfRem--
                }
                pdL[pdWrite] = dryL
                pdR[pdWrite] = dryR
                pdWrite++
                if (pdWrite >= pdCap) pdWrite = 0

                val hpL = erL - hpInL + hpR * hpOutL
                hpInL = erL
                hpOutL = hpL
                val hpRight = erR - hpInR + hpR * hpOutR
                hpInR = erR
                hpOutR = hpRight

                val inL = (hpL * 0.84f + hpRight * 0.16f) * FIXED_GAIN + 1e-18f
                val inR = (hpRight * 0.84f + hpL * 0.16f) * FIXED_GAIN + 1e-18f

                lfoP += lfoStep
                if (lfoP > 2.0 * PI) lfoP -= 2.0 * PI
                val sinLfo = sin(lfoP).toFloat()
                val modL = (sinLfo + 1f) * 1.15f
                val modR = (-sinLfo + 1f) * 1.15f
                val modIntL = modL.toInt(); val modFracL = modL - modIntL
                val modIntR = modR.toInt(); val modFracR = modR - modIntR
                var iLA = ciL0 - modIntL; if (iLA < 0) iLA += lenL0
                var iLB = iLA - 1; if (iLB < 0) iLB += lenL0
                var iRA = ciR0 - modIntR; if (iRA < 0) iRA += lenR0
                var iRB = iRA - 1; if (iRB < 0) iRB += lenR0

                val sL0 = cL0[iLA] + modFracL * (cL0[iLB] - cL0[iLA])
                csL0 = sL0 * d2 + csL0 * d1; cL0[ciL0] = inL + csL0 * fb; ciL0 = if (++ciL0 >= lenL0) 0 else ciL0
                val sL1 = cL1[ciL1]; csL1 = sL1 * d2 + csL1 * d1; cL1[ciL1] = inL + csL1 * fb; ciL1 = if (++ciL1 >= lenL1) 0 else ciL1
                val sL2 = cL2[ciL2]; csL2 = sL2 * d2 + csL2 * d1; cL2[ciL2] = inL + csL2 * fb; ciL2 = if (++ciL2 >= lenL2) 0 else ciL2
                val sL3 = cL3[ciL3]; csL3 = sL3 * d2 + csL3 * d1; cL3[ciL3] = inL + csL3 * fb; ciL3 = if (++ciL3 >= lenL3) 0 else ciL3
                val sL4 = cL4[ciL4]; csL4 = sL4 * d2 + csL4 * d1; cL4[ciL4] = inL + csL4 * fb; ciL4 = if (++ciL4 >= lenL4) 0 else ciL4
                val sL5 = cL5[ciL5]; csL5 = sL5 * d2 + csL5 * d1; cL5[ciL5] = inL + csL5 * fb; ciL5 = if (++ciL5 >= lenL5) 0 else ciL5
                val sL6 = cL6[ciL6]; csL6 = sL6 * d2 + csL6 * d1; cL6[ciL6] = inL + csL6 * fb; ciL6 = if (++ciL6 >= lenL6) 0 else ciL6
                val sL7 = cL7[ciL7]; csL7 = sL7 * d2 + csL7 * d1; cL7[ciL7] = inL + csL7 * fb; ciL7 = if (++ciL7 >= lenL7) 0 else ciL7
                var outL = sL0 + sL1 + sL2 + sL3 + sL4 + sL5 + sL6 + sL7

                val sR0 = cR0[iRA] + modFracR * (cR0[iRB] - cR0[iRA])
                csR0 = sR0 * d2 + csR0 * d1; cR0[ciR0] = inR + csR0 * fb; ciR0 = if (++ciR0 >= lenR0) 0 else ciR0
                val sR1 = cR1[ciR1]; csR1 = sR1 * d2 + csR1 * d1; cR1[ciR1] = inR + csR1 * fb; ciR1 = if (++ciR1 >= lenR1) 0 else ciR1
                val sR2 = cR2[ciR2]; csR2 = sR2 * d2 + csR2 * d1; cR2[ciR2] = inR + csR2 * fb; ciR2 = if (++ciR2 >= lenR2) 0 else ciR2
                val sR3 = cR3[ciR3]; csR3 = sR3 * d2 + csR3 * d1; cR3[ciR3] = inR + csR3 * fb; ciR3 = if (++ciR3 >= lenR3) 0 else ciR3
                val sR4 = cR4[ciR4]; csR4 = sR4 * d2 + csR4 * d1; cR4[ciR4] = inR + csR4 * fb; ciR4 = if (++ciR4 >= lenR4) 0 else ciR4
                val sR5 = cR5[ciR5]; csR5 = sR5 * d2 + csR5 * d1; cR5[ciR5] = inR + csR5 * fb; ciR5 = if (++ciR5 >= lenR5) 0 else ciR5
                val sR6 = cR6[ciR6]; csR6 = sR6 * d2 + csR6 * d1; cR6[ciR6] = inR + csR6 * fb; ciR6 = if (++ciR6 >= lenR6) 0 else ciR6
                val sR7 = cR7[ciR7]; csR7 = sR7 * d2 + csR7 * d1; cR7[ciR7] = inR + csR7 * fb; ciR7 = if (++ciR7 >= lenR7) 0 else ciR7
                var outR = sR0 + sR1 + sR2 + sR3 + sR4 + sR5 + sR6 + sR7

                var abL = aL0[aiL0]; aL0[aiL0] = outL + abL * 0.5f; outL = abL - outL; aiL0 = if (++aiL0 >= alenL0) 0 else aiL0
                abL = aL1[aiL1]; aL1[aiL1] = outL + abL * 0.5f; outL = abL - outL; aiL1 = if (++aiL1 >= alenL1) 0 else aiL1
                abL = aL2[aiL2]; aL2[aiL2] = outL + abL * 0.5f; outL = abL - outL; aiL2 = if (++aiL2 >= alenL2) 0 else aiL2
                abL = aL3[aiL3]; aL3[aiL3] = outL + abL * 0.5f; outL = abL - outL; aiL3 = if (++aiL3 >= alenL3) 0 else aiL3

                var abR = aR0[aiR0]; aR0[aiR0] = outR + abR * 0.5f; outR = abR - outR; aiR0 = if (++aiR0 >= alenR0) 0 else aiR0
                abR = aR1[aiR1]; aR1[aiR1] = outR + abR * 0.5f; outR = abR - outR; aiR1 = if (++aiR1 >= alenR1) 0 else aiR1
                abR = aR2[aiR2]; aR2[aiR2] = outR + abR * 0.5f; outR = abR - outR; aiR2 = if (++aiR2 >= alenR2) 0 else aiR2
                abR = aR3[aiR3]; aR3[aiR3] = outR + abR * 0.5f; outR = abR - outR; aiR3 = if (++aiR3 >= alenR3) 0 else aiR3

                warmL = warmL * warmA + (outL + hpL * 0.06f) * warmB
                warmR = warmR * warmA + (outR + hpRight * 0.06f) * warmB

                val tailGain = if (isTailDrain && f >= fadeStart) {
                    1f - (f - fadeStart).toFloat() / fadeSpan
                } else 1f

                val rawL = (dryL * dry + (warmL * wet1 + warmR * wet2) * wet) * tailGain
                val rawR = (dryR * dry + (warmR * wet1 + warmL * wet2) * wet) * tailGain
                val finalL = if (abs(rawL) <= 0.95f) rawL else softClip(rawL)
                val finalR = if (abs(rawR) <= 0.95f) rawR else softClip(rawR)

                if (useFloat) {
                    floats[sIdx] = finalL
                    floats[sIdx + 1] = finalR
                    if (chCount > 2) {
                        val center = (finalL + finalR) * 0.5f
                        for (extra in 2 until chCount) floats[sIdx + extra] = center
                    }
                } else {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val tpdf = ((seed and 0xFFFF) - ((seed ushr 16) and 0xFFFF)) * (1f / 65536f)
                    shorts[sIdx] = (finalL * 32767f + tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
                    shorts[sIdx + 1] = (finalR * 32767f - tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
                    if (chCount > 2) {
                        val centerS = (((finalL + finalR) * 0.5f) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                        for (extra in 2 until chCount) shorts[sIdx + extra] = centerS
                    }
                }
                sIdx += chCount
            }
        }

        combIdxL[0] = ciL0; combIdxL[1] = ciL1; combIdxL[2] = ciL2; combIdxL[3] = ciL3
        combIdxL[4] = ciL4; combIdxL[5] = ciL5; combIdxL[6] = ciL6; combIdxL[7] = ciL7
        combIdxR[0] = ciR0; combIdxR[1] = ciR1; combIdxR[2] = ciR2; combIdxR[3] = ciR3
        combIdxR[4] = ciR4; combIdxR[5] = ciR5; combIdxR[6] = ciR6; combIdxR[7] = ciR7

        combStoreL[0] = csL0; combStoreL[1] = csL1; combStoreL[2] = csL2; combStoreL[3] = csL3
        combStoreL[4] = csL4; combStoreL[5] = csL5; combStoreL[6] = csL6; combStoreL[7] = csL7
        combStoreR[0] = csR0; combStoreR[1] = csR1; combStoreR[2] = csR2; combStoreR[3] = csR3
        combStoreR[4] = csR4; combStoreR[5] = csR5; combStoreR[6] = csR6; combStoreR[7] = csR7

        allpassIdxL[0] = aiL0; allpassIdxL[1] = aiL1; allpassIdxL[2] = aiL2; allpassIdxL[3] = aiL3
        allpassIdxR[0] = aiR0; allpassIdxR[1] = aiR1; allpassIdxR[2] = aiR2; allpassIdxR[3] = aiR3

        preDelayWriteIdx = pdWrite
        crossfadeRemaining = cfRem
        lfoPhase = lfoP
        hpPrevInL = hpInL
        hpPrevOutL = hpOutL
        hpPrevInR = hpInR
        hpPrevOutR = hpOutR
        wetWarmStateL = warmL
        wetWarmStateR = warmR
        ditherSeed = seed
        currentWet = wet
        currentDry = dry
        currentFeedback = fb
        currentDamp1 = d1
        currentDamp2 = d2
        currentWidth = width
    }

    override fun onFlush() {
        clearDelayLines()
        snapTargetsImmediate()
    }

    override fun onReset() {
        for (i in combsL.indices) {
            combsL[i] = FloatArray(0)
            combsR[i] = FloatArray(0)
        }
        for (i in allpassL.indices) {
            allpassL[i] = FloatArray(0)
            allpassR[i] = FloatArray(0)
        }
        preDelayL = FloatArray(0)
        preDelayR = FloatArray(0)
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
        for (i in combsL.indices) {
            combsL[i].fill(0f)
            combsR[i].fill(0f)
            combIdxL[i] = 0
            combIdxR[i] = 0
            combStoreL[i] = 0f
            combStoreR[i] = 0f
        }
        for (i in allpassL.indices) {
            allpassL[i].fill(0f)
            allpassR[i].fill(0f)
            allpassIdxL[i] = 0
            allpassIdxR[i] = 0
        }
        hasDirtyLines = false
    }

    private fun softClip(x: Float): Float {
        if (abs(x) <= 0.95f) return x
        return when {
            x > 0.95f -> 0.95f + 0.05f * ((x - 0.95f) / (1f + abs(x - 0.95f)))
            else -> -0.95f - 0.05f * ((-x - 0.95f) / (1f + abs(-x - 0.95f)))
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
        private const val FIXED_GAIN = 0.015f
        private const val WET_SCALE = 2.65f
        private const val STEREO_SPREAD = 23
        private val COMB_TUNINGS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        private val ALLPASS_TUNINGS = intArrayOf(556, 441, 341, 225)
    }
}
