package com.mticon.mentorapp.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.api.LicenseResponse
import com.mticon.mentorapp.api.getStatusMessage
import com.mticon.mentorapp.api.isLicenseUsable
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class LicenseValidator(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val apiService: ApiService = ApiService.create(context, debugMode = true)

    companion object {
        private const val TAG = "LicenseValidator"
        private const val PREFS_NAME = "LicensePrefs"
        private const val KEY_LICENSE = "license_key"
        private const val KEY_ACTIVE_LICENSE = "active_license_key"
        private const val KEY_EXPIRY = "expiry_date"
        private const val KEY_PRODUCT_NAME = "product_name"
        private const val KEY_PRODUCT_ID = "product_id"
        private const val KEY_API_CODE = "api_code"
        private const val KEY_ALL_LICENSES = "all_licenses"
        private const val KEY_LICENSE_DETAILS = "license_details_"

        // New subscription-related keys
        private const val KEY_REQUIRES_SUBSCRIPTION = "requires_subscription_"
        private const val KEY_SUBSCRIPTION_ACTIVE = "subscription_active_"
        private const val KEY_LICENSE_TYPE = "license_type_"

        private const val DATE_FORMAT = "yyyy-MM-dd"
    }

    /**
     * Validate a license key with the server
     */
    /** Why the last [validateLicense] call failed, in words the student can act on. */
    var lastError: String? = null
        private set

    fun validateLicense(licenseKey: String): Boolean {
        lastError = null
        return try {
            Log.d(TAG, "Validating license: ${licenseKey.take(8)}...")

            val response = apiService.validateLicense(
                licenseKey = licenseKey,
                deviceId = ApiService.getDeviceId()
            ).execute()

            if (response.isSuccessful) {
                val licenseResponse = response.body()
                Log.d(TAG, "License validation response: $licenseResponse")

                if (licenseResponse != null && licenseResponse.isLicenseUsable()) {
                    // Save license details
                    saveLicenseDetails(licenseKey, licenseResponse)
                    Log.d(TAG, "License validated successfully: ${licenseResponse.getStatusMessage()}")
                    return true
                } else {
                    val errorMsg = licenseResponse?.getStatusMessage() ?: "License validation failed"
                    if (licenseResponse?.success == false) removeLicense(licenseKey)
                    lastError = errorMsg
                    Log.w(TAG, "License validation failed: $errorMsg")
                    return false
                }
            } else {
                Log.e(TAG, "License validation failed with code: ${response.code()}")
                lastError = "Server error (${response.code()}). Try again shortly."
                return false
            }
        } catch (e: java.io.IOException) {
            Log.e(TAG, "Network error validating license", e)
            lastError = "Can't reach the server. Check your internet connection and try again."
            false
        } catch (e: Exception) {
            Log.e(TAG, "Error validating license", e)
            lastError = "Couldn't check that licence: ${e.message}"
            false
        }
    }

    /**
     * Save license details to SharedPreferences
     */
    private fun saveLicenseDetails(licenseKey: String, response: LicenseResponse) {
        val editor = prefs.edit()

        // Save general license info
        editor.putString(KEY_LICENSE, licenseKey)
        editor.putString(KEY_PRODUCT_NAME, response.productName)
        response.productId?.let { editor.putInt(KEY_PRODUCT_ID, it) }
        response.apiCode?.let { editor.putString(KEY_API_CODE, it) }

        // An undated key must not inherit the previous key's expiry.
        editor.putLong(KEY_EXPIRY, 0L)
        response.expiryDate?.let { expiryDateStr ->
            try {
                val dateFormat = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
                val expiryDate = dateFormat.parse(expiryDateStr)
                editor.putLong(KEY_EXPIRY, expiryDate?.time ?: 0)
            } catch (e: Exception) {
                Log.e(TAG, "Error parsing expiry date: $expiryDateStr", e)
                editor.putLong(KEY_EXPIRY, 0)
            }
        }

        // Save subscription-related fields
        editor.putBoolean(KEY_REQUIRES_SUBSCRIPTION + licenseKey, response.requiresSubscription)
        response.subscriptionActive?.let {
            editor.putBoolean(KEY_SUBSCRIPTION_ACTIVE + licenseKey, it)
        }
        editor.putString(KEY_LICENSE_TYPE + licenseKey,
            if (response.requiresSubscription) "subscription" else "perpetual")

        // Save detailed license info as JSON
        val licenseDetails = JSONObject().apply {
            put("licenseKey", licenseKey)
            put("productName", response.productName ?: "Unknown")
            put("productId", response.productId ?: 0)
            put("expiryDate", response.expiryDate ?: "")
            put("apiCode", response.apiCode ?: "")
            put("requiresSubscription", response.requiresSubscription)
            put("subscriptionActive", response.subscriptionActive ?: false)
            put("licenseType", if (response.requiresSubscription) "subscription" else "perpetual")
            put("deviceLimit", response.deviceLimit ?: 1)
            put("devicesUsed", response.devicesUsed ?: 0)
        }
        editor.putString(KEY_LICENSE_DETAILS + licenseKey, licenseDetails.toString())

        // Add to all licenses set
        val allLicenses = getAllLicenses().toMutableSet()
        allLicenses.add(licenseKey)
        editor.putStringSet(KEY_ALL_LICENSES, allLicenses)

        editor.apply()
        Log.d(TAG, "License details saved for: ${licenseKey.take(8)}...")
    }

    /**
     * Save a validated license
     */
    fun saveLicense(licenseKey: String) {
        prefs.edit().putString(KEY_LICENSE, licenseKey).apply()
        setActiveLicense(licenseKey)
        Log.d(TAG, "License saved: ${licenseKey.take(8)}...")
    }

    /**
     * Set active license
     */
    fun setActiveLicense(licenseKey: String) {
        prefs.edit().putString(KEY_ACTIVE_LICENSE, licenseKey).apply()

        // Load license-specific details for the active license
        val details = getLicenseDetails(licenseKey)
        details?.let {
            prefs.edit().apply {
                putString(KEY_PRODUCT_NAME, it["productName"] as? String)
                putString(KEY_API_CODE, it["apiCode"] as? String)
                (it["productId"] as? Int)?.let { id -> putInt(KEY_PRODUCT_ID, id) }

                putLong(KEY_EXPIRY, 0L)
                val expiryDateStr = it["expiryDate"] as? String
                if (!expiryDateStr.isNullOrEmpty()) {
                    try {
                        val dateFormat = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
                        val expiryDate = dateFormat.parse(expiryDateStr)
                        putLong(KEY_EXPIRY, expiryDate?.time ?: 0)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error parsing expiry date", e)
                    }
                }
                apply()
            }
        }

        Log.d(TAG, "Active license set: ${licenseKey.take(8)}...")
    }

    /**
     * Get active license key
     */
    fun getActiveLicenseKey(): String? {
        return prefs.getString(KEY_ACTIVE_LICENSE, null) ?: prefs.getString(KEY_LICENSE, null)
    }

    /**
     * Check if license is valid (not expired and usable)
     */
    fun isLicenseValid(): Boolean {
        val licenseKey = getActiveLicenseKey() ?: return false

        // Check if license requires subscription
        if (requiresSubscription(licenseKey)) {
            // For subscription licenses, check if subscription is active
            if (!isSubscriptionActive(licenseKey)) {
                Log.w(TAG, "License requires active subscription")
                return false
            }
        }

        // Check expiry date
        val expiryDate = getLicenseExpiryDate()
        if (expiryDate > 0) {
            val isExpired = System.currentTimeMillis() > expiryDate
            if (isExpired) {
                Log.w(TAG, "License has expired")
                return false
            }
        }

        return true
    }

    /**
     * Check if a license requires subscription
     */
    fun requiresSubscription(licenseKey: String): Boolean {
        return prefs.getBoolean(KEY_REQUIRES_SUBSCRIPTION + licenseKey, false)
    }

    /**
     * Check if subscription is active for a license
     */
    fun isSubscriptionActive(licenseKey: String): Boolean {
        // If license doesn't require subscription, return true
        if (!requiresSubscription(licenseKey)) return true

        // Check subscription status
        return prefs.getBoolean(KEY_SUBSCRIPTION_ACTIVE + licenseKey, false)
    }

    /**
     * Get license type ("perpetual" or "subscription")
     */
    fun getLicenseType(licenseKey: String): String {
        return prefs.getString(KEY_LICENSE_TYPE + licenseKey, "perpetual") ?: "perpetual"
    }

    /**
     * Get user-friendly license type display
     */
    fun getLicenseTypeDisplay(licenseKey: String): String {
        return when {
            !requiresSubscription(licenseKey) -> "Perpetual License"
            isSubscriptionActive(licenseKey) -> "Subscription (Active)"
            else -> "Subscription (Inactive)"
        }
    }

    /**
     * Get license status message
     */
    fun getLicenseStatusMessage(licenseKey: String): String {
        return when {
            !requiresSubscription(licenseKey) -> "No subscription required"
            isSubscriptionActive(licenseKey) -> "Subscription active"
            else -> "Subscription inactive"
        }
    }

    /**
     * Check if active license can be used
     */
    fun canUseLicense(): Boolean {
        val licenseKey = getActiveLicenseKey() ?: return false

        // Check subscription requirement
        if (requiresSubscription(licenseKey) && !isSubscriptionActive(licenseKey)) {
            return false
        }

        // Check expiry
        return isLicenseValid()
    }

    /**
     * Get all stored licenses
     */
    fun getAllLicenses(): Set<String> {
        return prefs.getStringSet(KEY_ALL_LICENSES, emptySet()) ?: emptySet()
    }

    /**
     * Get license details
     */
    fun getLicenseDetails(licenseKey: String): Map<String, Any>? {
        val detailsJson = prefs.getString(KEY_LICENSE_DETAILS + licenseKey, null) ?: return null

        return try {
            val json = JSONObject(detailsJson)
            mapOf(
                "licenseKey" to json.getString("licenseKey"),
                "productName" to json.getString("productName"),
                "productId" to json.getInt("productId"),
                "expiryDate" to json.getString("expiryDate"),
                "apiCode" to json.getString("apiCode"),
                "requiresSubscription" to json.getBoolean("requiresSubscription"),
                "subscriptionActive" to json.getBoolean("subscriptionActive"),
                "licenseType" to json.getString("licenseType"),
                "deviceLimit" to json.getInt("deviceLimit"),
                "devicesUsed" to json.getInt("devicesUsed")
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing license details", e)
            null
        }
    }

    /**
     * Remove a license
     */
    fun removeLicense(licenseKey: String) {
        val allLicenses = getAllLicenses().toMutableSet()
        allLicenses.remove(licenseKey)

        prefs.edit().apply {
            putStringSet(KEY_ALL_LICENSES, allLicenses)
            remove(KEY_LICENSE_DETAILS + licenseKey)
            remove(KEY_REQUIRES_SUBSCRIPTION + licenseKey)
            remove(KEY_SUBSCRIPTION_ACTIVE + licenseKey)
            remove(KEY_LICENSE_TYPE + licenseKey)

            // If removing active license, clear it
            if (getActiveLicenseKey() == licenseKey) {
                remove(KEY_ACTIVE_LICENSE)
                remove(KEY_LICENSE)
                remove(KEY_PRODUCT_NAME)
                remove(KEY_API_CODE)
                remove(KEY_PRODUCT_ID)
                remove(KEY_EXPIRY)
            }
            apply()
        }

        Log.d(TAG, "License removed: ${licenseKey.take(8)}...")
    }

    /**
     * Refresh license status from server
     */
    fun refreshLicenseStatus(licenseKey: String, callback: (Boolean, String) -> Unit) {
        Thread {
            try {
                val response = apiService.validateLicense(
                    licenseKey = licenseKey,
                    deviceId = ApiService.getDeviceId()
                ).execute()

                if (response.isSuccessful) {
                    val licenseResponse = response.body()
                    if (licenseResponse != null) {
                        if (licenseResponse.success) {
                            saveLicenseDetails(licenseKey, licenseResponse)
                        } else {
                            removeLicense(licenseKey)
                        }
                        val isUsable = licenseResponse.isLicenseUsable()
                        val message = licenseResponse.getStatusMessage()
                        callback(isUsable, message)
                    } else {
                        callback(false, "Failed to refresh license status")
                    }
                } else {
                    callback(false, "Server error: ${response.code()}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error refreshing license", e)
                callback(false, "Error: ${e.message}")
            }
        }.start()
    }

    // Legacy methods for backward compatibility
    fun getLicenseKey(): String? = getActiveLicenseKey()
    fun getLicenseExpiryDate(): Long = prefs.getLong(KEY_EXPIRY, 0)
    fun getProductName(): String = prefs.getString(KEY_PRODUCT_NAME, "Unknown Product") ?: "Unknown Product"
    fun getApiCode(): String? = prefs.getString(KEY_API_CODE, null)
    fun getProductId(): Int = prefs.getInt(KEY_PRODUCT_ID, 0)
}