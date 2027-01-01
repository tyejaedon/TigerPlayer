package com.tigerplayer

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.compose.rememberNavController
import com.tigerplayer.data.local.SettingsDataStore
import com.tigerplayer.data.local.ThemeMode
import com.tigerplayer.data.repository.PkceGenerator
import com.tigerplayer.data.repository.SpotifyAppRemoteClient
import com.tigerplayer.data.repository.SpotifyAuthError
import com.tigerplayer.data.repository.SpotifyAuthManager
import com.tigerplayer.navigation.TigerPlayerNavGraph
import com.tigerplayer.ui.player.PipVisualizerSurface
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.settings.SettingsViewModel
import com.tigerplayer.data.repository.LastFmRepository
import com.tigerplayer.engine.scrobble.ScrobbleEngine
import com.tigerplayer.ui.theme.TigerPlayerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.security.MessageDigest
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // --- DEPENDENCIES ---
    @Inject
    lateinit var authManager: SpotifyAuthManager

    @Inject
    lateinit var spotifyAppRemoteClient: SpotifyAppRemoteClient

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    @Inject
    lateinit var lastFmRepository: LastFmRepository

    @Inject
    lateinit var scrobbleEngine: ScrobbleEngine

    private val playerViewModel: PlayerViewModel by viewModels()
    private val isInPipMode = MutableStateFlow(false)
    private val authMessage = MutableStateFlow<String?>(null)
    @Volatile
    private var isPipDisabledByUser = false

    private var pendingCodeVerifier: String? = null
    private var pendingOAuthState: String? = null

    private val redirectUri = "tigerplayer://callback"

    // --- 2. LIFECYCLE ---
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        pendingCodeVerifier = savedInstanceState?.getString(KEY_PENDING_CODE_VERIFIER)
        pendingOAuthState = savedInstanceState?.getString(KEY_PENDING_OAUTH_STATE)

        lifecycleScope.launch {
            settingsDataStore.settingsFlow.collect { settings ->
                isPipDisabledByUser = settings.disablePip
            }
        }

        // Handle a cold-start launch via the tigerplayer://callback deep link
        handleSpotifyRedirect(intent)

        setContent {
            val pipMode by isInPipMode.collectAsState()
            val authMessageState by authMessage.collectAsState()
            val snackbarHostState = remember { SnackbarHostState() }
            val settingsViewModel: SettingsViewModel =
                hiltViewModel(checkNotNull(LocalViewModelStoreOwner.current) {
                    "No ViewModelStoreOwner was provided via LocalViewModelStoreOwner"
                }, null)
            val settingsState by settingsViewModel.settingsState.collectAsState()
            val themeMode = settingsState.themeMode

            val useDarkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            TigerPlayerTheme(
                darkTheme = useDarkTheme,
                pureAmoledBlack = settingsState.pureAmoledBlack,
                accentStyle = settingsState.accentStyle
            ) {
                LaunchedEffect(authMessageState) {
                    authMessageState?.let { message ->
                        snackbarHostState.showSnackbar(message)
                        authMessage.value = null
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    containerColor = MaterialTheme.colorScheme.background
                ) { innerPadding ->
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        if (pipMode) {
                            PipVisualizerSurface(playerViewModel = playerViewModel)
                        } else {
                            val navController = rememberNavController()
                            TigerPlayerNavGraph(
                                navController = navController,
                                playerViewModel = playerViewModel
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSpotifyRedirect(intent)
    }

    private fun handleSpotifyRedirect(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "tigerplayer" || uri.host != "callback") return

        if (uri.path == "/lastfm") {
            val token = uri.getQueryParameter("token")
            if (token.isNullOrBlank()) {
                authMessage.value = "Last.fm authorization cancelled or missing token."
                return
            }
            lifecycleScope.launch {
                val result = lastFmRepository.completeAuth(token)
                result.onSuccess { user ->
                    scrobbleEngine.clearAuthError()
                    authMessage.value = "Connected Last.fm as $user"
                    scrobbleEngine.flushQueue()
                }.onFailure { err ->
                    authMessage.value = err.message ?: "Last.fm authorization failed."
                }
            }
            return
        }

        val code = uri.getQueryParameter("code")
        val error = uri.getQueryParameter("error")
        val returnedState = uri.getQueryParameter("state")
        val verifier = pendingCodeVerifier
        val expectedState = pendingOAuthState

        when {
            code != null && verifier != null -> {
                if (expectedState == null || returnedState == null ||
                    !MessageDigest.isEqual(
                        expectedState.toByteArray(Charsets.UTF_8),
                        returnedState.toByteArray(Charsets.UTF_8)
                    )
                ) {
                    Log.w("SpotifyAuth", "OAuth callback rejected due to missing or mismatched state.")
                    authManager.setAuthError(SpotifyAuthError.fromCallback("invalid_state"))
                    pendingCodeVerifier = null
                    pendingOAuthState = null
                    return
                }
                if (BuildConfig.DEBUG) {
                    Log.d("SpotifyAuth", "Code acquired! Swapping for token...")
                }
                lifecycleScope.launch {
                    try {
                        val token = authManager.exchangeCodeForToken(code, redirectUri, verifier)
                        if (token.isNotEmpty()) {
                            authManager.clearAuthError()
                            playerViewModel.onAuthSuccess(token)
                            if (BuildConfig.DEBUG) {
                                Log.d("SpotifyAuth", "Token exchange complete. Spotify App Remote will connect on playback request.")
                            }
                        } else {
                            authManager.setAuthError(SpotifyAuthError.emptyToken())
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.e("SpotifyAuth", "Token exchange failed: ${e.message}")
                        authManager.setAuthError(SpotifyAuthError.tokenExchangeFailed(e.message))
                    } finally {
                        pendingCodeVerifier = null
                        pendingOAuthState = null
                    }
                }
            }
            error != null -> {
                Log.e("SpotifyAuth", "Auth Error: $error")
                authManager.setAuthError(SpotifyAuthError.fromCallback(error))
                pendingCodeVerifier = null
                pendingOAuthState = null
            }
            else -> {
                Log.w("SpotifyAuth", "Redirect received with neither code nor error.")
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (shouldEnterPictureInPicture()) {
            enterPlayerPictureInPicture()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode.value = isInPictureInPictureMode
    }

    override fun onResume() {
        super.onResume()
        spotifyAppRemoteClient.registerActivity(this)
        playerViewModel.refreshBluetoothRouteState()
    }

    override fun onPause() {
        spotifyAppRemoteClient.registerActivity(null)
        super.onPause()
    }

    private fun shouldEnterPictureInPicture(): Boolean {
        if (isFinishing || isDestroyed || isInPipMode.value) return false
        if (isPipDisabledByUser) return false
        val uiState = playerViewModel.uiState.value
        return uiState.isPlaying && uiState.currentTrack != null
    }

    private fun enterPlayerPictureInPicture() {
        val aspectRatio = Rational(1, 1)
        val paramsBuilder = PictureInPictureParams.Builder()
            .setAspectRatio(aspectRatio)

        enterPictureInPictureMode(paramsBuilder.build())
    }

    fun authenticateSpotify() {
        authManager.clearAuthError()
        val clientId = BuildConfig.SPOTIFY_CLIENT_ID

        if (clientId.startsWith("MISSING_")) {
            Log.e("SpotifyAuth", "Spotify client ID is missing in BuildConfig/secrets.properties")
            authManager.setAuthError(SpotifyAuthError.missingClientId())
            return
        }

        if (!hasInternetConnection()) {
            Log.e("SpotifyAuth", "Auth launch blocked: no active internet connection")
            authManager.setAuthError(SpotifyAuthError.noInternet())
            return
        }

        val verifier = PkceGenerator.generateCodeVerifier()
        val challenge = PkceGenerator.generateCodeChallenge(verifier)
        val oauthState = PkceGenerator.generateState()
        pendingCodeVerifier = verifier
        pendingOAuthState = oauthState

        val scopes = SpotifyAuthManager.REQUESTED_SCOPES.joinToString(" ")

        val uri = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("state", oauthState)
            .appendQueryParameter("scope", scopes)
            .build()

        CustomTabsIntent.Builder().build().launchUrl(this, uri)
    }

    fun authenticateLastfm() {
        if (!lastFmRepository.isConfigured()) {
            authMessage.value = "Last.fm API credentials are not configured in this build."
            return
        }
        if (!hasInternetConnection()) {
            authMessage.value = "Internet connection required to connect Last.fm."
            return
        }
        val uri = Uri.parse(lastFmRepository.buildAuthUrl())
        CustomTabsIntent.Builder().build().launchUrl(this, uri)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_CODE_VERIFIER, pendingCodeVerifier)
        outState.putString(KEY_PENDING_OAUTH_STATE, pendingOAuthState)
    }

    private fun hasInternetConnection(): Boolean {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private companion object {
        const val KEY_PENDING_CODE_VERIFIER = "pending_code_verifier"
        const val KEY_PENDING_OAUTH_STATE = "pending_oauth_state"
    }
}
