package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioMetadataInjector
import com.example.audio.ExportSourceMetadata
import com.example.audio.QuickEffectPreset
import com.example.data.AppSettingsRepository
import com.example.data.RepeatModeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ln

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
}
