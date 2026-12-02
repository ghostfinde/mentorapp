package com.mticon.mentorapp.derivuseranalysis.narrate

import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.engine.AnalysisResult
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serialises an AnalysisResult into the compact JSON handed to the model.
 *
 * Lives here rather than in the engine on purpose — the engine stays free of
 * org.json so it keeps running in plain JVM unit tests.
 *
 * Two rules shape what goes in:
 *
 * 1. Only what a human explanation would use. Candle indices, swing lists, and
 *    internal scores are dropped. The model cannot say anything useful about
 *    an array index, and every token it costs is a token paid on every call.
 *
 * 2. Prices are pre-rounded to the symbol's precision and distances are
 *    pre-converted to pips. Letting the model do arithmetic on raw doubles is
 *    how you get 1.37240000000001 in user-facing prose, and how you get
 *    subtraction errors it will state with total confidence.
 *
 * The result is roughly 300 to 400 tokens — a fraction of a resized chart
 * image, which is the whole cost argument for this design.
 */
object AnalysisJson {

    fun toJson(result: AnalysisResult): JSONObject {
        val symbol = result.symbol

        fun price(value: Double): String = DerivSymbols.format(symbol, value)
        fun pipsFrom(value: Double): Int =
            DerivSymbols.toPips(symbol, value - result.lastClose)

        val root = JSONObject()
            .put("symbol", symbol.display)
            .put("timeframe", result.timeframe.label)
            .put("lastClose", price(result.lastClose))
            .put("volatilityPipsPerBar", DerivSymbols.toPips(symbol, result.atr))
            .put("barsAnalysed", result.candleCount)

        root.put(
            "structure",
            JSONObject()
                .put("bias", result.structure.bias.label)
                .put(
                    "recentSequence",
                    JSONArray(result.structure.sequence.takeLast(6))
                )
                .apply {
                    result.structure.lastBos?.let { bos ->
                        put(
                            "lastBreakOfStructure",
                            JSONObject()
                                .put("price", price(bos.price))
                                .put("direction", bos.direction.name.lowercase())
                                .put("barsAgo", result.candleCount - 1 - bos.index)
                        )
                    }
                    result.structure.lastChangeOfCharacterOrNull()?.let { choch ->
                        put(
                            "lastChangeOfCharacter",
                            JSONObject()
                                .put("price", price(choch.price))
                                .put("direction", choch.direction.name.lowercase())
                                .put("barsAgo", result.candleCount - 1 - choch.index)
                        )
                    }
                }
        )

        val levels = JSONArray()
        result.levels.forEach { level ->
            levels.put(
                JSONObject()
                    .put("type", level.type.label.lowercase())
                    .put("bottom", price(level.bottom))
                    .put("top", price(level.top))
                    .put("touches", level.touches)
                    .put("pipsFromPrice", pipsFrom(level.mid))
            )
        }
        root.put("levels", levels)

        val zones = JSONArray()
        result.zones.forEach { zone ->
            zones.put(
                JSONObject()
                    .put("type", zone.type.label.lowercase())
                    .put("bottom", price(zone.bottom))
                    .put("top", price(zone.top))
                    .put("filled", zone.filled)
                    .put("pipsFromPrice", pipsFrom(zone.mid))
            )
        }
        root.put("gaps", zones)

        val trendlines = JSONArray()
        result.trendlines.forEach { line ->
            trendlines.put(
                JSONObject()
                    .put("type", line.type.label.lowercase())
                    .put("touches", line.touches)
                    .put("projectedPriceNow", price(line.priceAt(result.candleCount - 1)))
            )
        }
        root.put("trendlines", trendlines)

        val patterns = JSONArray()
        result.patterns
            .filter { it.barsAgo <= 5 }
            .sortedBy { it.barsAgo }
            .forEach { pattern ->
                patterns.put(
                    JSONObject()
                        .put("type", pattern.type.label)
                        .put("barsAgo", pattern.barsAgo)
                        .put("price", price(pattern.price))
                )
            }
        root.put("recentPatterns", patterns)

        return root
    }

    /**
     * Only reports a change of character if it is more recent than the last
     * break of structure. An older one is stale — the trend already resumed —
     * and including it invites the model to describe a reversal that is not
     * happening.
     */
    private fun com.mticon.mentorapp.derivuseranalysis.engine.Structure
            .lastChangeOfCharacterOrNull() =
        lastChoch?.takeIf { choch -> (lastBos?.index ?: -1) < choch.index }
}