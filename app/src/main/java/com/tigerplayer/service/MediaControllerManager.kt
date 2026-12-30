package com.tigerplayer.service

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.tigerplayer.BuildConfig
import com.tigerplayer.data.local.PlaybackPrefs
import com.tigerplayer.data.local.SettingsDataStore
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.repository.AudioRepository
import com.tigerplayer.data.repository.MediaDataRepository
import com.tigerplayer.engine.SleepTimerController
import com.tigerplayer.engine.SleepTimerMode
import com.tigerplayer.engine.SleepTimerState
import com.tigerplayer.utils.BluetoothDeviceManager
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

/**
 * Application-scoped controller managing IPC communication with [AudioPlayerService].
 *
 * Responsibilities:
 * - Connects asynchronously to MediaSession via [SessionToken] and exposes reactive playback StateFlows.
 * - Serializes and deserializes track queues using 18 metadata fields embedded in MediaItem extras,
 *   ensuring queue restoration without requiring database re-queries.
 * - Tracks audio routing changes (becoming noisy, Bluetooth A2DP connect/disconnect).
 * - Drives periodic playback position polling (250 ms) and background persistence (15 s).
 * - Manages sleep timer countdown and graceful fade-out.
 */
@Singleton
class MediaControllerManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playbackPrefs: PlaybackPrefs,
    private val settingsDataStore: SettingsDataStore,
    private val audioRepository: AudioRepository,
    private val mediaDataRepository: MediaDataRepository,
    private val bluetoothDeviceManager: BluetoothDeviceManager,
    private val sleepTimerController: SleepTimerController
) {

    data class QueueSnapshot(
        val tracks: List<AudioTrack> = emptyList(),
        val currentIndex: Int = -1
    )

    companion object {
        private const val FLOW_STATE_DEFAULT_WINDOW_MS = 7_000L
        private const val FLOW_STATE_MIN_WINDOW_MS = 3_000L
        private const val FLOW_STATE_MAX_WINDOW_MS = 12_000L
        private const val FLOW_STATE_MIN_VOLUME = 0.18f
        private const val FLOW_STATE_STEP_MS = 90L
        private const val FLOW_STATE_FADE_IN_MS = 2_200L
        private const val QUEUE_ITEM_SEPARATOR = "\u001F"
        private const val QUEUE_FIELD_SEPARATOR = "\u001E"

        private const val MAX_RETRY_ATTEMPTS = 3
        private const val RETRY_BASE_DELAY_MS = 400L
        internal const val CONNECT_TIMEOUT_MS = 5_000L

        private const val ACTION_KEY_SET_PLAYLIST = "set_playlist"
        private const val ACTION_KEY_SEEK_TO = "seek_to"
        private const val ACTION_KEY_PLAYBACK_PARAMS = "playback_params"
        private const val ACTION_KEY_PLAY_PAUSE = "play_pause"
        private const val ACTION_KEY_ROUTE_RESUME = "route_resume"
        private const val ACTION_KEY_SHUFFLE_MODE = "shuffle_mode"
        private const val ACTION_KEY_REPEAT_MODE = "repeat_mode"

        private const val TICK_INTERVAL_MS = 250L

        private const val POSITION_SAVE_INTERVAL_MS = 15_000L

        // Metadata keys embedded in MediaItem extras so queue resolution does not depend on library flows.
        const val META_IS_LOCAL = "tp_meta_is_local"
        const val META_IS_REMOTE = "tp_meta_is_remote"
        const val META_DURATION_MS = "tp_meta_duration_ms"
        const val META_MIME_TYPE = "tp_meta_mime_type"
        const val META_BITRATE = "tp_meta_bitrate"
        const val META_SAMPLE_RATE = "tp_meta_sample_rate"
        const val META_TRACK_NUMBER = "tp_meta_track_number"
        const val META_SERVER_PATH = "tp_meta_server_path"
        const val META_YEAR = "tp_meta_year"
        const val META_DATE_ADDED = "tp_meta_date_added"
        const val META_IS_LIKED = "tp_meta_is_liked"
        const val META_PATH = "tp_meta_path"
        const val META_REPLAYGAIN_TRACK_DB = "tp_meta_rg_track_db"
        const val META_REPLAYGAIN_ALBUM_DB = "tp_meta_rg_album_db"
        const val META_REPLAYGAIN_TRACK_PEAK = "tp_meta_rg_track_peak"
        const val META_REPLAYGAIN_ALBUM_PEAK = "tp_meta_rg_album_peak"
        const val META_IS_AUTO_QUEUED = MediaItemConverter.META_IS_AUTO_QUEUED
    }

    private data class PendingControllerAction(
        val key: String? = null,
        val supersededByPlaylistReplace: Boolean = false,
        val action: (MediaController) -> Unit
    )

    private var controllerFuture: ListenableFuture<MediaController>? = null
    @Volatile internal var mediaController: MediaController? = null

    private val connectionLock = Any()
    @Volatile private var isConnecting = false
    @Volatile private var connectingStartedAtMs = 0L
    @Volatile private var isAppForeground = true
    @Volatile private var connectionRetryCount = 0
    internal var elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() }
    private var retryJob: Job? = null
    private val pendingControllerActions = ArrayDeque<PendingControllerAction>()
    private val pendingQueueJobs = java.util.concurrent.CopyOnWriteArrayList<Job>()
    private var restoreStateJob: Job? = null
    @Volatile private var playbackParamsGeneration = 0L
    @Volatile private var shuffleModeGeneration = 0L
    @Volatile private var repeatModeGeneration = 0L
    private var playlistReplaceGeneration = 0L

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition

    private val _currentMediaId = MutableStateFlow("")
    val currentMediaId: StateFlow<String> = _currentMediaId

    private val _currentMediaItemIndex = MutableStateFlow(-1)
    val currentMediaItemIndex: StateFlow<Int> = _currentMediaItemIndex

    private val _shuffleModeEnabled = MutableStateFlow(false)
    val shuffleModeEnabled: StateFlow<Boolean> = _shuffleModeEnabled

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed

    private val _pitch = MutableStateFlow(1f)
    val pitch: StateFlow<Float> = _pitch

    private val _volume = MutableStateFlow(1f)
    val volume: StateFlow<Float> = _volume

    private val _mediaControllerState = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val mediaControllerState: SharedFlow<Unit> = _mediaControllerState

    val sleepTimerState: StateFlow<SleepTimerState> = sleepTimerController.state
    var onSleepTimerExpired: (() -> Unit)? = null

    private val managerScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var positionJob: Job? = null
    private var infinitePlayJob: Job? = null
    private var flowStateFadeOutJob: Job? = null
    private var flowStateFadeInJob: Job? = null
    private var fadeOutAndPauseJob: Job? = null
    private var saveStateJob: Job? = null
    private var setPlaylistJob: Job? = null
    private var lastInfiniteAnchorId: String? = null
    private var activeFlowStateMediaId: String? = null
    private var pendingFlowStateFadeIn = false
    private var flowStateRestoreVolume: Float? = null
    private var isRouteReceiverRegistered = false
    private var routeReceiverRegisteredAtMs = 0L
    private val lastRouteActionHandledAt = mutableMapOf<String, Long>()

    private val routeStickyGraceMs = 1_500L
    private val routeEventDebounceMs = 1_200L

    @Volatile private var flowStateEnabled = true
    @Volatile private var flowStateWindowMs = FLOW_STATE_DEFAULT_WINDOW_MS
    @Volatile private var gaplessPlaybackEnabled = true
    @Volatile private var audioReactiveHapticsEnabled = false
    @Volatile private var resumeOnBluetoothConnect = true
    @Volatile private var resumeOnWiredHeadsetConnect = false
    private val _infinitePlayEnabled = MutableStateFlow(true)
    val infinitePlayEnabled: StateFlow<Boolean> = _infinitePlayEnabled.asStateFlow()
    private val sessionSkippedIds = LinkedHashSet<String>()
    private var previousPlayingMediaId: String? = null
    private var previousPlayingDurationMs: Long = 0L



    private val audioRouteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val now = SystemClock.elapsedRealtime()

            // Ignore startup sticky broadcasts right after receiver registration.
            if (now - routeReceiverRegisteredAtMs <= routeStickyGraceMs) return

            // Debounce duplicate route broadcasts that arrive in rapid succession.
            val lastHandledAt = lastRouteActionHandledAt[action] ?: 0L
            if (now - lastHandledAt <= routeEventDebounceMs) return
            lastRouteActionHandledAt[action] = now

            when (action) {
                Intent.ACTION_HEADSET_PLUG -> {
                    val state = intent.getIntExtra("state", 0)
                    if (state == 1 && resumeOnWiredHeadsetConnect) {
                        maybeResumeOnRouteConnect("wired")
                    }
                }

                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                    bluetoothDeviceManager.refreshConnectedDevice()
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    if (state == BluetoothProfile.STATE_CONNECTED && resumeOnBluetoothConnect) {
                        maybeResumeOnRouteConnect("bluetooth")
                    }
                }
            }
        }
    }

    private val infiniteLookAhead = 2
    private val infiniteBatchSize = 12

    @Volatile private var isReleased = false

    /**
     * Runs [release] when the whole app process is going away, so the [MediaController]
     * future, [managerScope], and [audioRouteReceiver] registered in [init] don't outlive the
     * process (issue #48). This is a @Singleton with no other natural teardown hook.
     */
    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            isAppForeground = true
            onAppForegrounded()
        }

        override fun onStop(owner: LifecycleOwner) {
            isAppForeground = false
            onAppBackgrounded()
        }

        override fun onDestroy(owner: LifecycleOwner) {
            release()
        }
    }

    internal fun setAppForegroundForTest(foreground: Boolean) {
        isAppForeground = foreground
    }

    private fun isConnectStaleLocked(): Boolean {
        if (!isConnecting) return false
        val started = connectingStartedAtMs
        return started > 0L && (elapsedRealtimeProvider() - started) >= CONNECT_TIMEOUT_MS
    }

    internal fun onAppBackgrounded() {
        positionJob?.cancel()
        positionJob = null
        val pos = mediaController?.currentPosition?.takeIf { it >= 0L } ?: return
        managerScope.launch { playbackPrefs.savePosition(pos) }
    }

    internal fun onAppForegrounded() {
        if (isReleased) return
        val shouldInit = synchronized(connectionLock) {
            val current = mediaController
            (current == null || !current.isConnected) && (!isConnecting || isConnectStaleLocked())
        }
        if (shouldInit) {
            if (BuildConfig.DEBUG) {
                Log.i("MediaManager", "App resumed with disconnected controller. Re-initializing...")
            }
            initializeController(resetRetryBudget = true)
            return
        }
        if (mediaController?.isPlaying == true && positionJob?.isActive != true) {
            startPositionTicker()
        }
    }

    init {
        observeFlowStatePreferences()
        observeControlMatrixSettings()
        registerAudioRouteReceiver()
        initializeController()
        registerProcessLifecycleTeardown()
        sleepTimerController.onExpired = { onSleepTimerExpired?.invoke() }
    }

    private fun registerProcessLifecycleTeardown() {
        // ProcessLifecycleOwner must be touched from the main thread; this constructor can run
        // off it (e.g. instrumented tests), so hop over rather than assuming.
        ContextCompat.getMainExecutor(context).execute {
            ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)
        }
    }

    private fun observeFlowStatePreferences() {
        // Preference observation kept for UI compatibility, but logic is disabled in audio path
    }

    private fun observeControlMatrixSettings() {
        managerScope.launch {
            settingsDataStore.settingsFlow.collect { settings ->
                val crossfadeWindowMs = (settings.crossfadeDurationSec * 1_000L)
                    .coerceIn(FLOW_STATE_MIN_WINDOW_MS, FLOW_STATE_MAX_WINDOW_MS)
                val isCrossfadeEnabled = settings.crossfadeDurationSec > 0

                flowStateEnabled = isCrossfadeEnabled && settings.gaplessPlayback
                flowStateWindowMs = crossfadeWindowMs
                gaplessPlaybackEnabled = settings.gaplessPlayback
                audioReactiveHapticsEnabled = settings.audioReactiveHaptics
                resumeOnBluetoothConnect = settings.resumeOnBluetoothConnect
                resumeOnWiredHeadsetConnect = settings.resumeOnWiredHeadsetConnect
                _infinitePlayEnabled.value = settings.infinitePlayEnabled
                if (!settings.infinitePlayEnabled) {
                    infinitePlayJob?.cancel()
                }
                setVolume(settings.coverScreenVolume)

                if (!flowStateEnabled) {
                    resetFlowStatePipeline(restoreFullVolume = true)
                }
            }
        }
    }
    //sleep timer logic section
    fun setSleepTimerDuration(durationMs: Long, fadeOutEnabled: Boolean = true) {
        sleepTimerController.startDuration(durationMs, fadeOutEnabled)
    }
    fun setSleepTimerEndOfTrack() = sleepTimerController.armEndOfTrack()
    fun setSleepTimerEndOfQueue() = sleepTimerController.armEndOfQueue()
    fun cancelSleepTimer() = sleepTimerController.cancel()
    /** Fades to silence then pauses, restoring a sane terminal volume so the next play isn't silent
     *  (same terminal-restore discipline as the offload transition in AudioPlayerService, issue #53). */
    fun fadeOutAndPause(durationMs: Long = 6_000L) {
        val controller = mediaController ?: return
        if (!controller.isPlaying) return

        fadeOutAndPauseJob?.cancel()
        fadeOutAndPauseJob = managerScope.launch {
            val startVolume = controller.volume.coerceIn(0f, _volume.value)
            val steps = 60
            val stepDelay = (durationMs / steps).coerceAtLeast(20L)
            for (step in 1..steps) {
                val active = mediaController ?: return@launch
                if (!active.isPlaying) break
                active.volume = lerp(startVolume, 0f, step.toFloat() / steps)
                delay(stepDelay.milliseconds)
            }
            mediaController?.let {
                it.pause()
                it.volume = startVolume
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun initializeController(resetRetryBudget: Boolean = false) {
        if (isReleased) return
        val previousFuture = synchronized(connectionLock) {
            val currentController = mediaController
            if (currentController != null && currentController.isConnected) return
            if (isConnecting && !isConnectStaleLocked()) return
            if (isConnecting) {
                Log.w("MediaManager", "Previous MediaController connect timed out; resetting future")
            }
            if (resetRetryBudget) {
                connectionRetryCount = 0
            }
            isConnecting = true
            connectingStartedAtMs = elapsedRealtimeProvider()
            retryJob?.cancel()
            retryJob = null
            controllerFuture.also { controllerFuture = null }
        }
        previousFuture?.let { MediaController.releaseFuture(it) }

        val sessionToken = SessionToken(
            context,
            ComponentName(context, AudioPlayerService::class.java)
        )

        val future = MediaController.Builder(context, sessionToken)
            .setApplicationLooper(Looper.getMainLooper())
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    onControllerDisconnected(controller)
                }
            })
            .buildAsync()

        val releasedWhileBuilding = synchronized(connectionLock) {
            if (isReleased) {
                isConnecting = false
                connectingStartedAtMs = 0L
                true
            } else {
                controllerFuture = future
                false
            }
        }
        if (releasedWhileBuilding) {
            MediaController.releaseFuture(future)
            return
        }

        future.addListener({
            val isStale = synchronized(connectionLock) {
                isReleased || future !== controllerFuture
            }
            if (isStale || future.isCancelled) {
                synchronized(connectionLock) {
                    if (future === controllerFuture) {
                        isConnecting = false
                        connectingStartedAtMs = 0L
                    }
                }
                return@addListener
            }

            try {
                val controller = future.get()
                if (controller == null) {
                    synchronized(connectionLock) {
                        if (future === controllerFuture) {
                            isConnecting = false
                            connectingStartedAtMs = 0L
                        }
                    }
                    return@addListener
                }
                onControllerConnected(controller)
            } catch (_: java.util.concurrent.CancellationException) {
                // Handles ListenableFuture.get() cancellation on main-looper Runnable, not coroutine cancellation.
                synchronized(connectionLock) {
                    if (future === controllerFuture) {
                        isConnecting = false
                        connectingStartedAtMs = 0L
                    }
                }
            } catch (e: Exception) {
                onControllerConnectFailed(e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    internal fun onControllerDisconnected(disconnectedController: MediaController? = null) {
        if (isReleased) return
        val oldFuture = synchronized(connectionLock) {
            val current = mediaController
            if (disconnectedController != null && current != null && current !== disconnectedController) {
                return
            }
            mediaController = null
            isConnecting = false
            connectingStartedAtMs = 0L
            connectionRetryCount = 0
            controllerFuture.also { controllerFuture = null }
        }
        Log.w("MediaManager", "Controller disconnected (foreground=$isAppForeground)")
        restoreStateJob?.cancel()
        restoreStateJob = null
        oldFuture?.let { MediaController.releaseFuture(it) }
        _isPlaying.value = false
        positionJob?.cancel()
        bluetoothDeviceManager.stopTrackingListeningTime()
        if (isAppForeground) {
            initializeController(resetRetryBudget = true)
        }
    }

    internal fun onControllerConnected(controller: MediaController) {
        var paramsGen = 0L
        var shuffleGen = 0L
        var repeatGen = 0L
        var hasPendingParams = false
        var hasPendingPlaylist = false
        synchronized(connectionLock) {
            mediaController = controller
            isConnecting = false
            connectingStartedAtMs = 0L
            connectionRetryCount = 0
            retryJob?.cancel()
            retryJob = null
            paramsGen = playbackParamsGeneration
            shuffleGen = shuffleModeGeneration
            repeatGen = repeatModeGeneration
            hasPendingParams = pendingControllerActions.any { it.key == ACTION_KEY_PLAYBACK_PARAMS }
            hasPendingPlaylist = pendingControllerActions.any { it.key == ACTION_KEY_SET_PLAYLIST }
        }

        // Initialize State
        _isPlaying.value = controller.isPlaying
        _currentPosition.value = controller.currentPosition.coerceAtLeast(0L)
        _shuffleModeEnabled.value = controller.shuffleModeEnabled
        _repeatMode.value = controller.repeatMode
        // Preserve AudioPlayerService's OffloadVolumePolicy preamp attenuation unless the user
        // explicitly attenuated cover-screen volume below unity.
        if (_volume.value < 1f) {
            controller.volume = _volume.value
        }
        updateCurrentQueuePointer(controller)
        _mediaControllerState.tryEmit(Unit)

        setupPlayerListener(controller)
        if (!hasPendingParams) {
            restoreSavedPlaybackParameters(controller, paramsGen)
        }

        if (controller.isPlaying) {
            startPositionTicker()
            bluetoothDeviceManager.startTrackingListeningTime()
        }

        val shouldRestoreQueue =
            controller.mediaItemCount == 0 &&
                !controller.isPlaying &&
                !hasPendingPlaylist &&
                setPlaylistJob?.isActive != true

        if (shouldRestoreQueue) {
            restorePlaybackState(controller, shuffleGen, repeatGen) {
                drainPendingActions(controller)
            }
        } else {
            drainPendingActions(controller)
        }
    }

    internal fun onControllerConnectFailed(e: Exception) {
        val attempt = synchronized(connectionLock) {
            isConnecting = false
            connectingStartedAtMs = 0L
            mediaController = null
            connectionRetryCount + 1
        }
        Log.e("MediaManager", "Controller init failed (Attempt $attempt)", e)

        // Retry initialization with exponential backoff if service was delayed/suspended
        val nextRetryDelay = synchronized(connectionLock) {
            if (connectionRetryCount < MAX_RETRY_ATTEMPTS && !isReleased) {
                connectionRetryCount++
                RETRY_BASE_DELAY_MS * (1 shl (connectionRetryCount - 1))
            } else {
                pendingControllerActions.clear()
                null
            }
        }
        if (nextRetryDelay != null) {
            retryJob?.cancel()
            retryJob = managerScope.launch {
                delay(nextRetryDelay)
                initializeController()
            }
        }
    }

    private fun drainPendingActions(controller: MediaController) {
        val actionsToRun = synchronized(connectionLock) {
            if (pendingControllerActions.isEmpty()) return
            pendingControllerActions.toList().also { pendingControllerActions.clear() }
        }
        actionsToRun.forEach { pending ->
            if (controller.isConnected) {
                pending.action(controller)
            }
        }
    }
    private fun setupPlayerListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    maybeScheduleInfinitePlay(controller.currentMediaItem?.mediaId)
                }
                if (playbackState == Player.STATE_ENDED &&
                    sleepTimerController.state.value.mode == SleepTimerMode.END_OF_QUEUE) {
                    sleepTimerController.cancel()
                    onSleepTimerExpired?.invoke()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
                if (isPlaying) {
                    startPositionTicker()
                    bluetoothDeviceManager.startTrackingListeningTime()
                    maybeStartFlowStateFadeOut(controller)
                    maybeScheduleInfinitePlay(controller.currentMediaItem?.mediaId)
                } else {
                    positionJob?.cancel()
                    bluetoothDeviceManager.stopTrackingListeningTime()
                    // Ensure we never resume from an attenuated crossfade volume.
                    resetFlowStatePipeline(restoreFullVolume = true)
                    // Save position safely to disk only when paused to prevent I/O overload
                    managerScope.launch { playbackPrefs.savePosition(controller.currentPosition) }
                }
            }

            override fun onShuffleModeEnabledChanged(enabled: Boolean) {
                _shuffleModeEnabled.value = enabled
                managerScope.launch { playbackPrefs.saveShuffleMode(enabled) }
            }

            override fun onRepeatModeChanged(mode: Int) {
                _repeatMode.value = mode
                managerScope.launch { playbackPrefs.saveRepeatMode(mode) }
            }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                val previousMediaId = previousPlayingMediaId
                val previousDurationMs = previousPlayingDurationMs
                val previousPositionMs = _currentPosition.value

                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK &&
                    previousMediaId != null &&
                    previousMediaId != item?.mediaId &&
                    previousDurationMs >= 30_000L &&
                    previousPositionMs < com.tigerplayer.engine.playback.RecommendationRanker.EARLY_SKIP_THRESHOLD_MS
                ) {
                    sessionSkippedIds.add(previousMediaId)
                    while (sessionSkippedIds.size > 50) {
                        val first = sessionSkippedIds.firstOrNull() ?: break
                        sessionSkippedIds.remove(first)
                    }
                }
                previousPlayingMediaId = item?.mediaId
                previousPlayingDurationMs = item?.mediaMetadata?.extras
                    ?.getLong(META_DURATION_MS, 0L) ?: 0L

                updateCurrentQueuePointer(controller)
                _currentPosition.value = 0L
                maybeEmitTransitionHaptic()
                flowStateFadeOutJob?.cancel()
                activeFlowStateMediaId = null

                if (pendingFlowStateFadeIn && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    startFlowStateFadeIn(item?.mediaId)
                } else {
                    pendingFlowStateFadeIn = false
                    flowStateFadeInJob?.cancel()
                    controller.volume = _volume.value
                }
                if (sleepTimerController.state.value.mode == SleepTimerMode.END_OF_TRACK &&
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    sleepTimerController.cancel()
                    onSleepTimerExpired?.invoke()
                }

                maybeScheduleInfinitePlay(item?.mediaId)
                saveCurrentState()
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                _playbackSpeed.value = playbackParameters.speed
                _pitch.value = playbackParameters.pitch
                managerScope.launch {
                    playbackPrefs.savePlaybackParameters(playbackParameters.speed, playbackParameters.pitch)
                }
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                updateCurrentQueuePointer(controller)
                _mediaControllerState.tryEmit(Unit)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                _currentPosition.value = newPosition.positionMs
            }
        })
    }

    private fun maybeScheduleInfinitePlay(anchorId: String?, forceRefresh: Boolean = false) {
        if (!_infinitePlayEnabled.value) return
        if (sleepTimerController.state.value.mode == SleepTimerMode.END_OF_QUEUE) return

        val controller = mediaController ?: return
        if (controller.repeatMode != Player.REPEAT_MODE_OFF) return

        val currentIndex = controller.currentMediaItemIndex
        if (currentIndex < 0 || controller.mediaItemCount == 0) return

        val remaining = (controller.mediaItemCount - currentIndex - 1).coerceAtLeast(0)
        if (!forceRefresh && remaining > infiniteLookAhead) return

        val resolvedAnchorId = anchorId ?: controller.currentMediaItem?.mediaId ?: return
        if (!forceRefresh && infinitePlayJob?.isActive == true && resolvedAnchorId == lastInfiniteAnchorId) return
        lastInfiniteAnchorId = resolvedAnchorId

        val queueSnapshotTracks = (0 until controller.mediaItemCount)
            .map { mediaItemToAudioTrack(controller.getMediaItemAt(it)) }
        val existingQueueIds = queueSnapshotTracks.mapTo(HashSet()) { it.id }
        val fallbackAnchorTrack = queueSnapshotTracks.getOrNull(currentIndex)
        val skippedSnapshot = HashSet(sessionSkippedIds)

        infinitePlayJob?.cancel()
        infinitePlayJob = managerScope.launch(Dispatchers.IO) {
            val catalogSnapshot = audioRepository
                .getCachedLocalTracks()
                .firstOrNull()
                .orEmpty()

            val currentTrack = catalogSnapshot.firstOrNull { it.id == resolvedAnchorId }
                ?: fallbackAnchorTrack
                ?: return@launch

            val seedTracks = com.tigerplayer.engine.playback.RecommendationRanker.selectSeedTracks(
                queue = queueSnapshotTracks,
                currentIndex = currentIndex,
                maxSeeds = 3
            )

            val recommendations = mediaDataRepository.getInfinitePlayRecommendations(
                anchorTrack = currentTrack,
                limit = infiniteBatchSize,
                seedTracks = seedTracks,
                catalogSnapshot = catalogSnapshot,
                excludedIds = existingQueueIds,
                sessionSkippedIds = skippedSnapshot
            )

            if (recommendations.isEmpty()) return@launch

            withContext(Dispatchers.Main) {
                if (!_infinitePlayEnabled.value) return@withContext
                if (sleepTimerController.state.value.mode == SleepTimerMode.END_OF_QUEUE) return@withContext
                val activeController = mediaController ?: return@withContext
                if (activeController.repeatMode != Player.REPEAT_MODE_OFF) return@withContext

                val liveIds = (0 until activeController.mediaItemCount)
                    .map { activeController.getMediaItemAt(it).mediaId }
                    .toHashSet()

                val newItems = recommendations
                    .filterNot { liveIds.contains(it.id) }
                    .map { createMediaItem(it.copy(isAutoQueued = true)) }

                if (newItems.isNotEmpty()) {
                    activeController.addMediaItems(newItems)
                    _mediaControllerState.tryEmit(Unit)
                    saveCurrentState()
                }
            }
        }
    }

    // Ticks smoothly for the UI slider, but no longer abuses SharedPreferences
// Ticks smoothly for the UI slider, and persists position periodically so
// process death mid-playback doesn't lose the resume point (issue #55).
    private fun startPositionTicker() {
        positionJob?.cancel()
        if (!isAppForeground) {
            positionJob = null
            return
        }
        positionJob = managerScope.launch {
            var elapsedSinceSave = 0L
            while (isActive) {
                mediaController?.let { controller ->
                    _currentPosition.value = controller.currentPosition

                    val duration = controller.duration
                    if (duration != C.TIME_UNSET && duration > 0) {
                        val remaining = duration - controller.currentPosition
                        if (remaining < 20_000L) {
                            maybeStartFlowStateFadeOut(controller)
                        }
                    }

                    elapsedSinceSave += TICK_INTERVAL_MS
                    if (elapsedSinceSave >= POSITION_SAVE_INTERVAL_MS) {
                        elapsedSinceSave = 0L
                        // Throttled write; do not persist on every tick.
                        managerScope.launch { playbackPrefs.savePosition(controller.currentPosition) }
                    }
                }
                delay(TICK_INTERVAL_MS.milliseconds)
            }
        }
    }


    private fun maybeStartFlowStateFadeOut(controller: MediaController) {
        if (!flowStateEnabled || !gaplessPlaybackEnabled) return
        if (!controller.isPlaying || controller.playbackState != Player.STATE_READY) return
        if (controller.mediaItemCount <= 1) return

        val currentIndex = controller.currentMediaItemIndex
        if (currentIndex < 0 || currentIndex >= controller.mediaItemCount - 1) return

        val durationMs = controller.duration
        if (durationMs == C.TIME_UNSET || durationMs <= 0L) return

        val remainingMs = durationMs - controller.currentPosition
        if (remainingMs > flowStateWindowMs || remainingMs <= 0L) return

        val mediaId = controller.currentMediaItem?.mediaId ?: return

        // AUDIOPHILE DECISION: Disable True Overlap Crossfade via MediaPlayer.
        // It bypasses the High-Resolution DSP chain and compromises bit-depth during transitions.
        // Standard Media3 gapless transitions are preserved for bit-perfect timing.
        /*
        if (flowStateTrueOverlap) {
            val overlapStarted = maybeStartTrueOverlapCrossfade(controller, mediaId, remainingMs)
            if (overlapStarted) return
        }
        */

        if (flowStateFadeOutJob?.isActive == true && activeFlowStateMediaId == mediaId) return

        startFlowStateFadeOut(controller, mediaId, remainingMs)
    }

    private fun startFlowStateFadeOut(controller: MediaController, mediaId: String, remainingMs: Long) {
        flowStateFadeInJob?.cancel()
        flowStateFadeOutJob?.cancel()

        activeFlowStateMediaId = mediaId
        pendingFlowStateFadeIn = true

        val targetVolume = _volume.value
        val startVolume = controller.volume.coerceIn(0f, targetVolume)
        flowStateRestoreVolume = startVolume
        val fadeVolume = startVolume * FLOW_STATE_MIN_VOLUME
        val fadeDurationMs = remainingMs.coerceIn(1_400L, flowStateWindowMs)
        val steps = (fadeDurationMs / FLOW_STATE_STEP_MS).coerceAtLeast(1L).toInt()

        flowStateFadeOutJob = managerScope.launch {
            for (step in 1..steps) {
                val activeController = mediaController ?: return@launch
                if (!activeController.isPlaying || activeController.currentMediaItem?.mediaId != mediaId) return@launch

                val t = step.toFloat() / steps.toFloat()
                val smooth = t * t * (3f - (2f * t))
                val volume = lerp(startVolume, fadeVolume, smooth)
                activeController.volume = volume
                delay(FLOW_STATE_STEP_MS.milliseconds)
            }

            mediaController?.takeIf { it.currentMediaItem?.mediaId == mediaId }?.let {
                it.volume = fadeVolume
            }
        }
    }

    private fun startFlowStateFadeIn(mediaId: String?) {
        val targetId = mediaId ?: return
        if (!flowStateEnabled) return

        flowStateFadeInJob?.cancel()
        flowStateFadeInJob = managerScope.launch {
            val controller = mediaController ?: return@launch
            val targetVolume = (flowStateRestoreVolume ?: _volume.value).coerceIn(0f, _volume.value)
            val startVolume = controller.volume.coerceIn(0f, targetVolume)
            val steps = (FLOW_STATE_FADE_IN_MS / FLOW_STATE_STEP_MS).coerceAtLeast(1L).toInt()

            for (step in 1..steps) {
                val activeController = mediaController ?: return@launch
                if (activeController.currentMediaItem?.mediaId != targetId) return@launch

                val t = step.toFloat() / steps.toFloat()
                val smooth = 1f - ((1f - t) * (1f - t))
                val volume = lerp(startVolume, targetVolume, smooth)
                activeController.volume = volume
                delay(FLOW_STATE_STEP_MS.milliseconds)
            }

            mediaController?.takeIf { it.currentMediaItem?.mediaId == targetId }?.let {
                it.volume = targetVolume
            }
            flowStateRestoreVolume = null
            pendingFlowStateFadeIn = false
        }
    }

    private fun registerAudioRouteReceiver() {
        if (isRouteReceiverRegistered) return

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
        }

        // Android 14+ requires an explicit export flag for a context-registered receiver of
        // non-system broadcasts, or registration throws SecurityException (issue #48). Neither of
        // these broadcasts needs to be visible to other apps.
        runCatching {
            ContextCompat.registerReceiver(
                context, audioRouteReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isRouteReceiverRegistered = true
            routeReceiverRegisteredAtMs = SystemClock.elapsedRealtime()
            lastRouteActionHandledAt.clear()
        }.onFailure {
            Log.w("MediaManager", "Failed to register audio route receiver: ${it.message}")
        }
    }

    private fun unregisterAudioRouteReceiver() {
        if (!isRouteReceiverRegistered) return

        runCatching {
            context.unregisterReceiver(audioRouteReceiver)
        }.onFailure {
            Log.w("MediaManager", "Failed to unregister audio route receiver: ${it.message}")
        }
        isRouteReceiverRegistered = false
        routeReceiverRegisteredAtMs = 0L
        lastRouteActionHandledAt.clear()
    }

    internal fun maybeResumeOnRouteConnect(route: String) {
        withActiveController(
            coalesceKey = ACTION_KEY_ROUTE_RESUME,
            supersededByPlaylistReplace = true
        ) { controller ->
            if (controller.isPlaying || controller.mediaItemCount == 0) return@withActiveController
            if (controller.playbackState == Player.STATE_IDLE || controller.playbackState == Player.STATE_ENDED) {
                controller.prepare()
            }
            controller.play()
            if (BuildConfig.DEBUG) {
                Log.d("MediaManager", "Auto-resumed playback on $route route connection")
            }
        }
    }

    private fun maybeEmitTransitionHaptic() {
        if (!audioReactiveHapticsEnabled) return

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
                vibrator?.let(::emitShortHaptic)
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.let(::emitShortHaptic)
            }
        }
    }

    private fun emitShortHaptic(vibrator: Vibrator) {
        if (!vibrator.hasVibrator()) return

        vibrator.vibrate(VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun resetFlowStatePipeline(restoreFullVolume: Boolean) {
        val hadActiveFade = flowStateFadeOutJob != null || flowStateFadeInJob != null || pendingFlowStateFadeIn
        val restoreVolume = flowStateRestoreVolume ?: _volume.value
        flowStateFadeOutJob?.cancel()
        flowStateFadeInJob?.cancel()

        flowStateFadeOutJob = null
        flowStateFadeInJob = null

        activeFlowStateMediaId = null
        pendingFlowStateFadeIn = false
        flowStateRestoreVolume = null

        if (restoreFullVolume && hadActiveFade) {
            mediaController?.volume = restoreVolume.coerceIn(0f, _volume.value)
        }
    }

    private fun lerp(start: Float, end: Float, t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return start + (end - start) * clamped
    }

    private fun getCurrentQueue(): List<MediaItem> {
        val controller = mediaController ?: return emptyList()
        return List(controller.mediaItemCount) { controller.getMediaItemAt(it) }
    }

    private val queueTracksFlow: Flow<List<AudioTrack>> = mediaControllerState
        .onStart { emit(Unit) }
        .map { getCurrentQueue() }
        .map { items ->
            withContext(Dispatchers.Default) {
                items.map { mediaItemToAudioTrack(it) }
            }
        }
        .distinctUntilChanged()
        .shareIn(managerScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    fun getQueueFlow(): Flow<List<AudioTrack>> {
        return getQueueSnapshotFlow().map { it.tracks }
    }

    fun getQueueSnapshotFlow(): Flow<QueueSnapshot> {
        return combine(
            queueTracksFlow,
            currentMediaItemIndex
        ) { queue, currentIndex ->
            val safeIndex = if (currentIndex in queue.indices) currentIndex else -1
            QueueSnapshot(tracks = queue, currentIndex = safeIndex)
        }.distinctUntilChanged()
    }

    fun getQueueTracks(): List<AudioTrack> {
        val controller = mediaController ?: return emptyList()
        return List(controller.mediaItemCount) { index ->
            mediaItemToAudioTrack(controller.getMediaItemAt(index))
        }
    }


    fun getUpcomingTracksPreview(isShuffleEnabled: Boolean): List<AudioTrack> {
        val controller = mediaController ?: return emptyList()
        val queue = getQueueTracks()
        if (queue.isEmpty()) return emptyList()

        if (controller.currentTimeline.windowCount == 0) {
            val currentIndex = controller.currentMediaItemIndex
            if (currentIndex == C.INDEX_UNSET) return queue
            return queue.drop((currentIndex + 1).coerceAtMost(queue.size))
        }

        val upcoming = mutableListOf<AudioTrack>()
        var loopIndex = controller.nextMediaItemIndex
        var itemsAdded = 0
        val maxItems = controller.mediaItemCount - 1

        while (loopIndex != C.INDEX_UNSET && itemsAdded < maxItems) {
            upcoming.add(mediaItemToAudioTrack(controller.getMediaItemAt(loopIndex)))
            loopIndex = controller.currentTimeline.getNextWindowIndex(
                loopIndex,
                Player.REPEAT_MODE_OFF,
                isShuffleEnabled
            )
            itemsAdded++
        }
        return upcoming
    }

    fun mediaItemToAudioTrack(mediaItem: MediaItem): AudioTrack =
        MediaItemConverter.toAudioTrack(mediaItem)

    fun createMediaItem(track: AudioTrack): MediaItem =
        MediaItemConverter.toMediaItem(track)

    private fun buildQueueMetadataExtras(track: AudioTrack): Bundle =
        MediaItemConverter.buildMetadataExtras(track)

    fun setPlaylistAndPlay(tracks: List<AudioTrack>, startIndex: Int = 0) {
        setPlaylistJob?.cancel()
        infinitePlayJob?.cancel()
        val replaceGen = synchronized(connectionLock) {
            pendingControllerActions.removeAll { it.supersededByPlaylistReplace }
            ++playlistReplaceGeneration
        }
        setPlaylistJob = managerScope.launch {
            val mediaItems = withContext(Dispatchers.Default) {
                tracks.map { createMediaItem(it) }
            }
            withActiveController(
                coalesceKey = ACTION_KEY_SET_PLAYLIST,
                supersededByPlaylistReplace = true,
                expectedPlaylistGeneration = replaceGen
            ) { activeController ->
                resetFlowStatePipeline(restoreFullVolume = true)

                activeController.setMediaItems(mediaItems, startIndex, C.TIME_UNSET)
                activeController.prepare()
                activeController.play()

                updateCurrentQueuePointer(activeController)
                _mediaControllerState.tryEmit(Unit)
                saveCurrentState()
            }
        }
    }

    fun removeFromQueueAt(index: Int) {
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            if (index !in 0 until controller.mediaItemCount) return@withActiveController

            controller.removeMediaItem(index)
            updateCurrentQueuePointer(controller)
            _mediaControllerState.tryEmit(Unit)
            saveCurrentState()
        }
    }

    fun clearQueue() {
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            if (controller.mediaItemCount == 0) return@withActiveController

            controller.clearMediaItems()
            updateCurrentQueuePointer(controller)
            _mediaControllerState.tryEmit(Unit)
            saveCurrentState()
        }
    }

    fun playNext(track: AudioTrack) {
        playNextBatch(listOf(track))
    }

    /**
     * Atomically inserts [tracks] immediately after the current media item, preserving their order.
     * User-queued items are always marked with isAutoQueued = false.
     */
    fun playNextBatch(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return
        val replaceGen = synchronized(connectionLock) { playlistReplaceGeneration }
        val job = managerScope.launch {
            val mediaItems = withContext(Dispatchers.Default) {
                tracks.map { createMediaItem(it.copy(isAutoQueued = false)) }
            }
            withActiveController(
                supersededByPlaylistReplace = true,
                expectedPlaylistGeneration = replaceGen
            ) { controller ->
                if (controller.mediaItemCount == 0) {
                    controller.setMediaItems(mediaItems, 0, C.TIME_UNSET)
                    controller.prepare()
                    controller.play()
                } else {
                    val insertIndex = (controller.currentMediaItemIndex + 1)
                        .coerceIn(0, controller.mediaItemCount)
                    controller.addMediaItems(insertIndex, mediaItems)
                }
                updateCurrentQueuePointer(controller)
                _mediaControllerState.tryEmit(Unit)
                saveCurrentState()
            }
        }
        pendingQueueJobs.add(job)
        job.invokeOnCompletion { pendingQueueJobs.remove(job) }
    }

    fun addToQueue(track: AudioTrack) {
        addBatchToQueue(listOf(track))
    }

    /**
     * Atomically appends [tracks] to the end of the user-owned portion of the queue
     * (immediately before any auto-queued recommendations).
     */
    fun addBatchToQueue(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return
        val replaceGen = synchronized(connectionLock) { playlistReplaceGeneration }
        val job = managerScope.launch {
            val mediaItems = withContext(Dispatchers.Default) {
                tracks.map { createMediaItem(it.copy(isAutoQueued = false)) }
            }
            withActiveController(
                supersededByPlaylistReplace = true,
                expectedPlaylistGeneration = replaceGen
            ) { controller ->
                if (controller.mediaItemCount == 0) {
                    controller.setMediaItems(mediaItems, 0, C.TIME_UNSET)
                    controller.prepare()
                    controller.play()
                } else {
                    val autoQueuedFlags = List(controller.mediaItemCount) { index ->
                        controller.getMediaItemAt(index).mediaMetadata.extras
                            ?.getBoolean(META_IS_AUTO_QUEUED, false) == true
                    }
                    val insertIndex = com.tigerplayer.engine.playback.PlaybackQueuePolicy
                        .findUserQueueInsertIndex(
                            isAutoQueuedFlags = autoQueuedFlags,
                            currentIndex = controller.currentMediaItemIndex
                        )
                    controller.addMediaItems(insertIndex, mediaItems)
                }
                updateCurrentQueuePointer(controller)
                _mediaControllerState.tryEmit(Unit)
                saveCurrentState()
            }
        }
        pendingQueueJobs.add(job)
        job.invokeOnCompletion { pendingQueueJobs.remove(job) }
    }

    /**
     * Replaces only the currently playing queue node in place and starts playing it,
     * preserving all preexisting queue items before and after the current index.
     */
    fun replaceCurrentAndPlay(track: AudioTrack) {
        val normalizedTrack = track.copy(isAutoQueued = false)
        val newItem = createMediaItem(normalizedTrack)
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            resetFlowStatePipeline(restoreFullVolume = true)
            if (controller.mediaItemCount == 0) {
                controller.setMediaItem(newItem)
                controller.prepare()
                controller.play()
            } else {
                val currentIndex = controller.currentMediaItemIndex
                    .coerceIn(0, controller.mediaItemCount - 1)
                controller.replaceMediaItem(currentIndex, newItem)
                controller.seekTo(currentIndex, 0L)
                controller.prepare()
                controller.play()
            }
            _currentPosition.value = 0L
            updateCurrentQueuePointer(controller)
            _mediaControllerState.tryEmit(Unit)
            saveCurrentState()
        }
    }

    /**
     * Promotes an auto-queued item at [index] into the user-owned queue by clearing
     * [META_IS_AUTO_QUEUED] and moving it immediately before any remaining autoplay tail.
     */
    fun promoteAutoQueuedItem(index: Int) {
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            if (index !in 0 until controller.mediaItemCount) return@withActiveController
            val existingItem = controller.getMediaItemAt(index)
            val isAutoQueued = existingItem.mediaMetadata.extras
                ?.getBoolean(META_IS_AUTO_QUEUED, false) == true
            if (!isAutoQueued) return@withActiveController

            val promotedTrack = mediaItemToAudioTrack(existingItem).copy(isAutoQueued = false)
            val promotedItem = createMediaItem(promotedTrack)

            val flags = List(controller.mediaItemCount) { idx ->
                controller.getMediaItemAt(idx).mediaMetadata.extras
                    ?.getBoolean(META_IS_AUTO_QUEUED, false) == true
            }
            val targetIndex = com.tigerplayer.engine.playback.PlaybackQueuePolicy
                .findUserQueueInsertIndex(flags, controller.currentMediaItemIndex)

            controller.replaceMediaItem(index, promotedItem)
            if (index > targetIndex) {
                controller.moveMediaItem(index, targetIndex)
            }
            updateCurrentQueuePointer(controller)
            _mediaControllerState.tryEmit(Unit)
            saveCurrentState()
        }
    }

    /** Removes all upcoming auto-queued recommendation items without touching user-queued items. */
    fun clearAutoplay() {
        infinitePlayJob?.cancel()
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            val currentIndex = controller.currentMediaItemIndex
            var removedAny = false
            for (index in (controller.mediaItemCount - 1) downTo (currentIndex + 1).coerceAtLeast(0)) {
                val isAuto = controller.getMediaItemAt(index).mediaMetadata.extras
                    ?.getBoolean(META_IS_AUTO_QUEUED, false) == true
                if (isAuto) {
                    controller.removeMediaItem(index)
                    removedAny = true
                }
            }
            if (removedAny) {
                updateCurrentQueuePointer(controller)
                _mediaControllerState.tryEmit(Unit)
                saveCurrentState()
            }
        }
    }

    /** Clears existing upcoming autoplay items and regenerates recommendations from current seeds. */
    fun refreshAutoplay() {
        infinitePlayJob?.cancel()
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            val currentIndex = controller.currentMediaItemIndex
            for (index in (controller.mediaItemCount - 1) downTo (currentIndex + 1).coerceAtLeast(0)) {
                val isAuto = controller.getMediaItemAt(index).mediaMetadata.extras
                    ?.getBoolean(META_IS_AUTO_QUEUED, false) == true
                if (isAuto) {
                    controller.removeMediaItem(index)
                }
            }
            updateCurrentQueuePointer(controller)
            _mediaControllerState.tryEmit(Unit)
            saveCurrentState()
            if (_infinitePlayEnabled.value) {
                maybeScheduleInfinitePlay(controller.currentMediaItem?.mediaId, forceRefresh = true)
            }
        }
    }

    /** Toggles Autoplay Radio and persists the choice in [SettingsDataStore]. */
    fun setInfinitePlayEnabled(enabled: Boolean) {
        _infinitePlayEnabled.value = enabled
        managerScope.launch {
            settingsDataStore.setInfinitePlayEnabled(enabled)
        }
        if (!enabled) {
            infinitePlayJob?.cancel()
        } else {
            maybeScheduleInfinitePlay(mediaController?.currentMediaItem?.mediaId)
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            if (fromIndex in 0 until controller.mediaItemCount && toIndex in 0 until controller.mediaItemCount) {
                controller.moveMediaItem(fromIndex, toIndex)
                updateCurrentQueuePointer(controller)
                _mediaControllerState.tryEmit(Unit)
                saveCurrentState()
            }
        }
    }

    private fun updateCurrentQueuePointer(controller: MediaController) {
        _currentMediaId.value = controller.currentMediaItem?.mediaId ?: ""
        _currentMediaItemIndex.value = controller.currentMediaItemIndex
    }

    fun playQueueItem(index: Int) {
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            if (index in 0 until controller.mediaItemCount) {
                controller.seekTo(index, C.TIME_UNSET)
                controller.play()
            }
        }
    }

    private fun saveCurrentState() {
        saveStateJob?.cancel()
        saveStateJob = managerScope.launch {
            // Coalesce back-to-back queue mutations (e.g. setPlaylistAndPlay + onMediaItemTransition).
            delay(150L.milliseconds)
            val controller = mediaController ?: return@launch
            if (controller.mediaItemCount == 0) {
                playbackPrefs.clearPlaybackState()
                return@launch
            }

            val queue = getCurrentQueue()
            val currentMediaId = controller.currentMediaItem?.mediaId
            val currentPosition = controller.currentPosition

            val (queueIds, queueSnapshot) = withContext(Dispatchers.Default) {
                queue.map { it.mediaId } to serializeQueueSnapshot(queue)
            }

            playbackPrefs.savePlaybackState(
                currentMediaId,
                currentPosition,
                queueIds,
                queueIds, // We no longer need to maintain separate 'original' lists for custom shuffle
                queueSnapshot = queueSnapshot
            )
        }
    }

    private fun serializeQueueSnapshot(queue: List<MediaItem>): String {
        return queue.joinToString(QUEUE_ITEM_SEPARATOR) { item ->
            val metadata = item.mediaMetadata
            val extras = metadata.extras
            listOf(
                Uri.encode(item.mediaId),
                Uri.encode(item.localConfiguration?.uri?.toString().orEmpty()),
                Uri.encode(metadata.title?.toString().orEmpty()),
                Uri.encode(metadata.artist?.toString().orEmpty()),
                Uri.encode(metadata.albumTitle?.toString().orEmpty()),
                Uri.encode(metadata.artworkUri?.toString().orEmpty()),
                Uri.encode((extras?.getBoolean(META_IS_LOCAL, false) ?: false).toString()),
                Uri.encode((extras?.getBoolean(META_IS_REMOTE, false) ?: false).toString()),
                Uri.encode((extras?.getLong(META_DURATION_MS, 0L) ?: 0L).toString()),
                Uri.encode(extras?.getString(META_MIME_TYPE).orEmpty()),
                Uri.encode((extras?.getInt(META_BITRATE, 0) ?: 0).toString()),
                Uri.encode((extras?.getInt(META_SAMPLE_RATE, 0) ?: 0).toString()),
                Uri.encode((extras?.getInt(META_TRACK_NUMBER, 0) ?: 0).toString()),
                Uri.encode(extras?.getString(META_SERVER_PATH).orEmpty()),
                Uri.encode(extras?.getString(META_YEAR).orEmpty()),
                Uri.encode((extras?.getLong(META_DATE_ADDED, 0L) ?: 0L).toString()),
                Uri.encode((extras?.getBoolean(META_IS_LIKED, false) ?: false).toString()),
                Uri.encode(extras?.getString(META_PATH).orEmpty()),
                Uri.encode(if (extras?.containsKey(META_REPLAYGAIN_TRACK_DB) == true) extras.getDouble(META_REPLAYGAIN_TRACK_DB).toString() else ""),
                Uri.encode(if (extras?.containsKey(META_REPLAYGAIN_ALBUM_DB) == true) extras.getDouble(META_REPLAYGAIN_ALBUM_DB).toString() else ""),
                Uri.encode(if (extras?.containsKey(META_REPLAYGAIN_TRACK_PEAK) == true) extras.getDouble(META_REPLAYGAIN_TRACK_PEAK).toString() else ""),
                Uri.encode(if (extras?.containsKey(META_REPLAYGAIN_ALBUM_PEAK) == true) extras.getDouble(META_REPLAYGAIN_ALBUM_PEAK).toString() else ""),
                Uri.encode((extras?.getBoolean(META_IS_AUTO_QUEUED, false) ?: false).toString())
            ).joinToString(QUEUE_FIELD_SEPARATOR)
        }
    }

    private fun deserializeQueueSnapshot(snapshot: String?): List<AudioTrack> {
        if (snapshot.isNullOrBlank()) return emptyList()

        return snapshot.split(QUEUE_ITEM_SEPARATOR)
            .filter { it.isNotBlank() }
            .mapNotNull { encodedItem ->
                val fields = encodedItem.split(QUEUE_FIELD_SEPARATOR)
                if (fields.size < 6) return@mapNotNull null

                val id = Uri.decode(fields[0]).orEmpty()
                if (id.isBlank()) return@mapNotNull null

                val uriString = Uri.decode(fields[1]).orEmpty()
                val title = Uri.decode(fields[2]).orEmpty().ifBlank { "Unknown" }
                val artist = Uri.decode(fields[3]).orEmpty().ifBlank { "Unknown Artist" }
                val album = Uri.decode(fields[4]).orEmpty().ifBlank { "Unknown Album" }
                val artworkString = Uri.decode(fields[5]).orEmpty()
                val isLocal = fields.getOrNull(6)?.let(Uri::decode)?.toBooleanStrictOrNull() ?: false
                val isRemote = fields.getOrNull(7)?.let(Uri::decode)?.toBooleanStrictOrNull()
                    ?: uriString.isNotBlank()
                val durationMs = fields.getOrNull(8)?.let(Uri::decode)?.toLongOrNull() ?: 0L
                val mimeType = fields.getOrNull(9)?.let(Uri::decode).orEmpty().ifBlank { "audio/unknown" }
                val bitrate = fields.getOrNull(10)?.let(Uri::decode)?.toIntOrNull() ?: 0
                val sampleRate = fields.getOrNull(11)?.let(Uri::decode)?.toIntOrNull() ?: 0
                val trackNumber = fields.getOrNull(12)?.let(Uri::decode)?.toIntOrNull() ?: 0
                val serverPath = fields.getOrNull(13)?.let(Uri::decode)?.ifBlank { null }
                val year = fields.getOrNull(14)?.let(Uri::decode)?.ifBlank { null }
                val dateAdded = fields.getOrNull(15)?.let(Uri::decode)?.toLongOrNull() ?: 0L
                val isLiked = fields.getOrNull(16)?.let(Uri::decode)?.toBooleanStrictOrNull() ?: false
                val path = fields.getOrNull(17)?.let(Uri::decode)?.ifBlank { null }
                val replayGainTrackDb = fields.getOrNull(18)?.let(Uri::decode)?.toDoubleOrNull()
                val replayGainAlbumDb = fields.getOrNull(19)?.let(Uri::decode)?.toDoubleOrNull()
                val replayGainTrackPeak = fields.getOrNull(20)?.let(Uri::decode)?.toDoubleOrNull()
                val replayGainAlbumPeak = fields.getOrNull(21)?.let(Uri::decode)?.toDoubleOrNull()
                val isAutoQueued = fields.getOrNull(22)?.let(Uri::decode)?.toBooleanStrictOrNull() ?: false

                AudioTrack(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    uri = uriString.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: Uri.EMPTY,
                    artworkUri = artworkString.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: Uri.EMPTY,
                    durationMs = durationMs,
                    mimeType = mimeType,
                    isLocal = isLocal,
                    isRemote = isRemote,
                    bitrate = bitrate,
                    sampleRate = sampleRate,
                    trackNumber = trackNumber,
                    serverPath = serverPath,
                    year = year,
                    dateAdded = dateAdded,
                    isLiked = isLiked,
                    path = path,
                    replayGainTrackDb = replayGainTrackDb,
                    replayGainAlbumDb = replayGainAlbumDb,
                    replayGainTrackPeak = replayGainTrackPeak,
                    replayGainAlbumPeak = replayGainAlbumPeak,
                    isAutoQueued = isAutoQueued
                )
            }
    }


    private fun shouldAbortRestore(controller: MediaController): Boolean {
        val hasPendingPlaylist = synchronized(connectionLock) {
            pendingControllerActions.any { it.key == ACTION_KEY_SET_PLAYLIST }
        }
        return isReleased ||
            mediaController !== controller ||
            !controller.isConnected ||
            controller.mediaItemCount > 0 ||
            controller.isPlaying ||
            hasPendingPlaylist ||
            setPlaylistJob?.isActive == true
    }

    private fun restorePlaybackState(
        controller: MediaController,
        expectedShuffleGen: Long = shuffleModeGeneration,
        expectedRepeatGen: Long = repeatModeGeneration,
        onFinished: () -> Unit = {}
    ) {
        if (shouldAbortRestore(controller)) {
            onFinished()
            return
        }
        restoreStateJob?.cancel()
        restoreStateJob = managerScope.launch {
            try {
                restorePlaybackStateInternal(controller, expectedShuffleGen, expectedRepeatGen)
            } finally {
                if (isActive && !isReleased && mediaController === controller && controller.isConnected) {
                    onFinished()
                }
            }
        }
    }

    private suspend fun restorePlaybackStateInternal(
        controller: MediaController,
        expectedShuffleGen: Long,
        expectedRepeatGen: Long
    ) {
        if (shouldAbortRestore(controller)) return

        val lastId = playbackPrefs.lastTrackId.firstOrNull()
        val lastPos = playbackPrefs.lastPosition.firstOrNull() ?: 0L
        val queueIds = playbackPrefs.lastQueueIds.firstOrNull() ?: emptyList()
        val queueSnapshot = playbackPrefs.lastQueueSnapshot.firstOrNull()
        val savedShuffle = playbackPrefs.shuffleMode.firstOrNull() ?: false
        val savedRepeat = playbackPrefs.repeatMode.firstOrNull() ?: Player.REPEAT_MODE_OFF

        if (queueIds.isEmpty()) {
            if (shouldAbortRestore(controller)) return
            playbackPrefs.clearPlaybackState()
            return
        }

        val allTracks = audioRepository.getCachedLocalTracks().firstOrNull() ?: emptyList()
        val snapshotTracks = deserializeQueueSnapshot(queueSnapshot)

        // Prefer snapshot ordering/data for mixed-source queues, enrich with local tracks when available.
        val restored = withContext(Dispatchers.Default) {
            val trackMap = allTracks.associateBy { it.id }
            queueIds.mapIndexedNotNull { index, id ->
                val snapshotTrack = snapshotTracks.getOrNull(index)?.takeIf { it.id == id }
                val localTrack = trackMap[id]

                when {
                    localTrack != null -> localTrack
                    snapshotTrack != null -> snapshotTrack
                    else -> null
                }
            }
        }

        if (restored.isEmpty()) {
            if (shouldAbortRestore(controller)) return
            playbackPrefs.clearPlaybackState()
            return
        }

        // Re-check after async disk/DB reads so we never clobber a queue set in the meantime.
        if (shouldAbortRestore(controller)) return

        val startIndex = lastId?.let { id ->
            restored.indexOfFirst { it.id == id }.coerceAtLeast(0)
        } ?: 0

        controller.setMediaItems(restored.map { createMediaItem(it) }, startIndex, lastPos)
        if (shuffleModeGeneration == expectedShuffleGen) {
            controller.shuffleModeEnabled = savedShuffle
        }
        if (repeatModeGeneration == expectedRepeatGen) {
            controller.repeatMode = savedRepeat
        }
        controller.prepare()

        updateCurrentQueuePointer(controller)
        _currentPosition.value = lastPos.coerceAtLeast(0L)
        _mediaControllerState.tryEmit(Unit)
    }

    // --- SAFE SHUFFLE & REPEAT ---

    fun toggleShuffleMode() {
        synchronized(connectionLock) {
            shuffleModeGeneration++
        }
        // Let ExoPlayer handle the shuffle natively.
        // DO NOT manipulate the queue array, ExoPlayer manages this via an internal Index mapping.
        withActiveController {
            it.shuffleModeEnabled = !it.shuffleModeEnabled
        }
    }

    fun toggleRepeatMode() {
        synchronized(connectionLock) {
            repeatModeGeneration++
        }
        withActiveController {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun setShuffleModeEnabled(enabled: Boolean) {
        synchronized(connectionLock) {
            shuffleModeGeneration++
        }
        withActiveController(
            coalesceKey = ACTION_KEY_SHUFFLE_MODE,
            supersededByPlaylistReplace = false
        ) {
            if (it.shuffleModeEnabled != enabled) {
                it.shuffleModeEnabled = enabled
            }
        }
    }

    fun setRepeatMode(repeatMode: Int) {
        synchronized(connectionLock) {
            repeatModeGeneration++
        }
        withActiveController(
            coalesceKey = ACTION_KEY_REPEAT_MODE,
            supersededByPlaylistReplace = false
        ) {
            if (it.repeatMode != repeatMode) {
                it.repeatMode = repeatMode
            }
        }
    }

    // --- PLAYBACK CONTROLS ---

    fun resume(fallbackTrack: AudioTrack? = null) {
        withActiveController(
            coalesceKey = ACTION_KEY_PLAY_PAUSE,
            supersededByPlaylistReplace = true
        ) { controller ->
            if (controller.mediaItemCount == 0 && fallbackTrack != null) {
                controller.setMediaItem(createMediaItem(fallbackTrack))
                controller.prepare()
            } else if (controller.playbackState == Player.STATE_IDLE || controller.playbackState == Player.STATE_ENDED) {
                controller.prepare()
            }
            controller.play()
        }
    }

    fun setVolume(volume: Float) {
        val safeVolume = volume.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        if (safeVolume == _volume.value) return

        _volume.value = safeVolume
        flowStateFadeOutJob?.cancel()
        flowStateFadeInJob?.cancel()
        fadeOutAndPauseJob?.cancel()
        flowStateFadeOutJob = null
        flowStateFadeInJob = null
        fadeOutAndPauseJob = null
        activeFlowStateMediaId = null
        pendingFlowStateFadeIn = false
        mediaController?.volume = safeVolume
    }

    fun pause() = withActiveController(
        coalesceKey = ACTION_KEY_PLAY_PAUSE,
        supersededByPlaylistReplace = true
    ) { it.pause() }
    fun seekTo(pos: Long) {
        _currentPosition.value = pos
        withActiveController(
            coalesceKey = ACTION_KEY_SEEK_TO,
            supersededByPlaylistReplace = true
        ) { it.seekTo(pos) }
    }
    fun skipToNext() {
        resetFlowStatePipeline(restoreFullVolume = true)
        withActiveController(supersededByPlaylistReplace = true) {
            it.seekToNextMediaItem()
            updateCurrentQueuePointer(it)
            _isPlaying.value = it.isPlaying
        }
    }

    fun skipToPrevious() {
        resetFlowStatePipeline(restoreFullVolume = true)
        withActiveController(supersededByPlaylistReplace = true) { controller ->
            if (controller.mediaItemCount == 0) return@withActiveController
            val shouldRestart = com.tigerplayer.engine.playback.PlaybackQueuePolicy
                .shouldRestartCurrentTrack(
                    positionMs = controller.currentPosition,
                    hasPrevious = controller.hasPreviousMediaItem()
                )
            if (shouldRestart) {
                controller.seekTo(0L)
                _currentPosition.value = 0L
            } else {
                controller.seekToPreviousMediaItem()
            }
            updateCurrentQueuePointer(controller)
            _isPlaying.value = controller.isPlaying
        }
    }

    fun sendCustomCommand(command: SessionCommand, args: Bundle = Bundle.EMPTY) {
        withActiveController(coalesceKey = "custom:${command.commandCode}:${command.customAction}") { controller ->
            controller.sendCustomCommand(command, args)
        }
    }

    fun release() {
        if (isReleased) return
        isReleased = true

        saveCurrentState()
        restoreStateJob?.cancel()
        restoreStateJob = null
        retryJob?.cancel()
        retryJob = null
        val oldFuture = synchronized(connectionLock) {
            isConnecting = false
            connectingStartedAtMs = 0L
            pendingControllerActions.clear()
            mediaController = null
            controllerFuture.also { controllerFuture = null }
        }
        positionJob?.cancel()
        infinitePlayJob?.cancel()
        bluetoothDeviceManager.stopTrackingListeningTime()
        resetFlowStatePipeline(restoreFullVolume = false)
        unregisterAudioRouteReceiver()
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processLifecycleObserver)
        oldFuture?.let { MediaController.releaseFuture(it) }
        managerScope.cancel()
    }

    fun setPlaybackParameters(speed: Float, pitch: Float) {
        val nextSpeed = speed.coerceIn(0.5f, 2.0f)
        val nextPitch = pitch.coerceIn(0.5f, 2.0f)
        synchronized(connectionLock) {
            playbackParamsGeneration++
        }
        _playbackSpeed.value = nextSpeed
        _pitch.value = nextPitch
        withActiveController(coalesceKey = ACTION_KEY_PLAYBACK_PARAMS) { controller ->
            controller.setPlaybackParameters(PlaybackParameters(nextSpeed, nextPitch))
        }
        managerScope.launch { playbackPrefs.savePlaybackParameters(nextSpeed, nextPitch) }
    }

    private fun restoreSavedPlaybackParameters(controller: MediaController, expectedGeneration: Long) {
        managerScope.launch {
            val rawSpeed = playbackPrefs.playbackSpeed.firstOrNull() ?: 1f
            val rawPitch = playbackPrefs.pitch.firstOrNull() ?: 1f
            val savedSpeed = rawSpeed.coerceIn(0.5f, 2.0f)
            val savedPitch = rawPitch.coerceIn(0.5f, 2.0f)
            if (isReleased || mediaController !== controller || !controller.isConnected || playbackParamsGeneration != expectedGeneration) {
                return@launch
            }
            _playbackSpeed.value = savedSpeed
            _pitch.value = savedPitch
            controller.setPlaybackParameters(PlaybackParameters(savedSpeed, savedPitch))
            if (savedSpeed != rawSpeed || savedPitch != rawPitch) {
                playbackPrefs.savePlaybackParameters(savedSpeed, savedPitch)
            }
        }
    }

    /**
     * Runs [action] immediately if [mediaController] is connected; otherwise queues it
     * to replay once reconnection completes and triggers [initializeController].
     */
    private fun withActiveController(
        coalesceKey: String? = null,
        supersededByPlaylistReplace: Boolean = false,
        expectedPlaylistGeneration: Long? = null,
        action: (MediaController) -> Unit
    ) {
        if (isReleased) return
        val activeController = synchronized(connectionLock) {
            if (expectedPlaylistGeneration != null && expectedPlaylistGeneration != playlistReplaceGeneration) {
                return
            }
            if (coalesceKey != null && pendingControllerActions.isNotEmpty()) {
                pendingControllerActions.removeAll { pending ->
                    pending.key == coalesceKey ||
                        (coalesceKey == ACTION_KEY_SET_PLAYLIST && pending.supersededByPlaylistReplace)
                }
            }
            val controller = mediaController
            if (controller != null && controller.isConnected) {
                controller
            } else {
                pendingControllerActions.addLast(
                    PendingControllerAction(coalesceKey, supersededByPlaylistReplace, action)
                )
                null
            }
        }
        if (activeController != null) {
            val mainLooper = Looper.getMainLooper()
            if (mainLooper == null || Looper.myLooper() == mainLooper) {
                action(activeController)
            } else {
                managerScope.launch {
                    val controllerToUse = synchronized(connectionLock) {
                        if (expectedPlaylistGeneration != null && expectedPlaylistGeneration != playlistReplaceGeneration) {
                            return@launch
                        }
                        mediaController?.takeIf { it.isConnected }
                    }
                    controllerToUse?.let(action)
                }
            }
            return
        }
        Log.w("MediaManager", "Controller missing or disconnected. Queueing action and re-initializing...")
        initializeController(resetRetryBudget = true)
    }

    internal suspend fun awaitSetPlaylistJobForTest() {
        setPlaylistJob?.join()
    }

    internal suspend fun awaitPendingQueueJobsForTest() {
        pendingQueueJobs.toList().forEach { it.join() }
    }

    internal suspend fun awaitRestoreStateJobForTest() {
        restoreStateJob?.join()
    }

    internal fun isConnectingForTest(): Boolean = synchronized(connectionLock) { isConnecting }

    internal fun connectionRetryCountForTest(): Int = synchronized(connectionLock) { connectionRetryCount }

    internal fun currentControllerFutureForTest(): ListenableFuture<MediaController>? =
        synchronized(connectionLock) { controllerFuture }
}

