package com.tigerplayer.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.tigerplayer.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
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

    private companion object {
        const val PREF_FILE = "lastfm_secure_prefs"
        const val SESSION_KEY = "session_key"
        const val USERNAME = "username"
        const val KEYSTORE_ALIAS = "tigerplayer_lastfm_key"
    }

    private val securePrefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
    }
    private val mutationVersion = AtomicLong(0L)

    @Volatile
    private var isHydrated = false

    @Volatile
    private var cachedSessionKey: String? = null

    private val _username = MutableStateFlow<String?>(null)
    val username: StateFlow<String?> = _username.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    val usernameFlow: Flow<String?> = _username.onStart { ensureHydrated() }

    private fun hydrateIfNeeded() {
        if (isHydrated) return
        val versionBeforeRead = mutationVersion.get()
        val storedSessionKey = readEncrypted(SESSION_KEY)
        val storedUsername = readEncrypted(USERNAME)
        // Publish outside any lock and skip if saveSession/clearSession ran concurrently.
        if (mutationVersion.get() == versionBeforeRead) {
            cachedSessionKey = storedSessionKey
            _username.value = storedUsername
            _isConnected.value = !storedSessionKey.isNullOrBlank()
            isHydrated = true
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
        return cachedSessionKey
    }

    /**
     * Encrypts and persists the Last.fm [sessionKey] and [username].
     */
    suspend fun saveSession(sessionKey: String, username: String) = withContext(ioDispatcher) {
        mutationVersion.incrementAndGet()
        securePrefs.edit {
            putString(SESSION_KEY, cipher.encrypt(sessionKey))
            putString(USERNAME, cipher.encrypt(username))
        }
        cachedSessionKey = sessionKey
        _username.value = username
        _isConnected.value = sessionKey.isNotBlank()
        isHydrated = true
    }

    /**
     * Removes stored Last.fm credentials.
     */
    suspend fun clearSession() = withContext(ioDispatcher) {
        mutationVersion.incrementAndGet()
        securePrefs.edit {
            remove(SESSION_KEY)
            remove(USERNAME)
        }
        cachedSessionKey = null
        _username.value = null
        _isConnected.value = false
        isHydrated = true
    }
}
