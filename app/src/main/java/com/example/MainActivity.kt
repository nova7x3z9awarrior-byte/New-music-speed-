package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AudioTrackItem
import com.example.data.LibraryTab
import com.example.data.PlaylistItem
import com.example.ui.MusicPlayerViewModel
import com.example.ui.screens.AudioRecorderBottomSheet
import com.example.ui.screens.CreateOrPickPlaylistDialog
import com.example.ui.screens.DeleteConfirmDialog
import com.example.ui.screens.ExportAudioDialog
import com.example.ui.screens.FloatingToastBanner
import com.example.ui.screens.FullPlayerScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MiniPlayerDock
import com.example.ui.screens.QueueBottomSheet
import com.example.ui.screens.RenameTrackDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SideDrawerContent
import com.example.ui.screens.SongOptionsBottomSheet
import com.example.ui.screens.TrackInfoDialog
import com.example.ui.screens.fractionToPitch
import com.example.ui.screens.fractionToTempo
import com.example.ui.theme.BgMain
import com.example.ui.theme.ChakraPetchFont
import com.example.ui.theme.MusicSpeedTheme
import com.example.ui.theme.PlusJakartaSansFont
import com.example.ui.theme.SplashBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(BgMain.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MusicSpeedAppRoot()
        }
    }
}

@Composable
fun MusicSpeedAppRoot(
    viewModel: MusicPlayerViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val displayState by viewModel.libraryDisplayState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var showSplash by remember { mutableStateOf(true) }
    var permissionsPrompted by remember { mutableStateOf(false) }
    var launchingExternalFlow by remember { mutableStateOf(false) }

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
    ) {
        launchingExternalFlow = false
    }

    fun requestNotificationIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                launchingExternalFlow = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        launchingExternalFlow = false
        viewModel.onPermissionStatusUpdated(granted)
        if (!granted) {
            viewModel.showToast("Permission denied. Use Audio Picker or Add Folder.")
        }
        requestNotificationIfNeeded()
    }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        launchingExternalFlow = false
        if (granted) {
            viewModel.startAudioRecording()
        } else {
            viewModel.showToast("Microphone permission required for recording")
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        launchingExternalFlow = false
        if (uris.isNotEmpty()) {
            viewModel.importAudioUris(uris)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        launchingExternalFlow = false
        if (treeUri != null) {
            viewModel.importFolderTree(treeUri)
        }
    }

    LaunchedEffect(Unit) {
        val granted = hasAudioPermission()
        viewModel.onPermissionStatusUpdated(granted)
        delay(850L)
        showSplash = false
    }

    LaunchedEffect(showSplash) {
        if (!showSplash && !permissionsPrompted) {
            permissionsPrompted = true
            val granted = hasAudioPermission()
            if (!granted) {
                launchingExternalFlow = true
                audioPermissionLauncher.launch(audioReadPermission)
            } else {
                requestNotificationIfNeeded()
            }
        }
    }

    val currentBackgroundEnabled by rememberUpdatedState(state.backgroundPlaybackEnabled)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    val activity = context as? ComponentActivity
                    val rotating = activity?.isChangingConfigurations == true
                    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    val screenInteractive = powerManager?.isInteractive != false
                    if (screenInteractive && !rotating && !launchingExternalFlow && !currentBackgroundEnabled) {
                        viewModel.stopPlaybackCompletely()
                    }
                }

                Lifecycle.Event.ON_RESUME -> {
                    launchingExternalFlow = false
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var drawerOpen by remember { mutableStateOf(false) }
    var queueSheetOpen by remember { mutableStateOf(false) }
    var settingsScreenOpen by remember { mutableStateOf(false) }
    var recorderSheetOpen by remember { mutableStateOf(false) }
    var optionsTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var infoTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var playlistDialogTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var createPlaylistDialogOpen by remember { mutableStateOf(false) }
    var exportTargetTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var renameTargetTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var deleteTrackConfirm by remember { mutableStateOf<AudioTrackItem?>(null) }
    var deletePlaylistConfirm by remember { mutableStateOf<PlaylistItem?>(null) }

    var wasExporting by remember { mutableStateOf(false) }
    LaunchedEffect(state.isExporting) {
        if (wasExporting && !state.isExporting) {
            exportTargetTrack = null
        }
        wasExporting = state.isExporting
    }

    val playerExpansion = remember { Animatable(0f) }
    var isPlayerExpandedState by remember { mutableStateOf(false) }

    fun openPlayerAnimated() {
        drawerOpen = false
        settingsScreenOpen = false
        isPlayerExpandedState = true
        scope.launch {
            playerExpansion.animateTo(
                targetValue = 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    fun closePlayerAnimated() {
        isPlayerExpandedState = false
        scope.launch {
            playerExpansion.animateTo(
                targetValue = 0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    val hasAnyOverlay = drawerOpen || queueSheetOpen || settingsScreenOpen ||
        recorderSheetOpen || optionsTrack != null || infoTrack != null ||
        playlistDialogTrack != null || createPlaylistDialogOpen ||
        exportTargetTrack != null || renameTargetTrack != null ||
        deleteTrackConfirm != null || deletePlaylistConfirm != null ||
        isPlayerExpandedState

    BackHandler(enabled = hasAnyOverlay) {
        when {
            exportTargetTrack != null -> {
                if (state.isExporting) viewModel.cancelExport()
                exportTargetTrack = null
            }
            renameTargetTrack != null -> renameTargetTrack = null
            deleteTrackConfirm != null -> deleteTrackConfirm = null
            deletePlaylistConfirm != null -> deletePlaylistConfirm = null
            infoTrack != null -> infoTrack = null
            playlistDialogTrack != null || createPlaylistDialogOpen -> {
                playlistDialogTrack = null
                createPlaylistDialogOpen = false
            }
            optionsTrack != null -> optionsTrack = null
            queueSheetOpen -> queueSheetOpen = false
            recorderSheetOpen -> {
                if (state.isRecording) viewModel.cancelRecording()
                recorderSheetOpen = false
            }
            settingsScreenOpen -> settingsScreenOpen = false
            drawerOpen -> drawerOpen = false
            isPlayerExpandedState -> closePlayerAnimated()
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
                val miniDockHeightDp = 76.dp
                var librarySwipeDx by remember { mutableFloatStateOf(0f) }
                var librarySwipeDy by remember { mutableFloatStateOf(0f) }

                // Layer 1: Library Screen + sensitive Left-to-Right swipe to open Side Drawer
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isPlayerExpandedState, drawerOpen, settingsScreenOpen) {
                            if (!isPlayerExpandedState && !drawerOpen && !settingsScreenOpen) {
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        librarySwipeDx = 0f
                                        librarySwipeDy = 0f
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        librarySwipeDx += dragAmount
                                        if (librarySwipeDx > 40f && abs(librarySwipeDx) > abs(librarySwipeDy) * 1.2f) {
                                            drawerOpen = true
                                            librarySwipeDx = 0f
                                        }
                                    }
                                )
                            }
                        }
                ) {
                    LibraryScreen(
                        state = state,
                        displayState = displayState,
                        bottomInsetPadding = PaddingValues(bottom = miniDockHeightDp + 16.dp),
                        onOpenDrawer = { drawerOpen = true },
                        onToggleSearch = { viewModel.toggleSearchVisible() },
                        onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                        onSelectTab = { viewModel.selectTab(it) },
                        onSelectGroupFilter = { viewModel.selectGroupFilter(it) },
                        onSelectPlaylist = { viewModel.selectPlaylist(it) },
                        onTrackClick = { track, list ->
                            viewModel.playTrackFromList(track, list)
                            openPlayerAnimated()
                        },
                        onPlayAll = { list ->
                            viewModel.playAll(list)
                            openPlayerAnimated()
                        },
                        onShuffleAll = { list ->
                            viewModel.shuffleAll(list)
                            openPlayerAnimated()
                        },
                        onTrackMoreClick = { track -> optionsTrack = track },
                        onLoadLocalAudio = {
                            launchingExternalFlow = true
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onScanDeviceLibrary = {
                            if (hasAudioPermission()) {
                                viewModel.refreshLibrary(hasPermission = true, showScanBar = true)
                                viewModel.showToast("Library scanned")
                            } else {
                                launchingExternalFlow = true
                                audioPermissionLauncher.launch(audioReadPermission)
                            }
                        },
                        onAddMusicFolder = {
                            launchingExternalFlow = true
                            folderPickerLauncher.launch(null)
                        },
                        onOpenRecorder = { recorderSheetOpen = true },
                        onOpenPlayer = { openPlayerAnimated() },
                        onOpenSettings = { settingsScreenOpen = true },
                        onSortOrderSelected = { viewModel.setSortOrder(it) },
                        onCreatePlaylistClick = { createPlaylistDialogOpen = true },
                        onDeletePlaylistClick = { deletePlaylistConfirm = it }
                    )

                    if (playerExpansion.value < 0.99f) {
                        MiniPlayerDock(
                            state = state,
                            progressFlow = viewModel.progressState,
                            onTapExpand = { openPlayerAnimated() },
                            onDragUpDelta = { dragUpPx ->
                                scope.launch {
                                    val next = (dragUpPx / containerHeightPx).coerceIn(0f, 1f)
                                    playerExpansion.snapTo(next)
                                }
                            },
                            onDragUpEnd = { shouldOpen ->
                                if (shouldOpen || playerExpansion.value > 0.18f) {
                                    openPlayerAnimated()
                                } else {
                                    closePlayerAnimated()
                                }
                            },
                            onTogglePlayPause = { viewModel.togglePlayPause() },
                            onSwipeNext = { viewModel.skipToNext() },
                            onSwipePrev = { viewModel.skipToPrevious() },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }

                // Layer 2: Full Player Screen using GPU graphicsLayer translation
                if (playerExpansion.value > 0.005f || isPlayerExpandedState) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = (1f - playerExpansion.value) * containerHeightPx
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
                                launchingExternalFlow = true
                                audioPickerLauncher.launch(arrayOf("audio/*"))
                            },
                            onExportCurrentTrack = {
                                state.currentTrack?.let { exportTargetTrack = it }
                            },
                            onOpenQueueSheet = { queueSheetOpen = true },
                            onOpenSettingsSheet = { settingsScreenOpen = true },
                            onToggleLinkTempoPitch = { viewModel.toggleLinkTempoAndPitch() },
                            onTempoFractionChange = { frac ->
                                viewModel.setTempoPercent(fractionToTempo(frac))
                            },
                            onTempoStep = { delta -> viewModel.stepTempo(delta) },
                            onTempoReset = { viewModel.resetTempo() },
                            onPitchFractionChange = { frac ->
                                viewModel.setPitchSemitones(fractionToPitch(frac))
                            },
                            onPitchStep = { sign -> viewModel.stepPitch(sign) },
                            onPitchReset = { viewModel.resetPitch() },
                            onToggleReverb = { viewModel.toggleReverb() },
                            onSelectReverbPreset = { preset -> viewModel.selectReverbPreset(preset) },
                            onResetReverb = { viewModel.resetReverb() },
                            onResetAllEffects = { viewModel.resetAllEffects() },
                            onThicknessSelected = { viewModel.setSliderThickness(it) },
                            onSeekToMs = { viewModel.seekTo(it) },
                            onTogglePlayPause = { viewModel.togglePlayPause() },
                            onCycleRepeat = { viewModel.cycleRepeatMode() },
                            onPreviousTrack = { viewModel.skipToPrevious() },
                            onNextTrack = { viewModel.skipToNext() },
                            onRewindStep = { viewModel.seekRelative(-state.seekStepSeconds) },
                            onForwardStep = { viewModel.seekRelative(state.seekStepSeconds) },
                            onToggleShuffle = { viewModel.toggleShuffle() }
                        )
                    }
                }

                // Layer 2.5: Dedicated Full-Screen Settings Page
                AnimatedVisibility(
                    visible = settingsScreenOpen,
                    enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                    exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut()
                ) {
                    SettingsScreen(
                        state = state,
                        onBack = { settingsScreenOpen = false },
                        onBackgroundPlaybackChange = { viewModel.setBackgroundPlaybackEnabled(it) },
                        onPauseOnHeadsetUnplugChange = { viewModel.setPauseOnHeadsetUnplug(it) },
                        onAutoDetectNewSongsChange = { viewModel.setAutoDetectNewSongs(it) },
                        onMusicFilesOnlyChange = { viewModel.setMusicFilesOnly(it) },
                        onMinTrackDurationSelected = { viewModel.setMinTrackDurationSec(it) },
                        onSortOrderSelected = { viewModel.setSortOrder(it) },
                        onAccentThemeSelected = { viewModel.setAccentTheme(it) },
                        onThicknessSelected = { viewModel.setSliderThickness(it) },
                        onQualityModeSelected = { viewModel.setDspQualityMode(it) },
                        onRememberPerTrackChange = { viewModel.setRememberPerTrackEffects(it) },
                        onLinkTempoPitchChange = { viewModel.setLinkTempoAndPitch(it) },
                        onSeekStepSelected = { viewModel.setSeekStepSeconds(it) },
                        onPitchStepSelected = { viewModel.setPitchStepSemitones(it) },
                        onSleepTimerSelected = { viewModel.setSleepTimerMinutes(it) },
                        onRescanLibrary = {
                            if (hasAudioPermission()) {
                                viewModel.refreshLibrary(hasPermission = true, showScanBar = true)
                                viewModel.showToast("Library scanned")
                            } else {
                                launchingExternalFlow = true
                                audioPermissionLauncher.launch(audioReadPermission)
                            }
                        },
                        onResetAllEffects = { viewModel.resetAllEffects() }
                    )
                }

                // Layer 3: Side Drawer Backdrop + Drawer
                AnimatedVisibility(
                    visible = drawerOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.65f))
                            .clickable { drawerOpen = false }
                    )
                }
                AnimatedVisibility(
                    visible = drawerOpen,
                    enter = slideInHorizontally(initialOffsetX = { -it }),
                    exit = slideOutHorizontally(targetOffsetX = { -it })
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
                        onOpenRecorder = { recorderSheetOpen = true },
                        onOpenAudioPicker = {
                            launchingExternalFlow = true
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onScanDeviceLibrary = {
                            if (hasAudioPermission()) {
                                viewModel.refreshLibrary(hasPermission = true, showScanBar = true)
                                viewModel.showToast("Scanned ${state.allTracks.size} tracks")
                            } else {
                                launchingExternalFlow = true
                                audioPermissionLauncher.launch(audioReadPermission)
                            }
                        },
                        onAddMusicFolder = {
                            launchingExternalFlow = true
                            folderPickerLauncher.launch(null)
                        },
                        onOpenNowPlaying = { openPlayerAnimated() },
                        onOpenFullSettings = { settingsScreenOpen = true },
                        onResetEffects = { viewModel.resetAllEffects() }
                    )
                }

                // Layer 4: Bottom Sheets & Dialogs
                if (queueSheetOpen) {
                    QueueBottomSheet(
                        state = state,
                        onSelectQueueIndex = { idx -> viewModel.jumpToQueueIndex(idx) },
                        onMoveQueueItem = { from, to -> viewModel.moveQueueItem(from, to) },
                        onRemoveQueueIndex = { idx -> viewModel.removeFromQueue(idx) },
                        onClearQueue = { viewModel.clearQueue() },
                        onLoadAudioClick = {
                            queueSheetOpen = false
                            launchingExternalFlow = true
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onDismiss = { queueSheetOpen = false }
                    )
                }

                if (recorderSheetOpen) {
                    AudioRecorderBottomSheet(
                        isRecording = state.isRecording,
                        recordingSeconds = state.recordingSeconds,
                        amplitude = state.recordingAmplitude,
                        onStartRecord = {
                            val micGranted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (micGranted) {
                                viewModel.startAudioRecording()
                            } else {
                                launchingExternalFlow = true
                                recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onStopAndSave = {
                            viewModel.stopAndSaveRecording()
                            recorderSheetOpen = false
                            openPlayerAnimated()
                        },
                        onCancel = {
                            viewModel.cancelRecording()
                            recorderSheetOpen = false
                        }
                    )
                }

                val currentOptionsTrack = optionsTrack
                if (currentOptionsTrack != null) {
                    val activePlaylistId = if (state.activeTab == LibraryTab.PLAYLISTS) state.selectedPlaylistId else null
                    val canRemoveFromList = activePlaylistId != null || currentOptionsTrack.isImported
                    val canRenameOrDeleteFile = currentOptionsTrack.isRecorded || currentOptionsTrack.isExported

                    SongOptionsBottomSheet(
                        track = currentOptionsTrack,
                        isInsidePlaylist = activePlaylistId != null,
                        onPlayNow = {
                            optionsTrack = null
                            viewModel.playTrackFromList(currentOptionsTrack, state.allTracks)
                            openPlayerAnimated()
                        },
                        onPlayNext = {
                            optionsTrack = null
                            viewModel.enqueuePlayNext(currentOptionsTrack)
                        },
                        onAddToQueue = {
                            optionsTrack = null
                            viewModel.enqueueAddToEnd(currentOptionsTrack)
                        },
                        onAddToPlaylist = {
                            optionsTrack = null
                            playlistDialogTrack = currentOptionsTrack
                        },
                        onExportTrack = {
                            optionsTrack = null
                            exportTargetTrack = currentOptionsTrack
                        },
                        onShowInfo = {
                            optionsTrack = null
                            infoTrack = currentOptionsTrack
                        },
                        onRenameFile = if (canRenameOrDeleteFile) {
                            {
                                optionsTrack = null
                                renameTargetTrack = currentOptionsTrack
                            }
                        } else null,
                        onDeleteFile = if (canRenameOrDeleteFile) {
                            {
                                optionsTrack = null
                                deleteTrackConfirm = currentOptionsTrack
                            }
                        } else null,
                        onRemoveFromList = if (canRemoveFromList) {
                            {
                                optionsTrack = null
                                if (activePlaylistId != null) {
                                    viewModel.removeTrackFromPlaylist(activePlaylistId, currentOptionsTrack.id)
                                } else {
                                    viewModel.removeImportedTrack(currentOptionsTrack)
                                }
                            }
                        } else null,
                        onDismiss = { optionsTrack = null }
                    )
                }

                val dialogTrack = playlistDialogTrack
                if (dialogTrack != null || createPlaylistDialogOpen) {
                    CreateOrPickPlaylistDialog(
                        playlists = state.playlists,
                        targetTrack = dialogTrack,
                        onSelectPlaylist = { pl ->
                            if (dialogTrack != null) {
                                viewModel.addTrackToPlaylist(pl.id, dialogTrack)
                            }
                        },
                        onCreatePlaylist = { name ->
                            viewModel.createPlaylist(name, dialogTrack)
                        },
                        onDismiss = {
                            playlistDialogTrack = null
                            createPlaylistDialogOpen = false
                        }
                    )
                }

                val currentInfoTrack = infoTrack
                if (currentInfoTrack != null) {
                    TrackInfoDialog(
                        track = currentInfoTrack,
                        onDismiss = { infoTrack = null }
                    )
                }

                val activeExportTrack = exportTargetTrack
                if (activeExportTrack != null) {
                    ExportAudioDialog(
                        track = activeExportTrack,
                        tempoPercent = state.tempoPercent,
                        pitchSemitones = state.pitchSemitones,
                        reverbEnabled = state.reverbEnabled,
                        reverbPreset = state.reverbPreset,
                        isExporting = state.isExporting,
                        exportProgress = state.exportProgress,
                        onStartExport = { fmt -> viewModel.startExport(activeExportTrack, fmt) },
                        onCancelExport = { viewModel.cancelExport() },
                        onDismiss = { exportTargetTrack = null }
                    )
                }

                val activeRenameTrack = renameTargetTrack
                if (activeRenameTrack != null) {
                    RenameTrackDialog(
                        currentTitle = activeRenameTrack.title,
                        onConfirmRename = { newName ->
                            viewModel.renameRecording(activeRenameTrack, newName)
                        },
                        onDismiss = { renameTargetTrack = null }
                    )
                }

                val activeDeleteTrack = deleteTrackConfirm
                if (activeDeleteTrack != null) {
                    DeleteConfirmDialog(
                        title = "Delete File?",
                        message = "Permanently delete \"${activeDeleteTrack.title}\"?",
                        confirmLabel = "Delete",
                        onConfirm = { viewModel.deleteRecording(activeDeleteTrack) },
                        onDismiss = { deleteTrackConfirm = null }
                    )
                }

                val activeDeletePlaylist = deletePlaylistConfirm
                if (activeDeletePlaylist != null) {
                    DeleteConfirmDialog(
                        title = "Delete Playlist?",
                        message = "Delete \"${activeDeletePlaylist.name}\"? Your audio files will not be deleted.",
                        confirmLabel = "Delete",
                        onConfirm = { viewModel.deletePlaylist(activeDeletePlaylist.id) },
                        onDismiss = { deletePlaylistConfirm = null }
                    )
                }

                AnimatedVisibility(
                    visible = state.toastMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    FloatingToastBanner(message = state.toastMessage.orEmpty())
                }
            }

            // Layer 5: Branded Splash Screen with Exact User Logo on #05080D
            AnimatedVisibility(
                visible = showSplash,
                enter = EnterTransition.None,
                exit = fadeOut(animationSpec = tween(durationMillis = 350))
            ) {
                SplashScreenOverlay()
            }
        }
    }
}

@Composable
private fun SplashScreenOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SplashBg)
            .testTag("splash_screen_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.app_logo),
                contentDescription = "Music Speed Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(188.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Music Speed",
                fontFamily = ChakraPetchFont,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                letterSpacing = 0.8.sp,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Real-Time Pitch & Tempo",
                fontFamily = PlusJakartaSansFont,
                fontSize = 12.5.sp,
                color = TextMuted
            )
        }
    }
}
