package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.audio.DspEngineController
import com.example.data.AudioTrackItem
import com.example.data.PlaylistItem
import com.example.ui.PlaylistSummary
import com.example.ui.components.AppVectors
import com.example.ui.components.premiumClickable
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerColor
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SleepTimerDialog(
    remainingSec: Int,
    selectedMinutes: Int,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    val endOfTrackSentinel = DspEngineController.SLEEP_TIMER_END_OF_TRACK
    val isEndOfTrack = selectedMinutes == endOfTrackSentinel
    val rows = listOf(
        listOf(0 to "Off", 5 to "5 min", 10 to "10 min"),
        listOf(15 to "15 min", 30 to "30 min", 45 to "45 min")
    )

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceSheet)
                .border(1.dp, BorderSheet, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = AppVectors.Bedtime,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Sleep Timer",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
            }
            when {
                isEndOfTrack -> {
                    Text(
                        text = "Playback stops when this song finishes",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = accent.primary
                    )
                }
                remainingSec > 0 -> {
                    Text(
                        text = "Playback stops automatically in ${formatTimeSec(remainingSec)}",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = accent.primary
                    )
                }
                else -> {
                    Text(
                        text = "Automatically pause playback after a duration",
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = TextMuted
                    )
                }
            }
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { (minutes, label) ->
                        val active = minutes == selectedMinutes &&
                            ((minutes == 0 && remainingSec == 0 && !isEndOfTrack) || (minutes > 0 && remainingSec > 0))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(if (active) accent.primary else SurfaceIcon)
                                .premiumClickable(pressScale = 0.94f) {
                                    onSelectMinutes(minutes)
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = InterFont,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.5.sp,
                                color = if (active) BgMain else TextSecondary
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val active60 = selectedMinutes == 60 && remainingSec > 0
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (active60) accent.primary else SurfaceIcon)
                        .premiumClickable(pressScale = 0.94f) {
                            onSelectMinutes(60)
                            onDismiss()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "60 min",
                        fontFamily = InterFont,
                        fontWeight = if (active60) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = if (active60) BgMain else TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(2f)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (isEndOfTrack) accent.primary else SurfaceIcon)
                        .testTag("sleep_timer_end_of_track")
                        .premiumClickable(pressScale = 0.94f) {
                            onSelectMinutes(endOfTrackSentinel)
                            onDismiss()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "End of Track",
                        fontFamily = InterFont,
                        fontWeight = if (isEndOfTrack) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = if (isEndOfTrack) BgMain else TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun HiddenTracksDialog(
    hiddenTracks: List<AudioTrackItem>,
    onRestoreTrack: (String) -> Unit,
    onRestoreAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceSheet)
                .border(1.dp, BorderSheet, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Hidden Songs",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
                if (hiddenTracks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .premiumClickable(pressScale = 0.94f) {
                                onRestoreAll()
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Restore All",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = accent.primary
                        )
                    }
                }
            }

            if (hiddenTracks.isEmpty()) {
                Text(
                    text = "No songs are currently hidden. Use \"Hide from Library\" in any song's 3-dot menu to hide tracks you don't want in your library.",
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    color = TextMuted
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(hiddenTracks, key = { it.id }) { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(SurfaceIcon)
                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    fontFamily = OutfitFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    fontFamily = InterFont,
                                    fontSize = 11.sp,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .background(accent.primary)
                                    .premiumClickable(pressScale = 0.94f) {
                                        onRestoreTrack(track.id)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Restore",
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = BgMain
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(SurfaceIcon)
                    .premiumClickable(pressScale = 0.97f, onClick = onDismiss)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Close",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
fun CreateOrPickPlaylistDialog(
    playlistSummaries: List<PlaylistSummary>,
    targetTrack: AudioTrackItem?,
    onSelectPlaylist: (PlaylistItem) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    var nameInput by remember { mutableStateOf("") }
    var showCreateInput by remember(targetTrack) { mutableStateOf(targetTrack == null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceSheet)
                .padding(20.dp)
        ) {
            if (targetTrack != null && !showCreateInput) {
                Text(
                    text = "Add to Playlist",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = targetTrack.title,
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(16.dp))

                // First option: Create New Playlist (borderless elevated tonal card)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceIcon)
                        .testTag("playlist_dialog_create_new")
                        .premiumClickable(pressScale = 0.97f) {
                            showCreateInput = true
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppVectors.PlaylistAdd,
                            contentDescription = "Create New Playlist",
                            tint = BgMain,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Create New Playlist",
                            fontFamily = OutfitFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = accent.primary
                        )
                        Text(
                            text = "Start a new playlist with this song",
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = TextMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "YOUR PLAYLISTS",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (playlistSummaries.isEmpty()) {
                    Text(
                        text = "No playlists yet. Tap above to create one.",
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = TextDim,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        playlistSummaries.forEach { summary ->
                            val pl = summary.playlist
                            val alreadyAdded = pl.trackIds.contains(targetTrack.id)
                            val countLabel = if (summary.validTrackCount == 1) "1 song" else "${summary.validTrackCount} songs"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (alreadyAdded) accent.primary.copy(alpha = 0.14f) else SurfaceInput)
                                    .testTag("playlist_dialog_item_${pl.id}")
                                    .premiumClickable(pressScale = 0.97f) {
                                        onSelectPlaylist(pl)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (alreadyAdded) accent.primary else SurfaceIcon),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (pl.isFavorites) AppVectors.Favorite else AppVectors.PlaylistPlay,
                                        contentDescription = null,
                                        tint = if (alreadyAdded) BgMain else accent.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.name,
                                        fontFamily = OutfitFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (alreadyAdded) "$countLabel • Added" else countLabel,
                                        fontFamily = InterFont,
                                        fontSize = 11.5.sp,
                                        color = if (alreadyAdded) accent.primary else TextMuted
                                    )
                                }
                                if (alreadyAdded) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(accent.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = AppVectors.Check,
                                            contentDescription = "In playlist",
                                            tint = BgMain,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(accent.primary)
                            .testTag("playlist_dialog_done_button")
                            .premiumClickable(pressScale = 0.95f, onClick = onDismiss)
                            .padding(horizontal = 22.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Done",
                            fontFamily = OutfitFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = BgMain
                        )
                    }
                }
            } else {
                Text(
                    text = "Create New Playlist",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceInput)
                        .padding(horizontal = 16.dp, vertical = 13.dp)
                ) {
                    if (nameInput.isEmpty()) {
                        Text(
                            text = "New playlist name…",
                            fontFamily = InterFont,
                            fontSize = 14.sp,
                            color = TextDim
                        )
                    }
                    BasicTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        cursorBrush = SolidColor(accent.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (nameInput.isNotBlank()) {
                                onCreatePlaylist(nameInput.trim())
                                onDismiss()
                            }
                        }),
                        textStyle = TextStyle(
                            fontFamily = InterFont,
                            fontSize = 14.sp,
                            color = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("playlist_dialog_name_input")
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .premiumClickable(pressScale = 0.95f) {
                                if (targetTrack != null) {
                                    showCreateInput = false
                                } else {
                                    onDismiss()
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (targetTrack != null) "Back" else "Cancel",
                            fontFamily = InterFont,
                            fontSize = 13.5.sp,
                            color = TextMuted
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(accent.primary)
                            .testTag("playlist_dialog_confirm_create")
                            .premiumClickable(pressScale = 0.95f) {
                                if (nameInput.isNotBlank()) {
                                    onCreatePlaylist(nameInput.trim())
                                    onDismiss()
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Create",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = BgMain
                        )
                    }
                }
            }
        }
    }
}

enum class NumericDspInputMode {
    TEMPO,
    PITCH
}

@Composable
fun NumericDspInputDialog(
    mode: NumericDspInputMode,
    currentValue: Float,
    onApply: (Float) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    var textValue by remember(mode, currentValue) {
        mutableStateOf(
            if (mode == NumericDspInputMode.TEMPO) {
                currentValue.roundToInt().toString()
            } else {
                String.format(Locale.US, "%.2f", currentValue)
            }
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun submitInput() {
        val parsed = textValue.trim().replace(',', '.').toFloatOrNull()
        if (parsed == null) {
            validationError = "Enter a valid number"
            return
        }
        val inRange = if (mode == NumericDspInputMode.TEMPO) {
            parsed in 25f..200f
        } else {
            parsed in -12f..12f
        }
        if (!inRange) {
            validationError = if (mode == NumericDspInputMode.TEMPO) {
                "Range: 25 to 200%"
            } else {
                "Range: -12.00 to +12.00 st"
            }
            return
        }
        onApply(parsed)
        onDismiss()
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceSheet)
                .border(1.dp, BorderSheet, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (mode == NumericDspInputMode.TEMPO) "Set Tempo (%)" else "Set Pitch (Semitones)",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = accent.primary
            )
            Text(
                text = if (mode == NumericDspInputMode.TEMPO) {
                    "Enter exact playback speed between 25% and 200%"
                } else {
                    "Enter exact semitones from -12.00 to +12.00"
                },
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = TextMuted
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(SurfaceInput)
                    .border(
                        width = 1.dp,
                        color = if (validationError != null) accent.primary else BorderSubtle,
                        shape = CircleShape
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                BasicTextField(
                    value = textValue,
                    onValueChange = {
                        textValue = it
                        validationError = null
                    },
                    singleLine = true,
                    cursorBrush = SolidColor(accent.primary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (mode == NumericDspInputMode.TEMPO) KeyboardType.Decimal else KeyboardType.Text,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submitInput() }),
                    textStyle = TextStyle(
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = TextPrimary,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("numeric_dsp_input")
                )
            }
            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = accent.primary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .testTag("numeric_dsp_reset")
                        .premiumClickable(pressScale = 0.95f) {
                            onReset()
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (mode == NumericDspInputMode.TEMPO) "Reset 100%" else "Reset 0.00",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = TextSecondary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .premiumClickable(pressScale = 0.95f, onClick = onDismiss)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            fontFamily = InterFont,
                            fontSize = 13.5.sp,
                            color = TextMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(accent.primary)
                            .testTag("numeric_dsp_apply")
                            .premiumClickable(pressScale = 0.95f) {
                                submitInput()
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Apply",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = BgMain
                        )
                    }
                }
            }
        }
    }
}
