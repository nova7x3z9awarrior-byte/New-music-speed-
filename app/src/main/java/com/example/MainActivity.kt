package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.music.MusicFullPlayerOverlay
import com.example.music.MusicHostScreen
import com.example.music.audio.DspEngineController
import com.example.music.audio.PlaybackService
import com.example.music.ui.MusicPlayerViewModel
import com.example.music.ui.screens.MiniPlayerDock
import com.example.music.ui.theme.MusicSpeedTheme
import com.example.ui.screens.MusicSettingsScreen
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.LocalNexaPalette
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.buildNexaPalette
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var pendingExternalAudioUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            extractExternalAudioUri(intent)?.let { pendingExternalAudioUri = it }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        setContent {
            NeoXMusicAppRoot(
                externalAudioUri = pendingExternalAudioUri,
                onExternalAudioHandled = { pendingExternalAudioUri = null },
                onSystemBarThemeChanged = { isDark, bgArgb ->
                    val style = if (isDark) {
                        SystemBarStyle.dark(bgArgb)
                    } else {
                        SystemBarStyle.light(bgArgb, bgArgb)
                    }
                    val navStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    enableEdgeToEdge(
                        statusBarStyle = style,
                        navigationBarStyle = navStyle
                    )
                }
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

    companion object {
        const val ACTION_OPEN_MUSIC_SHORTCUT = "com.example.action.OPEN_MUSIC"
        private const val PREFS_NAME = "neox_music_shell_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ACCENT_PRESET = "accent_preset"
        private const val KEY_SPEED_CHANGER = "speed_changer_enabled"

        internal fun loadThemeMode(context: Context): ThemeMode {
            val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_THEME_MODE, ThemeMode.ADAPTIVE.name)
            return ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.ADAPTIVE
        }

        internal fun saveThemeMode(context: Context, mode: ThemeMode) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_THEME_MODE, mode.name)
                .apply()
        }

        internal fun loadAccentPreset(context: Context): AccentPreset {
            val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ACCENT_PRESET, AccentPreset.INDIGO.name)
            return AccentPreset.entries.firstOrNull { it.name == saved } ?: AccentPreset.INDIGO
        }

        internal fun saveAccentPreset(context: Context, preset: AccentPreset) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ACCENT_PRESET, preset.name)
                .apply()
        }

        internal fun loadSpeedChangerEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SPEED_CHANGER, false)
        }

        internal fun saveSpeedChangerEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SPEED_CHANGER, enabled)
                .apply()
        }
    }
}

@Composable
fun NeoXMusicAppRoot(
    viewModel: MusicPlayerViewModel = viewModel(),
    externalAudioUri: Uri? = null,
    onExternalAudioHandled: () -> Unit = {},
    onSystemBarThemeChanged: (isDark: Boolean, bgArgb: Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(MainActivity.loadThemeMode(context)) }
    var accentPreset by remember { mutableStateOf(MainActivity.loadAccentPreset(context)) }
    var speedChangerEnabled by remember { mutableStateOf(MainActivity.loadSpeedChangerEnabled(context)) }

    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.ADAPTIVE -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val palette = remember(isDark, accentPreset) {
        buildNexaPalette(isDark = isDark, accent = accentPreset.color)
    }

    SideEffect {
        onSystemBarThemeChanged(isDark, palette.bgPlain.toArgb())
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var isFullPlayerExpanded by rememberSaveable { mutableStateOf(false) }
    var settingsScreenOpen by rememberSaveable { mutableStateOf(false) }

    val fullPlayerExpansion = remember { Animatable(if (isFullPlayerExpanded) 1f else 0f) }
    val smoothExpandEasing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val smoothCollapseEasing = remember { CubicBezierEasing(0.4f, 0f, 0.2f, 1f) }

    fun openFullPlayer() {
        settingsScreenOpen = false
        isFullPlayerExpanded = true
        scope.launch {
            fullPlayerExpansion.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 300, easing = smoothExpandEasing)
            )
        }
    }

    fun closeFullPlayer() {
        isFullPlayerExpanded = false
        scope.launch {
            fullPlayerExpansion.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 250, easing = smoothCollapseEasing)
            )
        }
    }

    LaunchedEffect(externalAudioUri) {
        val uri = externalAudioUri ?: return@LaunchedEffect
        viewModel.openExternalAudioUri(uri)
        openFullPlayer()
        onExternalAudioHandled()
    }

    val showMiniDock = !state.miniPlayerDismissed &&
        state.currentTrack != null &&
        !settingsScreenOpen

    CompositionLocalProvider(LocalNexaPalette provides palette) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bgPlain)
        ) {
            val density = LocalDensity.current
            val shellHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }

            // Exact Neo-x Scaffold positioning: no bottom navigation bar, only MiniPlayerDock when playing
            Scaffold(
                containerColor = palette.bgPlain,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showMiniDock) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.bgPlain)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                        ) {
                            MusicSpeedTheme(hostAccent = accentPreset.color) {
                                MiniPlayerDock(
                                    state = state,
                                    progressFlow = viewModel.progressState,
                                    speedChangerEnabled = speedChangerEnabled,
                                    onTapExpand = {
                                        if (state.currentTrack != null || state.allTracks.isNotEmpty()) {
                                            openFullPlayer()
                                        }
                                    },
                                    onDragUpDelta = { deltaPx ->
                                        scope.launch {
                                            val dragRange = (shellHeightPx * 0.55f).coerceAtLeast(1f)
                                            fullPlayerExpansion.snapTo((deltaPx / dragRange).coerceIn(0f, 1f))
                                        }
                                    },
                                    onDragUpEnd = { shouldOpen ->
                                        if (shouldOpen || fullPlayerExpansion.value >= 0.22f) {
                                            openFullPlayer()
                                        } else {
                                            closeFullPlayer()
                                        }
                                    },
                                    onTogglePlayPause = { viewModel.togglePlayPause() },
                                    onSwipeNext = { viewModel.skipToNext() },
                                    onSwipePrev = { viewModel.skipToPrevious() },
                                    onClose = { viewModel.dismissMiniPlayer() },
                                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .statusBarsPadding()
                        .then(
                            if (!showMiniDock) {
                                Modifier
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .consumeWindowInsets(WindowInsets.navigationBars)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    MusicHostScreen(
                        viewModel = viewModel,
                        hostAccent = accentPreset.color,
                        speedChangerEnabled = speedChangerEnabled,
                        isActiveTab = !settingsScreenOpen,
                        isFullPlayerOpen = isFullPlayerExpanded || fullPlayerExpansion.value > 0.005f,
                        onOpenMusicSettings = {
                            settingsScreenOpen = true
                        },
                        onOpenNowPlaying = { openFullPlayer() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Full-screen Music Settings (opened from Library menu, side drawer, or Full Player)
            AnimatedVisibility(
                visible = settingsScreenOpen,
                enter = slideInHorizontally(
                    animationSpec = tween(durationMillis = 260, easing = smoothExpandEasing),
                    initialOffsetX = { it }
                ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(durationMillis = 220, easing = smoothCollapseEasing),
                    targetOffsetX = { it }
                ) + fadeOut(animationSpec = tween(durationMillis = 160))
            ) {
                MusicSettingsScreen(
                    musicViewModel = viewModel,
                    themeMode = themeMode,
                    accentPreset = accentPreset,
                    speedChangerEnabled = speedChangerEnabled,
                    onThemeModeChange = { next ->
                        themeMode = next
                        MainActivity.saveThemeMode(context, next)
                    },
                    onAccentPresetChange = { next ->
                        accentPreset = next
                        MainActivity.saveAccentPreset(context, next)
                    },
                    onSpeedChangerEnabledChange = { next ->
                        speedChangerEnabled = next
                        MainActivity.saveSpeedChangerEnabled(context, next)
                    },
                    onBack = { settingsScreenOpen = false }
                )
            }

            // Exact Neo-x Full Player Overlay
            MusicFullPlayerOverlay(
                viewModel = viewModel,
                hostAccent = accentPreset.color,
                speedChangerEnabled = speedChangerEnabled,
                expansionProgress = fullPlayerExpansion.value,
                isExpanded = isFullPlayerExpanded,
                onDragProgress = { next ->
                    scope.launch { fullPlayerExpansion.snapTo(next) }
                },
                onDragEnd = { shouldCollapse ->
                    if (shouldCollapse) closeFullPlayer() else openFullPlayer()
                },
                onCollapseRequested = { closeFullPlayer() },
                onOpenMusicSettings = {
                    closeFullPlayer()
                    settingsScreenOpen = true
                }
            )
        }
    }
}
