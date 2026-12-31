@file:Suppress("AssignedValueIsNeverRead")
@file:SuppressLint("NewApi")

package com.tigerplayer.ui.main

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.tigerplayer.navigation.BottomNavTab
import com.tigerplayer.navigation.MainNavigationPresets
import com.tigerplayer.navigation.Screen
import com.tigerplayer.ui.cloud.CloudScreen
import com.tigerplayer.ui.dashboard.DashboardViewModel
import com.tigerplayer.ui.youtube.YouTubeSearchScreen
import com.tigerplayer.ui.home.HomeScreen
import com.tigerplayer.ui.home.HomeViewModel
import com.tigerplayer.ui.library.LibraryScreen
import com.tigerplayer.ui.library.ScanningOverlay
import com.tigerplayer.ui.coverscreen.CoverScreenMiniHub
import com.tigerplayer.ui.coverscreen.CoverScreenTestTags
import com.tigerplayer.ui.coverscreen.CoverScreenWindowState
import com.tigerplayer.ui.coverscreen.rememberCoverScreenWindowState
import com.tigerplayer.ui.player.FullPlayerScreen
import com.tigerplayer.ui.player.MiniPlayer
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.prism.PrismViewModel
import com.tigerplayer.ui.prism.SonicPrismRoute
import com.tigerplayer.ui.settings.SettingsViewModel
import com.tigerplayer.data.local.TigerSettingsState
import com.tigerplayer.ui.theme.glassEffect

// ------------------------------
// UI STATE MACHINE (CLEAN CONTROL)
// ------------------------------
private enum class PlayerSheetState {
    MINI,
    EXPANDED
}

@Composable
fun MainScreen(
    // PlayerViewModel is passed from MainActivity because it dictates global UI (Mini/Full player)
    playerViewModel: PlayerViewModel,
    onNavigateToSpotifyPlaylist: (String, String, String?) -> Unit,
    onNavigateToSpotifyAlbum: (String, String, String?) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToNavidromeLogin: () -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToPlaylist: (Long, String) -> Unit,
    onNavigateToDaylistDetail: () -> Unit,
    onNavigateToDiscoverWeeklyDetail: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToQueue: () -> Unit,
    dashboardViewModel: DashboardViewModel? = null,
    settingsViewModel: SettingsViewModel? = null,
    // Test-only seam: rememberCoverScreenWindowState() needs a real Activity/display to produce a
    // genuine cover-screen Configuration, which an instrumented Compose test can't simulate. Left
    // null in production so real callers are unaffected (see CoverScreenMountingTest).
    windowStateOverride: CoverScreenWindowState? = null
) {
    val effectiveSettingsViewModel = if (windowStateOverride == null) (settingsViewModel ?: hiltViewModel()) else null
    val settingsState by effectiveSettingsViewModel?.settingsState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(TigerSettingsState()) }
    val windowState = windowStateOverride ?: rememberCoverScreenWindowState(
        forcePreview = settingsState.coverScreenPreviewMode
    )
    val isCoverScreen = windowState.isCoverScreen
    val sharedDashboardViewModel = dashboardViewModel ?: hiltViewModel()

    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val prismViewModel: PrismViewModel = hiltViewModel()

    // Audio must load regardless of shell: the cover-screen mini hub reads the same
    // playerViewModel.uiState as the full shell.
    LaunchedEffect(Unit) {
        playerViewModel.loadLocalAudio(forceRefresh = false)
    }

    if (isCoverScreen) {
        // Cover-screen users get the purpose-built gesture-first mini hub instead of the full
        // app shell (Scaffold + bottom NavigationBar) squeezed into a ~1.9-3.4in panel.
        CoverScreenMiniHub(
            playerViewModel = playerViewModel,
            dashboardViewModel = sharedDashboardViewModel,
            prismViewModel = prismViewModel,
            windowState = windowState,
            modifier = Modifier
                .fillMaxSize()
                .testTag(CoverScreenTestTags.MINI_HUB_ROOT)
        )
        return
    }

    // isCoverScreen is always false past this point (the cover-screen branch already returned).
    val navigationPreset = MainNavigationPresets.Default

    val tabNavController = rememberNavController()
    val haptic = LocalHapticFeedback.current

    var playerState by remember { mutableStateOf(PlayerSheetState.MINI) }
    val isExpanded = playerState == PlayerSheetState.EXPANDED
    val hasTrack = uiState.currentTrack != null
    var isImmersiveOverlayVisible by remember { mutableStateOf(false) }

    // Keep service-visible fullscreen state in sync for fullscreen-only haptic policies.
    LaunchedEffect(isExpanded) {
        playerViewModel.setFullPlayerActive(isExpanded)
    }

    DisposableEffect(Unit) {
        onDispose {
            playerViewModel.setFullPlayerActive(false)
        }
    }

    // Let the physical back button close the full-screen player
    BackHandler(enabled = isExpanded) {
        playerState = PlayerSheetState.MINI
    }

    // --- Z-AXIS MODAL PHYSICS (Apple Music / Spotify Style) ---
    val appScale by animateFloatAsState(
        targetValue = if (isExpanded && !navigationPreset.minimizeBackdropPushback) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 250f),
        label = "AppScale"
    )
    val appCornerRadius by animateDpAsState(
        targetValue = if (isExpanded && !navigationPreset.minimizeBackdropPushback) 32.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 250f),
        label = "AppCornerRadius"
    )
    val appAlpha by animateFloatAsState(
        targetValue = if (isExpanded && !navigationPreset.minimizeBackdropPushback) 0.4f else 1f,
        animationSpec = tween(400),
        label = "AppAlpha"
    )

    val tabs = navigationPreset.tabs
    val isLightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {

        // ==============================
        // LAYER 1 — APP SHELL (WITH Z-AXIS PUSHBACK)
        // ==============================
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = appScale
                    scaleY = appScale
                    alpha = appAlpha
                }
                .clip(RoundedCornerShape(appCornerRadius.coerceAtLeast(0.dp))),
            bottomBar = {
                val backStack by tabNavController.currentBackStackEntryAsState()
                val destination = backStack?.destination
                val shouldShowBottomNavigation = shouldShowBottomNavigation(
                    currentRoute = destination?.route,
                    isImmersiveOverlayVisible = isImmersiveOverlayVisible,
                    isImeVisible = isImeVisible
                )

                AnimatedVisibility(
                    visible = shouldShowBottomNavigation,
                    enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(200)),
                    exit = shrinkVertically(tween(250)) + fadeOut(tween(200))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            // Ensure the bottom bar accounts for edge-to-edge navigation gestures
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .glassEffect(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    ) {
                        AnimatedVisibility(
                            visible = hasTrack && !isExpanded,
                            enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(250)) + fadeOut(tween(200))
                        ) {
                            Column {
                                MiniPlayer(
                                    viewModel = playerViewModel,
                                    onExpandClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        playerViewModel.onFullPlayerOpened(isCoverOptimized = isCoverScreen)
                                        playerState = PlayerSheetState.EXPANDED
                                    }
                                )

                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 24.dp),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isLightTheme) 0.18f else 0.08f)
                                )
                            }
                        }

                        NavigationBar(
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp,
                            modifier = Modifier
                                .background(Color.Transparent)
                                .testTag(MainScreenTestTags.BOTTOM_NAVIGATION_BAR)
                        ) {
                            tabs.forEach { tab ->
                                val selected = destination?.hierarchy?.any { it.route == tab.route } == true

                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        playerViewModel.clearSearch()

                                        tabNavController.navigate(tab.route) {
                                            // Pop up to the start destination of the graph to
                                            // avoid building up a large stack of destinations
                                            popUpTo(tabNavController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            // Avoid multiple copies of the same destination when
                                            // reselecting the same item
                                            launchSingleTop = true
                                            // Restore state when reselecting a previously selected item
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = tab.title,
                                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.title,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    alwaysShowLabel = navigationPreset.showTabLabels,
                                    colors = NavigationBarItemDefaults.colors(
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->

            // ==============================
            // LAYER 2 — NAVIGATION STAGE
            // ==============================
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = padding.calculateBottomPadding())
                    .consumeWindowInsets(padding)
            ) {
                NavHost(
                    navController = tabNavController,
                    startDestination = navigationPreset.startDestinationRoute,
                    enterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { fullWidth -> fullWidth },
                            animationSpec = tween(300, easing = FastOutSlowInEasing)
                        ) + fadeIn(animationSpec = tween(300))
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { fullWidth -> -fullWidth / 4 },
                            animationSpec = tween(300, easing = FastOutSlowInEasing)
                        ) + fadeOut(animationSpec = tween(300))
                    },
                    popEnterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { fullWidth -> -fullWidth / 4 },
                            animationSpec = tween(300, easing = FastOutSlowInEasing)
                        ) + fadeIn(animationSpec = tween(300))
                    },
                    popExitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { fullWidth -> fullWidth },
                            animationSpec = tween(300, easing = FastOutSlowInEasing)
                        ) + fadeOut(animationSpec = tween(300))
                    }
                ) {
                    composable(BottomNavTab.Home.route) {
                        // 🔥 HILT INTEGRATION: The HomeViewModel is dynamically scoped right here!
                        // It will live as long as the NavHost exists.
                        val homeViewModel: HomeViewModel = hiltViewModel()

                        HomeScreen(
                            viewModel = playerViewModel,
                            homeViewModel = homeViewModel,
                            dashboardViewModel = sharedDashboardViewModel,
                            prismViewModel = prismViewModel,
                            onNavigateToSonicPrism = {
                                tabNavController.navigate(com.tigerplayer.navigation.Screen.SonicPrism.route)
                            },
                            onNavigateToAlbum = onNavigateToAlbum,
                            onNavigateToSettings = onNavigateToSettings,
                            onNavigatetoArtist = onNavigateToArtist,
                            onNavigateToDaylist = onNavigateToDaylistDetail,
                            onNavigateToDiscoverWeekly = onNavigateToDiscoverWeeklyDetail,
                            onBottomNavigationVisibilityChanged = { isImmersiveOverlayVisible = it }
                        )
                    }

                    composable(BottomNavTab.Library.route) {
                        LibraryScreen(
                            viewModel = playerViewModel,
                            onNavigateToArtist = onNavigateToArtist,
                            onNavigateToAlbum = onNavigateToAlbum,
                            onNavigateToPlaylist = onNavigateToPlaylist
                        )
                    }

                    composable(BottomNavTab.Cloud.route) {
                        // CloudScreen inside inherently uses hiltViewModel() based on your earlier code
                        CloudScreen(
                            onNavigateToSpotifyPlaylist = onNavigateToSpotifyPlaylist,
                            onNavigateToSpotifyAlbum = onNavigateToSpotifyAlbum,
                            onNavigateToNavidromeLogin = onNavigateToNavidromeLogin,
                            onNavigateToYouTubeSearch = {
                                tabNavController.navigate(com.tigerplayer.navigation.Screen.YouTubeSearch.route)
                            }
                        )
                    }

                    composable(Screen.SonicPrism.route) {
                        SonicPrismRoute(
                            // Deliberately the MainScreen-owned instance, not a fresh
                            // hiltViewModel() - Home and this screen must not diverge.
                            viewModel = prismViewModel,
                            onBackClick = { tabNavController.popBackStack() }
                        )
                    }

                    composable(com.tigerplayer.navigation.Screen.YouTubeSearch.route) {
                        YouTubeSearchScreen(
                            onBackClick = {
                                tabNavController.popBackStack()
                            },
                        )
                    }
                }
            }
        }

        // ==============================
        // LAYER 3 — FULL PLAYER SHEET
        // ==============================
        AnimatedVisibility(
            visible = isExpanded,
            modifier = Modifier.fillMaxSize(),
            enter = if (navigationPreset.compactPlayerSheetMotion) {
                fadeIn(animationSpec = tween(180))
            } else {
                slideInVertically(
                    initialOffsetY = { fullHeight -> fullHeight },
                    animationSpec = spring(
                        dampingRatio = 0.85f,
                        stiffness = 250f
                    )
                ) + fadeIn(
                    animationSpec = tween(200)
                )
            },
            exit = if (navigationPreset.compactPlayerSheetMotion) {
                fadeOut(animationSpec = tween(140))
            } else {
                slideOutVertically(
                    targetOffsetY = { fullHeight -> fullHeight },
                    animationSpec = spring(
                        dampingRatio = 0.85f,
                        stiffness = 250f
                    )
                ) + fadeOut(
                    animationSpec = tween(200)
                )
            }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Modal input shield: consume any tap not handled by the fullscreen player.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                )

                FullPlayerScreen(
                    viewModel = playerViewModel,
                    isCoverOptimized = isCoverScreen,
                    onCollapse = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        playerState = PlayerSheetState.MINI
                    },
                    onOpenQueueScreen = {
                        playerState = PlayerSheetState.MINI
                        onNavigateToQueue()
                    },
                    onNavigateToAlbum = {
                        playerState = PlayerSheetState.MINI
                        onNavigateToAlbum(it)
                    }
                )
            }
        }

        // ==============================
        // LAYER 4 — SYSTEM OVERLAY
        // ==============================
        if (uiState.isScanning) {
            ScanningOverlay(
                progress = uiState.scanProgress,
                total = uiState.totalFilesToScan
            )
        }
    }
}

