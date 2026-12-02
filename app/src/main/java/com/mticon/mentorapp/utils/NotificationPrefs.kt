package com.mticon.mentorapp.utils

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * The student's notification choices: which categories ring, and which symbols
 * are muted for signal notifications.
 */
object NotificationPrefs {

    private const val PREFS = "mentorapp_notification_prefs"
    private const val KEY_MUTED = "muted_symbols"
    private const val KEY_SIGNALS = "notify_signals"
    private const val KEY_ALERTS = "notify_alerts"
    private const val KEY_MESSAGES = "notify_messages"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun norm(symbol: String) = symbol.trim().uppercase()

    fun mutedSymbols(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_MUTED, emptySet())?.toSet() ?: emptySet()

    fun isMuted(context: Context, symbol: String): Boolean = mutedSymbols(context).contains(norm(symbol))

    fun mute(context: Context, symbol: String) {
        prefs(context).edit().putStringSet(KEY_MUTED, mutedSymbols(context) + norm(symbol)).apply()
    }

    fun unmute(context: Context, symbol: String) {
        prefs(context).edit().putStringSet(KEY_MUTED, mutedSymbols(context) - norm(symbol)).apply()
    }

    fun clearMuted(context: Context) {
        prefs(context).edit().remove(KEY_MUTED).apply()
    }

    fun signalsEnabled(context: Context) = prefs(context).getBoolean(KEY_SIGNALS, true)
    fun setSignalsEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_SIGNALS, on).apply()

    fun alertsEnabled(context: Context) = prefs(context).getBoolean(KEY_ALERTS, true)
    fun setAlertsEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_ALERTS, on).apply()

    fun messagesEnabled(context: Context) = prefs(context).getBoolean(KEY_MESSAGES, true)
    fun setMessagesEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_MESSAGES, on).apply()

    /** A signal notification rings only if signals are on and the symbol isn't muted. */
    fun shouldNotify(context: Context, symbol: String): Boolean =
        signalsEnabled(context) && !isMuted(context, symbol)
}

/**
 * Battery-optimisation help. Some manufacturers kill background work hard,
 * which delays signal and message notifications.
 */
object BackgroundDelivery {

    private const val PREFS = "mentorapp_background_prefs"
    private const val KEY_PROMPTED_AT = "prompted_at"
    private const val REPROMPT_MS = 14L * 24 * 60 * 60 * 1000

    private val AGGRESSIVE = setOf(
        "xiaomi", "redmi", "poco", "huawei", "honor", "oppo", "realme", "oneplus",
        "vivo", "iqoo", "samsung", "meizu", "asus", "tecno", "infinix", "itel"
    )

    fun manufacturerName(): String = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }

    fun isAggressiveOem(): Boolean = Build.MANUFACTURER.lowercase() in AGGRESSIVE

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Prompt only when restricted, and not more than once a fortnight. */
    fun shouldPrompt(context: Context): Boolean {
        if (isIgnoringBatteryOptimizations(context)) return false
        val last = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_PROMPTED_AT, 0L)
        return System.currentTimeMillis() - last > REPROMPT_MS
    }

    fun markPrompted(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_PROMPTED_AT, System.currentTimeMillis()).apply()
    }

    /**
     * Opens the best available battery screen: the vendor autostart page where
     * one is known, else this app's details page. Returns false if nothing opened.
     */
    @SuppressLint("BatteryLife")
    fun openSettings(context: Context): Boolean {
        val pkg = context.packageName
        val candidates = mutableListOf<Intent>()
        when (Build.MANUFACTURER.lowercase()) {
            "xiaomi", "redmi", "poco" -> candidates += Intent().setComponent(
                ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
            )
            "huawei", "honor" -> candidates += Intent().setComponent(
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
            )
            "oppo", "realme" -> candidates += Intent().setComponent(
                ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")
            )
            "vivo", "iqoo" -> candidates += Intent().setComponent(
                ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
            )
        }
        candidates += Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))
        candidates += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))

        for (intent in candidates) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }
}
