package com.ataik.suilauncher

import android.os.Build
import android.view.WindowInsets

/** Insets that matter to the edge-to-edge launcher canvas. */
internal data class SystemBarInsets(val top: Int, val bottom: Int)

/**
 * Returns the safe top/bottom edges, including display cutouts and the system
 * gesture area. Both edges are zero on devices without such insets.
 */
internal fun WindowInsets.systemBarInsets(): SystemBarInsets {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bars = getInsets(WindowInsets.Type.systemBars())
        val cutout = getInsets(WindowInsets.Type.displayCutout())
        val gestures = getInsets(WindowInsets.Type.systemGestures())
        return SystemBarInsets(
            top = maxOf(bars.top, cutout.top),
            bottom = maxOf(bars.bottom, cutout.bottom, gestures.bottom),
        )
    }

    @Suppress("DEPRECATION")
    val barTop = systemWindowInsetTop

    @Suppress("DEPRECATION")
    val barBottom = systemWindowInsetBottom

    val cutoutTop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        displayCutout?.safeInsetTop ?: 0
    } else {
        0
    }
    val cutoutBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        displayCutout?.safeInsetBottom ?: 0
    } else {
        0
    }
    @Suppress("DEPRECATION")
    val gestureBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        systemGestureInsets.bottom
    } else {
        0
    }

    return SystemBarInsets(
        top = maxOf(barTop, cutoutTop),
        bottom = maxOf(barBottom, cutoutBottom, gestureBottom),
    )
}
