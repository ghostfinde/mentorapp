package com.mticon.mentorapp.derivuseranalysis.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Fetches candles from Deriv with a short in-memory cache.
 *
 * The cache exists so that flipping between analysis layers, rotating the
 * device, or re-running the same analysis does not re-hit the API. An entry
 * stays valid until the candle it was fetched in would have closed — there is
 * no new information before then, so refetching is pure waste.
 *
 * In-memory only by design for the first release. If offline replay is wanted
 * later, back this with Room; the public surface should not need to change.
 */
class CandleRepository(
    private val client: DerivWebSocketClient = DerivWebSocketClient(),
    private val defaultCount: Int = 500
) {

    private data class CacheKey(val symbolCode: String, val granularity: Int)

    private data class CacheEntry(
        val candles: List<Candle>,
        val fetchedAtMillis: Long,
        val validUntilMillis: Long
    )

    private val cache = ConcurrentHashMap<CacheKey, CacheEntry>()
    private val fetchMutex = Mutex()

    /**
     * Returns candles for [symbol] at [timeframe], oldest first.
     *
     * Serves from cache when the current bar has not yet closed. Set [force]
     * to bypass the cache, for a manual pull-to-refresh.
     *
     * Failure is returned rather than thrown so the caller can show a message
     * instead of crashing on a dropped connection.
     */
    suspend fun getCandles(
        symbol: DerivSymbol,
        timeframe: Timeframe,
        count: Int = defaultCount,
        force: Boolean = false
    ): Result<List<Candle>> = withContext(Dispatchers.IO) {
        val key = CacheKey(symbol.code, timeframe.granularitySeconds)
        val now = System.currentTimeMillis()

        if (!force) {
            val cached = cache[key]
            if (cached != null && now < cached.validUntilMillis && cached.candles.size >= count) {
                return@withContext Result.success(cached.candles.takeLast(count))
            }
        }

        // Serialise fetches so two screens opening at once make one request.
        fetchMutex.withLock {
            if (!force) {
                val recheck = cache[key]
                val recheckNow = System.currentTimeMillis()
                if (recheck != null &&
                    recheckNow < recheck.validUntilMillis &&
                    recheck.candles.size >= count
                ) {
                    return@withContext Result.success(recheck.candles.takeLast(count))
                }
            }

            return@withContext try {
                val candles = client.fetchCandles(
                    symbolCode = symbol.code,
                    granularitySeconds = timeframe.granularitySeconds,
                    count = count
                )

                if (!candles.isUsable()) {
                    return@withContext Result.failure(
                        IOException(
                            "Deriv returned ${candles.size} usable candles for " +
                                    "${symbol.display} ${timeframe.label}. This is normally the " +
                                    "symbol's history licence limit rather than a fault."
                        )
                    )
                }

                cache[key] = CacheEntry(
                    candles = candles,
                    fetchedAtMillis = System.currentTimeMillis(),
                    validUntilMillis = nextBarCloseMillis(candles, timeframe)
                )

                Result.success(candles)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    /**
     * When the most recent bar is due to close. Falls back to one bar from now
     * if the list is somehow empty.
     */
    private fun nextBarCloseMillis(candles: List<Candle>, timeframe: Timeframe): Long {
        val lastOpenMillis = candles.lastOrNull()?.epoch?.times(1000L)
            ?: return System.currentTimeMillis() + timeframe.durationMillis
        return lastOpenMillis + timeframe.durationMillis
    }

    /** Live symbol codes, for reconciling the hardcoded [DerivSymbols] table. */
    suspend fun getActiveSymbolCodes(): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            Result.success(client.fetchActiveSymbols())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Drops every cached entry. */
    fun clearCache() = cache.clear()

    /** Releases the socket. Call from onDestroy or ViewModel.onCleared. */
    fun close() {
        cache.clear()
        client.close()
    }
}