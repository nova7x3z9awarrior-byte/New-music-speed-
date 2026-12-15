package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.ReverbPreset
import com.example.data.PlaybackProgress
import com.example.data.RepeatModeState
import com.example.ui.MusicPlayerUiState
import com.example.ui.components.AudioSeekbar
import com.example.ui.components.CenterOriginSleekSlider
import com.example.ui.components.DiamondMoreIcon
import com.example.ui.components.QueueSortIcon
import com.example.ui.components.ResetCircleIcon
import com.example.ui.components.ReverbSquareSwitch
import com.example.ui.components.SharpChevronDownIcon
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
import com.example.ui.theme.BgBar
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerColor
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.MiniTrackBg
import com.example.ui.theme.PlusJakartaSansFont
import com.example.ui.theme.SurfaceHover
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
    val metaText = remember(state.tempoPercent, state.pitchSemitones, state.reverbEnabled, state.reverbPreset) {
        "${state.tempoPercent.roundToInt()}% • ${formatPitch(state.pitchSemitones)}" +
            if (state.reverbEnabled) " • ${state.reverbPreset.label}" else ""
    }

    var dragAxisDecided by remember { mutableStateOf<String?>(null) }
    var totalDx by remember { mutableFloatStateOf(0f) }
    var totalDy by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BgBar)
            .testTag("mini_player_dock")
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
            .clickable(onClick = onTapExpand)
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
                    albumArtUri = state.currentTrack?.albumArtUri,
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
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = (-0.2).sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = metaText,
                        style = TextStyle(
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = accent.primary,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            val miniPlayInteraction = remember { MutableInteractionSource() }
            val miniPlayPressed by miniPlayInteraction.collectIsPressedAsState()
            val miniPlayScale by animateFloatAsState(
                targetValue = if (miniPlayPressed) 0.92f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessHigh),
                label = "miniPlayScale"
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .testTag("mini_play_button")
                    .clickable(
                        interactionSource = miniPlayInteraction,
                        indication = null,
                        onClick = onTogglePlayPause
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            scaleX = miniPlayScale
                            scaleY = miniPlayScale
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.primary),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isPlaying) {
                        TransportPauseIcon(color = BgMain, size = 18.dp)
                    } else {
                        TransportPlayIcon(color = BgMain, size = 18.dp)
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
 * Flat, Zero-Card Full-Screen Player matching the Solid Dark HTML design 100%.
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
    onOpenSettingsSheet: () -> Unit,
    onToggleLinkTempoPitch: () -> Unit,
    onTempoFractionChange: (Float) -> Unit,
    onTempoStep: (Float) -> Unit,
    onTempoReset: () -> Unit,
    onPitchFractionChange: (Float) -> Unit,
    onPitchStep: (Int) -> Unit,
    onPitchReset: () -> Unit,
    onToggleReverb: () -> Unit,
    onSelectReverbPreset: (ReverbPreset) -> Unit,
    onResetReverb: () -> Unit,
    onResetAllEffects: () -> Unit,
    onThicknessSelected: (Float) -> Unit,
    onSeekToMs: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onCycleRepeat: () -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onRewindStep: () -> Unit,
    onForwardStep: () -> Unit,
    onToggleShuffle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    var topMenuExpanded by remember { mutableStateOf(false) }
    var reverbPopoverExpanded by remember { mutableStateOf(false) }
    var headerDragDy by remember { mutableFloatStateOf(0f) }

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
                    albumArtUri = state.currentTrack?.albumArtUri,
                    iconTint = accent.primary,
                    boxSize = 40.dp,
                    shape = CircleShape,
                    backgroundColor = SurfaceIcon,
                    iconSize = 19.dp,
                    modifier = Modifier
                        .testTag("player_quick_load_button")
                        .clickable(onClick = onLoadAudioClick)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentTrack?.title ?: "No track selected",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        letterSpacing = (-0.24).sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.currentTrack?.isImported == true) {
                        Text(
                            text = "Custom Audio Loaded",
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = accent.primary,
                            maxLines = 1
                        )
                    } else if (state.sleepTimerRemainingSec > 0) {
                        Text(
                            text = "Sleep ${formatTimeSec(state.sleepTimerRemainingSec)}",
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = accent.primary,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                SharpIconButton(
                    onClick = onOpenQueueSheet,
                    contentDescriptionText = "Playlist Queue",
                    testTagName = "header_queue_button",
                    touchSize = 48.dp,
                    visualCircleSize = 40.dp
                ) {
                    QueueSortIcon(color = TextSecondary, size = 17.dp)
                }

                Box {
                    SharpIconButton(
                        onClick = { topMenuExpanded = true },
                        contentDescriptionText = "Player Options",
                        testTagName = "player_menu_button",
                        touchSize = 48.dp,
                        visualCircleSize = 40.dp
                    ) {
                        DiamondMoreIcon(color = TextSecondary, size = 18.dp)
                    }

                    DropdownMenu(
                        expanded = topMenuExpanded,
                        onDismissRequest = { topMenuExpanded = false },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = SurfaceMenu,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Load MP3 / WAV",
                                    fontFamily = PlusJakartaSansFont,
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
                                        text = "Export with Effects",
                                        fontFamily = PlusJakartaSansFont,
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
                                    fontFamily = PlusJakartaSansFont,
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
                                    fontFamily = PlusJakartaSansFont,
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
                                    fontFamily = PlusJakartaSansFont,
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
                        HorizontalDivider(thickness = 1.dp, color = BorderSheet)
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = "BAR THICKNESS",
                                fontFamily = PlusJakartaSansFont,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextMuted
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(3f, 6f, 8f).forEach { thick ->
                                    val active = state.sliderThicknessDp == thick
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (active) accent.primary else SurfaceHover)
                                            .clickable {
                                                onThicknessSelected(thick)
                                                topMenuExpanded = false
                                            }
                                            .padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${thick.toInt()}px",
                                            fontFamily = PlusJakartaSansFont,
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) BgMain else TextLightGray
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = DividerColor)

        // Flat Controls Stack (Tempo, Pitch, Reverb — ZERO CARDS)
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
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        letterSpacing = (-0.34).sp,
                        color = TextPrimary,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )

                    Text(
                        text = "${state.tempoPercent.roundToInt()}%",
                        style = TextStyle(
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 24.sp,
                            letterSpacing = (-0.48).sp,
                            color = accent.primary,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(8.dp))
                            .testTag("tempo_value_button")
                            .clickable(onClick = onTempoReset)
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    )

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
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        letterSpacing = (-0.34).sp,
                        color = TextPrimary,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )

                    Text(
                        text = formatPitch(state.pitchSemitones),
                        style = TextStyle(
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 24.sp,
                            letterSpacing = (-0.48).sp,
                            color = accent.primary,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(8.dp))
                            .testTag("pitch_value_button")
                            .clickable(onClick = onPitchReset)
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    )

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
            }
            HorizontalDivider(thickness = 1.dp, color = DividerColor)

            // Reverb Control
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .testTag("reverb_preset_button")
                                .clickable { reverbPopoverExpanded = true }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Reverb",
                                fontFamily = PlusJakartaSansFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                letterSpacing = (-0.34).sp,
                                color = TextPrimary
                            )
                            if (state.reverbEnabled) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(accent.primary)
                                        .padding(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = state.reverbPreset.label,
                                        fontFamily = PlusJakartaSansFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = BgMain
                                    )
                                }
                            }
                            SharpChevronDownIcon(color = TextMuted, size = 14.dp)
                        }

                        DropdownMenu(
                            expanded = reverbPopoverExpanded,
                            onDismissRequest = { reverbPopoverExpanded = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = SurfaceMenu,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = "REVERB SPACE",
                                fontFamily = PlusJakartaSansFont,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextMuted,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                            ReverbPreset.entries.forEach { preset ->
                                val selected = preset == state.reverbPreset
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = preset.label,
                                                fontFamily = PlusJakartaSansFont,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                fontSize = 13.sp,
                                                color = if (selected) accent.primary else TextSecondary
                                            )
                                            if (selected) {
                                                Text(
                                                    text = "✓",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = accent.primary
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        reverbPopoverExpanded = false
                                        onSelectReverbPreset(preset)
                                    }
                                )
                            }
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
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 22.dp)
            ) {
                PlayerSeekbarSection(
                    progressFlow = progressFlow,
                    onSeekToMs = onSeekToMs
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Transport Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        SharpIconButton(
                            onClick = onCycleRepeat,
                            contentDescriptionText = "Repeat Mode",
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
                                    .offset(x = (-4).dp, y = 4.dp)
                                    .clip(CircleShape)
                                    .background(accent.primary)
                                    .padding(horizontal = 4.5.dp, vertical = 0.5.dp)
                            ) {
                                Text(
                                    text = "1",
                                    fontFamily = PlusJakartaSansFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = BgMain
                                )
                            }
                        }
                    }

                    SharpIconButton(
                        onClick = onPreviousTrack,
                        contentDescriptionText = "Previous Track",
                        testTagName = "prev_track_button",
                        touchSize = 48.dp
                    ) {
                        TransportPrevIcon(color = TextSecondary, size = 21.dp)
                    }

                    SharpIconButton(
                        onClick = onRewindStep,
                        contentDescriptionText = "Rewind ${state.seekStepSeconds} seconds",
                        testTagName = "rewind_button",
                        touchSize = 48.dp
                    ) {
                        TransportRewindIcon(color = TextSecondary, size = 21.dp)
                    }

                    val playBtnInteraction = remember { MutableInteractionSource() }
                    val playBtnPressed by playBtnInteraction.collectIsPressedAsState()
                    val playBtnScale by animateFloatAsState(
                        targetValue = if (playBtnPressed) 0.93f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessHigh),
                        label = "playerPlayBtnScale"
                    )
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .graphicsLayer {
                                scaleX = playBtnScale
                                scaleY = playBtnScale
                            }
                            .clip(RoundedCornerShape(16.dp))
                            .background(accent.primary)
                            .testTag("play_pause_button")
                            .clickable(
                                interactionSource = playBtnInteraction,
                                indication = null,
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

                    SharpIconButton(
                        onClick = onForwardStep,
                        contentDescriptionText = "Forward ${state.seekStepSeconds} seconds",
                        testTagName = "forward_button",
                        touchSize = 48.dp
                    ) {
                        TransportForwardIcon(color = TextSecondary, size = 21.dp)
                    }

                    SharpIconButton(
                        onClick = onNextTrack,
                        contentDescriptionText = "Next Track",
                        testTagName = "next_track_button",
                        touchSize = 48.dp
                    ) {
                        TransportNextIcon(color = TextSecondary, size = 21.dp)
                    }

                    SharpIconButton(
                        onClick = onToggleShuffle,
                        contentDescriptionText = "Shuffle",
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

                Spacer(modifier = Modifier.height(14.dp))

                // Centered Playing Next Pill (#1B1E24 + orange dot)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SurfaceIcon)
                            .testTag("playing_next_button")
                            .clickable(onClick = onOpenQueueSheet)
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(accent.primary)
                        )
                        Text(
                            text = "Next: ${state.nextTrack?.title ?: "None"}",
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = TextPrimary,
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
private fun PlayerSeekbarSection(
    progressFlow: StateFlow<PlaybackProgress>,
    onSeekToMs: (Long) -> Unit
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    var previewSeekMs by remember { mutableStateOf<Long?>(null) }

    val displayedPositionMs = previewSeekMs ?: progress.positionMs
    val seekProgress = if (progress.durationMs > 0L) {
        (displayedPositionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = formatTimeMs(displayedPositionMs),
            style = TextStyle(
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = TextLightGray,
                fontFeatureSettings = "tnum"
            ),
            textAlign = TextAlign.Start,
            modifier = Modifier.width(44.dp)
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
            modifier = Modifier.weight(1f)
        )

        Text(
            text = formatTimeMs(progress.durationMs),
            style = TextStyle(
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = TextLightGray,
                fontFeatureSettings = "tnum"
            ),
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp)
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
