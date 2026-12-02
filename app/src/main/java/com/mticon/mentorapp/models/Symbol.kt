package com.mticon.mentorapp.models

import com.google.gson.annotations.SerializedName

data class Symbol(
    @SerializedName("name") val name: String, // Changed from @SerializedName("symbol")
    @SerializedName("description") val description: String? = null,
    @SerializedName("min_lot") val minLot: Double = 0.01,
    @SerializedName("max_lot") val maxLot: Double = 100.0,
    var isSelected: Boolean = true,
    var lotSize: Double = 0.01,
    var trades: Int = 1
)

data class SymbolsResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("symbols") val symbols: List<Symbol>,
    @SerializedName("error") val error: String? = null
)

/**
 * Data class to hold symbol preferences
 */
data class SymbolPreferences(
    val useAllSymbols: Boolean,
    val selectedSymbols: Set<String>,
    val defaultLotSize: Double, // Deprecated, kept for compatibility
    val symbolLotSizes: Map<String, Double>,
    val symbolTrades: Map<String, Int>
)