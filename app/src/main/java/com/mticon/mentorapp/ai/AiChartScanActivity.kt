package com.mticon.mentorapp.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.tapHaptic
import com.mticon.mentorapp.views.ScanRadarView
import com.mticon.mentorapp.utils.Reveal
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

class AiChartScanActivity : AppCompatActivity() {

    private val TAG = "AiChartScan"

    // ─── Existing views ──────────────────────────────────────────────────
    private lateinit var tvFreeScansLabel: TextView
    private lateinit var tvFreeScansCount: TextView
    private lateinit var imgPreview: ImageView
    private lateinit var layoutPlaceholder: LinearLayout
    private lateinit var btnCamera: LinearLayout
    private lateinit var btnGallery: LinearLayout
    private lateinit var btnScan: LinearLayout
    private lateinit var tvScanBtnLabel: TextView
    private lateinit var loadingOverlay: View
    private lateinit var progressBar: ProgressBar
    private lateinit var tvLoading: TextView
    private lateinit var tvLoadingStage: TextView
    private lateinit var scanRadar: ScanRadarView

    /** Cycles the stage captions while the model works. */
    private var stageJob: Job? = null

    /**
     * True while a scan is in flight.
     *
     * The loading overlay swallows taps, but that is a visual guard on a
     * decision that costs the user money — an explicit flag means a second scan
     * can never be started and charged while the first is still running.
     */
    private var scanInFlight = false

    // ─── Symbol + Strategy selectors ─────────────────────────────────────
    private lateinit var btnPickSymbol: LinearLayout
    private lateinit var tvSymbolValue: TextView
    private lateinit var btnPickStrategy: LinearLayout
    private lateinit var tvStrategyValue: TextView

    // ─── State ───────────────────────────────────────────────────────────
    private lateinit var scanManager: ScanManager
    private lateinit var prefs: android.content.SharedPreferences

    private var selectedBase64: String? = null
    private var tempPhotoUri: Uri?      = null

    /** Empty string = AI auto-detects from chart. */
    private var selectedSymbol: String = ""
    private lateinit var selectedStrategy: ScanStrategy

    /** "AUTO" = the AI reads the timeframe from the chart. */
    private var selectedTimeframe: String = "AUTO"

    companion object {
        private const val CAMERA_PERMISSION_REQUEST = 1001
        private const val IMAGE_MAX_PX              = 600

        private const val PREF_NAME    = "ai_scanner_prefs"
        private const val KEY_SYMBOL   = "last_symbol"
        private const val KEY_STRATEGY = "last_strategy"
        private const val KEY_TIMEFRAME = "last_timeframe"

        private val TIMEFRAMES = listOf("AUTO", "M1", "M5", "M15", "M30", "H1", "H4", "D1", "W1")
    }

    private val cameraLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            if (success) tempPhotoUri?.let { handleImageUri(it) }
        }

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let { handleImageUri(it) }
        }

    /**
     * Chart captured from the in-app TradingView screen. The interval on that
     * chart is known exactly, so it replaces the timeframe selector for this
     * scan (not saved as the default — the next gallery scan may differ).
     */
    private val tradingViewLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val data = res.data ?: return@registerForActivityResult
            if (res.resultCode != RESULT_OK) return@registerForActivityResult
            val uri = data.getStringExtra(TradingViewCaptureActivity.EXTRA_IMAGE_URI)
                ?.let(Uri::parse) ?: return@registerForActivityResult
            data.getStringExtra(TradingViewCaptureActivity.EXTRA_TIMEFRAME)
                ?.takeIf { it in TIMEFRAMES }
                ?.let { selectedTimeframe = it; refreshSelectorLabels() }
            handleImageUri(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ai_chart_scan)

        scanManager = ScanManager(this)
        prefs       = getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

        loadLastSelections()
        bindViews()
        applyWindowInsets()
        setupClickListeners()
        refreshScanCounter()
        refreshSelectorLabels()
        setScanButtonReady(false)
    }

    override fun onResume() {
        super.onResume()
        refreshScanCounter()
    }

    /**
     * Keeps the hero clear of the status bar and the scroll clear of the nav bar.
     *
     * Padding the hero rather than setting fitsSystemWindows on the root lets
     * the hero gradient run all the way to the top of the screen while its text
     * starts below the clock — the header looks full-bleed and stays readable.
     *
     * requestApplyInsets is not optional: the first inset dispatch happens
     * during the initial layout pass, which can be before this listener is
     * attached, and without it the listener silently never fires.
     */
    private fun applyWindowInsets() {
        val hero = findViewById<View>(R.id.scanHero)
        val content = findViewById<View>(R.id.scanContent)
        val heroBasePadding = hero.paddingTop
        val contentBasePadding = content.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )
            hero.updatePadding(top = heroBasePadding + bars.top)
            content.updatePadding(bottom = contentBasePadding + bars.bottom)
            insets
        }

        // Transparent so the hero gradient shows through behind the clock.
        window.statusBarColor = android.graphics.Color.TRANSPARENT

        ViewCompat.requestApplyInsets(content)
    }

    private fun bindViews() {
        tvFreeScansLabel  = findViewById(R.id.tvFreeScansLabel)
        tvFreeScansCount  = findViewById(R.id.tvFreeScansCount)
        imgPreview        = findViewById(R.id.imgChartPreview)
        layoutPlaceholder = findViewById(R.id.layoutImagePlaceholder)
        btnCamera         = findViewById(R.id.btnTakePhoto)
        btnGallery        = findViewById(R.id.btnChooseGallery)
        btnScan           = findViewById(R.id.btnScanChart)
        tvScanBtnLabel    = findViewById(R.id.tvScanBtnLabel)
        loadingOverlay    = findViewById(R.id.loadingOverlay)
        progressBar       = findViewById(R.id.progressBarScan)
        tvLoading         = findViewById(R.id.tvLoadingMessage)
        tvLoadingStage    = findViewById(R.id.tvLoadingStage)
        scanRadar         = findViewById(R.id.scanRadar)

        btnPickSymbol     = findViewById(R.id.btnPickSymbol)
        tvSymbolValue     = findViewById(R.id.tvSymbolValue)
        btnPickStrategy   = findViewById(R.id.btnPickStrategy)
        tvStrategyValue   = findViewById(R.id.tvStrategyValue)
    }

    private fun setupClickListeners() {
        btnCamera.setOnClickListener       { checkCameraPermissionAndLaunch() }
        btnGallery.setOnClickListener      { launchGallery() }
        findViewById<View>(R.id.btnTradingView)?.setOnClickListener {
            tradingViewLauncher.launch(Intent(this, TradingViewCaptureActivity::class.java))
        }
        btnScan.setOnClickListener         { it.tapHaptic(); Reveal.pressFeedback(it) { startScan() } }
        btnPickSymbol.setOnClickListener   { showSymbolDialog() }
        btnPickStrategy.setOnClickListener { showStrategyDialog() }
        findViewById<View>(R.id.btnPickTimeframe)?.setOnClickListener { showTimeframeDialog() }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnHistory).setOnClickListener {
            startActivity(Intent(this, AiHistoryActivity::class.java))
        }
    }

    // ─── Symbol + Strategy selection ─────────────────────────────────────

    private fun loadLastSelections() {
        selectedSymbol   = prefs.getString(KEY_SYMBOL, "") ?: ""
        selectedStrategy = ScanStrategy.resolve(this, prefs.getString(KEY_STRATEGY, null))
        selectedTimeframe = prefs.getString(KEY_TIMEFRAME, "AUTO") ?: "AUTO"
    }

    private fun refreshSelectorLabels() {
        tvSymbolValue.text   = if (selectedSymbol.isBlank()) "Auto-detect" else selectedSymbol
        tvStrategyValue.text = "${selectedStrategy.emoji}  ${selectedStrategy.displayName}"
        findViewById<TextView>(R.id.tvTimeframeValue)?.text =
            if (selectedTimeframe == "AUTO") "Auto-detect" else selectedTimeframe
        findViewById<TextView>(R.id.tvScannerTitle)?.text =
            com.mticon.mentorapp.tenant.ThemeManager.scannerName(this).uppercase()
    }

    private fun showTimeframeDialog() {
        val labels = TIMEFRAMES.map { if (it == "AUTO") "Auto-detect from chart" else it }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Chart timeframe")
            .setSingleChoiceItems(labels, TIMEFRAMES.indexOf(selectedTimeframe).coerceAtLeast(0)) { d, which ->
                selectedTimeframe = TIMEFRAMES[which]
                prefs.edit().putString(KEY_TIMEFRAME, selectedTimeframe).apply()
                refreshSelectorLabels()
                d.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also { styleDialog(it) }
    }

    /**
     * Symbol dialog — typed broker symbol with quick-pick chips and Auto-detect option.
     * Wrapped in our dark themed container so it matches the rest of the AI Scanner UI
     * instead of the default light AlertDialog look.
     */
    private fun showSymbolDialog() {
        val explanation = TextView(this).apply {
            text = "Type the EXACT symbol your broker uses.\n" +
                    "The AI will recognize it (XAUUSDm = Gold, EURUSDm = EUR/USD, etc).\n\n" +
                    "Leave blank or tap AUTO-DETECT for AI to identify the chart."
            textSize = 12f
            setTextColor(0xFFAAAAAA.toInt())
            setPadding(0, 0, 0, 16)
        }

        val input = EditText(this).apply {
            setText(selectedSymbol)
            hint = "e.g. XAUUSDm, EURUSD, BTCUSD#"
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(getColor(R.color.ai_accent_cyan))
            setHintTextColor(0xFF666666.toInt())
            textSize = 18f
            setPadding(40, 30, 40, 30)
        }

        val suggestionsLabel = TextView(this).apply {
            text = "QUICK PICK"
            textSize = 10f
            letterSpacing = 0.2f
            setTextColor(getColor(R.color.ai_accent_cyan))
            setPadding(0, 20, 0, 8)
        }

        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        TradingPairs.SUGGESTIONS.forEach { sym ->
            val chip = TextView(this).apply {
                text     = sym
                textSize = 12f
                setTextColor(getColor(R.color.ai_accent_cyan))
                setPadding(28, 12, 28, 12)
                background = getDrawable(R.drawable.bg_ai_pill_cyan)
                isClickable = true
                isFocusable = true
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).also { it.setMargins(0, 0, 12, 0) }
                layoutParams = lp
                setOnClickListener {
                    input.setText(sym)
                    input.setSelection(sym.length)
                }
            }
            chipRow.addView(chip)
        }

        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 24, 56, 0)
            addView(explanation)
            addView(input)
            addView(suggestionsLabel)
            addView(chipScroll)
        }

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_NoActionBar)
            .setTitle("Trading Symbol")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                selectedSymbol = input.text.toString().trim().uppercase()
                prefs.edit().putString(KEY_SYMBOL, selectedSymbol).apply()
                refreshSelectorLabels()
            }
            .setNeutralButton("Auto-detect") { _, _ ->
                selectedSymbol = ""
                prefs.edit().putString(KEY_SYMBOL, "").apply()
                refreshSelectorLabels()
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also { dialog ->
                styleDialog(dialog)
                dialog.window?.setBackgroundDrawableResource(R.drawable.bg_strategy_dialog)
                val w = (resources.displayMetrics.widthPixels * 0.92f).toInt()
                dialog.window?.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
    }

    /**
     * Custom dark-themed strategy picker — replaces the stock setSingleChoiceItems
     * dialog. Each strategy is rendered as a glowing card with emoji icon, name,
     * tagline, and a cyan tick indicator on the selected one.
     */
    private fun showStrategyDialog() {
        val view      = layoutInflater.inflate(R.layout.dialog_strategy_picker, null)
        val container = view.findViewById<LinearLayout>(R.id.layoutStrategies)
        val btnCancel = view.findViewById<TextView>(R.id.btnCancel)

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_NoActionBar)
            .setView(view)
            .create()

        // Make the dialog window itself transparent so our rounded background shows through.
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        // Build a card per strategy
        val cardViews = mutableListOf<View>()
        ScanStrategy.available(this).forEachIndexed { index, strategy ->
            val card = layoutInflater.inflate(R.layout.item_strategy_card, container, false)

            card.findViewById<TextView>(R.id.tvIcon).text    = strategy.emoji
            card.findViewById<TextView>(R.id.tvName).text    = strategy.displayName
            card.findViewById<TextView>(R.id.tvTagline).text = strategy.tagline

            val indicatorFrame = card.findViewById<View>(R.id.indicatorFrame)
            val indicatorTick  = card.findViewById<TextView>(R.id.indicatorTick)

            // Initial selected state
            val isSelected = strategy == selectedStrategy
            card.isSelected = isSelected
            indicatorFrame.setBackgroundResource(
                if (isSelected) R.drawable.bg_strategy_check_on
                else            R.drawable.bg_strategy_check_off
            )
            indicatorTick.visibility = if (isSelected) View.VISIBLE else View.GONE

            card.setOnClickListener {
                // Update visual selection across all cards immediately
                cardViews.forEachIndexed { i, c ->
                    val ind    = c.findViewById<View>(R.id.indicatorFrame)
                    val tick   = c.findViewById<TextView>(R.id.indicatorTick)
                    val active = i == index
                    c.isSelected = active
                    ind.setBackgroundResource(
                        if (active) R.drawable.bg_strategy_check_on
                        else        R.drawable.bg_strategy_check_off
                    )
                    tick.visibility = if (active) View.VISIBLE else View.GONE
                }

                // Save and auto-close so the user sees the tick land before dismiss
                selectedStrategy = strategy
                prefs.edit().putString(KEY_STRATEGY, selectedStrategy.key).apply()
                refreshSelectorLabels()
                card.postDelayed({ dialog.dismiss() }, 180)
            }

            container.addView(card)
            cardViews.add(card)
        }

        btnCancel.setOnClickListener { dialog.dismiss() }

        dialog.show()

        // Constrain the dialog width so it doesn't stretch full-screen on tablets
        val widthPx = (resources.displayMetrics.widthPixels * 0.92f).toInt()
        dialog.window?.setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun styleDialog(dialog: AlertDialog) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(getColor(R.color.ai_accent_cyan))
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(getColor(R.color.ai_ranging))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(0xFFAAAAAA.toInt())
    }

    // ─── Camera / Gallery ────────────────────────────────────────────────

    private fun checkCameraPermissionAndLaunch() {
        when {
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED -> launchCamera()
            ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA) -> {
                UiFeedback.info(this, "Camera permission needed to take chart photos.")
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), CAMERA_PERMISSION_REQUEST)
            }
            else -> ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), CAMERA_PERMISSION_REQUEST)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_PERMISSION_REQUEST) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) launchCamera()
            else UiFeedback.error(this, "Camera denied. Use Gallery instead.")
        }
    }

    private fun launchCamera() {
        try {
            val photoFile = File.createTempFile("ai_chart_", ".jpg", cacheDir)
            tempPhotoUri  = FileProvider.getUriForFile(this, "$packageName.provider", photoFile)
            cameraLauncher.launch(tempPhotoUri!!)
        } catch (e: Exception) {
            toast("Could not open camera: ${e.message}")
        }
    }

    private fun launchGallery() {
        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun handleImageUri(uri: Uri) {
        layoutPlaceholder.isVisible = false
        imgPreview.isVisible        = true
        imgPreview.setImageURI(uri)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    android.graphics.ImageDecoder.decodeBitmap(
                        android.graphics.ImageDecoder.createSource(contentResolver, uri)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(contentResolver, uri)
                }
                val resized = resizeBitmap(bmp, IMAGE_MAX_PX)
                val out     = ByteArrayOutputStream()
                resized.compress(Bitmap.CompressFormat.JPEG, 80, out)
                selectedBase64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                withContext(Dispatchers.Main) { setScanButtonReady(true) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { toast("Failed to load image: ${e.message}") }
            }
        }
    }

    private fun resizeBitmap(src: Bitmap, maxPx: Int): Bitmap {
        val w = src.width; val h = src.height
        if (w <= maxPx && h <= maxPx) return src
        return if (w >= h) {
            Bitmap.createScaledBitmap(src, maxPx, (h * maxPx.toFloat() / w).toInt(), true)
        } else {
            Bitmap.createScaledBitmap(src, (w * maxPx.toFloat() / h).toInt(), maxPx, true)
        }
    }

    // ─── Scan ────────────────────────────────────────────────────────────

    /**
     * Entry point — before running the scan, make sure a trading symbol is set
     * if the user wants the auto-execute feature to work. If they don't set one,
     * scan still runs (analysis-only mode) but they know the trade-off.
     */
    private fun startScan() {
        val b64 = selectedBase64 ?: run {
            toast("Please select a chart image first")
            return
        }

        if (selectedSymbol.isBlank()) {
            showSymbolPromptBeforeScan(b64)
            return
        }

        performScan(b64)
    }

    /**
     * Pre-scan dialog: warns the user that no symbol is set, explains why this
     * matters for auto-execute, and offers three paths forward.
     */
    private fun showSymbolPromptBeforeScan(b64: String) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_NoActionBar)
            .setTitle("Which Symbol Are You Analysing?")
            .setMessage(
                "No symbol is selected.\n\n" +
                        "The AI can still analyse this chart, but to AUTO-EXECUTE the " +
                        "trade on your broker app afterwards, it needs to know the EXACT " +
                        "symbol you're trading (e.g. XAUUSDm for Gold, EURUSDm for EUR/USD).\n\n" +
                        "Tap ENTER SYMBOL to set it now, or SCAN ANYWAY for analysis only " +
                        "(execute button won't run without a symbol)."
            )
            .setPositiveButton("Enter Symbol") { _, _ -> showInlineSymbolPromptThenScan(b64) }
            .setNeutralButton("Scan Anyway") { _, _ -> performScan(b64) }
            .setNegativeButton("Cancel", null)
            .show()
            .also { dialog ->
                styleDialog(dialog)
                dialog.window?.setBackgroundDrawableResource(R.drawable.bg_strategy_dialog)
                val w = (resources.displayMetrics.widthPixels * 0.92f).toInt()
                dialog.window?.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
    }

    /**
     * Inline symbol entry dialog with quick-pick chips. On confirm, the symbol
     * is saved to prefs and the scan kicks off immediately — no need to tap
     * Scan again.
     */
    private fun showInlineSymbolPromptThenScan(b64: String) {
        val explanation = TextView(this).apply {
            text = "Type the EXACT symbol your broker uses for this chart.\n\n" +
                    "Examples: XAUUSDm (Gold), EURUSDm (EUR/USD), BTCUSD#, US30, NAS100"
            textSize = 12f
            setTextColor(0xFFAAAAAA.toInt())
            setPadding(0, 0, 0, 16)
        }

        val input = EditText(this).apply {
            hint = "e.g. XAUUSDm"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(getColor(R.color.ai_accent_cyan))
            setHintTextColor(0xFF666666.toInt())
            textSize = 20f
            setPadding(40, 30, 40, 30)
        }

        val suggestionsLabel = TextView(this).apply {
            text = "QUICK PICK"
            textSize = 10f
            letterSpacing = 0.2f
            setTextColor(getColor(R.color.ai_accent_cyan))
            setPadding(0, 20, 0, 8)
        }

        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        TradingPairs.SUGGESTIONS.forEach { sym ->
            val chip = TextView(this).apply {
                text = sym
                textSize = 12f
                setTextColor(getColor(R.color.ai_accent_cyan))
                setPadding(28, 12, 28, 12)
                background = getDrawable(R.drawable.bg_ai_pill_cyan)
                isClickable = true
                isFocusable = true
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).also { it.setMargins(0, 0, 12, 0) }
                layoutParams = lp
                setOnClickListener {
                    input.setText(sym)
                    input.setSelection(sym.length)
                }
            }
            chipRow.addView(chip)
        }
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 24, 56, 0)
            addView(explanation)
            addView(input)
            addView(suggestionsLabel)
            addView(chipScroll)
        }

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_NoActionBar)
            .setTitle("Symbol to Trade")
            .setView(container)
            .setPositiveButton("Save & Scan") { _, _ ->
                val sym = input.text.toString().trim().uppercase()
                if (sym.isBlank()) {
                    toast("Symbol cannot be empty. Tap Cancel and use Scan Anyway for analysis only.")
                    return@setPositiveButton
                }
                selectedSymbol = sym
                prefs.edit().putString(KEY_SYMBOL, selectedSymbol).apply()
                refreshSelectorLabels()
                performScan(b64)
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also { dialog ->
                styleDialog(dialog)
                dialog.window?.setBackgroundDrawableResource(R.drawable.bg_strategy_dialog)
                val w = (resources.displayMetrics.widthPixels * 0.92f).toInt()
                dialog.window?.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
    }

    /**
     * Actual scan execution — extracted so it can be called from either the
     * normal path (symbol already set) or the inline-prompt path (symbol just
     * set by the user).
     */
    private fun performScan(b64: String) {
        if (scanInFlight) return

        // The server is the authority on balance; the cache only saves a
        // pointless round trip when we already know the student is empty.
        if (scanManager.knownEmpty()) {
            openStore("You have no scans left with ${com.mticon.mentorapp.tenant.ThemeManager.appName(this)}.")
            return
        }

        lifecycleScope.launch {
            val symLabel = if (selectedSymbol.isBlank()) "" else " · $selectedSymbol"
            scanInFlight = true
            showLoading(true, "Analysing$symLabel with ${selectedStrategy.displayName}…")

            try {
                val outcome = ScanApiClient.analyze(
                    context = this@AiChartScanActivity,
                    imageBase64 = b64,
                    strategy = selectedStrategy,
                    symbol = selectedSymbol.ifBlank { "AUTO" },
                    timeframe = selectedTimeframe
                )
                refreshScanCounter()

                if (outcome.balance == 0) {
                    UiFeedback.info(
                        this@AiChartScanActivity,
                        "That was your last scan. Top up in the Scan Store to keep scanning."
                    )
                }

                startActivity(
                    Intent(this@AiChartScanActivity, AiResultActivity::class.java)
                        .putExtra(AiResultActivity.EXTRA_RESULT,     outcome.result)
                        .putExtra(AiResultActivity.EXTRA_SAVE_TO_DB, true)
                        .putExtra(AiResultActivity.EXTRA_SYMBOL,     selectedSymbol)
                )
                // The result rises over the scan screen instead of sliding in
                // from the side, so it reads as the answer surfacing.
                overridePendingTransition(R.anim.ai_slide_up_in, R.anim.ai_hold)

            } catch (e: ScanApiClient.ScanError.NoBalance) {
                scanManager.setCachedBalance(0)
                refreshScanCounter()
                openStore(e.message ?: "You have no scans left.")
            } catch (e: ScanApiClient.ScanError) {
                AlertDialog.Builder(this@AiChartScanActivity)
                    .setTitle(
                        when (e) {
                            is ScanApiClient.ScanError.MentorKeyLimit -> "Scanner busy"
                            is ScanApiClient.ScanError.MentorKeyInvalid -> "Scanner unavailable"
                            is ScanApiClient.ScanError.Unreachable -> "No connection"
                            else -> "Scan failed"
                        }
                    )
                    .setMessage(
                        (e.message ?: "The scan failed.") +
                            if (e is ScanApiClient.ScanError.NoBalance) "" else "\n\nNo scan was charged."
                    )
                    .setPositiveButton("OK", null)
                    .apply {
                        if (e is ScanApiClient.ScanError.MentorKeyInvalid) {
                            com.mticon.mentorapp.tenant.TenantRepository.current(this@AiChartScanActivity)
                                ?.whatsappUrl("Hi, the AI scanner in the app says it isn't set up.")
                                ?.let { url ->
                                    setNeutralButton("WhatsApp mentor") { _, _ ->
                                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    }
                                }
                        }
                    }
                    .show()
                    .also { styleDialog(it) }
            } catch (e: Exception) {
                toast(e.message ?: "Scan failed")
            } finally {
                scanInFlight = false
                showLoading(false)
            }
        }
    }

    private fun openStore(reason: String) {
        startActivity(
            Intent(this, com.mticon.mentorapp.store.ScanStoreActivity::class.java)
                .putExtra(com.mticon.mentorapp.store.ScanStoreActivity.EXTRA_REASON, reason)
        )
    }

    private fun refreshScanCounter() {
        renderBalance(scanManager.cachedBalance())
        lifecycleScope.launch {
            runCatching { scanManager.refreshBalance() }
                .onSuccess { renderBalance(it.scans) }
        }
    }

    private fun renderBalance(balance: Int) {
        tvFreeScansLabel.text = "SCANS LEFT"
        when {
            balance < 0 -> {
                tvFreeScansCount.text = "—"
                tvFreeScansCount.setTextColor(getColor(R.color.ai_text_secondary))
                tvFreeScansCount.setOnClickListener { openStore("") }
            }
            balance == 0 -> {
                tvFreeScansCount.text = "TOP UP →"
                tvFreeScansCount.setTextColor(getColor(R.color.ai_bearish))
                tvFreeScansCount.setOnClickListener { openStore("") }
            }
            else -> {
                tvFreeScansCount.text = if (balance == 1) "Last scan" else "$balance scans"
                tvFreeScansCount.setTextColor(
                    getColor(if (balance <= 2) R.color.ai_ranging else R.color.ai_accent_cyan)
                )
                tvFreeScansCount.setOnClickListener { openStore("") }
            }
        }
    }

    private fun setScanButtonReady(ready: Boolean) {
        btnScan.alpha       = if (ready) 1f else 0.4f
        btnScan.isEnabled   = ready
        tvScanBtnLabel.text = if (ready) "⬡  SCAN CHART" else "⬡  SELECT A CHART FIRST"
    }

    /**
     * Shows the scanning state.
     *
     * Also runs the radar sweep over the user's chart and rolls a set of stage
     * captions. The captions are timed, not reported — the vision API gives no
     * progress signal, so they describe the phases the request genuinely goes
     * through rather than pretending to measure it. They never claim completion;
     * the real result replaces them.
     */
    private fun showLoading(show: Boolean, msg: String = "") {
        loadingOverlay.isVisible = show
        tvLoading.text           = msg
        scanRadar.isScanning     = show

        stageJob?.cancel()
        if (!show) {
            tvLoadingStage.text = ""
            return
        }

        stageJob = lifecycleScope.launch {
            val stages = listOf(
                "Reading candles and structure",
                "Locating support and resistance",
                "Matching patterns",
                "Checking risk and reward",
                "Still working — busy models can take a moment"
            )
            for ((index, stage) in stages.withIndex()) {
                tvLoadingStage.text = stage
                tvLoadingStage.alpha = 0f
                tvLoadingStage.animate().alpha(1f).setDuration(220).start()
                // The last caption stays put rather than looping, so a slow scan
                // does not appear to restart from the beginning.
                if (index == stages.lastIndex) break
                delay(1800)
            }
        }
    }

    /**
     * Every existing call site routes through here, so pointing it at the
     * Snackbar upgrades the whole screen in one edit. Errors get the red
     * treatment automatically — the scanner's failures are almost always
     * network or quota, and both read better in a bar that stays put.
     */
    private fun toast(msg: String) {
        val lower = msg.lowercase()
        when {
            listOf("fail", "error", "no ", "unable", "invalid", "denied").any { it in lower } ->
                UiFeedback.error(this, msg)
            listOf("✅", "success", "saved", "executed").any { it in lower } ->
                UiFeedback.success(this, msg)
            else -> UiFeedback.info(this, msg)
        }
    }
}