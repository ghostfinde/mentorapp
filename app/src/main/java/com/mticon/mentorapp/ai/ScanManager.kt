package com.mticon.mentorapp.ai

import android.content.Context
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.tenant.TenantRepository
import org.json.JSONObject

/**
 * The student's scan balance WITH THEIR CURRENT MENTOR.
 *
 * The server is the only authority: it credits free scans, purchases and
 * redeemed codes, and deducts inside `scans/analyze.php` only when the AI
 * actually answered. This class keeps the last known number for instant
 * display and offline use, cached per mentor code.
 */
class ScanManager(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(): String = KEY_BALANCE + (TenantRepository.mentorCode(app) ?: "none")

    /** Last balance the server reported, or -1 if never fetched. */
    fun cachedBalance(): Int = prefs.getInt(key(), -1)

    fun setCachedBalance(balance: Int) {
        prefs.edit().putInt(key(), balance.coerceAtLeast(0)).apply()
        com.mticon.mentorapp.bot.data.BotRepository.publishCredits(balance.coerceAtLeast(0))
    }

    /** True when the cache says the student is out of scans (unknown counts as "may scan"). */
    fun knownEmpty(): Boolean = cachedBalance() == 0

    data class Balance(val scans: Int, val freeRemaining: Int, val totalUsed: Int)

    /** Fetches the balance from the server and caches it. */
    suspend fun refreshBalance(): Balance {
        val json = ApiClient.get(app, ApiConfig.SCAN_BALANCE)
        val b = Balance(
            scans = json.optInt("balance", 0),
            freeRemaining = json.optInt("free_remaining", 0),
            totalUsed = json.optInt("total_used", 0)
        )
        setCachedBalance(b.scans)
        return b
    }

    /**
     * Spends one scan for a feature that does not go through analyze.php.
     * Returns the new balance; throws ApiException("NO_BALANCE") when empty.
     */
    suspend fun consume(feature: String): Int {
        val body = ApiClient.withIdentity(app, JSONObject()).put("feature", feature)
        val json = ApiClient.post(app, ApiConfig.SCAN_CONSUME, body)
        return json.optInt("balance", 0).also { setCachedBalance(it) }
    }

    sealed class RedeemResult {
        data class Success(val scans: Int, val balance: Int) : RedeemResult()
        data class Failure(val message: String) : RedeemResult()
    }

    /** Redeems a code from the mentor. The server rejects reused / foreign codes. */
    suspend fun redeem(code: String): RedeemResult {
        val clean = code.trim().uppercase()
        if (clean.isBlank()) return RedeemResult.Failure("Enter the code from your mentor.")
        return try {
            val body = ApiClient.withIdentity(app, JSONObject()).put("code", clean)
            val json = ApiClient.post(app, ApiConfig.SCAN_REDEEM, body)
            val balance = json.optInt("balance", 0)
            setCachedBalance(balance)
            RedeemResult.Success(json.optInt("scans", 0), balance)
        } catch (e: ApiClient.UnreachableException) {
            RedeemResult.Failure(e.message ?: "You're offline.")
        } catch (e: ApiClient.ApiException) {
            RedeemResult.Failure(e.message ?: "That code could not be redeemed.")
        }
    }

    companion object {
        private const val PREFS = "mentorapp_scans"
        private const val KEY_BALANCE = "balance_"
    }
}
