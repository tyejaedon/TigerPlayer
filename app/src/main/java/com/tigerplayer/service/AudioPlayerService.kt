package com.tigerplayer.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.StrictMode
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.SettableFuture
import com.tigerplayer.BuildConfig
import com.tigerplayer.data.local.AudioReactiveHapticsProfile
import com.tigerplayer.data.local.PlaybackPrefs
import com.tigerplayer.data.local.ReplayGainMode
import com.tigerplayer.data.local.SettingsDataStore
import com.tigerplayer.data.model.AudioDeviceType
import com.tigerplayer.data.remote.NavidromeUri
import com.tigerplayer.data.remote.ConsentedOkHttpDataSource
import com.tigerplayer.data.remote.NavidromeUrlSigner
import com.tigerplayer.di.SubsonicRetrofit
import okhttp3.OkHttpClient
import com.tigerplayer.MainActivity
import com.tigerplayer.R
import com.tigerplayer.engine.AcousticNode
import com.tigerplayer.engine.AcousticEnvironmentMode
import com.tigerplayer.engine.AdaptiveDspEngine
import com.tigerplayer.engine.DirectOutputDecision
import com.tigerplayer.engine.DirectOutputPolicy
import com.tigerplayer.engine.DirectPcmEncoding
import com.tigerplayer.engine.FilterType
import com.tigerplayer.engine.LikeToggleFence
import com.tigerplayer.engine.OffloadVolumePolicy
import com.tigerplayer.utils.ReplayGainTagParser
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

data class PeqBand(val type: String, val frequency: Float, val gain: Float, val q: Float)
data class PeqProfile(val name: String, val preamp: Float, val bands: List<PeqBand>, val rawText: String = "")

/**
 * Foreground media session service managing the ExoPlayer playback engine.
 *
 * Responsibilities:
 * - Manages MediaSession lifecycle and foreground notification with MediaStyle.
 * - Configures ExoPlayer DefaultAudioSink with custom AudioProcessor chain:
 *   [AdaptiveDspEngine] -> [WaveformCaptureProcessor].
 * - Handles OEM-specific hardware quirks (e.g. disabling float output on Samsung to avoid HAL buffer crashes).
 * - Manages hardware offload state transitions with volume ramp fading ([offloadTransitionMutex]).
 * - Resolves dynamic Navidrome streaming credentials at request time via [ResolvingDataSource].
 * - Dispatches audio-reactive haptic feedback pulses based on real-time FFT bass and flux.
 */
@UnstableApi
@AndroidEntryPoint
class AudioPlayerService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer

    @Inject lateinit var adaptiveDspEngine: AdaptiveDspEngine
    @Inject lateinit var waveformCaptureProcessor: WaveformCaptureProcessor
    @Inject lateinit var playbackPrefs: PlaybackPrefs
    @Inject lateinit var settingsDataStore: SettingsDataStore
    @Inject lateinit var hapticsDebugMonitor: HapticsDebugMonitor
    @Inject lateinit var navidromeUrlSigner: NavidromeUrlSigner
    @Inject @SubsonicRetrofit lateinit var subsonicOkHttpClient: OkHttpClient
    @Inject lateinit var mediaBrowseTree: com.tigerplayer.engine.library.MediaBrowseTree
    @Inject lateinit var libraryEngine: com.tigerplayer.engine.LibraryEngine
    @Inject lateinit var playbackWidgetUpdater: com.tigerplayer.widget.PlaybackWidgetUpdater

    private var currentTrackLiked = false
    private var currentLikeObserverJob: Job? = null
    private var latestObservedLikeTrackId: String? = null
    private var latestObservedTrackLiked: Boolean? = null
    private val likeToggleFence = LikeToggleFence()

    private fun reconcileLikeStatusOnSettle(trackId: String, fallbackLiked: Boolean) {
        if (player.currentMediaItem?.mediaId != trackId) return
        val resolved = if (latestObservedLikeTrackId == trackId) {
            latestObservedTrackLiked ?: fallbackLiked
        } else {
            fallbackLiked
        }
        if (currentTrackLiked != resolved) {
            currentTrackLiked = resolved
            invalidateCustomLayout()
        }
    }

    private suspend fun reconcileLikeStatusFromDb(trackId: String, fallbackLiked: Boolean) {
        val freshDbLiked = try {
            withContext(Dispatchers.IO) {
                libraryEngine.getTrackLikeStatus(trackId)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Failed to reconcile like status from DB", e)
            null
        }
        if (!likeToggleFence.isInFlight(trackId) &&
            player.currentMediaItem?.mediaId == trackId
        ) {
            val resolved = freshDbLiked ?: fallbackLiked
            if (currentTrackLiked != resolved) {
                currentTrackLiked = resolved
                invalidateCustomLayout()
            }
        }
    }

    private var isBitPerfectMode = false // Initial state to ensure first call triggers
    private var lastReplayGainMode = ReplayGainMode.OFF
    private var lastReplayGainPreampDb = 0.0f
    private var lastReplayGainPreventClipping = true
    private var currentTrackGainDb: Double? = null
    private var currentAlbumGainDb: Double? = null
    private var currentTrackPeak: Double? = null
    private var currentAlbumPeak: Double? = null
    private var routeToSystemDecoderDsp = false
    private var audioReactiveHapticsEnabled = false
    private var fullPlayerActive = false
    private var audioReactiveHapticsProfile = AudioReactiveHapticsProfile.BALANCED
    private var lastAudioReactiveHapticAtMs = 0L
    private var hapticScoreSmoothed = 0f
    private var lastHapticSkipReason: String? = null
    private var lastHapticSkipLogAtMs = 0L
    private var lastHapticSkipPublishAtMs = 0L
    private var hapticPulseCount = 0L
    private var currentProfile: PeqProfile? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** In-flight offload transition, cancelled if the user toggles again mid-fade (issue #53). */
    private var offloadTransitionJob: Job? = null

    /** Serialises offload transitions so a cancelled fade always completes its terminal restore. */
    private val offloadTransitionMutex = Mutex()

    /** Set before `player.release()` so a cancelled fade does not touch a released player. */
    private var isPlayerReleased = false
    private var codecErrorRetryCount = 0
    private var codecErrorRetryJob: Job? = null

    private var platformAudioAttributes: android.media.AudioAttributes? = null
    private var lastDirectOutputDecision: DirectOutputDecision? = null
    private var lastPreferredAudioDeviceId: Int? = null
    private var lastOffloadEnabled = false
    private var lastWakeMode: Int = C.WAKE_MODE_LOCAL

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    companion object {
        private const val TAG = "AudioPlayerService"
        private const val CUSTOM_COMMAND_SHUFFLE = "ACTION_SHUFFLE"
        private const val CUSTOM_COMMAND_REPEAT = "ACTION_REPEAT"
        const val CUSTOM_COMMAND_LIKE = "ACTION_LIKE"
        const val ACTION_LOAD_PEQ = "ACTION_LOAD_PEQ"
        const val ACTION_SET_ACOUSTIC_ENV = "ACTION_SET_ACOUSTIC_ENV"
        const val EXTRA_ACOUSTIC_ENV_MODE = "EXTRA_ACOUSTIC_ENV_MODE"
        private const val AUDIO_REACTIVE_HAPTIC_COOLDOWN_MS = 90L
        private const val AUDIO_REACTIVE_HAPTIC_MIN_SCORE = 0.46f
        private const val AUDIO_REACTIVE_HAPTIC_MIN_DURATION_MS = 10L
        private const val AUDIO_REACTIVE_HAPTIC_MAX_DURATION_MS = 20L
        private const val AUDIO_REACTIVE_HAPTIC_MIN_AMPLITUDE = 40
        private const val AUDIO_REACTIVE_HAPTIC_MAX_AMPLITUDE = 255

        /** Offload transition fade shape (issue #53). */
        private const val VOLUME_RAMP_STEPS = 8
        private val FADE_OUT_STEP = 20.milliseconds
        private val FADE_IN_STEP = 40.milliseconds

        /** Lets the A2DP / HAL buffers drain before the sink is reconfigured. */
        private val SINK_DRAIN_DELAY = 350.milliseconds

        /** Bounded MediaCodec error recovery retry budget & linear backoff base. */
        private const val MAX_CODEC_ERROR_RETRIES = 2
        private const val CODEC_RETRY_BASE_DELAY_MS = 400L

        internal fun resolveLikeButtonSpec(isLiked: Boolean): Pair<Int, String> {
            return if (isLiked) {
                R.drawable.ic_material_favorite_on to "Unlike"
            } else {
                R.drawable.ic_material_favorite_off to "Like"
            }
        }

        internal fun resolveShuffleButtonSpec(shuffleEnabled: Boolean): Pair<Int, String> {
            return if (shuffleEnabled) {
                R.drawable.ic_material_shuffle_on to "Shuffle on"
            } else {
                R.drawable.ic_material_shuffle_off to "Shuffle off"
            }
        }
    }

    private data class AudioReactiveHapticProfileConfig(
        val cooldownMs: Long,
        val minScore: Float,
        val minDurationMs: Long,
        val maxDurationMs: Long,
        val minAmplitude: Int,
        val maxAmplitude: Int,
        val bassWeight: Float,
        val energyWeight: Float,
        val fluxWeight: Float,
        val riseSmoothing: Float,
        val fallSmoothing: Float
    )

    private val isSamsungDevice: Boolean by lazy {
        Build.MANUFACTURER.equals("samsung", ignoreCase = true) ||
            Build.BRAND.equals("samsung", ignoreCase = true)
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            // AUDIOPHILE COMPATIBILITY: Explicitly flag as high-priority music
            // to improve Samsung's "Separate App Sound" routing accuracy.
            .setAllowedCapturePolicy(C.ALLOW_CAPTURE_BY_NONE)
            .build()
        val platformAttrs = audioAttributes.platformAudioAttributes
        platformAudioAttributes = platformAttrs

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val initialRoute = resolveActiveOutputDevice(audioManager)
        val initialDirectSupported = hasDirectHiResSupport(platformAttrs)
        val initialDecision = DirectOutputPolicy.evaluate(
            deviceType = initialRoute.first,
            sampleRate = DirectOutputPolicy.STANDARD_MIXER_SAMPLE_RATE_HZ,
            encoding = DirectPcmEncoding.PCM_24BIT,
            isDirectSupported = initialDirectSupported,
            isSamsungDevice = isSamsungDevice
        )
        lastDirectOutputDecision = initialDecision
        lastPreferredAudioDeviceId = if (initialDecision.requestDirectPcm) initialRoute.second?.id else null

        // Samsung devices can still exhibit HAL instability in float output mode.
        // Keep float enabled on non-Samsung devices for 24/32-bit paths when direct output is supported.
        val enableFloatOutput = DirectOutputPolicy.shouldEnableFloatOutput(
            isSamsungDevice = isSamsungDevice,
            isDirectSupported = initialDirectSupported,
            encoding = DirectPcmEncoding.PCM_24BIT
        )
        if (isSamsungDevice) {
            Log.w(TAG, "Samsung compatibility mode active: forcing PCM output (float disabled)")
        }

        val audioSink: AudioSink = DefaultAudioSink.Builder(this)
            .setAudioProcessors(arrayOf(
                adaptiveDspEngine,
                waveformCaptureProcessor
            ))
            .setEnableFloatOutput(enableFloatOutput)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParams: Boolean
            ): AudioSink = audioSink
        }.apply {
            setExtensionRendererMode(EXTENSION_RENDERER_MODE_PREFER)
        }

        val loadControl = DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE))
            .setBufferDurationsMs(
                DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
                DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
            )
            .setTargetBufferBytes(8 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(this)
                    .setDataSourceFactory(buildNavidromeAwareDataSourceFactory())
            )
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setMaxSeekToPreviousPositionMs(
                com.tigerplayer.engine.playback.PlaybackQueuePolicy.PREVIOUS_RESTART_THRESHOLD_MS
            )
            .build()

        if (initialDecision.requestDirectPcm && initialRoute.second != null) {
            player.setPreferredAudioDevice(initialRoute.second)
        }
        adaptiveDspEngine.updateOutputRouteState(
            routeLabel = routeLabelFor(initialRoute.first),
            isDirectOutput = initialDecision.requestDirectPcm,
            isOffloadActive = lastOffloadEnabled
        )

        serviceScope.launch {
            val savedModeName = playbackPrefs.acousticEnvironmentMode.firstOrNull() ?: AcousticEnvironmentMode.STUDIO.name
            val savedMode = runCatching { AcousticEnvironmentMode.valueOf(savedModeName) }
                .getOrDefault(AcousticEnvironmentMode.STUDIO)
            adaptiveDspEngine.setAcousticEnvironmentMode(savedMode)
            syncOffloadWithDspIfChanged()
        }

        serviceScope.launch {
            settingsDataStore.settingsFlow
                .map { it.routeToSystemDecoderDsp }
                .distinctUntilChanged()
                .collect { routeToSystem ->
                    routeToSystemDecoderDsp = routeToSystem
                    logHapticDebug("route_to_system_decoder_dsp=$routeToSystem")
                    publishHapticsStatus(reason = "route_change")
                    setAudioOffloadEnabled(routeToSystem)
                    invalidateCustomLayout()
                }
        }

        serviceScope.launch {
            settingsDataStore.settingsFlow
                .map { it.audioReactiveHaptics }
                .distinctUntilChanged()
                .collect { enabled ->
                    audioReactiveHapticsEnabled = enabled
                    logHapticDebug("audio_reactive_haptics_enabled=$enabled")
                    publishHapticsStatus(reason = "toggle_change")
                    adaptiveDspEngine.setHapticsAnalysisActive(enabled && fullPlayerActive)
                    if (!enabled) {
                        lastAudioReactiveHapticAtMs = 0L
                        hapticScoreSmoothed = 0f
                    }
                }
        }

        serviceScope.launch {
            settingsDataStore.settingsFlow
                .map { it.audioReactiveHapticsProfile }
                .distinctUntilChanged()
                .collect { profile ->
                    audioReactiveHapticsProfile = profile
                    logHapticDebug("audio_reactive_haptics_profile=$profile")
                    publishHapticsStatus(reason = "profile_change")
                    lastAudioReactiveHapticAtMs = 0L
                    hapticScoreSmoothed = 0f
                }
        }

        serviceScope.launch {
            playbackPrefs.fullPlayerActive
                .distinctUntilChanged()
                .collect { active ->
                    fullPlayerActive = active
                    logHapticDebug("full_player_active=$active")
                    publishHapticsStatus(reason = "full_player_visibility_change")
                    adaptiveDspEngine.setHapticsAnalysisActive(audioReactiveHapticsEnabled && active)
                    if (!active) {
                        lastAudioReactiveHapticAtMs = 0L
                        hapticScoreSmoothed = 0f
                    }
                }
        }

        serviceScope.launch {
            adaptiveDspEngine.audioReactiveFrame.collect { frame ->
                maybeEmitAudioReactiveHaptic(
                    bass = frame.bass,
                    energy = frame.energy,
                    flux = frame.flux
                )
            }
        }

        serviceScope.launch {
            settingsDataStore.settingsFlow
                .map { Triple(it.replayGainMode, it.replayGainPreampDb, it.replayGainPreventClipping) }
                .distinctUntilChanged()
                .collect { (mode, preampDb, preventClipping) ->
                    lastReplayGainMode = mode
                    lastReplayGainPreampDb = preampDb
                    lastReplayGainPreventClipping = preventClipping
                    adaptiveDspEngine.setReplayGainConfig(
                        mode = mode,
                        preampDb = preampDb,
                        preventClipping = preventClipping,
                        isBitPerfect = isBitPerfectMode
                    )
                    syncOffloadWithDspIfChanged()
                }
        }

        serviceScope.launch {
            settingsDataStore.settingsFlow
                .map { it.crossfeedPreset }
                .distinctUntilChanged()
                .collect { preset ->
                    adaptiveDspEngine.setCrossfeedPreset(preset)
                    syncOffloadWithDspIfChanged()
                }
        }

        serviceScope.launch {
            adaptiveDspEngine.spectralAnalysisActiveFlow
                .drop(1)
                .distinctUntilChanged()
                .collect {
                    syncOffloadWithDspIfChanged()
                }
        }

        if (audioManager != null) {
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    adaptiveDspEngine.detectAndApplyDeviceProfile()
                    reevaluateDirectOutputRoute(audioManager)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    adaptiveDspEngine.detectAndApplyDeviceProfile()
                    reevaluateDirectOutputRoute(audioManager)
                }
            }
            audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
            audioDeviceCallback = callback
        }

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED ||
                    error.cause is android.media.MediaCodec.CodecException) {
                    if (codecErrorRetryCount >= MAX_CODEC_ERROR_RETRIES) {
                        Log.e(
                            TAG,
                            "MediaCodec error retry budget exhausted ($MAX_CODEC_ERROR_RETRIES attempts); halting automatic recovery",
                            error
                        )
                        return
                    }
                    codecErrorRetryCount++
                    val attempt = codecErrorRetryCount
                    val backoffMs = CODEC_RETRY_BASE_DELAY_MS * attempt
                    Log.e(
                        TAG,
                        "MediaCodec error (attempt $attempt/$MAX_CODEC_ERROR_RETRIES); retrying in ${backoffMs}ms",
                        error
                    )
                    codecErrorRetryJob?.cancel()
                    codecErrorRetryJob = serviceScope.launch {
                        delay(backoffMs.milliseconds)
                        if (!isPlayerReleased) {
                            player.prepare()
                            player.play()
                        }
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    codecErrorRetryCount = 0
                    codecErrorRetryJob?.cancel()
                    codecErrorRetryJob = null
                }
            }

            override fun onRepeatModeChanged(repeatMode: Int) = invalidateCustomLayout()
            override fun onShuffleModeEnabledChanged(enabled: Boolean) {
                invalidateCustomLayout()
                updateReplayGainForMediaItem(player.currentMediaItem)
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                codecErrorRetryCount = 0
                codecErrorRetryJob?.cancel()
                codecErrorRetryJob = null
                updateReplayGainForMediaItem(mediaItem)
                updateWakeModeForMediaItem(mediaItem)
                observeCurrentTrackLikeStatus(mediaItem)
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val audioMime = player.audioFormat?.sampleMimeType
                if (!audioMime.isNullOrBlank()) {
                    adaptiveDspEngine.setInputStreamInfo(
                        codec = codecLabelFor(audioMime),
                        isLossless = isLosslessMimeType(audioMime)
                    )
                }
                (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.let { audioManager ->
                    reevaluateDirectOutputRoute(audioManager)
                }
            }
            override fun onMetadata(metadata: Metadata) {
                val info = ReplayGainTagParser.parseFromMetadata(metadata)
                if (info.hasGainData) {
                    currentTrackGainDb = info.trackGainDb ?: currentTrackGainDb
                    currentAlbumGainDb = info.albumGainDb ?: currentAlbumGainDb
                    currentTrackPeak = info.trackPeak ?: currentTrackPeak
                    currentAlbumPeak = info.albumPeak ?: currentAlbumPeak

                    val isSequential = !player.shuffleModeEnabled && isPlayingAlbumSequentially()
                    adaptiveDspEngine.setReplayGainTrackData(
                        trackGainDb = currentTrackGainDb,
                        albumGainDb = currentAlbumGainDb,
                        trackPeak = currentTrackPeak,
                        albumPeak = currentAlbumPeak,
                        isSequentialAlbumPlay = isSequential
                    )
                }
            }
        })

        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        mediaSession = MediaLibrarySession.Builder(this, player, CustomMediaLibrarySessionCallback())
            .setSessionActivity(pendingIntent)
            .build()

        playbackWidgetUpdater.attach(player)
        updateWakeModeForMediaItem(player.currentMediaItem)
        observeCurrentTrackLikeStatus(player.currentMediaItem)
        invalidateCustomLayout()
    }

    /**
     * Data-source chain that resolves opaque `navidrome://` URIs into freshly signed URLs at open
     * time (issue #44).
     *
     * Signing here rather than at mapping time is what makes a restored queue playable: Subsonic
     * salted tokens rotate, so a URL persisted in the queue snapshot would be dead on replay.
     * The resolver runs on the loading thread and only reads in-memory credentials, so it does no
     * disk I/O.
     */
    @OptIn(UnstableApi::class)
    private fun buildNavidromeAwareDataSourceFactory(): DataSource.Factory {
        val httpFactory = ConsentedOkHttpDataSource.Factory(subsonicOkHttpClient)
        val upstream = DefaultDataSource.Factory(this, httpFactory)

        return ResolvingDataSource.Factory(upstream) { dataSpec ->
            if (!NavidromeUri.isNavidrome(dataSpec.uri)) {
                dataSpec
            } else {
                val signed = navidromeUrlSigner.sign(dataSpec.uri)
                if (signed == null) {
                    // No credentials: fail loudly rather than issuing an unsigned request that the
                    // server would reject with a confusing error. Never log the URI itself.
                    throw IOException("Navidrome credentials unavailable; cannot resolve stream")
                }
                dataSpec.withUri(signed)
            }
        }
    }

    /**
     * Switches the audio-offload (bit-perfect) route on or off (issue #53).
     *
     * The sink is reconfigured by changing the offload preference on
     * [Player.trackSelectionParameters], which triggers a track reselection **in place**. There is
     * deliberately no `stop()` / `prepare()` cycle: that discards the loaded media and re-buffers
     * HTTP and Navidrome sources from scratch, turning a DSP toggle into an audible restart.
     *
     * The volume is faded out across the swap to hide the hardware click, so every exit path -
     * including cancellation - must restore a sane terminal volume. See [OffloadVolumePolicy].
     */
    @OptIn(UnstableApi::class)
    private fun setAudioOffloadEnabled(enabled: Boolean) {
        if (isBitPerfectMode == enabled) return
        isBitPerfectMode = enabled
        adaptiveDspEngine.setReplayGainConfig(
            mode = lastReplayGainMode,
            preampDb = lastReplayGainPreampDb,
            preventClipping = lastReplayGainPreventClipping,
            isBitPerfect = isBitPerfectMode
        )

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val (deviceType, candidateDevice) = resolveActiveOutputDevice(audioManager)
        val preferredDevice = if (lastDirectOutputDecision?.requestDirectPcm == true) {
            candidateDevice
        } else {
            null
        }
        launchSinkTransition(
            bitPerfect = enabled,
            offloadEnabled = shouldAllowOffload(),
            preferredDevice = preferredDevice,
            routeLabel = routeLabelFor(deviceType)
        )
    }

    /**
     * Re-evaluates [DirectOutputPolicy] when audio output devices are added or removed (issue #291).
     * When the policy result changes, reconfigures the sink through [offloadTransitionMutex] and the
     * existing fade-out/drain/fade-in lifecycle.
     */
    private fun reevaluateDirectOutputRoute(audioManager: AudioManager) {
        val (deviceType, candidateDevice) = resolveActiveOutputDevice(audioManager)
        val (sampleRateHz, encoding) = resolveCurrentStreamFormat()
        val attrs = platformAudioAttributes
        val isDirectSupported = if (attrs != null) {
            isDirectPcmSupported(sampleRateHz, encoding, attrs)
        } else {
            false
        }
        val decision = DirectOutputPolicy.evaluate(
            deviceType = deviceType,
            sampleRate = sampleRateHz,
            encoding = encoding,
            isDirectSupported = isDirectSupported,
            isSamsungDevice = isSamsungDevice
        )
        val preferredDevice = if (decision.requestDirectPcm) candidateDevice else null
        val preferredDeviceId = preferredDevice?.id
        val routeLabel = routeLabelFor(deviceType)

        if (decision == lastDirectOutputDecision && preferredDeviceId == lastPreferredAudioDeviceId) {
            syncSignalPathOutputState(
                routeLabel = routeLabel,
                isDirect = decision.requestDirectPcm,
                isOffload = lastOffloadEnabled
            )
            return
        }
        lastDirectOutputDecision = decision
        lastPreferredAudioDeviceId = preferredDeviceId

        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "Direct output policy updated: device=$deviceType rate=$sampleRateHz " +
                    "enc=$encoding direct=${decision.requestDirectPcm} float=${decision.enableFloatOutput}"
            )
        }

        launchSinkTransition(
            bitPerfect = isBitPerfectMode,
            offloadEnabled = shouldAllowOffload(),
            preferredDevice = preferredDevice,
            routeLabel = routeLabel
        )
    }

    @OptIn(UnstableApi::class)
    private fun launchSinkTransition(
        bitPerfect: Boolean,
        offloadEnabled: Boolean = bitPerfect,
        preferredDevice: AudioDeviceInfo?,
        routeLabel: String? = null
    ) {
        lastOffloadEnabled = offloadEnabled
        val offloadMode = if (offloadEnabled) {
            AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        } else {
            AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }

        // A rapid double-toggle or device swap would otherwise leave two coroutines ramping the
        // same volume against each other; whichever lost would strand it at a partial value.
        offloadTransitionJob?.cancel()
        offloadTransitionJob = serviceScope.launch {
            // The mutex makes the cancelled transition's terminal restore complete before the next
            // one samples the volume, so preFadeVolume is never read mid-fade.
            offloadTransitionMutex.withLock {
                val wasPlaying = player.isPlaying
                // Captured before ANY mutation - this is what the user was actually hearing.
                val preFadeVolume = player.volume

                // AdaptiveDspEngine owns EQ/AutoEq headroom inside the DSP chain; pass null so
                // transport volume restores preFadeVolume without double-attenuating AutoEq.
                val targetVolume = OffloadVolumePolicy.targetVolume(
                    bitPerfect = bitPerfect,
                    profilePreampDb = null,
                    preFadeVolume = preFadeVolume
                )

                try {
                    if (wasPlaying) {
                        rampVolume(from = preFadeVolume, to = 0f, stepDelay = FADE_OUT_STEP)
                        // Let the A2DP / HAL buffers drain before the sink is reconfigured.
                        delay(SINK_DRAIN_DELAY)
                    }

                    player.setPreferredAudioDevice(preferredDevice)

                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setAudioOffloadPreferences(
                            AudioOffloadPreferences.Builder()
                                .setAudioOffloadMode(offloadMode)
                                .build()
                        )
                        .build()

                    // In bit-perfect mode the DSP chain is bypassed, so the PEQ profile must not be
                    // reapplied - doing so would reintroduce the preamp attenuation it excludes.
                    if (!bitPerfect) {
                        currentProfile?.let { applyProfileToDsp(it) }
                    }

                    syncSignalPathOutputState(
                        routeLabel = routeLabel,
                        isDirect = preferredDevice != null || lastDirectOutputDecision?.requestDirectPcm == true,
                        isOffload = offloadEnabled
                    )

                    if (wasPlaying) {
                        rampVolume(from = 0f, to = targetVolume, stepDelay = FADE_IN_STEP)
                    }
                } finally {
                    // Terminal restore. Without this, cancellation mid-fade or a throw from the
                    // reconfiguration strands the player at zero volume with no path back.
                    if (!isPlayerReleased) {
                        player.volume = targetVolume
                    }
                }
            }
        }
    }

    private fun hasDirectHiResSupport(attrs: android.media.AudioAttributes): Boolean {
        val probes = listOf(
            96_000 to DirectPcmEncoding.PCM_24BIT,
            96_000 to DirectPcmEncoding.PCM_32BIT,
            48_000 to DirectPcmEncoding.PCM_FLOAT,
            192_000 to DirectPcmEncoding.PCM_32BIT
        )
        return probes.any { (rate, enc) -> isDirectPcmSupported(rate, enc, attrs) }
    }

    private fun isDirectPcmSupported(
        sampleRateHz: Int,
        encoding: DirectPcmEncoding,
        attrs: android.media.AudioAttributes
    ): Boolean {
        val androidEncoding = toAndroidPcmEncoding(encoding) ?: return false
        if (sampleRateHz < DirectOutputPolicy.MIN_DIRECT_SAMPLE_RATE_HZ) return false
        return try {
            val audioFormat = AudioFormat.Builder()
                .setSampleRate(sampleRateHz)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .setEncoding(androidEncoding)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                AudioManager.getDirectPlaybackSupport(audioFormat, attrs) !=
                    AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
            } else {
                @Suppress("DEPRECATION")
                AudioTrack.isDirectPlaybackSupported(audioFormat, attrs)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun toAndroidPcmEncoding(encoding: DirectPcmEncoding): Int? {
        return when (encoding) {
            DirectPcmEncoding.PCM_16BIT -> AudioFormat.ENCODING_PCM_16BIT
            DirectPcmEncoding.PCM_24BIT ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    AudioFormat.ENCODING_PCM_24BIT_PACKED
                } else {
                    AudioFormat.ENCODING_PCM_FLOAT
                }
            DirectPcmEncoding.PCM_32BIT ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    AudioFormat.ENCODING_PCM_32BIT
                } else {
                    AudioFormat.ENCODING_PCM_FLOAT
                }
            DirectPcmEncoding.PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
            DirectPcmEncoding.OTHER -> null
        }
    }

    private fun resolveActiveOutputDevice(
        audioManager: AudioManager?
    ): Pair<AudioDeviceType, AudioDeviceInfo?> {
        val outputs = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrNull() ?: return AudioDeviceType.PHONE_SPEAKER to null

        val usb = outputs.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        if (usb != null) return AudioDeviceType.USB_DAC to usb

        val wired = outputs.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                device.type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                device.type == AudioDeviceInfo.TYPE_AUX_LINE
        }
        if (wired != null) return AudioDeviceType.WIRED_HEADPHONES to wired

        val bluetooth = outputs.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        if (bluetooth != null) return AudioDeviceType.BLUETOOTH to bluetooth

        return AudioDeviceType.PHONE_SPEAKER to null
    }

    @OptIn(UnstableApi::class)
    private fun resolveCurrentStreamFormat(): Pair<Int, DirectPcmEncoding> {
        val format: Format? = player.audioFormat
        val sampleRate = format?.sampleRate?.takeIf { it > 0 }
            ?: DirectOutputPolicy.STANDARD_MIXER_SAMPLE_RATE_HZ
        val encoding = when (format?.pcmEncoding) {
            C.ENCODING_PCM_16BIT -> DirectPcmEncoding.PCM_16BIT
            C.ENCODING_PCM_24BIT -> DirectPcmEncoding.PCM_24BIT
            C.ENCODING_PCM_32BIT -> DirectPcmEncoding.PCM_32BIT
            C.ENCODING_PCM_FLOAT -> DirectPcmEncoding.PCM_FLOAT
            else -> {
                val mimeType = format?.sampleMimeType.orEmpty()
                if (isLosslessMimeType(mimeType)) {
                    DirectPcmEncoding.PCM_24BIT
                } else {
                    DirectPcmEncoding.PCM_16BIT
                }
            }
        }
        return sampleRate to encoding
    }

    /** Linear volume ramp on the main thread. Values are clamped; a NaN would silence the sink. */
    private suspend fun rampVolume(from: Float, to: Float, stepDelay: Duration) {
        val safeFrom = if (from.isFinite()) from else 0f
        val safeTo = if (to.isFinite()) to else 0f
        for (step in 1..VOLUME_RAMP_STEPS) {
            if (isPlayerReleased) return
            val fraction = step.toFloat() / VOLUME_RAMP_STEPS
            player.volume = (safeFrom + (safeTo - safeFrom) * fraction).coerceIn(0f, 1f)
            delay(stepDelay)
        }
    }

    private fun toAcousticNodes(profile: PeqProfile): List<AcousticNode> {
        return profile.bands.mapIndexed { index, band ->
            val type = when (band.type.uppercase()) {
                "LS" -> FilterType.LOW_SHELF
                "HS" -> FilterType.HIGH_SHELF
                else -> FilterType.PEAKING
            }

            AcousticNode(
                id = "band_$index", label = "Band $index", filterType = type,
                frequency = band.frequency.coerceIn(20f, 20_000f),
                gainDb = band.gain.coerceIn(-12f, 12f),
                qFactor = band.q.coerceIn(0.2f, 8f)
            )
        }
    }

    private fun applyProfileToDsp(profile: PeqProfile) {
        if (isBitPerfectMode) return

        // Keep ExoPlayer transport gain at unity/user level; AdaptiveDspEngine handles headroom once.
        adaptiveDspEngine.setUserPreampDb(0f)
        adaptiveDspEngine.updateAcousticNodes(toAcousticNodes(profile))
    }

    private fun maybeEmitAudioReactiveHaptic(bass: Float, energy: Float, flux: Float) {
        if (!audioReactiveHapticsEnabled) {
            publishHapticSkip(
                reason = "disabled",
                bass = bass,
                energy = energy,
                flux = flux
            )
            logHapticSkip("disabled")
            return
        }
        if (!fullPlayerActive) {
            publishHapticSkip(
                reason = "not_fullscreen",
                bass = bass,
                energy = energy,
                flux = flux
            )
            logHapticSkip("not_fullscreen")
            return
        }
        if (!player.isPlaying) {
            publishHapticSkip(
                reason = "not_playing",
                bass = bass,
                energy = energy,
                flux = flux
            )
            logHapticSkip("not_playing")
            return
        }
        // In bit-perfect/offload mode, DSP analysis isn't the source of truth.
        if (isBitPerfectMode || routeToSystemDecoderDsp) {
            publishHapticSkip(
                reason = "offload_route",
                bass = bass,
                energy = energy,
                flux = flux
            )
            logHapticSkip(
                "offload_route bitPerfect=$isBitPerfectMode routeToSystem=$routeToSystemDecoderDsp"
            )
            return
        }

        val profile = resolveAudioReactiveHapticProfile(audioReactiveHapticsProfile)

        val nowMs = SystemClock.elapsedRealtime()
        val elapsedSinceLast = nowMs - lastAudioReactiveHapticAtMs
        if (elapsedSinceLast < profile.cooldownMs) {
            publishHapticSkip(
                reason = "cooldown",
                bass = bass,
                energy = energy,
                flux = flux,
                minScore = profile.minScore,
                cooldownRemainingMs = profile.cooldownMs - elapsedSinceLast
            )
            logHapticSkip("cooldown ${profile.cooldownMs - elapsedSinceLast}ms")
            return
        }

        val scoreRaw = (
            bass * profile.bassWeight +
                energy * profile.energyWeight +
                flux * profile.fluxWeight
            ).coerceIn(0f, 1f)
        val smoothing = if (scoreRaw > hapticScoreSmoothed) profile.riseSmoothing else profile.fallSmoothing
        hapticScoreSmoothed += (scoreRaw - hapticScoreSmoothed) * smoothing

        if (hapticScoreSmoothed < profile.minScore) {
            publishHapticSkip(
                reason = "below_threshold",
                bass = bass,
                energy = energy,
                flux = flux,
                rawScore = scoreRaw,
                smoothedScore = hapticScoreSmoothed,
                minScore = profile.minScore
            )
            logHapticSkip(
                "below_threshold score=${"%.3f".format(hapticScoreSmoothed)} min=${profile.minScore} " +
                    "bass=${"%.3f".format(bass)} energy=${"%.3f".format(energy)} flux=${"%.3f".format(flux)}"
            )
            return
        }

        val durationMs = (
            profile.minDurationMs +
                (profile.maxDurationMs - profile.minDurationMs) * hapticScoreSmoothed
            )
            .toLong()
            .coerceIn(profile.minDurationMs, profile.maxDurationMs)
        val amplitude = (
            profile.minAmplitude + (profile.maxAmplitude - profile.minAmplitude) * hapticScoreSmoothed
            )
            .toInt()
            .coerceIn(profile.minAmplitude, profile.maxAmplitude)

        emitHapticPulse(durationMs = durationMs, amplitude = amplitude)
        hapticPulseCount += 1L
        publishHapticFire(
            bass = bass,
            energy = energy,
            flux = flux,
            rawScore = scoreRaw,
            smoothedScore = hapticScoreSmoothed,
            minScore = profile.minScore,
            amplitude = amplitude,
            durationMs = durationMs
        )
        logHapticDebug(
            "fire#$hapticPulseCount amp=$amplitude dur=${durationMs}ms " +
                "score=${"%.3f".format(hapticScoreSmoothed)} raw=${"%.3f".format(scoreRaw)}"
        )
        lastAudioReactiveHapticAtMs = nowMs
    }

    private fun resolveAudioReactiveHapticProfile(
        profile: AudioReactiveHapticsProfile
    ): AudioReactiveHapticProfileConfig {
        return when (profile) {
            AudioReactiveHapticsProfile.SUBTLE -> AudioReactiveHapticProfileConfig(
                cooldownMs = 130L,
                minScore = 0.62f,
                minDurationMs = 8L,
                maxDurationMs = 14L,
                minAmplitude = 30,
                maxAmplitude = 150,
                bassWeight = 0.54f,
                energyWeight = 0.24f,
                fluxWeight = 0.48f,
                riseSmoothing = 0.24f,
                fallSmoothing = 0.10f
            )

            AudioReactiveHapticsProfile.BALANCED -> AudioReactiveHapticProfileConfig(
                cooldownMs = AUDIO_REACTIVE_HAPTIC_COOLDOWN_MS,
                minScore = AUDIO_REACTIVE_HAPTIC_MIN_SCORE,
                minDurationMs = AUDIO_REACTIVE_HAPTIC_MIN_DURATION_MS,
                maxDurationMs = AUDIO_REACTIVE_HAPTIC_MAX_DURATION_MS,
                minAmplitude = AUDIO_REACTIVE_HAPTIC_MIN_AMPLITUDE,
                maxAmplitude = AUDIO_REACTIVE_HAPTIC_MAX_AMPLITUDE,
                bassWeight = 0.58f,
                energyWeight = 0.30f,
                fluxWeight = 0.70f,
                riseSmoothing = 0.28f,
                fallSmoothing = 0.12f
            )

            AudioReactiveHapticsProfile.AGGRESSIVE -> AudioReactiveHapticProfileConfig(
                cooldownMs = 60L,
                minScore = 0.34f,
                minDurationMs = 12L,
                maxDurationMs = 28L,
                minAmplitude = 60,
                maxAmplitude = 255,
                bassWeight = 0.62f,
                energyWeight = 0.34f,
                fluxWeight = 0.86f,
                riseSmoothing = 0.34f,
                fallSmoothing = 0.16f
            )
        }
    }

    private fun emitHapticPulse(durationMs: Long, amplitude: Int) {
        val deviceVibrator = vibrator ?: run {
            publishHapticSkip(reason = "no_vibrator_service")
            logHapticSkip("no_vibrator_service")
            return
        }
        if (!deviceVibrator.hasVibrator()) {
            publishHapticSkip(reason = "device_has_no_vibrator")
            logHapticSkip("device_has_no_vibrator")
            return
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val safeAmplitude = if (deviceVibrator.hasAmplitudeControl()) {
                    amplitude
                } else {
                    logHapticDebug("amplitude_control_unavailable_using_default")
                    VibrationEffect.DEFAULT_AMPLITUDE
                }
                deviceVibrator.vibrate(VibrationEffect.createOneShot(durationMs, safeAmplitude))
            } else {
                @Suppress("DEPRECATION")
                deviceVibrator.vibrate(durationMs)
            }
        }.onFailure { error ->
            publishHapticSkip(reason = "vibrate_failed")
            Log.e(TAG, "[HAPTIC] vibrate_failed", error)
        }
    }

    private fun publishHapticsStatus(reason: String) {
        if (!BuildConfig.DEBUG) return
        hapticsDebugMonitor.update { previous ->
            previous.copy(
                event = HapticsDebugEvent.STATUS,
                reason = reason,
                enabled = audioReactiveHapticsEnabled,
                profile = audioReactiveHapticsProfile,
                routeToSystemDecoderDsp = routeToSystemDecoderDsp,
                isBitPerfectMode = isBitPerfectMode,
                isPlaying = player.isPlaying,
                smoothedScore = hapticScoreSmoothed,
                pulseCount = hapticPulseCount,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    private fun publishHapticSkip(
        reason: String,
        bass: Float = 0f,
        energy: Float = 0f,
        flux: Float = 0f,
        rawScore: Float = 0f,
        smoothedScore: Float = hapticScoreSmoothed,
        minScore: Float = 0f,
        cooldownRemainingMs: Long = 0L
    ) {
        if (!BuildConfig.DEBUG) return
        val nowMs = SystemClock.elapsedRealtime()
        val shouldPublish = reason != lastHapticSkipReason || (nowMs - lastHapticSkipPublishAtMs) > 250L
        if (!shouldPublish) return
        lastHapticSkipPublishAtMs = nowMs
        hapticsDebugMonitor.update {
            it.copy(
                event = HapticsDebugEvent.SKIP,
                reason = reason,
                enabled = audioReactiveHapticsEnabled,
                profile = audioReactiveHapticsProfile,
                routeToSystemDecoderDsp = routeToSystemDecoderDsp,
                isBitPerfectMode = isBitPerfectMode,
                isPlaying = player.isPlaying,
                rawScore = rawScore,
                smoothedScore = smoothedScore,
                minScore = minScore,
                cooldownRemainingMs = cooldownRemainingMs,
                bass = bass,
                energy = energy,
                flux = flux,
                amplitude = 0,
                durationMs = 0L,
                pulseCount = hapticPulseCount,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    private fun publishHapticFire(
        bass: Float,
        energy: Float,
        flux: Float,
        rawScore: Float,
        smoothedScore: Float,
        minScore: Float,
        amplitude: Int,
        durationMs: Long
    ) {
        if (!BuildConfig.DEBUG) return
        hapticsDebugMonitor.update {
            it.copy(
                event = HapticsDebugEvent.FIRE,
                reason = "pulse",
                enabled = audioReactiveHapticsEnabled,
                profile = audioReactiveHapticsProfile,
                routeToSystemDecoderDsp = routeToSystemDecoderDsp,
                isBitPerfectMode = isBitPerfectMode,
                isPlaying = player.isPlaying,
                rawScore = rawScore,
                smoothedScore = smoothedScore,
                minScore = minScore,
                cooldownRemainingMs = 0L,
                bass = bass,
                energy = energy,
                flux = flux,
                amplitude = amplitude,
                durationMs = durationMs,
                pulseCount = hapticPulseCount,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    private fun logHapticDebug(message: String) {
        if (!BuildConfig.DEBUG) return
        Log.d(TAG, "[HAPTIC] $message")
    }

    private fun logHapticSkip(reason: String) {
        if (!BuildConfig.DEBUG) return
        val nowMs = SystemClock.elapsedRealtime()
        val shouldLog = reason != lastHapticSkipReason || (nowMs - lastHapticSkipLogAtMs) > 1_200L
        if (shouldLog) {
            lastHapticSkipReason = reason
            lastHapticSkipLogAtMs = nowMs
            Log.d(TAG, "[HAPTIC] skip: $reason")
        }
    }

    fun loadAutoEqPreset(rawText: String, profileName: String) {
        val result = AutoEqParser.parseWithDiagnostics(rawText, profileName)
        adaptiveDspEngine.setAutoEqParseWarnings(result.warnings)
        if (result.warnings.isNotEmpty()) {
            Log.w(TAG, "AutoEq profile '$profileName' parsed with ${result.warnings.size} warning(s): ${result.warnings.joinToString("; ")}")
        }
        val parsed = result.profile
        currentProfile = parsed
        if (isBitPerfectMode) {
            if (BuildConfig.DEBUG) {
                Log.i(TAG, "Bit-perfect route enabled; storing PEQ profile without activating app DSP")
            }
            return
        }
        val wouldBypass = adaptiveDspEngine.wouldBypassWithNodes(toAcousticNodes(parsed))
        val wantOffload = wouldBypass
        if (wantOffload != lastOffloadEnabled) {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val (deviceType, candidateDevice) = resolveActiveOutputDevice(audioManager)
            val preferredDevice = if (lastDirectOutputDecision?.requestDirectPcm == true) candidateDevice else null
            launchSinkTransition(
                bitPerfect = false,
                offloadEnabled = wantOffload,
                preferredDevice = preferredDevice,
                routeLabel = routeLabelFor(deviceType)
            )
        } else {
            applyProfileToDsp(parsed)
        }
    }

    private fun routeLabelFor(deviceType: AudioDeviceType): String = when (deviceType) {
        AudioDeviceType.USB_DAC -> "USB DAC"
        AudioDeviceType.WIRED_HEADPHONES -> "Wired Headphones"
        AudioDeviceType.BLUETOOTH -> "Bluetooth"
        AudioDeviceType.PHONE_SPEAKER -> "Built-in Speaker"
    }

    private fun codecLabelFor(mimeType: String?): String {
        val lower = mimeType.orEmpty().lowercase()
        return when {
            lower.contains("flac") -> "FLAC"
            lower.contains("alac") -> "ALAC"
            lower.contains("wav") || lower.contains("x-wav") -> "WAV"
            lower.contains("aiff") -> "AIFF"
            lower.contains("mpeg") || lower.contains("mp3") -> "MP3"
            lower.contains("mp4a") || lower.contains("aac") -> "AAC"
            lower.contains("opus") -> "OPUS"
            lower.contains("vorbis") -> "VORBIS"
            lower.contains("raw") || lower.contains("pcm") -> "PCM"
            else -> ""
        }
    }

    private fun shouldAllowOffload(): Boolean {
        return isBitPerfectMode || !adaptiveDspEngine.isActive()
    }

    private fun syncSignalPathOutputState(
        routeLabel: String? = null,
        isDirect: Boolean = lastDirectOutputDecision?.requestDirectPcm == true,
        isOffload: Boolean = lastOffloadEnabled
    ) {
        val resolvedLabel = routeLabel ?: run {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            routeLabelFor(resolveActiveOutputDevice(audioManager).first)
        }
        adaptiveDspEngine.updateOutputRouteState(
            routeLabel = resolvedLabel,
            isDirectOutput = isDirect,
            isOffloadActive = isOffload,
            isFloatOutputDisabledForHal = isSamsungDevice
        )
    }

    private fun syncOffloadWithDspIfChanged() {
        val wantOffload = shouldAllowOffload()
        if (wantOffload == lastOffloadEnabled) {
            syncSignalPathOutputState(isOffload = wantOffload)
            return
        }
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val (deviceType, candidateDevice) = resolveActiveOutputDevice(audioManager)
        val preferredDevice = if (lastDirectOutputDecision?.requestDirectPcm == true) candidateDevice else null
        launchSinkTransition(
            bitPerfect = isBitPerfectMode,
            offloadEnabled = wantOffload,
            preferredDevice = preferredDevice,
            routeLabel = routeLabelFor(deviceType)
        )
    }

    private fun updateWakeModeForMediaItem(mediaItem: MediaItem?) {
        val uri = mediaItem?.localConfiguration?.uri ?: mediaItem?.requestMetadata?.mediaUri
        val targetMode = resolveWakeModeForUri(uri)
        if (targetMode != lastWakeMode && !isPlayerReleased) {
            lastWakeMode = targetMode
            player.setWakeMode(targetMode)
        }
    }

    private fun observeCurrentTrackLikeStatus(mediaItem: MediaItem?) {
        currentLikeObserverJob?.cancel()
        currentLikeObserverJob = null

        val trackId = mediaItem?.mediaId?.takeIf { it.isNotBlank() }
        if (trackId == null) {
            latestObservedLikeTrackId = null
            latestObservedTrackLiked = null
            if (currentTrackLiked) {
                currentTrackLiked = false
                invalidateCustomLayout()
            }
            return
        }

        val initialLiked = mediaItem.mediaMetadata.extras?.getBoolean(MediaItemConverter.META_IS_LIKED, false) ?: false
        latestObservedLikeTrackId = trackId
        latestObservedTrackLiked = initialLiked
        if (currentTrackLiked != initialLiked) {
            currentTrackLiked = initialLiked
            invalidateCustomLayout()
        }

        currentLikeObserverJob = serviceScope.launch {
            libraryEngine.observeTrackLikeStatus(trackId)
                .collect { persistedLiked ->
                    val resolved = persistedLiked ?: initialLiked
                    if (player.currentMediaItem?.mediaId != trackId) return@collect
                    latestObservedLikeTrackId = trackId
                    latestObservedTrackLiked = resolved
                    if (likeToggleFence.isInFlight(trackId)) return@collect
                    if (currentTrackLiked != resolved) {
                        currentTrackLiked = resolved
                        invalidateCustomLayout()
                    }
                }
        }
    }

    private fun invalidateCustomLayout() {
        mediaSession?.setCustomLayout(createCustomLayoutList())
    }

    private fun createCustomLayoutList(): List<CommandButton> {
        val (shuffleIcon, shuffleLabel) = resolveShuffleButtonSpec(player.shuffleModeEnabled)
        val repeatIcon = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> R.drawable.ic_material_repeat_one
            Player.REPEAT_MODE_ALL -> R.drawable.ic_material_repeat_all
            else -> R.drawable.ic_material_repeat_off
        }
        val (likeIcon, likeLabel) = resolveLikeButtonSpec(currentTrackLiked)

        @Suppress("DEPRECATION")
        return listOf(
            CommandButton.Builder().setSessionCommand(SessionCommand(CUSTOM_COMMAND_LIKE, Bundle.EMPTY)).setIconResId(likeIcon).setDisplayName(likeLabel).setEnabled(true).build(),
            CommandButton.Builder().setSessionCommand(SessionCommand(CUSTOM_COMMAND_SHUFFLE, Bundle.EMPTY)).setIconResId(shuffleIcon).setDisplayName(shuffleLabel).setEnabled(true).build(),
            CommandButton.Builder().setSessionCommand(SessionCommand(CUSTOM_COMMAND_REPEAT, Bundle.EMPTY)).setIconResId(repeatIcon).setDisplayName("Repeat").setEnabled(true).build()
        )
    }

    private fun updateReplayGainForMediaItem(mediaItem: MediaItem?) {
        val extras = mediaItem?.mediaMetadata?.extras
        val mimeType = extras?.getString(MediaControllerManager.META_MIME_TYPE)
            ?: mediaItem?.localConfiguration?.mimeType
            ?: player.audioFormat?.sampleMimeType
            ?: ""
        val isLossless = isLosslessMimeType(mimeType)
        val bitrateKbps = player.audioFormat?.bitrate?.takeIf { it > 0 }?.div(1000) ?: 0
        adaptiveDspEngine.setInputStreamInfo(
            codec = codecLabelFor(mimeType),
            isLossless = isLossless,
            bitrateKbps = bitrateKbps
        )

        val trackDb = if (extras?.containsKey(MediaControllerManager.META_REPLAYGAIN_TRACK_DB) == true) {
            extras.getDouble(MediaControllerManager.META_REPLAYGAIN_TRACK_DB)
        } else null
        val albumDb = if (extras?.containsKey(MediaControllerManager.META_REPLAYGAIN_ALBUM_DB) == true) {
            extras.getDouble(MediaControllerManager.META_REPLAYGAIN_ALBUM_DB)
        } else null
        val trackPeak = if (extras?.containsKey(MediaControllerManager.META_REPLAYGAIN_TRACK_PEAK) == true) {
            extras.getDouble(MediaControllerManager.META_REPLAYGAIN_TRACK_PEAK)
        } else null
        val albumPeak = if (extras?.containsKey(MediaControllerManager.META_REPLAYGAIN_ALBUM_PEAK) == true) {
            extras.getDouble(MediaControllerManager.META_REPLAYGAIN_ALBUM_PEAK)
        } else null

        currentTrackGainDb = trackDb
        currentAlbumGainDb = albumDb
        currentTrackPeak = trackPeak
        currentAlbumPeak = albumPeak

        val isSequential = !player.shuffleModeEnabled && isPlayingAlbumSequentially()
        adaptiveDspEngine.setReplayGainTrackData(
            trackGainDb = trackDb,
            albumGainDb = albumDb,
            trackPeak = trackPeak,
            albumPeak = albumPeak,
            isSequentialAlbumPlay = isSequential
        )
        syncOffloadOnTrackTransition()
    }

    @OptIn(UnstableApi::class)
    private fun syncOffloadOnTrackTransition() {
        val wantOffload = shouldAllowOffload()
        if (wantOffload == lastOffloadEnabled) {
            syncSignalPathOutputState(isOffload = wantOffload)
            return
        }
        if (offloadTransitionJob?.isActive == true) return
        lastOffloadEnabled = wantOffload
        val offloadMode = if (wantOffload) {
            AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        } else {
            AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setAudioOffloadPreferences(
                AudioOffloadPreferences.Builder()
                    .setAudioOffloadMode(offloadMode)
                    .build()
            )
            .build()
        syncSignalPathOutputState(isOffload = wantOffload)
    }

    private fun isLosslessMimeType(mimeType: String): Boolean {
        val lower = mimeType.lowercase()
        return lower.contains("flac") || lower.contains("wav") || lower.contains("alac") || lower.contains("aiff")
    }

    private fun isPlayingAlbumSequentially(): Boolean {
        val currentItem = player.currentMediaItem ?: return false
        val currentAlbum = currentItem.mediaMetadata.albumTitle?.toString() ?: return false
        if (currentAlbum.isBlank()) return false

        val currentIndex = player.currentMediaItemIndex
        if (currentIndex < 0) return false
        val nextItem = if (currentIndex + 1 < player.mediaItemCount) player.getMediaItemAt(currentIndex + 1) else null
        val prevItem = if (currentIndex - 1 >= 0) player.getMediaItemAt(currentIndex - 1) else null

        val nextMatches = nextItem?.mediaMetadata?.albumTitle?.toString()?.equals(currentAlbum, ignoreCase = true) == true
        val prevMatches = prevItem?.mediaMetadata?.albumTitle?.toString()?.equals(currentAlbum, ignoreCase = true) == true
        return nextMatches || prevMatches
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onDestroy() {
        // Must precede release(): an in-flight offload transition is suspended in a delay(), and
        // cancelling the scope resumes it into its terminal-volume restore. Touching a released
        // player there would crash on teardown (issue #53).
        isPlayerReleased = true
        codecErrorRetryJob?.cancel()
        codecErrorRetryJob = null
        currentLikeObserverJob?.cancel()
        currentLikeObserverJob = null
        offloadTransitionJob?.cancel()
        offloadTransitionJob = null
        audioDeviceCallback?.let { callback ->
            (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
                ?.unregisterAudioDeviceCallback(callback)
        }
        audioDeviceCallback = null
        playbackWidgetUpdater.detach()

        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun <T> runAsyncFuture(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        serviceScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    block()
                }
            } catch (ce: CancellationException) {
                future.cancel(false)
                throw ce
            } catch (e: Throwable) {
                future.setException(e)
                return@launch
            }

            val oldPolicy = StrictMode.allowThreadDiskReads()
            try {
                val oldWritePolicy = StrictMode.allowThreadDiskWrites()
                try {
                    future.set(result)
                } finally {
                    StrictMode.setThreadPolicy(oldWritePolicy)
                }
            } finally {
                StrictMode.setThreadPolicy(oldPolicy)
            }
        }
        return future
    }

    private inner class CustomMediaLibrarySessionCallback : MediaLibrarySession.Callback {
        @OptIn(UnstableApi::class)
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(CUSTOM_COMMAND_LIKE, Bundle.EMPTY))
                .add(SessionCommand(CUSTOM_COMMAND_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(CUSTOM_COMMAND_REPEAT, Bundle.EMPTY))
                .add(SessionCommand(ACTION_LOAD_PEQ, Bundle.EMPTY))
                .add(SessionCommand(ACTION_SET_ACOUSTIC_ENV, Bundle.EMPTY))
                .build()
            @Suppress("DEPRECATION")
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setCustomLayout(createCustomLayoutList())
                .build()
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CUSTOM_COMMAND_LIKE -> {
                    val currentItem = player.currentMediaItem
                        ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                    val previousLiked = currentTrackLiked
                    val track = MediaItemConverter.toAudioTrack(currentItem).copy(isLiked = previousLiked)
                    val ticket = likeToggleFence.begin(track.id, previousLiked)
                    val optimisticLiked = !previousLiked
                    currentTrackLiked = optimisticLiked
                    invalidateCustomLayout()

                    val future = SettableFuture.create<SessionResult>()
                    serviceScope.launch {
                        try {
                            val persistedLiked = withContext(Dispatchers.IO) {
                                libraryEngine.toggleTrackLikeStatus(track)
                            }
                            val completion = likeToggleFence.completeSuccess(
                                trackId = track.id,
                                generation = ticket.generation,
                                persistedLiked = persistedLiked
                            )
                            if (completion.isLatest &&
                                player.currentMediaItem?.mediaId == track.id
                            ) {
                                currentTrackLiked = completion.rollbackLiked
                                invalidateCustomLayout()
                            }
                            if (!completion.hasInFlight) {
                                reconcileLikeStatusFromDb(track.id, completion.rollbackLiked)
                            }
                            future.set(SessionResult(SessionResult.RESULT_SUCCESS))
                        } catch (ce: CancellationException) {
                            val settled = likeToggleFence.cancel(track.id, ticket.generation)
                            if (settled) {
                                reconcileLikeStatusOnSettle(track.id, previousLiked)
                            }
                            future.cancel(false)
                            throw ce
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to toggle like for active media item", e)
                            val completion = likeToggleFence.completeFailure(
                                trackId = track.id,
                                generation = ticket.generation
                            )
                            if (completion.isLatest &&
                                player.currentMediaItem?.mediaId == track.id
                            ) {
                                currentTrackLiked = completion.rollbackLiked
                                invalidateCustomLayout()
                            }
                            if (!completion.hasInFlight) {
                                reconcileLikeStatusFromDb(track.id, completion.rollbackLiked)
                            }
                            future.set(SessionResult(SessionError.ERROR_UNKNOWN))
                        }
                    }
                    return future
                }
                CUSTOM_COMMAND_SHUFFLE -> {
                    player.shuffleModeEnabled = !player.shuffleModeEnabled
                    invalidateCustomLayout()
                }
                CUSTOM_COMMAND_REPEAT -> {
                    player.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    invalidateCustomLayout()
                }
                ACTION_LOAD_PEQ -> {
                    val rawText = args.getString("peq_raw_text") ?: ""
                    val profileName = args.getString("peq_profile_name") ?: "Custom Nexus Shape"
                    loadAutoEqPreset(rawText, profileName)
                    invalidateCustomLayout()
                }
                ACTION_SET_ACOUSTIC_ENV -> {
                    val modeName = args.getString(EXTRA_ACOUSTIC_ENV_MODE) ?: AcousticEnvironmentMode.STUDIO.name
                    val mode = runCatching { AcousticEnvironmentMode.valueOf(modeName) }
                        .getOrDefault(AcousticEnvironmentMode.STUDIO)
                    adaptiveDspEngine.setAcousticEnvironmentMode(mode)
                    syncOffloadWithDspIfChanged()
                    serviceScope.launch {
                        playbackPrefs.saveAcousticEnvironmentMode(mode.name)
                    }
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val rootItem = mediaBrowseTree.getRootItem()
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            return runAsyncFuture {
                val children = mediaBrowseTree.getChildren(parentId, page, pageSize)
                LibraryResult.ofItemList(ImmutableList.copyOf(children), params)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            return runAsyncFuture {
                val item = mediaBrowseTree.getItem(mediaId)
                if (item != null) {
                    LibraryResult.ofItem(item, null)
                } else {
                    LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                }
            }
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            return runAsyncFuture {
                val count = mediaBrowseTree.searchCount(query)
                session.notifySearchResultChanged(browser, query, count, params)
                LibraryResult.ofVoid(params)
            }
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            return runAsyncFuture {
                val results = mediaBrowseTree.search(query, page, pageSize)
                LibraryResult.ofItemList(ImmutableList.copyOf(results), params)
            }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            resolvePlayableItemsSynchronously(mediaItems)?.let { fastResolved ->
                return Futures.immediateFuture(fastResolved)
            }

            return runAsyncFuture {
                val voiceQuery = mediaItems.firstOrNull()?.requestMetadata?.searchQuery
                if (!voiceQuery.isNullOrBlank()) {
                    return@runAsyncFuture mediaBrowseTree.resolveVoiceQuery(voiceQuery)
                }

                val resolvedList = mutableListOf<MediaItem>()
                for (item in mediaItems) {
                    val direct = resolveSinglePlayableItem(item)
                    if (direct != null) {
                        resolvedList.add(direct)
                        continue
                    }
                    val expanded = mediaBrowseTree.expandItemToTracks(item)
                    if (expanded.isNotEmpty()) {
                        resolvedList.addAll(expanded)
                    } else {
                        resolvedList.add(item)
                    }
                }
                resolvedList
            }
        }

        @Suppress("OVERRIDE_DEPRECATION")
        @Deprecated("Deprecated in Java", ReplaceWith("onPlaybackResumption(mediaSession, controller)"))
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            return runAsyncFuture {
                if (player.mediaItemCount > 0) {
                    MediaSession.MediaItemsWithStartPosition(
                        emptyList(),
                        player.currentMediaItemIndex,
                        player.currentPosition
                    )
                } else {
                    val defaultTracks = mediaBrowseTree.resolveVoiceQuery("")
                    MediaSession.MediaItemsWithStartPosition(
                        defaultTracks,
                        0,
                        0L
                    )
                }
            }
        }

        override fun onSubscribe(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }
    }
}

/**
 * Synchronous fast-path resolver for [AudioPlayerService]'s `onAddMediaItems`.
 *
 * When a controller (such as [MediaControllerManager]) submits already-playable tracks with
 * populated URIs, returning them synchronously avoids invoking [MediaBrowseTree.expandItemToTracks]
 * on every item (which previously triggered O(N^2) Room queries on the service main looper).
 * Returns `null` if any item requires voice search or browse-container expansion.
 */
internal fun resolveWakeModeForUri(uri: android.net.Uri?): Int {
    val scheme = uri?.scheme?.lowercase() ?: return C.WAKE_MODE_LOCAL
    return when (scheme) {
        "http", "https", "navidrome", "rtsp", "rtmp" -> C.WAKE_MODE_NETWORK
        else -> C.WAKE_MODE_LOCAL
    }
}

internal fun resolvePlayableItemsSynchronously(mediaItems: List<MediaItem>): List<MediaItem>? {
    if (mediaItems.isEmpty()) return emptyList()
    if (!mediaItems.first().requestMetadata.searchQuery.isNullOrBlank()) return null

    val resolved = ArrayList<MediaItem>(mediaItems.size)
    for (item in mediaItems) {
        val direct = resolveSinglePlayableItem(item) ?: return null
        resolved.add(direct)
    }
    return resolved
}

private fun resolveSinglePlayableItem(item: MediaItem): MediaItem? {
    val mediaId = item.mediaId
    if (isBrowseContainerOrLookupId(mediaId)) return null

    val localUri = item.localConfiguration?.uri
    if (localUri != null && localUri != android.net.Uri.EMPTY) {
        return item
    }
    val requestUri = item.requestMetadata.mediaUri
    if (requestUri != null && requestUri != android.net.Uri.EMPTY) {
        return item.buildUpon().setUri(requestUri).build()
    }
    return null
}

private fun isBrowseContainerOrLookupId(mediaId: String): Boolean {
    return mediaId == com.tigerplayer.engine.library.MediaBrowseConstants.CATEGORY_HEAVY_ROTATION ||
        mediaId == com.tigerplayer.engine.library.MediaBrowseConstants.CATEGORY_DAY_LIST ||
        mediaId.startsWith(com.tigerplayer.engine.library.MediaBrowseConstants.PREFIX_ALBUM) ||
        mediaId.startsWith(com.tigerplayer.engine.library.MediaBrowseConstants.PREFIX_ARTIST) ||
        mediaId.startsWith(com.tigerplayer.engine.library.MediaBrowseConstants.PREFIX_PLAYLIST) ||
        mediaId.startsWith(com.tigerplayer.engine.library.MediaBrowseConstants.PREFIX_FOLDER) ||
        mediaId.startsWith(com.tigerplayer.engine.library.MediaBrowseConstants.PREFIX_TRACK)
}

data class AutoEqParseResult(
    val profile: PeqProfile,
    val warnings: List<String> = emptyList()
)

object AutoEqParser {
    fun parse(rawText: String, profileName: String): PeqProfile =
        parseWithDiagnostics(rawText, profileName).profile

    fun parseWithDiagnostics(rawText: String, profileName: String): AutoEqParseResult {
        var preamp = 0f
        val bands = mutableListOf<PeqBand>()
        val warnings = mutableListOf<String>()

        rawText.lines().forEachIndexed { index, rawLine ->
            val lineNumber = index + 1
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEachIndexed

            when {
                trimmed.startsWith("Preamp:") -> {
                    val valueStr = trimmed.substringAfter("Preamp:")
                        .substringBefore("dB")
                        .trim()
                        .replace(',', '.')
                    val parsedPreamp = valueStr.toFloatOrNull()
                    if (parsedPreamp == null || !parsedPreamp.isFinite()) {
                        warnings += "Line $lineNumber: invalid preamp value '$valueStr'"
                    } else {
                        preamp = parsedPreamp
                    }
                }
                trimmed.startsWith("Filter") -> {
                    val parts = trimmed.split(Regex("\\s+"))
                    if (parts.size < 4) {
                        warnings += "Line $lineNumber: truncated Filter directive"
                        return@forEachIndexed
                    }
                    val type = parts[3]
                    val fcLabelIdx = parts.indexOf("Fc")
                    if (fcLabelIdx == -1 || fcLabelIdx + 1 >= parts.size) {
                        warnings += "Line $lineNumber: missing Fc frequency"
                        return@forEachIndexed
                    }
                    val freqStr = parts[fcLabelIdx + 1].replace(',', '.')
                    val freq = freqStr.toFloatOrNull()
                    if (freq == null || !freq.isFinite() || freq <= 0f) {
                        warnings += "Line $lineNumber: invalid Fc frequency '$freqStr'"
                        return@forEachIndexed
                    }

                    val gainLabelIdx = parts.indexOf("Gain")
                    if (gainLabelIdx == -1 || gainLabelIdx + 1 >= parts.size) {
                        warnings += "Line $lineNumber: missing Gain value"
                        return@forEachIndexed
                    }
                    val gainStr = parts[gainLabelIdx + 1].replace(',', '.')
                    val gain = gainStr.toFloatOrNull()
                    if (gain == null || !gain.isFinite()) {
                        warnings += "Line $lineNumber: invalid Gain value '$gainStr'"
                        return@forEachIndexed
                    }

                    val qLabelIdx = parts.indexOf("Q")
                    val q = if (qLabelIdx != -1) {
                        if (qLabelIdx + 1 >= parts.size) {
                            warnings += "Line $lineNumber: missing Q value; defaulting to 1.0"
                            1.0f
                        } else {
                            val qStr = parts[qLabelIdx + 1].replace(',', '.')
                            val parsedQ = qStr.toFloatOrNull()
                            if (parsedQ == null || !parsedQ.isFinite() || parsedQ <= 0f) {
                                warnings += "Line $lineNumber: invalid Q value '$qStr'; defaulting to 1.0"
                                1.0f
                            } else {
                                parsedQ
                            }
                        }
                    } else {
                        1.0f
                    }

                    bands.add(PeqBand(type, freq, gain, q))
                }
            }
        }
        return AutoEqParseResult(
            profile = PeqProfile(profileName, preamp, bands, rawText),
            warnings = warnings
        )
    }
}
