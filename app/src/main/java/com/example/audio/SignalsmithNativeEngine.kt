package com.example.audio

import java.io.Closeable

/**
 * Thin JNI wrapper around the official open-source Signalsmith Stretch C++ engine
 * (`libsignalsmith_bridge.so`).
 *
 * Gracefully reports [isAvailable] = false on host JVM environments (e.g., Robolectric unit tests)
 * so [NaturalTimePitchAudioProcessor] seamlessly falls back to the Kotlin phase-locked vocoder.
 */
class SignalsmithNativeEngine(
    val channels: Int,
    val sampleRate: Int,
    val highQuality: Boolean
) : Closeable {

    @Volatile
    private var handle: Long = 0L

    init {
        if (isAvailable) {
            handle = nativeCreate(channels, sampleRate, highQuality)
        }
    }

    val isCreated: Boolean
        get() = handle != 0L

    val inputLatency: Int
        get() = handle.takeIf { it != 0L }?.let { nativeGetInputLatency(it) } ?: 0

    val outputLatency: Int
        get() = handle.takeIf { it != 0L }?.let { nativeGetOutputLatency(it) } ?: 0

    val seekLength: Int
        get() = handle.takeIf { it != 0L }?.let { nativeGetSeekLength(it) } ?: 0

    fun reset() {
        val h = handle
        if (h != 0L) nativeReset(h)
    }

    fun setParams(
        pitchFactor: Float,
        preserveFormants: Boolean,
        formantShiftSemitones: Float = 0f,
        tonalityLimitHz: Float = DEFAULT_TONALITY_LIMIT_HZ
    ) {
        val h = handle
        if (h != 0L) nativeSetParams(h, pitchFactor, preserveFormants, formantShiftSemitones, tonalityLimitHz)
    }

    fun seekInterleaved(input: FloatArray, inputFrames: Int, playbackRate: Double) {
        val h = handle
        if (h != 0L && inputFrames > 0) {
            nativeSeekInterleaved(h, input, inputFrames, playbackRate)
        }
    }

    fun processInterleaved(
        input: FloatArray,
        inputFrames: Int,
        output: FloatArray,
        outputFrames: Int
    ): Boolean {
        val h = handle
        if (h == 0L || outputFrames <= 0) return false
        return nativeProcessInterleaved(h, input, inputFrames, output, outputFrames)
    }

    fun flushInterleaved(
        output: FloatArray,
        outputFrames: Int,
        playbackRate: Float = 0f
    ): Boolean {
        val h = handle
        if (h == 0L || outputFrames <= 0) return false
        return nativeFlushInterleaved(h, output, outputFrames, playbackRate)
    }

    override fun close() {
        val h = handle
        if (h != 0L) {
            handle = 0L
            nativeDestroy(h)
        }
    }

    protected fun finalize() {
        close()
    }

    companion object {
        const val DEFAULT_TONALITY_LIMIT_HZ: Float = 8000f

        val isAvailable: Boolean by lazy {
            try {
                System.loadLibrary("signalsmith_bridge")
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }

    private external fun nativeCreate(channels: Int, sampleRate: Int, highQuality: Boolean): Long
    private external fun nativeDestroy(handle: Long)
    private external fun nativeReset(handle: Long)
    private external fun nativeSetParams(
        handle: Long,
        pitchFactor: Float,
        preserveFormants: Boolean,
        formantShiftSemitones: Float,
        tonalityLimitHz: Float
    )
    private external fun nativeGetInputLatency(handle: Long): Int
    private external fun nativeGetOutputLatency(handle: Long): Int
    private external fun nativeGetSeekLength(handle: Long): Int
    private external fun nativeSeekInterleaved(
        handle: Long,
        input: FloatArray,
        inputFrames: Int,
        playbackRate: Double
    )
    private external fun nativeProcessInterleaved(
        handle: Long,
        input: FloatArray,
        inputFrames: Int,
        output: FloatArray,
        outputFrames: Int
    ): Boolean
    private external fun nativeFlushInterleaved(
        handle: Long,
        output: FloatArray,
        outputFrames: Int,
        playbackRate: Float
    ): Boolean
}
