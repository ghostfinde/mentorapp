package com.mticon.mentorapp.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.mticon.mentorapp.BuildConfig
import com.mticon.mentorapp.MetaTraderActivity
import com.mticon.mentorapp.ProfileActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.journal.JournalActivity
import com.mticon.mentorapp.messages.MessageCheckWorker
import com.mticon.mentorapp.messages.mentorQuickReplies
import com.mticon.mentorapp.messages.openMentorChannel
import com.mticon.mentorapp.store.ScanStoreActivity
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.tenant.ui.MentorCodeActivity
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.BackgroundDelivery
import com.mticon.mentorapp.utils.NotificationPrefs
import com.mticon.mentorapp.utils.TradingPreferences
import com.mticon.mentorapp.utils.UiFeedback

class SettingsActivity : AppCompatActivity() {

    private lateinit var kit: ScreenKit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        kit = ScreenKit(this)
        val tenant = TenantRepository.current(this)
        val col = kit.scaffold(this, getString(R.string.settings_title), ThemeManager.appName(this))

        // ── Mentor ───────────────────────────────────────────────────────────
        col.addView(kit.sectionLabel("Your mentor"))
        val mentor = kit.card(8)
        mentor.addView(kit.settingRow(
            tenant?.appName ?: "No mentor",
            tenant?.let { "Mentor code ${it.code}" } ?: "Join a mentor to unlock the app"
        ))
        mentor.addView(kit.divider())
        mentor.addView(kit.settingRow("Change mentor", "Switch to a different mentor's app") {
            AlertDialog.Builder(this)
                .setTitle("Change mentor?")
                .setMessage("Your scan balance stays with each mentor. You can come back with the old code any time.")
                .setNegativeButton(R.string.bot_cancel, null)
                .setPositiveButton("Change") { _, _ -> startActivity(MentorCodeActivity.changeMentor(this)) }
                .show()
        })
        mentorQuickReplies(tenant).forEach { (label, url) ->
            mentor.addView(kit.divider())
            val summary = if (label == "WhatsApp") tenant?.supportWhatsapp else null
            mentor.addView(kit.settingRow("$label support", summary) { openMentorChannel(label, url) })
        }
        tenant?.supportEmail?.let { email ->
            mentor.addView(kit.divider())
            mentor.addView(kit.settingRow("Email support", email) { open("mailto:$email") })
        }
        col.addView(mentor)

        // ── Scans & trading ──────────────────────────────────────────────────
        col.addView(kit.sectionLabel(getString(R.string.settings_trading)))
        val trading = kit.card(8)
        trading.addView(kit.settingRow(getString(R.string.store_title), "Buy scans or redeem a code") {
            startActivity(Intent(this, ScanStoreActivity::class.java))
        })
        trading.addView(kit.divider())
        trading.addView(kit.settingRow("MetaTrader logins", "Accounts the app trades with (stored encrypted on this phone)") {
            startActivity(Intent(this, MetaTraderActivity::class.java))
        })
        trading.addView(kit.divider())
        val execMode = com.mticon.mentorapp.execution.ExecutionModeManager(this)
        val api = com.mticon.mentorapp.api2trade.Api2TradeCredentialsStore(this).load()
        trading.addView(kit.settingRow(
            getString(R.string.settings_execution_mode),
            if (execMode.isApiMode) "API (api2trade) · ${api?.platformLabel} ${api?.maskedAccount}" else "Web terminal (built-in brokers)"
        ) {
            val items = arrayOf(getString(R.string.exec_mode_webview), getString(R.string.exec_mode_api))
            AlertDialog.Builder(this)
                .setTitle(R.string.exec_mode_dialog_title)
                .setSingleChoiceItems(items, if (execMode.isApiMode) 1 else 0) { d, which ->
                    d.dismiss()
                    if (which == 0) { execMode.mode = com.mticon.mentorapp.execution.ExecutionMode.WEBVIEW; build() }
                    else if (api == null) startActivity(Intent(this, com.mticon.mentorapp.api2trade.ApiBrokerSetupActivity::class.java))
                    else { execMode.mode = com.mticon.mentorapp.execution.ExecutionMode.API; build() }
                }.show()
        })
        trading.addView(kit.divider())
        val tradingPrefs = TradingPreferences(this)
        trading.addView(kit.settingRow(
            "Show trading screen",
            "Off runs orders in the background",
            switch(tradingPrefs.shouldShowTradingUI()) { tradingPrefs.setShowTradingUI(it) }
        ))
        trading.addView(kit.divider())
        trading.addView(kit.settingRow(getString(R.string.journal_title), "Every order the app placed") {
            startActivity(Intent(this, JournalActivity::class.java))
        })
        col.addView(trading)

        // ── Notifications ────────────────────────────────────────────────────
        col.addView(kit.sectionLabel(getString(R.string.settings_notifications)))
        val notes = kit.card(8)
        notes.addView(kit.settingRow(getString(R.string.settings_notify_signals), null,
            switch(NotificationPrefs.signalsEnabled(this)) { NotificationPrefs.setSignalsEnabled(this, it) }))
        notes.addView(kit.divider())
        notes.addView(kit.settingRow(getString(R.string.settings_notify_messages), null,
            switch(NotificationPrefs.messagesEnabled(this)) {
                NotificationPrefs.setMessagesEnabled(this, it)
                if (it) MessageCheckWorker.schedule(this) else MessageCheckWorker.cancel(this)
            }))
        notes.addView(kit.divider())
        notes.addView(kit.settingRow(getString(R.string.settings_notify_alerts), null,
            switch(NotificationPrefs.alertsEnabled(this)) { NotificationPrefs.setAlertsEnabled(this, it) }))
        notes.addView(kit.divider())
        val muted = NotificationPrefs.mutedSymbols(this)
        notes.addView(kit.settingRow(
            getString(R.string.settings_muted_symbols),
            if (muted.isEmpty()) getString(R.string.settings_muted_none) else muted.sorted().joinToString(", ")
        ) {
            if (muted.isEmpty()) return@settingRow
            val items = muted.sorted().toTypedArray()
            val checked = BooleanArray(items.size) { true }
            AlertDialog.Builder(this)
                .setTitle("Untick to unmute")
                .setMultiChoiceItems(items, checked) { _, i, on -> checked[i] = on }
                .setPositiveButton(R.string.bot_ok) { _, _ ->
                    items.forEachIndexed { i, s -> if (!checked[i]) NotificationPrefs.unmute(this, s) }
                    build()
                }
                .show()
        })
        notes.addView(kit.divider())
        val bgOk = BackgroundDelivery.isIgnoringBatteryOptimizations(this)
        notes.addView(kit.settingRow(
            getString(R.string.settings_background_delivery),
            getString(if (bgOk) R.string.background_ok else R.string.background_restricted)
        ) {
            if (!BackgroundDelivery.openSettings(this)) UiFeedback.error(this, getString(R.string.background_no_screen))
        })
        col.addView(notes)

        // ── Appearance ───────────────────────────────────────────────────────
        col.addView(kit.sectionLabel(getString(R.string.settings_appearance)))
        val look = kit.card(8)
        look.addView(kit.settingRow("App skin", "${ThemeManager.activeSkin(this).skinName}${if (ThemeManager.mentorBranding(this)) " · mentor's look" else ""}") {
            startActivity(Intent(this, ProfileActivity::class.java))
        })
        col.addView(look)

        // ── About ────────────────────────────────────────────────────────────
        col.addView(kit.sectionLabel(getString(R.string.settings_about)))
        val about = kit.card(8)
        about.addView(kit.settingRow("Privacy policy", null) { open(ApiConfig.WEB_URL + "privacy.php") })
        about.addView(kit.divider())
        about.addView(kit.settingRow("Terms of use", null) { open(ApiConfig.WEB_URL + "terms.php") })
        about.addView(kit.divider())
        about.addView(kit.settingRow(
            getString(R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
            "MentorApp platform"
        ))
        col.addView(about)

        col.addView(TextView(this).apply {
            text = ThemeManager.disclaimer(this@SettingsActivity)
            textSize = 11f
            setTextColor(kit.colors.textSecondary)
            setPadding(kit.dp(4), kit.dp(16), kit.dp(4), 0)
        })
    }

    private fun switch(on: Boolean, onChange: (Boolean) -> Unit): SwitchCompat = SwitchCompat(this).apply {
        isChecked = on
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = android.content.res.ColorStateList(states, intArrayOf(kit.colors.primary, android.graphics.Color.parseColor("#B0BEC5")))
        trackTintList = android.content.res.ColorStateList(states, intArrayOf(
            com.mticon.mentorapp.utils.ThemeHelper.adjustColorAlpha(kit.colors.primary, 0.45f), android.graphics.Color.parseColor("#455A64")))
        setOnCheckedChangeListener { _, checked -> onChange(checked) }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun open(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { UiFeedback.error(this, "No app can open that link") }
    }
}
