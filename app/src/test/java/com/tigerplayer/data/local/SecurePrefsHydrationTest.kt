package com.tigerplayer.data.local

import android.content.Context
import android.os.Looper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SecurePrefsHydrationTest {

    private lateinit var context: Context
    private val decryptCalls = AtomicInteger(0)

    private val fakeCipher = object : PrefsValueCipher {
        override fun encrypt(plainText: String): String = "enc:$plainText"
        override fun decrypt(payload: String?): String? {
            decryptCalls.incrementAndGet()
            return payload?.removePrefix("enc:")?.takeIf { payload.startsWith("enc:") }
        }
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        decryptCalls.set(0)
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

        testScheduler.advanceUntilIdle()
        assertEquals("No decrypt should run eagerly during init", 0, decryptCalls.get())

        // StateFlow getters must remain non-blocking / non-hydrating until ensureHydrated().
        assertFalse(lastfmPrefs.isConnected.value)
        assertNull(lastfmPrefs.username.value)
        assertEquals(0, decryptCalls.get())

        // First explicit access triggers lazy hydration.
        assertNull(navidromePrefs.serverUrlSnapshot())
        assertTrue(decryptCalls.get() > 0)
        assertNull(spotifyPrefs.accessToken.first())
    }

    @Test
    fun `LastfmPrefs ensureHydrated populates isConnected and username on cold start without sessionKeySnapshot`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writer = LastfmPrefs(context, dispatcher, fakeCipher)
        writer.saveSession("sk-cold-start", "alice")

        val cold = LastfmPrefs(context, dispatcher, fakeCipher)
        assertFalse(cold.isConnected.value)
        cold.ensureHydrated()
        assertTrue(cold.isConnected.value)
        assertEquals("alice", cold.username.value)
    }

    @Test
    fun `NavidromePrefs hydrates lazily, does not clobber save before read, and clears cleanly`() = runTest {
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

        overwriteBeforeRead.clearCredentials()
        overwriteBeforeRead.ensureHydrated()
        assertNull(overwriteBeforeRead.serverUrlSnapshot())
        assertNull(overwriteBeforeRead.usernameSnapshot())
        assertNull(overwriteBeforeRead.passwordSnapshot())
    }

    @Test
    fun `LastfmPrefs caches sessionKeySnapshot without double decryption and clears cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writer = LastfmPrefs(context, dispatcher, fakeCipher)
        writer.saveSession("session-abc", "listener")

        val reader = LastfmPrefs(context, dispatcher, fakeCipher)
        decryptCalls.set(0)
        assertEquals("session-abc", reader.sessionKeySnapshot())
        val decryptsAfterFirstRead = decryptCalls.get()
        assertEquals("session-abc", reader.sessionKeySnapshot())
        assertEquals("Second snapshot read must reuse cached value", decryptsAfterFirstRead, decryptCalls.get())
        assertEquals("listener", reader.usernameFlow.first())
        assertTrue(reader.isConnected.value)

        val clearer = LastfmPrefs(context, dispatcher, fakeCipher)
        clearer.clearSession()
        clearer.ensureHydrated()
        assertNull(clearer.sessionKeySnapshot())
        assertFalse(clearer.isConnected.value)
    }

    @Test
    fun `SpotifyPrefs skips unnecessary hydration on full save, preserves optional fields, and clears cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val writer = SpotifyPrefs(context, dispatcher, fakeCipher)
        decryptCalls.set(0)
        writer.saveToken(
            token = "access-1",
            timestamp = 1_000L,
            refreshToken = "refresh-1",
            grantedScope = "streaming"
        )
        assertEquals("Full saveToken must not hydrate stale prefs", 0, decryptCalls.get())

        val updater = SpotifyPrefs(context, dispatcher, fakeCipher)
        updater.saveToken(token = "access-2", timestamp = 2_000L)

        assertEquals("access-2", updater.accessToken.first())
        assertEquals(2_000L, updater.tokenTimestamp.first())
        assertEquals("refresh-1", updater.refreshToken.first())
        assertEquals("streaming", updater.grantedScope.first())

        updater.clearToken()
        updater.ensureHydrated()
        assertNull(updater.accessToken.first())
        assertNull(updater.tokenTimestamp.first())
        assertNull(updater.refreshToken.first())
        assertNull(updater.grantedScope.first())
    }

    @Test
    fun `concurrent hydrate and saveCredentials never publish torn NavidromePrefs state`() {
        val callerExecutor = Executors.newFixedThreadPool(4)
        val ioExecutor = Executors.newFixedThreadPool(4)
        val dispatcher = ioExecutor.asCoroutineDispatcher()
        try {
            val prefs = NavidromePrefs(context, dispatcher, fakeCipher)
            val errors = AtomicInteger(0)
            val futures = (0 until 4).map { worker ->
                callerExecutor.submit {
                    runBlocking {
                        for (i in 0 until 50) {
                            val tag = "w${worker}_$i"
                            if (i % 3 == 0) {
                                prefs.saveCredentials("https://$tag.example/", "u_$tag", "p_$tag")
                            } else if (i % 3 == 1) {
                                prefs.ensureHydrated()
                            } else {
                                // Every snapshot returned by a single hydrateIfNeeded() call must be internally consistent
                                // (saveCredentials always writes matching tags across url, username, password).
                                val u = prefs.serverUrlSnapshot()
                                val user = prefs.usernameSnapshot()
                                val pass = prefs.passwordSnapshot()
                                if (u != null && (!u.startsWith("https://") || user == null || pass == null)) {
                                    errors.incrementAndGet()
                                }
                            }
                        }
                    }
                }
            }
            futures.forEach { it.get(10, TimeUnit.SECONDS) }
            assertEquals("No invalid/torn states allowed", 0, errors.get())

            // Final sequential save must deterministically match both snapshots and StateFlows.
            runBlocking {
                prefs.saveCredentials("https://final.example/", "finalUser", "finalPass")
                prefs.ensureHydrated()
                assertEquals("https://final.example/", prefs.serverUrl.first())
                assertEquals("finalUser", prefs.username.first())
                assertEquals("finalPass", prefs.password.first())
                assertEquals("https://final.example/", prefs.serverUrlSnapshot())
                assertEquals("finalUser", prefs.usernameSnapshot())
                assertEquals("finalPass", prefs.passwordSnapshot())
            }
        } finally {
            callerExecutor.shutdownNow()
            ioExecutor.shutdownNow()
            callerExecutor.awaitTermination(5, TimeUnit.SECONDS)
            ioExecutor.awaitTermination(5, TimeUnit.SECONDS)
        }
    }
}
