package com.mticon.mentorapp.utils

import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * PermissionChecker - Utility to ONLY check overlay permission
 *
 * NO BATTERY OPTIMIZATION
 * NO OTHER PERMISSIONS
 * ONLY DRAW ON TOP / OVERLAY PERMISSION
 */
object PermissionChecker {

    /**
     * Check if overlay permission (Draw on Top) is granted
     * Works on all Android versions
     */
    fun hasOverlayPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // Android 6.0+ (API 23+)
            Settings.canDrawOverlays(context)
        } else {
            // Android 5.1 and below - permission granted by default
            true
        }
    }

    /**
     * Get user-friendly permission name
     */
    fun getPermissionName(): String {
        return "Draw on Top"
    }

    /**
     * Check Android version and return appropriate message
     */
    fun getPermissionMessage(context: Context): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (hasOverlayPermission(context)) {
                "✓ Draw on Top permission is granted"
            } else {
                "× Draw on Top permission is required"
            }
        } else {
            "✓ Draw on Top permission is granted (Android ${Build.VERSION.RELEASE})"
        }
    }

    // ==========================================
    // DO NOT ADD ANY BATTERY-RELATED METHODS
    // DO NOT ADD ANY OTHER PERMISSION CHECKS
    // ONLY OVERLAY PERMISSION
    // ==========================================
}