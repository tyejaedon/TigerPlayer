@file:SuppressLint("NewApi")
package com.tigerplayer.ui.coverscreen

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.platform.LocalContext
import com.tigerplayer.R
import com.tigerplayer.engine.FluidVortexView
import com.tigerplayer.engine.graphics.GlCapabilityPolicy
import com.tigerplayer.ui.dashboard.DashboardViewModel
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.prism.PrismViewModel
import com.tigerplayer.ui.theme.TigerSurfaceCharcoal

private const val TAG = "CoverScreenMiniHub"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoverScreenMiniHub(
    playerViewModel: PlayerViewModel,
    dashboardViewModel: DashboardViewModel = hiltViewModel(),
    prismViewModel: PrismViewModel = hiltViewModel(),
    settingsViewModel: com.tigerplayer.ui.settings.SettingsViewModel = hiltViewModel(),
    windowState: CoverScreenWindowState = rememberCoverScreenWindowState(),
    forcePreview: Boolean = false,
    modifier: Modifier = Modifier
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentPosition by playerViewModel.currentPosition.collectAsStateWithLifecycle()
    val currentWaveform by playerViewModel.currentWaveform.collectAsStateWithLifecycle()
    val audioReactiveFrame by playerViewModel.audioReactiveFrame.collectAsStateWithLifecycle()
    val signalPathState by playerViewModel.signalPathState.collectAsStateWithLifecycle()
    val sleepTimerState by playerViewModel.sleepTimerState.collectAsStateWithLifecycle()
    val daylistTracks by dashboardViewModel.daylistTracks.collectAsStateWithLifecycle()
    val discoveryWeeklyTracks by dashboardViewModel.discoveryWeeklyTracks.collectAsStateWithLifecycle()
    val daylistMeta by dashboardViewModel.daylistMeta.collectAsStateWithLifecycle()
    val discoveryMeta by dashboardViewModel.discoveryMeta.collectAsStateWithLifecycle()

    val track = uiState.currentTrack
    val view = LocalView.current
    val toggleCurrentTrackLike: () -> Unit = {
        uiState.currentTrack?.let { currentTrack ->
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            playerViewModel.toggleTrackLikeStatus(currentTrack)
        }
    }

    var libraryVisible by rememberSaveable { mutableStateOf(false) }
    var searchOnLibraryOpen by rememberSaveable { mutableStateOf(false) }
    var initialAlbumToOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var initialAlbumArtistToOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var queueVisible by remember { mutableStateOf(false) }
    var playbackSettingsVisible by remember { mutableStateOf(false) }
    var nexusVisible by remember { mutableStateOf(false) }
    var prismVisible by remember { mutableStateOf(false) }
    var settingsVisible by remember { mutableStateOf(false) }
    var discoveryDetailVisible by remember { mutableStateOf(false) }
    var daylistDetailVisible by remember { mutableStateOf(false) }
    var homeVisible by remember { mutableStateOf(false) }
    var coverScreenCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var seekerTouchBounds by remember { mutableStateOf<Rect?>(null) }
    var mediaCycleTouchBounds by remember { mutableStateOf<Rect?>(null) }
    var controlsTouchBounds by remember { mutableStateOf<Rect?>(null) }
    var fullBleedLyricsVisible by remember { mutableStateOf(false) }
    var isVortexImmersive by remember { mutableStateOf(false) }

    val vortexBlurRadius by androidx.compose.animation.core.animateDpAsState(
        targetValue = calculateVortexBlurRadius(isVortexImmersive),
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 350),
        label = "VortexBlurAnimation"
    )

    val scrimAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = calculateVortexScrimAlpha(isVortexImmersive),
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 350),
        label = "VortexScrimAnimation"
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleActive by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isLifecycleActive = event.targetState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasModalOverlay = CoverScreenPerformanceManager.hasModalOverlay(
        libraryVisible = libraryVisible,
        queueVisible = queueVisible,
        playbackSettingsVisible = playbackSettingsVisible,
        prismVisible = prismVisible,
        nexusVisible = nexusVisible,
        settingsVisible = settingsVisible,
        discoveryDetailVisible = discoveryDetailVisible || daylistDetailVisible || homeVisible
    )
    val isRenderingActive = isLifecycleActive && !hasModalOverlay

    LaunchedEffect(audioReactiveFrame, isRenderingActive, uiState.isPlaying) {
        if (isRenderingActive) {
            val bands = if (uiState.isPlaying) {
                audioReactiveFrame.spectralBands.ifEmpty {
                    listOf(
                        audioReactiveFrame.bass,
                        audioReactiveFrame.bass,
                        audioReactiveFrame.mid,
                        audioReactiveFrame.mid,
                        audioReactiveFrame.treble,
                        audioReactiveFrame.treble
                    )
                }
            } else {
                emptyList()
            }
            playerViewModel.fluidRenderer.updateEnergyField(bands)
        }
    }

    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 48.dp.toPx() } }
    val tapSlopPx = remember(density) { with(density) { 8.dp.toPx() } }

    val gestureInstructions = stringResource(R.string.coverscreen_talkback_gesture_instructions)
    val tapPlayPauseLabel = stringResource(R.string.coverscreen_gesture_tap_play_pause)
    val swipeNextLabel = stringResource(R.string.coverscreen_gesture_swipe_next)
    val swipePrevLabel = stringResource(R.string.coverscreen_gesture_swipe_prev)
    val swipeUpQueueLabel = stringResource(R.string.coverscreen_gesture_swipe_up_queue)
    val swipeDownCloseLabel = stringResource(R.string.coverscreen_gesture_swipe_down_close)
    val longPressSettingsLabel = stringResource(R.string.coverscreen_gesture_long_press_settings)
    val hideControlsLabel = stringResource(R.string.coverscreen_action_hide_controls)
    val showControlsLabel = stringResource(R.string.coverscreen_action_show_controls)
    val toggleImmersiveLabel = if (isVortexImmersive) showControlsLabel else hideControlsLabel
    val nowPlayingStatus = stringResource(R.string.coverscreen_status_now_playing)
    val pausedStatus = stringResource(R.string.coverscreen_status_paused)

    // Unified cover-screen gesture contract:
    // - tap: play/pause
    // - swipe left/right: previous/next track
    // - swipe up: open queue
    // - swipe down: close active overlays only
    // - long press: toggle immersive mode
    // Library/settings/open-home remain explicit button actions rather than hidden gesture side-effects.
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(CoverScreenTestTags.MINI_HUB_ROOT)
            .onGloballyPositioned { coverScreenCoordinates = it }
            .semantics {
                contentDescription = gestureInstructions
                stateDescription = if (uiState.isPlaying) nowPlayingStatus else pausedStatus
                onClick(label = tapPlayPauseLabel) {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    playerViewModel.togglePlayPause()
                    true
                }
                onLongClick(label = toggleImmersiveLabel) {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    isVortexImmersive = !isVortexImmersive
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(tapPlayPauseLabel) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); playerViewModel.togglePlayPause(); true },
                    CustomAccessibilityAction(swipeNextLabel) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.skipToNext(); true },
                    CustomAccessibilityAction(swipePrevLabel) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.skipToPrevious(); true },
                    CustomAccessibilityAction(swipeUpQueueLabel) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); queueVisible = true; true },
                    CustomAccessibilityAction(swipeDownCloseLabel) {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        queueVisible = false
                        playbackSettingsVisible = false
                        libraryVisible = false
                        prismVisible = false
                        nexusVisible = false
                        settingsVisible = false
                        discoveryDetailVisible = false
                        daylistDetailVisible = false
                        homeVisible = false
                        true
                    },
                    CustomAccessibilityAction(longPressSettingsLabel) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); queueVisible = false; libraryVisible = false; playbackSettingsVisible = true; true },
                    CustomAccessibilityAction(toggleImmersiveLabel) {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        isVortexImmersive = !isVortexImmersive
                        true
                    },
                    CustomAccessibilityAction("Open Home") { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); queueVisible = false; libraryVisible = false; playbackSettingsVisible = false; homeVisible = true; true }
                )
            }
            .coverScreenGestures(
                swipeThresholdPx = swipeThresholdPx,
                tapSlopPx = tapSlopPx,
                shouldIgnoreGestureAt = { position ->
                    val positionInRoot = coverScreenCoordinates?.localToRoot(position) ?: position
                    shouldIgnoreCoverScreenGesture(
                        isVortexImmersive = isVortexImmersive,
                        hasModalOverlay = hasModalOverlay,
                        positionInRoot = positionInRoot,
                        seekerTouchBounds = seekerTouchBounds,
                        mediaCycleTouchBounds = mediaCycleTouchBounds,
                        controlsTouchBounds = controlsTouchBounds
                    )
                },
                onTap = {
                    if (hasModalOverlay) return@coverScreenGestures
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    playerViewModel.togglePlayPause()
                },
                onSwipeLeft = {
                    if (hasModalOverlay) return@coverScreenGestures
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    playerViewModel.skipToNext()
                },
                onSwipeRight = {
                    if (hasModalOverlay) return@coverScreenGestures
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    playerViewModel.skipToPrevious()
                },
                onSwipeUp = {
                    if (hasModalOverlay) return@coverScreenGestures
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    queueVisible = true
                },
                onSwipeDown = {
                    when {
                        queueVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            queueVisible = false
                        }
                        playbackSettingsVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            playbackSettingsVisible = false
                        }
                        libraryVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            libraryVisible = false
                            searchOnLibraryOpen = false
                        }
                        prismVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            prismVisible = false
                        }
                        nexusVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            nexusVisible = false
                        }
                        settingsVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            settingsVisible = false
                        }
                        discoveryDetailVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            discoveryDetailVisible = false
                        }
                        daylistDetailVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            daylistDetailVisible = false
                        }
                        homeVisible -> {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            homeVisible = false
                        }
                    }
                },
                onLongPress = {
                    if (hasModalOverlay) return@coverScreenGestures
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    isVortexImmersive = !isVortexImmersive
                }
            )
    ) {

        // BACKGROUND: Fluid Vortex (primary) with Artist/Artwork photo as fallback
        val coverContext = LocalContext.current
        val isGles30Supported = remember(coverContext) { GlCapabilityPolicy.isGles30Supported(coverContext) }
        val fluidGlFailed by playerViewModel.fluidRenderer.glFailureState.collectAsStateWithLifecycle()
        Box(modifier = Modifier.fillMaxSize().background(Color.DarkGray)) {
            if (isGles30Supported && !fluidGlFailed) {
                AndroidView(
                    factory = { ctx ->
                        FluidVortexView(ctx).apply {
                            setFluidRenderer(playerViewModel.fluidRenderer)
                        }
                    },
                    update = { view ->
                        view.setRenderingActive(isRenderingActive)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                )
            }

            // SOFT SCRIM OVERLAY (animates to clear in immersive mode)
            if (scrimAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f * (scrimAlpha / 0.55f)),
                                    TigerSurfaceCharcoal.copy(alpha = scrimAlpha)
                                )
                            )
                        )
                )
            }
        }

        val showWaveform = shouldShowCoverWaveform(hasModalOverlay, fullBleedLyricsVisible, isVortexImmersive)
        val waveformBottomClearance = if (showWaveform) 34.dp else 0.dp

        // HINGE / FLEX-MODE AWARE DUAL DISPLAY
        if (windowState.hasSeparatingHinge) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Panel: Open Visualizer Arena exposing the single background FluidVortexView
                // (avoids mounting a second GLSurfaceView against the shared @Singleton FluidRenderer)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {}

                // Right Panel: Core Player Controls & Lyrics
                AnimatedVisibility(
                    visible = !isVortexImmersive,
                    enter = fadeIn(animationSpec = tween(durationMillis = 350)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 350)),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = 8.dp,
                                end = 8.dp,
                                top = 0.dp,
                                bottom = waveformBottomClearance
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CoverScreenTrackDashboard(
                            track = track,
                            subtitle = stringResource(R.string.coverscreen_status_flex_mode_active),
                            lyrics = uiState.currentLyrics,
                            currentPosition = currentPosition,
                            isLarge = true,
                            statsVisible = false,
                            isVortexImmersive = isVortexImmersive,
                            onToggleVortexImmersive = {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                isVortexImmersive = !isVortexImmersive
                            },
                            onDoubleTapAlbumArt = toggleCurrentTrackLike,
                            onToggleLike = toggleCurrentTrackLike,
                            onAddToQueue = {
                                track?.let { currentTrack ->
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    playerViewModel.addToQueue(currentTrack)
                                }
                            },
                            onGoToAlbum = { albumName, artistName ->
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                queueVisible = false
                                searchOnLibraryOpen = false
                                initialAlbumToOpen = albumName
                                initialAlbumArtistToOpen = artistName
                                libraryVisible = true
                            },
                            onOpenQueue = {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                queueVisible = true
                            },
                            onOpenLibrary = {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                queueVisible = false
                                searchOnLibraryOpen = false
                                initialAlbumToOpen = null
                                initialAlbumArtistToOpen = null
                                libraryVisible = true
                            },
                            onOpenPlaybackSettings = {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                playbackSettingsVisible = true
                            },
                            playlists = uiState.customPlaylists,
                            onAddToPlaylist = { playlistId ->
                                track?.let { currentTrack ->
                                    playerViewModel.addTrackToPlaylist(playlistId, currentTrack)
                                }
                            },
                            playbackSpeed = uiState.playbackSpeed,
                            pitchRatio = uiState.pitch,
                            onSpeedChangeFinished = { playerViewModel.setPlaybackSpeed(it) },
                            onPitchChangeFinished = { playerViewModel.setPitch(it) },
                            sleepTimerState = sleepTimerState,
                            onSetSleepTimerDuration = { playerViewModel.setSleepTimerDuration(it) },
                            onSetEndOfTrackSleepTimer = { playerViewModel.setSleepTimerEndOfTrack() },
                            onSetEndOfQueueSleepTimer = { playerViewModel.setSleepTimerEndOfQueue() },
                            onCancelSleepTimer = { playerViewModel.cancelSleepTimer() },
                            onMediaCyclePositioned = { mediaCycleTouchBounds = it },
                            onSeek = { playerViewModel.seekTo(it) },
                            manualOffsetMs = uiState.lyricsManualOffsetMs,
                            onOffsetAdjust = { delta -> playerViewModel.adjustLyricsOffset(delta) },
                            onOffsetReset = { playerViewModel.resetLyricsOffset() },
                            signalPathState = signalPathState,
                            bluetoothDevice = uiState.connectedBluetoothDevice,
                            screenHeightDp = windowState.heightDp.dp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        CoverAccessibleControls(
                            isPlaying = uiState.isPlaying,
                            isShuffleEnabled = uiState.isShuffleEnabled,
                            repeatMode = uiState.repeatMode,
                            onToggleShuffle = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.toggleShuffle() },
                            onCycleRepeat = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.toggleRepeat() },
                            onLongPressPlayPause = {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                queueVisible = false
                                libraryVisible = false
                                playbackSettingsVisible = true
                            },
                            onTogglePlayPause = { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); playerViewModel.togglePlayPause() },
                            onPrevious = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.skipToPrevious() },
                            onNext = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.skipToNext() },
                            modifier = Modifier.onGloballyPositioned { controlsTouchBounds = it.boundsInRoot() }
                        )
                    }
                }
            }
        } else {
            // STANDARD / COMPACT COVER DISPLAY
            val isTightScreen = windowState.heightDp in 1..360
            val verticalPadding = if (isTightScreen) 4.dp else 8.dp

            AnimatedVisibility(
                visible = !isVortexImmersive,
                enter = fadeIn(animationSpec = tween(durationMillis = 350)),
                exit = fadeOut(animationSpec = tween(durationMillis = 350)),
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = verticalPadding,
                            bottom = verticalPadding + waveformBottomClearance
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top
                ) {
                    CoverScreenTrackDashboard(
                        track = track,
                        subtitle = if (uiState.isPlaying) stringResource(R.string.coverscreen_status_now_playing) else stringResource(R.string.coverscreen_status_paused),
                        lyrics = uiState.currentLyrics,
                        currentPosition = currentPosition,
                        isLarge = false,
                        statsVisible = false,
                        isVortexImmersive = isVortexImmersive,
                        onToggleVortexImmersive = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            isVortexImmersive = !isVortexImmersive
                        },
                        onDoubleTapAlbumArt = toggleCurrentTrackLike,
                        onToggleLike = toggleCurrentTrackLike,
                        onAddToQueue = {
                            track?.let { currentTrack ->
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                playerViewModel.addToQueue(currentTrack)
                            }
                        },
                        onGoToAlbum = { albumName, artistName ->
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            queueVisible = false
                            searchOnLibraryOpen = false
                            initialAlbumToOpen = albumName
                            initialAlbumArtistToOpen = artistName
                            libraryVisible = true
                        },
                        onOpenQueue = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            queueVisible = true
                        },
                        onOpenLibrary = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            queueVisible = false
                            searchOnLibraryOpen = false
                            initialAlbumToOpen = null
                            initialAlbumArtistToOpen = null
                            libraryVisible = true
                        },
                        onOpenPlaybackSettings = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            playbackSettingsVisible = true
                        },
                        playlists = uiState.customPlaylists,
                        onAddToPlaylist = { playlistId ->
                            track?.let { currentTrack ->
                                playerViewModel.addTrackToPlaylist(playlistId, currentTrack)
                            }
                        },
                        playbackSpeed = uiState.playbackSpeed,
                        pitchRatio = uiState.pitch,
                        onSpeedChangeFinished = { playerViewModel.setPlaybackSpeed(it) },
                        onPitchChangeFinished = { playerViewModel.setPitch(it) },
                        sleepTimerState = sleepTimerState,
                        onSetSleepTimerDuration = { playerViewModel.setSleepTimerDuration(it) },
                        onSetEndOfTrackSleepTimer = { playerViewModel.setSleepTimerEndOfTrack() },
                        onSetEndOfQueueSleepTimer = { playerViewModel.setSleepTimerEndOfQueue() },
                        onCancelSleepTimer = { playerViewModel.cancelSleepTimer() },
                        onMediaCyclePositioned = { mediaCycleTouchBounds = it },
                        onSeek = { playerViewModel.seekTo(it) },
                        manualOffsetMs = uiState.lyricsManualOffsetMs,
                        onOffsetAdjust = { delta -> playerViewModel.adjustLyricsOffset(delta) },
                        onOffsetReset = { playerViewModel.resetLyricsOffset() },
                        signalPathState = signalPathState,
                        bluetoothDevice = uiState.connectedBluetoothDevice,
                        screenHeightDp = windowState.heightDp.dp
                    )
                    Spacer(modifier = Modifier.height(if (isTightScreen) 8.dp else 14.dp))
                    CoverAccessibleControls(
                        isPlaying = uiState.isPlaying,
                        isShuffleEnabled = uiState.isShuffleEnabled,
                        repeatMode = uiState.repeatMode,
                        onToggleShuffle = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.toggleShuffle() },
                        onCycleRepeat = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.toggleRepeat() },
                        onLongPressPlayPause = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            queueVisible = false
                            libraryVisible = false
                            playbackSettingsVisible = true
                        },
                        onTogglePlayPause = { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); playerViewModel.togglePlayPause() },
                        onPrevious = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.skipToPrevious() },
                        onNext = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); playerViewModel.skipToNext() },
                        modifier = Modifier.onGloballyPositioned { controlsTouchBounds = it.boundsInRoot() }
                    )
                }
            }
        }

        // WAVEFORM (Visual Anchor)
        AnimatedVisibility(
            visible = showWaveform,
            enter = fadeIn(animationSpec = tween(durationMillis = 350)),
            exit = fadeOut(animationSpec = tween(durationMillis = 350)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            CoverMicroWaveform(
                amplitudes = currentWaveform,
                bass = audioReactiveFrame.bass,
                energy = audioReactiveFrame.energy,
                flux = audioReactiveFrame.flux,
                isPlaying = uiState.isPlaying,
                isRenderingActive = isRenderingActive,
                duration = track?.durationMs ?: 1L,
                currentPosition = currentPosition,
                onSeek = { playerViewModel.seekTo(it) },
                artworkUri = track?.artworkUri,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .onGloballyPositioned { seekerTouchBounds = it.boundsInRoot() }
                    .testTag(CoverScreenTestTags.MICRO_WAVEFORM)
            )
        }

        // IMMERSIVE HINT PILL
        AnimatedVisibility(
            visible = isVortexImmersive,
            enter = fadeIn(animationSpec = tween(durationMillis = 400)),
            exit = fadeOut(animationSpec = tween(durationMillis = 300)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp, start = 20.dp, end = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag(CoverScreenTestTags.IMMERSIVE_HINT),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.coverscreen_immersive_hint),
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // COMPACT SPOTIFY STATUS BANNER (progress / actionable error on cover screen)
        val showSpotifyStatusBanner =
            uiState.spotifyPlaybackStatus !is com.tigerplayer.data.repository.SpotifyPlaybackStatus.Idle &&
                uiState.spotifyPlaybackStatus !is com.tigerplayer.data.repository.SpotifyPlaybackStatus.Ready
        AnimatedVisibility(
            visible = showSpotifyStatusBanner,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
        ) {
            com.tigerplayer.ui.cloud.SpotifyStatusBanner(
                status = uiState.spotifyPlaybackStatus,
                onRetry = playerViewModel::retrySpotifyPlayback,
                onDismiss = playerViewModel::dismissSpotifyError,
                onReauthorize = { settingsViewModel.loginSpotify(coverContext) },
                compact = true
            )
        }

        // MODAL OVERLAYS
        CoverScreenModalOverlays(
            playerViewModel = playerViewModel,
            dashboardViewModel = dashboardViewModel,
            prismViewModel = prismViewModel,
            track = track,
            uiState = uiState,
            daylistTracks = daylistTracks,
            discoveryWeeklyTracks = discoveryWeeklyTracks,
            daylistMeta = daylistMeta,
            discoveryMeta = discoveryMeta,
            fullBleedLyricsVisible = fullBleedLyricsVisible,
            onDismissFullBleedLyrics = { fullBleedLyricsVisible = false },
            queueVisible = queueVisible,
            onDismissQueue = { queueVisible = false },
            libraryVisible = libraryVisible,
            searchOnLibraryOpen = searchOnLibraryOpen,
            initialAlbumToOpen = initialAlbumToOpen,
            initialAlbumArtistToOpen = initialAlbumArtistToOpen,
            onAlbumToOpenConsumed = {
                initialAlbumToOpen = null
                initialAlbumArtistToOpen = null
            },
            onDismissLibrary = {
                libraryVisible = false
                searchOnLibraryOpen = false
                initialAlbumToOpen = null
                initialAlbumArtistToOpen = null
            },
            playbackSettingsVisible = playbackSettingsVisible,
            onDismissPlaybackSettings = { playbackSettingsVisible = false },
            onOpenPrism = { playbackSettingsVisible = false; prismVisible = true },
            onOpenNexus = { playbackSettingsVisible = false; nexusVisible = true },
            onOpenSettings = { playbackSettingsVisible = false; settingsVisible = true },
            onOpenHome = { playbackSettingsVisible = false; homeVisible = true },
            prismVisible = prismVisible,
            onDismissPrism = { prismVisible = false },
            nexusVisible = nexusVisible,
            onDismissNexus = { nexusVisible = false },
            settingsVisible = settingsVisible,
            onDismissSettings = { settingsVisible = false },
            discoveryDetailVisible = discoveryDetailVisible,
            onDismissDiscoveryDetail = { discoveryDetailVisible = false },
            daylistDetailVisible = daylistDetailVisible,
            onDismissDaylistDetail = { daylistDetailVisible = false },
            homeVisible = homeVisible,
            onDismissHome = { homeVisible = false }
        )
    }
}

internal fun calculateVortexBlurRadius(isVortexImmersive: Boolean): androidx.compose.ui.unit.Dp = 0.dp

internal fun calculateVortexScrimAlpha(isVortexImmersive: Boolean): Float =
    if (isVortexImmersive) 0f else 0.55f

internal fun shouldShowCoverControls(isVortexImmersive: Boolean): Boolean = !isVortexImmersive

internal fun shouldShowCoverWaveform(
    hasModalOverlay: Boolean,
    fullBleedLyricsVisible: Boolean,
    isVortexImmersive: Boolean
): Boolean = !hasModalOverlay && !fullBleedLyricsVisible && !isVortexImmersive

/**
 * Pure evaluator determining whether an ambient root cover screen gesture should be suppressed.
 *
 * Suppressed when:
 * 1. A modal overlay (Queue, Settings, Library, Prism, Nexus, Home) is active.
 * 2. The touch falls within interactive child component bounds (Seeker waveform, MediaCycle viewport, Controls bar).
 * Not suppressed when in vortex immersive mode (controls are hidden; full screen accepts ambient gestures).
 */
internal fun shouldIgnoreCoverScreenGesture(
    isVortexImmersive: Boolean,
    hasModalOverlay: Boolean,
    positionInRoot: Offset,
    seekerTouchBounds: Rect?,
    mediaCycleTouchBounds: Rect?,
    controlsTouchBounds: Rect?
): Boolean {
    if (isVortexImmersive) return false
    if (hasModalOverlay) return true
    return seekerTouchBounds?.contains(positionInRoot) == true ||
        mediaCycleTouchBounds?.contains(positionInRoot) == true ||
        controlsTouchBounds?.contains(positionInRoot) == true
}
