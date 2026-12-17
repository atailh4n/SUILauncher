package com.ataik.suilauncher

import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import kotlin.math.abs

/**
 * The home screen: brand mark, search trigger, clock and date, the pinned app
 * list and the APPS trigger. Also owns the horizontal swipe that pulls in the
 * drawer (left) or settings (right).
 */
class HomePane(
    private val support: PaneSupport,
) {
    private companion object {
        /** How long the finger must rest before a downward swipe opens the shade. */
        const val NOTIFICATION_HOLD_MS = 300L
        /** Travel, after the hold, that commits the notification gesture. */
        const val NOTIFICATION_SWIPE_DP = 56f
    }

    private val theme = support.theme
    private val metrics = support.metrics
    private val host = support.host
    private val strings = support.strings

    var clockText = ""
    var dateText = ""
    private var pinned: List<AppEntry> = emptyList()

    /** 0..1 progress toward the drawer (swipe left). */
    var slide = 0f
        private set
    /** 0..1 progress toward settings (swipe right). */
    var settingsSlide = 0f
        private set

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var dragging = false
    private var axisX = true
    private var swipeDir = 0
    private var notificationShown = false
    private var shadeArmed = false
    private var downOnApps = false
    private var downOnSearch = false

    private val velocityTracker = VelocityTracker.obtain()

    fun setPinned(list: List<AppEntry>) {
        pinned = list
    }

    fun syncSlide(value: Float) {
        slide = value
    }

    fun syncSettingsSlide(value: Float) {
        settingsSlide = value
    }

    fun draw(canvas: Canvas) {
        val width = metrics.width
        val height = metrics.height
        val topInset = metrics.topInset
        val bottomInset = metrics.bottomInset
        val margin = metrics.margin
        val dp = theme::dp

        theme.drawPaper(canvas, width, height, if (theme.wallpaperOn) 0.88f else 1f)

        theme.tint(theme.gridPaint, theme.ink55)
        var x = 0f
        while (x <= width) {
            canvas.drawRect(x, topInset.toFloat(), x + 1f, (height - bottomInset).toFloat(), theme.gridPaint)
            x += dp(48f)
        }
        var y = topInset.toFloat()
        while (y <= height - bottomInset) {
            canvas.drawRect(0f, y, width.toFloat(), y + 1f, theme.gridPaint)
            y += dp(48f)
        }

        val squareTop = topInset + dp(24f)
        theme.tint(theme.accentPaint, theme.accent)
        canvas.drawRect(margin, squareTop, margin + dp(13f), squareTop + dp(13f), theme.accentPaint)
        val brandBaseline = squareTop + dp(6.5f) - (theme.brandFm.ascent + theme.brandFm.descent) / 2f
        theme.tint(theme.brandPaint, theme.ink)
        metrics.drawText(canvas, strings.brand, margin + dp(23f), brandBaseline, theme.brandPaint, width - margin * 2f - dp(23f))

        theme.drawSearchField(
            canvas,
            metrics.homeSearchTop,
            margin,
            width,
            metrics.searchHeight,
            active = false,
            query = "",
            hint = strings.searchHint,
        )

        theme.tint(theme.accentPaint, theme.accent)
        canvas.drawRect(margin, metrics.clockBarTop, margin + dp(120f), metrics.clockBarTop + dp(7f), theme.accentPaint)
        theme.tint(theme.clockPaint, theme.ink)
        metrics.drawText(canvas, clockText, margin, metrics.clockBaseline, theme.clockPaint, width - margin * 2f)
        theme.tint(theme.datePaint, theme.ink60)
        metrics.drawText(canvas, dateText, margin, metrics.dateBaseline, theme.datePaint, width - margin * 2f)

        drawPins(canvas)

        theme.tint(theme.hairlinePaint, theme.ink12)
        canvas.drawRect(margin, metrics.footerRuleY, width - margin, metrics.footerRuleY + dp(2f), theme.hairlinePaint)

        theme.tint(theme.accentPaint, theme.accent)
        val appsCenter = metrics.homeAppsBaseline + (theme.homeAppsFm.ascent + theme.homeAppsFm.descent) / 2f
        canvas.drawRect(margin, appsCenter - dp(6.5f), margin + dp(13f), appsCenter + dp(6.5f), theme.accentPaint)
        theme.tint(theme.homeAppsPaint, theme.ink)
        metrics.drawText(canvas, strings.homeApps, margin + dp(23f), metrics.homeAppsBaseline, theme.homeAppsPaint, width - margin * 2f - dp(23f))
    }

    private fun drawPins(canvas: Canvas) {
        val width = metrics.width
        val margin = metrics.margin
        val dp = theme::dp
        if (pinned.isEmpty()) {
            theme.tint(theme.monoPaint, theme.ink60)
            val baseline = metrics.pinsTop - theme.monoFm.ascent
            metrics.drawText(canvas, strings.pinHint, margin, baseline, theme.monoPaint, width - margin * 2f)
            return
        }
        var y = metrics.pinsTop
        val maxWidth = width - margin * 2f - dp(46f)
        pinned.forEachIndexed { index, entry ->
            if (y + metrics.pinRowHeight > metrics.footerRuleY - theme.dp(8f)) return
            val baseline = y + metrics.pinRowHeight / 2f - (theme.pinFm.ascent + theme.pinFm.descent) / 2f
            theme.tint(theme.monoSmallPaint, theme.ink60)
            canvas.drawText(
                (index + 1).toString().padStart(2, '0'),
                margin,
                baseline,
                theme.monoSmallPaint,
            )
            theme.tint(theme.pinPaint, theme.ink)
            val text = theme.ellipsize(theme.pinPaint, entry.label, maxWidth)
            canvas.drawText(text, margin + dp(40f), baseline, theme.pinPaint)
            theme.tint(theme.hairlinePaint, theme.ink12)
            canvas.drawRect(
                margin,
                y + metrics.pinRowHeight - 1f,
                width - margin,
                y + metrics.pinRowHeight,
                theme.hairlinePaint,
            )
            y += metrics.pinRowHeight
        }
    }

    @Suppress("SameReturnValue")
    fun onTouch(event: MotionEvent): Boolean {
        val width = metrics.width
        val height = metrics.height
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downTime = SystemClock.uptimeMillis()
                dragging = false
                axisX = true
                swipeDir = 0
                notificationShown = false
                shadeArmed = false
                downOnApps = metrics.homeAppsHit.contains(event.x, event.y)
                downOnSearch = metrics.homeSearchHit.contains(event.x, event.y)
                velocityTracker.clear()
                velocityTracker.addMovement(event)
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker.addMovement(event)
                val dx = event.x - downX
                val dy = event.y - downY
                val held = SystemClock.uptimeMillis() - downTime >= NOTIFICATION_HOLD_MS

                // Hold, then pull down: open the notification shade.
                if (!notificationShown && !dragging && held &&
                    dy > theme.dp(NOTIFICATION_SWIPE_DP) && abs(dy) > abs(dx)
                ) {
                    notificationShown = true
                    swipeDir = 0
                    slide = 0f
                    settingsSlide = 0f
                    host.dragDrawer(0f)
                    host.dragSettings(0f)
                    support.hapticTap()
                    host.openNotificationCenter()
                    host.invalidate()
                }

                if (!notificationShown && !dragging) {
                    if (abs(dx) > support.touchSlop && abs(dx) > abs(dy) * 1.2f) {
                        dragging = true
                        axisX = true
                        swipeDir = if (dx < 0f) -1 else 1
                    } else if (abs(dy) > support.touchSlop && abs(dy) > abs(dx) * 1.2f) {
                        // A held downward pull belongs to the shade, not settings.
                        if (held && dy > 0f) {
                            shadeArmed = true
                        } else {
                            dragging = true
                            axisX = false
                            swipeDir = if (dy < 0f) -1 else 1
                        }
                    }
                }
                if (!notificationShown && dragging) {
                    if (axisX) {
                        if (swipeDir < 0) {
                            slide = (-dx / width).coerceIn(0f, 1f)
                            host.dragDrawer(slide)
                        } else {
                            settingsSlide = (dx / width).coerceIn(0f, 1f)
                            host.dragSettings(settingsSlide)
                        }
                    } else {
                        if (swipeDir < 0) {
                            slide = (-dy / height).coerceIn(0f, 1f)
                            host.dragDrawer(slide)
                        } else {
                            settingsSlide = (dy / height).coerceIn(0f, 1f)
                            host.dragSettings(settingsSlide)
                        }
                    }
                    host.invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                velocityTracker.addMovement(event)
                if (dragging) {
                    velocityTracker.computeCurrentVelocity(1000)
                    val velocity = if (axisX) velocityTracker.xVelocity else velocityTracker.yVelocity
                    if (swipeDir < 0) host.settleDrawer(velocity) else host.settleSettings(velocity)
                } else if (!notificationShown && !shadeArmed) {
                    if (downOnApps && metrics.homeAppsHit.contains(event.x, event.y)) {
                        host.openDrawer()
                    } else if (downOnSearch && metrics.homeSearchHit.contains(event.x, event.y)) {
                        host.openSearch(Mode.HOME)
                    } else {
                        val index = pinIndexAt(event.y)
                        if (index >= 0 && event.x <= width - metrics.margin) {
                            support.hapticTap()
                            host.launchApp(pinned[index])
                        }
                    }
                }
                dragging = false
                axisX = true
                swipeDir = 0
                notificationShown = false
                shadeArmed = false
                downOnApps = false
                downOnSearch = false
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                axisX = true
                swipeDir = 0
                notificationShown = false
                shadeArmed = false
                slide = 0f
                settingsSlide = 0f
                velocityTracker.clear()
                host.dragDrawer(0f)
                host.dragSettings(0f)
                host.invalidate()
            }
        }
        return true
    }

    private fun pinIndexAt(y: Float): Int {
        if (pinned.isEmpty() || y < metrics.pinsTop) return -1
        val index = ((y - metrics.pinsTop) / metrics.pinRowHeight).toInt()
        return if (index in pinned.indices) index else -1
    }
}
