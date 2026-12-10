package com.mticon.mentorapp.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mticon.mentorapp.MainActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.api.SignalCallback
import com.mticon.mentorapp.api.SignalListener
import com.mticon.mentorapp.api.models.Signal
import com.mticon.mentorapp.execution.TradeExecutionRouter
import com.mticon.mentorapp.execution.TradeRequest
import com.mticon.mentorapp.utils.NotificationActionReceiver
import com.mticon.mentorapp.utils.SignalHistoryManager
import com.mticon.mentorapp.utils.SymbolsManager
import com.mticon.mentorapp.utils.TradeLogManager
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mticon.mentorapp.journal.TradeJournal
import com.mticon.mentorapp.journal.TradeSource
import com.mticon.mentorapp.utils.NotificationPrefs
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import com.mticon.mentorapp.messages.MessageSync

class SignalListenerService : Service(), SignalCallback {
    private val TAG = "SignalListenerService"
    private var signalListener: SignalListener? = null // Defer initialization
    private val CHANNEL_ID = "trading_signals_channel"
    private val NOTIFICATION_ID = 1001

    private var apiErrorCount = 0
    private val MAX_ERROR_COUNT = 5
    private var lastErrorMessage = ""

    // Add variables for API credentials and product details
    private var apiCode: String? = null
    private var productId: Int = 0
    private var productName: String? = null
    private var productDescription: String? = null
    private var productImageUrl: String? = null
    private var productLogoUrl: String? = null
    private var productBitmap: Bitmap? = null
    private var logoBitmap: Bitmap? = null

    // Add SymbolsManager for filtering selected symbols
    private lateinit var symbolsManager: SymbolsManager

    // Add SignalHistoryManager for storing signals
    private lateinit var signalHistoryManager: SignalHistoryManager

    // Action constants for notification buttons
    companion object {
        const val ACTION_STOP_SERVICE = "com.mticon.aimobile.STOP_SERVICE"
        const val ACTION_SHOW_DETAILS = "com.mticon.aimobile.SHOW_DETAILS"
        const val ACTION_SIGNAL_UPDATE = "com.mticon.aimobile.SIGNAL_UPDATE"
        const val ACTION_MUTE_SYMBOL = "com.mticon.aimobile.MUTE_SYMBOL"
        const val EXTRA_SIGNAL_INFO = "signal_info"
        const val EXTRA_SYMBOL = "symbol"

        /**
         * Whether the listener is currently alive.
         *
         * Set in onCreate/onDestroy rather than derived from
         * ActivityManager.getRunningServices, which has been restricted since
         * API 26 and returns only this app's services unreliably. The Quick
         * Settings tile reads this.
         */
        @Volatile
        var isRunning: Boolean = false
            private set

        /**
         * How often the running service checks for mentor messages.
         *
         * 90 seconds: responsive enough that a message feels immediate, while
         * costing 40 tiny since_id requests an hour — a rounding error next to
         * the signal poller's 720.
         */
        private const val MESSAGE_POLL_SECONDS = 90L

        // Listener for signal updates
        private var signalUpdateListener: ((String) -> Unit)? = null

        fun setSignalUpdateListener(listener: (String) -> Unit) {
            signalUpdateListener = listener
        }

        fun removeSignalUpdateListener() {
            signalUpdateListener = null
        }
    }

    /**
     * Message polling that piggybacks on this foreground service.
     *
     * WorkManager alone is not dependable for this on many devices — Samsung in
     * particular parks a closed app in a standby bucket and defers periodic work
     * for hours. A foreground service is exempt from Doze and app standby, so
     * while the bot is running this is what actually delivers messages promptly.
     * The WorkManager job stays as the fallback for when the bot is off.
     */
    private var messageScheduler: ScheduledExecutorService? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        startMessagePolling()
        Log.d(TAG, "Service created")

        // Initialize SymbolsManager
        symbolsManager = SymbolsManager(this)
        Log.d(TAG, "SymbolsManager initialized")

        // Initialize SignalHistoryManager
        signalHistoryManager = SignalHistoryManager(this)
        Log.d(TAG, "SignalHistoryManager initialized")

        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Service started")

        // Get credentials and product details from intent extras
        apiCode = intent?.getStringExtra("API_CODE")
        productId = intent?.getIntExtra("PRODUCT_ID", 0) ?: 0
        val newProductName = intent?.getStringExtra("PRODUCT_NAME")?.trim()?.takeIf { it.isNotEmpty() } ?: "Trading Robot"
        productDescription = intent?.getStringExtra("PRODUCT_DESCRIPTION")
        productImageUrl = intent?.getStringExtra("PRODUCT_IMAGE")
        productLogoUrl = intent?.getStringExtra("PRODUCT_LOGO")

        Log.d(TAG, "Received intent with API Code: ${apiCode?.take(5)}***, Product ID: $productId, Product Name: '$newProductName', Description: '$productDescription', Image URL: '$productImageUrl', Logo URL: '$productLogoUrl'")

        // Update productName and SignalListener
        if (productName != newProductName) {
            Log.d(TAG, "Product name changed from '$productName' to '$newProductName'")
            productName = newProductName
        } else {
            productName = newProductName
            Log.d(TAG, "Product name set to: '$productName'")
        }

        // Initialize or update SignalListener with the correct productName
        if (signalListener == null) {
            Log.d(TAG, "Creating SignalListener with productName: '$productName'")
            signalListener = SignalListener(this, this, productName!!)
        } else {
            Log.d(TAG, "SignalListener already exists, updating productName to: '$productName'")
            signalListener?.updateProductName(productName!!)
        }

        // Set API credentials if available
        if (!apiCode.isNullOrEmpty()) {
            Log.d(TAG, "Setting API key: ${apiCode!!.take(5)}***, productName: '$productName'")
            ApiService.setApiKey(apiCode!!)
        }

        // Start as a temporary foreground service with basic notification
        startForeground(NOTIFICATION_ID, createBasicNotification("Starting trading signal service for productName: '$productName'"))

        // Load the product image for notification asynchronously
        loadProductImagesAsync()

        // Start the actual signal listener
        try {
            // Pass API code to signal listener if it has a setter method
            if (!apiCode.isNullOrEmpty()) {
                signalListener?.setApiKey(apiCode!!)
                Log.d(TAG, "Successfully set API key on SignalListener, productName: '$productName'")
            }

            // Log selected symbols for filtering
            logSelectedSymbols()

            Log.d(TAG, "Starting signal listener for productName: '$productName'")
            signalListener?.startListening(5) // 5 seconds polling interval

            // Update notification and send initial status broadcast
            val initialStatus = "Actively monitoring for trading signals for productName: '$productName'"
            updateNotification(initialStatus)
            broadcastSignalUpdate(initialStatus)

        } catch (e: Exception) {
            Log.e(TAG, "Failed to start signal listener: ${e.message}, productName: '$productName'", e)
            TradeLogManager.error(this, "Failed to start signal listener: ${e.message}")
            updateNotification("Error: Signal service failed to start for productName: '$productName'")
            stopSelf()
        }

        return START_STICKY
    }

    /**
     * Log the currently selected symbols for monitoring
     */
    private fun logSelectedSymbols() {
        try {
            val preferences = symbolsManager.getSymbolPreferences()
            val selectedSymbols = preferences.selectedSymbols
            val useAllSymbols = preferences.useAllSymbols

            if (useAllSymbols) {
                Log.d(TAG, "Symbol Filter: Trading ALL symbols (useAllSymbols=true)")
                TradeLogManager.info(this, "Trading bot active for ALL symbols")
            } else if (selectedSymbols.isNotEmpty()) {
                Log.d(TAG, "Symbol Filter: Trading only selected symbols (${selectedSymbols.size}): ${selectedSymbols.joinToString(", ")}")
                TradeLogManager.info(this, "Trading bot active for ${selectedSymbols.size} symbols: ${selectedSymbols.joinToString(", ")}")
            } else {
                Log.w(TAG, "Symbol Filter: No symbols selected! Bot will not execute any trades.")
                TradeLogManager.warning(this, "WARNING: No symbols selected! Bot will not execute any trades.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error logging selected symbols: ${e.message}", e)
        }
    }

    /**
     * Check if a symbol is selected for trading
     */
    private fun isSymbolSelected(symbol: String): Boolean {
        return try {
            val preferences = symbolsManager.getSymbolPreferences()
            val useAllSymbols = preferences.useAllSymbols
            val selectedSymbols = preferences.selectedSymbols

            // If useAllSymbols is true, accept all signals
            if (useAllSymbols) {
                Log.d(TAG, "Symbol '$symbol' accepted (useAllSymbols=true)")
                return true
            }

            // Otherwise, check if symbol is in selected list
            val isSelected = selectedSymbols.contains(symbol)
            Log.d(TAG, "Symbol '$symbol' ${if (isSelected) "IS" else "IS NOT"} in selected list")
            return isSelected
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if symbol is selected: ${e.message}", e)
            // Default to false if error - safer to not trade
            return false
        }
    }

    private fun loadProductImagesAsync() {
        CoroutineScope(Dispatchers.IO).launch {
            Log.d(TAG, "Loading product images for productName: '$productName'")
            // First load the product image
            if (!productImageUrl.isNullOrEmpty()) {
                try {
                    // Check if image is a base64 encoded string
                    if (productImageUrl!!.startsWith("data:image")) {
                        // Parse base64 image
                        val base64Image = productImageUrl!!.substringAfter("base64,")
                        val imageBytes = Base64.decode(base64Image, Base64.DEFAULT)
                        productBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        Log.d(TAG, "Successfully loaded base64 product image, productName: '$productName'")
                    } else {
                        // Load image from URL
                        val url = URL(productImageUrl)
                        productBitmap = BitmapFactory.decodeStream(url.openConnection().getInputStream())
                        Log.d(TAG, "Successfully loaded product image from URL: $productImageUrl, productName: '$productName'")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error loading product image: ${e.message}, productName: '$productName'")
                }
            } else {
                Log.w(TAG, "No product image URL provided, productName: '$productName'")
            }

            // Then load the logo
            if (!productLogoUrl.isNullOrEmpty()) {
                try {
                    // Check if logo is a base64 encoded string
                    if (productLogoUrl!!.startsWith("data:image")) {
                        // Parse base64 logo
                        val base64Logo = productLogoUrl!!.substringAfter("base64,")
                        val logoBytes = Base64.decode(base64Logo, Base64.DEFAULT)
                        logoBitmap = BitmapFactory.decodeByteArray(logoBytes, 0, logoBytes.size)
                        Log.d(TAG, "Successfully loaded base64 product logo, productName: '$productName'")
                    } else {
                        // Load logo from URL
                        val url = URL(productLogoUrl)
                        logoBitmap = BitmapFactory.decodeStream(url.openConnection().getInputStream())
                        Log.d(TAG, "Successfully loaded product logo from URL: $productLogoUrl, productName: '$productName'")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error loading product logo: ${e.message}, productName: '$productName'")
                }
            } else {
                Log.w(TAG, "No product logo URL provided, productName: '$productName'")
            }

            // Update notification with loaded images
            withContext(Dispatchers.Main) {
                updateNotification("Connected and monitoring for trading signals for productName: '$productName'")
            }
        }
    }

    /**
     * Its own executor rather than the signal poller's: signals run every 5
     * seconds and messages do not need anything like that, and a slow message
     * request must never delay a trade signal.
     */
    private fun startMessagePolling() {
        if (messageScheduler != null) return

        messageScheduler = Executors.newSingleThreadScheduledExecutor().also { scheduler ->
            scheduler.scheduleWithFixedDelay(
                {
                    try {
                        val outcome = MessageSync.checkAndNotify(this)
                        if (outcome is MessageSync.Outcome.Notified) {
                            Log.d(TAG, "Notified ${outcome.count} new mentor message(s)")
                        }
                    } catch (e: Exception) {
                        // Never let a message failure touch the trading loop.
                        Log.w(TAG, "Message check failed: ${e.message}")
                    }
                },
                // Small initial delay so service startup is not competing with
                // the first signal poll.
                20,
                MESSAGE_POLL_SECONDS,
                TimeUnit.SECONDS
            )
        }
        Log.d(TAG, "Message polling every ${MESSAGE_POLL_SECONDS}s while service runs")
    }

    private fun stopMessagePolling() {
        messageScheduler?.shutdownNow()
        messageScheduler = null
    }

    override fun onDestroy() {
        isRunning = false
        stopMessagePolling()
        Log.d(TAG, "Service destroyed, productName: '$productName'")
        TradeLogManager.info(this, "Signal monitoring service stopped")
        try {
            signalListener?.stopListening()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping signal listener: ${e.message}, productName: '$productName'", e)
        } finally {
            broadcastSignalUpdate("Service stopped for productName: '$productName'")
            super.onDestroy()
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    /** Symbol the visible notification refers to, so its Mute action knows the target. */
    @Volatile
    private var lastSignalSymbol: String? = null

    override fun onNewSignal(signal: Signal) {
        lastSignalSymbol = signal.symbol

        Log.d(TAG, "New signal received: ${signal.symbol} - ${signal.type}, comment='${signal.comment}', productName: '$productName'")

        // Reset error count on successful signal
        apiErrorCount = 0

        // SAVE SIGNAL TO HISTORY (regardless of whether it's accepted or skipped)
        try {
            signalHistoryManager.saveSignal(signal)
            Log.d(TAG, "Signal saved to history: ${signal.symbol} ${signal.type}")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving signal to history: ${e.message}", e)
        }

        // CHECK IF SYMBOL IS SELECTED FOR TRADING
        if (!isSymbolSelected(signal.symbol)) {
            val skipMessage = "Signal SKIPPED: ${signal.symbol} is not in selected symbols list"
            Log.w(TAG, skipMessage)
            TradeLogManager.warning(this, skipMessage)

            // Update notification to show filtered signal
            val notificationText = "Signal received but skipped: ${signal.symbol} (not selected)"
            updateNotification(notificationText)
            broadcastSignalUpdate(notificationText)

            // Do NOT launch trading activity for unselected symbols
            return
        }

        // Symbol is selected - proceed with trade
        Log.d(TAG, "✅ Signal ACCEPTED: ${signal.symbol} is in selected symbols")
        TradeLogManager.info(this, "Processing signal: ${signal.symbol} ${signal.type}")

        // Format signal information
        val signalInfo = "New signal: ${signal.symbol} ${signal.type} at ${signal.price} for productName: '$productName'"

        // Update notification, unless the user has muted this symbol. Muting
        // suppresses the ALERT only — the trade below still executes, because
        // "stop buzzing me about gold" must never mean "stop trading gold".
        if (NotificationPrefs.shouldNotify(this, signal.symbol)) {
            updateNotification(signalInfo)
        } else {
            Log.d(TAG, "Notification suppressed for muted symbol ${signal.symbol}")
        }

        // Broadcast to activity and listener
        broadcastSignalUpdate(signalInfo)

        // Keep the home-screen widget's "last signal" line current rather than
        // waiting for the launcher's own half-hour refresh.

        // Get number of trades for this symbol
        val preferences = symbolsManager.getSymbolPreferences()
        val numberOfTrades = preferences.symbolTrades[signal.symbol] ?: 1

        Log.d(TAG, "Symbol ${signal.symbol} configured for $numberOfTrades trade(s)")
        TradeLogManager.info(this, "Executing $numberOfTrades trade(s) for ${signal.symbol}")

        // Hand the signal to the execution router rather than to a specific
        // screen. In WebView mode it lands in TradingActivity exactly as it
        // always has; in API mode it goes to api2trade instead. The service does
        // not need to know which, and server signals therefore reach API-mode
        // users on identical terms to WebView users.
        try {
            val request = TradeRequest(
                symbol = signal.symbol,
                tradeType = signal.type,
                entryPrice = signal.price,
                takeProfit = signal.tp,
                stopLoss = signal.sl,
                lotSize = signal.lots,
                signalId = signal.id,
                comment = signal.comment,
                trades = numberOfTrades
            )

            val routed = TradeExecutionRouter.route(this, request, fromBackground = true)
            if (!routed) {
                val errorMsg = "Signal for ${signal.symbol} could not be routed for execution"
                Log.w(TAG, "$errorMsg, productName: '$productName'")
                TradeLogManager.warning(this, errorMsg)
                updateNotification(errorMsg)
                return
            }

            Log.d(TAG, "Routed signal ID=${signal.id}, trades=$numberOfTrades, productName: '$productName'")
            TradeLogManager.success(this, "Trade execution started for ${signal.symbol}")

            // Recorded here rather than inside the execution screen so a trade is
            // journalled even if the automation later fails to fill it — the
            // journal is a record of what the app attempted on the user's behalf.
            TradeJournal.recordBatch(
                context = this,
                symbol = signal.symbol,
                direction = signal.type,
                lots = signal.lots,
                count = numberOfTrades,
                source = TradeSource.SIGNAL,
                entryPrice = signal.price,
                stopLoss = signal.sl,
                takeProfit = signal.tp,
                note = signal.comment
            )
        } catch (e: Exception) {
            val errorMsg = "Error routing trade for execution: ${e.message}"
            Log.e(TAG, "$errorMsg, productName: '$productName'", e)
            TradeLogManager.error(this, errorMsg)
            updateNotification("Error: Unable to process trading signal for productName: '$productName'")
        }
    }

    private fun broadcastSignalUpdate(signalInfo: String) {
        Log.d(TAG, "Broadcasting signal update: $signalInfo, productName: '$productName'")
        // Notify via listener
        signalUpdateListener?.invoke(signalInfo)

        // Broadcast via intent for activities that might not be running
        val intent = Intent(ACTION_SIGNAL_UPDATE).setPackage(packageName).apply {
            putExtra(EXTRA_SIGNAL_INFO, signalInfo)
        }
        sendBroadcast(intent)
    }

    override fun onError(message: String) {
        Log.e(TAG, "Signal listener error: $message, productName: '$productName'")
        TradeLogManager.error(this, "Signal service error: $message")

        // Track consecutive errors
        apiErrorCount++
        lastErrorMessage = message

        // Format error message
        val errorMessage = "Signal service error: ${message.take(50)}${if (message.length > 50) "..." else ""} for productName: '$productName'"

        // Update notification with error message
        if (apiErrorCount >= MAX_ERROR_COUNT) {
            val finalError = "Signal service stopped due to $MAX_ERROR_COUNT repeated errors for productName: '$productName'"
            updateNotification(finalError)
            broadcastSignalUpdate(finalError)
            TradeLogManager.error(this, finalError)
            stopSelf()
        } else {
            updateNotification(errorMessage)
            broadcastSignalUpdate(errorMessage)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Trading Signals"
            val descriptionText = "Notifications for trading signals and service status"
            val importance = NotificationManager.IMPORTANCE_DEFAULT
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                setShowBadge(true)
                enableLights(true)
                enableVibration(true)
            }
            val notificationManager: NotificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
            Log.d(TAG, "Created notification channel, productName: '$productName'")
        }
    }

    // Basic notification that shows immediately during startup
    private fun createBasicNotification(contentText: String): Notification {
        val pendingIntent: PendingIntent =
            Intent(this, MainActivity::class.java).let { notificationIntent ->
                PendingIntent.getActivity(
                    this, 0, notificationIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(productName ?: "AiMobileEA - Trading Automation")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSubText("powered by AiMobileEA")
            .build()
    }

    // Full notification with images and action buttons
    private fun createNotification(contentText: String): Notification {
        Log.d(TAG, "Creating notification with content: $contentText, productName: '$productName'")
        // Intent to open main activity when notification is clicked
        val pendingIntent: PendingIntent =
            Intent(this, MainActivity::class.java).let { notificationIntent ->
                notificationIntent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                PendingIntent.getActivity(
                    this, 0, notificationIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

        // Intent for "Stop" action
        val stopIntent = Intent(this, NotificationActionReceiver::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent: PendingIntent =
            PendingIntent.getBroadcast(
                this, 0, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        // Intent for "View Details" action
        val viewDetailsIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_SHOW_DETAILS
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val viewDetailsPendingIntent: PendingIntent =
            PendingIntent.getActivity(
                this, 1, viewDetailsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(productName ?: "AiMobileEA - Trading Automation")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSubText("powered by AiMobileEA")
            .addAction(R.drawable.ic_stop, "Stop", stopPendingIntent)
            .addAction(R.drawable.ic_details, "View Details", viewDetailsPendingIntent)

        // Mute is offered only once a symbol is known, and only while it is not
        // already muted — the action exists to answer "this pair keeps buzzing
        // me", which is a complaint you can only have about a specific symbol.
        lastSignalSymbol?.let { symbol ->
            if (!NotificationPrefs.isMuted(this, symbol)) {
                val muteIntent = Intent(this, NotificationActionReceiver::class.java).apply {
                    action = ACTION_MUTE_SYMBOL
                    putExtra(EXTRA_SYMBOL, symbol)
                }
                val mutePendingIntent = PendingIntent.getBroadcast(
                    this,
                    symbol.hashCode(),
                    muteIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(
                    R.drawable.ic_notification,
                    getString(R.string.notif_action_mute_symbol, symbol),
                    mutePendingIntent
                )
            }
        }

        // Set the large icon (product image)
        if (productBitmap != null) {
            builder.setLargeIcon(productBitmap)
        }

        // If logo is available, add it as an additional graphic
        if (logoBitmap != null) {
            builder.setLargeIcon(logoBitmap)
        }

        return builder.build()
    }

    private fun updateNotification(contentText: String) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = createNotification(contentText)
        notificationManager.notify(NOTIFICATION_ID, notification)
        Log.d(TAG, "Updated notification with content: $contentText, productName: '$productName'")
    }
}