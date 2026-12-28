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
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NavidromePrefs internal constructor(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
    private val cipher: PrefsValueCipher
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(context, ioDispatcher, SecurePrefsCipher(KEYSTORE_ALIAS))

    private data class State(
        val serverUrl: String?,
        val username: String?,
        val password: String?
    )

    private data class Snapshot(val state: State, val epoch: Long)

    private companion object {
        const val PREF_FILE = "navidrome_secure_prefs"
        const val KEY_SERVER_URL = "server_url"
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
        const val KEYSTORE_ALIAS = "tigerplayer_navidrome_key"
    }

    private val securePrefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
    }
    // ioLock serializes disk/cipher I/O and stateEpoch; publishLock only guards in-memory StateFlow updates.
    private val ioLock = Any()
    private val publishLock = Any()

    @Volatile
    private var hydratedSnapshot: Snapshot? = null
    private var stateEpoch: Long = 0L
    private var publishedEpoch: Long = 0L

    private fun readEncrypted(key: String): String? = cipher.decrypt(securePrefs.getString(key, null))

    private val _serverUrl = MutableStateFlow<String?>(null)
    private val _username = MutableStateFlow<String?>(null)
    private val _password = MutableStateFlow<String?>(null)

    val serverUrl: Flow<String?> = _serverUrl.onStart { ensureHydrated() }
    val username: Flow<String?> = _username.onStart { ensureHydrated() }
    val password: Flow<String?> = _password.onStart { ensureHydrated() }

    private fun publishState(state: State, epoch: Long) {
        synchronized(publishLock) {
            if (epoch > publishedEpoch) {
                publishedEpoch = epoch
                _serverUrl.value = state.serverUrl
                _username.value = state.username
                _password.value = state.password
            }
        }
    }

    private fun hydrateIfNeeded(): State {
        val snap = hydratedSnapshot ?: synchronized(ioLock) {
            hydratedSnapshot ?: Snapshot(
                state = State(
                    serverUrl = readEncrypted(KEY_SERVER_URL),
                    username = readEncrypted(KEY_USERNAME),
                    password = readEncrypted(KEY_PASSWORD)
                ),
                epoch = ++stateEpoch
            ).also { hydratedSnapshot = it }
        }
        publishState(snap.state, snap.epoch)
        return snap.state
    }

    suspend fun ensureHydrated(): Unit = withContext(ioDispatcher) {
        hydrateIfNeeded()
    }

    // Synchronous snapshots for callers that cannot suspend - notably the Media3 data-source
    // resolver and the Coil interceptor, which sign requests on a loading thread (issue #44).
    // Hydrates lazily on first access instead of leaking an eager Dispatchers.IO coroutine (issue #550).
    fun serverUrlSnapshot(): String? = hydrateIfNeeded().serverUrl

    fun usernameSnapshot(): String? = hydrateIfNeeded().username

    fun passwordSnapshot(): String? = hydrateIfNeeded().password

    /**
     * Stores the credentials. This is called when you hit "Initiate Sync".
     */
    suspend fun saveCredentials(url: String, user: String, pass: String) = withContext(ioDispatcher) {
        val snap = synchronized(ioLock) {
            securePrefs.edit {
                putString(KEY_SERVER_URL, cipher.encrypt(url))
                putString(KEY_USERNAME, cipher.encrypt(user))
                putString(KEY_PASSWORD, cipher.encrypt(pass))
            }
            Snapshot(
                state = State(serverUrl = url, username = user, password = pass),
                epoch = ++stateEpoch
            ).also { hydratedSnapshot = it }
        }
        publishState(snap.state, snap.epoch)
    }

    /**
     * Clears all server data. Perfect for a "Logout" or "De-link" ritual.
     */
    suspend fun clearCredentials() = withContext(ioDispatcher) {
        val snap = synchronized(ioLock) {
            securePrefs.edit { clear() }
            Snapshot(
                state = State(serverUrl = null, username = null, password = null),
                epoch = ++stateEpoch
            ).also { hydratedSnapshot = it }
        }
        publishState(snap.state, snap.epoch)
    }
}
