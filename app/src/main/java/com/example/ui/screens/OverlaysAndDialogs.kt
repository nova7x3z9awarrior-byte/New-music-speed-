package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.audio.EqPreset
import com.example.audio.EqualizerAudioProcessor
import com.example.audio.EqualizerSettings
import com.example.audio.ReverbPreset
import com.example.data.AudioTrackItem
import com.example.data.ExportFormat
import com.example.data.LibraryTab
import com.example.data.PlaylistItem
import com.example.ui.MusicPlayerUiState
import com.example.ui.PlaylistSummary
import com.example.ui.components.AppVectors
import com.example.ui.components.CenterOriginSleekSlider
import com.example.ui.components.MusicNoteBoxIcon
import com.example.ui.components.ResetCircleIcon
import com.example.ui.components.SharpIconButton
import com.example.ui.components.TrackArtworkBox
import com.example.ui.components.UnipolarSleekSlider
import com.example.ui.theme.ActiveSubtextOnAccent
import com.example.ui.theme.BackdropColor
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderDrawer
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerColor
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.DragHandleColor
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.PlusJakartaSansFont
import com.example.ui.theme.SurfaceArtInactive
import com.example.ui.theme.SurfaceDrawer
import com.example.ui.theme.SurfaceDrawerItem
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.SurfaceToast
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextLightGray
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextSubtle
import com.example.ui.theme.ToastBorder
import com.example.ui.theme.TrackBg
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SideDrawerContent(
    state: MusicPlayerUiState,
    onCloseDrawer: () -> Unit,
    onNavigateLibrary: () -> Unit,
    onNavigateFolders: () -> Unit,
    onNavigatePlaylists: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenRecorder: () -> Unit,
    onOpenAudioPicker: () -> Unit,
    onScanDeviceLibrary: () -> Unit,
    onAddMusicFolder: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenFullSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    var dragDx by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .width(274.dp)
            .fillMaxHeight()
            .background(SurfaceDrawer)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawLine(
                    color = BorderDrawer,
                    start = Offset(size.width - stroke / 2f, 0f),
                    end = Offset(size.width - stroke / 2f, size.height),
                    strokeWidth = stroke
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragDx = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragDx += dragAmount
                        if (dragDx < -50f) {
                            onCloseDrawer()
                        }
                    }
                )
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 18.dp, start = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.primary),
                contentAlignment = Alignment.Center
            ) {
                MusicNoteBoxIcon(color = BgMain, size = 22.dp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Music Speed",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
                Text(
                    text = state.currentTrack?.title ?: "Ready to play",
                    fontFamily = PlusJakartaSansFont,
                    fontSize = 12.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = BorderDrawer)
        Spacer(modifier = Modifier.height(10.dp))

        val inMainLibraryTab = state.activeTab == LibraryTab.SONGS ||
            state.activeTab == LibraryTab.ALBUMS ||
            state.activeTab == LibraryTab.ARTISTS

        DrawerItem(
            label = "Library",
            icon = AppVectors.LibraryMusic,
            selected = inMainLibraryTab,
            onClick = {
                onCloseDrawer()
                onNavigateLibrary()
            }
        )
        DrawerItem(
            label = "Folders",
            icon = AppVectors.Folder,
            selected = state.activeTab == LibraryTab.OTHER,
            onClick = {
                onCloseDrawer()
                onNavigateFolders()
            }
        )
        DrawerItem(
            label = "Playlists",
            icon = AppVectors.PlaylistPlay,
            selected = state.activeTab == LibraryTab.PLAYLISTS,
            onClick = {
                onCloseDrawer()
                onNavigatePlaylists()
            }
        )
        DrawerItem(
            label = "Now Playing",
            icon = AppVectors.PlayArrow,
            onClick = {
                onCloseDrawer()
                onOpenNowPlaying()
            }
        )
        DrawerItem(
            label = if (state.equalizer.enabled) "Equalizer (ON)" else "Equalizer",
            icon = AppVectors.TuneEqualizer,
            testTagName = "drawer_equalizer_button",
            onClick = {
                onCloseDrawer()
                onOpenEqualizer()
            }
        )
        DrawerItem(
            label = "Audio Recorder",
            icon = AppVectors.Mic,
            onClick = {
                onCloseDrawer()
                onOpenRecorder()
            }
        )
        DrawerItem(
            label = "Audio Picker",
            icon = AppVectors.AudioFile,
            onClick = {
                onCloseDrawer()
                onOpenAudioPicker()
            }
        )
        DrawerItem(
            label = "Scan Device Library",
            icon = AppVectors.Refresh,
            onClick = {
                onCloseDrawer()
                onScanDeviceLibrary()
            }
        )
        DrawerItem(
            label = "Add Music Folder",
            icon = AppVectors.CreateNewFolder,
            onClick = {
                onCloseDrawer()
                onAddMusicFolder()
            }
        )

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(thickness = 1.dp, color = BorderDrawer)
        Spacer(modifier = Modifier.height(8.dp))

        DrawerItem(
            label = "Settings",
            icon = AppVectors.Settings,
            testTagName = "drawer_settings_button",
            onClick = {
                onCloseDrawer()
                onOpenFullSettings()
            }
        )

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (state.backgroundPlaybackEnabled) {
                "Background playback: ON"
            } else {
                "Background playback: OFF (stops on close)"
            },
            fontFamily = PlusJakartaSansFont,
            fontSize = 11.5.sp,
            color = if (state.backgroundPlaybackEnabled) accent.primary else TextDim,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    selected: Boolean = false,
    testTagName: String? = null,
    onClick: () -> Unit
) {
    val accent = LocalAppAccent.current
    val contentColor = if (selected) BgMain else TextSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(CircleShape)
            .background(if (selected) accent.primary else Color.Transparent)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            fontFamily = PlusJakartaSansFont,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 14.sp,
            color = contentColor
        )
    }
}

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
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
                Text(
                    text = if (settings.enabled) "Active • Studio Parametric Biquad" else "Bypassed (Tap ON to activate)",
                    fontFamily = PlusJakartaSansFont,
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
                        .clip(CircleShape)
                        .background(if (settings.enabled) accent.primary else SurfaceIcon)
                        .border(
                            width = 1.dp,
                            color = if (settings.enabled) accent.primary else BorderSubtle,
                            shape = CircleShape
                        )
                        .testTag("eq_toggle_button")
                        .clickable { onUpdateSettings(settings.copy(enabled = !settings.enabled)) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = if (settings.enabled) "ON" else "OFF",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (settings.enabled) BgMain else TextSecondary
                    )
                }
                SharpIconButton(
                    onClick = onReset,
                    contentDescriptionText = "Reset Equalizer",
                    testTagName = "eq_reset_button",
                    touchSize = 44.dp,
                    visualCircleSize = 32.dp
                ) {
                    ResetCircleIcon(color = TextLightGray, size = 15.dp)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Presets Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            EqPreset.entries.forEach { preset ->
                val matches = bands.zip(preset.bandGainsDb).all { (a, b) -> abs(a - b) < 0.25f } &&
                    abs(settings.bassBoostDb - preset.bassBoostDb) < 0.25f
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (matches && settings.enabled) accent.primary else SurfaceIcon)
                        .border(
                            width = 1.dp,
                            color = if (matches && settings.enabled) accent.primary else BorderSubtle,
                            shape = CircleShape
                        )
                        .testTag("eq_preset_${preset.name.lowercase()}")
                        .clickable { onSelectPreset(preset) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = preset.label,
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = if (matches && settings.enabled) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (matches && settings.enabled) BgMain else TextSecondary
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
                        fontFamily = PlusJakartaSansFont,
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
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (abs(gainDb) >= 0.25f) accent.primary else TextMuted,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier.width(56.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
            Spacer(modifier = Modifier.height(4.dp))

            // Bass Boost Slider (0 .. +9 dB)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bass+",
                    fontFamily = PlusJakartaSansFont,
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
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = if (settings.bassBoostDb >= 0.25f) accent.primary else TextMuted,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.width(56.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
            }

            // Preamp Slider (-12 .. +6 dB)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Preamp",
                    fontFamily = PlusJakartaSansFont,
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
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = if (abs(settings.preampDb) >= 0.25f) accent.primary else TextMuted,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.width(56.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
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
fun SleepTimerDialog(
    remainingSec: Int,
    selectedMinutes: Int,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    val options = listOf(0 to "Off", 5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "60 min")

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
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
            }
            if (remainingSec > 0) {
                Text(
                    text = "Playback stops automatically in ${formatTimeSec(remainingSec)}",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = accent.primary
                )
            } else {
                Text(
                    text = "Automatically pause playback after a duration",
                    fontFamily = PlusJakartaSansFont,
                    fontSize = 12.5.sp,
                    color = TextMuted
                )
            }
            options.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { (minutes, label) ->
                        val active = minutes == selectedMinutes && (minutes == 0 && remainingSec == 0 || minutes > 0 && remainingSec > 0)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (active) accent.primary else SurfaceIcon)
                                .border(1.dp, if (active) accent.primary else BorderSubtle, CircleShape)
                                .clickable {
                                    onSelectMinutes(minutes)
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = PlusJakartaSansFont,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.5.sp,
                                color = if (active) BgMain else TextSecondary
                            )
                        }
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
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
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
                if (hiddenTracks.isNotEmpty()) {
                    Text(
                        text = "Restore All",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = accent.primary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                onRestoreAll()
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (hiddenTracks.isEmpty()) {
                Text(
                    text = "No songs are currently hidden. Use \"Hide from Library\" in any song's 3-dot menu to hide tracks you don't want in your library.",
                    fontFamily = PlusJakartaSansFont,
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
                                    fontFamily = PlusJakartaSansFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    fontFamily = PlusJakartaSansFont,
                                    fontSize = 11.sp,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(accent.primary)
                                    .clickable { onRestoreTrack(track.id) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Restore",
                                    fontFamily = PlusJakartaSansFont,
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
                    .clip(CircleShape)
                    .background(SurfaceIcon)
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Close",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
fun QueueBottomSheet(
    state: MusicPlayerUiState,
    onSelectQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onLoadAudioClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    BottomSheetContainer(onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Up Next Queue",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
                if (state.queue.isNotEmpty()) {
                    Text(
                        text = "${state.queue.size} tracks",
                        fontFamily = PlusJakartaSansFont,
                        fontSize = 11.5.sp,
                        color = TextMuted
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.queue.isNotEmpty()) {
                    Text(
                        text = "Clear",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = TextMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .testTag("clear_queue_button")
                            .clickable(onClick = onClearQueue)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.primary)
                        .clickable(onClick = onLoadAudioClick)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "+ Load Audio",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = BgMain
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (state.queue.isEmpty()) {
            Text(
                text = "Queue is empty. Tap + Load Audio or select a song from Library.",
                fontFamily = PlusJakartaSansFont,
                fontSize = 13.sp,
                color = TextMuted,
                modifier = Modifier.padding(vertical = 20.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(state.queue) { idx, track ->
                    val active = idx == state.currentQueueIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(if (active) accent.primary else SurfaceDrawerItem)
                            .clickable {
                                onSelectQueueIndex(idx)
                                onDismiss()
                            }
                            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (active) "▶" else "${idx + 1}",
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (active) BgMain else TextMuted,
                            modifier = Modifier.width(22.dp)
                        )
                        TrackArtworkBox(
                            albumArtUri = track.albumArtUri,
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
                                fontFamily = PlusJakartaSansFont,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = if (active) BgMain else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatTimeMs(track.durationMs),
                                style = TextStyle(
                                    fontFamily = PlusJakartaSansFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    color = if (active) ActiveSubtextOnAccent else TextMuted,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                        if (idx > 0) {
                            SharpIconButton(
                                onClick = { onMoveQueueItem(idx, idx - 1) },
                                contentDescriptionText = "Move ${track.title} up",
                                testTagName = "queue_up_$idx",
                                touchSize = 48.dp
                            ) {
                                Icon(
                                    imageVector = AppVectors.KeyboardArrowUp,
                                    contentDescription = null,
                                    tint = if (active) BgMain else TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (idx < state.queue.lastIndex) {
                            SharpIconButton(
                                onClick = { onMoveQueueItem(idx, idx + 1) },
                                contentDescriptionText = "Move ${track.title} down",
                                testTagName = "queue_down_$idx",
                                touchSize = 48.dp
                            ) {
                                Icon(
                                    imageVector = AppVectors.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = if (active) BgMain else TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        SharpIconButton(
                            onClick = { onRemoveQueueIndex(idx) },
                            contentDescriptionText = "Remove ${track.title} from queue",
                            testTagName = "queue_remove_$idx",
                            touchSize = 48.dp
                        ) {
                            Icon(
                                imageVector = AppVectors.Close,
                                contentDescription = null,
                                tint = if (active) BgMain else TextSubtle,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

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
    onExportTrack: () -> Unit,
    onShareTrack: () -> Unit,
    onShowInfo: () -> Unit,
    onHideTrack: (() -> Unit)?,
    onRenameFile: (() -> Unit)?,
    onDeleteFile: (() -> Unit)?,
    onRemoveFromList: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    BottomSheetContainer(onDismiss = onDismiss) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TrackArtworkBox(
                albumArtUri = track.albumArtUri,
                iconTint = accent.primary,
                boxSize = 42.dp,
                shape = CircleShape,
                backgroundColor = SurfaceIcon,
                iconSize = 18.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} • ${formatTimeMs(track.durationMs)}",
                    fontFamily = PlusJakartaSansFont,
                    fontSize = 12.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = BorderSheet)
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
                    label = if (track.isRecorded) "Rename Recording" else "Rename File",
                    icon = AppVectors.EditRename,
                    onClick = onRenameFile
                )
            }
            if (onDeleteFile != null) {
                SheetActionRow(
                    label = if (track.isRecorded) "Delete Recording" else "Delete Exported File",
                    icon = AppVectors.DeleteOutline,
                    onClick = onDeleteFile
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
            .clip(CircleShape)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .clickable(onClick = onClick)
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
            fontFamily = PlusJakartaSansFont,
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
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceSheet)
                .border(1.dp, BorderSheet, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Export with Effects",
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = accent.primary
            )
            Text(
                text = track.title,
                fontFamily = PlusJakartaSansFont,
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
                fontFamily = PlusJakartaSansFont,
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
                        fontFamily = PlusJakartaSansFont,
                        fontSize = 12.5.sp,
                        color = TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .clickable(onClick = onCancelExport)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel Export",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = TextPrimary
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportFormat.entries.forEach { fmt ->
                        val active = fmt == selectedFormat
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) accent.primary else SurfaceIcon)
                                .clickable { selectedFormat = fmt }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = fmt.label,
                                fontFamily = PlusJakartaSansFont,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp,
                                color = if (active) BgMain else TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = "Cancel",
                        fontFamily = PlusJakartaSansFont,
                        fontSize = 13.5.sp,
                        color = TextMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accent.primary)
                            .testTag("confirm_export_button")
                            .clickable { onStartExport(selectedFormat) }
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "Export",
                            fontFamily = PlusJakartaSansFont,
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

@Composable
fun RenameTrackDialog(
    title: String = "Rename Audio File",
    currentTitle: String,
    onConfirmRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    var nameInput by remember(currentTitle) { mutableStateOf(currentTitle) }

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
                text = title,
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TextPrimary
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(SurfaceInput)
                    .border(1.dp, BorderSubtle, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                BasicTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    cursorBrush = SolidColor(accent.primary),
                    textStyle = TextStyle(
                        fontFamily = PlusJakartaSansFont,
                        fontSize = 14.sp,
                        color = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "Cancel",
                    fontFamily = PlusJakartaSansFont,
                    fontSize = 13.5.sp,
                    color = TextMuted,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.primary)
                        .clickable {
                            if (nameInput.isNotBlank()) {
                                onConfirmRename(nameInput.trim())
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "Save",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = BgMain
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
            Text(
                text = title,
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TextPrimary
            )
            Text(
                text = message,
                fontFamily = PlusJakartaSansFont,
                fontSize = 13.5.sp,
                color = TextMuted
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "Cancel",
                    fontFamily = PlusJakartaSansFont,
                    fontSize = 13.5.sp,
                    color = TextMuted,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.primary)
                        .clickable {
                            onConfirm()
                            onDismiss()
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = confirmLabel,
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = BgMain
                    )
                }
            }
        }
    }
}

@Composable
fun AudioRecorderBottomSheet(
    isRecording: Boolean,
    recordingSeconds: Int,
    amplitude: Float,
    onStartRecord: () -> Unit,
    onStopAndSave: () -> Unit,
    onCancel: () -> Unit
) {
    val accent = LocalAppAccent.current
    BottomSheetContainer(
        allowSwipeDismiss = !isRecording,
        onDismiss = {
            if (!isRecording) onCancel()
        }
    ) {
        Text(
            text = "Audio Recorder",
            fontFamily = PlusJakartaSansFont,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isRecording) "Recording voice or instrument..." else "Record audio to change speed & pitch instantly.",
            fontFamily = PlusJakartaSansFont,
            fontSize = 13.sp,
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(CircleShape)
                .background(SurfaceInput)
                .border(1.dp, BorderSubtle, CircleShape)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTimeSec(recordingSeconds),
                style = TextStyle(
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = if (isRecording) accent.primary else TextSecondary,
                    fontFeatureSettings = "tnum"
                )
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0 until 14) {
                    val threshold = (i + 1) / 14f
                    val lit = isRecording && amplitude >= threshold * 0.7f
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(if (lit) 22.dp else 10.dp)
                            .clip(CircleShape)
                            .background(if (lit) accent.primary else TrackBg)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(SurfaceIcon)
                    .border(1.dp, BorderSubtle, CircleShape)
                    .clickable(onClick = onCancel)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isRecording) "Discard" else "Close",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = TextSecondary
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(accent.primary)
                    .clickable {
                        if (isRecording) onStopAndSave() else onStartRecord()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isRecording) AppVectors.Stop else AppVectors.Mic,
                        contentDescription = null,
                        tint = BgMain,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isRecording) "Stop & Save" else "Record",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = BgMain
                    )
                }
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

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceSheet)
                .border(1.dp, BorderSheet, RoundedCornerShape(22.dp))
                .padding(20.dp)
        ) {
            Text(
                text = if (targetTrack != null) "Add to Playlist" else "Create Playlist",
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TextPrimary
            )
            if (targetTrack != null && playlistSummaries.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .heightIn(max = 180.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    playlistSummaries.forEach { summary ->
                        val pl = summary.playlist
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .clickable {
                                    onSelectPlaylist(pl)
                                    onDismiss()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = pl.name,
                                fontFamily = PlusJakartaSansFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = "${summary.validTrackCount} songs",
                                fontFamily = PlusJakartaSansFont,
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(thickness = 1.dp, color = DividerColor)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(SurfaceInput)
                    .border(1.dp, BorderSubtle, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                if (nameInput.isEmpty()) {
                    Text(
                        text = "New playlist name...",
                        fontFamily = PlusJakartaSansFont,
                        fontSize = 14.sp,
                        color = TextDim
                    )
                }
                BasicTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    cursorBrush = SolidColor(accent.primary),
                    textStyle = TextStyle(
                        fontFamily = PlusJakartaSansFont,
                        fontSize = 14.sp,
                        color = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Cancel",
                    fontFamily = PlusJakartaSansFont,
                    fontSize = 13.5.sp,
                    color = TextMuted,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accent.primary)
                        .clickable {
                            if (nameInput.isNotBlank()) {
                                onCreatePlaylist(nameInput.trim())
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "Create",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = BgMain
                    )
                }
            }
        }
    }
}

@Composable
fun TrackInfoDialog(
    track: AudioTrackItem,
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Track Info",
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = accent.primary
            )
            InfoLine("Title", track.title)
            InfoLine("Artist", track.artist)
            InfoLine("Album", track.album)
            InfoLine("Folder", track.folderName)
            InfoLine("Duration", formatTimeMs(track.durationMs))
            if (track.mimeType.isNotBlank()) InfoLine("Format", track.mimeType)
            if (track.sizeBytes > 0L) {
                val mb = track.sizeBytes / (1024f * 1024f)
                InfoLine("Size", String.format(Locale.US, "%.2f MB", mb))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(SurfaceIcon)
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Close",
                    fontFamily = PlusJakartaSansFont,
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
            fontFamily = PlusJakartaSansFont,
            fontSize = 12.5.sp,
            color = TextMuted
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            fontFamily = PlusJakartaSansFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.5.sp,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Flush bottom-attached sheet container (#16191F, rounded-t-[26dp]) with interactive vertical swipe-down to dismiss.
 */
@Composable
private fun BottomSheetContainer(
    allowSwipeDismiss: Boolean = true,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val sheetOffsetY = remember { Animatable(240f) }
    val backdropAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            sheetOffsetY.animateTo(0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        }
        launch {
            backdropAlpha.animateTo(1f, animationSpec = spring(stiffness = Spring.StiffnessMedium))
        }
    }

    fun finishDrag() {
        scope.launch {
            if (allowSwipeDismiss && sheetOffsetY.value > 110f) {
                sheetOffsetY.animateTo(600f, animationSpec = spring(stiffness = Spring.StiffnessMedium))
                currentOnDismiss()
            } else {
                sheetOffsetY.animateTo(0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            }
        }
    }

    val sheetNestedScroll = remember(allowSwipeDismiss) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (allowSwipeDismiss && source == NestedScrollSource.UserInput && sheetOffsetY.value > 0f && available.y < 0f) {
                    val consumedY = available.y.coerceAtLeast(-sheetOffsetY.value)
                    scope.launch { sheetOffsetY.snapTo((sheetOffsetY.value + consumedY).coerceAtLeast(0f)) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (allowSwipeDismiss && source == NestedScrollSource.UserInput && available.y > 0f) {
                    scope.launch { sheetOffsetY.snapTo((sheetOffsetY.value + available.y).coerceAtLeast(0f)) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (allowSwipeDismiss && sheetOffsetY.value > 0f) {
                    if (available.y > 900f || sheetOffsetY.value > 110f) {
                        sheetOffsetY.animateTo(600f, animationSpec = spring(stiffness = Spring.StiffnessMedium))
                        currentOnDismiss()
                    } else {
                        sheetOffsetY.animateTo(0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                    }
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (sheetOffsetY.value > 0f) {
                    finishDrag()
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackdropColor.copy(alpha = 0.85f * backdropAlpha.value))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = sheetOffsetY.value.coerceAtLeast(0f)
                }
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(SurfaceSheet)
                .border(
                    width = 1.dp,
                    color = BorderSheet,
                    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                )
                .nestedScroll(sheetNestedScroll)
                .pointerInput(allowSwipeDismiss) {
                    if (allowSwipeDismiss) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                val next = (sheetOffsetY.value + dragAmount).coerceAtLeast(0f)
                                if (next > 0f || dragAmount > 0f) {
                                    change.consume()
                                    scope.launch { sheetOffsetY.snapTo(next) }
                                }
                            },
                            onDragEnd = { finishDrag() },
                            onDragCancel = { finishDrag() }
                        )
                    }
                }
                .clickable(enabled = false) {}
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(DragHandleColor)
                    .align(Alignment.CenterHorizontally)
            )
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
fun FloatingToastBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 60.dp)
            .clip(CircleShape)
            .background(SurfaceToast)
            .border(1.dp, ToastBorder, CircleShape)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = message,
            fontFamily = PlusJakartaSansFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
