package com.mticon.mentorapp.derivuseranalysis.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.mticon.mentorapp.derivuseranalysis.annotation.Annotation
import com.mticon.mentorapp.derivuseranalysis.annotation.AnnotationLayer
import com.mticon.mentorapp.derivuseranalysis.annotation.AnnotationStyle
import com.mticon.mentorapp.derivuseranalysis.annotation.maxPrice
import com.mticon.mentorapp.derivuseranalysis.annotation.minPrice
import com.mticon.mentorapp.derivuseranalysis.data.Candle
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Draws candles with analysis annotations overlaid.
 *
 * Annotations arrive in (epoch, price) space and are converted to pixels here,
 * every frame. Nothing upstream knows the view exists, which is why zoom, pan,
 * resize and rotation need no special handling anywhere else.
 *
 * ROTATION: zoom and pan survive a configuration change via onSaveInstanceState.
 * Without it the Activity is recreated, setData runs again, and the user's
 * carefully framed view snaps back to default — which reads as the app losing
 * their place. The view also picks a sensible default bar count from its own
 * width, so landscape shows more history without the user touching anything.
 *
 * PERFORMANCE: onDraw runs on every pan frame, so every Paint, Path and RectF
 * is a field. Do not allocate inside onDraw or anything it calls.
 */
class AnalysisChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // ----------------------------------------------------------------------
    // Theme
    // ----------------------------------------------------------------------

    data class ChartColors(
        val grid: Int = Color.parseColor("#22888880"),
        val axisText: Int = Color.parseColor("#998A93A6"),
        val bullish: Int = Color.parseColor("#FF26A69A"),
        val bearish: Int = Color.parseColor("#FFEF5350"),
        val support: Int = Color.parseColor("#FF4CAF50"),
        val resistance: Int = Color.parseColor("#FFE53935"),
        val neutral: Int = Color.parseColor("#FF90A4AE"),
        val highlight: Int = Color.parseColor("#FFFFA726"),
        val lastPrice: Int = Color.parseColor("#FF3D5AFE"),
        val labelText: Int = Color.WHITE,
        val labelBackground: Int = Color.parseColor("#CC1C1C1E")
    )

    var colors: ChartColors = ChartColors()
        set(value) {
            field = value
            applyColors()
            invalidate()
        }

    // ----------------------------------------------------------------------
    // Data
    // ----------------------------------------------------------------------

    private var candles: List<Candle> = emptyList()
    private var annotations: List<Annotation> = emptyList()
    private var symbol: DerivSymbol? = null

    private val hiddenLayers = mutableSetOf<AnnotationLayer>()

    /**
     * Replaces the chart contents.
     *
     * The viewport resets only when the user has not framed it themselves and
     * nothing is being restored after rotation.
     */
    fun setData(
        candles: List<Candle>,
        annotations: List<Annotation>,
        symbol: DerivSymbol?
    ) {
        this.candles = candles
        this.annotations = annotations
        this.symbol = symbol

        if (restorePending) {
            restorePending = false
            clampViewport()
        } else if (!userAdjustedViewport) {
            resetViewport()
        } else {
            clampViewport()
        }
        invalidate()
    }

    /** Updates overlays without disturbing the user's zoom or pan. */
    fun setAnnotations(annotations: List<Annotation>) {
        this.annotations = annotations
        priceRangeValid = false
        invalidate()
    }

    fun setLayerVisible(layer: AnnotationLayer, visible: Boolean) {
        if (visible) hiddenLayers.remove(layer) else hiddenLayers.add(layer)
        priceRangeValid = false
        invalidate()
    }

    fun isLayerVisible(layer: AnnotationLayer): Boolean = layer !in hiddenLayers

    private fun visibleAnnotations(): List<Annotation> =
        annotations.filter { it.layer !in hiddenLayers }

    // ----------------------------------------------------------------------
    // Viewport
    // ----------------------------------------------------------------------

    private var firstVisible = 0f
    private var visibleCount = DEFAULT_VISIBLE_BARS.toFloat()

    /** Set once the user pans or pinches, so auto-framing stops fighting them. */
    private var userAdjustedViewport = false

    /** True between onRestoreInstanceState and the next setData. */
    private var restorePending = false

    fun resetViewport() {
        visibleCount = min(defaultVisibleBars(), max(candles.size.toFloat(), 1f))
        firstVisible = max(0f, candles.size - visibleCount)
        userAdjustedViewport = false
        priceRangeValid = false
        invalidate()
    }

    /**
     * Bar count that suits the current width. A landscape phone is roughly
     * twice as wide, so it earns roughly twice the history rather than showing
     * the same bars stretched thin.
     */
    private fun defaultVisibleBars(): Float {
        if (width <= 0) return DEFAULT_VISIBLE_BARS.toFloat()
        val perBarPx = dp(4.2f)
        return (width / perBarPx).coerceIn(
            MIN_VISIBLE_BARS.toFloat(),
            MAX_DEFAULT_VISIBLE_BARS.toFloat()
        )
    }

    private fun clampViewport() {
        val total = candles.size.toFloat()
        if (total <= 0f) return
        visibleCount = visibleCount.coerceIn(MIN_VISIBLE_BARS.toFloat(), total)
        firstVisible = firstVisible.coerceIn(0f, max(0f, total - visibleCount))
        priceRangeValid = false
    }

    // ----------------------------------------------------------------------
    // Rotation state
    // ----------------------------------------------------------------------

    override fun onSaveInstanceState(): Parcelable {
        return Bundle().apply {
            putParcelable(KEY_SUPER, super.onSaveInstanceState())
            putFloat(KEY_FIRST_VISIBLE, firstVisible)
            putFloat(KEY_VISIBLE_COUNT, visibleCount)
            putBoolean(KEY_USER_ADJUSTED, userAdjustedViewport)
        }
    }

    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state !is Bundle) {
            super.onRestoreInstanceState(state)
            return
        }

        firstVisible = state.getFloat(KEY_FIRST_VISIBLE, 0f)
        visibleCount = state.getFloat(KEY_VISIBLE_COUNT, DEFAULT_VISIBLE_BARS.toFloat())
        userAdjustedViewport = state.getBoolean(KEY_USER_ADJUSTED, false)
        restorePending = true

        val superState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            state.getParcelable(KEY_SUPER, Parcelable::class.java)
        } else {
            @Suppress("DEPRECATION")
            state.getParcelable(KEY_SUPER)
        }
        super.onRestoreInstanceState(superState)
    }

    // ----------------------------------------------------------------------
    // Paints
    // ----------------------------------------------------------------------

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(0.5f) }
    private val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(10f) }
    private val candleBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val candleWickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(1f) }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        pathEffect = DashPathEffect(floatArrayOf(dp(6f), dp(4f)), 0f)
    }
    private val lastPricePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        pathEffect = DashPathEffect(floatArrayOf(dp(3f), dp(3f)), 0f)
    }
    private val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(10f) }
    private val labelBackgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val reusableRect = RectF()
    private val reusablePath = Path()

    private fun applyColors() {
        gridPaint.color = colors.grid
        axisTextPaint.color = colors.axisText
        labelTextPaint.color = colors.labelText
        labelBackgroundPaint.color = colors.labelBackground
        lastPricePaint.color = colors.lastPrice
    }

    init {
        applyColors()
        isClickable = true
        isSaveEnabled = true
    }

    private fun colorFor(style: AnnotationStyle): Int = when (style) {
        AnnotationStyle.SUPPORT -> colors.support
        AnnotationStyle.RESISTANCE -> colors.resistance
        AnnotationStyle.BULLISH -> colors.bullish
        AnnotationStyle.BEARISH -> colors.bearish
        AnnotationStyle.NEUTRAL -> colors.neutral
        AnnotationStyle.HIGHLIGHT -> colors.highlight
    }

    // ----------------------------------------------------------------------
    // Plot geometry
    // ----------------------------------------------------------------------

    private var plotLeft = 0f
    private var plotTop = 0f
    private var plotRight = 0f
    private var plotBottom = 0f

    private var priceMin = 0.0
    private var priceMax = 1.0
    private var priceRangeValid = false

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        plotLeft = dp(4f)
        plotTop = dp(8f)
        plotRight = w - dp(PRICE_AXIS_WIDTH_DP)
        plotBottom = h - dp(8f)
        priceRangeValid = false

        // Re-frame on rotation only if the user has not taken control.
        if (!userAdjustedViewport && !restorePending && candles.isNotEmpty()) {
            visibleCount = min(defaultVisibleBars(), candles.size.toFloat())
            firstVisible = max(0f, candles.size - visibleCount)
        }
    }

    private val plotWidth: Float get() = plotRight - plotLeft
    private val plotHeight: Float get() = plotBottom - plotTop
    private val barWidth: Float get() = if (visibleCount <= 0f) 1f else plotWidth / visibleCount

    private fun indexToX(index: Float): Float =
        plotLeft + (index - firstVisible + 0.5f) * barWidth

    private fun priceToY(price: Double): Float {
        val span = priceMax - priceMin
        if (span <= 0.0) return plotTop + plotHeight / 2f
        return (plotBottom - ((price - priceMin) / span) * plotHeight).toFloat()
    }

    /**
     * Fractional candle index for an epoch. Binary search, then interpolation.
     * Extrapolates past the final candle so a projected trendline can run off
     * the right edge.
     */
    private fun epochToIndex(epoch: Long): Float {
        if (candles.isEmpty()) return 0f
        if (epoch <= candles.first().epoch) return 0f
        if (epoch >= candles.last().epoch) {
            val last = candles.last().epoch
            val step = if (candles.size >= 2) {
                (last - candles[candles.size - 2].epoch).coerceAtLeast(1L)
            } else 1L
            return candles.lastIndex + (epoch - last).toFloat() / step
        }

        var low = 0
        var high = candles.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val value = candles[mid].epoch
            when {
                value == epoch -> return mid.toFloat()
                value < epoch -> low = mid + 1
                else -> high = mid - 1
            }
        }

        val lowerIndex = high.coerceIn(0, candles.lastIndex)
        val upperIndex = (lowerIndex + 1).coerceAtMost(candles.lastIndex)
        if (upperIndex == lowerIndex) return lowerIndex.toFloat()

        val lower = candles[lowerIndex].epoch
        val upper = candles[upperIndex].epoch
        val span = (upper - lower).coerceAtLeast(1L)
        return lowerIndex + (epoch - lower).toFloat() / span
    }

    /**
     * Range covers visible candles plus any annotation reaching into the
     * window. Drop the annotation pass and a level just above the visible
     * highs gets silently clipped, which looks identical to the engine having
     * failed to find it.
     */
    private fun recomputePriceRange() {
        if (candles.isEmpty()) {
            priceMin = 0.0
            priceMax = 1.0
            priceRangeValid = true
            return
        }

        val from = floor(firstVisible).toInt().coerceIn(0, candles.lastIndex)
        val to = ceil(firstVisible + visibleCount).toInt().coerceIn(0, candles.lastIndex)

        var minimum = Double.MAX_VALUE
        var maximum = -Double.MAX_VALUE

        for (i in from..to) {
            val candle = candles[i]
            if (candle.low < minimum) minimum = candle.low
            if (candle.high > maximum) maximum = candle.high
        }

        val firstEpoch = candles[from].epoch
        val lastEpoch = candles[to].epoch

        for (annotation in visibleAnnotations()) {
            if (!annotationIntersects(annotation, firstEpoch, lastEpoch)) continue
            val low = annotation.minPrice()
            val high = annotation.maxPrice()
            if (low < minimum) minimum = low
            if (high > maximum) maximum = high
        }

        if (minimum > maximum) {
            minimum = candles[from].low
            maximum = candles[from].high
        }

        val padding = ((maximum - minimum) * PRICE_PADDING_RATIO).takeIf { it > 0.0 }
            ?: (abs(maximum) * 1e-4 + 1e-6)

        priceMin = minimum - padding
        priceMax = maximum + padding
        priceRangeValid = true
    }

    private fun annotationIntersects(annotation: Annotation, from: Long, to: Long): Boolean =
        when (annotation) {
            is Annotation.PriceZone -> true
            is Annotation.PriceLine -> true
            is Annotation.TrendLine -> true
            is Annotation.TimeRect -> annotation.startEpoch <= to && annotation.endEpoch >= from
            is Annotation.Marker -> annotation.epoch in from..to
        }

    // ----------------------------------------------------------------------
    // Drawing
    // ----------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (candles.isEmpty() || plotWidth <= 0f || plotHeight <= 0f) return
        if (!priceRangeValid) recomputePriceRange()

        drawGridAndAxis(canvas)
        drawFillAnnotations(canvas)
        drawCandles(canvas)
        drawLineAnnotations(canvas)
        drawLastPrice(canvas)
        drawMarkers(canvas)
        drawLabels(canvas)
    }

    private fun drawGridAndAxis(canvas: Canvas) {
        val activeSymbol = symbol
        for (i in 0..PRICE_AXIS_STEPS) {
            val fraction = i.toFloat() / PRICE_AXIS_STEPS
            val y = plotBottom - fraction * plotHeight
            canvas.drawLine(plotLeft, y, plotRight, y, gridPaint)

            val price = priceMin + (priceMax - priceMin) * fraction
            val text = if (activeSymbol != null) {
                DerivSymbols.format(activeSymbol, price)
            } else {
                String.format("%.5f", price)
            }
            canvas.drawText(text, plotRight + dp(6f), y + sp(3.5f), axisTextPaint)
        }
    }

    private fun drawCandles(canvas: Canvas) {
        val from = floor(firstVisible).toInt().coerceIn(0, candles.lastIndex)
        val to = ceil(firstVisible + visibleCount).toInt().coerceIn(0, candles.lastIndex)

        val bodyWidth = max(barWidth * CANDLE_BODY_RATIO, 1f)
        val halfBody = bodyWidth / 2f
        val bodiesVisible = barWidth >= dp(2f)

        for (i in from..to) {
            val candle = candles[i]
            val x = indexToX(i.toFloat())
            if (x < plotLeft - bodyWidth || x > plotRight + bodyWidth) continue

            val color = if (candle.isBullish) colors.bullish else colors.bearish
            candleWickPaint.color = color
            candleBodyPaint.color = color

            canvas.drawLine(x, priceToY(candle.high), x, priceToY(candle.low), candleWickPaint)

            if (!bodiesVisible) continue

            val bodyTopY = priceToY(candle.bodyTop)
            val bodyBottomY = priceToY(candle.bodyBottom)
            reusableRect.set(
                x - halfBody,
                bodyTopY,
                x + halfBody,
                if (bodyBottomY - bodyTopY < 1f) bodyTopY + 1f else bodyBottomY
            )
            canvas.drawRect(reusableRect, candleBodyPaint)
        }
    }

    /**
     * Dashed line at the latest close with a filled tag on the axis. Standard
     * on every serious charting app, and the fastest way to see where price
     * sits relative to the drawn levels.
     */
    private fun drawLastPrice(canvas: Canvas) {
        val last = candles.lastOrNull() ?: return
        val activeSymbol = symbol ?: return
        val y = priceToY(last.close)
        if (y < plotTop || y > plotBottom) return

        reusablePath.reset()
        reusablePath.moveTo(plotLeft, y)
        reusablePath.lineTo(plotRight, y)
        canvas.drawPath(reusablePath, lastPricePaint)

        val text = DerivSymbols.format(activeSymbol, last.close)
        val textWidth = labelTextPaint.measureText(text)
        val tagLeft = plotRight + dp(3f)

        fillPaint.color = colors.lastPrice
        reusableRect.set(
            tagLeft,
            y - sp(8f),
            tagLeft + textWidth + dp(8f),
            y + sp(6f)
        )
        canvas.drawRoundRect(reusableRect, dp(3f), dp(3f), fillPaint)

        labelTextPaint.color = Color.WHITE
        canvas.drawText(text, tagLeft + dp(4f), y + sp(3.5f), labelTextPaint)
    }

    private fun drawFillAnnotations(canvas: Canvas) {
        for (annotation in visibleAnnotations()) {
            when (annotation) {
                is Annotation.PriceZone -> {
                    fillPaint.color = withAlpha(colorFor(annotation.style), ZONE_ALPHA)
                    reusableRect.set(
                        plotLeft,
                        priceToY(annotation.top),
                        plotRight,
                        priceToY(annotation.bottom)
                    )
                    canvas.drawRect(reusableRect, fillPaint)
                }

                is Annotation.TimeRect -> {
                    val alpha = if (annotation.hatched) ZONE_ALPHA / 2 else ZONE_ALPHA
                    fillPaint.color = withAlpha(colorFor(annotation.style), alpha)
                    val startX = indexToX(epochToIndex(annotation.startEpoch))
                    val endX = indexToX(epochToIndex(annotation.endEpoch))
                    reusableRect.set(
                        max(startX, plotLeft),
                        priceToY(annotation.top),
                        min(max(endX, startX + dp(2f)), plotRight),
                        priceToY(annotation.bottom)
                    )
                    canvas.drawRect(reusableRect, fillPaint)
                }

                else -> Unit
            }
        }
    }

    private fun drawLineAnnotations(canvas: Canvas) {
        for (annotation in visibleAnnotations()) {
            when (annotation) {
                is Annotation.PriceLine -> {
                    val paint = if (annotation.dashed) dashedPaint else strokePaint
                    paint.color = colorFor(annotation.style)
                    val y = priceToY(annotation.price)
                    // Must be a Path — drawLine ignores the dash effect on some
                    // hardware-accelerated devices.
                    reusablePath.reset()
                    reusablePath.moveTo(plotLeft, y)
                    reusablePath.lineTo(plotRight, y)
                    canvas.drawPath(reusablePath, paint)
                }

                is Annotation.TrendLine -> {
                    strokePaint.color = colorFor(annotation.style)
                    val startX = indexToX(epochToIndex(annotation.startEpoch))
                    val startY = priceToY(annotation.startPrice)
                    var endX = indexToX(epochToIndex(annotation.endEpoch))
                    var endY = priceToY(annotation.endPrice)

                    if (annotation.extendRight && endX > startX) {
                        val slope = (endY - startY) / (endX - startX)
                        endY = startY + slope * (plotRight - startX)
                        endX = plotRight
                    }

                    canvas.drawLine(startX, startY, endX, endY, strokePaint)
                }

                else -> Unit
            }
        }
    }

    private fun drawMarkers(canvas: Canvas) {
        val size = dp(5f)
        for (annotation in visibleAnnotations()) {
            if (annotation !is Annotation.Marker) continue

            val x = indexToX(epochToIndex(annotation.epoch))
            if (x < plotLeft || x > plotRight) continue

            val anchorY = priceToY(annotation.price)
            val y = if (annotation.above) anchorY - dp(10f) else anchorY + dp(10f)

            fillPaint.color = colorFor(annotation.style)
            reusablePath.reset()
            if (annotation.above) {
                reusablePath.moveTo(x, y + size)
                reusablePath.lineTo(x - size, y - size)
                reusablePath.lineTo(x + size, y - size)
            } else {
                reusablePath.moveTo(x, y - size)
                reusablePath.lineTo(x - size, y + size)
                reusablePath.lineTo(x + size, y + size)
            }
            reusablePath.close()
            canvas.drawPath(reusablePath, fillPaint)
        }
    }

    /**
     * Labels are a final pass so they always sit above candles and fills.
     * Drawn inline with their shapes, half end up unreadable behind a body.
     */
    private fun drawLabels(canvas: Canvas) {
        val padding = dp(4f)
        val lineHeight = sp(13f)
        var stackedY = plotTop + lineHeight

        for (annotation in visibleAnnotations()) {
            val text = annotation.label ?: continue

            val x: Float
            val y: Float

            when (annotation) {
                is Annotation.PriceZone -> {
                    x = plotLeft + padding
                    y = priceToY(annotation.top) + lineHeight
                }

                is Annotation.PriceLine -> {
                    x = plotLeft + padding
                    y = priceToY(annotation.price) - padding
                }

                is Annotation.TimeRect -> {
                    x = max(indexToX(epochToIndex(annotation.startEpoch)), plotLeft + padding)
                    y = priceToY(annotation.top) - padding
                }

                is Annotation.Marker -> {
                    x = indexToX(epochToIndex(annotation.epoch)) - dp(12f)
                    y = if (annotation.above) {
                        priceToY(annotation.price) - dp(20f)
                    } else {
                        priceToY(annotation.price) + dp(26f)
                    }
                }

                is Annotation.TrendLine -> {
                    x = plotLeft + padding
                    y = stackedY
                    stackedY += lineHeight + padding
                }
            }

            if (x > plotRight || y < plotTop || y > plotBottom) continue
            drawLabelChip(canvas, text, x, y, colorFor(annotation.style))
        }
    }

    private fun drawLabelChip(canvas: Canvas, text: String, x: Float, y: Float, accent: Int) {
        val width = labelTextPaint.measureText(text)
        val padding = dp(4f)

        labelBackgroundPaint.color = colors.labelBackground
        reusableRect.set(x - padding, y - sp(10f), x + width + padding, y + dp(3f))
        canvas.drawRoundRect(reusableRect, dp(3f), dp(3f), labelBackgroundPaint)

        labelTextPaint.color = accent
        canvas.drawText(text, x, y, labelTextPaint)
    }

    // ----------------------------------------------------------------------
    // Gestures
    // ----------------------------------------------------------------------

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (barWidth <= 0f) return false
                firstVisible += distanceX / barWidth
                userAdjustedViewport = true
                clampViewport()
                invalidate()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                // Escape hatch back to the default framing without hunting for
                // a reset button.
                resetViewport()
                return true
            }
        }
    )

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (plotWidth <= 0f) return false

                // Zoom about the pinch focus so the bar under the user's
                // fingers stays put. Zooming about the left edge feels like the
                // chart is running away from you.
                val focusFraction = ((detector.focusX - plotLeft) / plotWidth).coerceIn(0f, 1f)
                val focusIndex = firstVisible + focusFraction * visibleCount

                visibleCount /= detector.scaleFactor
                userAdjustedViewport = true
                clampViewport()

                firstVisible = focusIndex - focusFraction * visibleCount
                clampViewport()
                invalidate()
                return true
            }
        }
    )

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            // Without this, a parent ScrollView swallows the horizontal pan.
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) {
            gestureDetector.onTouchEvent(event)
        }
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            parent?.requestDisallowInterceptTouchEvent(false)
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    // ----------------------------------------------------------------------
    // Helpers
    // ----------------------------------------------------------------------

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    companion object {
        private const val DEFAULT_VISIBLE_BARS = 90
        private const val MIN_VISIBLE_BARS = 20
        private const val MAX_DEFAULT_VISIBLE_BARS = 220
        private const val PRICE_AXIS_WIDTH_DP = 66f
        private const val PRICE_AXIS_STEPS = 5
        private const val PRICE_PADDING_RATIO = 0.06
        private const val CANDLE_BODY_RATIO = 0.62f
        private const val ZONE_ALPHA = 46

        private const val KEY_SUPER = "super"
        private const val KEY_FIRST_VISIBLE = "firstVisible"
        private const val KEY_VISIBLE_COUNT = "visibleCount"
        private const val KEY_USER_ADJUSTED = "userAdjusted"
    }
}