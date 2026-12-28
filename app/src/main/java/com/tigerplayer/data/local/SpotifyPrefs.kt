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
class SpotifyPrefs internal constructor(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
    private val cipher: PrefsValueCipher
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(context, ioDispatcher, SecurePrefsCipher(KEYSTORE_ALIAS))

    private data class State(
        val accessToken: String?,
        val tokenTimestamp: Long?,
        val refreshToken: String?,
        val grantedScope: String?
    )

    private data class Snapshot(val state: State, val epoch: Long)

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
    // ioLock serializes disk/cipher I/O and stateEpoch; publishLock only guards in-memory StateFlow updates.
    private val ioLock = Any()
    private val publishLock = Any()

    @Volatile
    private var hydratedSnapshot: Snapshot? = null
    private var stateEpoch: Long = 0L
    private var publishedEpoch: Long = 0L

    private fun readEncrypted(key: String): String? = cipher.decrypt(securePrefs.getString(key, null))

    private fun readLongOrNull(key: String): Long? = readEncrypted(key)?.toLongOrNull()

    private fun readStateFromDisk(): State = State(
        accessToken = readEncrypted(ACCESS_TOKEN),
        tokenTimestamp = readLongOrNull(TOKEN_TIMESTAMP),
        refreshToken = readEncrypted(REFRESH_TOKEN),
        grantedScope = readEncrypted(GRANTED_SCOPE)
    )

    private val _accessToken = MutableStateFlow<String?>(null)
    private val _tokenTimestamp = MutableStateFlow<Long?>(null)
    private val _refreshToken = MutableStateFlow<String?>(null)
    private val _grantedScope = MutableStateFlow<String?>(null)

    val accessToken: Flow<String?> = _accessToken.onStart { ensureHydrated() }
    val tokenTimestamp: Flow<Long?> = _tokenTimestamp.onStart { ensureHydrated() }
    val refreshToken: Flow<String?> = _refreshToken.onStart { ensureHydrated() }
    val grantedScope: Flow<String?> = _grantedScope.onStart { ensureHydrated() }

    private fun publishState(state: State, epoch: Long) {
        synchronized(publishLock) {
            if (epoch > publishedEpoch) {
                publishedEpoch = epoch
                _accessToken.value = state.accessToken
                _tokenTimestamp.value = state.tokenTimestamp
                _refreshToken.value = state.refreshToken
                _grantedScope.value = state.grantedScope
            }
        }
    }

    private fun hydrateIfNeeded(): State {
        val snap = hydratedSnapshot ?: synchronized(ioLock) {
            hydratedSnapshot ?: Snapshot(
                state = readStateFromDisk(),
                epoch = ++stateEpoch
            ).also { hydratedSnapshot = it }
        }
        publishState(snap.state, snap.epoch)
        return snap.state
    }

    suspend fun ensureHydrated(): Unit = withContext(ioDispatcher) {
        hydrateIfNeeded()
    }

    suspend fun saveToken(
        token: String,
        timestamp: Long,
        refreshToken: String? = null,
        grantedScope: String? = null
    ) = withContext(ioDispatcher) {
        val snap = synchronized(ioLock) {
            // Only read existing optional fields from disk when unhydrated and caller omits them.
            val existing = hydratedSnapshot?.state ?: if (refreshToken == null || grantedScope == null) {
                readStateFromDisk()
            } else {
                State(null, null, null, null)
            }
            val mergedRefresh = refreshToken ?: existing.refreshToken
            val mergedScope = grantedScope ?: existing.grantedScope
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
            Snapshot(
                state = State(
                    accessToken = token,
                    tokenTimestamp = timestamp,
                    refreshToken = mergedRefresh,
                    grantedScope = mergedScope
                ),
                epoch = ++stateEpoch
            ).also { hydratedSnapshot = it }
        }
        publishState(snap.state, snap.epoch)
    }

    suspend fun clearToken() = withContext(ioDispatcher) {
        val snap = synchronized(ioLock) {
            securePrefs.edit {
                remove(ACCESS_TOKEN)
                remove(TOKEN_TIMESTAMP)
                remove(REFRESH_TOKEN)
                remove(GRANTED_SCOPE)
            }
            Snapshot(
                state = State(null, null, null, null),
                epoch = ++stateEpoch
            ).also { hydratedSnapshot = it }
        }
        publishState(snap.state, snap.epoch)
    }
}
