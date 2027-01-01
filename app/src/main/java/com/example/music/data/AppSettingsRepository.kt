package com.example.music.data

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.music.audio.DspQualityMode
import com.example.music.audio.EqualizerSettings
import com.example.music.audio.ReverbPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "music_speed_prefs")

class AppSettingsRepository(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
        val SLIDER_THICKNESS = floatPreferencesKey("slider_thickness")
        val DSP_QUALITY_MODE = stringPreferencesKey("dsp_quality_mode")
        val PRESERVE_FORMANTS = booleanPreferencesKey("preserve_formants")
        val REMEMBER_PER_TRACK = booleanPreferencesKey("remember_per_track")
        val LINK_TEMPO_PITCH = booleanPreferencesKey("link_tempo_pitch")
        val SEEK_STEP_SECONDS = intPreferencesKey("seek_step_seconds")
        val PITCH_STEP_SEMITONES = floatPreferencesKey("pitch_step_semitones")
        val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
        val PAUSE_ON_UNPLUG = booleanPreferencesKey("pause_on_unplug")
        val IGNORE_AUDIO_FOCUS = booleanPreferencesKey("ignore_audio_focus")
        val AUTO_DETECT_SONGS = booleanPreferencesKey("auto_detect_songs")
        val MUSIC_FILES_ONLY = booleanPreferencesKey("music_files_only")
        val MIN_DURATION_SEC = intPreferencesKey("min_duration_sec")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val ACCENT_THEME = stringPreferencesKey("accent_theme")
        val GLOBAL_TEMPO = floatPreferencesKey("global_tempo")
        val GLOBAL_PITCH = floatPreferencesKey("global_pitch")
        val GLOBAL_PITCH_CENTS = intPreferencesKey("global_pitch_cents")
        val GLOBAL_REVERB_ENABLED = booleanPreferencesKey("global_reverb_enabled")
        val GLOBAL_REVERB_PRESET = stringPreferencesKey("global_reverb_preset")
        val GLOBAL_REVERB_WET = floatPreferencesKey("global_reverb_wet")
        val GLOBAL_REVERB_DRY = floatPreferencesKey("global_reverb_dry")
        val GLOBAL_REVERB_ROOM = floatPreferencesKey("global_reverb_room")
        val EQUALIZER_JSON = stringPreferencesKey("equalizer_json")
        val HIDDEN_TRACK_IDS_JSON = stringPreferencesKey("hidden_track_ids_json")
        val IMPORTED_TRACKS_JSON = stringPreferencesKey("imported_tracks_json")
        val PLAYLISTS_JSON = stringPreferencesKey("playlists_json")
        val TRACK_PRESETS_JSON = stringPreferencesKey("track_presets_json")
        val DSP_DEFAULTS_V2_APPLIED = booleanPreferencesKey("dsp_defaults_v2_applied")
        val STUDIO_QUALITY_DEFAULT_V1 = booleanPreferencesKey("studio_quality_default_v1")
        val DEMO_TRACK_SEEDED_V1 = booleanPreferencesKey("demo_track_seeded_v1")
        val LAST_TRACK_ID = stringPreferencesKey("last_track_id")
        val LAST_TRACK_URI = stringPreferencesKey("last_track_uri")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val LAST_QUEUE_IDS_JSON = stringPreferencesKey("last_queue_ids_json")
        val LAST_CUSTOM_QUEUE = booleanPreferencesKey("last_custom_queue")
        val LAST_REPEAT_MODE = stringPreferencesKey("last_repeat_mode")
        val LAST_SHUFFLE = booleanPreferencesKey("last_shuffle")
        val LAST_SHUFFLE_ORDER_IDS_JSON = stringPreferencesKey("last_shuffle_order_ids_json")
        val LAST_SHUFFLE_HISTORY_IDS_JSON = stringPreferencesKey("last_shuffle_history_ids_json")
        val CUSTOM_MIX_PRESETS_JSON = stringPreferencesKey("custom_mix_presets_json")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val TRACK_PLAY_STATS_JSON = stringPreferencesKey("track_play_stats_json")
        val MUSIC_TIME_JSON = stringPreferencesKey("daily_music_time_json")
        val MUSIC_SECONDS_REMAINDER = intPreferencesKey("music_seconds_remainder")
    }

    companion object {
        private const val TAG = "AppSettingsRepository"

        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: AppSettingsRepository? = null

        fun getInstance(context: Context): AppSettingsRepository {
            return instance ?: synchronized(this) {
                instance ?: AppSettingsRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    private val importedTracksFile = File(context.filesDir, "imported_tracks.json")
    private val cachedDeviceTracksFile = File(context.filesDir, "cached_device_tracks.json")
    private val fileWriteMutex = Mutex()
    private val cachedTracksMutex = Mutex()
    private val importedTracksFlow = MutableStateFlow<List<AudioTrackItem>>(emptyList())
    @Volatile
    private var importedFileLoaded = false
    @Volatile
    private var legacyMigrationChecked = false

    val preferencesFlow: Flow<AppPreferences> = combine(
        context.dataStore.data,
        importedTracksFlow
    ) { prefs, _ ->
        if (!importedFileLoaded || !legacyMigrationChecked) {
            runCatching {
                fileWriteMutex.withLock {
                    withContext(Dispatchers.IO) {
                        if (!importedFileLoaded) {
                            importedFileLoaded = true
                            val loaded = loadImportedTracksFromFile()
                            if (loaded.isNotEmpty() && importedTracksFlow.value != loaded) {
                                importedTracksFlow.value = loaded
                            }
                        }
                        if (!legacyMigrationChecked) {
                            legacyMigrationChecked = true
                            val legacyJson = prefs[Keys.IMPORTED_TRACKS_JSON]
                            if (!legacyJson.isNullOrBlank() && legacyJson != "[]" && importedTracksFlow.value.isEmpty()) {
                                val migrated = decodeTracks(legacyJson)
                                if (migrated.isNotEmpty()) {
                                    writeImportedTracksFileSync(migrated)
                                    importedTracksFlow.value = migrated
                                }
                            }
                        }
                    }
                }
            }
        }
        val resolvedImportedTracks = importedTracksFlow.value

        val rawThickness = prefs[Keys.SLIDER_THICKNESS] ?: 6f
        val normalizedThickness = when (rawThickness) {
            5f -> 6f
            7f -> 8f
            else -> rawThickness
        }
        val reverbPreset = ReverbPreset.fromLabel(prefs[Keys.GLOBAL_REVERB_PRESET] ?: "Room")

        AppPreferences(
            sliderThicknessDp = normalizedThickness,
            dspQualityMode = DspQualityMode.fromName(prefs[Keys.DSP_QUALITY_MODE] ?: ""),
            preserveFormants = prefs[Keys.PRESERVE_FORMANTS] ?: true,
            rememberPerTrackEffects = prefs[Keys.REMEMBER_PER_TRACK] ?: false,
            linkTempoAndPitch = prefs[Keys.LINK_TEMPO_PITCH] ?: false,
            seekStepSeconds = prefs[Keys.SEEK_STEP_SECONDS] ?: 3,
            pitchStepSemitones = prefs[Keys.PITCH_STEP_SEMITONES] ?: 0.10f,
            backgroundPlaybackEnabled = prefs[Keys.BACKGROUND_PLAYBACK] ?: true,
            pauseOnHeadsetUnplug = prefs[Keys.PAUSE_ON_UNPLUG] ?: true,
            ignoreAudioFocus = prefs[Keys.IGNORE_AUDIO_FOCUS] ?: false,
            autoDetectNewSongs = prefs[Keys.AUTO_DETECT_SONGS] ?: true,
            musicFilesOnly = prefs[Keys.MUSIC_FILES_ONLY] ?: false,
            minTrackDurationSec = prefs[Keys.MIN_DURATION_SEC] ?: 1,
            sortOrder = SortOrder.fromName(prefs[Keys.SORT_ORDER] ?: ""),
            accentTheme = AppAccentTheme.fromName(prefs[Keys.ACCENT_THEME] ?: ""),
            globalTempoPercent = prefs[Keys.GLOBAL_TEMPO] ?: 100f,
            globalPitchSemitones = prefs[Keys.GLOBAL_PITCH] ?: 0f,
            globalPitchCents = prefs[Keys.GLOBAL_PITCH_CENTS] ?: 0,
            globalReverbEnabled = prefs[Keys.GLOBAL_REVERB_ENABLED] ?: false,
            globalReverbPreset = reverbPreset,
            globalReverbWetMix = prefs[Keys.GLOBAL_REVERB_WET] ?: reverbPreset.wetMix,
            globalReverbDryMix = prefs[Keys.GLOBAL_REVERB_DRY] ?: reverbPreset.dryMix,
            globalReverbRoomSize = prefs[Keys.GLOBAL_REVERB_ROOM] ?: reverbPreset.roomSize,
            equalizer = decodeEqualizer(prefs[Keys.EQUALIZER_JSON]),
            hiddenTrackIds = decodeStringSet(prefs[Keys.HIDDEN_TRACK_IDS_JSON]),
            importedTracks = resolvedImportedTracks,
            playlists = decodePlaylists(prefs[Keys.PLAYLISTS_JSON] ?: "[]"),
            trackPresets = decodeTrackPresets(prefs[Keys.TRACK_PRESETS_JSON] ?: "{}"),
            customMixPresets = decodeCustomMixPresets(prefs[Keys.CUSTOM_MIX_PRESETS_JSON] ?: "[]"),
            crossfadeSeconds = (prefs[Keys.CROSSFADE_SECONDS] ?: 0).coerceIn(0, 10),
            trackPlayStats = decodeTrackPlayStats(prefs[Keys.TRACK_PLAY_STATS_JSON] ?: "{}"),
            dailyMusicMinutes = decodeIntMap(prefs[Keys.MUSIC_TIME_JSON]),
            lastTrackId = prefs[Keys.LAST_TRACK_ID] ?: "",
            lastTrackUri = prefs[Keys.LAST_TRACK_URI] ?: "",
            lastPositionMs = (prefs[Keys.LAST_POSITION_MS] ?: 0L).coerceAtLeast(0L),
            lastQueueIds = decodeStringList(prefs[Keys.LAST_QUEUE_IDS_JSON]),
            lastCustomQueue = prefs[Keys.LAST_CUSTOM_QUEUE] ?: false,
            lastRepeatMode = RepeatModeState.fromName(prefs[Keys.LAST_REPEAT_MODE] ?: ""),
            lastShuffleEnabled = prefs[Keys.LAST_SHUFFLE] ?: false,
            lastShuffleOrderIds = decodeStringList(prefs[Keys.LAST_SHUFFLE_ORDER_IDS_JSON]),
            lastShuffleHistoryIds = decodeStringList(prefs[Keys.LAST_SHUFFLE_HISTORY_IDS_JSON])
        )
    }.catch { e ->
        if (e is CancellationException) throw e
        emit(AppPreferences())
    }

    val dailyMusicMinutesFlow: Flow<Map<String, Int>> = context.dataStore.data
        .catch { e ->
            if (e is CancellationException) throw e
            emit(androidx.datastore.preferences.core.emptyPreferences())
        }
        .map { prefs -> decodeIntMap(prefs[Keys.MUSIC_TIME_JSON]) }
        .catch { e ->
            if (e is CancellationException) throw e
            emit(emptyMap())
        }

    suspend fun setSliderThickness(dp: Float) {
        context.dataStore.edit { it[Keys.SLIDER_THICKNESS] = dp }
    }

    suspend fun setDspQualityMode(mode: DspQualityMode) {
        context.dataStore.edit { it[Keys.DSP_QUALITY_MODE] = mode.name }
    }

    suspend fun setPreserveFormants(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PRESERVE_FORMANTS] = enabled }
    }

    suspend fun setRememberPerTrackEffects(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REMEMBER_PER_TRACK] = enabled }
    }

    suspend fun setLinkTempoAndPitch(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LINK_TEMPO_PITCH] = enabled }
    }

    suspend fun setSeekStepSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.SEEK_STEP_SECONDS] = seconds }
    }

    suspend fun setPitchStepSemitones(step: Float) {
        context.dataStore.edit { it[Keys.PITCH_STEP_SEMITONES] = step }
    }

    suspend fun setBackgroundPlaybackEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_PLAYBACK] = enabled }
    }

    suspend fun setPauseOnHeadsetUnplug(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PAUSE_ON_UNPLUG] = enabled }
    }

    suspend fun setIgnoreAudioFocus(enabled: Boolean) {
        context.dataStore.edit { it[Keys.IGNORE_AUDIO_FOCUS] = enabled }
    }

    suspend fun setAutoDetectNewSongs(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_DETECT_SONGS] = enabled }
    }

    suspend fun setMusicFilesOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MUSIC_FILES_ONLY] = enabled }
    }

    suspend fun setMinTrackDurationSec(sec: Int) {
        context.dataStore.edit { it[Keys.MIN_DURATION_SEC] = sec }
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.dataStore.edit { it[Keys.SORT_ORDER] = order.name }
    }

    suspend fun setAccentTheme(theme: AppAccentTheme) {
        context.dataStore.edit { it[Keys.ACCENT_THEME] = theme.name }
    }

    suspend fun ensureCleanDspDefaultsOnce() {
        context.dataStore.edit { prefs ->
            if (prefs[Keys.DSP_DEFAULTS_V2_APPLIED] != true) {
                prefs[Keys.GLOBAL_TEMPO] = 100f
                prefs[Keys.GLOBAL_PITCH] = 0f
                prefs[Keys.GLOBAL_REVERB_ENABLED] = false
                prefs[Keys.GLOBAL_REVERB_PRESET] = ReverbPreset.ROOM.label
                prefs[Keys.GLOBAL_REVERB_WET] = ReverbPreset.ROOM.wetMix
                prefs[Keys.GLOBAL_REVERB_DRY] = ReverbPreset.ROOM.dryMix
                prefs[Keys.GLOBAL_REVERB_ROOM] = ReverbPreset.ROOM.roomSize
                prefs[Keys.PRESERVE_FORMANTS] = true
                prefs[Keys.DSP_DEFAULTS_V2_APPLIED] = true
            }
            if (prefs[Keys.STUDIO_QUALITY_DEFAULT_V1] != true) {
                prefs[Keys.DSP_QUALITY_MODE] = DspQualityMode.HIGH_PRECISION.name
                prefs[Keys.STUDIO_QUALITY_DEFAULT_V1] = true
            }
        }
    }

    suspend fun hasSeededDemoTrack(): Boolean {
        return context.dataStore.data.first()[Keys.DEMO_TRACK_SEEDED_V1] == true
    }

    suspend fun markDemoTrackSeeded() {
        context.dataStore.edit { it[Keys.DEMO_TRACK_SEEDED_V1] = true }
    }

    suspend fun saveGlobalDsp(
        tempoPercent: Float,
        pitchSemitones: Float,
        reverbEnabled: Boolean,
        reverbPreset: ReverbPreset,
        reverbWetMix: Float = reverbPreset.wetMix,
        reverbDryMix: Float = reverbPreset.dryMix,
        reverbRoomSize: Float = reverbPreset.roomSize,
        equalizer: EqualizerSettings? = null,
        pitchCents: Int = 0
    ) {
        context.dataStore.edit {
            it[Keys.GLOBAL_TEMPO] = tempoPercent
            it[Keys.GLOBAL_PITCH] = pitchSemitones
            it[Keys.GLOBAL_PITCH_CENTS] = pitchCents.coerceIn(-50, 50)
            it[Keys.GLOBAL_REVERB_ENABLED] = reverbEnabled
            it[Keys.GLOBAL_REVERB_PRESET] = reverbPreset.label
            it[Keys.GLOBAL_REVERB_WET] = reverbWetMix
            it[Keys.GLOBAL_REVERB_DRY] = reverbDryMix
            it[Keys.GLOBAL_REVERB_ROOM] = reverbRoomSize
            if (equalizer != null) {
                it[Keys.EQUALIZER_JSON] = encodeEqualizer(equalizer).toString()
            }
        }
    }

    suspend fun saveHiddenTrackIds(ids: Set<String>) {
        context.dataStore.edit {
            it[Keys.HIDDEN_TRACK_IDS_JSON] = JSONArray(ids.toList()).toString()
        }
    }

    suspend fun saveImportedTracks(tracks: List<AudioTrackItem>) {
        val sanitized = tracks.map { track ->
            if (track.albumArtUri?.startsWith("content://media/external/audio/albumart") == true) {
                track.copy(albumArtUri = null)
            } else {
                track
            }
        }
        fileWriteMutex.withLock {
            withContext(Dispatchers.IO) {
                writeImportedTracksFileSync(sanitized)
            }
            importedTracksFlow.value = sanitized
            context.dataStore.edit {
                if (it.contains(Keys.IMPORTED_TRACKS_JSON)) {
                    it.remove(Keys.IMPORTED_TRACKS_JSON)
                }
            }
        }
    }

    suspend fun savePlaylists(playlists: List<PlaylistItem>) {
        context.dataStore.edit {
            it[Keys.PLAYLISTS_JSON] = encodePlaylists(playlists)
        }
    }

    suspend fun saveTrackPresets(presets: Map<String, TrackDspPreset>) {
        context.dataStore.edit {
            it[Keys.TRACK_PRESETS_JSON] = encodeTrackPresets(presets)
        }
    }

    suspend fun saveCustomMixPresets(presets: List<CustomEffectMixPreset>) {
        context.dataStore.edit {
            it[Keys.CUSTOM_MIX_PRESETS_JSON] = encodeCustomMixPresets(presets)
        }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        context.dataStore.edit {
            it[Keys.CROSSFADE_SECONDS] = seconds.coerceIn(0, 10)
        }
    }

    suspend fun recordTrackPlay(trackId: String, playedAtMs: Long = System.currentTimeMillis()) {
        if (trackId.isBlank()) return
        context.dataStore.edit { prefs ->
            val map = decodeTrackPlayStats(prefs[Keys.TRACK_PLAY_STATS_JSON]).toMutableMap()
            val prev = map[trackId]
            map[trackId] = TrackPlayStat(
                playCount = (prev?.playCount ?: 0) + 1,
                lastPlayedAtMs = playedAtMs
            )
            if (map.size > 1500) {
                val keepKeys = map.entries
                    .sortedByDescending { it.value.lastPlayedAtMs }
                    .take(1200)
                    .map { it.key }
                    .toSet()
                map.keys.retainAll(keepKeys)
            }
            prefs[Keys.TRACK_PLAY_STATS_JSON] = encodeTrackPlayStats(map)
        }
    }

    suspend fun addMusicListeningSeconds(seconds: Int) {
        if (seconds <= 0) return
        val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        context.dataStore.edit { prefs ->
            val totalSec = (prefs[Keys.MUSIC_SECONDS_REMAINDER] ?: 0) + seconds
            val fullMinutes = totalSec / 60
            prefs[Keys.MUSIC_SECONDS_REMAINDER] = totalSec % 60
            if (fullMinutes > 0) {
                val map = decodeIntMap(prefs[Keys.MUSIC_TIME_JSON]).toMutableMap()
                map[dayKey] = (map[dayKey] ?: 0) + fullMinutes
                if (map.size > 28) {
                    val keep = map.keys.sorted().takeLast(28).toSet()
                    map.keys.retainAll(keep)
                }
                prefs[Keys.MUSIC_TIME_JSON] = encodeIntMap(map)
            }
        }
    }

    suspend fun savePlaybackSession(
        trackId: String,
        trackUri: String,
        positionMs: Long,
        queueIds: List<String>,
        isCustomQueue: Boolean,
        repeatMode: RepeatModeState,
        shuffleEnabled: Boolean,
        shuffleOrderIds: List<String> = emptyList(),
        shuffleHistoryIds: List<String> = emptyList()
    ) {
        context.dataStore.edit {
            it[Keys.LAST_TRACK_ID] = trackId
            it[Keys.LAST_TRACK_URI] = trackUri
            it[Keys.LAST_POSITION_MS] = positionMs.coerceAtLeast(0L)
            it[Keys.LAST_QUEUE_IDS_JSON] = if (isCustomQueue && queueIds.isNotEmpty()) {
                JSONArray(queueIds.take(500)).toString()
            } else {
                "[]"
            }
            it[Keys.LAST_CUSTOM_QUEUE] = isCustomQueue && queueIds.isNotEmpty()
            it[Keys.LAST_REPEAT_MODE] = repeatMode.name
            it[Keys.LAST_SHUFFLE] = shuffleEnabled
            it[Keys.LAST_SHUFFLE_ORDER_IDS_JSON] = if (shuffleEnabled && shuffleOrderIds.isNotEmpty()) {
                JSONArray(shuffleOrderIds.take(500)).toString()
            } else {
                "[]"
            }
            it[Keys.LAST_SHUFFLE_HISTORY_IDS_JSON] = if (shuffleEnabled && shuffleHistoryIds.isNotEmpty()) {
                JSONArray(shuffleHistoryIds.takeLast(30)).toString()
            } else {
                "[]"
            }
        }
    }

    suspend fun loadCachedDeviceTracks(): List<AudioTrackItem> {
        return cachedTracksMutex.withLock {
            withContext(Dispatchers.IO) {
                try {
                    if (!cachedDeviceTracksFile.exists()) return@withContext emptyList()
                    decodeTracks(cachedDeviceTracksFile.readText(), defaultIsImported = false)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to read cached device tracks", t)
                    emptyList()
                }
            }
        }
    }

    suspend fun saveCachedDeviceTracks(tracks: List<AudioTrackItem>) {
        cachedTracksMutex.withLock {
            withContext(Dispatchers.IO) {
                try {
                    val encoded = encodeTracks(tracks)
                    val tmpFile = File(context.filesDir, "cached_device_tracks.json.tmp")
                    tmpFile.writeText(encoded)
                    if (!tmpFile.renameTo(cachedDeviceTracksFile)) {
                        cachedDeviceTracksFile.writeText(encoded)
                        tmpFile.delete()
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to save cached device tracks", t)
                }
            }
        }
    }

    private fun loadImportedTracksFromFile(): List<AudioTrackItem> {
        return try {
            if (!importedTracksFile.exists()) return emptyList()
            decodeTracks(importedTracksFile.readText(), defaultIsImported = true)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load imported tracks", t)
            emptyList()
        }
    }

    private fun writeImportedTracksFileSync(tracks: List<AudioTrackItem>) {
        try {
            val tmpFile = File(context.filesDir, "imported_tracks.json.tmp")
            tmpFile.writeText(encodeTracks(tracks))
            if (!tmpFile.renameTo(importedTracksFile)) {
                importedTracksFile.writeText(encodeTracks(tracks))
                tmpFile.delete()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to write imported tracks", t)
        }
    }

    private fun encodeEqualizer(eq: EqualizerSettings): JSONObject {
        return JSONObject().apply {
            put("enabled", eq.enabled)
            put("bands", JSONArray(eq.normalizedBands().map { it.toDouble() }))
            put("bassBoost", eq.bassBoostDb.toDouble())
            put("preamp", eq.preampDb.toDouble())
        }
    }

    private fun decodeEqualizer(json: String?): EqualizerSettings {
        if (json.isNullOrBlank()) return EqualizerSettings()
        return try {
            decodeEqualizerObject(JSONObject(json))
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode equalizer JSON", t)
            EqualizerSettings()
        }
    }

    private fun decodeEqualizerObject(o: JSONObject?): EqualizerSettings {
        if (o == null) return EqualizerSettings()
        val arr = o.optJSONArray("bands")
        val bands = List(5) { idx ->
            arr?.optDouble(idx, 0.0)?.toFloat()?.coerceIn(-12f, 12f) ?: 0f
        }
        return EqualizerSettings(
            enabled = o.optBoolean("enabled", false),
            bandGainsDb = bands,
            bassBoostDb = o.optDouble("bassBoost", 0.0).toFloat().coerceIn(0f, 9f),
            preampDb = o.optDouble("preamp", 0.0).toFloat().coerceIn(-12f, 6f)
        )
    }

    private fun decodeStringSet(json: String?): Set<String> {
        if (json.isNullOrBlank()) return emptySet()
        return try {
            val arr = JSONArray(json)
            buildSet(arr.length()) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode string set JSON", t)
            emptySet()
        }
    }

    private fun decodeStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode string list JSON", t)
            emptyList()
        }
    }

    private fun encodeTracks(tracks: List<AudioTrackItem>): String {
        val arr = JSONArray()
        tracks.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("artist", t.artist)
                put("album", t.album)
                put("folderName", t.folderName)
                if (t.folderPath.isNotBlank()) put("fp", t.folderPath)
                put("uri", t.uri)
                put("durationMs", t.durationMs)
                put("dateAddedSec", t.dateAddedSec)
                put("isImported", t.isImported)
                put("isExported", t.isExported)
                if (!t.albumArtUri.isNullOrBlank()) put("albumArtUri", t.albumArtUri)
                put("mimeType", t.mimeType)
                put("sizeBytes", t.sizeBytes)
            })
        }
        return arr.toString()
    }

    private fun decodeTracks(json: String, defaultIsImported: Boolean = true): List<AudioTrackItem> {
        return try {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val art = o.optString("albumArtUri", "")
                        .takeIf { it.isNotBlank() && !it.startsWith("content://media/external/audio/albumart") }
                    val folder = o.optString("folderName", "Imported")
                    val fp = o.optString("fp", "").ifBlank { folder }
                    add(
                        AudioTrackItem(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            artist = o.optString("artist", "Unknown Artist"),
                            album = o.optString("album", "Imported"),
                            folderName = folder,
                            uri = o.optString("uri"),
                            durationMs = o.optLong("durationMs", 0L),
                            dateAddedSec = o.optLong("dateAddedSec", 0L),
                            isImported = o.optBoolean("isImported", defaultIsImported),
                            isExported = o.optBoolean("isExported", false),
                            albumArtUri = art,
                            mimeType = o.optString("mimeType", ""),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            folderPath = fp
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode tracks JSON", t)
            emptyList()
        }
    }

    private fun encodePlaylists(playlists: List<PlaylistItem>): String {
        val arr = JSONArray()
        playlists.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("trackIds", JSONArray(p.trackIds))
            })
        }
        return arr.toString()
    }

    private fun decodePlaylists(json: String): List<PlaylistItem> {
        return try {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val idsArr = o.optJSONArray("trackIds") ?: JSONArray()
                    val ids = List(idsArr.length()) { idx -> idsArr.optString(idx) }
                    add(PlaylistItem(id = o.optString("id"), name = o.optString("name"), trackIds = ids))
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode playlists JSON", t)
            emptyList()
        }
    }

    private fun encodeTrackPresets(presets: Map<String, TrackDspPreset>): String {
        val root = JSONObject()
        presets.forEach { (k, v) ->
            root.put(k, JSONObject().apply {
                put("tempo", v.tempoPercent.toDouble())
                put("pitch", v.pitchSemitones.toDouble())
                put("reverb", v.reverbEnabled)
                put("preset", v.reverbPreset.label)
                put("wetMix", v.reverbWetMix.toDouble())
                put("dryMix", v.reverbDryMix.toDouble())
                put("roomSize", v.reverbRoomSize.toDouble())
                put("formants", v.preserveFormants)
                put("eq", encodeEqualizer(v.equalizer))
            })
        }
        return root.toString()
    }

    private fun decodeTrackPresets(json: String): Map<String, TrackDspPreset> {
        return try {
            val root = JSONObject(json)
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val o = root.getJSONObject(k)
                    val rp = ReverbPreset.fromLabel(o.optString("preset", "Room"))
                    put(
                        k,
                        TrackDspPreset(
                            tempoPercent = o.optDouble("tempo", 100.0).toFloat(),
                            pitchSemitones = o.optDouble("pitch", 0.0).toFloat(),
                            reverbEnabled = o.optBoolean("reverb", false),
                            reverbPreset = rp,
                            reverbWetMix = o.optDouble("wetMix", rp.wetMix.toDouble()).toFloat(),
                            reverbDryMix = o.optDouble("dryMix", rp.dryMix.toDouble()).toFloat(),
                            reverbRoomSize = o.optDouble("roomSize", rp.roomSize.toDouble()).toFloat(),
                            preserveFormants = o.optBoolean("formants", true),
                            equalizer = decodeEqualizerObject(o.optJSONObject("eq"))
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode track presets JSON", t)
            emptyMap()
        }
    }

    private fun encodeCustomMixPresets(presets: List<CustomEffectMixPreset>): String {
        val arr = JSONArray()
        presets.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("tempo", p.tempoPercent.toDouble())
                put("pitch", p.pitchSemitones.toDouble())
                put("link", p.linkTempoAndPitch)
                put("reverb", p.reverbEnabled)
                put("preset", p.reverbPreset.label)
                put("wetMix", p.reverbWetMix.toDouble())
                put("dryMix", p.reverbDryMix.toDouble())
                put("roomSize", p.reverbRoomSize.toDouble())
                put("formants", p.preserveFormants)
                put("eq", encodeEqualizer(p.equalizer))
            })
        }
        return arr.toString()
    }

    private fun decodeCustomMixPresets(json: String): List<CustomEffectMixPreset> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id")
                    val name = o.optString("name")
                    if (id.isNotBlank() && name.isNotBlank()) {
                        val rp = ReverbPreset.fromLabel(o.optString("preset", "Room"))
                        add(
                            CustomEffectMixPreset(
                                id = id,
                                name = name,
                                tempoPercent = o.optDouble("tempo", 100.0).toFloat(),
                                pitchSemitones = o.optDouble("pitch", 0.0).toFloat(),
                                linkTempoAndPitch = o.optBoolean("link", false),
                                reverbEnabled = o.optBoolean("reverb", false),
                                reverbPreset = rp,
                                reverbWetMix = o.optDouble("wetMix", rp.wetMix.toDouble()).toFloat(),
                                reverbDryMix = o.optDouble("dryMix", rp.dryMix.toDouble()).toFloat(),
                                reverbRoomSize = o.optDouble("roomSize", rp.roomSize.toDouble()).toFloat(),
                                preserveFormants = o.optBoolean("formants", true),
                                equalizer = decodeEqualizerObject(o.optJSONObject("eq"))
                            )
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode custom mix presets JSON", t)
            emptyList()
        }
    }

    private fun encodeTrackPlayStats(stats: Map<String, TrackPlayStat>): String {
        val root = JSONObject()
        stats.forEach { (id, stat) ->
            root.put(id, JSONObject().apply {
                put("c", stat.playCount)
                put("t", stat.lastPlayedAtMs)
            })
        }
        return root.toString()
    }

    private fun decodeTrackPlayStats(json: String?): Map<String, TrackPlayStat> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(json)
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val o = root.optJSONObject(k) ?: continue
                    put(
                        k,
                        TrackPlayStat(
                            playCount = o.optInt("c", 0).coerceAtLeast(0),
                            lastPlayedAtMs = o.optLong("t", 0L).coerceAtLeast(0L)
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode track play stats JSON", t)
            emptyMap()
        }
    }

    private fun decodeIntMap(json: String?): Map<String, Int> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val map = LinkedHashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optInt(k, 0)
            }
            map
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to decode int map JSON", t)
            emptyMap()
        }
    }

    private fun encodeIntMap(map: Map<String, Int>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }
}
