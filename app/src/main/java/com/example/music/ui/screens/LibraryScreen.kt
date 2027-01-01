package com.example.music.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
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
import com.example.music.data.AudioTrackItem
import com.example.music.data.LibraryTab
import com.example.music.data.PlaylistItem
import com.example.music.data.SmartPlaylistKind
import com.example.music.data.SortOrder
import com.example.music.ui.LibraryDisplayState
import com.example.music.ui.MusicPlayerUiState
import com.example.music.ui.PlaylistSummary
import com.example.music.ui.components.AppVectors
import com.example.music.ui.components.DiamondMoreIcon
import com.example.music.ui.components.EqualizerBars
import com.example.music.ui.components.MusicNoteBoxIcon
import com.example.music.ui.components.SharpChevronRightIcon
import com.example.music.ui.components.SharpIconButton
import com.example.music.ui.components.SharpSearchIcon
import com.example.music.ui.components.TrackArtworkBox
import com.example.music.ui.components.TrackArtworkLoader
import com.example.music.ui.components.premiumClickable
import com.example.music.ui.theme.BgMain
import com.example.music.ui.theme.BorderSheet
import com.example.music.ui.theme.DividerColor
import com.example.music.ui.theme.DividerSubtle
import com.example.music.ui.theme.InterFont
import com.example.music.ui.theme.LocalAppAccent
import com.example.music.ui.theme.OutfitFont
import com.example.music.ui.theme.SurfaceArtInactive
import com.example.music.ui.theme.SurfaceIcon
import com.example.music.ui.theme.SurfaceInput
import com.example.music.ui.theme.SurfaceMenu
import com.example.music.ui.theme.SurfaceSheet
import com.example.music.ui.theme.TabBarSurface
import com.example.music.ui.theme.TextDim
import com.example.music.ui.theme.TextMuted
import com.example.music.ui.theme.TextPrimary
import com.example.music.ui.theme.TextSecondary
import com.example.music.ui.theme.TrackBg
import com.example.ui.components.NexaBottomSheetDialog
import com.example.ui.theme.InterFamily
import com.example.ui.theme.NexaBackChevronIcon
import com.example.ui.theme.NexaFolderIcon
import com.example.ui.theme.NexaSearchIcon
import com.example.ui.theme.NexaSelectAllIcon
import com.example.ui.theme.NexaSelectionCheckbox
import com.example.ui.theme.NexaSettingsGearIcon
import com.example.ui.theme.NexaTheme
import com.example.ui.theme.NexaTrashIcon
import com.example.ui.theme.onAccentColor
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
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: MusicPlayerUiState,
    displayState: LibraryDisplayState,
    bottomInsetPadding: PaddingValues,
    onToggleSearch: () -> Unit,
    onOpenDrawer: () -> Unit = {},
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
    onOpenEqualizer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHiddenTracks: () -> Unit,
    onAddToHomeScreen: () -> Unit = {},
    onSortOrderSelected: (SortOrder) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onRenamePlaylistClick: (PlaylistItem) -> Unit,
    onMovePlaylistTrack: (String, Int, Int) -> Unit,
    onDeletePlaylistClick: (PlaylistItem) -> Unit,
    onBackupPlaylists: () -> Unit,
    onRestorePlaylists: () -> Unit,
    onExportPlaylist: (PlaylistItem, Boolean) -> Unit,
    onHideTracksBatch: (List<AudioTrackItem>) -> Unit = {},
    onDeleteTracksBatch: (List<AudioTrackItem>) -> Unit = {},
    onRemoveTracksFromPlaylistBatch: (String, List<AudioTrackItem>) -> Unit = { _, _ -> },
    onAddTracksToPlaylistBatch: (List<AudioTrackItem>) -> Unit = {},
    onShareSingleTrack: (AudioTrackItem) -> Unit = {},
    onShowTrackInfoSingle: (AudioTrackItem) -> Unit = {},
    onPlayNextSingle: (AudioTrackItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val palette = NexaTheme.colors
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var libMenuExpanded by remember { mutableStateOf(false) }
    var selectionMenuExpanded by remember { mutableStateOf(false) }
    var selectedTrackIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var batchDeleteConfirmOpen by remember { mutableStateOf(false) }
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

    val isSelectionMode = selectedTrackIds.isNotEmpty()
    val isDrilledDown = (state.activeTab == LibraryTab.PLAYLISTS && state.selectedPlaylistId != null) ||
        ((state.activeTab == LibraryTab.ALBUMS || state.activeTab == LibraryTab.ARTISTS || state.activeTab == LibraryTab.OTHER) &&
            state.selectedGroupFilter != null)

    val visibleTracksForSelection: List<AudioTrackItem> = when (state.activeTab) {
        LibraryTab.SONGS -> displayState.searchedTracks
        LibraryTab.PLAYLISTS -> if (state.selectedPlaylistId != null) displayState.activePlaylistTracks else emptyList()
        LibraryTab.ALBUMS -> if (state.selectedGroupFilter != null) displayState.albums[state.selectedGroupFilter].orEmpty() else emptyList()
        LibraryTab.ARTISTS -> if (state.selectedGroupFilter != null) displayState.artists[state.selectedGroupFilter].orEmpty() else emptyList()
        LibraryTab.OTHER -> if (state.selectedGroupFilter != null) displayState.folders[state.selectedGroupFilter].orEmpty() else emptyList()
    }

    LaunchedEffect(state.activeTab, state.selectedPlaylistId, state.selectedGroupFilter) {
        selectedTrackIds = emptySet()
        selectionMenuExpanded = false
    }

    BackHandler(enabled = isSelectionMode) {
        selectedTrackIds = emptySet()
        selectionMenuExpanded = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgMain)
    ) {
        // Multi-select header matching the Video Player's selection bar & exact icons
        if (isSelectionMode) {
            val selectedTracks = visibleTracksForSelection.filter { it.id in selectedTrackIds }
            val allSelectedNow = visibleTracksForSelection.isNotEmpty() &&
                selectedTracks.size >= visibleTracksForSelection.size
            val toggleSelectAll: () -> Unit = {
                selectedTrackIds = if (allSelectedNow) {
                    emptySet()
                } else {
                    visibleTracksForSelection.map { it.id }.toSet()
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .background(palette.bgPlain)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        selectedTrackIds = emptySet()
                        selectionMenuExpanded = false
                    },
                    modifier = Modifier.testTag("music_selection_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel selection",
                        tint = palette.inkPrimary
                    )
                }
                Text(
                    text = "${selectedTracks.size} Selected",
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 19.sp,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 2.dp)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((-6).dp)
                ) {
                    IconButton(
                        onClick = toggleSelectAll,
                        modifier = Modifier
                            .semantics {
                                contentDescription = if (allSelectedNow) "Deselect all" else "Select all"
                            }
                            .testTag("music_selection_select_all")
                    ) {
                        NexaSelectAllIcon(
                            tint = if (allSelectedNow) accent.primary else palette.inkPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (selectedTracks.isNotEmpty()) {
                                batchDeleteConfirmOpen = true
                            }
                        },
                        modifier = Modifier
                            .semantics { contentDescription = "Delete selected" }
                            .testTag("music_selection_delete")
                    ) {
                        NexaTrashIcon(
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { selectionMenuExpanded = true },
                            modifier = Modifier.testTag("music_selection_more")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More selection options",
                                tint = palette.inkPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = selectionMenuExpanded,
                            onDismissRequest = { selectionMenuExpanded = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = palette.surfaceElevated,
                            border = null,
                            tonalElevation = 0.dp,
                            shadowElevation = 6.dp
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (allSelectedNow) "Deselect all" else "Select all",
                                        fontFamily = InterFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary
                                    )
                                },
                                onClick = {
                                    selectionMenuExpanded = false
                                    toggleSelectAll()
                                }
                            )
                            if (selectedTracks.size == 1) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Play next",
                                            fontFamily = InterFamily,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary
                                        )
                                    },
                                    onClick = {
                                        selectionMenuExpanded = false
                                        onPlayNextSingle(selectedTracks.first())
                                        selectedTrackIds = emptySet()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Add to playlist",
                                        fontFamily = InterFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary
                                    )
                                },
                                onClick = {
                                    selectionMenuExpanded = false
                                    if (selectedTracks.isNotEmpty()) {
                                        onAddTracksToPlaylistBatch(selectedTracks)
                                        selectedTrackIds = emptySet()
                                    }
                                }
                            )
                            if (selectedTracks.size == 1) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Share",
                                            fontFamily = InterFamily,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary
                                        )
                                    },
                                    onClick = {
                                        selectionMenuExpanded = false
                                        onShareSingleTrack(selectedTracks.first())
                                        selectedTrackIds = emptySet()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Properties",
                                            fontFamily = InterFamily,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary
                                        )
                                    },
                                    onClick = {
                                        selectionMenuExpanded = false
                                        onShowTrackInfoSingle(selectedTracks.first())
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Hide",
                                        fontFamily = InterFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary
                                    )
                                },
                                onClick = {
                                    selectionMenuExpanded = false
                                    if (selectedTracks.isNotEmpty()) {
                                        onHideTracksBatch(selectedTracks)
                                        selectedTrackIds = emptySet()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        // Large Apple Music Display Header (compact when drilled into a playlist/album/artist/folder)
        if (!isDrilledDown && !isSelectionMode) {
            val palette = NexaTheme.colors
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onOpenDrawer,
                    modifier = Modifier.testTag("drawer_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Open menu",
                        tint = palette.inkSilver,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    text = tabs.getOrNull(pagerState.currentPage)?.label ?: stringResource(R.string.library_title),
                    fontFamily = OutfitFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    letterSpacing = (-0.6).sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleSearch,
                        modifier = Modifier.testTag("search_toggle_button")
                    ) {
                        if (state.searchVisible) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close search",
                                tint = accent.primary
                            )
                        } else {
                            NexaSearchIcon(
                                tint = palette.inkSilver,
                                modifier = Modifier
                                    .size(22.dp)
                                    .semantics { contentDescription = "Search Songs" }
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { libMenuExpanded = true },
                            modifier = Modifier.testTag("library_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Library Options",
                                tint = palette.inkSilver
                            )
                        }

                        DropdownMenu(
                            expanded = libMenuExpanded,
                            onDismissRequest = { libMenuExpanded = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = palette.surfaceElevated,
                            border = null,
                            tonalElevation = 0.dp,
                            shadowElevation = 6.dp
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Scan Device Library",
                                        fontFamily = InterFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = null,
                                        tint = palette.inkSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                },
                                onClick = {
                                    libMenuExpanded = false
                                    onScanDeviceLibrary()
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
                                            fontFamily = InterFamily,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary
                                        )
                                        if (state.hiddenTracks.isNotEmpty()) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${state.hiddenTracks.size}",
                                                fontFamily = InterFamily,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = accent.primary
                                            )
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        tint = if (state.hiddenTracks.isNotEmpty()) accent.primary else palette.inkSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                },
                                modifier = Modifier.testTag("library_menu_hidden_songs"),
                                onClick = {
                                    libMenuExpanded = false
                                    onOpenHiddenTracks()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Add to Home Screen",
                                        fontFamily = InterFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.AddToHomeScreen,
                                        contentDescription = null,
                                        tint = palette.inkSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                },
                                modifier = Modifier.testTag("library_menu_add_shortcut"),
                                onClick = {
                                    libMenuExpanded = false
                                    onAddToHomeScreen()
                                }
                            )
                            HorizontalDivider(thickness = 0.75.dp, color = palette.lineSubtle)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Settings",
                                        fontFamily = InterFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accent.primary
                                    )
                                },
                                leadingIcon = {
                                    NexaSettingsGearIcon(
                                        tint = accent.primary,
                                        modifier = Modifier.size(19.dp)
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
        }
        // Keep Music tabs visible even during multi-select so header items do not disappear on long press
        if (!isDrilledDown) {
            TopMusicTabBar(
                tabs = tabs,
                selectedIndex = pagerState.targetPage,
                onTabSelected = { index, tab ->
                    onSelectTab(tab)
                    scope.launch {
                        pagerState.animateScrollToPage(index)
                    }
                }
            )
        }

        // Collapsible Search Pill Bar matching Video Player (NexaSearchIcon + bordered pill)
        AnimatedVisibility(visible = state.searchVisible) {
            val palette = NexaTheme.colors
            val searchShape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = if (isDrilledDown) 10.dp else 6.dp, bottom = 10.dp)
                    .height(44.dp)
                    .clip(searchShape)
                    .background(palette.pillBg)
                    .border(
                        1.dp,
                        if (state.searchQuery.isNotEmpty()) accent.primary else palette.borderPopover,
                        searchShape
                    )
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NexaSearchIcon(
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_tracks_hint),
                            fontFamily = InterFamily,
                            fontSize = 14.sp,
                            color = palette.inkSecondary,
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
                            fontFamily = InterFamily,
                            fontSize = 14.sp,
                            color = palette.inkPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .testTag("library_search_input")
                    )
                }
                IconButton(
                    onClick = {
                        if (state.searchQuery.isNotEmpty()) {
                            onSearchQueryChange("")
                        } else {
                            keyboardController?.hide()
                            onToggleSearch()
                        }
                    },
                    modifier = Modifier.testTag("library_search_close_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.surfaceHover),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close search",
                            tint = palette.inkSilver,
                            modifier = Modifier.size(14.dp)
                        )
                    }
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

        // Swipeable Main Content Area with Pull-to-Refresh
        val latestIsScanning by rememberUpdatedState(state.isScanning)
        var pullRefreshNonce by remember { mutableIntStateOf(0) }
        var localPullRefreshing by remember { mutableStateOf(false) }
        val pullRefreshState = rememberPullToRefreshState()
        val isShowingEmptyScanState = state.isScanning && state.allTracks.isEmpty()
        val showPullRefreshSpinner = (state.isScanning || localPullRefreshing) && !isShowingEmptyScanState
        val latestShowPullRefreshSpinner by rememberUpdatedState(showPullRefreshSpinner)

        LaunchedEffect(pullRefreshNonce) {
            if (pullRefreshNonce == 0) return@LaunchedEffect
            localPullRefreshing = true
            val startedMs = android.os.SystemClock.elapsedRealtime()
            delay(120L)
            while (latestIsScanning) {
                delay(80L)
            }
            val elapsedMs = android.os.SystemClock.elapsedRealtime() - startedMs
            if (elapsedMs < 360L) {
                delay(360L - elapsedMs)
            }
            localPullRefreshing = false
            if (!latestIsScanning && pullRefreshState.distanceFraction > 0f) {
                runCatching { pullRefreshState.snapTo(0f) }
            }
        }

        LaunchedEffect(showPullRefreshSpinner) {
            if (!showPullRefreshSpinner && pullRefreshState.distanceFraction > 0f) {
                runCatching { pullRefreshState.snapTo(0f) }
            }
        }

        LaunchedEffect(
            state.activeTab,
            state.selectedGroupFilter,
            state.selectedPlaylistId,
            state.searchVisible,
            isSelectionMode
        ) {
            localPullRefreshing = false
            if (!latestShowPullRefreshSpinner && pullRefreshState.distanceFraction > 0f) {
                runCatching { pullRefreshState.snapTo(0f) }
            }
        }

        PullToRefreshBox(
            isRefreshing = showPullRefreshSpinner,
            onRefresh = {
                pullRefreshNonce++
                onScanDeviceLibrary()
            },
            state = pullRefreshState,
            modifier = Modifier.weight(1f),
            indicator = {
                if (showPullRefreshSpinner || pullRefreshState.distanceFraction > 0.01f) {
                    PullToRefreshDefaults.Indicator(
                        state = pullRefreshState,
                        isRefreshing = showPullRefreshSpinner,
                        containerColor = palette.surfaceElevated,
                        color = accent.primary,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }
        ) {
            val query = state.searchQuery.trim()
            val searchedTracks = displayState.searchedTracks

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isDrilledDown && !isSelectionMode,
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
                                selectedTrackIds = selectedTrackIds,
                                isSelectionMode = isSelectionMode,
                                onToggleSelectTrack = { track ->
                                    selectedTrackIds = if (track.id in selectedTrackIds) {
                                        selectedTrackIds - track.id
                                    } else {
                                        selectedTrackIds + track.id
                                    }
                                },
                                onLongPressTrack = { track ->
                                    selectedTrackIds = selectedTrackIds + track.id
                                },
                                onTrackClick = { track -> onTrackClick(track, state.allTracks) },
                                onTrackMoreClick = { track -> onTrackMoreClick(track, state.allTracks) },
                                listState = songsListState,
                                headerContent = {
                                    MusicSortHeaderRow(
                                        trackCountLabel = "${searchedTracks.size} ${if (searchedTracks.size == 1) "song" else "songs"}",
                                        sortShortLabel = state.sortOrder.shortLabel,
                                        onSortClick = { sortDialogOpen = true }
                                    )
                                }
                            )
                        }
                    }

                    LibraryTab.PLAYLISTS -> {
                        val smartKindSelected = SmartPlaylistKind.fromId(state.selectedPlaylistId)
                        val selectedPlaylist = if (smartKindSelected != null) {
                            PlaylistItem(
                                id = smartKindSelected.id,
                                name = smartKindSelected.title,
                                trackIds = displayState.unfilteredActivePlaylistTracks.map { it.id }
                            )
                        } else {
                            state.playlists.firstOrNull { it.id == state.selectedPlaylistId }
                        }
                        if (selectedPlaylist != null) {
                            val isSmartPlaylist = smartKindSelected != null
                            val playlistTracks = displayState.activePlaylistTracks
                            val unfilteredPlaylistTracks = displayState.unfilteredActivePlaylistTracks
                            Column(modifier = Modifier.fillMaxSize()) {
                                DrillDownHeader(
                                    title = selectedPlaylist.name,
                                    countLabel = "${playlistTracks.size} ${if (playlistTracks.size == 1) "song" else "songs"}",
                                    onBack = { onSelectPlaylist(null) },
                                    onRename = if (!selectedPlaylist.isFavorites && !isSmartPlaylist) {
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
                                        selectedTrackIds = selectedTrackIds,
                                        isSelectionMode = isSelectionMode,
                                        onToggleSelectTrack = { track ->
                                            selectedTrackIds = if (track.id in selectedTrackIds) {
                                                selectedTrackIds - track.id
                                            } else {
                                                selectedTrackIds + track.id
                                            }
                                        },
                                        onLongPressTrack = { track ->
                                            selectedTrackIds = selectedTrackIds + track.id
                                        },
                                        onTrackClick = { track ->
                                            onTrackClick(track, unfilteredPlaylistTracks.ifEmpty { playlistTracks })
                                        },
                                        onTrackMoreClick = { track ->
                                            onTrackMoreClick(track, unfilteredPlaylistTracks.ifEmpty { playlistTracks })
                                        },
                                        listState = playlistTracksListState,
                                        onMoveUp = if (query.isEmpty() && !isSmartPlaylist) { idx ->
                                            onMovePlaylistTrack(selectedPlaylist.id, idx, idx - 1)
                                        } else null,
                                        onMoveDown = if (query.isEmpty() && !isSmartPlaylist) { idx ->
                                            onMovePlaylistTrack(selectedPlaylist.id, idx, idx + 1)
                                        } else null
                                    )
                                }
                            }
                        } else {
                            val summaries = displayState.playlistSummaries
                            val smartSummaries = displayState.smartPlaylistSummaries
                            val accentInk = onAccentColor(accent.primary)
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = playlistsListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 18.dp,
                                        top = 4.dp,
                                        bottom = bottomInsetPadding.calculateBottomPadding() + 16.dp
                                    )
                                ) {
                                    item {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(palette.pillBg)
                                                .premiumClickable(pressScale = 0.975f, onClick = onCreatePlaylistClick)
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(accent.primary),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = AppVectors.PlaylistAdd,
                                                    contentDescription = "Create Playlist",
                                                    tint = accentInk,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = "Create New Playlist",
                                                    fontFamily = InterFamily,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 15.sp,
                                                    color = palette.inkPrimary
                                                )
                                                Text(
                                                    text = "Save custom song collections",
                                                    fontFamily = InterFamily,
                                                    fontSize = 12.sp,
                                                    color = palette.inkSecondary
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
                                    if (summaries.isEmpty() && smartSummaries.isEmpty()) {
                                        item {
                                            EmptyTabNotice(
                                                title = if (query.isNotEmpty()) "No matching playlists" else "No playlists yet",
                                                subtitle = if (query.isNotEmpty()) "Try another search term." else "Create a playlist above or add songs via the 3-dot menu."
                                            )
                                        }
                                    } else {
                                        if (summaries.isNotEmpty()) {
                                            if (smartSummaries.isNotEmpty()) {
                                                item(key = "your_playlists_header") {
                                                    Text(
                                                        text = "YOUR PLAYLISTS",
                                                        fontFamily = InterFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp,
                                                        letterSpacing = 0.8.sp,
                                                        color = palette.inkSecondary,
                                                        modifier = Modifier.padding(vertical = 4.dp)
                                                    )
                                                }
                                            }
                                            itemsIndexed(summaries, key = { _, it -> it.playlist.id }) { idx, summary ->
                                                val pl = summary.playlist
                                                Column(modifier = Modifier.fillMaxWidth()) {
                                                    PlaylistSummaryRow(
                                                        summary = summary,
                                                        fallbackIcon = if (pl.isFavorites) AppVectors.Favorite else AppVectors.PlaylistPlay,
                                                        accentPrimary = accent.primary,
                                                        onClick = { onSelectPlaylist(pl.id) },
                                                        onRenameClick = if (!pl.isFavorites) ({ onRenamePlaylistClick(pl) }) else null,
                                                        onDeleteClick = if (!pl.isFavorites) ({ onDeletePlaylistClick(pl) }) else null
                                                    )
                                                    if (idx < summaries.lastIndex) {
                                                        HorizontalDivider(
                                                            thickness = 0.75.dp,
                                                            color = palette.lineSubtle,
                                                            modifier = Modifier.padding(start = 60.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            if (smartSummaries.isNotEmpty()) {
                                                item(key = "your_playlists_spacer") {
                                                    Spacer(modifier = Modifier.height(12.dp))
                                                }
                                            }
                                        }
                                        if (smartSummaries.isNotEmpty()) {
                                            item(key = "smart_playlists_header") {
                                                Text(
                                                    text = "SMART PLAYLISTS",
                                                    fontFamily = InterFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    letterSpacing = 0.8.sp,
                                                    color = palette.inkSecondary,
                                                    modifier = Modifier.padding(vertical = 4.dp)
                                                )
                                            }
                                            itemsIndexed(smartSummaries, key = { _, it -> it.playlist.id }) { idx, summary ->
                                                val pl = summary.playlist
                                                val smartIcon = when (summary.smartKind) {
                                                    SmartPlaylistKind.MOST_PLAYED -> Icons.AutoMirrored.Rounded.TrendingUp
                                                    SmartPlaylistKind.RECENTLY_PLAYED -> Icons.Rounded.History
                                                    SmartPlaylistKind.RECENTLY_ADDED -> Icons.Rounded.NewReleases
                                                    null -> AppVectors.PlaylistPlay
                                                }
                                                Column(modifier = Modifier.fillMaxWidth()) {
                                                    PlaylistSummaryRow(
                                                        summary = summary,
                                                        fallbackIcon = smartIcon,
                                                        accentPrimary = accent.primary,
                                                        onClick = { onSelectPlaylist(pl.id) },
                                                        onRenameClick = null,
                                                        onDeleteClick = null
                                                    )
                                                    if (idx < smartSummaries.lastIndex) {
                                                        HorizontalDivider(
                                                            thickness = 0.75.dp,
                                                            color = palette.lineSubtle,
                                                            modifier = Modifier.padding(start = 60.dp)
                                                        )
                                                    }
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
                            unfilteredGroups = displayState.unfilteredAlbums,
                            groupKeyPrefix = "album",
                            selectedGroup = if (state.activeTab == LibraryTab.ALBUMS) state.selectedGroupFilter else null,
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
                            selectedTrackIds = selectedTrackIds,
                            isSelectionMode = isSelectionMode,
                            onToggleSelectTrack = { track ->
                                selectedTrackIds = if (track.id in selectedTrackIds) {
                                    selectedTrackIds - track.id
                                } else {
                                    selectedTrackIds + track.id
                                }
                            },
                            onLongPressTrack = { track ->
                                selectedTrackIds = selectedTrackIds + track.id
                            },
                            groupListState = albumsListState,
                            tracksListState = albumTracksListState
                        )
                    }

                    LibraryTab.ARTISTS -> {
                        GroupedTracksView(
                            groups = displayState.artists,
                            unfilteredGroups = displayState.unfilteredArtists,
                            groupKeyPrefix = "artist",
                            selectedGroup = if (state.activeTab == LibraryTab.ARTISTS) state.selectedGroupFilter else null,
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
                            selectedTrackIds = selectedTrackIds,
                            isSelectionMode = isSelectionMode,
                            onToggleSelectTrack = { track ->
                                selectedTrackIds = if (track.id in selectedTrackIds) {
                                    selectedTrackIds - track.id
                                } else {
                                    selectedTrackIds + track.id
                                }
                            },
                            onLongPressTrack = { track ->
                                selectedTrackIds = selectedTrackIds + track.id
                            },
                            groupListState = artistsListState,
                            tracksListState = artistTracksListState
                        )
                    }

                    LibraryTab.OTHER -> {
                        val grouped = displayState.folders
                        val folderKeys = remember(grouped) { grouped.keys.toList() }
                        val activeFolderFilter = if (state.activeTab == LibraryTab.OTHER) state.selectedGroupFilter else null
                        if (activeFolderFilter != null) {
                            GroupedTracksView(
                                groups = grouped,
                                unfilteredGroups = displayState.unfilteredFolders,
                                groupDisplayNames = displayState.folderDisplayNames,
                                groupKeyPrefix = "folder",
                                selectedGroup = activeFolderFilter,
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
                                selectedTrackIds = selectedTrackIds,
                                isSelectionMode = isSelectionMode,
                                onToggleSelectTrack = { track ->
                                    selectedTrackIds = if (track.id in selectedTrackIds) {
                                        selectedTrackIds - track.id
                                    } else {
                                        selectedTrackIds + track.id
                                    }
                                },
                                onLongPressTrack = { track ->
                                    selectedTrackIds = selectedTrackIds + track.id
                                },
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
                                        end = 18.dp,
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
                                        itemsIndexed(folderKeys, key = { _, it -> it }) { idx, folderKey ->
                                            val count = grouped[folderKey]?.size ?: 0
                                            val countLabel = "$count ${if (count == 1) "file" else "files"}"
                                            val pathHint = displayState.folderSubtitles[folderKey]
                                            MusicFolderRowItem(
                                                title = displayState.folderDisplayNames[folderKey] ?: folderKey,
                                                subtitle = if (!pathHint.isNullOrBlank()) "$countLabel · $pathHint" else countLabel,
                                                colorIndex = idx,
                                                onClick = { onSelectGroupFilter(folderKey) }
                                            )
                                            if (idx < folderKeys.lastIndex) {
                                                HorizontalDivider(
                                                    thickness = 0.5.dp,
                                                    color = palette.lineSubtle,
                                                    modifier = Modifier.padding(start = 64.dp, end = 6.dp)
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
        }
    }

    if (sortDialogOpen) {
        MusicSortBottomSheet(
            currentOrder = state.sortOrder,
            accentColor = accent.primary,
            onSelectOrder = { order ->
                onSortOrderSelected(order)
                sortDialogOpen = false
            },
            onDismiss = { sortDialogOpen = false }
        )
    }

    if (batchDeleteConfirmOpen && selectedTrackIds.isNotEmpty()) {
        val targets = visibleTracksForSelection.filter { it.id in selectedTrackIds }
        val activePlaylist = if (
            state.activeTab == LibraryTab.PLAYLISTS &&
            state.selectedPlaylistId != null &&
            SmartPlaylistKind.fromId(state.selectedPlaylistId) == null
        ) {
            state.playlists.firstOrNull { it.id == state.selectedPlaylistId }
        } else null
        DeleteConfirmDialog(
            title = if (activePlaylist != null) "Remove from playlist" else "Delete permanently",
            message = if (activePlaylist != null) {
                "Remove ${targets.size} song(s) from \"${activePlaylist.name}\"?"
            } else if (targets.size == 1) {
                "1 song will be permanently deleted from your device."
            } else {
                "${targets.size} songs will be permanently deleted from your device."
            },
            confirmLabel = if (activePlaylist != null) "Remove" else "Delete",
            onConfirm = {
                batchDeleteConfirmOpen = false
                if (activePlaylist != null) {
                    onRemoveTracksFromPlaylistBatch(activePlaylist.id, targets)
                } else {
                    onDeleteTracksBatch(targets)
                }
                selectedTrackIds = emptySet()
            },
            onDismiss = { batchDeleteConfirmOpen = false }
        )
    }
}

@Composable
private fun TopMusicTabBar(
    tabs: List<LibraryTab>,
    selectedIndex: Int,
    onTabSelected: (Int, LibraryTab) -> Unit
) {
    val accent = LocalAppAccent.current
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val tabWidthsMap = remember { mutableStateMapOf<Int, Int>() }
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    val horizontalEdgePadPx = with(density) { 8.dp.roundToPx() }
    val tabSpacingPx = with(density) { 2.dp.roundToPx() }

    val selectedWidth = tabWidthsMap[selectedIndex]
    val allPrevWidthsReady = (0 until selectedIndex).all { tabWidthsMap.containsKey(it) }
    LaunchedEffect(selectedIndex, selectedWidth, allPrevWidthsReady, viewportWidthPx, scrollState.maxValue) {
        if (viewportWidthPx <= 0 || selectedWidth == null || !allPrevWidthsReady) return@LaunchedEffect
        val tabLeft = horizontalEdgePadPx + (0 until selectedIndex).sumOf { (tabWidthsMap[it] ?: 0) + tabSpacingPx }
        val target = when {
            selectedIndex <= 0 -> 0
            selectedIndex >= tabs.lastIndex -> scrollState.maxValue
            else -> (tabLeft + selectedWidth / 2 - viewportWidthPx / 2).coerceIn(0, scrollState.maxValue)
        }
        if (scrollState.value != target) {
            scrollState.animateScrollTo(
                value = target,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgMain)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { viewportWidthPx = it.width }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = index == selectedIndex
                        val textColor = if (selected) accent.primary else TextMuted
                        Column(
                            modifier = Modifier
                                .height(48.dp)
                                .onSizeChanged { size ->
                                    if (tabWidthsMap[index] != size.width) {
                                        tabWidthsMap[index] = size.width
                                    }
                                }
                                .clip(RoundedCornerShape(8.dp))
                                .testTag("tab_${tab.label.lowercase()}")
                                .semantics {
                                    role = Role.Tab
                                    contentDescription = tab.label
                                }
                                .premiumClickable(pressScale = 0.94f) {
                                    onTabSelected(index, tab)
                                }
                                .padding(horizontal = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Text(
                                text = tab.label,
                                fontFamily = OutfitFont,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (selected) 40.dp else 0.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (selected) accent.primary else Color.Transparent)
                            )
                        }
                    }
                }
                if (scrollState.canScrollBackward) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(20.dp)
                            .height(48.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(BgMain, Color.Transparent)
                                )
                            )
                    )
                }
                if (scrollState.canScrollForward) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(20.dp)
                            .height(48.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, BgMain)
                                )
                            )
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = DividerColor)
        }
    }
}

@Composable
private fun MusicSortHeaderRow(
    trackCountLabel: String,
    sortShortLabel: String,
    onSortClick: () -> Unit
) {
    val palette = NexaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = trackCountLabel,
            fontFamily = InterFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 38.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onSortClick)
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .testTag("library_sort_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Sort,
                contentDescription = "Sort",
                tint = palette.inkSecondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = sortShortLabel,
                fontFamily = InterFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = palette.inkSilver,
                maxLines = 1,
                softWrap = false
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = palette.inkSecondary,
                modifier = Modifier.size(15.dp)
            )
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
    val palette = NexaTheme.colors
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.pillBg)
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
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontFamily = InterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.5.sp,
            color = palette.inkPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun MusicSortBottomSheet(
    currentOrder: SortOrder,
    accentColor: Color,
    onSelectOrder: (SortOrder) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = NexaTheme.colors
    val sheetBg = if (palette.isDark) Color(0xFF16181B) else palette.surfaceElevated
    val handleBg = if (palette.isDark) Color(0xFF3A3E46) else palette.borderPopover
    val ringOff = if (palette.isDark) Color(0xFF3E434C) else palette.borderPopover
    val dividerColor = if (palette.isDark) Color(0xFF22252B) else palette.lineSubtle
    val checkInk = onAccentColor(accentColor)

    NexaBottomSheetDialog(
        sheetBackground = sheetBg,
        isDark = palette.isDark,
        onDismiss = onDismiss,
        scrimAlpha = 0.70f,
        cornerRadius = 24.dp,
        horizontalPadding = 16.dp,
        topPadding = 10.dp,
        bottomPadding = 8.dp,
        bottomInsetExtra = 6.dp,
        testTag = "music_sort_sheet"
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(40.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(handleBg)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Sort by",
            fontFamily = InterFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = palette.inkPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = dividerColor, thickness = 1.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            val entries = SortOrder.entries
            entries.forEachIndexed { idx, order ->
                val selected = order == currentOrder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelectOrder(order)
                            onDismiss()
                        }
                        .padding(horizontal = 4.dp, vertical = 14.dp)
                        .testTag("sort_sheet_option_$idx"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = order.label,
                        fontFamily = InterFamily,
                        fontSize = 14.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) palette.inkPrimary else palette.inkSilver,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(if (selected) accentColor else Color.Transparent)
                            .then(
                                if (selected) Modifier
                                else Modifier.border(2.dp, ringOff, CircleShape)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = checkInk,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
                if (idx < entries.lastIndex) {
                    HorizontalDivider(
                        color = if (palette.isDark) Color(0xFF1E2025) else palette.lineSubtle,
                        thickness = 0.75.dp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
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
    onMoveDown: ((Int) -> Unit)? = null,
    selectedTrackIds: Set<String> = emptySet(),
    isSelectionMode: Boolean = false,
    onToggleSelectTrack: (AudioTrackItem) -> Unit = {},
    onLongPressTrack: (AudioTrackItem) -> Unit = {}
) {
    val accent = LocalAppAccent.current
    val palette = NexaTheme.colors
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("library_song_list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 6.dp,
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
                val isSelected = track.id in selectedTrackIds
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) palette.surfaceHover else Color.Transparent)
                            .combinedClickable(
                                onClick = {
                                    if (isSelectionMode) {
                                        onToggleSelectTrack(track)
                                    } else {
                                        onTrackClick(track)
                                    }
                                },
                                onLongClick = {
                                    if (isSelectionMode) {
                                        onToggleSelectTrack(track)
                                    } else {
                                        onLongPressTrack(track)
                                    }
                                }
                            )
                            .padding(vertical = 7.dp, horizontal = if (isSelected) 6.dp else 0.dp),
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
                            if (isCurrent && !isSelectionMode) {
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
                                fontFamily = InterFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.5.sp,
                                letterSpacing = (-0.2).sp,
                                color = if (isCurrent) accent.primary else palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${track.artist} · ${formatTimeMs(track.durationMs)}",
                                style = TextStyle(
                                    fontFamily = InterFamily,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 13.sp,
                                    color = palette.inkSecondary,
                                    fontFeatureSettings = "tnum"
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (isSelectionMode) {
                            NexaSelectionCheckbox(
                                isSelected = isSelected,
                                accentColor = accent.primary,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        } else {
                            SharpIconButton(
                                onClick = { onTrackMoreClick(track) },
                                contentDescriptionText = "Options for ${track.title}",
                                testTagName = "song_more_${track.id}",
                                touchSize = 48.dp
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = null,
                                    tint = palette.inkSilver,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    if (idx < tracks.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = palette.lineSubtle,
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
    var isVisible by remember { mutableStateOf(false) }

    LaunchedEffect(listState.isScrollInProgress, isDragging) {
        if (listState.isScrollInProgress || isDragging) {
            isVisible = true
        } else if (isVisible) {
            delay(1400L)
            isVisible = false
        }
    }

    val scrollerAlpha by animateFloatAsState(
        targetValue = if (isVisible || isDragging) 1f else 0f,
        animationSpec = tween(durationMillis = if (isVisible || isDragging) 150 else 320),
        label = "fastScrollAlpha"
    )
    if (scrollerAlpha <= 0.01f && !isVisible && !isDragging) return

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
    val isInteractive = isVisible || isDragging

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
        } else {
            TextSecondary.copy(alpha = 0.62f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "fastScrollThumbColor"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(top = 6.dp, bottom = bottomInsetDp + 14.dp)
            .width(14.dp)
            .graphicsLayer { alpha = scrollerAlpha }
            .testTag("library_fast_scrollbar")
            .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .then(
                if (isInteractive) {
                    Modifier.pointerInput(listState, isInteractive) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val dragStart = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                                change.consume()
                            }
                            if (dragStart != null) {
                                isDragging = true
                                val initialFrac = ((dragStart.position.y - latestThumbHeightPx * 0.5f) / latestTravelPx).coerceIn(0f, 1f)
                                dragFraction = initialFrac
                                scrollToFraction(initialFrac)
                                verticalDrag(dragStart.id) { change ->
                                    if (change.positionChange() != Offset.Zero) {
                                        change.consume()
                                    }
                                    val frac = ((change.position.y - latestThumbHeightPx * 0.5f) / latestTravelPx).coerceIn(0f, 1f)
                                    dragFraction = frac
                                    scrollToFraction(frac)
                                }
                                isDragging = false
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val thumbW = thumbWidthDp.toPx()
            val rightPad = 2.5.dp.toPx()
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
    unfilteredGroups: Map<String, List<AudioTrackItem>> = groups,
    groupDisplayNames: Map<String, String> = emptyMap(),
    groupKeyPrefix: String = "group",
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
    selectedTrackIds: Set<String> = emptySet(),
    isSelectionMode: Boolean = false,
    onToggleSelectTrack: (AudioTrackItem) -> Unit = {},
    onLongPressTrack: (AudioTrackItem) -> Unit = {},
    groupListState: LazyListState = rememberLazyListState(),
    tracksListState: LazyListState = rememberLazyListState()
) {
    val palette = NexaTheme.colors
    val groupKeys = remember(groups) { groups.keys.toList() }
    if (selectedGroup != null) {
        val tracks = groups[selectedGroup].orEmpty()
        val unfilteredTracks = unfilteredGroups[selectedGroup].orEmpty().ifEmpty { tracks }
        val displayTitle = groupDisplayNames[selectedGroup] ?: selectedGroup
        Column(modifier = Modifier.fillMaxSize()) {
            DrillDownHeader(
                title = displayTitle,
                countLabel = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
                onBack = { onSelectGroup(null) }
            )
            if (tracks.isEmpty()) {
                EmptyTabNotice(
                    title = if (hasQuery) "No matching tracks" else "No tracks in $displayTitle",
                    subtitle = if (hasQuery) "Try a different search term or go back." else "No audio files remain in this group."
                )
            } else {
                TrackListColumn(
                    tracks = tracks,
                    currentTrackId = currentTrackId,
                    isPlaying = isPlaying,
                    bottomPadding = bottomPadding,
                    selectedTrackIds = selectedTrackIds,
                    isSelectionMode = isSelectionMode,
                    onToggleSelectTrack = onToggleSelectTrack,
                    onLongPressTrack = onLongPressTrack,
                    onTrackClick = { t -> onTrackClick(t, unfilteredTracks) },
                    onTrackMoreClick = { t -> onTrackMoreClick(t, unfilteredTracks) },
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
                    end = 18.dp,
                    top = 4.dp,
                    bottom = bottomPadding.calculateBottomPadding() + 14.dp
                )
            ) {
                itemsIndexed(groupKeys, key = { _, it -> it }) { idx, name ->
                    val groupTracks = groups[name].orEmpty()
                    val count = groupTracks.size
                    GroupRowItem(
                        cacheKey = "${groupKeyPrefix}_$name",
                        candidateUris = remember(groupTracks) { groupTracks.take(8).map { it.uri } },
                        title = groupDisplayNames[name] ?: name,
                        subtitle = "$count ${if (count == 1) "song" else "songs"}",
                        icon = icon,
                        onClick = { onSelectGroup(name) }
                    )
                    if (idx < groupKeys.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = palette.lineSubtle,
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
private fun PlaylistSummaryRow(
    summary: PlaylistSummary,
    fallbackIcon: ImageVector,
    accentPrimary: Color,
    onClick: () -> Unit,
    onRenameClick: (() -> Unit)?,
    onDeleteClick: (() -> Unit)?
) {
    val palette = NexaTheme.colors
    val pl = summary.playlist
    val isAccentTinted = pl.isFavorites || summary.smartKind != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(10.dp))
            .premiumClickable(pressScale = 0.985f, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GroupCoverArtBox(
            cacheKey = "playlist_${pl.id}",
            candidateUris = summary.previewTrackUris,
            fallbackIcon = fallbackIcon,
            iconTint = if (isAccentTinted) accentPrimary else palette.inkPrimary,
            containerBg = if (isAccentTinted) accentPrimary.copy(alpha = 0.14f) else palette.pillBg,
            boxSize = 48.dp,
            cornerRadius = 10.dp,
            iconSize = 21.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pl.name,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${summary.validTrackCount} ${if (summary.validTrackCount == 1) "song" else "songs"}",
                fontFamily = InterFamily,
                fontSize = 12.5.sp,
                color = palette.inkSecondary
            )
        }
        if (onRenameClick != null) {
            SharpIconButton(
                onClick = onRenameClick,
                contentDescriptionText = "Rename playlist ${pl.name}",
                testTagName = "rename_playlist_${pl.id}"
            ) {
                Icon(
                    imageVector = AppVectors.EditRename,
                    contentDescription = null,
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (onDeleteClick != null) {
            SharpIconButton(
                onClick = onDeleteClick,
                contentDescriptionText = "Delete playlist ${pl.name}",
                testTagName = "delete_playlist_${pl.id}"
            ) {
                Icon(
                    imageVector = AppVectors.DeleteOutline,
                    contentDescription = null,
                    tint = palette.danger,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        SharpChevronRightIcon(
            color = palette.inkSecondary,
            size = 16.dp
        )
    }
}

@Composable
private fun GroupCoverArtBox(
    cacheKey: String,
    candidateUris: List<String>,
    fallbackIcon: ImageVector,
    iconTint: Color,
    containerBg: Color,
    boxSize: Dp = 50.dp,
    cornerRadius: Dp = 10.dp,
    iconSize: Dp = 22.dp
) {
    val context = LocalContext.current
    val firstUri = candidateUris.firstOrNull().orEmpty()
    val artworkUri by produceState<String?>(
        initialValue = null,
        cacheKey,
        firstUri,
        candidateUris.size
    ) {
        value = if (candidateUris.isEmpty()) {
            null
        } else {
            TrackArtworkLoader.findFirstArtworkUri(
                context = context,
                cacheKey = cacheKey,
                candidateUris = candidateUris
            )
        }
    }

    if (!artworkUri.isNullOrBlank()) {
        TrackArtworkBox(
            trackUri = artworkUri,
            iconTint = iconTint,
            boxSize = boxSize,
            cornerRadius = cornerRadius,
            iconSize = iconSize,
            backgroundColor = containerBg
        )
    } else {
        Box(
            modifier = Modifier
                .size(boxSize)
                .clip(RoundedCornerShape(cornerRadius))
                .background(containerBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun MusicFolderRowItem(
    title: String,
    subtitle: String,
    colorIndex: Int,
    onClick: () -> Unit
) {
    val palette = NexaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .clip(RoundedCornerShape(10.dp))
            .premiumClickable(pressScale = 0.985f, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NexaFolderIcon(
            darkMode = palette.isDark,
            highlighted = false,
            accentColor = palette.accent,
            colorIndex = colorIndex,
            modifier = Modifier.size(50.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = InterFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.5.sp,
                color = palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        SharpChevronRightIcon(
            color = palette.inkSecondary,
            size = 16.dp
        )
    }
}

@Composable
private fun GroupRowItem(
    cacheKey: String,
    candidateUris: List<String>,
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val accent = LocalAppAccent.current
    val palette = NexaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .clip(RoundedCornerShape(10.dp))
            .premiumClickable(pressScale = 0.985f, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GroupCoverArtBox(
            cacheKey = cacheKey,
            candidateUris = candidateUris,
            fallbackIcon = icon,
            iconTint = accent.primary,
            containerBg = palette.pillBg,
            boxSize = 50.dp,
            cornerRadius = 10.dp,
            iconSize = 22.dp
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = OutfitFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = palette.inkSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        SharpChevronRightIcon(
            color = palette.inkSecondary,
            size = 16.dp
        )
    }
}

@Composable
private fun DrillDownHeader(
    title: String,
    countLabel: String,
    onBack: () -> Unit,
    onRename: (() -> Unit)? = null,
    onExportM3u8: (() -> Unit)? = null,
    onExportJson: (() -> Unit)? = null
) {
    val accent = LocalAppAccent.current
    val palette = NexaTheme.colors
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
                NexaBackChevronIcon(
                    tint = palette.inkPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Back",
                    fontFamily = InterFamily,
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
                        visualCircleColor = palette.pillBg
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
                        containerColor = palette.surfaceElevated,
                        border = null,
                        tonalElevation = 0.dp,
                        shadowElevation = 6.dp
                    ) {
                        if (onExportM3u8 != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Export as M3U8",
                                        fontFamily = InterFamily,
                                        fontSize = 14.sp,
                                        color = palette.inkPrimary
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
                                        fontFamily = InterFamily,
                                        fontSize = 14.sp,
                                        color = palette.inkPrimary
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
            .verticalScroll(rememberScrollState())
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
