package com.mticon.mentorapp

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.mticon.mentorapp.api.models.Signal
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.SymbolsManager
import com.mticon.mentorapp.utils.TradeLogManager
import com.mticon.mentorapp.utils.WebViewTrader
import com.mticon.mentorapp.utils.WebViewTraderCallback

class BackgroundTradingService : Service(), WebViewTraderCallback {
    private var webView: WebView? = null
    private var webViewTrader: WebViewTrader? = null
    private lateinit var credentialsManager: CredentialsManager
    private lateinit var symbolsManager: SymbolsManager
    private var signal: Signal? = null
    private var totalTradesToExecute = 0
    private var tradesExecuted = 0
    private var selectedCredentialId: String? = null

    private val TAG = "BackgroundTradingService"
    private val NOTIFICATION_CHANNEL_ID = "TradingServiceChannel"
    private val NOTIFICATION_ID = 1

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "BackgroundTradingService created")
        try {
            credentialsManager = CredentialsManager(this)
            symbolsManager = SymbolsManager(this)
            // Start foreground service immediately
            startForegroundServiceNotification()
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing managers: ${e.message}")
            TradeLogManager.error(this, "Failed to initialize trading service: ${e.message}")
            stopSelf()
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun startForegroundServiceNotification() {
        // Create notification channel for Android 8.0+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Trading Service",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Channel for Background Trading Service"
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }

        // Build the notification
        val notification: Notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("Trading Service")
            .setContentText("Running background trade execution...")
            .setSmallIcon(android.R.drawable.ic_notification_overlay) // Replace with your app's icon
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        // Start the service as foreground
        startForeground(NOTIFICATION_ID, notification)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "BackgroundTradingService started")

        if (intent == null) {
            Log.e(TAG, "Service started with null intent")
            TradeLogManager.error(this, "Service started with null intent")
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            TradeLogManager.info(this, "Starting background trade execution...")

            selectedCredentialId = intent.getStringExtra("CREDENTIAL_ID")
            val signalId = intent.getLongExtra("SIGNAL_ID", 0L)
            val symbol = intent.getStringExtra("SYMBOL") ?: ""
            val tradeType = intent.getStringExtra("TRADE_TYPE") ?: ""
            val price = intent.getDoubleExtra("ENTRY_PRICE", 0.0)
            val tp = intent.getDoubleExtra("TAKE_PROFIT", 0.0)
            val sl = intent.getDoubleExtra("STOP_LOSS", 0.0)
            val lots = intent.getDoubleExtra("LOT_SIZE", 0.1)
            val comment = intent.getStringExtra("COMMENT") ?: ""
            val trades = intent.getIntExtra("TRADES", 1)
            val isAiScanner = intent.getBooleanExtra("IS_AI_SCANNER", false)

            // Load credentials
            val credentials = when {
                selectedCredentialId != null -> credentialsManager.getCredentials(selectedCredentialId)
                else -> credentialsManager.getAllCredentials().firstOrNull()
            }

            if (credentials == null) {
                TradeLogManager.error(this, "No trading credentials found")
                stopSelf()
                return START_NOT_STICKY
            }

            selectedCredentialId = credentials.credentialId
            TradeLogManager.info(this, "Using credentials: ${credentials.platformType} - ${credentials.accountId}")

            // Create signal
            val hasSignalId = signalId > 0 || (isAiScanner && signalId < 0)
            if (hasSignalId && symbol.isNotEmpty() && tradeType.isNotEmpty()) {
                val symbolPreferences = symbolsManager.getSymbolPreferences()
                val tradeCount = if (symbolPreferences.useAllSymbols) {
                    1
                } else {
                    trades.coerceIn(1, 100)
                }
                totalTradesToExecute = tradeCount

                signal = Signal(
                    id = signalId,
                    ticket = signalId,
                    symbol = symbol,
                    type = tradeType,
                    price = price,
                    tp = tp,
                    sl = sl,
                    lots = lots,
                    comment = comment,
                    created_at = "",
                    updated_at = ""
                )

                TradeLogManager.info(this, "Processing signal: $symbol $tradeType ($tradeCount trade${if (tradeCount > 1) "s" else ""})")
            } else {
                TradeLogManager.error(this, "Invalid signal data")
                stopSelf()
                return START_NOT_STICKY
            }

            // Initialize WebView in background
            setupBackgroundWebView(credentials)

        } catch (e: Exception) {
            Log.e(TAG, "Error in onStartCommand: ${e.message}", e)
            TradeLogManager.error(this, "Trade execution failed: ${e.message}")
            stopSelf()
        }

        return START_NOT_STICKY
    }

    @RequiresApi(Build.VERSION_CODES.O)
    @SuppressLint("SetJavaScriptEnabled")
    private fun setupBackgroundWebView(credentials: com.mticon.mentorapp.utils.TradingCredentials) {
        try {
            webView = WebView(applicationContext).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
                    cacheMode = WebSettings.LOAD_DEFAULT
                }
            }

            webView?.let { wv ->
                webViewTrader = WebViewTrader(wv, credentials, this)
                TradeLogManager.info(this, "Loading ${credentials.platformType} platform...")
                webViewTrader?.loadTradingTerminal()
            } ?: run {
                TradeLogManager.error(this, "Failed to create WebView")
                stopSelf()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting up WebView: ${e.message}", e)
            TradeLogManager.error(this, "Failed to initialize trading platform: ${e.message}")
            stopSelf()
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onLoginSuccess() {
        try {
            signal?.let {
                TradeLogManager.success(this, "Login successful, executing trade(s)...")
                val t = it.type.trim().uppercase()
                if (t != "BUY" && t != "SELL") {
                    TradeLogManager.error(this, "Unsupported order type '${it.type}' — only market BUY/SELL can be placed")
                    stopSelf()
                    return
                }
                webViewTrader?.executeTrade(it, totalTradesToExecute)
            } ?: run {
                TradeLogManager.info(this, "Login successful")
                stopSelf()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onLoginSuccess: ${e.message}", e)
            TradeLogManager.error(this, "Trade execution failed after login: ${e.message}")
            stopSelf()
        }
    }

    override fun onLoginFailure(errorMessage: String) {
        TradeLogManager.error(this, "Login failed: $errorMessage")
        stopSelf()
    }

    override fun onTradeSuccess(message: String) {
        try {
            tradesExecuted++
            TradeLogManager.success(this, "Trade $tradesExecuted/$totalTradesToExecute executed: $message")
            if (tradesExecuted >= totalTradesToExecute) {
                TradeLogManager.success(this, "All $totalTradesToExecute trade(s) completed successfully")
                stopSelf()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onTradeSuccess: ${e.message}", e)
            stopSelf()
        }
    }

    override fun onTradeFailure(errorMessage: String) {
        TradeLogManager.error(this, "Trade failed: $errorMessage")
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) webViewTrader?.dispose()
            webView?.let { wv ->
                wv.loadUrl("about:blank")
                wv.clearHistory()
                wv.clearCache(true)
                wv.destroy()
            }
            webView = null
            webViewTrader = null
        } catch (e: Exception) {
            Log.e(TAG, "Error cleaning up WebView: ${e.message}", e)
        }
        Log.d(TAG, "BackgroundTradingService destroyed")
    }

    override fun onBind(intent: Intent?): IBinder? = null
}