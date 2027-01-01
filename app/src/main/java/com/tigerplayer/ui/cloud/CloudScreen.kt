package com.tigerplayer.ui.cloud

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.tigerplayer.ui.KeyboardTestTags
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil.compose.AsyncImage
import com.tigerplayer.MainActivity
import com.tigerplayer.ui.theme.SpotifyGreen
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.YouTubeRed
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudScreen(
    viewModel: CloudViewModel = hiltViewModel(),
    onNavigateToSpotifyPlaylist: (String, String, String?) -> Unit,
    onNavigateToSpotifyAlbum: (String, String, String?) -> Unit,
    onNavigateToNavidromeLogin: () -> Unit,
    onNavigateToYouTubeSearch: () -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val playlists by viewModel.filteredPlaylists.collectAsStateWithLifecycle()
    val albums by viewModel.filteredAlbums.collectAsStateWithLifecycle()
    val isAuthenticated by viewModel.isSpotifyAuthenticated.collectAsStateWithLifecycle()
    val isRemoteConnected by viewModel.isSpotifyRemoteConnected.collectAsStateWithLifecycle()
    val reauthRequired by viewModel.reauthRequired.collectAsStateWithLifecycle()
    val spotifyPlaybackStatus by viewModel.spotifyPlaybackStatus.collectAsStateWithLifecycle()

    val uiError by viewModel.uiError.collectAsStateWithLifecycle()
    val isLoadingTracks by viewModel.isLoadingTracks.collectAsStateWithLifecycle()
    val isLoadingAlbums by viewModel.isLoadingAlbums.collectAsStateWithLifecycle()
    val isSyncing = isLoadingTracks || isLoadingAlbums

    val tabs = listOf("Playlists", "Albums", "Discover")
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val unauthTabs = listOf("Discover", "Connect")
    val unauthPagerState = rememberPagerState(pageCount = { unauthTabs.size })
    val scope = rememberCoroutineScope()

    // --- OPTIMIZED MAPPINGS ---
    val playlistItems = remember(playlists) {
        playlists.map { ArchiveItem(it.id, it.name, it.images?.firstOrNull()?.url, "Playlist") }
    }
    val albumItems = remember(albums) {
        albums.map { ArchiveItem(it.id, it.name, it.images?.firstOrNull()?.url, it.artists.firstOrNull()?.name ?: "Unknown") }
    }

    // --- ERROR PROPAGATION (TOAST) ---
    LaunchedEffect(uiError) {
        uiError?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    AnimatedContent(
        targetState = isAuthenticated,
        transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) },
        label = "CloudConnectionRitual"
    ) { connected ->
        if (!connected) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .imePadding()
            ) {
                SecondaryTabRow(
                    selectedTabIndex = unauthPagerState.currentPage,
                    containerColor = Color.Transparent,
                    divider = {},
                    indicator = {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(unauthPagerState.currentPage),
                            height = 3.dp,
                            color = SpotifyGreen
                        )
                    }
                ) {
                    unauthTabs.forEachIndexed { index, title ->
                        Tab(
                            selected = unauthPagerState.currentPage == index,
                            onClick = {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                scope.launch { unauthPagerState.animateScrollToPage(index) }
                            },
                            selectedContentColor = SpotifyGreen,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            text = {
                                Text(
                                    text = title.uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                            }
                        )
                    }
                }
                HorizontalPager(
                    state = unauthPagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                        0 -> DeezerDiscoverySection()
                        else -> CloudConnectPrompt(
                            onConnectSpotify = { (context as? MainActivity)?.authenticateSpotify() },
                            onConnectNavidrome = onNavigateToNavidromeLogin
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .imePadding()
            ) {
                if (spotifyPlaybackStatus !is com.tigerplayer.data.repository.SpotifyPlaybackStatus.Idle &&
                    spotifyPlaybackStatus !is com.tigerplayer.data.repository.SpotifyPlaybackStatus.Ready
                ) {
                    SpotifyStatusBanner(
                        status = spotifyPlaybackStatus,
                        onRetry = viewModel::retrySpotifyPlayback,
                        onDismiss = viewModel::dismissSpotifyError,
                        onReauthorize = { (context as? MainActivity)?.authenticateSpotify() }
                    )
                } else if (reauthRequired) {
                    SpotifyReauthBanner(
                        onReauthorize = { (context as? MainActivity)?.authenticateSpotify() }
                    )
                }

                if (!isRemoteConnected) {
                    Text(
                        text = "Spotify playback remote is reconnecting...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                CloudHeader(
                    query = query,
                    onQueryChange = { viewModel.onSearchQueryChange(it) },
                    onRefresh = { viewModel.forceRefreshArchives() },
                    onYouTubeSearchClick = onNavigateToYouTubeSearch
                )

                SecondaryTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    containerColor = Color.Transparent,
                    divider = {},
                    indicator = {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(pagerState.currentPage),
                            height = 3.dp,
                            color = SpotifyGreen
                        )
                    }
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                scope.launch { pagerState.animateScrollToPage(index) }
                            },
                            selectedContentColor = SpotifyGreen,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            text = {
                                Text(
                                    text = title.uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                            }
                        )
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (isSyncing && playlists.isEmpty() && albums.isEmpty()) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = SpotifyGreen
                        )
                    } else {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            when (page) {
                                0 -> {
                                    if (playlistItems.isEmpty() && !isSyncing) {
                                        CloudEmptyState(message = if (query.isEmpty()) "No Spotify Playlists Found." else "No Playlists Match Your Query.")
                                    } else {
                                        ArchiveGrid(
                                            items = playlistItems,
                                            onClick = { id, name, img ->
                                                keyboardController?.hide()
                                                focusManager.clearFocus()
                                                onNavigateToSpotifyPlaylist(id, name, img)
                                            }
                                        )
                                    }
                                }
                                1 -> {
                                    if (albumItems.isEmpty() && !isSyncing) {
                                        CloudEmptyState(message = if (query.isEmpty()) "No Saved Albums Found." else "No Albums Match Your Query.")
                                    } else {
                                        ArchiveGrid(
                                            items = albumItems,
                                            onClick = { id, name, img ->
                                                keyboardController?.hide()
                                                focusManager.clearFocus()
                                                onNavigateToSpotifyAlbum(id, name, img)
                                            }
                                        )
                                    }
                                }
                                2 -> {
                                    DeezerDiscoverySection()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onYouTubeSearchClick: () -> Unit
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp).statusBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CLOUD ARCHIVES",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground
            )

            Row {
                IconButton(
                    onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onYouTubeSearchClick()
                    },
                    modifier = Modifier
                        .size(42.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape)
                ) {
                    Icon(WitcherIcons.YouTube, "YouTube Search", tint = YouTubeRed)
                }

                Spacer(modifier = Modifier.width(8.dp))

                IconButton(
                    onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onRefresh()
                    },
                    modifier = Modifier
                        .size(42.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape)
                ) {
                    Icon(WitcherIcons.Refresh, "Refresh", tint = SpotifyGreen)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .glassEffect(CircleShape)
                .testTag(KeyboardTestTags.CLOUD_SEARCH_FIELD),
            placeholder = { Text("Search the cloud...", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)) },
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Search,
                keyboardType = KeyboardType.Text
            ),
            keyboardActions = KeyboardActions(
                onSearch = { keyboardController?.hide() }
            ),
            leadingIcon = { Icon(WitcherIcons.Search, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onQueryChange("")
                    }) {
                        Icon(WitcherIcons.Close, "Clear", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = SpotifyGreen
            ),
            shape = CircleShape,
            singleLine = true
        )
    }
}
@Preview(showBackground = true)
@Composable
fun CloudHeaderPreview() {
    CloudHeader(query = "", onQueryChange = {}, onRefresh = {}, onYouTubeSearchClick = {})
}

@Composable
fun CloudEmptyState(message: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(top = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            WitcherIcons.Library,
            null,
            modifier = Modifier.size(56.dp).graphicsLayer { alpha = 0.15f },
            tint = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = message.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CloudConnectPrompt(
    onConnectSpotify: () -> Unit,
    onConnectNavidrome: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().glassEffect(MaterialTheme.shapes.extraLarge),
            border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.3f)),
            color = Color.Transparent
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(WitcherIcons.Library, null, tint = SpotifyGreen, modifier = Modifier.size(64.dp))
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "Spotify Integration",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Authorize access to your Spotify archives to stream playlists and albums directly via TigerPlayer.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onConnectSpotify,
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Text("OPEN PORTAL", fontWeight = FontWeight.Black, color = Color.Black)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .glassEffect(MaterialTheme.shapes.large)
                .bounceClick { onConnectNavidrome() },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
            color = Color.Transparent
        ) {
            Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    WitcherIcons.Cloud,
                    null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        "Navidrome Server",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Forge the Subsonic ritual connection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

data class ArchiveItem(val id: String, val name: String, val imageUrl: String?, val subtitle: String)

@Composable
private fun ArchiveGrid(
    items: List<ArchiveItem>,
    onClick: (String, String, String?) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(
            items = items,
            key = { it.id }
        ) { item ->
            Column(modifier = Modifier.bounceClick { onClick(item.id, item.name, item.imageUrl) }) {
                AsyncImage(
                    model = item.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                        .glassEffect(MaterialTheme.shapes.large)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SpotifyReauthBanner(
    onReauthorize: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "Spotify Reauthorization Required",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Approve Spotify App Remote access in a one-time reauthentication flow to continue playback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onReauthorize,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Re-authorize Spotify", fontWeight = FontWeight.Bold)
            }
        }
    }
}

