package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.DspEngineController
import com.example.audio.DspQualityMode
import com.example.audio.QuickEffectPreset
import com.example.audio.ReverbPreset
import com.example.data.PlaybackProgress
import com.example.data.RepeatModeState
import com.example.ui.MusicPlayerUiState
import com.example.ui.components.AppVectors
import com.example.ui.components.ArtworkAmbientPalette
import com.example.ui.components.AudioSeekbar
import com.example.ui.components.CenterOriginSleekSlider
import com.example.ui.components.DiamondMoreIcon
import com.example.ui.components.ResetCircleIcon
import com.example.ui.components.ReverbSquareSwitch
import com.example.ui.components.SharpChevronDownIcon
import com.example.ui.components.SharpChevronRightIcon
import com.example.ui.components.SharpIconButton
import com.example.ui.components.SharpMinusIcon
import com.example.ui.components.SharpPlusIcon
import com.example.ui.components.TrackArtworkBox
import com.example.ui.components.TrackArtworkLoader
import com.example.ui.components.TransportForwardIcon
import com.example.ui.components.TransportNextIcon
import com.example.ui.components.TransportPauseIcon
import com.example.ui.components.TransportPlayIcon
import com.example.ui.components.TransportPrevIcon
import com.example.ui.components.TransportRepeatIcon
import com.example.ui.components.TransportRewindIcon
import com.example.ui.components.TransportShuffleIcon
import com.example.ui.components.TransportShuffleOffIcon
import com.example.ui.components.UnipolarSleekSlider
import com.example.ui.components.liquidGlassCapsule
import com.example.ui.components.premiumClickable
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.MiniPlayerSurface
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceArtInactive
import com.example.ui.theme.SurfaceMenu
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating Apple Music-style rounded capsule mini player with soft shadow, clean glyph controls,
 * hairline bottom progress indicator, drag-up-to-expand, and swipe-to-skip.
 */
@Composable
fun MiniPlayerDock(
    state: MusicPlayerUiState,
    progressFlow: StateFlow<PlaybackProgress>,
    onTapExpand: () -> Unit,
    onDragUpDelta: (Float) -> Unit,
    onDragUpEnd: (Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit,
    ambientGlowPrimary: Color = Color(0xFF9C2555),
    ambientGlowSecondary: Color = Color(0xFF56237E),
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val title = state.currentTrack?.title ?: "Not Playing"
    val effectsActive = remember(
        state.tempoPercent,
        state.pitchSemitones,
        state.reverbEnabled,
        state.equalizer.enabled
    ) {
        abs(state.tempoPercent - 100f) >= 0.5f ||
            abs(state.pitchSemitones) >= 0.004f ||
            state.reverbEnabled ||
            state.equalizer.enabled
    }
    val metaText = remember(
        state.currentTrack?.artist,
        effectsActive,
        state.tempoPercent,
        state.pitchSemitones,
        state.reverbEnabled,
        state.reverbPreset,
        state.equalizer.enabled
    ) {
        if (effectsActive) {
            buildString {
                append("${state.tempoPercent.roundToInt()}% · ${formatPitch(state.pitchSemitones)}")
                if (state.reverbEnabled) append(" · ${state.reverbPreset.label}")
                if (state.equalizer.enabled) append(" · EQ")
            }
        } else {
            state.currentTrack?.artist?.takeIf { it.isNotBlank() } ?: "Tap to browse songs"
        }
    }

    val density = LocalDensity.current
    val axisLockXPx = with(density) { 20.dp.toPx() }
    val axisLockYPx = with(density) { 12.dp.toPx() }
    val swipeTrackPx = with(density) { 56.dp.toPx() }
    val openDragPx = with(density) { 56.dp.toPx() }

    var dragAxisDecided by remember { mutableStateOf<String?>(null) }
    var totalDx by remember { mutableFloatStateOf(0f) }
    var totalDy by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .liquidGlassCapsule(
                    primaryGlow = ambientGlowPrimary,
                    secondaryGlow = ambientGlowSecondary,
                    baseAlpha = 0.48f
                )
                .testTag("mini_player_dock")
                .semantics {
                    role = Role.Button
                    contentDescription = "Open full player for $title"
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onTapExpand() })
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            dragAxisDecided = null
                            totalDx = 0f
                            totalDy = 0f
                        },
                        onDrag = { change, dragAmount ->
                            totalDx += dragAmount.x
                            totalDy += dragAmount.y
                            if (dragAxisDecided == null) {
                                if (abs(totalDy) > axisLockYPx && abs(totalDy) >= abs(totalDx)) {
                                    dragAxisDecided = "vertical"
                                } else if (abs(totalDx) > axisLockXPx && abs(totalDx) > abs(totalDy)) {
                                    dragAxisDecided = "horizontal"
                                }
                            }
                            if (dragAxisDecided == "vertical") {
                                change.consume()
                                onDragUpDelta((-totalDy).coerceAtLeast(0f))
                            } else if (dragAxisDecided == "horizontal") {
                                change.consume()
                            }
                        },
                        onDragEnd = {
                            when (dragAxisDecided) {
                                "vertical" -> onDragUpEnd(-totalDy > openDragPx)
                                "horizontal" -> {
                                    if (totalDx < -swipeTrackPx) onSwipeNext()
                                    else if (totalDx > swipeTrackPx) onSwipePrev()
                                }
                            }
                            dragAxisDecided = null
                        },
                        onDragCancel = {
                            if (dragAxisDecided == "vertical") onDragUpEnd(false)
                            dragAxisDecided = null
                        }
                    )
                }
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtworkBox(
                    trackUri = state.currentTrack?.uri,
                    iconTint = accent.primary,
                    boxSize = 40.dp,
                    shape = RoundedCornerShape(10.dp),
                    backgroundColor = SurfaceArtInactive,
                    iconSize = 18.dp
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        letterSpacing = (-0.2).sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = metaText,
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = if (effectsActive) accent.primary else TextPrimary.copy(alpha = 0.74f),
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SharpIconButton(
                    onClick = { if (state.queue.size > 1) onSwipePrev() else onTapExpand() },
                    contentDescriptionText = "Previous Track",
                    testTagName = "mini_prev_button",
                    touchSize = 48.dp
                ) {
                    TransportPrevIcon(
                        color = if (state.queue.size > 1) TextPrimary else TextPrimary.copy(alpha = 0.40f),
                        size = 19.dp
                    )
                }

                SharpIconButton(
                    onClick = onTogglePlayPause,
                    contentDescriptionText = if (state.isPlaying) "Pause" else "Play",
                    testTagName = "mini_play_button",
                    touchSize = 48.dp
                ) {
                    if (state.isPlaying) {
                        TransportPauseIcon(color = TextPrimary, size = 21.dp)
                    } else {
                        TransportPlayIcon(color = TextPrimary, size = 21.dp)
                    }
                }

                SharpIconButton(
                    onClick = { if (state.queue.size > 1) onSwipeNext() else onTapExpand() },
                    contentDescriptionText = "Next Track",
                    testTagName = "mini_next_button",
                    touchSize = 48.dp
                ) {
                    TransportNextIcon(
                        color = if (state.queue.size > 1) TextPrimary else TextPrimary.copy(alpha = 0.40f),
                        size = 19.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniProgressStrip(progressFlow: StateFlow<PlaybackProgress>) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val frac = if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(Color.White.copy(alpha = 0.08f))
    ) {
        if (frac > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(2.dp)
                    .background(Color.White.copy(alpha = 0.72f))
            )
        }
    }
}

/**
 * Apple Music-inspired Full-Screen Player:
 * Living ambient gradient derived strictly from the active track's embedded artwork,
 * oversized spring-scaled hero cover art, effortless 1-tap studio Speed/Pitch/Reverb deck,
 * capsule seekbar, bold transport controls, and frosted pill utility dock.
 */
@Composable
fun FullPlayerScreen(
    state: MusicPlayerUiState,
    progressFlow: StateFlow<PlaybackProgress>,
    onCollapseClick: () -> Unit,
    onHeaderDragDownDelta: (Float) -> Unit,
    onHeaderDragDownEnd: (Boolean) -> Unit,
    onLoadAudioClick: () -> Unit,
    onExportCurrentTrack: () -> Unit,
    onOpenQueueSheet: () -> Unit,
    onOpenEqualizerSheet: () -> Unit,
    onOpenSleepTimerDialog: () -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onToggleLinkTempoPitch: () -> Unit,
    onTempoFractionChange: (Float) -> Unit,
    onTempoStep: (Float) -> Unit,
    onTempoReset: () -> Unit,
    onOpenTempoInput: () -> Unit,
    onPitchFractionChange: (Float) -> Unit,
    onPitchStep: (Int) -> Unit,
    onPitchReset: () -> Unit,
    onOpenPitchInput: () -> Unit,
    onToggleReverb: () -> Unit,
    onSelectReverbPreset: (ReverbPreset) -> Unit,
    onReverbWetMixChange: (Float) -> Unit,
    onReverbDryMixChange: (Float) -> Unit,
    onReverbRoomSizeChange: (Float) -> Unit,
    onApplyQuickPreset: (QuickEffectPreset) -> Unit,
    onResetReverb: () -> Unit,
    onResetAllEffects: () -> Unit,
    onShareCurrentTrack: () -> Unit = {},
    onShowCurrentInfo: () -> Unit = {},
    onSeekToMs: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onCycleRepeat: () -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onRewindStep: () -> Unit,
    onForwardStep: () -> Unit,
    onToggleShuffle: () -> Unit,
    isCurrentFavorite: Boolean = false,
    onToggleFavoriteCurrent: () -> Unit = {},
    onAddCurrentToPlaylist: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val context = LocalContext.current
    var topMenuExpanded by remember { mutableStateOf(false) }
    var showEffectsPanel by remember { mutableStateOf(false) }
    var reverbDrawerExpanded by remember { mutableStateOf(true) }
    var headerDragDy by remember { mutableFloatStateOf(0f) }

    // Living ambient backdrop tint extracted strictly from the current track's embedded cover art
    var ambientPalette by remember { mutableStateOf<ArtworkAmbientPalette?>(null) }
    LaunchedEffect(state.currentTrack?.uri) {
        ambientPalette = TrackArtworkLoader.extractAmbientPalette(context, state.currentTrack?.uri)
    }

    // Exact Open UI Apple Music sampled idle tones (#31101D plum -> #260C16 wine -> #040304 velvet black)
    val targetTop = ambientPalette?.topColor ?: Color(0xFF31101D)
    val targetBottom = ambientPalette?.bottomColor ?: Color(0xFF260C16)
    val bgTop by animateColorAsState(
        targetValue = targetTop,
        animationSpec = tween(durationMillis = 650),
        label = "playerAmbientTop"
    )
    val bgBottom by animateColorAsState(
        targetValue = targetBottom,
        animationSpec = tween(durationMillis = 650),
        label = "playerAmbientBottom"
    )

    // Subtle living aura drift active only while playing (zero idle GPU work when paused)
    val glowPhase = if (state.isPlaying) {
        val ambientMotion = rememberInfiniteTransition(label = "playerAmbientGlow")
        ambientMotion.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 9000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glowDrift"
        ).value
    } else {
        0.5f
    }

    // Spring-bounced Apple Music star favorite animation
    val favScale = remember { Animatable(1f) }
    var favMounted by remember { mutableStateOf(false) }
    LaunchedEffect(isCurrentFavorite) {
        if (!favMounted) {
            favMounted = true
            return@LaunchedEffect
        }
        favScale.snapTo(0.72f)
        favScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.42f,
                stiffness = 520f
            )
        )
    }

    val effectsActive = remember(
        state.tempoPercent,
        state.pitchSemitones,
        state.reverbEnabled,
        state.equalizer.enabled
    ) {
        abs(state.tempoPercent - 100f) >= 0.5f ||
            abs(state.pitchSemitones) >= 0.004f ||
            state.reverbEnabled ||
            state.equalizer.enabled
    }

    val isSleepEndOfTrack = state.sleepTimerSelectedMinutes == DspEngineController.SLEEP_TIMER_END_OF_TRACK
    val sleepActive = isSleepEndOfTrack || state.sleepTimerRemainingSec > 0

    // Iconic Apple Music cover scale: fills out while playing, settles softly when paused
    val artScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.87f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessLow),
        label = "heroArtworkScale"
    )

    val dismissDragPx = with(LocalDensity.current) { 56.dp.toPx() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            bgTop,
                            bgBottom,
                            Color(0xFF040304)
                        )
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.05f + glowPhase * 0.035f),
                            Color.Transparent
                        ),
                        center = Offset(
                            size.width * (0.36f + glowPhase * 0.28f),
                            size.height * (0.20f + glowPhase * 0.08f)
                        ),
                        radius = size.width * 0.92f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.primary.copy(alpha = if (state.isPlaying) 0.10f + (1f - glowPhase) * 0.05f else 0.05f),
                            Color.Transparent
                        ),
                        center = Offset(
                            size.width * (0.68f - glowPhase * 0.30f),
                            size.height * 0.42f
                        ),
                        radius = size.width * 0.78f
                    )
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Drag-to-dismiss header with Apple Music grab pill
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player_header_drag_area")
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { headerDragDy = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            headerDragDy += dragAmount
                            onHeaderDragDownDelta(headerDragDy.coerceAtLeast(0f))
                        },
                        onDragEnd = {
                            onHeaderDragDownEnd(headerDragDy > dismissDragPx)
                            headerDragDy = 0f
                        },
                        onDragCancel = {
                            onHeaderDragDownEnd(false)
                            headerDragDy = 0f
                        }
                    )
                }
                .padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.32f))
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SharpIconButton(
                    onClick = onCollapseClick,
                    contentDescriptionText = "Back to Library",
                    testTagName = "collapse_player_button",
                    touchSize = 48.dp,
                    visualCircleSize = 36.dp,
                    visualCircleColor = Color.White.copy(alpha = 0.12f)
                ) {
                    SharpChevronDownIcon(color = Color.White, size = 18.dp)
                }

                // Centered tappable status pill (Sleep Timer if active, otherwise clean label)
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(
                            if (sleepActive) Color.White.copy(alpha = 0.18f)
                            else Color.Transparent
                        )
                        .testTag("player_header_status_pill")
                        .premiumClickable(pressScale = 0.94f) {
                            onOpenSleepTimerDialog()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (sleepActive) {
                            Icon(
                                imageVector = AppVectors.Bedtime,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = when {
                                isSleepEndOfTrack -> "Sleep · End of track"
                                state.sleepTimerRemainingSec > 0 ->
                                    "Sleep · ${formatTimeSec(state.sleepTimerRemainingSec)}"
                                showEffectsPanel -> "Speed & Effects"
                                else -> "Now Playing"
                            },
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                letterSpacing = 0.2.sp,
                                color = if (sleepActive) Color.White else Color.White.copy(alpha = 0.68f),
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box {
                    SharpIconButton(
                        onClick = { topMenuExpanded = true },
                        contentDescriptionText = "Player Options",
                        testTagName = "player_menu_button",
                        touchSize = 48.dp,
                        visualCircleSize = 36.dp,
                        visualCircleColor = Color.White.copy(alpha = 0.12f)
                    ) {
                        DiamondMoreIcon(color = Color.White, size = 18.dp)
                    }

                    DropdownMenu(
                        expanded = topMenuExpanded,
                        onDismissRequest = { topMenuExpanded = false },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = SurfaceMenu,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp
                    ) {
                        DropdownMenuItem(
                            text = {
                                MenuRowLabel(
                                    label = "Equalizer",
                                    badge = if (state.equalizer.enabled) "ON" else null,
                                    accentColor = accent.primary
                                )
                            },
                            onClick = {
                                topMenuExpanded = false
                                onOpenEqualizerSheet()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                MenuRowLabel(
                                    label = "Sleep Timer",
                                    badge = when {
                                        isSleepEndOfTrack -> "End of track"
                                        state.sleepTimerRemainingSec > 0 -> formatTimeSec(state.sleepTimerRemainingSec)
                                        else -> null
                                    },
                                    accentColor = accent.primary
                                )
                            },
                            onClick = {
                                topMenuExpanded = false
                                onOpenSleepTimerDialog()
                            }
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = BorderSheet)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Load MP3 / WAV",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                            },
                            onClick = {
                                topMenuExpanded = false
                                onLoadAudioClick()
                            }
                        )
                        if (state.currentTrack != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isCurrentFavorite) "Remove from Favorites" else "Add to Favorites",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        fontWeight = if (isCurrentFavorite) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrentFavorite) accent.primary else TextPrimary
                                    )
                                },
                                modifier = Modifier.testTag("player_menu_favorite"),
                                onClick = {
                                    topMenuExpanded = false
                                    onToggleFavoriteCurrent()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Add to Playlist",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
                                    )
                                },
                                modifier = Modifier.testTag("player_menu_add_playlist"),
                                onClick = {
                                    topMenuExpanded = false
                                    onAddCurrentToPlaylist()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Share Audio",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
                                    )
                                },
                                modifier = Modifier.testTag("player_menu_share"),
                                onClick = {
                                    topMenuExpanded = false
                                    onShareCurrentTrack()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Track Info",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
                                    )
                                },
                                modifier = Modifier.testTag("player_menu_track_info"),
                                onClick = {
                                    topMenuExpanded = false
                                    onShowCurrentInfo()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Export with Effects",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent.primary
                                    )
                                },
                                onClick = {
                                    topMenuExpanded = false
                                    onExportCurrentTrack()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (state.linkTempoAndPitch) "Unlink Tempo & Pitch" else "Link Tempo & Pitch",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (state.linkTempoAndPitch) accent.primary else TextPrimary
                                )
                            },
                            onClick = {
                                topMenuExpanded = false
                                onToggleLinkTempoPitch()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Reset All Effects",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                            },
                            onClick = {
                                topMenuExpanded = false
                                onResetAllEffects()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Settings",
                                    fontFamily = InterFont,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent.primary
                                )
                            },
                            onClick = {
                                topMenuExpanded = false
                                onOpenSettingsSheet()
                            }
                        )
                    }
                }
            }
        }

        // Swappable Upper Stage: Hero Artwork (Apple Music default) <-> Speed/Pitch/Reverb Studio Deck
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AnimatedContent(
                targetState = showEffectsPanel,
                transitionSpec = {
                    (fadeIn(tween(240)) + scaleIn(initialScale = 0.96f, animationSpec = tween(240))) togetherWith
                        (fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
                },
                label = "playerUpperStage"
            ) { effectsOpen ->
                if (!effectsOpen) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val artSide = minOf(maxWidth, maxHeight, 360.dp)
                        Box(
                            modifier = Modifier
                                .size(artSide)
                                .aspectRatio(1f)
                                .graphicsLayer {
                                    scaleX = artScale
                                    scaleY = artScale
                                }
                                .shadow(
                                    elevation = if (state.isPlaying) 28.dp else 10.dp,
                                    shape = RoundedCornerShape(20.dp),
                                    ambientColor = Color.Black.copy(alpha = 0.55f),
                                    spotColor = Color.Black.copy(alpha = 0.65f)
                                )
                                .clip(RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            TrackArtworkBox(
                                trackUri = state.currentTrack?.uri,
                                iconTint = Color.White.copy(alpha = 0.85f),
                                boxSize = artSide,
                                shape = RoundedCornerShape(20.dp),
                                backgroundColor = Color.White.copy(alpha = 0.10f),
                                iconSize = artSide * 0.30f,
                                highRes = true
                            )
                        }
                    }
                } else {
                    StudioEffectsPanel(
                        state = state,
                        reverbExpanded = reverbDrawerExpanded,
                        onToggleReverbExpanded = { reverbDrawerExpanded = !reverbDrawerExpanded },
                        onOpenSettingsSheet = onOpenSettingsSheet,
                        onTempoFractionChange = onTempoFractionChange,
                        onTempoStep = onTempoStep,
                        onTempoReset = onTempoReset,
                        onOpenTempoInput = onOpenTempoInput,
                        onPitchFractionChange = onPitchFractionChange,
                        onPitchStep = onPitchStep,
                        onPitchReset = onPitchReset,
                        onOpenPitchInput = onOpenPitchInput,
                        onToggleReverb = onToggleReverb,
                        onSelectReverbPreset = onSelectReverbPreset,
                        onReverbWetMixChange = onReverbWetMixChange,
                        onReverbDryMixChange = onReverbDryMixChange,
                        onReverbRoomSizeChange = onReverbRoomSizeChange,
                        onApplyQuickPreset = onApplyQuickPreset,
                        onResetReverb = onResetReverb,
                        onResetAllEffects = onResetAllEffects
                    )
                }
            }
        }

        // Bottom Anchored Apple Music Song Title, Seekbar, Transport & Utility Dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 4.dp, bottom = 10.dp)
        ) {
            // Left-aligned Title & Artist + Circular Favorite & Playlist Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentTrack?.title ?: "Not Playing",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        letterSpacing = (-0.4).sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val artistLine = state.currentTrack?.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
                    Text(
                        text = artistLine,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.5.sp,
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // Tappable subtle live speed/pitch indicator
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (effectsActive) Color.White.copy(alpha = 0.16f)
                                else Color.White.copy(alpha = 0.08f)
                            )
                            .premiumClickable(pressScale = 0.95f) {
                                showEffectsPanel = !showEffectsPanel
                            }
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        val badgeText = buildString {
                            append("${state.tempoPercent.roundToInt()}% · ${formatPitch(state.pitchSemitones)} st")
                            if (state.reverbEnabled) append(" · ${state.reverbPreset.label}")
                            if (state.equalizer.enabled) append(" · EQ")
                        }
                        Text(
                            text = badgeText,
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = if (effectsActive) Color.White else Color.White.copy(alpha = 0.65f),
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.currentTrack != null) {
                        SharpIconButton(
                            onClick = onToggleFavoriteCurrent,
                            contentDescriptionText = if (isCurrentFavorite) "Remove from Favorites" else "Add to Favorites",
                            testTagName = "player_favorite_button",
                            touchSize = 48.dp,
                            visualCircleSize = 36.dp,
                            visualCircleColor = Color.White.copy(alpha = 0.12f)
                        ) {
                            Icon(
                                imageVector = if (isCurrentFavorite) AppVectors.Favorite else AppVectors.FavoriteBorder,
                                contentDescription = null,
                                tint = if (isCurrentFavorite) accent.primary else Color.White,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer {
                                        scaleX = favScale.value
                                        scaleY = favScale.value
                                    }
                            )
                        }
                        SharpIconButton(
                            onClick = onAddCurrentToPlaylist,
                            contentDescriptionText = "Add to Playlist",
                            testTagName = "player_add_playlist_button",
                            touchSize = 48.dp,
                            visualCircleSize = 36.dp,
                            visualCircleColor = Color.White.copy(alpha = 0.12f)
                        ) {
                            Icon(
                                imageVector = AppVectors.PlaylistAdd,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Iconic Apple Music Capsule Scrubber + Elapsed / Remaining Timestamps
            PlayerSeekbarSection(
                progressFlow = progressFlow,
                onSeekToMs = onSeekToMs,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Spacious Hero Transport Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                SharpIconButton(
                    onClick = onRewindStep,
                    contentDescriptionText = "Rewind ${state.seekStepSeconds} seconds",
                    testTagName = "rewind_button",
                    touchSize = 48.dp
                ) {
                    TransportRewindIcon(color = Color.White.copy(alpha = 0.72f), size = 22.dp)
                }

                SharpIconButton(
                    onClick = onPreviousTrack,
                    contentDescriptionText = "Previous Track",
                    testTagName = "prev_track_button",
                    touchSize = 54.dp
                ) {
                    TransportPrevIcon(color = Color.White, size = 30.dp)
                }

                // Iconic bare white Apple Music iOS Play / Pause glyph
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .testTag("play_pause_button")
                        .semantics {
                            contentDescription = if (state.isPlaying) "Pause" else "Play"
                        }
                        .premiumClickable(
                            pressScale = 0.84f,
                            role = Role.Button,
                            onClick = onTogglePlayPause
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = state.isPlaying,
                        transitionSpec = {
                            (fadeIn(tween(110)) + scaleIn(
                                initialScale = 0.72f,
                                animationSpec = spring(
                                    dampingRatio = 0.55f,
                                    stiffness = Spring.StiffnessMedium
                                )
                            )) togetherWith (fadeOut(tween(80)) + scaleOut(targetScale = 0.76f))
                        },
                        label = "playPauseMorph"
                    ) { playing ->
                        if (playing) {
                            TransportPauseIcon(color = Color.White, size = 44.dp)
                        } else {
                            TransportPlayIcon(color = Color.White, size = 44.dp)
                        }
                    }
                }

                SharpIconButton(
                    onClick = onNextTrack,
                    contentDescriptionText = "Next Track",
                    testTagName = "next_track_button",
                    touchSize = 54.dp
                ) {
                    TransportNextIcon(color = Color.White, size = 30.dp)
                }

                SharpIconButton(
                    onClick = onForwardStep,
                    contentDescriptionText = "Forward ${state.seekStepSeconds} seconds",
                    testTagName = "forward_button",
                    touchSize = 48.dp
                ) {
                    TransportForwardIcon(color = Color.White.copy(alpha = 0.72f), size = 22.dp)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Frosted Utility Strip: Shuffle · Repeat · Speed/FX · EQ · Queue
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Shuffle
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.shuffleEnabled) Color.White.copy(alpha = 0.18f)
                            else Color.Transparent
                        )
                        .testTag("shuffle_button")
                        .semantics {
                            role = Role.Button
                            contentDescription = if (state.shuffleEnabled) "Shuffle: On" else "Shuffle: Off"
                        }
                        .premiumClickable(pressScale = 0.90f, onClick = onToggleShuffle),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.shuffleEnabled) {
                        TransportShuffleIcon(color = Color.White, size = 20.dp)
                    } else {
                        TransportShuffleOffIcon(color = Color.White.copy(alpha = 0.55f), size = 20.dp)
                    }
                }

                // Repeat
                val repeatDesc = when (state.repeatMode) {
                    RepeatModeState.OFF -> "Repeat: Off"
                    RepeatModeState.ALL -> "Repeat: All"
                    RepeatModeState.ONE -> "Repeat: One"
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.repeatMode != RepeatModeState.OFF) Color.White.copy(alpha = 0.18f)
                            else Color.Transparent
                        )
                        .testTag("repeat_button")
                        .semantics {
                            role = Role.Button
                            contentDescription = repeatDesc
                        }
                        .premiumClickable(pressScale = 0.90f, onClick = onCycleRepeat),
                    contentAlignment = Alignment.Center
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        TransportRepeatIcon(
                            color = if (state.repeatMode != RepeatModeState.OFF) Color.White else Color.White.copy(alpha = 0.55f),
                            size = 20.dp
                        )
                        if (state.repeatMode == RepeatModeState.ONE) {
                            Box(
                                modifier = Modifier
                                    .offset(x = 5.dp, y = (-4).dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .padding(horizontal = 4.dp, vertical = 0.5.dp)
                            ) {
                                Text(
                                    text = "1",
                                    fontFamily = OutfitFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 8.5.sp,
                                    color = Color(0xFF040304)
                                )
                            }
                        }
                    }
                }

                // Central Prominent Speed & Effects Switch Pill
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(
                            when {
                                showEffectsPanel -> Color.White
                                effectsActive -> Color.White.copy(alpha = 0.22f)
                                else -> Color.White.copy(alpha = 0.12f)
                            }
                        )
                        .testTag("effects_toggle_button")
                        .semantics {
                            role = Role.Button
                            contentDescription = if (showEffectsPanel) "Show Album Artwork" else "Show Speed and Effects"
                        }
                        .premiumClickable(pressScale = 0.93f) {
                            showEffectsPanel = !showEffectsPanel
                        }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (showEffectsPanel) AppVectors.Album else AppVectors.TuneEqualizer,
                            contentDescription = null,
                            tint = if (showEffectsPanel) Color(0xFF040304) else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (showEffectsPanel) "Artwork" else "Speed & FX",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = if (showEffectsPanel) Color(0xFF040304) else Color.White,
                            maxLines = 1
                        )
                    }
                }

                // Equalizer Sheet
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.equalizer.enabled) Color.White.copy(alpha = 0.18f)
                            else Color.Transparent
                        )
                        .testTag("eq_quick_button")
                        .semantics {
                            role = Role.Button
                            contentDescription = if (state.equalizer.enabled) "Equalizer: On" else "Equalizer"
                        }
                        .premiumClickable(pressScale = 0.90f, onClick = onOpenEqualizerSheet),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "EQ",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (state.equalizer.enabled) Color.White else Color.White.copy(alpha = 0.58f)
                    )
                }

                // Up Next Queue
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Transparent)
                        .testTag("playing_next_button")
                        .semantics {
                            role = Role.Button
                            contentDescription = "Up Next Queue"
                        }
                        .premiumClickable(pressScale = 0.90f, onClick = onOpenQueueSheet),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppVectors.QueueMusic,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuRowLabel(
    label: String,
    badge: String?,
    accentColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontSize = 14.sp,
            fontWeight = if (badge != null) FontWeight.Bold else FontWeight.Medium,
            color = if (badge != null) accentColor else TextPrimary
        )
        if (badge != null) {
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = badge,
                style = TextStyle(
                    fontFamily = OutfitFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

@Composable
private fun StudioEffectsPanel(
    state: MusicPlayerUiState,
    reverbExpanded: Boolean,
    onToggleReverbExpanded: () -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onTempoFractionChange: (Float) -> Unit,
    onTempoStep: (Float) -> Unit,
    onTempoReset: () -> Unit,
    onOpenTempoInput: () -> Unit,
    onPitchFractionChange: (Float) -> Unit,
    onPitchStep: (Int) -> Unit,
    onPitchReset: () -> Unit,
    onOpenPitchInput: () -> Unit,
    onToggleReverb: () -> Unit,
    onSelectReverbPreset: (ReverbPreset) -> Unit,
    onReverbWetMixChange: (Float) -> Unit,
    onReverbDryMixChange: (Float) -> Unit,
    onReverbRoomSizeChange: (Float) -> Unit,
    onApplyQuickPreset: (QuickEffectPreset) -> Unit,
    onResetReverb: () -> Unit,
    onResetAllEffects: () -> Unit
) {
    val accent = LocalAppAccent.current
    val arrowRotation by animateFloatAsState(
        targetValue = if (reverbExpanded) 90f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "reverbArrowRotation"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Tempo & Pitch Frosted Group Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.09f))
                .padding(vertical = 12.dp)
        ) {
            // Tempo Block
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp)
            ) {
                Text(
                    text = "Tempo",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .testTag("tempo_value_button")
                        .semantics {
                            role = Role.Button
                            contentDescription = "Edit tempo percentage"
                        }
                        .premiumClickable(pressScale = 0.93f, onClick = onOpenTempoInput)
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${state.tempoPercent.roundToInt()}%",
                        style = TextStyle(
                            fontFamily = OutfitFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color.White,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }

                SharpIconButton(
                    onClick = onTempoReset,
                    contentDescriptionText = "Reset Tempo to 100%",
                    testTagName = "tempo_reset_button",
                    touchSize = 48.dp,
                    visualCircleSize = 32.dp,
                    visualCircleColor = Color.White.copy(alpha = 0.10f),
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    ResetCircleIcon(color = Color.White.copy(alpha = 0.85f), size = 14.dp)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SharpIconButton(
                    onClick = { onTempoStep(-1f) },
                    contentDescriptionText = "Decrease Tempo",
                    testTagName = "tempo_minus_button",
                    touchSize = 48.dp,
                    visualCircleSize = 30.dp,
                    visualCircleColor = Color.White.copy(alpha = 0.10f),
                    repeatOnHold = true
                ) {
                    SharpMinusIcon(color = Color.White, size = 13.dp)
                }

                CenterOriginSleekSlider(
                    fraction = tempoToFraction(state.tempoPercent),
                    onFractionChange = onTempoFractionChange,
                    trackHeightDp = state.sliderThicknessDp,
                    contentDescriptionText = "Tempo Slider",
                    testTagName = "tempo_slider",
                    modifier = Modifier.weight(1f)
                )

                SharpIconButton(
                    onClick = { onTempoStep(1f) },
                    contentDescriptionText = "Increase Tempo",
                    testTagName = "tempo_plus_button",
                    touchSize = 48.dp,
                    visualCircleSize = 30.dp,
                    visualCircleColor = Color.White.copy(alpha = 0.10f),
                    repeatOnHold = true
                ) {
                    SharpPlusIcon(color = Color.White, size = 13.dp)
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = Color.White.copy(alpha = 0.12f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            // Pitch Block
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp)
            ) {
                Text(
                    text = "Pitch",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .testTag("pitch_value_button")
                        .semantics {
                            role = Role.Button
                            contentDescription = "Edit pitch semitones"
                        }
                        .premiumClickable(pressScale = 0.93f, onClick = onOpenPitchInput)
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = formatPitch(state.pitchSemitones),
                        style = TextStyle(
                            fontFamily = OutfitFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color.White,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }

                SharpIconButton(
                    onClick = onPitchReset,
                    contentDescriptionText = "Reset Pitch to 0.00",
                    testTagName = "pitch_reset_button",
                    touchSize = 48.dp,
                    visualCircleSize = 32.dp,
                    visualCircleColor = Color.White.copy(alpha = 0.10f),
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    ResetCircleIcon(color = Color.White.copy(alpha = 0.85f), size = 14.dp)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SharpIconButton(
                    onClick = { onPitchStep(-1) },
                    contentDescriptionText = "Decrease Pitch",
                    testTagName = "pitch_minus_button",
                    touchSize = 48.dp,
                    visualCircleSize = 30.dp,
                    visualCircleColor = Color.White.copy(alpha = 0.10f),
                    repeatOnHold = true
                ) {
                    SharpMinusIcon(color = Color.White, size = 13.dp)
                }

                CenterOriginSleekSlider(
                    fraction = pitchToFraction(state.pitchSemitones),
                    onFractionChange = onPitchFractionChange,
                    trackHeightDp = state.sliderThicknessDp,
                    contentDescriptionText = "Pitch Slider",
                    testTagName = "pitch_slider",
                    modifier = Modifier.weight(1f)
                )

                SharpIconButton(
                    onClick = { onPitchStep(1) },
                    contentDescriptionText = "Increase Pitch",
                    testTagName = "pitch_plus_button",
                    touchSize = 48.dp,
                    visualCircleSize = 30.dp,
                    visualCircleColor = Color.White.copy(alpha = 0.10f),
                    repeatOnHold = true
                ) {
                    SharpPlusIcon(color = Color.White, size = 13.dp)
                }
            }

            AnimatedVisibility(
                visible = state.pitchSemitones <= -6f && state.dspQualityMode == DspQualityMode.SMOOTH_LOW_END,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("pitch_quality_hint")
                        .semantics {
                            role = Role.Button
                            contentDescription = "Open Settings to switch to High Precision audio mode for clearer deep pitch"
                        }
                        .premiumClickable(pressScale = 0.98f, onClick = onOpenSettingsSheet)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Tip: High Precision mode gives clearer deep pitch",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Settings",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        // Quick Effect Presets Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickEffectPreset.entries.forEach { preset ->
                val selected = preset == state.activeQuickPreset
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(
                            if (selected) Color.White else Color.White.copy(alpha = 0.11f)
                        )
                        .testTag("quick_preset_${preset.name.lowercase()}")
                        .premiumClickable(pressScale = 0.94f) { onApplyQuickPreset(preset) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = preset.label,
                        fontFamily = InterFont,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (selected) Color(0xFF040304) else Color.White,
                        maxLines = 1
                    )
                }
            }
        }

        // Reverb Frosted Group Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.09f))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("reverb_expand_button")
                        .premiumClickable(pressScale = 0.96f, onClick = onToggleReverbExpanded)
                        .padding(top = 6.dp, bottom = 6.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Reverb",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Color.White
                    )
                    if (state.reverbEnabled) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(accent.primary)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = state.reverbPreset.label,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp,
                                color = accent.onPrimary
                            )
                        }
                    }
                    Box(
                        modifier = Modifier.graphicsLayer { rotationZ = arrowRotation },
                        contentAlignment = Alignment.Center
                    ) {
                        SharpChevronRightIcon(
                            color = Color.White.copy(alpha = 0.68f),
                            size = 15.dp
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ReverbSquareSwitch(
                        checked = state.reverbEnabled,
                        onCheckedChange = onToggleReverb
                    )
                    SharpIconButton(
                        onClick = onResetReverb,
                        contentDescriptionText = "Reset Reverb",
                        testTagName = "reverb_reset_button",
                        touchSize = 48.dp,
                        visualCircleSize = 32.dp,
                        visualCircleColor = Color.White.copy(alpha = 0.10f)
                    ) {
                        ResetCircleIcon(color = Color.White.copy(alpha = 0.85f), size = 14.dp)
                    }
                }
            }

            AnimatedVisibility(
                visible = reverbExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReverbPreset.entries.forEach { preset ->
                            val selected = preset == state.reverbPreset && state.reverbEnabled
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) Color.White else Color.White.copy(alpha = 0.10f)
                                    )
                                    .testTag("reverb_space_${preset.name.lowercase()}")
                                    .premiumClickable(pressScale = 0.94f) {
                                        onSelectReverbPreset(preset)
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = preset.label,
                                    fontFamily = InterFont,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp,
                                    color = if (selected) Color(0xFF040304) else Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    ReverbMixSliderRow(
                        label = "Wet Mix",
                        valueText = "${(state.reverbWetMix * 100f).roundToInt()}%",
                        fraction = state.reverbWetMix.coerceIn(0f, 1f),
                        trackThicknessDp = state.sliderThicknessDp,
                        testTagName = "reverb_wet_slider",
                        onFractionChange = onReverbWetMixChange
                    )
                    ReverbMixSliderRow(
                        label = "Dry Mix",
                        valueText = "${(state.reverbDryMix * 100f).roundToInt()}%",
                        fraction = state.reverbDryMix.coerceIn(0f, 1f),
                        trackThicknessDp = state.sliderThicknessDp,
                        testTagName = "reverb_dry_slider",
                        onFractionChange = onReverbDryMixChange
                    )
                    ReverbMixSliderRow(
                        label = "Room Size",
                        valueText = "${(state.reverbRoomSize * 100f).roundToInt()}%",
                        fraction = ((state.reverbRoomSize - 0.05f) / 0.93f).coerceIn(0f, 1f),
                        trackThicknessDp = state.sliderThicknessDp,
                        testTagName = "reverb_room_slider",
                        onFractionChange = { frac ->
                            onReverbRoomSizeChange(0.05f + frac * 0.93f)
                        }
                    )
                }
            }
        }

        // Subtle Reset All action at bottom of studio deck
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .premiumClickable(pressScale = 0.95f, onClick = onResetAllEffects)
                .padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Reset All Effects",
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.80f)
            )
        }
    }
}

@Composable
private fun ReverbMixSliderRow(
    label: String,
    valueText: String,
    fraction: Float,
    trackThicknessDp: Float,
    testTagName: String,
    onFractionChange: (Float) -> Unit
) {
    val step = 0.05f
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.78f)
            )
            Text(
                text = valueText,
                style = TextStyle(
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = Color.White,
                    fontFeatureSettings = "tnum"
                )
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SharpIconButton(
                onClick = { onFractionChange((fraction - step).coerceIn(0f, 1f)) },
                contentDescriptionText = "Decrease $label",
                testTagName = "${testTagName}_minus_button",
                touchSize = 48.dp,
                visualCircleSize = 28.dp,
                visualCircleColor = Color.White.copy(alpha = 0.10f),
                repeatOnHold = true
            ) {
                SharpMinusIcon(color = Color.White, size = 12.dp)
            }

            UnipolarSleekSlider(
                fraction = fraction,
                onFractionChange = onFractionChange,
                trackHeightDp = trackThicknessDp.coerceAtMost(6f),
                contentDescriptionText = "$label Slider",
                testTagName = testTagName,
                modifier = Modifier.weight(1f)
            )

            SharpIconButton(
                onClick = { onFractionChange((fraction + step).coerceIn(0f, 1f)) },
                contentDescriptionText = "Increase $label",
                testTagName = "${testTagName}_plus_button",
                touchSize = 48.dp,
                visualCircleSize = 28.dp,
                visualCircleColor = Color.White.copy(alpha = 0.10f),
                repeatOnHold = true
            ) {
                SharpPlusIcon(color = Color.White, size = 12.dp)
            }
        }
    }
}

@Composable
private fun PlayerSeekbarSection(
    progressFlow: StateFlow<PlaybackProgress>,
    onSeekToMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    var previewSeekMs by remember { mutableStateOf<Long?>(null) }

    val displayedPositionMs = previewSeekMs ?: progress.positionMs
    val remainingMs = (progress.durationMs - displayedPositionMs).coerceAtLeast(0L)
    val seekProgress = if (progress.durationMs > 0L) {
        (displayedPositionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(modifier = modifier.fillMaxWidth()) {
        AudioSeekbar(
            progress = seekProgress,
            onSeekPreview = { frac ->
                previewSeekMs = (frac * progress.durationMs).toLong()
            },
            onSeekCommit = { frac ->
                val targetMs = (frac * progress.durationMs).toLong()
                previewSeekMs = null
                onSeekToMs(targetMs)
            },
            onSeekCancel = {
                previewSeekMs = null
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTimeMs(displayedPositionMs),
                style = TextStyle(
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    fontFeatureSettings = "tnum"
                )
            )
            Text(
                text = if (progress.durationMs > 0L) "-${formatTimeMs(remainingMs)}" else "00:00",
                style = TextStyle(
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

fun tempoToFraction(tempoPercent: Float): Float {
    return if (tempoPercent <= 100f) {
        ((tempoPercent - 25f) / 75f) * 0.5f
    } else {
        0.5f + ((tempoPercent - 100f) / 100f) * 0.5f
    }.coerceIn(0f, 1f)
}

fun fractionToTempo(fraction: Float): Float {
    val f = fraction.coerceIn(0f, 1f)
    return if (f <= 0.5f) {
        25f + (f / 0.5f) * 75f
    } else {
        100f + ((f - 0.5f) / 0.5f) * 100f
    }
}

fun pitchToFraction(pitchSemitones: Float): Float {
    return ((pitchSemitones + 12f) / 24f).coerceIn(0f, 1f)
}

fun fractionToPitch(fraction: Float): Float {
    return -12f + fraction.coerceIn(0f, 1f) * 24f
}

fun formatPitch(pitchSemitones: Float): String {
    val clean = if (abs(pitchSemitones) < 0.004f) 0f else pitchSemitones
    val prefix = if (clean > 0.004f) "+" else ""
    return prefix + String.format(Locale.US, "%.2f", clean)
}

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", m, s)
}

fun formatTimeSec(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}
