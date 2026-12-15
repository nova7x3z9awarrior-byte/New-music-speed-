package com.example.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AudioRecorderHelper(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var activeFile: File? = null

    fun startRecording(): File {
        stopRecordingInternal(discard = true)
        val dir = File(context.filesDir, "Recordings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "REC_$stamp.m4a")
        activeFile = file

        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        rec.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioChannels(1)
            setAudioSamplingRate(44100)
            setAudioEncodingBitRate(192000)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = rec
        return file
    }

    fun getAmplitudeNormalized(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 32767f).coerceIn(0f, 1f)
        } catch (_: Throwable) {
            0f
        }
    }

    fun stopAndSave(): File? {
        return stopRecordingInternal(discard = false)
    }

    fun cancelAndDiscard() {
        stopRecordingInternal(discard = true)
    }

    private fun stopRecordingInternal(discard: Boolean): File? {
        val file = activeFile
        val rec = recorder
        recorder = null
        activeFile = null

        if (rec != null) {
            try {
                rec.stop()
            } catch (_: Throwable) {
            }
            try {
                rec.release()
            } catch (_: Throwable) {
            }
        }

        if (discard && file != null && file.exists()) {
            file.delete()
            return null
        }
        return if (file != null && file.exists() && file.length() > 0L) file else null
    }
}
