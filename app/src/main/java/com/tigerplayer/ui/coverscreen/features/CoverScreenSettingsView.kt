package com.tigerplayer.ui.coverscreen

import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BluetoothAudio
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
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tigerplayer.BuildConfig
import com.tigerplayer.data.backup.RestoreStrategy
import com.tigerplayer.data.local.AudioReactiveHapticsProfile
import com.tigerplayer.data.local.CrossfeedPreset
import com.tigerplayer.data.local.DefaultPlayerView
import com.tigerplayer.data.local.ReplayGainMode
import com.tigerplayer.data.local.SkipShortAudio
import com.tigerplayer.data.local.ThemeMode
import com.tigerplayer.data.local.TigerAccentStyle
import com.tigerplayer.engine.CleartextNotAcknowledgedException
import kotlinx.coroutines.launch
import com.tigerplayer.service.HapticsDebugEvent
import com.tigerplayer.service.HapticsDebugState
import com.tigerplayer.ui.settings.BackupUiEvent
import com.tigerplayer.ui.settings.SettingsViewModel
import com.tigerplayer.ui.settings.SpotifyAuthErrorDialog
import com.tigerplayer.ui.theme.SpotifyGreen
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.TigerNeonRed
import com.tigerplayer.ui.theme.TigerSpectralViolet
import com.tigerplayer.ui.theme.TigerToxicLime
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect
import com.tigerplayer.ui.theme.rememberTigerAmbientGradient
import com.tigerplayer.ui.theme.tigerGlow
import kotlin.math.roundToInt

@Composable
fun CoverScreenSettingsView(
    viewModel: SettingsViewModel = hiltViewModel(),
    onOpenEqualizer: (() -> Unit)? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val context = LocalContext.current
    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
    val rescanState by viewModel.libraryRescanState.collectAsStateWithLifecycle()
    val connectedAccounts by viewModel.connectedAccountsState.collectAsStateWithLifecycle()
    val spotifyAuthError by viewModel.spotifyAuthError.collectAsStateWithLifecycle()
    val lastfmAuthError by viewModel.lastfmAuthError.collectAsStateWithLifecycle()
    val musicFolders by viewModel.musicFolders.collectAsStateWithLifecycle()
    val hapticsDebug by viewModel.hapticsDebugState.collectAsStateWithLifecycle()
    val backupEvent by viewModel.backupEvent.collectAsStateWithLifecycle()
    val storageBreakdown by viewModel.storageBreakdown.collectAsStateWithLifecycle()
    val storageEventMessage by viewModel.storageEventMessage.collectAsStateWithLifecycle()

    var pendingLogout by remember { mutableStateOf<String?>(null) }
    var showNavidromeLoginDialog by remember { mutableStateOf(false) }
    var restoreStrategy by remember { mutableStateOf(RestoreStrategy.MERGE) }
    var showPurgeAllDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        when {
            showNavidromeLoginDialog -> showNavidromeLoginDialog = false
            pendingLogout != null -> pendingLogout = null
            showPurgeAllDialog -> showPurgeAllDialog = false
            else -> onClose()
        }
    }

    val addFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.addMusicFolder(uri, isExcluded = false)
    }
    val excludeFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.addMusicFolder(uri, isExcluded = true)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri, restoreStrategy)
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

    if (showPurgeAllDialog) {
        AlertDialog(
            onDismissRequest = { showPurgeAllDialog = false },
            title = {
                Text(
                    text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            },
            text = {
                Text(
                    text = if (storageBreakdown.estimatedPurgeableDbBytes > 0L) {
                        androidx.compose.ui.res.stringResource(
                            com.tigerplayer.R.string.storage_purge_dialog_body_with_est,
                            storageBreakdown.formattedPurgeableDiskSize,
                            storageBreakdown.formattedEstimatedDbSize
                        )
                    } else {
                        androidx.compose.ui.res.stringResource(
                            com.tigerplayer.R.string.storage_purge_dialog_body,
                            storageBreakdown.formattedPurgeableDiskSize
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        showPurgeAllDialog = false
                        viewModel.clearAllTemporaryCaches()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TigerNeonRed)
                ) {
                    Text(
                        androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_dialog_confirm),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeAllDialog = false }) {
                    Text(
                        androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_dialog_cancel),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }

    if (spotifyAuthError != null) {
        SpotifyAuthErrorDialog(
            error = spotifyAuthError!!,
            onDismiss = viewModel::dismissSpotifyAuthError,
            onRetry = {
                viewModel.dismissSpotifyAuthError()
                viewModel.loginSpotify(context)
            },
            isCoverScreen = true
        )
    }

    if (showNavidromeLoginDialog) {
        CoverNavidromeLoginDialog(
            onConnect = { url, user, pass, allowCleartext ->
                viewModel.connectToNavidrome(url, user, pass, allowCleartext)
            },
            onDismiss = { showNavidromeLoginDialog = false },
            onConnected = {
                showNavidromeLoginDialog = false
                Toast.makeText(context, "Connected to Navidrome", Toast.LENGTH_SHORT).show()
            },
            accent = accentColor(settingsState.accentStyle)
        )
    }

    val serviceToLogOut = pendingLogout
    if (serviceToLogOut != null) {
        AlertDialog(
            onDismissRequest = { pendingLogout = null },
            modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_LOGOUT_CONFIRM_DIALOG),
            title = {
                Text(
                    text = "Log out of $serviceToLogOut?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "You'll need to sign back in to use $serviceToLogOut again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        when (serviceToLogOut) {
                            "Spotify" -> viewModel.logoutSpotify()
                            "Navidrome" -> viewModel.logoutNavidrome()
                            "Last.fm" -> viewModel.logoutLastfm()
                        }
                        pendingLogout = null
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag(CoverScreenTestTags.SETTINGS_LOGOUT_CONFIRM)
                ) {
                    Text("LOG OUT", color = Color.Red, fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.REJECT)
                        pendingLogout = null
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag(CoverScreenTestTags.SETTINGS_LOGOUT_CANCEL)
                ) {
                    Text("CANCEL", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val accent = accentColor(settingsState.accentStyle)
    var crossfadeSlider by remember(settingsState.crossfadeDurationSec) {
        mutableFloatStateOf(settingsState.crossfadeDurationSec.toFloat())
    }
    var replayGainPreampSlider by remember(settingsState.replayGainPreampDb) {
        mutableFloatStateOf(settingsState.replayGainPreampDb)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag(CoverScreenTestTags.SETTINGS_VIEW)
            .pointerInput(Unit) {
                var dragDistance = 0f
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, amount -> dragDistance += amount },
                    onDragEnd = {
                        if (dragDistance > 80.dp.toPx()) {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            onClose()
                        }
                        dragDistance = 0f
                    },
                    onDragCancel = { dragDistance = 0f }
                )
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. TOP BAR NAVIGATION
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassEffect(RectangleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.35f))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        onClose()
                    },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .minimumInteractiveComponentSize()
                        .semantics {
                            role = Role.Button
                            onClick(label = "Close settings") {
                                onClose()
                                true
                            }
                            contentDescription = "Close settings"
                        }
                        .testTag(CoverScreenTestTags.SETTINGS_BACK)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Close settings",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = "SETTINGS",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                )

                IconButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        viewModel.resetToDefaults()
                    },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .minimumInteractiveComponentSize()
                        .semantics {
                            role = Role.Button
                            onClick(label = "Reset defaults") {
                                viewModel.resetToDefaults()
                                true
                            }
                            contentDescription = "Reset defaults"
                        }
                        .testTag(CoverScreenTestTags.SETTINGS_RESET)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = "Reset defaults",
                        tint = accent
                    )
                }
            }

            // 2. SCROLLABLE SETTINGS SECTIONS
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(CoverScreenTestTags.SETTINGS_LIST),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // SECTION 1: CORE VISUALS
                item(key = "section_visuals") {
                    CoverSettingsCard(title = "Core Visuals", icon = Icons.Rounded.Palette, accent = accent) {
                        // Theme Mode
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "THEME MODE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ThemeMode.entries.forEach { mode ->
                                    val isSelected = settingsState.themeMode == mode
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            viewModel.setThemeMode(mode)
                                        },
                                        label = { Text(mode.name.replace("_", " ")) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = accent.copy(alpha = 0.22f),
                                            selectedLabelColor = accent
                                        )
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Pure AMOLED Black
                        CoverSettingsSwitchRow(
                            headline = "AMOLED Black",
                            supporting = "Force pure #000000 surfaces",
                            icon = Icons.Rounded.AutoAwesome,
                            checked = settingsState.pureAmoledBlack,
                            onCheckedChange = { viewModel.setPureAmoledBlack(it) },
                            accent = accent
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Neon Accent
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "NEON ACCENT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TigerAccentStyle.entries.forEach { style ->
                                    val isSelected = settingsState.accentStyle == style
                                    val swatch = accentColor(style)
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                            .border(
                                                width = if (isSelected) 2.5.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                                shape = CircleShape
                                            )
                                            .then(if (isSelected) Modifier.tigerGlow(swatch) else Modifier)
                                            .bounceClick {
                                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                                viewModel.setAccentStyle(style)
                                            }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Default Player View
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "DEFAULT PLAYER VIEW",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DefaultPlayerView.entries
                                    .filter { it != DefaultPlayerView.SONIC_PRISM }
                                    .forEach { playerView ->
                                        val isSelected = settingsState.defaultPlayerView == playerView
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                                viewModel.setDefaultPlayerView(playerView)
                                            },
                                            label = { Text(playerView.name.replace("_", " ")) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = accent.copy(alpha = 0.22f),
                                                selectedLabelColor = accent
                                            )
                                        )
                                    }
                            }
                        }
                    }
                }

                // SECTION 2: COVER SCREEN & FOLDABLES
                item(key = "section_coverscreen") {
                    CoverSettingsCard(title = "Cover Screen & Foldables", icon = Icons.Rounded.ScreenRotation, accent = accent) {
                        CoverSettingsSwitchRow(
                            headline = "Cover Screen Preview",
                            supporting = "Force compact cover screen UI on standard displays",
                            icon = Icons.Rounded.ScreenRotation,
                            checked = settingsState.coverScreenPreviewMode,
                            onCheckedChange = { viewModel.setCoverScreenPreviewMode(it) },
                            accent = accent
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                        CoverSettingsSwitchRow(
                            headline = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.settings_album_cover_flow_title),
                            supporting = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.settings_album_cover_flow_desc),
                            icon = Icons.Rounded.ViewCarousel,
                            checked = settingsState.coverScreenAlbumCarousel,
                            onCheckedChange = { viewModel.setCoverScreenAlbumCarousel(it) },
                            accent = accent,
                            modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_ALBUM_CAROUSEL)
                        )
                    }
                }

                // SECTION 2B: VISUALIZER & WAVEFORM (Parity with SettingScreen)
                item(key = "section_visualizer") {
                    CoverSettingsCard(title = "Visualizer & Waveform", icon = Icons.Rounded.GraphicEq, accent = accent) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "PALETTE COLOR MODE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                com.tigerplayer.data.local.VisualizerPaletteMode.entries.forEach { mode ->
                                    val isSelected = settingsState.visualizerPaletteMode == mode
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            viewModel.setVisualizerPaletteMode(mode)
                                        },
                                        label = {
                                            Text(
                                                if (mode == com.tigerplayer.data.local.VisualizerPaletteMode.ALBUM_ART)
                                                    "ALBUM ART"
                                                else
                                                    "DEFAULT NEON"
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = accent.copy(alpha = 0.22f),
                                            selectedLabelColor = accent
                                        )
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "FLUID SENSITIVITY",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1fx", settingsState.visualizerSensitivity),
                                    color = accent,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp
                                )
                            }
                            Slider(
                                value = settingsState.visualizerSensitivity,
                                onValueChange = { viewModel.setVisualizerSensitivity(it) },
                                valueRange = 0.5f..2.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                                ),
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "WAVEFORM SENSITIVITY",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1fx", settingsState.waveformSensitivity),
                                    color = accent,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp
                                )
                            }
                            Slider(
                                value = settingsState.waveformSensitivity,
                                onValueChange = { viewModel.setWaveformSensitivity(it) },
                                valueRange = 0.5f..2.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                                ),
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }

                // SECTION 3: NEURAL DSP & AUDIO ENGINE
                item(key = "section_audio") {
                    CoverSettingsCard(title = "Neural DSP & Playback", icon = Icons.Rounded.GraphicEq, accent = accent) {
                        // Crossfade Duration Slider
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Timer,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "CROSSFADE",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "${crossfadeSlider.roundToInt()}s",
                                    color = accent,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp
                                )
                            }
                            Slider(
                                value = crossfadeSlider,
                                onValueChange = { crossfadeSlider = it },
                                onValueChangeFinished = {
                                    viewModel.setCrossfadeDuration(crossfadeSlider.roundToInt())
                                },
                                valueRange = 0f..12f,
                                steps = 11,
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                                ),
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Gapless Playback
                        CoverSettingsSwitchRow(
                            headline = "Gapless Flow",
                            supporting = "Zero-latency track transitions",
                            icon = Icons.Rounded.Memory,
                            checked = settingsState.gaplessPlayback,
                            onCheckedChange = { viewModel.setGaplessPlayback(it) },
                            accent = accent
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Queue Album From Selected Track
                        CoverSettingsSwitchRow(
                            headline = "Queue Album From Track",
                            supporting = "On: queue to end of album · Off: replace current song only",
                            icon = Icons.Rounded.Memory,
                            checked = settingsState.queueAlbumFromSelectedTrack,
                            onCheckedChange = { viewModel.setQueueAlbumFromSelectedTrack(it) },
                            accent = accent
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Autoplay Radio
                        CoverSettingsSwitchRow(
                            headline = "Autoplay Radio",
                            supporting = "Queue recommended tracks when your queue finishes",
                            icon = Icons.Rounded.Memory,
                            checked = settingsState.infinitePlayEnabled,
                            onCheckedChange = { viewModel.setInfinitePlayEnabled(it) },
                            accent = accent
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // ReplayGain Controls (mode, preamp trim, clipping guard)
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "REPLAYGAIN",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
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
                                        selected = settingsState.replayGainMode == mode,
                                        onClick = { viewModel.setReplayGainMode(mode) },
                                        label = { Text(mode.name, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                        modifier = Modifier.testTag(CoverScreenTestTags.settingsReplayGainMode(mode.name)),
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
                                    .padding(top = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Preamp Trim",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = String.format(java.util.Locale.US, "%+.1f dB", replayGainPreampSlider),
                                    color = accent,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp
                                )
                            }
                            Slider(
                                value = replayGainPreampSlider,
                                onValueChange = { replayGainPreampSlider = it },
                                onValueChangeFinished = {
                                    viewModel.setReplayGainPreampDb(replayGainPreampSlider)
                                },
                                valueRange = -15f..15f,
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
                                ),
                                modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_REPLAYGAIN_PREAMP)
                            )
                        }

                        CoverSettingsSwitchRow(
                            headline = "Prevent Clipping",
                            supporting = "Cap ReplayGain boost using peak metadata",
                            icon = Icons.Rounded.GraphicEq,
                            checked = settingsState.replayGainPreventClipping,
                            onCheckedChange = viewModel::setReplayGainPreventClipping,
                            accent = accent,
                            modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_REPLAYGAIN_PREVENT_CLIPPING)
                        )

                        // Equalizer / AutoEQ Entry Point (parity with SettingScreen)
                        if (onOpenEqualizer != null) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag(CoverScreenTestTags.SETTINGS_EQUALIZER)
                                    .clickable {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        onOpenEqualizer()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Studio Equalizer & AutoEQ",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "10-band curves, targets, headroom",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = "OPEN →",
                                    color = accent,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Binaural Crossfeed (parity with SettingScreen)
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Headphones,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Binaural Crossfeed",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Headphone stage (auto-bypassed on speakers)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CrossfeedPreset.entries.forEach { preset ->
                                    val isSelected = settingsState.crossfeedPreset == preset
                                    val label = when (preset) {
                                        CrossfeedPreset.OFF -> "OFF"
                                        CrossfeedPreset.SUBTLE -> "SUBTLE"
                                        CrossfeedPreset.CLASSIC_STUDIO -> "CLASSIC STUDIO"
                                    }
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            viewModel.setCrossfeedPreset(preset)
                                        },
                                        label = { Text(label) },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag(CoverScreenTestTags.settingsCrossfeedPreset(preset.name)),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = accent.copy(alpha = 0.22f),
                                            selectedLabelColor = accent
                                        )
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // System Decoder / DSP
                        CoverSettingsSwitchRow(
                            headline = "System Decoder / DSP",
                            supporting = "Route audio through Android offload path (saves battery)",
                            icon = Icons.Rounded.BluetoothAudio,
                            checked = settingsState.routeToSystemDecoderDsp,
                            onCheckedChange = { viewModel.setRouteToSystemDecoderDsp(it) },
                            accent = accent
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Haptic Resonance
                        CoverSettingsSwitchRow(
                            headline = "Haptic Resonance",
                            supporting = "Kick-drum mechanical feedback (uses DSP)",
                            icon = Icons.Rounded.Vibration,
                            checked = settingsState.audioReactiveHaptics,
                            onCheckedChange = { viewModel.setAudioReactiveHaptics(it) },
                            accent = accent
                        )

                        // Haptic Intensity Profile (if enabled)
                        AnimatedVisibility(
                            visible = settingsState.audioReactiveHaptics,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                Text(
                                    text = "HAPTIC INTENSITY",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    color = accent,
                                    letterSpacing = 1.sp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AudioReactiveHapticsProfile.entries.forEach { profile ->
                                        val isSelected = settingsState.audioReactiveHapticsProfile == profile
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                                viewModel.setAudioReactiveHapticsProfile(profile)
                                            },
                                            label = { Text(profile.name) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = accent.copy(alpha = 0.22f),
                                                selectedLabelColor = accent
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        // Haptics Telemetry Debug Panel (when BuildConfig.DEBUG is active)
                        if (BuildConfig.DEBUG) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                            CoverHapticsDebugPanel(
                                debugState = hapticsDebug,
                                accent = accent,
                                modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_HAPTICS_DEBUG)
                            )
                        }
                    }
                }

                // SECTION 4: ARCHIVE PROTOCOL & HARDWARE
                item(key = "section_protocol") {
                    CoverSettingsCard(title = "Archive Protocol & Hardware", icon = Icons.Rounded.Refresh, accent = accent) {
                        // Scan Archives Action Card
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accent.copy(alpha = 0.10f))
                                .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                                .bounceClick {
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    viewModel.triggerLibraryRescan()
                                }
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(accent.copy(alpha = 0.20f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "SCAN ARCHIVES",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 13.sp,
                                        letterSpacing = 0.5.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    AnimatedVisibility(
                                        visible = rescanState.isRunning,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        Text(
                                            text = "PROCESSING ${rescanState.current} / ${rescanState.total}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Bluetooth Resume
                        CoverSettingsSwitchRow(
                            headline = "Bluetooth Resume",
                            supporting = "Auto-resume when Bluetooth connects",
                            icon = Icons.Rounded.BluetoothAudio,
                            checked = settingsState.resumeOnBluetoothConnect,
                            onCheckedChange = { viewModel.setResumeOnBluetoothConnect(it) },
                            accent = accent
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Wired Headset Resume
                        CoverSettingsSwitchRow(
                            headline = "Wired Resume",
                            supporting = "Auto-resume on headset connect",
                            icon = Icons.Rounded.Headset,
                            checked = settingsState.resumeOnWiredHeadsetConnect,
                            onCheckedChange = { viewModel.setResumeOnWiredHeadsetConnect(it) },
                            accent = accent
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Disable PiP
                        CoverSettingsSwitchRow(
                            headline = "Disable PiP",
                            supporting = "Stop mini-player when app backgrounds",
                            icon = Icons.Rounded.PictureInPicture,
                            checked = settingsState.disablePip,
                            onCheckedChange = { viewModel.setDisablePip(it) },
                            accent = accent
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Online Artwork Lookup
                        CoverSettingsSwitchRow(
                            headline = "Online Artwork Lookup",
                            supporting = "Fetch high-resolution artwork online",
                            icon = Icons.Rounded.CloudSync,
                            checked = settingsState.fetchOnlineArtwork,
                            onCheckedChange = { viewModel.setFetchOnlineArtwork(it) },
                            accent = accent,
                            modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_ONLINE_ARTWORK)
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Auto-Download Lyrics
                        CoverSettingsSwitchRow(
                            headline = "Auto-Download Lyrics",
                            supporting = "Silently fetch synchronized lyrics in background",
                            icon = Icons.Rounded.CloudSync,
                            checked = settingsState.autoDownloadLyrics,
                            onCheckedChange = { viewModel.setAutoDownloadLyrics(it) },
                            accent = accent,
                            modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_AUTO_LYRICS)
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Skip Short Audio
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "SKIP SHORT AUDIO",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SkipShortAudio.entries.forEach { option ->
                                    val isSelected = settingsState.skipShortAudio == option
                                    val label = when (option) {
                                        SkipShortAudio.OFF -> "OFF"
                                        SkipShortAudio.BELOW_30_SECONDS -> "< 30s"
                                        SkipShortAudio.BELOW_60_SECONDS -> "< 60s"
                                    }
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            viewModel.setSkipShortAudio(option)
                                        },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = accent.copy(alpha = 0.22f),
                                            selectedLabelColor = accent
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // SECTION 5: MUSIC FOLDERS
                item(key = "section_folders") {
                    CoverSettingsCard(title = "Music Folders", icon = Icons.Rounded.Folder, accent = accent) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "Include or exclude specific directories for scanning.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        addFolderLauncher.launch(null)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag(CoverScreenTestTags.SETTINGS_ADD_FOLDER),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("ADD", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        excludeFolderLauncher.launch(null)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag(CoverScreenTestTags.SETTINGS_EXCLUDE_FOLDER),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("EXCLUDE", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }

                        if (musicFolders.isNotEmpty()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                            musicFolders.forEach { folder ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = if (folder.isExcluded) MaterialTheme.colorScheme.error else accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = folder.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (folder.isExcluded) "EXCLUDED" else "INCLUDED",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Black,
                                                color = if (folder.isExcluded) MaterialTheme.colorScheme.error else accent,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            viewModel.removeMusicFolder(folder.uriString)
                                        },
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            .minimumInteractiveComponentSize()
                                            .testTag(CoverScreenTestTags.removeFolder(folder.uriString))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Remove folder",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // SECTION 6: CONNECTED ACCOUNTS
                item(key = "section_accounts") {
                    CoverSettingsCard(title = "Connected Accounts", icon = Icons.Rounded.CloudSync, accent = accent) {
                        // Spotify Account
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "SPOTIFY",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = SpotifyGreen
                                )
                                Text(
                                    text = if (connectedAccounts.isSpotifyConnected) "Account connected" else "Not authenticated",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (connectedAccounts.isSpotifyConnected) {
                                OutlinedButton(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        pendingLogout = "Spotify"
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag(CoverScreenTestTags.SETTINGS_SPOTIFY_DISCONNECT),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red.copy(alpha = 0.85f)),
                                    border = BorderStroke(1.dp, Color.Red.copy(alpha = 0.35f))
                                ) {
                                    Text("Disconnect", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        viewModel.loginSpotify(context)
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SpotifyGreen,
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Connect", fontSize = 11.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Navidrome Server
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "NAVIDROME",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                                Text(
                                    text = if (connectedAccounts.isNavidromeConnected)
                                        connectedAccounts.navidromeServerUrl.orEmpty()
                                    else
                                        "Not connected",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (connectedAccounts.isNavidromeConnected) {
                                OutlinedButton(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        pendingLogout = "Navidrome"
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag(CoverScreenTestTags.SETTINGS_NAVIDROME_DISCONNECT),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red.copy(alpha = 0.85f)),
                                    border = BorderStroke(1.dp, Color.Red.copy(alpha = 0.35f))
                                ) {
                                    Text("Disconnect", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        showNavidromeLoginDialog = true
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag(CoverScreenTestTags.SETTINGS_NAVIDROME_CONNECT),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Connect", fontSize = 11.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        // Last.fm Account
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "LAST.FM",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                                Text(
                                    text = when {
                                        connectedAccounts.isLastfmConnected -> {
                                            val user = connectedAccounts.lastfmUsername?.takeIf { it.isNotBlank() } ?: "Connected"
                                            if (connectedAccounts.pendingScrobbleCount > 0) {
                                                "$user • ${connectedAccounts.pendingScrobbleCount} queued"
                                            } else {
                                                "Connected as $user"
                                            }
                                        }
                                        !connectedAccounts.isLastfmConfigured -> "API keys not configured"
                                        else -> "Not authenticated"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (connectedAccounts.isLastfmConnected) {
                                OutlinedButton(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        pendingLogout = "Last.fm"
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag(CoverScreenTestTags.SETTINGS_LASTFM_DISCONNECT),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red.copy(alpha = 0.85f)),
                                    border = BorderStroke(1.dp, Color.Red.copy(alpha = 0.35f))
                                ) {
                                    Text("Disconnect", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        viewModel.connectLastfm(context)
                                    },
                                    enabled = connectedAccounts.isLastfmConfigured,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .minimumInteractiveComponentSize(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Connect", fontSize = 11.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }

                        if (!lastfmAuthError.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = lastfmAuthError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = viewModel::dismissLastfmAuthError,
                                        modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_LASTFM_ERROR_DISMISS)
                                    ) {
                                        Text("Dismiss", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (connectedAccounts.isLastfmConnected) {
                            if (connectedAccounts.pendingScrobbleCount > 0) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${connectedAccounts.pendingScrobbleCount} queued scrobble(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = viewModel::flushPendingScrobbles,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag(CoverScreenTestTags.SETTINGS_LASTFM_FLUSH)
                                    ) {
                                        Text("Flush", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                            CoverSettingsSwitchRow(
                                headline = "Scrobble Plays",
                                supporting = "Scrobble after 50% or 4 min",
                                icon = Icons.Rounded.CloudSync,
                                checked = settingsState.lastfmScrobbleEnabled,
                                onCheckedChange = viewModel::setLastfmScrobbleEnabled,
                                accent = accent,
                                modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_LASTFM_SCROBBLE_TOGGLE)
                            )
                            CoverSettingsSwitchRow(
                                headline = "Now Playing",
                                supporting = "Update Last.fm on track start",
                                icon = Icons.Rounded.CloudSync,
                                checked = settingsState.lastfmNowPlayingEnabled,
                                onCheckedChange = viewModel::setLastfmNowPlayingEnabled,
                                accent = accent,
                                modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_LASTFM_NOW_PLAYING_TOGGLE)
                            )
                            CoverSettingsSwitchRow(
                                headline = "Scrobble Remote",
                                supporting = "Include Navidrome & Spotify (off = local only)",
                                icon = Icons.Rounded.CloudSync,
                                checked = settingsState.lastfmScrobbleRemote,
                                onCheckedChange = viewModel::setLastfmScrobbleRemote,
                                accent = accent,
                                modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_LASTFM_REMOTE_TOGGLE)
                            )
                        }
                    }
                }

                // SECTION 6A: APIS & HEALTH (Parity with SettingScreen)
                item(key = "section_apis") {
                    val apiStatuses by viewModel.apiStatuses.collectAsStateWithLifecycle()
                    val isCheckingApis by viewModel.isCheckingApis.collectAsStateWithLifecycle()
                    CoverSettingsCard(title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.api_health_section_title), icon = Icons.Rounded.CloudSync, accent = accent) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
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
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.refreshApiHealth() },
                                    enabled = !isCheckingApis,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag(CoverScreenTestTags.SETTINGS_API_HEALTH_CHECK),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(if (isCheckingApis) com.tigerplayer.R.string.api_health_checking else com.tigerplayer.R.string.api_health_check),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            apiStatuses.forEach { api ->
                                val badgeColor = when (api.healthState) {
                                    com.tigerplayer.data.model.ApiHealthState.HEALTHY -> TigerToxicLime
                                    com.tigerplayer.data.model.ApiHealthState.DEGRADED -> TigerNeonOrange
                                    com.tigerplayer.data.model.ApiHealthState.UNCONFIGURED,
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
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${api.endpointHost}  •  ${api.detail}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 10.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(badgeColor.copy(alpha = 0.16f))
                                            .padding(horizontal = 7.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = androidx.compose.ui.res.stringResource(api.healthState.labelRes).uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                                            color = badgeColor,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // SECTION 6B: STORAGE & CACHE (Parity with SettingScreen)
                item(key = "section_storage") {
                    CoverSettingsCard(title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_section_title), icon = Icons.Rounded.Storage, accent = accent) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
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
                                    Text(
                                        text = storageBreakdown.formattedTotalAppSize,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black
                                    )
                                    Text(
                                        text = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_temp_cache, storageBreakdown.formattedTotalCacheSize),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.refreshStorageBreakdown() },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag(CoverScreenTestTags.SETTINGS_STORAGE_REFRESH)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_refresh_cd),
                                        tint = accent
                                    )
                                }
                            }

                            com.tigerplayer.ui.settings.StorageBreakdownBar(breakdown = storageBreakdown)

                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_artwork),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, storageBreakdown.artwork.formattedSize, storageBreakdown.artwork.itemCount ?: 0),
                                color = TigerCyberCyan,
                                onClear = if (storageBreakdown.artwork.sizeBytes > 0) {
                                    { viewModel.clearArtworkCache() }
                                } else null
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_other_cache),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, storageBreakdown.otherCache.formattedSize, storageBreakdown.otherCache.itemCount ?: 0),
                                color = TigerCyberCyan.copy(alpha = 0.72f),
                                onClear = if (storageBreakdown.otherCache.sizeBytes > 0) {
                                    { viewModel.clearOtherCache() }
                                } else null
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_external_cache),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, storageBreakdown.externalCache.formattedSize, storageBreakdown.externalCache.itemCount ?: 0),
                                color = TigerCyberCyan.copy(alpha = 0.52f),
                                onClear = if (storageBreakdown.externalCache.sizeBytes > 0) {
                                    { viewModel.clearExternalCache() }
                                } else null
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_lyrics),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_rows, storageBreakdown.lyrics.formattedSize, storageBreakdown.lyrics.itemCount ?: 0),
                                color = TigerNeonOrange,
                                onClear = if ((storageBreakdown.lyrics.itemCount ?: 0) > 0) {
                                    { viewModel.clearLyricsCache() }
                                } else null
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_artists),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_rows, storageBreakdown.artists.formattedSize, storageBreakdown.artists.itemCount ?: 0),
                                color = TigerSpectralViolet,
                                onClear = if ((storageBreakdown.artists.itemCount ?: 0) > 0) {
                                    { viewModel.clearArtistCache() }
                                } else null
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_waveforms),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_rows, storageBreakdown.waveforms.formattedSize, storageBreakdown.waveforms.itemCount ?: 0),
                                color = TigerToxicLime,
                                onClear = if ((storageBreakdown.waveforms.itemCount ?: 0) > 0) {
                                    { viewModel.clearWaveformCache() }
                                } else null
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_database_main),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_playlists_compact, storageBreakdown.databaseMain.formattedSize),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                onClear = null,
                                isProtected = true
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_database_journal),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_wal, storageBreakdown.databaseJournal.formattedSize),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                                onClear = null,
                                isProtected = true
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_app_files),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, storageBreakdown.appFiles.formattedSize, storageBreakdown.appFiles.itemCount ?: 0),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                                onClear = null,
                                isProtected = true
                            )
                            CoverStorageCategoryRow(
                                title = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_cat_shared_prefs),
                                subtitle = androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_subtitle_files, storageBreakdown.sharedPrefs.formattedSize, storageBreakdown.sharedPrefs.itemCount ?: 0),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                                onClear = null,
                                isProtected = true
                            )

                            val purgeLabel = if (storageBreakdown.estimatedPurgeableDbBytes > 0L) {
                                androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_all_with_est, storageBreakdown.formattedPurgeableDiskSize, storageBreakdown.formattedEstimatedDbSize)
                            } else {
                                androidx.compose.ui.res.stringResource(com.tigerplayer.R.string.storage_purge_all_disk, storageBreakdown.formattedPurgeableDiskSize)
                            }
                            OutlinedButton(
                                onClick = { showPurgeAllDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag(CoverScreenTestTags.SETTINGS_STORAGE_PURGE_ALL),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TigerNeonRed),
                                shape = RoundedCornerShape(10.dp),
                                enabled = storageBreakdown.hasPurgeableItems
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = purgeLabel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                }

                // SECTION 7: BACKUP & RESTORE
                item(key = "section_backup") {
                    CoverSettingsCard(title = "Backup & Restore", icon = Icons.Rounded.SaveAlt, accent = accent) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "Export or restore playlists, history, and settings as JSON.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    exportLauncher.launch("tigerplayer-backup.json")
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag(CoverScreenTestTags.SETTINGS_EXPORT_BACKUP),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SaveAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("EXPORT BACKUP", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                        )

                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = "ON RESTORE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = restoreStrategy == RestoreStrategy.MERGE,
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        restoreStrategy = RestoreStrategy.MERGE
                                    },
                                    label = { Text("ADD TO EXISTING") },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag(CoverScreenTestTags.SETTINGS_RESTORE_STRATEGY_MERGE),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent.copy(alpha = 0.22f),
                                        selectedLabelColor = accent
                                    )
                                )
                                FilterChip(
                                    selected = restoreStrategy == RestoreStrategy.REPLACE,
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                        restoreStrategy = RestoreStrategy.REPLACE
                                    },
                                    label = { Text("REPLACE ALL") },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag(CoverScreenTestTags.SETTINGS_RESTORE_STRATEGY_REPLACE),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent.copy(alpha = 0.22f),
                                        selectedLabelColor = accent
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag(CoverScreenTestTags.SETTINGS_IMPORT_BACKUP),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Upload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("RESTORE BACKUP", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // SECTION 8: RESTORE DEFAULTS BUTTON
                item(key = "section_reset") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TextButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                viewModel.resetToDefaults()
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "RESTORE PROTOCOL DEFAULTS",
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverHapticsDebugPanel(
    debugState: HapticsDebugState,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val eventLabel = when (debugState.event) {
        HapticsDebugEvent.IDLE -> "IDLE"
        HapticsDebugEvent.STATUS -> "STATUS"
        HapticsDebugEvent.SKIP -> "SKIP"
        HapticsDebugEvent.FIRE -> "FIRE"
    }

    val reason = debugState.reason.ifBlank { "none" }

    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = "HAPTICS TELEMETRY DEBUG",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Black,
            color = accent,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "event=$eventLabel reason=$reason",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
        Text(
            text = "enabled=${debugState.enabled} playing=${debugState.isPlaying} profile=${debugState.profile.name}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
        Text(
            text = "routeToSystem=${debugState.routeToSystemDecoderDsp} bitPerfect=${debugState.isBitPerfectMode} cooldown=${debugState.cooldownRemainingMs}ms",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
        Text(
            text = "raw=${"%.3f".format(java.util.Locale.US, debugState.rawScore)} smooth=${"%.3f".format(java.util.Locale.US, debugState.smoothedScore)} min=${"%.3f".format(java.util.Locale.US, debugState.minScore)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
        Text(
            text = "bass=${"%.3f".format(java.util.Locale.US, debugState.bass)} energy=${"%.3f".format(java.util.Locale.US, debugState.energy)} flux=${"%.3f".format(java.util.Locale.US, debugState.flux)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
        Text(
            text = "pulses=${debugState.pulseCount} amp=${debugState.amplitude} dur=${debugState.durationMs}ms",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun CoverSettingsCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .glassEffect(RoundedCornerShape(18.dp)),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title.uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = accent
                )
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            )
            content()
        }
    }
}

@Composable
private fun CoverSettingsSwitchRow(
    headline: String,
    supporting: String? = null,
    icon: ImageVector? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .minimumInteractiveComponentSize()
            .clickable {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (supporting != null) {
                    Text(
                        text = supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onCheckedChange(it)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = accent,
                checkedTrackColor = accent.copy(alpha = 0.35f),
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                uncheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            )
        )
    }
}

@Composable
private fun CoverStorageCategoryRow(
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
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (onClear != null) {
            TextButton(onClick = onClear) {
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

private fun accentColor(accentStyle: TigerAccentStyle): Color {
    return when (accentStyle) {
        TigerAccentStyle.NEON_RED -> TigerNeonRed
        TigerAccentStyle.NEON_ORANGE -> TigerNeonOrange
        TigerAccentStyle.CYBER_CYAN -> TigerCyberCyan
        TigerAccentStyle.TOXIC_LIME -> TigerToxicLime
        TigerAccentStyle.SPECTRAL_VIOLET -> TigerSpectralViolet
    }
}

@Composable
private fun CoverNavidromeLoginDialog(
    onConnect: suspend (url: String, user: String, pass: String, allowCleartext: Boolean) -> Result<Unit>,
    onDismiss: () -> Unit,
    onConnected: () -> Unit,
    accent: Color
) {
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pendingCleartextUrl by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun attemptConnect(allowCleartext: Boolean) {
        isLoading = true
        errorMessage = null
        scope.launch {
            onConnect(serverUrl.trim(), username.trim(), password, allowCleartext)
                .onSuccess { onConnected() }
                .onFailure { error ->
                    if (error is CleartextNotAcknowledgedException) {
                        pendingCleartextUrl = error.url
                    } else {
                        errorMessage = error.message ?: "Authentication failed"
                    }
                }
            isLoading = false
        }
    }

    if (pendingCleartextUrl != null) {
        AlertDialog(
            onDismissRequest = { pendingCleartextUrl = null },
            title = { Text("Unencrypted HTTP?") },
            text = {
                Text(
                    "Connect to ${pendingCleartextUrl.orEmpty()} without TLS? Credentials may be visible on untrusted networks.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingCleartextUrl = null
                    attemptConnect(allowCleartext = true)
                }) {
                    Text("ALLOW HTTP", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCleartextUrl = null }) {
                    Text("CANCEL")
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        modifier = Modifier.testTag(CoverScreenTestTags.SETTINGS_NAVIDROME_DIALOG),
        title = {
            Text(
                text = "Connect Navidrome",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Server URL") },
                    placeholder = { Text("https://music.example.com") },
                    singleLine = true,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    enabled = !isLoading,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { attemptConnect(allowCleartext = false) },
                enabled = !isLoading && serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                } else {
                    Text("CONNECT", fontWeight = FontWeight.Black)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text("CANCEL")
            }
        }
    )
}
