package com.mticon.mentorapp.derivuseranalysis.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A single OHLC candle.
 *
 * FROZEN CONTRACT: lists of Candle are always ordered oldest-first.
 * Index 0 is the oldest bar, lastIndex is the most recent.
 * Every detector in the engine package assumes this ordering.
 *
 * [epoch] is the candle OPEN time in seconds since the Unix epoch,
 * which is what Deriv returns.
 */
data class Candle(
    val epoch: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double
) {

    val isBullish: Boolean get() = close >= open

    val isBearish: Boolean get() = close < open

    /** Higher of open and close. */
    val bodyTop: Double get() = max(open, close)

    /** Lower of open and close. */
    val bodyBottom: Double get() = min(open, close)

    /** Full high-to-low distance. */
    val range: Double get() = high - low

    /** Absolute open-to-close distance. */
    val bodySize: Double get() = abs(close - open)

    /** Distance from body top to high. */
    val upperWick: Double get() = high - bodyTop

    /** Distance from low to body bottom. */
    val lowerWick: Double get() = bodyBottom - low

    /** Midpoint of the full range. */
    val midpoint: Double get() = (high + low) / 2.0

    /**
     * Body size as a fraction of total range, 0.0 to 1.0.
     * Near 0 means a doji, near 1 means a marubozu.
     * Returns 0 for a zero-range candle rather than dividing by zero.
     */
    val bodyRatio: Double get() = if (range <= 0.0) 0.0 else bodySize / range

    /** True if this candle's body fully contains [other]'s body. */
    fun bodyEngulfs(other: Candle): Boolean =
        bodyTop >= other.bodyTop && bodyBottom <= other.bodyBottom

    /** True if this candle's full range sits inside [other]'s full range. */
    fun isInsideBarOf(other: Candle): Boolean =
        high <= other.high && low >= other.low

    companion object {

        /**
         * Defensive parse of one Deriv candle object.
         * Returns null if any required field is missing or non-numeric,
         * so a single malformed entry can be skipped instead of failing
         * the whole request.
         */
        fun fromDerivJson(json: org.json.JSONObject): Candle? {
            return try {
                Candle(
                    epoch = json.getLong("epoch"),
                    open = json.getDouble("open"),
                    high = json.getDouble("high"),
                    low = json.getDouble("low"),
                    close = json.getDouble("close")
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

/** Highest high across the list, or null if empty. */
fun List<Candle>.highestHigh(): Double? = maxByOrNull { it.high }?.high

/** Lowest low across the list, or null if empty. */
fun List<Candle>.lowestLow(): Double? = minByOrNull { it.low }?.low

/**
 * Sanity check for data returned by the API.
 * Rejects lists that are too short, out of order, or contain
 * impossible OHLC relationships.
 */
fun List<Candle>.isUsable(minimumSize: Int = 30): Boolean {
    if (size < minimumSize) return false
    for (i in indices) {
        val c = this[i]
        if (c.high < c.low) return false
        if (c.open > c.high || c.open < c.low) return false
        if (c.close > c.high || c.close < c.low) return false
        if (i > 0 && c.epoch <= this[i - 1].epoch) return false
    }
    return true
}