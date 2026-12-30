package com.tigerplayer.engine

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresExtension
import com.tigerplayer.BuildConfig
import com.tigerplayer.data.local.NavidromePrefs
import com.tigerplayer.data.model.AudioTrack
import com.tigerplayer.data.repository.AudioRepository
import com.tigerplayer.data.repository.NavidromeRepository
import com.tigerplayer.data.repository.SpotifyAuthManager
import com.tigerplayer.data.source.LocalAudioDataSource
import com.tigerplayer.di.SubsonicHostManager
import com.tigerplayer.utils.NavidromeMapper.toAudioTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thrown by [NetworkEngine.connectToNavidrome] when the resolved server URL is unencrypted
 * (`http://`) and the caller has not explicitly set `allowCleartext = true`. The UI layer is
 * expected to catch this, surface a warning to the user, and retry with acknowledgement -
 * this is the actual per-connection scoping for cleartext traffic (issue #47); the static
 * network security config cannot know the user's server address ahead of time.
 *
 * @property url The unencrypted server URL that triggered the exception.
 */
class CleartextNotAcknowledgedException(val url: String) :
    Exception("Server address '$url' uses an unencrypted (http://) connection.")

/**
 * Orchestrates network connections, Navidrome server authentication, archive synchronization,
 * and unified library flow generation.
 */
@Singleton
class NetworkEngine @Inject constructor(
    private val navidromePrefs: NavidromePrefs,
    private val hostManager: SubsonicHostManager,
    private val navidromeRepository: NavidromeRepository,
    private val audioRepository: AudioRepository,
    private val authManager: SpotifyAuthManager
) {
    private val connectionMutex = Mutex()
    private val _remoteTracks = MutableStateFlow<List<AudioTrack>>(emptyList())

    /** Emits a boolean true only if valid Navidrome credentials exist and server ping succeeds. */
    val autoConnectEvent: Flow<Boolean> = combine(
        navidromePrefs.serverUrl,
        navidromePrefs.username,
        navidromePrefs.password,
        navidromePrefs.allowCleartext
    ) { _, _, _, _ ->
        connectionMutex.withLock {
            // Always trust the authoritative snapshot inside the lock so a stale combine emission
            // arriving after disconnectNavidrome() cannot re-arm a cleared cleartext target.
            val currentCreds = navidromePrefs.credentialsSnapshot()
            val effectiveUrl = currentCreds.serverUrl
            val effectiveUser = currentCreds.username
            val effectivePass = currentCreds.password

            if (!effectiveUrl.isNullOrBlank() && !effectiveUser.isNullOrBlank() && !effectivePass.isNullOrBlank()) {
                val finalUrl = effectiveUrl.ensureValidUrl()
                if (finalUrl.startsWith("http://", ignoreCase = true) && !currentCreds.allowCleartext) {
                    hostManager.clearTarget()
                    return@withLock false
                }
                hostManager.setTarget(finalUrl, currentCreds.allowCleartext)
                navidromeRepository.pingServer(effectiveUser, effectivePass).isSuccess
            } else {
                hostManager.clearTarget()
                false
            }
        }
    }

    /** Fetches all remote tracks from Navidrome and maps them to [AudioTrack] domain models. */
    suspend fun syncNavidromeArchives() {
        val user = navidromePrefs.username.firstOrNull()
        val pass = navidromePrefs.password.firstOrNull()

        if (user.isNullOrBlank() || pass.isNullOrBlank()) {
            _remoteTracks.value = emptyList()
            return
        }

        navidromeRepository.getAllRemoteTracks(user, pass).onSuccess { remoteList ->
            _remoteTracks.value = remoteList.map { it.toAudioTrack() }
        }.onFailure { error ->
            Log.e("NetworkEngine", "Failed to sync Navidrome: ${error.message}")
        }
    }

    /**
     * Validates Navidrome credentials and persists them upon success.
     *
     * @param url Server base URL.
     * @param user Username.
     * @param pass Password.
     * @param allowCleartext Whether to allow unencrypted http:// connections without prompting.
     * @return A [Result] indicating success or failure (such as [CleartextNotAcknowledgedException]).
     */
    suspend fun connectToNavidrome(
        url: String,
        user: String,
        pass: String,
        allowCleartext: Boolean = false
    ): Result<Unit> = connectionMutex.withLock {
        val finalUrl = url.ensureValidUrl()
        val isHttp = finalUrl.startsWith("http://", ignoreCase = true)

        if (isHttp && !allowCleartext) {
            return@withLock Result.failure(CleartextNotAcknowledgedException(finalUrl))
        }

        val previousTarget = hostManager.activeTarget
        val targetAllowCleartext = allowCleartext && isHttp
        hostManager.setTarget(finalUrl, targetAllowCleartext)

        fun restorePreviousTarget() {
            if (previousTarget != null) {
                hostManager.setTarget(previousTarget.baseUrl, previousTarget.allowCleartext)
            } else {
                hostManager.clearTarget()
            }
        }

        return@withLock try {
            val pingResult = navidromeRepository.pingServer(user, pass)
            if (pingResult.isFailure) {
                restorePreviousTarget()
                Result.failure(pingResult.exceptionOrNull() ?: Exception("Navidrome ping failed"))
            } else {
                navidromePrefs.saveCredentials(
                    url = finalUrl,
                    user = user,
                    pass = pass,
                    allowCleartext = targetAllowCleartext
                )
                Result.success(Unit)
            }
        } catch (ce: CancellationException) {
            restorePreviousTarget()
            throw ce
        } catch (e: Exception) {
            restorePreviousTarget()
            Result.failure(e)
        }
    }

    /** Clears stored Navidrome credentials and removes active cleartext/host targeting. */
    suspend fun disconnectNavidrome() = connectionMutex.withLock {
        hostManager.clearTarget()
        _remoteTracks.value = emptyList()
        try {
            navidromePrefs.clearCredentials()
        } finally {
            hostManager.clearTarget()
        }
    }

    /** Returns the unified library flow (local + remote tracks). */
    suspend fun getUnifiedLibraryFlow(): Flow<List<AudioTrack>> = connectionMutex.withLock {
        val creds = navidromePrefs.credentialsSnapshot()
        val url = creds.serverUrl
        if (url.isNullOrBlank()) {
            hostManager.clearTarget()
            return@withLock audioRepository.getUnifiedTracks(null, null, null)
        }
        if (url.startsWith("http://", ignoreCase = true) && !creds.allowCleartext) {
            hostManager.clearTarget()
            return@withLock audioRepository.getUnifiedTracks(null, null, null)
        }

        hostManager.setTarget(url, creds.allowCleartext)

        audioRepository.getUnifiedTracks(creds.username, creds.password, url)
    }

    /** Acknowledges successful Spotify authentication. */
    fun onAuthSuccess(newToken: String) {
        val persisted = authManager.getToken() == newToken
        if (BuildConfig.DEBUG) {
            Log.d("NetworkEngine", "Spotify auth success acknowledged (matches persisted token=$persisted).")
        }
    }

    /** Ensures URL has protocol prefix and trailing slash. */
    private fun String.ensureValidUrl(): String {
        val trimmed = trim()
        val clean = when {
            trimmed.startsWith("http://", ignoreCase = true) ->
                "http://${trimmed.substring(7)}"
            trimmed.startsWith("https://", ignoreCase = true) ->
                "https://${trimmed.substring(8)}"
            else -> "https://$trimmed"
        }
        return if (clean.endsWith("/")) clean else "$clean/"
    }
}
