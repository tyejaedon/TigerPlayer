package com.tigerplayer.ui.library

import android.annotation.SuppressLint
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.ui.theme.TigerTextHigh
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import java.util.concurrent.TimeUnit

import com.tigerplayer.ui.theme.aardBlue

// --- THE VANGUARD PALETTE (High Visibility) ---
val AardBlue = Color(0xFF4FC3F7) // Brighter blue for better dark-mode contrast
val IgniRed = Color(0xFFFF5252)  // Brighter red for visibility


@Composable
fun ScanningOverlay(progress: Int, total: Int) {
    val glassWhite = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
    val secondaryText = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.9f)) // Deepened for focus
            .pointerInput(Unit) {
                // CRUCIAL: Consume all touches so the user can't click things underneath
                detectTapGestures {  }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp) // S22: Reasonable outer bounds
                .glassEffect(MaterialTheme.shapes.extraLarge)
                .background(glassWhite, MaterialTheme.shapes.extraLarge)
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), MaterialTheme.shapes.extraLarge)
                .padding(horizontal = 24.dp, vertical = 32.dp), // S22: Tightened inner padding
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pulsing Icon Animation
            val infiniteTransition = rememberInfiniteTransition(label = "pulse")
            val alpha by infiniteTransition.animateFloat(
                initialValue = 0.5f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
                label = "iconAlpha"
            )

            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = AardBlue,
                modifier = Modifier
                    .size(64.dp) // Scaled down from 80.dp
                    .graphicsLayer { this.alpha = alpha }
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "INDEXING ARCHIVES",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            LinearProgressIndicator(
                progress = { if (total > 0) progress.toFloat() / total.toFloat() else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp) // Sleeker progress bar
                    .clip(CircleShape),
                color = IgniRed,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
            )

            Text(
                text = "Manifesting track $progress of $total...",
                modifier = Modifier.padding(top = 16.dp),
                style = MaterialTheme.typography.labelMedium, // Kept small to prevent wrapping
                color = secondaryText
            )
        }
    }
}

@Composable
 fun rememberAardPulse(): Float {
    val infiniteTransition = rememberInfiniteTransition(label = "AardPulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "Alpha"
    )
    return alpha
}