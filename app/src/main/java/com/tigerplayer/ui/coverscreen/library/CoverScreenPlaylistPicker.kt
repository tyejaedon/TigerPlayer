package com.tigerplayer.ui.coverscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tigerplayer.R
import com.tigerplayer.data.local.entity.PlaylistEntity
import com.tigerplayer.data.model.Playlist
import com.tigerplayer.data.remote.model.SpotifyPlaylist
import com.tigerplayer.engine.library.SmartPlaylist
import com.tigerplayer.ui.library.summarize
import com.tigerplayer.ui.theme.aardBlue
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

private sealed interface CoverPlaylistCarouselItem {
    data class Regular(val playlist: Playlist, val isLiked: Boolean) : CoverPlaylistCarouselItem
    data class Smart(val smartPlaylist: SmartPlaylist) : CoverPlaylistCarouselItem
}

@Composable
internal fun LocalPlaylistPicker(
    playlists: List<Playlist>,
    onPlaylistSelected: (Playlist) -> Unit,
    onEditPhoto: (Playlist) -> Unit,
    onImportPlaylist: () -> Unit = {},
    onCreatePlaylist: (String) -> Unit = {},
    smartPlaylists: List<SmartPlaylist> = emptyList(),
    onSmartPlaylistSelected: (SmartPlaylist) -> Unit = {},
    onCreateSmartPlaylist: () -> Unit = {},
    isSearchFiltered: Boolean = false,
    initialCarouselPage: Int = 0,
    initialCarouselAnchorId: String? = null,
    onCarouselPositionChanged: (index: Int, anchorId: String?) -> Unit = { _, _ -> }
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    if (showCreateDialog) {
        CoverScreenCreatePlaylistDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                showCreateDialog = false
                onCreatePlaylist(name)
            }
        )
    }

    if (playlists.isEmpty() && smartPlaylists.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.coverscreen_empty_playlists),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverScreenPlaylistActionButton(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        label = stringResource(R.string.coverscreen_action_new_playlist),
                        contentDescription = stringResource(R.string.coverscreen_action_create_playlist),
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.testTag(CoverScreenTestTags.CREATE_PLAYLIST)
                    )
                    CoverScreenPlaylistActionButton(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Smart",
                        contentDescription = "New smart playlist",
                        onClick = onCreateSmartPlaylist,
                        modifier = Modifier.testTag(CoverScreenTestTags.SMART_PLAYLIST_CREATE)
                    )
                    CoverScreenPlaylistActionButton(
                        icon = Icons.Rounded.FileDownload,
                        label = stringResource(R.string.coverscreen_action_import_playlist),
                        contentDescription = stringResource(R.string.coverscreen_action_import_playlist),
                        onClick = onImportPlaylist,
                        modifier = Modifier.testTag(CoverScreenTestTags.IMPORT_PLAYLIST)
                    )
                }
            }
        }
        return
    }

    // Sort alphabetically, with Liked Songs ALWAYS first, followed by Smart Playlists, then regular playlists
    val carouselItems = remember(playlists, smartPlaylists) {
        val sorted = sortCoverScreenPlaylists(playlists)
        val liked = sorted.filter {
            it.id == PlaylistEntity.LIKED_SONGS_PLAYLIST_ID ||
                it.name.equals(PlaylistEntity.LIKED_SONGS_PLAYLIST_NAME, ignoreCase = true)
        }
        val others = sorted.filterNot { it in liked }
        buildList {
            liked.forEach { add(CoverPlaylistCarouselItem.Regular(it, isLiked = true)) }
            smartPlaylists.forEach { add(CoverPlaylistCarouselItem.Smart(it)) }
            others.forEach { add(CoverPlaylistCarouselItem.Regular(it, isLiked = false)) }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag(CoverScreenTestTags.PLAYLIST_CAROUSEL)
    ) {
        val totalWidth = maxWidth
        val cardWidth = 154.dp
        val horizontalPadding = ((totalWidth - cardWidth) / 2).coerceAtLeast(20.dp)

        val itemIds = remember(carouselItems) {
            carouselItems.map { item ->
                when (item) {
                    is CoverPlaylistCarouselItem.Regular -> "playlist_${item.playlist.id}"
                    is CoverPlaylistCarouselItem.Smart -> "smart_${item.smartPlaylist.id}"
                }
            }
        }
        val resolvedInitialPage = remember(itemIds, initialCarouselAnchorId, initialCarouselPage) {
            resolveCarouselIndex(itemIds, initialCarouselAnchorId, initialCarouselPage)
        }
        val pagerState = rememberPagerState(
            initialPage = resolvedInitialPage,
            pageCount = { carouselItems.size }
        )
        val coroutineScope = rememberCoroutineScope()
        val latestAnchorId by rememberUpdatedState(initialCarouselAnchorId)
        val latestOnPositionChanged by rememberUpdatedState(onCarouselPositionChanged)

        // Serialize anchor restoration strictly BEFORE settled-page persistence so clearing search,
        // library reloads, mid-drag updates, or partial initial loads never overwrite the saved anchor.
        LaunchedEffect(pagerState, itemIds, isSearchFiltered) {
            val plan = planCarouselAnchorSync(
                itemIds = itemIds,
                initialAnchorId = latestAnchorId,
                currentPage = pagerState.currentPage,
                settledPage = pagerState.settledPage,
                isSearchFiltered = isSearchFiltered,
                isScrollInProgress = pagerState.isScrollInProgress
            )
            if (!plan.shouldSyncOrPersist) return@LaunchedEffect

            var lastEmitted = plan.initialBaselineIndex
            if (plan.waitForIdleBeforePersisting) {
                snapshotFlow { pagerState.isScrollInProgress }.first { !it }
                val landed = pagerState.settledPage.coerceIn(0, itemIds.lastIndex)
                val anchorLoaded = latestAnchorId == null || latestAnchorId in itemIds
                if (shouldEmitSettledAnchor(landed, isScrollInProgress = false, lastEmittedPage = lastEmitted, itemCount = itemIds.size) || anchorLoaded) {
                    lastEmitted = landed
                    latestOnPositionChanged(landed, itemIds.getOrNull(landed))
                }
            } else {
                plan.restoreTargetIndex?.let { target ->
                    if (target in itemIds.indices && pagerState.currentPage != target) {
                        pagerState.scrollToPage(target)
                    }
                }
            }

            snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
                .filter { (_, scrolling) -> !scrolling }
                .map { (settled, _) -> settled.coerceIn(0, itemIds.lastIndex) }
                .distinctUntilChanged()
                .collect { settled ->
                    if (shouldEmitSettledAnchor(settled, isScrollInProgress = false, lastEmittedPage = lastEmitted, itemCount = itemIds.size)) {
                        lastEmitted = settled
                        latestOnPositionChanged(settled, itemIds.getOrNull(settled))
                    }
                }
        }

        // 3D Horizontal Wheel Carousel
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            pageSpacing = 12.dp,
            key = { page -> itemIds[page] },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = carouselItems[page]
            val pageOffsetProvider = {
                (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            }

            Box(
                modifier = Modifier
                    .width(cardWidth)
                    .graphicsLayer {
                        val pageOffset = pageOffsetProvider()
                        val absOffset = pageOffset.absoluteValue.coerceIn(0f, 2f)
                        cameraDistance = 12f * density
                        rotationY = (pageOffset * -36f).coerceIn(-65f, 65f)
                        val scale = (1f - (absOffset * 0.16f)).coerceIn(0.68f, 1f)
                        scaleX = scale
                        scaleY = scale
                        alpha = (1f - (absOffset * 0.40f)).coerceIn(0.25f, 1f)
                        translationX = pageOffset * 6f
                    },
                contentAlignment = Alignment.Center
            ) {
                when (item) {
                    is CoverPlaylistCarouselItem.Regular -> CoverScreenPlaylistCard(
                        playlist = item.playlist,
                        isLiked = item.isLiked,
                        onSelect = { onPlaylistSelected(item.playlist) },
                        onEditPhoto = { onEditPhoto(item.playlist) },
                        modifier = Modifier.testTag(CoverScreenTestTags.localPlaylist(item.playlist.id))
                    )
                    is CoverPlaylistCarouselItem.Smart -> CoverScreenSmartPlaylistCard(
                        smartPlaylist = item.smartPlaylist,
                        onSelect = { onSmartPlaylistSelected(item.smartPlaylist) },
                        modifier = Modifier.testTag(CoverScreenTestTags.smartPlaylistCard(item.smartPlaylist.id))
                    )
                }
            }
        }

        // Fast-scroll Slider on the Side (Right Edge)
        if (carouselItems.size > 1) {
            PlaylistSideScrubber(
                totalCount = carouselItems.size,
                currentPage = pagerState.currentPage,
                pageOffsetFractionProvider = { pagerState.currentPageOffsetFraction },
                onScrubTo = { targetIndex ->
                    coroutineScope.launch {
                        pagerState.scrollToPage(targetIndex)
                    }
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp)
            )
        }

        // Action buttons positioned at bottom center: New, Smart & Import
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverScreenPlaylistActionButton(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = stringResource(R.string.coverscreen_action_new_playlist),
                    contentDescription = stringResource(R.string.coverscreen_action_create_playlist),
                    onClick = { showCreateDialog = true },
                    compact = true,
                    modifier = Modifier.testTag(CoverScreenTestTags.CREATE_PLAYLIST)
                )
                CoverScreenPlaylistActionButton(
                    icon = Icons.Rounded.AutoAwesome,
                    label = "Smart",
                    contentDescription = "New smart playlist",
                    onClick = onCreateSmartPlaylist,
                    compact = true,
                    modifier = Modifier.testTag(CoverScreenTestTags.SMART_PLAYLIST_CREATE)
                )
                CoverScreenPlaylistActionButton(
                    icon = Icons.Rounded.FileDownload,
                    label = stringResource(R.string.coverscreen_action_import_playlist),
                    contentDescription = stringResource(R.string.coverscreen_action_import_playlist),
                    onClick = onImportPlaylist,
                    compact = true,
                    modifier = Modifier.testTag(CoverScreenTestTags.IMPORT_PLAYLIST)
                )
            }
        }
    }
}

@Composable
private fun CoverScreenPlaylistActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(if (compact) 14.dp else 16.dp))
            .background(
                if (compact) Color(0xFF1B1F2A).copy(alpha = 0.90f)
                else Color.White.copy(alpha = 0.08f)
            )
            .border(
                1.dp,
                MaterialTheme.aardBlue.copy(alpha = if (compact) 0.45f else 0.4f),
                RoundedCornerShape(if (compact) 14.dp else 16.dp)
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(
                horizontal = if (compact) 10.dp else 14.dp,
                vertical = if (compact) 5.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.aardBlue,
            modifier = Modifier.size(if (compact) 14.dp else 18.dp)
        )
        Spacer(modifier = Modifier.width(if (compact) 5.dp else 6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = if (compact) 10.sp else 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
internal fun CoverScreenSmartPlaylistCard(
    smartPlaylist: SmartPlaylist,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(154.dp)
            .bounceClick { onSelect() }
    ) {
        Box(
            modifier = Modifier
                .size(154.dp)
                .shadow(
                    elevation = 12.dp,
                    shape = RoundedCornerShape(22.dp),
                    spotColor = MaterialTheme.aardBlue.copy(alpha = 0.35f),
                    ambientColor = Color.Black
                )
                .clip(RoundedCornerShape(22.dp))
                .glassEffect(RoundedCornerShape(22.dp))
                .border(1.dp, MaterialTheme.aardBlue.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.aardBlue.copy(alpha = 0.30f),
                            Color(0xFF0E131D)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.aardBlue,
                modifier = Modifier.size(52.dp)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.aardBlue.copy(alpha = 0.85f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "SMART",
                    color = Color.Black,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    fontSize = 8.5.sp,
                    letterSpacing = 0.8.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = smartPlaylist.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = smartPlaylist.predicate.summarize(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.aardBlue,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun CoverScreenPlaylistCard(
    playlist: Playlist,
    isLiked: Boolean,
    onSelect: () -> Unit,
    onEditPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val editPhotoLabel = stringResource(R.string.coverscreen_action_edit_playlist_photo)
    val likedHeartColor = Color(0xFFE91E63)

    Column(
        modifier = modifier
            .width(154.dp)
            .bounceClick { onSelect() }
    ) {
        Box(
            modifier = Modifier
                .size(154.dp)
                .shadow(
                    elevation = 12.dp,
                    shape = RoundedCornerShape(22.dp),
                    spotColor = if (isLiked) likedHeartColor.copy(alpha = 0.35f) else MaterialTheme.aardBlue.copy(alpha = 0.25f),
                    ambientColor = Color.Black
                )
                .clip(RoundedCornerShape(22.dp))
                .glassEffect(RoundedCornerShape(22.dp))
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.30f),
                            Color.White.copy(alpha = 0.08f)
                        )
                    ),
                    shape = RoundedCornerShape(22.dp)
                )
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            // Artwork or stylized fallback
            if (!playlist.artworkUri.isNullOrBlank()) {
                AsyncImage(
                    model = playlist.artworkUri,
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    fallback = painterResource(R.drawable.ic_tiger_logo),
                    error = painterResource(R.drawable.ic_tiger_logo),
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isLiked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    likedHeartColor.copy(alpha = 0.45f),
                                    Color.Black.copy(alpha = 0.85f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = likedHeartColor,
                        modifier = Modifier.size(54.dp)
                    )
                }
            } else {
                AsyncImage(
                    model = null,
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    fallback = painterResource(R.drawable.ic_tiger_logo),
                    error = painterResource(R.drawable.ic_tiger_logo),
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Bottom gradient overlay for badge readability
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                            startY = 140f
                        )
                    )
            )

            // Track count pill badge (bottom start)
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
                    text = "${playlist.trackCount} CHANTS",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    fontSize = 8.5.sp,
                    letterSpacing = 0.8.sp
                )
            }

            // Liked badge (bottom end) if liked
            if (isLiked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(likedHeartColor.copy(alpha = 0.85f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(9.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "LIKED",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            fontSize = 8.sp,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }

            // Edit photo action button (top end)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .glassEffect(CircleShape)
                    .background(Color.Black.copy(alpha = 0.60f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = editPhotoLabel
                    ) {
                        onEditPhoto()
                    }
                    .testTag(CoverScreenTestTags.editPlaylistPhoto(playlist.id)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = editPhotoLabel,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Title
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )

        // Subtitle
        Text(
            text = if (isLiked) "FAVORITES" else "${playlist.trackCount} TRACKS",
            style = MaterialTheme.typography.labelSmall,
            color = if (isLiked) likedHeartColor else MaterialTheme.aardBlue,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
internal fun PlaylistSideScrubber(
    totalCount: Int,
    currentPage: Int,
    pageOffsetFractionProvider: () -> Float,
    onScrubTo: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var scrubberHeightPx by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = modifier
            .height(130.dp)
            .width(28.dp)
            .onSizeChanged { scrubberHeightPx = it.height.toFloat() }
            .pointerInput(totalCount) {
                detectDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val fraction = (offset.y / scrubberHeightPx).coerceIn(0f, 1f)
                        val targetIndex = (fraction * (totalCount - 1)).roundToInt()
                        onScrubTo(targetIndex)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onDrag = { change, _ ->
                        change.consume()
                        val fraction = (change.position.y / scrubberHeightPx).coerceIn(0f, 1f)
                        val targetIndex = (fraction * (totalCount - 1)).roundToInt()
                        onScrubTo(targetIndex)
                    }
                )
            }
            .pointerInput(totalCount) {
                detectTapGestures { offset ->
                    val fraction = (offset.y / scrubberHeightPx).coerceIn(0f, 1f)
                    val targetIndex = (fraction * (totalCount - 1)).roundToInt()
                    onScrubTo(targetIndex)
                }
            }
            .testTag(CoverScreenTestTags.PLAYLIST_SLIDER),
        contentAlignment = Alignment.Center
    ) {
        // Track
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
                        val progressFraction = ((currentPage + pageOffsetFractionProvider()) / (totalCount - 1).coerceAtLeast(1))
                            .coerceIn(0f, 1f)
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
                    .background(MaterialTheme.aardBlue)
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.5f),
                        RoundedCornerShape(3.dp)
                    )
            )
        }
    }
}

@Composable
internal fun SpotifyPlaylistPicker(
    authenticated: Boolean,
    playlists: List<SpotifyPlaylist>,
    onPlaylistSelected: (SpotifyPlaylist) -> Unit,
    savedAlbums: List<com.tigerplayer.data.remote.model.SpotifyAlbum> = emptyList(),
    onAlbumSelected: ((com.tigerplayer.data.remote.model.SpotifyAlbum) -> Unit)? = null,
    reauthRequired: Boolean = false,
    isRemoteConnected: Boolean = true,
    onReconnectSpotify: (() -> Unit)? = null,
    onOpenYouTube: (() -> Unit)? = null
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (onOpenYouTube != null) {
            item(key = "youtube_entry") {
                OutlinedButton(
                    onClick = onOpenYouTube,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(CoverScreenTestTags.SPOTIFY_YOUTUBE_ENTRY),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("YouTube Music Search", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (reauthRequired) {
            item(key = "spotify_reauth_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(CoverScreenTestTags.SPOTIFY_REAUTH_BANNER)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Spotify session expired",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        if (onReconnectSpotify != null) {
                            TextButton(onClick = onReconnectSpotify) {
                                Text("Reconnect", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        } else if (authenticated && !isRemoteConnected) {
            item(key = "spotify_remote_banner") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(CoverScreenTestTags.SPOTIFY_REMOTE_BANNER)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Spotify Remote disconnected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (onReconnectSpotify != null) {
                            TextButton(onClick = onReconnectSpotify) {
                                Text("Retry", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        if (!authenticated) {
            item(key = "spotify_auth_required") {
                EmptyLibraryMessage(
                    message = stringResource(R.string.coverscreen_auth_required),
                    testTag = CoverScreenTestTags.LIBRARY_SPOTIFY_AUTH_REQUIRED
                )
            }
        } else if (playlists.isEmpty() && savedAlbums.isEmpty()) {
            item(key = "spotify_empty") {
                EmptyLibraryMessage(stringResource(R.string.coverscreen_empty_spotify_playlists))
            }
        } else {
            if (savedAlbums.isNotEmpty()) {
                item(key = "spotify_saved_albums_header") {
                    Text(
                        text = "SAVED ALBUMS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier
                            .padding(top = 6.dp, bottom = 2.dp, start = 4.dp)
                            .testTag(CoverScreenTestTags.SPOTIFY_SAVED_ALBUMS_SECTION)
                    )
                }
                items(savedAlbums.size, key = { "spotify_album_${savedAlbums[it].id}" }) { index ->
                    val album = savedAlbums[index]
                    LibraryTile(
                        title = album.name,
                        subtitle = album.artists.joinToString(", ") { it.name },
                        description = "Spotify album ${album.name}",
                        imageUrl = album.images?.firstOrNull()?.url,
                        icon = Icons.Rounded.AutoAwesome,
                        modifier = Modifier.testTag(CoverScreenTestTags.spotifyAlbum(album.id)),
                        onClick = { onAlbumSelected?.invoke(album) }
                    )
                }
            }

            if (playlists.isNotEmpty()) {
                item(key = "spotify_playlists_header") {
                    Text(
                        text = "PLAYLISTS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 4.dp)
                    )
                }
                items(playlists.size, key = { "spotify_playlist_${playlists[it].id}" }) { index ->
                    val playlist = playlists[index]
                    LibraryTile(
                        title = playlist.name,
                        subtitle = playlist.owner.displayName,
                        description = "Spotify playlist ${playlist.name}",
                        imageUrl = playlist.images?.firstOrNull()?.url,
                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                        modifier = Modifier.testTag(CoverScreenTestTags.spotifyPlaylist(playlist.id)),
                        onClick = { onPlaylistSelected(playlist) }
                    )
                }
            }
        }
    }
}

/**
 * Sorts playlists alphabetically by name (case-insensitive), ensuring the
 * singleton Liked Songs playlist is always placed first.
 */
internal fun sortCoverScreenPlaylists(playlists: List<Playlist>): List<Playlist> {
    return playlists.sortedWith { a, b ->
        val aIsLiked = a.id == PlaylistEntity.LIKED_SONGS_PLAYLIST_ID ||
                a.name.equals(PlaylistEntity.LIKED_SONGS_PLAYLIST_NAME, ignoreCase = true)
        val bIsLiked = b.id == PlaylistEntity.LIKED_SONGS_PLAYLIST_ID ||
                b.name.equals(PlaylistEntity.LIKED_SONGS_PLAYLIST_NAME, ignoreCase = true)
        when {
            aIsLiked && bIsLiked -> 0
            aIsLiked -> -1
            bIsLiked -> 1
            else -> a.name.compareTo(b.name, ignoreCase = true)
        }
    }
}
