package com.tigerplayer.ui.cloud

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tigerplayer.data.remote.model.SpotifyTrack
import com.tigerplayer.ui.theme.DominantColorExtractor
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import com.tigerplayer.ui.theme.rememberTigerAmbientGradient
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpotifyAlbumDetailScreen(
    albumId: String,
    albumName: String,
    albumImageUrl: String?,
    viewModel: CloudViewModel,
    onBackClick: () -> Unit
) {
    val tracks by viewModel.currentPlaylistTracks.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingTracks.collectAsStateWithLifecycle()
    val uiError by viewModel.uiError.collectAsStateWithLifecycle()
    val spotifyPlaybackStatus by viewModel.spotifyPlaybackStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colorScope = rememberCoroutineScope()

    LaunchedEffect(uiError) {
        uiError?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    // THE AMBIENT GLOW RITUAL (Ported from Playlist Screen)
    var dominantColor by remember(albumId, albumImageUrl) { mutableStateOf(TigerNeonOrange) }

    val animatedDominantColor by animateColorAsState(
        targetValue = dominantColor,
        animationSpec = tween(1000),
        label = "SpotifyAlbumColor"
    )
    val ambientBrush = rememberTigerAmbientGradient(animatedDominantColor, baseTopAlpha = 0.20f)

    val imageRequest = remember(albumImageUrl) {
        ImageRequest.Builder(context)
            .data(albumImageUrl)
            .crossfade(true)
            .allowHardware(false)
            .listener(onSuccess = { _, result ->
                colorScope.launch {
                    dominantColor = DominantColorExtractor.extractSnappedNeon(
                        drawable = result.drawable,
                        fallback = TigerNeonOrange
                    )
                }
            }, onError = { _, _ ->
                dominantColor = TigerNeonOrange
            })
            .build()
    }

    val accentColor = animatedDominantColor

    LaunchedEffect(albumId) {
        viewModel.fetchTracksForAlbum(albumId)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Dynamic Ambient Background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ambientBrush)
        )

        Scaffold(
            containerColor = Color.Transparent, // Let the gradient shine through
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = albumName,
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(WitcherIcons.Back, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Unspecified,
                        navigationIconContentColor = Color.Unspecified,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = Color.Unspecified
                    )
                )
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                if (spotifyPlaybackStatus !is com.tigerplayer.data.repository.SpotifyPlaybackStatus.Idle &&
                    spotifyPlaybackStatus !is com.tigerplayer.data.repository.SpotifyPlaybackStatus.Ready
                ) {
                    item(key = "spotify_status_banner") {
                        SpotifyStatusBanner(
                            status = spotifyPlaybackStatus,
                            onRetry = viewModel::retrySpotifyPlayback,
                            onDismiss = viewModel::dismissSpotifyError,
                            onReauthorize = { (context as? com.tigerplayer.MainActivity)?.authenticateSpotify() }
                        )
                    }
                }
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = "Cover for $albumName",
                            modifier = Modifier
                                .size(260.dp)
                                // THE FIX: Shadow BEFORE Clip ensures the neon bleed works
                                .shadow(32.dp, MaterialTheme.shapes.extraLarge, spotColor = accentColor)
                                .clip(MaterialTheme.shapes.extraLarge),
                            contentScale = ContentScale.Crop
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        Text(
                            text = albumName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Button(
                            onClick = {
                                viewModel.playSpotifyCollection("spotify:album:$albumId", albumName)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                            modifier = Modifier
                                .padding(top = 16.dp)
                                .height(56.dp)
                                .width(180.dp),
                            shape = CircleShape
                        ) {
                            Icon(WitcherIcons.Play, contentDescription = null, tint = Color.Black)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("PLAY ALBUM", color = Color.Black, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        }
                    }
                }

                if (isLoading && tracks.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = accentColor)
                        }
                    }
                } else {
                    itemsIndexed(
                        items = tracks,
                        // Spotify can return the same track id twice in one collection, and a
                        // duplicate key is a hard crash in LazyColumn - so index it (issue #171).
                        key = { index, track -> "${track.id}_$index" }
                    ) { index, track ->
                        SpotifyAlbumTrackRow(
                            index = index + 1,
                            track = track,
                            accentColor = accentColor,
                            // The album-tracks endpoint returns simplified objects with no album
                            // reference, so the artwork has to come from the screen.
                            artworkUrl = albumImageUrl,
                            onClick = { viewModel.playSpotifyTrack(track) }
                        )
                    }

                    if (tracks.isEmpty()) {
                        item {
                            SpotifyEmptyTrackList(
                                message = "This album has no tracks that can be played here.",
                                accentColor = accentColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SpotifyAlbumTrackRow(
    index: Int,
    track: SpotifyTrack,
    accentColor: Color,
    artworkUrl: String?,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MaterialTheme.shapes.medium)
            .bounceClick { onClick() }
            .glassEffect(MaterialTheme.shapes.medium),
        color = Color.Black.copy(alpha = 0.2f)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = index.toString(),
                modifier = Modifier.width(32.dp),
                color = accentColor.copy(alpha = 0.8f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black
            )

            AsyncImage(
                model = track.album?.images?.firstOrNull()?.url ?: artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artists.joinToString { it.name },
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = WitcherIcons.Options,
                contentDescription = "Options",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}