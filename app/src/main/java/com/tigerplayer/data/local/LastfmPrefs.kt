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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypted credential store for Last.fm session key and username.
 * The raw session key is never exposed to UI state or logged.
 */
@Singleton
class LastfmPrefs internal constructor(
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
        const val PREF_FILE = "lastfm_secure_prefs"
        const val SESSION_KEY = "session_key"
        const val USERNAME = "username"
        const val KEYSTORE_ALIAS = "tigerplayer_lastfm_key"
    }

    private val securePrefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
    }
    private val hydrationLock = Any()

    @Volatile
    private var isHydrated = false

    private val _username = MutableStateFlow<String?>(null)
    val username: StateFlow<String?>
        get() {
            hydrateIfNeeded()
            return _username.asStateFlow()
        }

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean>
        get() {
            hydrateIfNeeded()
            return _isConnected.asStateFlow()
        }

    val usernameFlow: Flow<String?> = _username.onStart { ensureHydrated() }

    private fun hydrateIfNeeded() {
        if (isHydrated) return
        synchronized(hydrationLock) {
            if (isHydrated) return
            val oldPolicy = StrictMode.allowThreadDiskReads()
            try {
                val storedSessionKey = readEncrypted(SESSION_KEY)
                val storedUsername = readEncrypted(USERNAME)
                _username.value = storedUsername
                _isConnected.value = !storedSessionKey.isNullOrBlank()
                isHydrated = true
            } finally {
                StrictMode.setThreadPolicy(oldPolicy)
            }
        }
    }

    suspend fun ensureHydrated() = withContext(ioDispatcher) {
        hydrateIfNeeded()
    }

    private fun readEncrypted(key: String): String? =
        cipher.decrypt(securePrefs.getString(key, null))

    /**
     * Reads the decrypted session key synchronously for API signing on a background thread.
     */
    fun sessionKeySnapshot(): String? {
        hydrateIfNeeded()
        return readEncrypted(SESSION_KEY)
    }

    /**
     * Encrypts and persists the Last.fm [sessionKey] and [username].
     */
    suspend fun saveSession(sessionKey: String, username: String) = withContext(ioDispatcher) {
        synchronized(hydrationLock) {
            securePrefs.edit {
                putString(SESSION_KEY, cipher.encrypt(sessionKey))
                putString(USERNAME, cipher.encrypt(username))
            }
            _username.value = username
            _isConnected.value = sessionKey.isNotBlank()
            isHydrated = true
        }
    }

    /**
     * Removes stored Last.fm credentials.
     */
    suspend fun clearSession() = withContext(ioDispatcher) {
        synchronized(hydrationLock) {
            securePrefs.edit {
                remove(SESSION_KEY)
                remove(USERNAME)
            }
            _username.value = null
            _isConnected.value = false
            isHydrated = true
        }
    }
}
