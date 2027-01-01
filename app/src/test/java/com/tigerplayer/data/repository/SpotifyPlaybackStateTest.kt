package com.tigerplayer.data.repository

import com.tigerplayer.data.local.SpotifyPrefs
import com.tigerplayer.data.remote.api.SpotifyApiService
import com.tigerplayer.data.remote.model.SpotifyAlbum
import com.tigerplayer.data.remote.model.SpotifyArtistSimplified
import com.tigerplayer.data.remote.model.SpotifyImage
import com.tigerplayer.data.remote.model.SpotifyTrack
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Coverage for issues #169 and #170.
 *
 * Requesting Spotify playback publishes an optimistic placeholder before the Spotify app confirms
 * anything. That placeholder must carry real metadata when the caller has it, must never echo a
 * raw base62 Spotify id at the user, and must never survive a failed or unconfirmed connection.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SpotifyPlaybackStateTest {

    private val apiService = mockk<SpotifyApiService>(relaxed = true)

    // A real auth manager over explicit prefs/api mocks — matching SpotifyAuthManagerTest. Mocking
    // the manager itself does not survive Robolectric's classloader. An UnconfinedTestDispatcher
    // runs the manager's internal persistence coroutine eagerly/synchronously, so no test in this
    // class races a real background dispatcher.
    private val authManager = authManagerWithPersistedSession()

    /** Records interactions and lets a test drive the App Remote callbacks by hand. */
    private class FakeAppRemoteClient(override val isSupported: Boolean = true) : SpotifyAppRemoteClient {
        var connectCalls = 0
        var connected = false
        val playedUris = mutableListOf<String>()

        override val isConnected: Boolean
            get() = connected

        private var onConnectionChanged: ((Boolean) -> Unit)? = null
        private var onPlayerStateChanged: ((SpotifyRemotePlayerState?) -> Unit)? = null
        private var onConnectionFailed: ((Throwable) -> Unit)? = null
        private var commandErrorListener: ((Throwable) -> Unit)? = null

        /** When set, [connect] immediately reports failure, as a missing Spotify app would. */
        var failOnConnect: Throwable? = null

        override fun setCommandErrorListener(listener: ((Throwable) -> Unit)?) {
            commandErrorListener = listener
        }

        override fun connect(
            clientId: String,
            redirectUri: String,
            onConnectionChanged: (Boolean) -> Unit,
            onPlayerStateChanged: (SpotifyRemotePlayerState?) -> Unit,
            onConnectionFailed: (Throwable) -> Unit
        ) {
            connectCalls++
            this.onConnectionChanged = onConnectionChanged
            this.onPlayerStateChanged = onPlayerStateChanged
            this.onConnectionFailed = onConnectionFailed
            failOnConnect?.let {
                connected = false
                onConnectionChanged(false)
                onConnectionFailed(it)
            }
        }

        fun completeConnection() {
            connected = true
            onConnectionChanged?.invoke(true)
        }

        fun simulateUnexpectedDisconnect() {
            connected = false
        }

        fun emitCommandError(throwable: Throwable) {
            commandErrorListener?.invoke(throwable)
        }

        fun emitPlayerState(state: SpotifyRemotePlayerState?) = onPlayerStateChanged?.invoke(state)

        override fun disconnect() {
            connected = false
        }
        override fun play(uri: String) { playedUris += uri }
        override fun pause() = Unit
        override fun resume() = Unit
        override fun skipNext() = Unit
        override fun skipPrevious() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun toggleShuffle() = Unit
        override fun toggleRepeat() = Unit
    }

    private fun repository(
        client: SpotifyAppRemoteClient,
        dispatcher: TestDispatcher,
        authManager: SpotifyAuthManager = this.authManager
    ) =
        SpotifyRepository(apiService, authManager, client, dispatcher)

    private fun authManagerWithPersistedSession(
        accessToken: String? = null,
        grantedScope: String? = null
    ): SpotifyAuthManager {
        val prefs = mockk<SpotifyPrefs>(relaxed = true)
        every { prefs.accessToken } returns flowOf(accessToken)
        every { prefs.tokenTimestamp } returns flowOf(accessToken?.let { System.currentTimeMillis() })
        every { prefs.refreshToken } returns flowOf(null)
        every { prefs.grantedScope } returns flowOf(grantedScope)
        return SpotifyAuthManager(prefs, mockk(relaxed = true), UnconfinedTestDispatcher())
    }

    private fun spotifyTrack(
        id: String = "6habFhsOp2NvshLv26DqMb",
        name: String = "Bohemian Rhapsody",
        durationMs: Long = 354_000L
    ) = SpotifyTrack(
        id = id,
        name = name,
        uri = "spotify:track:$id",
        durationMs = durationMs,
        popularity = 80,
        artists = listOf(SpotifyArtistSimplified("a1", "Queen", "spotify:artist:a1")),
        album = SpotifyAlbum(
            id = "al1",
            name = "A Night at the Opera",
            uri = "spotify:album:al1",
            images = listOf(SpotifyImage("https://img.example/cover.jpg", 640, 640)),
            artists = listOf(SpotifyArtistSimplified("a1", "Queen", "spotify:artist:a1")),
            totalTracks = 12,
            releaseDate = "1975-11-21"
        )
    )

    private fun remoteState(
        trackUri: String = "spotify:track:6habFhsOp2NvshLv26DqMb"
    ) = SpotifyRemotePlayerState(
        trackUri = trackUri,
        trackName = "Bohemian Rhapsody",
        artistName = "Queen",
        albumName = "A Night at the Opera",
        durationMs = 354_000L,
        positionMs = 1_200L,
        isPaused = false,
        isShuffling = false
    )

    // --- issue #169: the placeholder must carry real metadata ---

    @Test
    fun `playing a known track shows its real title artist and duration immediately`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = repository(FakeAppRemoteClient(), dispatcher)

        repo.playTrack(spotifyTrack())

        val state = requireNotNull(repo.spotifyPlaybackState.value)
        assertEquals("Bohemian Rhapsody", state.track.title)
        assertEquals("Queen", state.track.artist)
        assertEquals("A Night at the Opera", state.track.album)
        assertEquals(354_000L, state.track.durationMs)
        assertTrue("state is not yet confirmed by the Spotify app", state.isOptimistic)
    }

    @Test
    fun `a placeholder never shows the raw spotify id as the title`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = repository(FakeAppRemoteClient(), dispatcher)

        repo.playUri("spotify:track:6habFhsOp2NvshLv26DqMb")

        val title = repo.spotifyPlaybackState.value!!.track.title
        assertEquals("Spotify track", title)
        assertFalse("must not echo the base62 id", title.contains("6habFhsOp2NvshLv26DqMb"))
    }

    @Test
    fun `a collection placeholder uses the display name it was given`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = repository(FakeAppRemoteClient(), dispatcher)

        repo.playCollection("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M", "Today's Top Hits")

        assertEquals("Today's Top Hits", repo.spotifyPlaybackState.value!!.track.title)
    }

    @Test
    fun `a real player state event replaces the optimistic placeholder`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        client.completeConnection()
        client.emitPlayerState(remoteState())

        val state = repo.spotifyPlaybackState.value!!
        assertFalse(state.isOptimistic)
        assertEquals(1_200L, state.positionMs)
        assertEquals(354_000L, state.track.durationMs)
        assertEquals("A Night at the Opera", state.track.album)
    }

    // --- issue #170: failures must surface and must not leave a stuck placeholder ---

    @Test
    fun `a failed connection reports an error and clears the stuck placeholder`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient().apply { failOnConnect = IllegalStateException("no app") }
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())

        assertNull("the placeholder must not linger at 0:00", repo.spotifyPlaybackState.value)
        assertNotNull(repo.connectionError.value)
        assertFalse(repo.isConnected.value)
    }

    @Test
    fun `an explicit app remote authorization failure points to spotify app readiness instead of web token reauth`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient().apply {
            failOnConnect = IllegalStateException(
                "Explicit user authorization is required to use Spotify. The user has to complete the auth-flow to allow the app to use Spotify on their behalf"
            )
        }
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())

        val error = requireNotNull(repo.connectionError.value)
        assertTrue(error.contains("Premium"))
        assertTrue(error.contains("SHA-1"))
        assertFalse(error.contains("disconnect Spotify", ignoreCase = true))
        assertNull(repo.spotifyPlaybackState.value)
    }

    @Test
    fun `a known legacy session without app remote scope asks for reauthorization before connecting`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val legacyAuthManager = authManagerWithPersistedSession(
            accessToken = "access-1",
            grantedScope = "playlist-read-private user-library-read"
        )
        val repo = repository(client, dispatcher, legacyAuthManager)

        repo.playTrack(spotifyTrack())

        assertEquals(
            "Spotify playback needs one-time reauthorization. In Settings > Connected Accounts, disconnect Spotify, then sign in again.",
            repo.connectionError.value
        )
        assertTrue("the old session should be rejected before any IPC connect attempt", client.connectCalls == 0)
        assertNull(repo.spotifyPlaybackState.value)
    }

    @Test
    fun `playback that is never confirmed times out instead of sticking forever`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        client.completeConnection() // connects, but the Spotify app never emits a player state

        assertNotNull("still optimistic before the timeout", repo.spotifyPlaybackState.value)

        advanceTimeBy(20_000L)

        assertNull(repo.spotifyPlaybackState.value)
        assertNotNull(repo.connectionError.value)
    }

    @Test
    fun `confirmed playback is not torn down by the watchdog`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        client.completeConnection()
        client.emitPlayerState(remoteState())

        advanceTimeBy(60_000L)

        assertNotNull(repo.spotifyPlaybackState.value)
        assertNull(repo.connectionError.value)
    }

    @Test
    fun `a confirmed player state clears a previous failure message`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        advanceTimeBy(20_000L)
        assertNotNull(repo.connectionError.value)

        client.completeConnection()
        client.emitPlayerState(remoteState())

        assertNull(repo.connectionError.value)
    }

    @Test
    fun `a build without app remote support reports it rather than showing a placeholder`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient(isSupported = false)
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())

        assertNull(repo.spotifyPlaybackState.value)
        assertNotNull(repo.connectionError.value)
        assertTrue("no connection should be attempted", client.connectCalls == 0)
    }

    @Test
    fun `a queued uri is played once the connection completes`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        assertTrue("nothing can be played before connecting", client.playedUris.isEmpty())

        client.completeConnection()

        assertEquals(listOf("spotify:track:6habFhsOp2NvshLv26DqMb"), client.playedUris)
    }

    @Test
    fun `clearing the error acknowledges it so it is not shown twice`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient().apply { failOnConnect = IllegalStateException("no app") }
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        assertNotNull(repo.connectionError.value)

        repo.clearConnectionError()

        assertNull(repo.connectionError.value)
    }

    @Test
    fun `disconnecting drops any optimistic state`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        repo.disconnect()

        assertNull(repo.spotifyPlaybackState.value)
        assertFalse(repo.isConnected.value)
    }

    // --- issue #201: reauthRequired state visibility and clearing ---

    @Test
    fun `a legacy session without app remote scope sets reauthRequired flag`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val legacyAuthManager = authManagerWithPersistedSession(
            accessToken = "access-1",
            grantedScope = "playlist-read-private user-library-read"
        )
        val repo = repository(client, dispatcher, legacyAuthManager)

        repo.playTrack(spotifyTrack())

        assertTrue("reauthRequired must be true when web reauth is needed", repo.reauthRequired.value)
        assertNotNull(repo.connectionError.value)
    }

    @Test
    fun `a successful connection clears the reauthRequired flag`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val legacyAuthManager = authManagerWithPersistedSession(
            accessToken = "access-1",
            grantedScope = "playlist-read-private user-library-read"
        )
        val repo = repository(client, dispatcher, legacyAuthManager)

        repo.playTrack(spotifyTrack())
        assertTrue("initially set to true for legacy session", repo.reauthRequired.value)

        // Now simulate a successful connection after reauth
        val freshAuthManager = authManagerWithPersistedSession(
            accessToken = "access-2",
            grantedScope = "playlist-read-private user-library-read app-remote-control"
        )
        val freshRepo = repository(client, dispatcher, freshAuthManager)

        freshRepo.playTrack(spotifyTrack())
        client.completeConnection()
        client.emitPlayerState(remoteState())

        assertFalse("reauthRequired must be cleared after successful connection", freshRepo.reauthRequired.value)
        assertNull(freshRepo.connectionError.value)
    }

    @Test
    fun `clearing the connection error also clears reauthRequired`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val legacyAuthManager = authManagerWithPersistedSession(
            accessToken = "access-1",
            grantedScope = "playlist-read-private"
        )
        val repo = repository(client, dispatcher, legacyAuthManager)

        repo.playTrack(spotifyTrack())
        assertTrue("reauthRequired is set with reauth error", repo.reauthRequired.value)

        repo.clearConnectionError()

        assertFalse("reauthRequired must be cleared", repo.reauthRequired.value)
        assertNull(repo.connectionError.value)
    }

    @Test
    fun `non-reauth connection errors do not set reauthRequired`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient().apply { failOnConnect = IllegalStateException("no app") }
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())

        assertFalse("reauthRequired must be false for non-reauth errors", repo.reauthRequired.value)
        assertNotNull(repo.connectionError.value)
        assertFalse(repo.connectionError.value?.contains("reauthorization", ignoreCase = true) ?: true)
    }

    // --- issue #605: structured progress, command error callbacks, classification & retry ---

    private class CouldNotFindSpotifyApp : Exception("Spotify app missing")
    private class NotLoggedInException : Exception("Not logged in")
    private class OfflineModeException : Exception("Offline mode enabled")
    private class UnsupportedFeatureVersionException : Exception("App version too old")
    private class SpotifyDisconnectedException : Exception("IPC disconnected")

    @Test
    fun `playbackStatus transitions Connecting to StartingPlayback to Ready`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        assertEquals(SpotifyPlaybackStatus.Idle, repo.playbackStatus.value)

        repo.playTrack(spotifyTrack())
        assertEquals(
            SpotifyPlaybackStatus.Connecting("Bohemian Rhapsody"),
            repo.playbackStatus.value
        )

        client.completeConnection()
        assertEquals(
            SpotifyPlaybackStatus.StartingPlayback("Bohemian Rhapsody"),
            repo.playbackStatus.value
        )

        client.emitPlayerState(remoteState())
        assertEquals(SpotifyPlaybackStatus.Ready, repo.playbackStatus.value)
    }

    @Test
    fun `command error callback clears optimistic state and surfaces structured Error`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        client.completeConnection()
        client.emitCommandError(IllegalStateException("Spotify Premium required for playback"))

        assertNull(repo.spotifyPlaybackState.value)
        val status = repo.playbackStatus.value as SpotifyPlaybackStatus.Error
        assertEquals(SpotifyErrorCode.PREMIUM_REQUIRED, status.code)
        assertFalse(status.canRetry)
    }

    @Test
    fun `classifies distinct Spotify App Remote exception types`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cases = listOf(
            CouldNotFindSpotifyApp() to SpotifyErrorCode.APP_NOT_INSTALLED,
            NotLoggedInException() to SpotifyErrorCode.NOT_LOGGED_IN,
            OfflineModeException() to SpotifyErrorCode.OFFLINE_MODE,
            UnsupportedFeatureVersionException() to SpotifyErrorCode.UNSUPPORTED_VERSION,
            SpotifyDisconnectedException() to SpotifyErrorCode.DISCONNECTED
        )

        for ((error, expectedCode) in cases) {
            val client = FakeAppRemoteClient().apply { failOnConnect = error }
            val repo = repository(client, dispatcher)
            repo.playTrack(spotifyTrack())
            val status = repo.playbackStatus.value as SpotifyPlaybackStatus.Error
            assertEquals("Expected $expectedCode for ${error.javaClass.simpleName}", expectedCode, status.code)
        }
    }

    @Test
    fun `stale disconnected remote reconnects before issuing play`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient()
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        client.completeConnection()
        assertEquals(1, client.connectCalls)
        assertEquals(1, client.playedUris.size)

        // Simulate Spotify process death without an explicit disconnect() callback
        client.simulateUnexpectedDisconnect()
        repo.playTrack(spotifyTrack(id = "secondTrack", name = "Second"))

        assertEquals("must reconnect when underlying remote reports disconnected", 2, client.connectCalls)
        client.completeConnection()
        assertEquals(listOf("spotify:track:6habFhsOp2NvshLv26DqMb", "spotify:track:secondTrack"), client.playedUris)
    }

    @Test
    fun `retryLastPlayback replays last track and dismissPlaybackError resets Error to Idle`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient().apply { failOnConnect = OfflineModeException() }
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        assertEquals(SpotifyErrorCode.OFFLINE_MODE, (repo.playbackStatus.value as SpotifyPlaybackStatus.Error).code)

        repo.dismissPlaybackError()
        assertEquals(SpotifyPlaybackStatus.Idle, repo.playbackStatus.value)
        assertNull(repo.connectionError.value)

        // Clear fault and retry
        client.failOnConnect = null
        repo.retryLastPlayback()
        assertEquals(SpotifyPlaybackStatus.Connecting("Bohemian Rhapsody"), repo.playbackStatus.value)
        client.completeConnection()
        assertEquals(listOf("spotify:track:6habFhsOp2NvshLv26DqMb"), client.playedUris)
    }

    @Test
    fun `consumeConnectionErrorMessage clears toast text without dismissing status banner`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client = FakeAppRemoteClient().apply { failOnConnect = NotLoggedInException() }
        val repo = repository(client, dispatcher)

        repo.playTrack(spotifyTrack())
        assertNotNull(repo.connectionError.value)
        assertEquals(SpotifyErrorCode.NOT_LOGGED_IN, (repo.playbackStatus.value as SpotifyPlaybackStatus.Error).code)

        repo.consumeConnectionErrorMessage()

        assertNull(repo.connectionError.value)
        assertEquals(SpotifyErrorCode.NOT_LOGGED_IN, (repo.playbackStatus.value as SpotifyPlaybackStatus.Error).code)
    }
}
