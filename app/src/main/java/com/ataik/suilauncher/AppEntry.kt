package com.ataik.suilauncher

import android.content.ComponentName

/**
 * A launchable activity discovered by [AppRepository].
 *
 * [key] is the stable, serializable identity used by preferences and folders.
 * Keeping it on the entry avoids repeatedly building the same string while
 * rebuilding lists or filtering folders.
 *
 * [display] is the label already fitted to the drawer's row width. Only the
 * drawer list rebuilds it; draw code must not trigger text measurement.
 */
class AppEntry(
    val component: ComponentName,
    val label: String,
    /** Uppercase first letter used for alphabetical sections, or `#`. */
    val section: String,
) {
    val key: String = component.flattenToString()

    var display: String = label
        internal set
}

/** The representation of a component used in preference storage. */
internal fun ComponentName.storageKey(): String = flattenToString()
