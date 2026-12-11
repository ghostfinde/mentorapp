package com.mticon.mentorapp

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.store.PayFastCheckoutActivity
import com.mticon.mentorapp.store.PaymentProviders
import com.mticon.mentorapp.store.PaymentState
import com.mticon.mentorapp.store.PurchaseItem
import com.mticon.mentorapp.tenant.TenantConfig
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.SubscriptionManager
import com.mticon.mentorapp.utils.UiFeedback
import kotlinx.coroutines.launch

/**
 * The mentor's access plans (signals, AI bot, Pair Analysis), paid through
 * PayFast via the server. The server activates the plan on PayFast's ITN and
 * this screen mirrors it into [SubscriptionManager].
 *
 * Launched with [EXTRA_FROM_LICENSE] it returns a result to the licence screen
 * instead of navigating on.
 */
class SubscriptionActivity : AppCompatActivity() {

    private lateinit var kit: ScreenKit
    private lateinit var subscriptionManager: SubscriptionManager
    private var pendingLicenseKey: String? = null
    private var busy = false

    private val checkout = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val state = res.data?.getStringExtra(PayFastCheckoutActivity.EXTRA_STATE)
        val message = res.data?.getStringExtra(PayFastCheckoutActivity.EXTRA_MESSAGE)
        when (state) {
            PaymentState.COMPLETE.name -> lifecycleScope.launch {
                SubscriptionSync.sync(this@SubscriptionActivity)
                AlertDialog.Builder(this@SubscriptionActivity)
                    .setTitle("Subscription active ✓")
                    .setMessage(message ?: "Thanks! Your access is now active.")
                    .setPositiveButton(R.string.bot_pay_done) { _, _ -> finishSuccess() }
                    .setCancelable(false)
                    .show()
            }
            PaymentState.CANCELLED.name -> UiFeedback.info(this, getString(R.string.bot_pay_cancelled))
            PaymentState.PENDING.name -> UiFeedback.info(this, message ?: "Payment pending confirmation.")
            PaymentState.FAILED.name -> UiFeedback.error(this, message ?: "The payment did not go through.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        subscriptionManager = SubscriptionManager(this)
        pendingLicenseKey = intent.getStringExtra(EXTRA_LICENSE_KEY)
        val tenant = TenantRepository.current(this)
        val appName = ThemeManager.appName(this)

        val col = kit.scaffold(this, "Subscription", appName, onBack = { onBackPressedDispatcher.onBackPressed() })

        onBackPressedDispatcher.addCallback(this) {
            if (intent.getBooleanExtra(EXTRA_FROM_LICENSE, false)) returnToLicenseActivation(false) else finish()
        }

        // Current status
        val status = kit.card()
        if (subscriptionManager.hasActiveSubscription()) {
            status.addView(kit.text("ACTIVE", 11f, Color.parseColor("#00E676"), bold = true))
            status.addView(kit.text(subscriptionManager.getSubscriptionType() ?: "Subscription", 18f, kit.colors.textPrimary, bold = true))
            status.addView(kit.text("${subscriptionManager.getDaysRemaining()} days remaining · renew any time to extend", 12f, kit.colors.textSecondary))
        } else {
            status.addView(kit.text("NO ACTIVE PLAN", 11f, kit.colors.textSecondary, bold = true))
            status.addView(kit.text("Subscribe to unlock $appName signals, the AI bot and Pair Analysis.", 14f, kit.colors.textPrimary))
        }
        col.addView(status)

        val onlineCheckout = PaymentProviders.available(tenant).isNotEmpty()
        val plans = if (onlineCheckout) tenant?.subscriptionPlans.orEmpty() else emptyList()
        col.addView(kit.sectionLabel("Plans"))
        if (plans.isEmpty()) {
            col.addView(kit.card().apply {
                addView(kit.text("Contact your mentor for subscription options.", 13f, kit.colors.textSecondary))
            })
        }
        plans.forEach { col.addView(planCard(it)) }

        tenant?.whatsappUrl("Hi, I have a question about the $appName subscription.")?.let { wa ->
            col.addView(kit.button("💬  Ask your mentor on WhatsApp", filled = false) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(wa))) }
            })
        }
        val disclaimer = ThemeManager.disclaimer(this)
        val footer = if (onlineCheckout) "Payments are processed by PayFast in ZAR. $disclaimer" else disclaimer
        col.addView(kit.text(footer, 10f, kit.colors.textSecondary)
            .apply { setPadding(kit.dp(4), kit.dp(20), kit.dp(4), 0) })

        lifecycleScope.launch { SubscriptionSync.sync(this@SubscriptionActivity) }
    }

    private fun planCard(plan: TenantConfig.SubscriptionPlan): LinearLayout {
        val card = kit.card()
        val row = kit.row()
        val left = kit.column()
        left.addView(kit.text(plan.name, 16f, kit.colors.textPrimary, bold = true))
        left.addView(kit.text("${plan.days} days access", 12f, kit.colors.textSecondary))
        row.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(kit.text(plan.priceLabel, 22f, kit.colors.primary, bold = true))
        card.addView(row)
        plan.description?.let { card.addView(kit.text(it, 12f, kit.colors.textSecondary).apply { setPadding(0, kit.dp(6), 0, 0) }) }
        card.addView(kit.button("Subscribe · ${plan.priceLabel}") { buy(plan) })
        return card
    }

    private fun buy(plan: TenantConfig.SubscriptionPlan) {
        if (busy) return
        val provider = PaymentProviders.available(TenantRepository.current(this)).firstOrNull() ?: return
        busy = true
        lifecycleScope.launch {
            try {
                val session = provider.createCheckout(
                    this@SubscriptionActivity,
                    PurchaseItem("subscription", plan.id, plan.name, plan.priceZar)
                )
                checkout.launch(PayFastCheckoutActivity.intent(this@SubscriptionActivity, provider, session))
            } catch (e: Exception) {
                UiFeedback.error(this@SubscriptionActivity, e.message ?: "Couldn't start the payment.")
            } finally {
                busy = false
            }
        }
    }

    private fun finishSuccess() {
        if (intent.getBooleanExtra(EXTRA_FROM_LICENSE, false)) {
            returnToLicenseActivation(true)
        } else {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            finish()
        }
    }

    private fun returnToLicenseActivation(success: Boolean) {
        setResult(
            if (success) RESULT_OK else RESULT_CANCELED,
            Intent().putExtra("subscription_activated", success).putExtra("license_key", pendingLicenseKey)
        )
        finish()
    }

    companion object {
        const val EXTRA_LICENSE_KEY = "license_key"
        const val EXTRA_FROM_LICENSE = "from_license"
    }
}

/** Pulls the student's subscription with the current mentor from the server. */
object SubscriptionSync {
    suspend fun sync(context: Context): Boolean = try {
        val json = ApiClient.get(context, ApiConfig.SUBSCRIPTION_STATUS)
        val sub = json.optJSONObject("subscription")
        SubscriptionManager(context).saveFromServer(
            sub?.optString("type")?.takeIf { it.isNotBlank() },
            sub?.optString("expires_at")?.takeIf { it.isNotBlank() && it != "null" }
        )
        true
    } catch (e: Exception) {
        false
    }
}
