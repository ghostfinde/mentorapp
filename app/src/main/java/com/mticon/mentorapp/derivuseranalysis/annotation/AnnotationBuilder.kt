package com.mticon.mentorapp.derivuseranalysis.annotation

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.engine.AnalysisResult
import com.mticon.mentorapp.derivuseranalysis.engine.BreakKind
import com.mticon.mentorapp.derivuseranalysis.engine.Direction
import com.mticon.mentorapp.derivuseranalysis.engine.IndicatorSignal
import com.mticon.mentorapp.derivuseranalysis.engine.LevelType
import com.mticon.mentorapp.derivuseranalysis.engine.SignalSource
import com.mticon.mentorapp.derivuseranalysis.engine.PatternType
import com.mticon.mentorapp.derivuseranalysis.engine.StructureLabel
import com.mticon.mentorapp.derivuseranalysis.engine.TradeSetup
import com.mticon.mentorapp.derivuseranalysis.engine.TrendlineType
import com.mticon.mentorapp.derivuseranalysis.engine.ZoneType

/**
 * The only bridge between the engine and the screen.
 *
 * Nothing is invented here. Every annotation traces back to a field on the
 * AnalysisResult or the TradeSetup, which is what guarantees the picture, the
 * panel and the written explanation can never disagree with each other.
 *
 * The restraint knobs matter more than they look. An engine that finds
 * fourteen things and a view that draws all fourteen produces a chart nobody
 * can read, and users read a cluttered chart as a wrong one.
 */
class AnnotationBuilder(
    private val maximumLevels: Int = 4,
    private val maximumZones: Int = 3,
    private val patternMaximumBarsAgo: Int = 5,
    private val structurePointsShown: Int = 4
) {

    fun build(
        result: AnalysisResult,
        setup: TradeSetup? = null,
        signals: List<IndicatorSignal> = emptyList(),
        enabledLayers: Set<AnnotationLayer> = AnnotationLayer.entries.toSet()
    ): List<Annotation> {
        val out = mutableListOf<Annotation>()

        if (AnnotationLayer.LEVELS in enabledLayers) out += levels(result)
        if (AnnotationLayer.ZONES in enabledLayers) out += zones(result)
        if (AnnotationLayer.TRENDLINES in enabledLayers) out += trendlines(result)
        if (AnnotationLayer.STRUCTURE in enabledLayers) out += structure(result)
        if (AnnotationLayer.PATTERNS in enabledLayers) out += patterns(result)
        // Last so the bands and their labels sit above everything else.
        if (AnnotationLayer.TRADE_LEVELS in enabledLayers) out += tradeLevels(result, setup)

        if (AnnotationLayer.MACD_SIGNALS in enabledLayers) {
            out += indicatorSignals(signals, SignalSource.MACD)
        }
        if (AnnotationLayer.RSI_SIGNALS in enabledLayers) {
            out += indicatorSignals(signals, SignalSource.RSI)
        }
        if (AnnotationLayer.SAR_SIGNALS in enabledLayers) {
            out += indicatorSignals(signals, SignalSource.PARABOLIC_SAR)
        }

        return out
    }

    /**
     * Mechanical BUY / SELL markers from one indicator.
     *
     * Labels carry the indicator name — "MACD BUY", not "BUY" — so the chart
     * reports what a named indicator did rather than issuing the app's own
     * verdict. That is also what lets a user weigh it: someone who does not
     * rate RSI on a 15m chart can see at a glance which arrows to ignore.
     *
     * No stop or target accompanies these. An indicator crossover says nothing
     * about where the idea is wrong, so attaching a level would be invention.
     *
     * Buys anchor under the bar's low and sells over its high, so an arrow
     * never sits on top of the candle it refers to.
     */
    private fun indicatorSignals(
        signals: List<IndicatorSignal>,
        source: SignalSource
    ): List<Annotation> =
        signals
            .filter { it.source == source }
            .map { signal ->
                Annotation.Marker(
                    epoch = signal.epoch,
                    price = signal.price,
                    label = signal.label,
                    style = if (signal.isBuy) AnnotationStyle.BULLISH
                    else AnnotationStyle.BEARISH,
                    layer = when (source) {
                        SignalSource.MACD -> AnnotationLayer.MACD_SIGNALS
                        SignalSource.RSI -> AnnotationLayer.RSI_SIGNALS
                        SignalSource.PARABOLIC_SAR -> AnnotationLayer.SAR_SIGNALS
                    },
                    above = !signal.isBuy
                )
            }

    // ----------------------------------------------------------------------

    /**
     * Take profit and stop loss, drawn as two bands plus lines.
     *
     * Labels name the anchor — "SL 1.3702 · trendline" — so the user can see
     * WHY the level is where it is. That is the difference between a tool
     * showing its working and a black box emitting numbers, and it is what
     * lets someone disagree with a level intelligently rather than just
     * trusting or ignoring it.
     *
     * TP2 is dashed and unbanded: it is the next structure along, not part of
     * the primary risk/reward geometry, and filling a second band would make
     * the ratio unreadable.
     *
     * No entry line: entry equals the last close, so it would land exactly on
     * the last-price line the chart already draws.
     *
     * Profit is green and risk is red regardless of direction. On a short the
     * target sits below price, but it is still the profit side, and colouring
     * by direction instead of by outcome gets misread in a hurry.
     */
    private fun tradeLevels(result: AnalysisResult, setup: TradeSetup?): List<Annotation> {
        if (setup == null) return emptyList()

        val out = mutableListOf<Annotation>()

        out += Annotation.PriceZone(
            top = maxOf(setup.entry, setup.target.price),
            bottom = minOf(setup.entry, setup.target.price),
            // Label goes on the line, not the band — a band label would sit
            // mid-chart and collide with the level zones underneath.
            label = null,
            style = AnnotationStyle.BULLISH,
            layer = AnnotationLayer.TRADE_LEVELS
        )

        out += Annotation.PriceZone(
            top = maxOf(setup.entry, setup.stop.price),
            bottom = minOf(setup.entry, setup.stop.price),
            label = null,
            style = AnnotationStyle.BEARISH,
            layer = AnnotationLayer.TRADE_LEVELS
        )

        out += Annotation.PriceLine(
            price = setup.target.price,
            label = "TP ${format(result, setup.target.price)} \u00b7 " +
                    "+${setup.rewardPips}p \u00b7 ${setup.target.anchor.label.lowercase()}",
            style = AnnotationStyle.BULLISH,
            layer = AnnotationLayer.TRADE_LEVELS,
            dashed = false
        )

        setup.secondTarget?.let { second ->
            out += Annotation.PriceLine(
                price = second.price,
                label = "TP2 ${format(result, second.price)} \u00b7 " +
                        "+${setup.secondRewardPips}p \u00b7 ${second.anchor.label.lowercase()}",
                style = AnnotationStyle.BULLISH,
                layer = AnnotationLayer.TRADE_LEVELS,
                dashed = true
            )
        }

        out += Annotation.PriceLine(
            price = setup.stop.price,
            label = "SL ${format(result, setup.stop.price)} \u00b7 " +
                    "-${setup.riskPips}p \u00b7 ${setup.stop.anchor.label.lowercase()}",
            style = AnnotationStyle.BEARISH,
            layer = AnnotationLayer.TRADE_LEVELS,
            dashed = false
        )

        return out
    }

    // ----------------------------------------------------------------------

    private fun levels(result: AnalysisResult): List<Annotation> =
        result.levels
            .sortedByDescending { it.strength }
            .take(maximumLevels)
            .map { level ->
                val name = if (level.type == LevelType.SUPPORT) "Support" else "Resistance"
                Annotation.PriceZone(
                    top = level.top,
                    bottom = level.bottom,
                    label = buildString {
                        append(name)
                        append(' ')
                        append(format(result, level.bottom))
                        append('\u2013')
                        append(format(result, level.top))
                        append(" \u00b7 ")
                        append(level.touches)
                        append(if (level.touches == 1) " touch" else " touches")
                    },
                    style = if (level.type == LevelType.SUPPORT) AnnotationStyle.SUPPORT
                    else AnnotationStyle.RESISTANCE,
                    layer = AnnotationLayer.LEVELS
                )
            }

    /**
     * Unfilled gaps run to the right edge because they are still live. A
     * filled gap stops at the candle that closed it — drawing it onward would
     * imply it still matters.
     */
    private fun zones(result: AnalysisResult): List<Annotation> =
        result.zones
            .sortedWith(
                compareBy<com.mticon.mentorapp.derivuseranalysis.engine.Zone> { it.filled }
                    .thenByDescending { it.startIndex }
            )
            .take(maximumZones)
            .map { zone ->
                Annotation.TimeRect(
                    startEpoch = zone.startEpoch,
                    endEpoch = if (zone.filled) zone.endEpoch else result.lastEpoch,
                    top = zone.top,
                    bottom = zone.bottom,
                    label = buildString {
                        append("Gap ")
                        append(format(result, zone.bottom))
                        append('\u2013')
                        append(format(result, zone.top))
                        if (zone.filled) append(" \u00b7 filled")
                    },
                    style = if (zone.type == ZoneType.FVG_BULLISH) AnnotationStyle.BULLISH
                    else AnnotationStyle.BEARISH,
                    layer = AnnotationLayer.ZONES,
                    hatched = zone.filled
                )
            }

    private fun trendlines(result: AnalysisResult): List<Annotation> =
        result.trendlines.map { line ->
            Annotation.TrendLine(
                startEpoch = line.startEpoch,
                startPrice = line.startPrice,
                endEpoch = line.endEpoch,
                endPrice = line.endPrice,
                label = "${line.type.label} \u00b7 ${line.touches} touches",
                style = if (line.type == TrendlineType.ASCENDING_SUPPORT)
                    AnnotationStyle.SUPPORT else AnnotationStyle.RESISTANCE,
                layer = AnnotationLayer.TRENDLINES,
                extendRight = true
            )
        }

    /**
     * Only the last break of each kind is drawn, plus a handful of HH/HL
     * labels. The full swing sequence on a 500-bar chart is unreadable.
     *
     * A change of character is HIGHLIGHT rather than a direction colour — it
     * is the one annotation worth making the user look at twice.
     */
    private fun structure(result: AnalysisResult): List<Annotation> {
        val out = mutableListOf<Annotation>()

        result.structure.lastBos?.let { bos ->
            out += Annotation.PriceLine(
                price = bos.price,
                label = "BOS ${format(result, bos.price)}",
                style = if (bos.direction == Direction.UP) AnnotationStyle.BULLISH
                else AnnotationStyle.BEARISH,
                layer = AnnotationLayer.STRUCTURE
            )
        }

        result.structure.lastChoch?.let { choch ->
            out += Annotation.PriceLine(
                price = choch.price,
                label = "${BreakKind.CHOCH.label} ${format(result, choch.price)}",
                style = AnnotationStyle.HIGHLIGHT,
                layer = AnnotationLayer.STRUCTURE
            )
        }

        result.structure.points.takeLast(structurePointsShown).forEach { point ->
            out += Annotation.Marker(
                epoch = point.swing.epoch,
                price = point.swing.price,
                label = point.label.short,
                style = when (point.label) {
                    StructureLabel.HH, StructureLabel.HL -> AnnotationStyle.BULLISH
                    StructureLabel.LH, StructureLabel.LL -> AnnotationStyle.BEARISH
                },
                layer = AnnotationLayer.STRUCTURE,
                above = point.label == StructureLabel.HH || point.label == StructureLabel.LH
            )
        }

        return out
    }

    /**
     * Recent bars only. A pin bar thirty candles back is history, not a
     * signal, and marking it competes for attention with the one that is live.
     */
    private fun patterns(result: AnalysisResult): List<Annotation> =
        result.patterns
            .filter { it.barsAgo <= patternMaximumBarsAgo }
            .map { pattern ->
                Annotation.Marker(
                    epoch = pattern.epoch,
                    price = pattern.price,
                    label = pattern.type.label,
                    style = when (pattern.type.direction) {
                        Direction.UP -> AnnotationStyle.BULLISH
                        Direction.DOWN -> AnnotationStyle.BEARISH
                        null -> AnnotationStyle.NEUTRAL
                    },
                    layer = AnnotationLayer.PATTERNS,
                    above = pattern.type == PatternType.BEARISH_ENGULFING ||
                            pattern.type == PatternType.BEARISH_PIN_BAR
                )
            }

    private fun format(result: AnalysisResult, price: Double): String =
        DerivSymbols.format(result.symbol, price)
}

/**
 * Convenience for callers that hold candles alongside a result — the view
 * needs both, and this keeps them travelling together.
 */
data class AnnotatedChart(
    val candles: List<Candle>,
    val result: AnalysisResult,
    val annotations: List<Annotation>
)