package com.mticon.mentorapp.utils

import android.util.Log
import java.text.SimpleDateFormat
import java.util.*

/**
 * Timezone Debug Utility
 * Use this to diagnose timestamp parsing issues
 */
object TimezoneDebugger {
    private const val TAG = "TimezoneDebugger"

    /**
     * Debug a timestamp to understand what's happening
     */
    fun debugTimestamp(timestamp: String) {
        Log.d(TAG, "========================================")
        Log.d(TAG, "DEBUG TIMESTAMP: $timestamp")
        Log.d(TAG, "========================================")

        // Show current system time info
        val now = System.currentTimeMillis()
        val nowDate = Date(now)
        Log.d(TAG, "Current System Time: $nowDate")
        Log.d(TAG, "Current Millis: $now")
        Log.d(TAG, "Device Timezone: ${TimeZone.getDefault().id}")
        Log.d(TAG, "Device Timezone Offset: ${TimeZone.getDefault().rawOffset / (1000 * 60 * 60)} hours")

        // Try parsing with different timezones
        val formats = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )

        val timezones = listOf(
            TimeZone.getTimeZone("UTC"),
            TimeZone.getTimeZone("Africa/Johannesburg"),
            TimeZone.getDefault()
        )

        for (formatPattern in formats) {
            for (tz in timezones) {
                try {
                    val sdf = SimpleDateFormat(formatPattern, Locale.getDefault())
                    sdf.timeZone = tz
                    val parsedDate = sdf.parse(timestamp)

                    if (parsedDate != null) {
                        val diff = now - parsedDate.time
                        val minutes = diff / (1000 * 60)
                        val hours = diff / (1000 * 60 * 60)

                        Log.d(TAG, "---")
                        Log.d(TAG, "Format: $formatPattern | Timezone: ${tz.id}")
                        Log.d(TAG, "Parsed: $parsedDate (${parsedDate.time}ms)")
                        Log.d(TAG, "Difference: ${minutes} minutes (${hours} hours)")
                        Log.d(TAG, "Success: ✓")
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "Format: $formatPattern | Timezone: ${tz.id} - FAILED: ${e.message}")
                }
            }
        }

        Log.d(TAG, "========================================")
    }

    /**
     * Get the correct timezone for South Africa
     */
    fun getSouthAfricanTimezone(): TimeZone {
        return TimeZone.getTimeZone("Africa/Johannesburg") // UTC+2
    }

    /**
     * Parse a UTC timestamp and convert to South African time
     */
    fun parseUTCTimestamp(timestamp: String): Date? {
        val formats = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )

        for (formatPattern in formats) {
            try {
                val sdf = SimpleDateFormat(formatPattern, Locale.getDefault())
                sdf.timeZone = TimeZone.getTimeZone("UTC") // Parse as UTC
                return sdf.parse(timestamp)
            } catch (e: Exception) {
                continue
            }
        }

        return null
    }

    /**
     * Format a date in South African timezone
     */
    fun formatInSouthAfricanTime(date: Date): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        sdf.timeZone = getSouthAfricanTimezone()
        return sdf.format(date)
    }

    /**
     * Get time ago string (South Africa aware)
     */
    fun getTimeAgo(timestamp: String): String {
        val date = parseUTCTimestamp(timestamp) ?: return timestamp

        val now = System.currentTimeMillis()
        val diff = now - date.time

        if (diff < 0) {
            Log.w(TAG, "Negative time difference! Server time is in the future")
            return "Just now"
        }

        val seconds = diff / 1000
        val minutes = seconds / 60
        val hours = minutes / 60
        val days = hours / 24

        return when {
            seconds < 30 -> "Just now"
            seconds < 60 -> "${seconds}s ago"
            minutes < 2 -> "1 min ago"
            minutes < 60 -> "${minutes} mins ago"
            hours < 2 -> "1 hour ago"
            hours < 24 -> "${hours} hours ago"
            days < 2 -> "1 day ago"
            else -> "${days} days ago"
        }
    }
}