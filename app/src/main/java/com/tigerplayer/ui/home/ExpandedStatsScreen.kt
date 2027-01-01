package com.tigerplayer.ui.home

import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.tigerplayer.ui.KeyboardTestTags
import com.tigerplayer.utils.ArtistUtils
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.player.StatItem
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.bounceClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle

// --- VANGUARD THEME CONSTANTS ---
private val AardBlue = Color(0xFF4FC3F7)
private val IgniRed = Color(0xFFFF5252)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpandedStatsScreen(
    viewModel: PlayerViewModel,
    onClose: () -> Unit,
    onArtistClick: (String) -> Unit = {}
) {
    val statsState by viewModel.detailedStatsState.collectAsStateWithLifecycle()
    val filters = listOf(
        "Today",
        "This Week",
        "Last 7 Days",
        "This Month",
        "Last 30 Days",
        "Last 90 Days",
        "This Year",
        "Lifetime"
    )
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val handleArtistClick: (String) -> Unit = { rawArtistName ->
        val baseArtist = ArtistUtils.getBaseArtist(rawArtistName).trim()
        if (baseArtist.isNotBlank()) {
            keyboardController?.hide()
            focusManager.clearFocus()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onArtistClick(baseArtist)
        }
    }

    // --- SEARCH & SORT STATE ---
    var searchQuery by remember { mutableStateOf("") }
    var isAlphabeticalSort by remember { mutableStateOf(false) }

    // --- LIVE BACKGROUND ANIMATION (The Aard Mesh) ---
    val infiniteTransition = rememberInfiniteTransition(label = "MeshGradient")
    val xOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(25000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "X"
    )

    // --- FILTERING ENGINE ---
    val processedArtists = remember(searchQuery, isAlphabeticalSort, statsState.topArtists) {
        var list = statsState.topArtists
        if (searchQuery.isNotBlank()) {
            list = list.filter { it.name.contains(searchQuery, ignoreCase = true) }
        }
        if (isAlphabeticalSort) list.sortedBy { it.name } else list.sortedByDescending { it.playCount }
    }

    val processedTracks = remember(searchQuery, isAlphabeticalSort, statsState.topTracks) {
        var list = statsState.topTracks
        if (searchQuery.isNotBlank()) {
            list = list.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                        it.secondaryText.contains(searchQuery, ignoreCase = true)
            }
        }
        if (isAlphabeticalSort) list.sortedBy { it.name } else list.sortedByDescending { it.playCount }
    }

    val isSearching = searchQuery.isNotEmpty()

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 1. Live Animated Mesh Gradient (cached brushes, zero per-frame allocations)
        val meshBlueBrush = remember {
            Brush.radialGradient(
                colors = listOf(AardBlue.copy(alpha = 0.15f), Color.Transparent),
                center = Offset.Zero,
                radius = 1200f
            )
        }
        val meshRedBrush = remember {
            Brush.radialGradient(
                colors = listOf(IgniRed.copy(alpha = 0.08f), Color.Transparent),
                center = Offset.Zero,
                radius = 1000f
            )
        }
        Canvas(modifier = Modifier.fillMaxSize().blur(120.dp)) {
            drawContext.canvas.save()
            drawContext.canvas.translate(xOffset, size.height * 0.2f)
            drawCircle(brush = meshBlueBrush, radius = 1200f, center = Offset.Zero)
            drawContext.canvas.restore()

            drawContext.canvas.save()
            drawContext.canvas.translate(size.width - xOffset, size.height * 0.6f)
            drawCircle(brush = meshRedBrush, radius = 1000f, center = Offset.Zero)
            drawContext.canvas.restore()
        }

        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            // --- TOP BAR: THE ARCHIVE HEADER ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onClose()
                    },
                    modifier = Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f), CircleShape)
                ) {
                    Icon(WitcherIcons.Back, contentDescription = "Return", tint = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = "CHRONICLE INSIGHTS",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // --- FILTER SELECTION: TEMPORAL AXIS ---
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                items(filters) { filter ->
                    val isSelected = filter == statsState.selectedFilter

                    val bgColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        label = "FilterBg"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "FilterText"
                    )

                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(CircleShape)
                            .background(bgColor)
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                            }
                            .bounceClick {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                viewModel.updateStatsFilter(filter)
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = filter.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.Bold,
                            color = textColor,
                            letterSpacing = 1.sp
                        )
                    }
                }
            }

            // --- SEARCH & SORT BAR ---
            StatsSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                isAlphabeticalSort = isAlphabeticalSort,
                onToggleSort = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isAlphabeticalSort = !isAlphabeticalSort
                }
            )

            // --- CONTENT: THE SCROLL OF KNOWLEDGE ---
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
            ) {

                // HERO CARD: TOTAL RITUAL TIME (Hides smoothly when searching)
                AnimatedVisibility(
                    visible = !isSearching,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        val animatedHours by animateIntAsState(targetValue = statsState.totalListeningHours, animationSpec = tween(1500, easing = FastOutSlowInEasing), label = "Hours")
                        val animatedMins by animateIntAsState(targetValue = statsState.totalListeningMinutes, animationSpec = tween(1500, easing = FastOutSlowInEasing), label = "Mins")

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp)
                                .shadow(8.dp, MaterialTheme.shapes.extraLarge, ambientColor = Color.Transparent, spotColor = AardBlue.copy(alpha = 0.2f))
                                .clip(MaterialTheme.shapes.extraLarge)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), MaterialTheme.shapes.extraLarge)
                                .padding(24.dp)
                        ) {
                            Column {
                                Text(
                                    text = "TOTAL MANIFESTATION TIME",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AardBlue,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.5.sp
                                )
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    modifier = Modifier.padding(top = 8.dp)
                                ) {
                                    Text(text = animatedHours.toString(), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                                    Text(text = "H ", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontWeight = FontWeight.Black, modifier = Modifier.padding(bottom = 12.dp))
                                    Text(text = animatedMins.toString(), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                                    Text(text = "M", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontWeight = FontWeight.Black, modifier = Modifier.padding(bottom = 12.dp))
                                }
                                Text(
                                    text = String.format(
                                        androidx.compose.ui.platform.LocalConfiguration.current.locales[0],
                                        "%.1f%% of lifetime listening",
                                        statsState.globalListeningSharePercent
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AardBlue.copy(alpha = 0.9f),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 10.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (processedArtists.isEmpty() && processedTracks.isEmpty() && isSearching) {
                    Box(modifier = Modifier.fillMaxWidth().padding(top = 64.dp), contentAlignment = Alignment.Center) {
                        Text("No archives match your query.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    }
                }

                // SECTION: TOP ARTISTS (THE VANGUARD)
                if (processedArtists.isNotEmpty()) {
                    DetailedSectionTitle(main = "THE VANGUARD", sub = if (isSearching) "Matching Artists" else "Most summoned artists")

                    // Only show Hero #1 format if we aren't searching and we aren't alphabetical
                    if (!isSearching && !isAlphabeticalSort) {
                        val topArtist = processedArtists.first()
                        TopArtistHeroCard(
                            artist = topArtist,
                            onClick = { handleArtistClick(topArtist.name) }
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        processedArtists.drop(1).forEachIndexed { index, artist ->
                            StatRow(
                                rank = index + 2,
                                item = artist,
                                onClick = { handleArtistClick(artist.name) }
                            )
                        }
                    } else {
                        // Standard list for search/sort results
                        processedArtists.forEachIndexed { index, artist ->
                            StatRow(
                                rank = index + 1,
                                item = artist,
                                onClick = { handleArtistClick(artist.name) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(36.dp))

                // SECTION: TOP TRACKS (THE CHANTS)
                if (processedTracks.isNotEmpty()) {
                    DetailedSectionTitle(main = "THE CHANTS", sub = if (isSearching) "Matching Tracks" else "Highest frequencies recorded")

                    val maxTrackPlays = statsState.topTracks.maxOfOrNull { it.playCount } ?: 1

                    processedTracks.forEachIndexed { index, track ->
                        RelativeTrackStatRow(
                            rank = index + 1,
                            item = track,
                            maxPlays = maxTrackPlays,
                            isSearching = isSearching,
                            onArtistClick = { handleArtistClick(track.secondaryText) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(120.dp)) // Padding for MiniPlayer
            }
        }
    }
}

// ==========================================
// --- PREMIUM STAT COMPONENTS ---
// ==========================================

@Composable
fun StatsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isAlphabeticalSort: Boolean,
    onToggleSort: () -> Unit
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Search Pill
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(AardBlue),
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Search,
                keyboardType = KeyboardType.Text
            ),
            keyboardActions = KeyboardActions(
                onSearch = { keyboardController?.hide() }
            ),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f), CircleShape)
                .testTag(KeyboardTestTags.STATS_SEARCH_FIELD),
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("Filter archives...", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), style = MaterialTheme.typography.bodyLarge)
                        }
                        innerTextField()
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onQueryChange("")
                        }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, "Clear", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        )

        Spacer(modifier = Modifier.width(12.dp))

        // Sort Button
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (isAlphabeticalSort) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                .bounceClick {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    onToggleSort()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Sort,
                contentDescription = "Sort",
                tint = if (isAlphabeticalSort) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}


@Composable
private fun TopArtistHeroCard(
    artist: StatItem,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .shadow(16.dp, RoundedCornerShape(24.dp), ambientColor = Color.Transparent, spotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics {
                role = Role.Button
                contentDescription = "Open artist ${artist.name}"
            }
            .bounceClick(onClick = onClick)
    ) {
        // High-Resolution Image
        AsyncImage(
            model = artist.imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Gradient overlay for text readability
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.5f to Color.Black.copy(alpha = 0.3f),
                        1.0f to Color.Black.copy(alpha = 0.95f)
                    )
                )
        )

        // Giant Background "#1"
        Text(
            text = "#1",
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 120.sp),
            color = Color.White.copy(alpha = 0.1f),
            fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 16.dp, y = (-20).dp)
        )

        // Metadata
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(20.dp)
        ) {
            Text(
                text = "TOP ARTIST",
                style = MaterialTheme.typography.labelSmall,
                color = IgniRed,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = artist.name,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${artist.playCount} SUMMONS",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White.copy(alpha = 0.7f),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun RelativeTrackStatRow(
    rank: Int,
    item: StatItem,
    maxPlays: Int,
    isSearching: Boolean,
    onArtistClick: () -> Unit
) {
    // Calculate the percentage of this track's plays relative to the #1 track
    val targetFraction = (item.playCount.toFloat() / maxPlays.coerceAtLeast(1).toFloat()).coerceIn(0.1f, 1f)

    val animatedFraction by animateFloatAsState(
        targetValue = if (isSearching) 0f else targetFraction, // Don't show bars when searching to keep UI clean
        animationSpec = tween(1500, delayMillis = rank * 100, easing = FastOutSlowInEasing),
        label = "BarFill"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.03f))
            .semantics {
                role = Role.Button
                contentDescription = "Open artist ${item.secondaryText} for ${item.name}"
            }
            .bounceClick(onClick = onArtistClick)
    ) {
        // THE DATA BAR (Fills from the left)
        if (!isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedFraction)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                AardBlue.copy(alpha = 0.2f),
                                AardBlue.copy(alpha = 0.05f)
                            )
                        )
                    )
            )
        }

        // THE CONTENT
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "#$rank",
                modifier = Modifier.width(36.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = if (rank == 1 && !isSearching) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
            )

            AsyncImage(
                model = item.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            )

            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.secondaryText.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = item.playCount.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun StatRow(
    rank: Int,
    item: StatItem,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .semantics {
                role = Role.Button
                contentDescription = "Open artist ${item.name}"
            }
            .bounceClick(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "#$rank",
            modifier = Modifier.width(44.dp),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )

        AsyncImage(
            model = item.imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
        )

        Column(modifier = Modifier.padding(start = 16.dp).weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (item.secondaryText.isNotBlank()) {
                    "${item.playCount} SUMMONS • ${item.secondaryText.uppercase()}"
                } else {
                    "${item.playCount} SUMMONS"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )
        }
    }
}

@Composable
private fun DetailedSectionTitle(main: String, sub: String) {
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        Text(
            text = main,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = sub.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
    }
}