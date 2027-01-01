package com.example

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.test.core.app.ApplicationProvider
import com.example.music.audio.AudioMetadataInjector
import com.example.music.audio.EmbeddedTrackBitmapLoader
import com.example.music.audio.ExportSourceMetadata
import com.example.music.audio.FlacEncoder
import com.example.music.audio.QuickEffectPreset
import com.example.music.data.AppSettingsRepository
import com.example.music.data.AudioTrackItem
import com.example.music.data.ExportFormat
import com.example.music.data.RepeatModeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BugFixAndSessionTest {

    @Test
    fun `wav metadata injector appends LIST INFO chunk and updates RIFF header size`() {
        val tmpWav = File.createTempFile("test_export_", ".wav")
        try {
            // Minimal 44-byte WAV + 4 bytes of silence (48 bytes total)
            val header = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(40)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16)
            header.putShort(1)
            header.putShort(2)
            header.putInt(44100)
            header.putInt(176400)
            header.putShort(4)
            header.putShort(16)
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(4)
            header.putInt(0)
            tmpWav.writeBytes(header.array())

            val ok = AudioMetadataInjector.appendWavInfoChunk(
                tmpWav,
                ExportSourceMetadata(
                    title = "Midnight Echo",
                    artist = "Studio Artist",
                    album = "Night Tape"
                )
            )
            assertTrue(ok)

            val outBytes = tmpWav.readBytes()
            val riffSize = ByteBuffer.wrap(outBytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            assertEquals(outBytes.size - 8, riffSize)
            val ascii = String(outBytes, Charsets.ISO_8859_1)
            assertTrue(ascii.contains("LIST"))
            assertTrue(ascii.contains("INFO"))
            assertTrue(ascii.contains("INAM"))
            assertTrue(ascii.contains("Midnight Echo"))
            assertTrue(ascii.contains("Studio Artist"))
            assertTrue(ascii.contains("Night Tape"))
        } finally {
            tmpWav.delete()
        }
    }

    @Test
    fun `m4a metadata injector embeds artwork and shifts stco offsets when moov precedes mdat`() {
        val tmpMp4 = File.createTempFile("test_export_", ".m4a")
        try {
            fun box(type: String, payload: ByteArray): ByteArray {
                val bb = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
                bb.putInt(8 + payload.size)
                bb.put(type.toByteArray(Charsets.US_ASCII))
                bb.put(payload)
                return bb.array()
            }

            val ftyp = box("ftyp", ByteArray(8))
            // stco with 1 entry pointing right after initial ftyp + moov header
            val stcoPayload = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(0) // version + flags
                putInt(1) // entry count
                putInt(100) // placeholder mdat sample offset
            }.array()
            val stco = box("stco", stcoPayload)
            val stbl = box("stbl", stco)
            val minf = box("minf", stbl)
            val mdia = box("mdia", minf)
            val trak = box("trak", mdia)
            val moov = box("moov", trak)
            val mdat = box("mdat", ByteArray(32))

            val initial = ByteArrayOutputStream().apply {
                write(ftyp)
                write(moov)
                write(mdat)
            }.toByteArray()
            tmpMp4.writeBytes(initial)

            val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
            val ok = AudioMetadataInjector.writeM4aMetadata(
                tmpMp4,
                ExportSourceMetadata(
                    title = "Slowed Song",
                    artist = "Artist A",
                    album = "Album B",
                    artworkBytes = fakeJpeg
                )
            )
            assertTrue(ok)

            val outBytes = tmpMp4.readBytes()
            val addedDelta = outBytes.size - initial.size
            assertTrue(addedDelta > 0)

            val ascii = String(outBytes, Charsets.ISO_8859_1)
            assertTrue(ascii.contains("udta"))
            assertTrue(ascii.contains("ilst"))
            assertTrue(ascii.contains("covr"))
            assertTrue(ascii.contains("Slowed Song"))

            val stcoPos = ascii.indexOf("stco")
            assertTrue(stcoPos >= 4)
            val shiftedOffset = ByteBuffer.wrap(outBytes, stcoPos + 12, 4).order(ByteOrder.BIG_ENDIAN).int
            assertEquals(100 + addedDelta, shiftedOffset)
        } finally {
            tmpMp4.delete()
        }
    }

    @Test
    fun `playback session persists and restores last track queue and position`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AppSettingsRepository(context)
        repo.savePlaybackSession(
            trackId = "ms_9876",
            trackUri = "content://media/external/audio/media/9876",
            positionMs = 42_500L,
            queueIds = listOf("ms_100", "ms_9876", "ms_200"),
            isCustomQueue = true,
            repeatMode = RepeatModeState.ONE,
            shuffleEnabled = true
        )

        val prefs = repo.preferencesFlow.first()
        assertEquals("ms_9876", prefs.lastTrackId)
        assertEquals("content://media/external/audio/media/9876", prefs.lastTrackUri)
        assertEquals(42_500L, prefs.lastPositionMs)
        assertEquals(listOf("ms_100", "ms_9876", "ms_200"), prefs.lastQueueIds)
        assertTrue(prefs.lastCustomQueue)
        assertEquals(RepeatModeState.ONE, prefs.lastRepeatMode)
        assertTrue(prefs.lastShuffleEnabled)
    }

    @Test
    fun `unlinked quick presets are detected accurately for linkTempoAndPitch sync`() {
        fun isLinked(p: QuickEffectPreset): Boolean {
            val expectedPitch = (12.0 * ln((p.tempoPercent / 100.0).coerceIn(0.25, 2.0)) / ln(2.0)).toFloat()
            return abs(p.pitchSemitones - expectedPitch) < 0.08f
        }
        assertTrue(isLinked(QuickEffectPreset.DEFAULT))
        assertFalse(isLinked(QuickEffectPreset.SLOWED_REVERB))
        assertFalse(isLinked(QuickEffectPreset.VOCAL_PRACTICE))
        assertFalse(isLinked(QuickEffectPreset.DEEP_CHILL))
    }

    @Test
    fun `flac encoder produces valid RFC 9639 header streaminfo md5 and metadata blocks`() {
        val tmpFlac = File.createTempFile("test_export_", ".flac")
        try {
            val sampleRate = 44100
            val channels = 2
            val totalFrames = 5000 // > 4096 block size so it tests full + partial trailing block
            val pcmBytes = ByteArray(totalFrames * channels * 2)
            val pcmBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until totalFrames) {
                val l = (sin(2.0 * PI * 440.0 * i / sampleRate) * 0.6 * 32767.0).toInt().toShort()
                val r = (sin(2.0 * PI * 554.37 * i / sampleRate) * 0.5 * 32767.0).toInt().toShort()
                pcmBuf.putShort(l)
                pcmBuf.putShort(r)
            }
            val expectedMd5 = MessageDigest.getInstance("MD5").digest(pcmBytes)
            val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)

            val encoder = FlacEncoder(
                outputFile = tmpFlac,
                sampleRate = sampleRate,
                channels = channels,
                meta = ExportSourceMetadata(
                    title = "FLAC Lossless Track",
                    artist = "Studio Engine",
                    album = "Lossless Mix",
                    artworkBytes = fakeJpeg
                )
            )
            val feedBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
            encoder.writePcm16(feedBuf)
            val encodedFrames = encoder.finish()

            assertEquals(totalFrames.toLong(), encodedFrames)
            assertEquals("flac", ExportFormat.FLAC_LOSSLESS.extension)
            assertEquals("audio/flac", ExportFormat.FLAC_LOSSLESS.mimeType)

            val bytes = tmpFlac.readBytes()
            assertEquals("fLaC", String(bytes, 0, 4, Charsets.US_ASCII))

            // STREAMINFO block starts at offset 4 (4-byte header + 34-byte payload)
            assertEquals(0x00, bytes[4].toInt() and 0x7F) // block type 0
            val streamInfoLen = ((bytes[5].toInt() and 0xFF) shl 16) or
                ((bytes[6].toInt() and 0xFF) shl 8) or
                (bytes[7].toInt() and 0xFF)
            assertEquals(34, streamInfoLen)

            val minFrameSize = ((bytes[12].toInt() and 0xFF) shl 16) or
                ((bytes[13].toInt() and 0xFF) shl 8) or
                (bytes[14].toInt() and 0xFF)
            val maxFrameSize = ((bytes[15].toInt() and 0xFF) shl 16) or
                ((bytes[16].toInt() and 0xFF) shl 8) or
                (bytes[17].toInt() and 0xFF)
            assertTrue(minFrameSize > 0)
            assertTrue(maxFrameSize >= minFrameSize)

            // Total samples is lower 36 bits spanning bytes 21..25 (offset 8 + 13..17)
            val sampleCount = ((bytes[21].toLong() and 0x0FL) shl 32) or
                ((bytes[22].toLong() and 0xFFL) shl 24) or
                ((bytes[23].toLong() and 0xFFL) shl 16) or
                ((bytes[24].toLong() and 0xFFL) shl 8) or
                (bytes[25].toLong() and 0xFFL)
            assertEquals(totalFrames.toLong(), sampleCount)

            val actualMd5 = bytes.copyOfRange(26, 42)
            assertArrayEquals(expectedMd5, actualMd5)

            // Verify VORBIS_COMMENT and PICTURE metadata blocks exist before audio frames
            val ascii = String(bytes, Charsets.ISO_8859_1)
            assertTrue(ascii.contains("TITLE=FLAC Lossless Track"))
            assertTrue(ascii.contains("ARTIST=Studio Engine"))
            assertTrue(ascii.contains("ALBUM=Lossless Mix"))
            assertTrue(ascii.contains("image/jpeg"))
        } finally {
            tmpFlac.delete()
        }
    }

    @Test
    fun `m4a metadata injector aborts cleanly when stco would overflow 32-bit unsigned range`() {
        val tmpMp4 = File.createTempFile("test_stco_overflow_", ".m4a")
        try {
            fun box(type: String, payload: ByteArray): ByteArray {
                val bb = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
                bb.putInt(8 + payload.size)
                bb.put(type.toByteArray(Charsets.US_ASCII))
                bb.put(payload)
                return bb.array()
            }

            val ftyp = box("ftyp", ByteArray(8))
            val stcoPayload = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(0)
                putInt(1)
                putInt(0xFFFF_FFF0.toInt())
            }.array()
            val moov = box("moov", box("trak", box("mdia", box("minf", box("stbl", box("stco", stcoPayload))))))
            val mdat = box("mdat", ByteArray(16))

            val original = ByteArrayOutputStream().apply {
                write(ftyp)
                write(moov)
                write(mdat)
            }.toByteArray()
            tmpMp4.writeBytes(original)

            val ok = AudioMetadataInjector.writeM4aMetadata(
                tmpMp4,
                ExportSourceMetadata(title = "Should Overflow", artist = "Tester", album = "Guard")
            )
            assertFalse(ok)
            assertArrayEquals(original, tmpMp4.readBytes())
        } finally {
            tmpMp4.delete()
        }
    }

    @Test
    fun `legacy shared albumart URIs are stripped from persisted tracks and blocked by bitmap loader`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AppSettingsRepository.getInstance(context)

        val pollutedTrack = AudioTrackItem(
            id = "track_no_art",
            title = "Clean Song",
            artist = "Unknown",
            album = "Unknown Album",
            folderName = "Music",
            uri = "content://media/external/audio/media/42",
            durationMs = 120_000L,
            isImported = true,
            albumArtUri = "content://media/external/audio/albumart/99"
        )
        repo.saveImportedTracks(listOf(pollutedTrack))

        val loaded = repo.preferencesFlow.first().importedTracks
        val reloaded = loaded.firstOrNull { it.id == "track_no_art" }
        assertTrue(reloaded != null)
        assertNull(reloaded?.albumArtUri)

        val loader = EmbeddedTrackBitmapLoader(context)
        try {
            val sharedMetadata = MediaMetadata.Builder()
                .setArtworkUri(Uri.parse("content://media/external/audio/albumart/99"))
                .build()
            val resultBitmap = loader.loadBitmapFromMetadata(sharedMetadata).get()
            assertTrue(resultBitmap != null && loader.isPlaceholderBitmap(resultBitmap))
        } finally {
            loader.shutdown()
        }
    }
}
