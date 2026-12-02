package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle

/**
 * Turns a list of swings into market structure: the HH/HL/LH/LL sequence, an
 * overall bias, and the points where price broke a prior extreme.
 *
 * The distinction that matters:
 *   BOS   — price broke a level in the direction it was already travelling.
 *           Continuation.
 *   CHOCH — price broke a level against that direction. The first hint the
 *           trend is in trouble, and the single most useful thing on the chart.
 *
 * Breaks are recorded at the candle whose CLOSE went through the level, not at
 * the swing that created it, and not on a wick. A wick through a level is not
 * a break — that rule is what stops every long shadow registering as a
 * structural event.
 */
object StructureAnalyzer {

    fun analyze(candles: List<Candle>, swings: List<Swing>): Structure {
        if (swings.size < 2) {
            return Structure(Bias.RANGING, emptyList(), null, null)
        }

        val points = labelSwings(swings)
        val breaks = findBreaks(candles, swings)

        return Structure(
            bias = determineBias(points, breaks),
            points = points,
            lastBos = breaks.lastOrNull { it.kind == BreakKind.BOS },
            lastChoch = breaks.lastOrNull { it.kind == BreakKind.CHOCH }
        )
    }

    /**
     * Each high is compared with the previous high, each low with the previous
     * low. The first of each type has nothing to compare against and is
     * skipped rather than guessed at.
     */
    private fun labelSwings(swings: List<Swing>): List<StructurePoint> {
        val out = mutableListOf<StructurePoint>()
        var previousHigh: Swing? = null
        var previousLow: Swing? = null

        for (swing in swings) {
            when (swing.type) {
                SwingType.HIGH -> {
                    previousHigh?.let { prior ->
                        out.add(
                            StructurePoint(
                                swing,
                                if (swing.price > prior.price) StructureLabel.HH
                                else StructureLabel.LH
                            )
                        )
                    }
                    previousHigh = swing
                }

                SwingType.LOW -> {
                    previousLow?.let { prior ->
                        out.add(
                            StructurePoint(
                                swing,
                                if (swing.price > prior.price) StructureLabel.HL
                                else StructureLabel.LL
                            )
                        )
                    }
                    previousLow = swing
                }
            }
        }

        return out
    }

    /**
     * Walks the swings in order, tracking the most recent confirmed high and
     * low. When a later swing exceeds one of them, searches the candles
     * between the two for the first CLOSE through the level and records the
     * break there.
     */
    private fun findBreaks(candles: List<Candle>, swings: List<Swing>): List<StructureBreak> {
        val out = mutableListOf<StructureBreak>()
        var lastHigh: Swing? = null
        var lastLow: Swing? = null
        var direction: Direction? = null

        for (swing in swings) {
            when (swing.type) {
                SwingType.HIGH -> {
                    val prior = lastHigh
                    if (prior != null && swing.price > prior.price) {
                        val breakIndex = firstCloseAbove(candles, prior.price, prior.index, swing.index)
                        if (breakIndex != null) {
                            out.add(
                                StructureBreak(
                                    index = breakIndex,
                                    epoch = candles[breakIndex].epoch,
                                    price = prior.price,
                                    direction = Direction.UP,
                                    kind = if (direction == Direction.DOWN) BreakKind.CHOCH
                                    else BreakKind.BOS
                                )
                            )
                            direction = Direction.UP
                        }
                    }
                    lastHigh = swing
                }

                SwingType.LOW -> {
                    val prior = lastLow
                    if (prior != null && swing.price < prior.price) {
                        val breakIndex = firstCloseBelow(candles, prior.price, prior.index, swing.index)
                        if (breakIndex != null) {
                            out.add(
                                StructureBreak(
                                    index = breakIndex,
                                    epoch = candles[breakIndex].epoch,
                                    price = prior.price,
                                    direction = Direction.DOWN,
                                    kind = if (direction == Direction.UP) BreakKind.CHOCH
                                    else BreakKind.BOS
                                )
                            )
                            direction = Direction.DOWN
                        }
                    }
                    lastLow = swing
                }
            }
        }

        return out
    }

    private fun firstCloseAbove(
        candles: List<Candle>,
        level: Double,
        fromIndex: Int,
        toIndex: Int
    ): Int? {
        val start = (fromIndex + 1).coerceAtLeast(0)
        val end = toIndex.coerceAtMost(candles.lastIndex)
        for (i in start..end) {
            if (candles[i].close > level) return i
        }
        return null
    }

    private fun firstCloseBelow(
        candles: List<Candle>,
        level: Double,
        fromIndex: Int,
        toIndex: Int
    ): Int? {
        val start = (fromIndex + 1).coerceAtLeast(0)
        val end = toIndex.coerceAtMost(candles.lastIndex)
        for (i in start..end) {
            if (candles[i].close < level) return i
        }
        return null
    }

    /**
     * Bias comes from the last two labelled points where highs and lows agree.
     * Highs rising while lows fall is a broadening range, not a trend, and is
     * reported as RANGING rather than forced into a direction.
     *
     * A change of character more recent than the last break of structure
     * downgrades a trend to RANGING — the trend is no longer confirmed, but
     * one break is not yet a reversal.
     */
    private fun determineBias(
        points: List<StructurePoint>,
        breaks: List<StructureBreak>
    ): Bias {
        val recent = points.takeLast(4)
        val highs = recent.filter { it.label == StructureLabel.HH || it.label == StructureLabel.LH }
        val lows = recent.filter { it.label == StructureLabel.HL || it.label == StructureLabel.LL }

        val lastHigh = highs.lastOrNull()?.label
        val lastLow = lows.lastOrNull()?.label

        val raw = when {
            lastHigh == StructureLabel.HH && lastLow == StructureLabel.HL -> Bias.BULLISH
            lastHigh == StructureLabel.LH && lastLow == StructureLabel.LL -> Bias.BEARISH
            else -> Bias.RANGING
        }

        if (raw == Bias.RANGING) return raw

        val lastBos = breaks.lastOrNull { it.kind == BreakKind.BOS }
        val lastChoch = breaks.lastOrNull { it.kind == BreakKind.CHOCH }
        if (lastChoch != null && (lastBos == null || lastChoch.index > lastBos.index)) {
            return Bias.RANGING
        }

        return raw
    }
}