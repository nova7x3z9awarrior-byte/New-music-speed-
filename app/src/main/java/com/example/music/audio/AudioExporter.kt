package com.example.music.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.music.data.AudioTrackItem
import com.example.music.data.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class ExportConfig(
    val track: AudioTrackItem,
    val format: ExportFormat,
    val tempoPercent: Float,
    val pitchSemitones: Float,
    val reverbEnabled: Boolean,
    val reverbPreset: ReverbPreset,
    val reverbWetMix: Float = reverbPreset.wetMix,
    val pitchCents: Int = 0,
    val reverbDryMix: Float = reverbPreset.dryMix,
    val reverbRoomSize: Float = reverbPreset.roomSize,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val preserveFormants: Boolean = true,
    val qualityMode: DspQualityMode = DspQualityMode.HIGH_PRECISION
)

data class ExportResult(
    val displayLocation: String,
    val isInAppExportsDir: Boolean,
    val exportedUri: String? = null
)

@OptIn(UnstableApi::class)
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
        var flacEncoder: FlacEncoder? = null
        var muxerStarted = false
        var muxerTrackIndex = -1

        val tempDir = File(context.cacheDir, "shared_exports").apply { mkdirs() }
        val tempFile = File.createTempFile("export_tmp_", ".${config.format.extension}", tempDir)
        try {
            val srcUri = Uri.parse(config.track.uri)
            val sourceMeta = readSourceMetadata(srcUri, config.track)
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
                setDitherEnabled(false)
            }
            val equalizer = EqualizerAudioProcessor().apply {
                setSettings(config.equalizer)
                setDitherEnabled(false)
            }
            val reverb = FreeverbAudioProcessor().apply {
                setReverb(
                    enabled = config.reverbEnabled,
                    preset = config.reverbPreset,
                    wetMix = config.reverbWetMix,
                    dryMix = config.reverbDryMix,
                    roomSize = config.reverbRoomSize
                )
                setDitherEnabled(true)
            }

            var dspConfigured = false
            var outChannelCount = 2
            var outSampleRate = 44100
            var srcIsFloat = false
            var downmixScratch = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
            var floatToPcm16Scratch = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
            var wavScratchBytes = ByteArray(0)
            var totalWavPcmBytes = 0L
            var totalEncodedFrames = 0L
            var bytesPerFrame = 4
            var ditherSeed = 0x51A7_9B3D

            fun downmixFramePair(
                ch: Int,
                s0: Float,
                s1: Float,
                s2: Float,
                s3: Float,
                s4: Float,
                s5: Float,
                s6: Float,
                s7: Float
            ): Long {
                val left: Float
                val right: Float
                when (ch) {
                    3 -> {
                        left = s0 * 0.707f + s2 * 0.5f
                        right = s1 * 0.707f + s2 * 0.5f
                    }
                    4 -> {
                        left = s0 * 0.58f + s2 * 0.41f
                        right = s1 * 0.58f + s3 * 0.41f
                    }
                    5 -> {
                        left = s0 * 0.52f + s2 * 0.368f + s3 * 0.368f
                        right = s1 * 0.52f + s2 * 0.368f + s4 * 0.368f
                    }
                    6 -> {
                        val centerLfe = s2 * 0.354f + s3 * 0.14f
                        left = s0 * 0.50f + centerLfe + s4 * 0.354f
                        right = s1 * 0.50f + centerLfe + s5 * 0.354f
                    }
                    7 -> {
                        val shared = s2 * 0.34f + s3 * 0.12f + s4 * 0.24f
                        left = s0 * 0.48f + shared + s5 * 0.34f
                        right = s1 * 0.48f + shared + s6 * 0.34f
                    }
                    else -> {
                        val shared = s2 * 0.325f + s3 * 0.11f
                        left = s0 * 0.46f + shared + (s4 + s6) * 0.325f
                        right = s1 * 0.46f + shared + (s5 + s7) * 0.325f
                    }
                }
                val lBits = left.toRawBits().toLong() and 0xFFFF_FFFFL
                val rBits = right.toRawBits().toLong() and 0xFFFF_FFFFL
                return (lBits shl 32) or rBits
            }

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
                val ch = srcChannelCount
                if (srcIsFloat) {
                    val fb = pcm.asFloatBuffer()
                    for (f in 0 until frames) {
                        val s0 = fb.get(); val s1 = fb.get()
                        if (ch in 3..8) {
                            val s2 = fb.get()
                            val s3 = if (ch >= 4) fb.get() else 0f
                            val s4 = if (ch >= 5) fb.get() else 0f
                            val s5 = if (ch >= 6) fb.get() else 0f
                            val s6 = if (ch >= 7) fb.get() else 0f
                            val s7 = if (ch >= 8) fb.get() else 0f
                            val packed = downmixFramePair(ch, s0, s1, s2, s3, s4, s5, s6, s7)
                            downmixScratch.putFloat(Float.fromBits((packed ushr 32).toInt()).coerceIn(-1f, 1f))
                            downmixScratch.putFloat(Float.fromBits(packed.toInt()).coerceIn(-1f, 1f))
                        } else {
                            var sideL = 0f; var sideR = 0f
                            for (cIdx in 2 until ch) {
                                val s = fb.get()
                                if (cIdx % 2 == 0) sideL += s else sideR += s
                            }
                            val scale = 0.5f / (ch / 2).coerceAtLeast(1)
                            downmixScratch.putFloat((s0 * 0.5f + sideL * scale).coerceIn(-1f, 1f))
                            downmixScratch.putFloat((s1 * 0.5f + sideR * scale).coerceIn(-1f, 1f))
                        }
                    }
                    pcm.position(pcm.position() + frames * inFrameBytes)
                } else {
                    val sb = pcm.asShortBuffer()
                    for (f in 0 until frames) {
                        val s0 = sb.get().toFloat(); val s1 = sb.get().toFloat()
                        if (ch in 3..8) {
                            val s2 = sb.get().toFloat()
                            val s3 = if (ch >= 4) sb.get().toFloat() else 0f
                            val s4 = if (ch >= 5) sb.get().toFloat() else 0f
                            val s5 = if (ch >= 6) sb.get().toFloat() else 0f
                            val s6 = if (ch >= 7) sb.get().toFloat() else 0f
                            val s7 = if (ch >= 8) sb.get().toFloat() else 0f
                            val packed = downmixFramePair(ch, s0, s1, s2, s3, s4, s5, s6, s7)
                            val l = Float.fromBits((packed ushr 32).toInt())
                            val r = Float.fromBits(packed.toInt())
                            downmixScratch.putShort(l.roundToInt().coerceIn(-32768, 32767).toShort())
                            downmixScratch.putShort(r.roundToInt().coerceIn(-32768, 32767).toShort())
                        } else {
                            var sideL = 0f; var sideR = 0f
                            for (cIdx in 2 until ch) {
                                val s = sb.get().toFloat()
                                if (cIdx % 2 == 0) sideL += s else sideR += s
                            }
                            val scale = 0.5f / (ch / 2).coerceAtLeast(1)
                            downmixScratch.putShort((s0 * 0.5f + sideL * scale).roundToInt().coerceIn(-32768, 32767).toShort())
                            downmixScratch.putShort((s1 * 0.5f + sideR * scale).roundToInt().coerceIn(-32768, 32767).toShort())
                        }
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

                val rawPcmEnc = if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    android.media.AudioFormat.ENCODING_PCM_16BIT
                }
                srcIsFloat = rawPcmEnc == android.media.AudioFormat.ENCODING_PCM_FLOAT
                val cEncoding = if (srcIsFloat) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT

                outChannelCount = if (srcChannelCount > 2) 2 else srcChannelCount.coerceIn(1, 2)
                outSampleRate = if (config.format == ExportFormat.M4A_AAC) {
                    pickAacSupportedRate(srcSampleRate)
                } else {
                    srcSampleRate.coerceIn(8000, 192000)
                }
                // Output stage (WAV, FLAC & AAC encoder) writes 16-bit PCM (with TPDF dither when decoder outputs Float)
                bytesPerFrame = outChannelCount * 2

                val audioFmt = AudioProcessor.AudioFormat(srcSampleRate, outChannelCount, cEncoding)
                timePitch.configure(audioFmt)
                timePitch.flush()
                timePitch.setQualityMode(config.qualityMode)
                timePitch.setPreserveFormants(config.preserveFormants)
                timePitch.setTempo(config.tempoPercent / 100f)
                timePitch.setPitchSemitonesAndCents(config.pitchSemitones, config.pitchCents)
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

                when (config.format) {
                    ExportFormat.WAV_PCM -> {
                        val fos = FileOutputStream(tempFile)
                        fos.write(ByteArray(44))
                        wavOut = fos
                    }
                    ExportFormat.FLAC_LOSSLESS -> {
                        flacEncoder = FlacEncoder(
                            outputFile = tempFile,
                            sampleRate = outSampleRate,
                            channels = outChannelCount,
                            meta = sourceMeta
                        )
                    }
                    ExportFormat.M4A_AAC -> {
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
                }
                dspConfigured = true
            }

            fun convertFloatPcmTo16BitIfNeeded(pcm: ByteBuffer): ByteBuffer {
                if (!srcIsFloat) return pcm
                val totalSamples = pcm.remaining() / 4
                if (totalSamples <= 0) return pcm
                val outBytes = totalSamples * 2
                if (floatToPcm16Scratch.capacity() < outBytes) {
                    floatToPcm16Scratch = ByteBuffer.allocateDirect(outBytes * 2).order(ByteOrder.nativeOrder())
                }
                floatToPcm16Scratch.clear()
                val fb = pcm.asFloatBuffer()
                var seed = ditherSeed
                for (i in 0 until totalSamples) {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val u1 = (seed and 0xFFFF) * (1f / 65536f)
                    val u2 = ((seed ushr 16) and 0xFFFF) * (1f / 65536f)
                    val tpdf = u1 - u2
                    val sample = fb.get(i).coerceIn(-1f, 1f)
                    val s16 = (sample * 32767f + tpdf).roundToInt().coerceIn(-32768, 32767).toShort()
                    floatToPcm16Scratch.putShort(s16)
                }
                ditherSeed = seed
                pcm.position(pcm.position() + totalSamples * 4)
                floatToPcm16Scratch.flip()
                return floatToPcm16Scratch
            }

            // Stateful 12-tap Blackman-Harris windowed Sinc resampler (+ 2nd-order AA LP when downsampling)
            var rateConvertBuf = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
            var resampHistFloat = FloatArray(0)
            var resampHistFrames = 0
            var resampPhasePos = 0.0
            var aaConfigured = false
            var aaB0 = 1f; var aaB1 = 0f; var aaB2 = 0f; var aaA1 = 0f; var aaA2 = 0f
            var aaX1 = FloatArray(2); var aaX2 = FloatArray(2)
            var aaY1 = FloatArray(2); var aaY2 = FloatArray(2)
            val sincTable = buildExportSincTable()

            fun resampleIfNeededForAac(pcm16: ByteBuffer): ByteBuffer {
                if (config.format != ExportFormat.M4A_AAC || outSampleRate == srcSampleRate) {
                    return pcm16
                }
                val ch = outChannelCount
                val inFrames = pcm16.remaining() / bytesPerFrame
                if (inFrames <= 0) return pcm16

                val neededHist = resampHistFrames + inFrames
                if (resampHistFloat.size < neededHist * ch) {
                    resampHistFloat = resampHistFloat.copyOf(max(neededHist * ch, resampHistFloat.size * 2 + 4096))
                }

                // Configure anti-aliasing filter when downsampling (e.g. 96kHz -> 48kHz or 48kHz -> 44.1kHz)
                val needsAa = outSampleRate < srcSampleRate
                if (needsAa && !aaConfigured) {
                    val cutoff = (0.44 * outSampleRate).coerceIn(1000.0, srcSampleRate * 0.45)
                    val w0 = 2.0 * PI * cutoff / srcSampleRate
                    val cosW = cos(w0)
                    val alpha = sin(w0) / sqrt(2.0)
                    val a0 = 1.0 + alpha
                    aaB0 = ((1.0 - cosW) * 0.5 / a0).toFloat()
                    aaB1 = ((1.0 - cosW) / a0).toFloat()
                    aaB2 = aaB0
                    aaA1 = (-2.0 * cosW / a0).toFloat()
                    aaA2 = ((1.0 - alpha) / a0).toFloat()
                    aaConfigured = true
                }

                val sb = pcm16.asShortBuffer()
                val invShort = 1f / 32768f
                val writeBase = resampHistFrames * ch
                if (needsAa) {
                    for (f in 0 until inFrames) {
                        val base = writeBase + f * ch
                        for (c in 0 until ch) {
                            val x0 = sb.get(f * ch + c) * invShort
                            val y0 = aaB0 * x0 + aaB1 * aaX1[c] + aaB2 * aaX2[c] - aaA1 * aaY1[c] - aaA2 * aaY2[c]
                            aaX2[c] = aaX1[c]; aaX1[c] = x0
                            aaY2[c] = aaY1[c]; aaY1[c] = y0
                            resampHistFloat[base + c] = y0
                        }
                    }
                } else {
                    for (s in 0 until inFrames * ch) {
                        resampHistFloat[writeBase + s] = sb.get(s) * invShort
                    }
                }
                pcm16.position(pcm16.position() + inFrames * bytesPerFrame)
                resampHistFrames += inFrames

                if (resampPhasePos < EXPORT_SINC_LEAD) {
                    resampPhasePos = EXPORT_SINC_LEAD.toDouble()
                }
                val maxReadable = resampHistFrames - EXPORT_SINC_PAD
                if (maxReadable <= resampPhasePos) {
                    rateConvertBuf.clear().flip()
                    return rateConvertBuf
                }

                val stride = srcSampleRate.toDouble() / outSampleRate.toDouble()
                val estOut = ((maxReadable - resampPhasePos) / stride).toInt().coerceAtLeast(1) + 8
                val estBytes = estOut * bytesPerFrame
                if (rateConvertBuf.capacity() < estBytes) {
                    rateConvertBuf = ByteBuffer.allocateDirect(estBytes * 2).order(ByteOrder.nativeOrder())
                }
                rateConvertBuf.clear()

                var phase = resampPhasePos
                while (phase <= maxReadable.toDouble()) {
                    val idx = phase.toInt()
                    val phasePos = (phase - idx) * EXPORT_SINC_PHASES
                    val p0 = phasePos.toInt().coerceIn(0, EXPORT_SINC_PHASES - 1)
                    val pAlpha = (phasePos - p0).toFloat()
                    val tBase0 = p0 * EXPORT_SINC_TAPS
                    val tBase1 = tBase0 + EXPORT_SINC_TAPS
                    val baseFrame = idx - EXPORT_SINC_LEAD

                    for (c in 0 until ch) {
                        var sum = 0f
                        for (k in 0 until EXPORT_SINC_TAPS) {
                            val w = sincTable[tBase0 + k] + pAlpha * (sincTable[tBase1 + k] - sincTable[tBase0 + k])
                            sum += resampHistFloat[(baseFrame + k) * ch + c] * w
                        }
                        val v = (sum * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                        rateConvertBuf.putShort(v)
                    }
                    phase += stride
                }
                resampPhasePos = phase

                val keepFrom = (resampPhasePos.toInt() - EXPORT_SINC_LEAD).coerceAtLeast(0)
                if (keepFrom > 0) {
                    val rem = resampHistFrames - keepFrom
                    if (rem > 0) {
                        System.arraycopy(resampHistFloat, keepFrom * ch, resampHistFloat, 0, rem * ch)
                    }
                    resampHistFrames = max(0, rem)
                    resampPhasePos -= keepFrom
                }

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
                    val pcm16 = convertFloatPcmTo16BitIfNeeded(revOut)
                    if (!pcm16.hasRemaining()) continue
                    when (config.format) {
                        ExportFormat.WAV_PCM -> {
                            val fos = wavOut ?: break
                            val len = pcm16.remaining()
                            if (wavScratchBytes.size < len) {
                                wavScratchBytes = ByteArray(maxOf(len, wavScratchBytes.size * 2 + 4096))
                            }
                            pcm16.get(wavScratchBytes, 0, len)
                            fos.write(wavScratchBytes, 0, len)
                            totalWavPcmBytes += len
                        }
                        ExportFormat.FLAC_LOSSLESS -> {
                            flacEncoder?.writePcm16(pcm16)
                        }
                        ExportFormat.M4A_AAC -> {
                            feedEncoderChunk(pcm16)
                        }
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
            var postEosDequeueTries = 0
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
                            val p = ((pts.toFloat() / durationUs.toFloat()) * 0.88f).coerceIn(0f, 0.88f)
                            if (p - lastReportedProgress >= 0.02f) {
                                lastReportedProgress = p
                                onProgress(p)
                            }
                        }
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(decInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (extractorDone) {
                            postEosDequeueTries++
                            if (postEosDequeueTries > 250) break
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        postEosDequeueTries = 0
                        ensureOutputPipelineConfigured(dec.outputFormat)
                    }
                    outIdx >= 0 -> {
                        postEosDequeueTries = 0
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

            if (!dspConfigured) {
                throw IllegalStateException("No audio frames decoded from source file")
            }

            onProgress(0.90f)
            timePitch.queueEndOfStream()
            drainTimePitchToEq()
            equalizer.queueEndOfStream()
            drainEqToReverb()
            reverb.queueEndOfStream()
            flushReverbOutput()
            onProgress(0.94f)

            when (config.format) {
                ExportFormat.WAV_PCM -> {
                    wavOut?.flush()
                    wavOut?.close()
                    wavOut = null
                    if (totalWavPcmBytes <= 0L) {
                        throw IllegalStateException("Exported WAV contains no audio frames")
                    }
                    writeWavHeader(tempFile, totalWavPcmBytes, outSampleRate, outChannelCount)
                }
                ExportFormat.FLAC_LOSSLESS -> {
                    val encodedFlacFrames = flacEncoder?.finish() ?: 0L
                    flacEncoder = null
                    if (encodedFlacFrames <= 0L || tempFile.length() <= 64L) {
                        throw IllegalStateException("Exported FLAC contains no audio frames")
                    }
                }
                ExportFormat.M4A_AAC -> {
                    if (outSampleRate != srcSampleRate && resampHistFrames > 0) {
                        val padBytes = ByteBuffer.allocate(EXPORT_SINC_PAD * bytesPerFrame).order(ByteOrder.nativeOrder())
                        feedEncoderChunk(padBytes)
                    }
                    val enc = encoder
                    if (enc != null) {
                        var eosQueued = false
                        var eosRetries = 0
                        while (!eosQueued && eosRetries < 200) {
                            currentCoroutineContext().ensureActive()
                            val inIdx = enc.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val ptsUs = (totalEncodedFrames * 1_000_000L) / outSampleRate.coerceAtLeast(1)
                                enc.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                eosQueued = true
                            } else {
                                drainEncoder(false)
                                eosRetries++
                            }
                        }
                        drainEncoder(true)
                    }
                    if (muxerStarted) {
                        muxer?.stop()
                        muxerStarted = false
                    }
                    if (totalEncodedFrames <= 0L || tempFile.length() <= 128L) {
                        throw IllegalStateException("Exported M4A contains no audio frames")
                    }
                }
            }
            onProgress(0.96f)

            muxer?.release()
            muxer = null
            encoder?.stop()
            encoder?.release()
            encoder = null
            dec.stop()
            dec.release()
            decoder = null
            extractor.release()

            when (config.format) {
                ExportFormat.M4A_AAC -> AudioMetadataInjector.writeM4aMetadata(tempFile, sourceMeta)
                ExportFormat.WAV_PCM -> AudioMetadataInjector.appendWavInfoChunk(tempFile, sourceMeta)
                ExportFormat.FLAC_LOSSLESS -> Unit // Vorbis comments and cover art already embedded in FLAC header
            }
            onProgress(0.98f)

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

            val result = publishExportedFile(tempFile, fileName, config.format, sourceMeta)
            onProgress(1f)
            result
        } finally {
            try { flacEncoder?.closeQuietly() } catch (_: Throwable) {}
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

    private fun readSourceMetadata(srcUri: Uri, track: AudioTrackItem): ExportSourceMetadata {
        val retriever = MediaMetadataRetriever()
        var title = track.title
        var artist = track.artist.takeIf { it.isNotBlank() && it != "<unknown artist>" }
        var album = track.album.takeIf { it.isNotBlank() && it != "Unknown Album" }
        var albumArtist: String? = null
        var genre: String? = null
        var year: String? = null
        var artwork: ByteArray? = null

        try {
            if (srcUri.scheme == "file" && srcUri.path != null) {
                retriever.setDataSource(srcUri.path)
            } else {
                retriever.setDataSource(context, srcUri)
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }?.let { album = it }
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?.takeIf { it.isNotBlank() }
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                ?.takeIf { it.isNotBlank() }
            year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?.takeIf { it.isNotBlank() }
            artwork = retriever.embeddedPicture?.takeIf { it.isNotEmpty() && it.size <= 8 * 1024 * 1024 }
        } catch (_: Throwable) {
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }

        return ExportSourceMetadata(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            genre = genre,
            year = year,
            artworkBytes = artwork
        )
    }

    private fun publishExportedFile(
        tempFile: File,
        fileName: String,
        format: ExportFormat,
        meta: ExportSourceMetadata
    ): ExportResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, format.mimeType)
                put(MediaStore.Audio.Media.TITLE, meta.title.ifBlank { fileName.substringBeforeLast('.') })
                meta.artist?.let { put(MediaStore.Audio.Media.ARTIST, it) }
                meta.album?.let { put(MediaStore.Audio.Media.ALBUM, it) }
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

    private fun buildExportSincTable(): FloatArray {
        val halfTaps = EXPORT_SINC_TAPS / 2
        val table = FloatArray((EXPORT_SINC_PHASES + 1) * EXPORT_SINC_TAPS)
        for (p in 0..EXPORT_SINC_PHASES) {
            val frac = p.toDouble() / EXPORT_SINC_PHASES.toDouble()
            var sum = 0.0
            val base = p * EXPORT_SINC_TAPS
            for (k in 0 until EXPORT_SINC_TAPS) {
                val tapOffset = (k - (halfTaps - 1)).toDouble()
                val x = tapOffset - frac
                val sinc = if (abs(x) < 1e-8) 1.0 else {
                    val px = PI * x
                    sin(px) / px
                }
                val norm = (x + halfTaps) / EXPORT_SINC_TAPS.toDouble()
                val win = if (norm <= 0.0 || norm >= 1.0) {
                    0.0
                } else {
                    0.35875 -
                        0.48829 * cos(2.0 * PI * norm) +
                        0.14128 * cos(4.0 * PI * norm) -
                        0.01168 * cos(6.0 * PI * norm)
                }
                val coeff = sinc * win
                table[base + k] = coeff.toFloat()
                sum += coeff
            }
            if (abs(sum) > 1e-9) {
                val inv = (1.0 / sum).toFloat()
                for (k in 0 until EXPORT_SINC_TAPS) {
                    table[base + k] *= inv
                }
            }
        }
        return table
    }

    companion object {
        private const val EXPORT_SINC_TAPS = 12
        private const val EXPORT_SINC_PHASES = 128
        private const val EXPORT_SINC_LEAD = 5
        private const val EXPORT_SINC_PAD = 7
        private val SUPPORTED_AAC_RATES = intArrayOf(
            8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000
        )
    }
}
