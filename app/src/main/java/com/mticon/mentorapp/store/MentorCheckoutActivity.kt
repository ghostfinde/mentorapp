package com.mticon.mentorapp.store

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mticon.mentorapp.LoginActivity
import com.mticon.mentorapp.ai.ScanManager
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.messages.StudentChatActivity
import com.mticon.mentorapp.messages.mentorQuickReplies
import com.mticon.mentorapp.messages.openMentorChannel
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.UiFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

class MentorCheckoutActivity : AppCompatActivity() {
    private lateinit var kit: ScreenKit
    private lateinit var content: LinearLayout
    private var packId = 0
    private var licenceCheckout = false
    private val checkoutCurrency by lazy { preferredCheckoutCurrency(this) }
    private var licenceShop = false
    private var activatedReference: String? = null
    private var reference: String? = null
    private var requestId = UUID.randomUUID().toString()
    private var loading = false
    private var submitting = false
    private var orderUpdatedAt: String? = null
    private var orderStatus: String? = null
    private var proofCard: LinearLayout? = null
    private var hasSubmittedProof = false
    private var attachment: ProofAttachment? = null

    private data class ProofAttachment(val uri: Uri, val name: String, val requestId: String)

    private val signIn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) refresh()
    }
    private val pickProof = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                attachment = ProofAttachment(uri, PaymentProofFile.displayName(contentResolver, uri), UUID.randomUUID().toString())
                renderProofControls(revealSend = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        packId = intent.getIntExtra(PACK_ID, 0)
        licenceCheckout = intent.getBooleanExtra(LICENCE, false)
        licenceShop = intent.getBooleanExtra(LICENCE_SHOP, false)
        reference = savedInstanceState?.getString(REFERENCE) ?: intent.getStringExtra(REFERENCE)
        requestId = savedInstanceState?.getString("request_id") ?: requestId
        savedInstanceState?.getString("proof_uri")?.let { uri ->
            val name = savedInstanceState.getString("proof_name") ?: "Selected document"
            val id = savedInstanceState.getString("proof_request") ?: UUID.randomUUID().toString()
            attachment = ProofAttachment(uri.toUri(), name, id)
        }
        content = kit.scaffold(this, when {
            licenceShop -> "Buy a licence"
            licenceCheckout && packId == 0 -> "Licence purchases"
            packId > 0 -> "Pay your mentor"
            else -> "Purchase details"
        })
        content.addView(kit.text("Loading…", 14f, kit.colors.textSecondary))
        refresh()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(8000)
                    if (reference != null && (orderStatus == "review" ||
                        licenceCheckout && orderStatus == "approved" && activatedReference != reference)) {
                        refresh(quiet = true)
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(REFERENCE, reference)
        outState.putString("request_id", requestId)
        attachment?.let {
            outState.putString("proof_uri", it.uri.toString())
            outState.putString("proof_name", it.name)
            outState.putString("proof_request", it.requestId)
        }
        super.onSaveInstanceState(outState)
    }

    private fun refresh(quiet: Boolean = false) {
        if (loading || submitting) return
        loading = true
        lifecycleScope.launch {
            try {
                val currentReference = reference
                val kind = if (licenceCheckout) "licence" else "scan"
                when {
                    currentReference != null -> {
                        val result = ApiClient.get(this@MentorCheckoutActivity, ENDPOINT, mapOf("action" to "order", "reference" to currentReference, "supports_usd" to "1"))
                        val order = result.getJSONObject("order")
                        licenceCheckout = order.optString("order_kind") == "licence"
                        val activated = licenceCheckout && order.optString("status") == "approved" &&
                            activatedReference != currentReference && PurchasedLicenceActivation.restore(this@MentorCheckoutActivity, currentReference)
                        if (activated) activatedReference = currentReference
                        renderOrder(result, onlyChanges = quiet && !activated)
                    }
                    licenceShop -> renderLicenceShop(ApiClient.get(this@MentorCheckoutActivity, ENDPOINT,
                        mapOf("action" to "catalog", "order_kind" to "licence", "supports_usd" to "1",
                            "currency" to checkoutCurrency)))
                    packId > 0 -> {
                        val result = ApiClient.get(this@MentorCheckoutActivity, ENDPOINT,
                            mapOf("action" to "catalog", "pack_id" to packId.toString(), "order_kind" to kind,
                                "currency" to checkoutCurrency, "supports_usd" to "1"))
                        renderQuote(result.getJSONObject("quote"))
                    }
                    else -> renderOrders(ApiClient.get(this@MentorCheckoutActivity, ENDPOINT,
                        mapOf("action" to "orders", "order_kind" to kind, "supports_usd" to "1")))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!quiet) renderLoadError(error)
            } finally {
                loading = false
            }
        }
    }

    private fun renderLicenceShop(response: JSONObject) {
        content.removeAllViews()
        content.addView(kit.row().apply {
            addView(kit.button("My purchases", filled = false) {
                startActivity(intent(this@MentorCheckoutActivity, licence = true))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(kit.button("Enter a key", filled = false) { openManualKeyEntry() },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = kit.dp(8) })
        })
        content.addView(kit.text("One-time licence. After your mentor approves payment, the robot loads on this device.", 14f))
        val priceKey = if (checkoutCurrency == "USD") "price_usd" else "price_zar"
        val products = response.optJSONArray("products")?.let { items ->
            (0 until items.length()).map(items::getJSONObject).filterNot { it.isNull(priceKey) }
        }.orEmpty()
        if (products.isEmpty()) {
            content.addView(kit.text("Licences aren’t available in $checkoutCurrency right now."))
            content.addView(kit.button("Contact mentor", filled = false) {
                contactMentor("Hi, I’d like to buy a licence in $checkoutCurrency.")
            })
            return
        }
        var outOfStock = false
        for (product in products) {
            val name = product.getString("name")
            val inStock = product.optBoolean("in_stock")
            outOfStock = outOfStock || !inStock
            content.addView(kit.card().apply {
                addView(kit.text(name, 18f, bold = true))
                addView(kit.text(checkoutPrice(product, checkoutCurrency), 20f, kit.colors.primary, bold = true))
                addView(kit.text("No app subscription required", 13f, kit.colors.textSecondary))
                if (inStock) {
                    addView(kit.button("Buy licence") {
                        startActivity(intent(this@MentorCheckoutActivity, product.getInt("id"), licence = true))
                    })
                } else {
                    addView(kit.text("Sold out", 15f, bold = true))
                    addView(kit.text("You can pay once your mentor restocks this licence.", 13f, kit.colors.textSecondary))
                    addView(kit.button("Ask mentor about availability", filled = false) {
                        contactMentor("Hi, when will the $name licence be available?")
                    })
                }
            })
        }
        if (outOfStock) {
            content.addView(kit.button("Refresh availability", filled = false) { refresh() })
        }
    }

    private fun checkoutPrice(data: JSONObject, currency: String = data.optString("currency", "ZAR")): String =
        if (currency == "USD") "US\$${data.getString("price_usd")}" else "R${data.getString("price_zar")}"

    private fun renderQuote(quote: JSONObject) {
        content.removeAllViews()
        val methods = quote.optJSONArray("methods")
        if (methods == null || methods.length() == 0) {
            content.addView(kit.text("Your mentor hasn’t enabled payment methods for this purchase yet."))
            return
        }
        content.addView(kit.card().apply {
            addView(kit.text(quote.getString("pack_name"), 19f, bold = true))
            val item = if (licenceCheckout) "One-time licence" else "${quote.getInt("scans")} scans"
            addView(kit.text("${checkoutPrice(quote)} · $item", 15f, kit.colors.primary))
            if (!quote.isNull("base_price_usd")) {
                addView(kit.text("Converted from US\$${quote.getString("base_price_usd")}", 13f, kit.colors.textSecondary))
            }
        })
        val choices = RadioGroup(this)
        for (index in 0 until methods.length()) {
            val method = methods.getJSONObject(index)
            choices.addView(RadioButton(this).apply {
                id = View.generateViewId()
                tag = method.getString("id")
                text = method.getString("label")
                minHeight = kit.dp(46)
                setTextColor(kit.colors.textPrimary)
                buttonTintList = ColorStateList.valueOf(kit.colors.primary)
            })
        }
        choices.check(choices.getChildAt(0).id)
        content.addView(kit.card().apply {
            addView(kit.text("Payment method", 16f, bold = true))
            addView(choices)
            addView(kit.text("Your mentor’s payment details and your reference appear on the next screen.", 13f, kit.colors.textSecondary))
        })
        val terms = quote.optString("terms")
        val accept = CheckBox(this).apply {
            text = if (terms.isBlank()) "I agree to this purchase and price" else "I accept the payment terms"
            minHeight = kit.dp(46)
            setTextColor(kit.colors.textPrimary)
            buttonTintList = ColorStateList.valueOf(kit.colors.primary)
        }
        content.addView(kit.card().apply {
            if (terms.isNotBlank()) {
                addView(kit.text("Payment terms", 16f, bold = true))
                addView(kit.text(terms, 14f, kit.colors.textSecondary))
            }
            addView(accept)
        })
        val submit = kit.button("Continue to payment") { view ->
            val method = choices.findViewById<RadioButton>(choices.checkedRadioButtonId)?.tag as? String
            if (method != null && accept.isChecked && !submitting) createOrder(quote, method, view)
        }
        submit.isEnabled = false
        submit.alpha = .55f
        accept.setOnCheckedChangeListener { _, checked ->
            submit.isEnabled = checked && !submitting
            submit.alpha = if (submit.isEnabled) 1f else .55f
        }
        content.addView(submit)
    }

    private fun createOrder(quote: JSONObject, method: String, button: View) {
        submitting = true
        button.isEnabled = false
        lifecycleScope.launch {
            var reloadQuote = false
            try {
                val data = JSONObject()
                    .put("action", "create").put("pack_id", packId).put("method", method)
                    .put("order_kind", if (licenceCheckout) "licence" else "scan")
                    .put("currency", checkoutCurrency).put("supports_usd", true)
                    .put("version", quote.getString("version")).put("request_id", requestId).put("accept_terms", true)
                val response = ApiClient.post(this@MentorCheckoutActivity, ENDPOINT, data)
                renderOrder(response)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: ApiClient.ApiException) {
                when (error.code) {
                    "SIGN_IN_REQUIRED" -> openSignIn()
                    "CHECKOUT_CHANGED" -> {
                        reloadQuote = true
                        UiFeedback.info(this@MentorCheckoutActivity, error.message ?: "Review the updated checkout.")
                    }
                    else -> UiFeedback.error(this@MentorCheckoutActivity, error.message ?: "Couldn't create your order.")
                }
            } catch (error: Exception) {
                UiFeedback.error(this@MentorCheckoutActivity, error.message ?: "Couldn't create your order.")
            } finally {
                submitting = false
                button.isEnabled = true
                if (reloadQuote) refresh()
            }
        }
    }

    private fun renderOrders(response: JSONObject) {
        updateBalance(response)
        content.removeAllViews()
        val orders = response.optJSONArray("orders")
        if (orders == null || orders.length() == 0) {
            content.addView(kit.card().apply { addView(kit.text("Your mentor payment orders will appear here.")) })
        } else {
            for (index in 0 until orders.length()) {
                val order = orders.getJSONObject(index)
                content.addView(kit.card().apply {
                    addView(kit.text(order.getString("pack_name"), 16f, bold = true))
                    addView(kit.text("${order.getString("reference")} · ${checkoutPrice(order)}", 13f, kit.colors.textSecondary))
                    addView(kit.button(orderStatusLabel(order.getString("status")), filled = false) {
                        startActivity(intent(this@MentorCheckoutActivity, reference = order.getString("reference")))
                    })
                })
            }
        }
        content.addView(kit.button("Refresh purchases", filled = false) { refresh() })
    }

    private fun renderOrder(response: JSONObject, onlyChanges: Boolean = false) {
        updateBalance(response)
        val order = response.getJSONObject("order")
        val status = order.getString("status")
        val updatedAt = order.optString("updated_at")
        if (onlyChanges && status == orderStatus && updatedAt == orderUpdatedAt) return
        val ref = order.getString("reference")
        reference = ref
        orderStatus = status
        orderUpdatedAt = updatedAt
        licenceCheckout = order.optString("order_kind") == "licence"
        hasSubmittedProof = order.optBoolean("has_proof")
        proofCard = null
        content.removeAllViews()
        content.addView(kit.card().apply {
            addView(kit.text(order.getString("pack_name"), 19f, bold = true))
            addView(kit.text(orderStatusLabel(status), 15f, kit.colors.primary, bold = true))
            addView(kit.text(checkoutPrice(order), 24f, kit.colors.primary, bold = true))
            val item = if (licenceCheckout) "One-time licence" else "${order.getInt("scans")} scans"
            addView(kit.text(item, 13f, kit.colors.textSecondary))
            addView(label("Payment reference", ref))
            addView(kit.button("Copy reference", filled = false) { copy("Payment reference", ref) })
        })
        if (status == "approved") {
            attachment = null
            if (licenceCheckout) {
                if (activatedReference == ref) {
                    content.addView(kit.text("Your mentor approved this payment. Your robot is ready on Home."))
                    content.addView(kit.button("Back to Home") {
                        startActivity(Intent(this, com.mticon.mentorapp.MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        finish()
                    })
                } else {
                    content.addView(kit.text("Payment approved. Checking licence activation on this device…"))
                }
            } else {
                content.addView(kit.text("Your mentor approved this payment. The scans are in your balance."))
            }
            setResult(RESULT_OK)
        } else {
            val payment = order.getJSONObject("method")
            content.addView(kit.card().apply {
                addView(kit.text(payment.getString("label"), 17f, bold = true))
                val bank = payment.optJSONArray("bank_details")
                if (bank != null) for (index in 0 until bank.length()) {
                    val item = bank.getJSONObject(index)
                    addView(label(item.getString("label"), item.getString("value")))
                    if (item.getString("label") == "Account number") {
                        addView(kit.button("Copy account number", filled = false) { copy("Account number", item.getString("value")) })
                    }
                }
                if (payment.has("wallet")) {
                    addView(label("Amount", "${payment.getString("amount_usdt")} USDT"))
                    addView(label("Network", payment.getString("network")))
                    addView(label("Wallet address", payment.getString("wallet")))
                    addView(kit.button("Copy wallet address", filled = false) { copy("USDT wallet address", payment.getString("wallet")) })
                }
                val shapId = payment.optString("shap_id")
                if (shapId.isNotBlank()) {
                    payment.optString("bank_name").takeIf { it.isNotBlank() }?.let { addView(label("Bank", it)) }
                    payment.optString("recipient").takeIf { it.isNotBlank() }?.let { addView(label("Expected recipient", it)) }
                    val hasBankSuffix = '@' in shapId
                    addView(label(if (hasBankSuffix) "ShapID" else "Registered cellphone", shapId))
                    val copyNumber = kit.button("Copy number", filled = false) {
                        copy("PayShap number", shapId.substringBefore('@'))
                    }
                    if (hasBankSuffix) {
                        addView(kit.row().apply {
                            addView(copyNumber, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                            addView(kit.button("Copy ShapID", filled = false) { copy("ShapID", shapId) },
                                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                    marginStart = kit.dp(6)
                                })
                        })
                    } else {
                        addView(copyNumber)
                    }
                }
                val instructions = if (shapId.isBlank()) payment.optString("instructions")
                    else payment.optString("payshap_note", payment.optString("instructions").substringAfter("\n\n", ""))
                if (instructions.isNotBlank()) addView(label("Payment instructions", instructions))
                payment.optString("url").takeIf { it.startsWith("https://") }?.let { url ->
                    addView(kit.button("Open payment link") {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            .onFailure { UiFeedback.error(this@MentorCheckoutActivity, "Couldn't open the payment link.") }
                    })
                }
            })
            if (!order.isNull("review_note")) {
                order.optString("review_note").takeIf { it.isNotBlank() }?.let { content.addView(label("Note from your mentor", it)) }
            }
            val card = kit.card()
            proofCard = card
            content.addView(card)
            renderProofControls()
        }
        val terms = order.optString("terms")
        if (terms.isNotBlank()) {
            content.addView(kit.button("View accepted terms", filled = false) {
                AlertDialog.Builder(this).setTitle("Payment terms").setMessage(terms).setPositiveButton("Close", null).show()
            })
        }
        content.addView(kit.button("Contact mentor", filled = false) {
            val purchase = if (licenceCheckout) "licence" else "scan pack"
            contactMentor("Hi, I have a question about $purchase purchase $ref.", ref)
        })
        content.addView(kit.button("Refresh status", filled = false) { refresh() })
    }

    private fun contactMentor(message: String, purchaseReference: String? = null) {
        val draft = purchaseReference?.let { "About purchase $it: " } ?: message
        val chat = { startActivity(StudentChatActivity.intent(this, draft, purchaseReference)) }
        val channels = mentorQuickReplies(TenantRepository.current(this), message)
        if (channels.isEmpty()) {
            chat()
            return
        }
        AlertDialog.Builder(this).setTitle("Contact your mentor")
            .setItems((channels.map { it.first } + "In-app chat").toTypedArray()) { _, index ->
                val channel = channels.getOrNull(index)
                if (channel == null) chat() else openMentorChannel(channel.first, channel.second)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun renderProofControls(revealSend: Boolean = false) {
        val card = proofCard ?: return
        card.removeAllViews()
        card.addView(kit.text("Proof of payment", 16f, bold = true))
        val selected = attachment
        if (selected == null) {
            val message = if (hasSubmittedProof && orderStatus == "review") "Your mentor has received your proof and will review it."
                else "Choose a PDF, JPG or PNG up to 2 MB, then send it to your mentor."
            card.addView(kit.text(message, 13f, kit.colors.textSecondary))
        } else {
            card.addView(label("Selected file", selected.name))
            val send = kit.button(if (submitting) "Sending proof…" else "Send proof") { uploadProof(selected) }.apply {
                isEnabled = !submitting
            }
            card.addView(send)
            if (revealSend) {
                send.doOnLayout { it.requestRectangleOnScreen(Rect(0, 0, it.width, it.height), false) }
            }
        }
        val chooseLabel = when {
            selected != null -> "Choose a different file"
            hasSubmittedProof -> "Choose replacement proof"
            else -> "Choose proof of payment"
        }
        card.addView(kit.button(chooseLabel, filled = selected == null) {
            pickProof.launch(PaymentProofFile.types)
        }.apply { isEnabled = !submitting })
    }

    private fun uploadProof(selected: ProofAttachment) {
        val ref = reference ?: return
        if (submitting) return
        submitting = true
        renderProofControls()
        lifecycleScope.launch {
            try {
                val data = PaymentProofFile.read(contentResolver, selected.uri)
                val result = ApiClient.uploadPaymentProof(this@MentorCheckoutActivity, ENDPOINT, ref, data, selected.requestId)
                attachment = null
                renderOrder(result)
                UiFeedback.success(this@MentorCheckoutActivity, "Proof sent to your mentor.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error is ApiClient.ApiException && error.code == "SIGN_IN_REQUIRED") {
                    openSignIn()
                } else {
                    UiFeedback.error(this@MentorCheckoutActivity, error.message ?: "Couldn't send the proof. Try again.")
                }
            } finally {
                submitting = false
                renderProofControls()
            }
        }
    }

    private fun updateBalance(response: JSONObject) {
        if (response.has("balance")) ScanManager(this).setCachedBalance(response.getInt("balance"))
    }

    private fun openManualKeyEntry() {
        startActivity(Intent(this, com.mticon.mentorapp.ManageLicensesActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    private fun renderLoadError(error: Exception) {
        content.removeAllViews()
        content.addView(kit.text(error.message ?: "Couldn't load checkout."))
        if (licenceShop) {
            content.addView(kit.button("Enter an existing key", filled = false) { openManualKeyEntry() })
        }
        if (error is ApiClient.ApiException && error.code == "SIGN_IN_REQUIRED") {
            content.addView(kit.button("Sign in") { openSignIn() })
        } else {
            content.addView(kit.button("Try again") { refresh() })
        }
    }

    private fun label(name: String, value: String) = kit.column().apply {
        setPadding(0, kit.dp(8), 0, 0)
        addView(kit.text(name, 12f, kit.colors.textSecondary))
        addView(kit.text(value, 15f).apply { setTextIsSelectable(true) })
    }

    private fun copy(label: String, value: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, value))
        UiFeedback.info(this, "$label copied.")
    }

    private fun openSignIn() {
        signIn.launch(Intent(this, LoginActivity::class.java).putExtra(LoginActivity.EXTRA_RETURN_TO_STORE, true))
    }

    private fun orderStatusLabel(status: String): String = when (status) {
        "review" -> "Proof sent · awaiting approval"
        "approved" -> "Approved"
        "changes_requested" -> "New proof requested"
        else -> "Awaiting proof"
    }

    companion object {
        const val ENDPOINT = "scans/mentor_store.php"
        private const val PACK_ID = "mentor_pack_id"
        private const val REFERENCE = "mentor_purchase_reference"
        private const val LICENCE = "mentor_licence_checkout"
        private const val LICENCE_SHOP = "mentor_licence_shop"

        fun intent(context: Context, packId: Int = 0, reference: String? = null, licence: Boolean = false,
            licenceShop: Boolean = false): Intent = Intent(context, MentorCheckoutActivity::class.java)
            .putExtra(PACK_ID, packId).putExtra(REFERENCE, reference)
            .putExtra(LICENCE, licence || licenceShop).putExtra(LICENCE_SHOP, licenceShop)
    }
}
