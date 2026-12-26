package com.example.ui.screens

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.net.toUri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.audio.ReverbPreset
import com.example.data.AudioTrackItem
import com.example.data.ExportFormat
import com.example.ui.components.AppVectors
import com.example.ui.components.TrackArtworkBox
import com.example.ui.components.premiumClickable
import com.example.ui.theme.AccentAppleRed
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Track 3-dot bottom sheet: flush bottom-attached (#16191F) with vertical swipe-down to dismiss.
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
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    BottomSheetContainer(onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TrackArtworkBox(
                trackUri = track.uri,
                iconTint = accent.primary,
                boxSize = 46.dp,
                shape = RoundedCornerShape(10.dp),
                backgroundColor = SurfaceIcon,
                iconSize = 20.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} • ${formatTimeMs(track.durationMs)}",
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = TextMuted,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 0.5.dp, color = BorderSheet)
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 310.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SheetActionRow(label = "Play Now", icon = AppVectors.PlayArrow, accent = true, onClick = onPlayNow)
            SheetActionRow(label = "Play Next", icon = AppVectors.PlaylistPlay, onClick = onPlayNext)
            SheetActionRow(label = "Add to Queue", icon = AppVectors.QueueMusic, onClick = onAddToQueue)
            SheetActionRow(label = "Add to Playlist", icon = AppVectors.PlaylistAdd, onClick = onAddToPlaylist)
            if (onToggleFavorite != null) {
                SheetActionRow(
                    label = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                    icon = if (isFavorite) AppVectors.Favorite else AppVectors.FavoriteBorder,
                    accent = isFavorite,
                    testTagName = "song_option_favorite",
                    onClick = onToggleFavorite
                )
            }
            SheetActionRow(label = "Share Audio", icon = AppVectors.Share, testTagName = "song_option_share", onClick = onShareTrack)
            SheetActionRow(label = "Export with Effects", icon = AppVectors.FileDownload, onClick = onExportTrack)
            SheetActionRow(label = "Track Info", icon = AppVectors.Info, onClick = onShowInfo)
            if (onHideTrack != null) {
                SheetActionRow(
                    label = "Hide from Library",
                    icon = AppVectors.VisibilityOff,
                    testTagName = "song_option_hide",
                    onClick = onHideTrack
                )
            }
            if (onRenameFile != null) {
                SheetActionRow(
                    label = "Rename File",
                    icon = AppVectors.EditRename,
                    testTagName = "song_option_rename",
                    onClick = onRenameFile
                )
            }
            if (onDeleteFile != null) {
                SheetActionRow(
                    label = "Delete File",
                    icon = AppVectors.DeleteOutline,
                    testTagName = "song_option_delete",
                    onClick = onDeleteFile
                )
            }
            if (onMoveUp != null) {
                SheetActionRow(
                    label = "Move Up",
                    icon = AppVectors.KeyboardArrowUp,
                    testTagName = "song_option_move_up",
                    onClick = onMoveUp
                )
            }
            if (onMoveDown != null) {
                SheetActionRow(
                    label = "Move Down",
                    icon = AppVectors.KeyboardArrowDown,
                    testTagName = "song_option_move_down",
                    onClick = onMoveDown
                )
            }
            if (onRemoveFromList != null) {
                SheetActionRow(
                    label = if (isInsidePlaylist) "Remove from Playlist" else "Remove from Library",
                    icon = AppVectors.DeleteOutline,
                    onClick = onRemoveFromList
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    label: String,
    icon: ImageVector,
    accent: Boolean = false,
    testTagName: String? = null,
    onClick: () -> Unit
) {
    val accentColors = LocalAppAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .premiumClickable(pressScale = 0.97f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (accent) accentColors.primary else TextSecondary,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = if (accent) FontWeight.Bold else FontWeight.Medium,
            fontSize = 14.sp,
            color = if (accent) accentColors.primary else TextPrimary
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
    val accent = LocalAppAccent.current
    var selectedFormat by remember { mutableStateOf(ExportFormat.M4A_AAC) }

    Dialog(onDismissRequest = { if (!isExporting) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceSheet)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Export with Effects",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = accent.primary
            )
            Text(
                text = track.title,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = TextPrimary,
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
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = TextMuted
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
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .premiumClickable(pressScale = 0.97f, onClick = onCancelExport)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel Export",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = TextPrimary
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
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) accent.primary else SurfaceIcon)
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
                                fontFamily = OutfitFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (active) accent.onPrimary else TextPrimary,
                                maxLines = 1,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = subtitle,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.5.sp,
                                color = if (active) accent.onPrimary.copy(alpha = 0.85f) else TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .premiumClickable(pressScale = 0.95f, onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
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
                            .testTag("confirm_export_button")
                            .premiumClickable(pressScale = 0.95f) {
                                onStartExport(selectedFormat)
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Export",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = accent.onPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RenameTrackDialog(
    title: String = "Rename Audio File",
    currentTitle: String,
    placeholder: String = "",
    onConfirmRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    var nameInput by remember(currentTitle) { mutableStateOf(currentTitle) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceSheet)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TextPrimary
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(SurfaceInput)
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                if (nameInput.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        fontFamily = InterFont,
                        fontSize = 14.sp,
                        color = TextMuted
                    )
                }
                BasicTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    cursorBrush = SolidColor(accent.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (nameInput.isNotBlank()) {
                                onConfirmRename(nameInput.trim())
                                onDismiss()
                            }
                        }
                    ),
                    textStyle = TextStyle(
                        fontFamily = InterFont,
                        fontSize = 14.sp,
                        color = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .premiumClickable(pressScale = 0.95f, onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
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
                        .premiumClickable(pressScale = 0.95f) {
                            if (nameInput.isNotBlank()) {
                                onConfirmRename(nameInput.trim())
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Save",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = accent.onPrimary
                    )
                }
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
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceSheet)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TextPrimary
            )
            Text(
                text = message,
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                color = TextMuted
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .premiumClickable(pressScale = 0.95f, onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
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
                        .background(AccentAppleRed)
                        .premiumClickable(pressScale = 0.95f) {
                            onConfirm()
                            onDismiss()
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = confirmLabel,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

private data class AudioTechMetadata(
    val sampleRateHz: Int? = null,
    val bitrateKbps: Int? = null,
    val channelCount: Int? = null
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

            AudioTechMetadata(
                sampleRateHz = sampleRate?.takeIf { it > 0 },
                bitrateKbps = bitrateBps?.takeIf { it > 0 }?.let { (it / 1000.0).roundToInt() },
                channelCount = channels?.takeIf { it > 0 }
            )
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceSheet)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Track Info",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = accent.primary
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InfoLine("Title", track.title)
                InfoLine("Artist", track.artist)
                InfoLine("Album", track.album)
                InfoLine("Folder", track.folderName)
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(SurfaceIcon)
                    .premiumClickable(pressScale = 0.97f, onClick = onDismiss)
                    .padding(vertical = 11.dp),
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
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontFamily = InterFont,
            fontSize = 12.5.sp,
            color = TextMuted
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = TextStyle(
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                color = TextPrimary,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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

