package com.tigerplayer.data.repository

import com.tigerplayer.BuildConfig
import com.tigerplayer.data.local.NavidromePrefs
import com.tigerplayer.data.model.ApiEndpointStatus
import com.tigerplayer.data.model.ApiHealthState
import com.tigerplayer.data.model.isConfiguredBuildKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Probes configuration and network reachability for TigerPlayer's integrated APIs.
 * Never logs, stores, or returns secret keys, tokens, or credentials.
 */
@Singleton
class ApiHealthRepository @Inject constructor(
    baseClient: OkHttpClient,
    private val spotifyAuthManager: SpotifyAuthManager,
    private val navidromePrefs: NavidromePrefs
) {
    private val probeClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun buildInitialStatuses(): List<ApiEndpointStatus> {
        val spotifyKeyOk = isConfiguredBuildKey(BuildConfig.SPOTIFY_CLIENT_ID)
        val lastfmKeyOk = isConfiguredBuildKey(BuildConfig.LASTFM_API_KEY)
        val lastfmSecretOk = isConfiguredBuildKey(BuildConfig.LASTFM_API_SECRET)
        val youtubeKeyOk = isConfiguredBuildKey(BuildConfig.YOUTUBE_API_KEY)
        val navidromeUrl = navidromePrefs.serverUrlSnapshot().orEmpty().trim()
        val navidromeConfigured = navidromeUrl.isNotEmpty()

        return listOf(
            ApiEndpointStatus(
                id = "spotify",
                name = "Spotify Web API",
                category = "Streaming",
                endpointHost = "api.spotify.com",
                keyRequired = true,
                isConfigured = spotifyKeyOk,
                detail = when {
                    !spotifyKeyOk -> "Client ID missing"
                    else -> "Key configured • Tap check to verify"
                }
            ),
            ApiEndpointStatus(
                id = "lastfm",
                name = "Last.fm API",
                category = "Scrobbling & Bio",
                endpointHost = "ws.audioscrobbler.com",
                keyRequired = true,
                isConfigured = lastfmKeyOk && lastfmSecretOk,
                detail = when {
                    lastfmKeyOk && lastfmSecretOk -> "Key & secret configured"
                    lastfmKeyOk -> "API key set • Secret missing"
                    else -> "API key missing"
                }
            ),
            ApiEndpointStatus(
                id = "youtube",
                name = "YouTube Data API",
                category = "Music Video",
                endpointHost = "www.googleapis.com",
                keyRequired = true,
                isConfigured = youtubeKeyOk,
                detail = if (youtubeKeyOk) "API key configured" else "API key missing"
            ),
            ApiEndpointStatus(
                id = "navidrome",
                name = "Navidrome / Subsonic",
                category = "Self-Hosted",
                endpointHost = navidromeUrl.ifEmpty { "Not configured" },
                keyRequired = true,
                isConfigured = navidromeConfigured,
                detail = if (navidromeConfigured) "Server URL configured" else "No server configured"
            ),
            ApiEndpointStatus(
                id = "lrclib",
                name = "LRCLIB",
                category = "Lyrics",
                endpointHost = "lrclib.net",
                keyRequired = false,
                isConfigured = true,
                detail = "Public API • No key required"
            ),
            ApiEndpointStatus(
                id = "deezer",
                name = "Deezer API",
                category = "Metadata & Art",
                endpointHost = "api.deezer.com",
                keyRequired = false,
                isConfigured = true,
                detail = "Public API • No key required"
            ),
            ApiEndpointStatus(
                id = "itunes",
                name = "iTunes Search",
                category = "Artwork",
                endpointHost = "itunes.apple.com",
                keyRequired = false,
                isConfigured = true,
                detail = "Public API • No key required"
            ),
            ApiEndpointStatus(
                id = "wikipedia",
                name = "Wikipedia API",
                category = "Artist Info",
                endpointHost = "en.wikipedia.org",
                keyRequired = false,
                isConfigured = true,
                detail = "Public API • No key required"
            )
        )
    }

    suspend fun checkAllApis(): List<ApiEndpointStatus> = withContext(Dispatchers.IO) {
        val initials = buildInitialStatuses()
        coroutineScope {
            initials.map { status ->
                async {
                    if (status.keyRequired && !status.isConfigured && status.id != "lastfm") {
                        return@async status.copy(healthState = ApiHealthState.UNCONFIGURED)
                    }
                    val probeUrl = when (status.id) {
                        "spotify" -> "https://api.spotify.com/"
                        "lastfm" -> "https://ws.audioscrobbler.com/2.0/"
                        "youtube" -> "https://www.googleapis.com/"
                        "navidrome" -> {
                            val base = navidromePrefs.serverUrlSnapshot()?.trim().orEmpty().trimEnd('/')
                            if (base.isEmpty()) return@async status.copy(healthState = ApiHealthState.UNCONFIGURED)
                            "$base/rest/ping.view"
                        }
                        "lrclib" -> "https://lrclib.net/api/search?q=test"
                        "deezer" -> "https://api.deezer.com/"
                        "itunes" -> "https://itunes.apple.com/"
                        "wikipedia" -> "https://en.wikipedia.org/"
                        else -> return@async status
                    }
                    val spotifySignedIn = if (status.id == "spotify") {
                        spotifyAuthManager.getValidToken().isNotEmpty()
                    } else false
                    probeEndpoint(status, probeUrl, spotifySignedIn)
                }
            }.awaitAll()
        }
    }

    private fun probeEndpoint(
        base: ApiEndpointStatus,
        url: String,
        spotifySignedIn: Boolean = false
    ): ApiEndpointStatus {
        val startMs = System.currentTimeMillis()
        return try {
            val request = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", "TigerPlayer-HealthCheck")
                .build()
            probeClient.newCall(request).execute().use { response ->
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                // Any HTTP response < 500 (including 400/401/403/405 for HEAD without auth) confirms host reachability.
                val state = when {
                    base.id == "lastfm" && !base.isConfigured -> ApiHealthState.DEGRADED
                    response.code < 500 -> ApiHealthState.HEALTHY
                    else -> ApiHealthState.DEGRADED
                }
                val suffix = if (base.id == "spotify" && !spotifySignedIn) {
                    " • Sign in required"
                } else ""
                base.copy(
                    healthState = state,
                    latencyMs = elapsed,
                    detail = "HTTP ${response.code} • ${elapsed} ms$suffix"
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            base.copy(
                healthState = ApiHealthState.UNREACHABLE,
                latencyMs = null,
                detail = e.javaClass.simpleName.ifBlank { "Network error" }
            )
        }
    }
}
