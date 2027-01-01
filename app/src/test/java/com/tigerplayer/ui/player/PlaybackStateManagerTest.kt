package com.tigerplayer.ui.player

import androidx.media3.common.Player
import com.tigerplayer.data.local.CoverScreenEqPreset
import com.tigerplayer.data.local.PlaybackPrefs
import com.tigerplayer.data.local.SettingsDataStore
import com.tigerplayer.data.local.TigerSettingsState
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.model.Lyrics
import com.tigerplayer.data.repository.AudioRepository
import com.tigerplayer.data.repository.SpotifyPlaybackStatus
import com.tigerplayer.engine.AdaptiveDspEngine
import com.tigerplayer.engine.AudioReactiveFrame
import com.tigerplayer.engine.MetadataEngine
import com.tigerplayer.engine.PlaybackEngine
import com.tigerplayer.engine.StatsEngine
import com.tigerplayer.engine.WaveformEngine
import com.tigerplayer.service.MediaControllerManager
import com.tigerplayer.utils.BluetoothDeviceInfo
import com.tigerplayer.utils.BluetoothDeviceManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStateManagerTest {

    private val dispatcher = StandardTestDispatcher()
    private val testScope = TestScope(dispatcher)

    private val playbackEngine = mockk<PlaybackEngine>(relaxed = true)
    private val mediaControllerManager = mockk<MediaControllerManager>(relaxed = true)
    private val metadataEngine = mockk<MetadataEngine>(relaxed = true)
    private val statsEngine = mockk<StatsEngine>(relaxed = true)
    private val waveformEngine = mockk<WaveformEngine>(relaxed = true)
    private val adaptiveDspEngine = mockk<AdaptiveDspEngine>(relaxed = true)
    private val settingsDataStore = mockk<SettingsDataStore>(relaxed = true)
    private val playbackPrefs = mockk<PlaybackPrefs>(relaxed = true)
    private val audioRepository = mockk<AudioRepository>(relaxed = true)
    private val bluetoothDeviceManager = mockk<BluetoothDeviceManager>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)

        every { playbackEngine.spotifyPlaybackState } returns MutableStateFlow(null)
        every { playbackEngine.spotifyReauthRequired } returns MutableStateFlow(false)
        every { playbackEngine.spotifyPlaybackStatus } returns MutableStateFlow(SpotifyPlaybackStatus.Idle)
        every { playbackEngine.getQueueSnapshotFlow() } returns flowOf(MediaControllerManager.QueueSnapshot())

        every { mediaControllerManager.isPlaying } returns MutableStateFlow(false)
        every { mediaControllerManager.currentPosition } returns MutableStateFlow(0L)
        every { mediaControllerManager.shuffleModeEnabled } returns MutableStateFlow(false)
        every { mediaControllerManager.repeatMode } returns MutableStateFlow(Player.REPEAT_MODE_OFF)
        every { mediaControllerManager.volume } returns MutableStateFlow(1f)
        every { mediaControllerManager.playbackSpeed } returns MutableStateFlow(1f)
        every { mediaControllerManager.pitch } returns MutableStateFlow(1f)

        every { metadataEngine.currentLyrics } returns MutableStateFlow(Lyrics.None)
        every { metadataEngine.currentArtistImageUrl } returns MutableStateFlow(null)
        every { metadataEngine.editedTracksFlow } returns kotlinx.coroutines.flow.MutableSharedFlow()

        every { adaptiveDspEngine.audioReactiveFrame } returns MutableStateFlow(AudioReactiveFrame())
        every { settingsDataStore.settingsFlow } returns MutableStateFlow(TigerSettingsState())
        every { bluetoothDeviceManager.connectedDevice } returns MutableStateFlow(BluetoothDeviceInfo())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createManager(): PlaybackStateManager = PlaybackStateManager(
        playbackEngine = playbackEngine,
        mediaControllerManager = mediaControllerManager,
        metadataEngine = metadataEngine,
        statsEngine = statsEngine,
        waveformEngine = waveformEngine,
        adaptiveDspEngine = adaptiveDspEngine,
        settingsDataStore = settingsDataStore,
        playbackPrefs = playbackPrefs,
        audioRepository = audioRepository,
        bluetoothDeviceManager = bluetoothDeviceManager,
        coroutineScope = testScope
    )

    @Test
    fun `cover screen volume is normalized persisted and applied to media controller`() = runTest(dispatcher) {
        val manager = createManager()
        advanceUntilIdle()

        manager.setCoverScreenVolume(0.55f)
        advanceUntilIdle()

        assertEquals(0.55f, manager.playbackState.value.coverScreenVolume, 0.001f)
        coVerify(exactly = 1) { settingsDataStore.setCoverScreenVolume(0.55f) }
        verify(exactly = 1) { mediaControllerManager.setVolume(0.55f) }

        manager.setCoverScreenVolume(Float.NaN)
        advanceUntilIdle()
        assertEquals(1f, manager.playbackState.value.coverScreenVolume, 0f)
    }

    @Test
    fun `playAll with tracks initiates playback from first index`() = runTest(dispatcher) {
        val manager = createManager()
        val track = AudioTrack(
            id = "track-1",
            title = "Test",
            artist = "Artist",
            album = "Album",
            uri = mockk(relaxed = true),
            artworkUri = mockk(relaxed = true),
            durationMs = 120_000L,
            mimeType = "audio/mp3"
        )
        val tracks = listOf(track)

        manager.playAll(tracks)
        verify(exactly = 1) { playbackEngine.disableShuffleAndRepeat() }
        verify(exactly = 1) { playbackEngine.setPlaylistAndPlay(tracks, 0) }
    }

    @Test
    fun `playAll with startIndex disables shuffle and repeat and clamps index`() = runTest(dispatcher) {
        val manager = createManager()
        val tracks = listOf("1", "2", "3").map { id ->
            AudioTrack(
                id = id,
                title = "Track $id",
                artist = "Artist",
                album = "Album",
                uri = mockk(relaxed = true),
                artworkUri = mockk(relaxed = true),
                durationMs = 120_000L,
                mimeType = "audio/mp3"
            )
        }

        manager.playAll(tracks, startIndex = 2)
        verify(exactly = 1) { playbackEngine.disableShuffleAndRepeat() }
        verify(exactly = 1) { playbackEngine.setPlaylistAndPlay(tracks, 2) }

        manager.playAll(tracks, startIndex = 99)
        verify(exactly = 2) { playbackEngine.disableShuffleAndRepeat() }
        verify(exactly = 2) { playbackEngine.setPlaylistAndPlay(tracks, 2) }

        manager.playAll(tracks, startIndex = -3)
        verify(exactly = 3) { playbackEngine.disableShuffleAndRepeat() }
        verify(exactly = 1) { playbackEngine.setPlaylistAndPlay(tracks, 0) }

        manager.playAll(emptyList(), startIndex = 0)
        verify(exactly = 3) { playbackEngine.disableShuffleAndRepeat() }
    }

    @Test
    fun `playAll with empty list does nothing`() = runTest(dispatcher) {
        val manager = createManager()

        manager.playAll(emptyList())
        verify(exactly = 0) { playbackEngine.setPlaylistAndPlay(any(), any()) }
    }

    @Test
    fun `playback speed normalization adheres to policy`() = runTest(dispatcher) {
        val manager = createManager()
        advanceUntilIdle()

        manager.setPlaybackSpeed(1.5f)
        advanceUntilIdle()

        verify(exactly = 1) { mediaControllerManager.setPlaybackParameters(1.5f, 1f) }

        manager.setPlaybackSpeed(5.0f) // exceeds MAX_VALUE 2.0f
        advanceUntilIdle()
        verify(exactly = 1) { mediaControllerManager.setPlaybackParameters(2.0f, 1f) }
    }

    @Test
    fun `queue management actions delegate to playback engine`() = runTest(dispatcher) {
        val manager = createManager()
        val track = AudioTrack(
            id = "q-1",
            title = "Queue Track",
            artist = "Artist",
            album = "Album",
            uri = mockk(relaxed = true),
            artworkUri = mockk(relaxed = true),
            durationMs = 90_000L,
            mimeType = "audio/mp3"
        )

        manager.addToQueue(track)
        verify(exactly = 1) { playbackEngine.addToQueue(track) }

        manager.addNextToQueue(track)
        verify(exactly = 1) { playbackEngine.playNext(track) }

        manager.removeFromQueue(2)
        verify(exactly = 1) { playbackEngine.removeFromQueue(2) }

        manager.clearQueue()
        verify(exactly = 1) { playbackEngine.clearQueue() }

        manager.moveQueueItem(0, 3)
        verify(exactly = 1) { playbackEngine.moveQueueItem(0, 3) }
    }

    @Test
    fun `sleep timer controls delegate to playback engine`() = runTest(dispatcher) {
        val manager = createManager()

        manager.setSleepTimerDuration(30)
        verify(exactly = 1) { playbackEngine.setSleepTimerDuration(30) }

        manager.setSleepTimerEndOfTrack()
        verify(exactly = 1) { playbackEngine.setSleepTimerEndOfTrack() }

        manager.setSleepTimerEndOfQueue()
        verify(exactly = 1) { playbackEngine.setSleepTimerEndOfQueue() }

        manager.cancelSleepTimer()
        verify(exactly = 1) { playbackEngine.cancelSleepTimer() }
    }

    @Test
    fun `seekTo immediately updates currentPosition state and delegates to playback engine`() = runTest(dispatcher) {
        val manager = createManager()
        advanceUntilIdle()

        manager.seekTo(45_000L)
        advanceUntilIdle()

        assertEquals(45_000L, manager.currentPosition.value)
        verify(exactly = 1) { playbackEngine.seekTo(45_000L, any()) }
    }

    @Test
    fun `currentTrack isLiked updates reactively when audioRepository emits changes`() = runTest(dispatcher) {
        val initialTrack = AudioTrack(
            id = "track-1",
            title = "Song",
            artist = "Artist",
            album = "Album",
            uri = mockk(relaxed = true),
            artworkUri = mockk(relaxed = true),
            durationMs = 180_000L,
            mimeType = "audio/mpeg",
            isLocal = true,
            isRemote = false,
            isLiked = false
        )
        val queueFlow = MutableStateFlow(
            MediaControllerManager.QueueSnapshot(tracks = listOf(initialTrack), currentIndex = 0)
        )
        val likeFlow = MutableStateFlow<Boolean?>(false)
        every { playbackEngine.getQueueSnapshotFlow() } returns queueFlow
        every { audioRepository.observeTrackLikeStatus("track-1") } returns likeFlow

        val manager = createManager()
        advanceUntilIdle()
        assertEquals(false, manager.playbackState.value.currentTrack?.isLiked)

        likeFlow.value = true
        advanceUntilIdle()
        assertEquals(true, manager.playbackState.value.currentTrack?.isLiked)

        likeFlow.value = false
        advanceUntilIdle()
        assertEquals(false, manager.playbackState.value.currentTrack?.isLiked)
    }

    @Test
    fun `async high-res artwork update preserves fresh isLiked state`() = runTest(dispatcher) {
        val initialTrack = AudioTrack(
            id = "track-art",
            title = "Song",
            artist = "Artist",
            album = "Album",
            uri = mockk(relaxed = true),
            artworkUri = mockk(relaxed = true),
            durationMs = 180_000L,
            mimeType = "audio/mpeg",
            isLocal = true,
            isRemote = false,
            isLiked = false
        )
        val highResUri = mockk<android.net.Uri>(relaxed = true)
        val queueFlow = MutableStateFlow(
            MediaControllerManager.QueueSnapshot(tracks = listOf(initialTrack), currentIndex = 0)
        )
        val likeFlow = MutableStateFlow<Boolean?>(false)
        val artworkGate = kotlinx.coroutines.CompletableDeferred<android.net.Uri?>()
        every { playbackEngine.getQueueSnapshotFlow() } returns queueFlow
        every { audioRepository.observeTrackLikeStatus("track-art") } returns likeFlow
        coEvery { metadataEngine.resolveTrackArtwork(initialTrack) } coAnswers { artworkGate.await() }

        val manager = createManager()
        advanceUntilIdle()
        likeFlow.value = true
        advanceUntilIdle()
        assertEquals(true, manager.playbackState.value.currentTrack?.isLiked)

        artworkGate.complete(highResUri)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            kotlinx.coroutines.withTimeout(2_000L) {
                manager.playbackState.first { it.currentTrack?.artworkUri == highResUri }
            }
        }

        assertEquals(true, manager.playbackState.value.currentTrack?.isLiked)
        assertEquals(highResUri, manager.playbackState.value.currentTrack?.artworkUri)
    }

    @Test
    fun `updateCurrentTrackLikeStatus updates matching track without clobbering artworkUri`() = runTest(dispatcher) {
        val artUri = mockk<android.net.Uri>(relaxed = true)
        val initialTrack = AudioTrack(
            id = "track-like-only",
            title = "Song",
            artist = "Artist",
            album = "Album",
            uri = mockk(relaxed = true),
            artworkUri = artUri,
            durationMs = 180_000L,
            mimeType = "audio/mpeg",
            isLiked = false
        )
        every { playbackEngine.getQueueSnapshotFlow() } returns MutableStateFlow(
            MediaControllerManager.QueueSnapshot(tracks = listOf(initialTrack), currentIndex = 0)
        )

        val manager = createManager()
        advanceUntilIdle()

        manager.updateCurrentTrackLikeStatus("other-track", true)
        assertEquals(false, manager.playbackState.value.currentTrack?.isLiked)

        manager.updateCurrentTrackLikeStatus("track-like-only", true)
        assertEquals(true, manager.playbackState.value.currentTrack?.isLiked)
        assertEquals(artUri, manager.playbackState.value.currentTrack?.artworkUri)
    }

    @Test
    fun `notification like button uses distinct filled and outline icons and labels`() {
        val (likedIcon, likedLabel) = com.tigerplayer.service.AudioPlayerService.resolveLikeButtonSpec(true)
        val (unlikedIcon, unlikedLabel) = com.tigerplayer.service.AudioPlayerService.resolveLikeButtonSpec(false)

        assertEquals(com.tigerplayer.R.drawable.ic_material_favorite_on, likedIcon)
        assertEquals("Unlike", likedLabel)
        assertEquals(com.tigerplayer.R.drawable.ic_material_favorite_off, unlikedIcon)
        assertEquals("Like", unlikedLabel)
    }
}
