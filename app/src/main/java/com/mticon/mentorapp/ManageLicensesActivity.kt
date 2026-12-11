package com.mticon.mentorapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.mticon.mentorapp.store.MentorCheckoutActivity
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.LicenseValidator
import com.mticon.mentorapp.utils.SubscriptionManager
import com.mticon.mentorapp.utils.ThemeHelper
import java.text.SimpleDateFormat
import java.util.*

class ManageLicensesActivity : AppCompatActivity() {
    private val TAG = "ManageLicensesActivity"

    private lateinit var rootLayout: ConstraintLayout
    private lateinit var licenseKeyInput: TextInputEditText
    private lateinit var addLicenseButton: MaterialButton
    private lateinit var licensesRecyclerView: RecyclerView
    private lateinit var progressBar: ProgressBar
    private lateinit var emptyStateText: TextView
    private lateinit var licensesHeader: TextView
    private lateinit var btnBack: ImageView
    private lateinit var subscriptionStatusCard: androidx.cardview.widget.CardView
    private lateinit var subscriptionStatusText: TextView
    private lateinit var manageSubscriptionButton: MaterialButton
    private lateinit var bottomNavigation: BottomNavigationView

    // ---- Free (no-mentor) license views ----
    private lateinit var freeLicenseCard: androidx.cardview.widget.CardView
    private lateinit var freeLicenseKeyText: TextView
    private lateinit var copyLicenseButton: MaterialButton
    private lateinit var openDerivButton: MaterialButton

    private lateinit var licenseValidator: LicenseValidator
    private lateinit var credentialsManager: CredentialsManager
    private lateinit var subscriptionManager: SubscriptionManager
    private lateinit var adapter: LicensesAdapter

    private var isFromSplash = false
    private var licenceOnEntry: String? = null
    private var pendingLicenseActivation: String? = null

    // Activity result launcher for subscription
    private val subscriptionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        Log.d(TAG, "Subscription result received: resultCode=${result.resultCode}")

        if (result.resultCode == RESULT_OK) {
            val data = result.data
            val subscriptionActivated = data?.getBooleanExtra("subscription_activated", false) ?: false
            val licenseKey = data?.getStringExtra("license_key")

            Log.d(TAG, "Subscription activated: $subscriptionActivated, License: $licenseKey")

            if (subscriptionActivated) {
                Toast.makeText(this, "Subscription activated successfully!", Toast.LENGTH_SHORT).show()

                // Now activate the pending license if available
                if (!licenseKey.isNullOrEmpty()) {
                    Log.d(TAG, "Activating pending license: $licenseKey")
                    activateLicenseAfterSubscription(licenseKey)
                } else if (!pendingLicenseActivation.isNullOrEmpty()) {
                    Log.d(TAG, "Activating pending license from variable: $pendingLicenseActivation")
                    activateLicenseAfterSubscription(pendingLicenseActivation!!)
                }

                // Clear pending license
                pendingLicenseActivation = null
            } else {
                Toast.makeText(this, "Subscription not activated", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Subscription required to activate this license", Toast.LENGTH_LONG).show()
            pendingLicenseActivation = null
        }

        // Always refresh the UI
        updateSubscriptionStatus()
        loadLicenses()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_manage_licenses)

        supportActionBar?.hide()

        licenseValidator = LicenseValidator(this)
        licenceOnEntry = licenseValidator.getActiveLicenseKey()
        credentialsManager = CredentialsManager(this)
        subscriptionManager = SubscriptionManager(this)

        initializeViews()
        applyTheme()
        setupBottomNavigation()
        setupRecyclerView()
        updateSubscriptionStatus()
        loadLicenses()
        setupClickListeners()
    }

    override fun onResume() {
        super.onResume()
        if (licenseValidator.getActiveLicenseKey() != licenceOnEntry) {
            loadLicenses()
            updateSubscriptionStatus()
            setResult(RESULT_OK)
        }
    }

    private fun initializeViews() {
        rootLayout = findViewById(R.id.rootLayout)
        licenseKeyInput = findViewById(R.id.license_key_input)
        addLicenseButton = findViewById(R.id.add_license_button)
        licensesRecyclerView = findViewById(R.id.licenses_recycler_view)
        progressBar = findViewById(R.id.progress_bar)
        emptyStateText = findViewById(R.id.empty_state_text)
        licensesHeader = findViewById(R.id.licenses_header)
        btnBack = findViewById(R.id.btnBack)
        subscriptionStatusCard = findViewById(R.id.subscription_status_card)
        subscriptionStatusText = findViewById(R.id.subscription_status_text)
        manageSubscriptionButton = findViewById(R.id.manage_subscription_button)
        bottomNavigation = findViewById(R.id.bottomNavigation)

        // Free (no-mentor) license views
        freeLicenseCard = findViewById(R.id.free_license_card)
        freeLicenseKeyText = findViewById(R.id.free_license_key_text)
        copyLicenseButton = findViewById(R.id.copy_license_button)
        openDerivButton = findViewById(R.id.open_deriv_button)

        // Make sure the displayed key matches the source of truth
        freeLicenseKeyText.text = MENTOR_FREE_LICENSE

        isFromSplash = intent.getBooleanExtra("FROM_SPLASH", false)

        if (isFromSplash) {
            btnBack.visibility = View.GONE
            bottomNavigation.visibility = View.GONE
        }
    }

    private fun applyTheme() {
        // Apply theme to root layout
        ThemeHelper.applyThemeToActivity(this, rootLayout)

        // Apply theme to cards
        ThemeHelper.applyThemeToCard(this, subscriptionStatusCard, false)
        ThemeHelper.applyThemeToCard(this, freeLicenseCard, false)

        // Apply theme to button
        val primaryColor = ThemeHelper.getThemeColor(this, "primary")
        addLicenseButton.setBackgroundColor(primaryColor)

        // Apply theme to bottom navigation
        ThemeHelper.applyThemeToBottomNavigation(this, bottomNavigation)

        // Apply text colors
        ThemeHelper.applyThemeToText(this, licensesHeader, false)
        ThemeHelper.applyThemeToText(this, emptyStateText, true)

        // Update progress bar color
        val accentColor = ThemeHelper.getThemeColor(this, "accent")
        progressBar.indeterminateTintList = android.content.res.ColorStateList.valueOf(accentColor)
    }

    private fun setupBottomNavigation() {
        bottomNavigation.setOnNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    if (licenseValidator.isLicenseValid() && credentialsManager.hasCredentials()) {
                        startActivity(Intent(this, MainActivity::class.java))
                        finish()
                    } else {
                        Toast.makeText(this, "Please complete setup first", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                R.id.nav_metatrader -> {
                    if (licenseValidator.isLicenseValid()) {
                        startActivity(Intent(this, MetaTraderActivity::class.java))
                    } else {
                        Toast.makeText(this, "Valid license required", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                R.id.nav_profile -> {
                    startActivity(Intent(this, ProfileActivity::class.java))
                    true
                }
                R.id.nav_help -> {
                    startActivity(Intent(this, HelpActivity::class.java))
                    true
                }
                else -> false
            }
        }
    }

    private fun setupClickListeners() {
        findViewById<MaterialButton>(R.id.buy_licence_button).apply {
            val mentor = TenantRepository.current(this@ManageLicensesActivity)
            visibility = if (mentor?.modules?.signals == true) View.VISIBLE else View.GONE
            setOnClickListener { startActivity(MentorCheckoutActivity.intent(this@ManageLicensesActivity, licenceShop = true)) }
        }
        btnBack.setOnClickListener {
            handleBackAction()
        }

        manageSubscriptionButton.setOnClickListener {
            openSubscriptionActivity(null)
        }

        addLicenseButton.setOnClickListener {
            val licenseKey = licenseKeyInput.text.toString().trim()
            if (licenseKey.isNotEmpty()) {
                validateAndAddLicense(licenseKey)
            } else {
                Toast.makeText(this, "Please enter a license key", Toast.LENGTH_SHORT).show()
            }
        }

        // Copy the free license key to clipboard and pre-fill the input field
        copyLicenseButton.setOnClickListener {
            copyFreeLicenseToClipboard()
        }

        // Explain the Deriv requirement, then open the Deriv sign-up link
        openDerivButton.setOnClickListener {
            showDerivRequirementDialog()
        }
    }

    private fun updateSubscriptionStatus() {
        val hasSubscription = subscriptionManager.hasActiveSubscription()

        Log.d(TAG, "Updating subscription status. Has subscription: $hasSubscription")

        // The free (no-mentor) license is ONLY revealed to users with an active subscription
        updateFreeLicenseVisibility(hasSubscription)

        if (hasSubscription) {
            subscriptionStatusCard.visibility = View.VISIBLE
            val daysRemaining = subscriptionManager.getDaysRemaining()
            val subscriptionType = subscriptionManager.getSubscriptionType() ?: "Unknown"

            subscriptionStatusText.text = "Active $subscriptionType\n$daysRemaining days remaining"
            subscriptionStatusText.setTextColor(getColor(R.color.status_green))
            manageSubscriptionButton.text = "Renew Subscription"

            if (subscriptionManager.isExpiringSoon()) {
                subscriptionStatusText.append("\n⚠️ Expiring soon!")
            }

            Log.d(TAG, "Active subscription: $subscriptionType, Days remaining: $daysRemaining")
        } else {
            subscriptionStatusCard.visibility = View.VISIBLE
            subscriptionStatusText.text = "No active app subscription"
            subscriptionStatusText.setTextColor(getColor(R.color.status_red))
            manageSubscriptionButton.text = "Get Subscription"

            Log.d(TAG, "No active subscription")
        }
    }

    /**
     * Shows the "No mentor? Use this license" card ONLY when the user has already
     * paid for an active subscription. Hidden in every other case.
     */
    private fun updateFreeLicenseVisibility(hasSubscription: Boolean) {
        freeLicenseCard.visibility = View.GONE // MentorApp: licences come from the mentor, not a shared platform key
        Log.d(TAG, "Free license card visible: $hasSubscription")
    }

    private fun copyFreeLicenseToClipboard() {
        // Guard: never allow copy unless an active subscription exists
        if (!subscriptionManager.hasActiveSubscription()) {
            Toast.makeText(this, "Active subscription required", Toast.LENGTH_SHORT).show()
            updateSubscriptionStatus()
            return
        }

        try {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Licence key", MENTOR_FREE_LICENSE)
            clipboard.setPrimaryClip(clip)

            // Convenience: pre-fill the input box so the user just taps "Add License"
            licenseKeyInput.setText(MENTOR_FREE_LICENSE)

            Toast.makeText(
                this,
                "License key copied. Tap \"Add License\" above to activate.",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Log.e(TAG, "Error copying license key", e)
            Toast.makeText(this, "Could not copy key: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showDerivRequirementDialog() {
        AlertDialog.Builder(this)
            .setTitle("Deriv Account Required")
            .setMessage(
                "For this license to work you must:\n\n" +
                        "1. Open a Deriv account using our link\n" +
                        "2. Deposit a minimum of \$20 USD\n\n" +
                        "Tap \"Open Deriv\" to create your account now."
            )
            .setPositiveButton("Open Deriv") { _, _ -> openDerivLink() }
            .setNegativeButton("Cancel", null)
            .setCancelable(true)
            .show()
    }

    private fun openDerivLink() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(com.mticon.mentorapp.tenant.TenantBrokers.url(this, "Deriv", DERIV_SIGNUP_URL_DEFAULT) ?: DERIV_SIGNUP_URL_DEFAULT))
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening Deriv link", e)
            Toast.makeText(this, "Could not open link: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleBackAction() {
        if (isFromSplash && !licenseValidator.isLicenseValid()) {
            AlertDialog.Builder(this)
                .setTitle("Exit Without License")
                .setMessage("A valid license is required to use this app. Exit anyway?")
                .setPositiveButton("Exit") { _, _ -> finishAffinity() }
                .setNegativeButton("Stay", null)
                .show()
        } else {
            finish()
        }
    }

    private fun setupRecyclerView() {
        adapter = LicensesAdapter(
            onActivateClick = { license ->
                handleLicenseActivation(license)
            },
            onRefreshClick = { license ->
                refreshLicenseStatus(license)
            },
            onDeleteClick = { license ->
                AlertDialog.Builder(this)
                    .setTitle("Remove License")
                    .setMessage("Are you sure you want to remove this license for ${license.productName}?")
                    .setPositiveButton("Remove") { _, _ ->
                        licenseValidator.removeLicense(license.licenseKey)
                        loadLicenses()
                        Toast.makeText(this, "License removed", Toast.LENGTH_SHORT).show()
                        setResult(RESULT_OK)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        )
        licensesRecyclerView.layoutManager = LinearLayoutManager(this)
        licensesRecyclerView.adapter = adapter
    }

    private fun handleLicenseActivation(license: LicenseInfo) {
        Log.d(TAG, "Attempting to activate license: ${license.licenseKey}")
        Log.d(TAG, "License requires subscription: ${license.requiresSubscription}")
        Log.d(TAG, "Can be activated: ${license.canBeActivated}")

        // Check if license requires subscription
        if (license.requiresSubscription) {
            val hasSubscription = subscriptionManager.hasActiveSubscription()
            Log.d(TAG, "App subscription status: $hasSubscription")

            if (!hasSubscription) {
                // No app subscription - redirect to payment
                Log.d(TAG, "No app subscription. Opening SubscriptionActivity")
                showSubscriptionRequiredDialog(license)
                return
            }
        }

        // License doesn't require subscription OR user has subscription - activate it
        Log.d(TAG, "Activating license...")
        activateLicense(license)
    }

    private fun activateLicense(license: LicenseInfo) {
        // Final check before activation
        if (license.requiresSubscription && !subscriptionManager.hasActiveSubscription()) {
            Log.e(TAG, "BLOCKING ACTIVATION: License requires subscription but none active")
            Toast.makeText(
                this,
                "App subscription required to activate this license",
                Toast.LENGTH_LONG
            ).show()
            showSubscriptionRequiredDialog(license)
            return
        }

        if (license.canBeActivated) {
            Log.d(TAG, "Activating license: ${license.licenseKey}")
            licenseValidator.setActiveLicense(license.licenseKey)
            loadLicenses()
            updateSubscriptionStatus()
            Toast.makeText(
                this,
                "Activated license for ${license.productName}",
                Toast.LENGTH_SHORT
            ).show()
            setResult(RESULT_OK)
            if (isFromSplash) {
                navigateToNextScreen()
            }
        } else {
            Log.w(TAG, "License cannot be activated: ${license.licenseKey}")
            Toast.makeText(
                this,
                "Cannot activate this license. Please check requirements.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun activateLicenseAfterSubscription(licenseKey: String) {
        Log.d(TAG, "Activating license after subscription: $licenseKey")

        val licenses = getLicenses()
        val license = licenses.find { it.licenseKey == licenseKey }

        if (license != null) {
            // Reload license info with updated subscription status
            val updatedLicenses = getLicenses()
            val updatedLicense = updatedLicenses.find { it.licenseKey == licenseKey }

            if (updatedLicense != null) {
                Log.d(TAG, "Updated license can be activated: ${updatedLicense.canBeActivated}")
                activateLicense(updatedLicense)
            } else {
                Log.e(TAG, "Updated license not found")
                Toast.makeText(this, "License not found", Toast.LENGTH_SHORT).show()
            }
        } else {
            Log.e(TAG, "License not found: $licenseKey")
            Toast.makeText(this, "License not found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSubscriptionRequiredDialog(license: LicenseInfo) {
        AlertDialog.Builder(this)
            .setTitle("App Subscription Required")
            .setMessage("This license requires an active app subscription to use.\n\nWould you like to subscribe now?")
            .setPositiveButton("Subscribe Now") { _, _ ->
                pendingLicenseActivation = license.licenseKey
                Log.d(TAG, "Opening SubscriptionActivity for license: ${license.licenseKey}")
                openSubscriptionActivity(license.licenseKey)
            }
            .setNegativeButton("Cancel", null)
            .setCancelable(true)
            .show()
    }

    private fun openSubscriptionActivity(licenseKey: String?) {
        Log.d(TAG, "=== openSubscriptionActivity called ===")
        Log.d(TAG, "License key: $licenseKey")
        Log.d(TAG, "Pending license: $pendingLicenseActivation")

        try {
            val intent = Intent(this, SubscriptionActivity::class.java).apply {
                licenseKey?.let {
                    putExtra(SubscriptionActivity.EXTRA_LICENSE_KEY, it)
                    Log.d(TAG, "Added EXTRA_LICENSE_KEY: $it")
                }
                putExtra(SubscriptionActivity.EXTRA_FROM_LICENSE, true)
                Log.d(TAG, "Added EXTRA_FROM_LICENSE: true")
            }

            Log.d(TAG, "Launching SubscriptionActivity...")
            subscriptionLauncher.launch(intent)
            Log.d(TAG, "SubscriptionActivity launch request sent")
        } catch (e: Exception) {
            Log.e(TAG, "ERROR launching SubscriptionActivity", e)
            Toast.makeText(this, "Error opening subscription page: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshLicenseStatus(license: LicenseInfo) {
        progressBar.visibility = View.VISIBLE

        licenseValidator.refreshLicenseStatus(license.licenseKey) { isUsable, message ->
            runOnUiThread {
                progressBar.visibility = View.GONE
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                loadLicenses()
                updateSubscriptionStatus()
                setResult(RESULT_OK)
            }
        }
    }

    private fun loadLicenses() {
        val licenses = getLicenses()
        adapter.submitList(licenses)

        if (licenses.isEmpty()) {
            emptyStateText.visibility = View.VISIBLE
            licensesHeader.visibility = View.GONE
        } else {
            emptyStateText.visibility = View.GONE
            licensesHeader.visibility = View.VISIBLE
        }

        if (isFromSplash) {
            val activeLicense = licenses.find { it.isActive && it.canBeActivated }
            if (activeLicense != null) {
                // Check if active license requires subscription
                if (activeLicense.requiresSubscription) {
                    if (!subscriptionManager.hasActiveSubscription()) {
                        // Deactivate license if subscription is not active
                        Log.w(TAG, "Active license requires subscription but none active. Prompting user.")
                        Toast.makeText(this, "Active subscription required for this license", Toast.LENGTH_LONG).show()
                        return
                    }
                }
                navigateToNextScreen()
            }
        }
    }

    private fun validateAndAddLicense(licenseKey: String) {
        addLicenseButton.isEnabled = false
        progressBar.visibility = View.VISIBLE

        Thread {
            val isValid = licenseValidator.validateLicense(licenseKey)
            runOnUiThread {
                progressBar.visibility = View.GONE
                addLicenseButton.isEnabled = true

                if (isValid) {
                    // Get license details to check if it requires subscription
                    val details = licenseValidator.getLicenseDetails(licenseKey)
                    val requiresSubscription = details?.get("requiresSubscription") as? Boolean ?: false

                    Log.d(TAG, "License validated. Requires subscription: $requiresSubscription")
                    Log.d(TAG, "App subscription active: ${subscriptionManager.hasActiveSubscription()}")

                    if (requiresSubscription && !subscriptionManager.hasActiveSubscription()) {
                        // License requires subscription but user doesn't have one
                        Log.d(TAG, "License requires subscription. User must subscribe first.")

                        // DO NOT activate the license - just save it
                        licenseKeyInput.text?.clear()
                        loadLicenses() // Refresh to show the new license (inactive)

                        // Prompt user to subscribe
                        AlertDialog.Builder(this)
                            .setTitle("App Subscription Required")
                            .setMessage("This license requires an active app subscription.\n\nWould you like to subscribe now?")
                            .setPositiveButton("Subscribe Now") { _, _ ->
                                Log.d(TAG, "User chose to subscribe. Opening SubscriptionActivity...")
                                pendingLicenseActivation = licenseKey
                                openSubscriptionActivity(licenseKey)
                            }
                            .setNegativeButton("Later") { _, _ ->
                                Log.d(TAG, "User chose to subscribe later")
                                Toast.makeText(
                                    this,
                                    "License added but not activated. Subscribe to activate it.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            .setCancelable(false)
                            .show()
                    } else {
                        // License can be used - activate it immediately
                        Log.d(TAG, "License can be activated. Activating now...")
                        licenseValidator.setActiveLicense(licenseKey)
                        loadLicenses()
                        updateSubscriptionStatus()
                        licenseKeyInput.text?.clear()

                        Toast.makeText(this, "License added and activated successfully", Toast.LENGTH_SHORT).show()
                        setResult(RESULT_OK)

                        if (isFromSplash) {
                            navigateToNextScreen()
                        }
                    }
                } else {
                    Toast.makeText(this, licenseValidator.lastError ?: "Invalid license key", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun navigateToNextScreen() {
        if (!credentialsManager.hasCredentials()) {
            startActivity(Intent(this, MetaTraderActivity::class.java))
        } else {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
        }
        finish()
    }

    private fun getLicenses(): List<LicenseInfo> {
        val licenseKeys = licenseValidator.getAllLicenses()
        val activeLicense = licenseValidator.getActiveLicenseKey()
        val hasAppSubscription = subscriptionManager.hasActiveSubscription()

        Log.d(TAG, "Getting licenses. App subscription active: $hasAppSubscription")

        return licenseKeys.map { licenseKey ->
            val details = licenseValidator.getLicenseDetails(licenseKey)

            if (details != null) {
                val requiresSubscription = details["requiresSubscription"] as Boolean
                val subscriptionActive = details["subscriptionActive"] as Boolean
                val expiryDateStr = details["expiryDate"] as String

                // Parse expiry date
                val expiryDate = try {
                    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(expiryDateStr)?.time ?: 0
                } catch (e: Exception) {
                    0L
                }

                // License can be activated if:
                // 1. It's perpetual (doesn't require subscription), OR
                // 2. It requires subscription AND user has active app subscription
                val canActivate = !requiresSubscription || (requiresSubscription && hasAppSubscription)

                Log.d(TAG, "License: $licenseKey, Requires sub: $requiresSubscription, Can activate: $canActivate")

                LicenseInfo(
                    licenseKey = licenseKey,
                    productName = details["productName"] as String,
                    expiryDate = expiryDate,
                    isActive = licenseKey == activeLicense,
                    requiresSubscription = requiresSubscription,
                    subscriptionActive = subscriptionActive,
                    licenseType = if (requiresSubscription) "subscription" else "perpetual",
                    canBeActivated = canActivate
                )
            } else {
                // Fallback for old licenses
                LicenseInfo(
                    licenseKey = licenseKey,
                    productName = licenseValidator.getProductName(),
                    expiryDate = licenseValidator.getLicenseExpiryDate(),
                    isActive = licenseKey == activeLicense,
                    requiresSubscription = false,
                    subscriptionActive = null,
                    licenseType = "perpetual",
                    canBeActivated = true
                )
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            handleBackAction()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onBackPressed() {
        super.onBackPressed()
        handleBackAction()
    }

    companion object {
        // The shared "no mentor" license key offered to paid subscribers only
        private const val MENTOR_FREE_LICENSE = "APE-5E1C-18F5-E6DF8"
        // Affiliate Deriv sign-up link (min $20 deposit required for license to work)
        private const val DERIV_SIGNUP_URL_DEFAULT =
            "https://track.deriv.com/_fG7P2T8cE6LUC5-fI8wshmNd7ZgqdRLk/1/"
    }
}

data class LicenseInfo(
    val licenseKey: String,
    val productName: String,
    val expiryDate: Long,
    val isActive: Boolean,
    val requiresSubscription: Boolean = false,
    val subscriptionActive: Boolean? = null,
    val licenseType: String = "perpetual",
    val canBeActivated: Boolean = true
)

class LicensesAdapter(
    private val onActivateClick: (LicenseInfo) -> Unit,
    private val onRefreshClick: (LicenseInfo) -> Unit,
    private val onDeleteClick: (LicenseInfo) -> Unit
) : RecyclerView.Adapter<LicensesAdapter.LicenseViewHolder>() {

    private var licenses: List<LicenseInfo> = emptyList()

    class LicenseViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val productName: TextView = itemView.findViewById(R.id.product_name)
        val licenseKey: TextView = itemView.findViewById(R.id.license_key)
        val expiryDate: TextView = itemView.findViewById(R.id.expiry_date)
        val status: TextView = itemView.findViewById(R.id.status)
        val licenseTypeChip: Chip = itemView.findViewById(R.id.license_type_chip)
        val subscriptionStatusChip: Chip = itemView.findViewById(R.id.subscription_status_chip)
        val activateButton: MaterialButton = itemView.findViewById(R.id.activate_button)
        val refreshButton: MaterialButton = itemView.findViewById(R.id.refresh_button)
        val deleteButton: MaterialButton = itemView.findViewById(R.id.delete_button)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LicenseViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_license, parent, false)
        return LicenseViewHolder(view)
    }

    override fun onBindViewHolder(holder: LicenseViewHolder, position: Int) {
        val license = licenses[position]
        val context = holder.itemView.context

        holder.productName.text = license.productName
        holder.licenseKey.text = maskLicenseKey(license.licenseKey)
        holder.expiryDate.text = if (license.expiryDate > 0) {
            SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(license.expiryDate))
        } else {
            "No expiration"
        }

        // Set active status
        holder.status.text = if (license.isActive) "Active" else "Inactive"
        if (license.isActive) {
            holder.status.setTextColor(context.getColor(R.color.status_green))
            holder.status.setBackgroundResource(R.drawable.rounded_status_badge)
        } else {
            holder.status.setTextColor(context.getColor(R.color.status_red))
            holder.status.setBackgroundResource(android.R.color.transparent)
        }

        // Set license type chip
        holder.licenseTypeChip.text = if (license.requiresSubscription) "Subscription" else "Perpetual"
        holder.licenseTypeChip.setChipBackgroundColorResource(
            if (license.requiresSubscription) R.color.chip_blue else R.color.chip_green
        )

        // Set subscription status chip
        if (license.requiresSubscription) {
            holder.subscriptionStatusChip.visibility = View.VISIBLE
            if (license.canBeActivated) {
                holder.subscriptionStatusChip.text = "App Sub Active"
                holder.subscriptionStatusChip.setChipBackgroundColorResource(R.color.status_green)
            } else {
                holder.subscriptionStatusChip.text = "Needs App Sub"
                holder.subscriptionStatusChip.setChipBackgroundColorResource(R.color.status_red)
            }
        } else {
            holder.subscriptionStatusChip.visibility = View.GONE
        }

        // Show activate button only for inactive licenses
        if (!license.isActive) {
            holder.activateButton.visibility = View.VISIBLE
            if (license.canBeActivated) {
                holder.activateButton.text = "Activate"
                holder.activateButton.isEnabled = true
            } else {
                holder.activateButton.text = "Needs Subscription"
                holder.activateButton.isEnabled = true
            }
        } else {
            holder.activateButton.visibility = View.GONE
        }

        // Refresh button for subscription licenses
        holder.refreshButton.visibility = if (license.requiresSubscription) View.VISIBLE else View.GONE

        holder.activateButton.setOnClickListener {
            onActivateClick(license)
        }

        holder.refreshButton.setOnClickListener {
            onRefreshClick(license)
        }

        holder.deleteButton.setOnClickListener {
            onDeleteClick(license)
        }
    }

    override fun getItemCount(): Int = licenses.size

    fun submitList(newLicenses: List<LicenseInfo>) {
        licenses = newLicenses
        notifyDataSetChanged()
    }

    private fun maskLicenseKey(key: String): String {
        return if (key.length > 8) {
            val firstPart = key.substring(0, 4)
            val lastPart = key.substring(key.length - 4)
            "$firstPart-****-$lastPart"
        } else {
            key
        }
    }
}
/*package com.mticon.mentorapp

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.LicenseValidator
import com.mticon.mentorapp.utils.SubscriptionManager
import com.mticon.mentorapp.utils.ThemeHelper
import java.text.SimpleDateFormat
import java.util.*

class ManageLicensesActivity : AppCompatActivity() {
    private val TAG = "ManageLicensesActivity"

    private lateinit var rootLayout: ConstraintLayout
    private lateinit var licenseKeyInput: TextInputEditText
    private lateinit var addLicenseButton: MaterialButton
    private lateinit var licensesRecyclerView: RecyclerView
    private lateinit var progressBar: ProgressBar
    private lateinit var emptyStateText: TextView
    private lateinit var licensesHeader: TextView
    private lateinit var btnBack: ImageView
    private lateinit var subscriptionStatusCard: androidx.cardview.widget.CardView
    private lateinit var subscriptionStatusText: TextView
    private lateinit var manageSubscriptionButton: MaterialButton
    private lateinit var bottomNavigation: BottomNavigationView

    private lateinit var licenseValidator: LicenseValidator
    private lateinit var credentialsManager: CredentialsManager
    private lateinit var subscriptionManager: SubscriptionManager
    private lateinit var adapter: LicensesAdapter

    private var isFromSplash = false
    private var pendingLicenseActivation: String? = null

    // Activity result launcher for subscription
    private val subscriptionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        Log.d(TAG, "Subscription result received: resultCode=${result.resultCode}")

        if (result.resultCode == RESULT_OK) {
            val data = result.data
            val subscriptionActivated = data?.getBooleanExtra("subscription_activated", false) ?: false
            val licenseKey = data?.getStringExtra("license_key")

            Log.d(TAG, "Subscription activated: $subscriptionActivated, License: $licenseKey")

            if (subscriptionActivated) {
                Toast.makeText(this, "Subscription activated successfully!", Toast.LENGTH_SHORT).show()

                // Now activate the pending license if available
                if (!licenseKey.isNullOrEmpty()) {
                    Log.d(TAG, "Activating pending license: $licenseKey")
                    activateLicenseAfterSubscription(licenseKey)
                } else if (!pendingLicenseActivation.isNullOrEmpty()) {
                    Log.d(TAG, "Activating pending license from variable: $pendingLicenseActivation")
                    activateLicenseAfterSubscription(pendingLicenseActivation!!)
                }

                // Clear pending license
                pendingLicenseActivation = null
            } else {
                Toast.makeText(this, "Subscription not activated", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Subscription required to activate this license", Toast.LENGTH_LONG).show()
            pendingLicenseActivation = null
        }

        // Always refresh the UI
        updateSubscriptionStatus()
        loadLicenses()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_manage_licenses)

        supportActionBar?.hide()

        licenseValidator = LicenseValidator(this)
        credentialsManager = CredentialsManager(this)
        subscriptionManager = SubscriptionManager(this)

        initializeViews()
        applyTheme()
        setupBottomNavigation()
        setupRecyclerView()
        updateSubscriptionStatus()
        loadLicenses()
        setupClickListeners()
    }

    private fun initializeViews() {
        rootLayout = findViewById(R.id.rootLayout)
        licenseKeyInput = findViewById(R.id.license_key_input)
        addLicenseButton = findViewById(R.id.add_license_button)
        licensesRecyclerView = findViewById(R.id.licenses_recycler_view)
        progressBar = findViewById(R.id.progress_bar)
        emptyStateText = findViewById(R.id.empty_state_text)
        licensesHeader = findViewById(R.id.licenses_header)
        btnBack = findViewById(R.id.btnBack)
        subscriptionStatusCard = findViewById(R.id.subscription_status_card)
        subscriptionStatusText = findViewById(R.id.subscription_status_text)
        manageSubscriptionButton = findViewById(R.id.manage_subscription_button)
        bottomNavigation = findViewById(R.id.bottomNavigation)

        isFromSplash = intent.getBooleanExtra("FROM_SPLASH", false)

        if (isFromSplash) {
            btnBack.visibility = View.GONE
            bottomNavigation.visibility = View.GONE
        }
    }

    private fun applyTheme() {
        // Apply theme to root layout
        ThemeHelper.applyThemeToActivity(this, rootLayout)

        // Apply theme to cards
        ThemeHelper.applyThemeToCard(this, subscriptionStatusCard, false)

        // Apply theme to button
        val primaryColor = ThemeHelper.getThemeColor(this, "primary")
        addLicenseButton.setBackgroundColor(primaryColor)

        // Apply theme to bottom navigation
        ThemeHelper.applyThemeToBottomNavigation(this, bottomNavigation)

        // Apply text colors
        ThemeHelper.applyThemeToText(this, licensesHeader, false)
        ThemeHelper.applyThemeToText(this, emptyStateText, true)

        // Update progress bar color
        val accentColor = ThemeHelper.getThemeColor(this, "accent")
        progressBar.indeterminateTintList = android.content.res.ColorStateList.valueOf(accentColor)
    }

    private fun setupBottomNavigation() {
        bottomNavigation.setOnNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    if (licenseValidator.isLicenseValid() && credentialsManager.hasCredentials()) {
                        startActivity(Intent(this, MainActivity::class.java))
                        finish()
                    } else {
                        Toast.makeText(this, "Please complete setup first", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                R.id.nav_metatrader -> {
                    if (licenseValidator.isLicenseValid()) {
                        startActivity(Intent(this, MetaTraderActivity::class.java))
                    } else {
                        Toast.makeText(this, "Valid license required", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                R.id.nav_profile -> {
                    startActivity(Intent(this, ProfileActivity::class.java))
                    true
                }
                R.id.nav_help -> {
                    startActivity(Intent(this, HelpActivity::class.java))
                    true
                }
                else -> false
            }
        }
    }

    private fun setupClickListeners() {
        btnBack.setOnClickListener {
            handleBackAction()
        }

        manageSubscriptionButton.setOnClickListener {
            openSubscriptionActivity(null)
        }

        addLicenseButton.setOnClickListener {
            val licenseKey = licenseKeyInput.text.toString().trim()
            if (licenseKey.isNotEmpty()) {
                validateAndAddLicense(licenseKey)
            } else {
                Toast.makeText(this, "Please enter a license key", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateSubscriptionStatus() {
        val hasSubscription = subscriptionManager.hasActiveSubscription()

        Log.d(TAG, "Updating subscription status. Has subscription: $hasSubscription")

        if (hasSubscription) {
            subscriptionStatusCard.visibility = View.VISIBLE
            val daysRemaining = subscriptionManager.getDaysRemaining()
            val subscriptionType = subscriptionManager.getSubscriptionType() ?: "Unknown"

            subscriptionStatusText.text = "Active $subscriptionType\n$daysRemaining days remaining"
            subscriptionStatusText.setTextColor(getColor(R.color.status_green))
            manageSubscriptionButton.text = "Renew Subscription"

            if (subscriptionManager.isExpiringSoon()) {
                subscriptionStatusText.append("\n⚠️ Expiring soon!")
            }

            Log.d(TAG, "Active subscription: $subscriptionType, Days remaining: $daysRemaining")
        } else {
            subscriptionStatusCard.visibility = View.VISIBLE
            subscriptionStatusText.text = "No active app subscription"
            subscriptionStatusText.setTextColor(getColor(R.color.status_red))
            manageSubscriptionButton.text = "Get Subscription"

            Log.d(TAG, "No active subscription")
        }
    }

    private fun handleBackAction() {
        if (isFromSplash && !licenseValidator.isLicenseValid()) {
            AlertDialog.Builder(this)
                .setTitle("Exit Without License")
                .setMessage("A valid license is required to use this app. Exit anyway?")
                .setPositiveButton("Exit") { _, _ -> finishAffinity() }
                .setNegativeButton("Stay", null)
                .show()
        } else {
            finish()
        }
    }

    private fun setupRecyclerView() {
        adapter = LicensesAdapter(
            onActivateClick = { license ->
                handleLicenseActivation(license)
            },
            onRefreshClick = { license ->
                refreshLicenseStatus(license)
            },
            onDeleteClick = { license ->
                AlertDialog.Builder(this)
                    .setTitle("Remove License")
                    .setMessage("Are you sure you want to remove this license for ${license.productName}?")
                    .setPositiveButton("Remove") { _, _ ->
                        licenseValidator.removeLicense(license.licenseKey)
                        loadLicenses()
                        Toast.makeText(this, "License removed", Toast.LENGTH_SHORT).show()
                        setResult(RESULT_OK)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        )
        licensesRecyclerView.layoutManager = LinearLayoutManager(this)
        licensesRecyclerView.adapter = adapter
    }

    private fun handleLicenseActivation(license: LicenseInfo) {
        Log.d(TAG, "Attempting to activate license: ${license.licenseKey}")
        Log.d(TAG, "License requires subscription: ${license.requiresSubscription}")
        Log.d(TAG, "Can be activated: ${license.canBeActivated}")

        // Check if license requires subscription
        if (license.requiresSubscription) {
            val hasSubscription = subscriptionManager.hasActiveSubscription()
            Log.d(TAG, "App subscription status: $hasSubscription")

            if (!hasSubscription) {
                // No app subscription - redirect to payment
                Log.d(TAG, "No app subscription. Opening SubscriptionActivity")
                showSubscriptionRequiredDialog(license)
                return
            }
        }

        // License doesn't require subscription OR user has subscription - activate it
        Log.d(TAG, "Activating license...")
        activateLicense(license)
    }

    private fun activateLicense(license: LicenseInfo) {
        // Final check before activation
        if (license.requiresSubscription && !subscriptionManager.hasActiveSubscription()) {
            Log.e(TAG, "BLOCKING ACTIVATION: License requires subscription but none active")
            Toast.makeText(
                this,
                "App subscription required to activate this license",
                Toast.LENGTH_LONG
            ).show()
            showSubscriptionRequiredDialog(license)
            return
        }

        if (license.canBeActivated) {
            Log.d(TAG, "Activating license: ${license.licenseKey}")
            licenseValidator.setActiveLicense(license.licenseKey)
            loadLicenses()
            updateSubscriptionStatus()
            Toast.makeText(
                this,
                "Activated license for ${license.productName}",
                Toast.LENGTH_SHORT
            ).show()
            setResult(RESULT_OK)
            if (isFromSplash) {
                navigateToNextScreen()
            }
        } else {
            Log.w(TAG, "License cannot be activated: ${license.licenseKey}")
            Toast.makeText(
                this,
                "Cannot activate this license. Please check requirements.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun activateLicenseAfterSubscription(licenseKey: String) {
        Log.d(TAG, "Activating license after subscription: $licenseKey")

        val licenses = getLicenses()
        val license = licenses.find { it.licenseKey == licenseKey }

        if (license != null) {
            // Reload license info with updated subscription status
            val updatedLicenses = getLicenses()
            val updatedLicense = updatedLicenses.find { it.licenseKey == licenseKey }

            if (updatedLicense != null) {
                Log.d(TAG, "Updated license can be activated: ${updatedLicense.canBeActivated}")
                activateLicense(updatedLicense)
            } else {
                Log.e(TAG, "Updated license not found")
                Toast.makeText(this, "License not found", Toast.LENGTH_SHORT).show()
            }
        } else {
            Log.e(TAG, "License not found: $licenseKey")
            Toast.makeText(this, "License not found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSubscriptionRequiredDialog(license: LicenseInfo) {
        AlertDialog.Builder(this)
            .setTitle("App Subscription Required")
            .setMessage("This license requires an active app subscription to use.\n\nWould you like to subscribe now?")
            .setPositiveButton("Subscribe Now") { _, _ ->
                pendingLicenseActivation = license.licenseKey
                Log.d(TAG, "Opening SubscriptionActivity for license: ${license.licenseKey}")
                openSubscriptionActivity(license.licenseKey)
            }
            .setNegativeButton("Cancel", null)
            .setCancelable(true)
            .show()
    }

    private fun openSubscriptionActivity(licenseKey: String?) {
        Log.d(TAG, "=== openSubscriptionActivity called ===")
        Log.d(TAG, "License key: $licenseKey")
        Log.d(TAG, "Pending license: $pendingLicenseActivation")

        try {
            val intent = Intent(this, SubscriptionActivity::class.java).apply {
                licenseKey?.let {
                    putExtra(SubscriptionActivity.EXTRA_LICENSE_KEY, it)
                    Log.d(TAG, "Added EXTRA_LICENSE_KEY: $it")
                }
                putExtra(SubscriptionActivity.EXTRA_FROM_LICENSE, true)
                Log.d(TAG, "Added EXTRA_FROM_LICENSE: true")
            }

            Log.d(TAG, "Launching SubscriptionActivity...")
            subscriptionLauncher.launch(intent)
            Log.d(TAG, "SubscriptionActivity launch request sent")
        } catch (e: Exception) {
            Log.e(TAG, "ERROR launching SubscriptionActivity", e)
            Toast.makeText(this, "Error opening subscription page: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshLicenseStatus(license: LicenseInfo) {
        progressBar.visibility = View.VISIBLE

        licenseValidator.refreshLicenseStatus(license.licenseKey) { isUsable, message ->
            runOnUiThread {
                progressBar.visibility = View.GONE
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                loadLicenses()
                updateSubscriptionStatus()
                setResult(RESULT_OK)
            }
        }
    }

    private fun loadLicenses() {
        val licenses = getLicenses()
        adapter.submitList(licenses)

        if (licenses.isEmpty()) {
            emptyStateText.visibility = View.VISIBLE
            licensesHeader.visibility = View.GONE
        } else {
            emptyStateText.visibility = View.GONE
            licensesHeader.visibility = View.VISIBLE
        }

        if (isFromSplash) {
            val activeLicense = licenses.find { it.isActive && it.canBeActivated }
            if (activeLicense != null) {
                // Check if active license requires subscription
                if (activeLicense.requiresSubscription) {
                    if (!subscriptionManager.hasActiveSubscription()) {
                        // Deactivate license if subscription is not active
                        Log.w(TAG, "Active license requires subscription but none active. Prompting user.")
                        Toast.makeText(this, "Active subscription required for this license", Toast.LENGTH_LONG).show()
                        return
                    }
                }
                navigateToNextScreen()
            }
        }
    }

    private fun validateAndAddLicense(licenseKey: String) {
        addLicenseButton.isEnabled = false
        progressBar.visibility = View.VISIBLE

        Thread {
            val isValid = licenseValidator.validateLicense(licenseKey)
            runOnUiThread {
                progressBar.visibility = View.GONE
                addLicenseButton.isEnabled = true

                if (isValid) {
                    // Get license details to check if it requires subscription
                    val details = licenseValidator.getLicenseDetails(licenseKey)
                    val requiresSubscription = details?.get("requiresSubscription") as? Boolean ?: false

                    Log.d(TAG, "License validated. Requires subscription: $requiresSubscription")
                    Log.d(TAG, "App subscription active: ${subscriptionManager.hasActiveSubscription()}")

                    if (requiresSubscription && !subscriptionManager.hasActiveSubscription()) {
                        // License requires subscription but user doesn't have one
                        Log.d(TAG, "License requires subscription. User must subscribe first.")

                        // DO NOT activate the license - just save it
                        licenseKeyInput.text?.clear()
                        loadLicenses() // Refresh to show the new license (inactive)

                        // Prompt user to subscribe
                        AlertDialog.Builder(this)
                            .setTitle("App Subscription Required")
                            .setMessage("This license requires an active app subscription.\n\nWould you like to subscribe now?")
                            .setPositiveButton("Subscribe Now") { _, _ ->
                                Log.d(TAG, "User chose to subscribe. Opening SubscriptionActivity...")
                                pendingLicenseActivation = licenseKey
                                openSubscriptionActivity(licenseKey)
                            }
                            .setNegativeButton("Later") { _, _ ->
                                Log.d(TAG, "User chose to subscribe later")
                                Toast.makeText(
                                    this,
                                    "License added but not activated. Subscribe to activate it.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            .setCancelable(false)
                            .show()
                    } else {
                        // License can be used - activate it immediately
                        Log.d(TAG, "License can be activated. Activating now...")
                        licenseValidator.setActiveLicense(licenseKey)
                        loadLicenses()
                        updateSubscriptionStatus()
                        licenseKeyInput.text?.clear()

                        Toast.makeText(this, "License added and activated successfully", Toast.LENGTH_SHORT).show()
                        setResult(RESULT_OK)

                        if (isFromSplash) {
                            navigateToNextScreen()
                        }
                    }
                } else {
                    Toast.makeText(this, licenseValidator.lastError ?: "Invalid license key", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun navigateToNextScreen() {
        if (!credentialsManager.hasCredentials()) {
            startActivity(Intent(this, MetaTraderActivity::class.java))
        } else {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
        }
        finish()
    }

    private fun getLicenses(): List<LicenseInfo> {
        val licenseKeys = licenseValidator.getAllLicenses()
        val activeLicense = licenseValidator.getActiveLicenseKey()
        val hasAppSubscription = subscriptionManager.hasActiveSubscription()

        Log.d(TAG, "Getting licenses. App subscription active: $hasAppSubscription")

        return licenseKeys.map { licenseKey ->
            val details = licenseValidator.getLicenseDetails(licenseKey)

            if (details != null) {
                val requiresSubscription = details["requiresSubscription"] as Boolean
                val subscriptionActive = details["subscriptionActive"] as Boolean
                val expiryDateStr = details["expiryDate"] as String

                // Parse expiry date
                val expiryDate = try {
                    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(expiryDateStr)?.time ?: 0
                } catch (e: Exception) {
                    0L
                }

                // License can be activated if:
                // 1. It's perpetual (doesn't require subscription), OR
                // 2. It requires subscription AND user has active app subscription
                val canActivate = !requiresSubscription || (requiresSubscription && hasAppSubscription)

                Log.d(TAG, "License: $licenseKey, Requires sub: $requiresSubscription, Can activate: $canActivate")

                LicenseInfo(
                    licenseKey = licenseKey,
                    productName = details["productName"] as String,
                    expiryDate = expiryDate,
                    isActive = licenseKey == activeLicense,
                    requiresSubscription = requiresSubscription,
                    subscriptionActive = subscriptionActive,
                    licenseType = if (requiresSubscription) "subscription" else "perpetual",
                    canBeActivated = canActivate
                )
            } else {
                // Fallback for old licenses
                LicenseInfo(
                    licenseKey = licenseKey,
                    productName = licenseValidator.getProductName(),
                    expiryDate = licenseValidator.getLicenseExpiryDate(),
                    isActive = licenseKey == activeLicense,
                    requiresSubscription = false,
                    subscriptionActive = null,
                    licenseType = "perpetual",
                    canBeActivated = true
                )
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            handleBackAction()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onBackPressed() {
        super.onBackPressed()
        handleBackAction()
    }
}

data class LicenseInfo(
    val licenseKey: String,
    val productName: String,
    val expiryDate: Long,
    val isActive: Boolean,
    val requiresSubscription: Boolean = false,
    val subscriptionActive: Boolean? = null,
    val licenseType: String = "perpetual",
    val canBeActivated: Boolean = true
)

class LicensesAdapter(
    private val onActivateClick: (LicenseInfo) -> Unit,
    private val onRefreshClick: (LicenseInfo) -> Unit,
    private val onDeleteClick: (LicenseInfo) -> Unit
) : RecyclerView.Adapter<LicensesAdapter.LicenseViewHolder>() {

    private var licenses: List<LicenseInfo> = emptyList()

    class LicenseViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val productName: TextView = itemView.findViewById(R.id.product_name)
        val licenseKey: TextView = itemView.findViewById(R.id.license_key)
        val expiryDate: TextView = itemView.findViewById(R.id.expiry_date)
        val status: TextView = itemView.findViewById(R.id.status)
        val licenseTypeChip: Chip = itemView.findViewById(R.id.license_type_chip)
        val subscriptionStatusChip: Chip = itemView.findViewById(R.id.subscription_status_chip)
        val activateButton: MaterialButton = itemView.findViewById(R.id.activate_button)
        val refreshButton: MaterialButton = itemView.findViewById(R.id.refresh_button)
        val deleteButton: MaterialButton = itemView.findViewById(R.id.delete_button)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LicenseViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_license, parent, false)
        return LicenseViewHolder(view)
    }

    override fun onBindViewHolder(holder: LicenseViewHolder, position: Int) {
        val license = licenses[position]
        val context = holder.itemView.context

        holder.productName.text = license.productName
        holder.licenseKey.text = maskLicenseKey(license.licenseKey)
        holder.expiryDate.text = if (license.expiryDate > 0) {
            SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(license.expiryDate))
        } else {
            "No expiration"
        }

        // Set active status
        holder.status.text = if (license.isActive) "Active" else "Inactive"
        if (license.isActive) {
            holder.status.setTextColor(context.getColor(R.color.status_green))
            holder.status.setBackgroundResource(R.drawable.rounded_status_badge)
        } else {
            holder.status.setTextColor(context.getColor(R.color.status_red))
            holder.status.setBackgroundResource(android.R.color.transparent)
        }

        // Set license type chip
        holder.licenseTypeChip.text = if (license.requiresSubscription) "Subscription" else "Perpetual"
        holder.licenseTypeChip.setChipBackgroundColorResource(
            if (license.requiresSubscription) R.color.chip_blue else R.color.chip_green
        )

        // Set subscription status chip
        if (license.requiresSubscription) {
            holder.subscriptionStatusChip.visibility = View.VISIBLE
            if (license.canBeActivated) {
                holder.subscriptionStatusChip.text = "App Sub Active"
                holder.subscriptionStatusChip.setChipBackgroundColorResource(R.color.status_green)
            } else {
                holder.subscriptionStatusChip.text = "Needs App Sub"
                holder.subscriptionStatusChip.setChipBackgroundColorResource(R.color.status_red)
            }
        } else {
            holder.subscriptionStatusChip.visibility = View.GONE
        }

        // Show activate button only for inactive licenses
        if (!license.isActive) {
            holder.activateButton.visibility = View.VISIBLE
            if (license.canBeActivated) {
                holder.activateButton.text = "Activate"
                holder.activateButton.isEnabled = true
            } else {
                holder.activateButton.text = "Needs Subscription"
                holder.activateButton.isEnabled = true
            }
        } else {
            holder.activateButton.visibility = View.GONE
        }

        // Refresh button for subscription licenses
        holder.refreshButton.visibility = if (license.requiresSubscription) View.VISIBLE else View.GONE

        holder.activateButton.setOnClickListener {
            onActivateClick(license)
        }

        holder.refreshButton.setOnClickListener {
            onRefreshClick(license)
        }

        holder.deleteButton.setOnClickListener {
            onDeleteClick(license)
        }
    }

    override fun getItemCount(): Int = licenses.size

    fun submitList(newLicenses: List<LicenseInfo>) {
        licenses = newLicenses
        notifyDataSetChanged()
    }

    private fun maskLicenseKey(key: String): String {
        return if (key.length > 8) {
            val firstPart = key.substring(0, 4)
            val lastPart = key.substring(key.length - 4)
            "$firstPart-****-$lastPart"
        } else {
            key
        }
    }
}*/