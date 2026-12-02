package com.mticon.mentorapp.api2trade

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.R
import com.mticon.mentorapp.execution.ExecutionMode
import com.mticon.mentorapp.execution.ExecutionModeManager
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.confirmHaptic
import kotlinx.coroutines.launch

/**
 * Connects the student's MT4/MT5 account through api2trade so orders go
 * straight to the broker's server (any broker), instead of driving the web
 * terminal. Two ways in:
 *  - "I have an account ID": paste the account UUID + API key from api2trade;
 *  - "Connect my MT login": enter login, password and server; the app asks
 *    api2trade to connect it with the student's API key.
 */
class ApiBrokerSetupActivity : AppCompatActivity() {

    private lateinit var kit: ScreenKit
    private lateinit var store: Api2TradeCredentialsStore
    private var mt5 = true
    private var useLogin = false
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Api2TradeCredentialsStore(this)
        store.load()?.let { mt5 = it.mt5 }
        render()
    }

    private fun render() {
        kit = ScreenKit(this)
        val col = kit.scaffold(this, getString(R.string.api_setup_title), "api2trade · any MT4 / MT5 broker")
        val saved = store.load()

        col.addView(kit.card().apply {
            addView(kit.text(getString(R.string.api_setup_intro), 13f, kit.colors.textSecondary))
            addView(kit.row().apply {
                setPadding(0, kit.dp(10), 0, 0)
                addView(kit.pill("How do I get these?").apply { setOnClickListener { howTo() } })
                addView(View(context), LinearLayout.LayoutParams(kit.dp(8), 1))
                addView(kit.pill("Open api2trade").apply { setOnClickListener { open(Api2TradeClient.DASHBOARD) } })
            })
        })

        // Current connection
        if (saved != null) {
            col.addView(kit.sectionLabel("Connected account"))
            val card = kit.card()
            card.addView(kit.text("${saved.platformLabel} · account ${saved.maskedAccount}", 16f, Color.WHITE, bold = true))
            card.addView(kit.text(saved.server ?: "api2trade account ${saved.accountId.take(8)}…", 12f, kit.colors.textSecondary))
            val live = kit.text("Checking the account…", 13f, kit.colors.textSecondary).apply { setPadding(0, kit.dp(8), 0, 0) }
            card.addView(live)
            val mode = ExecutionModeManager(this)
            card.addView(kit.button(
                if (mode.isApiMode) "✓ Trades go through this account" else getString(R.string.api_setup_use),
                filled = !mode.isApiMode
            ) {
                mode.mode = ExecutionMode.API
                UiFeedback.success(this, getString(R.string.exec_mode_switched, getString(R.string.exec_mode_api)))
                render()
            })
            if (mode.isApiMode) {
                card.addView(kit.button("Use the web terminal instead", filled = false) {
                    mode.mode = ExecutionMode.WEBVIEW
                    UiFeedback.info(this, getString(R.string.exec_mode_switched, getString(R.string.exec_mode_webview)))
                    render()
                })
            }
            card.addView(kit.button(getString(R.string.api_setup_forget), filled = false) {
                AlertDialog.Builder(this)
                    .setMessage(R.string.api_setup_forget_confirm)
                    .setNegativeButton(R.string.bot_cancel, null)
                    .setPositiveButton(R.string.chat_delete) { _, _ ->
                        store.clear(); ExecutionModeManager(this).mode = ExecutionMode.WEBVIEW
                        UiFeedback.info(this, getString(R.string.api_setup_forgotten)); render()
                    }.show()
            })
            col.addView(card)
            lifecycleScope.launch { live.text = describe(saved) }
        }

        // New / replace connection
        col.addView(kit.sectionLabel(if (saved == null) "Connect an account" else "Replace connection"))
        val form = kit.card()

        val platformRow = kit.row()
        listOf(true to getString(R.string.api_setup_mt5), false to getString(R.string.api_setup_mt4)).forEach { (isMt5, label) ->
            platformRow.addView(kit.pill(label, if (mt5 == isMt5) kit.colors.primary else Color.parseColor("#90A4AE")).apply {
                textSize = 13f; gravity = Gravity.CENTER
                setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10))
                setOnClickListener { mt5 = isMt5; render() }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = kit.dp(6) }
            })
        }
        form.addView(kit.text(getString(R.string.api_setup_platform), 12f, kit.colors.textSecondary))
        form.addView(platformRow)

        val methodRow = kit.row().apply { setPadding(0, kit.dp(12), 0, 0) }
        listOf(false to "I have an account ID", true to "Connect my MT login").forEach { (login, label) ->
            methodRow.addView(kit.pill(label, if (useLogin == login) kit.colors.primary else Color.parseColor("#90A4AE")).apply {
                textSize = 12f; gravity = Gravity.CENTER
                setPadding(kit.dp(8), kit.dp(10), kit.dp(8), kit.dp(10))
                setOnClickListener { useLogin = login; render() }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = kit.dp(6) }
            })
        }
        form.addView(methodRow)

        fun label(t: String, note: String? = null) {
            form.addView(kit.text(t, 12f, kit.colors.textSecondary).apply { setPadding(0, kit.dp(12), 0, 0) })
            note?.let { form.addView(kit.text(it, 11f, Color.parseColor("#7F95B4"))) }
        }

        label(getString(R.string.api_setup_key), getString(R.string.api_setup_key_note))
        val keyInput = kit.input(getString(R.string.api_setup_key_hint), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        keyInput.typeface = android.graphics.Typeface.DEFAULT
        form.addView(keyInput)

        val uuidInput = kit.input(getString(R.string.api_setup_account_uuid_hint))
        val loginInput = kit.input("MT login number", InputType.TYPE_CLASS_NUMBER)
        val passInput = kit.input("MT password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            .apply { typeface = android.graphics.Typeface.DEFAULT }
        val serverInput = kit.input("Broker server, exactly as in MetaTrader (e.g. Exness-MT5Trial9)")
        if (!useLogin) {
            label(getString(R.string.api_setup_account_uuid), getString(R.string.api_setup_account_uuid_note))
            form.addView(uuidInput)
        } else {
            label("Login")
            form.addView(loginInput)
            label("Password", "Sent only to api2trade to connect your account. MentorApp never stores or sees it.")
            form.addView(passInput)
            label("Server")
            form.addView(serverInput)
        }

        lateinit var connectBtn: TextView
        connectBtn = kit.button(getString(R.string.api_setup_connect)) {
            if (busy) return@button
            val key = keyInput.text.toString().trim()
            if (key.isBlank()) { UiFeedback.error(this, getString(R.string.api_setup_incomplete)); return@button }
            busy = true
            connectBtn.text = getString(R.string.api_setup_verifying)
            lifecycleScope.launch {
                try {
                    val client = Api2TradeClient(key)
                    val accountId = if (useLogin) {
                        val login = loginInput.text.toString().trim()
                        val pass = passInput.text.toString()
                        val server = serverInput.text.toString().trim()
                        if (login.isBlank() || pass.isBlank() || server.isBlank()) throw IllegalArgumentException("Enter your login, password and server.")
                        connectBtn.text = "Connecting your account (up to a minute)…"
                        val acc = client.connectAccount(login, pass, server, mt5, "MentorApp $login")
                        val ready = client.awaitReady(acc.id)
                        if (ready.terminalStatus == "error") throw IllegalStateException(ready.lastError ?: "The broker rejected the login.")
                        acc.id
                    } else {
                        uuidInput.text.toString().trim().ifBlank { throw IllegalArgumentException(getString(R.string.api_setup_incomplete)) }
                    }
                    val status = client.status(accountId)
                    if (!status.ready) {
                        throw IllegalStateException(status.authError
                            ?: if (!status.brokerConnected) "api2trade isn't connected to the broker yet (status: ${status.status}). Try again in a minute."
                            else "The account isn't logged in yet. Check the password and server in api2trade.")
                    }
                    val sum = client.summary(accountId)
                    store.save(Api2TradeCredentialsStore.Saved(accountId, key, mt5, status.login, status.server,
                        sum.currency.ifBlank { status.currency }, System.currentTimeMillis()))
                    ExecutionModeManager(this@ApiBrokerSetupActivity).mode = ExecutionMode.API
                    connectBtn.confirmHaptic()
                    AlertDialog.Builder(this@ApiBrokerSetupActivity)
                        .setTitle(R.string.api_setup_connected)
                        .setMessage(
                            "${getString(R.string.api_setup_balance)}: %.2f ${sum.currency}\n".format(sum.balance) +
                                "${getString(R.string.api_setup_equity)}: %.2f\n".format(sum.equity) +
                                "${getString(R.string.api_setup_free_margin)}: %.2f\n".format(sum.freeMargin) +
                                "Leverage: 1:${sum.leverage}\n\n" +
                                getString(R.string.api_setup_saved, status.login ?: accountId.take(8))
                        )
                        .setPositiveButton(R.string.bot_ok) { _, _ -> render() }
                        .show()
                } catch (e: Exception) {
                    AlertDialog.Builder(this@ApiBrokerSetupActivity)
                        .setTitle("Couldn't connect")
                        .setMessage(e.message ?: "Unknown error")
                        .setPositiveButton(R.string.bot_ok, null).show()
                } finally {
                    busy = false
                    connectBtn.text = getString(R.string.api_setup_connect)
                }
            }
        }
        form.addView(connectBtn)
        col.addView(form)

        col.addView(kit.text(getString(R.string.api_setup_security_note), 11f, kit.colors.textSecondary).apply {
            setPadding(kit.dp(4), kit.dp(12), kit.dp(4), 0)
        })
    }

    private suspend fun describe(s: Api2TradeCredentialsStore.Saved): String = try {
        val c = Api2TradeClient(s.apiKey)
        val st = c.status(s.accountId)
        if (!st.ready) "⚠ ${st.authError ?: "Not connected to the broker right now (${st.status})"}"
        else {
            val sum = c.summary(s.accountId)
            "● Live · Balance %.2f %s · Equity %.2f · Free margin %.2f".format(sum.balance, sum.currency, sum.equity, sum.freeMargin)
        }
    } catch (e: Exception) {
        "⚠ ${e.message}"
    }

    private fun howTo() {
        AlertDialog.Builder(this)
            .setTitle(R.string.api_setup_howto_dialog_title)
            .setMessage(R.string.api_setup_howto_steps)
            .setPositiveButton(R.string.api_setup_howto_dashboard) { _, _ -> open(Api2TradeClient.DASHBOARD) }
            .setNegativeButton(R.string.bot_ok, null)
            .show()
    }

    private fun open(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { UiFeedback.error(this, getString(R.string.api_setup_howto_no_browser)) }
    }
}
