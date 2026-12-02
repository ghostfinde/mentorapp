package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Standalone indicator signals, for traders who want mechanical entries rather
 * than a structural read.
 *
 * These are INDEPENDENT of everything else in the package. They do not consult
 * structure, trendlines, or levels, and they carry no stop or target — an
 * indicator crossover says nothing about where the idea is wrong, so inventing
 * a stop for one would be dishonest.
 *
 * Labels are attributed to the indicator, not the app: "MACD BUY", not "BUY".
 * That matters. It reports what a well-known indicator did, which is what
 * every charting platform draws, rather than presenting the app's own verdict.
 * A user can then decide how much they trust MACD, which is the correct
 * question.
 *
 * Each source can be toggled independently so someone who dislikes trendlines
 * can switch structure off entirely and trade the indicator alone.
 */

enum class SignalSource(val label: String) {
    MACD("MACD"),
    RSI("RSI"),
    PARABOLIC_SAR("SAR")
}

data class IndicatorSignal(
    val source: SignalSource,
    val index: Int,
    val epoch: Long,
    /** Anchor price: the bar's low for a buy, its high for a sell. */
    val price: Double,
    val direction: Direction,
    val note: String
) {
    val isBuy: Boolean get() = direction == Direction.UP
    val label: String get() = "${source.label} ${if (isBuy) "BUY" else "SELL"}"
}

object IndicatorSignalDetector {

    /** Only mark signals inside this window — older ones are chart clutter. */
    private const val RECENT_WINDOW_BARS = 160

    /** Hard cap per source, newest kept. */
    private const val MAX_SIGNALS_PER_SOURCE = 8

    private const val RSI_PERIOD = 14
    private const val RSI_OVERSOLD = 30.0
    private const val RSI_OVERBOUGHT = 70.0

    private const val SAR_STEP = 0.02
    private const val SAR_MAX = 0.20

    /**
     * All signals from all three sources. Filter by [IndicatorSignal.source]
     * to render one layer at a time.
     */
    fun detectAll(candles: List<Candle>, macd: MacdResult?): List<IndicatorSignal> =
        macdSignals(candles, macd) + rsiSignals(candles) + sarSignals(candles)

    // ----------------------------------------------------------------------
    // MACD
    // ----------------------------------------------------------------------

    /**
     * Histogram sign changes across the whole series, not just the last bar.
     * MacdCalculator only reports whether TODAY is a crossover; for chart
     * markers we need the history.
     */
    fun macdSignals(candles: List<Candle>, macd: MacdResult?): List<IndicatorSignal> {
        if (macd == null || candles.size < 2) return emptyList()

        val out = mutableListOf<IndicatorSignal>()
        val start = windowStart(candles)

        for (i in max(start, 1)..candles.lastIndex) {
            val previous = macd.histogram.getOrNull(i - 1) ?: continue
            val current = macd.histogram.getOrNull(i) ?: continue
            if (previous.isNaN() || current.isNaN()) continue

            val candle = candles[i]

            if (previous <= 0.0 && current > 0.0) {
                out += IndicatorSignal(
                    source = SignalSource.MACD,
                    index = i,
                    epoch = candle.epoch,
                    price = candle.low,
                    direction = Direction.UP,
                    note = "MACD crossed above its signal line"
                )
            } else if (previous >= 0.0 && current < 0.0) {
                out += IndicatorSignal(
                    source = SignalSource.MACD,
                    index = i,
                    epoch = candle.epoch,
                    price = candle.high,
                    direction = Direction.DOWN,
                    note = "MACD crossed below its signal line"
                )
            }
        }

        return out.takeLast(MAX_SIGNALS_PER_SOURCE)
    }

    // ----------------------------------------------------------------------
    // RSI
    // ----------------------------------------------------------------------

    /**
     * Signals on the EXIT from an extreme, not the entry into one.
     *
     * RSI below 30 is not a buy — in a strong downtrend it can sit there for
     * fifty bars while price halves. The signal is the cross back ABOVE 30,
     * which is the point selling actually eased. Getting this backwards is the
     * single most common way RSI is misused.
     */
    fun rsiSignals(candles: List<Candle>): List<IndicatorSignal> {
        val rsi = rsi(candles, RSI_PERIOD)
        if (rsi.isEmpty()) return emptyList()

        val out = mutableListOf<IndicatorSignal>()
        val start = windowStart(candles)

        for (i in max(start, 1)..candles.lastIndex) {
            val previous = rsi.getOrNull(i - 1) ?: continue
            val current = rsi.getOrNull(i) ?: continue
            if (previous.isNaN() || current.isNaN()) continue

            val candle = candles[i]

            if (previous <= RSI_OVERSOLD && current > RSI_OVERSOLD) {
                out += IndicatorSignal(
                    source = SignalSource.RSI,
                    index = i,
                    epoch = candle.epoch,
                    price = candle.low,
                    direction = Direction.UP,
                    note = "RSI recovered back above ${RSI_OVERSOLD.toInt()}"
                )
            } else if (previous >= RSI_OVERBOUGHT && current < RSI_OVERBOUGHT) {
                out += IndicatorSignal(
                    source = SignalSource.RSI,
                    index = i,
                    epoch = candle.epoch,
                    price = candle.high,
                    direction = Direction.DOWN,
                    note = "RSI dropped back below ${RSI_OVERBOUGHT.toInt()}"
                )
            }
        }

        return out.takeLast(MAX_SIGNALS_PER_SOURCE)
    }

    /** Wilder-smoothed RSI, aligned to the candle list. NaN during warm-up. */
    fun rsi(candles: List<Candle>, period: Int = RSI_PERIOD): DoubleArray {
        if (candles.size <= period) return DoubleArray(0)

        val out = DoubleArray(candles.size) { Double.NaN }

        var gainSum = 0.0
        var lossSum = 0.0
        for (i in 1..period) {
            val change = candles[i].close - candles[i - 1].close
            if (change >= 0) gainSum += change else lossSum -= change
        }

        var averageGain = gainSum / period
        var averageLoss = lossSum / period
        out[period] = rsiValue(averageGain, averageLoss)

        for (i in (period + 1)..candles.lastIndex) {
            val change = candles[i].close - candles[i - 1].close
            val gain = if (change > 0) change else 0.0
            val loss = if (change < 0) -change else 0.0

            averageGain = (averageGain * (period - 1) + gain) / period
            averageLoss = (averageLoss * (period - 1) + loss) / period
            out[i] = rsiValue(averageGain, averageLoss)
        }

        return out
    }

    private fun rsiValue(averageGain: Double, averageLoss: Double): Double {
        // No losses at all means RSI is pinned at 100 by definition, and the
        // division would otherwise produce infinity.
        if (averageLoss <= 0.0) return 100.0
        val rs = averageGain / averageLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }

    // ----------------------------------------------------------------------
    // Parabolic SAR
    // ----------------------------------------------------------------------

    /**
     * Signals on the flip, which is the only thing SAR actually says.
     *
     * SAR is a trailing stop dressed up as an indicator. It is excellent in a
     * trend and produces constant whipsaw in a range — worth knowing before
     * anyone leans on it alone on a quiet 15m chart.
     */
    fun sarSignals(candles: List<Candle>): List<IndicatorSignal> {
        val sar = parabolicSar(candles)
        if (sar.isEmpty()) return emptyList()

        val out = mutableListOf<IndicatorSignal>()
        val start = windowStart(candles)

        for (i in max(start, 1)..candles.lastIndex) {
            val previousBelow = sar[i - 1] < candles[i - 1].close
            val currentBelow = sar[i] < candles[i].close
            if (previousBelow == currentBelow) continue

            val candle = candles[i]

            if (currentBelow) {
                out += IndicatorSignal(
                    source = SignalSource.PARABOLIC_SAR,
                    index = i,
                    epoch = candle.epoch,
                    price = candle.low,
                    direction = Direction.UP,
                    note = "SAR flipped below price"
                )
            } else {
                out += IndicatorSignal(
                    source = SignalSource.PARABOLIC_SAR,
                    index = i,
                    epoch = candle.epoch,
                    price = candle.high,
                    direction = Direction.DOWN,
                    note = "SAR flipped above price"
                )
            }
        }

        return out.takeLast(MAX_SIGNALS_PER_SOURCE)
    }

    /**
     * Standard Wilder Parabolic SAR.
     *
     * The acceleration factor resets on every flip — carrying it across is a
     * classic implementation bug that makes SAR tighten indefinitely and flip
     * on noise.
     */
    fun parabolicSar(
        candles: List<Candle>,
        step: Double = SAR_STEP,
        maximum: Double = SAR_MAX
    ): DoubleArray {
        if (candles.size < 3) return DoubleArray(0)

        val sar = DoubleArray(candles.size)

        var rising = candles[1].close >= candles[0].close
        var acceleration = step
        var extreme = if (rising) candles[1].high else candles[1].low
        sar[0] = if (rising) candles[0].low else candles[0].high
        sar[1] = sar[0]

        for (i in 2 until candles.size) {
            val previous = candles[i - 1]
            val beforePrevious = candles[i - 2]
            var next = sar[i - 1] + acceleration * (extreme - sar[i - 1])

            if (rising) {
                // SAR may never move above the last two lows.
                next = min(next, min(previous.low, beforePrevious.low))

                if (candles[i].low < next) {
                    rising = false
                    next = extreme
                    extreme = candles[i].low
                    acceleration = step
                } else if (candles[i].high > extreme) {
                    extreme = candles[i].high
                    acceleration = min(acceleration + step, maximum)
                }
            } else {
                next = max(next, max(previous.high, beforePrevious.high))

                if (candles[i].high > next) {
                    rising = true
                    next = extreme
                    extreme = candles[i].high
                    acceleration = step
                } else if (candles[i].low < extreme) {
                    extreme = candles[i].low
                    acceleration = min(acceleration + step, maximum)
                }
            }

            sar[i] = next
        }

        return sar
    }

    // ----------------------------------------------------------------------

    private fun windowStart(candles: List<Candle>): Int =
        (candles.size - RECENT_WINDOW_BARS).coerceAtLeast(0)
}