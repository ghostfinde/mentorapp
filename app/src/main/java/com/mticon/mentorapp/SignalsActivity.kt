package com.mticon.mentorapp

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mticon.mentorapp.utils.SignalHistoryManager
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.UiFeedback
import android.content.Intent
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.mticon.mentorapp.utils.tapHaptic
import android.view.Menu
import android.view.MenuItem
import com.mticon.mentorapp.journal.JournalActivity
import com.mticon.mentorapp.settings.SettingsActivity

/**
 * Activity to display trading signal history
 */
class SignalsActivity : AppCompatActivity() {

    private val TAG = "SignalsActivity"

    private lateinit var signalHistoryManager: SignalHistoryManager
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: SignalAdapter
    private lateinit var emptyView: View
    private lateinit var signalCountText: TextView
    private lateinit var swipeRefresh: SwipeRefreshLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_signals)

        // Initialize manager
        signalHistoryManager = SignalHistoryManager(this)

        // Setup toolbar
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Trading Signals"

        // Apply theme
        applyTheme()

        // Initialize views
        recyclerView = findViewById(R.id.signals_recycler_view)
        emptyView = findViewById(R.id.empty_signals_view)
        signalCountText = findViewById(R.id.signal_count_text)
        swipeRefresh = findViewById(R.id.signals_swipe_refresh)

        // Signals arrive from a background poller, so the list can be stale while
        // the screen is open. Pull-to-refresh is the gesture users already try.
        swipeRefresh.setColorSchemeColors(ThemeHelper.getThemeColor(this, "primary"))
        swipeRefresh.setOnRefreshListener { loadSignals() }

        // An empty list is the moment to point at the setup step that fills it.
        findViewById<View>(R.id.empty_signals_action)?.setOnClickListener {
            it.tapHaptic()
            runCatching { startActivity(Intent(this, PairsActivity::class.java)) }
                .onFailure { UiFeedback.error(this, "Pairs activity not available") }
        }

        // Setup RecyclerView
        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = SignalAdapter()
        recyclerView.adapter = adapter

        // Setup clear button
        findViewById<CardView>(R.id.clear_history_button).setOnClickListener {
            showClearHistoryDialog()
        }

        // Load signals
        loadSignals()
    }

    override fun onResume() {
        super.onResume()
        loadSignals() // Refresh signals when returning to activity
    }

    private fun applyTheme() {
        val rootView = findViewById<View>(R.id.signals_root)
        ThemeHelper.applyThemeToActivity(this, rootView)

        // Apply theme to toolbar
        findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)?.let {
            it.setBackgroundColor(ThemeHelper.getThemeColor(this, "primary"))
        }

        // Apply theme to clear button
        findViewById<CardView>(R.id.clear_history_button)?.let {
            ThemeHelper.applyThemeToButton(this, it)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_signals, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_journal -> {
            startActivity(Intent(this, JournalActivity::class.java)); true
        }
        R.id.action_settings -> {
            startActivity(Intent(this, SettingsActivity::class.java)); true
        }
        android.R.id.home -> {
            finish(); true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun loadSignals() {
        val signals = signalHistoryManager.getAllSignals()
        swipeRefresh.isRefreshing = false

        Log.d(TAG, "Loading ${signals.size} signals")

        if (signals.isEmpty()) {
            // Show empty view
            emptyView.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
            signalCountText.text = "No signals yet"
        } else {
            // Show signals
            emptyView.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            signalCountText.text = "${signals.size} signal${if (signals.size != 1) "s" else ""}"
            adapter.updateSignals(signals)
        }
    }

    private fun showClearHistoryDialog() {
        AlertDialog.Builder(this)
            .setTitle("Clear Signal History")
            .setMessage("Are you sure you want to delete all signal history? This cannot be undone.")
            .setPositiveButton("Clear") { _, _ ->
                signalHistoryManager.clearHistory()
                loadSignals()
                UiFeedback.info(this, "Signal history cleared")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    /**
     * RecyclerView Adapter for signals
     */
    inner class SignalAdapter : RecyclerView.Adapter<SignalAdapter.SignalViewHolder>() {

        private var signals: List<SignalHistoryManager.SignalHistory> = emptyList()

        fun updateSignals(newSignals: List<SignalHistoryManager.SignalHistory>) {
            signals = newSignals
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SignalViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_signal, parent, false)
            return SignalViewHolder(view)
        }

        override fun onBindViewHolder(holder: SignalViewHolder, position: Int) {
            holder.bind(signals[position])
        }

        override fun getItemCount(): Int = signals.size

        /**
         * ViewHolder for signal items
         */
        inner class SignalViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

            private val symbolText: TextView = itemView.findViewById(R.id.signal_symbol)
            private val directionText: TextView = itemView.findViewById(R.id.signal_direction)
            private val priceText: TextView = itemView.findViewById(R.id.signal_price)
            private val tpText: TextView = itemView.findViewById(R.id.signal_tp)
            private val slText: TextView = itemView.findViewById(R.id.signal_sl)
            private val timeText: TextView = itemView.findViewById(R.id.signal_time)
            private val commentText: TextView = itemView.findViewById(R.id.signal_comment)
            private val cardView: CardView = itemView.findViewById(R.id.signal_card)
            private val directionRail: View = itemView.findViewById(R.id.signal_direction_rail)

            fun bind(signal: SignalHistoryManager.SignalHistory) {
                symbolText.text = signal.symbol

                val isBuy = signal.type.equals("BUY", ignoreCase = true)
                directionText.text = signal.type.uppercase()

                // One colour drives the pill and the accent rail, so the row's
                // direction is readable from the edge of the screen without
                // reading a word of it.
                val directionColor = ContextCompat.getColor(
                    itemView.context,
                    if (isBuy) R.color.green_success else R.color.red_button
                )

                // Tinting the background rather than swapping drawables keeps
                // one shape resource for both directions.
                directionText.background?.mutate()?.setTint(directionColor)
                directionRail.setBackgroundColor(directionColor)

                // Bare numbers. The layout owns the ENTRY / TAKE PROFIT / STOP
                // LOSS labels — prefixing them here as well is what produced
                // "TP: TP: 1.38152" in the shipped build.
                priceText.text = formatPrice(signal.price)
                tpText.text = formatPrice(signal.tp)
                slText.text = formatPrice(signal.sl)

                timeText.text = signal.formattedTime

                if (!signal.comment.isNullOrEmpty()) {
                    commentText.visibility = View.VISIBLE
                    commentText.text = signal.comment
                } else {
                    commentText.visibility = View.GONE
                }
            }

            /**
             * Five decimals suits FX, and badly misreads everything else — gold
             * at "2410.50000" and an index at "38250.00000" are noise dressed as
             * precision. Scaled to the instrument instead.
             */
            private fun formatPrice(price: Double): String {
                if (price <= 0.0) return "—"
                val decimals = when {
                    price >= 1000.0 -> 2     // indices, BTC
                    price >= 100.0  -> 3     // JPY pairs, gold
                    price >= 10.0   -> 4
                    else            -> 5     // FX majors
                }
                return String.format(java.util.Locale.US, "%.${decimals}f", price)
            }
        }
    }
}