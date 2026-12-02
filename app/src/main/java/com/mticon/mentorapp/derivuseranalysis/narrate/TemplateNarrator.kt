package com.mticon.mentorapp.derivuseranalysis.narrate

import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.engine.AnalysisResult
import com.mticon.mentorapp.derivuseranalysis.engine.Bias
import com.mticon.mentorapp.derivuseranalysis.engine.Direction
import com.mticon.mentorapp.derivuseranalysis.engine.Level
import com.mticon.mentorapp.derivuseranalysis.engine.LevelType
import com.mticon.mentorapp.derivuseranalysis.engine.PatternType
import com.mticon.mentorapp.derivuseranalysis.engine.ZoneType
import kotlin.math.abs

/**
 * A rendered explanation, split so the UI can style sections independently.
 */
data class Narration(
    val headline: String,
    val paragraphs: List<String>,
    val facts: List<String>,
    val source: Source
) {
    enum class Source { TEMPLATE, AI }

    val fullText: String
        get() = buildString {
            append(headline)
            paragraphs.forEach { append("\n\n").append(it) }
        }
}

/**
 * Writes the free-tier explanation directly from the analysis, with no API
 * call and no network.
 *
 * Deliberately not a crippled version of the paid tier. Because the engine is
 * deterministic, everything the AI would say is already known — so this should
 * be genuinely useful on its own, and the AI tier should read as an upgrade
 * rather than a rescue. If this output is bad, the paid one is papering over
 * it.
 *
 * TONE RULE: describe, never recommend. No "buy", "sell", "enter", "target",
 * or "should". The app's framing is a second opinion, not a signal service,
 * and that distinction matters more when the output looks this authoritative.
 * Keep this rule when editing — it is the difference between education and
 * financial advice.
 */
class TemplateNarrator {

    fun narrate(result: AnalysisResult): Narration {
        val symbol = result.symbol

        return Narration(
            headline = headline(result),
            paragraphs = listOfNotNull(
                structureParagraph(result),
                levelsParagraph(result),
                zonesParagraph(result),
                patternsParagraph(result)
            ),
            facts = facts(result),
            source = Narration.Source.TEMPLATE
        )
    }

    // ----------------------------------------------------------------------

    private fun headline(result: AnalysisResult): String {
        val biasWord = when (result.structure.bias) {
            Bias.BULLISH -> "trending up"
            Bias.BEARISH -> "trending down"
            Bias.RANGING -> "ranging"
        }
        return "${result.symbol.display} on the ${result.timeframe.label} is $biasWord, " +
                "last at ${price(result, result.lastClose)}."
    }

    private fun structureParagraph(result: AnalysisResult): String? {
        val structure = result.structure
        if (structure.points.isEmpty()) return null

        val sentences = mutableListOf<String>()

        when (structure.bias) {
            Bias.BULLISH -> sentences += "Price is making higher highs and higher lows."
            Bias.BEARISH -> sentences += "Price is making lower highs and lower lows."
            Bias.RANGING -> sentences +=
                "Highs and lows are not agreeing on a direction, so structure is unresolved."
        }

        structure.lastBos?.let { bos ->
            val direction = if (bos.direction == Direction.UP) "above" else "below"
            sentences += "The last break of structure was $direction " +
                    "${price(result, bos.price)}, ${barsAgo(result, bos.index)}."
        }

        structure.lastChoch?.let { choch ->
            val lastBosIndex = structure.lastBos?.index ?: -1
            if (choch.index > lastBosIndex) {
                sentences += "More recently price changed character at " +
                        "${price(result, choch.price)}, which is the first sign the " +
                        "previous direction is being challenged."
            }
        }

        return sentences.joinToString(" ")
    }

    private fun levelsParagraph(result: AnalysisResult): String? {
        val support = result.nearestSupport
        val resistance = result.nearestResistance
        if (support == null && resistance == null) return null

        val sentences = mutableListOf<String>()

        resistance?.let {
            sentences += describeLevel(result, it, "above")
        }
        support?.let {
            sentences += describeLevel(result, it, "below")
        }

        return sentences.joinToString(" ")
    }

    private fun describeLevel(result: AnalysisResult, level: Level, side: String): String {
        val name = if (level.type == LevelType.RESISTANCE) "Resistance" else "Support"
        val distance = abs(level.mid - result.lastClose)
        val pips = DerivSymbols.toPips(result.symbol, distance)
        val touchWord = if (level.touches == 1) "once" else "${level.touches} times"

        return "$name sits $side at ${price(result, level.bottom)} to " +
                "${price(result, level.top)}, about $pips ${pipWord(pips)} away, " +
                "and has held $touchWord."
    }

    private fun zonesParagraph(result: AnalysisResult): String? {
        val unfilled = result.unfilledZones.take(2)
        if (unfilled.isEmpty()) return null

        val sentences = unfilled.map { zone ->
            val side = if (zone.type == ZoneType.FVG_BULLISH) "below" else "above"
            "An unfilled gap sits $side at ${price(result, zone.bottom)} to " +
                    "${price(result, zone.top)}, left behind by a fast move that " +
                    "price has not traded back through."
        }

        return sentences.joinToString(" ")
    }

    private fun patternsParagraph(result: AnalysisResult): String? {
        val recent = result.recentPatterns
            .sortedBy { it.barsAgo }
            .distinctBy { it.type }
            .take(2)
        if (recent.isEmpty()) return null

        val sentences = recent.map { pattern ->
            val whenText = when (pattern.barsAgo) {
                0 -> "on the current bar"
                1 -> "on the previous bar"
                else -> "${pattern.barsAgo} bars ago"
            }
            val meaning = when (pattern.type) {
                PatternType.BULLISH_ENGULFING ->
                    "buyers took back everything the previous bar gave up"

                PatternType.BEARISH_ENGULFING ->
                    "sellers took back everything the previous bar gained"

                PatternType.BULLISH_PIN_BAR ->
                    "price pushed lower and was rejected"

                PatternType.BEARISH_PIN_BAR ->
                    "price pushed higher and was rejected"

                PatternType.INSIDE_BAR ->
                    "the range narrowed inside the previous bar, which is a pause rather " +
                            "than a direction"

                PatternType.DOJI ->
                    "open and close finished level, so neither side won the bar"
            }
            "A ${pattern.type.label.lowercase()} formed $whenText \u2014 $meaning."
        }

        return sentences.joinToString(" ")
    }

    /**
     * Short factual lines for a chip row or a details table. Same information
     * as the prose, in a form that scans quickly.
     */
    private fun facts(result: AnalysisResult): List<String> {
        val out = mutableListOf<String>()
        val atrPips = DerivSymbols.toPips(result.symbol, result.atr)

        out += "Bias: ${result.structure.bias.label}"
        out += "Volatility: $atrPips ${pipWord(atrPips)} per bar"
        out += "Bars analysed: ${result.candleCount}"

        if (result.structure.sequence.isNotEmpty()) {
            out += "Structure: ${result.structure.sequence.takeLast(4).joinToString(" \u2192 ")}"
        }
        if (result.levels.isNotEmpty()) {
            out += "Levels found: ${result.levels.size}"
        }
        if (result.unfilledZones.isNotEmpty()) {
            out += "Unfilled gaps: ${result.unfilledZones.size}"
        }

        return out
    }

    // ----------------------------------------------------------------------

    private fun price(result: AnalysisResult, value: Double): String =
        DerivSymbols.format(result.symbol, value)

    private fun barsAgo(result: AnalysisResult, index: Int): String {
        val bars = result.candleCount - 1 - index
        return when {
            bars <= 0 -> "on the current bar"
            bars == 1 -> "one bar ago"
            else -> "$bars bars ago"
        }
    }

    private fun pipWord(pips: Int): String = if (abs(pips) == 1) "pip" else "pips"
}