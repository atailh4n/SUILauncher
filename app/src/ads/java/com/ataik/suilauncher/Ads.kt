package com.ataik.suilauncher

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds

/**
 * AdMob banner for the `ads` flavor.
 *
 * Checks strictly on [resume] (covering both cold start and returning to the launcher).
 * Shows a banner at most once every 6 hours, recorded only upon [AdListener.onAdImpression],
 * and automatically dismisses itself after 5 seconds.
 */
class Ads(
    private val activity: MainActivity,
    private val rootView: FrameLayout,
    private val launcherView: View,
) {
    private companion object {
        const val BANNER_HEIGHT_DP = 50
        const val PREFS_NAME = "sui_ads_prefs"
        const val KEY_LAST_IMPRESSION_MS = "last_impression_ms"

        const val COOLDOWN_MS = 6L * 60 * 60 * 1000
        const val POST_IMPRESSION_HOLD_MS = 5_000L

        var isSdkInitialized = false
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var banner: AdView? = null
    private var isAdVisible = false
    private var lastBottomInset = 0

    private val dismissRunnable = Runnable {
        dismissBanner()
    }

    fun resume() {
        banner?.resume()
        checkAndShowIfDue()
    }

    fun pause() {
        banner?.pause()
    }

    fun destroy() {
        dismissBanner()
    }

    private fun checkAndShowIfDue() {
        if (banner != null) return
        if (!isCooldownElapsed()) return

        val bannerHeight = (BANNER_HEIGHT_DP * activity.resources.displayMetrics.density).toInt()

        val adView = AdView(activity).apply {
            @Suppress("UsePropertyAccessSyntax")
            setAdSize(AdSize.BANNER)
            adUnitId = BuildConfig.ADMOB_BANNER_UNIT_ID
            setBackgroundColor(Color.TRANSPARENT)
            visibility = View.GONE
        }

        adView.adListener = object : AdListener() {
            override fun onAdLoaded() {
                if (banner !== adView) return
                isAdVisible = true
                adView.visibility = View.VISIBLE
                updateLauncherBottomMargin(bannerHeight + lastBottomInset)
            }

            override fun onAdImpression() {
                if (banner !== adView) return
                recordImpressionNow()

                mainHandler.removeCallbacks(dismissRunnable)
                mainHandler.postDelayed(dismissRunnable, POST_IMPRESSION_HOLD_MS)
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                if (banner !== adView) return
                // Failed (e.g. offline): clean up and skip until next resume()
                dismissBanner()
            }
        }

        rootView.addView(
            adView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                bannerHeight,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ),
        )

        adView.setOnApplyWindowInsetsListener { view, insets ->
            val bottom = insets.systemBarInsets().bottom
            lastBottomInset = bottom

            val adParams = view.layoutParams as FrameLayout.LayoutParams
            if (adParams.bottomMargin != bottom) {
                adParams.bottomMargin = bottom
                view.layoutParams = adParams
            }

            if (isAdVisible) {
                updateLauncherBottomMargin(bannerHeight + bottom)
            }

            insets
        }

        banner = adView
        rootView.requestApplyInsets()

        if (isSdkInitialized) {
            adView.loadAd(AdRequest.Builder().build())
        } else {
            MobileAds.initialize(activity.applicationContext) {
                isSdkInitialized = true
                if (banner === adView) {
                    adView.loadAd(AdRequest.Builder().build())
                }
            }
        }
    }

    private fun dismissBanner() {
        mainHandler.removeCallbacks(dismissRunnable)
        isAdVisible = false

        banner?.let { adView ->
            rootView.removeView(adView)
            adView.destroy()
        }
        banner = null

        updateLauncherBottomMargin(0)
    }

    private fun updateLauncherBottomMargin(marginPx: Int) {
        val params = launcherView.layoutParams as? FrameLayout.LayoutParams ?: return
        if (params.bottomMargin != marginPx) {
            params.bottomMargin = marginPx
            launcherView.layoutParams = params
        }
    }

    private fun isCooldownElapsed(): Boolean {
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastImpression = prefs.getLong(KEY_LAST_IMPRESSION_MS, 0L)
        if (lastImpression == 0L) return true
        return System.currentTimeMillis() - lastImpression >= COOLDOWN_MS
    }

    private fun recordImpressionNow() {
        activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_IMPRESSION_MS, System.currentTimeMillis())
            .apply()
    }
}
