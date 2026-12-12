package com.ataik.suilauncher

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import java.util.concurrent.Executors

/**
 * Loads app icons on demand, never ahead of time.
 *
 * The cache is tiny (five pressed-row bitmaps) because icons are only shown
 * while a row is held. The slot remains an accent square until an icon exists.
 * Cache reads/writes and [onLoaded] happen on the main thread.
 */
class IconLoader(
    private val context: Context,
    private val onLoaded: (ComponentName) -> Unit,
) {
    private companion object {
        const val CACHE_SIZE = 5
    }

    private val cache = LruCache<ComponentName, Bitmap>(CACHE_SIZE)
    private val inflight = HashSet<ComponentName>()
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "icon-loader").apply { isDaemon = true }
    }

    @Volatile
    private var released = false

    fun cached(component: ComponentName): Bitmap? = cache.get(component)

    fun request(component: ComponentName, sizePx: Int) {
        if (released) return
        if (cache.get(component) != null) return

        synchronized(inflight) {
            if (!inflight.add(component)) return
        }

        worker.execute {
            val bitmap = if (released) null else raster(component, sizePx)
            mainHandler.post {
                synchronized(inflight) { inflight.remove(component) }
                if (bitmap != null && !released) {
                    cache.put(component, bitmap)
                    onLoaded(component)
                }
            }
        }
    }

    /** Drops cached bitmaps but keeps the loader usable. */
    fun clear() {
        cache.evictAll()
    }

    /** Permanently stops the loader; call from the view's detach. */
    fun release() {
        released = true
        mainHandler.removeCallbacksAndMessages(null)
        synchronized(inflight) { inflight.clear() }
        worker.shutdownNow()
        clear()
    }

    private fun raster(component: ComponentName, sizePx: Int): Bitmap? {
        val drawable = activityDrawable(component) ?: return null
        return try {
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bitmap
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun activityDrawable(component: ComponentName): Drawable? {
        try {
            val info = launcherApps
                .getActivityList(component.packageName, Process.myUserHandle())
                .firstOrNull { it.componentName == component }
            if (info != null) {
                return info.getBadgedIcon(context.resources.displayMetrics.densityDpi)
            }
        } catch (_: Exception) {
            // Fall through to the package manager path below.
        }

        return try {
            context.packageManager.getActivityIcon(component)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
