package com.example.ui.screens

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.EqPreset
import com.example.audio.EqualizerSettings
import com.example.ui.MusicPlayerUiState
import com.example.ui.components.AppVectors
import com.example.ui.components.CenterOriginSleekSlider
import com.example.ui.components.DiamondMoreIcon
import com.example.ui.components.ResetCircleIcon
import com.example.ui.components.SharpIconButton
import com.example.ui.components.TrackArtworkBox
import com.example.ui.components.UnipolarSleekSlider
import com.example.ui.components.premiumClickable
import com.example.ui.theme.ActiveSubtextOnAccent
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceArtInactive
import com.example.ui.theme.SurfaceDrawerItem
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceMenu
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextSubtle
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
                    text = "5-Band Equalizer",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
                Text(
                    text = if (settings.enabled) "Active • Studio Parametric Biquad" else "Bypassed (Tap ON to activate)",
                    fontFamily = InterFont,
                    fontSize = 11.5.sp,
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
                        .background(if (settings.enabled) accent.primary else SurfaceIcon)
                        .testTag("eq_toggle_button")
                        .premiumClickable(pressScale = 0.94f) {
                            onUpdateSettings(settings.copy(enabled = !settings.enabled))
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (settings.enabled) "ON" else "OFF",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (settings.enabled) BgMain else TextSecondary
                    )
                }
                SharpIconButton(
                    onClick = onReset,
                    contentDescriptionText = "Reset Equalizer",
                    testTagName = "eq_reset_button",
                    touchSize = 48.dp,
                    visualCircleSize = 32.dp
                ) {
                    ResetCircleIcon(color = TextLightGray, size = 15.dp)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            EqPreset.entries.forEach { preset ->
                val matches = bands.zip(preset.bandGainsDb).all { (a, b) -> abs(a - b) < 0.25f } &&
                    abs(settings.bassBoostDb - preset.bassBoostDb) < 0.25f
                val activePreset = matches && settings.enabled
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (activePreset) accent.primary else SurfaceIcon)
                        .testTag("eq_preset_${preset.name.lowercase()}")
                        .premiumClickable(pressScale = 0.94f) { onSelectPreset(preset) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = preset.label,
                        fontFamily = InterFont,
                        fontWeight = if (activePreset) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (activePreset) BgMain else TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 1.dp, color = BorderSheet)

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
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.width(54.dp)
                    )
                    CenterOriginSleekSlider(
                        fraction = ((gainDb + 12f) / 24f).coerceIn(0f, 1f),
                        onFractionChange = { frac ->
                            val newGain = (((-12f + frac * 24f) * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                            val updated = bands.toMutableList()
                            updated[idx] = newGain
                            onUpdateSettings(settings.copy(enabled = true, bandGainsDb = updated))
                        },
                        trackHeightDp = trackThicknessDp.coerceAtMost(6f),
                        contentDescriptionText = "$freqLabel Band",
                        testTagName = "eq_band_$idx",
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatDb(gainDb),
                        style = TextStyle(
                            fontFamily = OutfitFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (abs(gainDb) >= 0.25f) accent.primary else TextMuted,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier.width(56.dp),
                        textAlign = TextAlign.End
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bass+",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    modifier = Modifier.width(54.dp)
                )
                UnipolarSleekSlider(
                    fraction = (settings.bassBoostDb / 9f).coerceIn(0f, 1f),
                    onFractionChange = { frac ->
                        val next = ((frac * 9f * 2f).roundToInt() / 2f).coerceIn(0f, 9f)
                        onUpdateSettings(settings.copy(enabled = true, bassBoostDb = next))
                    },
                    trackHeightDp = trackThicknessDp.coerceAtMost(6f),
                    contentDescriptionText = "Bass Boost Slider",
                    testTagName = "eq_bass_boost_slider",
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "+${String.format(Locale.US, "%.1f", settings.bassBoostDb)}dB",
                    style = TextStyle(
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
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
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    modifier = Modifier.width(54.dp)
                )
                CenterOriginSleekSlider(
                    fraction = ((settings.preampDb + 12f) / 18f).coerceIn(0f, 1f),
                    onFractionChange = { frac ->
                        val next = (((-12f + frac * 18f) * 2f).roundToInt() / 2f).coerceIn(-12f, 6f)
                        onUpdateSettings(settings.copy(enabled = true, preampDb = next))
                    },
                    trackHeightDp = trackThicknessDp.coerceAtMost(6f),
                    contentDescriptionText = "Preamp Gain Slider",
                    testTagName = "eq_preamp_slider",
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatDb(settings.preampDb),
                    style = TextStyle(
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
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
                    text = "Up Next Queue",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.queue.isNotEmpty()) {
                    Text(
                        text = if (useShuffleDisplay) "${state.queue.size} tracks • Shuffled" else "${state.queue.size} tracks",
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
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
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+ Load Audio",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = BgMain,
                    maxLines = 1
                )
            }
        }
        if (state.queue.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceDrawerItem)
                        .testTag("save_queue_playlist_button")
                        .premiumClickable(pressScale = 0.94f, onClick = onSaveAsPlaylist)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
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
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .testTag("clear_queue_button")
                        .premiumClickable(pressScale = 0.94f, onClick = onClearQueue)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = TextMuted,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (state.queue.isEmpty()) {
            Text(
                text = "Queue is empty. Tap + Load Audio or select a song from Library.",
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = TextMuted,
                modifier = Modifier.padding(vertical = 20.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(displayQueue, key = { _, triple -> triple.first }) { displayIdx, (_, origIdx, track) ->
                    val active = origIdx == state.currentQueueIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(if (active) accent.primary else SurfaceDrawerItem)
                            .premiumClickable(pressScale = 0.97f) {
                                onSelectQueueIndex(origIdx)
                                onDismiss()
                            }
                            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.width(24.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (active) {
                                Icon(
                                    imageVector = AppVectors.PlayArrow,
                                    contentDescription = "Now playing",
                                    tint = BgMain,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Text(
                                    text = "${displayIdx + 1}",
                                    style = TextStyle(
                                        fontFamily = OutfitFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = TextMuted,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                        }
                        TrackArtworkBox(
                            trackUri = track.uri,
                            iconTint = accent.primary,
                            boxSize = 34.dp,
                            shape = CircleShape,
                            backgroundColor = if (active) BgMain else SurfaceArtInactive,
                            iconSize = 15.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontFamily = OutfitFont,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = if (active) BgMain else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatTimeMs(track.durationMs),
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    color = if (active) ActiveSubtextOnAccent else TextMuted,
                                    fontFeatureSettings = "tnum"
                                )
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
                                    color = if (active) BgMain else TextMuted,
                                    size = 20.dp
                                )
                            }
                            DropdownMenu(
                                expanded = rowMenuExpanded,
                                onDismissRequest = { rowMenuExpanded = false },
                                shape = RoundedCornerShape(14.dp),
                                containerColor = SurfaceMenu,
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp
                            ) {
                                if (displayIdx > 0) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Move Up",
                                                fontFamily = InterFont,
                                                fontSize = 13.sp,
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
                                                fontSize = 13.sp,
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
                                            fontSize = 13.sp,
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
                }
            }
        }
    }
}
