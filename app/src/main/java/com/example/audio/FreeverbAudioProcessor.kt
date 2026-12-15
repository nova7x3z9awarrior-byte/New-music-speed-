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

/**
 * Enhanced Stereo Schroeder-Moorer (Freeverb) algorithmic reverb AudioProcessor.
 *
 * Studio upgrades:
 * - Zero-CPU bit-exact bypass when disabled
 * - Preset-matched stereo pre-delay (8–24ms) so dry vocals & drums punch cleanly in front of the wash
 * - True stereo cross-fed comb banks (preserves panning & stereo width inside the virtual room)
 * - Analog warmth output low-pass (~7.5 kHz) on wet reflections to prevent digital fizz
 * - Dedicated mono fast path & TPDF dither on 16-bit PCM output
 */
@OptIn(UnstableApi::class)
class FreeverbAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var reverbEnabled: Boolean = false

    @Volatile
    private var preset: ReverbPreset = ReverbPreset.ROOM

    private var sampleRate = 44100
    private var channels = 2
    private var isFloatEncoding = false
    private var bytesPerFrame = 4

    private var currentWet = 0f
    private var currentDry = 1f
    private var currentFeedback = 0.7f
    private var currentDamp1 = 0.4f
    private var currentDamp2 = 0.6f
    private var hasDirtyLines = false

    private var preDelayL = FloatArray(0)
    private var preDelayR = FloatArray(0)
    private var preDelayWriteIdx = 0
    private var preDelayLen = 1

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
        this.reverbEnabled = enabled
        this.preset = preset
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

        val maxPreDelaySamples = (sampleRate * 0.032f).roundToInt().coerceAtLeast(64)
        preDelayL = FloatArray(maxPreDelaySamples)
        preDelayR = FloatArray(maxPreDelaySamples)
        preDelayLen = maxPreDelaySamples

        // ~7.5 kHz analog warmth low-pass coefficient for wet tail
        wetWarmCoeff = exp(-2.0 * PI * 7500.0 / sampleRate).toFloat().coerceIn(0.05f, 0.92f)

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

        val targetWet = if (enabled) p.wetMix * WET_SCALE else 0f
        val targetDry = if (enabled) p.dryMix else 1f
        val targetFeedback = 0.70f + p.roomSize * 0.27f
        val targetDamp1 = p.damping * 0.45f
        val wet1 = (1f + p.width) * 0.5f
        val wet2 = (1f - p.width) * 0.5f
        val preDelaySamples = preDelayForPreset(p)

        val outBuffer = replaceOutputBuffer(usableBytes)
        processScratchFrames(
            frames = frames,
            chCount = chCount,
            invShort = invShort,
            targetWet = targetWet,
            targetDry = targetDry,
            targetFeedback = targetFeedback,
            targetDamp1 = targetDamp1,
            wet1 = wet1,
            wet2 = wet2,
            preDelaySamples = preDelaySamples,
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
        val targetFeedback = 0.70f + p.roomSize * 0.27f
        val targetDamp1 = p.damping * 0.45f
        val wet1 = (1f + p.width) * 0.5f
        val wet2 = (1f - p.width) * 0.5f

        val outBuffer = replaceOutputBuffer(usableBytes)
        processScratchFrames(
            frames = tailFrames,
            chCount = chCount,
            invShort = 1f / 32768f,
            targetWet = 0f,
            targetDry = 0f,
            targetFeedback = targetFeedback,
            targetDamp1 = targetDamp1,
            wet1 = wet1,
            wet2 = wet2,
            preDelaySamples = preDelayForPreset(p),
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
            ReverbPreset.PLATE -> 0.014f
            ReverbPreset.HALL -> 0.018f
            ReverbPreset.CATHEDRAL -> 0.024f
        }
        return (sampleRate * ms).roundToInt().coerceIn(1, preDelayLen - 1)
    }

    private fun processScratchFrames(
        frames: Int,
        chCount: Int,
        invShort: Float,
        targetWet: Float,
        targetDry: Float,
        targetFeedback: Float,
        targetDamp1: Float,
        wet1: Float,
        wet2: Float,
        preDelaySamples: Int,
        isTailDrain: Boolean
    ) {
        val cLBank = combsL
        val cRBank = combsR
        val cIdxL = combIdxL
        val cIdxR = combIdxR
        val cStoreL = combStoreL
        val cStoreR = combStoreR
        val aLBank = allpassL
        val aRBank = allpassR
        val aIdxL = allpassIdxL
        val aIdxR = allpassIdxR

        val pdL = preDelayL
        val pdR = preDelayR
        val pdCap = preDelayLen
        var pdWrite = preDelayWriteIdx

        val warmA = wetWarmCoeff
        val warmB = 1f - warmA
        var warmL = wetWarmStateL
        var warmR = wetWarmStateR

        var wet = currentWet
        var dry = currentDry
        var fb = currentFeedback
        var d1 = currentDamp1
        var d2 = currentDamp2

        val fadeStart = (frames * 0.65f).toInt()
        val fadeSpan = max(1, frames - fadeStart)
        val floats = scratchFloats
        val shorts = scratchShorts
        val useFloat = isFloatEncoding
        var seed = ditherSeed

        if (chCount == 1) {
            for (f in 0 until frames) {
                if (!isTailDrain) {
                    wet += (targetWet - wet) * 0.002f
                    dry += (targetDry - dry) * 0.002f
                }
                fb += (targetFeedback - fb) * 0.005f
                d1 += (targetDamp1 - d1) * 0.005f
                d2 = 1f - d1

                val dryM = if (isTailDrain) 0f else if (useFloat) floats[f] else shorts[f] * invShort
                var pdRead = pdWrite - preDelaySamples
                if (pdRead < 0) pdRead += pdCap
                val delayedIn = pdL[pdRead]
                pdL[pdWrite] = dryM
                pdWrite++
                if (pdWrite >= pdCap) pdWrite = 0

                val inputMono = delayedIn * FIXED_GAIN + 1e-18f

                var outL = 0f
                for (i in 0 until 8) {
                    val cL = cLBank[i]
                    val idxL = cIdxL[i]
                    val sL = cL[idxL]
                    val stL = sL * d2 + cStoreL[i] * d1
                    cStoreL[i] = stL
                    cL[idxL] = inputMono + stL * fb
                    cIdxL[i] = if (idxL + 1 >= cL.size) 0 else idxL + 1
                    outL += sL
                }
                for (i in 0 until 4) {
                    val aL = aLBank[i]
                    val idxL = aIdxL[i]
                    val bufOutL = aL[idxL]
                    val newOutL = -outL + bufOutL
                    aL[idxL] = outL + bufOutL * 0.5f
                    aIdxL[i] = if (idxL + 1 >= aL.size) 0 else idxL + 1
                    outL = newOutL
                }

                warmL = warmL * warmA + outL * warmB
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
                    wet += (targetWet - wet) * 0.002f
                    dry += (targetDry - dry) * 0.002f
                }
                fb += (targetFeedback - fb) * 0.005f
                d1 += (targetDamp1 - d1) * 0.005f
                d2 = 1f - d1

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

                var pdRead = pdWrite - preDelaySamples
                if (pdRead < 0) pdRead += pdCap
                val delL = pdL[pdRead]
                val delR = pdR[pdRead]
                pdL[pdWrite] = dryL
                pdR[pdWrite] = dryR
                pdWrite++
                if (pdWrite >= pdCap) pdWrite = 0

                // Stereo diffused input: keeps spatial panning cues alive inside the room
                val inputL = (delL * 0.82f + delR * 0.18f) * FIXED_GAIN + 1e-18f
                val inputR = (delR * 0.82f + delL * 0.18f) * FIXED_GAIN + 1e-18f

                val cL0 = cLBank[0]; val cL1 = cLBank[1]; val cL2 = cLBank[2]; val cL3 = cLBank[3]
                val cL4 = cLBank[4]; val cL5 = cLBank[5]; val cL6 = cLBank[6]; val cL7 = cLBank[7]
                val cR0 = cRBank[0]; val cR1 = cRBank[1]; val cR2 = cRBank[2]; val cR3 = cRBank[3]
                val cR4 = cRBank[4]; val cR5 = cRBank[5]; val cR6 = cRBank[6]; val cR7 = cRBank[7]

                var outL = 0f
                var outR = 0f

                for (i in 0 until 8) {
                    val cL = when (i) {
                        0 -> cL0; 1 -> cL1; 2 -> cL2; 3 -> cL3
                        4 -> cL4; 5 -> cL5; 6 -> cL6; else -> cL7
                    }
                    val idxL = cIdxL[i]
                    val sL = cL[idxL]
                    val stL = sL * d2 + cStoreL[i] * d1
                    cStoreL[i] = stL
                    cL[idxL] = inputL + stL * fb
                    val nextL = idxL + 1
                    cIdxL[i] = if (nextL >= cL.size) 0 else nextL
                    outL += sL

                    val cR = when (i) {
                        0 -> cR0; 1 -> cR1; 2 -> cR2; 3 -> cR3
                        4 -> cR4; 5 -> cR5; 6 -> cR6; else -> cR7
                    }
                    val idxR = cIdxR[i]
                    val sR = cR[idxR]
                    val stR = sR * d2 + cStoreR[i] * d1
                    cStoreR[i] = stR
                    cR[idxR] = inputR + stR * fb
                    val nextR = idxR + 1
                    cIdxR[i] = if (nextR >= cR.size) 0 else nextR
                    outR += sR
                }

                for (i in 0 until 4) {
                    val aL = aLBank[i]
                    val idxL = aIdxL[i]
                    val bufOutL = aL[idxL]
                    val newOutL = -outL + bufOutL
                    aL[idxL] = outL + bufOutL * 0.5f
                    val nextL = idxL + 1
                    aIdxL[i] = if (nextL >= aL.size) 0 else nextL
                    outL = newOutL

                    val aR = aRBank[i]
                    val idxR = aIdxR[i]
                    val bufOutR = aR[idxR]
                    val newOutR = -outR + bufOutR
                    aR[idxR] = outR + bufOutR * 0.5f
                    val nextR = idxR + 1
                    aIdxR[i] = if (nextR >= aR.size) 0 else nextR
                    outR = newOutR
                }

                warmL = warmL * warmA + outL * warmB
                warmR = warmR * warmA + outR * warmB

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

        preDelayWriteIdx = pdWrite
        wetWarmStateL = warmL
        wetWarmStateR = warmR
        ditherSeed = seed
        currentWet = wet
        currentDry = dry
        currentFeedback = fb
        currentDamp1 = d1
        currentDamp2 = d2
    }

    override fun onFlush() {
        clearDelayLines()
        currentWet = if (reverbEnabled) preset.wetMix * WET_SCALE else 0f
        currentDry = if (reverbEnabled) preset.dryMix else 1f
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
        private const val WET_SCALE = 2.6f
        private const val STEREO_SPREAD = 23
        private val COMB_TUNINGS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        private val ALLPASS_TUNINGS = intArrayOf(556, 441, 341, 225)
    }
}
