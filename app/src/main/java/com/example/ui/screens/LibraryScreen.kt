package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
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
import com.example.ui.components.AppVectors
import com.example.ui.components.DiamondMoreIcon
import com.example.ui.components.EqualizerBars
import com.example.ui.components.HamburgerMenuIcon
import com.example.ui.components.MusicNoteBoxIcon
import com.example.ui.components.SharpChevronRightIcon
import com.example.ui.components.SharpIconButton
import com.example.ui.components.SharpSearchIcon
import com.example.ui.components.TrackArtworkBox
import com.example.ui.components.liquidGlassCapsule
import com.example.ui.components.premiumClickable
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.DividerColor
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceArtInactive
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.SurfaceMenu
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TabBarSurface
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackBg
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Apple Music-inspired OLED Library screen featuring bold display titles,
 * iconic side-by-side Play / Shuffle rounded pills, square-rounded artwork rows
 * with inset hairline dividers, and a bottom navigation tab bar.
 */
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
    onTrackMoreClick: (AudioTrackItem, List<AudioTrackItem>) -> Unit,
    onLoadLocalAudio: () -> Unit,
    onScanDeviceLibrary: () -> Unit,
    onAddMusicFolder: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHiddenTracks: () -> Unit,
    onSortOrderSelected: (SortOrder) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onRenamePlaylistClick: (PlaylistItem) -> Unit,
    onMovePlaylistTrack: (String, Int, Int) -> Unit,
    onDeletePlaylistClick: (PlaylistItem) -> Unit,
    onBackupPlaylists: () -> Unit,
    onRestorePlaylists: () -> Unit,
    onExportPlaylist: (PlaylistItem, Boolean) -> Unit,
    ambientGlowPrimary: Color = Color(0xFF9C2555),
    ambientGlowSecondary: Color = Color(0xFF56237E),
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var libMenuExpanded by remember { mutableStateOf(false) }
    var sortDialogOpen by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val tabs = LibraryTab.entries

    // Preserved LazyListStates across tab switches and pager disposal
    val songsListState = rememberLazyListState()
    val playlistsListState = rememberLazyListState()
    val playlistTracksListState = rememberLazyListState()
    val albumsListState = rememberLazyListState()
    val albumTracksListState = rememberLazyListState()
    val artistsListState = rememberLazyListState()
    val artistTracksListState = rememberLazyListState()
    val foldersListState = rememberLazyListState()
    val folderTracksListState = rememberLazyListState()

    val pagerState = rememberPagerState(
        initialPage = state.activeTab.ordinal.coerceIn(0, tabs.lastIndex),
        pageCount = { tabs.size }
    )

    val currentActiveTab by rememberUpdatedState(state.activeTab)
    val currentOnSelectTab by rememberUpdatedState(onSelectTab)
    val currentOnOpenDrawer by rememberUpdatedState(onOpenDrawer)

    LaunchedEffect(state.activeTab) {
        val targetPage = state.activeTab.ordinal.coerceIn(0, tabs.lastIndex)
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val tab = tabs.getOrNull(settled) ?: return@collect
                if (tab != currentActiveTab) {
                    currentOnSelectTab(tab)
                }
            }
    }

    LaunchedEffect(state.searchVisible) {
        if (state.searchVisible) {
            delay(60L)
            try {
                searchFocusRequester.requestFocus()
                keyboardController?.show()
            } catch (_: Throwable) {
            }
        } else {
            keyboardController?.hide()
        }
    }

    val edgeThresholdPx = with(density) { 24.dp.toPx() }
    val swipeTriggerPx = with(density) { 44.dp.toPx() }
    var overscrollRightPx by remember { mutableFloatStateOf(0f) }

    val drawerNestedScrollConnection = remember(pagerState) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && pagerState.currentPage == 0) {
                    if (available.x > 0f && pagerState.currentPageOffsetFraction <= 0.01f) {
                        overscrollRightPx += available.x
                        if (overscrollRightPx > swipeTriggerPx) {
                            overscrollRightPx = 0f
                            currentOnOpenDrawer()
                        }
                    } else if (available.x < 0f) {
                        overscrollRightPx = 0f
                    }
                } else {
                    overscrollRightPx = 0f
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                overscrollRightPx = 0f
                return Velocity.Zero
            }
        }
    }

    val isDrilledDown = (state.activeTab == LibraryTab.PLAYLISTS && state.selectedPlaylistId != null) ||
        ((state.activeTab == LibraryTab.ALBUMS || state.activeTab == LibraryTab.ARTISTS || state.activeTab == LibraryTab.OTHER) &&
            state.selectedGroupFilter != null)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .statusBarsPadding()
    ) {
        // Large Apple Music Display Header (compact when drilled into a playlist/album/artist/folder)
        if (!isDrilledDown) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tabs.getOrNull(pagerState.currentPage)?.label ?: stringResource(R.string.library_title),
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 31.sp,
                    letterSpacing = (-0.8).sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    SharpIconButton(
                        onClick = onToggleSearch,
                        contentDescriptionText = "Search Songs",
                        testTagName = "search_toggle_button",
                        touchSize = 48.dp,
                        visualCircleSize = 36.dp,
                        visualCircleColor = if (state.searchVisible) accent.tint else SurfaceIcon
                    ) {
                        SharpSearchIcon(
                            color = if (state.searchVisible) accent.primary else accent.primary,
                            size = 17.dp
                        )
                    }

                    Box {
                        SharpIconButton(
                            onClick = { libMenuExpanded = true },
                            contentDescriptionText = "Library Options",
                            testTagName = "library_menu_button",
                            touchSize = 48.dp,
                            visualCircleSize = 36.dp,
                            visualCircleColor = SurfaceIcon
                        ) {
                            DiamondMoreIcon(color = accent.primary, size = 18.dp)
                        }

                        DropdownMenu(
                            expanded = libMenuExpanded,
                            onDismissRequest = { libMenuExpanded = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = SurfaceMenu,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = "Sort By",
                                            fontFamily = InterFont,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = accent.primary
                                        )
                                        Text(
                                            text = state.sortOrder.label,
                                            fontFamily = InterFont,
                                            fontSize = 11.5.sp,
                                            color = TextMuted
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = AppVectors.Sort,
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
                            HorizontalDivider(thickness = 0.5.dp, color = BorderSheet)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Scan Device Library",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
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
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
                                    )
                                },
                                onClick = {
                                    libMenuExpanded = false
                                    onLoadLocalAudio()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Hidden Songs",
                                            fontFamily = InterFont,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextPrimary
                                        )
                                        if (state.hiddenTracks.isNotEmpty()) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${state.hiddenTracks.size}",
                                                fontFamily = OutfitFont,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = accent.primary
                                            )
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = AppVectors.Visibility,
                                        contentDescription = null,
                                        tint = if (state.hiddenTracks.isNotEmpty()) accent.primary else TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.testTag("library_menu_hidden_songs"),
                                onClick = {
                                    libMenuExpanded = false
                                    onOpenHiddenTracks()
                                }
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = BorderSheet)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Settings",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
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

                    SharpIconButton(
                        onClick = onOpenDrawer,
                        contentDescriptionText = "Menu and Settings",
                        testTagName = "drawer_button",
                        touchSize = 48.dp,
                        visualCircleSize = 36.dp,
                        visualCircleColor = SurfaceIcon
                    ) {
                        HamburgerMenuIcon(color = TextPrimary, size = 16.dp)
                    }
                }
            }
        }

        // Collapsible Compact Apple Music Search Bar (always-visible X close)
        AnimatedVisibility(visible = state.searchVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = if (isDrilledDown) 10.dp else 0.dp, bottom = 10.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceInput)
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SharpSearchIcon(color = TextMuted, size = 16.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_tracks_hint),
                            fontFamily = InterFont,
                            fontSize = 14.5.sp,
                            color = TextDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        cursorBrush = SolidColor(accent.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                        textStyle = TextStyle(
                            fontFamily = InterFont,
                            fontSize = 14.5.sp,
                            color = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .testTag("library_search_input")
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(CircleShape)
                            .premiumClickable(pressScale = 0.94f) { onSearchQueryChange("") }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.clear_action),
                            fontFamily = InterFont,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent.primary
                        )
                    }
                }
                SharpIconButton(
                    onClick = {
                        keyboardController?.hide()
                        onToggleSearch()
                    },
                    contentDescriptionText = "Close search",
                    testTagName = "library_search_close_button",
                    touchSize = 48.dp,
                    visualCircleSize = 30.dp,
                    visualCircleColor = Color.Transparent
                ) {
                    Icon(
                        imageVector = AppVectors.Close,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Top Linear Loading Bar + Pulsing Status Label when scanning
        AnimatedVisibility(visible = state.isScanning) {
            val scanPulse = rememberInfiniteTransition(label = "scanPulse")
            val textAlpha by scanPulse.animateFloat(
                initialValue = 0.45f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 750),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "scanTextAlpha"
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .testTag("library_scan_progress"),
                    color = accent.primary,
                    trackColor = TrackBg
                )
                Text(
                    text = "Scanning library…",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = accent.primary.copy(alpha = textAlpha),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                )
            }
        }

        // Swipeable Main Content Area
        Box(
            modifier = Modifier
                .weight(1f)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val startX = down.position.x
                        val startY = down.position.y
                        val fromLeftEdge = startX < edgeThresholdPx
                        var triggered = false
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val dx = change.position.x - startX
                            val dy = change.position.y - startY
                            if (!triggered && fromLeftEdge && dx > swipeTriggerPx && abs(dx) > abs(dy) * 1.6f) {
                                triggered = true
                                change.consume()
                                currentOnOpenDrawer()
                                break
                            }
                        }
                    }
                }
                .nestedScroll(drawerNestedScrollConnection)
        ) {
            val query = state.searchQuery.trim()
            val searchedTracks = displayState.searchedTracks

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 2
            ) { pageIndex ->
                when (tabs[pageIndex]) {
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
                            TrackListColumn(
                                tracks = searchedTracks,
                                currentTrackId = state.currentTrack?.id,
                                isPlaying = state.isPlaying,
                                bottomPadding = bottomInsetPadding,
                                onTrackClick = { track -> onTrackClick(track, searchedTracks) },
                                onTrackMoreClick = { track -> onTrackMoreClick(track, searchedTracks) },
                                listState = songsListState,
                                headerContent = {
                                    ApplePlayShuffleRow(
                                        onPlayAll = { onPlayAll(searchedTracks) },
                                        onShuffleAll = { onShuffleAll(searchedTracks) },
                                        trackCountLabel = "${searchedTracks.size} ${if (searchedTracks.size == 1) "song" else "songs"}",
                                        onSortClick = { sortDialogOpen = true },
                                        sortLabel = state.sortOrder.label
                                    )
                                }
                            )
                        }
                    }

                    LibraryTab.PLAYLISTS -> {
                        val selectedPlaylist = state.playlists.firstOrNull { it.id == state.selectedPlaylistId }
                        if (selectedPlaylist != null) {
                            val playlistTracks = displayState.activePlaylistTracks
                            Column(modifier = Modifier.fillMaxSize()) {
                                DrillDownHeader(
                                    title = selectedPlaylist.name,
                                    countLabel = "${playlistTracks.size} ${if (playlistTracks.size == 1) "song" else "songs"}",
                                    onBack = { onSelectPlaylist(null) },
                                    onPlayAll = if (playlistTracks.isNotEmpty()) {
                                        { onPlayAll(playlistTracks) }
                                    } else null,
                                    onShuffleAll = if (playlistTracks.isNotEmpty()) {
                                        { onShuffleAll(playlistTracks) }
                                    } else null,
                                    onRename = if (!selectedPlaylist.isFavorites) {
                                        { onRenamePlaylistClick(selectedPlaylist) }
                                    } else null,
                                    onExportM3u8 = if (playlistTracks.isNotEmpty()) {
                                        { onExportPlaylist(selectedPlaylist, true) }
                                    } else null,
                                    onExportJson = if (playlistTracks.isNotEmpty()) {
                                        { onExportPlaylist(selectedPlaylist, false) }
                                    } else null
                                )
                                if (playlistTracks.isEmpty()) {
                                    EmptyTabNotice(
                                        title = if (query.isNotEmpty()) "No matching tracks" else "Playlist is empty",
                                        subtitle = if (query.isNotEmpty()) {
                                            "Try a different search."
                                        } else if (selectedPlaylist.isFavorites) {
                                            "Tap the heart inside the player or 3-dots on any song to add favorites."
                                        } else {
                                            "Tap the 3-dots on any song to add it here."
                                        }
                                    )
                                } else {
                                    TrackListColumn(
                                        tracks = playlistTracks,
                                        currentTrackId = state.currentTrack?.id,
                                        isPlaying = state.isPlaying,
                                        bottomPadding = bottomInsetPadding,
                                        onTrackClick = { track -> onTrackClick(track, playlistTracks) },
                                        onTrackMoreClick = { track -> onTrackMoreClick(track, playlistTracks) },
                                        listState = playlistTracksListState,
                                        onMoveUp = if (query.isEmpty()) { idx ->
                                            onMovePlaylistTrack(selectedPlaylist.id, idx, idx - 1)
                                        } else null,
                                        onMoveDown = if (query.isEmpty()) { idx ->
                                            onMovePlaylistTrack(selectedPlaylist.id, idx, idx + 1)
                                        } else null
                                    )
                                }
                            }
                        } else {
                            val summaries = displayState.playlistSummaries
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = playlistsListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 28.dp,
                                        top = 4.dp,
                                        bottom = bottomInsetPadding.calculateBottomPadding() + 16.dp
                                    )
                                ) {
                                    item {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(SurfaceIcon)
                                                .premiumClickable(pressScale = 0.975f, onClick = onCreatePlaylistClick)
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(accent.primary),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = AppVectors.PlaylistAdd,
                                                    contentDescription = "Create Playlist",
                                                    tint = accent.onPrimary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = "New Playlist",
                                                    fontFamily = OutfitFont,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 16.sp,
                                                    color = accent.primary
                                                )
                                                Text(
                                                    text = "Save custom song collections",
                                                    fontFamily = InterFont,
                                                    fontSize = 12.5.sp,
                                                    color = TextMuted
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                    }
                                    item {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AppleActionPill(
                                                label = "Backup",
                                                icon = AppVectors.FileDownload,
                                                onClick = onBackupPlaylists,
                                                testTagName = "playlists_backup_button",
                                                modifier = Modifier.weight(1f)
                                            )
                                            AppleActionPill(
                                                label = "Restore",
                                                icon = AppVectors.FileUpload,
                                                onClick = onRestorePlaylists,
                                                testTagName = "playlists_restore_button",
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(14.dp))
                                    }
                                    if (summaries.isEmpty()) {
                                        item {
                                            EmptyTabNotice(
                                                title = if (query.isNotEmpty()) "No matching playlists" else "No playlists yet",
                                                subtitle = if (query.isNotEmpty()) "Try another search term." else "Create a playlist above or add songs via the 3-dot menu."
                                            )
                                        }
                                    } else {
                                        itemsIndexed(summaries, key = { _, it -> it.playlist.id }) { idx, summary ->
                                            val pl = summary.playlist
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 66.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .premiumClickable(pressScale = 0.985f) { onSelectPlaylist(pl.id) }
                                                        .padding(vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(50.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(
                                                                if (pl.isFavorites) accent.tint else SurfaceIcon
                                                            ),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = if (pl.isFavorites) AppVectors.Favorite else AppVectors.PlaylistPlay,
                                                            contentDescription = null,
                                                            tint = accent.primary,
                                                            modifier = Modifier.size(22.dp)
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(14.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = pl.name,
                                                            fontFamily = OutfitFont,
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 16.sp,
                                                            color = TextPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${summary.validTrackCount} ${if (summary.validTrackCount == 1) "song" else "songs"}",
                                                            fontFamily = InterFont,
                                                            fontSize = 13.sp,
                                                            color = TextMuted
                                                        )
                                                    }
                                                    if (!pl.isFavorites) {
                                                        SharpIconButton(
                                                            onClick = { onRenamePlaylistClick(pl) },
                                                            contentDescriptionText = "Rename playlist ${pl.name}",
                                                            testTagName = "rename_playlist_${pl.id}"
                                                        ) {
                                                            Icon(
                                                                imageVector = AppVectors.EditRename,
                                                                contentDescription = null,
                                                                tint = TextMuted,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                        SharpIconButton(
                                                            onClick = { onDeletePlaylistClick(pl) },
                                                            contentDescriptionText = "Delete playlist ${pl.name}",
                                                            testTagName = "delete_playlist_${pl.id}"
                                                        ) {
                                                            Icon(
                                                                imageVector = AppVectors.DeleteOutline,
                                                                contentDescription = null,
                                                                tint = TextMuted,
                                                                modifier = Modifier.size(19.dp)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    SharpChevronRightIcon(
                                                        color = TextDim,
                                                        size = 16.dp
                                                    )
                                                }
                                                if (idx < summaries.lastIndex) {
                                                    HorizontalDivider(
                                                        thickness = 0.5.dp,
                                                        color = DividerSubtle,
                                                        modifier = Modifier.padding(start = 64.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                LazyListFastScrollbar(
                                    listState = playlistsListState,
                                    bottomInsetDp = bottomInsetPadding.calculateBottomPadding(),
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                )
                            }
                        }
                    }

                    LibraryTab.ALBUMS -> {
                        GroupedTracksView(
                            groups = displayState.albums,
                            selectedGroup = state.selectedGroupFilter,
                            hasQuery = query.isNotEmpty(),
                            currentTrackId = state.currentTrack?.id,
                            isPlaying = state.isPlaying,
                            bottomPadding = bottomInsetPadding,
                            icon = AppVectors.Album,
                            emptyTitle = if (query.isNotEmpty()) "No matching albums" else "No albums yet",
                            onSelectGroup = onSelectGroupFilter,
                            onTrackClick = onTrackClick,
                            onPlayAll = onPlayAll,
                            onShuffleAll = onShuffleAll,
                            onTrackMoreClick = onTrackMoreClick,
                            groupListState = albumsListState,
                            tracksListState = albumTracksListState
                        )
                    }

                    LibraryTab.ARTISTS -> {
                        GroupedTracksView(
                            groups = displayState.artists,
                            selectedGroup = state.selectedGroupFilter,
                            hasQuery = query.isNotEmpty(),
                            currentTrackId = state.currentTrack?.id,
                            isPlaying = state.isPlaying,
                            bottomPadding = bottomInsetPadding,
                            icon = AppVectors.Person,
                            emptyTitle = if (query.isNotEmpty()) "No matching artists" else "No artists yet",
                            onSelectGroup = onSelectGroupFilter,
                            onTrackClick = onTrackClick,
                            onPlayAll = onPlayAll,
                            onShuffleAll = onShuffleAll,
                            onTrackMoreClick = onTrackMoreClick,
                            groupListState = artistsListState,
                            tracksListState = artistTracksListState
                        )
                    }

                    LibraryTab.OTHER -> {
                        val grouped = displayState.folders
                        val folderKeys = remember(grouped) { grouped.keys.toList() }
                        if (state.selectedGroupFilter != null) {
                            GroupedTracksView(
                                groups = grouped,
                                selectedGroup = state.selectedGroupFilter,
                                hasQuery = query.isNotEmpty(),
                                currentTrackId = state.currentTrack?.id,
                                isPlaying = state.isPlaying,
                                bottomPadding = bottomInsetPadding,
                                icon = AppVectors.Folder,
                                emptyTitle = "No folders yet",
                                onSelectGroup = onSelectGroupFilter,
                                onTrackClick = onTrackClick,
                                onPlayAll = onPlayAll,
                                onShuffleAll = onShuffleAll,
                                onTrackMoreClick = onTrackMoreClick,
                                groupListState = foldersListState,
                                tracksListState = folderTracksListState
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = foldersListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 28.dp,
                                        top = 4.dp,
                                        bottom = bottomInsetPadding.calculateBottomPadding() + 16.dp
                                    )
                                ) {
                                    item {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AppleActionPill(
                                                label = "Pick Audio",
                                                icon = AppVectors.AudioFile,
                                                onClick = onLoadLocalAudio,
                                                modifier = Modifier.weight(1f)
                                            )
                                            AppleActionPill(
                                                label = "Add Folder",
                                                icon = AppVectors.Folder,
                                                onClick = onAddMusicFolder,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    if (grouped.isEmpty()) {
                                        item {
                                            EmptyTabNotice(
                                                title = if (query.isNotEmpty()) "No matching folders" else "No folders yet",
                                                subtitle = if (query.isNotEmpty()) "Try another search term." else "Add a music folder or pick audio files from above."
                                            )
                                        }
                                    } else {
                                        itemsIndexed(folderKeys, key = { _, it -> it }) { idx, folder ->
                                            val count = grouped[folder]?.size ?: 0
                                            GroupRowItem(
                                                title = folder,
                                                subtitle = "$count ${if (count == 1) "file" else "files"}",
                                                icon = AppVectors.Folder,
                                                onClick = { onSelectGroupFilter(folder) }
                                            )
                                            if (idx < folderKeys.lastIndex) {
                                                HorizontalDivider(
                                                    thickness = 0.5.dp,
                                                    color = DividerSubtle,
                                                    modifier = Modifier.padding(start = 64.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                LazyListFastScrollbar(
                                    listState = foldersListState,
                                    bottomInsetDp = bottomInsetPadding.calculateBottomPadding(),
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                )
                            }
                        }
                    }
                }
            }

            // Luminous ambient color bleed blooming behind BOTH the floating tab pill & Mini Player
            val bottomGlowHeight = bottomInsetPadding.calculateBottomPadding() + 96.dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomGlowHeight)
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val baseFade = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.36f to ambientGlowPrimary.copy(alpha = 0.09f),
                            0.68f to ambientGlowPrimary.copy(alpha = 0.24f),
                            1.0f to Color(0xFF040304).copy(alpha = 0.88f)
                        )
                        val leftPool = Brush.radialGradient(
                            colors = listOf(
                                ambientGlowPrimary.copy(alpha = 0.56f),
                                ambientGlowPrimary.copy(alpha = 0.18f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.24f, h * 0.72f),
                            radius = w * 0.56f
                        )
                        val rightPool = Brush.radialGradient(
                            colors = listOf(
                                ambientGlowSecondary.copy(alpha = 0.50f),
                                ambientGlowSecondary.copy(alpha = 0.16f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.76f, h * 0.68f),
                            radius = w * 0.56f
                        )
                        val centerBloom = Brush.radialGradient(
                            colors = listOf(
                                accent.primary.copy(alpha = 0.30f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.50f, h * 0.86f),
                            radius = w * 0.48f
                        )
                        onDrawBehind {
                            drawRect(brush = baseFade)
                            drawRect(brush = leftPool)
                            drawRect(brush = rightPool)
                            drawRect(brush = centerBloom)
                        }
                    }
            )

            // Single Full-Width Floating iOS 26 Liquid Glass Bottom Tab Pill
            AppleMusicTabBar(
                tabs = tabs,
                selectedIndex = pagerState.currentPage,
                primaryGlow = ambientGlowPrimary,
                secondaryGlow = ambientGlowSecondary,
                onTabSelected = { index, tab ->
                    onSelectTab(tab)
                    scope.launch {
                        pagerState.animateScrollToPage(index)
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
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
private fun AppleMusicTabBar(
    tabs: List<LibraryTab>,
    selectedIndex: Int,
    primaryGlow: Color,
    secondaryGlow: Color,
    onTabSelected: (Int, LibraryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val activeBubbleBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.28f),
                Color.White.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.10f)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .liquidGlassCapsule(
                    primaryGlow = primaryGlow,
                    secondaryGlow = secondaryGlow,
                    baseAlpha = 0.46f
                )
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                val tint = if (selected) accent.primary else TextPrimary
                val iconVec = when (tab) {
                    LibraryTab.SONGS -> if (selected) AppVectors.LibraryMusicFilled else AppVectors.LibraryMusic
                    LibraryTab.PLAYLISTS -> if (selected) AppVectors.PlaylistPlayFilled else AppVectors.PlaylistPlay
                    LibraryTab.ALBUMS -> if (selected) AppVectors.AlbumFilled else AppVectors.Album
                    LibraryTab.ARTISTS -> if (selected) AppVectors.PersonFilled else AppVectors.Person
                    LibraryTab.OTHER -> if (selected) AppVectors.FolderFilled else AppVectors.Folder
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .then(
                            if (selected) Modifier.background(activeBubbleBrush) else Modifier
                        )
                        .testTag("tab_${tab.label.lowercase()}")
                        .semantics {
                            role = Role.Tab
                            contentDescription = tab.label
                        }
                        .premiumClickable(pressScale = 0.90f) {
                            onTabSelected(index, tab)
                        }
                        .padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = iconVec,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        fontFamily = InterFont,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = (-0.2).sp,
                        color = tint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ApplePlayShuffleRow(
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    trackCountLabel: String? = null,
    onSortClick: (() -> Unit)? = null,
    sortLabel: String? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppleActionPill(
                label = "Play",
                icon = AppVectors.PlayArrow,
                onClick = onPlayAll,
                testTagName = "play_all_button",
                modifier = Modifier.weight(1f)
            )
            AppleActionPill(
                label = "Shuffle",
                icon = AppVectors.Shuffle,
                onClick = onShuffleAll,
                testTagName = "shuffle_all_button",
                modifier = Modifier.weight(1f)
            )
        }
        if (trackCountLabel != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = trackCountLabel,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = TextMuted
                )
                if (onSortClick != null && sortLabel != null) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .premiumClickable(pressScale = 0.94f, onClick = onSortClick)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = AppVectors.Sort,
                            contentDescription = "Sort order",
                            tint = LocalAppAccent.current.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = sortLabel,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = LocalAppAccent.current.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppleActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTagName: String? = null
) {
    val accent = LocalAppAccent.current
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceIcon)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .premiumClickable(pressScale = 0.96f, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent.primary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontFamily = OutfitFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.5.sp,
            color = accent.primary,
            maxLines = 1
        )
    }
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
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceSheet)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Sort By",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = TextPrimary,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            SortOrder.entries.forEachIndexed { idx, order ->
                val active = order == currentSortOrder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) accent.tint else Color.Transparent)
                        .premiumClickable(pressScale = 0.97f) { onSelect(order) }
                        .testTag("sort_option_${order.name.lowercase()}")
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = order.label,
                        fontFamily = InterFont,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 15.sp,
                        color = if (active) accent.primary else TextPrimary
                    )
                    if (active) {
                        Icon(
                            imageVector = AppVectors.Check,
                            contentDescription = "Selected",
                            tint = accent.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                if (idx < SortOrder.entries.lastIndex && !active) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = DividerSubtle,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackListColumn(
    tracks: List<AudioTrackItem>,
    currentTrackId: String?,
    isPlaying: Boolean,
    bottomPadding: PaddingValues,
    onTrackClick: (AudioTrackItem) -> Unit,
    onTrackMoreClick: (AudioTrackItem) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    headerContent: (@Composable () -> Unit)? = null,
    onMoveUp: ((Int) -> Unit)? = null,
    onMoveDown: ((Int) -> Unit)? = null
) {
    val accent = LocalAppAccent.current
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("library_song_list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 28.dp,
                top = 4.dp,
                bottom = bottomPadding.calculateBottomPadding() + 14.dp
            )
        ) {
            if (headerContent != null) {
                item(key = "header_actions") {
                    headerContent()
                }
            }
            itemsIndexed(tracks, key = { _, it -> it.id }, contentType = { _, _ -> "track" }) { idx, track ->
                val isCurrent = track.id == currentTrackId
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .premiumClickable(pressScale = 0.985f) { onTrackClick(track) }
                            .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            TrackArtworkBox(
                                trackUri = track.uri,
                                iconTint = accent.primary,
                                boxSize = 48.dp,
                                iconSize = 20.dp,
                                shape = RoundedCornerShape(8.dp),
                                backgroundColor = SurfaceArtInactive
                            )
                            if (isCurrent) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = 0.50f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    EqualizerBars(
                                        isPlaying = isPlaying,
                                        color = accent.primary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.5.sp,
                                letterSpacing = (-0.2).sp,
                                color = if (isCurrent) accent.primary else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${track.artist} · ${formatTimeMs(track.durationMs)}",
                                style = TextStyle(
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 13.sp,
                                    color = TextMuted,
                                    fontFeatureSettings = "tnum"
                                ),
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
                            DiamondMoreIcon(
                                color = TextMuted,
                                size = 18.dp
                            )
                        }
                    }

                    if (idx < tracks.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = DividerSubtle,
                            modifier = Modifier.padding(start = 62.dp, end = 10.dp)
                        )
                    }
                }
            }
        }
        LazyListFastScrollbar(
            listState = listState,
            bottomInsetDp = bottomPadding.calculateBottomPadding(),
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun LazyListFastScrollbar(
    listState: LazyListState,
    bottomInsetDp: Dp,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val canScroll by remember(listState) {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    if (!canScroll) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }

    val minThumbPx = with(density) { 40.dp.toPx() }
    val maxThumbPx = with(density) { 88.dp.toPx() }

    val layoutSnapshot by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            if (total <= 1 || visible.isEmpty()) {
                0f to 0.25f
            } else {
                val first = visible.first()
                val avgItemHeight = (visible.sumOf { it.size }.toFloat() / visible.size).coerceAtLeast(1f)
                val viewportHeight = (info.viewportEndOffset - info.viewportStartOffset).toFloat().coerceAtLeast(1f)
                val visibleCount = viewportHeight / avgItemHeight
                val maxScrollIndex = (total - visibleCount).coerceAtLeast(1f)
                val current = first.index + (-first.offset / first.size.toFloat().coerceAtLeast(1f))
                val frac = (current / maxScrollIndex).coerceIn(0f, 1f)
                val ratio = (visibleCount / total.toFloat()).coerceIn(0.08f, 0.4f)
                frac to ratio
            }
        }
    }

    val scrollFraction = layoutSnapshot.first
    val thumbRatio = layoutSnapshot.second
    val displayFraction = if (isDragging) dragFraction else scrollFraction

    val thumbHeightPx = (trackHeightPx * thumbRatio)
        .coerceIn(minThumbPx, maxThumbPx)
        .coerceAtMost(trackHeightPx * 0.6f)
    val travelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
    val latestThumbHeightPx by rememberUpdatedState(thumbHeightPx)
    val latestTravelPx by rememberUpdatedState(travelPx)
    var scrollJob by remember { mutableStateOf<Job?>(null) }

    fun scrollToFraction(f: Float) {
        val clamped = f.coerceIn(0f, 1f)
        val info = listState.layoutInfo
        val total = info.totalItemsCount
        val visible = info.visibleItemsInfo
        if (total <= 1 || visible.isEmpty()) return
        scrollJob?.cancel()
        if (clamped >= 0.995f) {
            scrollJob = scope.launch {
                listState.scrollToItem(total - 1)
            }
            return
        }
        val avgItemHeight = (visible.sumOf { it.size }.toFloat() / visible.size).coerceAtLeast(1f)
        val viewportHeight = (info.viewportEndOffset - info.viewportStartOffset).toFloat().coerceAtLeast(1f)
        val visibleCount = viewportHeight / avgItemHeight
        val maxScrollIndex = (total - visibleCount).coerceAtLeast(0f)
        val targetPos = (clamped * maxScrollIndex).coerceIn(0f, (total - 1).toFloat())
        val index = targetPos.toInt().coerceIn(0, total - 1)
        val offsetPx = ((targetPos - index) * avgItemHeight).roundToInt()
        scrollJob = scope.launch {
            listState.scrollToItem(index, offsetPx)
        }
    }

    val thumbWidthDp by animateDpAsState(
        targetValue = if (isDragging) 5.5.dp else 3.5.dp,
        animationSpec = tween(durationMillis = 140),
        label = "fastScrollThumbWidth"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDragging) {
            accent.primary
        } else if (listState.isScrollInProgress) {
            Color.White.copy(alpha = 0.55f)
        } else {
            TextDim.copy(alpha = 0.40f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "fastScrollThumbColor"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(top = 6.dp, bottom = bottomInsetDp + 14.dp)
            .width(28.dp)
            .testTag("library_fast_scrollbar")
            .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(listState) {
                detectTapGestures { offset ->
                    val frac = ((offset.y - latestThumbHeightPx * 0.5f) / latestTravelPx).coerceIn(0f, 1f)
                    dragFraction = frac
                    scrollToFraction(frac)
                }
            }
            .pointerInput(listState) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val frac = ((offset.y - latestThumbHeightPx * 0.5f) / latestTravelPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        scrollToFraction(frac)
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val frac = ((change.position.y - latestThumbHeightPx * 0.5f) / latestTravelPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        scrollToFraction(frac)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val thumbW = thumbWidthDp.toPx()
            val rightPad = 3.dp.toPx()
            val topY = (displayFraction * travelPx).coerceIn(0f, (size.height - thumbHeightPx).coerceAtLeast(0f))
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(x = (size.width - thumbW - rightPad).coerceAtLeast(0f), y = topY),
                size = Size(width = thumbW, height = thumbHeightPx),
                cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
            )
        }
    }
}

@Composable
private fun GroupedTracksView(
    groups: Map<String, List<AudioTrackItem>>,
    selectedGroup: String?,
    hasQuery: Boolean,
    currentTrackId: String?,
    isPlaying: Boolean,
    bottomPadding: PaddingValues,
    icon: ImageVector,
    emptyTitle: String,
    onSelectGroup: (String?) -> Unit,
    onTrackClick: (AudioTrackItem, List<AudioTrackItem>) -> Unit,
    onPlayAll: (List<AudioTrackItem>) -> Unit,
    onShuffleAll: (List<AudioTrackItem>) -> Unit,
    onTrackMoreClick: (AudioTrackItem, List<AudioTrackItem>) -> Unit,
    groupListState: LazyListState = rememberLazyListState(),
    tracksListState: LazyListState = rememberLazyListState()
) {
    val groupKeys = remember(groups) { groups.keys.toList() }
    if (selectedGroup != null) {
        val tracks = groups[selectedGroup].orEmpty()
        Column(modifier = Modifier.fillMaxSize()) {
            DrillDownHeader(
                title = selectedGroup,
                countLabel = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
                onBack = { onSelectGroup(null) },
                onPlayAll = if (tracks.isNotEmpty()) {
                    { onPlayAll(tracks) }
                } else null,
                onShuffleAll = if (tracks.isNotEmpty()) {
                    { onShuffleAll(tracks) }
                } else null
            )
            if (tracks.isEmpty()) {
                EmptyTabNotice(
                    title = if (hasQuery) "No matching tracks" else "No tracks in $selectedGroup",
                    subtitle = if (hasQuery) "Try a different search term or go back." else "No audio files remain in this group."
                )
            } else {
                TrackListColumn(
                    tracks = tracks,
                    currentTrackId = currentTrackId,
                    isPlaying = isPlaying,
                    bottomPadding = bottomPadding,
                    onTrackClick = { t -> onTrackClick(t, tracks) },
                    onTrackMoreClick = { t -> onTrackMoreClick(t, tracks) },
                    listState = tracksListState
                )
            }
        }
    } else if (groups.isEmpty()) {
        EmptyTabNotice(title = emptyTitle, subtitle = "Scan device audio or load local tracks.")
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = groupListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 28.dp,
                    top = 4.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 14.dp
                )
            ) {
                itemsIndexed(groupKeys, key = { _, it -> it }) { idx, name ->
                    val count = groups[name]?.size ?: 0
                    GroupRowItem(
                        title = name,
                        subtitle = "$count ${if (count == 1) "song" else "songs"}",
                        icon = icon,
                        onClick = { onSelectGroup(name) }
                    )
                    if (idx < groupKeys.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = DividerSubtle,
                            modifier = Modifier.padding(start = 64.dp)
                        )
                    }
                }
            }
            LazyListFastScrollbar(
                listState = groupListState,
                bottomInsetDp = bottomPadding.calculateBottomPadding(),
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

@Composable
private fun GroupRowItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val accent = LocalAppAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .clip(RoundedCornerShape(10.dp))
            .premiumClickable(pressScale = 0.985f, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceIcon),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent.primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = TextMuted
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        SharpChevronRightIcon(
            color = TextDim,
            size = 16.dp
        )
    }
}

@Composable
private fun DrillDownHeader(
    title: String,
    countLabel: String,
    onBack: () -> Unit,
    onPlayAll: (() -> Unit)? = null,
    onShuffleAll: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onExportM3u8: (() -> Unit)? = null,
    onExportJson: (() -> Unit)? = null
) {
    val accent = LocalAppAccent.current
    var exportMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .testTag("group_back_button")
                    .semantics { contentDescription = "Back" }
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
                    text = "Back",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    color = accent.primary
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (onExportM3u8 != null || onExportJson != null) {
                Box {
                    SharpIconButton(
                        onClick = { exportMenuOpen = true },
                        contentDescriptionText = "Export playlist",
                        testTagName = "playlist_export_button",
                        touchSize = 48.dp,
                        visualCircleSize = 36.dp,
                        visualCircleColor = SurfaceIcon
                    ) {
                        Icon(
                            imageVector = AppVectors.FileDownload,
                            contentDescription = null,
                            tint = accent.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = exportMenuOpen,
                        onDismissRequest = { exportMenuOpen = false },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = SurfaceMenu,
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp
                    ) {
                        if (onExportM3u8 != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Export as M3U8",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        color = TextPrimary
                                    )
                                },
                                onClick = {
                                    exportMenuOpen = false
                                    onExportM3u8()
                                }
                            )
                        }
                        if (onExportJson != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Export as JSON",
                                        fontFamily = InterFont,
                                        fontSize = 14.sp,
                                        color = TextPrimary
                                    )
                                },
                                onClick = {
                                    exportMenuOpen = false
                                    onExportJson()
                                }
                            )
                        }
                    }
                }
            }
            if (onRename != null) {
                SharpIconButton(
                    onClick = onRename,
                    contentDescriptionText = "Rename playlist",
                    testTagName = "rename_playlist_header_button",
                    touchSize = 48.dp,
                    visualCircleSize = 36.dp,
                    visualCircleColor = SurfaceIcon
                ) {
                    Icon(
                        imageVector = AppVectors.EditRename,
                        contentDescription = null,
                        tint = accent.primary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, top = 6.dp, bottom = 10.dp)
        ) {
            Text(
                text = title,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                letterSpacing = (-0.5).sp,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = countLabel,
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = TextMuted
            )
        }

        if (onPlayAll != null && onShuffleAll != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppleActionPill(
                    label = "Play",
                    icon = AppVectors.PlayArrow,
                    onClick = onPlayAll,
                    testTagName = "play_all_button",
                    modifier = Modifier.weight(1f)
                )
                AppleActionPill(
                    label = "Shuffle",
                    icon = AppVectors.Shuffle,
                    onClick = onShuffleAll,
                    testTagName = "shuffle_all_button",
                    modifier = Modifier.weight(1f)
                )
            }
        }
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
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceIcon),
            contentAlignment = Alignment.Center
        ) {
            MusicNoteBoxIcon(color = accent.primary, size = 28.dp)
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = when {
                isScanning -> "Scanning device audio..."
                hasQuery -> "No matching songs"
                else -> stringResource(R.string.no_tracks_title)
            },
            fontFamily = OutfitFont,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )
        if (!hasQuery && !isScanning) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.no_tracks_subtitle),
                fontFamily = InterFont,
                fontSize = 14.sp,
                color = TextMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.primary)
                        .premiumClickable(pressScale = 0.95f, onClick = onScanDeviceLibrary)
                        .testTag("empty_scan_button")
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (hasPermission) "Rescan Library" else "Scan Device",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = accent.onPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceIcon)
                        .premiumClickable(pressScale = 0.95f, onClick = onLoadLocalAudio)
                        .testTag("empty_pick_audio_button")
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Pick Audio",
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = accent.primary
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
            .padding(horizontal = 28.dp, vertical = 52.dp),
        horizontalAlignment = Alignment.CenterHorizontally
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
            text = title,
            fontFamily = OutfitFont,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = subtitle,
            fontFamily = InterFont,
            fontSize = 13.5.sp,
            color = TextMuted,
            textAlign = TextAlign.Center
        )
    }
}
