package com.mticon.mentorapp.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.*

/**
 * EnergyCoreBgView - Animated plasma reactor core background
 *
 * Designed to sit behind a transparent icon inside a circular CardView.
 * Draws:
 * - Rotating multi-color gradient base (plasma swirl)
 * - Pulsing radial light burst from center (energy core)
 * - Micro particle sparkle field
 * - Subtle grid/mesh overlay for techy look
 * - Breathing dark vignette around edges
 */
class EnergyCoreBgView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // ============================================
    // COLOR PALETTE
    // ============================================
    private val coreColors = intArrayOf(
        Color.parseColor("#00F0FF"),  // Cyan
        Color.parseColor("#FF006E"),  // Hot pink
        Color.parseColor("#3D5AFE"),  // Electric blue
        Color.parseColor("#00E676"),  // Neon green
        Color.parseColor("#FF9100"),  // Orange
        Color.parseColor("#E040FB"),  // Purple
        Color.parseColor("#00F0FF")   // Loop back
    )

    // Current state
    private var rotationAngle = 0f
    private var colorPhase = 0f
    private var pulsePhase = 0f
    private var sparklePhase = 0f

    // Current interpolated colors
    private var color1 = coreColors[0]
    private var color2 = coreColors[2]
    private var color3 = coreColors[4]

    // ============================================
    // SPARKLE PARTICLES
    // ============================================
    private val sparkleCount = 18
    private val sparkleX = FloatArray(sparkleCount)
    private val sparkleY = FloatArray(sparkleCount)
    private val sparkleSizes = FloatArray(sparkleCount)
    private val sparklePhases = FloatArray(sparkleCount)
    private val sparkleSpeeds = FloatArray(sparkleCount)
    private var sparklesInitialized = false

    // ============================================
    // PAINTS
    // ============================================
    private val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val coreGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(20f, BlurMaskFilter.Blur.NORMAL)
    }

    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val sparkleGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL)
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.5f
    }

    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // Reusable
    private val matrix = Matrix()
    private var mainAnimator: ValueAnimator? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimation()
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    fun startAnimation() {
        if (mainAnimator?.isRunning == true) return

        mainAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                updateState()
                invalidate()
            }
        }
        mainAnimator?.start()
    }

    fun stopAnimation() {
        mainAnimator?.cancel()
        mainAnimator = null
    }

    private fun updateState() {
        val dt = 0.016f

        // Rotation - slow steady spin
        rotationAngle = (rotationAngle + dt * 20f) % 360f

        // Color cycling
        colorPhase = (colorPhase + dt * 0.06f) % 1f
        updateColors()

        // Core pulse - heartbeat-like
        pulsePhase = (pulsePhase + dt * 0.8f) % 1f

        // Sparkle twinkle
        sparklePhase = (sparklePhase + dt) % 100f
        for (i in 0 until sparkleCount) {
            sparklePhases[i] = (sparklePhases[i] + dt * sparkleSpeeds[i]) % (2f * Math.PI.toFloat())
        }
    }

    private fun updateColors() {
        val segCount = coreColors.size - 1
        val total = colorPhase * segCount
        val idx = total.toInt().coerceIn(0, segCount - 1)
        val frac = total - idx

        color1 = blendColors(coreColors[idx], coreColors[idx + 1], frac)

        val idx2 = (idx + 2) % segCount
        color2 = blendColors(coreColors[idx2], coreColors[(idx2 + 1).coerceAtMost(coreColors.size - 1)], frac)

        val idx3 = (idx + 4) % segCount
        color3 = blendColors(coreColors[idx3], coreColors[(idx3 + 1).coerceAtMost(coreColors.size - 1)], frac)
    }

    private fun initSparkles(w: Float, h: Float) {
        val random = java.util.Random(42)
        val cx = w / 2f
        val cy = h / 2f
        val maxR = min(w, h) / 2f * 0.85f

        for (i in 0 until sparkleCount) {
            // Distribute sparkles in a circular area
            val angle = random.nextFloat() * 2f * Math.PI.toFloat()
            val radius = random.nextFloat() * maxR
            sparkleX[i] = cx + radius * cos(angle)
            sparkleY[i] = cy + radius * sin(angle)
            sparkleSizes[i] = 1f + random.nextFloat() * 2.5f
            sparklePhases[i] = random.nextFloat() * 2f * Math.PI.toFloat()
            sparkleSpeeds[i] = 1.5f + random.nextFloat() * 3f
        }
        sparklesInitialized = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) / 2f

        if (!sparklesInitialized) initSparkles(w, h)

        // Clip to circle (since we're inside a circular CardView)
        val clipPath = Path()
        clipPath.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        // Layer 1: Dark base
        canvas.drawColor(Color.parseColor("#050508"))

        // Layer 2: Rotating plasma gradient
        drawPlasmaGradient(canvas, cx, cy, radius)

        // Layer 3: Center energy core pulse
        drawEnergyCore(canvas, cx, cy, radius)

        // Layer 4: Tech grid overlay
        drawTechGrid(canvas, cx, cy, radius)

        // Layer 5: Sparkle particles
        drawSparkles(canvas)

        // Layer 6: Vignette (dark edges, bright center)
        drawVignette(canvas, cx, cy, radius)

        canvas.restore()
    }

    /**
     * Rotating multi-color sweep gradient creating a plasma swirl effect
     */
    private fun drawPlasmaGradient(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        // Create a sweep gradient with current colors
        val sweepShader = SweepGradient(
            cx, cy,
            intArrayOf(
                withAlpha(color1, 120),
                withAlpha(color2, 80),
                Color.parseColor("#0A0A10"),
                withAlpha(color3, 100),
                withAlpha(color1, 60),
                Color.parseColor("#0A0A10"),
                withAlpha(color2, 90),
                withAlpha(color1, 120)
            ),
            floatArrayOf(0f, 0.15f, 0.3f, 0.45f, 0.6f, 0.75f, 0.9f, 1f)
        )

        // Rotate the gradient
        matrix.reset()
        matrix.postRotate(rotationAngle, cx, cy)
        sweepShader.setLocalMatrix(matrix)

        gradientPaint.shader = sweepShader
        canvas.drawCircle(cx, cy, radius, gradientPaint)
        gradientPaint.shader = null

        // Add a second layer rotating opposite direction for depth
        val sweepShader2 = SweepGradient(
            cx, cy,
            intArrayOf(
                Color.TRANSPARENT,
                withAlpha(color3, 40),
                Color.TRANSPARENT,
                withAlpha(color1, 50),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        )

        matrix.reset()
        matrix.postRotate(-rotationAngle * 1.3f, cx, cy)
        sweepShader2.setLocalMatrix(matrix)

        gradientPaint.shader = sweepShader2
        canvas.drawCircle(cx, cy, radius * 0.8f, gradientPaint)
        gradientPaint.shader = null
    }

    /**
     * Pulsing radial light from the center - the "reactor core" glow
     */
    private fun drawEnergyCore(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        // Heartbeat pulse calculation
        val pulse = calculatePulse(pulsePhase)
        val coreRadius = radius * (0.3f + 0.15f * pulse)
        val glowRadius = radius * (0.5f + 0.2f * pulse)

        // Outer glow
        val outerGlowShader = RadialGradient(
            cx, cy, glowRadius,
            intArrayOf(
                withAlpha(color1, (60 * pulse).toInt() + 30),
                withAlpha(color2, (30 * pulse).toInt() + 10),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        coreGlowPaint.shader = outerGlowShader
        canvas.drawCircle(cx, cy, glowRadius, coreGlowPaint)
        coreGlowPaint.shader = null

        // Inner bright core
        val coreShader = RadialGradient(
            cx, cy, coreRadius,
            intArrayOf(
                withAlpha(Color.WHITE, (180 * pulse).toInt() + 40),
                withAlpha(color1, (120 * pulse).toInt() + 30),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.4f, 1f),
            Shader.TileMode.CLAMP
        )
        corePaint.shader = coreShader
        canvas.drawCircle(cx, cy, coreRadius, corePaint)
        corePaint.shader = null

        // Tiny bright center dot
        val dotAlpha = (200 * pulse + 55).toInt().coerceIn(0, 255)
        corePaint.shader = null
        corePaint.color = withAlpha(Color.WHITE, dotAlpha)
        canvas.drawCircle(cx, cy, radius * 0.05f * (1f + 0.3f * pulse), corePaint)
    }

    /**
     * Subtle hexagonal/radial grid lines for a techy look
     */
    private fun drawTechGrid(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val gridAlpha = 18 + (8 * sin(pulsePhase * Math.PI * 2)).toInt()
        gridPaint.color = withAlpha(color1, gridAlpha.coerceIn(0, 255))

        // Concentric circles
        val ringCount = 4
        for (i in 1..ringCount) {
            val r = radius * i / (ringCount + 1)
            canvas.drawCircle(cx, cy, r, gridPaint)
        }

        // Radial lines
        val lineCount = 8
        for (i in 0 until lineCount) {
            val angle = Math.toRadians((i * 360.0 / lineCount) + rotationAngle * 0.3)
            val endX = cx + radius * 0.9f * cos(angle).toFloat()
            val endY = cy + radius * 0.9f * sin(angle).toFloat()
            val startX = cx + radius * 0.15f * cos(angle).toFloat()
            val startY = cy + radius * 0.15f * sin(angle).toFloat()
            canvas.drawLine(startX, startY, endX, endY, gridPaint)
        }
    }

    /**
     * Twinkling sparkle particles scattered across the core
     */
    private fun drawSparkles(canvas: Canvas) {
        for (i in 0 until sparkleCount) {
            val twinkle = (sin(sparklePhases[i]) * 0.5f + 0.5f)  // 0..1
            if (twinkle < 0.2f) continue  // Skip dim sparkles

            val size = sparkleSizes[i] * twinkle
            val alpha = (255 * twinkle * 0.8f).toInt().coerceIn(0, 255)

            // Choose color based on index
            val sparkColor = when (i % 4) {
                0 -> color1
                1 -> Color.WHITE
                2 -> color2
                else -> color3
            }

            // Glow behind sparkle
            sparkleGlowPaint.color = withAlpha(sparkColor, (alpha * 0.5f).toInt())
            canvas.drawCircle(sparkleX[i], sparkleY[i], size * 2.5f, sparkleGlowPaint)

            // Bright sparkle core
            sparklePaint.color = withAlpha(Color.WHITE, alpha)
            canvas.drawCircle(sparkleX[i], sparkleY[i], size * 0.6f, sparklePaint)

            // Color ring
            sparklePaint.color = withAlpha(sparkColor, (alpha * 0.7f).toInt())
            canvas.drawCircle(sparkleX[i], sparkleY[i], size, sparklePaint)

            // Cross-hair flare on brightest sparkles
            if (twinkle > 0.75f && size > 2f) {
                gridPaint.color = withAlpha(sparkColor, (alpha * 0.4f).toInt())
                gridPaint.strokeWidth = 0.5f
                val flareLen = size * 3f
                canvas.drawLine(sparkleX[i] - flareLen, sparkleY[i], sparkleX[i] + flareLen, sparkleY[i], gridPaint)
                canvas.drawLine(sparkleX[i], sparkleY[i] - flareLen, sparkleX[i], sparkleY[i] + flareLen, gridPaint)
            }
        }
    }

    /**
     * Dark vignette around edges to focus attention on center
     * and blend smoothly with the CardView border
     */
    private fun drawVignette(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val vignetteShader = RadialGradient(
            cx, cy, radius,
            intArrayOf(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
                withAlpha(Color.parseColor("#050508"), 100),
                withAlpha(Color.parseColor("#050508"), 200),
                Color.parseColor("#050508")
            ),
            floatArrayOf(0f, 0.45f, 0.7f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )
        vignettePaint.shader = vignetteShader
        canvas.drawCircle(cx, cy, radius, vignettePaint)
        vignettePaint.shader = null
    }

    // ============================================
    // PULSE CALCULATION - heartbeat style
    // ============================================
    private fun calculatePulse(phase: Float): Float {
        return when {
            phase < 0.08f -> sin(phase / 0.08f * PI.toFloat()) * 0.6f
            phase < 0.15f -> 0f
            phase < 0.25f -> sin((phase - 0.15f) / 0.1f * PI.toFloat()) * 1f
            phase < 0.4f -> {
                val t = (phase - 0.25f) / 0.15f
                (1f - t) * 0.3f
            }
            else -> 0f
        }
    }

    // ============================================
    // UTILITY
    // ============================================
    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        return Color.rgb(
            (Color.red(c1) * inv + Color.red(c2) * ratio).toInt().coerceIn(0, 255),
            (Color.green(c1) * inv + Color.green(c2) * ratio).toInt().coerceIn(0, 255),
            (Color.blue(c1) * inv + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
        )
    }
}