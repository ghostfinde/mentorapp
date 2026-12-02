package com.mticon.mentorapp.derivuseranalysis.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.mticon.mentorapp.R
import com.mticon.mentorapp.derivuseranalysis.data.Candle
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.engine.AnalysisResult
import com.mticon.mentorapp.derivuseranalysis.engine.Bias
import com.mticon.mentorapp.derivuseranalysis.engine.ConfluenceResult
import com.mticon.mentorapp.derivuseranalysis.engine.SignalDirection
import com.mticon.mentorapp.derivuseranalysis.engine.Direction
import com.mticon.mentorapp.derivuseranalysis.engine.LevelType
import com.mticon.mentorapp.derivuseranalysis.engine.SetupQuality
import com.mticon.mentorapp.derivuseranalysis.engine.StructureLabel
import com.mticon.mentorapp.derivuseranalysis.engine.TradeSetup
import com.mticon.mentorapp.derivuseranalysis.narrate.Narration
import com.mticon.mentorapp.derivuseranalysis.render.RiskRewardView
import kotlin.math.abs

/**
 * A partner broker card.
 *
 * [logoDrawableName] is resolved at runtime rather than referenced as
 * R.drawable.x so the code compiles before the artwork exists. Drop a PNG or
 * vector with the matching name into res/drawable and it appears; until then
 * the brand-coloured initial stands in. Grab the assets from each broker's
 * partner or press kit — do not redraw their marks.
 */
data class BrokerOffer(
    val rank: Int,
    val name: String,
    val offer: String,
    val url: String,
    val brandColor: String,
    val logoDrawableName: String
)

object Brokers {
    val ALL = listOf(
        BrokerOffer(
            rank = 1,
            name = "Deriv",
            offer = "Forex and synthetic indices",
            url = "https://track.deriv.com/_fG7P2T8cE6LUC5-fI8wshmNd7ZgqdRLk/1/",
            brandColor = "#FF444F",
            logoDrawableName = "ic_broker_deriv"
        ),
        BrokerOffer(
            rank = 2,
            name = "Headway",
            offer = "R19 minimum deposit · 150% bonus",
            url = "https://headway.partners/user/signup?hwp=e94bbe",
            brandColor = "#1B2A6B",
            logoDrawableName = "ic_broker_headway"
        ),
        BrokerOffer(
            rank = 3,
            name = "JustMarkets",
            offer = "Forex, metals and indices",
            url = "https://one.justmarkets.link/a/bs2iz0egty",
            brandColor = "#FF6B00",
            logoDrawableName = "ic_broker_justmarkets"
        )
    )
}

/**
 * Turns an AnalysisResult into the result panel.
 *
 * Principle: do NOT flatten structured data into prose. Traders hunt for
 * numbers, so levels become scannable rows with pip distance on the right.
 * Prose explains; it does not carry.
 *
 * Everything reads from AnalysisResult and TradeSetup only, so the panel can
 * never disagree with the drawn chart.
 */
class ResultPanelBinder(private val context: Context) {

    companion object {
        private const val COLOR_BULL = "#639922"
        private const val COLOR_BULL_BG = "#EAF3DE"
        private const val COLOR_BULL_TEXT = "#27500A"

        private const val COLOR_BEAR = "#E24B4A"
        private const val COLOR_BEAR_BG = "#FCEBEB"
        private const val COLOR_BEAR_TEXT = "#791F1F"

        private const val COLOR_NEUTRAL = "#8A93A6"
        private const val COLOR_NEUTRAL_BG = "#F1EFE8"
        private const val COLOR_NEUTRAL_TEXT = "#444441"

        private const val COLOR_GAP = "#378ADD"
        private const val COLOR_GAP_BG = "#E6F1FB"

        private const val COLOR_ACCENT = "#3D5AFE"
        private const val COLOR_ACCENT_BG = "#E8EBFF"

        private const val MOVE_WINDOW_BARS = 20
        private const val MAX_STRENGTH_DOTS = 5
    }

    class Views(root: View) {
        // Confluence signal
        val signalCard: View = root.findViewById(R.id.analysis_signal_card)
        val signalBadge: TextView = root.findViewById(R.id.analysis_signal_badge)
        val signalStrength: TextView = root.findViewById(R.id.analysis_signal_strength)
        val signalBarFill: View = root.findViewById(R.id.analysis_signal_bar_fill)
        val signalBarRest: View = root.findViewById(R.id.analysis_signal_bar_rest)
        val signalChecks: LinearLayout = root.findViewById(R.id.analysis_signal_checks)

        // Trade levels
        val tradeCard: View = root.findViewById(R.id.analysis_trade_card)
        val tradeEmpty: TextView = root.findViewById(R.id.analysis_trade_empty)
        val tradeDirection: TextView = root.findViewById(R.id.analysis_trade_direction)
        val tradeQuality: TextView = root.findViewById(R.id.analysis_trade_quality)
        val tradeTp: TextView = root.findViewById(R.id.analysis_trade_tp)
        val tradeTpPips: TextView = root.findViewById(R.id.analysis_trade_tp_pips)
        val tradeSl: TextView = root.findViewById(R.id.analysis_trade_sl)
        val tradeSlPips: TextView = root.findViewById(R.id.analysis_trade_sl_pips)
        val tradeRatio: TextView = root.findViewById(R.id.analysis_trade_ratio)
        val tradeEntry: TextView = root.findViewById(R.id.analysis_trade_entry)
        val tradeBasis: TextView = root.findViewById(R.id.analysis_trade_basis)
        val tradeSecondTarget: TextView =
            root.findViewById(R.id.analysis_trade_second_target)
        val riskReward: RiskRewardView = root.findViewById(R.id.analysis_risk_reward_view)

        // Verdict
        val biasBadge: TextView = root.findViewById(R.id.analysis_bias_badge)
        val context: TextView = root.findViewById(R.id.analysis_context)
        val price: TextView = root.findViewById(R.id.analysis_price)
        val metricVolatility: TextView = root.findViewById(R.id.analysis_metric_volatility)
        val metricMove: TextView = root.findViewById(R.id.analysis_metric_move)
        val metricBos: TextView = root.findViewById(R.id.analysis_metric_bos)
        val structureSection: LinearLayout = root.findViewById(R.id.analysis_structure_section)
        val structurePills: LinearLayout = root.findViewById(R.id.analysis_structure_pills)

        // Levels and pattern
        val levelsContainer: LinearLayout = root.findViewById(R.id.analysis_levels_container)
        val levelsEmpty: TextView = root.findViewById(R.id.analysis_levels_empty)
        val patternBanner: LinearLayout = root.findViewById(R.id.analysis_pattern_banner)
        val patternIcon: TextView = root.findViewById(R.id.analysis_pattern_icon)
        val patternText: TextView = root.findViewById(R.id.analysis_pattern_text)

        // Prose and partners
        val lead: TextView = root.findViewById(R.id.analysis_lead)
        val narration: TextView = root.findViewById(R.id.analysis_narration)
        val source: TextView = root.findViewById(R.id.analysis_source)
        val brokersContainer: LinearLayout = root.findViewById(R.id.analysis_brokers_container)
    }

    fun bind(
        views: Views,
        result: AnalysisResult,
        candles: List<Candle>,
        narration: Narration,
        setup: TradeSetup?,
        confluence: ConfluenceResult?
    ) {
        bindSignal(views, confluence)
        bindTrade(views, result, candles, setup)
        bindVerdict(views, result, candles)
        bindStructure(views, result)
        bindLevels(views, result)
        bindPattern(views, result)
        bindProse(views, narration)
    }

    /** Built once — the list is static, so rebinding on every analysis is waste. */
    fun bindBrokers(views: Views, onClick: (BrokerOffer) -> Unit) {
        if (views.brokersContainer.childCount > 0) return

        Brokers.ALL.mapNotNull { b ->
            com.mticon.mentorapp.tenant.TenantBrokers.url(this@ResultPanelBinder.context, b.name, b.url)?.let { b.copy(url = it) }
        }.forEach { broker ->
            val view = LayoutInflater.from(context)
                .inflate(R.layout.item_analysis_broker, views.brokersContainer, false)

            val brand = Color.parseColor(broker.brandColor)

            view.findViewById<View>(R.id.broker_stripe).setBackgroundColor(brand)

            view.findViewById<TextView>(R.id.broker_rank).apply {
                text = "#${broker.rank}"
                setTextColor(brand)
                tintPill(this, softTint(broker.brandColor))
            }

            view.findViewById<TextView>(R.id.broker_name).text = broker.name
            view.findViewById<TextView>(R.id.broker_offer).text = broker.offer
            view.findViewById<TextView>(R.id.broker_arrow).setTextColor(brand)

            // Logo if the drawable has been added, brand-coloured initial if
            // not. Resolving by name means a missing asset degrades instead of
            // failing to compile.
            val initial = view.findViewById<TextView>(R.id.broker_initial)
            val logo = view.findViewById<ImageView>(R.id.broker_logo)
            val logoRes = resolveDrawable(broker.logoDrawableName)

            if (logoRes != 0) {
                logo.setImageResource(logoRes)
                logo.visibility = View.VISIBLE
                initial.visibility = View.GONE
            } else {
                logo.visibility = View.GONE
                initial.visibility = View.VISIBLE
                initial.text = broker.name.take(1)
                tintPill(initial, broker.brandColor)
            }

            view.setOnClickListener { onClick(broker) }

            views.brokersContainer.addView(view)
        }
    }

    // ----------------------------------------------------------------------

    /**
     * The checklist is the product, not the badge.
     *
     * Showing which conditions agreed lets a trader see that three of the four
     * are momentum-derived and discount accordingly. A bare verdict hides
     * exactly the information needed to disagree with it, which is why every
     * check is rendered including the ones that pointed the other way.
     */
    private fun bindSignal(views: Views, confluence: ConfluenceResult?) {
        if (confluence == null) {
            views.signalCard.visibility = View.GONE
            return
        }

        views.signalCard.visibility = View.VISIBLE

        val (badgeBg, badgeText, accent) = when (confluence.direction) {
            SignalDirection.BULLISH -> Triple(COLOR_BULL_BG, COLOR_BULL_TEXT, COLOR_BULL)
            SignalDirection.BEARISH -> Triple(COLOR_BEAR_BG, COLOR_BEAR_TEXT, COLOR_BEAR)
            SignalDirection.NEUTRAL -> Triple(COLOR_NEUTRAL_BG, COLOR_NEUTRAL_TEXT, COLOR_NEUTRAL)
        }

        views.signalBadge.text = confluence.headline
        views.signalBadge.setTextColor(Color.parseColor(badgeText))
        tintPill(views.signalBadge, badgeBg)

        views.signalStrength.text = confluence.strength.label

        // Weights, not counts — structure carries double, so a bar driven by
        // raw check count would overstate a momentum-only agreement.
        val ratio = if (confluence.maxScore == 0) 0f
        else (confluence.score.toFloat() / confluence.maxScore).coerceIn(0f, 1f)
        (views.signalBarFill.layoutParams as? LinearLayout.LayoutParams)?.weight = ratio
        (views.signalBarRest.layoutParams as? LinearLayout.LayoutParams)?.weight = 1f - ratio
        views.signalBarFill.requestLayout()
        tintPill(views.signalBarFill, accent)

        views.signalChecks.removeAllViews()
        confluence.checks.forEach { check ->
            val row = LayoutInflater.from(context)
                .inflate(R.layout.item_analysis_check, views.signalChecks, false)

            val agrees = check.direction == confluence.direction && check.passed
            val opposes = check.passed && !agrees

            val (icon, iconColor) = when {
                agrees -> "\u2713" to accent
                opposes -> "\u2715" to COLOR_BEAR
                else -> "\u2013" to COLOR_NEUTRAL
            }

            row.findViewById<TextView>(R.id.check_icon).apply {
                text = icon
                setTextColor(Color.parseColor(iconColor))
            }
            row.findViewById<TextView>(R.id.check_label).text = check.label
            row.findViewById<TextView>(R.id.check_detail).text = check.detail

            views.signalChecks.addView(row)
        }
    }

    /**
     * The trade card is the most sensitive thing on the screen, so the empty
     * state matters as much as the populated one. When structure gives no
     * clean scenario, saying so plainly is better than showing a weak setup
     * that someone might act on.
     */
    private fun bindTrade(
        views: Views,
        result: AnalysisResult,
        candles: List<Candle>,
        setup: TradeSetup?
    ) {
        if (setup == null) {
            views.tradeCard.visibility = View.GONE
            views.tradeEmpty.visibility = View.VISIBLE
            views.tradeEmpty.text = when (result.structure.bias) {
                Bias.RANGING ->
                    "Structure is unresolved — highs and lows are not agreeing on a " +
                            "direction, so there is no clean scenario to measure. Levels " +
                            "below still apply."

                else ->
                    "No level to measure against on this timeframe. Price has moved " +
                            "clear of the detected structure, so any target would be a " +
                            "guess. Try a higher timeframe."
            }
            return
        }

        views.tradeCard.visibility = View.VISIBLE
        views.tradeEmpty.visibility = View.GONE

        val symbol = result.symbol
        val bullish = setup.isLong

        views.tradeDirection.text =
            "${setup.direction.label} · if this continuation holds"

        val (qualityBg, qualityText) = when (setup.quality) {
            SetupQuality.STRONG -> COLOR_BULL_BG to COLOR_BULL_TEXT
            SetupQuality.FAIR -> COLOR_ACCENT_BG to COLOR_ACCENT
            SetupQuality.POOR -> COLOR_NEUTRAL_BG to COLOR_NEUTRAL_TEXT
        }
        views.tradeQuality.text = setup.quality.label
        views.tradeQuality.setTextColor(Color.parseColor(qualityText))
        tintPill(views.tradeQuality, qualityBg)

        views.tradeTp.text = DerivSymbols.format(symbol, setup.takeProfit)
        views.tradeTpPips.text =
            "+${setup.rewardPips}p · ${setup.target.anchor.label.lowercase()}"

        views.tradeSl.text = DerivSymbols.format(symbol, setup.stopLoss)
        views.tradeSlPips.text =
            "-${setup.riskPips}p · ${setup.stop.anchor.label.lowercase()}"

        views.tradeRatio.text = setup.ratioLabel
        views.tradeEntry.text = "from ${DerivSymbols.format(symbol, setup.entry)}"

        // Naming the anchor is the point. "Stop behind the ascending support
        // trendline" lets a trader disagree with the level intelligently
        // instead of just trusting or ignoring a bare number.
        views.tradeBasis.text = "${setup.stopBasis}. ${setup.targetBasis}."

        val second = setup.secondTarget
        if (second == null) {
            views.tradeSecondTarget.visibility = View.GONE
        } else {
            views.tradeSecondTarget.visibility = View.VISIBLE
            views.tradeSecondTarget.text = buildString {
                append("Second target ")
                append(DerivSymbols.format(symbol, second.price))
                append("  ·  +")
                append(setup.secondRewardPips)
                append("p  ·  ")
                append(setup.secondRatioLabel)
                append("\n")
                append("Next structure along: ")
                append(second.description)
            }
        }

        views.riskReward.setData(setup, candles, symbol)

        // Direction tint on the heading only — the tiles already carry colour
        // on TP and SL, and tinting everything makes the card shout.
        views.tradeDirection.setTextColor(
            Color.parseColor(if (bullish) COLOR_BULL_TEXT else COLOR_BEAR_TEXT)
        )
    }

    // ----------------------------------------------------------------------

    private fun bindVerdict(views: Views, result: AnalysisResult, candles: List<Candle>) {
        val symbol = result.symbol

        val (badgeBg, badgeText, label) = when (result.structure.bias) {
            Bias.BULLISH -> Triple(COLOR_BULL_BG, COLOR_BULL_TEXT, "BULLISH")
            Bias.BEARISH -> Triple(COLOR_BEAR_BG, COLOR_BEAR_TEXT, "BEARISH")
            Bias.RANGING -> Triple(COLOR_NEUTRAL_BG, COLOR_NEUTRAL_TEXT, "RANGING")
        }

        views.biasBadge.text = label
        views.biasBadge.setTextColor(Color.parseColor(badgeText))
        tintPill(views.biasBadge, badgeBg)

        views.context.text = "${symbol.display} · ${result.timeframe.label}"
        views.price.text = DerivSymbols.format(symbol, result.lastClose)

        val atrPips = DerivSymbols.toPips(symbol, result.atr)
        views.metricVolatility.text = "$atrPips ${pipWord(atrPips)}"

        val movePips = movePips(result, candles)
        if (movePips == null) {
            views.metricMove.text = "—"
            views.metricMove.setTextColor(Color.parseColor("#10193D"))
        } else {
            views.metricMove.text = if (movePips > 0) "+$movePips" else "$movePips"
            views.metricMove.setTextColor(
                Color.parseColor(if (movePips >= 0) COLOR_BULL else COLOR_BEAR)
            )
        }

        val bos = result.structure.lastBos
        views.metricBos.text = if (bos == null) "—" else DerivSymbols.format(symbol, bos.price)
    }

    /**
     * Move over a fixed window rather than since the first analysed bar —
     * 500 bars back is not a number anyone relates to on a 15m chart.
     */
    private fun movePips(result: AnalysisResult, candles: List<Candle>): Int? {
        if (candles.size <= MOVE_WINDOW_BARS) return null
        val reference = candles[candles.lastIndex - MOVE_WINDOW_BARS].close
        return DerivSymbols.toPips(result.symbol, result.lastClose - reference)
    }

    // ----------------------------------------------------------------------

    private fun bindStructure(views: Views, result: AnalysisResult) {
        views.structurePills.removeAllViews()

        val points = result.structure.points.takeLast(4)
        if (points.isEmpty()) {
            views.structureSection.visibility = View.GONE
            return
        }
        views.structureSection.visibility = View.VISIBLE

        points.forEachIndexed { index, point ->
            if (index > 0) views.structurePills.addView(arrowView())
            views.structurePills.addView(structurePill(point.label))
        }
    }

    private fun structurePill(label: StructureLabel): TextView {
        val bullish = label == StructureLabel.HH || label == StructureLabel.HL
        return TextView(context).apply {
            text = label.short
            textSize = 12f
            setTextColor(Color.parseColor(if (bullish) COLOR_BULL_TEXT else COLOR_BEAR_TEXT))
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = ContextCompat.getDrawable(context, R.drawable.bg_analysis_pill)
            tintPill(this, if (bullish) COLOR_BULL_BG else COLOR_BEAR_BG)
        }
    }

    private fun arrowView(): TextView = TextView(context).apply {
        text = "→"
        textSize = 12f
        setTextColor(Color.parseColor(COLOR_NEUTRAL))
        setPadding(dp(5), 0, dp(5), 0)
    }

    // ----------------------------------------------------------------------

    /**
     * Levels and unfilled gaps share one sorted list so the panel reads
     * top-to-bottom like the chart does. "What is just above me" should not
     * require checking two sections.
     */
    private fun bindLevels(views: Views, result: AnalysisResult) {
        views.levelsContainer.removeAllViews()

        data class Row(
            val price: Double,
            val top: Double,
            val bottom: Double,
            val typeLabel: String,
            val edgeColor: String,
            val strengthText: String,
            val strengthColor: String
        )

        val rows = mutableListOf<Row>()

        result.levels.forEach { level ->
            rows.add(
                Row(
                    price = level.mid,
                    top = level.top,
                    bottom = level.bottom,
                    typeLabel = if (level.type == LevelType.SUPPORT) "Support" else "Resistance",
                    edgeColor = if (level.type == LevelType.SUPPORT) COLOR_BULL else COLOR_BEAR,
                    strengthText = strengthDots(level.touches),
                    strengthColor = if (level.type == LevelType.SUPPORT) COLOR_BULL else COLOR_BEAR
                )
            )
        }

        result.unfilledZones.take(2).forEach { zone ->
            rows.add(
                Row(
                    price = zone.mid,
                    top = zone.top,
                    bottom = zone.bottom,
                    typeLabel = "Unfilled gap",
                    edgeColor = COLOR_GAP,
                    strengthText = "live",
                    strengthColor = COLOR_GAP
                )
            )
        }

        if (rows.isEmpty()) {
            views.levelsEmpty.visibility = View.VISIBLE
            views.levelsEmpty.text =
                "No repeated levels stood out on this timeframe. That usually means " +
                        "price has been trending without retesting, or the window is too " +
                        "quiet. Try a higher timeframe."
            return
        }

        views.levelsEmpty.visibility = View.GONE

        rows.sortedByDescending { it.price }.forEach { row ->
            val view = LayoutInflater.from(context)
                .inflate(R.layout.item_analysis_level, views.levelsContainer, false)

            view.findViewById<View>(R.id.analysis_level_edge)
                .setBackgroundColor(Color.parseColor(row.edgeColor))

            view.findViewById<TextView>(R.id.analysis_level_range).text =
                "${DerivSymbols.format(result.symbol, row.bottom)} – " +
                        DerivSymbols.format(result.symbol, row.top)

            val distance = DerivSymbols.toPips(result.symbol, row.price - result.lastClose)
            view.findViewById<TextView>(R.id.analysis_level_distance).text = when {
                distance > 0 -> "$distance ${pipWord(distance)} above"
                distance < 0 -> "${abs(distance)} ${pipWord(distance)} below"
                else -> "at price"
            }

            view.findViewById<TextView>(R.id.analysis_level_type).text = row.typeLabel

            view.findViewById<TextView>(R.id.analysis_level_strength).apply {
                text = row.strengthText
                setTextColor(Color.parseColor(row.strengthColor))
            }

            views.levelsContainer.addView(view)
        }
    }

    private fun strengthDots(touches: Int): String {
        val filled = touches.coerceIn(0, MAX_STRENGTH_DOTS)
        return "●".repeat(filled) + "○".repeat(MAX_STRENGTH_DOTS - filled)
    }

    // ----------------------------------------------------------------------

    private fun bindPattern(views: Views, result: AnalysisResult) {
        val pattern = result.recentPatterns.minByOrNull { it.barsAgo }
        if (pattern == null) {
            views.patternBanner.visibility = View.GONE
            return
        }

        views.patternBanner.visibility = View.VISIBLE

        val (accentBg, accentText, icon) = when (pattern.type.direction) {
            Direction.UP -> Triple(COLOR_BULL_BG, COLOR_BULL_TEXT, "▲")
            Direction.DOWN -> Triple(COLOR_BEAR_BG, COLOR_BEAR_TEXT, "▼")
            null -> Triple(COLOR_NEUTRAL_BG, COLOR_NEUTRAL_TEXT, "◆")
        }

        tintPill(views.patternBanner, accentBg)
        views.patternIcon.text = icon
        views.patternIcon.setTextColor(Color.parseColor(accentText))

        // barsAgo == 0 is the bar still forming. Saying so is more honest than
        // presenting an unconfirmed pattern as settled — it can disappear as
        // the candle develops.
        val timing = when (pattern.barsAgo) {
            0 -> "on the current bar, still forming"
            1 -> "on the previous bar"
            else -> "${pattern.barsAgo} bars ago"
        }

        views.patternText.text = "${pattern.type.label} $timing"
        views.patternText.setTextColor(Color.parseColor(accentText))
    }

    // ----------------------------------------------------------------------

    private fun bindProse(views: Views, narration: Narration) {
        val paragraphs = narration.paragraphs

        views.lead.text = paragraphs.firstOrNull().orEmpty()
        views.lead.visibility = if (views.lead.text.isNullOrBlank()) View.GONE else View.VISIBLE

        val rest = paragraphs.drop(1).joinToString("\n\n")
        views.narration.text = rest
        views.narration.visibility = if (rest.isBlank()) View.GONE else View.VISIBLE

        views.source.text = when (narration.source) {
            Narration.Source.TEMPLATE -> context.getString(R.string.analysis_source_engine)
            Narration.Source.AI -> context.getString(R.string.analysis_source_ai)
        }
    }

    // ----------------------------------------------------------------------

    /**
     * Recolours the shared pill drawable without one drawable per colour.
     * mutate() is essential — without it every pill sharing this drawable
     * anywhere in the app changes colour too.
     */
    private fun tintPill(view: View, colorHex: String) {
        val drawable = (view.background as? GradientDrawable)
            ?: (ContextCompat.getDrawable(context, R.drawable.bg_analysis_pill)
                ?.mutate() as? GradientDrawable)
            ?: return
        drawable.setColor(Color.parseColor(colorHex))
        view.background = drawable
    }

    /** 0 when the drawable has not been added yet. */
    @Suppress("DiscouragedApi")
    private fun resolveDrawable(name: String): Int =
        context.resources.getIdentifier(name, "drawable", context.packageName)

    /** Brand colour at low opacity over white, for badge backgrounds. */
    private fun softTint(hex: String): String {
        val color = Color.parseColor(hex)
        val blend = { channel: Int -> (channel * 0.15f + 255 * 0.85f).toInt() }
        return String.format(
            "#%02X%02X%02X",
            blend(Color.red(color)),
            blend(Color.green(color)),
            blend(Color.blue(color))
        )
    }

    private fun pipWord(pips: Int): String = if (abs(pips) == 1) "pip" else "pips"

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}

/**
 * Plain-text share payload.
 *
 * The download link is the point — every forward into a WhatsApp or Telegram
 * group is a chance for someone to install the app, and mentors already share
 * marked-up charts by hand. The PNG version replaces this later.
 */
fun buildShareText(
    result: AnalysisResult,
    narration: Narration,
    setup: TradeSetup?
): String = buildString {
    append(result.symbol.display)
    append(" · ")
    append(result.timeframe.label)
    append(" · ")
    append(result.structure.bias.label.uppercase())
    append("\n")
    append(DerivSymbols.format(result.symbol, result.lastClose))
    append("\n\n")

    if (setup != null) {
        append("${setup.direction.label}\n")
        append("TP  ${DerivSymbols.format(result.symbol, setup.takeProfit)}")
        append("  (+${setup.rewardPips} pips, ${setup.target.anchor.label.lowercase()})\n")
        setup.secondTarget?.let { second ->
            append("TP2 ${DerivSymbols.format(result.symbol, second.price)}")
            append("  (+${setup.secondRewardPips} pips, ${second.anchor.label.lowercase()})\n")
        }
        append("SL  ${DerivSymbols.format(result.symbol, setup.stopLoss)}")
        append("  (-${setup.riskPips} pips, ${setup.stop.anchor.label.lowercase()})\n")
        append("R:R ${setup.ratioLabel}\n\n")
    }

    result.levels.take(3).forEach { level ->
        val name = if (level.type == LevelType.SUPPORT) "Support" else "Resistance"
        append("$name  ")
        append(DerivSymbols.format(result.symbol, level.bottom))
        append(" – ")
        append(DerivSymbols.format(result.symbol, level.top))
        append("  (${level.touches} touches)\n")
    }

    result.unfilledZones.take(1).forEach { zone ->
        append("Unfilled gap  ")
        append(DerivSymbols.format(result.symbol, zone.bottom))
        append(" – ")
        append(DerivSymbols.format(result.symbol, zone.top))
        append("\n")
    }

    append("\n")
    append(narration.paragraphs.firstOrNull().orEmpty())
    append("\n\n")
    append("Analysed with MentorApp — " + com.mticon.mentorapp.api.ApiConfig.WEB_URL)
    append("\nEducational only, not financial advice.")
}