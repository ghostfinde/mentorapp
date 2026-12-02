package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe

/**
 * Every result type produced by the engine.
 *
 * FROZEN CONTRACT: nothing in this file may reference an Android class or a
 * pixel coordinate. Prices are prices, times are epochs, positions are candle
 * indices. Rendering converts to pixels; the engine never does.
 *
 * All indices refer to positions in the oldest-first candle list that was
 * analysed. `barsAgo` is `lastIndex - index`, so 0 is the current bar.
 */

enum class Bias(val label: String) {
    BULLISH("Bullish"),
    BEARISH("Bearish"),
    RANGING("Ranging")
}

enum class Direction { UP, DOWN }

// --------------------------------------------------------------------------
// Swings
// --------------------------------------------------------------------------

enum class SwingType { HIGH, LOW }

/** A confirmed turning point in price. */
data class Swing(
    val index: Int,
    val epoch: Long,
    val price: Double,
    val type: SwingType
)

// --------------------------------------------------------------------------
// Market structure
// --------------------------------------------------------------------------

/** Higher high, higher low, lower high, lower low. */
enum class StructureLabel(val short: String, val label: String) {
    HH("HH", "Higher high"),
    HL("HL", "Higher low"),
    LH("LH", "Lower high"),
    LL("LL", "Lower low")
}

data class StructurePoint(
    val swing: Swing,
    val label: StructureLabel
)

/**
 * BOS is a break in the direction price was already going — continuation.
 * CHOCH is the first break against it — the earliest warning of a turn.
 */
enum class BreakKind(val label: String) {
    BOS("Break of structure"),
    CHOCH("Change of character")
}

/**
 * [index] is the candle that closed through [price], not the swing that
 * created the level. That is the bar a trader would have seen it happen.
 */
data class StructureBreak(
    val index: Int,
    val epoch: Long,
    val price: Double,
    val direction: Direction,
    val kind: BreakKind
)

data class Structure(
    val bias: Bias,
    val points: List<StructurePoint>,
    val lastBos: StructureBreak?,
    val lastChoch: StructureBreak?
) {
    val sequence: List<String> get() = points.map { it.label.short }
}

// --------------------------------------------------------------------------
// Support and resistance
// --------------------------------------------------------------------------

enum class LevelType(val label: String) {
    SUPPORT("Support"),
    RESISTANCE("Resistance")
}

/**
 * A price band that has repeatedly turned price.
 *
 * Classified against the current close rather than against the swing type
 * that formed it, so a broken resistance correctly reports as support.
 *
 * [strength] is 0.0 to 1.0, combining touch count with how recently the level
 * was last respected.
 */
data class Level(
    val type: LevelType,
    val top: Double,
    val bottom: Double,
    val touches: Int,
    val lastTouchIndex: Int,
    val strength: Double
) {
    val mid: Double get() = (top + bottom) / 2.0
    val height: Double get() = top - bottom
    fun contains(price: Double): Boolean = price in bottom..top
}

// --------------------------------------------------------------------------
// Trendlines
// --------------------------------------------------------------------------

enum class TrendlineType(val label: String) {
    ASCENDING_SUPPORT("Ascending support"),
    DESCENDING_RESISTANCE("Descending resistance")
}

/**
 * A straight line anchored on two swings.
 *
 * [slopePerBar] is price change per candle, so the line can be projected
 * forward past its last anchor.
 */
data class Trendline(
    val type: TrendlineType,
    val startIndex: Int,
    val startEpoch: Long,
    val startPrice: Double,
    val endIndex: Int,
    val endEpoch: Long,
    val endPrice: Double,
    val touches: Int,
    val slopePerBar: Double
) {
    /** Projected line price at any candle index, including beyond the end. */
    fun priceAt(index: Int): Double = startPrice + slopePerBar * (index - startIndex)
}

// --------------------------------------------------------------------------
// Imbalance zones
// --------------------------------------------------------------------------

enum class ZoneType(val label: String) {
    FVG_BULLISH("Bullish gap"),
    FVG_BEARISH("Bearish gap")
}

/**
 * A fair value gap — a three-candle imbalance where the middle candle moved
 * so fast that the wicks either side never overlapped.
 *
 * [startIndex] is the middle (impulse) candle. [filledAtIndex] is the first
 * later candle that traded all the way back through the gap, or null.
 */
data class Zone(
    val type: ZoneType,
    val top: Double,
    val bottom: Double,
    val startIndex: Int,
    val startEpoch: Long,
    val endEpoch: Long,
    val filled: Boolean,
    val filledAtIndex: Int?
) {
    val height: Double get() = top - bottom
    val mid: Double get() = (top + bottom) / 2.0
}

// --------------------------------------------------------------------------
// Candlestick patterns
// --------------------------------------------------------------------------

enum class PatternType(val label: String, val direction: Direction?) {
    BULLISH_ENGULFING("Bullish engulfing", Direction.UP),
    BEARISH_ENGULFING("Bearish engulfing", Direction.DOWN),
    BULLISH_PIN_BAR("Bullish pin bar", Direction.UP),
    BEARISH_PIN_BAR("Bearish pin bar", Direction.DOWN),
    INSIDE_BAR("Inside bar", null),
    DOJI("Doji", null)
}

data class Pattern(
    val type: PatternType,
    val index: Int,
    val epoch: Long,
    val price: Double,
    val barsAgo: Int
)

// --------------------------------------------------------------------------
// Top-level result
// --------------------------------------------------------------------------

/**
 * The complete output of one analysis run.
 *
 * This object is the ONLY thing handed to the narrator and the only thing the
 * annotation builder reads. If a fact is not in here, it cannot appear on the
 * chart or in the explanation — which is exactly what stops the AI inventing
 * levels.
 */
data class AnalysisResult(
    val symbol: DerivSymbol,
    val timeframe: Timeframe,
    val generatedAtMillis: Long,
    val candleCount: Int,
    val firstEpoch: Long,
    val lastEpoch: Long,
    val lastClose: Double,
    val atr: Double,
    val swings: List<Swing>,
    val structure: Structure,
    val levels: List<Level>,
    val trendlines: List<Trendline>,
    val zones: List<Zone>,
    val patterns: List<Pattern>
) {
    val nearestSupport: Level?
        get() = levels.filter { it.type == LevelType.SUPPORT }.maxByOrNull { it.top }

    val nearestResistance: Level?
        get() = levels.filter { it.type == LevelType.RESISTANCE }.minByOrNull { it.bottom }

    val unfilledZones: List<Zone> get() = zones.filter { !it.filled }

    /** Patterns on the last three bars — what a trader would call "just now". */
    val recentPatterns: List<Pattern> get() = patterns.filter { it.barsAgo <= 2 }

    /** True when there is genuinely nothing worth drawing. */
    val isEmpty: Boolean
        get() = levels.isEmpty() && trendlines.isEmpty() &&
                zones.isEmpty() && patterns.isEmpty()
}