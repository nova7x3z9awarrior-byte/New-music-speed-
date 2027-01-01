package com.example.music.ui.screens

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.music.audio.ReverbPreset
import com.example.music.data.AudioTrackItem
import com.example.music.data.ExportFormat
import com.example.music.ui.components.premiumClickable
import com.example.music.ui.theme.InterFont
import com.example.music.ui.theme.LocalAppAccent
import com.example.music.ui.theme.OutfitFont
import com.example.music.ui.theme.TrackBg
import com.example.ui.components.NexaBottomSheetDialog
import com.example.ui.theme.InterFamily
import com.example.ui.theme.NexaShareIcon
import com.example.ui.theme.NexaTheme
import com.example.ui.theme.NexaTrashIcon
import com.example.ui.theme.onAccentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Track 3-dot bottom sheet matching the Video Player's ItemActionBottomSheet
 * (NexaBottomSheetDialog container, icons, typography, and colors).
 */
@Composable
fun SongOptionsBottomSheet(
    track: AudioTrackItem,
    isInsidePlaylist: Boolean,
    onPlayNow: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onExportTrack: () -> Unit,
    onShareTrack: () -> Unit,
    onShowInfo: () -> Unit,
    onHideTrack: (() -> Unit)?,
    onRenameFile: (() -> Unit)?,
    onDeleteFile: (() -> Unit)?,
    onRemoveFromList: (() -> Unit)?,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    speedChangerEnabled: Boolean = false,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val meta = remember(track.artist, track.durationMs) {
        buildList {
            if (track.artist.isNotBlank()) add(track.artist)
            if (track.durationMs > 0L) add(formatTimeMs(track.durationMs))
        }.joinToString(" · ")
    }

    NexaBottomSheetDialog(
        sheetBackground = palette.surfaceElevated,
        isDark = palette.isDark,
        onDismiss = onDismiss,
        cornerRadius = 26.dp,
        maxWidth = 480.dp,
        horizontalPadding = 20.dp,
        topPadding = 12.dp,
        bottomPadding = 6.dp,
        bottomInsetExtra = 4.dp,
        testTag = "song_action_sheet"
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 12.dp)
                .width(40.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(palette.toggleOff)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .padding(bottom = 10.dp)
        ) {
            Text(
                text = track.title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = meta,
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        HorizontalDivider(color = palette.borderPopover, thickness = 0.8.dp)
        Spacer(modifier = Modifier.height(6.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            SheetActionRow(
                icon = Icons.Rounded.PlayArrow,
                label = "Play Now",
                labelColor = palette.inkPrimary,
                iconTint = accent.primary,
                testTagName = "song_option_play_now",
                onClick = { onDismiss(); onPlayNow() }
            )
            SheetActionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                label = "Play Next in Queue",
                labelColor = palette.inkSilver,
                iconTint = palette.inkSilver,
                testTagName = "song_option_play_next",
                onClick = { onDismiss(); onPlayNext() }
            )
            if (onToggleFavorite != null) {
                SheetActionRow(
                    icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                    labelColor = accent.primary,
                    iconTint = accent.primary,
                    testTagName = "song_option_favorite",
                    onClick = { onDismiss(); onToggleFavorite() }
                )
            }
            SheetActionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                label = "Add to Playlist",
                labelColor = palette.inkSilver,
                iconTint = palette.inkSilver,
                testTagName = "song_option_add_playlist",
                onClick = { onDismiss(); onAddToPlaylist() }
            )
            SheetActionRow(
                icon = Icons.Rounded.QueueMusic,
                label = "Add to Queue",
                labelColor = palette.inkSilver,
                iconTint = palette.inkSilver,
                testTagName = "song_option_add_queue",
                onClick = { onDismiss(); onAddToQueue() }
            )
            if (speedChangerEnabled) {
                SheetActionRow(
                    icon = Icons.Rounded.SaveAlt,
                    label = "Export with Effects",
                    labelColor = palette.inkSilver,
                    iconTint = palette.inkSilver,
                    testTagName = "song_option_export",
                    onClick = { onDismiss(); onExportTrack() }
                )
            }
            if (onRenameFile != null) {
                SheetActionRow(
                    icon = Icons.Rounded.DriveFileRenameOutline,
                    label = "Rename",
                    labelColor = palette.inkSilver,
                    iconTint = palette.inkSilver,
                    testTagName = "song_option_rename",
                    onClick = { onDismiss(); onRenameFile() }
                )
            }
            SheetActionRow(
                icon = Icons.Rounded.Info,
                label = "Properties",
                labelColor = palette.inkSilver,
                iconTint = palette.inkSilver,
                testTagName = "song_option_properties",
                onClick = { onDismiss(); onShowInfo() }
            )
            SheetActionRow(
                icon = null,
                iconContent = {
                    NexaShareIcon(
                        tint = palette.inkSilver,
                        modifier = Modifier.size(19.dp)
                    )
                },
                label = "Share",
                labelColor = palette.inkSilver,
                iconTint = palette.inkSilver,
                testTagName = "song_option_share",
                onClick = { onDismiss(); onShareTrack() }
            )
            if (isInsidePlaylist && onRemoveFromList != null) {
                SheetActionRow(
                    icon = null,
                    iconContent = {
                        NexaTrashIcon(
                            tint = palette.inkSilver,
                            modifier = Modifier.size(19.dp)
                        )
                    },
                    label = "Remove from Playlist",
                    labelColor = palette.inkSilver,
                    iconTint = palette.inkSilver,
                    testTagName = "song_option_remove_playlist",
                    onClick = { onDismiss(); onRemoveFromList() }
                )
            }
            if (onHideTrack != null) {
                SheetActionRow(
                    icon = Icons.Rounded.VisibilityOff,
                    label = "Hide song",
                    labelColor = palette.inkSilver,
                    iconTint = palette.inkSecondary,
                    testTagName = "song_option_hide",
                    onClick = { onDismiss(); onHideTrack() }
                )
            }
            if (onDeleteFile != null) {
                SheetActionRow(
                    icon = null,
                    iconContent = {
                        NexaTrashIcon(
                            tint = palette.danger,
                            modifier = Modifier.size(19.dp)
                        )
                    },
                    label = "Delete permanently",
                    labelColor = palette.danger,
                    iconTint = palette.danger,
                    testTagName = "song_option_delete",
                    onClick = { onDismiss(); onDeleteFile() }
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector?,
    label: String,
    labelColor: Color,
    iconTint: Color,
    testTagName: String? = null,
    iconContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (iconContent != null) {
            iconContent()
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(19.dp)
            )
        }
        Text(
            text = label,
            fontFamily = InterFamily,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun MusicDialogPillButton(
    label: String,
    backgroundColor: Color,
    textColor: Color,
    borderColor: Color,
    testTagName: String? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(shape)
            .background(backgroundColor)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = InterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = textColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun ExportAudioDialog(
    track: AudioTrackItem,
    tempoPercent: Float,
    pitchSemitones: Float,
    reverbEnabled: Boolean,
    reverbPreset: ReverbPreset,
    equalizerEnabled: Boolean,
    isExporting: Boolean,
    exportProgress: Float,
    onStartExport: (ExportFormat) -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    var selectedFormat by remember { mutableStateOf(ExportFormat.M4A_AAC) }
    val dialogShape = RoundedCornerShape(24.dp)

    Dialog(onDismissRequest = { if (!isExporting) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .background(palette.surfaceElevated)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Export with Effects",
                fontFamily = InterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = palette.inkPrimary
            )
            Text(
                text = track.title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val fxSummary = buildString {
                append("Tempo ${tempoPercent.roundToInt()}% • Pitch ${formatPitch(pitchSemitones)}")
                if (reverbEnabled) append(" • ${reverbPreset.label}")
                if (equalizerEnabled) append(" • EQ")
            }
            Text(
                text = fxSummary,
                fontFamily = InterFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = palette.inkSecondary
            )

            if (isExporting) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(
                        progress = { exportProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = accent.primary,
                        trackColor = TrackBg
                    )
                    Text(
                        text = "Rendering audio ${(exportProgress * 100f).roundToInt()}%...",
                        fontFamily = InterFamily,
                        fontSize = 12.5.sp,
                        color = palette.inkSilver
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    MusicDialogPillButton(
                        label = "Cancel Export",
                        backgroundColor = palette.pillBg,
                        textColor = palette.inkSilver,
                        borderColor = Color.Transparent,
                        onClick = onCancelExport
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportFormat.entries.forEach { fmt ->
                        val active = fmt == selectedFormat
                        val (shortTitle, subtitle) = when (fmt) {
                            ExportFormat.M4A_AAC -> "M4A" to "AAC Audio"
                            ExportFormat.WAV_PCM -> "WAV" to "Lossless"
                            ExportFormat.FLAC_LOSSLESS -> "FLAC" to "Lossless"
                        }
                        val cardShape = RoundedCornerShape(12.dp)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(cardShape)
                                .background(if (active) accent.primary else palette.pillBg)
                                .testTag("export_format_${fmt.extension}")
                                .premiumClickable(pressScale = 0.95f) {
                                    selectedFormat = fmt
                                }
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = shortTitle,
                                fontFamily = InterFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (active) accent.onPrimary else palette.inkPrimary,
                                maxLines = 1,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = subtitle,
                                fontFamily = InterFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.5.sp,
                                color = if (active) accent.onPrimary.copy(alpha = 0.85f) else palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicDialogPillButton(
                        label = "Cancel",
                        backgroundColor = palette.pillBg,
                        textColor = palette.inkSilver,
                        borderColor = Color.Transparent,
                        onClick = onDismiss
                    )
                    MusicDialogPillButton(
                        label = "Export",
                        backgroundColor = accent.primary,
                        textColor = onAccentColor(accent.primary),
                        borderColor = Color.Transparent,
                        testTagName = "confirm_export_button",
                        onClick = { onStartExport(selectedFormat) }
                    )
                }
            }
        }
    }
}

@Composable
fun RenameTrackDialog(
    title: String = "Rename",
    currentTitle: String,
    placeholder: String = "",
    onConfirmRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val focusRequester = remember { FocusRequester() }
    var nameInput by remember(currentTitle) {
        mutableStateOf(
            TextFieldValue(
                text = currentTitle,
                selection = TextRange(0, currentTitle.length)
            )
        )
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val fieldLabel = remember(title) {
        if (title.contains("Playlist", ignoreCase = true)) "Playlist name" else "Name"
    }
    val dialogShape = RoundedCornerShape(24.dp)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .background(palette.surfaceElevated)
                .padding(22.dp)
        ) {
            Text(
                text = title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = false,
                minLines = 1,
                maxLines = 4,
                label = { Text(fieldLabel, fontFamily = InterFamily) },
                placeholder = if (placeholder.isNotBlank()) {
                    { Text(placeholder, fontFamily = InterFamily, color = palette.inkSecondary) }
                } else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        val cleaned = nameInput.text.replace("\n", " ").trim()
                        if (cleaned.isNotEmpty()) {
                            onConfirmRename(cleaned)
                            onDismiss()
                        }
                    }
                ),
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
                    .testTag("rename_dialog_input")
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicDialogPillButton(
                    label = "Cancel",
                    backgroundColor = palette.pillBg,
                    textColor = palette.inkSilver,
                    borderColor = Color.Transparent,
                    onClick = onDismiss
                )
                MusicDialogPillButton(
                    label = "Save",
                    backgroundColor = accent.primary,
                    textColor = onAccentColor(accent.primary),
                    borderColor = Color.Transparent,
                    testTagName = "rename_dialog_save_button",
                    onClick = {
                        val cleaned = nameInput.text.replace("\n", " ").trim()
                        if (cleaned.isNotEmpty()) {
                            onConfirmRename(cleaned)
                            onDismiss()
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun DeleteConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "Delete",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val dialogShape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .background(palette.surfaceElevated)
                .padding(22.dp)
        ) {
            Text(
                text = title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = message,
                fontFamily = InterFamily,
                fontSize = 14.sp,
                color = palette.inkSilver,
                lineHeight = 20.sp
            )
            Spacer(modifier = Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicDialogPillButton(
                    label = "Cancel",
                    backgroundColor = palette.pillBg,
                    textColor = palette.inkSilver,
                    borderColor = Color.Transparent,
                    onClick = onDismiss
                )
                MusicDialogPillButton(
                    label = confirmLabel,
                    backgroundColor = palette.danger,
                    textColor = Color.White,
                    borderColor = Color.Transparent,
                    testTagName = "confirm_delete_button",
                    onClick = {
                        onConfirm()
                        onDismiss()
                    }
                )
            }
        }
    }
}

private data class AudioTechMetadata(
    val sampleRateHz: Int? = null,
    val bitrateKbps: Int? = null,
    val channelCount: Int? = null,
    val locationPath: String? = null
)

@Composable
fun TrackInfoDialog(
    track: AudioTrackItem,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    val context = LocalContext.current
    var techMeta by remember(track.uri) { mutableStateOf(AudioTechMetadata()) }

    LaunchedEffect(track.uri, track.durationMs, track.sizeBytes) {
        techMeta = withContext(Dispatchers.IO) {
            var sampleRate: Int? = null
            var bitrateBps: Int? = null
            var channels: Int? = null

            val extractor = MediaExtractor()
            try {
                val uri = track.uri.toUri()
                if (uri.scheme == "file" && uri.path != null) {
                    extractor.setDataSource(uri.path!!)
                } else {
                    extractor.setDataSource(context, uri, null)
                }
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            bitrateBps = fmt.getInteger(MediaFormat.KEY_BIT_RATE)
                        }
                        break
                    }
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    extractor.release()
                } catch (_: Throwable) {
                }
            }

            if (bitrateBps == null || sampleRate == null) {
                val retriever = MediaMetadataRetriever()
                try {
                    val uri = track.uri.toUri()
                    if (uri.scheme == "file" && uri.path != null) {
                        retriever.setDataSource(uri.path!!)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
                    if (bitrateBps == null) {
                        bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                            ?.toIntOrNull()
                    }
                    if (sampleRate == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        sampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                            ?.toIntOrNull()
                    }
                } catch (_: Throwable) {
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Throwable) {
                    }
                }
            }

            if ((bitrateBps == null || bitrateBps <= 0) && track.sizeBytes > 0L && track.durationMs > 0L) {
                bitrateBps = ((track.sizeBytes * 8000L) / track.durationMs).toInt()
            }

            val resolvedDir = resolveTrackDirectoryPath(context, track.uri)

            AudioTechMetadata(
                sampleRateHz = sampleRate?.takeIf { it > 0 },
                bitrateKbps = bitrateBps?.takeIf { it > 0 }?.let { (it / 1000.0).roundToInt() },
                channelCount = channels?.takeIf { it > 0 },
                locationPath = resolvedDir
            )
        }
    }

    val palette = NexaTheme.colors
    val dialogShape = RoundedCornerShape(24.dp)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .clip(dialogShape)
                .background(palette.surfaceElevated)
                .padding(22.dp)
        ) {
            Text(
                text = "Properties",
                fontFamily = InterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                InfoLine("Name", track.title)
                InfoLine("Artist", track.artist)
                InfoLine("Album", track.album)
                InfoLine("Location", techMeta.locationPath ?: track.folderName)
                InfoLine("Duration", formatTimeMs(track.durationMs))
                techMeta.sampleRateHz?.let { sr ->
                    InfoLine("Sample Rate", "${String.format(Locale.US, "%.1f", sr / 1000f)} kHz")
                }
                techMeta.bitrateKbps?.let { kbps ->
                    InfoLine("Bitrate", "$kbps kbps")
                }
                techMeta.channelCount?.let { ch ->
                    InfoLine("Channels", if (ch == 1) "Mono" else if (ch == 2) "Stereo" else "$ch ch")
                }
                if (track.mimeType.isNotBlank()) InfoLine("Format", formatAudioMimeLabel(track.mimeType))
                if (track.sizeBytes > 0L) {
                    val mb = track.sizeBytes / (1024f * 1024f)
                    InfoLine("Size", String.format(Locale.US, "%.2f MB", mb))
                }
                val locationDisplay = remember(track.uri) {
                    val parsed = track.uri.toUri()
                    when (parsed.scheme) {
                        "file" -> parsed.path?.let { File(it).parent ?: it } ?: track.uri
                        else -> parsed.lastPathSegment ?: track.folderName
                    }
                }
                InfoLine("Source", locationDisplay)
            }
            Spacer(modifier = Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                MusicDialogPillButton(
                    label = "OK",
                    backgroundColor = accent.primary,
                    textColor = onAccentColor(accent.primary),
                    borderColor = Color.Transparent,
                    testTagName = "properties_ok_button",
                    onClick = onDismiss
                )
            }
        }
    }
}

private fun resolveTrackDirectoryPath(context: android.content.Context, uriStr: String): String? {
    val parsed = runCatching { uriStr.toUri() }.getOrNull() ?: return null
    when (parsed.scheme?.lowercase()) {
        "file" -> return parsed.path?.let { File(it).parent?.takeIf { p -> p.isNotBlank() } }
        "content" -> {
            if (parsed.authority == MediaStore.AUTHORITY) {
                val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    arrayOf(MediaStore.MediaColumns.DATA)
                }
                runCatching {
                    context.contentResolver.query(parsed, projection, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                            if (dataIdx >= 0) {
                                val dataPath = cursor.getString(dataIdx)
                                if (!dataPath.isNullOrBlank()) {
                                    File(dataPath).parent?.takeIf { it.isNotBlank() }?.let { return it }
                                }
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                                if (relIdx >= 0) {
                                    val relPath = cursor.getString(relIdx)?.trim('/')
                                    val base = Environment.getExternalStorageDirectory().absolutePath
                                    return if (relPath.isNullOrEmpty()) base else "$base/$relPath"
                                }
                            }
                        }
                    }
                }
            } else if (parsed.authority == "com.android.externalstorage.documents") {
                val docId = runCatching { DocumentsContract.getDocumentId(parsed) }.getOrNull()
                if (!docId.isNullOrBlank()) {
                    val colon = docId.indexOf(':')
                    if (colon >= 0) {
                        val vol = docId.substring(0, colon)
                        val rel = docId.substring(colon + 1).trim('/')
                        val root = if (vol.equals("primary", ignoreCase = true)) {
                            Environment.getExternalStorageDirectory().absolutePath
                        } else {
                            "/storage/$vol"
                        }
                        val full = if (rel.isEmpty()) root else "$root/$rel"
                        return File(full).parent?.takeIf { it.isNotBlank() } ?: full
                    }
                }
            }
        }
    }
    return null
}

@Composable
private fun InfoLine(label: String, value: String) {
    val palette = NexaTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontFamily = InterFamily,
            fontSize = 13.5.sp,
            color = palette.inkSecondary,
            modifier = Modifier.width(92.dp)
        )
        Text(
            text = value,
            style = TextStyle(
                fontFamily = InterFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.5.sp,
                color = palette.inkPrimary,
                fontFeatureSettings = "tnum"
            ),
            modifier = Modifier.weight(1f)
        )
    }
}

internal fun formatAudioMimeLabel(mimeType: String): String {
    return when (mimeType.trim().lowercase(Locale.US)) {
        "audio/mpeg", "audio/mp3" -> "MP3"
        "audio/mp4", "audio/x-m4a", "audio/m4a" -> "M4A"
        "audio/wav", "audio/x-wav", "audio/wave" -> "WAV"
        "audio/flac", "audio/x-flac" -> "FLAC"
        "audio/ogg", "application/ogg" -> "OGG"
        "audio/aac", "audio/x-aac" -> "AAC"
        "audio/opus" -> "OPUS"
        else -> mimeType
            .substringAfter("/", mimeType)
            .removePrefix("x-")
            .uppercase(Locale.US)
            .ifBlank { mimeType }
    }
}

