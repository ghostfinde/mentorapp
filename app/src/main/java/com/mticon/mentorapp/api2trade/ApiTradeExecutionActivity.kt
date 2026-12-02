package com.mticon.mentorapp.api2trade

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.R
import com.mticon.mentorapp.execution.TradeRequest
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.TradeLogManager
import com.mticon.mentorapp.views.OrbitView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * API execution overlay: sends a trade request through api2trade and shows
 * each order's progress over whatever screen the student is on.
 * Market orders only; one clientOrderId per order so a retry can never
 * open a duplicate position.
 */
class ApiTradeExecutionActivity : AppCompatActivity() {

    private lateinit var kit: ScreenKit
    private lateinit var title: TextView
    private lateinit var steps: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var orbit: OrbitView
    private var request: TradeRequest? = null
    private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        request = TradeRequest.fromIntent(intent)
        buildUi()
        start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (running) return
        request = TradeRequest.fromIntent(intent)
        start()
    }

    private fun buildUi() {
        val root = FrameLayout(this)
        val card = kit.column().apply {
            setPadding(kit.dp(20), kit.dp(20), kit.dp(20), kit.dp(18))
            background = GradientDrawable().apply {
                cornerRadius = kit.dp(26).toFloat()
                setColor(ThemeHelper.adjustColorAlpha(kit.colors.background, 0.98f))
                setStroke(kit.dp(1), ThemeHelper.adjustColorAlpha(kit.colors.primary, 0.5f))
            }
            gravity = Gravity.CENTER_HORIZONTAL
        }
        orbit = OrbitView(this).apply { active = true }
        card.addView(orbit, LinearLayout.LayoutParams(kit.dp(86), kit.dp(86)))
        card.addView(kit.text(getString(R.string.api_exec_title).uppercase(), 10f, ThemeHelper.lightenColor(kit.colors.primary, 0.3f), bold = true).apply {
            letterSpacing = 0.2f; setPadding(0, kit.dp(6), 0, 0)
        })
        title = kit.text("", 18f, Color.WHITE, bold = true, gravity = Gravity.CENTER)
        card.addView(title)
        steps = kit.column().apply { setPadding(0, kit.dp(12), 0, 0) }
        card.addView(steps, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        actions = kit.column()
        card.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            setMargins(kit.dp(20), 0, kit.dp(20), 0)
        })
        root.setOnClickListener { if (!running) finish() }
        setContentView(root)
    }

    private fun step(text: String, state: Char): TextView {
        val color = when (state) { '✓' -> Color.parseColor("#00E676"); '✗' -> Color.parseColor("#FF5252"); else -> ThemeHelper.adjustColorAlpha(Color.WHITE, 0.75f) }
        val v = kit.text("$state  $text", 13f, color).apply { setPadding(0, kit.dp(4), 0, kit.dp(4)) }
        steps.addView(v)
        return v
    }

    private fun start() {
        val req = request
        val saved = Api2TradeCredentialsStore(this).load()
        steps.removeAllViews(); actions.removeAllViews()
        if (req == null || !req.isExecutable) { fail("This trade request is incomplete.", fix = false); return }
        if (saved == null) { fail(getString(R.string.exec_mode_needs_setup), fix = true); return }

        val buy = req.tradeType.uppercase() == "BUY"
        title.text = "${req.tradeType.uppercase()} ${req.symbol} · ${"%.2f".format(req.lotSize)} lots"
        running = true
        orbit.active = true

        lifecycleScope.launch {
            val client = Api2TradeClient(saved.apiKey)
            val connect = step(getString(R.string.api_exec_connecting), '•')
            try {
                val st = client.status(saved.accountId)
                if (!st.ready) throw IllegalStateException(st.authError ?: "Broker not connected (${st.status})")
                connect.text = "✓  ${getString(R.string.api_exec_step_connect)} · ${st.server ?: saved.platformLabel}"
                connect.setTextColor(Color.parseColor("#00E676"))
            } catch (e: Exception) {
                connect.text = "✗  ${e.message}"; connect.setTextColor(Color.parseColor("#FF5252"))
                fail(getString(R.string.api_exec_failed), fix = true); return@launch
            }

            var symbol = req.symbol
            var sent = 0
            val total = req.trades.coerceIn(1, 20)
            for (i in 1..total) {
                val line = step(getString(R.string.api_exec_sending, i, total), '•')
                val clientId = "ma-${abs(req.signalId)}-$i"
                var result: Api2TradeClient.OrderResult? = null
                var error: String? = null
                for (attempt in 1..3) {
                    try {
                        result = client.marketOrder(saved.accountId, symbol, buy, req.lotSize,
                            req.stopLoss.takeIf { it > 0 }, req.takeProfit.takeIf { it > 0 },
                            req.comment.ifBlank { "MentorApp" }, clientId)
                        break
                    } catch (e: Api2TradeClient.Api2TradeException) {
                        if (e.code == "MRPC_UNKNOWN_SYMBOL" && attempt == 1) {
                            // Broker suffixes: XAUUSD → XAUUSDm, EURUSD → EURUSD.r …
                            val match = runCatching { Api2TradeClient.bestSymbolMatch(symbol, client.symbols(saved.accountId)) }.getOrNull()
                            if (match != null && match != symbol) { symbol = match; continue }
                        }
                        error = e.message
                        if (!(e.retryable || e.outcomeUnknown) || attempt == 3) break
                        delay(1500L * attempt)
                    } catch (e: Exception) {
                        error = e.message; break
                    }
                }
                val r = result
                if (r != null && r.success) {
                    sent++
                    line.text = "✓  ${getString(R.string.api_exec_ticket)} #${if (r.position > 0) r.position else r.ticket} · $symbol @ ${r.price}"
                    line.setTextColor(Color.parseColor("#00E676"))
                    TradeLogManager.success(this@ApiTradeExecutionActivity, "api2trade: ${req.tradeType} $symbol ${r.volume} lots @ ${r.price} (ticket ${r.ticket})")
                } else {
                    val why = error ?: r?.let { "${it.description} (retcode ${it.retcode})" } ?: "Unknown error"
                    line.text = "✗  $why"; line.setTextColor(Color.parseColor("#FF5252"))
                    TradeLogManager.error(this@ApiTradeExecutionActivity, "api2trade order failed for $symbol: $why")
                }
            }

            running = false
            orbit.active = false
            notifyResult(req, symbol, sent, total)
            if (sent == total) {
                title.text = getString(R.string.api_exec_executed)
                step(getString(R.string.api_exec_step_done), '✓')
                actions.addView(kit.button(getString(R.string.api_exec_close)) { finish() })
                delay(4000); if (!isFinishing) finish()
            } else {
                fail(if (sent == 0) getString(R.string.api_exec_failed) else getString(R.string.live_execute_partial, sent, total), fix = false)
            }
        }
    }

    private fun fail(message: String, fix: Boolean) {
        running = false
        orbit.active = false
        title.text = message
        actions.removeAllViews()
        if (fix) actions.addView(kit.button(getString(R.string.api_exec_fix_connection)) {
            startActivity(Intent(this, ApiBrokerSetupActivity::class.java)); finish()
        })
        actions.addView(kit.button(getString(R.string.api_exec_retry), filled = !fix) { start() })
        actions.addView(kit.button(getString(R.string.api_exec_close), filled = false) { finish() })
    }

    private fun notifyResult(req: TradeRequest, symbol: String, sent: Int, total: Int) {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                getSystemService(android.app.NotificationManager::class.java)?.createNotificationChannel(
                    android.app.NotificationChannel(CHANNEL, getString(R.string.api_exec_title), android.app.NotificationManager.IMPORTANCE_DEFAULT))
            }
            val n = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(if (sent == total) getString(R.string.api_exec_executed) else getString(R.string.api_exec_failed))
                .setContentText(getString(R.string.api_exec_notification, req.tradeType.uppercase(), symbol,
                    "%.2f".format(req.lotSize), "$sent/$total sent"))
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(this).notify((System.currentTimeMillis() % 10000).toInt() + 8000, n)
        }
    }

    companion object {
        private const val CHANNEL = "api_execution"

        fun intent(context: Context, request: TradeRequest): Intent =
            request.putInto(Intent(context, ApiTradeExecutionActivity::class.java))
    }
}
