package com.mticon.mentorapp.bot

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mticon.mentorapp.R
import com.mticon.mentorapp.ai.ScanApiClient
import com.mticon.mentorapp.ai.ScanResult
import com.mticon.mentorapp.bot.data.BotEvent
import com.mticon.mentorapp.bot.data.BotRepository
import com.mticon.mentorapp.bot.data.BotSession
import com.mticon.mentorapp.bot.data.BotState
import com.mticon.mentorapp.bot.ui.BotActivity
import com.mticon.mentorapp.derivuseranalysis.data.CandleRepository
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe
import com.mticon.mentorapp.execution.TradeExecutionRouter
import com.mticon.mentorapp.execution.TradeRequest
import com.mticon.mentorapp.journal.TradeJournal
import com.mticon.mentorapp.journal.TradeSource
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.utils.TradeLogManager
import java.util.concurrent.TimeUnit

/**
 * Schedules and runs the AI-Algo Bot's scans.
 *
 * Each run: draw the student's market from live Deriv candles, send it through
 * the same server scanner as a manual scan (one scan is charged by the
 * server), and if the read clears the student's confidence floor and daily
 * limit, place the order through the normal execution router.
 *
 * Runs are chained one-shot WorkManager jobs so the interval can be anything
 * from 15 minutes up and survives reboots.
 */
object BotScannerService {

    private const val TAG = "BotScanner"
    private const val WORK = "ai_algo_bot_scan"
    private const val PREFS = "mentorapp_bot_schedule"
    private const val KEY_NEXT = "next_run_at"
    private const val MAX_FAILURES = 3

    const val CHANNEL_TRADES = "bot_trades"
    const val CHANNEL_ALERTS = "bot_alerts"

    fun nextRunAt(context: Context): Long? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_NEXT, 0L).takeIf { it > 0L }

    /** Schedules the next scan [delayMinutes] from now (0 = as soon as possible). */
    fun schedule(context: Context, delayMinutes: Long) {
        val req = OneTimeWorkRequestBuilder<BotScanWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("manual" to (delayMinutes == 0L)))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_NEXT, System.currentTimeMillis() + delayMinutes * 60_000L).apply()
    }

    fun start(context: Context) = schedule(context, 0)

    fun scanNow(context: Context) = schedule(context, 0)

    fun stop(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_NEXT).apply()
    }

    fun timeframeOf(label: String): Timeframe = when (label.uppercase()) {
        "M1" -> Timeframe.M1
        "M5" -> Timeframe.M5
        "M15" -> Timeframe.M15
        "M30" -> Timeframe.M30
        "H4" -> Timeframe.H4
        "D1" -> Timeframe.D1
        else -> Timeframe.H1
    }

    /** What a scan concluded; shared by the background worker and the "test scan" button. */
    data class Decision(val result: ScanResult?, val wouldTrade: Boolean, val reason: String)

    /** Captures the chart and asks the server scanner. Charges one scan on success. */
    suspend fun scanOnce(context: Context, session: BotSession): ScanResult {
        val cfg = session.config
        val symbol = DerivSymbols.byCode(cfg.marketCode) ?: DerivSymbols.EURUSD
        val tf = timeframeOf(cfg.timeframe)
        val repo = CandleRepository()
        val candles = try {
            repo.getCandles(symbol, tf, count = 150, force = true).getOrThrow()
        } finally {
            repo.close()
        }
        val bmp = ChartSnapshot.render(candles, "${symbol.display}  ·  ${cfg.timeframe}", symbol.decimals)
        val b64 = ChartSnapshot.toBase64Jpeg(bmp)
        bmp.recycle()
        return ScanApiClient.analyze(context, b64, session.strategy, cfg.brokerSymbol, cfg.timeframe, source = "bot").result
    }

    fun decide(session: BotSession, result: ScanResult, tradesToday: Int): Decision {
        val cfg = session.config
        val direction = when (result.trend) {
            "BULLISH" -> "BUY"
            "BEARISH" -> "SELL"
            else -> null
        }
        return when {
            direction == null -> Decision(result, false, "No setup — market is ranging")
            result.confidence < cfg.minConfidence ->
                Decision(result, false, "Passed — ${result.confidence}% is below your ${cfg.minConfidence}% floor")
            result.stopLoss?.toDoubleOrNull() == null || result.takeProfit?.toDoubleOrNull() == null ->
                Decision(result, false, "Passed — the AI gave no clear stop and target")
            tradesToday >= cfg.maxTradesPerDay ->
                Decision(result, false, "Passed — daily limit of ${cfg.maxTradesPerDay} trades reached")
            else -> Decision(result, true, "$direction ${cfg.brokerSymbol} at ${result.confidence}% confidence")
        }
    }

    internal fun notify(context: Context, channel: String, id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(NotificationChannel(CHANNEL_TRADES, context.getString(R.string.bot_channel_trades), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.bot_channel_trades_desc) })
            nm?.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.bot_channel_alerts), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = context.getString(R.string.bot_channel_alerts_desc) })
        }
        val pi = PendingIntent.getActivity(
            context, id, Intent(context, BotActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSubText(ThemeManager.appName(context))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }

    /** One full bot cycle. Never throws. */
    suspend fun runCycle(context: Context) {
        val repo = BotRepository(context)
        val session = repo.currentSession() ?: return stop(context)
        val interval = session.config.intervalMinutes.toLong().coerceAtLeast(15)

        if (session.botState == BotState.PAUSED) {
            schedule(context, interval)
            return
        }

        val tradesToday = repo.tradesToday()
        if (tradesToday >= session.config.maxTradesPerDay) {
            repo.log(BotEvent(System.currentTimeMillis(), BotEvent.Kind.PASS, "Skipped scan", "Daily trade limit reached — no scan charged"))
            repo.recordScan("Daily limit reached · resumes tomorrow", traded = false, failed = false)
            schedule(context, interval)
            return
        }

        try {
            val result = scanOnce(context, session)
            val decision = decide(session, result, tradesToday)
            if (decision.wouldTrade) {
                val sent = placeTrade(context, session, result)
                repo.recordScan(if (sent) "Sent: ${decision.reason}" else "Order not sent: no MetaTrader login", traded = sent, failed = false)
                repo.log(BotEvent(System.currentTimeMillis(), if (sent) BotEvent.Kind.TRADE else BotEvent.Kind.FAIL,
                    "${result.trend} · ${result.confidence}%",
                    if (sent) "${decision.reason} · SL ${result.stopLoss} · TP ${result.takeProfit}" else "Add a MetaTrader login so the bot can trade"))
                notify(
                    context, CHANNEL_TRADES, 7100 + (System.currentTimeMillis() % 1000).toInt(),
                    if (sent) context.getString(R.string.bot_notif_trade_title, session.config.brokerSymbol, if (result.trend == "BULLISH") "BUY" else "SELL")
                    else context.getString(R.string.bot_notif_failed_title, session.config.brokerSymbol, if (result.trend == "BULLISH") "BUY" else "SELL"),
                    if (sent) "${"%.2f".format(session.config.lotSize)} lots at ${result.confidence}% · SL ${result.stopLoss} · TP ${result.takeProfit}"
                    else "No MetaTrader login is saved."
                )
            } else {
                repo.recordScan(decision.reason, traded = false, failed = false)
                repo.log(BotEvent(System.currentTimeMillis(), BotEvent.Kind.PASS, "${result.trend} · ${result.confidence}%", decision.reason))
            }
            schedule(context, interval)
        } catch (e: ScanApiClient.ScanError.NoBalance) {
            repo.log(BotEvent(System.currentTimeMillis(), BotEvent.Kind.FAIL, "Out of scans", "The bot stopped. Top up in the Scan Store."))
            repo.stopSession("Out of scans")
            stop(context)
            notify(context, CHANNEL_ALERTS, 7001, context.getString(R.string.bot_notif_no_credits_title), "Top up your scans to restart the bot.")
        } catch (e: Exception) {
            Log.w(TAG, "Bot scan failed: ${e.message}")
            val message = e.message ?: "Scan failed"
            repo.recordScan("Scan failed: $message", traded = false, failed = true)
            repo.log(BotEvent(System.currentTimeMillis(), BotEvent.Kind.FAIL, "Scan failed", "$message · not charged"))
            val failures = (repo.currentSession()?.consecutiveFailures ?: 0)
            if (failures >= MAX_FAILURES || e is ScanApiClient.ScanError.MentorKeyInvalid) {
                val reason = context.getString(R.string.bot_stopped_failures, failures, message)
                repo.stopSession(reason)
                stop(context)
                notify(context, CHANNEL_ALERTS, 7002, context.getString(R.string.bot_notif_stopped_title), reason)
            } else {
                schedule(context, interval)
            }
        }
    }

    private fun placeTrade(context: Context, session: BotSession, r: ScanResult): Boolean {
        val type = if (r.trend == "BULLISH") "BUY" else "SELL"
        val entry = r.entry?.toDoubleOrNull() ?: 0.0
        val sl = r.stopLoss?.toDoubleOrNull() ?: 0.0
        val tp = r.takeProfit?.toDoubleOrNull() ?: 0.0
        val request = TradeRequest(
            symbol = session.config.brokerSymbol,
            tradeType = type,
            entryPrice = 0.0, // the bot trades at market; the AI's entry is a reference
            takeProfit = tp,
            stopLoss = sl,
            lotSize = session.config.lotSize,
            signalId = -System.currentTimeMillis(),
            comment = "AI Bot",
            trades = 1,
            isAiScanner = true
        )
        val routed = TradeExecutionRouter.route(context, request, fromBackground = true)
        if (routed) {
            TradeJournal.recordBatch(context, request.symbol, type, request.lotSize, 1, TradeSource.BOT, entry, sl, tp,
                "${session.strategy.displayName} · ${r.confidence}%")
            TradeLogManager.success(context, "AI Bot sent $type ${request.symbol}")
        }
        return routed
    }
}

class BotScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        BotScannerService.runCycle(applicationContext)
        return Result.success()
    }
}
