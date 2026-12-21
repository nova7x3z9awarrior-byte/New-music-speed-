package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import com.example.ui.components.SharpIconButton
import com.example.ui.components.SharpSearchIcon
import com.example.ui.components.TrackArtworkBox
import com.example.ui.components.premiumClickable
import com.example.ui.theme.ActiveSubtextOnAccent
import com.example.ui.theme.BgMain
import com.example.ui.theme.BorderSheet
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerColor
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.OutfitFont
import com.example.ui.theme.SurfaceArtInactive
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val tabRowScrollState = rememberScrollState()
    var tabRowViewportWidthPx by remember { mutableFloatStateOf(0f) }
    val tabCenterOffsetsPx = remember { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }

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

    // Sync state.activeTab -> pagerState (from Drawer / Tab clicks)
    LaunchedEffect(state.activeTab) {
        val targetPage = state.activeTab.ordinal.coerceIn(0, tabs.lastIndex)
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    // Sync pagerState -> ViewModel activeTab (from Horizontal Swipe)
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

    // Auto-scroll pill tab bar smoothly using measured tab bounds (density-independent)
    LaunchedEffect(pagerState.currentPage, tabRowViewportWidthPx) {
        val center = tabCenterOffsetsPx[pagerState.currentPage]
        val target = if (center != null && tabRowViewportWidthPx > 0f) {
            (center - tabRowViewportWidthPx * 0.5f)
                .roundToInt()
                .coerceIn(0, tabRowScrollState.maxValue)
        } else {
            with(density) { (pagerState.currentPage * 80).dp.toPx().roundToInt() }
                .coerceIn(0, tabRowScrollState.maxValue)
        }
        tabRowScrollState.animateScrollTo(target)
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

    // NestedScrollConnection to catch right-swipe overscroll on first tab (Songs) and open Side Drawer
    val edgeThresholdPx = with(density) { 42.dp.toPx() }
    val swipeTriggerPx = with(density) { 36.dp.toPx() }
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
            .statusBarsPadding()
    ) {
        // Library Top Bar (40dp circular buttons inside 48dp accessible touch targets)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SharpIconButton(
                    onClick = onOpenDrawer,
                    contentDescriptionText = "Menu and Settings",
                    testTagName = "drawer_button",
                    touchSize = 48.dp,
                    visualCircleSize = 40.dp
                ) {
                    HamburgerMenuIcon(color = TextPrimary, size = 18.dp)
                }

                Text(
                    text = stringResource(R.string.library_title),
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    letterSpacing = (-0.44).sp,
                    color = TextPrimary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                SharpIconButton(
                    onClick = onToggleSearch,
                    contentDescriptionText = "Search Songs",
                    testTagName = "search_toggle_button",
                    touchSize = 48.dp,
                    visualCircleSize = 40.dp
                ) {
                    SharpSearchIcon(
                        color = if (state.searchVisible) accent.primary else TextSecondary,
                        size = 18.dp
                    )
                }

                Box {
                    SharpIconButton(
                        onClick = { libMenuExpanded = true },
                        contentDescriptionText = "Library Options",
                        testTagName = "library_menu_button",
                        touchSize = 48.dp,
                        visualCircleSize = 40.dp
                    ) {
                        DiamondMoreIcon(color = TextSecondary, size = 20.dp)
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
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent.primary
                                    )
                                    Text(
                                        text = state.sortOrder.label,
                                        fontFamily = InterFont,
                                        fontSize = 11.sp,
                                        color = TextMuted
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = AppVectors.Sort,
                                    contentDescription = null,
                                    tint = accent.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            onClick = {
                                libMenuExpanded = false
                                sortDialogOpen = true
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = BorderSheet)
                        if (displayState.searchedTracks.isNotEmpty()) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Play All",
                                        fontFamily = InterFont,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = AppVectors.PlayArrow,
                                        contentDescription = null,
                                        tint = accent.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                },
                                onClick = {
                                    libMenuExpanded = false
                                    onPlayAll(displayState.searchedTracks)
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Shuffle All",
                                        fontFamily = InterFont,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = AppVectors.Shuffle,
                                        contentDescription = null,
                                        tint = accent.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                },
                                onClick = {
                                    libMenuExpanded = false
                                    onShuffleAll(displayState.searchedTracks)
                                }
                            )
                            HorizontalDivider(thickness = 1.dp, color = BorderSheet)
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Scan Device Library",
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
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
                                    fontSize = 13.sp,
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
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
                                    )
                                    if (state.hiddenTracks.isNotEmpty()) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${state.hiddenTracks.size}",
                                            fontFamily = OutfitFont,
                                            fontSize = 11.5.sp,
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
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            modifier = Modifier.testTag("library_menu_hidden_songs"),
                            onClick = {
                                libMenuExpanded = false
                                onOpenHiddenTracks()
                            }
                        )
                        HorizontalDivider(thickness = 1.dp, color = BorderSheet)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Settings",
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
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
            }
        }

        // Collapsible Rounded-Full Search Bar
        AnimatedVisibility(visible = state.searchVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                    .clip(CircleShape)
                    .background(SurfaceInput)
                    .border(1.dp, BorderSubtle, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_tracks_hint),
                            fontFamily = InterFont,
                            fontSize = 14.sp,
                            color = TextDim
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
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .premiumClickable(pressScale = 0.94f) { onSearchQueryChange("") }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.clear_action),
                            fontFamily = InterFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent.primary
                        )
                    }
                }
            }
        }

        // Segmented Pill Category Tabs (Zero Underline, Zero Divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { tabRowViewportWidthPx = it.width.toFloat() }
                .horizontalScroll(tabRowScrollState)
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == pagerState.currentPage
                Box(
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            val b = coords.boundsInParent()
                            tabCenterOffsetsPx[index] = (b.left + b.right) * 0.5f
                        }
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (isSelected) accent.primary else SurfaceIcon)
                        .testTag("tab_${tab.label.lowercase()}")
                        .premiumClickable(pressScale = 0.94f) {
                            onSelectTab(tab)
                            scope.launch {
                                pagerState.animateScrollToPage(index)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        fontFamily = InterFont,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = if (isSelected) BgMain else TextSubtle,
                        maxLines = 1
                    )
                }
            }
        }

        // Top Linear Loading Bar when scanning
        AnimatedVisibility(visible = state.isScanning) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .padding(bottom = 4.dp)
                    .testTag("library_scan_progress"),
                color = accent.primary,
                trackColor = TrackBg
            )
        }

        // Swipeable Content Area (HorizontalPager + Left-Edge Drawer Gesture)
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
                            if (!triggered && fromLeftEdge && dx > swipeTriggerPx && abs(dx) > abs(dy) * 1.15f) {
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
                                listState = songsListState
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
                                    countLabel = "${playlistTracks.size} tracks",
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
                                            "Tap 3-dots on any song or inside the player to add favorites."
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
                                        end = 16.dp,
                                        top = 2.dp,
                                        bottom = bottomInsetPadding.calculateBottomPadding() + 16.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                item {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(CircleShape)
                                            .background(SurfaceIcon)
                                            .premiumClickable(pressScale = 0.975f, onClick = onCreatePlaylistClick)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(accent.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = AppVectors.PlaylistAdd,
                                                contentDescription = "Create Playlist",
                                                tint = BgMain,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = "Create New Playlist",
                                                fontFamily = OutfitFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = accent.primary
                                            )
                                            Text(
                                                text = "Organize custom speed & pitch sets",
                                                fontFamily = InterFont,
                                                fontSize = 11.5.sp,
                                                color = TextMuted
                                            )
                                        }
                                    }
                                }
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .background(SurfaceIcon)
                                                .premiumClickable(pressScale = 0.96f, onClick = onBackupPlaylists)
                                                .testTag("playlists_backup_button")
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = AppVectors.FileDownload,
                                                contentDescription = null,
                                                tint = accent.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Backup",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                color = TextPrimary,
                                                maxLines = 1
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .background(SurfaceIcon)
                                                .premiumClickable(pressScale = 0.96f, onClick = onRestorePlaylists)
                                                .testTag("playlists_restore_button")
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = AppVectors.FileUpload,
                                                contentDescription = null,
                                                tint = accent.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Restore",
                                                fontFamily = InterFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                color = TextPrimary,
                                                maxLines = 1
                                            )
                                        }
                                    }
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
                                                .heightIn(min = 60.dp)
                                                .clip(CircleShape)
                                                .background(SurfaceIcon)
                                                .premiumClickable(pressScale = 0.975f) { onSelectPlaylist(pl.id) }
                                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(CircleShape)
                                                    .background(SurfaceArtInactive),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = if (pl.isFavorites) AppVectors.Favorite else AppVectors.PlaylistPlay,
                                                    contentDescription = null,
                                                    tint = accent.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = pl.name,
                                                    fontFamily = OutfitFont,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.5.sp,
                                                    color = TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${summary.validTrackCount} songs",
                                                    fontFamily = InterFont,
                                                    fontSize = 11.5.sp,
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
                                                        modifier = Modifier.size(17.dp)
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
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            } else {
                                                Spacer(modifier = Modifier.width(8.dp))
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
                                        end = 16.dp,
                                        top = 2.dp,
                                        bottom = bottomInsetPadding.calculateBottomPadding() + 16.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                item {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        QuickOtherChip(
                                            label = "Pick Audio",
                                            icon = AppVectors.AudioFile,
                                            onClick = onLoadLocalAudio,
                                            modifier = Modifier.weight(1f)
                                        )
                                        QuickOtherChip(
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
                                    items(folderKeys, key = { it }) { folder ->
                                        val count = grouped[folder]?.size ?: 0
                                        GroupRowItem(
                                            title = folder,
                                            subtitle = "$count audio files",
                                            icon = AppVectors.Folder,
                                            onClick = { onSelectGroupFilter(folder) }
                                        )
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
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceSheet)
                .border(1.dp, BorderSheet, RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Sort Library By",
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            SortOrder.entries.forEach { order ->
                val active = order == currentSortOrder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (active) accent.primary else SurfaceIcon)
                        .premiumClickable(pressScale = 0.965f) { onSelect(order) }
                        .testTag("sort_option_${order.name.lowercase()}")
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = order.label,
                        fontFamily = InterFont,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = if (active) BgMain else TextSecondary
                    )
                    if (active) {
                        Icon(
                            imageVector = AppVectors.Check,
                            contentDescription = "Selected",
                            tint = BgMain,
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
    isPlaying: Boolean,
    bottomPadding: PaddingValues,
    onTrackClick: (AudioTrackItem) -> Unit,
    onTrackMoreClick: (AudioTrackItem) -> Unit,
    listState: LazyListState = rememberLazyListState(),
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
                end = 16.dp,
                top = 2.dp,
                bottom = bottomPadding.calculateBottomPadding() + 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        itemsIndexed(tracks, key = { _, it -> it.id }, contentType = { _, _ -> "track" }) { idx, track ->
            val isCurrent = track.id == currentTrackId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .clip(CircleShape)
                    .background(if (isCurrent) accent.primary else SurfaceIcon)
                    .premiumClickable(pressScale = 0.975f) { onTrackClick(track) }
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackArtworkBox(
                    trackUri = track.uri,
                    iconTint = accent.primary,
                    boxSize = 40.dp,
                    iconSize = 17.dp,
                    shape = CircleShape,
                    backgroundColor = if (isCurrent) BgMain else SurfaceArtInactive
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontFamily = OutfitFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        letterSpacing = (-0.15).sp,
                        color = if (isCurrent) BgMain else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "${track.artist} • ${formatTimeMs(track.durationMs)}",
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.5.sp,
                            color = if (isCurrent) ActiveSubtextOnAccent else TextMuted,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isCurrent) {
                    EqualizerBars(
                        isPlaying = isPlaying,
                        color = BgMain,
                        modifier = Modifier.padding(start = 6.dp, end = 2.dp)
                    )
                }

                if (onMoveUp != null && idx > 0) {
                    SharpIconButton(
                        onClick = { onMoveUp(idx) },
                        contentDescriptionText = "Move ${track.title} up",
                        testTagName = "playlist_up_${track.id}",
                        touchSize = 48.dp,
                        visualCircleSize = 32.dp
                    ) {
                        Icon(
                            imageVector = AppVectors.KeyboardArrowUp,
                            contentDescription = null,
                            tint = if (isCurrent) BgMain else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (onMoveDown != null && idx < tracks.lastIndex) {
                    SharpIconButton(
                        onClick = { onMoveDown(idx) },
                        contentDescriptionText = "Move ${track.title} down",
                        testTagName = "playlist_down_${track.id}",
                        touchSize = 48.dp,
                        visualCircleSize = 32.dp
                    ) {
                        Icon(
                            imageVector = AppVectors.KeyboardArrowDown,
                            contentDescription = null,
                            tint = if (isCurrent) BgMain else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                SharpIconButton(
                    onClick = { onTrackMoreClick(track) },
                    contentDescriptionText = "Options for ${track.title}",
                    testTagName = "song_more_${track.id}",
                    touchSize = 48.dp
                ) {
                    DiamondMoreIcon(
                        color = if (isCurrent) BgMain else TextMuted,
                        size = 22.dp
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
        targetValue = if (isDragging) 5.5.dp else 4.dp,
        animationSpec = tween(durationMillis = 140),
        label = "fastScrollThumbWidth"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDragging || listState.isScrollInProgress) {
            accent.primary
        } else {
            TextDim.copy(alpha = 0.65f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "fastScrollThumbColor"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(top = 6.dp, bottom = bottomInsetDp + 14.dp)
            .width(18.dp)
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
            val rightPad = 4.dp.toPx()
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
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
                countLabel = "${tracks.size} tracks",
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
                    end = 16.dp,
                    top = 2.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groupKeys, key = { it }) { name ->
                    val count = groups[name]?.size ?: 0
                    GroupRowItem(
                        title = name,
                        subtitle = "$count songs",
                        icon = icon,
                        onClick = { onSelectGroup(name) }
                    )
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
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val accent = LocalAppAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(SurfaceIcon)
            .premiumClickable(pressScale = 0.975f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(SurfaceArtInactive),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent.primary,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 11.5.sp,
                color = TextMuted
            )
        }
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SharpIconButton(
            onClick = onBack,
            contentDescriptionText = "Back",
            testTagName = "group_back_button",
            visualCircleSize = 38.dp
        ) {
            Icon(
                imageVector = AppVectors.ArrowBack,
                contentDescription = null,
                tint = accent.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = countLabel,
                fontFamily = InterFont,
                fontSize = 11.5.sp,
                color = TextMuted
            )
        }
        if (onExportM3u8 != null || onExportJson != null) {
            Box {
                SharpIconButton(
                    onClick = { exportMenuOpen = true },
                    contentDescriptionText = "Export playlist",
                    testTagName = "playlist_export_button",
                    touchSize = 48.dp,
                    visualCircleSize = 38.dp
                ) {
                    Icon(
                        imageVector = AppVectors.FileDownload,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = exportMenuOpen,
                    onDismissRequest = { exportMenuOpen = false },
                    modifier = Modifier.background(SurfaceMenu)
                ) {
                    if (onExportM3u8 != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Export as M3U8",
                                    fontFamily = InterFont,
                                    fontSize = 13.5.sp,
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
                                    fontSize = 13.5.sp,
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
                visualCircleSize = 38.dp
            ) {
                Icon(
                    imageVector = AppVectors.EditRename,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        if (onPlayAll != null) {
            SharpIconButton(
                onClick = onPlayAll,
                contentDescriptionText = "Play all tracks",
                testTagName = "play_all_button",
                touchSize = 48.dp,
                visualCircleSize = 38.dp
            ) {
                Icon(
                    imageVector = AppVectors.PlayArrow,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (onShuffleAll != null) {
            SharpIconButton(
                onClick = onShuffleAll,
                contentDescriptionText = "Shuffle tracks",
                testTagName = "shuffle_all_button",
                touchSize = 48.dp,
                visualCircleSize = 38.dp
            ) {
                Icon(
                    imageVector = AppVectors.Shuffle,
                    contentDescription = null,
                    tint = accent.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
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
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .background(SurfaceIcon)
            .premiumClickable(pressScale = 0.96f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = accent.primary, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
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
                .clip(CircleShape)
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
            fontFamily = OutfitFont,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )
        if (!hasQuery && !isScanning) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.no_tracks_subtitle),
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = TextMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(accent.primary)
                        .premiumClickable(pressScale = 0.94f, onClick = onScanDeviceLibrary)
                        .testTag("empty_scan_button")
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (hasPermission) "Rescan Library" else "Scan Device",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = BgMain
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(SurfaceIcon)
                        .premiumClickable(pressScale = 0.94f, onClick = onLoadLocalAudio)
                        .testTag("empty_pick_audio_button")
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Pick Audio",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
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
                .clip(CircleShape)
                .background(SurfaceIcon),
            contentAlignment = Alignment.Center
        ) {
            MusicNoteBoxIcon(color = accent.primary, size = 20.dp)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            fontFamily = OutfitFont,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            fontFamily = InterFont,
            fontSize = 12.5.sp,
            color = TextMuted,
            textAlign = TextAlign.Center
        )
    }
}
