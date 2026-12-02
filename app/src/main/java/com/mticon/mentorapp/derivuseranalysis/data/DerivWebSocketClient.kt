package com.mticon.mentorapp.derivuseranalysis.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Error returned by Deriv itself, e.g. InvalidSymbol or RateLimit.
 * [code] is Deriv's machine-readable error code.
 */
class DerivApiException(
    val code: String,
    override val message: String
) : IOException(message)

/**
 * Thin request/response wrapper over the Deriv WebSocket API.
 *
 * Deriv is fully asynchronous — responses can arrive in any order — so every
 * outbound request carries a unique req_id and is matched to its response by
 * that id. This turns the stream into ordinary suspend calls.
 *
 * Only unauthenticated market-data calls are used here. No token, no login,
 * no user account. Authentication belongs to a later phase and must not leak
 * into this class.
 *
 * Not thread-restricted, but one instance should be shared rather than
 * created per request — each instance holds one socket.
 */
class DerivWebSocketClient(
    private val appId: String = DEFAULT_APP_ID,
    private val endpoint: String = DEFAULT_ENDPOINT,
    private val requestTimeoutMillis: Long = 20_000L
) {

    companion object {
        /**
         * Deriv's public test application id.
         * REPLACE THIS with your own id from Dashboard > Applications Manager
         * before shipping. Your own id is also what carries affiliate
         * attribution once OAuth is added.
         */
        const val DEFAULT_APP_ID = "1089"

        const val DEFAULT_ENDPOINT = "wss://ws.derivws.com/websockets/v3"

        private const val PING_INTERVAL_SECONDS = 20L
        private const val NORMAL_CLOSURE = 1000
    }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val pending = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
    private val requestCounter = AtomicInteger(1)
    private val connectMutex = Mutex()

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var connectDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var closedByUser = false

    private val listener = object : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            connectDeferred?.complete(Unit)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                return
            }

            val reqId = if (json.has("req_id")) {
                json.optInt("req_id", -1)
            } else {
                json.optJSONObject("echo_req")?.optInt("req_id", -1) ?: -1
            }
            if (reqId < 0) return

            val waiter = pending.remove(reqId) ?: return

            val error = json.optJSONObject("error")
            if (error != null) {
                waiter.completeExceptionally(
                    DerivApiException(
                        code = error.optString("code", "UnknownError"),
                        message = error.optString("message", "Deriv returned an error")
                    )
                )
            } else {
                waiter.complete(json)
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            failAll(t)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (!closedByUser) {
                failAll(IOException("Deriv socket closed: $code $reason"))
            }
        }
    }

    /** Completes every in-flight request exceptionally and drops the socket. */
    private fun failAll(cause: Throwable) {
        socket = null
        connectDeferred?.completeExceptionally(cause)
        connectDeferred = null
        val snapshot = pending.keys.toList()
        snapshot.forEach { key ->
            pending.remove(key)?.completeExceptionally(cause)
        }
    }

    private suspend fun ensureConnected() {
        if (socket != null) return
        connectMutex.withLock {
            if (socket != null) return
            closedByUser = false
            val deferred = CompletableDeferred<Unit>()
            connectDeferred = deferred
            val request = Request.Builder()
                .url("$endpoint?app_id=$appId")
                .build()
            socket = httpClient.newWebSocket(request, listener)
            try {
                withTimeout(requestTimeoutMillis) { deferred.await() }
            } catch (e: TimeoutCancellationException) {
                socket?.cancel()
                socket = null
                connectDeferred = null
                throw IOException("Timed out connecting to Deriv")
            } finally {
                connectDeferred = null
            }
        }
    }

    /**
     * Sends [payload] and suspends until the matching response arrives.
     *
     * A req_id is injected automatically — do not set one in [payload].
     * Throws [DerivApiException] if Deriv returns an error object, or
     * [IOException] on transport failure or timeout.
     */
    suspend fun request(payload: JSONObject): JSONObject {
        ensureConnected()

        val reqId = requestCounter.getAndIncrement()
        payload.put("req_id", reqId)

        val waiter = CompletableDeferred<JSONObject>()
        pending[reqId] = waiter

        val sent = socket?.send(payload.toString()) ?: false
        if (!sent) {
            pending.remove(reqId)
            socket = null
            throw IOException("Could not write to the Deriv socket")
        }

        return try {
            withTimeout(requestTimeoutMillis) { waiter.await() }
        } catch (e: TimeoutCancellationException) {
            pending.remove(reqId)
            throw IOException("Deriv request timed out after ${requestTimeoutMillis}ms")
        }
    }

    /**
     * Fetches historical candles for [symbolCode] at [granularitySeconds].
     *
     * [count] is an upper bound, not a guarantee. Deriv's history depth is
     * licence-limited per symbol, so a short list is a data limit rather than
     * an error. adjust_start_time shifts the window backwards when the licence
     * limit falls inside the requested range.
     */
    suspend fun fetchCandles(
        symbolCode: String,
        granularitySeconds: Int,
        count: Int
    ): List<Candle> {
        val payload = JSONObject()
            .put("ticks_history", symbolCode)
            .put("adjust_start_time", 1)
            .put("count", count)
            .put("end", "latest")
            .put("start", 1)
            .put("style", "candles")
            .put("granularity", granularitySeconds)

        val response = request(payload)
        val array = response.optJSONArray("candles")
            ?: throw IOException("Deriv response contained no candles for $symbolCode")

        val out = ArrayList<Candle>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            Candle.fromDerivJson(obj)?.let { out.add(it) }
        }
        // Deriv already returns oldest-first, but the engine depends on it
        // absolutely, so enforce rather than assume.
        return out.sortedBy { it.epoch }
    }

    /**
     * Returns the live symbol list. Use this to reconcile the hardcoded table
     * in [DerivSymbols] — the available set varies by region.
     */
    suspend fun fetchActiveSymbols(): List<String> {
        val payload = JSONObject()
            .put("active_symbols", "brief")
            .put("product_type", "basic")

        val response = request(payload)
        val array = response.optJSONArray("active_symbols") ?: return emptyList()

        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            // v4 renamed "symbol" to "underlying_symbol"; accept either.
            val code = obj.optString("underlying_symbol").ifEmpty { obj.optString("symbol") }
            if (code.isNotEmpty()) out.add(code)
        }
        return out
    }

    /**
     * Current rate limits as reported by Deriv. Deriv does not publish fixed
     * numbers, so read them here rather than hardcoding assumptions.
     */
    suspend fun fetchApiCallLimits(): JSONObject? {
        val response = request(JSONObject().put("website_status", 1))
        return response.optJSONObject("website_status")?.optJSONObject("api_call_limits")
    }

    /** Closes the socket and fails anything still in flight. */
    fun close() {
        closedByUser = true
        socket?.close(NORMAL_CLOSURE, "client closed")
        socket = null
        val snapshot = pending.keys.toList()
        snapshot.forEach { key ->
            pending.remove(key)?.completeExceptionally(IOException("Client closed"))
        }
    }
}