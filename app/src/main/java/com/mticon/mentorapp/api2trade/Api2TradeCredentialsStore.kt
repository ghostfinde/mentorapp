package com.mticon.mentorapp.api2trade

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * The student's api2trade connection: account UUID + their own API key,
 * stored encrypted on this phone only (never sent to the MentorApp server).
 */
class Api2TradeCredentialsStore(context: Context) {

    data class Saved(
        val accountId: String,
        val apiKey: String,
        val mt5: Boolean,
        val login: String?,
        val server: String?,
        val currency: String?,
        val verifiedAt: Long
    ) {
        val platformLabel: String get() = if (mt5) "MT5" else "MT4"
        val maskedAccount: String get() = login?.let { if (it.length > 4) "•••" + it.takeLast(4) else it }
            ?: (accountId.take(8) + "…")
    }

    private val prefs: SharedPreferences = try {
        val key = MasterKey.Builder(context.applicationContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context.applicationContext, FILE, key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        // Keystore broken (rare OEM bug): fall back so the app still works; the key never leaves the device.
        Log.w("Api2TradeStore", "Encrypted prefs unavailable: ${e.message}")
        context.applicationContext.getSharedPreferences(FILE + "_fallback", Context.MODE_PRIVATE)
    }

    val hasCredentials: Boolean get() = load() != null

    fun load(): Saved? {
        val id = prefs.getString(K_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        val key = prefs.getString(K_KEY, null)?.takeIf { it.isNotBlank() } ?: return null
        return Saved(
            accountId = id,
            apiKey = key,
            mt5 = prefs.getBoolean(K_MT5, true),
            login = prefs.getString(K_LOGIN, null),
            server = prefs.getString(K_SERVER, null),
            currency = prefs.getString(K_CCY, null),
            verifiedAt = prefs.getLong(K_VERIFIED, 0L)
        )
    }

    fun save(s: Saved) {
        prefs.edit()
            .putString(K_ID, s.accountId.trim())
            .putString(K_KEY, s.apiKey.trim())
            .putBoolean(K_MT5, s.mt5)
            .putString(K_LOGIN, s.login)
            .putString(K_SERVER, s.server)
            .putString(K_CCY, s.currency)
            .putLong(K_VERIFIED, s.verifiedAt)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val FILE = "mentorapp_api2trade"
        private const val K_ID = "account_id"
        private const val K_KEY = "api_key"
        private const val K_MT5 = "mt5"
        private const val K_LOGIN = "login"
        private const val K_SERVER = "server"
        private const val K_CCY = "currency"
        private const val K_VERIFIED = "verified_at"
    }
}
