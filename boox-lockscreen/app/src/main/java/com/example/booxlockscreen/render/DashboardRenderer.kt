package com.example.booxlockscreen.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.Surface
import com.example.booxlockscreen.data.ReadingProgress
import kotlin.math.roundToInt

enum class CardOrientation(val width: Int, val height: Int) {
    PORTRAIT(1264, 1680),
    LANDSCAPE(1680, 1264);

    companion object {
        fun fromSurfaceRotation(surfaceRotation: Int): CardOrientation =
            if (surfaceRotation == Surface.ROTATION_90 || surfaceRotation == Surface.ROTATION_270) {
                LANDSCAPE
            } else {
                PORTRAIT
            }
    }
}

enum class CardTheme(
    val background: Int,
    val primary: Int,
    val secondary: Int,
) {
    LIGHT(Color.WHITE, Color.BLACK, 0xFF444444.toInt()),
    DARK(Color.BLACK, Color.WHITE, 0xFFBBBBBB.toInt());

    companion object {
        fun fromBlackMode(enabled: Boolean): CardTheme = if (enabled) DARK else LIGHT
    }
}

private data class LayoutMetrics(
    val width: Int,
    val height: Int,
    val margin: Int,
    val dateBaseline: Int,
    val headerRuleY: Int,
    val weatherLabelBaseline: Int,
    val summaryBaseline: Int,
    val middleRuleY: Int,
    val readingLabelBaseline: Int,
    val titleTop: Int,
    val barGapBelowTitle: Int,
    val labelGapBelowBar: Int,
    val footerRuleY: Int,
    val footerBaseline: Int,
)

object DashboardRenderer {
    private const val HEADER_RULE_HEIGHT = 4
    private const val MIDDLE_RULE_HEIGHT = 2
    private const val BAR_HEIGHT = 28
    private const val BAR_INSET = 2
    private const val BAR_STROKE = 4
    private const val FOOTER_RULE_HEIGHT = 4

    private const val DATE_SIZE = 68f
    private const val SECTION_LABEL_SIZE = 36f
    private const val SUMMARY_SIZE = 46f
    private const val DETAIL_SIZE = 34f
    private const val TITLE_SIZE = 52f
    private const val BAR_LABEL_SIZE = 36f
    private const val FOOTER_SIZE = 34f

    private val PORTRAIT_METRICS = LayoutMetrics(
        width = CardOrientation.PORTRAIT.width,
        height = CardOrientation.PORTRAIT.height,
        margin = 80,
        dateBaseline = 150,
        headerRuleY = 190,
        weatherLabelBaseline = 300,
        summaryBaseline = 356,
        middleRuleY = 410,
        readingLabelBaseline = 470,
        titleTop = 500,
        barGapBelowTitle = 40,
        labelGapBelowBar = 24,
        footerRuleY = 1530,
        footerBaseline = 1592,
    )

    private val LANDSCAPE_METRICS = LayoutMetrics(
        width = CardOrientation.LANDSCAPE.width,
        height = CardOrientation.LANDSCAPE.height,
        margin = 80,
        dateBaseline = 136,
        headerRuleY = 172,
        weatherLabelBaseline = 250,
        summaryBaseline = 312,
        middleRuleY = 362,
        readingLabelBaseline = 428,
        titleTop = 448,
        barGapBelowTitle = 36,
        labelGapBelowBar = 24,
        footerRuleY = 1114,
        footerBaseline = 1176,
    )

    private val serifBold = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    private val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    fun render(
        data: DashboardData,
        orientation: CardOrientation = CardOrientation.PORTRAIT,
        theme: CardTheme = CardTheme.LIGHT,
    ): Bitmap {
        val metrics = metricsFor(orientation)
        val bitmap = Bitmap.createBitmap(metrics.width, metrics.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(theme.background)

        drawHeader(canvas, data, metrics, theme)
        drawWeather(canvas, data, metrics, theme)
        drawReading(canvas, data, metrics, theme)
        drawFooter(canvas, data, metrics, theme)

        return bitmap
    }

    private fun metricsFor(orientation: CardOrientation): LayoutMetrics = when (orientation) {
        CardOrientation.PORTRAIT -> PORTRAIT_METRICS
        CardOrientation.LANDSCAPE -> LANDSCAPE_METRICS
    }

    private fun drawHeader(
        canvas: Canvas,
        data: DashboardData,
        metrics: LayoutMetrics,
        theme: CardTheme,
    ) {
        val date = textPaint(theme.primary, DATE_SIZE, serifBold)
        canvas.drawText(CardText.dateHeader(data.renderedAt), metrics.margin.toFloat(), metrics.dateBaseline.toFloat(), date)
        canvas.drawRect(
            metrics.margin.toFloat(),
            metrics.headerRuleY.toFloat(),
            (metrics.width - metrics.margin).toFloat(),
            (metrics.headerRuleY + HEADER_RULE_HEIGHT).toFloat(),
            shapePaint(theme.primary),
        )
    }

    private fun drawWeather(
        canvas: Canvas,
        data: DashboardData,
        metrics: LayoutMetrics,
        theme: CardTheme,
    ) {
        val labelPaint = TextPaint(textPaint(theme.secondary, SECTION_LABEL_SIZE, sansBold))
        val contentWidth = (metrics.width - 2 * metrics.margin).toFloat()
        val heading = TextUtils.ellipsize(
            CardText.weatherHeading(data.locationLabel),
            labelPaint,
            contentWidth,
            TextUtils.TruncateAt.END,
        ).toString()
        canvas.drawText(heading, metrics.margin.toFloat(), metrics.weatherLabelBaseline.toFloat(), labelPaint)

        val weather = data.weather
        val summary = weather?.let { CardText.weatherSummary(it) } ?: "Weather offline"
        canvas.drawText(
            summary,
            metrics.margin.toFloat(),
            metrics.summaryBaseline.toFloat(),
            textPaint(theme.primary, SUMMARY_SIZE, Typeface.SANS_SERIF),
        )

        if (weather != null) {
            CardText.weatherDetail(weather, data.renderedAt)?.let { detail ->
                val detailPaint = textPaint(theme.secondary, DETAIL_SIZE, Typeface.SANS_SERIF)
                detailPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(detail, (metrics.width - metrics.margin).toFloat(), metrics.summaryBaseline.toFloat(), detailPaint)
            }
        }

        canvas.drawRect(
            metrics.margin.toFloat(),
            metrics.middleRuleY.toFloat(),
            (metrics.width - metrics.margin).toFloat(),
            (metrics.middleRuleY + MIDDLE_RULE_HEIGHT).toFloat(),
            shapePaint(theme.secondary),
        )
    }

    private fun drawReading(
        canvas: Canvas,
        data: DashboardData,
        metrics: LayoutMetrics,
        theme: CardTheme,
    ) {
        val label = textPaint(theme.secondary, SECTION_LABEL_SIZE, sansBold)
        canvas.drawText("READING", metrics.margin.toFloat(), metrics.readingLabelBaseline.toFloat(), label)

        val reading = data.reading
        val layout = titleLayout(reading?.title ?: "No book found yet", titlePaint(theme), metrics)
        canvas.save()
        canvas.translate(metrics.margin.toFloat(), metrics.titleTop.toFloat())
        layout.draw(canvas)
        canvas.restore()

        if (reading == null) return

        val barTop = metrics.titleTop + layout.height + metrics.barGapBelowTitle
        drawProgressBar(canvas, reading.percent, barTop, metrics, theme)
        drawBarLabels(canvas, reading, barTop, metrics, theme)
    }

    private fun titlePaint(theme: CardTheme): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = theme.primary
        textSize = TITLE_SIZE
        typeface = sansBold
    }

    private fun titleLayout(title: String, paint: TextPaint, metrics: LayoutMetrics): StaticLayout =
        StaticLayout.Builder
            .obtain(title, 0, title.length, paint, metrics.width - 2 * metrics.margin)
            .setLineSpacing(0f, 1.2f)
            .setMaxLines(3)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build()

    private fun drawProgressBar(
        canvas: Canvas,
        percent: Int?,
        barTop: Int,
        metrics: LayoutMetrics,
        theme: CardTheme,
    ) {
        val outline = shapePaint(theme.primary)
        outline.style = Paint.Style.STROKE
        outline.strokeWidth = BAR_STROKE.toFloat()
        canvas.drawRect(
            (metrics.margin + BAR_INSET).toFloat(),
            (barTop + BAR_INSET).toFloat(),
            (metrics.width - metrics.margin - BAR_INSET).toFloat(),
            (barTop + BAR_HEIGHT - BAR_INSET).toFloat(),
            outline,
        )

        if (percent == null || percent <= 0) return

        val innerLeft = metrics.margin + BAR_INSET + BAR_STROKE / 2
        val innerTop = barTop + BAR_INSET + BAR_STROKE / 2
        val innerRight = metrics.width - metrics.margin - BAR_INSET - BAR_STROKE / 2
        val innerBottom = barTop + BAR_HEIGHT - BAR_INSET - BAR_STROKE / 2
        val fillWidth = ((innerRight - innerLeft) * (percent / 100.0)).roundToInt()
        canvas.drawRect(
            innerLeft.toFloat(),
            innerTop.toFloat(),
            (innerLeft + fillWidth).toFloat(),
            innerBottom.toFloat(),
            shapePaint(theme.primary),
        )
    }

    private fun drawBarLabels(
        canvas: Canvas,
        reading: ReadingProgress,
        barTop: Int,
        metrics: LayoutMetrics,
        theme: CardTheme,
    ) {
        val label = textPaint(theme.secondary, BAR_LABEL_SIZE, Typeface.SANS_SERIF)
        val baseline = barTop + BAR_HEIGHT + metrics.labelGapBelowBar + (-label.ascent()).roundToInt()
        canvas.drawText(CardText.progressLabel(reading), metrics.margin.toFloat(), baseline.toFloat(), label)
        CardText.pageLabel(reading)?.let { page ->
            label.textAlign = Paint.Align.RIGHT
            canvas.drawText(page, (metrics.width - metrics.margin).toFloat(), baseline.toFloat(), label)
        }
    }

    private fun drawFooter(
        canvas: Canvas,
        data: DashboardData,
        metrics: LayoutMetrics,
        theme: CardTheme,
    ) {
        canvas.drawRect(
            metrics.margin.toFloat(),
            metrics.footerRuleY.toFloat(),
            (metrics.width - metrics.margin).toFloat(),
            (metrics.footerRuleY + FOOTER_RULE_HEIGHT).toFloat(),
            shapePaint(theme.primary),
        )
        val label = textPaint(theme.secondary, FOOTER_SIZE, Typeface.SANS_SERIF)
        canvas.drawText(CardText.batteryLabel(data.battery), metrics.margin.toFloat(), metrics.footerBaseline.toFloat(), label)
        label.textAlign = Paint.Align.RIGHT
        canvas.drawText("Updated ${CardText.time(data.renderedAt)}", (metrics.width - metrics.margin).toFloat(), metrics.footerBaseline.toFloat(), label)
    }

    private fun textPaint(color: Int, size: Float, typeface: Typeface): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            this.typeface = typeface
        }

    private fun shapePaint(color: Int): Paint = Paint().apply {
        this.color = color
    }
}
