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

    private data class State(
        val sessionKey: String?,
        val username: String?
    )

    private companion object {
        const val PREF_FILE = "lastfm_secure_prefs"
        const val SESSION_KEY = "session_key"
        const val USERNAME = "username"
        const val KEYSTORE_ALIAS = "tigerplayer_lastfm_key"
    }

    private val securePrefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
    }
    // ioLock serializes disk/cipher I/O and stateEpoch; publishLock only guards in-memory StateFlow updates.
    private val ioLock = Any()
    private val publishLock = Any()

    @Volatile
    private var hydratedState: State? = null
    private var stateEpoch: Long = 0L
    private var publishedEpoch: Long = 0L

    private val _username = MutableStateFlow<String?>(null)
    val username: StateFlow<String?> = _username.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    val usernameFlow: Flow<String?> = _username.onStart { ensureHydrated() }

    private fun publishState(state: State, epoch: Long) {
        synchronized(publishLock) {
            if (epoch >= publishedEpoch) {
                publishedEpoch = epoch
                _username.value = state.username
                _isConnected.value = !state.sessionKey.isNullOrBlank()
            }
        }
    }

    private fun hydrateIfNeeded(): State {
        hydratedState?.let { return it }
        val (state, epoch) = synchronized(ioLock) {
            hydratedState?.let { return it }
            val loaded = State(
                sessionKey = readEncrypted(SESSION_KEY),
                username = readEncrypted(USERNAME)
            )
            hydratedState = loaded
            loaded to ++stateEpoch
        }
        publishState(state, epoch)
        return state
    }

    suspend fun ensureHydrated(): Unit = withContext(ioDispatcher) {
        hydrateIfNeeded()
    }

    private fun readEncrypted(key: String): String? =
        cipher.decrypt(securePrefs.getString(key, null))

    /**
     * Reads the decrypted session key synchronously for API signing on a background thread.
     */
    fun sessionKeySnapshot(): String? = hydrateIfNeeded().sessionKey

    /**
     * Encrypts and persists the Last.fm [sessionKey] and [username].
     */
    suspend fun saveSession(sessionKey: String, username: String) = withContext(ioDispatcher) {
        val (next, epoch) = synchronized(ioLock) {
            securePrefs.edit {
                putString(SESSION_KEY, cipher.encrypt(sessionKey))
                putString(USERNAME, cipher.encrypt(username))
            }
            val updated = State(sessionKey = sessionKey, username = username)
            hydratedState = updated
            updated to ++stateEpoch
        }
        publishState(next, epoch)
    }

    /**
     * Removes stored Last.fm credentials.
     */
    suspend fun clearSession() = withContext(ioDispatcher) {
        val (next, epoch) = synchronized(ioLock) {
            securePrefs.edit {
                remove(SESSION_KEY)
                remove(USERNAME)
            }
            val cleared = State(sessionKey = null, username = null)
            hydratedState = cleared
            cleared to ++stateEpoch
        }
        publishState(next, epoch)
    }
}
