package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import kotlin.math.abs

/**
 * Scores how many independent conditions agree on a direction.
 *
 * This is the closest thing in the package to a signal, and it is deliberately
 * built as a CHECKLIST rather than a verdict. The score and the reasons are
 * shown together, so the user can see that three of the four agreeing
 * conditions are momentum-based and weigh that for themselves.
 *
 * Design rule that must survive future edits: structure decides direction,
 * everything else confirms. MACD never outvotes price. A bullish crossover in
 * a confirmed downtrend is a bounce, and a tool that calls it a buy is the
 * kind of tool traders stop trusting after two bad weeks.
 *
 * ---------------------------------------------------------------------------
 * LABELLING
 *
 * Set USE_DIRECTIVE_LABELS to true to show BUY / SELL instead of
 * BULLISH / BEARISH. Understand what changes before you do:
 *
 *   - "Bullish confluence, 4 of 6" describes the chart. The user decides.
 *   - "BUY" instructs. In South Africa that reads much more like financial
 *     advice, which is FSCA-regulated territory, and beginners act on it
 *     without reading the checklist underneath.
 *
 * The computation is identical either way. Only the words change, and the
 * words are the part that carries the risk.
 * ---------------------------------------------------------------------------
 */
const val USE_DIRECTIVE_LABELS = false

enum class SignalDirection {
    BULLISH,
    BEARISH,
    NEUTRAL;

    fun label(): String = when (this) {
        BULLISH -> if (USE_DIRECTIVE_LABELS) "BUY" else "BULLISH"
        BEARISH -> if (USE_DIRECTIVE_LABELS) "SELL" else "BEARISH"
        NEUTRAL -> if (USE_DIRECTIVE_LABELS) "WAIT" else "NO EDGE"
    }
}

enum class SignalStrength(val label: String) {
    STRONG("Strong confluence"),
    MODERATE("Moderate confluence"),
    WEAK("Weak confluence"),
    NONE("Conditions disagree")
}

/**
 * One condition and what it found.
 *
 * [detail] is shown to the user verbatim, so it must state the evidence, not
 * the conclusion — "Higher highs and higher lows", not "Trend is good".
 */
data class ConfluenceCheck(
    val label: String,
    val direction: SignalDirection,
    val detail: String,
    val weight: Int = 1
) {
    val passed: Boolean get() = direction != SignalDirection.NEUTRAL
}

data class ConfluenceResult(
    val direction: SignalDirection,
    val score: Int,
    val maxScore: Int,
    val strength: SignalStrength,
    val checks: List<ConfluenceCheck>,
    val macd: MacdResult?
) {
    val headline: String
        get() = if (direction == SignalDirection.NEUTRAL) {
            SignalDirection.NEUTRAL.label()
        } else {
            "${direction.label()} · $score of $maxScore"
        }

    /** Checks that agreed with the final direction. */
    val agreeing: List<ConfluenceCheck> get() = checks.filter { it.direction == direction }

    /** Checks that pointed the other way — worth showing, not hiding. */
    val opposing: List<ConfluenceCheck>
        get() = checks.filter {
            it.passed && direction != SignalDirection.NEUTRAL && it.direction != direction
        }
}

object ConfluenceScorer {

    /** Below this many agreeing points there is no meaningful edge to show. */
    private const val MINIMUM_SCORE = 3

    private const val STRONG_RATIO = 0.70
    private const val MODERATE_RATIO = 0.50

    /** A pattern older than this is history, not confirmation. */
    private const val PATTERN_MAX_BARS_AGO = 3

    /** How close price must be to a level for proximity to count, in ATR. */
    private const val LEVEL_PROXIMITY_ATR = 1.5

    fun score(candles: List<Candle>, result: AnalysisResult): ConfluenceResult {
        val macd = MacdCalculator.calculate(candles, result.swings)

        val checks = listOf(
            structureCheck(result),
            breakCheck(result),
            trendlineCheck(result),
            patternCheck(result),
            macdMomentumCheck(macd),
            macdDivergenceCheck(macd)
        )

        val bullish = checks.filter { it.direction == SignalDirection.BULLISH }.sumOf { it.weight }
        val bearish = checks.filter { it.direction == SignalDirection.BEARISH }.sumOf { it.weight }
        val maxScore = checks.sumOf { it.weight }

        val direction = when {
            bullish > bearish && bullish >= MINIMUM_SCORE -> SignalDirection.BULLISH
            bearish > bullish && bearish >= MINIMUM_SCORE -> SignalDirection.BEARISH
            else -> SignalDirection.NEUTRAL
        }

        val score = when (direction) {
            SignalDirection.BULLISH -> bullish
            SignalDirection.BEARISH -> bearish
            SignalDirection.NEUTRAL -> maxOf(bullish, bearish)
        }

        val ratio = if (maxScore == 0) 0.0 else score.toDouble() / maxScore
        val strength = when {
            direction == SignalDirection.NEUTRAL -> SignalStrength.NONE
            ratio >= STRONG_RATIO -> SignalStrength.STRONG
            ratio >= MODERATE_RATIO -> SignalStrength.MODERATE
            else -> SignalStrength.WEAK
        }

        return ConfluenceResult(
            direction = direction,
            score = score,
            maxScore = maxScore,
            strength = strength,
            checks = checks,
            macd = macd
        )
    }

    // ----------------------------------------------------------------------

    /**
     * Weighted double. Structure is the only thing here that describes what
     * price is actually doing; everything else is derived from it or lags it.
     * If structure and MACD disagree, structure should win on points.
     */
    private fun structureCheck(result: AnalysisResult): ConfluenceCheck {
        val sequence = result.structure.sequence.takeLast(4).joinToString(" → ")
        return when (result.structure.bias) {
            Bias.BULLISH -> ConfluenceCheck(
                label = "Market structure",
                direction = SignalDirection.BULLISH,
                detail = if (sequence.isEmpty()) "Higher highs and higher lows"
                else "Higher highs and higher lows  ($sequence)",
                weight = 2
            )

            Bias.BEARISH -> ConfluenceCheck(
                label = "Market structure",
                direction = SignalDirection.BEARISH,
                detail = if (sequence.isEmpty()) "Lower highs and lower lows"
                else "Lower highs and lower lows  ($sequence)",
                weight = 2
            )

            Bias.RANGING -> ConfluenceCheck(
                label = "Market structure",
                direction = SignalDirection.NEUTRAL,
                detail = "Highs and lows disagree — no clean trend",
                weight = 2
            )
        }
    }

    /**
     * A break of structure confirms continuation. A change of character AFTER
     * it cancels that confirmation rather than merely reducing it — the last
     * thing price did was break the other way.
     */
    private fun breakCheck(result: AnalysisResult): ConfluenceCheck {
        val bos = result.structure.lastBos
        val choch = result.structure.lastChoch

        if (choch != null && (bos == null || choch.index > bos.index)) {
            return ConfluenceCheck(
                label = "Break of structure",
                direction = if (choch.direction == Direction.UP) SignalDirection.BULLISH
                else SignalDirection.BEARISH,
                detail = "Change of character — price broke the other way most recently"
            )
        }

        if (bos == null) {
            return ConfluenceCheck(
                label = "Break of structure",
                direction = SignalDirection.NEUTRAL,
                detail = "No structural break in the window"
            )
        }

        val barsAgo = result.candleCount - 1 - bos.index
        return ConfluenceCheck(
            label = "Break of structure",
            direction = if (bos.direction == Direction.UP) SignalDirection.BULLISH
            else SignalDirection.BEARISH,
            detail = "Broke ${if (bos.direction == Direction.UP) "above" else "below"} " +
                    "structure $barsAgo bars ago"
        )
    }

    private fun trendlineCheck(result: AnalysisResult): ConfluenceCheck {
        val line = result.trendlines.maxByOrNull { it.touches }
            ?: return ConfluenceCheck(
                label = "Trendline",
                direction = SignalDirection.NEUTRAL,
                detail = "No valid trendline"
            )

        val bullish = line.type == TrendlineType.ASCENDING_SUPPORT
        return ConfluenceCheck(
            label = "Trendline",
            direction = if (bullish) SignalDirection.BULLISH else SignalDirection.BEARISH,
            detail = "${line.type.label} holding, ${line.touches} touches"
        )
    }

    /**
     * Directional candlestick patterns only, and only recent ones. Inside bars
     * and dojis are pauses, not direction, so they score nothing.
     *
     * A pattern on the still-forming bar is excluded — it can vanish before
     * the candle closes, and a signal that disappears is worse than no signal.
     */
    private fun patternCheck(result: AnalysisResult): ConfluenceCheck {
        val pattern = result.patterns
            .filter { it.barsAgo in 1..PATTERN_MAX_BARS_AGO && it.type.direction != null }
            .minByOrNull { it.barsAgo }
            ?: return ConfluenceCheck(
                label = "Candlestick pattern",
                direction = SignalDirection.NEUTRAL,
                detail = "No confirmed directional pattern in the last " +
                        "$PATTERN_MAX_BARS_AGO bars"
            )

        val bullish = pattern.type.direction == Direction.UP
        val timing = if (pattern.barsAgo == 1) "on the previous bar"
        else "${pattern.barsAgo} bars ago"

        return ConfluenceCheck(
            label = "Candlestick pattern",
            direction = if (bullish) SignalDirection.BULLISH else SignalDirection.BEARISH,
            detail = "${pattern.type.label} $timing"
        )
    }

    /**
     * Histogram sign gives direction. A fresh crossover is worth more than a
     * histogram that has been positive for thirty bars, so the detail says
     * which it is — an old crossover is stale information dressed as new.
     */
    private fun macdMomentumCheck(macd: MacdResult?): ConfluenceCheck {
        if (macd == null) {
            return ConfluenceCheck(
                label = "MACD momentum",
                direction = SignalDirection.NEUTRAL,
                detail = "Not enough bars to calculate"
            )
        }

        return when {
            macd.bullishCross -> ConfluenceCheck(
                label = "MACD momentum",
                direction = SignalDirection.BULLISH,
                detail = "Crossed above signal on this bar"
            )

            macd.bearishCross -> ConfluenceCheck(
                label = "MACD momentum",
                direction = SignalDirection.BEARISH,
                detail = "Crossed below signal on this bar"
            )

            macd.isBullishMomentum -> ConfluenceCheck(
                label = "MACD momentum",
                direction = SignalDirection.BULLISH,
                detail = if (macd.isExpanding) "Above signal and expanding"
                else "Above signal but flattening"
            )

            macd.isBearishMomentum -> ConfluenceCheck(
                label = "MACD momentum",
                direction = SignalDirection.BEARISH,
                detail = if (macd.isExpanding) "Below signal and expanding"
                else "Below signal but flattening"
            )

            else -> ConfluenceCheck(
                label = "MACD momentum",
                direction = SignalDirection.NEUTRAL,
                detail = "Flat"
            )
        }
    }

    /**
     * The most valuable check here, and the only one telling you something the
     * candles do not already show.
     */
    private fun macdDivergenceCheck(macd: MacdResult?): ConfluenceCheck {
        val divergence = macd?.divergence
            ?: return ConfluenceCheck(
                label = "MACD divergence",
                direction = SignalDirection.NEUTRAL,
                detail = "None between the recent swings"
            )

        return when (divergence) {
            MacdDivergence.BULLISH -> ConfluenceCheck(
                label = "MACD divergence",
                direction = SignalDirection.BULLISH,
                detail = "Price made a lower low, momentum made a higher low"
            )

            MacdDivergence.BEARISH -> ConfluenceCheck(
                label = "MACD divergence",
                direction = SignalDirection.BEARISH,
                detail = "Price made a higher high, momentum made a lower high"
            )
        }
    }

    /**
     * Not scored, but useful context for the UI: how close price is to the
     * nearest level in the signal's direction.
     */
    fun distanceToNearestLevel(result: AnalysisResult, direction: SignalDirection): Level? =
        when (direction) {
            SignalDirection.BULLISH -> result.nearestSupport
            SignalDirection.BEARISH -> result.nearestResistance
            SignalDirection.NEUTRAL -> null
        }?.takeIf {
            abs(it.mid - result.lastClose) <= result.atr * LEVEL_PROXIMITY_ATR
        }
}