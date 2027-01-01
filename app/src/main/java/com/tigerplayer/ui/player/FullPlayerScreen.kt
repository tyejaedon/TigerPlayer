@file:SuppressLint("NewApi")
package com.tigerplayer.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.engine.FluidVortexView
import com.tigerplayer.engine.graphics.GlCapabilityPolicy
import com.tigerplayer.engine.SleepTimerMode
import com.tigerplayer.ui.coverscreen.rememberCoverScreenWindowState
import com.tigerplayer.ui.library.SongOptionsSheet
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.ensureVisibleOn
import com.tigerplayer.ui.theme.glassEffect
import com.tigerplayer.ui.theme.withSafeAlpha
import com.tigerplayer.utils.AttributionTags
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    viewModel: PlayerViewModel,
    onCollapse: () -> Unit,
    onOpenQueueScreen: () -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    isCoverOptimized: Boolean = false,
) {
    val windowState = rememberCoverScreenWindowState()
    val useCoverOptimizedUi = isCoverOptimized || windowState.isCoverScreen
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentTrack = uiState.currentTrack ?: return
    val context = LocalContext.current

    var showSleepTimerSheet by remember { mutableStateOf(false) }
    val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()


    var showOptionsSheet by remember { mutableStateOf(false) }
    var showImmersiveVisualizer by remember { mutableStateOf(false) }
    var isVortexImmersive by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val collapseThresholdPx = remember(density) { with(density) { 100.dp.toPx() } }

    BackHandler(enabled = isVortexImmersive) {
        isVortexImmersive = false
    }
    var showTechnicalInfo by remember { mutableStateOf(false) }
    var trackForOptions by remember { mutableStateOf<AudioTrack?>(null) }
    var useUnifiedFlexLyrics by rememberSaveable { mutableStateOf(true) }
    var albumClarityMode by rememberSaveable { mutableStateOf(false) }

    val themeSurface = MaterialTheme.colorScheme.surface
    val themePrimary = MaterialTheme.colorScheme.primary
    val themeOnSurface = MaterialTheme.colorScheme.onSurface
    val isLightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    var dominantBgColor by remember(themeSurface) { mutableStateOf(themeSurface) }
    var dynamicTextColor by remember(themeSurface, themeOnSurface) {
        mutableStateOf(themeOnSurface.ensureVisibleOn(background = themeSurface, minContrast = 4.5))
    }

    var dynamicAccentColor by remember(themePrimary) { mutableStateOf(themePrimary) }
    val readableTextColor = remember(dynamicTextColor, dominantBgColor) {
        dynamicTextColor.ensureVisibleOn(background = dominantBgColor, minContrast = 7.0)
    }
    val readableSecondaryTextColor = remember(readableTextColor, dominantBgColor) {
        readableTextColor
            .withSafeAlpha(0.9f)
            .ensureVisibleOn(background = dominantBgColor, minContrast = 4.8)
    }
    val readableAccentColor = remember(dynamicAccentColor, dominantBgColor) {
        dynamicAccentColor.ensureVisibleOn(background = dominantBgColor, minContrast = 4.5)
    }

    val backgroundArtModel = remember(currentTrack.artworkUri, uiState.artistImageUrl) {
        uiState.artistImageUrl?.takeIf { it.isNotBlank() } ?: currentTrack.artworkUri
    }
    val paletteScope = rememberCoroutineScope()
    val imageRequest = remember(backgroundArtModel, themePrimary, themeOnSurface, themeSurface) {
        ImageRequest.Builder(context)
            .data(backgroundArtModel)
            .crossfade(true)
            .allowHardware(false)
            .listener(onSuccess = { _, result ->
                val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                if (bitmap != null) {
                    paletteScope.launch {
                        val extractedPalette = com.tigerplayer.ui.theme.DominantColorExtractor.extractCoverNeonPalette(
                            bitmap = bitmap,
                            fallback = com.tigerplayer.ui.theme.DefaultCoverNeonPalette.copy(primary = themeSurface)
                        )
                        val resolvedBackground = extractedPalette.primary
                        val resolvedText = themeOnSurface.ensureVisibleOn(
                            background = resolvedBackground,
                            minContrast = 7.0
                        )
                        val resolvedAccent = themePrimary.ensureVisibleOn(
                            background = resolvedBackground,
                            minContrast = 4.5
                        )

                        dominantBgColor = resolvedBackground
                        dynamicTextColor = resolvedText
                        dynamicAccentColor = resolvedAccent
                        viewModel.updateTrackColor(resolvedAccent)

                        val paletteColors = listOf(
                            floatArrayOf(extractedPalette.primary.red, extractedPalette.primary.green, extractedPalette.primary.blue),
                            floatArrayOf(extractedPalette.secondary.red, extractedPalette.secondary.green, extractedPalette.secondary.blue),
                            floatArrayOf(extractedPalette.tertiary.red, extractedPalette.tertiary.green, extractedPalette.tertiary.blue)
                        )
                        viewModel.fluidRenderer.updatePaletteColors(paletteColors)
                    }
                }
            })
            .build()
    }
    val shouldUseUnifiedLyricsLayout =
        windowState.hasSeparatingHinge && uiState.mainViewState == MainViewState.LYRICS && useUnifiedFlexLyrics
    val effectiveVisualMode = when {
        useCoverOptimizedUi && uiState.visualMode == PlayerVisualMode.SONIC_PRISM -> PlayerVisualMode.ARTWORK
        else -> uiState.visualMode
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleActive by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isLifecycleActive = event.targetState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasModalOverlay = showSleepTimerSheet || showOptionsSheet || showImmersiveVisualizer || uiState.mainViewState != MainViewState.ARTWORK
    val isRenderingActive = isLifecycleActive && !hasModalOverlay

    val audioReactiveFrame by viewModel.audioReactiveFrame.collectAsStateWithLifecycle()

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
            viewModel.fluidRenderer.updateEnergyField(bands)
        }
    }

    val isVisualizerActive = (effectiveVisualMode == PlayerVisualMode.VORTEX || isVortexImmersive) && !albumClarityMode
    val isVisualizerRendering = isVisualizerActive && isRenderingActive

    DisposableEffect(isVisualizerRendering) {
        viewModel.setVisualizerActive(isVisualizerRendering)
        onDispose {
            viewModel.setVisualizerActive(false)
        }
    }

    val visualizerAlpha by animateFloatAsState(
        targetValue = if (isVisualizerActive && isRenderingActive) 1f else 0f,
        animationSpec = tween(durationMillis = 400),
        label = "BackgroundVisualizerFade"
    )
    val vortexBlurRadius by animateDpAsState(
        targetValue = calculateFullPlayerVortexBlurRadius(isVortexImmersive),
        animationSpec = tween(durationMillis = 350),
        label = "VortexBlurRadius"
    )
    val vortexScrimAlpha by animateFloatAsState(
        targetValue = calculateFullPlayerVortexScrimAlpha(isVortexImmersive),
        animationSpec = tween(durationMillis = 350),
        label = "VortexScrimAlpha"
    )
    val foregroundControlsAlpha by animateFloatAsState(
        targetValue = calculateFullPlayerControlsAlpha(isVortexImmersive),
        animationSpec = tween(durationMillis = 350),
        label = "ForegroundControlsAlpha"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // --- 1. CINEMATIC BACKGROUND (Banding Correction) ---
        CinematicZoomImage(model = imageRequest, animated = !useCoverOptimizedUi)

        // --- 2. BACKGROUND FLUID VISUALIZER (Smooth Crossfade with Artist Image) ---
        val isGles30Supported = remember(context) { GlCapabilityPolicy.isGles30Supported(context) }
        val fluidGlFailed by viewModel.fluidRenderer.glFailureState.collectAsStateWithLifecycle()
        if (visualizerAlpha > 0.001f && isGles30Supported && !fluidGlFailed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(alpha = visualizerAlpha)
            ) {
                // High-contrast solid black backdrop beneath fluid visualizer
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                )

                val vortexModifier = if (vortexBlurRadius > 0.dp) {
                    Modifier.fillMaxSize().blur(vortexBlurRadius)
                } else {
                    Modifier.fillMaxSize()
                }
                AndroidView(
                    factory = { ctx ->
                        FluidVortexView(ctx).apply {
                            setFluidRenderer(viewModel.fluidRenderer)
                        }
                    },
                    update = { view ->
                        view.setRenderingActive(isRenderingActive)
                    },
                    modifier = vortexModifier
                )
            }
        }

        // --- BACKGROUND SCRIM (Visual Anchor) ---
        if (vortexScrimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(alpha = vortexScrimAlpha)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                if (albumClarityMode) {
                                    if (isLightTheme) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.22f)
                                } else {
                                    if (isLightTheme) Color.White.copy(alpha = 0.30f) else Color.Black.copy(alpha = 0.45f)
                                },
                                if (albumClarityMode) {
                                    if (isLightTheme) Color.Black.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.42f)
                                } else {
                                    if (isLightTheme) Color.Black.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.85f)
                                }
                            )
                        )
                    )
            )
        }

        // --- 2. FOREGROUND CORE CONTENT ---
        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dragOffsetY.roundToInt()) }
                .graphicsLayer(alpha = foregroundControlsAlpha)
                .padding(horizontal = if (useCoverOptimizedUi) 12.dp else 20.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            HeaderRitual(
                dynamicTextColor = Color.White,
                dynamicSecondaryTextColor = readableSecondaryTextColor,
                backgroundColor = dominantBgColor,
                accentColor = readableAccentColor,
                onCollapse = onCollapse,
                mainViewState = uiState.mainViewState,
                onSetMainViewState = viewModel::setMainViewState,
                onOpenQueueScreen = onOpenQueueScreen,
                onShowOptions = {
                    trackForOptions = currentTrack
                    showOptionsSheet = true
                },
                isFlexMode = windowState.hasSeparatingHinge,
                isFlexLyricsUnified = useUnifiedFlexLyrics,
                onToggleFlexLyricsUnified = { useUnifiedFlexLyrics = !useUnifiedFlexLyrics },
                isAlbumClarityMode = albumClarityMode,
                onToggleAlbumClarityMode = { albumClarityMode = !albumClarityMode },
                isCoverOptimized = useCoverOptimizedUi,
                track = currentTrack,
                sleepTimerActive = sleepTimerState.mode != SleepTimerMode.OFF,
                onShowSleepTimer = { showSleepTimerSheet = true },
                isVortexImmersive = isVortexImmersive,
                onToggleVortexImmersive = { isVortexImmersive = !isVortexImmersive },
                isVisualizerActive = showImmersiveVisualizer,
                onToggleVisualizer = { showImmersiveVisualizer = !showImmersiveVisualizer },
                modifier = Modifier.pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragOffsetY > collapseThresholdPx) {
                                onCollapse()
                            }
                            dragOffsetY = 0f
                        },
                        onDragCancel = {
                            dragOffsetY = 0f
                        }
                    ) { change, dragAmount ->
                        if (dragAmount > 0f || dragOffsetY > 0f) {
                            change.consume()
                            dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                        }
                    }
                }
            )

            if (uiState.spotifyPlaybackStatus !is com.tigerplayer.data.repository.SpotifyPlaybackStatus.Idle &&
                uiState.spotifyPlaybackStatus !is com.tigerplayer.data.repository.SpotifyPlaybackStatus.Ready
            ) {
                com.tigerplayer.ui.cloud.SpotifyStatusBanner(
                    status = uiState.spotifyPlaybackStatus,
                    onRetry = viewModel::retrySpotifyPlayback,
                    onDismiss = viewModel::dismissSpotifyError,
                    onReauthorize = { (context as? com.tigerplayer.MainActivity)?.authenticateSpotify() }
                )
            } else if (uiState.spotifyReauthRequired) {
                SpotifyReauthBannerPlayer(
                    onReauthorize = { (context as? com.tigerplayer.MainActivity)?.authenticateSpotify() }
                )
            }

                if (showSleepTimerSheet) {
                    SleepTimerSheet(
                        state = sleepTimerState,
                        onDismiss = { showSleepTimerSheet = false },
                        onSetDuration = { minutes -> viewModel.setSleepTimerDuration(minutes) },
                        onSetEndOfTrack = viewModel::setSleepTimerEndOfTrack,
                        onSetEndOfQueue = viewModel::setSleepTimerEndOfQueue,
                        onCancel = viewModel::cancelSleepTimer
                    )
                }
            Spacer(modifier = Modifier.height(16.dp))

            if (windowState.hasSeparatingHinge && !shouldUseUnifiedLyricsLayout) {
                // FLEX MODE: Visuals on TOP, Controls on BOTTOM
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    PlayerMainContent(
                        uiState = uiState,
                        visualMode = effectiveVisualMode,
                        currentTrack = currentTrack,
                        viewModel = viewModel,
                        dynamicTextColor = Color.White,
                        dynamicAccentColor = readableAccentColor,
                        dominantBgColor = dominantBgColor,
                        isLightTheme = isLightTheme,
                        isAlbumClarityMode = albumClarityMode,
                        isCoverOptimized = useCoverOptimizedUi
                    )
                }

                // The Hinge Spacer (Prevents content from being cut)
                Spacer(modifier = Modifier.height(32.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    PlayerControlsContent(
                        currentTrack = currentTrack,
                        dynamicTextColor = Color.White,
                        secondaryTextColor = readableSecondaryTextColor,
                        uiState = uiState,
                        viewModel = viewModel,
                        showTechnicalInfo = showTechnicalInfo,
                        onShowTechnicalInfoChange = { showTechnicalInfo = it },
                        isCoverOptimized = useCoverOptimizedUi
                    )
                }
            } else {
                // STANDARD MODE: Unified vertical flow
                Box(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    PlayerMainContent(
                        uiState = uiState,
                        visualMode = effectiveVisualMode,
                        currentTrack = currentTrack,
                        viewModel = viewModel,
                        dynamicTextColor = Color.White,
                        dynamicAccentColor = readableAccentColor,
                        dominantBgColor = dominantBgColor,
                        isLightTheme = isLightTheme,
                        isAlbumClarityMode = albumClarityMode,
                        isCoverOptimized = useCoverOptimizedUi
                    )
                }
                Spacer(modifier = Modifier.weight(0.05f)) // takes 5% of the leftover vertical space

                // --- DOCK GLASS ---
                PlayerControlsContent(
                    currentTrack = currentTrack,
                    dynamicTextColor = Color.White,
                    secondaryTextColor = readableSecondaryTextColor,
                    uiState = uiState,
                    viewModel = viewModel,
                    showTechnicalInfo = showTechnicalInfo,
                    onShowTechnicalInfoChange = { showTechnicalInfo = it },
                    isCoverOptimized = useCoverOptimizedUi
                )
            }
        }

        // Options Sheet
        var tracksToEditTags by remember { mutableStateOf<List<AudioTrack>?>(null) }
        if (showOptionsSheet) {
            trackForOptions?.let { selectedTrack ->
                SongOptionsSheet(
                    track = selectedTrack,
                    playlists = uiState.customPlaylists,
                    iconTintOverride = Color.White,
                    onDismiss = {
                        trackForOptions = null
                        showOptionsSheet = false
                    },
                    onPlayNext = {
                        viewModel.addNextToQueue(selectedTrack)
                    },
                    onAddToPlaylist = { playlistId ->
                        viewModel.addTrackToPlaylist(playlistId, selectedTrack)
                    },
                    onGoToAlbum = { albumName ->
                        onNavigateToAlbum(albumName)
                    },
                    onToggleLike = {
                        viewModel.toggleTrackLikeStatus(selectedTrack)
                    },
                    onEditTags = {
                        tracksToEditTags = listOf(selectedTrack)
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
        }
        tracksToEditTags?.let { targetTracks ->
            com.tigerplayer.ui.library.TagEditorSheet(
                tracks = targetTracks,
                onDismiss = { tracksToEditTags = null },
                onSaved = {
                    Toast.makeText(context, "Tags saved", Toast.LENGTH_SHORT).show()
                }
            )
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showImmersiveVisualizer,
            enter = fadeIn(animationSpec = tween(300)) + slideInVertically(animationSpec = tween(300)) { it },
            exit = fadeOut(animationSpec = tween(300)) + slideOutVertically(animationSpec = tween(300)) { it }
        ) {
            com.tigerplayer.ui.visualizer.ImmersiveVisualizerScreen(
                onClose = { showImmersiveVisualizer = false }
            )
        }

        if (isVortexImmersive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { isVortexImmersive = false }
                    )
            )
        }

        // --- 4. IMMERSIVE HINT PILL ---
        AnimatedVisibility(
            visible = isVortexImmersive,
            enter = fadeIn(tween(400)) + slideInVertically(tween(400)) { it / 2 },
            exit = fadeOut(tween(300)) + slideOutVertically(tween(300)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                    .clickable { isVortexImmersive = false }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("immersive_hint_pill"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tap anywhere to restore controls",
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
@Composable
fun CinematicZoomImage(
    model: Any,
    animated: Boolean = true
) {
    // Call transition unconditionally and defer animated value reads into graphicsLayer draw phase.
    val transition = rememberInfiniteTransition(label = "CinematicZoom")
    val scaleState = transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(10000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Scale"
    )

    AsyncImage(
        model = model,
        contentDescription = null,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val s = if (animated) scaleState.value else 1.0f
                scaleX = s
                scaleY = s
            },
        contentScale = ContentScale.Crop
    )
}
@Composable
private fun PlayerMainContent(
    uiState: PlayerUiState,
    visualMode: PlayerVisualMode,
    currentTrack: AudioTrack,
    viewModel: PlayerViewModel,
    dynamicTextColor: Color,
    dynamicAccentColor: Color,
    dominantBgColor: Color,
    isLightTheme: Boolean,
    isAlbumClarityMode: Boolean,
    isCoverOptimized: Boolean
) {
    AnimatedContent(
        targetState = uiState.mainViewState,
        transitionSpec = {
            val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
            (slideInHorizontally(
                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
            ) { it * direction } + fadeIn(
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
            )).togetherWith(
                slideOutHorizontally(
                    animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
                ) { -it * direction } + fadeOut(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                )
            )
        },
        label = "MainViewSwitch"
    ) { state ->
        when (state) {
            MainViewState.QUEUE -> {
                QueueDisplay(
                    queue = uiState.queue,
                    currentQueueIndex = uiState.currentQueueIndex,
                    isPlaying = uiState.isPlaying,
                    shuffleModeEnabled = uiState.isShuffleEnabled,
                    repeatMode = uiState.repeatMode,
                    dynamicTextColor = dynamicTextColor,
                    accentColor = dynamicAccentColor,
                    onTrackClick = { viewModel.playQueueItem(it) },
                    onRemoveFromQueue = { viewModel.removeFromQueue(it) },
                    onMoveItem = { from, to -> viewModel.moveQueueItem(from, to) }
                )
            }
            MainViewState.YOUTUBE_VIEWPORT -> {
                com.tigerplayer.ui.youtube.YouTubeSearchScreen(
                    isEmbedded = true,
                    onBackClick = { viewModel.setMainViewState(MainViewState.ARTWORK) }
                )
            }
            MainViewState.LYRICS -> {
                val lyricsPosition by viewModel.currentPosition.collectAsStateWithLifecycle()
                LyricsDisplay(
                    lyrics = uiState.currentLyrics,
                    currentPosition = lyricsPosition,
                    textColor = dynamicTextColor,
                    manualOffsetMs = uiState.lyricsManualOffsetMs,
                    showOffsetControls = true,
                    onLineClick = { timeMs -> viewModel.seekTo(timeMs) },
                    onOffsetAdjust = { delta -> viewModel.adjustLyricsOffset(delta) },
                    onOffsetReset = { viewModel.resetLyricsOffset() }
                )
            }
            MainViewState.ARTWORK -> {
                // --- 3D PARALLAX ART ---
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val density = LocalDensity.current.density
                    val context = LocalContext.current
                    val sensorContext = remember(context) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            context.createAttributionContext(AttributionTags.PLAYER_MOTION_SENSOR)
                        } else {
                            context
                        }
                    }


                    var sensorTiltX by remember { mutableFloatStateOf(0f) }
                    var sensorTiltY by remember { mutableFloatStateOf(0f) }
                    var touchTiltX by remember { mutableFloatStateOf(0f) }
                    var touchTiltY by remember { mutableFloatStateOf(0f) }

                    val lifecycleOwner = LocalLifecycleOwner.current
                    if (!isCoverOptimized) {
                        val sensorManager = sensorContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
                        DisposableEffect(lifecycleOwner) {
                            val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                            val listener = object : SensorEventListener {
                                override fun onSensorChanged(event: SensorEvent?) {
                                    if (event != null) {
                                        sensorTiltY = (event.values[0] * 1.5f).coerceIn(-12f, 12f)
                                        sensorTiltX = (event.values[1] * 1.5f).coerceIn(-12f, 12f)
                                    }
                                }
                                override fun onAccuracyChanged(s: Sensor?, a: Int) {}
                            }

                            val observer = LifecycleEventObserver { _, event ->
                                when (event) {
                                    Lifecycle.Event.ON_RESUME -> {
                                        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                                    }
                                    Lifecycle.Event.ON_PAUSE -> {
                                        sensorManager.unregisterListener(listener)
                                        // Reset tilt to flat when backgrounded so it looks right upon return
                                        sensorTiltX = 0f
                                        sensorTiltY = 0f
                                    }
                                    else -> {}
                                }
                            }

                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose {
                                lifecycleOwner.lifecycle.removeObserver(observer)
                                sensorManager.unregisterListener(listener)
                            }
                        }
                    }

                    val animatedTiltX by animateFloatAsState(
                        targetValue = if (isCoverOptimized) 0f else sensorTiltX + touchTiltX,
                        label = "TiltX"
                    )
                    val animatedTiltY by animateFloatAsState(
                        targetValue = if (isCoverOptimized) 0f else sensorTiltY + touchTiltY,
                        label = "TiltY"
                    )

                    val motionModifier = if (isCoverOptimized) {
                        Modifier
                    } else {
                        Modifier
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragEnd = { touchTiltX = 0f; touchTiltY = 0f },
                                    onDragCancel = { touchTiltX = 0f; touchTiltY = 0f }
                                ) { change, _ ->
                                    val centerX = size.width / 2f
                                    val centerY = size.height / 2f
                                    touchTiltX = ((change.position.y - centerY) / centerY) * -15f
                                    touchTiltY = ((change.position.x - centerX) / centerX) * 15f
                                }
                            }
                            .graphicsLayer {
                                rotationX = animatedTiltX
                                rotationY = animatedTiltY
                                cameraDistance = 16f * density
                            }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (isCoverOptimized) 0.92f else 0.85f)
                            .aspectRatio(1f)
                            .then(motionModifier)
                            .shadow(
                                elevation = if (isLightTheme) 24.dp else 48.dp,
                                shape = RoundedCornerShape(32.dp),
                                spotColor = if (isLightTheme) Color.Black.copy(alpha = 0.22f) else dominantBgColor
                            )
                            .clip(RoundedCornerShape(32.dp))
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { viewModel.toggleVisualMode(isCoverOptimized = isCoverOptimized) })
                            }
                    ) {
                        // Base Art (clean artwork presentation; visualizer active in cinematic background)
                        AsyncImage(
                            model = currentTrack.artworkUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerControlsContent(
    currentTrack: AudioTrack,
    dynamicTextColor: Color,
    secondaryTextColor: Color,
    uiState: PlayerUiState,
    viewModel: PlayerViewModel,
    showTechnicalInfo: Boolean,
    onShowTechnicalInfoChange: (Boolean) -> Unit,
    isCoverOptimized: Boolean
) {
    val controlShape = if (isCoverOptimized) RoundedCornerShape(24.dp) else RoundedCornerShape(36.dp)
    val controlsContainerModifier = if (isCoverOptimized) {
        Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .clip(controlShape)
            .background(Color.Black.copy(alpha = 0.3f))
            .padding(vertical = 16.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp)
            .clip(controlShape)
            .glassEffect(controlShape)
            .padding(vertical = 18.dp)
    }

    Column(
        modifier = controlsContainerModifier
    ) {
        Box(modifier = Modifier.padding(horizontal = 18.dp)) {
            val signalPathState by viewModel.signalPathState.collectAsStateWithLifecycle()
            TrackInfoCard(
                track = currentTrack,
                textColor = dynamicTextColor,
                secondaryTextColor = secondaryTextColor,
                showTechnicalInfo = showTechnicalInfo,
                bluetoothDevice = uiState.connectedBluetoothDevice,
                signalPathState = signalPathState,
                onToggleTechInfo = onShowTechnicalInfoChange,
                onToggleLike = { viewModel.toggleTrackLikeStatus(currentTrack) },
                playbackSpeed = uiState.playbackSpeed,
                pitchRatio = uiState.pitch,
                onSpeedChangeFinished = viewModel::setPlaybackSpeed,
                onPitchChangeFinished = viewModel::setPitch
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Box(modifier = Modifier.padding(horizontal = 24.dp)) {
            val seekerPosition by viewModel.currentPosition.collectAsStateWithLifecycle()
            val seekerWaveform by viewModel.currentWaveform.collectAsStateWithLifecycle()
            val seekerFrame by viewModel.audioReactiveFrame.collectAsStateWithLifecycle()
            FieryWavySeeker(
                uiState = uiState,
                track = currentTrack,
                onSeek = viewModel::seekTo,
                textColor = dynamicTextColor,
                artworkUri = currentTrack.artworkUri,
                currentPosition = seekerPosition,
                currentWaveform = seekerWaveform,
                energy = seekerFrame.energy,
                bass = seekerFrame.bass,
                flux = seekerFrame.flux
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        PlaybackControls(
            uiState = uiState,
            onShuffleToggle = viewModel::toggleShuffle,
            onPrevious = viewModel::skipToPrevious,
            onPlayPauseToggle = viewModel::togglePlayPause,
            onNext = viewModel::skipToNext,
            onRepeatToggle = viewModel::toggleRepeat,
            textColor = dynamicTextColor
        )

        // Playback speed & pitch (issue #52): a compact row that opens a dedicated glass-styled
        // dialog for adjustment, rather than permanently expanding two full-width sliders inline
        // (which used to clip/overlap the controls below it on shorter screens).

    }
}

@Composable
internal fun PlaybackRateDialog(
    initialSpeed: Float,
    initialPitchRatio: Float,
    onDismissRequest: () -> Unit,
    onSpeedChangeFinished: (Float) -> Unit,
    onPitchChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val speedMin = PlaybackRatePolicy.MIN_VALUE
    val speedMax = PlaybackRatePolicy.MAX_VALUE
    val speedStep = PlaybackRatePolicy.STEP
    val sliderSteps = (((speedMax - speedMin) / speedStep) - 1f).coerceAtLeast(0f).toInt()

    fun semitonesToRatio(st: Float): Float = 2.0.pow((st / 12.0)).toFloat()
    fun ratioToSemitones(r: Float): Float = ((ln(r.toDouble()) / ln(2.0)) * 12.0).toFloat()
    fun snapSpeed(value: Float): Float =
        (((value - speedMin) / speedStep).roundToInt() * speedStep + speedMin).coerceIn(speedMin, speedMax)

    var tempSpeed by rememberSaveable { mutableStateOf(initialSpeed) }
    var tempSemitones by rememberSaveable {
        mutableStateOf(ratioToSemitones(initialPitchRatio).roundToInt().toFloat().coerceIn(-12f, 12f))
    }

    val dialogTextColor = MaterialTheme.colorScheme.onSurface
    val dialogSecondaryColor = dialogTextColor.copy(alpha = 0.65f)
    val accentColor = Color(0xFF4FC3F7)
    val dialogShape = RoundedCornerShape(28.dp)

    fun restoreDefaults() {
        tempSpeed = PlaybackRatePolicy.DEFAULT_VALUE
        tempSemitones = 0f
        onSpeedChangeFinished(PlaybackRatePolicy.DEFAULT_VALUE)
        onPitchChangeFinished(PlaybackRatePolicy.DEFAULT_VALUE)
    }

    Dialog(onDismissRequest = onDismissRequest) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(dialogShape)
                .glassEffect(dialogShape, isOpaque = true)
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), dialogShape)
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SPEED & PITCH",
                        color = dialogTextColor,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                    IconButton(
                        onClick = { restoreDefaults() },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                    ) {
                        Icon(
                            imageVector = WitcherIcons.Refresh,
                            contentDescription = "Restore default speed and pitch",
                            tint = dialogSecondaryColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Speed
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "SPEED",
                            color = dialogSecondaryColor,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", tempSpeed),
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        IconButton(onClick = {
                            val snapped = PlaybackRatePolicy.adjust(tempSpeed, -speedStep)
                            tempSpeed = snapped
                            onSpeedChangeFinished(snapped)
                        }) {
                            Icon(imageVector = Icons.Rounded.Remove, contentDescription = "Decrease speed", tint = dialogTextColor)
                        }
                        Slider(
                            value = tempSpeed,
                            onValueChange = { tempSpeed = it },
                            onValueChangeFinished = {
                                val snapped = snapSpeed(tempSpeed)
                                tempSpeed = snapped
                                onSpeedChangeFinished(snapped)
                            },
                            valueRange = speedMin..speedMax,
                            steps = sliderSteps,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = accentColor,
                                activeTrackColor = accentColor,
                                inactiveTrackColor = dialogTextColor.copy(alpha = 0.16f)
                            )
                        )
                        IconButton(onClick = {
                            val snapped = PlaybackRatePolicy.adjust(tempSpeed, speedStep)
                            tempSpeed = snapped
                            onSpeedChangeFinished(snapped)
                        }) {
                            Icon(imageVector = Icons.Rounded.Add, contentDescription = "Increase speed", tint = dialogTextColor)
                        }
                    }
                }

                // Pitch (semitone-based)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "PITCH",
                            color = dialogSecondaryColor,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        val ratioPreview = semitonesToRatio(tempSemitones)
                        Text(
                            text = String.format(Locale.US, "%+dst (%.2fx)", tempSemitones.roundToInt(), ratioPreview),
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        IconButton(onClick = {
                            val snapped = (tempSemitones - 1f).coerceIn(-12f, 12f)
                            tempSemitones = snapped
                            onPitchChangeFinished(semitonesToRatio(snapped))
                        }) {
                            Icon(imageVector = Icons.Rounded.Remove, contentDescription = "Decrease pitch", tint = dialogTextColor)
                        }
                        Slider(
                            value = tempSemitones,
                            onValueChange = { tempSemitones = it },
                            onValueChangeFinished = {
                                val snapped = tempSemitones.roundToInt().toFloat().coerceIn(-12f, 12f)
                                tempSemitones = snapped
                                onPitchChangeFinished(semitonesToRatio(snapped))
                            },
                            valueRange = -12f..12f,
                            steps = 24,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = accentColor,
                                activeTrackColor = accentColor,
                                inactiveTrackColor = dialogTextColor.copy(alpha = 0.16f)
                            )
                        )
                        IconButton(onClick = {
                            val snapped = (tempSemitones + 1f).coerceIn(-12f, 12f)
                            tempSemitones = snapped
                            onPitchChangeFinished(semitonesToRatio(snapped))
                        }) {
                            Icon(imageVector = Icons.Rounded.Add, contentDescription = "Increase pitch", tint = dialogTextColor)
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismissRequest) {
                        Text(text = "DONE", color = accentColor, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun HeaderRitual(
    dynamicTextColor: Color,
    dynamicSecondaryTextColor: Color,
    backgroundColor: Color,
    accentColor: Color,
    onCollapse: () -> Unit,
    mainViewState: MainViewState,
    onSetMainViewState: (MainViewState) -> Unit,
    onOpenQueueScreen: () -> Unit,
    onShowOptions: () -> Unit,
    isFlexMode: Boolean,
    isFlexLyricsUnified: Boolean,
    onToggleFlexLyricsUnified: () -> Unit,
    isAlbumClarityMode: Boolean,
    onToggleAlbumClarityMode: () -> Unit,
    isCoverOptimized: Boolean,
    sleepTimerActive: Boolean,
    onShowSleepTimer: () -> Unit,
    track: AudioTrack,
    isVortexImmersive: Boolean = false,
    onToggleVortexImmersive: () -> Unit = {},
    isVisualizerActive: Boolean = false,
    onToggleVisualizer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(top = if (isCoverOptimized) 8.dp else 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val buttonBg = if (backgroundColor.luminance() > 0.5f) {
            Color.Black.copy(alpha = 0.18f)
        } else {
            Color.White.copy(alpha = 0.14f)
        }
        val buttonBorder = if (backgroundColor.luminance() > 0.5f) {
            Color.Black.copy(alpha = 0.26f)
        } else {
            accentColor.withSafeAlpha(0.24f)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier
                        .background(buttonBg, CircleShape)
                        .border(0.75.dp, buttonBorder, CircleShape)
                ) {
                    Icon(WitcherIcons.Collapse, "Collapse", tint = dynamicTextColor)
                }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                /* Disabled due to API key config currently under work


                HeaderButton(
                    icon = WitcherIcons.Cloud,
                    active = mainViewState == MainViewState.YOUTUBE_VIEWPORT,
                    onClick = { onSetMainViewState(if (mainViewState == MainViewState.YOUTUBE_VIEWPORT) MainViewState.ARTWORK else MainViewState.YOUTUBE_VIEWPORT) },
                    contentDescription = "Toggle cloud view",
                    testTag = "header_cloud_button",
                    isCoverOptimized = isCoverOptimized
                )
                */
                HeaderButton(
                    icon = WitcherIcons.SleepTimer,
                    active = sleepTimerActive,
                    onClick = onShowSleepTimer,
                    contentDescription = "Sleep timer",
                    testTag = "header_sleep_timer_button",
                    isCoverOptimized = isCoverOptimized,
                    iconTint = dynamicTextColor
                )

                HeaderButton(
                    icon = Icons.Rounded.Waves,
                    active = isVortexImmersive,
                    onClick = onToggleVortexImmersive,
                    onLongClick = onToggleVisualizer,
                    contentDescription = "Immersive Fluid Visualizer",
                    testTag = "header_visualizer_button",
                    isCoverOptimized = isCoverOptimized,
                    iconTint = dynamicTextColor
                )

                HeaderButton(
                    icon = Icons.AutoMirrored.Rounded.Subject,
                    active = mainViewState == MainViewState.LYRICS,
                    onClick = { onSetMainViewState(if (mainViewState == MainViewState.LYRICS) MainViewState.ARTWORK else MainViewState.LYRICS) },
                    contentDescription = "Toggle lyrics view",
                    testTag = "header_lyrics_button",
                    isCoverOptimized = isCoverOptimized,
                    iconTint = dynamicTextColor
                )
                HeaderButton(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    active = mainViewState == MainViewState.QUEUE,
                    onClick = { onSetMainViewState(if (mainViewState == MainViewState.QUEUE) MainViewState.ARTWORK else MainViewState.QUEUE) },
                    onLongClick = onOpenQueueScreen,
                    contentDescription = "Open queue view",
                    testTag = "header_queue_button",
                    isCoverOptimized = isCoverOptimized,
                    iconTint = dynamicTextColor
                )
                IconButton(onClick = onShowOptions) {
                    Icon(WitcherIcons.Options, null, tint = dynamicTextColor)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        val lifecycleOwner = LocalLifecycleOwner.current
        var showAlbumTitle by remember { mutableStateOf(false) }
        LaunchedEffect(track.id, lifecycleOwner) {
            showAlbumTitle = false

            if (track.album.isNotBlank() && !track.album.contains("Unknown", ignoreCase = true)) {
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (isActive) {
                        delay(5000.milliseconds) // 5.seconds
                        showAlbumTitle = !showAlbumTitle
                    }
                }
            }
        }

        AnimatedContent(
            targetState = if (showAlbumTitle) track.album.uppercase() else "NOW PLAYING",
            transitionSpec = { (slideInVertically { it } + fadeIn()).togetherWith(slideOutVertically { -it } + fadeOut()) },
            label = "Ticker"
        ) { text ->
            Text(
                text = text, style = MaterialTheme.typography.labelLarge,
                color = dynamicTextColor, fontWeight = FontWeight.Black,
                letterSpacing = 2.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        }

     /*   if (!isCoverOptimized) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isFlexMode) {
                    FilterChip(
                        selected = isFlexLyricsUnified,
                        onClick = onToggleFlexLyricsUnified,
                        label = { Text("Flex Lyrics Full", color = dynamicSecondaryTextColor) }
                    )
                }
                FilterChip(
                    selected = isAlbumClarityMode,
                    onClick = onToggleAlbumClarityMode,
                    label = { Text("Clear Mode", color = dynamicSecondaryTextColor) }
                )
            }
        }

      */
    }
}

@Composable
private fun SpotifyReauthBannerPlayer(
    onReauthorize: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "Spotify Reauthorization Required",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Approve Spotify App Remote access to continue playback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onReauthorize,
                modifier = Modifier.fillMaxWidth().height(40.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Re-authorize", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeaderButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    contentDescription: String,
    testTag: String? = null,
    isCoverOptimized: Boolean = false,
    iconTint: Color = Color.White
) {
    // FIX: Replaced IconButton with Box to prevent conflicting clickable modifiers
    Box(
        modifier = Modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(CircleShape)
            .background(if (active) iconTint.withSafeAlpha(0.24f) else Color.Transparent)
            .semantics { this.contentDescription = contentDescription }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(if (isCoverOptimized) 10.dp else 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = iconTint)
    }
}

internal fun calculateFullPlayerVortexBlurRadius(isVortexImmersive: Boolean): androidx.compose.ui.unit.Dp = 0.dp

internal fun calculateFullPlayerVortexScrimAlpha(isVortexImmersive: Boolean): Float =
    if (isVortexImmersive) 0f else 1f

internal fun calculateFullPlayerControlsAlpha(isVortexImmersive: Boolean): Float =
    if (isVortexImmersive) 0f else 1f

internal fun shouldShowFullPlayerControls(isVortexImmersive: Boolean): Boolean = !isVortexImmersive
