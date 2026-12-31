package com.tigerplayer.ui.main

import com.tigerplayer.navigation.Screen

fun shouldShowBottomNavigation(
    currentRoute: String?,
    isImmersiveOverlayVisible: Boolean,
    isImeVisible: Boolean = false
): Boolean {
    return !isImmersiveOverlayVisible && !isImeVisible && currentRoute != Screen.SonicPrism.route
}

