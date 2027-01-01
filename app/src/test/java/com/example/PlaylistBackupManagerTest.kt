package com.example

import com.example.music.data.AudioTrackItem
import com.example.music.data.ParsedPlaylistBackup
import com.example.music.data.PlaylistBackupManager
import com.example.music.data.PlaylistItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaylistBackupManagerTest {

    private fun track(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        folderName: String = "Music",
        uri: String = "content://media/external/audio/media/$id",
        durationMs: Long = 200_000L,
        sizeBytes: Long = 4_000_000L
    ) = AudioTrackItem(
        id = id,
        title = title,
        artist = artist,
        album = album,
        folderName = folderName,
        uri = uri,
        durationMs = durationMs,
        sizeBytes = sizeBytes
    )

    @Test
    fun jsonRoundTripPreservesFavoritesCustomPlaylistsUnicodeAndOrder() {
        val t1 = track("101", "Midnight Echo", "Aria", durationMs = 215_000L, sizeBytes = 5_100_000L)
        val t2 = track("102", "رات کا سماء", "نور", durationMs = 189_000L, sizeBytes = 4_300_000L)
        val t3 = track("103", "सफ़र", "कबीर", durationMs = 240_000L, sizeBytes = 6_200_000L)
        val allTracks = listOf(t1, t2, t3)
        val tracksById = allTracks.associateBy { it.id }

        val original = listOf(
            PlaylistItem.createFavorites(listOf("102", "101")),
            PlaylistItem(id = "pl_1", name = "Late Night Mix", trackIds = listOf("103", "101", "102"))
        )

        val json = PlaylistBackupManager.encodeJsonBackup(original, tracksById, exportedAtMs = 123456L)
        val parsed = PlaylistBackupManager.parseBackupContent("\uFEFF$json", "backup.json")
        assertTrue(parsed is ParsedPlaylistBackup.Success)
        val success = parsed as ParsedPlaylistBackup.Success
        assertEquals("JSON", success.formatLabel)
        assertEquals(2, success.playlists.size)

        val merged = PlaylistBackupManager.mergeImportedPlaylists(
            existingPlaylists = emptyList(),
            imported = success.playlists,
            availableTracks = allTracks,
            idGenerator = { "new_pl_id" }
        )

        assertEquals(2, merged.playlists.size)
        assertEquals(listOf("102", "101"), merged.playlists[0].trackIds)
        assertEquals("Late Night Mix", merged.playlists[1].name)
        assertEquals(listOf("103", "101", "102"), merged.playlists[1].trackIds)
        assertEquals(5, merged.matchedTracks)
        assertEquals(0, merged.missingTracks)
        assertEquals("Restored 2 playlists (5 songs)", merged.formatSummaryMessage())
    }

    @Test
    fun smartMatchingSurvivesNewIdsAndUrisAcrossDevices() {
        val oldLibrary = listOf(
            track("old_1", "Starlight", "Muse", folderName = "Rock", durationMs = 240_000L, sizeBytes = 5_000_000L),
            track("old_2", "Calm Waves", "Unknown", folderName = "Ambient", durationMs = 180_000L, sizeBytes = 3_333_333L),
            track("old_3", "Rainy City", "Lofi", folderName = "Chill", durationMs = 155_000L, sizeBytes = 2_800_000L),
            track("old_4", "Deleted Song", "Gone", folderName = "Old", durationMs = 120_000L, sizeBytes = 1_900_000L)
        )
        val backup = PlaylistBackupManager.encodeJsonBackup(
            playlists = listOf(
                PlaylistItem("pl_x", "Road Trip", listOf("old_1", "old_2", "old_3", "old_4"))
            ),
            tracksById = oldLibrary.associateBy { it.id }
        )

        // Simulated new phone: brand-new IDs and URIs, slightly different duration on old_1 (+1.5s),
        // renamed artist on old_2 (matched by sizeBytes), missing artist on old_3 (matched by duration).
        val newPhoneLibrary = listOf(
            track("new_91", "starlight", "muse", folderName = "Downloads", uri = "content://new/91", durationMs = 241_500L, sizeBytes = 5_000_111L),
            track("new_92", "Calm Waves", "Different Tag", folderName = "Music", uri = "content://new/92", durationMs = 185_000L, sizeBytes = 3_333_333L),
            track("new_93", "Rainy City", "<unknown>", folderName = "Music", uri = "content://new/93", durationMs = 155_400L, sizeBytes = 2_799_000L)
        )

        val parsed = PlaylistBackupManager.parseBackupContent(backup) as ParsedPlaylistBackup.Success
        val result = PlaylistBackupManager.mergeImportedPlaylists(
            existingPlaylists = emptyList(),
            imported = parsed.playlists,
            availableTracks = newPhoneLibrary,
            idGenerator = { "imported_road_trip" }
        )

        val roadTrip = result.playlists.first { it.name == "Road Trip" }
        assertEquals(listOf("new_91", "new_92", "new_93"), roadTrip.trackIds)
        assertEquals(3, result.matchedTracks)
        assertEquals(1, result.missingTracks)
        assertEquals("Restored 1 playlist (3 of 4 songs, 1 missing)", result.formatSummaryMessage())
    }

    @Test
    fun mergeAppendsUniqueSongsWithoutWipingExistingPlaylists() {
        val library = listOf(
            track("a", "Song A"),
            track("b", "Song B"),
            track("c", "Song C"),
            track("d", "Song D")
        )
        val existing = listOf(
            PlaylistItem.createFavorites(listOf("a")),
            PlaylistItem("pl_gym", "Gym", listOf("b")),
            PlaylistItem("pl_study", "Study", listOf("c"))
        )
        val incoming = listOf(
            PlaylistItem.createFavorites(listOf("a", "b")),
            PlaylistItem("old_gym", "  gym  ", listOf("b", "d"))
        )
        val json = PlaylistBackupManager.encodeJsonBackup(incoming, library.associateBy { it.id })
        val parsed = PlaylistBackupManager.parseBackupContent(json) as ParsedPlaylistBackup.Success

        val merged = PlaylistBackupManager.mergeImportedPlaylists(
            existingPlaylists = existing,
            imported = parsed.playlists,
            availableTracks = library
        )

        assertEquals(3, merged.playlists.size)
        assertEquals(listOf("a", "b"), merged.playlists.first { it.isFavorites }.trackIds)
        assertEquals(listOf("b", "d"), merged.playlists.first { it.id == "pl_gym" }.trackIds)
        assertEquals(listOf("c"), merged.playlists.first { it.id == "pl_study" }.trackIds)
        assertEquals(2, merged.playlistsUpdated)
        assertEquals(0, merged.playlistsCreated)
    }

    @Test
    fun m3u8ExportAndImportMatchesTracksAndHandlesRelativePaths() {
        val t1 = track(
            id = "m1",
            title = "Sunrise Blvd",
            artist = "Nova",
            folderName = "Chill",
            uri = "file:///storage/emulated/0/Music/Chill/Sunrise_Blvd.mp3",
            durationMs = 205_000L
        )
        val t2 = track(
            id = "m2",
            title = "Deep Focus",
            artist = "<unknown>",
            folderName = "Work",
            uri = "content://media/external/audio/media/999",
            durationMs = 310_000L
        )
        val pl = PlaylistItem("pl_m", "Morning Vibes", listOf("m1", "m2"))
        val m3u8 = PlaylistBackupManager.encodeM3u8(pl, listOf(t1, t2).associateBy { it.id })

        assertTrue(m3u8.startsWith("#EXTM3U"))
        assertTrue(m3u8.contains("#PLAYLIST:Morning Vibes"))
        assertTrue(m3u8.contains("#EXTINF:205,Nova - Sunrise Blvd"))

        val parsed = PlaylistBackupManager.parseBackupContent(m3u8, "ignored.m3u8") as ParsedPlaylistBackup.Success
        assertEquals("M3U8", parsed.formatLabel)
        assertEquals("Morning Vibes", parsed.playlists.first().name)

        // Also test external M3U8 with Windows backslashes and percent-encoding
        val externalM3u8 = """
            #EXTM3U
            C:\Users\Me\Music\Chill\Sunrise%20Blvd.mp3
            #EXTINF:310,Deep Focus
            /sdcard/Work/Deep_Focus.mp3
            /sdcard/Work/Does_Not_Exist.mp3
        """.trimIndent()
        val extParsed = PlaylistBackupManager.parseBackupContent(externalM3u8, "External_List.m3u") as ParsedPlaylistBackup.Success
        assertEquals("External_List", extParsed.playlists.first().name)

        val merged = PlaylistBackupManager.mergeImportedPlaylists(
            existingPlaylists = emptyList(),
            imported = extParsed.playlists,
            availableTracks = listOf(t1, t2)
        )
        val restored = merged.playlists.first { it.name == "External_List" }
        assertEquals(listOf("m1", "m2"), restored.trackIds)
        assertEquals(2, merged.matchedTracks)
        assertEquals(1, merged.missingTracks)
    }

    @Test
    fun invalidAndEmptyInputsReturnErrorWithoutThrowing() {
        assertTrue(PlaylistBackupManager.parseBackupContent("   ") is ParsedPlaylistBackup.Error)
        assertTrue(PlaylistBackupManager.parseBackupContent("{bad json") is ParsedPlaylistBackup.Error)
        assertTrue(PlaylistBackupManager.parseBackupContent("{\"foo\":\"bar\"}") is ParsedPlaylistBackup.Error)
        assertTrue(PlaylistBackupManager.parseBackupContent("just some random text notes") is ParsedPlaylistBackup.Error)
    }

    @Test
    fun sanitizeBackupFileNameStripsIllegalChars() {
        assertEquals("My_Playlist_Mix.m3u8", PlaylistBackupManager.sanitizeBackupFileName("My/Playlist:Mix*", "m3u8"))
        assertEquals("playlists_backup.json", PlaylistBackupManager.sanitizeBackupFileName("   ", "json"))
    }
}
