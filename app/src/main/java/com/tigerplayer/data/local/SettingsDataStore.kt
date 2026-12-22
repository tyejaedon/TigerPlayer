package com.tigerplayer.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { LIGHT, DARK, SYSTEM }

enum class TigerAccentStyle {
    NEON_RED,
    NEON_ORANGE,
    CYBER_CYAN,
    TOXIC_LIME,
    SPECTRAL_VIOLET
}

enum class DefaultPlayerView {
    ARTWORK_3D,
    FLUID_VORTEX,
    SONIC_PRISM
}

enum class VisualizerPaletteMode {
    ALBUM_ART,
    DEFAULT_NEON
}

enum class SkipShortAudio {
    OFF,
    BELOW_30_SECONDS,
    BELOW_60_SECONDS;

    val minDurationMs: Long
        get() = when (this) {
            OFF -> 0L
            BELOW_30_SECONDS -> 30_000L
            BELOW_60_SECONDS -> 60_000L
        }
}

enum class PrismSpectralAnalysis {
    BANDPASS,
    FFT
}

enum class AudioReactiveHapticsProfile {
    SUBTLE,
    BALANCED,
    AGGRESSIVE
}

enum class ReplayGainMode {
    OFF,
    TRACK,
    ALBUM,
    SMART
}

enum class CrossfeedPreset(
    val displayName: String,
    val description: String,
    val cutoffHz: Float,
    val delayMicros: Float,
    val feedGain: Float
) {
    OFF(
        displayName = "Bypass / Off",
        description = "Default pure stereo with zero crossfeed processing.",
        cutoffHz = 700f,
        delayMicros = 0f,
        feedGain = 0f
    ),
    SUBTLE(
        displayName = "Subtle",
        description = "Natural crossfeed for modern wide mixes (-12 dB feed, 260 us ITD).",
        cutoffHz = 700f,
        delayMicros = 260f,
        feedGain = 0.25f
    ),
    CLASSIC_STUDIO(
        displayName = "Classic Studio",
        description = "Bauer/Linkwitz stage for vintage hard-panned stereo masters (-8.5 dB feed, 300 us ITD).",
        cutoffHz = 700f,
        delayMicros = 300f,
        feedGain = 0.375f
    )
}

enum class CoverScreenEqPreset(val displayName: String) {
    NEURAL_ADAPTIVE("Neural Adaptive"),
    NIGHT_DRIVE("Night Drive"),
    PURE_VOCAL("Pure Vocal"),
    STUDIO_FLAT("Studio Flat"),
    TRANSPARENCY("Transparency (SpaceBuds Z)")
}

data class TigerSettingsState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val pureAmoledBlack: Boolean = false,
    val disablePip: Boolean = false,
    val accentStyle: TigerAccentStyle = TigerAccentStyle.NEON_RED,
    val defaultPlayerView: DefaultPlayerView = DefaultPlayerView.ARTWORK_3D,
    val crossfadeDurationSec: Int = 0,
    val gaplessPlayback: Boolean = true,
    val queueAlbumFromSelectedTrack: Boolean = true,
    val infinitePlayEnabled: Boolean = true,
    val audioReactiveHaptics: Boolean = false,
    val audioReactiveHapticsProfile: AudioReactiveHapticsProfile = AudioReactiveHapticsProfile.BALANCED,
    val skipShortAudio: SkipShortAudio = SkipShortAudio.OFF,
    val routeToSystemDecoderDsp: Boolean = true,
    val resumeOnBluetoothConnect: Boolean = true,
    val resumeOnWiredHeadsetConnect: Boolean = false,
    val prismEnabled: Boolean = false,
    val prismVocals: Float = 1f,
    val prismBeats: Float = 1f,
    val prismInstruments: Float = 1f,
    val prismSpectralAnalysis: PrismSpectralAnalysis = PrismSpectralAnalysis.FFT,
    val replayGainMode: ReplayGainMode = ReplayGainMode.SMART,
    val replayGainPreampDb: Float = 0f,
    val replayGainPreventClipping: Boolean = true,
    val crossfeedPreset: CrossfeedPreset = CrossfeedPreset.OFF,
    val coverScreenVolume: Float = 1f,
    val coverScreenEqPreset: CoverScreenEqPreset = CoverScreenEqPreset.NEURAL_ADAPTIVE,
    val coverScreenPreviewMode: Boolean = false,
    val coverScreenAlbumCarousel: Boolean = true,
    val fetchOnlineArtwork: Boolean = true,
    val autoApplyDeviceEq: Boolean = true,
    val autoDetectAutoEq: Boolean = true,
    val preferredTargetCurve: String = "Harman Over-Ear 2018",
    val autoDownloadLyrics: Boolean = false,
    val visualizerSensitivity: Float = 1f,
    val visualizerPaletteMode: VisualizerPaletteMode = VisualizerPaletteMode.ALBUM_ART,
    val waveformSensitivity: Float = 1f,
    val lastfmScrobbleEnabled: Boolean = true,
    val lastfmNowPlayingEnabled: Boolean = true,
    val lastfmScrobbleRemote: Boolean = false
)

@Singleton
class SettingsDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {

    val settingsFlow: Flow<TigerSettingsState> = dataStore.data.map { prefs ->
        TigerSettingsState(
            themeMode = enumOrDefault(prefs[THEME_MODE], ThemeMode.SYSTEM),
            pureAmoledBlack = prefs[PURE_AMOLED_BLACK] ?: false,
            disablePip = prefs[DISABLE_PIP] ?: false,
            accentStyle = enumOrDefault(prefs[ACCENT_STYLE], TigerAccentStyle.NEON_RED),
            defaultPlayerView = enumOrDefault(prefs[DEFAULT_PLAYER_VIEW], DefaultPlayerView.ARTWORK_3D),
            crossfadeDurationSec = (prefs[CROSSFADE_DURATION_SEC] ?: 0).coerceIn(0, 12),
            gaplessPlayback = prefs[GAPLESS_PLAYBACK] ?: true,
            queueAlbumFromSelectedTrack = prefs[QUEUE_ALBUM_FROM_SELECTED_TRACK] ?: true,
            infinitePlayEnabled = prefs[INFINITE_PLAY_ENABLED] ?: true,
            audioReactiveHaptics = prefs[AUDIO_REACTIVE_HAPTICS] ?: false,
            audioReactiveHapticsProfile = enumOrDefault(
                prefs[AUDIO_REACTIVE_HAPTICS_PROFILE],
                AudioReactiveHapticsProfile.BALANCED
            ),
            skipShortAudio = enumOrDefault(prefs[SKIP_SHORT_AUDIO], SkipShortAudio.OFF),
            routeToSystemDecoderDsp = prefs[ROUTE_TO_SYSTEM_DECODER_DSP] ?: true,
            resumeOnBluetoothConnect = prefs[RESUME_ON_BLUETOOTH_CONNECT] ?: true,
            resumeOnWiredHeadsetConnect = prefs[RESUME_ON_WIRED_CONNECT] ?: false,
            prismEnabled = prefs[PRISM_ENABLED] ?: false,
            prismVocals = (prefs[PRISM_VOCALS] ?: 1f).coerceIn(0f, 1f),
            prismBeats = (prefs[PRISM_BEATS] ?: 1f).coerceIn(0f, 1f),
            prismInstruments = (prefs[PRISM_INSTRUMENTS] ?: 1f).coerceIn(0f, 1f),
            prismSpectralAnalysis = enumOrDefault(prefs[PRISM_SPECTRAL_ANALYSIS], PrismSpectralAnalysis.FFT),
            replayGainMode = enumOrDefault(prefs[REPLAY_GAIN_MODE], ReplayGainMode.SMART),
            replayGainPreampDb = (prefs[REPLAY_GAIN_PREAMP_DB] ?: 0f).coerceIn(-15f, 15f),
            replayGainPreventClipping = prefs[REPLAY_GAIN_PREVENT_CLIPPING] ?: true,
            crossfeedPreset = enumOrDefault(prefs[CROSSFEED_PRESET], CrossfeedPreset.OFF),
            coverScreenVolume = prefs[COVER_SCREEN_VOLUME]
                ?.takeIf { it.isFinite() }
                ?.coerceIn(0f, 1f)
                ?: 1f,
            coverScreenEqPreset = enumOrDefault(
                prefs[COVER_SCREEN_EQ_PRESET],
                CoverScreenEqPreset.NEURAL_ADAPTIVE
            ),
            coverScreenPreviewMode = prefs[COVER_SCREEN_PREVIEW_MODE] ?: false,
            coverScreenAlbumCarousel = prefs[COVER_SCREEN_ALBUM_CAROUSEL] ?: true,
            fetchOnlineArtwork = prefs[FETCH_ONLINE_ARTWORK] ?: true,
            autoApplyDeviceEq = prefs[AUTO_APPLY_DEVICE_EQ] ?: true,
            autoDetectAutoEq = prefs[AUTO_DETECT_AUTOEQ] ?: true,
            preferredTargetCurve = prefs[PREFERRED_TARGET_CURVE] ?: "Harman Over-Ear 2018",
            autoDownloadLyrics = prefs[AUTO_DOWNLOAD_LYRICS] ?: false,
            visualizerSensitivity = (prefs[VISUALIZER_SENSITIVITY] ?: 1f).coerceIn(0.5f, 2.0f),
            visualizerPaletteMode = enumOrDefault(prefs[VISUALIZER_PALETTE_MODE], VisualizerPaletteMode.ALBUM_ART),
            waveformSensitivity = (prefs[WAVEFORM_SENSITIVITY] ?: 1f).coerceIn(0.5f, 2.0f),
            lastfmScrobbleEnabled = prefs[LASTFM_SCROBBLE_ENABLED] ?: true,
            lastfmNowPlayingEnabled = prefs[LASTFM_NOW_PLAYING_ENABLED] ?: true,
            lastfmScrobbleRemote = prefs[LASTFM_SCROBBLE_REMOTE] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    suspend fun setPureAmoledBlack(enabled: Boolean) {
        dataStore.edit { it[PURE_AMOLED_BLACK] = enabled }
    }

    suspend fun setDisablePip(disabled: Boolean) {
        dataStore.edit { it[DISABLE_PIP] = disabled }
    }

    suspend fun setAccentStyle(style: TigerAccentStyle) {
        dataStore.edit { it[ACCENT_STYLE] = style.name }
    }

    suspend fun setDefaultPlayerView(view: DefaultPlayerView) {
        dataStore.edit { it[DEFAULT_PLAYER_VIEW] = view.name }
    }

    suspend fun setCrossfadeDurationSec(seconds: Int) {
        dataStore.edit { it[CROSSFADE_DURATION_SEC] = seconds.coerceIn(0, 12) }
    }

    suspend fun setGaplessPlayback(enabled: Boolean) {
        dataStore.edit { it[GAPLESS_PLAYBACK] = enabled }
    }

    suspend fun setQueueAlbumFromSelectedTrack(enabled: Boolean) {
        dataStore.edit { it[QUEUE_ALBUM_FROM_SELECTED_TRACK] = enabled }
    }

    suspend fun setInfinitePlayEnabled(enabled: Boolean) {
        dataStore.edit { it[INFINITE_PLAY_ENABLED] = enabled }
    }

    suspend fun setAudioReactiveHaptics(enabled: Boolean) {
        dataStore.edit { it[AUDIO_REACTIVE_HAPTICS] = enabled }
    }

    suspend fun setAudioReactiveHapticsProfile(profile: AudioReactiveHapticsProfile) {
        dataStore.edit { it[AUDIO_REACTIVE_HAPTICS_PROFILE] = profile.name }
    }

    suspend fun setSkipShortAudio(option: SkipShortAudio) {
        dataStore.edit { it[SKIP_SHORT_AUDIO] = option.name }
    }

    suspend fun setRouteToSystemDecoderDsp(enabled: Boolean) {
        dataStore.edit { it[ROUTE_TO_SYSTEM_DECODER_DSP] = enabled }
    }

    suspend fun setResumeOnBluetoothConnect(enabled: Boolean) {
        dataStore.edit { it[RESUME_ON_BLUETOOTH_CONNECT] = enabled }
    }

    suspend fun setResumeOnWiredHeadsetConnect(enabled: Boolean) {
        dataStore.edit { it[RESUME_ON_WIRED_CONNECT] = enabled }
    }

    suspend fun setPrismEnabled(enabled: Boolean) {
        dataStore.edit { it[PRISM_ENABLED] = enabled }
    }

    suspend fun setPrismMix(vocals: Float, beats: Float, instruments: Float) {
        dataStore.edit {
            it[PRISM_VOCALS] = vocals.coerceIn(0f, 1f)
            it[PRISM_BEATS] = beats.coerceIn(0f, 1f)
            it[PRISM_INSTRUMENTS] = instruments.coerceIn(0f, 1f)
        }
    }

    suspend fun setPrismSpectralAnalysis(mode: PrismSpectralAnalysis) {
        dataStore.edit { it[PRISM_SPECTRAL_ANALYSIS] = mode.name }
    }

    suspend fun setReplayGainMode(mode: ReplayGainMode) {
        dataStore.edit { it[REPLAY_GAIN_MODE] = mode.name }
    }

    suspend fun setReplayGainPreampDb(preampDb: Float) {
        dataStore.edit { it[REPLAY_GAIN_PREAMP_DB] = preampDb.coerceIn(-15f, 15f) }
    }

    suspend fun setReplayGainPreventClipping(enabled: Boolean) {
        dataStore.edit { it[REPLAY_GAIN_PREVENT_CLIPPING] = enabled }
    }

    suspend fun setCoverScreenVolume(volume: Float) {
        dataStore.edit {
            it[COVER_SCREEN_VOLUME] = volume.takeIf { value -> value.isFinite() }
                ?.coerceIn(0f, 1f)
                ?: 1f
        }
    }

    suspend fun setCoverScreenEqPreset(preset: CoverScreenEqPreset) {
        dataStore.edit { it[COVER_SCREEN_EQ_PRESET] = preset.name }
    }

    suspend fun setCoverScreenPreviewMode(enabled: Boolean) {
        dataStore.edit { it[COVER_SCREEN_PREVIEW_MODE] = enabled }
    }

    suspend fun setCoverScreenAlbumCarousel(enabled: Boolean) {
        dataStore.edit { it[COVER_SCREEN_ALBUM_CAROUSEL] = enabled }
    }

    suspend fun setFetchOnlineArtwork(enabled: Boolean) {
        dataStore.edit { it[FETCH_ONLINE_ARTWORK] = enabled }
    }

    suspend fun setAutoApplyDeviceEq(enabled: Boolean) {
        dataStore.edit { it[AUTO_APPLY_DEVICE_EQ] = enabled }
    }

    suspend fun setAutoDetectAutoEq(enabled: Boolean) {
        dataStore.edit { it[AUTO_DETECT_AUTOEQ] = enabled }
    }

    suspend fun setPreferredTargetCurve(curve: String) {
        dataStore.edit { it[PREFERRED_TARGET_CURVE] = curve }
    }

    suspend fun setAutoDownloadLyrics(enabled: Boolean) {
        dataStore.edit { it[AUTO_DOWNLOAD_LYRICS] = enabled }
    }

    suspend fun setVisualizerSensitivity(sensitivity: Float) {
        dataStore.edit { it[VISUALIZER_SENSITIVITY] = sensitivity.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setVisualizerPaletteMode(mode: VisualizerPaletteMode) {
        dataStore.edit { it[VISUALIZER_PALETTE_MODE] = mode.name }
    }

    suspend fun setWaveformSensitivity(sensitivity: Float) {
        dataStore.edit { it[WAVEFORM_SENSITIVITY] = sensitivity.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setLastfmScrobbleEnabled(enabled: Boolean) {
        dataStore.edit { it[LASTFM_SCROBBLE_ENABLED] = enabled }
    }

    suspend fun setLastfmNowPlayingEnabled(enabled: Boolean) {
        dataStore.edit { it[LASTFM_NOW_PLAYING_ENABLED] = enabled }
    }

    suspend fun setLastfmScrobbleRemote(enabled: Boolean) {
        dataStore.edit { it[LASTFM_SCROBBLE_REMOTE] = enabled }
    }

    suspend fun setCrossfeedPreset(preset: CrossfeedPreset) {
        dataStore.edit { it[CROSSFEED_PRESET] = preset.name }
    }

    suspend fun resetToDefaults() {
        dataStore.edit { it.clear() }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(value: String?, default: T): T {
        if (value.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(value) }.getOrDefault(default)
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PURE_AMOLED_BLACK = booleanPreferencesKey("pure_amoled_black")
        val DISABLE_PIP = booleanPreferencesKey("disable_pip")
        val ACCENT_STYLE = stringPreferencesKey("accent_style")
        val DEFAULT_PLAYER_VIEW = stringPreferencesKey("default_player_view")
        val CROSSFADE_DURATION_SEC = intPreferencesKey("crossfade_duration_sec")
        val GAPLESS_PLAYBACK = booleanPreferencesKey("gapless_playback")
        val QUEUE_ALBUM_FROM_SELECTED_TRACK = booleanPreferencesKey("queue_album_from_selected_track")
        val INFINITE_PLAY_ENABLED = booleanPreferencesKey("infinite_play_enabled")
        val AUDIO_REACTIVE_HAPTICS = booleanPreferencesKey("audio_reactive_haptics")
        val AUDIO_REACTIVE_HAPTICS_PROFILE = stringPreferencesKey("audio_reactive_haptics_profile")
        val SKIP_SHORT_AUDIO = stringPreferencesKey("skip_short_audio")
        val ROUTE_TO_SYSTEM_DECODER_DSP = booleanPreferencesKey("route_to_system_decoder_dsp")
        val RESUME_ON_BLUETOOTH_CONNECT = booleanPreferencesKey("resume_on_bluetooth_connect")
        val RESUME_ON_WIRED_CONNECT = booleanPreferencesKey("resume_on_wired_connect")
        val PRISM_ENABLED = booleanPreferencesKey("prism_enabled")
        val PRISM_VOCALS = floatPreferencesKey("prism_vocals")
        val PRISM_BEATS = floatPreferencesKey("prism_beats")
        val PRISM_INSTRUMENTS = floatPreferencesKey("prism_instruments")
        val PRISM_SPECTRAL_ANALYSIS = stringPreferencesKey("prism_spectral_analysis")
        val REPLAY_GAIN_MODE = stringPreferencesKey("replay_gain_mode")
        val REPLAY_GAIN_PREAMP_DB = floatPreferencesKey("replay_gain_preamp_db")
        val REPLAY_GAIN_PREVENT_CLIPPING = booleanPreferencesKey("replay_gain_prevent_clipping")
        val COVER_SCREEN_VOLUME = floatPreferencesKey("cover_screen_volume")
        val COVER_SCREEN_EQ_PRESET = stringPreferencesKey("cover_screen_eq_preset")
        val COVER_SCREEN_PREVIEW_MODE = booleanPreferencesKey("cover_screen_preview_mode")
        val COVER_SCREEN_ALBUM_CAROUSEL = booleanPreferencesKey("cover_screen_album_carousel")
        val FETCH_ONLINE_ARTWORK = booleanPreferencesKey("fetch_online_artwork")
        val AUTO_APPLY_DEVICE_EQ = booleanPreferencesKey("auto_apply_device_eq")
        val AUTO_DETECT_AUTOEQ = booleanPreferencesKey("auto_detect_autoeq")
        val PREFERRED_TARGET_CURVE = stringPreferencesKey("preferred_target_curve")
        val AUTO_DOWNLOAD_LYRICS = booleanPreferencesKey("auto_download_lyrics")
        val VISUALIZER_SENSITIVITY = floatPreferencesKey("visualizer_sensitivity")
        val VISUALIZER_PALETTE_MODE = stringPreferencesKey("visualizer_palette_mode")
        val WAVEFORM_SENSITIVITY = floatPreferencesKey("waveform_sensitivity")
        val LASTFM_SCROBBLE_ENABLED = booleanPreferencesKey("lastfm_scrobble_enabled")
        val LASTFM_NOW_PLAYING_ENABLED = booleanPreferencesKey("lastfm_now_playing_enabled")
        val LASTFM_SCROBBLE_REMOTE = booleanPreferencesKey("lastfm_scrobble_remote")
        val CROSSFEED_PRESET = stringPreferencesKey("crossfeed_preset")
    }
}
