package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import com.example.music.audio.PlaybackService
import com.example.music.audio.QueueShuffleOrder
import com.example.music.audio.ShuffleHistoryTracker
import com.example.music.audio.ShuffleOrderManager
import com.example.music.data.AppPreferences
import com.example.music.data.AudioTrackItem
import com.example.music.data.PlaylistItem
import com.example.music.data.RepeatModeState
import com.example.music.ui.MusicPlayerUiState
import com.example.music.ui.PlaylistSummary
import com.example.music.ui.screens.CreateOrPickPlaylistDialog
import com.example.music.ui.theme.MusicSpeedTheme
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShuffleAndPlaylistDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `shuffle history tracker steps back through actual playback history without re-pushing`() {
        val queue = listOf("a", "b", "c", "d")
        val tracker = ShuffleHistoryTracker()

        tracker.onMediaItemTransition("a")
        assertFalse(tracker.hasPrevious("a", queue.size) { queue[it] })

        tracker.onMediaItemTransition("c")
        tracker.onMediaItemTransition("b")
        assertTrue(tracker.hasPrevious("b", queue.size) { queue[it] })

        val prev1 = tracker.popPreviousIndex("b", queue.size) { queue[it] }
        assertEquals(2 to "c", prev1)
        tracker.onMediaItemTransition("c")

        tracker.onMediaItemTransition("d")

        val backToC = tracker.popPreviousIndex("d", queue.size) { queue[it] }
        assertEquals(2 to "c", backToC)
        tracker.onMediaItemTransition("c")

        val backToA = tracker.popPreviousIndex("c", queue.size) { queue[it] }
        assertEquals(0 to "a", backToA)
        tracker.onMediaItemTransition("a")

        assertFalse(tracker.hasPrevious("a", queue.size) { queue[it] })
        assertNull(tracker.popPreviousIndex("a", queue.size) { queue[it] })
    }

    @Test
    fun `shuffle history tracker skips deleted tracks and removeMediaId cleans stale entries`() {
        val fullQueue = listOf("a", "b", "c")
        val shrunkQueue = listOf("a", "c")
        val tracker = ShuffleHistoryTracker()

        tracker.onMediaItemTransition("a")
        tracker.onMediaItemTransition("b")
        tracker.onMediaItemTransition("c")

        tracker.removeMediaId("b")
        assertTrue(tracker.hasPrevious("c", fullQueue.size) { fullQueue[it] })
        val prev = tracker.popPreviousIndex("c", shrunkQueue.size) { shrunkQueue[it] }
        assertEquals(0 to "a", prev)

        tracker.onMediaItemTransition("d")
        tracker.clear()
        assertFalse(tracker.hasPrevious("d", fullQueue.size) { fullQueue[it] })
        assertNull(tracker.popPreviousIndex("d", fullQueue.size) { fullQueue[it] })
    }

    @Test
    fun `shuffle order manager keeps current first and places Play Next right after current`() {
        val manager = ShuffleOrderManager(Random(42))
        val rebuilt = manager.rebuild(itemCount = 4, currentIndex = 1)
        assertEquals(1, rebuilt[0])
        assertEquals(setOf(0, 1, 2, 3), rebuilt.toSet())

        // Simulate inserting a new track at index 2 (right after currentIndex = 1)
        val afterInsert = manager.insertAndPlaceNext(insertIndex = 2, currentIndex = 1, newItemCount = 5)
        val currentPos = afterInsert.indexOf(1)
        assertEquals(2, afterInsert[currentPos + 1])
        assertEquals(setOf(0, 1, 2, 3, 4), afterInsert.toSet())

        // Verify QueueShuffleOrder matches next/previous traversal
        val shuffleOrder = QueueShuffleOrder(afterInsert)
        assertEquals(2, shuffleOrder.getNextIndex(1))
        assertEquals(1, shuffleOrder.getPreviousIndex(2))
        assertEquals(C.INDEX_UNSET, shuffleOrder.getNextIndex(afterInsert.last()))

        // Move item in display order
        val moved = manager.moveDisplayItem(fromDisplayIdx = 2, toDisplayIdx = 1)
        assertEquals(afterInsert[2], moved[1])

        // Remove item shifts higher indices cleanly
        val afterRemove = manager.removeItem(removedIndex = 2, newItemCount = 4)
        assertEquals(setOf(0, 1, 2, 3), afterRemove.toSet())
    }

    @Test
    fun `repeat mode defaults to OFF and cycles OFF to ALL to ONE to OFF`() {
        assertEquals(RepeatModeState.OFF, AppPreferences().lastRepeatMode)
        assertEquals(RepeatModeState.OFF, MusicPlayerUiState().repeatMode)
        assertEquals(RepeatModeState.OFF, RepeatModeState.fromName("UNKNOWN"))
        assertEquals(RepeatModeState.ALL, RepeatModeState.OFF.next())
        assertEquals(RepeatModeState.ONE, RepeatModeState.ALL.next())
        assertEquals(RepeatModeState.OFF, RepeatModeState.ONE.next())
    }

    @Test
    fun `nextTrack reflects real shuffle order and respects repeat OFF at end`() {
        val t0 = AudioTrackItem("0", "Zero", "A", "Al", "F", "content://0", 1000)
        val t1 = AudioTrackItem("1", "One", "A", "Al", "F", "content://1", 1000)
        val t2 = AudioTrackItem("2", "Two", "A", "Al", "F", "content://2", 1000)
        val q = listOf(t0, t1, t2)

        val shuffledMid = MusicPlayerUiState(
            queue = q,
            currentQueueIndex = 0,
            shuffleEnabled = true,
            shuffleOrderIndices = listOf(0, 2, 1),
            repeatMode = RepeatModeState.OFF
        )
        assertEquals(t2, shuffledMid.nextTrack)

        val shuffledEndOff = shuffledMid.copy(currentQueueIndex = 1)
        assertNull(shuffledEndOff.nextTrack)

        val shuffledEndAll = shuffledEndOff.copy(repeatMode = RepeatModeState.ALL)
        assertEquals(t0, shuffledEndAll.nextTrack)

        val repeatOne = shuffledMid.copy(repeatMode = RepeatModeState.ONE)
        assertEquals(t0, repeatOne.nextTrack)
    }

    @Test
    fun `add to playlist dialog shows create new first and favorites and toggles without dismissing`() {
        val track = AudioTrackItem(
            id = "t1",
            title = "Test Song",
            artist = "Test Artist",
            album = "Test Album",
            folderName = "Music",
            uri = "content://media/external/audio/media/1",
            durationMs = 180_000L
        )
        val fav = PlaylistItem.createFavorites(listOf("t1"))
        val pl1 = PlaylistItem(id = "p1", name = "Chill Vibes", trackIds = listOf("t1"))
        val pl2 = PlaylistItem(id = "p2", name = "Workout Mix", trackIds = emptyList())
        val summaries = listOf(
            PlaylistSummary(playlist = fav, validTrackCount = 1),
            PlaylistSummary(playlist = pl1, validTrackCount = 1),
            PlaylistSummary(playlist = pl2, validTrackCount = 0)
        )

        val toggled = mutableListOf<PlaylistItem>()
        var dismissedCount = 0

        composeRule.setContent {
            MusicSpeedTheme {
                CreateOrPickPlaylistDialog(
                    playlistSummaries = summaries,
                    targetTrack = track,
                    onSelectPlaylist = { toggled.add(it) },
                    onCreatePlaylist = {},
                    onDismiss = { dismissedCount++ }
                )
            }
        }

        val createNode = composeRule.onNodeWithTag("playlist_dialog_create_new").assertIsDisplayed()
        val favNode = composeRule.onNodeWithTag("playlist_dialog_item_${PlaylistItem.FAVORITES_ID}").assertIsDisplayed()
        composeRule.onNodeWithTag("playlist_dialog_item_p1").assertIsDisplayed()

        // Confirm "Create New Playlist" appears above Favorites & existing playlists
        assertTrue(createNode.getUnclippedBoundsInRoot().top < favNode.getUnclippedBoundsInRoot().top)

        // Tapping existing playlists toggles without closing dialog
        composeRule.onNodeWithTag("playlist_dialog_item_p2").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("playlist_dialog_item_p1").performScrollTo().performClick()
        assertEquals(listOf(pl2, pl1), toggled)
        assertEquals(0, dismissedCount)

        // Tapping Done closes dialog (pinned visible even when list scrolls)
        composeRule.onNodeWithTag("playlist_dialog_done_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, dismissedCount)
    }

    @Test
    fun `add to playlist dialog switches to create input and back to picker`() {
        val track = AudioTrackItem(
            id = "t2",
            title = "Another Song",
            artist = "Artist",
            album = "Album",
            folderName = "Music",
            uri = "content://media/external/audio/media/2",
            durationMs = 200_000L
        )
        val pl1 = PlaylistItem(id = "p1", name = "Favorites", trackIds = emptyList())
        var createdName: String? = null
        var dismissed = false

        composeRule.setContent {
            MusicSpeedTheme {
                CreateOrPickPlaylistDialog(
                    playlistSummaries = listOf(PlaylistSummary(pl1, 0)),
                    targetTrack = track,
                    onSelectPlaylist = {},
                    onCreatePlaylist = { createdName = it },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithTag("playlist_dialog_create_new").performClick()
        composeRule.onNodeWithTag("playlist_dialog_name_input").assertIsDisplayed()

        composeRule.onNodeWithText("Back").performClick()
        composeRule.onNodeWithTag("playlist_dialog_item_p1").assertIsDisplayed()

        composeRule.onNodeWithTag("playlist_dialog_create_new").performClick()
        composeRule.onNodeWithTag("playlist_dialog_name_input").performTextInput("  Late Night  ")
        composeRule.onNodeWithTag("playlist_dialog_confirm_create").performClick()

        assertEquals("Late Night", createdName)
        assertTrue(dismissed)
    }

    @Test
    fun `resolveSavedShuffleOrder maps saved IDs including duplicates and rejects mismatches`() {
        val queueIds = listOf("a", "b", "a", "c")
        val mapped = com.example.music.ui.resolveSavedShuffleOrder(queueIds, listOf("c", "a", "b", "a"))
        assertEquals(listOf(3, 0, 1, 2), mapped)

        val mismatch = com.example.music.ui.resolveSavedShuffleOrder(queueIds, listOf("a", "b", "d", "c"))
        assertEquals(null, mismatch)

        val wrongSize = com.example.music.ui.resolveSavedShuffleOrder(queueIds, listOf("a", "b"))
        assertEquals(null, wrongSize)
    }

    @Test
    fun `shuffle order manager restores valid permutation and falls back on invalid`() {
        val mgr = com.example.music.audio.ShuffleOrderManager(kotlin.random.Random(42))
        val restored = mgr.restore(listOf(2, 0, 3, 1), itemCount = 4, currentIndex = 2)
        assertEquals(listOf(2, 0, 3, 1), restored.toList())

        val fallback = mgr.restore(listOf(2, 2, 0, 1), itemCount = 4, currentIndex = 1)
        assertEquals(4, fallback.size)
        assertEquals(setOf(0, 1, 2, 3), fallback.toSet())
        assertEquals(1, fallback.first())
    }

    @Test
    fun `resolveDisplayedQueueTracks preserves shuffled display order`() {
        val t1 = AudioTrackItem(id = "1", title = "One", artist = "A", album = "Al", folderName = "F", uri = "u1", durationMs = 1000L)
        val t2 = AudioTrackItem(id = "2", title = "Two", artist = "A", album = "Al", folderName = "F", uri = "u2", durationMs = 1000L)
        val t3 = AudioTrackItem(id = "3", title = "Three", artist = "A", album = "Al", folderName = "F", uri = "u3", durationMs = 1000L)
        val queue = listOf(t1, t2, t3)

        assertEquals(listOf(t3, t1, t2), com.example.music.ui.resolveDisplayedQueueTracks(queue, true, listOf(2, 0, 1)))
        assertEquals(listOf(t1, t2, t3), com.example.music.ui.resolveDisplayedQueueTracks(queue, false, listOf(2, 0, 1)))
    }

    @Test
    fun `sleep timer dialog selects end of track sentinel`() {
        var selected: Int? = null
        var dismissed = false
        composeRule.setContent {
            MusicSpeedTheme {
                com.example.music.ui.screens.SleepTimerDialog(
                    remainingSec = 0,
                    selectedMinutes = 0,
                    onSelectMinutes = { selected = it },
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.onNodeWithTag("sleep_timer_end_of_track").assertIsDisplayed().performClick()
        assertEquals(com.example.music.audio.DspEngineController.SLEEP_TIMER_END_OF_TRACK, selected)
        assertTrue(dismissed)
    }

    @Test
    fun `clearShuffleOrder with loaded ExoPlayer queue does not throw IllegalArgumentException`() {
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = controller.get()
            val playerField = PlaybackService::class.java.getDeclaredField("exoPlayer").apply {
                isAccessible = true
            }
            val exoPlayer = playerField.get(service) as androidx.media3.exoplayer.ExoPlayer
            val items = listOf(
                MediaItem.Builder().setMediaId("s1").setUri("content://media/external/audio/media/1").build(),
                MediaItem.Builder().setMediaId("s2").setUri("content://media/external/audio/media/2").build(),
                MediaItem.Builder().setMediaId("s3").setUri("content://media/external/audio/media/3").build()
            )

            // Song 1 loaded, then clearShuffleOrder (matches switching to Song 2 with shuffle OFF)
            exoPlayer.setMediaItems(items, 0, 0L)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(3, exoPlayer.mediaItemCount)

            service.clearShuffleOrder()
            shadowOf(Looper.getMainLooper()).idle()

            // Switch to Song 2 with same list & clearShuffleOrder again
            exoPlayer.setMediaItems(items, 1, 0L)
            service.clearShuffleOrder()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, exoPlayer.currentMediaItemIndex)
            assertTrue(com.example.music.audio.DspEngineController.shuffleOrderIndices.value.isEmpty())
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `deferred and mismatched rebuildShuffleOrder applies cleanly once ExoPlayer timeline updates`() {
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        try {
            val service = controller.get()
            val playerField = PlaybackService::class.java.getDeclaredField("exoPlayer").apply {
                isAccessible = true
            }
            val exoPlayer = playerField.get(service) as androidx.media3.exoplayer.ExoPlayer
            val initialItems = (1..3).map {
                MediaItem.Builder().setMediaId("a$it").setUri("content://media/external/audio/media/$it").build()
            }
            val newItems = (1..5).map {
                MediaItem.Builder().setMediaId("b$it").setUri("content://media/external/audio/media/$it").build()
            }

            exoPlayer.shuffleModeEnabled = true
            exoPlayer.setMediaItems(initialItems, 0, 0L)
            shadowOf(Looper.getMainLooper()).idle()

            // Request shuffle order for new 5-item queue before ExoPlayer has replaced the 3-item queue
            service.rebuildShuffleOrder(itemCount = 5, currentIndex = 2, deferUntilPlaylistChange = true)
            shadowOf(Looper.getMainLooper()).idle()

            // Now apply the 5-item queue and verify no crash and valid published permutation starting at index 2
            exoPlayer.setMediaItems(newItems, 2, 0L)
            shadowOf(Looper.getMainLooper()).idle()

            val published = com.example.music.audio.DspEngineController.shuffleOrderIndices.value
            assertEquals(5, published.size)
            assertEquals(2, published.first())
            assertEquals(setOf(0, 1, 2, 3, 4), published.toSet())
            assertEquals(5, exoPlayer.mediaItemCount)
        } finally {
            controller.destroy()
        }
    }
}

