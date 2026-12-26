package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.LibraryTab
import com.example.ui.MusicPlayerUiState
import com.example.ui.components.AppVectors
import com.example.ui.components.EqualizerBars
import com.example.ui.components.SharpChevronRightIcon
import com.example.ui.components.TrackArtworkBox
import com.example.ui.components.premiumClickable
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.ErrorToastBg
import com.example.ui.theme.ErrorToastText
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceArtInactive
import com.example.ui.theme.SurfaceDrawer
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceToast
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

private val DrawerBadgePrimary = Color(0xFFFB334B)
private val DrawerBadgePlum = Color(0xFF31101D)
private val DrawerBadgeCharcoal = Color(0xFF2B262A)
private val DrawerIconCoral = Color(0xFFFB516A)
private val DrawerIconRose = Color(0xFFFB4159)
private val DrawerIconLight = Color(0xFFFDFBFE)

@Composable
fun SideDrawerContent(
    state: MusicPlayerUiState,
    onCloseDrawer: () -> Unit,
    onNavigateLibrary: () -> Unit,
    onNavigateFolders: () -> Unit,
    onNavigatePlaylists: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenAudioPicker: () -> Unit,
    onScanDeviceLibrary: () -> Unit,
    onAddMusicFolder: () -> Unit,
    onOpenHiddenTracks: () -> Unit,
    onOpenFullSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val closeSwipeThresholdPx = with(LocalDensity.current) { 44.dp.toPx() }
    var dragDx by remember { mutableFloatStateOf(0f) }
    var closeTriggered by remember { mutableStateOf(false) }

    val inMainLibraryTab = state.activeTab == LibraryTab.SONGS ||
        state.activeTab == LibraryTab.ALBUMS ||
        state.activeTab == LibraryTab.ARTISTS
    val appName = stringResource(R.string.app_name)
    val songCount = state.allTracks.size
    val playlistCount = state.playlists.size

    Column(
        modifier = modifier
            .widthIn(min = 280.dp, max = 312.dp)
            .fillMaxWidth(0.84f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp))
            .background(SurfaceDrawer)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragDx = 0f
                        closeTriggered = false
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        if (closeTriggered) return@detectHorizontalDragGestures
                        dragDx += dragAmount
                        if (dragDx < -closeSwipeThresholdPx) {
                            closeTriggered = true
                            onCloseDrawer()
                        }
                    },
                    onDragEnd = {
                        dragDx = 0f
                        closeTriggered = false
                    },
                    onDragCancel = {
                        dragDx = 0f
                        closeTriggered = false
                    }
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        // Brand Header + iOS Circular Dismiss Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 14.dp, start = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_app_logo),
                    contentDescription = "$appName Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appName,
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    letterSpacing = (-0.4).sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$songCount ${if (songCount == 1) "song" else "songs"} · $playlistCount ${if (playlistCount == 1) "playlist" else "playlists"}",
                    fontFamily = InterFont,
                    fontSize = 12.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(SurfaceIcon)
                    .testTag("drawer_close_button")
                    .semantics { contentDescription = "Close menu" }
                    .premiumClickable(pressScale = 0.88f, onClick = onCloseDrawer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppVectors.Close,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Scrollable Grouped Menu Body
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Live Now Playing Hero Card
            val currentTrack = state.currentTrack
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceIcon)
                    .testTag("drawer_now_playing_card")
                    .semantics {
                        contentDescription = if (currentTrack != null) {
                            "Now playing ${currentTrack.title}"
                        } else {
                            "No track playing. Browse songs"
                        }
                    }
                    .premiumClickable(pressScale = 0.975f) {
                        onCloseDrawer()
                        if (currentTrack != null) onOpenNowPlaying() else onNavigateLibrary()
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    TrackArtworkBox(
                        trackUri = currentTrack?.uri,
                        iconTint = accent.primary,
                        boxSize = 46.dp,
                        iconSize = 20.dp,
                        shape = RoundedCornerShape(10.dp),
                        backgroundColor = SurfaceArtInactive
                    )
                    if (currentTrack != null && state.isPlaying) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            EqualizerBars(isPlaying = true, color = accent.primary)
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (currentTrack != null) {
                            if (state.isPlaying) "NOW PLAYING" else "PAUSED"
                        } else {
                            "READY"
                        },
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        color = if (currentTrack != null) accent.primary else TextMuted
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = currentTrack?.title ?: "No track playing",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentTrack?.artist?.takeIf { it.isNotBlank() } ?: "Tap to browse songs",
                        fontFamily = InterFont,
                        fontSize = 12.sp,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SharpChevronRightIcon(color = TextDim, size = 14.dp)
            }

            // Section 1: Browse
            DrawerSectionGroup(title = "BROWSE") {
                DrawerRow(
                    label = "Library",
                    icon = if (inMainLibraryTab) AppVectors.LibraryMusicFilled else AppVectors.LibraryMusic,
                    badgeColor = DrawerBadgePlum,
                    iconTint = DrawerIconRose,
                    selected = inMainLibraryTab,
                    trailingText = if (songCount > 0) "$songCount" else null,
                    onClick = {
                        onCloseDrawer()
                        onNavigateLibrary()
                    }
                )
                DrawerInsetDivider()
                DrawerRow(
                    label = "Playlists",
                    icon = if (state.activeTab == LibraryTab.PLAYLISTS) AppVectors.PlaylistPlayFilled else AppVectors.PlaylistPlay,
                    badgeColor = DrawerBadgePlum,
                    iconTint = DrawerIconCoral,
                    selected = state.activeTab == LibraryTab.PLAYLISTS,
                    trailingText = if (playlistCount > 0) "$playlistCount" else null,
                    onClick = {
                        onCloseDrawer()
                        onNavigatePlaylists()
                    }
                )
                DrawerInsetDivider()
                DrawerRow(
                    label = "Folders",
                    icon = if (state.activeTab == LibraryTab.OTHER) AppVectors.FolderFilled else AppVectors.Folder,
                    badgeColor = DrawerBadgePlum,
                    iconTint = DrawerIconRose,
                    selected = state.activeTab == LibraryTab.OTHER,
                    onClick = {
                        onCloseDrawer()
                        onNavigateFolders()
                    }
                )
            }

            // Section 2: Audio & Tools
            DrawerSectionGroup(title = "AUDIO & TOOLS") {
                DrawerRow(
                    label = "Equalizer",
                    icon = AppVectors.TuneEqualizer,
                    badgeColor = if (state.equalizer.enabled) accent.primary else DrawerBadgeCharcoal,
                    iconTint = if (state.equalizer.enabled) accent.onPrimary else DrawerIconCoral,
                    trailingText = if (state.equalizer.enabled) "ON" else "OFF",
                    trailingHighlight = state.equalizer.enabled,
                    testTagName = "drawer_equalizer_button",
                    onClick = {
                        onCloseDrawer()
                        onOpenEqualizer()
                    }
                )
                DrawerInsetDivider()
                DrawerRow(
                    label = "Audio Picker",
                    icon = AppVectors.AudioFile,
                    badgeColor = DrawerBadgeCharcoal,
                    iconTint = DrawerIconCoral,
                    onClick = {
                        onCloseDrawer()
                        onOpenAudioPicker()
                    }
                )
                DrawerInsetDivider()
                DrawerRow(
                    label = "Scan Device Library",
                    icon = AppVectors.Refresh,
                    badgeColor = DrawerBadgeCharcoal,
                    iconTint = DrawerIconCoral,
                    trailingText = if (state.isScanning) "Scanning…" else null,
                    onClick = {
                        onCloseDrawer()
                        onScanDeviceLibrary()
                    }
                )
                DrawerInsetDivider()
                DrawerRow(
                    label = "Add Music Folder",
                    icon = AppVectors.CreateNewFolder,
                    badgeColor = DrawerBadgeCharcoal,
                    iconTint = DrawerIconCoral,
                    onClick = {
                        onCloseDrawer()
                        onAddMusicFolder()
                    }
                )
                DrawerInsetDivider()
                DrawerRow(
                    label = "Hidden Songs",
                    icon = AppVectors.Visibility,
                    badgeColor = DrawerBadgeCharcoal,
                    iconTint = DrawerIconLight.copy(alpha = 0.78f),
                    trailingText = if (state.hiddenTracks.isNotEmpty()) "${state.hiddenTracks.size}" else null,
                    testTagName = "drawer_hidden_songs_button",
                    onClick = {
                        onCloseDrawer()
                        onOpenHiddenTracks()
                    }
                )
            }

            Spacer(modifier = Modifier.height(2.dp))
        }

        // Bottom-Pinned Settings & Version Footer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceIcon)
            ) {
                DrawerRow(
                    label = "Settings",
                    icon = AppVectors.Settings,
                    badgeColor = DrawerBadgePrimary,
                    iconTint = DrawerIconLight,
                    testTagName = "drawer_settings_button",
                    onClick = {
                        onCloseDrawer()
                        onOpenFullSettings()
                    }
                )
            }
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                fontFamily = InterFont,
                fontSize = 11.sp,
                color = TextDim
            )
        }
    }
}

@Composable
private fun DrawerSectionGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            letterSpacing = 0.6.sp,
            color = TextMuted,
            modifier = Modifier.padding(start = 12.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceIcon),
            content = content
        )
    }
}

@Composable
private fun DrawerInsetDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = DividerSubtle,
        modifier = Modifier.padding(start = 54.dp)
    )
}

@Composable
private fun DrawerRow(
    label: String,
    icon: ImageVector,
    badgeColor: Color,
    iconTint: Color = DrawerIconLight,
    selected: Boolean = false,
    trailingText: String? = null,
    trailingHighlight: Boolean = false,
    testTagName: String? = null,
    onClick: () -> Unit
) {
    val accent = LocalAppAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .background(if (selected) accent.row else Color.Transparent)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .premiumClickable(pressScale = 0.985f, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(29.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (selected) accent.primary else badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent.onPrimary else iconTint,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 15.sp,
            color = if (selected) accent.primary else TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailingText != null) {
            Text(
                text = trailingText,
                fontFamily = InterFont,
                fontWeight = if (trailingHighlight) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 13.sp,
                color = if (trailingHighlight) accent.primary else TextMuted
            )
        }
        SharpChevronRightIcon(
            color = if (selected) accent.primary.copy(alpha = 0.7f) else TextDim,
            size = 13.dp
        )
    }
}

@Composable
fun FloatingToastBanner(
    message: String,
    isError: Boolean = false,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val bgColor = if (isError) ErrorToastBg else SurfaceToast
    val textColor = if (isError) ErrorToastText else TextPrimary
    Row(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .background(bgColor.copy(alpha = 0.94f))
            .testTag(if (isError) "error_banner" else "toast_banner")
            .clickable(onClick = onDismiss)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isError) {
            Icon(
                imageVector = AppVectors.Info,
                contentDescription = "Error",
                tint = textColor,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = message,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.5.sp,
            color = textColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
