package com.tigerplayer.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tigerplayer.ui.coverscreen.CoverScreenTestTags
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import com.tigerplayer.BuildConfig
import com.tigerplayer.data.backup.RestoreStrategy
import com.tigerplayer.data.local.AudioReactiveHapticsProfile
import com.tigerplayer.data.local.CrossfeedPreset
import com.tigerplayer.data.local.DefaultPlayerView
import com.tigerplayer.data.local.ReplayGainMode
import com.tigerplayer.data.local.SkipShortAudio
import com.tigerplayer.data.local.ThemeMode
import com.tigerplayer.data.local.TigerAccentStyle
import com.tigerplayer.data.model.StorageBreakdown
import com.tigerplayer.service.HapticsDebugEvent
import com.tigerplayer.service.HapticsDebugState
import com.tigerplayer.ui.theme.PremiumGlassCard
import com.tigerplayer.ui.theme.SpotifyGreen
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.TigerNeonRed
import com.tigerplayer.ui.theme.TigerSpectralViolet
import com.tigerplayer.ui.theme.TigerToxicLime
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import com.tigerplayer.ui.theme.tigerGlow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onOpenEqualizer: (() -> Unit)? = null,
    onBackClick: () -> Unit
) {
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val rescan by viewModel.libraryRescanState.collectAsStateWithLifecycle()
    val hapticsDebug by viewModel.hapticsDebugState.collectAsStateWithLifecycle()
    val backupEvent by viewModel.backupEvent.collectAsStateWithLifecycle()
    val spotifyAuthError by viewModel.spotifyAuthError.collectAsStateWithLifecycle()
    val storageEventMessage by viewModel.storageEventMessage.collectAsStateWithLifecycle()
    val accent = accentColor(settings.accentStyle)

    val context = LocalContext.current

    if (spotifyAuthError != null) {
        SpotifyAuthErrorDialog(
            error = spotifyAuthError!!,
            onDismiss = viewModel::dismissSpotifyAuthError,
            onRetry = {
                viewModel.dismissSpotifyAuthError()
                viewModel.loginSpotify(context)
            },
            isCoverScreen = false
        )
    }
    LaunchedEffect(backupEvent) {
        val event = backupEvent ?: return@LaunchedEffect
        Toast.makeText(context, event.toDisplayMessage(), Toast.LENGTH_LONG).show()
        viewModel.consumeBackupEvent()
    }
    LaunchedEffect(storageEventMessage) {
        val message = storageEventMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.consumeStorageEventMessage()
    }

    var crossfadeSlider by remember(settings.crossfadeDurationSec) {
        mutableFloatStateOf(settings.crossfadeDurationSec.toFloat())
    }
    var replayGainPreampSlider by remember(settings.replayGainPreampDb) {
        mutableFloatStateOf(settings.replayGainPreampDb)
    }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text("Reset settings to defaults?") },
            text = { Text("All appearance, playback, and DSP preferences will be restored to their factory defaults.") },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirmDialog = false
                    viewModel.resetToDefaults()
                }) {
                    Text("RESET", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = "CONTROL MATRIX",
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showResetConfirmDialog = true }) {
                        Icon(Icons.Rounded.Restore, contentDescription = "Reset Defaults")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                modifier = Modifier.glassEffect(RectangleShape)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {

            // --- APPEARANCE SECTION ---
            MatrixSection(title = "Core Visuals", icon = Icons.Rounded.Palette, accent = accent) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("THEME MODE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, color = accent, letterSpacing = 1.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.name.replace("_", " ")) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.2f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                ListItem(
                    headlineContent = { Text("AMOLED BLACK", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Force pure #000000 surfaces") },
                    leadingContent = { Icon(Icons.Rounded.AutoAwesome, null, tint = accent) },
                    trailingContent = {
                        Switch(checked = settings.pureAmoledBlack, onCheckedChange = viewModel::setPureAmoledBlack)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                Column(modifier = Modifier.padding(16.dp)) {
                    Text("NEON ACCENT", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, color = accent, letterSpacing = 1.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        TigerAccentStyle.entries.forEach { style ->
                            val isSelected = style == settings.accentStyle
                            val swatch = accentColor(style)
                            val label = style.name.replace("_", " ")
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .semantics {
                                        role = Role.RadioButton
                                        selected = isSelected
                                        contentDescription = "Accent color $label"
                                    }
                                    .then(if (isSelected) Modifier.tigerGlow(swatch) else Modifier)
                                    .bounceClick { viewModel.setAccentStyle(style) }
                            )
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                Column(modifier = Modifier.padding(16.dp)) {
                    Text("DEFAULT PLAYER VIEW", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, color = accent, letterSpacing = 1.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DefaultPlayerView.entries
                            .filter { it != DefaultPlayerView.SONIC_PRISM }
                            .forEach { view ->
                            FilterChip(
                                selected = settings.defaultPlayerView == view,
                                onClick = { viewModel.setDefaultPlayerView(view) },
                                label = { Text(view.name.replace("_", " ")) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.2f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }
                }
            }

            // --- COVER SCREEN & OUTER DISPLAY ---
            MatrixSection(title = "Cover Screen & Foldables", icon = Icons.Rounded.ScreenRotation, accent = accent) {
                ListItem(
                    headlineContent = { Text("COVER SCREEN PREVIEW", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Force compact cover screen UI on standard displays") },
                    leadingContent = { Icon(Icons.Rounded.PhoneAndroid, null, tint = accent) },
                    trailingContent = {
                        Switch(
                            checked = settings.coverScreenPreviewMode,
                            onCheckedChange = viewModel::setCoverScreenPreviewMode
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                ListItem(
                    headlineContent = { Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.settings_album_cover_flow_title).uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]), fontWeight = FontWeight.Bold) },
                    supportingContent = { Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.settings_album_cover_flow_desc)) },
                    leadingContent = { Icon(Icons.Rounded.ViewCarousel, null, tint = accent) },
                    trailingContent = {
                        Switch(
                            checked = settings.coverScreenAlbumCarousel,
                            onCheckedChange = viewModel::setCoverScreenAlbumCarousel,
                            modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_ALBUM_CAROUSEL)
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }

            // --- VISUALIZER & WAVEFORM SECTION ---
            MatrixSection(title = "Visualizer & Waveform", icon = Icons.Rounded.GraphicEq, accent = accent) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("PALETTE COLOR MODE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, color = accent, letterSpacing = 1.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.tigerplayer.data.local.VisualizerPaletteMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.visualizerPaletteMode == mode,
                                onClick = { viewModel.setVisualizerPaletteMode(mode) },
                                label = { Text(if (mode == com.tigerplayer.data.local.VisualizerPaletteMode.ALBUM_ART) "ALBUM ART" else "DEFAULT NEON") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.2f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                Column(modifier = Modifier.padding(16.dp)) {
                    var visualizerSlider by remember(settings.visualizerSensitivity) { mutableFloatStateOf(settings.visualizerSensitivity) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("FLUID SENSITIVITY", fontWeight = FontWeight.Bold)
                        Text(String.format(java.util.Locale.US, "%.1fx", visualizerSlider), color = accent, fontWeight = FontWeight.Black)
                    }
                    Slider(
                        value = visualizerSlider,
                        onValueChange = { visualizerSlider = it },
                        onValueChangeFinished = { viewModel.setVisualizerSensitivity(visualizerSlider) },
                        valueRange = 0.5f..2.0f,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                Column(modifier = Modifier.padding(16.dp)) {
                    var waveformSlider by remember(settings.waveformSensitivity) { mutableFloatStateOf(settings.waveformSensitivity) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("WAVEFORM SENSITIVITY", fontWeight = FontWeight.Bold)
                        Text(String.format(java.util.Locale.US, "%.1fx", waveformSlider), color = accent, fontWeight = FontWeight.Black)
                    }
                    Slider(
                        value = waveformSlider,
                        onValueChange = { waveformSlider = it },
                        onValueChangeFinished = { viewModel.setWaveformSensitivity(waveformSlider) },
                        valueRange = 0.5f..2.0f,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            // --- AUDIO ENGINE SECTION ---
            MatrixSection(title = "Neural DSP", icon = Icons.Rounded.GraphicEq, accent = accent) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Timer, null, tint = accent, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("CROSSFADE", fontWeight = FontWeight.Bold)
                        }
                        Text("${crossfadeSlider.roundToInt()}s", color = accent, fontWeight = FontWeight.Black)
                    }
                    Slider(
                        value = crossfadeSlider,
                        onValueChange = { crossfadeSlider = it },
                        onValueChangeFinished = { viewModel.setCrossfadeDuration(crossfadeSlider.roundToInt()) },
                        valueRange = 0f..12f,
                        steps = 11,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                ListItem(
                    headlineContent = { Text("GAPLESS FLOW", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Zero-latency track transitions") },
                    leadingContent = { Icon(Icons.Rounded.Memory, null, tint = accent) },
                    trailingContent = {
                        Switch(checked = settings.gaplessPlayback, onCheckedChange = viewModel::setGaplessPlayback)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                // ReplayGain Controls (mode, preamp trim, clipping guard)
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("REPLAYGAIN", fontWeight = FontWeight.Bold)
                    Text(
                        text = "Normalize loudness across tracks & albums",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReplayGainMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.replayGainMode == mode,
                                onClick = { viewModel.setReplayGainMode(mode) },
                                label = { Text(mode.name, fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.2f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Preamp Trim", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = String.format(java.util.Locale.US, "%+.1f dB", replayGainPreampSlider),
                            color = accent,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Slider(
                        value = replayGainPreampSlider,
                        onValueChange = { replayGainPreampSlider = it },
                        onValueChangeFinished = { viewModel.setReplayGainPreampDb(replayGainPreampSlider) },
                        valueRange = -15f..15f,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                ListItem(
                    headlineContent = { Text("PREVENT CLIPPING", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Cap ReplayGain boost using peak metadata") },
                    leadingContent = { Icon(Icons.Rounded.GraphicEq, null, tint = accent) },
                    trailingContent = {
                        Switch(
                            checked = settings.replayGainPreventClipping,
                            onCheckedChange = viewModel::setReplayGainPreventClipping
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                ListItem(
                    headlineContent = { Text("QUEUE ALBUM FROM TRACK", fontWeight = FontWeight.Bold) },
                    supportingContent = {
                        Text("On: queues from selected track to end of album. Off: replaces only the playing track in the current queue.")
                    },
                    leadingContent = { Icon(Icons.Rounded.Memory, null, tint = accent) },
                    trailingContent = {
                        Switch(
                            checked = settings.queueAlbumFromSelectedTrack,
                            onCheckedChange = viewModel::setQueueAlbumFromSelectedTrack
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                ListItem(
                    headlineContent = { Text("AUTOPLAY RADIO", fontWeight = FontWeight.Bold) },
                    supportingContent = {
                        Text("Automatically queue recommended tracks when your queue runs out")
                    },
                    leadingContent = { Icon(Icons.Rounded.Memory, null, tint = accent) },
                    trailingContent = {
                        Switch(
                            checked = settings.infinitePlayEnabled,
                            onCheckedChange = viewModel::setInfinitePlayEnabled
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                if (onOpenEqualizer != null) {
                    ListItem(
                        headlineContent = { Text("STUDIO EQUALIZER & AUTOEQ", fontWeight = FontWeight.Bold) },
                        supportingContent = { Text("10-band parametric curves, headphone targets, and preamp headroom") },
                        leadingContent = { Icon(Icons.Rounded.Tune, null, tint = accent) },
                        trailingContent = {
                            Text("OPEN →", color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        },
                        modifier = Modifier.clickable { onOpenEqualizer() },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                HorizontalDivider(
                    Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                )

                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Headphones, null, tint = accent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("BINAURAL CROSSFEED", fontWeight = FontWeight.Bold)
                            Text(
                                text = "Bauer/Linkwitz headphone stage (auto-bypassed on built-in speakers)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CrossfeedPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.crossfeedPreset == preset,
                                onClick = { viewModel.setCrossfeedPreset(preset) },
                                label = {
                                    val label = when (preset) {
                                        CrossfeedPreset.OFF -> "OFF"
                                        CrossfeedPreset.SUBTLE -> "SUBTLE"
                                        CrossfeedPreset.CLASSIC_STUDIO -> "CLASSIC STUDIO"
                                    }
                                    Text(label)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.2f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }
                }

                HorizontalDivider(
                    Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                )

                ListItem(
                    headlineContent = { Text("SYSTEM DECODER / DSP", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Route audio through Android offload path (saves battery)") },
                    leadingContent = { Icon(Icons.Rounded.BluetoothAudio, null, tint = accent) },
                    trailingContent = {
                        Switch(
                            checked = settings.routeToSystemDecoderDsp,
                            onCheckedChange = viewModel::setRouteToSystemDecoderDsp
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                ListItem(
                    headlineContent = { Text("HAPTIC RESONANCE", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Kick-drum mechanical feedback (uses app DSP route)") },
                    leadingContent = { Icon(Icons.Rounded.Vibration, null, tint = accent) },
                    trailingContent = {
                        Switch(checked = settings.audioReactiveHaptics, onCheckedChange = viewModel::setAudioReactiveHaptics)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                AnimatedVisibility(
                    visible = settings.audioReactiveHaptics,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            text = "HAPTIC INTENSITY",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = accent,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AudioReactiveHapticsProfile.entries.forEach { profile ->
                                FilterChip(
                                    selected = settings.audioReactiveHapticsProfile == profile,
                                    onClick = { viewModel.setAudioReactiveHapticsProfile(profile) },
                                    label = {
                                        val label = when (profile) {
                                            AudioReactiveHapticsProfile.SUBTLE -> "SUBTLE"
                                            AudioReactiveHapticsProfile.BALANCED -> "BALANCED"
                                            AudioReactiveHapticsProfile.AGGRESSIVE -> "AGGRESSIVE"
                                        }
                                        Text(label)
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent.copy(alpha = 0.2f),
                                        selectedLabelColor = accent
                                    )
                                )
                            }
                        }
                    }
                }

                if (BuildConfig.DEBUG) {
                    HorizontalDivider(
                        Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                    )
                    HapticsDebugPanel(
                        debugState = hapticsDebug,
                        accent = accent
                    )
                }
            }

            // --- LIBRARY UTILITIES ---
            MatrixSection(title = "Archive Protocol", icon = Icons.Rounded.Refresh, accent = accent) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent.copy(alpha = 0.08f))
                        .border(1.dp, accent.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                        .bounceClick { viewModel.triggerLibraryRescan() }
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(accent.copy(alpha = 0.15f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Refresh, null, tint = accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column {
                            Text("SCAN ARCHIVES", fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
                            AnimatedVisibility(
                                visible = rescan.isRunning,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Text(
                                    text = "PROCESSING ${rescan.current} / ${rescan.total}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent.copy(alpha = 0.8f),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.Bolt, null, tint = accent.copy(alpha = 0.5f))
                    }
                }

                ListItem(
                    headlineContent = { Text("BLUETOOTH RESUME", fontWeight = FontWeight.Bold) },
                    leadingContent = { Icon(Icons.Rounded.BluetoothAudio, null, tint = accent) },
                    trailingContent = {
                        Switch(checked = settings.resumeOnBluetoothConnect, onCheckedChange = viewModel::setResumeOnBluetoothConnect)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                ListItem(
                    headlineContent = { Text("WIRED RESUME", fontWeight = FontWeight.Bold) },
                    leadingContent = { Icon(Icons.Rounded.Headset, null, tint = accent) },
                    trailingContent = {
                        Switch(checked = settings.resumeOnWiredHeadsetConnect, onCheckedChange = viewModel::setResumeOnWiredHeadsetConnect)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                ListItem(
                    headlineContent = { Text("DISABLE PiP", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Stop mini-player mode when app goes to background") },
                    leadingContent = { Icon(Icons.Rounded.Headset, null, tint = accent) },
                    trailingContent = {
                        Switch(checked = settings.disablePip, onCheckedChange = viewModel::setDisablePip)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                ListItem(
                    headlineContent = { Text("ONLINE ARTWORK LOOKUP", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Fetch high-resolution artwork online") },
                    leadingContent = { Icon(Icons.Rounded.CloudSync, null, tint = accent) },
                    trailingContent = {
                        Switch(
                            checked = settings.fetchOnlineArtwork,
                            onCheckedChange = viewModel::setFetchOnlineArtwork
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                ListItem(
                    headlineContent = { Text("AUTO-DOWNLOAD LYRICS", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("Silently fetch missing synchronized lyrics in background") },
                    leadingContent = { Icon(Icons.Rounded.CloudSync, null, tint = accent) },
                    trailingContent = {
                        Switch(
                            checked = settings.autoDownloadLyrics,
                            onCheckedChange = viewModel::setAutoDownloadLyrics
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

                Column(modifier = Modifier.padding(16.dp)) {
                    Text("SKIP SHORT AUDIO", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, color = accent, letterSpacing = 1.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SkipShortAudio.entries.forEach { option ->
                            FilterChip(
                                selected = settings.skipShortAudio == option,
                                onClick = { viewModel.setSkipShortAudio(option) },
                                label = {
                                    val label = when (option) {
                                        SkipShortAudio.OFF -> "OFF"
                                        SkipShortAudio.BELOW_30_SECONDS -> "< 30s"
                                        SkipShortAudio.BELOW_60_SECONDS -> "< 60s"
                                    }
                                    Text(label)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.2f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }
                }
            }

            // --- MUSIC FOLDERS SECTION (issue #50) ---
            MusicFoldersSection(viewModel = viewModel, accent = accent)

            // --- CONNECTED ACCOUNTS (Spotify / Navidrome sign-out) ---
            ConnectedAccountsSection(viewModel = viewModel, accent = accent)

            // --- BACKUP & RESTORE ---
            BackupRestoreSection(viewModel = viewModel, accent = accent)

            // --- STORAGE & CACHE MATRIX (issue #391) ---
            ApiHealthSection(viewModel = viewModel, accent = accent)

            StorageSection(viewModel = viewModel, accent = accent)

            Spacer(modifier = Modifier.height(24.dp))

            TextButton(
                onClick = { showResetConfirmDialog = true },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("RESTORE PROTOCOL DEFAULTS", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
            }

            Spacer(modifier = Modifier.height(40.dp))
        }
    }
}

@Composable
private fun MusicFoldersSection(viewModel: SettingsViewModel, accent: Color) {
    val musicFolders by viewModel.musicFolders.collectAsStateWithLifecycle()

    val addFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addMusicFolder(uri, isExcluded = false)
    }
    val excludeFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addMusicFolder(uri, isExcluded = true)
    }

    MatrixSection(title = "Music Folders", icon = Icons.Rounded.Folder, accent = accent) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "Include folders MediaStore may have missed, or exclude ones you don't want scanned.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { addFolderLauncher.launch(null) }) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ADD FOLDER", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { excludeFolderLauncher.launch(null) }) {
                    Icon(Icons.Rounded.Block, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("EXCLUDE FOLDER", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (musicFolders.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            musicFolders.forEach { folder ->
                ListItem(
                    headlineContent = { Text(folder.displayName, fontWeight = FontWeight.Bold) },
                    supportingContent = {
                        Text(
                            if (folder.isExcluded) "EXCLUDED" else "INCLUDED",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (folder.isExcluded) MaterialTheme.colorScheme.error else accent
                        )
                    },
                    leadingContent = {
                        Icon(
                            Icons.Rounded.Folder,
                            null,
                            tint = if (folder.isExcluded) MaterialTheme.colorScheme.error else accent
                        )
                    },
                    trailingContent = {
                        IconButton(onClick = { viewModel.removeMusicFolder(folder.uriString) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove folder")
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun ConnectedAccountsSection(viewModel: SettingsViewModel, accent: Color) {
    val accounts by viewModel.connectedAccountsState.collectAsStateWithLifecycle()
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val lastfmAuthError by viewModel.lastfmAuthError.collectAsStateWithLifecycle()
    var pendingLogout by remember { mutableStateOf<String?>(null) }

    MatrixSection(title = "Connected Accounts", icon = Icons.Rounded.AccountCircle, accent = accent) {
        ListItem(
            headlineContent = { Text("SPOTIFY", fontWeight = FontWeight.Bold) },
            supportingContent = { Text(if (accounts.isSpotifyConnected) "Connected" else "Not connected") },
            leadingContent = { Icon(Icons.Rounded.CloudSync, null, tint = if (accounts.isSpotifyConnected) SpotifyGreen else accent.copy(alpha = 0.4f)) },
            trailingContent = {
                val itemContext = LocalContext.current
                if (accounts.isSpotifyConnected) {
                    TextButton(onClick = { pendingLogout = "Spotify" }) {
                        Text("LOG OUT")
                    }
                } else {
                    Button(
                        onClick = { viewModel.loginSpotify(itemContext) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpotifyGreen,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("CONNECT", fontWeight = FontWeight.Black, fontSize = 12.sp)
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

        ListItem(
            headlineContent = { Text("NAVIDROME", fontWeight = FontWeight.Bold) },
            supportingContent = {
                Text(accounts.navidromeServerUrl?.takeIf { it.isNotBlank() } ?: "Not connected")
            },
            leadingContent = { Icon(Icons.Rounded.Dns, null, tint = if (accounts.isNavidromeConnected) accent else accent.copy(alpha = 0.4f)) },
            trailingContent = {
                if (accounts.isNavidromeConnected) {
                    TextButton(onClick = { pendingLogout = "Navidrome" }) {
                        Text("LOG OUT")
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

        ListItem(
            headlineContent = { Text("LAST.FM", fontWeight = FontWeight.Bold) },
            supportingContent = {
                val status = when {
                    accounts.isLastfmConnected -> {
                        val user = accounts.lastfmUsername?.takeIf { it.isNotBlank() } ?: "Connected"
                        if (accounts.pendingScrobbleCount > 0) {
                            "$user • ${accounts.pendingScrobbleCount} queued"
                        } else {
                            "Connected as $user"
                        }
                    }
                    !accounts.isLastfmConfigured -> "API keys not configured in build"
                    else -> "Not connected"
                }
                Text(status)
            },
            leadingContent = {
                Icon(
                    Icons.Rounded.CloudSync,
                    null,
                    tint = if (accounts.isLastfmConnected) accent else accent.copy(alpha = 0.4f)
                )
            },
            trailingContent = {
                val itemContext = LocalContext.current
                if (accounts.isLastfmConnected) {
                    TextButton(onClick = { pendingLogout = "Last.fm" }) {
                        Text("LOG OUT")
                    }
                } else {
                    Button(
                        onClick = { viewModel.connectLastfm(itemContext) },
                        enabled = accounts.isLastfmConfigured,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("CONNECT", fontWeight = FontWeight.Black, fontSize = 12.sp)
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        if (!lastfmAuthError.isNullOrBlank()) {
            androidx.compose.material3.Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = lastfmAuthError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = viewModel::dismissLastfmAuthError) {
                        Text("DISMISS", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (accounts.isLastfmConnected) {
            if (accounts.pendingScrobbleCount > 0) {
                ListItem(
                    headlineContent = { Text("PENDING SCROBBLES", fontWeight = FontWeight.Bold) },
                    supportingContent = { Text("${accounts.pendingScrobbleCount} queued for upload") },
                    trailingContent = {
                        OutlinedButton(onClick = viewModel::flushPendingScrobbles) {
                            Text("FLUSH", fontWeight = FontWeight.Bold)
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            ScrobbleSwitchItem(
                title = "SCROBBLE PLAYS",
                subtitle = "Scrobble tracks after 50% or 4 minutes",
                checked = settings.lastfmScrobbleEnabled,
                accent = accent,
                onCheckedChange = viewModel::setLastfmScrobbleEnabled
            )
            ScrobbleSwitchItem(
                title = "UPDATE NOW PLAYING",
                subtitle = "Show currently playing track on Last.fm",
                checked = settings.lastfmNowPlayingEnabled,
                accent = accent,
                onCheckedChange = viewModel::setLastfmNowPlayingEnabled
            )
            ScrobbleSwitchItem(
                title = "SCROBBLE REMOTE TRACKS",
                subtitle = "Include Navidrome & Spotify plays (off = local only)",
                checked = settings.lastfmScrobbleRemote,
                accent = accent,
                onCheckedChange = viewModel::setLastfmScrobbleRemote
            )
        }
    }

    val serviceToLogOut = pendingLogout
    if (serviceToLogOut != null) {
        AlertDialog(
            onDismissRequest = { pendingLogout = null },
            title = { Text("Log out of $serviceToLogOut?") },
            text = { Text("You'll need to sign back in to use $serviceToLogOut again.") },
            confirmButton = {
                TextButton(onClick = {
                    when (serviceToLogOut) {
                        "Spotify" -> viewModel.logoutSpotify()
                        "Navidrome" -> viewModel.logoutNavidrome()
                        "Last.fm" -> viewModel.logoutLastfm()
                    }
                    pendingLogout = null
                }) {
                    Text("LOG OUT")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingLogout = null }) {
                    Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ScrobbleSwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(title, fontWeight = FontWeight.Bold) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(Icons.Rounded.CloudSync, null, tint = if (checked) accent else accent.copy(alpha = 0.4f)) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun BackupRestoreSection(viewModel: SettingsViewModel, accent: Color) {
    // Merge by default: a restore should never silently wipe what's already on the device.
    var restoreStrategy by remember { mutableStateOf(RestoreStrategy.MERGE) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportBackup(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importBackup(uri, restoreStrategy) }

    MatrixSection(title = "Backup & Restore", icon = Icons.Rounded.SaveAlt, accent = accent) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "Saves playlists, listening history, and app settings to a JSON file you choose. " +
                    "Navidrome/Spotify sign-in is never included — you'll sign back in after a restore.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f)
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = { exportLauncher.launch("tigerplayer-backup.json") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.SaveAlt, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("EXPORT BACKUP", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }

        HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

        Column(modifier = Modifier.padding(16.dp)) {
            Text("ON RESTORE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, color = accent, letterSpacing = 1.sp)
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = restoreStrategy == RestoreStrategy.MERGE,
                    onClick = { restoreStrategy = RestoreStrategy.MERGE },
                    label = { Text("ADD TO EXISTING") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.2f),
                        selectedLabelColor = accent
                    )
                )
                FilterChip(
                    selected = restoreStrategy == RestoreStrategy.REPLACE,
                    onClick = { restoreStrategy = RestoreStrategy.REPLACE },
                    label = { Text("REPLACE ALL") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent.copy(alpha = 0.2f),
                        selectedLabelColor = accent
                    )
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Upload, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("RESTORE BACKUP", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HapticsDebugPanel(
    debugState: HapticsDebugState,
    accent: Color
) {
    val eventLabel = when (debugState.event) {
        HapticsDebugEvent.IDLE -> "IDLE"
        HapticsDebugEvent.STATUS -> "STATUS"
        HapticsDebugEvent.SKIP -> "SKIP"
        HapticsDebugEvent.FIRE -> "FIRE"
    }

    val reason = debugState.reason.ifBlank { "none" }

    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = "HAPTICS DEBUG",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Black,
            color = accent,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "event=$eventLabel reason=$reason",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "enabled=${debugState.enabled} playing=${debugState.isPlaying} profile=${debugState.profile.name}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        )
        Text(
            text = "routeToSystem=${debugState.routeToSystemDecoderDsp} bitPerfect=${debugState.isBitPerfectMode} cooldownLeft=${debugState.cooldownRemainingMs}ms",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        )
        Text(
            text = "raw=${"%.3f".format(java.util.Locale.US, debugState.rawScore)} smooth=${"%.3f".format(java.util.Locale.US, debugState.smoothedScore)} min=${"%.3f".format(java.util.Locale.US, debugState.minScore)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        )
        Text(
            text = "bass=${"%.3f".format(java.util.Locale.US, debugState.bass)} energy=${"%.3f".format(java.util.Locale.US, debugState.energy)} flux=${"%.3f".format(java.util.Locale.US, debugState.flux)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        )
        Text(
            text = "pulses=${debugState.pulseCount} amp=${debugState.amplitude} dur=${debugState.durationMs}ms",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        )
    }
}

@Composable
private fun ApiHealthSection(viewModel: SettingsViewModel, accent: Color) {
    val apiStatuses by viewModel.apiStatuses.collectAsStateWithLifecycle()
    val isChecking by viewModel.isCheckingApis.collectAsStateWithLifecycle()

    MatrixSection(title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.api_health_section_title), icon = Icons.Rounded.CloudSync, accent = accent) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.api_health_header),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.api_health_summary, apiStatuses.count { it.isConfigured }, apiStatuses.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.refreshApiHealth() },
                    enabled = !isChecking,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .testTag(CoverScreenTestTags.SETTINGS_API_HEALTH_CHECK)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = androidx.compose.ui.res.stringResource(if (isChecking) com.tigerplayer.R.string.api_health_checking else com.tigerplayer.R.string.api_health_check),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            apiStatuses.forEach { api ->
                val badgeColor = when (api.healthState) {
                    com.tigerplayer.data.model.ApiHealthState.HEALTHY -> TigerToxicLime
                    com.tigerplayer.data.model.ApiHealthState.DEGRADED -> TigerNeonOrange
                    com.tigerplayer.data.model.ApiHealthState.UNCONFIGURED -> TigerNeonRed
                    com.tigerplayer.data.model.ApiHealthState.UNREACHABLE -> TigerNeonRed
                    com.tigerplayer.data.model.ApiHealthState.CHECKING -> TigerCyberCyan
                    com.tigerplayer.data.model.ApiHealthState.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${api.name}  •  ${api.category}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${api.endpointHost}  •  ${api.detail}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeColor.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = androidx.compose.ui.res.stringResource(api.healthState.labelRes).uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.Black,
                            fontSize = 10.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                )
            }
        }
    }
}

@Composable
private fun StorageSection(viewModel: SettingsViewModel, accent: Color) {
    val breakdown by viewModel.storageBreakdown.collectAsStateWithLifecycle()
    var showPurgeAllDialog by remember { mutableStateOf(false) }

    MatrixSection(title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_section_title), icon = Icons.Rounded.Storage, accent = accent) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header: Total Space & Refresh
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_total_header),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = breakdown.formattedTotalAppSize,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_temp_cache, breakdown.formattedTotalCacheSize),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = { viewModel.refreshStorageBreakdown() },
                    modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_STORAGE_REFRESH)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_refresh_cd),
                        tint = accent
                    )
                }
            }

            // Visual Segmented Bar
            StorageBreakdownBar(breakdown = breakdown)

            // Category Breakdown Items
            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_artwork),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_cached_files, breakdown.artwork.formattedSize, breakdown.artwork.itemCount ?: 0),
                color = TigerCyberCyan,
                onClear = if (breakdown.artwork.sizeBytes > 0) {
                    { viewModel.clearArtworkCache() }
                } else null
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_other_cache),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, breakdown.otherCache.formattedSize, breakdown.otherCache.itemCount ?: 0),
                color = TigerCyberCyan.copy(alpha = 0.72f),
                onClear = if (breakdown.otherCache.sizeBytes > 0) {
                    { viewModel.clearOtherCache() }
                } else null
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_external_cache),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, breakdown.externalCache.formattedSize, breakdown.externalCache.itemCount ?: 0),
                color = TigerCyberCyan.copy(alpha = 0.52f),
                onClear = if (breakdown.externalCache.sizeBytes > 0) {
                    { viewModel.clearExternalCache() }
                } else null
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_lyrics),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_db_rows, breakdown.lyrics.formattedSize, breakdown.lyrics.itemCount ?: 0),
                color = TigerNeonOrange,
                onClear = if ((breakdown.lyrics.itemCount ?: 0) > 0) {
                    { viewModel.clearLyricsCache() }
                } else null
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_artists),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_db_rows, breakdown.artists.formattedSize, breakdown.artists.itemCount ?: 0),
                color = TigerSpectralViolet,
                onClear = if ((breakdown.artists.itemCount ?: 0) > 0) {
                    { viewModel.clearArtistCache() }
                } else null
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_waveforms),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_db_rows, breakdown.waveforms.formattedSize, breakdown.waveforms.itemCount ?: 0),
                color = TigerToxicLime,
                onClear = if ((breakdown.waveforms.itemCount ?: 0) > 0) {
                    { viewModel.clearWaveformCache() }
                } else null
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_database_main),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_playlists_full, breakdown.databaseMain.formattedSize),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                onClear = null,
                isProtected = true
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_database_journal),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_wal, breakdown.databaseJournal.formattedSize),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                onClear = null,
                isProtected = true
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_app_files),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, breakdown.appFiles.formattedSize, breakdown.appFiles.itemCount ?: 0),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                onClear = null,
                isProtected = true
            )

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))

            StorageCategoryRow(
                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_shared_prefs),
                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, breakdown.sharedPrefs.formattedSize, breakdown.sharedPrefs.itemCount ?: 0),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                onClear = null,
                isProtected = true
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Master Purge Button
            val purgeButtonLabel = if (breakdown.estimatedPurgeableDbBytes > 0L) {
                androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_all_with_est, breakdown.formattedPurgeableDiskSize, breakdown.formattedEstimatedDbSize)
            } else {
                androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_all_disk, breakdown.formattedPurgeableDiskSize)
            }
            OutlinedButton(
                onClick = { showPurgeAllDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(CoverScreenTestTags.SETTINGS_STORAGE_PURGE_ALL),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = TigerNeonRed
                ),
                shape = RoundedCornerShape(12.dp),
                enabled = breakdown.hasPurgeableItems
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = purgeButtonLabel,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }

    if (showPurgeAllDialog) {
        AlertDialog(
            onDismissRequest = { showPurgeAllDialog = false },
            title = {
                Text(
                    text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_dialog_title),
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            },
            text = {
                Text(
                    text = if (breakdown.estimatedPurgeableDbBytes > 0L) {
                        androidx.compose.ui.res.stringResource(
                            com.tigerplayer.R.string.storage_purge_dialog_body_with_est,
                            breakdown.formattedPurgeableDiskSize,
                            breakdown.formattedEstimatedDbSize
                        )
                    } else {
                        androidx.compose.ui.res.stringResource(
                            com.tigerplayer.R.string.storage_purge_dialog_body,
                            breakdown.formattedPurgeableDiskSize
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPurgeAllDialog = false
                        viewModel.clearAllTemporaryCaches()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TigerNeonRed)
                ) {
                    Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_dialog_confirm), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeAllDialog = false }) {
                    Text(androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_dialog_cancel))
                }
            }
        )
    }
}

@Composable
internal fun StorageBreakdownBar(
    breakdown: StorageBreakdown,
    modifier: Modifier = Modifier
) {
    // Plot only mutually exclusive physical disk categories so segment weights never exceed 1.0f.
    val total = breakdown.totalMeasuredDiskBytes.coerceAtLeast(1L).toFloat()
    val artworkWeight = (breakdown.artwork.sizeBytes / total).coerceIn(0f, 1f)
    val otherCacheWeight = (breakdown.otherCache.sizeBytes / total).coerceIn(0f, 1f)
    val externalCacheWeight = (breakdown.externalCache.sizeBytes / total).coerceIn(0f, 1f)
    val dbMainWeight = (breakdown.databaseMain.sizeBytes / total).coerceIn(0f, 1f)
    val dbJournalWeight = (breakdown.databaseJournal.sizeBytes / total).coerceIn(0f, 1f)
    val filesAndPrefsWeight = ((breakdown.appFiles.sizeBytes + breakdown.sharedPrefs.sizeBytes) / total).coerceIn(0f, 1f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            if (artworkWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(artworkWeight)
                        .background(TigerCyberCyan)
                )
            }
            if (otherCacheWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(otherCacheWeight)
                        .background(TigerCyberCyan.copy(alpha = 0.72f))
                )
            }
            if (externalCacheWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(externalCacheWeight)
                        .background(TigerCyberCyan.copy(alpha = 0.52f))
                )
            }
            if (dbMainWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(dbMainWeight)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                )
            }
            if (dbJournalWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(dbJournalWeight)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f))
                )
            }
            if (filesAndPrefsWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(filesAndPrefsWeight)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f))
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Legend (colors match physical disk category row dots; Orange/Violet/Lime remain exclusive to ~est. DB rows)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StorageLegendItem(color = TigerCyberCyan, label = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_legend_artwork))
            StorageLegendItem(color = TigerCyberCyan.copy(alpha = 0.72f), label = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_legend_temp_cache))
            StorageLegendItem(color = TigerCyberCyan.copy(alpha = 0.52f), label = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_legend_external))
            StorageLegendItem(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), label = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_legend_database))
            StorageLegendItem(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f), label = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_legend_journal))
            StorageLegendItem(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f), label = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_legend_files_prefs))
        }
    }
}

@Composable
private fun StorageLegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StorageCategoryRow(
    title: String,
    subtitle: String,
    color: Color,
    onClear: (() -> Unit)?,
    isProtected: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (onClear != null) {
            TextButton(
                onClick = onClear
            ) {
                Text(
                    text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_clear),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else if (isProtected) {
            Text(
                text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_protected),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        } else {
            Text(
                text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_empty),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun MatrixSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    PremiumGlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        borderWidth = 1.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(accent.copy(alpha = 0.05f))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title.uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.2.sp
                )
            }
            content()
        }
    }
}

@Composable
private fun accentColor(accentStyle: TigerAccentStyle): Color {
    return when (accentStyle) {
        TigerAccentStyle.NEON_RED -> TigerNeonRed
        TigerAccentStyle.NEON_ORANGE -> TigerNeonOrange
        TigerAccentStyle.CYBER_CYAN -> TigerCyberCyan
        TigerAccentStyle.TOXIC_LIME -> TigerToxicLime
        TigerAccentStyle.SPECTRAL_VIOLET -> TigerSpectralViolet
    }
}
