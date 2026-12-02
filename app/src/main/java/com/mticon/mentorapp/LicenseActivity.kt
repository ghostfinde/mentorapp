package com.mticon.mentorapp
import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.mticon.mentorapp.utils.LicenseValidator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.mticon.mentorapp.messages.MessageCheckWorker

class LicenseActivity : AppCompatActivity() {
    private val TAG = "LicenseActivity"
    private lateinit var licenseKeyInput: EditText
    private lateinit var activateButton: Button
    private lateinit var statusTextView: TextView
    private lateinit var infoTextView: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var licenseValidator: LicenseValidator
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_license)

        licenseValidator = LicenseValidator(this)
        licenseKeyInput = findViewById(R.id.license_key_input)
        activateButton = findViewById(R.id.activate_button)
        statusTextView = findViewById(R.id.status_text)
        infoTextView = findViewById(R.id.info_text)
        progressBar = findViewById(R.id.progress_bar)
        progressBar.visibility = View.GONE

        setupInfoText()

        if (licenseValidator.isLicenseValid()) {
            showLicenseInfo()
            setupContinueButton()
            return
        }

        activateButton.setOnClickListener {
            validateAndActivateLicense()
        }
    }
    private val isDebugBuild: Boolean = try {
        Class.forName("com.mticon.aimobile.BuildConfig")
            .getField("DEBUG")
            .getBoolean(null)
    } catch (e: Exception) {
        false
    }



    private fun setupInfoText() {
        val infoText = getString(R.string.license_help_text)
        val spannableString = SpannableString(infoText)

        val clickableSpan = object : ClickableSpan() {
            override fun onClick(widget: View) {
                showLicenseInfoDialog()
            }
        }

        spannableString.setSpan(
            clickableSpan,
            infoText.indexOf(getString(R.string.contact_support)),
            infoText.length,
            SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        infoTextView.text = spannableString
        infoTextView.movementMethod = LinkMovementMethod.getInstance()
    }

    private fun showLicenseInfoDialog() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.get_license_title))
            .setMessage(getString(R.string.get_license_message))
            .setPositiveButton("OK") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    private fun validateAndActivateLicense() {
        val licenseKey = licenseKeyInput.text.toString().trim()

        if (licenseKey.isEmpty()) {
            Toast.makeText(this, R.string.enter_license, Toast.LENGTH_SHORT).show()
            return
        }

        activateButton.isEnabled = false
        progressBar.visibility = View.VISIBLE
        statusTextView.text = getString(R.string.validating_license)

        executor.execute {
            try {
                val isValid = licenseValidator.validateLicense(licenseKey)

                runOnUiThread {
                    if (isValid) {
                        licenseValidator.saveLicense(licenseKey)
                        Toast.makeText(this, R.string.license_activated, Toast.LENGTH_SHORT).show()
                        statusTextView.text = getString(R.string.license_activated_success)
                        progressBar.visibility = View.GONE
                        showLicenseInfo()
                        setupContinueButton()

                        // Start the mentor-message poller now that there is a
                        // licence to poll with, and ask for notification
                        // permission here rather than on cold start — the ask
                        // makes sense at the moment the user has just connected
                        // to a mentor.
                        MessageCheckWorker.schedule(this)
                        requestNotificationPermissionIfNeeded()
                    } else {
                        statusTextView.text = getString(R.string.license_invalid)
                        Toast.makeText(this, licenseValidator.lastError ?: getString(R.string.license_invalid), Toast.LENGTH_LONG).show()
                        activateButton.isEnabled = true
                        progressBar.visibility = View.GONE
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error validating license", e)
                runOnUiThread {
                    statusTextView.text = getString(R.string.license_validation_error, e.message)
                    activateButton.isEnabled = true
                    progressBar.visibility = View.GONE
                }
            }
        }
    }

    private fun showLicenseInfo() {
        licenseKeyInput.visibility = View.GONE
        activateButton.visibility = View.GONE

        val licenseKey = licenseValidator.getLicenseKey() ?: "Unknown"
        val expiryDate = licenseValidator.getLicenseExpiryDate()
        val productName = licenseValidator.getProductName()

        val expiryText = if (expiryDate > 0) {
            val dateFormat = SimpleDateFormat("MMMM dd, yyyy", Locale.getDefault())
            getString(R.string.valid_until, dateFormat.format(Date(expiryDate)))
        } else {
            getString(R.string.no_expiration_date)
        }

        val maskedKey = if (licenseKey.length > 8) {
            val firstPart = licenseKey.substring(0, 4)
            val lastPart = licenseKey.substring(licenseKey.length - 4)
            "$firstPart-****-$lastPart"
        } else {
            licenseKey
        }

        statusTextView.text = getString(R.string.license_info_format, productName, maskedKey, expiryText)
    }

    private fun setupContinueButton() {
        val continueButton = findViewById<Button>(R.id.continue_button).apply {
            visibility = View.VISIBLE
            text = getString(R.string.continue_to_app)
            setOnClickListener { navigateToNextScreen() }
        }
    }

    private fun navigateToNextScreen() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    override fun onBackPressed() {
        if (licenseValidator.isLicenseValid()) {
            super.onBackPressed()
        } else {
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.exit_app_title))
                .setMessage(getString(R.string.exit_app_message))
                .setPositiveButton(getString(R.string.yes)) { _, _ -> finishAffinity() }
                .setNegativeButton(getString(R.string.no), null)
                .show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
    /**
     * Asks for POST_NOTIFICATIONS once, right after activation.
     *
     * Android 13+ only. Asked here instead of on first launch because a
     * permission prompt shown before the user knows what the app does is the
     * one most likely to be denied — and a denial is permanent from the app's
     * side. Denial is not fatal: the inbox still works, and nothing re-prompts.
     */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_POST_NOTIFICATIONS
            )
        }
    }

    private companion object {
        const val REQ_POST_NOTIFICATIONS = 7331
    }

}