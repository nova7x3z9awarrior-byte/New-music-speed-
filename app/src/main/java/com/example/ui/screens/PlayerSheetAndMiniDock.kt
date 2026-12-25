package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import com.example.ui.components.premiumClickable
import com.example.ui.theme.BgBar
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerColor
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.MiniTrackBg
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceMenu
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextSubtle
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Persistent Mini-Player Dock matching Solid Dark UI with drag-up-to-expand and horizontal swipe to skip track.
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
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val title = state.currentTrack?.title ?: "No track selected"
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
                append("${state.tempoPercent.roundToInt()}% • ${formatPitch(state.pitchSemitones)}")
                if (state.reverbEnabled) append(" • ${state.reverbPreset.label}")
                if (state.equalizer.enabled) append(" • EQ")
            }
        } else {
            state.currentTrack?.artist?.takeIf { it.isNotBlank() } ?: "Tap to browse"
        }
    }

    var dragAxisDecided by remember { mutableStateOf<String?>(null) }
    var totalDx by remember { mutableFloatStateOf(0f) }
    var totalDy by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BgBar)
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
                            if (abs(totalDy) > 10f && abs(totalDy) >= abs(totalDx)) {
                                dragAxisDecided = "vertical"
                            } else if (abs(totalDx) > 14f && abs(totalDx) > abs(totalDy)) {
                                dragAxisDecided = "horizontal"
                            }
                        }
                        if (dragAxisDecided == "vertical") {
                            change.consume()
                            if (totalDy < 0f) {
                                onDragUpDelta(-totalDy)
                            }
                        } else if (dragAxisDecided == "horizontal") {
                            change.consume()
                        }
                    },
                    onDragEnd = {
                        when (dragAxisDecided) {
                            "vertical" -> onDragUpEnd(-totalDy > 90f)
                            "horizontal" -> {
                                if (totalDx < -70f) onSwipeNext()
                                else if (totalDx > 70f) onSwipePrev()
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
    ) {
        HorizontalDivider(thickness = 1.dp, color = DividerColor)
        MiniProgressStrip(progressFlow = progressFlow)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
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
                    shape = CircleShape,
                    backgroundColor = SurfaceIcon,
                    iconSize = 18.dp
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        letterSpacing = (-0.15).sp,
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
                            color = if (effectsActive) accent.primary else TextMuted,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_play_button")
                        .semantics {
                            contentDescription = if (state.isPlaying) "Pause" else "Play"
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .premiumClickable(
                            pressScale = 0.90f,
                            role = Role.Button,
                            onClick = onTogglePlayPause
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(accent.hover, accent.primary)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isPlaying) {
                            TransportPauseIcon(color = BgMain, size = 18.dp)
                        } else {
                            TransportPlayIcon(color = BgMain, size = 18.dp)
                        }
                    }
                }
                if (state.queue.size > 1) {
                    SharpIconButton(
                        onClick = onSwipeNext,
                        contentDescriptionText = "Next Track",
                        testTagName = "mini_next_button",
                        touchSize = 48.dp,
                        visualCircleSize = 36.dp
                    ) {
                        TransportNextIcon(color = TextSecondary, size = 18.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniProgressStrip(progressFlow: StateFlow<PlaybackProgress>) {
    val accent = LocalAppAccent.current
    val progress by progressFlow.collectAsStateWithLifecycle()
    val frac = if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0.01f, 1f)
    } else 0.01f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(MiniTrackBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(frac)
                .height(3.dp)
                .background(accent.primary)
        )
    }
}

/**
 * Flat, Zero-Card Full-Screen Player matching the Solid Dark HTML design 100%,
 * with expandable Reverb drawer (Wet/Dry Mix, Room Size, Reverb Space & Quick DSP Presets)
 * and Equalizer + Sleep Timer integrated into the Player 3-dot menu.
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
    var topMenuExpanded by remember { mutableStateOf(false) }
    var reverbDrawerExpanded by remember { mutableStateOf(false) }
    var headerDragDy by remember { mutableFloatStateOf(0f) }

    val arrowRotation by animateFloatAsState(
        targetValue = if (reverbDrawerExpanded) 90f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "reverbArrowRotation"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .statusBarsPadding()
    ) {
        // Top Header with Drag-Down-to-Collapse gesture
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player_header_drag_area")
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { headerDragDy = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            headerDragDy += dragAmount
                            if (headerDragDy > 0f) {
                                onHeaderDragDownDelta(headerDragDy)
                            }
                        },
                        onDragEnd = {
                            onHeaderDragDownEnd(headerDragDy > 140f)
                            headerDragDy = 0f
                        },
                        onDragCancel = {
                            onHeaderDragDownEnd(false)
                            headerDragDy = 0f
                        }
                    )
                }
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SharpIconButton(
                    onClick = onCollapseClick,
                    contentDescriptionText = "Back to Library",
                    testTagName = "collapse_player_button",
                    touchSize = 48.dp,
                    visualCircleSize = 40.dp
                ) {
                    SharpChevronDownIcon(color = TextSecondary, size = 18.dp)
                }

                Spacer(modifier = Modifier.width(6.dp))

                TrackArtworkBox(
                    trackUri = state.currentTrack?.uri,
                    iconTint = accent.primary,
                    boxSize = 40.dp,
                    shape = CircleShape,
                    backgroundColor = SurfaceIcon,
                    iconSize = 19.dp
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentTrack?.title ?: "No track selected",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        letterSpacing = (-0.15).sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val isSleepEndOfTrack = state.sleepTimerSelectedMinutes == DspEngineController.SLEEP_TIMER_END_OF_TRACK
                    val artistName = state.currentTrack?.artist?.takeIf { it.isNotBlank() }
                    val artistPrefix = if (artistName != null) "$artistName • " else ""
                    val (subtitleText, subtitleAccent) = when {
                        isSleepEndOfTrack ->
                            "Sleep timer • End of track" to true
                        state.sleepTimerRemainingSec > 0 ->
                            "Sleep timer • ${formatTimeSec(state.sleepTimerRemainingSec)}" to true
                        state.equalizer.enabled ->
                            "${artistPrefix}Equalizer Active" to true
                        state.currentTrack?.isImported == true ->
                            "${artistPrefix}Custom Audio" to true
                        artistName != null ->
                            artistName to false
                        else -> null to false
                    }
                    if (subtitleText != null) {
                        Text(
                            text = subtitleText,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = if (subtitleAccent) accent.primary else TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box {
                SharpIconButton(
                    onClick = { topMenuExpanded = true },
                    contentDescriptionText = "Player Options",
                    testTagName = "player_menu_button",
                    touchSize = 48.dp,
                    visualCircleSize = 40.dp
                ) {
                    DiamondMoreIcon(color = TextSecondary, size = 20.dp)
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Equalizer",
                                        fontFamily = InterFont,
                                        fontSize = 13.sp,
                                        fontWeight = if (state.equalizer.enabled) FontWeight.Bold else FontWeight.Medium,
                                        color = if (state.equalizer.enabled) accent.primary else TextPrimary
                                    )
                                    if (state.equalizer.enabled) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = "ON",
                                            fontFamily = OutfitFont,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accent.primary
                                        )
                                    }
                                }
                            },
                            onClick = {
                                topMenuExpanded = false
                                onOpenEqualizerSheet()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                val isSleepEndOfTrack = state.sleepTimerSelectedMinutes == DspEngineController.SLEEP_TIMER_END_OF_TRACK
                                val sleepActive = isSleepEndOfTrack || state.sleepTimerRemainingSec > 0
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Sleep Timer",
                                        fontFamily = InterFont,
                                        fontSize = 13.sp,
                                        fontWeight = if (sleepActive) FontWeight.Bold else FontWeight.Medium,
                                        color = if (sleepActive) accent.primary else TextPrimary
                                    )
                                    if (sleepActive) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = if (isSleepEndOfTrack) "End of track" else formatTimeSec(state.sleepTimerRemainingSec),
                                            style = TextStyle(
                                                fontFamily = OutfitFont,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = accent.primary,
                                                fontFeatureSettings = "tnum"
                                            )
                                        )
                                    }
                                }
                            },
                            onClick = {
                                topMenuExpanded = false
                                onOpenSleepTimerDialog()
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = BorderSheet)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Load MP3 / WAV",
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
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
                                        fontSize = 13.sp,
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
                                        fontSize = 13.sp,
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
                                        fontSize = 13.sp,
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
                                        fontSize = 13.sp,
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
                                        fontSize = 13.sp,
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
                                    fontSize = 13.sp,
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
                                    text = "Reset All",
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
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
                                    fontSize = 13.sp,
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
        HorizontalDivider(thickness = 1.dp, color = DividerColor)

        // Flat Controls Stack (Tempo, Pitch, Expandable Reverb — ZERO CARDS, NO EQ on main player)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            // Tempo Control
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp)
                ) {
                    Text(
                        text = "Tempo",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.5.sp,
                        letterSpacing = (-0.2).sp,
                        color = TextPrimary,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .testTag("tempo_value_button")
                            .semantics {
                                role = Role.Button
                                contentDescription = "Edit tempo percentage"
                            }
                            .premiumClickable(pressScale = 0.93f, onClick = onOpenTempoInput)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${state.tempoPercent.roundToInt()}%",
                            style = TextStyle(
                                fontFamily = OutfitFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.5.sp,
                                letterSpacing = (-0.25).sp,
                                color = accent.primary,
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
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        ResetCircleIcon(color = TextLightGray, size = 15.dp)
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SharpIconButton(
                        onClick = { onTempoStep(-1f) },
                        contentDescriptionText = "Decrease Tempo",
                        testTagName = "tempo_minus_button",
                        touchSize = 48.dp,
                        visualCircleSize = 32.dp,
                        repeatOnHold = true
                    ) {
                        SharpMinusIcon(color = TextSecondary, size = 14.dp)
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
                        visualCircleSize = 32.dp,
                        repeatOnHold = true
                    ) {
                        SharpPlusIcon(color = TextSecondary, size = 14.dp)
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = DividerColor)

            // Pitch Control
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp)
                ) {
                    Text(
                        text = "Pitch",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.5.sp,
                        letterSpacing = (-0.2).sp,
                        color = TextPrimary,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .testTag("pitch_value_button")
                            .semantics {
                                role = Role.Button
                                contentDescription = "Edit pitch semitones"
                            }
                            .premiumClickable(pressScale = 0.93f, onClick = onOpenPitchInput)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = formatPitch(state.pitchSemitones),
                            style = TextStyle(
                                fontFamily = OutfitFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.5.sp,
                                letterSpacing = (-0.25).sp,
                                color = accent.primary,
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
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        ResetCircleIcon(color = TextLightGray, size = 15.dp)
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SharpIconButton(
                        onClick = { onPitchStep(-1) },
                        contentDescriptionText = "Decrease Pitch",
                        testTagName = "pitch_minus_button",
                        touchSize = 48.dp,
                        visualCircleSize = 32.dp,
                        repeatOnHold = true
                    ) {
                        SharpMinusIcon(color = TextSecondary, size = 14.dp)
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
                        visualCircleSize = 32.dp,
                        repeatOnHold = true
                    ) {
                        SharpPlusIcon(color = TextSecondary, size = 14.dp)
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
                            .padding(horizontal = 20.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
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
                            color = TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Settings",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent.primary
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = DividerColor)

            // Reverb Control with Expandable Arrow Drawer (Wet/Dry Mix, Room Size, Presets)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .testTag("reverb_expand_button")
                            .premiumClickable(pressScale = 0.96f) {
                                reverbDrawerExpanded = !reverbDrawerExpanded
                            }
                            .padding(top = 8.dp, bottom = 8.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Reverb",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.5.sp,
                            letterSpacing = (-0.2).sp,
                            color = TextPrimary
                        )
                        if (state.reverbEnabled) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(accent.primary)
                                    .padding(horizontal = 9.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = state.reverbPreset.label,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = BgMain
                                )
                            }
                        }
                        Box(
                            modifier = Modifier.graphicsLayer { rotationZ = arrowRotation },
                            contentAlignment = Alignment.Center
                        ) {
                            SharpChevronRightIcon(
                                color = if (reverbDrawerExpanded) accent.primary else TextMuted,
                                size = 16.dp
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                            visualCircleSize = 32.dp
                        ) {
                            ResetCircleIcon(color = TextLightGray, size = 15.dp)
                        }
                    }
                }

                AnimatedVisibility(
                    visible = reverbDrawerExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(thickness = 1.dp, color = DividerSubtle)

                        // Quick Effect Presets Strip
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "QUICK EFFECT PRESETS",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.7.sp,
                                color = TextMuted
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                QuickEffectPreset.entries.forEach { preset ->
                                    val selected = preset == state.activeQuickPreset
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(CircleShape)
                                            .background(if (selected) accent.primary else SurfaceIcon)
                                            .testTag("quick_preset_${preset.name.lowercase()}")
                                            .premiumClickable(
                                                pressScale = 0.94f
                                            ) { onApplyQuickPreset(preset) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = preset.label,
                                            fontFamily = InterFont,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 11.5.sp,
                                            color = if (selected) BgMain else TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Reverb Space Presets
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "REVERB SPACE",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.7.sp,
                                color = TextMuted
                            )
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
                                            .background(if (selected) accent.primary else SurfaceIcon)
                                            .testTag("reverb_space_${preset.name.lowercase()}")
                                            .premiumClickable(
                                                pressScale = 0.94f
                                            ) { onSelectReverbPreset(preset) }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = preset.label,
                                            fontFamily = InterFont,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 11.5.sp,
                                            color = if (selected) BgMain else TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Wet / Dry Mix & Room Size Sliders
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
            HorizontalDivider(thickness = 1.dp, color = DividerColor)
        }

        // Bottom Playback & Transport Footer (Solid Dark #0C0E11)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgBar)
        ) {
            HorizontalDivider(thickness = 1.dp, color = DividerColor)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 14.dp, bottom = 22.dp)
            ) {
                PlayerSeekbarSection(
                    progressFlow = progressFlow,
                    onSeekToMs = onSeekToMs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Original Solid Dark Bottom Transport Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            val repeatDesc = when (state.repeatMode) {
                                RepeatModeState.OFF -> "Repeat: Off"
                                RepeatModeState.ALL -> "Repeat: All"
                                RepeatModeState.ONE -> "Repeat: One"
                            }
                            SharpIconButton(
                                onClick = onCycleRepeat,
                                contentDescriptionText = repeatDesc,
                                testTagName = "repeat_button",
                                touchSize = 48.dp
                            ) {
                                TransportRepeatIcon(
                                    color = if (state.repeatMode != RepeatModeState.OFF) accent.primary else TextLightGray,
                                    size = 20.dp
                                )
                            }
                            if (state.repeatMode == RepeatModeState.ONE) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = (-3).dp, y = 4.dp)
                                        .clip(CircleShape)
                                        .background(accent.primary)
                                        .padding(horizontal = 4.dp, vertical = 0.5.dp)
                                ) {
                                    Text(
                                        text = "1",
                                        fontFamily = OutfitFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        color = BgMain
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        SharpIconButton(
                            onClick = onPreviousTrack,
                            contentDescriptionText = "Previous Track",
                            testTagName = "prev_track_button",
                            touchSize = 48.dp
                        ) {
                            TransportPrevIcon(color = TextPrimary, size = 21.dp)
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        SharpIconButton(
                            onClick = onRewindStep,
                            contentDescriptionText = "Rewind ${state.seekStepSeconds} seconds",
                            testTagName = "rewind_button",
                            touchSize = 48.dp
                        ) {
                            TransportRewindIcon(color = TextPrimary, size = 24.dp)
                        }
                    }

                    // Solid 60dp Rounded-Square Play / Pause Button
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(60.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(accent.primary)
                            .testTag("play_pause_button")
                            .semantics {
                                contentDescription = if (state.isPlaying) "Pause" else "Play"
                            }
                            .premiumClickable(
                                pressScale = 0.93f,
                                role = Role.Button,
                                onClick = onTogglePlayPause
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isPlaying) {
                            TransportPauseIcon(color = BgMain, size = 28.dp)
                        } else {
                            TransportPlayIcon(color = BgMain, size = 28.dp)
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        SharpIconButton(
                            onClick = onForwardStep,
                            contentDescriptionText = "Forward ${state.seekStepSeconds} seconds",
                            testTagName = "forward_button",
                            touchSize = 48.dp
                        ) {
                            TransportForwardIcon(color = TextPrimary, size = 24.dp)
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        SharpIconButton(
                            onClick = onNextTrack,
                            contentDescriptionText = "Next Track",
                            testTagName = "next_track_button",
                            touchSize = 48.dp
                        ) {
                            TransportNextIcon(color = TextPrimary, size = 21.dp)
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        SharpIconButton(
                            onClick = onToggleShuffle,
                            contentDescriptionText = if (state.shuffleEnabled) "Shuffle: On" else "Shuffle: Off",
                            testTagName = "shuffle_button",
                            touchSize = 48.dp
                        ) {
                            if (state.shuffleEnabled) {
                                TransportShuffleIcon(color = accent.primary, size = 20.dp)
                            } else {
                                TransportShuffleOffIcon(color = TextLightGray, size = 20.dp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Flat Playing Next Link (No Card, No Border)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(SurfaceIcon)
                            .testTag("playing_next_button")
                            .premiumClickable(pressScale = 0.96f, onClick = onOpenQueueSheet)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppVectors.QueueMusic,
                            contentDescription = null,
                            tint = accent.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        val nextTitle = state.nextTrack?.title ?: if (state.queue.isNotEmpty() && state.repeatMode == RepeatModeState.OFF) {
                            "End of queue"
                        } else {
                            "None"
                        }
                        Text(
                            text = "Next: $nextTitle",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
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
    val accent = LocalAppAccent.current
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
                fontSize = 12.sp,
                color = TextSecondary
            )
            Text(
                text = valueText,
                style = TextStyle(
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = accent.primary,
                    fontFeatureSettings = "tnum"
                )
            )
        }
        UnipolarSleekSlider(
            fraction = fraction,
            onFractionChange = onFractionChange,
            trackHeightDp = trackThicknessDp.coerceAtMost(6f),
            contentDescriptionText = "$label Slider",
            testTagName = testTagName,
            modifier = Modifier.fillMaxWidth()
        )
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
    val seekProgress = if (progress.durationMs > 0L) {
        (displayedPositionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = formatTimeMs(displayedPositionMs),
            style = TextStyle(
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.5.sp,
                color = TextLightGray,
                fontFeatureSettings = "tnum"
            ),
            textAlign = TextAlign.Start,
            modifier = Modifier.width(42.dp)
        )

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
            modifier = Modifier.weight(1f)
        )

        Text(
            text = formatTimeMs(progress.durationMs),
            style = TextStyle(
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.5.sp,
                color = TextLightGray,
                fontFeatureSettings = "tnum"
            ),
            textAlign = TextAlign.End,
            modifier = Modifier.width(42.dp)
        )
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
