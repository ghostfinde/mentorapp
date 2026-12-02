package com.mticon.mentorapp.api2trade

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * api2trade v2 REST client (https://docs.api2trade.com).
 *
 * The student brings their own api2trade API key; it is sent only to
 * api2trade, never to the MentorApp server. Orders wait up to 60 s for the
 * broker, so timeouts are generous.
 */
class Api2TradeClient(private val apiKey: String) {

    /** A documented api2trade error: [code] is e.g. MRPC_UNKNOWN_SYMBOL, [http] the status. */
    class Api2TradeException(val code: String, message: String, val http: Int) : IOException(message) {
        /** Safe to resend without risk of a duplicate order. */
        val retryable: Boolean get() = code in setOf("MRPC_ABANDONED", "MRPC_TIMEOUT", "MRPC_TRADE_EA_NOT_READY") || http == 503
        /** The order may or may not have executed — resend only with the same clientOrderId. */
        val outcomeUnknown: Boolean get() = code == "MRPC_TRADE_OUTCOME_UNKNOWN"
    }

    data class Status(
        val status: String,
        val brokerConnected: Boolean,
        val server: String?,
        val loggedIn: Boolean,
        val login: String?,
        val currency: String?,
        val tradeAllowed: Boolean,
        val authError: String?
    ) {
        val ready: Boolean get() = brokerConnected && loggedIn
    }

    data class Summary(
        val balance: Double,
        val equity: Double,
        val freeMargin: Double,
        val margin: Double,
        val profit: Double,
        val leverage: Int,
        val currency: String
    )

    data class OrderResult(
        val success: Boolean,
        val retcode: Int,
        val description: String,
        val ticket: Long,
        val position: Long,
        val price: Double,
        val volume: Double
    )

    data class ConnectedAccount(val id: String, val terminalStatus: String, val lastError: String?)

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = "application/json; charset=utf-8".toMediaType()

    private suspend fun call(method: String, path: String, body: JSONObject? = null): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(BASE + path.trimStart('/'))
            .header("X-API-Key", apiKey)
            .header("Accept", "application/json")
            .method(method, body?.toString()?.toRequestBody(json) ?: if (method == "POST") "{}".toRequestBody(json) else null)
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val o = runCatching { JSONObject(text) }.getOrNull()
                val code = o?.optString("error")?.takeIf { it.isNotBlank() } ?: "HTTP_${resp.code}"
                val msg = o?.optString("message")?.takeIf { it.isNotBlank() } ?: friendly(resp.code)
                throw Api2TradeException(code, msg, resp.code)
            }
            text
        }
    }

    private fun friendly(code: Int) = when (code) {
        401 -> "api2trade rejected the API key."
        403 -> "This API key can't trade (read-only key or no free account slot)."
        404 -> "api2trade has no account with that ID for this key."
        429 -> "Too many new accounts connected this hour. Try again later."
        503 -> "The trading terminal is still starting. Try again in a moment."
        504 -> "The broker took too long to answer."
        else -> "api2trade error ($code)."
    }

    // ─── Accounts ────────────────────────────────────────────────────────────

    /** Connects an MT4/MT5 login to the student's api2trade plan (password goes to api2trade only). */
    suspend fun connectAccount(accountNumber: String, password: String, server: String, mt5: Boolean, name: String): ConnectedAccount {
        val body = JSONObject()
            .put("accountNumber", accountNumber)
            .put("name", name.take(100))
            .put("type", if (mt5) "Metatrader 5" else "Metatrader 4")
            .put("accountPassword", password)
            .put("accountServerHost", server)
        val o = JSONObject(call("POST", "accounts", body))
        return ConnectedAccount(o.getString("id"), o.optString("terminalStatus", "provisioning"), o.optString("terminalLastError").takeIf { it.isNotBlank() && it != "null" })
    }

    suspend fun account(accountId: String): ConnectedAccount {
        val o = JSONObject(call("GET", "accounts/$accountId"))
        return ConnectedAccount(o.optString("id", accountId), o.optString("terminalStatus", "provisioning"), o.optString("terminalLastError").takeIf { it.isNotBlank() && it != "null" })
    }

    /** Polls until the terminal is ready (or failed), up to [timeoutMs]. */
    suspend fun awaitReady(accountId: String, timeoutMs: Long = 90_000): ConnectedAccount {
        val until = System.currentTimeMillis() + timeoutMs
        var last = account(accountId)
        while (last.terminalStatus == "provisioning" && System.currentTimeMillis() < until) {
            delay(3000)
            last = account(accountId)
        }
        return last
    }

    // ─── Trading API ─────────────────────────────────────────────────────────

    suspend fun status(accountId: String): Status {
        val o = JSONObject(call("GET", "$accountId/status"))
        val broker = o.optJSONObject("broker") ?: JSONObject()
        val acc = o.optJSONObject("account") ?: JSONObject()
        return Status(
            status = o.optString("status", "down"),
            brokerConnected = broker.optBoolean("connected"),
            server = broker.optString("server").takeIf { it.isNotBlank() },
            loggedIn = acc.optBoolean("loggedIn"),
            login = acc.opt("login")?.toString()?.takeIf { it.isNotBlank() && it != "null" },
            currency = acc.optString("currency").takeIf { it.isNotBlank() },
            tradeAllowed = acc.optBoolean("tradeAllowed", true),
            authError = acc.optString("authError").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    suspend fun summary(accountId: String): Summary {
        val o = JSONObject(call("GET", "$accountId/AccountSummary"))
        return Summary(
            balance = o.optDouble("balance", 0.0),
            equity = o.optDouble("equity", 0.0),
            freeMargin = o.optDouble("freeMargin", 0.0),
            margin = o.optDouble("margin", 0.0),
            profit = o.optDouble("profit", 0.0),
            leverage = o.optInt("leverage", 0),
            currency = o.optString("currency", "")
        )
    }

    suspend fun symbols(accountId: String): List<String> {
        val arr = JSONArray(call("GET", "$accountId/symbols"))
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    /**
     * Market order. [clientOrderId] makes a resend within 10 minutes return the
     * first result instead of opening a second position.
     */
    suspend fun marketOrder(
        accountId: String,
        symbol: String,
        buy: Boolean,
        volume: Double,
        stopLoss: Double?,
        takeProfit: Double?,
        comment: String,
        clientOrderId: String
    ): OrderResult {
        val body = JSONObject()
            .put("symbol", symbol)
            .put("operation", if (buy) "Buy" else "Sell")
            .put("volume", volume)
            .put("comment", comment.take(31))
            .put("clientOrderId", clientOrderId.take(64))
        stopLoss?.takeIf { it > 0 }?.let { body.put("stopLoss", it) }
        takeProfit?.takeIf { it > 0 }?.let { body.put("takeProfit", it) }
        val o = JSONObject(call("POST", "$accountId/OrderSend", body))
        return OrderResult(
            success = o.optBoolean("success"),
            retcode = o.optInt("retcode"),
            description = o.optString("retcodeDescription", ""),
            ticket = o.optLong("order"),
            position = o.optLong("position"),
            price = o.optDouble("price", 0.0),
            volume = o.optDouble("volume", volume)
        )
    }

    companion object {
        const val BASE = "https://api.api2trade.com/v2/"
        const val DASHBOARD = "https://app.api2trade.com/dashboard"
        const val DOCS = "https://docs.api2trade.com"

        /** Broker suffix tolerance: "XAUUSD" ↔ "XAUUSDm", "EURUSD.r", "GOLD#"… */
        fun bestSymbolMatch(wanted: String, available: List<String>): String? {
            fun core(s: String) = s.uppercase().filter { it.isLetterOrDigit() }
            val w = core(wanted)
            available.firstOrNull { it.equals(wanted, true) }?.let { return it }
            available.firstOrNull { core(it) == w }?.let { return it }
            return available.filter { core(it).startsWith(w) || w.startsWith(core(it)) }
                .minByOrNull { kotlin.math.abs(core(it).length - w.length) }
        }
    }
}
