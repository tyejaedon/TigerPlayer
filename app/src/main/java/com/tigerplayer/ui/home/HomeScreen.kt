package com.tigerplayer.ui.home

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresExtension
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.tigerplayer.R
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.ui.components.DiscoverCarousel
import com.tigerplayer.ui.components.RecentlyPlayedRow
import com.tigerplayer.ui.constellation.ConstellationScreen
import com.tigerplayer.ui.constellation.ConstellationViewModel
import com.tigerplayer.ui.devices.AudioDevicesHubSheet
import com.tigerplayer.ui.dashboard.CurationFeedMeta
import com.tigerplayer.ui.dashboard.DashboardViewModel
import com.tigerplayer.ui.extras.NowBriefWidgetWrapper
import com.tigerplayer.ui.library.*
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.KeyboardTestTags
import com.tigerplayer.ui.prism.PrismTestTags
import com.tigerplayer.ui.prism.PrismViewModel
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.TigerPlayerTheme
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.aardBlue
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import kotlin.math.absoluteValue

// --- VANGUARD THEME CONSTANTS ---
private val AardBlue = Color(0xFF4FC3F7)
private val IgniRed = Color(0xFFFF5252)
private val SpotifyGreen = Color(0xFF1DB954)
private val NeuralPurple = Color(0xFFB388FF)
private val SonicCyan = Color(0xFF00E5FF)
private const val DAYLIST_STALE_AFTER_MS = 6L * 60L * 60L * 1_000L
private const val DISCOVERY_STALE_AFTER_MS = 9L * 24L * 60L * 60L * 1_000L

@androidx.annotation.OptIn(UnstableApi::class)
@RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = 15)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    viewModel: PlayerViewModel,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigatetoArtist: (String) -> Unit,
    onNavigateToDaylist: () -> Unit,
    onNavigateToDiscoverWeekly: () -> Unit,
    homeViewModel: HomeViewModel,
    dashboardViewModel: DashboardViewModel,
    prismViewModel: PrismViewModel,
    onNavigateToSonicPrism: () -> Unit,
    onNavigateToEqualizer: (() -> Unit)? = null,
    onBottomNavigationVisibilityChanged: (Boolean) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val homeState by viewModel.homeUiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val artistDetails by viewModel.artistDetails.collectAsStateWithLifecycle()

    var isStatsExpanded by remember { mutableStateOf(false) }
    var isSearchActive by remember { mutableStateOf(false) }
    val playlists by viewModel.customPlaylists.collectAsStateWithLifecycle(initialValue = emptyList())

    var showConstellation by remember { mutableStateOf(false) }
    var showSonicFootprint by remember { mutableStateOf(false) }
    var showAudioDevicesHub by remember { mutableStateOf(false) }
    var showStudioEqualizer by remember { mutableStateOf(false) }
    var showSpatialNexus by remember { mutableStateOf(false) }
    var showAcousticSpace by remember { mutableStateOf(false) }
    var searchTrackForOptions by remember { mutableStateOf<AudioTrack?>(null) }
    val sonicFootprintOpenRequest by viewModel.sonicFootprintOpenRequest.collectAsStateWithLifecycle()

    LaunchedEffect(sonicFootprintOpenRequest) {
        if (sonicFootprintOpenRequest) {
            showSonicFootprint = true
            viewModel.consumeSonicFootprintOpenRequest()
        }
    }

    LaunchedEffect(showConstellation, showSonicFootprint, showStudioEqualizer, showSpatialNexus, showAcousticSpace) {
        onBottomNavigationVisibilityChanged(showConstellation || showSonicFootprint || showStudioEqualizer || showSpatialNexus || showAcousticSpace)
    }

    DisposableEffect(Unit) {
        onDispose {
            onBottomNavigationVisibilityChanged(false)
        }
    }

    val listState = rememberLazyListState()
    val hapticFeedback = LocalHapticFeedback.current
    val weatherUiState by homeViewModel.weatherUiState.collectAsStateWithLifecycle()
    val daylistTracks by dashboardViewModel.daylistTracks.collectAsStateWithLifecycle()
    val discoveryWeeklyTracks by dashboardViewModel.discoveryWeeklyTracks.collectAsStateWithLifecycle()
    val daylistMeta by dashboardViewModel.daylistMeta.collectAsStateWithLifecycle()
    val discoveryMeta by dashboardViewModel.discoveryMeta.collectAsStateWithLifecycle()

    val firstVisibleItem by remember { derivedStateOf { listState.firstVisibleItemIndex } }

    LaunchedEffect(firstVisibleItem) {
        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    BackHandler(enabled = isStatsExpanded || isSearchActive || showConstellation || showSonicFootprint || showAudioDevicesHub || showStudioEqualizer || showSpatialNexus || showAcousticSpace) {
        if (showStudioEqualizer) showStudioEqualizer = false
        else if (showSpatialNexus) showSpatialNexus = false
        else if (showAcousticSpace) showAcousticSpace = false
        else if (showAudioDevicesHub) showAudioDevicesHub = false
        else if (showSonicFootprint) showSonicFootprint = false
        else if (showConstellation) showConstellation = false
        else if (isStatsExpanded) isStatsExpanded = false
        else if (isSearchActive) {
            isSearchActive = false
            viewModel.clearSearch()
        }
    }

    val rawSearchQuery by viewModel.rawSearchQuery.collectAsStateWithLifecycle()
    val debouncedQuery = uiState.searchQuery

    val matchedArtists = remember(debouncedQuery, uiState.artists) {
        if (debouncedQuery.isBlank()) emptyList()
        else uiState.artists.filter { it.name.contains(debouncedQuery, ignoreCase = true) }
    }
    val matchedAlbums = remember(debouncedQuery, uiState.tracks) {
        if (debouncedQuery.isBlank()) emptyList()
        else uiState.tracks.filter { it.album.contains(debouncedQuery, ignoreCase = true) }.distinctBy { it.album.lowercase().trim() }
    }
    val matchedTracks = remember(debouncedQuery, uiState.tracks) {
        if (debouncedQuery.isBlank()) emptyList()
        else uiState.tracks.filter { it.title.contains(debouncedQuery, ignoreCase = true) }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 140.dp)
        ) {
            item {
                HomeHeader(
                    title = "TIGER PLAYER",
                    searchQuery = rawSearchQuery,
                    isSearchActive = isSearchActive,
                    onSearchToggle = {
                        isSearchActive = !isSearchActive
                        if (!isSearchActive) {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            viewModel.clearSearch()
                        }
                    },
                    onSearchQueryChange = { viewModel.onSearchQueryChanged(it) },
                    onSettingsClick = onNavigateToSettings
                )
            }

            if (rawSearchQuery.isNotEmpty()) {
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
                        onNavigatetoArtist(artist)
                    },
                    artistDetails = artistDetails,
                    onTrackSelected = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    }
                )
            } else {
                item {
                    NowBriefWidgetWrapper(
                        uiState = weatherUiState,
                        onWidgetClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            homeViewModel.fetchWeather()
                        }
                    )
                }

                item {
                    UserStatisticsHeader(
                        statistics = homeState.statistics,
                        onClick = { isStatsExpanded = true }
                    )
                }

                if (uiState.connectedBluetoothDevice.isConnected) {
                    item {
                        BluetoothNexusCard(
                            deviceInfo = uiState.connectedBluetoothDevice,
                            onManageDevices = { showAudioDevicesHub = true }
                        )
                    }
                }

                item {
                    SectionTitle("THE NEXUS")

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            NexusGatewayCard(
                                modifier = Modifier.weight(1f),
                                title = "FOOTPRINT",
                                subtitle = "Listening DNA",
                                color = SonicCyan,
                                icon = Icons.Rounded.Timeline,
                                onClick = { showSonicFootprint = true }
                            )

                            NexusGatewayCard(
                                modifier = Modifier.weight(1f),
                                title = "COSMOS",
                                subtitle = "Neural Map",
                                color = NeuralPurple,
                                icon = Icons.Rounded.GraphicEq,
                                onClick = { showConstellation = true }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            NexusGatewayCard(
                                modifier = Modifier.weight(1f),
                                title = "EQUALIZER",
                                subtitle = "PEQ & AutoEq",
                                color = TigerNeonOrange,
                                icon = Icons.Rounded.Tune,
                                onClick = {
                                    if (onNavigateToEqualizer != null) onNavigateToEqualizer()
                                    else showStudioEqualizer = true
                                }
                            )

                            NexusGatewayCard(
                                modifier = Modifier.weight(1f),
                                title = "SPATIAL NEXUS",
                                subtitle = "Audio Positioning",
                                color = AardBlue,
                                icon = Icons.Rounded.GraphicEq,
                                onClick = { showSpatialNexus = true }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            NexusGatewayCard(
                                modifier = Modifier.weight(1f),
                                title = "ACOUSTIC SPACE",
                                subtitle = "Reverb & Room",
                                color = SpotifyGreen,
                                icon = Icons.Default.AutoFixHigh,
                                onClick = { showAcousticSpace = true }
                            )
                        }
                    }
                }

                item {
                    SonicPrismEntryCard(
                        viewModel = prismViewModel,
                        onOpen = onNavigateToSonicPrism
                    )
                }

                if (homeState.discoverTracks.isNotEmpty()) {
                    item { DiscoverCarousel(tracks = homeState.discoverTracks, onTrackClick = { viewModel.playTrack(it) }) }
                }

                if (homeState.recommendedTracks.isNotEmpty()) {
                    item { SectionTitle("RECOMMENDED VOLUMES") }
                    item {
                        val uniqueAlbums = remember(homeState.recommendedTracks) {
                            homeState.recommendedTracks.distinctBy { it.album }
                        }
                        RecommendedAlbumsRow(albums = uniqueAlbums, onAlbumClick = { track -> onNavigateToAlbum(track.album) })
                    }
                }

                val showCurationSection =
                    daylistTracks.isNotEmpty() ||
                        discoveryWeeklyTracks.isNotEmpty() ||
                        daylistMeta.isLoading ||
                        discoveryMeta.isLoading ||
                        daylistMeta.lastAttemptEpochMs > 0L ||
                        discoveryMeta.lastAttemptEpochMs > 0L ||
                        daylistMeta.lastErrorMessage != null ||
                        discoveryMeta.lastErrorMessage != null

                if (showCurationSection) {
                    item { SectionTitle("NEURAL CURATIONS") }
                    item {
                        Column(
                            modifier = Modifier.padding(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CurationRow(
                                title = "DAY LIST",
                                color = AardBlue,
                                status = curationStatusLabel(
                                    meta = daylistMeta,
                                    count = daylistTracks.size,
                                    staleAfterMs = DAYLIST_STALE_AFTER_MS
                                ),
                                isStale = daylistMeta.isStale(DAYLIST_STALE_AFTER_MS),
                                onClick = {
                                    if (daylistTracks.isNotEmpty()) onNavigateToDaylist()
                                    else dashboardViewModel.refreshForYou()
                                }
                            )
                            CurationRow(
                                title = "DISCOVERY WEEKLY",
                                color = SpotifyGreen,
                                status = curationStatusLabel(
                                    meta = discoveryMeta,
                                    count = discoveryWeeklyTracks.size,
                                    staleAfterMs = DISCOVERY_STALE_AFTER_MS
                                ),
                                isStale = discoveryMeta.isStale(DISCOVERY_STALE_AFTER_MS),
                                onClick = {
                                    if (discoveryWeeklyTracks.isNotEmpty()) onNavigateToDiscoverWeekly()
                                    else dashboardViewModel.refreshForYou()
                                }
                            )

                            CurationAnalyticsRow(
                                daylistMeta = daylistMeta,
                                discoveryMeta = discoveryMeta
                            )
                        }
                    }
                }

                if (homeState.recentlyPlayedTracks.isNotEmpty()) {
                    item {
                        RecentlyPlayedRow(
                            tracks = homeState.recentlyPlayedTracks,
                            onTrackClick = { viewModel.playTrack(it) },
                            viewModel = viewModel
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isStatsExpanded,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            ExpandedStatsScreen(viewModel = viewModel, onClose = { isStatsExpanded = false })
        }

        AnimatedVisibility(
            visible = showSonicFootprint,
            enter = fadeIn(tween(500)) + scaleIn(initialScale = 0.95f, animationSpec = tween(500)),
            exit = fadeOut(tween(280)) + scaleOut(targetScale = 0.95f)
        ) {
            val sonicFootprintViewModel: SonicFootprintViewModel = hiltViewModel()
            SonicFootprintScreen(
                viewModel = sonicFootprintViewModel,
                onClose = { showSonicFootprint = false }
            )
        }

        AnimatedVisibility(
            visible = showConstellation,
            enter = fadeIn(tween(500)) + scaleIn(initialScale = 0.9f, animationSpec = tween(500)),
            exit = fadeOut(tween(300)) + scaleOut(targetScale = 0.9f)
        ) {
            val constellationViewModel: ConstellationViewModel = hiltViewModel()
            ConstellationScreen(
                viewModel = constellationViewModel,
                onClose = { showConstellation = false }
            )
        }

        AnimatedVisibility(
            visible = showStudioEqualizer,
            enter = fadeIn(tween(400)) + slideInVertically(initialOffsetY = { it / 4 }, animationSpec = tween(400)),
            exit = fadeOut(tween(250)) + slideOutVertically(targetOffsetY = { it / 4 }, animationSpec = tween(250))
        ) {
            com.tigerplayer.ui.equalizer.EqualizerHubView(
                isCoverScreen = false,
                onClose = { showStudioEqualizer = false }
            )
        }

        AnimatedVisibility(
            visible = showSpatialNexus,
            enter = fadeIn(tween(400)) + slideInVertically(initialOffsetY = { it / 4 }, animationSpec = tween(400)),
            exit = fadeOut(tween(250)) + slideOutVertically(targetOffsetY = { it / 4 }, animationSpec = tween(250))
        ) {
            com.tigerplayer.ui.equalizer.SpatialNexusView(
                onClose = { showSpatialNexus = false }
            )
        }

        AnimatedVisibility(
            visible = showAcousticSpace,
            enter = fadeIn(tween(400)) + slideInVertically(initialOffsetY = { it / 4 }, animationSpec = tween(400)),
            exit = fadeOut(tween(250)) + slideOutVertically(targetOffsetY = { it / 4 }, animationSpec = tween(250))
        ) {
            com.tigerplayer.ui.equalizer.AcousticSpaceView(
                onClose = { showAcousticSpace = false }
            )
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
            onAddToPlaylist = { playlistId ->
                viewModel.addTrackToPlaylist(playlistId, selectedTrack)
                searchTrackForOptions = null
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

    if (showAudioDevicesHub) {
        AudioDevicesHubSheet(
            onDismiss = { showAudioDevicesHub = false }
        )
    }
}

@Composable
fun NexusGatewayCard(
    title: String,
    subtitle: String,
    color: Color,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(110.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(color.copy(alpha = 0.56f), Color.Transparent)))
            .border(1.dp, color.copy(alpha = 0.15f), MaterialTheme.shapes.extraLarge)
            .bounceClick { onClick() }
            .padding(18.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(color.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(text = title, style = MaterialTheme.typography.labelLarge, color = color, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
            }
        }
    }
}

@Composable
fun SonicPrismEntryCard(
    viewModel: PrismViewModel,
    onOpen: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.background)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), MaterialTheme.shapes.extraLarge)
            .bounceClick { onOpen() }
            .testTag(PrismTestTags.HOME_ENTRY_CARD)
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .shadow(4.dp, CircleShape, ambientColor = Color.Transparent, spotColor = SonicCyan.copy(alpha = 0.2f))
                    .border(1.dp, SonicCyan.copy(alpha = 0.2f), CircleShape)
                    .background(SonicCyan.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.GraphicEq, null, tint = SonicCyan, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text("SONIC PRISM", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onBackground)
                Text(
                    text = if (state.isPrismEnabled) {
                        "${state.preset.displayName} mix - tap to open the mixer"
                    } else {
                        "Bypassed - tap to open the mixer"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Switch(
            checked = state.isPrismEnabled,
            onCheckedChange = viewModel::setPrismEnabled,
            modifier = Modifier.testTag(PrismTestTags.HOME_ENTRY_SWITCH),
            colors = SwitchDefaults.colors(checkedThumbColor = SonicCyan, checkedTrackColor = SonicCyan.copy(alpha = 0.3f))
        )
    }
}

@Composable
fun CurationRow(
    title: String,
    color: Color,
    status: String,
    isStale: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(72.dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .border(1.dp, color.copy(alpha = 0.1f), MaterialTheme.shapes.large)
            .bounceClick { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(color.copy(alpha = 0.2f), MaterialTheme.shapes.medium),
            contentAlignment = Alignment.Center
        ) {
            Icon(WitcherIcons.Radio, null, tint = color, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onBackground)
            Text(
                status,
                style = MaterialTheme.typography.labelSmall,
                color = if (isStale) IgniRed.copy(alpha = 0.95f) else MaterialTheme.colorScheme.onBackground
            )
        }
        Icon(WitcherIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f))
    }
}

@Composable
private fun CurationAnalyticsRow(
    daylistMeta: CurationFeedMeta,
    discoveryMeta: CurationFeedMeta
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatGlassWidget(
            modifier = Modifier.weight(1f),
            title = "DAYLIST LENGTH",
            value = "${(daylistMeta.totalDurationMs / 60_000L).coerceAtLeast(0L)} min",
            icon = WitcherIcons.Duration,
            accentColor = AardBlue,
            isFullWidth = true
        )
        StatGlassWidget(
            modifier = Modifier.weight(1f),
            title = "VAULT VARIETY",
            value = "${discoveryMeta.uniqueArtistCount} artists",
            icon = WitcherIcons.Library,
            accentColor = SpotifyGreen,
            isFullWidth = true
        )
    }
}

private fun curationStatusLabel(
    meta: CurationFeedMeta,
    count: Int,
    staleAfterMs: Long
): String {
    if (meta.isLoading) return "Refreshing signal..."
    if (count <= 0 && meta.lastErrorMessage != null) return "Refresh failed, tap to retry"

    val ageMs = meta.ageMs()
    if (ageMs == null) {
        return if (count > 0) "$count chants manifested" else "No mix generated yet"
    }

    val ageText = formatAgeLabel(ageMs)
    return when {
        count <= 0 && ageMs > staleAfterMs -> "No mix yet (last update $ageText ago)"
        count <= 0 -> "No mix generated yet"
        ageMs > staleAfterMs -> "$count chants manifested - stale $ageText"
        else -> "$count chants manifested - updated $ageText ago"
    }
}

private fun formatAgeLabel(ageMs: Long): String {
    val totalMinutes = (ageMs / 60_000L).coerceAtLeast(0L)
    return when {
        totalMinutes < 1L -> "just now"
        totalMinutes < 60L -> "${totalMinutes}m"
        totalMinutes < 1_440L -> "${totalMinutes / 60L}h"
        else -> "${totalMinutes / 1_440L}d"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecommendedAlbumsRow(
    albums: List<AudioTrack>,
    onAlbumClick: (AudioTrack) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { albums.size })
    val hapticFeedback = LocalHapticFeedback.current

    LaunchedEffect(pagerState.currentPage) {
        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        contentPadding = PaddingValues(horizontal = 56.dp),
        pageSpacing = (-24).dp
    ) { page ->
        val track = albums[page]
        val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
        val absOffset = pageOffset.absoluteValue.coerceIn(0f, 1f)

        RecommendedAlbumCard(
            track = track,
            modifier = Modifier.graphicsLayer {
                cameraDistance = 12f * density
                rotationY = pageOffset.coerceIn(-1f, 1f) * -45f
                val scale = 1f - (absOffset * 0.15f)
                scaleX = scale
                scaleY = scale
                alpha = 1f - (absOffset * 0.5f)
            },
            onClick = { onAlbumClick(track) }
        )
    }
}

@Composable
fun RecommendedAlbumCard(track: AudioTrack, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val uppercaseArtist = remember(track.artist) { track.artist.uppercase() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .shadow(4.dp, MaterialTheme.shapes.extraLarge, ambientColor = Color.Transparent, spotColor = AardBlue.copy(alpha = 0.2f))
            .clip(MaterialTheme.shapes.extraLarge)
            .bounceClick { onClick() }
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.2f), Color.Transparent)),
                shape = MaterialTheme.shapes.extraLarge
            )
    ) {
        AsyncImage(
            model = track.artworkUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            fallback = painterResource(R.drawable.ic_tiger_logo),
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.0f to Color.Transparent, 0.5f to Color.Black.copy(alpha = 0.2f), 1.0f to Color.Black.copy(alpha = 0.95f)))
        )

        Row(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = track.album, style = MaterialTheme.typography.titleLarge,
                    color = Color.White, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = uppercaseArtist, style = MaterialTheme.typography.labelMedium,
                    color = AardBlue.copy(alpha = 0.9f), fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.3f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(WitcherIcons.Play, null, tint = AardBlue, modifier = Modifier.size(16.dp).padding(start = 2.dp))
            }
        }
    }
}

@Composable
fun UserStatisticsHeader(statistics: UserStatistics, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .shadow(4.dp, MaterialTheme.shapes.extraLarge, ambientColor = Color.Transparent, spotColor = AardBlue.copy(alpha = 0.1f))
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), MaterialTheme.shapes.extraLarge)
            .bounceClick { onClick() }
            .padding(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("ARCHIVE ANALYTICS", style = MaterialTheme.typography.labelMedium, color = AardBlue, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                Text("Your sessional wisdom", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f))
            }
            Icon(WitcherIcons.Expand, null, tint = AardBlue.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
        }

        Spacer(modifier = Modifier.height(20.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatGlassWidget(modifier = Modifier.weight(1f), title = "CHANTED TODAY", value = statistics.listeningTimeToday, icon = WitcherIcons.Duration, accentColor = AardBlue)
            StatGlassWidget(modifier = Modifier.weight(1f), title = "ARCHIVE SIZE", value = "${statistics.totalTracksCount} tracks", icon = WitcherIcons.Library, accentColor = IgniRed)
        }
    }
}

@Composable
fun StatGlassWidget(
    title: String, value: String, icon: ImageVector,
    accentColor: Color, modifier: Modifier = Modifier, isFullWidth: Boolean = false
) {
    Box(
        modifier = modifier
            .height(if (isFullWidth) 72.dp else 88.dp)
            .clip(MaterialTheme.shapes.large)
            .glassEffect(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f), MaterialTheme.shapes.large)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(if (isFullWidth) 40.dp else 44.dp).background(accentColor.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accentColor, modifier = Modifier.size(12.dp))
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(verticalArrangement = Arrangement.Center) {
                Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.74f), fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, maxLines = 1)
                Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun StatGlassWidgetPreview() {
    TigerPlayerTheme {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatGlassWidget(modifier = Modifier.weight(1f), title = "CHANTED TODAY", value = "1h 42m", icon = WitcherIcons.Duration, accentColor = AardBlue)
            StatGlassWidget(modifier = Modifier.weight(1f), title = "ARCHIVE SIZE", value = "1,204 tracks", icon = WitcherIcons.Library, accentColor = IgniRed)
        }
    }
}

@Composable
fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
        fontWeight = FontWeight.Black,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 30.dp, bottom = 14.dp)
    )
}

@Composable
fun HomeHeader(
    title: String, searchQuery: String, isSearchActive: Boolean,
    onSearchToggle: () -> Unit, onSearchQueryChange: (String) -> Unit, onSettingsClick: () -> Unit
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
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .height(60.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        AnimatedVisibility(
            visible = !isSearchActive,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally()
        ) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        AnimatedContent(
            targetState = isSearchActive,
            transitionSpec = {
                (fadeIn(tween(300)) + slideInHorizontally { it / 2 }).togetherWith(
                    fadeOut(tween(200)) + slideOutHorizontally { it / 2 }
                )
            }, label = "HeaderSearchAnimation"
        ) { searchactive ->
            if (searchactive) {
                @Suppress("DEPRECATION")
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            "Search your library...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .focusRequester(focusRequester)
                        .testTag(KeyboardTestTags.HOME_SEARCH_FIELD),
                    shape = CircleShape,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search,
                        keyboardType = KeyboardType.Text,
                        autoCorrect = false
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
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            null,
                            tint = MaterialTheme.aardBlue
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onSearchToggle()
                        }) {
                            Icon(
                                Icons.Default.Close,
                                "Close",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSearchToggle() },
                        modifier = Modifier
                            .size(48.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    ) {
                        Icon(Icons.Default.Search, "Search", tint = MaterialTheme.colorScheme.onSurface)
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    IconButton(
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSettingsClick() },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    ) {
                        Icon(WitcherIcons.Settings, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun AutoEqSmartCard(
    deviceName: String,
    profileName: String,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = Color(0xFF1B1E28)
        ),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, com.tigerplayer.ui.theme.TigerCyberCyan.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = "Headphones Detected",
                        tint = com.tigerplayer.ui.theme.TigerCyberCyan,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "NEW DEVICE DETECTED",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        color = com.tigerplayer.ui.theme.TigerCyberCyan,
                        letterSpacing = 1.sp
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss",
                        tint = Color.Gray,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Connected to $deviceName",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "We found a studio-flat EQ profile for $profileName. Would you like to apply it now?",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            androidx.compose.material3.Button(
                onClick = onApply,
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = com.tigerplayer.ui.theme.TigerCyberCyan,
                    contentColor = Color.Black
                ),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoFixHigh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Apply Studio Flat Profile",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}
