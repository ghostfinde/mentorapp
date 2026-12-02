package com.mticon.mentorapp.ai

/**
 * Quick-pick suggestions and lot-size heuristics for the symbol picker.
 *
 * The user can type ANY broker symbol (XAUUSDm, EURUSD.r, BTCUSD#, etc.) —
 * the AI handles symbol normalization. This object only provides:
 *   1. SUGGESTIONS — common base symbols shown as tappable chips
 *   2. lotPresetsFor() — sensible default lot sizes per asset class,
 *      used as quick-pick chips on the Execute screen.
 */
object TradingPairs {

    /** Common broker base symbols shown as quick-pick chips. User can type anything. */
    val SUGGESTIONS = listOf(
        // Major Forex
        "EURUSD", "GBPUSD", "USDJPY", "USDCHF", "AUDUSD", "NZDUSD", "USDCAD",

        // Cross
        "EURGBP", "EURJPY", "GBPJPY", "AUDJPY", "EURAUD",

        // Metals
        "XAUUSD", "XAGUSD",

        // Indices
        "US30", "NAS100", "SPX500", "GER40", "UK100",

        // Crypto
        "BTCUSD", "ETHUSD", "SOLUSD",

        // Oil
        "USOIL", "UKOIL"
    )

    /**
     * Sensible lot-size presets keyed off symbol heuristics.
     * Matches whatever the user typed — works for suffixed broker symbols too
     * (e.g. "XAUUSDm" still maps to gold presets because we substring-match).
     */
    fun lotPresetsFor(symbol: String): List<Double> {
        val s = symbol.uppercase().trim()

        return when {
            s.isBlank() || s == "AUTO" ->
                listOf(0.01, 0.05, 0.10, 0.50, 1.00)

            // Metals
            s.contains("XAU") || s.contains("GOLD") ||
                    s.contains("XAG") || s.contains("SILVER") ->
                listOf(0.01, 0.05, 0.10, 0.50, 1.00)

            // Crypto
            s.contains("BTC") || s.contains("ETH") ||
                    s.contains("SOL") || s.contains("XRP") ||
                    s.contains("DOGE") || s.contains("LTC") ->
                listOf(0.01, 0.05, 0.10, 0.25, 0.50)

            // Indices
            s.contains("US30")  || s.contains("NAS")   ||
                    s.contains("SPX")   || s.contains("GER")   ||
                    s.contains("UK100") || s.contains("DAX")   ||
                    s.contains("DOW")   || s.contains("NDX")   ||
                    s.contains("SP500") || s.contains("FTSE") ->
                listOf(0.10, 0.50, 1.00, 2.00, 5.00)

            // Oil / commodities
            s.contains("OIL")  || s.contains("WTI")  ||
                    s.contains("BRENT") ->
                listOf(0.10, 0.50, 1.00, 2.00, 5.00)

            // Default — forex pairs and anything else
            else ->
                listOf(0.01, 0.10, 0.50, 1.00, 2.00)
        }
    }

    /** Returns a sensible default lot size for the first chip on the Execute screen. */
    fun defaultLotFor(symbol: String): Double = lotPresetsFor(symbol).first()
}