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
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Studio-grade real-time Time-Stretching & Pitch-Shifting AudioProcessor.
 *
 * Architecture:
 * - Fast-path 1: Zero-CPU byte-exact pass-through at neutral 100% tempo / 0.00st pitch.
 * - Fast-path 2: Pure 12-tap Blackman-Harris Sinc varispeed when tempo / pitchFactor == 1.0
 *   (e.g., Link Tempo & Pitch mode) — zero spectral latency, analog-grade clarity.
 * - Core Time-Stretcher: Signalsmith-Style Complex-Phasor Peak-Locked Stereo Phase Vocoder
 *   (eliminates WSOLA 30Hz grain-jump flutter/vibrations, basin-boundary phase tears,
 *   stereo image swirl, and percussive transient smearing).
 * - Pitch Resampler: 12-tap Blackman-Harris windowed Sinc interpolator (257 phases with
 *   linear table blending, -92dB stopband) + 4th-order cascaded Butterworth anti-aliasing LP.
 * - Output Stage: Soft-knee peak protection + Triangular PDF (TPDF) dithering on 16-bit PCM.
 */
@OptIn(UnstableApi::class)
class NaturalTimePitchAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetTempo: Float = 1.0f

    @Volatile
    private var targetPitchFactor: Float = 1.0f

    @Volatile
    private var targetSemitones: Float = 0.0f

    @Volatile
    private var targetCents: Int = 0

    @Volatile
    private var qualityMode: DspQualityMode = DspQualityMode.HIGH_PRECISION

    @Volatile
    private var preserveFormants: Boolean = true

    // Official Rubber Band 4.0.0 native session (used on all real Android devices/emulators)
    private var rbHandle: Long = 0L
    private var rbQualityMode: DspQualityMode = DspQualityMode.HIGH_PRECISION
    private var rbPreserveFormants: Boolean = true
    private var rbHasBufferedAudio: Boolean = false
    private var rbAppliedTimeRatio: Double = 1.0
    private var rbAppliedPitchScale: Double = 1.0
    private var rbTempOut = FloatArray(0)

    private var activeTempo: Float = 1.0f
    private var activePitchFactor: Float = 1.0f

    private var sampleRate = 44100
    private var channels = 2
    private var isFloatEncoding = false
    private var bytesPerFrame = 4

    private var vocoder: PhaseLockedVocoder? = null
    private var inputChunkFloat = FloatArray(0)
    private var bypassHistoryFloat = FloatArray(0)
    private var bypassHistoryFrames = 0
    private var bypassHistoryCapacity = 0

    // Zero-gap transition bridge from bypass/varispeed into PhaseLockedVocoder
    private var vocBridgeData = FloatArray(0)
    private var vocBridgeActive = false
    private var vocBridgeStartOffset = 0
    private var vocBridgeEmitted = 0
    private var vocBridgeTotalFrames = 0

    // Precomputed 12-tap Blackman-Harris windowed Sinc kernel table: (SINC_PHASES + 1) * SINC_TAPS
    private var sincTable = FloatArray(0)
    private var resampInData = FloatArray(0)
    private var resampInFrames = 0
    private var resampPhase = SINC_LEAD_FRAMES.toDouble()

    // Cascaded 4th-order Butterworth low-pass (2 biquad stages per channel)
    private var lpB0 = 1f
    private var lpB1 = 0f
    private var lpB2 = 0f
    private var lpA1 = 0f
    private var lpA2 = 0f
    private var lpConfiguredCutoff = -1f
    private var lp1X1 = FloatArray(0)
    private var lp1X2 = FloatArray(0)
    private var lp1Y1 = FloatArray(0)
    private var lp1Y2 = FloatArray(0)
    private var lp2X1 = FloatArray(0)
    private var lp2X2 = FloatArray(0)
    private var lp2Y1 = FloatArray(0)
    private var lp2Y2 = FloatArray(0)

    private var outFloatData = FloatArray(0)
    private var outFrames = 0

    private var scratchShorts = ShortArray(0)
    private var scratchFloats = FloatArray(0)

    private var ditherSeed: Int = 0x6D2B_79F5
    private var lastSmoothFrames = -1
    private var lastSmoothAlpha = 0.1f

    private var bridgeBlendTail = FloatArray(0)
    private var bridgeBlendFrames = 0

    fun setTempo(tempo: Float) {
        targetTempo = tempo.coerceIn(0.25f, 3.0f)
    }

    fun setPitchFactor(pitchFactor: Float) {
        targetPitchFactor = pitchFactor.coerceIn(0.45f, 2.2f)
        targetSemitones = (12.0 * kotlin.math.ln(targetPitchFactor.toDouble()) / kotlin.math.ln(2.0))
            .toFloat()
            .coerceIn(-12f, 12f)
        targetCents = 0
    }

    fun setPitchSemitones(semitones: Float) {
        targetSemitones = semitones.coerceIn(-12f, 12f)
        recomputeTargetPitchFactor()
    }

    fun setPitchCents(cents: Int) {
        targetCents = cents.coerceIn(-50, 50)
        recomputeTargetPitchFactor()
    }

    fun setPitchSemitonesAndCents(semitones: Float, cents: Int) {
        targetSemitones = semitones.coerceIn(-12f, 12f)
        targetCents = cents.coerceIn(-50, 50)
        recomputeTargetPitchFactor()
    }

    private fun recomputeTargetPitchFactor() {
        val totalSt = (targetSemitones + targetCents / 100f).coerceIn(-12.5f, 12.5f)
        targetPitchFactor = 2.0.pow(totalSt / 12.0).toFloat()
    }

    fun setQualityMode(mode: DspQualityMode) {
        qualityMode = mode
    }

    @Volatile
    private var ditherEnabled: Boolean = true

    fun setDitherEnabled(enabled: Boolean) {
        ditherEnabled = enabled
    }

    fun setPreserveFormants(enabled: Boolean) {
        preserveFormants = enabled
    }

    fun snapTargetsImmediate() {
        activeTempo = targetTempo
        activePitchFactor = targetPitchFactor
        clearLowPassState()
    }

    fun getMediaDuration(playoutDurationUs: Long): Long {
        // Use the current smoothed active tempo directly (matching Media3 SonicAudioProcessor)
        // so mid-track tempo changes never suffer cumulative historical drift.
        return (playoutDurationUs.toDouble() * activeTempo.toDouble()).toLong()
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

        val voc = PhaseLockedVocoder(sampleRate, channels)
        vocoder = voc
        bypassHistoryCapacity = voc.fftSize ushr 1
        bypassHistoryFloat = FloatArray(bypassHistoryCapacity * channels)
        bypassHistoryFrames = 0
        buildSincTable()

        val initialFrames = 16384
        inputChunkFloat = FloatArray(initialFrames * channels)
        resampInData = FloatArray(initialFrames * channels)
        outFloatData = FloatArray(initialFrames * channels)
        vocBridgeData = FloatArray(max(initialFrames, voc.fftSize * 6) * channels)
        bridgeBlendTail = FloatArray(BRIDGE_BLEND_FRAMES * channels)
        bridgeBlendFrames = 0

        if (isFloatEncoding) {
            scratchFloats = FloatArray(initialFrames * channels)
            scratchShorts = ShortArray(0)
        } else {
            scratchShorts = ShortArray(initialFrames * channels)
            scratchFloats = FloatArray(0)
        }

        lp1X1 = FloatArray(channels)
        lp1X2 = FloatArray(channels)
        lp1Y1 = FloatArray(channels)
        lp1Y2 = FloatArray(channels)
        lp2X1 = FloatArray(channels)
        lp2X2 = FloatArray(channels)
        lp2Y1 = FloatArray(channels)
        lp2Y2 = FloatArray(channels)
        lpConfiguredCutoff = -1f

        if (RubberBandNative.isAvailable) {
            destroyRubberBandSession()
            if (rbTempOut.size < 8192 * channels) {
                rbTempOut = FloatArray(8192 * channels)
            }
            ensureRubberBandSession()
        }

        resetInternalState()
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return super.isActive()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return
        val framesIn = remaining / bytesPerFrame
        if (framesIn <= 0) return
        val usableBytes = framesIn * bytesPerFrame

        if (RubberBandNative.isAvailable) {
            queueInputRubberBand(inputBuffer, framesIn, usableBytes)
            return
        }

        val isNeutralTarget = abs(targetTempo - 1.0f) < 0.001f && abs(targetPitchFactor - 1.0f) < 0.001f
        val isNeutralActive = abs(activeTempo - 1.0f) < 0.002f && abs(activePitchFactor - 1.0f) < 0.002f
        val voc = vocoder

        if (isNeutralTarget && isNeutralActive) {
            val hasBuffered = (voc?.hasBufferedState() == true) ||
                vocBridgeActive ||
                resampInFrames > SINC_LEAD_FRAMES ||
                outFrames > 0
            if (!hasBuffered) {
                val outBuffer = replaceOutputBuffer(usableBytes)
                val oldLimit = inputBuffer.limit()
                inputBuffer.limit(inputBuffer.position() + usableBytes)
                recordBypassHistoryFromByteBuffer(inputBuffer, framesIn)
                outBuffer.put(inputBuffer)
                inputBuffer.limit(oldLimit)
                outBuffer.flip()
                return
            }
            // Returning to neutral mid-track: drain existing audio at current active params without hard-snapping
            readInputToChunk(inputBuffer, framesIn)
            drainActiveStateWithoutZeroPadding(framesIn)
            emitOutputBuffer()
            resetInternalState()
            activeTempo = 1.0f
            activePitchFactor = 1.0f
            recordBypassHistoryFromFloat(inputChunkFloat, framesIn)
            return
        }

        readInputToChunk(inputBuffer, framesIn)
        processChunk(framesIn, endOfStream = false)
        emitOutputBuffer()
    }

    override fun onQueueEndOfStream() {
        if (RubberBandNative.isAvailable) {
            val h = rbHandle
            if (h != 0L && rbHasBufferedAudio) {
                drainRubberBand(inData = null, inFrames = 0, isFinal = true)
                emitOutputBuffer()
                RubberBandNative.nativeReset(h)
                rbHasBufferedAudio = false
            }
            return
        }
        processChunk(framesIn = 0, endOfStream = true)
        emitOutputBuffer()
    }

    override fun onFlush() {
        resetInternalState()
        bypassHistoryFrames = 0
        val h = rbHandle
        if (h != 0L && RubberBandNative.isAvailable) {
            RubberBandNative.nativeReset(h)
            rbHasBufferedAudio = false
        }
    }

    override fun onReset() {
        destroyRubberBandSession()
        rbTempOut = FloatArray(0)
        resetInternalState()
        vocoder = null
        bypassHistoryFloat = FloatArray(0)
        bypassHistoryFrames = 0
        bypassHistoryCapacity = 0
        vocBridgeData = FloatArray(0)
        inputChunkFloat = FloatArray(0)
        resampInData = FloatArray(0)
        outFloatData = FloatArray(0)
        scratchShorts = ShortArray(0)
        scratchFloats = FloatArray(0)
        sincTable = FloatArray(0)
        lp1X1 = FloatArray(0)
        lp1X2 = FloatArray(0)
        lp1Y1 = FloatArray(0)
        lp1Y2 = FloatArray(0)
        lp2X1 = FloatArray(0)
        lp2X2 = FloatArray(0)
        lp2Y1 = FloatArray(0)
        lp2Y2 = FloatArray(0)
    }

    private fun ensureRubberBandSession(): Long {
        if (!RubberBandNative.isAvailable) return 0L
        val desiredQuality = qualityMode
        val desiredFormants = preserveFormants
        if (rbHandle != 0L && rbQualityMode != desiredQuality) {
            destroyRubberBandSession()
        }
        if (rbHandle == 0L) {
            rbQualityMode = desiredQuality
            rbPreserveFormants = desiredFormants
            rbHandle = RubberBandNative.nativeCreate(
                sampleRate = sampleRate,
                channels = channels,
                quality = RubberBandNative.qualityCodeFor(desiredQuality),
                preserveFormants = desiredFormants
            )
            rbAppliedTimeRatio = 1.0
            rbAppliedPitchScale = 1.0
            rbHasBufferedAudio = false
        } else if (rbPreserveFormants != desiredFormants) {
            rbPreserveFormants = desiredFormants
            RubberBandNative.nativeSetFormantsPreserved(rbHandle, desiredFormants)
        }
        return rbHandle
    }

    private fun destroyRubberBandSession() {
        val h = rbHandle
        if (h != 0L) {
            rbHandle = 0L
            rbHasBufferedAudio = false
            if (RubberBandNative.isAvailable) {
                RubberBandNative.nativeDestroy(h)
            }
        }
    }

    private fun queueInputRubberBand(inputBuffer: ByteBuffer, framesIn: Int, usableBytes: Int) {
        val isNeutral = abs(targetTempo - 1.0f) < 0.0005f && abs(targetPitchFactor - 1.0f) < 0.0005f
        val sessionNeedsRebuild = rbHandle != 0L && rbQualityMode != qualityMode
        if (isNeutral && !rbHasBufferedAudio && !sessionNeedsRebuild) {
            activeTempo = 1.0f
            activePitchFactor = 1.0f
            val outBuffer = replaceOutputBuffer(usableBytes)
            val oldLimit = inputBuffer.limit()
            inputBuffer.limit(inputBuffer.position() + usableBytes)
            outBuffer.put(inputBuffer)
            inputBuffer.limit(oldLimit)
            outBuffer.flip()
            return
        }

        val h = ensureRubberBandSession()
        if (h == 0L) {
            val outBuffer = replaceOutputBuffer(usableBytes)
            val oldLimit = inputBuffer.limit()
            inputBuffer.limit(inputBuffer.position() + usableBytes)
            outBuffer.put(inputBuffer)
            inputBuffer.limit(oldLimit)
            outBuffer.flip()
            return
        }

        readInputToChunk(inputBuffer, framesIn)

        if (isNeutral && rbHasBufferedAudio) {
            drainRubberBand(inData = inputChunkFloat, inFrames = framesIn, isFinal = true)
            emitOutputBuffer()
            RubberBandNative.nativeReset(h)
            rbHasBufferedAudio = false
            activeTempo = 1.0f
            activePitchFactor = 1.0f
            rbAppliedTimeRatio = 1.0
            rbAppliedPitchScale = 1.0
            return
        }

        val desiredTimeRatio = (1.0 / targetTempo.coerceIn(0.25f, 3.0f).toDouble()).coerceIn(1.0 / 3.0, 4.0)
        val desiredPitchScale = targetPitchFactor.toDouble().coerceIn(0.25, 4.0)
        if (abs(desiredTimeRatio - rbAppliedTimeRatio) > 1e-4) {
            RubberBandNative.nativeSetTimeRatio(h, desiredTimeRatio)
            rbAppliedTimeRatio = desiredTimeRatio
        }
        if (abs(desiredPitchScale - rbAppliedPitchScale) > 1e-4) {
            RubberBandNative.nativeSetPitchScale(h, desiredPitchScale)
            rbAppliedPitchScale = desiredPitchScale
        }
        activeTempo = targetTempo
        activePitchFactor = targetPitchFactor

        drainRubberBand(inData = inputChunkFloat, inFrames = framesIn, isFinal = false)
        rbHasBufferedAudio = true
        emitOutputBuffer()
    }

    private fun drainRubberBand(inData: FloatArray?, inFrames: Int, isFinal: Boolean) {
        val h = rbHandle
        if (h == 0L) return
        val ch = channels
        val maxBlockFrames = 8192
        if (rbTempOut.size < maxBlockFrames * ch) {
            rbTempOut = FloatArray(maxBlockFrames * ch)
        }
        outFrames = 0

        var got = RubberBandNative.nativeProcessInterleaved(
            handle = h,
            inInterleaved = inData,
            inFrames = inFrames,
            isFinal = isFinal,
            outInterleaved = rbTempOut,
            maxOutFrames = maxBlockFrames
        )
        while (got > 0) {
            ensureOutCapacity(outFrames + got)
            System.arraycopy(rbTempOut, 0, outFloatData, outFrames * ch, got * ch)
            outFrames += got
            if (RubberBandNative.nativeAvailable(h) <= 0) break
            got = RubberBandNative.nativeProcessInterleaved(
                handle = h,
                inInterleaved = null,
                inFrames = 0,
                isFinal = false,
                outInterleaved = rbTempOut,
                maxOutFrames = maxBlockFrames
            )
        }
    }

    private fun resetInternalState() {
        vocoder?.reset()
        vocBridgeActive = false
        vocBridgeStartOffset = 0
        vocBridgeEmitted = 0
        vocBridgeTotalFrames = 0
        bridgeBlendFrames = 0
        resampInFrames = SINC_LEAD_FRAMES
        if (resampInData.size >= SINC_LEAD_FRAMES * channels) {
            resampInData.fill(0f, 0, SINC_LEAD_FRAMES * channels)
        }
        resampPhase = SINC_LEAD_FRAMES.toDouble()
        outFrames = 0
        activeTempo = targetTempo
        activePitchFactor = targetPitchFactor
        lastSmoothFrames = -1
        clearLowPassState()
    }

    private fun clearLowPassState() {
        lpConfiguredCutoff = -1f
        lp1X1.fill(0f)
        lp1X2.fill(0f)
        lp1Y1.fill(0f)
        lp1Y2.fill(0f)
        lp2X1.fill(0f)
        lp2X2.fill(0f)
        lp2Y1.fill(0f)
        lp2Y2.fill(0f)
    }

    private fun buildSincTable() {
        val halfTaps = SINC_TAPS / 2 // 6 -> offsets -5..+6
        val table = FloatArray((SINC_PHASES + 1) * SINC_TAPS)
        for (p in 0..SINC_PHASES) {
            val frac = p.toDouble() / SINC_PHASES.toDouble()
            var sum = 0.0
            val base = p * SINC_TAPS
            for (k in 0 until SINC_TAPS) {
                val tapOffset = (k - (halfTaps - 1)).toDouble()
                val x = tapOffset - frac
                val sinc = if (abs(x) < 1e-8) 1.0 else {
                    val px = PI * x
                    sin(px) / px
                }
                val norm = (x + halfTaps) / SINC_TAPS.toDouble()
                // 4-term Blackman-Harris window (-92 dB stopband attenuation)
                val win = if (norm <= 0.0 || norm >= 1.0) {
                    0.0
                } else {
                    0.35875 -
                        0.48829 * cos(2.0 * PI * norm) +
                        0.14128 * cos(4.0 * PI * norm) -
                        0.01168 * cos(6.0 * PI * norm)
                }
                val coeff = sinc * win
                table[base + k] = coeff.toFloat()
                sum += coeff
            }
            if (abs(sum) > 1e-9) {
                val inv = (1.0 / sum).toFloat()
                for (k in 0 until SINC_TAPS) {
                    table[base + k] *= inv
                }
            }
        }
        sincTable = table
    }

    private fun readInputToChunk(inputBuffer: ByteBuffer, framesIn: Int) {
        val c = channels
        val totalSamples = framesIn * c
        ensureInputChunkCapacity(totalSamples)
        val dst = inputChunkFloat

        if (isFloatEncoding) {
            inputBuffer.asFloatBuffer().get(dst, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + totalSamples * 4)
        } else {
            ensureShortScratch(totalSamples)
            val shorts = scratchShorts
            inputBuffer.asShortBuffer().get(shorts, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + totalSamples * 2)
            val invShort = 1f / 32768f
            for (i in 0 until totalSamples) {
                dst[i] = shorts[i] * invShort
            }
        }
    }

    private fun processChunk(framesIn: Int, endOfStream: Boolean) {
        val c = channels
        val voc = vocoder ?: return

        activeTempo = smoothStep(activeTempo, targetTempo, framesIn.coerceAtLeast(256))
        activePitchFactor = smoothStep(activePitchFactor, targetPitchFactor, framesIn.coerceAtLeast(256))
        val stretchRatio = (activeTempo / activePitchFactor).toDouble().coerceIn(0.125, 4.5)
        val targetStretch = (targetTempo / targetPitchFactor).toDouble().coerceIn(0.125, 4.5)
        val isVarispeedOnly = abs(stretchRatio - 1.0) < 0.002 && abs(targetStretch - 1.0) < 0.002

        if (isVarispeedOnly && !voc.hasBufferedState()) {
            if (vocBridgeActive) {
                val splitFrame = vocBridgeStartOffset + vocBridgeEmitted
                val remBridge = vocBridgeTotalFrames - splitFrame
                if (remBridge > 0) {
                    pushFloatSliceToResampler(vocBridgeData, splitFrame * c, remBridge)
                }
                vocBridgeActive = false
                vocBridgeStartOffset = 0
                vocBridgeEmitted = 0
                vocBridgeTotalFrames = 0
                bridgeBlendFrames = 0
            }
            // Direct Sinc varispeed path (no phase vocoder needed when tempo/pitch == 1.0)
            if (framesIn > 0) {
                recordBypassHistoryFromFloat(inputChunkFloat, framesIn)
                pushFloatSliceToResampler(inputChunkFloat, 0, framesIn)
            }
            resampleToOutput(activePitchFactor.toDouble(), endOfStream = endOfStream)
            return
        }

        if (isVarispeedOnly && voc.hasBufferedState()) {
            // Drain all remaining vocoder + unconsumed tail frames with smooth crossfade into varispeed
            drainVocoderIntoResampler(voc, stretchRatio = 1.0, endOfStream = false)
            drainVocoderTailIntoResampler(voc)
            if (framesIn > 0) {
                recordBypassHistoryFromFloat(inputChunkFloat, framesIn)
                pushFloatSliceToResampler(inputChunkFloat, 0, framesIn)
            }
            resampleToOutput(activePitchFactor.toDouble(), endOfStream = endOfStream)
            return
        }

        if (!voc.hasBufferedState()) {
            if (!vocBridgeActive) {
                vocBridgeActive = true
                val hist = bypassHistoryFrames.coerceAtMost(bypassHistoryCapacity)
                ensureVocBridgeCapacity(hist + framesIn + 64)
                if (hist > 0) {
                    System.arraycopy(bypassHistoryFloat, 0, vocBridgeData, 0, hist * c)
                }
                vocBridgeStartOffset = hist
                vocBridgeEmitted = 0
                vocBridgeTotalFrames = hist
                bypassHistoryFrames = 0
                bridgeBlendFrames = 0
            }

            if (framesIn > 0) {
                ensureVocBridgeCapacity(vocBridgeTotalFrames + framesIn + 64)
                System.arraycopy(inputChunkFloat, 0, vocBridgeData, vocBridgeTotalFrames * c, framesIn * c)
                vocBridgeTotalFrames += framesIn
            }

            val splitFrame = vocBridgeStartOffset + vocBridgeEmitted
            val availableForVocoder = vocBridgeTotalFrames - splitFrame
            val neededForVocoder = voc.minInputFramesAfterHistoryForImmediateOutput(
                max(stretchRatio, targetStretch)
            )

            if (availableForVocoder >= neededForVocoder) {
                val blendKeep = minOf(BRIDGE_BLEND_FRAMES, availableForVocoder)
                if (blendKeep > 0) {
                    if (bridgeBlendTail.size < blendKeep * c) {
                        bridgeBlendTail = FloatArray(blendKeep * c)
                    }
                    System.arraycopy(vocBridgeData, splitFrame * c, bridgeBlendTail, 0, blendKeep * c)
                    bridgeBlendFrames = blendKeep
                }
                voc.seedFromCombinedWindow(vocBridgeData, splitFrame, vocBridgeTotalFrames)
                vocBridgeActive = false
                vocBridgeStartOffset = 0
                vocBridgeEmitted = 0
                vocBridgeTotalFrames = 0
                drainVocoderIntoResampler(voc, stretchRatio, endOfStream)
                if (endOfStream) {
                    resampleToOutput(activePitchFactor.toDouble(), endOfStream = true)
                }
                return
            }

            if (endOfStream) {
                if (availableForVocoder > 512) {
                    voc.seedFromCombinedWindow(vocBridgeData, splitFrame, vocBridgeTotalFrames)
                    vocBridgeActive = false
                    vocBridgeStartOffset = 0
                    vocBridgeEmitted = 0
                    vocBridgeTotalFrames = 0
                    drainVocoderIntoResampler(voc, stretchRatio, endOfStream = true)
                } else {
                    if (availableForVocoder > 0) {
                        pushFloatSliceToResampler(vocBridgeData, splitFrame * c, availableForVocoder)
                    }
                    vocBridgeActive = false
                    vocBridgeStartOffset = 0
                    vocBridgeEmitted = 0
                    vocBridgeTotalFrames = 0
                }
                resampleToOutput(activePitchFactor.toDouble(), endOfStream = true)
                return
            }

            // Keep AudioTrack fed while reserving 25% of each chunk so lookahead reliably reaches neededForVocoder
            if (framesIn > 0 && availableForVocoder > 0) {
                val reserveCount = maxOf(1, framesIn / 4)
                val emitCount = minOf(availableForVocoder, (framesIn - reserveCount).coerceAtLeast(0))
                if (emitCount > 0) {
                    pushFloatSliceToResampler(vocBridgeData, splitFrame * c, emitCount)
                    vocBridgeEmitted += emitCount
                    resampleToOutput(activePitchFactor.toDouble(), endOfStream = false)
                }
            }
            return
        }

        if (framesIn > 0) {
            voc.appendInputFrames(inputChunkFloat, framesIn)
        }

        drainVocoderIntoResampler(voc, stretchRatio, endOfStream)
        if (endOfStream) {
            resampleToOutput(activePitchFactor.toDouble(), endOfStream = true)
        }
    }

    private fun pushFloatSliceToResampler(srcInterleaved: FloatArray, srcSampleOffset: Int, frameCount: Int) {
        if (frameCount <= 0) return
        val c = channels
        ensureResampCapacity(resampInFrames + frameCount + 8)
        System.arraycopy(srcInterleaved, srcSampleOffset, resampInData, resampInFrames * c, frameCount * c)
        if (activePitchFactor > 1.005f) {
            applyAntiAliasLowPass(resampInFrames * c, frameCount, activePitchFactor)
        } else if (lpConfiguredCutoff > 0f && lpConfiguredCutoff < sampleRate * 0.46f) {
            // Smoothly open LP cutoff to near-Nyquist instead of wiping biquad delay state mid-stream
            applyAntiAliasLowPass(resampInFrames * c, frameCount, 1.0f)
        }
        resampInFrames += frameCount
    }

    private fun drainVocoderIntoResampler(
        voc: PhaseLockedVocoder,
        stretchRatio: Double,
        endOfStream: Boolean
    ) {
        val c = channels
        val mode = qualityMode
        val chunkFrames = 2048

        while (true) {
            val currentStretch = (activeTempo / activePitchFactor).toDouble().coerceIn(0.125, 4.5)

            ensureResampCapacity(resampInFrames + chunkFrames + 8)
            val produced = voc.process(
                stretchRatio = if (abs(stretchRatio - 1.0) < 0.002) 1.0 else currentStretch,
                qualityMode = mode,
                endOfStream = endOfStream,
                dstInterleaved = resampInData,
                dstOffsetFrames = resampInFrames,
                maxOutFrames = chunkFrames,
                pitchFactor = activePitchFactor,
                preserveFormants = preserveFormants
            )
            if (produced <= 0) break
            activeTempo = smoothStep(activeTempo, targetTempo, produced)
            activePitchFactor = smoothStep(activePitchFactor, targetPitchFactor, produced)

            if (bridgeBlendFrames > 0) {
                val blendN = minOf(bridgeBlendFrames, produced)
                val baseSample = resampInFrames * c
                val blendLut = BRIDGE_BLEND_LUT
                if (blendN == BRIDGE_BLEND_FRAMES) {
                    for (i in 0 until blendN) {
                        val alpha = blendLut[i]
                        val invA = 1f - alpha
                        val sOff = baseSample + i * c
                        val bOff = i * c
                        for (ch in 0 until c) {
                            resampInData[sOff + ch] = bridgeBlendTail[bOff + ch] * alpha + resampInData[sOff + ch] * invA
                        }
                    }
                } else {
                    for (i in 0 until blendN) {
                        val alpha = blendLut[(i * BRIDGE_BLEND_FRAMES) / blendN]
                        val invA = 1f - alpha
                        val sOff = baseSample + i * c
                        val bOff = i * c
                        for (ch in 0 until c) {
                            resampInData[sOff + ch] = bridgeBlendTail[bOff + ch] * alpha + resampInData[sOff + ch] * invA
                        }
                    }
                }
                bridgeBlendFrames = 0
            }

            if (activePitchFactor > 1.005f) {
                applyAntiAliasLowPass(resampInFrames * c, produced, activePitchFactor)
            } else if (lpConfiguredCutoff > 0f && lpConfiguredCutoff < sampleRate * 0.46f) {
                applyAntiAliasLowPass(resampInFrames * c, produced, 1.0f)
            }
            resampInFrames += produced
            resampleToOutput(activePitchFactor.toDouble(), endOfStream = false)
        }
    }

    private fun drainVocoderTailIntoResampler(voc: PhaseLockedVocoder) {
        val c = channels
        val chunkFrames = 2048
        while (voc.hasBufferedState()) {
            ensureResampCapacity(resampInFrames + chunkFrames + 8)
            val drained = voc.drainTailForSeamlessExit(
                dstInterleaved = resampInData,
                dstOffsetFrames = resampInFrames,
                maxOutFrames = chunkFrames
            )
            if (drained <= 0) break
            if (activePitchFactor > 1.005f) {
                applyAntiAliasLowPass(resampInFrames * c, drained, activePitchFactor)
            } else if (lpConfiguredCutoff > 0f && lpConfiguredCutoff < sampleRate * 0.46f) {
                applyAntiAliasLowPass(resampInFrames * c, drained, 1.0f)
            }
            resampInFrames += drained
            resampleToOutput(activePitchFactor.toDouble(), endOfStream = false)
        }
    }

    private fun drainActiveStateWithoutZeroPadding(framesIn: Int) {
        val c = channels
        val voc = vocoder
        if (vocBridgeActive) {
            val splitFrame = vocBridgeStartOffset + vocBridgeEmitted
            val remBridge = vocBridgeTotalFrames - splitFrame
            if (remBridge > 0) {
                pushFloatSliceToResampler(vocBridgeData, splitFrame * c, remBridge)
            }
            vocBridgeActive = false
            vocBridgeStartOffset = 0
            vocBridgeEmitted = 0
            vocBridgeTotalFrames = 0
            bridgeBlendFrames = 0
        }
        if (voc != null && voc.hasBufferedState()) {
            drainVocoderIntoResampler(voc, stretchRatio = 1.0, endOfStream = false)
            drainVocoderTailIntoResampler(voc)
        }
        if (framesIn > 0) {
            pushFloatSliceToResampler(inputChunkFloat, 0, framesIn)
        }
        resampleToOutput(1.0, endOfStream = false)
        // Also emit any final residual resampler frames cleanly without padding zeros
        val startIdx = resampPhase.roundToInt().coerceAtLeast(SINC_LEAD_FRAMES)
        val tailFrames = resampInFrames - startIdx
        if (tailFrames > 0) {
            ensureOutCapacity(outFrames + tailFrames)
            System.arraycopy(resampInData, startIdx * c, outFloatData, outFrames * c, tailFrames * c)
            outFrames += tailFrames
            resampPhase = resampInFrames.toDouble()
        }
    }

    private fun resampleToOutput(stride: Double, endOfStream: Boolean) {
        val c = channels
        if (endOfStream && resampInFrames > SINC_LEAD_FRAMES) {
            ensureResampCapacity(resampInFrames + SINC_RIGHT_PAD)
            val lastFrameIdx = (resampInFrames - 1) * c
            for (p in 0 until SINC_RIGHT_PAD) {
                val dst = (resampInFrames + p) * c
                for (ch in 0 until c) {
                    resampInData[dst + ch] = resampInData[lastFrameIdx + ch]
                }
            }
            resampInFrames += SINC_RIGHT_PAD
        }

        val maxReadableIndex = resampInFrames - SINC_RIGHT_PAD
        if (maxReadableIndex < SINC_LEAD_FRAMES) return

        val srcArr = resampInData
        if (abs(stride - 1.0) < 0.0005 && abs(resampPhase - resampPhase.roundToInt()) < 0.001) {
            val startIdx = resampPhase.roundToInt().coerceAtLeast(SINC_LEAD_FRAMES)
            val copyFrames = maxReadableIndex - startIdx + 1
            if (copyFrames > 0) {
                ensureOutCapacity(outFrames + copyFrames)
                System.arraycopy(srcArr, startIdx * c, outFloatData, outFrames * c, copyFrames * c)
                outFrames += copyFrames
                resampPhase = (startIdx + copyFrames).toDouble()
            }
        } else {
            val estOut = ((maxReadableIndex - resampPhase) / stride).toInt().coerceAtLeast(0) + 8
            ensureOutCapacity(outFrames + estOut)
            val dstArr = outFloatData
            val table = sincTable
            var phase = resampPhase
            var outIdx = outFrames

            if (c == 2) {
                while (phase <= maxReadableIndex.toDouble()) {
                    val idx = phase.toInt()
                    val phasePos = (phase - idx) * SINC_PHASES
                    val p0 = phasePos.toInt().coerceIn(0, SINC_PHASES - 1)
                    val pAlpha = (phasePos - p0).toFloat()
                    val tBase0 = p0 * 12
                    val tBase1 = tBase0 + 12

                    val f0 = (idx - 5) * 2
                    val f1 = (idx - 4) * 2
                    val f2 = (idx - 3) * 2
                    val f3 = (idx - 2) * 2
                    val f4 = (idx - 1) * 2
                    val f5 = idx * 2
                    val f6 = (idx + 1) * 2
                    val f7 = (idx + 2) * 2
                    val f8 = (idx + 3) * 2
                    val f9 = (idx + 4) * 2
                    val f10 = (idx + 5) * 2
                    val f11 = (idx + 6) * 2

                    val c0 = table[tBase0] + pAlpha * (table[tBase1] - table[tBase0])
                    val c1 = table[tBase0 + 1] + pAlpha * (table[tBase1 + 1] - table[tBase0 + 1])
                    val c2 = table[tBase0 + 2] + pAlpha * (table[tBase1 + 2] - table[tBase0 + 2])
                    val c3 = table[tBase0 + 3] + pAlpha * (table[tBase1 + 3] - table[tBase0 + 3])
                    val c4 = table[tBase0 + 4] + pAlpha * (table[tBase1 + 4] - table[tBase0 + 4])
                    val c5 = table[tBase0 + 5] + pAlpha * (table[tBase1 + 5] - table[tBase0 + 5])
                    val c6 = table[tBase0 + 6] + pAlpha * (table[tBase1 + 6] - table[tBase0 + 6])
                    val c7 = table[tBase0 + 7] + pAlpha * (table[tBase1 + 7] - table[tBase0 + 7])
                    val c8 = table[tBase0 + 8] + pAlpha * (table[tBase1 + 8] - table[tBase0 + 8])
                    val c9 = table[tBase0 + 9] + pAlpha * (table[tBase1 + 9] - table[tBase0 + 9])
                    val c10 = table[tBase0 + 10] + pAlpha * (table[tBase1 + 10] - table[tBase0 + 10])
                    val c11 = table[tBase0 + 11] + pAlpha * (table[tBase1 + 11] - table[tBase0 + 11])

                    val dst = outIdx * 2
                    dstArr[dst] =
                        srcArr[f0] * c0 + srcArr[f1] * c1 + srcArr[f2] * c2 + srcArr[f3] * c3 +
                        srcArr[f4] * c4 + srcArr[f5] * c5 + srcArr[f6] * c6 + srcArr[f7] * c7 +
                        srcArr[f8] * c8 + srcArr[f9] * c9 + srcArr[f10] * c10 + srcArr[f11] * c11

                    dstArr[dst + 1] =
                        srcArr[f0 + 1] * c0 + srcArr[f1 + 1] * c1 + srcArr[f2 + 1] * c2 + srcArr[f3 + 1] * c3 +
                        srcArr[f4 + 1] * c4 + srcArr[f5 + 1] * c5 + srcArr[f6 + 1] * c6 + srcArr[f7 + 1] * c7 +
                        srcArr[f8 + 1] * c8 + srcArr[f9 + 1] * c9 + srcArr[f10 + 1] * c10 + srcArr[f11 + 1] * c11

                    outIdx++
                    phase += stride
                }
            } else {
                while (phase <= maxReadableIndex.toDouble()) {
                    val idx = phase.toInt()
                    val phasePos = (phase - idx) * SINC_PHASES
                    val p0 = phasePos.toInt().coerceIn(0, SINC_PHASES - 1)
                    val pAlpha = (phasePos - p0).toFloat()
                    val tBase0 = p0 * SINC_TAPS
                    val tBase1 = tBase0 + SINC_TAPS
                    val dst = outIdx * c
                    val baseFrame = (idx - SINC_LEAD_FRAMES) * c

                    for (ch in 0 until c) {
                        var sum = 0f
                        for (k in 0 until SINC_TAPS) {
                            val w = table[tBase0 + k] + pAlpha * (table[tBase1 + k] - table[tBase0 + k])
                            sum += srcArr[baseFrame + k * c + ch] * w
                        }
                        dstArr[dst + ch] = sum
                    }
                    outIdx++
                    phase += stride
                }
            }
            outFrames = outIdx
            resampPhase = phase
        }

        val keepFrom = (resampPhase.toInt() - SINC_LEAD_FRAMES).coerceAtLeast(0)
        if (keepFrom > 0) {
            val remaining = resampInFrames - keepFrom
            if (remaining > 0) {
                System.arraycopy(resampInData, keepFrom * c, resampInData, 0, remaining * c)
            }
            resampInFrames = max(0, remaining)
            resampPhase -= keepFrom
        }
    }

    private fun applyAntiAliasLowPass(startOffset: Int, frameCount: Int, pitchFactor: Float) {
        val safePitch = max(1.0f, pitchFactor)
        val cutoff = (if (safePitch <= 1.01f) sampleRate * 0.47f else (0.44f * sampleRate / safePitch))
            .coerceIn(1000f, sampleRate * 0.47f)
        if (abs(cutoff - lpConfiguredCutoff) > 45f) {
            val w0 = 2.0 * PI * cutoff / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / sqrt(2.0)
            val a0 = 1.0 + alpha
            lpB0 = ((1.0 - cosW0) * 0.5 / a0).toFloat()
            lpB1 = ((1.0 - cosW0) / a0).toFloat()
            lpB2 = lpB0
            lpA1 = (-2.0 * cosW0 / a0).toFloat()
            lpA2 = ((1.0 - alpha) / a0).toFloat()
            lpConfiguredCutoff = cutoff
        }

        val wetLp = ((safePitch - 1.0f) / 0.05f).coerceIn(0f, 1f)
        val dryLp = 1f - wetLp
        val c = channels
        val buf = resampInData
        val b0 = lpB0; val b1 = lpB1; val b2 = lpB2; val a1 = lpA1; val a2 = lpA2
        for (f in 0 until frameCount) {
            val idx = startOffset + f * c
            for (ch in 0 until c) {
                val x0 = buf[idx + ch]
                val y1 = b0 * x0 + b1 * lp1X1[ch] + b2 * lp1X2[ch] - a1 * lp1Y1[ch] - a2 * lp1Y2[ch]
                lp1X2[ch] = lp1X1[ch]
                lp1X1[ch] = x0
                lp1Y2[ch] = lp1Y1[ch]
                lp1Y1[ch] = y1

                val y2 = b0 * y1 + b1 * lp2X1[ch] + b2 * lp2X2[ch] - a1 * lp2Y1[ch] - a2 * lp2Y2[ch]
                lp2X2[ch] = lp2X1[ch]
                lp2X1[ch] = y1
                lp2Y2[ch] = lp2Y1[ch]
                lp2Y1[ch] = y2
                buf[idx + ch] = x0 * dryLp + y2 * wetLp
            }
        }
    }

    private fun emitOutputBuffer() {
        if (outFrames <= 0) return
        val byteCount = outFrames * bytesPerFrame
        val outBuffer = replaceOutputBuffer(byteCount)
        val totalSamples = outFrames * channels
        val outArr = outFloatData

        if (isFloatEncoding) {
            ensureFloatScratch(totalSamples)
            val floats = scratchFloats
            for (i in 0 until totalSamples) {
                floats[i] = softProtectPeak(outArr[i])
            }
            outBuffer.asFloatBuffer().put(floats, 0, totalSamples)
            outBuffer.position(0)
            outBuffer.limit(byteCount)
        } else if (ditherEnabled) {
            ensureShortScratch(totalSamples)
            val shorts = scratchShorts
            var seed = ditherSeed
            for (i in 0 until totalSamples) {
                // Inline 1-LSB Triangular PDF (TPDF) dither eliminates quantization grain
                seed = seed xor (seed shl 13)
                seed = seed xor (seed ushr 17)
                seed = seed xor (seed shl 5)
                val u1 = (seed and 0xFFFF) * (1f / 65536f)
                val u2 = ((seed ushr 16) and 0xFFFF) * (1f / 65536f)
                val tpdf = u1 - u2
                val protectedSample = softProtectPeak(outArr[i])
                val scaled = protectedSample * 32767f + tpdf
                shorts[i] = scaled.roundToInt().coerceIn(-32768, 32767).toShort()
            }
            ditherSeed = seed
            outBuffer.asShortBuffer().put(shorts, 0, totalSamples)
            outBuffer.position(0)
            outBuffer.limit(byteCount)
        } else {
            ensureShortScratch(totalSamples)
            val shorts = scratchShorts
            for (i in 0 until totalSamples) {
                val scaled = outArr[i].coerceIn(-1f, 1f) * 32767f
                shorts[i] = scaled.roundToInt().coerceIn(-32768, 32767).toShort()
            }
            outBuffer.asShortBuffer().put(shorts, 0, totalSamples)
            outBuffer.position(0)
            outBuffer.limit(byteCount)
        }
        outFrames = 0
    }

    private fun softProtectPeak(x: Float): Float {
        if (abs(x) <= 0.94f) return x
        return when {
            x > 0.94f -> 0.94f + 0.06f * ((x - 0.94f) / (1f + (x - 0.94f)))
            else -> -0.94f - 0.06f * ((-x - 0.94f) / (1f + (-x - 0.94f)))
        }.coerceIn(-1f, 1f)
    }

    private fun smoothStep(current: Float, target: Float, frameCount: Int): Float {
        val diff = target - current
        if (abs(diff) < 0.0015f) return target
        val alpha = if (frameCount == lastSmoothFrames) {
            lastSmoothAlpha
        } else {
            val computed = (1.0 - exp(-frameCount.toDouble() / (sampleRate * 0.018)))
                .toFloat()
                .coerceIn(0.05f, 0.55f)
            lastSmoothFrames = frameCount
            lastSmoothAlpha = computed
            computed
        }
        return current + diff * alpha
    }

    private fun recordBypassHistoryFromByteBuffer(src: ByteBuffer, framesIn: Int) {
        val cap = bypassHistoryCapacity
        if (cap <= 0 || framesIn <= 0) return
        val c = channels
        val keep = minOf(cap, framesIn)
        val skipFrames = framesIn - keep
        val total = keep * c
        ensureInputChunkCapacity(total)
        val origPos = src.position()
        if (isFloatEncoding) {
            src.position(origPos + skipFrames * c * 4)
            src.asFloatBuffer().get(inputChunkFloat, 0, total)
        } else {
            src.position(origPos + skipFrames * c * 2)
            ensureShortScratch(total)
            src.asShortBuffer().get(scratchShorts, 0, total)
            val invShort = 1f / 32768f
            for (i in 0 until total) {
                inputChunkFloat[i] = scratchShorts[i] * invShort
            }
        }
        src.position(origPos)
        recordBypassHistoryFromFloat(inputChunkFloat, keep)
    }

    private fun recordBypassHistoryFromFloat(srcInterleaved: FloatArray, framesIn: Int) {
        val cap = bypassHistoryCapacity
        if (cap <= 0 || framesIn <= 0) return
        val c = channels
        if (framesIn >= cap) {
            val offset = (framesIn - cap) * c
            System.arraycopy(srcInterleaved, offset, bypassHistoryFloat, 0, cap * c)
            bypassHistoryFrames = cap
            return
        }
        val keepOld = minOf(bypassHistoryFrames, cap - framesIn)
        if (keepOld > 0) {
            val dropOld = bypassHistoryFrames - keepOld
            if (dropOld > 0) {
                System.arraycopy(bypassHistoryFloat, dropOld * c, bypassHistoryFloat, 0, keepOld * c)
            }
        }
        System.arraycopy(srcInterleaved, 0, bypassHistoryFloat, keepOld * c, framesIn * c)
        bypassHistoryFrames = keepOld + framesIn
    }

    private fun ensureInputChunkCapacity(requiredSamples: Int) {
        if (requiredSamples <= inputChunkFloat.size) return
        inputChunkFloat = FloatArray(max(requiredSamples, inputChunkFloat.size * 2))
    }

    private fun ensureVocBridgeCapacity(requiredFrames: Int) {
        val needed = requiredFrames * channels
        if (needed <= vocBridgeData.size) return
        vocBridgeData = vocBridgeData.copyOf(max(needed, vocBridgeData.size * 2))
    }

    private fun ensureResampCapacity(requiredFrames: Int) {
        val needed = requiredFrames * channels
        if (needed <= resampInData.size) return
        val newCap = max(needed, resampInData.size * 2)
        resampInData = resampInData.copyOf(newCap)
    }

    private fun ensureOutCapacity(requiredFrames: Int) {
        val needed = requiredFrames * channels
        if (needed <= outFloatData.size) return
        val newCap = max(needed, outFloatData.size * 2)
        outFloatData = outFloatData.copyOf(newCap)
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
        private const val SINC_TAPS = 12
        private const val SINC_PHASES = 256
        private const val SINC_LEAD_FRAMES = 5
        private const val SINC_RIGHT_PAD = 7
        private const val BRIDGE_BLEND_FRAMES = 384
        private val BRIDGE_BLEND_LUT = FloatArray(BRIDGE_BLEND_FRAMES) { i ->
            (0.5 * (1.0 + cos(PI * i.toDouble() / BRIDGE_BLEND_FRAMES.toDouble()))).toFloat()
        }
    }
}
