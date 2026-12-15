package com.ataik.suilauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs

/**
 * A single folder's contents. Owns its scroll, press and edge-swipe-back state:
 * swiping right tracks the finger back toward the drawer instead of leaking
 * into the drawer's own slide value.
 */
class FolderPane(
    private val support: PaneSupport,
) {
    private val theme = support.theme
    private val metrics = support.metrics
    private val host = support.host
    private val strings = support.strings

    var folderName = ""
        private set
    var entries: List<AppEntry> = emptyList()
        private set
    var renaming = false
        private set
    var renameQuery = ""
        private set

    /** 0..1 progress of the swipe-back gesture; 1 means fully on the drawer. */
    var backSlide = 1f
        private set

    private var scroll = 0
    private var dragging = false
    private var swipeClosing = false
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var backAnimator: ValueAnimator? = null

    /** Invoked when a tap during inline rename should commit the new name. */
    var onRenameDone: (() -> Unit)? = null

    fun open(name: String, apps: List<AppEntry>) {
        folderName = name
        entries = apps
        scroll = 0
        renaming = false
        renameQuery = ""
        backAnimator?.cancel()
        backSlide = 1f
    }

    /** Eases the folder back after a half-finished swipe instead of snapping. */
    private fun animateBack(to: Float, onEnd: (() -> Unit)? = null) {
        backAnimator?.cancel()
        val reSeat = to >= 1f
        val animator = ValueAnimator.ofFloat(backSlide, to).apply {
            duration = if (reSeat) 360L else 280L
            interpolator = if (reSeat) DecelerateInterpolator(1.1f) else DecelerateInterpolator(1.5f)
            addUpdateListener {
                backSlide = it.animatedValue as Float
                host.invalidate()
            } // I project your eyes everywhere I look
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    backAnimator = null
                    onEnd?.invoke()
                }
            })
        }
        backAnimator = animator
        animator.start()
    }

    fun beginRename(name: String, apps: List<AppEntry>) {
        open(name, apps)
        renaming = true
        renameQuery = name
    }

    fun setRenameQuery(text: String) {
        if (!renaming) return
        renameQuery = text
        host.invalidate()
    }

    fun commitRename(onSaved: (oldName: String, newName: String) -> Unit, onClosed: () -> Unit) {
        if (!renaming) return
        val oldName = folderName
        val newName = renameQuery.trim()
        renaming = false
        onClosed()
        if (newName.isNotEmpty() && newName != oldName && Prefs.renameFolder(support.context, oldName, newName)) {
            folderName = newName
            onSaved(oldName, newName)
        }
        host.invalidate()
    }

    fun cancelRename(onClosed: () -> Unit) {
        if (!renaming) return
        renaming = false
        onClosed()
        host.invalidate()
    }

    private fun maxScroll(): Int =
        (entries.size * metrics.rowHeight.toInt() - (metrics.listBottom - metrics.folderListTop).toInt())
            .coerceAtLeast(0)

    fun draw(canvas: Canvas) {
        theme.drawPaper(canvas, metrics.width, metrics.height)
        val width = metrics.width
        val margin = metrics.margin
        val dp = theme::dp

        theme.tint(theme.accentPaint, theme.accent)
        canvas.drawRect(margin, metrics.headerBarTop, margin + dp(26f), metrics.headerBarBottom, theme.accentPaint)
        if (renaming) {
            theme.tint(theme.headerPaint, theme.ink)
            metrics.drawText(canvas, renameQuery, margin, metrics.headerTitleBaseline, theme.headerPaint, width - margin * 2f)
            val queryWidth = theme.headerPaint.measureText(renameQuery)
            theme.tint(theme.accentPaint, theme.accent)
            canvas.drawRect(
                margin + queryWidth + dp(3f),
                metrics.headerTitleBaseline + theme.headerFm.ascent,
                margin + queryWidth + dp(5f),
                metrics.headerTitleBaseline + theme.headerFm.descent,
                theme.accentPaint,
            )
            theme.tint(theme.monoPaint, theme.ink60)
            metrics.drawText(canvas, strings.renameHint, margin, metrics.headerCountBaseline, theme.monoPaint, width - margin * 2f)
        } else {
            theme.tint(theme.headerPaint, theme.ink)
            metrics.drawText(canvas, folderName, margin, metrics.headerTitleBaseline, theme.headerPaint, width - margin * 2f)
            theme.tint(theme.monoPaint, theme.ink60)
            metrics.drawText(canvas, strings.drawerCount(entries.size), margin, metrics.headerCountBaseline, theme.monoPaint, width - margin * 2f)
        }

        theme.tint(theme.hairlinePaint, theme.ink12)
        canvas.drawRect(margin, metrics.folderListTop, width - margin, metrics.folderListTop + 1f, theme.hairlinePaint)

        canvas.save()
        canvas.clipRect(0f, metrics.folderListTop, width.toFloat(), metrics.listBottom)
        val rowPx = metrics.rowHeight.toInt()
        var index = scroll / rowPx
        var top = metrics.folderListTop - scroll + index * rowPx
        while (index < entries.size && top < metrics.listBottom) {
            val entry = entries[index]
            theme.drawSimpleRow(
                canvas,
                entry,
                top,
                rowPx.toFloat(),
                entry === support.pressedEntry,
                support.longPressFired,
                if (entry === support.pressedEntry) support.cachedIcon(entry) else null,
                width,
                margin,
                metrics.slotWidth,
                metrics.square,
                metrics.labelGap,
            )
            top += rowPx
            index++
        }
        canvas.restore()
    }

    private fun itemAt(y: Float): AppEntry? {
        if (y < metrics.folderListTop || y >= metrics.listBottom) return null
        val index = (scroll + (y - metrics.folderListTop).toInt()) / metrics.rowHeight.toInt()
        return entries.getOrNull(index)
    }

    @Suppress("SameReturnValue")
    fun onTouch(event: MotionEvent): Boolean {
        if (renaming) {
            if (event.actionMasked == MotionEvent.ACTION_UP) onRenameDone?.invoke()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                backAnimator?.cancel()
                downX = event.x
                downY = event.y
                lastY = event.y
                dragging = false
                swipeClosing = false
                backSlide = 1f
                support.resetLongPress()
                support.clearPresses()
                support.cancelLongPress()
                val entry = itemAt(event.y)
                if (entry != null) {
                    support.pressApp(entry)
                    host.invalidate()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = event.y - downY
                val dx = event.x - downX
                if (!dragging && !swipeClosing && abs(dx) > support.touchSlop && abs(dx) > abs(dy) * 1.3f && dx > 0f) {
                    support.cancelLongPress()
                    support.clearPresses()
                    swipeClosing = true
                } else if (!dragging && !swipeClosing && abs(dy) > support.touchSlop) {
                    dragging = true
                    support.cancelLongPress()
                    support.clearPresses()
                }
                if (swipeClosing) {
                    backSlide = (1f - dx / metrics.width).coerceIn(0f, 1f)
                    host.invalidate()
                } else if (dragging) {
                    scroll = (scroll - (event.y - lastY).toInt()).coerceIn(0, maxScroll())
                    lastY = event.y
                    host.invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                support.cancelLongPress()
                if (swipeClosing) {
                    swipeClosing = false
                    // Past halfway, finish slowly; otherwise ease back to the folder.
                    if (backSlide < 0.5f) animateBack(0f) { host.closeToDrawer() } else animateBack(1f)
                    host.invalidate()
                } else if (!dragging && !support.longPressFired) {
                    val entry = support.pressedEntry
                    support.clearPresses()
                    if (metrics.folderHeaderHit.contains(event.x, event.y)) {
                        host.closeToDrawer()
                    } else if (entry != null && itemAt(event.y) === entry) {
                        support.hapticTap()
                        host.launchApp(entry)
                    }
                    host.invalidate()
                }
                dragging = false
                support.resetLongPress()
            }
            MotionEvent.ACTION_CANCEL -> {
                support.cancelLongPress()
                dragging = false
                swipeClosing = false
                backSlide = 1f
                support.clearPresses()
                support.resetLongPress()
                host.invalidate()
            }
        }
        return true
    }
}
