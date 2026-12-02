package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import kotlin.math.abs

/**
 * Fits straight lines through swing points.
 *
 * The fiddliest detector and the least essential — build it last, and if the
 * output ever looks wrong, disable this layer before suspecting the others.
 *
 * Every pair of same-type swings defines a candidate line. A candidate
 * survives only if no candle BODY closes through it between its anchors and
 * the present bar. Bodies, not wicks: a wick through a trendline is a test,
 * and rejecting on wicks eliminates almost every line a human would actually
 * draw.
 *
 * Candidates are scored by how many swings sit on them, then the best of each
 * direction is returned. Two lines is plenty — a chart with six trendlines on
 * it communicates nothing.
 */
class TrendlineDetector(
    private val toleranceAtrMultiple: Double = 0.35,
    private val minimumTouches: Int = 2,
    private val minimumBarSpan: Int = 8
) {

    fun detect(candles: List<Candle>, swings: List<Swing>, atr: Double): List<Trendline> {
        if (swings.size < 2 || candles.size < minimumBarSpan || atr <= 0.0) return emptyList()

        val tolerance = atr * toleranceAtrMultiple
        val lows = swings.filter { it.type == SwingType.LOW }
        val highs = swings.filter { it.type == SwingType.HIGH }

        val ascending = bestLine(
            candles = candles,
            anchors = lows,
            tolerance = tolerance,
            type = TrendlineType.ASCENDING_SUPPORT
        )
        val descending = bestLine(
            candles = candles,
            anchors = highs,
            tolerance = tolerance,
            type = TrendlineType.DESCENDING_RESISTANCE
        )

        return listOfNotNull(ascending, descending)
    }

    private fun bestLine(
        candles: List<Candle>,
        anchors: List<Swing>,
        tolerance: Double,
        type: TrendlineType
    ): Trendline? {
        if (anchors.size < 2) return null

        var best: Trendline? = null

        for (a in 0 until anchors.lastIndex) {
            for (b in (a + 1)..anchors.lastIndex) {
                val start = anchors[a]
                val end = anchors[b]

                val barSpan = end.index - start.index
                if (barSpan < minimumBarSpan) continue

                val slope = (end.price - start.price) / barSpan

                // The line must actually lean the right way. A flat or wrongly
                // sloped line through two lows is a horizontal level, and that
                // is LevelDetector's job, not this one.
                val slopeIsValid = when (type) {
                    TrendlineType.ASCENDING_SUPPORT -> slope > 0.0
                    TrendlineType.DESCENDING_RESISTANCE -> slope < 0.0
                }
                if (!slopeIsValid) continue

                if (isViolated(candles, start, slope, tolerance, type)) continue

                val touches = countTouches(anchors, start, slope, tolerance)
                if (touches < minimumTouches) continue

                val candidate = Trendline(
                    type = type,
                    startIndex = start.index,
                    startEpoch = start.epoch,
                    startPrice = start.price,
                    endIndex = end.index,
                    endEpoch = end.epoch,
                    endPrice = end.price,
                    touches = touches,
                    slopePerBar = slope
                )

                // More touches wins. On a tie, prefer the line that spans more
                // bars — a longer line has survived more of the chart.
                val incumbent = best
                if (incumbent == null ||
                    candidate.touches > incumbent.touches ||
                    (candidate.touches == incumbent.touches &&
                            candidate.endIndex - candidate.startIndex >
                            incumbent.endIndex - incumbent.startIndex)
                ) {
                    best = candidate
                }
            }
        }

        return best
    }

    /**
     * True if any candle body closes through the line by more than tolerance,
     * between the first anchor and the most recent bar.
     */
    private fun isViolated(
        candles: List<Candle>,
        start: Swing,
        slope: Double,
        tolerance: Double,
        type: TrendlineType
    ): Boolean {
        for (i in start.index..candles.lastIndex) {
            val linePrice = start.price + slope * (i - start.index)
            val candle = candles[i]

            val violated = when (type) {
                TrendlineType.ASCENDING_SUPPORT ->
                    candle.bodyBottom < linePrice - tolerance

                TrendlineType.DESCENDING_RESISTANCE ->
                    candle.bodyTop > linePrice + tolerance
            }
            if (violated) return true
        }
        return false
    }

    /** How many anchors sit within tolerance of the projected line. */
    private fun countTouches(
        anchors: List<Swing>,
        start: Swing,
        slope: Double,
        tolerance: Double
    ): Int = anchors.count { anchor ->
        if (anchor.index < start.index) return@count false
        val linePrice = start.price + slope * (anchor.index - start.index)
        abs(anchor.price - linePrice) <= tolerance
    }
}