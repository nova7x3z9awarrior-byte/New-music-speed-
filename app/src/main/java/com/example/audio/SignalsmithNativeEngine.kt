package com.example.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Zero-allocation JNI bridge around native C++ SignalsmithStretch engine.
 *
 * Uses cached Direct ByteBuffers (GetDirectBufferAddress) for planar/interleaved transfer
 * so steady-state audio processing produces zero heap allocations on the ExoPlayer audio thread.
 */
internal class SignalsmithNativeEngine : AutoCloseable {

    private var handle: Long = 0L
    private var channels: Int = 2
    private var configuredMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END

    private var directInBuf: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var directOutBuf: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var inCapFrames: Int = 0
    private var outCapFrames: Int = 0

    var intervalFrames: Int = 1323
        private set
    var latencyFrames: Int = 5292
        private set

    fun configure(sampleRate: Int, channelCount: Int, qualityMode: DspQualityMode): Boolean {
        if (!isAvailable) return false
        if (handle == 0L) {
            handle = nativeCreate()
        }
        if (handle == 0L) return false

        channels = channelCount.coerceIn(1, 8)
        configuredMode = qualityMode
        val modeCode = if (qualityMode == DspQualityMode.HIGH_PRECISION) 1 else 0
        nativeConfigure(handle, sampleRate, channels, modeCode)

        intervalFrames = nativeGetIntervalSamples(handle).coerceAtLeast(64)
        latencyFrames = nativeGetLatencySamples(handle).coerceAtLeast(512)
        ensureDirectInCapacity(max(8192, latencyFrames))
        ensureDirectOutCapacity(max(16384, latencyFrames * 3))
        return true
    }

    fun needsReconfigure(channelCount: Int, qualityMode: DspQualityMode): Boolean {
        return handle == 0L || configuredMode != qualityMode || channels != channelCount.coerceIn(1, 8)
    }

    fun reconfigureQualityIfNeeded(sampleRate: Int, channelCount: Int, qualityMode: DspQualityMode) {
        if (!isAvailable || handle == 0L) return
        if (!needsReconfigure(channelCount, qualityMode)) return
        configure(sampleRate, channelCount, qualityMode)
    }

    fun reset() {
        if (handle != 0L) {
            nativeReset(handle)
        }
    }

    fun setParameters(semitones: Float, preserveFormants: Boolean) {
        if (handle != 0L) {
            nativeSetParameters(handle, semitones, preserveFormants)
        }
    }

    fun getSeekLength(tempo: Float): Int {
        return if (handle != 0L) nativeGetSeekLength(handle, tempo) else 4096
    }

    fun getStagedFrames(): Int {
        return if (handle != 0L) nativeGetStagedFrames(handle) else 0
    }

    fun isPrimed(): Boolean {
        return handle != 0L && nativeIsPrimed(handle)
    }

    fun hasBufferedState(): Boolean {
        return handle != 0L && (nativeIsPrimed(handle) || nativeGetStagedFrames(handle) > 0)
    }

    fun pushInterleaved(srcInterleaved: FloatArray, srcOffsetFrames: Int, frameCount: Int) {
        if (handle == 0L || frameCount <= 0) return
        ensureDirectInCapacity(frameCount)
        directInBuf.clear()
        val fb = directInBuf.asFloatBuffer()
        fb.put(srcInterleaved, srcOffsetFrames * channels, frameCount * channels)
        nativePushInterleavedDirect(handle, directInBuf, frameCount)
    }

    fun processAvailable(
        tempo: Float,
        dstInterleaved: FloatArray,
        dstOffsetFrames: Int,
        maxOutFrames: Int
    ): Int {
        if (handle == 0L || maxOutFrames <= 0) return 0
        ensureDirectOutCapacity(maxOutFrames)
        val produced = nativeProcessDirect(handle, tempo, directOutBuf, maxOutFrames)
        if (produced > 0) {
            directOutBuf.clear()
            directOutBuf.limit(produced * channels * 4)
            directOutBuf.asFloatBuffer().get(dstInterleaved, dstOffsetFrames * channels, produced * channels)
        }
        return produced
    }

    fun flushEndOfStream(
        tempo: Float,
        dstInterleaved: FloatArray,
        dstOffsetFrames: Int,
        maxOutFrames: Int
    ): Int {
        if (handle == 0L || maxOutFrames <= 0) return 0
        ensureDirectOutCapacity(maxOutFrames)
        val produced = nativeFlushEosDirect(handle, tempo, directOutBuf, maxOutFrames)
        if (produced > 0) {
            directOutBuf.clear()
            directOutBuf.limit(produced * channels * 4)
            directOutBuf.asFloatBuffer().get(dstInterleaved, dstOffsetFrames * channels, produced * channels)
        }
        return produced
    }

    override fun close() {
        val h = handle
        handle = 0L
        if (h != 0L) {
            nativeDestroy(h)
        }
    }

    private fun ensureDirectInCapacity(frames: Int) {
        if (frames <= inCapFrames) return
        val newFrames = max(frames, max(8192, inCapFrames * 2))
        directInBuf = ByteBuffer.allocateDirect(newFrames * channels * 4).order(ByteOrder.nativeOrder())
        inCapFrames = newFrames
    }

    private fun ensureDirectOutCapacity(frames: Int) {
        if (frames <= outCapFrames) return
        val newFrames = max(frames, max(16384, outCapFrames * 2))
        directOutBuf = ByteBuffer.allocateDirect(newFrames * channels * 4).order(ByteOrder.nativeOrder())
        outCapFrames = newFrames
    }

    companion object {
        val isAvailable: Boolean = try {
            System.loadLibrary("signalsmith_stretch")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }

        @JvmStatic
        private external fun nativeCreate(): Long

        @JvmStatic
        private external fun nativeDestroy(handle: Long)

        @JvmStatic
        private external fun nativeConfigure(handle: Long, sampleRate: Int, channels: Int, qualityMode: Int)

        @JvmStatic
        private external fun nativeReset(handle: Long)

        @JvmStatic
        private external fun nativeSetParameters(handle: Long, semitones: Float, preserveFormants: Boolean)

        @JvmStatic
        private external fun nativeGetIntervalSamples(handle: Long): Int

        @JvmStatic
        private external fun nativeGetSeekLength(handle: Long, tempo: Float): Int

        @JvmStatic
        private external fun nativeGetLatencySamples(handle: Long): Int

        @JvmStatic
        private external fun nativeGetStagedFrames(handle: Long): Int

        @JvmStatic
        private external fun nativeIsPrimed(handle: Long): Boolean

        @JvmStatic
        private external fun nativePushInterleavedDirect(handle: Long, directInBuf: ByteBuffer, frames: Int)

        @JvmStatic
        private external fun nativeProcessDirect(
            handle: Long,
            tempo: Float,
            directOutBuf: ByteBuffer,
            maxOutFrames: Int
        ): Int

        @JvmStatic
        private external fun nativeFlushEosDirect(
            handle: Long,
            tempo: Float,
            directOutBuf: ByteBuffer,
            maxOutFrames: Int
        ): Int
    }
}
