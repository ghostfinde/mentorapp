package com.mticon.mentorapp.store

import android.content.Context
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.tenant.TenantConfig
import org.json.JSONObject

/**
 * A way to pay for something sold by the mentor (scan packs, licences).
 *
 * The app never holds merchant keys: a provider asks the MentorApp server to
 * create a payment, the server signs it and returns a hosted checkout URL,
 * and the provider's payment notification (ITN / webhook) credits the
 * student server-side. The app only opens the page and then polls the status.
 *
 * To add Yoco (or anything else): implement this, add it to [PaymentProviders.all],
 * and add the matching server endpoint.
 */
interface PaymentProvider {
    val id: String
    val displayName: String

    fun isAvailable(tenant: TenantConfig?): Boolean

    /** Creates a payment for [item] and returns where to send the student. */
    suspend fun createCheckout(context: Context, item: PurchaseItem): CheckoutSession

    /** Asks the server whether the payment with [reference] has been confirmed. */
    suspend fun status(context: Context, reference: String): PaymentStatus
}

/** Something that can be bought. [kind] is "scan_pack" or "licence". */
data class PurchaseItem(
    val kind: String,
    val id: String,
    val title: String,
    val amountZar: Double,
    val scans: Int = 0
) : java.io.Serializable

data class CheckoutSession(
    val reference: String,
    val checkoutUrl: String,
    /** The page URLs the hosted checkout lands on afterwards. */
    val returnUrlPrefix: String,
    val cancelUrlPrefix: String,
    val sandbox: Boolean
) : java.io.Serializable

enum class PaymentState { PENDING, COMPLETE, FAILED, CANCELLED }

data class PaymentStatus(val state: PaymentState, val message: String?, val balance: Int?)

object PaymentProviders {
    val all: List<PaymentProvider> = listOf(PayFastProvider)

    fun available(tenant: TenantConfig?): List<PaymentProvider> = all.filter { it.isAvailable(tenant) }

    fun byId(id: String?): PaymentProvider? = all.firstOrNull { it.id == id }
}

/**
 * PayFast, through the server. The server decides sandbox vs live (currently
 * SANDBOX for every mentor — see webfiles/api/config.php).
 */
object PayFastProvider : PaymentProvider {

    override val id = "payfast"
    override val displayName = "PayFast (card, EFT, SnapScan)"

    override fun isAvailable(tenant: TenantConfig?): Boolean = tenant?.payfastCheckoutEnabled == true

    override suspend fun createCheckout(context: Context, item: PurchaseItem): CheckoutSession {
        val body = ApiClient.withIdentity(context, JSONObject())
            .put("kind", item.kind)
            .put("item_id", item.id)
        val json = ApiClient.post(context, ApiConfig.PAYFAST_CREATE, body)
        return CheckoutSession(
            reference = json.getString("reference"),
            checkoutUrl = json.getString("checkout_url"),
            returnUrlPrefix = json.optString("return_url", ApiConfig.WEB_URL + "pay/return.php"),
            cancelUrlPrefix = json.optString("cancel_url", ApiConfig.WEB_URL + "pay/cancel.php"),
            sandbox = json.optBoolean("sandbox", true)
        )
    }

    override suspend fun status(context: Context, reference: String): PaymentStatus {
        val json = ApiClient.get(context, ApiConfig.PAYFAST_STATUS, mapOf("reference" to reference))
        val state = when (json.optString("status").uppercase()) {
            "COMPLETE" -> PaymentState.COMPLETE
            "FAILED" -> PaymentState.FAILED
            "CANCELLED" -> PaymentState.CANCELLED
            else -> PaymentState.PENDING
        }
        return PaymentStatus(
            state,
            json.optString("message").takeIf { it.isNotBlank() },
            if (json.has("balance")) json.optInt("balance") else null
        )
    }
}
