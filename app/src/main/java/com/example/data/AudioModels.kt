package com.example.data

import androidx.compose.runtime.Immutable
import com.example.audio.DspQualityMode
import com.example.audio.EqualizerSettings
import com.example.audio.ReverbPreset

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
    val sizeBytes: Long = 0L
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

@Immutable
data class TrackDspPreset(
    val tempoPercent: Float = 100f,
    val pitchSemitones: Float = 0f,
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
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    OTHER("Folders")
}

enum class SortOrder(val label: String) {
    DATE_NEWEST("Date Added (Newest)"),
    DATE_OLDEST("Date Added (Oldest)"),
    TITLE_ASC("Title (A–Z)"),
    TITLE_DESC("Title (Z–A)"),
    ARTIST_ASC("Artist (A–Z)"),
    DURATION_DESC("Duration (Longest)");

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
    SOLID_ORANGE("Solid Orange", 0xFFF58A2CL, 0xFFFF9A40L),
    ELECTRIC_LIME("Electric Lime", 0xFFC6F600L, 0xFFD4FF1AL),
    CYAN_PULSE("Cyan Pulse", 0xFF00E5FFL, 0xFF5CF0FFL),
    AMBER_GOLD("Amber Gold", 0xFFFFB800L, 0xFFFFCE4DL),
    CRIMSON_NEON("Crimson Neon", 0xFFFF3B6BL, 0xFFFF6B8FL),
    VIOLET_WAVE("Violet Wave", 0xFFA855F7L, 0xFFC084FCL),
    EMERALD_MINT("Emerald Mint", 0xFF10F59EL, 0xFF56FABBL);

    companion object {
        fun fromName(name: String): AppAccentTheme =
            entries.firstOrNull { it.name == name } ?: SOLID_ORANGE
    }
}

data class AppPreferences(
    val sliderThicknessDp: Float = 6f,
    val dspQualityMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END,
    val preserveFormants: Boolean = true,
    val rememberPerTrackEffects: Boolean = false,
    val linkTempoAndPitch: Boolean = false,
    val seekStepSeconds: Int = 10,
    val pitchStepSemitones: Float = 0.10f,
    val backgroundPlaybackEnabled: Boolean = true,
    val pauseOnHeadsetUnplug: Boolean = true,
    val ignoreAudioFocus: Boolean = false,
    val autoDetectNewSongs: Boolean = true,
    val musicFilesOnly: Boolean = false,
    val minTrackDurationSec: Int = 1,
    val sortOrder: SortOrder = SortOrder.DATE_NEWEST,
    val accentTheme: AppAccentTheme = AppAccentTheme.SOLID_ORANGE,
    val globalTempoPercent: Float = 100f,
    val globalPitchSemitones: Float = 0f,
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
