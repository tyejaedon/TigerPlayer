package com.tigerplayer.data.repository

import android.app.Activity
import android.content.Context
import android.util.Log
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.android.appremote.api.error.SpotifyConnectionTerminatedException
import com.spotify.android.appremote.api.error.SpotifyDisconnectedException
import com.spotify.protocol.client.CallResult
import com.spotify.protocol.client.Subscription
import com.spotify.protocol.types.Empty
import com.tigerplayer.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `full`-flavor implementation backed by the real (proprietary, vendored) Spotify App Remote
 * SDK. See [SpotifyAppRemoteClient] for why this lives behind an interface.
 */
@Singleton
class SpotifyAppRemoteClientImpl @Inject constructor(
    @param:ApplicationContext private val context: Context
) : SpotifyAppRemoteClient {

    private val tag = "SpotifyAppRemote"

    override val isSupported: Boolean = true

    override val isConnected: Boolean
        get() = remote?.isConnected == true

    private var remote: SpotifyAppRemote? = null
    private var activityRef: WeakReference<Activity>? = null
    private var commandErrorListener: ((Throwable) -> Unit)? = null
    private var connectionChangedListener: ((Boolean) -> Unit)? = null

    override fun registerActivity(activity: Activity?) {
        activityRef = activity?.let(::WeakReference)
    }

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
        connectionChangedListener = onConnectionChanged
        val connectionParams = ConnectionParams.Builder(clientId)
            .setRedirectUri(redirectUri)
            .showAuthView(true)
            .build()

        // Prefer a live foreground Activity so showAuthView(true) can launch consent reliably.
        val connectContext: Context = activityRef?.get()
            ?.takeUnless { it.isFinishing || it.isDestroyed }
            ?: context

        try {
            SpotifyAppRemote.connect(connectContext, connectionParams, object : Connector.ConnectionListener {
                override fun onConnected(appRemote: SpotifyAppRemote) {
                    remote = appRemote
                    onConnectionChanged(true)
                    subscribeToPlayerState(onPlayerStateChanged)
                }

                override fun onFailure(throwable: Throwable) {
                    remote = null
                    if (BuildConfig.DEBUG) {
                        Log.e(tag, "App Remote connection failed: ${throwable.javaClass.simpleName}", throwable)
                    }
                    onConnectionChanged(false)
                    onConnectionFailed(throwable)
                }
            })
        } catch (e: Exception) {
            remote = null
            if (BuildConfig.DEBUG) {
                Log.e(tag, "IPC Binder Exception during connect", e)
            }
            onConnectionChanged(false)
            onConnectionFailed(e)
        }
    }

    override fun disconnect() {
        try {
            remote?.let { SpotifyAppRemote.disconnect(it) }
        } catch (e: IllegalArgumentException) {
            // Android occasionally unbinds the service before we can disconnect cleanly.
            if (BuildConfig.DEBUG) {
                Log.w(tag, "App Remote was already unbound.")
            }
        } finally {
            remote = null
            connectionChangedListener = null
            if (BuildConfig.DEBUG) {
                Log.d(tag, "Disconnected from Spotify App Remote.")
            }
        }
    }

    override fun play(uri: String) {
        executeCommand("play") { it.playerApi.play(uri) }
    }

    override fun pause() {
        executeCommand("pause") { it.playerApi.pause() }
    }

    override fun resume() {
        executeCommand("resume") { it.playerApi.resume() }
    }

    override fun skipNext() {
        executeCommand("skipNext") { it.playerApi.skipNext() }
    }

    override fun skipPrevious() {
        executeCommand("skipPrevious") { it.playerApi.skipPrevious() }
    }

    override fun seekTo(positionMs: Long) {
        executeCommand("seekTo") { it.playerApi.seekTo(positionMs) }
    }

    override fun toggleShuffle() {
        executeCommand("toggleShuffle") { it.playerApi.toggleShuffle() }
    }

    override fun toggleRepeat() {
        executeCommand("toggleRepeat") { it.playerApi.toggleRepeat() }
    }

    private fun executeCommand(commandName: String, block: (SpotifyAppRemote) -> CallResult<Empty>) {
        val activeRemote = remote
        if (activeRemote == null || !activeRemote.isConnected) {
            if (BuildConfig.DEBUG) {
                Log.w(tag, "Ignoring $commandName: App Remote not connected")
            }
            connectionChangedListener?.invoke(false)
            commandErrorListener?.invoke(SpotifyDisconnectedException())
            return
        }

        try {
            block(activeRemote)
                .setResultCallback {
                    if (BuildConfig.DEBUG) {
                        Log.d(tag, "App Remote command succeeded: $commandName")
                    }
                }
                .setErrorCallback { throwable ->
                    handleFailure("command '$commandName'", throwable)
                }
        } catch (e: Exception) {
            handleFailure("command '$commandName'", e)
        }
    }

    private fun subscribeToPlayerState(onPlayerStateChanged: (SpotifyRemotePlayerState?) -> Unit) {
        val activeRemote = remote ?: return
        try {
            activeRemote.playerApi.subscribeToPlayerState()
                .setEventCallback { playerState ->
                    val track = playerState.track
                    if (track == null) {
                        onPlayerStateChanged(null)
                        return@setEventCallback
                    }

                    onPlayerStateChanged(
                        SpotifyRemotePlayerState(
                            trackUri = track.uri,
                            trackName = track.name,
                            artistName = track.artist.name,
                            albumName = track.album.name,
                            durationMs = track.duration,
                            positionMs = playerState.playbackPosition,
                            isPaused = playerState.isPaused,
                            isShuffling = extractShuffleEnabled(playerState)
                        )
                    )
                }
                .setLifecycleCallback(object : Subscription.LifecycleCallback {
                    override fun onStart() {
                        if (BuildConfig.DEBUG) {
                            Log.d(tag, "Subscribed to Spotify player state.")
                        }
                    }

                    override fun onStop() {
                        if (BuildConfig.DEBUG) {
                            Log.d(tag, "Spotify player state subscription stopped.")
                        }
                    }
                })
                .setErrorCallback { throwable ->
                    handleFailure("subscribeToPlayerState", throwable)
                }
        } catch (e: Exception) {
            handleFailure("subscribeToPlayerState", e)
        }
    }

    private fun handleFailure(operation: String, throwable: Throwable) {
        if (BuildConfig.DEBUG) {
            Log.e(tag, "App Remote $operation failed: ${throwable.javaClass.simpleName}", throwable)
        }
        if (isDisconnectError(throwable)) {
            remote = null
            connectionChangedListener?.invoke(false)
        }
        commandErrorListener?.invoke(throwable)
    }

    private fun isDisconnectError(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        while (current != null) {
            if (current is SpotifyDisconnectedException || current is SpotifyConnectionTerminatedException) {
                return true
            }
            current = current.cause
        }
        return false
    }

    // App Remote versions differ in typed accessors; reflection keeps this resilient.
    private fun extractShuffleEnabled(playerState: Any): Boolean {
        val playbackOptions = runCatching {
            playerState.javaClass.getMethod("getPlaybackOptions").invoke(playerState)
        }.getOrNull() ?: return false

        return runCatching {
            playbackOptions.javaClass.getMethod("isShuffling").invoke(playbackOptions) as? Boolean
        }.getOrNull() ?: false
    }
}
