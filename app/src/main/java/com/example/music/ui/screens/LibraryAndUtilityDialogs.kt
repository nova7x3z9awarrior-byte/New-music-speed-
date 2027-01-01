package com.example.music.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.R
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.music.audio.DspEngineController
import com.example.music.data.AudioTrackItem
import com.example.music.data.PlaylistItem
import com.example.music.ui.PlaylistSummary
import com.example.music.ui.components.AppVectors
import com.example.music.ui.components.premiumClickable
import com.example.music.ui.theme.LocalAppAccent
import com.example.ui.theme.InterFamily
import com.example.ui.theme.NexaTheme
import com.example.ui.theme.onAccentColor
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SleepTimerDialog(
    remainingSec: Int,
    selectedMinutes: Int,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val endOfTrackSentinel = DspEngineController.SLEEP_TIMER_END_OF_TRACK
    val isEndOfTrack = selectedMinutes == endOfTrackSentinel
    val offStr = stringResource(R.string.dialog_sleep_off)
    val rows = listOf(
        listOf(0 to offStr, 5 to stringResource(R.string.dialog_sleep_minutes, 5), 10 to stringResource(R.string.dialog_sleep_minutes, 10)),
        listOf(15 to stringResource(R.string.dialog_sleep_minutes, 15), 30 to stringResource(R.string.dialog_sleep_minutes, 30), 45 to stringResource(R.string.dialog_sleep_minutes, 45))
    )
    val dialogShape = RoundedCornerShape(24.dp)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .background(palette.surfaceElevated)
                .padding(22.dp),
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
                    text = stringResource(R.string.dialog_sleep_timer_title),
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = palette.inkPrimary
                )
            }
            when {
                isEndOfTrack -> {
                    Text(
                        text = stringResource(R.string.dialog_sleep_end_track_desc),
                        fontFamily = InterFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = accent.primary
                    )
                }
                remainingSec > 0 -> {
                    Text(
                        text = stringResource(R.string.dialog_sleep_remaining_desc, formatTimeSec(remainingSec)),
                        fontFamily = InterFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = accent.primary
                    )
                }
                else -> {
                    Text(
                        text = stringResource(R.string.dialog_sleep_default_desc),
                        fontFamily = InterFamily,
                        fontSize = 13.sp,
                        color = palette.inkSecondary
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
                                .background(if (active) accent.primary else palette.pillBg)
                                .premiumClickable(pressScale = 0.94f) {
                                    onSelectMinutes(minutes)
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = InterFamily,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.5.sp,
                                color = if (active) accent.onPrimary else palette.inkSilver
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
                        .background(if (active60) accent.primary else palette.pillBg)
                        .premiumClickable(pressScale = 0.94f) {
                            onSelectMinutes(60)
                            onDismiss()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.dialog_sleep_minutes, 60),
                        fontFamily = InterFamily,
                        fontWeight = if (active60) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = if (active60) accent.onPrimary else palette.inkSilver
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(2f)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (isEndOfTrack) accent.primary else palette.pillBg)
                        .testTag("sleep_timer_end_of_track")
                        .premiumClickable(pressScale = 0.94f) {
                            onSelectMinutes(endOfTrackSentinel)
                            onDismiss()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.dialog_sleep_end_of_track),
                        fontFamily = InterFamily,
                        fontWeight = if (isEndOfTrack) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = if (isEndOfTrack) accent.onPrimary else palette.inkSilver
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
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val dialogShape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .background(palette.surfaceElevated)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.dialog_hidden_songs_title),
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = palette.inkPrimary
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
                            text = stringResource(R.string.dialog_hidden_restore_all),
                            fontFamily = InterFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = accent.primary
                        )
                    }
                }
            }

            if (hiddenTracks.isEmpty()) {
                Text(
                    text = stringResource(R.string.dialog_hidden_empty),
                    fontFamily = InterFamily,
                    fontSize = 13.5.sp,
                    color = palette.inkSecondary,
                    lineHeight = 19.sp
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(hiddenTracks, key = { it.id }) { track ->
                        val rowShape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(palette.pillBg)
                                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    fontFamily = InterFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    fontFamily = InterFamily,
                                    fontSize = 11.5.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            MusicDialogPillButton(
                                label = stringResource(R.string.dialog_hidden_restore),
                                backgroundColor = accent.primary,
                                textColor = onAccentColor(accent.primary),
                                borderColor = Color.Transparent,
                                onClick = { onRestoreTrack(track.id) }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                MusicDialogPillButton(
                    label = stringResource(R.string.dialog_close),
                    backgroundColor = palette.pillBg,
                    textColor = palette.inkSilver,
                    borderColor = Color.Transparent,
                    onClick = onDismiss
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
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val focusRequester = remember { FocusRequester() }
    var nameInput by remember { mutableStateOf("") }
    var showCreateInput by remember(targetTrack) { mutableStateOf(targetTrack == null) }
    val dialogShape = RoundedCornerShape(24.dp)

    LaunchedEffect(showCreateInput) {
        if (showCreateInput) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .background(palette.surfaceElevated)
                .padding(22.dp)
        ) {
            if (targetTrack != null && !showCreateInput) {
                Text(
                    text = stringResource(R.string.dialog_add_to_playlist),
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = targetTrack.title,
                    fontFamily = InterFamily,
                    fontSize = 13.sp,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(16.dp))

                val createCardShape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(createCardShape)
                        .background(palette.pillBg)
                        .testTag("playlist_dialog_create_new")
                        .premiumClickable(pressScale = 0.97f) {
                            showCreateInput = true
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppVectors.PlaylistAdd,
                            contentDescription = stringResource(R.string.dialog_create_new_playlist),
                            tint = onAccentColor(accent.primary),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dialog_create_new_playlist),
                            fontFamily = InterFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = stringResource(R.string.dialog_create_new_playlist_sub),
                            fontFamily = InterFamily,
                            fontSize = 12.sp,
                            color = palette.inkSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.dialog_your_playlists),
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    color = palette.inkSecondary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (playlistSummaries.isEmpty()) {
                    Text(
                        text = stringResource(R.string.dialog_no_playlists),
                        fontFamily = InterFamily,
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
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
                            val countLabel = if (summary.validTrackCount == 1) {
                                stringResource(R.string.dialog_song_count_one)
                            } else {
                                stringResource(R.string.dialog_song_count_many, summary.validTrackCount)
                            }
                            val itemShape = RoundedCornerShape(12.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(itemShape)
                                    .background(
                                        if (alreadyAdded) accent.primary.copy(alpha = 0.14f) else palette.pillBg
                                    )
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
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (alreadyAdded) accent.primary else palette.surfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (pl.isFavorites) AppVectors.Favorite else AppVectors.PlaylistPlay,
                                        contentDescription = null,
                                        tint = if (alreadyAdded) onAccentColor(accent.primary) else accent.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pl.name,
                                        fontFamily = InterFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (alreadyAdded) stringResource(R.string.dialog_added_suffix, countLabel) else countLabel,
                                        fontFamily = InterFamily,
                                        fontSize = 12.sp,
                                        color = if (alreadyAdded) accent.primary else palette.inkSecondary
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
                                            contentDescription = stringResource(R.string.dialog_in_playlist),
                                            tint = onAccentColor(accent.primary),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicDialogPillButton(
                        label = stringResource(R.string.dialog_done),
                        backgroundColor = accent.primary,
                        textColor = onAccentColor(accent.primary),
                        borderColor = Color.Transparent,
                        testTagName = "playlist_dialog_done_button",
                        onClick = onDismiss
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.dialog_create_new_playlist),
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = palette.inkPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.dialog_playlist_name_label), fontFamily = InterFamily) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.dialog_playlist_name_hint),
                            fontFamily = InterFamily,
                            color = palette.inkSecondary
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (nameInput.isNotBlank()) {
                            onCreatePlaylist(nameInput.trim())
                            onDismiss()
                        }
                    }),
                    textStyle = TextStyle(
                        fontFamily = InterFamily,
                        fontSize = 14.5.sp,
                        color = palette.inkPrimary
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent.primary,
                        unfocusedBorderColor = palette.borderPopover,
                        focusedTextColor = palette.inkPrimary,
                        unfocusedTextColor = palette.inkPrimary,
                        focusedLabelColor = accent.primary,
                        unfocusedLabelColor = palette.inkSecondary,
                        focusedContainerColor = palette.pillBg.copy(alpha = 0.65f),
                        unfocusedContainerColor = palette.pillBg.copy(alpha = 0.65f),
                        cursorColor = accent.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("playlist_dialog_name_input")
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicDialogPillButton(
                        label = stringResource(if (targetTrack != null) R.string.dialog_back else R.string.dialog_cancel),
                        backgroundColor = palette.pillBg,
                        textColor = palette.inkSilver,
                        borderColor = Color.Transparent,
                        onClick = {
                            if (targetTrack != null) {
                                showCreateInput = false
                            } else {
                                onDismiss()
                            }
                        }
                    )
                    MusicDialogPillButton(
                        label = stringResource(R.string.dialog_create),
                        backgroundColor = accent.primary,
                        textColor = onAccentColor(accent.primary),
                        borderColor = Color.Transparent,
                        testTagName = "playlist_dialog_confirm_create",
                        onClick = {
                            if (nameInput.isNotBlank()) {
                                onCreatePlaylist(nameInput.trim())
                                onDismiss()
                            }
                        }
                    )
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
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val focusRequester = remember { FocusRequester() }
    val initialText = remember(mode, currentValue) {
        if (mode == NumericDspInputMode.TEMPO) {
            currentValue.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.2f", currentValue)
        }
    }
    var textValue by remember(mode, currentValue) {
        mutableStateOf(
            TextFieldValue(
                text = initialText,
                selection = TextRange(0, initialText.length)
            )
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val invalidNumErr = stringResource(R.string.dialog_error_valid_number)
    val tempoRangeErr = stringResource(R.string.dialog_error_tempo_range)
    val pitchRangeErr = stringResource(R.string.dialog_error_pitch_range)

    fun submitInput() {
        val parsed = textValue.text.trim().replace(',', '.').toFloatOrNull()
        if (parsed == null) {
            validationError = invalidNumErr
            return
        }
        val inRange = if (mode == NumericDspInputMode.TEMPO) {
            parsed in 25f..300f
        } else {
            parsed in -12f..12f
        }
        if (!inRange) {
            validationError = if (mode == NumericDspInputMode.TEMPO) tempoRangeErr else pitchRangeErr
            return
        }
        onApply(parsed)
        onDismiss()
    }

    val dialogShape = RoundedCornerShape(24.dp)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .background(palette.surfaceElevated)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(
                    if (mode == NumericDspInputMode.TEMPO) R.string.dialog_set_tempo_title else R.string.dialog_set_pitch_title
                ),
                fontFamily = InterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = palette.inkPrimary
            )
            Text(
                text = stringResource(
                    if (mode == NumericDspInputMode.TEMPO) R.string.dialog_set_tempo_desc else R.string.dialog_set_pitch_desc
                ),
                fontFamily = InterFamily,
                fontSize = 13.sp,
                color = palette.inkSecondary
            )
            OutlinedTextField(
                value = textValue,
                onValueChange = {
                    textValue = it
                    validationError = null
                },
                singleLine = true,
                label = {
                    Text(
                        text = stringResource(
                            if (mode == NumericDspInputMode.TEMPO) R.string.dialog_tempo_label else R.string.dialog_pitch_label
                        ),
                        fontFamily = InterFamily
                    )
                },
                isError = validationError != null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (mode == NumericDspInputMode.TEMPO) KeyboardType.Decimal else KeyboardType.Text,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submitInput() }),
                textStyle = TextStyle(
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = palette.inkPrimary,
                    fontFeatureSettings = "tnum"
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent.primary,
                    unfocusedBorderColor = palette.borderPopover,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    focusedLabelColor = accent.primary,
                    unfocusedLabelColor = palette.inkSecondary,
                    focusedContainerColor = palette.pillBg.copy(alpha = 0.65f),
                    unfocusedContainerColor = palette.pillBg.copy(alpha = 0.65f),
                    cursorColor = accent.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag("numeric_dsp_input")
            )
            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    fontFamily = InterFamily,
                    fontSize = 12.sp,
                    color = palette.danger
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicDialogPillButton(
                    label = stringResource(
                        if (mode == NumericDspInputMode.TEMPO) R.string.dialog_reset_tempo else R.string.dialog_reset_pitch
                    ),
                    backgroundColor = palette.pillBg,
                    textColor = palette.inkSilver,
                    borderColor = palette.borderPopover,
                    testTagName = "numeric_dsp_reset",
                    onClick = {
                        onReset()
                        onDismiss()
                    }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MusicDialogPillButton(
                        label = stringResource(R.string.dialog_cancel),
                        backgroundColor = palette.pillBg,
                        textColor = palette.inkSilver,
                        borderColor = Color.Transparent,
                        onClick = onDismiss
                    )
                    MusicDialogPillButton(
                        label = stringResource(R.string.dialog_apply),
                        backgroundColor = accent.primary,
                        textColor = onAccentColor(accent.primary),
                        borderColor = Color.Transparent,
                        testTagName = "numeric_dsp_apply",
                        onClick = { submitInput() }
                    )
                }
            }
        }
    }
}
