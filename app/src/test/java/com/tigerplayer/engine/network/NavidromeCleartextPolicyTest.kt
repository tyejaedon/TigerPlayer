package com.tigerplayer.engine.network

import android.net.Uri
import androidx.media3.datasource.DataSpec
import com.tigerplayer.data.local.NavidromePrefs
import com.tigerplayer.data.local.PrefsValueCipher
import com.tigerplayer.data.remote.ConsentedOkHttpDataSource
import com.tigerplayer.data.remote.NavidromeUri
import com.tigerplayer.data.remote.NavidromeUrlSigner
import com.tigerplayer.data.repository.ApiHealthRepository
import com.tigerplayer.data.repository.ApiKeysConfig
import com.tigerplayer.data.repository.AudioRepository
import com.tigerplayer.data.repository.NavidromeRepository
import com.tigerplayer.data.repository.SpotifyAuthManager
import com.tigerplayer.data.model.ApiHealthState
import com.tigerplayer.di.ConsentedNavidromeCleartextInterceptor
import com.tigerplayer.di.DynamicUrlInterceptor
import com.tigerplayer.di.HttpsOnlyInterceptor
import com.tigerplayer.di.NetworkModule
import com.tigerplayer.di.SubsonicHostManager
import com.tigerplayer.engine.CleartextNotAcknowledgedException
import com.tigerplayer.engine.NetworkEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.net.UnknownServiceException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NavidromeCleartextPolicyTest {

    private class IdentityCipher : PrefsValueCipher {
        override fun encrypt(plainText: String): String = plainText
        override fun decrypt(payload: String?): String? = payload
    }

    private fun newPrefs(testScheduler: kotlinx.coroutines.test.TestCoroutineScheduler): NavidromePrefs {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("navidrome_secure_prefs", android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
        return NavidromePrefs(context, StandardTestDispatcher(testScheduler), IdentityCipher())
    }

    private fun okResponse(request: Request, code: Int = 200): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("OK")
        .body("".toResponseBody("text/plain".toMediaType()))
        .build()

    @Test
    fun `HttpsOnlyInterceptor blocks cleartext HTTP and permits HTTPS`() {
        val client = OkHttpClient.Builder()
            .addInterceptor(HttpsOnlyInterceptor())
            .addNetworkInterceptor(HttpsOnlyInterceptor())
            .addInterceptor(Interceptor { chain -> okResponse(chain.request()) })
            .build()

        val httpsResp = client.newCall(Request.Builder().url("https://api.spotify.com/").build()).execute()
        httpsResp.use { assertEquals(200, it.code) }

        try {
            client.newCall(Request.Builder().url("http://api.spotify.com/").build()).execute()
            fail("Expected UnknownServiceException for http:// on base client")
        } catch (_: UnknownServiceException) {
            // Expected
        }
    }

    @Test
    fun `ConsentedNavidromeCleartextInterceptor allows only consented host and port`() = runTest {
        val prefs = newPrefs(testScheduler)
        val hostManager = SubsonicHostManager()
        prefs.saveCredentials(
            url = "http://192.168.1.50:4533/",
            user = "alice",
            pass = "secret",
            allowCleartext = true
        )

        val gate = ConsentedNavidromeCleartextInterceptor(prefs, hostManager)
        val client = OkHttpClient.Builder()
            .addInterceptor(DynamicUrlInterceptor(hostManager))
            .addInterceptor(gate)
            .addNetworkInterceptor(gate)
            .addInterceptor(Interceptor { chain -> okResponse(chain.request()) })
            .build()

        // Consented host & port passes
        client.newCall(Request.Builder().url("http://192.168.1.50:4533/rest/ping.view").build())
            .execute().use { assertEquals(200, it.code) }

        // Different host over HTTP is blocked
        try {
            client.newCall(Request.Builder().url("http://evil.example:4533/rest/ping.view").build()).execute()
            fail("Expected block for unconsented host")
        } catch (_: UnknownServiceException) {
            // Expected
        }

        // Same host on different port over HTTP is blocked
        try {
            client.newCall(Request.Builder().url("http://192.168.1.50:8080/rest/ping.view").build()).execute()
            fail("Expected block for unconsented port")
        } catch (_: UnknownServiceException) {
            // Expected
        }

        // HTTPS to any host passes
        client.newCall(Request.Builder().url("https://other.example/cover.jpg").build())
            .execute().use { assertEquals(200, it.code) }
    }

    @Test
    fun `provideSubsonicClient installs cleartext gate as network interceptor to block redirects`() = runTest {
        val prefs = newPrefs(testScheduler)
        val hostManager = SubsonicHostManager()
        prefs.saveCredentials("http://192.168.1.50:4533/", "alice", "secret", allowCleartext = true)

        val subsonicClient = NetworkModule.provideSubsonicClient(hostManager, prefs)
        val baseClient = NetworkModule.provideBaseClient()

        assertTrue(baseClient.interceptors.any { it is HttpsOnlyInterceptor })
        assertTrue(baseClient.networkInterceptors.any { it is HttpsOnlyInterceptor })
        assertTrue(subsonicClient.interceptors.any { it is ConsentedNavidromeCleartextInterceptor })
        assertTrue(subsonicClient.networkInterceptors.any { it is ConsentedNavidromeCleartextInterceptor })

        val gate = subsonicClient.networkInterceptors.first { it is ConsentedNavidromeCleartextInterceptor }
        val redirectChain = mockk<Interceptor.Chain>()
        io.mockk.every { redirectChain.request() } returns
            Request.Builder().url("http://attacker.example/leak").build()
        try {
            gate.intercept(redirectChain)
            fail("Expected UnknownServiceException on redirect to unconsented HTTP host")
        } catch (_: UnknownServiceException) {
            // Expected
        }
    }

    @Test
    fun `NavidromePrefs preserves legacy http consent and clears consent on logout`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val rawPrefs = context.getSharedPreferences("navidrome_secure_prefs", android.content.Context.MODE_PRIVATE)
        rawPrefs.edit().clear()
            .putString("server_url", "http://legacy.lan:4533/")
            .putString("username", "user")
            .putString("password", "pass")
            .commit()

        val legacyPrefs = NavidromePrefs(context, StandardTestDispatcher(testScheduler), IdentityCipher())
        assertTrue(legacyPrefs.allowCleartextSnapshot())
        assertTrue(legacyPrefs.allowCleartext.first())

        legacyPrefs.clearCredentials()
        assertFalse(legacyPrefs.allowCleartextSnapshot())

        legacyPrefs.saveCredentials("http://fresh.lan:4533/", "u", "p", allowCleartext = false)
        assertFalse(legacyPrefs.allowCleartextSnapshot())
    }

    @Test
    fun `NavidromeUrlSigner returns null for unconsented http and signs consented http`() = runTest {
        val prefs = newPrefs(testScheduler)
        val signer = NavidromeUrlSigner(prefs)
        val artUri = Uri.parse("${NavidromeUri.SCHEME}://${NavidromeUri.HOST_ART}/abc123")

        prefs.saveCredentials("http://nas.lan:4533/", "alice", "secret", allowCleartext = false)
        assertNull(signer.sign(artUri))

        prefs.saveCredentials("http://nas.lan:4533/", "alice", "secret", allowCleartext = true)
        val signed = signer.sign(artUri)
        assertNotNull(signed)
        assertTrue(signed.toString().startsWith("http://nas.lan:4533/rest/getCoverArt.view"))
    }

    @Test
    fun `NetworkEngine connectToNavidrome enforces allowCleartext and ApiHealthRepository reports missing consent`() = runTest {
        val prefs = newPrefs(testScheduler)
        val hostManager = SubsonicHostManager()
        val navidromeRepo = mockk<NavidromeRepository>()
        coEvery { navidromeRepo.pingServer(any(), any()) } returns Result.success(true)
        val engine = NetworkEngine(
            navidromePrefs = prefs,
            hostManager = hostManager,
            navidromeRepository = navidromeRepo,
            audioRepository = mockk<AudioRepository>(relaxed = true),
            authManager = mockk<SpotifyAuthManager>(relaxed = true)
        )

        val rejected = engine.connectToNavidrome("http://nas.lan:4533", "alice", "secret", allowCleartext = false)
        assertTrue(rejected.exceptionOrNull() is CleartextNotAcknowledgedException)
        coVerify(exactly = 0) { navidromeRepo.pingServer(any(), any()) }

        val accepted = engine.connectToNavidrome("http://nas.lan:4533", "alice", "secret", allowCleartext = true)
        assertTrue(accepted.isSuccess)
        assertTrue(prefs.allowCleartextSnapshot())

        // Unconsented saved http:// URL reports DEGRADED in ApiHealthRepository without probing
        prefs.saveCredentials("http://nas.lan:4533/", "alice", "secret", allowCleartext = false)
        val healthRepo = ApiHealthRepository(
            baseClient = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain -> okResponse(chain.request()) })
                .build(),
            spotifyAuthManager = mockk<SpotifyAuthManager>(relaxed = true),
            navidromePrefs = prefs,
            apiConfigProvider = { ApiKeysConfig(false, false, false, false) }
        )
        val navStatus = healthRepo.checkAllApis().first { it.id == "navidrome" }
        assertEquals(ApiHealthState.DEGRADED, navStatus.healthState)
        assertTrue(navStatus.detail.contains("not consented"))
    }

    @Test
    fun `disconnectNavidrome and saveCredentials failure never retain stale cleartext target`() = runTest {
        val prefs = newPrefs(testScheduler)
        val hostManager = SubsonicHostManager()
        val navidromeRepo = mockk<NavidromeRepository>()
        coEvery { navidromeRepo.pingServer(any(), any()) } returns Result.success(true)
        val audioRepo = mockk<AudioRepository>(relaxed = true)
        val engine = NetworkEngine(
            navidromePrefs = prefs,
            hostManager = hostManager,
            navidromeRepository = navidromeRepo,
            audioRepository = audioRepo,
            authManager = mockk<SpotifyAuthManager>(relaxed = true)
        )

        assertTrue(engine.connectToNavidrome("http://nas.lan:4533", "alice", "secret", allowCleartext = true).isSuccess)
        assertEquals("http://nas.lan:4533/", hostManager.activeTarget?.baseUrl)
        assertTrue(hostManager.activeTarget?.allowCleartext == true)

        engine.disconnectNavidrome()
        assertNull(hostManager.activeTarget)
        assertNull(prefs.serverUrlSnapshot())
        assertFalse(prefs.allowCleartextSnapshot())

        // Rollback when saveCredentials throws after successful ping
        val failingPrefs = mockk<NavidromePrefs>(relaxed = true)
        coEvery { failingPrefs.saveCredentials(any(), any(), any(), any()) } throws IllegalStateException("disk full")
        val rollbackEngine = NetworkEngine(
            navidromePrefs = failingPrefs,
            hostManager = hostManager,
            navidromeRepository = navidromeRepo,
            audioRepository = audioRepo,
            authManager = mockk<SpotifyAuthManager>(relaxed = true)
        )
        val result = rollbackEngine.connectToNavidrome("http://temp.lan:4533", "alice", "secret", allowCleartext = true)
        assertTrue(result.isFailure)
        assertNull(hostManager.activeTarget)

        // getUnifiedLibraryFlow clears target when serverUrl is null
        hostManager.setTarget("http://stale.lan:4533/", allowCleartext = true)
        engine.getUnifiedLibraryFlow()
        assertNull(hostManager.activeTarget)
    }

    @Test
    @androidx.media3.common.util.UnstableApi
    fun `ConsentedOkHttpDataSource enforces cleartext gate for ExoPlayer HTTP URIs`() = runTest {
        val prefs = newPrefs(testScheduler)
        val hostManager = SubsonicHostManager()
        val gate = ConsentedNavidromeCleartextInterceptor(prefs, hostManager)
        val client = OkHttpClient.Builder()
            .addInterceptor(gate)
            .addNetworkInterceptor(gate)
            .addInterceptor(Interceptor { chain -> okResponse(chain.request()) })
            .build()

        val ds = ConsentedOkHttpDataSource.Factory(client).createDataSource()
        try {
            ds.open(DataSpec(Uri.parse("http://unconsented.example/track.flac")))
            fail("Expected UnknownServiceException from ConsentedOkHttpDataSource")
        } catch (_: UnknownServiceException) {
            // Expected
        } finally {
            ds.close()
        }
    }
}
