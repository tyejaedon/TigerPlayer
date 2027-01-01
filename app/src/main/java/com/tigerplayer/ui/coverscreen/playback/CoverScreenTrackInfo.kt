package com.tigerplayer.ui.coverscreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Bedtime
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import com.tigerplayer.R
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.model.Lyrics
import com.tigerplayer.data.model.Playlist
import com.tigerplayer.engine.SleepTimerMode
import com.tigerplayer.engine.SleepTimerState
import com.tigerplayer.ui.player.LyricsDisplay
import com.tigerplayer.ui.player.PlaybackRateDialog
import com.tigerplayer.ui.player.SleepTimerSheet
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.TigerNeonRed
import com.tigerplayer.ui.theme.glassEffect
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Calculates the minimum vertical height required to comfortably display at least one full line
 * of synced lyrics in [LyricsDisplay] without visual or glyph clipping.
 *
 * In [LyricsDisplay], an active lyric line is styled with 24sp bold font, scaled by 1.1x via graphicsLayer,
 * and padded with 24dp vertical padding (12dp top and bottom). With viewport centering
 * (`contentPadding = maxHeight / 2`), the container must be at least as tall as the scaled text line plus
 * vertical padding and ascender/descender clearance, scaling proportionally with [fontScale].
 */
internal fun calculateCoverLyricsMinLineHeight(fontScale: Float): Dp {
    val effectiveScale = fontScale.coerceAtLeast(0.85f)
    // 40sp nominal scaled line height (36sp headline lineHeight * 1.1x active factor) * fontScale
    // + 24dp inner text vertical padding + 16dp outer clearance buffer for ascenders/descenders
    return (40.dp * effectiveScale) + 40.dp
}

/**
 * Calculates adaptive visual dimensions for the lyrics container in cover-screen and flex-mode layouts.
 *
 * Prevents hard-clipping of lyrics (issue #252) while ensuring that downstream widgets
 * remain visible and are never pushed off screen.
 *
 * Adapts dynamically across font scales (e.g. 1.0x, 1.25x, 1.5x) and screen heights (e.g. 343dp Razr 2022,
 * 400dp Galaxy Z Flip, 413dp Razr+, and flex mode split displays).
 */
internal fun calculateCoverLyricsBoxHeight(
    screenHeightDp: Dp,
    fontScale: Float = 1.0f,
    isLarge: Boolean = false,
    statsVisible: Boolean = true
): Dp {
    val minLineHeight = calculateCoverLyricsMinLineHeight(fontScale)

    if (!statsVisible) {
        return if (isLarge) {
            maxOf(180.dp, minLineHeight)
        } else {
            maxOf(130.dp, minLineHeight)
        }
    }

    if (isLarge) {
        val flexTarget = if (screenHeightDp > 0.dp && screenHeightDp != Dp.Infinity) {
            (screenHeightDp * 0.16f).coerceIn(120.dp, 160.dp)
        } else {
            130.dp
        }
        return maxOf(minLineHeight, flexTarget)
    }

    val effectiveHeight = if (screenHeightDp > 0.dp && screenHeightDp != Dp.Infinity) screenHeightDp else 390.dp
    val extraHeight = (effectiveHeight - 360.dp).coerceAtLeast(0.dp)
    val adaptiveHeight = minLineHeight + (extraHeight * 0.25f)
    return adaptiveHeight.coerceAtMost(120.dp).coerceAtLeast(minLineHeight)
}

/**
 * Calculates adaptive visual dimensions for album artwork in the cover-screen viewport.
 *
 * Expands cover art prominence on compact outer displays (e.g. Motorola Razr, Samsung Galaxy Z Flip)
 * and flex-mode split views, providing an immersive, high-visibility square artwork presentation
 * while maintaining proper clearance for controls and waveforms.
 */
internal fun calculateCoverArtSize(
    screenHeightDp: Dp,
    isLarge: Boolean = false
): Dp {
    if (isLarge) {
        val flexTarget = if (screenHeightDp > 0.dp && screenHeightDp != Dp.Infinity) {
            (screenHeightDp * 0.45f).coerceIn(160.dp, 220.dp)
        } else {
            190.dp
        }
        return flexTarget
    }

    val effectiveHeight = if (screenHeightDp > 0.dp && screenHeightDp != Dp.Infinity) screenHeightDp else 380.dp
    return (effectiveHeight * 0.48f).coerceIn(150.dp, 220.dp)
}

internal const val COVER_MEDIA_CYCLE_PAGE_COUNT = 2

/**
 * View cycle targets for the swipable media area in [CoverScreenTrackDashboard]:
 * Dot 1 (index 0) = Album artwork
 * Dot 2 (index 1) = Synced lyrics (LyricsDisplay)
 */
@Composable
internal fun CoverScreenMediaCycleViewport(
    currentViewIndex: Int,
    onViewIndexChanged: (Int) -> Unit,
    track: AudioTrack?,
    lyrics: Lyrics,
    currentPosition: Long,
    isLarge: Boolean,
    minLineHeight: Dp,
    targetHeight: Dp,
    targetArtHeight: Dp = targetHeight,
    onToggleVortexImmersive: () -> Unit = {},
    onDoubleTapAlbumArt: () -> Unit = {},
    onDoubleTapLyrics: () -> Unit = {},
    onSeek: ((Long) -> Unit)? = null,
    manualOffsetMs: Long = 0L,
    onOffsetAdjust: ((Long) -> Unit)? = null,
    onOffsetReset: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var totalDragX by remember { mutableFloatStateOf(0f) }
    val swipeThresholdPx = with(LocalDensity.current) { 36.dp.toPx() }

    val effectiveTargetHeight = if (currentViewIndex == 0) targetArtHeight else targetHeight
    val animatedViewportHeight by animateDpAsState(
        targetValue = effectiveTargetHeight,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "CoverViewportHeight"
    )

    Box(
        modifier = modifier
            .fillMaxWidth(if (isLarge) 0.85f else 0.94f)
            .height(animatedViewportHeight)
            .testTag(CoverScreenTestTags.LYRICS_CONTAINER)
            .pointerInput(currentViewIndex) {
                detectHorizontalDragGestures(
                    onDragStart = { totalDragX = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        totalDragX += dragAmount
                    },
                    onDragEnd = {
                        if (totalDragX < -swipeThresholdPx) {
                            // Swiped Left: advance view (0 -> 1)
                            onViewIndexChanged((currentViewIndex + 1).coerceAtMost(COVER_MEDIA_CYCLE_PAGE_COUNT - 1))
                        } else if (totalDragX > swipeThresholdPx) {
                            // Swiped Right: previous view (1 -> 0)
                            onViewIndexChanged((currentViewIndex - 1).coerceAtLeast(0))
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = currentViewIndex,
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally(
                    animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
                ) { it * direction } + fadeIn(
                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                ) + scaleIn(
                    initialScale = 0.94f,
                    animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
                )) togetherWith (slideOutHorizontally(
                    animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
                ) { -it * direction } + fadeOut(
                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                ) + scaleOut(
                    targetScale = 1.06f,
                    animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
                ))
            },
            label = "CoverMediaCycleAnimation",
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (page) {
                // Dot 1: Album Artwork
                0 -> {
                    var showLikedHeart by remember { mutableStateOf(false) }
                    val heartScale = remember { androidx.compose.animation.core.Animatable(0.4f) }
                    val heartAlpha = remember { androidx.compose.animation.core.Animatable(0f) }
                    val coroutineScope = rememberCoroutineScope()
                    var heartAnimJob by remember { mutableStateOf<Job?>(null) }
                    val isLiked = track?.isLiked == true
                    val currentOnDoubleTapArt by rememberUpdatedState(onDoubleTapAlbumArt)
                    val currentOnToggleImmersive by rememberUpdatedState(onToggleVortexImmersive)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(CoverScreenTestTags.ALBUM_ART_CONTAINER)
                            .pointerInput(track?.id) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        currentOnDoubleTapArt()
                                        heartAnimJob?.cancel()
                                        heartAnimJob = coroutineScope.launch {
                                            showLikedHeart = true
                                            heartScale.snapTo(0.4f)
                                            heartAlpha.snapTo(1f)
                                            launch {
                                                heartScale.animateTo(
                                                    1.3f,
                                                    androidx.compose.animation.core.spring(dampingRatio = 0.5f)
                                                )
                                            }
                                            heartAlpha.animateTo(
                                                0f,
                                                androidx.compose.animation.core.tween(
                                                    durationMillis = 750,
                                                    delayMillis = 150
                                                )
                                            )
                                            showLikedHeart = false
                                        }
                                    },
                                    onLongPress = {
                                        currentOnToggleImmersive()
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = track?.artworkUri,
                            contentDescription = track?.title,
                            contentScale = ContentScale.Crop,
                            fallback = painterResource(R.drawable.ic_tiger_logo),
                            modifier = Modifier
                                .fillMaxHeight(0.98f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .glassEffect(RoundedCornerShape(20.dp))
                        )

                        if (showLikedHeart) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight(0.98f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.Black.copy(alpha = 0.2f))
                                    .testTag(CoverScreenTestTags.LIKE_HEART_OVERLAY),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = stringResource(
                                        if (isLiked) R.string.coverscreen_action_unlike else R.string.coverscreen_action_like
                                    ),
                                    tint = if (isLiked) TigerNeonRed else Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier
                                        .size(64.dp)
                                        .scale(heartScale.value)
                                        .alpha(heartAlpha.value)
                                )
                            }
                        }
                    }
                }
                // Dot 2: Lyrics View
                else -> {
                    val currentOnDoubleTapLyrics by rememberUpdatedState(onDoubleTapLyrics)
                    val currentOnToggleImmersive by rememberUpdatedState(onToggleVortexImmersive)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(20.dp))
                            .glassEffect(RoundedCornerShape(20.dp))
                            .padding(8.dp)
                            .pointerInput(track?.id) {
                                detectTapGestures(
                                    onDoubleTap = { currentOnDoubleTapLyrics() },
                                    onLongPress = { currentOnToggleImmersive() }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        LyricsDisplay(
                            lyrics = lyrics,
                            currentPosition = currentPosition,
                            textColor = Color.White,
                            activeFontSize = if (isLarge) 22.sp else 20.sp,
                            inactiveFontSize = if (isLarge) 18.sp else 16.sp,
                            plainLyricsFontSize = if (isLarge) 20.sp else 18.sp,
                            lineVerticalPadding = if (isLarge) 10.dp else 8.dp,
                            manualOffsetMs = manualOffsetMs,
                            showOffsetControls = onOffsetAdjust != null,
                            onLineClick = onSeek,
                            onOffsetAdjust = onOffsetAdjust,
                            onOffsetReset = onOffsetReset
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CoverScreenTrackDashboard(
    track: AudioTrack?,
    subtitle: String,
    lyrics: Lyrics,
    currentPosition: Long,
    isLarge: Boolean,
    statsVisible: Boolean,
    isVortexImmersive: Boolean = false,
    onToggleVortexImmersive: () -> Unit = {},
    onDoubleTapAlbumArt: () -> Unit = {},
    onToggleLike: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onGoToAlbum: ((String, String?) -> Unit)? = null,
    onOpenQueue: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenPlaybackSettings: () -> Unit = {},
    playlists: List<Playlist> = emptyList(),
    onAddToPlaylist: ((Long) -> Unit)? = null,
    playbackSpeed: Float = 1f,
    pitchRatio: Float = 1f,
    onSpeedChangeFinished: (Float) -> Unit = {},
    onPitchChangeFinished: (Float) -> Unit = {},
    sleepTimerState: SleepTimerState? = null,
    onSetSleepTimerDuration: ((Int) -> Unit)? = null,
    onSetEndOfTrackSleepTimer: (() -> Unit)? = null,
    onSetEndOfQueueSleepTimer: (() -> Unit)? = null,
    onCancelSleepTimer: (() -> Unit)? = null,
    onMediaCyclePositioned: (Rect) -> Unit = {},
    onSeek: ((Long) -> Unit)? = null,
    manualOffsetMs: Long = 0L,
    onOffsetAdjust: ((Long) -> Unit)? = null,
    onOffsetReset: (() -> Unit)? = null,
    signalPathState: com.tigerplayer.engine.SignalPathState = com.tigerplayer.engine.SignalPathState(),
    bluetoothDevice: com.tigerplayer.utils.BluetoothDeviceInfo = com.tigerplayer.utils.BluetoothDeviceInfo(),
    screenHeightDp: Dp = LocalConfiguration.current.screenHeightDp.dp
) {
    val context = LocalContext.current
    val isTight = screenHeightDp > 0.dp && screenHeightDp <= 360.dp
    val spacerHeight = when {
        isLarge -> 10.dp
        isTight -> 4.dp
        else -> 6.dp
    }

    val fontScale = LocalDensity.current.fontScale
    val minLineHeight = calculateCoverLyricsMinLineHeight(fontScale)
    val targetLyricsHeight = calculateCoverLyricsBoxHeight(
        screenHeightDp = screenHeightDp,
        fontScale = fontScale,
        isLarge = isLarge,
        statsVisible = statsVisible
    )
    val targetArtHeight = calculateCoverArtSize(
        screenHeightDp = screenHeightDp,
        isLarge = isLarge
    )
    val targetHeight = maxOf(targetLyricsHeight, targetArtHeight)

    // View index: 0 = Album (dot 1), 1 = Lyrics (dot 2)
    var currentViewIndex by remember { mutableIntStateOf(0) }

    var showOptionsSheet by remember { mutableStateOf(false) }
    var showPlaybackRateDialog by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showPlaylistSelector by remember { mutableStateOf(false) }
    var showTagEditor by remember { mutableStateOf(false) }
    var showTechSpecsDialog by remember { mutableStateOf(false) }
    var showSignalPathSheet by remember { mutableStateOf(false) }
    val signalPathSummary = remember(signalPathState, track, bluetoothDevice) {
        com.tigerplayer.ui.player.SignalPathFormatter.format(
            state = signalPathState,
            track = track,
            bluetoothDevice = bluetoothDevice
        )
    }

    if (showSignalPathSheet) {
        com.tigerplayer.ui.player.SignalPathDetailSheet(
            summary = signalPathSummary,
            onDismiss = { showSignalPathSheet = false },
            compact = true
        )
    }

    val effectiveToggleLike: () -> Unit = onToggleLike ?: onDoubleTapAlbumArt

    if (showOptionsSheet && track != null) {
        CoverScreenPlayerOptionsSheet(
            track = track,
            playbackSpeed = playbackSpeed,
            sleepTimerState = sleepTimerState,
            onDismiss = { showOptionsSheet = false },
            onToggleLike = effectiveToggleLike,
            onAddToQueue = if (onAddToQueue != null) ({
                onAddToQueue()
                Toast.makeText(context, "${track.title} added to queue", Toast.LENGTH_SHORT).show()
            }) else null,
            onShowPlaylistSelector = { showPlaylistSelector = true },
            onGoToAlbum = if (onGoToAlbum != null && track.album.isNotBlank() && !track.album.contains("Unknown", ignoreCase = true)) {
                { onGoToAlbum(track.album, track.artist) }
            } else null,
            onEditTags = if (track.isLocal && !track.isRemote) ({ showTagEditor = true }) else null,
            onOpenQueue = onOpenQueue,
            onOpenPlaybackSpeed = { showPlaybackRateDialog = true },
            onOpenSleepTimer = { showSleepTimerSheet = true },
            onOpenPlaybackSettings = onOpenPlaybackSettings,
            onOpenTechSpecs = { showTechSpecsDialog = true }
        )
    }

    if (showTechSpecsDialog && track != null) {
        AlertDialog(
            onDismissRequest = { showTechSpecsDialog = false },
            modifier = Modifier.testTag(CoverScreenTestTags.TRACK_TECH_SPECS_DIALOG),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "TECHNICAL SPECIFICATIONS",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Black
                )
            },
            text = {
                val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                val valueColor = MaterialTheme.colorScheme.onSurface
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    @Composable
                    fun SpecRow(label: String, value: String) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = labelColor, fontWeight = FontWeight.Bold)
                            Text(value, style = MaterialTheme.typography.bodySmall, color = valueColor)
                        }
                    }
                    SpecRow("Path", track.path ?: "Stream / Unknown")
                    SpecRow("Sample Rate", if (track.sampleRate > 0) "${track.sampleRate} Hz" else "Unknown")
                    SpecRow("Bitrate", if (track.bitrate > 0) "${track.bitrate / 1000} kbps" else "Unknown")
                    SpecRow("Format", track.mimeType.ifBlank { "Unknown" })
                }
            },
            confirmButton = {
                TextButton(onClick = { showTechSpecsDialog = false }) {
                    Text("CLOSE", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (showTagEditor && track != null && track.isLocal && !track.isRemote) {
        com.tigerplayer.ui.library.TagEditorSheet(
            tracks = listOf(track),
            isCoverScreen = true,
            onDismiss = { showTagEditor = false }
        )
    }

    CoverScreenTrackActionDialogs(
        showPlaybackRateDialog = showPlaybackRateDialog,
        showSleepTimerSheet = showSleepTimerSheet,
        showPlaylistSelector = showPlaylistSelector,
        playbackSpeed = playbackSpeed,
        pitchRatio = pitchRatio,
        sleepTimerState = sleepTimerState,
        playlists = playlists,
        onDismissPlaybackRateDialog = { showPlaybackRateDialog = false },
        onDismissSleepTimerSheet = { showSleepTimerSheet = false },
        onDismissPlaylistSelector = { showPlaylistSelector = false },
        onSpeedChangeFinished = onSpeedChangeFinished,
        onPitchChangeFinished = onPitchChangeFinished,
        onSetSleepTimerDuration = onSetSleepTimerDuration,
        onSetEndOfTrackSleepTimer = onSetEndOfTrackSleepTimer,
        onSetEndOfQueueSleepTimer = onSetEndOfQueueSleepTimer,
        onCancelSleepTimer = onCancelSleepTimer,
        onAddToPlaylist = onAddToPlaylist
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Spacer(modifier = Modifier.height(spacerHeight))

        CoverScreenTrackHeader(
            track = track,
            isLarge = isLarge,
            isVortexImmersive = isVortexImmersive,
            currentViewIndex = currentViewIndex,
            onViewIndexChanged = { currentViewIndex = it },
            onShowOptions = { showOptionsSheet = true },
            onToggleLike = effectiveToggleLike,
            onOpenLibrary = onOpenLibrary
        )

        if (!isVortexImmersive) {
            Spacer(modifier = Modifier.height(spacerHeight))

            CoverScreenMediaCycleViewport(
                currentViewIndex = currentViewIndex,
                onViewIndexChanged = { currentViewIndex = it },
                track = track,
                lyrics = lyrics,
                currentPosition = currentPosition,
                isLarge = isLarge,
                minLineHeight = minLineHeight,
                targetHeight = targetHeight,
                targetArtHeight = targetHeight,
                onToggleVortexImmersive = onToggleVortexImmersive,
                onDoubleTapAlbumArt = effectiveToggleLike,
                onDoubleTapLyrics = effectiveToggleLike,
                onSeek = onSeek,
                manualOffsetMs = manualOffsetMs,
                onOffsetAdjust = onOffsetAdjust,
                onOffsetReset = onOffsetReset,
                modifier = Modifier.onGloballyPositioned {
                    onMediaCyclePositioned(it.boundsInRoot())
                }
            )

            Spacer(modifier = Modifier.height(if (isTight) 2.dp else 4.dp))

            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.72f),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(if (isTight) 2.dp else 4.dp))

            com.tigerplayer.ui.player.SignalPathBadge(
                summary = signalPathSummary,
                onClick = { showSignalPathSheet = true },
                compact = true
            )
        }
    }
}

@Composable
internal fun CoverScreenTrackHeader(
    track: AudioTrack?,
    isLarge: Boolean,
    isVortexImmersive: Boolean,
    currentViewIndex: Int,
    onViewIndexChanged: (Int) -> Unit,
    onShowOptions: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val likeLabel = stringResource(R.string.coverscreen_action_like)
    val unlikeLabel = stringResource(R.string.coverscreen_action_unlike)
    val isLiked = track?.isLiked == true

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (!isVortexImmersive) {
            IconButton(
                onClick = onShowOptions,
                enabled = track != null,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag(CoverScreenTestTags.TRACK_OPTIONS_OPEN)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (track != null) 0.10f else 0.04f))
                        .border(
                            width = 0.75.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (track != null) 0.30f else 0.10f),
                                    Color.White.copy(alpha = 0.08f)
                                )
                            ),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Track options",
                        tint = Color.White.copy(alpha = if (track != null) 0.94f else 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.size(36.dp))
        }

        CoverScreenTrackMetadataArea(
            track = track,
            isLarge = isLarge,
            isVortexImmersive = isVortexImmersive,
            currentViewIndex = currentViewIndex,
            onViewIndexChanged = onViewIndexChanged,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
        )

        if (!isVortexImmersive) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleLike,
                    enabled = track != null,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .minimumInteractiveComponentSize()
                        .semantics {
                            stateDescription = if (isLiked) "Liked" else "Not liked"
                        }
                        .testTag(CoverScreenTestTags.TRACK_LIKE_BUTTON)
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (isLiked) unlikeLabel else likeLabel,
                        tint = if (isLiked) TigerNeonRed else Color.White.copy(alpha = if (track != null) 0.85f else 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onOpenLibrary,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag(CoverScreenTestTags.LIBRARY_OPEN)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LibraryMusic,
                        contentDescription = stringResource(R.string.coverscreen_action_library),
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.size(36.dp))
        }
    }
}

private val GlassSheetShape = RoundedCornerShape(26.dp)
private val GlassCardBaseColor = Color(0xFF10131C).copy(alpha = 0.80f)
private val GlassCardSheenBrush = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.14f),
        Color.White.copy(alpha = 0.05f),
        Color.Transparent,
        Color.Black.copy(alpha = 0.18f)
    )
)
private val GlassCardRimBrush = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.40f),
        Color.White.copy(alpha = 0.16f),
        Color.White.copy(alpha = 0.05f)
    )
)

internal fun formatPlaybackSpeedBadge(speed: Float): String {
    val safeSpeed = if (speed.isFinite() && speed > 0f) speed else 1f
    val numeric = if (kotlin.math.abs(safeSpeed - safeSpeed.toInt()) < 0.01f) {
        String.format(Locale.US, "%.1f", safeSpeed)
    } else {
        String.format(Locale.US, "%.2f", safeSpeed).trimEnd('0').trimEnd('.')
    }
    return "${numeric}×"
}

internal fun formatSleepTimerBadge(state: SleepTimerState?): String? {
    if (state == null || state.mode == SleepTimerMode.OFF) return null
    return when (state.mode) {
        SleepTimerMode.DURATION -> {
            val mins = ((state.remainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
            "${mins}m"
        }
        SleepTimerMode.END_OF_TRACK -> "Track"
        SleepTimerMode.END_OF_QUEUE -> "Queue"
        SleepTimerMode.OFF -> null
    }
}

@Composable
internal fun CoverScreenPlayerOptionsSheet(
    track: AudioTrack,
    playbackSpeed: Float = 1f,
    sleepTimerState: SleepTimerState? = null,
    onDismiss: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToQueue: (() -> Unit)? = null,
    onShowPlaylistSelector: () -> Unit,
    onGoToAlbum: (() -> Unit)? = null,
    onEditTags: (() -> Unit)? = null,
    onOpenQueue: () -> Unit,
    onOpenPlaybackSpeed: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenPlaybackSettings: () -> Unit,
    onOpenTechSpecs: (() -> Unit)? = null
) {
    val isLiked = track.isLiked
    val speedBadge = remember(playbackSpeed) { formatPlaybackSpeedBadge(playbackSpeed) }
    val sleepBadge = remember(sleepTimerState) { formatSleepTimerBadge(sleepTimerState) }
    val isSpeedCustom = kotlin.math.abs(playbackSpeed - 1f) > 0.01f

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // Apply live GPU blur strictly behind the dialog window on Android 12+
        // so foreground glass edges, icons, and text stay 100% razor-sharp.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (dialogWindow != null) {
                runCatching {
                    dialogWindow.setDimAmount(0.46f)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                        dialogWindow.attributes = dialogWindow.attributes.apply {
                            blurBehindRadius = 32
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .clip(GlassSheetShape)
                    .background(GlassCardBaseColor)
                    .background(GlassCardSheenBrush)
                    .border(width = 1.dp, brush = GlassCardRimBrush, shape = GlassSheetShape)
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) }
                    .testTag(CoverScreenTestTags.PLAYER_OPTIONS_SHEET),
                shape = GlassSheetShape,
                color = Color.Transparent,
                contentColor = Color.White,
                shadowElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    // Subtle glass grabber pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 10.dp)
                            .size(width = 36.dp, height = 3.5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )

                    // Track Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = track.artworkUri,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            fallback = painterResource(R.drawable.ic_tiger_logo),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(0.75.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(12.dp))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = Color.White,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist.uppercase(LocalConfiguration.current.locales[0]),
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag(CoverScreenTestTags.PLAYER_OPTIONS_CLOSE)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close options",
                                    tint = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.12f)
                    )

                    GlassSectionLabel(text = "TRACK")

                    GlassOptionRow(
                        icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        label = if (isLiked) "Remove from Favorites" else "Add to Favorites",
                        accentColor = if (isLiked) TigerNeonRed else Color.White,
                        iconTint = if (isLiked) TigerNeonRed else Color.White.copy(alpha = 0.94f),
                        testTag = CoverScreenTestTags.TRACK_MENU_TOGGLE_LIKE,
                        onClick = {
                            onToggleLike()
                            onDismiss()
                        }
                    )

                    if (onAddToQueue != null) {
                        GlassOptionRow(
                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                            label = "Add to Queue",
                            accentColor = TigerCyberCyan,
                            testTag = CoverScreenTestTags.TRACK_MENU_ADD_QUEUE,
                            onClick = {
                                onAddToQueue()
                                onDismiss()
                            }
                        )
                    }

                    GlassOptionRow(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        label = "Add to Playlist",
                        accentColor = TigerNeonOrange,
                        testTag = CoverScreenTestTags.TRACK_MENU_ADD_PLAYLIST,
                        onClick = {
                            onDismiss()
                            onShowPlaylistSelector()
                        }
                    )

                    if (onGoToAlbum != null) {
                        GlassOptionRow(
                            icon = Icons.Filled.LibraryMusic,
                            label = "Go to Album",
                            accentColor = TigerNeonRed,
                            testTag = CoverScreenTestTags.TRACK_MENU_GO_ALBUM,
                            onClick = {
                                onDismiss()
                                onGoToAlbum()
                            }
                        )
                    }

                    if (onEditTags != null) {
                        GlassOptionRow(
                            icon = Icons.Rounded.Edit,
                            label = "Edit Tags",
                            accentColor = TigerCyberCyan,
                            testTag = CoverScreenTestTags.TRACK_MENU_EDIT_TAGS,
                            onClick = {
                                onDismiss()
                                onEditTags()
                            }
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.12f)
                    )

                    GlassSectionLabel(text = "PLAYER")

                    GlassOptionRow(
                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                        label = "Open Queue",
                        accentColor = Color.White,
                        iconTint = Color.White.copy(alpha = 0.94f),
                        testTag = CoverScreenTestTags.TRACK_MENU_OPEN_QUEUE,
                        onClick = {
                            onDismiss()
                            onOpenQueue()
                        }
                    )

                    GlassOptionRow(
                        icon = Icons.Rounded.Speed,
                        label = "Playback Speed",
                        accentColor = TigerCyberCyan,
                        badgeText = speedBadge,
                        badgeHighlight = isSpeedCustom,
                        testTag = CoverScreenTestTags.TRACK_MENU_PLAYBACK_SPEED,
                        onClick = {
                            onDismiss()
                            onOpenPlaybackSpeed()
                        }
                    )

                    GlassOptionRow(
                        icon = Icons.Rounded.Bedtime,
                        label = "Sleep Timer",
                        accentColor = Color(0xFFFFD54F),
                        badgeText = sleepBadge,
                        badgeHighlight = sleepBadge != null,
                        testTag = CoverScreenTestTags.TRACK_MENU_SLEEP_TIMER,
                        onClick = {
                            onDismiss()
                            onOpenSleepTimer()
                        }
                    )

                    if (onOpenTechSpecs != null) {
                        GlassOptionRow(
                            icon = Icons.Rounded.Info,
                            label = "Technical Specs",
                            accentColor = TigerCyberCyan,
                            badgeText = if (track.bitrate > 0) "${track.bitrate / 1000}k" else null,
                            testTag = CoverScreenTestTags.TRACK_MENU_TECH_SPECS,
                            onClick = {
                                onDismiss()
                                onOpenTechSpecs()
                            }
                        )
                    }

                    GlassOptionRow(
                        icon = Icons.Rounded.Settings,
                        label = "Playback Settings",
                        accentColor = Color.White,
                        iconTint = Color.White.copy(alpha = 0.92f),
                        testTag = CoverScreenTestTags.TRACK_MENU_SETTINGS,
                        onClick = {
                            onDismiss()
                            onOpenPlaybackSettings()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassSectionLabel(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.52f),
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(start = 6.dp, bottom = 4.dp, top = 2.dp)
    )
}

@Composable
private fun GlassOptionRow(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    iconTint: Color = accentColor,
    badgeText: String? = null,
    badgeHighlight: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.16f))
                .border(0.75.dp, accentColor.copy(alpha = 0.34f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.96f),
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeText != null) {
            Spacer(modifier = Modifier.width(8.dp))
            val badgeAccent = if (badgeHighlight) accentColor else Color.White
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeAccent.copy(alpha = if (badgeHighlight) 0.20f else 0.08f))
                    .border(
                        width = 0.75.dp,
                        color = badgeAccent.copy(alpha = if (badgeHighlight) 0.45f else 0.18f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeText,
                    color = if (badgeHighlight) badgeAccent else Color.White.copy(alpha = 0.78f),
                    style = TextStyle(
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun CoverScreenTrackMetadataArea(
    track: AudioTrack?,
    isLarge: Boolean,
    isVortexImmersive: Boolean,
    currentViewIndex: Int,
    onViewIndexChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var columnDragX by remember { mutableFloatStateOf(0f) }
    val swipeThresholdPx = with(LocalDensity.current) { 36.dp.toPx() }

    Column(
        modifier = modifier
            .pointerInput(currentViewIndex, isVortexImmersive) {
                if (!isVortexImmersive) {
                    detectHorizontalDragGestures(
                        onDragStart = { columnDragX = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            columnDragX += dragAmount
                        },
                        onDragEnd = {
                            if (columnDragX < -swipeThresholdPx) {
                                onViewIndexChanged((currentViewIndex + 1).coerceAtMost(COVER_MEDIA_CYCLE_PAGE_COUNT - 1))
                            } else if (columnDragX > swipeThresholdPx) {
                                onViewIndexChanged((currentViewIndex - 1).coerceAtLeast(0))
                            }
                        }
                    )
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = track?.title ?: stringResource(R.string.coverscreen_default_title),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = if (isLarge) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black
        )

        Text(
            text = track?.artist?.uppercase() ?: stringResource(R.string.coverscreen_default_artist),
            color = TigerNeonOrange,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        )

        // Ellipsis dot scroll indicator syncing with the 2 views:
        // Dot 1 (index 0) = Album, Dot 2 (index 1) = Lyrics
        if (!isVortexImmersive) {
            Row(
                modifier = Modifier
                    .padding(top = 4.dp, bottom = 2.dp)
                    .testTag(CoverScreenTestTags.MEDIA_CYCLE_DOTS),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                (0 until COVER_MEDIA_CYCLE_PAGE_COUNT).forEach { index ->
                    val isActive = index == currentViewIndex
                    val dotWidth by animateDpAsState(
                        targetValue = if (isActive) 14.dp else 5.dp,
                        label = "DotWidth_$index"
                    )
                    Box(
                        modifier = Modifier
                            .size(width = dotWidth, height = 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (isActive) TigerNeonOrange else Color.White.copy(alpha = 0.35f)
                            )
                            .clickable { onViewIndexChanged(index) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun CoverScreenTrackActionDialogs(
    showPlaybackRateDialog: Boolean,
    showSleepTimerSheet: Boolean,
    showPlaylistSelector: Boolean,
    playbackSpeed: Float,
    pitchRatio: Float,
    sleepTimerState: SleepTimerState?,
    playlists: List<Playlist>,
    onDismissPlaybackRateDialog: () -> Unit,
    onDismissSleepTimerSheet: () -> Unit,
    onDismissPlaylistSelector: () -> Unit,
    onSpeedChangeFinished: (Float) -> Unit,
    onPitchChangeFinished: (Float) -> Unit,
    onSetSleepTimerDuration: ((Int) -> Unit)?,
    onSetEndOfTrackSleepTimer: (() -> Unit)?,
    onSetEndOfQueueSleepTimer: (() -> Unit)?,
    onCancelSleepTimer: (() -> Unit)?,
    onAddToPlaylist: ((Long) -> Unit)?
) {
    if (showPlaybackRateDialog) {
        PlaybackRateDialog(
            initialSpeed = playbackSpeed,
            initialPitchRatio = pitchRatio,
            onDismissRequest = onDismissPlaybackRateDialog,
            onSpeedChangeFinished = onSpeedChangeFinished,
            onPitchChangeFinished = onPitchChangeFinished
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerSheet(
            state = sleepTimerState ?: SleepTimerState(),
            onDismiss = onDismissSleepTimerSheet,
            onSetDuration = { minutes ->
                onSetSleepTimerDuration?.invoke(minutes)
            },
            onSetEndOfTrack = {
                onSetEndOfTrackSleepTimer?.invoke()
            },
            onSetEndOfQueue = {
                onSetEndOfQueueSleepTimer?.invoke()
            },
            onCancel = {
                onCancelSleepTimer?.invoke()
            }
        )
    }

    if (showPlaylistSelector) {
        CoverScreenAddToPlaylistDialog(
            playlists = playlists,
            onDismiss = onDismissPlaylistSelector,
            onPlaylistSelected = { playlistId: Long ->
                onAddToPlaylist?.invoke(playlistId)
            }
        )
    }
}

@Composable
internal fun CoverScreenAddToPlaylistDialog(
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPlaylistSelected: (Long) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (dialogWindow != null) {
                runCatching {
                    dialogWindow.setDimAmount(0.46f)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                        dialogWindow.attributes = dialogWindow.attributes.apply {
                            blurBehindRadius = 32
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .clip(GlassSheetShape)
                    .background(GlassCardBaseColor)
                    .background(GlassCardSheenBrush)
                    .border(width = 1.dp, brush = GlassCardRimBrush, shape = GlassSheetShape)
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                shape = GlassSheetShape,
                color = Color.Transparent,
                contentColor = Color.White,
                shadowElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ADD TO PLAYLIST",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White.copy(alpha = 0.72f),
                            letterSpacing = 1.4.sp
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close",
                                    tint = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.12f)
                    )

                    if (playlists.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No playlists found",
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.60f)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(playlists, key = { it.id }) { playlist ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                                        .clickable {
                                            onPlaylistSelected(playlist.id)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(TigerNeonOrange.copy(alpha = 0.16f))
                                            .border(0.75.dp, TigerNeonOrange.copy(alpha = 0.32f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                            contentDescription = null,
                                            tint = TigerNeonOrange,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = playlist.name,
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White.copy(alpha = 0.96f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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

