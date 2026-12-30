package com.tigerplayer.ui.settings.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.data.local.TigerAccentStyle
import com.tigerplayer.service.HapticsDebugEvent
import com.tigerplayer.service.HapticsDebugState
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.TigerNeonRed
import com.tigerplayer.ui.theme.TigerSpectralViolet
import com.tigerplayer.ui.theme.TigerToxicLime
import java.util.Locale

fun resolveAccentColor(accentStyle: TigerAccentStyle): Color = when (accentStyle) {
    TigerAccentStyle.NEON_RED -> TigerNeonRed
    TigerAccentStyle.NEON_ORANGE -> TigerNeonOrange
    TigerAccentStyle.CYBER_CYAN -> TigerCyberCyan
    TigerAccentStyle.TOXIC_LIME -> TigerToxicLime
    TigerAccentStyle.SPECTRAL_VIOLET -> TigerSpectralViolet
}

@Composable
fun HapticsDebugPanel(
    debugState: HapticsDebugState,
    accent: Color,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false
) {
    val eventLabel = when (debugState.event) {
        HapticsDebugEvent.IDLE -> "IDLE"
        HapticsDebugEvent.STATUS -> "STATUS"
        HapticsDebugEvent.SKIP -> "SKIP"
        HapticsDebugEvent.FIRE -> "FIRE"
    }
    val reason = debugState.reason.ifBlank { "none" }
    val detailColor = if (isCompact) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    }
    val detailFontSize = if (isCompact) 10.sp else MaterialTheme.typography.bodySmall.fontSize
    val cooldownLabel = if (isCompact) "cooldown" else "cooldownLeft"

    Column(
        modifier = modifier.padding(
            horizontal = if (isCompact) 14.dp else 16.dp,
            vertical = if (isCompact) 10.dp else 12.dp
        )
    ) {
        Text(
            text = if (isCompact) "HAPTICS TELEMETRY DEBUG" else "HAPTICS DEBUG",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Black,
            color = accent,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(if (isCompact) 6.dp else 8.dp))
        Text(
            text = "event=$eventLabel reason=$reason",
            style = MaterialTheme.typography.bodySmall,
            fontSize = if (isCompact) 11.sp else MaterialTheme.typography.bodySmall.fontSize,
            color = if (isCompact) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
            fontWeight = FontWeight.Bold
        )
        if (!isCompact) {
            Spacer(modifier = Modifier.height(4.dp))
        }
        Text(
            text = "enabled=${debugState.enabled} playing=${debugState.isPlaying} profile=${debugState.profile.name}",
            style = MaterialTheme.typography.bodySmall,
            fontSize = detailFontSize,
            color = detailColor
        )
        Text(
            text = "routeToSystem=${debugState.routeToSystemDecoderDsp} bitPerfect=${debugState.isBitPerfectMode} $cooldownLabel=${debugState.cooldownRemainingMs}ms",
            style = MaterialTheme.typography.bodySmall,
            fontSize = detailFontSize,
            color = detailColor
        )
        Text(
            text = "raw=${"%.3f".format(Locale.US, debugState.rawScore)} smooth=${"%.3f".format(Locale.US, debugState.smoothedScore)} min=${"%.3f".format(Locale.US, debugState.minScore)}",
            style = MaterialTheme.typography.bodySmall,
            fontSize = detailFontSize,
            color = detailColor
        )
        Text(
            text = "bass=${"%.3f".format(Locale.US, debugState.bass)} energy=${"%.3f".format(Locale.US, debugState.energy)} flux=${"%.3f".format(Locale.US, debugState.flux)}",
            style = MaterialTheme.typography.bodySmall,
            fontSize = detailFontSize,
            color = detailColor
        )
        Text(
            text = "pulses=${debugState.pulseCount} amp=${debugState.amplitude} dur=${debugState.durationMs}ms",
            style = MaterialTheme.typography.bodySmall,
            fontSize = detailFontSize,
            color = detailColor
        )
    }
}
