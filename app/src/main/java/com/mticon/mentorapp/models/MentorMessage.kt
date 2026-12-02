package com.mticon.mentorapp.models

import java.io.Serializable

data class MentorMessage(
    val id: Int,
    val licenseKey: String,
    val mentorName: String,
    val subject: String,
    val message: String,
    /** Server's `created_at`, "yyyy-MM-dd HH:mm:ss". Kept for display fallback. */
    val timestamp: String,
    val isRead: Boolean = false,
    val priority: String = "normal", // normal, high, urgent
    val attachmentUrl: String? = null,
    /**
     * Server's `timestamp` field, epoch milliseconds.
     *
     * Preferred over parsing [timestamp]: the string carries no timezone, so a
     * device in a different zone from the server buckets messages under the
     * wrong day. 0 means the server did not send one — fall back to the string.
     */
    val epochMillis: Long = 0L
) : Serializable {

    /** Best available send time, or null when neither form could be read. */
    fun sentAtMillis(): Long? = when {
        epochMillis > 0L -> epochMillis
        else -> parseCreatedAt()
    }

    private fun parseCreatedAt(): Long? = try {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
            .parse(timestamp)?.time
    } catch (e: Exception) {
        null
    }
}
