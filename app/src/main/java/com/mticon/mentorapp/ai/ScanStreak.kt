package com.mticon.mentorapp.ai

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Consecutive days with at least one scan, from the history table's distinct
 * "yyyy-MM-dd" days (newest first).
 */
object ScanStreak {

    data class Streak(val days: Int, val scannedToday: Boolean) {
        val isActive: Boolean get() = days > 0
        /** The streak is alive but needs a scan today to continue. */
        val atRisk: Boolean get() = isActive && !scannedToday
    }

    fun calculate(scanDays: List<String>): Streak {
        if (scanDays.isEmpty()) return Streak(0, false)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val set = scanDays.toSet()
        val cal = Calendar.getInstance()
        val today = fmt.format(cal.time)
        val scannedToday = set.contains(today)
        if (!scannedToday) cal.add(Calendar.DAY_OF_YEAR, -1)
        var days = 0
        while (set.contains(fmt.format(cal.time))) {
            days++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return Streak(days, scannedToday)
    }
}
