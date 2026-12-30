package com.tigerplayer.ui.equalizer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.R
import com.tigerplayer.engine.AudioReactiveFrame
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun EqualizerHeaderRow(
    title: String,
    icon: ImageVector,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TigerCyberCyan,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
                letterSpacing = 1.2.sp
            )
        }
        if (onClose != null) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun InteractiveCurveSection(
    points: List<Offset>,
    bands: List<ParametricBand>,
    selectedBandIndex: Int,
    audioFrame: AudioReactiveFrame?,
    isEqEnabled: Boolean,
    isAutoEqActive: Boolean,
    peakText: String,
    isClippingImminent: Boolean,
    presetLabel: String,
    statusMessage: String?,
    onUpdateBandFrequencyAndGain: (index: Int, freq: Float, gain: Float) -> Unit,
    onUpdateBandGain: (index: Int, gain: Float) -> Unit,
    onBandSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false
) {
    val cornerRadius = if (isCompact) 14.dp else 16.dp
    val shape = RoundedCornerShape(cornerRadius)
    val overlayPadding = if (isCompact) 6.dp else 10.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isCompact) 220.dp else 280.dp)
            .glassEffect(shape)
            .then(
                if (isCompact) {
                    Modifier
                } else {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), shape)
                }
            )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            EqualizerFrequencyCurve(
                points = points,
                bands = bands,
                isInteractive = true,
                selectedBandIndex = selectedBandIndex,
                audioFrame = audioFrame,
                onNodeDragged = { idx, newFreq, newGain ->
                    if (isAutoEqActive) {
                        onUpdateBandFrequencyAndGain(idx, newFreq, newGain)
                    } else {
                        onUpdateBandGain(idx, newGain)
                    }
                },
                onBandSelected = onBandSelected,
                modifier = Modifier.fillMaxSize(),
                curveColor = if (isEqEnabled) TigerCyberCyan else Color.Gray
            )

            // Headroom telemetry badge
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(overlayPadding)
                    .background(
                        Color.Black.copy(alpha = if (isCompact) 0.65f else 0.75f),
                        RoundedCornerShape(if (isCompact) 6.dp else 8.dp)
                    )
                    .padding(
                        horizontal = if (isCompact) 6.dp else 8.dp,
                        vertical = if (isCompact) 2.dp else 4.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isClippingImminent) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = if (isCompact) "Clipping Warning" else "Clipping Imminent",
                        tint = TigerNeonOrange,
                        modifier = Modifier.size(if (isCompact) 10.dp else 12.dp)
                    )
                    Spacer(modifier = Modifier.width(if (isCompact) 3.dp else 4.dp))
                }
                Text(
                    text = peakText,
                    fontSize = if (isCompact) 8.sp else 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isClippingImminent -> TigerNeonOrange
                        isCompact -> Color.White.copy(alpha = 0.8f)
                        else -> EmeraldNeon
                    }
                )
            }

            // Active preset / status row
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(overlayPadding),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = presetLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (isCompact) Modifier.weight(1f, fill = false) else Modifier
                )
                if (!statusMessage.isNullOrBlank()) {
                    if (isCompact) {
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = TigerCyberCyan,
                        fontSize = if (isCompact) 9.sp else 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun PreampSliderBar(
    preampDb: Float,
    onPreampChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false,
    sliderTestTag: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .glassEffect(RoundedCornerShape(12.dp))
            .padding(horizontal = if (isCompact) 12.dp else 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.eq_preamp_label),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = if (isCompact) 10.sp else MaterialTheme.typography.labelSmall.fontSize
        )
        Spacer(modifier = Modifier.width(10.dp))
        val preampSliderState = remember {
            SliderState(
                value = preampDb,
                trackRange = -15f..6f
            )
        }
        LaunchedEffect(preampDb) {
            if (abs(preampSliderState.value - preampDb) > 0.001f) {
                preampSliderState.value = preampDb
            }
        }
        Slider(
            state = preampSliderState,
            onValueChange = onPreampChange,
            modifier = Modifier
                .weight(1f)
                .then(if (isCompact) Modifier.height(40.dp) else Modifier)
                .then(if (sliderTestTag != null) Modifier.testTag(sliderTestTag) else Modifier),
            colors = SliderDefaults.colors(
                thumbColor = TigerCyberCyan,
                activeTrackColor = TigerCyberCyan
            )
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = String.format(Locale.US, "%+.1f dB", preampDb),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            fontSize = if (isCompact) 11.sp else MaterialTheme.typography.labelSmall.fontSize,
            color = if (preampDb > 0f) TigerNeonOrange else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun TuneBandsButton(
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false
) {
    val cornerRadius = if (isCompact) 24.dp else 26.dp
    val shape = RoundedCornerShape(cornerRadius)
    val fillAlphaCyan = if (isCompact) 0.22f else 0.25f
    val fillAlphaOrange = if (isCompact) 0.18f else 0.2f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isCompact) 48.dp else 52.dp)
            .then(
                if (isCompact) {
                    Modifier
                } else {
                    Modifier.shadow(16.dp, shape, spotColor = TigerCyberCyan)
                }
            )
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        TigerCyberCyan.copy(alpha = fillAlphaCyan),
                        TigerNeonOrange.copy(alpha = fillAlphaOrange),
                        TigerCyberCyan.copy(alpha = fillAlphaCyan)
                    )
                ),
                shape = shape
            )
            .border(
                width = if (isCompact) 1.dp else 1.5.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(TigerCyberCyan, TigerNeonOrange, TigerCyberCyan)
                ),
                shape = shape
            )
            .bounceClick(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = null,
                tint = TigerCyberCyan,
                modifier = Modifier.size(if (isCompact) 18.dp else 22.dp)
            )
            Spacer(modifier = Modifier.width(if (isCompact) 8.dp else 10.dp))
            Text(
                text = stringResource(R.string.eq_tune_bands_button),
                style = if (isCompact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
                letterSpacing = if (isCompact) 1.sp else 1.2.sp,
                fontSize = if (isCompact) 11.sp else MaterialTheme.typography.titleSmall.fontSize
            )
        }
    }
}
