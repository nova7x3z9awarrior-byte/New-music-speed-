package com.example.music.audio

/**
 * JNI wrapper for official Rubber Band Library 4.0.0 (libslowdown_rb.so),
 * configured with the exact real-time engine options from nivaca/slowdown-android:
 * - QUALITY_HIGH  (0): R3 Studio (OptionEngineFiner | OptionWindowStandard)
 * - QUALITY_LIGHT (1): R3 Light  (OptionEngineFiner | OptionWindowShort)
 * - QUALITY_R2    (2): R2 Crisp  (OptionEngineFaster | OptionTransientsCrisp)
 */
object RubberBandNative {
    const val QUALITY_HIGH = 0
    const val QUALITY_LIGHT = 1
    const val QUALITY_R2 = 2

    val isAvailable: Boolean = try {
        System.loadLibrary("slowdown_rb")
        true
    } catch (_: Throwable) {
        false
    }

    external fun nativeCreate(
        sampleRate: Int,
        channels: Int,
        quality: Int,
        preserveFormants: Boolean
    ): Long

    external fun nativeDestroy(handle: Long)
    external fun nativeReset(handle: Long)
    external fun nativeSetTimeRatio(handle: Long, timeRatio: Double)
    external fun nativeSetPitchScale(handle: Long, pitchScale: Double)
    external fun nativeSetFormantsPreserved(handle: Long, preserved: Boolean)
    external fun nativeGetStartDelay(handle: Long): Int
    external fun nativeAvailable(handle: Long): Int

    external fun nativeProcessInterleaved(
        handle: Long,
        inInterleaved: FloatArray?,
        inFrames: Int,
        isFinal: Boolean,
        outInterleaved: FloatArray,
        maxOutFrames: Int
    ): Int

    fun qualityCodeFor(mode: DspQualityMode): Int = when (mode) {
        DspQualityMode.HIGH_PRECISION -> QUALITY_HIGH
        DspQualityMode.SMOOTH_LOW_END -> QUALITY_LIGHT
        DspQualityMode.R2_CRISP -> QUALITY_R2
    }
}
