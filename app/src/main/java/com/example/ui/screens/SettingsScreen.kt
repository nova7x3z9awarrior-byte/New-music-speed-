package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.audio.DspEngineController
import com.example.audio.DspQualityMode
import com.example.data.AppAccentTheme
import com.example.ui.MusicPlayerUiState
import com.example.ui.components.AppVectors
import com.example.ui.components.SharpIconButton
import com.example.ui.components.premiumClickable
import com.example.ui.theme.BgMain
import com.example.ui.theme.DividerColor
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceHover
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextSubtle
import com.example.ui.theme.TrackBg

@Composable
fun SettingsScreen(
    state: MusicPlayerUiState,
    onBack: () -> Unit,
    onBackgroundPlaybackChange: (Boolean) -> Unit,
    onPauseOnHeadsetUnplugChange: (Boolean) -> Unit,
    onIgnoreAudioFocusChange: (Boolean) -> Unit,
    onAutoDetectNewSongsChange: (Boolean) -> Unit,
    onMusicFilesOnlyChange: (Boolean) -> Unit,
    onMinTrackDurationSelected: (Int) -> Unit,
    onAccentThemeSelected: (AppAccentTheme) -> Unit,
    onThicknessSelected: (Float) -> Unit,
    onQualityModeSelected: (DspQualityMode) -> Unit,
    onPreserveFormantsChange: (Boolean) -> Unit,
    onRememberPerTrackChange: (Boolean) -> Unit,
    onLinkTempoPitchChange: (Boolean) -> Unit,
    onSeekStepSelected: (Int) -> Unit,
    onPitchStepSelected: (Float) -> Unit,
    onSleepTimerSelected: (Int) -> Unit,
    onRescanLibrary: () -> Unit,
    onOpenHiddenTracks: () -> Unit,
    onBackupPlaylists: () -> Unit,
    onRestorePlaylists: () -> Unit,
    onResetAllEffects: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val accent = LocalAppAccent.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgMain)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SharpIconButton(
                onClick = onBack,
                contentDescriptionText = "Back from Settings",
                testTagName = "settings_back_button",
                touchSize = 48.dp,
                visualCircleSize = 40.dp
            ) {
                Icon(
                    imageVector = AppVectors.ArrowBack,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Settings",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                letterSpacing = (-0.44).sp,
                color = TextPrimary
            )
        }
        HorizontalDivider(thickness = 1.dp, color = DividerColor)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Section 1: Playback & Background
            SettingsSectionCard(title = "Playback & Background") {
                SettingsToggleRow(
                    title = "Background Playback",
                    subtitle = if (state.backgroundPlaybackEnabled) {
                        "Keeps playing even if app is closed from Recents"
                    } else {
                        "Stops music when you close or swipe away the app"
                    },
                    checked = state.backgroundPlaybackEnabled,
                    onCheckedChange = onBackgroundPlaybackChange,
                    testTagName = "setting_background_playback"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Pause on Headset Unplug",
                    subtitle = "Automatically pause when headphones or Bluetooth disconnect",
                    checked = state.pauseOnHeadsetUnplug,
                    onCheckedChange = onPauseOnHeadsetUnplugChange,
                    testTagName = "setting_headset_unplug"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Keep Playing Over Other Apps",
                    subtitle = "Never pause or stop when other apps play sound or video",
                    checked = state.ignoreAudioFocus,
                    onCheckedChange = onIgnoreAudioFocusChange,
                    testTagName = "setting_ignore_audio_focus"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Remember Effects Per Track",
                    subtitle = "Save Tempo, Pitch, Reverb & EQ individually per song",
                    checked = state.rememberPerTrackEffects,
                    onCheckedChange = onRememberPerTrackChange,
                    testTagName = "setting_per_track_effects"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsMultiRowChips(
                    title = when {
                        state.sleepTimerSelectedMinutes == DspEngineController.SLEEP_TIMER_END_OF_TRACK ->
                            "Sleep Timer (End of track)"
                        state.sleepTimerRemainingSec > 0 ->
                            "Sleep Timer (${formatTimeSec(state.sleepTimerRemainingSec)} left)"
                        else -> "Sleep Timer"
                    },
                    rows = listOf(
                        listOf(
                            0 to "Off",
                            DspEngineController.SLEEP_TIMER_END_OF_TRACK to "End",
                            5 to "5m",
                            10 to "10m"
                        ),
                        listOf(
                            15 to "15m",
                            30 to "30m",
                            45 to "45m",
                            60 to "60m"
                        )
                    ),
                    selectedValue = state.sleepTimerSelectedMinutes,
                    onSelect = onSleepTimerSelected
                )
            }

            // Section 2: Appearance & Themes
            SettingsSectionCard(title = "Appearance & Themes") {
                Text(
                    text = "Player Accent Theme",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = TextPrimary
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppAccentTheme.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { theme ->
                                val selected = theme == state.accentTheme
                                val themeColor = Color(theme.accentArgb)
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .background(if (selected) SurfaceHover else SurfaceIcon)
                                        .premiumClickable(pressScale = 0.95f) { onAccentThemeSelected(theme) }
                                        .testTag("theme_${theme.name.lowercase()}")
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(themeColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = AppVectors.Check,
                                                contentDescription = null,
                                                tint = BgMain,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = theme.label,
                                        fontFamily = InterFont,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        color = if (selected) accent.primary else TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = "Slider Bar Thickness",
                    options = listOf(3f to "Thin", 6f to "Medium", 8f to "Thick"),
                    selectedValue = state.sliderThicknessDp,
                    onSelect = onThicknessSelected
                )
            }

            // Section 3: Audio & DSP Engine
            SettingsSectionCard(title = "Audio & DSP Engine") {
                Text(
                    text = "Pitch & Tempo Engine Mode",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = TextPrimary
                )
                DspQualityMode.entries.forEach { mode ->
                    val selected = mode == state.dspQualityMode
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) SurfaceHover else SurfaceIcon)
                            .premiumClickable(pressScale = 0.975f) { onQualityModeSelected(mode) }
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Text(
                            text = mode.label,
                            fontFamily = OutfitFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = if (selected) accent.primary else TextPrimary
                        )
                        Text(
                            text = mode.subtitle,
                            fontFamily = InterFont,
                            fontSize = 11.5.sp,
                            color = TextMuted
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Preserve Vocal Formants",
                    subtitle = "Prevents chipmunk or Darth Vader timbre during pitch shifts",
                    checked = state.preserveFormants,
                    onCheckedChange = onPreserveFormantsChange,
                    testTagName = "setting_preserve_formants"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Link Tempo & Pitch",
                    subtitle = "Lock speed and musical pitch together like vinyl/turntable mode",
                    checked = state.linkTempoAndPitch,
                    onCheckedChange = onLinkTempoPitchChange,
                    testTagName = "setting_link_tempo_pitch"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = "Pitch +/- Button Step",
                    options = listOf(0.10f to "0.10 st", 0.50f to "0.50 st", 1.00f to "1.00 st"),
                    selectedValue = state.pitchStepSemitones,
                    onSelect = onPitchStepSelected
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = "Rewind / Forward Step",
                    options = listOf(5 to "5s", 10 to "10s", 15 to "15s", 30 to "30s"),
                    selectedValue = state.seekStepSeconds,
                    onSelect = onSeekStepSelected
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .premiumClickable(pressScale = 0.97f, onClick = onResetAllEffects)
                        .testTag("settings_reset_effects")
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = AppVectors.RestartAlt,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Reset Tempo, Pitch, Reverb & EQ",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = accent.primary
                    )
                }
            }

            // Section 4: Library & Scanning
            SettingsSectionCard(title = "Library & Scanning") {
                SettingsToggleRow(
                    title = "Auto-Detect New Songs",
                    subtitle = "Automatically add newly downloaded audio files to Library",
                    checked = state.autoDetectNewSongs,
                    onCheckedChange = onAutoDetectNewSongsChange,
                    testTagName = "setting_auto_detect_songs"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Music Files Only",
                    subtitle = "Hide voice notes, WhatsApp clips & system sounds",
                    checked = state.musicFilesOnly,
                    onCheckedChange = onMusicFilesOnlyChange,
                    testTagName = "setting_music_files_only"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = "Minimum Track Duration",
                    options = listOf(1 to "All (1s+)", 15 to "15s+", 30 to "30s+", 60 to "60s+"),
                    selectedValue = state.minTrackDurationSec,
                    onSelect = onMinTrackDurationSelected
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .premiumClickable(pressScale = 0.97f, onClick = onOpenHiddenTracks)
                        .testTag("settings_hidden_tracks")
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppVectors.Visibility,
                            contentDescription = null,
                            tint = if (state.hiddenTracks.isNotEmpty()) accent.primary else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Hidden Songs",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = if (state.hiddenTracks.isEmpty()) "None" else "${state.hiddenTracks.size} hidden",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = if (state.hiddenTracks.isNotEmpty()) accent.primary else TextMuted
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .premiumClickable(pressScale = 0.97f, onClick = onRescanLibrary)
                        .testTag("settings_rescan_library")
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = AppVectors.Refresh,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.isScanning) "Scanning Device Audio..." else "Rescan Device Library Now",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = accent.primary
                    )
                }
            }

            // Section 5: Playlist Backup & Restore
            SettingsSectionCard(title = "Playlist Backup") {
                Text(
                    text = "Back up only playlist names, song order, and smart metadata. Audio files are never copied.",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = TextMuted
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .premiumClickable(pressScale = 0.97f, onClick = onBackupPlaylists)
                        .testTag("settings_export_playlists")
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = AppVectors.FileDownload,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Export All Playlists (JSON)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = accent.primary
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .premiumClickable(pressScale = 0.97f, onClick = onRestorePlaylists)
                        .testTag("settings_import_playlists")
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = AppVectors.FileUpload,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Import Playlists (JSON / M3U8)",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = TextPrimary
                    )
                }
            }

            Text(
                text = "Music Speed v${BuildConfig.VERSION_NAME}",
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = TextMuted,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 4.dp, bottom = 10.dp)
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val accent = LocalAppAccent.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceSheet)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title.uppercase(),
            fontFamily = OutfitFont,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            letterSpacing = 0.8.sp,
            color = accent.primary
        )
        content()
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTagName: String
) {
    val accent = LocalAppAccent.current
    val bgColor by animateColorAsState(
        targetValue = if (checked) accent.primary else TrackBg,
        label = "settingBg"
    )
    val knobColor by animateColorAsState(
        targetValue = if (checked) BgMain else TextSubtle,
        label = "settingKnob"
    )
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 27.dp else 5.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "settingKnobOffset"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .premiumClickable(pressScale = 0.985f) { onCheckedChange(!checked) }
            .testTag(testTagName)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = TextMuted
            )
        }
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 30.dp)
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = knobOffset)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(knobColor)
            )
        }
    }
}

@Composable
private fun <T> SettingsChipRow(
    title: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    val accent = LocalAppAccent.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = TextPrimary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                val active = value == selectedValue
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (active) accent.primary else SurfaceIcon)
                        .premiumClickable(pressScale = 0.94f) { onSelect(value) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFont,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (active) BgMain else TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> SettingsMultiRowChips(
    title: String,
    rows: List<List<Pair<T, String>>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    val accent = LocalAppAccent.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = TextPrimary
        )
        rows.forEach { options ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                options.forEach { (value, label) ->
                    val active = value == selectedValue
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(if (active) accent.primary else SurfaceIcon)
                            .premiumClickable(pressScale = 0.94f) { onSelect(value) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = InterFont,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp,
                            color = if (active) BgMain else TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
