package com.mticon.mentorapp.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mticon.mentorapp.models.Symbol
import com.mticon.mentorapp.models.SymbolPreferences
import com.mticon.mentorapp.api.models.Signal

/**
 * Manager class to handle symbol preferences persistence
 */
class SymbolsManager(private val context: Context) {
    private val TAG = "SymbolsManager"
    private val PREFS_NAME = "symbol_preferences"
    private val SELECTED_SYMBOLS_KEY = "selected_symbols"
    private val SYMBOL_LOT_SIZES_KEY = "symbol_lot_sizes"
    private val SYMBOL_TRADES_KEY = "symbol_trades"
    private val USE_ALL_SYMBOLS_KEY = "use_all_symbols"

    private val sharedPreferences: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    /**
     * Save whether to use all symbols or filter
     */
    fun saveUseAllSymbols(useAllSymbols: Boolean) {
        Log.d(TAG, "Saving useAllSymbols: $useAllSymbols")
        sharedPreferences.edit().putBoolean(USE_ALL_SYMBOLS_KEY, useAllSymbols).apply()
    }

    /**
     * Get whether to use all symbols or filter
     */
    fun getUseAllSymbols(): Boolean {
        val useAllSymbols = sharedPreferences.getBoolean(USE_ALL_SYMBOLS_KEY, true)
        Log.d(TAG, "Retrieved useAllSymbols: $useAllSymbols")
        return useAllSymbols
    }

    /**
     * Save selected symbols to preferences
     */
    fun saveSelectedSymbols(symbols: Set<String>) {
        Log.d(TAG, "Saving ${symbols.size} selected symbols")
        val json = gson.toJson(symbols)
        sharedPreferences.edit().putString(SELECTED_SYMBOLS_KEY, json).apply()
    }

    /**
     * Get selected symbols from preferences
     */
    fun getSelectedSymbols(): Set<String> {
        val json = sharedPreferences.getString(SELECTED_SYMBOLS_KEY, null)
        if (json.isNullOrEmpty()) {
            return emptySet()
        }

        val type = object : TypeToken<Set<String>>() {}.type
        val symbols: Set<String> = try {
            gson.fromJson(json, type)
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing selected symbols: ${e.message}")
            emptySet()
        }
        Log.d(TAG, "Retrieved ${symbols.size} selected symbols")
        return symbols
    }

    /**
     * Save symbol-specific lot sizes to preferences
     */
    fun saveSymbolLotSizes(lotSizes: Map<String, Double>) {
        Log.d(TAG, "Saving lot sizes for ${lotSizes.size} symbols")
        val json = gson.toJson(lotSizes)
        sharedPreferences.edit().putString(SYMBOL_LOT_SIZES_KEY, json).apply()
    }

    /**
     * Get symbol-specific lot sizes from preferences
     */
    fun getSymbolLotSizes(): Map<String, Double> {
        val json = sharedPreferences.getString(SYMBOL_LOT_SIZES_KEY, null)
        if (json.isNullOrEmpty()) {
            return emptyMap()
        }

        val type = object : TypeToken<Map<String, Double>>() {}.type
        val lotSizes: Map<String, Double> = try {
            gson.fromJson(json, type)
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing symbol lot sizes: ${e.message}")
            emptyMap()
        }
        Log.d(TAG, "Retrieved lot sizes for ${lotSizes.size} symbols")
        return lotSizes
    }

    /**
     * Save symbol-specific trades to preferences
     */
    fun saveSymbolTrades(trades: Map<String, Int>) {
        Log.d(TAG, "Saving trades for ${trades.size} symbols")
        val json = gson.toJson(trades)
        sharedPreferences.edit().putString(SYMBOL_TRADES_KEY, json).apply()
    }

    /**
     * Get symbol-specific trades from preferences
     */
    fun getSymbolTrades(): Map<String, Int> {
        val json = sharedPreferences.getString(SYMBOL_TRADES_KEY, null)
        if (json.isNullOrEmpty()) {
            return emptyMap()
        }

        val type = object : TypeToken<Map<String, Int>>() {}.type
        val trades: Map<String, Int> = try {
            gson.fromJson(json, type)
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing symbol trades: ${e.message}")
            emptyMap()
        }
        Log.d(TAG, "Retrieved trades for ${trades.size} symbols")
        return trades
    }

    /**
     * Get lot size for a specific symbol
     */
    fun getLotSizeForSymbol(symbol: String, apiSymbol: Symbol? = null, signal: Signal? = null): Double? {
        if (getUseAllSymbols() && apiSymbol != null) {
            if (signal != null) {
                Log.d(TAG, "Using signal lotSize: ${signal.lots} for symbol: $symbol")
                return signal.lots
            }
            Log.d(TAG, "No signal for symbol: $symbol, returning null")
            return null
        }
        val symbolLotSizes = getSymbolLotSizes()
        val lotSize = symbolLotSizes[symbol]
        if (lotSize != null) {
            Log.d(TAG, "Using stored lotSize: $lotSize for symbol: $symbol")
            return lotSize
        }
        Log.d(TAG, "No stored lot size for symbol: $symbol, returning null")
        return null
    }

    /**
     * Get number of trades for a specific symbol
     */
    fun getTradesForSymbol(symbol: String, apiSymbol: Symbol? = null, signal: Signal? = null): Int {
        if (getUseAllSymbols() && apiSymbol != null) {
            Log.d(TAG, "Using default trades (1) for symbol: $symbol due to useAllSymbols")
            return 1 // Default to 1 trade when using signals
        }
        val symbolTrades = getSymbolTrades()
        val trades = symbolTrades[symbol]
        if (trades != null) {
            Log.d(TAG, "Using stored trades: $trades for symbol: $symbol")
            return trades
        }
        Log.d(TAG, "No stored trades for symbol: $symbol, returning default (1)")
        return 1
    }

    /**
     * Save all symbol preferences
     */
    fun saveSymbolPreferences(preferences: SymbolPreferences) {
        saveUseAllSymbols(preferences.useAllSymbols)
        saveSelectedSymbols(preferences.selectedSymbols)
        saveSymbolLotSizes(preferences.symbolLotSizes)
        saveSymbolTrades(preferences.symbolTrades)
        Log.d(TAG, "Saved symbol preferences: useAllSymbols=${preferences.useAllSymbols}, ${preferences.selectedSymbols.size} symbols, ${preferences.symbolLotSizes.size} symbol-specific lot sizes, ${preferences.symbolTrades.size} symbol-specific trades")
    }

    /**
     * Get all symbol preferences
     */
    fun getSymbolPreferences(): SymbolPreferences {
        return SymbolPreferences(
            useAllSymbols = getUseAllSymbols(),
            selectedSymbols = getSelectedSymbols(),
            defaultLotSize = 0.0, // Deprecated, set to 0.0
            symbolLotSizes = getSymbolLotSizes(),
            symbolTrades = getSymbolTrades()
        )
    }

    /**
     * Check if a symbol is selected
     */
    fun isSymbolSelected(symbol: String): Boolean {
        if (getUseAllSymbols()) {
            return true
        }
        val selectedSymbols = getSelectedSymbols()
        return selectedSymbols.contains(symbol)
    }

    /**
     * Clear all preferences
     */
    fun clearPreferences() {
        sharedPreferences.edit().clear().apply()
        Log.d(TAG, "Cleared all symbol preferences")
    }
}