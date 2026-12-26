package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.example.ui.components.SharpChevronRightIcon
import com.example.ui.components.SharpIconButton
import com.example.ui.components.premiumClickable
import com.example.ui.theme.BgMain
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceHover
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.SwitchTrackOff
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Apple/iOS-style grouped OLED Settings screen with floating section labels,
 * borderless #1C1C1E rounded cards, subtle hairline dividers, and iOS pill toggles.
 */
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
    backLabel: String = "Library",
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val accent = LocalAppAccent.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Authentic iOS Settings Navigation Bar (< Back + Large Display Title)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgMain)
                .padding(start = 10.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .testTag("settings_back_button")
                    .semantics { contentDescription = "Back from Settings" }
                    .premiumClickable(pressScale = 0.92f, onClick = onBack)
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = AppVectors.ArrowBack,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = backLabel,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    color = accent.primary
                )
            }
            Text(
                text = "Settings",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 31.sp,
                letterSpacing = (-0.8).sp,
                color = TextPrimary,
                modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 2.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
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
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Pause on Headset Unplug",
                    subtitle = "Automatically pause when headphones or Bluetooth disconnect",
                    checked = state.pauseOnHeadsetUnplug,
                    onCheckedChange = onPauseOnHeadsetUnplugChange,
                    testTagName = "setting_headset_unplug"
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Keep Playing Over Other Apps",
                    subtitle = "Never pause or stop when other apps play sound or video",
                    checked = state.ignoreAudioFocus,
                    onCheckedChange = onIgnoreAudioFocusChange,
                    testTagName = "setting_ignore_audio_focus"
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Remember Effects Per Track",
                    subtitle = "Save Tempo, Pitch, Reverb & EQ individually per song",
                    checked = state.rememberPerTrackEffects,
                    onCheckedChange = onRememberPerTrackChange,
                    testTagName = "setting_per_track_effects"
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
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
            SettingsSectionCard(title = "Appearance") {
                Text(
                    text = "Accent Color",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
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
                                val checkTint = if (themeColor.luminance() > 0.42f) Color(0xFF040304) else Color(0xFFFDFBFE)
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) SurfaceHover else Color.White.copy(alpha = 0.05f))
                                        .premiumClickable(pressScale = 0.96f) { onAccentThemeSelected(theme) }
                                        .testTag("theme_${theme.name.lowercase()}")
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(themeColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = AppVectors.Check,
                                                contentDescription = null,
                                                tint = checkTint,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = theme.label,
                                        fontFamily = InterFont,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        fontSize = 13.sp,
                                        color = if (selected) TextPrimary else TextSecondary,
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
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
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
                    fontSize = 14.sp,
                    color = TextPrimary
                )
                DspQualityMode.entries.forEach { mode ->
                    val selected = mode == state.dspQualityMode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) accent.tint else Color.White.copy(alpha = 0.05f))
                            .premiumClickable(pressScale = 0.98f) { onQualityModeSelected(mode) }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = mode.label,
                                fontFamily = OutfitFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = if (selected) accent.primary else TextPrimary
                            )
                            Text(
                                text = mode.subtitle,
                                fontFamily = InterFont,
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = AppVectors.Check,
                                contentDescription = "Selected",
                                tint = accent.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Preserve Vocal Formants",
                    subtitle = "Keeps voices natural during pitch shifts",
                    checked = state.preserveFormants,
                    onCheckedChange = onPreserveFormantsChange,
                    testTagName = "setting_preserve_formants"
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Link Tempo & Pitch",
                    subtitle = "Lock speed and pitch together like turntable mode",
                    checked = state.linkTempoAndPitch,
                    onCheckedChange = onLinkTempoPitchChange,
                    testTagName = "setting_link_tempo_pitch"
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = "Pitch +/- Button Step",
                    options = listOf(0.10f to "0.10 st", 0.50f to "0.50 st", 1.00f to "1.00 st"),
                    selectedValue = state.pitchStepSemitones,
                    onSelect = onPitchStepSelected
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = "Rewind / Forward Step",
                    options = listOf(5 to "5s", 10 to "10s", 15 to "15s", 30 to "30s"),
                    selectedValue = state.seekStepSeconds,
                    onSelect = onSeekStepSelected
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsActionRow(
                    label = "Reset Tempo, Pitch, Reverb & EQ",
                    icon = AppVectors.RestartAlt,
                    tint = accent.primary,
                    testTagName = "settings_reset_effects",
                    onClick = onResetAllEffects
                )
            }

            // Section 4: Library & Scanning
            SettingsSectionCard(title = "Library & Scanning") {
                SettingsToggleRow(
                    title = "Auto-Detect New Songs",
                    subtitle = "Automatically add newly downloaded audio files",
                    checked = state.autoDetectNewSongs,
                    onCheckedChange = onAutoDetectNewSongsChange,
                    testTagName = "setting_auto_detect_songs"
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsToggleRow(
                    title = "Music Files Only",
                    subtitle = "Hide voice notes, WhatsApp clips & system sounds",
                    checked = state.musicFilesOnly,
                    onCheckedChange = onMusicFilesOnlyChange,
                    testTagName = "setting_music_files_only"
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsChipRow(
                    title = "Minimum Track Duration",
                    options = listOf(1 to "All (1s+)", 15 to "15s+", 30 to "30s+", 60 to "60s+"),
                    selectedValue = state.minTrackDurationSec,
                    onSelect = onMinTrackDurationSelected
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .premiumClickable(pressScale = 0.985f, onClick = onOpenHiddenTracks)
                        .testTag("settings_hidden_tracks")
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IosSettingsBadge(
                            icon = AppVectors.Visibility,
                            badgeColor = Color(0xFF31101D),
                            iconTint = accent.primary
                        )
                        Text(
                            text = "Hidden Songs",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            color = TextPrimary
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (state.hiddenTracks.isEmpty()) "None" else "${state.hiddenTracks.size}",
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            color = if (state.hiddenTracks.isNotEmpty()) accent.primary else TextMuted
                        )
                        SharpChevronRightIcon(color = Color(0xFF665F68), size = 14.dp)
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsActionRow(
                    label = if (state.isScanning) "Scanning Device Audio..." else "Rescan Device Library Now",
                    icon = AppVectors.Refresh,
                    tint = accent.primary,
                    testTagName = "settings_rescan_library",
                    onClick = onRescanLibrary
                )
            }

            // Section 5: Playlist Backup & Restore
            SettingsSectionCard(title = "Playlist Backup") {
                Text(
                    text = "Back up playlist names, song order, and metadata. Audio files are never copied.",
                    fontFamily = InterFont,
                    fontSize = 12.5.sp,
                    color = TextMuted
                )
                SettingsActionRow(
                    label = "Export All Playlists (JSON)",
                    icon = AppVectors.FileDownload,
                    badgeColor = Color(0xFF31101D),
                    iconTint = accent.primary,
                    tint = TextPrimary,
                    testTagName = "settings_export_playlists",
                    onClick = onBackupPlaylists
                )
                HorizontalDivider(thickness = 0.5.dp, color = DividerSubtle)
                SettingsActionRow(
                    label = "Import Playlists (JSON / M3U8)",
                    icon = AppVectors.FileUpload,
                    badgeColor = Color(0xFF31101D),
                    iconTint = accent.hover,
                    tint = TextPrimary,
                    testTagName = "settings_import_playlists",
                    onClick = onRestorePlaylists
                )
            }

            Text(
                text = "Music Speed v${BuildConfig.VERSION_NAME}",
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = TextMuted,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 4.dp, bottom = 14.dp)
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title.uppercase(),
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            letterSpacing = 0.6.sp,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 14.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceSheet)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun IosSettingsBadge(
    icon: ImageVector,
    badgeColor: Color,
    iconTint: Color = Color(0xFFFDFBFE)
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(badgeColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun SettingsActionRow(
    label: String,
    icon: ImageVector,
    tint: Color,
    testTagName: String,
    badgeColor: Color? = null,
    iconTint: Color = Color(0xFFFDFBFE),
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .premiumClickable(pressScale = 0.98f, onClick = onClick)
            .testTag(testTagName)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (badgeColor != null) {
            IosSettingsBadge(icon = icon, badgeColor = badgeColor, iconTint = iconTint)
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(19.dp)
            )
        }
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            color = tint,
            modifier = Modifier.weight(1f)
        )
        if (badgeColor != null) {
            SharpChevronRightIcon(color = Color(0xFF665F68), size = 14.dp)
        }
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
        targetValue = if (checked) accent.primary else SwitchTrackOff,
        label = "settingBg"
    )
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "settingKnobOffset"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .premiumClickable(pressScale = 0.985f) { onCheckedChange(!checked) }
            .testTag(testTagName)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = TextMuted
            )
        }
        Box(
            modifier = Modifier
                .size(width = 51.dp, height = 31.dp)
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = knobOffset)
                    .size(27.dp)
                    .shadow(
                        elevation = 3.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.35f),
                        spotColor = Color.Black.copy(alpha = 0.35f)
                    )
                    .clip(CircleShape)
                    .background(Color.White)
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
            fontWeight = FontWeight.Medium,
            fontSize = 14.5.sp,
            color = TextPrimary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            options.forEach { (value, label) ->
                val active = value == selectedValue
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) accent.primary else Color.Transparent)
                        .premiumClickable(pressScale = 0.94f) { onSelect(value) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontFamily = InterFont,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (active) accent.onPrimary else TextSecondary,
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
            fontWeight = FontWeight.Medium,
            fontSize = 14.5.sp,
            color = TextPrimary
        )
        rows.forEach { options ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                options.forEach { (value, label) ->
                    val active = value == selectedValue
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) accent.primary else Color.Transparent)
                            .premiumClickable(pressScale = 0.94f) { onSelect(value) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = InterFont,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 12.sp,
                            color = if (active) accent.onPrimary else TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
