package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Signalsmith-Inspired Psychoacoustic Phase-Locked Stereo Vocoder.
 *
 * Key properties for studio-grade polyphonic time-stretching & pitch-shifting:
 * - Zero-phase (fftshift) Hann analysis & synthesis with exact COLA weight normalization
 *   (zero 30Hz grain-jump flutter, constant 0dB gain across live quality changes).
 * - Derivative-window (dw/dt) + parabolic-constrained instantaneous frequency reassignment.
 * - Signalsmith-style tonality-weighted continuous phase locking:
 *   tonal peaks and high-prominence bins lock rigidly with peak trajectory & stereo ITD,
 *   while low-tonality / stochastic air & cymbal bins blend smoothly toward local phase progression
 *   to eliminate underwater phasiness and metallic comb artifacts.
 * - Multi-cue half-wave spectral flux transient detection with continuous per-bin onset phase
 *   blending so crisp drum attacks remain punchy without breaking bass phase continuity.
 * - 2-pass Real-Cepstrum True-Envelope vocal formant preservation (tracks upper spectral peak hull
 *   rather than pulling into harmonic valleys, maintaining natural human timbre across large pitch shifts).
 */
internal class PhaseLockedVocoder(
    val sampleRate: Int,
    val channels: Int
) {
    val fftSize: Int = when {
        sampleRate <= 24000 -> 1024
        sampleRate <= 52000 -> 2048
        else -> 4096
    }
    private val halfN: Int = fftSize ushr 1
    private val fft = Radix2Fft(fftSize)

    private val hannWin = FloatArray(fftSize)
    private val derivWin = FloatArray(fftSize)

    private val binOmega: Float = (2.0 * PI / fftSize).toFloat()
    private val maxFreqDev: Float = 1.65f * binOmega
    private val minFluxBin: Int = ((135.0 * fftSize) / sampleRate).roundToInt().coerceIn(2, halfN / 4)
    private val noiseStartBin: Int = ((3400.0 * fftSize) / sampleRate).roundToInt().coerceIn(8, halfN - 4)
    private val minFormantBin: Int = ((70.0 * fftSize) / sampleRate).roundToInt().coerceIn(2, 16)
    private val cepstrumOrder: Int = (sampleRate / 1050.0).roundToInt().coerceIn(16, 64)

    // Interleaved float input ring (padded initially with halfN zeros so window 0 centers on sample 0)
    private var inData = FloatArray(max(32768, fftSize * 12) * channels)
    private var inFrames: Int = 0
    private var nominalPos: Double = 0.0
    private var eosFedTail: Boolean = false

    // Interleaved float synthesis overlap-add ring + per-frame COLA weight ring
    private var olaData = FloatArray(max(32768, fftSize * 12) * channels)
    private var olaWeight = FloatArray(max(32768, fftSize * 12))
    private var olaWritePos: Int = 0
    private var olaAvailableEnd: Int = 0
    private var initialPadToSkip: Int = halfN

    // Preallocated FFT & spectral buffers (zero allocations in steady-state processing)
    private val fftRe0 = FloatArray(fftSize)
    private val fftIm0 = FloatArray(fftSize)
    private val fftRe1 = FloatArray(fftSize)
    private val fftIm1 = FloatArray(fftSize)

    private val cepsRe = FloatArray(fftSize)
    private val cepsIm = FloatArray(fftSize)

    private val specLRe = FloatArray(halfN + 1)
    private val specLIm = FloatArray(halfN + 1)
    private val specRRe = FloatArray(halfN + 1)
    private val specRIm = FloatArray(halfN + 1)
    private val derivLRe = FloatArray(halfN + 1)
    private val derivLIm = FloatArray(halfN + 1)
    private val derivRRe = FloatArray(halfN + 1)
    private val derivRIm = FloatArray(halfN + 1)

    private val outLRe = FloatArray(halfN + 1)
    private val outLIm = FloatArray(halfN + 1)
    private val outRRe = FloatArray(halfN + 1)
    private val outRIm = FloatArray(halfN + 1)

    private val prevSynthLRe = FloatArray(halfN + 1)
    private val prevSynthLIm = FloatArray(halfN + 1)
    private val prevSynthRRe = FloatArray(halfN + 1)
    private val prevSynthRIm = FloatArray(halfN + 1)

    private val power = FloatArray(halfN + 1)
    private val prevPower = FloatArray(halfN + 1)
    private val mag = FloatArray(halfN + 1)
    private val prevMag = FloatArray(halfN + 1)
    private val logMag = FloatArray(halfN + 1)
    private val envLog = FloatArray(halfN + 1)

    private val peakBins = IntArray(halfN + 1)
    private val peakCountMax = halfN + 1

    private var hasPrevFrame = false
    private var avgFlux = 0.15f
    private var framesSinceTransient = 10
    private var prngState: Int = 0x5A17_93F1

    init {
        val twoPiOverN = 2.0 * PI / fftSize.toDouble()
        val piOverN = PI / fftSize.toDouble()
        for (i in 0 until fftSize) {
            hannWin[i] = (0.5 * (1.0 - cos(twoPiOverN * i))).toFloat()
            derivWin[i] = (piOverN * sin(twoPiOverN * i)).toFloat()
        }
        reset()
    }

    fun reset() {
        inFrames = halfN
        val padSamples = halfN * channels
        if (inData.size < padSamples) {
            inData = FloatArray(padSamples * 2)
        }
        inData.fill(0f, 0, padSamples)
        nominalPos = 0.0
        eosFedTail = false

        olaData.fill(0f)
        olaWeight.fill(0f)
        olaWritePos = 0
        olaAvailableEnd = 0
        initialPadToSkip = halfN

        prevSynthLRe.fill(0f)
        prevSynthLIm.fill(0f)
        prevSynthRRe.fill(0f)
        prevSynthRIm.fill(0f)
        prevPower.fill(0f)
        prevMag.fill(0f)
        hasPrevFrame = false
        avgFlux = 0.15f
        framesSinceTransient = 10
    }

    fun seedHistoryFromBypass(historyInterleaved: FloatArray, availableFrames: Int) {
        reset()
        val copyFrames = min(halfN, availableFrames)
        if (copyFrames <= 0) return
        val srcOffset = (availableFrames - copyFrames) * channels
        val dstOffset = (halfN - copyFrames) * channels
        System.arraycopy(historyInterleaved, srcOffset, inData, dstOffset, copyFrames * channels)
    }

    fun minInputFramesAfterHistoryForImmediateOutput(stretchRatio: Double): Int {
        val ratio = stretchRatio.coerceIn(1.0, 4.5)
        return kotlin.math.ceil(halfN.toDouble() * ratio).toInt() + halfN + 64
    }

    fun seedFromCombinedWindow(
        srcInterleaved: FloatArray,
        splitFrame: Int,
        totalFrames: Int
    ) {
        reset()
        val histCount = min(halfN, splitFrame)
        if (histCount > 0) {
            val srcHistOffset = (splitFrame - histCount) * channels
            val dstHistOffset = (halfN - histCount) * channels
            System.arraycopy(srcInterleaved, srcHistOffset, inData, dstHistOffset, histCount * channels)
        }
        val futureCount = (totalFrames - splitFrame).coerceAtLeast(0)
        if (futureCount > 0) {
            ensureInCapacity(halfN + futureCount + fftSize)
            System.arraycopy(
                srcInterleaved,
                splitFrame * channels,
                inData,
                halfN * channels,
                futureCount * channels
            )
            inFrames = halfN + futureCount
        }
    }

    fun hasBufferedState(): Boolean {
        return inFrames > halfN || olaAvailableEnd > 0
    }

    fun appendInputFrames(srcInterleaved: FloatArray, frameCount: Int) {
        if (frameCount <= 0) return
        ensureInCapacity(inFrames + frameCount + fftSize)
        System.arraycopy(srcInterleaved, 0, inData, inFrames * channels, frameCount * channels)
        inFrames += frameCount
    }

    fun process(
        stretchRatio: Double,
        qualityMode: DspQualityMode,
        endOfStream: Boolean,
        dstInterleaved: FloatArray,
        dstOffsetFrames: Int,
        maxOutFrames: Int,
        pitchFactor: Float = 1.0f,
        preserveFormants: Boolean = false
    ): Int {
        val hopSynth = if (qualityMode == DspQualityMode.HIGH_PRECISION) fftSize ushr 3 else fftSize ushr 2
        val stretchAmount = min(1f, (abs(stretchRatio - 1.0) * 4.0).toFloat())

        if (endOfStream && !eosFedTail) {
            val tailPad = halfN + 2
            ensureInCapacity(inFrames + tailPad)
            inData.fill(0f, inFrames * channels, (inFrames + tailPad) * channels)
            inFrames += tailPad
            eosFedTail = true
        }

        var written = 0

        while (written < maxOutFrames) {
            val effectiveEndPos = if (endOfStream) (inFrames - fftSize) else (inFrames - fftSize - 2)
            val noMoreHops = nominalPos.roundToInt() > effectiveEndPos
            val ready = if (endOfStream && noMoreHops) olaAvailableEnd else olaWritePos

            if (ready > 0) {
                if (initialPadToSkip > 0) {
                    val toSkip = min(initialPadToSkip, ready)
                    shiftOlaBuffer(toSkip)
                    initialPadToSkip -= toSkip
                    continue
                }
                val toEmit = min(ready, maxOutFrames - written)
                emitFromOla(dstInterleaved, (dstOffsetFrames + written) * channels, toEmit)
                shiftOlaBuffer(toEmit)
                written += toEmit
                if (written >= maxOutFrames) break
            }

            if (noMoreHops) {
                break
            }

            val anaStart = nominalPos.roundToInt()
            synthesizeHop(anaStart, hopSynth, stretchAmount, pitchFactor, preserveFormants)
            nominalPos += hopSynth * stretchRatio

            val safeKeepFrom = anaStart - halfN - 16
            if (safeKeepFrom > fftSize * 4) {
                val remaining = inFrames - safeKeepFrom
                if (remaining > 0) {
                    System.arraycopy(inData, safeKeepFrom * channels, inData, 0, remaining * channels)
                }
                inFrames = max(0, remaining)
                nominalPos -= safeKeepFrom
            }
        }

        return written
    }

    fun remainingReadableInputFrames(): Int = max(0, inFrames - halfN)

    fun drainTailForSeamlessExit(
        dstInterleaved: FloatArray,
        dstOffsetFrames: Int,
        maxOutFrames: Int
    ): Int {
        var written = 0
        val c = channels

        if (olaWritePos > 0) {
            if (initialPadToSkip > 0) {
                val toSkip = min(initialPadToSkip, olaWritePos)
                shiftOlaBuffer(toSkip)
                initialPadToSkip -= toSkip
            }
            if (olaWritePos > 0 && written < maxOutFrames) {
                val toEmit = min(olaWritePos, maxOutFrames - written)
                emitFromOla(dstInterleaved, (dstOffsetFrames + written) * c, toEmit)
                shiftOlaBuffer(toEmit)
                written += toEmit
            }
        }

        if (olaWritePos > 0) {
            return written
        }

        val rawStart = (nominalPos.roundToInt() + halfN).coerceIn(0, inFrames)
        val rawRemaining = (inFrames - rawStart).coerceAtLeast(0)
        if (rawRemaining > 0 && written < maxOutFrames) {
            val emitLen = min(rawRemaining, maxOutFrames - written)
            val fadeLen = min(emitLen, halfN).coerceAtLeast(1)
            val ola = olaData
            val weights = olaWeight
            val inp = inData
            var dstIdx = (dstOffsetFrames + written) * c

            for (i in 0 until emitLen) {
                val rawBase = (rawStart + i) * c
                if (i < fadeLen) {
                    val w = weights[i]
                    val cosFade = 0.5f * (1f + cos(PI * i.toDouble() / fadeLen.toDouble()).toFloat())
                    val alpha = if (w > 0.10f) cosFade * min(1f, w / 0.45f) else 0f
                    val invAlpha = 1f - alpha
                    val invW = if (w > 0.10f) 1f / w else 0f
                    val olaBase = i * c
                    for (ch in 0 until c) {
                        val vocS = ola[olaBase + ch] * invW
                        val rawS = inp[rawBase + ch]
                        dstInterleaved[dstIdx + ch] = vocS * alpha + rawS * invAlpha
                    }
                } else {
                    for (ch in 0 until c) {
                        dstInterleaved[dstIdx + ch] = inp[rawBase + ch]
                    }
                }
                dstIdx += c
            }

            shiftOlaBuffer(emitLen)
            nominalPos += emitLen.toDouble()
            written += emitLen

            if (rawStart + emitLen >= inFrames) {
                reset()
            }
        } else if (rawRemaining == 0) {
            reset()
        }

        return written
    }

    private fun synthesizeHop(
        anaStart: Int,
        hopSynth: Int,
        stretchAmount: Float,
        pitchFactor: Float,
        preserveFormants: Boolean
    ) {
        val n = fftSize
        val hN = halfN
        val c = channels
        val hw = hannWin
        val dw = derivWin
        val inp = inData

        // 1. Load analysis windows in zero-phase (fftshift) order & run FFT
        if (c == 1) {
            for (i in 0 until hN) {
                val x1 = inp[anaStart + hN + i]
                val x0 = inp[anaStart + i]
                fftRe0[i] = x1 * hw[hN + i]
                fftIm0[i] = x1 * dw[hN + i]
                fftRe0[hN + i] = x0 * hw[i]
                fftIm0[hN + i] = x0 * dw[i]
            }
            fft.forward(fftRe0, fftIm0)
            fft.unpackTwoReal(fftRe0, fftIm0, specLRe, specLIm, derivLRe, derivLIm)
        } else {
            val base0 = anaStart * c
            val base1 = (anaStart + hN) * c
            for (i in 0 until hN) {
                val idx1 = base1 + i * c
                val idx0 = base0 + i * c
                val l1 = inp[idx1]
                val r1 = inp[idx1 + 1]
                val l0 = inp[idx0]
                val r0 = inp[idx0 + 1]

                val hw1 = hw[hN + i]
                val dw1 = dw[hN + i]
                val hw0 = hw[i]
                val dw0 = dw[i]

                fftRe0[i] = l1 * hw1
                fftIm0[i] = l1 * dw1
                fftRe0[hN + i] = l0 * hw0
                fftIm0[hN + i] = l0 * dw0

                fftRe1[i] = r1 * hw1
                fftIm1[i] = r1 * dw1
                fftRe1[hN + i] = r0 * hw0
                fftIm1[hN + i] = r0 * dw0
            }
            fft.forward(fftRe0, fftIm0)
            fft.forward(fftRe1, fftIm1)
            fft.unpackTwoReal(fftRe0, fftIm0, specLRe, specLIm, derivLRe, derivLIm)
            fft.unpackTwoReal(fftRe1, fftIm1, specRRe, specRIm, derivRRe, derivRIm)
        }

        // 2. Joint stereo power, magnitude, and half-wave spectral flux
        var framePower = 0f
        var fluxSum = 0f
        var magSum = 0f
        if (c == 1) {
            for (k in 0..hN) {
                val lr = specLRe[k]; val li = specLIm[k]
                val p = lr * lr + li * li
                power[k] = p
                framePower += p
                val m = sqrt(p)
                mag[k] = m
                if (k >= minFluxBin) {
                    val diff = m - prevMag[k]
                    if (diff > 0f) fluxSum += diff
                    magSum += m
                }
            }
        } else {
            for (k in 0..hN) {
                val lr = specLRe[k]; val li = specLIm[k]
                val rr = specRRe[k]; val ri = specRIm[k]
                val p = lr * lr + li * li + rr * rr + ri * ri
                power[k] = p
                framePower += p
                val m = sqrt(p)
                mag[k] = m
                if (k >= minFluxBin) {
                    val diff = m - prevMag[k]
                    if (diff > 0f) fluxSum += diff
                    magSum += m
                }
            }
        }

        if (framePower < 1e-12f) {
            ensureOlaCapacity(olaWritePos + n)
            for (i in 0 until n) {
                olaWeight[olaWritePos + i] += hw[i] * hw[i]
            }
            System.arraycopy(mag, 0, prevMag, 0, hN + 1)
            System.arraycopy(power, 0, prevPower, 0, hN + 1)
            hasPrevFrame = false
            framesSinceTransient++
            advanceOlaWritePos(hopSynth)
            return
        }

        val normFlux = fluxSum / (magSum + 1e-6f)
        val firstFrameInit = !hasPrevFrame
        val isTransient = !firstFrameInit &&
            (normFlux > max(0.20f, 1.98f * avgFlux) && framesSinceTransient >= 2)
        avgFlux = if (firstFrameInit) normFlux else avgFlux * 0.86f + normFlux * 0.14f

        if (firstFrameInit) {
            System.arraycopy(specLRe, 0, outLRe, 0, hN + 1)
            System.arraycopy(specLIm, 0, outLIm, 0, hN + 1)
            if (c >= 2) {
                System.arraycopy(specRRe, 0, outRRe, 0, hN + 1)
                System.arraycopy(specRIm, 0, outRIm, 0, hN + 1)
            }
        } else if (isTransient) {
            framesSinceTransient = 0
            applyTonalityWeightedPhaseVocoder(hopSynth, stretchAmount, framePower)
            // Soft attack transient phase blending preserves drum punch while preventing bass clicks
            for (k in minFluxBin..hN) {
                val prevP = prevPower[k] + 1e-24f
                val fluxRatio = power[k] / prevP
                if (fluxRatio > 1.08f) {
                    val tBlend = ((fluxRatio - 1.08f) / 0.55f).coerceIn(0f, 1f)
                    if (tBlend >= 0.99f) {
                        outLRe[k] = specLRe[k]
                        outLIm[k] = specLIm[k]
                        if (c >= 2) {
                            outRRe[k] = specRRe[k]
                            outRIm[k] = specRIm[k]
                        }
                    } else {
                        // Rotate phase smoothly toward analysis attack phase while preserving amplitude
                        val invB = 1f - tBlend
                        val oL = outLRe[k] * invB + specLRe[k] * tBlend
                        val oLi = outLIm[k] * invB + specLIm[k] * tBlend
                        val curMagL = sqrt(specLRe[k] * specLRe[k] + specLIm[k] * specLIm[k])
                        val blendMagL = sqrt(oL * oL + oLi * oLi) + 1e-20f
                        val scaleL = curMagL / blendMagL
                        outLRe[k] = oL * scaleL
                        outLIm[k] = oLi * scaleL
                        if (c >= 2) {
                            val oR = outRRe[k] * invB + specRRe[k] * tBlend
                            val oRi = outRIm[k] * invB + specRIm[k] * tBlend
                            val curMagR = sqrt(specRRe[k] * specRRe[k] + specRIm[k] * specRIm[k])
                            val blendMagR = sqrt(oR * oR + oRi * oRi) + 1e-20f
                            val scaleR = curMagR / blendMagR
                            outRRe[k] = oR * scaleR
                            outRIm[k] = oRi * scaleR
                        }
                    }
                }
            }
        } else {
            framesSinceTransient++
            applyTonalityWeightedPhaseVocoder(hopSynth, stretchAmount, framePower)
        }

        // Cepstral True-Envelope vocal formant pre-warp before pitch resampling
        if (preserveFormants && abs(pitchFactor - 1.0f) > 0.015f) {
            applyTrueEnvelopeFormantPreWarp(pitchFactor, framePower)
        }

        System.arraycopy(outLRe, 0, prevSynthLRe, 0, hN + 1)
        System.arraycopy(outLIm, 0, prevSynthLIm, 0, hN + 1)
        if (c >= 2) {
            System.arraycopy(outRRe, 0, prevSynthRRe, 0, hN + 1)
            System.arraycopy(outRIm, 0, prevSynthRIm, 0, hN + 1)
        }
        System.arraycopy(power, 0, prevPower, 0, hN + 1)
        System.arraycopy(mag, 0, prevMag, 0, hN + 1)
        hasPrevFrame = true

        // 3. Pack stereo/mono spectra into ONE IFFT, un-fftshift, and overlap-add
        if (c == 1) {
            fft.packOneReal(outLRe, outLIm, fftRe0, fftIm0)
            fft.inverseUnnormalized(fftRe0, fftIm0)
            ensureOlaCapacity(olaWritePos + n)
            val invN = 1f / n.toFloat()
            for (i in 0 until hN) {
                val w0 = hw[i] * invN
                val w1 = hw[hN + i] * invN
                val p0 = olaWritePos + i
                val p1 = olaWritePos + hN + i
                olaData[p0] += fftRe0[hN + i] * w0
                olaWeight[p0] += hw[i] * hw[i]
                olaData[p1] += fftRe0[i] * w1
                olaWeight[p1] += hw[hN + i] * hw[hN + i]
            }
        } else {
            fft.packTwoReal(outLRe, outLIm, outRRe, outRIm, fftRe0, fftIm0)
            fft.inverseUnnormalized(fftRe0, fftIm0)
            ensureOlaCapacity(olaWritePos + n)
            val invN = 1f / n.toFloat()
            val wp = olaWritePos
            for (i in 0 until hN) {
                val w0 = hw[i] * invN
                val w1 = hw[hN + i] * invN
                val f0 = wp + i
                val f1 = wp + hN + i
                val d0 = f0 * c
                val d1 = f1 * c

                val l0 = fftRe0[hN + i] * w0
                val r0 = fftIm0[hN + i] * w0
                olaData[d0] += l0
                olaData[d0 + 1] += r0
                if (c > 2) {
                    val mid0 = (l0 + r0) * 0.5f
                    for (ex in 2 until c) olaData[d0 + ex] += mid0
                }
                olaWeight[f0] += hw[i] * hw[i]

                val l1 = fftRe0[i] * w1
                val r1 = fftIm0[i] * w1
                olaData[d1] += l1
                olaData[d1 + 1] += r1
                if (c > 2) {
                    val mid1 = (l1 + r1) * 0.5f
                    for (ex in 2 until c) olaData[d1 + ex] += mid1
                }
                olaWeight[f1] += hw[hN + i] * hw[hN + i]
            }
        }

        advanceOlaWritePos(hopSynth)
    }

    /**
     * 2-Pass Real-Cepstrum True-Envelope Spectral Estimator.
     * Tracks the upper spectral peak contour rather than dipping into pitch-harmonic valleys,
     * keeping shifted vocals natural, bright, and free of nasal artifacts.
     */
    private fun applyTrueEnvelopeFormantPreWarp(pitchFactor: Float, preFramePower: Float) {
        val n = fftSize
        val hN = halfN
        val eps = 1e-4f
        for (k in 0..hN) {
            logMag[k] = ln(mag[k] + eps)
        }

        // Pass 1: initial low-quefrency cepstral envelope
        cepsRe[0] = logMag[0]
        cepsRe[hN] = logMag[hN]
        for (k in 1 until hN) {
            val v = logMag[k]
            cepsRe[k] = v
            cepsRe[n - k] = v
        }
        cepsIm.fill(0f)
        cepstrumLifterPass()

        // Pass 2: True-Envelope refinement clamps spectrum upward onto harmonic peaks
        cepsRe[0] = max(logMag[0], cepsRe[0])
        cepsRe[hN] = max(logMag[hN], cepsRe[hN])
        for (k in 1 until hN) {
            val v = max(logMag[k], cepsRe[k])
            cepsRe[k] = v
            cepsRe[n - k] = v
        }
        cepsIm.fill(0f)
        cepstrumLifterPass()

        for (k in 0..hN) {
            envLog[k] = cepsRe[k]
        }

        val c = channels
        var postPower = 0f
        val lowStart = minFormantBin
        for (k in 1 until hN) {
            val gain = if (k < lowStart) {
                1f
            } else {
                val targetBinF = k * pitchFactor
                val envTarget = if (targetBinF >= hN) {
                    envLog[hN]
                } else {
                    val b0 = targetBinF.toInt().coerceIn(0, hN - 1)
                    val alpha = targetBinF - b0
                    envLog[b0] + alpha * (envLog[b0 + 1] - envLog[b0])
                }
                exp((envTarget - envLog[k]).toDouble()).toFloat().coerceIn(0.45f, 1.85f)
            }
            outLRe[k] *= gain
            outLIm[k] *= gain
            postPower += outLRe[k] * outLRe[k] + outLIm[k] * outLIm[k]
            if (c >= 2) {
                outRRe[k] *= gain
                outRIm[k] *= gain
                postPower += outRRe[k] * outRRe[k] + outRIm[k] * outRIm[k]
            }
        }

        if (postPower > 1e-12f && preFramePower > 1e-12f) {
            val rmsScale = sqrt((preFramePower / postPower).coerceIn(0.55f, 1.65f))
            val smoothScale = 1f + 0.78f * (rmsScale - 1f)
            for (k in 1 until hN) {
                outLRe[k] *= smoothScale
                outLIm[k] *= smoothScale
                if (c >= 2) {
                    outRRe[k] *= smoothScale
                    outRIm[k] *= smoothScale
                }
            }
        }
    }

    private fun cepstrumLifterPass() {
        val n = fftSize
        val invN = 1f / n.toFloat()
        val order = cepstrumOrder
        fft.inverseUnnormalized(cepsRe, cepsIm)

        cepsRe[0] *= invN
        for (q in 1..order) {
            val w = (0.5f * (1f + cos(PI * q.toDouble() / order.toDouble()).toFloat())) * invN
            cepsRe[q] *= w
            cepsRe[n - q] *= w
        }
        if (order + 1 < n - order) {
            cepsRe.fill(0f, order + 1, n - order)
        }
        cepsIm.fill(0f)
        fft.forward(cepsRe, cepsIm)
    }

    private fun applyTonalityWeightedPhaseVocoder(
        hopSynth: Int,
        stretchAmount: Float,
        framePower: Float
    ) {
        val hN = halfN
        val c = channels
        val pow = power
        val pFloor = framePower * 1e-8f

        outLRe[0] = specLRe[0]
        outLIm[0] = 0f
        outLRe[hN] = specLRe[hN]
        outLIm[hN] = 0f
        if (c >= 2) {
            outRRe[0] = specRRe[0]
            outRIm[0] = 0f
            outRRe[hN] = specRRe[hN]
            outRIm[hN] = 0f
        }

        var rawCount = 0
        for (k in 1 until hN) {
            val pk = pow[k]
            if (pk > pFloor && pk >= pow[k - 1] && pk > pow[k + 1]) {
                if (rawCount > 0) {
                    val prevP = peakBins[rawCount - 1]
                    var valley = pk
                    for (v in (prevP + 1) until k) {
                        if (pow[v] < valley) valley = pow[v]
                    }
                    if (valley > 0.62f * min(pow[prevP], pk)) {
                        if (pk > pow[prevP]) {
                            peakBins[rawCount - 1] = k
                        }
                        continue
                    }
                }
                if (rawCount < peakCountMax) {
                    peakBins[rawCount++] = k
                }
            }
        }

        if (rawCount == 0) {
            System.arraycopy(specLRe, 1, outLRe, 1, hN - 1)
            System.arraycopy(specLIm, 1, outLIm, 1, hN - 1)
            if (c >= 2) {
                System.arraycopy(specRRe, 1, outRRe, 1, hN - 1)
                System.arraycopy(specRIm, 1, outRIm, 1, hN - 1)
            }
            return
        }

        var basinStart = 1
        for (idx in 0 until rawCount) {
            val p = peakBins[idx]
            val basinEnd = if (idx + 1 < rawCount) {
                val nextP = peakBins[idx + 1]
                var minBin = p
                var minVal = pow[p]
                for (v in (p + 1) until nextP) {
                    if (pow[v] < minVal) {
                        minVal = pow[v]
                        minBin = v
                    }
                }
                minBin.coerceIn(p, nextP - 1)
            } else {
                hN - 1
            }

            val pk = pow[p]
            val lReP = specLRe[p]
            val lImP = specLIm[p]
            val crossIm = if (c == 1) {
                derivLIm[p] * lReP - derivLRe[p] * lImP
            } else {
                (derivLIm[p] * lReP - derivLRe[p] * lImP) +
                    (derivRIm[p] * specRRe[p] - derivRRe[p] * specRIm[p])
            }
            var deltaOmega = (-crossIm / (pk + 1e-24f)).coerceIn(-maxFreqDev, maxFreqDev)

            if (p in 2 until (hN - 1)) {
                val mL = mag[p - 1]
                val mC = mag[p]
                val mR = mag[p + 1]
                val denom = mL - 2f * mC + mR
                if (denom < -1e-7f) {
                    val parabBinShift = (0.5f * (mL - mR) / denom).coerceIn(-0.6f, 0.6f)
                    val parabOmega = parabBinShift * binOmega
                    val bound = 0.58f * binOmega
                    deltaOmega = deltaOmega.coerceIn(parabOmega - bound, parabOmega + bound)
                }
            }
            val omegaTrue = p * binOmega + deltaOmega

            // Track peak center +/-1 bin across vibrato/pitch-bends without losing lock
            var prevBin = p
            var bestPrevP = prevPower[p]
            if (p > 1 && prevPower[p - 1] > 1.32f * bestPrevP) {
                bestPrevP = prevPower[p - 1]
                prevBin = p - 1
            }
            if (p + 1 < hN && prevPower[p + 1] > 1.32f * bestPrevP) {
                prevBin = p + 1
            }

            // Continuous spectral tonality index (0 = flat noise, 1 = sharp tonal harmonic)
            val edgeVal = 0.5f * (pow[basinStart] + pow[basinEnd])
            val prominence = pk / (edgeVal + 1e-24f)
            val peakTonality = ((prominence - 1.15f) / 3.2f).coerceIn(0f, 1f)

            var noiseJitter = 0f
            if (p > noiseStartBin && stretchAmount > 0.05f && peakTonality < 0.72f) {
                val noiseWeight = (1f - peakTonality) * stretchAmount * 0.34f
                noiseJitter = nextRandomSigned() * PI.toFloat() * noiseWeight
            }

            val phaseAdvance = hopSynth * omegaTrue
            val anaPhaseL = atan2(lImP, lReP)
            val prevLRe = prevSynthLRe[prevBin]
            val prevLIm = prevSynthLIm[prevBin]
            val newSynthL = if (prevLRe * prevLRe + prevLIm * prevLIm > 1e-24f) {
                atan2(prevLIm, prevLRe) + phaseAdvance + noiseJitter
            } else {
                anaPhaseL
            }
            val rotL = wrapPhase(newSynthL - anaPhaseL)
            val cosL = cos(rotL)
            val sinL = sin(rotL)

            val valleyThreshold = pk * 0.045f
            val maxDist = max(3, max(p - basinStart, basinEnd - p))
            val nonPeakBaseLock = 0.25f + 0.38f * peakTonality

            if (c == 1) {
                for (k in basinStart..basinEnd) {
                    val r = specLRe[k]
                    val im = specLIm[k]
                    val dist = abs(k - p)
                    if (dist <= 2 || pow[k] >= valleyThreshold) {
                        outLRe[k] = r * cosL - im * sinL
                        outLIm[k] = r * sinL + im * cosL
                    } else {
                        val t = ((dist - 2).toFloat() / (maxDist - 2).coerceAtLeast(1)).coerceIn(0f, 1f)
                        val cosWin = 0.5f * (1f + cos(PI * t.toDouble()).toFloat())
                        val w = nonPeakBaseLock + (1f - nonPeakBaseLock) * cosWin
                        val cs = cos(rotL * w)
                        val sn = sin(rotL * w)
                        outLRe[k] = r * cs - im * sn
                        outLIm[k] = r * sn + im * cs
                    }
                }
            } else {
                val rReP = specRRe[p]
                val rImP = specRIm[p]
                val anaPhaseR = atan2(rImP, rReP)
                val prevRRe = prevSynthRRe[prevBin]
                val prevRIm = prevSynthRIm[prevBin]
                val rawSynthR = if (prevRRe * prevRRe + prevRIm * prevRIm > 1e-24f) {
                    atan2(prevRIm, prevRRe) + phaseAdvance + noiseJitter
                } else {
                    anaPhaseR
                }

                val powL = lReP * lReP + lImP * lImP
                val powR = rReP * rReP + rImP * rImP
                val minPow = min(powL, powR)
                val maxPow = max(powL, powR)
                val newSynthR = if (minPow > 0.04f * pk && maxPow > 1e-24f) {
                    val panRatio = minPow / maxPow
                    val baseCoh = (if (p <= noiseStartBin) 0.32f else 0.16f) * (0.4f + 0.6f * peakTonality)
                    val cohRate = baseCoh * panRatio
                    val targetDiff = wrapPhase(anaPhaseR - anaPhaseL)
                    val curDiff = wrapPhase(rawSynthR - newSynthL)
                    newSynthL + curDiff + cohRate * wrapPhase(targetDiff - curDiff)
                } else {
                    rawSynthR
                }

                val rotR = wrapPhase(newSynthR - anaPhaseR)
                val cosR = cos(rotR)
                val sinR = sin(rotR)

                for (k in basinStart..basinEnd) {
                    val lr = specLRe[k]; val li = specLIm[k]
                    val rr = specRRe[k]; val ri = specRIm[k]
                    val dist = abs(k - p)
                    if (dist <= 2 || pow[k] >= valleyThreshold) {
                        outLRe[k] = lr * cosL - li * sinL
                        outLIm[k] = lr * sinL + li * cosL
                        outRRe[k] = rr * cosR - ri * sinR
                        outRIm[k] = rr * sinR + ri * cosR
                    } else {
                        val t = ((dist - 2).toFloat() / (maxDist - 2).coerceAtLeast(1)).coerceIn(0f, 1f)
                        val cosWin = 0.5f * (1f + cos(PI * t.toDouble()).toFloat())
                        val w = nonPeakBaseLock + (1f - nonPeakBaseLock) * cosWin
                        val csL = cos(rotL * w); val snL = sin(rotL * w)
                        val csR = cos(rotR * w); val snR = sin(rotR * w)
                        outLRe[k] = lr * csL - li * snL
                        outLIm[k] = lr * snL + li * csL
                        outRRe[k] = rr * csR - ri * snR
                        outRIm[k] = rr * snR + ri * csR
                    }
                }
            }

            basinStart = basinEnd + 1
        }
    }

    private fun wrapPhase(angle: Float): Float {
        var a = angle
        val twoPi = (2.0 * PI).toFloat()
        val piF = PI.toFloat()
        while (a > piF) a -= twoPi
        while (a < -piF) a += twoPi
        return a
    }

    private fun nextRandomSigned(): Float {
        var x = prngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        prngState = x
        return (x ushr 8) * (1f / 8388608f) - 1f
    }

    private fun advanceOlaWritePos(hopSynth: Int) {
        val grainEnd = olaWritePos + fftSize
        if (grainEnd > olaAvailableEnd) {
            olaAvailableEnd = grainEnd
        }
        olaWritePos += hopSynth
    }

    private fun emitFromOla(dstInterleaved: FloatArray, dstSampleOffset: Int, frameCount: Int) {
        val c = channels
        val ola = olaData
        val weights = olaWeight
        if (c == 1) {
            for (i in 0 until frameCount) {
                val w = weights[i]
                dstInterleaved[dstSampleOffset + i] = if (w > 0.08f) ola[i] / w else ola[i]
            }
        } else if (c == 2) {
            var dIdx = dstSampleOffset
            var sIdx = 0
            for (i in 0 until frameCount) {
                val w = weights[i]
                if (w > 0.08f) {
                    val invW = 1f / w
                    dstInterleaved[dIdx] = ola[sIdx] * invW
                    dstInterleaved[dIdx + 1] = ola[sIdx + 1] * invW
                } else {
                    dstInterleaved[dIdx] = ola[sIdx]
                    dstInterleaved[dIdx + 1] = ola[sIdx + 1]
                }
                sIdx += 2
                dIdx += 2
            }
        } else {
            var dIdx = dstSampleOffset
            var sIdx = 0
            for (i in 0 until frameCount) {
                val w = weights[i]
                val invW = if (w > 0.08f) 1f / w else 1f
                for (ch in 0 until c) {
                    dstInterleaved[dIdx + ch] = ola[sIdx + ch] * invW
                }
                sIdx += c
                dIdx += c
            }
        }
    }

    private fun shiftOlaBuffer(framesToShift: Int) {
        if (framesToShift <= 0) return
        val c = channels
        val totalValid = max(olaAvailableEnd, olaWritePos + fftSize)
        val remaining = (totalValid - framesToShift).coerceAtLeast(0)
        if (remaining > 0) {
            System.arraycopy(olaData, framesToShift * c, olaData, 0, remaining * c)
            System.arraycopy(olaWeight, framesToShift, olaWeight, 0, remaining)
        }
        val zeroFrom = remaining
        val zeroEnd = min(olaWeight.size, totalValid + framesToShift)
        if (zeroEnd > zeroFrom) {
            olaData.fill(0f, zeroFrom * c, min(olaData.size, zeroEnd * c))
            olaWeight.fill(0f, zeroFrom, zeroEnd)
        }
        olaWritePos = max(0, olaWritePos - framesToShift)
        olaAvailableEnd = max(0, olaAvailableEnd - framesToShift)
    }

    private fun ensureInCapacity(requiredFrames: Int) {
        val needed = requiredFrames * channels
        if (needed <= inData.size) return
        val newCap = max(needed, inData.size * 2)
        inData = inData.copyOf(newCap)
    }

    private fun ensureOlaCapacity(requiredFrames: Int) {
        if (requiredFrames <= olaWeight.size) return
        val newFrames = max(requiredFrames, olaWeight.size * 2)
        olaData = olaData.copyOf(newFrames * channels)
        olaWeight = olaWeight.copyOf(newFrames)
    }
}
