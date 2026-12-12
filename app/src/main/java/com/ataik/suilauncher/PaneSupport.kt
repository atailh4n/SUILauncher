package com.ataik.suilauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewConfiguration

/**
 * Shared per-window services for the panes: app list, icon cache, haptics and
 * the single long-press state. Panes own their scroll/drag state, but press
 * state is global because only one item can be pressed at a time.
 */
class PaneSupport(
    val view: View,
    val theme: UiTheme,
    val metrics: LauncherMetrics,
    val host: LauncherHost,
    val strings: Strings,
) {
    private companion object {
        const val LONG_PRESS_DELAY_MS = 420L
        const val LIST_ICON_DP = 46f
    }

    private val handler = Handler(Looper.getMainLooper())
    private val touchSlopValue: Int = ViewConfiguration.get(view.context).scaledTouchSlop

    val context: Context = view.context
    val iconLoader = IconLoader(context) { host.invalidate() }
    val slotIconSize: Int = theme.dp(LIST_ICON_DP).toInt()

    var apps: List<AppEntry> = emptyList()

    var longPressFired = false
        private set

    var pressedEntry: AppEntry? = null
        private set

    var pressedFolder: String? = null
        private set

    val touchSlop: Int get() = touchSlopValue

    private val longPress = Runnable {
        if (longPressFired) return@Runnable
        val entry = pressedEntry
        val folder = pressedFolder
        when {
            entry != null -> {
                longPressFired = true
                host.openEntrySheet(entry)
            }
            folder != null -> {
                longPressFired = true
                host.openFolderSheet(folder)
            }
        }
    }

    /** Starts a press on an app row and arms the shared long-press timer. */
    fun pressApp(entry: AppEntry, armLongPress: Boolean = true) {
        clearPresses()
        pressedEntry = entry
        longPressFired = false
        requestIcon(entry)
        if (armLongPress) armLongPress() else cancelLongPress()
    }

    /** Starts a press on a folder row and arms the shared long-press timer. */
    fun pressFolder(folder: String) {
        clearPresses()
        pressedFolder = folder
        longPressFired = false
        armLongPress()
    }

    fun resetLongPress() {
        longPressFired = false
    }

    fun cancelLongPress() {
        handler.removeCallbacks(longPress)
    }

    fun clearPresses() {
        pressedEntry = null
        pressedFolder = null
    }

    fun cachedIcon(entry: AppEntry): Bitmap? = iconLoader.cached(entry.component)

    fun requestIcon(entry: AppEntry) {
        iconLoader.request(entry.component, slotIconSize)
    }

    fun hapticTap() {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /** Stops all pending press work; call when the view detaches. */
    fun release() {
        handler.removeCallbacksAndMessages(null)
    }

    private fun armLongPress() {
        handler.removeCallbacks(longPress)
        handler.postDelayed(longPress, LONG_PRESS_DELAY_MS)
    }

    /** Reusable destination rectangle for bitmap draws. */
    val iconDest = RectF()
}
