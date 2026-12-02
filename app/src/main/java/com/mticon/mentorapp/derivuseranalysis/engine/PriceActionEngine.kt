package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe
import com.mticon.mentorapp.derivuseranalysis.data.isUsable

/**
 * Tunable thresholds for one analysis run.
 *
 * Every distance is an ATR multiple rather than a price, so one config works
 * across EUR/USD and Volatility 75 without change. Resist the urge to add
 * absolute pip values here — that is how the engine ends up needing a
 * different config per market.
 */
data class EngineConfig(
    val atrPeriod: Int = 14,
    val swingLookback: Int? = null,
    val swingMinAtrMultiple: Double = 0.5,
    val levelClusterAtrMultiple: Double = 0.75,
    val levelMinimumTouches: Int = 2,
    val maximumLevels: Int = 5,
    val zoneMinAtrMultiple: Double = 0.25,
    val maximumZones: Int = 6,
    val patternScanDepth: Int = 12,
    val trendlineToleranceAtrMultiple: Double = 0.35
)

/** Raised when the candle list cannot support a meaningful analysis. */
class InsufficientDataException(message: String) : Exception(message)

/**
 * The single entry point to the engine.
 *
 * Deterministic and side-effect free: the same candles always produce the same
 * result. No network, no Android, no AI. That is what makes the output safe to
 * hand to a language model for narration — the model is given the conclusions,
 * so it cannot invent one.
 *
 * Detector order matters. Swings are computed once and shared, because
 * structure, levels, and trendlines all consume them and recomputing would
 * risk three slightly different views of the same chart.
 */
object PriceActionEngine {

    /** Below this, swing detection has nothing meaningful to work with. */
    const val MINIMUM_CANDLES = 60

    @Throws(InsufficientDataException::class)
    fun analyze(
        candles: List<Candle>,
        symbol: DerivSymbol,
        timeframe: Timeframe,
        config: EngineConfig = EngineConfig()
    ): AnalysisResult {

        if (candles.size < MINIMUM_CANDLES) {
            throw InsufficientDataException(
                "Need at least $MINIMUM_CANDLES candles to analyse, got ${candles.size}. " +
                        "On Deriv this usually means the symbol's history licence limit was hit."
            )
        }
        if (!candles.isUsable(MINIMUM_CANDLES)) {
            throw InsufficientDataException(
                "Candle data failed validation — out of order or impossible OHLC values."
            )
        }

        val atr = Indicators.safeAtr(candles, config.atrPeriod)

        val lookback = config.swingLookback
            ?: SwingDetector.lookbackFor(timeframe.granularitySeconds)

        val swings = SwingDetector(
            lookback = lookback,
            minAtrMultiple = config.swingMinAtrMultiple
        ).detect(candles, atr)

        val structure = StructureAnalyzer.analyze(candles, swings)

        val levels = LevelDetector(
            clusterAtrMultiple = config.levelClusterAtrMultiple,
            minimumTouches = config.levelMinimumTouches,
            maximumLevels = config.maximumLevels
        ).detect(candles, swings, atr)

        val zones = ZoneDetector(
            minAtrMultiple = config.zoneMinAtrMultiple,
            maximumZones = config.maximumZones
        ).detect(candles, atr)

        val patterns = PatternDetector(
            scanDepth = config.patternScanDepth
        ).detect(candles, atr)

        val trendlines = TrendlineDetector(
            toleranceAtrMultiple = config.trendlineToleranceAtrMultiple
        ).detect(candles, swings, atr)

        return AnalysisResult(
            symbol = symbol,
            timeframe = timeframe,
            generatedAtMillis = System.currentTimeMillis(),
            candleCount = candles.size,
            firstEpoch = candles.first().epoch,
            lastEpoch = candles.last().epoch,
            lastClose = candles.last().close,
            atr = atr,
            swings = swings,
            structure = structure,
            levels = levels,
            trendlines = trendlines,
            zones = zones,
            patterns = patterns
        )
    }

    /**
     * Non-throwing variant for UI callers that would rather show a message
     * than handle an exception.
     */
    fun analyzeOrNull(
        candles: List<Candle>,
        symbol: DerivSymbol,
        timeframe: Timeframe,
        config: EngineConfig = EngineConfig()
    ): Result<AnalysisResult> = try {
        Result.success(analyze(candles, symbol, timeframe, config))
    } catch (e: Exception) {
        Result.failure(e)
    }
}