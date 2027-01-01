package com.tigerplayer.ui.cloud

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.data.repository.SpotifyErrorCode
import com.tigerplayer.data.repository.SpotifyPlaybackStatus

private val SpotifyBannerGreen = Color(0xFF1DB954)

/**
 * Shared progress & actionable error banner for Spotify App Remote playback flows (issue #605).
 * Supports both full-width cards (player/browse screens) and compact strips (mini-player/cover).
 */
@Composable
fun SpotifyStatusBanner(
    status: SpotifyPlaybackStatus,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onReauthorize: (() -> Unit)? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    when (status) {
        SpotifyPlaybackStatus.Idle, SpotifyPlaybackStatus.Ready -> Unit

        is SpotifyPlaybackStatus.Connecting, is SpotifyPlaybackStatus.StartingPlayback -> {
            val label = when (status) {
                is SpotifyPlaybackStatus.Connecting -> "Connecting to Spotify…"
                is SpotifyPlaybackStatus.StartingPlayback -> "Starting \"${status.trackTitle}\" on Spotify…"
                else -> ""
            }
            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 4.dp else 8.dp),
                shape = RoundedCornerShape(if (compact) 12.dp else 16.dp),
                color = SpotifyBannerGreen.copy(alpha = 0.14f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(if (compact) 14.dp else 18.dp),
                        strokeWidth = 2.dp,
                        color = SpotifyBannerGreen
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = label,
                        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        is SpotifyPlaybackStatus.Error -> {
            val showReauth = onReauthorize != null && (
                status.code == SpotifyErrorCode.WEB_REAUTH_REQUIRED ||
                    status.code == SpotifyErrorCode.APP_REMOTE_AUTH_REQUIRED
                )
            val showOpenSpotify = status.code == SpotifyErrorCode.APP_NOT_INSTALLED ||
                status.code == SpotifyErrorCode.NOT_LOGGED_IN ||
                status.code == SpotifyErrorCode.OFFLINE_MODE ||
                status.code == SpotifyErrorCode.PREMIUM_REQUIRED ||
                status.code == SpotifyErrorCode.UNSUPPORTED_VERSION

            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 4.dp else 8.dp),
                shape = RoundedCornerShape(if (compact) 14.dp else 18.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                shadowElevation = if (compact) 2.dp else 4.dp
            ) {
                if (compact) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = status.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (showReauth) {
                            TextButton(onClick = { onReauthorize?.invoke() }) {
                                Text("Re-auth", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        } else if (status.canRetry) {
                            TextButton(onClick = onRetry) {
                                Text("Retry", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss Spotify error",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = status.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                if (status.actionHint.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = status.actionHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.82f)
                                    )
                                }
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss Spotify error",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (showReauth || status.canRetry || showOpenSpotify) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (showReauth) {
                                    Button(
                                        onClick = { onReauthorize?.invoke() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ),
                                        modifier = Modifier.height(36.dp)
                                    ) {
                                        Text("Re-authorize", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (status.canRetry) {
                                    Button(
                                        onClick = onRetry,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onErrorContainer,
                                            contentColor = MaterialTheme.colorScheme.errorContainer
                                        ),
                                        modifier = Modifier.height(36.dp)
                                    ) {
                                        Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (showOpenSpotify) {
                                    TextButton(onClick = { openSpotifyApp(context, status.code) }) {
                                        Text(
                                            text = if (status.code == SpotifyErrorCode.APP_NOT_INSTALLED) "Install Spotify" else "Open Spotify",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openSpotifyApp(context: Context, code: SpotifyErrorCode) {
    val packageName = "com.spotify.music"
    val intent = if (code == SpotifyErrorCode.APP_NOT_INSTALLED || code == SpotifyErrorCode.UNSUPPORTED_VERSION) {
        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    } else {
        context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}
