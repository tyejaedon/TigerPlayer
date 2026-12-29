package com.tigerplayer.ui.constellation

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.tigerplayer.constellation.ConstellationPhysics
import com.tigerplayer.constellation.NodeType
import com.tigerplayer.constellation.PositionedNode
import com.tigerplayer.constellation.TopTrackEntry
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flowOf
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ConstellationScreen(
    viewModel: ConstellationViewModel,
    onClose: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // --- MAP-STYLE CAMERA ENGINE ---
    // Start at cohesive scale for reeled-in galaxy
    val cameraScale = remember { Animatable(0.45f) }
    val cameraPan = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    // Static background depth layers - generated once per screen instance, never touched by the
    // camera engine directly, only read with a slower parallax factor at draw time.
    val farStarfield = remember { generateStarfield(count = 90, seed = 1, radius = 2200f) }
    val nearStarfield = remember { generateStarfield(count = 50, seed = 2, radius = 1400f) }

    var focusedNodeId by remember { mutableStateOf<String?>(null) }

    // --- CONTINUOUS TIME ENGINE ---
    val infiniteTransition = rememberInfiniteTransition(label = "TimeEngine")
    val timeClock by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(100000, easing = LinearEasing)), label = "OrbitalTime"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF030508)) // Deep Void Space
    ) {
        when (val state = uiState) {
            is ConstellationState.Loading -> ConstellationLoadingState()
            is ConstellationState.Error -> ErrorState(state.message, onClose)
            is ConstellationState.Success -> {
                val focusedNode = focusedNodeId?.let { state.nodes[it] }
                val focusedArtistName = focusedNode
                    ?.takeIf { it.type == NodeType.ARTIST }
                    ?.label
                val focusedTrackNode = focusedNode?.takeIf { it.type == NodeType.TRACK }
                val isSunFocused = focusedNode?.type == NodeType.GALAXY_CORE
                val selectedArtistFlow = remember(focusedArtistName) {
                    focusedArtistName
                        ?.let(viewModel::observeArtistReading)
                        ?: flowOf(null)
                }
                val selectedArtistReading by selectedArtistFlow.collectAsStateWithLifecycle(initialValue = null)

                LaunchedEffect(focusedArtistName) {
                    focusedArtistName?.let(viewModel::prefetchArtistReading)
                }

                val artistNodeCount = state.nodes.values.count { it.type == NodeType.ARTIST }
                val albumNodeCount = state.nodes.values.count { it.type == NodeType.ALBUM }
                val trackNodeCount = state.nodes.values.count { it.type == NodeType.TRACK }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 🔥 MULTI-TOUCH GESTURE DETECTOR
                        .pointerInput(Unit) {
                            detectTransformGestures { _, panChange, zoomChange, _ ->
                                scope.launch {
                                    val newScale = (cameraScale.value * zoomChange).coerceIn(0.05f, 2.5f)
                                    cameraScale.snapTo(newScale)
                                    cameraPan.snapTo(cameraPan.value + panChange)
                                }
                            }
                        }
                        // 🔥 DOUBLE-TAP TO WARP
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = { tapOffset ->
                                    val center = Offset(size.width / 2f, size.height / 2f)

                                    val tappedNode = state.nodes.values.find { node ->
                                        if (node.type == NodeType.GALAXY_CORE) return@find false
                                        val realPos = ConstellationPhysics.calculatePosition(node, timeClock, state.nodes)
                                        val screenPos = Offset(
                                            center.x + (realPos.x * cameraScale.value) + cameraPan.value.x,
                                            center.y + (realPos.y * cameraScale.value) + cameraPan.value.y
                                        )
                                        val visualRadius = node.weight * cameraScale.value.coerceIn(0.6f, 1.5f)
                                        (tapOffset - screenPos).getDistance() <= visualRadius * 1.5f
                                    }

                                    if (tappedNode != null) {
                                        focusedNodeId = tappedNode.id
                                        scope.launch {
                                            val targetScale = if (tappedNode.type == NodeType.ALBUM) 1.2f else 0.8f
                                            val nodePos = ConstellationPhysics.calculatePosition(tappedNode, timeClock, state.nodes)

                                            cameraScale.animateTo(targetScale, spring(stiffness = Spring.StiffnessLow))
                                            cameraPan.animateTo(-nodePos * targetScale, spring(stiffness = Spring.StiffnessLow))
                                        }
                                    }
                                },
                                onTap = {
                                    focusedNodeId = null
                                }
                            )
                        }
                ) {
                    // --- 0. PARALLAX STARFIELD (DEPTH BACKDROP) ---
                    // Two depth layers drifting slower than the foreground nodes, plus a gentle
                    // twinkle, so panning/zooming reads as moving through real depth rather than
                    // a flat plane of icons.
                    val starTwinkle by infiniteTransition.animateFloat(
                        initialValue = 0f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
                        label = "StarTwinkle"
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        farStarfield.forEach { star ->
                            drawStar(star, center, cameraScale.value, cameraPan.value, starTwinkle, depthFactor = 0.12f)
                        }
                        nearStarfield.forEach { star ->
                            drawStar(star, center, cameraScale.value, cameraPan.value, starTwinkle, depthFactor = 0.32f)
                        }
                    }

                    // --- 1. ASTRONOMICAL TRAJECTORIES & LINKS (CANVAS) ---
                    val orbitStroke = remember {
                        Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(20f, 20f)))
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val scale = cameraScale.value
                        val pan = cameraPan.value

                        // Orbital Rings
                        state.nodes.values.forEach { node ->
                            if (node.orbitRadius > 0f && node.type != NodeType.TRACK) {
                                val orbitCenter = if (node.orbitCenterId != null) {
                                    val centerNode = state.nodes[node.orbitCenterId]
                                    if (centerNode != null) {
                                        ConstellationPhysics.calculatePosition(centerNode, timeClock, state.nodes)
                                    } else {
                                        node.baseOrbitCenter
                                    }
                                } else node.baseOrbitCenter

                                val screenCenter = Offset(
                                    center.x + (orbitCenter.x * scale) + pan.x,
                                    center.y + (orbitCenter.y * scale) + pan.y
                                )

                                drawCircle(
                                    color = node.color.copy(alpha = 0.08f),
                                    radius = node.orbitRadius * scale,
                                    center = screenCenter,
                                    style = orbitStroke
                                )
                            }
                        }

                        // Neural Tethers (Edges)
                        state.edges.forEach { edge ->
                            val src = state.nodes[edge.sourceId]
                            val tgt = state.nodes[edge.targetId]
                            if (src != null && tgt != null) {
                                val srcReal = ConstellationPhysics.calculatePosition(src, timeClock, state.nodes)
                                val tgtReal = ConstellationPhysics.calculatePosition(tgt, timeClock, state.nodes)

                                val srcScreen = Offset(center.x + (srcReal.x * scale) + pan.x, center.y + (srcReal.y * scale) + pan.y)
                                val tgtScreen = Offset(center.x + (tgtReal.x * scale) + pan.x, center.y + (tgtReal.y * scale) + pan.y)

                                val isFocused = focusedNodeId == null || focusedNodeId == src.id || focusedNodeId == tgt.id
                                val lineAlpha = if (isFocused) edge.strength else 0.02f

                                drawLine(
                                    brush = Brush.linearGradient(listOf(src.color.copy(alpha = lineAlpha), tgt.color.copy(alpha = lineAlpha))),
                                    start = srcScreen,
                                    end = tgtScreen,
                                    strokeWidth = if (isFocused) 4f else 1f
                                )
                            }
                        }
                    }

                    // --- 2. CELESTIAL BODIES (COMPOSE NODES) ---
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val density = LocalDensity.current
                        val canvasCenter = Offset(constraints.maxWidth / 2f, constraints.maxHeight / 2f)
                        val visualScale = cameraScale.value.coerceIn(0.6f, 1.5f)

                        // --- 2a. THE SUN (Galaxy Core - the source of gravitational pull) ---
                        // Always rendered, regardless of camera zoom, so there's always a
                        // stable visual anchor at the center of the universe.
                        state.nodes.values.firstOrNull { it.type == NodeType.GALAXY_CORE }?.let { sun ->
                            val isFocused = focusedNodeId == null || focusedNodeId == sun.id
                            val targetAlpha = if (isFocused) 1f else 0.35f
                            val animatedAlpha by animateFloatAsState(targetValue = targetAlpha, label = "sunAlpha")
                            val sunRadiusDp = (60f * visualScale).coerceIn(40f, 110f).dp
                            val sunRadiusPx = with(density) { sunRadiusDp.toPx() }

                            val realPos = ConstellationPhysics.calculatePosition(sun, timeClock, state.nodes)
                            val screenX = canvasCenter.x + (realPos.x * cameraScale.value) + cameraPan.value.x
                            val screenY = canvasCenter.y + (realPos.y * cameraScale.value) + cameraPan.value.y

                            Box(
                                modifier = Modifier
                                    .graphicsLayer {
                                        translationX = screenX - sunRadiusPx
                                        translationY = screenY - sunRadiusPx
                                        alpha = animatedAlpha
                                    }
                                    .size(sunRadiusDp * 2)
                            ) {
                                SunNodeRenderer(onClick = { focusedNodeId = sun.id })
                            }
                        }

                        state.nodes.values.filter { it.type != NodeType.GALAXY_CORE }.forEach { node ->

                            val isVisible = when (node.type) {
                                NodeType.ARTIST -> true
                                NodeType.ALBUM -> cameraScale.value > 0.25f
                                NodeType.TRACK -> true
                                else -> false
                            }

                            if (isVisible) {
                                val isFocused = focusedNodeId == null || focusedNodeId == node.id || node.orbitCenterId == focusedNodeId
                                val targetAlpha = if (isFocused) 1f else 0.3f
                                val animatedAlpha by animateFloatAsState(targetValue = targetAlpha, label = "alpha")

                                // Floor the visual radius per node type so low-importance nodes
                                // (especially deep-catalog tracks) never shrink to invisibility -
                                // the artwork inside must stay legible at any zoom level.
                                val nodeRadiusDp = (node.weight * visualScale).coerceAtLeast(minNodeRadius(node.type)).dp
                                val nodeRadiusPx = with(density) { nodeRadiusDp.toPx() }

                                val realPos = ConstellationPhysics.calculatePosition(node, timeClock, state.nodes)
                                val screenX = canvasCenter.x + (realPos.x * cameraScale.value) + cameraPan.value.x
                                val screenY = canvasCenter.y + (realPos.y * cameraScale.value) + cameraPan.value.y

                                // Cull off-screen nodes to maintain 120fps performance
                                if (screenX > -500f && screenX < canvasCenter.x * 2 + 500f &&
                                    screenY > -500f && screenY < canvasCenter.y * 2 + 500f) {

                                    Box(
                                        modifier = Modifier
                                            .graphicsLayer {
                                                translationX = screenX - nodeRadiusPx
                                                translationY = screenY - nodeRadiusPx
                                                alpha = animatedAlpha
                                            }
                                            .size(nodeRadiusDp * 2)
                                    ) {
                                        CelestialNodeRenderer(
                                            node = node,
                                            visualScale = visualScale,
                                            onClick = { focusedNodeId = node.id }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val focusedAlbumNode = focusedNode?.takeIf { it.type == NodeType.ALBUM }

                // --- 3. UI OVERLAY ---
                ConstellationOverlay(
                    insight = state.insight,
                    isSunFocused = isSunFocused,
                    selectedArtistReading = selectedArtistReading,
                    selectedArtistTopTracks = focusedNode?.takeIf { it.type == NodeType.ARTIST }?.topTracks ?: emptyList(),
                    selectedAlbumNode = focusedAlbumNode,
                    selectedTrackNode = focusedTrackNode,
                    artistNodeCount = artistNodeCount,
                    albumNodeCount = albumNodeCount,
                    trackNodeCount = trackNodeCount,
                    onClose = onClose,
                    onRefresh = { viewModel.refreshUniverse() },
                    onRecenter = {
                        scope.launch {
                            cameraScale.animateTo(0.45f, spring(stiffness = Spring.StiffnessLow))
                            cameraPan.animateTo(Offset.Zero, spring(stiffness = Spring.StiffnessLow))
                            focusedNodeId = null
                        }
                    }
                )
            }
        }
    }
}

/**
 * Minimum on-screen radius (in dp-equivalent pixels) for each node type, so low-importance
 * nodes - especially deep-catalog tracks - never shrink below a size where their artwork is
 * illegible.
 */
private fun minNodeRadius(type: NodeType): Float = when (type) {
    NodeType.ARTIST -> 34f
    NodeType.ALBUM -> 22f
    NodeType.TRACK -> 16f
    NodeType.GALAXY_CORE -> 40f
}

/** A single background star for the parallax depth backdrop, in fixed "world" coordinates. */
private data class ParallaxStar(
    val worldPos: Offset,
    val radius: Float,
    val baseAlpha: Float,
    val twinklePhase: Float
)

/** Deterministic (seeded) star scatter across a wide field, so it never flickers on recomposition. */
private fun generateStarfield(count: Int, seed: Int, radius: Float): List<ParallaxStar> {
    val random = Random(seed)
    return List(count) {
        val angle = random.nextFloat() * (2 * Math.PI).toFloat()
        val distance = random.nextFloat() * radius
        ParallaxStar(
            worldPos = Offset(cos(angle) * distance, sin(angle) * distance),
            radius = 0.6f + random.nextFloat() * 1.8f,
            baseAlpha = 0.25f + random.nextFloat() * 0.5f,
            twinklePhase = random.nextFloat()
        )
    }
}

/**
 * Draws one background star at [depthFactor] of the foreground camera's scale/pan, so shallower
 * layers appear to drift past faster than deeper ones - a cheap but effective parallax depth cue.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStar(
    star: ParallaxStar,
    center: Offset,
    cameraScale: Float,
    cameraPan: Offset,
    twinkle: Float,
    depthFactor: Float
) {
    val screenPos = Offset(
        center.x + (star.worldPos.x * cameraScale * depthFactor) + (cameraPan.x * depthFactor),
        center.y + (star.worldPos.y * cameraScale * depthFactor) + (cameraPan.y * depthFactor)
    )
    val twinkleAlpha = star.baseAlpha * (0.6f + 0.4f * kotlin.math.sin((twinkle + star.twinklePhase) * 2 * Math.PI.toFloat()).let { (it + 1f) / 2f })
    drawCircle(color = Color.White.copy(alpha = twinkleAlpha.coerceIn(0f, 1f)), radius = star.radius, center = screenPos)
}

// =====================================================================
// RENDERING COMPONENTS
// =====================================================================

/**
 * The central "Sun" - the galaxy's gravitational anchor. Always rendered at the origin,
 * regardless of zoom, so there is always a stable, tappable center to the universe. Tapping
 * it surfaces the structured "Cosmic Insight" summary in the overlay panel.
 */
@Composable
fun SunNodeRenderer(onClick: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(label = "sunPulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.88f, targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "sunPulseScale"
    )

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Outer corona glow
        Box(
            modifier = Modifier
                .fillMaxSize(0.95f)
                .graphicsLayer { scaleX = pulse; scaleY = pulse }
                .background(
                    Brush.radialGradient(listOf(Color(0xFFFFE9A8).copy(alpha = 0.35f), Color.Transparent)),
                    CircleShape
                )
        )
        // Sun core
        Box(
            modifier = Modifier
                .fillMaxSize(0.55f)
                .shadow(32.dp, CircleShape, spotColor = Color(0xFFFFD54F))
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(Color.White, Color(0xFFFFD54F), Color(0xFFFF8F00)))
                )
                .bounceClick { onClick() }
        )
        // Name plate
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = 28.dp)
                .wrapContentWidth(unbounded = true)
                .glassEffect(RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = "GALAXY CORE",
                color = Color(0xFFFFD54F),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun CelestialNodeRenderer(node: PositionedNode, visualScale: Float, onClick: () -> Unit) {
    val shape = if (node.type == NodeType.ALBUM) RoundedCornerShape(20) else CircleShape
    val nodeImage = node.imageUrl?.takeIf { it.isNotBlank() }
    val context = LocalContext.current
    var extractedImageColor by remember(node.id, nodeImage) { mutableStateOf<Color?>(null) }
    val accentColor = extractedImageColor ?: node.color
    val imageRequest = remember(nodeImage, node.type, context) {
        if (nodeImage == null || node.type != NodeType.ARTIST) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(nodeImage)
                .crossfade(800)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .allowHardware(false)
                .listener(onSuccess = { _, result ->
                    val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                    bitmap?.let { b ->
                        Palette.from(b).generate { palette ->
                            val colorInt = palette?.vibrantSwatch?.rgb
                                ?: palette?.dominantSwatch?.rgb
                                ?: palette?.mutedSwatch?.rgb
                            if (colorInt != null) {
                                extractedImageColor = Color(colorInt)
                            }
                        }
                    }
                })
                .build()
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // Star Core Image
        if (nodeImage != null) {
            AsyncImage(
                model = imageRequest ?: nodeImage,
                contentDescription = node.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize(0.82f)
                    .shadow(if (node.type == NodeType.ARTIST) 24.dp else 8.dp, shape, spotColor = accentColor)
                    .clip(shape)
                    .border(if (node.type == NodeType.ARTIST) 2.dp else 1.dp, accentColor.copy(alpha = 0.8f), shape)
                    .bounceClick { onClick() }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize(0.82f)
                    .shadow(if (node.type == NodeType.ARTIST) 24.dp else 8.dp, shape, spotColor = accentColor)
                    .clip(shape)
                    .background(Brush.radialGradient(listOf(accentColor.copy(alpha = 0.7f), Color(0xFF0B0D10))))
                    .border(if (node.type == NodeType.ARTIST) 2.dp else 1.dp, accentColor.copy(alpha = 0.8f), shape)
                    .bounceClick { onClick() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Floating Data Badge (Planets/Albums)
        if (node.type == NodeType.ALBUM && visualScale > 0.8f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 8.dp, y = (-8).dp)
                    .background(Color.Black.copy(alpha = 0.8f), CircleShape)
                    .border(1.dp, node.color, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${node.playCount}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        // Floating Name Plate - unbounded width so an artist's full name is never clipped by
        // the node's own (potentially small) bounding box.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = 20.dp)
                .wrapContentWidth(unbounded = true)
                .glassEffect(RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = node.label,
                color = Color.White,
                style = if (node.type == NodeType.ARTIST) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
                fontWeight = if (node.type == NodeType.ARTIST) FontWeight.Black else FontWeight.Bold,
                maxLines = if (node.type == NodeType.ARTIST) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = node.type == NodeType.ARTIST,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun ConstellationOverlay(
    insight: GalaxyInsight,
    isSunFocused: Boolean,
    selectedArtistReading: ConstellationArtistReading?,
    selectedArtistTopTracks: List<TopTrackEntry>,
    selectedAlbumNode: PositionedNode? = null,
    selectedTrackNode: PositionedNode?,
    artistNodeCount: Int,
    albumNodeCount: Int,
    trackNodeCount: Int,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    onRecenter: () -> Unit
) {
    var isInsightExpanded by rememberSaveable { mutableStateOf(true) }

    val panelTitle = when {
        isSunFocused -> "COSMIC INSIGHT"
        selectedArtistReading != null -> "ARTIST SIGNAL"
        selectedAlbumNode != null -> "ALBUM SIGNAL"
        selectedTrackNode != null -> "TRACK SIGNAL"
        else -> "GALAXY GUIDE"
    }

    val collapsedSummary = when {
        isSunFocused -> "Cosmic Insight • ${insight.densityPercent}% density"
        selectedArtistReading != null ->
            "${selectedArtistReading.artistName} • ${selectedArtistReading.playCount} plays • ${selectedArtistReading.minutesListened} min"
        selectedAlbumNode != null -> {
            val estMinutes = (selectedAlbumNode.playCount * 3.5f).toInt()
            "${selectedAlbumNode.label} • ${selectedAlbumNode.playCount} plays • ~$estMinutes min"
        }
        selectedTrackNode != null ->
            "${selectedTrackNode.label} • ${selectedTrackNode.playCount} plays"
        else -> "Tap the Sun, a star, an album, or a track for details"
    }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(24.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, modifier = Modifier.background(Color.White.copy(alpha = 0.1f), CircleShape)) {
                Icon(Icons.Default.Close, "Close", tint = Color.White)
            }
            Text("COGNITIVE GALAXY", color = Color.White.copy(alpha = 0.5f), letterSpacing = 2.sp, fontWeight = FontWeight.Black)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onRefresh, modifier = Modifier.background(Color.White.copy(alpha = 0.1f), CircleShape)) {
                    Icon(Icons.Rounded.Refresh, "Refresh", tint = Color.White)
                }
                IconButton(onClick = onRecenter, modifier = Modifier.background(Color.White.copy(alpha = 0.1f), CircleShape)) {
                    Icon(Icons.Rounded.FilterCenterFocus, "Recenter", tint = Color.White)
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Collapsible so the starfield can be viewed unobstructed - defaults open, but the user's
        // choice persists across configuration changes via rememberSaveable.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(24.dp, RoundedCornerShape(20.dp), spotColor = Color(0xFFB388FF))
                .background(Color(0xFF121212).copy(alpha = 0.8f), RoundedCornerShape(20.dp))
                .border(1.dp, Color(0xFFB388FF).copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                .clickable(enabled = !isInsightExpanded) { isInsightExpanded = true }
                .padding(if (isInsightExpanded) 20.dp else 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(if (isInsightExpanded) 48.dp else 36.dp).background(Color(0xFFB388FF).copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFFB388FF))
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(panelTitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFFB388FF), fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    if (!isInsightExpanded) {
                        Text(
                            text = collapsedSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = { isInsightExpanded = !isInsightExpanded }) {
                    Icon(
                        imageVector = if (isInsightExpanded) WitcherIcons.Collapse else WitcherIcons.Expand,
                        contentDescription = if (isInsightExpanded) "Collapse insight panel" else "Expand insight panel",
                        tint = Color.White.copy(alpha = 0.7f)
                    )
                }
            }

            AnimatedVisibility(visible = isInsightExpanded) {
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Spacer(modifier = Modifier.height(10.dp))

                    when {
                        isSunFocused -> GalaxyInsightDetails(insight)
                        selectedArtistReading != null -> ArtistReadingDetails(selectedArtistReading, selectedArtistTopTracks)
                        selectedAlbumNode != null -> AlbumReadingDetails(selectedAlbumNode)
                        selectedTrackNode != null -> TrackReadingDetails(selectedTrackNode)
                        else -> {
                            Text(
                                text = "Tap the Sun for cosmic insight, a star for artist stats, an album for album stats, or a track for song stats.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                lineHeight = 20.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Currently mapping $artistNodeCount artists, $albumNodeCount albums, and $trackNodeCount tracks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Readable, row-based rendering of the galaxy-wide insight - shown when the Sun is tapped. */
@Composable
private fun GalaxyInsightDetails(insight: GalaxyInsight) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InsightRow(label = "Galaxy density", value = "${insight.densityPercent}%")
        InsightRow(label = "Artists mapped", value = "${insight.artistCount}")
        InsightRow(label = "Albums mapped", value = "${insight.albumCount}")
        InsightRow(label = "Tracks mapped", value = "${insight.trackCount}")
        insight.topArtistName?.let { name ->
            InsightRow(label = "Top artist signal", value = "$name (${insight.topArtistPlays} plays)")
        }
        InsightRow(label = "Active orbit clusters", value = "${insight.clusterCount}")
    }
}

/** A single label/value line used to present insight data as scannable rows instead of prose. */
@Composable
private fun InsightRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.7f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End
        )
    }
}

/** Artist stats block - shown when an artist star is tapped. Top songs replace the bio snippet. */
@Composable
private fun ArtistReadingDetails(artist: ConstellationArtistReading, topTracks: List<TopTrackEntry>) {
    Text(
        text = "${artist.artistName} • ${artist.playCount} plays • ${artist.minutesListened} min",
        style = MaterialTheme.typography.titleSmall,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    Text(
        text = "${formatPercent(artist.listeningSharePercent)} of lifetime listening",
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = 0.78f)
    )
    val genreLabel = artist.genres.take(3).joinToString(" • ")
    if (genreLabel.isNotBlank()) {
        Text(
            text = genreLabel,
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFFB388FF),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    if (topTracks.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "TOP SONGS",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            topTracks.forEachIndexed { index, track ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${index + 1}. ${track.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${track.playCount} plays",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

/** Album stats block - shown when an album node is tapped. */
@Composable
private fun AlbumReadingDetails(album: PositionedNode) {
    Text(
        text = album.label,
        style = MaterialTheme.typography.titleSmall,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
    album.artistName?.takeIf { it.isNotBlank() }?.let { artistName ->
        Text(
            text = artistName,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    val estMinutes = (album.playCount * 3.5f).toInt()
    InsightRow(label = "Total play count", value = "${album.playCount} plays")
    InsightRow(label = "Estimated listening time", value = "~$estMinutes min")
}

/** Song stats block - shown when a track node is tapped, including in collapsed mode. */
@Composable
private fun TrackReadingDetails(track: PositionedNode) {
    Text(
        text = track.label,
        style = MaterialTheme.typography.titleSmall,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
    track.artistName?.takeIf { it.isNotBlank() }?.let { artistName ->
        Text(
            text = artistName,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(modifier = Modifier.height(6.dp))
    InsightRow(label = "Play count", value = "${track.playCount}")
}

private fun formatPercent(value: Float): String {
    return "${String.format(java.util.Locale.US, "%.1f", value)}%"
}

@Composable
fun ConstellationLoadingState() {
    val transition = rememberInfiniteTransition(label = "loading")
    val rotation by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "spin"
    )

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .graphicsLayer { rotationZ = rotation }
                    .background(Brush.sweepGradient(listOf(Color(0xFFB388FF), Color.Transparent)), CircleShape)
            ) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.fillMaxSize().padding(16.dp), strokeWidth = 2.dp)
            }
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "CALCULATING ORBITAL MECHANICS...",
                color = Color.White.copy(alpha = 0.7f),
                letterSpacing = 3.sp,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
fun ErrorState(message: String, onClose: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Icon(Icons.Default.Close, null, tint = Color(0xFFFF5252), modifier = Modifier.size(64.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text(message, color = Color.White, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.1f))) {
                Text("RETURN", color = Color.White)
            }
        }
    }
}
