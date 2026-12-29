package com.tigerplayer.data.repository

import android.util.Log
import com.tigerplayer.BuildConfig
import com.tigerplayer.data.local.SpotifyPrefs
import com.tigerplayer.data.remote.api.SpotifyAuthApi
import com.tigerplayer.di.IoDispatcher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class SpotifyAuthManager @Inject constructor(
    private val spotifyPrefs: SpotifyPrefs,
    private val spotifyAuthApi: SpotifyAuthApi,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    companion object {
        const val APP_REMOTE_CONTROL_SCOPE = "app-remote-control"

        val REQUESTED_SCOPES = listOf(
            APP_REMOTE_CONTROL_SCOPE,
            "playlist-read-private",
            "playlist-read-collaborative",
            "user-library-read",
            "user-read-private",
            "streaming"
        )
    }

    // --- USER AUTH STATE ---
    private val _token = MutableStateFlow("")
    val token: StateFlow<String> = _token.asStateFlow()
    private val _grantedScope = MutableStateFlow<String?>(null)
    private val _authError = MutableStateFlow<SpotifyAuthError?>(null)
    val authError: StateFlow<SpotifyAuthError?> = _authError.asStateFlow()
    @Volatile private var tokenTimestamp: Long = 0L
    @Volatile private var expiresInMs: Long = 3600_000L
    @Volatile private var refreshToken: String = ""
    private val refreshMutex = Mutex()
    private val hydrationReady = CompletableDeferred<Unit>()

    // Public client identifier only — no secret. PKCE requires no client authentication.
    private val clientId = BuildConfig.SPOTIFY_CLIENT_ID

    // Uses the injected dispatcher (rather than a hardcoded Dispatchers.IO) so tests can supply a
    // TestDispatcher backed by the same TestScope scheduler as runTest, making the persistence
    // side effects (saveToken/clearToken) advance under virtual time instead of racing a real
    // background thread with a wall-clock coVerify(timeout = ...) (issue: flaky 400-refresh test).
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    init {
        scope.launch {
            try {
                val cachedToken = spotifyPrefs.accessToken.firstOrNull()
                val cachedTimestamp = spotifyPrefs.tokenTimestamp.firstOrNull()
                if (cachedToken != null && cachedTimestamp != null) {
                    _token.value = cachedToken
                    tokenTimestamp = cachedTimestamp
                }
                refreshToken = spotifyPrefs.refreshToken.firstOrNull() ?: ""
                _grantedScope.value = spotifyPrefs.grantedScope.firstOrNull()
            } finally {
                hydrationReady.complete(Unit)
            }
        }
    }

    /**
     * Returns a valid access token, transparently refreshing via the stored refresh token
     * if the cached access token has expired. Returns "" if the user must re-authenticate.
     */
    suspend fun getValidToken(): String = withContext(ioDispatcher) {
        hydrationReady.await()
        if (_token.value.isNotEmpty() && !isTokenExpired(tokenTimestamp)) {
            return@withContext _token.value
        }

        if (refreshToken.isNotEmpty()) {
            refreshMutex.withLock {
                if (_token.value.isNotEmpty() && !isTokenExpired(tokenTimestamp)) {
                    return@withContext _token.value
                }
                if (refreshToken.isNotEmpty()) {
                    val refreshed = refreshAccessToken()
                    if (refreshed.isNotEmpty()) return@withContext refreshed
                }
            }
        }

        ""
    }

    /**
     * Returns only a valid user token for user-scoped endpoints (for example /v1/me).
     * Behaves identically to [getValidToken] now that the client-credentials fallback is gone.
     */
    suspend fun getValidUserToken(): String = getValidToken()

    /**
     * Read-only session check for diagnostics and health probes.
     * Never acquires the refresh mutex, issues network I/O, or mutates stored tokens.
     */
    suspend fun hasStoredSessionWithoutRefresh(): Boolean = withContext(ioDispatcher) {
        hydrationReady.await()
        (_token.value.isNotEmpty() && !isTokenExpired(tokenTimestamp)) || refreshToken.isNotEmpty()
    }

     private suspend fun refreshAccessToken(): String {
         return try {
             val response = spotifyAuthApi.refreshToken(
                 clientId = clientId,
                 refreshToken = refreshToken
             )
             if (response.isSuccessful) {
                 val body = response.body()
                 if (body != null) {
                     // Spotify may or may not rotate the refresh token on refresh.
                     val newRefreshToken = body.refreshToken ?: refreshToken
                     updateToken(
                         newToken = body.accessToken,
                         expiresInSeconds = body.expiresIn,
                         newRefreshToken = newRefreshToken,
                         grantedScope = body.scope ?: _grantedScope.value
                     )
                     if (BuildConfig.DEBUG) {
                         Log.d("SpotifyAuth", "Access token refreshed successfully.")
                     }
                     body.accessToken
                 } else {
                     Log.e("SpotifyAuth", "Refresh failed: response body was empty.")
                     ""
                 }
             } else {
                 Log.e("SpotifyAuth", "Refresh failed with code ${response.code()}")
                 if (response.code() == 400 || response.code() == 401) {
                     // Refresh token itself is dead — force the user to log in again.
                     logoutSync()
                 }
                 ""
             }
         } catch (e: Exception) {
             if (e is CancellationException) throw e
             Log.e("SpotifyAuth", "Exception during refresh: ${e.message}")
             ""
         }
     }

    fun requiresAppRemoteReauth(): Boolean {
        val grantedScope = _grantedScope.value ?: return false
        return _token.value.isNotEmpty() && !containsScope(grantedScope, APP_REMOTE_CONTROL_SCOPE)
    }

    private fun containsScope(grantedScope: String, requiredScope: String): Boolean {
        return grantedScope
            .split(' ')
            .any { it.equals(requiredScope, ignoreCase = false) }
    }

    private fun updateToken(
        newToken: String,
        expiresInSeconds: Int,
        newRefreshToken: String,
        grantedScope: String? = _grantedScope.value
    ) {
        _token.value = newToken
        tokenTimestamp = System.currentTimeMillis()
        expiresInMs = expiresInSeconds * 1000L
        refreshToken = newRefreshToken
        if (grantedScope != null) {
            _grantedScope.value = grantedScope
        }
        scope.launch {
            spotifyPrefs.saveToken(
                token = newToken,
                timestamp = tokenTimestamp,
                refreshToken = newRefreshToken,
                grantedScope = grantedScope
            )
        }
    }

     fun getToken(): String = _token.value

     fun isTokenExpired(timestamp: Long): Boolean {
         if (timestamp == 0L) return true
         val bufferMs = 300_000L // 5 min buffer
         return System.currentTimeMillis() - timestamp > (expiresInMs - bufferMs)
     }

     fun setAuthError(error: SpotifyAuthError) {
         _authError.value = error
     }

     fun clearAuthError() {
         _authError.value = null
     }

     /**
      * Synchronous logout used internally during token refresh failures.
      * Clears in-memory state immediately; persistence is async.
      */
     private fun logoutSync() {
         _token.value = ""
         _grantedScope.value = null
         tokenTimestamp = 0L
         refreshToken = ""
         clearAuthError()
         scope.launch {
             spotifyPrefs.clearToken()
         }
     }

     /**
      * Public logout that suspends until token persistence is cleared.
      * This ensures callers wait for the full logout to complete, preventing race conditions.
      */
     suspend fun logout() {
         _token.value = ""
         _grantedScope.value = null
         tokenTimestamp = 0L
         refreshToken = ""
         clearAuthError()
         spotifyPrefs.clearToken()
     }

    /**
     * Exchanges the temporary Authorization Code for an Access Token using PKCE.
     * No client secret is required or sent — [codeVerifier] proves possession of the
     * original code_challenge instead.
     */
    suspend fun exchangeCodeForToken(
        authCode: String?,
        redirectUri: String,
        codeVerifier: String
    ): String {
        return try {
            val response = spotifyAuthApi.getUserToken(
                clientId = clientId,
                code = authCode,
                redirectUri = redirectUri,
                codeVerifier = codeVerifier
            )

            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    updateToken(
                        newToken = body.accessToken,
                        expiresInSeconds = body.expiresIn,
                        newRefreshToken = body.refreshToken.orEmpty(),
                        grantedScope = body.scope
                    )
                    if (BuildConfig.DEBUG) {
                        Log.d("SpotifyAuth", "Access token obtained from PKCE code exchange.")
                    }
                    body.accessToken
                } else {
                    Log.e("SpotifyAuth", "Exchange failed: response body was empty.")
                    ""
                }
            } else {
                Log.e("SpotifyAuth", "Code exchange failed with code ${response.code()}")
                ""
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("SpotifyAuth", "Exception during PKCE token exchange: ${e.message}")
            ""
        }
    }
}
