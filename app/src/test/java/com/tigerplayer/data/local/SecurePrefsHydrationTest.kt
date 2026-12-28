package com.tigerplayer.data.local

import android.content.Context
import android.os.Looper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SecurePrefsHydrationTest {

    private lateinit var context: Context

    private val fakeCipher = object : PrefsValueCipher {
        override fun encrypt(plainText: String): String = "enc:$plainText"
        override fun decrypt(payload: String?): String? = payload?.removePrefix("enc:")?.takeIf { payload.startsWith("enc:") }
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteSharedPreferences("navidrome_secure_prefs")
        context.deleteSharedPreferences("lastfm_secure_prefs")
        context.deleteSharedPreferences("spotify_secure_prefs")
    }

    @After
    fun tearDown() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `constructors do not eagerly schedule background IO hydration`() = runTest {
        val schedulerDispatcher = StandardTestDispatcher(testScheduler)
        val navidromePrefs = NavidromePrefs(context, schedulerDispatcher, fakeCipher)
        val lastfmPrefs = LastfmPrefs(context, schedulerDispatcher, fakeCipher)
        val spotifyPrefs = SpotifyPrefs(context, schedulerDispatcher, fakeCipher)

        // No tasks should have been launched during init before any read/flow collection.
        assertEquals(0L, testScheduler.currentTime)
        assertFalse(lastfmPrefs.isConnected.value)
        assertNull(lastfmPrefs.username.value)
        assertNull(navidromePrefs.serverUrlSnapshot())
        assertNull(spotifyPrefs.accessToken.first())
    }

    @Test
    fun `NavidromePrefs hydrates persisted values lazily and does not clobber save before read`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writer = NavidromePrefs(context, dispatcher, fakeCipher)
        writer.saveCredentials("https://music.example.com/", "alice", "secret")

        val reader = NavidromePrefs(context, dispatcher, fakeCipher)
        assertEquals("https://music.example.com/", reader.serverUrl.first())
        assertEquals("alice", reader.usernameSnapshot())
        assertEquals("secret", reader.passwordSnapshot())

        val overwriteBeforeRead = NavidromePrefs(context, dispatcher, fakeCipher)
        overwriteBeforeRead.saveCredentials("https://new.example.com/", "bob", "new-pass")
        assertEquals("https://new.example.com/", overwriteBeforeRead.serverUrlSnapshot())
        assertEquals("bob", overwriteBeforeRead.username.first())
    }

    @Test
    fun `LastfmPrefs hydrates session lazily and clearSession prevents stale rehydration`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writer = LastfmPrefs(context, dispatcher, fakeCipher)
        writer.saveSession("session-abc", "listener")

        val reader = LastfmPrefs(context, dispatcher, fakeCipher)
        assertEquals("session-abc", reader.sessionKeySnapshot())
        assertEquals("listener", reader.usernameFlow.first())
        assertTrue(reader.isConnected.value)

        val clearer = LastfmPrefs(context, dispatcher, fakeCipher)
        clearer.clearSession()
        clearer.ensureHydrated()
        assertNull(clearer.sessionKeySnapshot())
        assertFalse(clearer.isConnected.value)
    }

    @Test
    fun `SpotifyPrefs hydrates tokens lazily and preserves null optional fields on save`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writer = SpotifyPrefs(context, dispatcher, fakeCipher)
        writer.saveToken(
            token = "access-1",
            timestamp = 1_000L,
            refreshToken = "refresh-1",
            grantedScope = "streaming"
        )

        val updater = SpotifyPrefs(context, dispatcher, fakeCipher)
        updater.saveToken(token = "access-2", timestamp = 2_000L)

        assertEquals("access-2", updater.accessToken.first())
        assertEquals(2_000L, updater.tokenTimestamp.first())
        assertEquals("refresh-1", updater.refreshToken.first())
        assertEquals("streaming", updater.grantedScope.first())
    }
}
