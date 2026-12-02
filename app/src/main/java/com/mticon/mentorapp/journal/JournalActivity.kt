package com.mticon.mentorapp.journal

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mticon.mentorapp.R
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.UiFeedback
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Every order the app attempted, with the outcome the student records.
 * The app drives a broker's UI and never sees the account, so results are
 * self-reported here.
 */
class JournalActivity : AppCompatActivity() {

    private lateinit var kit: ScreenKit
    private lateinit var summary: LinearLayout
    private lateinit var list: LinearLayout
    private var filter: TradeSource? = null
    private val dateFmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        val col = kit.scaffold(this, getString(R.string.journal_title), getString(R.string.journal_empty_body))

        summary = kit.row()
        col.addView(summary)

        val chips = kit.row().apply { setPadding(0, kit.dp(12), 0, kit.dp(4)) }
        val options = listOf<Pair<String, TradeSource?>>(getString(R.string.filter_all) to null) +
            TradeSource.values().map { it.label to it }
        options.forEach { (label, src) ->
            chips.addView(kit.pill(label, if (src == filter) kit.colors.primary else Color.parseColor("#90A4AE")).apply {
                setOnClickListener { filter = src; recreateChips(chips, options); observe() }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = kit.dp(6)
                }
            })
        }
        col.addView(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        })

        list = kit.column()
        col.addView(list)
        observe()
    }

    private fun recreateChips(chips: LinearLayout, options: List<Pair<String, TradeSource?>>) {
        for (i in 0 until chips.childCount) {
            val src = options[i].second
            val color = if (src == filter) kit.colors.primary else Color.parseColor("#90A4AE")
            (chips.getChildAt(i) as? android.widget.TextView)?.let { tv ->
                val fresh = kit.pill(options[i].first, color)
                tv.setTextColor(color)
                tv.background = fresh.background
            }
        }
    }

    private var observeJob: kotlinx.coroutines.Job? = null

    private fun observe() {
        observeJob?.cancel()
        observeJob = lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val dao = JournalDatabase.getInstance(applicationContext).tradeDao()
                val trades = filter?.let { dao.observeBySource(it.stored) } ?: dao.observeAll()
                val stats = filter?.let { dao.observeStatsForSource(it.stored) } ?: dao.observeStats()
                combine(trades, stats) { t, s -> t to s }.collectLatest { (t, s) -> render(t, s) }
            }
        }
    }

    private fun render(trades: List<JournalTrade>, stats: JournalStats) {
        summary.removeAllViews()
        fun tile(label: String, value: String, color: Int = kit.colors.textPrimary) {
            val c = kit.card(12).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = kit.dp(6)
                }
            }
            c.addView(kit.text(label.uppercase(), 10f, kit.colors.textSecondary, bold = true))
            c.addView(kit.text(value, 18f, color, bold = true))
            summary.addView(c)
        }
        val marked = stats.wins + stats.losses
        tile(getString(R.string.home_stat_trades_unit), stats.total.toString())
        tile(getString(R.string.outcome_win), if (marked > 0) "${stats.wins * 100 / marked}%" else "—", Color.parseColor("#00E676"))
        tile(getString(R.string.journal_pnl), if (stats.pnl == 0.0) "—" else "%+.2f".format(stats.pnl),
            if (stats.pnl >= 0) Color.parseColor("#00E676") else Color.parseColor("#FF5252"))

        list.removeAllViews()
        if (trades.isEmpty()) {
            list.addView(kit.emptyState(getString(R.string.journal_empty_title), getString(R.string.journal_empty_body)))
            return
        }
        trades.forEach { list.addView(row(it)) }
    }

    private fun row(t: JournalTrade): LinearLayout {
        val card = kit.card(14)
        val top = kit.row()
        val buy = t.direction.startsWith("BUY")
        top.addView(kit.text("${t.symbol}  ${t.direction}", 15f, kit.colors.textPrimary, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val oc = t.outcomeEnum
        top.addView(kit.pill(oc.label, when (oc) {
            TradeOutcome.WIN -> Color.parseColor("#00E676")
            TradeOutcome.LOSS -> Color.parseColor("#FF5252")
            TradeOutcome.BREAKEVEN -> Color.parseColor("#FFD600")
            TradeOutcome.OPEN -> kit.colors.primary
        }))
        card.addView(top)

        val levels = buildString {
            append("%.2f lots".format(t.lots))
            if (t.entryPrice > 0) append(" · @ ${fmt(t.entryPrice)}") else append(" · at market")
            if (t.stopLoss > 0) append(" · SL ${fmt(t.stopLoss)}")
            if (t.takeProfit > 0) append(" · TP ${fmt(t.takeProfit)}")
        }
        card.addView(kit.text(levels, 12f, if (buy) Color.parseColor("#A5D6A7") else Color.parseColor("#EF9A9A")))
        val meta = "${t.sourceEnum.label} · ${dateFmt.format(Date(t.createdAt))}" +
            (t.pnl?.let { " · P&L %+.2f".format(it) } ?: "") +
            (t.note?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        card.addView(kit.text(meta, 11f, kit.colors.textSecondary).apply { setPadding(0, kit.dp(4), 0, 0) })

        card.isClickable = true
        card.setOnClickListener { askResult(t) }
        card.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.chat_delete)
                .setMessage("${t.symbol} ${t.direction}")
                .setNegativeButton(R.string.bot_cancel, null)
                .setPositiveButton(R.string.chat_delete) { _, _ ->
                    lifecycleScope.launch { JournalDatabase.getInstance(applicationContext).tradeDao().delete(t.id) }
                }.show()
            true
        }
        return card
    }

    private fun askResult(t: JournalTrade) {
        val box = kit.column().apply { setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0) }
        val pnl = kit.input(getString(R.string.journal_pnl) + " (optional, e.g. 25.40 or -12)",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        t.pnl?.let { pnl.setText(it.toString()) }
        box.addView(pnl)
        val outcomes = arrayOf(TradeOutcome.WIN, TradeOutcome.LOSS, TradeOutcome.BREAKEVEN, TradeOutcome.OPEN)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.outcome_question))
            .setView(box)
            .setItems(outcomes.map { it.label }.toTypedArray()) { _, which ->
                val value = pnl.text.toString().trim().replace(',', '.').toDoubleOrNull()
                lifecycleScope.launch {
                    JournalDatabase.getInstance(applicationContext).tradeDao().setResult(t.id, outcomes[which].stored, value)
                    UiFeedback.success(this@JournalActivity, getString(R.string.journal_mark_result) + ": " + outcomes[which].label)
                }
            }
            .setNegativeButton(R.string.bot_cancel, null)
            .show()
    }

    private fun fmt(v: Double): String = if (v >= 100) "%.2f".format(v) else "%.5f".format(v).trimEnd('0').trimEnd('.')
}
