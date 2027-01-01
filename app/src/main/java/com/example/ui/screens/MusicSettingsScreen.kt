package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.music.audio.DspQualityMode
import com.example.music.ui.MusicPlayerViewModel
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.InterFamily
import com.example.ui.theme.NexaBackChevronIcon
import com.example.ui.theme.NexaTheme
import com.example.ui.theme.OutfitFamily
import com.example.ui.theme.ThemeMode
import java.util.Locale
import kotlin.math.abs

private enum class StandaloneSettingsPicker {
    THEME_MODE,
    ACCENT_COLOR,
    CROSSFADE,
    AUDIO_QUALITY,
    SLIDER_THICKNESS,
    SEEK_STEP,
    PITCH_STEP,
    MIN_DURATION
}

private val CrossfadeOptions = listOf(0, 1, 2, 3, 5, 7, 10)
private val SliderThicknessOptions = listOf(4f, 6f, 8f)
private val SeekStepOptions = listOf(1, 3, 5, 10)
private val PitchStepOptions = listOf(0.05f, 0.10f, 0.25f, 0.50f, 1.00f)
private val MinDurationOptions = listOf(0, 1, 5, 15, 30)

private fun formatSliderThickness(dp: Float): String = when {
    dp <= 4.5f -> "Thin (4 dp)"
    dp <= 6.5f -> "Medium (6 dp)"
    else -> "Thick (8 dp)"
}

private fun formatPitchStep(step: Float): String =
    String.format(Locale.US, "%.2f st", step)

private fun formatMinDuration(sec: Int): String =
    if (sec <= 0) "Show all" else "${sec}s"

@Composable
fun MusicSettingsScreen(
    musicViewModel: MusicPlayerViewModel,
    themeMode: ThemeMode,
    accentPreset: AccentPreset,
    speedChangerEnabled: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAccentPresetChange: (AccentPreset) -> Unit,
    onSpeedChangerEnabledChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = NexaTheme.colors
    val accentColor = palette.accent
    val musicState by musicViewModel.uiState.collectAsStateWithLifecycle()
    var activePicker by remember { mutableStateOf<StandaloneSettingsPicker?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val requestNotificationIfNeeded = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    BackHandler {
        if (activePicker != null) {
            activePicker = null
        } else {
            onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgPlain),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header bar matching Neo-x Settings screen
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = onBack
                        )
                        .testTag("music_settings_back_button"),
                    contentAlignment = Alignment.Center
                ) {
                    NexaBackChevronIcon(
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.music_settings_title),
                    fontFamily = OutfitFamily,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                // Display & Interface
                item { SettingsSectionHeader(stringResource(R.string.settings_section_display)) }
                item {
                    SettingsPickerRow(
                        icon = Icons.Rounded.Brightness6,
                        title = "Theme",
                        subtitle = "Choose light, dark, or match your system",
                        value = themeMode.label,
                        accentColor = accentColor,
                        onClick = { activePicker = StandaloneSettingsPicker.THEME_MODE },
                        testTag = "setting_theme_mode"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsPickerRow(
                        icon = Icons.Rounded.Palette,
                        title = "Accent color",
                        subtitle = "Highlight color for tabs, buttons, and sliders",
                        value = accentPreset.label,
                        accentColor = accentColor,
                        swatchColor = accentPreset.color,
                        onClick = { activePicker = StandaloneSettingsPicker.ACCENT_COLOR },
                        testTag = "setting_accent_color"
                    )
                }

                // Music Player
                item { SettingsSectionHeader(stringResource(R.string.settings_section_music_player)) }
                item {
                    SettingsToggleRow(
                        icon = Icons.Rounded.MusicNote,
                        title = stringResource(R.string.music_setting_bg_playback),
                        subtitle = stringResource(R.string.music_setting_bg_playback_sub),
                        checked = musicState.backgroundPlaybackEnabled,
                        accentColor = accentColor,
                        onCheckedChange = { wantOn ->
                            musicViewModel.setBackgroundPlaybackEnabled(wantOn)
                            if (wantOn) requestNotificationIfNeeded()
                        },
                        testTag = "setting_music_bg_playback_toggle"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Headset,
                        title = stringResource(R.string.music_setting_unplug),
                        subtitle = stringResource(R.string.music_setting_unplug_sub),
                        checked = musicState.pauseOnHeadsetUnplug,
                        accentColor = accentColor,
                        onCheckedChange = musicViewModel::setPauseOnHeadsetUnplug,
                        testTag = "setting_music_unplug_toggle"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Layers,
                        title = stringResource(R.string.music_setting_play_over),
                        subtitle = stringResource(R.string.music_setting_play_over_sub),
                        checked = musicState.ignoreAudioFocus,
                        accentColor = accentColor,
                        onCheckedChange = musicViewModel::setIgnoreAudioFocus,
                        testTag = "setting_music_play_over_media_toggle"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    val cf = musicState.crossfadeSeconds
                    SettingsPickerRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.music_setting_crossfade),
                        subtitle = stringResource(R.string.music_setting_crossfade_sub),
                        value = if (cf <= 0) "Off" else "${cf}s",
                        accentColor = accentColor,
                        onClick = { activePicker = StandaloneSettingsPicker.CROSSFADE },
                        testTag = "setting_music_crossfade"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Speed,
                        title = stringResource(R.string.music_setting_speed_changer),
                        subtitle = stringResource(R.string.music_setting_speed_changer_sub),
                        checked = speedChangerEnabled,
                        accentColor = accentColor,
                        onCheckedChange = onSpeedChangerEnabledChange,
                        testTag = "setting_music_speed_changer_toggle"
                    )
                }

                // Music Audio & Quality
                item { SettingsSectionHeader(stringResource(R.string.settings_section_music_audio)) }
                item {
                    val qLabel = when (musicState.dspQualityMode) {
                        DspQualityMode.HIGH_PRECISION -> stringResource(R.string.music_setting_quality_studio)
                        DspQualityMode.SMOOTH_LOW_END -> stringResource(R.string.music_setting_quality_balanced)
                        DspQualityMode.R2_CRISP -> stringResource(R.string.music_setting_quality_r2)
                    }
                    SettingsPickerRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = stringResource(R.string.music_setting_quality),
                        subtitle = musicState.dspQualityMode.subtitle,
                        value = qLabel,
                        accentColor = accentColor,
                        onClick = { activePicker = StandaloneSettingsPicker.AUDIO_QUALITY },
                        testTag = "setting_music_quality_mode"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsToggleRow(
                        icon = Icons.Rounded.RecordVoiceOver,
                        title = stringResource(R.string.music_setting_formants),
                        subtitle = stringResource(R.string.music_setting_formants_sub),
                        checked = musicState.preserveFormants,
                        accentColor = accentColor,
                        onCheckedChange = musicViewModel::setPreserveFormants,
                        testTag = "setting_music_preserve_formants"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Save,
                        title = stringResource(R.string.music_setting_per_track),
                        subtitle = stringResource(R.string.music_setting_per_track_sub),
                        checked = musicState.rememberPerTrackEffects,
                        accentColor = accentColor,
                        onCheckedChange = musicViewModel::setRememberPerTrackEffects,
                        testTag = "setting_music_per_track_effects"
                    )
                }

                // Music Controls
                item { SettingsSectionHeader(stringResource(R.string.settings_section_music_controls)) }
                item {
                    SettingsPickerRow(
                        icon = Icons.Rounded.FastForward,
                        title = stringResource(R.string.music_setting_seek_step),
                        subtitle = stringResource(R.string.music_setting_seek_step_sub),
                        value = "${musicState.seekStepSeconds}s",
                        accentColor = accentColor,
                        onClick = { activePicker = StandaloneSettingsPicker.SEEK_STEP },
                        testTag = "setting_music_seek_step"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsPickerRow(
                        icon = Icons.Rounded.Speed,
                        title = stringResource(R.string.music_setting_pitch_step),
                        subtitle = stringResource(R.string.music_setting_pitch_step_sub),
                        value = formatPitchStep(musicState.pitchStepSemitones),
                        accentColor = accentColor,
                        onClick = { activePicker = StandaloneSettingsPicker.PITCH_STEP },
                        testTag = "setting_music_pitch_step"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsPickerRow(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.music_setting_slider_thickness),
                        subtitle = stringResource(R.string.music_setting_slider_thickness_sub),
                        value = formatSliderThickness(musicState.sliderThicknessDp),
                        accentColor = accentColor,
                        onClick = { activePicker = StandaloneSettingsPicker.SLIDER_THICKNESS },
                        testTag = "setting_music_slider_thickness"
                    )
                }

                // Music Library Scanning
                item { SettingsSectionHeader(stringResource(R.string.settings_section_music_library)) }
                item {
                    SettingsToggleRow(
                        icon = Icons.Rounded.LibraryMusic,
                        title = stringResource(R.string.music_setting_auto_detect),
                        subtitle = stringResource(R.string.music_setting_auto_detect_sub),
                        checked = musicState.autoDetectNewSongs,
                        accentColor = accentColor,
                        onCheckedChange = musicViewModel::setAutoDetectNewSongs,
                        testTag = "setting_music_auto_detect"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsToggleRow(
                        icon = Icons.Rounded.Folder,
                        title = stringResource(R.string.music_setting_music_only),
                        subtitle = stringResource(R.string.music_setting_music_only_sub),
                        checked = musicState.musicFilesOnly,
                        accentColor = accentColor,
                        onCheckedChange = musicViewModel::setMusicFilesOnly,
                        testTag = "setting_music_files_only"
                    )
                }
                item { SettingsItemDivider() }
                item {
                    SettingsPickerRow(
                        icon = Icons.Rounded.Timer,
                        title = stringResource(R.string.music_setting_min_duration),
                        subtitle = stringResource(R.string.music_setting_min_duration_sub),
                        value = formatMinDuration(musicState.minTrackDurationSec),
                        accentColor = accentColor,
                        onClick = { activePicker = StandaloneSettingsPicker.MIN_DURATION },
                        testTag = "setting_music_min_duration"
                    )
                }

                // Footer tip
                item {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.music_settings_footer_tip),
                        fontFamily = InterFamily,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }

    val currentPicker = activePicker
    if (currentPicker != null) {
        val model = when (currentPicker) {
            StandaloneSettingsPicker.THEME_MODE -> {
                val modes = ThemeMode.entries
                SettingsPickerModel(
                    title = "Theme",
                    options = modes.map { it.label },
                    selectedIndex = modes.indexOf(themeMode).coerceAtLeast(0),
                    onCommit = { idx -> onThemeModeChange(modes[idx]) }
                )
            }
            StandaloneSettingsPicker.ACCENT_COLOR -> {
                val presets = AccentPreset.entries
                SettingsPickerModel(
                    title = "Accent color",
                    options = presets.map { it.label },
                    selectedIndex = presets.indexOf(accentPreset).coerceAtLeast(0),
                    optionColors = presets.map { it.color },
                    onCommit = { idx -> onAccentPresetChange(presets[idx]) }
                )
            }
            StandaloneSettingsPicker.CROSSFADE -> {
                SettingsPickerModel(
                    title = stringResource(R.string.music_setting_crossfade),
                    options = CrossfadeOptions.map { if (it <= 0) "Off" else "${it}s" },
                    selectedIndex = CrossfadeOptions.indexOf(musicState.crossfadeSeconds).coerceAtLeast(0),
                    onCommit = { idx -> musicViewModel.setCrossfadeSeconds(CrossfadeOptions[idx]) }
                )
            }
            StandaloneSettingsPicker.AUDIO_QUALITY -> {
                val modes = listOf(
                    DspQualityMode.HIGH_PRECISION,
                    DspQualityMode.SMOOTH_LOW_END,
                    DspQualityMode.R2_CRISP
                )
                SettingsPickerModel(
                    title = stringResource(R.string.music_setting_quality),
                    options = listOf(
                        stringResource(R.string.music_setting_quality_studio),
                        stringResource(R.string.music_setting_quality_balanced),
                        stringResource(R.string.music_setting_quality_r2)
                    ),
                    selectedIndex = modes.indexOf(musicState.dspQualityMode).coerceAtLeast(0),
                    onCommit = { idx -> musicViewModel.setDspQualityMode(modes[idx]) }
                )
            }
            StandaloneSettingsPicker.SLIDER_THICKNESS -> {
                val idx = SliderThicknessOptions.indices.minByOrNull {
                    abs(SliderThicknessOptions[it] - musicState.sliderThicknessDp)
                } ?: 1
                SettingsPickerModel(
                    title = stringResource(R.string.music_setting_slider_thickness),
                    options = SliderThicknessOptions.map(::formatSliderThickness),
                    selectedIndex = idx,
                    onCommit = { picked -> musicViewModel.setSliderThickness(SliderThicknessOptions[picked]) }
                )
            }
            StandaloneSettingsPicker.SEEK_STEP -> {
                SettingsPickerModel(
                    title = stringResource(R.string.music_setting_seek_step),
                    options = SeekStepOptions.map { "${it}s" },
                    selectedIndex = SeekStepOptions.indexOf(musicState.seekStepSeconds).coerceAtLeast(1),
                    onCommit = { picked -> musicViewModel.setSeekStepSeconds(SeekStepOptions[picked]) }
                )
            }
            StandaloneSettingsPicker.PITCH_STEP -> {
                val idx = PitchStepOptions.indices.minByOrNull {
                    abs(PitchStepOptions[it] - musicState.pitchStepSemitones)
                } ?: 1
                SettingsPickerModel(
                    title = stringResource(R.string.music_setting_pitch_step),
                    options = PitchStepOptions.map(::formatPitchStep),
                    selectedIndex = idx,
                    onCommit = { picked -> musicViewModel.setPitchStepSemitones(PitchStepOptions[picked]) }
                )
            }
            StandaloneSettingsPicker.MIN_DURATION -> {
                SettingsPickerModel(
                    title = stringResource(R.string.music_setting_min_duration),
                    options = MinDurationOptions.map(::formatMinDuration),
                    selectedIndex = MinDurationOptions.indexOf(musicState.minTrackDurationSec).coerceAtLeast(1),
                    onCommit = { picked -> musicViewModel.setMinTrackDurationSec(MinDurationOptions[picked]) }
                )
            }
        }
        SettingsPickerBottomSheet(
            model = model,
            accentColor = accentColor,
            onDismiss = { activePicker = null }
        )
    }
}
