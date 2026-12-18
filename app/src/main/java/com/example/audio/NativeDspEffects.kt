package com.example.audio

/**
 * JNI bridge for native C++ studio DSP effects compiled into `libsignalsmith_bridge.so`:
 * - 2x oversampled de-cramped 5-band EQ + Bass Boost + Preamp
 * - 8x8 Fast Walsh-Hadamard FDN Reverb
 * - 4 ms lookahead true-peak Mastering Limiter
 *
 * Gracefully falls back when [SignalsmithNativeEngine.isAvailable] is false (host JVM tests).
 */
internal object NativeDspEffects {
    val isAvailable: Boolean
        get() = SignalsmithNativeEngine.isAvailable

    @JvmStatic external fun nativeEqCreate(sampleRate: Int, channels: Int): Long
    @JvmStatic external fun nativeEqDestroy(handle: Long)
    @JvmStatic external fun nativeEqReset(handle: Long)
    @JvmStatic external fun nativeEqUpdateCoeffs(
        handle: Long,
        bands: FloatArray,
        bassBoostDb: Float,
        preampDb: Float,
        enabled: Boolean
    )
    @JvmStatic external fun nativeEqSnap(handle: Long)
    @JvmStatic external fun nativeEqProcess(handle: Long, buffer: FloatArray, frames: Int)

    @JvmStatic external fun nativeReverbCreate(sampleRate: Int, channels: Int): Long
    @JvmStatic external fun nativeReverbDestroy(handle: Long)
    @JvmStatic external fun nativeReverbReset(handle: Long)
    @JvmStatic external fun nativeReverbSetParams(
        handle: Long,
        enabled: Boolean,
        presetId: Int,
        wetMix: Float,
        dryMix: Float,
        roomSize: Float,
        damping: Float,
        width: Float
    )
    @JvmStatic external fun nativeReverbSnap(handle: Long)
    @JvmStatic external fun nativeReverbProcess(
        handle: Long,
        buffer: FloatArray,
        frames: Int,
        isTailDrain: Boolean
    )

    @JvmStatic external fun nativeLimiterCreate(sampleRate: Int, channels: Int): Long
    @JvmStatic external fun nativeLimiterDestroy(handle: Long)
    @JvmStatic external fun nativeLimiterReset(handle: Long)
    @JvmStatic external fun nativeLimiterProcess(
        handle: Long,
        input: FloatArray,
        frames: Int,
        output: FloatArray,
        ceiling: Float
    ): Int
    @JvmStatic external fun nativeLimiterFlush(
        handle: Long,
        output: FloatArray,
        maxFrames: Int,
        ceiling: Float
    ): Int
    @JvmStatic external fun nativeLimiterGain(handle: Long): Float
}
