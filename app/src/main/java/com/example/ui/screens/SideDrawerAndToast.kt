package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.LibraryTab
import com.example.ui.MusicPlayerUiState
import com.example.ui.components.AppVectors
import com.example.ui.components.premiumClickable
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderDrawer
import com.example.ui.theme.ErrorToastBg
import com.example.ui.theme.ErrorToastBorder
import com.example.ui.theme.ErrorToastText
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SplashBg
import com.example.ui.theme.SurfaceDrawer
import com.example.ui.theme.SurfaceToast
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ToastBorder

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
    var dragDx by remember { mutableFloatStateOf(0f) }
    var closeTriggered by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .width(276.dp)
            .fillMaxHeight()
            .background(SurfaceDrawer)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragDx = 0f
                        closeTriggered = false
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        if (closeTriggered) return@detectHorizontalDragGestures
                        dragDx += dragAmount
                        if (dragDx < -50f) {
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
            val appName = stringResource(R.string.app_name)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SplashBg),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "$appName Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appName,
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
            .premiumClickable(pressScale = 0.965f, onClick = onClick)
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
fun FloatingToastBanner(
    message: String,
    isError: Boolean = false,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val bgColor = if (isError) ErrorToastBg else SurfaceToast
    val borderColor = if (isError) ErrorToastBorder else ToastBorder
    val textColor = if (isError) ErrorToastText else TextPrimary
    Row(
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 60.dp, start = 16.dp, end = 16.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .testTag(if (isError) "error_banner" else "toast_banner")
            .clickable(onClick = onDismiss)
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
