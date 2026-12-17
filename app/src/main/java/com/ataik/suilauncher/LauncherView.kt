package com.ataik.suilauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

/**
 * The single custom view. It owns the [Mode] state machine, window insets, the
 * one-second clock tick and the flip/slide animators, and routes drawing and
 * touch to the active pane. Every pane draws onto the same canvas.
 */
@SuppressLint("ViewConstructor")
class LauncherView(
    context: Context,
    private val environment: LauncherEnvironment,
) : View(context), LauncherHost {

    private companion object {
        const val FLIP_DURATION_MS = 520L
        const val RE_SEAT_DURATION_MS = 640L
        const val GRID_FADE_DURATION_MS = 220L
        const val ENTRANCE_DURATION_MS = 320L
        const val SETTLE_VELOCITY = 600f
        const val SETTLE_THRESHOLD = 0.35f
    }

    private val theme = UiTheme(context)
    private val metrics = LauncherMetrics(theme)
    private val strings = Strings(context.resources, theme.locale)
    private val support = PaneSupport(this, theme, metrics, this, strings)

    private var mode = Mode.HOME
    private var animationMode = Prefs.animationMode(context)

    // Flip progress values (0..1) for the two horizontal transitions.
    private var slide = 0f
    private var settingsSlide = 0f
    private var gridAlpha = 1f
    private var settling = false

    private var slideAnimator: ValueAnimator? = null
    private var overlayAnimator: ValueAnimator? = null

    private val handler = Handler(Looper.getMainLooper())
    private val locale = theme.locale
    private val clockFormat = SimpleDateFormat("HH:mm:ss", locale)
    private val dateFormat = SimpleDateFormat("EEE dd MMM yyyy", locale)

    private val home = HomePane(support)
    private val drawer = DrawerPane(support)
    private val folder = FolderPane(support)
    private val search = SearchPane(support)
    private val grid = GridPane(support)
    private val settings = SettingsPane(support, context.getDrawable(R.mipmap.ic_launcher))
    private val sheet = ActionSheet(
        support,
        sheetIconSize = theme.dp(60f).toInt(),
        onAppInfo = environment::showAppInfo,
        onUninstall = environment::uninstall,
        onDataChanged = {
            drawer.rebuild()
            refreshPinned()
        },
    )

    init {
        folder.onRenameDone = { commitRename() }
    }
    private var entering = false

    fun playEntrance() {
        if (folder.renaming) cancelRename()
        if (sheet.hasSheet()) sheet.close()
        when (mode) {
            Mode.DRAWER -> animateSlide(0f, Mode.HOME)
            Mode.SETTINGS -> animateSettings(0f, Mode.HOME)
            Mode.GRID -> {
                mode = Mode.DRAWER
                gridAlpha = 1f
                animateSlide(0f, Mode.HOME)
            }
            Mode.FOLDER -> {
                mode = Mode.DRAWER
                animateSlide(0f, Mode.HOME)
            }
            Mode.SEARCH -> {
                closeSearch()
                playEntrance()
            }
            Mode.HOME -> {
                slideAnimator?.cancel()
                settling = true
                entering = true
                slide = 0.5f
                applySlide()
                val animator = ValueAnimator.ofFloat(0.5f, 1f).apply {
                    duration = ENTRANCE_DURATION_MS
                    interpolator = DecelerateInterpolator(1.5f)
                    addUpdateListener {
                        slide = it.animatedValue as Float
                        applySlide()
                        invalidate()
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            slide = 0f
                            entering = false
                            settling = false
                            slideAnimator = null
                            applySlide()
                            invalidate()
                        }
                    })
                }
                slideAnimator = animator
                animator.start()
            }
        }
    }

    var onSearchOpened: (() -> Unit)? = null
    var onSearchClosed: (() -> Unit)? = null
    var onRenameOpened: ((String) -> Unit)? = null
    var onRenameClosed: (() -> Unit)? = null

    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            home.clockText = clockFormat.format(now)
            home.dateText = dateFormat.format(now).uppercase(locale)
            if (mode == Mode.HOME) invalidate()
            val delay = 1000L - (System.currentTimeMillis() % 1000L)
            handler.postDelayed(this, delay)
        }
    }

    init {
        isClickable = true
        isFocusable = true
        val now = Date()
        home.clockText = clockFormat.format(now)
        home.dateText = dateFormat.format(now).uppercase(locale)
        setOnApplyWindowInsetsListener { _, insets ->
            val safeInsets = insets.systemBarInsets()
            if (safeInsets.top != metrics.topInset || safeInsets.bottom != metrics.bottomInset) {
                metrics.topInset = safeInsets.top
                metrics.bottomInset = safeInsets.bottom
                updateMetrics()
                invalidate()
            }
            insets
        }
    }

    fun onTrimMemory() {
        support.iconLoader.clear()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
        handler.post(tick)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(tick)
        support.release()
        slideAnimator?.cancel()
        overlayAnimator?.cancel()
        sheet.cancelAnimation()
        drawer.release()
        support.iconLoader.release()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateMetrics()
    }

    private fun updateMetrics() {
        if (width == 0 || height == 0) return
        metrics.update(
            width = width,
            height = height,
            topInset = metrics.topInset,
            bottomInset = metrics.bottomInset,
            gridColumns = theme.gridColumns,
            homeAppsText = strings.homeApps,
        )
        drawer.rebuild()
        refreshPinned()
        sheet.onMetricsChanged()
    }

    fun onAppsChanged(list: List<AppEntry>) {
        support.apps = list
        drawer.rebuild()
        refreshPinned()
        if (mode == Mode.SEARCH) search.setQuery(search.query, list)
        invalidate()
    }

    private fun refreshPinned() {
        val keys = Prefs.pins(context)
        val pinned = keys.mapNotNull { key ->
            support.apps.firstOrNull { it.key == key }
        }.take(Prefs.MAX_PINNED_APPS)
        home.setPinned(pinned)
    }

    fun setQuery(query: String) {
        if (mode != Mode.SEARCH) return
        search.setQuery(query, support.apps)
    }

    fun setRenameQuery(text: String) {
        folder.setRenameQuery(text)
    }

    fun commitRename() {
        folder.commitRename({ _, _ -> drawer.rebuild() }) { onRenameClosed?.invoke() }
    }

    private fun cancelRename() {
        folder.cancelRename { onRenameClosed?.invoke() }
    }

    fun goBack(): Boolean {
        if (settling) return true
        if (sheet.hasSheet()) {
            sheet.close()
            return true
        }
        return when (mode) {
            Mode.GRID -> {
                closeGrid()
                true
            }
            Mode.SETTINGS -> {
                closeToHome()
                true
            }
            Mode.SEARCH -> {
                closeSearch()
                true
            }
            Mode.FOLDER -> {
                if (folder.renaming) cancelRename() else closeToDrawer()
                true
            }
            Mode.DRAWER -> {
                if (slide < 0.999f) animateSlide(0f, Mode.HOME) else closeToHome()
                true
            }
            Mode.HOME -> false
        }
    }

    fun goHome() {
        if (folder.renaming) cancelRename()
        if (sheet.hasSheet()) {
            sheet.close()
            return
        }
        when (mode) {
            Mode.HOME -> Unit
            Mode.DRAWER -> animateSlide(0f, Mode.HOME)
            Mode.SETTINGS -> animateSettings(0f, Mode.HOME)
            Mode.SEARCH -> {
                closeSearch()
                goHome()
            }
            Mode.GRID -> {
                mode = Mode.DRAWER
                gridAlpha = 1f
                animateSlide(0f, Mode.HOME)
            }
            Mode.FOLDER -> {
                mode = Mode.DRAWER
                animateSlide(0f, Mode.HOME)
            }
        }
    }

    // ---- LauncherHost -------------------------------------------------------

    override fun invalidate() {
        super.invalidate()
    }

    override fun launchApp(entry: AppEntry) {
        environment.launch(entry)
    }

    override fun openDrawer() {
        slideAnimator?.cancel()
        if (mode != Mode.HOME && mode != Mode.DRAWER) return
        animateSlide(1f, Mode.DRAWER)
    }

    override fun dragDrawer(progress: Float) {
        if (settling) return
        if (mode != Mode.HOME && mode != Mode.DRAWER) return
        slide = progress
        applySlide()
    }

    override fun settleDrawer(velocityX: Float) {
        if (settling) return
        val targetDrawer = when {
            velocityX < -SETTLE_VELOCITY -> true
            velocityX > SETTLE_VELOCITY -> false
            else -> slide >= SETTLE_THRESHOLD
        }
        if (targetDrawer) animateSlide(1f, Mode.DRAWER)
        else animateSlide(0f, Mode.HOME)
    }

    override fun dragSettings(progress: Float) {
        if (settling) return
        if (mode != Mode.HOME && mode != Mode.SETTINGS) return
        settingsSlide = progress
        applySettingsSlide()
    }

    override fun openSettings() {
        slideAnimator?.cancel()
        if (mode != Mode.HOME && mode != Mode.SETTINGS) return
        animateSettings(1f, Mode.SETTINGS)
    }

    override fun settleSettings(velocityX: Float) {
        if (settling) return
        val targetSettings = when {
            velocityX > SETTLE_VELOCITY -> true
            velocityX < -SETTLE_VELOCITY -> false
            else -> settingsSlide >= SETTLE_THRESHOLD
        }
        if (targetSettings) animateSettings(1f, Mode.SETTINGS)
        else animateSettings(0f, Mode.HOME)
    }

    override fun openSearch(returnMode: Mode) {
        if (settling) return
        search.open(returnMode)
        mode = Mode.SEARCH
        onSearchOpened?.invoke()
        invalidate()
    }

    override fun openGrid() {
        if (mode != Mode.DRAWER || settling) return
        mode = Mode.GRID
        gridAlpha = 0f
        grid.reset()
        grid.updateAlpha(0f)
        animateOverlay(1f) { }
    }

    override fun openFolder(name: String) {
        if (mode != Mode.DRAWER || settling) return
        folder.open(name, folderEntries(name))
        mode = Mode.FOLDER
        invalidate()
    }

    override fun beginRename(name: String) {
        folder.beginRename(name, folderEntries(name))
        mode = Mode.FOLDER
        onRenameOpened?.invoke(name)
        invalidate()
    }

    /** Installed apps whose component keys are stored in [folderName]. */
    private fun folderEntries(folderName: String): List<AppEntry> {
        val members = Prefs.folders(context)[folderName].orEmpty()
        return support.apps.filter { it.key in members }
    }

    override fun openEntrySheet(entry: AppEntry) {
        if (settling) return
        sheet.openEntry(entry)
    }

    override fun openFolderSheet(name: String) {
        if (settling) return
        sheet.openFolder(name)
    }

    override fun closeToDrawer() {
        // Settle slowly from a half-finished swipe instead of snapping.
        if (mode == Mode.DRAWER && slide < 0.999f && !settling) {
            animateSlide(1f, Mode.DRAWER)
            return
        }
        mode = Mode.DRAWER
        slide = 1f
        drawer.syncSlide(1f)
        home.syncSlide(1f)
        invalidate()
    }

    override fun closeToHome() {
        when (mode) {
            Mode.DRAWER -> animateSlide(0f, Mode.HOME)
            Mode.SETTINGS -> animateSettings(0f, Mode.HOME)
            Mode.FOLDER -> animateSlide(0f, Mode.HOME)
            Mode.HOME -> {
                // Re-seat an in-progress home swipe instead of snapping it.
                if (settingsSlide > 0.001f) animateSettings(0f, Mode.HOME)
                else if (slide > 0.001f) animateSlide(0f, Mode.HOME)
            }
            else -> {
                mode = Mode.HOME
                slide = 0f
                settingsSlide = 0f
                applySlide()
                applySettingsSlide()
                invalidate()
            }
        }
    }

    override fun setWallpaperMode(enabled: Boolean) {
        theme.setWallpaper(enabled)
        environment.applyWallpaperBackground(enabled)
        invalidate()
    }

    override fun setAccentMode(mode: Int) {
        theme.setAccent(mode)
        invalidate()
    }

    override fun setThemeMode(mode: Int) {
        (context as? MainActivity)?.setThemeMode(mode)
        invalidate()
    }

    override fun setRenderMode(mode: Int) {
        (context as? MainActivity)?.setRenderMode(mode)
        invalidate()
    }

    override fun setAnimationMode(mode: Int) {
        animationMode = mode
        invalidate()
    }

    override fun openNotificationCenter() {
        environment.openNotificationCenter()
    }

    // ---- Animators ----------------------------------------------------------

    private fun animateSlide(target: Float, endMode: Mode) {
        animateHorizontal(
            from = slide,
            target = target,
            endMode = endMode,
            onFrame = { value ->
                slide = value
                applySlide()
            },
        )
    }

    private fun animateSettings(target: Float, endMode: Mode) {
        animateHorizontal(
            from = settingsSlide,
            target = target,
            endMode = endMode,
            onFrame = { value ->
                settingsSlide = value
                applySettingsSlide()
            },
        )
    }

    /**
     * Drives either horizontal transition. The drawer and settings use the
     * same timing; keeping one animator means only one swipe can settle.
     */
    private fun animateHorizontal(
        from: Float,
        target: Float,
        endMode: Mode,
        onFrame: (Float) -> Unit,
    ) {
        settling = true
        slideAnimator?.cancel()
        val reSeat = target == 0f

        val animator = ValueAnimator.ofFloat(from, target).apply {
            duration = if (reSeat) RE_SEAT_DURATION_MS else FLIP_DURATION_MS
            interpolator = if (reSeat) {
                DecelerateInterpolator(1.1f)
            } else {
                DecelerateInterpolator(1.5f)
            }
            addUpdateListener {
                onFrame(it.animatedValue as Float)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onFrame(target)
                    mode = endMode
                    settling = false
                    slideAnimator = null
                    invalidate()
                }
            })
        }
        slideAnimator = animator
        animator.start()
    }

    private fun applySlide() {
        home.syncSlide(slide)
        drawer.syncSlide(slide)
    }

    private fun applySettingsSlide() {
        home.syncSettingsSlide(settingsSlide)
        settings.syncSlide(settingsSlide)
    }

    private fun animateOverlay(target: Float, end: () -> Unit) {
        settling = true
        overlayAnimator?.cancel()
        val from = gridAlpha
        val animator = ValueAnimator.ofFloat(from, target).apply {
            duration = GRID_FADE_DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                gridAlpha = it.animatedValue as Float
                grid.updateAlpha(gridAlpha)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    gridAlpha = target
                    grid.updateAlpha(target)
                    settling = false
                    overlayAnimator = null
                    end()
                    invalidate()
                }
            })
        }
        overlayAnimator = animator
        animator.start()
    }

    private fun closeGrid() {
        if (mode != Mode.GRID || settling) return
        animateOverlay(0f) {
            mode = Mode.DRAWER
            gridAlpha = 1f
            grid.updateAlpha(1f)
        }
    }

    private fun closeSearch() {
        if (mode != Mode.SEARCH) return
        mode = search.returnMode
        search.clear()
        search.open(Mode.HOME)
        onSearchClosed?.invoke()
        invalidate()
    }

    // ---- Drawing ------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        when (mode) {
            Mode.HOME -> {
                if (entering) drawTransition(canvas, Mode.HOME, Mode.HOME, slide)
                else if (settingsSlide > 0f) drawTransition(canvas, Mode.HOME, Mode.SETTINGS, settingsSlide)
                else drawTransition(canvas, Mode.HOME, Mode.DRAWER, slide)
            }
            Mode.DRAWER -> drawTransition(canvas, Mode.HOME, Mode.DRAWER, slide)
            Mode.SETTINGS -> drawTransition(canvas, Mode.HOME, Mode.SETTINGS, settingsSlide)
            Mode.GRID -> grid.draw(canvas, drawer.sections)
            Mode.SEARCH -> drawPane(canvas, Mode.SEARCH)
            Mode.FOLDER -> drawFolderPane(canvas)
        }
        if (sheet.hasSheet()) sheet.draw(canvas)
    }

    /**
     * While the folder is swiped back it slides over the drawer, so the
     * finger's movement is visible instead of leaking into the drawer's slide.
     */
    private fun drawFolderPane(canvas: Canvas) {
        val offset = (1f - folder.backSlide) * width
        if (offset > 0.01f) {
            drawer.draw(canvas)
        }
        canvas.save()
        canvas.translate(offset, 0f)
        folder.draw(canvas)
        canvas.restore()
    }

    /**
     * Dispatches the horizontal transition to the animation style chosen in
     * settings: the windmill flip (default), no animation, or a cross-fade.
     */
    private fun drawTransition(canvas: Canvas, from: Mode, to: Mode, progress: Float) {
        when (animationMode) {
            1 -> if (progress >= 0.5f) drawPane(canvas, to) else drawPane(canvas, from)
            2 -> {
                if (progress <= 0.001f) {
                    drawPane(canvas, from)
                } else if (progress >= 0.999f) {
                    drawPane(canvas, to)
                } else {
                    drawPane(canvas, from)
                    drawPane(canvas, to, progress)
                }
            }
            else -> drawFlip(canvas, from, to, progress)
        }
    }

    /**
     * Windmill-free two-phase flip: the outgoing pane rotates away around the
     * shared hinge, then the incoming pane rotates in around the same hinge.
     */
    @Suppress("SameParameterValue")
    private fun drawFlip(canvas: Canvas, from: Mode, to: Mode, progress: Float) {
        if (progress <= 0.001f) {
            drawPane(canvas, from)
            return
        }
        if (progress >= 0.999f) {
            drawPane(canvas, to)
            return
        }
        val pivotLeft = to != Mode.SETTINGS
        val pivotX = if (pivotLeft) 0f else width.toFloat()
        val pivotY = height / 2f
        val depth = width * 2.4f
        val side = if (pivotLeft) 1f else -1f

        theme.scrimPaint.color = Color.BLACK
        theme.scrimPaint.alpha = if (theme.wallpaperOn) 140 else 255
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), theme.scrimPaint)

        canvas.save()
        if (progress <= 0.5f) {
            val turn = progress / 0.5f
            val degrees = side * 90f * turn
            theme.concatTilt(canvas, pivotX, pivotY, 0f, degrees, depth)
            drawPane(canvas, from)
            drawFlipScrim(canvas, degrees)
        } else {
            val enter = (progress - 0.5f) / 0.5f
            val back = 1f - enter
            val degrees = -side * 90f * back
            theme.concatTilt(canvas, pivotX, pivotY, 0f, degrees, depth)
            // The paper background rotates with the pane.
            theme.drawPaper(canvas, width, height)
            drawPane(canvas, to)
            drawFlipScrim(canvas, degrees)
        }
        canvas.restore()
    }

    private fun drawFlipScrim(canvas: Canvas, degrees: Float) {
        theme.scrimPaint.color = Color.BLACK
        theme.scrimPaint.alpha =
            (110f * theme.sinDegrees(abs(degrees))).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), theme.scrimPaint)
    }

    private fun drawPane(canvas: Canvas, pane: Mode, alpha: Float = 1f) {
        canvas.save()
        theme.contentAlpha = alpha
        when (pane) {
            Mode.HOME -> home.draw(canvas)
            Mode.DRAWER -> drawer.draw(canvas)
            Mode.SETTINGS -> settings.draw(canvas)
            Mode.GRID -> grid.draw(canvas, drawer.sections)
            Mode.SEARCH -> search.draw(canvas)
            Mode.FOLDER -> folder.draw(canvas)
        }
        theme.contentAlpha = 1f
        canvas.restore()
    }

    // ---- Touch --------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (settling) return true
        if (sheet.hasSheet()) return sheet.onTouch(event)
        return when (mode) {
            Mode.HOME -> home.onTouch(event)
            Mode.DRAWER -> drawer.onTouch(event)
            Mode.GRID -> grid.onTouch(event, drawer.sections) { letter ->
                drawer.scrollToLetter(letter)
                closeGrid()
            }
            Mode.SETTINGS -> settings.onTouch(event)
            Mode.SEARCH -> search.onTouch(event)
            Mode.FOLDER -> folder.onTouch(event)
        }
    }

    override fun computeScroll() {
        if (mode == Mode.DRAWER && drawer.computeScroll()) {
            invalidate()
            postInvalidateOnAnimation()
        }
    }
}
