package com.mticon.mentorapp.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.snackbar.Snackbar
import java.io.File
import java.io.FileOutputStream

/**
 * One way of telling the user something happened.
 *
 * A Snackbar anchored to the activity's content view, tinted by the active skin.
 * Every call can carry an optional action (label + callback).
 */
object UiFeedback {

    private enum class Kind { INFO, SUCCESS, ERROR }

    fun info(activity: Activity, message: String, actionLabel: String? = null, action: (() -> Unit)? = null) =
        show(activity, message, Kind.INFO, Snackbar.LENGTH_LONG, actionLabel, action)

    fun success(activity: Activity, message: String, actionLabel: String? = null, action: (() -> Unit)? = null) =
        show(activity, message, Kind.SUCCESS, Snackbar.LENGTH_LONG, actionLabel, action)

    fun error(activity: Activity, message: String, actionLabel: String? = null, action: (() -> Unit)? = null) =
        show(activity, message, Kind.ERROR, Snackbar.LENGTH_LONG, actionLabel, action)

    /** Stays until the user acts on it or swipes it away. */
    fun persistent(activity: Activity, message: String, actionLabel: String, action: () -> Unit) =
        show(activity, message, Kind.INFO, Snackbar.LENGTH_INDEFINITE, actionLabel, action)

    private fun show(
        activity: Activity,
        message: String,
        kind: Kind,
        duration: Int,
        actionLabel: String?,
        action: (() -> Unit)?
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val root = activity.findViewById<View>(android.R.id.content) ?: return
        try {
            val bar = Snackbar.make(root, message, duration)
            val colors = ThemeHelper.colors(activity)
            val bg = when (kind) {
                Kind.INFO -> colors.cardBackground
                Kind.SUCCESS -> Color.parseColor("#0F3D2E")
                Kind.ERROR -> Color.parseColor("#4A1420")
            }
            bar.setBackgroundTint(bg)
            bar.setTextColor(Color.WHITE)
            bar.setTextMaxLines(4)
            if (actionLabel != null && action != null) {
                bar.setActionTextColor(colors.primary)
                bar.setAction(actionLabel) { action() }
            }
            bar.show()
        } catch (e: Exception) {
            Log.w("UiFeedback", "Snackbar failed: ${e.message}")
        }
    }
}

// ─── Haptics ────────────────────────────────────────────────────────────────

/** Light tick for ordinary taps. */
fun View.tapHaptic() {
    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
}

/** Firmer pulse for consequential actions (execute trade, finish lesson). */
fun View.confirmHaptic() {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        HapticFeedbackConstants.CONFIRM
    } else {
        HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(constant)
}

// ─── Entrance motion ────────────────────────────────────────────────────────

object Reveal {

    private const val STEP_MS = 55L
    private const val DURATION_MS = 320L

    /** Fades and lifts each visible view in, one short beat after the previous. */
    fun stagger(vararg views: View?, liftDp: Float = 14f, stepMs: Long = STEP_MS, durationMs: Long = DURATION_MS) {
        val first = views.firstOrNull { it != null } ?: return
        if (UiStyle.motionStyle(first.context) == UiStyle.MotionStyle.REDUCED) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !android.animation.ValueAnimator.areAnimatorsEnabled()) return
        var index = 0
        for (v in views) {
            if (v == null || v.visibility != View.VISIBLE) continue
            val lift = liftDp * v.resources.displayMetrics.density
            v.alpha = 0f
            v.translationY = lift
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * stepMs)
                .setDuration(durationMs)
                .setInterpolator(DecelerateInterpolator())
                .start()
            index++
        }
    }

    /** A quick press-in / spring-out, then runs [after]. */
    fun pressFeedback(view: View, after: () -> Unit) {
        view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            after()
        }.start()
    }
}

// ─── Offline banner ─────────────────────────────────────────────────────────

/**
 * Adds a thin "You're offline" strip to the top of the activity that shows and
 * hides itself with connectivity. Unregisters with the activity lifecycle.
 */
fun androidx.appcompat.app.AppCompatActivity.attachOfflineBanner() {
    val content = findViewById<FrameLayout>(android.R.id.content) ?: return
    val banner = TextView(this).apply {
        text = "You're offline — showing saved data"
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        gravity = Gravity.CENTER
        setBackgroundColor(Color.parseColor("#B3263238"))
        val pad = (6 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        visibility = View.GONE
        elevation = 20f
    }
    content.addView(
        banner,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)
    )

    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    val main = Handler(Looper.getMainLooper())
    fun update() {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        main.post { banner.visibility = if (online) View.GONE else View.VISIBLE }
    }
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = update()
        override fun onLost(network: Network) = update()
    }
    lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            runCatching {
                cm.registerNetworkCallback(
                    NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                    callback
                )
            }
            update()
        }

        override fun onStop(owner: LifecycleOwner) {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    })
}

// ─── Share a view as an image ───────────────────────────────────────────────

object ViewShare {

    /** Renders [view] to a PNG in the cache and opens the share sheet. */
    fun shareView(activity: Activity, view: View, fileName: String, subject: String, body: String): Boolean {
        try {
            if (view.width == 0 || view.height == 0) return false
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(ThemeHelper.colors(activity).background)
            view.draw(canvas)

            val dir = File(activity.cacheDir, "shared").apply { mkdirs() }
            val safe = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
                if (it.endsWith(".png")) it else "$it.png"
            }
            val file = File(dir, safe)
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.provider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(Intent.createChooser(intent, subject))
            return true
        } catch (e: Exception) {
            Log.e("ViewShare", "Share failed", e)
            return false
        }
    }
}
