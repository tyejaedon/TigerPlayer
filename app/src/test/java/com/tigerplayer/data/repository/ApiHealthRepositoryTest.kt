package com.tigerplayer.data.repository

import com.tigerplayer.data.local.NavidromePrefs
import com.tigerplayer.data.model.ApiHealthState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.net.UnknownServiceException
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiHealthRepositoryTest {

    private fun fakeClient(handler: (String) -> Int): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain ->
            val url = chain.request().url.toString()
            val code = handler(url)
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Mock")
                .body("".toResponseBody("text/plain".toMediaType()))
                .build()
        })
        .build()

    private fun mockNavidromePrefs(url: String?, allowCleartext: Boolean = false): NavidromePrefs {
        val prefs = mockk<NavidromePrefs>()
        every { prefs.serverUrlSnapshot() } returns url
        every { prefs.allowCleartextSnapshot() } returns allowCleartext
        every { prefs.credentialsSnapshot() } returns NavidromePrefs.CredentialsSnapshot(
            serverUrl = url,
            username = if (url != null) "user" else null,
            password = if (url != null) "pass" else null,
            allowCleartext = allowCleartext
        )
        return prefs
    }

    @Test
    fun `checkAllApis uses read-only Spotify check and never calls getValidToken`() = runTest {
        val spotifyAuth = mockk<SpotifyAuthManager>()
        coEvery { spotifyAuth.hasStoredSessionWithoutRefresh() } returns false
        val navidromePrefs = mockNavidromePrefs("https://music.example.com")

        val repo = ApiHealthRepository(
            baseClient = fakeClient { 200 },
            spotifyAuthManager = spotifyAuth,
            navidromePrefs = navidromePrefs,
            apiConfigProvider = {
                ApiKeysConfig(
                    spotifyKeyOk = true,
                    lastfmKeyOk = true,
                    lastfmSecretOk = true,
                    youtubeKeyOk = true
                )
            }
        )

        val statuses = repo.checkAllApis().associateBy { it.id }

        assertEquals(ApiHealthState.HEALTHY, statuses["spotify"]?.healthState)
        assertTrue(statuses["spotify"]!!.detail.contains("Sign in required"))
        coVerify(exactly = 1) { spotifyAuth.hasStoredSessionWithoutRefresh() }
        coVerify(exactly = 0) { spotifyAuth.getValidToken() }
        verify(exactly = 1) { navidromePrefs.credentialsSnapshot() }
    }

    @Test
    fun `lastfm is UNCONFIGURED when key and secret missing and preserves Secret missing when partial`() = runTest {
        val spotifyAuth = mockk<SpotifyAuthManager>(relaxed = true)
        val navidromePrefs = mockNavidromePrefs(null)

        val unconfiguredRepo = ApiHealthRepository(
            baseClient = fakeClient { 200 },
            spotifyAuthManager = spotifyAuth,
            navidromePrefs = navidromePrefs,
            apiConfigProvider = {
                ApiKeysConfig(
                    spotifyKeyOk = false,
                    lastfmKeyOk = false,
                    lastfmSecretOk = false,
                    youtubeKeyOk = false
                )
            }
        )
        val unconfigured = unconfiguredRepo.checkAllApis().associateBy { it.id }
        assertEquals(ApiHealthState.UNCONFIGURED, unconfigured["lastfm"]?.healthState)
        assertEquals("API key missing", unconfigured["lastfm"]?.detail)
        assertEquals(ApiHealthState.UNCONFIGURED, unconfigured["spotify"]?.healthState)
        assertEquals(ApiHealthState.UNCONFIGURED, unconfigured["youtube"]?.healthState)
        assertEquals(ApiHealthState.UNCONFIGURED, unconfigured["navidrome"]?.healthState)

        val partialRepo = ApiHealthRepository(
            baseClient = fakeClient { 200 },
            spotifyAuthManager = spotifyAuth,
            navidromePrefs = navidromePrefs,
            apiConfigProvider = {
                ApiKeysConfig(
                    spotifyKeyOk = false,
                    lastfmKeyOk = true,
                    lastfmSecretOk = false,
                    youtubeKeyOk = false
                )
            }
        )
        val partial = partialRepo.checkAllApis().associateBy { it.id }
        assertEquals(ApiHealthState.DEGRADED, partial["lastfm"]?.healthState)
        assertTrue(partial["lastfm"]!!.detail.startsWith("Secret missing • HTTP 200"))
    }

    @Test
    fun `probeEndpoint classifies 200 405 401 403 404 and 500 accurately`() = runTest {
        val spotifyAuth = mockk<SpotifyAuthManager>()
        coEvery { spotifyAuth.hasStoredSessionWithoutRefresh() } returns true
        val navidromePrefs = mockNavidromePrefs("https://navidrome.example.com")

        val client = fakeClient { url ->
            when {
                url.contains("api.spotify.com") -> 200
                url.contains("audioscrobbler.com") -> 405
                url.contains("googleapis.com") -> 401
                url.contains("navidrome.example.com") -> 403
                url.contains("lrclib.net") -> 404
                url.contains("api.deezer.com") -> 500
                else -> 204
            }
        }
        val repo = ApiHealthRepository(
            baseClient = client,
            spotifyAuthManager = spotifyAuth,
            navidromePrefs = navidromePrefs,
            apiConfigProvider = {
                ApiKeysConfig(
                    spotifyKeyOk = true,
                    lastfmKeyOk = true,
                    lastfmSecretOk = true,
                    youtubeKeyOk = true
                )
            }
        )

        val statuses = repo.checkAllApis().associateBy { it.id }

        assertEquals(ApiHealthState.HEALTHY, statuses["spotify"]?.healthState)
        assertEquals(ApiHealthState.HEALTHY, statuses["lastfm"]?.healthState)
        assertTrue(statuses["lastfm"]!!.detail.startsWith("Reachable (HTTP 405)"))
        assertEquals(ApiHealthState.DEGRADED, statuses["youtube"]?.healthState)
        assertTrue(statuses["youtube"]!!.detail.startsWith("Auth rejected (HTTP 401)"))
        assertEquals(ApiHealthState.DEGRADED, statuses["navidrome"]?.healthState)
        assertTrue(statuses["navidrome"]!!.detail.startsWith("Auth rejected (HTTP 403)"))
        assertEquals(ApiHealthState.DEGRADED, statuses["lrclib"]?.healthState)
        assertTrue(statuses["lrclib"]!!.detail.startsWith("Endpoint not found (HTTP 404)"))
        assertEquals(ApiHealthState.DEGRADED, statuses["deezer"]?.healthState)
        assertTrue(statuses["deezer"]!!.detail.startsWith("Server error (HTTP 500)"))
        assertEquals(ApiHealthState.HEALTHY, statuses["itunes"]?.healthState)
    }

    @Test
    fun `navidrome rejects invalid scheme and formats cleartext UnknownServiceException`() = runTest {
        val spotifyAuth = mockk<SpotifyAuthManager>(relaxed = true)
        val invalidPrefs = mockNavidromePrefs("ftp://nas.local")

        val invalidRepo = ApiHealthRepository(
            baseClient = fakeClient { 200 },
            spotifyAuthManager = spotifyAuth,
            navidromePrefs = invalidPrefs,
            apiConfigProvider = { ApiKeysConfig(false, false, false, false) }
        )
        val invalidStatus = invalidRepo.checkAllApis().first { it.id == "navidrome" }
        assertEquals(ApiHealthState.DEGRADED, invalidStatus.healthState)
        assertTrue(invalidStatus.detail.contains("Invalid server URL"))
        verify(exactly = 1) { invalidPrefs.credentialsSnapshot() }

        val cleartextPrefs = mockNavidromePrefs("http://192.168.1.10:4533", allowCleartext = true)
        val cleartextClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                if (chain.request().url.host == "192.168.1.10") {
                    throw UnknownServiceException("CLEARTEXT communication to 192.168.1.10 not permitted")
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()
        val cleartextRepo = ApiHealthRepository(
            baseClient = cleartextClient,
            spotifyAuthManager = spotifyAuth,
            navidromePrefs = cleartextPrefs,
            apiConfigProvider = { ApiKeysConfig(false, false, false, false) }
        )
        val cleartextStatus = cleartextRepo.checkAllApis().first { it.id == "navidrome" }
        assertEquals(ApiHealthState.UNREACHABLE, cleartextStatus.healthState)
        assertEquals("Blocked by cleartext (HTTP) policy", cleartextStatus.detail)
    }
}
