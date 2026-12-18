package com.example.audio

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
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 2x Oversampled De-Cramped 5-Band Studio Graphic Equalizer + Bass Boost + Preamp AudioProcessor.
 *
 * - Runs natively in C++ (`libsignalsmith_bridge.so`) on Android devices with graceful 2x
 *   oversampled Kotlin fallback for host JVM unit tests.
 * - Bit-exact zero-CPU pass-through when disabled or completely flat.
 * - 47-tap linear-phase Blackman half-band FIR upsampler/decimator eliminates Nyquist cramping
 *   around the 14 kHz high-shelf while staying flat to 18–20 kHz with exact unity DC gain.
 */
@OptIn(UnstableApi::class)
class EqualizerAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var settings: EqualizerSettings = EqualizerSettings()

    @Volatile
    private var coeffsDirty: Boolean = true

    private var sampleRate = 44100
    private var channels = 2
    private var inputIsFloat = false
    private var inBytesPerFrame = 4
    private var outBytesPerFrame = 8

    private var nativeHandle: Long = 0L
    private var nativeBandsScratch = FloatArray(5)

    // 6 filter stages: 5 EQ bands + 1 Bass Boost shelf (designed at 2x sample rate)
    private val b0 = FloatArray(6)
    private val b1 = FloatArray(6)
    private val b2 = FloatArray(6)
    private val a1 = FloatArray(6)
    private val a2 = FloatArray(6)

    private var x1 = Array(6) { FloatArray(0) }
    private var x2 = Array(6) { FloatArray(0) }
    private var y1 = Array(6) { FloatArray(0) }
    private var y2 = Array(6) { FloatArray(0) }

    // 2x oversampling 47-tap Blackman half-band FIR state (exact polyphase Kotlin fallback)
    private val hbEven = FloatArray(HB_PAIRS)
    private var hbCenter = 0.5f
    private var upInHist = FloatArray(0)
    private var downEvenHist = FloatArray(0)
    private var downOddHist = FloatArray(0)
    private var polyPos = 0

    private var targetGain = 1.0f
    private var activeGain = 1.0f

    private var scratchShorts = ShortArray(0)
    private var scratchFloats = FloatArray(0)

    init {
        buildHalfBandKernel()
    }

    fun setSettings(newSettings: EqualizerSettings) {
        val normalized = newSettings.copy(
            bandGainsDb = newSettings.normalizedBands(),
            bassBoostDb = newSettings.bassBoostDb.coerceIn(0f, 9f),
            preampDb = newSettings.preampDb.coerceIn(-12f, 6f)
        )
        if (normalized != settings) {
            settings = normalized
            coeffsDirty = true
        }
    }

    fun snapTargetsImmediate() {
        updateCoefficientsIfNeeded(force = true)
        activeGain = targetGain
        val h = nativeHandle
        if (h != 0L) {
            NativeDspEffects.nativeEqSnap(h)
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
        inputIsFloat = encoding == C.ENCODING_PCM_FLOAT
        inBytesPerFrame = channels * if (inputIsFloat) 4 else 2
        outBytesPerFrame = channels * 4

        destroyNative()
        if (NativeDspEffects.isAvailable && sampleRate in 8000..192000 && channels in 1..8) {
            nativeHandle = NativeDspEffects.nativeEqCreate(sampleRate, channels)
        }

        if (nativeHandle == 0L) {
            for (stage in 0 until 6) {
                x1[stage] = FloatArray(channels)
                x2[stage] = FloatArray(channels)
                y1[stage] = FloatArray(channels)
                y2[stage] = FloatArray(channels)
            }
            upInHist = FloatArray(HB_POLY_LEN * channels)
            downEvenHist = FloatArray(HB_POLY_LEN * channels)
            downOddHist = FloatArray(HB_POLY_LEN * channels)
        } else {
            for (stage in 0 until 6) {
                x1[stage] = FloatArray(0)
                x2[stage] = FloatArray(0)
                y1[stage] = FloatArray(0)
                y2[stage] = FloatArray(0)
            }
            upInHist = FloatArray(0)
            downEvenHist = FloatArray(0)
            downOddHist = FloatArray(0)
        }

        val initialSamples = 8192 * channels
        scratchFloats = FloatArray(initialSamples)
        scratchShorts = if (inputIsFloat) ShortArray(0) else ShortArray(initialSamples)

        clearFilterHistory()
        updateCoefficientsIfNeeded(force = true)
        activeGain = targetGain
        val h = nativeHandle
        if (h != 0L) {
            NativeDspEffects.nativeEqSnap(h)
        }
        return AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val frames = remaining / inBytesPerFrame
        if (frames <= 0) return
        val usableInBytes = frames * inBytesPerFrame
        val chCount = channels
        val totalSamples = frames * chCount
        val outBytes = frames * outBytesPerFrame

        val s = settings
        val isFlat = !s.enabled || (
            s.bandGainsDb.all { abs(it) < 0.05f } &&
                s.bassBoostDb < 0.05f &&
                abs(s.preampDb) < 0.05f
            )

        if (isFlat) {
            activeGain = 1.0f
            val outBuffer = replaceOutputBuffer(outBytes)
            if (inputIsFloat) {
                val oldLimit = inputBuffer.limit()
                inputBuffer.limit(inputBuffer.position() + usableInBytes)
                outBuffer.put(inputBuffer)
                inputBuffer.limit(oldLimit)
                outBuffer.flip()
            } else {
                ensureShortScratch(totalSamples)
                ensureFloatScratch(totalSamples)
                inputBuffer.asShortBuffer().get(scratchShorts, 0, totalSamples)
                inputBuffer.position(inputBuffer.position() + usableInBytes)
                val invShort = 1f / 32768f
                for (i in 0 until totalSamples) scratchFloats[i] = scratchShorts[i] * invShort
                outBuffer.asFloatBuffer().put(scratchFloats, 0, totalSamples)
                outBuffer.position(0)
                outBuffer.limit(outBytes)
            }
            return
        }

        updateCoefficientsIfNeeded(force = false)

        ensureFloatScratch(totalSamples)
        if (inputIsFloat) {
            inputBuffer.asFloatBuffer().get(scratchFloats, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + usableInBytes)
        } else {
            ensureShortScratch(totalSamples)
            inputBuffer.asShortBuffer().get(scratchShorts, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + usableInBytes)
            val invShort = 1f / 32768f
            for (i in 0 until totalSamples) scratchFloats[i] = scratchShorts[i] * invShort
        }

        val floats = scratchFloats
        val h = nativeHandle
        if (h != 0L) {
            NativeDspEffects.nativeEqProcess(h, floats, frames)
        } else {
            processOversampled2xKotlin(floats, frames, chCount)
        }

        val outBuffer = replaceOutputBuffer(outBytes)
        outBuffer.asFloatBuffer().put(floats, 0, totalSamples)
        outBuffer.position(0)
        outBuffer.limit(outBytes)
    }

    private fun processOversampled2xKotlin(floats: FloatArray, frames: Int, chCount: Int) {
        val tgtGain = targetGain
        var curGain = activeGain
        val even = hbEven
        val center = hbCenter
        val inH = upInHist
        val dEven = downEvenHist
        val dOdd = downOddHist
        var pos = polyPos

        var sIdx = 0
        for (f in 0 until frames) {
            curGain += (tgtGain - curGain) * 0.008f
            var idxMid = pos - 11
            if (idxMid < 0) idxMid += HB_POLY_LEN
            for (ch in 0 until chCount) {
                val inSample = floats[sIdx + ch] * curGain
                val hBase = ch * HB_POLY_LEN

                // Polyphase 2x upsample: s0 uses 12 symmetric even tap pairs; s1 is center tap * 2
                inH[hBase + pos] = inSample
                var up0 = 0f
                var a = pos
                var b = pos + 1
                if (b >= HB_POLY_LEN) b -= HB_POLY_LEN
                for (m in 0 until HB_PAIRS) {
                    up0 += (inH[hBase + a] + inH[hBase + b]) * even[m]
                    if (--a < 0) a += HB_POLY_LEN
                    if (++b >= HB_POLY_LEN) b -= HB_POLY_LEN
                }
                up0 *= 2f
                val up1 = inH[hBase + idxMid] * (2f * center)

                // Cascade 6 de-cramped biquads at 2x sample rate
                val y0 = runCascadeKotlin(up0, ch)
                val y1v = runCascadeKotlin(up1, ch)

                // Polyphase anti-alias decimate back to 1x
                dOdd[hBase + pos] = y0
                dEven[hBase + pos] = y1v
                var dec = dOdd[hBase + idxMid] * center
                var da = pos
                var db = pos + 1
                if (db >= HB_POLY_LEN) db -= HB_POLY_LEN
                for (m in 0 until HB_PAIRS) {
                    dec += (dEven[hBase + da] + dEven[hBase + db]) * even[m]
                    if (--da < 0) da += HB_POLY_LEN
                    if (++db >= HB_POLY_LEN) db -= HB_POLY_LEN
                }
                floats[sIdx + ch] = if (dec.isFinite()) dec else 0f
            }
            if (++pos >= HB_POLY_LEN) pos = 0
            sIdx += chCount
        }
        polyPos = pos
        activeGain = curGain
    }

    private fun runCascadeKotlin(input: Float, ch: Int): Float {
        var v = input
        for (st in 0 until 6) {
            val out = b0[st] * v +
                b1[st] * x1[st][ch] +
                b2[st] * x2[st][ch] -
                a1[st] * y1[st][ch] -
                a2[st] * y2[st][ch]
            x2[st][ch] = x1[st][ch]
            x1[st][ch] = v
            y2[st][ch] = y1[st][ch]
            y1[st][ch] = out
            v = out
        }
        return if (v.isFinite()) v else 0f
    }

    override fun onFlush() {
        clearFilterHistory()
        val h = nativeHandle
        if (h != 0L) {
            NativeDspEffects.nativeEqReset(h)
        }
        updateCoefficientsIfNeeded(force = true)
        activeGain = targetGain
        if (h != 0L) {
            NativeDspEffects.nativeEqSnap(h)
        }
    }

    override fun onReset() {
        destroyNative()
        clearFilterHistory()
        upInHist = FloatArray(0)
        downEvenHist = FloatArray(0)
        downOddHist = FloatArray(0)
        scratchShorts = ShortArray(0)
        scratchFloats = FloatArray(0)
    }

    private fun destroyNative() {
        val h = nativeHandle
        if (h != 0L) {
            nativeHandle = 0L
            NativeDspEffects.nativeEqDestroy(h)
        }
    }

    private fun clearFilterHistory() {
        for (stage in 0 until 6) {
            x1[stage].fill(0f)
            x2[stage].fill(0f)
            y1[stage].fill(0f)
            y2[stage].fill(0f)
        }
        upInHist.fill(0f)
        downEvenHist.fill(0f)
        downOddHist.fill(0f)
        polyPos = 0
    }

    private fun buildHalfBandKernel() {
        val raw = DoubleArray(HB_TAPS)
        var sum = 0.0
        for (i in 0 until HB_TAPS) {
            val x = (i - HB_HALF).toDouble()
            val sinc = if (abs(x) < 1e-9) 0.5 else sin(PI * 0.5 * x) / (PI * x)
            val norm = i.toDouble() / (HB_TAPS - 1).toDouble()
            val win = 0.42 - 0.5 * cos(2.0 * PI * norm) + 0.08 * cos(4.0 * PI * norm)
            val c = sinc * win
            raw[i] = c
            sum += c
        }
        val inv = if (sum > 1e-9) 1.0 / sum else 1.0
        for (m in 0 until HB_PAIRS) {
            hbEven[m] = (raw[2 * m] * inv).toFloat()
        }
        hbCenter = (raw[HB_HALF] * inv).toFloat()
    }

    private fun updateCoefficientsIfNeeded(force: Boolean) {
        if (!force && !coeffsDirty) return
        coeffsDirty = false
        val s = settings
        val bands = s.normalizedBands()
        val fs = sampleRate.toDouble().coerceAtLeast(8000.0)
        val fs2 = fs * 2.0

        val h = nativeHandle
        if (h != 0L) {
            for (i in 0 until 5) nativeBandsScratch[i] = bands[i]
            NativeDspEffects.nativeEqUpdateCoeffs(
                handle = h,
                bands = nativeBandsScratch,
                bassBoostDb = s.bassBoostDb,
                preampDb = s.preampDb,
                enabled = s.enabled
            )
        }

        targetGain = if (s.enabled) {
            10.0.pow(s.preampDb.toDouble() / 20.0).toFloat()
        } else {
            1.0f
        }

        // Design biquads at 2x oversampled rate to eliminate HF cramping
        // Band 0: 60 Hz Low-Shelf
        configureLowShelf(stage = 0, freqHz = 60.0, gainDb = bands[0].toDouble(), fs = fs2)
        // Band 1: 230 Hz Peaking
        configurePeaking(stage = 1, freqHz = 230.0, q = 1.1, gainDb = bands[1].toDouble(), fs = fs2)
        // Band 2: 910 Hz Peaking
        configurePeaking(stage = 2, freqHz = 910.0, q = 1.1, gainDb = bands[2].toDouble(), fs = fs2)
        // Band 3: 3600 Hz Peaking
        configurePeaking(stage = 3, freqHz = 3600.0, q = 1.1, gainDb = bands[3].toDouble(), fs = fs2)
        // Band 4: 14000 Hz High-Shelf (un-cramped at 2x Nyquist)
        configureHighShelf(stage = 4, freqHz = minOf(14000.0, fs * 0.44), gainDb = bands[4].toDouble(), fs = fs2)
        // Stage 5: 95 Hz Bass Boost Shelf
        configureLowShelf(stage = 5, freqHz = 95.0, gainDb = s.bassBoostDb.toDouble(), fs = fs2)
    }

    private fun configurePeaking(stage: Int, freqHz: Double, q: Double, gainDb: Double, fs: Double) {
        if (abs(gainDb) < 0.05) {
            setUnity(stage)
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz.coerceIn(20.0, fs * 0.45) / fs
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)

        val rawA0 = 1.0 + alpha / a
        b0[stage] = ((1.0 + alpha * a) / rawA0).toFloat()
        b1[stage] = ((-2.0 * cosW0) / rawA0).toFloat()
        b2[stage] = ((1.0 - alpha * a) / rawA0).toFloat()
        a1[stage] = ((-2.0 * cosW0) / rawA0).toFloat()
        a2[stage] = ((1.0 - alpha / a) / rawA0).toFloat()
    }

    private fun configureLowShelf(stage: Int, freqHz: Double, gainDb: Double, fs: Double) {
        if (abs(gainDb) < 0.05) {
            setUnity(stage)
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz.coerceIn(20.0, fs * 0.45) / fs
        val cosW0 = cos(w0)
        val alpha = sin(w0) / 2.0 * kotlin.math.sqrt((a + 1.0 / a) * (1.0 / 0.9 - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * kotlin.math.sqrt(a) * alpha

        val rawA0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        b0[stage] = ((a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / rawA0).toFloat()
        b1[stage] = ((2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / rawA0).toFloat()
        b2[stage] = ((a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / rawA0).toFloat()
        a1[stage] = ((-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / rawA0).toFloat()
        a2[stage] = (((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / rawA0).toFloat()
    }

    private fun configureHighShelf(stage: Int, freqHz: Double, gainDb: Double, fs: Double) {
        if (abs(gainDb) < 0.05) {
            setUnity(stage)
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz.coerceIn(20.0, fs * 0.45) / fs
        val cosW0 = cos(w0)
        val alpha = sin(w0) / 2.0 * kotlin.math.sqrt((a + 1.0 / a) * (1.0 / 0.9 - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * kotlin.math.sqrt(a) * alpha

        val rawA0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
        b0[stage] = ((a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)) / rawA0).toFloat()
        b1[stage] = ((-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / rawA0).toFloat()
        b2[stage] = ((a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)) / rawA0).toFloat()
        a1[stage] = ((2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / rawA0).toFloat()
        a2[stage] = (((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha) / rawA0).toFloat()
    }

    private fun setUnity(stage: Int) {
        b0[stage] = 1f
        b1[stage] = 0f
        b2[stage] = 0f
        a1[stage] = 0f
        a2[stage] = 0f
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
        private const val HB_TAPS = 47
        private const val HB_HALF = 23
        private const val HB_POLY_LEN = 24
        private const val HB_PAIRS = 12
    }
}
