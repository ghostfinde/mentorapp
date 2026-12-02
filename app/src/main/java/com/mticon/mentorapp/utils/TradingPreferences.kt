package com.mticon.mentorapp.utils

import android.content.Context
import android.content.SharedPreferences

/**
 * Manages trading-related preferences
 */
class TradingPreferences(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(
        "trading_preferences",
        Context.MODE_PRIVATE
    )

    companion object {
        private const val KEY_SHOW_TRADING_UI = "show_trading_ui"
        private const val KEY_AUTO_LOG_TRADES = "auto_log_trades"
    }

    /**
     * Check if trading UI should be shown
     */
    fun shouldShowTradingUI(): Boolean {
        return prefs.getBoolean(KEY_SHOW_TRADING_UI, false)
    }

    /**
     * Set whether to show trading UI
     */
    fun setShowTradingUI(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_TRADING_UI, show).apply()
    }

    /**
     * Check if trades should be auto-logged
     */
    fun shouldAutoLogTrades(): Boolean {
        return prefs.getBoolean(KEY_AUTO_LOG_TRADES, true)
    }

    /**
     * Set whether to auto-log trades
     */
    fun setAutoLogTrades(autoLog: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LOG_TRADES, autoLog).apply()
    }
}