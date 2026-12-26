package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.audio.AudioExporter
import com.example.audio.DspEngineController
import com.example.audio.DspQualityMode
import com.example.audio.EmbeddedTrackBitmapLoader
import com.example.audio.EqPreset
import com.example.audio.EqualizerSettings
import com.example.audio.ExportConfig
import com.example.audio.PlaybackService
import com.example.audio.QuickEffectPreset
import com.example.audio.ReverbPreset
import com.example.data.AppAccentTheme
import com.example.data.AppPreferences
import com.example.data.AppSettingsRepository
import com.example.data.AudioTrackItem
import com.example.data.DeleteFileResult
import com.example.data.ExportFormat
import com.example.data.LibraryTab
import com.example.data.MediaLibraryScanner
import com.example.data.ParsedPlaylistBackup
import com.example.data.PlaybackProgress
import com.example.data.PlaylistBackupManager
import com.example.data.PlaylistItem
import com.example.data.RepeatModeState
import com.example.data.SortOrder
import com.example.data.TrackDspPreset
import com.example.ui.components.TrackArtworkLoader
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

@Immutable
data class PlaylistSummary(
    val playlist: PlaylistItem,
    val validTrackCount: Int
)

@Immutable
data class LibraryDisplayState(
    val searchedTracks: List<AudioTrackItem> = emptyList(),
    val playlistSummaries: List<PlaylistSummary> = emptyList(),
    val allPlaylistSummaries: List<PlaylistSummary> = emptyList(),
    val activePlaylistTracks: List<AudioTrackItem> = emptyList(),
    val albums: Map<String, List<AudioTrackItem>> = emptyMap(),
    val artists: Map<String, List<AudioTrackItem>> = emptyMap(),
    val folders: Map<String, List<AudioTrackItem>> = emptyMap()
)

private data class LibraryFilterKey(
    val allTracks: List<AudioTrackItem>,
    val searchQuery: String,
    val playlists: List<PlaylistItem>,
    val selectedPlaylistId: String?
)

@Immutable
data class MusicPlayerUiState(
    val allTracks: List<AudioTrackItem> = emptyList(),
    val hiddenTracks: List<AudioTrackItem> = emptyList(),
    val queue: List<AudioTrackItem> = emptyList(),
    val currentQueueIndex: Int = -1,
    val currentTrack: AudioTrackItem? = null,
    val isPlaying: Boolean = false,
    val tempoPercent: Float = 100f,
    val pitchSemitones: Float = 0f,
    val linkTempoAndPitch: Boolean = false,
    val reverbEnabled: Boolean = false,
    val reverbPreset: ReverbPreset = ReverbPreset.ROOM,
    val reverbWetMix: Float = ReverbPreset.ROOM.wetMix,
    val reverbDryMix: Float = ReverbPreset.ROOM.dryMix,
    val reverbRoomSize: Float = ReverbPreset.ROOM.roomSize,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val preserveFormants: Boolean = true,
    val activeQuickPreset: QuickEffectPreset? = QuickEffectPreset.DEFAULT,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val shuffleEnabled: Boolean = false,
    val shuffleOrderIndices: List<Int> = emptyList(),
    val activeTab: LibraryTab = LibraryTab.SONGS,
    val searchVisible: Boolean = false,
    val searchQuery: String = "",
    val selectedGroupFilter: String? = null,
    val selectedPlaylistId: String? = null,
    val playlists: List<PlaylistItem> = emptyList(),
    val favoriteTrackIds: Set<String> = emptySet(),
    val sliderThicknessDp: Float = 6f,
    val dspQualityMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END,
    val rememberPerTrackEffects: Boolean = false,
    val seekStepSeconds: Int = 10,
    val pitchStepSemitones: Float = 0.10f,
    val backgroundPlaybackEnabled: Boolean = true,
    val pauseOnHeadsetUnplug: Boolean = true,
    val ignoreAudioFocus: Boolean = false,
    val autoDetectNewSongs: Boolean = true,
    val musicFilesOnly: Boolean = false,
    val minTrackDurationSec: Int = 1,
    val sortOrder: SortOrder = SortOrder.DATE_NEWEST,
    val accentTheme: AppAccentTheme = AppAccentTheme.CRIMSON_NEON,
    val sleepTimerRemainingSec: Int = 0,
    val sleepTimerSelectedMinutes: Int = 0,
    val hasAudioPermission: Boolean = false,
    val isScanning: Boolean = false,
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val exportTrackTitle: String = "",
    val toastMessage: String? = null,
    val toastIsError: Boolean = false
) {
    val nextTrack: AudioTrackItem?
        get() {
            if (queue.isEmpty() || currentQueueIndex < 0) return null
            if (repeatMode == RepeatModeState.ONE) return queue.getOrNull(currentQueueIndex)
            if (shuffleEnabled && shuffleOrderIndices.size == queue.size) {
                val pos = shuffleOrderIndices.indexOf(currentQueueIndex)
                if (pos >= 0) {
                    val nextPos = pos + 1
                    return when {
                        nextPos < shuffleOrderIndices.size -> queue.getOrNull(shuffleOrderIndices[nextPos])
                        repeatMode == RepeatModeState.ALL -> queue.getOrNull(shuffleOrderIndices.first())
                        else -> null
                    }
                }
            }
            if (shuffleEnabled) return null
            return when (repeatMode) {
                RepeatModeState.ONE -> queue.getOrNull(currentQueueIndex)
                RepeatModeState.OFF -> queue.getOrNull(currentQueueIndex + 1)
                RepeatModeState.ALL -> {
                    if (queue.size == 1) queue.first()
                    else queue[(currentQueueIndex + 1) % queue.size]
                }
            }
        }

    fun isFavorite(trackId: String): Boolean = trackId in favoriteTrackIds
}

class MusicPlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppSettingsRepository.getInstance(application)
    private val scanner = MediaLibraryScanner(application)
    private val audioExporter = AudioExporter(application)

    private val _uiState = MutableStateFlow(MusicPlayerUiState())
    val uiState: StateFlow<MusicPlayerUiState> = _uiState.asStateFlow()

    private val _pendingDeleteConsent = MutableStateFlow<IntentSender?>(null)
    val pendingDeleteConsent: StateFlow<IntentSender?> = _pendingDeleteConsent.asStateFlow()

    val libraryDisplayState: StateFlow<LibraryDisplayState> = _uiState
        .map { state ->
            LibraryFilterKey(
                allTracks = state.allTracks,
                searchQuery = state.searchQuery,
                playlists = state.playlists,
                selectedPlaylistId = state.selectedPlaylistId
            )
        }
        .distinctUntilChanged()
        .map { key -> computeLibraryDisplayState(key) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryDisplayState())

    // Isolated high-frequency playback progress stream so timer ticks never recompose Library/Controls
    private val _progressState = MutableStateFlow(PlaybackProgress())
    val progressState: StateFlow<PlaybackProgress> = _progressState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private var positionJob: Job? = null
    private var toastJob: Job? = null
    private var saveDspJob: Job? = null
    private var exportJob: Job? = null
    private var rebuildJob: Job? = null
    private var refreshJob: Job? = null
    private var mediaObserverDebounceJob: Job? = null
    private var mediaStoreObserver: ContentObserver? = null
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var pendingSeekPositionMs: Long = 0L
    private var pendingSeekTimestampMs: Long = 0L
    private var isCustomQueue: Boolean = false
    private var pendingQueueAndIndex: Triple<List<AudioTrackItem>, Int, Long>? = null
    private var pendingDeleteTrack: AudioTrackItem? = null
    private var deviceTracksCache: List<AudioTrackItem> = emptyList()
    private var exportedTracksCache: List<AudioTrackItem> = emptyList()
    private var latestPrefs = AppPreferences()
    private val latestTrackPresets = ConcurrentHashMap<String, TrackDspPreset>()
    private var hasPrunedDeadImports = false
    @Volatile
    private var initialPrefsLoaded = false
    @Volatile
    private var hasRestoredInitialSession = false
    @Volatile
    private var userInitiatedPlaybackOrSelection = false
    @Volatile
    private var lastPersistedSessionAtMs = 0L
    @Volatile
    private var suppressNextTransitionPresetSync = false
    private var consecutivePlaybackErrors = 0

    private fun resolveKnownDurationMs(controller: Player? = mediaController): Long {
        val controllerDur = controller?.duration?.takeIf { it > 0L } ?: 0L
        val progressDur = _progressState.value.durationMs.takeIf { it > 0L } ?: 0L
        val trackDur = _uiState.value.currentTrack?.durationMs?.takeIf { it > 0L } ?: 0L
        return maxOf(controllerDur, progressDur, trackDur)
    }

    private fun propagateDiscoveredDuration(durationMs: Long) {
        if (durationMs <= 0L) return
        val active = _uiState.value.currentTrack ?: return
        if (active.durationMs > 0L) return
        val trackId = active.id
        deviceTracksCache = deviceTracksCache.map {
            if (it.id == trackId && it.durationMs <= 0L) it.copy(durationMs = durationMs) else it
        }
        exportedTracksCache = exportedTracksCache.map {
            if (it.id == trackId && it.durationMs <= 0L) it.copy(durationMs = durationMs) else it
        }
        _uiState.update { state ->
            val curr = state.currentTrack
            if (curr == null || curr.id != trackId || curr.durationMs > 0L) state
            else {
                val updated = curr.copy(durationMs = durationMs)
                state.copy(
                    currentTrack = updated,
                    queue = state.queue.map { if (it.id == updated.id && it.durationMs <= 0L) updated else it },
                    allTracks = state.allTracks.map { if (it.id == updated.id && it.durationMs <= 0L) updated else it }
                )
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                consecutivePlaybackErrors = 0
                startPositionPolling()
            } else {
                stopPositionPolling()
                mediaController?.let { p ->
                    val dur = resolveKnownDurationMs(p)
                    propagateDiscoveredDuration(p.duration)
                    _progressState.value = PlaybackProgress(
                        positionMs = p.currentPosition.coerceAtLeast(0L),
                        durationMs = dur
                    )
                }
                persistCurrentSessionNow()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            pendingSeekTimestampMs = 0L
            syncCurrentItemFromPlayer()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            val p = mediaController ?: return
            val dur = resolveKnownDurationMs(p)
            propagateDiscoveredDuration(p.duration)
            _progressState.value = PlaybackProgress(
                positionMs = newPosition.positionMs.coerceAtLeast(0L),
                durationMs = dur
            )
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = mediaController ?: return
            val dur = resolveKnownDurationMs(p)
            propagateDiscoveredDuration(p.duration)
            _progressState.value = PlaybackProgress(
                positionMs = p.currentPosition.coerceAtLeast(0L),
                durationMs = dur
            )
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatModeState.ONE
                Player.REPEAT_MODE_OFF -> RepeatModeState.OFF
                else -> RepeatModeState.ALL
            }
            _uiState.update { it.copy(repeatMode = mapped) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _uiState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onPlayerError(error: PlaybackException) {
            stopPositionPolling()
            val friendlyReason = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Song file not found"
                PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "Permission denied for song"
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Audio format not supported"
                else -> "Couldn't play this song"
            }
            val state = _uiState.value
            val controller = mediaController
            if (controller != null && state.queue.size > 1 && consecutivePlaybackErrors < state.queue.size - 1) {
                consecutivePlaybackErrors++
                val nextIndex = if (controller.hasNextMediaItem()) {
                    controller.nextMediaItemIndex
                } else {
                    (state.currentQueueIndex + 1) % state.queue.size
                }
                showBanner("$friendlyReason — skipping to next")
                if (nextIndex in state.queue.indices) {
                    controller.seekToDefaultPosition(nextIndex)
                    controller.prepare()
                    controller.play()
                    return
                }
            }
            consecutivePlaybackErrors = 0
            _uiState.update { it.copy(isPlaying = false) }
            showError("$friendlyReason. Please try another song.")
        }
    }

    init {
        viewModelScope.launch {
            repo.ensureCleanDspDefaultsOnce()
            val initial = repo.preferencesFlow.first()
            latestPrefs = initial
            initialPrefsLoaded = true
            isCustomQueue = initial.lastCustomQueue
            latestTrackPresets.clear()
            latestTrackPresets.putAll(initial.trackPresets)

            DspEngineController.hasInitializedFromPrefs = true
            DspEngineController.updateQualityMode(initial.dspQualityMode)
            DspEngineController.updatePreserveFormants(initial.preserveFormants)
            DspEngineController.updateTempoAndPitch(initial.globalTempoPercent, initial.globalPitchSemitones)
            DspEngineController.updateReverb(
                enabled = initial.globalReverbEnabled,
                preset = initial.globalReverbPreset,
                wetMix = initial.globalReverbWetMix,
                dryMix = initial.globalReverbDryMix,
                roomSize = initial.globalReverbRoomSize
            )
            DspEngineController.updateEqualizer(initial.equalizer)
            DspEngineController.updateBackgroundPlaybackEnabled(initial.backgroundPlaybackEnabled)
            DspEngineController.updatePauseOnHeadsetUnplug(initial.pauseOnHeadsetUnplug)
            DspEngineController.updateIgnoreAudioFocus(initial.ignoreAudioFocus)

            _uiState.update {
                it.copy(
                    tempoPercent = initial.globalTempoPercent,
                    pitchSemitones = initial.globalPitchSemitones,
                    linkTempoAndPitch = initial.linkTempoAndPitch,
                    reverbEnabled = initial.globalReverbEnabled,
                    reverbPreset = initial.globalReverbPreset,
                    reverbWetMix = initial.globalReverbWetMix,
                    reverbDryMix = initial.globalReverbDryMix,
                    reverbRoomSize = initial.globalReverbRoomSize,
                    equalizer = initial.equalizer,
                    preserveFormants = initial.preserveFormants,
                    activeQuickPreset = resolveMatchingQuickPreset(
                        tempo = initial.globalTempoPercent,
                        pitch = initial.globalPitchSemitones,
                        reverbEnabled = initial.globalReverbEnabled,
                        reverbPreset = initial.globalReverbPreset,
                        wetMix = initial.globalReverbWetMix,
                        dryMix = initial.globalReverbDryMix,
                        roomSize = initial.globalReverbRoomSize
                    ),
                    repeatMode = initial.lastRepeatMode,
                    shuffleEnabled = initial.lastShuffleEnabled,
                    sliderThicknessDp = initial.sliderThicknessDp,
                    dspQualityMode = initial.dspQualityMode,
                    rememberPerTrackEffects = initial.rememberPerTrackEffects,
                    seekStepSeconds = initial.seekStepSeconds,
                    pitchStepSemitones = initial.pitchStepSemitones,
                    backgroundPlaybackEnabled = initial.backgroundPlaybackEnabled,
                    pauseOnHeadsetUnplug = initial.pauseOnHeadsetUnplug,
                    ignoreAudioFocus = initial.ignoreAudioFocus,
                    autoDetectNewSongs = initial.autoDetectNewSongs,
                    musicFilesOnly = initial.musicFilesOnly,
                    minTrackDurationSec = initial.minTrackDurationSec,
                    sortOrder = initial.sortOrder,
                    accentTheme = initial.accentTheme,
                    playlists = ensureFavoritesPlaylist(initial.playlists),
                    favoriteTrackIds = ensureFavoritesPlaylist(initial.playlists)
                        .firstOrNull { it.isFavorites }?.trackIds?.toSet().orEmpty()
                )
            }
            refreshLibrary(hasPermission = _uiState.value.hasAudioPermission, showScanBar = true)

            repo.preferencesFlow.collect { prefs ->
                val minDurChanged = prefs.minTrackDurationSec != latestPrefs.minTrackDurationSec
                val musicOnlyChanged = prefs.musicFilesOnly != latestPrefs.musicFilesOnly
                val autoDetectChanged = prefs.autoDetectNewSongs != latestPrefs.autoDetectNewSongs
                val libraryAffectingChanged =
                    prefs.sortOrder != latestPrefs.sortOrder ||
                        prefs.hiddenTrackIds != latestPrefs.hiddenTrackIds ||
                        prefs.importedTracks != latestPrefs.importedTracks
                latestPrefs = prefs
                DspEngineController.updateBackgroundPlaybackEnabled(prefs.backgroundPlaybackEnabled)
                DspEngineController.updatePauseOnHeadsetUnplug(prefs.pauseOnHeadsetUnplug)
                DspEngineController.updateIgnoreAudioFocus(prefs.ignoreAudioFocus)

                _uiState.update {
                    it.copy(
                        sliderThicknessDp = prefs.sliderThicknessDp,
                        dspQualityMode = prefs.dspQualityMode,
                        preserveFormants = prefs.preserveFormants,
                        rememberPerTrackEffects = prefs.rememberPerTrackEffects,
                        linkTempoAndPitch = prefs.linkTempoAndPitch,
                        seekStepSeconds = prefs.seekStepSeconds,
                        pitchStepSemitones = prefs.pitchStepSemitones,
                        backgroundPlaybackEnabled = prefs.backgroundPlaybackEnabled,
                        pauseOnHeadsetUnplug = prefs.pauseOnHeadsetUnplug,
                        ignoreAudioFocus = prefs.ignoreAudioFocus,
                        autoDetectNewSongs = prefs.autoDetectNewSongs,
                        musicFilesOnly = prefs.musicFilesOnly,
                        minTrackDurationSec = prefs.minTrackDurationSec,
                        sortOrder = prefs.sortOrder,
                        accentTheme = prefs.accentTheme,
                        playlists = ensureFavoritesPlaylist(prefs.playlists),
                        favoriteTrackIds = ensureFavoritesPlaylist(prefs.playlists)
                            .firstOrNull { it.isFavorites }?.trackIds?.toSet().orEmpty()
                    )
                }
                if (autoDetectChanged) {
                    updateMediaStoreObserver()
                }
                if ((minDurChanged || musicOnlyChanged) && _uiState.value.hasAudioPermission) {
                    refreshLibrary(hasPermission = true, showScanBar = true)
                } else if (libraryAffectingChanged) {
                    rebuildAllTracksList()
                }
            }
        }
        viewModelScope.launch {
            DspEngineController.sleepTimerRemainingSec.collect { rem ->
                _uiState.update { it.copy(sleepTimerRemainingSec = rem) }
            }
        }
        viewModelScope.launch {
            DspEngineController.sleepTimerSelectedMinutes.collect { mins ->
                _uiState.update { it.copy(sleepTimerSelectedMinutes = mins) }
            }
        }
        viewModelScope.launch {
            DspEngineController.shuffleOrderIndices.collect { order ->
                _uiState.update { it.copy(shuffleOrderIndices = order) }
            }
        }
        viewModelScope.launch {
            DspEngineController.sleepTimerFinishedEvent.collect { ts ->
                if (ts > 0L) {
                    showToast("Sleep timer paused playback")
                }
            }
        }
        connectMediaController()
    }

    private fun ensureFavoritesPlaylist(playlists: List<PlaylistItem>): List<PlaylistItem> {
        val existingFav = playlists.firstOrNull { it.isFavorites }
        val others = playlists.filterNot { it.isFavorites }
        val fav = existingFav?.copy(name = PlaylistItem.FAVORITES_NAME)
            ?: PlaylistItem.createFavorites()
        return listOf(fav) + others
    }

    private fun resolveMatchingQuickPreset(
        tempo: Float,
        pitch: Float,
        reverbEnabled: Boolean,
        reverbPreset: ReverbPreset,
        wetMix: Float,
        dryMix: Float,
        roomSize: Float
    ): QuickEffectPreset? {
        return QuickEffectPreset.entries.firstOrNull { p ->
            abs(tempo - p.tempoPercent) < 0.5f &&
                abs(pitch - p.pitchSemitones) < 0.05f &&
                reverbEnabled == p.reverbEnabled &&
                (!reverbEnabled || (
                    reverbPreset == p.reverbPreset &&
                        abs(wetMix - p.reverbWetMix) < 0.02f &&
                        abs(dryMix - p.reverbDryMix) < 0.02f &&
                        abs(roomSize - p.reverbRoomSize) < 0.02f
                    ))
        }
    }

    private fun computeLibraryDisplayState(key: LibraryFilterKey): LibraryDisplayState {
        val query = key.searchQuery.trim().lowercase()
        val tracksById = HashMap<String, AudioTrackItem>(key.allTracks.size * 2)
        key.allTracks.forEach { tracksById[it.id] = it }

        val searched = if (query.isEmpty()) {
            key.allTracks
        } else {
            key.allTracks.filter {
                it.title.lowercase().contains(query) ||
                    it.artist.lowercase().contains(query) ||
                    it.album.lowercase().contains(query) ||
                    it.folderName.lowercase().contains(query)
            }
        }

        val orderedPlaylists = ensureFavoritesPlaylist(key.playlists)
        val allSummaries = orderedPlaylists.map { pl ->
            val validCount = pl.trackIds.count { tracksById.containsKey(it) }
            PlaylistSummary(playlist = pl, validTrackCount = validCount)
        }

        val summaries = if (query.isEmpty()) {
            allSummaries
        } else {
            allSummaries.filter { it.playlist.name.lowercase().contains(query) }
        }

        val activePlaylist = key.playlists.firstOrNull { it.id == key.selectedPlaylistId }
        val activePlaylistTracks = if (activePlaylist != null) {
            val raw = activePlaylist.trackIds.mapNotNull { tracksById[it] }
            if (query.isEmpty()) raw else raw.filter {
                it.title.lowercase().contains(query) ||
                    it.artist.lowercase().contains(query) ||
                    it.album.lowercase().contains(query)
            }
        } else emptyList()

        return LibraryDisplayState(
            searchedTracks = searched,
            playlistSummaries = summaries,
            allPlaylistSummaries = allSummaries,
            activePlaylistTracks = activePlaylistTracks,
            albums = searched.groupBy { it.album }.toSortedMap(String.CASE_INSENSITIVE_ORDER),
            artists = searched.groupBy { it.artist }.toSortedMap(String.CASE_INSENSITIVE_ORDER),
            folders = searched.groupBy { it.folderName }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        )
    }

    private fun connectMediaController() {
        val context = getApplication<Application>()
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                val controller = future.get()
                mediaController = controller
                controller.addListener(playerListener)

                if (controller.mediaItemCount > 0) {
                    val tracksById = _uiState.value.allTracks.associateBy { it.id }
                    val reconstructed = buildList(controller.mediaItemCount) {
                        for (i in 0 until controller.mediaItemCount) {
                            val item = controller.getMediaItemAt(i)
                            val existing = tracksById[item.mediaId]
                            if (existing != null) {
                                add(existing)
                            } else {
                                val meta = item.mediaMetadata
                                val uriStr = item.localConfiguration?.uri?.toString().orEmpty()
                                val itemDur = if (i == controller.currentMediaItemIndex) {
                                    controller.duration.takeIf { it > 0L } ?: 0L
                                } else 0L
                                add(
                                    AudioTrackItem(
                                        id = item.mediaId.ifBlank { "bg_$i" },
                                        title = meta.title?.toString()?.takeIf { it.isNotBlank() } ?: "Audio Track",
                                        artist = meta.artist?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
                                        album = meta.albumTitle?.toString()?.takeIf { it.isNotBlank() } ?: "Music",
                                        folderName = "Music",
                                        uri = uriStr,
                                        durationMs = itemDur,
                                        albumArtUri = null
                                    )
                                )
                            }
                        }
                    }
                    val activeIdx = controller.currentMediaItemIndex.coerceIn(0, (reconstructed.size - 1).coerceAtLeast(0))
                    val activeTrack = reconstructed.getOrNull(activeIdx)
                    val repeat = when (controller.repeatMode) {
                        Player.REPEAT_MODE_ONE -> RepeatModeState.ONE
                        Player.REPEAT_MODE_OFF -> RepeatModeState.OFF
                        else -> RepeatModeState.ALL
                    }
                    if (controller.shuffleModeEnabled) {
                        DspEngineController.ensureShuffleOrderSize(reconstructed.size, activeIdx)
                    }
                    isCustomQueue = true
                    _uiState.update {
                        it.copy(
                            queue = reconstructed,
                            currentQueueIndex = activeIdx,
                            currentTrack = activeTrack,
                            isPlaying = controller.isPlaying,
                            repeatMode = repeat,
                            shuffleEnabled = controller.shuffleModeEnabled,
                            shuffleOrderIndices = DspEngineController.shuffleOrderIndices.value,
                            tempoPercent = DspEngineController.currentTempoPercent,
                            pitchSemitones = DspEngineController.currentPitchSemitones,
                            reverbEnabled = DspEngineController.currentReverbEnabled,
                            reverbPreset = DspEngineController.currentReverbPreset,
                            reverbWetMix = DspEngineController.currentReverbWetMix,
                            reverbDryMix = DspEngineController.currentReverbDryMix,
                            reverbRoomSize = DspEngineController.currentReverbRoomSize,
                            equalizer = DspEngineController.currentEqualizerSettings,
                            preserveFormants = DspEngineController.currentPreserveFormants,
                            activeQuickPreset = resolveMatchingQuickPreset(
                                tempo = DspEngineController.currentTempoPercent,
                                pitch = DspEngineController.currentPitchSemitones,
                                reverbEnabled = DspEngineController.currentReverbEnabled,
                                reverbPreset = DspEngineController.currentReverbPreset,
                                wetMix = DspEngineController.currentReverbWetMix,
                                dryMix = DspEngineController.currentReverbDryMix,
                                roomSize = DspEngineController.currentReverbRoomSize
                            )
                        )
                    }
                    val dur = controller.duration.takeIf { it > 0L } ?: activeTrack?.durationMs ?: 0L
                    _progressState.value = PlaybackProgress(
                        positionMs = controller.currentPosition.coerceAtLeast(0L),
                        durationMs = dur
                    )
                    if (controller.isPlaying) {
                        startPositionPolling()
                    }
                } else {
                    val pending = pendingQueueAndIndex
                    pendingQueueAndIndex = null
                    controller.repeatMode = when (_uiState.value.repeatMode) {
                        RepeatModeState.ALL -> Player.REPEAT_MODE_ALL
                        RepeatModeState.ONE -> Player.REPEAT_MODE_ONE
                        RepeatModeState.OFF -> Player.REPEAT_MODE_OFF
                    }
                    controller.shuffleModeEnabled = _uiState.value.shuffleEnabled
                    applyDspToPlayer()
                    if (pending != null) {
                        setQueueAndPlay(pending.first, pending.second, pending.third)
                    } else {
                        val s = _uiState.value
                        if (s.queue.isNotEmpty() && s.currentTrack != null && s.currentQueueIndex in s.queue.indices) {
                            stageQueuePaused(
                                controller = controller,
                                queueList = s.queue,
                                startIndex = s.currentQueueIndex,
                                resumePositionMs = _progressState.value.positionMs.coerceAtLeast(0L),
                                savedShuffleOrderIds = latestPrefs.lastShuffleOrderIds
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
                showError("Unable to connect audio playback service")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun stageQueuePaused(
        controller: MediaController,
        queueList: List<AudioTrackItem>,
        startIndex: Int,
        resumePositionMs: Long,
        savedShuffleOrderIds: List<String> = emptyList()
    ) {
        if (queueList.isEmpty() || startIndex !in queueList.indices) return
        suppressNextTransitionPresetSync = true
        val mediaItems = queueList.map { it.toMediaItem() }
        controller.setMediaItems(mediaItems, startIndex, resumePositionMs.coerceAtLeast(0L))
        if (controller.shuffleModeEnabled) {
            val restoredOrder = resolveSavedShuffleOrder(
                queueIds = queueList.map { it.id },
                savedOrderIds = savedShuffleOrderIds
            )
            if (restoredOrder != null) {
                DspEngineController.restoreShuffleOrder(
                    restoredOrder,
                    queueList.size,
                    startIndex,
                    deferUntilPlaylistChange = true
                )
            } else {
                DspEngineController.rebuildShuffleOrder(
                    queueList.size,
                    startIndex,
                    deferUntilPlaylistChange = true
                )
            }
        }
        val restoredHistory = if (controller.shuffleModeEnabled) {
            latestPrefs.lastShuffleHistoryIds
        } else emptyList()
        if (restoredHistory.isNotEmpty()) {
            DspEngineController.restoreShuffleHistory(restoredHistory)
        }
        controller.prepare()
    }

    fun onPermissionStatusUpdated(hasAudioPermission: Boolean) {
        val changed = _uiState.value.hasAudioPermission != hasAudioPermission
        _uiState.update { it.copy(hasAudioPermission = hasAudioPermission) }
        updateMediaStoreObserver()
        if (hasAudioPermission && (changed || deviceTracksCache.isEmpty())) {
            refreshLibrary(hasPermission = true, showScanBar = true)
        }
    }

    private fun updateMediaStoreObserver() {
        val shouldObserve = _uiState.value.hasAudioPermission && latestPrefs.autoDetectNewSongs
        val resolver = getApplication<Application>().contentResolver
        if (shouldObserve && mediaStoreObserver == null) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    super.onChange(selfChange)
                    scheduleAutoDetectRescan()
                }
            }
            try {
                resolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    true,
                    observer
                )
                mediaStoreObserver = observer
            } catch (_: Throwable) {
            }
        } else if (!shouldObserve && mediaStoreObserver != null) {
            try {
                resolver.unregisterContentObserver(mediaStoreObserver!!)
            } catch (_: Throwable) {
            }
            mediaStoreObserver = null
        }
    }

    private fun scheduleAutoDetectRescan() {
        if (!latestPrefs.autoDetectNewSongs || !_uiState.value.hasAudioPermission) return
        mediaObserverDebounceJob?.cancel()
        mediaObserverDebounceJob = viewModelScope.launch {
            delay(900L)
            refreshLibrary(hasPermission = true, showScanBar = false)
        }
    }

    fun refreshLibrary(
        hasPermission: Boolean = _uiState.value.hasAudioPermission,
        showScanBar: Boolean = true,
        announceCount: Boolean = false
    ) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (showScanBar) {
                _uiState.update { it.copy(isScanning = true) }
            }
            if (announceCount) {
                TrackArtworkLoader.clearAllCaches()
            }
            val newDeviceTracks = if (hasPermission) {
                val minMs = (latestPrefs.minTrackDurationSec.coerceAtLeast(1)) * 1000L
                scanner.scanDeviceMediaStore(
                    minDurationMs = minMs,
                    musicFilesOnly = latestPrefs.musicFilesOnly
                )
            } else {
                emptyList()
            }
            if (!hasPrunedDeadImports && latestPrefs.importedTracks.isNotEmpty()) {
                hasPrunedDeadImports = true
                val valid = scanner.filterValidImportedTracks(latestPrefs.importedTracks)
                if (valid.size != latestPrefs.importedTracks.size) {
                    repo.saveImportedTracks(valid)
                }
            } else {
                hasPrunedDeadImports = true
            }
            val newExportedTracks = scanner.scanAppExports()
            deviceTracksCache = newDeviceTracks
            exportedTracksCache = newExportedTracks
            rebuildAllTracksListSuspend()
            _uiState.update { it.copy(isScanning = false) }
            if (announceCount) {
                showBanner("Scanned ${_uiState.value.allTracks.size} tracks")
            }
        }
    }

    private fun sortTracksList(rawList: List<AudioTrackItem>): List<AudioTrackItem> {
        return when (latestPrefs.sortOrder) {
            SortOrder.DATE_NEWEST -> rawList.sortedByDescending { it.dateAddedSec }
            SortOrder.DATE_OLDEST -> rawList.sortedBy { it.dateAddedSec }
            SortOrder.TITLE_ASC -> rawList.sortedBy { it.title.lowercase() }
            SortOrder.TITLE_DESC -> rawList.sortedByDescending { it.title.lowercase() }
            SortOrder.ARTIST_ASC -> rawList.sortedWith(
                compareBy<AudioTrackItem> { it.artist.lowercase() }.thenBy { it.title.lowercase() }
            )
            SortOrder.DURATION_DESC -> rawList.sortedByDescending { it.durationMs }
        }
    }

    private fun rebuildAllTracksList() {
        rebuildJob?.cancel()
        rebuildJob = viewModelScope.launch {
            rebuildAllTracksListSuspend()
        }
    }

    private suspend fun rebuildAllTracksListSuspend() {
        val prefsSnapshot = latestPrefs
        val exportedSnapshot = exportedTracksCache
        val deviceSnapshot = deviceTracksCache

        val (sortedVisible, sortedHidden, sortedById) = withContext(Dispatchers.Default) {
            val combined = LinkedHashMap<String, AudioTrackItem>()
            exportedSnapshot.forEach { combined[it.uri] = it }
            prefsSnapshot.importedTracks.forEach { combined[it.uri] = it }
            deviceSnapshot.forEach { combined[it.uri] = it }

            val hiddenIds = prefsSnapshot.hiddenTrackIds
            val allCombined = combined.values.toList()
            val visible = sortTracksList(allCombined.filterNot { it.id in hiddenIds })
            val hidden = sortTracksList(allCombined.filter { it.id in hiddenIds })
            Triple(visible, hidden, allCombined.associateBy { it.id })
        }

        var newlyRestoredTrack: AudioTrackItem? = null
        var restoredQueue: List<AudioTrackItem> = emptyList()
        var restoredIdx = -1
        var restoredPosMs = 0L
        var markSessionRestored = false
        var restoredProgress: PlaybackProgress? = null
        var fallbackDurationMs: Long? = null

        _uiState.update { state ->
            // Reset per-attempt locals in case StateFlow.update retries on contention
            newlyRestoredTrack = null
            restoredQueue = emptyList()
            restoredIdx = -1
            restoredPosMs = 0L
            markSessionRestored = false
            restoredProgress = null
            fallbackDurationMs = null

            val hasLoadedControllerItems = (mediaController?.mediaItemCount ?: 0) > 0
            val updatedQueue = when {
                state.queue.isEmpty() && prefsSnapshot.lastCustomQueue && prefsSnapshot.lastQueueIds.isNotEmpty() -> {
                    val reconstructed = prefsSnapshot.lastQueueIds.mapNotNull { sortedById[it] }
                    if (reconstructed.isNotEmpty()) reconstructed else sortedVisible
                }
                state.queue.isEmpty() -> sortedVisible
                sortedVisible.isEmpty() && !state.isPlaying -> emptyList()
                !isCustomQueue && !hasLoadedControllerItems -> sortedVisible
                else -> state.queue.map { qTrack -> sortedById[qTrack.id] ?: qTrack }
            }

            val wantsSessionRestore = initialPrefsLoaded &&
                !hasRestoredInitialSession &&
                !userInitiatedPlaybackOrSelection &&
                !hasLoadedControllerItems &&
                (prefsSnapshot.lastTrackId.isNotBlank() || prefsSnapshot.lastTrackUri.isNotBlank())

            val matchedSaved = if (wantsSessionRestore) {
                updatedQueue.firstOrNull {
                    (prefsSnapshot.lastTrackId.isNotBlank() && it.id == prefsSnapshot.lastTrackId) ||
                        (prefsSnapshot.lastTrackUri.isNotBlank() && it.uri == prefsSnapshot.lastTrackUri)
                } ?: sortedVisible.firstOrNull {
                    (prefsSnapshot.lastTrackId.isNotBlank() && it.id == prefsSnapshot.lastTrackId) ||
                        (prefsSnapshot.lastTrackUri.isNotBlank() && it.uri == prefsSnapshot.lastTrackUri)
                }
            } else {
                null
            }

            val current: AudioTrackItem? = when {
                matchedSaved != null -> {
                    markSessionRestored = true
                    newlyRestoredTrack = matchedSaved
                    matchedSaved
                }
                wantsSessionRestore -> {
                    // Wait until device scan finishes before giving up on finding lastTrackId
                    val waitingOnDevice = state.hasAudioPermission && deviceSnapshot.isEmpty()
                    if (!waitingOnDevice && sortedVisible.isNotEmpty()) {
                        markSessionRestored = true
                    }
                    updatedQueue.firstOrNull()
                }
                else -> (state.currentTrack?.let { sortedById[it.id] ?: it }) ?: updatedQueue.firstOrNull()
            }

            val finalQueue = if (matchedSaved != null && updatedQueue.none { it.id == matchedSaved.id }) {
                if (sortedVisible.any { it.id == matchedSaved.id }) sortedVisible
                else listOf(matchedSaved) + updatedQueue
            } else {
                updatedQueue
            }

            val idx = if (current != null) finalQueue.indexOfFirst { it.id == current.id } else -1

            if (matchedSaved != null) {
                val dur = matchedSaved.durationMs.coerceAtLeast(0L)
                val pos = if (dur > 0L) prefsSnapshot.lastPositionMs.coerceIn(0L, dur)
                else prefsSnapshot.lastPositionMs.coerceAtLeast(0L)
                restoredQueue = finalQueue
                restoredIdx = idx
                restoredPosMs = pos
                restoredProgress = PlaybackProgress(positionMs = pos, durationMs = dur)
            } else if (current != null && current.durationMs > 0L) {
                fallbackDurationMs = current.durationMs
            }

            state.copy(
                allTracks = sortedVisible,
                hiddenTracks = sortedHidden,
                queue = finalQueue,
                currentTrack = current,
                currentQueueIndex = idx
            )
        }

        if (markSessionRestored) {
            hasRestoredInitialSession = true
        }
        val prog = restoredProgress
        if (prog != null) {
            _progressState.value = prog
        } else if (fallbackDurationMs != null && _progressState.value.durationMs <= 0L) {
            _progressState.value = _progressState.value.copy(durationMs = fallbackDurationMs)
        }

        val restored = newlyRestoredTrack
        if (restored != null) {
            restoreTrackPresetIfNeeded(restored)
            val controller = mediaController
            if (controller != null && controller.mediaItemCount == 0 && !userInitiatedPlaybackOrSelection &&
                restoredIdx in restoredQueue.indices
            ) {
                stageQueuePaused(
                    controller = controller,
                    queueList = restoredQueue,
                    startIndex = restoredIdx,
                    resumePositionMs = restoredPosMs,
                    savedShuffleOrderIds = prefsSnapshot.lastShuffleOrderIds
                )
            }
        }
    }

    fun hideTrack(track: AudioTrackItem) {
        viewModelScope.launch {
            val updated = latestPrefs.hiddenTrackIds + track.id
            repo.saveHiddenTrackIds(updated)
            DspEngineController.removeFromShuffleHistory(track.id)
            removeTrackFromQueueById(track.id)
            showToast("Hidden \"${track.title}\"")
        }
    }

    fun unhideTrack(trackId: String) {
        viewModelScope.launch {
            val updated = latestPrefs.hiddenTrackIds - trackId
            repo.saveHiddenTrackIds(updated)
            showToast("Song restored to library")
        }
    }

    fun unhideAllTracks() {
        if (latestPrefs.hiddenTrackIds.isEmpty()) return
        viewModelScope.launch {
            repo.saveHiddenTrackIds(emptySet())
            showToast("All hidden songs restored")
        }
    }

    fun importAudioUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            val newTracks = mutableListOf<AudioTrackItem>()
            for (uri in uris) {
                try {
                    resolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Throwable) {
                }
                scanner.extractAudioTrackFromUri(uri)?.let { newTracks.add(it) }
            }
            if (newTracks.isNotEmpty()) {
                val merged = (newTracks + latestPrefs.importedTracks).distinctBy { it.uri }
                repo.saveImportedTracks(merged)
                showToast("Loaded: ${newTracks.first().title}")
                playTrackFromList(newTracks.first(), (newTracks + _uiState.value.allTracks).distinctBy { it.uri })
            } else {
                showError("Could not read selected audio file")
            }
        }
    }

    fun openExternalAudioUri(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            try {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {
            }
            val uriStr = uri.toString()
            val existing = _uiState.value.allTracks.firstOrNull { it.uri == uriStr }
            val targetTrack = if (existing != null) {
                existing
            } else {
                val extracted = scanner.extractAudioTrackFromUri(uri) ?: run {
                    showError("Could not open this audio file")
                    return@launch
                }
                val merged = (listOf(extracted) + latestPrefs.importedTracks).distinctBy { it.uri }
                repo.saveImportedTracks(merged)
                extracted
            }

            val currentQueue = _uiState.value.queue
            val inQueueIdx = currentQueue.indexOfFirst { it.uri == uriStr || it.id == targetTrack.id }
            when {
                inQueueIdx >= 0 -> {
                    jumpToQueueIndex(inQueueIdx)
                }
                currentQueue.isNotEmpty() -> {
                    isCustomQueue = true
                    val insertAt = (_uiState.value.currentQueueIndex + 1).coerceIn(0, currentQueue.size)
                    val updatedQueue = currentQueue.toMutableList().apply { add(insertAt, targetTrack) }
                    _uiState.update { it.copy(queue = updatedQueue) }
                    val controller = mediaController
                    if (controller != null && controller.mediaItemCount == currentQueue.size) {
                        controller.addMediaItem(insertAt, targetTrack.toMediaItem())
                        if (controller.shuffleModeEnabled || _uiState.value.shuffleEnabled) {
                            DspEngineController.placeIndexNextInShuffle(
                                targetIndex = insertAt,
                                currentIndex = _uiState.value.currentQueueIndex.coerceAtLeast(0),
                                itemCount = controller.mediaItemCount
                            )
                        }
                        controller.seekToDefaultPosition(insertAt)
                        controller.prepare()
                        controller.play()
                    } else {
                        setQueueAndPlay(updatedQueue, insertAt)
                    }
                    persistCurrentSessionNow()
                }
                else -> {
                    isCustomQueue = true
                    setQueueAndPlay(listOf(targetTrack), 0)
                }
            }
            showToast("Playing: ${targetTrack.title}")
        }
    }

    fun importFolderTree(treeUri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            try {
                resolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {
            }
            _uiState.update { it.copy(isScanning = true) }
            val folderTracks = scanner.scanSafFolderTree(treeUri)
            if (folderTracks.isNotEmpty()) {
                val merged = (folderTracks + latestPrefs.importedTracks).distinctBy { it.uri }
                repo.saveImportedTracks(merged)
                showBanner("Added ${folderTracks.size} tracks from folder")
            } else {
                showError("No audio files found in folder")
            }
            _uiState.update { it.copy(isScanning = false) }
        }
    }

    fun removeImportedTrack(track: AudioTrackItem) {
        viewModelScope.launch {
            val updated = latestPrefs.importedTracks.filterNot { it.uri == track.uri }
            repo.saveImportedTracks(updated)
            removeTrackFromQueueById(track.id)
            showToast("Removed ${track.title}")
        }
    }

    fun renameTrackFile(track: AudioTrackItem, newName: String) {
        if (!track.isExported && !track.uri.startsWith("file://")) return
        viewModelScope.launch {
            val renamed = scanner.renameLocalFile(track, newName)
            if (renamed == null) {
                showError("Could not rename file")
                return@launch
            }
            if (track.isExported) {
                exportedTracksCache = exportedTracksCache.map { if (it.id == track.id) renamed else it }
            }
            if (track.uri.startsWith("content://") && _uiState.value.hasAudioPermission) {
                deviceTracksCache = deviceTracksCache.map { if (it.id == track.id) renamed else it }
            }

            if (track.id != renamed.id) {
                val updatedPlaylists = latestPrefs.playlists.map { pl ->
                    if (pl.trackIds.contains(track.id)) {
                        pl.copy(trackIds = pl.trackIds.map { id -> if (id == track.id) renamed.id else id })
                    } else pl
                }
                if (updatedPlaylists != latestPrefs.playlists) {
                    repo.savePlaylists(updatedPlaylists)
                }

                latestTrackPresets.remove(track.id)?.let { oldPreset ->
                    latestTrackPresets[renamed.id] = oldPreset
                    repo.saveTrackPresets(latestTrackPresets.toMap())
                }

                if (latestPrefs.hiddenTrackIds.contains(track.id)) {
                    repo.saveHiddenTrackIds((latestPrefs.hiddenTrackIds - track.id) + renamed.id)
                }
            }

            val qIdx = _uiState.value.queue.indexOfFirst { it.id == track.id }
            _uiState.update { state ->
                val newQueue = state.queue.map { if (it.id == track.id) renamed else it }
                val newCurrent = if (state.currentTrack?.id == track.id) renamed else state.currentTrack
                state.copy(queue = newQueue, currentTrack = newCurrent)
            }
            mediaController?.let { controller ->
                if (qIdx in 0 until controller.mediaItemCount) {
                    val wasCurrent = qIdx == controller.currentMediaItemIndex
                    val resumePos = if (wasCurrent) controller.currentPosition.coerceAtLeast(0L) else 0L
                    val wasPlaying = controller.isPlaying
                    suppressNextTransitionPresetSync = true
                    controller.replaceMediaItem(qIdx, renamed.toMediaItem())
                    if (wasCurrent && resumePos > 0L) {
                        controller.seekTo(resumePos)
                        if (wasPlaying) controller.play()
                    }
                }
            }
            rebuildAllTracksListSuspend()
            persistCurrentSessionNow()
            showToast("Renamed to ${renamed.title}")
        }
    }

    fun deleteTrackFile(track: AudioTrackItem) {
        viewModelScope.launch {
            when (val result = scanner.deleteTrackFile(track)) {
                is DeleteFileResult.Deleted -> finalizeDeletedTrack(track)
                is DeleteFileResult.RequiresUserConsent -> {
                    pendingDeleteTrack = track
                    _pendingDeleteConsent.value = result.intentSender
                }
                is DeleteFileResult.Failed -> {
                    showError(result.reason)
                }
            }
        }
    }

    fun onDeleteConsentResult(granted: Boolean) {
        _pendingDeleteConsent.value = null
        val target = pendingDeleteTrack
        pendingDeleteTrack = null
        if (target == null) return
        if (granted) {
            viewModelScope.launch {
                finalizeDeletedTrack(target)
            }
        } else {
            showError("Delete permission denied")
        }
    }

    private suspend fun finalizeDeletedTrack(track: AudioTrackItem) {
        DspEngineController.removeFromShuffleHistory(track.id)
        removeTrackFromQueueById(track.id)
        val cleanedPlaylists = latestPrefs.playlists.map { pl ->
            pl.copy(trackIds = pl.trackIds.filterNot { it == track.id })
        }
        if (cleanedPlaylists != latestPrefs.playlists) {
            repo.savePlaylists(cleanedPlaylists)
        }
        if (latestTrackPresets.remove(track.id) != null) {
            repo.saveTrackPresets(latestTrackPresets.toMap())
        }
        if (latestPrefs.hiddenTrackIds.contains(track.id)) {
            repo.saveHiddenTrackIds(latestPrefs.hiddenTrackIds - track.id)
        }
        if (latestPrefs.importedTracks.any { it.uri == track.uri || it.id == track.id }) {
            repo.saveImportedTracks(latestPrefs.importedTracks.filterNot { it.uri == track.uri || it.id == track.id })
        }
        deviceTracksCache = deviceTracksCache.filterNot { it.id == track.id || it.uri == track.uri }
        exportedTracksCache = exportedTracksCache.filterNot { it.id == track.id || it.uri == track.uri }
        rebuildAllTracksListSuspend()
        persistCurrentSessionNow()
        showBanner("Deleted ${track.title}")
    }

    private fun removeTrackFromQueueById(trackId: String) {
        val currentQueue = _uiState.value.queue
        val idx = currentQueue.indexOfFirst { it.id == trackId }
        if (idx >= 0) {
            removeFromQueue(idx)
        }
    }

    fun playAll(tracks: List<AudioTrackItem>) {
        if (tracks.isEmpty()) return
        isCustomQueue = tracks != _uiState.value.allTracks
        _uiState.update { it.copy(shuffleEnabled = false, shuffleOrderIndices = emptyList()) }
        mediaController?.shuffleModeEnabled = false
        DspEngineController.clearShuffleOrder()
        setQueueAndPlay(tracks, 0)
    }

    fun shuffleAll(tracks: List<AudioTrackItem>) {
        if (tracks.isEmpty()) return
        isCustomQueue = true
        val startIdx = Random.nextInt(tracks.size)
        _uiState.update { it.copy(shuffleEnabled = true) }
        mediaController?.shuffleModeEnabled = true
        setQueueAndPlay(tracks, startIdx)
    }

    fun playTrackFromList(track: AudioTrackItem, sourceList: List<AudioTrackItem> = _uiState.value.allTracks) {
        isCustomQueue = sourceList != _uiState.value.allTracks
        val queueList = if (sourceList.any { it.id == track.id }) sourceList else listOf(track) + sourceList
        val startIndex = queueList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        setQueueAndPlay(queueList, startIndex)
    }

    private fun setQueueAndPlay(
        queueList: List<AudioTrackItem>,
        startIndex: Int,
        startPositionMs: Long = 0L
    ) {
        val controller = mediaController
        val targetTrack = queueList.getOrNull(startIndex) ?: return

        userInitiatedPlaybackOrSelection = true
        hasRestoredInitialSession = true

        if (_uiState.value.rememberPerTrackEffects) {
            saveDspJob?.cancel()
            saveDspJob = null
        }
        persistCurrentTrackPresetIfNeeded()
        restoreTrackPresetIfNeeded(targetTrack)

        val safePos = startPositionMs.coerceAtLeast(0L)
        _progressState.value = PlaybackProgress(positionMs = safePos, durationMs = targetTrack.durationMs)
        _uiState.update {
            it.copy(
                queue = queueList,
                currentQueueIndex = startIndex,
                currentTrack = targetTrack
            )
        }

        if (controller != null) {
            pendingQueueAndIndex = null
            val mediaItems = queueList.map { it.toMediaItem() }
            suppressNextTransitionPresetSync = true
            DspEngineController.clearShuffleHistory()
            controller.setMediaItems(mediaItems, startIndex, safePos)
            if (controller.shuffleModeEnabled || _uiState.value.shuffleEnabled) {
                DspEngineController.rebuildShuffleOrder(
                    queueList.size,
                    startIndex,
                    deferUntilPlaylistChange = true
                )
            } else {
                DspEngineController.clearShuffleOrder()
            }
            applyDspToPlayer()
            controller.prepare()
            controller.play()
        } else {
            pendingQueueAndIndex = Triple(queueList, startIndex, safePos)
        }
        persistCurrentSessionNow()
    }

    fun togglePlayPause() {
        val controller = mediaController
        val state = _uiState.value
        if (controller == null) return

        userInitiatedPlaybackOrSelection = true
        hasRestoredInitialSession = true

        if (controller.mediaItemCount == 0 && state.queue.isNotEmpty()) {
            val idx = state.currentQueueIndex.coerceAtLeast(0)
            val resumePos = _progressState.value.positionMs.coerceAtLeast(0L)
            setQueueAndPlay(state.queue, idx, resumePos)
            return
        }
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController
        val dur = resolveKnownDurationMs(controller)
        val target = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        pendingSeekPositionMs = target
        pendingSeekTimestampMs = System.currentTimeMillis()
        _progressState.value = PlaybackProgress(positionMs = target, durationMs = dur)
        if (controller != null) {
            if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                controller.prepare()
            }
            controller.seekTo(target)
        }
        persistCurrentSessionNow()
    }

    fun seekRelative(deltaSeconds: Int) {
        val controller = mediaController
        val now = System.currentTimeMillis()
        val dur = resolveKnownDurationMs(controller)
        val basePos = if (now - pendingSeekTimestampMs < 450L) {
            pendingSeekPositionMs
        } else {
            controller?.currentPosition?.takeIf { it >= 0L } ?: _progressState.value.positionMs
        }.coerceAtLeast(0L)

        var target = basePos + deltaSeconds * 1000L
        if (deltaSeconds > 0 && dur > 600L && basePos < dur - 350L) {
            target = target.coerceAtMost(dur - 300L)
        }
        seekTo(target)
    }

    fun skipToNext() {
        val controller = mediaController ?: return
        val s = _uiState.value
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        } else if (s.repeatMode == RepeatModeState.ALL && s.queue.isNotEmpty()) {
            val wrapIdx = if (s.shuffleEnabled && s.shuffleOrderIndices.isNotEmpty()) {
                s.shuffleOrderIndices.first().coerceIn(0, s.queue.lastIndex)
            } else 0
            setQueueAndPlay(s.queue, wrapIdx)
        } else {
            showToast("End of queue")
        }
    }

    fun skipToPrevious() {
        val controller = mediaController ?: return
        val s = _uiState.value
        val wasPausedAfterReopen = !controller.isPlaying && !userInitiatedPlaybackOrSelection
        if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
            controller.prepare()
        }
        if (controller.currentPosition > 3500L && !wasPausedAfterReopen) {
            controller.seekTo(0L)
            _progressState.value = _progressState.value.copy(positionMs = 0L)
            return
        }
        userInitiatedPlaybackOrSelection = true
        hasRestoredInitialSession = true
        if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
            if (wasPausedAfterReopen) {
                controller.play()
            }
        } else if (s.repeatMode == RepeatModeState.ALL && s.queue.isNotEmpty()) {
            val wrapIdx = if (s.shuffleEnabled && s.shuffleOrderIndices.isNotEmpty()) {
                s.shuffleOrderIndices.last().coerceIn(0, s.queue.lastIndex)
            } else {
                s.queue.lastIndex
            }
            setQueueAndPlay(s.queue, wrapIdx)
        } else {
            controller.seekTo(0L)
            _progressState.value = _progressState.value.copy(positionMs = 0L)
            if (wasPausedAfterReopen) {
                controller.play()
            }
            if (s.shuffleEnabled || controller.currentPosition <= 3500L) {
                showToast("Start of queue")
            }
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val controller = mediaController ?: return
        val q = _uiState.value.queue
        if (index !in q.indices) return
        if (controller.mediaItemCount == q.size) {
            controller.seekToDefaultPosition(index)
            controller.play()
        } else {
            setQueueAndPlay(q, index)
        }
    }

    fun enqueuePlayNext(track: AudioTrackItem) {
        isCustomQueue = true
        val state = _uiState.value
        if (state.queue.isEmpty()) {
            val singleQueue = listOf(track)
            _progressState.value = PlaybackProgress(positionMs = 0L, durationMs = track.durationMs)
            _uiState.update {
                it.copy(
                    queue = singleQueue,
                    currentQueueIndex = 0,
                    currentTrack = track
                )
            }
            mediaController?.let { controller ->
                stageQueuePaused(controller, singleQueue, 0, 0L)
            }
            persistCurrentSessionNow()
            showToast("Ready to play: ${track.title}")
            return
        }
        val mutable = state.queue.toMutableList()
        val insertAt = (state.currentQueueIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, track)
        _uiState.update { it.copy(queue = mutable) }
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            val safeInsert = insertAt.coerceAtMost(controller.mediaItemCount)
            controller.addMediaItem(safeInsert, track.toMediaItem())
            if (controller.shuffleModeEnabled || state.shuffleEnabled) {
                DspEngineController.placeIndexNextInShuffle(
                    targetIndex = safeInsert,
                    currentIndex = state.currentQueueIndex.coerceAtLeast(0),
                    itemCount = controller.mediaItemCount
                )
            }
        }
        showToast("Playing next: ${track.title}")
    }

    fun enqueueAddToEnd(track: AudioTrackItem) {
        isCustomQueue = true
        val state = _uiState.value
        if (state.queue.isEmpty()) {
            val singleQueue = listOf(track)
            _progressState.value = PlaybackProgress(positionMs = 0L, durationMs = track.durationMs)
            _uiState.update {
                it.copy(
                    queue = singleQueue,
                    currentQueueIndex = 0,
                    currentTrack = track
                )
            }
            mediaController?.let { controller ->
                stageQueuePaused(controller, singleQueue, 0, 0L)
            }
            persistCurrentSessionNow()
            showToast("Added to queue: ${track.title}")
            return
        }
        val mutable = state.queue.toMutableList()
        val insertAt = mutable.size
        mutable.add(track)
        _uiState.update { it.copy(queue = mutable) }
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            controller.addMediaItem(track.toMediaItem())
            if (controller.shuffleModeEnabled || state.shuffleEnabled) {
                DspEngineController.syncShuffleOrderOnAdd(
                    insertAt = insertAt,
                    currentIndex = state.currentQueueIndex.coerceAtLeast(0),
                    newCount = controller.mediaItemCount
                )
            }
        }
        showToast("Added to queue")
    }

    fun removeFromQueue(index: Int) {
        val state = _uiState.value
        if (index !in state.queue.indices) return
        isCustomQueue = true
        val mutable = state.queue.toMutableList()
        mutable.removeAt(index)

        val controller = mediaController

        if (mutable.isEmpty()) {
            _uiState.update {
                it.copy(
                    queue = emptyList(),
                    currentQueueIndex = -1,
                    currentTrack = null
                )
            }
            _progressState.value = PlaybackProgress()
            if (controller != null && index < controller.mediaItemCount) {
                controller.removeMediaItem(index)
            }
            stopPlaybackCompletely()
            return
        }

        val removingCurrent = index == state.currentQueueIndex
        val newIdx = when {
            index < state.currentQueueIndex -> state.currentQueueIndex - 1
            index == state.currentQueueIndex -> index.coerceAtMost(mutable.lastIndex)
            else -> state.currentQueueIndex
        }.coerceIn(0, mutable.lastIndex)
        val newTrack = mutable.getOrNull(newIdx)

        if (removingCurrent && newTrack != null && state.currentTrack?.id != newTrack.id) {
            if (state.rememberPerTrackEffects) {
                saveDspJob?.cancel()
                saveDspJob = null
            }
            persistCurrentTrackPresetIfNeeded()
            restoreTrackPresetIfNeeded(newTrack)
            applyDspToPlayer()
        }

        _uiState.update {
            it.copy(
                queue = mutable,
                currentQueueIndex = newIdx,
                currentTrack = newTrack
            )
        }

        if (controller != null && index < controller.mediaItemCount) {
            controller.removeMediaItem(index)
            if (controller.shuffleModeEnabled || state.shuffleEnabled) {
                DspEngineController.syncShuffleOrderOnRemove(index, mutable.size)
            }
        }
        if (removingCurrent) {
            persistCurrentSessionNow()
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val state = _uiState.value
        if (fromIndex !in state.queue.indices || toIndex !in state.queue.indices || fromIndex == toIndex) return
        isCustomQueue = true
        val mutable = state.queue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)

        val controller = mediaController
        if (controller != null && fromIndex < controller.mediaItemCount && toIndex < controller.mediaItemCount) {
            controller.moveMediaItem(fromIndex, toIndex)
            if (controller.shuffleModeEnabled || state.shuffleEnabled) {
                DspEngineController.syncShuffleOrderOnMove(fromIndex, toIndex)
            }
        }

        val currentIdx = state.currentQueueIndex
        val newIdx = when {
            currentIdx == fromIndex -> toIndex
            fromIndex < currentIdx && toIndex >= currentIdx -> currentIdx - 1
            fromIndex > currentIdx && toIndex <= currentIdx -> currentIdx + 1
            else -> currentIdx
        }

        _uiState.update {
            it.copy(
                queue = mutable,
                currentQueueIndex = newIdx,
                currentTrack = mutable.getOrNull(newIdx)
            )
        }
    }

    fun moveShuffleQueueItem(fromDisplayIdx: Int, toDisplayIdx: Int) {
        if (fromDisplayIdx == toDisplayIdx) return
        DspEngineController.moveShuffleOrderDisplayItem(fromDisplayIdx, toDisplayIdx)
    }

    fun clearQueue() {
        isCustomQueue = true
        DspEngineController.clearShuffleHistory()
        DspEngineController.clearShuffleOrder()
        mediaController?.clearMediaItems()
        stopPlaybackCompletely()
        _uiState.update {
            it.copy(
                queue = emptyList(),
                currentQueueIndex = -1,
                currentTrack = null,
                shuffleOrderIndices = emptyList()
            )
        }
        _progressState.value = PlaybackProgress()
        showToast("Queue cleared")
    }

    fun cycleRepeatMode() {
        val next = _uiState.value.repeatMode.next()
        _uiState.update { it.copy(repeatMode = next) }
        mediaController?.repeatMode = when (next) {
            RepeatModeState.ALL -> Player.REPEAT_MODE_ALL
            RepeatModeState.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeState.OFF -> Player.REPEAT_MODE_OFF
        }
        persistCurrentSessionNow()
        val msg = when (next) {
            RepeatModeState.OFF -> "Repeat: Off"
            RepeatModeState.ALL -> "Repeat: All"
            RepeatModeState.ONE -> "Repeat: One (1)"
        }
        showToast(msg)
    }

    fun toggleShuffle() {
        val next = !_uiState.value.shuffleEnabled
        val s = _uiState.value
        _uiState.update {
            it.copy(
                shuffleEnabled = next,
                shuffleOrderIndices = if (!next) emptyList() else it.shuffleOrderIndices
            )
        }
        mediaController?.shuffleModeEnabled = next
        if (next && s.queue.isNotEmpty()) {
            DspEngineController.rebuildShuffleOrder(s.queue.size, s.currentQueueIndex.coerceAtLeast(0))
        } else {
            DspEngineController.clearShuffleOrder()
        }
        persistCurrentSessionNow()
        showToast(if (next) "Shuffle On" else "Shuffle Off")
    }

    // --- DSP Controls (Tempo, Pitch, Reverb + Mix/Room, Equalizer, Presets) ---

    fun setLinkTempoAndPitch(enabled: Boolean) {
        viewModelScope.launch {
            repo.setLinkTempoAndPitch(enabled)
            showToast(if (enabled) "Tempo & Pitch linked" else "Tempo & Pitch unlinked")
        }
    }

    fun toggleLinkTempoAndPitch() {
        setLinkTempoAndPitch(!_uiState.value.linkTempoAndPitch)
    }

    fun setTempoPercent(tempo: Float) {
        val clamped = tempo.coerceIn(25f, 200f).roundToInt().toFloat()
        val linked = _uiState.value.linkTempoAndPitch
        val newPitch = if (linked) {
            val raw = (12.0 * ln((clamped / 100f).coerceIn(0.25f, 2.0f).toDouble()) / ln(2.0)).toFloat()
            ((raw.coerceIn(-12f, 12f) * 20f).roundToInt()) / 20f
        } else {
            _uiState.value.pitchSemitones
        }

        if (_uiState.value.tempoPercent == clamped && _uiState.value.pitchSemitones == newPitch) return
        _uiState.update {
            it.copy(
                tempoPercent = clamped,
                pitchSemitones = newPitch,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = clamped,
                    pitch = newPitch,
                    reverbEnabled = it.reverbEnabled,
                    reverbPreset = it.reverbPreset,
                    wetMix = it.reverbWetMix,
                    dryMix = it.reverbDryMix,
                    roomSize = it.reverbRoomSize
                )
            )
        }
        applyDspToPlayer()
        schedulePersistDsp()
    }

    fun stepTempo(delta: Float) {
        setTempoPercent(_uiState.value.tempoPercent + delta)
    }

    fun resetTempo() {
        setTempoPercent(100f)
        showToast("Tempo reset to 100%")
    }

    fun setPitchSemitones(semitones: Float) {
        val roundedPitch = ((semitones.coerceIn(-12f, 12f) * 100f).roundToInt()) / 100f
        val linked = _uiState.value.linkTempoAndPitch
        val newTempo = if (linked) {
            (100.0 * 2.0.pow(roundedPitch / 12.0)).roundToInt().toFloat().coerceIn(25f, 200f)
        } else {
            _uiState.value.tempoPercent
        }
        if (_uiState.value.pitchSemitones == roundedPitch && _uiState.value.tempoPercent == newTempo) return
        _uiState.update {
            it.copy(
                pitchSemitones = roundedPitch,
                tempoPercent = newTempo,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = newTempo,
                    pitch = roundedPitch,
                    reverbEnabled = it.reverbEnabled,
                    reverbPreset = it.reverbPreset,
                    wetMix = it.reverbWetMix,
                    dryMix = it.reverbDryMix,
                    roomSize = it.reverbRoomSize
                )
            )
        }
        applyDspToPlayer()
        schedulePersistDsp()
    }

    fun stepPitch(sign: Int) {
        val step = _uiState.value.pitchStepSemitones * sign
        val next = (((_uiState.value.pitchSemitones + step) * 100f).roundToInt() / 100f).coerceIn(-12f, 12f)
        val linked = _uiState.value.linkTempoAndPitch
        val newTempo = if (linked) {
            (100.0 * 2.0.pow(next / 12.0)).roundToInt().toFloat().coerceIn(25f, 200f)
        } else {
            _uiState.value.tempoPercent
        }
        _uiState.update {
            it.copy(
                pitchSemitones = next,
                tempoPercent = newTempo,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = newTempo,
                    pitch = next,
                    reverbEnabled = it.reverbEnabled,
                    reverbPreset = it.reverbPreset,
                    wetMix = it.reverbWetMix,
                    dryMix = it.reverbDryMix,
                    roomSize = it.reverbRoomSize
                )
            )
        }
        applyDspToPlayer()
        schedulePersistDsp()
    }

    fun resetPitch() {
        setPitchSemitones(0f)
        showToast("Pitch reset to 0.00")
    }

    fun toggleReverb() {
        val next = !_uiState.value.reverbEnabled
        val s = _uiState.value
        _uiState.update {
            it.copy(
                reverbEnabled = next,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = it.tempoPercent,
                    pitch = it.pitchSemitones,
                    reverbEnabled = next,
                    reverbPreset = it.reverbPreset,
                    wetMix = it.reverbWetMix,
                    dryMix = it.reverbDryMix,
                    roomSize = it.reverbRoomSize
                )
            )
        }
        DspEngineController.updateReverb(
            enabled = next,
            preset = s.reverbPreset,
            wetMix = s.reverbWetMix,
            dryMix = s.reverbDryMix,
            roomSize = s.reverbRoomSize
        )
        schedulePersistDsp()
        showToast(if (next) "Reverb On (${s.reverbPreset.label})" else "Reverb Off")
    }

    fun selectReverbPreset(preset: ReverbPreset) {
        _uiState.update {
            it.copy(
                reverbEnabled = true,
                reverbPreset = preset,
                reverbWetMix = preset.wetMix,
                reverbDryMix = preset.dryMix,
                reverbRoomSize = preset.roomSize,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = it.tempoPercent,
                    pitch = it.pitchSemitones,
                    reverbEnabled = true,
                    reverbPreset = preset,
                    wetMix = preset.wetMix,
                    dryMix = preset.dryMix,
                    roomSize = preset.roomSize
                )
            )
        }
        DspEngineController.updateReverb(
            enabled = true,
            preset = preset,
            wetMix = preset.wetMix,
            dryMix = preset.dryMix,
            roomSize = preset.roomSize
        )
        schedulePersistDsp()
        showToast("Reverb: ${preset.label}")
    }

    fun setReverbWetMix(wetMix: Float) {
        val clamped = wetMix.coerceIn(0f, 1f)
        val s = _uiState.value
        _uiState.update {
            it.copy(
                reverbWetMix = clamped,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = it.tempoPercent,
                    pitch = it.pitchSemitones,
                    reverbEnabled = it.reverbEnabled,
                    reverbPreset = it.reverbPreset,
                    wetMix = clamped,
                    dryMix = it.reverbDryMix,
                    roomSize = it.reverbRoomSize
                )
            )
        }
        DspEngineController.updateReverb(
            enabled = s.reverbEnabled,
            preset = s.reverbPreset,
            wetMix = clamped,
            dryMix = s.reverbDryMix,
            roomSize = s.reverbRoomSize
        )
        schedulePersistDsp()
    }

    fun setReverbDryMix(dryMix: Float) {
        val clamped = dryMix.coerceIn(0f, 1f)
        val s = _uiState.value
        _uiState.update {
            it.copy(
                reverbDryMix = clamped,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = it.tempoPercent,
                    pitch = it.pitchSemitones,
                    reverbEnabled = it.reverbEnabled,
                    reverbPreset = it.reverbPreset,
                    wetMix = it.reverbWetMix,
                    dryMix = clamped,
                    roomSize = it.reverbRoomSize
                )
            )
        }
        DspEngineController.updateReverb(
            enabled = s.reverbEnabled,
            preset = s.reverbPreset,
            wetMix = s.reverbWetMix,
            dryMix = clamped,
            roomSize = s.reverbRoomSize
        )
        schedulePersistDsp()
    }

    fun setReverbRoomSize(roomSize: Float) {
        val clamped = roomSize.coerceIn(0.05f, 0.98f)
        val s = _uiState.value
        _uiState.update {
            it.copy(
                reverbRoomSize = clamped,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = it.tempoPercent,
                    pitch = it.pitchSemitones,
                    reverbEnabled = it.reverbEnabled,
                    reverbPreset = it.reverbPreset,
                    wetMix = it.reverbWetMix,
                    dryMix = it.reverbDryMix,
                    roomSize = clamped
                )
            )
        }
        DspEngineController.updateReverb(
            enabled = s.reverbEnabled,
            preset = s.reverbPreset,
            wetMix = s.reverbWetMix,
            dryMix = s.reverbDryMix,
            roomSize = clamped
        )
        schedulePersistDsp()
    }

    fun resetReverb() {
        val def = ReverbPreset.ROOM
        _uiState.update {
            it.copy(
                reverbEnabled = false,
                reverbPreset = def,
                reverbWetMix = def.wetMix,
                reverbDryMix = def.dryMix,
                reverbRoomSize = def.roomSize,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = it.tempoPercent,
                    pitch = it.pitchSemitones,
                    reverbEnabled = false,
                    reverbPreset = def,
                    wetMix = def.wetMix,
                    dryMix = def.dryMix,
                    roomSize = def.roomSize
                )
            )
        }
        DspEngineController.updateReverb(false, def, def.wetMix, def.dryMix, def.roomSize)
        schedulePersistDsp()
        showToast("Reverb reset")
    }

    fun applyQuickEffectPreset(preset: QuickEffectPreset) {
        val expectedLinkedPitch = (12.0 * ln((preset.tempoPercent / 100.0).coerceIn(0.25, 2.0)) / ln(2.0)).toFloat()
        val matchesLinkRatio = abs(preset.pitchSemitones - expectedLinkedPitch) < 0.08f
        val shouldUnlink = _uiState.value.linkTempoAndPitch && !matchesLinkRatio

        _uiState.update {
            it.copy(
                tempoPercent = preset.tempoPercent,
                pitchSemitones = preset.pitchSemitones,
                linkTempoAndPitch = if (shouldUnlink) false else it.linkTempoAndPitch,
                reverbEnabled = preset.reverbEnabled,
                reverbPreset = preset.reverbPreset,
                reverbWetMix = preset.reverbWetMix,
                reverbDryMix = preset.reverbDryMix,
                reverbRoomSize = preset.reverbRoomSize,
                activeQuickPreset = preset
            )
        }
        if (shouldUnlink) {
            viewModelScope.launch { repo.setLinkTempoAndPitch(false) }
        }
        applyDspToPlayer()
        schedulePersistDsp()
        showToast("Preset: ${preset.label}")
    }

    fun updateEqualizer(settings: EqualizerSettings) {
        _uiState.update { it.copy(equalizer = settings) }
        DspEngineController.updateEqualizer(settings)
        schedulePersistDsp()
    }

    fun selectEqPreset(preset: EqPreset) {
        val current = _uiState.value.equalizer
        val next = current.copy(
            enabled = preset != EqPreset.FLAT,
            bandGainsDb = preset.bandGainsDb,
            bassBoostDb = preset.bassBoostDb
        )
        updateEqualizer(next)
        showToast(if (preset == EqPreset.FLAT) "EQ: Flat (Bypassed)" else "EQ: ${preset.label}")
    }

    fun resetEqualizer() {
        val reset = EqualizerSettings(enabled = false)
        updateEqualizer(reset)
        showToast("Equalizer reset")
    }

    fun resetAllEffects() {
        val def = ReverbPreset.ROOM
        val eqReset = EqualizerSettings()
        _uiState.update {
            it.copy(
                tempoPercent = 100f,
                pitchSemitones = 0f,
                reverbEnabled = false,
                reverbPreset = def,
                reverbWetMix = def.wetMix,
                reverbDryMix = def.dryMix,
                reverbRoomSize = def.roomSize,
                equalizer = eqReset,
                activeQuickPreset = QuickEffectPreset.DEFAULT
            )
        }
        applyDspToPlayer()
        schedulePersistDsp()
        showToast("All effects reset")
    }

    private fun applyDspToPlayer() {
        val s = _uiState.value
        DspEngineController.updatePreserveFormants(s.preserveFormants)
        DspEngineController.updateTempoAndPitch(s.tempoPercent, s.pitchSemitones)
        DspEngineController.updateReverb(
            enabled = s.reverbEnabled,
            preset = s.reverbPreset,
            wetMix = s.reverbWetMix,
            dryMix = s.reverbDryMix,
            roomSize = s.reverbRoomSize
        )
        DspEngineController.updateEqualizer(s.equalizer)
    }

    private fun schedulePersistDsp() {
        saveDspJob?.cancel()
        saveDspJob = viewModelScope.launch {
            delay(450L)
            val s = _uiState.value
            if (s.rememberPerTrackEffects && s.currentTrack != null) {
                latestTrackPresets[s.currentTrack.id] = TrackDspPreset(
                    tempoPercent = s.tempoPercent,
                    pitchSemitones = s.pitchSemitones,
                    reverbEnabled = s.reverbEnabled,
                    reverbPreset = s.reverbPreset,
                    reverbWetMix = s.reverbWetMix,
                    reverbDryMix = s.reverbDryMix,
                    reverbRoomSize = s.reverbRoomSize,
                    preserveFormants = s.preserveFormants,
                    equalizer = s.equalizer
                )
                repo.saveTrackPresets(latestTrackPresets.toMap())
            } else {
                repo.saveGlobalDsp(
                    tempoPercent = s.tempoPercent,
                    pitchSemitones = s.pitchSemitones,
                    reverbEnabled = s.reverbEnabled,
                    reverbPreset = s.reverbPreset,
                    reverbWetMix = s.reverbWetMix,
                    reverbDryMix = s.reverbDryMix,
                    reverbRoomSize = s.reverbRoomSize,
                    equalizer = s.equalizer
                )
            }
        }
    }

    private fun persistCurrentTrackPresetIfNeeded() {
        val s = _uiState.value
        if (!s.rememberPerTrackEffects || s.currentTrack == null) return
        latestTrackPresets[s.currentTrack.id] = TrackDspPreset(
            tempoPercent = s.tempoPercent,
            pitchSemitones = s.pitchSemitones,
            reverbEnabled = s.reverbEnabled,
            reverbPreset = s.reverbPreset,
            reverbWetMix = s.reverbWetMix,
            reverbDryMix = s.reverbDryMix,
            reverbRoomSize = s.reverbRoomSize,
            preserveFormants = s.preserveFormants,
            equalizer = s.equalizer
        )
        val snapshot = latestTrackPresets.toMap()
        viewModelScope.launch { repo.saveTrackPresets(snapshot) }
    }

    private fun restoreTrackPresetIfNeeded(track: AudioTrackItem) {
        if (!_uiState.value.rememberPerTrackEffects) return
        val saved = latestTrackPresets[track.id] ?: TrackDspPreset()
        _uiState.update {
            it.copy(
                tempoPercent = saved.tempoPercent,
                pitchSemitones = saved.pitchSemitones,
                reverbEnabled = saved.reverbEnabled,
                reverbPreset = saved.reverbPreset,
                reverbWetMix = saved.reverbWetMix,
                reverbDryMix = saved.reverbDryMix,
                reverbRoomSize = saved.reverbRoomSize,
                preserveFormants = saved.preserveFormants,
                equalizer = saved.equalizer,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = saved.tempoPercent,
                    pitch = saved.pitchSemitones,
                    reverbEnabled = saved.reverbEnabled,
                    reverbPreset = saved.reverbPreset,
                    wetMix = saved.reverbWetMix,
                    dryMix = saved.reverbDryMix,
                    roomSize = saved.reverbRoomSize
                )
            )
        }
        applyDspToPlayer()
    }

    // --- Export Audio ---

    fun resolveEffectiveDspForTrack(track: AudioTrackItem): TrackDspPreset {
        val s = _uiState.value
        if (s.currentTrack?.id == track.id) {
            return TrackDspPreset(
                tempoPercent = s.tempoPercent,
                pitchSemitones = s.pitchSemitones,
                reverbEnabled = s.reverbEnabled,
                reverbPreset = s.reverbPreset,
                reverbWetMix = s.reverbWetMix,
                reverbDryMix = s.reverbDryMix,
                reverbRoomSize = s.reverbRoomSize,
                preserveFormants = s.preserveFormants,
                equalizer = s.equalizer
            )
        }
        if (s.rememberPerTrackEffects) {
            return latestTrackPresets[track.id] ?: TrackDspPreset(preserveFormants = s.preserveFormants)
        }
        return TrackDspPreset(
            tempoPercent = s.tempoPercent,
            pitchSemitones = s.pitchSemitones,
            reverbEnabled = s.reverbEnabled,
            reverbPreset = s.reverbPreset,
            reverbWetMix = s.reverbWetMix,
            reverbDryMix = s.reverbDryMix,
            reverbRoomSize = s.reverbRoomSize,
            preserveFormants = s.preserveFormants,
            equalizer = s.equalizer
        )
    }

    fun startExport(track: AudioTrackItem, format: ExportFormat) {
        if (_uiState.value.isExporting) return
        val s = _uiState.value
        val effective = resolveEffectiveDspForTrack(track)
        val config = ExportConfig(
            track = track,
            format = format,
            tempoPercent = effective.tempoPercent,
            pitchSemitones = effective.pitchSemitones,
            reverbEnabled = effective.reverbEnabled,
            reverbPreset = effective.reverbPreset,
            reverbWetMix = effective.reverbWetMix,
            reverbDryMix = effective.reverbDryMix,
            reverbRoomSize = effective.reverbRoomSize,
            equalizer = effective.equalizer,
            preserveFormants = effective.preserveFormants,
            qualityMode = s.dspQualityMode
        )

        exportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    exportProgress = 0f,
                    exportTrackTitle = track.title
                )
            }
            try {
                val result = audioExporter.exportTrack(config) { progress ->
                    _uiState.update { it.copy(exportProgress = progress) }
                }
                if (result.isInAppExportsDir) {
                    exportedTracksCache = scanner.scanAppExports()
                    rebuildAllTracksListSuspend()
                } else if (_uiState.value.hasAudioPermission) {
                    refreshLibrary(hasPermission = true, showScanBar = false)
                }
                showBanner("Exported: ${result.displayLocation}")
            } catch (_: CancellationException) {
                showBanner("Export cancelled")
            } catch (t: Throwable) {
                showError("Export failed: ${t.message ?: "Unsupported format"}")
            } finally {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        exportTrackTitle = ""
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
    }

    // --- Library Tabs, Search, Playlists & Settings ---

    fun selectTab(tab: LibraryTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                selectedGroupFilter = null,
                selectedPlaylistId = null
            )
        }
    }

    fun selectGroupFilter(groupName: String?) {
        _uiState.update { it.copy(selectedGroupFilter = groupName) }
    }

    fun selectPlaylist(playlistId: String?) {
        _uiState.update { it.copy(selectedPlaylistId = playlistId) }
    }

    fun toggleSearchVisible() {
        _uiState.update {
            val next = !it.searchVisible
            it.copy(searchVisible = next, searchQuery = if (!next) "" else it.searchQuery)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun createPlaylist(name: String, initialTrack: AudioTrackItem? = null) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            if (isDuplicatePlaylistName(base, trimmed)) {
                showError("A playlist named \"$trimmed\" already exists")
                return@launch
            }
            val newList = PlaylistItem(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                trackIds = if (initialTrack != null) listOf(initialTrack.id) else emptyList()
            )
            repo.savePlaylists(base + newList)
            showToast("Playlist \"$trimmed\" created")
        }
    }

    fun saveQueueAsPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val s = _uiState.value
        val displayTracks = resolveDisplayedQueueTracks(
            queue = s.queue,
            shuffleEnabled = s.shuffleEnabled,
            shuffleOrderIndices = s.shuffleOrderIndices
        )
        if (displayTracks.isEmpty()) {
            showError("Queue is empty")
            return
        }
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            if (isDuplicatePlaylistName(base, trimmed)) {
                showError("A playlist named \"$trimmed\" already exists")
                return@launch
            }
            val newList = PlaylistItem(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                trackIds = displayTracks.map { it.id }
            )
            repo.savePlaylists(base + newList)
            showToast("Saved ${displayTracks.size} songs to \"$trimmed\"")
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        if (playlistId == PlaylistItem.FAVORITES_ID) {
            showToast("Favorites cannot be renamed")
            return
        }
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            if (isDuplicatePlaylistName(base, trimmed, excludeId = playlistId)) {
                showError("A playlist named \"$trimmed\" already exists")
                return@launch
            }
            val updated = base.map { pl ->
                if (pl.id == playlistId) pl.copy(name = trimmed) else pl
            }
            repo.savePlaylists(updated)
            showToast("Playlist renamed to \"$trimmed\"")
        }
    }

    fun movePlaylistTrack(playlistId: String, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            val updated = base.map { pl ->
                if (pl.id == playlistId) {
                    val all = _uiState.value.allTracks
                    val visibleIds = HashSet<String>(all.size * 2)
                    for (i in all.indices) visibleIds.add(all[i].id)
                    val activeIds = pl.trackIds.filter { it in visibleIds }.toMutableList()
                    if (fromIndex in activeIds.indices && toIndex in activeIds.indices && fromIndex != toIndex) {
                        val moved = activeIds.removeAt(fromIndex)
                        activeIds.add(toIndex, moved)
                        val hiddenIds = pl.trackIds.filterNot { it in visibleIds }
                        pl.copy(trackIds = activeIds + hiddenIds)
                    } else pl
                } else pl
            }
            repo.savePlaylists(updated)
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: AudioTrackItem) {
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            val updated = base.map { pl ->
                if (pl.id == playlistId && !pl.trackIds.contains(track.id)) {
                    pl.copy(trackIds = pl.trackIds + track.id)
                } else pl
            }
            repo.savePlaylists(updated)
            val name = updated.firstOrNull { it.id == playlistId }?.name ?: "Playlist"
            showToast("Added to $name")
        }
    }

    fun toggleTrackInPlaylist(playlistId: String, track: AudioTrackItem) {
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            var added = true
            var targetName = "Playlist"
            val updated = base.map { pl ->
                if (pl.id == playlistId) {
                    targetName = pl.name
                    if (pl.trackIds.contains(track.id)) {
                        added = false
                        pl.copy(trackIds = pl.trackIds.filterNot { it == track.id })
                    } else {
                        added = true
                        pl.copy(trackIds = pl.trackIds + track.id)
                    }
                } else pl
            }
            repo.savePlaylists(updated)
            showToast(if (added) "Added to $targetName" else "Removed from $targetName")
        }
    }

    fun toggleFavorite(track: AudioTrackItem) {
        toggleTrackInPlaylist(PlaylistItem.FAVORITES_ID, track)
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            val updated = base.map { pl ->
                if (pl.id == playlistId) pl.copy(trackIds = pl.trackIds.filterNot { it == trackId }) else pl
            }
            repo.savePlaylists(updated)
            val msg = if (playlistId == PlaylistItem.FAVORITES_ID) "Removed from Favorites" else "Removed from playlist"
            showToast(msg)
        }
    }

    fun deletePlaylist(playlistId: String) {
        if (playlistId == PlaylistItem.FAVORITES_ID) {
            showToast("Favorites cannot be deleted")
            return
        }
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            val updated = base.filterNot { it.id == playlistId }
            repo.savePlaylists(updated)
            _uiState.update {
                if (it.selectedPlaylistId == playlistId) it.copy(selectedPlaylistId = null) else it
            }
            showToast("Playlist deleted")
        }
    }

    fun exportAllPlaylistsToUri(uri: Uri) {
        val stateSnapshot = _uiState.value
        val playlistsSnapshot = ensureFavoritesPlaylist(latestPrefs.playlists)
        if (playlistsSnapshot.isEmpty()) {
            showError("No playlists to back up")
            return
        }
        viewModelScope.launch {
            try {
                val tracksById = buildTrackLookupMap(stateSnapshot)
                val payload = withContext(Dispatchers.Default) {
                    PlaylistBackupManager.encodeJsonBackup(playlistsSnapshot, tracksById)
                }
                writeTextToUri(uri, payload)
                val plWord = if (playlistsSnapshot.size == 1) "playlist" else "playlists"
                val refCount = playlistsSnapshot.sumOf { it.trackIds.size }
                val songWord = if (refCount == 1) "song" else "songs"
                showBanner("Backed up ${playlistsSnapshot.size} $plWord ($refCount $songWord)")
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                showError("Could not save playlist backup file.")
            }
        }
    }

    fun exportPlaylistToUri(playlistId: String, uri: Uri, asM3u8: Boolean) {
        val stateSnapshot = _uiState.value
        val playlist = ensureFavoritesPlaylist(latestPrefs.playlists)
            .firstOrNull { it.id == playlistId }
        if (playlist == null) {
            showError("Playlist not found")
            return
        }
        viewModelScope.launch {
            try {
                val tracksById = buildTrackLookupMap(stateSnapshot)
                val payload = withContext(Dispatchers.Default) {
                    if (asM3u8) {
                        PlaylistBackupManager.encodeM3u8(playlist, tracksById)
                    } else {
                        PlaylistBackupManager.encodeJsonBackup(listOf(playlist), tracksById)
                    }
                }
                writeTextToUri(uri, payload)
                val fmt = if (asM3u8) "M3U8" else "JSON"
                showBanner("Exported \"${playlist.name}\" ($fmt)")
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                showError("Could not export playlist file.")
            }
        }
    }

    fun importPlaylistsFromUri(uri: Uri) {
        val stateSnapshot = _uiState.value
        val availableTracks = stateSnapshot.allTracks + stateSnapshot.hiddenTracks
        if (availableTracks.isEmpty()) {
            showError("Library is empty. Scan your music first, then restore playlists.")
            return
        }
        viewModelScope.launch {
            try {
                val resolver = getApplication<Application>().contentResolver
                val fileNameHint = withContext(Dispatchers.IO) {
                    queryDisplayName(resolver, uri)
                }
                val rawText = withContext(Dispatchers.IO) {
                    readTextWithLimit(resolver, uri, PlaylistBackupManager.MAX_BACKUP_BYTES)
                }
                if (rawText == null) {
                    showError("Backup file is too large (max 5 MB).")
                    return@launch
                }
                val parsed = withContext(Dispatchers.Default) {
                    PlaylistBackupManager.parseBackupContent(rawText, fileNameHint)
                }
                when (parsed) {
                    is ParsedPlaylistBackup.Error -> {
                        showError(parsed.message)
                    }
                    is ParsedPlaylistBackup.Success -> {
                        val existing = ensureFavoritesPlaylist(latestPrefs.playlists)
                        val mergeResult = withContext(Dispatchers.Default) {
                            PlaylistBackupManager.mergeImportedPlaylists(
                                existingPlaylists = existing,
                                imported = parsed.playlists,
                                availableTracks = availableTracks
                            )
                        }
                        if (mergeResult.matchedTracks > 0 || mergeResult.playlistsCreated > 0) {
                            repo.savePlaylists(mergeResult.playlists)
                        }
                        showBanner(mergeResult.formatSummaryMessage())
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                showError("Could not read backup file.")
            }
        }
    }

    private fun buildTrackLookupMap(state: MusicPlayerUiState): Map<String, AudioTrackItem> {
        val map = HashMap<String, AudioTrackItem>((state.allTracks.size + state.hiddenTracks.size) * 2)
        for (track in state.hiddenTracks) {
            map[track.id] = track
        }
        for (track in state.allTracks) {
            map[track.id] = track
        }
        return map
    }

    private suspend fun writeTextToUri(uri: Uri, content: String) {
        withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val stream = try {
                resolver.openOutputStream(uri, "wt")
            } catch (_: Throwable) {
                null
            } ?: resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Cannot open output stream")
            stream.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
    }

    private fun readTextWithLimit(
        resolver: android.content.ContentResolver,
        uri: Uri,
        maxBytes: Int
    ): String? {
        val input = resolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open input stream")
        return input.use { stream ->
            val buffer = ByteArray(8192)
            val output = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    return@use null
                }
                output.write(buffer, 0, read)
            }
            output.toString(Charsets.UTF_8.name())
        }
    }

    private fun queryDisplayName(
        resolver: android.content.ContentResolver,
        uri: Uri
    ): String? {
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        } catch (_: Throwable) {
            uri.lastPathSegment
        }
    }

    fun setSliderThickness(dp: Float) {
        val label = when {
            dp <= 4f -> "Thin"
            dp >= 7.5f -> "Thick"
            else -> "Medium"
        }
        viewModelScope.launch {
            repo.setSliderThickness(dp)
            showToast("Bar thickness: $label")
        }
    }

    fun setDspQualityMode(mode: DspQualityMode) {
        DspEngineController.updateQualityMode(mode)
        viewModelScope.launch {
            repo.setDspQualityMode(mode)
            showToast(mode.label)
        }
    }

    fun setPreserveFormants(enabled: Boolean) {
        DspEngineController.updatePreserveFormants(enabled)
        _uiState.update { it.copy(preserveFormants = enabled) }
        viewModelScope.launch {
            repo.setPreserveFormants(enabled)
            if (_uiState.value.rememberPerTrackEffects) {
                schedulePersistDsp()
            }
            showToast(if (enabled) "Vocal formants preserved" else "Classic pitch scaling")
        }
    }

    fun setRememberPerTrackEffects(enabled: Boolean) {
        viewModelScope.launch {
            repo.setRememberPerTrackEffects(enabled)
            showToast(if (enabled) "Per-track effects ON" else "Global effects ON")
        }
    }

    fun setSeekStepSeconds(sec: Int) {
        viewModelScope.launch {
            repo.setSeekStepSeconds(sec)
            showToast("Seek jump: ${sec}s")
        }
    }

    fun setPitchStepSemitones(step: Float) {
        viewModelScope.launch {
            repo.setPitchStepSemitones(step)
            showToast("Pitch step: ${String.format(Locale.US, "%.2f", step)}")
        }
    }

    fun setBackgroundPlaybackEnabled(enabled: Boolean) {
        DspEngineController.updateBackgroundPlaybackEnabled(enabled)
        viewModelScope.launch {
            repo.setBackgroundPlaybackEnabled(enabled)
            showToast(if (enabled) "Background playback ON" else "Stops audio when app is closed")
        }
    }

    fun setPauseOnHeadsetUnplug(enabled: Boolean) {
        DspEngineController.updatePauseOnHeadsetUnplug(enabled)
        viewModelScope.launch {
            repo.setPauseOnHeadsetUnplug(enabled)
            showToast(if (enabled) "Pause on headset unplug ON" else "Pause on headset unplug OFF")
        }
    }

    fun setIgnoreAudioFocus(enabled: Boolean) {
        DspEngineController.updateIgnoreAudioFocus(enabled)
        viewModelScope.launch {
            repo.setIgnoreAudioFocus(enabled)
            showToast(if (enabled) "Keep playing over other apps ON" else "Keep playing over other apps OFF")
        }
    }

    fun setAutoDetectNewSongs(enabled: Boolean) {
        viewModelScope.launch {
            repo.setAutoDetectNewSongs(enabled)
            showToast(if (enabled) "Auto-detect new songs ON" else "Auto-detect new songs OFF")
        }
    }

    fun setMusicFilesOnly(enabled: Boolean) {
        viewModelScope.launch {
            repo.setMusicFilesOnly(enabled)
            showToast(if (enabled) "Showing music tracks only" else "Showing all audio files")
        }
    }

    fun setMinTrackDurationSec(sec: Int) {
        viewModelScope.launch {
            repo.setMinTrackDurationSec(sec)
            showToast("Min track length: ${sec}s")
        }
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch {
            repo.setSortOrder(order)
            showToast("Sorted: ${order.label}")
        }
    }

    fun setAccentTheme(theme: AppAccentTheme) {
        viewModelScope.launch {
            repo.setAccentTheme(theme)
            showToast("Theme: ${theme.label}")
        }
    }

    fun stopPlaybackCompletely() {
        DspEngineController.cancelSleepTimer()
        positionJob?.cancel()
        mediaController?.let { controller ->
            controller.pause()
            controller.stop()
        }
        _uiState.update {
            it.copy(
                isPlaying = false,
                sleepTimerRemainingSec = 0,
                sleepTimerSelectedMinutes = 0
            )
        }
        val app = getApplication<Application>()
        try {
            app.stopService(Intent(app, PlaybackService::class.java))
        } catch (_: Throwable) {
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        DspEngineController.setSleepTimerMinutes(minutes)
        when {
            minutes == DspEngineController.SLEEP_TIMER_END_OF_TRACK -> showToast("Sleep timer: End of track")
            minutes <= 0 -> showToast("Sleep timer off")
            else -> showToast("Sleep timer: ${minutes}m")
        }
    }

    fun showToast(message: String) {
        if (_uiState.value.toastIsError && _uiState.value.toastMessage != null) return
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message, toastIsError = false) }
        toastJob = viewModelScope.launch {
            delay(2600L)
            _uiState.update { it.copy(toastMessage = null, toastIsError = false) }
        }
    }

    fun showBanner(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message, toastIsError = false) }
        toastJob = viewModelScope.launch {
            delay(4200L)
            _uiState.update { it.copy(toastMessage = null, toastIsError = false) }
        }
    }

    fun showError(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message, toastIsError = true) }
        toastJob = viewModelScope.launch {
            delay(4200L)
            _uiState.update { it.copy(toastMessage = null, toastIsError = false) }
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = null, toastIsError = false) }
    }

    fun persistCurrentSessionNow(useDetachedScope: Boolean = false) {
        val s = _uiState.value
        val track = s.currentTrack ?: return
        val controllerPos = mediaController?.currentPosition?.takeIf { it >= 0L }
        val rawPos = controllerPos ?: _progressState.value.positionMs
        val posMs = if (track.durationMs > 0L) rawPos.coerceIn(0L, track.durationMs) else rawPos.coerceAtLeast(0L)
        val queueIds = if (isCustomQueue) s.queue.take(500).map { it.id } else emptyList()
        val customQueueFlag = isCustomQueue
        val repeat = s.repeatMode
        val shuffle = s.shuffleEnabled
        val shuffleOrderIds = if (shuffle && s.shuffleOrderIndices.size == s.queue.size) {
            s.shuffleOrderIndices.take(500).mapNotNull { s.queue.getOrNull(it)?.id }
        } else {
            emptyList()
        }
        val shuffleHistoryIds = if (shuffle) {
            DspEngineController.getShuffleHistorySnapshot(30)
        } else {
            emptyList()
        }
        lastPersistedSessionAtMs = System.currentTimeMillis()
        val targetScope = if (useDetachedScope) persistScope else viewModelScope
        targetScope.launch {
            try {
                repo.savePlaybackSession(
                    trackId = track.id,
                    trackUri = track.uri,
                    positionMs = posMs,
                    queueIds = queueIds,
                    isCustomQueue = customQueueFlag,
                    repeatMode = repeat,
                    shuffleEnabled = shuffle,
                    shuffleOrderIds = shuffleOrderIds,
                    shuffleHistoryIds = shuffleHistoryIds
                )
            } catch (_: Throwable) {
            }
        }
    }

    private fun syncCurrentItemFromPlayer() {
        val controller = mediaController ?: return
        val idx = controller.currentMediaItemIndex
        val q = _uiState.value.queue
        if (idx in q.indices) {
            val track = q[idx]
            val prev = _uiState.value.currentTrack
            val skipPresetSwap = suppressNextTransitionPresetSync
            suppressNextTransitionPresetSync = false
            if (!skipPresetSwap && prev != null && prev.id != track.id) {
                if (_uiState.value.rememberPerTrackEffects) {
                    saveDspJob?.cancel()
                    saveDspJob = null
                }
                persistCurrentTrackPresetIfNeeded()
                restoreTrackPresetIfNeeded(track)
            }
            val dur = controller.duration.takeIf { it > 0L } ?: track.durationMs
            _progressState.value = PlaybackProgress(
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = dur
            )
            _uiState.update {
                it.copy(
                    currentQueueIndex = idx,
                    currentTrack = track
                )
            }
            if (prev?.id != track.id) {
                persistCurrentSessionNow()
            }
        }
    }

    private fun startPositionPolling() {
        positionJob?.cancel()
        positionJob = viewModelScope.launch {
            while (isActive) {
                val p = mediaController
                if (p != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = resolveKnownDurationMs(p)
                    propagateDiscoveredDuration(p.duration)
                    _progressState.value = PlaybackProgress(positionMs = pos, durationMs = dur)
                    val now = System.currentTimeMillis()
                    if (now - lastPersistedSessionAtMs >= 3000L) {
                        persistCurrentSessionNow()
                    }
                }
                delay(200L)
            }
        }
    }

    private fun stopPositionPolling() {
        positionJob?.cancel()
    }

    private fun AudioTrackItem.toMediaItem(): MediaItem {
        // Use our app-scoped sentinel artwork URI so Media3 always calls
        // EmbeddedTrackBitmapLoader.loadBitmapFromMetadata(...) — returning either
        // strictly this track's embedded picture or the Music Note placeholder bitmap.
        val sentinelArtUri = EmbeddedTrackBitmapLoader.buildSentinelArtworkUri(uri)
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(sentinelArtUri)
        val builder = MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(uri))
            .setMediaMetadata(metaBuilder.build())
        if (mimeType.startsWith("audio/") && mimeType != "audio/*") {
            builder.setMimeType(mimeType)
        }
        return builder.build()
    }

    override fun onCleared() {
        persistCurrentSessionNow(useDetachedScope = true)
        super.onCleared()
        positionJob?.cancel()
        exportJob?.cancel()
        rebuildJob?.cancel()
        refreshJob?.cancel()
        mediaObserverDebounceJob?.cancel()
        mediaStoreObserver?.let {
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(it)
            } catch (_: Throwable) {
            }
        }
        mediaStoreObserver = null
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }
}

internal fun resolveSavedShuffleOrder(
    queueIds: List<String>,
    savedOrderIds: List<String>
): List<Int>? {
    if (queueIds.isEmpty() || savedOrderIds.size != queueIds.size) return null
    val pools = HashMap<String, ArrayDeque<Int>>(queueIds.size * 2)
    queueIds.forEachIndexed { idx, id ->
        pools.getOrPut(id) { ArrayDeque() }.addLast(idx)
    }
    val mapped = ArrayList<Int>(queueIds.size)
    for (savedId in savedOrderIds) {
        val pool = pools[savedId] ?: return null
        if (pool.isEmpty()) return null
        mapped.add(pool.removeFirst())
    }
    return mapped
}

internal fun resolveDisplayedQueueTracks(
    queue: List<AudioTrackItem>,
    shuffleEnabled: Boolean,
    shuffleOrderIndices: List<Int>
): List<AudioTrackItem> {
    if (shuffleEnabled && shuffleOrderIndices.size == queue.size) {
        return shuffleOrderIndices.mapNotNull { queue.getOrNull(it) }
    }
    return queue
}

internal fun isDuplicatePlaylistName(
    playlists: List<PlaylistItem>,
    candidateName: String,
    excludeId: String? = null
): Boolean {
    val normalized = candidateName.trim()
    if (normalized.isEmpty()) return false
    return playlists.any { pl ->
        pl.id != excludeId && pl.name.trim().equals(normalized, ignoreCase = true)
    }
}

