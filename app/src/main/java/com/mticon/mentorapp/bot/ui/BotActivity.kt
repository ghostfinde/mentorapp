package com.mticon.mentorapp.bot.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mticon.mentorapp.MetaTraderActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.ai.ScanApiClient
import com.mticon.mentorapp.ai.ScanManager
import com.mticon.mentorapp.ai.ScanStrategy
import com.mticon.mentorapp.bot.BotScannerService
import com.mticon.mentorapp.bot.data.BotAggression
import com.mticon.mentorapp.bot.data.BotConfig
import com.mticon.mentorapp.bot.data.BotEvent
import com.mticon.mentorapp.bot.data.BotRepository
import com.mticon.mentorapp.bot.data.BotSession
import com.mticon.mentorapp.bot.data.BotState
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.store.ScanStoreActivity
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.confirmHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The AI-Algo Bot: set it up, start it, watch what it does.
 * Every scan is a real server AI scan (one scan from the balance).
 */
class BotActivity : AppCompatActivity() {

    private enum class Tab { DASHBOARD, SETUP, HISTORY }

    private lateinit var kit: ScreenKit
    private lateinit var repo: BotRepository
    private lateinit var tabsRow: LinearLayout
    private lateinit var body: LinearLayout
    private var tab = Tab.DASHBOARD
    private var draft: BotConfig = BotConfig()
    private val timeFmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())

    private var session: BotSession? = null
    private var credits = -1
    private var tradesToday = 0
    private var history: List<BotEvent> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        repo = BotRepository(this)
        draft = repo.config()
        if (!repo.hasConfig()) tab = Tab.SETUP

        val col = kit.scaffold(this, getString(R.string.bot_title), getString(R.string.bot_header_eyebrow), scroll = true)
        tabsRow = kit.row().apply { setPadding(0, 0, 0, kit.dp(8)) }
        col.addView(tabsRow)
        body = kit.column()
        col.addView(body)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    combine(repo.observeSession(), repo.observeCredits(), repo.observeTradesToday(), repo.observeHistory()) { s, c, t, h ->
                        arrayOf(s, c, t, h)
                    }.collectLatest { arr ->
                        session = arr[0] as BotSession?
                        credits = arr[1] as Int
                        tradesToday = arr[2] as Int
                        @Suppress("UNCHECKED_CAST")
                        history = arr[3] as List<BotEvent>
                        if (tab != Tab.SETUP) render()
                    }
                }
                launch { runCatching { ScanManager(this@BotActivity).refreshBalance() } }
                launch {
                    while (true) { delay(30_000); if (tab == Tab.DASHBOARD) render() }
                }
            }
        }
        render()
    }

    private fun render() {
        tabsRow.removeAllViews()
        listOf(Tab.DASHBOARD to R.string.bot_tab_dashboard, Tab.SETUP to R.string.bot_tab_setup, Tab.HISTORY to R.string.bot_tab_history)
            .forEach { (t, label) ->
                val on = t == tab
                tabsRow.addView(kit.pill(getString(label), if (on) kit.colors.primary else Color.parseColor("#90A4AE")).apply {
                    textSize = 13f
                    setPadding(kit.dp(14), kit.dp(8), kit.dp(14), kit.dp(8))
                    setOnClickListener { tab = t; render() }
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = kit.dp(6) }
                    gravity = Gravity.CENTER
                })
            }
        body.removeAllViews()
        when (tab) {
            Tab.DASHBOARD -> dashboard()
            Tab.SETUP -> setup()
            Tab.HISTORY -> historyTab()
        }
    }

    // ─── Dashboard ──────────────────────────────────────────────────────────

    private fun dashboard() {
        val s = session
        val cfg = s?.config ?: draft

        val status = kit.card()
        val running = s?.botState == BotState.RUNNING
        status.addView(kit.row().apply {
            addView(kit.text(
                when {
                    s == null -> getString(R.string.bot_state_stopped)
                    running -> "● " + getString(R.string.bot_panel_title)
                    else -> getString(R.string.bot_panel_paused)
                }, 15f,
                when { s == null -> Color.parseColor("#90A4AE"); running -> Color.parseColor("#00E676"); else -> Color.parseColor("#FFB300") },
                bold = true
            ), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(kit.pill(if (credits < 0) getString(R.string.bot_credits_pill_placeholder) else getString(R.string.bot_credits_pill, credits)).apply {
                setOnClickListener { startActivity(Intent(this@BotActivity, ScanStoreActivity::class.java)) }
            })
        })
        status.addView(kit.text(
            getString(R.string.bot_strategy_line, ScanStrategy.resolve(this, cfg.strategyKey).emoji, ScanStrategy.resolve(this, cfg.strategyKey).displayName,
                "${cfg.pairDisplay} ${cfg.timeframe} · ${cfg.aggression.label}"),
            13f, kit.colors.textSecondary
        ).apply { setPadding(0, kit.dp(6), 0, 0) })

        if (s == null) {
            status.addView(kit.text(getString(R.string.bot_stopped_detail), 13f, kit.colors.textSecondary).apply { setPadding(0, kit.dp(6), 0, 0) })
        } else {
            status.addView(kit.text(
                getString(R.string.bot_session_stats, s.scans, s.tradesSent, timeFmt.format(Date(s.startedAt))),
                12f, kit.colors.textSecondary
            ).apply { setPadding(0, kit.dp(6), 0, 0) })
            status.addView(kit.text(s.lastScanOutcome ?: getString(R.string.bot_waiting_first_scan), 14f, kit.colors.textPrimary).apply {
                setPadding(0, kit.dp(8), 0, 0)
            })
            val last = s.lastScanAt?.let { getString(R.string.bot_last_scan, timeFmt.format(Date(it))) } ?: getString(R.string.bot_last_scan_never)
            val next = BotScannerService.nextRunAt(this)?.let {
                val mins = ((it - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0)
                getString(R.string.bot_next_scan, if (mins == 0L) "now" else "in $mins min")
            } ?: getString(R.string.bot_next_scan_none)
            status.addView(kit.text("$last · $next", 11f, kit.colors.textSecondary))
        }
        body.addView(status)

        // Today
        val today = kit.card(12)
        today.addView(kit.text(getString(R.string.bot_today_label), 10f, kit.colors.textSecondary, bold = true))
        today.addView(kit.text(getString(R.string.bot_daily_usage, tradesToday, cfg.maxTradesPerDay), 20f, kit.colors.textPrimary, bold = true))
        body.addView(today)

        // Preflight
        preflightIssue()?.let { (msg, action) ->
            body.addView(kit.card(12).apply {
                background = kit.cardDrawable(Color.parseColor("#88FFB300"))
                addView(kit.text(msg, 13f, Color.parseColor("#FFE082")))
                setOnClickListener { action() }
            })
        }

        // Controls
        if (s == null) {
            body.addView(kit.button(getString(R.string.bot_start)) { confirmStart() })
        } else {
            body.addView(kit.button(getString(if (s.botState == BotState.RUNNING) R.string.bot_pause else R.string.bot_resume), filled = false) {
                if (s.botState == BotState.RUNNING) {
                    repo.setState(BotState.PAUSED); UiFeedback.info(this, getString(R.string.bot_paused))
                } else {
                    repo.setState(BotState.RUNNING); BotScannerService.scanNow(this); UiFeedback.info(this, getString(R.string.bot_resumed))
                }
            })
            body.addView(kit.button(getString(R.string.bot_scan_now), filled = false) {
                BotScannerService.scanNow(this); UiFeedback.info(this, getString(R.string.bot_scan_queued))
            })
            body.addView(kit.button(getString(R.string.bot_stop)) {
                AlertDialog.Builder(this)
                    .setTitle(R.string.bot_stop_confirm_title)
                    .setMessage(R.string.bot_stop_confirm_body)
                    .setNegativeButton(R.string.bot_cancel, null)
                    .setPositiveButton(R.string.bot_stop) { _, _ ->
                        repo.stopSession(null); BotScannerService.stop(this); UiFeedback.info(this, getString(R.string.bot_stopped))
                    }.show()
            })
        }
        body.addView(kit.button(getString(R.string.bot_test_scan), filled = false) { testScan(it as TextView) })

        body.addView(kit.text(getString(R.string.bot_credits_note), 11f, kit.colors.textSecondary).apply { setPadding(kit.dp(4), kit.dp(16), kit.dp(4), 0) })
        body.addView(kit.text(getString(R.string.bot_disclaimer) + "\n\n" + ThemeManager.disclaimer(this), 11f, kit.colors.textSecondary).apply {
            setPadding(kit.dp(4), kit.dp(8), kit.dp(4), 0)
        })
    }

    private fun preflightIssue(): Pair<String, () -> Unit>? = when {
        !CredentialsManager(this).hasCredentials() ->
            getString(R.string.bot_preflight_no_mt_login) to { startActivity(Intent(this, MetaTraderActivity::class.java)) }
        !Settings.canDrawOverlays(this) ->
            getString(R.string.bot_preflight_no_overlay) to {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
                    .onFailure { UiFeedback.error(this, getString(R.string.bot_overlay_open_failed)) }
                Unit
            }
        credits == 0 -> getString(R.string.bot_preflight_no_credits) to { startActivity(Intent(this, ScanStoreActivity::class.java)) }
        else -> null
    }

    private fun confirmStart() {
        if (!repo.hasConfig()) {
            UiFeedback.info(this, getString(R.string.bot_not_configured)); tab = Tab.SETUP; render(); return
        }
        preflightIssue()?.let { (msg, action) ->
            AlertDialog.Builder(this).setMessage(msg).setPositiveButton(R.string.bot_grant) { _, _ -> action() }
                .setNegativeButton(R.string.bot_cancel, null).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.bot_activate_confirm_title)
            .setMessage(R.string.bot_activate_confirm_body)
            .setNegativeButton(R.string.bot_cancel, null)
            .setPositiveButton(R.string.bot_activate_confirm_yes) { _, _ ->
                repo.startSession()
                BotScannerService.start(this)
                window.decorView.confirmHaptic()
                UiFeedback.success(this, getString(R.string.bot_activated))
            }.show()
    }

    private fun testScan(button: TextView) {
        if (credits == 0) {
            UiFeedback.error(this, getString(R.string.bot_test_scan_no_tokens)); return
        }
        val label = button.text
        button.text = getString(R.string.bot_test_scan_running)
        button.isEnabled = false
        val probe = session ?: BotSession(draft, ScanStrategy.resolve(this, draft.strategyKey), BotState.PAUSED,
            System.currentTimeMillis(), 0, 0, 0, null, null)
        lifecycleScope.launch {
            try {
                val r = BotScannerService.scanOnce(this@BotActivity, probe)
                val d = BotScannerService.decide(probe, r, tradesToday)
                val verdict = when {
                    d.wouldTrade -> getString(R.string.bot_test_would_trade)
                    r.trend == "RANGING" -> getString(R.string.bot_test_no_setup)
                    r.confidence < probe.config.minConfidence -> getString(R.string.bot_test_would_pass_confidence, probe.config.minConfidence)
                    else -> "→ " + d.reason
                }
                AlertDialog.Builder(this@BotActivity)
                    .setTitle(R.string.bot_test_scan_ok)
                    .setMessage(
                        "${probe.config.pairDisplay} · ${probe.config.timeframe}\n\n" +
                            "Read: ${r.trend} at ${r.confidence}% confidence\n" +
                            "Entry ${r.entry ?: "market"} · SL ${r.stopLoss ?: "—"} · TP ${r.takeProfit ?: "—"}\n\n" +
                            "${r.bias}\n\n$verdict"
                    )
                    .setPositiveButton(R.string.bot_ok, null).show()
            } catch (e: ScanApiClient.ScanError.NoBalance) {
                startActivity(Intent(this@BotActivity, ScanStoreActivity::class.java).putExtra(ScanStoreActivity.EXTRA_REASON, e.message))
            } catch (e: Exception) {
                AlertDialog.Builder(this@BotActivity)
                    .setTitle(R.string.bot_test_scan_failed)
                    .setMessage(getString(R.string.bot_test_scan_failed_body, e.message ?: "Unknown error"))
                    .setPositiveButton(R.string.bot_ok, null).show()
            } finally {
                button.text = label
                button.isEnabled = true
            }
        }
    }

    // ─── Setup ──────────────────────────────────────────────────────────────

    private fun setup() {
        body.addView(kit.sectionLabel(getString(R.string.bot_section_market)))
        val market = kit.card()
        market.addView(kit.settingRow(getString(R.string.bot_field_pair), draft.pairDisplay) { pickMarket() })
        market.addView(kit.divider())
        market.addView(kit.text("Your broker's symbol (exactly as in MetaTrader)", 12f, kit.colors.textSecondary).apply { setPadding(kit.dp(4), kit.dp(10), 0, 0) })
        val broker = kit.input("e.g. EURUSDm").apply { setText(draft.brokerSymbol) }
        market.addView(broker)
        market.addView(kit.settingRow(getString(R.string.bot_field_timeframe), draft.timeframe) {
            val tfs = arrayOf("M5", "M15", "M30", "H1", "H4", "D1")
            AlertDialog.Builder(this).setTitle(R.string.bot_field_timeframe)
                .setSingleChoiceItems(tfs, tfs.indexOf(draft.timeframe)) { d, i ->
                    draft = draft.copy(timeframe = tfs[i], brokerSymbol = broker.text.toString().trim().ifBlank { draft.brokerSymbol })
                    d.dismiss(); render()
                }.show()
        })
        body.addView(market)

        body.addView(kit.sectionLabel(getString(R.string.bot_section_strategy)))
        val strategies = ScanStrategy.available(this)
        val strat = ScanStrategy.resolve(this, draft.strategyKey)
        val stratCard = kit.card(8)
        stratCard.addView(kit.settingRow("${strat.emoji}  ${strat.displayName}", strat.tagline) {
            AlertDialog.Builder(this).setTitle(R.string.bot_section_strategy)
                .setItems(strategies.map { "${it.emoji}  ${it.displayName}" }.toTypedArray()) { _, i ->
                    draft = draft.copy(strategyKey = strategies[i].key, brokerSymbol = broker.text.toString().trim().ifBlank { draft.brokerSymbol })
                    render()
                }.show()
        })
        stratCard.addView(kit.text(getString(R.string.bot_strategy_note), 11f, kit.colors.textSecondary).apply { setPadding(kit.dp(4), 0, kit.dp(4), kit.dp(6)) })
        body.addView(stratCard)

        body.addView(kit.sectionLabel(getString(R.string.bot_section_aggression)))
        val aggrRow = kit.row()
        BotAggression.values().forEach { a ->
            aggrRow.addView(kit.pill(a.label, if (a == draft.aggression) kit.colors.primary else Color.parseColor("#90A4AE")).apply {
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10))
                setOnClickListener {
                    draft = draft.copy(aggression = a, minConfidence = a.defaultMinConfidence,
                        brokerSymbol = broker.text.toString().trim().ifBlank { draft.brokerSymbol })
                    render()
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = kit.dp(6) }
            })
        }
        body.addView(aggrRow)
        if (draft.aggression == BotAggression.AGGRESSIVE) {
            body.addView(kit.text(getString(R.string.bot_aggression_warning), 11f, Color.parseColor("#FFB300")).apply { setPadding(kit.dp(4), kit.dp(6), 0, 0) })
        }

        body.addView(kit.sectionLabel(getString(R.string.bot_section_frequency)))
        val freqOptions = listOf(15, 30, 60, 120, 240)
        val freqRow = kit.row()
        freqOptions.forEach { m ->
            freqRow.addView(kit.pill(if (m < 60) "${m}m" else "${m / 60}h", if (m == draft.intervalMinutes) kit.colors.primary else Color.parseColor("#90A4AE")).apply {
                gravity = Gravity.CENTER
                setPadding(kit.dp(8), kit.dp(10), kit.dp(8), kit.dp(10))
                setOnClickListener {
                    draft = draft.copy(intervalMinutes = m, brokerSymbol = broker.text.toString().trim().ifBlank { draft.brokerSymbol })
                    render()
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = kit.dp(6) }
            })
        }
        body.addView(freqRow)
        body.addView(kit.text("Up to ${24 * 60 / draft.intervalMinutes} scans a day. " + getString(R.string.bot_frequency_note), 11f, kit.colors.textSecondary)
            .apply { setPadding(kit.dp(4), kit.dp(6), 0, 0) })

        body.addView(kit.sectionLabel(getString(R.string.bot_section_risk)))
        val risk = kit.card()
        risk.addView(kit.text(getString(R.string.bot_field_lot_size), 12f, kit.colors.textSecondary))
        val lots = kit.input(getString(R.string.bot_hint_lot_size), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            .apply { setText(draft.lotSize.toString()) }
        risk.addView(lots)
        risk.addView(kit.text(getString(R.string.bot_field_max_trades), 12f, kit.colors.textSecondary).apply { setPadding(0, kit.dp(10), 0, 0) })
        val maxTrades = kit.input(getString(R.string.bot_hint_max_trades), InputType.TYPE_CLASS_NUMBER).apply { setText(draft.maxTradesPerDay.toString()) }
        risk.addView(maxTrades)
        val confLabel = kit.text(getString(R.string.bot_field_confidence) + ": " + getString(R.string.bot_confidence_value, draft.minConfidence), 12f, kit.colors.textSecondary)
            .apply { setPadding(0, kit.dp(12), 0, 0) }
        risk.addView(confLabel)
        var conf = draft.minConfidence
        risk.addView(SeekBar(this).apply {
            max = 45
            progress = conf - 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    conf = 50 + p
                    confLabel.text = getString(R.string.bot_field_confidence) + ": " + getString(R.string.bot_confidence_value, conf)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        risk.addView(kit.text(getString(R.string.bot_confidence_note), 11f, kit.colors.textSecondary))
        body.addView(risk)

        body.addView(kit.button("Save setup") {
            val lot = lots.text.toString().replace(',', '.').toDoubleOrNull()
            val max = maxTrades.text.toString().toIntOrNull()
            val sym = broker.text.toString().trim().uppercase()
            when {
                sym.isBlank() -> UiFeedback.error(this, "Enter your broker's symbol.")
                lot == null || lot <= 0.0 || lot > 50.0 -> UiFeedback.error(this, "Enter a lot size between 0.01 and 50.")
                max == null || max !in 1..20 -> UiFeedback.error(this, "Max trades per day must be 1–20.")
                else -> {
                    draft = draft.copy(brokerSymbol = sym, lotSize = lot, maxTradesPerDay = max, minConfidence = conf)
                    repo.saveConfig(draft)
                    UiFeedback.success(this, "Bot setup saved")
                    tab = Tab.DASHBOARD
                    render()
                }
            }
        })
    }

    private fun pickMarket() {
        val grouped = DerivSymbols.BY_CATEGORY
        val cats = grouped.keys.toList()
        AlertDialog.Builder(this).setTitle(R.string.bot_pick_pair)
            .setItems(cats.map { it.label }.toTypedArray()) { _, ci ->
                val list = grouped[cats[ci]].orEmpty()
                AlertDialog.Builder(this).setTitle(cats[ci].label)
                    .setItems(list.map { it.display }.toTypedArray()) { _, i ->
                        val s = list[i]
                        val guess = s.display.replace("/", "").replace(" ", "").uppercase()
                        draft = draft.copy(marketCode = s.code, brokerSymbol = guess)
                        render()
                    }.show()
            }.show()
    }

    // ─── History ────────────────────────────────────────────────────────────

    private fun historyTab() {
        val sent = history.count { it.kind == BotEvent.Kind.TRADE }
        val failed = history.count { it.kind == BotEvent.Kind.FAIL }
        val passed = history.count { it.kind == BotEvent.Kind.PASS }
        body.addView(kit.text(getString(R.string.bot_history_summary, sent, failed, passed), 13f, kit.colors.textSecondary).apply {
            setPadding(kit.dp(4), 0, 0, kit.dp(8))
        })
        if (history.isEmpty()) {
            body.addView(kit.emptyState(getString(R.string.bot_history_empty_title), getString(R.string.bot_history_empty_body)))
            return
        }
        history.forEach { e ->
            val card = kit.card(12)
            val color = when (e.kind) {
                BotEvent.Kind.TRADE -> Color.parseColor("#00E676")
                BotEvent.Kind.FAIL -> Color.parseColor("#FF5252")
                BotEvent.Kind.PASS -> Color.parseColor("#90A4AE")
                BotEvent.Kind.INFO -> kit.colors.primary
            }
            card.addView(kit.row().apply {
                addView(kit.text(e.title, 14f, color, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(kit.text(timeFmt.format(Date(e.at)), 11f, kit.colors.textSecondary))
            })
            card.addView(kit.text(e.detail, 12f, kit.colors.textSecondary))
            body.addView(card)
        }
    }
}
