package com.tigerplayer.ui.coverscreen

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.random.Random
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import com.tigerplayer.ui.theme.TigerDarkColorOverlay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tigerplayer.R
import com.tigerplayer.data.model.Artist
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.model.Playlist
import com.tigerplayer.engine.library.SmartPlaylist
import com.tigerplayer.ui.cloud.CloudViewModel
import com.tigerplayer.ui.cloud.SpotifyAlbumDetailScreen
import com.tigerplayer.ui.coverscreen.features.CoverScreenDiscoverView
import com.tigerplayer.ui.coverscreen.library.CoverScreenAlbumsView
import com.tigerplayer.ui.coverscreen.library.CoverScreenSmartPlaylistBuilderView
import com.tigerplayer.ui.coverscreen.library.CoverScreenSmartPlaylistDetailView
import com.tigerplayer.ui.dashboard.DashboardViewModel
import com.tigerplayer.ui.library.SmartPlaylistViewModel
import com.tigerplayer.ui.library.SmartRuleEditorState
import com.tigerplayer.ui.library.SongOptionsSheet
import com.tigerplayer.ui.library.toEditorState
import com.tigerplayer.ui.library.toSmartPredicate
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.settings.SettingsViewModel
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.aardBlue
import com.tigerplayer.ui.youtube.YouTubeSearchScreen
import com.tigerplayer.utils.ArtistUtils
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

enum class CoverScreenLibraryTab(val label: String) {
    HOME("Home"),
    HISTORY("Stats"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    SONGS("Songs"),
    PLAYLISTS("Playlists"),
    FOLDERS("Folders"),
    SPOTIFY_PLAYLISTS("Spotify Playlists"),
    DISCOVER("Discover")
}

@Composable
fun CoverScreenLibraryTabRow(
    selectedTab: CoverScreenLibraryTab,
    onTabSelected: (CoverScreenLibraryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    PrimaryScrollableTabRow(
        selectedTabIndex = CoverScreenLibraryTab.entries.indexOf(selectedTab),
        edgePadding = 8.dp,
        modifier = modifier.testTag(CoverScreenTestTags.LIBRARY_TABS)
    ) {
        CoverScreenLibraryTab.entries.forEach { tab ->
            val tabTitle = when (tab) {
                CoverScreenLibraryTab.HOME -> stringResource(R.string.coverscreen_tab_home)
                CoverScreenLibraryTab.HISTORY -> "Stats"
                CoverScreenLibraryTab.ARTISTS -> stringResource(R.string.coverscreen_tab_artists)
                CoverScreenLibraryTab.ALBUMS -> stringResource(R.string.coverscreen_tab_albums)
                CoverScreenLibraryTab.SONGS -> stringResource(R.string.coverscreen_tab_songs)
                CoverScreenLibraryTab.PLAYLISTS -> stringResource(R.string.coverscreen_tab_playlists)
                CoverScreenLibraryTab.FOLDERS -> "Folders"
                CoverScreenLibraryTab.SPOTIFY_PLAYLISTS -> stringResource(R.string.coverscreen_tab_spotify_playlists)
                CoverScreenLibraryTab.DISCOVER -> "Discover"
            }
            Tab(
                selected = tab == selectedTab,
                onClick = { onTabSelected(tab) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(CoverScreenTestTags.libraryTab(tab.name)),
                text = { Text(tabTitle) }
            )
        }
    }
}

@Composable
fun CoverScreenLibraryMenu(
    playerViewModel: PlayerViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    showSearchInitially: Boolean = false,
    initialAlbumToOpen: String? = null,
    initialAlbumArtistToOpen: String? = null,
    onAlbumToOpenConsumed: () -> Unit = {},
    libraryViewModel: CoverScreenLibraryViewModel = hiltViewModel(),
    cloudViewModel: CloudViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    dashboardViewModel: DashboardViewModel = hiltViewModel(),
    smartPlaylistViewModel: SmartPlaylistViewModel = hiltViewModel()
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val resources = context.resources
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val artists by libraryViewModel.artists.collectAsStateWithLifecycle()
    val playlists by playerViewModel.customPlaylists.collectAsStateWithLifecycle()
    val smartPlaylists by smartPlaylistViewModel.smartPlaylists.collectAsStateWithLifecycle()
    val spotifyPlaylists by cloudViewModel.userPlaylists.collectAsStateWithLifecycle()
    val spotifyAlbums by cloudViewModel.userAlbums.collectAsStateWithLifecycle()
    val spotifyAuthenticated by cloudViewModel.isSpotifyAuthenticated.collectAsStateWithLifecycle()
    val spotifyRemoteConnected by cloudViewModel.isSpotifyRemoteConnected.collectAsStateWithLifecycle()
    val spotifyReauthRequired by cloudViewModel.reauthRequired.collectAsStateWithLifecycle()
    val spotifyPlaybackStatus by cloudViewModel.spotifyPlaybackStatus.collectAsStateWithLifecycle()
    val selectedTab by libraryViewModel.selectedTab.collectAsStateWithLifecycle()
    val artistGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val albumGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var savedAlbumCarouselPage by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var savedAlbumCarouselAnchorId by rememberSaveable { mutableStateOf<String?>(null) }
    var savedPlaylistCarouselPage by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var savedPlaylistCarouselAnchorId by rememberSaveable { mutableStateOf<String?>(null) }
    val songListState = androidx.compose.foundation.lazy.rememberLazyListState()
    var showSettings by remember { mutableStateOf(false) }
    var showYouTubeSearch by remember { mutableStateOf(false) }
    var selectedSpotifyAlbum by remember { mutableStateOf<com.tigerplayer.data.remote.model.SpotifyAlbum?>(null) }
    var selectedAlbum by remember { mutableStateOf<CoverScreenAlbum?>(null) }
    var selectedPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var selectedSmartPlaylistId by remember { mutableStateOf<Long?>(null) }
    var showSmartBuilder by remember { mutableStateOf(false) }
    var editingSmartPlaylist by remember { mutableStateOf<SmartPlaylist?>(null) }
    var selectedArtist by remember { mutableStateOf<Artist?>(null) }
    var selectedPlaylistTracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var selectedSmartTracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var playlistToEdit by remember { mutableStateOf<Playlist?>(null) }
    var importStatusMessage by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val importM3uLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val result = playerViewModel.importM3uPlaylist(uri)
                result.onSuccess { importResult ->
                    importStatusMessage = resources.getString(
                        R.string.coverscreen_import_playlist_success,
                        importResult.playlistName,
                        importResult.importedCount
                    )
                }.onFailure { err ->
                    importStatusMessage = resources.getString(
                        R.string.coverscreen_import_playlist_failure,
                        err.message ?: "Unknown error"
                    )
                }
            }
        }
    }
    val playlistImagePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        val target = playlistToEdit
        if (uri != null && target != null) {
            playerViewModel.updatePlaylistImage(context, target.id, uri)
            if (selectedPlaylist?.id == target.id) {
                selectedPlaylist = selectedPlaylist?.copy(artworkUri = uri.toString())
            }
        }
        playlistToEdit = null
    }
    var searchActive by rememberSaveable { mutableStateOf(showSearchInitially) }
    var searchTrackForOptions by remember { mutableStateOf<AudioTrack?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var debouncedSearchQuery by remember { mutableStateOf("") }
    var voiceSearchError by remember { mutableStateOf<String?>(null) }
    val voiceSearchNoSpeechError = stringResource(R.string.coverscreen_voice_search_no_speech)
    val searchPrompt = stringResource(R.string.coverscreen_search_prompt)
    val voiceSearchUnavailableError = stringResource(R.string.coverscreen_voice_search_unavailable)
    val voiceSearchAvailable = remember(context) {
        SpeechRecognizer.isRecognitionAvailable(context)
    }
    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val recognizedText = result.data
                ?.getStringArrayListExtra(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (!recognizedText.isNullOrBlank()) {
                searchQuery = recognizedText
                voiceSearchError = null
            } else {
                voiceSearchError = voiceSearchNoSpeechError
            }
        }
    }

    @OptIn(FlowPreview::class)
    LaunchedEffect(searchActive) {
        if (!searchActive) {
            searchQuery = ""
            debouncedSearchQuery = ""
            libraryViewModel.setSearchQuery("")
            return@LaunchedEffect
        }
        snapshotFlow { searchQuery }
            .debounce(300)
            .distinctUntilChanged()
            .collect { query ->
                debouncedSearchQuery = query.trim()
                libraryViewModel.setSearchQuery(query)
            }
    }

    LaunchedEffect(showSearchInitially) {
        if (showSearchInitially) searchActive = true
    }

    val localAlbums = remember(playerState.allTracks) {
        buildCoverScreenAlbums(playerState.allTracks)
    }
    val filteredLocalAlbums = remember(localAlbums, debouncedSearchQuery, playerState.allTracks) {
        filterCoverScreenAlbums(localAlbums, playerState.allTracks, debouncedSearchQuery)
    }
    val filteredPlaylists = remember(playlists, debouncedSearchQuery) {
        if (debouncedSearchQuery.isBlank()) playlists else playlists.filter {
            it.name.contains(debouncedSearchQuery, ignoreCase = true)
        }
    }
    val filteredSmartPlaylists = remember(smartPlaylists, debouncedSearchQuery) {
        if (debouncedSearchQuery.isBlank()) smartPlaylists else smartPlaylists.filter {
            it.name.contains(debouncedSearchQuery, ignoreCase = true)
        }
    }
    val selectedSmartPlaylist = remember(smartPlaylists, selectedSmartPlaylistId) {
        smartPlaylists.find { it.id == selectedSmartPlaylistId }
    }
    val filteredSpotifyPlaylists = remember(spotifyPlaylists, debouncedSearchQuery) {
        if (debouncedSearchQuery.isBlank()) spotifyPlaylists else spotifyPlaylists.filter {
            it.name.contains(debouncedSearchQuery, ignoreCase = true)
        }
    }
    val filteredSpotifyAlbums = remember(spotifyAlbums, debouncedSearchQuery) {
        if (debouncedSearchQuery.isBlank()) spotifyAlbums else spotifyAlbums.filter { album ->
            album.name.contains(debouncedSearchQuery, ignoreCase = true) ||
                album.artists.any { it.name.contains(debouncedSearchQuery, ignoreCase = true) }
        }
    }
    val filteredSongs = remember(playerState.allTracks, debouncedSearchQuery) {
        filterAndSortTracks(playerState.allTracks, debouncedSearchQuery)
    }

    BackHandler(enabled = true) {
        when {
            showSettings -> showSettings = false
            showYouTubeSearch -> showYouTubeSearch = false
            selectedSpotifyAlbum != null -> selectedSpotifyAlbum = null
            showSmartBuilder -> {
                showSmartBuilder = false
                editingSmartPlaylist = null
            }
            selectedSmartPlaylist != null -> selectedSmartPlaylistId = null
            selectedAlbum != null -> selectedAlbum = null
            selectedPlaylist != null -> selectedPlaylist = null
            selectedArtist != null -> selectedArtist = null
            searchActive -> {
                keyboardController?.hide()
                focusManager.clearFocus()
                searchActive = false
                voiceSearchError = null
            }
            else -> onDismiss()
        }
    }

    LaunchedEffect(selectedPlaylist?.id) {
        val playlistId = selectedPlaylist?.id ?: return@LaunchedEffect
        playerViewModel.getPlaylistTracks(playlistId).collect { selectedPlaylistTracks = it }
    }

    LaunchedEffect(selectedSmartPlaylist) {
        val sp = selectedSmartPlaylist
        if (sp == null) {
            selectedSmartTracks = emptyList()
        } else {
            smartPlaylistViewModel.observeTracks(sp).collect { selectedSmartTracks = it }
        }
    }

    LaunchedEffect(spotifyAuthenticated) {
        if (spotifyAuthenticated) cloudViewModel.loadArchives()
    }

    LaunchedEffect(selectedTab, spotifyAuthenticated) {
        if (selectedTab == CoverScreenLibraryTab.SPOTIFY_PLAYLISTS && spotifyAuthenticated) {
            cloudViewModel.loadPlaylists()
        }
    }

    val libraryDesc = stringResource(R.string.coverscreen_description_library)
    TigerDarkColorOverlay {
    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(CoverScreenTestTags.LIBRARY_MENU)
            .semantics { contentDescription = libraryDesc },
        color = Color.Black
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            val goToAlbum: (String, String?) -> Unit = { albumName, artistName ->
                keyboardController?.hide()
                focusManager.clearFocus()
                selectedAlbum = resolveCoverScreenAlbumTarget(albumName, artistName, localAlbums)
            }

            LaunchedEffect(initialAlbumToOpen, initialAlbumArtistToOpen, localAlbums) {
                if (!initialAlbumToOpen.isNullOrBlank()) {
                    goToAlbum(initialAlbumToOpen, initialAlbumArtistToOpen)
                    onAlbumToOpenConsumed()
                }
            }

            if (showSettings) {
                CoverScreenSettingsView(
                    viewModel = settingsViewModel,
                    onClose = { showSettings = false }
                )
            } else if (showYouTubeSearch) {
                YouTubeSearchScreen(
                    isEmbedded = true,
                    onBackClick = { showYouTubeSearch = false }
                )
            } else if (selectedSpotifyAlbum != null) {
                val spAlbum = selectedSpotifyAlbum!!
                SpotifyAlbumDetailScreen(
                    albumId = spAlbum.id,
                    albumName = spAlbum.name,
                    albumImageUrl = spAlbum.images?.firstOrNull()?.url,
                    viewModel = cloudViewModel,
                    onBackClick = { selectedSpotifyAlbum = null }
                )
            } else if (showSmartBuilder) {
                val editing = editingSmartPlaylist
                CoverScreenSmartPlaylistBuilderView(
                    initialState = editing?.toEditorState() ?: SmartRuleEditorState(),
                    presets = smartPlaylistViewModel.starterPresets,
                    isEditing = editing != null,
                    onBack = {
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
            } else if (selectedSmartPlaylist != null) {
                CoverScreenSmartPlaylistDetailView(
                    smartPlaylist = selectedSmartPlaylist,
                    tracks = selectedSmartTracks,
                    onBack = { selectedSmartPlaylistId = null },
                    onPlayAll = smartPlaylistViewModel::playAll,
                    onShufflePlay = smartPlaylistViewModel::shufflePlay,
                    onQueueAll = smartPlaylistViewModel::queueAll,
                    onPlayTrack = { track -> smartPlaylistViewModel.playTrack(track, selectedSmartTracks) },
                    onQueueTrack = smartPlaylistViewModel::addToQueue,
                    onEditRules = {
                        editingSmartPlaylist = selectedSmartPlaylist
                        showSmartBuilder = true
                    },
                    onDelete = {
                        smartPlaylistViewModel.deleteSmartPlaylist(selectedSmartPlaylist.id)
                        selectedSmartPlaylistId = null
                    }
                )
            } else if (selectedPlaylist != null) {
                val playlist = selectedPlaylist!!
                val isLiked = playlist.id == com.tigerplayer.data.local.entity.PlaylistEntity.LIKED_SONGS_PLAYLIST_ID ||
                        playlist.name.equals(com.tigerplayer.data.local.entity.PlaylistEntity.LIKED_SONGS_PLAYLIST_NAME, ignoreCase = true)
                CoverScreenPlaylistDetailView(
                    playlist = playlist,
                    tracks = selectedPlaylistTracks,
                    playlists = playlists,
                    isLikedPlaylist = isLiked,
                    currentTrackId = playerState.currentTrack?.id,
                    isPlaying = playerState.isPlaying,
                    onBack = { selectedPlaylist = null },
                    onPlayTrack = playerViewModel::playTrack,
                    onPlayNext = playerViewModel::addNextToQueue,
                    onAddToQueue = playerViewModel::addToQueue,
                    onAddToPlaylist = { playlistId, track -> playerViewModel.addTrackToPlaylist(playlistId, track) },
                    onToggleLike = playerViewModel::toggleTrackLikeStatus,
                    onGoToAlbum = goToAlbum,
                    onPlayAll = playerViewModel::playAll,
                    onShufflePlay = { tracksToPlay ->
                        shufflePlayCollection(tracksToPlay, playerViewModel::playAll)
                    },
                    onRenamePlaylist = { newName ->
                        playerViewModel.renamePlaylist(playlist.id, newName)
                        selectedPlaylist = playlist.copy(name = newName)
                    },
                    onDeletePlaylist = {
                        playerViewModel.deletePlaylist(playlist.id)
                        selectedPlaylist = null
                    },
                    onSaveOrder = { reorderedTracks ->
                        playerViewModel.savePlaylistOrder(playlist.id, reorderedTracks)
                        selectedPlaylistTracks = reorderedTracks
                    },
                    onRemoveTrack = { track ->
                        playerViewModel.removeTrackFromPlaylist(playlist.id, track)
                        selectedPlaylistTracks = selectedPlaylistTracks.filter { it.id != track.id }
                    },
                    onChangeCoverPhoto = {
                        playlistToEdit = playlist
                        playlistImagePickerLauncher.launch("image/*")
                    }
                )
            } else if (selectedAlbum != null) {
                val album = selectedAlbum!!
                val albumTracks = remember(album, playerState.allTracks) {
                    getCoverScreenAlbumTracks(album, playerState.allTracks)
                }
                val displayAlbum = remember(album, albumTracks.size) {
                    album.copy(trackCount = albumTracks.size)
                }
                CoverScreenAlbumsView(
                    album = displayAlbum,
                    artistName = album.artistName.takeUnless { it.isBlank() }
                        ?: albumTracks.firstOrNull()?.artist.orEmpty(),
                    tracks = albumTracks,
                    playlists = playlists,
                    onBack = {
                        selectedAlbum = null
                    },
                    onPlayTrack = playerViewModel::playTrack,
                    onPlayNext = playerViewModel::addNextToQueue,
                    onAddToQueue = playerViewModel::addToQueue,
                    onAddToPlaylist = { playlistId, track -> playerViewModel.addTrackToPlaylist(playlistId, track) },
                    onToggleLike = playerViewModel::toggleTrackLikeStatus,
                    onRemoveFromQueue = { track ->
                        val index = playerState.queue.indexOfFirst { it.id == track.id }
                        if (index >= 0) playerViewModel.removeFromQueue(index)
                    },
                    onPlayAll = playerViewModel::playAll,
                    currentTrackId = playerState.currentTrack?.id,
                    isPlaying = playerState.isPlaying,
                    onPlayTrackAtIndex = playerViewModel::playTrackFromAlbum,
                    onPlayNextAlbum = { tracksToQueue ->
                        val queueable = tracksToQueue.filterNot { it.id.startsWith("spotify:") }
                        if (queueable.isNotEmpty()) {
                            playerViewModel.playNextBatch(queueable)
                            android.widget.Toast.makeText(context, "Playing ${queueable.size} tracks next", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            android.widget.Toast.makeText(context, "Spotify albums cannot be queued", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    onAddAlbumToQueue = { tracksToQueue ->
                        val queueable = tracksToQueue.filterNot { it.id.startsWith("spotify:") }
                        if (queueable.isNotEmpty()) {
                            playerViewModel.addBatchToQueue(queueable)
                            android.widget.Toast.makeText(context, "Queued ${queueable.size} tracks", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            android.widget.Toast.makeText(context, "Spotify albums cannot be queued", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    onShuffleToQueue = { tracksToQueue ->
                        val queueable = tracksToQueue.filterNot { it.id.startsWith("spotify:") }
                        if (queueable.isNotEmpty()) {
                            playerViewModel.addBatchToQueue(queueable.shuffled())
                            android.widget.Toast.makeText(context, "Queued ${queueable.size} shuffled tracks", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            android.widget.Toast.makeText(context, "Spotify albums cannot be queued", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    onShufflePlay = { tracksToPlay ->
                        shufflePlayCollection(tracksToPlay, playerViewModel::playAll)
                    }
                )
            } else {
                if (searchActive) {
                    CoverScreenSearchBar(
                        query = searchQuery,
                        onQueryChange = {
                            searchQuery = it
                            voiceSearchError = null
                        },
                        onVoiceSearch = {
                            voiceSearchError = null
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                )
                                putExtra(RecognizerIntent.EXTRA_PROMPT, searchPrompt)
                            }
                            try {
                                speechLauncher.launch(intent)
                            } catch (error: ActivityNotFoundException) {
                                voiceSearchError = voiceSearchUnavailableError
                            }
                        },
                        onClose = {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            searchActive = false
                            voiceSearchError = null
                        },
                        voiceSearchAvailable = voiceSearchAvailable,
                        voiceSearchError = voiceSearchError,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 12.dp, top = 4.dp)
                            .pointerInput(Unit) {
                                var totalDrag = 0f
                                val swipeThreshold = with(density) { 80.dp.toPx() }
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { _, amount -> totalDrag += amount },
                                    onDragEnd = {
                                        if (totalDrag > swipeThreshold) onDismiss()
                                        totalDrag = 0f
                                    },
                                    onDragCancel = { totalDrag = 0f }
                                )
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val backToPlaybackLabel = stringResource(R.string.coverscreen_action_back_to_playback)
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .minimumInteractiveComponentSize()
                                .semantics {
                                    role = Role.Button
                                    onClick(label = backToPlaybackLabel) {
                                        onDismiss()
                                        true
                                    }
                                }
                                .testTag(CoverScreenTestTags.LIBRARY_BACK)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = backToPlaybackLabel
                            )
                        }
                        Text(
                            text = stringResource(R.string.coverscreen_title_library),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        val searchLibraryLabel = stringResource(R.string.coverscreen_action_search_library)
                        IconButton(
                            onClick = { searchActive = true },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .minimumInteractiveComponentSize()
                                .semantics {
                                    role = Role.Button
                                    onClick(label = searchLibraryLabel) {
                                        searchActive = true
                                        true
                                    }
                                }
                                .testTag(CoverScreenTestTags.SEARCH_OPEN)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = searchLibraryLabel
                            )
                        }
                        val settingsLabel = "Settings"
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                showSettings = true
                            },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .minimumInteractiveComponentSize()
                                .semantics {
                                    role = Role.Button
                                    onClick(label = settingsLabel) {
                                        showSettings = true
                                        true
                                    }
                                    contentDescription = settingsLabel
                                }
                                .testTag(CoverScreenTestTags.SETTINGS_OPEN)
                        ) {
                            Icon(
                                imageVector = WitcherIcons.Settings,
                                contentDescription = settingsLabel,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (searchActive && debouncedSearchQuery.isNotBlank()) {
                    CoverScreenSearchResults(
                        query = debouncedSearchQuery,
                        artists = artists,
                        albums = filteredLocalAlbums,
                        tracks = playerState.allTracks,
                        onArtistSelected = { artist ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            playerState.allTracks.firstOrNull { track ->
                                ArtistUtils.getBaseArtist(track.artist)
                                    .equals(artist.name, ignoreCase = true)
                            }?.let { track ->
                                playerViewModel.playTrack(track)
                                onDismiss()
                            }
                        },
                        onAlbumSelected = { album ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            selectedAlbum = album
                        },
                        onPlayTrack = { track ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            playerViewModel.playTrack(track)
                            onDismiss()
                        },
                        onQueueTrack = { track ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            playerViewModel.addToQueue(track)
                        },
                        onTrackOptionsClick = { track ->
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            searchTrackForOptions = track
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f)
                    )
                } else {
                    CoverScreenLibraryTabRow(
                        selectedTab = selectedTab,
                        onTabSelected = { tab ->
                            selectedArtist = null
                            selectedAlbum = null
                            selectedPlaylist = null
                            libraryViewModel.selectTab(tab)
                        }
                    )

                    AnimatedContent(
                        targetState = selectedTab,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(CoverScreenTestTags.LIBRARY_CONTENT),
                        transitionSpec = {
                            fadeIn(
                                animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
                            ) + scaleIn(
                                initialScale = 0.98f,
                                animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
                            ) togetherWith fadeOut(
                                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                            )
                        },
                        label = "Cover screen library tab"
                    ) { tab ->
                        when (tab) {
                            CoverScreenLibraryTab.HOME -> CoverScreenHomeView(
                                playerViewModel = playerViewModel,
                                dashboardViewModel = dashboardViewModel,
                                modifier = Modifier.fillMaxSize()
                            )
                            CoverScreenLibraryTab.HISTORY -> CoverScreenStatsView(
                                viewModel = playerViewModel,
                                onPlayTrack = { track ->
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    playerViewModel.playTrack(track)
                                },
                                onArtistSelected = { artistName ->
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    playerViewModel.onSearchQueryChanged(artistName)
                                    selectedArtist = null
                                    selectedAlbum = null
                                    selectedPlaylist = null
                                    libraryViewModel.selectTab(CoverScreenLibraryTab.ARTISTS)
                                }
                            )
                            CoverScreenLibraryTab.ARTISTS -> {
                                if (selectedArtist == null) {
                                    CoverScreenArtistsGrid(
                                        artists = artists,
                                        albums = filteredLocalAlbums,
                                        tracks = playerState.allTracks,
                                        playlists = playlists,
                                        state = artistGridState,
                                        onArtistSelected = { artist ->
                                            selectedArtist = artist
                                        },
                                        onAlbumSelected = { album ->
                                            selectedAlbum = album
                                        },
                                        onPlayTrack = { track ->
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            playerViewModel.playTrack(track)
                                        },
                                        onPlayNext = playerViewModel::addNextToQueue,
                                        onAddToQueue = playerViewModel::addToQueue,
                                        onAddToPlaylist = { playlistId, track -> playerViewModel.addTrackToPlaylist(playlistId, track) },
                                        onGoToAlbum = goToAlbum
                                    )
                                } else {
                                    CoverScreenArtistDetail(
                                        artist = selectedArtist!!,
                                        albums = filteredLocalAlbums,
                                        tracks = playerState.allTracks,
                                        playlists = playlists,
                                        onBack = { selectedArtist = null },
                                        onAlbumSelected = { album ->
                                            selectedAlbum = album
                                        },
                                        onPlayTrack = { track ->
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            playerViewModel.playTrack(track)
                                        },
                                        onPlayNext = playerViewModel::addNextToQueue,
                                        onAddToQueue = playerViewModel::addToQueue,
                                        onAddToPlaylist = { playlistId, track -> playerViewModel.addTrackToPlaylist(playlistId, track) },
                                        onToggleLike = playerViewModel::toggleTrackLikeStatus,
                                        onGoToAlbum = goToAlbum,
                                        onPlayAll = { tracksToPlay ->
                                            if (tracksToPlay.isNotEmpty()) {
                                                playerViewModel.playAll(tracksToPlay)
                                            }
                                        },
                                        onShufflePlay = { tracksToPlay ->
                                            shufflePlayCollection(tracksToPlay, playerViewModel::playAll)
                                        }
                                    )
                                }
                            }

                            CoverScreenLibraryTab.ALBUMS -> {
                                val resolveSelectedAlbumTracks: (List<CoverScreenAlbum>) -> List<AudioTrack> = { selected ->
                                    val byKey = playerState.allTracks.groupBy {
                                        coverScreenAlbumKey(it.album, it.artist, it.albumArtist)
                                    }
                                    com.tigerplayer.engine.playback.PlaybackQueuePolicy.resolveOrderedAlbumTracks(
                                        selectedKeys = selected.map { coverScreenAlbumKey(it.name, it.artistName) },
                                        tracksByAlbumKey = byKey
                                    )
                                }
                                AlbumPicker(
                                    albums = filteredLocalAlbums,
                                    state = albumGridState,
                                    useCarousel = playerState.coverScreenAlbumCarousel,
                                    isSearchFiltered = searchQuery.isNotBlank() || debouncedSearchQuery.isNotBlank(),
                                    initialCarouselPage = savedAlbumCarouselPage,
                                    initialCarouselAnchorId = savedAlbumCarouselAnchorId,
                                    onCarouselPositionChanged = { index, anchorId ->
                                        savedAlbumCarouselPage = index
                                        savedAlbumCarouselAnchorId = anchorId
                                    },
                                    onAlbumSelected = { selectedAlbum = it },
                                    onPlayAlbums = { selected ->
                                        val ordered = resolveSelectedAlbumTracks(selected)
                                        if (ordered.isNotEmpty()) {
                                            playerViewModel.playAll(ordered)
                                        } else {
                                            android.widget.Toast.makeText(context, "Spotify albums cannot be queued", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onPlayAlbumsNext = { selected ->
                                        val ordered = resolveSelectedAlbumTracks(selected)
                                        if (ordered.isNotEmpty()) {
                                            playerViewModel.playNextBatch(ordered)
                                            android.widget.Toast.makeText(context, "Playing ${ordered.size} tracks next", android.widget.Toast.LENGTH_SHORT).show()
                                        } else {
                                            android.widget.Toast.makeText(context, "Spotify albums cannot be queued", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onQueueAlbums = { selected ->
                                        val ordered = resolveSelectedAlbumTracks(selected)
                                        if (ordered.isNotEmpty()) {
                                            playerViewModel.addBatchToQueue(ordered)
                                            android.widget.Toast.makeText(context, "Queued ${ordered.size} tracks", android.widget.Toast.LENGTH_SHORT).show()
                                        } else {
                                            android.widget.Toast.makeText(context, "Spotify albums cannot be queued", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }

                            CoverScreenLibraryTab.SONGS -> SongPicker(
                                tracks = filteredSongs,
                                playlists = playlists,
                                currentTrackId = playerState.currentTrack?.id,
                                isPlaying = playerState.isPlaying,
                                state = songListState,
                                onPlayTrack = { track ->
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    playerViewModel.playTrack(track)
                                },
                                onPlayNext = playerViewModel::addNextToQueue,
                                onAddToQueue = { track ->
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    playerViewModel.addToQueue(track)
                                },
                                onAddToPlaylist = { playlistId, track ->
                                    playerViewModel.addTrackToPlaylist(playlistId, track)
                                },
                                onToggleLike = playerViewModel::toggleTrackLikeStatus,
                                onGoToAlbum = goToAlbum
                            )

                            CoverScreenLibraryTab.PLAYLISTS -> LocalPlaylistPicker(
                                playlists = filteredPlaylists,
                                onPlaylistSelected = { selectedPlaylist = it },
                                onEditPhoto = { playlist ->
                                    playlistToEdit = playlist
                                    playlistImagePickerLauncher.launch("image/*")
                                },
                                onImportPlaylist = {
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
                                },
                                onCreatePlaylist = { name ->
                                    playerViewModel.createPlaylist(name)
                                },
                                smartPlaylists = filteredSmartPlaylists,
                                onSmartPlaylistSelected = { selectedSmartPlaylistId = it.id },
                                onCreateSmartPlaylist = {
                                    editingSmartPlaylist = null
                                    showSmartBuilder = true
                                },
                                isSearchFiltered = searchQuery.isNotBlank() || debouncedSearchQuery.isNotBlank(),
                                initialCarouselPage = savedPlaylistCarouselPage,
                                initialCarouselAnchorId = savedPlaylistCarouselAnchorId,
                                onCarouselPositionChanged = { index, anchorId ->
                                    savedPlaylistCarouselPage = index
                                    savedPlaylistCarouselAnchorId = anchorId
                                }
                            )

                            CoverScreenLibraryTab.FOLDERS -> CoverScreenFoldersBrowser(
                                tracks = playerState.allTracks,
                                currentTrackId = playerState.currentTrack?.id,
                                isPlaying = playerState.isPlaying,
                                playlists = playlists,
                                playerViewModel = playerViewModel,
                                onPlayTrack = { track ->
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    playerViewModel.playTrack(track)
                                },
                                onPlayNext = playerViewModel::addNextToQueue,
                                onAddToQueue = { track ->
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    playerViewModel.addToQueue(track)
                                },
                                onAddToPlaylist = { playlistId, track ->
                                    playerViewModel.addTrackToPlaylist(playlistId, track)
                                },
                                onToggleLike = playerViewModel::toggleTrackLikeStatus,
                                onGoToAlbum = goToAlbum
                            )

                            CoverScreenLibraryTab.SPOTIFY_PLAYLISTS -> SpotifyPlaylistPicker(
                                authenticated = spotifyAuthenticated,
                                playlists = filteredSpotifyPlaylists,
                                onPlaylistSelected = { playlist ->
                                    cloudViewModel.playSpotifyCollection(playlist.uri, playlist.name)
                                    onDismiss()
                                },
                                savedAlbums = filteredSpotifyAlbums,
                                onAlbumSelected = { album ->
                                    selectedSpotifyAlbum = album
                                },
                                reauthRequired = spotifyReauthRequired,
                                isRemoteConnected = spotifyRemoteConnected,
                                spotifyPlaybackStatus = spotifyPlaybackStatus,
                                onRetrySpotifyPlayback = cloudViewModel::retrySpotifyPlayback,
                                onDismissSpotifyError = cloudViewModel::dismissSpotifyError,
                                onReconnectSpotify = { settingsViewModel.loginSpotify(context) },
                                onOpenYouTube = { showYouTubeSearch = true }
                            )

                            CoverScreenLibraryTab.DISCOVER -> CoverScreenDiscoverView()
                        }
                    }
                }
            }

            // Import status notification overlay
            importStatusMessage?.let { msg ->
                LaunchedEffect(msg) {
                    kotlinx.coroutines.delay(3500.milliseconds)
                    importStatusMessage = null
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp, start = 16.dp, end = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1E232E))
                            .border(1.dp, MaterialTheme.aardBlue, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag(CoverScreenTestTags.IMPORT_STATUS_OVERLAY)
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            searchTrackForOptions?.let { selectedTrack ->
                SongOptionsSheet(
                    track = selectedTrack,
                    playlists = playlists,
                    onDismiss = { searchTrackForOptions = null },
                    onPlayNext = {
                        playerViewModel.addNextToQueue(selectedTrack)
                        searchTrackForOptions = null
                    },
                    onAddToQueue = {
                        playerViewModel.addToQueue(selectedTrack)
                        searchTrackForOptions = null
                    },
                    onAddToPlaylist = { playlistId ->
                        playerViewModel.addTrackToPlaylist(playlistId, selectedTrack)
                        searchTrackForOptions = null
                    },
                    onToggleLike = {
                        playerViewModel.toggleTrackLikeStatus(selectedTrack)
                    },
                    onGoToAlbum = { albumName ->
                        searchTrackForOptions = null
                        searchActive = false
                        goToAlbum(albumName, selectedTrack.artist)
                    },
                    onQueueAdded = {
                        android.widget.Toast.makeText(
                            context,
                            "${it.title} added to queue",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    onPlaylistAdded = { song, playlist ->
                        android.widget.Toast.makeText(
                            context,
                            "${song.title} added to ${playlist.name}",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }
        }
    }
    }
}

internal fun shufflePlayCollection(
    tracks: List<AudioTrack>,
    onPlayAll: (List<AudioTrack>) -> Unit,
    random: Random = Random.Default
) {
    if (tracks.isEmpty()) return
    onPlayAll(tracks.shuffled(random))
}

@Composable
private fun CoverScreenFoldersBrowser(
    tracks: List<AudioTrack>,
    currentTrackId: String?,
    isPlaying: Boolean,
    playlists: List<Playlist>,
    playerViewModel: PlayerViewModel,
    onPlayTrack: (AudioTrack) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onAddToPlaylist: (Long, AudioTrack) -> Unit,
    onToggleLike: (AudioTrack) -> Unit,
    onGoToAlbum: (String, String?) -> Unit
) {
    val localTracks = remember(tracks) { tracks.filter { !it.path.isNullOrBlank() } }
    val folderIndex = remember(localTracks) { playerViewModel.buildFolderIndex(localTracks) }
    var currentPath by rememberSaveable { mutableStateOf("") }
    val currentContents = folderIndex[currentPath] ?: folderIndex[""]

    BackHandler(enabled = currentPath.isNotEmpty()) {
        currentPath = currentPath.substringBeforeLast('/', missingDelimiterValue = "")
    }

    if (localTracks.isEmpty() || currentContents == null) {
        EmptyLibraryMessage("No local folders found")
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag(CoverScreenTestTags.FOLDERS_BROWSER)
    ) {
        if (currentPath.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable {
                        currentPath = currentPath.substringBeforeLast('/', missingDelimiterValue = "")
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag(CoverScreenTestTags.FOLDERS_BACK_BUTTON),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Up a folder",
                    tint = MaterialTheme.aardBlue
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = currentContents.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(currentContents.subfolders, key = { "cover_folder_$it" }) { folderPath ->
                val folderName = folderIndex[folderPath]?.name ?: folderPath.substringAfterLast('/')
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { currentPath = folderPath }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.aardBlue
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            items(currentContents.tracks, key = { "cover_folder_track_${it.id}" }) { track ->
                val isActive = currentTrackId == track.id
                LibraryTile(
                    title = track.title,
                    subtitle = if (isActive && isPlaying) "Playing • ${track.artist}" else track.artist,
                    description = "Play ${track.title}",
                    imageUrl = track.artworkUri?.toString(),
                    icon = Icons.Rounded.Folder,
                    modifier = Modifier.testTag(CoverScreenTestTags.songTrack(track.id)),
                    onClick = { onPlayTrack(track) }
                )
            }
        }
    }
}
