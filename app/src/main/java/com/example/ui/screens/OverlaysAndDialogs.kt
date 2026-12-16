package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.audio.EqPreset
import com.example.audio.EqualizerSettings
import com.example.data.AudioTrackItem
import com.example.data.ExportFormat
import com.example.data.LibraryTab
import com.example.data.PlaylistItem
import com.example.ui.MusicPlayerUiState
import com.example.ui.PlaylistSummary
import com.example.ui.components.AppVectors
import com.example.ui.components.CenterOriginSleekSlider
import com.example.ui.components.ResetCircleIcon
import com.example.ui.components.SharpIconButton
import com.example.ui.components.TrackArtworkBox
import com.example.ui.components.UnipolarSleekSlider
import com.example.ui.components.premiumClickable
import com.example.ui.theme.ActiveSubtextOnAccent
import com.example.ui.theme.BackdropColor
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderDrawer
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerColor
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.DragHandleColor
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SplashBg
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun SideDrawerContent(
    state: MusicPlayerUiState,
    onCloseDrawer: () -> Unit,
    onNavigateLibrary: () -> Unit,
    onNavigateFolders: () -> Unit,
    onNavigatePlaylists: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenRecorder: () -> Unit,
    onOpenAudioPicker: () -> Unit,
    onScanDeviceLibrary: () -> Unit,
    onAddMusicFolder: () -> Unit,
    onOpenHiddenTracks: () -> Unit,
    onToggleBackgroundPlayback: () -> Unit,
    onOpenFullSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    var dragDx by remember { mutableFloatStateOf(0f) }
    val drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 28.dp)

    Column(
        modifier = modifier
            .width(276.dp)
            .fillMaxHeight()
            .clip(drawerShape)
            .background(SurfaceDrawer)
            .border(width = 1.dp, color = BorderDrawer, shape = drawerShape)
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
            .padding(horizontal = 14.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 16.dp, start = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SplashBg)
                    .border(1.dp, BorderDrawer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo),
                    contentDescription = "Music Speed Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Music Speed",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.5.sp,
                    color = TextPrimary
                )
                Text(
                    text = state.currentTrack?.title ?: "Ready to play",
                    fontFamily = InterFont,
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
        DrawerItem(
            label = if (state.hiddenTracks.isEmpty()) "Hidden Songs" else "Hidden Songs (${state.hiddenTracks.size})",
            icon = AppVectors.Visibility,
            testTagName = "drawer_hidden_songs_button",
            onClick = {
                onCloseDrawer()
                onOpenHiddenTracks()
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(SurfaceDrawerItem)
                .border(1.dp, BorderSubtle, CircleShape)
                .testTag("drawer_background_playback_toggle")
                .premiumClickable(pressScale = 0.97f, onClick = onToggleBackgroundPlayback)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Background playback",
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = TextSecondary
            )
            Text(
                text = if (state.backgroundPlaybackEnabled) "ON" else "OFF",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = if (state.backgroundPlaybackEnabled) accent.primary else TextDim
            )
        }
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
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .background(if (selected) accent.primary else Color.Transparent)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .premiumClickable(pressScale = 0.965f, glowOnAccent = selected, onClick = onClick)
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
            fontFamily = InterFont,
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
                        .border(
                            width = 1.dp,
                            color = if (settings.enabled) accent.primary else BorderSubtle,
                            shape = CircleShape
                        )
                        .testTag("eq_toggle_button")
                        .premiumClickable(
                            pressScale = 0.94f,
                            glowOnAccent = settings.enabled
                        ) { onUpdateSettings(settings.copy(enabled = !settings.enabled)) }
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
                val activePreset = matches && settings.enabled
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (activePreset) accent.primary else SurfaceIcon)
                        .border(
                            width = 1.dp,
                            color = if (activePreset) accent.primary else BorderSubtle,
                            shape = CircleShape
                        )
                        .testTag("eq_preset_${preset.name.lowercase()}")
                        .premiumClickable(
                            pressScale = 0.94f,
                            glowOnAccent = activePreset
                        ) { onSelectPreset(preset) }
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
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
            }
            if (remainingSec > 0) {
                Text(
                    text = "Playback stops automatically in ${formatTimeSec(remainingSec)}",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = accent.primary
                )
            } else {
                Text(
                    text = "Automatically pause playback after a duration",
                    fontFamily = InterFont,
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
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .background(if (active) accent.primary else SurfaceIcon)
                                .border(1.dp, if (active) accent.primary else BorderSubtle, CircleShape)
                                .premiumClickable(pressScale = 0.94f, glowOnAccent = active) {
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
                                    .premiumClickable(pressScale = 0.94f, glowOnAccent = true) {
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
    val keyedQueue = remember(state.queue) {
        val counts = HashMap<String, Int>(state.queue.size)
        state.queue.map { track ->
            val occ = (counts[track.id] ?: 0) + 1
            counts[track.id] = occ
            "${track.id}#$occ" to track
        }
    }
    BottomSheetContainer(onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Up Next Queue",
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
                if (state.queue.isNotEmpty()) {
                    Text(
                        text = "${state.queue.size} tracks",
                        fontFamily = InterFont,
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
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .testTag("clear_queue_button")
                            .premiumClickable(pressScale = 0.94f, onClick = onClearQueue)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Clear",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(accent.primary)
                        .premiumClickable(pressScale = 0.94f, glowOnAccent = true, onClick = onLoadAudioClick)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+ Load Audio",
                        fontFamily = InterFont,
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
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = TextMuted,
                modifier = Modifier.padding(vertical = 20.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(keyedQueue, key = { _, pair -> pair.first }) { idx, (_, track) ->
                    val active = idx == state.currentQueueIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(if (active) accent.primary else SurfaceDrawerItem)
                            .premiumClickable(pressScale = 0.97f, glowOnAccent = active) {
                                onSelectQueueIndex(idx)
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
                                    text = "${idx + 1}",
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
                            albumArtUri = track.albumArtUri,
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
                trackUri = track.uri,
                iconTint = accent.primary,
                boxSize = 42.dp,
                shape = CircleShape,
                backgroundColor = SurfaceIcon,
                iconSize = 18.dp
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
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .premiumClickable(pressScale = 0.97f, glowOnAccent = accent, onClick = onClick)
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
    reverbPreset: com.example.audio.ReverbPreset,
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
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) accent.primary else SurfaceIcon)
                                .premiumClickable(pressScale = 0.95f, glowOnAccent = active) {
                                    selectedFormat = fmt
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = fmt.label,
                                fontFamily = InterFont,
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
                            .premiumClickable(pressScale = 0.95f, glowOnAccent = true) {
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
                    .border(1.dp, BorderSubtle, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                BasicTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    cursorBrush = SolidColor(accent.primary),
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
                        .premiumClickable(pressScale = 0.95f, glowOnAccent = true) {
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
                        .background(accent.primary)
                        .premiumClickable(pressScale = 0.95f, glowOnAccent = true) {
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
            fontFamily = OutfitFont,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isRecording) "Recording voice or instrument..." else "Record audio to change speed & pitch instantly.",
            fontFamily = InterFont,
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
                    fontFamily = OutfitFont,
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
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(SurfaceIcon)
                    .border(1.dp, BorderSubtle, CircleShape)
                    .premiumClickable(pressScale = 0.96f, onClick = onCancel)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isRecording) "Discard" else "Close",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = TextSecondary
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(accent.primary)
                    .premiumClickable(pressScale = 0.96f, glowOnAccent = true) {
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
                        fontFamily = InterFont,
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
                fontFamily = OutfitFont,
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
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .premiumClickable(pressScale = 0.97f) {
                                    onSelectPlaylist(pl)
                                    onDismiss()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = pl.name,
                                fontFamily = OutfitFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = "${summary.validTrackCount} songs",
                                fontFamily = InterFont,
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
                    textStyle = TextStyle(
                        fontFamily = InterFont,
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
                        .premiumClickable(pressScale = 0.95f, glowOnAccent = true) {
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
                val uri = Uri.parse(track.uri)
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
                    val uri = Uri.parse(track.uri)
                    if (uri.scheme == "file" && uri.path != null) {
                        retriever.setDataSource(uri.path!!)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
                    if (bitrateBps == null) {
                        bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                            ?.toIntOrNull()
                    }
                    if (sampleRate == null) {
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
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceSheet)
                .border(1.dp, BorderSheet, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Track Info",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = accent.primary
            )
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
            if (track.mimeType.isNotBlank()) InfoLine("Format", track.mimeType)
            if (track.sizeBytes > 0L) {
                val mb = track.sizeBytes / (1024f * 1024f)
                InfoLine("Size", String.format(Locale.US, "%.2f MB", mb))
            }
            val locationDisplay = remember(track.uri) {
                val parsed = Uri.parse(track.uri)
                when (parsed.scheme) {
                    "file" -> parsed.path?.let { File(it).parent ?: it } ?: track.uri
                    else -> parsed.lastPathSegment ?: track.folderName
                }
            }
            InfoLine("Source", locationDisplay)
            Spacer(modifier = Modifier.height(6.dp))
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

/**
 * Flush bottom-attached sheet container (#16191F, rounded-t-[26dp]) with uninterrupted single-gesture swipe-down dismissal.
 */
@Composable
private fun BottomSheetContainer(
    allowSwipeDismiss: Boolean = true,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    var measuredSheetHeightPx by remember { mutableFloatStateOf(900f) }
    var liveDragOffsetPx by remember { mutableFloatStateOf(0f) }
    var isUserDragging by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }

    val sheetOffsetAnim = remember { Animatable(600f) }
    val backdropAlphaAnim = remember { Animatable(0f) }

    val enterEasing = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val minDismissThresholdPx = with(density) { 86.dp.toPx() }
    val minFlingVelocityPx = with(density) { 360.dp.toPx() }

    LaunchedEffect(Unit) {
        launch {
            sheetOffsetAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 240, easing = enterEasing)
            )
        }
        launch {
            backdropAlphaAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200)
            )
        }
    }

    fun dismissSmoothly() {
        if (isClosing) return
        isClosing = true
        val startOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
        isUserDragging = false
        val targetExitPx = (measuredSheetHeightPx + 140f).coerceAtLeast(startOffset + 320f)
        scope.launch {
            sheetOffsetAnim.snapTo(startOffset.coerceAtLeast(0f))
            launch {
                backdropAlphaAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 175)
                )
            }
            sheetOffsetAnim.animateTo(
                targetValue = targetExitPx,
                animationSpec = tween(durationMillis = 190, easing = FastOutLinearInEasing)
            )
            currentOnDismiss()
        }
    }

    fun snapBackSmoothly() {
        if (isClosing) return
        val startOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
        isUserDragging = false
        liveDragOffsetPx = 0f
        scope.launch {
            sheetOffsetAnim.snapTo(startOffset.coerceAtLeast(0f))
            sheetOffsetAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    fun settleDrag(velocityY: Float = 0f) {
        if (isClosing) return
        val currentOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
        val threshold = min(minDismissThresholdPx, measuredSheetHeightPx * 0.22f).coerceAtLeast(48f)
        if (allowSwipeDismiss && (velocityY > minFlingVelocityPx || currentOffset > threshold)) {
            dismissSmoothly()
        } else {
            snapBackSmoothly()
        }
    }

    val sheetNestedScroll = remember(allowSwipeDismiss) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (allowSwipeDismiss && !isClosing && source == NestedScrollSource.UserInput) {
                    val activeOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                    if (activeOffset > 0f && available.y < 0f) {
                        isUserDragging = true
                        val next = (activeOffset + available.y).coerceAtLeast(0f)
                        val consumedY = next - activeOffset
                        liveDragOffsetPx = next
                        return Offset(0f, consumedY)
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (allowSwipeDismiss && !isClosing && source == NestedScrollSource.UserInput && available.y > 0f) {
                    val base = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                    isUserDragging = true
                    liveDragOffsetPx = (base + available.y).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val activeOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                if (allowSwipeDismiss && !isClosing && activeOffset > 0f) {
                    settleDrag(velocityY = available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val activeOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                if (!isClosing && activeOffset > 0f) {
                    settleDrag(velocityY = available.y)
                }
                return Velocity.Zero
            }
        }
    }

    val displayedOffsetY = (if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value).coerceAtLeast(0f)
    val dragAlphaFactor = (1f - (displayedOffsetY / measuredSheetHeightPx.coerceAtLeast(1f)) * 0.65f)
        .coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackdropColor.copy(alpha = 0.85f * backdropAlphaAnim.value * dragAlphaFactor))
            .clickable { dismissSmoothly() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { sz ->
                    if (sz.height > 0) {
                        measuredSheetHeightPx = sz.height.toFloat()
                    }
                }
                .graphicsLayer {
                    translationY = displayedOffsetY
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
                            onDragStart = {
                                if (!isClosing) {
                                    liveDragOffsetPx = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                                    isUserDragging = true
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (!isClosing) {
                                    val next = (liveDragOffsetPx + dragAmount).coerceAtLeast(0f)
                                    if (next > 0f || dragAmount > 0f) {
                                        change.consume()
                                        isUserDragging = true
                                        liveDragOffsetPx = next
                                    }
                                }
                            },
                            onDragEnd = { settleDrag(velocityY = 0f) },
                            onDragCancel = { settleDrag(velocityY = 0f) }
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
                            .premiumClickable(pressScale = 0.95f, glowOnAccent = true) {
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
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
