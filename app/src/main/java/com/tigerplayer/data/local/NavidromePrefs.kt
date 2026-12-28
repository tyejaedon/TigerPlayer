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
class NavidromePrefs internal constructor(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
    private val cipher: PrefsValueCipher
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(context, ioDispatcher, SecurePrefsCipher(KEYSTORE_ALIAS))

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
    private val mutationVersion = AtomicLong(0L)

    @Volatile
    private var isHydrated = false

    private fun readEncrypted(key: String): String? = cipher.decrypt(securePrefs.getString(key, null))

    private val _serverUrl = MutableStateFlow<String?>(null)
    private val _username = MutableStateFlow<String?>(null)
    private val _password = MutableStateFlow<String?>(null)

    val serverUrl: Flow<String?> = _serverUrl.onStart { ensureHydrated() }
    val username: Flow<String?> = _username.onStart { ensureHydrated() }
    val password: Flow<String?> = _password.onStart { ensureHydrated() }

    private fun hydrateIfNeeded() {
        if (isHydrated) return
        val versionBeforeRead = mutationVersion.get()
        val initServerUrl = readEncrypted(KEY_SERVER_URL)
        val initUsername = readEncrypted(KEY_USERNAME)
        val initPassword = readEncrypted(KEY_PASSWORD)
        // Publish outside any lock and skip if a save/clear ran concurrently.
        if (mutationVersion.get() == versionBeforeRead) {
            _serverUrl.value = initServerUrl
            _username.value = initUsername
            _password.value = initPassword
            isHydrated = true
        }
    }

    suspend fun ensureHydrated() = withContext(ioDispatcher) {
        hydrateIfNeeded()
    }

    // Synchronous snapshots for callers that cannot suspend - notably the Media3 data-source
    // resolver and the Coil interceptor, which sign requests on a loading thread (issue #44).
    // Hydrates lazily on first access instead of leaking an eager Dispatchers.IO coroutine (issue #550).
    fun serverUrlSnapshot(): String? {
        hydrateIfNeeded()
        return _serverUrl.value
    }

    fun usernameSnapshot(): String? {
        hydrateIfNeeded()
        return _username.value
    }

    fun passwordSnapshot(): String? {
        hydrateIfNeeded()
        return _password.value
    }

    /**
     * Stores the credentials. This is called when you hit "Initiate Sync".
     */
    suspend fun saveCredentials(url: String, user: String, pass: String) = withContext(ioDispatcher) {
        mutationVersion.incrementAndGet()
        securePrefs.edit {
            putString(KEY_SERVER_URL, cipher.encrypt(url))
            putString(KEY_USERNAME, cipher.encrypt(user))
            putString(KEY_PASSWORD, cipher.encrypt(pass))
        }
        _serverUrl.value = url
        _username.value = user
        _password.value = pass
        isHydrated = true
    }

    /**
     * Clears all server data. Perfect for a "Logout" or "De-link" ritual.
     */
    suspend fun clearCredentials() = withContext(ioDispatcher) {
        mutationVersion.incrementAndGet()
        securePrefs.edit { clear() }
        _serverUrl.value = null
        _username.value = null
        _password.value = null
        isHydrated = true
    }
}
