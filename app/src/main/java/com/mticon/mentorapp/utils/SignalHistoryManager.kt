package com.mticon.mentorapp.utils

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mticon.mentorapp.api.models.Signal
import java.text.SimpleDateFormat
import java.util.*

/**
 * Manages signal history storage and retrieval
 */
class SignalHistoryManager(private val context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(
        "signal_history",
        Context.MODE_PRIVATE
    )

    private val gson = Gson()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    companion object {
        private const val KEY_SIGNALS = "signals_list"
        private const val MAX_SIGNALS = 100 // Keep last 100 signals
    }

    data class SignalHistory(
        val id: Long,
        val symbol: String,
        val type: String,
        val price: Double,
        val tp: Double,
        val sl: Double,
        val lots: Double,
        val comment: String?,
        val timestamp: Long,
        val formattedTime: String
    )

    /**
     * Save a new signal to history
     */
    fun saveSignal(signal: Signal) {
        val signals = getAllSignals().toMutableList()

        // Create signal history entry
        val signalHistory = SignalHistory(
            id = signal.id,
            symbol = signal.symbol,
            type = signal.type,
            price = signal.price,
            tp = signal.tp,
            sl = signal.sl,
            lots = signal.lots,
            comment = signal.comment,
            timestamp = System.currentTimeMillis(),
            formattedTime = dateFormat.format(Date())
        )

        // Add to beginning of list
        signals.add(0, signalHistory)

        // Keep only MAX_SIGNALS
        if (signals.size > MAX_SIGNALS) {
            signals.subList(MAX_SIGNALS, signals.size).clear()
        }

        // Save to preferences
        val json = gson.toJson(signals)
        prefs.edit().putString(KEY_SIGNALS, json).apply()
    }

    /**
     * Get all signals from history
     */
    fun getAllSignals(): List<SignalHistory> {
        val json = prefs.getString(KEY_SIGNALS, null) ?: return emptyList()

        return try {
            val type = object : TypeToken<List<SignalHistory>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Get signals for a specific symbol
     */
    fun getSignalsForSymbol(symbol: String): List<SignalHistory> {
        return getAllSignals().filter { it.symbol == symbol }
    }

    /**
     * Get signals from today
     */
    fun getTodaySignals(): List<SignalHistory> {
        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        return getAllSignals().filter { it.timestamp >= todayStart }
    }

    /**
     * Clear all signal history
     */
    fun clearHistory() {
        prefs.edit().remove(KEY_SIGNALS).apply()
    }

    /**
     * Get signal count
     */
    fun getSignalCount(): Int {
        return getAllSignals().size
    }
}