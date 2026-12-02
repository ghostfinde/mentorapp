package com.mticon.mentorapp.api

/**
 * Every server address the app talks to, in one place.
 *
 * Change [BASE_URL] to point the whole app at a different backend. Nothing
 * else in the codebase may hard-code a host — derive from these instead.
 */
object ApiConfig {

    /** Root of the MentorApp PHP API. Must end with a slash. */
    const val BASE_URL = "https://mentorapp.co.za/api/"

    /** Public website (privacy policy, PayFast return pages, uploads). */
    const val WEB_URL = "https://mentorapp.co.za/"

    /** Socket.IO server for the live community feed (optional; app works without it). */
    const val SOCKET_URL = "https://mentorapp.co.za:3000"

    /** Where uploaded images (logos, product images, avatars) are served from. */
    const val UPLOADS_URL = WEB_URL + "uploads/"

    // ── Endpoints (relative to BASE_URL) ────────────────────────────────────
    const val TENANT_CONFIG = "tenant/config.php"

    const val AUTH_LOGIN = "auth/login.php"
    const val AUTH_REGISTER = "auth/register.php"

    const val SCAN_ANALYZE = "scans/analyze.php"
    const val SCAN_BALANCE = "scans/balance.php"
    const val SCAN_CONSUME = "scans/consume.php"
    const val SCAN_REFUND = "scans/refund.php"
    const val SCAN_REDEEM = "scans/redeem.php"

    const val PAYFAST_CREATE = "payments/payfast_create.php"
    const val PAYFAST_STATUS = "payments/status.php"
    const val SUBSCRIPTION_STATUS = "subscriptions/status.php"

    const val TUTOR_ASK = "ai/tutor.php"
    const val NARRATE = "ai/narrate.php"

    const val MESSAGES_LIST = "messages/list.php"
    const val MESSAGES_READ = "messages/mark_read.php"

    const val NEWS_LIST = "news/list.php"

    const val COMMUNITY = "community/"

    /** Absolute URL for an endpoint. */
    fun url(path: String): String = BASE_URL + path.trimStart('/')

    /** Absolute URL for a stored upload path; passes absolute URLs through. */
    fun uploadUrl(path: String?): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        return UPLOADS_URL + path.trimStart('/').removePrefix("uploads/")
    }
}
