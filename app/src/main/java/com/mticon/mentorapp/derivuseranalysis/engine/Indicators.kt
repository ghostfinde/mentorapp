package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import kotlin.math.abs
import kotlin.math.max

/**
 * The only indicator in this package, and it is not shown to the user.
 *
 * ATR exists so every other detector can express its thresholds as a multiple
 * of current volatility instead of a hardcoded number of pips. That is what
 * lets the same code work on EUR/USD, which moves 6 pips in a 15-minute bar,
 * and on Volatility 75, which can move hundreds. Never hardcode a price
 * distance anywhere in the engine — scale it by ATR.
 */
object Indicators {

    /**
     * True range: the greater of the current bar's range and its gap from the
     * previous close. Falls back to plain range for the first bar.
     */
    fun trueRange(current: Candle, previous: Candle?): Double {
        if (previous == null) return current.range
        return max(
            current.range,
            max(
                abs(current.high - previous.close),
                abs(current.low - previous.close)
            )
        )
    }

    /**
     * Wilder-smoothed average true range over [period] bars.
     *
     * Returns the single most recent value. Falls back to a simple mean of
     * whatever is available when there are fewer than [period] candles, and
     * to 0.0 for an empty list.
     */
    fun atr(candles: List<Candle>, period: Int = 14): Double {
        if (candles.isEmpty()) return 0.0
        if (candles.size == 1) return candles[0].range

        val trueRanges = DoubleArray(candles.size)
        for (i in candles.indices) {
            trueRanges[i] = trueRange(candles[i], candles.getOrNull(i - 1))
        }

        if (candles.size <= period) {
            return trueRanges.average()
        }

        // Seed with the simple mean of the first `period` values, then smooth.
        var value = trueRanges.copyOfRange(0, period).average()
        for (i in period until trueRanges.size) {
            value = (value * (period - 1) + trueRanges[i]) / period
        }
        return value
    }

    /**
     * ATR at every index, for detectors that need volatility as it was at the
     * time rather than as it is now. Index 0 is seeded with its own true range.
     */
    fun atrSeries(candles: List<Candle>, period: Int = 14): DoubleArray {
        val out = DoubleArray(candles.size)
        if (candles.isEmpty()) return out

        val trueRanges = DoubleArray(candles.size)
        for (i in candles.indices) {
            trueRanges[i] = trueRange(candles[i], candles.getOrNull(i - 1))
        }

        var running = trueRanges[0]
        out[0] = running
        for (i in 1 until candles.size) {
            val effectivePeriod = if (i < period) i + 1 else period
            running = (running * (effectivePeriod - 1) + trueRanges[i]) / effectivePeriod
            out[i] = running
        }
        return out
    }

    /**
     * A non-zero ATR, guaranteed. Some synthetic feeds can produce a run of
     * identical candles; dividing by a zero ATR would throw or produce
     * infinities deep inside a detector, so every caller uses this instead.
     */
    fun safeAtr(candles: List<Candle>, period: Int = 14): Double {
        val value = atr(candles, period)
        if (value > 0.0) return value

        val fallback = candles.maxOfOrNull { it.range } ?: 0.0
        if (fallback > 0.0) return fallback

        val price = candles.lastOrNull()?.close ?: return 1e-6
        return max(abs(price) * 1e-5, 1e-6)
    }
}