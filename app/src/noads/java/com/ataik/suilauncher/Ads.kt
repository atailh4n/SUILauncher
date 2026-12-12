package com.ataik.suilauncher

import android.view.View
import android.widget.FrameLayout

/**
 * No-op twin of the `ads` flavor's AdMob banner, so the core launcher (and
 * `MainActivity`) never references the ads SDK.
 *
 * Mirrors the `ads` flavor's [Ads] API: constructed with the activity, root
 * view and launcher view, then driven by the activity lifecycle.
 */
@Suppress("UNUSED_PARAMETER")
class Ads(
    activity: MainActivity,
    root: FrameLayout,
    launcher: View,
) {
    fun resume() = Unit

    fun pause() = Unit

    fun destroy() = Unit
}
