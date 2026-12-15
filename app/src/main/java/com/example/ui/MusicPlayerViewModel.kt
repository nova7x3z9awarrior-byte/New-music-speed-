package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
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
import com.example.audio.AudioRecorderHelper
import com.example.audio.DspEngineController
import com.example.audio.DspQualityMode
import com.example.audio.ExportConfig
import com.example.audio.PlaybackService
import com.example.audio.ReverbPreset
import com.example.data.AppAccentTheme
import com.example.data.AppPreferences
import com.example.data.AppSettingsRepository
import com.example.data.AudioTrackItem
import com.example.data.ExportFormat
import com.example.data.LibraryTab
import com.example.data.MediaLibraryScanner
import com.example.data.PlaybackProgress
import com.example.data.PlaylistItem
import com.example.data.RepeatModeState
import com.example.data.SortOrder
import com.example.data.TrackDspPreset
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import java.util.Locale
import java.util.UUID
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
    val queue: List<AudioTrackItem> = emptyList(),
    val currentQueueIndex: Int = -1,
    val currentTrack: AudioTrackItem? = null,
    val isPlaying: Boolean = false,
    val tempoPercent: Float = 100f,
    val pitchSemitones: Float = 0f,
    val linkTempoAndPitch: Boolean = false,
    val reverbEnabled: Boolean = false,
    val reverbPreset: ReverbPreset = ReverbPreset.ROOM,
    val repeatMode: RepeatModeState = RepeatModeState.ALL,
    val shuffleEnabled: Boolean = false,
    val activeTab: LibraryTab = LibraryTab.SONGS,
    val searchVisible: Boolean = false,
    val searchQuery: String = "",
    val selectedGroupFilter: String? = null,
    val selectedPlaylistId: String? = null,
    val playlists: List<PlaylistItem> = emptyList(),
    val sliderThicknessDp: Float = 6f,
    val dspQualityMode: DspQualityMode = DspQualityMode.SMOOTH_LOW_END,
    val rememberPerTrackEffects: Boolean = false,
    val seekStepSeconds: Int = 10,
    val pitchStepSemitones: Float = 0.10f,
    val backgroundPlaybackEnabled: Boolean = true,
    val pauseOnHeadsetUnplug: Boolean = true,
    val autoDetectNewSongs: Boolean = true,
    val musicFilesOnly: Boolean = false,
    val minTrackDurationSec: Int = 1,
    val sortOrder: SortOrder = SortOrder.DATE_NEWEST,
    val accentTheme: AppAccentTheme = AppAccentTheme.SOLID_ORANGE,
    val sleepTimerRemainingSec: Int = 0,
    val sleepTimerSelectedMinutes: Int = 0,
    val hasAudioPermission: Boolean = false,
    val isScanning: Boolean = false,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val recordingAmplitude: Float = 0f,
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val exportTrackTitle: String = "",
    val toastMessage: String? = null
) {
    val nextTrack: AudioTrackItem?
        get() {
            if (queue.isEmpty() || currentQueueIndex < 0) return null
            return when (repeatMode) {
                RepeatModeState.ONE -> queue.getOrNull(currentQueueIndex)
                RepeatModeState.OFF -> queue.getOrNull(currentQueueIndex + 1)
                RepeatModeState.ALL -> {
                    if (queue.size == 1) queue.first()
                    else queue[(currentQueueIndex + 1) % queue.size]
                }
            }
        }
}

class MusicPlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppSettingsRepository(application)
    private val scanner = MediaLibraryScanner(application)
    private val recorderHelper = AudioRecorderHelper(application)
    private val audioExporter = AudioExporter(application)

    private val _uiState = MutableStateFlow(MusicPlayerUiState())
    val uiState: StateFlow<MusicPlayerUiState> = _uiState.asStateFlow()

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
    private var sleepTimerJob: Job? = null
    private var recordingJob: Job? = null
    private var toastJob: Job? = null
    private var saveDspJob: Job? = null
    private var paramSyncJob: Job? = null
    private var exportJob: Job? = null
    private var mediaObserverDebounceJob: Job? = null
    private var mediaStoreObserver: ContentObserver? = null

    private var lastParamSyncMs: Long = 0L
    private var isCustomQueue: Boolean = false
    private var pendingQueueAndIndex: Pair<List<AudioTrackItem>, Int>? = null
    private var deviceTracksCache: List<AudioTrackItem> = emptyList()
    private var recordedTracksCache: List<AudioTrackItem> = emptyList()
    private var exportedTracksCache: List<AudioTrackItem> = emptyList()
    private var latestPrefs = AppPreferences()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startPositionPolling() else stopPositionPolling()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncCurrentItemFromPlayer()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = mediaController ?: return
            val dur = p.duration.takeIf { it > 0L } ?: _uiState.value.currentTrack?.durationMs ?: 0L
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
            _uiState.update { it.copy(isPlaying = false) }
            stopPositionPolling()
            showToast("Playback error (${error.errorCodeName})")
        }
    }

    init {
        viewModelScope.launch {
            val initial = repo.preferencesFlow.first()
            latestPrefs = initial
            DspEngineController.hasInitializedFromPrefs = true
            DspEngineController.updateQualityMode(initial.dspQualityMode)
            DspEngineController.updateTempoAndPitch(initial.globalTempoPercent, initial.globalPitchSemitones)
            DspEngineController.updateReverb(initial.globalReverbEnabled, initial.globalReverbPreset)
            DspEngineController.updateBackgroundPlaybackEnabled(initial.backgroundPlaybackEnabled)
            DspEngineController.updatePauseOnHeadsetUnplug(initial.pauseOnHeadsetUnplug)

            _uiState.update {
                it.copy(
                    tempoPercent = initial.globalTempoPercent,
                    pitchSemitones = initial.globalPitchSemitones,
                    linkTempoAndPitch = initial.linkTempoAndPitch,
                    reverbEnabled = initial.globalReverbEnabled,
                    reverbPreset = initial.globalReverbPreset,
                    sliderThicknessDp = initial.sliderThicknessDp,
                    dspQualityMode = initial.dspQualityMode,
                    rememberPerTrackEffects = initial.rememberPerTrackEffects,
                    seekStepSeconds = initial.seekStepSeconds,
                    pitchStepSemitones = initial.pitchStepSemitones,
                    backgroundPlaybackEnabled = initial.backgroundPlaybackEnabled,
                    pauseOnHeadsetUnplug = initial.pauseOnHeadsetUnplug,
                    autoDetectNewSongs = initial.autoDetectNewSongs,
                    musicFilesOnly = initial.musicFilesOnly,
                    minTrackDurationSec = initial.minTrackDurationSec,
                    sortOrder = initial.sortOrder,
                    accentTheme = initial.accentTheme,
                    playlists = initial.playlists
                )
            }
            refreshLibrary(hasPermission = _uiState.value.hasAudioPermission, showScanBar = true)

            repo.preferencesFlow.collect { prefs ->
                val minDurChanged = prefs.minTrackDurationSec != latestPrefs.minTrackDurationSec
                val musicOnlyChanged = prefs.musicFilesOnly != latestPrefs.musicFilesOnly
                val autoDetectChanged = prefs.autoDetectNewSongs != latestPrefs.autoDetectNewSongs
                latestPrefs = prefs
                DspEngineController.updateBackgroundPlaybackEnabled(prefs.backgroundPlaybackEnabled)
                DspEngineController.updatePauseOnHeadsetUnplug(prefs.pauseOnHeadsetUnplug)

                _uiState.update {
                    it.copy(
                        sliderThicknessDp = prefs.sliderThicknessDp,
                        dspQualityMode = prefs.dspQualityMode,
                        rememberPerTrackEffects = prefs.rememberPerTrackEffects,
                        linkTempoAndPitch = prefs.linkTempoAndPitch,
                        seekStepSeconds = prefs.seekStepSeconds,
                        pitchStepSemitones = prefs.pitchStepSemitones,
                        backgroundPlaybackEnabled = prefs.backgroundPlaybackEnabled,
                        pauseOnHeadsetUnplug = prefs.pauseOnHeadsetUnplug,
                        autoDetectNewSongs = prefs.autoDetectNewSongs,
                        musicFilesOnly = prefs.musicFilesOnly,
                        minTrackDurationSec = prefs.minTrackDurationSec,
                        sortOrder = prefs.sortOrder,
                        accentTheme = prefs.accentTheme,
                        playlists = prefs.playlists
                    )
                }
                if (autoDetectChanged) {
                    updateMediaStoreObserver()
                }
                if ((minDurChanged || musicOnlyChanged) && _uiState.value.hasAudioPermission) {
                    refreshLibrary(hasPermission = true, showScanBar = true)
                } else {
                    rebuildAllTracksList()
                }
            }
        }
        connectMediaController()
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

        val summaries = key.playlists
            .let { list ->
                if (query.isEmpty()) list
                else list.filter { it.name.lowercase().contains(query) }
            }
            .map { pl ->
                val validCount = pl.trackIds.count { tracksById.containsKey(it) }
                PlaylistSummary(playlist = pl, validTrackCount = validCount)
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
                    // Reattach to an active background playback session cleanly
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
                                add(
                                    AudioTrackItem(
                                        id = item.mediaId.ifBlank { "bg_$i" },
                                        title = meta.title?.toString()?.takeIf { it.isNotBlank() } ?: "Audio Track",
                                        artist = meta.artist?.toString()?.takeIf { it.isNotBlank() } ?: "<unknown artist>",
                                        album = meta.albumTitle?.toString()?.takeIf { it.isNotBlank() } ?: "Music",
                                        folderName = "Music",
                                        uri = uriStr,
                                        durationMs = 0L,
                                        albumArtUri = meta.artworkUri?.toString()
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
                    isCustomQueue = true
                    _uiState.update {
                        it.copy(
                            queue = reconstructed,
                            currentQueueIndex = activeIdx,
                            currentTrack = activeTrack,
                            isPlaying = controller.isPlaying,
                            repeatMode = repeat,
                            shuffleEnabled = controller.shuffleModeEnabled,
                            tempoPercent = DspEngineController.currentTempoPercent,
                            pitchSemitones = DspEngineController.currentPitchSemitones,
                            reverbEnabled = DspEngineController.currentReverbEnabled,
                            reverbPreset = DspEngineController.currentReverbPreset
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
                    applyDspToPlayer(immediate = true)
                    if (pending != null) {
                        setQueueAndPlay(pending.first, pending.second)
                    }
                }
            } catch (_: Throwable) {
            }
        }, ContextCompat.getMainExecutor(context))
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
        showScanBar: Boolean = true
    ) {
        viewModelScope.launch {
            if (showScanBar) {
                _uiState.update { it.copy(isScanning = true) }
            }
            if (hasPermission) {
                val minMs = (latestPrefs.minTrackDurationSec.coerceAtLeast(1)) * 1000L
                deviceTracksCache = scanner.scanDeviceMediaStore(
                    minDurationMs = minMs,
                    musicFilesOnly = latestPrefs.musicFilesOnly
                )
            } else {
                deviceTracksCache = emptyList()
            }
            recordedTracksCache = scanner.scanAppRecordings()
            exportedTracksCache = scanner.scanAppExports()
            rebuildAllTracksList()
            _uiState.update { it.copy(isScanning = false) }
        }
    }

    private fun rebuildAllTracksList() {
        val combined = LinkedHashMap<String, AudioTrackItem>()
        recordedTracksCache.forEach { combined[it.uri] = it }
        exportedTracksCache.forEach { combined[it.uri] = it }
        latestPrefs.importedTracks.forEach { combined[it.uri] = it }
        deviceTracksCache.forEach { combined[it.uri] = it }

        val rawList = combined.values.toList()
        val sorted = when (latestPrefs.sortOrder) {
            SortOrder.DATE_NEWEST -> rawList.sortedByDescending { it.dateAddedSec }
            SortOrder.DATE_OLDEST -> rawList.sortedBy { it.dateAddedSec }
            SortOrder.TITLE_ASC -> rawList.sortedBy { it.title.lowercase() }
            SortOrder.TITLE_DESC -> rawList.sortedByDescending { it.title.lowercase() }
            SortOrder.ARTIST_ASC -> rawList.sortedWith(
                compareBy<AudioTrackItem> { it.artist.lowercase() }.thenBy { it.title.lowercase() }
            )
            SortOrder.DURATION_DESC -> rawList.sortedByDescending { it.durationMs }
        }

        val sortedById = sorted.associateBy { it.id }

        _uiState.update { state ->
            val hasLoadedControllerItems = (mediaController?.mediaItemCount ?: 0) > 0
            val updatedQueue = when {
                state.queue.isEmpty() -> sorted
                sorted.isEmpty() && !state.isPlaying -> emptyList()
                !isCustomQueue && !hasLoadedControllerItems -> sorted
                else -> state.queue.map { qTrack -> sortedById[qTrack.id] ?: qTrack }
            }
            val current = (state.currentTrack?.let { sortedById[it.id] ?: it }) ?: updatedQueue.firstOrNull()
            val idx = if (current != null) updatedQueue.indexOfFirst { it.id == current.id } else -1
            if (_progressState.value.durationMs <= 0L && current != null && current.durationMs > 0L) {
                _progressState.value = _progressState.value.copy(durationMs = current.durationMs)
            }
            state.copy(
                allTracks = sorted,
                queue = updatedQueue,
                currentTrack = current,
                currentQueueIndex = idx
            )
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
            }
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
                showToast("Added ${folderTracks.size} tracks from folder")
            } else {
                showToast("No audio files found in folder")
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

    fun renameRecording(track: AudioTrackItem, newName: String) {
        if (!track.isRecorded && !track.isExported) return
        viewModelScope.launch {
            val renamed = scanner.renameLocalFile(track, newName)
            if (renamed == null) {
                showToast("Could not rename file")
                return@launch
            }
            recordedTracksCache = scanner.scanAppRecordings()
            exportedTracksCache = scanner.scanAppExports()
            _uiState.update { state ->
                val newQueue = state.queue.map { if (it.id == track.id) renamed else it }
                val newCurrent = if (state.currentTrack?.id == track.id) renamed else state.currentTrack
                state.copy(queue = newQueue, currentTrack = newCurrent)
            }
            rebuildAllTracksList()
            showToast("Renamed to ${renamed.title}")
        }
    }

    fun deleteRecording(track: AudioTrackItem) {
        if (!track.isRecorded && !track.isExported) return
        viewModelScope.launch {
            val deleted = scanner.deleteLocalFile(track)
            if (!deleted) {
                showToast("Could not delete file")
                return@launch
            }
            removeTrackFromQueueById(track.id)
            val cleanedPlaylists = latestPrefs.playlists.map { pl ->
                pl.copy(trackIds = pl.trackIds.filterNot { it == track.id })
            }
            if (cleanedPlaylists != latestPrefs.playlists) {
                repo.savePlaylists(cleanedPlaylists)
            }
            recordedTracksCache = scanner.scanAppRecordings()
            exportedTracksCache = scanner.scanAppExports()
            rebuildAllTracksList()
            showToast("Deleted ${track.title}")
        }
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
        _uiState.update { it.copy(shuffleEnabled = false) }
        mediaController?.shuffleModeEnabled = false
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

    private fun setQueueAndPlay(queueList: List<AudioTrackItem>, startIndex: Int) {
        val controller = mediaController
        val targetTrack = queueList.getOrNull(startIndex) ?: return

        persistCurrentTrackPresetIfNeeded()
        restoreTrackPresetIfNeeded(targetTrack)

        _progressState.value = PlaybackProgress(positionMs = 0L, durationMs = targetTrack.durationMs)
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
            controller.setMediaItems(mediaItems, startIndex, 0L)
            applyDspToPlayer(immediate = true)
            controller.prepare()
            controller.play()
        } else {
            pendingQueueAndIndex = queueList to startIndex
        }
    }

    fun togglePlayPause() {
        val controller = mediaController
        val state = _uiState.value
        if (controller == null) return

        if (controller.mediaItemCount == 0 && state.queue.isNotEmpty()) {
            val idx = state.currentQueueIndex.coerceAtLeast(0)
            setQueueAndPlay(state.queue, idx)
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
        val dur = _progressState.value.durationMs.coerceAtLeast(0L)
        val clamped = positionMs.coerceIn(0L, dur)
        _progressState.value = _progressState.value.copy(positionMs = clamped)
        mediaController?.seekTo(clamped)
    }

    fun seekRelative(deltaSeconds: Int) {
        val current = mediaController?.currentPosition ?: _progressState.value.positionMs
        seekTo(current + deltaSeconds * 1000L)
    }

    fun skipToNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        } else if (_uiState.value.queue.isNotEmpty()) {
            setQueueAndPlay(_uiState.value.queue, 0)
        }
    }

    fun skipToPrevious() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 3500L) {
            controller.seekTo(0L)
            _progressState.value = _progressState.value.copy(positionMs = 0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
        } else if (_uiState.value.queue.isNotEmpty()) {
            setQueueAndPlay(_uiState.value.queue, _uiState.value.queue.lastIndex)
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
        val mutable = state.queue.toMutableList()
        val insertAt = (state.currentQueueIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, track)
        _uiState.update { it.copy(queue = mutable) }
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            controller.addMediaItem(insertAt.coerceAtMost(controller.mediaItemCount), track.toMediaItem())
        }
        showToast("Playing next: ${track.title}")
    }

    fun enqueueAddToEnd(track: AudioTrackItem) {
        isCustomQueue = true
        val mutable = _uiState.value.queue.toMutableList()
        mutable.add(track)
        _uiState.update { it.copy(queue = mutable) }
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            controller.addMediaItem(track.toMediaItem())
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
        if (controller != null && index < controller.mediaItemCount) {
            controller.removeMediaItem(index)
        }

        if (mutable.isEmpty()) {
            stopPlaybackCompletely()
            _uiState.update {
                it.copy(
                    queue = emptyList(),
                    currentQueueIndex = -1,
                    currentTrack = null
                )
            }
            _progressState.value = PlaybackProgress()
            return
        }

        val newIdx = when {
            index < state.currentQueueIndex -> state.currentQueueIndex - 1
            index == state.currentQueueIndex -> index.coerceAtMost(mutable.lastIndex)
            else -> state.currentQueueIndex
        }.coerceIn(0, mutable.lastIndex)

        _uiState.update {
            it.copy(
                queue = mutable,
                currentQueueIndex = newIdx,
                currentTrack = mutable.getOrNull(newIdx)
            )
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

    fun clearQueue() {
        isCustomQueue = true
        mediaController?.clearMediaItems()
        stopPlaybackCompletely()
        _uiState.update {
            it.copy(
                queue = emptyList(),
                currentQueueIndex = -1,
                currentTrack = null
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
        val msg = when (next) {
            RepeatModeState.ALL -> "Repeat: All"
            RepeatModeState.ONE -> "Repeat: One (1)"
            RepeatModeState.OFF -> "Repeat: Off"
        }
        showToast(msg)
    }

    fun toggleShuffle() {
        val next = !_uiState.value.shuffleEnabled
        _uiState.update { it.copy(shuffleEnabled = next) }
        mediaController?.shuffleModeEnabled = next
        showToast(if (next) "Shuffle On" else "Shuffle Off")
    }

    // --- DSP Controls (Tempo, Pitch, Reverb, Link Mode) ---

    fun setLinkTempoAndPitch(enabled: Boolean) {
        viewModelScope.launch {
            repo.setLinkTempoAndPitch(enabled)
            showToast(if (enabled) "Tempo & Pitch linked" else "Tempo & Pitch unlinked")
        }
    }

    fun toggleLinkTempoAndPitch() {
        setLinkTempoAndPitch(!_uiState.value.linkTempoAndPitch)
    }

    fun setTempoPercent(tempo: Float, immediateSync: Boolean = false) {
        val clamped = tempo.coerceIn(25f, 200f).roundToInt().toFloat()
        val linked = _uiState.value.linkTempoAndPitch
        val newPitch = if (linked) {
            val raw = (12.0 * ln((clamped / 100f).coerceIn(0.25f, 2.0f).toDouble()) / ln(2.0)).toFloat()
            ((raw.coerceIn(-12f, 12f) * 20f).roundToInt()) / 20f
        } else {
            _uiState.value.pitchSemitones
        }

        if (_uiState.value.tempoPercent == clamped && _uiState.value.pitchSemitones == newPitch) return
        _uiState.update { it.copy(tempoPercent = clamped, pitchSemitones = newPitch) }
        applyDspToPlayer(immediate = immediateSync)
        schedulePersistDsp()
    }

    fun stepTempo(delta: Float) {
        setTempoPercent(_uiState.value.tempoPercent + delta, immediateSync = true)
    }

    fun resetTempo() {
        setTempoPercent(100f, immediateSync = true)
        showToast("Tempo reset to 100%")
    }

    fun setPitchSemitones(semitones: Float, immediateSync: Boolean = false) {
        val roundedPitch = ((semitones.coerceIn(-12f, 12f) * 20f).roundToInt()) / 20f
        val linked = _uiState.value.linkTempoAndPitch
        val newTempo = if (linked) {
            (100.0 * 2.0.pow(roundedPitch / 12.0)).roundToInt().toFloat().coerceIn(25f, 200f)
        } else {
            _uiState.value.tempoPercent
        }
        if (_uiState.value.pitchSemitones == roundedPitch && _uiState.value.tempoPercent == newTempo) return
        _uiState.update { it.copy(pitchSemitones = roundedPitch, tempoPercent = newTempo) }
        applyDspToPlayer(immediate = immediateSync)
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
        _uiState.update { it.copy(pitchSemitones = next, tempoPercent = newTempo) }
        applyDspToPlayer(immediate = true)
        schedulePersistDsp()
    }

    fun resetPitch() {
        setPitchSemitones(0f, immediateSync = true)
        showToast("Pitch reset to 0.00")
    }

    fun toggleReverb() {
        val next = !_uiState.value.reverbEnabled
        val preset = _uiState.value.reverbPreset
        _uiState.update { it.copy(reverbEnabled = next) }
        DspEngineController.updateReverb(next, preset)
        schedulePersistDsp()
        showToast(if (next) "Reverb On (${preset.label})" else "Reverb Off")
    }

    fun selectReverbPreset(preset: ReverbPreset) {
        _uiState.update { it.copy(reverbEnabled = true, reverbPreset = preset) }
        DspEngineController.updateReverb(true, preset)
        schedulePersistDsp()
        showToast("Reverb: ${preset.label}")
    }

    fun resetReverb() {
        _uiState.update { it.copy(reverbEnabled = false, reverbPreset = ReverbPreset.ROOM) }
        DspEngineController.updateReverb(false, ReverbPreset.ROOM)
        schedulePersistDsp()
        showToast("Reverb reset")
    }

    fun resetAllEffects() {
        _uiState.update {
            it.copy(
                tempoPercent = 100f,
                pitchSemitones = 0f,
                reverbEnabled = false,
                reverbPreset = ReverbPreset.ROOM
            )
        }
        applyDspToPlayer(immediate = true)
        schedulePersistDsp()
        showToast("All effects reset")
    }

    private fun applyDspToPlayer(immediate: Boolean = false) {
        val s = _uiState.value
        DspEngineController.updateTempoAndPitch(s.tempoPercent, s.pitchSemitones)
        DspEngineController.updateReverb(s.reverbEnabled, s.reverbPreset)

        if (immediate) {
            paramSyncJob?.cancel()
            lastParamSyncMs = System.currentTimeMillis()
            mediaController?.playbackParameters =
                DspEngineController.buildPlaybackParameters(s.tempoPercent, s.pitchSemitones)
        } else {
            // Live DSP parameters are already pushed directly via DspEngineController;
            // debounce MediaSession PlaybackParameters IPC to avoid audio clock hitches while dragging.
            paramSyncJob?.cancel()
            paramSyncJob = viewModelScope.launch {
                delay(220L)
                val latest = _uiState.value
                lastParamSyncMs = System.currentTimeMillis()
                mediaController?.playbackParameters =
                    DspEngineController.buildPlaybackParameters(latest.tempoPercent, latest.pitchSemitones)
            }
        }
    }

    private fun schedulePersistDsp() {
        saveDspJob?.cancel()
        saveDspJob = viewModelScope.launch {
            delay(450L)
            val s = _uiState.value
            repo.saveGlobalDsp(s.tempoPercent, s.pitchSemitones, s.reverbEnabled, s.reverbPreset)
            if (s.rememberPerTrackEffects && s.currentTrack != null) {
                val map = latestPrefs.trackPresets.toMutableMap()
                map[s.currentTrack.id] = TrackDspPreset(
                    tempoPercent = s.tempoPercent,
                    pitchSemitones = s.pitchSemitones,
                    reverbEnabled = s.reverbEnabled,
                    reverbPreset = s.reverbPreset
                )
                repo.saveTrackPresets(map)
            }
        }
    }

    private fun persistCurrentTrackPresetIfNeeded() {
        val s = _uiState.value
        if (!s.rememberPerTrackEffects || s.currentTrack == null) return
        val map = latestPrefs.trackPresets.toMutableMap()
        map[s.currentTrack.id] = TrackDspPreset(
            tempoPercent = s.tempoPercent,
            pitchSemitones = s.pitchSemitones,
            reverbEnabled = s.reverbEnabled,
            reverbPreset = s.reverbPreset
        )
        viewModelScope.launch { repo.saveTrackPresets(map) }
    }

    private fun restoreTrackPresetIfNeeded(track: AudioTrackItem) {
        if (!_uiState.value.rememberPerTrackEffects) return
        val saved = latestPrefs.trackPresets[track.id] ?: TrackDspPreset()
        _uiState.update {
            it.copy(
                tempoPercent = saved.tempoPercent,
                pitchSemitones = saved.pitchSemitones,
                reverbEnabled = saved.reverbEnabled,
                reverbPreset = saved.reverbPreset
            )
        }
        applyDspToPlayer(immediate = true)
    }

    // --- Export Audio ---

    fun startExport(track: AudioTrackItem, format: ExportFormat) {
        if (_uiState.value.isExporting) return
        val s = _uiState.value
        val config = ExportConfig(
            track = track,
            format = format,
            tempoPercent = s.tempoPercent,
            pitchSemitones = s.pitchSemitones,
            reverbEnabled = s.reverbEnabled,
            reverbPreset = s.reverbPreset,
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
                    rebuildAllTracksList()
                } else if (_uiState.value.hasAudioPermission) {
                    refreshLibrary(hasPermission = true, showScanBar = false)
                }
                showToast("Exported: ${result.displayLocation}")
            } catch (_: CancellationException) {
                showToast("Export cancelled")
            } catch (t: Throwable) {
                showToast("Export failed: ${t.message ?: "Unsupported format"}")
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
            val newList = PlaylistItem(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                trackIds = if (initialTrack != null) listOf(initialTrack.id) else emptyList()
            )
            repo.savePlaylists(latestPrefs.playlists + newList)
            showToast("Playlist \"$trimmed\" created")
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: AudioTrackItem) {
        viewModelScope.launch {
            val updated = latestPrefs.playlists.map { pl ->
                if (pl.id == playlistId && !pl.trackIds.contains(track.id)) {
                    pl.copy(trackIds = pl.trackIds + track.id)
                } else pl
            }
            repo.savePlaylists(updated)
            val name = updated.firstOrNull { it.id == playlistId }?.name ?: "Playlist"
            showToast("Added to $name")
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        viewModelScope.launch {
            val updated = latestPrefs.playlists.map { pl ->
                if (pl.id == playlistId) pl.copy(trackIds = pl.trackIds.filterNot { it == trackId }) else pl
            }
            repo.savePlaylists(updated)
            showToast("Removed from playlist")
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            val updated = latestPrefs.playlists.filterNot { it.id == playlistId }
            repo.savePlaylists(updated)
            _uiState.update {
                if (it.selectedPlaylistId == playlistId) it.copy(selectedPlaylistId = null) else it
            }
            showToast("Playlist deleted")
        }
    }

    fun setSliderThickness(dp: Float) {
        viewModelScope.launch {
            repo.setSliderThickness(dp)
            showToast("Bar thickness: ${dp.toInt()}px")
        }
    }

    fun setDspQualityMode(mode: DspQualityMode) {
        DspEngineController.updateQualityMode(mode)
        viewModelScope.launch {
            repo.setDspQualityMode(mode)
            showToast(mode.label)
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
            showToast(if (enabled) "Background playback ON" else "App stops audio when closed")
        }
    }

    fun setPauseOnHeadsetUnplug(enabled: Boolean) {
        DspEngineController.updatePauseOnHeadsetUnplug(enabled)
        viewModelScope.launch {
            repo.setPauseOnHeadsetUnplug(enabled)
            showToast(if (enabled) "Pause on headset unplug ON" else "Pause on headset unplug OFF")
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
        sleepTimerJob?.cancel()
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
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _uiState.update {
                it.copy(
                    sleepTimerRemainingSec = 0,
                    sleepTimerSelectedMinutes = 0
                )
            }
            showToast("Sleep timer off")
            return
        }
        val totalSec = minutes * 60
        _uiState.update {
            it.copy(
                sleepTimerRemainingSec = totalSec,
                sleepTimerSelectedMinutes = minutes
            )
        }
        showToast("Sleep timer: ${minutes}m")
        sleepTimerJob = viewModelScope.launch {
            var rem = totalSec
            while (rem > 0 && isActive) {
                delay(1000L)
                rem--
                _uiState.update { it.copy(sleepTimerRemainingSec = rem) }
            }
            if (isActive) {
                mediaController?.pause()
                _uiState.update {
                    it.copy(
                        sleepTimerRemainingSec = 0,
                        sleepTimerSelectedMinutes = 0
                    )
                }
                showToast("Sleep timer paused playback")
            }
        }
    }

    // --- Audio Recorder ---

    fun startAudioRecording() {
        if (_uiState.value.isRecording) return
        try {
            if (_uiState.value.isPlaying) {
                mediaController?.pause()
            }
            recorderHelper.startRecording()
            _uiState.update { it.copy(isRecording = true, recordingSeconds = 0, recordingAmplitude = 0f) }
            recordingJob?.cancel()
            recordingJob = viewModelScope.launch {
                var ticks = 0
                while (isActive && _uiState.value.isRecording) {
                    delay(100L)
                    ticks++
                    val amp = recorderHelper.getAmplitudeNormalized()
                    _uiState.update {
                        it.copy(
                            recordingSeconds = ticks / 10,
                            recordingAmplitude = amp
                        )
                    }
                }
            }
        } catch (_: Throwable) {
            _uiState.update { it.copy(isRecording = false) }
            showToast("Unable to start microphone recording")
        }
    }

    fun stopAndSaveRecording() {
        recordingJob?.cancel()
        val file = recorderHelper.stopAndSave()
        _uiState.update { it.copy(isRecording = false, recordingSeconds = 0, recordingAmplitude = 0f) }
        if (file != null) {
            viewModelScope.launch {
                recordedTracksCache = scanner.scanAppRecordings()
                rebuildAllTracksList()
                val newTrack = recordedTracksCache.firstOrNull { it.title == file.nameWithoutExtension }
                if (newTrack != null) {
                    showToast("Saved ${newTrack.title}")
                    playTrackFromList(newTrack, _uiState.value.allTracks)
                }
            }
        }
    }

    fun cancelRecording() {
        recordingJob?.cancel()
        recorderHelper.cancelAndDiscard()
        _uiState.update { it.copy(isRecording = false, recordingSeconds = 0, recordingAmplitude = 0f) }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(1800L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    private fun syncCurrentItemFromPlayer() {
        val controller = mediaController ?: return
        val idx = controller.currentMediaItemIndex
        val q = _uiState.value.queue
        if (idx in q.indices) {
            val track = q[idx]
            val prev = _uiState.value.currentTrack
            if (prev != null && prev.id != track.id) {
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
        }
    }

    private fun startPositionPolling() {
        positionJob?.cancel()
        positionJob = viewModelScope.launch {
            while (isActive) {
                val p = mediaController
                if (p != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it > 0L } ?: _uiState.value.currentTrack?.durationMs ?: 0L
                    _progressState.value = PlaybackProgress(positionMs = pos, durationMs = dur)
                }
                delay(200L)
            }
        }
    }

    private fun stopPositionPolling() {
        positionJob?.cancel()
    }

    private fun AudioTrackItem.toMediaItem(): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
        albumArtUri?.let {
            metaBuilder.setArtworkUri(Uri.parse(it))
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(uri))
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    override fun onCleared() {
        super.onCleared()
        positionJob?.cancel()
        sleepTimerJob?.cancel()
        recordingJob?.cancel()
        paramSyncJob?.cancel()
        exportJob?.cancel()
        mediaObserverDebounceJob?.cancel()
        mediaStoreObserver?.let {
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(it)
            } catch (_: Throwable) {
            }
        }
        mediaStoreObserver = null
        recorderHelper.cancelAndDiscard()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }
}
