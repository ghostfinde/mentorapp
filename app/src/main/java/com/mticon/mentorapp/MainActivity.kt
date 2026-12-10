
package com.mticon.mentorapp

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.Log
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bumptech.glide.Glide
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.card.MaterialCardView
import com.mticon.mentorapp.ai.AiChartScanActivity
import com.mticon.mentorapp.bot.BotScannerService
import com.mticon.mentorapp.bot.data.BotRepository
import com.mticon.mentorapp.bot.data.BotSession
import com.mticon.mentorapp.bot.data.BotState
import com.mticon.mentorapp.bot.ui.BotActivity
import com.mticon.mentorapp.api.ApiHelper
import com.mticon.mentorapp.api.ApiResponse
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.api.ProductImagesResponse
import com.mticon.mentorapp.services.FloatingIconService
import com.mticon.mentorapp.api.VersionResponse
import com.mticon.mentorapp.utils.VersionManager
import com.mticon.mentorapp.utils.UpdateCheckResult
import com.mticon.mentorapp.services.SignalListenerService
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.ImageUtils
import com.mticon.mentorapp.utils.LicenseValidator
import com.mticon.mentorapp.utils.SubscriptionManager
import com.mticon.mentorapp.utils.ThemeHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import com.mticon.mentorapp.api.MessagingApiService
import com.mticon.mentorapp.journal.JournalActivity
import com.mticon.mentorapp.journal.JournalDatabase
import com.mticon.mentorapp.journal.TradeSource
import com.mticon.mentorapp.lessons.LessonsActivity
import com.mticon.mentorapp.derivuseranalysis.ui.DerivAnalysisActivity
import org.json.JSONObject
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.UiStyle
import com.mticon.mentorapp.utils.attachOfflineBanner
import com.mticon.mentorapp.utils.tapHaptic
import com.mticon.mentorapp.views.AiPanelBgView
import com.mticon.mentorapp.messages.MessagesApi
import com.mticon.mentorapp.messages.MessageCheckWorker
import com.mticon.mentorapp.messages.MessageNotifier
import android.view.animation.OvershootInterpolator
import com.mticon.mentorapp.views.LiveStatusDot
import com.mticon.mentorapp.utils.Reveal
import com.mticon.mentorapp.ui.HomeStyler
import android.widget.ProgressBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.mticon.mentorapp.lessons.data.LessonRepository
import com.mticon.mentorapp.lessons.data.ProgressStore
import com.mticon.mentorapp.tenant.HomeDesign
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.utils.SignalHistoryManager
import com.mticon.mentorapp.utils.SymbolsManager


class MainActivity : AppCompatActivity() {
    internal val homeDesignContent by lazy { com.mticon.mentorapp.ui.HomeDesignContent(this) }
    private val TAG = "MainActivity"

    // ============================================
    // PERMISSION PERSISTENCE - FIX FOR REPEATED PERMISSION REQUESTS
    // ============================================
    private val permissionPrefs: SharedPreferences by lazy {
        getSharedPreferences("AppPermissions", Context.MODE_PRIVATE)
    }
    private var isOverlayPermissionGranted: Boolean
        get() = permissionPrefs.getBoolean("overlay_granted", false)
        set(value) = permissionPrefs.edit().putBoolean("overlay_granted", value).apply()
    // ============================================

    // UI Components - using nullable types for safety
    private var bottomNavigationView: BottomNavigationView? = null
    private var startButton: CardView? = null
    private var symbolsButton: CardView? = null
    private var signalsButton: CardView? = null
    private var eaSelectionCard: CardView? = null
    private var addRobotButton: CardView? = null
    private var robotAvatar: ImageView? = null
    private var robotIcon: ImageView? = null
    private var eaNameText: TextView? = null
    private var eaDaysLeftText: TextView? = null
    private var productNameHeader: TextView? = null
    private var headerCard: CardView? = null

    //New : messaging ----------------------------//
    // Messaging components
    private val messageScope = CoroutineScope(Dispatchers.Main + Job())
    private var mentorMessagesCard: CardView? = null

    /** The AI-Algo Bot hero panel. Null until the layout is bound. */
    private var botPanel: View? = null

    /** The 2x2 performance tiles. Null until the layout is bound. */
    private var statsPanel: View? = null
    private var tvUnreadCount: TextView? = null

    /** Held so a second check cannot stack a duplicate dialog. */
    private var newMessageDialog: AlertDialog? = null

    /** Entrance animation is a launch moment, not a resume moment. */
    private var entrancePlayed = false

    /**
     * Message the user chose to deal with later, for this process only.
     *
     * Deliberately not persisted: the prompt must come back on the next launch
     * if the message is still unread.
     */
    private var promptDeferredForId: Int = 0

    // ============================================
    // NEW: Live Analysis Card
    // ============================================
    private var cardAnalysis: MaterialCardView? = null
    // ============================================

    // ============================================
    // NEW: Pair Analysis Card (Deriv User Analysis)
    // ============================================
    private var cardPairAnalysis: MaterialCardView? = null
    // ============================================

    // Subscription warning components
    private var subscriptionWarningCard: CardView? = null
    private var subscriptionWarningText: TextView? = null
    private var subscribeButton: CardView? = null

    //version
    private lateinit var versionManager: VersionManager

    // Managers
    private lateinit var credentialsManager: CredentialsManager
    private lateinit var licenseValidator: LicenseValidator
    private lateinit var subscriptionManager: SubscriptionManager
    private lateinit var apiService: ApiService
    private lateinit var apiHelper: ApiHelper

    // Product information
    private var productId: Int = 0
    private var lastLoadedProductId: Int = 0
    private var apiCode: String? = null
    private var productName: String? = null
    private var productDescription: String? = null
    private var productPlatform: String = "MT5"
    private var productImageUrl: String? = null
    private var productLogoUrl: String? = null
    private var productImagePath: String? = null
    private var productLogoPath: String? = null
    private var productBitmap: Bitmap? = null
    private var licenseKey: String? = null
    private var daysLeft: Int = 3531
    private var requiresSubscription: Boolean = false

    // image re tries
    private var imageLoadRetryCount = 0
    private val maxImageRetries = 3
    private val imageRetryDelayMs = 2000L // 2 seconds between retries

    // Base URL for API and assets
    private val BASE_URL = com.mticon.mentorapp.api.ApiConfig.WEB_URL

    // Service state tracking
    private var isServiceStarting = false
    private var isServiceStopping = false
    private var isFloatingIconEnabled = true
    private var lastSignalInfo: String = "No signals yet"

    // Handler and coroutines
    private val handler = Handler(Looper.getMainLooper())
    private val coroutineScope = CoroutineScope(Dispatchers.Main + Job())

    // Signal update receiver
    private val signalUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == SignalListenerService.ACTION_SIGNAL_UPDATE) {
                isServiceStarting = false
                intent.getStringExtra(SignalListenerService.EXTRA_SIGNAL_INFO)?.let { lastSignalInfo = it }
                updateServiceStatus()
                renderSignalsToday()
            }
        }
    }

    // Activity result launcher for manage licenses
    private val manageLicensesActivityLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            // Reload license and refresh UI
            loadLicenseAndProductInfo()

            // If we now have a license, update service status
            handler.postDelayed({
                updateServiceStatus()
                checkLicenseSubscriptionRequirements()
            }, 500)
        }
    }

    // The login-then-return-to-analysis launcher is gone with the old Live
    // Analysis: the rebuilt feature has no login gate to return from.

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Slides in whenever the device loses validated internet. The signal
        // poller and every API call depend on it, so the user should see the
        // cause rather than the symptom.
        attachOfflineBanner()

        // Initialize managers
        versionManager = VersionManager(this)
        credentialsManager = CredentialsManager(this)
        licenseValidator = LicenseValidator(this)
        subscriptionManager = SubscriptionManager(this)
        apiService = ApiService.create(this)
        apiHelper = ApiHelper(this)

        // ============================================
        // PERMISSION PERSISTENCE - Save current permission status
        // ============================================
        updateOverlayPermissionStatus()
        // ============================================

        //code for community
        val cardCommunity = findViewById<MaterialCardView>(R.id.cardCommunity)
        cardCommunity.setOnClickListener {
            // Check if user has community account
            val communityPrefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
            val username = communityPrefs.getString("username", null)
            val isRegistered = communityPrefs.getBoolean("is_registered", false)

            Log.d("MainActivity", "Community clicked - username: $username, isRegistered: $isRegistered")

            if (!username.isNullOrEmpty() && isRegistered) {
                // User has community account, go directly to community
                Log.d("MainActivity", "Navigating to CommunityActivity")
                val intent = Intent(this, CommunityActivity::class.java)
                startActivity(intent)
            } else {
                // User needs to register for community
                Log.d("MainActivity", "Navigating to CommunityRegistrationActivity")
                val intent = Intent(this, CommunityRegistrationActivity::class.java)
                startActivity(intent)
            }
        }
//community code end

        // Status / nav bar colours come from the mentor's skin (ThemeManager).

        // Handle window insets for status bar
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())

            // ── Why this reserves the bottom inset AND consumes it ──
            //
            // BottomNavigationView applies the bottom system-window inset as its
            // OWN padding by default. So an unconsumed inset reaching it means
            // the gap is reserved twice: once here and once inside the bar. The
            // bar then measures as (its height + inset) with every icon and
            // label laid out in the top portion and a blank band underneath —
            // which is exactly what this screen was showing.
            //
            // Every other screen is a plain fitsSystemWindows ConstraintLayout
            // with no listener at all. The framework's default handler applies
            // the insets to the root and CONSUMES them, so their nav bars never
            // see a bottom inset and stay exactly the height they ask for. This
            // listener replaced that default and passed the insets straight
            // through, which is the whole reason only this screen was wrong.
            //
            // The root reserves the gap. The bar is then told not to reserve it
            // a second time — see neutraliseNavInsets().
            //
            // The insets are returned UNCONSUMED on purpose. Consuming here
            // would be the one-line fix, but the offline banner that
            // attachOfflineBanner() adds to android.R.id.content is a sibling
            // added after this view, and ViewGroup stops dispatching to later
            // siblings once a child consumes. The banner would lose its
            // status-bar inset and sit under the clock.
            v.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                systemBars.bottom
            )
            insets
        }

        // Initialize UI
        initializeUI()


        // Apply theme
        applyTheme()

        // Mentor branding + only the modules the mentor switched on.
        com.mticon.mentorapp.tenant.MentorHome.bind(this)
        observeTenantConfig()

        // ============================================
        // UPDATED: Check accessibility service with improved detection
        // ============================================
        // Only signal auto-trading needs the accessibility service.
        val signalsOn = com.mticon.mentorapp.tenant.TenantRepository.current(this)?.modules?.signals != false
        if (signalsOn && !isAccessibilityServiceEnabled()) {
            promptEnableAccessibilityService()
        }
        // ============================================

        // Setup
        setupClickListeners()
        loadLicenseAndProductInfo()

        // Auto-start if requested
        if (intent.getBooleanExtra("auto_start", false)) {
            handler.postDelayed({
                startSignalService()
            }, 1000)
        }

        updateServiceStatus()
        // Check for app updates
        checkForAppUpdates(forceCheck = false)
    }

    // ============================================
    // PERMISSION PERSISTENCE - Helper method
    // ============================================
    private fun updateOverlayPermissionStatus() {
        isOverlayPermissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
        Log.d(TAG, "Overlay permission status updated: $isOverlayPermissionGranted")
    }
    // ============================================

    // ============================================
    // DEVICE DETECTION HELPERS
    // ============================================

    /**
     * Check if device is Huawei or Honor (EMUI)
     * These devices have aggressive power management that kills accessibility services
     */
    private fun isHuaweiDevice(): Boolean {
        val manufacturer = Build.MANUFACTURER ?: ""
        return manufacturer.equals("HUAWEI", ignoreCase = true) ||
                manufacturer.equals("HONOR", ignoreCase = true)
    }

    /**
     * Check if device is Xiaomi/MIUI (also has aggressive power management)
     */
    private fun isXiaomiDevice(): Boolean {
        val manufacturer = Build.MANUFACTURER ?: ""
        return manufacturer.equals("Xiaomi", ignoreCase = true) ||
                manufacturer.equals("Redmi", ignoreCase = true) ||
                manufacturer.equals("POCO", ignoreCase = true)
    }

    /**
     * Check if device is from a manufacturer with aggressive battery optimization
     */
    private fun isAggressiveBatteryDevice(): Boolean {
        return isHuaweiDevice() || isXiaomiDevice()
    }

    // ============================================
    // END DEVICE DETECTION HELPERS
    // ============================================

    // ============================================
    // IMPROVED ACCESSIBILITY SERVICE DETECTION
    // Uses 3 fallback methods for maximum compatibility
    // ============================================

    /**
     * Check if accessibility service is enabled
     * Uses multiple detection methods for compatibility across all manufacturers
     *
     * Method 1: AccessibilityManager (standard Android - works on most phones)
     * Method 2: Settings.Secure (more reliable on Huawei/EMUI)
     * Method 3: Static instance check (fallback - checks if service object is alive)
     */
    private fun isAccessibilityServiceEnabled(): Boolean {
        // Method 1: Standard AccessibilityManager check
        try {
            val accessibilityManager = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            val enabledServices = accessibilityManager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK
            )

            val foundByManager = enabledServices.any { serviceInfo ->
                val id = serviceInfo.id ?: ""
                Log.d(TAG, "Accessibility Method 1 - Found service ID: $id")
                id.contains("TradingAccessibilityService") ||
                        id.contains(packageName)
            }

            if (foundByManager) {
                Log.d(TAG, "✅ Accessibility service detected via Method 1 (AccessibilityManager)")
                return true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Accessibility Method 1 failed: ${e.message}")
        }

        // Method 2: Settings.Secure check (more reliable on Huawei/EMUI)
        try {
            val enabledServices = Settings.Secure.getString(
                contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""

            val expectedComponent = "$packageName/$packageName.TradingAccessibilityService"

            Log.d(TAG, "Accessibility Method 2 - Enabled services: $enabledServices")
            Log.d(TAG, "Accessibility Method 2 - Looking for: $expectedComponent")

            // Check both full component name and package name
            if (enabledServices.contains(packageName) &&
                enabledServices.contains("TradingAccessibilityService")) {
                Log.d(TAG, "✅ Accessibility service detected via Method 2 (Settings.Secure)")
                return true
            }

            // Also check if just the package name appears (some OEMs format it differently)
            if (enabledServices.contains(expectedComponent)) {
                Log.d(TAG, "✅ Accessibility service detected via Method 2 (exact component match)")
                return true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Accessibility Method 2 failed: ${e.message}")
        }

        // Method 3: Static instance check (fallback - checks if service is actually alive)
        try {
            if (TradingAccessibilityService.isServiceRunning()) {
                Log.d(TAG, "✅ Accessibility service detected via Method 3 (static instance)")
                return true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Accessibility Method 3 failed: ${e.message}")
        }

        Log.d(TAG, "❌ Accessibility service NOT detected by any method")
        return false
    }

    // ============================================
    // END IMPROVED ACCESSIBILITY DETECTION
    // ============================================

    // ============================================
    // IMPROVED: Accessibility service prompt with device-specific guidance
    // ============================================

    /**
     * Prompt user to enable accessibility service
     * Shows device-specific instructions for Huawei, Xiaomi, etc.
     */
    private fun promptEnableAccessibilityService() {
        val message = if (isHuaweiDevice()) {
            "Please enable the Trading Accessibility Service.\n\n" +
                    "⚠️ Important for Huawei/Honor devices:\n" +
                    "After enabling, you MUST also go to:\n" +
                    "Settings → Battery → App Launch → ${getString(R.string.app_name)}\n" +
                    "and set to 'Manage manually' with ALL toggles ON.\n\n" +
                    "Without this step, the service will be killed by the system."
        } else if (isXiaomiDevice()) {
            "Please enable the Trading Accessibility Service.\n\n" +
                    "⚠️ Important for Xiaomi/Redmi/POCO devices:\n" +
                    "After enabling, also go to:\n" +
                    "Settings → Apps → Manage Apps → ${getString(R.string.app_name)} → Autostart (enable)\n" +
                    "and set Battery Saver to 'No restrictions'.\n\n" +
                    "This prevents the system from killing the service."
        } else {
            "Please enable the Trading Accessibility Service to allow signal monitoring."
        }

        val builder = AlertDialog.Builder(this)
            .setTitle("Enable Accessibility Service")
            .setMessage(message)
            .setPositiveButton("Open Accessibility Settings") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (e: Exception) {
                    Log.e(TAG, "Error opening accessibility settings", e)
                    UiFeedback.info(this, "Please enable Accessibility in your phone Settings")
                }
            }
            .setCancelable(true)

        // Add battery settings button for aggressive manufacturers
        if (isHuaweiDevice()) {
            builder.setNeutralButton("Open Battery Settings") { _, _ ->
                openHuaweiBatterySettings()
            }
        } else if (isXiaomiDevice()) {
            builder.setNeutralButton("Open App Settings") { _, _ ->
                openXiaomiAppSettings()
            }
        }

        builder.setNegativeButton("Later", null)
        builder.show()
    }

    /**
     * Open Huawei-specific battery/app launch settings
     * Tries multiple intents as Huawei changes these between EMUI versions
     */
    private fun openHuaweiBatterySettings() {
        val intents = listOf(
            // EMUI 10+ App Launch Manager
            Intent().setClassName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
            ),
            // EMUI 9 App Launch
            Intent().setClassName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"
            ),
            // Huawei Protected Apps
            Intent().setClassName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.optimize.process.ProtectActivity"
            ),
            // Huawei Battery Optimization
            Intent().setClassName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.power.ui.HwPowerManagerActivity"
            ),
            // Generic battery settings fallback
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            // App info page as last resort
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
        )

        for (intent in intents) {
            try {
                startActivity(intent)
                UiFeedback.info(this, "Find '${getString(R.string.app_name)}' and set to 'Manage manually' with all toggles ON")
                return
            } catch (e: Exception) {
                Log.d(TAG, "Huawei intent failed: ${intent.component ?: intent.action}")
            }
        }

        // Final fallback - open general settings
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
            UiFeedback.info(this, "Go to Battery → App Launch → ${getString(R.string.app_name)} → Manage manually")
        } catch (e: Exception) {
            UiFeedback.info(this, "Please open Settings → Battery → App Launch manually")
        }
    }

    /**
     * Open Xiaomi-specific autostart/battery settings
     */
    private fun openXiaomiAppSettings() {
        val intents = listOf(
            // Xiaomi Autostart
            Intent().setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            ),
            // Xiaomi Battery Saver
            Intent().setClassName(
                "com.miui.powerkeeper",
                "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
            ),
            // App info page
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
        )

        for (intent in intents) {
            try {
                startActivity(intent)
                return
            } catch (e: Exception) {
                Log.d(TAG, "Xiaomi intent failed: ${intent.component ?: intent.action}")
            }
        }

        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (e: Exception) {
            UiFeedback.info(this, "Please open Settings manually")
        }
    }

    // ============================================
    // END IMPROVED ACCESSIBILITY PROMPT
    // ============================================

    private fun initializeUI() {
        try {
            bottomNavigationView = findViewById(R.id.bottom_navigation)
            startButton = findViewById(R.id.start_button)
            symbolsButton = findViewById(R.id.symbols_button)
            signalsButton = findViewById(R.id.signals_button)
            eaSelectionCard = findViewById(R.id.ea_selection_card)
            addRobotButton = findViewById(R.id.add_robot_button)
            robotAvatar = findViewById(R.id.robot_avatar)
            robotIcon = findViewById(R.id.robot_icon)
            eaNameText = findViewById(R.id.ea_name_text)
            //eaDaysLeftText = findViewById(R.id.ea_days_left_text)
            productNameHeader = findViewById(R.id.product_name_header)
            headerCard = findViewById(R.id.header_card)

            // ============================================
            // NEW: Initialize Live Analysis card
            // ============================================
            cardAnalysis = findViewById(R.id.cardAnalysis)
            // ============================================

            // ============================================
            // NEW: Initialize Pair Analysis card
            // ============================================
            cardPairAnalysis = findViewById(R.id.cardPairAnalysis)
            // ============================================

            // Initialize subscription warning views
            subscriptionWarningCard = findViewById(R.id.subscription_warning_card)
            subscriptionWarningText = findViewById(R.id.subscription_warning_text)
            subscribeButton = findViewById(R.id.subscribe_now_button)

            // Set default selected item for bottom navigation
            bottomNavigationView?.selectedItemId = R.id.nav_home

            // Initialize mentor messages card
            mentorMessagesCard = findViewById(R.id.mentor_messages_card)
            tvUnreadCount = findViewById(R.id.tv_unread_count)
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing UI: ${e.message}", e)
            UiFeedback.error(this, "Error loading UI: ${e.message}")
        }
    }

    private fun applyTheme() {
        // Mentor OS: glass panels, tool chips and the dock, all from the active skin.
        com.mticon.mentorapp.ui.HomeStyler.apply(this, bottomNavigationView)

        bottomNavigationView?.let {
            neutraliseNavInsets(it)
            it.selectedItemId = R.id.nav_home
        }

        runCatching {
            val navColor = ThemeHelper.colors(this).background
            window.navigationBarColor = navColor
            WindowInsetsControllerCompat(window, window.decorView)
                .isAppearanceLightNavigationBars = isLightColor(navColor)
        }

        productNameHeader?.setTextColor(android.graphics.Color.WHITE)
        eaNameText?.setTextColor(ThemeHelper.getThemeColor(this, "text_primary"))
        findViewById<View>(R.id.main)?.let { UiStyle.applyTypeface(it) }
        updateServiceStatus()
    }

    // Enhanced onResume to check if product changed
    override fun onResume() {
        super.onResume()
        Log.d(TAG, "onResume called")

        updateOverlayPermissionStatus()
        applyTheme()

        handler.postDelayed({
            updateServiceStatus()
            checkLicenseSubscriptionRequirements()

            // ============================================
            // CHECK IF PRODUCT CHANGED AND RELOAD IMAGE IF NEEDED
            // ============================================
            if (productId > 0 && productId != lastLoadedProductId) {
                Log.d(TAG, "Product changed in background. Reloading image...")
                reloadImageForCurrentProduct()
            }
            // ============================================
        }, 500)

        registerSignalReceiver()
        checkForNewMessages()
        refreshGlanceInfo()
        com.mticon.mentorapp.tenant.MentorHome.bind(this)
        lifecycleScope.launch {
            runCatching { com.mticon.mentorapp.ai.ScanManager(this@MainActivity).refreshBalance() }
                .onSuccess { com.mticon.mentorapp.tenant.MentorHome.bind(this@MainActivity) }
        }
        playEntranceOnce()
    }

    // Collector is started once and scoped to STARTED, so it survives resumes
    // without being re-registered on each one.
    private var algoBotObserverStarted = false

    private fun startAlgoBotObserverOnce() {
        if (algoBotObserverStarted) return
        algoBotObserverStarted = true
        observeAlgoBot()
    }

    /**
     * Fills the status strip and the at-a-glance counts on the action cards.
     *
     * Read-only: everything here already exists elsewhere in the app and is
     * simply being surfaced. Each source is wrapped individually so one bad
     * read — a corrupt prefs blob, a missing lessons asset — degrades that one
     * line instead of blanking the whole strip.
     */
    /**
     * Stops the bottom bar reserving the system-navigation gap a second time.
     *
     * `BottomNavigationView` adds the bottom system-window inset to its own
     * padding by default. On every other screen that never fires, because those
     * roots are plain `fitsSystemWindows` ConstraintLayouts whose framework
     * handler consumes the insets before any child sees them.
     *
     * This screen has a custom listener that passes insets through, so the bar
     * was padding itself as well as sitting inside a root that had already
     * reserved the space — measuring as (height + inset) with the icons and
     * labels in the top portion and an empty band beneath them.
     *
     * Installing our own listener replaces Material's internal one. Returning
     * the insets untouched means the bar adds no padding of its own and nothing
     * downstream is starved of them.
     */
    private fun neutraliseNavInsets(nav: BottomNavigationView) {
        ViewCompat.setOnApplyWindowInsetsListener(nav) { _, insets -> insets }
    }

    /**
     * True when [color] needs dark foreground icons drawn on it.
     *
     * Relative luminance, not a channel average: the eye weights green far more
     * than blue, and a naive average calls the gold and lime palettes dark when
     * they are plainly light.
     */
    private fun isLightColor(color: Int): Boolean {
        val luminance = (0.2126 * android.graphics.Color.red(color) +
                0.7152 * android.graphics.Color.green(color) +
                0.0722 * android.graphics.Color.blue(color)) / 255.0
        return luminance > 0.55
    }

    private fun refreshGlanceInfo() {
        renderStatusStrip()
        renderSignalsToday()
        renderLessonsProgress()
    }

    // ════════════════════════════════════════════════════════════════════════
    // AI-ALGO BOT — live home-screen panel
    // ════════════════════════════════════════════════════════════════════════

    /**
     * Collects the bot's state for as long as this screen is in front of someone.
     *
     * Observed rather than read on resume, because the bot changes state while
     * the user is looking at this screen: a scan lands, a trade goes out, it
     * stops itself on the daily cap. A one-shot read would leave a stale panel
     * that contradicts the notification the user just received.
     *
     * Everything is wrapped so that an optional feature's database can never
     * stop the home screen from drawing.
     */
    private fun observeAlgoBot() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val repository = BotRepository(applicationContext)

                launch {
                    combine(
                        repository.observeSession(),
                        repository.observeCredits(),
                        repository.observeTradesToday()
                    ) { session, tokens, tradesToday ->
                        Triple(session, tokens, tradesToday)
                    }.catch { e ->
                        Log.w(TAG, "Bot state unavailable: ${e.message}")
                    }.collectLatest { (session, tokens, tradesToday) ->
                        renderBotLivePanel(session, tokens, tradesToday)
                        renderAlgoBotCardLine(session, tokens)
                    }
                }

                // The panel shows a relative "next scan" time, which goes stale
                // just by being looked at. Same reasoning as the bot dashboard's
                // own ticker.
                launch {
                    while (true) {
                        botPanel?.takeIf { it.visibility == View.VISIBLE }?.let {
                            renderBotNextScan()
                        }
                        delay(20_000L)
                    }
                }
            }
        }
    }

    /**
     * Shows or hides the hero panel.
     *
     * Visible only while a session is active — which is the whole point. The
     * animated [com.mticon.mentorapp.views.AiPanelBgView] stops its animator
     * when it is not VISIBLE, so a user who never runs the bot pays nothing for
     * this, not even a frame.
     */
    private fun renderBotLivePanel(session: BotSession?, tokens: Int, tradesToday: Int) {
        val panel = botPanel ?: return
        if (com.mticon.mentorapp.tenant.TenantRepository.current(this)?.modules?.bot == false) {
            panel.visibility = View.GONE
            return
        }

        if (session == null) {
            if (panel.visibility != View.GONE) panel.visibility = View.GONE
            return
        }

        val running = session.botState == BotState.RUNNING

        if (panel.visibility != View.VISIBLE) {
            panel.visibility = View.VISIBLE
            // Re-read the palette in case the user changed theme since the
            // panel was last shown.
            panel.findViewById<AiPanelBgView>(R.id.botPanelBg)?.readTheme()
            Reveal.stagger(panel)
        }

        panel.findViewById<LiveStatusDot>(R.id.botPanelDot)?.isLive = running

        panel.findViewById<TextView>(R.id.botPanelTitle)?.setText(
            if (running) R.string.bot_panel_title else R.string.bot_panel_paused
        )

        panel.findViewById<TextView>(R.id.botPanelTokens)?.text =
            getString(R.string.bot_panel_tokens, tokens)

        panel.findViewById<TextView>(R.id.botPanelPair)?.text =
            getString(R.string.bot_panel_pair, session.pairDisplay, session.timeframe)

        val strategy = session.strategy
        panel.findViewById<TextView>(R.id.botPanelStrategy)?.text =
            "${strategy.emoji}  ${strategy.displayName}  ·  ${session.aggression.label}"

        panel.findViewById<TextView>(R.id.botPanelTrades)?.text =
            getString(R.string.bot_panel_trades_value, tradesToday, session.maxTradesPerDay)

        panel.findViewById<TextView>(R.id.botPanelScans)?.text = session.scans.toString()

        panel.findViewById<TextView>(R.id.botPanelOutcome)?.text =
            session.lastScanOutcome ?: getString(R.string.bot_panel_waiting)

        renderBotNextScan()
    }

    // ════════════════════════════════════════════════════════════════════════
    // PERFORMANCE TILES
    // ════════════════════════════════════════════════════════════════════════

    /**
     * Shows how many orders the app has sent, and where they came from.
     *
     * Counts only — never a win rate, never a P&L. The app places trades by
     * driving a broker's UI and never sees the account, so an outcome is
     * whatever the user later records in the journal. Reporting a win rate here
     * would be stating something the app cannot know, which is worse than
     * showing less.
     *
     * The three source counts come from `observeStatsForSource`, which already
     * exists and already aggregates in SQL. Combining three flows rather than
     * adding a GROUP BY query keeps this to zero schema change.
     */
    private fun wireHomeStats() {
        statsPanel = findViewById(R.id.panelHomeStats)

        val openJournal = View.OnClickListener {
            startActivity(Intent(this, JournalActivity::class.java))
        }
        statsPanel?.setOnClickListener(openJournal)
        statsPanel?.findViewById<View>(R.id.homeStatsOpenJournal)?.setOnClickListener(openJournal)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val dao = JournalDatabase.getInstance(applicationContext).tradeDao()

                combine(
                    dao.observeStats(),
                    dao.observeStatsForSource(TradeSource.BOT.stored),
                    dao.observeStatsForSource(TradeSource.SIGNAL.stored),
                    dao.observeStatsForSource(TradeSource.MANUAL.stored)
                ) { all, ai, signal, manual ->
                    arrayOf(all.total, ai.total, signal.total, manual.total)
                }
                    .catch { e -> Log.w(TAG, "Journal counts unavailable: ${e.message}") }
                    .collectLatest { (total, ai, signal, manual) ->
                        renderHomeStats(total, ai, signal, manual)
                    }
            }
        }
    }

    private fun renderHomeStats(total: Int, bot: Int, signal: Int, manual: Int) {
        val panel = statsPanel ?: return

        // A row of zeroes on a fresh install reads as broken, not as new.
        if (total <= 0) {
            panel.visibility = View.GONE
            return
        }
        panel.visibility = View.VISIBLE

        panel.findViewById<TextView>(R.id.homeStatTrades)?.text = total.toString()

        // Only the sources that actually produced something. Listing
        // "Signals 0" for a user who has never run the listener is noise.
        val parts = buildList {
            if (bot > 0) add(getString(R.string.home_stat_breakdown_bot, bot))
            if (signal > 0) add(getString(R.string.home_stat_breakdown_signal, signal))
            if (manual > 0) add(getString(R.string.home_stat_breakdown_manual, manual))
        }

        panel.findViewById<TextView>(R.id.homeStatBreakdown)?.apply {
            text = parts.joinToString("  ·  ")
            visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    /**
     * Offers to open the skin gallery, once in the app's lifetime.
     *
     * A dialog rather than a full chooser screen: the gallery already exists in
     * Profile, and a second copy of it would be two places to keep in step. This
     * only has to tell the user it is there.
     */
    private fun offerSkinChoice() {
        AlertDialog.Builder(this)
            .setTitle(R.string.skin_first_run_title)
            .setMessage(R.string.skin_first_run_body)
            .setNegativeButton(R.string.skin_preview_close, null)
            .setPositiveButton(R.string.skin_preview_apply) { _, _ ->
                startActivity(Intent(this, ProfileActivity::class.java))
            }
            .show()
    }

    private fun renderBotNextScan() {
        val panel = botPanel ?: return
        val next = BotScannerService.nextRunAt(applicationContext)

        panel.findViewById<TextView>(R.id.botPanelNext)?.text = if (next == null) {
            getString(R.string.bot_panel_next_none)
        } else {
            val minutes = ((next - System.currentTimeMillis()) / 60_000L)
            when {
                minutes <= 0L -> getString(R.string.bot_panel_next_due)
                minutes < 60L -> getString(R.string.bot_panel_next_minutes, minutes)
                else -> getString(R.string.bot_panel_next_hours, minutes / 60L)
            }
        }
    }

    /**
     * The one line on the AI-Algo Bot card lower down the page.
     *
     * Still rendered when the hero panel is showing: the card is the entry point
     * for a user who has scrolled past the panel.
     */
    private fun renderAlgoBotCardLine(session: BotSession?, tokens: Int) {
        val label = findViewById<TextView>(R.id.tvAlgoBotStatus) ?: return
        val smart = ThemeManager.layout(this).design == HomeDesign.SMART
        label.text = when {
            smart && session != null -> session.botState.label
            smart && tokens == 1 -> "1 scan ready"
            smart && tokens > 0 -> "$tokens scans ready"
            smart -> "Scan credits"
            session != null ->
                "● ${session.botState.label} · ${session.pairDisplay} ${session.timeframe} · $tokens scans"
            tokens > 0 -> "$tokens scans ready · tap to start"
            else -> getString(R.string.bot_card_tag)
        }
    }

    private fun wireBotLivePanel() {
        botPanel = findViewById(R.id.panelBotLive)

        val open = View.OnClickListener { startActivity(Intent(this, BotActivity::class.java)) }
        botPanel?.setOnClickListener(open)
        botPanel?.findViewById<View>(R.id.botPanelOpen)?.setOnClickListener(open)

        botPanel?.findViewById<View>(R.id.botPanelStop)?.setOnClickListener { view ->
            view.tapHaptic()
            AlertDialog.Builder(this)
                .setTitle(R.string.bot_stop_confirm_title)
                .setMessage(R.string.bot_stop_confirm_body)
                .setNegativeButton(R.string.bot_cancel, null)
                .setPositiveButton(R.string.bot_stop) { _, _ ->
                    lifecycleScope.launch {
                        runCatching {
                            BotRepository(applicationContext).stopSession(null)
                            BotScannerService.stop(applicationContext)
                        }.onSuccess {
                            UiFeedback.info(this@MainActivity, getString(R.string.bot_stopped))
                        }
                    }
                }
                .show()
        }
    }

    private fun renderStatusStrip() {
        val running = SignalListenerService.isRunning

        findViewById<LiveStatusDot>(R.id.status_dot)?.isLive = running

        val smart = ThemeManager.layout(this).design == HomeDesign.SMART
        val status = when {
            running && isServiceStopping -> "Stopping"
            running -> "Running"
            else -> "Stopped"
        }
        val parts = mutableListOf(status)

        // Pair count, matching how the bot actually decides what to trade.
        runCatching {
            val symbols = SymbolsManager(this)
            parts += if (symbols.getUseAllSymbols()) {
                if (smart) "All pairs" else "all pairs"
            } else {
                val n = symbols.getSelectedSymbols().size
                "$n ${if (n == 1) "pair" else "pairs"}"
            }
        }

        // Last signal, as a time rather than a date — anything older than today
        // is not what this line is for.
        if (!smart) {
            runCatching {
                SignalHistoryManager(this).getAllSignals().firstOrNull()?.let { last ->
                    parts += "last " + SimpleDateFormat("HH:mm", Locale.getDefault())
                        .format(Date(last.timestamp))
                }
            }
        }

        val summary = parts.joinToString(if (smart) " · " else "  ·  ")
        findViewById<TextView>(R.id.status_text)?.text = if (smart) {
            SpannableString(summary).apply {
                setSpan(StyleSpan(Typeface.BOLD), 0, status.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else summary
    }

    private fun renderSignalsToday() {
        val badge = findViewById<TextView>(R.id.signals_today_badge) ?: return
        val count = runCatching { SignalHistoryManager(this).getTodaySignals().size }.getOrDefault(0)

        // Hidden at zero: a badge showing "0" is noise that trains people to
        // ignore the badge on the day it finally matters.
        badge.visibility = if (count > 0) View.VISIBLE else View.GONE
        badge.text = if (count > 99) "99+" else count.toString()
    }

    private fun renderLessonsProgress() {
        val label = findViewById<TextView>(R.id.lessons_progress_text) ?: return
        val bar = findViewById<ProgressBar>(R.id.lessons_progress_bar) ?: return

        val progress = runCatching {
            val store = ProgressStore(this)
            val done = store.completedCount()
            val total = LessonRepository(this).curriculum().modules.sumOf { it.lessons.size }
            Triple(done, total, store.streak())
        }.getOrNull() ?: return

        val (done, total, streak) = progress

        // Nothing started yet — keep the original invitation rather than
        // greeting a new user with "0 of 40".
        if (done == 0 || total == 0) {
            bar.visibility = View.GONE
            return
        }

        label.text = if (ThemeManager.layout(this).design == HomeDesign.SMART) "$done of $total complete" else buildString {
            append("✦ $done of $total lessons")
            if (streak > 0) append("  •  $streak-day streak")
        }
        bar.max = total
        bar.visibility = View.VISIBLE
        bar.setProgress(done, true)
    }

    /**
     * Brings the home cards in one beat apart, on first launch only.
     *
     * Guarded because onResume fires on every return from another screen, and
     * replaying the entrance each time someone backs out of the scanner would
     * make the app feel like it was reloading rather than resuming.
     *
     * Translate and alpha only — both run on the render thread and stay smooth
     * on the low-end phones this app is mostly installed on.
     */
    private fun playEntranceOnce() {
        if (entrancePlayed) return
        entrancePlayed = true

        val root = findViewById<View>(R.id.main) ?: return
        root.post {
            if (ThemeManager.layout(this).design == HomeDesign.SMART) {
                Reveal.stagger(
                    findViewById(R.id.smart_centre_card),
                    findViewById(R.id.no_license_container),
                    headerCard,
                    findViewById(R.id.tools_row_1),
                    findViewById(R.id.tools_row_2),
                    mentorMessagesCard,
                    liftDp = 4f,
                    stepMs = 25L,
                    durationMs = 180L
                )
                return@post
            }
            Reveal.stagger(
                headerCard,
                startButton,
                symbolsButton,
                signalsButton,
                eaSelectionCard,
                mentorMessagesCard,
                cardAnalysis,
                cardPairAnalysis,
                findViewById(R.id.cardAiChartScan),
                findViewById(R.id.cardLearnForex)
            )
        }
    }

    override fun onPause() {
        super.onPause()
        unregisterSignalReceiver()
    }

    override fun onDestroy() {
        super.onDestroy()
        coroutineScope.cancel()
        messageScope.cancel()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == OVERLAY_PERMISSION_REQUEST_CODE) {
            Log.d(TAG, "Overlay permission result received")

            // ============================================
            // PERMISSION PERSISTENCE - Update and save permission status
            // ============================================
            handler.postDelayed({
                updateOverlayPermissionStatus()
                Log.d(TAG, "Overlay permission status: $isOverlayPermissionGranted")

                if (isOverlayPermissionGranted) {
                    UiFeedback.success(this, "✅ Draw on Top permission granted!")
                    if (!SignalListenerService.isRunning) {
                        startSignalService()
                    }
                } else {
                    UiFeedback.error(this, "❌ Draw on Top permission denied. Floating icon will not work.")
                    isFloatingIconEnabled = false
                    if (!SignalListenerService.isRunning) {
                        startSignalService()
                    }
                }
            }, 500)
            // ============================================
        }
    }

    private fun registerSignalReceiver() {
        try {
            ContextCompat.registerReceiver(
                this,
                signalUpdateReceiver,
                IntentFilter(SignalListenerService.ACTION_SIGNAL_UPDATE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error registering signal receiver: ${e.message}")
        }
    }

    private fun unregisterSignalReceiver() {
        try {
            unregisterReceiver(signalUpdateReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Error unregistering signal receiver: ${e.message}")
        }
    }

    /**
     * Open Live Analysis.
     *
     * No login gate any more. The old Live Analysis served content from the
     * backend, so it had to know who you were. The rebuilt feature renders a
     * public TradingView chart and runs the analysis against the user's own AI
     * scan quota, which `ScanManager` already enforces inside the feature —
     * exactly the reasoning that keeps Pair Analysis ungated below. A login wall
     * in front of a feature that needs no login only costs installs.
     */
    private fun openLiveAnalysis() {
        try {
            startActivity(Intent(this, DerivAnalysisActivity::class.java))
        } catch (e: Exception) {
            Log.e(TAG, "Error opening live analysis", e)
            UiFeedback.error(this, "Live Analysis not available")
        }
    }

    /**
     * Open Pair Analysis (Deriv User Analysis)
     *
     * NO LOGIN CHECK - this is deliberate and differs from openLiveAnalysis().
     * Live Analysis gates on login because it serves content from your backend.
     * Pair Analysis pulls public Deriv market data and runs the maths on device,
     * so there is nothing to authenticate against. A login wall in front of a
     * feature that does not need one only costs installs.
     *
     * Tier limits are enforced INSIDE the feature by AnalysisEntitlements,
     * not at the door.
     */
    private fun openPairAnalysis() {
        try {
            startActivity(Intent(this, DerivAnalysisActivity::class.java))
        } catch (e: Exception) {
            Log.e(TAG, "Error opening pair analysis", e)
            UiFeedback.error(this, "Pair analysis not available")
        }
    }


    @RequiresApi(Build.VERSION_CODES.O)
    private fun setupClickListeners() {
        // START button
        startButton?.setOnClickListener {
            if (isServiceStopping) return@setOnClickListener
            if (SignalListenerService.isRunning) {
                stopSignalService()
            } else {
                startSignalService()
            }
        }

        // SYMBOLS button - Navigate to PairsActivity
        symbolsButton?.setOnClickListener {
            try {
                val intent = Intent(this, PairsActivity::class.java).apply {
                    putExtra("PRODUCT_ID", productId)
                    putExtra("API_CODE", apiCode)
                    putExtra("LICENSE_KEY", licenseKey)
                    putExtra("PRODUCT_NAME", productName)
                    putExtra("PRODUCT_IMAGE", productImagePath)
                }
                startActivity(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Error opening pairs activity", e)
                UiFeedback.error(this, "Pairs activity not available")
            }
        }

        // SIGNALS button - Navigate to SignalsActivity
        signalsButton?.setOnClickListener {
            try {
                val intent = Intent(this, SignalsActivity::class.java)
                startActivity(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Error opening signals activity", e)
                UiFeedback.error(this, "Signals activity not available")
            }
        }

        // ============================================
        // NEW: Live Analysis Card Click Listener
        // ============================================
        cardAnalysis?.setOnClickListener {
            openLiveAnalysis()
        }
        // ============================================

        // ============================================
        // NEW: Pair Analysis Card Click Listener
        // ============================================
        cardPairAnalysis?.setOnClickListener {
            openPairAnalysis()
        }
        // ============================================

        // Mentor Messages Card Click Listener
        mentorMessagesCard?.setOnClickListener {
            openMentorMessages()
        }

        // EA Selection Card
        eaSelectionCard?.setOnClickListener {
            UiFeedback.success(this, "EA Selected")
        }

        // Add Robot button - Navigate to ManageLicensesActivity
        addRobotButton?.setOnClickListener {
            try {
                manageLicensesActivityLauncher.launch(
                    Intent(this, ManageLicensesActivity::class.java)
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error opening manage licenses", e)
                UiFeedback.error(this, "Manage licenses not available")
            }
        }

        findViewById<View>(R.id.cardAiChartScan).setOnClickListener {
            startActivity(Intent(this, AiChartScanActivity::class.java))
        }

        findViewById<View>(R.id.cardLearnForex).setOnClickListener {
            startActivity(Intent(this, LessonsActivity::class.java))
        }

        // ============================================
        // NEW: AI-Algo Bot
        // ============================================
        findViewById<View>(R.id.cardAiAlgoBot)?.setOnClickListener {
            startActivity(Intent(this, BotActivity::class.java))
        }

        // The live hero panel above the action cards.
        wireBotLivePanel()
        wireHomeStats()
        startAlgoBotObserverOnce()

        // Add Robot button (centered version for no license state)
        findViewById<CardView>(R.id.add_robot_button_centered)?.setOnClickListener {
            try {
                manageLicensesActivityLauncher.launch(
                    Intent(this, ManageLicensesActivity::class.java)
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error opening manage licenses", e)
                UiFeedback.error(this, "Manage licenses not available")
            }
        }

        // Bottom Navigation
        bottomNavigationView?.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_metatrader -> {
                    try {
                        startActivity(Intent(this, MetaTraderActivity::class.java))
                    } catch (e: Exception) {
                        Log.e(TAG, "Error opening MetaTrader", e)
                        UiFeedback.error(this, "MetaTrader not available")
                    }
                    true
                }
                R.id.nav_profile -> {
                    try {
                        startActivity(Intent(this, ProfileActivity::class.java))
                    } catch (e: Exception) {
                        Log.e(TAG, "Error opening profile", e)
                        UiFeedback.error(this, "Profile not available")
                    }
                    true
                }
                R.id.nav_help -> {
                    try {
                        startActivity(Intent(this, HelpActivity::class.java))
                    } catch (e: Exception) {
                        Log.e(TAG, "Error opening help", e)
                        UiFeedback.error(this, "Help not available")
                    }
                    true
                }
                else -> false
            }
        }
    }


    private fun checkLicenseSubscriptionRequirements() {
        val currentLicenseKey = licenseValidator.getActiveLicenseKey()

        if (currentLicenseKey.isNullOrEmpty()) {
            Log.d(TAG, "No active license key found")
            requiresSubscription = false
            updateSubscriptionWarningUI(false, false)
            return
        }

        // Get license details
        val licenseDetails = licenseValidator.getLicenseDetails(currentLicenseKey)
        requiresSubscription = licenseDetails?.get("requiresSubscription") as? Boolean ?: false

        Log.d(TAG, "License requires subscription: $requiresSubscription")

        if (requiresSubscription) {
            // Check if user has active app subscription
            val hasAppSubscription = subscriptionManager.hasActiveSubscription()
            Log.d(TAG, "Has active app subscription: $hasAppSubscription")

            if (!hasAppSubscription) {
                // License requires subscription but user doesn't have one
                Log.w(TAG, "License requires subscription but no active app subscription found")
                updateSubscriptionWarningUI(true, false)
            } else {
                // User has subscription - all good
                Log.d(TAG, "User has active app subscription - license can be used")
                updateSubscriptionWarningUI(true, true)
            }
        } else {
            // License doesn't require subscription
            Log.d(TAG, "License doesn't require subscription - no checks needed")
            updateSubscriptionWarningUI(false, true)
        }
    }

    private fun updateSubscriptionWarningUI(requiresSub: Boolean, hasActiveSub: Boolean) {
        if (!requiresSub) {
            // License doesn't require subscription - hide warning
            subscriptionWarningCard?.visibility = View.GONE
            startButton?.isEnabled = true
            startButton?.alpha = 1.0f
            return
        }

        if (hasActiveSub) {
            // Has subscription - hide warning, enable button
            subscriptionWarningCard?.visibility = View.GONE
            startButton?.isEnabled = true
            startButton?.alpha = 1.0f

            // Show success message briefly
            val daysRemaining = subscriptionManager.getDaysRemaining()
            UiFeedback.info(this, "App subscription active ($daysRemaining days remaining)")
        } else {
            // No subscription - show warning, disable button
            subscriptionWarningCard?.visibility = View.VISIBLE

            val warningMessage = "⚠️ This license requires an active app subscription.\n" +
                    "Subscribe to activate this robot."
            subscriptionWarningText?.text = warningMessage

            // Disable START button
            startButton?.isEnabled = false
            startButton?.alpha = 0.5f

            // Setup subscribe button
            subscribeButton?.setOnClickListener {
                openSubscriptionActivity()
            }
        }
    }

    internal fun openSubscriptionActivity() {
        try {
            val intent = Intent(this, SubscriptionActivity::class.java).apply {
                putExtra(SubscriptionActivity.EXTRA_LICENSE_KEY, licenseValidator.getActiveLicenseKey())
                putExtra(SubscriptionActivity.EXTRA_FROM_LICENSE, false)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening subscription activity", e)
            UiFeedback.error(this, "Subscription activity not available")
        }
    }

    private fun loadLicenseAndProductInfo() {
        licenseKey = licenseValidator.getActiveLicenseKey()

        if (!licenseKey.isNullOrEmpty()) {
            val details = licenseValidator.getLicenseDetails(licenseKey!!)
            if (details != null) {
                apiCode = details["apiCode"] as? String
                productName = details["productName"] as? String ?: "Private Wealth Ghost EA"
            } else {
                apiCode = licenseValidator.getApiCode()
                productName = licenseValidator.getProductName() ?: "Private Wealth Ghost EA"
            }
        } else {
            apiCode = licenseValidator.getApiCode()
            productName = licenseValidator.getProductName() ?: "Private Wealth Ghost EA"
        }

        // Check if we have a valid license
        val hasActiveLicense = !licenseKey.isNullOrEmpty() || !apiCode.isNullOrEmpty()

        // Update UI visibility based on license status
        updateUIVisibility(hasActiveLicense)

        if (hasActiveLicense) {
            // Update UI with product name
            eaNameText?.text = productName
            productNameHeader?.text = productName
            eaDaysLeftText?.text = "$daysLeft days left"

            // Load product details
            if (!licenseKey.isNullOrEmpty()) {
                loadProductDetailsByLicense(licenseKey!!)
            } else if (!apiCode.isNullOrEmpty()) {
                loadProductDetailsByApiCode(apiCode!!)
            }

            // Check subscription requirements
            checkLicenseSubscriptionRequirements()
        } else {
            // No license - hide subscription warning
            updateSubscriptionWarningUI(false, false)
        }
    }

    private fun updateUIVisibility(hasActiveLicense: Boolean) {
        if (hasActiveLicense) {
            // Show all content
            headerCard?.visibility = View.VISIBLE
            findViewById<View>(R.id.status_strip)?.visibility = View.VISIBLE
            findViewById<LinearLayout>(R.id.action_buttons_container)?.visibility = View.VISIBLE
            findViewById<TextView>(R.id.select_ea_title)?.visibility = View.VISIBLE
            eaSelectionCard?.visibility = View.VISIBLE

            // Show add robot button in normal position
            addRobotButton?.visibility = View.VISIBLE
            findViewById<View>(R.id.no_license_container)?.visibility = View.GONE
        } else {
            // Hide all content except add robot button
            headerCard?.visibility = View.GONE
            findViewById<LinearLayout>(R.id.action_buttons_container)?.visibility = View.GONE
            findViewById<TextView>(R.id.select_ea_title)?.visibility = View.GONE
            eaSelectionCard?.visibility = View.GONE
            addRobotButton?.visibility = View.GONE

            // Show no license container
            findViewById<View>(R.id.no_license_container)?.visibility = View.VISIBLE
        }

        // ============================================
        // ALWAYS SHOW LIVE ANALYSIS CARD
        // Live Analysis is available to all users regardless of license status
        // Users can access forex analysis and insights even without a trading bot
        // ============================================
        cardAnalysis?.visibility = View.VISIBLE
        // ============================================

        // ============================================
        // ALWAYS SHOW PAIR ANALYSIS CARD
        // No licence, no EA, and no broker account required — it reads public
        // market data and analyses it on device. Hiding it behind a licence
        // would remove the one feature a brand new install can actually use.
        // ============================================
        cardPairAnalysis?.visibility = View.VISIBLE
        // ============================================

        // The mentor's module switches win over everything above.
        com.mticon.mentorapp.tenant.MentorHome.applyModules(this)
    }

    /** Re-brands the home screen whenever a fresher mentor config arrives. */
    private fun observeTenantConfig() {
        lifecycleScope.launch {
            var hasStarted = false
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Splash and onboarding fetch the initial config. Refresh when returning to home.
                if (hasStarted) {
                    launch {
                        com.mticon.mentorapp.tenant.TenantRepository.refresh(applicationContext)
                    }
                }
                hasStarted = true
                com.mticon.mentorapp.tenant.TenantRepository.config.collectLatest {
                    if (it != null) {
                        applyTheme()
                        com.mticon.mentorapp.tenant.MentorHome.bind(this@MainActivity)
                    }
                }
            }
        }
    }

    private fun loadProductDetailsByLicense(licenseKey: String) {
        Log.d(TAG, "Loading product details by license key: $licenseKey")

        coroutineScope.launch {
            try {
                val imagesResponse = apiHelper.getProductImagesByLicense(licenseKey)

                when (imagesResponse) {
                    is ApiResponse.Success<*> -> {
                        val productImages = imagesResponse.data as? ProductImagesResponse
                        if (productImages != null) {
                            updateProductInfo(productImages)
                        }
                    }
                    is ApiResponse.Error -> {
                        Log.e(TAG, "Error loading product images: ${imagesResponse.message}")
                        loadDefaultProductImage()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception loading product images by license", e)
                loadDefaultProductImage()
            }
        }
    }

    private fun loadProductDetailsByApiCode(apiCode: String) {
        Log.d(TAG, "Loading product details by API code: $apiCode")

        coroutineScope.launch {
            try {
                val imagesResponse = apiHelper.getProductImagesByApiCode(apiCode)

                when (imagesResponse) {
                    is ApiResponse.Success<*> -> {
                        val productImages = imagesResponse.data as? ProductImagesResponse
                        if (productImages != null) {
                            updateProductInfo(productImages)
                        }
                    }
                    is ApiResponse.Error -> {
                        Log.e(TAG, "Error loading product images: ${imagesResponse.message}")
                        loadDefaultProductImage()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception loading product images by API code", e)
                loadDefaultProductImage()
            }
        }
    }

    private fun constructImagePath(imageUrl: String?): String? {
        if (imageUrl.isNullOrEmpty()) return null

        return if (imageUrl.startsWith("http")) {
            imageUrl
        } else {
            val cleanPath = if (imageUrl.startsWith("/")) imageUrl.substring(1) else imageUrl
            if (cleanPath.contains("uploads/")) {
                "$BASE_URL$cleanPath"
            } else {
                "${com.mticon.mentorapp.api.ApiConfig.UPLOADS_URL}products/$cleanPath"
            }
        }
    }

    // Enhance the updateProductInfo method to use product ID
    private suspend fun updateProductInfo(productImages: ProductImagesResponse) {
        Log.d(TAG, "Updating product info: ${productImages.productName}")

        val newProductId = productImages.productId ?: 0
        productId = newProductId
        productName = productImages.productName ?: productName ?: "Private Wealth Ghost EA"
        productDescription = productImages.productDescription
        productImageUrl = productImages.mainImage
        productLogoUrl = productImages.logo
        productPlatform = productImages.platform ?: "MT5"

        withContext(Dispatchers.Main) {
            eaNameText?.text = productName
            productNameHeader?.text = productName
            eaDaysLeftText?.text = "$daysLeft days left"

            // ============================================
            // MENTOR BRANDING
            // The licensed product decides the app's look, once, the first time
            // we see that product. A student who later picks their own skin
            // keeps it — MentorSkin only fires when the product CHANGES.
            // ============================================
            productImagePath = constructImagePath(productImages.mainImage)
            productLogoPath = constructImagePath(productImages.logo)

            // ============================================
            // PRODUCT ID BASED IMAGE LOADING
            // Always reload image if product ID changed OR if image failed to load before
            // ============================================
            val shouldReloadImage = (newProductId != lastLoadedProductId) || (productBitmap == null)

            if (shouldReloadImage) {
                Log.d(TAG, "Product ID changed ($lastLoadedProductId -> $newProductId) or image missing. Reloading image...")
                imageLoadRetryCount = 0 // Reset retry count for new product
                lastLoadedProductId = newProductId
                loadProductImages()
            } else {
                Log.d(TAG, "Same product ID ($newProductId) and image already loaded. Skipping reload.")
            }
            // ============================================
        }
    }

    // Enhanced image load method that can be called with product ID check
    private fun loadProductImages() {
        coroutineScope.launch(Dispatchers.Main) {
            if (!productImagePath.isNullOrEmpty()) {
                Log.d(TAG, "Loading image for product ID: $productId, name: $productName")
                tryLoadProductImage()
            } else {
                Log.w(TAG, "No product image path for product ID: $productId. Loading default.")
                loadDefaultProductImage()
            }
        }
    }

    // Add this helper method to force reload image by product ID
    private fun reloadImageForCurrentProduct() {
        if (productId > 0) {
            Log.d(TAG, "Force reloading image for product ID: $productId")
            imageLoadRetryCount = 0
            loadProductImages()
        } else {
            Log.w(TAG, "No valid product ID to reload image")
            loadDefaultProductImage()
        }
    }

    private fun loadDefaultProductImage() {
        // Load default robot image using Glide
        // The mentor's splash image (or logo) stands in until a product image loads.
        val tenant = com.mticon.mentorapp.tenant.TenantRepository.current(this)
        val defaultImageUrl: Any = com.mticon.mentorapp.api.ApiConfig.uploadUrl(tenant?.splashUrl ?: tenant?.logoUrl)
            ?: R.drawable.botimage

        robotAvatar?.let { imageView ->
            Glide.with(this)
                .load(defaultImageUrl)
                .placeholder(R.drawable.robot_icon)
                .error(R.drawable.robot_icon)
                .into(imageView)
        }

        robotIcon?.let { imageView ->
            Glide.with(this)
                .load(R.drawable.robot_icon)
                .into(imageView)
        }
    }

    // Enhanced tryLoadProductImage with product ID logging
    private suspend fun tryLoadProductImage() {
        try {
            Log.d(TAG, "Attempting to load image for product ID: $productId")
            Log.d(TAG, "Image path: $productImagePath")

            val bitmap = withContext(Dispatchers.IO) {
                ImageUtils.loadImageFromAnySource(this@MainActivity, productImagePath)
            }

            productBitmap = bitmap

            if (bitmap != null) {
                // Successfully loaded - reset retry count
                imageLoadRetryCount = 0

                // Load main product image into header
                robotAvatar?.setImageBitmap(bitmap)
                // Also load into EA selection card
                robotIcon?.setImageBitmap(bitmap)
                Log.d(TAG, "Product image loaded successfully for product ID: $productId")
            } else {
                // Bitmap is null - retry if we haven't exceeded max retries
                handleImageLoadFailure("Bitmap is null for product ID: $productId")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading product image for product ID $productId: ${e.message}", e)
            handleImageLoadFailure(e.message ?: "Unknown error")
        }
    }

    // New method: Handle image load failure with retry logic
    private suspend fun handleImageLoadFailure(reason: String) {
        imageLoadRetryCount++

        if (imageLoadRetryCount <= maxImageRetries) {
            Log.w(TAG, "Image load failed ($reason). Retry $imageLoadRetryCount/$maxImageRetries in ${imageRetryDelayMs}ms")

            withContext(Dispatchers.Main) {
                Toast.makeText(
                    this@MainActivity,
                    "Loading image... (Attempt $imageLoadRetryCount/$maxImageRetries)",
                    Toast.LENGTH_SHORT
                ).show()
            }

            // Wait before retrying
            delay(imageRetryDelayMs)

            // Retry loading
            tryLoadProductImage()
        } else {
            // Max retries exceeded - load default image
            Log.e(TAG, "Image load failed after $maxImageRetries attempts. Loading default image.")

            withContext(Dispatchers.Main) {
                Toast.makeText(
                    this@MainActivity,
                    "Could not load product image. Using default.",
                    Toast.LENGTH_SHORT
                ).show()
                loadDefaultProductImage()
            }

            // Reset retry count for next time
            imageLoadRetryCount = 0
        }
    }

    // ============================================
    // UPDATED: startSignalService with delayed accessibility re-check
    // Helps on Huawei/EMUI where the service takes time to register
    // ============================================
    @RequiresApi(Build.VERSION_CODES.O)
    private fun startSignalService() {
        try {
            if (isServiceStarting) {
                Log.d(TAG, "Service is already starting, ignoring request")
                return
            }

            // Check subscription requirements before starting
            val currentLicenseKey = licenseValidator.getActiveLicenseKey()
            if (!currentLicenseKey.isNullOrEmpty()) {
                val licenseDetails = licenseValidator.getLicenseDetails(currentLicenseKey)
                val requiresSub = licenseDetails?.get("requiresSubscription") as? Boolean ?: false

                if (requiresSub && !subscriptionManager.hasActiveSubscription()) {
                    Log.w(TAG, "Cannot start service: License requires active subscription")

                    AlertDialog.Builder(this)
                        .setTitle("Subscription Required")
                        .setMessage("This license requires an active app subscription to use.\n\nWould you like to subscribe now?")
                        .setPositiveButton("Subscribe") { _, _ ->
                            openSubscriptionActivity()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()

                    return
                }
            }

            if (isServiceStopping) return
            if (SignalListenerService.isRunning) {
                Log.d(TAG, "SignalListenerService is already running")
                updateServiceStatus()
                return
            }

            isServiceStarting = true

            // ============================================
            // IMPROVED: Accessibility check with delayed re-check for Huawei
            // On some devices (especially Huawei), the accessibility service
            // takes a moment to register after being enabled
            // ============================================
            if (!isAccessibilityServiceEnabled()) {
                if (isAggressiveBatteryDevice()) {
                    // Give Huawei/Xiaomi a second chance with a delay
                    Log.d(TAG, "Aggressive battery device detected. Delaying accessibility re-check...")
                    handler.postDelayed({
                        if (!isAccessibilityServiceEnabled()) {
                            Log.d(TAG, "Accessibility still not enabled after delay")
                            promptEnableAccessibilityService()
                            isServiceStarting = false
                        } else {
                            Log.d(TAG, "Accessibility enabled after delay! Continuing service start...")
                            continueStartingService(currentLicenseKey)
                        }
                    }, 800) // Slightly longer delay for Huawei
                    return
                } else {
                    // Standard devices - prompt immediately
                    promptEnableAccessibilityService()
                    isServiceStarting = false
                    return
                }
            }
            // ============================================

            continueStartingService(currentLicenseKey)

        } catch (e: Exception) {
            Log.e(TAG, "Failed to start service", e)
            UiFeedback.error(this, "Failed to start service: ${e.message}")
            isServiceStarting = false
        }
    }

    /**
     * Continue starting the signal service after all checks pass
     * Extracted from startSignalService() to avoid code duplication
     * with the delayed accessibility re-check
     */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun continueStartingService(currentLicenseKey: String?) {
        try {
            // ============================================
            // PERMISSION PERSISTENCE - Use saved permission status
            // ============================================
            if (isFloatingIconEnabled && !isOverlayPermissionGranted) {
                UiFeedback.info(this, "⚠️ Please enable 'Draw on Top' permission for floating icon to work")
                requestOverlayPermission()
                isServiceStarting = false
                return
            }
            // ============================================

            val currentApiCode = if (!currentLicenseKey.isNullOrEmpty()) {
                val details = licenseValidator.getLicenseDetails(currentLicenseKey)
                details?.get("apiCode") as? String ?: apiCode
            } else {
                apiCode
            }

            val imageUrl = productImagePath ?: ""
            val serviceProductName = productName ?: "Private Wealth Ghost EA"

            Log.d(TAG, "Starting SignalListenerService")
            Log.d(TAG, "Product Name: $serviceProductName")
            Log.d(TAG, "API Code: $currentApiCode")
            Log.d(TAG, "License Key: $currentLicenseKey")

            val serviceIntent = Intent(this, SignalListenerService::class.java).apply {
                putExtra("API_CODE", currentApiCode)
                putExtra("PRODUCT_ID", productId)
                putExtra("PRODUCT_NAME", serviceProductName)
                putExtra("PRODUCT_IMAGE", imageUrl)
                putExtra("PRODUCT_LOGO", productLogoPath)
                putExtra("PRODUCT_DESCRIPTION", productDescription)
                putExtra("PLATFORM", productPlatform)
                putExtra("LICENSE_KEY", currentLicenseKey)
            }

            startForegroundService(serviceIntent)
            UiFeedback.success(this, "Signal listener started")

            // ============================================
            // PERMISSION PERSISTENCE - Use saved permission status
            // ============================================
            // Start floating icon if enabled and permission granted
            if (isFloatingIconEnabled && isOverlayPermissionGranted) {
                startFloatingIconService()
            }
            // ============================================

            handler.postDelayed({
                updateServiceStatus()
                isServiceStarting = false
            }, 1500)

        } catch (e: Exception) {
            Log.e(TAG, "Failed in continueStartingService", e)
            UiFeedback.error(this, "Failed to start service: ${e.message}")
            isServiceStarting = false
        }
    }
    // ============================================
    // END UPDATED startSignalService
    // ============================================

    @RequiresApi(Build.VERSION_CODES.O)
    private fun startFloatingIconService() {
        try {
            if (isFloatingIconRunning()) {
                Log.d(TAG, "FloatingIconService is already running")
                return
            }

            // ============================================
            // PERMISSION PERSISTENCE - Use saved permission status
            // ============================================
            if (!isOverlayPermissionGranted) {
                Log.w(TAG, "Cannot start FloatingIconService: No overlay permission")
                return
            }
            // ============================================

            Log.d(TAG, "Starting FloatingIconService")

            val floatingIntent = Intent(this, FloatingIconService::class.java).apply {
                putExtra("PRODUCT_NAME", productName)
                putExtra("PRODUCT_IMAGE", productImagePath)
                putExtra("PLATFORM", productPlatform)
                putExtra("LAST_SIGNAL", lastSignalInfo)
            }

            startForegroundService(floatingIntent)

        } catch (e: Exception) {
            Log.e(TAG, "Failed to start FloatingIconService", e)
        }
    }

    private fun stopSignalService() {
        if (isServiceStopping) return
        isServiceStopping = true

        try {
            if (!stopService(Intent(this, SignalListenerService::class.java))) {
                isServiceStopping = false
            }
            stopService(Intent(this, FloatingIconService::class.java))
        } catch (e: Exception) {
            isServiceStopping = false
            Log.e(TAG, "Failed to stop service", e)
            UiFeedback.error(this, "Failed to stop service: ${e.message}")
        }
        updateServiceStatus()
    }

    private fun updateServiceStatus() {
        val running = SignalListenerService.isRunning
        if (!running && isServiceStopping) {
            isServiceStopping = false
            lastSignalInfo = "No signals yet"
            UiFeedback.success(this, "Signal listener stopped")
        }

        startButton?.let { button ->
            val colour = if (running) getColor(R.color.red_button) else ThemeHelper.colors(this).primary
            val smart = ThemeManager.layout(this).design == HomeDesign.SMART
            val ink = if (smart && ColorUtils.calculateContrast(Color.WHITE, colour) < 4.5) Color.BLACK else Color.WHITE
            val label = if (running) "Stop" else "Start"

            button.setCardBackgroundColor(if (smart) Color.TRANSPARENT else colour)
            button.findViewById<View>(R.id.start_button_face)?.backgroundTintList =
                if (smart) ColorStateList.valueOf(colour) else null
            if (smart) {
                val density = resources.displayMetrics.density
                HomeStyler.smartFeedback(button, 8f * density, ink, verticalInset = (9f * density).toInt())
            }
            button.findViewById<TextView>(R.id.btnStartText)?.apply {
                text = if (smart) label else label.uppercase(Locale.ROOT)
                setTextColor(ink)
            }
            button.findViewById<ImageView>(R.id.btnStartIcon)?.imageTintList = ColorStateList.valueOf(ink)
            button.findViewById<LiveStatusDot>(R.id.startLiveDot)?.apply {
                isLive = running
                visibility = if (running && !smart) View.VISIBLE else View.GONE
            }
            button.contentDescription = when {
                isServiceStopping -> "Stopping signal listener"
                running -> "Bot running. Tap to stop."
                else -> "Bot stopped. Tap to start."
            }
        }

        com.mticon.mentorapp.ui.HomeStyler.engine(this, running)
        renderStatusStrip()
    }

    private fun isFloatingIconRunning(): Boolean {
        return try {
            val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val runningServices = manager.getRunningServices(Integer.MAX_VALUE)
            runningServices.any { it.service.className == FloatingIconService::class.java.name }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if service is running: ${e.message}")
            false
        }
    }

    private fun canDrawOverlays(): Boolean {
        return try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                    Settings.canDrawOverlays(this)
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP -> {
                    checkCallingOrSelfPermission("android.permission.SYSTEM_ALERT_WINDOW") ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                }
                else -> true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking overlay permission", e)
            false
        }
    }

    private fun requestOverlayPermission() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivityForResult(intent, OVERLAY_PERMISSION_REQUEST_CODE)
                // ============================================
                // PERMISSION PERSISTENCE - Clear message about which permission
                // ============================================
                UiFeedback.info(this, "⚠️ Please enable 'Draw on Top' permission for floating icon to work")
                // ============================================
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error requesting overlay permission", e)
            UiFeedback.info(this, "Please enable 'Draw on Top' permission in app settings manually")
        }
    }

    /**
     * Check for app updates
     */
    private fun checkForAppUpdates(forceCheck: Boolean = false) {
        coroutineScope.launch {
            try {
                Log.d(TAG, "Checking for app updates...")

                val result = versionManager.checkForUpdates(apiService, forceCheck)

                when (result) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        Log.d(TAG, "Update available: ${result.versionInfo.latestVersion}")
                        showUpdateDialog(result.versionInfo)
                    }
                    is UpdateCheckResult.NoUpdateNeeded -> {
                        if (forceCheck) {
                            runOnUiThread {
                                Toast.makeText(
                                    this@MainActivity,
                                    "You're running the latest version!",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        Log.d(TAG, "No update needed")
                    }
                    is UpdateCheckResult.Error -> {
                        Log.e(TAG, "Error checking for updates: ${result.message}")
                        if (forceCheck) {
                            runOnUiThread {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Couldn't check for updates",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception checking for updates", e)
            }
        }
    }

    /**
     * Show update dialog to user
     */
    private fun showUpdateDialog(versionInfo: VersionResponse) {
        runOnUiThread {
            versionManager.showUpdateDialog(
                versionInfo = versionInfo,
                onUpdateClicked = {
                    if (!versionInfo.downloadUrl.isNullOrEmpty()) {
                        versionManager.downloadAndInstallApk(versionInfo.downloadUrl)
                    } else {
                        versionManager.openPlayStore()
                    }
                },
                onSkipClicked = {
                    Log.d(TAG, "User skipped version")
                },
                onLaterClicked = {
                    Log.d(TAG, "User chose later")
                }
            )
        }
    }

    /**
     * Manual check for updates (optional - for settings menu)
     */
    fun manualCheckForUpdates() {
        versionManager.clearSkippedVersion()
        UiFeedback.info(this, "Checking for updates...")
        checkForAppUpdates(forceCheck = true)
    }

    /**
     * Check for unread messages from mentor
     */
    private fun checkForNewMessages() {
        // Also run an immediate background check so a message that arrived
        // while the app was open still raises its notification.
        MessageCheckWorker.checkNow(this)

        // Mentor messages are broadcast to every student, so no licence is needed;
        // a licence only adds the messages aimed at that signal product.
        val currentLicenseKey = licenseValidator.getActiveLicenseKey().orEmpty()

        messageScope.launch {
            try {
                val summary = try {
                    // unread.php is the cheap badge endpoint; the old
                    // check_unread_messages.php does not exist on the server.
                    // It also carries the newest subject, so the prompt below
                    // can name the message without a second request.
                    MessagesApi.unreadSummary(currentLicenseKey.trim())
                } catch (e: Exception) {
                    Log.e(TAG, "Error checking messages: ${e.message}")
                    null
                }

                val unreadCount = summary?.count ?: 0

                // Update UI on main thread
                withContext(Dispatchers.Main) {
                    // Always show the messages card if user has a license
                    mentorMessagesCard?.visibility = View.VISIBLE

                    if (unreadCount > 0) {
                        val previous = tvUnreadCount?.text?.toString()?.toIntOrNull() ?: 0
                        tvUnreadCount?.visibility = View.VISIBLE
                        tvUnreadCount?.text = unreadCount.toString()

                        // Pop only when the number actually grew. Re-animating on
                        // every resume would make the badge twitch constantly and
                        // stop meaning "something new arrived".
                        if (unreadCount > previous) {
                            tvUnreadCount?.let { badge ->
                                badge.scaleX = 0.5f
                                badge.scaleY = 0.5f
                                badge.animate()
                                    .scaleX(1f).scaleY(1f)
                                    .setDuration(320)
                                    .setInterpolator(OvershootInterpolator(2.5f))
                                    .start()
                            }
                        }
                    } else {
                        // Hide badge or show 0 (choose what you like)
                        tvUnreadCount?.visibility = View.GONE
                    }

                    summary?.let { maybeShowNewMessagePrompt(it, currentLicenseKey) }
                }


            } catch (e: Exception) {
                Log.e(TAG, "Error in checkForNewMessages: ${e.message}")
                // Silently fail - don't show error for message checking
            }
        }
    }

    /**
     * Offers to open a message that arrived while the user was away.
     *
     * A system notification is easy to miss — swiped away with a batch of
     * others, or never posted at all because notification permission was
     * declined. This is the in-app safety net: if something is unread when the
     * app opens, say so where the user is definitely looking.
     *
     * Keeps asking on every launch until the message is genuinely read. Read
     * state comes from the server, so it clears the moment the user actually
     * views the message and never before — dismissing the dialog is not the
     * same as having read the message.
     *
     * "Later" is remembered in memory only. That stops it reappearing each time
     * the user returns to this screen during one sitting, while still bringing
     * it back on the next launch.
     */
    private fun maybeShowNewMessagePrompt(
        summary: MessagesApi.UnreadSummary,
        licenseKey: String
    ) {
        if (!summary.hasUnread) return
        if (isFinishing || isDestroyed) return
        if (newMessageDialog?.isShowing == true) return
        if (summary.latestId == promptDeferredForId) return

        val title = when {
            summary.hasUrgent -> getString(R.string.msg_popup_title_urgent)
            summary.count > 1 -> getString(R.string.msg_popup_title_many, summary.count)
            else -> getString(R.string.msg_popup_title_one)
        }

        // The subject is the whole point of the prompt — without it this is just
        // a nag. Fall back to the count only when the server sent no subject.
        val body = summary.latestSubject.ifBlank {
            resources.getQuantityString(
                R.plurals.chat_unread_divider, summary.count, summary.count
            )
        }

        newMessageDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(R.string.msg_popup_open) { _, _ ->
                startActivity(
                    Intent(this, MentorMessagesActivity::class.java)
                        .putExtra("LICENSE_KEY", licenseKey)
                        .putExtra("MENTOR_NAME", getMentorName())
                        // Single unread opens straight to it; several open the
                        // conversation at the unread marker.
                        .apply {
                            if (summary.count == 1) {
                                putExtra(MessageNotifier.EXTRA_OPEN_MESSAGE_ID, summary.latestId)
                            }
                        }
                )
            }
            .setNegativeButton(R.string.msg_popup_later) { _, _ ->
                // Deferred for this sitting only — still unread, so the next
                // launch asks again.
                promptDeferredForId = summary.latestId
            }
            .setOnCancelListener { promptDeferredForId = summary.latestId }
            .show()
    }

    /**
     * Open mentor messages activity
     */    /**
     * Open mentor messages activity
     */
    private fun openMentorMessages() {
        try {
            val currentLicenseKey = licenseValidator.getActiveLicenseKey()
            val mentorName = com.mticon.mentorapp.tenant.ThemeManager.appName(this)

            val intent = Intent(this, MentorMessagesActivity::class.java).apply {
                putExtra("LICENSE_KEY", currentLicenseKey)
                putExtra("MENTOR_NAME", mentorName)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening mentor messages", e)
            UiFeedback.error(this, "Messages not available")
        }
    }

    /**
     * Get mentor name for messages
     */
    private fun getMentorName(): String = com.mticon.mentorapp.tenant.ThemeManager.appName(this)


    companion object {
        private const val OVERLAY_PERMISSION_REQUEST_CODE = 100
    }
}
