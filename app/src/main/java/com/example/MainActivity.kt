package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audio.DspEngineController
import com.example.audio.PlaybackService
import com.example.data.AudioTrackItem
import com.example.data.LibraryTab
import com.example.data.PlaylistBackupManager
import com.example.data.PlaylistItem
import com.example.ui.MusicPlayerViewModel
import com.example.ui.components.ArtworkAmbientPalette
import com.example.ui.components.TrackArtworkLoader
import com.example.ui.screens.CreateOrPickPlaylistDialog
import com.example.ui.screens.DeleteConfirmDialog
import com.example.ui.screens.EqualizerBottomSheet
import com.example.ui.screens.ExportAudioDialog
import com.example.ui.screens.FloatingToastBanner
import com.example.ui.screens.FullPlayerScreen
import com.example.ui.screens.HiddenTracksDialog
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MiniPlayerDock
import com.example.ui.screens.NumericDspInputDialog
import com.example.ui.screens.NumericDspInputMode
import com.example.ui.screens.QueueBottomSheet
import com.example.ui.screens.RenameTrackDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SideDrawerContent
import com.example.ui.screens.SleepTimerDialog
import com.example.ui.screens.SongOptionsBottomSheet
import com.example.ui.screens.TrackInfoDialog
import com.example.ui.screens.fractionToPitch
import com.example.ui.screens.fractionToTempo
import com.example.ui.theme.BackdropColor
import com.example.ui.theme.BgMain
import com.example.ui.theme.MusicSpeedTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private var pendingExternalAudioUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            extractExternalAudioUri(intent)?.let { pendingExternalAudioUri = it }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(BgMain.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MusicSpeedAppRoot(
                externalAudioUri = pendingExternalAudioUri,
                onExternalAudioHandled = { pendingExternalAudioUri = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractExternalAudioUri(intent)?.let { pendingExternalAudioUri = it }
    }

    private fun extractExternalAudioUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val scheme = uri.scheme?.lowercase()
        return if (scheme == "content" || scheme == "file") uri else null
    }

    override fun onDestroy() {
        val shouldStopBackgroundService = isFinishing &&
            !isChangingConfigurations &&
            !DspEngineController.backgroundPlaybackEnabled
        super.onDestroy()
        if (shouldStopBackgroundService) {
            try {
                DspEngineController.stopAndShutdownIfActive()
                stopService(Intent(this, PlaybackService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}

@Composable
fun MusicSpeedAppRoot(
    viewModel: MusicPlayerViewModel = viewModel(),
    externalAudioUri: Uri? = null,
    onExternalAudioHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val displayState by viewModel.libraryDisplayState.collectAsStateWithLifecycle()
    val pendingDeleteConsent by viewModel.pendingDeleteConsent.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var permissionsPrompted by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.persistCurrentSessionNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val audioReadPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, audioReadPermission) ==
            PackageManager.PERMISSION_GRANTED
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    fun requestNotificationIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionStatusUpdated(granted)
        if (!granted) {
            viewModel.showError("Audio access denied. Use Audio Picker or Add Folder.")
        }
        requestNotificationIfNeeded()
    }

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onDeleteConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(pendingDeleteConsent) {
        val sender = pendingDeleteConsent ?: return@LaunchedEffect
        try {
            deleteConsentLauncher.launch(IntentSenderRequest.Builder(sender).build())
        } catch (_: Throwable) {
            viewModel.onDeleteConsentResult(false)
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAudioUris(uris)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importFolderTree(treeUri)
        }
    }

    var pendingExportPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }

    val exportBackupJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val targetId = pendingExportPlaylistId
        pendingExportPlaylistId = null
        if (uri != null) {
            if (targetId != null) {
                viewModel.exportPlaylistToUri(targetId, uri, asM3u8 = false)
            } else {
                viewModel.exportAllPlaylistsToUri(uri)
            }
        }
    }

    val exportPlaylistM3u8Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        val targetId = pendingExportPlaylistId
        pendingExportPlaylistId = null
        if (uri != null && targetId != null) {
            viewModel.exportPlaylistToUri(targetId, uri, asM3u8 = true)
        }
    }

    val importPlaylistsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importPlaylistsFromUri(uri)
        }
    }

    val launchBackupAllPlaylists: () -> Unit = {
        pendingExportPlaylistId = null
        exportBackupJsonLauncher.launch(
            PlaylistBackupManager.sanitizeBackupFileName("playlists_backup", "json")
        )
    }

    val launchRestorePlaylists: () -> Unit = {
        importPlaylistsLauncher.launch(
            arrayOf(
                "application/json",
                "audio/x-mpegurl",
                "application/vnd.apple.mpegurl",
                "application/x-mpegurl",
                "text/plain",
                "application/octet-stream"
            )
        )
    }

    val launchExportSinglePlaylist: (PlaylistItem, Boolean) -> Unit = { playlist, asM3u8 ->
        pendingExportPlaylistId = playlist.id
        if (asM3u8) {
            exportPlaylistM3u8Launcher.launch(
                PlaylistBackupManager.sanitizeBackupFileName(playlist.name, "m3u8")
            )
        } else {
            exportBackupJsonLauncher.launch(
                PlaylistBackupManager.sanitizeBackupFileName(playlist.name, "json")
            )
        }
    }

    LaunchedEffect(Unit) {
        val granted = hasAudioPermission()
        viewModel.onPermissionStatusUpdated(granted)
        if (!permissionsPrompted) {
            permissionsPrompted = true
            if (!granted) {
                audioPermissionLauncher.launch(audioReadPermission)
            } else {
                requestNotificationIfNeeded()
            }
        }
    }

    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var queueSheetOpen by rememberSaveable { mutableStateOf(false) }
    var equalizerSheetOpen by rememberSaveable { mutableStateOf(false) }
    var sleepTimerDialogOpen by rememberSaveable { mutableStateOf(false) }
    var hiddenTracksDialogOpen by rememberSaveable { mutableStateOf(false) }
    var settingsScreenOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpenedFromPlayer by rememberSaveable { mutableStateOf(false) }
    var createPlaylistDialogOpen by rememberSaveable { mutableStateOf(false) }
    var saveQueueDialogOpen by rememberSaveable { mutableStateOf(false) }

    var optionsTrackId by rememberSaveable { mutableStateOf<String?>(null) }
    var optionsSourceList by remember { mutableStateOf<List<AudioTrackItem>>(emptyList()) }
    var infoTrackId by rememberSaveable { mutableStateOf<String?>(null) }
    var playlistDialogTrackId by rememberSaveable { mutableStateOf<String?>(null) }
    var exportTargetTrackId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameTargetTrackId by rememberSaveable { mutableStateOf<String?>(null) }
    var renamePlaylistTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteTrackConfirmId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletePlaylistConfirmId by rememberSaveable { mutableStateOf<String?>(null) }
    var numericInputModeName by rememberSaveable { mutableStateOf<String?>(null) }

    fun findTrackById(id: String?): AudioTrackItem? {
        if (id.isNullOrBlank()) return null
        return state.allTracks.firstOrNull { it.id == id }
            ?: state.queue.firstOrNull { it.id == id }
            ?: if (state.currentTrack?.id == id) state.currentTrack else null
    }

    fun findPlaylistById(id: String?): PlaylistItem? {
        if (id.isNullOrBlank()) return null
        return state.playlists.firstOrNull { it.id == id }
    }

    val optionsTrack = findTrackById(optionsTrackId)
    val infoTrack = findTrackById(infoTrackId)
    val playlistDialogTrack = findTrackById(playlistDialogTrackId)
    val exportTargetTrack = findTrackById(exportTargetTrackId)
    val renameTargetTrack = findTrackById(renameTargetTrackId)
    val renamePlaylistTarget = findPlaylistById(renamePlaylistTargetId)
    val deleteTrackConfirm = findTrackById(deleteTrackConfirmId)
    val deletePlaylistConfirm = findPlaylistById(deletePlaylistConfirmId)
    val numericInputMode = numericInputModeName?.let { name ->
        runCatching { NumericDspInputMode.valueOf(name) }.getOrNull()
    }

    var wasExporting by remember { mutableStateOf(false) }
    LaunchedEffect(state.isExporting) {
        if (wasExporting && !state.isExporting) {
            exportTargetTrackId = null
        }
        wasExporting = state.isExporting
    }

    val smoothEaseOut = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    var isPlayerExpandedState by rememberSaveable { mutableStateOf(false) }
    val playerExpansion = remember { Animatable(if (isPlayerExpandedState) 1f else 0f) }
    val showMiniDock by remember { derivedStateOf { playerExpansion.value < 0.99f } }
    val showFullPlayer by remember { derivedStateOf { playerExpansion.value > 0.005f || isPlayerExpandedState } }

    fun openPlayerAnimated() {
        drawerOpen = false
        settingsScreenOpen = false
        isPlayerExpandedState = true
        scope.launch {
            playerExpansion.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 280, easing = smoothEaseOut)
            )
        }
    }

    fun closePlayerAnimated() {
        isPlayerExpandedState = false
        scope.launch {
            playerExpansion.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 260, easing = smoothEaseOut)
            )
        }
    }

    LaunchedEffect(externalAudioUri) {
        val uri = externalAudioUri ?: return@LaunchedEffect
        viewModel.openExternalAudioUri(uri)
        openPlayerAnimated()
        onExternalAudioHandled()
    }

    val hasAnyOverlay = drawerOpen || queueSheetOpen || equalizerSheetOpen ||
        sleepTimerDialogOpen || hiddenTracksDialogOpen || settingsScreenOpen ||
        optionsTrack != null || infoTrack != null ||
        playlistDialogTrack != null || createPlaylistDialogOpen || saveQueueDialogOpen ||
        exportTargetTrack != null || renameTargetTrack != null ||
        renamePlaylistTarget != null ||
        deleteTrackConfirm != null || deletePlaylistConfirm != null ||
        numericInputMode != null ||
        isPlayerExpandedState ||
        state.searchVisible ||
        state.selectedGroupFilter != null ||
        state.selectedPlaylistId != null

    BackHandler(enabled = hasAnyOverlay) {
        when {
            exportTargetTrack != null -> {
                if (state.isExporting) viewModel.cancelExport()
                exportTargetTrackId = null
            }
            numericInputMode != null -> numericInputModeName = null
            renamePlaylistTarget != null -> renamePlaylistTargetId = null
            renameTargetTrack != null -> renameTargetTrackId = null
            deleteTrackConfirm != null -> deleteTrackConfirmId = null
            deletePlaylistConfirm != null -> deletePlaylistConfirmId = null
            infoTrack != null -> infoTrackId = null
            hiddenTracksDialogOpen -> hiddenTracksDialogOpen = false
            sleepTimerDialogOpen -> sleepTimerDialogOpen = false
            equalizerSheetOpen -> equalizerSheetOpen = false
            saveQueueDialogOpen -> saveQueueDialogOpen = false
            playlistDialogTrack != null || createPlaylistDialogOpen -> {
                playlistDialogTrackId = null
                createPlaylistDialogOpen = false
            }
            optionsTrack != null -> optionsTrackId = null
            queueSheetOpen -> queueSheetOpen = false
            settingsScreenOpen -> settingsScreenOpen = false
            drawerOpen -> drawerOpen = false
            isPlayerExpandedState -> closePlayerAnimated()
            state.searchVisible -> viewModel.toggleSearchVisible()
            state.selectedPlaylistId != null -> viewModel.selectPlaylist(null)
            state.selectedGroupFilter != null -> viewModel.selectGroupFilter(null)
        }
    }

    MusicSpeedTheme(accentTheme = state.accentTheme) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BgMain),
            contentAlignment = Alignment.TopCenter
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .background(BgMain)
            ) {
                val density = LocalDensity.current
                val containerHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
                val navBarBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val floatingChromeHeightDp = 148.dp + navBarBottomDp

                // Ambient glow extracted strictly from the current track's own embedded artwork,
                // falling back to luminous Apple Music rose-plum/violet when idle or no art exists.
                var bottomAmbientPalette by remember { mutableStateOf<ArtworkAmbientPalette?>(null) }
                LaunchedEffect(state.currentTrack?.uri) {
                    bottomAmbientPalette = TrackArtworkLoader.extractAmbientPalette(
                        context = context,
                        trackUri = state.currentTrack?.uri
                    )
                }
                val targetGlowPrimary = bottomAmbientPalette?.topColor?.let {
                    lerp(it, Color(0xFFFB4159), 0.28f)
                } ?: Color(0xFF9C2555)
                val targetGlowSecondary = bottomAmbientPalette?.bottomColor?.let {
                    lerp(it, Color(0xFF6B2A9E), 0.34f)
                } ?: Color(0xFF56237E)
                val ambientGlowPrimary by animateColorAsState(
                    targetValue = targetGlowPrimary,
                    animationSpec = tween(durationMillis = 650),
                    label = "footerAmbientPrimary"
                )
                val ambientGlowSecondary by animateColorAsState(
                    targetValue = targetGlowSecondary,
                    animationSpec = tween(durationMillis = 650),
                    label = "footerAmbientSecondary"
                )

                // Layer 1: Library Screen (handles horizontal tab pager + floating glass footer + drawer swipe)
                Box(modifier = Modifier.fillMaxSize()) {
                    LibraryScreen(
                        state = state,
                        displayState = displayState,
                        bottomInsetPadding = PaddingValues(bottom = floatingChromeHeightDp),
                        onOpenDrawer = { drawerOpen = true },
                        onToggleSearch = { viewModel.toggleSearchVisible() },
                        onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                        onSelectTab = { viewModel.selectTab(it) },
                        onSelectGroupFilter = { viewModel.selectGroupFilter(it) },
                        onSelectPlaylist = { viewModel.selectPlaylist(it) },
                        onTrackClick = { track, list ->
                            viewModel.playTrackFromList(track, list)
                        },
                        onPlayAll = { list ->
                            viewModel.playAll(list)
                        },
                        onShuffleAll = { list ->
                            viewModel.shuffleAll(list)
                        },
                        onTrackMoreClick = { track, sourceList ->
                            optionsTrackId = track.id
                            optionsSourceList = sourceList
                        },
                        onLoadLocalAudio = {
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onScanDeviceLibrary = {
                            if (hasAudioPermission()) {
                                viewModel.refreshLibrary(hasPermission = true, showScanBar = true, announceCount = true)
                            } else {
                                audioPermissionLauncher.launch(audioReadPermission)
                            }
                        },
                        onAddMusicFolder = {
                            folderPickerLauncher.launch(null)
                        },
                        onOpenSettings = {
                            settingsOpenedFromPlayer = false
                            settingsScreenOpen = true
                        },
                        onOpenHiddenTracks = { hiddenTracksDialogOpen = true },
                        onSortOrderSelected = { viewModel.setSortOrder(it) },
                        onCreatePlaylistClick = { createPlaylistDialogOpen = true },
                        onRenamePlaylistClick = { renamePlaylistTargetId = it.id },
                        onMovePlaylistTrack = { plId, fromIdx, toIdx ->
                            viewModel.movePlaylistTrack(plId, fromIdx, toIdx)
                        },
                        onDeletePlaylistClick = { deletePlaylistConfirmId = it.id },
                        onBackupPlaylists = launchBackupAllPlaylists,
                        onRestorePlaylists = launchRestorePlaylists,
                        onExportPlaylist = launchExportSinglePlaylist,
                        ambientGlowPrimary = ambientGlowPrimary,
                        ambientGlowSecondary = ambientGlowSecondary
                    )

                    if (showMiniDock) {
                        MiniPlayerDock(
                            state = state,
                            progressFlow = viewModel.progressState,
                            onTapExpand = {
                                if (state.currentTrack != null || state.allTracks.isNotEmpty()) {
                                    openPlayerAnimated()
                                } else {
                                    viewModel.showError("No track loaded yet. Pick audio or scan library.")
                                }
                            },
                            onDragUpDelta = { dragUpPx ->
                                if (state.currentTrack != null || state.allTracks.isNotEmpty()) {
                                    scope.launch {
                                        val next = (dragUpPx / containerHeightPx).coerceIn(0f, 1f)
                                        playerExpansion.snapTo(next)
                                    }
                                }
                            },
                            onDragUpEnd = { shouldOpen ->
                                if ((shouldOpen || playerExpansion.value > 0.18f) &&
                                    (state.currentTrack != null || state.allTracks.isNotEmpty())
                                ) {
                                    openPlayerAnimated()
                                } else {
                                    closePlayerAnimated()
                                }
                            },
                            onTogglePlayPause = { viewModel.togglePlayPause() },
                            onSwipeNext = { viewModel.skipToNext() },
                            onSwipePrev = { viewModel.skipToPrevious() },
                            ambientGlowPrimary = ambientGlowPrimary,
                            ambientGlowSecondary = ambientGlowSecondary,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 80.dp)
                                .graphicsLayer {
                                    val t = (playerExpansion.value * 2.5f).coerceIn(0f, 1f)
                                    alpha = 1f - t
                                    translationY = t * 18.dp.toPx()
                                }
                        )
                    }
                }

                // Layer 2: Full Player Screen using GPU graphicsLayer translation & HTML opacity curve
                if (showFullPlayer) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = (1f - playerExpansion.value) * containerHeightPx
                                alpha = (playerExpansion.value * 1.4f).coerceIn(0f, 1f)
                            }
                    ) {
                        FullPlayerScreen(
                            state = state,
                            progressFlow = viewModel.progressState,
                            onCollapseClick = { closePlayerAnimated() },
                            onHeaderDragDownDelta = { dragDownPx ->
                                scope.launch {
                                    val next = (1f - (dragDownPx / containerHeightPx)).coerceIn(0f, 1f)
                                    playerExpansion.snapTo(next)
                                }
                            },
                            onHeaderDragDownEnd = { shouldCollapse ->
                                if (shouldCollapse || playerExpansion.value < 0.82f) {
                                    closePlayerAnimated()
                                } else {
                                    openPlayerAnimated()
                                }
                            },
                            onLoadAudioClick = {
                                audioPickerLauncher.launch(arrayOf("audio/*"))
                            },
                            onExportCurrentTrack = {
                                state.currentTrack?.let { exportTargetTrackId = it.id }
                            },
                            onOpenQueueSheet = { queueSheetOpen = true },
                            onOpenEqualizerSheet = { equalizerSheetOpen = true },
                            onOpenSleepTimerDialog = { sleepTimerDialogOpen = true },
                            onOpenSettingsSheet = {
                                settingsOpenedFromPlayer = true
                                settingsScreenOpen = true
                            },
                            onToggleLinkTempoPitch = { viewModel.toggleLinkTempoAndPitch() },
                            onTempoFractionChange = { frac ->
                                viewModel.setTempoPercent(fractionToTempo(frac))
                            },
                            onTempoStep = { delta -> viewModel.stepTempo(delta) },
                            onTempoReset = { viewModel.resetTempo() },
                            onOpenTempoInput = { numericInputModeName = NumericDspInputMode.TEMPO.name },
                            onPitchFractionChange = { frac ->
                                viewModel.setPitchSemitones(fractionToPitch(frac))
                            },
                            onPitchStep = { sign -> viewModel.stepPitch(sign) },
                            onPitchReset = { viewModel.resetPitch() },
                            onOpenPitchInput = { numericInputModeName = NumericDspInputMode.PITCH.name },
                            onToggleReverb = { viewModel.toggleReverb() },
                            onSelectReverbPreset = { preset -> viewModel.selectReverbPreset(preset) },
                            onReverbWetMixChange = { wet -> viewModel.setReverbWetMix(wet) },
                            onReverbDryMixChange = { dry -> viewModel.setReverbDryMix(dry) },
                            onReverbRoomSizeChange = { room -> viewModel.setReverbRoomSize(room) },
                            onApplyQuickPreset = { preset -> viewModel.applyQuickEffectPreset(preset) },
                            onResetReverb = { viewModel.resetReverb() },
                            onResetAllEffects = { viewModel.resetAllEffects() },
                            onShareCurrentTrack = {
                                state.currentTrack?.let { current ->
                                    val launched = shareAudioTrack(context, current)
                                    if (!launched) {
                                        viewModel.showError("Unable to share this audio file")
                                    }
                                }
                            },
                            onShowCurrentInfo = {
                                state.currentTrack?.let { infoTrackId = it.id }
                            },
                            onSeekToMs = { viewModel.seekTo(it) },
                            onTogglePlayPause = { viewModel.togglePlayPause() },
                            onCycleRepeat = { viewModel.cycleRepeatMode() },
                            onPreviousTrack = { viewModel.skipToPrevious() },
                            onNextTrack = { viewModel.skipToNext() },
                            onRewindStep = { viewModel.seekRelative(-state.seekStepSeconds) },
                            onForwardStep = { viewModel.seekRelative(state.seekStepSeconds) },
                            onToggleShuffle = { viewModel.toggleShuffle() },
                            isCurrentFavorite = state.currentTrack?.let { state.isFavorite(it.id) } == true,
                            onToggleFavoriteCurrent = {
                                state.currentTrack?.let { viewModel.toggleFavorite(it) }
                            },
                            onAddCurrentToPlaylist = {
                                state.currentTrack?.let { playlistDialogTrackId = it.id }
                            }
                        )
                    }
                }

                // Layer 2.5: Dedicated Full-Screen Settings Page
                AnimatedVisibility(
                    visible = settingsScreenOpen,
                    enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 260, easing = smoothEaseOut),
                        initialOffsetX = { it }
                    ) + fadeIn(animationSpec = tween(durationMillis = 200)),
                    exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 240, easing = smoothEaseOut),
                        targetOffsetX = { it }
                    ) + fadeOut(animationSpec = tween(durationMillis = 180))
                ) {
                    SettingsScreen(
                        state = state,
                        onBack = { settingsScreenOpen = false },
                        onBackgroundPlaybackChange = { viewModel.setBackgroundPlaybackEnabled(it) },
                        onIgnoreAudioFocusChange = { viewModel.setIgnoreAudioFocus(it) },
                        onPauseOnHeadsetUnplugChange = { viewModel.setPauseOnHeadsetUnplug(it) },
                        onAutoDetectNewSongsChange = { viewModel.setAutoDetectNewSongs(it) },
                        onMusicFilesOnlyChange = { viewModel.setMusicFilesOnly(it) },
                        onMinTrackDurationSelected = { viewModel.setMinTrackDurationSec(it) },
                        onAccentThemeSelected = { viewModel.setAccentTheme(it) },
                        onThicknessSelected = { viewModel.setSliderThickness(it) },
                        onQualityModeSelected = { viewModel.setDspQualityMode(it) },
                        onPreserveFormantsChange = { viewModel.setPreserveFormants(it) },
                        onRememberPerTrackChange = { viewModel.setRememberPerTrackEffects(it) },
                        onLinkTempoPitchChange = { viewModel.setLinkTempoAndPitch(it) },
                        onSeekStepSelected = { viewModel.setSeekStepSeconds(it) },
                        onPitchStepSelected = { viewModel.setPitchStepSemitones(it) },
                        onSleepTimerSelected = { viewModel.setSleepTimerMinutes(it) },
                        onRescanLibrary = {
                            if (hasAudioPermission()) {
                                viewModel.refreshLibrary(hasPermission = true, showScanBar = true, announceCount = true)
                            } else {
                                audioPermissionLauncher.launch(audioReadPermission)
                            }
                        },
                        onOpenHiddenTracks = { hiddenTracksDialogOpen = true },
                        onBackupPlaylists = launchBackupAllPlaylists,
                        onRestorePlaylists = launchRestorePlaylists,
                        onResetAllEffects = { viewModel.resetAllEffects() },
                        backLabel = if (settingsOpenedFromPlayer) "Back" else "Library"
                    )
                }

                // Layer 3: Side Drawer Backdrop + Drawer
                AnimatedVisibility(
                    visible = drawerOpen,
                    enter = fadeIn(animationSpec = tween(durationMillis = 200)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 200))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(BackdropColor.copy(alpha = 0.85f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { drawerOpen = false }
                    )
                }
                AnimatedVisibility(
                    visible = drawerOpen,
                    enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 240, easing = smoothEaseOut),
                        initialOffsetX = { -it }
                    ),
                    exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 220, easing = smoothEaseOut),
                        targetOffsetX = { -it }
                    )
                ) {
                    SideDrawerContent(
                        state = state,
                        onCloseDrawer = { drawerOpen = false },
                        onNavigateLibrary = {
                            viewModel.selectTab(LibraryTab.SONGS)
                            closePlayerAnimated()
                        },
                        onNavigateFolders = {
                            viewModel.selectTab(LibraryTab.OTHER)
                            closePlayerAnimated()
                        },
                        onNavigatePlaylists = {
                            viewModel.selectTab(LibraryTab.PLAYLISTS)
                            closePlayerAnimated()
                        },
                        onOpenNowPlaying = {
                            if (state.currentTrack != null || state.allTracks.isNotEmpty()) {
                                openPlayerAnimated()
                            } else {
                                viewModel.showError("No track loaded yet. Pick audio or scan library.")
                            }
                        },
                        onOpenEqualizer = { equalizerSheetOpen = true },
                        onOpenAudioPicker = {
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onScanDeviceLibrary = {
                            if (hasAudioPermission()) {
                                viewModel.refreshLibrary(hasPermission = true, showScanBar = true, announceCount = true)
                            } else {
                                audioPermissionLauncher.launch(audioReadPermission)
                            }
                        },
                        onAddMusicFolder = {
                            folderPickerLauncher.launch(null)
                        },
                        onOpenHiddenTracks = { hiddenTracksDialogOpen = true },
                        onOpenFullSettings = {
                            settingsOpenedFromPlayer = false
                            settingsScreenOpen = true
                        }
                    )
                }

                // Layer 4: Bottom Sheets & Dialogs
                if (queueSheetOpen) {
                    QueueBottomSheet(
                        state = state,
                        onSelectQueueIndex = { idx -> viewModel.jumpToQueueIndex(idx) },
                        onMoveQueueItem = { from, to -> viewModel.moveQueueItem(from, to) },
                        onMoveShuffleItem = { fromDisplay, toDisplay -> viewModel.moveShuffleQueueItem(fromDisplay, toDisplay) },
                        onRemoveQueueIndex = { idx -> viewModel.removeFromQueue(idx) },
                        onClearQueue = { viewModel.clearQueue() },
                        onSaveAsPlaylist = { saveQueueDialogOpen = true },
                        onLoadAudioClick = {
                            queueSheetOpen = false
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onDismiss = { queueSheetOpen = false }
                    )
                }

                if (equalizerSheetOpen) {
                    EqualizerBottomSheet(
                        settings = state.equalizer,
                        trackThicknessDp = state.sliderThicknessDp,
                        onUpdateSettings = { viewModel.updateEqualizer(it) },
                        onSelectPreset = { viewModel.selectEqPreset(it) },
                        onReset = { viewModel.resetEqualizer() },
                        onDismiss = { equalizerSheetOpen = false }
                    )
                }

                if (sleepTimerDialogOpen) {
                    SleepTimerDialog(
                        remainingSec = state.sleepTimerRemainingSec,
                        selectedMinutes = state.sleepTimerSelectedMinutes,
                        onSelectMinutes = { viewModel.setSleepTimerMinutes(it) },
                        onDismiss = { sleepTimerDialogOpen = false }
                    )
                }

                if (hiddenTracksDialogOpen) {
                    HiddenTracksDialog(
                        hiddenTracks = state.hiddenTracks,
                        onRestoreTrack = { viewModel.unhideTrack(it) },
                        onRestoreAll = { viewModel.unhideAllTracks() },
                        onDismiss = { hiddenTracksDialogOpen = false }
                    )
                }

                val currentOptionsTrack = optionsTrack
                if (currentOptionsTrack != null) {
                    val activePlaylistId = if (state.activeTab == LibraryTab.PLAYLISTS) state.selectedPlaylistId else null
                    val canRemoveFromList = activePlaylistId != null || currentOptionsTrack.isImported
                    val canRenameFile = currentOptionsTrack.isExported || currentOptionsTrack.uri.startsWith("file://")

                    SongOptionsBottomSheet(
                        track = currentOptionsTrack,
                        isInsidePlaylist = activePlaylistId != null,
                        onPlayNow = {
                            val listToPlay = optionsSourceList.ifEmpty { state.allTracks }
                            optionsTrackId = null
                            viewModel.playTrackFromList(currentOptionsTrack, listToPlay)
                        },
                        onPlayNext = {
                            optionsTrackId = null
                            viewModel.enqueuePlayNext(currentOptionsTrack)
                        },
                        onAddToQueue = {
                            optionsTrackId = null
                            viewModel.enqueueAddToEnd(currentOptionsTrack)
                        },
                        onAddToPlaylist = {
                            optionsTrackId = null
                            playlistDialogTrackId = currentOptionsTrack.id
                        },
                        isFavorite = state.isFavorite(currentOptionsTrack.id),
                        onToggleFavorite = {
                            optionsTrackId = null
                            viewModel.toggleFavorite(currentOptionsTrack)
                        },
                        onExportTrack = {
                            optionsTrackId = null
                            exportTargetTrackId = currentOptionsTrack.id
                        },
                        onShareTrack = {
                            optionsTrackId = null
                            val launched = shareAudioTrack(context, currentOptionsTrack)
                            if (!launched) {
                                viewModel.showError("Unable to share this audio file")
                            }
                        },
                        onShowInfo = {
                            optionsTrackId = null
                            infoTrackId = currentOptionsTrack.id
                        },
                        onHideTrack = {
                            optionsTrackId = null
                            viewModel.hideTrack(currentOptionsTrack)
                        },
                        onRenameFile = if (canRenameFile) {
                            {
                                optionsTrackId = null
                                renameTargetTrackId = currentOptionsTrack.id
                            }
                        } else null,
                        onDeleteFile = {
                            optionsTrackId = null
                            deleteTrackConfirmId = currentOptionsTrack.id
                        },
                        onRemoveFromList = if (canRemoveFromList) {
                            {
                                optionsTrackId = null
                                if (activePlaylistId != null) {
                                    viewModel.removeTrackFromPlaylist(activePlaylistId, currentOptionsTrack.id)
                                } else {
                                    viewModel.removeImportedTrack(currentOptionsTrack)
                                }
                            }
                        } else null,
                        onMoveUp = if (activePlaylistId != null && state.searchQuery.isBlank()) {
                            val playlistTrackIndex = displayState.activePlaylistTracks.indexOfFirst { it.id == currentOptionsTrack.id }
                            if (playlistTrackIndex > 0) {
                                {
                                    optionsTrackId = null
                                    viewModel.movePlaylistTrack(activePlaylistId, playlistTrackIndex, playlistTrackIndex - 1)
                                }
                            } else null
                        } else null,
                        onMoveDown = if (activePlaylistId != null && state.searchQuery.isBlank()) {
                            val playlistTracks = displayState.activePlaylistTracks
                            val playlistTrackIndex = playlistTracks.indexOfFirst { it.id == currentOptionsTrack.id }
                            if (playlistTrackIndex in 0 until playlistTracks.lastIndex) {
                                {
                                    optionsTrackId = null
                                    viewModel.movePlaylistTrack(activePlaylistId, playlistTrackIndex, playlistTrackIndex + 1)
                                }
                            } else null
                        } else null,
                        onDismiss = { optionsTrackId = null }
                    )
                }

                val dialogTrack = playlistDialogTrack
                if (dialogTrack != null || createPlaylistDialogOpen) {
                    CreateOrPickPlaylistDialog(
                        playlistSummaries = displayState.allPlaylistSummaries,
                        targetTrack = dialogTrack,
                        onSelectPlaylist = { pl ->
                            if (dialogTrack != null) {
                                viewModel.toggleTrackInPlaylist(pl.id, dialogTrack)
                            }
                        },
                        onCreatePlaylist = { name ->
                            viewModel.createPlaylist(name, dialogTrack)
                        },
                        onDismiss = {
                            playlistDialogTrackId = null
                            createPlaylistDialogOpen = false
                        }
                    )
                }

                if (saveQueueDialogOpen) {
                    RenameTrackDialog(
                        title = "Save Queue as Playlist",
                        currentTitle = "",
                        placeholder = "Playlist name...",
                        onConfirmRename = { name ->
                            viewModel.saveQueueAsPlaylist(name)
                        },
                        onDismiss = { saveQueueDialogOpen = false }
                    )
                }

                val currentInfoTrack = infoTrack
                if (currentInfoTrack != null) {
                    TrackInfoDialog(
                        track = currentInfoTrack,
                        onDismiss = { infoTrackId = null }
                    )
                }

                val activeExportTrack = exportTargetTrack
                if (activeExportTrack != null) {
                    val exportDsp = remember(
                        activeExportTrack.id,
                        state.currentTrack?.id,
                        state.rememberPerTrackEffects,
                        state.tempoPercent,
                        state.pitchSemitones,
                        state.reverbEnabled,
                        state.reverbPreset,
                        state.reverbWetMix,
                        state.reverbDryMix,
                        state.reverbRoomSize,
                        state.preserveFormants,
                        state.equalizer
                    ) {
                        viewModel.resolveEffectiveDspForTrack(activeExportTrack)
                    }
                    ExportAudioDialog(
                        track = activeExportTrack,
                        tempoPercent = exportDsp.tempoPercent,
                        pitchSemitones = exportDsp.pitchSemitones,
                        reverbEnabled = exportDsp.reverbEnabled,
                        reverbPreset = exportDsp.reverbPreset,
                        equalizerEnabled = exportDsp.equalizer.enabled,
                        isExporting = state.isExporting,
                        exportProgress = state.exportProgress,
                        onStartExport = { fmt -> viewModel.startExport(activeExportTrack, fmt) },
                        onCancelExport = { viewModel.cancelExport() },
                        onDismiss = { exportTargetTrackId = null }
                    )
                }

                val activeRenameTrack = renameTargetTrack
                if (activeRenameTrack != null) {
                    RenameTrackDialog(
                        currentTitle = activeRenameTrack.title,
                        onConfirmRename = { newName ->
                            viewModel.renameTrackFile(activeRenameTrack, newName)
                        },
                        onDismiss = { renameTargetTrackId = null }
                    )
                }

                val activeRenamePlaylist = renamePlaylistTarget
                if (activeRenamePlaylist != null) {
                    RenameTrackDialog(
                        title = "Rename Playlist",
                        currentTitle = activeRenamePlaylist.name,
                        onConfirmRename = { newName ->
                            viewModel.renamePlaylist(activeRenamePlaylist.id, newName)
                        },
                        onDismiss = { renamePlaylistTargetId = null }
                    )
                }

                val activeDeleteTrack = deleteTrackConfirm
                if (activeDeleteTrack != null) {
                    DeleteConfirmDialog(
                        title = "Delete File?",
                        message = "Permanently delete \"${activeDeleteTrack.title}\" from storage?",
                        confirmLabel = "Delete",
                        onConfirm = { viewModel.deleteTrackFile(activeDeleteTrack) },
                        onDismiss = { deleteTrackConfirmId = null }
                    )
                }

                val activeDeletePlaylist = deletePlaylistConfirm
                if (activeDeletePlaylist != null) {
                    DeleteConfirmDialog(
                        title = "Delete Playlist?",
                        message = "Delete \"${activeDeletePlaylist.name}\"? Your audio files will not be deleted.",
                        confirmLabel = "Delete",
                        onConfirm = { viewModel.deletePlaylist(activeDeletePlaylist.id) },
                        onDismiss = { deletePlaylistConfirmId = null }
                    )
                }

                val activeNumericMode = numericInputMode
                if (activeNumericMode != null) {
                    NumericDspInputDialog(
                        mode = activeNumericMode,
                        currentValue = if (activeNumericMode == NumericDspInputMode.TEMPO) {
                            state.tempoPercent
                        } else {
                            state.pitchSemitones
                        },
                        onApply = { entered ->
                            if (activeNumericMode == NumericDspInputMode.TEMPO) {
                                viewModel.setTempoPercent(entered)
                            } else {
                                viewModel.setPitchSemitones(entered)
                            }
                        },
                        onReset = {
                            if (activeNumericMode == NumericDspInputMode.TEMPO) {
                                viewModel.resetTempo()
                            } else {
                                viewModel.resetPitch()
                            }
                        },
                        onDismiss = { numericInputModeName = null }
                    )
                }

                val bannerMsg = state.toastMessage
                val toastAtTop = showFullPlayer && !settingsScreenOpen
                AnimatedVisibility(
                    visible = bannerMsg != null,
                    enter = fadeIn(animationSpec = tween(durationMillis = 160)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 160)),
                    modifier = if (toastAtTop) {
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 56.dp)
                    } else {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = if (settingsScreenOpen) 24.dp else 156.dp)
                    }
                ) {
                    if (bannerMsg != null) {
                        FloatingToastBanner(
                            message = bannerMsg,
                            isError = state.toastIsError,
                            onDismiss = { viewModel.dismissToast() }
                        )
                    }
                }
            }
        }
    }
}

private fun shareAudioTrack(context: Context, track: AudioTrackItem): Boolean {
    return try {
        val rawUri = Uri.parse(track.uri)
        val shareUri: Uri = when (rawUri.scheme) {
            "content" -> rawUri
            "file", null -> {
                val path = rawUri.path ?: track.uri
                val file = File(path)
                if (!file.exists()) return false
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            }
            else -> rawUri
        }
        val mime = track.mimeType.takeIf { it.startsWith("audio/") } ?: "audio/*"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share ${track.title}")
        context.startActivity(chooser)
        true
    } catch (_: Throwable) {
        false
    }
}
