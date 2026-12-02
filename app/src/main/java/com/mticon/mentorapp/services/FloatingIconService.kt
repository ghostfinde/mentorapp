package com.mticon.mentorapp.services

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.cardview.widget.CardView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.mticon.mentorapp.MainActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.utils.NotificationActionReceiver
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.TradeLogManager
import com.mticon.mentorapp.utils.loadImageWithGlide
import com.mticon.mentorapp.views.HolographicGlowView
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.sin

class FloatingIconService : Service() {
    private val TAG = "FloatingIconService"

    private var windowManager: WindowManager? = null
    private var floatingView: View? = null
    private var popupView: View? = null
    private var moneyIcon: ImageView? = null
    private var popupCard: CardView? = null
    private var popupHeaderArea: View? = null
    private var popupProductImage: ImageView? = null
    private var eaPlatformBadge: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var popupParams: WindowManager.LayoutParams? = null

    private var colorAnimation: AnimationDrawable? = null
    private var isPopupShowing = false
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())

    private var isReceiverRegistered = false
    private var isLogReceiverRegistered = false
    private val NOTIFICATION_ID = 2001
    private val CHANNEL_ID = "floating_icon_channel"

    private var initialX: Int = 0
    private var initialY: Int = 0
    private var initialTouchX: Float = 0f
    private var initialTouchY: Float = 0f

    private var initialPopupX: Int = 0
    private var initialPopupY: Int = 0

    private var robotName: String = "Trading Robot"
    private var lastSignalInfo: String = "No signals yet"
    private var productImageUrl: String? = null
    private var productPlatform: String = "MT5"
    private var productBitmap: Bitmap? = null

    private val BASE_URL = com.mticon.mentorapp.api.ApiConfig.WEB_URL

    // Scaling and dragging variables
    private var scaleFactor = 1.0f
    private var scaleDetector: ScaleGestureDetector? = null
    private var isDraggingPopup = false
    private var isScaling = false
    private var isScrollingLog = false
    private var lastScaleTime = 0L
    private var touchDownTime = 0L
    private var popupTouchStartX = 0f
    private var popupTouchStartY = 0f

    // ============================================
    // HOLOGRAPHIC + NEON BORDER
    // ============================================
    private var floatingCard: CardView? = null
    private var holographicGlow: HolographicGlowView? = null
    private var neonBorderRing: View? = null
    private var outerHalo: View? = null
    private var neonBorderAnimator: ValueAnimator? = null
    private var popupNeonBorder: View? = null

    // Neon color palette - must match HolographicGlowView
    private val neonColors = intArrayOf(
        Color.parseColor("#00F0FF"),  // Cyan
        Color.parseColor("#FF006E"),  // Hot pink
        Color.parseColor("#3D5AFE"),  // Electric blue
        Color.parseColor("#00E676"),  // Neon green
        Color.parseColor("#FF9100"),  // Neon orange
        Color.parseColor("#E040FB"),  // Purple
        Color.parseColor("#00F0FF")   // Back to cyan
    )
    // ============================================

    // Signal log variables
    private var signalLogSection: LinearLayout? = null
    private var signalLogContainer: LinearLayout? = null
    private var signalLogCount: TextView? = null
    private var signalLogTimestamp: TextView? = null
    private var signalLogCollapseButton: ImageView? = null
    private var signalLogScrollView: ScrollView? = null
    private var logEntryCount = 0
    private var currentSignalStartTime: String? = null
    private var isLogSectionExpanded = false

    // Keywords for new signals
    private val newSignalKeywords = listOf(
        "signal", "entry", "trade opened", "buy signal", "sell signal",
        "position opened", "new trade", "order placed", "entering"
    )

    // Theme-related views
    private var statusBadgeContainer: View? = null
    private var platformBadge: TextView? = null
    private var popupRobotName: TextView? = null
    private var popupStatus: TextView? = null
    private var popupLastSignal: TextView? = null
    private var stopButton: Button? = null
    private var signalButton: Button? = null
    private var viewButton: Button? = null
    private var nameGlowUnderline: View? = null
    private var glowAnimator: ValueAnimator? = null

    companion object {
        private var instance: FloatingIconService? = null
        private const val MIN_SCALE = 0.5f
        private const val MAX_SCALE = 2.5f

        @JvmStatic
        fun start(context: Context, productName: String, productImage: String? = null, platform: String = "MT5", lastSignal: String = "No signals yet") {
            try {
                val intent = Intent(context, FloatingIconService::class.java).apply {
                    putExtra("PRODUCT_NAME", productName)
                    putExtra("PRODUCT_IMAGE", productImage)
                    putExtra("PLATFORM", platform)
                    putExtra("LAST_SIGNAL", lastSignal)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e("FloatingIconService", "Error starting service", e)
                Toast.makeText(context, "Could not display floating icon", Toast.LENGTH_SHORT).show()
            }
        }

        @JvmStatic
        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, FloatingIconService::class.java))
            } catch (e: Exception) {
                Log.e("FloatingIconService", "Error stopping service", e)
            }
        }

        fun isRunning(): Boolean = instance != null
    }

    private val signalUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == SignalListenerService.ACTION_SIGNAL_UPDATE) {
                val signalInfo = intent.getStringExtra(SignalListenerService.EXTRA_SIGNAL_INFO) ?: "No signal info"
                lastSignalInfo = formatSignalInfo(signalInfo)
                if (isPopupShowing) updatePopupInfo()
                updateNotification()
            }
        }
    }

    private fun formatSignalInfo(signalInfo: String): String {
        if (signalInfo.contains("→") || signalInfo.contains("@")) return signalInfo

        val lines = signalInfo.split("\n")
        var action = ""; var symbol = ""; var entry = ""; var tp = ""; var sl = ""

        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed.contains("BUY", ignoreCase = true) && action.isEmpty() -> {
                    action = "BUY"
                    Regex("[A-Z]{2,}[0-9]*[a-z]*").findAll(trimmed).forEach {
                        if (it.value != "BUY" && it.value != "SIGNAL") { symbol = it.value; return@forEach }
                    }
                }
                trimmed.contains("SELL", ignoreCase = true) && action.isEmpty() -> {
                    action = "SELL"
                    Regex("[A-Z]{2,}[0-9]*[a-z]*").findAll(trimmed).forEach {
                        if (it.value != "SELL" && it.value != "SIGNAL") { symbol = it.value; return@forEach }
                    }
                }
            }
            if (symbol.isEmpty()) {
                listOf(Regex("[A-Z]{2}[0-9]+[a-z]*"), Regex("[A-Z]{6}"), Regex("[A-Z]{3}[A-Z]{3}"), Regex("[A-Z]{2,}")).forEach { pattern ->
                    pattern.find(trimmed)?.let { match ->
                        if (match.value !in listOf("BUY","SELL","SIGNAL","NEW","RECEIVED") && match.value.length >= 3) {
                            symbol = match.value; return@forEach
                        }
                    }
                }
            }
            when {
                trimmed.contains("Entry", true) || trimmed.contains("Price", true) || trimmed.contains("Open", true) ->
                    Regex("[0-9]+\\.[0-9]+").find(trimmed)?.let { entry = it.value }
                trimmed.contains("TP", true) || trimmed.contains("Take Profit", true) ->
                    Regex("[0-9]+\\.[0-9]+").find(trimmed)?.let { tp = it.value }
                trimmed.contains("SL", true) || trimmed.contains("Stop Loss", true) ->
                    Regex("[0-9]+\\.[0-9]+").find(trimmed)?.let { sl = it.value }
            }
        }

        return when {
            action.isNotEmpty() && symbol.isNotEmpty() -> {
                val sb = StringBuilder("$action $symbol")
                if (entry.isNotEmpty()) sb.append(" @ $entry")
                if (tp.isNotEmpty()) sb.append(" → TP: $tp")
                if (sl.isNotEmpty()) sb.append(" | SL: $sl")
                sb.toString()
            }
            action.isNotEmpty() -> "$action Signal Detected"
            symbol.isNotEmpty() -> "Signal: $symbol"
            else -> lines.firstOrNull { it.trim().let { t -> t.isNotEmpty() && !t.startsWith(">>") && t.length > 5 &&
                    !t.contains("Opening MT", true) && !t.contains("Logging in", true) &&
                    !t.contains("Searching for", true) && !t.contains("Symbol", true) && !t.contains("found", true) } }?.trim()
                ?: "Waiting for signal..."
        }
    }

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == TradeLogManager.ACTION_NEW_LOG) {
                val message = intent.getStringExtra(TradeLogManager.EXTRA_LOG_MESSAGE) ?: return
                val typeStr = intent.getStringExtra(TradeLogManager.EXTRA_LOG_TYPE) ?: "INFO"
                val timestamp = intent.getStringExtra(TradeLogManager.EXTRA_TIMESTAMP) ?: getCurrentTime()
                val logType = try { TradeLogManager.LogType.valueOf(typeStr) } catch (e: Exception) { TradeLogManager.LogType.INFO }

                if (isNewSignal(message)) {
                    clearSignalLogs()
                    currentSignalStartTime = timestamp
                    lastSignalInfo = formatSignalInfo(message)
                    if (isPopupShowing) updatePopupInfo()
                }
                if (isLogSectionExpanded && isPopupShowing) addSignalLogEntry(message, logType, timestamp)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        scaleDetector = ScaleGestureDetector(this, ScaleListener())
        try {
            createMinimalNotificationChannel()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, createMinimalNotification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, createMinimalNotification())
            }
        } catch (e: Exception) {
            Log.e(TAG, "Critical error in onCreate", e)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        intent?.let {
            robotName = it.getStringExtra("PRODUCT_NAME") ?: "Trading Robot"
            lastSignalInfo = it.getStringExtra("LAST_SIGNAL") ?: "No signals yet"
            productImageUrl = it.getStringExtra("PRODUCT_IMAGE")
            productPlatform = it.getStringExtra("PLATFORM") ?: "MT5"
            if (!productImageUrl.isNullOrEmpty() && !productImageUrl!!.startsWith("http")) {
                productImageUrl = constructImagePath(productImageUrl)
            }
        }
        serviceScope.launch(Dispatchers.Main) {
            try {
                createNotificationChannel()
                createFloatingView()
                createPopupView()
                startNeonBorderAnimation()
                registerSignalReceiver()
                registerLogReceiver()
                loadProductImage()
                updatePopupInfo()
                updateNotification()
            } catch (e: Exception) {
                Log.e(TAG, "Error in onStartCommand", e)
                stopSelf()
            }
        }
        return START_STICKY
    }

    // ============================================
    // NEON BORDER RING ANIMATION
    // Color-cycling rim with soft outer halo
    // ============================================

    /**
     * Starts a continuous neon color-cycling animation on the border ring and halo.
     * The border ring shows a bright 3dp neon stroke that shifts through cyberpunk colors.
     * The outer halo is a softer, wider glow that pulses in alpha.
     */
    private fun startNeonBorderAnimation() {
        neonBorderAnimator?.cancel()

        // Create a smooth multi-color animator
        // Duration controls full cycle time through all colors
        neonBorderAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 6000L  // 6 seconds for full color cycle
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()

            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                val segmentCount = neonColors.size - 1
                val totalPhase = fraction * segmentCount
                val index = totalPhase.toInt().coerceIn(0, segmentCount - 1)
                val localFraction = totalPhase - index

                // Interpolate current primary color
                val currentColor = blendColors(neonColors[index], neonColors[(index + 1).coerceAtMost(neonColors.size - 1)], localFraction)

                // Secondary color (offset by 2 segments for contrast)
                val secIndex = ((index + 2) % segmentCount)
                val secondaryColor = blendColors(neonColors[secIndex], neonColors[(secIndex + 1).coerceAtMost(neonColors.size - 1)], localFraction)

                // Pulsing alpha for the border (subtle breathing effect)
                val pulseAlpha = (0.85f + 0.15f * sin(fraction * Math.PI * 4).toFloat())

                // Apply neon border ring
                applyNeonBorder(currentColor, secondaryColor, pulseAlpha)

                // Apply outer halo glow
                applyOuterHalo(currentColor, fraction)
            }
        }
        neonBorderAnimator?.start()
    }

    /**
     * Apply a gradient neon stroke to the border ring view.
     * Uses a sweep gradient for a spinning neon look.
     */
    private fun applyNeonBorder(primaryColor: Int, secondaryColor: Int, alpha: Float) {
        neonBorderRing?.let { ring ->
            val density = resources.displayMetrics.density
            val strokeWidth = (3f * density).toInt()  // 3dp neon border

            val drawable = GradientDrawable()
            drawable.shape = GradientDrawable.OVAL

            // Gradient stroke effect: primary color with bright highlight
            val brightColor = brightenColor(primaryColor, 1.4f)

            // Use sweep gradient colors for a spinning light effect
            drawable.setStroke(strokeWidth, primaryColor)

            // Inner fill: very subtle tint of the neon color for depth
            val innerTint = Color.argb(
                (25 * alpha).toInt(),
                Color.red(primaryColor),
                Color.green(primaryColor),
                Color.blue(primaryColor)
            )
            drawable.setColor(innerTint)

            ring.background = drawable
            ring.alpha = alpha

            // Also update the card's very subtle background tint
            floatingCard?.let { card ->
                val cardTint = Color.argb(
                    12,  // Very subtle
                    Color.red(primaryColor),
                    Color.green(primaryColor),
                    Color.blue(primaryColor)
                )
                card.setCardBackgroundColor(blendColors(Color.parseColor("#0A0A0A"), cardTint, 0.3f))
            }
        }
    }

    /**
     * Apply a soft glowing halo behind the border ring.
     * This creates the "light spill" effect that makes neon borders look realistic.
     */
    private fun applyOuterHalo(color: Int, fraction: Float) {
        outerHalo?.let { halo ->
            // Pulsing alpha - breathes gently
            val haloAlpha = (0.25f + 0.2f * sin(fraction * Math.PI * 3).toFloat())

            val drawable = GradientDrawable()
            drawable.shape = GradientDrawable.OVAL

            // Soft fill with the neon color
            val haloColor = Color.argb(
                (100 * haloAlpha).toInt(),
                Color.red(color),
                Color.green(color),
                Color.blue(color)
            )
            drawable.setColor(haloColor)

            // No stroke on halo - just soft fill
            halo.background = drawable
            halo.alpha = haloAlpha
        }
    }

    /**
     * Stop the neon border animation
     */
    private fun stopNeonBorderAnimation() {
        neonBorderAnimator?.cancel()
        neonBorderAnimator = null
    }

    // ============================================
    // COLOR UTILITIES
    // ============================================

    private fun blendColors(color1: Int, color2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        return Color.rgb(
            (Color.red(color1) * inv + Color.red(color2) * ratio).toInt().coerceIn(0, 255),
            (Color.green(color1) * inv + Color.green(color2) * ratio).toInt().coerceIn(0, 255),
            (Color.blue(color1) * inv + Color.blue(color2) * ratio).toInt().coerceIn(0, 255)
        )
    }

    private fun brightenColor(color: Int, factor: Float): Int {
        return Color.rgb(
            (Color.red(color) * factor).toInt().coerceIn(0, 255),
            (Color.green(color) * factor).toInt().coerceIn(0, 255),
            (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        )
    }

    // ============================================
    // END NEON BORDER
    // ============================================

    /**
     * Check if a tap at (rawX, rawY) screen coordinates hits a given view.
     * Uses getLocationOnScreen to handle any scroll/offset.
     */
    private fun isTapOnView(view: View?, rawX: Float, rawY: Float): Boolean {
        if (view == null || view.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val left = loc[0]
        val top = loc[1]
        val right = left + view.width
        val bottom = top + view.height
        return rawX >= left && rawX <= right && rawY >= top && rawY <= bottom
    }

    private fun isNewSignal(message: String): Boolean = newSignalKeywords.any { message.lowercase().contains(it) }
    private fun getCurrentTime(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())

    private fun createMinimalNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(CHANNEL_ID, "Floating Icon", NotificationManager.IMPORTANCE_LOW)
                (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
            } catch (e: Exception) { Log.e(TAG, "Error creating minimal channel", e) }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(CHANNEL_ID, "Floating Icon", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Notification for the floating trading icon"
                    setShowBadge(false)
                }
                (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
            } catch (e: Exception) { Log.e(TAG, "Error creating channel", e) }
        }
    }

    private fun createMinimalNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Trading Robot").setContentText("Initializing...")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_LOW).setOngoing(true).build()
    }

    private fun createNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(robotName).setContentText("Trading icon active")
            .setSmallIcon(R.drawable.ic_notification).setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW).setOngoing(true).build()
    }

    private fun updateNotification() {
        try { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, createNotification()) }
        catch (e: Exception) { Log.e(TAG, "Error updating notification", e) }
    }

    private fun registerSignalReceiver() {
        if (!isReceiverRegistered) {
            try {
                val filter = IntentFilter(SignalListenerService.ACTION_SIGNAL_UPDATE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.registerReceiver(this, signalUpdateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                } else { registerReceiver(signalUpdateReceiver, filter) }
                isReceiverRegistered = true
            } catch (e: Exception) { Log.e(TAG, "Error registering signal receiver", e) }
        }
    }

    private fun registerLogReceiver() {
        if (!isLogReceiverRegistered) {
            try {
                LocalBroadcastManager.getInstance(this).registerReceiver(logReceiver, IntentFilter(TradeLogManager.ACTION_NEW_LOG))
                isLogReceiverRegistered = true
            } catch (e: Exception) { Log.e(TAG, "Error registering log receiver", e) }
        }
    }

    private fun unregisterSignalReceiver() {
        if (isReceiverRegistered) {
            try { unregisterReceiver(signalUpdateReceiver); isReceiverRegistered = false }
            catch (e: Exception) { Log.e(TAG, "Error unregistering signal receiver", e) }
        }
    }

    private fun unregisterLogReceiver() {
        if (isLogReceiverRegistered) {
            try { LocalBroadcastManager.getInstance(this).unregisterReceiver(logReceiver); isLogReceiverRegistered = false }
            catch (e: Exception) { Log.e(TAG, "Error unregistering log receiver", e) }
        }
    }

    private fun createFloatingView() {
        try {
            if (floatingView != null) return
            if (!Settings.canDrawOverlays(this)) { stopSelf(); return }

            val contextThemeWrapper = ContextThemeWrapper(this, R.style.Theme_Tradelinkea)
            floatingView = LayoutInflater.from(contextThemeWrapper).inflate(R.layout.layout_floating_icon, null)
            moneyIcon = floatingView?.findViewById(R.id.floating_money_icon)

            // ============================================
            // Get holographic + neon border references
            // ============================================
            floatingCard = floatingView?.findViewById(R.id.floating_card)
            holographicGlow = floatingView?.findViewById(R.id.holographic_glow)
            neonBorderRing = floatingView?.findViewById(R.id.neon_border_ring)
            outerHalo = floatingView?.findViewById(R.id.outer_halo)
            // ============================================

            val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            }

            params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0; y = 100
            }

            // Touch listener on entire floating view (glow area + icon)
            floatingView?.setOnTouchListener(object : View.OnTouchListener {
                override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                    when (event?.action) {
                        MotionEvent.ACTION_DOWN -> {
                            params?.let { p ->
                                initialX = p.x; initialY = p.y
                                initialTouchX = event.rawX; initialTouchY = event.rawY
                            }
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            params?.let { p ->
                                p.x = initialX + (event.rawX - initialTouchX).toInt()
                                p.y = initialY + (event.rawY - initialTouchY).toInt()
                                floatingView?.let { windowManager?.updateViewLayout(it, p) }
                            }
                            return true
                        }
                        MotionEvent.ACTION_UP -> {
                            val moved = Math.abs(event.rawX - initialTouchX) > 10 || Math.abs(event.rawY - initialTouchY) > 10
                            if (!moved) togglePopup()
                            return true
                        }
                    }
                    return false
                }
            })

            floatingView?.let { view -> params?.let { p -> windowManager?.addView(view, p) } }
            Log.d(TAG, "✅ Holographic floating view with neon border created")
        } catch (e: Exception) {
            Log.e(TAG, "Error creating floating view", e)
            stopSelf()
        }
    }

    private fun createPopupView() {
        try {
            if (popupView != null) return
            if (!Settings.canDrawOverlays(this)) { stopSelf(); return }

            val contextThemeWrapper = ContextThemeWrapper(this, R.style.Base_Theme_Tradelinkea)
            popupView = LayoutInflater.from(contextThemeWrapper).inflate(R.layout.layout_floating_popup, null)

            popupView?.let { popup ->
                popupCard = popup.findViewById(R.id.popup_card)
                popupNeonBorder = popup.findViewById(R.id.popup_neon_border)
                val popupHeader = popup.findViewById<LinearLayout>(R.id.popup_header)
                popupRobotName = popup.findViewById(R.id.popup_robot_name)
                popupStatus = popup.findViewById(R.id.popup_status)
                popupLastSignal = popup.findViewById(R.id.popup_last_signal)
                stopButton = popup.findViewById(R.id.popup_stop_button)
                signalButton = popup.findViewById(R.id.popup_signal_button)
                viewButton = popup.findViewById(R.id.popup_view_button)
                popupProductImage = popup.findViewById(R.id.popup_product_image)
                platformBadge = popup.findViewById(R.id.ea_platform_badge)
                statusBadgeContainer = popup.findViewById(R.id.status_badge_container)
                nameGlowUnderline = popup.findViewById(R.id.name_glow_underline)
                popupHeaderArea = popupHeader

                signalLogSection = popup.findViewById(R.id.signal_log_section)
                signalLogContainer = popup.findViewById(R.id.signal_log_container)
                signalLogCount = popup.findViewById(R.id.signal_log_count)
                signalLogTimestamp = popup.findViewById(R.id.signal_log_timestamp)
                signalLogCollapseButton = popup.findViewById(R.id.signal_log_collapse)
                signalLogScrollView = popup.findViewById(R.id.signal_log_scroll)

                // ============================================
                // TOUCH: Dismiss when tapping outside card
                // ============================================
                // (No setOnClickListener - handled in touch handler below)

                // Prevent signal log scrolling from triggering popup drag
                signalLogScrollView?.setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            isScrollingLog = true
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            isScrollingLog = false
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    false // Let ScrollView handle normally
                }

                val metrics = DisplayMetrics()
                windowManager?.defaultDisplay?.getMetrics(metrics)
                val screenWidth = metrics.widthPixels

                val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
                }

                popupParams = WindowManager.LayoutParams(
                    (screenWidth * 0.88).toInt(),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    layoutFlag,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (screenWidth - (screenWidth * 0.88).toInt()) / 2
                    y = (metrics.heightPixels / 3)
                }

                stopButton?.setOnClickListener {
                    NotificationActionReceiver.stopService(this@FloatingIconService)
                    hidePopup(); stopSelf()
                }
                signalButton?.setOnClickListener { toggleSignalLogSection() }
                viewButton?.setOnClickListener {
                    startActivity(Intent(this@FloatingIconService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        action = SignalListenerService.ACTION_SHOW_DETAILS
                    })
                    hidePopup()
                }
                signalLogCollapseButton?.setOnClickListener { collapseSignalLogSection() }

                // ============================================
                // UNIFIED TOUCH HANDLER on ROOT VIEW
                //
                // Key principles:
                // 1. ALWAYS feed events to ScaleGestureDetector (needs full stream)
                // 2. Single finger drag after threshold
                // 3. Tap outside card = dismiss popup
                // 4. Tap on buttons = let them handle it (don't consume)
                // ============================================
                popup.setOnTouchListener { _, event ->
                    if (event == null) return@setOnTouchListener false

                    // Tap outside the popup window = dismiss
                    if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                        hidePopup()
                        return@setOnTouchListener true
                    }

                    // ALWAYS feed events to scale detector - it needs the full
                    // event stream including ACTION_DOWN before second finger arrives
                    scaleDetector?.onTouchEvent(event)

                    // If scale detector is handling a gesture, don't also drag
                    if (scaleDetector?.isInProgress == true) {
                        isScaling = true
                        isDraggingPopup = false
                        return@setOnTouchListener true
                    }

                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            isDraggingPopup = false
                            isScaling = false
                            touchDownTime = System.currentTimeMillis()
                            popupTouchStartX = event.rawX
                            popupTouchStartY = event.rawY
                            popupParams?.let { p ->
                                initialPopupX = p.x
                                initialPopupY = p.y
                            }
                            // Return true to receive subsequent events
                            true
                        }

                        MotionEvent.ACTION_POINTER_DOWN -> {
                            // Second finger down - this will become a scale gesture
                            isScaling = true
                            isDraggingPopup = false
                            true
                        }

                        MotionEvent.ACTION_MOVE -> {
                            // Skip if we're mid-scale or scrolling log
                            if (isScaling || isScrollingLog) return@setOnTouchListener true

                            val deltaX = event.rawX - popupTouchStartX
                            val deltaY = event.rawY - popupTouchStartY
                            val distance = Math.sqrt((deltaX * deltaX + deltaY * deltaY).toDouble())

                            // Start dragging after 8px movement
                            if (!isDraggingPopup && distance > 8) {
                                isDraggingPopup = true
                                // Cancel any pending click on child views
                                val cancel = MotionEvent.obtain(event).apply {
                                    action = MotionEvent.ACTION_CANCEL
                                }
                                popupCard?.dispatchTouchEvent(cancel)
                                cancel.recycle()
                            }

                            if (isDraggingPopup) {
                                popupParams?.let { p ->
                                    p.x = initialPopupX + deltaX.toInt()
                                    p.y = initialPopupY + deltaY.toInt()
                                    try {
                                        popupView?.let { windowManager?.updateViewLayout(it, p) }
                                    } catch (e: Exception) {
                                        Log.e(TAG, "Error moving popup", e)
                                    }
                                }
                            }
                            true
                        }

                        MotionEvent.ACTION_UP -> {
                            val wasDragging = isDraggingPopup
                            val wasScaling = isScaling
                            isDraggingPopup = false
                            isScaling = false

                            if (!wasDragging && !wasScaling) {
                                val tapDuration = System.currentTimeMillis() - touchDownTime
                                if (tapDuration < 300) {
                                    // Check if tap was on a button - if so, let it handle
                                    val tapX = event.rawX
                                    val tapY = event.rawY

                                    // Check if tap is on any clickable button
                                    if (isTapOnView(stopButton, tapX, tapY)) {
                                        stopButton?.performClick()
                                    } else if (isTapOnView(signalButton, tapX, tapY)) {
                                        signalButton?.performClick()
                                    } else if (isTapOnView(viewButton, tapX, tapY)) {
                                        viewButton?.performClick()
                                    } else if (isTapOnView(signalLogCollapseButton, tapX, tapY)) {
                                        signalLogCollapseButton?.performClick()
                                    } else if (!isTapOnView(popupCard, tapX, tapY)) {
                                        // Tap was outside the card - dismiss
                                        hidePopup()
                                    }
                                    // Tap on card but not on a button = do nothing (just ignore)
                                }
                            }
                            true
                        }

                        MotionEvent.ACTION_CANCEL -> {
                            isDraggingPopup = false
                            isScaling = false
                            true
                        }

                        else -> false
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error creating popup view", e)
            stopSelf()
        }
    }

    private fun toggleSignalLogSection() { if (isLogSectionExpanded) collapseSignalLogSection() else expandSignalLogSection() }

    private fun expandSignalLogSection() {
        try { signalLogSection?.visibility = View.VISIBLE; isLogSectionExpanded = true; loadLatestSignalLogs() }
        catch (e: Exception) { Log.e(TAG, "Error expanding log section", e) }
    }

    private fun collapseSignalLogSection() {
        try { signalLogSection?.visibility = View.GONE; isLogSectionExpanded = false }
        catch (e: Exception) { Log.e(TAG, "Error collapsing log section", e) }
    }

    private fun loadLatestSignalLogs() {
        signalLogContainer?.removeAllViews(); logEntryCount = 0
        val savedLogs = TradeLogManager.getSavedLogs(this)
        var lastSignalIndex = -1
        for (i in savedLogs.indices.reversed()) { if (isNewSignal(savedLogs[i].third)) { lastSignalIndex = i; break } }
        if (lastSignalIndex >= 0) {
            for (i in lastSignalIndex until savedLogs.size) {
                val (timestamp, type, message) = savedLogs[i]
                addSignalLogEntry(message, type, timestamp)
            }
            currentSignalStartTime = savedLogs[lastSignalIndex].first
        } else if (savedLogs.isEmpty()) {
            addSignalLogEntry("Waiting for signal...", TradeLogManager.LogType.INFO, getCurrentTime())
        }
    }

    private fun addSignalLogEntry(message: String, type: TradeLogManager.LogType, timestamp: String) {
        try {
            logEntryCount++
            val logCard = CardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 6) }
                radius = 4f; cardElevation = 1f
                setCardBackgroundColor(when (type) {
                    TradeLogManager.LogType.SUCCESS -> Color.parseColor("#1B5E20")
                    TradeLogManager.LogType.ERROR -> Color.parseColor("#B71C1C")
                    TradeLogManager.LogType.WARNING -> Color.parseColor("#E65100")
                    else -> Color.parseColor("#2A2A2A")
                })
            }
            val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(8, 6, 8, 6) }
            val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            header.addView(TextView(this).apply { text = "#$logEntryCount"; textSize = 9f; setTextColor(Color.parseColor("#888888")); setPadding(0, 0, 4, 0) })
            header.addView(TextView(this).apply { text = timestamp; textSize = 9f; setTextColor(Color.parseColor("#888888")); typeface = android.graphics.Typeface.MONOSPACE })
            header.addView(TextView(this).apply {
                text = when (type) { TradeLogManager.LogType.SUCCESS -> "✓"; TradeLogManager.LogType.ERROR -> "✗"; TradeLogManager.LogType.WARNING -> "⚠"; else -> "•" }
                textSize = 9f; setTextColor(Color.WHITE); setPadding(4, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.END }
            })
            content.addView(header)
            content.addView(TextView(this).apply { text = message; textSize = 11f; setTextColor(Color.WHITE); setPadding(0, 3, 0, 0) })
            logCard.addView(content)
            signalLogContainer?.addView(logCard)
            signalLogScrollView?.post { signalLogScrollView?.fullScroll(View.FOCUS_DOWN) }
            updateSignalLogFooter()
        } catch (e: Exception) { Log.e(TAG, "Error adding log entry", e) }
    }

    private fun clearSignalLogs() { signalLogContainer?.removeAllViews(); logEntryCount = 0; updateSignalLogFooter() }
    private fun updateSignalLogFooter() { signalLogCount?.text = "$logEntryCount entries"; signalLogTimestamp?.text = "Updated: ${getCurrentTime()}" }

    /** Mentor OS look: dark glass panel, gradient status pill, mentor-coloured controls. */
    private fun applyThemeToPopup() {
        try {
            val theme = ThemeHelper.getSavedTheme(this)
            val c = ThemeHelper.colors(this)
            val d = resources.displayMetrics.density
            fun round(color: Int, r: Float, stroke: Int? = null) = GradientDrawable().apply {
                cornerRadius = r * d; setColor(color)
                stroke?.let { setStroke((1 * d).toInt(), it) }
            }
            popupCard?.setCardBackgroundColor(Color.TRANSPARENT)
            popupView?.findViewById<LinearLayout>(R.id.popup_content_area)?.background =
                GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    intArrayOf(ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(c.background, 0.06f), 0.97f),
                        ThemeHelper.adjustColorAlpha(c.background, 0.97f))).apply {
                    cornerRadius = 24f * d
                    setStroke((1 * d).toInt(), ThemeHelper.adjustColorAlpha(c.primary, 0.45f))
                }
            popupNeonBorder?.background = GradientDrawable().apply {
                cornerRadius = 28f * d
                setColor(ThemeHelper.adjustColorAlpha(c.primary, 0.10f))
            }
            popupView?.findViewById<View>(R.id.popup_signal_tile)?.background =
                round(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.06f), 16f, ThemeHelper.adjustColorAlpha(Color.WHITE, 0.10f))
            signalLogSection?.background =
                round(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.05f), 16f, ThemeHelper.adjustColorAlpha(Color.WHITE, 0.08f))
            popupView?.findViewById<com.mticon.mentorapp.views.OrbitView>(R.id.popup_icon_glow_ring)?.active = true
            popupView?.findViewById<com.mticon.mentorapp.views.LiveStatusDot>(R.id.status_indicator_dot)?.isLive = true
            popupView?.findViewById<TextView>(R.id.popup_mission_label)?.setTextColor(ThemeHelper.lightenColor(c.primary, 0.35f))
            popupView?.findViewById<TextView>(R.id.popup_powered_by)?.text =
                com.mticon.mentorapp.tenant.ThemeManager.appName(this).uppercase() + "  ·  MENTOR OS"
            popupView?.findViewById<ImageView>(R.id.popup_robot_icon)?.imageTintList =
                android.content.res.ColorStateList.valueOf(ThemeHelper.lightenColor(c.primary, 0.3f))
            if (productBitmap == null) popupProductImage?.let { com.mticon.mentorapp.tenant.ThemeManager.loadLogo(it) }
            popupProductImage?.clipToOutline = true
            popupProductImage?.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c.background) }

            popupRobotName?.setTextColor(Color.WHITE)
            popupStatus?.setTextColor(Color.WHITE)
            popupLastSignal?.setTextColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.9f))

            stopButton?.background = round(Color.parseColor("#E5484D"), 22f)
            signalButton?.background = round(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.08f), 22f, ThemeHelper.adjustColorAlpha(Color.WHITE, 0.16f))
            viewButton?.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(c.primary, c.accent)).apply { cornerRadius = 22f * d }
            listOf(stopButton, signalButton, viewButton).forEach { it?.backgroundTintList = null; it?.stateListAnimator = null }

            platformBadge?.background = round(ThemeHelper.adjustColorAlpha(c.primary, 0.25f), 8f, ThemeHelper.adjustColorAlpha(c.primary, 0.6f))
            statusBadgeContainer?.background = round(ThemeHelper.adjustColorAlpha(Color.parseColor("#00E676"), 0.18f), 999f,
                ThemeHelper.adjustColorAlpha(Color.parseColor("#00E676"), 0.55f))
            nameGlowUnderline?.let { startNameGlowAnimation(it, theme) }
        } catch (e: Exception) { Log.e(TAG, "Error applying theme", e) }
    }

    private fun startNameGlowAnimation(underline: View, theme: com.mticon.mentorapp.utils.AppTheme) {
        glowAnimator?.cancel()
        val pc = Color.parseColor(theme.primaryColor); val ac = Color.parseColor(theme.accentColor); val sc = Color.parseColor(theme.secondaryColor)
        glowAnimator = ValueAnimator.ofArgb(pc, ThemeHelper.adjustColorBrightness(pc, 1.5f), ac, ThemeHelper.adjustColorBrightness(ac, 1.4f), sc, ThemeHelper.adjustColorBrightness(sc, 1.3f), pc)
        glowAnimator?.addUpdateListener { animator ->
            val color = animator.animatedValue as Int
            underline.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, color, ThemeHelper.adjustColorBrightness(color, 1.2f), color, Color.TRANSPARENT)).apply { cornerRadius = 4f }
        }
        glowAnimator?.duration = 3000; glowAnimator?.repeatCount = ValueAnimator.INFINITE; glowAnimator?.repeatMode = ValueAnimator.RESTART; glowAnimator?.start()
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean { isScaling = true; lastScaleTime = System.currentTimeMillis(); return true }
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val prev = scaleFactor; scaleFactor = (prev * detector.scaleFactor).coerceIn(MIN_SCALE, MAX_SCALE)
            if (scaleFactor != prev) {
                popupCard?.scaleX = scaleFactor; popupCard?.scaleY = scaleFactor
                popupNeonBorder?.scaleX = scaleFactor; popupNeonBorder?.scaleY = scaleFactor
            }
            lastScaleTime = System.currentTimeMillis(); return true
        }
        override fun onScaleEnd(detector: ScaleGestureDetector) {
            lastScaleTime = System.currentTimeMillis(); serviceScope.launch { delay(50); isScaling = false }; super.onScaleEnd(detector)
        }
    }

    private fun togglePopup() { if (isPopupShowing) hidePopup() else showPopup() }

    private fun showPopup() {
        try {
            if (!isPopupShowing && popupView != null) {
                updatePopupInfo(); applyThemeToPopup()
                scaleFactor = 1.0f
                popupCard?.scaleX = scaleFactor; popupCard?.scaleY = scaleFactor
                popupNeonBorder?.scaleX = scaleFactor; popupNeonBorder?.scaleY = scaleFactor
                isLogSectionExpanded = false; signalLogSection?.visibility = View.GONE
                popupView?.let { view -> popupParams?.let { params -> windowManager?.addView(view, params) } }
                isPopupShowing = true
            }
        } catch (e: Exception) { Log.e(TAG, "Error showing popup", e) }
    }

    private fun hidePopup() {
        try {
            if (isPopupShowing && popupView != null) {
                glowAnimator?.cancel()
                popupView?.let { windowManager?.removeView(it) }
                isPopupShowing = false; isDraggingPopup = false; isScaling = false; isLogSectionExpanded = false
            }
        } catch (e: Exception) { Log.e(TAG, "Error hiding popup", e) }
    }

    private fun updatePopupInfo() {
        try {
            popupRobotName?.text = robotName; popupLastSignal?.text = lastSignalInfo; platformBadge?.text = productPlatform
            if (productBitmap != null) popupProductImage?.setImageBitmap(productBitmap)
        } catch (e: Exception) { Log.e(TAG, "Error updating popup", e) }
    }

    private fun constructImagePath(imageUrl: String?): String? {
        if (imageUrl.isNullOrEmpty()) return null
        if (imageUrl.startsWith("http://") || imageUrl.startsWith("https://")) return imageUrl
        val cleanPath = imageUrl.trimStart('/')
        return if (cleanPath.contains("uploads/products")) "$BASE_URL$cleanPath" else "${BASE_URL}uploads/products/$cleanPath"
    }

    private fun loadProductImage() {
        val imageView = popupProductImage ?: return
        if (productImageUrl.isNullOrEmpty()) { imageView.setImageResource(R.drawable.default_robot_icon); return }
        loadImageWithGlide(context = this, imageUrl = productImageUrl, imageView = imageView,
            placeholderRes = R.drawable.default_robot_icon, errorRes = R.drawable.default_robot_icon)
    }

    private fun startColorAnimation() {
        try {
            moneyIcon?.let { icon ->
                icon.setBackgroundResource(R.drawable.color_animation)
                colorAnimation = icon.background as? AnimationDrawable; colorAnimation?.start()
            }
        } catch (e: Exception) { Log.e(TAG, "Error starting animation", e) }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            holographicGlow?.stopAnimation()
            stopNeonBorderAnimation()
            floatingView?.let { windowManager?.removeView(it); floatingView = null }
            if (isPopupShowing) { popupView?.let { windowManager?.removeView(it); popupView = null }; isPopupShowing = false }
            unregisterSignalReceiver(); unregisterLogReceiver()
            serviceScope.cancel(); colorAnimation?.stop(); colorAnimation = null
            glowAnimator?.cancel(); glowAnimator = null
            productBitmap = null; scaleDetector = null; instance = null
        } catch (e: Exception) { Log.e(TAG, "Error during cleanup", e) }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
/*package com.mticon.mentorapp.services

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.cardview.widget.CardView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.mticon.mentorapp.MainActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.utils.NotificationActionReceiver
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.TradeLogManager
import com.mticon.mentorapp.utils.loadImageWithGlide
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

class FloatingIconService : Service() {
    private val TAG = "FloatingIconService"

    private var windowManager: WindowManager? = null
    private var floatingView: View? = null
    private var popupView: View? = null
    private var moneyIcon: ImageView? = null
    private var popupCard: CardView? = null
    private var popupHeaderArea: View? = null
    private var popupProductImage: ImageView? = null
    private var eaPlatformBadge: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var popupParams: WindowManager.LayoutParams? = null

    private var colorAnimation: AnimationDrawable? = null
    private var isPopupShowing = false
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())

    private var isReceiverRegistered = false
    private var isLogReceiverRegistered = false
    private val NOTIFICATION_ID = 2001
    private val CHANNEL_ID = "floating_icon_channel"

    private var initialX: Int = 0
    private var initialY: Int = 0
    private var initialTouchX: Float = 0f
    private var initialTouchY: Float = 0f

    private var initialPopupX: Int = 0
    private var initialPopupY: Int = 0
    private var initialPopupTouchX: Float = 0f
    private var initialPopupTouchY: Float = 0f

    private var robotName: String = "Trading Robot"
    private var lastSignalInfo: String = "No signals yet"
    private var productImageUrl: String? = null
    private var productPlatform: String = "MT5"
    private var productBitmap: Bitmap? = null

    private val BASE_URL = com.mticon.mentorapp.api.ApiConfig.WEB_URL

    // Scaling variables
    private var scaleFactor = 1.0f
    private var scaleDetector: ScaleGestureDetector? = null
    private var isDraggingHeader = false
    private var isScaling = false
    private var lastScaleTime = 0L
    private var touchDownTime = 0L

    // Signal log variables
    private var signalLogSection: LinearLayout? = null
    private var signalLogContainer: LinearLayout? = null
    private var signalLogCount: TextView? = null
    private var signalLogTimestamp: TextView? = null
    private var signalLogCollapseButton: ImageView? = null
    private var signalLogScrollView: ScrollView? = null
    private var logEntryCount = 0
    private var currentSignalStartTime: String? = null
    private var isLogSectionExpanded = false

    // Keywords for new signals
    private val newSignalKeywords = listOf(
        "signal",
        "entry",
        "trade opened",
        "buy signal",
        "sell signal",
        "position opened",
        "new trade",
        "order placed",
        "entering"
    )

    // Theme-related views
    private var statusBadgeContainer: View? = null
    private var platformBadge: TextView? = null
    private var popupRobotName: TextView? = null
    private var popupStatus: TextView? = null
    private var popupLastSignal: TextView? = null
    private var stopButton: Button? = null
    private var signalButton: Button? = null
    private var viewButton: Button? = null
    private var nameGlowUnderline: View? = null
    private var glowAnimator: ValueAnimator? = null

    companion object {
        private var instance: FloatingIconService? = null
        private const val MIN_SCALE = 0.5f
        private const val MAX_SCALE = 2.5f

        @JvmStatic
        fun start(context: Context, productName: String, productImage: String? = null, platform: String = "MT5", lastSignal: String = "No signals yet") {
            try {
                Log.d("FloatingIconService", "Starting service with product image: $productImage")
                val intent = Intent(context, FloatingIconService::class.java).apply {
                    putExtra("PRODUCT_NAME", productName)
                    putExtra("PRODUCT_IMAGE", productImage)
                    putExtra("PLATFORM", platform)
                    putExtra("LAST_SIGNAL", lastSignal)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e("FloatingIconService", "Error starting service", e)
                Toast.makeText(context, "Could not display floating icon", Toast.LENGTH_SHORT).show()
            }
        }

        @JvmStatic
        fun stop(context: Context) {
            try {
                val intent = Intent(context, FloatingIconService::class.java)
                context.stopService(intent)
            } catch (e: Exception) {
                Log.e("FloatingIconService", "Error stopping service", e)
            }
        }

        fun isRunning(): Boolean {
            return instance != null
        }
    }

    private val signalUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == SignalListenerService.ACTION_SIGNAL_UPDATE) {
                val signalInfo = intent.getStringExtra(SignalListenerService.EXTRA_SIGNAL_INFO) ?: "No signal info"
                lastSignalInfo = formatSignalInfo(signalInfo)
                if (isPopupShowing) {
                    updatePopupInfo()
                }
                updateNotification()
            }
        }
    }

    private fun formatSignalInfo(signalInfo: String): String {
        // If it's already formatted nicely, return as is
        if (signalInfo.contains("→") || signalInfo.contains("@")) {
            return signalInfo
        }

        // Try to extract key information from the signal
        val lines = signalInfo.split("\n")
        val result = StringBuilder()

        var action = ""
        var symbol = ""
        var entry = ""
        var tp = ""
        var sl = ""

        for (line in lines) {
            val trimmed = line.trim()

            // Look for BUY/SELL with symbol on same line
            when {
                trimmed.contains("BUY", ignoreCase = true) && action.isEmpty() -> {
                    action = "BUY"
                    // Extract symbol from same line
                    val symbolMatch = Regex("[A-Z]{2,}[0-9]*[a-z]*").findAll(trimmed)
                    for (match in symbolMatch) {
                        val potential = match.value
                        if (potential != "BUY" && potential != "SIGNAL") {
                            symbol = potential
                            break
                        }
                    }
                }
                trimmed.contains("SELL", ignoreCase = true) && action.isEmpty() -> {
                    action = "SELL"
                    val symbolMatch = Regex("[A-Z]{2,}[0-9]*[a-z]*").findAll(trimmed)
                    for (match in symbolMatch) {
                        val potential = match.value
                        if (potential != "SELL" && potential != "SIGNAL") {
                            symbol = potential
                            break
                        }
                    }
                }
            }

            // Extract symbol if not found yet (look for patterns like DE30m, EURUSD, XAUUSD, etc.)
            if (symbol.isEmpty()) {
                val patterns = listOf(
                    Regex("[A-Z]{2}[0-9]+[a-z]*"),        // DE30m, US30m
                    Regex("[A-Z]{6}"),                     // EURUSD, GBPUSD
                    Regex("[A-Z]{3}[A-Z]{3}"),            // XAU USD as XAUUSD
                    Regex("[A-Z]{2,}"),                    // General uppercase
                )

                for (pattern in patterns) {
                    val match = pattern.find(trimmed)
                    if (match != null &&
                        match.value != "BUY" &&
                        match.value != "SELL" &&
                        match.value != "SIGNAL" &&
                        match.value != "NEW" &&
                        match.value != "RECEIVED" &&
                        match.value.length >= 3) {
                        symbol = match.value
                        break
                    }
                }
            }

            // Extract prices
            when {
                trimmed.contains("Entry", ignoreCase = true) ||
                        trimmed.contains("Price", ignoreCase = true) ||
                        trimmed.contains("Open", ignoreCase = true) -> {
                    val price = Regex("[0-9]+\\.[0-9]+").find(trimmed)
                    if (price != null) entry = price.value
                }
                trimmed.contains("TP", ignoreCase = true) ||
                        trimmed.contains("Take Profit", ignoreCase = true) -> {
                    val price = Regex("[0-9]+\\.[0-9]+").find(trimmed)
                    if (price != null) tp = price.value
                }
                trimmed.contains("SL", ignoreCase = true) ||
                        trimmed.contains("Stop Loss", ignoreCase = true) -> {
                    val price = Regex("[0-9]+\\.[0-9]+").find(trimmed)
                    if (price != null) sl = price.value
                }
            }
        }

        // Format the signal info with emphasis on direction and pair
        if (action.isNotEmpty() && symbol.isNotEmpty()) {
            // Always show action and symbol
            result.append("$action $symbol")

            // Add price details if available
            if (entry.isNotEmpty()) {
                result.append(" @ $entry")
            }
            if (tp.isNotEmpty()) {
                result.append(" → TP: $tp")
            }
            if (sl.isNotEmpty()) {
                result.append(" | SL: $sl")
            }

            return result.toString()
        } else if (action.isNotEmpty()) {
            // Have action but no symbol
            return "$action Signal Detected"
        } else if (symbol.isNotEmpty()) {
            // Have symbol but no action
            return "Signal: $symbol"
        }

        // Fallback: try to find any meaningful content
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isNotEmpty() &&
                !trimmed.startsWith(">>") &&
                !trimmed.contains("Opening MT", ignoreCase = true) &&
                !trimmed.contains("Logging in", ignoreCase = true) &&
                !trimmed.contains("Searching for", ignoreCase = true) &&
                !trimmed.contains("Symbol", ignoreCase = true) &&
                !trimmed.contains("found", ignoreCase = true) &&
                trimmed.length > 5) {
                return trimmed
            }
        }

        return "Waiting for signal..."
    }

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == TradeLogManager.ACTION_NEW_LOG) {
                val message = intent.getStringExtra(TradeLogManager.EXTRA_LOG_MESSAGE) ?: return
                val typeStr = intent.getStringExtra(TradeLogManager.EXTRA_LOG_TYPE) ?: "INFO"
                val timestamp = intent.getStringExtra(TradeLogManager.EXTRA_TIMESTAMP) ?: getCurrentTime()

                val logType = try {
                    TradeLogManager.LogType.valueOf(typeStr)
                } catch (e: Exception) {
                    TradeLogManager.LogType.INFO
                }

                Log.d(TAG, "Log received: type=$logType, message=$message")

                // Check if new signal
                if (isNewSignal(message)) {
                    Log.d(TAG, "New signal detected, clearing logs")
                    clearSignalLogs()
                    currentSignalStartTime = timestamp

                    // Update last signal info with the new signal
                    lastSignalInfo = formatSignalInfo(message)
                    if (isPopupShowing) {
                        updatePopupInfo()
                    }
                }

                if (isLogSectionExpanded && isPopupShowing) {
                    addSignalLogEntry(message, logType, timestamp)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.d(TAG, "onCreate called")
        scaleDetector = ScaleGestureDetector(this, ScaleListener())

        try {
            createMinimalNotificationChannel()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, createMinimalNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, createMinimalNotification())
            }
        } catch (e: Exception) {
            Log.e(TAG, "Critical error in onCreate", e)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand called")

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        intent?.let {
            robotName = it.getStringExtra("PRODUCT_NAME") ?: "Trading Robot"
            lastSignalInfo = it.getStringExtra("LAST_SIGNAL") ?: "No signals yet"
            productImageUrl = it.getStringExtra("PRODUCT_IMAGE")
            productPlatform = it.getStringExtra("PLATFORM") ?: "MT5"

            if (!productImageUrl.isNullOrEmpty() && !productImageUrl!!.startsWith("http")) {
                productImageUrl = constructImagePath(productImageUrl)
            }
        }

        serviceScope.launch(Dispatchers.Main) {
            try {
                createNotificationChannel()
                createFloatingView()
                createPopupView()
                startColorAnimation()
                registerSignalReceiver()
                registerLogReceiver()
                loadProductImage()
                updatePopupInfo()
                updateNotification()
            } catch (e: Exception) {
                Log.e(TAG, "Error in onStartCommand", e)
                stopSelf()
            }
        }

        return START_STICKY
    }

    private fun isNewSignal(message: String): Boolean {
        val lowerMessage = message.lowercase()
        return newSignalKeywords.any { keyword ->
            lowerMessage.contains(keyword)
        }
    }

    private fun getCurrentTime(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return sdf.format(Date())
    }

    private fun createMinimalNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Floating Icon",
                    NotificationManager.IMPORTANCE_LOW
                )
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.createNotificationChannel(channel)
            } catch (e: Exception) {
                Log.e(TAG, "Error creating minimal channel", e)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Floating Icon",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Notification for the floating trading icon"
                    setShowBadge(false)
                }
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.createNotificationChannel(channel)
            } catch (e: Exception) {
                Log.e(TAG, "Error creating channel", e)
            }
        }
    }

    private fun createMinimalNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Trading Robot")
            .setContentText("Initializing...")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun createNotification(): Notification {
        val pendingIntent = Intent(this, MainActivity::class.java).let { notificationIntent ->
            PendingIntent.getActivity(
                this, 0, notificationIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(robotName)
            .setContentText("Trading icon active")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        try {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.notify(NOTIFICATION_ID, createNotification())
        } catch (e: Exception) {
            Log.e(TAG, "Error updating notification", e)
        }
    }

    private fun registerSignalReceiver() {
        if (!isReceiverRegistered) {
            try {
                val filter = IntentFilter(SignalListenerService.ACTION_SIGNAL_UPDATE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.registerReceiver(this, signalUpdateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                } else {
                    registerReceiver(signalUpdateReceiver, filter)
                }
                isReceiverRegistered = true
            } catch (e: Exception) {
                Log.e(TAG, "Error registering signal receiver", e)
            }
        }
    }

    private fun registerLogReceiver() {
        if (!isLogReceiverRegistered) {
            try {
                LocalBroadcastManager.getInstance(this).registerReceiver(
                    logReceiver,
                    IntentFilter(TradeLogManager.ACTION_NEW_LOG)
                )
                isLogReceiverRegistered = true
                Log.d(TAG, "Log receiver registered")
            } catch (e: Exception) {
                Log.e(TAG, "Error registering log receiver", e)
            }
        }
    }

    private fun unregisterSignalReceiver() {
        if (isReceiverRegistered) {
            try {
                unregisterReceiver(signalUpdateReceiver)
                isReceiverRegistered = false
            } catch (e: Exception) {
                Log.e(TAG, "Error unregistering signal receiver", e)
            }
        }
    }

    private fun unregisterLogReceiver() {
        if (isLogReceiverRegistered) {
            try {
                LocalBroadcastManager.getInstance(this).unregisterReceiver(logReceiver)
                isLogReceiverRegistered = false
            } catch (e: Exception) {
                Log.e(TAG, "Error unregistering log receiver", e)
            }
        }
    }

    private fun createFloatingView() {
        try {
            if (floatingView != null) return
            if (!Settings.canDrawOverlays(this)) {
                stopSelf()
                return
            }

            val contextThemeWrapper = ContextThemeWrapper(this, R.style.Theme_Tradelinkea)
            floatingView = LayoutInflater.from(contextThemeWrapper).inflate(R.layout.layout_floating_icon, null)
            moneyIcon = floatingView?.findViewById(R.id.floating_money_icon)

            val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 100
            }

            moneyIcon?.setOnTouchListener(object : View.OnTouchListener {
                override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                    when (event?.action) {
                        MotionEvent.ACTION_DOWN -> {
                            params?.let { p ->
                                initialX = p.x
                                initialY = p.y
                                initialTouchX = event.rawX
                                initialTouchY = event.rawY
                            }
                            return true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            params?.let { p ->
                                p.x = initialX + (event.rawX - initialTouchX).toInt()
                                p.y = initialY + (event.rawY - initialTouchY).toInt()
                                floatingView?.let { view ->
                                    windowManager?.updateViewLayout(view, p)
                                }
                            }
                            return true
                        }
                        MotionEvent.ACTION_UP -> {
                            val moved = Math.abs(event.rawX - initialTouchX) > 10 ||
                                    Math.abs(event.rawY - initialTouchY) > 10
                            if (!moved) {
                                togglePopup()
                            }
                            return true
                        }
                    }
                    return false
                }
            })

            floatingView?.let { view ->
                params?.let { p ->
                    windowManager?.addView(view, p)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error creating floating view", e)
            stopSelf()
        }
    }

    private fun createPopupView() {
        try {
            if (popupView != null) return
            if (!Settings.canDrawOverlays(this)) {
                stopSelf()
                return
            }

            val contextThemeWrapper = ContextThemeWrapper(this, R.style.Base_Theme_Tradelinkea)
            popupView = LayoutInflater.from(contextThemeWrapper).inflate(R.layout.layout_floating_popup, null)

            popupView?.let { popup ->
                popupCard = popup.findViewById(R.id.popup_card)
                val popupHeader = popup.findViewById<LinearLayout>(R.id.popup_header)
                popupRobotName = popup.findViewById(R.id.popup_robot_name)
                popupStatus = popup.findViewById(R.id.popup_status)
                popupLastSignal = popup.findViewById(R.id.popup_last_signal)
                stopButton = popup.findViewById(R.id.popup_stop_button)
                signalButton = popup.findViewById(R.id.popup_signal_button)
                viewButton = popup.findViewById(R.id.popup_view_button)
                popupProductImage = popup.findViewById(R.id.popup_product_image)
                platformBadge = popup.findViewById(R.id.ea_platform_badge)
                statusBadgeContainer = popup.findViewById(R.id.status_badge_container)
                nameGlowUnderline = popup.findViewById(R.id.name_glow_underline)
                popupHeaderArea = popupHeader

                // Signal log section views
                signalLogSection = popup.findViewById(R.id.signal_log_section)
                signalLogContainer = popup.findViewById(R.id.signal_log_container)
                signalLogCount = popup.findViewById(R.id.signal_log_count)
                signalLogTimestamp = popup.findViewById(R.id.signal_log_timestamp)
                signalLogCollapseButton = popup.findViewById(R.id.signal_log_collapse)
                signalLogScrollView = popup.findViewById(R.id.signal_log_scroll)

                popup.setOnClickListener { hidePopup() }
                popupCard?.setOnClickListener { /* Consume */ }

                val metrics = DisplayMetrics()
                windowManager?.defaultDisplay?.getMetrics(metrics)
                val screenWidth = metrics.widthPixels

                val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                popupParams = WindowManager.LayoutParams(
                    (screenWidth * 0.85).toInt(),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    layoutFlag,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (metrics.widthPixels / 2 - (screenWidth * 0.85).toInt() / 2)
                    y = (metrics.heightPixels / 3)
                }

                stopButton?.setOnClickListener {
                    NotificationActionReceiver.stopService(this@FloatingIconService)
                    hidePopup()
                    stopSelf()
                }

                signalButton?.setOnClickListener {
                    toggleSignalLogSection()
                }

                viewButton?.setOnClickListener {
                    val mainIntent = Intent(this@FloatingIconService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        action = SignalListenerService.ACTION_SHOW_DETAILS
                    }
                    startActivity(mainIntent)
                    hidePopup()
                }

                // Collapse button
                signalLogCollapseButton?.setOnClickListener {
                    collapseSignalLogSection()
                }

                popupHeaderArea?.setOnTouchListener(object : View.OnTouchListener {
                    override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                        when (event?.action) {
                            MotionEvent.ACTION_DOWN -> {
                                isDraggingHeader = false
                                popupParams?.let { p ->
                                    initialPopupX = p.x
                                    initialPopupY = p.y
                                    initialPopupTouchX = event.rawX
                                    initialPopupTouchY = event.rawY
                                }
                                return true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val deltaX = Math.abs(event.rawX - initialPopupTouchX)
                                val deltaY = Math.abs(event.rawY - initialPopupTouchY)
                                if (deltaX > 15 || deltaY > 15) {
                                    isDraggingHeader = true
                                }
                                if (isDraggingHeader) {
                                    popupParams?.let { p ->
                                        p.x = initialPopupX + (event.rawX - initialPopupTouchX).toInt()
                                        p.y = initialPopupY + (event.rawY - initialPopupTouchY).toInt()
                                        popupView?.let { view ->
                                            windowManager?.updateViewLayout(view, p)
                                        }
                                    }
                                }
                                return true
                            }
                            MotionEvent.ACTION_UP -> {
                                isDraggingHeader = false
                                return true
                            }
                        }
                        return false
                    }
                })

                popupCard?.setOnTouchListener { v, event ->
                    if (event.action == MotionEvent.ACTION_DOWN) {
                        touchDownTime = System.currentTimeMillis()
                    }
                    if (event.pointerCount > 1) {
                        scaleDetector?.onTouchEvent(event)
                    }
                    true
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error creating popup view", e)
            stopSelf()
        }
    }

    private fun toggleSignalLogSection() {
        if (isLogSectionExpanded) {
            collapseSignalLogSection()
        } else {
            expandSignalLogSection()
        }
    }

    private fun expandSignalLogSection() {
        try {
            signalLogSection?.visibility = View.VISIBLE
            isLogSectionExpanded = true
            loadLatestSignalLogs()
            Log.d(TAG, "Signal log section expanded")
        } catch (e: Exception) {
            Log.e(TAG, "Error expanding log section", e)
        }
    }

    private fun collapseSignalLogSection() {
        try {
            signalLogSection?.visibility = View.GONE
            isLogSectionExpanded = false
            Log.d(TAG, "Signal log section collapsed")
        } catch (e: Exception) {
            Log.e(TAG, "Error collapsing log section", e)
        }
    }

    private fun loadLatestSignalLogs() {
        signalLogContainer?.removeAllViews()
        logEntryCount = 0

        val savedLogs = TradeLogManager.getSavedLogs(this)

        // Find last signal
        var lastSignalIndex = -1
        for (i in savedLogs.indices.reversed()) {
            val (_, _, message) = savedLogs[i]
            if (isNewSignal(message)) {
                lastSignalIndex = i
                break
            }
        }

        // Load logs from last signal
        if (lastSignalIndex >= 0) {
            for (i in lastSignalIndex until savedLogs.size) {
                val (timestamp, type, message) = savedLogs[i]
                addSignalLogEntry(message, type, timestamp)
            }
            currentSignalStartTime = savedLogs[lastSignalIndex].first
        } else if (savedLogs.isEmpty()) {
            addSignalLogEntry("Waiting for signal...", TradeLogManager.LogType.INFO, getCurrentTime())
        }
    }

    private fun addSignalLogEntry(message: String, type: TradeLogManager.LogType, timestamp: String) {
        try {
            logEntryCount++

            val logCard = CardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, 6)
                }
                radius = 4f
                cardElevation = 1f
                setCardBackgroundColor(when (type) {
                    TradeLogManager.LogType.SUCCESS -> Color.parseColor("#1B5E20")
                    TradeLogManager.LogType.ERROR -> Color.parseColor("#B71C1C")
                    TradeLogManager.LogType.WARNING -> Color.parseColor("#E65100")
                    else -> Color.parseColor("#2A2A2A")
                })
            }

            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(8, 6, 8, 6)
            }

            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val countText = TextView(this).apply {
                text = "#$logEntryCount"
                textSize = 9f
                setTextColor(Color.parseColor("#888888"))
                setPadding(0, 0, 4, 0)
            }

            val timestampText = TextView(this).apply {
                text = timestamp
                textSize = 9f
                setTextColor(Color.parseColor("#888888"))
                typeface = android.graphics.Typeface.MONOSPACE
            }

            val statusLabel = TextView(this).apply {
                text = when (type) {
                    TradeLogManager.LogType.SUCCESS -> "✓"
                    TradeLogManager.LogType.ERROR -> "✗"
                    TradeLogManager.LogType.WARNING -> "⚠"
                    else -> "•"
                }
                textSize = 9f
                setTextColor(Color.WHITE)
                setPadding(4, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    gravity = Gravity.END
                }
            }

            header.addView(countText)
            header.addView(timestampText)
            header.addView(statusLabel)

            val messageText = TextView(this).apply {
                text = message
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding(0, 3, 0, 0)
            }

            content.addView(header)
            content.addView(messageText)
            logCard.addView(content)

            signalLogContainer?.addView(logCard)

            // Auto-scroll
            signalLogScrollView?.apply {
                post {
                    fullScroll(View.FOCUS_DOWN)
                }
            }

            updateSignalLogFooter()
        } catch (e: Exception) {
            Log.e(TAG, "Error adding log entry", e)
        }
    }

    private fun clearSignalLogs() {
        signalLogContainer?.removeAllViews()
        logEntryCount = 0
        updateSignalLogFooter()
    }

    private fun updateSignalLogFooter() {
        signalLogCount?.text = "$logEntryCount entries"
        signalLogTimestamp?.text = "Updated: ${getCurrentTime()}"
    }

    private fun applyThemeToPopup() {
        try {
            val theme = ThemeHelper.getSavedTheme(this)
            popupCard?.setCardBackgroundColor(Color.TRANSPARENT)

            popupView?.findViewById<LinearLayout>(R.id.popup_content_area)?.let { contentArea ->
                val gradient = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(
                        Color.parseColor(theme.cardBackgroundColor),
                        Color.parseColor(theme.backgroundGradientEnd)
                    )
                )
                contentArea.background = gradient
            }

            popupRobotName?.setTextColor(Color.parseColor(theme.textPrimaryColor))
            popupStatus?.setTextColor(Color.WHITE)
            popupLastSignal?.setTextColor(Color.parseColor(theme.textSecondaryColor))

            stopButton?.backgroundTintList = android.content.res.ColorStateList.valueOf(
                Color.parseColor(theme.secondaryColor)
            )
            signalButton?.backgroundTintList = android.content.res.ColorStateList.valueOf(
                Color.parseColor("#448AFF")
            )
            viewButton?.backgroundTintList = android.content.res.ColorStateList.valueOf(
                Color.parseColor(theme.primaryColor)
            )

            platformBadge?.let { badge ->
                val badgeDrawable = GradientDrawable()
                badgeDrawable.setColor(Color.parseColor(theme.primaryColor))
                badgeDrawable.cornerRadius = 8f
                badge.background = badgeDrawable
            }

            statusBadgeContainer?.let { container ->
                val statusGradient = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(
                        Color.parseColor(theme.primaryColor),
                        Color.parseColor(theme.accentColor)
                    )
                )
                statusGradient.cornerRadius = 12f
                container.background = statusGradient
            }

            nameGlowUnderline?.let { underline ->
                startNameGlowAnimation(underline, theme)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error applying theme", e)
        }
    }

    private fun startNameGlowAnimation(underline: View, theme: com.mticon.mentorapp.utils.AppTheme) {
        glowAnimator?.cancel()

        val primaryColor = Color.parseColor(theme.primaryColor)
        val accentColor = Color.parseColor(theme.accentColor)
        val secondaryColor = Color.parseColor(theme.secondaryColor)

        glowAnimator = ValueAnimator.ofArgb(
            primaryColor,
            ThemeHelper.adjustColorBrightness(primaryColor, 1.5f),
            accentColor,
            ThemeHelper.adjustColorBrightness(accentColor, 1.4f),
            secondaryColor,
            ThemeHelper.adjustColorBrightness(secondaryColor, 1.3f),
            primaryColor
        )

        glowAnimator?.addUpdateListener { animator ->
            val color = animator.animatedValue as Int
            val drawable = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    Color.TRANSPARENT,
                    color,
                    ThemeHelper.adjustColorBrightness(color, 1.2f),
                    color,
                    Color.TRANSPARENT
                )
            )
            drawable.cornerRadius = 4f
            underline.background = drawable
        }

        glowAnimator?.duration = 3000
        glowAnimator?.repeatCount = ValueAnimator.INFINITE
        glowAnimator?.repeatMode = ValueAnimator.RESTART
        glowAnimator?.start()
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            isScaling = true
            lastScaleTime = System.currentTimeMillis()
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val prev = scaleFactor
            scaleFactor = (prev * detector.scaleFactor).coerceIn(MIN_SCALE, MAX_SCALE)
            if (scaleFactor != prev) {
                popupCard?.scaleX = scaleFactor
                popupCard?.scaleY = scaleFactor
            }
            lastScaleTime = System.currentTimeMillis()
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            lastScaleTime = System.currentTimeMillis()
            serviceScope.launch {
                delay(50)
                isScaling = false
            }
            super.onScaleEnd(detector)
        }
    }

    private fun togglePopup() {
        if (isPopupShowing) {
            hidePopup()
        } else {
            showPopup()
        }
    }

    private fun showPopup() {
        try {
            if (!isPopupShowing && popupView != null) {
                updatePopupInfo()
                applyThemeToPopup()
                scaleFactor = 1.0f
                popupCard?.scaleX = scaleFactor
                popupCard?.scaleY = scaleFactor

                // Reset log section
                isLogSectionExpanded = false
                signalLogSection?.visibility = View.GONE

                popupView?.let { view ->
                    popupParams?.let { params ->
                        windowManager?.addView(view, params)
                    }
                }
                isPopupShowing = true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing popup", e)
        }
    }

    private fun hidePopup() {
        try {
            if (isPopupShowing && popupView != null) {
                glowAnimator?.cancel()
                popupView?.let { view ->
                    windowManager?.removeView(view)
                }
                isPopupShowing = false
                isDraggingHeader = false
                isScaling = false
                isLogSectionExpanded = false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error hiding popup", e)
        }
    }

    private fun updatePopupInfo() {
        try {
            popupRobotName?.text = robotName
            popupLastSignal?.text = lastSignalInfo
            platformBadge?.text = productPlatform
            if (productBitmap != null) {
                popupProductImage?.setImageBitmap(productBitmap)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error updating popup", e)
        }
    }

    private fun constructImagePath(imageUrl: String?): String? {
        if (imageUrl.isNullOrEmpty()) return null
        if (imageUrl.startsWith("http://") || imageUrl.startsWith("https://")) {
            return imageUrl
        }
        val cleanPath = imageUrl.trimStart('/')
        return if (cleanPath.contains("uploads/products")) {
            "$BASE_URL$cleanPath"
        } else {
            "${BASE_URL}uploads/products/$cleanPath"
        }
    }

    private fun loadProductImage() {
        val imageView = popupProductImage ?: return
        if (productImageUrl.isNullOrEmpty()) {
            imageView.setImageResource(R.drawable.default_robot_icon)
            return
        }
        loadImageWithGlide(
            context = this,
            imageUrl = productImageUrl,
            imageView = imageView,
            placeholderRes = R.drawable.default_robot_icon,
            errorRes = R.drawable.default_robot_icon
        )
    }

    private fun startColorAnimation() {
        try {
            moneyIcon?.let { icon ->
                icon.setBackgroundResource(R.drawable.color_animation)
                colorAnimation = icon.background as? AnimationDrawable
                colorAnimation?.start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error starting animation", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            floatingView?.let { view ->
                windowManager?.removeView(view)
                floatingView = null
            }
            if (isPopupShowing) {
                popupView?.let { view ->
                    windowManager?.removeView(view)
                    popupView = null
                }
                isPopupShowing = false
            }
            unregisterSignalReceiver()
            unregisterLogReceiver()
            serviceScope.cancel()
            colorAnimation?.stop()
            colorAnimation = null
            glowAnimator?.cancel()
            glowAnimator = null
            productBitmap = null
            scaleDetector = null
            instance = null
        } catch (e: Exception) {
            Log.e(TAG, "Error during cleanup", e)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}*/