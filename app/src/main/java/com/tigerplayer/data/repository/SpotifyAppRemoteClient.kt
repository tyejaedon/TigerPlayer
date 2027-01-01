package com.tigerplayer.data.repository

import android.app.Activity

/**
 * Snapshot of Spotify App Remote playback state, decoupled from the proprietary SDK's own
 * `PlayerState` type so common code never needs to import it.
 */
data class SpotifyRemotePlayerState(
    val trackUri: String,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationMs: Long,
    val positionMs: Long,
    val isPaused: Boolean,
    val isShuffling: Boolean
)

/** Specific failure categories surfaced from Spotify App Remote connection/playback flows. */
enum class SpotifyErrorCode {
    APP_NOT_INSTALLED,
    NOT_LOGGED_IN,
    OFFLINE_MODE,
    APP_REMOTE_AUTH_REQUIRED,
    WEB_REAUTH_REQUIRED,
    PREMIUM_REQUIRED,
    UNSUPPORTED_VERSION,
    UNSUPPORTED_BUILD,
    DISCONNECTED,
    TIMEOUT,
    COMMAND_FAILED,
    CONNECTION_FAILED
}

/**
 * User-visible progress and failure lifecycle for Spotify App Remote playback attempts.
 * Lives in common code so both `full` and `foss` flavors share identical UI state handling.
 */
sealed class SpotifyPlaybackStatus {
    data object Idle : SpotifyPlaybackStatus()
    data class Connecting(val trackTitle: String) : SpotifyPlaybackStatus()
    data class StartingPlayback(val trackTitle: String) : SpotifyPlaybackStatus()
    data object Ready : SpotifyPlaybackStatus()
    data class Error(
        val code: SpotifyErrorCode,
        val message: String,
        val actionHint: String = "",
        val canRetry: Boolean = true
    ) : SpotifyPlaybackStatus()
}

/**
 * Abstraction over the proprietary Spotify App Remote SDK, used by [SpotifyRepository].
 *
 * The vendored `spotify-app-remote` AAR ([libs/spotify-app-remote-release-0.8.0.aar]) is a
 * proprietary binary that F-Droid will not accept. To keep the `foss` flavor distributable:
 *
 * - `src/full/.../SpotifyAppRemoteClientImpl.kt` backs this interface with the real SDK.
 * - `src/foss/.../SpotifyAppRemoteClientImpl.kt` provides a no-op stub.
 *
 * Common code (this file, [SpotifyRepository]) never imports `com.spotify.android.appremote.*`
 * directly, so it compiles identically in both flavors.
 */
interface SpotifyAppRemoteClient {

    /** `false` in the `foss` flavor; callers/UI should hide App Remote controls when this is false. */
    val isSupported: Boolean

    /** `true` only while the underlying App Remote IPC session reports connected. */
    val isConnected: Boolean
        get() = false

    /** Optional foreground [Activity] reference used by the SDK for `showAuthView(true)`. */
    fun registerActivity(activity: Activity?) {}

    /** Registers a callback invoked whenever an App Remote command or subscription fails. */
    fun setCommandErrorListener(listener: ((Throwable) -> Unit)?) {}

    fun connect(
        clientId: String,
        redirectUri: String,
        onConnectionChanged: (Boolean) -> Unit,
        onPlayerStateChanged: (SpotifyRemotePlayerState?) -> Unit,
        onConnectionFailed: (Throwable) -> Unit
    )

    fun disconnect()
    fun play(uri: String)
    fun pause()
    fun resume()
    fun skipNext()
    fun skipPrevious()
    fun seekTo(positionMs: Long)
    fun toggleShuffle()
    fun toggleRepeat()
}
