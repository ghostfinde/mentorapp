package com.mticon.mentorapp

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/**
 * PermissionActivity - ONLY handles SYSTEM_ALERT_WINDOW (Draw on Top) permission
 *
 * NO BATTERY OPTIMIZATION
 * NO OTHER PERMISSIONS
 * ONLY OVERLAY PERMISSION
 *
 * Compatible with all Android versions (API 14+)
 */
class PermissionActivity : AppCompatActivity() {

    private val OVERLAY_PERMISSION_REQUEST_CODE = 1001
    private lateinit var sharedPreferences: SharedPreferences

    companion object {
        private const val PREFS_NAME = "AppPermissionsPrefs"
        private const val KEY_OVERLAY_PERMISSION_GRANTED = "overlay_permission_granted"

        /**
         * Check if overlay permission is granted
         * ONLY checks SYSTEM_ALERT_WINDOW permission
         */
        fun isOverlayPermissionGranted(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedStatus = prefs.getBoolean(KEY_OVERLAY_PERMISSION_GRANTED, false)

            // Verify actual overlay permission status
            val actualStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // Android 6.0+: Check overlay permission
                Settings.canDrawOverlays(context)
            } else {
                // Below Android 6.0: Permission granted by default
                true
            }

            // Sync saved status with actual status
            if (savedStatus != actualStatus) {
                prefs.edit().putBoolean(KEY_OVERLAY_PERMISSION_GRANTED, actualStatus).apply()
            }

            return actualStatus
        }

        /**
         * Save overlay permission status
         */
        fun saveOverlayPermissionStatus(context: Context, isGranted: Boolean) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_OVERLAY_PERMISSION_GRANTED, isGranted).apply()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize SharedPreferences
        sharedPreferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // Check if overlay permission is already granted
        if (isOverlayPermissionGranted(this)) {
            // Already granted, go to MainActivity
            proceedToMainActivity()
            return
        }

        setContentView(R.layout.activity_permission)

        val btnAllowDrawOnTop: Button = findViewById(R.id.btnAllowDrawOnTop)

        btnAllowDrawOnTop.setOnClickListener {
            requestOverlayPermissionOnly()
        }

        // Handle back button - prevent exiting without permission
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                Toast.makeText(
                    this@PermissionActivity,
                    "Please grant 'Draw on Top' permission to continue",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
    }

    /**
     * Request ONLY overlay permission
     * NO battery optimization or other settings
     */
    private fun requestOverlayPermissionOnly() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // Android 6.0+: Request overlay permission
            if (!Settings.canDrawOverlays(this)) {
                // Open overlay permission settings
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivityForResult(intent, OVERLAY_PERMISSION_REQUEST_CODE)
            } else {
                // Already granted
                savePermissionAndProceed()
            }
        } else {
            // Below Android 6.0: Permission granted automatically
            savePermissionAndProceed()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == OVERLAY_PERMISSION_REQUEST_CODE) {
            checkOverlayPermissionAndProceed()
        }
    }

    override fun onResume() {
        super.onResume()
        // Check permission when returning from settings
        checkOverlayPermissionAndProceed()
    }

    /**
     * Check ONLY overlay permission status
     */
    private fun checkOverlayPermissionAndProceed() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (Settings.canDrawOverlays(this)) {
                // Permission granted
                savePermissionAndProceed()
            } else {
                // Permission still not granted
                Toast.makeText(
                    this,
                    "'Draw on Top' permission is required",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            // Below Android 6.0: Always proceed
            savePermissionAndProceed()
        }
    }

    private fun savePermissionAndProceed() {
        // Save permission status
        saveOverlayPermissionStatus(this, true)
        proceedToMainActivity()
    }

    private fun proceedToMainActivity() {
        val intent = Intent(this, MainActivity::class.java)
        startActivity(intent)
        finish()
    }
}