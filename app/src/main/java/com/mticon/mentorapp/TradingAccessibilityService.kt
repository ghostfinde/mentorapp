package com.mticon.mentorapp

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.accessibility.AccessibilityEvent

class TradingAccessibilityService : AccessibilityService() {
    private val TAG = "TradingAccessibilityService"

    companion object {
        @Volatile
        private var instance: TradingAccessibilityService? = null

        fun isServiceRunning(): Boolean {
            return instance != null
        }

        fun getInstance(): TradingAccessibilityService? {
            return instance
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "✅ Accessibility Service Connected")

        // Configure the service
        val info = AccessibilityServiceInfo()
        info.apply {
            // Listen for notification events and window changes
            eventTypes = AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED

            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC

            // Monitor MT4 and MT5 apps specifically
            packageNames = arrayOf(
                "com.metaquotes.metatrader4",
                "com.metaquotes.metatrader5"
            )

            notificationTimeout = 100

            // Additional flags for better notification access
            flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }

        this.serviceInfo = info
        Log.d(TAG, "Service configured for MT4/MT5 monitoring")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.let {
            when (it.eventType) {
                AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                    handleNotificationEvent(it)
                }
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                    Log.d(TAG, "Window changed: ${it.packageName}")
                }
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                    // Content changed - might be a new signal
                    Log.d(TAG, "Content changed: ${it.packageName}")
                }
                else -> {
                    // Handle any other event types
                    Log.d(TAG, "Other event type: ${it.eventType}")
                }
            }
        }
    }

    private fun handleNotificationEvent(event: AccessibilityEvent) {
        try {
            val packageName = event.packageName?.toString() ?: ""
            Log.d(TAG, "📢 Notification from: $packageName")

            // Check if notification is from MT4 or MT5
            if (packageName.contains("metatrader4") || packageName.contains("metatrader5")) {
                Log.d(TAG, "✅ MetaTrader notification detected!")

                // Get notification text
                val notificationText = event.text?.joinToString(" ") ?: ""
                Log.d(TAG, "Notification text: $notificationText")

                // Here you can broadcast the notification to your SignalListenerService
                // or process the trading signal directly

            } else {
                Log.d(TAG, "❌ Notification not from MetaTrader")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling notification: ${e.message}", e)
        }
    }

    override fun onInterrupt() {
        Log.d(TAG, "⚠️ Accessibility Service Interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        Log.d(TAG, "❌ Accessibility Service Destroyed")
    }
}