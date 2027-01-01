package com.tigerplayer.data.repository

import android.net.Uri
import android.util.Log
import com.tigerplayer.BuildConfig
import com.tigerplayer.data.model.Artist
import com.tigerplayer.data.model.ArtistSource
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.remote.api.SpotifyApiService
import com.tigerplayer.data.remote.model.SpotifyAlbum
import com.tigerplayer.data.remote.model.SpotifyImage
import com.tigerplayer.data.remote.model.SpotifyPlaylist
import com.tigerplayer.data.remote.model.SpotifyTrack
import com.tigerplayer.di.IoDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class SpotifyPlaybackState(
    val track: AudioTrack,
    val isPlaying: Boolean,
    val positionMs: Long,
    val isShuffleEnabled: Boolean = false,
    /**
     * `true` while this is a locally-assumed state published the instant playback was requested,
     * before the Spotify app has confirmed anything over App Remote. Real remote events always
     * clear it. The UI must not present an optimistic position or duration as authoritative.
     */
    val isOptimistic: Boolean = false
)

data class SpotifyCurationResult(
    val daylist: List<AudioTrack>,
    val discoveryWeekly: List<AudioTrack>
)

@Singleton
class SpotifyRepository @Inject constructor(
    private val spotifyApiService: SpotifyApiService,
    val authManager: SpotifyAuthManager,
    private val appRemoteClient: SpotifyAppRemoteClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val clientId = BuildConfig.SPOTIFY_CLIENT_ID
    private val redirectUri = "tigerplayer://callback"
    private var pendingUriToPlay: String? = null
    private var pendingKnownTrack: AudioTrack? = null
    private var lastRequestedUri: String? = null
    private var lastRequestedTrack: AudioTrack? = null
    private var playbackConfirmationJob: Job? = null
    private val repositoryScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    /** `false` in the `foss` flavor; UI should hide Spotify App Remote controls when this is false. */
    val isAppRemoteSupported: Boolean = appRemoteClient.isSupported

    // --- 1. CONNECTION STREAMS ---

    private val _isRemoteConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isRemoteConnected.asStateFlow()

    /**
     * Non-null while the last App Remote playback attempt is known to have failed. Without this,
     * a failed connection left the optimistic placeholder on screen at 0:00 forever with the
     * failure visible only in logcat (issue #170).
     */
    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    /**
     * `true` when the connection error is specifically due to Spotify requiring web reauthorization
     * (i.e., missing `app-remote-control` scope). This allows the UI to show a persistent,
     * actionable element with a "Re-authorize" button. See issue #201.
     */
    private val _reauthRequired = MutableStateFlow(false)
    val reauthRequired: StateFlow<Boolean> = _reauthRequired.asStateFlow()

    /** Structured progress/error lifecycle for Spotify App Remote playback attempts (issue #605). */
    private val _playbackStatus = MutableStateFlow<SpotifyPlaybackStatus>(SpotifyPlaybackStatus.Idle)
    val playbackStatus: StateFlow<SpotifyPlaybackStatus> = _playbackStatus.asStateFlow()

    val isAuthenticated: StateFlow<Boolean> = authManager.token
        .map { it.isNotEmpty() }
        .stateIn(repositoryScope, SharingStarted.Eagerly, false)

    private val _spotifyPlaybackState = MutableStateFlow<SpotifyPlaybackState?>(null)
    val spotifyPlaybackState: StateFlow<SpotifyPlaybackState?> = _spotifyPlaybackState.asStateFlow()

    val currentSpotifyTrack: StateFlow<String?> = _spotifyPlaybackState
        .map { state ->
            state?.track?.let { "${it.title} • ${it.artist}" } ?: "Not Playing"
        }
        .stateIn(repositoryScope, SharingStarted.Eagerly, "Not Playing")

    // --- 2. THE ARCHIVE VAULTS ---

    private val _userPlaylists = MutableStateFlow<List<SpotifyPlaylist>>(emptyList())
    val userPlaylists = _userPlaylists.asStateFlow()

    var userPlaylistsLastFetchedMs: Long = 0L

    init {
        appRemoteClient.setCommandErrorListener { throwable ->
            handleRemoteCommandFailure(throwable)
        }
        repositoryScope.launch {
            authManager.token.collect { token ->
                if (token.isEmpty()) {
                    clearPlaylistsCache()
                }
            }
        }
    }

    fun clearPlaylistsCache() {
        _userPlaylists.value = emptyList()
        userPlaylistsLastFetchedMs = 0L
    }

    private val _userAlbums = MutableStateFlow<List<SpotifyAlbum>>(emptyList())
    val userAlbums = _userAlbums.asStateFlow()

    fun getArtists(): Flow<List<Artist>> = userAlbums.map { albums ->
        albums.flatMap { album -> album.artists }
            .groupBy { it.id }
            .map { (id, artists) ->
                Artist(
                    id = id,
                    name = artists.first().name,
                    source = ArtistSource.SPOTIFY,
                    albumCount = artists.size,
                    imageUrl = albums.firstOrNull { album -> album.artists.any { it.id == id } }
                        ?.images?.firstOrNull()?.url
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    // --- 3. AUTHENTICATION RITUALS ---

    suspend fun verifyTokenWithServer(): Boolean = withContext(ioDispatcher) {
        val token = authManager.getToken()
        if (token.isEmpty()) return@withContext false
        try {
            val response = spotifyApiService.getUserPlaylists("Bearer $token", limit = 1)
            response.isSuccessful
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            false
        }
    }

    // --- 4. THE THREAD-SAFE FETCHERS ---

    suspend fun fetchUserPlaylists(
        token: String,
        forceRefresh: Boolean = false
    ): List<SpotifyPlaylist> = withContext(ioDispatcher) {
        if (!forceRefresh &&
            _userPlaylists.value.isNotEmpty() &&
            (System.currentTimeMillis() - userPlaylistsLastFetchedMs < PLAYLISTS_CACHE_TTL_MS)
        ) {
            return@withContext _userPlaylists.value
        }

        if (token.isBlank()) {
            Log.w(TAG, "Cannot fetch playlists with empty or invalid token")
            return@withContext _userPlaylists.value
        }

        try {
            val response = spotifyApiService.getUserPlaylists("Bearer $token")
            if (response.isSuccessful) {
                // Safeguard against null items occasionally returned by Spotify's pagination
                val playlists = response.body()?.items?.filterNotNull() ?: emptyList()
                _userPlaylists.value = playlists
                userPlaylistsLastFetchedMs = System.currentTimeMillis()
                playlists
            } else {
                Log.e(TAG, "Playlist fetch rejected: ${response.code()} ${response.errorBody()?.string()}")
                _userPlaylists.value
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Playlist network failure", e)
            _userPlaylists.value
        }
    }

    suspend fun fetchAllUserPlaylists(
        token: String,
        pageSize: Int = 50,
        maxPages: Int = 6
    ): List<SpotifyPlaylist> = withContext(ioDispatcher) {
        val collected = mutableListOf<SpotifyPlaylist>()
        var offset = 0
        var pages = 0

        while (pages < maxPages) {
            val response = try {
                spotifyApiService.getUserPlaylists(
                    bearerToken = "Bearer $token",
                    limit = pageSize,
                    offset = offset
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Paged playlist fetch failed", e)
                break
            }

            if (!response.isSuccessful) {
                Log.e(TAG, "Paged playlist fetch rejected: ${response.code()}")
                break
            }

            val body = response.body() ?: break
            val items = body.items
            if (items.isEmpty()) break

            collected += items
            offset += items.size
            pages += 1

            if (body.next.isNullOrBlank()) break
            if (offset >= body.total) break
        }

        collected
    }

    suspend fun fetchHomeCurations(token: String): SpotifyCurationResult = withContext(ioDispatcher) {
        val playlists = fetchAllUserPlaylists(token)

        fun pickPlaylist(keyword: String): SpotifyPlaylist? {
            val candidates = playlists.filter { it.name.contains(keyword, ignoreCase = true) }
            return candidates.firstOrNull { it.owner.id.equals("spotify", ignoreCase = true) }
                ?: candidates.firstOrNull()
        }

        val daylistPlaylist = pickPlaylist("daylist")
        val discoverWeeklyPlaylist = playlists.firstOrNull {
            it.name.equals("Discover Weekly", ignoreCase = true)
        } ?: pickPlaylist("discover weekly")

        val daylistTracks = daylistPlaylist
            ?.let { fetchPlaylistTracks(token, it.id) }
            .orEmpty()
            .map { it.toAudioTrack() }

        val discoveryWeeklyTracks = discoverWeeklyPlaylist
            ?.let { fetchPlaylistTracks(token, it.id) }
            .orEmpty()
            .map { it.toAudioTrack() }

        SpotifyCurationResult(
            daylist = daylistTracks,
            discoveryWeekly = discoveryWeeklyTracks
        )
    }

    suspend fun fetchUserSavedAlbums(token: String) = withContext(ioDispatcher) {
        try {
            val response = spotifyApiService.getUserSavedAlbums("Bearer $token")
            if (response.isSuccessful) {
                _userAlbums.value = response.body()?.items?.mapNotNull { it.album } ?: emptyList()
            } else {
                Log.e(TAG, "Album fetch rejected: ${response.code()} ${response.errorBody()?.string()}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Album network failure", e)
            throw e
        }
    }

    suspend fun fetchPlaylistTracks(token: String, playlistId: String): List<SpotifyTrack> = withContext(ioDispatcher) {
        try {
            val response = spotifyApiService.getPlaylistTracks("Bearer $token", playlistId)
            if (response.isSuccessful) {
                response.body()?.items?.mapNotNull { it.track } ?: emptyList()
            } else {
                Log.e(TAG, "Track fetch rejected: ${response.code()}")
                emptyList()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Track fetch network failure", e)
            emptyList()
        }
    }

    suspend fun fetchAlbumTracks(token: String, albumId: String): List<SpotifyTrack> = withContext(ioDispatcher) {
        try {
            val response = spotifyApiService.getAlbumTracks("Bearer $token", albumId)
            if (response.isSuccessful) {
                response.body()?.items ?: emptyList()
            } else {
                Log.e(TAG, "Album tracks rejected: ${response.code()}")
                emptyList()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Album tracks network failure", e)
            emptyList()
        }
    }

    // --- 5. APP REMOTE (IPC PLAYBACK) ---

    private fun isEffectivelyConnected(): Boolean =
        _isRemoteConnected.value && appRemoteClient.isConnected

    fun connect() {
        if (!appRemoteClient.isSupported) {
            _playbackStatus.value = unsupportedBuildError()
            _connectionError.value = ERROR_APP_REMOTE_UNSUPPORTED
            return
        }
        if (isEffectivelyConnected()) return
        if (_isRemoteConnected.value && !appRemoteClient.isConnected) {
            _isRemoteConnected.value = false
        }
        if (authManager.requiresAppRemoteReauth()) {
            _isRemoteConnected.value = false
            failPendingPlayback(webReauthRequiredError())
            return
        }

        appRemoteClient.connect(
            clientId = clientId,
            redirectUri = redirectUri,
            onConnectionChanged = { connected ->
                _isRemoteConnected.value = connected
                if (connected) {
                    _connectionError.value = null
                    _reauthRequired.value = false
                    pendingUriToPlay?.let { uri ->
                        val title = pendingKnownTrack?.title?.takeIf { it.isNotBlank() }
                            ?: audioTrackFromUri(uri).title
                        _playbackStatus.value = SpotifyPlaybackStatus.StartingPlayback(title)
                        publishOptimisticPlayback(uri, pendingKnownTrack)
                        appRemoteClient.play(uri)
                        pendingUriToPlay = null
                        pendingKnownTrack = null
                    }
                } else if (_playbackStatus.value is SpotifyPlaybackStatus.Ready) {
                    _playbackStatus.value = SpotifyPlaybackStatus.Idle
                }
            },
            onPlayerStateChanged = { remoteState ->
                // A real event from the Spotify app: playback is confirmed, so the watchdog and
                // any stale failure message no longer apply.
                playbackConfirmationJob?.cancel()
                _connectionError.value = null
                _reauthRequired.value = false
                _playbackStatus.value = if (remoteState != null) {
                    SpotifyPlaybackStatus.Ready
                } else {
                    SpotifyPlaybackStatus.Idle
                }
                _spotifyPlaybackState.value = remoteState?.let {
                    SpotifyPlaybackState(
                        track = AudioTrack(
                            id = it.trackUri,
                            title = it.trackName,
                            artist = it.artistName,
                            album = it.albumName.ifBlank { "Spotify" },
                            uri = Uri.EMPTY,
                            artworkUri = Uri.EMPTY,
                            durationMs = it.durationMs,
                            mimeType = "audio/spotify",
                            isLocal = false,
                            isRemote = true,
                            serverPath = null,
                            path = it.trackUri
                        ),
                        isPlaying = !it.isPaused,
                        positionMs = it.positionMs,
                        isShuffleEnabled = it.isShuffling,
                        isOptimistic = false
                    )
                }
            },
            onConnectionFailed = { throwable ->
                if (BuildConfig.DEBUG) {
                    Log.e(TAG, "App Remote connection failed: ${throwable.javaClass.simpleName}", throwable)
                }
                _isRemoteConnected.value = false
                failPendingPlayback(classifyConnectionFailure(throwable))
            }
        )
    }

    /**
     * Starts playback of [uri], optionally seeding the transient placeholder state with metadata
     * the caller already holds so the player never shows a raw Spotify ID at 0:00 (issue #169).
     */
    fun playUri(uri: String, knownTrack: AudioTrack? = null) {
        if (!appRemoteClient.isSupported) {
            val error = unsupportedBuildError()
            _connectionError.value = error.message
            _playbackStatus.value = error
            return
        }

        lastRequestedUri = uri
        lastRequestedTrack = knownTrack
        _connectionError.value = null
        _reauthRequired.value = false
        pendingUriToPlay = uri
        pendingKnownTrack = knownTrack
        val displayTitle = knownTrack?.title?.takeIf { it.isNotBlank() }
            ?: audioTrackFromUri(uri).title
        publishOptimisticPlayback(uri, knownTrack)

        if (isEffectivelyConnected()) {
            _playbackStatus.value = SpotifyPlaybackStatus.StartingPlayback(displayTitle)
            appRemoteClient.play(uri)
            pendingUriToPlay = null
            pendingKnownTrack = null
        } else {
            _isRemoteConnected.value = false
            _playbackStatus.value = SpotifyPlaybackStatus.Connecting(displayTitle)
            connect()
        }

        startPlaybackConfirmationWatchdog()
    }

    /** Retries the most recent Spotify playback request (or reconnects if none was recorded). */
    fun retryLastPlayback() {
        val uri = lastRequestedUri
        if (uri != null) {
            playUri(uri, lastRequestedTrack)
        } else {
            dismissPlaybackError()
            connect()
        }
    }

    /** Clears the visible Spotify playback error without disconnecting. */
    fun dismissPlaybackError() {
        _connectionError.value = null
        _reauthRequired.value = false
        if (_playbackStatus.value is SpotifyPlaybackStatus.Error) {
            _playbackStatus.value = SpotifyPlaybackStatus.Idle
        }
    }

    /** Plays a single track whose full metadata is already known, e.g. from a playlist listing. */
    fun playTrack(track: SpotifyTrack) {
        val audioTrack = track.toAudioTrack()
        playUri(audioTrack.id, audioTrack)
    }

    /**
     * Plays a collection (playlist/album) URI. No single track is known yet, so [displayName] is
     * used as the placeholder title instead of the collection's base62 id.
     */
    fun playCollection(uri: String, displayName: String) {
        playUri(uri, audioTrackFromUri(uri, displayName))
    }

    fun pause() {
        appRemoteClient.pause()
        _spotifyPlaybackState.value = _spotifyPlaybackState.value?.copy(isPlaying = false)
    }

    fun resume() {
        appRemoteClient.resume()
        _spotifyPlaybackState.value = _spotifyPlaybackState.value?.copy(isPlaying = true)
    }

    fun skipNext() = appRemoteClient.skipNext()
    fun skipPrevious() = appRemoteClient.skipPrevious()

    fun seekTo(positionMs: Long) {
        appRemoteClient.seekTo(positionMs)
        _spotifyPlaybackState.value = _spotifyPlaybackState.value?.copy(positionMs = positionMs)
    }

    fun toggleShuffle() {
        appRemoteClient.toggleShuffle()
        _spotifyPlaybackState.value = _spotifyPlaybackState.value?.let {
            it.copy(isShuffleEnabled = !it.isShuffleEnabled)
        }
    }
    fun toggleRepeat() = appRemoteClient.toggleRepeat()

    /** Clears only the one-shot toast message without dismissing the persistent playback banner. */
    fun consumeConnectionErrorMessage() {
        _connectionError.value = null
    }

    fun clearConnectionError() {
        _connectionError.value = null
        _reauthRequired.value = false
        if (_playbackStatus.value is SpotifyPlaybackStatus.Error) {
            _playbackStatus.value = SpotifyPlaybackStatus.Idle
        }
    }

    fun disconnect() {
        playbackConfirmationJob?.cancel()
        appRemoteClient.disconnect()
        _isRemoteConnected.value = false
        pendingUriToPlay = null
        pendingKnownTrack = null
        _spotifyPlaybackState.value = null
        _playbackStatus.value = SpotifyPlaybackStatus.Idle
    }

    private fun handleRemoteCommandFailure(throwable: Throwable) {
        val error = classifyConnectionFailure(throwable)
        if (error.code == SpotifyErrorCode.DISCONNECTED) {
            _isRemoteConnected.value = false
        }
        failPendingPlayback(error)
    }

    /**
     * Nothing else advances Spotify playback state locally, so an App Remote session that connects
     * but never emits a player-state event would otherwise leave the placeholder on screen
     * indefinitely. Time the attempt out and report it instead (issue #170).
     */
    private fun startPlaybackConfirmationWatchdog() {
        playbackConfirmationJob?.cancel()
        playbackConfirmationJob = repositoryScope.launch {
            delay(PLAYBACK_CONFIRMATION_TIMEOUT_MS)
            if (_spotifyPlaybackState.value?.isOptimistic == true) {
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "App Remote never confirmed playback; clearing optimistic state.")
                }
                failPendingPlayback(
                    SpotifyPlaybackStatus.Error(
                        code = SpotifyErrorCode.TIMEOUT,
                        message = ERROR_PLAYBACK_UNCONFIRMED,
                        actionHint = "Ensure Spotify is open and active, then retry.",
                        canRetry = true
                    )
                )
            }
        }
    }

    private fun failPendingPlayback(error: SpotifyPlaybackStatus.Error) {
        playbackConfirmationJob?.cancel()
        pendingUriToPlay = null
        pendingKnownTrack = null
        _connectionError.value = error.message
        _reauthRequired.value = (error.code == SpotifyErrorCode.WEB_REAUTH_REQUIRED)
        _playbackStatus.value = error
        if (_spotifyPlaybackState.value?.isOptimistic == true) {
            _spotifyPlaybackState.value = null
        }
    }

    private fun publishOptimisticPlayback(uri: String, knownTrack: AudioTrack? = null) {
        _spotifyPlaybackState.value = SpotifyPlaybackState(
            track = knownTrack ?: audioTrackFromUri(uri),
            isPlaying = true,
            positionMs = 0L,
            isShuffleEnabled = _spotifyPlaybackState.value?.isShuffleEnabled ?: false,
            isOptimistic = true
        )
    }

    /**
     * Last-resort placeholder for a URI whose metadata is not known. It describes the *kind* of
     * thing being opened; it must never echo the raw base62 id back at the user (issue #169).
     */
    private fun audioTrackFromUri(uri: String, displayName: String? = null): AudioTrack {
        val kind = uri.split(':').getOrNull(1)?.lowercase()
        val title = displayName?.takeIf { it.isNotBlank() } ?: when (kind) {
            "track" -> "Spotify track"
            "playlist" -> "Spotify playlist"
            "album" -> "Spotify album"
            "artist" -> "Spotify artist"
            "show", "episode" -> "Spotify episode"
            else -> "Spotify"
        }

        return AudioTrack(
            id = uri,
            title = title,
            artist = "Connecting to Spotify…",
            album = "Spotify",
            uri = Uri.EMPTY,
            artworkUri = Uri.EMPTY,
            durationMs = 0L,
            mimeType = "audio/spotify",
            isLocal = false,
            isRemote = true,
            serverPath = null,
            path = uri
        )
    }

    private fun SpotifyTrack.toAudioTrack(): AudioTrack {
        val trackUri = uri.ifBlank { "spotify:track:$id" }
        val artwork = album?.images.bestImageUrl()

        return AudioTrack(
            id = trackUri,
            title = name,
            artist = artists.joinToString(", ") { it.name }.ifBlank { "Spotify" },
            album = album?.name ?: "Spotify",
            durationMs = durationMs,
            uri = Uri.parse(trackUri),
            artworkUri = artwork?.let(Uri::parse) ?: Uri.EMPTY,
            mimeType = "audio/spotify",
            isLocal = false,
            isRemote = true,
            trackNumber = 0,
            bitrate = 0,
            sampleRate = 0,
            serverPath = null,
            path = null,
            albumArtist = album?.artists?.firstOrNull()?.name?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private fun List<SpotifyImage>?.bestImageUrl(): String? {
        return this
            ?.sortedByDescending { (it.width ?: 0) * (it.height ?: 0) }
            ?.firstOrNull()
            ?.url
    }

    private fun unsupportedBuildError() = SpotifyPlaybackStatus.Error(
        code = SpotifyErrorCode.UNSUPPORTED_BUILD,
        message = ERROR_APP_REMOTE_UNSUPPORTED,
        actionHint = "Install the full build to enable Spotify App Remote playback.",
        canRetry = false
    )

    private fun webReauthRequiredError() = SpotifyPlaybackStatus.Error(
        code = SpotifyErrorCode.WEB_REAUTH_REQUIRED,
        message = ERROR_REMOTE_REAUTH_REQUIRED,
        actionHint = "Re-authorize Spotify with playback permissions.",
        canRetry = false
    )

    private fun classifyConnectionFailure(throwable: Throwable): SpotifyPlaybackStatus.Error {
        var current: Throwable? = throwable
        while (current != null) {
            val message = current.message.orEmpty()
            val className = current.javaClass.simpleName
            when {
                className == "CouldNotFindSpotifyApp" -> {
                    return SpotifyPlaybackStatus.Error(
                        code = SpotifyErrorCode.APP_NOT_INSTALLED,
                        message = ERROR_SPOTIFY_NOT_INSTALLED,
                        actionHint = "Install the Spotify app from the Play Store.",
                        canRetry = false
                    )
                }
                className == "NotLoggedInException" || className == "AppNotLoggedInException" -> {
                    return SpotifyPlaybackStatus.Error(
                        code = SpotifyErrorCode.NOT_LOGGED_IN,
                        message = ERROR_SPOTIFY_NOT_LOGGED_IN,
                        actionHint = "Open Spotify and sign in, then retry.",
                        canRetry = true
                    )
                }
                className == "OfflineModeException" -> {
                    return SpotifyPlaybackStatus.Error(
                        code = SpotifyErrorCode.OFFLINE_MODE,
                        message = ERROR_SPOTIFY_OFFLINE_MODE,
                        actionHint = "Disable Offline Mode in the Spotify app, then retry.",
                        canRetry = true
                    )
                }
                className == "UnsupportedFeatureVersionException" -> {
                    return SpotifyPlaybackStatus.Error(
                        code = SpotifyErrorCode.UNSUPPORTED_VERSION,
                        message = ERROR_SPOTIFY_UNSUPPORTED_VERSION,
                        actionHint = "Update the Spotify app to the latest version.",
                        canRetry = false
                    )
                }
                className == "UserNotAuthorizedException" ||
                    message.contains("Explicit user authorization is required", ignoreCase = true) -> {
                    return SpotifyPlaybackStatus.Error(
                        code = SpotifyErrorCode.APP_REMOTE_AUTH_REQUIRED,
                        message = ERROR_APP_REMOTE_AUTH_REQUIRED,
                        actionHint = "Open Spotify to approve playback access.",
                        canRetry = true
                    )
                }
                className == "UnsupportedOperationException" &&
                    message.contains("foss", ignoreCase = true) -> {
                    return unsupportedBuildError()
                }
                message.contains("premium", ignoreCase = true) ||
                    message.contains("restricted", ignoreCase = true) -> {
                    return SpotifyPlaybackStatus.Error(
                        code = SpotifyErrorCode.PREMIUM_REQUIRED,
                        message = ERROR_SPOTIFY_PREMIUM_REQUIRED,
                        actionHint = "Spotify App Remote playback requires a Spotify Premium account.",
                        canRetry = false
                    )
                }
                className == "SpotifyDisconnectedException" ||
                    className == "SpotifyConnectionTerminatedException" -> {
                    return SpotifyPlaybackStatus.Error(
                        code = SpotifyErrorCode.DISCONNECTED,
                        message = ERROR_SPOTIFY_DISCONNECTED,
                        actionHint = "Tap Retry to reconnect to the Spotify app.",
                        canRetry = true
                    )
                }
            }
            current = current.cause
        }

        return SpotifyPlaybackStatus.Error(
            code = SpotifyErrorCode.CONNECTION_FAILED,
            message = ERROR_CONNECTION_FAILED,
            actionHint = "Open Spotify and confirm you're signed in, then retry.",
            canRetry = true
        )
    }

    companion object {
        const val PLAYLISTS_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val TAG = "SpotifyRepo"

        /**
         * How long to wait for the Spotify app to confirm playback before giving up on the
         * optimistic placeholder. Generous enough to cover a cold start of the Spotify app.
         */
        const val PLAYBACK_CONFIRMATION_TIMEOUT_MS = 15_000L

        const val ERROR_CONNECTION_FAILED =
            "Couldn't reach the Spotify app. Make sure it's installed, open, and signed in with Premium."
        const val ERROR_REMOTE_REAUTH_REQUIRED =
            "Spotify playback needs one-time reauthorization. In Settings > Connected Accounts, disconnect Spotify, then sign in again."
        const val ERROR_APP_REMOTE_AUTH_REQUIRED =
            "Spotify playback still needs the Spotify app to approve this build. Open Spotify on this device, make sure the account is Premium, and verify this app's package name and signing SHA-1 are registered in the Spotify developer dashboard."
        const val ERROR_PLAYBACK_UNCONFIRMED =
            "Spotify didn't start playback. Open the Spotify app, then try again."
        const val ERROR_APP_REMOTE_UNSUPPORTED =
            "Spotify playback isn't available in this build. Browsing still works."
        const val ERROR_SPOTIFY_NOT_INSTALLED =
            "The Spotify app isn't installed on this device."
        const val ERROR_SPOTIFY_NOT_LOGGED_IN =
            "You're not signed in to the Spotify app on this device."
        const val ERROR_SPOTIFY_OFFLINE_MODE =
            "Spotify is in Offline Mode. Go online in Spotify to start playback."
        const val ERROR_SPOTIFY_UNSUPPORTED_VERSION =
            "Your installed Spotify app version is too old for remote playback."
        const val ERROR_SPOTIFY_PREMIUM_REQUIRED =
            "Spotify denied playback. On-demand remote playback requires Spotify Premium."
        const val ERROR_SPOTIFY_DISCONNECTED =
            "Lost connection to the Spotify app."
    }
}
