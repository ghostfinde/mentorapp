package com.mticon.mentorapp.derivuseranalysis.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mticon.mentorapp.R
import com.mticon.mentorapp.derivuseranalysis.data.CandleRepository
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe
import com.mticon.mentorapp.derivuseranalysis.data.Watchlist
import com.mticon.mentorapp.derivuseranalysis.engine.PriceActionEngine
import com.mticon.mentorapp.derivuseranalysis.engine.SetupQuality
import com.mticon.mentorapp.derivuseranalysis.engine.TradeLevelCalculator
import com.mticon.mentorapp.derivuseranalysis.ui.DerivAnalysisActivity
import com.mticon.mentorapp.utils.NotificationPrefs
import java.util.concurrent.TimeUnit

/**
 * Background alerts when a watchlisted market forms a clean setup.
 * Runs the local engine on H1 every [intervalMinutes]; never places a trade.
 */
object SetupAlerts {

    private const val PREFS = "mentorapp_setup_alerts"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST = "last_alert_"
    private const val WORK = "setup_alerts"
    const val CHANNEL = "setup_alerts"

    fun intervalMinutes(context: Context): Long = 60L

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        val wm = WorkManager.getInstance(context)
        if (enabled) {
            val req = PeriodicWorkRequestBuilder<SetupAlertWorker>(intervalMinutes(context), TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(WORK)
        }
    }

    /** One alert per market per setup direction per 4 hours, so a slow-forming setup doesn't spam. */
    internal fun shouldAlert(context: Context, code: String, direction: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = KEY_LAST + code + direction
        val last = prefs.getLong(key, 0L)
        if (System.currentTimeMillis() - last < 4 * 60 * 60 * 1000L) return false
        prefs.edit().putLong(key, System.currentTimeMillis()).apply()
        return true
    }

    internal fun notify(context: Context, id: Int, title: String, body: String) {
        if (!NotificationPrefs.alertsEnabled(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.alert_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.alert_channel_desc) }
            )
        }
        val pi = PendingIntent.getActivity(
            context, id, Intent(context, DerivAnalysisActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}

class SetupAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!SetupAlerts.isEnabled(ctx)) return Result.success()
        val markets = Watchlist(ctx).entries()
        if (markets.isEmpty()) return Result.success()

        val repo = CandleRepository()
        try {
            markets.forEach { symbol ->
                runCatching {
                    val candles = repo.getCandles(symbol, Timeframe.H1).getOrThrow()
                    val analysis = PriceActionEngine.analyzeOrNull(candles, symbol, Timeframe.H1).getOrThrow()
                    val setup = TradeLevelCalculator.calculate(analysis) ?: return@runCatching
                    if (setup.quality == SetupQuality.POOR) return@runCatching
                    val dir = if (setup.isLong) "Long" else "Short"
                    if (!SetupAlerts.shouldAlert(ctx, symbol.code, dir)) return@runCatching
                    SetupAlerts.notify(
                        ctx,
                        symbol.code.hashCode(),
                        ctx.getString(R.string.alert_found, symbol.display, Timeframe.H1.label, dir),
                        "${setup.quality.label} · R:R %.1f".format(setup.riskReward)
                    )
                }
            }
        } finally {
            repo.close()
        }
        return Result.success()
    }
}
