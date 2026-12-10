package com.mticon.mentorapp.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.core.graphics.withClip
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

/** Decorative scan beam for the candlestick artwork on the empty scanner. */
class ScanRadarView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val density = resources.displayMetrics.density
    private val inset = 4f * density
    private val tailHeight = 13f * density
    private val guide = Path()
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x7298B7A5
        style = Paint.Style.STROKE
        strokeWidth = density
        strokeCap = Paint.Cap.ROUND
    }
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD7F6E4.toInt()
        strokeWidth = density
        strokeCap = Paint.Cap.ROUND
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, -tailHeight, 0f, 0f,
            intArrayOf(Color.TRANSPARENT, 0x6296DABD), null, Shader.TileMode.CLAMP
        )
    }

    private var visible = false
    private var position = 0f
    private var strength = 0f
    private val playSweep = Runnable(::startSweep)
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1750
        interpolator = LinearInterpolator()
        addUpdateListener {
            position = it.animatedFraction
            strength = minOf(1f, position * 6f, (1f - position) * 6f)
            invalidate()
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                strength = 0f
                invalidate()
                if (canAnimate()) postDelayed(playSweep, 2300)
            }
        })
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val right = w - inset
        val bottom = h - inset
        val arm = 8f * density
        guide.rewind()
        guide.moveTo(inset, inset + arm)
        guide.lineTo(inset, inset)
        guide.lineTo(inset + arm, inset)
        guide.moveTo(right - arm, inset)
        guide.lineTo(right, inset)
        guide.lineTo(right, inset + arm)
        guide.moveTo(right, bottom - arm)
        guide.lineTo(right, bottom)
        guide.lineTo(right - arm, bottom)
        guide.moveTo(inset + arm, bottom)
        guide.lineTo(inset, bottom)
        guide.lineTo(inset, bottom - arm)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(guide, guidePaint)
        if (strength <= 0f) return

        val right = width - inset
        val y = inset + position * (height - 2f * inset)
        canvas.withClip(inset, inset, right, height - inset) {
            translate(0f, y)
            glow.alpha = (strength * 255f).toInt()
            beamPaint.alpha = (strength * 215f).toInt()
            drawRect(inset, -tailHeight, right, 0f, glow)
            drawLine(inset, 0f, right, 0f, beamPaint)
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (visible == isVisible) return
        visible = isVisible
        if (canAnimate()) {
            postDelayed(playSweep, 350)
        } else {
            stopSweep()
        }
    }

    override fun onDetachedFromWindow() {
        visible = false
        stopSweep()
        super.onDetachedFromWindow()
    }

    private fun startSweep() {
        if (canAnimate()) animator.start()
    }

    private fun stopSweep() {
        removeCallbacks(playSweep)
        animator.cancel()
    }

    private fun canAnimate(): Boolean = visible && isAttachedToWindow && !reducedMotion() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled())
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
