package com.ataik.suilauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Every color, typeface, paint and font metric the launcher draws with. All of
 * them are created once and reused for the lifetime of the view, so the draw
 * path never allocates.
 */
class UiTheme(private val context: Context) {
    private companion object {
        const val MAX_FONT_RATIO = 1.3f
    }

    private val res = context.resources

    val locale: Locale = res.configuration.locales.let {
        if (it.isEmpty) Locale.getDefault() else it[0]
    }
    val density: Float = res.displayMetrics.density

    /** System font scale before the launcher's fixed-layout cap is applied. */
    private val rawFontRatio: Float = res.configuration.fontScale

    /** Accessibility font scale, capped so the fixed-dp canvas layout stays intact. */
    private val fontRatio: Float = rawFontRatio.coerceIn(1f, MAX_FONT_RATIO)
    val gridColumns: Int = if (rawFontRatio > MAX_FONT_RATIO) 5 else 4

    val paper: Int = context.getColor(R.color.paper)
    val ink: Int = context.getColor(R.color.ink)
    val accentAlt: Int = context.getColor(R.color.accent_alt)
    var accent: Int = if (Prefs.accent(context) == 1) accentAlt else context.getColor(R.color.accent)
        private set

    val ink60: Int = withAlpha(ink, 0.60f)
    val ink12: Int = withAlpha(ink, 0.12f)
    val ink55: Int = withAlpha(ink, 0.055f)

    var wallpaperOn: Boolean = Prefs.wallpaper(context)
        private set

    val displayTypeface: Typeface = res.getFont(R.font.cantarell_bold)
    val monoTypeface: Typeface = res.getFont(R.font.jbmono_regular)
    val monoMediumTypeface: Typeface = res.getFont(R.font.jbmono_medium)

    /** Original text sizes, so fitting one label cannot shrink the next one. */
    private val baseTextSizes = HashMap<TextPaint, Float>()
    private class Fit(val text: String, val maxWidth: Float, val size: Float)
    private val fits = HashMap<TextPaint, Fit>()

    val paperPaint: Paint = fillPaint(paper)
    val accentPaint: Paint = fillPaint(accent)
    val hairlinePaint: Paint = fillPaint(ink12)
    val gridPaint: Paint = fillPaint(ink55)
    val scrimPaint: Paint = fillPaint(withAlpha(Color.BLACK, 0.42f))

    val headerPaint: TextPaint = textPaint(displayTypeface, sp(36f), ink)
    val labelPaint: TextPaint = textPaint(displayTypeface, sp(17f), ink)
    val pinPaint: TextPaint = textPaint(displayTypeface, sp(16f), ink)
    val homeAppsPaint: TextPaint = textPaint(displayTypeface, sp(22f), ink)
    val gridTitlePaint: TextPaint = textPaint(displayTypeface, sp(30f), ink)
    val gridLetterPaint: TextPaint = textPaint(displayTypeface, sp(26f), ink)
    val sheetTitlePaint: TextPaint = textPaint(displayTypeface, sp(21f), ink)
    val clockPaint: TextPaint = textPaint(monoMediumTypeface, sp(64f), ink)
    val datePaint: TextPaint = textPaint(monoTypeface, sp(10f), ink60)
    val monoPaint: TextPaint = textPaint(monoTypeface, sp(10f), ink60)
    val monoSmallPaint: TextPaint = textPaint(monoTypeface, sp(9f), ink60)
    val sectionPaint: TextPaint = textPaint(monoMediumTypeface, sp(11f), ink60)
    val brandPaint: TextPaint = textPaint(monoTypeface, sp(10f), ink)
    val searchPaint: TextPaint = textPaint(monoTypeface, sp(12f), ink60)
    val searchInkPaint: TextPaint = textPaint(monoTypeface, sp(12f), ink)
    val stripPaint: TextPaint = textPaint(monoMediumTypeface, sp(12f), ink60)
    val aboutNamePaint: TextPaint = textPaint(displayTypeface, sp(21f), ink)

    val headerFm: Paint.FontMetrics = headerPaint.fontMetrics
    val labelFm: Paint.FontMetrics = labelPaint.fontMetrics
    val pinFm: Paint.FontMetrics = pinPaint.fontMetrics
    val homeAppsFm: Paint.FontMetrics = homeAppsPaint.fontMetrics
    val gridTitleFm: Paint.FontMetrics = gridTitlePaint.fontMetrics
    val gridLetterFm: Paint.FontMetrics = gridLetterPaint.fontMetrics
    val sheetTitleFm: Paint.FontMetrics = sheetTitlePaint.fontMetrics
    val dateFm: Paint.FontMetrics = datePaint.fontMetrics
    val monoFm: Paint.FontMetrics = monoPaint.fontMetrics
    val monoSmallFm: Paint.FontMetrics = monoSmallPaint.fontMetrics
    val sectionFm: Paint.FontMetrics = sectionPaint.fontMetrics
    val stripFm: Paint.FontMetrics = stripPaint.fontMetrics
    val aboutNameFm: Paint.FontMetrics = aboutNamePaint.fontMetrics
    val brandFm: Paint.FontMetrics = brandPaint.fontMetrics
    val searchFm: Paint.FontMetrics = searchPaint.fontMetrics

    /** Global opacity multiplier applied by [tint] during flip transitions. */
    var contentAlpha: Float = 1f

    private val iconDest = RectF()
    private val turnMatrix = Matrix()
    private val tiltValues = FloatArray(9)

    init {
        brandPaint.letterSpacing = 0.06f
        sectionPaint.letterSpacing = 0.06f
        monoPaint.letterSpacing = 0.04f
        monoSmallPaint.letterSpacing = 0.04f
        datePaint.letterSpacing = 0.04f
        searchPaint.letterSpacing = 0.08f
        searchInkPaint.letterSpacing = 0.02f
    }

    fun setAccent(value: Int) {
        accent = if (value == 1) accentAlt else context.getColor(R.color.accent)
        accentPaint.color = accent
    }

    fun setWallpaper(enabled: Boolean) {
        wallpaperOn = enabled
    }

    fun tint(paint: Paint, color: Int) {
        paint.color = color
        paint.alpha = (Color.alpha(color) * contentAlpha).toInt().coerceIn(0, 255)
    }

    fun dp(value: Float): Float = value * density

    fun sp(value: Float): Float = value * density * fontRatio

    /** Fits [text] into [maxWidth] by shrinking [paint], cached per paint. */
    fun fit(paint: TextPaint, text: String, maxWidth: Float): Float {
        val cached = fits[paint]
        val size = if (cached != null && cached.text == text && cached.maxWidth == maxWidth) {
            cached.size
        } else {
            fitUncached(paint, text, maxWidth).also { size ->
                fits[paint] = Fit(text, maxWidth, size)
            }
        }
        paint.textSize = size
        return size
    }

    /**
     * Overrides the size that [fit] starts from. Used by layout code that
     * intentionally scales a shared paint (currently only the clock).
     */
    fun setBaseTextSize(paint: TextPaint, size: Float) {
        baseTextSizes[paint] = size
        fits.remove(paint)
        paint.textSize = size
    }

    /** Measures [text] at the paint's configured size, not its last fitted size. */
    fun measureAtBase(paint: TextPaint, text: String): Float {
        val previous = paint.textSize
        paint.textSize = baseTextSize(paint)
        val width = paint.measureText(text)
        paint.textSize = previous
        return width
    }

    /** Ellipsizes [text] without inheriting a previous row's fitted size. */
    fun ellipsize(paint: TextPaint, text: String, maxWidth: Float): String {
        val previous = paint.textSize
        paint.textSize = baseTextSize(paint)
        val fitted = TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END)
        paint.textSize = previous
        return fitted.toString()
    }

    private fun fitUncached(paint: TextPaint, text: String, maxWidth: Float): Float {
        val base = baseTextSize(paint)
        if (maxWidth <= 0f) return base

        var size = base
        val minimum = base * 0.5f
        paint.textSize = size
        while (size > minimum && paint.measureText(text) > maxWidth) {
            size *= 0.94f
            paint.textSize = size
        }
        return size
    }

    private fun baseTextSize(paint: TextPaint): Float = baseTextSizes[paint] ?: paint.textSize

    fun withAlpha(color: Int, factor: Float): Int {
        val alpha = (Color.alpha(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    fun sinDegrees(degrees: Float): Float = sin(degrees * PI / 180.0).toFloat()

    /** Fills the whole canvas with paper at [alpha] (times [contentAlpha]). */
    fun drawPaper(canvas: Canvas, width: Int, height: Int, alpha: Float = 1f) {
        paperPaint.color = paper
        paperPaint.alpha = (Color.alpha(paper) * alpha * contentAlpha).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paperPaint)
    }

    /** The underlined search field shared by the drawer and search panes. */
    fun drawSearchField(
        canvas: Canvas,
        top: Float,
        margin: Float,
        width: Int,
        height: Float,
        active: Boolean,
        query: String,
        hint: String,
    ) {
        val color = if (active && query.isNotEmpty()) searchInkPaint else searchPaint
        tint(color, if (active && query.isNotEmpty()) ink else ink60)
        val textX = margin + dp(18f)
        val text = if (active) query else hint
        val baseline = top + height / 2f - (searchFm.ascent + searchFm.descent) / 2f
        tint(accentPaint, accent)
        val markerSize = dp(7f)
        canvas.drawRect(
            margin,
            top + height / 2f - markerSize / 2f,
            margin + markerSize,
            top + height / 2f + markerSize / 2f,
            accentPaint,
        )
        fit(color, text.ifEmpty { hint }, width - margin - textX)
        canvas.drawText(text.ifEmpty { hint }, textX, baseline, color)
        if (active && query.isNotEmpty()) {
            val queryWidth = color.measureText(query)
            tint(accentPaint, accent)
            canvas.drawRect(
                textX + queryWidth + dp(3f),
                top + height / 2f - dp(8f),
                textX + queryWidth + dp(5f),
                top + height / 2f + dp(8f),
                accentPaint,
            )
        }
        tint(hairlinePaint, ink12)
        canvas.drawRect(margin, top + height - 1f, width - margin, top + height, hairlinePaint)
    }

    /** A single 56dp app row with hairline, icon slot and ellipsized label. */
    fun drawSimpleRow(
        canvas: Canvas,
        entry: AppEntry,
        top: Float,
        height: Float,
        pressed: Boolean,
        longPressFired: Boolean,
        icon: Bitmap?,
        width: Int,
        margin: Float,
        slotWidth: Float,
        square: Float,
        labelGap: Float,
    ) {
        val bottom = top + height
        if (pressed && !longPressFired) {
            tint(accentPaint, accent)
            canvas.drawRect(0f, top, width.toFloat(), bottom, accentPaint)
        }
        tint(hairlinePaint, ink12)
        canvas.drawRect(margin, bottom - 1f, width - margin, bottom, hairlinePaint)

        val slotX = margin + (slotWidth - square) / 2f
        val squareY = top + (height - square) / 2f
        if (icon != null) {
            val iconSize = dp(34f)
            iconDest.set(
                margin,
                top + (height - iconSize) / 2f,
                margin + iconSize,
                top + (height + iconSize) / 2f,
            )
            canvas.drawBitmap(icon, null, iconDest, null)
        } else {
            tint(accentPaint, if (pressed && !longPressFired) paper else accent)
            canvas.drawRect(slotX, squareY, slotX + square, squareY + square, accentPaint)
        }

        val baseline = top + height / 2f - (labelFm.ascent + labelFm.descent) / 2f
        val labelX = margin + slotWidth + labelGap
        fitRowLabel(entry.display, labelX, width, margin)
        tint(labelPaint, if (pressed) paper else ink)
        canvas.drawText(entry.display, labelX, baseline, labelPaint)
    }

    /** Keeps a row label at its base size even after another row fitted it. */
    private fun fitRowLabel(text: String, labelX: Float, width: Int, margin: Float) {
        fit(labelPaint, text, width - margin - labelX)
    }

    /**
     * Perspective rotation around an arbitrary vertical hinge. A large [depth]
     * keeps the homogeneous w term away from zero at +/-90 degrees.
     */
    fun concatTilt(
        canvas: Canvas,
        pivotX: Float,
        pivotY: Float,
        degreesX: Float,
        degreesY: Float,
        depth: Float,
    ) {
        val rx = (degreesX * PI / 180.0).toFloat()
        val ry = (degreesY * PI / 180.0).toFloat()
        val cx = cos(rx)
        val sx = sin(rx)
        val cy = cos(ry)
        val sy = sin(ry)
        tiltValues[0] = cy
        tiltValues[1] = 0f
        tiltValues[2] = 0f
        tiltValues[3] = sx * sy
        tiltValues[4] = cx
        tiltValues[5] = 0f
        tiltValues[6] = cx * sy / depth
        tiltValues[7] = -sx / depth
        tiltValues[8] = 1f
        turnMatrix.setValues(tiltValues)
        turnMatrix.preTranslate(-pivotX, -pivotY)
        turnMatrix.postTranslate(pivotX, pivotY)
        canvas.concat(turnMatrix)
    }

    private fun fillPaint(color: Int): Paint = Paint().apply {
        this.color = color
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    private fun textPaint(typeface: Typeface, size: Float, color: Int): TextPaint = TextPaint().apply {
        this.typeface = typeface
        textSize = size
        this.color = color
        isAntiAlias = true
        isSubpixelText = true
    }.also { baseTextSizes[it] = size }
}
