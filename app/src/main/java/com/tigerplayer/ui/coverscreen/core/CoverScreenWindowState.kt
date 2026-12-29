@file:SuppressLint("NewApi")
package com.tigerplayer.ui.coverscreen

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import android.view.Display
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import kotlin.math.max
import kotlin.math.min
import com.tigerplayer.utils.findActivity

private const val TAG = "CoverScreenWindowState"

data class CoverScreenWindowState(
    val widthDp: Int,
    val heightDp: Int,
    val isCoverScreen: Boolean,
    val hasSeparatingHinge: Boolean,
    val displayId: Int = Display.DEFAULT_DISPLAY,
    val isSecondaryDisplay: Boolean = false,
    val isInMultiWindowMode: Boolean = false,
    val hingeOrientation: FoldingFeature.Orientation? = null
)

/**
 * dp band tuned against known cover/outer display profiles across OEMs (approximate,
 * short-edge x long-edge dp at each device's reported density):
 * - Samsung Galaxy Z Flip4/5/6 cover: ~260x260 to ~306x316dp (roughly square).
 * - Motorola Razr (2022) cover: ~246x343dp, aspect ratio ~1.39.
 * - Motorola Razr+ / Razr 50 Ultra (2023/2024) cover: ~409x413dp, aspect ratio ~1.01 - this is
 *   the profile that motivated broadening the original 220..399 / <=450 / <=1.35f band (issue
 *   #125), which only covered the Z Flip family and missed this larger, near-square panel.
 *
 * This heuristic is intentionally permissive on its own; it is only ever consulted as a
 * fallback when [resolveIsCoverScreen] has already ruled out a genuine secondary display and a
 * user-resized multi-window state (split-screen/freeform/DeX - see issue #122), so a wider band
 * does not reopen the false-positive surface those checks close.
 */
fun isCoverScreenHeuristic(widthDp: Int, heightDp: Int): Boolean {
    val shortEdge = min(widthDp, heightDp)
    val longEdge = max(widthDp, heightDp)
    if (shortEdge <= 0 || longEdge <= 0) return false
    val aspectRatio = longEdge.toFloat() / shortEdge.toFloat()
    return shortEdge in 180..440 && longEdge <= 480 && aspectRatio <= 1.55f
}

private val EXTERNAL_DISPLAY_NAME_TOKENS = listOf(
    "dex",
    "hdmi",
    "external",
    "wireless",
    "virtual",
    "cast",
    "scrcpy",
    "monitor",
    "tv"
)

/**
 * True when the window is hosted on a genuinely distinct physical cover [Display] (the
 * Motorola-style true-secondary-display model or Samsung FlexWindow secondary display) rather than
 * merely being resized on the default display or projected onto an external/DeX/presentation screen.
 */
fun isSecondaryDisplayIdentity(
    displayId: Int?,
    displayFlags: Int = 0,
    displayName: String? = null
): Boolean {
    if (displayId == null) return false
    if (displayId == Display.DEFAULT_DISPLAY || displayId == Display.INVALID_DISPLAY) return false
    if ((displayFlags and Display.FLAG_PRESENTATION) != 0) return false
    val normalizedName = displayName?.lowercase().orEmpty()
    if (normalizedName.isNotEmpty() && EXTERNAL_DISPLAY_NAME_TOKENS.any { normalizedName.contains(it) }) {
        return false
    }
    return true
}

/**
 * Resolves the active separating [FoldingFeature] whose orientation is known (horizontal for
 * clamshell flex/tabletop posture, vertical for book-style foldables).
 */
internal fun resolveSeparatingHingeFeature(windowLayoutInfo: WindowLayoutInfo?): FoldingFeature? {
    return windowLayoutInfo
        ?.displayFeatures
        ?.filterIsInstance<FoldingFeature>()
        ?.firstOrNull { feature ->
            feature.isSeparating &&
                (feature.orientation == FoldingFeature.Orientation.VERTICAL ||
                    feature.orientation == FoldingFeature.Orientation.HORIZONTAL)
        }
}

/**
 * Combines the displayId identity signal with the dp/hinge heuristic and rejects ordinary
 * user-resize states. Precedence:
 * 1. Force preview flag ([forcePreview]) allows previewing cover UI on any display.
 * 2. A true secondary display ([isSecondaryDisplay]) is authoritative — there is no ambiguity,
 *    so it wins even if the window happens to also report multi-window mode.
 * 3. Multi-window mode (split-screen, freeform/desktop-mode, Samsung DeX pop-up view) means the
 *    small size is a user resize choice on the *same* display, not a real device posture, so it
 *    is rejected outright.
 * 4. Otherwise, resize-model devices (no second display ever exists) fall back to the dp-size +
 *    hinge heuristic.
 */
internal fun resolveIsCoverScreen(
    widthDp: Int,
    heightDp: Int,
    hasSeparatingHinge: Boolean,
    isSecondaryDisplay: Boolean,
    isInMultiWindowMode: Boolean = false,
    imeBottomDp: Int = 0,
    forcePreview: Boolean = false
): Boolean {
    if (forcePreview) return true
    if (isSecondaryDisplay) return true
    if (isInMultiWindowMode) return false
    val effectiveHeight = heightDp + imeBottomDp
    return isCoverScreenHeuristic(widthDp, effectiveHeight) && !hasSeparatingHinge
}

/**
 * Computes base display/window dimensions in dp immune to soft keyboard (IME) resizing.
 *
 * On API 30+, reads [android.view.WindowMetrics.getBounds] directly so edge-to-edge windows
 * whose `configuration.screenHeightDp` does not shrink when the IME opens are not falsely
 * inflated by adding `imeBottomDp`. Falls back to `configurationHeightDp + imeBottomDp` on
 * API 29 or when no [Activity] window is available.
 */
internal fun resolveBaseWindowDimensions(
    activity: Activity? = null,
    configurationWidthDp: Int,
    configurationHeightDp: Int,
    density: Float = 1f,
    imeBottomDp: Int = 0
): Pair<Int, Int> {
    if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && density > 0f) {
        val bounds = runCatching { activity.windowManager.currentWindowMetrics.bounds }.getOrNull()
        if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
            val metricsWidthDp = (bounds.width() / density).toInt()
            val metricsHeightDp = (bounds.height() / density).toInt()
            return Pair(metricsWidthDp, metricsHeightDp)
        }
    }
    val uninsettedHeight = configurationHeightDp + imeBottomDp
    return Pair(configurationWidthDp, uninsettedHeight)
}

internal fun resolveDisplay(
    context: Context?,
    activity: Activity?,
    view: android.view.View?
): Display? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val viewDisplay = runCatching { view?.display }.getOrNull()
        if (viewDisplay != null && viewDisplay.displayId != Display.INVALID_DISPLAY) {
            return viewDisplay
        }
        val contextDisplay = runCatching { context?.display }.getOrNull()
        if (contextDisplay != null && contextDisplay.displayId != Display.INVALID_DISPLAY) {
            return contextDisplay
        }
        val activityDisplay = runCatching { activity?.display }.getOrNull()
        if (activityDisplay != null && activityDisplay.displayId != Display.INVALID_DISPLAY) {
            return activityDisplay
        }
    }
    @Suppress("DEPRECATION")
    return view?.display ?: activity?.windowManager?.defaultDisplay
}

/**
 * Resolves the display ID for the current composition across View, Context, and Activity.
 * On Android foldables/dual-screen devices, the outer cover panel is a secondary display
 * (displayId != Display.DEFAULT_DISPLAY, typically displayId = 1).
 */
internal fun resolveDisplayId(
    context: Context?,
    activity: Activity?,
    view: android.view.View?
): Int = resolveDisplay(context = context, activity = activity, view = view)?.displayId
    ?: Display.DEFAULT_DISPLAY

@Composable
fun rememberCoverScreenWindowState(
    forcePreview: Boolean = false
): CoverScreenWindowState {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current

    var displayChangeTick by remember { mutableStateOf(0) }

    DisposableEffect(activity, view) {
        val displayManager = (activity ?: context).getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val listener = if (displayManager != null) {
            object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) {
                    displayChangeTick++
                }

                override fun onDisplayRemoved(displayId: Int) {
                    displayChangeTick++
                }

                override fun onDisplayChanged(displayId: Int) {
                    displayChangeTick++
                }
            }
        } else {
            null
        }

        if (displayManager != null) {
            try {
                displayManager.registerDisplayListener(listener, null)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to register DisplayManager.DisplayListener", e)
            }
        }

        onDispose {
            if (displayManager != null) {
                try {
                    displayManager.unregisterDisplayListener(listener)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to unregister DisplayManager.DisplayListener", e)
                }
            }
        }
    }

    val windowLayoutInfo by produceState<WindowLayoutInfo?>(initialValue = null, activity) {
        if (activity == null) {
            value = null
            return@produceState
        }
        WindowInfoTracker.getOrCreate(activity)
            .windowLayoutInfo(activity)
            .collect { value = it }
    }

    val separatingHinge = resolveSeparatingHingeFeature(windowLayoutInfo)
    val hasSeparatingHinge = separatingHinge != null
    val hingeOrientation = separatingHinge?.orientation

    val activeDisplay = remember(activity, view, displayChangeTick) {
        resolveDisplay(context = context, activity = activity, view = view)
    }
    val displayId = activeDisplay?.displayId ?: Display.DEFAULT_DISPLAY
    val isSecondaryDisplay = isSecondaryDisplayIdentity(
        displayId = displayId,
        displayFlags = activeDisplay?.flags ?: 0,
        displayName = activeDisplay?.name
    )
    val isInMultiWindowMode = activity?.isInMultiWindowMode == true

    val canUseWindowMetrics = remember(
        activity,
        density.density,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        displayChangeTick
    ) {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && density.density > 0f) {
            val bounds = runCatching { activity.windowManager.currentWindowMetrics.bounds }.getOrNull()
            bounds != null && bounds.width() > 0 && bounds.height() > 0
        } else {
            false
        }
    }
    // Skip observing WindowInsets.ime on API 30+ when valid window metrics are available so
    // callers do not recompose on every IME animation frame, while keeping fallback live.
    val imeBottomDp = if (canUseWindowMetrics) {
        0
    } else {
        val imeBottom = WindowInsets.ime.getBottom(density)
        with(density) { imeBottom.toDp().value.toInt() }
    }
    val (baseWidthDp, baseHeightDp) = remember(
        activity,
        density.density,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        imeBottomDp,
        displayChangeTick
    ) {
        resolveBaseWindowDimensions(
            activity = activity,
            configurationWidthDp = configuration.screenWidthDp,
            configurationHeightDp = configuration.screenHeightDp,
            density = density.density,
            imeBottomDp = imeBottomDp
        )
    }

    val isCover = resolveIsCoverScreen(
        widthDp = baseWidthDp,
        heightDp = baseHeightDp,
        hasSeparatingHinge = hasSeparatingHinge,
        isSecondaryDisplay = isSecondaryDisplay,
        isInMultiWindowMode = isInMultiWindowMode,
        forcePreview = forcePreview
    )

    return remember(
        baseWidthDp,
        baseHeightDp,
        isCover,
        hasSeparatingHinge,
        displayId,
        isSecondaryDisplay,
        isInMultiWindowMode,
        hingeOrientation
    ) {
        CoverScreenWindowState(
            widthDp = baseWidthDp,
            heightDp = baseHeightDp,
            isCoverScreen = isCover,
            hasSeparatingHinge = hasSeparatingHinge,
            displayId = displayId,
            isSecondaryDisplay = isSecondaryDisplay,
            isInMultiWindowMode = isInMultiWindowMode,
            hingeOrientation = hingeOrientation
        )
    }
}
