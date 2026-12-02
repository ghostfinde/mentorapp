package com.mticon.mentorapp.api.models


data class Signal(
    val id: Long,
    val ticket: Long,
    val symbol: String,          // e.g., "EURUSD"
    val type: String,            // "BUY", "SELL", etc.
    val price: Double,           // Entry price
    val tp: Double,              // Take profit
    val sl: Double,              // Stop loss
    val lots: Double,            // Trade size
    val comment: String,
    val created_at: String,
    val updated_at: String
) {
    fun getTradeType(): TradeType {
        return when (type.uppercase()) {
            "BUY" -> TradeType.BUY
            "SELL" -> TradeType.SELL
            else -> TradeType.UNKNOWN
        }
    }
}

enum class TradeType {
    BUY, SELL, UNKNOWN
}