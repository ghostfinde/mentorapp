package com.mticon.mentorapp.store

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.R
import com.mticon.mentorapp.ui.ScreenKit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Hosts a provider's checkout page, then waits for the server to confirm the
 * payment (PayFast ITN). Returns RESULT_OK with [EXTRA_BALANCE] on success.
 *
 * Nothing is credited from the redirect itself — a redirect can be faked; the
 * server-to-server notification can't.
 */
class PayFastCheckoutActivity : AppCompatActivity() {

    private lateinit var kit: ScreenKit
    private lateinit var web: WebView
    private lateinit var waiting: View
    private lateinit var session: CheckoutSession
    private lateinit var provider: PaymentProvider
    private var finishing = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        @Suppress("DEPRECATION")
        session = intent.getSerializableExtra(EXTRA_SESSION) as? CheckoutSession ?: run { finish(); return }
        provider = PaymentProviders.byId(intent.getStringExtra(EXTRA_PROVIDER)) ?: PayFastProvider

        val title = getString(R.string.bot_pay_secure) + if (session.sandbox) " · TEST MODE" else ""
        val col = kit.scaffold(this, title, provider.displayName, scroll = false, onBack = { confirmCancel() })

        val frame = FrameLayout(this)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            setBackgroundColor(Color.WHITE)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    intercept(request.url.toString())

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = intercept(url)

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    intercept(url)
                }
            }
        }
        frame.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        waiting = kit.column().apply {
            gravity = android.view.Gravity.CENTER
            setBackgroundColor(kit.colors.background)
            addView(ProgressBar(context).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(kit.colors.primary) })
            addView(kit.text("Confirming your payment…", 15f, kit.colors.textPrimary).apply { setPadding(0, kit.dp(16), 0, 0) })
            addView(kit.text("This takes a few seconds. Don't close the app.", 12f, kit.colors.textSecondary))
            visibility = View.GONE
            isClickable = true
        }
        frame.addView(waiting, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        col.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        col.setPadding(0, 0, 0, 0)

        onBackPressedDispatcher.addCallback(this) {
            if (web.canGoBack()) web.goBack() else confirmCancel()
        }

        web.loadUrl(session.checkoutUrl)
    }

    /** Catches the return / cancel pages; anything else loads normally. */
    private fun intercept(url: String): Boolean {
        if (finishing) return true
        return when {
            url.startsWith(session.returnUrlPrefix) -> { pollForConfirmation(); true }
            url.startsWith(session.cancelUrlPrefix) -> { done(PaymentState.CANCELLED, null, null); true }
            !url.startsWith("http") -> {
                // Bank / wallet apps (e.g. SnapScan, Zapper) use their own schemes.
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                true
            }
            else -> false
        }
    }

    private fun pollForConfirmation() {
        if (finishing) return
        finishing = true
        waiting.visibility = View.VISIBLE
        lifecycleScope.launch {
            // PayFast's ITN normally lands within seconds; give it up to ~60s.
            repeat(30) {
                val status = runCatching { provider.status(this@PayFastCheckoutActivity, session.reference) }.getOrNull()
                when (status?.state) {
                    PaymentState.COMPLETE -> return@launch done(PaymentState.COMPLETE, status.message, status.balance)
                    PaymentState.FAILED, PaymentState.CANCELLED -> return@launch done(status.state, status.message, null)
                    else -> delay(2000)
                }
            }
            done(PaymentState.PENDING, "Your payment is still being confirmed. Your scans will appear automatically once it clears.", null)
        }
    }

    private fun confirmCancel() {
        AlertDialog.Builder(this)
            .setTitle(R.string.bot_pay_cancel_title)
            .setMessage(R.string.bot_pay_cancel_body)
            .setPositiveButton(R.string.bot_pay_cancel_yes) { _, _ -> done(PaymentState.CANCELLED, null, null) }
            .setNegativeButton(R.string.bot_pay_cancel_continue, null)
            .show()
    }

    private fun done(state: PaymentState, message: String?, balance: Int?) {
        val data = Intent()
            .putExtra(EXTRA_STATE, state.name)
            .putExtra(EXTRA_MESSAGE, message)
            .putExtra(EXTRA_REFERENCE, session.reference)
        balance?.let { data.putExtra(EXTRA_BALANCE, it) }
        setResult(if (state == PaymentState.COMPLETE) Activity.RESULT_OK else Activity.RESULT_CANCELED, data)
        finish()
    }

    override fun onDestroy() {
        runCatching { web.destroy() }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SESSION = "session"
        const val EXTRA_PROVIDER = "provider"
        const val EXTRA_STATE = "state"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_BALANCE = "balance"
        const val EXTRA_REFERENCE = "reference"

        fun intent(context: Context, provider: PaymentProvider, session: CheckoutSession): Intent =
            Intent(context, PayFastCheckoutActivity::class.java)
                .putExtra(EXTRA_SESSION, session)
                .putExtra(EXTRA_PROVIDER, provider.id)
    }
}
