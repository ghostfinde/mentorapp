package com.mticon.mentorapp.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.mticon.mentorapp.R
import com.mticon.mentorapp.tenant.HomeDesign
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.ui.HomeStyler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import com.mticon.mentorapp.utils.Reveal
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.tapHaptic
import com.mticon.mentorapp.utils.ThemeHelper
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

class AiChartScanActivity : AppCompatActivity() {

    private val TAG = "AiChartScan"

    // ─── Existing views ──────────────────────────────────────────────────
    private val colours by lazy {
        val palette = ThemeHelper.colors(this)
        if (ThemeManager.layout(this).design == HomeDesign.SMART) palette else palette.copy(
            background = getColor(R.color.ai_bg_dark),
            cardBackground = getColor(R.color.ai_card_bg),
            textSecondary = getColor(R.color.ai_text_secondary)
        )
    }
    private val accentInk by lazy { ColorUtils.blendARGB(colours.primary, Color.WHITE, 0.55f) }

    private lateinit var tvFreeScansLabel: TextView
    private lateinit var imgPreview: ImageView
    private lateinit var layoutPlaceholder: LinearLayout
    private lateinit var btnScan: MaterialButton
    private lateinit var loadingOverlay: View
    private lateinit var progressBar: ProgressBar
    private lateinit var tvLoading: TextView
    private lateinit var tvLoadingStage: TextView
    private var imageLoadJob: Job? = null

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

        private val TIMEFRAMES = chartTimeframeNames.keys.toList()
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
        styleScreen()
        applyWindowInsets()
        setupClickListeners()
        refreshScanCounter()
        refreshSelectorLabels()
        setScanButtonReady(false)
        if (savedInstanceState == null) {
            Reveal.stagger(findViewById(R.id.scanCandlestickArtwork), liftDp = 6f, durationMs = 250)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshScanCounter()
    }

    private fun applyWindowInsets() {
        val header = findViewById<View>(R.id.scanHero)
        val content = findViewById<View>(R.id.scanContent)
        val root = findViewById<View>(R.id.scanRoot)
        val contentBottom = content.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            root.updatePadding(left = bars.left, right = bars.right)
            header.updatePadding(top = bars.top)
            content.updatePadding(bottom = contentBottom + bars.bottom)
            insets
        }
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = colours.background
        ViewCompat.requestApplyInsets(root)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun scanSurface(fill: Int, outlined: Boolean = false) = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(fill)
        if (outlined) setStroke(dp(1), ColorUtils.blendARGB(fill, Color.WHITE, 0.13f))
    }

    private fun styleScreen() {
        findViewById<View>(R.id.scanRoot).setBackgroundColor(colours.background)
        listOf(R.id.tvScannerTitle, R.id.scanPlaceholderText, R.id.scanSettingsHeading).forEach { id ->
            ViewCompat.setAccessibilityHeading(findViewById(id), true)
        }
        listOf(R.id.scanBalance, R.id.scanSettings, R.id.scanImageCard, R.id.scanLoadingCard).forEach { id ->
            val view = findViewById<View>(id)
            view.background = scanSurface(colours.cardBackground, outlined = id == R.id.scanImageCard)
            if (id == R.id.scanImageCard) view.clipToOutline = true
        }
        findViewById<MaterialButton>(R.id.btnBack).styleScanButton(Color.WHITE)
        listOf(R.id.btnHistory, R.id.btnBuyScans).forEach { id ->
            findViewById<MaterialButton>(id).styleScanButton(accentInk)
        }
        listOf(R.id.btnTakePhoto, R.id.btnChooseGallery).forEach { id ->
            findViewById<MaterialButton>(id).styleScanButton(Color.WHITE, colours.cardBackground, outlined = true)
        }
        listOf(btnPickSymbol, btnPickStrategy, findViewById<View>(R.id.btnPickTimeframe)).forEach { row ->
            HomeStyler.smartFeedback(row, dp(10).toFloat())
        }
        listOf(R.id.tvSymbolValue, R.id.tvStrategyValue, R.id.tvTimeframeValue, R.id.scanEducationNotice,
            R.id.tvLoadingStage, R.id.scanPlaceholderHint).forEach { id ->
            findViewById<TextView>(id).setTextColor(colours.textSecondary)
        }
        listOf(R.id.scanSymbolIcon, R.id.scanStrategyIcon, R.id.scanTimeframeIcon).forEach { id ->
            findViewById<ImageView>(id).imageTintList = ColorStateList.valueOf(accentInk)
        }
        progressBar.indeterminateTintList = ColorStateList.valueOf(accentInk)
    }

    private fun MaterialButton.styleScanButton(ink: Int, fill: Int = Color.TRANSPARENT, outlined: Boolean = false) {
        setTextColor(ink)
        iconTint = ColorStateList.valueOf(ink)
        backgroundTintList = ColorStateList.valueOf(fill)
        if (outlined) {
            strokeWidth = dp(1)
            strokeColor = ColorStateList.valueOf(ColorUtils.blendARGB(fill, Color.WHITE, 0.13f))
        }
        HomeStyler.smartFeedback(this, dp(12).toFloat(), ink)
    }

    private fun bindViews() {
        tvFreeScansLabel  = findViewById(R.id.tvFreeScansLabel)
        imgPreview        = findViewById(R.id.imgChartPreview)
        layoutPlaceholder = findViewById(R.id.layoutImagePlaceholder)
        btnScan           = findViewById(R.id.btnScanChart)
        loadingOverlay    = findViewById(R.id.loadingOverlay)
        progressBar       = findViewById(R.id.progressBarScan)
        tvLoading         = findViewById(R.id.tvLoadingMessage)
        tvLoadingStage    = findViewById(R.id.tvLoadingStage)

        btnPickSymbol     = findViewById(R.id.btnPickSymbol)
        tvSymbolValue     = findViewById(R.id.tvSymbolValue)
        btnPickStrategy   = findViewById(R.id.btnPickStrategy)
        tvStrategyValue   = findViewById(R.id.tvStrategyValue)
    }

    private fun setupClickListeners() {
        findViewById<View>(R.id.btnTakePhoto).setOnClickListener { checkCameraPermissionAndLaunch() }
        findViewById<View>(R.id.btnChooseGallery).setOnClickListener { launchGallery() }
        findViewById<View>(R.id.btnBuyScans).setOnClickListener { openStore("") }
        findViewById<View>(R.id.btnOpenChart).setOnClickListener {
            tradingViewLauncher.launch(Intent(this, TradingViewCaptureActivity::class.java))
        }
        btnScan.setOnClickListener { it.tapHaptic(); startScan() }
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
        selectedTimeframe = prefs.getString(KEY_TIMEFRAME, null)?.takeIf { it in TIMEFRAMES } ?: "AUTO"
    }

    private fun refreshSelectorLabels() {
        tvSymbolValue.text = selectedSymbol.ifBlank { getString(R.string.scanner_detect_automatically) }
        tvStrategyValue.text = selectedStrategy.nameForDisplay
        findViewById<TextView>(R.id.tvTimeframeValue).text = if (selectedTimeframe == "AUTO") {
            getString(R.string.scanner_detect_automatically)
        } else {
            chartTimeframeName(selectedTimeframe)
        }

        val scannerName = ThemeManager.scannerName(this)
        findViewById<TextView>(R.id.tvScannerTitle).text = if (scannerName.equals("AI Chart Scanner", ignoreCase = true)) {
            getString(R.string.scanner_title)
        } else {
            scannerName
        }
    }

    private fun showTimeframeDialog() {
        val labels = TIMEFRAMES.map { key ->
            if (key == "AUTO") getString(R.string.scanner_detect_automatically) else chartTimeframeName(key)
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.scanner_timeframe)
            .setSingleChoiceItems(labels, TIMEFRAMES.indexOf(selectedTimeframe)) { dialog, which ->
                selectedTimeframe = TIMEFRAMES[which]
                prefs.edit().putString(KEY_TIMEFRAME, selectedTimeframe).apply()
                refreshSelectorLabels()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also(::styleDialog)
    }

    private fun showSymbolDialog(scanImage: String? = null) {
        val explanation = TextView(this).apply {
            text = if (scanImage == null) {
                "Enter the exact symbol from your broker, or let the scanner identify it."
            } else {
                "Enter the exact symbol from your broker if you want to place a trade from the result."
            }
            textSize = 14f
            setTextColor(colours.textSecondary)
        }
        val input = EditText(this).apply {
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            hint = "For example, XAUUSDm"
            setText(selectedSymbol)
            setSelection(text.length)
            setTextColor(Color.WHITE)
            setHintTextColor(colours.textSecondary)
            backgroundTintList = ColorStateList.valueOf(colours.textSecondary)
        }
        val suggestions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            TradingPairs.SUGGESTIONS.forEach { symbol ->
                val option = TextView(context).apply {
                    text = symbol
                    textSize = 13f
                    gravity = android.view.Gravity.CENTER
                    minHeight = dp(48)
                    setPadding(dp(10), 0, dp(10), 0)
                    setTextColor(accentInk)
                    background = scanSurface(colours.background)
                    isFocusable = true
                    HomeStyler.smartFeedback(this, dp(12).toFloat())
                    setOnClickListener {
                        input.setText(symbol)
                        input.setSelection(symbol.length)
                    }
                }
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                addView(option, params)
            }
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(6), dp(20), 0)
            addView(explanation)
            addView(input)
            addView(HorizontalScrollView(context).apply { addView(suggestions) })
        }

        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.scanner_trading_symbol)
            .setView(container)
            .setPositiveButton(if (scanImage == null) "Save symbol" else "Save and scan", null)
            .setNegativeButton("Cancel", null)
        if (scanImage == null) {
            builder.setNeutralButton(R.string.scanner_detect_automatically) { _, _ -> saveSymbol("") }
        }
        val dialog = builder.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val symbol = input.text.toString().trim().uppercase()
            if (symbol.isBlank() && scanImage != null) {
                input.error = "Enter a trading symbol."
                input.requestFocus()
            } else {
                saveSymbol(symbol)
                dialog.dismiss()
                if (scanImage != null) performScan(scanImage)
            }
        }
    }

    private fun saveSymbol(symbol: String) {
        selectedSymbol = symbol
        prefs.edit().putString(KEY_SYMBOL, symbol).apply()
        refreshSelectorLabels()
    }

    private fun showStrategyDialog() {
        val strategies = ScanStrategy.available(this)
        val labels = strategies.map { strategy ->
            "${strategy.nameForDisplay}\n${strategy.tagline.replace("FVGs", "fair value gaps").replace(" + ", " and ")}"
        }
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_single_choice, labels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                return (super.getView(position, convertView, parent) as TextView).apply {
                    setSingleLine(false)
                    minHeight = dp(56)
                    setPadding(dp(16), dp(8), dp(12), dp(8))
                    setTextColor(Color.WHITE)
                    textSize = 14f
                }
            }
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.scanner_strategy)
            .setSingleChoiceItems(adapter, strategies.indexOfFirst { it.key == selectedStrategy.key }) { dialog, which ->
                selectedStrategy = strategies[which]
                prefs.edit().putString(KEY_STRATEGY, selectedStrategy.key).apply()
                refreshSelectorLabels()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
            .also(::styleDialog)
    }

    private fun styleDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(InsetDrawable(scanSurface(colours.cardBackground), dp(12)))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(accentInk)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(accentInk)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(colours.textSecondary)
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
        imageLoadJob?.cancel()
        selectedBase64 = null
        setScanButtonReady(false)
        imgPreview.isVisible = false
        layoutPlaceholder.isVisible = true
        val placeholder = findViewById<TextView>(R.id.scanPlaceholderText)
        placeholder.text = "Preparing chart image…"

        imageLoadJob = lifecycleScope.launch {
            try {
                val (preview, encoded) = withContext(Dispatchers.IO) {
                    val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        android.graphics.ImageDecoder.decodeBitmap(
                            android.graphics.ImageDecoder.createSource(contentResolver, uri)
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        MediaStore.Images.Media.getBitmap(contentResolver, uri)
                    }
                    val resized = resizeBitmap(bitmap, IMAGE_MAX_PX)
                    val output = ByteArrayOutputStream()
                    resized.compress(Bitmap.CompressFormat.JPEG, 80, output)
                    resized to Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                }
                selectedBase64 = encoded
                imgPreview.setImageBitmap(preview)
                layoutPlaceholder.isVisible = false
                imgPreview.isVisible = true
                setScanButtonReady(true)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                placeholder.setText(R.string.scanner_image_empty)
                toast("Could not load the chart image. Choose another image.")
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
        if (scanInFlight) return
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

    private fun showSymbolPromptBeforeScan(b64: String) {
        AlertDialog.Builder(this)
            .setTitle("Choose a trading symbol")
            .setMessage(
                "You can analyse the chart now. To place a trade from the result, enter the exact symbol your broker uses."
            )
            .setPositiveButton("Enter symbol") { _, _ -> showSymbolDialog(b64) }
            .setNeutralButton("Scan for analysis only") { _, _ -> performScan(b64) }
            .setNegativeButton("Cancel", null)
            .show()
            .also(::styleDialog)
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
            showLoading(true, "Analysing$symLabel with ${selectedStrategy.nameForDisplay}…")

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
                        "That was your last scan. Buy more scans in the Scan Store to keep scanning."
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
        tvFreeScansLabel.text = if (balance < 0) {
            getString(R.string.scanner_balance_unknown)
        } else {
            getString(R.string.scanner_balance, balance)
        }
    }

    private fun setScanButtonReady(ready: Boolean) {
        val fill = if (ready) colours.primary else colours.cardBackground
        val actionInk = if (ColorUtils.calculateContrast(Color.WHITE, colours.primary) >= 4.5) Color.WHITE else Color.BLACK
        btnScan.isEnabled = ready
        btnScan.styleScanButton(if (ready) actionInk else colours.textSecondary, fill)

        val openChart = findViewById<MaterialButton>(R.id.btnOpenChart)
        openChart.styleScanButton(
            ink = if (ready) accentInk else actionInk,
            fill = if (ready) colours.background else colours.primary
        )
    }

    /** These captions describe the scan in progress while the service prepares its response. */
    private fun showLoading(show: Boolean, msg: String = "") {
        loadingOverlay.isVisible = show
        tvLoading.text = msg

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