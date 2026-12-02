package com.mticon.mentorapp.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.mticon.mentorapp.PermissionActivity

/**
 * PermissionHelper - Utility class for managing app permissions
 *
 * Provides easy methods to check and request overlay permission
 * and handles permission status persistence
 */
object PermissionHelper {

    /**
     * Check if the overlay permission is granted
     * This checks both the saved status and actual system permission
     */
    fun hasOverlayPermission(context: Context): Boolean {
        return PermissionActivity.isOverlayPermissionGranted(context)
    }

    /**
     * Request overlay permission by opening system settings
     * Call this from any activity when you need to request permission
     */
    fun requestOverlayPermission(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.canDrawOverlays(context)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                context.startActivity(intent)
            }
        }
    }

    /**
     * Clear saved permission status
     * Use this if you want to force permission check again (e.g., in settings)
     */
    fun clearSavedPermissionStatus(context: Context) {
        PermissionActivity.saveOverlayPermissionStatus(context, false)
    }

    /**
     * Check and update permission status
     * Call this when returning from permission settings
     */
    fun updatePermissionStatus(context: Context): Boolean {
        val isGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

        PermissionActivity.saveOverlayPermissionStatus(context, isGranted)
        return isGranted
    }
}