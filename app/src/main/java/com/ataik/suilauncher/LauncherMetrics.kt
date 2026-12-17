package com.ataik.suilauncher

import android.graphics.Canvas
import android.graphics.RectF
import android.text.TextPaint
import kotlin.math.max
import kotlin.math.min

/**
 * All layout coordinates and hitboxes for one window size.
 *
 * Recalculated only on size/inset changes, never during a draw. The fields are
 * grouped by pane so the formulas that produce them stay close together.
 */
class LauncherMetrics(private val theme: UiTheme) {
    var width = 0
        private set
    var height = 0
        private set
    var topInset = 0
    var bottomInset = 0

    // Shared row geometry.
    val margin: Float = theme.dp(24f)
    val rowHeight: Float = theme.dp(56f)
    val sectionHeight: Float = theme.dp(34f)
    val slotWidth: Float = theme.dp(40f)
    val square: Float = theme.dp(12f)
    val labelGap: Float = theme.dp(16f)
    val stripInset: Float = theme.dp(44f)
    val searchHeight: Float = theme.dp(44f)
    val pinRowHeight: Float = theme.dp(46f)
    val sheetRowHeight: Float = theme.dp(52f)

    // Drawer header and list.
    var headerBarTop = 0f
    var headerBarBottom = 0f
    var headerTitleBaseline = 0f
    var headerCountBaseline = 0f
    var searchTop = 0f
    var listTop = 0f
    var listBottom = 0f
    val drawerSearchHit = RectF()
    val headerHit = RectF()

    // Jump grid.
    var gridTop = 0f
    var gridCellWidth = 0f
    var gridCellHeight = 0f

    // Home.
    var homeSearchTop = 0f
    val homeSearchHit = RectF()
    var homeAppsBaseline = 0f
    var homeAppsWidth = 0f
    val homeAppsHit = RectF()
    var clockBarTop = 0f
    var clockBaseline = 0f
    var dateBaseline = 0f
    var pinsTop = 0f
    var footerRuleY = 0f

    // Settings.
    var settingsAccentBaseline = 0f
    var settingsWallpaperTop = 0f
    var settingsThemeLabelBaseline = 0f
    var settingsRenderLabelBaseline = 0f
    var settingsAnimationLabelBaseline = 0f
    var settingsAnimationTop = 0f
    var settingsRedTop = 0f
    var settingsOrangeTop = 0f
    var settingsAboutTop = 0f
    val settingsWallpaperHit = RectF()
    val settingsThemeSystemHit = RectF()
    val settingsThemeDarkHit = RectF()
    val settingsThemeLightHit = RectF()
    val settingsRenderAutoHit = RectF()
    val settingsRenderHardwareHit = RectF()
    val settingsRenderSoftwareHit = RectF()
    val settingsAnimationHit = RectF()
    val settingsRedHit = RectF()
    val settingsOrangeHit = RectF()

    // Animation picker modal.
    val animationPanel = RectF()
    val animationOptionHits = Array(3) { RectF() }

    // Folder.
    var folderListTop = 0f
    val folderHeaderHit = RectF()

    // Search.
    var searchListTop = 0f

    fun update(
        width: Int,
        height: Int,
        topInset: Int,
        bottomInset: Int,
        gridColumns: Int,
        homeAppsText: String,
    ) {
        if (width == 0 || height == 0) return

        this.width = width
        this.height = height
        this.topInset = topInset
        this.bottomInset = bottomInset

        updateDrawer()
        updateHome(homeAppsText)
        updateGrid(gridColumns)
        updateSettings()
        searchListTop = topInset + theme.dp(24f) + theme.dp(48f) + theme.dp(16f)
    }

    private fun updateDrawer() {
        headerBarTop = topInset + theme.dp(24f)
        headerBarBottom = headerBarTop + theme.dp(6f)
        headerTitleBaseline = headerBarBottom + theme.dp(10f) - theme.headerFm.ascent
        headerCountBaseline =
            headerTitleBaseline + theme.headerFm.descent + theme.dp(8f) - theme.monoFm.ascent
        searchTop = headerCountBaseline + theme.monoFm.descent + theme.dp(14f)
        drawerSearchHit.set(margin, searchTop, width - margin, searchTop + searchHeight)
        listTop = searchTop + searchHeight + theme.dp(12f)
        listBottom = height - bottomInset - theme.dp(16f)
        folderListTop = headerCountBaseline + theme.monoFm.descent + theme.dp(16f)

        val headerBottom = headerCountBaseline + theme.monoFm.descent + theme.dp(10f)
        headerHit.set(
            margin - theme.dp(10f),
            headerBarTop - theme.dp(10f),
            width - margin,
            headerBottom,
        )
        folderHeaderHit.set(headerHit)
    }

    private fun updateHome(homeAppsText: String) {
        val brandTop = topInset + theme.dp(24f)
        val brandBaseline =
            brandTop + theme.dp(6.5f) - (theme.brandFm.ascent + theme.brandFm.descent) / 2f
        homeSearchTop = brandBaseline + theme.brandFm.descent + theme.dp(34f)
        homeSearchHit.set(margin, homeSearchTop, width - margin, homeSearchTop + searchHeight)

        clockBarTop = homeSearchTop + searchHeight + theme.dp(26f)
        val clockSize = min(theme.sp(64f), (width - margin * 2f) / 4.9f)
        theme.setBaseTextSize(theme.clockPaint, clockSize)
        val clockFm = theme.clockPaint.fontMetrics
        clockBaseline = clockBarTop + theme.dp(7f) + theme.dp(22f) - clockFm.ascent
        dateBaseline = clockBaseline + clockFm.descent + theme.dp(8f) - theme.dateFm.ascent
        pinsTop = dateBaseline + theme.dateFm.descent + theme.dp(30f)

        footerRuleY = height - bottomInset - theme.dp(58f)
        homeAppsBaseline = footerRuleY - theme.dp(24f)
        homeAppsWidth = theme.measureAtBase(theme.homeAppsPaint, homeAppsText)
        val appsCenter =
            homeAppsBaseline + (theme.homeAppsFm.ascent + theme.homeAppsFm.descent) / 2f
        homeAppsHit.set(
            margin - theme.dp(10f),
            appsCenter - theme.dp(28f),
            margin + theme.dp(23f) + homeAppsWidth + theme.dp(10f),
            appsCenter + theme.dp(28f),
        )
    }

    private fun updateGrid(gridColumns: Int) {
        val gridBarBottom = topInset + theme.dp(30f)
        val gridTitleBaseline = gridBarBottom + theme.dp(10f) - theme.gridTitleFm.ascent
        gridTop = gridTitleBaseline + theme.gridTitleFm.descent + theme.dp(20f)
        gridCellWidth = (width - margin * 2f) / gridColumns

        val letterHeight = theme.gridLetterFm.descent - theme.gridLetterFm.ascent
        val countHeight = theme.monoSmallFm.descent - theme.monoSmallFm.ascent
        gridCellHeight = max(
            theme.dp(64f),
            theme.dp(8f) + letterHeight + theme.dp(4f) + countHeight + theme.dp(8f),
        )
    }

    private fun updateSettings() {
        val barTop = topInset + theme.dp(24f)
        val barBottom = barTop + theme.dp(6f)
        val titleBaseline = barBottom + theme.dp(10f) - theme.headerFm.ascent

        settingsWallpaperTop = titleBaseline + theme.headerFm.descent + theme.dp(24f)
        settingsWallpaperHit.set(
            margin - theme.dp(12f),
            settingsWallpaperTop - theme.dp(8f),
            width - margin + theme.dp(12f),
            settingsWallpaperTop + theme.dp(64f),
        )

        // Theme / rendering / animation selectors: a label, then a button row.
        val buttonWidth = (width - margin * 2f - theme.dp(16f)) / 3f
        val buttonHeight = theme.dp(38f)

        settingsThemeLabelBaseline =
            settingsWallpaperTop + theme.dp(64f) + theme.dp(12f) - theme.brandFm.ascent
        val themeTop = settingsThemeLabelBaseline + theme.brandFm.descent + theme.dp(10f)
        settingsThemeSystemHit.set(margin, themeTop, margin + buttonWidth, themeTop + buttonHeight)
        settingsThemeDarkHit.set(
            margin + buttonWidth + theme.dp(8f),
            themeTop,
            margin + buttonWidth * 2f + theme.dp(8f),
            themeTop + buttonHeight,
        )
        settingsThemeLightHit.set(
            margin + buttonWidth * 2f + theme.dp(16f),
            themeTop,
            width - margin,
            themeTop + buttonHeight,
        )

        settingsRenderLabelBaseline = themeTop + buttonHeight + theme.dp(12f) - theme.brandFm.ascent
        val renderTop = settingsRenderLabelBaseline + theme.brandFm.descent + theme.dp(10f)
        settingsRenderAutoHit.set(margin, renderTop, margin + buttonWidth, renderTop + buttonHeight)
        settingsRenderHardwareHit.set(
            margin + buttonWidth + theme.dp(8f),
            renderTop,
            margin + buttonWidth * 2f + theme.dp(8f),
            renderTop + buttonHeight,
        )
        settingsRenderSoftwareHit.set(
            margin + buttonWidth * 2f + theme.dp(16f),
            renderTop,
            width - margin,
            renderTop + buttonHeight,
        )

        settingsAnimationLabelBaseline =
            renderTop + buttonHeight + theme.dp(12f) - theme.brandFm.ascent
        settingsAnimationTop =
            settingsAnimationLabelBaseline + theme.brandFm.descent + theme.dp(10f)
        settingsAnimationHit.set(
            margin,
            settingsAnimationTop,
            width - margin,
            settingsAnimationTop + theme.dp(42f),
        )

        settingsAccentBaseline =
            settingsAnimationTop + theme.dp(42f) + theme.dp(26f) - theme.monoFm.ascent
        settingsRedTop = settingsAccentBaseline + theme.monoFm.descent + theme.dp(8f)
        settingsOrangeTop = settingsRedTop + theme.dp(56f)
        settingsRedHit.set(
            margin - theme.dp(12f),
            settingsRedTop,
            width - margin + theme.dp(12f),
            settingsRedTop + theme.dp(56f),
        )
        settingsOrangeHit.set(
            margin - theme.dp(12f),
            settingsOrangeTop,
            width - margin + theme.dp(12f),
            settingsOrangeTop + theme.dp(56f),
        )
        settingsAboutTop = settingsOrangeTop + theme.dp(56f) + theme.dp(24f)

        // Animation choice modal, vertically centered over the canvas.
        val headerHeight = theme.dp(64f)
        val rowHeight = theme.dp(52f)
        val panelHeight = headerHeight + rowHeight * 3 + theme.dp(8f)
        val panelTop = (height - panelHeight) / 2f
        animationPanel.set(margin, panelTop, width - margin, panelTop + panelHeight)
        for (index in 0 until 3) {
            animationOptionHits[index].set(
                margin,
                panelTop + headerHeight + index * rowHeight,
                width - margin,
                panelTop + headerHeight + (index + 1) * rowHeight,
            )
        }
    }

    fun maxListScroll(contentHeight: Int): Int =
        (contentHeight - (listBottom - listTop).toInt()).coerceAtLeast(0)

    /**
     * Shrinks [paint] until [text] fits [maxWidth] and draws it. The fit cache
     * in [UiTheme] makes repeated frames allocation-free.
     */
    fun drawText(
        canvas: Canvas,
        text: String,
        x: Float,
        baseline: Float,
        paint: TextPaint,
        maxWidth: Float,
    ) {
        theme.fit(paint, text, maxWidth)
        canvas.drawText(text, x, baseline, paint)
    }
}
