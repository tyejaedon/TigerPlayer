package com.tigerplayer.data.repository

import com.tigerplayer.BuildConfig
import com.tigerplayer.data.local.NavidromePrefs
import com.tigerplayer.data.model.ApiEndpointStatus
import com.tigerplayer.data.model.ApiHealthState
import com.tigerplayer.data.model.isConfiguredBuildKey
import com.tigerplayer.di.SubsonicRetrofit
import java.net.UnknownServiceException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class ApiKeysConfig(
    val spotifyKeyOk: Boolean,
    val lastfmKeyOk: Boolean,
    val lastfmSecretOk: Boolean,
    val youtubeKeyOk: Boolean
) {
    val lastfmConfigured: Boolean get() = lastfmKeyOk && lastfmSecretOk
    val lastfmPartial: Boolean get() = lastfmKeyOk && !lastfmSecretOk
}

private fun defaultApiKeysConfig(): ApiKeysConfig = ApiKeysConfig(
    spotifyKeyOk = isConfiguredBuildKey(BuildConfig.SPOTIFY_CLIENT_ID),
    lastfmKeyOk = isConfiguredBuildKey(BuildConfig.LASTFM_API_KEY),
    lastfmSecretOk = isConfiguredBuildKey(BuildConfig.LASTFM_API_SECRET),
    youtubeKeyOk = isConfiguredBuildKey(BuildConfig.YOUTUBE_API_KEY)
)

/**
 * Probes configuration and network reachability for TigerPlayer's integrated APIs.
 * Never logs, stores, or returns secret keys, tokens, or credentials.
 */
@Singleton
class ApiHealthRepository internal constructor(
    baseClient: OkHttpClient,
    private val spotifyAuthManager: SpotifyAuthManager,
    private val navidromePrefs: NavidromePrefs,
    private val apiConfigProvider: () -> ApiKeysConfig,
    navidromeClient: OkHttpClient = baseClient
) {
    @Inject
    constructor(
        baseClient: OkHttpClient,
        @SubsonicRetrofit navidromeClient: OkHttpClient,
        spotifyAuthManager: SpotifyAuthManager,
        navidromePrefs: NavidromePrefs
    ) : this(
        baseClient = baseClient,
        spotifyAuthManager = spotifyAuthManager,
        navidromePrefs = navidromePrefs,
        apiConfigProvider = ::defaultApiKeysConfig,
        navidromeClient = navidromeClient
    )

    private val probeClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val navidromeProbeClient: OkHttpClient = navidromeClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun buildInitialStatuses(): List<ApiEndpointStatus> {
        val navidromeUrl = navidromePrefs.serverUrlSnapshot().orEmpty().trim()
        return buildInitialStatuses(navidromeUrl, apiConfigProvider())
    }

    private fun buildInitialStatuses(
        navidromeUrl: String,
        config: ApiKeysConfig
    ): List<ApiEndpointStatus> {
        val navidromeConfigured = navidromeUrl.isNotEmpty()

        return listOf(
            ApiEndpointStatus(
                id = "spotify",
                name = "Spotify Web API",
                category = "Streaming",
                endpointHost = "api.spotify.com",
                keyRequired = true,
                isConfigured = config.spotifyKeyOk,
                detail = if (config.spotifyKeyOk) {
                    "Key configured • Tap check to verify"
                } else {
                    "Client ID missing"
                }
            ),
            ApiEndpointStatus(
                id = "lastfm",
                name = "Last.fm API",
                category = "Scrobbling & Bio",
                endpointHost = "ws.audioscrobbler.com",
                keyRequired = true,
                isConfigured = config.lastfmConfigured,
                detail = when {
                    config.lastfmConfigured -> "Key & secret configured"
                    config.lastfmPartial -> "API key set • Secret missing"
                    else -> "API key missing"
                }
            ),
            ApiEndpointStatus(
                id = "youtube",
                name = "YouTube Data API",
                category = "Music Video",
                endpointHost = "www.googleapis.com",
                keyRequired = true,
                isConfigured = config.youtubeKeyOk,
                detail = if (config.youtubeKeyOk) "API key configured" else "API key missing"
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
        val navidromeCreds = navidromePrefs.credentialsSnapshot()
        val navidromeUrl = navidromeCreds.serverUrl.orEmpty().trim()
        val config = apiConfigProvider()
        val initials = buildInitialStatuses(navidromeUrl, config)
        coroutineScope {
            initials.map { status ->
                async {
                    val isLastfmPartial = status.id == "lastfm" && config.lastfmPartial
                    if (status.keyRequired && !status.isConfigured && !isLastfmPartial) {
                        return@async status.copy(healthState = ApiHealthState.UNCONFIGURED)
                    }
                    val probeUrl = when (status.id) {
                        "spotify" -> "https://api.spotify.com/"
                        "lastfm" -> "https://ws.audioscrobbler.com/2.0/"
                        "youtube" -> "https://www.googleapis.com/"
                        "navidrome" -> {
                            val base = navidromeUrl.trimEnd('/')
                            if (base.isEmpty()) {
                                return@async status.copy(healthState = ApiHealthState.UNCONFIGURED)
                            }
                            val parsed = base.toHttpUrlOrNull()
                            if (parsed == null) {
                                return@async status.copy(
                                    healthState = ApiHealthState.DEGRADED,
                                    latencyMs = null,
                                    detail = "Invalid server URL (expected http:// or https://)"
                                )
                            }
                            if (!parsed.isHttps && !navidromeCreds.allowCleartext) {
                                return@async status.copy(
                                    healthState = ApiHealthState.DEGRADED,
                                    latencyMs = null,
                                    detail = "Cleartext HTTP not consented — re-link server"
                                )
                            }
                            "$base/rest/ping.view"
                        }
                        "lrclib" -> "https://lrclib.net/api/search?q=test"
                        "deezer" -> "https://api.deezer.com/"
                        "itunes" -> "https://itunes.apple.com/"
                        "wikipedia" -> "https://en.wikipedia.org/"
                        else -> return@async status
                    }
                    val spotifySignedIn = if (status.id == "spotify") {
                        spotifyAuthManager.hasStoredSessionWithoutRefresh()
                    } else false
                    probeEndpoint(
                        base = status,
                        url = probeUrl,
                        spotifySignedIn = spotifySignedIn,
                        lastfmSecretMissing = isLastfmPartial
                    )
                }
            }.awaitAll()
        }
    }

    private fun probeEndpoint(
        base: ApiEndpointStatus,
        url: String,
        spotifySignedIn: Boolean = false,
        lastfmSecretMissing: Boolean = false
    ): ApiEndpointStatus {
        val startMs = System.currentTimeMillis()
        val prefix = if (lastfmSecretMissing) "Secret missing • " else ""
        return try {
            val request = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", "TigerPlayer-HealthCheck")
                .build()
            val client = if (base.id == "navidrome") navidromeProbeClient else probeClient
            client.newCall(request).execute().use { response ->
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val code = response.code
                val (httpState, label) = when (code) {
                    in 200..399 -> ApiHealthState.HEALTHY to "HTTP $code • ${elapsed} ms"
                    405 -> ApiHealthState.HEALTHY to "Reachable (HTTP 405) • ${elapsed} ms"
                    401, 403 -> ApiHealthState.DEGRADED to "Auth rejected (HTTP $code) • ${elapsed} ms"
                    404 -> ApiHealthState.DEGRADED to "Endpoint not found (HTTP 404) • ${elapsed} ms"
                    in 500..599 -> ApiHealthState.DEGRADED to "Server error (HTTP $code) • ${elapsed} ms"
                    else -> ApiHealthState.DEGRADED to "HTTP $code • ${elapsed} ms"
                }
                val finalState = if (lastfmSecretMissing) ApiHealthState.DEGRADED else httpState
                val suffix = if (base.id == "spotify" && !spotifySignedIn) {
                    " • Sign in required"
                } else ""
                base.copy(
                    healthState = finalState,
                    latencyMs = elapsed,
                    detail = "$prefix$label$suffix"
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val reason = if (
                e is UnknownServiceException &&
                e.message?.contains("CLEARTEXT", ignoreCase = true) == true
            ) {
                "Blocked by cleartext (HTTP) policy"
            } else {
                e.javaClass.simpleName.ifBlank { "Network error" }
            }
            base.copy(
                healthState = ApiHealthState.UNREACHABLE,
                latencyMs = null,
                detail = "$prefix$reason"
            )
        }
    }
}
