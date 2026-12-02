package com.mticon.mentorapp.utils

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.appcompat.app.AlertDialog
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.api.VersionResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.awaitResponse

class VersionManager(private val context: Context) {
    private val TAG = "VersionManager"
    private val PREFS_NAME = "version_prefs"
    private val KEY_LAST_CHECK = "last_version_check"
    private val KEY_SKIP_VERSION = "skip_version"
    private val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L // 24 hours

    companion object {
        private const val PLAY_STORE_PACKAGE = "com.android.vending"
    }

    /**
     * Get current app version name
     */
    fun getCurrentVersion(): String {
        return try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            packageInfo.versionName ?: "1.0.0"
        } catch (e: Exception) {
            Log.e(TAG, "Error getting current version", e)
            "1.0.0"
        }
    }

    /**
     * Get current app version code
     */
    fun getCurrentVersionCode(): Long {
        return try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting current version code", e)
            1L
        }
    }

    /**
     * Check if we should perform version check based on last check time
     */
    fun shouldCheckForUpdate(): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastCheck = prefs.getLong(KEY_LAST_CHECK, 0)
        val currentTime = System.currentTimeMillis()

        return (currentTime - lastCheck) > CHECK_INTERVAL_MS
    }

    /**
     * Update last check timestamp
     */
    private fun updateLastCheckTime() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    /**
     * Check if user chose to skip this version
     */
    fun isVersionSkipped(versionCode: Long): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val skippedVersion = prefs.getLong(KEY_SKIP_VERSION, -1)
        return skippedVersion == versionCode
    }

    /**
     * Mark a version as skipped
     */
    fun skipVersion(versionCode: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_SKIP_VERSION, versionCode).apply()
    }

    /**
     * Clear skipped version (e.g., when user manually checks for updates)
     */
    fun clearSkippedVersion() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_SKIP_VERSION).apply()
    }

    /**
     * Check for app updates from server
     */
    suspend fun checkForUpdates(apiService: ApiService, forceCheck: Boolean = false): UpdateCheckResult {
        return withContext(Dispatchers.IO) {
            try {
                // Check if we should perform the check
                if (!forceCheck && !shouldCheckForUpdate()) {
                    Log.d(TAG, "Skipping version check - checked recently")
                    return@withContext UpdateCheckResult.NoUpdateNeeded
                }

                val currentVersionCode = getCurrentVersionCode()
                val currentVersion = getCurrentVersion()

                Log.d(TAG, "Checking for updates. Current version: $currentVersion ($currentVersionCode)")

                // Make API call to check for updates
                val response = apiService.checkAppVersion(
                    currentVersion = currentVersion,
                    currentVersionCode = currentVersionCode.toInt()
                ).awaitResponse()

                updateLastCheckTime()

                if (response.isSuccessful) {
                    val versionInfo = response.body()

                    if (versionInfo?.success == true && versionInfo.updateAvailable == true) {
                        val latestVersionCode = versionInfo.latestVersionCode ?: 0L

                        // Check if user already skipped this version (unless force check)
                        if (!forceCheck && isVersionSkipped(latestVersionCode)) {
                            Log.d(TAG, "User previously skipped version $latestVersionCode")
                            return@withContext UpdateCheckResult.NoUpdateNeeded
                        }

                        Log.d(TAG, "Update available: ${versionInfo.latestVersion}")
                        return@withContext UpdateCheckResult.UpdateAvailable(versionInfo)
                    } else {
                        Log.d(TAG, "No updates available")
                        return@withContext UpdateCheckResult.NoUpdateNeeded
                    }
                } else {
                    val errorMsg = "Failed to check for updates: ${response.code()}"
                    Log.e(TAG, errorMsg)
                    return@withContext UpdateCheckResult.Error(errorMsg)
                }
            } catch (e: Exception) {
                val errorMsg = "Error checking for updates: ${e.message}"
                Log.e(TAG, errorMsg, e)
                return@withContext UpdateCheckResult.Error(errorMsg)
            }
        }
    }

    /**
     * Show update dialog to user
     */
    fun showUpdateDialog(
        versionInfo: VersionResponse,
        onUpdateClicked: () -> Unit,
        onSkipClicked: (() -> Unit)? = null,
        onLaterClicked: (() -> Unit)? = null
    ) {
        val builder = AlertDialog.Builder(context)
        builder.setTitle("🎉 Update Available!")

        val message = buildString {
            append("A new version of the app is available!\n\n")
            append("Current Version: ${getCurrentVersion()}\n")
            append("Latest Version: ${versionInfo.latestVersion}\n\n")

            append("✨ What's New in This Update:\n")
            append("• Improved trading performance and stability\n")
            append("• Mentor messaging feature - Check new messages from your mentor\n")
            append("• Enhanced user interface and experience\n\n")

            if (!versionInfo.releaseNotes.isNullOrEmpty()) {
                append(versionInfo.releaseNotes)
                append("\n\n")
            }

            if (versionInfo.isForceUpdate == true) {
                append("⚠️ IMPORTANT INSTALLATION INSTRUCTIONS:\n")
                append("DO NOT delete the app! Simply download and install the new version - it will automatically update the existing app.\n\n")
                append("This is a mandatory update. Please update to continue using the app.")
            } else {
                append("📥 Installation Instructions:\n")
                append("DO NOT delete the app! Simply download and install the new version - it will automatically update the existing app.\n\n")
                append("Update now to enjoy the latest features and improvements!")
            }
        }

        builder.setMessage(message)

        // If it's a force update, only show Update button
        if (versionInfo.isForceUpdate == true) {
            builder.setCancelable(false)
            builder.setPositiveButton("Update Now") { dialog, _ ->
                onUpdateClicked()
                dialog.dismiss()
            }
        } else {
            builder.setCancelable(true)

            // Update Now button
            builder.setPositiveButton("Update Now") { dialog, _ ->
                onUpdateClicked()
                dialog.dismiss()
            }

            // Later button
            builder.setNegativeButton("Later") { dialog, _ ->
                onLaterClicked?.invoke()
                dialog.dismiss()
            }

            // Skip this version button
            if (onSkipClicked != null) {
                builder.setNeutralButton("Skip Version") { dialog, _ ->
                    versionInfo.latestVersionCode?.let { skipVersion(it) }
                    onSkipClicked.invoke()
                    dialog.dismiss()
                }
            }
        }

        val dialog = builder.create()
        dialog.show()
    }

    /**
     * Open app in Play Store for update
     */
    fun openPlayStore() {
        try {
            val packageName = context.packageName

            // Try to open in Play Store app
            try {
                val playStoreIntent = Intent(Intent.ACTION_VIEW).apply {
                    data = Uri.parse("market://details?id=$packageName")
                    setPackage(PLAY_STORE_PACKAGE)
                }
                context.startActivity(playStoreIntent)
            } catch (e: Exception) {
                // If Play Store app is not available, open in browser
                val browserIntent = Intent(Intent.ACTION_VIEW).apply {
                    data = Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
                }
                context.startActivity(browserIntent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error opening Play Store", e)
        }
    }

    /**
     * Download and install APK from direct link
     */
    fun downloadAndInstallApk(downloadUrl: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(downloadUrl)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading APK", e)
            // Fallback to opening in browser
            try {
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl))
                context.startActivity(browserIntent)
            } catch (ex: Exception) {
                Log.e(TAG, "Error opening download URL in browser", ex)
            }
        }
    }
}

/**
 * Result of version check
 */
sealed class UpdateCheckResult {
    object NoUpdateNeeded : UpdateCheckResult()
    data class UpdateAvailable(val versionInfo: VersionResponse) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}