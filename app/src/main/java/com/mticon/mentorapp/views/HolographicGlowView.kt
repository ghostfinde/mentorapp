package com.mticon.mentorapp.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.*

/**
 * HolographicGlowView - A futuristic sci-fi holographic effect view
 *
 * Draws around a central icon:
 * - 3 rotating arc segments at different speeds (targeting system look)
 * - Energy ripple rings that expand outward and fade (sonar pulse)
 * - Orbiting particles with glow trails
 * - Neon color cycling (cyan → magenta → electric blue → green)
 * - Heartbeat pulse on scale
 * - Inner scanning line sweep
 */
class HolographicGlowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // ============================================
    // COLOR PALETTE - Cyberpunk neon
    // ============================================
    private val neonColors = intArrayOf(
        Color.parseColor("#00F0FF"),  // Cyan
        Color.parseColor("#FF006E"),  // Hot pink / Magenta
        Color.parseColor("#3D5AFE"),  // Electric blue
        Color.parseColor("#00E676"),  // Neon green
        Color.parseColor("#FF9100"),  // Neon orange
        Color.parseColor("#00F0FF")   // Back to cyan for smooth loop
    )

    // Current interpolated colors
    private var primaryNeon = neonColors[0]
    private var secondaryNeon = neonColors[1]
    private var tertiaryNeon = neonColors[2]

    // ============================================
    // ANIMATION STATE
    // ============================================
    private var masterTime = 0f          // 0..1 loops continuously
    private var colorPhase = 0f          // 0..1 for color cycling
    private var heartbeatPhase = 0f      // 0..1 for heartbeat timing
    private var ripplePhase = 0f         // 0..1 for ripple expansion

    // Rotating arcs
    private var arc1Angle = 0f
    private var arc2Angle = 120f
    private var arc3Angle = 240f

    // Orbiting particles
    private val particleCount = 8
    private val particleAngles = FloatArray(particleCount) { it * (360f / particleCount) }
    private val particleRadiusOffsets = FloatArray(particleCount) { (Math.random() * 0.15f + 0.85f).toFloat() }
    private val particleSizes = FloatArray(particleCount) { (Math.random() * 2f + 1.5f).toFloat() }

    // Ripple rings
    private val rippleCount = 3
    private val ripplePhases = FloatArray(rippleCount) { it * (1f / rippleCount) }

    // Scanning line
    private var scanAngle = 0f

    // Heartbeat
    private var heartbeatScale = 1f
    private var isBeating = false

    // ============================================
    // PAINTS
    // ============================================
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        strokeCap = Paint.Cap.ROUND
    }

    private val arcGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        maskFilter = BlurMaskFilter(8f, BlurMaskFilter.Blur.NORMAL)
    }

    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }

    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val particleGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
    }

    private val particleTrailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        strokeCap = Paint.Cap.ROUND
    }

    private val scanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }

    private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        maskFilter = BlurMaskFilter(15f, BlurMaskFilter.Blur.OUTER)
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // Reusable objects
    private val arcRect = RectF()
    private val centerPoint = PointF()

    // Animator
    private var mainAnimator: ValueAnimator? = null

    // ============================================
    // LIFECYCLE
    // ============================================

    init {
        // Enable hardware layer for blur effects on supported devices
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
            duration = 16L  // ~60fps
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                updateAnimationState()
                invalidate()
            }
        }
        mainAnimator?.start()
    }

    fun stopAnimation() {
        mainAnimator?.cancel()
        mainAnimator = null
    }

    // ============================================
    // ANIMATION UPDATE
    // ============================================

    private fun updateAnimationState() {
        val dt = 0.016f  // ~16ms per frame

        // Master time - continuous loop
        masterTime = (masterTime + dt * 0.1f) % 1f

        // Color cycling - slow smooth transition
        colorPhase = (colorPhase + dt * 0.08f) % 1f
        updateColors()

        // Rotating arcs - different speeds, different directions
        arc1Angle = (arc1Angle + dt * 45f) % 360f     // Slow clockwise
        arc2Angle = (arc2Angle - dt * 72f + 360f) % 360f  // Medium counter-clockwise
        arc3Angle = (arc3Angle + dt * 30f) % 360f     // Slowest clockwise

        // Orbiting particles
        for (i in 0 until particleCount) {
            val speed = 25f + (i % 3) * 12f  // Vary speeds
            val direction = if (i % 2 == 0) 1f else -1f
            particleAngles[i] = (particleAngles[i] + dt * speed * direction + 360f) % 360f
        }

        // Ripple expansion
        ripplePhase = (ripplePhase + dt * 0.4f) % 1f
        for (i in 0 until rippleCount) {
            ripplePhases[i] = (ripplePhases[i] + dt * 0.4f) % 1f
        }

        // Scanning line - full rotation
        scanAngle = (scanAngle + dt * 90f) % 360f

        // Heartbeat - lub-DUB pattern
        heartbeatPhase = (heartbeatPhase + dt * 0.7f) % 1f
        heartbeatScale = calculateHeartbeat(heartbeatPhase)
    }

    /**
     * Calculate heartbeat scale using a lub-DUB pattern
     * 0.0-0.1: first beat (lub)
     * 0.1-0.15: small rest
     * 0.15-0.3: second beat (DUB - stronger)
     * 0.3-1.0: rest
     */
    private fun calculateHeartbeat(phase: Float): Float {
        return when {
            phase < 0.05f -> {
                // Lub - quick rise
                1f + 0.04f * sin(phase / 0.05f * PI.toFloat())
            }
            phase < 0.1f -> {
                // Lub - fall back
                1f + 0.02f * sin((phase - 0.05f) / 0.05f * PI.toFloat())
            }
            phase < 0.15f -> {
                // Small rest
                1f
            }
            phase < 0.22f -> {
                // DUB - stronger rise
                1f + 0.07f * sin((phase - 0.15f) / 0.07f * PI.toFloat())
            }
            phase < 0.32f -> {
                // DUB - fall back with slight overshoot
                val t = (phase - 0.22f) / 0.1f
                1f + 0.03f * (1f - t) * cos(t * PI.toFloat() * 0.5f)
            }
            else -> 1f  // Rest
        }
    }

    private fun updateColors() {
        val segmentCount = neonColors.size - 1
        val totalPhase = colorPhase * segmentCount

        val index = totalPhase.toInt().coerceIn(0, segmentCount - 1)
        val fraction = totalPhase - index

        primaryNeon = blendColors(neonColors[index], neonColors[index + 1], fraction)

        val secondIndex = ((index + 2) % segmentCount)
        secondaryNeon = blendColors(neonColors[secondIndex], neonColors[(secondIndex + 1) % neonColors.size], fraction)

        val thirdIndex = ((index + 4) % segmentCount)
        tertiaryNeon = blendColors(neonColors[thirdIndex], neonColors[(thirdIndex + 1) % neonColors.size], fraction)
    }

    private fun blendColors(color1: Int, color2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val r = (Color.red(color1) * inv + Color.red(color2) * ratio).toInt()
        val g = (Color.green(color1) * inv + Color.green(color2) * ratio).toInt()
        val b = (Color.blue(color1) * inv + Color.blue(color2) * ratio).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    // ============================================
    // DRAWING
    // ============================================

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height / 2f
        centerPoint.set(cx, cy)

        val baseRadius = min(width, height) / 2f * 0.52f  // Icon radius
        val maxRadius = min(width, height) / 2f * 0.95f

        // Apply heartbeat scale to entire canvas
        canvas.save()
        canvas.scale(heartbeatScale, heartbeatScale, cx, cy)

        // Layer 1: Inner glow circle (closest to icon)
        drawInnerGlow(canvas, cx, cy, baseRadius)

        // Layer 2: Scanning sweep line
        drawScanLine(canvas, cx, cy, baseRadius, maxRadius * 0.85f)

        // Layer 3: Rotating arc segments
        drawRotatingArcs(canvas, cx, cy, baseRadius, maxRadius)

        // Layer 4: Energy ripple rings
        drawEnergyRipples(canvas, cx, cy, baseRadius, maxRadius)

        // Layer 5: Orbiting particles with trails
        drawOrbitingParticles(canvas, cx, cy, baseRadius, maxRadius)

        // Layer 6: Corner accent dots (HUD-style)
        drawHudAccents(canvas, cx, cy, baseRadius)

        canvas.restore()
    }

    /**
     * Draw inner neon glow circle hugging the icon
     */
    private fun drawInnerGlow(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val glowRadius = radius + 4f
        val alpha = (150 + 50 * sin(masterTime * PI.toFloat() * 4)).toInt()

        innerGlowPaint.color = withAlpha(primaryNeon, alpha)
        canvas.drawCircle(cx, cy, glowRadius, innerGlowPaint)

        // Second subtle glow layer
        innerGlowPaint.color = withAlpha(secondaryNeon, alpha / 3)
        innerGlowPaint.maskFilter = BlurMaskFilter(25f, BlurMaskFilter.Blur.OUTER)
        canvas.drawCircle(cx, cy, glowRadius + 3f, innerGlowPaint)
        innerGlowPaint.maskFilter = BlurMaskFilter(15f, BlurMaskFilter.Blur.OUTER)
    }

    /**
     * Draw a scanning sweep line (like radar)
     */
    private fun drawScanLine(canvas: Canvas, cx: Float, cy: Float, innerR: Float, outerR: Float) {
        val sweepAngle = 60f  // Width of the sweep
        val startAngle = scanAngle

        // Create gradient sweep shader
        val endX = cx + outerR * cos(Math.toRadians(startAngle.toDouble())).toFloat()
        val endY = cy + outerR * sin(Math.toRadians(startAngle.toDouble())).toFloat()

        scanPaint.shader = LinearGradient(
            cx, cy, endX, endY,
            intArrayOf(
                Color.TRANSPARENT,
                withAlpha(primaryNeon, 40),
                withAlpha(primaryNeon, 15),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.3f, 0.7f, 1f),
            Shader.TileMode.CLAMP
        )

        arcRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        scanPaint.style = Paint.Style.FILL
        canvas.drawArc(arcRect, startAngle, sweepAngle, true, scanPaint)
        scanPaint.shader = null
        scanPaint.style = Paint.Style.STROKE
    }

    /**
     * Draw 3 rotating arc segments with glow - the "targeting system" look
     */
    private fun drawRotatingArcs(canvas: Canvas, cx: Float, cy: Float, innerR: Float, outerR: Float) {
        // Arc 1: Outer, slow, primary color
        drawSingleArc(canvas, cx, cy, outerR * 0.92f, arc1Angle, 70f, primaryNeon, 2.5f)
        drawSingleArc(canvas, cx, cy, outerR * 0.92f, arc1Angle + 180f, 40f, primaryNeon, 2.5f)

        // Arc 2: Middle, medium speed, secondary color
        drawSingleArc(canvas, cx, cy, outerR * 0.78f, arc2Angle, 55f, secondaryNeon, 2f)
        drawSingleArc(canvas, cx, cy, outerR * 0.78f, arc2Angle + 140f, 35f, secondaryNeon, 2f)
        drawSingleArc(canvas, cx, cy, outerR * 0.78f, arc2Angle + 260f, 25f, secondaryNeon, 2f)

        // Arc 3: Inner, slowest, tertiary color
        drawSingleArc(canvas, cx, cy, outerR * 0.65f, arc3Angle, 45f, tertiaryNeon, 1.5f)
        drawSingleArc(canvas, cx, cy, outerR * 0.65f, arc3Angle + 120f, 30f, tertiaryNeon, 1.5f)
        drawSingleArc(canvas, cx, cy, outerR * 0.65f, arc3Angle + 240f, 50f, tertiaryNeon, 1.5f)
    }

    private fun drawSingleArc(
        canvas: Canvas, cx: Float, cy: Float,
        radius: Float, startAngle: Float, sweepAngle: Float,
        color: Int, width: Float
    ) {
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        // Glow layer
        arcGlowPaint.color = withAlpha(color, 80)
        arcGlowPaint.strokeWidth = width * 3f
        canvas.drawArc(arcRect, startAngle, sweepAngle, false, arcGlowPaint)

        // Main arc
        arcPaint.color = withAlpha(color, 220)
        arcPaint.strokeWidth = width
        canvas.drawArc(arcRect, startAngle, sweepAngle, false, arcPaint)

        // Bright endpoint dots
        val endAngle = Math.toRadians((startAngle + sweepAngle).toDouble())
        val ex = cx + radius * cos(endAngle).toFloat()
        val ey = cy + radius * sin(endAngle).toFloat()
        dotPaint.color = Color.WHITE
        canvas.drawCircle(ex, ey, width * 0.8f, dotPaint)
        dotPaint.color = withAlpha(color, 180)
        canvas.drawCircle(ex, ey, width * 1.5f, dotPaint)
    }

    /**
     * Draw energy ripple rings expanding outward
     */
    private fun drawEnergyRipples(canvas: Canvas, cx: Float, cy: Float, innerR: Float, outerR: Float) {
        for (i in 0 until rippleCount) {
            val phase = ripplePhases[i]
            val radius = innerR + (outerR - innerR) * phase
            val alpha = ((1f - phase) * 120).toInt().coerceIn(0, 255)

            if (alpha > 5) {
                ripplePaint.color = withAlpha(primaryNeon, alpha)
                ripplePaint.strokeWidth = (2.5f * (1f - phase)).coerceAtLeast(0.5f)
                canvas.drawCircle(cx, cy, radius, ripplePaint)
            }
        }
    }

    /**
     * Draw orbiting particles with glow trails
     */
    private fun drawOrbitingParticles(canvas: Canvas, cx: Float, cy: Float, innerR: Float, outerR: Float) {
        for (i in 0 until particleCount) {
            val angle = Math.toRadians(particleAngles[i].toDouble())
            val orbitRadius = (innerR + (outerR - innerR) * 0.55f) * particleRadiusOffsets[i]

            val px = cx + orbitRadius * cos(angle).toFloat()
            val py = cy + orbitRadius * sin(angle).toFloat()
            val size = particleSizes[i] * resources.displayMetrics.density * 0.5f

            // Choose color based on particle index
            val color = when (i % 3) {
                0 -> primaryNeon
                1 -> secondaryNeon
                else -> tertiaryNeon
            }

            // Trail (short arc behind the particle)
            val trailLength = 15f + (i % 4) * 5f
            val trailStartAngle = particleAngles[i] - trailLength * (if (i % 2 == 0) 1f else -1f)
            val trailSweep = trailLength * (if (i % 2 == 0) 1f else -1f)

            arcRect.set(cx - orbitRadius, cy - orbitRadius, cx + orbitRadius, cy + orbitRadius)
            particleTrailPaint.color = withAlpha(color, 60)
            particleTrailPaint.strokeWidth = size * 0.6f
            canvas.drawArc(arcRect, trailStartAngle, trailSweep, false, particleTrailPaint)

            // Outer glow
            particleGlowPaint.color = withAlpha(color, 80)
            canvas.drawCircle(px, py, size * 3f, particleGlowPaint)

            // Particle core
            particlePaint.color = Color.WHITE
            canvas.drawCircle(px, py, size * 0.7f, particlePaint)

            // Particle color ring
            particlePaint.color = withAlpha(color, 200)
            canvas.drawCircle(px, py, size, particlePaint)
        }
    }

    /**
     * Draw HUD-style accent marks at cardinal positions
     */
    private fun drawHudAccents(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val hudRadius = radius + 2f
        val tickLength = 4f
        val pulse = (sin(masterTime * PI.toFloat() * 6) * 0.5f + 0.5f)

        // Draw small tick marks at 0, 90, 180, 270 degrees
        for (angleDeg in intArrayOf(0, 90, 180, 270)) {
            val angleRad = Math.toRadians(angleDeg.toDouble())
            val innerX = cx + hudRadius * cos(angleRad).toFloat()
            val innerY = cy + hudRadius * sin(angleRad).toFloat()
            val outerX = cx + (hudRadius + tickLength) * cos(angleRad).toFloat()
            val outerY = cy + (hudRadius + tickLength) * sin(angleRad).toFloat()

            arcPaint.color = withAlpha(primaryNeon, (180 + 75 * pulse).toInt())
            arcPaint.strokeWidth = 1.5f
            canvas.drawLine(innerX, innerY, outerX, outerY, arcPaint)
        }

        // Micro dots between ticks
        for (angleDeg in intArrayOf(45, 135, 225, 315)) {
            val angleRad = Math.toRadians(angleDeg.toDouble())
            val dx = cx + (hudRadius + 2f) * cos(angleRad).toFloat()
            val dy = cy + (hudRadius + 2f) * sin(angleRad).toFloat()

            dotPaint.color = withAlpha(secondaryNeon, (120 + 80 * pulse).toInt())
            canvas.drawCircle(dx, dy, 1.2f, dotPaint)
        }
    }

    // ============================================
    // UTILITY
    // ============================================

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(
            alpha.coerceIn(0, 255),
            Color.red(color),
            Color.green(color),
            Color.blue(color)
        )
    }

    /**
     * Allow external theme color override
     */
    fun setThemeColors(primary: Int, secondary: Int, accent: Int) {
        neonColors[0] = primary
        neonColors[1] = secondary
        neonColors[2] = accent
        // Keep the rest for variety
    }
}