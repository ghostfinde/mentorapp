package com.mticon.mentorapp.messages

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.widget.LinearLayout
import com.mticon.mentorapp.tenant.TenantConfig
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.UiFeedback
import java.net.URI

internal fun mentorQuickReplies(tenant: TenantConfig?, whatsappMessage: String? = null): List<Pair<String, String>> {
    if (tenant == null) return emptyList()
    return listOfNotNull(
        tenant.whatsappUrl(whatsappMessage)?.let { "WhatsApp" to it },
        tenant.supportTelegram?.trustedContact("t.me")?.let { "Telegram" to it },
        tenant.supportDiscord?.trustedContact("discord.gg", "discord.com")?.let { "Discord" to it }
    )
}

private fun String.trustedContact(vararg hosts: String): String? {
    val uri = runCatching { URI(this) }.getOrNull() ?: return null
    return takeIf {
        uri.scheme.equals("https", ignoreCase = true) && uri.userInfo == null &&
            uri.host?.lowercase() in hosts && uri.port == -1
    }
}

internal fun Activity.openMentorChannel(label: String, url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { UiFeedback.error(this, "Couldn't open $label on this device.") }
}

internal fun ScreenKit.quickReplyRow(activity: Activity, channels: List<Pair<String, String>>): LinearLayout =
    row().apply {
        channels.forEachIndexed { index, (label, url) ->
            addView(button(label, filled = false) { activity.openMentorChannel(label, url) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index > 0) marginStart = dp(6)
                })
        }
    }
