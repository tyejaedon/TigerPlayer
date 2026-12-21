package com.tigerplayer.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.tigerplayer.R
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.model.Playlist
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.aardBlue
import com.tigerplayer.ui.theme.elevatedSurface
import com.tigerplayer.ui.theme.glassEffect
import com.tigerplayer.ui.theme.igniRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(
    track: AudioTrack,
    playlists: List<Playlist>,
    iconTintOverride: Color? = null,
    showPlayNext: Boolean = true,
    showAddToQueue: Boolean = true,
    showGoToAlbum: Boolean = true,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit = {},
    onAddToPlaylist: (Long) -> Unit,
    onGoToAlbum: (String) -> Unit,
    onToggleLike: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onOpenQueue: (() -> Unit)? = null,
    onOpenPlaybackSpeed: (() -> Unit)? = null,
    onOpenSleepTimer: (() -> Unit)? = null,
    onOpenPlaybackSettings: (() -> Unit)? = null,
    onEditTags: (() -> Unit)? = null,
    onQueueAdded: (AudioTrack) -> Unit = {},
    onPlaylistAdded: (AudioTrack, Playlist) -> Unit = { _, _ -> }
) {
    var showPlaylistSelector by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.7f),
        dragHandle = {
            Box(
                Modifier
                    .padding(vertical = 12.dp)
                    .size(36.dp, 4.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f), CircleShape)
            )
        }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, bottom = 12.dp)
                .glassEffect(RoundedCornerShape(32.dp), isOpaque = true),
            color = MaterialTheme.elevatedSurface.copy(alpha = 0.72f),
            shape = RoundedCornerShape(32.dp),
            border = BorderStroke(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f),
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        Color.Transparent
                    )
                )
            ),
            tonalElevation = 2.dp,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    AsyncImage(
                        model = track.artworkUri,
                        contentDescription = null,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop,
                        fallback = painterResource(R.drawable.ic_tiger_logo)
                    )
                    Column(modifier = Modifier.padding(start = 16.dp)) {
                        Text(
                            text = track.title,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist.uppercase(),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (onToggleLike != null) {
                        SheetActionRow(
                            icon = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            text = if (track.isLiked) "Remove from Favorites" else "Add to Favorites",
                            accentColor = MaterialTheme.igniRed,
                            iconTintOverride = if (track.isLiked) MaterialTheme.igniRed else iconTintOverride
                        ) {
                            onToggleLike()
                            onDismiss()
                        }
                    }

                    if (showPlayNext) {
                        SheetActionRow(
                            icon = WitcherIcons.Play,
                            text = "Play Next",
                            accentColor = MaterialTheme.aardBlue,
                            iconTintOverride = iconTintOverride
                        ) {
                            onPlayNext()
                            onDismiss()
                        }
                    }

                    if (showAddToQueue) {
                        SheetActionRow(
                            icon = WitcherIcons.Playlist,
                            text = "Add to Queue",
                            accentColor = MaterialTheme.aardBlue,
                            iconTintOverride = iconTintOverride
                        ) {
                            onAddToQueue()
                            onQueueAdded(track)
                            onDismiss()
                        }
                    }

                    SheetActionRow(
                        icon = WitcherIcons.Add,
                        text = "Add to Playlist",
                        accentColor = MaterialTheme.aardBlue,
                        iconTintOverride = iconTintOverride
                    ) {
                        showPlaylistSelector = true
                    }

                    if (showGoToAlbum && track.album.isNotBlank() && !track.album.contains("Unknown", ignoreCase = true)) {
                        SheetActionRow(
                            icon = WitcherIcons.Album,
                            text = "Go to Album",
                            accentColor = MaterialTheme.igniRed,
                            iconTintOverride = iconTintOverride
                        ) {
                            onGoToAlbum(track.album)
                            onDismiss()
                        }
                    }

                    if (onOpenQueue != null) {
                        SheetActionRow(
                            icon = Icons.AutoMirrored.Rounded.QueueMusic,
                            text = "Open Queue",
                            accentColor = MaterialTheme.aardBlue,
                            iconTintOverride = iconTintOverride
                        ) {
                            onDismiss()
                            onOpenQueue()
                        }
                    }

                    if (onOpenPlaybackSpeed != null) {
                        SheetActionRow(
                            icon = Icons.Rounded.Speed,
                            text = "Playback Speed",
                            accentColor = MaterialTheme.aardBlue,
                            iconTintOverride = iconTintOverride
                        ) {
                            onDismiss()
                            onOpenPlaybackSpeed()
                        }
                    }

                    if (onOpenSleepTimer != null) {
                        SheetActionRow(
                            icon = Icons.Rounded.Bedtime,
                            text = "Sleep Timer",
                            accentColor = Color(0xFFFFD54F),
                            iconTintOverride = iconTintOverride
                        ) {
                            onDismiss()
                            onOpenSleepTimer()
                        }
                    }

                    if (onOpenPlaybackSettings != null) {
                        SheetActionRow(
                            icon = Icons.Rounded.Settings,
                            text = "Playback Settings",
                            accentColor = MaterialTheme.aardBlue,
                            iconTintOverride = iconTintOverride
                        ) {
                            onDismiss()
                            onOpenPlaybackSettings()
                        }
                    }

                    if (track.isLocal && !track.isRemote && onEditTags != null) {
                        SheetActionRow(
                            icon = Icons.Rounded.Edit,
                            text = "Edit Tags",
                            accentColor = MaterialTheme.aardBlue,
                            iconTintOverride = iconTintOverride
                        ) {
                            onDismiss()
                            onEditTags()
                        }
                    }

                    if (onRemoveFromPlaylist != null) {
                        SheetActionRow(
                            icon = Icons.Rounded.DeleteOutline,
                            text = "Remove from Playlist",
                            accentColor = MaterialTheme.igniRed,
                            iconTintOverride = iconTintOverride
                        ) {
                            onRemoveFromPlaylist()
                            onDismiss()
                        }
                    }
                }
            }
        }
    }

    if (showPlaylistSelector) {
        Dialog(onDismissRequest = { showPlaylistSelector = false }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .fillMaxHeight(0.55f)
                    .glassEffect(MaterialTheme.shapes.extraLarge, isOpaque = true),
                color = Color.Transparent,
                shape = MaterialTheme.shapes.extraLarge,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SELECT COLLECTION",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp
                        )
                        IconButton(onClick = { showPlaylistSelector = false }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                            )
                        }
                    }

                    if (playlists.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "No playlists yet.",
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                            )
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(playlists, key = { it.id }) { playlist ->
                                PlaylistSelectionRow(
                                    playlist = playlist,
                                    iconTintOverride = iconTintOverride
                                ) {
                                    onAddToPlaylist(playlist.id)
                                    onPlaylistAdded(track, playlist)
                                    showPlaylistSelector = false
                                    onDismiss()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable
private fun SheetActionRow(
    icon: ImageVector,
    text: String,
    accentColor: Color,
    iconTintOverride: Color? = null,
    onClick: () -> Unit
) {
    val iconTint = iconTintOverride ?: accentColor

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The Icon Orb
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(accentColor.copy(alpha = 0.15f), CircleShape)
                .border(1.dp, accentColor.copy(alpha = 0.2f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = text,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PlaylistSelectionRow(
    playlist: Playlist,
    iconTintOverride: Color? = null,
    onClick: () -> Unit
) {
    val iconTint = iconTintOverride ?: MaterialTheme.aardBlue

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(WitcherIcons.Playlist, null, tint = iconTint)
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

