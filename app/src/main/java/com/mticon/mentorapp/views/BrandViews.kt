package com.mticon.mentorapp.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.UiStyle
import kotlin.math.min

private fun View.reducedMotion() = UiStyle.motionStyle(context) == UiStyle.MotionStyle.REDUCED

/**
 * Animated backdrop for the live bot panel: a slow drifting glow in the theme's
 * primary colour over the card colour. The animator runs only while VISIBLE.
 */
class AiPanelBgView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private var phase = 0f
    private var primary = Color.CYAN
    private var card = Color.DKGRAY
    private val radius = 16f * resources.displayMetrics.density

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 9000
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    init {
        readTheme()
    }

    /** Re-reads the palette; call after a theme change. */
    fun readTheme() {
        val c = ThemeHelper.colors(context)
        primary = c.primary
        card = c.cardBackground
        stroke.strokeWidth = 1f * resources.displayMetrics.density
        stroke.color = ThemeHelper.adjustColorAlpha(primary, 0.45f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        fill.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            ThemeHelper.lightenColor(card, 0.05f), ThemeHelper.darkenColor(card, 0.85f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, fill)

        val cx = width * (0.15f + 0.7f * phase)
        val r = (width.coerceAtLeast(1)) * 0.6f
        glow.shader = RadialGradient(
            cx, height * 0.2f, r,
            ThemeHelper.adjustColorAlpha(primary, 0.28f), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, glow)
        canvas.drawRoundRect(rect, radius, radius, stroke)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && !reducedMotion()) {
            if (!animator.isStarted) animator.start()
        } else {
            animator.cancel()
        }
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}

/** A small status dot that pulses while [isLive]. */
class LiveStatusDot @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pulse = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
    }

    var isLive: Boolean = false
        set(value) {
            field = value
            if (value && isAttachedToWindow && !reducedMotion()) animator.start() else animator.cancel()
            invalidate()
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isLive && !reducedMotion()) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f
        val color = if (isLive) Color.parseColor("#00E676") else Color.parseColor("#FFB300")
        if (isLive) {
            paint.color = ThemeHelper.adjustColorAlpha(color, 0.45f * (1f - pulse))
            canvas.drawCircle(cx, cy, r * (0.5f + 0.5f * pulse), paint)
        }
        paint.color = color
        canvas.drawCircle(cx, cy, r * 0.5f, paint)
    }
}

/** Radar sweep drawn over the chart preview while a scan runs. */
class ScanRadarView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }
    private var angle = 0f
    private var scanY = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2200
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val f = it.animatedValue as Float
            angle = f * 360f
            scanY = f
            invalidate()
        }
    }

    var isScanning: Boolean = false
        set(value) {
            field = value
            visibility = if (value) VISIBLE else GONE
            if (value) animator.start() else animator.cancel()
        }

    init {
        visibility = GONE
    }

    override fun onDraw(canvas: Canvas) {
        if (!isScanning) return
        val primary = ThemeHelper.colors(context).primary
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) * 0.45f

        canvas.save()
        canvas.rotate(angle, cx, cy)
        sweep.shader = SweepGradient(
            cx, cy,
            intArrayOf(Color.TRANSPARENT, ThemeHelper.adjustColorAlpha(primary, 0.35f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.12f, 0.25f)
        )
        canvas.drawCircle(cx, cy, r, sweep)
        canvas.restore()

        line.color = ThemeHelper.adjustColorAlpha(primary, 0.85f)
        val y = height * scanY
        canvas.drawLine(0f, y, width.toFloat(), y, line)
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}

/** Circular confidence gauge (0–100) that animates to its value. */
class ConfidenceGaugeView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val density = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#22FFFFFF")
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val rect = RectF()
    private var shown = 0f
    private var target = 0

    fun setConfidence(value: Int) {
        target = value.coerceIn(0, 100)
        if (reducedMotion()) {
            shown = target.toFloat(); invalidate(); return
        }
        ValueAnimator.ofFloat(0f, target.toFloat()).apply {
            duration = 900
            interpolator = DecelerateInterpolator()
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun colorFor(v: Int): Int = when {
        v >= 75 -> Color.parseColor("#00E676")
        v >= 55 -> ThemeHelper.colors(context).primary
        v >= 40 -> Color.parseColor("#FFD600")
        else -> Color.parseColor("#FF5252")
    }

    override fun onDraw(canvas: Canvas) {
        val pad = track.strokeWidth
        rect.set(pad, pad, width - pad, height - pad)
        canvas.drawArc(rect, 135f, 270f, false, track)
        arc.color = colorFor(target)
        canvas.drawArc(rect, 135f, 270f * (shown / 100f), false, arc)
        text.textSize = min(width, height) * 0.26f
        val y = height / 2f - (text.descent() + text.ascent()) / 2f
        canvas.drawText("${shown.toInt()}%", width / 2f, y, text)
    }
}
