package com.mticon.mentorapp.ai

import android.content.Context
import com.mticon.mentorapp.tenant.TenantRepository

/**
 * The eight built-in scanner strategies.
 *
 * The prompts live on the server (per mentor, editable in the dashboard); the
 * app only sends the strategy [key]. The output JSON is the same for every
 * strategy, so the result screen, history and execution never change.
 */
enum class TradingStrategy(
    val displayName: String,
    val emoji: String,
    val tagline: String
) {
    PRICE_ACTION("Price Action", "🎯", "Swing levels + candle signals"),
    SCALPING("Scalping", "⚡", "Fast entries on lower timeframes"),
    SWING("Swing Trading", "🌊", "Multi-day moves at key levels"),
    BREAKOUT("Breakout", "🚀", "Range breaks with momentum"),
    TREND_FOLLOWING("Trend Following", "📈", "Ride the dominant trend"),
    SUPPORT_RESISTANCE("Support & Resistance", "🧱", "Bounces and rejections at levels"),
    SMART_MONEY("Smart Money (ICT)", "🏦", "Order blocks, FVGs, liquidity"),
    SUPPLY_DEMAND("Supply & Demand", "⚖️", "Fresh zones and imbalances");

    /** The key the server's prompt table uses, e.g. "smart_money". */
    val key: String get() = name.lowercase()

    fun toOption(): ScanStrategy = ScanStrategy(key, displayName, emoji, tagline)

    companion object {
        /** Safe lookup by stored enum name or key; falls back to PRICE_ACTION. */
        fun fromName(name: String?): TradingStrategy =
            values().firstOrNull { it.name.equals(name, true) || it.key.equals(name, true) } ?: PRICE_ACTION
    }
}

/**
 * A strategy as the scanner shows it: either a built-in one or a custom
 * strategy the mentor wrote in the dashboard (unknown [key], own prompt server-side).
 */
data class ScanStrategy(
    val key: String,
    val displayName: String,
    val emoji: String,
    val tagline: String
) : java.io.Serializable {

    internal val nameForDisplay: String get() = when (displayName) {
        "Smart Money (ICT)" -> "Smart Money Concepts"
        "Support & Resistance" -> "Support and Resistance"
        "Supply & Demand" -> "Supply and Demand"
        else -> displayName
    }

    companion object {

        /** The mentor's enabled strategies, in their order; all built-ins when none are set. */
        fun available(context: Context): List<ScanStrategy> {
            val fromTenant = TenantRepository.current(context)?.strategies.orEmpty()
            if (fromTenant.isEmpty()) return TradingStrategy.values().map { it.toOption() }
            return fromTenant.map { opt ->
                val builtIn = TradingStrategy.values().firstOrNull { it.key == opt.key.lowercase() }
                ScanStrategy(
                    key = opt.key.lowercase(),
                    displayName = opt.name.ifBlank { builtIn?.displayName ?: opt.key },
                    emoji = opt.emoji.ifBlank { builtIn?.emoji ?: "📊" },
                    tagline = opt.tagline.ifBlank { builtIn?.tagline ?: "Your mentor's strategy" }
                )
            }
        }

        /** Finds [key] among the available strategies, else the first available one. */
        fun resolve(context: Context, key: String?): ScanStrategy {
            val list = available(context)
            return list.firstOrNull { it.key.equals(key, true) }
                ?: list.firstOrNull { TradingStrategy.fromName(key).key == it.key && key != null }
                ?: list.first()
        }
    }
}
