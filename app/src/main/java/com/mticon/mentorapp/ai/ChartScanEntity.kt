package com.mticon.mentorapp.ai

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * How a trade the scanner suggested actually turned out.
 *
 * Stored as a string rather than an ordinal so reordering or inserting a value
 * later cannot silently rewrite the history already on people's devices.
 */
enum class ScanOutcome(val stored: String, val label: String) {
    PENDING("pending", "Not marked"),
    WIN("win", "Win"),
    LOSS("loss", "Loss"),
    SKIPPED("skipped", "Skipped");

    companion object {
        fun from(stored: String?): ScanOutcome =
            entries.firstOrNull { it.stored == stored } ?: PENDING
    }
}

/**
 * One saved chart scan.
 *
 * Originally this kept only the read (trend, confidence, patterns, levels) and
 * threw away the actual setup, which meant history could show what the AI
 * thought but not what it told you to do — and there was no way to ask whether
 * it was right. The setup columns and [outcome] exist so the app can answer
 * "which strategy actually works for me", which is the whole point of keeping a
 * record.
 *
 * Every column added in v2 is nullable or defaulted, so rows written by the old
 * version stay valid and simply show as unknown.
 */
@Entity(tableName = "chart_scans")
data class ChartScanEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val trend: String,
    val confidence: Int,
    val patternsJson: String,   // stored as JSON array string e.g. '["Hammer","Doji"]'
    val support: String?,
    val resistance: String?,
    val bias: String,
    val timeframe: String,
    val timestamp: Long = System.currentTimeMillis(),

    // ── v2: the setup itself ──────────────────────────────────────────────
    /** Symbol the user scanned, e.g. "XAUUSDm". Null for pre-v2 rows. */
    val pair: String? = null,
    /** Display name of the TradingStrategy used, e.g. "Smart Money (ICT)". */
    val strategyUsed: String? = null,
    val entry: String? = null,
    val stopLoss: String? = null,
    val takeProfit: String? = null,
    val rrRatio: String? = null,
    /** The AI's one-line reason for the setup. */
    val strategyNote: String? = null,

    // ── v2: the journal ───────────────────────────────────────────────────
    /** See [ScanOutcome]. Defaults to pending so nothing is assumed about old rows. */
    val outcome: String = ScanOutcome.PENDING.stored,
    /** When the user marked the outcome — lets stats be windowed by date later. */
    val outcomeAt: Long? = null,
    /** Free-text note the user can attach when reviewing a scan. */
    val note: String? = null
) {
    val scanOutcome: ScanOutcome get() = ScanOutcome.from(outcome)

    /** True when the AI produced a tradeable setup rather than just a read. */
    val hasSetup: Boolean
        get() = !entry.isNullOrBlank() && !stopLoss.isNullOrBlank() && !takeProfit.isNullOrBlank()
}
