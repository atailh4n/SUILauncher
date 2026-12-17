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
import android.view.View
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
        val renderMode = Prefs.renderMode(this)
        when (renderMode) {
            1 -> launcherView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            2 -> launcherView.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            else -> launcherView.setLayerType(View.LAYER_TYPE_NONE, null)
        }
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

    override fun applyOverrideConfiguration(overrideConfiguration: android.content.res.Configuration?) {
        if (overrideConfiguration != null) {
            val themeMode = Prefs.themeMode(this)
            val nightMode = when (themeMode) {
                1 -> android.content.res.Configuration.UI_MODE_NIGHT_YES
                2 -> android.content.res.Configuration.UI_MODE_NIGHT_NO
                else -> android.content.res.Configuration.UI_MODE_NIGHT_UNDEFINED
            }
            if (nightMode != android.content.res.Configuration.UI_MODE_NIGHT_UNDEFINED) {
                overrideConfiguration.uiMode =
                    (overrideConfiguration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
            }
        }
        super.applyOverrideConfiguration(overrideConfiguration)
    }

    override fun applyWallpaperBackground(enabled: Boolean) {
        windowChrome.applyWallpaperBackground(enabled)
    }

    override fun openNotificationCenter() {
        // Preferred: the public quick-settings intent understood by most ROMs.
        try {
            startActivity(Intent("android.intent.action.QUICK_SETTINGS"))
            return
        } catch (_: Exception) {
            // Fall through to the hidden status-bar API.
        }
        // Fallback: expand the shade through the status bar service. This is a
        // hidden API, so it is blocked on some platforms; the gesture is then a
        // no-op instead of a crash.
        try {
            val statusBar = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager")
                .getMethod("expandNotificationsPanel")
                .invoke(statusBar)
        } catch (_: Exception) {
            // Not permitted on this device.
        }
    }

    fun setThemeMode(mode: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val uiModeManager = getSystemService(android.app.UiModeManager::class.java)
            if (uiModeManager != null) {
                try {
                    uiModeManager.setApplicationNightMode(
                        when (mode) {
                            1 -> android.app.UiModeManager.MODE_NIGHT_YES
                            2 -> android.app.UiModeManager.MODE_NIGHT_NO
                            else -> android.app.UiModeManager.MODE_NIGHT_AUTO
                        },
                    )
                } catch (_: Exception) {
                }
            }
        }
        recreate()
    }

    fun setRenderMode(mode: Int) {
        when (mode) {
            1 -> launcherView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            2 -> launcherView.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            else -> launcherView.setLayerType(View.LAYER_TYPE_NONE, null)
        }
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
