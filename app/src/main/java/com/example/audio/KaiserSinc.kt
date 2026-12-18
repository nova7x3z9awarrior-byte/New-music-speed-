package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared studio-grade resampling & peak-analysis math helpers.
 *
 * - 24-tap Kaiser-windowed Sinc kernel (beta = 9.0, ~90 dB stopband rejection) with 256 phases.
 * - 4x Hermite/Catmull-Rom inter-sample true-peak estimator for mastering limiting & normalization.
 */
object KaiserSinc {
    const val DEFAULT_TAPS: Int = 24
    const val DEFAULT_PHASES: Int = 256
    const val DEFAULT_BETA: Double = 9.0

    /**
     * Modified Bessel function of the first kind, order 0: I0(x).
     * Converges to double precision within ~25 iterations for |x| <= 20.
     */
    fun besselI0(x: Double): Double {
        val ax = abs(x)
        if (ax < 1e-12) return 1.0
        val halfX = ax * 0.5
        var sum = 1.0
        var term = 1.0
        val halfXSq = halfX * halfX
        var k = 1
        while (k < 40) {
            term *= halfXSq / (k.toDouble() * k.toDouble())
            sum += term
            if (term < sum * 1e-15) break
            k++
        }
        return sum
    }

    /**
     * Builds a normalized polyphase Kaiser-windowed Sinc interpolation table of size
     * `(phases + 1) * taps`.
     *
     * Tap `k` corresponds to sample offset `k - (taps / 2 - 1)` relative to integer phase `idx`.
     */
    fun buildTable(
        taps: Int = DEFAULT_TAPS,
        phases: Int = DEFAULT_PHASES,
        beta: Double = DEFAULT_BETA,
        cutoffRatio: Double = 0.96
    ): FloatArray {
        val halfTaps = taps / 2
        val invI0Beta = 1.0 / besselI0(beta)
        val table = FloatArray((phases + 1) * taps)
        val safeCutoff = cutoffRatio.coerceIn(0.2, 1.0)

        for (p in 0..phases) {
            val frac = p.toDouble() / phases.toDouble()
            var sum = 0.0
            val base = p * taps
            for (k in 0 until taps) {
                val tapOffset = (k - (halfTaps - 1)).toDouble()
                val x = tapOffset - frac
                val sincArg = x * safeCutoff
                val sinc = if (abs(sincArg) < 1e-9) {
                    safeCutoff
                } else {
                    val px = PI * sincArg
                    safeCutoff * (sin(px) / px)
                }
                val norm = x / halfTaps.toDouble()
                val win = if (abs(norm) >= 1.0) {
                    0.0
                } else {
                    besselI0(beta * sqrt((1.0 - norm * norm).coerceAtLeast(0.0))) * invI0Beta
                }
                val coeff = sinc * win
                table[base + k] = coeff.toFloat()
                sum += coeff
            }
            if (abs(sum) > 1e-9) {
                val inv = (1.0 / sum).toFloat()
                for (k in 0 until taps) {
                    table[base + k] *= inv
                }
            }
        }
        return table
    }

    /**
     * Estimates the continuous-time peak between samples `s1` and `s2` using 4-tap
     * Lanczos-2 / windowed-sinc polyphase interpolation (4x oversampling at t = 0.25, 0.5, 0.75).
     */
    fun estimateTruePeak4x(s0: Float, s1: Float, s2: Float, s3: Float): Float {
        var peak = max(abs(s1), abs(s2))
        // t = 0.25 (normalized Lanczos-2 4-tap coeffs: sum = 1.0)
        val p1 = abs(-0.0722f * s0 + 0.8752f * s1 + 0.2449f * s2 - 0.0479f * s3)
        if (p1 > peak) peak = p1
        // t = 0.50 (normalized Lanczos-2 4-tap coeffs: sum = 1.0)
        val p2 = abs(-0.1042f * s0 + 0.6042f * s1 + 0.6042f * s2 - 0.1042f * s3)
        if (p2 > peak) peak = p2
        // t = 0.75 (mirror of t = 0.25)
        val p3 = abs(-0.0479f * s0 + 0.2449f * s1 + 0.8752f * s2 - 0.0722f * s3)
        if (p3 > peak) peak = p3
        return peak
    }
}
