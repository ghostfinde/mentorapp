package com.mticon.mentorapp.tenant

import android.content.Context

/**
 * Broker sign-up links belong to the mentor. The built-in broker screens keep
 * their copy, but the link that opens is the mentor's own (matched by name).
 *
 * When the mentor has set up broker links, brokers they did not list are hidden
 * ([url] returns null). With no links configured, the platform defaults apply.
 */
object TenantBrokers {

    fun url(context: Context, brokerName: String, defaultUrl: String): String? {
        val links = TenantRepository.current(context)?.brokerLinks.orEmpty()
        if (links.isEmpty()) return defaultUrl
        return links.firstOrNull {
            it.name.contains(brokerName, ignoreCase = true) || brokerName.contains(it.name, ignoreCase = true)
        }?.url
    }

    fun isListed(context: Context, brokerName: String): Boolean = url(context, brokerName, "x") != null
}
