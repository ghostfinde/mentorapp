package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import kotlin.math.abs

/**
 * Derives trade geometry from an AnalysisResult.
 *
 * FROZEN RULE — read before changing anything here:
 *
 * This is NOT a signal generator and must never become one. Every price it
 * produces sits on a structure the engine already detected — a trendline, a
 * support or resistance band, a swing, or an unfilled gap. Nothing is
 * predicted, nothing is extrapolated into empty space, and no opinion is
 * formed about whether the trade is worth taking.
 *
 * If structure is unresolved, this returns null rather than picking a
 * direction. Inventing a bias to fill the card would be the exact failure the
 * rest of the package is built to avoid.
 *
 * The UI framing must stay conditional — "if this continuation holds, the
 * geometry is X" — not "buy here".
 */

enum class TradeDirection(val label: String) {
    LONG("Long scenario"),
    SHORT("Short scenario")
}

/** What piece of structure a level is sitting on. Shown to the user. */
enum class LevelAnchor(val label: String) {
    TRENDLINE("Trendline"),
    SUPPORT("Support"),
    RESISTANCE("Resistance"),
    SWING("Swing point"),
    GAP("Unfilled gap")
}

/**
 * One placed level.
 *
 * [strength] ranks candidates against each other. It is not a probability and
 * must never be presented as one.
 */
data class TradeLevel(
    val price: Double,
    val anchor: LevelAnchor,
    val description: String,
    val strength: Double
)

enum class SetupQuality(val label: String) {
    STRONG("Strong structure"),
    FAIR("Workable"),
    POOR("Poor geometry")
}

data class TradeSetup(
    val direction: TradeDirection,
    val entry: Double,
    val stop: TradeLevel,
    val target: TradeLevel,
    /** Next structure beyond the first target, when one exists. */
    val secondTarget: TradeLevel?,
    val riskPips: Int,
    val rewardPips: Int,
    val riskReward: Double,
    val secondRewardPips: Int?,
    val secondRiskReward: Double?,
    val quality: SetupQuality
) {
    val isLong: Boolean get() = direction == TradeDirection.LONG

    val stopLoss: Double get() = stop.price
    val takeProfit: Double get() = target.price

    val ratioLabel: String get() = "1 : " + String.format("%.1f", riskReward)

    val secondRatioLabel: String?
        get() = secondRiskReward?.let { "1 : " + String.format("%.1f", it) }

    val stopBasis: String get() = "Stop behind ${stop.description}"
    val targetBasis: String get() = "Target at ${target.description}"
}

object TradeLevelCalculator {

    /** Stop is pushed this far beyond its anchor so a wick does not clip it. */
    private const val STOP_BUFFER_ATR = 0.35

    /** A stop closer than this to entry is inside the noise, not behind it. */
    private const val MINIMUM_STOP_ATR = 0.8

    /** A target closer than this is not worth drawing. */
    private const val MINIMUM_TARGET_ATR = 0.5

    private const val MINIMUM_RISK_REWARD = 0.3
    private const val STRONG_RISK_REWARD = 2.0
    private const val FAIR_RISK_REWARD = 1.0

    fun calculate(result: AnalysisResult): TradeSetup? = when (result.structure.bias) {
        Bias.BULLISH -> build(result, TradeDirection.LONG)
        Bias.BEARISH -> build(result, TradeDirection.SHORT)
        Bias.RANGING -> null
    }

    // ----------------------------------------------------------------------

    private fun build(result: AnalysisResult, direction: TradeDirection): TradeSetup? {
        val entry = result.lastClose
        val atr = result.atr
        val long = direction == TradeDirection.LONG

        val stopAnchor = pickStop(result, direction, entry, atr) ?: return null
        val targets = pickTargets(result, direction, entry, atr)
        val target = targets.firstOrNull() ?: return null

        // Buffer pushes the stop past its anchor rather than sitting on it.
        val stopPrice = if (long) {
            stopAnchor.price - atr * STOP_BUFFER_ATR
        } else {
            stopAnchor.price + atr * STOP_BUFFER_ATR
        }
        val stop = stopAnchor.copy(price = stopPrice)

        val risk = abs(entry - stop.price)
        val reward = abs(target.price - entry)
        if (risk <= 0.0 || reward <= 0.0) return null

        val riskReward = reward / risk
        if (riskReward < MINIMUM_RISK_REWARD) return null

        val riskPips = DerivSymbols.toPips(result.symbol, risk)
        val rewardPips = DerivSymbols.toPips(result.symbol, reward)
        if (riskPips < 1 || rewardPips < 1) return null

        val second = targets.getOrNull(1)
        val secondReward = second?.let { abs(it.price - entry) }

        return TradeSetup(
            direction = direction,
            entry = entry,
            stop = stop,
            target = target,
            secondTarget = second,
            riskPips = riskPips,
            rewardPips = rewardPips,
            riskReward = riskReward,
            secondRewardPips = secondReward?.let { DerivSymbols.toPips(result.symbol, it) },
            secondRiskReward = secondReward?.let { it / risk },
            quality = grade(riskReward, target)
        )
    }

    // ----------------------------------------------------------------------

    /**
     * Every structure below entry (for a long) that would invalidate the idea
     * if price closed through it.
     *
     * The trendline matters most and was missing before. In a live uptrend the
     * rising line is usually ABOVE the last swing low, which makes it the
     * first thing to break — so anchoring on the swing gives a stop that is
     * both wider than necessary and slower to tell you the idea has failed.
     */
    private fun stopCandidates(
        result: AnalysisResult,
        direction: TradeDirection,
        entry: Double
    ): List<TradeLevel> {
        val long = direction == TradeDirection.LONG
        val out = mutableListOf<TradeLevel>()
        val lastIndex = result.candleCount - 1

        result.trendlines.forEach { line ->
            val projected = line.priceAt(lastIndex)
            val usable = if (long) {
                line.type == TrendlineType.ASCENDING_SUPPORT && projected < entry
            } else {
                line.type == TrendlineType.DESCENDING_RESISTANCE && projected > entry
            }
            if (usable) {
                out += TradeLevel(
                    price = projected,
                    anchor = LevelAnchor.TRENDLINE,
                    description = "the ${line.type.label.lowercase()} " +
                            "(${line.touches} touches)",
                    strength = (line.touches.coerceAtMost(5) / 5.0)
                )
            }
        }

        result.levels.forEach { level ->
            val relevant = if (long) {
                level.type == LevelType.SUPPORT && level.bottom < entry
            } else {
                level.type == LevelType.RESISTANCE && level.top > entry
            }
            if (relevant) {
                out += TradeLevel(
                    price = if (long) level.bottom else level.top,
                    anchor = if (long) LevelAnchor.SUPPORT else LevelAnchor.RESISTANCE,
                    description = "${if (long) "support" else "resistance"} " +
                            "${format(result, level.bottom)}\u2013${format(result, level.top)} " +
                            "(${level.touches} touches)",
                    strength = level.strength
                )
            }
        }

        val swing = result.swings
            .filter {
                if (long) it.type == SwingType.LOW && it.price < entry
                else it.type == SwingType.HIGH && it.price > entry
            }
            .maxByOrNull { it.index }

        swing?.let {
            out += TradeLevel(
                price = it.price,
                anchor = LevelAnchor.SWING,
                description = "the last swing ${if (long) "low" else "high"} " +
                        format(result, it.price),
                strength = 0.5
            )
        }

        return out
    }

    /**
     * Picks the anchor closest to entry that is still outside the noise band.
     *
     * Closest, not safest, because the stop belongs behind the FIRST structure
     * whose break invalidates the setup. Anything further out is a wider stop
     * protecting an idea that was already wrong.
     *
     * The MINIMUM_STOP_ATR floor is what stops that logic collapsing into a
     * one-pip stop when a trendline happens to run right under price.
     */
    private fun pickStop(
        result: AnalysisResult,
        direction: TradeDirection,
        entry: Double,
        atr: Double
    ): TradeLevel? {
        val long = direction == TradeDirection.LONG
        val minimumDistance = atr * MINIMUM_STOP_ATR

        val valid = stopCandidates(result, direction, entry)
            .filter { abs(entry - it.price) >= minimumDistance }

        return if (long) valid.maxByOrNull { it.price } else valid.minByOrNull { it.price }
    }

    /**
     * Structures ahead of price, nearest first. The first is TP1, the second
     * is TP2 for anyone scaling out.
     *
     * A descending trendline overhead is a real ceiling in an uptrend, so it
     * belongs here alongside resistance bands — that is the other half of what
     * was missing.
     */
    private fun pickTargets(
        result: AnalysisResult,
        direction: TradeDirection,
        entry: Double,
        atr: Double
    ): List<TradeLevel> {
        val long = direction == TradeDirection.LONG
        val minimumDistance = atr * MINIMUM_TARGET_ATR
        val lastIndex = result.candleCount - 1
        val out = mutableListOf<TradeLevel>()

        result.levels.forEach { level ->
            val relevant = if (long) {
                level.type == LevelType.RESISTANCE && level.bottom > entry
            } else {
                level.type == LevelType.SUPPORT && level.top < entry
            }
            if (relevant) {
                out += TradeLevel(
                    price = if (long) level.bottom else level.top,
                    anchor = if (long) LevelAnchor.RESISTANCE else LevelAnchor.SUPPORT,
                    description = "${if (long) "resistance" else "support"} " +
                            "${format(result, level.bottom)}\u2013${format(result, level.top)} " +
                            "(${level.touches} touches)",
                    strength = level.strength
                )
            }
        }

        result.trendlines.forEach { line ->
            val projected = line.priceAt(lastIndex)
            val usable = if (long) {
                line.type == TrendlineType.DESCENDING_RESISTANCE && projected > entry
            } else {
                line.type == TrendlineType.ASCENDING_SUPPORT && projected < entry
            }
            if (usable) {
                out += TradeLevel(
                    price = projected,
                    anchor = LevelAnchor.TRENDLINE,
                    description = "the ${line.type.label.lowercase()} " +
                            "(${line.touches} touches)",
                    strength = (line.touches.coerceAtMost(5) / 5.0)
                )
            }
        }

        result.unfilledZones.forEach { zone ->
            val edge = if (long) zone.bottom else zone.top
            val relevant = if (long) edge > entry else edge < entry
            if (relevant) {
                out += TradeLevel(
                    price = edge,
                    anchor = LevelAnchor.GAP,
                    description = "the unfilled gap " +
                            "${format(result, zone.bottom)}\u2013${format(result, zone.top)}",
                    // Gaps rank below tested levels — an imbalance is where
                    // price moved fast, not where it has repeatedly turned.
                    strength = 0.35
                )
            }
        }

        return out
            .filter { abs(it.price - entry) >= minimumDistance }
            .sortedBy { abs(it.price - entry) }
            // Two anchors within a third of an ATR are the same level twice.
            .fold(mutableListOf()) { acc, candidate ->
                val duplicate = acc.any { abs(it.price - candidate.price) < atr * 0.33 }
                if (!duplicate) acc.add(candidate)
                acc
            }
    }

    // ----------------------------------------------------------------------

    /**
     * Grades the SHAPE of the numbers and the quality of the target's anchor.
     * A target sitting on a band tested four times is a more meaningful place
     * for a move to stall than one sitting on a gap edge.
     *
     * This says the setup is well proportioned. It does not say it will work.
     */
    private fun grade(riskReward: Double, target: TradeLevel): SetupQuality = when {
        riskReward >= STRONG_RISK_REWARD && target.strength >= 0.6 -> SetupQuality.STRONG
        riskReward >= FAIR_RISK_REWARD -> SetupQuality.FAIR
        else -> SetupQuality.POOR
    }

    private fun format(result: AnalysisResult, price: Double): String =
        DerivSymbols.format(result.symbol, price)
}