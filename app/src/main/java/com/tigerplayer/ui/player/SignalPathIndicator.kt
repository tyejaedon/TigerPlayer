package com.tigerplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.engine.SignalPathState
import com.tigerplayer.utils.BluetoothDeviceInfo
import java.util.Locale

object SignalPathTestTags {
    const val BADGE = "signal_path_badge"
    const val DETAIL_SHEET = "signal_path_detail_sheet"
    const val HAL_NOTE = "signal_path_hal_note"
}

enum class SignalPathTier {
    BIT_PERFECT,
    DIRECT_HI_RES,
    OFFLOAD,
    DSP_ACTIVE,
    STANDARD
}

data class SignalPathNode(
    val stage: String,
    val title: String,
    val detail: String,
    val isBypassed: Boolean = false
)

data class SignalPathSummary(
    val tier: SignalPathTier,
    val badgeLabel: String,
    val sourceLabel: String,
    val chainNodes: List<SignalPathNode>,
    val halWorkaroundNote: String? = null
)

/**
 * Pure JVM-testable formatter turning [SignalPathState] + track/device metadata into a
 * human-readable badge label and ordered signal-chain breakdown (issue #70).
 */
object SignalPathFormatter {

    fun format(
        state: SignalPathState,
        track: AudioTrack? = null,
        bluetoothDevice: BluetoothDeviceInfo = BluetoothDeviceInfo()
    ): SignalPathSummary {
        val tier = when {
            state.isBitPerfect -> SignalPathTier.BIT_PERFECT
            state.isDirectOutput && state.isBitPerfectBypass -> SignalPathTier.DIRECT_HI_RES
            state.isOffloadActive -> SignalPathTier.OFFLOAD
            !state.isBitPerfectBypass -> SignalPathTier.DSP_ACTIVE
            else -> SignalPathTier.STANDARD
        }

        val badgeLabel = when (tier) {
            SignalPathTier.BIT_PERFECT -> "BIT-PERFECT"
            SignalPathTier.DIRECT_HI_RES -> "HI-RES DIRECT"
            SignalPathTier.OFFLOAD -> "OFFLOAD"
            SignalPathTier.DSP_ACTIVE -> "32-BIT DSP"
            SignalPathTier.STANDARD -> if (state.outputBitDepth > 0) "PCM ${state.outputBitDepth}-BIT" else "PCM"
        }

        val codec = state.inputCodec.ifBlank { inferCodec(track?.mimeType.orEmpty()) }.ifBlank { "Audio" }
        val sampleRateHz = state.inputSampleRateHz.takeIf { it > 0 } ?: (track?.sampleRate ?: 0)
        val bitrateKbps = state.inputBitrateKbps.takeIf { it > 0 } ?: ((track?.bitrate ?: 0) / 1000)
        val rateText = formatSampleRate(sampleRateHz)

        val sourceLabel = buildString {
            append(codec)
            if (state.inputBitDepth > 0 && rateText.isNotBlank()) {
                append(" ${state.inputBitDepth}/$rateText")
            } else if (state.isLosslessInput && rateText.isNotBlank()) {
                append(" $rateText")
            } else if (bitrateKbps > 0) {
                append(" ${bitrateKbps}k")
            } else if (rateText.isNotBlank()) {
                append(" $rateText")
            }
        }

        val sourceDetail = buildList {
            if (state.inputBitDepth > 0) add("${state.inputBitDepth}-bit")
            if (sampleRateHz > 0) add("${sampleRateHz} Hz")
            if (bitrateKbps > 0) add("$bitrateKbps kbps")
            if (state.inputChannelCount == 2) add("Stereo")
            else if (state.inputChannelCount == 1) add("Mono")
            else if (state.inputChannelCount > 2) add("${state.inputChannelCount}ch")
            if (state.isLosslessInput) add("Lossless")
        }.joinToString(" • ").ifBlank { track?.mimeType.orEmpty().ifBlank { "Format pending" } }

        val decoderTitle = state.decoderPathLabel.ifBlank {
            when {
                state.isOffloadActive -> "Hardware Offload"
                state.isDirectOutput -> "Direct Hi-Res PCM"
                state.isBitPerfectBypass -> "PCM Passthrough"
                else -> "Software PCM Mixer"
            }
        }
        val outputRateText = formatSampleRate(state.outputSampleRateHz.takeIf { it > 0 } ?: sampleRateHz)
        val outEncoding = state.outputEncodingLabel.ifBlank {
            if (state.outputBitDepth > 0) "${state.outputBitDepth}-bit PCM" else "Standard PCM"
        }
        val decoderDetail = buildList {
            add(outEncoding)
            if (outputRateText.isNotBlank()) add("$outputRateText kHz")
        }.joinToString(" @ ")

        val dspTitle = if (state.isBitPerfectBypass) "Bypassed" else "32-bit Float DSP"
        val dspDetail = if (state.isBitPerfectBypass) {
            "Untouched signal path (no EQ, FX, or ReplayGain)"
        } else {
            val processors = state.activeProcessors.ifEmpty { listOf("Active processing") }
            val headroom = if (state.autoHeadroomDb < -0.01f) {
                String.format(Locale.ROOT, " • %.1f dB headroom", state.autoHeadroomDb)
            } else ""
            processors.joinToString(", ") + headroom
        }

        val routeTitle = when {
            bluetoothDevice.isConnected && bluetoothDevice.name.isNotBlank() -> bluetoothDevice.name
            state.outputRouteLabel.isNotBlank() -> state.outputRouteLabel
            else -> "Built-in Speaker"
        }
        val routeDetail = buildList {
            if (bluetoothDevice.isConnected && bluetoothDevice.codec.isNotBlank()) {
                add(bluetoothDevice.codec)
            }
            if (state.isDirectOutput) add("Direct output")
            if (state.isOffloadActive) add("Offloaded")
            if (state.isFloatOutputDisabledForHal) add("Integer PCM (HAL safe)")
        }.joinToString(" • ").ifBlank { "System audio route" }

        val halNote = if (state.isFloatOutputDisabledForHal) {
            "Samsung HAL compatibility mode active: integer PCM output enforced (float output disabled)."
        } else {
            null
        }

        return SignalPathSummary(
            tier = tier,
            badgeLabel = badgeLabel,
            sourceLabel = sourceLabel,
            chainNodes = listOf(
                SignalPathNode(stage = "SOURCE", title = sourceLabel, detail = sourceDetail),
                SignalPathNode(stage = "DECODER", title = decoderTitle, detail = decoderDetail),
                SignalPathNode(stage = "DSP", title = dspTitle, detail = dspDetail, isBypassed = state.isBitPerfectBypass),
                SignalPathNode(stage = "OUTPUT", title = routeTitle, detail = routeDetail)
            ),
            halWorkaroundNote = halNote
        )
    }

    private fun formatSampleRate(sampleRateHz: Int): String {
        if (sampleRateHz <= 0) return ""
        return if (sampleRateHz % 1000 == 0) {
            "${sampleRateHz / 1000}"
        } else {
            String.format(Locale.ROOT, "%.1f", sampleRateHz / 1000.0)
        }
    }

    private fun inferCodec(mimeType: String): String {
        val lower = mimeType.lowercase(Locale.ROOT)
        return when {
            lower.contains("flac") -> "FLAC"
            lower.contains("alac") -> "ALAC"
            lower.contains("wav") -> "WAV"
            lower.contains("aiff") -> "AIFF"
            lower.contains("mpeg") || lower.contains("mp3") -> "MP3"
            lower.contains("mp4a") || lower.contains("aac") -> "AAC"
            lower.contains("opus") -> "OPUS"
            lower.contains("vorbis") -> "VORBIS"
            lower.contains("spotify") -> "Spotify"
            lower.contains("pcm") || lower.contains("raw") -> "PCM"
            else -> ""
        }
    }
}

private fun tierColor(tier: SignalPathTier): Color = when (tier) {
    SignalPathTier.BIT_PERFECT -> Color(0xFF10B981)
    SignalPathTier.DIRECT_HI_RES, SignalPathTier.OFFLOAD -> Color(0xFF22D3EE)
    SignalPathTier.DSP_ACTIVE -> Color(0xFFF59E0B)
    SignalPathTier.STANDARD -> Color(0xFF94A3B8)
}

@Composable
fun SignalPathBadge(
    summary: SignalPathSummary,
    onClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val accent = tierColor(summary.tier)
    Row(
        modifier = modifier
            .then(if (compact) Modifier else Modifier.defaultMinSize(minHeight = 36.dp))
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(0.75.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .testTag(SignalPathTestTags.BADGE)
            .semantics {
                role = Role.Button
                contentDescription = "Signal path ${summary.badgeLabel}, ${summary.sourceLabel}. Tap for details."
            }
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 3.dp else 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 5.dp else 6.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (compact) summary.badgeLabel else "${summary.badgeLabel} • ${summary.sourceLabel}",
            color = accent,
            fontSize = if (compact) 9.sp else 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SignalPathDetailSheet(
    summary: SignalPathSummary,
    onDismiss: () -> Unit,
    compact: Boolean = false
) {
    val accent = tierColor(summary.tier)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(SignalPathTestTags.DETAIL_SHEET),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", color = accent, fontWeight = FontWeight.Bold)
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "SIGNAL PATH",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = summary.badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
            ) {
                summary.chainNodes.forEachIndexed { index, node ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = node.stage,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.width(if (compact) 58.dp else 68.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = node.title,
                                style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (node.isBypassed) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = node.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (index < summary.chainNodes.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }

                summary.halWorkaroundNote?.let { note ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Surface(
                        color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(SignalPathTestTags.HAL_NOTE)
                    ) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    )
}
