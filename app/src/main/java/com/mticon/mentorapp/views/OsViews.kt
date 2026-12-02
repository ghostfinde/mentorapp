package com.mticon.mentorapp.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.UiStyle
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Mentor OS backdrop: three soft light fields in the mentor's colours drifting
 * slowly over the skin's background, plus a faint star grain. Animates only
 * while visible, and holds still under the "Reduced" motion style.
 */
class AuroraView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    /** aurora | stars | gradient | solid — from the mentor's portal layout. Declared before init. */
    private var mode = "aurora"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val star = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var base = Color.BLACK
    private var c1 = Color.CYAN
    private var c2 = Color.BLUE
    private var c3 = Color.MAGENTA
    private val stars = FloatArray(90).also { a ->
        val r = java.util.Random(7)
        for (i in a.indices) a[i] = r.nextFloat()
    }

    private val animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 26_000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }

    init {
        readTheme()
    }

    fun readTheme() {
        mode = com.mticon.mentorapp.tenant.ThemeManager.layout(context).background
        val c = ThemeHelper.colors(context)
        base = c.background
        c1 = c.primary
        c2 = c.secondary
        c3 = c.accent
        invalidate()
    }

    private fun blob(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int, alpha: Float) {
        paint.shader = RadialGradient(
            cx, cy, r.coerceAtLeast(1f),
            intArrayOf(ThemeHelper.adjustColorAlpha(color, alpha), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, paint)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(base)
        val w = width.toFloat()
        val h = height.toFloat()
        if (mode == "solid") return
        if (mode == "gradient") {
            paint.shader = android.graphics.LinearGradient(0f, 0f, w, h,
                intArrayOf(ThemeHelper.adjustColorAlpha(c1, 0.28f), Color.TRANSPARENT, ThemeHelper.adjustColorAlpha(c3, 0.16f)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
            return
        }
        if (mode == "stars") { drawStars(canvas, w, h); return }
        val r = maxOf(w, h) * 0.55f
        blob(canvas, w * (0.15f + 0.12f * sin(t)), h * (0.12f + 0.06f * cos(t * 0.8f)), r, c1, 0.30f)
        blob(canvas, w * (0.95f + 0.10f * cos(t * 0.7f)), h * (0.42f + 0.10f * sin(t * 0.9f)), r * 0.9f, c2, 0.22f)
        blob(canvas, w * (0.35f + 0.15f * sin(t * 0.6f + 1f)), h * (0.92f + 0.05f * cos(t)), r, c3, 0.16f)

        drawStars(canvas, w, h)
    }

    private fun drawStars(canvas: Canvas, w: Float, h: Float) {
        // Star grain: fixed points that breathe slightly.
        for (i in 0 until stars.size / 3) {
            val x = stars[i * 3] * w
            val y = stars[i * 3 + 1] * h
            val tw = 0.25f + 0.25f * sin(t * 2f + stars[i * 3 + 2] * 6f)
            star.color = ThemeHelper.adjustColorAlpha(Color.WHITE, tw)
            canvas.drawCircle(x, y, 1.1f * resources.displayMetrics.density, star)
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        val animated = mode == "aurora" || mode == "stars"
        if (isVisible && animated && UiStyle.motionStyle(context) != UiStyle.MotionStyle.REDUCED) {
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

/**
 * Orbital rings: two counter-rotating dashed arcs, a sweeping highlight and a
 * glowing core. [active] speeds it up and brightens it (engine running).
 */
class OrbitView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val d = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        maskFilter = BlurMaskFilter(6f * resources.displayMetrics.density, BlurMaskFilter.Blur.NORMAL)
    }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()
    private var a = 0f

    var active: Boolean = false
        set(value) { field = value; invalidate() }

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 9000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { a = it.animatedValue as Float; invalidate() }
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null) // BlurMaskFilter needs software
    }

    override fun onDraw(canvas: Canvas) {
        val c = ThemeHelper.colors(context)
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 8f * d
        val speed = if (active) 2.2f else 1f
        val rot = a * speed

        // Core glow
        core.shader = RadialGradient(
            cx, cy, r * 0.62f,
            intArrayOf(ThemeHelper.adjustColorAlpha(c.primary, if (active) 0.55f else 0.30f), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 0.62f, core)

        // Outer ring with a sweeping highlight
        oval.set(cx - r, cy - r, cx + r, cy + r)
        ring.strokeWidth = 1.2f * d
        ring.shader = null
        ring.color = ThemeHelper.adjustColorAlpha(Color.WHITE, 0.12f)
        canvas.drawOval(oval, ring)
        glow.strokeWidth = 3f * d
        glow.color = ThemeHelper.adjustColorAlpha(c.primary, if (active) 0.95f else 0.65f)
        canvas.drawArc(oval, rot, 70f, false, glow)
        ring.strokeWidth = 2.4f * d
        ring.color = c.primary
        canvas.drawArc(oval, rot, 70f, false, ring)

        // Middle dashed ring, counter-rotating
        val r2 = r * 0.78f
        oval.set(cx - r2, cy - r2, cx + r2, cy + r2)
        ring.strokeWidth = 1.6f * d
        ring.shader = SweepGradient(cx, cy, intArrayOf(Color.TRANSPARENT, c.accent, Color.TRANSPARENT), null)
        canvas.save()
        canvas.rotate(-rot * 1.4f, cx, cy)
        for (i in 0 until 12) canvas.drawArc(oval, i * 30f, 14f, false, ring)
        canvas.restore()
        ring.shader = null

        // Satellite dot
        val sr = r * 0.9f
        val ang = Math.toRadians((rot * 1.8f).toDouble())
        core.shader = null
        core.color = c.accent
        canvas.drawCircle(cx + (sr * cos(ang)).toFloat(), cy + (sr * sin(ang)).toFloat(), 3f * d, core)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && UiStyle.motionStyle(context) != UiStyle.MotionStyle.REDUCED) {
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
