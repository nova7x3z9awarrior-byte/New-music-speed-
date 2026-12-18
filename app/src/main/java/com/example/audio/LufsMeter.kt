package com.example.audio

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * ITU-R BS.1770-4 / EBU R128 Integrated Loudness Meter (LUFS / LKFS).
 *
 * Implements:
 * - Exact K-weighting 2-stage biquad filter bank (head-acoustics high-shelf + RLB high-pass)
 *   recomputed via bilinear transform for any sample rate.
 * - 400 ms sliding gating blocks with 100 ms hop (75% overlap).
 * - Dual-stage gating: `-70 LKFS` absolute gate followed by `-10 LU` relative gate.
 */
class LufsMeter(
    val sampleRate: Int,
    val channels: Int
) {
    private val safeSr = sampleRate.toDouble().coerceAtLeast(8000.0)
    private val chCount = channels.coerceAtLeast(1)

    // Stage 1: K-weighting high-shelf pre-filter
    private val s1b0: Double
    private val s1b1: Double
    private val s1b2: Double
    private val s1a1: Double
    private val s1a2: Double

    // Stage 2: RLB high-pass filter
    private val s2b0: Double
    private val s2b1: Double
    private val s2b2: Double
    private val s2a1: Double
    private val s2a2: Double

    private val s1x1 = DoubleArray(chCount)
    private val s1x2 = DoubleArray(chCount)
    private val s1y1 = DoubleArray(chCount)
    private val s1y2 = DoubleArray(chCount)

    private val s2x1 = DoubleArray(chCount)
    private val s2x2 = DoubleArray(chCount)
    private val s2y1 = DoubleArray(chCount)
    private val s2y2 = DoubleArray(chCount)

    private val channelWeights = DoubleArray(chCount) { ch ->
        when {
            chCount >= 5 && (ch == 3) -> 0.0 // LFE excluded per BS.1770-4
            chCount >= 5 && (ch == 4 || ch == 5) -> 1.41 // Surrounds (+1.5 dB)
            else -> 1.0
        }
    }

    // 400 ms block divided into four 100 ms sub-blocks (75% overlap)
    private val hopFrames = (safeSr * 0.100).roundToInt().coerceAtLeast(1)
    private val subBlockEnergies = DoubleArray(4)
    private var subBlockFilled = 0
    private var subBlockCount = 0
    private var curSubEnergy = 0.0
    private var curHopPos = 0

    // Stores weighted mean-square energy for each 400 ms block
    private var blockEnergies = DoubleArray(1024)
    private var blockCount = 0

    init {
        // Stage 1: High-shelf (+4 dB head-acoustics weighting)
        val f1 = 1681.974450955533
        val g1 = 3.999843853973347
        val q1 = 0.7071752369554196
        val k1 = tan(PI * f1 / safeSr)
        val vh = 10.0.pow(g1 / 20.0)
        val vb = vh.pow(0.4996667741545416)
        val a01 = 1.0 + k1 / q1 + k1 * k1
        s1b0 = (vh + vb * k1 / q1 + k1 * k1) / a01
        s1b1 = 2.0 * (k1 * k1 - vh) / a01
        s1b2 = (vh - vb * k1 / q1 + k1 * k1) / a01
        s1a1 = 2.0 * (k1 * k1 - 1.0) / a01
        s1a2 = (1.0 - k1 / q1 + k1 * k1) / a01

        // Stage 2: RLB High-pass
        val f2 = 38.13547087602444
        val q2 = 0.5003270373238773
        val k2 = tan(PI * f2 / safeSr)
        val a02 = 1.0 + k2 / q2 + k2 * k2
        s2b0 = 1.0 / a02
        s2b1 = -2.0 / a02
        s2b2 = 1.0 / a02
        s2a1 = 2.0 * (k2 * k2 - 1.0) / a02
        s2a2 = (1.0 - k2 / q2 + k2 * k2) / a02
    }

    fun reset() {
        s1x1.fill(0.0); s1x2.fill(0.0); s1y1.fill(0.0); s1y2.fill(0.0)
        s2x1.fill(0.0); s2x2.fill(0.0); s2y1.fill(0.0); s2y2.fill(0.0)
        subBlockEnergies.fill(0.0)
        subBlockFilled = 0
        subBlockCount = 0
        curSubEnergy = 0.0
        curHopPos = 0
        blockCount = 0
    }

    /** Feeds interleaved 32-bit float PCM frames into the loudness meter. */
    fun process(interleaved: FloatArray, frames: Int) {
        if (frames <= 0) return
        val c = chCount
        val hop = hopFrames
        val invHop = 1.0 / hop.toDouble()

        var idx = 0
        for (f in 0 until frames) {
            var frameWeightedSq = 0.0
            for (ch in 0 until c) {
                val raw = interleaved[idx + ch]
                val x = if (raw.isFinite()) raw.toDouble() else 0.0

                val y1 = s1b0 * x + s1b1 * s1x1[ch] + s1b2 * s1x2[ch] - s1a1 * s1y1[ch] - s1a2 * s1y2[ch]
                s1x2[ch] = s1x1[ch]; s1x1[ch] = x
                s1y2[ch] = s1y1[ch]; s1y1[ch] = y1

                val y2 = s2b0 * y1 + s2b1 * s2x1[ch] + s2b2 * s2x2[ch] - s2a1 * s2y1[ch] - s2a2 * s2y2[ch]
                s2x2[ch] = s2x1[ch]; s2x1[ch] = y1
                s2y2[ch] = s2y1[ch]; s2y1[ch] = y2

                frameWeightedSq += channelWeights[ch] * y2 * y2
            }
            curSubEnergy += frameWeightedSq
            curHopPos++
            if (curHopPos >= hop) {
                val subMeanSq = curSubEnergy * invHop
                subBlockEnergies[subBlockFilled and 3] = subMeanSq
                subBlockFilled++
                if (subBlockCount < 4) subBlockCount++
                curSubEnergy = 0.0
                curHopPos = 0

                if (subBlockCount == 4) {
                    val blockMeanSq = (
                        subBlockEnergies[0] +
                            subBlockEnergies[1] +
                            subBlockEnergies[2] +
                            subBlockEnergies[3]
                        ) * 0.25
                    appendBlock(blockMeanSq)
                }
            }
            idx += c
        }
    }

    private fun appendBlock(energy: Double) {
        if (blockCount >= blockEnergies.size) {
            blockEnergies = blockEnergies.copyOf(blockEnergies.size * 2)
        }
        blockEnergies[blockCount++] = energy
    }

    /**
     * Returns integrated loudness in LUFS (LKFS), or [Float.NEGATIVE_INFINITY] for digital silence.
     * Falls back cleanly to a partial block energy for very short (< 400 ms) audio clips.
     */
    fun getIntegratedLufs(): Float {
        if (blockCount == 0) {
            val totalEnergy = subBlockEnergies.sum() + (if (curHopPos > 0) curSubEnergy / curHopPos else 0.0)
            val totalSubs = subBlockCount + (if (curHopPos > 0) 1 else 0)
            if (totalSubs <= 0 || totalEnergy <= 1e-12) return Float.NEGATIVE_INFINITY
            val meanSq = totalEnergy / totalSubs.toDouble()
            return (-0.691 + 10.0 * log10(meanSq)).toFloat()
        }

        val absThreshold = 10.0.pow((-70.0 + 0.691) / 10.0)
        var absSum = 0.0
        var absCount = 0
        for (i in 0 until blockCount) {
            val e = blockEnergies[i]
            if (e > absThreshold) {
                absSum += e
                absCount++
            }
        }
        if (absCount == 0) return Float.NEGATIVE_INFINITY

        val absMean = absSum / absCount.toDouble()
        val relLufs = -0.691 + 10.0 * log10(absMean) - 10.0
        val relThreshold = 10.0.pow((relLufs + 0.691) / 10.0)

        var relSum = 0.0
        var relCount = 0
        for (i in 0 until blockCount) {
            val e = blockEnergies[i]
            if (e > absThreshold && e > relThreshold) {
                relSum += e
                relCount++
            }
        }
        if (relCount == 0) return Float.NEGATIVE_INFINITY

        val integrated = -0.691 + 10.0 * log10(relSum / relCount.toDouble())
        return integrated.toFloat()
    }

    /**
     * Computes linear makeup gain to reach [targetLufs] (default `-14.0 LUFS`) without letting
     * the sample true peak exceed [ceilingDbTp] (default `-1.0 dBTP`).
     */
    fun computeNormalizedGain(
        measuredPeakLinear: Float,
        targetLufs: Float = DEFAULT_TARGET_LUFS,
        ceilingDbTp: Float = DEFAULT_CEILING_DBTP
    ): Float {
        if (measuredPeakLinear <= 0.0001f) return 1.0f
        val lufs = getIntegratedLufs()
        val ceilingLinear = 10.0.pow(ceilingDbTp.toDouble() / 20.0).toFloat()
        val maxGainForPeak = ceilingLinear / measuredPeakLinear
        if (!lufs.isFinite()) return maxGainForPeak.coerceIn(0.1f, 4.0f)

        val neededDb = (targetLufs - lufs).coerceIn(-24f, 18f)
        val neededGain = 10.0.pow(neededDb.toDouble() / 20.0).toFloat()
        return minOf(neededGain, maxGainForPeak).coerceIn(0.05f, 8.0f)
    }

    companion object {
        const val DEFAULT_TARGET_LUFS = -14.0f
        const val DEFAULT_CEILING_DBTP = -1.0f
    }
}
