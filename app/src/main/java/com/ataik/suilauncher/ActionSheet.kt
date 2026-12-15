package com.ataik.suilauncher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.pm.ApplicationInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator

/** The operation represented by a row in the contextual sheet. */
private enum class SheetActionKind {
    PIN,
    UNPIN,
    MOVE_TO_FOLDER,
    NEW_FOLDER,
    REMOVE_FROM_FOLDER,
    RENAME_FOLDER,
    DELETE_FOLDER,
    APP_INFO,
    UNINSTALL,
}

private class SheetAction(
    val kind: SheetActionKind,
    val label: String,
    /** Folder name for [SheetActionKind.MOVE_TO_FOLDER]. */
    val target: String? = null,
)

/**
 * The bottom contextual menu for an app, a folder, or the move-to-folder
 * picker. Owns its scrim, tilt-in animation and all hit-testing.
 */
@Suppress("SameParameterValue", "SameParameterValue")
class ActionSheet(
    private val support: PaneSupport,
    private val sheetIconSize: Int,
    private val onAppInfo: (AppEntry) -> Unit,
    private val onUninstall: (AppEntry) -> Unit,
    private val onDataChanged: () -> Unit,
) {
    private val theme = support.theme
    private val metrics = support.metrics
    private val host = support.host
    private val strings = support.strings

    var sheetEntry: AppEntry? = null
        private set
    var sheetFolder: String? = null
        private set
    var pickerEntry: AppEntry? = null
        private set

    var slide = 1f
        private set
    var animating = false
        private set

    private var actions: List<SheetAction> = emptyList()
    private var rects: List<RectF> = emptyList()
    private var panelTop = 0f
    private var panelHeight = 0f
    private var headerHeight = 0f
    private var pressed = -1
    private var animator: ValueAnimator? = null

    fun hasSheet(): Boolean =
        sheetEntry != null || sheetFolder != null || pickerEntry != null

    /** Recomputes the panel geometry after a size or inset change. */
    fun onMetricsChanged() {
        if (hasSheet()) layout()
    }

    fun openEntry(entry: AppEntry) {
        if (animating) return
        support.view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        support.clearPresses()
        sheetEntry = entry
        sheetFolder = null
        pickerEntry = null
        build()
        animateIn()
        support.iconLoader.request(entry.component, sheetIconSize)
        host.invalidate()
    }

    fun openFolder(folder: String) {
        if (animating) return
        support.view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        support.clearPresses()
        sheetEntry = null
        sheetFolder = folder
        pickerEntry = null
        build()
        animateIn()
        host.invalidate()
    }

    /** Switches the open app sheet into the "move to folder" picker. */
    private fun openPicker(entry: AppEntry) {
        pickerEntry = entry
        sheetEntry = null
        sheetFolder = null
        build()
        host.invalidate()
    }

    private fun build() {
        val context = support.context
        val app = pickerEntry ?: sheetEntry
        val folder = sheetFolder
        val list = ArrayList<SheetAction>(8)

        when {
            pickerEntry != null && app != null -> {
                list += SheetAction(SheetActionKind.NEW_FOLDER, strings.actionNewFolder)
                for (name in Prefs.folders(context).keys) {
                    list += SheetAction(
                        kind = SheetActionKind.MOVE_TO_FOLDER,
                        label = strings.actionPickFolder,
                        target = name,
                    )
                }
                if (Prefs.folderOf(context, app.component) != null) {
                    list += SheetAction(
                        SheetActionKind.REMOVE_FROM_FOLDER,
                        strings.actionRemoveFolder,
                    )
                }
            }

            app != null -> {
                val isPinned = Prefs.isPinned(context, app.component)
                list += SheetAction(
                    kind = if (isPinned) SheetActionKind.UNPIN else SheetActionKind.PIN,
                    label = if (isPinned) strings.actionUnpin else strings.actionPin,
                )
                list += SheetAction(SheetActionKind.MOVE_TO_FOLDER, strings.actionFolder)
                if (Prefs.folderOf(context, app.component) != null) {
                    list += SheetAction(
                        SheetActionKind.REMOVE_FROM_FOLDER,
                        strings.actionRemoveFolder,
                    )
                }
                list += SheetAction(SheetActionKind.APP_INFO, strings.actionAppInfo)
                if (isUninstallable(app)) {
                    list += SheetAction(SheetActionKind.UNINSTALL, strings.actionUninstall)
                }
            }

            folder != null -> {
                list += SheetAction(SheetActionKind.RENAME_FOLDER, strings.actionRenameFolder)
                list += SheetAction(SheetActionKind.DELETE_FOLDER, strings.actionDeleteFolder)
            }
        }

        actions = list
        layout()
    }

    private fun isUninstallable(entry: AppEntry): Boolean {
        return try {
            val info = support.context.packageManager
                .getApplicationInfo(entry.component.packageName, 0)
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            !isSystem || isUpdatedSystem
        } catch (_: Exception) {
            false
        }
    }

    private fun layout() {
        val dp = theme::dp
        val barBottom = metrics.height - metrics.bottomInset
        headerHeight = when {
            pickerEntry != null -> dp(78f)
            sheetEntry != null -> dp(104f)
            else -> dp(78f)
        }
        panelHeight = headerHeight + actions.size * metrics.sheetRowHeight + dp(16f)
        panelTop = barBottom - panelHeight
        rects = List(actions.size) { index ->
            val top = panelTop + headerHeight + index * metrics.sheetRowHeight
            RectF(metrics.margin, top, metrics.width - metrics.margin, top + metrics.sheetRowHeight)
        }
    }

    private fun animateIn() {
        slide = 0f
        animateTo(1f)
    }

    @Suppress("SameParameterValue")
    private fun animateTo(target: Float) {
        animating = true
        animator?.cancel()
        val value = ValueAnimator.ofFloat(slide, target).apply {
            duration = 220L
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener {
                slide = it.animatedValue as Float
                host.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    slide = target
                    animating = false
                    animator = null
                    host.invalidate()
                }
            })
        }
        animator = value
        value.start()
    }

    fun close() {
        if (!hasSheet()) return
        pressed = -1
        animating = true
        animator?.cancel()

        val value = ValueAnimator.ofFloat(slide, 0f).apply {
            duration = 180L
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener {
                slide = it.animatedValue as Float
                host.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    sheetEntry = null
                    sheetFolder = null
                    pickerEntry = null
                    actions = emptyList()
                    rects = emptyList()
                    slide = 1f
                    animating = false
                    animator = null
                    host.invalidate()
                }
            })
        }
        animator = value
        value.start()
    }

    private fun performAction(action: SheetAction) {
        val context = support.context
        val app = pickerEntry ?: sheetEntry
        val folder = sheetFolder

        when (action.kind) {
            SheetActionKind.PIN, SheetActionKind.UNPIN -> {
                app?.let { Prefs.togglePin(context, it.component) }
                onDataChanged()
                close()
            }
            SheetActionKind.MOVE_TO_FOLDER -> {
                if (pickerEntry == null && app != null) {
                    openPicker(app)
                } else if (app != null && action.target != null) {
                    Prefs.moveToFolder(context, app.component, action.target)
                    onDataChanged()
                    close()
                }
            }
            SheetActionKind.NEW_FOLDER -> {
                app?.let { Prefs.createFolder(context, it.component) }
                onDataChanged()
                close()
            }
            SheetActionKind.REMOVE_FROM_FOLDER -> {
                app?.let { Prefs.removeFromFolder(context, it.component) }
                onDataChanged()
                close()
            }
            SheetActionKind.APP_INFO -> {
                close()
                app?.let(onAppInfo)
            }
            SheetActionKind.UNINSTALL -> {
                close()
                app?.let(onUninstall)
            }
            SheetActionKind.RENAME_FOLDER -> {
                close()
                folder?.let(host::beginRename)
            }
            SheetActionKind.DELETE_FOLDER -> {
                folder?.let { Prefs.deleteFolder(context, it) }
                onDataChanged()
                close()
            }
        }
    }

    fun draw(canvas: Canvas) {
        val width = metrics.width
        val height = metrics.height
        val offset = (1f - slide) * panelHeight

        theme.scrimPaint.color = Color.BLACK
        theme.scrimPaint.alpha = (255 * 0.42f * slide).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), theme.scrimPaint)

        canvas.save()
        canvas.translate(0f, offset)
        canvas.save()
        theme.concatTilt(canvas, width / 2f, panelTop, -30f * (1f - slide), 0f, width.toFloat())

        theme.tint(theme.paperPaint, theme.paper)
        canvas.drawRect(0f, panelTop, width.toFloat(), height.toFloat(), theme.paperPaint)

        theme.tint(theme.accentPaint, theme.accent)
        canvas.drawRect(
            metrics.margin,
            panelTop,
            width - metrics.margin,
            panelTop + theme.dp(2f),
            theme.accentPaint,
        )

        theme.tint(theme.hairlinePaint, theme.ink12)
        canvas.drawRect(0f, panelTop, 1f, height.toFloat(), theme.hairlinePaint)
        canvas.drawRect(width - 1f, panelTop, width.toFloat(), height.toFloat(), theme.hairlinePaint)

        drawHeader(canvas)
        drawActions(canvas)
        canvas.restore()
        canvas.restore()
    }

    private fun drawHeader(canvas: Canvas) {
        val dp = theme::dp
        val margin = metrics.margin
        val width = metrics.width
        val app = pickerEntry ?: sheetEntry
        val folder = sheetFolder

        if (app != null) {
            val icon = support.cachedIcon(app)
            val iconSize = dp(48f)
            val iconTop = panelTop + dp(20f)
            if (icon != null) {
                support.iconDest.set(margin, iconTop, margin + iconSize, iconTop + iconSize)
                canvas.drawBitmap(icon, null, support.iconDest, null)
            } else {
                theme.tint(theme.accentPaint, theme.accent)
                canvas.drawRect(
                    margin,
                    iconTop + iconSize / 2f - dp(6f),
                    margin + dp(12f),
                    iconTop + iconSize / 2f + dp(6f),
                    theme.accentPaint,
                )
            }

            val nameX = margin + iconSize + dp(16f)
            val nameBaseline =
                panelTop + dp(34f) - (theme.sheetTitleFm.ascent + theme.sheetTitleFm.descent) / 2f
            theme.tint(theme.sheetTitlePaint, theme.ink)
            canvas.drawText(
                theme.ellipsize(theme.sheetTitlePaint, app.label, width - nameX - margin),
                nameX,
                nameBaseline,
                theme.sheetTitlePaint,
            )

            val parentFolder = Prefs.folderOf(support.context, app.component)
            theme.tint(theme.monoSmallPaint, theme.ink60)
            metrics.drawText(
                canvas,
                when {
                    pickerEntry != null -> strings.folderPickTitle
                    parentFolder != null -> parentFolder.uppercase(theme.locale)
                    else -> app.component.packageName
                },
                nameX,
                nameBaseline + dp(24f),
                theme.monoSmallPaint,
                width - nameX - margin,
            )
        } else if (folder != null) {
            theme.tint(theme.sheetTitlePaint, theme.ink)
            val baseline =
                panelTop + dp(34f) - (theme.sheetTitleFm.ascent + theme.sheetTitleFm.descent) / 2f
            metrics.drawText(
                canvas,
                folder,
                margin,
                baseline,
                theme.sheetTitlePaint,
                width - margin * 2f,
            )

            theme.tint(theme.monoSmallPaint, theme.ink60)
            val countLabel = Prefs.folders(support.context)[folder]?.size
                ?.let(strings::folderCount)
                .orEmpty()
            metrics.drawText(
                canvas,
                countLabel,
                margin,
                baseline + dp(24f),
                theme.monoSmallPaint,
                width - margin * 2f,
            )
        }
    }

    private fun drawActions(canvas: Canvas) {
        val width = metrics.width
        val margin = metrics.margin

        actions.forEachIndexed { index, action ->
            val top = panelTop + headerHeight + index * metrics.sheetRowHeight
            if (index == pressed) {
                theme.tint(theme.accentPaint, theme.accent)
                canvas.drawRect(
                    0f,
                    top,
                    width.toFloat(),
                    top + metrics.sheetRowHeight,
                    theme.accentPaint,
                )
            }

            theme.tint(theme.hairlinePaint, theme.ink12)
            canvas.drawRect(
                margin,
                top + metrics.sheetRowHeight - 1f,
                width - margin,
                top + metrics.sheetRowHeight,
                theme.hairlinePaint,
            )

            val baseline =
                top + metrics.sheetRowHeight / 2f - (theme.labelFm.ascent + theme.labelFm.descent) / 2f
            theme.tint(theme.labelPaint, if (index == pressed) theme.paper else theme.ink)
            val label = if (action.kind == SheetActionKind.MOVE_TO_FOLDER && action.target != null) {
                action.target
            } else {
                action.label
            }
            metrics.drawText(canvas, label, margin, baseline, theme.labelPaint, width - margin * 2f)
        }
    }

    @Suppress("SameReturnValue")
    fun onTouch(event: MotionEvent): Boolean {
        val offset = (1f - slide) * panelHeight
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = -1
                if (event.y + offset < panelTop) {
                    close()
                    return true
                }
                for (index in rects.indices) {
                    val rect = rects[index]
                    if (contains(rect, event, offset)) {
                        pressed = index
                        host.invalidate()
                        break
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (pressed >= 0) {
                    val rect = rects[pressed]
                    if (!contains(rect, event, offset)) {
                        pressed = -1
                        host.invalidate()
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                val index = pressed
                pressed = -1
                host.invalidate()
                if (index >= 0 && index < actions.size && contains(rects[index], event, offset)) {
                    performAction(actions[index])
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                pressed = -1
                host.invalidate()
            }
        }
        return true
    }

    private fun contains(rect: RectF, event: MotionEvent, offset: Float): Boolean =
        event.y + offset in rect.top..rect.bottom && event.x in rect.left..rect.right

    fun cancelAnimation() {
        animator?.cancel()
        animator = null
        animating = false
    }
}
