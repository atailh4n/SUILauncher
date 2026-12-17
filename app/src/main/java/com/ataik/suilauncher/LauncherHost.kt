package com.ataik.suilauncher

/** The screens the single-canvas launcher can show. */
enum class Mode { HOME, DRAWER, GRID, SETTINGS, SEARCH, FOLDER }

/**
 * Operations the platform shell must perform for the launcher: starting apps
 * and opening system screens. [LauncherView] depends on this interface instead
 * of casting its `Context` to [MainActivity], which keeps the view testable and
 * independent of the hosting activity.
 */
interface LauncherEnvironment {
    fun launch(entry: AppEntry): Boolean
    fun showAppInfo(entry: AppEntry): Boolean
    fun uninstall(entry: AppEntry)
    fun applyWallpaperBackground(enabled: Boolean)
    fun openNotificationCenter()
}

/**
 * Everything a pane may ask of its coordinator. Panes never touch
 * [LauncherView] or [MainActivity] directly, which keeps their local state and
 * drawing self-contained.
 */
interface LauncherHost {
    fun invalidate()
    fun launchApp(entry: AppEntry)
    fun openDrawer()
    fun openSettings()
    fun dragDrawer(progress: Float)
    fun dragSettings(progress: Float)
    fun openSearch(returnMode: Mode)
    fun openGrid()
    fun openFolder(name: String)
    fun beginRename(name: String)
    fun openEntrySheet(entry: AppEntry)
    fun openFolderSheet(name: String)
    fun closeToDrawer()
    fun closeToHome()
    fun setWallpaperMode(enabled: Boolean)
    fun setAccentMode(mode: Int)
    fun setThemeMode(mode: Int)
    fun setRenderMode(mode: Int)
    fun setAnimationMode(mode: Int)
    fun openNotificationCenter()
    fun settleDrawer(velocityX: Float = 0f)
    fun settleSettings(velocityX: Float = 0f)
}
