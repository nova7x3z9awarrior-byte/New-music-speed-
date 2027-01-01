package com.example

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.example.music.audio.EmbeddedTrackBitmapLoader
import com.example.music.audio.FreeverbAudioProcessor
import com.example.music.audio.ReverbPreset
import com.example.music.data.PlaylistItem
import com.example.music.ui.isDuplicatePlaylistName
import com.example.music.ui.screens.formatAudioMimeLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReverbAndLogicTest {

    private fun drainSamples(processor: AudioProcessor): List<Short> {
        val result = ArrayList<Short>()
        while (true) {
            val out = processor.output
            if (!out.hasRemaining()) break
            while (out.remaining() >= 2) {
                result.add(out.getShort())
            }
        }
        return result
    }

    private fun runImpulseTail(
        preset: ReverbPreset,
        channels: Int,
        sampleRate: Int = 44100,
        silenceFrames: Int = 44100
    ): List<Short> {
        val proc = FreeverbAudioProcessor()
        proc.configure(AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT))
        proc.flush()
        proc.setReverb(enabled = true, preset = preset)
        proc.snapTargetsImmediate()

        val totalFrames = 1024 + silenceFrames
        val input = ByteBuffer.allocateDirect(totalFrames * channels * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until totalFrames) {
            val sample: Short = if (i < 512) {
                (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / sampleRate) * 22000.0).toInt().toShort()
            } else 0
            repeat(channels) { input.putShort(sample) }
        }
        input.flip()

        val collected = ArrayList<Short>(totalFrames * channels)
        val chunkBytes = 2048 * channels * 2
        while (input.hasRemaining()) {
            val take = minOf(input.remaining(), chunkBytes)
            val slice = input.slice().order(ByteOrder.nativeOrder())
            slice.limit(take)
            input.position(input.position() + take)
            proc.queueInput(slice)
            collected.addAll(drainSamples(proc))
        }
        proc.queueEndOfStream()
        collected.addAll(drainSamples(proc))
        return collected
    }

    private fun rms(samples: List<Short>, startIdx: Int, endIdx: Int): Double {
        val from = startIdx.coerceIn(0, samples.size)
        val to = endIdx.coerceIn(from, samples.size)
        if (to == from) return 0.0
        var sumSq = 0.0
        for (i in from until to) {
            val v = samples[i] / 32768.0
            sumSq += v * v
        }
        return sqrt(sumSq / (to - from))
    }

    @Test
    fun reverbImpulseResponse_isAudibleStableAndScalesWithPresetSize() {
        val sr = 44100
        val room = runImpulseTail(ReverbPreset.ROOM, channels = 2, sampleRate = sr)
        val hall = runImpulseTail(ReverbPreset.HALL, channels = 2, sampleRate = sr)
        val cathedral = runImpulseTail(ReverbPreset.CATHEDRAL, channels = 2, sampleRate = sr)

        // Room early-mid tail (0.06s .. 0.35s in stereo)
        val roomEarlyRms = rms(room, (sr * 0.06).toInt() * 2, (sr * 0.35).toInt() * 2)

        // Late tail region (0.25s .. 0.75s in stereo)
        val tailStart = (sr * 0.25).toInt() * 2
        val tailEnd = (sr * 0.75).toInt() * 2
        val roomTailRms = rms(room, tailStart, tailEnd)
        val hallTailRms = rms(hall, tailStart, tailEnd)
        val cathedralTailRms = rms(cathedral, tailStart, tailEnd)

        assertTrue("Room early tail should be audible, got $roomEarlyRms", roomEarlyRms > 0.005)
        assertTrue("Hall tail ($hallTailRms) should exceed Room tail ($roomTailRms)", hallTailRms > roomTailRms)
        assertTrue("Cathedral tail ($cathedralTailRms) should exceed Room tail ($roomTailRms)", cathedralTailRms > roomTailRms)

        // No sustained hard rail clipping
        val clipped = cathedral.count { abs(it.toInt()) >= 32766 }
        assertTrue("Cathedral impulse should not clip heavily ($clipped)", clipped < 32)
    }

    @Test
    fun reverbMonoImpulse_producesAudibleStableOutput() {
        val sr = 44100
        val monoHall = runImpulseTail(ReverbPreset.HALL, channels = 1, sampleRate = sr, silenceFrames = sr / 2)
        val tailRms = rms(monoHall, (sr * 0.10).toInt(), (sr * 0.45).toInt())
        assertTrue("Mono hall tail should be audible, got $tailRms", tailRms > 0.0008)
    }

    @Test
    fun reverbBypass_isBitExactIdentity() {
        val proc = FreeverbAudioProcessor()
        proc.configure(AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT))
        proc.flush()
        proc.setReverb(enabled = false, preset = ReverbPreset.CATHEDRAL)
        proc.snapTargetsImmediate()

        val frames = 1024
        val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        val expected = ArrayList<Short>(frames * 2)
        for (i in 0 until frames * 2) {
            val v = ((i * 73) % 10000 - 5000).toShort()
            buf.putShort(v)
            expected.add(v)
        }
        buf.flip()
        proc.queueInput(buf)
        val out = drainSamples(proc)
        assertEquals(expected, out)
    }

    @Test
    fun duplicatePlaylistNameCheck_isTrimmedCaseInsensitiveAndSupportsExcludeId() {
        val playlists = listOf(
            PlaylistItem(id = PlaylistItem.FAVORITES_ID, name = PlaylistItem.FAVORITES_NAME, trackIds = emptyList()),
            PlaylistItem(id = "p1", name = "Workout Mix", trackIds = emptyList())
        )
        assertTrue(isDuplicatePlaylistName(playlists, "workout mix"))
        assertTrue(isDuplicatePlaylistName(playlists, "  WORKOUT MIX  "))
        assertFalse(isDuplicatePlaylistName(playlists, "Workout Mix", excludeId = "p1"))
        assertFalse(isDuplicatePlaylistName(playlists, "Road Trip"))
        assertFalse(isDuplicatePlaylistName(playlists, "   "))
    }

    @Test
    fun formatAudioMimeLabel_mapsCommonAudioFormats() {
        assertEquals("MP3", formatAudioMimeLabel("audio/mpeg"))
        assertEquals("M4A", formatAudioMimeLabel("audio/mp4"))
        assertEquals("M4A", formatAudioMimeLabel("audio/x-m4a"))
        assertEquals("WAV", formatAudioMimeLabel("audio/x-wav"))
        assertEquals("FLAC", formatAudioMimeLabel("audio/flac"))
        assertEquals("OGG", formatAudioMimeLabel("audio/ogg"))
        assertEquals("AAC", formatAudioMimeLabel("audio/aac"))
        assertEquals("OPUS", formatAudioMimeLabel("audio/opus"))
    }

    @Test
    fun sentinelArtworkUri_roundTripsAndIdentifiesProperly() {
        val raw = "content://media/external/audio/media/42"
        val sentinel = EmbeddedTrackBitmapLoader.buildSentinelArtworkUri(raw)
        assertTrue(EmbeddedTrackBitmapLoader.isSentinelUri(sentinel))
        val unwrapped = EmbeddedTrackBitmapLoader.unwrapArtworkUri(sentinel)
        assertNotNull(unwrapped)
        assertEquals(raw, unwrapped.toString())

        val placeholder = EmbeddedTrackBitmapLoader.createMusicNotePlaceholderBitmap(128)
        assertEquals(128, placeholder.width)
        assertEquals(128, placeholder.height)
    }
}
