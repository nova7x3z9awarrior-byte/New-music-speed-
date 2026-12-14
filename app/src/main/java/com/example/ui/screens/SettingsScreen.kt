package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import com.example.audio.DspQualityMode
import com.example.data.AppAccentTheme
import com.example.data.SortOrder
import com.example.ui.MusicPlayerUiState
import com.example.ui.components.SharpIconButton
import com.example.ui.theme.BgBar
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.ChakraPetchFont
import com.example.ui.theme.DividerColor
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.PlusJakartaSansFont
import com.example.ui.theme.ReverbSwitchBorder
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackBg

@Composable
fun SettingsScreen(
    state: MusicPlayerUiState,
    onBack: () -> Unit,
    onBackgroundPlaybackChange: (Boolean) -> Unit,
    onPauseOnHeadsetUnplugChange: (Boolean) -> Unit,
    onAutoDetectNewSongsChange: (Boolean) -> Unit,
    onMusicFilesOnlyChange: (Boolean) -> Unit,
    onMinTrackDurationSelected: (Int) -> Unit,
    onSortOrderSelected: (SortOrder) -> Unit,
    onAccentThemeSelected: (AppAccentTheme) -> Unit,
    onThicknessSelected: (Float) -> Unit,
    onQualityModeSelected: (DspQualityMode) -> Unit,
    onRememberPerTrackChange: (Boolean) -> Unit,
    onLinkTempoPitchChange: (Boolean) -> Unit,
    onSeekStepSelected: (Int) -> Unit,
    onPitchStepSelected: (Float) -> Unit,
    onSleepTimerSelected: (Int) -> Unit,
    onRescanLibrary: () -> Unit,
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
                .background(BgBar)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SharpIconButton(
                onClick = onBack,
                contentDescriptionText = "Back from Settings",
                testTagName = "settings_back_button",
                touchSize = 48.dp
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = accent.primary
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Settings",
                fontFamily = ChakraPetchFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                letterSpacing = 0.4.sp,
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
                        "Stops music completely when you close the app"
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
                    title = "Remember Effects Per Track",
                    subtitle = "Save Tempo, Pitch & Reverb individually per song",
                    checked = state.rememberPerTrackEffects,
                    onCheckedChange = onRememberPerTrackChange,
                    testTagName = "setting_per_track_effects"
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = if (state.sleepTimerRemainingSec > 0) {
                        "Sleep Timer (${formatTimeSec(state.sleepTimerRemainingSec)} left)"
                    } else {
                        "Sleep Timer"
                    },
                    options = listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m"),
                    selectedValue = state.sleepTimerSelectedMinutes,
                    onSelect = onSleepTimerSelected
                )
            }

            // Section 2: Appearance & Themes
            SettingsSectionCard(title = "Appearance & Themes") {
                Text(
                    text = "Player Accent Theme",
                    fontFamily = PlusJakartaSansFont,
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
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) accent.tint else SurfaceInput)
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) accent.border else BorderSubtle,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable { onAccentThemeSelected(theme) }
                                        .testTag("theme_${theme.name.lowercase()}")
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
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
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = null,
                                                tint = BgMain,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = theme.label,
                                        fontFamily = PlusJakartaSansFont,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        color = if (selected) accent.primary else TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = "Slider Bar Thickness",
                    options = listOf(3f to "3px", 5f to "5px", 7f to "7px"),
                    selectedValue = state.sliderThicknessDp,
                    onSelect = onThicknessSelected
                )
            }

            // Section 3: Audio & DSP Engine
            SettingsSectionCard(title = "Audio & DSP Engine") {
                Text(
                    text = "Pitch & Tempo Engine Mode",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = TextPrimary
                )
                DspQualityMode.entries.forEach { mode ->
                    val selected = mode == state.dspQualityMode
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) accent.tint else SurfaceInput)
                            .border(
                                width = 1.dp,
                                color = if (selected) accent.border else BorderSubtle,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onQualityModeSelected(mode) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = mode.label,
                            fontFamily = PlusJakartaSansFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = if (selected) accent.primary else TextPrimary
                        )
                        Text(
                            text = mode.subtitle,
                            fontFamily = PlusJakartaSansFont,
                            fontSize = 11.5.sp,
                            color = TextMuted
                        )
                    }
                }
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
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceInput)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .clickable(onClick = onResetAllEffects)
                        .testTag("settings_reset_effects")
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Reset Tempo, Pitch & Reverb",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.SemiBold,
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
                Text(
                    text = "Sort Library By",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = TextPrimary
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SortOrder.entries.forEach { order ->
                        val active = order == state.sortOrder
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) accent.tint else SurfaceInput)
                                .border(
                                    width = 1.dp,
                                    color = if (active) accent.border else BorderSubtle,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSortOrderSelected(order) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = order.label,
                                fontFamily = PlusJakartaSansFont,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.sp,
                                color = if (active) accent.primary else TextSecondary
                            )
                            if (active) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = accent.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceIcon)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                        .clickable(onClick = onRescanLibrary)
                        .testTag("settings_rescan_library")
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.isScanning) "Scanning Device Audio..." else "Rescan Device Library Now",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = accent.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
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
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceSheet)
            .border(1.dp, BorderSheet, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title.uppercase(),
            fontFamily = ChakraPetchFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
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
    val borderColor by animateColorAsState(
        targetValue = if (checked) accent.primary else ReverbSwitchBorder,
        label = "settingBorder"
    )
    val knobColor by animateColorAsState(
        targetValue = if (checked) BgMain else TextMuted,
        label = "settingKnob"
    )
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 23.dp else 5.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "settingKnobOffset"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .testTag(testTagName)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = PlusJakartaSansFont,
                fontSize = 12.sp,
                color = TextMuted
            )
        }
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(bgColor)
                .border(2.dp, borderColor, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = knobOffset)
                    .size(18.dp)
                    .clip(RoundedCornerShape(5.dp))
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
            fontFamily = PlusJakartaSansFont,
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
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) accent.tint else SurfaceInput)
                        .border(
                            width = 1.dp,
                            color = if (active) accent.border else BorderSubtle,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onSelect(value) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (active) accent.primary else TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
