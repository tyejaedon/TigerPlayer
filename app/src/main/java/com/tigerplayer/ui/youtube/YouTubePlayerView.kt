package com.tigerplayer.ui.youtube

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

@Composable
fun YouTubePlayerView(
    videoId: String,
    modifier: Modifier = Modifier,
    autoPlay: Boolean = true
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestVideoId by rememberUpdatedState(videoId)
    val latestAutoPlay by rememberUpdatedState(autoPlay)
    var playerRef by remember { mutableStateOf<YouTubePlayer?>(null) }
    var viewRef by remember { mutableStateOf<YouTubePlayerView?>(null) }

    LaunchedEffect(playerRef, videoId, autoPlay) {
        val player = playerRef ?: return@LaunchedEffect
        if (autoPlay) {
            player.loadVideo(videoId, 0f)
        } else {
            player.cueVideo(videoId, 0f)
        }
    }

    DisposableEffect(lifecycleOwner, viewRef) {
        val view = viewRef
        if (view != null) {
            lifecycleOwner.lifecycle.addObserver(view)
        }
        onDispose {
            if (view != null) {
                lifecycleOwner.lifecycle.removeObserver(view)
                view.release()
            }
            playerRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            YouTubePlayerView(context).apply {
                addYouTubePlayerListener(object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) {
                        playerRef = youTubePlayer
                        if (latestAutoPlay) {
                            youTubePlayer.loadVideo(latestVideoId, 0f)
                        } else {
                            youTubePlayer.cueVideo(latestVideoId, 0f)
                        }
                    }
                })
                viewRef = this
            }
        }
    )
}
