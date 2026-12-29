package com.tigerplayer.ui.equalizer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.ui.theme.TigerCyberCyan
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tigerplayer.engine.AudioReactiveFrame
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

private val CyberCyan = Color(0xFF00E5FF)
private val ToxicLime = Color(0xFF39FF14)
private val HotPink = Color(0xFFFF007F)
private val ElectricAmber = Color(0xFFFFD500)
private val NeonWhite = Color(0xFFF9FDFF)
private val NexusBg = Color(0xFF030308)

@Composable
fun AuralNexusScreen(
    viewModel: AuralNexusViewModel,
    onClose: () -> Unit
) {
    var isStudioMode by remember { mutableStateOf(false) }

    if (isStudioMode) {
        EqualizerHubView(
            isCoverScreen = false,
            onClose = { isStudioMode = false }
        )
        return
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val audioFrame by viewModel.audioReactiveFrame.collectAsStateWithLifecycle()
    val presets = remember { com.tigerplayer.data.local.CoverScreenEqPreset.entries.map { it.displayName } }

    com.tigerplayer.ui.theme.TigerDarkColorOverlay {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NexusBg)
        ) {
            NebulaBackground(
                points = uiState.frequencyResponseCurve,
                audioFrame = audioFrame,
                modifier = Modifier.fillMaxSize()
            )

            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Header(
                    currentMood = uiState.currentMood,
                    onSwitchToStudio = { isStudioMode = true },
                    onClose = onClose
                )

                NexusSpatialCanvas(
                    nodes = uiState.nodes,
                    curveBuffer = uiState.frequencyResponseCurve,
                    audioFrame = audioFrame,
                    modifier = Modifier.weight(1f),
                    onNodeDragged = viewModel::moveNode
                )

                Text(
                    text = "ACOUSTIC ALIGNMENTS",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonWhite.copy(alpha = 0.56f),
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp,
                    modifier = Modifier.padding(start = 24.dp, top = 24.dp, bottom = 8.dp)
                )
                NexusMoodPresetSelector(presets, uiState.currentMood, viewModel::setMoodPreset)
            }
        }
    }
}

@Composable
private fun Header(
    currentMood: String,
    onSwitchToStudio: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "AURAL NEXUS",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                color = NeonWhite
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = currentMood.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = CyberCyan,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(CyberCyan.copy(alpha = 0.15f))
                    .border(1.dp, CyberCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .bounceClick { onSwitchToStudio() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "STUDIO PEQ →",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = CyberCyan,
                    fontSize = 10.sp
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(NeonWhite.copy(alpha = 0.08f), CircleShape)
                    .bounceClick { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = NeonWhite)
            }
        }
    }
}

@Composable
internal fun NexusSpatialCanvas(
    nodes: List<SpatialNode>,
    curvePoints: List<Offset> = emptyList(),
    curveBuffer: FloatArray = FloatArray(0),
    audioFrame: AudioReactiveFrame,
    modifier: Modifier = Modifier,
    onNodeDragged: (String, Offset) -> Unit,
    onNodeDragStateChanged: (Boolean) -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val reactiveFrame by rememberUpdatedState(audioFrame)
    val scratchPath = remember { Path() }
    val onSurface = MaterialTheme.colorScheme.onSurface
    var activeDraggingNodeIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val updateNodeDragging: (String, Boolean) -> Unit = { id, dragging ->
        val updated = if (dragging) activeDraggingNodeIds + id else activeDraggingNodeIds - id
        if (updated != activeDraggingNodeIds) {
            activeDraggingNodeIds = updated
            onNodeDragStateChanged(updated.isNotEmpty())
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag("nexus_canvas")
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .shadow(20.dp, RoundedCornerShape(32.dp), spotColor = CyberCyan.copy(alpha = 0.24f))
            .glassEffect(RoundedCornerShape(32.dp))
            .border(1.dp, onSurface.copy(alpha = 0.10f), RoundedCornerShape(32.dp))
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val cx = widthPx * 0.5f
        val cy = heightPx * 0.5f
        val nodeCutoutColor = MaterialTheme.colorScheme.background

        Canvas(Modifier.fillMaxSize()) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f)

            for (i in 1..4) {
                drawCircle(
                    color = onSurface.copy(alpha = 0.08f / i),
                    radius = widthPx * 0.19f * i,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.8f, pathEffect = dashEffect)
                )
            }
            drawLine(onSurface.copy(0.10f), Offset(0f, cy), Offset(widthPx, cy), strokeWidth = 1.8f)
            drawLine(onSurface.copy(0.09f), Offset(cx, 0f), Offset(cx, heightPx), strokeWidth = 1.5f)

            // OPTIMIZED NEON TUBE RENDER
            scratchPath.rewind()
            if (curveBuffer.size >= 4) {
                buildSmoothCurvePath(
                    path = scratchPath,
                    points = curveBuffer,
                    width = size.width,
                    centerY = size.height * 0.5f,
                    yScale = size.height * 0.38f
                )
            } else if (curvePoints.isNotEmpty()) {
                buildSmoothCurvePath(
                    path = scratchPath,
                    points = curvePoints,
                    width = size.width,
                    centerY = size.height * 0.5f,
                    yScale = size.height * 0.38f
                )
            }
            val tubeGradient = Brush.horizontalGradient(listOf(HotPink, ElectricAmber, ToxicLime, CyberCyan))
            drawPath(scratchPath, tubeGradient, alpha = 0.14f, style = Stroke(42f, cap = StrokeCap.Round))
            drawPath(scratchPath, tubeGradient, alpha = 0.45f, style = Stroke(18f, cap = StrokeCap.Round))
            drawPath(scratchPath, tubeGradient, alpha = 0.95f, style = Stroke(6f, cap = StrokeCap.Round))
            drawPath(scratchPath, onSurface.copy(alpha = 0.85f), style = Stroke(2.1f, cap = StrokeCap.Round))

            val corePulse = (0.72f + reactiveFrame.bass * 0.9f).coerceIn(0.72f, 1.8f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(CyberCyan.copy(alpha = 0.30f + reactiveFrame.bass * 0.42f), Color.Transparent)
                ),
                center = Offset(cx, cy),
                radius = 38.dp.toPx() * corePulse
            )
            drawCircle(
                color = onSurface.copy(alpha = 0.90f),
                center = Offset(cx, cy),
                radius = 4.5.dp.toPx() + reactiveFrame.bass * 3.5.dp.toPx()
            )
        }

        nodes.forEach { node ->
            key(node.id) {
                var isDragging by remember(node.id) { mutableStateOf(false) }
                var dragOffset by remember(node.id) { mutableStateOf(node.spatialPos) }
                var dragTick by remember(node.id) { mutableIntStateOf(0) }

                LaunchedEffect(node.spatialPos) {
                    if (!isDragging) dragOffset = node.spatialPos
                }

                val targetPos = if (isDragging) dragOffset else node.spatialPos
                val animatedPos by animateOffsetAsState(
                    targetValue = targetPos,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 290f),
                    label = "nexus_node_${node.id}"
                )

                val px = cx + animatedPos.x * cx
                val py = cy + animatedPos.y * cy

                val bandPeak = nodeBandPeak(node.id, reactiveFrame)
                val glowIntensity = (0.20f + bandPeak * 0.80f).coerceIn(0.20f, 1f)

                DisposableEffect(node.id) {
                    onDispose { updateNodeDragging(node.id, false) }
                }

                Box(
                    modifier = Modifier
                        .testTag("nexus_node_${node.id}")
                        .offset(
                            with(LocalDensity.current) { px.toDp() - 34.dp },
                            with(LocalDensity.current) { py.toDp() - 34.dp }
                        )
                        .size(68.dp)
                        // Track active node IDs on Initial pass so multi-touch or node disposal never
                        // unlocks parent verticalScroll while another node is still being dragged.
                        .pointerInput(node.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    updateNodeDragging(node.id, event.changes.any { it.pressed })
                                }
                            }
                        }
                        .pointerInput(node.id) {
                            detectDragGestures(
                                onDragStart = {
                                    isDragging = true
                                    updateNodeDragging(node.id, true)
                                    dragOffset = node.spatialPos
                                    dragTick = 0
                                },
                                onDragEnd = {
                                    isDragging = false
                                    updateNodeDragging(node.id, false)
                                    val snapX = if (abs(dragOffset.x) < 0.07f) 0f else dragOffset.x
                                    val snapY = if (abs(dragOffset.y) < 0.07f) 0f else dragOffset.y
                                    val snapped = Offset(snapX, snapY)
                                    onNodeDragged(node.id, snapped)

                                    if (snapY == 0f || snapX == 0f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDragCancel = {
                                    isDragging = false
                                    updateNodeDragging(node.id, false)
                                    onNodeDragged(node.id, dragOffset)
                                }
                            ) { change, dragAmount ->
                                change.consume()

                                val newX = (dragOffset.x + dragAmount.x / cx).coerceIn(-1f, 1f)
                                val newY = (dragOffset.y + dragAmount.y / cy).coerceIn(-1f, 1f)
                                dragOffset = Offset(newX, newY)
                                onNodeDragged(node.id, dragOffset)

                                dragTick += 1
                                if (dragTick % 6 == 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(node.color.copy(alpha = 0.75f * glowIntensity), Color.Transparent)
                            ),
                            radius = size.width * (0.45f + glowIntensity * 0.5f)
                        )
                        drawCircle(color = node.color, radius = 12.dp.toPx())
                        drawCircle(color = nodeCutoutColor, radius = 6.dp.toPx())
                    }

                    Text(
                        text = node.label.uppercase(),
                        color = onSurface.copy(alpha = 0.92f),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.align(Alignment.BottomCenter).offset(y = 8.dp)
                    )

                if (isDragging) {
                    val clampedX = dragOffset.x.coerceIn(-1f, 1f)
                    val clampedY = dragOffset.y.coerceIn(-1f, 1f)
                    val t = (clampedX + 1f) * 0.5f
                    val currentFreq = SpatialNode.MIN_FREQ * (SpatialNode.MAX_FREQ / SpatialNode.MIN_FREQ).pow(t)
                    val currentGain = (-clampedY) * SpatialNode.MAX_GAIN_DB
                    val safeGain = if (abs(currentGain) < 0.05f) 0.0f else currentGain
                    val freqText = if (currentFreq >= 1000f) {
                        String.format(Locale.US, "%.1f kHz", currentFreq / 1000f)
                    } else {
                        String.format(Locale.US, "%.0f Hz", currentFreq)
                    }
                    val gainText = String.format(Locale.US, "%+.1f dB", safeGain)
                    val isZeroGainSnap = abs(clampedY) < 0.07f

                    val isNearTop = animatedPos.y < -0.6f
                    val tooltipOffsetX = when {
                        animatedPos.x < -0.7f -> 24.dp
                        animatedPos.x > 0.7f -> (-24).dp
                        else -> 0.dp
                    }

                    Surface(
                        modifier = Modifier
                            .align(if (isNearTop) Alignment.BottomCenter else Alignment.TopCenter)
                            .offset(
                                x = tooltipOffsetX,
                                y = if (isNearTop) 36.dp else (-38).dp
                            )
                            .glassEffect(RoundedCornerShape(12.dp))
                            .border(1.5.dp, node.color, RoundedCornerShape(12.dp))
                            .testTag("nexus_tooltip_${node.id}"),
                        color = Color(0xEE0B0C10),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(node.color)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = node.label.uppercase(Locale.US),
                                    color = node.color,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.8.sp
                                )
                            }
                            Text(
                                text = "$freqText | $gainText",
                                color = NeonWhite,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 0.5.sp,
                                maxLines = 1
                            )
                            if (isZeroGainSnap) {
                                Text(
                                    text = "0 dB FLAT SNAP",
                                    color = TigerCyberCyan,
                                    fontSize = 7.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.5.sp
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

@Composable
fun NexusMoodPresetSelector(
    presets: List<String>,
    selected: String,
    onSelectMood: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.padding(bottom = 32.dp),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(presets) { mood ->
            val active = mood == selected
            val bgColor by animateColorAsState(
                targetValue = if (active) CyberCyan else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                label = "nexus_preset_bg"
            )
            val textColor by animateColorAsState(
                targetValue = if (active) Color.Black else MaterialTheme.colorScheme.onSurface,
                label = "nexus_preset_text"
            )

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(bgColor)
                    .border(1.dp, if (active) Color.Transparent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), CircleShape)
                    .bounceClick { onSelectMood(mood) }
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = mood.uppercase(),
                    color = textColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

@Composable
private fun NebulaBackground(
    points: FloatArray,
    audioFrame: AudioReactiveFrame,
    modifier: Modifier = Modifier
) {
    val fluxGlow by animateFloatAsState(
        targetValue = (0.18f + audioFrame.flux * 0.78f).coerceIn(0.18f, 1f),
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 180f),
        label = "nebula_flux"
    )
    val energyWidth by animateFloatAsState(
        targetValue = 50f + audioFrame.energy * 120f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 210f),
        label = "nebula_width"
    )

    val cachedPath = remember { Path() }

    Canvas(modifier = modifier) {
        if (points.size < 4) return@Canvas

        cachedPath.rewind()
        buildSmoothCurvePath(
            path = cachedPath,
            points = points,
            width = size.width,
            centerY = size.height * 0.5f,
            yScale = size.height * 0.42f
        )

        val gradient = Brush.horizontalGradient(listOf(HotPink, ElectricAmber, ToxicLime, CyberCyan))

        drawPath(
            path = cachedPath,
            brush = gradient,
            style = Stroke(width = energyWidth * 1.95f, cap = StrokeCap.Round),
            alpha = 0.13f + fluxGlow * 0.18f
        )
        drawPath(
            path = cachedPath,
            brush = gradient,
            style = Stroke(width = energyWidth, cap = StrokeCap.Round),
            alpha = 0.2f + fluxGlow * 0.42f
        )
        drawPath(
            path = cachedPath,
            color = NeonWhite.copy(alpha = 0.72f),
            style = Stroke(width = 2.6f, cap = StrokeCap.Round)
        )
    }
}

private fun nodeBandPeak(nodeId: String, frame: AudioReactiveFrame): Float {
    return when (nodeId) {
        "sub" -> frame.bass
        "warmth", "presence" -> frame.mid
        "air" -> frame.treble
        else -> frame.energy
    }.coerceIn(0f, 1f)
}

private fun buildSmoothCurvePath(
    path: Path,
    points: FloatArray,
    width: Float,
    centerY: Float,
    yScale: Float
) {
    if (points.size < 4) return

    val firstX = points[0] * width
    val firstY = centerY + points[1] * yScale
    path.moveTo(firstX, firstY)

    var i = 2
    while (i < points.size) {
        val prevX = points[i - 2] * width
        val prevY = centerY + points[i - 1] * yScale
        val currX = points[i] * width
        val currY = centerY + points[i + 1] * yScale

        val controlX = (prevX + currX) * 0.5f
        path.cubicTo(controlX, prevY, controlX, currY, currX, currY)
        i += 2
    }
}

private fun buildSmoothCurvePath(
    path: Path,
    points: List<Offset>,
    width: Float,
    centerY: Float,
    yScale: Float
) {
    if (points.isEmpty()) return

    val first = points.first()
    path.moveTo(first.x * width, centerY + first.y * yScale)

    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val curr = points[i]

        val prevX = prev.x * width
        val prevY = centerY + prev.y * yScale
        val currX = curr.x * width
        val currY = centerY + curr.y * yScale

        val controlX = (prevX + currX) * 0.5f
        path.cubicTo(controlX, prevY, controlX, currY, currX, currY)
    }
}
