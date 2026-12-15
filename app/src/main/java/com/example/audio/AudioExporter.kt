package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.data.AudioTrackItem
import com.example.data.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

data class ExportConfig(
    val track: AudioTrackItem,
    val format: ExportFormat,
    val tempoPercent: Float,
    val pitchSemitones: Float,
    val reverbEnabled: Boolean,
    val reverbPreset: ReverbPreset,
    val reverbWetMix: Float = reverbPreset.wetMix,
    val reverbDryMix: Float = reverbPreset.dryMix,
    val reverbRoomSize: Float = reverbPreset.roomSize,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val preserveFormants: Boolean = true,
    val qualityMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END
)

data class ExportResult(
    val displayLocation: String,
    val isInAppExportsDir: Boolean,
    val exportedUri: String? = null
)

class AudioExporter(private val context: Context) {

    suspend fun exportTrack(
        config: ExportConfig,
        onProgress: (Float) -> Unit
    ): ExportResult = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var wavOut: FileOutputStream? = null
        var muxerStarted = false
        var muxerTrackIndex = -1

        val tempFile = File.createTempFile("export_tmp_", ".${config.format.extension}", context.cacheDir)
        try {
            val srcUri = Uri.parse(config.track.uri)
            if (srcUri.scheme == "file" && srcUri.path != null) {
                extractor.setDataSource(srcUri.path!!)
            } else {
                extractor.setDataSource(context, srcUri, null)
            }

            var audioTrackIdx = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    inputFormat = fmt
                    break
                }
            }
            require(audioTrackIdx >= 0 && inputFormat != null) { "No audio stream found" }
            extractor.selectTrack(audioTrackIdx)

            val inputMime = inputFormat.getString(MediaFormat.KEY_MIME) ?: "audio/mpeg"
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            } else {
                (config.track.durationMs.coerceAtLeast(1000L) * 1000L)
            }

            var srcSampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            var srcChannelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 2

            val dec = MediaCodec.createDecoderByType(inputMime)
            decoder = dec
            dec.configure(inputFormat, null, null, 0)
            dec.start()

            val timePitch = NaturalTimePitchAudioProcessor().apply {
                setQualityMode(config.qualityMode)
                setPreserveFormants(config.preserveFormants)
                setTempo(config.tempoPercent / 100f)
                setPitchSemitones(config.pitchSemitones)
            }
            val equalizer = EqualizerAudioProcessor().apply {
                setSettings(config.equalizer)
            }
            val reverb = FreeverbAudioProcessor().apply {
                setReverb(
                    enabled = config.reverbEnabled,
                    preset = config.reverbPreset,
                    wetMix = config.reverbWetMix,
                    dryMix = config.reverbDryMix,
                    roomSize = config.reverbRoomSize
                )
            }

            var dspConfigured = false
            var outChannelCount = 2
            var outSampleRate = 44100
            var srcIsFloat = false
            var downmixScratch = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
            var totalWavPcmBytes = 0L
            var totalEncodedFrames = 0L
            var bytesPerFrame = 4

            fun downmixToStereoIfNeeded(pcm: ByteBuffer): ByteBuffer {
                if (srcChannelCount <= 2) return pcm
                val inBytesPerSample = if (srcIsFloat) 4 else 2
                val inFrameBytes = srcChannelCount * inBytesPerSample
                val frames = pcm.remaining() / inFrameBytes
                if (frames <= 0) return pcm
                val outBytes = frames * 2 * inBytesPerSample
                if (downmixScratch.capacity() < outBytes) {
                    downmixScratch = ByteBuffer.allocateDirect(outBytes * 2).order(ByteOrder.nativeOrder())
                }
                downmixScratch.clear()
                if (srcIsFloat) {
                    val fb = pcm.asFloatBuffer()
                    for (f in 0 until frames) {
                        val l = fb.get()
                        val r = fb.get()
                        var centerSum = 0f
                        for (c in 2 until srcChannelCount) {
                            centerSum += fb.get()
                        }
                        val cMix = (centerSum / (srcChannelCount - 2)) * 0.5f
                        downmixScratch.putFloat((l * 0.78f + cMix).coerceIn(-1f, 1f))
                        downmixScratch.putFloat((r * 0.78f + cMix).coerceIn(-1f, 1f))
                    }
                    pcm.position(pcm.position() + frames * inFrameBytes)
                } else {
                    val sb = pcm.asShortBuffer()
                    for (f in 0 until frames) {
                        val l = sb.get().toFloat()
                        val r = sb.get().toFloat()
                        var centerSum = 0f
                        for (c in 2 until srcChannelCount) {
                            centerSum += sb.get().toFloat()
                        }
                        val cMix = (centerSum / (srcChannelCount - 2)) * 0.5f
                        downmixScratch.putShort((l * 0.78f + cMix).roundToInt().coerceIn(-32768, 32767).toShort())
                        downmixScratch.putShort((r * 0.78f + cMix).roundToInt().coerceIn(-32768, 32767).toShort())
                    }
                    pcm.position(pcm.position() + frames * inFrameBytes)
                }
                downmixScratch.flip()
                return downmixScratch
            }

            fun pickAacSupportedRate(rate: Int): Int {
                return if (rate in SUPPORTED_AAC_RATES) rate
                else SUPPORTED_AAC_RATES.minByOrNull { kotlin.math.abs(it - rate) } ?: 44100
            }

            fun ensureOutputPipelineConfigured(fmt: MediaFormat) {
                if (dspConfigured) return
                srcSampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else srcSampleRate
                srcChannelCount = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else srcChannelCount

                val rawPcmEnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                ) {
                    fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    android.media.AudioFormat.ENCODING_PCM_16BIT
                }
                srcIsFloat = rawPcmEnc == android.media.AudioFormat.ENCODING_PCM_FLOAT
                val cEncoding = if (srcIsFloat) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
                val sampleBytes = if (srcIsFloat) 4 else 2

                outChannelCount = if (srcChannelCount > 2) 2 else srcChannelCount.coerceIn(1, 2)
                outSampleRate = if (config.format == ExportFormat.WAV_PCM) {
                    srcSampleRate.coerceIn(8000, 192000)
                } else {
                    pickAacSupportedRate(srcSampleRate)
                }
                bytesPerFrame = outChannelCount * sampleBytes

                val audioFmt = AudioProcessor.AudioFormat(srcSampleRate, outChannelCount, cEncoding)
                timePitch.configure(audioFmt)
                timePitch.flush()
                timePitch.setQualityMode(config.qualityMode)
                timePitch.setPreserveFormants(config.preserveFormants)
                timePitch.setTempo(config.tempoPercent / 100f)
                timePitch.setPitchSemitones(config.pitchSemitones)
                timePitch.snapTargetsImmediate()

                equalizer.configure(audioFmt)
                equalizer.flush()
                equalizer.setSettings(config.equalizer)
                equalizer.snapTargetsImmediate()

                reverb.configure(audioFmt)
                reverb.flush()
                reverb.setReverb(
                    enabled = config.reverbEnabled,
                    preset = config.reverbPreset,
                    wetMix = config.reverbWetMix,
                    dryMix = config.reverbDryMix,
                    roomSize = config.reverbRoomSize
                )
                reverb.snapTargetsImmediate()

                if (config.format == ExportFormat.WAV_PCM) {
                    val fos = FileOutputStream(tempFile)
                    fos.write(ByteArray(44))
                    wavOut = fos
                } else {
                    val configuredRate = outSampleRate
                    val encFormat = MediaFormat.createAudioFormat(
                        MediaFormat.MIMETYPE_AUDIO_AAC,
                        configuredRate,
                        outChannelCount
                    ).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, 256_000)
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                    }
                    val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                    encoder = enc
                    try {
                        enc.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    } catch (_: Throwable) {
                        outSampleRate = 44100
                        val fallbackFmt = MediaFormat.createAudioFormat(
                            MediaFormat.MIMETYPE_AUDIO_AAC,
                            44100,
                            outChannelCount
                        ).apply {
                            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
                            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                        }
                        enc.configure(fallbackFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    }
                    enc.start()
                    muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                }
                dspConfigured = true
            }

            var rateConvertBuf = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
            fun resampleIfNeededForAac(pcm: ByteBuffer): ByteBuffer {
                if (config.format == ExportFormat.WAV_PCM || outSampleRate == srcSampleRate || srcIsFloat) {
                    return pcm
                }
                val inFrames = pcm.remaining() / bytesPerFrame
                if (inFrames <= 1) return pcm
                val ratio = outSampleRate.toDouble() / srcSampleRate.toDouble()
                val outFrames = (inFrames * ratio).toInt().coerceAtLeast(1)
                val outBytes = outFrames * bytesPerFrame
                if (rateConvertBuf.capacity() < outBytes) {
                    rateConvertBuf = ByteBuffer.allocateDirect(outBytes * 2).order(ByteOrder.nativeOrder())
                }
                rateConvertBuf.clear()
                val sb = pcm.asShortBuffer()
                for (o in 0 until outFrames) {
                    val srcPos = (o / ratio).coerceIn(0.0, (inFrames - 1).toDouble())
                    val i0 = srcPos.toInt()
                    val i1 = (i0 + 1).coerceAtMost(inFrames - 1)
                    val frac = (srcPos - i0).toFloat()
                    for (ch in 0 until outChannelCount) {
                        val s0 = sb.get(i0 * outChannelCount + ch).toFloat()
                        val s1 = sb.get(i1 * outChannelCount + ch).toFloat()
                        val v = (s0 + frac * (s1 - s0)).roundToInt().coerceIn(-32768, 32767).toShort()
                        rateConvertBuf.putShort(v)
                    }
                }
                pcm.position(pcm.position() + inFrames * bytesPerFrame)
                rateConvertBuf.flip()
                return rateConvertBuf
            }

            val encInfo = MediaCodec.BufferInfo()
            fun drainEncoder(endOfStream: Boolean) {
                val enc = encoder ?: return
                val mx = muxer ?: return
                var eosWaitLoops = 0
                while (true) {
                    val outIdx = enc.dequeueOutputBuffer(encInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            eosWaitLoops++
                            if (eosWaitLoops > 200) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                muxerTrackIndex = mx.addTrack(enc.outputFormat)
                                mx.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            eosWaitLoops = 0
                            val encodedBuf = enc.getOutputBuffer(outIdx)
                            if (encodedBuf != null && encInfo.size > 0 && (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                if (muxerStarted) {
                                    encodedBuf.position(encInfo.offset)
                                    encodedBuf.limit(encInfo.offset + encInfo.size)
                                    mx.writeSampleData(muxerTrackIndex, encodedBuf, encInfo)
                                }
                            }
                            val eos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            enc.releaseOutputBuffer(outIdx, false)
                            if (eos) break
                        }
                    }
                }
            }

            fun feedEncoderChunk(rawPcm: ByteBuffer) {
                val enc = encoder ?: return
                val pcm = resampleIfNeededForAac(rawPcm)
                val frameBytes = bytesPerFrame.coerceAtLeast(2)
                while (pcm.remaining() >= frameBytes) {
                    val inIdx = enc.dequeueInputBuffer(10_000L)
                    if (inIdx < 0) {
                        drainEncoder(false)
                        continue
                    }
                    val inBuf = enc.getInputBuffer(inIdx) ?: continue
                    inBuf.clear()
                    val rawCap = minOf(pcm.remaining(), inBuf.capacity())
                    val alignedCopy = (rawCap / frameBytes) * frameBytes
                    if (alignedCopy <= 0) {
                        enc.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                        break
                    }
                    val oldLimit = pcm.limit()
                    pcm.limit(pcm.position() + alignedCopy)
                    inBuf.put(pcm)
                    pcm.limit(oldLimit)
                    val frames = (alignedCopy / frameBytes).toLong()
                    val ptsUs = (totalEncodedFrames * 1_000_000L) / outSampleRate.coerceAtLeast(1)
                    totalEncodedFrames += frames
                    enc.queueInputBuffer(inIdx, 0, alignedCopy, ptsUs, 0)
                    drainEncoder(false)
                }
            }

            fun flushReverbOutput() {
                while (true) {
                    val revOut = reverb.output
                    if (!revOut.hasRemaining()) break
                    if (config.format == ExportFormat.WAV_PCM) {
                        val fos = wavOut ?: break
                        val len = revOut.remaining()
                        val bytes = ByteArray(len)
                        revOut.get(bytes)
                        fos.write(bytes)
                        totalWavPcmBytes += len
                    } else {
                        feedEncoderChunk(revOut)
                    }
                }
            }

            fun drainEqToReverb() {
                while (true) {
                    val eqOut = equalizer.output
                    if (!eqOut.hasRemaining()) break
                    while (eqOut.hasRemaining()) {
                        reverb.queueInput(eqOut)
                        flushReverbOutput()
                    }
                }
            }

            fun drainTimePitchToEq() {
                while (true) {
                    val tpOut = timePitch.output
                    if (!tpOut.hasRemaining()) break
                    while (tpOut.hasRemaining()) {
                        equalizer.queueInput(tpOut)
                        drainEqToReverb()
                    }
                }
            }

            var extractorDone = false
            var decoderDone = false
            val decInfo = MediaCodec.BufferInfo()
            var lastReportedProgress = 0f

            while (!decoderDone) {
                currentCoroutineContext().ensureActive()

                if (!extractorDone) {
                    val inIdx = dec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = dec.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (sampleSize < 0) {
                            dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorDone = true
                        } else {
                            val pts = extractor.sampleTime
                            dec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                            val p = (pts.toFloat() / durationUs.toFloat()).coerceIn(0f, 0.94f)
                            if (p - lastReportedProgress >= 0.02f) {
                                lastReportedProgress = p
                                onProgress(p)
                            }
                        }
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(decInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        ensureOutputPipelineConfigured(dec.outputFormat)
                    }
                    outIdx >= 0 -> {
                        if (!dspConfigured) {
                            ensureOutputPipelineConfigured(dec.outputFormat)
                        }
                        val outBuf = dec.getOutputBuffer(outIdx)
                        if (outBuf != null && decInfo.size > 0) {
                            outBuf.position(decInfo.offset)
                            outBuf.limit(decInfo.offset + decInfo.size)
                            val pcmSlice = downmixToStereoIfNeeded(
                                outBuf.slice().order(ByteOrder.nativeOrder())
                            )
                            while (pcmSlice.hasRemaining()) {
                                timePitch.queueInput(pcmSlice)
                                drainTimePitchToEq()
                            }
                        }
                        val eos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        dec.releaseOutputBuffer(outIdx, false)
                        if (eos) {
                            decoderDone = true
                        }
                    }
                }
            }

            if (dspConfigured) {
                timePitch.queueEndOfStream()
                drainTimePitchToEq()
                equalizer.queueEndOfStream()
                drainEqToReverb()
                reverb.queueEndOfStream()
                flushReverbOutput()
                onProgress(0.96f)

                if (config.format == ExportFormat.WAV_PCM) {
                    wavOut?.flush()
                    wavOut?.close()
                    wavOut = null
                    writeWavHeader(tempFile, totalWavPcmBytes, srcSampleRate, outChannelCount)
                } else {
                    val enc = encoder
                    if (enc != null) {
                        val inIdx = enc.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val ptsUs = (totalEncodedFrames * 1_000_000L) / outSampleRate.coerceAtLeast(1)
                            enc.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        }
                        drainEncoder(true)
                    }
                    if (muxerStarted) {
                        muxer?.stop()
                    }
                }
            }

            muxer?.release()
            muxer = null
            encoder?.stop()
            encoder?.release()
            encoder = null
            dec.stop()
            dec.release()
            decoder = null
            extractor.release()

            val sanitizedTitle = config.track.title
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .take(55)
                .ifBlank { "Track" }
            val speedTag = "${config.tempoPercent.roundToInt()}pct"
            val pitchTag = if (config.pitchSemitones >= 0f) {
                "+${String.format(java.util.Locale.US, "%.1f", config.pitchSemitones)}st"
            } else {
                "${String.format(java.util.Locale.US, "%.1f", config.pitchSemitones)}st"
            }
            val fileName = "${sanitizedTitle}_${speedTag}_${pitchTag}.${config.format.extension}"

            val result = publishExportedFile(tempFile, fileName, config.format)
            onProgress(1f)
            result
        } finally {
            try { wavOut?.close() } catch (_: Throwable) {}
            try { if (muxerStarted) muxer?.stop() } catch (_: Throwable) {}
            try { muxer?.release() } catch (_: Throwable) {}
            try { encoder?.stop() } catch (_: Throwable) {}
            try { encoder?.release() } catch (_: Throwable) {}
            try { decoder?.stop() } catch (_: Throwable) {}
            try { decoder?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
            try { tempFile.delete() } catch (_: Throwable) {}
        }
    }

    private fun writeWavHeader(file: File, totalAudioBytes: Long, sampleRate: Int, channels: Int) {
        val byteRate = sampleRate * channels * 2
        val totalDataLen = totalAudioBytes + 36L
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(totalDataLen.toInt())
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1.toShort())
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * 2).toShort())
        header.putShort(16.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(totalAudioBytes.toInt())

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(header.array())
        }
    }

    private fun publishExportedFile(
        tempFile: File,
        fileName: String,
        format: ExportFormat
    ): ExportResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, format.mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Music Speed")
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val insertedUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Unable to create MediaStore export entry")
            try {
                resolver.openOutputStream(insertedUri)?.use { out ->
                    tempFile.inputStream().use { inp -> inp.copyTo(out) }
                } ?: throw IllegalStateException("Unable to open MediaStore output stream")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(insertedUri, doneValues, null, null)
                return ExportResult(
                    displayLocation = "Music/Music Speed/$fileName",
                    isInAppExportsDir = false,
                    exportedUri = insertedUri.toString()
                )
            } catch (t: Throwable) {
                try {
                    resolver.delete(insertedUri, null, null)
                } catch (_: Throwable) {
                }
                throw t
            }
        } else {
            val dir = File(context.filesDir, "Exports").apply { mkdirs() }
            var dest = File(dir, fileName)
            if (dest.exists()) {
                val base = fileName.substringBeforeLast('.')
                dest = File(dir, "${base}_${System.currentTimeMillis() % 10000}.${format.extension}")
            }
            tempFile.copyTo(dest, overwrite = true)
            return ExportResult(
                displayLocation = "Exports/${dest.name}",
                isInAppExportsDir = true,
                exportedUri = Uri.fromFile(dest).toString()
            )
        }
    }

    companion object {
        private val SUPPORTED_AAC_RATES = intArrayOf(
            8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000
        )
    }
}
