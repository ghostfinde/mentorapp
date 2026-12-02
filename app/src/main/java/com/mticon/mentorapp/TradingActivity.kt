package com.mticon.mentorapp

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.api.SignalsResponse
import com.mticon.mentorapp.api.models.Signal
import com.mticon.mentorapp.execution.ExecutionMode
import com.mticon.mentorapp.execution.ExecutionModeManager
import com.mticon.mentorapp.execution.TradeExecutionListener
import com.mticon.mentorapp.execution.TradeExecutionRouter
import com.mticon.mentorapp.execution.TradeRequest
import com.mticon.mentorapp.execution.WebViewTradeExecutor
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.SymbolsManager
import com.mticon.mentorapp.utils.WebViewTrader
import com.mticon.mentorapp.utils.WebViewTraderCallback
import com.mticon.mentorapp.utils.TradingPreferences
import com.mticon.mentorapp.utils.TradeLogManager
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import androidx.annotation.RequiresApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.mticon.mentorapp.utils.UiFeedback

class TradingActivity : AppCompatActivity(), WebViewTraderCallback {
    private var webView: WebView? = null
    private lateinit var loadingProgressBar: LinearProgressIndicator
    private lateinit var statusText: TextView
    private lateinit var closeButton: Button
    private lateinit var trademarkText: TextView
    private lateinit var webViewTrader: WebViewTrader

    /**
     * The WebView half of the [com.mticon.mentorapp.execution.TradeExecutor]
     * abstraction. It only forwards to [webViewTrader]; going through it here
     * means both execution modes are reached the same way, without touching a
     * line of WebViewTrader's automation.
     */
    private var webViewExecutor: WebViewTradeExecutor? = null
    private lateinit var credentialsManager: CredentialsManager
    private lateinit var symbolsManager: SymbolsManager
    private lateinit var apiService: ApiService
    private var tradeExecuted = false
    private var totalTradesToExecute = 0
    private var tradesExecuted = 0

    private var signal: Signal? = null
    private var attemptingLogin = false
    private var selectedCredentialId: String? = null
    private var isAiScanner: Boolean = false   // ★ true when launched from AI Chart Scanner

    private val TAG = "TradingActivity"
    private val handler = Handler(Looper.getMainLooper())

    @RequiresApi(Build.VERSION_CODES.O)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Log activity start
        TradeLogManager.info(this, "TradingActivity started")
        Log.d(TAG, "TradingActivity started")

        // ★ Execution-mode gate.
        //   This screen IS the WebView execution path, so in API mode it must not
        //   run at all — it would load a terminal nobody is going to trade in.
        //   Handing the request straight back to the router keeps a single
        //   decision point even for callers that still launch this Activity
        //   directly, and leaves WebView mode byte-for-byte unchanged.
        //   Guarded on the intent actually carrying a trade: TradingActivity is
        //   also launched with no signal just to open the terminal, and that has
        //   nothing to do with execution mode.
        if (ExecutionModeManager(this).mode == ExecutionMode.API) {
            val request = TradeRequest.fromIntent(intent)
            if (request != null) {
                TradeLogManager.info(
                    this,
                    "API execution mode active — handing ${request.symbol} ${request.tradeType} to the router"
                )
                TradeExecutionRouter.route(this, request)
                finish()
                return
            }
            Log.d(TAG, "API mode is on but this launch carries no trade — continuing as a terminal view")
        }

        // Background mode check
        val tradingPreferences = TradingPreferences(this)
        if (!tradingPreferences.shouldShowTradingUI()) {
            TradeLogManager.info(this, "Starting background trade execution...")
            try {
                val serviceIntent = Intent(this, BackgroundTradingService::class.java).apply {
                    putExtra("CREDENTIAL_ID",  intent.getStringExtra("CREDENTIAL_ID"))
                    putExtra("SIGNAL_ID",      intent.getLongExtra("SIGNAL_ID", 0L))
                    putExtra("SYMBOL",         intent.getStringExtra("SYMBOL"))
                    putExtra("TRADE_TYPE",     intent.getStringExtra("TRADE_TYPE"))
                    putExtra("ENTRY_PRICE",    intent.getDoubleExtra("ENTRY_PRICE", 0.0))
                    putExtra("TAKE_PROFIT",    intent.getDoubleExtra("TAKE_PROFIT", 0.0))
                    putExtra("STOP_LOSS",      intent.getDoubleExtra("STOP_LOSS",   0.0))
                    putExtra("LOT_SIZE",       intent.getDoubleExtra("LOT_SIZE",    0.1))
                    putExtra("COMMENT",        intent.getStringExtra("COMMENT"))
                    putExtra("TRADES",         intent.getIntExtra("TRADES", 1))
                    putExtra("IS_AI_SCANNER",  intent.getBooleanExtra("IS_AI_SCANNER", false))   // ★ NEW
                }
                startForegroundService(serviceIntent)
                TradeLogManager.info(this, "Trade running in background. Check Trading Log for updates.")
                UiFeedback.info(this, "Trade running in background. Check Trading Log for updates.")
                finish()
                return
            } catch (e: Exception) {
                val errorMsg = "Failed to start background service: ${e.message}"
                TradeLogManager.error(this, errorMsg)
                Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show()
                finish()
                return
            }
        }

        setContentView(R.layout.activity_trading)

        // Hide the action bar
        supportActionBar?.hide()

        // Initialize UI components
        try {
            initViews()
            TradeLogManager.info(this, "UI views initialized")
        } catch (e: Exception) {
            val errorMsg = "Failed to initialize UI: ${e.message}"
            TradeLogManager.error(this, errorMsg)
            showErrorAndFinish(errorMsg)
            return
        }

        // Initialize API service, credentials manager, and symbols manager
        try {
            apiService         = ApiService.create(this)
            credentialsManager = CredentialsManager(this)
            symbolsManager     = SymbolsManager(this)
            TradeLogManager.info(this, "CredentialsManager, SymbolsManager, and ApiService initialized")
        } catch (e: Exception) {
            val errorMsg = "Failed to initialize managers: ${e.message}"
            TradeLogManager.error(this, errorMsg)
            showErrorAndFinish(errorMsg)
            return
        }

        // 🔥 CRITICAL: Comprehensive credentials audit
        Log.d(TAG, "========== COMPREHENSIVE CREDENTIALS AUDIT ==========")
        val allCreds = credentialsManager.getAllCredentials()
        Log.d(TAG, "Total credentials in CredentialsManager: ${allCreds.size}")
        allCreds.forEachIndexed { index, cred ->
            Log.d(TAG, "  [$index] ${cred.platformType}: ${cred.accountId} | Server: ${cred.serverName} | SavedAt: ${cred.savedAt}")
        }

        // Get credential ID + AI Scanner flag from intent
        selectedCredentialId = intent.getStringExtra("CREDENTIAL_ID")
        isAiScanner          = intent.getBooleanExtra("IS_AI_SCANNER", false)   // ★ NEW
        TradeLogManager.info(this, "Received CREDENTIAL_ID from intent: $selectedCredentialId, isAiScanner=$isAiScanner")
        Log.d(TAG, "🎯 Intent CREDENTIAL_ID: $selectedCredentialId, isAiScanner=$isAiScanner")

        // 🔥 CRITICAL FIX: ALWAYS use the most recent credential
        val credentials = if (selectedCredentialId != null) {
            Log.d(TAG, "🔍 Loading specific credential: $selectedCredentialId")
            TradeLogManager.info(this, "Attempting to load credentials for credentialId=$selectedCredentialId")
            credentialsManager.getCredentials(selectedCredentialId)
        } else {
            Log.d(TAG, "⚠️ No CREDENTIAL_ID provided, loading MOST RECENT credential")
            TradeLogManager.warning(this, "No CREDENTIAL_ID provided, loading most recent credential")
            val mostRecent = credentialsManager.getAllCredentials().firstOrNull()
            if (mostRecent != null) {
                Log.d(TAG, "✅ Most recent credential: ${mostRecent.accountId} (savedAt: ${mostRecent.savedAt})")
            }
            mostRecent
        }

        if (credentials == null) {
            val errorMsg = "No credentials found for ID: $selectedCredentialId or no credentials available"
            TradeLogManager.error(this, errorMsg)
            Log.e(TAG, "❌ $errorMsg")
            showErrorAndPromptCredentials(errorMsg)
            return
        }

        // 🔥 CRITICAL: Verify these are the correct credentials
        Log.d(TAG, "========== LOADED CREDENTIALS VERIFICATION ==========")
        Log.d(TAG, "✅ Using credential ID: ${credentials.credentialId}")
        Log.d(TAG, "✅ Platform: ${credentials.platformType}")
        Log.d(TAG, "✅ Account ID: ${credentials.accountId}")
        Log.d(TAG, "✅ Server: ${credentials.server}")
        Log.d(TAG, "✅ Server Name: ${credentials.serverName}")
        Log.d(TAG, "✅ Saved At: ${credentials.savedAt}")
        Log.d(TAG, "====================================================")

        selectedCredentialId = credentials.credentialId
        TradeLogManager.info(this, "🎯 TRADING WITH: credentialId=${credentials.credentialId}, platform=${credentials.platformType}, accountId=${credentials.accountId}, server=${credentials.server}, serverName=${credentials.serverName}")

        // Initialize WebViewTrader
        try {
            webView?.let {
                setupWebView(it)
                webViewTrader = WebViewTrader(it, credentials, this)
                webViewExecutor = WebViewTradeExecutor(webViewTrader)
                attemptingLogin = true
                statusText.text = "Loading ${credentials.platformType} platform..."
                loadingProgressBar.visibility = View.VISIBLE
                webViewTrader.loadTradingTerminal()
                TradeLogManager.info(this, "Loading trading terminal for platform=${credentials.platformType}, accountId=${credentials.accountId}")
                Log.d(TAG, "🚀 WebViewTrader initialized with accountId: ${credentials.accountId}")
            } ?: run {
                val errorMsg = "WebView is null, cannot initialize WebViewTrader"
                TradeLogManager.error(this, errorMsg)
                showErrorAndFinish(errorMsg)
            }
        } catch (e: Exception) {
            val errorMsg = "Failed to initialize trading platform: ${e.message}"
            TradeLogManager.error(this, errorMsg)
            showErrorAndFinish(errorMsg)
        }

        // Set close button
        closeButton.setOnClickListener {
            if (!tradeExecuted) {
                TradeLogManager.info(this, "Trade was cancelled")
                UiFeedback.info(this, "Trade was cancelled")
            } else {
                TradeLogManager.info(this, "Trade already executed")
                UiFeedback.info(this, "Trade already executed")
            }
            finish()
        }

        // Start color flick animation for trademark text
        try {
            startTrademarkAnimation()
            TradeLogManager.info(this, "Started trademark animation")
        } catch (e: Exception) {
            TradeLogManager.error(this, "Error starting trademark animation: ${e.message}")
        }

        // ★ Process intent data.
        //   For AI Scanner trades, SIGNAL_ID is NEGATIVE (timestamp-based) so the old
        //   "if (signalId > 0)" check would skip them entirely — handled below.
        val signalId = intent.getLongExtra("SIGNAL_ID", 0L)
        when {
            isAiScanner -> {
                TradeLogManager.info(this, "AI Scanner trade detected — building signal from intent (no server fetch)")
                processIntentData()
            }
            signalId > 0 -> processIntentData()
            else -> TradeLogManager.info(this, "No signal ID provided, loading trading platform directly")
        }
    }

    private fun initViews() {
        webView            = findViewById(R.id.trading_webview)
        loadingProgressBar = findViewById(R.id.loading_progress)
        statusText         = findViewById(R.id.status_text)
        closeButton        = findViewById(R.id.close_button)
        trademarkText      = findViewById(R.id.trademark_text)
    }

    private fun processIntentData() {
        val signalId  = intent.getLongExtra("SIGNAL_ID", 0L)
        val symbol    = intent.getStringExtra("SYMBOL")
        val tradeType = intent.getStringExtra("TRADE_TYPE")
        val price     = intent.getDoubleExtra("ENTRY_PRICE", 0.0)
        val tp        = intent.getDoubleExtra("TAKE_PROFIT", 0.0)
        val sl        = intent.getDoubleExtra("STOP_LOSS",   0.0)
        val lots      = intent.getDoubleExtra("LOT_SIZE",    0.1)
        val comment   = intent.getStringExtra("COMMENT") ?: ""
        val trades    = intent.getIntExtra("TRADES", 0)

        TradeLogManager.info(
            this,
            "Received signal: ID=$signalId, Symbol=$symbol, Type=$tradeType, Price=$price, " +
                    "TP=$tp, SL=$sl, Lots=$lots, Comment=$comment, Trades=$trades, isAiScanner=$isAiScanner"
        )

        // ★ Symbol allow-list check — SKIPPED for AI Scanner trades.
        //   The user explicitly chose to execute this AI signal, so we trust it.
        if (!isAiScanner && !symbol.isNullOrEmpty()) {
            val preferences   = symbolsManager.getSymbolPreferences()
            val useAllSymbols = preferences.useAllSymbols
            val isSelected    = useAllSymbols || preferences.selectedSymbols.contains(symbol)

            if (!isSelected) {
                val errorMsg = "Trade BLOCKED: $symbol is not selected for trading"
                TradeLogManager.error(this, errorMsg)
                statusText.text = errorMsg
                Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show()

                AlertDialog.Builder(this)
                    .setTitle("Symbol Not Selected")
                    .setMessage("$symbol is not in your selected symbols list.\n\nPlease select this symbol in the Pairs Activity if you want to trade it.")
                    .setPositiveButton("Select Symbols") { _, _ ->
                        startActivity(Intent(this, PairsActivity::class.java))
                        finish()
                    }
                    .setNegativeButton("Cancel") { _, _ -> finish() }
                    .setCancelable(false)
                    .show()
                return
            } else {
                val selectionMode = if (useAllSymbols) "ALL symbols mode" else "selected symbols"
                TradeLogManager.info(this, "✅ Symbol check passed: $symbol is allowed ($selectionMode)")
            }
        } else if (isAiScanner) {
            TradeLogManager.info(this, "✅ AI Scanner — symbol allow-list check skipped for $symbol")
        }

        // ★ Build the signal.
        //   Old condition required signalId > 0 AND price > 0 — both can fail for AI Scanner.
        //   New condition only needs symbol + tradeType. Price may legitimately be 0
        //   for market orders; SL/TP are still set on the trade form.
        val canBuildSignal = !symbol.isNullOrEmpty() && !tradeType.isNullOrEmpty() &&
                (isAiScanner || (signalId > 0 && price > 0))

        if (canBuildSignal) {
            val currentTimestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                .format(Date())

            val symbolPreferences = symbolsManager.getSymbolPreferences()
            val tradeCount = when {
                trades > 0                                     -> trades
                symbolPreferences.symbolTrades[symbol] != null -> symbolPreferences.symbolTrades[symbol] ?: 1
                else                                           -> 1
            }.coerceIn(1, 100)

            totalTradesToExecute = tradeCount
            signal = Signal(
                id         = signalId,
                ticket     = signalId,
                symbol     = symbol!!,
                type       = tradeType!!,
                price      = price,
                tp         = tp,
                sl         = sl,
                lots       = lots,
                comment    = comment,
                created_at = currentTimestamp,
                updated_at = currentTimestamp
            )
            statusText.text = "Processing signal: ${signal?.symbol} ${signal?.type} " +
                    "($tradeCount trade${if (tradeCount > 1) "s" else ""})"
            TradeLogManager.info(
                this,
                "✅ Signal built from intent${if (isAiScanner) " (AI Scanner)" else ""}: " +
                        "${signal?.toString()}, Total trades: $totalTradesToExecute"
            )
        } else if (isAiScanner) {
            // ★ AI Scanner cannot fall back to server fetch — its signals don't exist there.
            val errorMsg = "AI Scanner trade missing required data: symbol=$symbol, type=$tradeType"
            TradeLogManager.error(this, errorMsg)
            showErrorAndFinish(errorMsg)
        } else {
            // Server signal with incomplete data — fetch from API as before.
            TradeLogManager.warning(this, "Incomplete signal data in intent, fetching details for signal ID: $signalId")
            fetchSignalDetails(signalId)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView(webView: WebView) {
        webView.settings.apply {
            javaScriptEnabled    = true
            domStorageEnabled    = true
            userAgentString      = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36"
            useWideViewPort      = true
            loadWithOverviewMode = true
            cacheMode            = WebSettings.LOAD_DEFAULT
            databaseEnabled      = true
            setSupportZoom(true)
            builtInZoomControls  = true
            displayZoomControls  = false
            mixedContentMode     = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        TradeLogManager.info(this, "WebView settings configured")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress < 100) {
                    loadingProgressBar.visibility = View.VISIBLE
                } else {
                    loadingProgressBar.visibility = View.GONE
                }
            }

            override fun onConsoleMessage(message: String, lineNumber: Int, sourceID: String) {
                TradeLogManager.info(this@TradingActivity, "WebView Console: $message at $sourceID:$lineNumber")
            }
        }

        webView.webViewClient = object : WebViewClient() {
            @RequiresApi(Build.VERSION_CODES.O)
            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript(getForceDesktopJS()) { }
                if (attemptingLogin && url != null) {
                    val creds = credentialsManager.getCredentials(selectedCredentialId)
                    Log.d(TAG, "🔑 Page finished, logging in with accountId: ${creds?.accountId}")

                    val platform   = creds?.platformType ?: "Unknown"
                    statusText.text = "Attempting to login to $platform with account ${creds?.accountId}..."
                    handler.postDelayed({ webViewTrader.login() }, 1500)
                    attemptingLogin = false
                    TradeLogManager.info(this@TradingActivity, "Page finished loading, attempting login for platform=$platform, accountId=${creds?.accountId}, url=$url")
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                view.loadUrl(url)
                return true
            }

            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                val errorMsg = "WebView error: $description"
                TradeLogManager.error(this@TradingActivity, errorMsg)
                showError(errorMsg)
            }
        }

        webView.addJavascriptInterface(WebAppInterface(), "AndroidTrader")
        WebView.setWebContentsDebuggingEnabled(true)
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        TradeLogManager.info(this, "WebView JavaScript interface and debugging enabled")
    }

    private inner class WebAppInterface {
        @JavascriptInterface
        fun onTradeSuccess(result: String) {
            runOnUiThread {
                val creds = credentialsManager.getCredentials(selectedCredentialId)
                Log.d(TAG, "✅ Trade success on account: ${creds?.accountId}")

                val platform = creds?.platformType ?: "Unknown"
                val msg      = "Trade executed on $platform (Account: ${creds?.accountId}): $result"
                statusText.text = msg
                TradeLogManager.success(this@TradingActivity, msg)
                Toast.makeText(this@TradingActivity, msg, Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface
        fun onTradeFailure(error: String) {
            runOnUiThread {
                val errorMsg = "Trade error: $error"
                TradeLogManager.error(this@TradingActivity, errorMsg)
                showError(errorMsg)
            }
        }

        @JavascriptInterface
        fun logMessage(message: String) {
            TradeLogManager.info(this@TradingActivity, "WebView JS: $message")
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onLoginSuccess() {
        signal?.let {
            val creds    = credentialsManager.getCredentials(selectedCredentialId)
            Log.d(TAG, "✅ Login successful for account: ${creds?.accountId}")

            val platform = creds?.platformType ?: "Unknown"
            val msg      = "Executing trade(s) on $platform (Account: ${creds?.accountId}): " +
                    "${it.symbol} ${it.type} ($totalTradesToExecute trade${if (totalTradesToExecute > 1) "s" else ""})"
            statusText.text = msg
            TradeLogManager.info(this, msg)

            // Same call as before, one indirection later: WebViewTradeExecutor
            // forwards straight to webViewTrader.executeTrade(). Results still
            // arrive on the WebViewTraderCallback this Activity implements.
            val t = it.type.trim().uppercase()
            if (t != "BUY" && t != "SELL") {
                // Only market orders are supported; never let "BUY_LIMIT" fall through as a SELL.
                onTradeFailure("Unsupported order type '${it.type}' — only market BUY/SELL can be placed")
                return
            }
            val executor = webViewExecutor ?: WebViewTradeExecutor(webViewTrader)
            executor.executeTrade(it, totalTradesToExecute, TradeExecutionListener.NONE)
        } ?: run {
            val creds    = credentialsManager.getCredentials(selectedCredentialId)
            val platform = creds?.platformType ?: "Unknown"
            val msg      = "Logged in to $platform platform (Account: ${creds?.accountId})"
            statusText.text = msg
            TradeLogManager.info(this, msg)
        }
    }

    override fun onLoginFailure(errorMessage: String) {
        val creds    = credentialsManager.getCredentials(selectedCredentialId)
        val platform = creds?.platformType ?: "Unknown"
        val errorMsg = "Login failed for platform=$platform (Account: ${creds?.accountId}): $errorMessage"
        TradeLogManager.error(this, errorMsg)
        Log.e(TAG, "❌ $errorMsg")

        AlertDialog.Builder(this)
            .setTitle("$platform Login Failed")
            .setMessage("Could not login to the $platform trading platform with account ${creds?.accountId}.\n\nError: $errorMessage")
            .setPositiveButton("Close") { _, _ -> finish() }
            .setNeutralButton("Edit Credentials") { _, _ ->
                startActivity(Intent(this, MetaTraderActivity::class.java))
                finish()
            }
            .show()
    }

    override fun onTradeSuccess(message: String) {
        tradesExecuted++
        val creds       = credentialsManager.getCredentials(selectedCredentialId)
        val platform    = creds?.platformType ?: "Unknown"
        val tradeStatus = "Trade $tradesExecuted/$totalTradesToExecute executed on $platform (Account: ${creds?.accountId}): $message"
        Toast.makeText(this, tradeStatus, Toast.LENGTH_SHORT).show()
        TradeLogManager.success(this, tradeStatus)
        Log.d(TAG, "✅ $tradeStatus")

        if (tradesExecuted >= totalTradesToExecute) {
            statusText.text = "All $totalTradesToExecute trade(s) executed on $platform (Account: ${creds?.accountId})"
            tradeExecuted = true
            TradeLogManager.success(this, "All $totalTradesToExecute trade(s) executed on $platform (Account: ${creds?.accountId})")
            handler.postDelayed({ finish() }, 2000)
        }
    }

    override fun onTradeFailure(errorMessage: String) {
        val errorMsg = "Trade execution failed: $errorMessage"
        TradeLogManager.error(this, errorMsg)
        showError(errorMsg)
        if (tradesExecuted >= totalTradesToExecute) {
            handler.postDelayed({ finish() }, 3000)
        } else {
            TradeLogManager.info(this, "Continuing with remaining trades ($tradesExecuted/$totalTradesToExecute)")
        }
    }

    private fun fetchSignalDetails(signalId: Long) {
        statusText.text = "Fetching signal details..."
        loadingProgressBar.visibility = View.VISIBLE
        TradeLogManager.info(this, "Fetching signal details for signalId=$signalId")

        val apiKey = ApiService.getApiKey().takeIf { it.isNotEmpty() } ?: run {
            val errorMsg = "API key not configured"
            TradeLogManager.error(this, errorMsg)
            showErrorAndFinish(errorMsg)
            return
        }

        apiService.getSignals(apiKey).enqueue(object : Callback<SignalsResponse> {
            @RequiresApi(Build.VERSION_CODES.O)
            override fun onResponse(call: Call<SignalsResponse>, response: Response<SignalsResponse>) {
                loadingProgressBar.visibility = View.GONE
                if (response.isSuccessful) {
                    response.body()?.let { signalResponse ->
                        if (signalResponse.success) {
                            signalResponse.signals.find { it.id == signalId }?.let { foundSignal ->
                                // Check if symbol is selected before proceeding
                                val preferences   = symbolsManager.getSymbolPreferences()
                                val useAllSymbols = preferences.useAllSymbols
                                val isSelected    = useAllSymbols || preferences.selectedSymbols.contains(foundSignal.symbol)

                                if (!isSelected) {
                                    val errorMsg = "Trade BLOCKED: ${foundSignal.symbol} is not selected for trading"
                                    TradeLogManager.error(this@TradingActivity, errorMsg)
                                    showErrorAndFinish(errorMsg)
                                    return
                                }

                                val selectionMode = if (useAllSymbols) "ALL symbols mode" else "selected symbols"
                                TradeLogManager.info(this@TradingActivity, "✅ Symbol check passed: ${foundSignal.symbol} is allowed ($selectionMode)")

                                val symbolPreferences = symbolsManager.getSymbolPreferences()
                                val tradeCount        = symbolPreferences.symbolTrades[foundSignal.symbol]?.coerceIn(1, 100) ?: 1
                                totalTradesToExecute  = tradeCount
                                signal                = foundSignal
                                if (selectedCredentialId != null) {
                                    attemptingLogin = true
                                    webViewTrader.loadTradingTerminal()
                                    statusText.text = "Processing signal: ${signal?.symbol} ${signal?.type} ($tradeCount trade${if (tradeCount > 1) "s" else ""})"
                                    TradeLogManager.info(this@TradingActivity, "Signal fetched: ${foundSignal.symbol} ${foundSignal.type}, Total trades: $totalTradesToExecute")
                                } else {
                                    val errorMsg = "No credentials selected"
                                    TradeLogManager.error(this@TradingActivity, errorMsg)
                                    showErrorAndPromptCredentials(errorMsg)
                                }
                                return
                            }
                        }
                    }
                }
                val errorMsg = "Failed to fetch signal details: responseCode=${response.code()}"
                TradeLogManager.error(this@TradingActivity, errorMsg)
                showErrorAndFinish(errorMsg)
            }

            override fun onFailure(call: Call<SignalsResponse>, t: Throwable) {
                loadingProgressBar.visibility = View.GONE
                val errorMsg = "Network error fetching signal: ${t.message}"
                TradeLogManager.error(this@TradingActivity, errorMsg)
                showErrorAndFinish(errorMsg)
            }
        })
    }

    private fun getForceDesktopJS(): String = """
        (function() {
            var mobileCss = document.querySelectorAll('link[media*="only screen and (max-width"], link[media*="screen and (max-device-width"]');
            for (var i = 0; i < mobileCss.length; i++) {
                mobileCss[i].disabled = true;
            }
            document.documentElement.classList.remove('mobile', 'mobile-view', 'mobile-site');
            document.body.classList.remove('mobile', 'mobile-view', 'mobile-site');
            var viewportMeta = document.querySelector('meta[name="viewport"]');
            if (viewportMeta) {
                viewportMeta.content = 'width=device-width, initial-scale=1.0, maximum-scale=1.0';
            }
        })();
    """.trimIndent()

    private fun showError(message: String) {
        TradeLogManager.error(this, message)
        statusText.text = message
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun showErrorAndFinish(message: String) {
        showError(message)
        finish()
    }

    private fun showErrorAndPromptCredentials(message: String) {
        TradeLogManager.error(this, message)
        statusText.text = message
        AlertDialog.Builder(this)
            .setTitle("Credentials Error")
            .setMessage("$message\nWould you like to add credentials now?")
            .setPositiveButton("Add Credentials") { _, _ ->
                val intent = Intent(this, MetaTraderActivity::class.java)
                intent.putExtra("FORCE_UPDATE", true)
                startActivity(intent)
                finish()
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .show()
    }

    private fun startTrademarkAnimation() {
        val colors = arrayOf(
            ContextCompat.getColor(this, R.color.accent_color),
            ContextCompat.getColor(this, R.color.status_green),
            ContextCompat.getColor(this, R.color.status_red)
        )

        val animator = ValueAnimator.ofObject(ArgbEvaluator(), colors[0], colors[1])
        animator.duration = 2000
        animator.addUpdateListener { animator ->
            trademarkText.setTextColor(animator.animatedValue as Int)
        }

        animator.doOnEnd {
            val currentColorIndex = colors.indexOf(trademarkText.currentTextColor)
            val nextColorIndex    = (currentColorIndex + 1) % colors.size
            animator.setObjectValues(trademarkText.currentTextColor, colors[nextColorIndex])
            animator.start()
        }

        animator.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            webView?.let { wv ->
                wv.loadUrl("about:blank")
                wv.clearHistory()
                wv.clearCache(true)
                wv.destroy()
                TradeLogManager.info(this, "WebView cleaned up successfully")
            } ?: TradeLogManager.info(this, "WebView was null, no cleanup needed")
        } catch (e: Exception) {
            TradeLogManager.error(this, "Error cleaning up WebView: ${e.message}")
        }
        TradeLogManager.info(this, "TradingActivity destroyed")
    }
}