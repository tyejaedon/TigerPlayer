package com.tigerplayer.ui.player

import android.annotation.SuppressLint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.igniRed
import com.tigerplayer.utils.BluetoothDeviceInfo

@SuppressLint("DefaultLocale")
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackInfoCard(
    track: AudioTrack,
    textColor: Color,
    secondaryTextColor: Color,
    showTechnicalInfo: Boolean,
    bluetoothDevice: BluetoothDeviceInfo = BluetoothDeviceInfo(),
    signalPathState: com.tigerplayer.engine.SignalPathState = com.tigerplayer.engine.SignalPathState(),
    onToggleTechInfo: (Boolean) -> Unit,
    onToggleLike: () -> Unit,
    playbackSpeed: Float = 1f,
    pitchRatio: Float = 1f,
    onSpeedChangeFinished: (Float) -> Unit = {},
    onPitchChangeFinished: (Float) -> Unit = {}
) {
    var showPlaybackRateDialog by remember { mutableStateOf(false) }
    var showSignalPathSheet by remember { mutableStateOf(false) }
    val signalPathSummary = remember(signalPathState, track, bluetoothDevice) {
        SignalPathFormatter.format(
            state = signalPathState,
            track = track,
            bluetoothDevice = bluetoothDevice
        )
    }

    if (showSignalPathSheet) {
        SignalPathDetailSheet(
            summary = signalPathSummary,
            onDismiss = { showSignalPathSheet = false }
        )
    }

    if (showPlaybackRateDialog) {
        PlaybackRateDialog(
            initialSpeed = playbackSpeed,
            initialPitchRatio = pitchRatio,
            onDismissRequest = { showPlaybackRateDialog = false },
            onSpeedChangeFinished = onSpeedChangeFinished,
            onPitchChangeFinished = onPitchChangeFinished
        )
    }
    if (showTechnicalInfo) {
        AlertDialog(
            onDismissRequest = { onToggleTechInfo(false) },
            confirmButton = {
                TextButton(onClick = { onToggleTechInfo(false) }) {
                    Text("CLOSE", color = MaterialTheme.igniRed, fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Text(
                    "TECHNICAL SPECIFICATIONS",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Black
                )
            },
            text = {
                val dialogTextColor = MaterialTheme.colorScheme.onSurface
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TechRow("Path", track.path ?: "Unknown", dialogTextColor)
                    TechRow("Sample Rate", "${track.sampleRate} Hz", dialogTextColor)
                    TechRow("Bitrate", "${track.bitrate / 1000} kbps", dialogTextColor)
                    TechRow("Format", track.mimeType, dialogTextColor)

                    if (bluetoothDevice.isConnected) {
                        HorizontalDivider(
                            Modifier,
                            DividerDefaults.Thickness,
                            color = dialogTextColor.copy(alpha = 0.1f)
                        )
                        TechRow("Output Device", bluetoothDevice.name, TigerCyberCyan)
                        TechRow("Audio Codec", bluetoothDevice.codec, TigerCyberCyan)
                        TechRow("Battery", if (bluetoothDevice.batteryLevel >= 0) "${bluetoothDevice.batteryLevel}%" else "Unknown", TigerCyberCyan)
                        val totalSecs = bluetoothDevice.listeningTimeMs / 1000
                        val hours = totalSecs / 3600
                        val minutes = (totalSecs % 3600) / 60
                        val seconds = totalSecs % 60
                        TechRow("Total Listening Time", String.format("%02d:%02d:%02d", hours, minutes, seconds), TigerCyberCyan)
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp)
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.18f),
        tonalElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {



                Column(modifier = Modifier.weight(1f,true)) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(
                            iterations = Int.MAX_VALUE,
                            velocity = 40.dp
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    if (track.album.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = track.album,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    }
                }

                IconButton(
                    onClick = { onToggleTechInfo(true) },
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Audio details",
                        tint = Color.White
                    )
                }

                IconButton(
                    onClick = { showPlaybackRateDialog = true },
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = WitcherIcons.Speed,
                        contentDescription = "Adjust playback speed and pitch",
                        tint = Color.White
                    )
                }

                val scale by animateFloatAsState(
                    targetValue = if (track.isLiked) 1.15f else 1f,
                    animationSpec = spring(
                        dampingRatio = 0.5f,
                        stiffness = 400f
                    ),
                    label = "likeScale"
                )

                IconButton(
                    onClick = onToggleLike,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (track.isLiked) "Unlike song" else "Like song",
                        tint = if(track.isLiked) Color.Red else Color.White,
                        modifier = Modifier.scale(scale)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            SignalPathBadge(
                summary = signalPathSummary,
                onClick = { showSignalPathSheet = true }
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val format = track.mimeType.substringAfter("/").uppercase()

                MetadataBadge(
                    text = if (track.mimeType.contains("flac")) "HI-RES" else format,
                    isHighlight = track.mimeType.contains("flac"),
                    textColor = Color.White,
                    onLongClick = { onToggleTechInfo(true) }
                )

                if (track.bitrate > 0) {
                    MetadataBadge(
                        text = "${track.bitrate / 1000} KBPS",
                        textColor = Color.White,
                        onLongClick = { onToggleTechInfo(true) }
                    )
                }

                track.year?.let {
                    MetadataBadge(
                        text = it,
                        textColor = Color.White,
                        onLongClick = { onToggleTechInfo(true) }
                    )
                }

                if (bluetoothDevice.isConnected) {
                    MetadataBadge(
                        text = bluetoothDevice.name.uppercase(),
                        isHighlight = true,
                        highlightColor = TigerCyberCyan,
                        textColor = Color.Black,
                        onLongClick = { onToggleTechInfo(true) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TechRow(label: String, value: String, textColor: Color) {
    Column {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.5f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = textColor, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MetadataBadge(
    text: String,
    isHighlight: Boolean = false,
    highlightColor: Color = MaterialTheme.igniRed,
    textColor: Color,
    onLongClick: () -> Unit = {}
) {
    Surface(
        color = Color.Transparent,
        shape = CircleShape,
        modifier = Modifier
            .combinedClickable(onClick = { }, onLongClick = onLongClick)
            .background(
                Brush.linearGradient(
                    listOf(
                        if (isHighlight) highlightColor.copy(0.25f) else Color.White.copy(0.15f),
                        if (isHighlight) highlightColor.copy(0.1f) else Color.White.copy(0.05f)
                    )
                ),
                CircleShape
            )
            .border(
                0.5.dp,
                Brush.linearGradient(
                    listOf(
                        if (isHighlight) highlightColor.copy(0.5f) else Color.White.copy(0.3f),
                        Color.Transparent
                    )
                ),
                CircleShape
            ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (isHighlight) highlightColor else textColor,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}
