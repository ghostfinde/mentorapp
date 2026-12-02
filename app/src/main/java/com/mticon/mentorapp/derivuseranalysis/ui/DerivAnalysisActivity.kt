package com.mticon.mentorapp.derivuseranalysis.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.mticon.mentorapp.R
import com.mticon.mentorapp.derivuseranalysis.annotation.AnnotationLayer
import com.mticon.mentorapp.derivuseranalysis.annotation.DEFAULT_OFF_LAYERS
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.data.MarketCategory
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe
import com.mticon.mentorapp.derivuseranalysis.engine.TradeSetup
import com.mticon.mentorapp.derivuseranalysis.render.AnalysisChartView
import com.mticon.mentorapp.SubscriptionActivity
import com.mticon.mentorapp.utils.SubscriptionManager
import kotlinx.coroutines.launch
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.derivuseranalysis.alerts.SetupAlerts
import com.mticon.mentorapp.derivuseranalysis.data.CandleRepository
import com.mticon.mentorapp.derivuseranalysis.data.Watchlist
import com.mticon.mentorapp.derivuseranalysis.engine.MultiTimeframe
import com.mticon.mentorapp.utils.ViewShare
import com.mticon.mentorapp.utils.tapHaptic
import kotlinx.coroutines.Job

/**
 * The Pair Analysis screen.
 *
 * Pick a market and a timeframe, get an annotated chart, structural trade
 * geometry, and a scannable read.
 *
 * Rotation is handled by the framework: the ViewModel survives, the chart view
 * restores its own zoom and pan, and a layout-land variant gives the chart the
 * extra width. Nothing here needs to know which orientation it is in.
 *
 * REPLACE UnlockedEntitlements with the ScanManager adapter before shipping.
 */
class DerivAnalysisActivity : AppCompatActivity() {

    /**
     * Held as a field so onResume and the checkout result can invalidate its
     * cache. The ViewModel gets this same instance, so a refresh here is
     * immediately visible to the pipeline.
     */
    private val entitlements: SubscriptionEntitlements by lazy {
        SubscriptionEntitlements(SubscriptionManager(this))
    }

    private val viewModel: AnalysisViewModel by viewModels {
        AnalysisViewModel.Factory(
            entitlements = entitlements,
            // Same key the chart scanner uses, from the one holder that owns it.
            // NarrationProvider still falls back to the on-device template if the
            // call fails, so a dead key degrades the prose and nothing else.
            context = applicationContext
        )
    }

    /**
     * Launched with EXTRA_FROM_LICENSE so SubscriptionActivity returns a
     * result and finishes back to here. Without it, a successful payment runs
     * navigateToApp(), which clears the task and drops the user in
     * ManageLicensesActivity having lost their place.
     */
    private val subscriptionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        entitlements.refresh()
        if (entitlements.canRunAnalysis()) viewModel.run()
    }

    private lateinit var chartView: AnalysisChartView
    private lateinit var marketButton: Button
    private lateinit var timeframeButton: Button
    private lateinit var refreshButton: ImageButton
    private lateinit var layerChips: ChipGroup
    private lateinit var indicatorChips: ChipGroup
    private lateinit var collapseButton: ImageButton
    private lateinit var chipScroll: View
    private lateinit var indicatorScroll: View
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var contentGroup: View
    private lateinit var shareButton: MaterialCardView
    private lateinit var paywall: View
    private lateinit var paywallMessage: TextView
    private lateinit var paywallButton: MaterialButton
    private lateinit var watchlistButton: ImageButton
    private lateinit var mtfButton: MaterialButton
    private lateinit var mtfHeadline: TextView
    private lateinit var mtfDetail: TextView

    private val watchlist by lazy { Watchlist(this) }

    /** Cancelled when the market changes so a stale check cannot land late. */
    private var mtfJob: Job? = null

    private lateinit var panelBinder: ResultPanelBinder
    private lateinit var panelViews: ResultPanelBinder.Views

    private val chipsByLayer = mutableMapOf<AnnotationLayer, Chip>()

    /** User's choice for trade levels, kept across analyses and rotation. */
    private var tradeLevelsVisible = true

    /** Chart collapsed so the panel gets the full screen. */
    private var chartCollapsed = false

    private var currentReady: AnalysisUiState.Ready? = null
    private val currentSetup: TradeSetup? get() = currentReady?.setup

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_deriv_analysis)

        tradeLevelsVisible = savedInstanceState?.getBoolean(STATE_TRADE_VISIBLE, true) ?: true
        chartCollapsed = savedInstanceState?.getBoolean(STATE_CHART_COLLAPSED, false) ?: false

        bindViews()
        buildChips()
        wireControls()
        observeState()

        if (savedInstanceState == null) viewModel.run()
    }

    /**
     * A subscription can be bought elsewhere in the app, or expire while this
     * screen sits in the background, so the check is re-run on every return
     * rather than only on create.
     */
    override fun onResume() {
        super.onResume()
        val wasLocked = viewModel.state.value is AnalysisUiState.Locked
        entitlements.refresh()
        if (wasLocked && entitlements.canRunAnalysis()) viewModel.run()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_TRADE_VISIBLE, tradeLevelsVisible)
        outState.putBoolean(STATE_CHART_COLLAPSED, chartCollapsed)
    }

    private fun bindViews() {
        chartView = findViewById(R.id.analysis_chart)
        marketButton = findViewById(R.id.analysis_market_button)
        timeframeButton = findViewById(R.id.analysis_timeframe_button)
        refreshButton = findViewById(R.id.analysis_refresh_button)
        layerChips = findViewById(R.id.analysis_layer_chips)
        indicatorChips = findViewById(R.id.analysis_indicator_chips)
        collapseButton = findViewById(R.id.analysis_collapse_button)
        chipScroll = findViewById(R.id.analysis_chip_scroll)
        indicatorScroll = findViewById(R.id.analysis_indicator_scroll)
        progressBar = findViewById(R.id.analysis_progress)
        statusText = findViewById(R.id.analysis_status)
        contentGroup = findViewById(R.id.analysis_content)
        shareButton = findViewById(R.id.analysis_share_button)
        paywall = findViewById(R.id.analysis_paywall)
        paywallMessage = findViewById(R.id.analysis_paywall_message)
        paywallButton = findViewById(R.id.analysis_paywall_button)
        watchlistButton = findViewById(R.id.analysis_watchlist_button)
        mtfButton = findViewById(R.id.analysis_mtf_button)
        mtfHeadline = findViewById(R.id.analysis_mtf_headline)
        mtfDetail = findViewById(R.id.analysis_mtf_detail)

        panelBinder = ResultPanelBinder(this)
        panelViews = ResultPanelBinder.Views(contentGroup)

        panelBinder.bindBrokers(panelViews, ::openBroker)
    }

    /**
     * One chip per layer, built from the enum so adding a layer adds a chip.
     *
     * TRADE_LEVELS gets a custom handler rather than a custom chip: the same
     * toggle drives the chart overlay AND the panel card, so the user never
     * ends up with TP drawn on the chart but the card hidden, or the reverse.
     */
    private fun buildChips() {
        AnnotationLayer.entries.forEach { layer ->
            val isTradeLayer = layer == AnnotationLayer.TRADE_LEVELS

            // Indicator layers start off. They are an alternative reading of
            // the chart, not an addition to the structural one, and switching
            // all three on by default buries the candles under arrows.
            val startsOn = when {
                isTradeLayer -> tradeLevelsVisible
                layer in DEFAULT_OFF_LAYERS -> false
                else -> true
            }

            val chip = Chip(this).apply {
                text = layer.label
                isCheckable = true
                isChecked = startsOn
                setOnCheckedChangeListener { _, checked ->
                    viewModel.setLayerVisible(layer, checked)
                    chartView.setLayerVisible(layer, checked)
                    if (isTradeLayer) {
                        tradeLevelsVisible = checked
                        applyTradeVisibility()
                    }
                }
            }
            chipsByLayer[layer] = chip

            // Two rows. Nine chips in one strip pushed the indicator layers
            // permanently off the right edge, which hid the feature entirely.
            if (layer in DEFAULT_OFF_LAYERS) {
                indicatorChips.addView(chip)
            } else {
                layerChips.addView(chip)
            }
        }
    }

    private fun wireControls() {
        marketButton.setOnClickListener { showMarketPicker() }
        timeframeButton.setOnClickListener { showTimeframePicker() }
        refreshButton.setOnClickListener { viewModel.refresh() }
        collapseButton.setOnClickListener {
            chartCollapsed = !chartCollapsed
            applyChartCollapse()
        }
        applyChartCollapse()
        shareButton.setOnClickListener { shareAnalysis() }
        watchlistButton.setOnClickListener { toggleWatchlist() }
        mtfButton.setOnClickListener { runMultiTimeframe() }
        paywallButton.setOnClickListener { openSubscription() }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.symbol.collect {
                        marketButton.text = it.display
                        refreshWatchlistIcon()
                        // The previous verdict was for a different market.
                        clearMultiTimeframe()
                    }
                }
                launch { viewModel.timeframe.collect { timeframeButton.text = it.label } }
                launch { viewModel.state.collect(::render) }
            }
        }
    }

    // ----------------------------------------------------------------------

    private fun render(state: AnalysisUiState) {
        when (state) {
            is AnalysisUiState.Idle -> {
                currentReady = null
                hidePaywall()
                progressBar.visibility = View.GONE
                contentGroup.visibility = View.GONE
                statusText.visibility = View.GONE
            }

            is AnalysisUiState.Loading -> {
                hidePaywall()
                progressBar.visibility = View.VISIBLE
                statusText.visibility = View.VISIBLE
                statusText.text = state.message
            }

            is AnalysisUiState.Ready -> {
                currentReady = state
                hidePaywall()

                progressBar.visibility = View.GONE
                statusText.visibility = View.GONE
                contentGroup.visibility = View.VISIBLE

                chartView.setData(state.candles, state.annotations, state.result.symbol)
                chipsByLayer.forEach { (layer, chip) ->
                    chartView.setLayerVisible(layer, chip.isChecked)
                }

                applyChartCollapse()

                panelBinder.bind(
                    views = panelViews,
                    result = state.result,
                    candles = state.candles,
                    narration = state.narration,
                    setup = state.setup,
                    confluence = state.confluence
                )
                applyTradeVisibility()
            }

            is AnalysisUiState.Error -> {
                currentReady = null
                hidePaywall()
                progressBar.visibility = View.GONE
                contentGroup.visibility = View.GONE
                statusText.visibility = View.VISIBLE
                statusText.text = state.message
            }

            is AnalysisUiState.Locked -> {
                currentReady = null
                showPaywall(state.message)
            }
        }
    }

    /**
     * Covers the screen below the toolbar. The chart, chips and panel are all
     * hidden rather than merely obscured — a locked user should not see a
     * flash of the analysis behind the paywall on a slow frame.
     *
     * The toolbar stays so back navigation and the market label remain, which
     * keeps the screen feeling like a locked feature rather than an error.
     */
    private fun showPaywall(message: String) {
        paywall.visibility = View.VISIBLE
        paywallMessage.text = "$message One subscription unlocks it along with " +
                "every other premium feature."

        chartView.visibility = View.GONE
        chipScroll.visibility = View.GONE
        indicatorScroll.visibility = View.GONE
        contentGroup.visibility = View.GONE
        progressBar.visibility = View.GONE
        statusText.visibility = View.GONE
    }

    private fun hidePaywall() {
        if (paywall.visibility == View.GONE) return
        paywall.visibility = View.GONE
        applyChartCollapse()
    }

    private fun openSubscription() {
        val intent = Intent(this, SubscriptionActivity::class.java).apply {
            // Makes SubscriptionActivity return here instead of clearing the
            // task on success. See subscriptionLauncher above.
            putExtra(SubscriptionActivity.EXTRA_FROM_LICENSE, true)
        }
        try {
            subscriptionLauncher.launch(intent)
        } catch (e: Exception) {
            UiFeedback.info(this, "Subscription screen unavailable")
        }
    }

    /**
     * Hides the chart and its layer chips so the panel gets the whole screen.
     *
     * The chips go with it deliberately — they only control chart overlays, so
     * leaving them visible above a hidden chart gives the user controls that
     * appear to do nothing.
     *
     * GONE rather than height 0 so ConstraintLayout collapses the space and
     * the panel actually expands into it.
     */
    private fun applyChartCollapse() {
        val visibility = if (chartCollapsed) View.GONE else View.VISIBLE
        chartView.visibility = visibility
        chipScroll.visibility = visibility
        indicatorScroll.visibility = visibility

        collapseButton.setImageResource(
            if (chartCollapsed) android.R.drawable.arrow_down_float
            else android.R.drawable.arrow_up_float
        )
        collapseButton.contentDescription =
            if (chartCollapsed) "Show chart" else "Collapse chart"
    }

    /**
     * The empty-state message follows the same toggle. Hiding the card but
     * leaving "no clean scenario" on screen would be confusing.
     */
    private fun applyTradeVisibility() {
        val hasSetup = currentSetup != null
        panelViews.tradeCard.visibility =
            if (tradeLevelsVisible && hasSetup) View.VISIBLE else View.GONE
        panelViews.tradeEmpty.visibility =
            if (tradeLevelsVisible && !hasSetup) View.VISIBLE else View.GONE
    }

    // ----------------------------------------------------------------------

    private fun shareAnalysis() {
        val ready = currentReady ?: return

        val subject = "${ready.result.symbol.display} ${ready.result.timeframe.label} analysis"
        val body = buildShareText(ready.result, ready.narration, ready.setup)

        // Prefer the annotated chart: the levels and zones ARE the analysis, and
        // a wall of text loses all of it. Falls back to text when the chart
        // cannot be captured (zero-sized while collapsed, or out of memory).
        val fileName = "analysis_${ready.result.symbol.code}_${ready.result.timeframe.label}"
        val shared = if (chartView.width > 0 && chartView.height > 0) {
            ViewShare.shareView(this, chartView, fileName, subject, body)
        } else {
            false
        }
        if (shared) return

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }

        try {
            startActivity(Intent.createChooser(intent, "Share analysis"))
        } catch (e: Exception) {
            UiFeedback.error(this, "No app available to share to")
        }
    }

    // ----------------------------------------------------------------------
    // Watchlist
    // ----------------------------------------------------------------------

    private fun toggleWatchlist() {
        val symbol = viewModel.symbol.value

        if (!watchlist.contains(symbol) && watchlist.isFull()) {
            UiFeedback.error(this, getString(R.string.watchlist_full, Watchlist.MAX_ENTRIES))
            return
        }

        val nowPinned = watchlist.toggle(symbol)
        watchlistButton.tapHaptic()
        refreshWatchlistIcon()

        if (nowPinned && !SetupAlerts.isEnabled(this)) {
            // Pinning is the moment the offer makes sense — the user has just
            // said they care about this market.
            UiFeedback.info(
                this,
                getString(R.string.alert_enable),
                getString(R.string.alerts_title)
            ) { enableAlerts() }
        } else {
            UiFeedback.success(
                this,
                if (nowPinned) getString(R.string.watchlist_add) else getString(R.string.watchlist_remove)
            )
        }
    }

    private fun refreshWatchlistIcon() {
        val pinned = watchlist.contains(viewModel.symbol.value)
        watchlistButton.setImageResource(
            if (pinned) android.R.drawable.btn_star_big_on else android.R.drawable.btn_star_big_off
        )
        watchlistButton.contentDescription =
            getString(if (pinned) R.string.watchlist_remove else R.string.watchlist_add)
    }

    private fun enableAlerts() {
        SetupAlerts.setEnabled(this, true)
        UiFeedback.success(
            this,
            getString(R.string.alert_enabled, SetupAlerts.intervalMinutes(this).toInt())
        )
    }

    // ----------------------------------------------------------------------
    // Multi-timeframe
    // ----------------------------------------------------------------------

    private fun clearMultiTimeframe() {
        mtfJob?.cancel()
        mtfHeadline.visibility = View.GONE
        mtfDetail.visibility = View.GONE
        mtfButton.isEnabled = true
        mtfButton.setText(R.string.mtf_run)
    }

    /**
     * Runs H4 / H1 / M15 for the current market and reports whether they agree.
     *
     * Uses its own repository instance rather than the ViewModel's so a slow
     * three-leg check cannot delay an ordinary refresh the user triggers while
     * it is running. The legs share the engine, so the verdict can never
     * contradict what the main screen shows for the same timeframe.
     */
    private fun runMultiTimeframe() {
        val symbol = viewModel.symbol.value

        mtfJob?.cancel()
        mtfButton.isEnabled = false
        mtfButton.text = getString(R.string.mtf_checking)

        mtfJob = lifecycleScope.launch {
            val repository = CandleRepository()
            try {
                val verdict = MultiTimeframe.analyze(repository, symbol)

                mtfHeadline.visibility = View.VISIBLE
                mtfDetail.visibility = View.VISIBLE
                mtfHeadline.text = verdict.headline

                mtfDetail.text = verdict.legs.joinToString("\n") { leg ->
                    val label = leg.timeframe.label.uppercase()
                    when {
                        leg.error != null -> "$label — unavailable"
                        leg.confluence == null -> "$label — no read"
                        else -> "$label — ${leg.confluence.headline}"
                    }
                }
            } catch (e: Exception) {
                UiFeedback.error(this@DerivAnalysisActivity, "Multi-timeframe check failed")
            } finally {
                repository.close()
                mtfButton.isEnabled = true
                mtfButton.setText(R.string.mtf_run)
            }
        }
    }

    private fun openBroker(broker: BrokerOffer) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(broker.url)))
        } catch (e: ActivityNotFoundException) {
            UiFeedback.error(this, "No browser available")
        }
    }

    // ----------------------------------------------------------------------

    /**
     * Two-step picker: category, then market. A flat list of every symbol is a
     * long scroll on a phone, and the split also makes the synthetics
     * discoverable rather than buried under the majors.
     */
    private fun showMarketPicker() {
        val grouped = DerivSymbols.BY_CATEGORY
        val categories = grouped.keys.toList()
        val labels = categories.map { it.label }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(R.string.analysis_pick_market)
            .setItems(labels) { _, index ->
                showSymbolPicker(categories[index], grouped[categories[index]].orEmpty())
            }
            .show()
    }

    private fun showSymbolPicker(category: MarketCategory, symbols: List<DerivSymbol>) {
        if (symbols.isEmpty()) return

        AlertDialog.Builder(this)
            .setTitle(category.label)
            .setItems(symbols.map { it.display }.toTypedArray()) { _, index ->
                viewModel.selectSymbol(symbols[index])
            }
            .show()
    }

    private fun showTimeframePicker() {
        val timeframes = Timeframe.DEFAULT_SET

        AlertDialog.Builder(this)
            .setTitle(R.string.analysis_pick_timeframe)
            .setItems(timeframes.map { it.label }.toTypedArray()) { _, index ->
                viewModel.selectTimeframe(timeframes[index])
            }
            .show()
    }

    companion object {
        const val EXTRA_SYMBOL_CODE = "extra_symbol_code"
        const val EXTRA_TIMEFRAME = "extra_timeframe"

        private const val STATE_TRADE_VISIBLE = "tradeLevelsVisible"
        private const val STATE_CHART_COLLAPSED = "chartCollapsed"
    }
}