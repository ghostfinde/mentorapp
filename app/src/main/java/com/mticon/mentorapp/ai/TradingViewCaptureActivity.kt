package com.mticon.mentorapp.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.R
import com.mticon.mentorapp.utils.UiFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Live TradingView chart inside the app, so a student can scan a chart without
 * screenshotting another app and importing it from the gallery.
 *
 * Symbol and interval are driven by the native controls (the widget's own top
 * toolbar is hidden) so the timeframe we hand back to the scanner is always the
 * one actually on screen. The side drawing toolbar stays, so students can mark
 * up the chart before capturing it.
 *
 * Result: the captured chart as a JPEG in cacheDir, plus the timeframe in the
 * scanner's own notation (M15, H1…). The scan itself is NOT started here — it
 * costs a scan credit, so the student confirms it on the scan screen.
 */
class TradingViewCaptureActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_IMAGE_URI = "tv_image_uri"
        const val EXTRA_TIMEFRAME = "tv_timeframe"
        const val EXTRA_TV_SYMBOL = "tv_symbol"

        private const val PREF_NAME = "ai_scanner_prefs"
        private const val KEY_TV_SYMBOL = "tv_symbol"
        private const val KEY_TV_INTERVAL = "tv_interval"
        private const val DEFAULT_SYMBOL = "OANDA:XAUUSD"
        private const val DEFAULT_INTERVAL = "15"

        /** TradingView interval → label shown on chip → scanner timeframe. */
        private val INTERVALS = listOf(
            Triple("1", "1m", "M1"),
            Triple("5", "5m", "M5"),
            Triple("15", "15m", "M15"),
            Triple("30", "30m", "M30"),
            Triple("60", "1H", "H1"),
            Triple("240", "4H", "H4"),
            Triple("D", "1D", "D1"),
            Triple("W", "1W", "W1"),
        )

        private val QUICK_SYMBOLS = listOf(
            "OANDA:XAUUSD", "FX:EURUSD", "FX:GBPUSD", "FX:USDJPY",
            "OANDA:US30USD", "OANDA:NAS100USD", "BITSTAMP:BTCUSD", "BITSTAMP:ETHUSD"
        )

        /** Keeps a typed symbol safe to drop into the widget's JS string. */
        private fun sanitizeSymbol(raw: String): String =
            raw.trim().uppercase().filter { it.isLetterOrDigit() || it in ":._!-" }
    }

    private lateinit var webView: WebView
    private lateinit var etSymbol: EditText
    private lateinit var intervalRow: LinearLayout
    private lateinit var btnCapture: View
    private lateinit var tvCaptureLabel: TextView
    private lateinit var tvLoading: TextView

    private val prefs by lazy { getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) }

    private var symbol = DEFAULT_SYMBOL
    private var interval = DEFAULT_INTERVAL
    private var capturing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tradingview_capture)

        symbol = prefs.getString(KEY_TV_SYMBOL, DEFAULT_SYMBOL) ?: DEFAULT_SYMBOL
        interval = prefs.getString(KEY_TV_INTERVAL, DEFAULT_INTERVAL)
            ?.takeIf { iv -> INTERVALS.any { it.first == iv } } ?: DEFAULT_INTERVAL

        webView = findViewById(R.id.tvWebView)
        etSymbol = findViewById(R.id.etTvSymbol)
        intervalRow = findViewById(R.id.tvIntervalRow)
        btnCapture = findViewById(R.id.btnTvCapture)
        tvCaptureLabel = findViewById(R.id.tvCaptureLabel)
        tvLoading = findViewById(R.id.tvChartLoading)

        applyWindowInsets()
        setupWebView()
        buildIntervalChips()
        buildSymbolChips()

        etSymbol.setText(symbol)
        etSymbol.setOnEditorActionListener { _, actionId, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_GO || enter) { applyTypedSymbol(); true } else false
        }
        findViewById<View>(R.id.btnTvGo).setOnClickListener { applyTypedSymbol() }
        findViewById<View>(R.id.btnTvBack).setOnClickListener { finish() }
        btnCapture.setOnClickListener { captureChart() }

        loadChart()
    }

    private fun applyWindowInsets() {
        val root = findViewById<View>(R.id.tvRoot)
        val top = root.paddingTop
        val bottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            v.updatePadding(top = top + bars.top, bottom = bottom + bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        webView.setBackgroundColor(getColor(R.color.ai_bg_dark))
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                // tv.js still has to draw after the page finishes; a short delay
                // keeps students from capturing an empty frame.
                view?.postDelayed({
                    tvLoading.visibility = View.GONE
                    setCaptureReady(true)
                }, 1200)
            }

            // Links inside the widget (e.g. the TradingView logo) open in the
            // browser instead of replacing the chart in this WebView.
            override fun shouldOverrideUrlLoading(
                view: WebView?, request: android.webkit.WebResourceRequest?
            ): Boolean {
                val url = request?.url ?: return false
                if (request.isForMainFrame) {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
                    return true
                }
                return false
            }
        }
    }

    private fun loadChart() {
        setCaptureReady(false)
        tvLoading.visibility = View.VISIBLE
        prefs.edit().putString(KEY_TV_SYMBOL, symbol).putString(KEY_TV_INTERVAL, interval).apply()
        refreshIntervalChips()

        val html = """
            <!DOCTYPE html>
            <html><head>
            <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
            <style>html,body{margin:0;padding:0;height:100%;background:#0B0F14;overflow:hidden}
            #tv{position:absolute;inset:0}</style>
            </head><body>
            <div id="tv"></div>
            <script src="https://s3.tradingview.com/tv.js"></script>
            <script>
              new TradingView.widget({
                autosize: true,
                symbol: "$symbol",
                interval: "$interval",
                timezone: "Etc/UTC",
                theme: "dark",
                style: "1",
                locale: "en",
                hide_top_toolbar: true,
                hide_side_toolbar: false,
                hide_legend: false,
                allow_symbol_change: false,
                save_image: false,
                container_id: "tv"
              });
            </script>
            </body></html>
        """.trimIndent()

        webView.loadDataWithBaseURL("https://www.tradingview.com/", html, "text/html", "utf-8", null)
    }

    private fun applyTypedSymbol() {
        val typed = sanitizeSymbol(etSymbol.text.toString())
        hideKeyboard()
        if (typed.isBlank()) {
            UiFeedback.error(this, "Enter a symbol, e.g. OANDA:XAUUSD or EURUSD")
            return
        }
        etSymbol.setText(typed)
        if (typed != symbol) {
            symbol = typed
            loadChart()
        }
    }

    private fun buildIntervalChips() {
        INTERVALS.forEach { (code, label, _) ->
            intervalRow.addView(makeChip(label) {
                if (code != interval) { interval = code; loadChart() }
            }.apply { tag = code })
        }
    }

    private fun refreshIntervalChips() {
        for (i in 0 until intervalRow.childCount) {
            val chip = intervalRow.getChildAt(i) as TextView
            val active = chip.tag == interval
            chip.alpha = if (active) 1f else 0.5f
            chip.setTypeface(null, if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }

    private fun buildSymbolChips() {
        val row = findViewById<LinearLayout>(R.id.tvSymbolRow)
        QUICK_SYMBOLS.forEach { sym ->
            row.addView(makeChip(sym.substringAfter(':')) {
                etSymbol.setText(sym)
                applyTypedSymbol()
            })
        }
    }

    private fun makeChip(label: String, onClick: () -> Unit): TextView {
        val dp = resources.displayMetrics.density
        return TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(getColor(R.color.ai_accent_cyan))
            setPadding((12 * dp).toInt(), (6 * dp).toInt(), (12 * dp).toInt(), (6 * dp).toInt())
            background = getDrawable(R.drawable.bg_ai_pill_cyan)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.marginEnd = (8 * dp).toInt() }
            setOnClickListener { onClick() }
        }
    }

    private fun setCaptureReady(ready: Boolean) {
        btnCapture.isEnabled = ready
        btnCapture.alpha = if (ready) 1f else 0.4f
        tvCaptureLabel.text = if (ready) "📸  CAPTURE CHART" else "LOADING CHART…"
    }

    // ─── Capture ─────────────────────────────────────────────────────────

    private fun captureChart() {
        if (capturing) return
        capturing = true
        setCaptureReady(false)
        grabWebView { bmp ->
            if (bmp == null) {
                capturing = false
                setCaptureReady(true)
                UiFeedback.error(this, "Could not capture the chart. Try again.")
                return@grabWebView
            }
            lifecycleScope.launch {
                val file = withContext(Dispatchers.IO) {
                    runCatching {
                        cacheDir.listFiles { f -> f.name.startsWith("tv_capture_") }?.forEach { it.delete() }
                        File(cacheDir, "tv_capture_${System.currentTimeMillis()}.jpg").also { f ->
                            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                        }
                    }.getOrNull()
                }
                capturing = false
                if (file == null) {
                    setCaptureReady(true)
                    UiFeedback.error(this@TradingViewCaptureActivity, "Could not save the capture.")
                    return@launch
                }
                val timeframe = INTERVALS.firstOrNull { it.first == interval }?.third ?: "AUTO"
                setResult(
                    RESULT_OK,
                    Intent()
                        .putExtra(EXTRA_IMAGE_URI, Uri.fromFile(file).toString())
                        .putExtra(EXTRA_TIMEFRAME, timeframe)
                        .putExtra(EXTRA_TV_SYMBOL, symbol)
                )
                finish()
            }
        }
    }

    /**
     * PixelCopy reads what is actually on screen, which is the reliable way to
     * get the chart's hardware-drawn canvas. View.draw is the pre-O fallback.
     */
    private fun grabWebView(onDone: (Bitmap?) -> Unit) {
        val w = webView.width
        val h = webView.height
        if (w == 0 || h == 0) { onDone(null); return }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val loc = IntArray(2)
            webView.getLocationInWindow(loc)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(
                    window, Rect(loc[0], loc[1], loc[0] + w, loc[1] + h), bmp,
                    { result -> onDone(if (result == PixelCopy.SUCCESS) bmp else drawFallback()) },
                    Handler(Looper.getMainLooper())
                )
            } catch (e: IllegalArgumentException) {
                onDone(drawFallback())
            }
        } else {
            onDone(drawFallback())
        }
    }

    private fun drawFallback(): Bitmap? = runCatching {
        Bitmap.createBitmap(webView.width, webView.height, Bitmap.Config.ARGB_8888).also {
            webView.draw(Canvas(it))
        }
    }.getOrNull()

    private fun hideKeyboard() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(etSymbol.windowToken, 0)
        etSymbol.clearFocus()
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }
}
