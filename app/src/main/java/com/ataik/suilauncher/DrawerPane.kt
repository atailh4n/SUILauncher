@file:Suppress("SameReturnValue", "SameReturnValue", "SameReturnValue", "SameReturnValue",
    "SameReturnValue", "SameReturnValue", "SameReturnValue"
)

package com.ataik.suilauncher

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** One row of the drawer list. */
sealed interface DrawerItem {
    val top: Int
    val height: Int

    /** A letter divider such as `A` or `#`. */
    class Section(
        val letter: String,
        override val top: Int,
        override val height: Int,
    ) : DrawerItem

    /** A folder row shown above the alphabetical app list. */
    class Folder(
        val name: String,
        val count: Int,
        override val top: Int,
        override val height: Int,
    ) : DrawerItem

    /** A launchable app row. */
    class AppRow(
        val entry: AppEntry,
        override val top: Int,
        override val height: Int,
    ) : DrawerItem
}

/** A letter section with its visible app count and scroll offset. */
class DrawerSection(val letter: String, val count: Int, val top: Int)

/**
 * The app drawer: alphabetical sections, folder rows, app rows, fling scrolling
 * and the alphabet scrubber on the right edge.
 */
@Suppress("SameReturnValue")
class DrawerPane(
    private val support: PaneSupport,
) {
    private companion object {
        const val SCRUB_EDGE_DP = 160f
        const val STRIP_PULL_MAX_DP = 64f
        const val STRIP_SPACING_DP = 20f
        const val ROW_ICON_DP = 34f
        const val FOLDER_OFFSET_DP = 4f
    }

    private val theme = support.theme
    private val metrics = support.metrics
    private val host = support.host
    private val strings = support.strings

    private val scroller = OverScroller(support.context)
    private var velocityTracker: VelocityTracker? = null

    var scrollY = 0
        private set
    var contentHeight = 0
        private set
    var items: List<DrawerItem> = emptyList()
        private set
    var sections: List<DrawerSection> = emptyList()
        private set
    var countText = ""
        private set

    private var dragging = false
    private var swipeClosing = false
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var downOnHeader = false
    private var downOnSearch = false
    private var scrubbing = false
    private var scrubIndex = -1
    private var scrubY = 0f
    private var scrubFloatIndex = 0f
    private var scrollAnimator: ValueAnimator? = null
    private var stripPull = 0f
    private var pullDownX = 0f
    private var pullAnimator: ValueAnimator? = null

    /** 0..1 progress of the edge-swipe back to home, tracked locally. */
    private var swipeProgress = 1f

    fun syncSlide(value: Float) {
        swipeProgress = value
    }

    fun rebuild() {
        if (metrics.width == 0) return

        val maxLabelWidth = metrics.width -
            metrics.margin -
            metrics.slotWidth -
            metrics.labelGap -
            metrics.margin -
            metrics.stripInset
        for (entry in support.apps) {
            entry.display = theme.ellipsize(theme.labelPaint, entry.label, maxLabelWidth)
        }

        val folders = Prefs.folders(support.context)
        val inFolder = HashSet<String>()
        for (members in folders.values) inFolder.addAll(members)

        val newItems = ArrayList<DrawerItem>(support.apps.size + folders.size * 2)
        val newSections = ArrayList<DrawerSection>(24)
        var y = 0

        if (folders.isNotEmpty()) {
            newItems += DrawerItem.Section(
                letter = strings.foldersTitle,
                top = y,
                height = metrics.sectionHeight.toInt(),
            )
            y += metrics.sectionHeight.toInt()
            for ((name, members) in folders) {
                newItems += DrawerItem.Folder(
                    name = name,
                    count = members.size,
                    top = y,
                    height = metrics.rowHeight.toInt(),
                )
                y += metrics.rowHeight.toInt()
            }
        }

        val apps = support.apps
        var index = 0
        while (index < apps.size) {
            val letter = apps[index].section
            var end = index + 1
            while (end < apps.size && apps[end].section == letter) end++

            var visibleCount = 0
            for (i in index until end) {
                if (apps[i].key !in inFolder) visibleCount++
            }

            if (visibleCount > 0) {
                newSections += DrawerSection(letter, visibleCount, y)
                newItems += DrawerItem.Section(letter, y, metrics.sectionHeight.toInt())
                y += metrics.sectionHeight.toInt()

                for (i in index until end) {
                    val entry = apps[i]
                    if (entry.key in inFolder) continue
                    newItems += DrawerItem.AppRow(entry, y, metrics.rowHeight.toInt())
                    y += metrics.rowHeight.toInt()
                }
            }
            index = end
        }

        items = newItems
        sections = newSections
        contentHeight = y
        countText = strings.drawerCount(apps.size)
        clampScroll()
    }

    private fun maxScroll(): Int = metrics.maxListScroll(contentHeight)

    private fun clampScroll() {
        scrollY = scrollY.coerceIn(0, maxScroll())
    }

    fun scrollToLetter(letter: String) {
        val section = sections.firstOrNull { it.letter == letter } ?: return
        scrollY = section.top.coerceIn(0, maxScroll())
    }

    fun computeScroll(): Boolean {
        if (!scroller.computeScrollOffset()) return false
        scrollY = scroller.currY.coerceIn(0, maxScroll())
        return true
    }

    fun draw(canvas: Canvas) {
        theme.drawPaper(canvas, metrics.width, metrics.height)
        canvas.save()

        theme.tint(theme.accentPaint, theme.accent)
        canvas.drawRect(
            metrics.margin,
            metrics.headerBarTop,
            metrics.margin + theme.dp(26f),
            metrics.headerBarBottom,
            theme.accentPaint,
        )

        theme.tint(theme.headerPaint, theme.ink)
        metrics.drawText(
            canvas,
            strings.drawerTitle,
            metrics.margin,
            metrics.headerTitleBaseline,
            theme.headerPaint,
            metrics.width - metrics.margin * 2f,
        )

        theme.tint(theme.monoPaint, theme.ink60)
        metrics.drawText(
            canvas,
            countText,
            metrics.margin,
            metrics.headerCountBaseline,
            theme.monoPaint,
            metrics.width - metrics.margin * 2f,
        )

        theme.drawSearchField(
            canvas,
            metrics.searchTop,
            metrics.margin,
            metrics.width,
            metrics.searchHeight,
            active = false,
            query = "",
            hint = strings.searchHint,
        )

        canvas.save()
        canvas.clipRect(0f, metrics.listTop, metrics.width.toFloat(), metrics.listBottom)
        var i = firstVisibleItem()
        while (i < items.size) {
            val item = items[i]
            val top = metrics.listTop + item.top - scrollY
            if (top >= metrics.listBottom) break
            when (item) {
                is DrawerItem.Section -> drawSection(canvas, item, top)
                is DrawerItem.Folder -> drawFolderRow(canvas, item, top)
                is DrawerItem.AppRow -> drawRow(canvas, item, top)
            }
            i++
        }
        canvas.restore()

        drawAlphabetStrip(canvas)
        canvas.restore()
    }

    private fun drawSection(canvas: Canvas, item: DrawerItem.Section, top: Float) {
        val baseline =
            top + item.height / 2f - (theme.sectionFm.ascent + theme.sectionFm.descent) / 2f
        theme.tint(theme.sectionPaint, theme.ink60)
        metrics.drawText(
            canvas,
            item.letter,
            metrics.margin,
            baseline,
            theme.sectionPaint,
            metrics.width - metrics.margin * 2f - metrics.stripInset,
        )
    }

    private fun drawRow(canvas: Canvas, item: DrawerItem.AppRow, top: Float) {
        val entry = item.entry
        val pressed = entry === support.pressedEntry
        val bottom = top + item.height
        val width = metrics.width
        val margin = metrics.margin

        if (pressed && !support.longPressFired) {
            theme.tint(theme.accentPaint, theme.accent)
            canvas.drawRect(0f, top, width.toFloat(), bottom, theme.accentPaint)
        }

        theme.tint(theme.hairlinePaint, theme.ink12)
        canvas.drawRect(
            margin,
            bottom - 1f,
            width - margin - metrics.stripInset,
            bottom,
            theme.hairlinePaint,
        )

        val icon = if (pressed) support.cachedIcon(entry) else null
        if (icon != null) {
            val iconSize = theme.dp(ROW_ICON_DP)
            val iconX = margin + (metrics.slotWidth - iconSize) / 2f
            val iconY = top + (item.height - iconSize) / 2f
            support.iconDest.set(iconX, iconY, iconX + iconSize, iconY + iconSize)
            canvas.drawBitmap(icon, null, support.iconDest, null)
        } else {
            val slotX = margin + (metrics.slotWidth - metrics.square) / 2f
            val squareY = top + (item.height - metrics.square) / 2f
            theme.tint(
                theme.accentPaint,
                if (pressed && !support.longPressFired) theme.paper else theme.accent,
            )
            canvas.drawRect(
                slotX,
                squareY,
                slotX + metrics.square,
                squareY + metrics.square,
                theme.accentPaint,
            )
        }

        val baseline =
            top + item.height / 2f - (theme.labelFm.ascent + theme.labelFm.descent) / 2f
        val labelX = margin + metrics.slotWidth + metrics.labelGap
        theme.fit(theme.labelPaint, entry.display, width - margin - metrics.stripInset - labelX)
        theme.tint(theme.labelPaint, if (pressed) theme.paper else theme.ink)
        canvas.drawText(
            entry.display,
            labelX,
            baseline,
            theme.labelPaint,
        )
    }

    private fun drawFolderRow(canvas: Canvas, item: DrawerItem.Folder, top: Float) {
        val pressed = item.name == support.pressedFolder
        val bottom = top + item.height
        val width = metrics.width
        val margin = metrics.margin
        val dp = theme::dp

        if (pressed && !support.longPressFired) {
            theme.tint(theme.accentPaint, theme.accent)
            canvas.drawRect(0f, top, width.toFloat(), bottom, theme.accentPaint)
        }

        theme.tint(theme.hairlinePaint, theme.ink12)
        canvas.drawRect(
            margin,
            bottom - 1f,
            width - margin - metrics.stripInset,
            bottom,
            theme.hairlinePaint,
        )

        val squareY = top + (item.height - metrics.square) / 2f
        val slotX = margin + (metrics.slotWidth - metrics.square) / 2f
        theme.tint(
            theme.accentPaint,
            if (pressed && !support.longPressFired) theme.paper else theme.accent,
        )
        val offset = dp(FOLDER_OFFSET_DP)
        canvas.drawRect(
            slotX,
            squareY - offset,
            slotX + metrics.square,
            squareY + metrics.square - offset,
            theme.accentPaint,
        )
        canvas.drawRect(
            slotX + offset,
            squareY + offset,
            slotX + metrics.square + offset,
            squareY + metrics.square + offset,
            theme.accentPaint,
        )

        val baseline =
            top + item.height / 2f - (theme.labelFm.ascent + theme.labelFm.descent) / 2f
        val textX = margin + metrics.slotWidth + metrics.labelGap
        theme.tint(theme.labelPaint, if (pressed) theme.paper else theme.ink)
        metrics.drawText(
            canvas,
            item.name,
            textX,
            baseline,
            theme.labelPaint,
            width - margin - metrics.stripInset - textX,
        )

        val nameWidth = theme.labelPaint.measureText(item.name)
        theme.tint(theme.monoSmallPaint, if (pressed) theme.paper else theme.ink60)
        canvas.drawText(
            strings.folderCount(item.count),
            textX + nameWidth + dp(12f),
            baseline,
            theme.monoSmallPaint,
        )
    }

    private fun drawAlphabetStrip(canvas: Canvas) {
        if (sections.isEmpty()) return

        val viewport = metrics.listBottom - metrics.listTop
        val spacing = min(theme.dp(STRIP_SPACING_DP), viewport / sections.size)
        val rightEdgeX = metrics.width - theme.dp(14f)
        val dividerX = metrics.width - metrics.stripInset

        theme.tint(theme.hairlinePaint, theme.ink12)
        canvas.drawRect(
            dividerX,
            metrics.listTop,
            dividerX + 1f,
            metrics.listBottom,
            theme.hairlinePaint,
        )

        val active = if (scrubbing) scrubIndex else activeSectionIndex()
        val baseSize = theme.stripPaint.textSize
        val previousAlign = theme.stripPaint.textAlign
        val pullNorm = (stripPull / theme.dp(STRIP_PULL_MAX_DP)).coerceIn(0f, 1f)
        val focusIndex = if (scrubbing) scrubFloatIndex else active.toFloat()

        theme.stripPaint.textAlign = Paint.Align.RIGHT

        sections.forEachIndexed { index, section ->
            val baseCenter = metrics.listTop + theme.dp(4f) + spacing * index + spacing / 2f
            if (baseCenter > metrics.listBottom) return@forEachIndexed

            val distance = index - focusIndex
            val bell = if (pullNorm > 0.001f) {
                exp(-(distance * distance) / (2f * 1.4f * 1.4f))
            } else {
                0f
            }
            val push = if (pullNorm > 0.001f) {
                distance * exp(-(distance * distance) / (2f * 2.0f * 2.0f)) *
                    theme.dp(6f) * pullNorm
            } else {
                0f
            }
            val center = baseCenter + push
            val x = rightEdgeX - stripPull * bell
            val scale = 1f + 1.1f * bell * pullNorm

            theme.stripPaint.textSize = baseSize * scale
            val baseline = center - (theme.stripFm.ascent + theme.stripFm.descent) / 2f * scale
            theme.tint(theme.stripPaint, if (index == active) theme.accent else theme.ink60)
            canvas.drawText(section.letter, x, baseline, theme.stripPaint)
        }

        theme.stripPaint.textSize = baseSize
        theme.stripPaint.textAlign = previousAlign

        if (active in sections.indices) {
            val baseCenter = metrics.listTop + theme.dp(4f) + spacing * active + spacing / 2f
            val distance = active - focusIndex
            val bell = if (pullNorm > 0.001f) {
                exp(-(distance * distance) / (2f * 1.4f * 1.4f))
            } else {
                0f
            }
            val x = rightEdgeX - stripPull * bell + theme.dp(4f)
            theme.tint(theme.accentPaint, theme.accent)
            canvas.drawRect(
                x,
                baseCenter - theme.dp(3f),
                x + theme.dp(3f),
                baseCenter + theme.dp(3f),
                theme.accentPaint,
            )
        }
    }

    private fun activeSectionIndex(): Int {
        if (sections.isEmpty()) return -1
        var active = 0
        for (i in sections.indices) {
            if (sections[i].top <= scrollY) active = i else break
        }
        return active
    }

    private fun firstVisibleItem(): Int {
        var low = 0
        var high = items.size
        while (low < high) {
            val mid = (low + high) ushr 1
            val item = items[mid]
            if (item.top + item.height <= scrollY) low = mid + 1 else high = mid
        }
        return low
    }

    private fun itemAt(y: Float): DrawerItem? {
        if (y < metrics.listTop || y >= metrics.listBottom || items.isEmpty()) return null

        val contentY = scrollY + (y - metrics.listTop)
        var low = 0
        var high = items.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val item = items[mid]
            when {
                contentY < item.top -> high = mid - 1
                contentY >= item.top + item.height -> low = mid + 1
                else -> return item
            }
        }
        return null
    }

    @Suppress("SameReturnValue")
    fun onTouch(event: MotionEvent): Boolean {
        val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        val width = metrics.width
        val dp = theme::dp

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.abortAnimation()
                support.cancelLongPress()
                tracker.clear()
                tracker.addMovement(event)
                downX = event.x
                downY = event.y
                lastY = event.y
                dragging = false
                swipeClosing = false
                scrubbing = false
                scrollAnimator?.cancel()
                support.resetLongPress()
                downOnHeader = false
                downOnSearch = false
                support.clearPresses()

                if (metrics.headerHit.contains(event.x, event.y)) {
                    downOnHeader = true
                    return true
                }
                if (metrics.drawerSearchHit.contains(event.x, event.y)) {
                    downOnSearch = true
                    return true
                }

                val nearEdge = event.x >= width - dp(SCRUB_EDGE_DP) &&
                    event.y in metrics.listTop..metrics.listBottom
                if (nearEdge) {
                    pullAnimator?.cancel()
                    pullDownX = event.x
                    scrubY = event.y
                    scrubbing = true
                    val viewport = metrics.listBottom - metrics.listTop
                    val spacing = min(
                        theme.dp(STRIP_SPACING_DP),
                        viewport / sections.size.coerceAtLeast(1),
                    )
                    scrubFloatIndex =
                        ((event.y - metrics.listTop - theme.dp(4f)) / spacing)
                            .coerceIn(0f, (sections.size - 1).coerceAtLeast(0).toFloat())
                    scrubTo(event.y)
                    host.invalidate()
                } else {
                    when (val item = itemAt(event.y)) {
                        is DrawerItem.AppRow -> support.pressApp(item.entry)
                        is DrawerItem.Folder -> support.pressFolder(item.name)
                        is DrawerItem.Section, null -> Unit
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                tracker.addMovement(event)
                if (scrubbing) {
                    // Rubber band: the strip bulges left from the edge and
                    // resists as it approaches the middle of the screen.
                    val raw = pullDownX - event.x
                    val maxPull = theme.dp(STRIP_PULL_MAX_DP)
                    stripPull = if (raw > 0f) maxPull * (1f - exp(-raw / maxPull)) else 0f
                    scrubTo(event.y)
                    return true
                }

                if (!dragging && !swipeClosing) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (abs(dx) > support.touchSlop && abs(dx) > abs(dy) * 1.3f && dx > 0f) {
                        swipeClosing = true
                        support.cancelLongPress()
                        support.clearPresses()
                        host.invalidate()
                    } else if (abs(dy) > support.touchSlop) {
                        dragging = true
                        support.cancelLongPress()
                        support.clearPresses()
                        host.invalidate()
                    }
                }

                if (swipeClosing) {
                    swipeProgress = (1f - (event.x - downX) / width).coerceIn(0f, 1f)
                    host.dragDrawer(swipeProgress)
                    host.invalidate()
                } else if (dragging) {
                    scrollY = (scrollY + (lastY - event.y).toInt()).coerceIn(0, maxScroll())
                    lastY = event.y
                    host.invalidate()
                }
            }

            MotionEvent.ACTION_UP -> {
                tracker.addMovement(event)
                support.cancelLongPress()

                when {
                    downOnHeader -> {
                        downOnHeader = false
                        if (metrics.headerHit.contains(event.x, event.y)) host.closeToHome()
                    }
                    downOnSearch -> {
                        downOnSearch = false
                        if (metrics.drawerSearchHit.contains(event.x, event.y)) {
                            host.openSearch(Mode.DRAWER)
                        }
                    }
                    scrubbing -> {
                        scrubbing = false
                        tracker.computeCurrentVelocity(1000)
                        settleStripPull(tracker.xVelocity)
                    }
                    swipeClosing -> {
                        swipeClosing = false
                        if (swipeProgress < 0.5f) host.closeToHome() else host.closeToDrawer()
                    }
                    dragging -> {
                        tracker.computeCurrentVelocity(1000)
                        val velocity = tracker.yVelocity
                        scroller.fling(0, scrollY, 0, -velocity.toInt(), 0, 0, 0, maxScroll())
                        host.invalidate()
                    }
                    else -> handleTap(event)
                }

                dragging = false
                support.resetLongPress()
            }

            MotionEvent.ACTION_CANCEL -> {
                tracker.addMovement(event)
                support.cancelLongPress()
                dragging = false
                swipeClosing = false
                scrubbing = false
                settleStripPull(0f)
                support.clearPresses()
                downOnSearch = false
                downOnHeader = false
                support.resetLongPress()
                host.invalidate()
            }
        }
        return true
    }

    private fun handleTap(event: MotionEvent) {
        val pressedEntry = support.pressedEntry
        val pressedFolder = support.pressedFolder
        val longPressFired = support.longPressFired
        support.clearPresses()
        host.invalidate()

        if (longPressFired) return

        when (val releasedOn = itemAt(event.y)) {
            is DrawerItem.AppRow -> {
                if (pressedEntry === releasedOn.entry) {
                    support.hapticTap()
                    host.launchApp(releasedOn.entry)
                }
            }
            is DrawerItem.Folder -> {
                if (pressedFolder == releasedOn.name) host.openFolder(releasedOn.name)
            }
            is DrawerItem.Section -> host.openGrid()
            null -> Unit
        }
    }

    private fun scrubTo(y: Float) {
        if (sections.isEmpty()) return

        val viewport = metrics.listBottom - metrics.listTop
        val spacing = min(theme.dp(STRIP_SPACING_DP), viewport / sections.size)
        val pullNorm = (stripPull / theme.dp(STRIP_PULL_MAX_DP)).coerceIn(0f, 1f)
        val sensitivity = 1f - 0.75f * pullNorm
        val dy = y - scrubY
        scrubY = y

        scrubFloatIndex = (scrubFloatIndex + (dy / spacing) * sensitivity)
            .coerceIn(0f, (sections.size - 1).toFloat())

        val index = scrubFloatIndex.toInt().coerceIn(0, sections.size - 1)
        if (index != scrubIndex) {
            scrubIndex = index
            support.hapticTap()
            animateScrollTo(sections[index].top.coerceIn(0, maxScroll()))
        }
        host.invalidate()
    }

    /** Releases the strip bulge with inertia, then springs it back to the edge. */
    private fun settleStripPull(velocityX: Float) {
        pullAnimator?.cancel()
        val start = stripPull
        val maxPull = theme.dp(STRIP_PULL_MAX_DP)
        if (start <= 0.5f) {
            stripPull = 0f
            host.invalidate()
            return
        }

        val extra = (abs(velocityX) * 0.06f).coerceAtMost(maxPull - start)
        val duration = (360f + abs(velocityX) * 0.05f).toLong().coerceIn(360L, 700L)
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            addUpdateListener {
                val progress = it.animatedValue as Float
                val eased = 1f - (1f - progress) * (1f - progress)
                stripPull = (start * (1f - eased) + extra * sin(PI * progress).toFloat())
                    .coerceIn(0f, maxPull)
                host.invalidate()
            }
        }
        pullAnimator = animator
        animator.start()
    }

    private fun animateScrollTo(target: Int) {
        scrollAnimator?.cancel()
        val clamped = target.coerceIn(0, maxScroll())
        if (clamped == scrollY) return

        val animator = ValueAnimator.ofInt(scrollY, clamped).apply {
            duration = 260L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                scrollY = it.animatedValue as Int
                host.invalidate()
            }
        }
        scrollAnimator = animator
        animator.start()
    }

    fun release() {
        scroller.abortAnimation()
        scrollAnimator?.cancel()
        scrollAnimator = null
        pullAnimator?.cancel()
        pullAnimator = null
        stripPull = 0f
        velocityTracker?.recycle()
        velocityTracker = null
        support.cancelLongPress()
    }
}
