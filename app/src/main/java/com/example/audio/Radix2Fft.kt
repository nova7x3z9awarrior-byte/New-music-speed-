package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Allocation-free Radix-2 Cooley-Tukey in-place complex FFT with precomputed
 * bit-reversal permutation and twiddle factors, plus two-real-signals-in-one-FFT helpers.
 */
internal class Radix2Fft(val size: Int) {

    init {
        require(size >= 16 && (size and (size - 1)) == 0) {
            "FFT size must be a power of 2 >= 16, got $size"
        }
    }

    val halfSize: Int = size ushr 1
    private val log2N: Int = Integer.numberOfTrailingZeros(size)
    private val bitRev = IntArray(size)
    private val cosTable = FloatArray(halfSize)
    private val sinTable = FloatArray(halfSize)

    init {
        for (i in 0 until size) {
            var rev = 0
            var x = i
            for (b in 0 until log2N) {
                rev = (rev shl 1) or (x and 1)
                x = x ushr 1
            }
            bitRev[i] = rev
        }
        val twoPiOverN = 2.0 * PI / size.toDouble()
        for (k in 0 until halfSize) {
            val angle = twoPiOverN * k
            cosTable[k] = cos(angle).toFloat()
            sinTable[k] = sin(angle).toFloat()
        }
    }

    /**
     * In-place forward complex DFT: X[k] = sum_n x[n] * exp(-j * 2*pi*k*n / N).
     */
    fun forward(re: FloatArray, im: FloatArray) {
        transform(re, im, inverse = false)
    }

    /**
     * In-place unnormalized inverse complex DFT: sum_k X[k] * exp(+j * 2*pi*k*n / N).
     * Caller folds the 1/N factor into the synthesis window for zero extra pass.
     */
    fun inverseUnnormalized(re: FloatArray, im: FloatArray) {
        transform(re, im, inverse = true)
    }

    /**
     * Unpacks Z = FFT(x0 + j*x1) into two half-spectra X0[0..N/2] and X1[0..N/2].
     */
    fun unpackTwoReal(
        zRe: FloatArray,
        zIm: FloatArray,
        x0Re: FloatArray,
        x0Im: FloatArray,
        x1Re: FloatArray,
        x1Im: FloatArray
    ) {
        val h = halfSize
        val n = size
        x0Re[0] = zRe[0]
        x0Im[0] = 0f
        x1Re[0] = zIm[0]
        x1Im[0] = 0f

        x0Re[h] = zRe[h]
        x0Im[h] = 0f
        x1Re[h] = zIm[h]
        x1Im[h] = 0f

        for (k in 1 until h) {
            val nk = n - k
            val zrK = zRe[k]
            val ziK = zIm[k]
            val zrNk = zRe[nk]
            val ziNk = zIm[nk]

            x0Re[k] = 0.5f * (zrK + zrNk)
            x0Im[k] = 0.5f * (ziK - ziNk)
            x1Re[k] = 0.5f * (ziK + ziNk)
            x1Im[k] = -0.5f * (zrK - zrNk)
        }
    }

    /**
     * Packs two real-signal half-spectra L[0..N/2] and R[0..N/2] into Z[0..N-1]
     * so one inverseUnnormalized(zRe, zIm) produces (N * l[n], N * r[n]).
     */
    fun packTwoReal(
        lRe: FloatArray,
        lIm: FloatArray,
        rRe: FloatArray,
        rIm: FloatArray,
        zRe: FloatArray,
        zIm: FloatArray
    ) {
        val h = halfSize
        val n = size
        zRe[0] = lRe[0]
        zIm[0] = rRe[0]
        zRe[h] = lRe[h]
        zIm[h] = rRe[h]

        for (k in 1 until h) {
            val nk = n - k
            val lr = lRe[k]
            val li = lIm[k]
            val rr = rRe[k]
            val ri = rIm[k]

            zRe[k] = lr - ri
            zIm[k] = li + rr
            zRe[nk] = lr + ri
            zIm[nk] = rr - li
        }
    }

    /**
     * Unpacks single real-signal spectrum Z = FFT(x + j*0) into X[0..N/2].
     */
    fun copyHalfSpectrum(
        zRe: FloatArray,
        zIm: FloatArray,
        outRe: FloatArray,
        outIm: FloatArray
    ) {
        val h = halfSize
        for (k in 0..h) {
            outRe[k] = zRe[k]
            outIm[k] = zIm[k]
        }
        outIm[0] = 0f
        outIm[h] = 0f
    }

    /**
     * Packs single real-signal half-spectrum X[0..N/2] into conjugate-symmetric Z[0..N-1].
     */
    fun packOneReal(
        xRe: FloatArray,
        xIm: FloatArray,
        zRe: FloatArray,
        zIm: FloatArray
    ) {
        val h = halfSize
        val n = size
        zRe[0] = xRe[0]
        zIm[0] = 0f
        zRe[h] = xRe[h]
        zIm[h] = 0f
        for (k in 1 until h) {
            val nk = n - k
            val r = xRe[k]
            val im = xIm[k]
            zRe[k] = r
            zIm[k] = im
            zRe[nk] = r
            zIm[nk] = -im
        }
    }

    private fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        val n = size
        val rev = bitRev
        for (i in 0 until n) {
            val j = rev[i]
            if (i < j) {
                val tr = re[i]
                val ti = im[i]
                re[i] = re[j]
                im[i] = im[j]
                re[j] = tr
                im[j] = ti
            }
        }

        val cTab = cosTable
        val sTab = sinTable
        var half = 1
        var twiddleStep = halfSize
        val sinSign = if (inverse) 1f else -1f

        while (half < n) {
            val len = half shl 1
            var i = 0
            while (i < n) {
                var twIdx = 0
                for (j in 0 until half) {
                    val idx1 = i + j
                    val idx2 = idx1 + half
                    val wr = cTab[twIdx]
                    val wi = sinSign * sTab[twIdx]

                    val r2 = re[idx2]
                    val i2 = im[idx2]
                    val tr = r2 * wr - i2 * wi
                    val ti = r2 * wi + i2 * wr

                    val r1 = re[idx1]
                    val i1 = im[idx1]
                    re[idx2] = r1 - tr
                    im[idx2] = i1 - ti
                    re[idx1] = r1 + tr
                    im[idx1] = i1 + ti

                    twIdx += twiddleStep
                }
                i += len
            }
            half = len
            twiddleStep = twiddleStep ushr 1
        }
    }
}
