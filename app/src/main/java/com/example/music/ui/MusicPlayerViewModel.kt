package com.example.music.ui

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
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
import com.example.R
import com.example.music.audio.AudioExporter
import com.example.music.audio.DspEngineController
import com.example.music.audio.DspQualityMode
import com.example.music.audio.EmbeddedTrackBitmapLoader
import com.example.music.audio.EqPreset
import com.example.music.audio.EqualizerSettings
import com.example.music.audio.ExportConfig
import com.example.music.audio.PlaybackService
import com.example.music.audio.QuickEffectPreset
import com.example.music.audio.ReverbPreset
import com.example.music.data.AppAccentTheme
import com.example.music.data.AppPreferences
import com.example.music.data.AppSettingsRepository
import com.example.music.data.AudioTrackItem
import com.example.music.data.CustomEffectMixPreset
import com.example.music.data.DeleteFileResult
import com.example.music.data.ExportFormat
import com.example.music.data.LibraryTab
import com.example.music.data.MediaLibraryScanner
import com.example.music.data.ParsedPlaylistBackup
import com.example.music.data.PlaybackProgress
import com.example.music.data.PlaylistBackupManager
import com.example.music.data.PlaylistItem
import com.example.music.data.RenameFileResult
import com.example.music.data.RepeatModeState
import com.example.music.data.SmartPlaylistKind
import com.example.music.data.SortOrder
import com.example.music.data.TrackDspPreset
import com.example.music.data.TrackLyrics
import com.example.music.data.TrackLyricsRepository
import com.example.music.data.TrackPlayStat
import com.example.music.ui.components.TrackArtworkLoader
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
import kotlinx.coroutines.flow.catch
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
    val validTrackCount: Int,
    val smartKind: SmartPlaylistKind? = null,
    val previewTrackUris: List<String> = emptyList()
)

@Immutable
data class LibraryDisplayState(
    val searchedTracks: List<AudioTrackItem> = emptyList(),
    val playlistSummaries: List<PlaylistSummary> = emptyList(),
    val smartPlaylistSummaries: List<PlaylistSummary> = emptyList(),
    val allPlaylistSummaries: List<PlaylistSummary> = emptyList(),
    val activePlaylistTracks: List<AudioTrackItem> = emptyList(),
    val unfilteredActivePlaylistTracks: List<AudioTrackItem> = emptyList(),
    val albums: Map<String, List<AudioTrackItem>> = emptyMap(),
    val artists: Map<String, List<AudioTrackItem>> = emptyMap(),
    val folders: Map<String, List<AudioTrackItem>> = emptyMap(),
    val unfilteredAlbums: Map<String, List<AudioTrackItem>> = emptyMap(),
    val unfilteredArtists: Map<String, List<AudioTrackItem>> = emptyMap(),
    val unfilteredFolders: Map<String, List<AudioTrackItem>> = emptyMap(),
    val folderDisplayNames: Map<String, String> = emptyMap(),
    val folderSubtitles: Map<String, String> = emptyMap()
)

private data class LibraryFilterKey(
    val allTracks: List<AudioTrackItem>,
    val searchQuery: String,
    val playlists: List<PlaylistItem>,
    val selectedPlaylistId: String?,
    val trackPlayStats: Map<String, TrackPlayStat>
)

@Immutable
data class MusicPlayerUiState(
    val allTracks: List<AudioTrackItem> = emptyList(),
    val hiddenTracks: List<AudioTrackItem> = emptyList(),
    val queue: List<AudioTrackItem> = emptyList(),
    val currentQueueIndex: Int = -1,
    val currentTrack: AudioTrackItem? = null,
    val isPlaying: Boolean = false,
    val miniPlayerDismissed: Boolean = false,
    val currentTrackLyrics: TrackLyrics? = null,
    val tempoPercent: Float = 100f,
    val pitchSemitones: Float = 0f,
    val pitchCents: Int = 0,
    val linkTempoAndPitch: Boolean = false,
    val reverbEnabled: Boolean = false,
    val reverbPreset: ReverbPreset = ReverbPreset.ROOM,
    val reverbWetMix: Float = ReverbPreset.ROOM.wetMix,
    val reverbDryMix: Float = ReverbPreset.ROOM.dryMix,
    val reverbRoomSize: Float = ReverbPreset.ROOM.roomSize,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val preserveFormants: Boolean = true,
    val activeQuickPreset: QuickEffectPreset? = QuickEffectPreset.DEFAULT,
    val customMixPresets: List<CustomEffectMixPreset> = emptyList(),
    val crossfadeSeconds: Int = 0,
    val trackPlayStats: Map<String, TrackPlayStat> = emptyMap(),
    val dailyMusicMinutes: Map<String, Int> = emptyMap(),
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
    val dspQualityMode: DspQualityMode = DspQualityMode.HIGH_PRECISION,
    val rememberPerTrackEffects: Boolean = false,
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

    private val _pendingRenameConsent = MutableStateFlow<IntentSender?>(null)
    val pendingRenameConsent: StateFlow<IntentSender?> = _pendingRenameConsent.asStateFlow()

    val libraryDisplayState: StateFlow<LibraryDisplayState> = _uiState
        .map { state ->
            LibraryFilterKey(
                allTracks = state.allTracks,
                searchQuery = state.searchQuery,
                playlists = state.playlists,
                selectedPlaylistId = state.selectedPlaylistId,
                trackPlayStats = state.trackPlayStats
            )
        }
        .distinctUntilChanged()
        .map { key ->
            try {
                computeLibraryDisplayState(key)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                LibraryDisplayState()
            }
        }
        .catch { e ->
            if (e is CancellationException) throw e
            emit(LibraryDisplayState())
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryDisplayState())

    // Isolated high-frequency playback progress stream so timer ticks never recompose Library/Controls
    private val _progressState = MutableStateFlow(PlaybackProgress())
    val progressState: StateFlow<PlaybackProgress> = _progressState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private var positionJob: Job? = null
    private var lyricsJob: Job? = null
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
    private var pendingDeleteTracks: List<AudioTrackItem> = emptyList()
    private var pendingDeleteAutoDeletedBySystem: Boolean = false
    private var remainingDeleteQueue: List<AudioTrackItem> = emptyList()
    private var pendingRenameTarget: Pair<AudioTrackItem, String>? = null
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
    private var hasCompletedDeviceScan = false
    @Volatile
    private var userInitiatedPlaybackOrSelection = false
    @Volatile
    private var lastPersistedSessionAtMs = 0L
    @Volatile
    private var suppressNextTransitionPresetSync = false
    @Volatile
    private var lastRecordedPlayTrackId: String? = null
    @Volatile
    private var accumulatedListeningMs = 0L
    @Volatile
    private var lastListeningTickWallMs = 0L
    private var consecutivePlaybackErrors = 0

    private fun checkAudioPermissionGranted(): Boolean {
        val app = getApplication<Application>()
        val audioPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val hasRuntimeAudio = ContextCompat.checkSelfPermission(app, audioPerm) == PackageManager.PERMISSION_GRANTED
        val hasAllFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        return hasRuntimeAudio || hasAllFiles
    }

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
            _uiState.update {
                if (isPlaying) it.copy(isPlaying = true, miniPlayerDismissed = false)
                else it.copy(isPlaying = false)
            }
            if (isPlaying) {
                consecutivePlaybackErrors = 0
                lastListeningTickWallMs = android.os.SystemClock.elapsedRealtime()
                recordActiveTrackPlayIfNeeded(_uiState.value.currentTrack)
                startPositionPolling()
            } else {
                flushAccumulatedListeningTime(useDetachedScope = false)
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
            runCatching { repo.ensureCleanDspDefaultsOnce() }
            val initial = try {
                repo.preferencesFlow.first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                AppPreferences()
            }
            latestPrefs = initial
            initialPrefsLoaded = true
            isCustomQueue = initial.lastCustomQueue
            latestTrackPresets.clear()
            latestTrackPresets.putAll(initial.trackPresets)

            runCatching {
                DspEngineController.hasInitializedFromPrefs = true
                DspEngineController.updateQualityMode(initial.dspQualityMode)
                DspEngineController.updatePreserveFormants(initial.preserveFormants)
                DspEngineController.updateTempoAndPitch(
                    initial.globalTempoPercent,
                    initial.globalPitchSemitones,
                    initial.globalPitchCents
                )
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
                DspEngineController.updateCrossfadeSeconds(initial.crossfadeSeconds)
            }

            val initialPermission = runCatching { checkAudioPermissionGranted() }.getOrDefault(false)
            _uiState.update {
                it.copy(
                    hasAudioPermission = initialPermission,
                    tempoPercent = initial.globalTempoPercent,
                    pitchSemitones = initial.globalPitchSemitones,
                    pitchCents = initial.globalPitchCents,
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
                    customMixPresets = initial.customMixPresets,
                    crossfadeSeconds = initial.crossfadeSeconds,
                    trackPlayStats = initial.trackPlayStats,
                    dailyMusicMinutes = initial.dailyMusicMinutes,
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
            runCatching { updateMediaStoreObserver() }
            try {
                val seededDemo = seedDemoTrackOnceIfNeeded()
                if (seededDemo) {
                    latestPrefs = repo.preferencesFlow.first()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
            try {
                exportedTracksCache = scanner.scanAppExports()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
            if (initialPermission) {
                try {
                    deviceTracksCache = repo.loadCachedDeviceTracks()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
            try {
                rebuildAllTracksListSuspend()
                val latestPermission = runCatching { checkAudioPermissionGranted() }.getOrDefault(false)
                if (_uiState.value.hasAudioPermission != latestPermission) {
                    _uiState.update { it.copy(hasAudioPermission = latestPermission) }
                    runCatching { updateMediaStoreObserver() }
                }
                val scanAlreadyRunning = refreshJob?.isActive == true
                if (!scanAlreadyRunning && (!hasCompletedDeviceScan || !latestPermission)) {
                    refreshLibrary(
                        hasPermission = latestPermission,
                        showScanBar = latestPermission && deviceTracksCache.isEmpty()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }

            repo.preferencesFlow
                .catch { /* keep existing UI state if DataStore emits an I/O error */ }
                .collect { prefs ->
                    val minDurChanged = prefs.minTrackDurationSec != latestPrefs.minTrackDurationSec
                    val musicOnlyChanged = prefs.musicFilesOnly != latestPrefs.musicFilesOnly
                    val autoDetectChanged = prefs.autoDetectNewSongs != latestPrefs.autoDetectNewSongs
                    val libraryAffectingChanged =
                        prefs.sortOrder != latestPrefs.sortOrder ||
                            prefs.hiddenTrackIds != latestPrefs.hiddenTrackIds ||
                            prefs.importedTracks != latestPrefs.importedTracks
                    latestPrefs = prefs
                    runCatching {
                        DspEngineController.updateBackgroundPlaybackEnabled(prefs.backgroundPlaybackEnabled)
                        DspEngineController.updatePauseOnHeadsetUnplug(prefs.pauseOnHeadsetUnplug)
                        DspEngineController.updateIgnoreAudioFocus(prefs.ignoreAudioFocus)
                        DspEngineController.updateCrossfadeSeconds(prefs.crossfadeSeconds)
                    }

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
                            customMixPresets = prefs.customMixPresets,
                            crossfadeSeconds = prefs.crossfadeSeconds,
                            trackPlayStats = prefs.trackPlayStats,
                            dailyMusicMinutes = prefs.dailyMusicMinutes,
                            playlists = ensureFavoritesPlaylist(prefs.playlists),
                            favoriteTrackIds = ensureFavoritesPlaylist(prefs.playlists)
                                .firstOrNull { it.isFavorites }?.trackIds?.toSet().orEmpty()
                        )
                    }
                    if (autoDetectChanged) {
                        runCatching { updateMediaStoreObserver() }
                    }
                    if ((minDurChanged || musicOnlyChanged) && _uiState.value.hasAudioPermission) {
                        runCatching { refreshLibrary(hasPermission = true, showScanBar = false) }
                    } else if (libraryAffectingChanged) {
                        runCatching { rebuildAllTracksList() }
                    }
                }
        }
        viewModelScope.launch {
            DspEngineController.sleepTimerRemainingSec.collect { rem ->
                _uiState.update { it.copy(sleepTimerRemainingSec = rem) }
            }
        }
        viewModelScope.launch {
            _uiState
                .map { s ->
                    val urisToPrefetch = LinkedHashSet<String>()
                    s.currentTrack?.uri?.takeIf { it.isNotBlank() }?.let { urisToPrefetch.add(it) }
                    if (s.queue.isNotEmpty() && s.currentQueueIndex in s.queue.indices) {
                        val size = s.queue.size
                        if (s.shuffleEnabled && s.shuffleOrderIndices.size == size) {
                            val pos = s.shuffleOrderIndices.indexOf(s.currentQueueIndex)
                            if (pos >= 0) {
                                for (delta in listOf(1, 2, 3, -1, -2)) {
                                    val idx = (pos + delta).let {
                                        when {
                                            it in s.shuffleOrderIndices.indices -> it
                                            s.repeatMode == RepeatModeState.ALL -> ((it % size) + size) % size
                                            else -> -1
                                        }
                                    }
                                    if (idx in s.shuffleOrderIndices.indices) {
                                        s.queue.getOrNull(s.shuffleOrderIndices[idx])?.uri
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let { urisToPrefetch.add(it) }
                                    }
                                }
                            }
                        } else {
                            for (delta in listOf(1, 2, 3, -1, -2)) {
                                val target = s.currentQueueIndex + delta
                                val resolved = when {
                                    target in s.queue.indices -> target
                                    s.repeatMode == RepeatModeState.ALL -> ((target % size) + size) % size
                                    else -> -1
                                }
                                if (resolved in s.queue.indices) {
                                    s.queue[resolved].uri
                                        .takeIf { it.isNotBlank() }
                                        ?.let { urisToPrefetch.add(it) }
                                }
                            }
                        }
                    }
                    urisToPrefetch.toList()
                }
                .distinctUntilChanged()
                .collect { uris ->
                    val appContext = getApplication<Application>()
                    for (uri in uris) {
                        TrackArtworkLoader.prefetchPlayerArtwork(appContext, uri)
                    }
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
            val validTracks = pl.trackIds.mapNotNull { tracksById[it] }
            PlaylistSummary(
                playlist = pl,
                validTrackCount = validTracks.size,
                previewTrackUris = validTracks.take(4).map { it.uri }
            )
        }

        val allSmartSummaries = SmartPlaylistKind.entries.mapNotNull { kind ->
            val resolvedTracks = resolveSmartPlaylistTracks(kind, key.allTracks, key.trackPlayStats)
            if (resolvedTracks.isEmpty()) null
            else PlaylistSummary(
                playlist = PlaylistItem(
                    id = kind.id,
                    name = kind.title,
                    trackIds = resolvedTracks.map { it.id }
                ),
                validTrackCount = resolvedTracks.size,
                smartKind = kind,
                previewTrackUris = resolvedTracks.take(4).map { it.uri }
            )
        }

        val summaries = if (query.isEmpty()) {
            allSummaries
        } else {
            allSummaries.filter { it.playlist.name.lowercase().contains(query) }
        }
        val smartSummaries = if (query.isEmpty()) {
            allSmartSummaries
        } else {
            allSmartSummaries.filter { it.playlist.name.lowercase().contains(query) }
        }

        val smartKindSelected = SmartPlaylistKind.fromId(key.selectedPlaylistId)
        val unfilteredActivePlaylistTracks = when {
            smartKindSelected != null -> resolveSmartPlaylistTracks(smartKindSelected, key.allTracks, key.trackPlayStats)
            key.selectedPlaylistId != null -> {
                val activePlaylist = orderedPlaylists.firstOrNull { it.id == key.selectedPlaylistId }
                activePlaylist?.trackIds?.mapNotNull { tracksById[it] }.orEmpty()
            }
            else -> emptyList()
        }
        val activePlaylistTracks = if (query.isEmpty()) {
            unfilteredActivePlaylistTracks
        } else {
            unfilteredActivePlaylistTracks.filter {
                it.title.lowercase().contains(query) ||
                    it.artist.lowercase().contains(query) ||
                    it.album.lowercase().contains(query)
            }
        }

        val unfilteredAlbums = key.allTracks.groupBy { it.album }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        val unfilteredArtists = key.allTracks.groupBy { it.artist }.toSortedMap(String.CASE_INSENSITIVE_ORDER)

        // Group folders cleanly by unique folderPath (falling back to folderName) so identically
        // named folders at different paths are never merged together.
        val rawFolderKeyed = key.allTracks.groupBy { it.folderPath.ifBlank { it.folderName } }
        val filteredFolderKeyed = searched.groupBy { it.folderPath.ifBlank { it.folderName } }
        val nameByKey = rawFolderKeyed.mapValues { (folderKey, list) ->
            list.firstOrNull()?.folderName?.ifBlank { null }
                ?: folderKey.substringAfterLast('/').ifBlank { folderKey }
        }
        val countByLowerName = nameByKey.values.groupingBy { it.lowercase() }.eachCount()
        val subtitleByKey = LinkedHashMap<String, String>(rawFolderKeyed.size)
        nameByKey.forEach { (folderKey, displayName) ->
            if ((countByLowerName[displayName.lowercase()] ?: 0) > 1) {
                val cleanHint = folderKey
                    .removePrefix("app://")
                    .removePrefix("imported://")
                    .removePrefix("saf://")
                    .trim('/')
                if (cleanHint.isNotBlank() && !cleanHint.equals(displayName, ignoreCase = true)) {
                    subtitleByKey[folderKey] = cleanHint
                }
            }
        }

        val folderComparator = Comparator<String> { a, b ->
            val na = nameByKey[a].orEmpty()
            val nb = nameByKey[b].orEmpty()
            val cmp = na.compareTo(nb, ignoreCase = true)
            if (cmp != 0) cmp else a.compareTo(b, ignoreCase = true)
        }

        return LibraryDisplayState(
            searchedTracks = searched,
            playlistSummaries = summaries,
            smartPlaylistSummaries = smartSummaries,
            allPlaylistSummaries = allSummaries,
            activePlaylistTracks = activePlaylistTracks,
            unfilteredActivePlaylistTracks = unfilteredActivePlaylistTracks,
            albums = searched.groupBy { it.album }.toSortedMap(String.CASE_INSENSITIVE_ORDER),
            artists = searched.groupBy { it.artist }.toSortedMap(String.CASE_INSENSITIVE_ORDER),
            folders = filteredFolderKeyed.toSortedMap(folderComparator),
            unfilteredAlbums = unfilteredAlbums,
            unfilteredArtists = unfilteredArtists,
            unfilteredFolders = rawFolderKeyed.toSortedMap(folderComparator),
            folderDisplayNames = nameByKey,
            folderSubtitles = subtitleByKey
        )
    }

    private fun resolveSmartPlaylistTracks(
        kind: SmartPlaylistKind,
        allTracks: List<AudioTrackItem>,
        stats: Map<String, TrackPlayStat>
    ): List<AudioTrackItem> {
        return when (kind) {
            SmartPlaylistKind.MOST_PLAYED -> allTracks
                .mapNotNull { t ->
                    val stat = stats[t.id]
                    if (stat != null && stat.playCount > 0) t to stat else null
                }
                .sortedWith(
                    compareByDescending<Pair<AudioTrackItem, TrackPlayStat>> { it.second.playCount }
                        .thenByDescending { it.second.lastPlayedAtMs }
                )
                .take(50)
                .map { it.first }
            SmartPlaylistKind.RECENTLY_PLAYED -> allTracks
                .mapNotNull { t ->
                    val stat = stats[t.id]
                    if (stat != null && stat.lastPlayedAtMs > 0L) t to stat else null
                }
                .sortedByDescending { it.second.lastPlayedAtMs }
                .take(50)
                .map { it.first }
            SmartPlaylistKind.RECENTLY_ADDED -> allTracks
                .sortedByDescending { it.dateAddedSec }
                .take(50)
        }
    }

    private fun connectMediaController() {
        val context = getApplication<Application>()
        val future = try {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            MediaController.Builder(context, token).buildAsync()
        } catch (_: Throwable) {
            return
        }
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
                            pitchCents = DspEngineController.currentPitchCents,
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
        if (hasAudioPermission && (changed || !hasCompletedDeviceScan || deviceTracksCache.isEmpty())) {
            if (refreshJob?.isActive != true || changed) {
                refreshLibrary(
                    hasPermission = true,
                    showScanBar = deviceTracksCache.isEmpty()
                )
            }
        } else if (!hasAudioPermission) {
            hasCompletedDeviceScan = false
        }
    }

    fun onMusicLibraryForegrounded(hasAudioPermission: Boolean) {
        val changed = _uiState.value.hasAudioPermission != hasAudioPermission
        _uiState.update { it.copy(hasAudioPermission = hasAudioPermission) }
        updateMediaStoreObserver()
        if (!hasAudioPermission) {
            hasCompletedDeviceScan = false
            return
        }
        if (changed || !hasCompletedDeviceScan || deviceTracksCache.isEmpty()) {
            if (refreshJob?.isActive != true || changed) {
                refreshLibrary(
                    hasPermission = true,
                    showScanBar = deviceTracksCache.isEmpty()
                )
            }
            return
        }
        if (latestPrefs.autoDetectNewSongs && refreshJob?.isActive != true) {
            mediaObserverDebounceJob?.cancel()
            mediaObserverDebounceJob = viewModelScope.launch {
                syncNewSongsIncrementally(includeExternalStorage = true)
            }
        }
    }

    private fun updateMediaStoreObserver() {
        val shouldObserve = _uiState.value.hasAudioPermission && latestPrefs.autoDetectNewSongs
        val resolver = getApplication<Application>().contentResolver
        if (shouldObserve && mediaStoreObserver == null) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    scheduleAutoDetectRescan()
                }

                override fun onChange(selfChange: Boolean, uri: Uri?) {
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
        if (!hasCompletedDeviceScan) {
            if (refreshJob?.isActive != true) {
                refreshLibrary(
                    hasPermission = true,
                    showScanBar = deviceTracksCache.isEmpty()
                )
            }
            return
        }
        mediaObserverDebounceJob?.cancel()
        mediaObserverDebounceJob = viewModelScope.launch {
            delay(900L)
            syncNewSongsIncrementally(includeExternalStorage = true)
        }
    }

    private suspend fun syncNewSongsIncrementally(includeExternalStorage: Boolean = false) {
        if (!latestPrefs.autoDetectNewSongs || !_uiState.value.hasAudioPermission) return
        val minMs = (latestPrefs.minTrackDurationSec.coerceAtLeast(1)) * 1000L
        val knownMediaStoreIds = deviceTracksCache.mapNotNullTo(HashSet()) { track ->
            if (track.id.startsWith("ms_")) track.id.removePrefix("ms_").toLongOrNull() else null
        }
        val diff = scanner.scanNewMediaStoreTracksSince(
            knownMediaStoreIds = knownMediaStoreIds,
            minDurationMs = minMs,
            musicFilesOnly = latestPrefs.musicFilesOnly
        )
        val incompleteMsIds = deviceTracksCache.mapNotNull { track ->
            if (track.id.startsWith("ms_") && track.id !in diff.removedIds && (track.durationMs <= 0L || track.sizeBytes <= 0L)) {
                track.id.removePrefix("ms_").toLongOrNull()
            } else {
                null
            }
        }
        val refreshedById = if (incompleteMsIds.isNotEmpty()) {
            scanner.refreshIncompleteMediaStoreTracks(incompleteMsIds)
        } else {
            emptyMap()
        }

        val fsAdded = if (includeExternalStorage) {
            val baseKnown = deviceTracksCache.filterNot { it.id in diff.removedIds } + diff.added
            scanner.scanNewExternalStorageAudioSince(
                knownTracks = baseKnown,
                minDurationMs = minMs
            )
        } else {
            emptyList()
        }

        if (diff.added.isEmpty() && diff.removedIds.isEmpty() && refreshedById.isEmpty() && fsAdded.isEmpty()) {
            return
        }

        val existingIdsAfterRemovals = HashSet<String>(deviceTracksCache.size)
        val updatedCache = buildList(deviceTracksCache.size + diff.added.size + fsAdded.size) {
            for (item in diff.added) {
                if (existingIdsAfterRemovals.add(item.id)) add(item)
            }
            for (item in fsAdded) {
                if (existingIdsAfterRemovals.add(item.id)) add(item)
            }
            for (existing in deviceTracksCache) {
                if (existing.id !in diff.removedIds && existingIdsAfterRemovals.add(existing.id)) {
                    add(refreshedById[existing.id] ?: existing)
                }
            }
        }
        deviceTracksCache = updatedCache
        persistScope.launch {
            repo.saveCachedDeviceTracks(updatedCache)
        }
        rebuildAllTracksListSuspend()

        // If any newly detected song still reports 0ms while Android extracts tags, do one short follow-up pass.
        if ((diff.added + fsAdded).any { it.durationMs <= 0L || it.sizeBytes <= 0L }) {
            delay(2500L)
            syncNewSongsIncrementally(includeExternalStorage = false)
        }
    }

    private suspend fun seedDemoTrackOnceIfNeeded(): Boolean {
        return runCatching {
            if (repo.hasSeededDemoTrack()) return false
            val app = getApplication<Application>()
            val demoDir = java.io.File(app.filesDir, "demo_music")
            if (!demoDir.exists()) demoDir.mkdirs()
            val demoFile = java.io.File(demoDir, "Horizon_Drift_Demo.wav")
            withContext(Dispatchers.IO) {
                app.resources.openRawResource(R.raw.demo_music_track).use { input ->
                    demoFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            if (!demoFile.exists() || demoFile.length() <= 0L) return false
            val demoUri = Uri.fromFile(demoFile).toString()
            val demoTrack = AudioTrackItem(
                id = "demo_horizon_drift_v1",
                title = "Horizon Drift (Demo)",
                artist = "KinoX Studio",
                album = "Demo Preview",
                folderName = "Demo",
                uri = demoUri,
                durationMs = 18_000L,
                dateAddedSec = System.currentTimeMillis() / 1000L,
                isImported = true,
                isExported = false,
                albumArtUri = null,
                mimeType = "audio/wav",
                sizeBytes = demoFile.length()
            )
            val merged = (listOf(demoTrack) + latestPrefs.importedTracks).distinctBy { it.uri }
            repo.saveImportedTracks(merged)
            repo.markDemoTrackSeeded()
            true
        }.getOrDefault(false)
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
                scanner.clearRejectedMediaStoreCache()
            }
            val previousDeviceCache = deviceTracksCache
            val previousExportedCache = exportedTracksCache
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
            hasCompletedDeviceScan = hasPermission
            deviceTracksCache = newDeviceTracks
            exportedTracksCache = newExportedTracks
            if (hasPermission && newDeviceTracks != previousDeviceCache) {
                persistScope.launch {
                    repo.saveCachedDeviceTracks(newDeviceTracks)
                }
            }
            val libraryChanged = newDeviceTracks != previousDeviceCache ||
                newExportedTracks != previousExportedCache ||
                _uiState.value.allTracks.isEmpty() ||
                !hasRestoredInitialSession
            if (libraryChanged) {
                rebuildAllTracksListSuspend()
            }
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
                    val waitingOnDevice = state.hasAudioPermission && !hasCompletedDeviceScan
                    if (waitingOnDevice) {
                        state.currentTrack
                    } else {
                        if (sortedVisible.isNotEmpty()) {
                            markSessionRestored = true
                        }
                        updatedQueue.firstOrNull()
                    }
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
            loadLyricsForTrackAsync(restored)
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
        } else {
            loadLyricsForTrackAsync(_uiState.value.currentTrack)
        }
    }

    fun hideTrack(track: AudioTrackItem) {
        hideTracks(listOf(track))
    }

    fun hideTracks(tracks: List<AudioTrackItem>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val ids = tracks.map { it.id }.toSet()
            val updated = latestPrefs.hiddenTrackIds + ids
            repo.saveHiddenTrackIds(updated)
            ids.forEach { id ->
                DspEngineController.removeFromShuffleHistory(id)
                removeTrackFromQueueById(id)
            }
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
                                itemCount = updatedQueue.size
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

    fun renameTrackFile(
        track: AudioTrackItem,
        newName: String,
        allowConsentPrompt: Boolean = true
    ) {
        if (!track.isExported && !track.uri.startsWith("file://") && !track.uri.startsWith("content://")) return
        viewModelScope.launch {
            val renamed = when (val result = scanner.renameLocalFileDetailed(track, newName, allowConsentPrompt)) {
                is RenameFileResult.Success -> result.track
                is RenameFileResult.RequiresUserConsent -> {
                    pendingRenameTarget = track to newName
                    _pendingRenameConsent.value = result.intentSender
                    return@launch
                }
                is RenameFileResult.Failed -> {
                    showError(result.reason)
                    return@launch
                }
            }
            TrackLyricsRepository.invalidateTrackCache(track.id)
            var importedChanged = false
            if (latestPrefs.importedTracks.any { it.id == track.id || it.uri == track.uri }) {
                val updatedImports = latestPrefs.importedTracks.map {
                    if (it.id == track.id || it.uri == track.uri) renamed else it
                }
                repo.saveImportedTracks(updatedImports)
                importedChanged = true
            }
            if (track.isExported) {
                exportedTracksCache = exportedTracksCache.map { if (it.id == track.id) renamed else it }
            }
            var deviceChanged = false
            if (track.uri.startsWith("content://") && _uiState.value.hasAudioPermission) {
                val updatedDevice = deviceTracksCache.map {
                    if (it.id == track.id) {
                        deviceChanged = true
                        renamed
                    } else it
                }
                if (deviceChanged) {
                    deviceTracksCache = updatedDevice
                    repo.saveCachedDeviceTracks(updatedDevice)
                }
            } else if (!importedChanged && !track.isExported) {
                val updatedDevice = deviceTracksCache.map {
                    if (it.id == track.id || it.uri == track.uri) {
                        deviceChanged = true
                        renamed
                    } else it
                }
                if (deviceChanged) {
                    deviceTracksCache = updatedDevice
                    repo.saveCachedDeviceTracks(updatedDevice)
                }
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

    fun onRenameConsentResult(granted: Boolean) {
        _pendingRenameConsent.value = null
        val target = pendingRenameTarget
        pendingRenameTarget = null
        if (target == null) return
        if (granted) {
            renameTrackFile(target.first, target.second, allowConsentPrompt = false)
        } else {
            showError("Rename permission denied")
        }
    }

    fun deleteTrackFile(track: AudioTrackItem) {
        deleteTracksBatch(listOf(track))
    }

    fun deleteTracksBatch(tracks: List<AudioTrackItem>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            processBatchDelete(tracks)
        }
    }

    private suspend fun processBatchDelete(tracks: List<AudioTrackItem>) {
        if (tracks.isEmpty()) return
        val deletedNow = mutableListOf<AudioTrackItem>()
        val pendingMediaStore = mutableListOf<AudioTrackItem>()
        val immediateTargets = mutableListOf<AudioTrackItem>()
        var lastError: String? = null

        for (track in tracks) {
            val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
            val isMediaStore = uri != null &&
                uri.scheme == "content" &&
                (uri.authority == android.provider.MediaStore.AUTHORITY ||
                    track.uri.startsWith("content://media/"))
            if (isMediaStore && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                pendingMediaStore.add(track)
            } else {
                immediateTargets.add(track)
            }
        }

        for (index in immediateTargets.indices) {
            val track = immediateTargets[index]
            when (val result = scanner.deleteTrackFile(track)) {
                is DeleteFileResult.Deleted -> deletedNow.add(track)
                is DeleteFileResult.RequiresUserConsent -> {
                    if (deletedNow.isNotEmpty()) {
                        finalizeDeletedTracks(deletedNow)
                        deletedNow.clear()
                    }
                    val remainingImmediate = if (index + 1 < immediateTargets.size) {
                        immediateTargets.subList(index + 1, immediateTargets.size).toList()
                    } else emptyList()
                    remainingDeleteQueue = remainingImmediate + pendingMediaStore
                    pendingDeleteTracks = listOf(track)
                    pendingDeleteAutoDeletedBySystem = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
                    _pendingDeleteConsent.value = result.intentSender
                    return
                }
                is DeleteFileResult.Failed -> {
                    lastError = result.reason
                }
            }
        }

        if (deletedNow.isNotEmpty()) {
            finalizeDeletedTracks(deletedNow)
        }

        if (pendingMediaStore.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            try {
                val uris = pendingMediaStore.mapNotNull { runCatching { Uri.parse(it.uri) }.getOrNull() }
                if (uris.isNotEmpty()) {
                    val pending = android.provider.MediaStore.createDeleteRequest(
                        getApplication<Application>().contentResolver,
                        uris
                    )
                    remainingDeleteQueue = emptyList()
                    pendingDeleteTracks = pendingMediaStore
                    pendingDeleteAutoDeletedBySystem = true
                    _pendingDeleteConsent.value = pending.intentSender
                    return
                }
            } catch (_: Throwable) {
                lastError = "Permission required to delete selected audio"
            }
        }

        if (deletedNow.isEmpty() && lastError != null) {
            showError(lastError)
        }
    }

    fun onDeleteConsentResult(granted: Boolean) {
        _pendingDeleteConsent.value = null
        val targets = pendingDeleteTracks
        val autoDeletedBySystem = pendingDeleteAutoDeletedBySystem
        val remaining = remainingDeleteQueue
        pendingDeleteTracks = emptyList()
        pendingDeleteAutoDeletedBySystem = false
        remainingDeleteQueue = emptyList()
        if (targets.isEmpty()) {
            if (remaining.isNotEmpty()) {
                viewModelScope.launch { processBatchDelete(remaining) }
            }
            return
        }
        viewModelScope.launch {
            if (granted) {
                if (autoDeletedBySystem) {
                    finalizeDeletedTracks(targets)
                } else {
                    // Android 10 RecoverableSecurityException only grants permission; retry actual deletion
                    val confirmedDeleted = mutableListOf<AudioTrackItem>()
                    var lastError: String? = null
                    for (track in targets) {
                        when (val retry = scanner.deleteTrackFile(track)) {
                            is DeleteFileResult.Deleted -> confirmedDeleted.add(track)
                            is DeleteFileResult.Failed -> lastError = retry.reason
                            is DeleteFileResult.RequiresUserConsent -> lastError = "Delete permission denied"
                        }
                    }
                    if (confirmedDeleted.isNotEmpty()) {
                        finalizeDeletedTracks(confirmedDeleted)
                    } else if (lastError != null && remaining.isEmpty()) {
                        showError(lastError)
                    }
                }
            } else if (remaining.isEmpty()) {
                showError("Delete permission denied")
            }
            if (remaining.isNotEmpty()) {
                processBatchDelete(remaining)
            }
        }
    }

    private suspend fun finalizeDeletedTracks(tracks: List<AudioTrackItem>) {
        if (tracks.isEmpty()) return
        val ids = tracks.map { it.id }.toSet()
        val uris = tracks.map { it.uri }.toSet()
        ids.forEach { id ->
            DspEngineController.removeFromShuffleHistory(id)
            removeTrackFromQueueById(id)
        }
        val cleanedPlaylists = latestPrefs.playlists.map { pl ->
            pl.copy(trackIds = pl.trackIds.filterNot { it in ids })
        }
        if (cleanedPlaylists != latestPrefs.playlists) {
            repo.savePlaylists(cleanedPlaylists)
        }
        var presetsChanged = false
        ids.forEach { id ->
            if (latestTrackPresets.remove(id) != null) presetsChanged = true
        }
        if (presetsChanged) {
            repo.saveTrackPresets(latestTrackPresets.toMap())
        }
        val nextHidden = latestPrefs.hiddenTrackIds - ids
        if (nextHidden.size != latestPrefs.hiddenTrackIds.size) {
            repo.saveHiddenTrackIds(nextHidden)
        }
        val nextImports = latestPrefs.importedTracks.filterNot { it.uri in uris || it.id in ids }
        if (nextImports.size != latestPrefs.importedTracks.size) {
            repo.saveImportedTracks(nextImports)
        }
        tracks.forEach { TrackLyricsRepository.invalidateTrackCache(it.id) }
        val filteredDeviceCache = deviceTracksCache.filterNot { it.id in ids || it.uri in uris }
        val deviceCacheChanged = filteredDeviceCache.size != deviceTracksCache.size
        deviceTracksCache = filteredDeviceCache
        if (deviceCacheChanged) {
            repo.saveCachedDeviceTracks(filteredDeviceCache)
        }
        exportedTracksCache = exportedTracksCache.filterNot { it.id in ids || it.uri in uris }
        rebuildAllTracksListSuspend()
        persistCurrentSessionNow()
        val msg = if (tracks.size == 1) "Deleted ${tracks.first().title}" else "Deleted ${tracks.size} songs"
        showBanner(msg)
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
                currentTrack = targetTrack,
                miniPlayerDismissed = false
            )
        }
        loadLyricsForTrackAsync(targetTrack)
        recordActiveTrackPlayIfNeeded(targetTrack)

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

    fun pausePlayback() {
        val controller = mediaController ?: return
        if (controller.isPlaying || controller.playWhenReady) {
            controller.pause()
        }
    }

    fun togglePlayPause() {
        val controller = mediaController
        val state = _uiState.value
        if (controller == null) return

        userInitiatedPlaybackOrSelection = true
        hasRestoredInitialSession = true
        _uiState.update { it.copy(miniPlayerDismissed = false) }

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
        if (s.shuffleEnabled && s.shuffleOrderIndices.size == s.queue.size && s.queue.isNotEmpty()) {
            val pos = s.shuffleOrderIndices.indexOf(s.currentQueueIndex)
            val nextPos = pos + 1
            if (pos >= 0 && nextPos < s.shuffleOrderIndices.size) {
                val targetIdx = s.shuffleOrderIndices[nextPos].coerceIn(0, s.queue.lastIndex)
                if (controller.mediaItemCount == s.queue.size) {
                    controller.seekToDefaultPosition(targetIdx)
                    if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                    controller.play()
                    return
                }
            } else if (s.repeatMode == RepeatModeState.ALL) {
                val wrapIdx = s.shuffleOrderIndices.first().coerceIn(0, s.queue.lastIndex)
                if (controller.mediaItemCount == s.queue.size) {
                    controller.seekToDefaultPosition(wrapIdx)
                    if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                    controller.play()
                } else {
                    setQueueAndPlay(s.queue, wrapIdx)
                }
                return
            }
        }
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        } else if (s.repeatMode == RepeatModeState.ALL && s.queue.isNotEmpty()) {
            val wrapIdx = if (s.shuffleEnabled && s.shuffleOrderIndices.isNotEmpty()) {
                s.shuffleOrderIndices.first().coerceIn(0, s.queue.lastIndex)
            } else 0
            if (controller.mediaItemCount == s.queue.size) {
                controller.seekToDefaultPosition(wrapIdx)
                if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                controller.play()
            } else {
                setQueueAndPlay(s.queue, wrapIdx)
            }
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
            if (controller.mediaItemCount == s.queue.size) {
                controller.seekToDefaultPosition(wrapIdx)
                if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                controller.play()
            } else {
                setQueueAndPlay(s.queue, wrapIdx)
            }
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
                    currentTrack = track,
                    miniPlayerDismissed = false
                )
            }
            loadLyricsForTrackAsync(track)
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
        _uiState.update { it.copy(queue = mutable, miniPlayerDismissed = false) }
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            val safeInsert = insertAt.coerceAtMost(controller.mediaItemCount)
            controller.addMediaItem(safeInsert, track.toMediaItem())
            if (controller.shuffleModeEnabled || state.shuffleEnabled) {
                DspEngineController.placeIndexNextInShuffle(
                    targetIndex = safeInsert,
                    currentIndex = state.currentQueueIndex.coerceAtLeast(0),
                    itemCount = mutable.size
                )
            }
        } else if (state.shuffleEnabled) {
            DspEngineController.placeIndexNextInShuffle(
                targetIndex = insertAt,
                currentIndex = state.currentQueueIndex.coerceAtLeast(0),
                itemCount = mutable.size
            )
        }
        persistCurrentSessionNow()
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
                    currentTrack = track,
                    miniPlayerDismissed = false
                )
            }
            loadLyricsForTrackAsync(track)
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
        _uiState.update { it.copy(queue = mutable, miniPlayerDismissed = false) }
        val controller = mediaController
        if (controller != null && controller.mediaItemCount > 0) {
            controller.addMediaItem(track.toMediaItem())
            if (controller.shuffleModeEnabled || state.shuffleEnabled) {
                DspEngineController.syncShuffleOrderOnAdd(
                    insertAt = insertAt,
                    currentIndex = state.currentQueueIndex.coerceAtLeast(0),
                    newCount = mutable.size
                )
            }
        } else if (state.shuffleEnabled) {
            DspEngineController.syncShuffleOrderOnAdd(
                insertAt = insertAt,
                currentIndex = state.currentQueueIndex.coerceAtLeast(0),
                newCount = mutable.size
            )
        }
        persistCurrentSessionNow()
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
                    currentTrack = null,
                    currentTrackLyrics = null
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
            loadLyricsForTrackAsync(newTrack)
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
        } else if (state.shuffleEnabled) {
            DspEngineController.syncShuffleOrderOnRemove(index, mutable.size)
        }
        persistCurrentSessionNow()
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
        } else if (state.shuffleEnabled) {
            DspEngineController.syncShuffleOrderOnMove(fromIndex, toIndex)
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
        persistCurrentSessionNow()
    }

    fun moveShuffleQueueItem(fromDisplayIdx: Int, toDisplayIdx: Int) {
        if (fromDisplayIdx == toDisplayIdx) return
        DspEngineController.moveShuffleOrderDisplayItem(fromDisplayIdx, toDisplayIdx)
        persistCurrentSessionNow()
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
    }

    // --- DSP Controls (Tempo, Pitch, Reverb + Mix/Room, Equalizer, Presets) ---

    fun setLinkTempoAndPitch(enabled: Boolean) {
        viewModelScope.launch {
            repo.setLinkTempoAndPitch(enabled)
        }
    }

    fun toggleLinkTempoAndPitch() {
        setLinkTempoAndPitch(!_uiState.value.linkTempoAndPitch)
    }

    fun setTempoPercent(tempo: Float) {
        val clamped = tempo.coerceIn(25f, 300f).roundToInt().toFloat()
        val linked = _uiState.value.linkTempoAndPitch
        val newPitch = if (linked) {
            val raw = (12.0 * ln((clamped / 100f).coerceIn(0.25f, 3.0f).toDouble()) / ln(2.0)).toFloat()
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
    }

    fun setPitchSemitones(semitones: Float) {
        val roundedPitch = ((semitones.coerceIn(-12f, 12f) * 100f).roundToInt()) / 100f
        val linked = _uiState.value.linkTempoAndPitch
        val newTempo = if (linked) {
            (100.0 * 2.0.pow(roundedPitch / 12.0)).roundToInt().toFloat().coerceIn(25f, 300f)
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
            (100.0 * 2.0.pow(next / 12.0)).roundToInt().toFloat().coerceIn(25f, 300f)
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
    }

    fun setPitchCents(cents: Int) {
        val clamped = cents.coerceIn(-50, 50)
        if (_uiState.value.pitchCents == clamped) return
        _uiState.update { it.copy(pitchCents = clamped) }
        applyDspToPlayer()
        schedulePersistDsp()
    }

    fun stepPitchCents(delta: Int) {
        setPitchCents(_uiState.value.pitchCents + delta)
    }

    fun resetPitchCents() {
        setPitchCents(0)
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
    }

    fun resetEqualizer() {
        val reset = EqualizerSettings(enabled = false)
        updateEqualizer(reset)
    }

    fun resetAllEffects() {
        val def = ReverbPreset.ROOM
        val eqReset = EqualizerSettings()
        _uiState.update {
            it.copy(
                tempoPercent = 100f,
                pitchSemitones = 0f,
                pitchCents = 0,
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
    }

    fun setSpeedChangerEnabled(enabled: Boolean) {
        DspEngineController.setSpeedEffectsBypassed(!enabled)
    }

    fun saveCustomMixPreset(rawName: String) {
        val trimmed = rawName.trim().take(32)
        if (trimmed.isBlank()) return
        val s = _uiState.value
        val existing = s.customMixPresets.toMutableList()
        val existingIdx = existing.indexOfFirst { it.name.equals(trimmed, ignoreCase = true) }
        val entry = CustomEffectMixPreset(
            id = if (existingIdx >= 0) existing[existingIdx].id else "mix_${UUID.randomUUID()}",
            name = trimmed,
            tempoPercent = s.tempoPercent,
            pitchSemitones = s.pitchSemitones,
            linkTempoAndPitch = s.linkTempoAndPitch,
            reverbEnabled = s.reverbEnabled,
            reverbPreset = s.reverbPreset,
            reverbWetMix = s.reverbWetMix,
            reverbDryMix = s.reverbDryMix,
            reverbRoomSize = s.reverbRoomSize,
            preserveFormants = s.preserveFormants,
            equalizer = s.equalizer
        )
        if (existingIdx >= 0) {
            existing[existingIdx] = entry
        } else {
            existing.add(0, entry)
        }
        val bounded = existing.take(24)
        _uiState.update { it.copy(customMixPresets = bounded) }
        viewModelScope.launch {
            repo.saveCustomMixPresets(bounded)
        }
        showBanner("Saved sound mix \"$trimmed\"")
    }

    fun applyCustomMixPreset(preset: CustomEffectMixPreset) {
        _uiState.update {
            it.copy(
                tempoPercent = preset.tempoPercent,
                pitchSemitones = preset.pitchSemitones,
                linkTempoAndPitch = preset.linkTempoAndPitch,
                reverbEnabled = preset.reverbEnabled,
                reverbPreset = preset.reverbPreset,
                reverbWetMix = preset.reverbWetMix,
                reverbDryMix = preset.reverbDryMix,
                reverbRoomSize = preset.reverbRoomSize,
                preserveFormants = preset.preserveFormants,
                equalizer = preset.equalizer,
                activeQuickPreset = resolveMatchingQuickPreset(
                    tempo = preset.tempoPercent,
                    pitch = preset.pitchSemitones,
                    reverbEnabled = preset.reverbEnabled,
                    reverbPreset = preset.reverbPreset,
                    wetMix = preset.reverbWetMix,
                    dryMix = preset.reverbDryMix,
                    roomSize = preset.reverbRoomSize
                )
            )
        }
        viewModelScope.launch {
            repo.setLinkTempoAndPitch(preset.linkTempoAndPitch)
            repo.setPreserveFormants(preset.preserveFormants)
        }
        applyDspToPlayer()
        schedulePersistDsp()
    }

    fun deleteCustomMixPreset(presetId: String) {
        val next = _uiState.value.customMixPresets.filterNot { it.id == presetId }
        _uiState.update { it.copy(customMixPresets = next) }
        viewModelScope.launch {
            repo.saveCustomMixPresets(next)
        }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, 10)
        DspEngineController.updateCrossfadeSeconds(clamped)
        _uiState.update { it.copy(crossfadeSeconds = clamped) }
        viewModelScope.launch {
            repo.setCrossfadeSeconds(clamped)
        }
    }

    private fun applyDspToPlayer() {
        val s = _uiState.value
        DspEngineController.updatePreserveFormants(s.preserveFormants)
        DspEngineController.updateTempoAndPitch(s.tempoPercent, s.pitchSemitones, s.pitchCents)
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
                    pitchCents = s.pitchCents,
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
            pitchCents = if (track.id == s.currentTrack?.id) s.pitchCents else 0,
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
        addTrackIdsToPlaylist(playlistId, listOf(track.id))
    }

    fun addTrackIdsToPlaylist(playlistId: String, trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            val updated = base.map { pl ->
                if (pl.id == playlistId) {
                    val existing = pl.trackIds.toSet()
                    val toAdd = trackIds.filterNot { it in existing }.distinct()
                    if (toAdd.isEmpty()) pl else pl.copy(trackIds = pl.trackIds + toAdd)
                } else pl
            }
            repo.savePlaylists(updated)
        }
    }

    fun createPlaylistWithTrackIds(name: String, trackIds: List<String>) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val base = ensureFavoritesPlaylist(latestPrefs.playlists)
            if (isDuplicatePlaylistName(base, trimmed)) {
                showError("A playlist named \"$trimmed\" already exists")
                return@launch
            }
            val newPl = PlaylistItem(
                id = "pl_${System.currentTimeMillis()}",
                name = trimmed,
                trackIds = trackIds.distinct()
            )
            repo.savePlaylists(base + newPl)
        }
    }

    fun removeTracksFromPlaylist(playlistId: String, trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            val removeSet = trackIds.toSet()
            val updated = latestPrefs.playlists.map { pl ->
                if (pl.id == playlistId) pl.copy(trackIds = pl.trackIds.filterNot { it in removeSet }) else pl
            }
            repo.savePlaylists(updated)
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
            if (playlistId != PlaylistItem.FAVORITES_ID) {
                showToast(if (added) "Added to $targetName" else "Removed from $targetName")
            }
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
        viewModelScope.launch {
            repo.setSliderThickness(dp)
        }
    }

    fun setDspQualityMode(mode: DspQualityMode) {
        DspEngineController.updateQualityMode(mode)
        viewModelScope.launch {
            repo.setDspQualityMode(mode)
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
        }
    }

    fun setRememberPerTrackEffects(enabled: Boolean) {
        viewModelScope.launch {
            repo.setRememberPerTrackEffects(enabled)
        }
    }

    fun setSeekStepSeconds(sec: Int) {
        viewModelScope.launch {
            repo.setSeekStepSeconds(sec)
        }
    }

    fun setPitchStepSemitones(step: Float) {
        viewModelScope.launch {
            repo.setPitchStepSemitones(step)
        }
    }

    fun setBackgroundPlaybackEnabled(enabled: Boolean) {
        DspEngineController.updateBackgroundPlaybackEnabled(enabled)
        viewModelScope.launch {
            repo.setBackgroundPlaybackEnabled(enabled)
        }
    }

    fun setPauseOnHeadsetUnplug(enabled: Boolean) {
        DspEngineController.updatePauseOnHeadsetUnplug(enabled)
        viewModelScope.launch {
            repo.setPauseOnHeadsetUnplug(enabled)
        }
    }

    fun setIgnoreAudioFocus(enabled: Boolean) {
        DspEngineController.updateIgnoreAudioFocus(enabled)
        viewModelScope.launch {
            repo.setIgnoreAudioFocus(enabled)
        }
    }

    fun setAutoDetectNewSongs(enabled: Boolean) {
        viewModelScope.launch {
            repo.setAutoDetectNewSongs(enabled)
        }
    }

    fun setMusicFilesOnly(enabled: Boolean) {
        viewModelScope.launch {
            repo.setMusicFilesOnly(enabled)
        }
    }

    fun setMinTrackDurationSec(sec: Int) {
        viewModelScope.launch {
            repo.setMinTrackDurationSec(sec)
        }
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch {
            repo.setSortOrder(order)
        }
    }

    fun setAccentTheme(theme: AppAccentTheme) {
        viewModelScope.launch {
            repo.setAccentTheme(theme)
        }
    }

    fun stopPlaybackCompletely() {
        flushAccumulatedListeningTime(useDetachedScope = true)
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

    fun dismissMiniPlayer() {
        // Persist last played track, position, and queue BEFORE stopping/clearing ExoPlayer
        // so closing the mini bar never forgets the user's last song or resume position.
        persistCurrentSessionNow(useDetachedScope = true)
        flushAccumulatedListeningTime(useDetachedScope = true)
        DspEngineController.cancelSleepTimer()
        positionJob?.cancel()
        mediaController?.let { controller ->
            controller.pause()
            controller.stop()
            controller.clearMediaItems()
        }
        _uiState.update {
            it.copy(
                isPlaying = false,
                miniPlayerDismissed = true,
                currentTrack = null,
                currentTrackLyrics = null,
                queue = emptyList(),
                currentQueueIndex = -1,
                shuffleOrderIndices = emptyList(),
                sleepTimerRemainingSec = 0,
                sleepTimerSelectedMinutes = 0
            )
        }
        _progressState.value = PlaybackProgress()
        val app = getApplication<Application>()
        try {
            app.stopService(Intent(app, PlaybackService::class.java))
        } catch (_: Throwable) {
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        DspEngineController.setSleepTimerMinutes(minutes)
    }

    fun showToast(@Suppress("UNUSED_PARAMETER") message: String) {
        // Routine action popups are silenced; use showError() or showBanner() for real errors/export/backup results.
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
                loadLyricsForTrackAsync(track)
                if (controller.isPlaying || controller.playWhenReady) {
                    recordActiveTrackPlayIfNeeded(track)
                }
                persistCurrentSessionNow()
            }
        }
    }

    private fun loadLyricsForTrackAsync(track: AudioTrackItem?) {
        lyricsJob?.cancel()
        if (track == null) {
            _uiState.update { it.copy(currentTrackLyrics = null) }
            return
        }
        val targetId = track.id
        lyricsJob = viewModelScope.launch {
            val loaded = TrackLyricsRepository.loadLyricsForTrack(getApplication(), track)
            if (_uiState.value.currentTrack?.id == targetId) {
                _uiState.update { it.copy(currentTrackLyrics = loaded) }
            }
        }
    }

    private fun recordActiveTrackPlayIfNeeded(track: AudioTrackItem?) {
        if (track == null || track.id.isBlank()) return
        if (lastRecordedPlayTrackId == track.id) return
        lastRecordedPlayTrackId = track.id
        val trackId = track.id
        persistScope.launch {
            runCatching { repo.recordTrackPlay(trackId) }
        }
    }

    private fun flushAccumulatedListeningTime(useDetachedScope: Boolean) {
        val wholeSeconds = (accumulatedListeningMs / 1000L).toInt()
        if (wholeSeconds <= 0) {
            lastListeningTickWallMs = 0L
            return
        }
        accumulatedListeningMs %= 1000L
        lastListeningTickWallMs = 0L
        val targetScope = if (useDetachedScope) persistScope else viewModelScope
        targetScope.launch {
            runCatching { repo.addMusicListeningSeconds(wholeSeconds) }
        }
    }

    private fun startPositionPolling() {
        positionJob?.cancel()
        lastListeningTickWallMs = android.os.SystemClock.elapsedRealtime()
        positionJob = viewModelScope.launch {
            var lastStatsFlushMs = android.os.SystemClock.elapsedRealtime()
            while (isActive) {
                val p = mediaController
                val wallNow = android.os.SystemClock.elapsedRealtime()
                if (p != null && p.isPlaying) {
                    if (lastListeningTickWallMs > 0L) {
                        val delta = (wallNow - lastListeningTickWallMs).coerceIn(0L, 2000L)
                        accumulatedListeningMs += delta
                    }
                    lastListeningTickWallMs = wallNow
                    if (wallNow - lastStatsFlushMs >= 5000L && accumulatedListeningMs >= 5000L) {
                        val wholeSec = (accumulatedListeningMs / 1000L).toInt()
                        accumulatedListeningMs %= 1000L
                        lastStatsFlushMs = wallNow
                        if (wholeSec > 0) {
                            persistScope.launch { runCatching { repo.addMusicListeningSeconds(wholeSec) } }
                        }
                    }
                } else {
                    lastListeningTickWallMs = 0L
                }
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
        flushAccumulatedListeningTime(useDetachedScope = true)
        persistCurrentSessionNow(useDetachedScope = true)
        super.onCleared()
        positionJob?.cancel()
        lyricsJob?.cancel()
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

