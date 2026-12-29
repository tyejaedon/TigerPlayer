package com.tigerplayer.ui.equalizer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.tigerplayer.engine.AcousticEnvironmentMode
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tigerplayer.data.model.HeadphoneSearchResult
import com.tigerplayer.ui.devices.AudioDevicesHubSheet
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import java.util.Locale

/**
 * Industry-standard Parametric Equalizer and AutoEq Hub.
 *
 * Configured dynamically for both compact cover screens ([isCoverScreen] = true)
 * and full-screen smartphone studio displays ([isCoverScreen] = false).
 */
@Composable
fun EqualizerHubView(
    modifier: Modifier = Modifier,
    isCoverScreen: Boolean = false,
    viewModel: EqualizerHubViewModel = hiltViewModel(),
    onClose: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showAutoEqDialog by remember { mutableStateOf(false) }
    var showAudioDevicesSheet by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("EqualizerHubView"),
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues).fillMaxSize()) {
            if (isCoverScreen) {
                CoverScreenEqualizerLayout(
                    state = uiState,
                    viewModel = viewModel,
                    onOpenAutoEq = { showAutoEqDialog = true },
                    onOpenAudioDevices = { showAudioDevicesSheet = true },
                    onClose = onClose
                )
            } else {
                MainAppStudioEqualizerLayout(
                    state = uiState,
                    viewModel = viewModel,
                    onOpenAutoEq = { showAutoEqDialog = true },
                    onOpenAudioDevices = { showAudioDevicesSheet = true },
                    onClose = onClose
                )
            }
        }
    }

    // AutoEq Headphone Catalog & Importer Sheet
    if (showAutoEqDialog) {
        AutoEqSelectorSheet(
            query = uiState.autoEqQuery,
            isSearching = uiState.isSearchingAutoEq,
            searchResults = uiState.autoEqSearchResults,
            connectedDeviceName = uiState.connectedDeviceName,
            currentBandMode = uiState.bandMode,
            isCoverScreen = isCoverScreen,
            activeAutoEqModel = uiState.autoEqModel,
            onQueryChanged = viewModel::searchAutoEq,
            onAutoMatchDevice = {
                viewModel.autoMatchConnectedDevice()
                showAutoEqDialog = false
            },
            onSelect = { item, forceParametric ->
                viewModel.applyAutoEqProfile(item, forceParametric = forceParametric)
                showAutoEqDialog = false
            },
            onRemoveAutoEq = viewModel::removeAutoEqProfile,
            onImportRawText = { rawText, profileName ->
                viewModel.importRawAutoEq(rawText, profileName)
            },
            onDismiss = { showAutoEqDialog = false }
        )
    }

    if (showAudioDevicesSheet) {
        AudioDevicesHubSheet(
            onDismiss = { showAudioDevicesSheet = false }
        )
    }
}

/**
 * Compact cover screen layout: High-contrast, touch-optimized for small displays.
 */
@Composable
private fun CoverScreenEqualizerLayout(
    state: EqualizerHubUiState,
    viewModel: EqualizerHubViewModel,
    onOpenAutoEq: () -> Unit,
    onOpenAudioDevices: () -> Unit = {},
    onClose: (() -> Unit)?
) {
    var showFaderOverlay by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (state.isEqEnabled) TigerNeonOrange else Color.Gray)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_peq_hub_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                        letterSpacing = 1.sp
                    )
                    if (state.autoEqModel != null) {
                        Text(
                            text = " • AUTOEQ",
                            style = MaterialTheme.typography.labelSmall,
                            color = TigerCyberCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        .clickable(onClick = onOpenAudioDevices)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("CoverEqOpenDevicesButton"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(
                            com.tigerplayer.R.string.eq_target_label,
                            state.connectedDeviceName
                                .ifBlank { androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_speaker_wired) }
                                .uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Switch(
                    checked = state.isEqEnabled,
                    onCheckedChange = viewModel::toggleMasterEq,
                    modifier = Modifier
                        .scale(0.85f)
                        .testTag("EqMasterSwitch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = TigerNeonOrange,
                        uncheckedThumbColor = Color.Gray,
                        uncheckedTrackColor = Color.DarkGray
                    )
                )

                if (onClose != null) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .size(48.dp)
                            .testTag("EqCloseButton")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close EQ",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // DSP Signal Chain Pill (Parity with MainAppStudioEqualizerLayout)
        DspSignalChainPill(state = state)

        TwoWayEngineSourceSwitcher(
            activeSource = state.activeEngineSource,
            onSelectSource = viewModel::setActiveEngineSource,
            allowToggleOff = true,
            onToggleOff = {
                if (state.activeEngineSource == EqualizerEngineSource.SPATIAL_NODES) {
                    viewModel.setActiveEngineSource(EqualizerEngineSource.PARAMETRIC_BANDS)
                } else {
                    viewModel.resetToFlat()
                }
            }
        )

        // 2. Frequency Response Curve Preview (Interactive, Parity with Main Screen)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .glassEffect(RoundedCornerShape(14.dp))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                EqualizerFrequencyCurve(
                    points = state.frequencyCurvePoints,
                    bands = state.bands,
                    isInteractive = true,
                    selectedBandIndex = state.selectedBandIndex,
                    audioFrame = viewModel.audioReactiveFrame.collectAsStateWithLifecycle().value,
                    onNodeDragged = { idx, newFreq, newGain ->
                        if (state.autoEqModel != null) {
                            viewModel.updateBandFrequencyAndGain(idx, newFreq, newGain)
                        } else {
                            viewModel.updateBandGain(idx, newGain)
                        }
                    },
                    onBandSelected = viewModel::setSelectedBand,
                    modifier = Modifier.fillMaxSize(),
                    curveColor = if (state.isEqEnabled) TigerCyberCyan else Color.Gray
                )

                // Headroom Badge
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.isClippingImminent) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Clipping Warning",
                            tint = TigerNeonOrange,
                            modifier = Modifier.size(10.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                    }
                    Text(
                        text = "PK: ${String.format(Locale.US, "%.1f", state.compositePeakDb)} dB",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.isClippingImminent) TigerNeonOrange else Color.White.copy(alpha = 0.8f)
                    )
                }

                // Active Preset / AutoEq Label + Status Message
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.activePresetName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!state.statusMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = state.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = TigerCyberCyan,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // AutoEq Headphone Catalog, Restore & Remove Bar + Band Mode Selector
        val isCoverAutoEqModified = state.isAutoEqModified && state.autoEqModel != null
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1.2f)
                    .height(48.dp)
                    .glassEffect(RoundedCornerShape(12.dp))
                    .border(
                        1.dp,
                        if (isCoverAutoEqModified) TigerNeonOrange.copy(alpha = 0.6f)
                        else if (state.autoEqModel != null) TigerCyberCyan.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable {
                        if (isCoverAutoEqModified) {
                            viewModel.restoreAutoEqProfile()
                        } else {
                            onOpenAutoEq()
                        }
                    }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isCoverAutoEqModified) Icons.Default.RestartAlt else Icons.Default.Headphones,
                            contentDescription = null,
                            tint = if (isCoverAutoEqModified) TigerNeonOrange else TigerCyberCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                isCoverAutoEqModified -> "Restore (${state.autoEqModel})"
                                state.autoEqModel != null -> "AutoEq: ${state.autoEqModel}"
                                else -> "AutoEq Catalog"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isCoverAutoEqModified) TigerNeonOrange else if (state.autoEqModel != null) TigerCyberCyan else MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (state.autoEqModel != null) {
                        IconButton(
                            onClick = viewModel::removeAutoEqProfile,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .size(48.dp)
                                .testTag("EqRemoveAutoEqButton")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Disable AutoEq",
                                tint = TigerNeonOrange,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "CATALOG ➔",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = TigerCyberCyan,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            // Band Mode Selector Pill (5-Band / 10-Band ISO parity with Main Screen)
            Box(
                modifier = Modifier
                    .weight(0.8f)
                    .height(48.dp)
                    .glassEffect(RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EqualizerBandMode.entries.forEach { mode ->
                        val selected = state.bandMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) TigerNeonOrange else Color.Transparent)
                                .clickable { viewModel.setBandMode(mode) }
                                .testTag("CoverEqBandMode_${mode.name}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (mode == EqualizerBandMode.FIVE_BAND) "5-Band" else "10-Band",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Preamp & Headroom Bar (Parity with Main Screen)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .glassEffect(RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_preamp_label),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.width(10.dp))
            val preampSliderState = remember {
                androidx.compose.material3.SliderState(
                    value = state.preampDb,
                    trackRange = -15f..6f
                )
            }
            LaunchedEffect(state.preampDb) {
                if (kotlin.math.abs(preampSliderState.value - state.preampDb) > 0.001f) {
                    preampSliderState.value = state.preampDb
                }
            }
            Slider(
                state = preampSliderState,
                onValueChange = viewModel::setPreamp,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .testTag("CoverEqPreampSlider"),
                colors = SliderDefaults.colors(
                    thumbColor = TigerCyberCyan,
                    activeTrackColor = TigerCyberCyan
                )
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = String.format(Locale.US, "%+.1f dB", state.preampDb),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = if (state.preampDb > 0f) TigerNeonOrange else MaterialTheme.colorScheme.onSurface
            )
        }

        // 3. Band Selector & Fine-Tune Cards
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = state.bands,
                key = { index, band -> "${band.id}_$index" }
            ) { index, band ->
                val isSelected = index == state.selectedBandIndex

                Box(
                    modifier = Modifier
                        .width(92.dp)
                        .height(206.dp)
                        .bounceClick { viewModel.setSelectedBand(index) }
                        .testTag("EqBandCard_$index")
                        .glassEffect(RoundedCornerShape(14.dp))
                        .then(
                            if (isSelected) Modifier.border(1.5.dp, TigerCyberCyan, RoundedCornerShape(14.dp))
                            else Modifier.border(0.75.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = band.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (band.isEnabled) band.color else Color.Gray,
                            fontSize = 11.sp
                        )

                        Text(
                            text = String.format(Locale.US, "%+.1f", band.gainDb),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            color = if (band.isEnabled) MaterialTheme.colorScheme.onSurface else Color.Gray,
                            fontSize = 14.sp
                        )

                        IconButton(
                            onClick = { viewModel.stepBandGain(index, 0.5f) },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), CircleShape)
                                .testTag("EqBandInc_$index")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Boost",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = { viewModel.stepBandGain(index, -0.5f) },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), CircleShape)
                                .testTag("EqBandDec_$index")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = "Cut",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (band.isEnabled) EmeraldNeon.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                )
                                .clickable { viewModel.toggleBandEnabled(index) }
                                .testTag("EqBandToggle_$index"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = androidx.compose.ui.res.stringResource(if (band.isEnabled) com.tigerplayer.R.string.eq_on else com.tigerplayer.R.string.eq_byp),
                                color = if (band.isEnabled) EmeraldNeon else Color.Gray,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Precision Faders Overlay Trigger (Parity with Main Screen)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            TigerCyberCyan.copy(alpha = 0.22f),
                            TigerNeonOrange.copy(alpha = 0.18f),
                            TigerCyberCyan.copy(alpha = 0.22f)
                        )
                    ),
                    shape = RoundedCornerShape(24.dp)
                )
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(TigerCyberCyan, TigerNeonOrange, TigerCyberCyan)
                    ),
                    shape = RoundedCornerShape(24.dp)
                )
                .bounceClick { showFaderOverlay = true }
                .testTag("CoverTuneFrequencyBandsButton"),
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
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_tune_bands_button),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface,
                    letterSpacing = 1.sp,
                    fontSize = 11.sp
                )
            }
        }

        // 4. Quick Presets & AutoEq Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onOpenAutoEq,
                colors = ButtonDefaults.buttonColors(containerColor = TigerCyberCyan),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("EqAutoEqButton")
            ) {
                Icon(
                    imageVector = Icons.Default.Headphones,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("AutoEq", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            if (isCoverAutoEqModified) {
                Button(
                    onClick = viewModel::restoreAutoEqProfile,
                    colors = ButtonDefaults.buttonColors(containerColor = TigerNeonOrange),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("EqRestoreAutoEqButton")
                ) {
                    Icon(
                        imageVector = Icons.Default.RestartAlt,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_restore), color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (state.autoEqModel != null) {
                OutlinedButton(
                    onClick = viewModel::removeAutoEqProfile,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("EqDisableAutoEqButton"),
                    border = BorderStroke(1.dp, TigerNeonOrange.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = TigerNeonOrange,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_disable_autoeq), color = TigerNeonOrange, fontSize = 11.sp)
                }
            }

            if (state.connectedDeviceName.isNotBlank()) {
                OutlinedButton(
                    onClick = viewModel::autoMatchConnectedDevice,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(40.dp),
                    border = BorderStroke(1.dp, TigerCyberCyan.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoFixHigh,
                        contentDescription = null,
                        tint = TigerCyberCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_match), color = TigerCyberCyan, fontSize = 11.sp)
                }
            }

            OutlinedButton(
                onClick = viewModel::resetToFlat,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("EqResetFlatButton"),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Icon(
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_flat), color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp)
            }

            EqualizerPresets.ALL_PRESETS.forEach { presetName ->
                val isSelected = state.activePresetName == presetName
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.applyPreset(presetName) },
                    label = { Text(presetName, fontSize = 11.sp) },
                    modifier = Modifier.height(40.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TigerNeonOrange,
                        selectedLabelColor = Color.Black,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    }

    if (showFaderOverlay) {
        FrequencyBandsTuningOverlay(
            state = state,
            viewModel = viewModel,
            onDismiss = { showFaderOverlay = false }
        )
    }
}

/**
 * Expansive Main App Studio Equalizer Layout.
 */
@Composable
private fun MainAppStudioEqualizerLayout(
    state: EqualizerHubUiState,
    viewModel: EqualizerHubViewModel,
    onOpenAutoEq: () -> Unit,
    onOpenAudioDevices: () -> Unit = {},
    onClose: (() -> Unit)?
) {
    var showFaderOverlay by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // 1. Studio Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = TigerCyberCyan,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_studio_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                        letterSpacing = 1.2.sp
                    )
                }
                Text(
                    text = androidx.compose.ui.res.stringResource(
                        com.tigerplayer.R.string.eq_target_label,
                        state.connectedDeviceName
                            .ifBlank { androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_speaker_wired) }
                            .uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .clickable(onClick = onOpenAudioDevices)
                        .testTag("MainEqOpenDevicesButton")
                )
                if (state.connectedDeviceName.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_auto_match),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = TigerCyberCyan,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(TigerCyberCyan.copy(alpha = 0.14f))
                            .clickable { viewModel.autoMatchConnectedDevice() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = state.isEqEnabled,
                    onCheckedChange = viewModel::toggleMasterEq,
                    modifier = Modifier.testTag("MainEqMasterSwitch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = TigerNeonOrange
                    )
                )

                if (onClose != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // DSP Signal Chain Pill
        DspSignalChainPill(state = state)

        Spacer(modifier = Modifier.height(10.dp))

        TwoWayEngineSourceSwitcher(
            activeSource = state.activeEngineSource,
            onSelectSource = viewModel::setActiveEngineSource,
            allowToggleOff = true,
            onToggleOff = {
                if (state.activeEngineSource == EqualizerEngineSource.SPATIAL_NODES) {
                    viewModel.setActiveEngineSource(EqualizerEngineSource.PARAMETRIC_BANDS)
                } else {
                    viewModel.resetToFlat()
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        // 2. Nested Studio Controls Tier: AutoEq Catalog/Restore + Band Mode Selector
        val isModified = state.isAutoEqModified && state.autoEqModel != null
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // AutoEq Headphone Catalog & Restore Pill
            Box(
                modifier = Modifier
                    .weight(1.15f)
                    .height(48.dp)
                    .glassEffect(RoundedCornerShape(12.dp))
                    .border(
                        1.dp,
                        if (isModified) TigerNeonOrange.copy(alpha = 0.6f)
                        else if (state.autoEqModel != null) TigerCyberCyan.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable {
                        if (isModified) {
                            viewModel.restoreAutoEqProfile()
                        } else {
                            onOpenAutoEq()
                        }
                    }
                    .padding(horizontal = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isModified) Icons.Default.RestartAlt else Icons.Default.Headphones,
                            contentDescription = null,
                            tint = if (isModified) TigerNeonOrange else TigerCyberCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = if (isModified) "Restore AutoEq" else "AutoEq Catalog",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    isModified -> "Revert edits"
                                    state.autoEqModel != null -> state.autoEqModel
                                    else -> "Harman Target"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isModified) TigerNeonOrange else if (state.autoEqModel != null) TigerCyberCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (state.autoEqModel != null) {
                        IconButton(
                            onClick = viewModel::removeAutoEqProfile,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .size(48.dp)
                                .testTag("MainEqRemoveAutoEqButton")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Disable AutoEq",
                                tint = TigerNeonOrange,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "CALIBRATE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = TigerCyberCyan,
                            fontSize = 9.sp
                        )
                    }
                }
            }

            // Frequency Bands Mode Selector Pill
            Box(
                modifier = Modifier
                    .weight(0.85f)
                    .height(48.dp)
                    .glassEffect(RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EqualizerBandMode.entries.forEach { mode ->
                        val selected = state.bandMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) TigerNeonOrange else Color.Transparent)
                                .clickable { viewModel.setBandMode(mode) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.title,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. Interactive Frequency Response Curve
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .glassEffect(RoundedCornerShape(16.dp))
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                EqualizerFrequencyCurve(
                    points = state.frequencyCurvePoints,
                    bands = state.bands,
                    isInteractive = true,
                    selectedBandIndex = state.selectedBandIndex,
                    audioFrame = viewModel.audioReactiveFrame.collectAsStateWithLifecycle().value,
                    onNodeDragged = { idx, newFreq, newGain ->
                        if (state.autoEqModel != null) {
                            viewModel.updateBandFrequencyAndGain(idx, newFreq, newGain)
                        } else {
                            viewModel.updateBandGain(idx, newGain)
                        }
                    },
                    onBandSelected = viewModel::setSelectedBand,
                    modifier = Modifier.fillMaxSize(),
                    curveColor = if (state.isEqEnabled) TigerCyberCyan else Color.Gray
                )

                // Headroom Telemetry
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.isClippingImminent) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Clipping Imminent",
                            tint = TigerNeonOrange,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = "Composite Peak: ${String.format(Locale.US, "%+.1f", state.compositePeakDb)} dB",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.isClippingImminent) TigerNeonOrange else EmeraldNeon
                    )
                }

                // Active Preset / Status Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(
                            com.tigerplayer.R.string.eq_profile_label,
                            state.activePresetName.uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.statusMessage?.isNotBlank() ?: false) {
                        Text(
                            text = state.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = TigerCyberCyan,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 4. Preamp & Headroom Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .glassEffect(RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_preamp_label),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(10.dp))
            val mainPreampSliderState = remember {
                androidx.compose.material3.SliderState(
                    value = state.preampDb,
                    trackRange = -15f..6f
                )
            }
            LaunchedEffect(state.preampDb) {
                if (kotlin.math.abs(mainPreampSliderState.value - state.preampDb) > 0.001f) {
                    mainPreampSliderState.value = state.preampDb
                }
            }
            Slider(
                state = mainPreampSliderState,
                onValueChange = viewModel::setPreamp,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = TigerCyberCyan,
                    activeTrackColor = TigerCyberCyan
                )
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = String.format(Locale.US, "%+.1f dB", state.preampDb),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (state.preampDb > 0f) TigerNeonOrange else MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 5. Glowing Capsule "TUNE FREQUENCY BANDS" Action Button (Same Width as Preamp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .shadow(16.dp, RoundedCornerShape(26.dp), spotColor = TigerCyberCyan)
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            TigerCyberCyan.copy(alpha = 0.25f),
                            TigerNeonOrange.copy(alpha = 0.2f),
                            TigerCyberCyan.copy(alpha = 0.25f)
                        )
                    ),
                    shape = RoundedCornerShape(26.dp)
                )
                .border(
                    width = 1.5.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(TigerCyberCyan, TigerNeonOrange, TigerCyberCyan)
                    ),
                    shape = RoundedCornerShape(26.dp)
                )
                .bounceClick { showFaderOverlay = true }
                .testTag("TuneFrequencyBandsButton"),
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
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_tune_bands_button),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface,
                    letterSpacing = 1.2.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 6. Preset Selector Bar
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.autoEqModel != null) {
                item {
                    OutlinedButton(
                        onClick = viewModel::removeAutoEqProfile,
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("MainEqDisableAutoEqChip"),
                        border = BorderStroke(1.dp, TigerNeonOrange.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = TigerNeonOrange,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_disable_autoeq), fontSize = 11.sp, color = TigerNeonOrange)
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = viewModel::resetToFlat,
                    modifier = Modifier.height(40.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_flat_reset), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }

            items(
                items = EqualizerPresets.ALL_PRESETS,
                key = { it }
            ) { preset ->
                val selected = state.activePresetName == preset
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.applyPreset(preset) },
                    label = { Text(preset, fontSize = 11.sp) },
                    modifier = Modifier.height(40.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TigerNeonOrange,
                        selectedLabelColor = Color.Black,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    }

    if (showFaderOverlay) {
        FrequencyBandsTuningOverlay(
            state = state,
            viewModel = viewModel,
            onDismiss = { showFaderOverlay = false }
        )
    }
}

/**
 * Dedicated Opaque Overlay Sheet hosting optimal-width side-scrollable precision faders.
 */
@Composable
private fun FrequencyBandsTuningOverlay(
    state: EqualizerHubUiState,
    viewModel: EqualizerHubViewModel,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Overlay Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(TigerCyberCyan.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = TigerCyberCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_precision_tuning_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onSurface,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = androidx.compose.ui.res.stringResource(
                                    com.tigerplayer.R.string.eq_mode_bands_subtitle,
                                    state.bandMode.title,
                                    state.bands.size
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TigerCyberCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .size(48.dp)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), CircleShape)
                            .testTag("CloseFaderOverlayButton")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.coverscreen_action_done),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                Spacer(modifier = Modifier.height(14.dp))

                // Precision Frequency Response Curve Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .glassEffect(RoundedCornerShape(14.dp))
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                ) {
                    EqualizerFrequencyCurve(
                        points = state.frequencyCurvePoints,
                        bands = state.bands,
                        isInteractive = true,
                        selectedBandIndex = state.selectedBandIndex,
                        audioFrame = viewModel.audioReactiveFrame.collectAsStateWithLifecycle().value,
                        onNodeDragged = { idx, newFreq, newGain ->
                            if (state.autoEqModel != null) {
                                viewModel.updateBandFrequencyAndGain(idx, newFreq, newGain)
                            } else {
                                viewModel.updateBandGain(idx, newGain)
                            }
                        },
                        onBandSelected = viewModel::setSelectedBand,
                        modifier = Modifier.fillMaxSize(),
                        curveColor = if (state.isEqEnabled) TigerCyberCyan else Color.Gray
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Precision Faders Header
                Text(
                    text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_precision_faders_label),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                // Side-Scrollable Studio Fader Bank with Optimal Width per Fader
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    itemsIndexed(
                        items = state.bands,
                        key = { index, band -> "${band.id}_$index" }
                    ) { index, band ->
                        val isSelected = index == state.selectedBandIndex
                        StudioFaderStrip(
                            band = band,
                            isSelected = isSelected,
                            onSelected = { viewModel.setSelectedBand(index) },
                            onGainChanged = { viewModel.updateBandGain(index, it) },
                            onToggleEnabled = { viewModel.toggleBandEnabled(index) },
                            modifier = Modifier.width(76.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Overlay Footer Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = viewModel::resetToFlat,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_reset_flat), color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = TigerNeonOrange),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_done_tuning), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
