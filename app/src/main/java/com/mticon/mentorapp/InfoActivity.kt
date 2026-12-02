package com.mticon.mentorapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.mticon.mentorapp.utils.TradeLogManager
import java.text.SimpleDateFormat
import java.util.*

class InfoActivity : AppCompatActivity() {

    private lateinit var logContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var statusDot: View
    private lateinit var tvStatus: TextView
    private lateinit var tvTimestamp: TextView
    private lateinit var btnPause: CardView
    private lateinit var btnPauseIcon: ImageView
    private lateinit var btnPauseText: TextView
    private var isPaused = false
    private var logCount = 0
    private var currentSignalStartTime: String? = null

    // Keywords that indicate a new signal/trade has started
    private val newSignalKeywords = listOf(
        "signal",
        "entry",
        "trade opened",
        "buy signal",
        "sell signal",
        "position opened",
        "new trade",
        "order placed",
        "entering"
    )

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == TradeLogManager.ACTION_NEW_LOG) {
                val message = intent.getStringExtra(TradeLogManager.EXTRA_LOG_MESSAGE) ?: return
                val typeStr = intent.getStringExtra(TradeLogManager.EXTRA_LOG_TYPE) ?: "INFO"
                val timestamp = intent.getStringExtra(TradeLogManager.EXTRA_TIMESTAMP) ?: getCurrentTime()

                val logType = try {
                    TradeLogManager.LogType.valueOf(typeStr)
                } catch (e: Exception) {
                    TradeLogManager.LogType.INFO
                }

                Log.d("InfoActivity", "Received broadcast: type=$logType, message=$message, timestamp=$timestamp")

                // Check if this is a new signal
                if (isNewSignal(message)) {
                    Log.d("InfoActivity", "New signal detected, clearing previous logs")
                    clearLogsForNewSignal()
                    currentSignalStartTime = timestamp
                }

                addLogEntry(message, logType, timestamp)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_info)

        // Hide action bar
        supportActionBar?.hide()

        initViews()
        setupButtons()

        // Register broadcast receiver for logs
        LocalBroadcastManager.getInstance(this).registerReceiver(
            logReceiver,
            IntentFilter(TradeLogManager.ACTION_NEW_LOG)
        )
        Log.d("InfoActivity", "BroadcastReceiver registered for ${TradeLogManager.ACTION_NEW_LOG}")

        // Load only the latest signal logs
        loadLatestSignalLogs()

        // Add initial welcome message if no logs exist
        if (logCount == 0) {
            addLogEntry("Trading Log Initialized", TradeLogManager.LogType.INFO, getCurrentTime())
            addLogEntry("Waiting for trade signal...", TradeLogManager.LogType.INFO, getCurrentTime())
        }
    }

    /**
     * Checks if a message indicates a new signal/trade
     */
    private fun isNewSignal(message: String): Boolean {
        val lowerMessage = message.lowercase()
        return newSignalKeywords.any { keyword ->
            lowerMessage.contains(keyword)
        }
    }

    /**
     * Load only logs from the latest signal
     */
    private fun loadLatestSignalLogs() {
        val savedLogs = TradeLogManager.getSavedLogs(this)

        // Find the last new signal in the saved logs
        var lastSignalIndex = -1
        for (i in savedLogs.indices.reversed()) {
            val (_, _, message) = savedLogs[i]
            if (isNewSignal(message)) {
                lastSignalIndex = i
                break
            }
        }

        // If a signal was found, load only logs from that signal onwards
        if (lastSignalIndex >= 0) {
            for (i in lastSignalIndex until savedLogs.size) {
                val (timestamp, type, message) = savedLogs[i]
                addLogEntry(message, type, timestamp)
            }
            currentSignalStartTime = savedLogs[lastSignalIndex].first
            Log.d("InfoActivity", "Loaded ${logCount} logs from latest signal starting at $currentSignalStartTime")
        } else {
            Log.d("InfoActivity", "No previous signal found in saved logs")
        }
    }

    private fun initViews() {
        logContainer = findViewById(R.id.logContainer)
        scrollView = findViewById(R.id.scrollView)
        statusDot = findViewById(R.id.statusDot)
        tvStatus = findViewById(R.id.tvStatus)
        tvTimestamp = findViewById(R.id.tvTimestamp)
        btnPause = findViewById(R.id.btnPause)
        btnPauseIcon = findViewById(R.id.btnPauseIcon)
        btnPauseText = findViewById(R.id.btnPauseText)

        updateTimestamp()
    }

    private fun setupButtons() {
        // Back button
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }

        // Clear button
        findViewById<ImageView>(R.id.btnClear).setOnClickListener {
            clearLogs()
        }

        // Pause button
        btnPause.setOnClickListener {
            togglePause()
        }

        // Export button
        findViewById<CardView>(R.id.btnExport).setOnClickListener {
            exportLogs()
        }
    }

    private fun addLogEntry(message: String, type: TradeLogManager.LogType, timestamp: String) {
        if (isPaused) {
            Log.d("InfoActivity", "Log entry skipped due to pause: $message")
            return
        }

        logCount++

        val logEntry = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 12)
            }
            setPadding(12, 12, 12, 12)
        }

        // Log card
        val logCard = CardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            radius = 8f
            cardElevation = 2f

            setCardBackgroundColor(when (type) {
                TradeLogManager.LogType.SUCCESS -> Color.parseColor("#1B5E20")
                TradeLogManager.LogType.ERROR -> Color.parseColor("#B71C1C")
                TradeLogManager.LogType.WARNING -> Color.parseColor("#E65100")
                else -> Color.parseColor("#1A1A1A")
            })
        }

        val cardContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 10, 12, 10)
        }

        // Header with timestamp and count
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val countText = TextView(this).apply {
            text = "#$logCount"
            textSize = 11f
            setTextColor(Color.parseColor("#888888"))
            setPadding(0, 0, 8, 0)
        }

        val timestampText = TextView(this).apply {
            text = timestamp
            textSize = 11f
            setTextColor(Color.parseColor("#888888"))
            typeface = android.graphics.Typeface.MONOSPACE
        }

        val statusLabel = TextView(this).apply {
            text = when (type) {
                TradeLogManager.LogType.SUCCESS -> "✓ SUCCESS"
                TradeLogManager.LogType.ERROR -> "✗ ERROR"
                TradeLogManager.LogType.WARNING -> "⚠ WARNING"
                else -> "• INFO"
            }
            textSize = 11f
            setTextColor(Color.WHITE)
            setPadding(8, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                gravity = Gravity.END
            }
        }

        header.addView(countText)
        header.addView(timestampText)
        header.addView(statusLabel)

        // Message text
        val messageText = TextView(this).apply {
            text = message
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(0, 6, 0, 0)
            setLineSpacing(4f, 1f)
        }

        cardContent.addView(header)
        cardContent.addView(messageText)
        logCard.addView(cardContent)
        logEntry.addView(logCard)

        logContainer.addView(logEntry)

        // Auto-scroll to bottom
        scrollView.post {
            scrollView.fullScroll(View.FOCUS_DOWN)
        }

        updateTimestamp()
        Log.d("InfoActivity", "Added log entry: #$logCount, type=$type, message=$message, timestamp=$timestamp")
    }

    /**
     * Clear logs when a new signal is detected (internal clear, not user-initiated)
     */
    private fun clearLogsForNewSignal() {
        logContainer.removeAllViews()
        logCount = 0
        Log.d("InfoActivity", "Logs cleared for new signal")
    }

    /**
     * User-initiated clear
     */
    private fun clearLogs() {
        logContainer.removeAllViews()
        logCount = 0
        currentSignalStartTime = null
        TradeLogManager.clearLogs(this)
        addLogEntry("Log cleared by user", TradeLogManager.LogType.INFO, getCurrentTime())
        Log.d("InfoActivity", "Logs cleared by user")
    }

    private fun togglePause() {
        isPaused = !isPaused

        if (isPaused) {
            btnPauseIcon.setImageResource(android.R.drawable.ic_media_play)
            btnPauseText.text = "Resume"
            btnPause.setCardBackgroundColor(Color.parseColor("#69F0AE"))
            tvStatus.text = "System Paused"
            tvStatus.setTextColor(Color.parseColor("#FFB300"))
            statusDot.setBackgroundResource(R.drawable.status_dot)
        } else {
            btnPauseIcon.setImageResource(android.R.drawable.ic_media_pause)
            btnPauseText.text = "Pause"
            btnPause.setCardBackgroundColor(Color.parseColor("#448AFF"))
            tvStatus.text = "System Active • Monitoring Markets"
            tvStatus.setTextColor(Color.parseColor("#00E5FF"))
            statusDot.setBackgroundResource(R.drawable.status_dot)
        }
        Log.d("InfoActivity", "Pause state changed: isPaused=$isPaused")
    }

    private fun exportLogs() {
        val logs = StringBuilder()
        logs.append("=== Trading Log Export (Latest Signal) ===\n")
        logs.append("Exported at: ${getCurrentTime()}\n")
        if (currentSignalStartTime != null) {
            logs.append("Signal started at: $currentSignalStartTime\n")
        }
        logs.append("Total entries: $logCount\n\n")

        for (i in 0 until logContainer.childCount) {
            val logEntry = logContainer.getChildAt(i) as? LinearLayout ?: continue
            val logCard = logEntry.getChildAt(0) as? CardView ?: continue
            val cardContent = logCard.getChildAt(0) as? LinearLayout ?: continue

            if (cardContent.childCount >= 2) {
                val header = cardContent.getChildAt(0) as? LinearLayout ?: continue
                val messageText = cardContent.getChildAt(1) as? TextView ?: continue
                val timestampText = header.getChildAt(1) as? TextView ?: continue
                val statusLabel = header.getChildAt(2) as? TextView ?: continue
                logs.append("[${timestampText.text}] ${statusLabel.text}: ${messageText.text}\n")
            }
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Trading Log Export (Latest Signal)")
            putExtra(Intent.EXTRA_TEXT, logs.toString())
        }
        startActivity(Intent.createChooser(shareIntent, "Export Trading Log"))
        Log.d("InfoActivity", "Logs exported: $logCount entries from latest signal")
    }

    private fun getCurrentTime(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return sdf.format(Date())
    }

    private fun updateTimestamp() {
        tvTimestamp.text = getCurrentTime()
        Log.d("InfoActivity", "Timestamp updated: ${tvTimestamp.text}")
    }

    override fun onDestroy() {
        super.onDestroy()
        LocalBroadcastManager.getInstance(this).unregisterReceiver(logReceiver)
        Log.d("InfoActivity", "BroadcastReceiver unregistered")
    }
}