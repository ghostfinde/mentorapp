package com.mticon.mentorapp.ai

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.mticon.mentorapp.R
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AiHistoryAdapter(
    private val onItemClick: (ChartScanEntity) -> Unit,
    private val onDeleteClick: (ChartScanEntity) -> Unit,
    private val onOutcomeClick: (ChartScanEntity) -> Unit = {}
) : ListAdapter<ChartScanEntity, AiHistoryAdapter.ViewHolder>(DIFF_CALLBACK) {

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<ChartScanEntity>() {
            override fun areItemsTheSame(a: ChartScanEntity, b: ChartScanEntity) = a.id == b.id
            override fun areContentsTheSame(a: ChartScanEntity, b: ChartScanEntity) = a == b
        }

        private val DATE_FORMAT = SimpleDateFormat("dd MMM yyyy  HH:mm", Locale.getDefault())

        private const val BULLISH = "#00FF88"
        private const val BEARISH = "#FF3D6B"
        private const val NEUTRAL = "#FFD600"
        private const val MUTED = "#506070"

        fun parsePatterns(json: String): List<String> = try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvSignal: TextView     = view.findViewById(R.id.tvHistorySignal)
        val tvConfidence: TextView = view.findViewById(R.id.tvHistoryConfidence)
        val tvTimeframe: TextView  = view.findViewById(R.id.tvHistoryTimeframe)
        val tvPatterns: TextView   = view.findViewById(R.id.tvHistoryPatterns)
        val tvDate: TextView       = view.findViewById(R.id.tvHistoryDate)
        val tvLevels: TextView     = view.findViewById(R.id.tvHistoryLevels)
        val tvBias: TextView       = view.findViewById(R.id.tvHistoryBias)
        val tvSetup: TextView      = view.findViewById(R.id.tvHistorySetup)
        val btnOutcome: TextView   = view.findViewById(R.id.btnHistoryOutcome)
        val btnDelete: View        = view.findViewById(R.id.btnHistoryDelete)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_scan_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val scan = getItem(position)

        // Signal badge
        val (signal, color) = when (scan.trend.uppercase()) {
            "BULLISH" -> Pair("▲ BUY", BULLISH)
            "BEARISH" -> Pair("▼ SELL", BEARISH)
            else      -> Pair("◆ WAIT", NEUTRAL)
        }
        holder.tvSignal.text = signal
        holder.tvSignal.setTextColor(Color.parseColor(color))

        // Confidence
        holder.tvConfidence.text = "${scan.confidence}%"
        holder.tvConfidence.setTextColor(Color.parseColor(color))

        // Timeframe
        holder.tvTimeframe.text = scan.timeframe.uppercase()

        // Patterns
        val patterns = parsePatterns(scan.patternsJson)
        holder.tvPatterns.text = if (patterns.isEmpty()) "No patterns" else patterns.joinToString(" • ")

        // Levels
        val hasLevels = !scan.support.isNullOrBlank() || !scan.resistance.isNullOrBlank()
        if (hasLevels) {
            holder.tvLevels.visibility = View.VISIBLE
            holder.tvLevels.text = buildString {
                scan.support?.let { append("S: $it  ") }
                scan.resistance?.let { append("R: $it") }
            }
        } else {
            holder.tvLevels.visibility = View.GONE
        }

        // Bias
        holder.tvBias.text = "\"${scan.bias}\""

        // Setup line — hidden for pre-v2 rows, which never captured one.
        val setupParts = buildList {
            scan.pair?.takeIf { it.isNotBlank() }?.let { add(it) }
            scan.strategyUsed?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val prices = buildList {
            scan.entry?.takeIf { it.isNotBlank() }?.let { add("E $it") }
            scan.stopLoss?.takeIf { it.isNotBlank() }?.let { add("SL $it") }
            scan.takeProfit?.takeIf { it.isNotBlank() }?.let { add("TP $it") }
            scan.rrRatio?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        if (setupParts.isEmpty() && prices.isEmpty()) {
            holder.tvSetup.visibility = View.GONE
        } else {
            holder.tvSetup.visibility = View.VISIBLE
            holder.tvSetup.text = listOf(
                setupParts.joinToString(" · "),
                prices.joinToString("  ")
            ).filter { it.isNotBlank() }.joinToString("   ")
        }

        // Outcome chip. Muted while pending so a graded record stands out.
        val outcome = scan.scanOutcome
        holder.btnOutcome.text = outcome.label
        holder.btnOutcome.setTextColor(
            Color.parseColor(
                when (outcome) {
                    ScanOutcome.WIN -> BULLISH
                    ScanOutcome.LOSS -> BEARISH
                    ScanOutcome.SKIPPED -> NEUTRAL
                    ScanOutcome.PENDING -> MUTED
                }
            )
        )
        holder.btnOutcome.alpha = if (outcome == ScanOutcome.PENDING) 0.7f else 1f

        // Date
        holder.tvDate.text = DATE_FORMAT.format(Date(scan.timestamp))

        // Clicks
        holder.itemView.setOnClickListener { onItemClick(scan) }
        holder.btnDelete.setOnClickListener { onDeleteClick(scan) }
        holder.btnOutcome.setOnClickListener { onOutcomeClick(scan) }
    }

    /**
     * Rebuild the full result so tapping a history row reopens the same screen
     * the scan originally produced. Pre-v2 rows still return null setup fields —
     * that data was never captured and cannot be invented.
     */
    fun toScanResult(entity: ChartScanEntity): ScanResult = ScanResult(
        trend        = entity.trend,
        confidence   = entity.confidence,
        patterns     = parsePatterns(entity.patternsJson),
        support      = entity.support,
        resistance   = entity.resistance,
        bias         = entity.bias,
        timeframe    = entity.timeframe,
        entry        = entity.entry,
        stopLoss     = entity.stopLoss,
        takeProfit   = entity.takeProfit,
        rrRatio      = entity.rrRatio,
        strategy     = entity.strategyNote,
        pair         = entity.pair,
        strategyUsed = entity.strategyUsed,
        brokerSymbol = entity.pair
    )
}
