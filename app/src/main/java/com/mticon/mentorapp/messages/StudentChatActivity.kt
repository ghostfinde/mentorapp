package com.mticon.mentorapp.messages

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mticon.mentorapp.LoginActivity
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.store.MentorCheckoutActivity
import com.mticon.mentorapp.store.PaymentProofFile
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.UiFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

class StudentChatActivity : AppCompatActivity() {
    private lateinit var kit: ScreenKit
    private lateinit var scroll: ScrollView
    private lateinit var feed: LinearLayout
    private lateinit var composer: EditText
    private lateinit var send: TextView
    private lateinit var notice: TextView
    private lateinit var signInButton: TextView
    private lateinit var older: TextView
    private lateinit var attach: TextView
    private var proofPurchase: String? = null
    private var pendingProof: PendingProof? = null

    private data class PendingProof(val reference: String, val uri: Uri, val requestId: String)
    private val messages = sortedMapOf<Long, JSONObject>()
    private var loading = false
    private var sending = false
    private var draftRequest: Pair<String, String>? = null
    private var firstLoad = true

    private val signIn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) {
            messages.clear()
            firstLoad = true
            refresh()
        }
    }

    private val pickProof = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val reference = proofPurchase
        if (uri != null && reference != null) {
            lifecycleScope.launch {
                val filename = PaymentProofFile.displayName(contentResolver, uri)
                val proof = PendingProof(reference, uri, UUID.randomUUID().toString())
                AlertDialog.Builder(this@StudentChatActivity).setTitle("Send payment proof")
                    .setMessage("$filename\nPurchase $reference")
                    .setPositiveButton("Send proof") { _, _ -> uploadProof(proof) }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        proofPurchase = savedInstanceState?.getString("proof_purchase")
        val retryReference = savedInstanceState?.getString("proof_reference")
        val retryUri = savedInstanceState?.getString("proof_uri")
        val retryRequest = savedInstanceState?.getString("proof_request")
        if (retryReference != null && retryUri != null && retryRequest != null) {
            pendingProof = PendingProof(retryReference, Uri.parse(retryUri), retryRequest)
        }
        val body = kit.scaffold(this, "Chat with mentor", ThemeManager.appName(this), scroll = false)
        val visibleRoot = body.parent as View
        ViewCompat.setOnApplyWindowInsetsListener(visibleRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.updatePadding(top = bars.top, bottom = maxOf(bars.bottom, ime.bottom))
            insets
        }
        body.setPadding(kit.dp(12), 0, kit.dp(12), kit.dp(8))
        val channels = mentorQuickReplies(TenantRepository.current(this))
        if (channels.isNotEmpty()) body.addView(kit.quickReplyRow(this, channels))
        notice = kit.text("Loading…", 13f, kit.colors.textSecondary)
        body.addView(notice)
        signInButton = kit.button("Sign in to chat") {
            signIn.launch(Intent(this, LoginActivity::class.java).putExtra(LoginActivity.EXTRA_RETURN_TO_STORE, true))
        }.apply { visibility = View.GONE }
        body.addView(signInButton)
        older = kit.button("Older messages", filled = false) { messages.firstKeyOrNull()?.let { refresh(it) } }
            .apply { visibility = View.GONE }
        body.addView(older)
        feed = kit.column().apply { setPadding(kit.dp(4), kit.dp(8), kit.dp(4), kit.dp(8)) }
        scroll = ScrollView(this).apply { addView(feed) }
        body.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        composer = kit.input("Write a message", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
            maxLines = 4
            filters = arrayOf(InputFilter.LengthFilter(2000))
            setText(savedInstanceState?.getString("draft") ?: intent.getStringExtra(DRAFT).orEmpty())
        }
        send = kit.button("Send") { sendMessage() }
        body.addView(kit.row().apply {
            gravity = Gravity.BOTTOM
            addView(composer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(send, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = kit.dp(8)
            })
        })
        attach = kit.button("Attach payment proof", filled = false) { attachProof() }
        attach.text = if (pendingProof == null) "Attach payment proof" else "Retry payment proof"
        body.addView(attach)
        setComposerEnabled(false)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                refresh()
                while (true) {
                    delay(5000)
                    if (signInButton.visibility != View.VISIBLE) refresh(quiet = true)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("draft", composer.text.toString())
        outState.putString("proof_purchase", proofPurchase)
        pendingProof?.let {
            outState.putString("proof_reference", it.reference)
            outState.putString("proof_uri", it.uri.toString())
            outState.putString("proof_request", it.requestId)
        }
        super.onSaveInstanceState(outState)
    }

    private fun refresh(before: Long? = null, quiet: Boolean = false) {
        if (loading || sending) return
        loading = true
        lifecycleScope.launch {
            try {
                val result = ApiClient.get(this@StudentChatActivity, ENDPOINT, mapOf("before" to before?.toString()))
                showMessages(result, before != null)
                setComposerEnabled(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showError(error, quiet)
            } finally {
                loading = false
            }
        }
    }

    private fun sendMessage() {
        val message = composer.text.toString().trim()
        if (message.isEmpty() || sending) return
        val request = draftRequest?.takeIf { it.first == message }?.second ?: UUID.randomUUID().toString()
        draftRequest = message to request
        sending = true
        setComposerEnabled(true)
        lifecycleScope.launch {
            try {
                val data = JSONObject().put("message", message).put("request_id", request)
                val result = ApiClient.post(this@StudentChatActivity, ENDPOINT, data)
                if (composer.text.toString().trim() == message) composer.text.clear()
                draftRequest = null
                showMessages(result, false, moveToEnd = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showError(error, false)
            } finally {
                sending = false
                setComposerEnabled(signInButton.visibility != View.VISIBLE)
            }
        }
    }

    private fun attachProof() {
        pendingProof?.let { proof ->
            AlertDialog.Builder(this).setTitle("Payment proof")
                .setMessage("Retry sending the file for ${proof.reference}, or choose another file.")
                .setPositiveButton("Retry") { _, _ -> uploadProof(proof) }
                .setNeutralButton("Choose another") { _, _ -> chooseProofPurchase() }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        chooseProofPurchase()
    }

    private fun chooseProofPurchase() {
        if (sending) return
        sending = true
        setComposerEnabled(true)
        lifecycleScope.launch {
            try {
                val result = ApiClient.get(this@StudentChatActivity, ENDPOINT, mapOf("action" to "proof_orders"))
                val orders = result.getJSONArray("orders")
                val preferred = intent.getStringExtra(PURCHASE)
                val choices = (0 until orders.length()).map { orders.getJSONObject(it) }
                    .sortedBy { it.getString("reference") != preferred }
                if (choices.isEmpty()) {
                    AlertDialog.Builder(this@StudentChatActivity).setTitle("No purchases to attach to")
                        .setMessage("Start a purchase or check My purchases for an existing order.")
                        .setPositiveButton("My purchases") { _, _ ->
                            startActivity(MentorCheckoutActivity.intent(this@StudentChatActivity))
                        }.setNegativeButton("Close", null).show()
                } else {
                    val labels = choices.map { order ->
                        val status = when (order.getString("status")) {
                            "review" -> "Replace proof"
                            "changes_requested" -> "New proof requested"
                            else -> "Awaiting proof"
                        }
                        "${order.getString("pack_name")} · $status\n${order.getString("reference")}"
                    }
                    AlertDialog.Builder(this@StudentChatActivity).setTitle("Choose a purchase")
                        .setItems(labels.toTypedArray()) { _, index ->
                            proofPurchase = choices[index].getString("reference")
                            pickProof.launch(PaymentProofFile.types)
                        }.setNegativeButton("Cancel", null).show()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showError(error, false)
            } finally {
                sending = false
                setComposerEnabled(signInButton.visibility != View.VISIBLE)
            }
        }
    }

    private fun uploadProof(proof: PendingProof) {
        if (sending) return
        pendingProof = proof
        sending = true
        attach.text = "Sending proof…"
        setComposerEnabled(true)
        lifecycleScope.launch {
            try {
                val bytes = PaymentProofFile.read(contentResolver, proof.uri)
                val response = ApiClient.uploadPaymentProof(this@StudentChatActivity, ENDPOINT, proof.reference, bytes, proof.requestId)
                pendingProof = null
                showMessages(response, false, moveToEnd = true)
                UiFeedback.success(this@StudentChatActivity, "Payment proof sent for review.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error is IllegalArgumentException || error is SecurityException ||
                    error is ApiClient.ApiException && error.httpStatus in 400..499 &&
                    error.code != "SIGN_IN_REQUIRED" && error.httpStatus != 429) {
                    pendingProof = null
                }
                showError(error, false)
            } finally {
                sending = false
                attach.text = if (pendingProof == null) "Attach payment proof" else "Retry payment proof"
                setComposerEnabled(signInButton.visibility != View.VISIBLE)
            }
        }
    }

    private fun showMessages(response: JSONObject, loadedOlder: Boolean, moveToEnd: Boolean = false) {
        val latest = response.getJSONArray("messages")
        val previousHeight = feed.height
        val previousScroll = scroll.scrollY
        val atEnd = previousHeight - scroll.height - previousScroll < kit.dp(64)
        var changed = firstLoad
        for (index in 0 until latest.length()) {
            val message = latest.getJSONObject(index)
            if (messages.put(message.getLong("id"), message) == null) changed = true
        }
        if (loadedOlder || firstLoad) older.visibility = if (response.optBoolean("has_older")) View.VISIBLE else View.GONE
        signInButton.visibility = View.GONE
        notice.text = if (messages.isEmpty()) "Start a private conversation with your mentor." else ""
        notice.visibility = if (notice.text.isEmpty()) View.GONE else View.VISIBLE
        if (!changed) return
        feed.removeAllViews()
        messages.values.forEach { message ->
            val mine = message.getString("sender") == "student"
            val bubble = kit.card(10).apply {
                if (mine) background = kit.cardDrawable(kit.colors.primary)
                addView(kit.text(message.getString("body"), 15f).apply { maxWidth = (resources.displayMetrics.widthPixels * .72f).toInt() })
                if (!message.isNull("purchase_reference")) {
                    val reference = message.getString("purchase_reference")
                    addView(kit.button("View purchase", filled = false) {
                        startActivity(MentorCheckoutActivity.intent(this@StudentChatActivity, reference = reference))
                    })
                }
                addView(kit.text(if (mine) "You · ${message.getString("created_at")}" else message.getString("created_at"),
                    11f, kit.colors.textSecondary))
            }
            feed.addView(bubble, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = if (mine) Gravity.END else Gravity.START
                bottomMargin = kit.dp(6)
            })
        }
        val shouldEnd = firstLoad || atEnd || moveToEnd
        firstLoad = false
        scroll.post {
            when {
                loadedOlder -> scroll.scrollTo(0, previousScroll + feed.height - previousHeight)
                shouldEnd -> scroll.smoothScrollTo(0, feed.height)
                else -> scroll.scrollTo(0, previousScroll)
            }
        }
    }

    private fun showError(error: Exception, quiet: Boolean) {
        if (error is ApiClient.ApiException && error.code == "SIGN_IN_REQUIRED") {
            messages.clear()
            feed.removeAllViews()
            older.visibility = View.GONE
            firstLoad = true
            setComposerEnabled(false)
            signInButton.visibility = View.VISIBLE
            notice.text = "Sign in to chat privately with your mentor."
            notice.visibility = View.VISIBLE
        } else if (!quiet || messages.isEmpty()) {
            notice.text = error.message ?: "Chat couldn’t connect. Try again shortly."
            notice.visibility = View.VISIBLE
            if (!quiet) UiFeedback.error(this, notice.text.toString())
        }
    }

    private fun setComposerEnabled(enabled: Boolean) {
        composer.isEnabled = enabled
        send.isEnabled = enabled && !sending
        attach.isEnabled = enabled && !sending
        attach.visibility = if (enabled) View.VISIBLE else View.GONE
    }

    private fun <K, V> java.util.SortedMap<K, V>.firstKeyOrNull(): K? = if (isEmpty()) null else firstKey()

    companion object {
        private const val ENDPOINT = "student_chat.php"
        private const val DRAFT = "chat_draft"
        private const val PURCHASE = "chat_purchase"

        fun intent(context: Context, draft: String = "", purchase: String? = null): Intent =
            Intent(context, StudentChatActivity::class.java).putExtra(DRAFT, draft).putExtra(PURCHASE, purchase)
    }
}
