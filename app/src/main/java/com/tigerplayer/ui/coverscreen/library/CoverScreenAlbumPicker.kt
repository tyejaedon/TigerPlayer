package com.tigerplayer.ui.coverscreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.tigerplayer.R
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.engine.playback.PlaybackQueuePolicy
import com.tigerplayer.ui.coverscreen.core.rememberArtworkAccent
import com.tigerplayer.ui.library.MultiAlbumSelectionBar
import com.tigerplayer.ui.library.SelectionOrderBadge
import com.tigerplayer.ui.theme.aardBlue
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import com.tigerplayer.utils.ArtistUtils
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/**
 * Resolves the carousel page index to restore when a collection changes or recomposes.
 * Prefers matching [anchorId] so filtering/refreshing keeps the same item centered;
 * otherwise clamps [fallbackIndex] into the valid range.
 */
internal fun resolveCarouselIndex(
    ids: List<String>,
    anchorId: String?,
    fallbackIndex: Int
): Int {
    if (ids.isEmpty()) return 0
    if (!anchorId.isNullOrEmpty()) {
        val anchorMatch = ids.indexOf(anchorId)
        if (anchorMatch >= 0) return anchorMatch
    }
    return fallbackIndex.coerceIn(0, ids.lastIndex)
}

/**
 * Extracts a single uppercase alphanumeric character for the scrubber bubble indicator.
 */
internal fun extractCarouselInitial(title: String): String {
    val first = title.trim().firstOrNull { it.isLetterOrDigit() } ?: return "#"
    return first.uppercaseChar().toString()
}

/**
 * Maps a normalized vertical scrubber fraction `[0f..1f]` to a valid item index.
 */
internal fun scrubberFractionToIndex(fraction: Float, totalCount: Int): Int {
    if (totalCount <= 1) return 0
    return (fraction.coerceIn(0f, 1f) * (totalCount - 1)).roundToInt().coerceIn(0, totalCount - 1)
}

internal fun shouldRestoreCarouselAnchor(
    isSearchFiltered: Boolean,
    isScrollInProgress: Boolean
): Boolean = !isSearchFiltered && !isScrollInProgress

internal fun shouldPersistCarouselAnchor(isSearchFiltered: Boolean): Boolean = !isSearchFiltered

internal fun coverScreenAlbumKey(albumName: String, artistName: String): String {
    val normAlbum = PlaybackQueuePolicy.normalizeAlbumKey(albumName)
    val normArtist = ArtistUtils.getBaseArtist(artistName).trim().lowercase()
    return "$normAlbum\u0000$normArtist"
}

private data class AlbumStageSummary(
    val album: CoverScreenAlbum,
    val index: Int,
    val total: Int
)

@Composable
internal fun AlbumPicker(
    albums: List<CoverScreenAlbum>,
    state: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
    useCarousel: Boolean = true,
    isSearchFiltered: Boolean = false,
    initialCarouselPage: Int = 0,
    initialCarouselAnchorId: String? = null,
    onCarouselPositionChanged: (index: Int, anchorId: String?) -> Unit = { _, _ -> },
    onAlbumSelected: (CoverScreenAlbum) -> Unit,
    onPlayAlbums: ((List<CoverScreenAlbum>) -> Unit)? = null,
    onPlayAlbumsNext: ((List<CoverScreenAlbum>) -> Unit)? = null,
    onQueueAlbums: ((List<CoverScreenAlbum>) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val supportsMultiSelect = onPlayAlbums != null || onPlayAlbumsNext != null || onQueueAlbums != null
    var selectedAlbumKeys by remember { mutableStateOf<List<String>>(emptyList()) }

    if (albums.isEmpty()) {
        EmptyLibraryMessage(stringResource(R.string.coverscreen_empty_albums))
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            if (useCarousel) {
                CoverScreenAlbumCarousel(
                    albums = albums,
                    isSearchFiltered = isSearchFiltered,
                    initialPage = initialCarouselPage,
                    initialAnchorId = initialCarouselAnchorId,
                    onPositionChanged = onCarouselPositionChanged,
                    selectedAlbumKeys = selectedAlbumKeys,
                    supportsMultiSelect = supportsMultiSelect,
                    onAlbumClick = { album ->
                        val albumKey = coverScreenAlbumKey(album.name, album.artistId)
                        if (selectedAlbumKeys.isNotEmpty()) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedAlbumKeys = PlaybackQueuePolicy.toggleOrderedSelection(selectedAlbumKeys, albumKey)
                        } else {
                            onAlbumSelected(album)
                        }
                    },
                    onAlbumLongClick = if (supportsMultiSelect) {
                        { album ->
                            val albumKey = coverScreenAlbumKey(album.name, album.artistId)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedAlbumKeys = PlaybackQueuePolicy.toggleOrderedSelection(selectedAlbumKeys, albumKey)
                        }
                    } else null
                )
            } else {
                LazyVerticalGrid(
                    state = state,
                    columns = GridCells.Adaptive(minSize = 136.dp),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 12.dp,
                        bottom = if (selectedAlbumKeys.isNotEmpty()) 76.dp else 12.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(albums, key = CoverScreenAlbum::id) { album ->
                        val albumKey = coverScreenAlbumKey(album.name, album.artistId)
                        val orderIndex = selectedAlbumKeys.indexOf(albumKey).takeIf { it >= 0 }?.plus(1)
                        CoverScreenAlbumCard(
                            album = album,
                            selectionOrder = orderIndex,
                            modifier = Modifier.testTag(CoverScreenTestTags.libraryAlbum(album.id)),
                            onLongClick = if (supportsMultiSelect) {
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selectedAlbumKeys = PlaybackQueuePolicy.toggleOrderedSelection(selectedAlbumKeys, albumKey)
                                }
                            } else null,
                            onClick = {
                                if (selectedAlbumKeys.isNotEmpty()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedAlbumKeys = PlaybackQueuePolicy.toggleOrderedSelection(selectedAlbumKeys, albumKey)
                                } else {
                                    onAlbumSelected(album)
                                }
                            }
                        )
                    }
                }
            }

            if (selectedAlbumKeys.isNotEmpty()) {
                val selectedAlbums = remember(selectedAlbumKeys, albums) {
                    val byKey = albums.associateBy { coverScreenAlbumKey(it.name, it.artistId) }
                    selectedAlbumKeys.mapNotNull { byKey[it] }
                }
                MultiAlbumSelectionBar(
                    selectedCount = selectedAlbums.size,
                    accentColor = MaterialTheme.aardBlue,
                    onPlay = {
                        onPlayAlbums?.invoke(selectedAlbums)
                        selectedAlbumKeys = emptyList()
                    },
                    onPlayNext = {
                        onPlayAlbumsNext?.invoke(selectedAlbums)
                        selectedAlbumKeys = emptyList()
                    },
                    onAddToQueue = {
                        onQueueAlbums?.invoke(selectedAlbums)
                        selectedAlbumKeys = emptyList()
                    },
                    onClear = { selectedAlbumKeys = emptyList() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoverScreenAlbumCarousel(
    albums: List<CoverScreenAlbum>,
    isSearchFiltered: Boolean,
    initialPage: Int,
    initialAnchorId: String?,
    onPositionChanged: (index: Int, anchorId: String?) -> Unit,
    selectedAlbumKeys: List<String>,
    supportsMultiSelect: Boolean,
    onAlbumClick: (CoverScreenAlbum) -> Unit,
    onAlbumLongClick: ((CoverScreenAlbum) -> Unit)?
) {
    val albumIds = remember(albums) { albums.map(CoverScreenAlbum::id) }
    val resolvedInitialPage = remember(albumIds, initialAnchorId, initialPage) {
        resolveCarouselIndex(albumIds, initialAnchorId, initialPage)
    }
    val pagerState = rememberPagerState(
        initialPage = resolvedInitialPage,
        pageCount = { albums.size }
    )
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // Keep restored anchor synced when search clears or library reloads while user is idle.
    LaunchedEffect(albumIds, isSearchFiltered) {
        if (!shouldRestoreCarouselAnchor(isSearchFiltered, pagerState.isScrollInProgress)) return@LaunchedEffect
        val target = resolveCarouselIndex(albumIds, initialAnchorId, pagerState.currentPage)
        if (target != pagerState.currentPage && target in albums.indices) {
            pagerState.scrollToPage(target)
        }
    }

    // Persist settled index + anchor ID only when browsing unfiltered so search never overwrites the browse anchor.
    LaunchedEffect(pagerState, albumIds, isSearchFiltered) {
        if (!shouldPersistCarouselAnchor(isSearchFiltered)) return@LaunchedEffect
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val clamped = settled.coerceIn(0, albums.lastIndex.coerceAtLeast(0))
                onPositionChanged(clamped, albums.getOrNull(clamped)?.id)
            }
    }

    val activeIndex = pagerState.currentPage.coerceIn(0, albums.lastIndex)
    val activeAlbum = albums[activeIndex]
    val fallbackAccent = MaterialTheme.aardBlue
    val rawAccent = rememberArtworkAccent(
        imageModel = activeAlbum.artworkUrl,
        fallback = fallbackAccent
    )
    val animatedAccent by animateColorAsState(
        targetValue = rawAccent,
        animationSpec = tween(durationMillis = 380),
        label = "AlbumCoverFlowAccent"
    )
    val flingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(3)
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag(CoverScreenTestTags.ALBUM_CAROUSEL)
    ) {
        val totalWidth = maxWidth
        val totalHeight = maxHeight
        // Leave room for the mirror reflection strip and stationary metadata stage below the sleeve.
        val reservedVertical = if (selectedAlbumKeys.isNotEmpty()) 112.dp else 88.dp
        val cardSize = minOf(
            (totalHeight - reservedVertical).coerceAtLeast(108.dp),
            162.dp,
            (totalWidth - 56.dp).coerceAtLeast(108.dp)
        )
        val reflectionHeight = (cardSize * 0.20f).coerceIn(18.dp, 28.dp)
        val horizontalPadding = ((totalWidth - cardSize) / 2).coerceAtLeast(16.dp)

        // Ambient color-matched radial glow behind the focused album sleeve
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            animatedAccent.copy(alpha = 0.28f),
                            animatedAccent.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (selectedAlbumKeys.isNotEmpty()) 58.dp else 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            HorizontalPager(
                state = pagerState,
                flingBehavior = flingBehavior,
                contentPadding = PaddingValues(horizontal = horizontalPadding),
                pageSpacing = 10.dp,
                key = { page -> albums[page].id },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardSize + reflectionHeight + 6.dp)
            ) { page ->
                val album = albums[page]
                // Read currentPageOffsetFraction strictly inside graphicsLayer/drawWithContent to avoid per-frame recomposition.
                val pageOffsetProvider = {
                    (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                }
                val albumKey = coverScreenAlbumKey(album.name, album.artistId)
                val orderIndex = selectedAlbumKeys.indexOf(albumKey).takeIf { it >= 0 }?.plus(1)
                val isSelected = orderIndex != null
                val description = if (orderIndex != null) {
                    "Album ${album.name}, selected #$orderIndex, ${album.trackCount} tracks"
                } else {
                    "Album ${album.name}, ${album.trackCount} tracks"
                }
                val shape = RoundedCornerShape(18.dp)

                val clickAction: () -> Unit = {
                    if (page != pagerState.currentPage) {
                        coroutineScope.launch { pagerState.animateScrollToPage(page) }
                    } else {
                        onAlbumClick(album)
                    }
                }
                val clickModifier = if (onAlbumLongClick != null) {
                    Modifier.combinedClickable(
                        onClick = clickAction,
                        onLongClick = { onAlbumLongClick(album) }
                    )
                } else {
                    Modifier.bounceClick(onClick = clickAction)
                }

                Column(
                    modifier = Modifier
                        .width(cardSize)
                        .zIndex(if (page == pagerState.currentPage) 1f else 0f)
                        .graphicsLayer {
                            val pageOffset = pageOffsetProvider()
                            val absOffset = pageOffset.absoluteValue.coerceIn(0f, 2f)
                            cameraDistance = 14f * density
                            rotationY = (pageOffset * -40f).coerceIn(-56f, 56f)
                            val scale = (1f - (absOffset * 0.19f)).coerceIn(0.68f, 1f)
                            scaleX = scale
                            scaleY = scale
                            alpha = (1f - (absOffset * 0.42f)).coerceIn(0.28f, 1f)
                            translationX = pageOffset * 8f
                            translationY = absOffset * 6f
                        }
                        .testTag(CoverScreenTestTags.libraryAlbum(album.id))
                        .semantics {
                            role = Role.Button
                            contentDescription = description
                            onClick(label = description) {
                                clickAction()
                                true
                            }
                        }
                        .then(clickModifier),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Square album sleeve
                    Box(
                        modifier = Modifier
                            .size(cardSize)
                            .graphicsLayer {
                                val absOffset = pageOffsetProvider().absoluteValue.coerceIn(0f, 2f)
                                val focusFraction = (1f - absOffset).coerceIn(0f, 1f)
                                shadowElevation = (6f + 10f * focusFraction) * density
                                this.shape = shape
                                clip = true
                            }
                            .glassEffect(shape)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                brush = if (isSelected) {
                                    Brush.verticalGradient(
                                        listOf(
                                            MaterialTheme.aardBlue,
                                            MaterialTheme.aardBlue.copy(alpha = 0.72f)
                                        )
                                    )
                                } else {
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.30f),
                                            Color.White.copy(alpha = 0.08f)
                                        )
                                    )
                                },
                                shape = shape
                            )
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        AsyncImage(
                            model = album.artworkUrl,
                            contentDescription = album.name,
                            contentScale = ContentScale.Crop,
                            fallback = painterResource(R.drawable.ic_tiger_logo),
                            error = painterResource(R.drawable.ic_tiger_logo),
                            modifier = Modifier.fillMaxSize()
                        )

                        // Draw-phase specular sheen and bottom vignette (zero per-frame recomposition).
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    val absOffset = pageOffsetProvider().absoluteValue.coerceIn(0f, 2f)
                                    val focusFraction = (1f - absOffset).coerceIn(0f, 1f)
                                    drawContent()
                                    drawRect(
                                        color = Color.White.copy(alpha = 0.12f * focusFraction),
                                        size = size.copy(height = size.height * 0.45f)
                                    )
                                }
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.22f)
                                        )
                                    )
                                )
                        )

                        if (orderIndex != null) {
                            SelectionOrderBadge(
                                orderNumber = orderIndex,
                                accentColor = MaterialTheme.aardBlue,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    // Lightweight gradient reflection strip (avoids decoding a second AsyncImage per card).
                    Box(
                        modifier = Modifier
                            .size(width = cardSize, height = reflectionHeight)
                            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                            .graphicsLayer {
                                val absOffset = pageOffsetProvider().absoluteValue.coerceIn(0f, 2f)
                                val focusFraction = (1f - absOffset).coerceIn(0f, 1f)
                                alpha = 0.36f * (0.4f + 0.6f * focusFraction)
                            }
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        animatedAccent.copy(alpha = 0.48f),
                                        Color(0x880A0D14),
                                        Color(0xFF07090F)
                                    )
                                )
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Stationary animated metadata stage below the 3D carousel
            val stageSummary = AlbumStageSummary(album = activeAlbum, index = activeIndex, total = albums.size)
            AnimatedContent(
                targetState = stageSummary,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(tween(220)) { 10 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -10 })
                },
                label = "AlbumCoverFlowMeta",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 36.dp)
            ) { stage ->
                val album = stage.album
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = album.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = Color.White
                    )
                    Text(
                        text = album.artistId.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = animatedAccent.copy(alpha = 0.92f),
                        letterSpacing = 0.7.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.09f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${album.trackCount} TRACKS  ·  ${stage.index + 1} / ${stage.total}",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.78f),
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            }
        }

        // Enhanced side scrubber with haptic ticks and floating initial letter bubble
        if (albums.size > 1) {
            CoverFlowSideScrubber(
                totalCount = albums.size,
                currentPage = pagerState.currentPage,
                pageOffsetFraction = pagerState.currentPageOffsetFraction,
                bubbleLabelProvider = { idx -> extractCarouselInitial(albums.getOrNull(idx)?.name.orEmpty()) },
                accentColor = animatedAccent,
                testTag = CoverScreenTestTags.ALBUM_SLIDER,
                onScrubTo = { targetIndex ->
                    if (targetIndex != pagerState.currentPage) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    coroutineScope.launch {
                        pagerState.scrollToPage(targetIndex)
                    }
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp)
            )
        }
    }
}

/**
 * Reusable vertical fast-scroll scrubber for Cover Flow carousels.
 * Displays a floating glassmorphic initial-letter bubble while dragging.
 */
@Composable
internal fun CoverFlowSideScrubber(
    totalCount: Int,
    currentPage: Int,
    pageOffsetFraction: Float,
    onScrubTo: (Int) -> Unit,
    modifier: Modifier = Modifier,
    bubbleLabelProvider: ((Int) -> String)? = null,
    accentColor: Color = MaterialTheme.aardBlue,
    testTag: String = CoverScreenTestTags.ALBUM_SLIDER
) {
    var isDragging by remember { mutableStateOf(false) }
    var scrubberHeightPx by remember { mutableFloatStateOf(1f) }
    var lastScrubIndex by remember { mutableIntStateOf(currentPage) }

    val progressFraction = ((currentPage + pageOffsetFraction) / (totalCount - 1).coerceAtLeast(1))
        .coerceIn(0f, 1f)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (bubbleLabelProvider != null) {
            AnimatedVisibility(
                visible = isDragging,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(180))
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xE6141926))
                        .border(1.dp, accentColor.copy(alpha = 0.70f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = bubbleLabelProvider(currentPage.coerceIn(0, totalCount - 1)),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .height(132.dp)
                .width(28.dp)
                .onSizeChanged { scrubberHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(totalCount) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val targetIndex = scrubberFractionToIndex(offset.y / scrubberHeightPx, totalCount)
                            lastScrubIndex = targetIndex
                            onScrubTo(targetIndex)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onDrag = { change, _ ->
                            change.consume()
                            val targetIndex = scrubberFractionToIndex(change.position.y / scrubberHeightPx, totalCount)
                            if (targetIndex != lastScrubIndex) {
                                lastScrubIndex = targetIndex
                                onScrubTo(targetIndex)
                            }
                        }
                    )
                }
                .pointerInput(totalCount) {
                    detectTapGestures { offset ->
                        val targetIndex = scrubberFractionToIndex(offset.y / scrubberHeightPx, totalCount)
                        lastScrubIndex = targetIndex
                        onScrubTo(targetIndex)
                    }
                }
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            // Pill track
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.16f))
            )

            // Thumb indicator
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(28.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            val thumbHeightPx = 22.dp.toPx()
                            val travelRangePx = (scrubberHeightPx - thumbHeightPx).coerceAtLeast(0f)
                            translationY = progressFraction * travelRangePx
                            if (isDragging) {
                                scaleX = 1.25f
                                scaleY = 1.15f
                            }
                        }
                        .width(if (isDragging) 9.dp else 6.dp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(accentColor)
                        .border(
                            1.dp,
                            Color.White.copy(alpha = 0.55f),
                            RoundedCornerShape(3.dp)
                        )
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CoverScreenAlbumCard(
    album: CoverScreenAlbum,
    modifier: Modifier = Modifier,
    selectionOrder: Int? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val isSelected = selectionOrder != null
    val description = if (selectionOrder != null) {
        "Album ${album.name}, selected #$selectionOrder, ${album.trackCount} tracks"
    } else {
        "Album ${album.name}, ${album.trackCount} tracks"
    }
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
    } else {
        Modifier.bounceClick(onClick = onClick)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .minimumInteractiveComponentSize()
            .then(clickModifier)
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick(label = description) {
                    onClick()
                    true
                }
            },
        horizontalAlignment = Alignment.Start
    ) {
        // Square artwork container
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(18.dp),
                    spotColor = MaterialTheme.aardBlue.copy(alpha = 0.25f),
                    ambientColor = Color.Black
                )
                .clip(RoundedCornerShape(18.dp))
                .glassEffect(RoundedCornerShape(18.dp))
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    brush = if (isSelected) {
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.aardBlue,
                                MaterialTheme.aardBlue.copy(alpha = 0.7f)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.35f),
                                Color.White.copy(alpha = 0.08f)
                            )
                        )
                    },
                    shape = RoundedCornerShape(18.dp)
                )
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = album.artworkUrl,
                contentDescription = album.name,
                contentScale = ContentScale.Crop,
                fallback = painterResource(R.drawable.ic_tiger_logo),
                error = painterResource(R.drawable.ic_tiger_logo),
                modifier = Modifier.fillMaxSize()
            )

            // Bottom dark gradient overlay for badge readability
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                            startY = 180f
                        )
                    )
            )

            if (selectionOrder != null) {
                SelectionOrderBadge(
                    orderNumber = selectionOrder,
                    accentColor = MaterialTheme.aardBlue,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                )
            }

            // Track count pill badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .glassEffect(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.60f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${album.trackCount} CHANTS",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    fontSize = 8.5.sp,
                    letterSpacing = 0.8.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Title
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )

        // Artist ID / name in uppercase
        Text(
            text = album.artistId.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            letterSpacing = 0.5.sp
        )
    }
}

/**
 * Builds unique aggregated cover screen albums from all library tracks, borrowing the aggregation
 * mechanism from [com.tigerplayer.engine.LibraryEngine] and ui/library to ensure exact track counts
 * and preventing duplicate or fragmented album entries across tracks with featured artists.
 */
internal fun buildCoverScreenAlbums(tracks: List<AudioTrack>): List<CoverScreenAlbum> {
    return tracks
        .distinctBy { it.id }
        .filter { it.album.isNotBlank() }
        .groupBy { coverScreenAlbumKey(it.album, it.artist) }
        .map { (compositeKey, albumTracks) ->
            val first = albumTracks.first()
            val dominantArtist = albumTracks
                .map { ArtistUtils.getBaseArtist(it.artist).trim() }
                .filter { it.isNotBlank() }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }?.key
                ?.takeIf { it.isNotBlank() }
                ?: first.artist.trim().ifBlank { "Unknown Artist" }
            val normAlbum = PlaybackQueuePolicy.normalizeAlbumKey(first.album)
            val normArtist = ArtistUtils.getBaseArtist(dominantArtist).trim().lowercase()

            CoverScreenAlbum(
                id = "album_${normAlbum.length}_${normAlbum}_$normArtist",
                artistId = dominantArtist,
                name = first.album.trim(),
                trackCount = albumTracks.size,
                artworkUrl = albumTracks.firstNotNullOfOrNull { it.artworkUri }?.toString()?.takeUnless { it.isBlank() }
            )
        }
        .sortedWith(compareBy({ it.name.lowercase() }, { it.artistId.lowercase() }))
}

/**
 * Filters albums by search query borrowing from [com.tigerplayer.engine.LibraryEngine], matching
 * album name, album artist, or any track title/artist on the album.
 */
internal fun filterCoverScreenAlbums(
    albums: List<CoverScreenAlbum>,
    tracks: List<AudioTrack>,
    query: String
): List<CoverScreenAlbum> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return albums

    return albums.filter { album ->
        val albumKey = coverScreenAlbumKey(album.name, album.artistId)
        album.name.contains(trimmed, ignoreCase = true) ||
            album.artistId.contains(trimmed, ignoreCase = true) ||
            tracks.any { track ->
                coverScreenAlbumKey(track.album, track.artist) == albumKey &&
                    (track.title.contains(trimmed, ignoreCase = true) ||
                        track.artist.contains(trimmed, ignoreCase = true))
            }
    }
}

/**
 * Retrieves all tracks belonging to an album (matched by normalized album name and base artist)
 * and sorts deterministically via [PlaybackQueuePolicy.sortAlbumTracks].
 * Note: [AudioTrack] does not carry a `discNumber` field yet; when added, sorting updates once
 * in [PlaybackQueuePolicy.sortAlbumTracks].
 */
internal fun getCoverScreenAlbumTracks(
    album: CoverScreenAlbum?,
    tracks: List<AudioTrack>
): List<AudioTrack> {
    if (album == null) return emptyList()
    val targetKey = coverScreenAlbumKey(album.name, album.artistId)
    val matching = tracks
        .distinctBy { it.id }
        .filter { coverScreenAlbumKey(it.album, it.artist) == targetKey }
    return PlaybackQueuePolicy.sortAlbumTracks(matching)
}
