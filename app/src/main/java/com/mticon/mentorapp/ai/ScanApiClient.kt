package com.mticon.mentorapp.ai

import android.content.Context
import android.util.Log
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.api.ApiConfig
import org.json.JSONObject

/**
 * The AI chart scanner, through the MentorApp server.
 *
 * The app posts the chart; the server checks the student's balance with this
 * mentor, calls Gemini with the MENTOR's own key and the strategy prompt from
 * the mentor's dashboard, deducts one scan only when the AI answered, and
 * returns the same JSON the scanner always produced. No AI keys in the app.
 */
object ScanApiClient {

    private const val TAG = "ScanApiClient"

    /** A server error the scanner shows a specific message for. */
    sealed class ScanError(message: String) : Exception(message) {
        /** Out of scans with this mentor — send the student to the store. */
        class NoBalance(message: String) : ScanError(message)

        /** The mentor's AI key hit its quota. */
        class MentorKeyLimit : ScanError("The scanner is busy right now. Please try again in a few minutes.")

        /** The mentor's AI key is missing or rejected. */
        class MentorKeyInvalid : ScanError("The scanner isn't set up correctly. Please contact your mentor.")

        /** No network or server down. */
        class Unreachable : ScanError("Can't reach the scanner. Check your internet connection and try again.")

        /** Anything else the server reported. */
        class Other(message: String) : ScanError(message)
    }

    data class Outcome(val result: ScanResult, val balance: Int?)

    /**
     * Scans [imageBase64] (JPEG, no data: prefix).
     * [symbol] may be "AUTO"; [timeframe] may be "AUTO" to let the AI read it from the chart.
     */
    suspend fun analyze(
        context: Context,
        imageBase64: String,
        strategy: ScanStrategy,
        symbol: String,
        timeframe: String = "AUTO",
        source: String = "scanner"
    ): Outcome {
        val body = ApiClient.withIdentity(context, JSONObject())
            .put("image_base64", imageBase64)
            .put("strategy", strategy.key)
            .put("symbol", symbol.ifBlank { "AUTO" })
            .put("timeframe", timeframe.ifBlank { "AUTO" })
            .put("source", source)

        val json = try {
            ApiClient.post(context, ApiConfig.SCAN_ANALYZE, body)
        } catch (e: ApiClient.UnreachableException) {
            throw ScanError.Unreachable()
        } catch (e: ApiClient.ApiException) {
            Log.w(TAG, "Scan rejected: ${e.code} ${e.message}")
            throw when (e.code) {
                "NO_BALANCE" -> ScanError.NoBalance(e.message ?: "You have no scans left.")
                "MENTOR_KEY_LIMIT" -> ScanError.MentorKeyLimit()
                "MENTOR_KEY_INVALID" -> ScanError.MentorKeyInvalid()
                else -> ScanError.Other(e.message ?: "The scan failed. Please try again.")
            }
        }

        val payload = json.optJSONObject("result") ?: throw ScanError.Other("The scanner returned no analysis. Please scan again.")
        val balance = if (json.has("balance")) json.optInt("balance") else null
        balance?.let { ScanManager(context).setCachedBalance(it) }
        return Outcome(ScanResultParser.parse(payload, strategy.displayName, symbol), balance)
    }
}

/**
 * Turns the scanner JSON into a [ScanResult].
 *
 * The AI often annotates prices like "76500 (retest of bullish OB)". Those are
 * split into a clean number (safe for .toDouble() when executing) and a reason
 * caption for the result screen.
 */
object ScanResultParser {

    fun parse(payload: JSONObject, strategyDisplay: String, pairSymbol: String): ScanResult {
        val patterns = mutableListOf<String>()
        payload.optJSONArray("patterns")?.let { arr ->
            for (i in 0 until arr.length()) arr.optString(i)?.takeIf { it.isNotBlank() }?.let(patterns::add)
        }

        val (entry, entryReason) = splitPriceAndReason(payload.nullableString("entry"))
        val (sl, slReason) = splitPriceAndReason(payload.nullableString("stop_loss"))
        val (tp, tpReason) = splitPriceAndReason(payload.nullableString("take_profit"))
        val (sup, supReason) = splitPriceAndReason(payload.nullableString("support"))
        val (res, resReason) = splitPriceAndReason(payload.nullableString("resistance"))
        val pair = normalizeChartSymbol(pairSymbol) ?: normalizeChartSymbol(payload.nullableString("symbol"))

        return ScanResult(
            trend = payload.optString("trend", "RANGING").uppercase().let {
                if (it in setOf("BULLISH", "BEARISH", "RANGING")) it else "RANGING"
            },
            confidence = payload.optInt("confidence", 50).coerceIn(0, 100),
            patterns = patterns,
            support = sup,
            resistance = res,
            bias = payload.optString("bias", "No clear bias detected."),
            timeframe = payload.optString("timeframe", "Unknown"),
            entry = entry,
            stopLoss = sl,
            takeProfit = tp,
            rrRatio = payload.nullableString("rr_ratio"),
            strategy = payload.nullableString("strategy"),
            pair = pair,
            strategyUsed = strategyDisplay,
            brokerSymbol = pair,
            entryReason = entryReason,
            stopLossReason = slReason,
            takeProfitReason = tpReason,
            supportReason = supReason,
            resistanceReason = resReason
        )
    }

    private fun JSONObject.nullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotEmpty() && !it.equals("null", true) }
    }

    private val NUMBER = Regex("""-?\d[\d,]*(?:\.\d+)?""")

    /** "76500 (retest of OB)" → ("76500", "retest of OB"); "n/a" → (null, null). */
    fun splitPriceAndReason(raw: String?): Pair<String?, String?> {
        if (raw.isNullOrBlank()) return null to null
        val match = NUMBER.find(raw) ?: return null to raw.trim().takeIf { it.isNotEmpty() }
        val price = match.value.replace(",", "")
        val rest = (raw.substring(0, match.range.first) + raw.substring(match.range.last + 1))
            .trim()
            .trim('(', ')', '-', '–', '—', ':', ' ')
            .trim()
        return price to rest.takeIf { it.isNotEmpty() }
    }
}
