package com.mticon.mentorapp.lessons.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.mticon.mentorapp.lessons.data.TradeSim
import com.mticon.mentorapp.lessons.data.TradeSimMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

/**
 * A simplified, interactive trade screen. Draws an animated price line, an entry
 * line, take-profit (green) and stop-loss (red) lines, Buy/Sell buttons and a
 * coach-mark bubble. Self-contained custom View (handles its own touches).
 */
class TradeSimView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, d: Int = 0
) : View(context, attrs, d) {

    private val cInk = Color.parseColor("#1E293B")
    private val cMuted = Color.parseColor("#64748B")
    private val cBlue = Color.parseColor("#2563EB")
    private val cGreen = Color.parseColor("#16A34A")
    private val cRed = Color.parseColor("#EF4444")
    private val cGrid = Color.parseColor("#E2E8F0")
    private val cBubble = Color.parseColor("#1E293B")

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2.5f) }
    private val area = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

    private var sim = TradeSim()
    private val history = ArrayList<Float>()   // past prices (fixed)
    private val future = ArrayList<Float>()     // animated forward prices
    private var reveal = 0f                      // 0..1 reveal of future
    private var anim: ValueAnimator? = null

    private var priceMin = 0f; private var priceMax = 1f
    private val sellRect = RectF(); private val buyRect = RectF()

    // guided
    private var gStep = 0
    // free
    private enum class Phase { IDLE, RUNNING, RESULT }
    private var phase = Phase.IDLE
    private var dir = "buy"
    private var tp = 0f; private var sl = 0f
    private var won = false

    var onGuidedDone: (() -> Unit)? = null

    fun setup(s: TradeSim) {
        sim = s
        dir = s.direction
        val span = max(abs(s.takeProfit - s.entry), abs(s.entry - s.stopLoss))
        priceMax = s.entry + span * 1.7f
        priceMin = s.entry - span * 1.7f
        buildHistory(s.entry, span)
        future.clear(); reveal = 0f; gStep = 0; phase = Phase.IDLE
        tp = s.takeProfit; sl = s.stopLoss
        invalidate()
    }

    fun play() {
        if (sim.mode == TradeSimMode.GUIDED) { gStep = 0; invalidate() }
    }

    private fun buildHistory(entry: Float, span: Float) {
        history.clear()
        val r = Random(7)
        var p = entry - span * 0.4f
        for (i in 0 until 34) {
            p += (r.nextFloat() - 0.5f) * span * 0.18f
            p = p.coerceIn(priceMin + span * 0.1f, priceMax - span * 0.1f)
            history.add(p)
        }
        history.add(entry) // end exactly at entry
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), dp(360f).toInt())
    }

    private fun chartTop() = dp(10f)
    private fun chartBottom() = height - dp(92f)
    private fun chartLeft() = dp(8f)
    private fun chartRight() = width - dp(66f)
    private fun yOf(price: Float): Float {
        val t = (priceMax - price) / (priceMax - priceMin)
        return chartTop() + t * (chartBottom() - chartTop())
    }

    override fun onDraw(c: Canvas) {
        val left = chartLeft(); val right = chartRight(); val bottom = chartBottom()
        // grid
        stroke.color = cGrid; stroke.strokeWidth = dp(1f)
        for (i in 0..3) { val y = chartTop() + (bottom - chartTop()) * i / 3f; c.drawLine(left, y, right, y, stroke) }

        // build the visible price polyline
        val pts = ArrayList<Float>(history)
        val futCount = (future.size * reveal).toInt()
        for (i in 0 until futCount) pts.add(future[i])
        val n = pts.size
        if (n > 1) {
            val dx = (right - left) / (n - 1)
            path.reset(); path.moveTo(left, yOf(pts[0]))
            for (i in 1 until n) path.lineTo(left + dx * i, yOf(pts[i]))
            // area fill
            area.shader = null; area.color = withA(cBlue, 0.10f)
            val fillPath = Path(path)
            fillPath.lineTo(left + dx * (n - 1), bottom); fillPath.lineTo(left, bottom); fillPath.close()
            c.drawPath(fillPath, area)
            line.color = cBlue; c.drawPath(path, line)
            // current price dot + label
            val cx = left + dx * (n - 1); val cy = yOf(pts[n - 1])
            fill.color = cBlue; c.drawCircle(cx, cy, dp(4f), fill)
            drawPriceTag(c, right, cy, fmt(pts[n - 1]), cBlue)
        }

        val showEntry: Boolean; val showTP: Boolean; val showSL: Boolean
        if (sim.mode == TradeSimMode.GUIDED) {
            showEntry = gStep >= 1; showTP = gStep >= 2; showSL = gStep >= 3
        } else {
            showEntry = phase != Phase.IDLE; showTP = phase != Phase.IDLE; showSL = phase != Phase.IDLE
        }
        if (showEntry) levelLine(c, sim.entry, cMuted, "Entry", true)
        if (showTP) levelLine(c, if (sim.mode == TradeSimMode.GUIDED) sim.takeProfit else tp, cGreen, "Take Profit", false)
        if (showSL) levelLine(c, if (sim.mode == TradeSimMode.GUIDED) sim.stopLoss else sl, cRed, "Stop Loss", false)

        drawButtons(c)
        if (sim.mode == TradeSimMode.GUIDED) drawGuidedBubble(c)
        if (sim.mode == TradeSimMode.FREE && phase == Phase.RESULT) drawResult(c)
    }

    private fun levelLine(c: Canvas, price: Float, col: Int, label: String, dashed: Boolean) {
        val y = yOf(price)
        stroke.color = col; stroke.strokeWidth = dp(1.6f)
        stroke.pathEffect = if (dashed) android.graphics.DashPathEffect(floatArrayOf(dp(6f), dp(5f)), 0f) else null
        c.drawLine(chartLeft(), y, chartRight(), y, stroke)
        stroke.pathEffect = null
        drawPriceTag(c, chartRight(), y, fmt(price), col)
        txt.color = col; txt.textSize = sp(11f); txt.typeface = bold; txt.textAlign = Paint.Align.LEFT
        c.drawText(label, chartLeft() + dp(6f), y - dp(5f), txt)
    }

    private fun drawPriceTag(c: Canvas, right: Float, y: Float, s: String, col: Int) {
        txt.textSize = sp(11f); txt.typeface = bold
        val w = txt.measureText(s) + dp(12f)
        rect.set(right + dp(2f), y - dp(10f), right + dp(2f) + w, y + dp(10f))
        fill.color = col; c.drawRoundRect(rect, dp(5f), dp(5f), fill)
        txt.color = Color.WHITE; txt.textAlign = Paint.Align.CENTER
        c.drawText(s, rect.centerX(), rect.centerY() - (txt.descent() + txt.ascent()) / 2, txt)
        txt.textAlign = Paint.Align.LEFT
    }

    private fun drawButtons(c: Canvas) {
        val top = height - dp(74f); val bot = height - dp(22f); val mid = width / 2f
        sellRect.set(dp(8f), top, mid - dp(6f), bot)
        buyRect.set(mid + dp(6f), top, width - dp(8f), bot)
        val active = sim.mode == TradeSimMode.FREE && phase == Phase.IDLE
        button(c, sellRect, cRed, "Sell", fmt(sim.entry - spread() / 2f), active || sim.mode == TradeSimMode.GUIDED)
        button(c, buyRect, cGreen, "Buy", fmt(sim.entry + spread() / 2f), active || sim.mode == TradeSimMode.GUIDED)
    }

    private fun button(c: Canvas, r: RectF, col: Int, label: String, price: String, enabled: Boolean) {
        fill.color = if (enabled) col else withA(col, 0.4f)
        c.drawRoundRect(r, dp(14f), dp(14f), fill)
        txt.color = Color.WHITE; txt.typeface = bold; txt.textAlign = Paint.Align.CENTER
        txt.textSize = sp(16f)
        c.drawText(if (label == "Buy") "Buy ↑" else "↓ Sell", r.centerX(), r.centerY() - dp(2f), txt)
        txt.textSize = sp(11f); txt.typeface = Typeface.DEFAULT
        c.drawText(price, r.centerX(), r.centerY() + dp(16f), txt)
        txt.textAlign = Paint.Align.LEFT
    }

    private fun drawGuidedBubble(c: Canvas) {
        val cap = sim.steps.getOrNull(gStep) ?: return
        val pad = dp(14f); val bw = width - dp(32f); val left = dp(16f)
        txt.textSize = sp(14f); txt.typeface = Typeface.DEFAULT
        val lines = wrap(cap, bw - pad * 2)
        val lineH = txt.textSize * 1.32f
        val bh = pad * 2 + lineH * lines.size + dp(18f)
        val top = chartBottom() - bh - dp(20f)
        rect.set(left, top, left + bw, top + bh)
        fill.color = cBubble; c.drawRoundRect(rect, dp(16f), dp(16f), fill)
        // pointer (down) toward the relevant element
        val pointerX = when (gStep) { 0 -> width * 0.5f; 1 -> width * 0.5f; 2 -> width * 0.7f; else -> width * 0.3f }
        path.reset(); path.moveTo(pointerX - dp(10f), top + bh); path.lineTo(pointerX + dp(10f), top + bh)
        path.lineTo(pointerX, top + bh + dp(12f)); path.close(); c.drawPath(path, fill)
        // text
        txt.color = Color.WHITE; txt.textAlign = Paint.Align.LEFT
        var ty = top + pad - (txt.descent() + txt.ascent()) / 2
        for (l in lines) { c.drawText(l, left + pad, ty, txt); ty += lineH }
        // hint
        txt.color = withA(Color.WHITE, 0.7f); txt.textSize = sp(12f)
        val hint = if (gStep >= (sim.steps.size - 1)) "Tap Continue below ↓" else "Tap to continue →"
        c.drawText(hint, left + pad, top + bh - dp(10f), txt)
    }

    private fun drawResult(c: Canvas) {
        val msg = if (won) "✓  Take Profit hit — closed in profit" else "✕  Stop Loss hit — small, controlled loss"
        val col = if (won) cGreen else cRed
        txt.textSize = sp(14f); txt.typeface = bold
        val w = txt.measureText(msg) + dp(28f); val left = (width - w) / 2f
        val top = chartTop() + dp(8f)
        rect.set(left, top, left + w, top + dp(40f))
        fill.color = col; c.drawRoundRect(rect, dp(20f), dp(20f), fill)
        txt.color = Color.WHITE; txt.textAlign = Paint.Align.CENTER
        c.drawText(msg, rect.centerX(), rect.centerY() - (txt.descent() + txt.ascent()) / 2, txt)
        txt.textSize = sp(12f); txt.typeface = Typeface.DEFAULT; txt.color = cMuted
        c.drawText("Tap anywhere to try again", width / 2f, rect.bottom + dp(20f), txt)
        txt.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_UP) return true
        if (sim.mode == TradeSimMode.GUIDED) {
            if (gStep < sim.steps.size - 1) {
                gStep++
                if (gStep == 4) runGuidedToTarget() else invalidate()
            } else onGuidedDone?.invoke()
            return true
        }
        // FREE
        when (phase) {
            Phase.IDLE -> {
                if (buyRect.contains(e.x, e.y)) startTrade("buy")
                else if (sellRect.contains(e.x, e.y)) startTrade("sell")
            }
            Phase.RESULT -> { phase = Phase.IDLE; future.clear(); reveal = 0f; invalidate() }
            else -> {}
        }
        return true
    }

    private fun runGuidedToTarget() {
        future.clear()
        val start = sim.entry; val end = sim.takeProfit
        for (i in 0..14) {
            val f = i / 14f
            future.add(start + (end - start) * f + (Random.nextFloat() - 0.5f) * (end - start) * 0.12f)
        }
        future[future.size - 1] = end
        animateReveal(900) { invalidate() }
    }

    private fun startTrade(d: String) {
        dir = d
        val tpDist = abs(sim.takeProfit - sim.entry)
        val slDist = abs(sim.entry - sim.stopLoss)
        if (d == "buy") { tp = sim.entry + tpDist; sl = sim.entry - slDist }
        else { tp = sim.entry - tpDist; sl = sim.entry + slDist }
        won = Random.nextFloat() < 0.6f       // teaching round; mostly wins
        val target = if (won) tp else sl
        future.clear()
        var p = sim.entry
        val steps = 26
        for (i in 1..steps) {
            val drift = (target - sim.entry) / steps
            p += drift + (Random.nextFloat() - 0.5f) * abs(target - sim.entry) * 0.10f
            future.add(p)
        }
        future[future.size - 1] = target
        phase = Phase.RUNNING
        animateReveal(2600) {
            invalidate()
            if (reveal >= 1f) { phase = Phase.RESULT; invalidate() }
        }
    }

    private fun animateReveal(dur: Long, onFrame: () -> Unit) {
        anim?.cancel(); reveal = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dur; interpolator = DecelerateInterpolator()
            addUpdateListener { reveal = it.animatedValue as Float; onFrame() }
            start()
        }
    }

    private fun spread(): Float = (priceMax - priceMin) * 0.012f
    private fun fmt(v: Float) = String.format("%.5f", v)
    private fun withA(c: Int, a: Float) = Color.argb((255 * a).toInt(), Color.red(c), Color.green(c), Color.blue(c))
    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun sp(v: Float) = v * resources.displayMetrics.scaledDensity
    private fun wrap(s: String, maxW: Float): List<String> {
        val out = ArrayList<String>(); var line = StringBuilder()
        for (w in s.split(" ")) {
            val t = if (line.isEmpty()) w else "$line $w"
            if (txt.measureText(t) <= maxW) line = StringBuilder(t)
            else { if (line.isNotEmpty()) out.add(line.toString()); line = StringBuilder(w) }
        }
        if (line.isNotEmpty()) out.add(line.toString())
        return out
    }
}
