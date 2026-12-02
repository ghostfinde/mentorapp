package com.mticon.mentorapp.bot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Base64
import com.mticon.mentorapp.derivuseranalysis.data.Candle
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Draws candles into a chart image the AI scanner can read — same input the
 * scanner gets from a screenshot, so the bot uses the exact scan pipeline.
 *
 * A labelled price axis is essential: the model reads levels off it, and
 * without numbers it can only describe shape.
 */
object ChartSnapshot {

    private const val W = 960
    private const val H = 600
    private const val AXIS_W = 110
    private const val TOP = 56
    private const val BOTTOM = 30

    fun render(candles: List<Candle>, title: String, decimals: Int): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.parseColor("#131722"))

        val data = candles.takeLast(120)
        if (data.isEmpty()) return bmp
        val hi = data.maxOf { it.high }
        val lo = data.minOf { it.low }
        val pad = (hi - lo).coerceAtLeast(1e-9) * 0.06
        val maxP = hi + pad
        val minP = lo - pad
        val plotRight = (W - AXIS_W).toFloat()
        fun y(p: Double) = (TOP + (maxP - p) / (maxP - minP) * (H - TOP - BOTTOM)).toFloat()

        val grid = Paint().apply { color = Color.parseColor("#22FFFFFF"); strokeWidth = 1f }
        val axisText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D1D4DC"); textSize = 20f }
        val steps = 8
        for (i in 0..steps) {
            val p = minP + (maxP - minP) * i / steps
            val yy = y(p)
            c.drawLine(0f, yy, plotRight, yy, grid)
            c.drawText("%.${decimals}f".format(p), plotRight + 8f, yy + 7f, axisText)
        }

        val slot = plotRight / data.size
        val body = max(2f, slot * 0.65f)
        val up = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#26A69A") }
        val down = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EF5350") }
        data.forEachIndexed { i, k ->
            val x = slot * i + slot / 2f
            val p = if (k.isBullish) up else down
            p.strokeWidth = 2f
            c.drawLine(x, y(k.high), x, y(k.low), p)
            val top = y(max(k.open, k.close))
            val bot = y(min(k.open, k.close)).let { if (abs(it - top) < 1.5f) top + 1.5f else it }
            c.drawRect(x - body / 2, top, x + body / 2, bot, p)
        }

        // Last price marker
        val last = data.last().close
        val lastPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2962FF") }
        c.drawRect(plotRight, y(last) - 14f, W.toFloat(), y(last) + 14f, lastPaint)
        c.drawText("%.${decimals}f".format(last), plotRight + 8f, y(last) + 7f, Paint(axisText).apply { color = Color.WHITE })

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 28f; isFakeBoldText = true }
        c.drawText(title, 16f, 38f, titlePaint)
        return bmp
    }

    fun toBase64Jpeg(bmp: Bitmap, quality: Int = 82): String {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
