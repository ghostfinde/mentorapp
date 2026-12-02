package com.mticon.mentorapp.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.text.SimpleDateFormat
import java.util.*

class SubscriptionManager(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val TAG = "SubscriptionManager"
        private const val PREFS_NAME = "AppSubscriptionPrefs"
        private const val KEY_SUBSCRIPTION_ACTIVE = "app_subscription_active"
        private const val KEY_SUBSCRIPTION_EXPIRY = "app_subscription_expiry"
        private const val KEY_SUBSCRIPTION_TYPE = "app_subscription_type"
        private const val KEY_PAYMENT_ID = "app_payment_id"
        private const val KEY_PAYMENT_TOKEN = "app_payment_token"
        private const val DATE_FORMAT = "yyyy-MM-dd HH:mm:ss"
    }

    /**
     * Check if user has an active app subscription
     */
    fun hasActiveSubscription(): Boolean {
        val isActive = prefs.getBoolean(KEY_SUBSCRIPTION_ACTIVE, false)
        val expiryStr = prefs.getString(KEY_SUBSCRIPTION_EXPIRY, null)

        Log.d(TAG, "Checking subscription status - isActive: $isActive, expiry: $expiryStr")

        if (!isActive) {
            Log.d(TAG, "No subscription marked as active")
            return false
        }

        if (expiryStr == null) {
            Log.d(TAG, "No expiry date found")
            return false
        }

        try {
            val dateFormat = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
            val expiryDate = dateFormat.parse(expiryStr)
            val currentTime = Calendar.getInstance().time

            if (expiryDate != null) {
                val isValid = expiryDate.after(currentTime)
                Log.d(TAG, "Expiry date: $expiryDate, Current: $currentTime, Valid: $isValid")

                if (isValid) {
                    Log.d(TAG, "Active app subscription found, expires: $expiryStr")
                    return true
                } else {
                    // Subscription expired, clear it
                    clearSubscription()
                    Log.d(TAG, "App subscription expired: $expiryStr")
                }
            } else {
                Log.e(TAG, "Failed to parse expiry date: $expiryStr")
                clearSubscription()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing expiry date: $expiryStr", e)
            clearSubscription()
        }

        return false
    }

    /**
     * Save subscription after successful payment
     */
    fun saveSubscription(
        subscriptionType: String,
        durationDays: Int,
        paymentId: String? = null,
        paymentToken: String? = null
    ) {
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, durationDays)
        val expiryDate = calendar.time

        val dateFormat = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
        val expiryDateStr = dateFormat.format(expiryDate)

        prefs.edit()
            .putBoolean(KEY_SUBSCRIPTION_ACTIVE, true)
            .putString(KEY_SUBSCRIPTION_EXPIRY, expiryDateStr)
            .putString(KEY_SUBSCRIPTION_TYPE, subscriptionType)
            .apply {
                paymentId?.let { putString(KEY_PAYMENT_ID, it) }
                paymentToken?.let { putString(KEY_PAYMENT_TOKEN, it) }
            }
            .apply()

        Log.d(TAG, "Subscription saved: $subscriptionType until $expiryDateStr")
    }

    /**
     * Mirrors the server's record (the server is the authority in MentorApp).
     * [expiresAt] is "yyyy-MM-dd HH:mm:ss" in server time; null/blank clears.
     */
    fun saveFromServer(subscriptionType: String?, expiresAt: String?) {
        if (expiresAt.isNullOrBlank() || subscriptionType.isNullOrBlank()) {
            clearSubscription()
            return
        }
        prefs.edit()
            .putBoolean(KEY_SUBSCRIPTION_ACTIVE, true)
            .putString(KEY_SUBSCRIPTION_EXPIRY, expiresAt)
            .putString(KEY_SUBSCRIPTION_TYPE, subscriptionType)
            .apply()
    }

    /**
     * Get subscription expiry date
     */
    fun getSubscriptionExpiryDate(): String? {
        return prefs.getString(KEY_SUBSCRIPTION_EXPIRY, null)
    }

    /**
     * Get subscription type
     */
    fun getSubscriptionType(): String? {
        return prefs.getString(KEY_SUBSCRIPTION_TYPE, null)
    }

    /**
     * Get days remaining in subscription
     */
    fun getDaysRemaining(): Int {
        val expiryStr = prefs.getString(KEY_SUBSCRIPTION_EXPIRY, null) ?: return 0

        try {
            val dateFormat = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
            val expiryDate = dateFormat.parse(expiryStr) ?: return 0
            val currentTime = Calendar.getInstance().time

            val diffMillis = expiryDate.time - currentTime.time
            val days = (diffMillis / (1000 * 60 * 60 * 24)).toInt()

            return if (days > 0) days else 0
        } catch (e: Exception) {
            Log.e(TAG, "Error calculating days remaining", e)
            return 0
        }
    }

    /**
     * Clear subscription data
     */
    fun clearSubscription() {
        prefs.edit()
            .putBoolean(KEY_SUBSCRIPTION_ACTIVE, false)
            .remove(KEY_SUBSCRIPTION_EXPIRY)
            .remove(KEY_SUBSCRIPTION_TYPE)
            .remove(KEY_PAYMENT_ID)
            .remove(KEY_PAYMENT_TOKEN)
            .apply()
        Log.d(TAG, "Subscription data cleared")
    }

    /**
     * Check if subscription is expiring soon (within 7 days)
     */
    fun isExpiringSoon(): Boolean {
        val daysRemaining = getDaysRemaining()
        return daysRemaining in 1..7
    }
}