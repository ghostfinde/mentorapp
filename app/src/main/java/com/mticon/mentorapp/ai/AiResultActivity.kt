package com.mticon.mentorapp.ai

import android.animation.ValueAnimator
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.MetaTraderActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.execution.TradeExecutionRouter
import com.mticon.mentorapp.execution.TradeRequest
import com.mticon.mentorapp.models.SymbolPreferences
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.SymbolsManager
import kotlinx.coroutines.launch
import org.json.JSONArray
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.confirmHaptic
import com.mticon.mentorapp.journal.TradeJournal
import com.mticon.mentorapp.journal.TradeSource
import com.mticon.mentorapp.views.ConfidenceGaugeView
import com.mticon.mentorapp.utils.Reveal
import androidx.activity.addCallback
import com.mticon.mentorapp.utils.LicenseValidator

class AiResultActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RESULT     = "scan_result"
        const val EXTRA_SAVE_TO_DB = "save_to_db"
        const val EXTRA_SYMBOL     = "scan_symbol"
        /** Set when the screen was opened from history rather than a fresh scan. */
        const val EXTRA_FROM_HISTORY = "from_history"

        private const val TAG               = "AiResultActivity"
        private const val DEFAULT_AI_LOTS   = 0.01
        private const val DEFAULT_AI_TRADES = 1
        private const val MAX_TRADES        = 100
        private const val REQ_OVERLAY       = 9911
        private const val SUPPORT_EMAIL     = "support@mentorapp.co.za"

        private val PATTERN_EXPLANATIONS = mapOf(
            // Candlestick patterns
            "Hammer"               to "🔨 Bullish reversal. Buyers pushed price back up after sellers drove it down. Look for a green candle next to confirm.",
            "Inverted Hammer"      to "🔨 Potential bullish reversal. Price rejected lower levels. Wait for the next candle to confirm before entering.",
            "Shooting Star"        to "⭐ Bearish reversal. Price was pushed up but sellers rejected it strongly. Red candle next confirms the signal.",
            "Hanging Man"          to "📉 Bearish warning after an uptrend. Sellers are starting to appear. Wait for confirmation before selling.",
            "Doji"                 to "⚖️ Market indecision. Bulls and bears are equal. Wait for the next candle to show clear direction.",
            "Bullish Engulfing"    to "💚 Strong buy signal. A big green candle completely swallowed the previous red — buyers took full control.",
            "Bearish Engulfing"    to "❤️ Strong sell signal. A big red candle completely swallowed the previous green — sellers took full control.",
            "Morning Star"         to "🌅 Powerful 3-candle bullish reversal. Downtrend ended with indecision then a strong green candle.",
            "Evening Star"         to "🌆 Powerful 3-candle bearish reversal. Uptrend ended with indecision then a strong red candle.",
            "Bullish Harami"       to "🤰 Possible bullish reversal. Small green candle inside the previous large red — momentum is slowing.",
            "Bearish Harami"       to "🤰 Possible bearish reversal. Small red candle inside the previous large green — upside fading.",
            "Spinning Top"         to "🌀 Indecision candle. Neither side won. Avoid trading until a clear direction forms.",
            "Marubozu"             to "💪 Strong momentum candle with no wicks. Either pure buyers (green) or pure sellers (red) dominated.",
            "Three White Soldiers" to "🪖 Very bullish. Three strong green candles — buyers firmly in control.",
            "Three Black Crows"    to "🐦 Very bearish. Three strong red candles — sellers firmly in control.",
            "Tweezer Top"          to "🔝 Bearish reversal at resistance. Price failed twice to break higher — expect a drop.",
            "Tweezer Bottom"       to "⬇️ Bullish reversal at support. Price failed twice to break lower — expect a bounce.",
            "Inside Bar"           to "📦 Price consolidating. A breakout above or below signals the next move.",
            "Pin Bar"              to "📌 Strong rejection candle. Long wick shows price was rejected hard from a level.",
            "Piercing Line"        to "🏹 Bullish reversal. Green candle closed above the midpoint of the previous red.",
            "Dark Cloud Cover"     to "☁️ Bearish reversal. Red candle closed below the midpoint of the previous green.",

            // SMC / ICT terms
            "Order Block"          to "📦 An institutional order block — the last opposite-color candle before a strong move. Price often returns here for re-entry.",
            "FVG"                  to "🕳️ Fair Value Gap — a 3-candle imbalance where price moved too fast. Often gets filled before continuation.",
            "BOS"                  to "🔨 Break of Structure — price broke a previous swing point. Confirms the trend direction.",
            "CHoCH"                to "🔄 Change of Character — first sign of trend reversal when price breaks counter-trend structure.",
            "Liquidity Sweep"      to "🌊 Smart money grabbed liquidity above/below a key level before reversing. Strong reversal signal.",

            // Supply / Demand
            "Demand Zone"          to "🟢 An area of strong buying interest. Price tends to bounce when it returns here.",
            "Supply Zone"          to "🔴 An area of strong selling pressure. Price tends to drop when it returns here.",
            "Fresh Zone"           to "✨ An untested zone — historically these have a higher probability of holding.",
            "Tested Zone"          to "🔁 A zone that has already been touched. Weaker than a fresh zone.",

            // Breakout patterns
            "Triangle"             to "🔺 A consolidation pattern. Wait for the breakout direction to confirm the next move.",
            "Flag"                 to "🚩 A continuation pattern after a strong move. Trade in the direction of the prior trend.",
            "Pennant"              to "🎏 Small symmetrical triangle after a sharp move. Continuation pattern.",
            "Range"                to "↔️ Sideways price action between support and resistance. Trade the boundaries or wait for breakout.",
            "Box"                  to "🟦 Rectangular consolidation. Breakout on either side signals next direction.",

            // Trend-following
            "Higher High"          to "📈 New peak above the previous swing high — confirms an uptrend in motion.",
            "Higher Low"           to "📈 New low above the previous swing low — confirms uptrend continuation.",
            "Lower High"           to "📉 New peak below the previous swing high — confirms a downtrend in motion.",
            "Lower Low"            to "📉 New low below the previous swing low — confirms downtrend continuation.",
            "Pullback"             to "↩️ A temporary counter-trend move within a larger trend. Often a strong entry point.",
            "Rejection"            to "🚫 Price tested a level and got pushed away. Strong evidence of that level holding."
        )
    }

    // ─── Views ────────────────────────────────────────────────────────────
    private lateinit var cardSignal: LinearLayout
    private lateinit var tvSignalEmoji: TextView
    private lateinit var tvSignalText: TextView
    private lateinit var tvTimeframe: TextView
    private lateinit var tvSymbolPill: TextView
    private lateinit var tvStrategyPill: TextView
    private lateinit var tvBullPercent: TextView
    private lateinit var tvBearPercent: TextView
    private lateinit var viewBullBar: View
    private lateinit var tvConfidenceLabel: TextView
    private lateinit var gaugeConfidence: ConfidenceGaugeView
    private lateinit var tvBias: TextView
    private lateinit var layoutPatterns: LinearLayout
    private lateinit var tvNoPatterns: TextView
    private lateinit var tvSupportValue: TextView
    private lateinit var tvSupportReason: TextView
    private lateinit var tvResistanceValue: TextView
    private lateinit var tvResistanceReason: TextView
    private lateinit var layoutLevels: View
    private lateinit var layoutTradeSetup: View
    private lateinit var tvSymbolValue: TextView
    private lateinit var tvEntryValue: TextView
    private lateinit var tvEntryReason: TextView
    private lateinit var tvSlValue: TextView
    private lateinit var tvSlReason: TextView
    private lateinit var tvTpValue: TextView
    private lateinit var tvTpReason: TextView
    private lateinit var tvRrValue: TextView
    private lateinit var tvStrategyValue: TextView
    private lateinit var btnExecuteTrade: LinearLayout
    private lateinit var tvExecuteLabel: TextView
    private lateinit var btnShare: LinearLayout
    private lateinit var btnScanAgain: LinearLayout
    private lateinit var btnBack: View
    private lateinit var bottomActionBar: LinearLayout

    // ─── Broker promo tiles ───────────────────────────────────────────────
    private lateinit var cardBrokerJustmarkets: View
    private lateinit var cardBrokerExness: View
    private lateinit var cardBrokerDeriv: View
    private lateinit var cardBrokerHeadway: View

    // ─── State ────────────────────────────────────────────────────────────
    private var symbol: String = ""
    private var currentResult: ScanResult? = null
    private var executed: Boolean = false
    private var fromHistory: Boolean = false
    private lateinit var tvCompare: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ai_result)

        bindViews()
        applyBottomBarInsets()

        symbol = intent.getStringExtra(EXTRA_SYMBOL)?.trim()?.uppercase() ?: ""

        @Suppress("DEPRECATION")
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(EXTRA_RESULT, ScanResult::class.java)
        } else {
            intent.getSerializableExtra(EXTRA_RESULT) as? ScanResult
        }

        currentResult = result

        fromHistory = intent.getBooleanExtra(EXTRA_FROM_HISTORY, false)
        tvCompare = findViewById(R.id.tvCompare)

        result?.let {
            render(it)
            // Look up the previous scan BEFORE inserting this one, otherwise the
            // "previous" row found would be the scan currently on screen.
            showComparisonWithPrevious(it)
            if (intent.getBooleanExtra(EXTRA_SAVE_TO_DB, true)) saveToHistory(it)
        } ?: finish()

        btnBack.setOnClickListener         { finish() }

        // Matching reverse transition, applied to every route out including the
        // system back gesture.
        onBackPressedDispatcher.addCallback(this) {
            finish()
        }
        btnScanAgain.setOnClickListener    { onScanAgainClicked() }
        btnShare.setOnClickListener        { shareResult(currentResult) }
        // Confirm-strength haptic: this button places a real trade.
        btnExecuteTrade.setOnClickListener { it.confirmHaptic(); onExecuteClicked() }

        // Broker promo tile clicks → open detail screen
        cardBrokerJustmarkets.setOnClickListener {
            openBrokerDetail(BrokerDetailActivity.BROKER_JUSTMARKETS)
        }
        cardBrokerExness.setOnClickListener {
            openBrokerDetail(BrokerDetailActivity.BROKER_EXNESS)
        }
        cardBrokerDeriv.setOnClickListener {
            openBrokerDetail(BrokerDetailActivity.BROKER_DERIV)
        }
        cardBrokerHeadway.setOnClickListener {
            openBrokerDetail(BrokerDetailActivity.BROKER_HEADWAY)
        }
        findViewById<View>(R.id.btnScanOfferContact).setOnClickListener { sendScanOfferProof() }

        // Only the brokers the mentor lists (their own sign-up links).
        val t = com.mticon.mentorapp.tenant.TenantBrokers
        if (!t.isListed(this, "JustMarkets")) cardBrokerJustmarkets.visibility = View.GONE
        if (!t.isListed(this, "Exness")) cardBrokerExness.visibility = View.GONE
        if (!t.isListed(this, "Deriv")) cardBrokerDeriv.visibility = View.GONE
        if (!t.isListed(this, "Headway")) cardBrokerHeadway.visibility = View.GONE
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(R.anim.ai_fade_in, R.anim.ai_slide_down_out)
    }

    private fun bindViews() {
        cardSignal         = findViewById(R.id.cardSignal)
        tvSignalEmoji      = findViewById(R.id.tvSignalEmoji)
        tvSignalText       = findViewById(R.id.tvSignalText)
        tvTimeframe        = findViewById(R.id.tvTimeframe)
        tvSymbolPill       = findViewById(R.id.tvSymbolPill)
        tvStrategyPill     = findViewById(R.id.tvStrategyPill)
        tvBullPercent      = findViewById(R.id.tvBullPercent)
        tvBearPercent      = findViewById(R.id.tvBearPercent)
        viewBullBar        = findViewById(R.id.viewBullBar)
        tvConfidenceLabel  = findViewById(R.id.tvConfidenceLabel)
        gaugeConfidence    = findViewById(R.id.gaugeConfidence)
        tvBias             = findViewById(R.id.tvBias)
        layoutPatterns     = findViewById(R.id.layoutPatterns)
        tvNoPatterns       = findViewById(R.id.tvNoPatterns)
        tvSupportValue     = findViewById(R.id.tvSupportValue)
        tvSupportReason    = findViewById(R.id.tvSupportReason)
        tvResistanceValue  = findViewById(R.id.tvResistanceValue)
        tvResistanceReason = findViewById(R.id.tvResistanceReason)
        layoutLevels       = findViewById(R.id.layoutLevels)
        layoutTradeSetup   = findViewById(R.id.layoutTradeSetup)
        tvSymbolValue      = findViewById(R.id.tvSymbolValue)
        tvEntryValue       = findViewById(R.id.tvEntryValue)
        tvEntryReason      = findViewById(R.id.tvEntryReason)
        tvSlValue          = findViewById(R.id.tvSlValue)
        tvSlReason         = findViewById(R.id.tvSlReason)
        tvTpValue          = findViewById(R.id.tvTpValue)
        tvTpReason         = findViewById(R.id.tvTpReason)
        tvRrValue          = findViewById(R.id.tvRrValue)
        tvStrategyValue    = findViewById(R.id.tvStrategyValue)
        btnExecuteTrade    = findViewById(R.id.btnExecuteTrade)
        tvExecuteLabel     = findViewById(R.id.tvExecuteLabel)
        btnShare           = findViewById(R.id.btnShare)
        btnScanAgain       = findViewById(R.id.btnScanAgain)
        btnBack            = findViewById(R.id.btnBack)
        bottomActionBar    = findViewById(R.id.bottomActionBar)

        cardBrokerJustmarkets = findViewById(R.id.cardBrokerJustmarkets)
        cardBrokerExness      = findViewById(R.id.cardBrokerExness)
        cardBrokerDeriv       = findViewById(R.id.cardBrokerDeriv)
        cardBrokerHeadway     = findViewById(R.id.cardBrokerHeadway)
    }

    /** Pushes the bottom bar above the system navigation bar (3-button or gesture). */
    private fun applyBottomBarInsets() {
        val basePadL = bottomActionBar.paddingLeft
        val basePadT = bottomActionBar.paddingTop
        val basePadR = bottomActionBar.paddingRight
        val basePadB = bottomActionBar.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(bottomActionBar) { v, insets ->
            val sysBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(basePadL, basePadT, basePadR, basePadB + sysBars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(bottomActionBar)
    }

    /**
     * Opens an email pre-filled with everything support needs to credit the scans.
     *
     * Pre-filling the licence key and labelling the blanks is the difference
     * between a claim that can be actioned and one that starts a three-message
     * back-and-forth. The credit itself stays manual and server-side — granting
     * scans locally would mean anyone could clear app data and claim again.
     */
    private fun sendScanOfferProof() {
        val licenceKey = runCatching {
            LicenseValidator(this).getActiveLicenseKey()
        }.getOrNull()?.trim().orEmpty()

        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$SUPPORT_EMAIL")
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.offer_email_subject))
            putExtra(Intent.EXTRA_TEXT, getString(R.string.offer_email_body, licenceKey))
        }

        try {
            startActivity(intent)
        } catch (e: Exception) {
            UiFeedback.error(this, getString(R.string.offer_no_email))
        }
    }

    private fun openBrokerDetail(brokerKey: String) {
        Log.d(TAG, "Opening broker detail: $brokerKey")
        try {
            val intent = Intent(this, BrokerDetailActivity::class.java).apply {
                putExtra(BrokerDetailActivity.EXTRA_BROKER_KEY, brokerKey)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open BrokerDetailActivity for $brokerKey", e)
            Toast.makeText(
                this,
                "Could not open broker page: ${e.message}\n" +
                        "Check that BrokerDetailActivity is in AndroidManifest.xml",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    /**
     * "Scan this pair again" when the user arrived from history, plain "back"
     * otherwise.
     *
     * From a fresh scan, finishing already returns to the scanner with the pair
     * still selected. From history, finishing would drop the user back into the
     * list, so the pair is pushed into the scanner's prefs and the scanner is
     * opened directly — the same key the scanner itself writes, so it loads the
     * pair through its normal path rather than a special case.
     */
    private fun onScanAgainClicked() {
        val pair = currentResult?.pair ?: currentResult?.brokerSymbol ?: symbol
        if (fromHistory && !pair.isNullOrBlank()) {
            getSharedPreferences("ai_scanner_prefs", MODE_PRIVATE)
                .edit().putString("last_symbol", pair.uppercase()).apply()
            startActivity(Intent(this, AiChartScanActivity::class.java))
        }
        finish()
    }

    /**
     * Shows how this read differs from the last one for the same pair.
     *
     * A flipped trend on the same pair is the single most useful thing history
     * can tell someone, and it is invisible when each scan is only ever viewed
     * on its own. Silent when there is no prior scan or no pair recorded — an
     * empty comparison box is worse than none.
     */
    private fun showComparisonWithPrevious(result: ScanResult) {
        val pair = (result.pair ?: result.brokerSymbol ?: symbol)?.takeIf { it.isNotBlank() } ?: return

        lifecycleScope.launch {
            val previous = runCatching {
                AiDatabase.getInstance(this@AiResultActivity).chartScanDao().latestForPair(pair)
            }.getOrNull() ?: return@launch

            val ageMillis = System.currentTimeMillis() - previous.timestamp
            val ageText = when {
                ageMillis < 60 * 60 * 1000 -> "${ageMillis / (60 * 1000)}m ago"
                ageMillis < 24 * 60 * 60 * 1000 -> "${ageMillis / (60 * 60 * 1000)}h ago"
                else -> "${ageMillis / (24 * 60 * 60 * 1000)}d ago"
            }

            val flipped = !previous.trend.equals(result.trend, ignoreCase = true)
            val headline = if (flipped) {
                "⚠ Direction changed: ${previous.trend.uppercase()} → ${result.trend.uppercase()}"
            } else {
                "Same read as last time (${result.trend.uppercase()})"
            }

            val confidenceDelta = result.confidence - previous.confidence
            val confidenceText = when {
                confidenceDelta > 0 -> "confidence +$confidenceDelta%"
                confidenceDelta < 0 -> "confidence $confidenceDelta%"
                else -> "confidence unchanged"
            }

            tvCompare.visibility = View.VISIBLE
            tvCompare.text = "$headline\nPrevious scan $ageText on $pair · $confidenceText"
        }
    }

    private fun saveToHistory(result: ScanResult) {
        lifecycleScope.launch {
            try {
                AiDatabase.getInstance(this@AiResultActivity).chartScanDao().insertScan(
                    ChartScanEntity(
                        trend        = result.trend,
                        confidence   = result.confidence,
                        patternsJson = JSONArray(result.patterns).toString(),
                        support      = result.support,
                        resistance   = result.resistance,
                        bias         = result.bias,
                        timeframe    = result.timeframe,
                        // The setup, not just the read. Without these the history
                        // screen cannot show what the scan actually told you to do,
                        // and the win-rate stats have nothing to grade.
                        pair         = result.pair ?: result.brokerSymbol,
                        strategyUsed = result.strategyUsed,
                        entry        = result.entry,
                        stopLoss     = result.stopLoss,
                        takeProfit   = result.takeProfit,
                        rrRatio      = result.rrRatio,
                        strategyNote = result.strategy
                    )
                )
            } catch (e: Exception) { /* silent */ }
        }
    }

    // ─── RENDER ───────────────────────────────────────────────────────────

    private fun render(result: ScanResult) {
        renderSignalCard(result)
        renderBattleBar(result)
        tvBias.text = "\"${result.bias}\""
        renderPatterns(result)
        renderKeyLevels(result)
        renderTradeSetup(result)
        renderExecuteButton(result)

        // Bring the blocks in one beat apart, in reading order. Run after the
        // content is bound so anything hidden for this result (no setup, no
        // patterns) is skipped rather than animating an empty gap.
        cardSignal.post {
            Reveal.stagger(
                cardSignal,
                tvBias,
                tvCompare,
                findViewById(R.id.scrollPatterns),
                layoutLevels,
                layoutTradeSetup,
                btnExecuteTrade
            )
        }
    }

    private fun renderSignalCard(result: ScanResult) {
        val (emoji, label, textColor, bgRes) = when (result.trend.uppercase()) {
            "BULLISH" -> Quad("🟢", "BUY",  "#00FF88", R.drawable.bg_signal_bullish)
            "BEARISH" -> Quad("🔴", "SELL", "#FF3D6B", R.drawable.bg_signal_bearish)
            else      -> Quad("🟡", "WAIT", "#FFD600", R.drawable.bg_signal_ranging)
        }
        tvSignalEmoji.text = emoji
        tvSignalText.text  = label
        tvSignalText.setTextColor(android.graphics.Color.parseColor(textColor))
        cardSignal.setBackgroundResource(bgRes)
        tvTimeframe.text = getString(R.string.scanner_timeframe_result, chartTimeframeName(result.timeframe))

        // Symbol pill
        if (symbol.isNotEmpty()) {
            tvSymbolPill.visibility = View.VISIBLE
            tvSymbolPill.text       = symbol
        } else {
            tvSymbolPill.visibility = View.GONE
        }

        // Strategy pill
        val strategyName = result.strategyUsed
        if (!strategyName.isNullOrBlank()) {
            tvStrategyPill.visibility = View.VISIBLE
            tvStrategyPill.text       = strategyName
        } else {
            tvStrategyPill.visibility = View.GONE
        }
    }

    private fun renderBattleBar(result: ScanResult) {
        val bullPct = when (result.trend.uppercase()) {
            "BULLISH" -> result.confidence
            "BEARISH" -> 100 - result.confidence
            else      -> 50
        }
        val bearPct = 100 - bullPct

        tvBullPercent.text     = "$bullPct%"
        tvBearPercent.text     = "$bearPct%"
        tvConfidenceLabel.text = getString(R.string.scanner_confidence_result, result.confidence)

        // Same number the caption held, drawn as a gauge that counts up.
        gaugeConfidence.setConfidence(result.confidence)
        gaugeConfidence.contentDescription = tvConfidenceLabel.text

        viewBullBar.post {
            val parentWidth = (viewBullBar.parent as FrameLayout).width
            val targetWidth = (parentWidth * bullPct / 100f).toInt()
            ValueAnimator.ofInt(0, targetWidth).apply {
                duration      = 900
                interpolator  = DecelerateInterpolator()
                addUpdateListener { animator ->
                    val lp = viewBullBar.layoutParams
                    lp.width = animator.animatedValue as Int
                    viewBullBar.layoutParams = lp
                }
                start()
            }
        }
    }

    private fun renderPatterns(result: ScanResult) {
        if (result.patterns.isEmpty()) {
            tvNoPatterns.visibility = View.VISIBLE
            return
        }
        tvNoPatterns.visibility = View.GONE
        result.patterns.forEach { pattern ->
            val chip = TextView(this).apply {
                text       = pattern
                textSize   = 12f
                setTextColor(getColor(R.color.ai_accent_cyan))
                setPadding(28, 14, 28, 14)
                background = getDrawable(R.drawable.bg_ai_pill_cyan)
                gravity    = Gravity.CENTER
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).also { it.setMargins(0, 0, 16, 0) }
                layoutParams = lp
                isClickable  = true
                isFocusable  = true
                setOnClickListener { showPatternExplanation(pattern) }
            }
            layoutPatterns.addView(chip)
        }
    }

    private fun showPatternExplanation(pattern: String) {
        val msg = PATTERN_EXPLANATIONS[pattern]
            ?: "A pattern detected by the AI. Search \"$pattern\" to learn more."
        AlertDialog.Builder(this)
            .setTitle(pattern)
            .setMessage(msg)
            .setPositiveButton("Got it", null)
            .show()
            .also { dialog ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                    ?.setTextColor(getColor(R.color.ai_accent_cyan))
            }
    }

    private fun renderKeyLevels(result: ScanResult) {
        val has = !result.support.isNullOrBlank() || !result.resistance.isNullOrBlank()
        layoutLevels.visibility = if (has) View.VISIBLE else View.GONE

        tvSupportValue.text    = result.support    ?: "—"
        tvResistanceValue.text = result.resistance ?: "—"

        applyReason(tvSupportReason,    result.supportReason)
        applyReason(tvResistanceReason, result.resistanceReason)
    }

    private fun renderTradeSetup(result: ScanResult) {
        val hasSetup = listOf(result.entry, result.stopLoss, result.takeProfit)
            .any { !it.isNullOrBlank() }

        layoutTradeSetup.visibility = if (hasSetup) View.VISIBLE else View.GONE
        if (!hasSetup) return

        tvSymbolValue.text = symbol.ifBlank { "—" }
        tvEntryValue.text  = result.entry      ?: "—"
        tvSlValue.text     = result.stopLoss   ?: "—"
        tvTpValue.text     = result.takeProfit ?: "—"

        applyReason(tvEntryReason, result.entryReason)
        applyReason(tvSlReason,    result.stopLossReason)
        applyReason(tvTpReason,    result.takeProfitReason)

        tvRrValue.visibility = if (!result.rrRatio.isNullOrBlank()) {
            tvRrValue.text = getString(R.string.scanner_risk_reward, result.rrRatio)
            View.VISIBLE
        } else View.GONE

        tvStrategyValue.visibility = if (!result.strategy.isNullOrBlank()) {
            tvStrategyValue.text = "\"${result.strategy}\""
            View.VISIBLE
        } else View.GONE
    }

    /** Show a small italic reason caption under a price, or hide it if the AI didn't add one. */
    private fun applyReason(tv: TextView, reason: String?) {
        if (reason.isNullOrBlank()) {
            tv.visibility = View.GONE
        } else {
            tv.visibility = View.VISIBLE
            tv.text       = reason
        }
    }

    private fun renderExecuteButton(result: ScanResult) {
        val trend = result.trend.uppercase()

        // Always show the button — click-time validation handles missing pieces
        // with specific, actionable error messages.
        btnExecuteTrade.visibility = View.VISIBLE

        tvExecuteLabel.text = when (trend) {
            "BULLISH", "BUY", "LONG"   -> "▲  EXECUTE BUY"
            "BEARISH", "SELL", "SHORT" -> "▼  EXECUTE SELL"
            else                       -> "⚡  EXECUTE TRADE"
        }

        Log.d(TAG, "renderExecuteButton: trend='${result.trend}' symbol='$symbol' " +
                "entry='${result.entry}' sl='${result.stopLoss}' tp='${result.takeProfit}'")
    }

    // ─── EXECUTE TRADE ────────────────────────────────────────────────────

    private fun onExecuteClicked() {
        if (executed) {
            toast("Trade already launched")
            return
        }
        ensurePermissionsThen { promptLotsAndTrades() }
    }

    /**
     * Verifies overlay (Display-over-other-apps) and Accessibility permissions.
     * Calls [onAllGranted] only when both are granted.
     */
    private fun ensurePermissionsThen(onAllGranted: () -> Unit) {
        val needsOverlay       = !hasOverlayPermission()
        val needsAccessibility = !hasAccessibilityPermission()

        if (!needsOverlay && !needsAccessibility) {
            onAllGranted()
            return
        }

        if (needsOverlay) {
            AlertDialog.Builder(this)
                .setTitle("Allow \"Display over other apps\"")
                .setMessage(
                    "${getString(R.string.app_name)} needs permission to draw on top of your broker's app " +
                            "so it can execute the trade automatically.\n\n" +
                            "Tap OPEN SETTINGS, find ${getString(R.string.app_name)}, and turn the toggle ON, then come back."
                )
                .setCancelable(false)
                .setPositiveButton("Open Settings") { _, _ -> requestOverlayPermission() }
                .setNegativeButton("Cancel", null)
                .show()
                .also { styleDialog(it) }
            return
        }

        if (needsAccessibility) {
            AlertDialog.Builder(this)
                .setTitle("Enable Accessibility Service")
                .setMessage(
                    "${getString(R.string.app_name)} needs Accessibility access to interact with your broker's app " +
                            "during automated trade execution.\n\n" +
                            "Tap OPEN SETTINGS, find ${getString(R.string.app_name)} under \"Installed services\" or " +
                            "\"Downloaded apps\", and turn it ON."
                )
                .setCancelable(false)
                .setPositiveButton("Open Settings") { _, _ -> requestAccessibilityPermission() }
                .setNegativeButton("Cancel", null)
                .show()
                .also { styleDialog(it) }
        }
    }

    private fun styleDialog(dialog: AlertDialog) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            ?.setTextColor(getColor(R.color.ai_accent_cyan))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            ?.setTextColor(0xFFAAAAAA.toInt())
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            ?.setTextColor(getColor(R.color.ai_ranging))
    }

    private fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(this)

    private fun hasAccessibilityPermission(): Boolean {
        return try {
            val enabled = Settings.Secure.getString(
                contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            enabled.contains(packageName, ignoreCase = true)
        } catch (e: Exception) {
            false
        }
    }

    private fun requestOverlayPermission() {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivityForResult(intent, REQ_OVERLAY)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (e2: Exception) {
                toast("Could not open overlay settings — please enable manually in app settings.")
            }
        }
    }

    private fun requestAccessibilityPermission() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (e: Exception) {
            toast("Could not open Accessibility settings — please enable manually.")
        }
    }

    /** Step 1: ask the user how big and how many trades. */
    private fun promptLotsAndTrades() {
        if (executed) {
            toast("Trade already launched")
            return
        }

        val result = currentResult ?: run {
            toast("No scan result available")
            return
        }

        // ── Validate direction ───────────────────────────────────────────
        val trend = result.trend.uppercase()
        if (trend !in setOf("BULLISH", "BEARISH", "BUY", "SELL", "LONG", "SHORT")) {
            toast("AI signal is '${result.trend}' — no clear BUY/SELL direction to execute.")
            return
        }

        // ── Validate prices (each one with a specific message) ───────────
        val entryD = result.entry?.toDoubleOrNull()
        val slD    = result.stopLoss?.toDoubleOrNull()
        val tpD    = result.takeProfit?.toDoubleOrNull()
        when {
            entryD == null -> {
                toast("Cannot execute — missing/invalid Entry price: '${result.entry}'")
                return
            }
            slD == null -> {
                toast("Cannot execute — missing/invalid Stop Loss: '${result.stopLoss}'")
                return
            }
            tpD == null -> {
                toast("Cannot execute — missing/invalid Take Profit: '${result.takeProfit}'")
                return
            }
        }

        // ── Validate symbol ──────────────────────────────────────────────
        if (symbol.isBlank()) {
            promptForSymbolThenRetry()
            return
        }

        val prefs       = SymbolsManager(this).getSymbolPreferences()
        val savedLots   = prefs.symbolLotSizes[symbol] ?: TradingPairs.defaultLotFor(symbol)
        val savedTrades = prefs.symbolTrades[symbol]   ?: DEFAULT_AI_TRADES

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 32, 56, 16)
        }

        val tvLotsLabel = TextView(this).apply {
            text     = "Lot Size  (per position)"
            textSize = 12f
            setTextColor(0xFFAAAAAA.toInt())
        }
        val etLots = EditText(this).apply {
            setText(savedLots.toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSelectAllOnFocus(true)
        }

        // Lot-size quick-pick chips based on asset class
        val lotPresetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = 12 }
            layoutParams = lp
        }
        TradingPairs.lotPresetsFor(symbol).forEach { preset ->
            val chip = TextView(this).apply {
                text     = preset.toString()
                textSize = 11f
                setTextColor(getColor(R.color.ai_accent_cyan))
                setPadding(20, 10, 20, 10)
                background  = getDrawable(R.drawable.bg_ai_pill_cyan)
                gravity     = Gravity.CENTER
                isClickable = true
                isFocusable = true
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).also { it.setMargins(0, 0, 10, 0) }
                layoutParams = lp
                setOnClickListener {
                    etLots.setText(preset.toString())
                    etLots.setSelection(etLots.text.length)
                }
            }
            lotPresetRow.addView(chip)
        }

        val tvTradesLabel = TextView(this).apply {
            text     = "Number of Trades  (1 - $MAX_TRADES)"
            textSize = 12f
            setTextColor(0xFFAAAAAA.toInt())
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = 24 }
            layoutParams = lp
        }
        val etTrades = EditText(this).apply {
            setText(savedTrades.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setSelectAllOnFocus(true)
        }

        container.addView(tvLotsLabel)
        container.addView(etLots)
        container.addView(lotPresetRow)
        container.addView(tvTradesLabel)
        container.addView(etTrades)

        AlertDialog.Builder(this)
            .setTitle("Trade Settings — $symbol")
            .setView(container)
            .setPositiveButton("Continue") { _, _ ->
                val lots   = etLots.text.toString().toDoubleOrNull()
                val trades = etTrades.text.toString().toIntOrNull()

                if (lots == null || lots <= 0.0) {
                    toast("Invalid lot size — must be greater than 0"); return@setPositiveButton
                }
                if (trades == null || trades < 1 || trades > MAX_TRADES) {
                    toast("Invalid trade count — must be 1 to $MAX_TRADES"); return@setPositiveButton
                }

                confirmAndExecuteTrade(lots, trades)
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also { styleDialog(it) }
    }

    /**
     * Shown when the user clicks Execute but no symbol was passed to this screen
     * (e.g. they chose "Scan Anyway" on the chart-scan screen). Lets them type
     * the symbol inline and continue execution without going back.
     */
    private fun promptForSymbolThenRetry() {
        val explanation = TextView(this).apply {
            text = "To execute this trade on your broker, type the EXACT symbol your " +
                    "broker uses for this chart.\n\n" +
                    "Examples: XAUUSDm (Gold), EURUSDm (EUR/USD), BTCUSD#, US30, NAS100"
            textSize = 12f
            setTextColor(0xFFAAAAAA.toInt())
            setPadding(0, 0, 0, 16)
        }

        val input = EditText(this).apply {
            hint = "e.g. XAUUSDm"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(getColor(R.color.ai_accent_cyan))
            setHintTextColor(0xFF666666.toInt())
            textSize = 20f
            setPadding(40, 30, 40, 30)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 32, 56, 16)
            addView(explanation)
            addView(input)
        }

        AlertDialog.Builder(this)
            .setTitle("Symbol to Trade")
            .setView(container)
            .setPositiveButton("Continue") { _, _ ->
                val sym = input.text.toString().trim().uppercase()
                if (sym.isBlank()) {
                    toast("Symbol cannot be empty")
                    return@setPositiveButton
                }
                symbol = sym
                tvSymbolPill.visibility = View.VISIBLE
                tvSymbolPill.text       = symbol
                tvSymbolValue.text      = symbol
                promptLotsAndTrades()   // retry — now symbol is set
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also { styleDialog(it) }
    }

    /** Step 2: final confirmation. */
    private fun confirmAndExecuteTrade(lots: Double, trades: Int) {
        val result = currentResult ?: return
        val entry  = result.entry!!.toDouble()
        val sl     = result.stopLoss!!.toDouble()
        val tp     = result.takeProfit!!.toDouble()
        val type   = when (result.trend.uppercase()) {
            "BULLISH", "BUY", "LONG"   -> "BUY"
            "BEARISH", "SELL", "SHORT" -> "SELL"
            else                       -> "BUY"  // unreachable — already validated
        }

        val msg = buildString {
            appendLine("Symbol     : $symbol")
            appendLine("Direction  : $type")
            appendLine("Entry      : $entry")
            appendLine("Take Profit: $tp")
            appendLine("Stop Loss  : $sl")
            appendLine("Lots       : $lots  ×  $trades  =  %.2f".format(lots * trades))
            result.rrRatio?.let { appendLine("R:R Ratio  : $it") }
            result.strategyUsed?.let { appendLine("Strategy   : $it") }
            appendLine()
            append("This will open the trading terminal and execute the trade.")
        }

        AlertDialog.Builder(this)
            .setTitle("Confirm AI Trade")
            .setMessage(msg)
            .setPositiveButton("Execute") { _, _ ->
                executeTrade(type, entry, sl, tp, lots, trades)
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also { styleDialog(it) }
    }

    /**
     * Step 3: hand the AI signal to the execution router.
     *
     * Which broker credentials matter depends on the mode, so the gate differs:
     * WebView mode needs one of the saved terminal logins (and asks which, when
     * there are several); API mode has exactly one api2trade connection, so
     * there is nothing to choose — only something to set up if it is missing.
     */
    private fun executeTrade(
        type: String,
        entry: Double,
        sl: Double,
        tp: Double,
        lots: Double,
        trades: Int
    ) {
        addSymbolToManager(symbol, lots, trades)

        val credentialsManager = CredentialsManager(this)
        val all = credentialsManager.getAllCredentials()

        if (all.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No Broker Credentials")
                .setMessage("You need to add your MT4/MT5 broker login before AI Scanner can place trades.")
                .setPositiveButton("Add Credentials") { _, _ ->
                    startActivity(Intent(this, MetaTraderActivity::class.java))
                }
                .setNegativeButton("Cancel", null)
                .show()
                .also { styleDialog(it) }
            return
        }

        if (all.size == 1) {
            routeTrade(all.first().credentialId, type, entry, sl, tp, lots, trades)
        } else {
            val labels = all.map { c ->
                "${c.platformType} • ${c.accountId} (${c.serverName.ifBlank { c.server }})"
            }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Choose Broker Account")
                .setItems(labels) { _, which ->
                    routeTrade(all[which].credentialId, type, entry, sl, tp, lots, trades)
                }
                .setNegativeButton("Cancel", null)
                .show()
                .also { styleDialog(it) }
        }
    }

    /**
     * Builds the AI Scanner signal and routes it.
     *
     * The two AI Scanner relaxations are preserved exactly as the WebView path
     * has always had them, and [TradeRequest.isExecutable] encodes them so both
     * modes honour them identically: the signal id is **negative** (a local
     * timestamp, never a server id) and [entry] may legitimately be **0.0**,
     * meaning execute at market.
     */
    private fun routeTrade(
        credentialId: String?,
        type: String,
        entry: Double,
        sl: Double,
        tp: Double,
        lots: Double,
        trades: Int
    ) {
        val localId = -System.currentTimeMillis()
        val request = TradeRequest(
            symbol = symbol,
            tradeType = type,
            entryPrice = entry,
            takeProfit = tp,
            stopLoss = sl,
            lotSize = lots,
            signalId = localId,
            comment = "Ai Scanner",
            trades = trades,
            credentialId = credentialId,
            isAiScanner = true
        )
        Log.d(TAG, "Routing AI trade: $symbol $type x$trades @${entry}")

        // Journal before launching: the trading screen takes over the UI and
        // this Activity may be destroyed before it returns, so recording after
        // the fact would lose entries exactly when the user traded most.
        TradeJournal.recordBatch(
            context = this,
            symbol = symbol,
            direction = type,
            lots = lots,
            count = trades,
            source = TradeSource.AI_SCAN,
            entryPrice = entry,
            stopLoss = sl,
            takeProfit = tp,
            note = currentResult?.strategyUsed
        )

        if (TradeExecutionRouter.route(this, request)) {
            markExecuted("Launching trade for $symbol")
        } else {
            // The router sent the user to setup, or refused an incomplete
            // request. Leaving the button armed lets them come back and retry.
            UiFeedback.error(this, "Trade not sent — finish setting up your broker connection.")
        }
    }

    private fun markExecuted(message: String) {
        executed = true
        btnExecuteTrade.alpha     = 0.5f
        btnExecuteTrade.isEnabled = false
        tvExecuteLabel.text       = "✓  TRADE LAUNCHED"
        UiFeedback.info(this, "✓ $message")
    }

    /** Adds/updates the symbol in the user's selected list with the chosen lot size + trades. */
    private fun addSymbolToManager(sym: String, lots: Double, trades: Int) {
        try {
            val sm    = SymbolsManager(this)
            val prefs = sm.getSymbolPreferences()

            val newSelected = prefs.selectedSymbols.toMutableSet().apply { add(sym) }
            val newLots     = prefs.symbolLotSizes.toMutableMap().apply { put(sym, lots) }
            val newTrades   = prefs.symbolTrades.toMutableMap().apply { put(sym, trades) }

            sm.saveSymbolPreferences(
                SymbolPreferences(
                    useAllSymbols   = prefs.useAllSymbols,
                    selectedSymbols = newSelected,
                    defaultLotSize  = prefs.defaultLotSize,
                    symbolLotSizes  = newLots,
                    symbolTrades    = newTrades
                )
            )
        } catch (e: Exception) {
            UiFeedback.info(this, "Could not save symbol prefs: ${e.message}")
        }
    }

    // ─── SHARE ────────────────────────────────────────────────────────────

    private fun shareResult(result: ScanResult?) {
        result ?: return

        val signal = when (result.trend.uppercase()) {
            "BULLISH" -> "🟢 BUY"
            "BEARISH" -> "🔴 SELL"
            else      -> "🟡 WAIT"
        }

        val text = buildString {
            appendLine("📊 ${com.mticon.mentorapp.tenant.ThemeManager.appName(this@AiResultActivity)} · ${com.mticon.mentorapp.tenant.ThemeManager.scannerName(this@AiResultActivity)}")
            appendLine("──────────────────────")
            if (symbol.isNotEmpty()) appendLine("Symbol     : $symbol")
            result.strategyUsed?.let { appendLine("Strategy   : $it") }
            appendLine("Signal     : $signal")
            appendLine("Confidence : ${result.confidence}%")
            appendLine(getString(R.string.scanner_timeframe_result, chartTimeframeName(result.timeframe)))
            if (result.patterns.isNotEmpty())
                appendLine("Patterns   : ${result.patterns.joinToString(", ")}")
            if (!result.support.isNullOrBlank())    appendLine("Support    : ${result.support}${result.supportReason?.let { "  ($it)" } ?: ""}")
            if (!result.resistance.isNullOrBlank()) appendLine("Resistance : ${result.resistance}${result.resistanceReason?.let { "  ($it)" } ?: ""}")
            if (!result.entry.isNullOrBlank())      appendLine("Entry      : ${result.entry}${result.entryReason?.let { "  ($it)" } ?: ""}")
            if (!result.stopLoss.isNullOrBlank())   appendLine("Stop Loss  : ${result.stopLoss}${result.stopLossReason?.let { "  ($it)" } ?: ""}")
            if (!result.takeProfit.isNullOrBlank()) appendLine("Take Profit: ${result.takeProfit}${result.takeProfitReason?.let { "  ($it)" } ?: ""}")
            if (!result.rrRatio.isNullOrBlank()) appendLine(getString(R.string.scanner_risk_reward, result.rrRatio))
            appendLine("──────────────────────")
            appendLine("\"${result.bias}\"")
            if (!result.strategy.isNullOrBlank())   appendLine("Reason: ${result.strategy}")
            appendLine()
            appendLine("Powered by MentorApp")
        }

        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                },
                "Share Scan Result"
            )
        )
    }

    /**
     * Every existing call site routes through here, so pointing it at the
     * Snackbar upgrades the whole screen in one edit. Errors get the red
     * treatment automatically — the scanner's failures are almost always
     * network or quota, and both read better in a bar that stays put.
     */
    private fun toast(msg: String) {
        val lower = msg.lowercase()
        when {
            listOf("fail", "error", "no ", "unable", "invalid", "denied").any { it in lower } ->
                UiFeedback.error(this, msg)
            listOf("✅", "success", "saved", "executed").any { it in lower } ->
                UiFeedback.success(this, msg)
            else -> UiFeedback.info(this, msg)
        }
    }

    private data class Quad(val emoji: String, val label: String, val color: String, val bg: Int)
}