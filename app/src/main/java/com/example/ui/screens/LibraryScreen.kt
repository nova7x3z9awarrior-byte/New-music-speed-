package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.AudioTrackItem
import com.example.data.LibraryTab
import com.example.data.PlaylistItem
import com.example.data.SortOrder
import com.example.ui.LibraryDisplayState
import com.example.ui.MusicPlayerUiState
import com.example.ui.components.DiamondMoreIcon
import com.example.ui.components.HamburgerMenuIcon
import com.example.ui.components.MusicNoteBoxIcon
import com.example.ui.components.SharpIconButton
import com.example.ui.components.SharpSearchIcon
import com.example.ui.components.TrackArtworkBox
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.ChakraPetchFont
import com.example.ui.theme.DividerColor
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.PlusJakartaSansFont
import com.example.ui.theme.SurfaceDrawer
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.SurfaceMenu
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextSubtle
import com.example.ui.theme.TrackBg

@Composable
fun LibraryScreen(
    state: MusicPlayerUiState,
    displayState: LibraryDisplayState,
    bottomInsetPadding: PaddingValues,
    onOpenDrawer: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectTab: (LibraryTab) -> Unit,
    onSelectGroupFilter: (String?) -> Unit,
    onSelectPlaylist: (String?) -> Unit,
    onTrackClick: (AudioTrackItem, List<AudioTrackItem>) -> Unit,
    onPlayAll: (List<AudioTrackItem>) -> Unit,
    onShuffleAll: (List<AudioTrackItem>) -> Unit,
    onTrackMoreClick: (AudioTrackItem) -> Unit,
    onLoadLocalAudio: () -> Unit,
    onScanDeviceLibrary: () -> Unit,
    onAddMusicFolder: () -> Unit,
    onOpenRecorder: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenSettings: () -> Unit,
    onSortOrderSelected: (SortOrder) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onDeletePlaylistClick: (PlaylistItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    var libMenuExpanded by remember { mutableStateOf(false) }
    var sortDialogOpen by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(state.searchVisible) {
        if (state.searchVisible) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Throwable) {
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .statusBarsPadding()
    ) {
        // Library Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SharpIconButton(
                    onClick = onOpenDrawer,
                    contentDescriptionText = "Menu and Settings",
                    testTagName = "drawer_button",
                    touchSize = 48.dp
                ) {
                    HamburgerMenuIcon(color = TextSecondary, size = 20.dp)
                }

                Text(
                    text = stringResource(R.string.library_title),
                    fontFamily = ChakraPetchFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    letterSpacing = 0.5.sp,
                    color = TextPrimary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SharpIconButton(
                    onClick = onToggleSearch,
                    contentDescriptionText = "Search Songs",
                    testTagName = "search_toggle_button",
                    touchSize = 48.dp
                ) {
                    SharpSearchIcon(
                        color = if (state.searchVisible) accent.primary else TextSecondary,
                        size = 19.dp
                    )
                }

                Box {
                    SharpIconButton(
                        onClick = { libMenuExpanded = true },
                        contentDescriptionText = "Library Options",
                        testTagName = "library_menu_button",
                        touchSize = 48.dp
                    ) {
                        DiamondMoreIcon(color = TextSecondary, size = 20.dp)
                    }

                    DropdownMenu(
                        expanded = libMenuExpanded,
                        onDismissRequest = { libMenuExpanded = false },
                        modifier = Modifier
                            .background(SurfaceMenu)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    ) {
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = "Sort By",
                                        fontFamily = PlusJakartaSansFont,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent.primary
                                    )
                                    Text(
                                        text = state.sortOrder.label,
                                        fontFamily = PlusJakartaSansFont,
                                        fontSize = 11.sp,
                                        color = TextMuted
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Sort,
                                    contentDescription = null,
                                    tint = accent.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                libMenuExpanded = false
                                sortDialogOpen = true
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = DividerColor)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Scan Device Library",
                                    fontFamily = PlusJakartaSansFont,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary
                                )
                            },
                            onClick = {
                                libMenuExpanded = false
                                onScanDeviceLibrary()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Load Local Audio",
                                    fontFamily = PlusJakartaSansFont,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary
                                )
                            },
                            onClick = {
                                libMenuExpanded = false
                                onLoadLocalAudio()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Open Player",
                                    fontFamily = PlusJakartaSansFont,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary
                                )
                            },
                            onClick = {
                                libMenuExpanded = false
                                onOpenPlayer()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Settings",
                                    fontFamily = PlusJakartaSansFont,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = accent.primary
                                )
                            },
                            onClick = {
                                libMenuExpanded = false
                                onOpenSettings()
                            }
                        )
                    }
                }
            }
        }

        // Collapsible Search Bar
        AnimatedVisibility(visible = state.searchVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceInput)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_tracks_hint),
                            fontFamily = PlusJakartaSansFont,
                            fontSize = 14.sp,
                            color = TextDim
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        cursorBrush = SolidColor(accent.primary),
                        textStyle = TextStyle(
                            fontFamily = PlusJakartaSansFont,
                            fontSize = 14.sp,
                            color = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .testTag("library_search_input")
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.clear_action),
                        fontFamily = PlusJakartaSansFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onSearchQueryChange("") }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Category Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            LibraryTab.entries.forEach { tab ->
                val isSelected = tab == state.activeTab
                Column(
                    modifier = Modifier
                        .testTag("tab_${tab.label.lowercase()}")
                        .clickable { onSelectTab(tab) }
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = tab.label,
                        fontFamily = ChakraPetchFont,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 14.5.sp,
                        letterSpacing = 0.35.sp,
                        color = if (isSelected) accent.primary else TextSubtle,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .height(3.dp)
                            .width(if (isSelected) 42.dp else 0.dp)
                            .background(if (isSelected) accent.primary else BgMain)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = DividerColor)

        // Top Linear Loading Bar when scanning
        AnimatedVisibility(visible = state.isScanning) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .testTag("library_scan_progress"),
                color = accent.primary,
                trackColor = TrackBg
            )
        }

        // Content Area
        Box(modifier = Modifier.weight(1f)) {
            val query = state.searchQuery.trim()
            val searchedTracks = displayState.searchedTracks

            when (state.activeTab) {
                LibraryTab.SONGS -> {
                    if (searchedTracks.isEmpty()) {
                        EmptyLibraryState(
                            hasQuery = query.isNotEmpty(),
                            hasPermission = state.hasAudioPermission,
                            isScanning = state.isScanning,
                            onScanDeviceLibrary = onScanDeviceLibrary,
                            onLoadLocalAudio = onLoadLocalAudio
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            PlayShuffleActionBar(
                                trackCount = searchedTracks.size,
                                onPlayAll = { onPlayAll(searchedTracks) },
                                onShuffleAll = { onShuffleAll(searchedTracks) }
                            )
                            TrackListColumn(
                                tracks = searchedTracks,
                                currentTrackId = state.currentTrack?.id,
                                bottomPadding = bottomInsetPadding,
                                onTrackClick = { track -> onTrackClick(track, searchedTracks) },
                                onTrackMoreClick = onTrackMoreClick
                            )
                        }
                    }
                }

                LibraryTab.PLAYLISTS -> {
                    val selectedPlaylist = state.playlists.firstOrNull { it.id == state.selectedPlaylistId }
                    if (selectedPlaylist != null) {
                        val playlistTracks = displayState.activePlaylistTracks
                        Column(modifier = Modifier.fillMaxSize()) {
                            DrillDownHeader(
                                title = selectedPlaylist.name,
                                countLabel = "${playlistTracks.size} tracks",
                                onBack = { onSelectPlaylist(null) }
                            )
                            if (playlistTracks.isEmpty()) {
                                EmptyTabNotice(
                                    title = if (query.isNotEmpty()) "No matching tracks" else "Playlist is empty",
                                    subtitle = if (query.isNotEmpty()) "Try a different search." else "Tap the 3-dots on any song to add it here."
                                )
                            } else {
                                PlayShuffleActionBar(
                                    trackCount = playlistTracks.size,
                                    onPlayAll = { onPlayAll(playlistTracks) },
                                    onShuffleAll = { onShuffleAll(playlistTracks) }
                                )
                                TrackListColumn(
                                    tracks = playlistTracks,
                                    currentTrackId = state.currentTrack?.id,
                                    bottomPadding = bottomInsetPadding,
                                    onTrackClick = { track -> onTrackClick(track, playlistTracks) },
                                    onTrackMoreClick = onTrackMoreClick
                                )
                            }
                        }
                    } else {
                        val summaries = displayState.playlistSummaries
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = bottomInsetPadding.calculateBottomPadding() + 16.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(onClick = onCreatePlaylistClick)
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(accent.tint),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PlaylistAdd,
                                            contentDescription = "Create Playlist",
                                            tint = accent.primary
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "Create New Playlist",
                                            fontFamily = PlusJakartaSansFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            color = accent.primary
                                        )
                                        Text(
                                            text = "Organize custom speed & pitch sets",
                                            fontFamily = PlusJakartaSansFont,
                                            fontSize = 12.sp,
                                            color = TextMuted
                                        )
                                    }
                                }
                                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                            }
                            if (summaries.isEmpty()) {
                                item {
                                    EmptyTabNotice(
                                        title = if (query.isNotEmpty()) "No matching playlists" else "No playlists yet",
                                        subtitle = if (query.isNotEmpty()) "Try another search term." else "Create a playlist above or add songs via the 3-dot menu."
                                    )
                                }
                            } else {
                                items(summaries, key = { it.playlist.id }) { summary ->
                                    val pl = summary.playlist
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectPlaylist(pl.id) }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(SurfaceIcon),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.PlaylistPlay,
                                                contentDescription = null,
                                                tint = accent.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pl.name,
                                                fontFamily = PlusJakartaSansFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 15.sp,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${summary.validTrackCount} songs",
                                                fontFamily = PlusJakartaSansFont,
                                                fontSize = 12.5.sp,
                                                color = TextSubtle
                                            )
                                        }
                                        SharpIconButton(
                                            onClick = { onDeletePlaylistClick(pl) },
                                            contentDescriptionText = "Delete playlist ${pl.name}",
                                            testTagName = "delete_playlist_${pl.id}"
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = null,
                                                tint = TextSubtle,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                                }
                            }
                        }
                    }
                }

                LibraryTab.ALBUMS -> {
                    GroupedTracksView(
                        groups = displayState.albums,
                        selectedGroup = state.selectedGroupFilter,
                        hasQuery = query.isNotEmpty(),
                        currentTrackId = state.currentTrack?.id,
                        bottomPadding = bottomInsetPadding,
                        icon = Icons.Outlined.Album,
                        emptyTitle = if (query.isNotEmpty()) "No matching albums" else "No albums yet",
                        onSelectGroup = onSelectGroupFilter,
                        onTrackClick = onTrackClick,
                        onPlayAll = onPlayAll,
                        onShuffleAll = onShuffleAll,
                        onTrackMoreClick = onTrackMoreClick
                    )
                }

                LibraryTab.ARTISTS -> {
                    GroupedTracksView(
                        groups = displayState.artists,
                        selectedGroup = state.selectedGroupFilter,
                        hasQuery = query.isNotEmpty(),
                        currentTrackId = state.currentTrack?.id,
                        bottomPadding = bottomInsetPadding,
                        icon = Icons.Outlined.Person,
                        emptyTitle = if (query.isNotEmpty()) "No matching artists" else "No artists yet",
                        onSelectGroup = onSelectGroupFilter,
                        onTrackClick = onTrackClick,
                        onPlayAll = onPlayAll,
                        onShuffleAll = onShuffleAll,
                        onTrackMoreClick = onTrackMoreClick
                    )
                }

                LibraryTab.OTHER -> {
                    val grouped = displayState.folders
                    if (state.selectedGroupFilter != null) {
                        GroupedTracksView(
                            groups = grouped,
                            selectedGroup = state.selectedGroupFilter,
                            hasQuery = query.isNotEmpty(),
                            currentTrackId = state.currentTrack?.id,
                            bottomPadding = bottomInsetPadding,
                            icon = Icons.Outlined.Folder,
                            emptyTitle = "No folders yet",
                            onSelectGroup = onSelectGroupFilter,
                            onTrackClick = onTrackClick,
                            onPlayAll = onPlayAll,
                            onShuffleAll = onShuffleAll,
                            onTrackMoreClick = onTrackMoreClick
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = bottomInsetPadding.calculateBottomPadding() + 16.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    QuickOtherChip(
                                        label = "Audio Recorder",
                                        icon = Icons.Outlined.Mic,
                                        onClick = onOpenRecorder,
                                        modifier = Modifier.weight(1f)
                                    )
                                    QuickOtherChip(
                                        label = "Add Folder",
                                        icon = Icons.Outlined.Folder,
                                        onClick = onAddMusicFolder,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                            }
                            if (grouped.isEmpty()) {
                                item {
                                    EmptyTabNotice(
                                        title = if (query.isNotEmpty()) "No matching folders" else "No folders or recordings",
                                        subtitle = if (query.isNotEmpty()) "Try another search term." else "Record audio or add a music folder from above."
                                    )
                                }
                            } else {
                                items(grouped.keys.toList(), key = { it }) { folder ->
                                    val count = grouped[folder]?.size ?: 0
                                    GroupRowItem(
                                        title = folder,
                                        subtitle = "$count audio files",
                                        icon = Icons.Outlined.Folder,
                                        onClick = { onSelectGroupFilter(folder) }
                                    )
                                    HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (sortDialogOpen) {
        SortOrderDialog(
            currentSortOrder = state.sortOrder,
            onSelect = { order ->
                onSortOrderSelected(order)
                sortDialogOpen = false
            },
            onDismiss = { sortDialogOpen = false }
        )
    }
}

@Composable
private fun PlayShuffleActionBar(
    trackCount: Int,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit
) {
    val accent = LocalAppAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgMain)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "$trackCount tracks",
            fontFamily = ChakraPetchFont,
            fontSize = 12.sp,
            color = TextMuted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceIcon)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                    .clickable(onClick = onPlayAll)
                    .testTag("play_all_button")
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = "Play All",
                    tint = TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Play All",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = TextPrimary
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.tint)
                    .border(1.dp, accent.border, RoundedCornerShape(10.dp))
                    .clickable(onClick = onShuffleAll)
                    .testTag("shuffle_all_button")
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shuffle,
                    contentDescription = "Shuffle All",
                    tint = accent.primary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Shuffle",
                    fontFamily = PlusJakartaSansFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = accent.primary
                )
            }
        }
    }
    HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
}

@Composable
private fun SortOrderDialog(
    currentSortOrder: SortOrder,
    onSelect: (SortOrder) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccent.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceSheet)
                .border(1.dp, BorderSheet, RoundedCornerShape(18.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Sort Library By",
                fontFamily = ChakraPetchFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            SortOrder.entries.forEach { order ->
                val active = order == currentSortOrder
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
                        .clickable { onSelect(order) }
                        .testTag("sort_option_${order.name.lowercase()}")
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = order.label,
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = if (active) accent.primary else TextSecondary
                    )
                    if (active) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "Selected",
                            tint = accent.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackListColumn(
    tracks: List<AudioTrackItem>,
    currentTrackId: String?,
    bottomPadding: PaddingValues,
    onTrackClick: (AudioTrackItem) -> Unit,
    onTrackMoreClick: (AudioTrackItem) -> Unit
) {
    val accent = LocalAppAccent.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_song_list"),
        contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 12.dp)
    ) {
        items(tracks, key = { it.id }, contentType = { "track" }) { track ->
            val isCurrent = track.id == currentTrackId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isCurrent) accent.row else BgMain)
                    .clickable { onTrackClick(track) }
                    .padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtworkBox(
                    albumArtUri = track.albumArtUri,
                    iconTint = if (isCurrent) accent.primary else TextSubtle,
                    boxSize = 48.dp,
                    cornerRadius = 12.dp,
                    iconSize = 20.dp
                )

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        color = if (isCurrent) accent.primary else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${track.artist} • ${formatTimeMs(track.durationMs)}",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.5.sp,
                        color = TextSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                SharpIconButton(
                    onClick = { onTrackMoreClick(track) },
                    contentDescriptionText = "Options for ${track.title}",
                    testTagName = "song_more_${track.id}",
                    touchSize = 48.dp
                ) {
                    DiamondMoreIcon(color = TextSubtle, size = 18.dp)
                }
            }
            HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
        }
    }
}

@Composable
private fun GroupedTracksView(
    groups: Map<String, List<AudioTrackItem>>,
    selectedGroup: String?,
    hasQuery: Boolean,
    currentTrackId: String?,
    bottomPadding: PaddingValues,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    emptyTitle: String,
    onSelectGroup: (String?) -> Unit,
    onTrackClick: (AudioTrackItem, List<AudioTrackItem>) -> Unit,
    onPlayAll: (List<AudioTrackItem>) -> Unit,
    onShuffleAll: (List<AudioTrackItem>) -> Unit,
    onTrackMoreClick: (AudioTrackItem) -> Unit
) {
    if (selectedGroup != null) {
        val tracks = groups[selectedGroup].orEmpty()
        Column(modifier = Modifier.fillMaxSize()) {
            DrillDownHeader(
                title = selectedGroup,
                countLabel = "${tracks.size} tracks",
                onBack = { onSelectGroup(null) }
            )
            if (tracks.isEmpty()) {
                EmptyTabNotice(
                    title = if (hasQuery) "No matching tracks" else "No tracks in $selectedGroup",
                    subtitle = if (hasQuery) "Try a different search term or go back." else "No audio files remain in this group."
                )
            } else {
                PlayShuffleActionBar(
                    trackCount = tracks.size,
                    onPlayAll = { onPlayAll(tracks) },
                    onShuffleAll = { onShuffleAll(tracks) }
                )
                TrackListColumn(
                    tracks = tracks,
                    currentTrackId = currentTrackId,
                    bottomPadding = bottomPadding,
                    onTrackClick = { t -> onTrackClick(t, tracks) },
                    onTrackMoreClick = onTrackMoreClick
                )
            }
        }
    } else if (groups.isEmpty()) {
        EmptyTabNotice(title = emptyTitle, subtitle = "Scan device audio or load local tracks.")
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding.calculateBottomPadding() + 12.dp)
        ) {
            items(groups.keys.toList(), key = { it }) { name ->
                val count = groups[name]?.size ?: 0
                GroupRowItem(
                    title = name,
                    subtitle = "$count songs",
                    icon = icon,
                    onClick = { onSelectGroup(name) }
                )
                HorizontalDivider(thickness = 1.dp, color = DividerSubtle)
            }
        }
    }
}

@Composable
private fun GroupRowItem(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val accent = LocalAppAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceIcon),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent.primary)
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = PlusJakartaSansFont,
                fontSize = 12.5.sp,
                color = TextSubtle
            )
        }
    }
}

@Composable
private fun DrillDownHeader(
    title: String,
    countLabel: String,
    onBack: () -> Unit
) {
    val accent = LocalAppAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDrawer)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SharpIconButton(
            onClick = onBack,
            contentDescriptionText = "Back",
            testTagName = "group_back_button"
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = accent.primary
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Column {
            Text(
                text = title,
                fontFamily = PlusJakartaSansFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = countLabel,
                fontFamily = PlusJakartaSansFont,
                fontSize = 12.sp,
                color = TextMuted
            )
        }
    }
    HorizontalDivider(thickness = 1.dp, color = DividerColor)
}

@Composable
private fun QuickOtherChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceIcon)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = accent.primary, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontFamily = PlusJakartaSansFont,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun EmptyLibraryState(
    hasQuery: Boolean,
    hasPermission: Boolean,
    isScanning: Boolean,
    onScanDeviceLibrary: () -> Unit,
    onLoadLocalAudio: () -> Unit
) {
    val accent = LocalAppAccent.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceIcon),
            contentAlignment = Alignment.Center
        ) {
            MusicNoteBoxIcon(color = accent.primary, size = 24.dp)
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = when {
                isScanning -> "Scanning device audio..."
                hasQuery -> "No matching tracks found"
                else -> stringResource(R.string.no_tracks_title)
            },
            fontFamily = ChakraPetchFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )
        if (!hasQuery && !isScanning) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.no_tracks_subtitle),
                fontFamily = PlusJakartaSansFont,
                fontSize = 13.sp,
                color = TextMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.primary)
                        .clickable(onClick = onScanDeviceLibrary)
                        .testTag("empty_scan_button")
                        .padding(horizontal = 16.dp, vertical = 11.dp)
                ) {
                    Text(
                        text = if (hasPermission) "Rescan Library" else "Scan Device",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = BgMain
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceIcon)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .clickable(onClick = onLoadLocalAudio)
                        .testTag("empty_pick_audio_button")
                        .padding(horizontal = 16.dp, vertical = 11.dp)
                ) {
                    Text(
                        text = "Pick Audio",
                        fontFamily = PlusJakartaSansFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyTabNotice(title: String, subtitle: String) {
    val accent = LocalAppAccent.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceIcon),
            contentAlignment = Alignment.Center
        ) {
            MusicNoteBoxIcon(color = accent.primary, size = 20.dp)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            fontFamily = ChakraPetchFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            fontFamily = PlusJakartaSansFont,
            fontSize = 12.5.sp,
            color = TextDim,
            textAlign = TextAlign.Center
        )
    }
}
