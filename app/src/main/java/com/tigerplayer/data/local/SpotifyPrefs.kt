package com.tigerplayer.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.StrictMode
import androidx.core.content.edit
import com.tigerplayer.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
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

    constructor(context: Context) : this(context, Dispatchers.IO)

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
    private val hydrationLock = Any()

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
        synchronized(hydrationLock) {
            if (isHydrated) return
            val oldPolicy = StrictMode.allowThreadDiskReads()
            try {
                _accessToken.value = readEncrypted(ACCESS_TOKEN)
                _tokenTimestamp.value = readLongOrNull(TOKEN_TIMESTAMP)
                _refreshToken.value = readEncrypted(REFRESH_TOKEN)
                _grantedScope.value = readEncrypted(GRANTED_SCOPE)
                isHydrated = true
            } finally {
                StrictMode.setThreadPolicy(oldPolicy)
            }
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
        synchronized(hydrationLock) {
            hydrateIfNeeded()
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
        }
    }

    suspend fun clearToken() = withContext(ioDispatcher) {
        synchronized(hydrationLock) {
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
}
