package com.mticon.mentorapp.derivuseranalysis.data

/**
 * A tradeable market on Deriv.
 *
 * [code] is the Deriv underlying symbol, e.g. "frxEURUSD" or "R_75".
 * [pipSize] is the value of one pip, used to express distances in the
 * narration ("resistance 12 pips above") rather than raw decimals.
 * [decimals] is how many places to show when formatting a price.
 */
data class DerivSymbol(
    val code: String,
    val display: String,
    val category: MarketCategory,
    val pipSize: Double,
    val decimals: Int
)

enum class MarketCategory(val label: String) {
    FOREX_MAJOR("Major pairs"),
    FOREX_MINOR("Minor pairs"),
    COMMODITY("Metals and commodities"),
    SYNTHETIC_VOLATILITY("Volatility indices"),
    SYNTHETIC_BOOM_CRASH("Boom and crash"),
    SYNTHETIC_STEP("Step index")
}

/**
 * Hardcoded starter table.
 *
 * IMPORTANT: this is a convenience list, not the source of truth. Deriv's
 * live symbol set varies by landing company and by the user's region.
 * Before shipping, call {"active_symbols":"brief","product_type":"basic"}
 * once and reconcile — any symbol here that Deriv does not return will fail
 * at request time with an InvalidSymbol error.
 */
object DerivSymbols {

    val EURUSD = DerivSymbol("frxEURUSD", "EUR/USD", MarketCategory.FOREX_MAJOR, 0.0001, 5)
    val GBPUSD = DerivSymbol("frxGBPUSD", "GBP/USD", MarketCategory.FOREX_MAJOR, 0.0001, 5)
    val USDJPY = DerivSymbol("frxUSDJPY", "USD/JPY", MarketCategory.FOREX_MAJOR, 0.01, 3)
    val USDCAD = DerivSymbol("frxUSDCAD", "USD/CAD", MarketCategory.FOREX_MAJOR, 0.0001, 5)
    val USDCHF = DerivSymbol("frxUSDCHF", "USD/CHF", MarketCategory.FOREX_MAJOR, 0.0001, 5)
    val AUDUSD = DerivSymbol("frxAUDUSD", "AUD/USD", MarketCategory.FOREX_MAJOR, 0.0001, 5)
    val NZDUSD = DerivSymbol("frxNZDUSD", "NZD/USD", MarketCategory.FOREX_MAJOR, 0.0001, 5)

    val EURGBP = DerivSymbol("frxEURGBP", "EUR/GBP", MarketCategory.FOREX_MINOR, 0.0001, 5)
    val EURJPY = DerivSymbol("frxEURJPY", "EUR/JPY", MarketCategory.FOREX_MINOR, 0.01, 3)
    val GBPJPY = DerivSymbol("frxGBPJPY", "GBP/JPY", MarketCategory.FOREX_MINOR, 0.01, 3)
    val AUDJPY = DerivSymbol("frxAUDJPY", "AUD/JPY", MarketCategory.FOREX_MINOR, 0.01, 3)

    // Deriv quotes metals against USD under the commodities submarket.
    // Gold in particular is heavily traded by SA retail — it belongs near the
    // top of the picker, not buried after the synthetics.
    val XAUUSD = DerivSymbol("frxXAUUSD", "Gold / USD", MarketCategory.COMMODITY, 0.01, 2)
    val XAGUSD = DerivSymbol("frxXAGUSD", "Silver / USD", MarketCategory.COMMODITY, 0.001, 3)
    val XPTUSD = DerivSymbol("frxXPTUSD", "Platinum / USD", MarketCategory.COMMODITY, 0.01, 2)
    val XPDUSD = DerivSymbol("frxXPDUSD", "Palladium / USD", MarketCategory.COMMODITY, 0.01, 2)

    val V10 = DerivSymbol("R_10", "Volatility 10", MarketCategory.SYNTHETIC_VOLATILITY, 0.001, 3)
    val V25 = DerivSymbol("R_25", "Volatility 25", MarketCategory.SYNTHETIC_VOLATILITY, 0.001, 3)
    val V50 = DerivSymbol("R_50", "Volatility 50", MarketCategory.SYNTHETIC_VOLATILITY, 0.0001, 4)
    val V75 = DerivSymbol("R_75", "Volatility 75", MarketCategory.SYNTHETIC_VOLATILITY, 0.0001, 4)
    val V100 = DerivSymbol("R_100", "Volatility 100", MarketCategory.SYNTHETIC_VOLATILITY, 0.01, 2)

    val BOOM500 = DerivSymbol("BOOM500", "Boom 500", MarketCategory.SYNTHETIC_BOOM_CRASH, 0.0001, 4)
    val BOOM1000 = DerivSymbol("BOOM1000", "Boom 1000", MarketCategory.SYNTHETIC_BOOM_CRASH, 0.0001, 4)
    val CRASH500 = DerivSymbol("CRASH500", "Crash 500", MarketCategory.SYNTHETIC_BOOM_CRASH, 0.0001, 4)
    val CRASH1000 = DerivSymbol("CRASH1000", "Crash 1000", MarketCategory.SYNTHETIC_BOOM_CRASH, 0.0001, 4)

    val STEP = DerivSymbol("stpRNG", "Step index", MarketCategory.SYNTHETIC_STEP, 0.1, 1)

    val ALL: List<DerivSymbol> = listOf(
        EURUSD, GBPUSD, USDJPY, USDCAD, USDCHF, AUDUSD, NZDUSD,
        EURGBP, EURJPY, GBPJPY, AUDJPY,
        XAUUSD, XAGUSD, XPTUSD, XPDUSD,
        V10, V25, V50, V75, V100,
        BOOM500, BOOM1000, CRASH500, CRASH1000,
        STEP
    )

    /** Grouped for a sectioned picker list. */
    val BY_CATEGORY: Map<MarketCategory, List<DerivSymbol>> = ALL.groupBy { it.category }

    fun byCode(code: String): DerivSymbol? = ALL.firstOrNull { it.code == code }

    /** Formats a price using the symbol's decimal precision. */
    fun format(symbol: DerivSymbol, price: Double): String =
        String.format("%.${symbol.decimals}f", price)

    /** Converts a raw price distance into whole pips for narration. */
    fun toPips(symbol: DerivSymbol, priceDistance: Double): Int =
        Math.round(priceDistance / symbol.pipSize).toInt()
}