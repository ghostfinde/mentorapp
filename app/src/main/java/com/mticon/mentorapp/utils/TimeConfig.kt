package com.mticon.mentorapp.utils

import android.content.Context
import android.content.SharedPreferences

/**
 * Time Configuration Manager
 * Manages timezone offset corrections for server timestamp mismatches
 *
 * Use this if your server sends timestamps in a different timezone
 * than your app expects.
 */
object TimeConfig {
    private const val PREFS_NAME = "TimeConfig"
    private const val KEY_HOUR_OFFSET = "hour_offset"

    /**
     * Default offset in hours to add to server timestamps
     * Positive = add hours, Negative = subtract hours
     *
     * Examples:
     * - If server is 7 hours behind: offset = 7
     * - If server is 2 hours ahead: offset = -2
     * - If server is correct: offset = 0
     */
    private const val DEFAULT_HOUR_OFFSET = 7 // South Africa correction

    private lateinit var prefs: SharedPreferences

    /**
     * Initialize the time config (call from Application or MainActivity)
     */
    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Get the current hour offset setting
     */
    fun getHourOffset(): Int {
        return if (::prefs.isInitialized) {
            prefs.getInt(KEY_HOUR_OFFSET, DEFAULT_HOUR_OFFSET)
        } else {
            DEFAULT_HOUR_OFFSET
        }
    }

    /**
     * Set a custom hour offset
     * Use this if you need to adjust the timezone correction
     */
    fun setHourOffset(hours: Int) {
        if (::prefs.isInitialized) {
            prefs.edit().putInt(KEY_HOUR_OFFSET, hours).apply()
        }
    }

    /**
     * Reset to default offset
     */
    fun resetToDefault() {
        setHourOffset(DEFAULT_HOUR_OFFSET)
    }

    /**
     * Disable timezone correction (set offset to 0)
     */
    fun disableCorrection() {
        setHourOffset(0)
    }

    /**
     * Check if correction is enabled
     */
    fun isCorrectionEnabled(): Boolean {
        return getHourOffset() != 0
    }

    /**
     * Apply the offset to a timestamp in milliseconds
     */
    fun applyOffset(timestampMillis: Long): Long {
        val offset = getHourOffset()
        val HOUR_IN_MS = 60 * 60 * 1000L
        return timestampMillis + (offset * HOUR_IN_MS)
    }

    /**
     * Get a human-readable description of current offset
     */
    fun getOffsetDescription(): String {
        val offset = getHourOffset()
        return when {
            offset == 0 -> "No timezone correction"
            offset > 0 -> "Adding $offset hour${if (offset != 1) "s" else ""} to server time"
            else -> "Subtracting ${-offset} hour${if (offset != -1) "s" else ""} from server time"
        }
    }
}