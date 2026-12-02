package com.mticon.mentorapp

import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.switchmaterial.SwitchMaterial
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.SymbolsManager
import com.mticon.mentorapp.utils.LicenseValidator
import com.mticon.mentorapp.api.ApiHelper
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.api.ApiResponse
import com.mticon.mentorapp.api.models.Signal
import com.mticon.mentorapp.models.SymbolPreferences
import com.mticon.mentorapp.models.SymbolsResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mticon.mentorapp.utils.UiFeedback

data class TradingPair(
    val symbol: String,
    var numberOfTrades: Int = 1,
    var lotSize: Double = 0.01,
    var isSelected: Boolean = false
)

class PairsActivity : AppCompatActivity() {
    private val TAG = "PairsActivity"

    private var selectedPair: TradingPair? = null
    private val pairs = mutableMapOf<String, TradingPair>()
    private val pairCardViews = mutableMapOf<String, CardView>()

    // Managers and Services
    private lateinit var symbolsManager: SymbolsManager
    private lateinit var licenseValidator: LicenseValidator
    private lateinit var apiHelper: ApiHelper
    private lateinit var apiService: ApiService

    // Data from intent
    private var productId: Int = 0
    private var apiCode: String? = null
    private var licenseKey: String? = null

    // Coroutines
    private val coroutineScope = CoroutineScope(Dispatchers.Main + Job())

    // Signals data
    private var signalsBySymbol: Map<String, Signal> = emptyMap()

    // Container for dynamic pair cards
    private lateinit var pairsContainer: LinearLayout

    // Trade All Symbols Switch
    private lateinit var switchTradeAllSymbols: SwitchMaterial

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pairs)

        // Handle window insets for proper padding on all screens
        setupWindowInsets()

        initializeComponents()
        applyTheme()
        setupBackButton()
        setupSaveButton()
        setupTradeAllSwitch()

        // Initialize pairs container
        pairsContainer = findViewById(R.id.pairsContainer)

        // Load symbols and create UI dynamically
        loadSymbolsAndSignals()
    }

    private fun setupWindowInsets() {
        val rootView = findViewById<View>(R.id.pairsRoot)
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }
    }

    private fun initializeComponents() {
        // Initialize managers and services
        symbolsManager = SymbolsManager(this)
        licenseValidator = LicenseValidator(this)
        apiHelper = ApiHelper(this)
        apiService = ApiService.create(this)

        // Get data from intent or license validator
        productId = intent.getIntExtra("PRODUCT_ID", 0)
        apiCode = intent.getStringExtra("API_CODE") ?: licenseValidator.getApiCode()
        licenseKey = intent.getStringExtra("LICENSE_KEY") ?: licenseValidator.getLicenseKey()

        Log.d(TAG, "Initialized with - Product ID: $productId, API Code: $apiCode, License Key: ${licenseKey?.take(10)}***")
    }

    private fun applyTheme() {
        val rootView = findViewById<View>(R.id.pairsRoot)
        ThemeHelper.applyThemeToActivity(this, rootView)

        val topBar = findViewById<View>(R.id.topBar)
        ThemeHelper.applyThemeToBottomNav(this, topBar)
    }

    private fun setupBackButton() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }
    }

    /**
     * Setup the Trade All Symbols switch
     */
    private fun setupTradeAllSwitch() {
        switchTradeAllSymbols = findViewById(R.id.switchTradeAllSymbols)

        // Load current setting from preferences
        val preferences = symbolsManager.getSymbolPreferences()
        switchTradeAllSymbols.isChecked = preferences.useAllSymbols

        Log.d(TAG, "Loaded useAllSymbols setting: ${preferences.useAllSymbols}")

        // Handle switch toggle
        switchTradeAllSymbols.setOnCheckedChangeListener { _, isChecked ->
            handleTradeAllSymbolsToggle(isChecked)
        }
    }

    /**
     * Handle the Trade All Symbols toggle with confirmation
     */
    private fun handleTradeAllSymbolsToggle(tradeAll: Boolean) {
        if (tradeAll) {
            // Show confirmation dialog when enabling
            AlertDialog.Builder(this)
                .setTitle("Trade All Symbols?")
                .setMessage("⚠️ WARNING:\n\nThis will trade ALL incoming signals regardless of your symbol selection below.\n\nAre you sure you want to enable this?")
                .setPositiveButton("Yes, Trade All") { _, _ ->
                    saveTradeAllSymbolsSetting(true)
                    UiFeedback.info(this, "⚠️ Now trading ALL symbols - selections below ignored")
                    Log.d(TAG, "Trade All Symbols ENABLED")
                }
                .setNegativeButton("Cancel") { _, _ ->
                    // Revert switch without triggering listener
                    switchTradeAllSymbols.setOnCheckedChangeListener(null)
                    switchTradeAllSymbols.isChecked = false
                    switchTradeAllSymbols.setOnCheckedChangeListener { _, isChecked ->
                        handleTradeAllSymbolsToggle(isChecked)
                    }
                }
                .setCancelable(false)
                .show()
        } else {
            // Disabling - no confirmation needed
            saveTradeAllSymbolsSetting(false)
            UiFeedback.success(this, "✓ Now trading only selected symbols")
            Log.d(TAG, "Trade All Symbols DISABLED - filtering enabled")
        }
    }

    /**
     * Save the Trade All Symbols setting
     */
    private fun saveTradeAllSymbolsSetting(tradeAll: Boolean) {
        try {
            val preferences = symbolsManager.getSymbolPreferences()
            val newPreferences = SymbolPreferences(
                useAllSymbols = tradeAll,
                selectedSymbols = preferences.selectedSymbols,
                defaultLotSize = preferences.defaultLotSize,
                symbolLotSizes = preferences.symbolLotSizes,
                symbolTrades = preferences.symbolTrades
            )
            symbolsManager.saveSymbolPreferences(newPreferences)
            Log.d(TAG, "Saved useAllSymbols setting: $tradeAll")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving useAllSymbols setting: ${e.message}", e)
            UiFeedback.error(this, "Error saving setting: ${e.message}")
        }
    }

    private fun loadSymbolsAndSignals() {
        coroutineScope.launch {
            try {
                // Show loading state
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@PairsActivity, "Loading symbols...", Toast.LENGTH_SHORT).show()
                }

                val preferences = symbolsManager.getSymbolPreferences()
                val savedLotSizes = preferences.symbolLotSizes
                val savedTrades = preferences.symbolTrades
                val selectedSymbols = preferences.selectedSymbols
                val useAllSymbols = preferences.useAllSymbols

                Log.d(TAG, "useAllSymbols: $useAllSymbols, apiCode: $apiCode")

                // Fetch symbols from API
                val symbolsResponse = when {
                    !apiCode.isNullOrEmpty() -> {
                        Log.d(TAG, "Fetching symbols by API code: $apiCode")
                        apiHelper.getSymbolsByApiCode(apiCode!!)
                    }
                    !licenseKey.isNullOrEmpty() -> {
                        Log.d(TAG, "Fetching symbols by license key: $licenseKey")
                        apiHelper.getSymbolsByLicense(licenseKey!!)
                    }
                    productId > 0 -> {
                        Log.d(TAG, "Fetching symbols by product ID: $productId")
                        apiHelper.getSymbolsByProductId(productId)
                    }
                    else -> {
                        Log.e(TAG, "No valid credentials to fetch symbols")
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                this@PairsActivity,
                                "No valid license or API code found",
                                Toast.LENGTH_LONG
                            ).show()
                            finish()
                        }
                        return@launch
                    }
                }

                if (symbolsResponse is ApiResponse.Success<*>) {
                    val symbolsResult = (symbolsResponse.data as SymbolsResponse).symbols
                    Log.d(TAG, "Fetched ${symbolsResult.size} symbols from API")

                    // Clear existing pairs
                    pairs.clear()

                    symbolsResult.forEach { symbol ->
                        // Use symbol name exactly as it comes from API
                        val symbolName = symbol.name

                        // Create trading pair from API symbol
                        pairs[symbolName] = TradingPair(
                            symbol = symbolName,
                            numberOfTrades = savedTrades[symbolName] ?: 1,
                            lotSize = savedLotSizes[symbolName] ?: symbol.lotSize,
                            isSelected = selectedSymbols.contains(symbolName)
                        )

                        Log.d(TAG, "Loaded symbol: $symbolName")
                    }

                    // Fetch signals
                    val signalsResult = apiCode?.let { apiHelper.getSignalsByApiCode(it) }
                    signalsBySymbol = if (signalsResult is ApiResponse.Success<*>) {
                        (signalsResult.data as? List<Signal>)?.let { signals ->
                            Log.d(TAG, "Fetched ${signals.size} signals")
                            signals
                                .sortedByDescending { it.created_at }
                                .associateBy { it.symbol }
                        } ?: emptyMap()
                    } else {
                        Log.e(TAG, "Failed to fetch signals")
                        emptyMap()
                    }

                    // Update pairs with signal data if using all symbols
                    if (useAllSymbols) {
                        signalsBySymbol.forEach { (symbolName, signal) ->
                            pairs[symbolName]?.let { pair ->
                                pair.lotSize = signal.lots
                                if (savedTrades[symbolName] == null) {
                                    pair.numberOfTrades = 1
                                }
                            }
                        }
                    }

                    withContext(Dispatchers.Main) {
                        // Create UI dynamically for all loaded symbols
                        createDynamicPairCards()
                        Toast.makeText(
                            this@PairsActivity,
                            "Loaded ${symbolsResult.size} trading symbols",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    val errorMsg = if (symbolsResponse is ApiResponse.Error) {
                        symbolsResponse.message
                    } else {
                        "Unknown error"
                    }
                    Log.e(TAG, "Failed to fetch symbols: $errorMsg")

                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@PairsActivity,
                            "Failed to load symbols: $errorMsg",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception loading symbols or signals: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@PairsActivity,
                        "Error loading symbols: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
            }
        }
    }

    private fun createDynamicPairCards() {
        // Clear existing cards
        pairsContainer.removeAllViews()
        pairCardViews.clear()

        // Sort pairs alphabetically
        val sortedPairs = pairs.toList().sortedBy { it.first }

        // Create a grid-like layout with 2 columns
        var currentRow: LinearLayout? = null

        sortedPairs.forEachIndexed { index, (symbol, pair) ->
            // Create new row for every 2 cards
            if (index % 2 == 0) {
                currentRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                pairsContainer.addView(currentRow)
            }

            val card = createPairCard(symbol, pair)
            currentRow?.addView(card)
            pairCardViews[symbol] = card
        }

        Log.d(TAG, "Created ${pairCardViews.size} pair cards dynamically")
    }

    private fun createPairCard(symbol: String, pair: TradingPair): CardView {
        val card = CardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                0,
                resources.getDimensionPixelSize(R.dimen.pair_card_height)
            ).apply {
                weight = 1f
                setMargins(
                    resources.getDimensionPixelSize(R.dimen.pair_card_margin_horizontal),
                    resources.getDimensionPixelSize(R.dimen.pair_card_margin_vertical),
                    resources.getDimensionPixelSize(R.dimen.pair_card_margin_horizontal),
                    resources.getDimensionPixelSize(R.dimen.pair_card_margin_vertical)
                )
            }
            radius = resources.getDimension(R.dimen.pair_card_corner_radius)
            cardElevation = resources.getDimension(R.dimen.pair_card_elevation)
            setCardBackgroundColor(
                if (pair.isSelected)
                    ContextCompat.getColor(context, R.color.pair_selected)
                else
                    ContextCompat.getColor(context, R.color.pair_unselected)
            )
            isClickable = true
            isFocusable = true
            foreground = ContextCompat.getDrawable(context, android.R.drawable.list_selector_background)

            // Click to toggle selection
            setOnClickListener {
                togglePairSelection(symbol)
            }

            // Long press to configure settings
            setOnLongClickListener {
                onPairSelected(symbol)
                true
            }
        }

        // Use FrameLayout as container to allow absolute positioning of checkmark
        val container = android.widget.FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(
                resources.getDimensionPixelSize(R.dimen.pair_card_padding),
                resources.getDimensionPixelSize(R.dimen.pair_card_padding),
                resources.getDimensionPixelSize(R.dimen.pair_card_padding),
                resources.getDimensionPixelSize(R.dimen.pair_card_padding)
            )
        }

        // Main content layout (centered)
        val contentLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER
            }
        }

        // Symbol name - show exactly as from API
        val symbolText = TextView(this).apply {
            text = symbol
            textSize = 14f
            setTextColor(ContextCompat.getColor(context, R.color.white))
            gravity = Gravity.CENTER
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        // Info text showing lot size and trades when selected
        val infoText = TextView(this).apply {
            text = "Lot: ${pair.lotSize} | Trades: ${pair.numberOfTrades}"
            textSize = 10f
            setTextColor(ContextCompat.getColor(context, android.R.color.darker_gray))
            gravity = Gravity.CENTER
            visibility = if (pair.isSelected) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 4
            }
            id = View.generateViewId()
        }
        card.setTag(R.id.symbol_info, infoText.id) // Store info text ID in tag

        contentLayout.addView(symbolText)
        contentLayout.addView(infoText)

        // Selection indicator (checkmark) - positioned in top-right corner
        val checkmarkIcon = TextView(this).apply {
            text = "✓"
            textSize = 18f
            setTextColor(ContextCompat.getColor(context, android.R.color.white))
            visibility = if (pair.isSelected) View.VISIBLE else View.GONE
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = 4
                rightMargin = 4
            }
            id = View.generateViewId()
        }
        card.setTag(R.id.symbol_switch, checkmarkIcon.id) // Store checkmark ID in tag

        // Add views to container
        container.addView(contentLayout)
        container.addView(checkmarkIcon)

        card.addView(container)
        return card
    }

    /**
     * Toggle pair selection (select/unselect)
     */
    private fun togglePairSelection(pairSymbol: String) {
        val pair = pairs[pairSymbol] ?: return

        // Toggle selection state
        pair.isSelected = !pair.isSelected

        // Update card appearance
        updatePairCardAppearance(pairSymbol)

        // Save changes
        saveAllPairsToManager()

        // Show feedback
        val status = if (pair.isSelected) "selected" else "unselected"
        UiFeedback.info(this, "$pairSymbol $status")

        Log.d(TAG, "Toggled $pairSymbol: isSelected=${pair.isSelected}")
    }

    /**
     * Open settings for a specific pair (triggered by long press)
     */
    private fun onPairSelected(pairSymbol: String) {
        selectedPair = pairs[pairSymbol]

        // Update selected pair text - show as-is from API
        findViewById<TextView>(R.id.tvSelectedPair).text = pairSymbol

        // Load saved values
        selectedPair?.let { pair ->
            val etTrades = findViewById<EditText>(R.id.etNumberOfTrades)
            val etLotSize = findViewById<EditText>(R.id.etLotSize)

            etTrades.setText(pair.numberOfTrades.toString())
            etLotSize.setText(pair.lotSize.toString())

            // Always enable editing
            etTrades.isEnabled = true
            etLotSize.isEnabled = true
            etTrades.alpha = 1.0f
            etLotSize.alpha = 1.0f
        }

        // Show the settings card
        showSettingsCard()

        // Animate selection
        pairCardViews[pairSymbol]?.let { animatePairSelection(it) }

        UiFeedback.info(this, "Long press to configure • Tap to select/unselect")
    }

    private fun showSettingsCard() {
        val settingsCard = findViewById<CardView>(R.id.settingsCard)

        if (settingsCard.visibility != View.VISIBLE) {
            settingsCard.visibility = View.VISIBLE

            // Post to ensure view is measured before animating
            settingsCard.post {
                settingsCard.translationY = settingsCard.height.toFloat()
                settingsCard.alpha = 0f

                settingsCard.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(300)
                    .start()
            }
        }
    }

    private fun animatePairSelection(view: View) {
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

    private fun setupSaveButton() {
        findViewById<CardView>(R.id.btnSavePairSettings).setOnClickListener { view ->
            animateButtonClick(view)
            savePairSettings()
        }
    }

    private fun savePairSettings() {
        selectedPair?.let { pair ->
            val numberOfTradesText = findViewById<EditText>(R.id.etNumberOfTrades).text.toString()
            val lotSizeText = findViewById<EditText>(R.id.etLotSize).text.toString()

            if (numberOfTradesText.isEmpty()) {
                UiFeedback.info(this, "Please enter number of trades")
                return
            }

            if (lotSizeText.isEmpty()) {
                UiFeedback.info(this, "Please enter lot size")
                return
            }

            try {
                val numberOfTrades = numberOfTradesText.toInt()
                val lotSize = lotSizeText.toDouble()

                if (numberOfTrades <= 0) {
                    UiFeedback.info(this, "Number of trades must be greater than 0")
                    return
                }

                if (lotSize <= 0) {
                    UiFeedback.info(this, "Lot size must be greater than 0")
                    return
                }

                // Save to pair object
                pair.numberOfTrades = numberOfTrades
                pair.lotSize = lotSize
                pair.isSelected = true  // Auto-select when configuring

                // Save all pairs
                saveAllPairsToManager()

                // Update card appearance
                updatePairCardAppearance(pair.symbol)

                UiFeedback.success(this, "Saved: ${pair.symbol}\nTrades: $numberOfTrades | Lot: $lotSize")

                hideSettingsCard()

            } catch (e: NumberFormatException) {
                UiFeedback.info(this, "Please enter valid numbers")
            }
        }
    }

    private fun updatePairCardAppearance(symbol: String) {
        pairCardViews[symbol]?.let { card ->
            val pair = pairs[symbol] ?: return

            // Update card background color
            card.setCardBackgroundColor(
                if (pair.isSelected)
                    ContextCompat.getColor(this, R.color.pair_selected)
                else
                    ContextCompat.getColor(this, R.color.pair_unselected)
            )

            // Update checkmark visibility
            val checkmarkId = card.getTag(R.id.symbol_switch) as? Int
            checkmarkId?.let {
                val checkmark = card.findViewById<TextView>(it)
                checkmark?.visibility = if (pair.isSelected) View.VISIBLE else View.GONE
            }

            // Update info text visibility and content
            val infoTextId = card.getTag(R.id.symbol_info) as? Int
            infoTextId?.let {
                val infoText = card.findViewById<TextView>(it)
                infoText?.apply {
                    text = "Lot: ${pair.lotSize} | Trades: ${pair.numberOfTrades}"
                    visibility = if (pair.isSelected) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun saveAllPairsToManager() {
        try {
            val selectedSymbols = pairs.filter { it.value.isSelected }.map { it.key }.toSet()
            val symbolLotSizes = pairs.filter { it.value.isSelected }.mapValues { it.value.lotSize }
            val symbolTrades = pairs.filter { it.value.isSelected }.mapValues { it.value.numberOfTrades }

            val newPreferences = SymbolPreferences(
                useAllSymbols = switchTradeAllSymbols.isChecked,  // Use switch value
                selectedSymbols = selectedSymbols,
                defaultLotSize = 0.0,
                symbolLotSizes = symbolLotSizes,
                symbolTrades = symbolTrades
            )
            symbolsManager.saveSymbolPreferences(newPreferences)

            Log.d(TAG, "Saved preferences: ${selectedSymbols.size} symbols selected, useAllSymbols=${switchTradeAllSymbols.isChecked}")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving preferences: ${e.message}", e)
            UiFeedback.error(this, "Error saving: ${e.message}")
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

    private fun hideSettingsCard() {
        val settingsCard = findViewById<CardView>(R.id.settingsCard)

        settingsCard.animate()
            .translationY(settingsCard.height.toFloat() + 100f)
            .alpha(0f)
            .setDuration(300)
            .withEndAction {
                settingsCard.visibility = View.GONE
                // Reset position for next show
                settingsCard.translationY = 0f
                settingsCard.alpha = 1f
            }
            .start()
    }

    override fun onDestroy() {
        super.onDestroy()
        coroutineScope.cancel()
    }
}