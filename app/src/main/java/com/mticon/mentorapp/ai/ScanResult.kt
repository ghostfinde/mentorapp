package com.mticon.mentorapp.ai

import java.io.Serializable
import java.util.Locale

/**
 * The structured result returned by Gemini for a single chart scan.
 *
 * All numeric price fields (entry, stopLoss, takeProfit, support, resistance) are
 * GUARANTEED to be clean numeric strings (or null) — the *Reason fields hold the
 * AI's plain-English annotations that used to be jammed into those prices like
 * "76500 (retest of bullish OB/FVG)".
 *
 * This separation means:
 *  1. The Execute Trade button can safely call .toDouble() on the price fields
 *  2. The result UI can show a clean number with the reason as a small caption
 *  3. The same shape works across all 8 strategies (Price Action, SMC, S/D, etc.)
 */
data class ScanResult(
    val trend: String,           // "BULLISH", "BEARISH", "RANGING"
    val confidence: Int,         // 0–100
    val patterns: List<String>,  // e.g. ["Hammer", "Order Block", "FVG"]

    // Key levels — clean numeric strings only
    val support: String?,
    val resistance: String?,

    val bias: String,            // one-line AI summary
    val timeframe: String,       // e.g. "H1", "M15", "Unknown"

    // Trade setup — clean numeric strings only
    val entry: String?,
    val stopLoss: String?,
    val takeProfit: String?,
    val rrRatio: String?,        // e.g. "1:2.5"
    val strategy: String?,       // one-line price action / setup reason

    // Context fields (default null = old code still compiles)
    val pair: String?         = null,   // e.g. "XAUUSD", detected or selected for this chart
    val strategyUsed: String? = null,   // e.g. "Price Action", "Smart Money (ICT)", "Price Action (Lite)"
    val brokerSymbol: String? = null,   // duplicate of pair, kept for clarity downstream

    // ── AI annotations split off from the price fields ─────────────────────
    // These hold the human-readable *reason* the AI provided alongside each price.
    // E.g. take_profit "79000 (previous swing high liquidity)" → takeProfit="79000",
    //      takeProfitReason="previous swing high liquidity"
    val entryReason: String?       = null,
    val stopLossReason: String?    = null,
    val takeProfitReason: String?  = null,
    val supportReason: String?     = null,
    val resistanceReason: String?  = null
) : Serializable

private val chartSymbolToken = Regex("[A-Z0-9][A-Z0-9._#-]{1,29}")
private val chartSymbolPair = Regex("[A-Z]{3}/[A-Z]{3}")

internal fun normalizeChartSymbol(value: String?): String? {
    val rawTicker = value?.trim()?.substringAfterLast(':')?.trim().orEmpty()
    val ticker = rawTicker.uppercase(Locale.ROOT)
    return when {
        ticker in setOf("", "AUTO", "UNKNOWN", "NONE", "NULL", "NA", "N/A", "UNIDENTIFIED") -> null
        ticker == "GOLD" -> "XAUUSD"
        ticker == "SILVER" -> "XAGUSD"
        chartSymbolPair.matches(ticker) -> ticker.replace("/", "")
        chartSymbolToken.matches(ticker) && ticker.any(Char::isLetter) -> rawTicker
        else -> null
    }
}

internal fun hasOrderedTradeLevels(direction: String, entry: Double?, stop: Double?, target: Double?): Boolean {
    if (entry == null || stop == null || target == null ||
        !entry.isFinite() || !stop.isFinite() || !target.isFinite() ||
        entry <= 0 || stop <= 0 || target <= 0) return false

    return when (direction) {
        "BUY", "BULLISH", "LONG" -> stop < entry && entry < target
        "SELL", "BEARISH", "SHORT" -> target < entry && entry < stop
        else -> false
    }
}

internal val chartTimeframeNames = mapOf(
    "AUTO" to "Detect automatically",
    "M1" to "1 minute",
    "M5" to "5 minutes",
    "M15" to "15 minutes",
    "M30" to "30 minutes",
    "H1" to "1 hour",
    "H4" to "4 hours",
    "D1" to "1 day",
    "W1" to "1 week"
)

internal fun chartTimeframeName(value: String): String =
    chartTimeframeNames[value.trim().uppercase()] ?: value.ifBlank { "Not detected" }
