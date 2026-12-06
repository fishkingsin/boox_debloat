package com.example.booxlockscreen.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.example.booxlockscreen.data.ReadingProgress
import kotlin.math.roundToInt

object DashboardRenderer {
    const val WIDTH = 1264
    const val HEIGHT = 1680

    private const val MARGIN = 80
    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val SECONDARY = 0xFF444444.toInt()

    private const val DATE_BASELINE = 150
    private const val HEADER_RULE_Y = 190
    private const val HEADER_RULE_HEIGHT = 4
    private const val WEATHER_LABEL_BASELINE = 300
    private const val SUMMARY_BASELINE = 356
    private const val MIDDLE_RULE_Y = 410
    private const val MIDDLE_RULE_HEIGHT = 2
    private const val READING_LABEL_BASELINE = 470
    private const val TITLE_TOP = 500
    private const val BAR_GAP_BELOW_TITLE = 40
    private const val BAR_HEIGHT = 28
    private const val BAR_INSET = 2
    private const val BAR_STROKE = 4
    private const val LABEL_GAP_BELOW_BAR = 24
    private const val FOOTER_RULE_Y = 1530
    private const val FOOTER_RULE_HEIGHT = 4
    private const val FOOTER_BASELINE = 1592

    private const val DATE_SIZE = 68f
    private const val SECTION_LABEL_SIZE = 36f
    private const val SUMMARY_SIZE = 46f
    private const val DETAIL_SIZE = 34f
    private const val TITLE_SIZE = 52f
    private const val BAR_LABEL_SIZE = 36f
    private const val FOOTER_SIZE = 34f

    private val serifBold = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    private val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    fun render(data: DashboardData): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(WHITE)

        drawHeader(canvas, data)
        drawWeather(canvas, data)
        drawReading(canvas, data)
        drawFooter(canvas, data)

        return bitmap
    }

    private fun drawHeader(canvas: Canvas, data: DashboardData) {
        val date = textPaint(BLACK, DATE_SIZE, serifBold)
        canvas.drawText(CardText.dateHeader(data.renderedAt), MARGIN.toFloat(), DATE_BASELINE.toFloat(), date)
        canvas.drawRect(
            MARGIN.toFloat(),
            HEADER_RULE_Y.toFloat(),
            (WIDTH - MARGIN).toFloat(),
            (HEADER_RULE_Y + HEADER_RULE_HEIGHT).toFloat(),
            shapePaint(BLACK),
        )
    }

    private fun drawWeather(canvas: Canvas, data: DashboardData) {
        val label = textPaint(SECONDARY, SECTION_LABEL_SIZE, sansBold)
        canvas.drawText("WEATHER", MARGIN.toFloat(), WEATHER_LABEL_BASELINE.toFloat(), label)

        val weather = data.weather
        val summary = weather?.let { CardText.weatherSummary(it) } ?: "Weather offline"
        canvas.drawText(summary, MARGIN.toFloat(), SUMMARY_BASELINE.toFloat(), textPaint(BLACK, SUMMARY_SIZE, Typeface.SANS_SERIF))

        if (weather != null) {
            CardText.weatherDetail(weather, data.renderedAt)?.let { detail ->
                val detailPaint = textPaint(SECONDARY, DETAIL_SIZE, Typeface.SANS_SERIF)
                detailPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(detail, (WIDTH - MARGIN).toFloat(), SUMMARY_BASELINE.toFloat(), detailPaint)
            }
        }

        canvas.drawRect(
            MARGIN.toFloat(),
            MIDDLE_RULE_Y.toFloat(),
            (WIDTH - MARGIN).toFloat(),
            (MIDDLE_RULE_Y + MIDDLE_RULE_HEIGHT).toFloat(),
            shapePaint(SECONDARY),
        )
    }

    private fun drawReading(canvas: Canvas, data: DashboardData) {
        val label = textPaint(SECONDARY, SECTION_LABEL_SIZE, sansBold)
        canvas.drawText("READING", MARGIN.toFloat(), READING_LABEL_BASELINE.toFloat(), label)

        val reading = data.reading
        val layout = titleLayout(reading?.title ?: "No KOReader book found yet", titlePaint())
        canvas.save()
        canvas.translate(MARGIN.toFloat(), TITLE_TOP.toFloat())
        layout.draw(canvas)
        canvas.restore()

        if (reading == null) return

        val barTop = TITLE_TOP + layout.height + BAR_GAP_BELOW_TITLE
        drawProgressBar(canvas, reading.percent, barTop)
        drawBarLabels(canvas, reading, barTop)
    }

    private fun titlePaint(): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = BLACK
        textSize = TITLE_SIZE
        typeface = sansBold
    }

    private fun titleLayout(title: String, paint: TextPaint): StaticLayout =
        StaticLayout.Builder
            .obtain(title, 0, title.length, paint, WIDTH - 2 * MARGIN)
            .setLineSpacing(0f, 1.2f)
            .setMaxLines(3)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build()

    private fun drawProgressBar(canvas: Canvas, percent: Int?, barTop: Int) {
        val outline = shapePaint(BLACK)
        outline.style = Paint.Style.STROKE
        outline.strokeWidth = BAR_STROKE.toFloat()
        canvas.drawRect(
            (MARGIN + BAR_INSET).toFloat(),
            (barTop + BAR_INSET).toFloat(),
            (WIDTH - MARGIN - BAR_INSET).toFloat(),
            (barTop + BAR_HEIGHT - BAR_INSET).toFloat(),
            outline,
        )

        if (percent == null || percent <= 0) return

        val innerLeft = MARGIN + BAR_INSET + BAR_STROKE / 2
        val innerTop = barTop + BAR_INSET + BAR_STROKE / 2
        val innerRight = WIDTH - MARGIN - BAR_INSET - BAR_STROKE / 2
        val innerBottom = barTop + BAR_HEIGHT - BAR_INSET - BAR_STROKE / 2
        val fillWidth = ((innerRight - innerLeft) * (percent / 100.0)).roundToInt()
        canvas.drawRect(
            innerLeft.toFloat(),
            innerTop.toFloat(),
            (innerLeft + fillWidth).toFloat(),
            innerBottom.toFloat(),
            shapePaint(BLACK),
        )
    }

    private fun drawBarLabels(canvas: Canvas, reading: ReadingProgress, barTop: Int) {
        val label = textPaint(SECONDARY, BAR_LABEL_SIZE, Typeface.SANS_SERIF)
        val baseline = barTop + BAR_HEIGHT + LABEL_GAP_BELOW_BAR + (-label.ascent()).roundToInt()
        canvas.drawText(CardText.progressLabel(reading), MARGIN.toFloat(), baseline.toFloat(), label)
        CardText.pageLabel(reading)?.let { page ->
            label.textAlign = Paint.Align.RIGHT
            canvas.drawText(page, (WIDTH - MARGIN).toFloat(), baseline.toFloat(), label)
        }
    }

    private fun drawFooter(canvas: Canvas, data: DashboardData) {
        canvas.drawRect(
            MARGIN.toFloat(),
            FOOTER_RULE_Y.toFloat(),
            (WIDTH - MARGIN).toFloat(),
            (FOOTER_RULE_Y + FOOTER_RULE_HEIGHT).toFloat(),
            shapePaint(BLACK),
        )
        val label = textPaint(SECONDARY, FOOTER_SIZE, Typeface.SANS_SERIF)
        canvas.drawText(CardText.batteryLabel(data.battery), MARGIN.toFloat(), FOOTER_BASELINE.toFloat(), label)
        label.textAlign = Paint.Align.RIGHT
        canvas.drawText("Updated ${CardText.time(data.renderedAt)}", (WIDTH - MARGIN).toFloat(), FOOTER_BASELINE.toFloat(), label)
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
