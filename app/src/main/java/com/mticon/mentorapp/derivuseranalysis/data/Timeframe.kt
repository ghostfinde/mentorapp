package com.mticon.mentorapp.derivuseranalysis.data

/**
 * Chart timeframes, mapped to Deriv's granularity parameter in seconds.
 *
 * Deriv accepts ONLY this fixed set of granularity values:
 * 60, 120, 180, 300, 600, 900, 1800, 3600, 7200, 14400, 28800, 86400.
 * There is no weekly or monthly granularity — do not add W1 or MN.
 */
enum class Timeframe(
    val granularitySeconds: Int,
    val label: String
) {
    M1(60, "1m"),
    M2(120, "2m"),
    M3(180, "3m"),
    M5(300, "5m"),
    M10(600, "10m"),
    M15(900, "15m"),
    M30(1800, "30m"),
    H1(3600, "1h"),
    H2(7200, "2h"),
    H4(14400, "4h"),
    H8(28800, "8h"),
    D1(86400, "1d");

    /** Milliseconds per bar, for cache TTL and next-close calculations. */
    val durationMillis: Long get() = granularitySeconds * 1000L

    /**
     * Timeframes exposed in the picker for the first release.
     * Kept deliberately short — lower timeframes need more candles for
     * reliable swing detection and burn more of the licence-limited history.
     */
    companion object {
        val DEFAULT_SET = listOf(M15, M30, H1, H4, D1)

        fun fromGranularity(seconds: Int): Timeframe? =
            entries.firstOrNull { it.granularitySeconds == seconds }
    }
}