package com.tigerplayer.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tigerplayer.R
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect

// ==========================================
// --- 1. THE MAIN GRID (Adaptive Layout) ---
// ==========================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumGridCard(
    title: String,
    artist: String,
    artworkUri: Any?,
    trackCount: Int,
    year: String? = null,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    selectionOrder: Int? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val isSelected = selectionOrder != null
    val cardModifier = if (onLongClick != null) {
        modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    } else {
        modifier
            .fillMaxWidth()
            .bounceClick(onClick = onClick)
    }

    Column(
        modifier = cardModifier,
        horizontalAlignment = Alignment.Start
    ) {

        // COVER ART
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(
                    elevation = if (isActive || isSelected) 24.dp else 12.dp,
                    shape = RoundedCornerShape(24.dp),
                    spotColor = if (isActive || isSelected)
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    else Color.Black.copy(alpha = 0.3f)
                )
                .clip(RoundedCornerShape(24.dp))
                .then(
                    if (isSelected) {
                        Modifier.border(
                            width = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(24.dp)
                        )
                    } else Modifier
                )
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {

            AsyncImage(
                model = artworkUri,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                fallback = painterResource(R.drawable.ic_tiger_logo),
                error = painterResource(R.drawable.ic_tiger_logo),
                modifier = Modifier.fillMaxSize()
            )

            // Dynamic Overlay for better text readability if we added any on top
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(if (isSelected) 0.55f else 0.4f)),
                            startY = if (isSelected) 120f else 300f
                        )
                    )
            )

            if (selectionOrder != null) {
                SelectionOrderBadge(
                    orderNumber = selectionOrder,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )
            }

            // --- TRACK COUNT BADGE ---
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .glassEffect(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.5f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$trackCount CHANTS",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    fontSize = 9.sp
                )
            }

            if (year != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = year,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        fontSize = 10.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // METADATA
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = artist.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            letterSpacing = 0.5.sp
        )
    }
}

/**
 * Numbered glass pill badge indicating an album's position in an ordered multi-selection.
 */
@Composable
fun SelectionOrderBadge(
    orderNumber: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(28.dp)
            .shadow(8.dp, CircleShape, spotColor = accentColor.copy(alpha = 0.65f))
            .clip(CircleShape)
            .glassEffect(CircleShape)
            .background(accentColor.copy(alpha = 0.92f))
            .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = orderNumber.toString(),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Black,
            fontSize = 12.sp
        )
    }
}

/**
 * Floating glass action bar shared by the main Albums grid and Cover Screen AlbumPicker
 * during ordered multi-album selection.
 */
@Composable
fun MultiAlbumSelectionBar(
    selectedCount: Int,
    accentColor: Color,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 20.dp,
                shape = RoundedCornerShape(24.dp),
                spotColor = accentColor.copy(alpha = 0.45f),
                ambientColor = Color.Black
            )
            .clip(RoundedCornerShape(24.dp))
            .glassEffect(RoundedCornerShape(24.dp))
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.35f),
                        accentColor.copy(alpha = 0.40f),
                        Color.White.copy(alpha = 0.18f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            ),
        shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = 0.72f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.22f))
                    .border(1.dp, accentColor.copy(alpha = 0.55f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "$selectedCount",
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    fontSize = 12.sp
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SelectionActionPill(
                    icon = Icons.Rounded.PlayArrow,
                    contentDescription = "Play selected albums",
                    tint = Color.White,
                    containerColor = accentColor,
                    onClick = onPlay
                )
                SelectionActionPill(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    contentDescription = "Play selected albums next",
                    tint = Color.White,
                    containerColor = Color.White.copy(alpha = 0.14f),
                    onClick = onPlayNext
                )
                SelectionActionPill(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = "Add selected albums to queue",
                    tint = Color.White,
                    containerColor = Color.White.copy(alpha = 0.14f),
                    onClick = onAddToQueue
                )
                SelectionActionPill(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Clear album selection",
                    tint = Color.White.copy(alpha = 0.85f),
                    containerColor = Color.White.copy(alpha = 0.08f),
                    onClick = onClear
                )
            }
        }
    }
}

@Composable
private fun SelectionActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .bounceClick(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}
