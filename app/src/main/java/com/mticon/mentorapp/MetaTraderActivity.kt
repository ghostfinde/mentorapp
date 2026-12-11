package com.mticon.mentorapp

import com.mticon.mentorapp.execution.ExecutionMode
import com.mticon.mentorapp.execution.ExecutionModeManager
import com.mticon.mentorapp.utils.UiFeedback
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.*
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.TradingCredentials
import com.mticon.mentorapp.utils.WebViewTrader
import com.mticon.mentorapp.utils.WebViewTraderCallback

class MetaTraderActivity : AppCompatActivity(), WebViewTraderCallback {

    companion object {
        private const val TAG = "MetaTraderActivity"

        // Connection-method card colours. Inline rather than themed because the
        // rest of this screen hardcodes its palette the same way.
        private val SELECTED_CARD_BG = 0xFF0A2A38.toInt()
        private val UNSELECTED_CARD_BG = 0xFF1A1A1A.toInt()
        private val SELECTED_ACCENT = 0xFF00E5FF.toInt()
        private val SELECTED_DESC = 0xFFB0D8E8.toInt()
        private val UNSELECTED_TEXT = 0xFFFFFFFF.toInt()
        private val UNSELECTED_DESC = 0xFF8AA0B5.toInt()
    }

    private var isPasswordVisible = false
    private lateinit var credentialsManager: CredentialsManager
    private var selectedServerUrl = ""
    private var selectedPlatform = "MT5"
    private var testWebView: WebView? = null
    private var webViewTrader: WebViewTrader? = null
    private val handler = Handler(Looper.getMainLooper())
    private var testingConnection = false
    private val TEST_TIMEOUT_MS = 80000L // 80s timeout

    private var bottomNavigationView: BottomNavigationView? = null

    // Flag to prevent spinner callbacks from overwriting values during loading
    private var isLoadingCredentials = false

    // Flag to prevent auto-loading old credentials when user is actively editing
    private var userHasEditedCredentials = false

    private data class ServerInfo(
        val name: String,
        val url: String,
        val platformType: String
    )

    // Platform options
    private val platforms = listOf("MT4", "MT5")

    // MT4 Mobile Web Terminal URL (works with mobile user-agent)
    private val MT4_MOBILE_URL = "https://trade.mql5.com/trade"

    // MT4 Broker list (not used; MT4 broker UI is hidden)
    private val mt4Brokers = listOf(
        "Exness",
        "XMGlobal",
        "IC Markets",
        "FXTM",
        "Pepperstone",
        "FBS",
        "Admiral Markets",
        "HFM",
        "Other",
        ""
    )

    // MT5 Broker Servers (FULL LIST as provided)
    private val brokerServers = mapOf(
        "MetaQuotes" to listOf(
            ServerInfo("MetaQuotes-Demo", "https://trade.metatrader5.com", "MT5")
        ),
        "HeadWay Real" to listOf(
            ServerInfo("Headway-Real", "https://hw.online/webterminal/mt5-real/", "MT5"),
            ServerInfo("Headway-Demo", "https://hw.online/webterminal/mt5-demo/", "MT5")
        ),
        "Deriv" to listOf(
            ServerInfo("Deriv-Demo", "https://mt5-demo-web.deriv.com", "MT5"),
            ServerInfo("DerivSVG-Server", "https://mt5-real01-web-svg.deriv.com", "MT5"),
            ServerInfo("DerivSVG-Server-02", "https://mt5-real02-web-svg.deriv.com", "MT5"),
            ServerInfo("DerivSVG-Server-03", "https://mt5-real03-web-svg.deriv.com", "MT5"),
            ServerInfo("DerivBVI-Server", "https://mt5-real01-web-bvi.deriv.com", "MT5"),
            ServerInfo("DerivBVI-Server-02", "https://mt5-real02-web-bvi.deriv.com", "MT5"),
            ServerInfo("DerivBVI-Server-03", "https://mt5-real03-web-bvi.deriv.com", "MT5"),
            ServerInfo("DerivVU-Server", "https://mt5-real01-web-vu.deriv.com", "MT5"),
            ServerInfo("DerivVU-Server-02", "https://mt5-real02-web-vu.deriv.com", "MT5"),
            ServerInfo("DerivVU-Server-03", "https://mt5-real03-web-vu.deriv.com", "MT5")
        ),
        "XMGlobal" to listOf(
            ServerInfo("XMGlobal-MT5", "https://mt5-1.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 2", "https://mt5-2.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 4", "https://mt5-4.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 5", "https://mt5-5.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 6", "https://mt5-6.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 7", "https://mt5-7.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 8", "https://mt5-8.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 9", "https://mt5-9.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 10", "https://mt5-10.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 11", "https://mt5-11.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 12", "https://mt5-12.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 13", "https://mt5-13.xm-bz.com", "MT5")
        ),
        "Exness" to listOf(
            ServerInfo("Exness-MT5Real", "https://mt5real.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real2", "https://mt5real2.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real3", "https://mt5real3.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real4", "https://mt5real4.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real5", "https://mt5real5.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real6", "https://mt5real6.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real7", "https://mt5real7.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real8", "https://mt5real8.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real9", "https://mt5real9.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real10", "https://mt5real10.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real11", "https://mt5real11.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real12", "https://mt5real12.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real13", "https://mt5real13.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real14", "https://mt5real14.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real15", "https://mt5real15.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real17", "https://mt5real17.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real18", "https://mt5real18.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real19", "https://mt5real19.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real20", "https://mt5real20.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real21", "https://mt5real21.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real22", "https://mt5real22.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real23", "https://mt5real23.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real24", "https://mt5real24.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial", "https://mt5trial.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial2", "https://mt5trial2.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial3", "https://mt5trial3.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial4", "https://mt5trial4.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial5", "https://mt5trial5.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial6", "https://mt5trial6.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial7", "https://mt5trial7.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial8", "https://mt5trial8.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial9", "https://mt5trial9.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial10", "https://mt5trial10.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial11", "https://mt5trial11.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial12", "https://mt5trial12.exwebterm.com", "MT5")
        ),
        "JustMarkets" to listOf(
            ServerInfo("JustMarkets-Demo", "https://demo.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live", "https://live.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live2", "https://live2.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live3", "https://live3.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live4", "https://live4.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live5", "https://live5.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live6", "https://live6.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live7", "https://live7.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live8", "https://live8.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live9", "https://live9.justmarkets.com", "MT5")
        ),
        "AccuMarkets" to listOf(
            ServerInfo("AccuMarkets-Live", "https://webterminal.accumarkets.co.za", "MT5")
        ),
        "ScopeMarkets" to listOf(
            ServerInfo("ScopeMarkets-Live", "https://webterminal.scopemarkets.co.za", "MT5")
        ),
        "RocketX" to listOf(
            ServerInfo("RocketX-Live", "https://tinyurl.com/3afehm7a", "MT5")
        ),
        "JP Markets" to listOf(
            ServerInfo("JPMarkets-Live", "https://web.jpmarkets.co.za", "MT5")
        ),
        "IC Markets" to listOf(
            ServerInfo("ICMarkets-Live01", "https://webtrader.icmarkets.com", "MT5"),
            ServerInfo("ICMarkets-Live02", "https://webtrader2.icmarkets.com", "MT5"),
            ServerInfo("ICMarkets-Demo", "https://demo-webtrader.icmarkets.com", "MT5")
        ),
        "FXTM" to listOf(
            ServerInfo("FXTM-ECN", "https://webtrader.forextime.com", "MT5"),
            ServerInfo("FXTM-Standard", "https://webtrader-standard.forextime.com", "MT5"),
            ServerInfo("FXTM-Demo", "https://demo-webtrader.forextime.com", "MT5")
        ),
        "Pepperstone" to listOf(
            ServerInfo("Pepperstone-Live", "https://webtrader.pepperstone.com", "MT5"),
            ServerInfo("Pepperstone-Live02", "https://webtrader2.pepperstone.com", "MT5"),
            ServerInfo("Pepperstone-Demo", "https://demo-webtrader.pepperstone.com", "MT5")
        ),
        "Admiral Markets" to listOf(
            ServerInfo("AdmiralMarkets-Live", "https://webtrader.admiralmarkets.com", "MT5"),
            ServerInfo("AdmiralMarkets-Demo", "https://demo-webtrader.admiralmarkets.com", "MT5")
        ),
        "IG Markets" to listOf(
            ServerInfo("IG-Live", "https://webtrader.ig.com", "MT5"),
            ServerInfo("IG-Demo", "https://demo-webtrader.ig.com", "MT5")
        ),
        "FBS" to listOf(
            ServerInfo("FBS-Real", "https://webtrader.fbs.com", "MT5"),
            ServerInfo("FBS-Demo", "https://demo-webtrader.fbs.com", "MT5")
        ),
        "Thrive" to listOf(
            ServerInfo("TriveInternational-MT5Live-1", "https://sca-int.trive.com/webterminal5", "MT5")
        ),
        "Funding Pips" to listOf(
            ServerInfo("FundingPips2-SIM", "https://mt5.fundingpips.com/terminal", "MT5")
        )
    )

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_metatrader)

        credentialsManager = CredentialsManager(this)

        applyTheme()
        setupBackButton()
        setupBottomNavigation()
        setupConnectionMethod()
        setupPlatformSpinner()
        setupBrokerSpinner()
        setupPasswordToggle()
        setupSaveButton()
        setupTestButton()
        setupTestWebView()
        setupEditDetection()

        // Load saved credentials after all setup is complete
        loadSavedCredentials()
    }

    /**
     * Re-read on return, because the API details live on their own screen —
     * coming back from it must show the connection that was just saved rather
     * than the state this screen was left in.
     */
    override fun onResume() {
        super.onResume()
        if (::credentialsManager.isInitialized) renderConnectionMethod()
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Connection method (Web Terminal vs api2trade API)
    //
    //  This lives here rather than in Settings because this is the screen where
    //  a user goes to enter broker details, and the method decides *which*
    //  details they should be entering. Asking on one screen and collecting on
    //  another is how people end up typing a web-terminal login into a form
    //  that will never use it.
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Two ways to reach the broker:
     *  - Web Terminal: the built-in brokers, driven inside the app (the form below);
     *  - API (api2trade): any MT4/MT5 broker, through the student's own api2trade key.
     * Choosing API only sticks once a connection has been verified.
     */
    private fun setupConnectionMethod() {
        findViewById<CardView>(R.id.cardModeWebView)?.setOnClickListener {
            ExecutionModeManager(this).mode = ExecutionMode.WEBVIEW
            renderConnectionMethod()
            UiFeedback.info(this, "Trades will be placed through the web terminal.")
        }
        findViewById<CardView>(R.id.cardModeApi)?.setOnClickListener {
            if (com.mticon.mentorapp.api2trade.Api2TradeCredentialsStore(this).hasCredentials) {
                ExecutionModeManager(this).mode = ExecutionMode.API
                renderConnectionMethod()
                UiFeedback.info(this, "Trades will be placed through your api2trade connection.")
            } else {
                renderConnectionMethod(previewApi = true)
                startActivity(Intent(this, com.mticon.mentorapp.api2trade.ApiBrokerSetupActivity::class.java))
            }
        }
        findViewById<CardView>(R.id.cardApiDetails)?.setOnClickListener {
            startActivity(Intent(this, com.mticon.mentorapp.api2trade.ApiBrokerSetupActivity::class.java))
        }
        findViewById<View>(R.id.cardModeApi)?.visibility = View.VISIBLE
        renderConnectionMethod()
    }

    private fun renderConnectionMethod(previewApi: Boolean = false) {
        val apiSelected = previewApi || ExecutionModeManager(this).isApiMode
        val saved = com.mticon.mentorapp.api2trade.Api2TradeCredentialsStore(this).load()

        val c = ThemeHelper.colors(this)
        fun style(card: CardView?, title: TextView?, desc: TextView?, selected: Boolean) {
            card?.setCardBackgroundColor(
                if (selected) ThemeHelper.adjustColorAlpha(c.primary, 0.22f)
                else ThemeHelper.adjustColorAlpha(android.graphics.Color.WHITE, 0.06f)
            )
            (card as? com.google.android.material.card.MaterialCardView)?.apply {
                strokeColor = if (selected) c.primary else ThemeHelper.adjustColorAlpha(android.graphics.Color.WHITE, 0.12f)
                strokeWidth = (resources.displayMetrics.density * if (selected) 1.5f else 1f).toInt()
            }
            title?.setTextColor(if (selected) ThemeHelper.lightenColor(c.primary, 0.35f) else android.graphics.Color.WHITE)
            desc?.setTextColor(ThemeHelper.adjustColorAlpha(android.graphics.Color.WHITE, if (selected) 0.85f else 0.6f))
        }
        style(findViewById(R.id.cardModeWebView), findViewById(R.id.tvModeWebViewTitle), findViewById(R.id.tvModeWebViewDesc), !apiSelected)
        style(findViewById(R.id.cardModeApi), findViewById(R.id.tvModeApiTitle), findViewById(R.id.tvModeApiDesc), apiSelected)

        findViewById<TextView>(R.id.tvConnectionMethodCaption)?.text = if (apiSelected) {
            "Orders go straight to your broker's server through api2trade. Works with any MT4/MT5 broker."
        } else {
            "Orders are placed by driving the MT4/MT5 web terminal inside the app."
        }
        findViewById<View>(R.id.layoutWebViewForm)?.visibility = if (apiSelected) View.GONE else View.VISIBLE
        findViewById<CardView>(R.id.cardApiDetails)?.visibility = if (apiSelected) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.tvApiDetailsTitle)?.text =
            if (saved == null) "Connect your api2trade account" else "Manage api2trade connection"
        findViewById<TextView>(R.id.tvApiDetailsSummary)?.text =
            if (saved == null) "Account ID + your api2trade API key, or connect your MT login"
            else "${saved.platformLabel} · account ${saved.maskedAccount}"
    }

    private fun applyTheme() {
        val rootView = findViewById<View>(R.id.metatraderRoot)
        ThemeHelper.applyThemeToActivity(this, rootView)

        val topBar = findViewById<View>(R.id.topBar)
        ThemeHelper.applyThemeToBottomNav(this, topBar)

        // Apply theme to top bar title
        findViewById<TextView>(R.id.tvTopBarTitle)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }

        // Icon card and labels
        findViewById<CardView>(R.id.iconCard)?.let { card ->
            ThemeHelper.applyThemeToButton(this, card)
        }
        findViewById<TextView>(R.id.tvSubtitle)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        // The connection-method header and caption follow the other section
        // labels; without this they keep their light-theme grey and disappear
        // on a dark palette.
        findViewById<TextView>(R.id.tvConnectionMethodLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }
        findViewById<TextView>(R.id.tvConnectionMethodCaption)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        findViewById<TextView>(R.id.tvPlatformLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }
        findViewById<TextView>(R.id.tvBrokerLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }
        findViewById<TextView>(R.id.tvServerLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }
        findViewById<TextView>(R.id.tvServerNameLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        findViewById<TextView>(R.id.tvLoginLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        findViewById<TextView>(R.id.tvPasswordLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }

        // Cards
        findViewById<CardView>(R.id.platformCard)?.let { card ->
            ThemeHelper.applyThemeToCard(this, card, isPrimary = false)
        }
        findViewById<CardView>(R.id.brokerCard)?.let { card ->
            ThemeHelper.applyThemeToCard(this, card, isPrimary = false)
        }
        findViewById<CardView>(R.id.serverCard)?.let { card ->
            ThemeHelper.applyThemeToCard(this, card, isPrimary = false)
        }
        findViewById<CardView>(R.id.serverNameCard)?.let { card ->
            card.setCardBackgroundColor(ThemeHelper.getThemeColor(this, "card_background"))
        }
        findViewById<CardView>(R.id.loginCard)?.let { card ->
            card.setCardBackgroundColor(ThemeHelper.getThemeColor(this, "card_background"))
        }
        findViewById<CardView>(R.id.passwordCard)?.let { card ->
            card.setCardBackgroundColor(ThemeHelper.getThemeColor(this, "card_background"))
        }

        // Buttons
        findViewById<CardView>(R.id.btnSaveConnection)?.let { card ->
            ThemeHelper.applyThemeToButton(this, card)
            val linearLayout = card.getChildAt(0) as? android.widget.LinearLayout
            linearLayout?.let { layout ->
                val textView = layout.getChildAt(1) as? TextView
                val imageView = layout.getChildAt(0) as? ImageView

                val theme = ThemeHelper.getSavedTheme(this)
                val primaryColor = android.graphics.Color.parseColor(theme.primaryColor)
                val brightness = (android.graphics.Color.red(primaryColor) * 299 +
                        android.graphics.Color.green(primaryColor) * 587 +
                        android.graphics.Color.blue(primaryColor) * 114) / 1000
                val textColor = if (brightness > 128) android.graphics.Color.BLACK else android.graphics.Color.WHITE

                textView?.setTextColor(textColor)
                imageView?.setColorFilter(textColor)
            }
        }

        findViewById<CardView>(R.id.btnTestConnection)?.let { card ->
            val primaryColor = ThemeHelper.getThemeColor(this, "primary")
            val drawable = android.graphics.drawable.GradientDrawable()
            drawable.setColor(android.graphics.Color.TRANSPARENT)
            drawable.setStroke(4, primaryColor)
            drawable.cornerRadius = 88f
            card.background = drawable
            card.setCardBackgroundColor(android.graphics.Color.TRANSPARENT)
            card.cardElevation = 0f

            val linearLayout = card.getChildAt(0) as? android.widget.LinearLayout
            linearLayout?.let { layout ->
                val textView = layout.getChildAt(1) as? TextView
                val imageView = layout.getChildAt(0) as? ImageView
                textView?.setTextColor(primaryColor)
                imageView?.setColorFilter(primaryColor)
            }
        }

        findViewById<ImageView>(R.id.btnTogglePassword)?.let { iv ->
            iv.setColorFilter(ThemeHelper.getThemeColor(this, "text_secondary"))
        }
    }

    private fun setupBackButton() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }
    }

    private fun setupBottomNavigation() {
        bottomNavigationView = findViewById(R.id.bottom_navigation)
        bottomNavigationView?.selectedItemId = R.id.nav_metatrader

        bottomNavigationView?.let { navView ->
            ThemeHelper.applyThemeToBottomNav(this, navView)
        }

        bottomNavigationView?.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    finish()
                    true
                }
                R.id.nav_metatrader -> {
                    true
                }
                R.id.nav_profile -> {
                    try {
                        startActivity(Intent(this, ProfileActivity::class.java))
                        finish()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error opening profile", e)
                        Toast.makeText(this, "Profile not available", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                R.id.nav_help -> {
                    try {
                        startActivity(Intent(this, HelpActivity::class.java))
                        finish()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error opening help", e)
                        Toast.makeText(this, "Help not available", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun setupPlatformSpinner() {
        val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)

        val platformAdapter = ArrayAdapter(this, R.layout.spinner_item, platforms)
        platformAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        spinnerPlatform.adapter = platformAdapter

        // Default MT5
        spinnerPlatform.setSelection(1)
        selectedPlatform = "MT5"

        spinnerPlatform.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!isLoadingCredentials) {
                    selectedPlatform = platforms[position]
                    Log.d(TAG, "Platform selected: $selectedPlatform")
                    userHasEditedCredentials = true
                    togglePlatformUI(selectedPlatform)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                selectedPlatform = "MT5"
            }
        }
    }

    private fun togglePlatformUI(platform: String) {
        val tvBrokerLabel = findViewById<TextView>(R.id.tvBrokerLabel)
        val brokerCard = findViewById<CardView>(R.id.brokerCard)
        val tvServerLabel = findViewById<TextView>(R.id.tvServerLabel)
        val serverCard = findViewById<CardView>(R.id.serverCard)
        val tvServerNameLabel = findViewById<TextView>(R.id.tvServerNameLabel)
        val serverNameCard = findViewById<CardView>(R.id.serverNameCard)

        if (platform == "MT4") {
            tvBrokerLabel.visibility = View.GONE
            brokerCard.visibility = View.GONE
            tvServerLabel.visibility = View.GONE
            serverCard.visibility = View.GONE
            tvServerNameLabel.visibility = View.VISIBLE
            serverNameCard.visibility = View.VISIBLE
            selectedServerUrl = MT4_MOBILE_URL
            Log.d(TAG, "Switched to MT4 mode, URL: $MT4_MOBILE_URL")
        } else {
            tvBrokerLabel.visibility = View.VISIBLE
            brokerCard.visibility = View.VISIBLE
            tvServerLabel.visibility = View.VISIBLE
            serverCard.visibility = View.VISIBLE
            tvServerNameLabel.visibility = View.GONE
            serverNameCard.visibility = View.GONE
            updateBrokerSpinnerForPlatform()
            Log.d(TAG, "Switched to MT5 mode")
        }
    }

    private fun updateBrokerSpinnerForPlatform() {
        val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
        val currentBroker = spinnerBroker.selectedItem?.toString()

        val brokers = brokerServers.keys.toList()

        val brokerAdapter = ArrayAdapter(this, R.layout.spinner_item, brokers)
        brokerAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        spinnerBroker.adapter = brokerAdapter

        val newPosition = if (currentBroker != null && currentBroker in brokers) {
            brokers.indexOf(currentBroker)
        } else {
            0
        }

        spinnerBroker.setSelection(newPosition)
        Log.d(TAG, "Updated broker list for MT5: ${brokers.size} brokers")
    }

    private fun setupBrokerSpinner() {
        val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
        val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)

        val brokers = brokerServers.keys.toList()
        val brokerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, brokers)
        brokerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerBroker.adapter = brokerAdapter

        spinnerBroker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedBroker = parent?.getItemAtPosition(position)?.toString() ?: return

                if (selectedPlatform == "MT4") {
                    selectedServerUrl = MT4_MOBILE_URL
                    Log.d(TAG, "MT4 Broker change, URL: $selectedServerUrl")
                } else {
                    val servers = brokerServers[selectedBroker] ?: emptyList()
                    val serverNames = servers.map { it.name }

                    val serverAdapter = ArrayAdapter(
                        this@MetaTraderActivity,
                        R.layout.spinner_item,
                        serverNames
                    )
                    serverAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
                    spinnerServer.adapter = serverAdapter

                    if (servers.isNotEmpty() && !isLoadingCredentials) {
                        selectedServerUrl = servers[0].url
                        userHasEditedCredentials = true
                        Log.d(TAG, "MT5 Broker: $selectedBroker, URL: $selectedServerUrl")
                    }
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                if (selectedPlatform != "MT4") {
                    selectedServerUrl = ""
                }
            }
        }

        spinnerServer.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (selectedPlatform == "MT5") {
                    val selectedBroker = spinnerBroker.selectedItem?.toString() ?: return
                    val servers = brokerServers[selectedBroker] ?: emptyList()
                    val serverName = parent?.getItemAtPosition(position) as? String ?: return

                    val server = servers.find { it.name == serverName }
                    if (server != null) {
                        selectedServerUrl = server.url
                        if (!isLoadingCredentials) {
                            userHasEditedCredentials = true
                            Log.d(TAG, "Server selected: ${server.name}, URL: $selectedServerUrl")
                        }
                    }
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupPasswordToggle() {
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val btnToggle = findViewById<ImageView>(R.id.btnTogglePassword)

        btnToggle.setOnClickListener {
            isPasswordVisible = !isPasswordVisible

            if (isPasswordVisible) {
                etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                btnToggle.setColorFilter(resources.getColor(android.R.color.white, null))
            } else {
                etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                btnToggle.setColorFilter(resources.getColor(android.R.color.darker_gray, null))
            }

            etPassword.setSelection(etPassword.text.length)
        }
    }

    private fun setupEditDetection() {
        val etLoginId = findViewById<EditText>(R.id.etLoginId)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val etServerName = findViewById<EditText>(R.id.etServerName)

        val textWatcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!isLoadingCredentials) {
                    userHasEditedCredentials = true
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        }

        etLoginId.addTextChangedListener(textWatcher)
        etPassword.addTextChangedListener(textWatcher)
        etServerName.addTextChangedListener(textWatcher)
    }

    private fun setupSaveButton() {
        findViewById<CardView>(R.id.btnSaveConnection).setOnClickListener { view ->
            if (validateInputs()) {
                saveConnection()
                animateButtonClick(view)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun setupTestButton() {
        findViewById<CardView>(R.id.btnTestConnection).setOnClickListener { view ->
            if (validateInputs()) {
                testConnection()
                animateButtonClick(view)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupTestWebView() {
        testWebView = findViewById<WebView>(R.id.testWebView)
        testWebView?.let { webView ->
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                databaseEnabled = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

                // 🔥 CRITICAL: Prevent credential caching
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    @Suppress("DEPRECATION")
                    saveFormData = false
                }
                savePassword = false

                // 🔥 Force reload from network, never use cache
                cacheMode = WebSettings.LOAD_NO_CACHE

                Log.d(TAG, "TestWebView configured with NO_CACHE mode")
            }
            WebView.setWebContentsDebuggingEnabled(true)
        }

        // 🔥 Clear cookies at startup
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            android.webkit.CookieManager.getInstance().apply {
                removeAllCookies(null)
                removeSessionCookies(null)
                flush()
            }
        }
        Log.d(TAG, "TestWebView setup complete with aggressive anti-caching")
    }

    private fun configureWebViewForPlatform(platform: String) {
        testWebView?.settings?.apply {
            if (platform == "MT4") {
                userAgentString = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
                Log.d(TAG, "WebView configured for MT4 (macOS Chrome)")
            } else {
                userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36"
                Log.d(TAG, "WebView configured for MT5 (Desktop)")
            }
        }
    }

    private fun validateInputs(): Boolean {
        val etLoginId = findViewById<EditText>(R.id.etLoginId)
        val etPassword = findViewById<EditText>(R.id.etPassword)

        val loginId = etLoginId.text.toString().trim()
        val password = etPassword.text.toString().trim()

        if (loginId.isEmpty()) {
            Toast.makeText(this, "Please enter your Login ID", Toast.LENGTH_SHORT).show()
            etLoginId.requestFocus()
            return false
        }

        if (password.isEmpty()) {
            Toast.makeText(this, "Please enter your Password", Toast.LENGTH_SHORT).show()
            etPassword.requestFocus()
            return false
        }

        if (selectedPlatform == "MT4") {
            val etServerName = findViewById<EditText>(R.id.etServerName)
            val serverName = etServerName.text.toString().trim()

            if (serverName.isEmpty()) {
                Toast.makeText(this, "Please enter your Server Name", Toast.LENGTH_SHORT).show()
                etServerName.requestFocus()
                return false
            }

            selectedServerUrl = MT4_MOBILE_URL
        } else {
            if (selectedServerUrl.isEmpty()) {
                Toast.makeText(this, "Please select a valid broker and server", Toast.LENGTH_SHORT).show()
                return false
            }
        }

        return true
    }

    private fun saveConnection() {
        val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
        val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
        val etLoginId = findViewById<EditText>(R.id.etLoginId)
        val etPassword = findViewById<EditText>(R.id.etPassword)

        val platform = spinnerPlatform.selectedItem?.toString() ?: "MT5"
        val broker = if (platform == "MT4") "MT4" else spinnerBroker.selectedItem?.toString() ?: ""
        val loginId = etLoginId.text.toString().trim()
        val password = etPassword.text.toString().trim()

        val server: String
        val serverUrl: String

        if (platform == "MT4") {
            val etServerName = findViewById<EditText>(R.id.etServerName)
            server = etServerName.text.toString().trim()
            serverUrl = selectedServerUrl
        } else {
            val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)
            server = spinnerServer.selectedItem?.toString() ?: ""
            serverUrl = selectedServerUrl
        }

        Log.d(TAG, "========== SAVING NEW CREDENTIALS ==========")
        Log.d(TAG, "Platform: $platform | Broker: $broker | Server: $server")
        Log.d(TAG, "URL: $serverUrl | LoginID: '$loginId'")

        val prefs = getSharedPreferences("MetaTraderConnection", MODE_PRIVATE)

        // STEP 1: Clear EVERYTHING
        Log.d(TAG, "Step 1: Clearing ALL old credentials...")
        credentialsManager.clearPlatformCredentials("MT4")
        credentialsManager.clearPlatformCredentials("MT5")
        prefs.edit().clear().commit()
        Thread.sleep(100)

        // STEP 2: Save to CredentialsManager
        Log.d(TAG, "Step 2: Saving to CredentialsManager...")
        val displayServerName = if (platform == "MT4") server else "$broker - $server"
        val credentialId = credentialsManager.saveCredentials(
            platform,
            serverUrl,
            loginId,
            password,
            "",
            displayServerName
        )
        Log.d(TAG, "✅ Saved with ID: $credentialId")

        // STEP 3: Save to SharedPreferences
        Log.d(TAG, "Step 3: Saving to SharedPreferences...")
        prefs.edit().apply {
            putString("platform", platform)
            putString("broker", broker)
            putString("server", server)
            putString("serverUrl", serverUrl)
            putString("loginId", loginId)
            putString("password", password)
            putString("credentialId", credentialId)
            putLong("savedAt", System.currentTimeMillis())
            commit()
        }

        // STEP 4: Verify
        Thread.sleep(50)
        val verifyLoginId = prefs.getString("loginId", "NOT_FOUND")
        val credManagerCreds = credentialsManager.getAllCredentials()

        Log.d(TAG, "========== VERIFICATION ==========")
        Log.d(TAG, "SharedPreferences - LoginID: $verifyLoginId")
        Log.d(TAG, "CredentialsManager - Total: ${credManagerCreds.size}")
        credManagerCreds.forEach { cred ->
            Log.d(TAG, "  - ${cred.platformType}: ${cred.accountId} (${cred.serverName})")
        }

        if (verifyLoginId == loginId && credManagerCreds.any { it.accountId == loginId }) {
            Log.d(TAG, "✅✅ BOTH STORES VERIFIED!")
        } else {
            Log.e(TAG, "⚠️⚠️ VERIFICATION FAILED!")
        }

        showConnectionStatus(true, "Connection details saved successfully!")

        val displayMessage = if (platform == "MT4") {
            "✓ MT4 saved!\nServer: $server\nLogin: $loginId"
        } else {
            "✓ MT5 saved!\nBroker: $broker\nServer: $server\nLogin: $loginId"
        }

        Toast.makeText(this, displayMessage, Toast.LENGTH_LONG).show()
        Log.d(TAG, "========== SAVE COMPLETE ==========")
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun testConnection() {
        if (testingConnection) {
            Toast.makeText(this, "Test already in progress. Please wait...", Toast.LENGTH_SHORT).show()
            return
        }

        val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
        val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
        val etLoginId = findViewById<EditText>(R.id.etLoginId)
        val etPassword = findViewById<EditText>(R.id.etPassword)

        Log.d(TAG, "═══════════════════════════════════════════════════")
        Log.d(TAG, "🔍 TEST CONNECTION BUTTON PRESSED")
        Log.d(TAG, "═══════════════════════════════════════════════════")

        val platform = spinnerPlatform.selectedItem?.toString() ?: "MT5"
        val broker = if (platform == "MT4") "MT4" else spinnerBroker.selectedItem?.toString() ?: ""
        val loginIdRaw = etLoginId.text.toString()
        val passwordRaw = etPassword.text.toString()

        Log.d(TAG, "📋 FORM VALUES (RAW):")
        Log.d(TAG, "  Platform: '$platform'")
        Log.d(TAG, "  Broker: '$broker'")
        Log.d(TAG, "  LoginID raw: '$loginIdRaw' (length: ${loginIdRaw.length})")
        Log.d(TAG, "  Password raw: '${passwordRaw.take(3)}***' (length: ${passwordRaw.length})")

        val loginId = loginIdRaw.trim()
        val password = passwordRaw.trim()

        Log.d(TAG, "📋 FORM VALUES (TRIMMED):")
        Log.d(TAG, "  LoginID: '$loginId' (length: ${loginId.length})")
        Log.d(TAG, "  Password: '${password.take(3)}***' (length: ${password.length})")

        val server: String
        val serverUrl: String

        if (platform == "MT4") {
            val etServerName = findViewById<EditText>(R.id.etServerName)
            server = etServerName.text.toString().trim()
            serverUrl = selectedServerUrl
            Log.d(TAG, "🖥️  MT4 SERVER: '$server', URL: '$serverUrl'")
        } else {
            val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)
            server = spinnerServer.selectedItem?.toString() ?: ""
            serverUrl = selectedServerUrl
            Log.d(TAG, "🖥️  MT5 SERVER: '$server', URL: '$serverUrl'")
        }

        val displayInfo = if (platform == "MT4") server else "$broker - $server"

        val testCredentials = TradingCredentials(
            credentialId = "test",
            platformType = platform,
            server = serverUrl,
            accountId = loginId,
            password = password,
            serverName = displayInfo
        )

        Log.d(TAG, "🎫 CREDENTIALS OBJECT:")
        Log.d(TAG, "  accountId: '${testCredentials.accountId}' ⬅️ CRITICAL")
        Log.d(TAG, "  password: '${testCredentials.password.take(3)}***'")
        Log.d(TAG, "  server: '${testCredentials.server}'")

        Log.d(TAG, "📊 COMPARISON:")
        val allSavedCreds = credentialsManager.getAllCredentials()
        Log.d(TAG, "  Saved credentials: ${allSavedCreds.size}")
        allSavedCreds.forEachIndexed { index, cred ->
            Log.d(TAG, "  [$index] ${cred.platformType}: ${cred.accountId}")
            if (cred.accountId == loginId) Log.d(TAG, "    ✅ MATCHES")
        }

        val prefs = getSharedPreferences("MetaTraderConnection", MODE_PRIVATE)
        val prefsLoginId = prefs.getString("loginId", "NOT_FOUND")
        Log.d(TAG, "  SharedPreferences LoginID: '$prefsLoginId'")

        testingConnection = true

        // 🔥 DOUBLE NUCLEAR CLEANUP
        Log.d(TAG, "☢️  FIRST cleanup pass...")
        cleanupTestWebView()

        handler.postDelayed({
            Log.d(TAG, "☢️  SECOND cleanup pass...")
            cleanupTestWebView()

            handler.postDelayed({
                testWebView?.visibility = View.VISIBLE
                Log.d(TAG, "👁️  WebView VISIBLE after double cleanup")

                showConnectionStatus(true, "Testing login to $displayInfo...")

                Log.d(TAG, "═══════════════════════════════════════════════════")
                Log.d(TAG, "🚀 STARTING TEST")
                Log.d(TAG, "🎯 FINAL CREDENTIALS:")
                Log.d(TAG, "  AccountId: ${testCredentials.accountId} ⬅️⬅️⬅️")
                Log.d(TAG, "  Platform: ${testCredentials.platformType}")
                Log.d(TAG, "═══════════════════════════════════════════════════")

                testWebView?.let { webView ->
                    try {
                        configureWebViewForPlatform(platform)

                        Log.d(TAG, "🌐 Creating WebViewTrader...")
                        webViewTrader = WebViewTrader(webView, testCredentials, this)
                        Log.d(TAG, "✅ WebViewTrader created")

                        Log.d(TAG, "📡 Loading terminal...")
                        webViewTrader?.loadTradingTerminal()
                        Log.d(TAG, "✅ Terminal loading")

                        handler.postDelayed({
                            if (testingConnection) {
                                Log.e(TAG, "⏱️  TIMEOUT")
                                testingConnection = false
                                testWebView?.visibility = View.GONE
                                cleanupTestWebView()
                                showConnectionStatus(false, "Test timed out")

                                AlertDialog.Builder(this)
                                    .setTitle("Test Timed Out")
                                    .setMessage("Login test took too long. Check your connection.")
                                    .setPositiveButton("OK", null)
                                    .show()
                            }
                        }, TEST_TIMEOUT_MS)

                    } catch (e: Exception) {
                        testingConnection = false
                        testWebView?.visibility = View.GONE
                        Log.e(TAG, "❌ Test init error: ${e.message}", e)
                        showConnectionStatus(false, "Test failed: ${e.message}")
                        cleanupTestWebView()
                    }
                } ?: run {
                    testingConnection = false
                    Log.e(TAG, "❌ WebView unavailable")
                    showConnectionStatus(false, "WebView unavailable")
                }
            }, 200)
        }, 200)
    }

    override fun onLoginSuccess() {
        if (!testingConnection) {
            Log.d(TAG, "Login callback but test completed - IGNORING")
            return
        }

        handler.post {
            testingConnection = false
            handler.postDelayed({ testWebView?.visibility = View.GONE }, 2000)

            val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
            val platform = spinnerPlatform.selectedItem?.toString() ?: "MT5"
            val displayInfo = if (platform == "MT4") {
                findViewById<EditText>(R.id.etServerName).text.toString().trim()
            } else {
                val broker = findViewById<Spinner>(R.id.spinnerBroker).selectedItem?.toString() ?: ""
                val server = findViewById<Spinner>(R.id.spinnerServer).selectedItem?.toString() ?: ""
                "$broker - $server"
            }

            Log.d(TAG, "========== LOGIN SUCCESS ==========")
            Log.d(TAG, "Platform: $platform, Info: $displayInfo")
            showConnectionStatus(true, "✓ Login successful!")

            Toast.makeText(this, "✓ Login successful!\n$displayInfo", Toast.LENGTH_LONG).show()

            handler.postDelayed({ cleanupTestWebView() }, 3000)
        }
    }

    override fun onLoginFailure(errorMessage: String) {
        if (!testingConnection) {
            Log.d(TAG, "Login failure but test completed - IGNORING")
            return
        }

        handler.post {
            testingConnection = false
            testWebView?.visibility = View.GONE

            val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
            val platform = spinnerPlatform.selectedItem?.toString() ?: "MT5"
            val displayInfo = if (platform == "MT4") {
                findViewById<EditText>(R.id.etServerName).text.toString().trim()
            } else {
                val broker = findViewById<Spinner>(R.id.spinnerBroker).selectedItem?.toString() ?: ""
                val server = findViewById<Spinner>(R.id.spinnerServer).selectedItem?.toString() ?: ""
                "$broker - $server"
            }

            Log.e(TAG, "========== LOGIN FAILED ==========")
            Log.e(TAG, "Platform: $platform, Error: $errorMessage")
            showConnectionStatus(false, "✗ Login failed")

            AlertDialog.Builder(this)
                .setTitle("Login Failed")
                .setMessage("Could not log in to $displayInfo\n\nError: $errorMessage\n\nVerify:\n• Account ID\n• Password\n• Server\n• Account is active")
                .setPositiveButton("OK", null)
                .show()

            handler.postDelayed({ cleanupTestWebView() }, 1000)
        }
    }

    override fun onTradeSuccess(message: String) {
        Log.d(TAG, "Trade success (ignored): $message")
    }

    override fun onTradeFailure(errorMessage: String) {
        Log.d(TAG, "Trade failure (ignored): $errorMessage")
    }

    private fun cleanupTestWebView() {
        try {
            Log.d(TAG, "☢️  STARTING NUCLEAR CLEANUP...")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) webViewTrader?.dispose()
            webViewTrader = null
            Log.d(TAG, "  ✓ Trader destroyed")

            testWebView?.let { webView ->
                // 1. Stop loading
                webView.stopLoading()
                Log.d(TAG, "  ✓ Stopped loading")

                // 2. Clear ALL cache
                webView.clearCache(true)
                webView.clearFormData()
                webView.clearHistory()
                webView.clearSslPreferences()
                webView.clearMatches()
                Log.d(TAG, "  ✓ Cache cleared")

                // 3. CRITICAL: Clear cookies
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    android.webkit.CookieManager.getInstance().apply {
                        removeAllCookies { Log.d(TAG, "  ✓ Cookies: $it") }
                        removeSessionCookies { Log.d(TAG, "  ✓ Sessions: $it") }
                        flush()
                    }
                } else {
                    @Suppress("DEPRECATION")
                    android.webkit.CookieManager.getInstance().removeAllCookie()
                    @Suppress("DEPRECATION")
                    android.webkit.CookieManager.getInstance().removeSessionCookie()
                }
                Log.d(TAG, "  ✓ Cookies cleared")

                // 4. Clear WebStorage
                android.webkit.WebStorage.getInstance().deleteAllData()
                Log.d(TAG, "  ✓ WebStorage cleared")

                // 5. Clear databases
                try {
                    databaseList()?.forEach { dbName ->
                        if (dbName.contains("webview", ignoreCase = true)) {
                            deleteDatabase(dbName)
                            Log.d(TAG, "  ✓ DB deleted: $dbName")
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "  DB cleanup: ${e.message}")
                }

                // 6. Reset settings
                webView.settings.apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        @Suppress("DEPRECATION")
                        saveFormData = false
                    }
                    savePassword = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    Log.d(TAG, "  ✓ Settings reset")
                }

                // 7. Load blank
                webView.loadUrl("about:blank")
                Log.d(TAG, "  ✓ Blank loaded")

                // 8. GC
                Thread.sleep(100)
                System.gc()
                Log.d(TAG, "  ✓ GC forced")

                // 9. Hide
                webView.visibility = View.GONE
                Log.d(TAG, "  ✓ Hidden")

                Log.d(TAG, "☢️  ✅ CLEANUP COMPLETE")
            }
        } catch (e: Exception) {
            Log.e(TAG, "☢️  Cleanup error: ${e.message}", e)
        }
    }

    private fun showConnectionStatus(success: Boolean, message: String) {
        val statusCard = findViewById<CardView>(R.id.statusCard)
        val tvStatus = findViewById<TextView>(R.id.tvConnectionStatus)

        statusCard.visibility = View.VISIBLE
        tvStatus.text = message

        if (success) {
            statusCard.setCardBackgroundColor(resources.getColor(android.R.color.holo_green_dark, null))
            tvStatus.setTextColor(resources.getColor(android.R.color.white, null))
        } else {
            statusCard.setCardBackgroundColor(resources.getColor(android.R.color.holo_red_dark, null))
            tvStatus.setTextColor(resources.getColor(android.R.color.white, null))
        }

        statusCard.alpha = 0f
        statusCard.translationY = -50f
        statusCard.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(300)
            .start()

        if (!message.contains("Testing")) {
            statusCard.postDelayed({
                statusCard.animate()
                    .alpha(0f)
                    .translationY(-50f)
                    .setDuration(300)
                    .withEndAction { statusCard.visibility = View.GONE }
                    .start()
            }, 5000)
        }
    }

    private fun loadSavedCredentials() {
        if (userHasEditedCredentials) {
            Log.d(TAG, "❌ SKIP auto-load - user edited")
            return
        }

        val prefs = getSharedPreferences("MetaTraderConnection", MODE_PRIVATE)
        val savedPlatform = prefs.getString("platform", null)
        val savedBroker = prefs.getString("broker", null)
        val savedServer = prefs.getString("server", null)
        val savedServerUrl = prefs.getString("serverUrl", null)
        val savedLoginId = prefs.getString("loginId", null)
        val savedPassword = prefs.getString("password", null)

        Log.d(TAG, "========== LOADING SAVED CREDENTIALS ==========")
        Log.d(TAG, "Platform: $savedPlatform")
        Log.d(TAG, "LoginID: $savedLoginId")

        if (savedPlatform == null || savedServer == null || savedServerUrl == null) {
            Log.d(TAG, "❌ No complete credentials")
            userHasEditedCredentials = true
            return
        }

        Log.d(TAG, "✅ Loading credentials")
        isLoadingCredentials = true

        try {
            val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
            val platformPosition = platforms.indexOf(savedPlatform)
            if (platformPosition >= 0) {
                spinnerPlatform.setSelection(platformPosition)
                selectedPlatform = savedPlatform
            }

            spinnerPlatform.post {
                togglePlatformUI(savedPlatform)

                if (savedPlatform == "MT4") {
                    selectedServerUrl = MT4_MOBILE_URL
                    findViewById<EditText>(R.id.etServerName).setText(savedServer)
                    savedLoginId?.let { findViewById<EditText>(R.id.etLoginId).setText(it) }
                    savedPassword?.let { findViewById<EditText>(R.id.etPassword).setText(it) }
                    isLoadingCredentials = false
                    userHasEditedCredentials = true
                    Log.d(TAG, "MT4 loaded")
                } else {
                    val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
                    val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)
                    val brokers = brokerServers.keys.toList()
                    val brokerPosition = brokers.indexOf(savedBroker)

                    if (brokerPosition < 0) {
                        isLoadingCredentials = false
                        userHasEditedCredentials = true
                        return@post
                    }

                    spinnerBroker.setSelection(brokerPosition)

                    spinnerBroker.post {
                        spinnerServer.post {
                            try {
                                val servers = brokerServers[savedBroker] ?: emptyList()
                                val serverNames = servers.map { it.name }
                                val serverPosition = serverNames.indexOf(savedServer)

                                if (serverPosition < 0) {
                                    isLoadingCredentials = false
                                    userHasEditedCredentials = true
                                    return@post
                                }

                                spinnerServer.setSelection(serverPosition)
                                selectedServerUrl = savedServerUrl

                                savedLoginId?.let { findViewById<EditText>(R.id.etLoginId).setText(it) }
                                savedPassword?.let { findViewById<EditText>(R.id.etPassword).setText(it) }

                                Log.d(TAG, "MT5 loaded")

                            } finally {
                                Handler(Looper.getMainLooper()).postDelayed({
                                    isLoadingCredentials = false
                                    userHasEditedCredentials = true
                                }, 200)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Load error: ${e.message}", e)
            isLoadingCredentials = false
            userHasEditedCredentials = true
        }
    }

    private fun animateButtonClick(view: View) {
        view.animate()
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(100)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(100)
                    .start()
            }
            .start()
    }

    override fun onDestroy() {
        super.onDestroy()
        testingConnection = false
        cleanupTestWebView()
        testWebView = null
        handler.removeCallbacksAndMessages(null)
        Log.d(TAG, "Activity destroyed")
    }
}
/*package com.mticon.mentorapp

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.*
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.TradingCredentials
import com.mticon.mentorapp.utils.WebViewTrader
import com.mticon.mentorapp.utils.WebViewTraderCallback

class MetaTraderActivity : AppCompatActivity(), WebViewTraderCallback {

    private var isPasswordVisible = false
    private lateinit var credentialsManager: CredentialsManager
    private var selectedServerUrl = ""
    private var selectedPlatform = "MT5"
    private var testWebView: WebView? = null
    private var webViewTrader: WebViewTrader? = null
    private val handler = Handler(Looper.getMainLooper())
    private var testingConnection = false
    private val TEST_TIMEOUT_MS = 80000L // 80s timeout

    private var bottomNavigationView: BottomNavigationView? = null

    // Flag to prevent spinner callbacks from overwriting values during loading
    private var isLoadingCredentials = false

    // Flag to prevent auto-loading old credentials when user is actively editing
    private var userHasEditedCredentials = false

    private data class ServerInfo(
        val name: String,
        val url: String,
        val platformType: String
    )

    // Platform options
    private val platforms = listOf("MT4", "MT5")

    // MT4 Mobile Web Terminal URL (works with mobile user-agent)
    private val MT4_MOBILE_URL = "https://trade.mql5.com/trade"

    // MT4 Broker list (not used; MT4 broker UI is hidden)
    private val mt4Brokers = listOf(
        "Exness",
        "XMGlobal",
        "IC Markets",
        "FXTM",
        "Pepperstone",
        "FBS",
        "Admiral Markets",
        "HFM",
        "Other",
        ""
    )

    // MT5 Broker Servers (FULL LIST as provided)
    private val brokerServers = mapOf(
        "MetaQuotes" to listOf(
            ServerInfo("MetaQuotes-Demo", "https://trade.metatrader5.com", "MT5")
        ),
        "Deriv" to listOf(
            ServerInfo("Deriv-Demo", "https://mt5-demo-web.deriv.com", "MT5"),
            ServerInfo("DerivSVG-Server", "https://mt5-real01-web-svg.deriv.com", "MT5"),
            ServerInfo("DerivSVG-Server-02", "https://mt5-real02-web-svg.deriv.com", "MT5"),
            ServerInfo("DerivSVG-Server-03", "https://mt5-real03-web-svg.deriv.com", "MT5"),
            ServerInfo("DerivBVI-Server", "https://mt5-real01-web-bvi.deriv.com", "MT5"),
            ServerInfo("DerivBVI-Server-02", "https://mt5-real02-web-bvi.deriv.com", "MT5"),
            ServerInfo("DerivBVI-Server-03", "https://mt5-real03-web-bvi.deriv.com", "MT5"),
            ServerInfo("DerivVU-Server", "https://mt5-real01-web-vu.deriv.com", "MT5"),
            ServerInfo("DerivVU-Server-02", "https://mt5-real02-web-vu.deriv.com", "MT5"),
            ServerInfo("DerivVU-Server-03", "https://mt5-real03-web-vu.deriv.com", "MT5")
        ),
        "XMGlobal" to listOf(
            ServerInfo("XMGlobal-MT5", "https://mt5-1.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 2", "https://mt5-2.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 4", "https://mt5-4.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 5", "https://mt5-5.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 6", "https://mt5-6.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 7", "https://mt5-7.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 8", "https://mt5-8.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 9", "https://mt5-9.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 10", "https://mt5-10.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 11", "https://mt5-11.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 12", "https://mt5-12.xm-bz.com", "MT5"),
            ServerInfo("XMGlobal-MT5 13", "https://mt5-13.xm-bz.com", "MT5")
        ),
        "Exness" to listOf(
            ServerInfo("Exness-MT5Real", "https://mt5real.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real2", "https://mt5real2.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real3", "https://mt5real3.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real4", "https://mt5real4.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real5", "https://mt5real5.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real6", "https://mt5real6.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real7", "https://mt5real7.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real8", "https://mt5real8.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real9", "https://mt5trial9.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real10", "https://mt5real10.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real11", "https://mt5real11.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real12", "https://mt5real12.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real13", "https://mt5real13.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real14", "https://mt5real14.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real15", "https://mt5real15.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real17", "https://mt5real17.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real18", "https://mt5real18.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real19", "https://mt5real19.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real20", "https://mt5real20.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real21", "https://mt5real21.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real22", "https://mt5real22.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real23", "https://mt5real23.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Real24", "https://mt5real24.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial", "https://mt5trial.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial2", "https://mt5trial2.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial3", "https://mt5trial3.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial4", "https://mt5trial4.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial5", "https://mt5trial5.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial6", "https://mt5trial6.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial7", "https://mt5trial7.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial8", "https://mt5trial8.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial9", "https://mt5trial9.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial10", "https://mt5trial10.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial11", "https://mt5trial11.exwebterm.com", "MT5"),
            ServerInfo("Exness-MT5Trial12", "https://mt5trial12.exwebterm.com", "MT5")
        ),
        "JustMarkets" to listOf(
            ServerInfo("JustMarkets-Demo", "https://demo.justmarkets.com", "MT5"),
            ServerInfo("JustMarkets-Live", "https://live.justmarkets.com", "MT5")
        ),
        "AccuMarkets" to listOf(
            ServerInfo("AccuMarkets-Live", "https://webterminal.accumarkets.co.za", "MT5")
        ),
        "ScopeMarkets" to listOf(
            ServerInfo("ScopeMarkets-Live", "https://webterminal.scopemarkets.co.za", "MT5")
        ),
        "RocketX" to listOf(
            ServerInfo("RocketX-Live", "https://tinyurl.com/3afehm7a", "MT5")
        ),
        "JP Markets" to listOf(
            ServerInfo("JPMarkets-Live", "https://web.jpmarkets.co.za", "MT5")
        ),
        "IC Markets" to listOf(
            ServerInfo("ICMarkets-Live01", "https://webtrader.icmarkets.com", "MT5"),
            ServerInfo("ICMarkets-Live02", "https://webtrader2.icmarkets.com", "MT5"),
            ServerInfo("ICMarkets-Demo", "https://demo-webtrader.icmarkets.com", "MT5")
        ),
        "FXTM" to listOf(
            ServerInfo("FXTM-ECN", "https://webtrader.forextime.com", "MT5"),
            ServerInfo("FXTM-Standard", "https://webtrader-standard.forextime.com", "MT5"),
            ServerInfo("FXTM-Demo", "https://demo-webtrader.forextime.com", "MT5")
        ),
        "Pepperstone" to listOf(
            ServerInfo("Pepperstone-Live", "https://webtrader.pepperstone.com", "MT5"),
            ServerInfo("Pepperstone-Live02", "https://webtrader2.pepperstone.com", "MT5"),
            ServerInfo("Pepperstone-Demo", "https://demo-webtrader.pepperstone.com", "MT5")
        ),
        "Admiral Markets" to listOf(
            ServerInfo("AdmiralMarkets-Live", "https://webtrader.admiralmarkets.com", "MT5"),
            ServerInfo("AdmiralMarkets-Demo", "https://demo-webtrader.admiralmarkets.com", "MT5")
        ),
        "IG Markets" to listOf(
            ServerInfo("IG-Live", "https://webtrader.ig.com", "MT5"),
            ServerInfo("IG-Demo", "https://demo-webtrader.ig.com", "MT5")
        ),
        "FBS" to listOf(
            ServerInfo("FBS-Real", "https://webtrader.fbs.com", "MT5"),
            ServerInfo("FBS-Demo", "https://demo-webtrader.fbs.com", "MT5")
        ),
        "Thrive" to listOf(
            ServerInfo("TriveInternational-MT5Live-1", "https://sca-int.trive.com/webterminal5", "MT5")
        ),
        "Funding Pips" to listOf(
            ServerInfo("FundingPips2-SIM", "https://mt5.fundingpips.com/terminal", "MT5")
        )
    )

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_metatrader)

        credentialsManager = CredentialsManager(this)

        applyTheme()
        setupBackButton()
        setupBottomNavigation()
        setupPlatformSpinner()
        setupBrokerSpinner()
        setupPasswordToggle()
        setupSaveButton()
        setupTestButton()
        setupTestWebView()
        setupEditDetection()  // Add detection for user edits

        // Load saved credentials after all setup is complete
        loadSavedCredentials()
    }

    private fun applyTheme() {
        val rootView = findViewById<View>(R.id.metatraderRoot)
        ThemeHelper.applyThemeToActivity(this, rootView)

        val topBar = findViewById<View>(R.id.topBar)
        ThemeHelper.applyThemeToBottomNav(this, topBar)

        // Apply theme to top bar title
        findViewById<TextView>(R.id.tvTopBarTitle)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }

        // Icon card and labels
        findViewById<CardView>(R.id.iconCard)?.let { card ->
            ThemeHelper.applyThemeToButton(this, card)
        }
        findViewById<TextView>(R.id.tvSubtitle)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        findViewById<TextView>(R.id.tvPlatformLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }
        findViewById<TextView>(R.id.tvBrokerLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }
        findViewById<TextView>(R.id.tvServerLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }
        findViewById<TextView>(R.id.tvServerNameLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        findViewById<TextView>(R.id.tvLoginLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        findViewById<TextView>(R.id.tvPasswordLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }

        // Cards
        findViewById<CardView>(R.id.platformCard)?.let { card ->
            ThemeHelper.applyThemeToCard(this, card, isPrimary = false)
        }
        findViewById<CardView>(R.id.brokerCard)?.let { card ->
            ThemeHelper.applyThemeToCard(this, card, isPrimary = false)
        }
        findViewById<CardView>(R.id.serverCard)?.let { card ->
            ThemeHelper.applyThemeToCard(this, card, isPrimary = false)
        }
        findViewById<CardView>(R.id.serverNameCard)?.let { card ->
            card.setCardBackgroundColor(ThemeHelper.getThemeColor(this, "card_background"))
        }
        findViewById<CardView>(R.id.loginCard)?.let { card ->
            card.setCardBackgroundColor(ThemeHelper.getThemeColor(this, "card_background"))
        }
        findViewById<CardView>(R.id.passwordCard)?.let { card ->
            card.setCardBackgroundColor(ThemeHelper.getThemeColor(this, "card_background"))
        }

        // Buttons
        findViewById<CardView>(R.id.btnSaveConnection)?.let { card ->
            ThemeHelper.applyThemeToButton(this, card)
            val linearLayout = card.getChildAt(0) as? android.widget.LinearLayout
            linearLayout?.let { layout ->
                val textView = layout.getChildAt(1) as? TextView
                val imageView = layout.getChildAt(0) as? ImageView

                val theme = ThemeHelper.getSavedTheme(this)
                val primaryColor = android.graphics.Color.parseColor(theme.primaryColor)
                val brightness = (android.graphics.Color.red(primaryColor) * 299 +
                        android.graphics.Color.green(primaryColor) * 587 +
                        android.graphics.Color.blue(primaryColor) * 114) / 1000
                val textColor = if (brightness > 128) android.graphics.Color.BLACK else android.graphics.Color.WHITE

                textView?.setTextColor(textColor)
                imageView?.setColorFilter(textColor)
            }
        }

        findViewById<CardView>(R.id.btnTestConnection)?.let { card ->
            val primaryColor = ThemeHelper.getThemeColor(this, "primary")
            val drawable = android.graphics.drawable.GradientDrawable()
            drawable.setColor(android.graphics.Color.TRANSPARENT)
            drawable.setStroke(4, primaryColor)
            drawable.cornerRadius = 88f
            card.background = drawable
            card.setCardBackgroundColor(android.graphics.Color.TRANSPARENT)
            card.cardElevation = 0f

            val linearLayout = card.getChildAt(0) as? android.widget.LinearLayout
            linearLayout?.let { layout ->
                val textView = layout.getChildAt(1) as? TextView
                val imageView = layout.getChildAt(0) as? ImageView
                textView?.setTextColor(primaryColor)
                imageView?.setColorFilter(primaryColor)
            }
        }

        findViewById<ImageView>(R.id.btnTogglePassword)?.let { iv ->
            iv.setColorFilter(ThemeHelper.getThemeColor(this, "text_secondary"))
        }
    }

    private fun setupBackButton() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }
    }

    private fun setupBottomNavigation() {
        bottomNavigationView = findViewById(R.id.bottom_navigation)
        bottomNavigationView?.selectedItemId = R.id.nav_metatrader

        bottomNavigationView?.let { navView ->
            ThemeHelper.applyThemeToBottomNav(this, navView)
        }

        bottomNavigationView?.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    finish()
                    true
                }
                R.id.nav_metatrader -> {
                    true
                }
                R.id.nav_profile -> {
                    try {
                        startActivity(Intent(this, ProfileActivity::class.java))
                        finish()
                    } catch (e: Exception) {
                        Log.e("MetaTraderActivity", "Error opening profile", e)
                        Toast.makeText(this, "Profile not available", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                R.id.nav_help -> {
                    try {
                        startActivity(Intent(this, HelpActivity::class.java))
                        finish()
                    } catch (e: Exception) {
                        Log.e("MetaTraderActivity", "Error opening help", e)
                        Toast.makeText(this, "Help not available", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun setupPlatformSpinner() {
        val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)

        val platformAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, platforms)
        platformAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerPlatform.adapter = platformAdapter

        // Default MT5
        spinnerPlatform.setSelection(1)
        selectedPlatform = "MT5"

        spinnerPlatform.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!isLoadingCredentials) {
                    selectedPlatform = platforms[position]
                    Log.d("MetaTraderActivity", "Platform selected: $selectedPlatform")
                    // Mark as edited when user manually changes platform
                    userHasEditedCredentials = true
                    togglePlatformUI(selectedPlatform)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                selectedPlatform = "MT5"
            }
        }
    }

    private fun togglePlatformUI(platform: String) {
        val tvBrokerLabel = findViewById<TextView>(R.id.tvBrokerLabel)
        val brokerCard = findViewById<CardView>(R.id.brokerCard)
        val tvServerLabel = findViewById<TextView>(R.id.tvServerLabel)
        val serverCard = findViewById<CardView>(R.id.serverCard)
        val tvServerNameLabel = findViewById<TextView>(R.id.tvServerNameLabel)
        val serverNameCard = findViewById<CardView>(R.id.serverNameCard)

        if (platform == "MT4") {
            // Hide broker/server dropdowns entirely for MT4
            tvBrokerLabel.visibility = View.GONE
            brokerCard.visibility = View.GONE

            tvServerLabel.visibility = View.GONE
            serverCard.visibility = View.GONE

            tvServerNameLabel.visibility = View.VISIBLE
            serverNameCard.visibility = View.VISIBLE

            // Always use the single MT4 URL
            selectedServerUrl = MT4_MOBILE_URL

            Log.d("MetaTraderActivity", "Switched to MT4 mode - broker hidden, manual server input")
            Log.d("MetaTraderActivity", "MT4 URL: $MT4_MOBILE_URL")
        } else {
            // MT5 — show dropdowns
            tvBrokerLabel.visibility = View.VISIBLE
            brokerCard.visibility = View.VISIBLE
            tvServerLabel.visibility = View.VISIBLE
            serverCard.visibility = View.VISIBLE

            tvServerNameLabel.visibility = View.GONE
            serverNameCard.visibility = View.GONE

            updateBrokerSpinnerForPlatform()
            Log.d("MetaTraderActivity", "Switched to MT5 mode - dropdown selection")
        }
    }

    private fun updateBrokerSpinnerForPlatform() {
        val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
        val currentBroker = spinnerBroker.selectedItem?.toString()

        // All brokers in our map are MT5, so just use them all
        val brokers = brokerServers.keys.toList()

        val brokerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, brokers)
        brokerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerBroker.adapter = brokerAdapter

        // Try to maintain the same broker selection
        val newPosition = if (currentBroker != null && currentBroker in brokers) {
            brokers.indexOf(currentBroker)
        } else {
            0
        }

        spinnerBroker.setSelection(newPosition)
        Log.d("MetaTraderActivity", "Updated broker list for MT5: ${brokers.size} brokers available")
    }

    private fun setupBrokerSpinner() {
        val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
        val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)

        // Initial setup with MT5 brokers (will be updated when platform changes)
        val brokers = brokerServers.keys.toList()
        val brokerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, brokers)
        brokerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerBroker.adapter = brokerAdapter

        spinnerBroker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedBroker = parent?.getItemAtPosition(position)?.toString() ?: return

                if (selectedPlatform == "MT4") {
                    // For MT4: Broker is hidden and irrelevant; URL stays the same
                    selectedServerUrl = MT4_MOBILE_URL
                    Log.d("MetaTraderActivity", "MT4 Broker hidden (internal change): $selectedBroker")
                    Log.d("MetaTraderActivity", "MT4 URL: $selectedServerUrl (mobile)")
                } else {
                    // For MT5: Load servers for this broker
                    val servers = brokerServers[selectedBroker] ?: emptyList()
                    val serverNames = servers.map { it.name }

                    val serverAdapter = ArrayAdapter(
                        this@MetaTraderActivity,
                        android.R.layout.simple_spinner_item,
                        serverNames
                    )
                    serverAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    spinnerServer.adapter = serverAdapter

                    if (servers.isNotEmpty() && !isLoadingCredentials) {
                        selectedServerUrl = servers[0].url
                        // Mark as edited when user manually changes broker
                        userHasEditedCredentials = true
                        Log.d("MetaTraderActivity", "MT5 Broker changed to $selectedBroker, URL: $selectedServerUrl")
                    } else if (isLoadingCredentials) {
                        Log.d("MetaTraderActivity", "Loading credentials - broker callback skipping URL update")
                    }
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                if (selectedPlatform != "MT4") {
                    selectedServerUrl = ""
                }
            }
        }

        spinnerServer.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                // Only relevant for MT5
                if (selectedPlatform == "MT5") {
                    val selectedBroker = spinnerBroker.selectedItem?.toString() ?: return
                    val servers = brokerServers[selectedBroker] ?: emptyList()
                    val serverName = parent?.getItemAtPosition(position) as? String ?: return

                    val server = servers.find { it.name == serverName }
                    if (server != null) {
                        selectedServerUrl = server.url

                        if (!isLoadingCredentials) {
                            // Mark as edited when user manually changes server
                            userHasEditedCredentials = true
                            Log.d("MetaTraderActivity", "Server manually selected: ${server.name} - URL: $selectedServerUrl (marked as edited)")
                        } else {
                            Log.d("MetaTraderActivity", "Server selected during loading: ${server.name} - URL: $selectedServerUrl")
                        }
                    }
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
            }
        }
    }

    private fun setupPasswordToggle() {
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val btnToggle = findViewById<ImageView>(R.id.btnTogglePassword)

        btnToggle.setOnClickListener {
            isPasswordVisible = !isPasswordVisible

            if (isPasswordVisible) {
                etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                btnToggle.setColorFilter(resources.getColor(android.R.color.white, null))
            } else {
                etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                btnToggle.setColorFilter(resources.getColor(android.R.color.darker_gray, null))
            }

            etPassword.setSelection(etPassword.text.length)
        }
    }

    private fun setupEditDetection() {
        val etLoginId = findViewById<EditText>(R.id.etLoginId)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val etServerName = findViewById<EditText>(R.id.etServerName)

        // Mark as edited when user types in any field
        val textWatcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!isLoadingCredentials) {
                    userHasEditedCredentials = true
                    Log.d("MetaTraderActivity", "User edited credentials - preventing auto-reload")
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        }

        etLoginId.addTextChangedListener(textWatcher)
        etPassword.addTextChangedListener(textWatcher)
        etServerName.addTextChangedListener(textWatcher)
    }

    private fun setupSaveButton() {
        findViewById<CardView>(R.id.btnSaveConnection).setOnClickListener { view ->
            if (validateInputs()) {
                saveConnection()
                animateButtonClick(view)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun setupTestButton() {
        findViewById<CardView>(R.id.btnTestConnection).setOnClickListener { view ->
            if (validateInputs()) {
                testConnection()
                animateButtonClick(view)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupTestWebView() {
        testWebView = findViewById<WebView>(R.id.testWebView)
        testWebView?.let { webView ->
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // User agent will be set dynamically based on platform
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
                databaseEnabled = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            WebView.setWebContentsDebuggingEnabled(true)
        }
    }

    private fun configureWebViewForPlatform(platform: String) {
        testWebView?.settings?.apply {
            if (platform == "MT4") {
                // Set macOS Chrome User-Agent for MT4 web terminal
                userAgentString = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
                Log.d("MetaTraderActivity", "WebView configured for MT4 (macOS Chrome User-Agent)")
            } else {
                // Set desktop User-Agent for MT5
                userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36"
                Log.d("MetaTraderActivity", "WebView configured for MT5 (Desktop User-Agent)")
            }
        }
    }

    private fun validateInputs(): Boolean {
        val etLoginId = findViewById<EditText>(R.id.etLoginId)
        val etPassword = findViewById<EditText>(R.id.etPassword)

        val loginId = etLoginId.text.toString().trim()
        val password = etPassword.text.toString().trim()

        if (loginId.isEmpty()) {
            Toast.makeText(this, "Please enter your Login ID", Toast.LENGTH_SHORT).show()
            etLoginId.requestFocus()
            return false
        }

        if (password.isEmpty()) {
            Toast.makeText(this, "Please enter your Password", Toast.LENGTH_SHORT).show()
            etPassword.requestFocus()
            return false
        }

        // MT4-specific validation
        if (selectedPlatform == "MT4") {
            val etServerName = findViewById<EditText>(R.id.etServerName)
            val serverName = etServerName.text.toString().trim()

            if (serverName.isEmpty()) {
                Toast.makeText(this, "Please enter your Server Name", Toast.LENGTH_SHORT).show()
                etServerName.requestFocus()
                return false
            }

            // For MT4, we always use the same URL
            selectedServerUrl = MT4_MOBILE_URL
        } else {
            // MT5 validation
            if (selectedServerUrl.isEmpty()) {
                Toast.makeText(this, "Please select a valid broker and server", Toast.LENGTH_SHORT).show()
                return false
            }
        }

        return true
    }

    private fun debugLoadedCredentials() {
        val prefs = getSharedPreferences("MetaTraderConnection", MODE_PRIVATE)
        Log.d("MetaTraderActivity", "========== DEBUG: WHAT'S IN SHAREDPREFERENCES ==========")
        Log.d("MetaTraderActivity", "Platform: ${prefs.getString("platform", "NULL")}")
        Log.d("MetaTraderActivity", "Broker: ${prefs.getString("broker", "NULL")}")
        Log.d("MetaTraderActivity", "Server: ${prefs.getString("server", "NULL")}")
        Log.d("MetaTraderActivity", "ServerURL: ${prefs.getString("serverUrl", "NULL")}")
        Log.d("MetaTraderActivity", "LoginID: ${prefs.getString("loginId", "NULL")}")
        Log.d("MetaTraderActivity", "CredentialID: ${prefs.getString("credentialId", "NULL")}")
        Log.d("MetaTraderActivity", "SavedAt: ${prefs.getLong("savedAt", 0L)}")
        Log.d("MetaTraderActivity", "=======================================================")
    }

    private fun saveConnection() {
        val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
        val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
        val etLoginId = findViewById<EditText>(R.id.etLoginId)
        val etPassword = findViewById<EditText>(R.id.etPassword)

        Log.d("MetaTraderActivity", "========== READING FORM FIELDS FOR SAVE ==========")
        Log.d("MetaTraderActivity", "LoginId EditText found: ${etLoginId != null}")
        Log.d("MetaTraderActivity", "LoginId EditText text: '${etLoginId?.text}'")
        Log.d("MetaTraderActivity", "LoginId EditText text length: ${etLoginId?.text?.length}")

        val platform = spinnerPlatform.selectedItem?.toString() ?: "MT5"
        val broker = if (platform == "MT4") "MT4" else spinnerBroker.selectedItem?.toString() ?: ""
        val loginId = etLoginId.text.toString().trim()
        val password = etPassword.text.toString().trim()

        Log.d("MetaTraderActivity", "After trim - LoginID: '$loginId' (length: ${loginId.length})")
        Log.d("MetaTraderActivity", "After trim - Password: '${password.take(3)}***' (length: ${password.length})")

        val server: String
        val serverUrl: String

        if (platform == "MT4") {
            val etServerName = findViewById<EditText>(R.id.etServerName)
            server = etServerName.text.toString().trim()
            serverUrl = selectedServerUrl
            Log.d("MetaTraderActivity", "MT4 Server name from EditText: '$server'")
        } else {
            val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)
            server = spinnerServer.selectedItem?.toString() ?: ""
            serverUrl = selectedServerUrl
            Log.d("MetaTraderActivity", "MT5 Server from spinner: '$server'")
        }

        Log.d("MetaTraderActivity", "========== SAVING NEW CREDENTIALS ==========")
        Log.d("MetaTraderActivity", "Platform: $platform | Broker: $broker | Server: $server")
        Log.d("MetaTraderActivity", "URL: $serverUrl | LoginID: '$loginId' | Password length: ${password.length}")

        val prefs = getSharedPreferences("MetaTraderConnection", MODE_PRIVATE)

        // ✅ STEP 1: Clear EVERYTHING first
        Log.d("MetaTraderActivity", "Step 1: Clearing all old data...")
        credentialsManager.clearPlatformCredentials("MT4")
        credentialsManager.clearPlatformCredentials("MT5")
        prefs.edit().clear().commit()
        Log.d("MetaTraderActivity", "✅ All old data cleared")

        Thread.sleep(50)

        // ✅ STEP 2: Save to CredentialsManager
        Log.d("MetaTraderActivity", "Step 2: Saving to CredentialsManager...")
        val displayServerName = if (platform == "MT4") server else "$broker - $server"
        val credentialId = credentialsManager.saveCredentials(
            platform,
            serverUrl,
            loginId,
            password,
            "",
            displayServerName
        )
        Log.d("MetaTraderActivity", "✅ Saved to CredentialsManager with ID: $credentialId")

        // ✅ STEP 3: Save EVERYTHING to SharedPreferences in ONE operation
        Log.d("MetaTraderActivity", "Step 3: Saving to SharedPreferences...")
        val editor = prefs.edit()
        editor.putString("platform", platform)
        editor.putString("broker", broker)
        editor.putString("server", server)
        editor.putString("serverUrl", serverUrl)
        editor.putString("loginId", loginId)
        editor.putString("password", password)
        editor.putString("credentialId", credentialId)
        editor.putLong("savedAt", System.currentTimeMillis())

        val success = editor.commit()
        Log.d("MetaTraderActivity", "SharedPreferences commit result: $success")

        // ✅ STEP 4: Verify the save
        val verifyPlatform = prefs.getString("platform", "NOT_FOUND")
        val verifyBroker = prefs.getString("broker", "NOT_FOUND")
        val verifyServer = prefs.getString("server", "NOT_FOUND")
        val verifyLoginId = prefs.getString("loginId", "NOT_FOUND")

        Log.d("MetaTraderActivity", "========== VERIFICATION ==========")
        Log.d("MetaTraderActivity", "Verify Platform: $verifyPlatform")
        Log.d("MetaTraderActivity", "Verify Broker: $verifyBroker")
        Log.d("MetaTraderActivity", "Verify Server: $verifyServer")
        Log.d("MetaTraderActivity", "Verify LoginID: $verifyLoginId")

        if (verifyPlatform == platform && verifyServer == server && verifyLoginId == loginId) {
            Log.d("MetaTraderActivity", "✅ SharedPreferences verified successfully!")
        } else {
            Log.e("MetaTraderActivity", "⚠️ WARNING: SharedPreferences verification FAILED!")
        }

        showConnectionStatus(true, "Connection details saved successfully!")

        val displayMessage = if (platform == "MT4") {
            "✓ MT4 connection saved!\nServer: $server"
        } else {
            "✓ MT5 connection saved!\nBroker: $broker\nServer: $server"
        }

        Toast.makeText(this, displayMessage, Toast.LENGTH_LONG).show()

        // DON'T reset userHasEditedCredentials here
        // It will be reset when activity is destroyed and recreated
        Log.d("MetaTraderActivity", "========== SAVE COMPLETE ==========")
        Log.d("MetaTraderActivity", "NOTE: userHasEditedCredentials stays TRUE to prevent auto-reload during this session")
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun testConnection() {
        if (testingConnection) {
            Toast.makeText(this, "Test already in progress. Please wait...", Toast.LENGTH_SHORT).show()
            return
        }

        val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
        val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
        val etLoginId = findViewById<EditText>(R.id.etLoginId)
        val etPassword = findViewById<EditText>(R.id.etPassword)

        val platform = spinnerPlatform.selectedItem?.toString() ?: "MT5"
        val broker = if (platform == "MT4") "MT4" else spinnerBroker.selectedItem?.toString() ?: ""
        val loginId = etLoginId.text.toString().trim()
        val password = etPassword.text.toString().trim()

        Log.d("MetaTraderActivity", "========== READING FORM VALUES FOR TEST ==========")
        Log.d("MetaTraderActivity", "Form LoginID: '$loginId'")
        Log.d("MetaTraderActivity", "Form Password: '${password.take(3)}***' (length: ${password.length})")
        Log.d("MetaTraderActivity", "Form Platform: '$platform'")
        Log.d("MetaTraderActivity", "Form Broker: '$broker'")

        val server: String
        val serverUrl: String

        if (platform == "MT4") {
            val etServerName = findViewById<EditText>(R.id.etServerName)
            server = etServerName.text.toString().trim()
            serverUrl = selectedServerUrl
            Log.d("MetaTraderActivity", "Form Server Name (MT4): '$server'")
        } else {
            val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)
            server = spinnerServer.selectedItem?.toString() ?: ""
            serverUrl = selectedServerUrl
            Log.d("MetaTraderActivity", "Form Server (MT5): '$server'")
        }
        Log.d("MetaTraderActivity", "Form Server URL: '$serverUrl'")

        testingConnection = true

        // ✅ CRITICAL: Clean WebView FIRST before making it visible
        Log.d("MetaTraderActivity", "Cleaning WebView before new test...")
        cleanupTestWebView()

        // Small delay to ensure cleanup completes
        handler.postDelayed({
            testWebView?.visibility = View.VISIBLE
            Log.d("MetaTraderActivity", "WebView made VISIBLE for testing")

            val displayInfo = if (platform == "MT4") server else "$broker - $server"
            showConnectionStatus(true, "Testing login to $displayInfo...")

            Log.d("MetaTraderActivity", "========== CONNECTION TEST STARTED ==========")
            Log.d("MetaTraderActivity", "Platform: $platform")
            Log.d("MetaTraderActivity", "Info: $displayInfo")
            Log.d("MetaTraderActivity", "LoginID: $loginId")
            Log.d("MetaTraderActivity", "Password length: ${password.length}")
            Log.d("MetaTraderActivity", "Server URL: $serverUrl")

            val testCredentials = TradingCredentials(
                credentialId = "test",
                platformType = platform,
                server = serverUrl,
                accountId = loginId,
                password = password,
                serverName = displayInfo
            )

            Log.d("MetaTraderActivity", "========== TEST CREDENTIALS OBJECT ==========")
            Log.d("MetaTraderActivity", "Credentials platformType: ${testCredentials.platformType}")
            Log.d("MetaTraderActivity", "Credentials server: ${testCredentials.server}")
            Log.d("MetaTraderActivity", "Credentials accountId: ${testCredentials.accountId}")
            Log.d("MetaTraderActivity", "Credentials password length: ${testCredentials.password.length}")
            Log.d("MetaTraderActivity", "Credentials serverName: ${testCredentials.serverName}")

            testWebView?.let { webView ->
                try {
                    configureWebViewForPlatform(platform)

                    webViewTrader = WebViewTrader(webView, testCredentials, this)
                    webViewTrader?.loadTradingTerminal()

                    handler.postDelayed({
                        if (testingConnection) {
                            Log.e("MetaTraderActivity", "========== CONNECTION TEST TIMED OUT ==========")
                            testingConnection = false
                            testWebView?.visibility = View.GONE
                            cleanupTestWebView()
                            showConnectionStatus(false, "Login test timed out after 30 seconds.")
                            AlertDialog.Builder(this)
                                .setTitle("Test Timed Out")
                                .setMessage("The login test took too long. This could mean:\n\n• Slow network connection\n• Server is not responding\n• Invalid server URL\n\nPlease check your connection and try again.")
                                .setPositiveButton("OK", null)
                                .show()
                        }
                    }, TEST_TIMEOUT_MS)

                    Log.d("MetaTraderActivity", "WebViewTrader initialized successfully")
                } catch (e: Exception) {
                    testingConnection = false
                    testWebView?.visibility = View.GONE
                    val errorMsg = "Failed to initialize test: ${e.message}"
                    Log.e("MetaTraderActivity", errorMsg, e)
                    showConnectionStatus(false, errorMsg)
                    cleanupTestWebView()
                }
            } ?: run {
                testingConnection = false
                val errorMsg = "Test WebView not available"
                Log.e("MetaTraderActivity", errorMsg)
                showConnectionStatus(false, errorMsg)
            }
        }, 100) // 100ms delay to ensure cleanup completes
    }

    override fun onLoginSuccess() {
        if (!testingConnection) {
            Log.d("MetaTraderActivity", "Login callback received but test already completed - IGNORING")
            return
        }

        handler.post {
            testingConnection = false

            handler.postDelayed({
                testWebView?.visibility = View.GONE
            }, 2000)

            val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
            val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
            val platform = spinnerPlatform.selectedItem?.toString() ?: "MT5"
            val broker = if (platform == "MT4") "MT4" else spinnerBroker.selectedItem?.toString() ?: ""

            val server = if (platform == "MT4") {
                val etServerName = findViewById<EditText>(R.id.etServerName)
                etServerName.text.toString().trim()
            } else {
                val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)
                spinnerServer.selectedItem?.toString() ?: ""
            }

            val displayInfo = if (platform == "MT4") server else "$broker - $server"

            Log.d("MetaTraderActivity", "========== LOGIN TEST SUCCESSFUL ==========")
            Log.d("MetaTraderActivity", "Platform: $platform, Info: $displayInfo")
            showConnectionStatus(true, "✓ Login successful! Credentials are correct.")

            Toast.makeText(
                this,
                "✓ Login successful!\n$displayInfo",
                Toast.LENGTH_LONG
            ).show()

            handler.postDelayed({
                cleanupTestWebView()
            }, 3000)
        }
    }

    override fun onLoginFailure(errorMessage: String) {
        if (!testingConnection) {
            Log.d("MetaTraderActivity", "Login failure callback received but test already completed - IGNORING")
            return
        }

        handler.post {
            testingConnection = false
            testWebView?.visibility = View.GONE

            val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)
            val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)
            val platform = spinnerPlatform.selectedItem?.toString() ?: "MT5"
            val broker = if (platform == "MT4") "MT4" else spinnerBroker.selectedItem?.toString() ?: ""

            val server = if (platform == "MT4") {
                val etServerName = findViewById<EditText>(R.id.etServerName)
                etServerName.text.toString().trim()
            } else {
                val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)
                spinnerServer.selectedItem?.toString() ?: ""
            }

            val displayInfo = if (platform == "MT4") server else "$broker - $server"

            Log.e("MetaTraderActivity", "========== LOGIN TEST FAILED ==========")
            Log.e("MetaTraderActivity", "Platform: $platform, Info: $displayInfo")
            Log.e("MetaTraderActivity", "Error: $errorMessage")
            showConnectionStatus(false, "✗ Login failed. Check your credentials.")

            AlertDialog.Builder(this)
                .setTitle("Login Failed")
                .setMessage("Could not log in to $displayInfo\n\nError: $errorMessage\n\nPlease verify:\n• Account ID is correct\n• Password is correct\n• Server is correct\n• Account is active")
                .setPositiveButton("OK") { dialog, _ ->
                    dialog.dismiss()
                }
                .show()

            handler.postDelayed({
                cleanupTestWebView()
            }, 1000)
        }
    }

    override fun onTradeSuccess(message: String) {
        Log.d("MetaTraderActivity", "Trade success callback (ignored during test): $message")
    }

    override fun onTradeFailure(errorMessage: String) {
        Log.d("MetaTraderActivity", "Trade failure callback (ignored during test): $errorMessage")
    }

    private fun cleanupTestWebView() {
        try {
            Log.d("MetaTraderActivity", "Starting WebView cleanup...")

            // Destroy the trader instance first
            webViewTrader = null

            testWebView?.let { webView ->
                // Stop all loading
                webView.stopLoading()

                // Clear everything
                webView.clearHistory()
                webView.clearCache(true)
                webView.clearFormData()

                // Load blank page to completely clear content
                webView.loadUrl("about:blank")

                // Hide the WebView
                webView.visibility = View.GONE

                Log.d("MetaTraderActivity", "✅ Test WebView cleaned up completely")
            }
        } catch (e: Exception) {
            Log.e("MetaTraderActivity", "Error cleaning up test WebView: ${e.message}", e)
        }
    }

    private fun showConnectionStatus(success: Boolean, message: String) {
        val statusCard = findViewById<CardView>(R.id.statusCard)
        val tvStatus = findViewById<TextView>(R.id.tvConnectionStatus)

        statusCard.visibility = View.VISIBLE
        tvStatus.text = message

        if (success) {
            statusCard.setCardBackgroundColor(resources.getColor(android.R.color.holo_green_dark, null))
            tvStatus.setTextColor(resources.getColor(android.R.color.white, null))
        } else {
            statusCard.setCardBackgroundColor(resources.getColor(android.R.color.holo_red_dark, null))
            tvStatus.setTextColor(resources.getColor(android.R.color.white, null))
        }

        statusCard.alpha = 0f
        statusCard.translationY = -50f
        statusCard.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(300)
            .start()

        if (!message.contains("Testing")) {
            statusCard.postDelayed({
                statusCard.animate()
                    .alpha(0f)
                    .translationY(-50f)
                    .setDuration(300)
                    .withEndAction {
                        statusCard.visibility = View.GONE
                    }
                    .start()
            }, 5000)
        }
    }

    private fun loadSavedCredentials() {
        // Add debug logging at the very start
        debugLoadedCredentials()

        Log.d("MetaTraderActivity", "========== loadSavedCredentials() CALLED ==========")
        Log.d("MetaTraderActivity", "userHasEditedCredentials flag: $userHasEditedCredentials")
        Log.d("MetaTraderActivity", "isLoadingCredentials flag: $isLoadingCredentials")

        // Don't auto-load if user has already edited the credentials
        if (userHasEditedCredentials) {
            Log.d("MetaTraderActivity", "❌ SKIPPING auto-load - user has edited credentials")
            return
        }

        val prefs = getSharedPreferences("MetaTraderConnection", MODE_PRIVATE)
        val savedPlatform = prefs.getString("platform", null)
        val savedBroker = prefs.getString("broker", null)
        val savedServer = prefs.getString("server", null)
        val savedServerUrl = prefs.getString("serverUrl", null)
        val savedLoginId = prefs.getString("loginId", null)
        val savedPassword = prefs.getString("password", null)

        Log.d("MetaTraderActivity", "========== LOADING SAVED CREDENTIALS ==========")
        Log.d("MetaTraderActivity", "Saved platform: $savedPlatform")
        Log.d("MetaTraderActivity", "Saved broker: $savedBroker")
        Log.d("MetaTraderActivity", "Saved server: $savedServer")
        Log.d("MetaTraderActivity", "Saved URL: $savedServerUrl")
        Log.d("MetaTraderActivity", "Saved login ID: $savedLoginId")
        Log.d("MetaTraderActivity", "Has password: ${savedPassword != null}")

        if (savedPlatform == null || savedServer == null || savedServerUrl == null) {
            Log.d("MetaTraderActivity", "❌ No complete saved credentials found")
            // Mark as edited so we don't try to load again
            userHasEditedCredentials = true
            return
        }

        Log.d("MetaTraderActivity", "✅ Found complete credentials - proceeding to load")
        isLoadingCredentials = true

        try {
            val spinnerPlatform = findViewById<Spinner>(R.id.spinnerPlatform)

            // 1. Set platform first
            val platformPosition = platforms.indexOf(savedPlatform)
            if (platformPosition >= 0) {
                spinnerPlatform.setSelection(platformPosition)
                selectedPlatform = savedPlatform
                Log.d("MetaTraderActivity", "Platform set to: $savedPlatform")
            }

            // 2. Toggle UI for the platform
            spinnerPlatform.post {
                togglePlatformUI(savedPlatform)

                // 3. Load credentials based on platform
                val spinnerBroker = findViewById<Spinner>(R.id.spinnerBroker)

                if (savedPlatform == "MT4") {
                    // MT4: broker hidden, server name in EditText
                    selectedServerUrl = MT4_MOBILE_URL

                    // Set server name in EditText
                    val etServerName = findViewById<EditText>(R.id.etServerName)
                    Log.d("MetaTraderActivity", "Setting MT4 server name EditText to: '$savedServer'")
                    etServerName.setText(savedServer)

                    // Fill in login credentials
                    if (savedLoginId != null) {
                        Log.d("MetaTraderActivity", "Setting LoginID EditText to: '$savedLoginId'")
                        findViewById<EditText>(R.id.etLoginId).setText(savedLoginId)
                    }
                    if (savedPassword != null) {
                        Log.d("MetaTraderActivity", "Setting Password EditText (length: ${savedPassword.length})")
                        findViewById<EditText>(R.id.etPassword).setText(savedPassword)
                    }

                    isLoadingCredentials = false
                    // IMPORTANT: Mark as edited so this doesn't load again
                    userHasEditedCredentials = true
                    Log.d("MetaTraderActivity", "========== MT4 CREDENTIALS LOADED SUCCESSFULLY ==========")
                    Log.d("MetaTraderActivity", "MT4 Mobile URL: $MT4_MOBILE_URL")

                } else {
                    // MT5: Set broker and server dropdowns
                    val spinnerServer = findViewById<Spinner>(R.id.spinnerServer)

                    val brokers = brokerServers.keys.toList()
                    val brokerPosition = brokers.indexOf(savedBroker)

                    if (brokerPosition < 0) {
                        Log.w("MetaTraderActivity", "Saved broker not found: $savedBroker")
                        isLoadingCredentials = false
                        userHasEditedCredentials = true
                        return@post
                    }

                    Log.d("MetaTraderActivity", "Setting broker to position $brokerPosition: $savedBroker")
                    spinnerBroker.setSelection(brokerPosition)

                    spinnerBroker.post {
                        spinnerServer.post {
                            try {
                                val servers = brokerServers[savedBroker] ?: emptyList()
                                val serverNames = servers.map { it.name }
                                val serverPosition = serverNames.indexOf(savedServer)

                                if (serverPosition < 0) {
                                    Log.w("MetaTraderActivity", "Saved server not found: $savedServer")
                                    isLoadingCredentials = false
                                    userHasEditedCredentials = true
                                    return@post
                                }

                                Log.d("MetaTraderActivity", "Setting server to position $serverPosition: $savedServer")
                                spinnerServer.setSelection(serverPosition)

                                selectedServerUrl = savedServerUrl
                                Log.d("MetaTraderActivity", "Server URL set to: $selectedServerUrl")

                                // Fill in login credentials
                                if (savedLoginId != null) {
                                    Log.d("MetaTraderActivity", "Setting LoginID EditText to: '$savedLoginId'")
                                    findViewById<EditText>(R.id.etLoginId).setText(savedLoginId)
                                }
                                if (savedPassword != null) {
                                    Log.d("MetaTraderActivity", "Setting Password EditText (length: ${savedPassword.length})")
                                    findViewById<EditText>(R.id.etPassword).setText(savedPassword)
                                }

                                Log.d("MetaTraderActivity", "========== MT5 CREDENTIALS LOADED SUCCESSFULLY ==========")

                            } catch (e: Exception) {
                                Log.e("MetaTraderActivity", "Error in nested post block: ${e.message}", e)
                            } finally {
                                Handler(Looper.getMainLooper()).postDelayed({
                                    isLoadingCredentials = false
                                    // IMPORTANT: Mark as edited so this doesn't load again
                                    userHasEditedCredentials = true
                                    Log.d("MetaTraderActivity", "Loading credentials complete - marked as edited to prevent re-loading")
                                }, 200)
                            }
                        }
                    }
                }
            }

        } catch (e: Exception) {
            Log.e("MetaTraderActivity", "Error loading credentials: ${e.message}", e)
            isLoadingCredentials = false
            userHasEditedCredentials = true
        }
    }

    private fun animateButtonClick(view: View) {
        view.animate()
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(100)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(100)
                    .start()
            }
            .start()
    }

    override fun onDestroy() {
        super.onDestroy()
        testingConnection = false
        cleanupTestWebView()
        testWebView = null
        handler.removeCallbacksAndMessages(null)
        Log.d("MetaTraderActivity", "Activity destroyed")
    }
}*/
