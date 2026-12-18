package com.example.audio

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
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.data.AudioTrackItem
import com.example.data.ExportFormat
import com.example.data.ExportNormalizationMode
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
    val reverbDryMix: Float = reverbPreset.dryMix,
    val reverbRoomSize: Float = reverbPreset.roomSize,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val preserveFormants: Boolean = true,
    val formantShiftSemitones: Float = 0f,
    val qualityMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END,
    val normalizePeak: Boolean = false,
    val normalizationMode: ExportNormalizationMode = if (normalizePeak) {
        ExportNormalizationMode.TRUE_PEAK_MINUS_1
    } else {
        ExportNormalizationMode.OFF
    }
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
        var flacEncoder: FlacEncoder? = null
        var muxerStarted = false
        var muxerTrackIndex = -1

        val effectiveNormMode = when {
            config.normalizationMode != ExportNormalizationMode.OFF -> config.normalizationMode
            config.normalizePeak -> ExportNormalizationMode.TRUE_PEAK_MINUS_1
            else -> ExportNormalizationMode.OFF
        }
        val needsTwoPassNorm = effectiveNormMode != ExportNormalizationMode.OFF

        val tempFile = File.createTempFile("export_tmp_", ".${config.format.extension}", context.cacheDir)
        val normFloatFile = if (needsTwoPassNorm) {
            File.createTempFile("export_norm_", ".f32", context.cacheDir)
        } else null
        var normFloatOut: FileOutputStream? = null
        val srcUri = Uri.parse(config.track.uri)
        val sourceMeta = readSourceMetadata(srcUri, config.track)
        var timePitchRef: NaturalTimePitchAudioProcessor? = null
        var equalizerRef: EqualizerAudioProcessor? = null
        var reverbRef: FreeverbAudioProcessor? = null
        var limiterRef: MasteringLimiterAudioProcessor? = null
        try {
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
                setFormantShiftSemitones(config.formantShiftSemitones)
                setTempo(config.tempoPercent / 100f)
                setPitchSemitones(config.pitchSemitones)
            }
            timePitchRef = timePitch
            val equalizer = EqualizerAudioProcessor().apply {
                setSettings(config.equalizer)
            }
            equalizerRef = equalizer
            val reverb = FreeverbAudioProcessor().apply {
                setReverb(
                    enabled = config.reverbEnabled,
                    preset = config.reverbPreset,
                    wetMix = config.reverbWetMix,
                    dryMix = config.reverbDryMix,
                    roomSize = config.reverbRoomSize
                )
            }
            reverbRef = reverb
            val limiter = MasteringLimiterAudioProcessor(
                outputFloat = true,
                ceilingLinear = if (needsTwoPassNorm) {
                    MasteringLimiterAudioProcessor.NORM_CEILING_LINEAR
                } else {
                    MasteringLimiterAudioProcessor.DEFAULT_CEILING_LINEAR
                }
            )
            limiterRef = limiter

            var dspConfigured = false
            var outChannelCount = 2
            var outSampleRate = 44100
            var srcIsFloat = false
            var downmixScratch = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
            var floatToPcm16Scratch = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
            var pcm24Scratch = ByteArray(0)
            var totalWavPcmBytes = 0L
            var totalEncodedFrames = 0L
            var bytesPerFrame = 4
            var wav16ByteScratch = ByteArray(0)
            var ditherSeed = 0x51A7_9B3D
            var globalTruePeak = 0f
            var normHist0 = FloatArray(2)
            var normHist1 = FloatArray(2)
            var normHist2 = FloatArray(2)
            var normByteScratch = ByteArray(0)
            var flacFloatScratch = FloatArray(0)
            var totalFlacFrames = 0L
            var lufsMeter: LufsMeter? = null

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
                val fb = if (srcIsFloat) pcm.asFloatBuffer() else null
                val sb = if (!srcIsFloat) pcm.asShortBuffer() else null
                val frameIn = FloatArray(ch)
                for (f in 0 until frames) {
                    if (fb != null) {
                        for (cIdx in 0 until ch) frameIn[cIdx] = fb.get()
                    } else {
                        for (cIdx in 0 until ch) frameIn[cIdx] = sb!!.get().toFloat()
                    }
                    val (left, right) = downmixFrameToStereo(frameIn, ch)
                    if (srcIsFloat) {
                        downmixScratch.putFloat(left.coerceIn(-1f, 1f))
                        downmixScratch.putFloat(right.coerceIn(-1f, 1f))
                    } else {
                        downmixScratch.putShort(left.roundToInt().coerceIn(-32768, 32767).toShort())
                        downmixScratch.putShort(right.roundToInt().coerceIn(-32768, 32767).toShort())
                    }
                }
                pcm.position(pcm.position() + frames * inFrameBytes)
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
                val sampleBytes = if (srcIsFloat) 4 else 2

                outChannelCount = if (srcChannelCount > 2) 2 else srcChannelCount.coerceIn(1, 2)
                outSampleRate = if (config.format.isWav || config.format.isFlac) {
                    srcSampleRate.coerceIn(8000, 192000)
                } else {
                    pickAacSupportedRate(srcSampleRate)
                }
                // AAC encoder always receives 16-bit PCM; WAV writes 16-bit or 24-bit PCM; FLAC writes 24-bit.
                bytesPerFrame = outChannelCount * 2

                val audioFmt = AudioProcessor.AudioFormat(srcSampleRate, outChannelCount, cEncoding)
                val floatFmt = AudioProcessor.AudioFormat(srcSampleRate, outChannelCount, C.ENCODING_PCM_FLOAT)
                timePitch.configure(audioFmt)
                timePitch.flush()
                timePitch.setQualityMode(config.qualityMode)
                timePitch.setPreserveFormants(config.preserveFormants)
                timePitch.setFormantShiftSemitones(config.formantShiftSemitones)
                timePitch.setTempo(config.tempoPercent / 100f)
                timePitch.setPitchSemitones(config.pitchSemitones)
                timePitch.snapTargetsImmediate()

                equalizer.configure(floatFmt)
                equalizer.flush()
                equalizer.setSettings(config.equalizer)
                equalizer.snapTargetsImmediate()

                reverb.configure(floatFmt)
                reverb.flush()
                reverb.setReverb(
                    enabled = config.reverbEnabled,
                    preset = config.reverbPreset,
                    wetMix = config.reverbWetMix,
                    dryMix = config.reverbDryMix,
                    roomSize = config.reverbRoomSize
                )
                reverb.snapTargetsImmediate()

                limiter.setOutputFloat(true)
                limiter.configure(floatFmt)
                limiter.flush()

                normHist0 = FloatArray(outChannelCount)
                normHist1 = FloatArray(outChannelCount)
                normHist2 = FloatArray(outChannelCount)

                if (normFloatFile != null) {
                    normFloatOut = FileOutputStream(normFloatFile)
                    if (effectiveNormMode == ExportNormalizationMode.LUFS_MINUS_14) {
                        lufsMeter = LufsMeter(srcSampleRate, outChannelCount)
                    }
                }

                if (config.format.isWav) {
                    val fos = FileOutputStream(tempFile)
                    fos.write(ByteArray(44))
                    wavOut = fos
                } else if (config.format.isFlac) {
                    val artMime = detectArtworkMime(sourceMeta.artworkBytes)
                    flacEncoder = FlacEncoder(
                        outputFile = tempFile,
                        sampleRate = outSampleRate,
                        channels = outChannelCount,
                        bitsPerSample = config.format.bitsPerSample,
                        title = sourceMeta.title,
                        artist = sourceMeta.artist,
                        album = sourceMeta.album,
                        artworkBytes = sourceMeta.artworkBytes,
                        artworkMime = artMime
                    )
                } else {
                    val configuredRate = outSampleRate
                    val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                    encoder = enc
                    val candidates = listOf(
                        Pair(configuredRate, 320_000),
                        Pair(configuredRate, 256_000),
                        Pair(44100, 192_000)
                    )
                    var configuredOk = false
                    var lastErr: Throwable? = null
                    for ((rate, bitrate) in candidates) {
                        val encFormat = MediaFormat.createAudioFormat(
                            MediaFormat.MIMETYPE_AUDIO_AAC,
                            rate,
                            outChannelCount
                        ).apply {
                            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                        }
                        try {
                            enc.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                            outSampleRate = rate
                            configuredOk = true
                            break
                        } catch (t: Throwable) {
                            lastErr = t
                            try { enc.reset() } catch (_: Throwable) {}
                        }
                    }
                    if (!configuredOk) {
                        throw IllegalStateException("Failed to configure AAC encoder", lastErr)
                    }
                    enc.start()
                    muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                }
                dspConfigured = true
            }

            fun convertFloatPcmTo16Bit(pcm: ByteBuffer): ByteBuffer {
                val totalSamples = pcm.remaining() / 4
                if (totalSamples <= 0) {
                    floatToPcm16Scratch.clear().flip()
                    return floatToPcm16Scratch
                }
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

            fun writeFloatPcmToWav24(pcm: ByteBuffer, fos: FileOutputStream): Long {
                val totalSamples = pcm.remaining() / 4
                if (totalSamples <= 0) return 0L
                val outBytes = totalSamples * 3
                if (pcm24Scratch.size < outBytes) {
                    pcm24Scratch = ByteArray(max(outBytes, pcm24Scratch.size * 2 + 4096))
                }
                val fb = pcm.asFloatBuffer()
                var seed = ditherSeed
                var o = 0
                for (i in 0 until totalSamples) {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val u1 = (seed and 0xFFFF) * (1f / 65536f)
                    val u2 = ((seed ushr 16) and 0xFFFF) * (1f / 65536f)
                    val tpdf = u1 - u2
                    val sample = fb.get(i).coerceIn(-1f, 1f)
                    val q = (sample * 8_388_607f + tpdf).roundToInt().coerceIn(-8_388_608, 8_388_607)
                    pcm24Scratch[o] = (q and 0xFF).toByte()
                    pcm24Scratch[o + 1] = ((q ushr 8) and 0xFF).toByte()
                    pcm24Scratch[o + 2] = ((q ushr 16) and 0xFF).toByte()
                    o += 3
                }
                ditherSeed = seed
                pcm.position(pcm.position() + totalSamples * 4)
                fos.write(pcm24Scratch, 0, outBytes)
                return outBytes.toLong()
            }

            // Stateful 24-tap Kaiser-windowed Sinc resampler (+ 2nd-order AA LP when downsampling)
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
                if (config.format.isWav || config.format.isFlac || outSampleRate == srcSampleRate) {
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

            fun emitFinalFloatBuffer(floatBuf: ByteBuffer) {
                if (!floatBuf.hasRemaining()) return
                if (config.format.isFlac) {
                    val encFlac = flacEncoder ?: return
                    val totalSamples = floatBuf.remaining() / 4
                    val frames = totalSamples / outChannelCount
                    if (frames <= 0) return
                    if (flacFloatScratch.size < totalSamples) {
                        flacFloatScratch = FloatArray(max(totalSamples, flacFloatScratch.size * 2 + 4096))
                    }
                    floatBuf.asFloatBuffer().get(flacFloatScratch, 0, totalSamples)
                    floatBuf.position(floatBuf.position() + totalSamples * 4)
                    encFlac.writeFloatFrames(flacFloatScratch, frames)
                    totalFlacFrames += frames.toLong()
                } else if (config.format == ExportFormat.WAV_PCM_24) {
                    val fos = wavOut ?: return
                    totalWavPcmBytes += writeFloatPcmToWav24(floatBuf, fos)
                } else if (config.format == ExportFormat.WAV_PCM) {
                    val pcm16 = convertFloatPcmTo16Bit(floatBuf)
                    if (!pcm16.hasRemaining()) return
                    val fos = wavOut ?: return
                    val len = pcm16.remaining()
                    if (wav16ByteScratch.size < len) {
                        wav16ByteScratch = ByteArray(max(len, wav16ByteScratch.size * 2 + 4096))
                    }
                    pcm16.get(wav16ByteScratch, 0, len)
                    fos.write(wav16ByteScratch, 0, len)
                    totalWavPcmBytes += len
                } else {
                    val pcm16 = convertFloatPcmTo16Bit(floatBuf)
                    if (pcm16.hasRemaining()) feedEncoderChunk(pcm16)
                }
            }

            fun flushLimiterOutput() {
                while (true) {
                    val limOut = limiter.output
                    if (!limOut.hasRemaining()) break
                    if (needsTwoPassNorm && normFloatOut != null) {
                        val byteCount = limOut.remaining()
                        val sampleCount = byteCount / 4
                        val chCount = outChannelCount
                        val frames = sampleCount / chCount
                        val fb = limOut.asFloatBuffer()
                        val meter = lufsMeter
                        if (meter != null) {
                            if (flacFloatScratch.size < sampleCount) {
                                flacFloatScratch = FloatArray(max(sampleCount, flacFloatScratch.size * 2 + 4096))
                            }
                            fb.get(flacFloatScratch, 0, sampleCount)
                            meter.process(flacFloatScratch, frames)
                        }
                        var idx = 0
                        for (f in 0 until frames) {
                            for (ch in 0 until chCount) {
                                val s = if (meter != null) flacFloatScratch[idx + ch] else fb.get(idx + ch)
                                val tp = KaiserSinc.estimateTruePeak4x(
                                    normHist0[ch], normHist1[ch], normHist2[ch], s
                                )
                                normHist0[ch] = normHist1[ch]
                                normHist1[ch] = normHist2[ch]
                                normHist2[ch] = s
                                if (tp > globalTruePeak) globalTruePeak = tp
                            }
                            idx += chCount
                        }
                        if (normByteScratch.size < byteCount) {
                            normByteScratch = ByteArray(max(byteCount, normByteScratch.size * 2 + 4096))
                        }
                        limOut.get(normByteScratch, 0, byteCount)
                        normFloatOut?.write(normByteScratch, 0, byteCount)
                    } else {
                        emitFinalFloatBuffer(limOut)
                    }
                }
            }

            fun drainReverbToLimiter() {
                while (true) {
                    val revOut = reverb.output
                    if (!revOut.hasRemaining()) break
                    while (revOut.hasRemaining()) {
                        limiter.queueInput(revOut)
                        flushLimiterOutput()
                    }
                }
            }

            fun drainEqToReverb() {
                while (true) {
                    val eqOut = equalizer.output
                    if (!eqOut.hasRemaining()) break
                    while (eqOut.hasRemaining()) {
                        reverb.queueInput(eqOut)
                        drainReverbToLimiter()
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
            var eosWaitRetries = 0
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
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        ensureOutputPipelineConfigured(dec.outputFormat)
                        eosWaitRetries = 0
                    }
                    outIdx >= 0 -> {
                        eosWaitRetries = 0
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
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && extractorDone -> {
                        // Guard against OEM MediaCodec decoders that never emit EOS
                        if (++eosWaitRetries > MAX_EOS_WAIT_RETRIES) {
                            decoderDone = true
                        }
                    }
                }
            }

            if (!dspConfigured) {
                throw IllegalStateException("No audio frames decoded from source file")
            }

            onProgress(0.86f)
            timePitch.queueEndOfStream()
            drainTimePitchToEq()
            equalizer.queueEndOfStream()
            drainEqToReverb()
            reverb.queueEndOfStream()
            drainReverbToLimiter()
            limiter.queueEndOfStream()
            flushLimiterOutput()

            if (needsTwoPassNorm && normFloatFile != null) {
                normFloatOut?.flush()
                normFloatOut?.close()
                normFloatOut = null

                val normGain = if (effectiveNormMode == ExportNormalizationMode.LUFS_MINUS_14) {
                    lufsMeter?.computeNormalizedGain(
                        measuredPeakLinear = globalTruePeak,
                        targetLufs = LufsMeter.DEFAULT_TARGET_LUFS,
                        ceilingDbTp = LufsMeter.DEFAULT_CEILING_DBTP
                    ) ?: 1.0f
                } else {
                    if (globalTruePeak > 1e-4f) {
                        (MasteringLimiterAudioProcessor.NORM_CEILING_LINEAR / globalTruePeak).coerceIn(0.05f, 8.0f)
                    } else {
                        1.0f
                    }
                }
                val fileBytes = normFloatFile.length()
                var bytesReadTotal = 0L
                val chunkBytes = ByteArray(32 * 1024)
                val chunkBuf = ByteBuffer.allocateDirect(32 * 1024).order(ByteOrder.nativeOrder())
                val ceiling = MasteringLimiterAudioProcessor.NORM_CEILING_LINEAR
                java.io.FileInputStream(normFloatFile).use { fis ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = fis.read(chunkBytes)
                        if (read <= 0) break
                        val aligned = (read / 4) * 4
                        if (aligned <= 0) continue
                        chunkBuf.clear()
                        chunkBuf.put(chunkBytes, 0, aligned)
                        chunkBuf.flip()
                        val fb = chunkBuf.asFloatBuffer()
                        val count = aligned / 4
                        for (i in 0 until count) {
                            fb.put(i, (fb.get(i) * normGain).coerceIn(-ceiling, ceiling))
                        }
                        emitFinalFloatBuffer(chunkBuf)
                        bytesReadTotal += aligned.toLong()
                        if (fileBytes > 0L) {
                            val np = 0.87f + 0.08f * (bytesReadTotal.toFloat() / fileBytes.toFloat())
                            onProgress(np.coerceIn(0.87f, 0.95f))
                        }
                    }
                }
            }
            onProgress(0.95f)

            if (config.format.isWav) {
                wavOut?.flush()
                wavOut?.close()
                wavOut = null
                if (totalWavPcmBytes <= 0L) {
                    throw IllegalStateException("Exported WAV contains no audio frames")
                }
                writeWavHeader(
                    file = tempFile,
                    totalAudioBytes = totalWavPcmBytes,
                    sampleRate = srcSampleRate,
                    channels = outChannelCount,
                    bitsPerSample = config.format.bitsPerSample
                )
            } else if (config.format.isFlac) {
                flacEncoder?.finish()
                flacEncoder = null
                if (totalFlacFrames <= 0L || tempFile.length() <= 64L) {
                    throw IllegalStateException("Exported FLAC contains no audio frames")
                }
            } else {
                if (outSampleRate != srcSampleRate && resampHistFrames > 0) {
                    val padBytes = ByteBuffer.allocate(EXPORT_SINC_PAD * bytesPerFrame).order(ByteOrder.nativeOrder())
                    feedEncoderChunk(padBytes)
                }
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
                    muxerStarted = false
                }
                if (totalEncodedFrames <= 0L || tempFile.length() <= 128L) {
                    throw IllegalStateException("Exported M4A contains no audio frames")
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

            if (config.format == ExportFormat.M4A_AAC) {
                AudioMetadataInjector.writeM4aMetadata(tempFile, sourceMeta)
            } else if (config.format.isWav) {
                AudioMetadataInjector.appendWavInfoChunk(tempFile, sourceMeta)
            }
            // FLAC already carries VORBIS_COMMENT + PICTURE metadata blocks natively.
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
            val formantTag = if (kotlin.math.abs(config.formantShiftSemitones) >= 0.05f) {
                val sign = if (config.formantShiftSemitones >= 0f) "+" else ""
                "_f${sign}${String.format(java.util.Locale.US, "%.1f", config.formantShiftSemitones)}"
            } else ""
            val fileName = "${sanitizedTitle}_${speedTag}_${pitchTag}${formantTag}.${config.format.extension}"

            val result = publishExportedFile(tempFile, fileName, config.format, sourceMeta)
            onProgress(1f)
            result
        } finally {
            try { limiterRef?.reset() } catch (_: Throwable) {}
            try { reverbRef?.reset() } catch (_: Throwable) {}
            try { equalizerRef?.reset() } catch (_: Throwable) {}
            try { timePitchRef?.reset() } catch (_: Throwable) {}
            try { flacEncoder?.close() } catch (_: Throwable) {}
            try { normFloatOut?.close() } catch (_: Throwable) {}
            try { normFloatFile?.delete() } catch (_: Throwable) {}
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

    private fun downmixFrameToStereo(s: FloatArray, ch: Int): Pair<Float, Float> {
        return when (ch) {
            3 -> (s[0] * 0.707f + s[2] * 0.5f) to (s[1] * 0.707f + s[2] * 0.5f)
            4 -> (s[0] * 0.58f + s[2] * 0.41f) to (s[1] * 0.58f + s[3] * 0.41f)
            5 -> (s[0] * 0.52f + s[2] * 0.368f + s[3] * 0.368f) to
                (s[1] * 0.52f + s[2] * 0.368f + s[4] * 0.368f)
            6 -> {
                val centerLfe = s[2] * 0.354f + s[3] * 0.14f
                (s[0] * 0.50f + centerLfe + s[4] * 0.354f) to
                    (s[1] * 0.50f + centerLfe + s[5] * 0.354f)
            }
            7 -> {
                val shared = s[2] * 0.34f + s[3] * 0.12f + s[4] * 0.24f
                (s[0] * 0.48f + shared + s[5] * 0.34f) to
                    (s[1] * 0.48f + shared + s[6] * 0.34f)
            }
            8 -> {
                val shared = s[2] * 0.325f + s[3] * 0.11f
                (s[0] * 0.46f + shared + (s[4] + s[6]) * 0.325f) to
                    (s[1] * 0.46f + shared + (s[5] + s[7]) * 0.325f)
            }
            else -> {
                var sideL = 0f
                var sideR = 0f
                for (cIdx in 2 until ch) {
                    if (cIdx % 2 == 0) sideL += s[cIdx] else sideR += s[cIdx]
                }
                val scale = 0.5f / (ch / 2).coerceAtLeast(1)
                (s[0] * 0.5f + sideL * scale) to (s[1] * 0.5f + sideR * scale)
            }
        }
    }

    private fun readBytesCapped(input: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return if (out.size() > 0) out.toByteArray() else null
    }

    private fun detectArtworkMime(bytes: ByteArray?): String? {
        if (bytes == null || bytes.size < 4) return null
        val isPng = (bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1].toInt() == 0x50 &&
            bytes[2].toInt() == 0x4E &&
            bytes[3].toInt() == 0x47
        return if (isPng) "image/png" else "image/jpeg"
    }

    private fun buildExportSincTable(): FloatArray {
        return KaiserSinc.buildTable(
            taps = EXPORT_SINC_TAPS,
            phases = EXPORT_SINC_PHASES,
            beta = KaiserSinc.DEFAULT_BETA,
            cutoffRatio = 0.96
        )
    }

    private fun writeWavHeader(
        file: File,
        totalAudioBytes: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val blockAlign = channels * (bitsPerSample / 8)
        val byteRate = sampleRate * blockAlign
        val totalDataLen = totalAudioBytes + 36L
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(totalDataLen.toInt())
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1.toShort()) // PCM
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(blockAlign.toShort())
        header.putShort(bitsPerSample.toShort())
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
            artwork = retriever.embeddedPicture?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }

        if (artwork == null && !track.albumArtUri.isNullOrBlank()) {
            try {
                artwork = context.contentResolver.openInputStream(Uri.parse(track.albumArtUri))
                    ?.use { readBytesCapped(it, MAX_FALLBACK_ARTWORK_BYTES) }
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

    companion object {
        private const val EXPORT_SINC_TAPS = KaiserSinc.DEFAULT_TAPS
        private const val EXPORT_SINC_PHASES = KaiserSinc.DEFAULT_PHASES
        private const val EXPORT_SINC_LEAD = EXPORT_SINC_TAPS / 2 - 1 // 11
        private const val EXPORT_SINC_PAD = EXPORT_SINC_TAPS / 2 + 1  // 13
        private const val MAX_FALLBACK_ARTWORK_BYTES = 12 * 1024 * 1024
        private const val MAX_EOS_WAIT_RETRIES = 300 // ~3s stall timeout at 10ms dequeue
        private val SUPPORTED_AAC_RATES = intArrayOf(
            8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000
        )
    }
}
