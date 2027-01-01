package com.example.music.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.music.data.LibraryTab
import com.example.music.ui.MusicPlayerUiState
import com.example.music.ui.components.AppVectors
import com.example.music.ui.theme.ErrorToastBg
import com.example.music.ui.theme.ErrorToastText
import com.example.music.ui.theme.InterFont
import com.example.music.ui.theme.LocalAppAccent
import com.example.music.ui.theme.OutfitFont
import com.example.music.ui.theme.SurfaceToast
import com.example.music.ui.theme.TextPrimary
import com.example.ui.theme.NexaSettingsGearIcon
import com.example.ui.theme.NexaTheme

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

/**
 * Flat Neo-x-themed side drawer (no shadows, gradients, or elevation).
 */
@Composable
fun SideDrawerContent(
    state: MusicPlayerUiState,
    onCloseDrawer: () -> Unit,
    onSelectTab: (LibraryTab) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onScanDeviceLibrary: () -> Unit,
    onOpenAudioPicker: () -> Unit,
    onAddMusicFolder: () -> Unit,
    onOpenHiddenTracks: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current

    Row(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth(0.80f)
            .widthIn(max = 310.dp)
            .background(palette.bgPlain)
            .testTag("side_drawer")
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Flat brand header with supplied app logo
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, palette.lineSubtle, RoundedCornerShape(10.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_app_logo),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = (-0.3).sp,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (state.allTracks.size == 1) "1 song · Local library"
                        else "${state.allTracks.size} songs · Local library",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onCloseDrawer,
                    modifier = Modifier.testTag("drawer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close menu",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = palette.lineSubtle)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                DrawerSectionLabel(title = "LIBRARY", color = palette.inkSecondary)

                DrawerFlatRow(
                    icon = Icons.Rounded.MusicNote,
                    label = "Songs",
                    selected = state.activeTab == LibraryTab.SONGS,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_songs",
                    onClick = {
                        onSelectTab(LibraryTab.SONGS)
                        onCloseDrawer()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.Rounded.Album,
                    label = "Albums",
                    selected = state.activeTab == LibraryTab.ALBUMS,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_albums",
                    onClick = {
                        onSelectTab(LibraryTab.ALBUMS)
                        onCloseDrawer()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.Rounded.Person,
                    label = "Artists",
                    selected = state.activeTab == LibraryTab.ARTISTS,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_artists",
                    onClick = {
                        onSelectTab(LibraryTab.ARTISTS)
                        onCloseDrawer()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "Playlists",
                    selected = state.activeTab == LibraryTab.PLAYLISTS,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_playlists",
                    onClick = {
                        onSelectTab(LibraryTab.PLAYLISTS)
                        onCloseDrawer()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.Rounded.Folder,
                    label = "Folders",
                    selected = state.activeTab == LibraryTab.OTHER,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_folders",
                    onClick = {
                        onSelectTab(LibraryTab.OTHER)
                        onCloseDrawer()
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(
                    thickness = 1.dp,
                    color = palette.lineSubtle,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))

                DrawerSectionLabel(title = "TOOLS", color = palette.inkSecondary)

                DrawerFlatRow(
                    icon = Icons.Rounded.GraphicEq,
                    label = "Now Playing",
                    selected = false,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_now_playing",
                    onClick = {
                        onCloseDrawer()
                        onOpenNowPlaying()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.Rounded.Tune,
                    label = "Equalizer",
                    selected = false,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_equalizer",
                    onClick = {
                        onCloseDrawer()
                        onOpenEqualizer()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.Rounded.Sync,
                    label = "Scan Library",
                    selected = false,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_scan",
                    onClick = {
                        onCloseDrawer()
                        onScanDeviceLibrary()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.Rounded.AudioFile,
                    label = "Pick Audio Files",
                    selected = false,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_pick_audio",
                    onClick = {
                        onCloseDrawer()
                        onOpenAudioPicker()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.Rounded.CreateNewFolder,
                    label = "Add Music Folder",
                    selected = false,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_add_folder",
                    onClick = {
                        onCloseDrawer()
                        onAddMusicFolder()
                    }
                )
                DrawerFlatRow(
                    icon = Icons.Rounded.Visibility,
                    label = "Hidden Songs",
                    badgeText = if (state.hiddenTracks.isNotEmpty()) "${state.hiddenTracks.size}" else null,
                    selected = false,
                    accentColor = accent.primary,
                    accentSoft = accent.tint,
                    testTag = "drawer_item_hidden_songs",
                    onClick = {
                        onCloseDrawer()
                        onOpenHiddenTracks()
                    }
                )
            }

            HorizontalDivider(thickness = 1.dp, color = palette.lineSubtle)

            // Pinned flat Settings footer row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) {
                        onCloseDrawer()
                        onOpenSettings()
                    }
                    .testTag("drawer_item_settings")
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                NexaSettingsGearIcon(
                    tint = palette.inkSilver,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Music Settings",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Crisp flat vertical hairline separating drawer from dimmed backdrop
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(palette.lineSubtle)
        )
    }
}

@Composable
private fun DrawerSectionLabel(
    title: String,
    color: Color
) {
    Text(
        text = title,
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        color = color,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun DrawerFlatRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accentColor: Color,
    accentSoft: Color,
    testTag: String,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    val palette = NexaTheme.colors
    val rowBg = if (selected) accentSoft else Color.Transparent
    val iconTint = if (selected) accentColor else palette.inkSecondary
    val textColor = if (selected) accentColor else palette.inkPrimary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(rowBg)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 14.sp,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badgeText.isNullOrBlank()) {
            Text(
                text = badgeText,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = accentColor
            )
        }
    }
}
