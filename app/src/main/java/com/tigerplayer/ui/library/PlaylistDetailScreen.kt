package com.tigerplayer.ui.library

import android.annotation.SuppressLint
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresExtension
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import coil.compose.AsyncImage
import com.tigerplayer.R
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.model.M3uPathMode
import com.tigerplayer.ui.coverscreen.core.WetPaintingFadeImage
import com.tigerplayer.ui.coverscreen.core.rememberArtworkAccent
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import com.tigerplayer.ui.theme.rememberTigerAmbientGradient
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = 15)
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun PlaylistDetailsScreen(
    playlistId: Long,
    playlistName: String,
    viewModel: PlayerViewModel,
    onBackClick: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val rawPlaylistTracks by viewModel.getPlaylistTracks(playlistId).collectAsStateWithLifecycle(initialValue = emptyList())
    val customPlaylists by viewModel.customPlaylists.collectAsStateWithLifecycle()

    val currentPlaylist = customPlaylists.find { it.id == playlistId }
    val playlistArtworkUri = currentPlaylist?.artworkUri

    // View States
    var isEditMode by remember { mutableStateOf(false) }
    var selectedTrackForOptions by remember { mutableStateOf<AudioTrack?>(null) }
    var mutableTracks by remember(rawPlaylistTracks) { mutableStateOf(rawPlaylistTracks) }

    val scrollState = rememberLazyListState()
    val context = LocalContext.current

    // Export options dialog state
    var showExportDialog by remember { mutableStateOf(false) }
    var selectedPathMode by remember { mutableStateOf(M3uPathMode.ABSOLUTE) }
    val coroutineScope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { destinationUri ->
        if (destinationUri != null) {
            coroutineScope.launch {
                val result = viewModel.exportM3uPlaylist(
                    playlistId = playlistId,
                    destinationUri = destinationUri,
                    pathMode = selectedPathMode
                )
                if (result.isSuccess) {
                    val export = result.getOrNull()
                    Toast.makeText(
                        context,
                        "Exported ${export?.trackCount ?: 0} tracks to M3U8",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "Export failed: ${result.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // Determine the art to display.
    val displayArt = playlistArtworkUri
    val heroArtwork = remember(displayArt, playlistId) {
        displayArt?.toString()?.takeIf { it.isNotBlank() } ?: R.drawable.ic_tiger_logo
    }
    val artworkAccent = rememberArtworkAccent(
        imageModel = heroArtwork,
        fallback = TigerNeonOrange
    )
    val ambientBrush = rememberTigerAmbientGradient(artworkAccent, baseTopAlpha = 0.22f)
    val accentColor = remember(artworkAccent) {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(artworkAccent.toArgb(), hsl)
        if (hsl[2] < 0.5f) {
            hsl[2] = 0.75f
            hsl[1] = (hsl[1] + 0.15f).coerceAtMost(1f)
            Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
        } else {
            artworkAccent
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.updatePlaylistImage(context, playlistId, it) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ambientBrush)
        ) {
            WetPaintingFadeImage(
                imageModel = heroArtwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                fadeBottomPercent = 0.08f,
                blurRadius = 18f,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val firstVisibleIndex = scrollState.firstVisibleItemIndex
                        val scrollOffset = if (firstVisibleIndex == 0) scrollState.firstVisibleItemScrollOffset else 400
                        val backgroundTranslationY = (scrollOffset * 0.25f).coerceAtMost(100f)
                        translationY = -backgroundTranslationY
                        alpha = 0.52f
                    }
            )
        }

        LazyColumn(
            state = scrollState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 120.dp)
        ) {
            item {
                PlaylistParallaxHeader(
                    scrollState = scrollState,
                    playlistId = playlistId,
                    playlistName = playlistName,
                    trackCount = mutableTracks.size,
                    accentColor = accentColor,
                    artworkUri = displayArt,
                    isEditMode = isEditMode,
                    onChangeCoverClick = { imagePickerLauncher.launch("image/*") },
                    onPlayAll = { if (mutableTracks.isNotEmpty()) viewModel.playAll(mutableTracks) }
                )
            }

            if (mutableTracks.isEmpty()) {
                item { EmptyArchiveState("This playlist is empty.") }
            } else {
                itemsIndexed(items = mutableTracks, key = { _, track -> track.id }) { index, track ->
                    val isCurrent = uiState.currentTrack?.id == track.id
                    var offsetY by remember { mutableFloatStateOf(0f) }

                    Box(
                        modifier = Modifier.fillMaxWidth().graphicsLayer { translationY = offsetY }
                    ) {
                        val latestTracks by rememberUpdatedState(mutableTracks)
                        val dragTrackId = track.id
                        ChapterSongRow(
                            index = index, track = track, isCurrentTrack = isCurrent,
                            isPlaying = uiState.isPlaying, isEditMode = isEditMode,
                            onClick = { if (!isEditMode) viewModel.setPlaylistAndPlay(latestTracks, index) },
                            onOptionsClick = { selectedTrackForOptions = track },
                            modifier = if (isEditMode) Modifier.pointerInput(dragTrackId) {
                                detectDragGesturesAfterLongPress(
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        offsetY += dragAmount.y
                                        val itemHeight = 72.dp.toPx()
                                        val currentIdx = latestTracks.indexOfFirst { it.id == dragTrackId }
                                        if (currentIdx < 0) return@detectDragGesturesAfterLongPress
                                        if (offsetY > itemHeight && currentIdx < latestTracks.size - 1) {
                                            mutableTracks = latestTracks.toMutableList().apply { add(currentIdx + 1, removeAt(currentIdx)) }
                                            offsetY -= itemHeight
                                        } else if (offsetY < -itemHeight && currentIdx > 0) {
                                            mutableTracks = latestTracks.toMutableList().apply { add(currentIdx - 1, removeAt(currentIdx)) }
                                            offsetY += itemHeight
                                        }
                                    },
                                    onDragEnd = { offsetY = 0f },
                                    onDragCancel = { offsetY = 0f }
                                )
                            } else Modifier
                        )
                    }
                }
            }
        }

        PlaylistTopBar(
            name = playlistName, scrollState = scrollState, isEditMode = isEditMode,
            onBackClick = onBackClick,
            onEditClick = {
                if (isEditMode) viewModel.savePlaylistOrder(playlistId, mutableTracks)
                isEditMode = !isEditMode
            },
            onExportClick = { showExportDialog = true }
        )

        if (showExportDialog) {
            AlertDialog(
                onDismissRequest = { showExportDialog = false },
                title = { Text("EXPORT M3U8 PLAYLIST", fontWeight = FontWeight.Black) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Choose path formatting style for the exported playlist file:",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().bounceClick {
                                selectedPathMode = M3uPathMode.ABSOLUTE
                            }
                        ) {
                            RadioButton(
                                selected = selectedPathMode == M3uPathMode.ABSOLUTE,
                                onClick = { selectedPathMode = M3uPathMode.ABSOLUTE }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Absolute Paths", fontWeight = FontWeight.Bold)
                                Text(
                                    "/storage/emulated/0/Music/...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().bounceClick {
                                selectedPathMode = M3uPathMode.RELATIVE
                            }
                        ) {
                            RadioButton(
                                selected = selectedPathMode == M3uPathMode.RELATIVE,
                                onClick = { selectedPathMode = M3uPathMode.RELATIVE }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Relative Paths", fontWeight = FontWeight.Bold)
                                Text(
                                    "Relative to playlist location",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showExportDialog = false
                            val safeName = playlistName.trim().replace(Regex("""[\\/:*?"<>|]"""), "_")
                            exportLauncher.launch("$safeName.m3u8")
                        }
                    ) {
                        Text("SAVE FILE", fontWeight = FontWeight.Black)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showExportDialog = false }) {
                        Text("CANCEL")
                    }
                }
            )
        }

        if (selectedTrackForOptions != null) {
            ModalBottomSheet(
                onDismissRequest = { selectedTrackForOptions = null },
                containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
            ) {
                Column(modifier = Modifier.padding(bottom = 24.dp)) {
                    Text(selectedTrackForOptions!!.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                    HorizontalDivider(
                        Modifier,
                        DividerDefaults.Thickness,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                    )
                    ListItem(headlineContent = { Text("Play Next") }, modifier = Modifier.bounceClick { viewModel.addNextToQueue(selectedTrackForOptions!!); selectedTrackForOptions = null })
                    ListItem(headlineContent = { Text("Remove from Playlist", color = MaterialTheme.colorScheme.error) }, modifier = Modifier.bounceClick {
                        viewModel.removeTrackFromPlaylist(playlistId, selectedTrackForOptions!!)
                        mutableTracks = mutableTracks.filter { it.id != selectedTrackForOptions!!.id }
                        selectedTrackForOptions = null
                    })
                }
            }
        }
    }
}

// ==========================================
// --- THE COMPONENTS ---
// ==========================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistTopBar(
    name: String,
    scrollState: LazyListState,
    isEditMode: Boolean,
    onBackClick: () -> Unit,
    onEditClick: () -> Unit,
    onExportClick: () -> Unit
) {
    val isScrolled by remember { derivedStateOf { scrollState.firstVisibleItemIndex > 0 || scrollState.firstVisibleItemScrollOffset > 250 } }
    TopAppBar(
        title = { AnimatedVisibility(visible = isScrolled, enter = fadeIn() + slideInVertically(), exit = fadeOut() + slideOutVertically()) { Text(name.uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        navigationIcon = { IconButton(onClick = onBackClick, modifier = Modifier.padding(8.dp).background(if (isScrolled) Color.Transparent else Color.Black.copy(alpha = 0.3f), CircleShape)) { Icon(WitcherIcons.Back, "Back", tint = MaterialTheme.colorScheme.onSurface) } },
        actions = {
            if (!isEditMode) {
                IconButton(onClick = onExportClick) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = "Export M3U8", tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            TextButton(onClick = onEditClick) { Text(text = if (isEditMode) "Done" else "Edit", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        modifier = Modifier.then(if (isScrolled) Modifier.glassEffect(RectangleShape) else Modifier)
    )
}

@SuppressLint("FrequentlyChangingValue")
@Composable
fun PlaylistParallaxHeader(
    scrollState: LazyListState, playlistId: Long, playlistName: String, trackCount: Int,
    accentColor: Color, artworkUri: String?, isEditMode: Boolean,
    onChangeCoverClick: () -> Unit, onPlayAll: () -> Unit
) {
    val firstVisibleIndex = scrollState.firstVisibleItemIndex
    val rawOffset = if (firstVisibleIndex == 0) scrollState.firstVisibleItemScrollOffset else 700
    val heroAlpha = (1f - (rawOffset / 600f)).coerceIn(0f, 1f)
    val heroScale = (1f - (rawOffset / 2000f)).coerceIn(0.88f, 1f)
    val heroTranslationY = (rawOffset * 0.35f).coerceAtMost(220f)

    Box(
        modifier = Modifier.fillMaxWidth().height(440.dp).padding(top = 40.dp)
            .graphicsLayer {
                translationY = heroTranslationY
                alpha = heroAlpha
                scaleX = heroScale
                scaleY = heroScale
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {

            // ARTWORK CONTAINER (ENLARGED)
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .shadow(48.dp, RoundedCornerShape(32.dp), spotColor = accentColor.copy(alpha = 0.6f))
                    .clip(RoundedCornerShape(32.dp))
                    .then(if (isEditMode) Modifier.bounceClick { onChangeCoverClick() } else Modifier),
                contentAlignment = Alignment.Center
            ) {
                if (artworkUri != null) {
                    AsyncImage(
                        model = artworkUri,
                        contentDescription = "Cover",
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
                                        accentColor,
                                        accentColor.copy(alpha = 0.6f)
                                    )
                                )
                            )
                    )
                    Icon(
                        imageVector = if (playlistId == -1L) WitcherIcons.Favorite else WitcherIcons.Playlist,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(80.dp)
                    )
                }

                // Edit Overlay
                androidx.compose.animation.AnimatedVisibility(visible = isEditMode, enter = fadeIn(), exit = fadeOut()) {
                    Box(
                        modifier = Modifier.fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Change Cover",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
            Text(text = playlistName.uppercase(), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
            Text(text = "$trackCount CHANTS COLLECTED", style = MaterialTheme.typography.labelMedium, color = accentColor, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
            Spacer(modifier = Modifier.height(28.dp))

            val buttonTextColor = if (ColorUtils.calculateLuminance(accentColor.toArgb()) > 0.5) Color.Black else Color.White
            AnimatedVisibility(visible = !isEditMode) {
                Button(
                    onClick = onPlayAll, shape = CircleShape, modifier = Modifier.width(220.dp).height(54.dp).bounceClick { onPlayAll() },
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                ) {
                    Icon(WitcherIcons.Play, null, tint = buttonTextColor, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("COMMENCE RITUAL", fontWeight = FontWeight.Black, color = buttonTextColor, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun EmptyArchiveState(message: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(WitcherIcons.Search, null, modifier = Modifier.size(56.dp).graphicsLayer { alpha = 0.15f }, tint = MaterialTheme.colorScheme.onSurface)
        Spacer(modifier = Modifier.height(16.dp))
        Text(message.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), fontWeight = FontWeight.Black, letterSpacing = 1.sp)
    }
}

@Composable
fun ChapterSongRow(
    index: Int, track: AudioTrack, isCurrentTrack: Boolean, isPlaying: Boolean, isEditMode: Boolean,
    onClick: () -> Unit, onOptionsClick: () -> Unit, modifier: Modifier = Modifier
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(if (isCurrentTrack) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else Color.Transparent, RoundedCornerShape(12.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedVisibility(visible = isEditMode) {
            Icon(Icons.Default.DragHandle, "Reorder", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), modifier = modifier.padding(end = 16.dp).size(28.dp))
        }

        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            if (isCurrentTrack && isPlaying) {
                Icon(WitcherIcons.Play, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            } else {
                Text(text = "${index + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (isCurrentTrack) FontWeight.Bold else FontWeight.Medium, color = if (isCurrentTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        AnimatedVisibility(visible = !isEditMode) {
            IconButton(onClick = onOptionsClick) { Icon(Icons.Default.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)) }
        }
    }
}
