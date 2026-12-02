package com.mticon.mentorapp.lessons.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.mticon.mentorapp.lessons.data.Infographic
import com.mticon.mentorapp.lessons.data.InfographicType
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Renders light, friendly, animated infographics. One ValueAnimator drives a
 * 0..1 progress; renderers dispatch on InfographicType. No allocation in onDraw.
 */
class InfographicView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, d: Int = 0
) : View(context, attrs, d) {

    // palette
    private val cInk = Color.parseColor("#1E293B")
    private val cMuted = Color.parseColor("#64748B")
    private val cBlue = Color.parseColor("#2563EB")
    private val cGreen = Color.parseColor("#16A34A")
    private val cRed = Color.parseColor("#EF4444")
    private val cAmber = Color.parseColor("#F59E0B")
    private val cChip = Color.parseColor("#FFFFFF")
    private val cBorder = Color.parseColor("#E2E8F0")
    private val cTrack = Color.parseColor("#E2E8F0")

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(2f) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val textL = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private var data: Infographic? = null
    private var p = 0f
    private var anim: ValueAnimator? = null

    // cached layout for MARKET_TYPES pills
    private val pillRects = ArrayList<RectF>()
    private val pillText = ArrayList<String>()

    fun setData(info: Infographic) {
        data = info
        p = 0f
        requestLayout()
        invalidate()
    }

    /** Call when the card becomes visible to play the entrance animation. */
    fun play() {
        anim?.cancel()
        p = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            interpolator = DecelerateInterpolator()
            addUpdateListener { p = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        val info = data
        val h = when (info?.type) {
            InfographicType.COMPARISON, InfographicType.INVEST_VS_TRADE ->
                dp(64f) + (info.labels.size) * dp(58f) + dp(12f)
            InfographicType.MARKET_TYPES -> { layoutPills(w, info); pillBottom() + dp(12f) }
            InfographicType.CURRENCY_PAIR -> dp(168f)
            InfographicType.PIP_RULER -> dp(150f)
            InfographicType.BAR_FILL -> dp(116f)
            InfographicType.STACK_BARS -> dp(196f)
            InfographicType.CANDLE_ANATOMY -> dp(248f)
            InfographicType.PATTERN_ROW -> dp(172f)
            InfographicType.MARKET_STRUCTURE -> dp(200f)
            InfographicType.METER -> dp(134f)
            null -> dp(120f)
        }
        setMeasuredDimension(w, h.toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        data?.let { if (it.type == InfographicType.MARKET_TYPES) layoutPills(w, it) }
    }

    override fun onDraw(canvas: Canvas) {
        val info = data ?: return
        info.title?.let {
            textL.color = cMuted; textL.textSize = sp(12f); textL.typeface = bold
            canvas.drawText(it.uppercase(), dp(2f), dp(14f), textL)
        }
        when (info.type) {
            InfographicType.MARKET_TYPES -> drawMarketTypes()
            InfographicType.INVEST_VS_TRADE, InfographicType.COMPARISON -> drawComparison(info)
            InfographicType.CURRENCY_PAIR -> drawCurrencyPair(info)
            InfographicType.PIP_RULER -> drawPipRuler(info)
            InfographicType.BAR_FILL -> drawBarFill(info)
            InfographicType.STACK_BARS -> drawStackBars(info)
            InfographicType.CANDLE_ANATOMY -> drawCandleAnatomy()
            InfographicType.PATTERN_ROW -> drawPatternRow(info)
            InfographicType.MARKET_STRUCTURE -> drawMarketStructure(info)
            InfographicType.METER -> drawMeter(info)
        }
    }

    // ── MARKET_TYPES ──────────────────────────────────────────
    private fun layoutPills(w: Int, info: Infographic) {
        pillRects.clear(); pillText.clear()
        if (w == 0) return
        textL.textSize = sp(14f); textL.typeface = med
        val padX = dp(14f); val gap = dp(10f); val rowH = dp(46f); val top = dp(20f)
        var x = 0f; var y = top
        for (label in info.labels) {
            val emoji = emojiFor(label)
            val full = "$emoji  $label"
            val tw = textL.measureText(full) + padX * 2
            if (x + tw > w && x > 0) { x = 0f; y += rowH + gap }
            pillRects.add(RectF(x, y, x + tw, y + rowH))
            pillText.add(full)
            x += tw + gap
        }
    }

    private fun pillBottom(): Float = if (pillRects.isEmpty()) dp(80f) else pillRects.last().bottom

    private fun drawMarketTypes() {
        val n = pillRects.size
        textL.textSize = sp(14f); textL.typeface = med; textL.textAlign = Paint.Align.LEFT
        for (i in 0 until n) {
            val appear = stagger(i, n)
            if (appear <= 0f) continue
            val dy = (1f - appear) * dp(10f)
            drawPill(pillRects[i], dy, appear, i)
        }
    }

    private fun drawPill(r: RectF, dy: Float, a: Float, i: Int) {
        val c = currentCanvas ?: return
        rect.set(r.left, r.top + dy, r.right, r.bottom + dy)
        fill.color = withAlpha(cChip, a)
        c.drawRoundRect(rect, dp(23f), dp(23f), fill)
        stroke.color = withAlpha(cBorder, a); stroke.strokeWidth = dp(1.5f)
        c.drawRoundRect(rect, dp(23f), dp(23f), stroke)
        textL.color = withAlpha(cInk, a)
        val ty = rect.centerY() - (textL.descent() + textL.ascent()) / 2
        c.drawText(pillText[i], rect.left + dp(14f), ty, textL)
    }

    // ── COMPARISON / INVEST_VS_TRADE ──────────────────────────
    private fun drawComparison(info: Infographic) {
        val c = currentCanvas ?: return
        val w = width.toFloat(); val mid = w / 2f
        val top = dp(28f); val rowH = dp(58f)
        // header chips
        drawHeaderChip(c, 0f, mid - dp(6f), top, info.a ?: "A", cBlue)
        drawHeaderChip(c, mid + dp(6f), w, top, info.b ?: "B", cAmber)
        // divider
        stroke.color = cBorder; stroke.strokeWidth = dp(1.5f)
        val rowsTop = top + dp(44f)
        textL.textSize = sp(13f); textL.typeface = reg
        info.labels.forEachIndexed { i, row ->
            val a = stagger(i, info.labels.size)
            if (a <= 0f) return@forEachIndexed
            val parts = row.split("|")
            val y = rowsTop + i * rowH
            // left cell
            cell(c, dp(4f), mid - dp(10f), y, rowH, parts.getOrElse(0) { "" }, cGreen, a)
            // right cell
            cell(c, mid + dp(10f), w - dp(4f), y, rowH, parts.getOrElse(1) { "" }, cAmber, a)
        }
    }

    private fun drawHeaderChip(c: Canvas, l: Float, r: Float, top: Float, label: String, col: Int) {
        rect.set(l, top, r, top + dp(34f))
        fill.color = softTint(col)
        c.drawRoundRect(rect, dp(10f), dp(10f), fill)
        textL.color = col; textL.textSize = sp(13f); textL.typeface = bold
        val tx = rect.centerX() - textL.measureText(label.uppercase()) / 2
        val ty = rect.centerY() - (textL.descent() + textL.ascent()) / 2
        c.drawText(label.uppercase(), tx, ty, textL)
    }

    private fun cell(c: Canvas, l: Float, r: Float, y: Float, h: Float, txt: String, dot: Int, a: Float) {
        rect.set(l, y, r, y + h - dp(8f))
        fill.color = withAlpha(Color.parseColor("#F8FAFC"), a)
        c.drawRoundRect(rect, dp(10f), dp(10f), fill)
        fill.color = withAlpha(dot, a)
        c.drawCircle(rect.left + dp(14f), rect.centerY(), dp(4f), fill)
        textL.color = withAlpha(cInk, a); textL.textSize = sp(13f); textL.typeface = reg
        val textLeft = rect.left + dp(24f)
        val maxW = rect.right - textLeft - dp(8f)
        val lines = wrapText(txt, maxW, 2)
        val lineH = textL.textSize * 1.15f
        val totalH = lineH * lines.size
        var ty = rect.centerY() - totalH / 2f - (textL.descent() + textL.ascent()) / 2f
        for (line in lines) {
            c.drawText(line, textLeft, ty, textL)
            ty += lineH
        }
    }

    /** Word-wrap into at most [maxLines] lines that fit [maxW]; last line ellipsizes if needed. */
    private fun wrapText(s: String, maxW: Float, maxLines: Int): List<String> {
        val words = s.split(" ")
        val lines = ArrayList<String>()
        var line = StringBuilder()
        for (w in words) {
            val test = if (line.isEmpty()) w else "$line $w"
            if (textL.measureText(test) <= maxW) {
                line = StringBuilder(test)
            } else {
                if (line.isNotEmpty()) lines.add(line.toString())
                line = StringBuilder(w)
                if (lines.size == maxLines - 1) break
            }
        }
        if (lines.size < maxLines && line.isNotEmpty()) lines.add(line.toString())
        // if content still overflows the last allowed line, ellipsize that line
        if (lines.size == maxLines) lines[maxLines - 1] = ellipsize(lines[maxLines - 1], maxW)
        return lines
    }

    // ── CURRENCY_PAIR ─────────────────────────────────────────
    private fun drawCurrencyPair(info: Infographic) {
        val c = currentCanvas ?: return
        val base = info.a ?: "EUR"; val quote = info.b ?: "USD"
        text.textSize = sp(46f); text.typeface = bold
        val cx = width / 2f; val cy = dp(74f)
        val slashW = text.measureText("/")
        val baseW = text.measureText(base); val quoteW = text.measureText(quote)
        val totalW = baseW + slashW + quoteW
        val startX = cx - totalW / 2f
        text.color = withAlpha(cBlue, p)
        text.textAlign = Paint.Align.LEFT
        c.drawText(base, startX, cy, text)
        text.color = withAlpha(cMuted, p)
        c.drawText("/", startX + baseW, cy, text)
        text.color = withAlpha(cAmber, p)
        c.drawText(quote, startX + baseW + slashW, cy, text)
        text.textAlign = Paint.Align.CENTER
        // brackets + labels
        val by = cy + dp(14f)
        stroke.strokeWidth = dp(2f)
        stroke.color = withAlpha(cBlue, p)
        bracket(c, startX, startX + baseW, by)
        stroke.color = withAlpha(cAmber, p)
        bracket(c, startX + baseW + slashW, startX + totalW, by)
        textL.textSize = sp(12f); textL.typeface = bold; textL.textAlign = Paint.Align.CENTER
        textL.color = withAlpha(cBlue, p)
        c.drawText("BASE", startX + baseW / 2f, by + dp(26f), textL)
        textL.color = withAlpha(cMuted, p); textL.typeface = reg; textL.textSize = sp(11f)
        c.drawText("what you're buying", startX + baseW / 2f, by + dp(42f), textL)
        textL.color = withAlpha(cAmber, p); textL.typeface = bold; textL.textSize = sp(12f)
        c.drawText("QUOTE", startX + baseW + slashW + quoteW / 2f, by + dp(26f), textL)
        textL.color = withAlpha(cMuted, p); textL.typeface = reg; textL.textSize = sp(11f)
        c.drawText("what you pay with", startX + baseW + slashW + quoteW / 2f, by + dp(42f), textL)
        textL.textAlign = Paint.Align.LEFT
    }

    private fun bracket(c: Canvas, l: Float, r: Float, y: Float) {
        val w = (r - l) * p
        val cxl = (l + r) / 2f
        c.drawLine(cxl - w / 2f, y, cxl + w / 2f, y, stroke)
        c.drawLine(cxl - w / 2f, y, cxl - w / 2f, y + dp(6f), stroke)
        c.drawLine(cxl + w / 2f, y, cxl + w / 2f, y + dp(6f), stroke)
    }

    // ── PIP_RULER ─────────────────────────────────────────────
    private fun drawPipRuler(info: Infographic) {
        val c = currentCanvas ?: return
        val start = info.values.getOrElse(0) { 1.1050f }
        val end = info.values.getOrElse(1) { 1.1054f }
        val pips = ((end - start) * 10000f).toInt()
        val left = dp(40f); val right = width - dp(40f); val y = dp(80f)
        // track
        stroke.color = cTrack; stroke.strokeWidth = dp(4f)
        c.drawLine(left, y, right, y, stroke)
        // start dot
        fill.color = cMuted; c.drawCircle(left, y, dp(7f), fill)
        // moving dot
        val dotX = left + (right - left) * p
        fill.color = cGreen; c.drawCircle(dotX, y, dp(8f), fill)
        // price labels
        textL.textAlign = Paint.Align.CENTER; textL.typeface = bold; textL.textSize = sp(13f)
        textL.color = cMuted
        c.drawText(fmt(start), left, y + dp(26f), textL)
        textL.color = withAlpha(cGreen, p)
        c.drawText(fmt(end), dotX, y - dp(16f), textL)
        // measuring caption
        textL.typeface = bold; textL.textSize = sp(16f); textL.color = withAlpha(cBlue, p)
        c.drawText(info.c ?: "$pips pips", width / 2f, dp(34f), textL)
        textL.textAlign = Paint.Align.LEFT
    }

    // ── BAR_FILL ──────────────────────────────────────────────
    private fun drawBarFill(info: Infographic) {
        val c = currentCanvas ?: return
        val pct = info.values.getOrElse(0) { 50f }.coerceIn(0f, 100f)
        val left = dp(4f); val right = width - dp(4f); val top = dp(46f); val h = dp(34f)
        rect.set(left, top, right, top + h)
        fill.color = cTrack; c.drawRoundRect(rect, dp(17f), dp(17f), fill)
        rect.set(left, top, left + (right - left) * (pct / 100f) * p, top + h)
        fill.color = cGreen; c.drawRoundRect(rect, dp(17f), dp(17f), fill)
        textL.color = cInk; textL.typeface = bold; textL.textSize = sp(14f); textL.textAlign = Paint.Align.LEFT
        info.a?.let { c.drawText(it, left, dp(30f), textL) }
        textL.textAlign = Paint.Align.RIGHT
        c.drawText("${(pct * p).toInt()}%", right, dp(30f), textL)
        textL.textAlign = Paint.Align.LEFT
    }

    // ── STACK_BARS ────────────────────────────────────────────
    private fun drawStackBars(info: Infographic) {
        val c = currentCanvas ?: return
        val n = info.values.size
        if (n == 0) return
        val maxV = (info.values.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val baseY = height - dp(28f); val topY = dp(24f)
        val slot = (width - dp(8f)) / n
        val barW = min(slot * 0.5f, dp(48f))
        textL.textAlign = Paint.Align.CENTER
        for (i in 0 until n) {
            val cx = dp(4f) + slot * (i + 0.5f)
            val full = (baseY - topY) * (info.values[i] / maxV)
            val hgt = full * stagger(i, n)
            rect.set(cx - barW / 2f, baseY - hgt, cx + barW / 2f, baseY)
            fill.color = listOf(cBlue, cGreen, cAmber, cRed)[i % 4]
            c.drawRoundRect(rect, dp(6f), dp(6f), fill)
            textL.color = cMuted; textL.typeface = reg; textL.textSize = sp(11f)
            info.labels.getOrNull(i)?.let { c.drawText(it, cx, baseY + dp(18f), textL) }
        }
        textL.textAlign = Paint.Align.LEFT
    }

    // ── CANDLE_ANATOMY ───────────────────────────────────────
    private fun drawCandleAnatomy() {
        val c = currentCanvas ?: return
        val cx = width * 0.30f
        val highY = dp(46f); val bodyTopY = dp(98f); val bodyBotY = dp(170f); val lowY = dp(222f)
        val bw = dp(36f); val a = p
        stroke.color = withAlpha(cGreen, a); stroke.strokeWidth = dp(3f)
        c.drawLine(cx, highY, cx, lowY, stroke)
        rect.set(cx - bw / 2, bodyTopY, cx + bw / 2, bodyBotY)
        fill.color = withAlpha(cGreen, a)
        c.drawRoundRect(rect, dp(5f), dp(5f), fill)
        val lx = cx + bw / 2 + dp(30f)
        leader(c, cx, highY, lx, highY, "High", cInk, stagger(0, 4))
        leader(c, cx + bw / 2, bodyTopY, lx, bodyTopY, "Close", cGreen, stagger(1, 4))
        leader(c, cx + bw / 2, bodyBotY, lx, bodyBotY, "Open", cGreen, stagger(2, 4))
        leader(c, cx, lowY, lx, lowY, "Low", cInk, stagger(3, 4))
        textL.color = withAlpha(cMuted, a); textL.textSize = sp(11f); textL.typeface = reg
        textL.textAlign = Paint.Align.LEFT
        c.drawText("Green body = close above open (bullish)", dp(2f), height - dp(8f), textL)
    }

    private fun leader(c: Canvas, fx: Float, fy: Float, lx: Float, ly: Float, label: String, col: Int, a: Float) {
        if (a <= 0f) return
        stroke.color = withAlpha(cBorder, a); stroke.strokeWidth = dp(1.5f)
        c.drawLine(fx, fy, lx, ly, stroke)
        fill.color = withAlpha(col, a); c.drawCircle(fx, fy, dp(3f), fill)
        textL.color = withAlpha(col, a); textL.textSize = sp(13f); textL.typeface = bold; textL.textAlign = Paint.Align.LEFT
        val ty = ly - (textL.descent() + textL.ascent()) / 2
        c.drawText(label, lx + dp(6f), ty, textL)
    }

    // ── PATTERN_ROW ──────────────────────────────────────────
    private fun drawPatternRow(info: Infographic) {
        val c = currentCanvas ?: return
        val n = info.labels.size
        if (n == 0) return
        val slot = width.toFloat() / n
        val gTop = dp(30f); val gBot = dp(116f); val mid = (gTop + gBot) / 2f
        textL.textAlign = Paint.Align.CENTER
        for (i in 0 until n) {
            val a = stagger(i, n)
            if (a <= 0f) continue
            val cx = slot * (i + 0.5f)
            when (info.labels[i].lowercase()) {
                "doji" -> mini(c, cx, gTop, gBot, mid - dp(2f), mid + dp(2f), cMuted, a)
                "hammer" -> mini(c, cx, gTop + dp(6f), gBot, gTop + dp(6f), gTop + dp(26f), cGreen, a)
                "shooting star", "star" -> mini(c, cx, gTop, gBot - dp(6f), gBot - dp(26f), gBot - dp(6f), cRed, a)
                "pin bar", "pinbar" -> mini(c, cx, gTop, gBot - dp(6f), gBot - dp(22f), gBot - dp(6f), cAmber, a)
                "engulfing" -> {
                    mini(c, cx - dp(10f), mid - dp(16f), mid + dp(16f), mid - dp(10f), mid + dp(2f), cRed, a)
                    mini(c, cx + dp(10f), gTop + dp(4f), gBot - dp(4f), gTop + dp(8f), gBot - dp(8f), cGreen, a)
                }
                else -> mini(c, cx, gTop, gBot, mid - dp(16f), mid + dp(16f), cBlue, a)
            }
            textL.color = withAlpha(cInk, a); textL.textSize = sp(12f); textL.typeface = bold
            c.drawText(info.labels[i], cx, gBot + dp(26f), textL)
        }
        textL.textAlign = Paint.Align.LEFT
    }

    private fun mini(c: Canvas, cx: Float, highY: Float, lowY: Float, bTop: Float, bBot: Float, col: Int, a: Float) {
        stroke.color = withAlpha(col, a); stroke.strokeWidth = dp(2f)
        c.drawLine(cx, highY, cx, lowY, stroke)
        fill.color = withAlpha(col, a)
        rect.set(cx - dp(7f), bTop, cx + dp(7f), bBot)
        c.drawRoundRect(rect, dp(2f), dp(2f), fill)
    }

    // ── MARKET_STRUCTURE ─────────────────────────────────────
    private fun drawMarketStructure(info: Infographic) {
        val c = currentCanvas ?: return
        val up = (info.a ?: "up").lowercase() != "down"
        val pts = listOf(0.05f to 0.85f, 0.22f to 0.45f, 0.36f to 0.62f,
                         0.55f to 0.28f, 0.68f to 0.46f, 0.92f to 0.12f)
        val left = dp(20f); val right = width - dp(20f); val top = dp(30f)
        val areaH = height - dp(64f)
        fun px(f: Float) = left + (right - left) * f
        fun py(f: Float) = top + areaH * (if (up) f else 1f - f)
        // progressive polyline
        stroke.color = cBlue; stroke.strokeWidth = dp(3f)
        val segs = pts.size - 1
        val reveal = p * segs
        for (i in 0 until segs) {
            val t = (reveal - i).coerceIn(0f, 1f)
            if (t <= 0f) break
            val x1 = px(pts[i].first); val y1 = py(pts[i].second)
            val x2 = px(pts[i + 1].first); val y2 = py(pts[i + 1].second)
            c.drawLine(x1, y1, x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, stroke)
        }
        // swing labels
        textL.textAlign = Paint.Align.CENTER; textL.textSize = sp(11f); textL.typeface = bold
        val highLbl = if (up) "HH" else "LH"
        val lowLbl = if (up) "HL" else "LL"
        fun tag(i: Int, label: String, col: Int, above: Boolean) {
            val a = stagger(i, pts.size)
            if (a <= 0f) return
            val x = px(pts[i].first); val y = py(pts[i].second)
            fill.color = withAlpha(col, a); c.drawCircle(x, y, dp(4f), fill)
            textL.color = withAlpha(col, a)
            c.drawText(label, x, y + (if (above) -dp(10f) else dp(20f)), textL)
        }
        // peaks (1,3,5) and troughs (2,4) for uptrend orientation
        tag(1, highLbl, cGreen, up); tag(3, highLbl, cGreen, up); tag(5, highLbl, cGreen, up)
        tag(2, lowLbl, cAmber, !up); tag(4, lowLbl, cAmber, !up)
        textL.textAlign = Paint.Align.LEFT
    }

    // ── METER (e.g. RSI gauge) ───────────────────────────────
    private fun drawMeter(info: Infographic) {
        val c = currentCanvas ?: return
        val v = info.values.getOrElse(0) { 50f }.coerceIn(0f, 100f)
        val left = dp(16f); val right = width - dp(16f); val y = dp(60f); val h = dp(18f)
        val span = right - left
        rect.set(left, y, right, y + h); fill.color = cTrack
        c.drawRoundRect(rect, dp(9f), dp(9f), fill)
        fill.color = softTint(cGreen); rect.set(left, y, left + span * 0.30f, y + h); c.drawRect(rect, fill)
        fill.color = softTint(cRed); rect.set(left + span * 0.70f, y, right, y + h); c.drawRect(rect, fill)
        val cur = v * p
        val nx = left + span * cur / 100f
        stroke.color = cBlue; stroke.strokeWidth = dp(3f)
        c.drawLine(nx, y - dp(8f), nx, y + h + dp(8f), stroke)
        fill.color = cBlue; c.drawCircle(nx, y - dp(8f), dp(5f), fill)
        textL.color = cInk; textL.typeface = bold; textL.textSize = sp(15f); textL.textAlign = Paint.Align.CENTER
        c.drawText("${cur.toInt()}", nx, y - dp(18f), textL)
        textL.textSize = sp(11f); textL.typeface = reg
        textL.color = cGreen; textL.textAlign = Paint.Align.LEFT
        c.drawText("Oversold  < 30", left, y + h + dp(26f), textL)
        textL.color = cRed; textL.textAlign = Paint.Align.RIGHT
        c.drawText("> 70  Overbought", right, y + h + dp(26f), textL)
        textL.textAlign = Paint.Align.LEFT
    }

    // capture canvas for helper methods
    private var currentCanvas: Canvas? = null
    override fun draw(canvas: Canvas) { currentCanvas = canvas; super.draw(canvas) }

    // ── helpers ───────────────────────────────────────────────
    private fun stagger(i: Int, n: Int): Float {
        if (n <= 1) return p
        val seg = 1f / n
        return ((p - i * seg) / seg).coerceIn(0f, 1f)
    }

    private fun withAlpha(color: Int, a: Float): Int {
        val al = (Color.alpha(color) * a.coerceIn(0f, 1f)).toInt()
        return Color.argb(al, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun softTint(color: Int): Int =
        Color.argb(28, Color.red(color), Color.green(color), Color.blue(color))

    private fun ellipsize(s: String, maxW: Float): String {
        if (textL.measureText(s) <= maxW) return s
        var str = s
        while (str.isNotEmpty() && textL.measureText("$str…") > maxW) str = str.dropLast(1)
        return "$str…"
    }

    private fun emojiFor(label: String): String {
        val l = label.lowercase()
        return when {
            l.contains("forex") || l.contains("currenc") -> "💱"
            l.contains("stock") || l.contains("share") -> "📈"
            l.contains("ind") -> "📊"
            l.contains("crypto") || l.contains("bitcoin") -> "🪙"
            l.contains("comm") || l.contains("oil") || l.contains("gold") -> "🛢️"
            else -> "•"
        }
    }

    private fun fmt(v: Float): String = String.format("%.4f", v)
    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun sp(v: Float) = v * resources.displayMetrics.scaledDensity
    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val med = Typeface.DEFAULT
    private val reg = Typeface.DEFAULT
}
