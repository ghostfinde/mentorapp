package com.mticon.mentorapp.utils

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import com.mticon.mentorapp.MainActivity
import com.mticon.mentorapp.services.SignalListenerService
import com.mticon.mentorapp.R

/**
 * Broadcast receiver to handle notification action buttons and signal updates
 */
class NotificationActionReceiver : BroadcastReceiver() {
    private val TAG = "NotificationReceiver"

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "Received action: ${intent.action}")

        when (intent.action) {
            // Handle stopping the service
            SignalListenerService.ACTION_STOP_SERVICE -> {
                try {
                    // Stop the signal service
                    val serviceIntent = Intent(context, SignalListenerService::class.java)
                    context.stopService(serviceIntent)

                    // Clear notification
                    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    notificationManager.cancel(1001) // Use the same notification ID as in the service

                    // Provide feedback
                    Toast.makeText(context, "Signal service stopped", Toast.LENGTH_SHORT).show()

                    Log.d(TAG, "Stopping signal service from notification")
                } catch (e: Exception) {
                    Log.e(TAG, "Error stopping service: ${e.message}", e)
                    Toast.makeText(context, "Error stopping service", Toast.LENGTH_SHORT).show()
                }
            }

            // Handle showing details in the app
            SignalListenerService.ACTION_SHOW_DETAILS -> {
                try {
                    // Open the main activity with the specific action
                    val mainIntent = Intent(context, MainActivity::class.java).apply {
                        action = SignalListenerService.ACTION_SHOW_DETAILS
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    context.startActivity(mainIntent)

                    Log.d(TAG, "Opening main activity from notification")
                } catch (e: Exception) {
                    Log.e(TAG, "Error opening main activity: ${e.message}", e)
                }
            }

            // Mute a noisy symbol straight from the notification.
            // Suppresses the ALERT only — the symbol keeps trading, because the
            // user asked for quiet, not for their bot to stop working.
            SignalListenerService.ACTION_MUTE_SYMBOL -> {
                val symbol = intent.getStringExtra(SignalListenerService.EXTRA_SYMBOL)
                if (symbol.isNullOrBlank()) {
                    Log.w(TAG, "Mute action received with no symbol")
                } else {
                    NotificationPrefs.mute(context, symbol)
                    Toast.makeText(
                        context,
                        context.getString(R.string.notif_muted_symbol, symbol),
                        Toast.LENGTH_LONG
                    ).show()
                    Log.d(TAG, "Muted notifications for $symbol")
                }
            }

            // Handle signal updates (for listening components other than MainActivity)
            SignalListenerService.ACTION_SIGNAL_UPDATE -> {
                val signalInfo = intent.getStringExtra(SignalListenerService.EXTRA_SIGNAL_INFO)
                Log.d(TAG, "Signal update received: $signalInfo")

                // This signal update can be used by other components that register for this broadcast
                // and aren't directly connected to the service via the listener pattern
            }

            // Handle boot completion
            Intent.ACTION_BOOT_COMPLETED -> {
                // Check if we should restart the service
                val shouldAutoStart = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    .getBoolean("auto_start_on_boot", false)

                if (shouldAutoStart) {
                    Log.d(TAG, "Auto starting service after boot")
                    // We need to start the main activity first to initialize everything
                    val mainIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        putExtra("auto_start", true)
                    }
                    context.startActivity(mainIntent)
                }
            }

            // Handle other potential actions
            "com.mticon.aimobile.PAUSE_SERVICE" -> {
                // Example of another action that could be implemented
                Toast.makeText(context, "Service paused (feature coming soon)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Companion object with helper methods for sending broadcasts
     */
    companion object {
        /**
         * Send a broadcast to stop the service
         */
        fun stopService(context: Context) {
            val intent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = SignalListenerService.ACTION_STOP_SERVICE
            }
            context.sendBroadcast(intent)
        }

        /**
         * Send a broadcast to show service details
         */
        fun showDetails(context: Context) {
            val intent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = SignalListenerService.ACTION_SHOW_DETAILS
            }
            context.sendBroadcast(intent)
        }

        /**
         * Check if the API level supports direct boot
         */
        fun supportsDirectBoot(): Boolean {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
        }
    }
}