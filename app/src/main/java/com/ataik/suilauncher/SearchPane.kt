package com.ataik.suilauncher

import android.graphics.Canvas
import android.view.MotionEvent
import kotlin.math.abs

/** Live query results with drag scrolling. */
class SearchPane(
    private val support: PaneSupport,
) {
    private val theme = support.theme
    private val metrics = support.metrics
    private val host = support.host
    private val strings = support.strings

    var query = ""
        private set
    var results: List<AppEntry> = emptyList()
        private set
    var returnMode = Mode.HOME
        private set

    private var scroll = 0
    private var dragging = false
    private var lastY = 0f
    private var downY = 0f
    private var downX = 0f

    fun open(mode: Mode) {
        returnMode = mode
        query = ""
        results = emptyList()
        scroll = 0
        dragging = false
    }

    fun setQuery(text: String, apps: List<AppEntry>) {
        query = text
        results = if (text.isBlank()) {
            emptyList()
        } else {
            apps.filter { it.label.contains(text, ignoreCase = true) }
        }
        scroll = 0
        host.invalidate()
    }

    fun clear() {
        query = ""
        results = emptyList()
    }

    private fun maxScroll(): Int =
        (results.size * metrics.rowHeight.toInt() - (metrics.listBottom - metrics.searchListTop).toInt())
            .coerceAtLeast(0)

    fun draw(canvas: Canvas) {
        theme.drawPaper(canvas, metrics.width, metrics.height)
        val top = metrics.topInset + theme.dp(24f)
        theme.drawSearchField(
            canvas,
            top,
            metrics.margin,
            metrics.width,
            metrics.searchHeight,
            active = true,
            query = query,
            hint = strings.searchHint,
        )

        if (query.isBlank()) {
            theme.tint(theme.monoPaint, theme.ink60)
            metrics.drawText(
                canvas,
                strings.searchEmpty(),
                metrics.margin,
                metrics.searchListTop - theme.monoFm.ascent,
                theme.monoPaint,
                metrics.width - metrics.margin * 2f,
            )
            return
        }

        theme.tint(theme.monoSmallPaint, theme.ink60)
        metrics.drawText(
            canvas,
            strings.drawerCount(results.size),
            metrics.margin,
            metrics.searchListTop - theme.monoSmallFm.ascent - theme.dp(10f),
            theme.monoSmallPaint,
            metrics.width - metrics.margin * 2f,
        )

        canvas.save()
        canvas.clipRect(0f, metrics.searchListTop, metrics.width.toFloat(), metrics.listBottom)
        val rowPx = metrics.rowHeight.toInt()
        var index = scroll / rowPx
        var y = metrics.searchListTop - scroll + index * rowPx
        while (index < results.size && y < metrics.listBottom) {
            val entry = results[index]
            theme.drawSimpleRow(
                canvas,
                entry,
                y,
                rowPx.toFloat(),
                entry === support.pressedEntry,
                support.longPressFired,
                if (entry === support.pressedEntry) support.cachedIcon(entry) else null,
                metrics.width,
                metrics.margin,
                metrics.slotWidth,
                metrics.square,
                metrics.labelGap,
            )
            y += rowPx
            index++
        }
        canvas.restore()
    }

    private fun itemAt(y: Float): AppEntry? {
        if (y < metrics.searchListTop || y >= metrics.listBottom) return null
        val index = (scroll + (y - metrics.searchListTop).toInt()) / metrics.rowHeight.toInt()
        return results.getOrNull(index)
    }

    @Suppress("SameReturnValue")
    fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastY = event.y
                dragging = false
                support.clearPresses()
                val entry = itemAt(event.y)
                if (entry != null) {
                    support.pressApp(entry, armLongPress = false)
                    host.invalidate()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(event.y - downY) > support.touchSlop && abs(event.y - downY) > abs(event.x - downX)) {
                    dragging = true
                    support.clearPresses()
                    host.invalidate()
                }
                if (dragging) {
                    scroll = (scroll - (event.y - lastY).toInt()).coerceIn(0, maxScroll())
                    lastY = event.y
                    host.invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val entry = support.pressedEntry
                support.clearPresses()
                if (!dragging && entry != null && itemAt(event.y) === entry) {
                    support.hapticTap()
                    host.launchApp(entry)
                }
                dragging = false
                host.invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                support.clearPresses()
                dragging = false
                host.invalidate()
            }
        }
        return true
    }
}
