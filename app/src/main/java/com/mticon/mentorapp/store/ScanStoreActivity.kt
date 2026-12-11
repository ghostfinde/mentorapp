package com.mticon.mentorapp.store

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.R
import com.mticon.mentorapp.ai.ScanManager
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.messages.StudentChatActivity
import com.mticon.mentorapp.messages.mentorQuickReplies
import com.mticon.mentorapp.messages.quickReplyRow
import com.mticon.mentorapp.tenant.TenantConfig
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.confirmHaptic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * The mentor's scan packs, their prices, and the ways to get scans:
 * buy a pack, redeem a code from the mentor, or contact the mentor.
 * Balances are per mentor and owned by the server.
 */
class ScanStoreActivity : AppCompatActivity() {

    private lateinit var kit: ScreenKit
    private lateinit var scanManager: ScanManager
    private lateinit var balanceText: TextView
    private lateinit var balanceSub: TextView
    private var tenant: TenantConfig? = null
    private var busy = false
    private val preferredCurrency by lazy { preferredCheckoutCurrency(this) }

    private val checkoutLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        val state = data?.getStringExtra(PayFastCheckoutActivity.EXTRA_STATE)
        val message = data?.getStringExtra(PayFastCheckoutActivity.EXTRA_MESSAGE)
        when (state) {
            PaymentState.COMPLETE.name -> {
                val bal = data.getIntExtra(PayFastCheckoutActivity.EXTRA_BALANCE, -1)
                if (bal >= 0) scanManager.setCachedBalance(bal)
                renderBalance()
                confirmHaptic()
                AlertDialog.Builder(this)
                    .setTitle("Payment received ✓")
                    .setMessage(message ?: "Your scans have been added.")
                    .setPositiveButton(R.string.bot_pay_done) { _, _ -> setResult(RESULT_OK); refreshBalance() }
                    .show()
            }
            PaymentState.CANCELLED.name -> UiFeedback.info(this, getString(R.string.bot_pay_cancelled))
            PaymentState.FAILED.name -> UiFeedback.error(this, message ?: "The payment did not go through.")
            PaymentState.PENDING.name -> UiFeedback.info(this, message ?: "Payment pending.")
        }
        refreshBalance()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        scanManager = ScanManager(this)
        tenant = TenantRepository.current(this)
        val appName = ThemeManager.appName(this)

        val col = kit.scaffold(this, getString(R.string.store_title), "$appName · ${ThemeManager.scannerName(this)}")

        intent.getStringExtra(EXTRA_REASON)?.takeIf { it.isNotBlank() }?.let { reason ->
            col.addView(kit.card(12).apply {
                background = kit.cardDrawable(Color.parseColor("#66FFB300"))
                addView(kit.text(reason, 13f, Color.parseColor("#FFE082")))
            })
        }

        // Balance
        val balCard = kit.card()
        balCard.addView(kit.text("YOUR SCANS", 11f, kit.colors.textSecondary, bold = true))
        balanceText = kit.text("—", 34f, kit.colors.primary, bold = true)
        balanceSub = kit.text("with $appName", 12f, kit.colors.textSecondary)
        balCard.addView(balanceText)
        balCard.addView(balanceSub)
        col.addView(balCard)
        val contactPanel = kit.column()
        col.addView(contactPanel)
        fun showContacts(config: TenantConfig?) {
            val channels = mentorQuickReplies(config, "Hi, I have a question about buying AI scans for $appName.")
            contactPanel.removeAllViews()
            if (channels.isNotEmpty()) {
                contactPanel.addView(kit.sectionLabel("Quick replies"))
                contactPanel.addView(kit.quickReplyRow(this, channels))
            }
        }
        showContacts(tenant)
        col.addView(kit.row().apply {
            val purchases = kit.button("My purchases", filled = false) {
                startActivity(MentorCheckoutActivity.intent(this@ScanStoreActivity))
            }
            val chat = kit.button("In-app chat", filled = false) {
                startActivity(StudentChatActivity.intent(this@ScanStoreActivity))
            }
            addView(purchases, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(chat, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = kit.dp(8) })
        })

        col.addView(kit.sectionLabel("Scan packs"))
        val packsPanel = kit.column()
        col.addView(packsPanel)
        val cachedPacks = tenant?.scanPacks.orEmpty()
        showPacks(packsPanel, cachedPacks)
        lifecycleScope.launch {
            val updated = TenantRepository.refresh(this@ScanStoreActivity)
            showContacts(updated)
            val currentPacks = updated?.scanPacks.orEmpty()
            if (currentPacks != cachedPacks) showPacks(packsPanel, currentPacks)
        }

        // Redeem
        col.addView(kit.sectionLabel(getString(R.string.scan_code_title)))
        val redeem = kit.card()
        redeem.addView(kit.text(getString(R.string.scan_code_blurb), 13f, kit.colors.textSecondary))
        val input = kit.input(getString(R.string.scan_code_hint)).apply {
            filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(40))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            gravity = Gravity.CENTER
        }
        redeem.addView(input)
        lateinit var redeemBtn: TextView
        redeemBtn = kit.button(getString(R.string.scan_code_redeem)) {
            if (busy) return@button
            busy = true
            redeemBtn.text = getString(R.string.scan_code_checking)
            lifecycleScope.launch {
                when (val r = scanManager.redeem(input.text.toString())) {
                    is ScanManager.RedeemResult.Success -> {
                        input.setText("")
                        renderBalance()
                        redeemBtn.confirmHaptic()
                        UiFeedback.success(this@ScanStoreActivity, getString(R.string.scan_code_success_balance, r.scans, r.balance))
                        setResult(RESULT_OK)
                    }
                    is ScanManager.RedeemResult.Failure -> UiFeedback.error(this@ScanStoreActivity, r.message)
                }
                busy = false
                redeemBtn.text = getString(R.string.scan_code_redeem)
            }
        }
        redeem.addView(redeemBtn)
        col.addView(redeem)

        col.addView(kit.text(ThemeManager.disclaimer(this), 10f, kit.colors.textSecondary).apply {
            setPadding(kit.dp(4), kit.dp(24), kit.dp(4), 0)
        })

        renderBalance()
    }

    override fun onResume() {
        super.onResume()
        refreshBalance()
    }

    private fun showPacks(panel: LinearLayout, packs: List<TenantConfig.ScanPack>) {
        panel.removeAllViews()
        val pricedPacks = packs.mapNotNull { pack ->
            val amount = if (preferredCurrency == "USD") pack.priceUsd else pack.priceZar.takeIf { it > 0 }
            amount?.let { pack to it }
        }
        if (pricedPacks.isEmpty()) {
            panel.addView(kit.card().apply {
                addView(kit.text("Scan packs aren’t available in $preferredCurrency right now. You can redeem a code or contact your mentor.", 13f, kit.colors.textSecondary))
            })
            return
        }
        pricedPacks.forEach { (pack, amount) -> panel.addView(packCard(pack, amount)) }
        panel.addView(kit.text(
            "Scans are added after your payment is confirmed. Check My purchases for payments sent to your mentor.",
            11f, kit.colors.textSecondary
        ).apply { setPadding(kit.dp(4), kit.dp(4), kit.dp(4), kit.dp(8)) })
    }

    private fun packCard(pack: TenantConfig.ScanPack, amount: Double): LinearLayout {
        val card = kit.card()
        if (pack.popular) card.background = kit.cardDrawable(kit.colors.primary)
        val top = kit.row()
        val left = kit.column()
        left.addView(kit.text(pack.name, 16f, kit.colors.textPrimary, bold = true))
        left.addView(kit.text("${pack.scans} AI scans", 12f, kit.colors.textSecondary))
        top.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (pack.popular) top.addView(kit.pill("POPULAR"))
        card.addView(top)

        val priceLabel = formatPackPrice(amount)
        val unitPrice = formatPackPrice(amount / pack.scans)
        card.addView(kit.row().apply {
            setPadding(0, kit.dp(8), 0, 0)
            addView(kit.text(priceLabel, 24f, kit.colors.primary, bold = true))
            addView(kit.text("  · $unitPrice per scan", 12f, kit.colors.textSecondary))
        })
        card.addView(kit.button("Buy ${pack.scans} scans · $priceLabel") { buy(pack) })
        return card
    }

    private fun formatPackPrice(amount: Double): String {
        val symbol = if (preferredCurrency == "USD") "US\$" else "R"
        return symbol + String.format(Locale.US, "%.2f", amount)
    }

    private fun buy(pack: TenantConfig.ScanPack) {
        if (busy) return
        val packId = pack.id.toIntOrNull() ?: run {
            UiFeedback.error(this, "This scan pack isn't available.")
            return
        }
        if (preferredCurrency == "USD" || PaymentProviders.available(TenantRepository.current(this)).isEmpty()) {
            startActivity(MentorCheckoutActivity.intent(this, packId = packId))
            return
        }
        busy = true
        lifecycleScope.launch {
            var manualAvailable = false
            var fallbackToPayFast = false
            try {
                manualAvailable = ApiClient.get(this@ScanStoreActivity, MentorCheckoutActivity.ENDPOINT)
                    .optBoolean("available")
                fallbackToPayFast = !manualAvailable
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: ApiClient.ApiException) {
                if (error.httpStatus == 404) fallbackToPayFast = true
                else UiFeedback.error(this@ScanStoreActivity, error.message ?: "Couldn't load payment methods.")
            } catch (error: Exception) {
                UiFeedback.error(this@ScanStoreActivity, error.message ?: "Couldn't load payment methods.")
            } finally {
                busy = false
            }
            if (manualAvailable) {
                AlertDialog.Builder(this@ScanStoreActivity)
                    .setTitle("Choose how to pay")
                    .setItems(arrayOf("Pay your mentor", "PayFast")) { _, option ->
                        if (option == 0) {
                            startActivity(MentorCheckoutActivity.intent(this@ScanStoreActivity, packId = packId))
                        } else {
                            buyWithPayFast(pack)
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else if (fallbackToPayFast) {
                buyWithPayFast(pack)
            }
        }
    }

    private fun buyWithPayFast(pack: TenantConfig.ScanPack) {
        if (busy) return
        val providers = PaymentProviders.available(TenantRepository.current(this))
        if (providers.isEmpty()) {
            UiFeedback.error(this, "Online payment isn't available. Use a code from your mentor.")
            return
        }
        val provider = providers.first()
        busy = true
        lifecycleScope.launch {
            try {
                val session = provider.createCheckout(
                    this@ScanStoreActivity,
                    PurchaseItem("scan_pack", pack.id, pack.name, pack.priceZar, pack.scans)
                )
                checkoutLauncher.launch(PayFastCheckoutActivity.intent(this@ScanStoreActivity, provider, session))
            } catch (e: ApiClient.UnreachableException) {
                UiFeedback.error(this@ScanStoreActivity, e.message ?: "You're offline.")
            } catch (e: Exception) {
                UiFeedback.error(this@ScanStoreActivity, e.message ?: "Couldn't start the payment.")
            } finally {
                busy = false
            }
        }
    }

    private fun renderBalance() {
        val b = scanManager.cachedBalance()
        balanceText.text = if (b < 0) "—" else b.toString()
        balanceText.setTextColor(if (b == 0) Color.parseColor("#FF5252") else kit.colors.primary)
    }

    private fun refreshBalance() {
        lifecycleScope.launch {
            runCatching { scanManager.refreshBalance() }
                .onSuccess {
                    renderBalance()
                    if (it.freeRemaining > 0) balanceSub.text = "with ${ThemeManager.appName(this@ScanStoreActivity)} · includes ${it.freeRemaining} free"
                }
                .onFailure { if (scanManager.cachedBalance() < 0) balanceSub.text = "Couldn't load your balance — check your connection" }
        }
    }

    private fun confirmHaptic() = window.decorView.confirmHaptic()

    companion object {
        const val EXTRA_REASON = "reason"
    }
}
