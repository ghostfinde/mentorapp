package com.mticon.mentorapp.derivuseranalysis.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.mticon.mentorapp.derivuseranalysis.data.Candle
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.engine.TradeSetup
import kotlin.math.max
import kotlin.math.min

/**
 * A compact risk/reward diagram.
 *
 * Left third: the last four candles, so the geometry is anchored to something
 * real rather than floating in the abstract. Right two thirds: a green band
 * from entry to the first target and a red band from entry to the stop, sized
 * in true proportion so the ratio is visible before any number is read.
 *
 * Proportion is the whole point. A 1:3 setup should LOOK like a thin red strip
 * under a tall green one. If someone has to read the ratio to see it, this
 * view has failed.
 *
 * The second target is a dashed line only, deliberately unbanded — banding it
 * would inflate the apparent reward and make the primary ratio unreadable.
 *
 * Deliberately separate from AnalysisChartView. Drawing stop and target onto a
 * 500-candle chart buries them; here they are the only thing on screen.
 */
class RiskRewardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val CANDLE_COUNT = 4
        private const val CANDLE_SECTION_RATIO = 0.32f
        private const val VERTICAL_PADDING_RATIO = 0.09f

        private const val COLOR_PROFIT = "#639922"
        private const val COLOR_PROFIT_FILL = "#3D639922"
        private const val COLOR_LOSS = "#E24B4A"
        private const val COLOR_LOSS_FILL = "#3DE24B4A"
        private const val COLOR_ENTRY = "#3D5AFE"
        private const val COLOR_TEXT = "#10193D"
        private const val COLOR_TEXT_MUTED = "#8A93A6"
    }

    private var setup: TradeSetup? = null
    private var candles: List<Candle> = emptyList()
    private var symbol: DerivSymbol? = null

    fun setData(setup: TradeSetup?, candles: List<Candle>, symbol: DerivSymbol?) {
        this.setup = setup
        this.candles = candles.takeLast(CANDLE_COUNT)
        this.symbol = symbol
        invalidate()
    }

    private val candlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1.5f) }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        pathEffect = DashPathEffect(floatArrayOf(dp(5f), dp(4f)), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(11f) }
    private val ratioPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(20f)
        isFakeBoldText = true
    }

    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val current = setup ?: return
        val activeSymbol = symbol ?: return
        if (width == 0 || height == 0) return

        val padding = height * VERTICAL_PADDING_RATIO
        val top = padding
        val bottom = height - padding
        val usableHeight = bottom - top
        if (usableHeight <= 0f) return

        // Scale covers stop, both targets, and whatever the recent candles
        // reached, so nothing is clipped off the top or bottom.
        var highest = max(current.takeProfit, current.stopLoss)
        var lowest = min(current.takeProfit, current.stopLoss)
        current.secondTarget?.let {
            highest = max(highest, it.price)
            lowest = min(lowest, it.price)
        }
        candles.forEach {
            highest = max(highest, it.high)
            lowest = min(lowest, it.low)
        }
        val span = highest - lowest
        if (span <= 0.0) return

        fun y(price: Double): Float =
            (bottom - ((price - lowest) / span) * usableHeight).toFloat()

        val candleSectionEnd = width * CANDLE_SECTION_RATIO
        val zoneStart = candleSectionEnd + dp(6f)
        val zoneEnd = width - dp(104f)

        drawCandles(canvas, candleSectionEnd, ::y)
        drawZones(canvas, current, zoneStart, zoneEnd, ::y)
        drawLabels(canvas, current, activeSymbol, zoneEnd, ::y)
        drawRatio(canvas, current, zoneStart, zoneEnd, ::y)
    }

    private fun drawCandles(canvas: Canvas, sectionEnd: Float, y: (Double) -> Float) {
        if (candles.isEmpty()) return

        val slot = sectionEnd / candles.size
        val bodyWidth = max(slot * 0.5f, dp(3f))

        candles.forEachIndexed { index, candle ->
            val centreX = slot * index + slot / 2f
            val color = Color.parseColor(if (candle.isBullish) COLOR_PROFIT else COLOR_LOSS)
            wickPaint.color = color
            candlePaint.color = color

            canvas.drawLine(centreX, y(candle.high), centreX, y(candle.low), wickPaint)

            val bodyTop = y(candle.bodyTop)
            val bodyBottom = y(candle.bodyBottom)
            rect.set(
                centreX - bodyWidth / 2f,
                bodyTop,
                centreX + bodyWidth / 2f,
                if (bodyBottom - bodyTop < dp(1.5f)) bodyTop + dp(1.5f) else bodyBottom
            )
            canvas.drawRect(rect, candlePaint)
        }
    }

    private fun drawZones(
        canvas: Canvas,
        setup: TradeSetup,
        startX: Float,
        endX: Float,
        y: (Double) -> Float
    ) {
        val entryY = y(setup.entry)
        val targetY = y(setup.takeProfit)
        val stopY = y(setup.stopLoss)

        fillPaint.color = Color.parseColor(COLOR_PROFIT_FILL)
        rect.set(startX, min(entryY, targetY), endX, max(entryY, targetY))
        canvas.drawRoundRect(rect, dp(3f), dp(3f), fillPaint)

        fillPaint.color = Color.parseColor(COLOR_LOSS_FILL)
        rect.set(startX, min(entryY, stopY), endX, max(entryY, stopY))
        canvas.drawRoundRect(rect, dp(3f), dp(3f), fillPaint)

        linePaint.color = Color.parseColor(COLOR_PROFIT)
        canvas.drawLine(startX, targetY, endX, targetY, linePaint)

        linePaint.color = Color.parseColor(COLOR_LOSS)
        canvas.drawLine(startX, stopY, endX, stopY, linePaint)

        // Second target: line only, no band.
        setup.secondTarget?.let { second ->
            dashedPaint.color = Color.parseColor(COLOR_PROFIT)
            path.reset()
            path.moveTo(startX, y(second.price))
            path.lineTo(endX, y(second.price))
            canvas.drawPath(path, dashedPaint)
        }

        // Entry runs back across the candles so the link between the recent
        // bars and the geometry is explicit.
        dashedPaint.color = Color.parseColor(COLOR_ENTRY)
        path.reset()
        path.moveTo(0f, entryY)
        path.lineTo(endX, entryY)
        canvas.drawPath(path, dashedPaint)
    }

    private fun drawLabels(
        canvas: Canvas,
        setup: TradeSetup,
        symbol: DerivSymbol,
        endX: Float,
        y: (Double) -> Float
    ) {
        val textX = endX + dp(8f)

        setup.secondTarget?.let { second ->
            labelPaint.color = Color.parseColor(COLOR_PROFIT)
            canvas.drawText(
                "TP2 ${DerivSymbols.format(symbol, second.price)}",
                textX, y(second.price) + sp(4f), labelPaint
            )
        }

        labelPaint.color = Color.parseColor(COLOR_PROFIT)
        canvas.drawText(
            "TP ${DerivSymbols.format(symbol, setup.takeProfit)}",
            textX, y(setup.takeProfit) + sp(4f), labelPaint
        )
        labelPaint.color = Color.parseColor(COLOR_TEXT_MUTED)
        canvas.drawText(
            "+${setup.rewardPips} pips",
            textX, y(setup.takeProfit) + sp(17f), labelPaint
        )

        labelPaint.color = Color.parseColor(COLOR_ENTRY)
        canvas.drawText(
            "Entry ${DerivSymbols.format(symbol, setup.entry)}",
            textX, y(setup.entry) + sp(4f), labelPaint
        )

        labelPaint.color = Color.parseColor(COLOR_LOSS)
        canvas.drawText(
            "SL ${DerivSymbols.format(symbol, setup.stopLoss)}",
            textX, y(setup.stopLoss) + sp(4f), labelPaint
        )
        labelPaint.color = Color.parseColor(COLOR_TEXT_MUTED)
        canvas.drawText(
            "-${setup.riskPips} pips",
            textX, y(setup.stopLoss) + sp(17f), labelPaint
        )
    }

    private fun drawRatio(
        canvas: Canvas,
        setup: TradeSetup,
        startX: Float,
        endX: Float,
        y: (Double) -> Float
    ) {
        val centreX = (startX + endX) / 2f
        val entryY = y(setup.entry)
        val targetY = y(setup.takeProfit)

        // Sits inside the reward band, the taller one on any setup worth
        // showing.
        val labelY = (entryY + targetY) / 2f + sp(7f)

        ratioPaint.color = Color.parseColor(COLOR_TEXT)
        val text = setup.ratioLabel
        val textWidth = ratioPaint.measureText(text)
        canvas.drawText(text, centreX - textWidth / 2f, labelY, ratioPaint)

        labelPaint.color = Color.parseColor(COLOR_TEXT_MUTED)
        val caption = "risk : reward"
        val captionWidth = labelPaint.measureText(caption)
        canvas.drawText(caption, centreX - captionWidth / 2f, labelY + sp(14f), labelPaint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity
}