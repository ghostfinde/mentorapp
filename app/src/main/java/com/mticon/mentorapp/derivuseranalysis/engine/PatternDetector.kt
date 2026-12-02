package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle

/**
 * Candlestick patterns on the most recent bars.
 *
 * Only the last [scanDepth] candles are scanned. A pin bar forty bars back is
 * not information, it is clutter, and marking every pattern across 500 bars
 * buries the one that matters.
 *
 * Everything here is a pure OHLC comparison, which is why patterns are the
 * cheapest and most reliable thing the engine produces. Thresholds are
 * expressed against the candle's own range rather than in pips, so they work
 * unchanged on majors and on synthetics.
 */
class PatternDetector(
    private val scanDepth: Int = 12,
    private val minAtrMultiple: Double = 0.4
) {

    fun detect(candles: List<Candle>, atr: Double): List<Pattern> {
        if (candles.size < 2) return emptyList()

        val lastIndex = candles.lastIndex
        val start = (candles.size - scanDepth).coerceAtLeast(1)
        val minimumRange = atr * minAtrMultiple
        val out = mutableListOf<Pattern>()

        for (i in start..lastIndex) {
            val candle = candles[i]
            val previous = candles[i - 1]

            // A bar that barely moved cannot be a signal regardless of shape.
            if (candle.range < minimumRange) continue

            val type = classify(candle, previous)
            if (type != null) {
                out.add(
                    Pattern(
                        type = type,
                        index = i,
                        epoch = candle.epoch,
                        price = candle.close,
                        barsAgo = lastIndex - i
                    )
                )
            }
        }

        return out
    }

    /**
     * Ordered by significance, and only one pattern is reported per candle.
     * A bar can technically be both a doji and an inside bar; reporting both
     * doubles the annotations without adding meaning, so the stronger reading
     * wins.
     */
    private fun classify(candle: Candle, previous: Candle): PatternType? = when {
        isBullishEngulfing(candle, previous) -> PatternType.BULLISH_ENGULFING
        isBearishEngulfing(candle, previous) -> PatternType.BEARISH_ENGULFING
        isBullishPinBar(candle) -> PatternType.BULLISH_PIN_BAR
        isBearishPinBar(candle) -> PatternType.BEARISH_PIN_BAR
        candle.isInsideBarOf(previous) -> PatternType.INSIDE_BAR
        isDoji(candle) -> PatternType.DOJI
        else -> null
    }

    /**
     * A bullish bar whose body swallows the previous bearish body. Bodies are
     * compared, not full ranges — the wicks are noise, the body is where the
     * transfer of control shows up.
     */
    private fun isBullishEngulfing(candle: Candle, previous: Candle): Boolean =
        candle.isBullish &&
                previous.isBearish &&
                candle.bodyEngulfs(previous) &&
                candle.bodySize > previous.bodySize

    private fun isBearishEngulfing(candle: Candle, previous: Candle): Boolean =
        candle.isBearish &&
                previous.isBullish &&
                candle.bodyEngulfs(previous) &&
                candle.bodySize > previous.bodySize

    /**
     * Long lower wick, small body sitting in the upper third, negligible upper
     * wick. Price went down and was rejected — that rejection is the signal,
     * not the close direction, so the body colour is not checked.
     */
    private fun isBullishPinBar(candle: Candle): Boolean {
        if (candle.range <= 0.0) return false
        return candle.lowerWick >= candle.range * 0.6 &&
                candle.bodyRatio <= 0.3 &&
                candle.upperWick <= candle.range * 0.15
    }

    private fun isBearishPinBar(candle: Candle): Boolean {
        if (candle.range <= 0.0) return false
        return candle.upperWick >= candle.range * 0.6 &&
                candle.bodyRatio <= 0.3 &&
                candle.lowerWick <= candle.range * 0.15
    }

    /** Open and close effectively equal — indecision, no winner on the bar. */
    private fun isDoji(candle: Candle): Boolean =
        candle.range > 0.0 && candle.bodyRatio <= 0.1
}