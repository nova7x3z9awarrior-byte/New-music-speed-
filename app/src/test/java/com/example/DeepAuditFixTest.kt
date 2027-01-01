package com.example

import android.content.Context
import android.os.Process
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.example.music.audio.DspQualityMode
import com.example.music.audio.NaturalTimePitchAudioProcessor
import com.example.music.audio.QueueShuffleOrder
import com.example.music.audio.ShuffleHistoryPlayer
import com.example.music.audio.ShuffleHistoryTracker
import com.example.music.audio.isTrustedExternalControllerPackage
import com.example.music.data.AppSettingsRepository
import com.example.music.data.RepeatModeState
import com.example.music.data.isSafeAppManagedFile
import com.example.music.data.sanitizeTrackFileName
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeepAuditFixTest {

    @Test
    fun shuffleHistoryTracker_snapshotAndRestoreSupportsPreviousAfterRestart() {
        val original = ShuffleHistoryTracker()
        original.onMediaItemTransition("t1")
        original.onMediaItemTransition("t3")
        original.onMediaItemTransition("t2")

        val savedHistory = original.snapshot(maxCount = 30)
        assertEquals(listOf("t1", "t3"), savedHistory)

        // Simulate fresh service after app restart
        val restored = ShuffleHistoryTracker()
        restored.restore(savedHistory)

        val queueIds = listOf("t0", "t1", "t2", "t3")
        assertTrue(restored.hasPrevious("t2", queueIds.size) { queueIds[it] })
        val firstPrev = restored.popPreviousIndex("t2", queueIds.size) { queueIds[it] }
        assertNotNull(firstPrev)
        assertEquals("t3", firstPrev?.second)
        assertEquals(3, firstPrev?.first)

        val secondPrev = restored.popPreviousIndex("t3", queueIds.size) { queueIds[it] }
        assertNotNull(secondPrev)
        assertEquals("t1", secondPrev?.second)
        assertEquals(1, secondPrev?.first)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test
    fun shuffleHistoryPlayer_fallsBackToUnderlyingShuffleOrderWhenHistoryEmpty() {
        val items = listOf(
            MediaItem.Builder().setMediaId("a").build(),
            MediaItem.Builder().setMediaId("b").build(),
            MediaItem.Builder().setMediaId("c").build()
        )
        var seekToPrevCalls = 0
        var seekToZeroCalls = 0
        val fakePlayer = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getShuffleModeEnabled" -> true
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args[0] as Int]
                "getCurrentMediaItem" -> items[1]
                "hasPreviousMediaItem" -> true
                "seekToPreviousMediaItem" -> {
                    seekToPrevCalls++
                    null
                }
                "seekTo" -> {
                    if (args?.size == 1 && args[0] == 0L) seekToZeroCalls++
                    null
                }
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    java.lang.Double.TYPE -> 0.0
                    else -> null
                }
            }
        } as Player

        val emptyHistory = ShuffleHistoryTracker()
        val wrapper = ShuffleHistoryPlayer(fakePlayer, emptyHistory)

        assertTrue(wrapper.hasPreviousMediaItem())
        wrapper.seekToPreviousMediaItem()
        assertEquals(1, seekToPrevCalls)
        assertEquals(0, seekToZeroCalls)

        // Verify deterministic QueueShuffleOrder agrees on previous index
        val order = QueueShuffleOrder(intArrayOf(2, 0, 1))
        assertEquals(0, order.getPreviousIndex(1))
        assertEquals(2, order.getPreviousIndex(0))
    }

    @Test
    fun playbackSession_persistsAndRestoresShuffleHistoryIds() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AppSettingsRepository(context)
        repo.savePlaybackSession(
            trackId = "ms_3",
            trackUri = "content://media/external/audio/media/3",
            positionMs = 18_000L,
            queueIds = listOf("ms_1", "ms_2", "ms_3"),
            isCustomQueue = true,
            repeatMode = RepeatModeState.OFF,
            shuffleEnabled = true,
            shuffleOrderIds = listOf("ms_3", "ms_1", "ms_2"),
            shuffleHistoryIds = listOf("ms_1", "ms_2")
        )

        val prefs = repo.preferencesFlow.first()
        assertEquals(listOf("ms_1", "ms_2"), prefs.lastShuffleHistoryIds)
    }

    @Test
    fun trustedControllerValidation_allowsSystemAndSelfBlocksUnknownApps() {
        val ownPkg = "com.aistudio.musicspeed.kqwzxm"
        val ownUid = 10123
        assertTrue(isTrustedExternalControllerPackage(ownPkg, ownUid, ownPkg, ownUid))
        assertTrue(isTrustedExternalControllerPackage("com.android.systemui", 10050, ownPkg, ownUid))
        assertTrue(isTrustedExternalControllerPackage("com.android.bluetooth", 1002, ownPkg, ownUid))
        assertTrue(isTrustedExternalControllerPackage("com.google.android.projection.gearhead", 10080, ownPkg, ownUid))
        assertTrue(isTrustedExternalControllerPackage("unknown.system.caller", Process.SYSTEM_UID, ownPkg, ownUid))
        assertFalse(isTrustedExternalControllerPackage("com.untrusted.randomapp", 10999, ownPkg, ownUid))
    }

    @Test
    fun fileSafetyHelpers_rejectDotNamesAndPathTraversalOutsideAllowedRoots() {
        assertNull(sanitizeTrackFileName("."))
        assertNull(sanitizeTrackFileName(".."))
        assertNull(sanitizeTrackFileName("..."))
        assertNull(sanitizeTrackFileName("   "))
        assertNull(sanitizeTrackFileName("///"))
        assertEquals("My_Track_Mix", sanitizeTrackFileName("My/Track:Mix"))
        assertEquals("Chill Vibes", sanitizeTrackFileName("  Chill Vibes..  "))

        val root = File.createTempFile("music_root_", "").apply {
            delete()
            mkdirs()
        }
        val sibling = File.createTempFile("music_other_", "").apply {
            delete()
            mkdirs()
        }
        try {
            val insideFile = File(root, "Exports/song.m4a")
            val escapedFile = File(root, "../${sibling.name}/song.m4a")
            val rootItself = root
            assertTrue(isSafeAppManagedFile(insideFile, listOf(root)))
            assertFalse(isSafeAppManagedFile(escapedFile, listOf(root)))
            assertFalse(isSafeAppManagedFile(rootItself, listOf(root)))
        } finally {
            root.deleteRecursively()
            sibling.deleteRecursively()
        }
    }

    @Test
    fun pitchDownWithFormants_remainsCleanStableAndWithinHeadroom() {
        val sampleRate = 44100
        val format = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)

        fun generateVocalComplex(frames: Int, offset: Int): ByteBuffer {
            val b = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until frames) {
                val t = (offset + i).toDouble() / sampleRate
                val s = (0.18 * sin(2.0 * PI * 180.0 * t) +
                    0.26 * sin(2.0 * PI * 540.0 * t) +
                    0.20 * sin(2.0 * PI * 1440.0 * t) +
                    0.12 * sin(2.0 * PI * 3800.0 * t)) * 32767.0
                val v = s.toInt().coerceIn(-32768, 32767).toShort()
                b.putShort(v)
                b.putShort(v)
            }
            b.flip()
            return b
        }

        for (semitones in listOf(-6.0f, -12.0f)) {
            val proc = NaturalTimePitchAudioProcessor()
            proc.configure(format)
            proc.flush()
            proc.setQualityMode(DspQualityMode.HIGH_PRECISION)
            proc.setPreserveFormants(true)
            proc.setTempo(1.0f)
            proc.setPitchSemitones(semitones)
            proc.snapTargetsImmediate()

            val out = ArrayList<Short>()
            val totalChunks = 32
            for (c in 0 until totalChunks) {
                proc.queueInput(generateVocalComplex(2048, c * 2048))
                while (true) {
                    val buf = proc.output
                    if (!buf.hasRemaining()) break
                    while (buf.remaining() >= 2) out.add(buf.getShort())
                }
            }
            proc.queueEndOfStream()
            while (true) {
                val buf = proc.output
                if (!buf.hasRemaining()) break
                while (buf.remaining() >= 2) out.add(buf.getShort())
            }

            val outRatio = (out.size / 2.0) / (totalChunks * 2048)
            assertTrue("Expected ~1.0x length at ${semitones}st, got $outRatio", outRatio in 0.88..1.12)

            var sumSq = 0.0
            var clipped = 0
            for (s in out) {
                val v = s / 32768.0
                sumSq += v * v
                if (abs(s.toInt()) >= 32766) clipped++
            }
            val rms = sqrt(sumSq / out.size.coerceAtLeast(1))
            assertTrue("Expected clean audible RMS (> 0.14) at ${semitones}st, got $rms", rms > 0.14)
            assertTrue("Expected minimal clipping (< 0.5%) at ${semitones}st, got $clipped", clipped < out.size / 200)
        }
    }
}
