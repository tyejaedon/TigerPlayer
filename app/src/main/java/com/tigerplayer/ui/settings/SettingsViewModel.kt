package com.tigerplayer.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.app.Activity
import android.content.Context
import android.net.Uri
import android.util.Log
import com.tigerplayer.BuildConfig
import com.tigerplayer.MainActivity
import com.tigerplayer.data.backup.BackupManager
import com.tigerplayer.data.backup.RestoreStrategy
import com.tigerplayer.data.local.AudioReactiveHapticsProfile
import com.tigerplayer.data.local.DefaultPlayerView
import com.tigerplayer.data.local.NavidromePrefs
import com.tigerplayer.data.local.ReplayGainMode
import com.tigerplayer.data.local.SettingsDataStore
import com.tigerplayer.data.local.SkipShortAudio
import com.tigerplayer.data.local.ThemeMode
import com.tigerplayer.data.local.TigerAccentStyle
import com.tigerplayer.data.local.TigerSettingsState
import com.tigerplayer.data.model.MusicFolder
import com.tigerplayer.data.model.StorageBreakdown
import com.tigerplayer.data.model.formatBytes
import com.tigerplayer.data.repository.LastFmRepository
import com.tigerplayer.data.repository.SpotifyAuthError
import com.tigerplayer.data.repository.SpotifyAuthManager
import com.tigerplayer.data.repository.SpotifyRepository
import com.tigerplayer.data.source.LocalAudioDataSource
import com.tigerplayer.engine.LibraryEngine
import com.tigerplayer.engine.scrobble.ScrobbleEngine
import com.tigerplayer.service.HapticsDebugMonitor
import com.tigerplayer.service.HapticsDebugState
import com.tigerplayer.utils.findActivity
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryRescanState(
    val isRunning: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val lastRunCompletedAtMs: Long? = null
)

/** One-shot outcome of the last export/import, surfaced by the Settings screen then cleared. */
sealed interface BackupUiEvent {
    data class ExportSucceeded(val playlists: Int, val history: Int) : BackupUiEvent
    data class ImportSucceeded(
        val playlists: Int,
        val history: Int,
        val unresolvedTracks: Int = 0,
        val unresolvedByPlaylist: Map<String, Int> = emptyMap()
    ) : BackupUiEvent
    data class Failed(val message: String) : BackupUiEvent

    fun toDisplayMessage(): String = when (this) {
        is ExportSucceeded ->
            "Backup saved: $playlists playlists, $history history rows"
        is ImportSucceeded -> if (unresolvedTracks > 0) {
            val noun = if (unresolvedTracks == 1) "track" else "tracks"
            "Restored $playlists playlists, $history history rows - $unresolvedTracks $noun could not be found and were skipped"
        } else {
            "Restored: $playlists playlists, $history history rows"
        }
        is Failed -> "Backup error: $message"
    }
}

/** Connection status for the third-party accounts surfaced in the Settings "Connected Accounts" section. */
data class ConnectedAccountsState(
    val isSpotifyConnected: Boolean = false,
    val navidromeServerUrl: String? = null,
    val isLastfmConfigured: Boolean = false,
    val isLastfmConnected: Boolean = false,
    val lastfmUsername: String? = null,
    val pendingScrobbleCount: Int = 0
) {
    val isNavidromeConnected: Boolean get() = !navidromeServerUrl.isNullOrBlank()
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
    private val libraryEngine: LibraryEngine,
    private val hapticsDebugMonitor: HapticsDebugMonitor,
    private val backupManager: BackupManager,
    private val spotifyAuthManager: SpotifyAuthManager,
    private val spotifyRepository: SpotifyRepository,
    private val navidromePrefs: NavidromePrefs,
    private val lastFmRepository: LastFmRepository? = null,
    private val scrobbleEngine: ScrobbleEngine? = null,
    private val apiHealthRepository: com.tigerplayer.data.repository.ApiHealthRepository? = null,
    private val networkEngine: com.tigerplayer.engine.NetworkEngine? = null
) : ViewModel() {


    val settingsState: StateFlow<TigerSettingsState> = settingsDataStore.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = TigerSettingsState()
        )

    // Backward-compatible theme stream consumed by MainActivity.
    val themeMode: StateFlow<ThemeMode> = settingsState
        .map { it.themeMode }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ThemeMode.SYSTEM
        )

    private val _storageBreakdown = MutableStateFlow(StorageBreakdown(isCalculating = true))
    val storageBreakdown: StateFlow<StorageBreakdown> = _storageBreakdown.asStateFlow()

    private val _storageEventMessage = MutableStateFlow<String?>(null)
    val storageEventMessage: StateFlow<String?> = _storageEventMessage.asStateFlow()

    private val _apiStatuses = MutableStateFlow<List<com.tigerplayer.data.model.ApiEndpointStatus>>(emptyList())
    val apiStatuses: StateFlow<List<com.tigerplayer.data.model.ApiEndpointStatus>> = _apiStatuses.asStateFlow()

    private val _isCheckingApis = MutableStateFlow(false)
    val isCheckingApis: StateFlow<Boolean> = _isCheckingApis.asStateFlow()

    init {
        refreshStorageBreakdown()
        viewModelScope.launch {
            try {
                lastFmRepository?.ensureHydrated()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Last.fm hydration failed", e)
            }
            val navidromeHydrated = try {
                navidromePrefs.ensureHydrated()
                true
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Navidrome hydration failed", e)
                false
            }
            if (navidromeHydrated && _apiStatuses.value.isEmpty() && !_isCheckingApis.value) {
                apiHealthRepository?.let { _apiStatuses.value = it.buildInitialStatuses() }
            }
        }
    }

    fun refreshApiHealth() {
        val repo = apiHealthRepository ?: return
        if (_isCheckingApis.value) return
        viewModelScope.launch {
            _isCheckingApis.value = true
            _apiStatuses.value = _apiStatuses.value.map {
                if (it.keyRequired && !it.isConfigured && it.id != "lastfm") it
                else it.copy(healthState = com.tigerplayer.data.model.ApiHealthState.CHECKING, detail = "Probing...")
            }
            try {
                _apiStatuses.value = repo.checkAllApis()
            } finally {
                _isCheckingApis.value = false
            }
        }
    }

    private val _libraryRescanState = MutableStateFlow(LibraryRescanState())
    val libraryRescanState: StateFlow<LibraryRescanState> = _libraryRescanState.asStateFlow()

    val hapticsDebugState: StateFlow<HapticsDebugState> = hapticsDebugMonitor.state
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HapticsDebugState()
        )

    val musicFolders: StateFlow<List<MusicFolder>> = libraryEngine.getMusicFolders()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val connectedAccountsState: StateFlow<ConnectedAccountsState> = combine(
        spotifyAuthManager.token,
        navidromePrefs.serverUrl,
        lastFmRepository?.isConnected ?: kotlinx.coroutines.flow.flowOf(false),
        lastFmRepository?.username ?: kotlinx.coroutines.flow.flowOf(null),
        scrobbleEngine?.pendingCount ?: kotlinx.coroutines.flow.flowOf(0)
    ) { token, serverUrl, lastfmConnected, lastfmUser, pendingCount ->
        ConnectedAccountsState(
            isSpotifyConnected = token.isNotEmpty(),
            navidromeServerUrl = serverUrl,
            isLastfmConfigured = lastFmRepository?.isConfigured() == true,
            isLastfmConnected = lastfmConnected,
            lastfmUsername = lastfmUser,
            pendingScrobbleCount = pendingCount
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ConnectedAccountsState()
    )

    val lastfmAuthError: StateFlow<String?> =
        scrobbleEngine?.authError ?: MutableStateFlow(null)

    fun dismissLastfmAuthError() {
        scrobbleEngine?.clearAuthError()
    }

    fun connectLastfm(context: Context) {
        val activity = context.findActivity() as? MainActivity ?: return
        activity.authenticateLastfm()
    }

    fun flushPendingScrobbles() {
        viewModelScope.launch {
            scrobbleEngine?.flushQueue()
        }
    }

    val spotifyAuthError: StateFlow<SpotifyAuthError?> = spotifyAuthManager.authError

    fun dismissSpotifyAuthError() {
        spotifyAuthManager.clearAuthError()
    }

    /**
     * Initiates Spotify login via the hosting [MainActivity]'s PKCE Custom Tab flow.
     * If the activity cannot be resolved or credentials are unconfigured, surfaces a structured
     * [SpotifyAuthError] dialog.
     */
    fun loginSpotify(context: Context) {
        val activity = context.findActivity() as? MainActivity
        loginSpotify(activity)
    }

    fun loginSpotify(activity: Activity?) {
        if (activity is MainActivity) {
            activity.authenticateSpotify()
        } else {
            if (BuildConfig.SPOTIFY_CLIENT_ID.startsWith("MISSING_")) {
                spotifyAuthManager.setAuthError(SpotifyAuthError.missingClientId())
            }
        }
    }

    private var rescanJob: Job? = null

    private val _backupEvent = MutableStateFlow<BackupUiEvent?>(null)
    val backupEvent: StateFlow<BackupUiEvent?> = _backupEvent.asStateFlow()

    /** Export playlists, history, and settings as a JSON file at [destination] (from a SAF picker). */
    fun exportBackup(destination: Uri) {
        viewModelScope.launch {
            backupManager.exportTo(destination).fold(
                onSuccess = { summary ->
                    _backupEvent.value = BackupUiEvent.ExportSucceeded(summary.playlistCount, summary.historyCount)
                },
                onFailure = { error ->
                    _backupEvent.value = BackupUiEvent.Failed(error.message ?: "Export failed")
                }
            )
        }
    }

    /** Restore playlists, history, and settings from the JSON file at [source] (from a SAF picker). */
    fun importBackup(source: Uri, strategy: RestoreStrategy) {
        viewModelScope.launch {
            backupManager.importFrom(source, strategy).fold(
                onSuccess = { summary ->
                    _backupEvent.value = BackupUiEvent.ImportSucceeded(
                        playlists = summary.playlistCount,
                        history = summary.historyCount,
                        unresolvedTracks = summary.unresolvedTrackCount,
                        unresolvedByPlaylist = summary.unresolvedByPlaylist
                    )
                },
                onFailure = { error ->
                    _backupEvent.value = BackupUiEvent.Failed(error.message ?: "Import failed")
                }
            )
        }
    }

    fun consumeBackupEvent() {
        _backupEvent.value = null
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsDataStore.setThemeMode(mode) }
    }

    fun setPureAmoledBlack(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setPureAmoledBlack(enabled) }
    }

    fun setDisablePip(disabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setDisablePip(disabled) }
    }

    fun setAccentStyle(style: TigerAccentStyle) {
        viewModelScope.launch { settingsDataStore.setAccentStyle(style) }
    }

    fun setDefaultPlayerView(view: DefaultPlayerView) {
        viewModelScope.launch { settingsDataStore.setDefaultPlayerView(view) }
    }

    fun setCrossfadeDuration(seconds: Int) {
        viewModelScope.launch { settingsDataStore.setCrossfadeDurationSec(seconds) }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setGaplessPlayback(enabled) }
    }

    fun setReplayGainMode(mode: ReplayGainMode) {
        viewModelScope.launch { settingsDataStore.setReplayGainMode(mode) }
    }

    fun setReplayGainPreampDb(preampDb: Float) {
        viewModelScope.launch { settingsDataStore.setReplayGainPreampDb(preampDb.coerceIn(-15f, 15f)) }
    }

    fun setReplayGainPreventClipping(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setReplayGainPreventClipping(enabled) }
    }

    fun setQueueAlbumFromSelectedTrack(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setQueueAlbumFromSelectedTrack(enabled) }
    }

    fun setInfinitePlayEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setInfinitePlayEnabled(enabled) }
    }

    fun setAudioReactiveHaptics(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                // Kick-reactive haptics depend on the app DSP analysis path.
                settingsDataStore.setRouteToSystemDecoderDsp(false)
            }
            settingsDataStore.setAudioReactiveHaptics(enabled)
        }
    }

    fun setAudioReactiveHapticsProfile(profile: AudioReactiveHapticsProfile) {
        viewModelScope.launch { settingsDataStore.setAudioReactiveHapticsProfile(profile) }
    }

    fun setSkipShortAudio(option: SkipShortAudio) {
        viewModelScope.launch { settingsDataStore.setSkipShortAudio(option) }
    }

    fun setRouteToSystemDecoderDsp(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setRouteToSystemDecoderDsp(enabled) }
    }

    fun setCrossfeedPreset(preset: com.tigerplayer.data.local.CrossfeedPreset) {
        viewModelScope.launch {
            if (preset != com.tigerplayer.data.local.CrossfeedPreset.OFF) {
                // Binaural crossfeed runs in the in-app DSP pipeline.
                settingsDataStore.setRouteToSystemDecoderDsp(false)
            }
            settingsDataStore.setCrossfeedPreset(preset)
        }
    }

    fun setResumeOnBluetoothConnect(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setResumeOnBluetoothConnect(enabled) }
    }

    fun setResumeOnWiredHeadsetConnect(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setResumeOnWiredHeadsetConnect(enabled) }
    }

    fun setCoverScreenPreviewMode(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setCoverScreenPreviewMode(enabled) }
    }

    fun setCoverScreenAlbumCarousel(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setCoverScreenAlbumCarousel(enabled) }
    }

    fun setFetchOnlineArtwork(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setFetchOnlineArtwork(enabled) }
    }

    fun setAutoDownloadLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setAutoDownloadLyrics(enabled) }
    }

    fun setVisualizerSensitivity(sensitivity: Float) {
        viewModelScope.launch { settingsDataStore.setVisualizerSensitivity(sensitivity) }
    }

    fun setVisualizerPaletteMode(mode: com.tigerplayer.data.local.VisualizerPaletteMode) {
        viewModelScope.launch { settingsDataStore.setVisualizerPaletteMode(mode) }
    }

    fun setWaveformSensitivity(sensitivity: Float) {
        viewModelScope.launch { settingsDataStore.setWaveformSensitivity(sensitivity) }
    }

    fun setLastfmScrobbleEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setLastfmScrobbleEnabled(enabled) }
    }

    fun setLastfmNowPlayingEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setLastfmNowPlayingEnabled(enabled) }
    }

    fun setLastfmScrobbleRemote(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setLastfmScrobbleRemote(enabled) }
    }

    fun resetToDefaults() {
        viewModelScope.launch {
            settingsDataStore.resetToDefaults()
        }
    }

    /**
     * @param isExcluded true adds [treeUri] as an exclude entry (hidden from scan, search and
     * playback), false adds it as an include root scanned for tracks. Either way, a rescan is
     * triggered so the change takes effect immediately instead of waiting for the next cold start.
     */
    fun addMusicFolder(treeUri: Uri, isExcluded: Boolean) {
        viewModelScope.launch {
            if (libraryEngine.addMusicFolder(treeUri, isExcluded)) {
                triggerLibraryRescan()
            }
        }
    }

    fun removeMusicFolder(uriString: String) {
        viewModelScope.launch {
            libraryEngine.removeMusicFolder(uriString)
            triggerLibraryRescan()
        }
    }

    fun triggerLibraryRescan() {
        if (rescanJob?.isActive == true) return

        rescanJob = viewModelScope.launch {
            libraryEngine.getLocalAudioScanFlow(forceRefresh = true).collect { status ->
                when (status) {
                    is LocalAudioDataSource.ScanStatus.Started -> {
                        _libraryRescanState.value = LibraryRescanState(
                            isRunning = true,
                            current = 0,
                            total = status.total,
                            lastRunCompletedAtMs = _libraryRescanState.value.lastRunCompletedAtMs
                        )
                    }
                    is LocalAudioDataSource.ScanStatus.InProgress -> {
                        _libraryRescanState.value = _libraryRescanState.value.copy(
                            isRunning = true,
                            current = status.current,
                            total = status.total
                        )
                    }
                    is LocalAudioDataSource.ScanStatus.Complete -> {
                        _libraryRescanState.value = _libraryRescanState.value.copy(
                            isRunning = false,
                            current = _libraryRescanState.value.total,
                            lastRunCompletedAtMs = System.currentTimeMillis()
                        )
                    }
                }
            }
        }
    }

    /** Signs out of Spotify: tears down the App Remote session, then clears the stored token. */
    fun logoutSpotify() {
        viewModelScope.launch {
            spotifyRepository.disconnect()
            spotifyAuthManager.logout()
        }
    }

    /**
     * Authenticates and persists a Navidrome server connection, then rescans the library
     * so remote tracks appear immediately on both main and cover screens.
     */
    suspend fun connectToNavidrome(
        url: String,
        user: String,
        pass: String,
        allowCleartext: Boolean = false
    ): Result<Unit> {
        val engine = networkEngine
            ?: return Result.failure(IllegalStateException("Network engine unavailable"))
        return engine.connectToNavidrome(url, user, pass, allowCleartext).onSuccess {
            triggerLibraryRescan()
        }
    }

    /**
     * Signs out of Navidrome: clears the stored server/credentials, then rescans the library so
     * unified-library tracks sourced from Navidrome disappear immediately rather than lingering
     * from a stale cache.
     */
    fun logoutNavidrome() {
        viewModelScope.launch {
            if (networkEngine != null) {
                networkEngine.disconnectNavidrome()
            } else {
                navidromePrefs.clearCredentials()
            }
            triggerLibraryRescan()
        }
    }

    /** Signs out of Last.fm by clearing the encrypted session key and username. */
    fun logoutLastfm() {
        viewModelScope.launch {
            lastFmRepository?.logout()
            scrobbleEngine?.clearAuthError()
        }
    }

    // --- Storage & Cache Operations (issue #391) ---

    fun refreshStorageBreakdown() {
        viewModelScope.launch {
            _storageBreakdown.value = _storageBreakdown.value.copy(isCalculating = true)
            _storageBreakdown.value = libraryEngine.getStorageBreakdown()
        }
    }

    fun clearArtworkCache() {
        viewModelScope.launch {
            val freedBytes = libraryEngine.clearArtworkCache()
            _storageEventMessage.value = "Cleared artwork cache (${freedBytes.formatBytes()} freed)"
            refreshStorageBreakdown()
        }
    }

    fun clearOtherCache() {
        viewModelScope.launch {
            val freedBytes = libraryEngine.clearOtherCache()
            _storageEventMessage.value = "Cleared HTTP & temporary cache (${freedBytes.formatBytes()} freed)"
            refreshStorageBreakdown()
        }
    }

    fun clearExternalCache() {
        viewModelScope.launch {
            val freedBytes = libraryEngine.clearExternalCache()
            _storageEventMessage.value = "Cleared external cache (${freedBytes.formatBytes()} freed)"
            refreshStorageBreakdown()
        }
    }

    fun clearLyricsCache() {
        viewModelScope.launch {
            libraryEngine.clearLyricsCache()
            _storageEventMessage.value = "Cleared synchronized lyrics cache"
            refreshStorageBreakdown()
        }
    }

    fun clearArtistCache() {
        viewModelScope.launch {
            libraryEngine.clearArtistCache()
            _storageEventMessage.value = "Cleared artist metadata cache"
            refreshStorageBreakdown()
        }
    }

    fun clearWaveformCache() {
        viewModelScope.launch {
            libraryEngine.clearWaveformCache()
            _storageEventMessage.value = "Cleared waveform analysis cache"
            refreshStorageBreakdown()
        }
    }

    fun clearAllTemporaryCaches() {
        viewModelScope.launch {
            val freedBytes = libraryEngine.clearAllTemporaryCaches()
            _storageEventMessage.value = "All temporary archives purged (${freedBytes.formatBytes()} freed)"
            refreshStorageBreakdown()
        }
    }

    fun consumeStorageEventMessage() {
        _storageEventMessage.value = null
    }

    companion object {
        private const val TAG = "SettingsViewModel"
    }
}
