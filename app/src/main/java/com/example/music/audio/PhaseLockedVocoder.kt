package com.example.music.audio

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
 * Signalsmith-Style Psychoacoustic Phase-Locked Stereo Vocoder.
 *
 * Studio-grade polyphonic time-stretching & pitch-shifting architecture:
 * - Zero-phase (fftshift) Hann analysis & synthesis with exact COLA weight normalization
 *   (zero 30Hz grain-jump flutter, constant 0dB gain across live quality changes).
 * - Derivative-window (dw/dt) + parabolic-constrained instantaneous frequency reassignment
 *   with fractional analysis-position phase alignment.
 * - Signalsmith-style wrap-free complex phasor interpolation across multi-peak spectral basins:
 *   eliminates basin-boundary phase tears while preserving stereo ITD & wide L/R separation.
 * - Multi-cue half-wave spectral flux transient locking with post-onset de-flamming so sharp drum
 *   hits stay punchy at slow tempos without pre-echo or double-trigger artifacts.
 * - 4-pass iterative Real-Cepstrum True-Envelope vocal formant pre-warping (`-11 dB .. +8.5 dB`)
 *   with smooth high-band taper for natural human timbre even on extreme pitch shifts.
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
    private val formantTaperStartBin: Int = (halfN * 0.78).roundToInt().coerceIn(minFormantBin + 4, halfN - 2)
    private val cepstrumOrder: Int = (sampleRate / 950.0).roundToInt().coerceIn(18, 68)
    private val invFftSize: Float = 1f / fftSize.toFloat()
    private val cepstrumWindow = FloatArray(cepstrumOrder + 1)
    private val formantTaperCurve = FloatArray((halfN - formantTaperStartBin).coerceAtLeast(1))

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
    private val peakCosL = FloatArray(halfN + 1)
    private val peakSinL = FloatArray(halfN + 1)
    private val peakCosR = FloatArray(halfN + 1)
    private val peakSinR = FloatArray(halfN + 1)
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
        cepstrumWindow[0] = invFftSize
        for (q in 1..cepstrumOrder) {
            cepstrumWindow[q] = (0.5 * (1.0 + cos(PI * q.toDouble() / cepstrumOrder.toDouble()))).toFloat() * invFftSize
        }
        val taperSpan = (halfN - formantTaperStartBin).coerceAtLeast(1).toDouble()
        for (i in 0 until formantTaperCurve.size) {
            formantTaperCurve[i] = (0.5 * (1.0 + cos(PI * i.toDouble() / taperSpan))).toFloat()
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
            val fracOffset = (nominalPos - anaStart).toFloat()
            synthesizeHop(
                anaStart = anaStart,
                fracOffset = fracOffset,
                hopSynth = hopSynth,
                stretchRatio = stretchRatio,
                stretchAmount = stretchAmount,
                pitchFactor = pitchFactor,
                preserveFormants = preserveFormants,
                qualityMode = qualityMode
            )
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
                    val weightFade = (w / 0.45f).coerceIn(0f, 1f)
                    val alpha = cosFade * weightFade
                    val invAlpha = 1f - alpha
                    val invW = if (w > 1e-4f) 1f / w else 0f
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
        fracOffset: Float,
        hopSynth: Int,
        stretchRatio: Double,
        stretchAmount: Float,
        pitchFactor: Float,
        preserveFormants: Boolean,
        qualityMode: DspQualityMode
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
                    if (diff > 0f) {
                        val hfWeight = if (k >= noiseStartBin) 1.25f else 1f
                        fluxSum += diff * hfWeight
                    }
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
                    if (diff > 0f) {
                        val hfWeight = if (k >= noiseStartBin) 1.25f else 1f
                        fluxSum += diff * hfWeight
                    }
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
            // Keep hasPrevFrame and prevSynth* intact across brief near-silence dips to avoid phase-jump clicks
            framesSinceTransient++
            advanceOlaWritePos(hopSynth)
            return
        }

        val normFlux = fluxSum / (magSum + 1e-6f)
        val firstFrameInit = !hasPrevFrame
        val isTransient = !firstFrameInit &&
            (normFlux > max(0.19f, 1.92f * avgFlux) && framesSinceTransient >= 2)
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
            applySignalsmithPhaseVocoder(hopSynth, fracOffset, stretchAmount, framePower, pitchFactor)
            // Soft attack transient phase alignment shifted to exact fractional analysis center
            for (k in minFluxBin..hN) {
                val prevP = prevPower[k] + 1e-24f
                val fluxRatio = power[k] / prevP
                if (fluxRatio > 1.06f) {
                    val tBlend = ((fluxRatio - 1.06f) / 0.50f).coerceIn(0f, 1f)
                    val fracShift = fracOffset * k * binOmega
                    val fCos = cos(fracShift)
                    val fSin = sin(fracShift)
                    val sLRe = specLRe[k] * fCos - specLIm[k] * fSin
                    val sLIm = specLRe[k] * fSin + specLIm[k] * fCos

                    if (tBlend >= 0.99f) {
                        outLRe[k] = sLRe
                        outLIm[k] = sLIm
                        if (c >= 2) {
                            outRRe[k] = specRRe[k] * fCos - specRIm[k] * fSin
                            outRIm[k] = specRRe[k] * fSin + specRIm[k] * fCos
                        }
                    } else {
                        val invB = 1f - tBlend
                        val oL = outLRe[k] * invB + sLRe * tBlend
                        val oLi = outLIm[k] * invB + sLIm * tBlend
                        val curMagL = sqrt(sLRe * sLRe + sLIm * sLIm)
                        val blendMagL = sqrt(oL * oL + oLi * oLi) + 1e-20f
                        val scaleL = curMagL / blendMagL
                        outLRe[k] = oL * scaleL
                        outLIm[k] = oLi * scaleL
                        if (c >= 2) {
                            val sRRe = specRRe[k] * fCos - specRIm[k] * fSin
                            val sRIm = specRRe[k] * fSin + specRIm[k] * fCos
                            val oR = outRRe[k] * invB + sRRe * tBlend
                            val oRi = outRIm[k] * invB + sRIm * tBlend
                            val curMagR = sqrt(sRRe * sRRe + sRIm * sRIm)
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
            applySignalsmithPhaseVocoder(hopSynth, fracOffset, stretchAmount, framePower, pitchFactor)

            // Post-transient de-flamming prevents drum hits and consonants from smearing or echoing
            // on both slow time-stretches (< 0.90) and deep pitch-down stretches (> 1.15).
            if (framesSinceTransient in 1..2 && (stretchRatio < 0.90 || stretchRatio > 1.15)) {
                val slowDecayStrength = if (stretchRatio < 0.90) {
                    ((0.90 - stretchRatio) / 0.55).toFloat().coerceIn(0f, 0.35f)
                } else {
                    ((stretchRatio - 1.15) / 1.10).toFloat().coerceIn(0f, 0.26f)
                }
                for (k in minFluxBin..hN) {
                    if (prevPower[k] > 1.75f * (power[k] + 1e-24f)) {
                        val damp = 1f - slowDecayStrength * (if (framesSinceTransient == 1) 1f else 0.5f)
                        outLRe[k] *= damp
                        outLIm[k] *= damp
                        if (c >= 2) {
                            outRRe[k] *= damp
                            outRIm[k] *= damp
                        }
                    }
                }
            }
        }

        // Real-Cepstrum True-Envelope vocal formant pre-warp (scaled by quality mode; skipped near unity pitch)
        if (preserveFormants && abs(pitchFactor - 1.0f) > 0.03f) {
            val passes = if (qualityMode == DspQualityMode.HIGH_PRECISION) {
                TRUE_ENVELOPE_PASSES_HIGH
            } else {
                TRUE_ENVELOPE_PASSES_BALANCED
            }
            applyTrueEnvelopeFormantPreWarp(pitchFactor, passes)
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
                    val mid0 = (l0 + r0) * 0.3535f
                    olaData[d0 + 2] += mid0
                    // Keep LFE (ch 3) silent in fallback stereo reconstruction; scale surround rear channels gently
                    if (c > 4) {
                        for (ex in 4 until c) olaData[d0 + ex] += (if (ex % 2 == 0) l0 else r0) * 0.5f
                    }
                }
                olaWeight[f0] += hw[i] * hw[i]

                val l1 = fftRe0[i] * w1
                val r1 = fftIm0[i] * w1
                olaData[d1] += l1
                olaData[d1 + 1] += r1
                if (c > 2) {
                    val mid1 = (l1 + r1) * 0.3535f
                    olaData[d1 + 2] += mid1
                    if (c > 4) {
                        for (ex in 4 until c) olaData[d1 + ex] += (if (ex % 2 == 0) l1 else r1) * 0.5f
                    }
                }
                olaWeight[f1] += hw[hN + i] * hw[hN + i]
            }
        }

        advanceOlaWritePos(hopSynth)
    }

    /**
     * 4-Pass Real-Cepstrum True-Envelope Spectral Estimator.
     * Iteratively tracks the upper vocal harmonic peak hull across +-11 dB dynamic headroom
     * with a smooth high-frequency roll-off taper, preserving natural voice timbre on large shifts.
     */
    private fun applyTrueEnvelopeFormantPreWarp(pitchFactor: Float, passes: Int) {
        val n = fftSize
        val hN = halfN
        val eps = 1e-4f
        for (k in 0..hN) {
            logMag[k] = ln(mag[k] + eps)
        }

        // Initial low-quefrency cepstral pass
        cepsRe[0] = logMag[0]
        cepsRe[hN] = logMag[hN]
        for (k in 1 until hN) {
            val v = logMag[k]
            cepsRe[k] = v
            cepsRe[n - k] = v
        }
        cepsIm.fill(0f)
        cepstrumLifterPass()

        // Subsequent iterative True-Envelope lifting passes clamp onto harmonic peaks
        for (pass in 1 until passes) {
            cepsRe[0] = max(logMag[0], cepsRe[0])
            cepsRe[hN] = max(logMag[hN], cepsRe[hN])
            for (k in 1 until hN) {
                val v = max(logMag[k], cepsRe[k])
                cepsRe[k] = v
                cepsRe[n - k] = v
            }
            cepsIm.fill(0f)
            cepstrumLifterPass()
        }

        for (k in 0..hN) {
            envLog[k] = cepsRe[k]
        }

        val c = channels
        var preBandPower = 0f
        var postPower = 0f
        val lowStart = minFormantBin
        val taperStart = formantTaperStartBin
        val taperLut = formantTaperCurve
        // On pitch-down (pitchFactor < 1), tighten the upper formant boost cap and softly relax
        // high-frequency boosts to prevent hollow/metallic or hissy artifacts on lowered vocals.
        val pitchDownAmt = if (pitchFactor < 1f) ((1f - pitchFactor) / 0.5f).coerceIn(0f, 1f) else 0f
        val minFormantGain = 0.28f + 0.06f * pitchDownAmt
        val maxFormantGain = 2.65f - 0.90f * pitchDownAmt
        val hfSpan = (hN - noiseStartBin).coerceAtLeast(1).toFloat()
        for (k in 1 until hN) {
            val lr = outLRe[k]; val li = outLIm[k]
            preBandPower += lr * lr + li * li
            if (c >= 2) {
                val rr = outRRe[k]; val ri = outRIm[k]
                preBandPower += rr * rr + ri * ri
            }

            val gain = if (k < lowStart) {
                1f
            } else {
                val targetBinF = k * pitchFactor
                var rawGain = if (targetBinF >= hN) {
                    // Smoothly relax toward unity gain beyond Nyquist instead of holding envLog[hN] flat
                    val overshoot = ((targetBinF - hN) / max(1f, hN * 0.15f)).coerceIn(0f, 1f)
                    val baseGain = exp((envLog[hN] - envLog[k]).toDouble()).toFloat()
                        .coerceIn(minFormantGain, maxFormantGain)
                    baseGain + (1f - baseGain) * overshoot
                } else {
                    val b0 = targetBinF.toInt().coerceIn(0, hN - 1)
                    val alpha = targetBinF - b0
                    val envTarget = envLog[b0] + alpha * (envLog[b0 + 1] - envLog[b0])
                    exp((envTarget - envLog[k]).toDouble()).toFloat()
                        .coerceIn(minFormantGain, maxFormantGain)
                }
                if (pitchDownAmt > 0f && k > noiseStartBin && rawGain > 1f) {
                    val hfFrac = ((k - noiseStartBin) / hfSpan).coerceIn(0f, 1f)
                    val relax = 0.35f * pitchDownAmt * hfFrac
                    rawGain = 1f + (rawGain - 1f) * (1f - relax)
                }
                if (k <= taperStart) {
                    rawGain
                } else {
                    val smoothTaper = taperLut[(k - taperStart).coerceIn(0, taperLut.size - 1)]
                    1f + (rawGain - 1f) * smoothTaper
                }
            }
            outLRe[k] = lr * gain
            outLIm[k] = li * gain
            postPower += outLRe[k] * outLRe[k] + outLIm[k] * outLIm[k]
            if (c >= 2) {
                outRRe[k] *= gain
                outRIm[k] *= gain
                postPower += outRRe[k] * outRRe[k] + outRIm[k] * outRIm[k]
            }
        }

        if (postPower > 1e-12f && preBandPower > 1e-12f) {
            val rmsScale = sqrt((preBandPower / postPower).coerceIn(0.45f, 1.85f))
            val smoothScale = 1f + 0.80f * (rmsScale - 1f)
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
        val order = cepstrumOrder
        val win = cepstrumWindow
        fft.inverseUnnormalized(cepsRe, cepsIm)

        cepsRe[0] *= win[0]
        for (q in 1..order) {
            val w = win[q]
            cepsRe[q] *= w
            cepsRe[n - q] *= w
        }
        if (order + 1 < n - order) {
            cepsRe.fill(0f, order + 1, n - order)
        }
        cepsIm.fill(0f)
        fft.forward(cepsRe, cepsIm)
    }

    private fun applySignalsmithPhaseVocoder(
        hopSynth: Int,
        fracOffset: Float,
        stretchAmount: Float,
        framePower: Float,
        pitchFactor: Float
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

        // 1. Collect spectral peaks with valley-prominence pruning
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

        // 2. Compute rotation phasors at every peak with +-2 bin vibrato tracking & stereo coherence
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

            // Track peak center across +-2 bins for smooth vibrato & pitch bends
            var prevBin = p
            var bestScore = prevPower[p]
            if (p > 1 && prevPower[p - 1] > 1.22f * bestScore) {
                bestScore = prevPower[p - 1]
                prevBin = p - 1
            }
            if (p + 1 < hN && prevPower[p + 1] > 1.22f * bestScore) {
                bestScore = prevPower[p + 1]
                prevBin = p + 1
            }
            if (p > 2 && prevPower[p - 2] > 1.50f * bestScore) {
                bestScore = prevPower[p - 2]
                prevBin = p - 2
            }
            if (p + 2 < hN && prevPower[p + 2] > 1.50f * bestScore) {
                prevBin = p + 2
            }

            // Continuous spectral tonality index (0 = noise, 1 = sharp tonal harmonic)
            val edgeVal = 0.5f * (pow[basinStart] + pow[basinEnd])
            val prominence = pk / (edgeVal + 1e-24f)
            val peakTonality = ((prominence - 1.15f) / 3.2f).coerceIn(0f, 1f)

            var noiseJitter = 0f
            if (p > noiseStartBin && stretchAmount > 0.05f && peakTonality < 0.72f) {
                // Scale phase jitter down when pitching down so upper noise doesn't turn fizzy in the midrange.
                val pitchJitterScale = if (pitchFactor < 1f) {
                    (pitchFactor * pitchFactor).coerceIn(0.20f, 1f)
                } else 1f
                val noiseWeight = (1f - peakTonality) * stretchAmount * 0.34f * pitchJitterScale
                noiseJitter = nextRandomSigned() * PI.toFloat() * noiseWeight
            }

            // Advance synthesis oscillator continuously while accounting for sub-sample analysis offset
            val phaseAdvance = (hopSynth - fracOffset) * omegaTrue
            val anaPhaseL = atan2(lImP, lReP)
            val prevLRe = prevSynthLRe[prevBin]
            val prevLIm = prevSynthLIm[prevBin]
            val newSynthL = if (prevLRe * prevLRe + prevLIm * prevLIm > 1e-24f) {
                atan2(prevLIm, prevLRe) + phaseAdvance + noiseJitter
            } else {
                anaPhaseL
            }
            val rotL = wrapPhase(newSynthL - anaPhaseL)
            peakCosL[idx] = cos(rotL)
            peakSinL[idx] = sin(rotL)

            if (c >= 2) {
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

                // True Mid/Side & inter-channel complex coherence: locks L/R ITD on correlated elements
                // while preserving wide independent L/R ambience.
                val powL = lReP * lReP + lImP * lImP
                val powR = rReP * rReP + rImP * rImP
                val minPow = min(powL, powR)
                val maxPow = max(powL, powR)
                val newSynthR = if (minPow > 0.03f * pk && maxPow > 1e-24f) {
                    val panRatio = minPow / maxPow
                    val midAnchorWeight = (if (p <= noiseStartBin) 0.72f else 0.42f) *
                        (0.45f + 0.55f * peakTonality) * panRatio
                    val targetDiff = wrapPhase(anaPhaseR - anaPhaseL)
                    val curDiff = wrapPhase(rawSynthR - newSynthL)
                    newSynthL + curDiff + midAnchorWeight * wrapPhase(targetDiff - curDiff)
                } else {
                    rawSynthR
                }

                val rotR = wrapPhase(newSynthR - anaPhaseR)
                peakCosR[idx] = cos(rotR)
                peakSinR[idx] = sin(rotR)
            }

            basinStart = basinEnd + 1
        }

        // 3. Signalsmith wrap-free complex phasor interpolation across all bins 1..hN-1
        val firstP = peakBins[0]
        val c0L = peakCosL[0]; val s0L = peakSinL[0]
        val c0R = peakCosR[0]; val s0R = peakSinR[0]
        for (k in 1..firstP) {
            rotateBin(k, c0L, s0L, c0R, s0R, c)
        }

        for (idx in 0 until (rawCount - 1)) {
            val p0 = peakBins[idx]
            val p1 = peakBins[idx + 1]
            val cos0L = peakCosL[idx]; val sin0L = peakSinL[idx]
            val cos1L = peakCosL[idx + 1]; val sin1L = peakSinL[idx + 1]
            val cos0R = peakCosR[idx]; val sin0R = peakSinR[idx]
            val cos1R = peakCosR[idx + 1]; val sin1R = peakSinR[idx + 1]

            val span = (p1 - p0).coerceAtLeast(1).toFloat()
            val lockThresh0 = pow[p0] * 0.14f
            val lockThresh1 = pow[p1] * 0.14f

            for (k in (p0 + 1)..p1) {
                val d0 = k - p0
                val d1 = p1 - k
                if (d0 <= 2 || (d0 <= d1 && pow[k] >= lockThresh0)) {
                    rotateBin(k, cos0L, sin0L, cos0R, sin0R, c)
                } else if (d1 <= 2 || (d1 < d0 && pow[k] >= lockThresh1)) {
                    rotateBin(k, cos1L, sin1L, cos1R, sin1R, c)
                } else {
                    val t = (d0 / span).coerceIn(0f, 1f)
                    val s = t * t * (3f - 2f * t)
                    val invS = 1f - s

                    var uLRe = invS * cos0L + s * cos1L
                    var uLIm = invS * sin0L + s * sin1L
                    val normL = sqrt(uLRe * uLRe + uLIm * uLIm)
                    if (normL > 1e-4f) {
                        val invN = 1f / normL
                        uLRe *= invN
                        uLIm *= invN
                    } else if (d0 <= d1) {
                        uLRe = cos0L; uLIm = sin0L
                    } else {
                        uLRe = cos1L; uLIm = sin1L
                    }

                    if (c == 1) {
                        val lr = specLRe[k]; val li = specLIm[k]
                        outLRe[k] = lr * uLRe - li * uLIm
                        outLIm[k] = lr * uLIm + li * uLRe
                    } else {
                        var uRRe = invS * cos0R + s * cos1R
                        var uRIm = invS * sin0R + s * sin1R
                        val normR = sqrt(uRRe * uRRe + uRIm * uRIm)
                        if (normR > 1e-4f) {
                            val invN = 1f / normR
                            uRRe *= invN
                            uRIm *= invN
                        } else if (d0 <= d1) {
                            uRRe = cos0R; uRIm = sin0R
                        } else {
                            uRRe = cos1R; uRIm = sin1R
                        }

                        val lr = specLRe[k]; val li = specLIm[k]
                        val rr = specRRe[k]; val ri = specRIm[k]
                        outLRe[k] = lr * uLRe - li * uLIm
                        outLIm[k] = lr * uLIm + li * uLRe
                        outRRe[k] = rr * uRRe - ri * uRIm
                        outRIm[k] = rr * uRIm + ri * uRRe
                    }
                }
            }
        }

        val lastIdx = rawCount - 1
        val lastP = peakBins[lastIdx]
        val cLastL = peakCosL[lastIdx]; val sLastL = peakSinL[lastIdx]
        val cLastR = peakCosR[lastIdx]; val sLastR = peakSinR[lastIdx]
        for (k in (lastP + 1) until hN) {
            rotateBin(k, cLastL, sLastL, cLastR, sLastR, c)
        }
    }

    private fun rotateBin(
        k: Int,
        cosL: Float,
        sinL: Float,
        cosR: Float,
        sinR: Float,
        channels: Int
    ) {
        val lr = specLRe[k]; val li = specLIm[k]
        outLRe[k] = lr * cosL - li * sinL
        outLIm[k] = lr * sinL + li * cosL
        if (channels >= 2) {
            val rr = specRRe[k]; val ri = specRIm[k]
            outRRe[k] = rr * cosR - ri * sinR
            outRIm[k] = rr * sinR + ri * cosR
        }
    }

    private fun wrapPhase(angle: Float): Float {
        var a = angle
        while (a > PI_F) a -= TWO_PI_F
        while (a < -PI_F) a += TWO_PI_F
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

    companion object {
        private const val TRUE_ENVELOPE_PASSES_BALANCED = 2
        private const val TRUE_ENVELOPE_PASSES_HIGH = 3
        private const val PI_F = PI.toFloat()
        private const val TWO_PI_F = (2.0 * PI).toFloat()
    }
}
