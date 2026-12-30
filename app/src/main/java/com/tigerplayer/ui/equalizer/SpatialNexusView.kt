package com.tigerplayer.ui.equalizer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.glassEffect

@Composable
fun SpatialNexusView(
    modifier: Modifier = Modifier,
    viewModel: EqualizerHubViewModel = hiltViewModel(),
    onClose: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var isDraggingSpatialNode by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("SpatialNexusView"),
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState(), enabled = !isDraggingSpatialNode)
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EqualizerHeaderRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_spatial_nexus_title),
                icon = Icons.Default.GraphicEq,
                onClose = onClose
            )

            DspSignalChainPill(state = uiState)

            TwoWayEngineSourceSwitcher(
                activeSource = uiState.activeEngineSource,
                onSelectSource = viewModel::setActiveEngineSource,
                allowToggleOff = true,
                onToggleOff = { viewModel.setActiveEngineSource(EqualizerEngineSource.PARAMETRIC_BANDS) }
            )

            NexusSpatialCanvas(
                nodes = uiState.spatialNodes,
                curvePoints = uiState.frequencyCurvePoints,
                audioFrame = viewModel.audioReactiveFrame.collectAsStateWithLifecycle().value,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                onNodeDragged = viewModel::moveSpatialNode,
                onNodeDragStateChanged = { dragging -> isDraggingSpatialNode = dragging }
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_alignments_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp,
                    modifier = Modifier.padding(start = 6.dp)
                )
                NexusMoodPresetSelector(
                    presets = com.tigerplayer.data.local.CoverScreenEqPreset.entries.map { it.displayName },
                    selected = uiState.spatialMood,
                    onSelectMood = viewModel::setSpatialMoodPreset
                )
            }
        }
    }
}
