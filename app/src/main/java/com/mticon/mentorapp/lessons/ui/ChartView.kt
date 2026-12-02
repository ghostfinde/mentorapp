package com.mticon.mentorapp.lessons.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.mticon.mentorapp.lessons.data.Annotation
import com.mticon.mentorapp.lessons.data.AnnotationType
import com.mticon.mentorapp.lessons.data.Chart
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Candlestick chart for technical lessons.
 *
 * Supports a hidden tail (PREDICT cards reveal candles after the student
 * guesses), animated annotations, and a tap-to-draw horizontal line (TAP_DRAW).
 */
class ChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val d = resources.displayMetrics.density
    private var chart: Chart? = null
    private var visibleCount = 0
    private val annotations = mutableListOf<Annotation>()
    private var annotationProgress = 1f
    private var tapDrawEnabled = false
    private var userLinePrice: Float? = null

    /** Called with the price of the student's line whenever they tap / drag. */
    var onUserLine: ((Float) -> Unit)? = null

    private val bull = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22C55E") }
    private val bear = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EF4444") }
    private val wick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.2f * d }
    private val grid = Paint().apply { color = Color.parseColor("#14FFFFFF"); strokeWidth = 1f }
    private val annot = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2f * d; style = Paint.Style.STROKE }
    private val zone = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f * d; isFakeBoldText = true }
    private val userLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        strokeWidth = 2f * d
        pathEffect = DashPathEffect(floatArrayOf(10f * d, 6f * d), 0f)
    }
    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#94A3B8"); textSize = 10f * d }

    private var minP = 0f
    private var maxP = 1f

    fun setChart(c: Chart) {
        chart = c
        visibleCount = if (c.hiddenFromIndex in 1 until c.candles.size) c.hiddenFromIndex else c.candles.size
        annotations.clear()
        annotations.addAll(c.annotations)
        computeRange()
        invalidate()
    }

    private fun computeRange() {
        val c = chart ?: return
        var lo = c.candles.minOfOrNull { it.l } ?: 0f
        var hi = c.candles.maxOfOrNull { it.h } ?: 1f
        (c.annotations).forEach { a ->
            listOf(a.price, a.p1, a.p2, a.priceTop, a.priceBottom).filter { it > 0f }.forEach {
                lo = min(lo, it); hi = max(hi, it)
            }
        }
        val pad = (hi - lo) * 0.08f
        minP = lo - pad
        maxP = hi + pad
        if (maxP <= minP) maxP = minP + 1f
    }

    /** Animates the hidden candles in, then calls [onDone]. */
    fun revealRemaining(onDone: () -> Unit) {
        val c = chart ?: return onDone()
        val start = visibleCount
        val end = c.candles.size
        if (start >= end) return onDone()
        ValueAnimator.ofInt(start, end).apply {
            duration = (end - start) * 140L
            addUpdateListener { visibleCount = it.animatedValue as Int; invalidate() }
            doOnEnd(onDone)
            start()
        }
    }

    fun addAnnotations(list: List<Annotation>, animate: Boolean) {
        annotations.addAll(list)
        if (!animate) { invalidate(); return }
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 500
            interpolator = DecelerateInterpolator()
            addUpdateListener { annotationProgress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun enableTapDraw(enabled: Boolean) {
        tapDrawEnabled = enabled
    }

    /** True when the student's line is within [tolerance] of [targetPrice] (falls back to 1.5% of range). */
    fun toleranceMatches(targetPrice: Float, tolerance: Float): Boolean {
        val p = userLinePrice ?: return false
        val tol = if (tolerance > 0f) tolerance else (maxP - minP) * 0.015f
        return abs(p - targetPrice) <= tol
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!tapDrawEnabled) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val price = yToPrice(event.y)
                userLinePrice = price
                onUserLine?.invoke(price)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun plotTop() = paddingTop + 14f * d
    private fun plotBottom() = height - paddingBottom - 4f * d
    private fun plotLeft() = paddingLeft.toFloat()
    private fun plotRight() = width - paddingRight - 4f * d

    private fun priceToY(p: Float): Float =
        plotBottom() - (p - minP) / (maxP - minP) * (plotBottom() - plotTop())

    private fun yToPrice(y: Float): Float =
        minP + (plotBottom() - y.coerceIn(plotTop(), plotBottom())) / (plotBottom() - plotTop()) * (maxP - minP)

    private fun indexToX(i: Int, n: Int): Float {
        val w = (plotRight() - plotLeft()) / max(n, 1)
        return plotLeft() + w * i + w / 2f
    }

    override fun onDraw(canvas: Canvas) {
        val c = chart ?: return
        val n = c.candles.size
        if (n == 0) return

        for (k in 1..3) {
            val y = plotTop() + (plotBottom() - plotTop()) * k / 4f
            canvas.drawLine(plotLeft(), y, plotRight(), y, grid)
        }
        canvas.drawText("${c.symbol} · ${c.timeframe}", plotLeft() + 4f * d, paddingTop + 10f * d, title)

        val bodyW = (plotRight() - plotLeft()) / n * 0.62f
        for (i in 0 until min(visibleCount, n)) {
            val k = c.candles[i]
            val x = indexToX(i, n)
            val p = if (k.c >= k.o) bull else bear
            wick.color = p.color
            canvas.drawLine(x, priceToY(k.h), x, priceToY(k.l), wick)
            val top = priceToY(max(k.o, k.c))
            val bot = priceToY(min(k.o, k.c)).let { if (abs(it - top) < 1f) top + 1f else it }
            canvas.drawRect(x - bodyW / 2, top, x + bodyW / 2, bot, p)
        }

        annotations.forEach { drawAnnotation(canvas, it, n) }

        userLinePrice?.let {
            val y = priceToY(it)
            canvas.drawLine(plotLeft(), y, plotRight(), y, userLine)
        }
    }

    private fun drawAnnotation(canvas: Canvas, a: Annotation, n: Int) {
        val color = runCatching { Color.parseColor(a.color) }.getOrDefault(Color.parseColor("#F59E0B"))
        val alpha = (255 * (if (a.animate) annotationProgress else 1f)).toInt().coerceIn(0, 255)
        annot.color = color; annot.alpha = alpha
        label.color = color; label.alpha = alpha
        when (a.type) {
            AnnotationType.HLINE -> {
                val y = priceToY(a.price)
                canvas.drawLine(plotLeft(), y, plotLeft() + (plotRight() - plotLeft()) * annotationProgress, y, annot)
                a.label?.let { canvas.drawText(it, plotLeft() + 4f * d, y - 4f * d, label) }
            }
            AnnotationType.TRENDLINE -> {
                if (a.i1 < 0 || a.i2 < 0) return
                val x1 = indexToX(a.i1, n); val y1 = priceToY(a.p1)
                val x2 = indexToX(a.i2, n); val y2 = priceToY(a.p2)
                canvas.drawLine(x1, y1, x1 + (x2 - x1) * annotationProgress, y1 + (y2 - y1) * annotationProgress, annot)
                a.label?.let { canvas.drawText(it, x2 + 4f * d, y2, label) }
            }
            AnnotationType.ZONE -> {
                zone.color = color
                zone.alpha = (60 * annotationProgress).toInt()
                canvas.drawRect(plotLeft(), priceToY(a.priceTop), plotRight(), priceToY(a.priceBottom), zone)
                a.label?.let { canvas.drawText(it, plotLeft() + 4f * d, priceToY(a.priceTop) + 12f * d, label) }
            }
            AnnotationType.ARROW -> {
                val i = if (a.i1 >= 0) a.i1 else n - 1
                val x = indexToX(i, n)
                val y = priceToY(if (a.price > 0) a.price else a.p1)
                val s = 7f * d
                val path = Path().apply {
                    moveTo(x, y); lineTo(x - s, y + s * 1.6f); lineTo(x + s, y + s * 1.6f); close()
                }
                zone.color = color; zone.alpha = alpha
                canvas.drawPath(path, zone)
                a.label?.let { canvas.drawText(it, x + s * 1.4f, y + s, label) }
            }
            AnnotationType.LABEL -> {
                val i = if (a.i1 >= 0) a.i1 else 0
                a.label?.let { canvas.drawText(it, indexToX(i, n), priceToY(if (a.price > 0) a.price else a.p1), label) }
            }
        }
    }

    private fun ValueAnimator.doOnEnd(block: () -> Unit) {
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) = block()
        })
    }
}
