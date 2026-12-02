package com.mticon.mentorapp.derivuseranalysis.annotation

/**
 * Drawing primitives for chart overlays.
 *
 * FROZEN CONTRACT: every coordinate here is an epoch or a price. There is no
 * pixel value in this file and there must never be one. AnalysisChartView
 * converts to pixels at draw time, which is what makes annotations survive
 * zoom, pan, resize and rotation for free.
 *
 * If you find yourself wanting to store an x or y here, the thing you actually
 * want is a different primitive.
 *
 * MERGE NOTE: this is intended to be the same model the lessons engine uses
 * for its draw-on-command feature. If `com.mticon.mentorapp.lessons` already
 * defines equivalents, migrate both onto one of them rather than maintaining
 * two.
 */

/** Toggleable groups. The UI shows one chip per layer. */
enum class AnnotationLayer(val label: String) {
    /**
     * Take profit and stop loss geometry. Listed first because it is what most
     * users look for, and separated from the rest so it can be switched off by
     * anyone who wants the chart clean.
     */
    TRADE_LEVELS("Trade levels"),
    STRUCTURE("Structure"),
    LEVELS("Support and resistance"),
    TRENDLINES("Trendlines"),
    ZONES("Gaps"),
    PATTERNS("Patterns"),

    /**
     * Mechanical indicator entries, independent of structure. Off by default —
     * they are an alternative way to read the chart, not an addition to the
     * structural one, and showing both at once produces a mess of arrows.
     */
    MACD_SIGNALS("MACD signals"),
    RSI_SIGNALS("RSI signals"),
    SAR_SIGNALS("SAR signals")
}

/** Layers that start switched off. */
val DEFAULT_OFF_LAYERS: Set<AnnotationLayer> = setOf(
    AnnotationLayer.MACD_SIGNALS,
    AnnotationLayer.RSI_SIGNALS,
    AnnotationLayer.SAR_SIGNALS
)

/**
 * Semantic role, not a colour. The view maps these to actual colours so a
 * theme change never touches the builder.
 */
enum class AnnotationStyle {
    SUPPORT,
    RESISTANCE,
    BULLISH,
    BEARISH,
    NEUTRAL,
    HIGHLIGHT
}

sealed class Annotation {

    abstract val layer: AnnotationLayer
    abstract val style: AnnotationStyle
    abstract val label: String?

    /** A horizontal band spanning the full chart width. */
    data class PriceZone(
        val top: Double,
        val bottom: Double,
        override val label: String?,
        override val style: AnnotationStyle,
        override val layer: AnnotationLayer
    ) : Annotation()

    /** A single horizontal line spanning the full chart width. */
    data class PriceLine(
        val price: Double,
        override val label: String?,
        override val style: AnnotationStyle,
        override val layer: AnnotationLayer,
        val dashed: Boolean = true
    ) : Annotation()

    /**
     * A sloped line between two anchor points.
     * [extendRight] projects it past its last anchor to the right edge, which
     * is what makes a trendline useful rather than historical.
     */
    data class TrendLine(
        val startEpoch: Long,
        val startPrice: Double,
        val endEpoch: Long,
        val endPrice: Double,
        override val label: String?,
        override val style: AnnotationStyle,
        override val layer: AnnotationLayer,
        val extendRight: Boolean = true
    ) : Annotation()

    /** A box bounded in both time and price. */
    data class TimeRect(
        val startEpoch: Long,
        val endEpoch: Long,
        val top: Double,
        val bottom: Double,
        override val label: String?,
        override val style: AnnotationStyle,
        override val layer: AnnotationLayer,
        val hatched: Boolean = false
    ) : Annotation()

    /** A point of interest pinned to one candle. */
    data class Marker(
        val epoch: Long,
        val price: Double,
        override val label: String?,
        override val style: AnnotationStyle,
        override val layer: AnnotationLayer,
        val above: Boolean = false
    ) : Annotation()
}

/** Lowest price this annotation occupies, for auto-scaling the price axis. */
fun Annotation.minPrice(): Double = when (this) {
    is Annotation.PriceZone -> bottom
    is Annotation.PriceLine -> price
    is Annotation.TrendLine -> minOf(startPrice, endPrice)
    is Annotation.TimeRect -> bottom
    is Annotation.Marker -> price
}

/** Highest price this annotation occupies, for auto-scaling the price axis. */
fun Annotation.maxPrice(): Double = when (this) {
    is Annotation.PriceZone -> top
    is Annotation.PriceLine -> price
    is Annotation.TrendLine -> maxOf(startPrice, endPrice)
    is Annotation.TimeRect -> top
    is Annotation.Marker -> price
}