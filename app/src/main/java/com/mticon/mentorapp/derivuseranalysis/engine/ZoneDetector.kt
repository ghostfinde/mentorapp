package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle

/**
 * Finds fair value gaps — three-candle imbalances where the middle bar moved
 * so hard that the wicks either side never overlapped.
 *
 * Bullish gap: candle[i-1].high < candle[i+1].low
 * Bearish gap: candle[i-1].low  > candle[i+1].high
 *
 * The gap between those two prices is a stretch of chart where one side never
 * got to trade. Price often returns to it, which makes unfilled gaps some of
 * the more useful levels to draw — and they are cheap to compute exactly,
 * with no fitting or scoring involved.
 *
 * Heavily used in the SMC-influenced material most South African mentors
 * teach, so these tend to be the annotations users recognise first.
 */
class ZoneDetector(
    private val minAtrMultiple: Double = 0.25,
    private val maximumZones: Int = 6
) {

    fun detect(candles: List<Candle>, atr: Double): List<Zone> {
        if (candles.size < 3 || atr <= 0.0) return emptyList()

        val minimumHeight = atr * minAtrMultiple
        val found = mutableListOf<Zone>()

        for (i in 1 until candles.lastIndex) {
            val before = candles[i - 1]
            val impulse = candles[i]
            val after = candles[i + 1]

            if (before.high < after.low) {
                val height = after.low - before.high
                if (height >= minimumHeight) {
                    found.add(
                        buildZone(
                            candles = candles,
                            type = ZoneType.FVG_BULLISH,
                            top = after.low,
                            bottom = before.high,
                            impulseIndex = i,
                            impulseEpoch = impulse.epoch
                        )
                    )
                }
            } else if (before.low > after.high) {
                val height = before.low - after.high
                if (height >= minimumHeight) {
                    found.add(
                        buildZone(
                            candles = candles,
                            type = ZoneType.FVG_BEARISH,
                            top = before.low,
                            bottom = after.high,
                            impulseIndex = i,
                            impulseEpoch = impulse.epoch
                        )
                    )
                }
            }
        }

        // Unfilled gaps first — those are the ones still in play — then most
        // recent. Filled ones are kept only as context for what price already
        // rebalanced.
        return found
            .sortedWith(compareBy<Zone> { it.filled }.thenByDescending { it.startIndex })
            .take(maximumZones)
    }

    /**
     * A gap counts as filled once a later candle has traded all the way
     * through it — low at or below the bottom for a bullish gap, high at or
     * above the top for a bearish one. Partial entry into a gap is not a fill;
     * price commonly wicks in and rejects, and calling that filled would erase
     * the level right when it is doing its job.
     */
    private fun buildZone(
        candles: List<Candle>,
        type: ZoneType,
        top: Double,
        bottom: Double,
        impulseIndex: Int,
        impulseEpoch: Long
    ): Zone {
        var filledAt: Int? = null

        for (i in (impulseIndex + 2)..candles.lastIndex) {
            val candle = candles[i]
            val isFilled = when (type) {
                ZoneType.FVG_BULLISH -> candle.low <= bottom
                ZoneType.FVG_BEARISH -> candle.high >= top
            }
            if (isFilled) {
                filledAt = i
                break
            }
        }

        return Zone(
            type = type,
            top = top,
            bottom = bottom,
            startIndex = impulseIndex,
            startEpoch = impulseEpoch,
            endEpoch = candles[filledAt ?: candles.lastIndex].epoch,
            filled = filledAt != null,
            filledAtIndex = filledAt
        )
    }
}