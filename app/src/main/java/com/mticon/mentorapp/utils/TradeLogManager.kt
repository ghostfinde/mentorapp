package com.mticon.mentorapp.utils

import android.content.Context
import android.content.Intent
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import android.util.Log
import java.text.SimpleDateFormat
import java.util.*

object TradeLogManager {
    const val ACTION_NEW_LOG = "com.mticon.mentorapp.NEW_LOG"
    const val EXTRA_LOG_MESSAGE = "log_message"
    const val EXTRA_LOG_TYPE = "log_type"
    const val EXTRA_TIMESTAMP = "timestamp"

    enum class LogType {
        INFO, SUCCESS, WARNING, ERROR
    }

    private const val PREFS_NAME = "TradeLogs"
    private const val KEY_LOGS = "logs"

    private fun getTimestamp(): String {
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
    }

    private fun sendBroadcast(context: Context, message: String, type: LogType, timestamp: String) {
        val intent = Intent(ACTION_NEW_LOG).apply {
            putExtra(EXTRA_LOG_MESSAGE, message)
            putExtra(EXTRA_LOG_TYPE, type.name)
            putExtra(EXTRA_TIMESTAMP, timestamp)
        }
        LocalBroadcastManager.getInstance(context).sendBroadcast(intent)
        Log.d("TradeLogManager", "Broadcast sent: type=$type, message=$message, timestamp=$timestamp")
    }

    private fun saveLog(context: Context, message: String, type: LogType, timestamp: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingLogs = prefs.getStringSet(KEY_LOGS, mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        existingLogs.add("$timestamp|$type|$message")
        prefs.edit().putStringSet(KEY_LOGS, existingLogs).apply()
        Log.d("TradeLogManager", "Log saved: $timestamp|$type|$message")
    }

    fun getSavedLogs(context: Context): List<Triple<String, LogType, String>> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val logs = prefs.getStringSet(KEY_LOGS, emptySet())?.mapNotNull {
            val parts = it.split("|", limit = 3)
            if (parts.size == 3) {
                try {
                    Triple(parts[0], LogType.valueOf(parts[1]), parts[2])
                } catch (e: Exception) {
                    null
                }
            } else {
                null
            }
        }?.sortedBy { it.first } ?: emptyList()
        Log.d("TradeLogManager", "Retrieved ${logs.size} saved logs")
        return logs
    }

    fun clearLogs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_LOGS).apply()
        Log.d("TradeLogManager", "Cleared all saved logs")
    }

    fun info(context: Context, message: String) {
        val timestamp = getTimestamp()
        sendBroadcast(context, message, LogType.INFO, timestamp)
        saveLog(context, message, LogType.INFO, timestamp)
    }

    fun success(context: Context, message: String) {
        val timestamp = getTimestamp()
        sendBroadcast(context, message, LogType.SUCCESS, timestamp)
        saveLog(context, message, LogType.SUCCESS, timestamp)
    }

    fun warning(context: Context, message: String) {
        val timestamp = getTimestamp()
        sendBroadcast(context, message, LogType.WARNING, timestamp)
        saveLog(context, message, LogType.WARNING, timestamp)
    }

    fun error(context: Context, message: String) {
        val timestamp = getTimestamp()
        sendBroadcast(context, message, LogType.ERROR, timestamp)
        saveLog(context, message, LogType.ERROR, timestamp)
    }
}