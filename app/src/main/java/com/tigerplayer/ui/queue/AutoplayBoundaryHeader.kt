package com.tigerplayer.ui.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.ui.theme.glassEffect

/**
 * Shared glassmorphic divider and inline control strip separating user-queued tracks
 * from trailing Autoplay recommendations in both QueueScreen and CoverScreenQueueView.
 */
@Composable
fun AutoplayBoundaryHeader(
    isEnabled: Boolean,
    hasAutoQueuedItems: Boolean,
    onToggleEnabled: () -> Unit,
    onRefresh: () -> Unit,
    onClearAutoplay: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = Color(0xFF00E5FF),
    compact: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, accentColor.copy(alpha = 0.55f))
                    )
                )
        )

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .glassEffect(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.55f))
                .border(0.8.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(50))
                .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 3.dp else 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = if (isEnabled) accentColor else Color.White.copy(alpha = 0.45f),
                modifier = Modifier.size(if (compact) 12.dp else 14.dp)
            )
            Text(
                text = "AUTOPLAY",
                color = Color.White,
                fontSize = if (compact) 9.sp else 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isEnabled) accentColor.copy(alpha = 0.25f)
                        else Color.White.copy(alpha = 0.10f)
                    )
                    .border(
                        0.6.dp,
                        if (isEnabled) accentColor.copy(alpha = 0.7f)
                        else Color.White.copy(alpha = 0.22f),
                        CircleShape
                    )
                    .clickable(onClick = onToggleEnabled)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (isEnabled) "ON" else "OFF",
                    color = if (isEnabled) accentColor else Color.White.copy(alpha = 0.65f),
                    fontSize = if (compact) 8.5.sp else 9.sp,
                    fontWeight = FontWeight.Black
                )
            }

            if (isEnabled) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh autoplay suggestions",
                    tint = accentColor,
                    modifier = Modifier
                        .size(if (compact) 16.dp else 18.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRefresh)
                        .padding(1.dp)
                )
            }

            if (hasAutoQueuedItems) {
                Icon(
                    imageVector = Icons.Rounded.ClearAll,
                    contentDescription = "Clear autoplay suggestions",
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier
                        .size(if (compact) 16.dp else 18.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClearAutoplay)
                        .padding(1.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(accentColor.copy(alpha = 0.55f), Color.Transparent)
                    )
                )
        )
    }
}

/** Tiny inline glass badge marking a row as auto-queued by Session Radio. */
@Composable
fun AutoQueuedTag(
    accentColor: Color = Color(0xFF00E5FF),
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accentColor.copy(alpha = 0.16f))
            .border(0.6.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "AUTO",
            color = accentColor,
            fontSize = 8.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp
        )
    }
}
