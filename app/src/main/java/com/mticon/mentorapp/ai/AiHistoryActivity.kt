package com.mticon.mentorapp.ai

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.mticon.mentorapp.R
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.tapHaptic
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Scan history, plus the record the history makes possible.
 *
 * The screen answers three questions the old list could not: what did this scan
 * actually tell me to do, was it right, and which strategy is working. Grading a
 * scan is one tap on the outcome chip, because a journal nobody fills in is
 * worth nothing — every extra step loses most of the people who would have used
 * it.
 *
 * Filtering runs as a database query rather than an in-memory filter on a loaded
 * list: history is unbounded and a user who scans daily for a year should not
 * pay for loading all of it to find one pair.
 */
class AiHistoryActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var layoutEmpty: View
    private lateinit var tvScanCount: TextView
    private lateinit var tvStreak: TextView
    private lateinit var tvEmptyTitle: TextView
    private lateinit var tvEmptyBody: TextView
    private lateinit var btnEmptyScan: View
    private lateinit var layoutStats: View
    private lateinit var tvStatsHeadline: TextView
    private lateinit var tvStatsDetail: TextView
    private lateinit var etSearch: EditText
    private lateinit var chipsFilter: ChipGroup
    private lateinit var btnClearAll: View
    private lateinit var btnBack: View

    private lateinit var adapter: AiHistoryAdapter
    private lateinit var db: AiDatabase

    /** Active filter state. Any combination is valid; nulls mean "don't filter". */
    private var searchQuery: String? = null
    private var trendFilter: String? = null
    private var outcomeFilter: String? = null

    /** Cancelled and restarted whenever a filter changes, so only one query is live. */
    private var listJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ai_history)

        db = AiDatabase.getInstance(this)

        bindViews()
        setupRecyclerView()
        setupFilters()
        setupClicks()
        observeStats()
        observeStreak()
        restartListQuery()
    }

    private fun bindViews() {
        recyclerView    = findViewById(R.id.recyclerHistory)
        swipeRefresh    = findViewById(R.id.swipeHistory)
        layoutEmpty     = findViewById(R.id.layoutEmptyHistory)
        tvScanCount     = findViewById(R.id.tvScanCount)
        tvStreak        = findViewById(R.id.tvStreak)
        tvEmptyTitle    = findViewById(R.id.tvEmptyTitle)
        tvEmptyBody     = findViewById(R.id.tvEmptyBody)
        btnEmptyScan    = findViewById(R.id.btnEmptyScan)
        layoutStats     = findViewById(R.id.layoutStats)
        tvStatsHeadline = findViewById(R.id.tvStatsHeadline)
        tvStatsDetail   = findViewById(R.id.tvStatsDetail)
        etSearch        = findViewById(R.id.etSearch)
        chipsFilter     = findViewById(R.id.chipsFilter)
        btnClearAll     = findViewById(R.id.btnClearHistory)
        btnBack         = findViewById(R.id.btnBack)
    }

    private fun setupRecyclerView() {
        adapter = AiHistoryAdapter(
            onItemClick = { entity ->
                startActivity(
                    Intent(this, AiResultActivity::class.java)
                        .putExtra(AiResultActivity.EXTRA_RESULT, adapter.toScanResult(entity))
                        // Re-opening a saved scan must not write it back: the
                        // result screen saves by default, so without this every
                        // view of a history row inserted a duplicate row.
                        .putExtra(AiResultActivity.EXTRA_SAVE_TO_DB, false)
                        .putExtra(AiResultActivity.EXTRA_FROM_HISTORY, true)
                        .putExtra(AiResultActivity.EXTRA_SYMBOL, entity.pair ?: "")
                )
            },
            onDeleteClick = { entity -> confirmDelete(entity) },
            onOutcomeClick = { entity -> promptOutcome(entity) }
        )

        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        // The list is Flow-backed and always current; the gesture exists because
        // users reach for it, so it just acknowledges and stops.
        swipeRefresh.setOnRefreshListener { swipeRefresh.isRefreshing = false }
    }

    // ── Filters ───────────────────────────────────────────────────────────

    private data class FilterChip(
        val label: String,
        val trend: String? = null,
        val outcome: String? = null
    )

    private fun setupFilters() {
        val chips = listOf(
            FilterChip(getString(R.string.filter_all)),
            FilterChip("▲ Buy", trend = "BULLISH"),
            FilterChip("▼ Sell", trend = "BEARISH"),
            FilterChip("◆ Wait", trend = "RANGING"),
            FilterChip(getString(R.string.outcome_win), outcome = ScanOutcome.WIN.stored),
            FilterChip(getString(R.string.outcome_loss), outcome = ScanOutcome.LOSS.stored),
            FilterChip(getString(R.string.outcome_pending), outcome = ScanOutcome.PENDING.stored)
        )

        chips.forEachIndexed { index, spec ->
            val chip = Chip(this).apply {
                text = spec.label
                isCheckable = true
                isChecked = index == 0
                tag = spec
            }
            chipsFilter.addView(chip)
        }

        chipsFilter.setOnCheckedStateChangeListener { group, checkedIds ->
            val spec = checkedIds.firstOrNull()
                ?.let { group.findViewById<Chip>(it) }
                ?.tag as? FilterChip ?: return@setOnCheckedStateChangeListener
            trendFilter = spec.trend
            outcomeFilter = spec.outcome
            restartListQuery()
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                restartListQuery()
            }
        })
    }

    /**
     * Rebuilds the observed query. Collecting a new Flow means the previous one
     * must be cancelled, otherwise every filter change leaves a collector behind
     * and the list starts flickering between old and new results.
     */
    private fun restartListQuery() {
        listJob?.cancel()
        listJob = lifecycleScope.launch {
            db.chartScanDao()
                .observeFiltered(
                    query = searchQuery,
                    trend = trendFilter,
                    strategy = null,
                    outcome = outcomeFilter,
                    since = null
                )
                .collectLatest { scans -> render(scans) }
        }
    }

    private fun render(scans: List<ChartScanEntity>) {
        adapter.submitList(scans)

        val isEmpty = scans.isEmpty()
        val isFiltered = searchQuery != null || trendFilter != null || outcomeFilter != null

        layoutEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        swipeRefresh.visibility = if (isEmpty) View.GONE else View.VISIBLE
        recyclerView.visibility = if (isEmpty) View.GONE else View.VISIBLE
        btnClearAll.visibility = if (isEmpty && !isFiltered) View.GONE else View.VISIBLE

        // "Nothing matches your filter" is a different message from "you have no
        // scans", and offering "Scan a chart" to someone with 40 scans is noise.
        if (isFiltered) {
            tvEmptyTitle.setText(R.string.empty_search_title)
            tvEmptyBody.setText(R.string.empty_search_body)
            btnEmptyScan.visibility = View.GONE
        } else {
            tvEmptyTitle.setText(R.string.empty_scans_title)
            tvEmptyBody.setText(R.string.empty_scans_body)
            btnEmptyScan.visibility = View.VISIBLE
        }

        tvScanCount.text = if (isFiltered) {
            "${scans.size} match${if (scans.size == 1) "" else "es"}"
        } else {
            "${scans.size} scan${if (scans.size == 1) "" else "s"} saved"
        }
    }

    // ── Stats & streak ────────────────────────────────────────────────────

    private fun observeStats() {
        lifecycleScope.launch {
            db.chartScanDao().observeStrategyStats().collectLatest { stats ->
                val graded = stats.filter { (it.wins + it.losses) > 0 }

                if (graded.isEmpty()) {
                    layoutStats.visibility = View.GONE
                    return@collectLatest
                }

                val wins = graded.sumOf { it.wins }
                val losses = graded.sumOf { it.losses }
                val total = stats.sumOf { it.total }
                val overall = if (wins + losses == 0) 0 else (wins * 100) / (wins + losses)

                layoutStats.visibility = View.VISIBLE
                tvStatsHeadline.text = getString(R.string.stats_win_rate, overall) +
                        "  ·  " + getString(R.string.stats_sample, wins + losses, total)

                // Per-strategy, best first. This is the line that tells a user
                // which of the eight strategies is actually working for them.
                tvStatsDetail.text = graded
                    .sortedByDescending { it.winRate ?: 0 }
                    .joinToString("\n") { stat ->
                        val name = stat.strategyUsed ?: "Unlabelled"
                        "$name — ${stat.winRate}%  (${stat.wins}W / ${stat.losses}L)"
                    }
            }
        }
    }

    private fun observeStreak() {
        lifecycleScope.launch {
            db.chartScanDao().observeTodayCount().collectLatest {
                val streak = ScanStreak.calculate(db.chartScanDao().scanDays())
                if (streak.isActive) {
                    tvStreak.visibility = View.VISIBLE
                    tvStreak.text = getString(R.string.streak_days, streak.days) +
                            if (streak.atRisk) " · " + getString(R.string.streak_today_pending) else ""
                } else {
                    tvStreak.visibility = View.GONE
                }
            }
        }
    }

    // ── Actions ───────────────────────────────────────────────────────────

    /**
     * Grading is a three-way choice, not a yes/no: "Skipped" exists so a user can
     * clear a scan they never traded without it polluting the win rate.
     */
    private fun promptOutcome(entity: ChartScanEntity) {
        val options = listOf(ScanOutcome.WIN, ScanOutcome.LOSS, ScanOutcome.SKIPPED, ScanOutcome.PENDING)
        val labels = options.map { it.label }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(R.string.outcome_question)
            .setItems(labels) { _, which ->
                val chosen = options[which]
                lifecycleScope.launch {
                    db.chartScanDao().setOutcome(entity.id, chosen.stored)
                    UiFeedback.success(this@AiHistoryActivity, "Marked ${chosen.label}")
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmDelete(entity: ChartScanEntity) {
        AlertDialog.Builder(this)
            .setTitle("Delete Scan?")
            .setMessage("Remove this scan from history?")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch { db.chartScanDao().deleteScan(entity.id) }
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also { it.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(getColor(R.color.ai_bearish)) }
    }

    private fun setupClicks() {
        btnBack.setOnClickListener { finish() }

        btnEmptyScan.setOnClickListener {
            it.tapHaptic()
            startActivity(Intent(this, AiChartScanActivity::class.java))
            finish()
        }

        btnClearAll.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Clear All History?")
                .setMessage("This will permanently delete all your scan history, including your win/loss record.")
                .setPositiveButton("Clear All") { _, _ ->
                    lifecycleScope.launch { db.chartScanDao().clearAll() }
                }
                .setNegativeButton("Cancel", null)
                .show()
                .also { it.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(getColor(R.color.ai_bearish)) }
        }
    }
}
