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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time, natural, non-robotic time-stretching & pitch-shifting AudioProcessor.
 *
 * Performance & quality features:
 * - Zero heap allocations in queueInput() (pre-allocated float & bulk I/O scratch arrays)
 * - Incremental sliding-energy WSOLA search with early-exit NCC (>= 0.96f)
 * - Dynamic neutral bypass re-entry (drops to zero-CPU pass-through whenever reset to 100% / 0.00)
 * - Unrolled stereo (2ch) fast paths for Hann overlap-add & Catmull-Rom cubic resampling
 * - Anti-aliasing Butterworth low-pass filter with clean state reset on normal pitch
 * - THREAD_PRIORITY_URGENT_AUDIO elevation on the audio processing thread
 */
@OptIn(UnstableApi::class)
class NaturalTimePitchAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetTempo: Float = 1.0f

    @Volatile
    private var targetPitchFactor: Float = 1.0f

    @Volatile
    private var qualityMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END

    private var activeTempo: Float = 1.0f
    private var activePitchFactor: Float = 1.0f

    private var sampleRate = 44100
    private var channels = 2
    private var isFloatEncoding = false
    private var bytesPerFrame = 4

    private var windowFrames = 1236
    private var hopSynthesis = 618
    private var searchTolerance = 508
    private var hannWindow = FloatArray(0)

    private var inData = FloatArray(0)
    private var monoData = FloatArray(0)
    private var inFrames = 0

    private var overlapTail = FloatArray(0)
    private var hasFirstFrame = false
    private var nominalPos = 0.0
    private var prevBestEndPos = 0

    private var resampInData = FloatArray(0)
    private var resampInFrames = 0
    private var resampPhase = 1.0

    private var lpB0 = 1f
    private var lpB1 = 0f
    private var lpB2 = 0f
    private var lpA1 = 0f
    private var lpA2 = 0f
    private var lpConfiguredCutoff = -1f
    private var lpX1 = FloatArray(0)
    private var lpX2 = FloatArray(0)
    private var lpY1 = FloatArray(0)
    private var lpY2 = FloatArray(0)

    private var outFloatData = FloatArray(0)
    private var outFrames = 0

    private var scratchShorts = ShortArray(0)
    private var scratchFloats = FloatArray(0)

    private var inputBytes: Long = 0L
    private var outputBytes: Long = 0L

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

    fun resetDurationCounters() {
        inputBytes = 0L
        outputBytes = 0L
    }

    fun getMediaDuration(playoutDurationUs: Long): Long {
        val outB = outputBytes
        val inB = inputBytes
        return if (outB >= 4096L && inB > 0L && abs(activeTempo - targetTempo) < 0.015f) {
            Util.scaleLargeTimestamp(playoutDurationUs, inB, outB)
        } else {
            (playoutDurationUs.toDouble() * activeTempo.toDouble()).toLong()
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

        // 28ms Hann window (even frame count for unity 50% overlap-add)
        val rawWin = (sampleRate * 0.028f).roundToInt().coerceAtLeast(256)
        windowFrames = if (rawWin % 2 == 0) rawWin else rawWin + 1
        hopSynthesis = windowFrames / 2
        // 11.5ms search tolerance covers fundamental cycles down to ~87Hz
        searchTolerance = (sampleRate * 0.0115f).roundToInt().coerceAtLeast(64)

        hannWindow = FloatArray(windowFrames) { i ->
            (0.5 * (1.0 - cos(2.0 * PI * i / windowFrames))).toFloat()
        }

        val initialInFrames = max(16384, windowFrames * 10)
        inData = FloatArray(initialInFrames * channels)
        monoData = FloatArray(initialInFrames)
        overlapTail = FloatArray(hopSynthesis * channels)

        val initialResampFrames = max(16384, windowFrames * 8)
        resampInData = FloatArray(initialResampFrames * channels)
        outFloatData = FloatArray(initialResampFrames * channels)

        if (isFloatEncoding) {
            scratchFloats = FloatArray(initialResampFrames * channels)
            scratchShorts = ShortArray(0)
        } else {
            scratchShorts = ShortArray(initialResampFrames * channels)
            scratchFloats = FloatArray(0)
        }

        lpX1 = FloatArray(channels)
        lpX2 = FloatArray(channels)
        lpY1 = FloatArray(channels)
        lpY2 = FloatArray(channels)
        lpConfiguredCutoff = -1f

        resetInternalState()
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return inputAudioFormat != AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val framesIn = remaining / bytesPerFrame
        if (framesIn <= 0) return
        val usableBytes = framesIn * bytesPerFrame

        inputBytes += usableBytes.toLong()

        val isNeutralTarget = abs(targetTempo - 1.0f) < 0.001f && abs(targetPitchFactor - 1.0f) < 0.001f
        val isNeutralActive = abs(activeTempo - 1.0f) < 0.002f && abs(activePitchFactor - 1.0f) < 0.002f

        if (isNeutralTarget && isNeutralActive) {
            if (inFrames == 0 && !hasFirstFrame && outFrames == 0) {
                val outBuffer = replaceOutputBuffer(usableBytes)
                val oldLimit = inputBuffer.limit()
                inputBuffer.limit(inputBuffer.position() + usableBytes)
                outBuffer.put(inputBuffer)
                inputBuffer.limit(oldLimit)
                outBuffer.flip()
                outputBytes += usableBytes.toLong()
                return
            }
            // Returning to neutral mid-track: cleanly drain buffered tail and re-enable zero-CPU bypass
            activeTempo = 1.0f
            activePitchFactor = 1.0f
            ensureInCapacity(inFrames + framesIn)
            readInputFrames(inputBuffer, framesIn)
            processAvailableFrames(endOfStream = true)
            emitOutputBuffer()
            resetInternalState()
            return
        }

        ensureInCapacity(inFrames + framesIn)
        readInputFrames(inputBuffer, framesIn)

        processAvailableFrames(endOfStream = false)
        emitOutputBuffer()
    }

    override fun onQueueEndOfStream() {
        processAvailableFrames(endOfStream = true)
        emitOutputBuffer()
    }

    override fun onFlush() {
        resetInternalState()
        inputBytes = 0L
        outputBytes = 0L
    }

    override fun onReset() {
        resetInternalState()
        inData = FloatArray(0)
        monoData = FloatArray(0)
        overlapTail = FloatArray(0)
        resampInData = FloatArray(0)
        outFloatData = FloatArray(0)
        scratchShorts = ShortArray(0)
        scratchFloats = FloatArray(0)
        hannWindow = FloatArray(0)
        lpX1 = FloatArray(0)
        lpX2 = FloatArray(0)
        lpY1 = FloatArray(0)
        lpY2 = FloatArray(0)
        inputBytes = 0L
        outputBytes = 0L
    }

    private fun resetInternalState() {
        inFrames = 0
        hasFirstFrame = false
        nominalPos = 0.0
        prevBestEndPos = 0
        overlapTail.fill(0f)

        resampInFrames = 1
        if (resampInData.size >= channels) {
            for (c in 0 until channels) resampInData[c] = 0f
        }
        resampPhase = 1.0

        outFrames = 0
        activeTempo = targetTempo
        activePitchFactor = targetPitchFactor
        clearLowPassState()
    }

    private fun clearLowPassState() {
        lpConfiguredCutoff = -1f
        lpX1.fill(0f)
        lpX2.fill(0f)
        lpY1.fill(0f)
        lpY2.fill(0f)
    }

    private fun readInputFrames(inputBuffer: ByteBuffer, framesIn: Int) {
        val c = channels
        val totalSamples = framesIn * c
        val invShort = 1f / 32768f
        val inArr = inData
        val monoArr = monoData
        var baseIdx = inFrames * c

        if (isFloatEncoding) {
            ensureFloatScratch(totalSamples)
            val floats = scratchFloats
            inputBuffer.asFloatBuffer().get(floats, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + totalSamples * 4)

            if (c == 2) {
                var sIdx = 0
                for (f in 0 until framesIn) {
                    val l = floats[sIdx]
                    val r = floats[sIdx + 1]
                    inArr[baseIdx] = l
                    inArr[baseIdx + 1] = r
                    monoArr[inFrames + f] = (l + r) * 0.5f
                    sIdx += 2
                    baseIdx += 2
                }
            } else {
                val invC = 1f / c
                var sIdx = 0
                for (f in 0 until framesIn) {
                    var sum = 0f
                    for (ch in 0 until c) {
                        val v = floats[sIdx++]
                        inArr[baseIdx + ch] = v
                        sum += v
                    }
                    monoArr[inFrames + f] = sum * invC
                    baseIdx += c
                }
            }
        } else {
            ensureShortScratch(totalSamples)
            val shorts = scratchShorts
            inputBuffer.asShortBuffer().get(shorts, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + totalSamples * 2)

            if (c == 2) {
                var sIdx = 0
                for (f in 0 until framesIn) {
                    val l = shorts[sIdx] * invShort
                    val r = shorts[sIdx + 1] * invShort
                    inArr[baseIdx] = l
                    inArr[baseIdx + 1] = r
                    monoArr[inFrames + f] = (l + r) * 0.5f
                    sIdx += 2
                    baseIdx += 2
                }
            } else {
                val invC = 1f / c
                var sIdx = 0
                for (f in 0 until framesIn) {
                    var sum = 0f
                    for (ch in 0 until c) {
                        val v = shorts[sIdx++] * invShort
                        inArr[baseIdx + ch] = v
                        sum += v
                    }
                    monoArr[inFrames + f] = sum * invC
                    baseIdx += c
                }
            }
        }
        inFrames += framesIn
    }

    private fun processAvailableFrames(endOfStream: Boolean) {
        val c = channels
        val hs = hopSynthesis
        val win = windowFrames
        val tol = searchTolerance
        val mode = qualityMode
        val hann = hannWindow

        while (true) {
            activeTempo = smoothStep(activeTempo, targetTempo)
            activePitchFactor = smoothStep(activePitchFactor, targetPitchFactor)

            val stretchRatio = (activeTempo / activePitchFactor).toDouble().coerceIn(0.125, 4.5)
            val nomInt = nominalPos.roundToInt()

            if (!hasFirstFrame) {
                if (inFrames < win) {
                    if (endOfStream && inFrames > 0) {
                        appendDirectToResampler(0, inFrames)
                        inFrames = 0
                    }
                    break
                }
                appendDirectToResampler(0, hs)
                val inArr = inData
                val tailArr = overlapTail
                val tailStart = hs * c
                for (i in 0 until hs) {
                    val w = hann[hs + i]
                    val src = tailStart + i * c
                    val dst = i * c
                    for (ch in 0 until c) {
                        tailArr[dst + ch] = inArr[src + ch] * w
                    }
                }
                hasFirstFrame = true
                prevBestEndPos = hs
                nominalPos = hs * stretchRatio
                continue
            }

            val maxSearchEnd = nomInt + tol + win
            val refEnd = prevBestEndPos + hs
            val neededFrames = max(maxSearchEnd, refEnd) + 2

            if (inFrames < neededFrames) {
                if (endOfStream) {
                    val unreadCount = (inFrames - prevBestEndPos).coerceAtLeast(0)
                    appendOverlapDrainToResampler(prevBestEndPos, unreadCount)
                    inFrames = 0
                }
                break
            }

            val bestStart = if (abs(stretchRatio - 1.0) < 0.002) {
                prevBestEndPos
            } else {
                findBestWsolaOffset(
                    nominalCenter = nomInt,
                    refStart = prevBestEndPos,
                    tol = tol,
                    cmpLen = hs,
                    quality = mode
                )
            }

            ensureResampCapacity(resampInFrames + hs + 4)
            val resampWriteOffset = resampInFrames * c
            val bestBase = bestStart * c
            val nextTailBase = (bestStart + hs) * c
            val inArr = inData
            val tailArr = overlapTail
            val resampArr = resampInData

            if (c == 2) {
                for (i in 0 until hs) {
                    val wIn = hann[i]
                    val wOut = hann[hs + i]
                    val src = bestBase + i * 2
                    val tailSrc = nextTailBase + i * 2
                    val tailIdx = i * 2
                    val dst = resampWriteOffset + i * 2

                    resampArr[dst] = tailArr[tailIdx] + inArr[src] * wIn
                    resampArr[dst + 1] = tailArr[tailIdx + 1] + inArr[src + 1] * wIn
                    tailArr[tailIdx] = inArr[tailSrc] * wOut
                    tailArr[tailIdx + 1] = inArr[tailSrc + 1] * wOut
                }
            } else {
                for (i in 0 until hs) {
                    val wIn = hann[i]
                    val wOut = hann[hs + i]
                    val src = bestBase + i * c
                    val tailSrc = nextTailBase + i * c
                    val tailIdx = i * c
                    val dst = resampWriteOffset + i * c
                    for (ch in 0 until c) {
                        resampArr[dst + ch] = tailArr[tailIdx + ch] + inArr[src + ch] * wIn
                        tailArr[tailIdx + ch] = inArr[tailSrc + ch] * wOut
                    }
                }
            }

            if (activePitchFactor > 1.03f) {
                applyAntiAliasLowPass(resampWriteOffset, hs, activePitchFactor)
            } else if (lpConfiguredCutoff > 0f) {
                clearLowPassState()
            }

            resampInFrames += hs
            prevBestEndPos = bestStart + hs
            nominalPos += hs * stretchRatio

            resampleToOutput(activePitchFactor.toDouble(), endOfStream = false)

            val safeKeepFrom = min(nominalPos.toInt() - tol - 4, prevBestEndPos - 4)
            if (safeKeepFrom > win * 4) {
                val remainingFrames = inFrames - safeKeepFrom
                if (remainingFrames > 0) {
                    System.arraycopy(inData, safeKeepFrom * c, inData, 0, remainingFrames * c)
                    System.arraycopy(monoData, safeKeepFrom, monoData, 0, remainingFrames)
                }
                inFrames = max(0, remainingFrames)
                nominalPos -= safeKeepFrom
                prevBestEndPos -= safeKeepFrom
            }
        }

        if (endOfStream) {
            resampleToOutput(activePitchFactor.toDouble(), endOfStream = true)
        }
    }

    private fun findBestWsolaOffset(
        nominalCenter: Int,
        refStart: Int,
        tol: Int,
        cmpLen: Int,
        quality: DspQualityMode
    ): Int {
        val minStart = max(0, nominalCenter - tol)
        val maxStart = min(inFrames - windowFrames, nominalCenter + tol)
        if (minStart >= maxStart) return minStart.coerceIn(0, max(0, inFrames - windowFrames))

        val mono = monoData
        val stride = if (quality == DspQualityMode.HIGH_PRECISION) 2 else 4
        val coarseStep = stride
        val sampleCount = (cmpLen + stride - 1) / stride

        var refEnergy = 0f
        var i = 0
        while (i < cmpLen) {
            val v = mono[refStart + i]
            refEnergy += v * v
            i += stride
        }
        if (refEnergy < 1e-7f) {
            return nominalCenter.coerceIn(minStart, maxStart)
        }

        var bestOffset = nominalCenter.coerceIn(minStart, maxStart)
        var bestScore = Float.NEGATIVE_INFINITY

        // Stage 1: Coarse search with incremental sliding window energy & early exit (NCC >= 0.96f)
        var cand = minStart
        var candEnergy = 0f
        var stepCounter = 0
        val span = sampleCount * stride

        while (cand <= maxStart) {
            if ((stepCounter and 31) == 0 || cand + span >= inFrames) {
                var e = 0f
                var j = 0
                while (j < cmpLen) {
                    val x = mono[cand + j]
                    e += x * x
                    j += stride
                }
                candEnergy = e
            }

            var dot = 0f
            var j = 0
            while (j < cmpLen) {
                dot += mono[refStart + j] * mono[cand + j]
                j += stride
            }

            val prod = refEnergy * candEnergy
            if (prod > 1e-12f && dot > 0f) {
                val score = dot / sqrt(prod)
                if (score > bestScore) {
                    bestScore = score
                    bestOffset = cand
                    if (score >= 0.96f) break
                }
            }

            if (cand + coarseStep <= maxStart && cand + span < inFrames) {
                val leaving = mono[cand]
                val entering = mono[cand + span]
                candEnergy = max(0f, candEnergy - leaving * leaving + entering * entering)
            }
            cand += coarseStep
            stepCounter++
        }

        // Stage 2: Fine search around coarse winner
        val fineMin = max(minStart, bestOffset - coarseStep)
        val fineMax = min(maxStart, bestOffset + coarseStep)
        val fineStride = if (quality == DspQualityMode.HIGH_PRECISION) 1 else 2

        var fineRefEnergy = 0f
        var k = 0
        while (k < cmpLen) {
            val v = mono[refStart + k]
            fineRefEnergy += v * v
            k += fineStride
        }

        var bestFine = bestOffset
        var bestFineScore = Float.NEGATIVE_INFINITY
        for (cPos in fineMin..fineMax) {
            var dot = 0f
            var candE = 0f
            var j = 0
            while (j < cmpLen) {
                val r = mono[refStart + j]
                val x = mono[cPos + j]
                dot += r * x
                candE += x * x
                j += fineStride
            }
            val prod = fineRefEnergy * candE
            val score = if (prod > 1e-12f) dot / sqrt(prod) else 0f
            if (score > bestFineScore) {
                bestFineScore = score
                bestFine = cPos
            }
        }
        return bestFine
    }

    private fun appendDirectToResampler(startFrame: Int, frameCount: Int) {
        val c = channels
        ensureResampCapacity(resampInFrames + frameCount + 4)
        System.arraycopy(inData, startFrame * c, resampInData, resampInFrames * c, frameCount * c)
        if (activePitchFactor > 1.03f) {
            applyAntiAliasLowPass(resampInFrames * c, frameCount, activePitchFactor)
        } else if (lpConfiguredCutoff > 0f) {
            clearLowPassState()
        }
        resampInFrames += frameCount
        resampleToOutput(activePitchFactor.toDouble(), endOfStream = false)
    }

    private fun appendOverlapDrainToResampler(startFrame: Int, frameCount: Int) {
        val c = channels
        val hs = hopSynthesis
        val outCount = max(hs, frameCount)
        ensureResampCapacity(resampInFrames + outCount + 4)
        val dstBase = resampInFrames * c
        val hann = hannWindow
        val tail = overlapTail
        val inArr = inData
        val resampArr = resampInData

        val overlapCount = min(hs, frameCount)
        for (i in 0 until overlapCount) {
            val wIn = hann[i]
            val src = (startFrame + i) * c
            val tailIdx = i * c
            val dst = dstBase + i * c
            for (ch in 0 until c) {
                resampArr[dst + ch] = tail[tailIdx + ch] + inArr[src + ch] * wIn
            }
        }
        if (overlapCount < hs) {
            for (i in overlapCount until hs) {
                val tailIdx = i * c
                val dst = dstBase + i * c
                for (ch in 0 until c) {
                    resampArr[dst + ch] = tail[tailIdx + ch]
                }
            }
        }
        if (frameCount > hs) {
            val extraFrames = frameCount - hs
            System.arraycopy(
                inArr,
                (startFrame + hs) * c,
                resampArr,
                dstBase + hs * c,
                extraFrames * c
            )
        }
        resampInFrames += outCount
    }

    private fun resampleToOutput(stride: Double, endOfStream: Boolean) {
        val c = channels
        if (endOfStream && resampInFrames > 1) {
            ensureResampCapacity(resampInFrames + 2)
            val lastFrameIdx = (resampInFrames - 1) * c
            for (p in 0 until 2) {
                val dst = (resampInFrames + p) * c
                for (ch in 0 until c) {
                    resampInData[dst + ch] = resampInData[lastFrameIdx + ch]
                }
            }
            resampInFrames += 2
        }

        val maxReadableIndex = resampInFrames - 3
        if (maxReadableIndex < 1) return

        val srcArr = resampInData
        if (abs(stride - 1.0) < 0.0005 && abs(resampPhase - resampPhase.roundToInt()) < 0.001) {
            val startIdx = resampPhase.roundToInt().coerceAtLeast(1)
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
            var phase = resampPhase
            var outIdx = outFrames

            if (c == 2) {
                while (phase <= maxReadableIndex.toDouble()) {
                    val idx = phase.toInt()
                    val frac = (phase - idx).toFloat()
                    val i0 = (idx - 1) * 2
                    val i1 = idx * 2
                    val i2 = (idx + 1) * 2
                    val i3 = (idx + 2) * 2
                    val dst = outIdx * 2

                    val l0 = srcArr[i0]; val l1 = srcArr[i1]; val l2 = srcArr[i2]; val l3 = srcArr[i3]
                    val lc1 = 0.5f * (l2 - l0)
                    val lc2 = l0 - 2.5f * l1 + 2f * l2 - 0.5f * l3
                    val lc3 = 0.5f * (l3 - l0) + 1.5f * (l1 - l2)
                    dstArr[dst] = ((lc3 * frac + lc2) * frac + lc1) * frac + l1

                    val r0 = srcArr[i0 + 1]; val r1 = srcArr[i1 + 1]; val r2 = srcArr[i2 + 1]; val r3 = srcArr[i3 + 1]
                    val rc1 = 0.5f * (r2 - r0)
                    val rc2 = r0 - 2.5f * r1 + 2f * r2 - 0.5f * r3
                    val rc3 = 0.5f * (r3 - r0) + 1.5f * (r1 - r2)
                    dstArr[dst + 1] = ((rc3 * frac + rc2) * frac + rc1) * frac + r1

                    outIdx++
                    phase += stride
                }
            } else {
                while (phase <= maxReadableIndex.toDouble()) {
                    val idx = phase.toInt()
                    val frac = (phase - idx).toFloat()
                    val i0 = (idx - 1) * c
                    val i1 = idx * c
                    val i2 = (idx + 1) * c
                    val i3 = (idx + 2) * c
                    val dst = outIdx * c

                    for (ch in 0 until c) {
                        val xm1 = srcArr[i0 + ch]
                        val x0 = srcArr[i1 + ch]
                        val x1 = srcArr[i2 + ch]
                        val x2 = srcArr[i3 + ch]
                        val c1 = 0.5f * (x1 - xm1)
                        val c2 = xm1 - 2.5f * x0 + 2f * x1 - 0.5f * x2
                        val c3 = 0.5f * (x2 - xm1) + 1.5f * (x0 - x1)
                        dstArr[dst + ch] = ((c3 * frac + c2) * frac + c1) * frac + x0
                    }
                    outIdx++
                    phase += stride
                }
            }
            outFrames = outIdx
            resampPhase = phase
        }

        val keepFrom = (resampPhase.toInt() - 1).coerceAtLeast(0)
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
        val cutoff = (0.45f * sampleRate / pitchFactor).coerceIn(1000f, sampleRate * 0.45f)
        if (abs(cutoff - lpConfiguredCutoff) > 80f) {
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

        val c = channels
        val buf = resampInData
        val b0 = lpB0; val b1 = lpB1; val b2 = lpB2; val a1 = lpA1; val a2 = lpA2
        for (f in 0 until frameCount) {
            val idx = startOffset + f * c
            for (ch in 0 until c) {
                val x0 = buf[idx + ch]
                val y0 = b0 * x0 + b1 * lpX1[ch] + b2 * lpX2[ch] - a1 * lpY1[ch] - a2 * lpY2[ch]
                lpX2[ch] = lpX1[ch]
                lpX1[ch] = x0
                lpY2[ch] = lpY1[ch]
                lpY1[ch] = y0
                buf[idx + ch] = y0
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
                floats[i] = outArr[i].coerceIn(-1.0f, 1.0f)
            }
            outBuffer.asFloatBuffer().put(floats, 0, totalSamples)
            outBuffer.position(0)
            outBuffer.limit(byteCount)
        } else {
            ensureShortScratch(totalSamples)
            val shorts = scratchShorts
            for (i in 0 until totalSamples) {
                shorts[i] = (outArr[i] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            }
            outBuffer.asShortBuffer().put(shorts, 0, totalSamples)
            outBuffer.position(0)
            outBuffer.limit(byteCount)
        }
        outputBytes += byteCount.toLong()
        outFrames = 0
    }

    private fun smoothStep(current: Float, target: Float): Float {
        val diff = target - current
        return if (abs(diff) < 0.002f) target else current + diff * 0.35f
    }

    private fun ensureInCapacity(requiredFrames: Int) {
        if (requiredFrames <= monoData.size) return
        val newCap = max(requiredFrames, monoData.size * 2)
        inData = inData.copyOf(newCap * channels)
        monoData = monoData.copyOf(newCap)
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
}
