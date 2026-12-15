package com.ataik.suilauncher

import android.graphics.Canvas
import android.view.MotionEvent

/**
 * The jump-to-letter overlay: a grid of sections with a fade-in alpha, drawn
 * on top of the drawer.
 */
class GridPane(
    support: PaneSupport,
) {
    private val theme = support.theme
    private val metrics = support.metrics
    private val host = support.host
    private val strings = support.strings

    var alpha = 1f
        private set
    private var pressedIndex = -1

    fun reset() {
        alpha = 1f
        pressedIndex = -1
    }

    fun updateAlpha(value: Float) {
        alpha = value
    }

    /** Draws the grid overlay on top of its own paper, cells fading by [alpha]. */
    fun draw(canvas: Canvas, sections: List<DrawerSection>) {
        theme.drawPaper(canvas, metrics.width, metrics.height)
        drawBase(canvas)
        theme.contentAlpha = alpha
        drawCells(canvas, sections)
        theme.contentAlpha = 1f
    }

    private fun drawBase(canvas: Canvas) {
        val dp = theme::dp
        theme.tint(theme.accentPaint, theme.accent)
        val barTop = metrics.topInset + dp(24f)
        val barBottom = barTop + dp(6f)
        canvas.drawRect(metrics.margin, barTop, metrics.margin + dp(26f), barBottom, theme.accentPaint)
        theme.tint(theme.gridTitlePaint, theme.ink)
        val titleBaseline = barBottom + dp(10f) - theme.gridTitleFm.ascent
        metrics.drawText(canvas, strings.jumpTitle, metrics.margin, titleBaseline, theme.gridTitlePaint, metrics.width - metrics.margin * 2f)
    }

    private fun drawCells(canvas: Canvas, sections: List<DrawerSection>) {
        val dp = theme::dp
        val gridLetterHeight = theme.gridLetterFm.descent - theme.gridLetterFm.ascent
        sections.forEachIndexed { index, section ->
            val col = index % theme.gridColumns
            val row = index / theme.gridColumns
            val x = metrics.margin + col * metrics.gridCellWidth
            val y = metrics.gridTop + row * metrics.gridCellHeight
            if (y + metrics.gridCellHeight > metrics.height - metrics.bottomInset) return@forEachIndexed
            if (index == pressedIndex) {
                theme.tint(theme.accentPaint, theme.accent)
                canvas.drawRect(x, y, x + dp(8f), y + dp(8f), theme.accentPaint)
            }
            theme.tint(theme.hairlinePaint, theme.ink12)
            canvas.drawRect(
                x,
                y + metrics.gridCellHeight - 1f,
                x + metrics.gridCellWidth,
                y + metrics.gridCellHeight,
                theme.hairlinePaint,
            )
            theme.tint(theme.gridLetterPaint, theme.ink)
            val letterBaseline = y + dp(8f) - theme.gridLetterFm.ascent
            metrics.drawText(canvas, section.letter, x + dp(8f), letterBaseline, theme.gridLetterPaint, metrics.gridCellWidth - dp(8f))
            theme.tint(theme.monoSmallPaint, theme.ink60)
            val countBaseline = y + dp(8f) + gridLetterHeight + dp(4f) - theme.monoSmallFm.ascent
            metrics.drawText(canvas, section.count.toString(), x + dp(8f), countBaseline, theme.monoSmallPaint, metrics.gridCellWidth - dp(8f))
        }
    }

    @Suppress("SameReturnValue")
    fun onTouch(event: MotionEvent, sections: List<DrawerSection>, onJump: (String) -> Unit): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedIndex = indexAt(event.x, event.y, sections)
                host.invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val index = indexAt(event.x, event.y, sections)
                val pressed = pressedIndex
                pressedIndex = -1
                host.invalidate()
                if (index >= 0 && index == pressed) onJump(sections[index].letter)
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedIndex = -1
                host.invalidate()
            }
        }
        return true
    }

    private fun indexAt(x: Float, y: Float, sections: List<DrawerSection>): Int {
        val margin = metrics.margin
        if (x < margin || x >= metrics.width - margin || y < metrics.gridTop) return -1
        val col = ((x - margin) / metrics.gridCellWidth).toInt()
        val row = ((y - metrics.gridTop) / metrics.gridCellHeight).toInt()
        if (col !in 0 until theme.gridColumns) return -1
        val index = row * theme.gridColumns + col
        if (index !in sections.indices) return -1
        val cellTop = metrics.gridTop + row * metrics.gridCellHeight
        if (cellTop + metrics.gridCellHeight > metrics.height - metrics.bottomInset) return -1
        return index
    }
}
