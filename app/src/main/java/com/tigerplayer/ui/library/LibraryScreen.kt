package com.tigerplayer.ui.library

import android.annotation.SuppressLint
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Upload
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.tigerplayer.ui.KeyboardTestTags
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.tigerplayer.R
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.model.Playlist
import com.tigerplayer.data.repository.ArtistDetails
import com.tigerplayer.engine.LibraryEngine
import com.tigerplayer.engine.LibraryEngine.Companion.LIKED_SONGS_ID
import com.tigerplayer.ui.player.LibraryArtist
import com.tigerplayer.ui.player.PlayerUiState
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.aardBlue
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.ensureVisibleOn
import com.tigerplayer.ui.theme.glassEffect
import com.tigerplayer.utils.ArtistUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    viewModel: PlayerViewModel,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToPlaylist: (Long, String) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 🔥 NEW: Pull pre-seeded artist profiles from the VM vault
    val artistDetails by viewModel.artistDetails.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val tabs = listOf("Songs", "Albums", "Artists", "Playlists", "Folders")
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val scope = rememberCoroutineScope()

    var isSearchActive by remember { mutableStateOf(false) }
    val rawSearchQuery by viewModel.rawSearchQuery.collectAsStateWithLifecycle()
    val debouncedQuery = uiState.searchQuery

    val matchedArtists = remember(debouncedQuery, uiState.artists) {
        if (debouncedQuery.isBlank()) emptyList()
        else uiState.artists.filter { it.name.contains(debouncedQuery, ignoreCase = true) }
    }

    val matchedAlbums = remember(debouncedQuery, uiState.tracks) {
        if (debouncedQuery.isBlank()) emptyList()
        else uiState.tracks
            .filter { it.album.contains(debouncedQuery, ignoreCase = true) }
            .distinctBy { it.album.lowercase().trim() }
    }

    val matchedTracks = remember(debouncedQuery, uiState.tracks) {
        if (debouncedQuery.isBlank()) emptyList()
        else uiState.tracks.filter { it.title.contains(debouncedQuery, ignoreCase = true) }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val hapticFeedback = LocalHapticFeedback.current
    val playlists by viewModel.customPlaylists.collectAsStateWithLifecycle(initialValue = emptyList())
    var searchTrackForOptions by remember { mutableStateOf<AudioTrack?>(null) }
    val isImeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding()
    ) {
        AnimatedLibraryHeader(
            query = rawSearchQuery,
            isSearchActive = isSearchActive,
            onSearchToggle = {
                isSearchActive = !isSearchActive
                if (!isSearchActive) {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    viewModel.clearSearch()
                }
            },
            onQueryChange = { viewModel.onSearchQueryChanged(it) }
        )

        VanguardLibraryTabs(
            tabs = tabs,
            pagerState = pagerState,
            coroutineScope = scope
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (rawSearchQuery.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = if (isImeVisible) 16.dp else 120.dp)
                ) {
                    // Passed artistDetails downstream to render HD search results
                    renderSearchResults(
                        uiState = uiState,
                        viewModel = viewModel,
                        matchedArtists = matchedArtists,
                        matchedAlbums = matchedAlbums,
                        matchedTracks = matchedTracks,
                        onNavigateToAlbum = { album ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onNavigateToAlbum(album)
                        },
                        onNavigatetoArtist = { artist ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onNavigateToArtist(artist)
                        },
                        artistDetails = artistDetails,
                        onTrackSelected = {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        },
                        onTrackOptionsClick = { track ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            searchTrackForOptions = track
                        }
                    )
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (page) {
                        0 -> SongsTab(viewModel, onNavigateToAlbum)
                        1 -> AlbumsTab(viewModel, onNavigateToAlbum)
                        2 -> ArtistsTab(viewModel, onNavigateToArtist)
                        3 -> PlaylistsTab(viewModel, onNavigateToPlaylist)
                        4 -> FoldersTab(viewModel, onNavigateToAlbum)
                    }
                }
            }
        }
    }

    searchTrackForOptions?.let { selectedTrack ->
        SongOptionsSheet(
            track = selectedTrack,
            playlists = playlists,
            onDismiss = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                searchTrackForOptions = null
            },
            onPlayNext = {
                viewModel.addNextToQueue(selectedTrack)
                searchTrackForOptions = null
            },
            onAddToQueue = {
                viewModel.addToQueue(selectedTrack)
                searchTrackForOptions = null
            },
            onAddToPlaylist = { playlistId ->
                viewModel.addTrackToPlaylist(playlistId, selectedTrack)
                searchTrackForOptions = null
            },
            onToggleLike = {
                viewModel.toggleTrackLikeStatus(selectedTrack)
            },
            onGoToAlbum = { albumName ->
                isSearchActive = false
                viewModel.clearSearch()
                onNavigateToAlbum(albumName)
                searchTrackForOptions = null
            },
            onQueueAdded = {
                Toast.makeText(
                    context,
                    "${it.title} added to queue",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onPlaylistAdded = { song, playlist ->
                Toast.makeText(
                    context,
                    "${song.title} added to ${playlist.name}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }
}

// ==========================================
// --- PREMIUM HEADER & SEARCH ---
// ==========================================

@Composable
fun AnimatedLibraryHeader(
    query: String,
    isSearchActive: Boolean,
    onSearchToggle: () -> Unit,
    onQueryChange: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            focusRequester.requestFocus()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .height(60.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(
            visible = !isSearchActive,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally()
        ) {
            Text(
                text = "ARCHIVES",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.5).sp,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        AnimatedContent(
            targetState = isSearchActive,
            transitionSpec = {
                (fadeIn(tween(300)) + slideInHorizontally { it / 2 }).togetherWith(
                    fadeOut(tween(200)) + slideOutHorizontally { it / 2 }
                )
            }, label = "SearchBarAnimation"
        ) { searchActive ->
            if (searchActive) {
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search your library...", style = MaterialTheme.typography.bodyMedium) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .focusRequester(focusRequester)
                        .testTag(KeyboardTestTags.LIBRARY_SEARCH_FIELD)
                        .glassEffect(CircleShape),
                    shape = CircleShape,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search,
                        keyboardType = KeyboardType.Text,
                        autoCorrectEnabled = false
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = { keyboardController?.hide() }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.aardBlue,
                        unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.aardBlue) },
                    trailingIcon = {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onSearchToggle()
                        }) {
                            Icon(Icons.Default.Close, "Close", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                )
            } else {
                IconButton(
                    onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSearchToggle() },
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .size(48.dp)
                ) {
                    Icon(Icons.Default.Search, "Search", tint = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

// ==========================================
// --- TACTILE NAVIGATION TABS ---
// ==========================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VanguardLibraryTabs(
    tabs: List<String>,
    pagerState: PagerState,
    coroutineScope: CoroutineScope
) {
    val hapticFeedback = LocalHapticFeedback.current
    val lazyListState = rememberLazyListState()

    // 🔥 THE FIX: Smoothly auto-centers the active tab in the viewport
    LaunchedEffect(pagerState.currentPage) {
        if (tabs.isNotEmpty()) {
            lazyListState.animateScrollToItem(
                index = pagerState.currentPage,
                scrollOffset = -180 // Approximate mid-offset to keep the tab nicely centered
            )
        }
    }

    LazyRow(
        state = lazyListState,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(tabs) { index, title ->
            val isSelected = pagerState.currentPage == index

            val backgroundColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.aardBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "TabBackground"
            )
            val contrastBackground = backgroundColor.compositeOver(MaterialTheme.colorScheme.background)
            val textColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary.ensureVisibleOn(contrastBackground, minContrast = 4.5)
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.74f)
                },
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "TabText"
            )
            val scale by animateFloatAsState(
                targetValue = if (isSelected) 1.08f else 1f,
                animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow),
                label = "TabScale"
            )

            // Dynamic 3D depth parameters
            val elevation = if (isSelected) 8.dp else 2.dp
            val borderBrush = if (isSelected) {
                Brush.verticalGradient(listOf(MaterialTheme.colorScheme.onSurface.copy(0.22f), Color.Transparent))
            } else {
                Brush.verticalGradient(listOf(MaterialTheme.colorScheme.outlineVariant.copy(0.7f), MaterialTheme.colorScheme.outlineVariant.copy(0.2f)))
            }

            Box(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .shadow(
                        elevation = elevation,
                        shape = CircleShape,
                        ambientColor = if (isSelected) MaterialTheme.aardBlue.copy(0.5f) else Color.Black.copy(0.2f),
                        spotColor = if (isSelected) MaterialTheme.aardBlue else Color.Black
                    )
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(backgroundColor)
                    .border(width = 1.dp, brush = borderBrush, shape = CircleShape)
                    .bounceClick {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        coroutineScope.launch { pagerState.animateScrollToPage(index) }
                    }
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = textColor,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.8.sp
                )
            }
        }
    }
}


@Composable
fun SortRow(
    currentOrder: LibraryEngine.SortOrder,
    onOrderSelected: (LibraryEngine.SortOrder) -> Unit,
    options: List<LibraryEngine.SortOrder>
) {
    var expanded by remember { mutableStateOf(false) }
    val menuBackground = MaterialTheme.colorScheme.surface
    val safeLabelColor = MaterialTheme.colorScheme.onSurface
        .copy(alpha = 0.7f)
        .ensureVisibleOn(menuBackground, minContrast = 3.6)
    val safeAccent = MaterialTheme.aardBlue.ensureVisibleOn(menuBackground, minContrast = 3.0)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            TextButton(
                onClick = { expanded = true },
                colors = ButtonDefaults.textButtonColors(contentColor = safeLabelColor)
            ) {
                Icon(WitcherIcons.Sort, null, tint = safeLabelColor, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = currentOrder.name.replace("_", " "),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(menuBackground)
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                option.name.replace("_", " "),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (option == currentOrder) FontWeight.Bold else FontWeight.Normal,
                                color = if (option == currentOrder) safeAccent else safeLabelColor
                            )
                        },
                        onClick = {
                            onOrderSelected(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}


// ==========================================
// --- TAB IMPLEMENTATIONS ---
// ==========================================

@Composable
fun SongsTab(viewModel: PlayerViewModel, onNavigateToAlbum: (String) -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentTrack = uiState.currentTrack
    val tracks = uiState.tracks
    val listState = rememberLazyListState()
    val hapticFeedback = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    var trackForOptions by remember { mutableStateOf<AudioTrack?>(null) }
    var tracksToEditTags by remember { mutableStateOf<List<AudioTrack>?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedTrackIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val playlists by viewModel.customPlaylists.collectAsStateWithLifecycle(initialValue = emptyList())



    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Summoning Archives...",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f)
            )
        }
        return
    }

    val firstVisibleItem by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    LaunchedEffect(firstVisibleItem) {
        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (isSelectionMode) {
            val localSelected = tracks.filter { it.id in selectedTrackIds && it.isLocal && !it.isRemote }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${selectedTrackIds.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            val localIds = tracks.filter { it.isLocal && !it.isRemote }.map { it.id }.toSet()
                            selectedTrackIds = if (selectedTrackIds.containsAll(localIds)) emptySet() else localIds
                        }) {
                            Text("All")
                        }
                        Button(
                            onClick = { tracksToEditTags = localSelected },
                            enabled = localSelected.isNotEmpty()
                        ) {
                            Text("Edit Tags")
                        }
                        TextButton(onClick = {
                            isSelectionMode = false
                            selectedTrackIds = emptySet()
                        }) {
                            Text("Cancel")
                        }
                    }
                }
            }
        } else {
            SortRow(
                currentOrder = uiState.trackSortOrder,
                onOrderSelected = { viewModel.setTrackSortOrder(it) },
                options = listOf(
                    LibraryEngine.SortOrder.TITLE,
                    LibraryEngine.SortOrder.ARTIST,
                    LibraryEngine.SortOrder.DATE_ADDED,
                    LibraryEngine.SortOrder.RELEASE_DATE
                )
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 140.dp)
        ) {
            itemsIndexed(items = tracks, key = { _, track -> "song_${track.id}" }) { index, track ->
                val isActive = currentTrack?.id == track.id
                val tiltX by animateFloatAsState(
                    targetValue = if (isActive) -12f else 0f,
                    label = "tiltX"
                )
                val activeScale by animateFloatAsState(
                    targetValue = if (isActive) 1.04f else 1f,
                    label = "scale"
                )

                Box(
                    modifier = Modifier
                        .animateItem()
                        .graphicsLayer {
                            val itemInfo =
                                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                            if (itemInfo != null) {
                                val viewportCenter = listState.layoutInfo.viewportSize.height / 2f
                                val itemCenter = itemInfo.offset + (itemInfo.size / 2f)
                                val fraction =
                                    ((itemCenter - viewportCenter) / viewportCenter).coerceIn(
                                        -1f,
                                        1f
                                    )

                                // 🔥 TRUE 3D CYLINDER PHYSICS
                                translationX =
                                    (fraction * fraction) * 45f // Slides outwards at screen boundaries
                                rotationX =
                                    fraction * -28f // Roll tilt backwards/forwards on scroll
                                rotationY = fraction * -8f  // Dynamic yaw angle
                                rotationZ = fraction * 2.5f // Slight twist

                                val baseScale = 1f - (abs(fraction) * 0.12f)
                                scaleX = baseScale * activeScale
                                scaleY = baseScale * activeScale
                                alpha = (1f - (abs(fraction) * 0.45f)).coerceIn(0.3f, 1f)
                                cameraDistance = 14f * density
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    SongItem(
                        track = track,
                        isActive = isActive,
                        isPlaying = uiState.isPlaying && isActive,
                        isSelectionMode = isSelectionMode,
                        isSelected = track.id in selectedTrackIds,
                        onClick = {
                            if (isSelectionMode) {
                                selectedTrackIds = if (track.id in selectedTrackIds) {
                                    selectedTrackIds - track.id
                                } else {
                                    selectedTrackIds + track.id
                                }
                            } else {
                                viewModel.playTrack(track)
                            }
                        },
                        onLongClick = if (track.isLocal && !track.isRemote) {
                            {
                                isSelectionMode = true
                                selectedTrackIds = selectedTrackIds + track.id
                            }
                        } else null,
                        onOptionsClick = { trackForOptions = track }
                    )


                }
            }
        }
        trackForOptions?.let { selectedTrack ->
            SongOptionsSheet(
                track = selectedTrack,
                playlists = playlists,
                onDismiss = { trackForOptions = null },
                onPlayNext = {
                    viewModel.addNextToQueue(selectedTrack)
                },
                onAddToPlaylist = { playlistId ->
                    viewModel.addTrackToPlaylist(playlistId, selectedTrack)
                },
                onGoToAlbum = { albumName ->
                    onNavigateToAlbum(albumName)
                },
                onEditTags = {
                    tracksToEditTags = listOf(selectedTrack)
                },
                onQueueAdded = {
                    Toast.makeText(
                        context,
                        "${it.title} added to queue",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onPlaylistAdded = { song, playlist ->
                    Toast.makeText(
                        context,
                        "${song.title} added to ${playlist.name}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
        tracksToEditTags?.let { targetTracks ->
            TagEditorSheet(
                tracks = targetTracks,
                onDismiss = { tracksToEditTags = null },
                onSaved = {
                    isSelectionMode = false
                    selectedTrackIds = emptySet()
                    Toast.makeText(context, "Tags saved", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
    }


@Composable
fun AlbumsTab(viewModel: PlayerViewModel, onNavigateToAlbum: (String) -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val albums = uiState.albums
    val gridState = rememberLazyGridState()
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    var selectedAlbumKeys by remember { mutableStateOf<List<String>>(emptyList()) }

    val tracksByAlbumKey = remember(uiState.tracks) {
        uiState.tracks.groupBy {
            com.tigerplayer.engine.playback.PlaybackQueuePolicy.normalizeAlbumKey(it.album)
        }
    }

    if (albums.isEmpty()) { EmptyArchiveState("Forging Albums...") ; return }

    val firstVisibleItem by remember { derivedStateOf { gridState.firstVisibleItemIndex } }
    LaunchedEffect(firstVisibleItem) { hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    fun resolveSelectedTracks(): List<AudioTrack> {
        val resolved = com.tigerplayer.engine.playback.PlaybackQueuePolicy.resolveOrderedAlbumTracks(
            selectedKeys = selectedAlbumKeys,
            tracksByAlbumKey = tracksByAlbumKey
        )
        if (resolved.isEmpty()) {
            android.widget.Toast.makeText(
                context,
                "Selected Spotify albums cannot be queued",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
        return resolved
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            SortRow(
                currentOrder = uiState.albumSortOrder,
                onOrderSelected = { viewModel.setAlbumSortOrder(it) },
                options = listOf(
                    LibraryEngine.SortOrder.TITLE,
                    LibraryEngine.SortOrder.ARTIST,
                    LibraryEngine.SortOrder.DATE_ADDED,
                    LibraryEngine.SortOrder.RELEASE_DATE
                )
            )

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 24.dp,
                    end = 24.dp,
                    top = 8.dp,
                    bottom = if (selectedAlbumKeys.isNotEmpty()) 190.dp else 140.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                itemsIndexed(
                    items = albums,
                    key = { idx, album -> "alb_${album.name.length}:${album.name}_${album.artist}_$idx" }
                ) { _, album ->
                    var itemYOffset by remember { mutableStateOf(0f) }
                    val albumKey = com.tigerplayer.engine.playback.PlaybackQueuePolicy.normalizeAlbumKey(album.name)
                    val orderIndex = selectedAlbumKeys.indexOf(albumKey).takeIf { it >= 0 }?.plus(1)

                    AlbumGridCard(
                        title = album.name,
                        artist = album.artist,
                        artworkUri = album.artworkUri,
                        trackCount = album.trackCount,
                        year = album.year,
                        selectionOrder = orderIndex,
                        onLongClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedAlbumKeys = com.tigerplayer.engine.playback.PlaybackQueuePolicy
                                .toggleOrderedSelection(selectedAlbumKeys, albumKey)
                        },
                        modifier = Modifier
                            .onGloballyPositioned { coordinates ->
                                itemYOffset = coordinates.positionInWindow().y + (coordinates.size.height / 2)
                            }
                            .graphicsLayer {
                                val viewportCenter = size.height * 2.5f
                                val distanceFromCenter = (itemYOffset - viewportCenter) / viewportCenter
                                val coercedOffset = distanceFromCenter.coerceIn(-1f, 1f)

                                rotationX = coercedOffset * -30f
                                cameraDistance = 16f * density

                                val scale = 1f - (abs(coercedOffset) * 0.1f)
                                scaleX = scale
                                scaleY = scale
                                alpha = 1f - (abs(coercedOffset) * 0.3f)
                            },
                        onClick = {
                            if (selectedAlbumKeys.isNotEmpty()) {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedAlbumKeys = com.tigerplayer.engine.playback.PlaybackQueuePolicy
                                    .toggleOrderedSelection(selectedAlbumKeys, albumKey)
                            } else {
                                onNavigateToAlbum(album.name)
                            }
                        }
                    )
                }
            }
        }

        if (selectedAlbumKeys.isNotEmpty()) {
            MultiAlbumSelectionBar(
                selectedCount = selectedAlbumKeys.size,
                accentColor = MaterialTheme.colorScheme.primary,
                onPlay = {
                    val tracks = resolveSelectedTracks()
                    if (tracks.isNotEmpty()) {
                        viewModel.playAll(tracks)
                        selectedAlbumKeys = emptyList()
                    }
                },
                onPlayNext = {
                    val tracks = resolveSelectedTracks()
                    if (tracks.isNotEmpty()) {
                        viewModel.playNextBatch(tracks)
                        android.widget.Toast.makeText(
                            context,
                            "Playing ${tracks.size} tracks next",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        selectedAlbumKeys = emptyList()
                    }
                },
                onAddToQueue = {
                    val tracks = resolveSelectedTracks()
                    if (tracks.isNotEmpty()) {
                        viewModel.addBatchToQueue(tracks)
                        android.widget.Toast.makeText(
                            context,
                            "Queued ${tracks.size} tracks",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        selectedAlbumKeys = emptyList()
                    }
                },
                onClear = { selectedAlbumKeys = emptyList() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 96.dp)
            )
        }
    }
}

@Composable
fun ArtistsTab(viewModel: PlayerViewModel, onNavigateToArtist: (String) -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val artistDetailsMap by viewModel.artistDetails.collectAsStateWithLifecycle()

    val artists = uiState.artists
    val gridState = rememberLazyGridState()
    val context = LocalContext.current

    if (artists.isEmpty()) { EmptyArchiveState("Awakening Legends..."); return }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 140.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        items(artists, key = { it.name }) { artist ->

            val normalizedKey = remember(artist.name) {
                ArtistUtils.getBaseArtist(artist.name).lowercase().trim()
            }

            val profile = artistDetailsMap[normalizedKey]

            val artistCover = remember(profile?.imageUrl, artist.name, uiState.tracks) {
                profile?.imageUrl?.takeIf { it.isNotBlank() }
                    ?: uiState.tracks.firstOrNull { it.artist.equals(artist.name, ignoreCase = true) }?.artworkUri?.toString()
            }

            val imageRequest = remember(artistCover) {
                ImageRequest.Builder(context)
                    .data(artistCover)
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .bounceClick { onNavigateToArtist(artist.name) }
                    .animateItem()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .shadow(8.dp, CircleShape, spotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (artistCover != null) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = artist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = WitcherIcons.Artist,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun PlaylistsTab(
    viewModel: PlayerViewModel,
    onNavigateToPlaylist: (Long, String) -> Unit,
    smartPlaylistViewModel: SmartPlaylistViewModel = hiltViewModel()
) {
    val playlists by viewModel.customPlaylists.collectAsStateWithLifecycle(initialValue = emptyList())
    val smartPlaylists by smartPlaylistViewModel.smartPlaylists.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val likedPlaylist = remember(playlists) { playlists.find { it.id == LIKED_SONGS_ID } }
    val userPlaylists = remember(playlists) { playlists.filterNot { it.id == LIKED_SONGS_ID } }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var showSmartBuilder by remember { mutableStateOf(false) }
    var editingSmartPlaylist by remember { mutableStateOf<com.tigerplayer.engine.library.SmartPlaylist?>(null) }
    var selectedSmartPlaylistId by remember { mutableStateOf<Long?>(null) }
    val selectedSmartPlaylist = remember(smartPlaylists, selectedSmartPlaylistId) {
        smartPlaylists.find { it.id == selectedSmartPlaylistId }
    }
    val selectedSmartTracks by remember(selectedSmartPlaylist) {
        val sp = selectedSmartPlaylist
        if (sp == null) kotlinx.coroutines.flow.flowOf(emptyList())
        else smartPlaylistViewModel.observeTracks(sp)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val importM3uLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val result = viewModel.importM3uPlaylist(uri)
                if (result.isSuccess) {
                    val import = result.getOrNull()
                    val message = if ((import?.unmatchedCount ?: 0) > 0) {
                        "Imported '${import?.playlistName}': ${import?.importedCount} tracks mapped, ${import?.unmatchedCount} unmatched"
                    } else {
                        "Imported '${import?.playlistName}': ${import?.importedCount} tracks"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(
                        context,
                        "M3U import failed: ${result.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    if (showCreateDialog) {
        val focusRequester = remember { FocusRequester() }
        val keyboardController = LocalSoftwareKeyboardController.current

        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }

        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                keyboardController?.hide()
            },
            title = { Text("NEW PLAYLIST", fontWeight = FontWeight.Black) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag(KeyboardTestTags.PLAYLIST_CREATE_NAME_FIELD),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (newPlaylistName.isNotBlank()) {
                                viewModel.createPlaylist(newPlaylistName)
                                newPlaylistName = ""
                                showCreateDialog = false
                                keyboardController?.hide()
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.aardBlue,
                        cursorColor = MaterialTheme.aardBlue
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            viewModel.createPlaylist(newPlaylistName)
                            newPlaylistName = ""
                            showCreateDialog = false
                            keyboardController?.hide()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.aardBlue)
                ) {
                    Text("FORGE", fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    keyboardController?.hide()
                }) {
                    Text("CANCEL", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp)
        )
    }

    if (showSmartBuilder) {
        val editing = editingSmartPlaylist
        SmartPlaylistBuilderDialog(
            initialState = editing?.toEditorState() ?: SmartRuleEditorState(),
            presets = smartPlaylistViewModel.starterPresets,
            isEditing = editing != null,
            onDismiss = {
                showSmartBuilder = false
                editingSmartPlaylist = null
            },
            onSave = { editorState ->
                val predicate = editorState.toSmartPredicate()
                val limit = editorState.limitText.toIntOrNull()?.takeIf { it > 0 }
                if (editing != null) {
                    smartPlaylistViewModel.updateSmartPlaylist(
                        existing = editing,
                        name = editorState.name,
                        predicate = predicate,
                        sortBy = editorState.sortBy,
                        sortDescending = editorState.sortDescending,
                        limitCount = limit
                    )
                } else {
                    smartPlaylistViewModel.createSmartPlaylist(
                        name = editorState.name,
                        predicate = predicate,
                        sortBy = editorState.sortBy,
                        sortDescending = editorState.sortDescending,
                        limitCount = limit
                    )
                }
                showSmartBuilder = false
                editingSmartPlaylist = null
            }
        )
    }

    if (selectedSmartPlaylist != null) {
        SmartPlaylistDetailSheet(
            smartPlaylist = selectedSmartPlaylist,
            tracks = selectedSmartTracks,
            onDismiss = { selectedSmartPlaylistId = null },
            onPlayAll = { smartPlaylistViewModel.playAll(selectedSmartTracks) },
            onShuffle = { smartPlaylistViewModel.shufflePlay(selectedSmartTracks) },
            onQueueAll = {
                smartPlaylistViewModel.queueAll(selectedSmartTracks)
                Toast.makeText(context, "Queued ${selectedSmartTracks.size} tracks", Toast.LENGTH_SHORT).show()
            },
            onEdit = {
                editingSmartPlaylist = selectedSmartPlaylist
                showSmartBuilder = true
            },
            onDelete = {
                smartPlaylistViewModel.deleteSmartPlaylist(selectedSmartPlaylist.id)
                selectedSmartPlaylistId = null
            },
            onPlayTrack = { track -> smartPlaylistViewModel.playTrack(track, selectedSmartTracks) },
            onQueueTrack = { track ->
                smartPlaylistViewModel.addToQueue(track)
                Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SortRow(
            currentOrder = uiState.playlistSortOrder,
            onOrderSelected = { viewModel.setPlaylistSortOrder(it) },
            options = listOf(
                LibraryEngine.SortOrder.TITLE,
                LibraryEngine.SortOrder.DATE_ADDED
            )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 140.dp)
        ) {
            item(key = "hero_liked") {
                PremiumLikedSongsCard(trackCount = likedPlaylist?.trackCount ?: 0) {
                    onNavigateToPlaylist(LIKED_SONGS_ID, "Liked Songs")
                }
                Spacer(modifier = Modifier.height(24.dp))
            }

            item(key = "action_forge") {
                PremiumActionRow(
                    icon = WitcherIcons.Add,
                    title = "Forge New Playlist",
                    onClick = { showCreateDialog = true }
                )
                Spacer(modifier = Modifier.height(12.dp))
                Box(modifier = Modifier.testTag(SmartPlaylistTestTags.CREATE_BUTTON)) {
                    PremiumActionRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Forge Smart Playlist",
                        onClick = {
                            editingSmartPlaylist = null
                            showSmartBuilder = true
                        }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                PremiumActionRow(
                    icon = Icons.Rounded.Upload,
                    title = "Import M3U / M3U8 Playlist",
                    onClick = {
                        importM3uLauncher.launch(
                            arrayOf(
                                "audio/x-mpegurl",
                                "audio/mpegurl",
                                "application/vnd.apple.mpegurl",
                                "application/x-mpegurl",
                                "text/plain",
                                "*/*"
                            )
                        )
                    }
                )
                Spacer(modifier = Modifier.height(32.dp))
            }

            if (smartPlaylists.isNotEmpty()) {
                item(key = "header_smart_playlists") {
                    Text(
                        text = "SMART PLAYLISTS",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.aardBlue,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                items(smartPlaylists, key = { "smart_${it.id}" }) { smartPlaylist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .border(1.dp, MaterialTheme.aardBlue.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                            .bounceClick { selectedSmartPlaylistId = smartPlaylist.id }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag(SmartPlaylistTestTags.card(smartPlaylist.id)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.aardBlue.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.aardBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = smartPlaylist.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = smartPlaylist.predicate.summarize(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                item(key = "spacer_smart_playlists") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }

            if (userPlaylists.isNotEmpty()) {
                item(key = "header_grimoires") {
                    Text(
                        text = "YOUR PLAYLISTS",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }
                items(userPlaylists, key = { it.id }) { playlist ->
                    PlaylistRow(
                        playlist = playlist,
                        onClick = { onNavigateToPlaylist(playlist.id, playlist.name) }
                    )
                }
            }
        }
    }
}

@Composable
fun FoldersTab(viewModel: PlayerViewModel, onNavigateToAlbum: (String) -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentTrack = uiState.currentTrack
    val playlists by viewModel.customPlaylists.collectAsStateWithLifecycle(initialValue = emptyList())
    var trackForOptions by remember { mutableStateOf<AudioTrack?>(null) }

    // Local tracks are the only ones with a filesystem `path`, so remote/Navidrome tracks are
    // naturally excluded from the folder browser.
    val localTracks = remember(uiState.tracks) { uiState.tracks.filter { !it.path.isNullOrBlank() } }
    val folderIndex = remember(localTracks) { viewModel.buildFolderIndex(localTracks) }
    var currentPath by remember { mutableStateOf("") }
    val currentContents = folderIndex[currentPath] ?: folderIndex[""]

    BackHandler(enabled = currentPath.isNotEmpty()) {
        currentPath = currentPath.substringBeforeLast('/', missingDelimiterValue = "")
    }

    if (localTracks.isEmpty()) {
        EmptyArchiveState("No Local Archives Found...")
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (currentPath.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bounceClick { currentPath = currentPath.substringBeforeLast('/', missingDelimiterValue = "") }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up a folder", tint = MaterialTheme.aardBlue)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = (currentContents?.name ?: "Root").uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }
        }

        if (currentContents == null || (currentContents.subfolders.isEmpty() && currentContents.tracks.isEmpty())) {
            EmptyArchiveState("Folder is Empty...")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 140.dp)
            ) {
                items(currentContents.subfolders, key = { "folder_$it" }) { folderPath ->
                    val folderName = folderIndex[folderPath]?.name ?: folderPath.substringAfterLast('/')
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                            .bounceClick { currentPath = folderPath }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.aardBlue)
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = folderName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1
                        )
                    }
                }

                items(currentContents.tracks, key = { "track_${it.id}" }) { track ->
                    val isActive = currentTrack?.id == track.id
                    Box(modifier = Modifier.padding(vertical = 4.dp)) {
                        SongItem(
                            track = track,
                            isActive = isActive,
                            isPlaying = uiState.isPlaying && isActive,
                            onClick = { viewModel.playTrack(track) },
                            onOptionsClick = { trackForOptions = track }
                        )
                    }
                }
            }
        }
    }

    trackForOptions?.let { selectedTrack ->
        SongOptionsSheet(
            track = selectedTrack,
            playlists = playlists,
            onDismiss = { trackForOptions = null },
            onPlayNext = { viewModel.addNextToQueue(selectedTrack) },
            onAddToPlaylist = { playlistId -> viewModel.addTrackToPlaylist(playlistId, selectedTrack) },
            onGoToAlbum = { albumName -> onNavigateToAlbum(albumName) }
        )
    }
}

// ==========================================
// --- PREMIUM SUB-COMPONENTS ---
// ==========================================


    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun SongItem(
        track: AudioTrack,
        isActive: Boolean,
        isPlaying: Boolean = false,
        isSelectionMode: Boolean = false,
        isSelected: Boolean = false,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)? = null,
        onOptionsClick: (() -> Unit)? = null,
        modifier: Modifier = Modifier
    ) {
        val titleColor by animateColorAsState(
            targetValue = if (isActive) MaterialTheme.aardBlue else MaterialTheme.colorScheme.onSurface,
            animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
            label = "titleColorAnim"
        )

        val bgColor by animateColorAsState(
            targetValue = if (isActive) MaterialTheme.aardBlue.copy(alpha = 0.08f) else Color.Transparent,
            animationSpec = tween(durationMillis = 300),
            label = "bgColorAnim"
        )

        val cardElevation = if (isActive) 4.dp else 0.dp

        Row(
            modifier = modifier
                .fillMaxWidth()
                .shadow(
                    elevation = cardElevation,
                    shape = RoundedCornerShape(16.dp),
                    ambientColor = MaterialTheme.aardBlue.copy(0.1f),
                    spotColor = MaterialTheme.aardBlue.copy(0.25f)
                )
                .clip(RoundedCornerShape(16.dp))
                .background(bgColor)
                .border(
                    width = 1.dp,
                    brush = if (isActive) {
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.aardBlue.copy(0.3f),
                                Color.Transparent
                            )
                        )
                    } else {
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                    },
                    shape = RoundedCornerShape(16.dp)
                )
                .let { baseModifier ->
                    if (onLongClick != null) {
                        baseModifier.combinedClickable(
                            onClick = onClick,
                            onLongClick = onLongClick
                        )
                    } else {
                        baseModifier.bounceClick { onClick() }
                    }
                }
                .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
            // --- 3D-GLOW ARTWORK PORTAL ---
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .shadow(
                        elevation = if (isActive) 6.dp else 2.dp,
                        shape = RoundedCornerShape(12.dp),
                        spotColor = if (isActive) MaterialTheme.aardBlue else Color.Black
                    )
                    .clip(RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = track.artworkUri,
                    contentDescription = "Album Art",
                    contentScale = ContentScale.Crop,
                    fallback = painterResource(R.drawable.ic_tiger_logo),
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )

                if (isActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        MiniEqualizer(isAnimating = isPlaying, color = MaterialTheme.aardBlue)
                    }
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            // --- TITLE & METADATA COLUMN ---
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isActive) FontWeight.Black else FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = track.artist.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // --- ⏰ DURATION DISPLAY ---
            Text(
                text = formatDuration(track.durationMs),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                color = if (isActive) MaterialTheme.aardBlue.copy(0.9f) else MaterialTheme.colorScheme.onSurface.copy(
                    alpha = 0.58f
                ),
                modifier = Modifier.padding(horizontal = 6.dp)
            )

            // --- OPTIONS DOTS TRIGGER ---
            if (onOptionsClick != null) {
                IconButton(
                    onClick = { onOptionsClick() },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = WitcherIcons.Options,
                        contentDescription = "Track Menu Options",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.52f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }


    /**
     * A sleek, 3-bar animated equalizer to indicate playback state on list items.
     */
    @Composable
    fun MiniEqualizer(isAnimating: Boolean, color: Color) {
        val transition = rememberInfiniteTransition(label = "MiniEqualizerTransition")

        // Create rhythmic, staggered heights
        val bar1Height by transition.animateFloat(
            initialValue = 0.25f,
            targetValue = if (isAnimating) 0.9f else 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(420, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "Bar1"
        )
        val bar2Height by transition.animateFloat(
            initialValue = 0.15f,
            targetValue = if (isAnimating) 0.8f else 0.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(550, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "Bar2"
        )
        val bar3Height by transition.animateFloat(
            initialValue = 0.3f,
            targetValue = if (isAnimating) 0.95f else 0.4f,
            animationSpec = infiniteRepeatable(
                animation = tween(380, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "Bar3"
        )

        Row(
            modifier = Modifier
                .width(18.dp)
                .height(18.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(bar1Height)
                    .clip(CircleShape)
                    .background(color)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(bar2Height)
                    .clip(CircleShape)
                    .background(color)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(bar3Height)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }


/**
 * Parses track durations safely into a standardized layout format.
 */
@Composable
fun PlaylistRow(playlist: Playlist, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f), RoundedCornerShape(20.dp))
            .bounceClick { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .shadow(8.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (playlist.artworkUri != null) {
                AsyncImage(
                    model = playlist.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.aardBlue,
                                    MaterialTheme.aardBlue.copy(alpha = 0.6f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(WitcherIcons.Playlist, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(28.dp))
                }
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${playlist.trackCount} CHANTS COLLECTED",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f),
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
        }
        Icon(
            WitcherIcons.Next,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            modifier = Modifier.size(16.dp)
        )
    }
    Spacer(modifier = Modifier.height(12.dp))
}

@Composable
fun PremiumLikedSongsCard(trackCount: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .shadow(16.dp, RoundedCornerShape(24.dp), spotColor = MaterialTheme.aardBlue)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.aardBlue,
                        Color(0xFF4A00E0)
                    )
                )
            )
            .bounceClick { onClick() }
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.1f), Color.Transparent))))

        Row(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Liked Songs",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "$trackCount Chants bound to your soul",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(Color.White.copy(alpha = 0.2f), CircleShape)
                    .glassEffect(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(WitcherIcons.Favorite, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
fun PremiumActionRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(label = "breath")
    val alphaAnim by infiniteTransition.animateFloat(
        initialValue = 0.02f, targetValue = 0.08f,
        animationSpec = infiniteRepeatable(animation = tween(2000, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "breath_alpha"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = alphaAnim))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f), RoundedCornerShape(20.dp))
            .bounceClick { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(MaterialTheme.aardBlue.copy(alpha = 0.15f), CircleShape)
                .border(1.dp, MaterialTheme.aardBlue.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.aardBlue, modifier = Modifier.size(24.dp))
        }

        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp
        )
    }
}

// ==========================================
// --- SEARCH RENDERER ---
// ==========================================

fun LazyListScope.renderSearchResults(
    uiState: PlayerUiState,
    viewModel: PlayerViewModel,
    matchedArtists: List<LibraryArtist>,
    matchedAlbums: List<AudioTrack>,
    matchedTracks: List<AudioTrack>,
    onNavigateToAlbum: (String) -> Unit,
    onNavigatetoArtist: (String) -> Unit,
    artistDetails: Map<String, ArtistDetails>,
    onTrackSelected: (() -> Unit)? = null,
    onTrackOptionsClick: ((AudioTrack) -> Unit)? = null
) {
    if (matchedArtists.isNotEmpty()) {
        item {
            Text(
                text = "ARTISTS",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
            )
        }
        items(matchedArtists, key = { "artist_${it.name}" }) { artist ->
            val keyboardController = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current

            // 🔥 THE FIX: Extract HD images using the identical Lore logic
            val normalizedKey = remember(artist.name) {
                ArtistUtils.getBaseArtist(artist.name).lowercase().trim()
            }
            val profile = artistDetails[normalizedKey]
            val artistCover = remember(profile?.imageUrl, artist.name, uiState.tracks) {
                profile?.imageUrl?.takeIf { it.isNotBlank() }
                    ?: uiState.tracks.firstOrNull { it.artist.equals(artist.name, ignoreCase = true) }?.artworkUri?.toString()
            }
            val context = LocalContext.current
            val imageRequest = remember(artistCover) {
                ImageRequest.Builder(context)
                    .data(artistCover)
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .bounceClick {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onNavigatetoArtist(artist.name)
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (artistCover != null) {
                        AsyncImage(model = imageRequest, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(WitcherIcons.Artist, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(artist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                    Text("${artist.trackCount} CHANTS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (matchedAlbums.isNotEmpty()) {
        item {
            Text(
                text = "ALBUMS",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
            )
        }
        items(matchedAlbums, key = { "album_${it.album}" }) { album ->
            val keyboardController = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .bounceClick {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onNavigateToAlbum(album.album)
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = album.artworkUri, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(album.album, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(album.artist.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (matchedTracks.isNotEmpty()) {
        item {
            Text(
                text = "CHANTS",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
            )
        }
        items(matchedTracks, key = { "track_${it.id}" }) { track ->
            val keyboardController = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current
            SongItem(
                track = track,
                isActive = uiState.currentTrack?.id == track.id,
                onClick = {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    onTrackSelected?.invoke()
                    viewModel.playTrack(track)
                },
                onLongClick = onTrackOptionsClick?.let { openOptions ->
                    {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        openOptions(track)
                    }
                },
                onOptionsClick = onTrackOptionsClick?.let { openOptions ->
                    {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        openOptions(track)
                    }
                }
            )
        }
    }
}
@SuppressLint("DefaultLocale")
private fun formatDuration(ms: Long): String {
    val minutes = TimeUnit.MILLISECONDS.toMinutes(ms)
    val seconds = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
    return String.format("%02d:%02d", minutes, seconds)
}
