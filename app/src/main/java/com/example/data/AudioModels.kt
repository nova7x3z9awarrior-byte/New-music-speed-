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
)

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
    val formantShiftSemitones: Float = 0f,
    val equalizer: EqualizerSettings = EqualizerSettings()
)

@Immutable
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

enum class ExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val bitsPerSample: Int = 16
) {
    M4A_AAC("M4A 320k", "m4a", "audio/mp4", 16),
    FLAC_24("FLAC 24-bit", "flac", "audio/flac", 24),
    WAV_PCM_24("WAV 24-bit", "wav", "audio/wav", 24),
    WAV_PCM("WAV 16-bit", "wav", "audio/wav", 16);

    val isWav: Boolean
        get() = this == WAV_PCM || this == WAV_PCM_24

    val isFlac: Boolean
        get() = this == FLAC_24
}

enum class ExportNormalizationMode(val label: String) {
    OFF("Off"),
    TRUE_PEAK_MINUS_1("Peak -1 dB"),
    LUFS_MINUS_14("-14 LUFS")
}

enum class RepeatModeState {
    ALL, ONE, OFF;

    fun next(): RepeatModeState = when (this) {
        ALL -> ONE
        ONE -> OFF
        OFF -> ALL
    }

    companion object {
        fun fromName(name: String): RepeatModeState =
            entries.firstOrNull { it.name == name } ?: ALL
    }
}

enum class LibraryTab(val label: String) {
    SONGS("Songs"),
    PLAYLISTS("Playlists"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    OTHER("Other")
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
    val autoDetectNewSongs: Boolean = true,
    val musicFilesOnly: Boolean = false,
    val minTrackDurationSec: Int = 1,
    val sortOrder: SortOrder = SortOrder.DATE_NEWEST,
    val accentTheme: AppAccentTheme = AppAccentTheme.SOLID_ORANGE,
    val globalTempoPercent: Float = 100f,
    val globalPitchSemitones: Float = 0f,
    val globalFormantShiftSemitones: Float = 0f,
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
    val lastRepeatMode: RepeatModeState = RepeatModeState.ALL,
    val lastShuffleEnabled: Boolean = false
)
