package com.ataik.suilauncher

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.util.Log
import android.view.Gravity
import android.widget.FrameLayout
import android.window.OnBackInvokedDispatcher

/**
 * Activity shell for the launcher.
 *
 * It owns process-level lifecycle and platform integration (window chrome,
 * package installation state, the IME) and delegates everything visual to
 * [LauncherView]. Search/rename input is isolated in
 * [SearchInputController]; app actions are exposed through [LauncherEnvironment].
 */
class MainActivity : Activity(), LauncherEnvironment {

    private companion object {
        const val TAG = "SUI Launcher"
        const val SEARCH_FIELD_HEIGHT_DP = 48
        const val SCREEN_EDGE_DP = 24
    }

    private lateinit var windowChrome: WindowChrome
    private lateinit var repository: AppRepository
    private lateinit var launcherView: LauncherView
    private lateinit var searchInput: SearchInputController
    private lateinit var root: FrameLayout
    private lateinit var ads: Ads

    private var leftToAnotherApp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // I add this message as the startup line to all the software I make :)
        Log.i(TAG, "For the machines we had and the dreams we never let go of.")
        // And one for someone too:
        Log.i(TAG, "Mourir n'est parfois pas l'affaire du corps, mais de n'habiter l'esprit de personne; pourtant, par moi, tu es immortel. :)") // Mon amour, à A.
        windowChrome = WindowChrome(this)
        windowChrome.configure()

        root = FrameLayout(this)
        launcherView = LauncherView(this, this)
        root.addView(
            launcherView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        repository = AppRepository(this) { apps -> launcherView.onAppsChanged(apps) }

        searchInput = SearchInputController(
            activity = this,
            onQueryChanged = launcherView::setQuery,
            onRenameChanged = launcherView::setRenameQuery,
            onRenameCommitted = launcherView::commitRename,
            onClosed = windowChrome::applyImmersiveMode,
        )
        root.addView(
            searchInput.view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(SEARCH_FIELD_HEIGHT_DP),
                Gravity.TOP,
            ).apply {
                leftMargin = dp(SCREEN_EDGE_DP)
                rightMargin = dp(SCREEN_EDGE_DP)
            },
        )

        setContentView(root)
        ads = Ads(this, root, launcherView)
        windowChrome.applyBarAppearance()
        windowChrome.applyImmersiveMode()

        wireSearchCallbacks()
        wireInsets()
        wireBackNavigation()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        leftToAnotherApp = true
    }

    override fun onStop() {
        repository.stop()
        val powerManager = getSystemService(PowerManager::class.java)
        if (powerManager.isInteractive) {
            leftToAnotherApp = true
        }
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        repository.start()
        if (leftToAnotherApp) {
            leftToAnotherApp = false
            launcherView.playEntrance()
        }
    }

    override fun onResume() {
        super.onResume()
        ads.resume()
    }

    override fun onPause() {
        ads.pause()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (leftToAnotherApp) {
            leftToAnotherApp = false
            launcherView.playEntrance()
        } else {
            launcherView.goHome()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            launcherView.onTrimMemory()
        }
    }

    override fun onDestroy() {
        ads.destroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        // `goBack()` returns false on Home. A launcher must stay resident there,
        // so the result is intentionally ignored instead of delegating to super.
        launcherView.goBack()
    }

    // ---- LauncherEnvironment ------------------------------------------------

    override fun launch(entry: AppEntry): Boolean = repository.launch(entry, sourceBounds = null)

    override fun showAppInfo(entry: AppEntry): Boolean {
        return try {
            getSystemService(LauncherApps::class.java).startAppDetailsActivity(
                entry.component,
                Process.myUserHandle(),
                null,
                null,
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun uninstall(entry: AppEntry) {
        try {
            startActivity(
                Intent(
                    Intent.ACTION_DELETE,
                    Uri.parse("package:${entry.component.packageName}"),
                ),
            )
        } catch (_: Exception) {
            // The package may already be gone, or the store may be unavailable.
        }
    }

    override fun applyWallpaperBackground(enabled: Boolean) {
        windowChrome.applyWallpaperBackground(enabled)
    }

    // ---- Wiring -------------------------------------------------------------

    private fun wireSearchCallbacks() {
        launcherView.onSearchOpened = { searchInput.openSearch() }
        launcherView.onSearchClosed = { searchInput.close() }
        launcherView.onRenameOpened = { name -> searchInput.openRename(name) }
        launcherView.onRenameClosed = { searchInput.close() }
    }

    private fun wireInsets() {
        root.setOnApplyWindowInsetsListener { _, insets ->
            val topInset = insets.systemBarInsets().top
            val params = searchInput.view.layoutParams as FrameLayout.LayoutParams
            val topMargin = topInset + dp(SCREEN_EDGE_DP)
            if (params.topMargin != topMargin) {
                params.topMargin = topMargin
                searchInput.view.layoutParams = params
            }
            insets
        }
        root.requestApplyInsets()
    }

    private fun wireBackNavigation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            ) {
                launcherView.goBack()
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
