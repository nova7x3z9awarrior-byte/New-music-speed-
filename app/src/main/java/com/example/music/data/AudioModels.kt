package com.example.music.data

import androidx.compose.runtime.Immutable
import com.example.music.audio.DspQualityMode
import com.example.music.audio.EqualizerSettings
import com.example.music.audio.ReverbPreset

@Immutable
data class AudioTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val folderName: String,
    val uri: String,
    val durationMs: Long,
    val dateAddedSec: Long = 0L,
    val isImported: Boolean = false,
    val isExported: Boolean = false,
    val albumArtUri: String? = null,
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val folderPath: String = ""
)

@Immutable
data class PlaylistItem(
    val id: String,
    val name: String,
    val trackIds: List<String>
) {
    val isFavorites: Boolean get() = id == FAVORITES_ID

    companion object {
        const val FAVORITES_ID = "favorites_playlist"
        const val FAVORITES_NAME = "Favorites"

        fun createFavorites(trackIds: List<String> = emptyList()): PlaylistItem =
            PlaylistItem(id = FAVORITES_ID, name = FAVORITES_NAME, trackIds = trackIds)
    }
}

enum class SmartPlaylistKind(val id: String, val title: String, val subtitle: String) {
    MOST_PLAYED("smart_most_played", "Most Played", "Top tracks you play most"),
    RECENTLY_PLAYED("smart_recently_played", "Recently Played", "Songs you listened to recently"),
    RECENTLY_ADDED("smart_recently_added", "Recently Added", "Newest tracks in your library");

    companion object {
        fun fromId(id: String?): SmartPlaylistKind? = entries.firstOrNull { it.id == id }
    }
}

@Immutable
data class TrackPlayStat(
    val playCount: Int = 0,
    val lastPlayedAtMs: Long = 0L
)

@Immutable
data class LyricLine(
    val timeMs: Long? = null,
    val text: String
)

@Immutable
data class TrackLyrics(
    val lines: List<LyricLine>,
    val isSynced: Boolean
)

@Immutable
data class CustomEffectMixPreset(
    val id: String,
    val name: String,
    val tempoPercent: Float = 100f,
    val pitchSemitones: Float = 0f,
    val pitchCents: Int = 0,
    val linkTempoAndPitch: Boolean = false,
    val reverbEnabled: Boolean = false,
    val reverbPreset: ReverbPreset = ReverbPreset.ROOM,
    val reverbWetMix: Float = ReverbPreset.ROOM.wetMix,
    val reverbDryMix: Float = ReverbPreset.ROOM.dryMix,
    val reverbRoomSize: Float = ReverbPreset.ROOM.roomSize,
    val preserveFormants: Boolean = true,
    val equalizer: EqualizerSettings = EqualizerSettings()
)

@Immutable
data class TrackDspPreset(
    val tempoPercent: Float = 100f,
    val pitchSemitones: Float = 0f,
    val pitchCents: Int = 0,
    val reverbEnabled: Boolean = false,
    val reverbPreset: ReverbPreset = ReverbPreset.ROOM,
    val reverbWetMix: Float = ReverbPreset.ROOM.wetMix,
    val reverbDryMix: Float = ReverbPreset.ROOM.dryMix,
    val reverbRoomSize: Float = ReverbPreset.ROOM.roomSize,
    val preserveFormants: Boolean = true,
    val equalizer: EqualizerSettings = EqualizerSettings()
)

@Immutable
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    M4A_AAC("M4A (AAC Audio)", "m4a", "audio/mp4"),
    WAV_PCM("WAV (Lossless PCM)", "wav", "audio/wav"),
    FLAC_LOSSLESS("FLAC (Lossless)", "flac", "audio/flac")
}

enum class RepeatModeState {
    OFF, ALL, ONE;

    fun next(): RepeatModeState = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    companion object {
        fun fromName(name: String): RepeatModeState =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}

enum class LibraryTab(val label: String) {
    SONGS("Songs"),
    PLAYLISTS("Playlists"),
    OTHER("Folders"),
    ALBUMS("Albums"),
    ARTISTS("Artists")
}

enum class SortOrder(val label: String, val shortLabel: String) {
    DATE_NEWEST("Date Added (Newest)", "Newest"),
    DATE_OLDEST("Date Added (Oldest)", "Oldest"),
    TITLE_ASC("Title (A–Z)", "Title A–Z"),
    TITLE_DESC("Title (Z–A)", "Title Z–A"),
    ARTIST_ASC("Artist (A–Z)", "Artist"),
    DURATION_DESC("Duration (Longest)", "Duration");

    companion object {
        fun fromName(name: String): SortOrder =
            entries.firstOrNull { it.name == name } ?: DATE_NEWEST
    }
}

enum class AppAccentTheme(
    val label: String,
    val accentArgb: Long,
    val accentHoverArgb: Long
) {
    CRIMSON_NEON("Apple Rose", 0xFFFB334BL, 0xFFFB516AL),
    APPLE_CRIMSON("Apple Pink", 0xFFFB4159L, 0xFFFB516AL),
    APPLE_CORAL("Apple Coral", 0xFFFB516AL, 0xFFFF6E84L),
    CLASSIC_WHITE("Monochrome", 0xFFFDFBFEL, 0xFFE5DFE8L);

    companion object {
        fun fromName(name: String): AppAccentTheme =
            entries.firstOrNull { it.name == name } ?: CRIMSON_NEON
    }
}

data class AppPreferences(
    val sliderThicknessDp: Float = 6f,
    val dspQualityMode: DspQualityMode = DspQualityMode.HIGH_PRECISION,
    val preserveFormants: Boolean = true,
    val rememberPerTrackEffects: Boolean = false,
    val linkTempoAndPitch: Boolean = false,
    val seekStepSeconds: Int = 3,
    val pitchStepSemitones: Float = 0.10f,
    val backgroundPlaybackEnabled: Boolean = true,
    val pauseOnHeadsetUnplug: Boolean = true,
    val ignoreAudioFocus: Boolean = false,
    val autoDetectNewSongs: Boolean = true,
    val musicFilesOnly: Boolean = false,
    val minTrackDurationSec: Int = 1,
    val sortOrder: SortOrder = SortOrder.DATE_NEWEST,
    val accentTheme: AppAccentTheme = AppAccentTheme.CRIMSON_NEON,
    val globalTempoPercent: Float = 100f,
    val globalPitchSemitones: Float = 0f,
    val globalPitchCents: Int = 0,
    val globalReverbEnabled: Boolean = false,
    val globalReverbPreset: ReverbPreset = ReverbPreset.ROOM,
    val globalReverbWetMix: Float = ReverbPreset.ROOM.wetMix,
    val globalReverbDryMix: Float = ReverbPreset.ROOM.dryMix,
    val globalReverbRoomSize: Float = ReverbPreset.ROOM.roomSize,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val hiddenTrackIds: Set<String> = emptySet(),
    val importedTracks: List<AudioTrackItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
    val trackPresets: Map<String, TrackDspPreset> = emptyMap(),
    val customMixPresets: List<CustomEffectMixPreset> = emptyList(),
    val crossfadeSeconds: Int = 0,
    val trackPlayStats: Map<String, TrackPlayStat> = emptyMap(),
    val dailyMusicMinutes: Map<String, Int> = emptyMap(),
    val lastTrackId: String = "",
    val lastTrackUri: String = "",
    val lastPositionMs: Long = 0L,
    val lastQueueIds: List<String> = emptyList(),
    val lastCustomQueue: Boolean = false,
    val lastRepeatMode: RepeatModeState = RepeatModeState.OFF,
    val lastShuffleEnabled: Boolean = false,
    val lastShuffleOrderIds: List<String> = emptyList(),
    val lastShuffleHistoryIds: List<String> = emptyList()
)
