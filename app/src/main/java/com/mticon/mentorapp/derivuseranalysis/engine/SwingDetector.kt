package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import kotlin.math.abs

/**
 * Finds the turning points everything else is built on.
 *
 * Get this wrong and structure, levels, and trendlines are all wrong, because
 * they all consume its output. It is the first thing to check when a chart
 * looks mis-analysed.
 *
 * Three stages:
 *   1. Raw fractals — a bar that is the extreme of its neighbourhood.
 *   2. Alternation — highs and lows must strictly alternate. Two highs in a
 *      row is not a structure, so the weaker one is dropped.
 *   3. Significance — a swing whose move from the previous swing is smaller
 *      than [minAtrMultiple] ATR is noise, not structure.
 *
 * [lookback] is bars either side. 3 suits 15m to 1h. Raise it for lower
 * timeframes or noisier synthetics; lower it for daily charts.
 */
class SwingDetector(
    private val lookback: Int = 3,
    private val minAtrMultiple: Double = 0.5
) {

    fun detect(candles: List<Candle>, atr: Double): List<Swing> {
        if (candles.size < lookback * 2 + 1) return emptyList()

        val raw = detectRawFractals(candles)
        val alternating = enforceAlternation(raw)
        val significant = filterInsignificant(alternating, atr)
        // Dropping swings can leave two of a kind adjacent again.
        return enforceAlternation(significant)
    }

    /**
     * A swing high is a bar whose high is not exceeded within [lookback] bars
     * either side. Ties go to the earlier bar, so a flat top reports once.
     *
     * The last [lookback] bars are deliberately excluded — a swing is not
     * confirmed until enough bars have printed after it. Marking an
     * unconfirmed high is how a tool ends up drawing a level that vanishes on
     * the next candle.
     */
    private fun detectRawFractals(candles: List<Candle>): List<Swing> {
        val out = mutableListOf<Swing>()

        for (i in lookback until candles.size - lookback) {
            val candle = candles[i]

            var isHigh = true
            var isLow = true

            for (offset in 1..lookback) {
                val left = candles[i - offset]
                val right = candles[i + offset]

                if (left.high >= candle.high || right.high > candle.high) isHigh = false
                if (left.low <= candle.low || right.low < candle.low) isLow = false

                if (!isHigh && !isLow) break
            }

            if (isHigh) {
                out.add(Swing(i, candle.epoch, candle.high, SwingType.HIGH))
            } else if (isLow) {
                out.add(Swing(i, candle.epoch, candle.low, SwingType.LOW))
            }
        }

        return out
    }

    /**
     * Collapses consecutive same-type swings, keeping the more extreme one.
     * Two highs in a row means the lower is not a turning point at all.
     */
    private fun enforceAlternation(swings: List<Swing>): List<Swing> {
        if (swings.size < 2) return swings

        val out = mutableListOf<Swing>()
        for (swing in swings) {
            val previous = out.lastOrNull()
            if (previous == null || previous.type != swing.type) {
                out.add(swing)
                continue
            }

            val keepNew = when (swing.type) {
                SwingType.HIGH -> swing.price > previous.price
                SwingType.LOW -> swing.price < previous.price
            }
            if (keepNew) {
                out[out.lastIndex] = swing
            }
        }
        return out
    }

    /**
     * Removes swings that barely moved price. A 2-pip retracement on EUR/USD
     * is not a higher low, it is a wick, and letting it through produces the
     * zigzag-on-everything look that makes an analysis tool untrustworthy.
     *
     * The first and last swings are always kept — the last one in particular,
     * since it is the most recent structure the user is looking at.
     */
    private fun filterInsignificant(swings: List<Swing>, atr: Double): List<Swing> {
        if (swings.size < 3 || atr <= 0.0) return swings

        val threshold = atr * minAtrMultiple
        val out = mutableListOf<Swing>()

        for ((position, swing) in swings.withIndex()) {
            if (position == 0 || position == swings.lastIndex) {
                out.add(swing)
                continue
            }
            val reference = out.lastOrNull() ?: swings[position - 1]
            if (abs(swing.price - reference.price) >= threshold) {
                out.add(swing)
            }
        }

        return out
    }

    companion object {
        /**
         * Sensible lookback per timeframe family. Lower timeframes carry more
         * noise per bar, so they need a wider neighbourhood to confirm a turn.
         */
        fun lookbackFor(granularitySeconds: Int): Int = when {
            granularitySeconds <= 300 -> 5
            granularitySeconds <= 1800 -> 3
            else -> 2
        }
    }
}