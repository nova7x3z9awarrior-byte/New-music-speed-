package com.example.audio

import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lookahead True-Peak Mastering Limiter & Final Dither Stage.
 *
 * Placed last in the DSP chain (`TimePitch -> EQ -> Reverb -> MasteringLimiter`):
 * - 4 ms lookahead ring buffer with stereo-linked gain reduction so peaks are caught smoothly
 *   before they arrive (zero hard-clipping crunch when EQ/Bass Boost/Reverb stack).
 * - 4x Lanczos-2 inter-sample true-peak detection guarding against reconstructed peaks.
 * - Single final Triangular PDF (TPDF) dither stage when outputting 16-bit PCM.
 */
@OptIn(UnstableApi::class)
class MasteringLimiterAudioProcessor(
    @Volatile private var outputFloat: Boolean = true,
    @Volatile private var ceilingLinear: Float = DEFAULT_CEILING_LINEAR
) : BaseAudioProcessor() {

    private var sampleRate = 44100
    private var channels = 2
    private var inputIsFloat = true
    private var inBytesPerFrame = 8
    private var outBytesPerFrame = 8

    private var nativeHandle: Long = 0L

    // Lookahead ring buffer (interleaved floats)
    private var lookaheadFrames = 176
    private var ringBuffer = FloatArray(0)
    private var ringWriteIdx = 0
    private var ringFilledFrames = 0

    // 4-sample history per channel for 4x inter-sample peak estimation
    private var hist0 = FloatArray(0)
    private var hist1 = FloatArray(0)
    private var hist2 = FloatArray(0)

    // Gain envelope state
    private var currentGain = 1.0f
    private var releaseCoeff = 0.9998f
    private var attackCoeff = 0.9f

    // Sliding peak window buffer (tracks max true peak per frame across lookahead)
    private var peakRing = FloatArray(0)
    private var activeOverCeilingCounter = 0

    private var scratchInFloat = FloatArray(0)
    private var scratchInShort = ShortArray(0)
    private var scratchOutFloat = FloatArray(0)
    private var scratchOutShort = ShortArray(0)
    private var ditherSeed: Int = 0x7A4D_19E3

    fun setOutputFloat(enabled: Boolean) {
        outputFloat = enabled
    }

    fun setCeilingDb(ceilingDb: Float) {
        val clamped = ceilingDb.coerceIn(-6.0f, -0.05f)
        ceilingLinear = Math.pow(10.0, clamped.toDouble() / 20.0).toFloat()
    }

    fun getCurrentGainReductionDb(): Float {
        val h = nativeHandle
        val g = (if (h != 0L) NativeDspEffects.nativeLimiterGain(h) else currentGain)
            .coerceIn(0.0001f, 1.0f)
        return (20.0 * kotlin.math.log10(g.toDouble())).toFloat()
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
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
        inputIsFloat = enc == C.ENCODING_PCM_FLOAT
        val outEnc = if (outputFloat) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
        inBytesPerFrame = channels * if (inputIsFloat) 4 else 2
        outBytesPerFrame = channels * if (outputFloat) 4 else 2

        destroyNative()
        if (NativeDspEffects.isAvailable && sampleRate in 8000..192000 && channels in 1..8) {
            nativeHandle = NativeDspEffects.nativeLimiterCreate(sampleRate, channels)
        }

        // 4 ms lookahead buffer (Kotlin fallback allocated only when native handle is unavailable)
        lookaheadFrames = (sampleRate * 0.004f).roundToInt().coerceIn(32, 1024)
        if (nativeHandle == 0L) {
            ringBuffer = FloatArray(lookaheadFrames * channels)
            peakRing = FloatArray(lookaheadFrames)
            hist0 = FloatArray(channels)
            hist1 = FloatArray(channels)
            hist2 = FloatArray(channels)
        } else {
            ringBuffer = FloatArray(0)
            peakRing = FloatArray(0)
            hist0 = FloatArray(0)
            hist1 = FloatArray(0)
            hist2 = FloatArray(0)
        }

        // Smooth attack across ~25% of lookahead, musical release ~120 ms
        attackCoeff = exp(-1.0 / max(4.0, lookaheadFrames * 0.30)).toFloat().coerceIn(0.0f, 0.999f)
        releaseCoeff = exp(-1.0 / max(16.0, sampleRate * 0.120)).toFloat().coerceIn(0.90f, 0.99999f)

        val initialSamples = 8192 * channels
        scratchInFloat = FloatArray(initialSamples)
        scratchInShort = if (inputIsFloat) ShortArray(0) else ShortArray(initialSamples)
        scratchOutFloat = FloatArray(initialSamples)
        scratchOutShort = if (outputFloat) ShortArray(0) else ShortArray(initialSamples)

        clearState()
        return AudioProcessor.AudioFormat(sampleRate, channels, outEnc)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val frames = remaining / inBytesPerFrame
        if (frames <= 0) return
        val usableInBytes = frames * inBytesPerFrame
        val chCount = channels
        val totalInSamples = frames * chCount

        ensureInScratch(totalInSamples)
        if (inputIsFloat) {
            inputBuffer.asFloatBuffer().get(scratchInFloat, 0, totalInSamples)
        } else {
            inputBuffer.asShortBuffer().get(scratchInShort, 0, totalInSamples)
            val invShort = 1f / 32768f
            for (i in 0 until totalInSamples) {
                scratchInFloat[i] = scratchInShort[i] * invShort
            }
        }
        inputBuffer.position(inputBuffer.position() + usableInBytes)

        val ceiling = ceilingLinear.coerceIn(0.1f, 0.999f)
        ensureOutScratch(totalInSamples)

        val h = nativeHandle
        val emitted: Int
        if (h != 0L) {
            emitted = NativeDspEffects.nativeLimiterProcess(h, scratchInFloat, frames, scratchOutFloat, ceiling)
            if (!outputFloat && emitted > 0) {
                applyTpdfDither(scratchOutFloat, scratchOutShort, emitted * chCount)
            }
            if (emitted > 0) {
                ringFilledFrames = lookaheadFrames
            } else {
                ringFilledFrames = min(lookaheadFrames, ringFilledFrames + frames)
            }
            currentGain = NativeDspEffects.nativeLimiterGain(h)
        } else {
            emitted = processKotlin(frames, chCount, ceiling)
        }

        if (emitted > 0) {
            val outBytes = emitted * outBytesPerFrame
            val outBuffer = replaceOutputBuffer(outBytes)
            if (outputFloat) {
                outBuffer.asFloatBuffer().put(scratchOutFloat, 0, emitted * chCount)
            } else {
                outBuffer.asShortBuffer().put(scratchOutShort, 0, emitted * chCount)
            }
            outBuffer.position(0)
            outBuffer.limit(outBytes)
        }
    }

    private fun processKotlin(frames: Int, chCount: Int, ceiling: Float): Int {
        var emitted = 0
        var sIdx = 0
        val ring = ringBuffer
        val pRing = peakRing
        val la = lookaheadFrames
        var rWrite = ringWriteIdx
        var rFilled = ringFilledFrames
        var gain = currentGain
        val atk = attackCoeff
        val rel = releaseCoeff
        var seed = ditherSeed
        var overCount = activeOverCeilingCounter

        for (f in 0 until frames) {
            var framePeak = 0f
            for (ch in 0 until chCount) {
                val raw = scratchInFloat[sIdx + ch]
                val clean = if (raw.isFinite()) raw else 0f
                scratchInFloat[sIdx + ch] = clean
                val tp = KaiserSinc.estimateTruePeak4x(hist0[ch], hist1[ch], hist2[ch], clean)
                hist0[ch] = hist1[ch]
                hist1[ch] = hist2[ch]
                hist2[ch] = clean
                if (tp > framePeak) framePeak = tp
            }

            val oldPeak = pRing[rWrite]
            if (oldPeak > ceiling && overCount > 0) overCount--
            pRing[rWrite] = framePeak
            if (framePeak > ceiling) overCount++

            if (rFilled >= la) {
                val targetGain = if (overCount > 0) {
                    var windowMax = ceiling
                    for (k in 0 until la) {
                        val pk = pRing[k]
                        if (pk > windowMax) windowMax = pk
                    }
                    (ceiling / windowMax).coerceIn(0.01f, 1.0f)
                } else {
                    1.0f
                }

                gain = if (targetGain < gain) {
                    targetGain + atk * (gain - targetGain)
                } else {
                    targetGain + rel * (gain - targetGain)
                }

                val outBase = emitted * chCount
                val ringBase = rWrite * chCount
                for (ch in 0 until chCount) {
                    val v = (ring[ringBase + ch] * gain).coerceIn(-ceiling, ceiling)
                    if (outputFloat) {
                        scratchOutFloat[outBase + ch] = v
                    } else {
                        seed = seed xor (seed shl 13)
                        seed = seed xor (seed ushr 17)
                        seed = seed xor (seed shl 5)
                        val tpdf = ((seed and 0xFFFF) - ((seed ushr 16) and 0xFFFF)) * (1f / 65536f)
                        scratchOutShort[outBase + ch] =
                            (v * 32767f + tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
                    }
                }
                emitted++
            } else {
                rFilled++
            }

            val writeBase = rWrite * chCount
            for (ch in 0 until chCount) {
                ring[writeBase + ch] = scratchInFloat[sIdx + ch]
            }
            rWrite++
            if (rWrite >= la) rWrite = 0
            sIdx += chCount
        }

        ringWriteIdx = rWrite
        ringFilledFrames = rFilled
        currentGain = gain
        activeOverCeilingCounter = overCount
        ditherSeed = seed
        return emitted
    }

    private fun applyTpdfDither(src: FloatArray, dst: ShortArray, sampleCount: Int) {
        var seed = ditherSeed
        for (i in 0 until sampleCount) {
            seed = seed xor (seed shl 13)
            seed = seed xor (seed ushr 17)
            seed = seed xor (seed shl 5)
            val tpdf = ((seed and 0xFFFF) - ((seed ushr 16) and 0xFFFF)) * (1f / 65536f)
            dst[i] = (src[i] * 32767f + tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
        }
        ditherSeed = seed
    }

    override fun onQueueEndOfStream() {
        val chCount = channels
        val ceiling = ceilingLinear.coerceIn(0.1f, 0.999f)
        val h = nativeHandle
        if (h != 0L) {
            val maxPending = lookaheadFrames
            if (maxPending <= 0) return
            val totalSamples = maxPending * chCount
            ensureOutScratch(totalSamples)
            val flushed = NativeDspEffects.nativeLimiterFlush(h, scratchOutFloat, maxPending, ceiling)
            ringFilledFrames = 0
            currentGain = 1.0f
            if (flushed > 0) {
                val outSamples = flushed * chCount
                if (!outputFloat) {
                    applyTpdfDither(scratchOutFloat, scratchOutShort, outSamples)
                }
                val outBytes = flushed * outBytesPerFrame
                val outBuffer = replaceOutputBuffer(outBytes)
                if (outputFloat) {
                    outBuffer.asFloatBuffer().put(scratchOutFloat, 0, outSamples)
                } else {
                    outBuffer.asShortBuffer().put(scratchOutShort, 0, outSamples)
                }
                outBuffer.position(0)
                outBuffer.limit(outBytes)
            }
            return
        }

        val pending = ringFilledFrames
        if (pending <= 0) return
        val totalSamples = pending * chCount
        ensureOutScratch(totalSamples)

        val la = lookaheadFrames
        var readIdx = ringWriteIdx - pending
        while (readIdx < 0) readIdx += la
        var gain = currentGain
        val rel = releaseCoeff
        var seed = ditherSeed
        val ring = ringBuffer

        for (f in 0 until pending) {
            gain = 1.0f + rel * (gain - 1.0f)
            val readBase = readIdx * chCount
            val outBase = f * chCount
            for (ch in 0 until chCount) {
                val v = (ring[readBase + ch] * gain).coerceIn(-ceiling, ceiling)
                if (outputFloat) {
                    scratchOutFloat[outBase + ch] = v
                } else {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val tpdf = ((seed and 0xFFFF) - ((seed ushr 16) and 0xFFFF)) * (1f / 65536f)
                    scratchOutShort[outBase + ch] =
                        (v * 32767f + tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
                }
            }
            readIdx++
            if (readIdx >= la) readIdx = 0
        }

        ditherSeed = seed
        currentGain = gain
        clearState()

        val outBytes = pending * outBytesPerFrame
        val outBuffer = replaceOutputBuffer(outBytes)
        if (outputFloat) {
            outBuffer.asFloatBuffer().put(scratchOutFloat, 0, totalSamples)
        } else {
            outBuffer.asShortBuffer().put(scratchOutShort, 0, totalSamples)
        }
        outBuffer.position(0)
        outBuffer.limit(outBytes)
    }

    override fun onFlush() {
        val h = nativeHandle
        if (h != 0L) {
            NativeDspEffects.nativeLimiterReset(h)
        }
        clearState()
    }

    override fun onReset() {
        destroyNative()
        clearState()
        ringBuffer = FloatArray(0)
        peakRing = FloatArray(0)
        hist0 = FloatArray(0)
        hist1 = FloatArray(0)
        hist2 = FloatArray(0)
        scratchInFloat = FloatArray(0)
        scratchInShort = ShortArray(0)
        scratchOutFloat = FloatArray(0)
        scratchOutShort = ShortArray(0)
    }

    private fun destroyNative() {
        val h = nativeHandle
        if (h != 0L) {
            nativeHandle = 0L
            NativeDspEffects.nativeLimiterDestroy(h)
        }
    }

    private fun clearState() {
        ringBuffer.fill(0f)
        peakRing.fill(0f)
        hist0.fill(0f)
        hist1.fill(0f)
        hist2.fill(0f)
        ringWriteIdx = 0
        ringFilledFrames = 0
        activeOverCeilingCounter = 0
        currentGain = 1.0f
    }

    private fun ensureInScratch(requiredSamples: Int) {
        if (requiredSamples > scratchInFloat.size) {
            scratchInFloat = FloatArray(max(requiredSamples, scratchInFloat.size * 2))
        }
        if (!inputIsFloat && requiredSamples > scratchInShort.size) {
            scratchInShort = ShortArray(max(requiredSamples, scratchInShort.size * 2))
        }
    }

    private fun ensureOutScratch(requiredSamples: Int) {
        if (outputFloat) {
            if (requiredSamples > scratchOutFloat.size) {
                scratchOutFloat = FloatArray(max(requiredSamples, scratchOutFloat.size * 2))
            }
        } else {
            if (requiredSamples > scratchOutShort.size) {
                scratchOutShort = ShortArray(max(requiredSamples, scratchOutShort.size * 2))
            }
        }
    }

    companion object {
        // -0.3 dBTP headroom to keep DAC reconstruction filters clean
        const val DEFAULT_CEILING_LINEAR: Float = 0.96605086f
        const val NORM_CEILING_LINEAR: Float = 0.89125094f // -1.0 dBTP
    }
}
