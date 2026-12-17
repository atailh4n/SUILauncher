package com.ataik.suilauncher

import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import kotlin.math.abs

/** Wallpaper toggle, theme mode, render mode, accent selector, about block and the swipe-back gesture. */
class SettingsPane(
    private val support: PaneSupport,
    drawable: Drawable?,
) {
    private val theme = support.theme
    private val metrics = support.metrics
    private val host = support.host
    private val strings = support.strings
    private val aboutIcon: Drawable? = drawable

    /** 0..1 progress: 1 fully shown, 0 back on home. */
    var slide = 1f
        private set

    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var animationPickerOpen = false

    fun syncSlide(value: Float) {
        slide = value
        if (value < 0.999f) animationPickerOpen = false
    }

    fun draw(canvas: Canvas) {
        theme.drawPaper(canvas, metrics.width, metrics.height)
        val dp = theme::dp

        val barTop = metrics.topInset + dp(24f)
        val barBottom = barTop + dp(6f)
        theme.tint(theme.accentPaint, theme.accent)
        canvas.drawRect(metrics.margin, barTop, metrics.margin + dp(26f), barBottom, theme.accentPaint)
        theme.tint(theme.headerPaint, theme.ink)
        val titleBaseline = barBottom + dp(10f) - theme.headerFm.ascent
        metrics.drawText(canvas, strings.settingsTitle, metrics.margin, titleBaseline, theme.headerPaint, metrics.width - metrics.margin * 2f)

        drawWallpaperRow(canvas)
        drawThemeRow(canvas)
        drawRenderRow(canvas)
        drawAnimationRow(canvas)

        theme.tint(theme.monoPaint, theme.ink60)
        metrics.drawText(canvas, strings.settingsAccent, metrics.margin, metrics.settingsAccentBaseline, theme.monoPaint, metrics.width - metrics.margin * 2f)

        val selectedAccent = Prefs.accent(support.context)
        drawAccentRow(
            canvas,
            metrics.settingsRedTop,
            support.context.getColor(R.color.accent),
            strings.settingsRed,
            active = selectedAccent == 0,
        )
        drawAccentRow(
            canvas,
            metrics.settingsOrangeTop,
            theme.accentAlt,
            strings.settingsOrange,
            active = selectedAccent == 1,
        )

        drawAbout(canvas)

        if (animationPickerOpen) drawAnimationPicker(canvas)
    }

    private fun drawWallpaperRow(canvas: Canvas) {
        val dp = theme::dp
        val margin = metrics.margin
        val width = metrics.width
        val center = metrics.settingsWallpaperTop + dp(32f)
        theme.tint(theme.brandPaint, theme.ink)
        metrics.drawText(canvas, strings.settingsWallpaper, margin, center - (theme.brandFm.ascent + theme.brandFm.descent) / 2f, theme.brandPaint, width - margin * 2f)
        val stateX = margin + theme.brandPaint.measureText(strings.settingsWallpaper) + dp(18f)
        theme.tint(theme.monoPaint, if (theme.wallpaperOn) theme.ink else theme.ink60)
        metrics.drawText(
            canvas,
            if (theme.wallpaperOn) strings.wallpaperSystem else strings.wallpaperPaper,
            stateX,
            center - (theme.monoFm.ascent + theme.monoFm.descent) / 2f,
            theme.monoPaint,
            width - margin - stateX - dp(16f),
        )

        val marker = dp(12f)
        val markerLeft = width - margin - marker
        if (theme.wallpaperOn) {
            theme.tint(theme.accentPaint, theme.accent)
            canvas.drawRect(markerLeft, center - marker / 2f, markerLeft + marker, center + marker / 2f, theme.accentPaint)
        } else {
            theme.tint(theme.hairlinePaint, theme.ink12)
            canvas.drawRect(markerLeft, center - marker / 2f, markerLeft + marker, center + marker / 2f, theme.hairlinePaint)
        }

        theme.tint(theme.hairlinePaint, theme.ink12)
        canvas.drawRect(margin, metrics.settingsWallpaperTop + dp(64f), width - margin, metrics.settingsWallpaperTop + dp(64f) + 1f, theme.hairlinePaint)
    }

    private fun drawThemeRow(canvas: Canvas) {
        val margin = metrics.margin
        val width = metrics.width
        theme.tint(theme.brandPaint, theme.ink)
        metrics.drawText(canvas, strings.settingsTheme, margin, metrics.settingsThemeLabelBaseline, theme.brandPaint, width - margin * 2f)

        val selected = Prefs.themeMode(support.context)
        drawChoiceButton(canvas, metrics.settingsThemeSystemHit, strings.settingsThemeSystem, selected == 0)
        drawChoiceButton(canvas, metrics.settingsThemeDarkHit, strings.settingsThemeDark, selected == 1)
        drawChoiceButton(canvas, metrics.settingsThemeLightHit, strings.settingsThemeLight, selected == 2)
    }

    private fun drawRenderRow(canvas: Canvas) {
        val margin = metrics.margin
        val width = metrics.width
        theme.tint(theme.brandPaint, theme.ink)
        metrics.drawText(canvas, strings.settingsRendering, margin, metrics.settingsRenderLabelBaseline, theme.brandPaint, width - margin * 2f)

        val selected = Prefs.renderMode(support.context)
        drawChoiceButton(canvas, metrics.settingsRenderAutoHit, strings.settingsRenderingAuto, selected == 0)
        drawChoiceButton(canvas, metrics.settingsRenderHardwareHit, strings.settingsRenderingHardware, selected == 1)
        drawChoiceButton(canvas, metrics.settingsRenderSoftwareHit, strings.settingsRenderingSoftware, selected == 2)
    }

    private fun drawAnimationRow(canvas: Canvas) {
        val dp = theme::dp
        val margin = metrics.margin
        theme.tint(theme.brandPaint, theme.ink)
        metrics.drawText(canvas, strings.settingsAnimation, margin, metrics.settingsAnimationLabelBaseline, theme.brandPaint, metrics.width - margin * 2f)

        val rect = metrics.settingsAnimationHit
        drawButtonFrame(canvas, rect, active = false)
        theme.tint(theme.monoPaint, theme.ink)
        val label = animationLabel(Prefs.animationMode(support.context))
        theme.fit(theme.monoPaint, label, rect.width() - dp(16f))
        val baseline = rect.top + rect.height() / 2f - (theme.monoFm.ascent + theme.monoFm.descent) / 2f
        val textX = rect.left + (rect.width() - theme.monoPaint.measureText(label)) / 2f
        canvas.drawText(label, textX, baseline, theme.monoPaint)
    }

    private fun animationLabel(mode: Int): String = when (mode) {
        1 -> strings.settingsAnimationNone
        2 -> strings.settingsAnimationFade
        else -> strings.settingsAnimationWindmill
    }

    private fun drawChoiceButton(canvas: Canvas, rect: RectF, label: String, active: Boolean) {
        val dp = theme::dp
        drawButtonFrame(canvas, rect, active)

        theme.tint(theme.monoPaint, if (active) theme.accent else theme.ink)
        theme.fit(theme.monoPaint, label, rect.width() - dp(8f))
        val baseline = rect.top + rect.height() / 2f - (theme.monoFm.ascent + theme.monoFm.descent) / 2f
        val textX = rect.left + (rect.width() - theme.monoPaint.measureText(label)) / 2f
        canvas.drawText(label, textX, baseline, theme.monoPaint)
    }

    /**
     * Button background follows the paper, the frame is ink when idle and the
     * accent when selected - so it reads as contrast in both themes.
     */
    private fun drawButtonFrame(canvas: Canvas, rect: RectF, active: Boolean) {
        val dp = theme::dp
        theme.tint(theme.paperPaint, theme.paper)
        canvas.drawRect(rect, theme.paperPaint)

        theme.accentPaint.style = android.graphics.Paint.Style.STROKE
        theme.accentPaint.strokeWidth = dp(2f)
        theme.tint(theme.accentPaint, if (active) theme.accent else theme.ink)
        canvas.drawRect(rect, theme.accentPaint)
        theme.accentPaint.style = android.graphics.Paint.Style.FILL
    }

    private fun drawAnimationPicker(canvas: Canvas) {
        val dp = theme::dp
        val pad = dp(16f)
        val margin = metrics.margin

        theme.scrimPaint.color = android.graphics.Color.BLACK
        theme.scrimPaint.alpha = (255 * 0.42f).toInt()
        canvas.drawRect(0f, 0f, metrics.width.toFloat(), metrics.height.toFloat(), theme.scrimPaint)

        val panel = metrics.animationPanel
        theme.tint(theme.paperPaint, theme.paper)
        canvas.drawRect(panel, theme.paperPaint)
        theme.tint(theme.accentPaint, theme.accent)
        canvas.drawRect(panel.left + margin, panel.top, panel.right - margin, panel.top + dp(2f), theme.accentPaint)

        theme.tint(theme.monoPaint, theme.ink60)
        metrics.drawText(
            canvas,
            strings.settingsAnimation,
            panel.left + pad,
            panel.top + dp(36f),
            theme.monoPaint,
            panel.width() - pad * 2f,
        )

        val selected = Prefs.animationMode(support.context)
        for (index in 0 until 3) {
            val rect = metrics.animationOptionHits[index]
            theme.tint(theme.hairlinePaint, theme.ink12)
            canvas.drawRect(rect.left + pad, rect.bottom - 1f, rect.right - pad, rect.bottom, theme.hairlinePaint)

            theme.tint(theme.labelPaint, if (index == selected) theme.accent else theme.ink)
            val baseline = rect.top + rect.height() / 2f - (theme.labelFm.ascent + theme.labelFm.descent) / 2f
            metrics.drawText(canvas, animationLabel(index), rect.left + pad, baseline, theme.labelPaint, rect.width() - pad * 2f)
            if (index == selected) {
                theme.tint(theme.accentPaint, theme.accent)
                canvas.drawRect(
                    rect.right - pad - dp(10f),
                    rect.centerY() - dp(5f),
                    rect.right - pad,
                    rect.centerY() + dp(5f),
                    theme.accentPaint,
                )
            }
        }
    }

    private fun drawAccentRow(canvas: Canvas, top: Float, color: Int, label: String, active: Boolean) {
        val dp = theme::dp
        val margin = metrics.margin
        val width = metrics.width
        val center = top + dp(28f)
        theme.tint(theme.accentPaint, color)
        canvas.drawRect(margin, center - dp(6.5f), margin + dp(13f), center + dp(6.5f), theme.accentPaint)
        theme.tint(theme.labelPaint, if (active) theme.ink else theme.ink60)
        val baseline = center - (theme.labelFm.ascent + theme.labelFm.descent) / 2f
        val textX = margin + dp(23f)
        metrics.drawText(canvas, label, textX, baseline, theme.labelPaint, width - margin - textX)
        if (active) {
            theme.tint(theme.accentPaint, theme.accent)
            canvas.drawRect(
                textX,
                baseline + theme.labelFm.descent + dp(4f),
                textX + theme.labelPaint.measureText(label),
                baseline + theme.labelFm.descent + dp(6f),
                theme.accentPaint,
            )
        }
        theme.tint(theme.hairlinePaint, theme.ink12)
        canvas.drawRect(margin, top + dp(56f), width - margin, top + dp(56f) + 1f, theme.hairlinePaint)
    }

    private fun drawAbout(canvas: Canvas) {
        val dp = theme::dp
        val margin = metrics.margin
        theme.tint(theme.monoPaint, theme.ink60)
        val labelBaseline = metrics.settingsAboutTop - theme.monoFm.ascent
        metrics.drawText(canvas, strings.aboutTitle, margin, labelBaseline, theme.monoPaint, metrics.width - margin * 2f)

        val top = labelBaseline + theme.monoFm.descent + dp(18f)
        val iconSize = dp(56f)
        aboutIcon?.let { icon ->
            icon.setBounds(
                margin.toInt(),
                top.toInt(),
                (margin + iconSize).toInt(),
                (top + iconSize).toInt(),
            )
            icon.draw(canvas)
        }
        val textX = margin + iconSize + dp(18f)
        val centerY = top + iconSize / 2f
        val nameCenter = centerY - dp(15f)
        val versionCenter = centerY + dp(7f)
        val taglineCenter = centerY + dp(26f)

        theme.tint(theme.aboutNamePaint, theme.ink)
        metrics.drawText(
            canvas,
            strings.appName,
            textX,
            nameCenter - (theme.aboutNameFm.ascent + theme.aboutNameFm.descent) / 2f,
            theme.aboutNamePaint,
            metrics.width - margin - textX,
        )
        theme.tint(theme.monoPaint, theme.ink60)
        metrics.drawText(
            canvas,
            strings.version(BuildConfig.VERSION_NAME),
            textX,
            versionCenter - (theme.monoFm.ascent + theme.monoFm.descent) / 2f,
            theme.monoPaint,
            metrics.width - margin - textX,
        )
        theme.tint(theme.monoSmallPaint, theme.ink60)
        metrics.drawText(
            canvas,
            strings.aboutTagline,
            textX,
            taglineCenter - (theme.monoSmallFm.ascent + theme.monoSmallFm.descent) / 2f,
            theme.monoSmallPaint,
            metrics.width - margin - textX,
        )
    }

    @Suppress("SameReturnValue")
    fun onTouch(event: MotionEvent): Boolean {
        if (animationPickerOpen) return onAnimationPickerTouch(event)
        val width = metrics.width
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (abs(dx) > support.touchSlop && abs(dx) > abs(dy) * 1.2f && dx < 0f) {
                        dragging = true
                    }
                }
                if (dragging) {
                    slide = (1f + (event.x - downX) / width).coerceIn(0f, 1f)
                    host.dragSettings(slide)
                    host.invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    dragging = false
                    if (slide < 0.7f) host.closeToHome() else host.openSettings()
                    return true
                }
                when {
                    metrics.headerHit.contains(event.x, event.y) -> host.closeToHome()
                    metrics.settingsWallpaperHit.contains(event.x, event.y) -> {
                        val enabled = !theme.wallpaperOn
                        Prefs.setWallpaper(support.context, enabled)
                        host.setWallpaperMode(enabled)
                    }
                    metrics.settingsThemeSystemHit.contains(event.x, event.y) && Prefs.themeMode(support.context) != 0 -> {
                        Prefs.setThemeMode(support.context, 0)
                        host.setThemeMode(0)
                    }
                    metrics.settingsThemeDarkHit.contains(event.x, event.y) && Prefs.themeMode(support.context) != 1 -> {
                        Prefs.setThemeMode(support.context, 1)
                        host.setThemeMode(1)
                    }
                    metrics.settingsThemeLightHit.contains(event.x, event.y) && Prefs.themeMode(support.context) != 2 -> {
                        Prefs.setThemeMode(support.context, 2)
                        host.setThemeMode(2)
                    }
                    metrics.settingsRenderAutoHit.contains(event.x, event.y) && Prefs.renderMode(support.context) != 0 -> {
                        Prefs.setRenderMode(support.context, 0)
                        host.setRenderMode(0)
                    }
                    metrics.settingsRenderHardwareHit.contains(event.x, event.y) && Prefs.renderMode(support.context) != 1 -> {
                        Prefs.setRenderMode(support.context, 1)
                        host.setRenderMode(1)
                    }
                    metrics.settingsRenderSoftwareHit.contains(event.x, event.y) && Prefs.renderMode(support.context) != 2 -> {
                        Prefs.setRenderMode(support.context, 2)
                        host.setRenderMode(2)
                    }
                    metrics.settingsAnimationHit.contains(event.x, event.y) -> {
                        animationPickerOpen = true
                        host.invalidate()
                    }
                    metrics.settingsRedHit.contains(event.x, event.y) &&
                        Prefs.accent(support.context) != 0 -> {
                        Prefs.setAccent(support.context, 0)
                        host.setAccentMode(0)
                    }
                    metrics.settingsOrangeHit.contains(event.x, event.y) &&
                        Prefs.accent(support.context) != 1 -> {
                        Prefs.setAccent(support.context, 1)
                        host.setAccentMode(1)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    host.openSettings()
                }
            }
        }
        return true
    }

    /** The animation chooser is modal: every event stays inside it. */
    private fun onAnimationPickerTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_UP -> {
                var chosen = -1
                for (index in 0 until 3) {
                    if (metrics.animationOptionHits[index].contains(event.x, event.y)) chosen = index
                }
                if (chosen >= 0) {
                    Prefs.setAnimationMode(support.context, chosen)
                    host.setAnimationMode(chosen)
                    animationPickerOpen = false
                } else if (!metrics.animationPanel.contains(event.x, event.y)) {
                    animationPickerOpen = false
                }
                host.invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                animationPickerOpen = false
                host.invalidate()
            }
        }
        return true
    }
}
