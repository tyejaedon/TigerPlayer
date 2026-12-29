package com.tigerplayer.di

import com.google.gson.Gson
import com.tigerplayer.BuildConfig
import com.tigerplayer.data.local.NavidromePrefs
import com.tigerplayer.data.remote.DeezerRateLimitInterceptor
import com.tigerplayer.data.remote.api.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.net.UnknownServiceException
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Qualifier
import javax.inject.Singleton

// --- Qualifiers: The Magical Signposts ---
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class SpotifyRetrofit
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class SpotifyAuthRetrofit
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class SubsonicRetrofit
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class WikipediaRetrofit
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ITunesRetrofit
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class LrclibRetrofit
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class AutoEqRetrofit
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class KugouRetrofit
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class DeezerRetrofit

@Singleton
class SubsonicHostManager @Inject constructor() {
    data class Target(val baseUrl: String, val allowCleartext: Boolean)

    @Volatile
    var activeTarget: Target? = null
        private set

    var currentBaseUrl: String
        get() = activeTarget?.baseUrl ?: "http://localhost/"
        set(value) {
            activeTarget = Target(baseUrl = value, allowCleartext = false)
        }

    fun setTarget(baseUrl: String, allowCleartext: Boolean) {
        activeTarget = Target(
            baseUrl = baseUrl,
            allowCleartext = allowCleartext && baseUrl.startsWith("http://", ignoreCase = true)
        )
    }

    fun clearTarget() {
        activeTarget = null
    }
}

class HttpsOnlyInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (!url.isHttps) {
            throw UnknownServiceException("Cleartext HTTP is not permitted for ${url.host}")
        }
        return chain.proceed(chain.request())
    }
}

/**
 * Enforces HTTPS everywhere except the exact host:port explicitly consented by the user
 * for self-hosted Navidrome (issue #549). Must be installed as both an application
 * interceptor (after [DynamicUrlInterceptor]) and a network interceptor so redirects
 * cannot downgrade to an unconsented cleartext host.
 */
class ConsentedNavidromeCleartextInterceptor(
    private val navidromePrefs: NavidromePrefs,
    private val hostManager: SubsonicHostManager
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (!url.isHttps && !isConsentedHttpTarget(url)) {
            throw UnknownServiceException(
                "Cleartext HTTP is not permitted for ${url.host}:${url.port} without Navidrome consent"
            )
        }
        return chain.proceed(chain.request())
    }

    private fun isConsentedHttpTarget(url: HttpUrl): Boolean {
        val active = hostManager.activeTarget
        if (active != null && active.allowCleartext) {
            val activeUrl = active.baseUrl.toHttpUrlOrNull()
            if (activeUrl != null && !activeUrl.isHttps && matchesHostAndPort(activeUrl, url)) {
                return true
            }
        }
        val creds = navidromePrefs.credentialsSnapshot()
        if (creds.allowCleartext) {
            val savedUrl = creds.serverUrl?.toHttpUrlOrNull()
            if (savedUrl != null && !savedUrl.isHttps && matchesHostAndPort(savedUrl, url)) {
                return true
            }
        }
        return false
    }

    private fun matchesHostAndPort(consented: HttpUrl, request: HttpUrl): Boolean =
        consented.host.equals(request.host, ignoreCase = true) && consented.port == request.port
}

class DynamicUrlInterceptor(private val hostManager: SubsonicHostManager) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val dynamicUrl = hostManager.currentBaseUrl.toHttpUrlOrNull()

        val finalRequest = if (dynamicUrl != null && request.url.host == "localhost") {
            val newUrl = request.url.newBuilder()
                .scheme(dynamicUrl.scheme)
                .host(dynamicUrl.host)
                .port(dynamicUrl.port)
                .build()
            request.newBuilder().url(newUrl).build()
        } else request

        return chain.proceed(finalRequest)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val SPOTIFY_BASE_URL = "https://api.spotify.com/"
    private const val SPOTIFY_AUTH_URL = "https://accounts.spotify.com/"
    private const val WIKI_BASE_URL = "https://en.wikipedia.org/"
    private const val ITUNES_BASE_URL = "https://itunes.apple.com/"
    private const val LRCLIB_BASE_URL = "https://lrclib.net/"
    private const val KUGOU_BASE_URL = "https://krcs.kugou.com/"
    private const val DEEZER_BASE_URL = "https://api.deezer.com/"

    @Provides
    @Singleton
    fun provideGson(): Gson = Gson()

    @Provides
    @Singleton
    fun provideBaseClient(): OkHttpClient {
        val httpsOnly = HttpsOnlyInterceptor()
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
            .addInterceptor(httpsOnly)
            .addNetworkInterceptor(httpsOnly)
            .build()
    }

    @Provides
    @Singleton
    @SubsonicRetrofit
    fun provideSubsonicClient(
        host: SubsonicHostManager,
        navidromePrefs: NavidromePrefs
    ): OkHttpClient {
        val cleartextGate = ConsentedNavidromeCleartextInterceptor(navidromePrefs, host)
        return OkHttpClient.Builder()
            .addInterceptor(DynamicUrlInterceptor(host))
            .addInterceptor(cleartextGate)
            .addNetworkInterceptor(cleartextGate)
            .connectionSpecs(
                listOf(
                    ConnectionSpec.MODERN_TLS,
                    ConnectionSpec.COMPATIBLE_TLS,
                    ConnectionSpec.CLEARTEXT
                )
            )
            // Extended timeouts for self-hosted Navidrome servers
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    @LrclibRetrofit
    fun provideLrclibClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header(
                    "User-Agent",
                    "TigerPlayer/${BuildConfig.VERSION_NAME} (https://github.com/tyejaedon/TigerPlayer)"
                )
                .build()
            chain.proceed(request)
        }
        .build()

    @Provides
    @Singleton
    @DeezerRetrofit
    fun provideDeezerClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .addInterceptor(DeezerRateLimitInterceptor())
        .build()

    // --- Retrofit Builders ---


    @Provides
    @Singleton
    fun provideNeteaseApi(client: OkHttpClient): com.tigerplayer.data.remote.api.NeteaseApi {
        return Retrofit.Builder()
            .baseUrl("https://music.163.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(com.tigerplayer.data.remote.api.NeteaseApi::class.java)
    }

    @Provides
    @Singleton
    fun provideWeatherApi(client: OkHttpClient): WeatherApiService {
        return Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(WeatherApiService::class.java)
    }



    @Provides
    @Singleton
    @SubsonicRetrofit
    fun provideSubsonicRetrofit(@SubsonicRetrofit client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl("http://localhost/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    @SpotifyRetrofit
    fun provideSpotifyRetrofit(client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(SPOTIFY_BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    @SpotifyAuthRetrofit
    fun provideSpotifyAuthRetrofit(client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(SPOTIFY_AUTH_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    @LrclibRetrofit
    fun provideLrclibRetrofit(@LrclibRetrofit client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(LRCLIB_BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    @WikipediaRetrofit
    fun provideWikipediaRetrofit(client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(WIKI_BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    @ITunesRetrofit
    fun provideITunesRetrofit(client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(ITUNES_BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    @Provides
    @Singleton
    @DeezerRetrofit
    fun provideDeezerRetrofit(@DeezerRetrofit client: OkHttpClient, gson: Gson): Retrofit =
        Retrofit.Builder()
            .baseUrl(DEEZER_BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()

    @Provides
    @Singleton
    @KugouRetrofit
    fun provideKugouRetrofit(client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(KUGOU_BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    // --- API Service Implementations ---

    @Provides
    @Singleton
    fun provideSubsonicApi(@SubsonicRetrofit retrofit: Retrofit): NavidromeApiService =
        retrofit.create(NavidromeApiService::class.java)

    @Provides
    @Singleton
    fun provideSpotifyApi(@SpotifyRetrofit retrofit: Retrofit): SpotifyApiService =
        retrofit.create(SpotifyApiService::class.java)

    @Provides
    @Singleton
    fun provideSpotifyAuthApi(@SpotifyAuthRetrofit retrofit: Retrofit): SpotifyAuthApi =
        retrofit.create(SpotifyAuthApi::class.java)

    @Provides
    @Singleton
    fun provideLrclibApi(@LrclibRetrofit retrofit: Retrofit): LrclibApi =
        retrofit.create(LrclibApi::class.java)

    @Provides
    @Singleton
    fun provideWikipediaApi(@WikipediaRetrofit retrofit: Retrofit): WikipediaApi =
        retrofit.create(WikipediaApi::class.java)

    @Provides
    @Singleton
    fun provideITunesApi(@ITunesRetrofit retrofit: Retrofit): ITunesApi =
        retrofit.create(ITunesApi::class.java)

    @Provides
    @Singleton
    fun provideKugouApi(@KugouRetrofit retrofit: Retrofit): KugouApi =
        retrofit.create(KugouApi::class.java)

    @Provides
    @Singleton
    fun provideDeezerApi(@DeezerRetrofit retrofit: Retrofit): DeezerApiService =
        retrofit.create(DeezerApiService::class.java)

    // --- LAST.FM INJECTIONS ---

    @Provides
    @Singleton
    @Named("LastFmRetrofit") // Use Named so Hilt doesn't confuse it with Spotify's Retrofit
    fun provideLastFmRetrofit(baseClient: OkHttpClient): Retrofit {
        val lastFmClient = baseClient.newBuilder()
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "TigerPlayer/${com.tigerplayer.BuildConfig.VERSION_NAME} (Android)")
                    .build()
                chain.proceed(request)
            }
            .build()

        return Retrofit.Builder()
            .baseUrl("https://ws.audioscrobbler.com/")
            .client(lastFmClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    @Provides
    @Singleton
    fun provideLastFmApi(@Named("LastFmRetrofit") retrofit: Retrofit): LastFmApi {
        return retrofit.create(LastFmApi::class.java)
    }

    // --- AUTOEQ INJECTIONS ---

    @Provides
    @Singleton
    @AutoEqRetrofit
    fun provideAutoEqRetrofit(client: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/")
            .client(client)
            .build()
    }

    @Provides
    @Singleton
    fun provideAutoEqApi(@AutoEqRetrofit retrofit: Retrofit): AutoEqApi {
        return retrofit.create(AutoEqApi::class.java)
    }
}

