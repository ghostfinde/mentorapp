package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle

/**
 * MACD, used only as confirmation.
 *
 * The package rule still holds: structure decides direction, indicators
 * confirm it. MACD never overrides what price is actually doing — a bullish
 * crossover in a downtrend is a bounce, not a reversal, and treating it as one
 * is the classic way indicator-led tools lose money.
 *
 * The genuinely valuable output here is divergence, not the crossover. A
 * crossover is a lagging restatement of what price already did. Divergence —
 * price making a lower low while momentum makes a higher low — is the one
 * thing MACD tells you that the candles do not.
 *
 * Divergence is measured against the swings the engine already detected rather
 * than a separate peak-finder, so the levels on the chart and the divergence
 * call are reading the same turning points.
 */

enum class MacdDivergence(val label: String) {
    BULLISH("Bullish divergence"),
    BEARISH("Bearish divergence")
}

data class MacdResult(
    /** Aligned to the candle list. NaN during the warm-up period. */
    val macd: DoubleArray,
    val signal: DoubleArray,
    val histogram: DoubleArray,
    val lastMacd: Double,
    val lastSignal: Double,
    val lastHistogram: Double,
    val previousHistogram: Double,
    val bullishCross: Boolean,
    val bearishCross: Boolean,
    val divergence: MacdDivergence?
) {
    /** Momentum above zero and rising, or below and falling. */
    val isBullishMomentum: Boolean get() = lastHistogram > 0.0
    val isBearishMomentum: Boolean get() = lastHistogram < 0.0

    val isExpanding: Boolean
        get() = kotlin.math.abs(lastHistogram) > kotlin.math.abs(previousHistogram)

    // DoubleArray in a data class means generated equals/hashCode compare
    // references. Overridden so two identical results actually compare equal,
    // which the UI relies on when deciding whether to redraw.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MacdResult) return false
        return lastMacd == other.lastMacd &&
                lastSignal == other.lastSignal &&
                lastHistogram == other.lastHistogram &&
                bullishCross == other.bullishCross &&
                bearishCross == other.bearishCross &&
                divergence == other.divergence
    }

    override fun hashCode(): Int {
        var result = lastMacd.hashCode()
        result = 31 * result + lastSignal.hashCode()
        result = 31 * result + lastHistogram.hashCode()
        result = 31 * result + bullishCross.hashCode()
        result = 31 * result + bearishCross.hashCode()
        result = 31 * result + (divergence?.hashCode() ?: 0)
        return result
    }
}

object MacdCalculator {

    private const val FAST_PERIOD = 12
    private const val SLOW_PERIOD = 26
    private const val SIGNAL_PERIOD = 9

    /** Minimum bars before MACD means anything at all. */
    const val MINIMUM_CANDLES = SLOW_PERIOD + SIGNAL_PERIOD + 5

    /**
     * @param swings the engine's detected swings, used for divergence. Pass an
     *   empty list to skip divergence detection.
     */
    fun calculate(candles: List<Candle>, swings: List<Swing> = emptyList()): MacdResult? {
        if (candles.size < MINIMUM_CANDLES) return null

        val closes = DoubleArray(candles.size) { candles[it].close }

        val fast = ema(closes, FAST_PERIOD)
        val slow = ema(closes, SLOW_PERIOD)

        val macd = DoubleArray(closes.size) { i ->
            if (fast[i].isNaN() || slow[i].isNaN()) Double.NaN else fast[i] - slow[i]
        }

        val signal = emaOfSeries(macd, SIGNAL_PERIOD)

        val histogram = DoubleArray(closes.size) { i ->
            if (macd[i].isNaN() || signal[i].isNaN()) Double.NaN else macd[i] - signal[i]
        }

        val last = closes.lastIndex
        val previous = last - 1
        if (histogram[last].isNaN() || previous < 0 || histogram[previous].isNaN()) return null

        // A crossover is only meaningful on the bar it happens. Reporting one
        // that occurred twenty bars ago as current is how indicator tools end
        // up perpetually "signalling".
        val bullishCross = histogram[previous] <= 0.0 && histogram[last] > 0.0
        val bearishCross = histogram[previous] >= 0.0 && histogram[last] < 0.0

        return MacdResult(
            macd = macd,
            signal = signal,
            histogram = histogram,
            lastMacd = macd[last],
            lastSignal = signal[last],
            lastHistogram = histogram[last],
            previousHistogram = histogram[previous],
            bullishCross = bullishCross,
            bearishCross = bearishCross,
            divergence = detectDivergence(macd, swings)
        )
    }

    /**
     * Compares the last two swing lows and the last two swing highs against
     * the MACD value at those same bars.
     *
     * Bullish: price made a LOWER low while MACD made a HIGHER low — sellers
     * pushed price further but with less force behind it.
     *
     * Bearish: price made a HIGHER high while MACD made a LOWER high.
     *
     * Only swings inside the recent window count. A divergence against a swing
     * two hundred bars back is an artefact, not a signal.
     */
    private fun detectDivergence(macd: DoubleArray, swings: List<Swing>): MacdDivergence? {
        if (swings.size < 2) return null

        val lastIndex = macd.lastIndex
        val windowStart = (lastIndex - DIVERGENCE_WINDOW_BARS).coerceAtLeast(0)

        fun macdAt(index: Int): Double? =
            macd.getOrNull(index)?.takeIf { !it.isNaN() }

        val lows = swings
            .filter { it.type == SwingType.LOW && it.index >= windowStart }
            .takeLast(2)

        if (lows.size == 2) {
            val (first, second) = lows
            val macdFirst = macdAt(first.index)
            val macdSecond = macdAt(second.index)
            if (macdFirst != null && macdSecond != null &&
                second.price < first.price && macdSecond > macdFirst
            ) {
                return MacdDivergence.BULLISH
            }
        }

        val highs = swings
            .filter { it.type == SwingType.HIGH && it.index >= windowStart }
            .takeLast(2)

        if (highs.size == 2) {
            val (first, second) = highs
            val macdFirst = macdAt(first.index)
            val macdSecond = macdAt(second.index)
            if (macdFirst != null && macdSecond != null &&
                second.price > first.price && macdSecond < macdFirst
            ) {
                return MacdDivergence.BEARISH
            }
        }

        return null
    }

    // ----------------------------------------------------------------------

    /** Standard EMA seeded with the SMA of the first [period] values. */
    private fun ema(values: DoubleArray, period: Int): DoubleArray {
        val out = DoubleArray(values.size) { Double.NaN }
        if (values.size < period) return out

        var sum = 0.0
        for (i in 0 until period) sum += values[i]
        var previous = sum / period
        out[period - 1] = previous

        val multiplier = 2.0 / (period + 1)
        for (i in period until values.size) {
            previous = (values[i] - previous) * multiplier + previous
            out[i] = previous
        }
        return out
    }

    /**
     * EMA over a series that begins with NaN. Seeds from the first real value
     * rather than index zero, so the signal line is not poisoned by the MACD
     * warm-up period.
     */
    private fun emaOfSeries(values: DoubleArray, period: Int): DoubleArray {
        val out = DoubleArray(values.size) { Double.NaN }
        val start = values.indexOfFirst { !it.isNaN() }
        if (start < 0 || values.size - start < period) return out

        var sum = 0.0
        for (i in start until start + period) sum += values[i]
        var previous = sum / period
        out[start + period - 1] = previous

        val multiplier = 2.0 / (period + 1)
        for (i in (start + period) until values.size) {
            previous = (values[i] - previous) * multiplier + previous
            out[i] = previous
        }
        return out
    }

    private const val DIVERGENCE_WINDOW_BARS = 60
}