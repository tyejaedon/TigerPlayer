package com.tigerplayer.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDataStoreTest {

    private class InMemoryPreferencesDataStore(
        initial: Preferences = emptyPreferences()
    ) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)
        private val lock = Mutex()

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            return lock.withLock {
                val updated = transform(state.value)
                state.value = updated
                updated
            }
        }
    }

    @Test
    fun persists_and_reads_control_matrix_preferences() {
        runBlocking {
            val settingsDataStore = SettingsDataStore(InMemoryPreferencesDataStore())

            settingsDataStore.setThemeMode(ThemeMode.DARK)
            settingsDataStore.setPureAmoledBlack(true)
            settingsDataStore.setAccentStyle(TigerAccentStyle.TOXIC_LIME)
            settingsDataStore.setDefaultPlayerView(DefaultPlayerView.SONIC_PRISM)
            settingsDataStore.setCrossfadeDurationSec(9)
            assertEquals(true, settingsDataStore.settingsFlow.first().queueAlbumFromSelectedTrack)
            assertEquals(true, settingsDataStore.settingsFlow.first().infinitePlayEnabled)
            settingsDataStore.setGaplessPlayback(false)
            settingsDataStore.setQueueAlbumFromSelectedTrack(false)
            settingsDataStore.setInfinitePlayEnabled(false)
            settingsDataStore.setAudioReactiveHaptics(true)
            settingsDataStore.setSkipShortAudio(SkipShortAudio.BELOW_60_SECONDS)
            settingsDataStore.setResumeOnBluetoothConnect(false)
            settingsDataStore.setResumeOnWiredHeadsetConnect(true)

            val snapshot = settingsDataStore.settingsFlow.first()

            assertEquals(ThemeMode.DARK, snapshot.themeMode)
            assertEquals(true, snapshot.pureAmoledBlack)
            assertEquals(TigerAccentStyle.TOXIC_LIME, snapshot.accentStyle)
            assertEquals(DefaultPlayerView.SONIC_PRISM, snapshot.defaultPlayerView)
            assertEquals(9, snapshot.crossfadeDurationSec)
            assertEquals(false, snapshot.gaplessPlayback)
            assertEquals(false, snapshot.queueAlbumFromSelectedTrack)
            assertEquals(false, snapshot.infinitePlayEnabled)
            assertEquals(true, snapshot.audioReactiveHaptics)
            assertEquals(SkipShortAudio.BELOW_60_SECONDS, snapshot.skipShortAudio)
            assertEquals(false, snapshot.resumeOnBluetoothConnect)
            assertEquals(true, snapshot.resumeOnWiredHeadsetConnect)
        }
    }

    @Test
    fun persists_cover_screen_volume_and_eq_preset_with_safe_coercion() {
        runBlocking {
            val settingsDataStore = SettingsDataStore(InMemoryPreferencesDataStore())

            settingsDataStore.setCoverScreenVolume(0.64f)
            settingsDataStore.setCoverScreenEqPreset(CoverScreenEqPreset.NIGHT_DRIVE)
            val persisted = settingsDataStore.settingsFlow.first()

            assertEquals(0.64f, persisted.coverScreenVolume, 0.001f)
            assertEquals(CoverScreenEqPreset.NIGHT_DRIVE, persisted.coverScreenEqPreset)

            settingsDataStore.setCoverScreenVolume(Float.NaN)
            assertEquals(1f, settingsDataStore.settingsFlow.first().coverScreenVolume, 0f)

            settingsDataStore.setCoverScreenVolume(1.5f)
            assertEquals(1f, settingsDataStore.settingsFlow.first().coverScreenVolume, 0f)
        }
    }

    @Test
    fun falls_back_for_unknown_cover_screen_eq_preset_and_invalid_volume() {
        runBlocking {
            val initial = mutablePreferencesOf(
                floatPreferencesKey("cover_screen_volume") to Float.NaN,
                stringPreferencesKey("cover_screen_eq_preset") to "FUTURE_PRESET"
            )
            val settingsDataStore = SettingsDataStore(InMemoryPreferencesDataStore(initial))

            val snapshot = settingsDataStore.settingsFlow.first()

            assertEquals(1f, snapshot.coverScreenVolume, 0f)
            assertEquals(CoverScreenEqPreset.NEURAL_ADAPTIVE, snapshot.coverScreenEqPreset)
        }
    }

    @Test
    fun persists_and_reads_visualizer_and_waveform_preferences() {
        runBlocking {
            val settingsDataStore = SettingsDataStore(InMemoryPreferencesDataStore())

            settingsDataStore.setVisualizerSensitivity(1.5f)
            settingsDataStore.setVisualizerPaletteMode(VisualizerPaletteMode.DEFAULT_NEON)
            settingsDataStore.setWaveformSensitivity(1.8f)

            val snapshot = settingsDataStore.settingsFlow.first()

            assertEquals(1.5f, snapshot.visualizerSensitivity, 0.001f)
            assertEquals(VisualizerPaletteMode.DEFAULT_NEON, snapshot.visualizerPaletteMode)
            assertEquals(1.8f, snapshot.waveformSensitivity, 0.001f)
        }
    }

    @Test
    fun persists_and_defaults_crossfeed_preset_with_safe_fallback() {
        runBlocking {
            val defaultStore = SettingsDataStore(InMemoryPreferencesDataStore())
            assertEquals(CrossfeedPreset.OFF, defaultStore.settingsFlow.first().crossfeedPreset)

            defaultStore.setCrossfeedPreset(CrossfeedPreset.SUBTLE)
            assertEquals(CrossfeedPreset.SUBTLE, defaultStore.settingsFlow.first().crossfeedPreset)

            defaultStore.setCrossfeedPreset(CrossfeedPreset.CLASSIC_STUDIO)
            assertEquals(CrossfeedPreset.CLASSIC_STUDIO, defaultStore.settingsFlow.first().crossfeedPreset)

            val fallbackStore = SettingsDataStore(
                InMemoryPreferencesDataStore(
                    mutablePreferencesOf(stringPreferencesKey("crossfeed_preset") to "UNKNOWN_CROSSFEED")
                )
            )
            assertEquals(CrossfeedPreset.OFF, fallbackStore.settingsFlow.first().crossfeedPreset)
        }
    }
}
