package com.tigerplayer.ui.equalizer

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

@Composable
fun AcousticSpaceView(
    modifier: Modifier = Modifier,
    viewModel: EqualizerHubViewModel = hiltViewModel(),
    onClose: (() -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("AcousticSpaceView"),
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            EqualizerHeaderRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.eq_acoustic_space_title),
                icon = Icons.Default.AutoFixHigh,
                onClose = onClose
            )

            DspSignalChainPill(state = uiState)

            AcousticSpacePanel(
                currentMode = uiState.environmentMode,
                onSelectMode = viewModel::setAcousticEnvironment,
                modifier = Modifier.fillMaxWidth()
            )

            BinauralCrossfeedPanel(
                currentPreset = uiState.crossfeedPreset,
                isBuiltInSpeakerOutput = uiState.isBuiltInSpeakerOutput,
                onSelectPreset = viewModel::setCrossfeedPreset,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
