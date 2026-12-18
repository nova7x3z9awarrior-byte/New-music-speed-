package com.example.audio

import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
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
 * - Fast-path 1: Zero-CPU pass-through (converted to float) at neutral 100% tempo / 0.00st pitch.
 * - Fast-path 2: Pure 24-tap Kaiser-windowed Sinc varispeed (beta = 9.0, 256 phases) when
 *   tempo / pitchFactor == 1.0 (e.g., Link Tempo & Pitch mode) — zero spectral latency.
 * - Core Time-Stretcher & Pitch-Shifter: Official native C++ **Signalsmith Stretch** engine
 *   (via JNI `libsignalsmith_bridge.so`, 16 KB aligned) with automatic graceful fallback to the
 *   Kotlin [PhaseLockedVocoder] + 24-tap Kaiser Sinc on JVM/host unit test environments.
 * - Output Stage: Always outputs 32-bit IEEE float (`C.ENCODING_PCM_FLOAT`) with zero intermediate
 *   clipping or dithering; [MasteringLimiterAudioProcessor] owns final limiting and TPDF dither.
 */
@OptIn(UnstableApi::class)
class NaturalTimePitchAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetTempo: Float = 1.0f

    @Volatile
    private var targetPitchFactor: Float = 1.0f

    @Volatile
    private var qualityMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END

    @Volatile
    private var preserveFormants: Boolean = true

    @Volatile
    private var formantShiftSemitones: Float = 0.0f

    private var activeTempo: Float = 1.0f
    private var activePitchFactor: Float = 1.0f
    private var activeFormantShiftSemitones: Float = 0.0f

    private var sampleRate = 44100
    private var channels = 2
    private var inputIsFloat = false
    private var inBytesPerFrame = 4
    private var outBytesPerFrame = 8

    // Official native C++ Signalsmith Stretch engine (used when libsignalsmith_bridge.so is loaded)
    private var nativeEngine: SignalsmithNativeEngine? = null
    private var nativeQualityHigh: Boolean = false
    private var nativeInQueue = FloatArray(0)
    private var nativeInFrames = 0
    private var nativeOutScratch = FloatArray(0)
    private var nativeInputDebt = 0.0
    private var nativeActive = false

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

    // Precomputed 24-tap Kaiser-windowed Sinc kernel table: (SINC_PHASES + 1) * SINC_TAPS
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
    @Volatile
    private var inputBytes: Long = 0L
    @Volatile
    private var outputBytes: Long = 0L

    private var bridgeBlendTail = FloatArray(0)
    private var bridgeBlendFrames = 0

    fun setTempo(tempo: Float) {
        targetTempo = tempo.coerceIn(0.25f, 2.0f)
    }

    fun setPitchFactor(pitchFactor: Float) {
        targetPitchFactor = pitchFactor.coerceIn(0.5f, 2.0f)
    }

    fun setPitchSemitones(semitones: Float) {
        val clamped = semitones.coerceIn(-12f, 12f)
        targetPitchFactor = 2.0.pow(clamped / 12.0).toFloat()
    }

    fun setQualityMode(mode: DspQualityMode) {
        qualityMode = mode
    }

    fun setPreserveFormants(enabled: Boolean) {
        preserveFormants = enabled
    }

    fun setFormantShiftSemitones(semitones: Float) {
        formantShiftSemitones = semitones.coerceIn(-12f, 12f)
    }

    fun snapTargetsImmediate() {
        activeTempo = targetTempo
        activePitchFactor = targetPitchFactor
        activeFormantShiftSemitones = formantShiftSemitones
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
        inputIsFloat = encoding == C.ENCODING_PCM_FLOAT
        inBytesPerFrame = channels * if (inputIsFloat) 4 else 2
        outBytesPerFrame = channels * 4

        closeNativeEngine()
        nativeQualityHigh = (qualityMode == DspQualityMode.HIGH_PRECISION)
        if (SignalsmithNativeEngine.isAvailable && channels in 1..8 && sampleRate in 8000..192000) {
            val engine = SignalsmithNativeEngine(
                channels = channels,
                sampleRate = sampleRate,
                highQuality = nativeQualityHigh
            )
            if (engine.isCreated) {
                nativeEngine = engine
            } else {
                engine.close()
            }
        }

        val initialFrames = 16384
        if (nativeEngine == null) {
            val voc = PhaseLockedVocoder(sampleRate, channels)
            vocoder = voc
            bypassHistoryCapacity = voc.fftSize ushr 1
            vocBridgeData = FloatArray(max(initialFrames, voc.fftSize * 6) * channels)
        } else {
            vocoder = null
            bypassHistoryCapacity = 2048
            vocBridgeData = FloatArray(0)
        }
        bypassHistoryFloat = FloatArray(bypassHistoryCapacity * channels)
        bypassHistoryFrames = 0
        buildSincTable()

        inputChunkFloat = FloatArray(initialFrames * channels)
        nativeInQueue = FloatArray(initialFrames * channels)
        nativeOutScratch = FloatArray(8192 * channels)
        resampInData = FloatArray(initialFrames * channels)
        outFloatData = FloatArray(initialFrames * channels)
        bridgeBlendTail = FloatArray(BRIDGE_BLEND_FRAMES * channels)
        bridgeBlendFrames = 0

        scratchShorts = if (inputIsFloat) ShortArray(0) else ShortArray(initialFrames * channels)

        lp1X1 = FloatArray(channels)
        lp1X2 = FloatArray(channels)
        lp1Y1 = FloatArray(channels)
        lp1Y2 = FloatArray(channels)
        lp2X1 = FloatArray(channels)
        lp2X2 = FloatArray(channels)
        lp2Y1 = FloatArray(channels)
        lp2Y2 = FloatArray(channels)
        lpConfiguredCutoff = -1f

        resetInternalState()
        return AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val framesIn = remaining / inBytesPerFrame
        if (framesIn <= 0) return
        val usableInBytes = framesIn * inBytesPerFrame
        val outBytes = framesIn * outBytesPerFrame

        inputBytes += usableInBytes.toLong()

        val isNeutralTarget = abs(targetTempo - 1.0f) < 0.001f &&
            abs(targetPitchFactor - 1.0f) < 0.001f &&
            abs(formantShiftSemitones) < 0.05f
        val isNeutralActive = abs(activeTempo - 1.0f) < 0.002f &&
            abs(activePitchFactor - 1.0f) < 0.002f &&
            abs(activeFormantShiftSemitones) < 0.05f
        val voc = vocoder

        if (isNeutralTarget && isNeutralActive) {
            val hasBuffered = (voc?.hasBufferedState() == true) ||
                nativeActive ||
                nativeInFrames > 0 ||
                vocBridgeActive ||
                resampInFrames > SINC_LEAD_FRAMES ||
                outFrames > 0
            if (!hasBuffered) {
                val outBuffer = replaceOutputBuffer(outBytes)
                if (inputIsFloat) {
                    val oldLimit = inputBuffer.limit()
                    inputBuffer.limit(inputBuffer.position() + usableInBytes)
                    recordBypassHistoryFromByteBuffer(inputBuffer, framesIn)
                    outBuffer.put(inputBuffer)
                    inputBuffer.limit(oldLimit)
                    outBuffer.flip()
                } else {
                    readInputToChunk(inputBuffer, framesIn)
                    recordBypassHistoryFromFloat(inputChunkFloat, framesIn)
                    outBuffer.asFloatBuffer().put(inputChunkFloat, 0, framesIn * channels)
                    outBuffer.position(0)
                    outBuffer.limit(outBytes)
                }
                outputBytes += outBytes.toLong()
                return
            }

            // Returning to neutral mid-track: drain existing audio without zero-padding dips
            activeTempo = 1.0f
            activePitchFactor = 1.0f
            activeFormantShiftSemitones = 0.0f
            readInputToChunk(inputBuffer, framesIn)
            if (nativeActive || nativeInFrames > 0) {
                drainNativeToOutput(endOfStream = false, forceFlushAll = true)
                ensureOutCapacity(outFrames + framesIn)
                System.arraycopy(inputChunkFloat, 0, outFloatData, outFrames * channels, framesIn * channels)
                outFrames += framesIn
            } else {
                drainActiveStateWithoutZeroPadding(framesIn)
            }
            emitOutputBuffer()
            resetInternalState()
            recordBypassHistoryFromFloat(inputChunkFloat, framesIn)
            return
        }

        readInputToChunk(inputBuffer, framesIn)
        processChunk(framesIn, endOfStream = false)
        emitOutputBuffer()
    }

    override fun onQueueEndOfStream() {
        processChunk(framesIn = 0, endOfStream = true)
        emitOutputBuffer()
    }

    override fun onFlush() {
        resetInternalState()
        bypassHistoryFrames = 0
        inputBytes = 0L
        outputBytes = 0L
    }

    override fun onReset() {
        resetInternalState()
        closeNativeEngine()
        vocoder = null
        bypassHistoryFloat = FloatArray(0)
        bypassHistoryFrames = 0
        bypassHistoryCapacity = 0
        vocBridgeData = FloatArray(0)
        inputChunkFloat = FloatArray(0)
        nativeInQueue = FloatArray(0)
        nativeOutScratch = FloatArray(0)
        resampInData = FloatArray(0)
        outFloatData = FloatArray(0)
        scratchShorts = ShortArray(0)
        sincTable = FloatArray(0)
        lp1X1 = FloatArray(0)
        lp1X2 = FloatArray(0)
        lp1Y1 = FloatArray(0)
        lp1Y2 = FloatArray(0)
        lp2X1 = FloatArray(0)
        lp2X2 = FloatArray(0)
        lp2Y1 = FloatArray(0)
        lp2Y2 = FloatArray(0)
        inputBytes = 0L
        outputBytes = 0L
    }

    private fun closeNativeEngine() {
        nativeEngine?.close()
        nativeEngine = null
        nativeActive = false
        nativeInFrames = 0
        nativeInputDebt = 0.0
    }

    private fun resetInternalState() {
        nativeEngine?.reset()
        nativeActive = false
        nativeInFrames = 0
        nativeInputDebt = 0.0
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
        activeFormantShiftSemitones = formantShiftSemitones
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
        sincTable = KaiserSinc.buildTable(
            taps = SINC_TAPS,
            phases = SINC_PHASES,
            beta = KaiserSinc.DEFAULT_BETA,
            cutoffRatio = 0.96
        )
    }

    private fun readInputToChunk(inputBuffer: ByteBuffer, framesIn: Int) {
        val c = channels
        val totalSamples = framesIn * c
        ensureInputChunkCapacity(totalSamples)
        val dst = inputChunkFloat

        if (inputIsFloat) {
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

    private fun ensureVocoderFallback(): PhaseLockedVocoder {
        vocoder?.let { return it }
        val voc = PhaseLockedVocoder(sampleRate, channels)
        vocoder = voc
        if (vocBridgeData.isEmpty()) {
            vocBridgeData = FloatArray(max(16384, voc.fftSize * 6) * channels)
        }
        return voc
    }

    private fun processChunk(framesIn: Int, endOfStream: Boolean) {
        val c = channels

        activeTempo = smoothStep(activeTempo, targetTempo, framesIn.coerceAtLeast(256))
        activePitchFactor = smoothStep(activePitchFactor, targetPitchFactor, framesIn.coerceAtLeast(256))
        activeFormantShiftSemitones = smoothStep(activeFormantShiftSemitones, formantShiftSemitones, framesIn.coerceAtLeast(256))
        val stretchRatio = (activeTempo / activePitchFactor).toDouble().coerceIn(0.125, 4.5)
        val targetStretch = (targetTempo / targetPitchFactor).toDouble().coerceIn(0.125, 4.5)
        val hasFormantShift = abs(formantShiftSemitones) >= 0.05f || abs(activeFormantShiftSemitones) >= 0.05f
        val isVarispeedOnly = abs(stretchRatio - 1.0) < 0.002 && abs(targetStretch - 1.0) < 0.002 && !hasFormantShift

        // Prefer genuine native C++ Signalsmith Stretch when loaded and independent tempo/pitch or formant shift is active
        val wantHigh = (qualityMode == DspQualityMode.HIGH_PRECISION)
        if (SignalsmithNativeEngine.isAvailable && (!isVarispeedOnly || nativeActive)) {
            if (nativeEngine == null || nativeQualityHigh != wantHigh) {
                if (nativeActive || nativeInFrames > 0) {
                    drainNativeToOutput(endOfStream = false, forceFlushAll = true)
                }
                closeNativeEngine()
                nativeQualityHigh = wantHigh
                val rebuilt = SignalsmithNativeEngine(channels, sampleRate, wantHigh)
                if (rebuilt.isCreated) {
                    nativeEngine = rebuilt
                } else {
                    rebuilt.close()
                }
            }
        }

        val native = nativeEngine
        if (native != null && native.isCreated && (!isVarispeedOnly || nativeActive)) {
            if (isVarispeedOnly && nativeActive) {
                if (framesIn > 0) {
                    appendNativeInput(inputChunkFloat, framesIn)
                }
                drainNativeToOutput(endOfStream = endOfStream, forceFlushAll = true)
                nativeActive = false
                native.reset()
                nativeInputDebt = 0.0
                return
            }

            if (!nativeActive) {
                nativeActive = true
                native.reset()
                nativeInputDebt = 0.0
                // Pre-roll recent bypass history into Signalsmith so transition is click-free
                val hist = bypassHistoryFrames.coerceAtMost(bypassHistoryCapacity)
                if (hist > 0) {
                    native.seekInterleaved(bypassHistoryFloat, hist, activeTempo.toDouble())
                    bypassHistoryFrames = 0
                }
            }

            native.setParams(
                pitchFactor = activePitchFactor,
                preserveFormants = preserveFormants,
                formantShiftSemitones = activeFormantShiftSemitones,
                tonalityLimitHz = SignalsmithNativeEngine.DEFAULT_TONALITY_LIMIT_HZ
            )
            if (framesIn > 0) {
                appendNativeInput(inputChunkFloat, framesIn)
            }
            drainNativeToOutput(endOfStream = endOfStream, forceFlushAll = false)
            return
        }

        val voc = ensureVocoderFallback()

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
            // Direct 24-tap Kaiser Sinc varispeed path (zero spectral latency when tempo/pitch == 1.0)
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

            // Keep AudioTrack well-fed (~75%+ output rate) while lookahead accumulates
            if (framesIn > 0 && availableForVocoder > 0) {
                val emitCount = minOf(
                    availableForVocoder,
                    maxOf((framesIn * 3) / 4, minOf(framesIn, 256))
                )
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
            activeTempo = smoothStep(activeTempo, targetTempo, 512)
            activePitchFactor = smoothStep(activePitchFactor, targetPitchFactor, 512)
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

            if (bridgeBlendFrames > 0) {
                val blendN = minOf(bridgeBlendFrames, produced)
                val baseSample = resampInFrames * c
                for (i in 0 until blendN) {
                    val alpha = 0.5f * (1f + cos(PI * i.toDouble() / blendN.toDouble()).toFloat())
                    val invA = 1f - alpha
                    val sOff = baseSample + i * c
                    val bOff = i * c
                    for (ch in 0 until c) {
                        resampInData[sOff + ch] = bridgeBlendTail[bOff + ch] * alpha + resampInData[sOff + ch] * invA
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
                    val tBase0 = p0 * SINC_TAPS
                    val tBase1 = tBase0 + SINC_TAPS
                    var baseFrame = (idx - SINC_LEAD_FRAMES) * 2

                    var sumL = 0f
                    var sumR = 0f
                    var k = 0
                    while (k < SINC_TAPS) {
                        val w = table[tBase0 + k] + pAlpha * (table[tBase1 + k] - table[tBase0 + k])
                        sumL += srcArr[baseFrame] * w
                        sumR += srcArr[baseFrame + 1] * w
                        baseFrame += 2
                        k++
                    }
                    val dst = outIdx * 2
                    dstArr[dst] = sumL
                    dstArr[dst + 1] = sumR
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

    private fun appendNativeInput(srcInterleaved: FloatArray, frameCount: Int) {
        if (frameCount <= 0) return
        val c = channels
        val needed = (nativeInFrames + frameCount) * c
        if (needed > nativeInQueue.size) {
            nativeInQueue = nativeInQueue.copyOf(max(needed, nativeInQueue.size * 2))
        }
        System.arraycopy(srcInterleaved, 0, nativeInQueue, nativeInFrames * c, frameCount * c)
        nativeInFrames += frameCount
    }

    private fun drainNativeToOutput(endOfStream: Boolean, forceFlushAll: Boolean) {
        val native = nativeEngine ?: return
        val c = channels
        val tempo = activeTempo.toDouble().coerceIn(0.25, 2.0)

        if (nativeInFrames > 0) {
            val outCount = ((nativeInFrames - nativeInputDebt) / tempo).toInt().coerceAtLeast(
                if (endOfStream || forceFlushAll) 1 else 0
            )
            if (outCount > 0) {
                val exactIn = outCount * tempo + nativeInputDebt
                val consumeIn = exactIn.toInt().coerceIn(0, nativeInFrames)
                nativeInputDebt = exactIn - consumeIn

                if (nativeOutScratch.size < outCount * c) {
                    nativeOutScratch = FloatArray(max(outCount * c, nativeOutScratch.size * 2))
                }
                val ok = native.processInterleaved(
                    input = nativeInQueue,
                    inputFrames = consumeIn,
                    output = nativeOutScratch,
                    outputFrames = outCount
                )
                if (ok) {
                    ensureOutCapacity(outFrames + outCount)
                    System.arraycopy(nativeOutScratch, 0, outFloatData, outFrames * c, outCount * c)
                    outFrames += outCount
                }
                val remain = nativeInFrames - consumeIn
                if (remain > 0) {
                    System.arraycopy(nativeInQueue, consumeIn * c, nativeInQueue, 0, remain * c)
                }
                nativeInFrames = max(0, remain)
            }
        }

        if (endOfStream || forceFlushAll) {
            val tailFrames = native.outputLatency.coerceIn(0, sampleRate)
            if (tailFrames > 0) {
                if (nativeOutScratch.size < tailFrames * c) {
                    nativeOutScratch = FloatArray(tailFrames * c)
                }
                val flushed = native.flushInterleaved(
                    output = nativeOutScratch,
                    outputFrames = tailFrames,
                    playbackRate = tempo.toFloat()
                )
                if (flushed) {
                    ensureOutCapacity(outFrames + tailFrames)
                    System.arraycopy(nativeOutScratch, 0, outFloatData, outFrames * c, tailFrames * c)
                    outFrames += tailFrames
                }
            }
        }
    }

    private fun emitOutputBuffer() {
        if (outFrames <= 0) return
        val totalSamples = outFrames * channels
        val byteCount = totalSamples * 4
        val outBuffer = replaceOutputBuffer(byteCount)
        val outArr = outFloatData
        for (i in 0 until totalSamples) {
            val v = outArr[i]
            if (!v.isFinite()) outArr[i] = 0f
        }
        outBuffer.asFloatBuffer().put(outArr, 0, totalSamples)
        outBuffer.position(0)
        outBuffer.limit(byteCount)
        outputBytes += byteCount.toLong()
        outFrames = 0
    }

    private fun smoothStep(current: Float, target: Float, frameCount: Int): Float {
        val diff = target - current
        if (abs(diff) < 0.0015f) return target
        val alpha = (1.0 - exp(-frameCount.toDouble() / (sampleRate * 0.018))).toFloat().coerceIn(0.05f, 0.55f)
        return current + diff * alpha
    }

    private fun recordBypassHistoryFromByteBuffer(src: ByteBuffer, framesIn: Int) {
        val cap = bypassHistoryCapacity
        if (cap <= 0 || framesIn <= 0) return
        val c = channels
        val keep = minOf(cap, framesIn)
        val skipFrames = framesIn - keep
        val dup = src.slice().order(src.order())
        if (inputIsFloat) {
            dup.position(skipFrames * c * 4)
            ensureInputChunkCapacity(keep * c)
            dup.asFloatBuffer().get(inputChunkFloat, 0, keep * c)
        } else {
            dup.position(skipFrames * c * 2)
            val total = keep * c
            ensureInputChunkCapacity(total)
            ensureShortScratch(total)
            dup.asShortBuffer().get(scratchShorts, 0, total)
            val invShort = 1f / 32768f
            for (i in 0 until total) {
                inputChunkFloat[i] = scratchShorts[i] * invShort
            }
        }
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

    companion object {
        private const val SINC_TAPS = KaiserSinc.DEFAULT_TAPS
        private const val SINC_PHASES = KaiserSinc.DEFAULT_PHASES
        private const val SINC_LEAD_FRAMES = SINC_TAPS / 2 - 1 // 11 -> offsets -11..+12
        private const val SINC_RIGHT_PAD = SINC_TAPS / 2 + 1   // 13
        private const val BRIDGE_BLEND_FRAMES = 384
    }
}
