package com.tigerplayer.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.tigerplayer.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpotifyPrefs internal constructor(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
    private val cipher: PrefsValueCipher
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(context, ioDispatcher, SecurePrefsCipher(KEYSTORE_ALIAS))

    private companion object {
        const val PREF_FILE = "spotify_secure_prefs"
        const val ACCESS_TOKEN = "access_token"
        const val TOKEN_TIMESTAMP = "token_timestamp"
        const val REFRESH_TOKEN = "refresh_token"
        const val GRANTED_SCOPE = "granted_scope"
        const val KEYSTORE_ALIAS = "tigerplayer_spotify_key"
    }

    private val securePrefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
    }
    private val mutationVersion = AtomicLong(0L)

    @Volatile
    private var isHydrated = false

    private fun readEncrypted(key: String): String? = cipher.decrypt(securePrefs.getString(key, null))

    private fun readLongOrNull(key: String): Long? {
        return readEncrypted(key)?.toLongOrNull()
    }

    private val _accessToken = MutableStateFlow<String?>(null)
    private val _tokenTimestamp = MutableStateFlow<Long?>(null)
    private val _refreshToken = MutableStateFlow<String?>(null)
    private val _grantedScope = MutableStateFlow<String?>(null)

    val accessToken: Flow<String?> = _accessToken.onStart { ensureHydrated() }
    val tokenTimestamp: Flow<Long?> = _tokenTimestamp.onStart { ensureHydrated() }
    val refreshToken: Flow<String?> = _refreshToken.onStart { ensureHydrated() }
    val grantedScope: Flow<String?> = _grantedScope.onStart { ensureHydrated() }

    private fun hydrateIfNeeded() {
        if (isHydrated) return
        val versionBeforeRead = mutationVersion.get()
        val initAccessToken = readEncrypted(ACCESS_TOKEN)
        val initTokenTimestamp = readLongOrNull(TOKEN_TIMESTAMP)
        val initRefreshToken = readEncrypted(REFRESH_TOKEN)
        val initGrantedScope = readEncrypted(GRANTED_SCOPE)
        // Publish outside any lock and skip if saveToken/clearToken ran concurrently.
        if (mutationVersion.get() == versionBeforeRead) {
            _accessToken.value = initAccessToken
            _tokenTimestamp.value = initTokenTimestamp
            _refreshToken.value = initRefreshToken
            _grantedScope.value = initGrantedScope
            isHydrated = true
        }
    }

    suspend fun ensureHydrated() = withContext(ioDispatcher) {
        hydrateIfNeeded()
    }

    suspend fun saveToken(
        token: String,
        timestamp: Long,
        refreshToken: String? = null,
        grantedScope: String? = null
    ) = withContext(ioDispatcher) {
        // Only hydrate existing optional fields when either is omitted by the caller.
        if (refreshToken == null || grantedScope == null) {
            hydrateIfNeeded()
        }
        mutationVersion.incrementAndGet()
        securePrefs.edit {
            putString(ACCESS_TOKEN, cipher.encrypt(token))
            putString(TOKEN_TIMESTAMP, cipher.encrypt(timestamp.toString()))
            if (refreshToken != null) {
                putString(REFRESH_TOKEN, cipher.encrypt(refreshToken))
            }
            if (grantedScope != null) {
                putString(GRANTED_SCOPE, cipher.encrypt(grantedScope))
            }
        }
        _accessToken.value = token
        _tokenTimestamp.value = timestamp
        if (refreshToken != null) {
            _refreshToken.value = refreshToken
        }
        if (grantedScope != null) {
            _grantedScope.value = grantedScope
        }
        isHydrated = true
    }

    suspend fun clearToken() = withContext(ioDispatcher) {
        mutationVersion.incrementAndGet()
        securePrefs.edit {
            remove(ACCESS_TOKEN)
            remove(TOKEN_TIMESTAMP)
            remove(REFRESH_TOKEN)
            remove(GRANTED_SCOPE)
        }
        _accessToken.value = null
        _tokenTimestamp.value = null
        _refreshToken.value = null
        _grantedScope.value = null
        isHydrated = true
    }
}
