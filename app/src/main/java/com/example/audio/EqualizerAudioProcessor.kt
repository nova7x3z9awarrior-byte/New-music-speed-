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
 * 5-Band Studio Graphic Equalizer + Dedicated Bass Boost + Preamp AudioProcessor.
 *
 * - Bit-exact zero-CPU pass-through when disabled or completely flat.
 * - RBJ Audio EQ Cookbook low-shelf (60Hz), peaking bands (230Hz, 910Hz, 3.6kHz),
 *   high-shelf (14kHz), plus 95Hz Bass Boost low-shelf & soft-knee limiter + TPDF dither.
 */
@OptIn(UnstableApi::class)
class EqualizerAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var settings: EqualizerSettings = EqualizerSettings()

    @Volatile
    private var coeffsDirty: Boolean = true

    private var sampleRate = 44100
    private var channels = 2
    private var isFloatEncoding = false
    private var bytesPerFrame = 4

    // 6 filter stages: 5 EQ bands + 1 Bass Boost shelf (active + target for zipper-free smoothing)
    private val b0 = FloatArray(6)
    private val b1 = FloatArray(6)
    private val b2 = FloatArray(6)
    private val a1 = FloatArray(6)
    private val a2 = FloatArray(6)

    private val tb0 = FloatArray(6)
    private val tb1 = FloatArray(6)
    private val tb2 = FloatArray(6)
    private val ta1 = FloatArray(6)
    private val ta2 = FloatArray(6)

    private var x1 = Array(6) { FloatArray(0) }
    private var x2 = Array(6) { FloatArray(0) }
    private var y1 = Array(6) { FloatArray(0) }
    private var y2 = Array(6) { FloatArray(0) }

    private val stageWanted = BooleanArray(6)
    private val activeStages = IntArray(6)
    private var activeStageCount = 0

    private var targetGain = 1.0f
    private var activeGain = 1.0f
    private var wasBypassed = true
    private var coeffsNeedSmoothing = false

    @Volatile
    private var ditherEnabled = true

    private var scratchShorts = ShortArray(0)
    private var scratchFloats = FloatArray(0)
    private var ditherSeed: Int = 0x4F1B_BCDA

    fun setDitherEnabled(enabled: Boolean) {
        ditherEnabled = enabled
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
        updateCoefficientsIfNeeded(force = true, snap = true)
        activeGain = targetGain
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

        for (stage in 0 until 6) {
            x1[stage] = FloatArray(channels)
            x2[stage] = FloatArray(channels)
            y1[stage] = FloatArray(channels)
            y2[stage] = FloatArray(channels)
        }

        val initialSamples = 8192 * channels
        if (isFloatEncoding) {
            scratchFloats = FloatArray(initialSamples)
            scratchShorts = ShortArray(0)
        } else {
            scratchShorts = ShortArray(initialSamples)
            scratchFloats = FloatArray(0)
        }

        clearFilterHistory()
        updateCoefficientsIfNeeded(force = true, snap = true)
        activeGain = targetGain
        wasBypassed = true
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return inputAudioFormat != AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val frames = remaining / bytesPerFrame
        if (frames <= 0) return
        val usableBytes = frames * bytesPerFrame

        val s = settings
        val bands = s.bandGainsDb
        var allBandsFlat = true
        for (i in 0 until bands.size) {
            if (abs(bands[i]) >= 0.05f) {
                allBandsFlat = false
                break
            }
        }
        val isFlat = !s.enabled || (
            allBandsFlat &&
                s.bassBoostDb < 0.05f &&
                abs(s.preampDb) < 0.05f
            )

        if (isFlat) {
            if (!wasBypassed) {
                clearFilterHistory()
                wasBypassed = true
            }
            activeGain = 1.0f
            val outBuffer = replaceOutputBuffer(usableBytes)
            val oldLimit = inputBuffer.limit()
            inputBuffer.limit(inputBuffer.position() + usableBytes)
            outBuffer.put(inputBuffer)
            inputBuffer.limit(oldLimit)
            outBuffer.flip()
            return
        }

        val snapOnEnable = wasBypassed
        wasBypassed = false
        updateCoefficientsIfNeeded(force = snapOnEnable, snap = snapOnEnable)

        val chCount = channels
        val totalSamples = frames * chCount
        val invShort = 1f / 32768f

        if (isFloatEncoding) {
            ensureFloatScratch(totalSamples)
            inputBuffer.asFloatBuffer().get(scratchFloats, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + usableBytes)
        } else {
            ensureShortScratch(totalSamples)
            inputBuffer.asShortBuffer().get(scratchShorts, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + usableBytes)
        }

        val floats = scratchFloats
        val shorts = scratchShorts
        val useFloat = isFloatEncoding
        val applyDither = ditherEnabled
        val tgtGain = targetGain
        var curGain = activeGain
        var seed = ditherSeed
        val stages = activeStages
        val stCount = activeStageCount
        val smoothing = coeffsNeedSmoothing
        val coeffStep = 0.015f

        var sIdx = 0
        for (f in 0 until frames) {
            curGain += (tgtGain - curGain) * 0.008f
            if (smoothing) {
                for (aIdx in 0 until stCount) {
                    val st = stages[aIdx]
                    b0[st] += (tb0[st] - b0[st]) * coeffStep
                    b1[st] += (tb1[st] - b1[st]) * coeffStep
                    b2[st] += (tb2[st] - b2[st]) * coeffStep
                    a1[st] += (ta1[st] - a1[st]) * coeffStep
                    a2[st] += (ta2[st] - a2[st]) * coeffStep
                }
            }
            for (ch in 0 until chCount) {
                var v = if (useFloat) floats[sIdx + ch] else shorts[sIdx + ch] * invShort
                v *= curGain

                // Cascade only non-unity RBJ biquad stages
                for (aIdx in 0 until stCount) {
                    val st = stages[aIdx]
                    val sx1 = x1[st]; val sx2 = x2[st]
                    val sy1 = y1[st]; val sy2 = y2[st]
                    val x1c = sx1[ch]; val x2c = sx2[ch]
                    val y1c = sy1[ch]; val y2c = sy2[ch]
                    val out = b0[st] * v +
                        b1[st] * x1c +
                        b2[st] * x2c -
                        a1[st] * y1c -
                        a2[st] * y2c
                    sx2[ch] = x1c
                    sx1[ch] = v
                    sy2[ch] = y1c
                    sy1[ch] = out
                    v = out
                }

                if (useFloat) {
                    // Preserve float headroom for downstream FreeverbAudioProcessor; clamp only NaN/extreme peaks
                    floats[sIdx + ch] = v.coerceIn(-4f, 4f)
                } else if (applyDither) {
                    val safe = softClip(v)
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val tpdf = ((seed and 0xFFFF) - ((seed ushr 16) and 0xFFFF)) * (1f / 65536f)
                    shorts[sIdx + ch] = (safe * 32767f + tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
                } else {
                    shorts[sIdx + ch] = (v.coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                }
            }
            sIdx += chCount
        }
        if (smoothing) {
            var stillMoving = false
            var needsRebuild = false
            for (aIdx in 0 until stCount) {
                val st = stages[aIdx]
                if (abs(tb0[st] - b0[st]) > 1e-5f ||
                    abs(tb1[st] - b1[st]) > 1e-5f ||
                    abs(tb2[st] - b2[st]) > 1e-5f ||
                    abs(ta1[st] - a1[st]) > 1e-5f ||
                    abs(ta2[st] - a2[st]) > 1e-5f
                ) {
                    stillMoving = true
                } else {
                    b0[st] = tb0[st]; b1[st] = tb1[st]; b2[st] = tb2[st]
                    a1[st] = ta1[st]; a2[st] = ta2[st]
                    if (!stageWanted[st]) {
                        clearStageHistory(st)
                        needsRebuild = true
                    }
                }
            }
            if (needsRebuild) {
                rebuildActiveStages(includeSmoothingToUnity = true)
            }
            coeffsNeedSmoothing = stillMoving
        }
        activeGain = curGain
        ditherSeed = seed

        val outBuffer = replaceOutputBuffer(usableBytes)
        if (useFloat) {
            outBuffer.asFloatBuffer().put(floats, 0, totalSamples)
        } else {
            outBuffer.asShortBuffer().put(shorts, 0, totalSamples)
        }
        outBuffer.position(0)
        outBuffer.limit(usableBytes)
    }

    override fun onFlush() {
        clearFilterHistory()
        updateCoefficientsIfNeeded(force = true, snap = true)
        activeGain = targetGain
    }

    override fun onReset() {
        clearFilterHistory()
        scratchShorts = ShortArray(0)
        scratchFloats = FloatArray(0)
    }

    private fun clearFilterHistory() {
        for (stage in 0 until 6) {
            clearStageHistory(stage)
        }
    }

    private fun clearStageHistory(stage: Int) {
        x1[stage].fill(0f)
        x2[stage].fill(0f)
        y1[stage].fill(0f)
        y2[stage].fill(0f)
    }

    private fun isCoeffUnity(stage: Int): Boolean {
        return abs(b0[stage] - 1f) <= 1e-5f &&
            abs(b1[stage]) <= 1e-5f &&
            abs(b2[stage]) <= 1e-5f &&
            abs(a1[stage]) <= 1e-5f &&
            abs(a2[stage]) <= 1e-5f
    }

    private fun rebuildActiveStages(includeSmoothingToUnity: Boolean) {
        var count = 0
        for (st in 0 until 6) {
            if (stageWanted[st] || (includeSmoothingToUnity && !isCoeffUnity(st))) {
                activeStages[count++] = st
            }
        }
        activeStageCount = count
    }

    private fun updateCoefficientsIfNeeded(force: Boolean, snap: Boolean) {
        if (!force && !coeffsDirty) return
        coeffsDirty = false
        val s = settings
        val bands = s.normalizedBands()
        val fs = sampleRate.toDouble().coerceAtLeast(8000.0)

        // Prevent excessive low-shelf stacking when both 60Hz EQ and 95Hz Bass Boost are boosted strongly.
        val band0Gain = bands[0].toDouble()
        var bassBoostGain = s.bassBoostDb.toDouble()
        if (band0Gain > 0.0 && bassBoostGain > 0.0) {
            val combined = band0Gain + bassBoostGain
            if (combined > 14.0) {
                val excess = combined - 14.0
                bassBoostGain = (bassBoostGain - excess).coerceAtLeast(0.0)
            }
        }

        targetGain = if (s.enabled) {
            10.0.pow(s.preampDb.toDouble() / 20.0).toFloat()
        } else {
            1.0f
        }

        // Band 0: 60 Hz Low-Shelf
        configureLowShelf(stage = 0, freqHz = 60.0, gainDb = band0Gain, fs = fs)
        // Band 1: 230 Hz Peaking
        configurePeaking(stage = 1, freqHz = 230.0, q = 1.1, gainDb = bands[1].toDouble(), fs = fs)
        // Band 2: 910 Hz Peaking
        configurePeaking(stage = 2, freqHz = 910.0, q = 1.1, gainDb = bands[2].toDouble(), fs = fs)
        // Band 3: 3600 Hz Peaking
        configurePeaking(stage = 3, freqHz = 3600.0, q = 1.1, gainDb = bands[3].toDouble(), fs = fs)
        // Band 4: 14000 Hz High-Shelf (clamped below Nyquist)
        configureHighShelf(stage = 4, freqHz = minOf(14000.0, fs * 0.42), gainDb = bands[4].toDouble(), fs = fs)
        // Stage 5: 95 Hz Bass Boost Shelf
        configureLowShelf(stage = 5, freqHz = 95.0, gainDb = bassBoostGain, fs = fs)

        stageWanted[0] = abs(bands[0]) >= 0.05f
        stageWanted[1] = abs(bands[1]) >= 0.05f
        stageWanted[2] = abs(bands[2]) >= 0.05f
        stageWanted[3] = abs(bands[3]) >= 0.05f
        stageWanted[4] = abs(bands[4]) >= 0.05f
        stageWanted[5] = bassBoostGain >= 0.05

        if (snap) {
            for (st in 0 until 6) {
                b0[st] = tb0[st]; b1[st] = tb1[st]; b2[st] = tb2[st]
                a1[st] = ta1[st]; a2[st] = ta2[st]
                if (!stageWanted[st]) {
                    clearStageHistory(st)
                }
            }
            coeffsNeedSmoothing = false
            rebuildActiveStages(includeSmoothingToUnity = false)
        } else {
            coeffsNeedSmoothing = true
            rebuildActiveStages(includeSmoothingToUnity = true)
        }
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
        tb0[stage] = ((1.0 + alpha * a) / rawA0).toFloat()
        tb1[stage] = ((-2.0 * cosW0) / rawA0).toFloat()
        tb2[stage] = ((1.0 - alpha * a) / rawA0).toFloat()
        ta1[stage] = ((-2.0 * cosW0) / rawA0).toFloat()
        ta2[stage] = ((1.0 - alpha / a) / rawA0).toFloat()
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
        tb0[stage] = ((a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / rawA0).toFloat()
        tb1[stage] = ((2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / rawA0).toFloat()
        tb2[stage] = ((a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / rawA0).toFloat()
        ta1[stage] = ((-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / rawA0).toFloat()
        ta2[stage] = (((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / rawA0).toFloat()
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
        tb0[stage] = ((a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)) / rawA0).toFloat()
        tb1[stage] = ((-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / rawA0).toFloat()
        tb2[stage] = ((a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)) / rawA0).toFloat()
        ta1[stage] = ((2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / rawA0).toFloat()
        ta2[stage] = (((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha) / rawA0).toFloat()
    }

    private fun setUnity(stage: Int) {
        tb0[stage] = 1f
        tb1[stage] = 0f
        tb2[stage] = 0f
        ta1[stage] = 0f
        ta2[stage] = 0f
    }

    private fun softClip(x: Float): Float {
        if (abs(x) <= 0.94f) return x
        return when {
            x > 0.94f -> 0.94f + 0.06f * ((x - 0.94f) / (1f + abs(x - 0.94f)))
            else -> -0.94f - 0.06f * ((-x - 0.94f) / (1f + abs(-x - 0.94f)))
        }.coerceIn(-1f, 1f)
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
