package com.example.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.music.audio.EqPreset
import com.example.music.audio.EqualizerSettings
import com.example.music.ui.MusicPlayerUiState
import com.example.music.ui.components.AppVectors
import com.example.music.ui.components.CenterOriginSleekSlider
import com.example.music.ui.components.DiamondMoreIcon
import com.example.music.ui.components.ResetCircleIcon
import com.example.music.ui.components.SharpIconButton
import com.example.music.ui.components.TrackArtworkBox
import com.example.music.ui.components.UnipolarSleekSlider
import com.example.music.ui.components.premiumClickable
import com.example.music.ui.theme.BorderSheet
import com.example.music.ui.theme.DividerSubtle
import com.example.music.ui.theme.InterFont
import com.example.music.ui.theme.LocalAppAccent
import com.example.music.ui.theme.OutfitFont
import com.example.music.ui.theme.SurfaceArtInactive
import com.example.music.ui.theme.SurfaceHover
import com.example.music.ui.theme.SurfaceMenu
import com.example.music.ui.theme.TextLightGray
import com.example.music.ui.theme.TextMuted
import com.example.music.ui.theme.TextPrimary
import com.example.music.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun EqualizerBottomSheet(
    settings: EqualizerSettings,
    trackThicknessDp: Float,
    onUpdateSettings: (EqualizerSettings) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    val bands = settings.normalizedBands()
    val bandLabels = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

    BottomSheetContainer(onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Equalizer",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    letterSpacing = (-0.4).sp,
                    color = TextPrimary
                )
                Text(
                    text = if (settings.enabled) "5-Band Parametric · Active" else "Bypassed",
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = if (settings.enabled) accent.primary else TextMuted
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (settings.enabled) accent.primary else SurfaceHover)
                        .testTag("eq_toggle_button")
                        .premiumClickable(pressScale = 0.94f) {
                            onUpdateSettings(settings.copy(enabled = !settings.enabled))
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (settings.enabled) "ON" else "OFF",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (settings.enabled) accent.onPrimary else TextSecondary
                    )
                }
                SharpIconButton(
                    onClick = onReset,
                    contentDescriptionText = "Reset Equalizer",
                    testTagName = "eq_reset_button",
                    touchSize = 48.dp,
                    visualCircleSize = 34.dp,
                    visualCircleColor = SurfaceHover
                ) {
                    ResetCircleIcon(color = TextLightGray, size = 15.dp)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EqPreset.entries.forEach { preset ->
                val matches = bands.zip(preset.bandGainsDb).all { (a, b) -> abs(a - b) < 0.25f } &&
                    abs(settings.bassBoostDb - preset.bassBoostDb) < 0.25f
                val activePreset = matches && settings.enabled
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (activePreset) accent.primary else SurfaceHover)
                        .testTag("eq_preset_${preset.name.lowercase()}")
                        .premiumClickable(pressScale = 0.94f) { onSelectPreset(preset) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = preset.label,
                        fontFamily = InterFont,
                        fontWeight = if (activePreset) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = if (activePreset) accent.onPrimary else TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 0.5.dp, color = BorderSheet)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 330.dp)
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            bandLabels.forEachIndexed { idx, freqLabel ->
                val gainDb = bands[idx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = freqLabel,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = TextSecondary,
                        modifier = Modifier.width(56.dp)
                    )
                    CenterOriginSleekSlider(
                        fraction = ((gainDb + 12f) / 24f).coerceIn(0f, 1f),
                        onFractionChange = { frac ->
                            val newGain = (((-12f + frac * 24f) * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                            val updated = bands.toMutableList()
                            updated[idx] = newGain
                            onUpdateSettings(settings.copy(enabled = true, bandGainsDb = updated))
                        },
                        trackHeightDp = trackThicknessDp.coerceAtMost(5f),
                        contentDescriptionText = "$freqLabel Band",
                        testTagName = "eq_band_$idx",
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatDb(gainDb),
                        style = TextStyle(
                            fontFamily = OutfitFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (abs(gainDb) >= 0.25f) accent.primary else TextMuted,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier.width(56.dp),
                        textAlign = TextAlign.End
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bass+",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = TextSecondary,
                    modifier = Modifier.width(56.dp)
                )
                UnipolarSleekSlider(
                    fraction = (settings.bassBoostDb / 9f).coerceIn(0f, 1f),
                    onFractionChange = { frac ->
                        val next = ((frac * 9f * 2f).roundToInt() / 2f).coerceIn(0f, 9f)
                        onUpdateSettings(settings.copy(enabled = true, bassBoostDb = next))
                    },
                    trackHeightDp = trackThicknessDp.coerceAtMost(5f),
                    contentDescriptionText = "Bass Boost Slider",
                    testTagName = "eq_bass_boost_slider",
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "+${String.format(Locale.US, "%.1f", settings.bassBoostDb)}dB",
                    style = TextStyle(
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = if (settings.bassBoostDb >= 0.25f) accent.primary else TextMuted,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.width(56.dp),
                    textAlign = TextAlign.End
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Preamp",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                    color = TextSecondary,
                    modifier = Modifier.width(56.dp)
                )
                CenterOriginSleekSlider(
                    fraction = ((settings.preampDb + 12f) / 18f).coerceIn(0f, 1f),
                    onFractionChange = { frac ->
                        val next = (((-12f + frac * 18f) * 2f).roundToInt() / 2f).coerceIn(-12f, 6f)
                        onUpdateSettings(settings.copy(enabled = true, preampDb = next))
                    },
                    trackHeightDp = trackThicknessDp.coerceAtMost(5f),
                    contentDescriptionText = "Preamp Gain Slider",
                    testTagName = "eq_preamp_slider",
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatDb(settings.preampDb),
                    style = TextStyle(
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = if (abs(settings.preampDb) >= 0.25f) accent.primary else TextMuted,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.width(56.dp),
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

private fun formatDb(db: Float): String {
    val clean = if (abs(db) < 0.05f) 0f else db
    val prefix = if (clean > 0.05f) "+" else ""
    return prefix + String.format(Locale.US, "%.1fdB", clean)
}

@Composable
fun QueueBottomSheet(
    state: MusicPlayerUiState,
    onSelectQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onMoveShuffleItem: (Int, Int) -> Unit = { _, _ -> },
    onRemoveQueueIndex: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSaveAsPlaylist: () -> Unit = {},
    onLoadAudioClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    val useShuffleDisplay = state.shuffleEnabled && state.shuffleOrderIndices.size == state.queue.size
    val displayQueue = remember(state.queue, state.shuffleEnabled, state.shuffleOrderIndices) {
        val rawEntries = if (useShuffleDisplay) {
            state.shuffleOrderIndices.mapNotNull { origIdx ->
                state.queue.getOrNull(origIdx)?.let { track -> origIdx to track }
            }
        } else {
            state.queue.mapIndexed { origIdx, track -> origIdx to track }
        }
        val counts = HashMap<String, Int>(rawEntries.size)
        rawEntries.map { (origIdx, track) ->
            val occ = (counts[track.id] ?: 0) + 1
            counts[track.id] = occ
            Triple("${track.id}#$occ", origIdx, track)
        }
    }
    BottomSheetContainer(onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Playing Next",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    letterSpacing = (-0.4).sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.queue.isNotEmpty()) {
                    Text(
                        text = if (useShuffleDisplay) "${state.queue.size} songs · Shuffled" else "${state.queue.size} songs",
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = if (useShuffleDisplay) accent.primary else TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(accent.primary)
                    .premiumClickable(pressScale = 0.94f, onClick = onLoadAudioClick)
                    .padding(horizontal = 15.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+ Add",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = accent.onPrimary,
                    maxLines = 1
                )
            }
        }
        if (state.queue.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceHover)
                        .testTag("save_queue_playlist_button")
                        .premiumClickable(pressScale = 0.95f, onClick = onSaveAsPlaylist)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = AppVectors.PlaylistAdd,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Save as Playlist",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("clear_queue_button")
                        .premiumClickable(pressScale = 0.94f, onClick = onClearQueue)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = accent.primary,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 0.5.dp, color = BorderSheet)
        if (state.queue.isEmpty()) {
            Text(
                text = "Your queue is empty. Tap + Add or choose a song from Library.",
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                color = TextMuted,
                modifier = Modifier.padding(vertical = 24.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 460.dp)
            ) {
                itemsIndexed(displayQueue, key = { _, triple -> triple.first }) { displayIdx, (_, origIdx, track) ->
                    val active = origIdx == state.currentQueueIndex
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) accent.tint else Color.Transparent)
                                .premiumClickable(pressScale = 0.985f) {
                                    onSelectQueueIndex(origIdx)
                                    onDismiss()
                                }
                                .padding(start = 6.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtworkBox(
                                trackUri = track.uri,
                                iconTint = accent.primary,
                                boxSize = 44.dp,
                                shape = RoundedCornerShape(8.dp),
                                backgroundColor = SurfaceArtInactive,
                                iconSize = 18.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    fontFamily = InterFont,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 14.5.sp,
                                    color = if (active) accent.primary else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${track.artist} · ${formatTimeMs(track.durationMs)}",
                                    style = TextStyle(
                                        fontFamily = InterFont,
                                        fontSize = 12.sp,
                                        color = if (active) accent.primary.copy(alpha = 0.8f) else TextMuted,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            var rowMenuExpanded by remember { mutableStateOf(false) }
                            Box {
                                SharpIconButton(
                                    onClick = { rowMenuExpanded = true },
                                    contentDescriptionText = "Options for ${track.title}",
                                    testTagName = "queue_more_$displayIdx",
                                    touchSize = 48.dp
                                ) {
                                    DiamondMoreIcon(
                                        color = if (active) accent.primary else TextMuted,
                                        size = 18.dp
                                    )
                                }
                                DropdownMenu(
                                    expanded = rowMenuExpanded,
                                    onDismissRequest = { rowMenuExpanded = false },
                                    shape = RoundedCornerShape(14.dp),
                                    containerColor = SurfaceMenu,
                                    border = null,
                                    tonalElevation = 0.dp,
                                    shadowElevation = 6.dp
                                ) {
                                    if (displayIdx > 0) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Move Up",
                                                    fontFamily = InterFont,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = TextPrimary
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = AppVectors.KeyboardArrowUp,
                                                    contentDescription = null,
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            modifier = Modifier.testTag("queue_up_$displayIdx"),
                                            onClick = {
                                                rowMenuExpanded = false
                                                if (useShuffleDisplay) {
                                                    onMoveShuffleItem(displayIdx, displayIdx - 1)
                                                } else {
                                                    onMoveQueueItem(origIdx, origIdx - 1)
                                                }
                                            }
                                        )
                                    }
                                    if (displayIdx < displayQueue.lastIndex) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Move Down",
                                                    fontFamily = InterFont,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = TextPrimary
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = AppVectors.KeyboardArrowDown,
                                                    contentDescription = null,
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            modifier = Modifier.testTag("queue_down_$displayIdx"),
                                            onClick = {
                                                rowMenuExpanded = false
                                                if (useShuffleDisplay) {
                                                    onMoveShuffleItem(displayIdx, displayIdx + 1)
                                                } else {
                                                    onMoveQueueItem(origIdx, origIdx + 1)
                                                }
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Remove from Queue",
                                                fontFamily = InterFont,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = accent.primary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = AppVectors.Close,
                                                contentDescription = null,
                                                tint = accent.primary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        },
                                        modifier = Modifier.testTag("queue_remove_$displayIdx"),
                                        onClick = {
                                            rowMenuExpanded = false
                                            onRemoveQueueIndex(origIdx)
                                        }
                                    )
                                }
                            }
                        }
                        if (displayIdx < displayQueue.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = DividerSubtle,
                                modifier = Modifier.padding(start = 62.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
