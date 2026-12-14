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
 * High-fidelity, real-time, non-robotic time-stretching & pitch-shifting AudioProcessor.
 *
 * Audio quality architecture:
 * - Sequence-Overlap WSOLA (46ms grain, 14ms overlap, 32ms pure-PCM synthesis hop, +/-18ms seek window)
 *   so ~56% of each frame passes completely untouched without constant 50%-overlap comb filtering.
 * - Zero-mean Normalized Cross-Correlation (NCC) with anti-lock dead-zone around refStart when
 *   stretching/compressing (prevents stutter & snap when lowering pitch or tempo) + exact 1-sample fine alignment.
 * - Correlation-adaptive Hann / Equal-Power crossfade (zero amplitude ripple on pitched vocals/chords,
 *   zero volume dip on percussive transients).
 * - 8-tap Blackman-windowed Sinc resampler (257 precomputed fractional phases with linear table blend)
 *   for transparent, artifact-free pitch lowering and raising (-12st to +12st).
 * - 4th-order cascaded Butterworth anti-aliasing filter when pitching up.
 * - Dynamic zero-CPU pass-through bypass at neutral 100% tempo / 0.00 pitch.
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

    private var sequenceFrames = 2028
    private var overlapFrames = 618
    private var hopSynthesis = 1410
    private var searchTolerance = 794
    private var minSkipShift = 132

    private var hannFadeIn = FloatArray(0)
    private var hannFadeOut = FloatArray(0)
    private var sqrtFadeIn = FloatArray(0)
    private var sqrtFadeOut = FloatArray(0)

    // Precomputed 8-tap Blackman-windowed Sinc kernel table: (SINC_PHASES + 1) * SINC_TAPS
    private var sincTable = FloatArray(0)

    private var inData = FloatArray(0)
    private var monoData = FloatArray(0)
    private var inFrames = 0

    private var overlapTail = FloatArray(0)
    private var hasFirstFrame = false
    private var nominalPos = 0.0
    private var prevBestEndPos = 0

    private var resampInData = FloatArray(0)
    private var resampInFrames = 0
    private var resampPhase = 3.0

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

        // 46ms sequence, 14ms crossfade overlap -> 32ms synthesis hop (56% untouched original PCM)
        val rawOverlap = (sampleRate * 0.014f).roundToInt().coerceAtLeast(128)
        overlapFrames = if (rawOverlap % 2 == 0) rawOverlap else rawOverlap + 1
        val rawSeq = (sampleRate * 0.046f).roundToInt().coerceAtLeast(overlapFrames * 2 + 64)
        sequenceFrames = if (rawSeq % 2 == 0) rawSeq else rawSeq + 1
        hopSynthesis = sequenceFrames - overlapFrames
        // 18ms seek tolerance covers fundamental wavelengths down to ~55Hz (deep bass & vocals)
        searchTolerance = (sampleRate * 0.018f).roundToInt().coerceAtLeast(96)
        minSkipShift = (sampleRate * 0.003f).roundToInt().coerceIn(24, searchTolerance / 3)

        hannFadeIn = FloatArray(overlapFrames)
        hannFadeOut = FloatArray(overlapFrames)
        sqrtFadeIn = FloatArray(overlapFrames)
        sqrtFadeOut = FloatArray(overlapFrames)
        for (i in 0 until overlapFrames) {
            val wIn = (0.5 * (1.0 - cos(PI * (i + 0.5) / overlapFrames))).toFloat()
            val wOut = 1f - wIn
            hannFadeIn[i] = wIn
            hannFadeOut[i] = wOut
            sqrtFadeIn[i] = sqrt(wIn)
            sqrtFadeOut[i] = sqrt(wOut)
        }

        buildSincTable()

        val initialInFrames = max(16384, sequenceFrames * 8)
        inData = FloatArray(initialInFrames * channels)
        monoData = FloatArray(initialInFrames)
        overlapTail = FloatArray(overlapFrames * channels)

        val initialResampFrames = max(16384, sequenceFrames * 6)
        resampInData = FloatArray(initialResampFrames * channels)
        outFloatData = FloatArray(initialResampFrames * channels)

        if (isFloatEncoding) {
            scratchFloats = FloatArray(initialResampFrames * channels)
            scratchShorts = ShortArray(0)
        } else {
            scratchShorts = ShortArray(initialResampFrames * channels)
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
        hannFadeIn = FloatArray(0)
        hannFadeOut = FloatArray(0)
        sqrtFadeIn = FloatArray(0)
        sqrtFadeOut = FloatArray(0)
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

    private fun buildSincTable() {
        val halfTaps = SINC_TAPS / 2 // 4 -> offsets -3, -2, -1, 0, +1, +2, +3, +4
        val table = FloatArray((SINC_PHASES + 1) * SINC_TAPS)
        for (p in 0..SINC_PHASES) {
            val frac = p.toDouble() / SINC_PHASES.toDouble()
            var sum = 0.0
            val base = p * SINC_TAPS
            for (k in 0 until SINC_TAPS) {
                val tapOffset = (k - (halfTaps - 1)).toDouble() // -3..+4
                val x = tapOffset - frac
                val sinc = if (abs(x) < 1e-8) 1.0 else {
                    val px = PI * x
                    sin(px) / px
                }
                // 3-term Blackman window across [-halfTaps, +halfTaps]
                val norm = (x + halfTaps) / SINC_TAPS.toDouble()
                val win = if (norm <= 0.0 || norm >= 1.0) {
                    0.0
                } else {
                    0.42 - 0.50 * cos(2.0 * PI * norm) + 0.08 * cos(4.0 * PI * norm)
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

    private fun resetInternalState() {
        inFrames = 0
        hasFirstFrame = false
        nominalPos = 0.0
        prevBestEndPos = 0
        overlapTail.fill(0f)

        resampInFrames = SINC_LEAD_FRAMES
        if (resampInData.size >= SINC_LEAD_FRAMES * channels) {
            resampInData.fill(0f, 0, SINC_LEAD_FRAMES * channels)
        }
        resampPhase = SINC_LEAD_FRAMES.toDouble()

        outFrames = 0
        activeTempo = targetTempo
        activePitchFactor = targetPitchFactor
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
        val ov = overlapFrames
        val seq = sequenceFrames
        val tol = searchTolerance
        val mode = qualityMode

        while (true) {
            activeTempo = smoothStep(activeTempo, targetTempo)
            activePitchFactor = smoothStep(activePitchFactor, targetPitchFactor)

            val stretchRatio = (activeTempo / activePitchFactor).toDouble().coerceIn(0.125, 4.5)
            val nomInt = nominalPos.roundToInt()

            if (!hasFirstFrame) {
                if (inFrames < seq) {
                    if (endOfStream && inFrames > 0) {
                        appendDirectToResampler(0, inFrames)
                        inFrames = 0
                    }
                    break
                }
                appendDirectToResampler(0, hs)
                System.arraycopy(inData, hs * c, overlapTail, 0, ov * c)
                hasFirstFrame = true
                prevBestEndPos = hs
                nominalPos = hs * stretchRatio
                continue
            }

            val maxSearchEnd = nomInt + tol + seq
            val refEnd = prevBestEndPos + ov
            val neededFrames = max(maxSearchEnd, refEnd) + 4

            if (inFrames < neededFrames) {
                if (endOfStream) {
                    val unreadCount = (inFrames - prevBestEndPos).coerceAtLeast(0)
                    appendOverlapDrainToResampler(prevBestEndPos, unreadCount)
                    inFrames = 0
                }
                break
            }

            val bestStart: Int
            val bestScore: Float
            if (abs(stretchRatio - 1.0) < 0.002) {
                bestStart = prevBestEndPos
                bestScore = 1.0f
            } else {
                val packed = findBestWsolaOffset(
                    nominalCenter = nomInt,
                    refStart = prevBestEndPos,
                    tol = tol,
                    cmpLen = ov,
                    stretchRatio = stretchRatio,
                    quality = mode
                )
                bestStart = (packed ushr 32).toInt()
                bestScore = Float.fromBits((packed and 0xFFFF_FFFFL).toInt())
            }

            ensureResampCapacity(resampInFrames + hs + 8)
            val resampWriteOffset = resampInFrames * c
            val bestBase = bestStart * c
            val inArr = inData
            val tailArr = overlapTail
            val resampArr = resampInData

            // Correlation-adaptive blend: Hann (0dB ripple) when phase-locked, equal-power on transients
            val transientBlend = ((0.70f - bestScore) / 0.50f).coerceIn(0f, 1f)
            val hIn = hannFadeIn
            val hOut = hannFadeOut
            val sIn = sqrtFadeIn
            val sOut = sqrtFadeOut

            if (c == 2) {
                for (i in 0 until ov) {
                    val wIn = hIn[i] + transientBlend * (sIn[i] - hIn[i])
                    val wOut = hOut[i] + transientBlend * (sOut[i] - hOut[i])
                    val src = bestBase + i * 2
                    val tailIdx = i * 2
                    val dst = resampWriteOffset + i * 2

                    resampArr[dst] = tailArr[tailIdx] * wOut + inArr[src] * wIn
                    resampArr[dst + 1] = tailArr[tailIdx + 1] * wOut + inArr[src + 1] * wIn
                }
            } else {
                for (i in 0 until ov) {
                    val wIn = hIn[i] + transientBlend * (sIn[i] - hIn[i])
                    val wOut = hOut[i] + transientBlend * (sOut[i] - hOut[i])
                    val src = bestBase + i * c
                    val tailIdx = i * c
                    val dst = resampWriteOffset + i * c
                    for (ch in 0 until c) {
                        resampArr[dst + ch] = tailArr[tailIdx + ch] * wOut + inArr[src + ch] * wIn
                    }
                }
            }

            // Copy pure, untouched middle PCM portion [ov .. hs) directly
            val pureFrames = hs - ov
            if (pureFrames > 0) {
                System.arraycopy(
                    inArr,
                    (bestStart + ov) * c,
                    resampArr,
                    resampWriteOffset + ov * c,
                    pureFrames * c
                )
            }

            // Store raw continuation tail [bestStart + hs .. bestStart + seq) for next hop
            System.arraycopy(inArr, (bestStart + hs) * c, tailArr, 0, ov * c)

            if (activePitchFactor > 1.02f) {
                applyAntiAliasLowPass(resampWriteOffset, hs, activePitchFactor)
            } else if (lpConfiguredCutoff > 0f) {
                clearLowPassState()
            }

            resampInFrames += hs
            prevBestEndPos = bestStart + hs
            nominalPos += hs * stretchRatio

            resampleToOutput(activePitchFactor.toDouble(), endOfStream = false)

            val safeKeepFrom = min(nominalPos.toInt() - tol - 8, prevBestEndPos - 8)
            if (safeKeepFrom > seq * 3) {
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

    /**
     * Returns packed Long: upper 32 bits = bestStart Int, lower 32 bits = bestRawNcc Float bits.
     */
    private fun findBestWsolaOffset(
        nominalCenter: Int,
        refStart: Int,
        tol: Int,
        cmpLen: Int,
        stretchRatio: Double,
        quality: DspQualityMode
    ): Long {
        val minStart = max(0, nominalCenter - tol)
        val maxStart = min(inFrames - sequenceFrames, nominalCenter + tol)
        if (minStart >= maxStart) {
            val clamped = minStart.coerceIn(0, max(0, inFrames - sequenceFrames))
            return (clamped.toLong() shl 32) or (1.0f.toRawBits().toLong() and 0xFFFF_FFFFL)
        }

        val mono = monoData
        val avoidRefDeadZone = abs(stretchRatio - 1.0) > 0.025 && (maxStart - minStart) > minSkipShift * 3
        val deadZoneLo = refStart - minSkipShift
        val deadZoneHi = refStart + minSkipShift

        val coarseStep = if (quality == DspQualityMode.HIGH_PRECISION) 2 else 3
        val coarseStride = if (quality == DspQualityMode.HIGH_PRECISION) 1 else 2

        var refMean = 0f
        var refCount = 0
        var rIdx = 0
        while (rIdx < cmpLen) {
            refMean += mono[refStart + rIdx]
            refCount++
            rIdx += coarseStride
        }
        if (refCount > 0) refMean /= refCount

        var refEnergy = 0f
        rIdx = 0
        while (rIdx < cmpLen) {
            val d = mono[refStart + rIdx] - refMean
            refEnergy += d * d
            rIdx += coarseStride
        }
        if (refEnergy < 1e-7f) {
            val clamped = nominalCenter.coerceIn(minStart, maxStart)
            return (clamped.toLong() shl 32) or (1.0f.toRawBits().toLong() and 0xFFFF_FFFFL)
        }

        var bestOffset = nominalCenter.coerceIn(minStart, maxStart)
        var bestWeightedScore = Float.NEGATIVE_INFINITY
        val invTol = 1f / max(1, tol).toFloat()

        // Stage 1: Exact zero-mean normalized cross-correlation across seek window (no broken sliding energy)
        var cand = minStart
        while (cand <= maxStart) {
            if (avoidRefDeadZone && cand in deadZoneLo..deadZoneHi) {
                cand += coarseStep
                continue
            }

            var candSum = 0f
            var j = 0
            while (j < cmpLen) {
                candSum += mono[cand + j]
                j += coarseStride
            }
            val candMean = candSum / refCount

            var dot = 0f
            var candEnergy = 0f
            j = 0
            while (j < cmpLen) {
                val r = mono[refStart + j] - refMean
                val x = mono[cand + j] - candMean
                dot += r * x
                candEnergy += x * x
                j += coarseStride
            }

            val prod = refEnergy * candEnergy
            if (prod > 1e-12f && dot > 0f) {
                val ncc = dot / sqrt(prod)
                val distPenalty = 1f - 0.025f * abs(cand - nominalCenter) * invTol
                val weighted = ncc * distPenalty
                if (weighted > bestWeightedScore) {
                    bestWeightedScore = weighted
                    bestOffset = cand
                }
            }
            cand += coarseStep
        }

        // Stage 2: Sample-exact fine alignment (stride = 1) around coarse winner
        val fineMin = max(minStart, bestOffset - coarseStep)
        val fineMax = min(maxStart, bestOffset + coarseStep)

        var fineRefMean = 0f
        for (k in 0 until cmpLen) {
            fineRefMean += mono[refStart + k]
        }
        fineRefMean /= cmpLen

        var fineRefEnergy = 0f
        for (k in 0 until cmpLen) {
            val d = mono[refStart + k] - fineRefMean
            fineRefEnergy += d * d
        }

        var bestFine = bestOffset
        var bestFineWeighted = Float.NEGATIVE_INFINITY
        var bestRawNcc = 0.8f

        for (cPos in fineMin..fineMax) {
            if (avoidRefDeadZone && cPos in deadZoneLo..deadZoneHi) continue
            var cSum = 0f
            for (j in 0 until cmpLen) {
                cSum += mono[cPos + j]
            }
            val cMean = cSum / cmpLen

            var dot = 0f
            var candE = 0f
            for (j in 0 until cmpLen) {
                val r = mono[refStart + j] - fineRefMean
                val x = mono[cPos + j] - cMean
                dot += r * x
                candE += x * x
            }
            val prod = fineRefEnergy * candE
            val rawNcc = if (prod > 1e-12f) (dot / sqrt(prod)).coerceIn(-1f, 1f) else 0f
            val distPenalty = 1f - 0.025f * abs(cPos - nominalCenter) * invTol
            val weighted = rawNcc * distPenalty
            if (weighted > bestFineWeighted) {
                bestFineWeighted = weighted
                bestFine = cPos
                bestRawNcc = rawNcc
            }
        }

        return (bestFine.toLong() shl 32) or (bestRawNcc.toRawBits().toLong() and 0xFFFF_FFFFL)
    }

    private fun appendDirectToResampler(startFrame: Int, frameCount: Int) {
        val c = channels
        ensureResampCapacity(resampInFrames + frameCount + 8)
        System.arraycopy(inData, startFrame * c, resampInData, resampInFrames * c, frameCount * c)
        if (activePitchFactor > 1.02f) {
            applyAntiAliasLowPass(resampInFrames * c, frameCount, activePitchFactor)
        } else if (lpConfiguredCutoff > 0f) {
            clearLowPassState()
        }
        resampInFrames += frameCount
        resampleToOutput(activePitchFactor.toDouble(), endOfStream = false)
    }

    private fun appendOverlapDrainToResampler(startFrame: Int, frameCount: Int) {
        val c = channels
        val ov = overlapFrames
        val outCount = max(ov, frameCount)
        ensureResampCapacity(resampInFrames + outCount + 8)
        val dstBase = resampInFrames * c
        val hIn = hannFadeIn
        val hOut = hannFadeOut
        val tail = overlapTail
        val inArr = inData
        val resampArr = resampInData

        val overlapCount = min(ov, frameCount)
        for (i in 0 until overlapCount) {
            val wIn = hIn[i]
            val wOut = hOut[i]
            val src = (startFrame + i) * c
            val tailIdx = i * c
            val dst = dstBase + i * c
            for (ch in 0 until c) {
                resampArr[dst + ch] = tail[tailIdx + ch] * wOut + inArr[src + ch] * wIn
            }
        }
        if (overlapCount < ov) {
            for (i in overlapCount until ov) {
                val wOut = hOut[i]
                val tailIdx = i * c
                val dst = dstBase + i * c
                for (ch in 0 until c) {
                    resampArr[dst + ch] = tail[tailIdx + ch] * wOut
                }
            }
        }
        if (frameCount > ov) {
            val extraFrames = frameCount - ov
            System.arraycopy(
                inArr,
                (startFrame + ov) * c,
                resampArr,
                dstBase + ov * c,
                extraFrames * c
            )
        }
        resampInFrames += outCount
    }

    private fun resampleToOutput(stride: Double, endOfStream: Boolean) {
        val c = channels
        if (endOfStream && resampInFrames > SINC_LEAD_FRAMES) {
            ensureResampCapacity(resampInFrames + 5)
            val lastFrameIdx = (resampInFrames - 1) * c
            for (p in 0 until 5) {
                val dst = (resampInFrames + p) * c
                for (ch in 0 until c) {
                    resampInData[dst + ch] = resampInData[lastFrameIdx + ch]
                }
            }
            resampInFrames += 5
        }

        val maxReadableIndex = resampInFrames - 5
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
                    val tBase0 = p0 * 8
                    val tBase1 = tBase0 + 8

                    val f0 = (idx - 3) * 2
                    val f1 = (idx - 2) * 2
                    val f2 = (idx - 1) * 2
                    val f3 = idx * 2
                    val f4 = (idx + 1) * 2
                    val f5 = (idx + 2) * 2
                    val f6 = (idx + 3) * 2
                    val f7 = (idx + 4) * 2

                    val c0 = table[tBase0] + pAlpha * (table[tBase1] - table[tBase0])
                    val c1 = table[tBase0 + 1] + pAlpha * (table[tBase1 + 1] - table[tBase0 + 1])
                    val c2 = table[tBase0 + 2] + pAlpha * (table[tBase1 + 2] - table[tBase0 + 2])
                    val c3 = table[tBase0 + 3] + pAlpha * (table[tBase1 + 3] - table[tBase0 + 3])
                    val c4 = table[tBase0 + 4] + pAlpha * (table[tBase1 + 4] - table[tBase0 + 4])
                    val c5 = table[tBase0 + 5] + pAlpha * (table[tBase1 + 5] - table[tBase0 + 5])
                    val c6 = table[tBase0 + 6] + pAlpha * (table[tBase1 + 6] - table[tBase0 + 6])
                    val c7 = table[tBase0 + 7] + pAlpha * (table[tBase1 + 7] - table[tBase0 + 7])

                    val dst = outIdx * 2
                    dstArr[dst] = srcArr[f0] * c0 + srcArr[f1] * c1 + srcArr[f2] * c2 + srcArr[f3] * c3 +
                        srcArr[f4] * c4 + srcArr[f5] * c5 + srcArr[f6] * c6 + srcArr[f7] * c7

                    dstArr[dst + 1] = srcArr[f0 + 1] * c0 + srcArr[f1 + 1] * c1 + srcArr[f2 + 1] * c2 + srcArr[f3 + 1] * c3 +
                        srcArr[f4 + 1] * c4 + srcArr[f5 + 1] * c5 + srcArr[f6 + 1] * c6 + srcArr[f7 + 1] * c7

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
                    val baseFrame = (idx - 3) * c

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
        val cutoff = (0.44f * sampleRate / pitchFactor).coerceIn(1000f, sampleRate * 0.44f)
        if (abs(cutoff - lpConfiguredCutoff) > 60f) {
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
                buf[idx + ch] = y2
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
        return if (abs(diff) < 0.002f) target else current + diff * 0.55f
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

    companion object {
        private const val SINC_TAPS = 8
        private const val SINC_PHASES = 256
        private const val SINC_LEAD_FRAMES = 3
    }
}
