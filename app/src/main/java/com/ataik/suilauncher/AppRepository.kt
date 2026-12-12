package com.ataik.suilauncher

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.util.Log
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Owns the installed-app index and the current user's launchable activities.
 *
 * Loading happens on a private worker thread; [onChanged] is always delivered
 * on the main thread, and only while the repository is started.
 */
class AppRepository(
    private val context: Context,
    private val onChanged: (List<AppEntry>) -> Unit,
) {
    private companion object {
        /** Coalesces the burst of package callbacks from a single install/update. */
        const val RELOAD_DEBOUNCE_MS = 120L
    }

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val user: UserHandle = Process.myUserHandle()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val indexExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "app-index").apply { isDaemon = true }
    }

    @Volatile
    private var apps: List<AppEntry> = emptyList()

    @Volatile
    private var started = false

    private val reload = Runnable { load() }

    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) = scheduleReload()
        override fun onPackageRemoved(packageName: String, user: UserHandle) = scheduleReload()
        override fun onPackageChanged(packageName: String, user: UserHandle) = scheduleReload()
        override fun onPackagesAvailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean,
        ) = scheduleReload()

        override fun onPackagesUnavailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean,
        ) = scheduleReload()
    }

    fun start() {
        if (started) return
        started = true
        launcherApps.registerCallback(packageCallback, mainHandler)
        scheduleReload()
    }

    fun stop() {
        if (!started) return
        started = false
        launcherApps.unregisterCallback(packageCallback)
        mainHandler.removeCallbacks(reload)
    }

    fun launch(entry: AppEntry, sourceBounds: Rect?): Boolean {
        return try {
            launcherApps.startMainActivity(entry.component, user, sourceBounds, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun scheduleReload() {
        mainHandler.removeCallbacks(reload)
        mainHandler.postDelayed(reload, RELOAD_DEBOUNCE_MS)
    }

    private fun load() {
        if (!started) return
        indexExecutor.execute {
            val loaded = query()
            mainHandler.post {
                if (!started) return@post
                apps = loaded
                onChanged(loaded)
            }
        }
    }

    private fun query(): List<AppEntry> {
        val locale = Locale.getDefault()
        val collator = Collator.getInstance(locale)
        val entries = LinkedHashMap<String, AppEntry>()

        val activities = try {
            launcherApps.getActivityList(null, user)
        } catch (e: Exception) {
            Log.e("AppRepository", "Failed to query launcher activities", e)
            emptyList()
        }

        activities.forEach {
            Log.d(
                "AppRepository",
                "${it.applicationInfo.packageName} | ${it.name} | ${it.label}"
            )
        }

        for (activity in activities) {
            val component = activity.componentName ?: continue
            val label = resolveLabel(activity)
            entries[component.storageKey()] = AppEntry(
                component = component,
                label = label,
                section = sectionFor(label, locale),
            )
        }

        return entries.values.sortedWith { a, b ->
            val byLabel = collator.compare(a.label, b.label)
            if (byLabel != 0) byLabel else a.component.compareTo(b.component)
        }
    }

    private fun resolveLabel(activity: LauncherActivityInfo): String {
        val activityLabel = activity.label?.toString()?.trim()
        if (!activityLabel.isNullOrEmpty()) return activityLabel

        return try {
            val appInfo = activity.applicationInfo
            context.packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            activity.componentName?.packageName.orEmpty()
        }
    }

    /** Uppercases the first code point for A-Z sections; everything else is `#`. */
    private fun sectionFor(label: String, locale: Locale): String {
        if (label.isEmpty()) return "#"
        val first = label.codePointAt(0)
        return if (Character.isLetter(first)) {
            String(Character.toChars(first)).uppercase(locale)
        } else {
            "#"
        }
    }
}
