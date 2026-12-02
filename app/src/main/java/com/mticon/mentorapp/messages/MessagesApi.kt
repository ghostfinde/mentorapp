package com.mticon.mentorapp.messages

import android.annotation.SuppressLint
import android.content.Context
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.models.MentorMessage
import org.json.JSONArray
import org.json.JSONObject

/**
 * The mentor's inbox: broadcasts to all their students plus messages aimed at
 * one licence. Read and deleted state is per student on the server.
 *
 * [init] must be called once (MentorApp.onCreate) so calls can carry the
 * student's identity without every caller passing a Context.
 */
object MessagesApi {

    class LicenseException(message: String) : Exception(message)

    data class Inbox(val messages: List<MentorMessage>, val unread: Int)

    data class UnreadSummary(
        val count: Int,
        val hasUrgent: Boolean,
        val latestId: Int,
        val latestSubject: String
    ) {
        val hasUnread: Boolean get() = count > 0
    }

    private const val LIST = "messages/list.php"
    private const val DETAIL = "messages/detail.php"
    private const val MARK_READ = "messages/mark_read.php"
    private const val DELETE = "messages/delete.php"
    private const val UNREAD = "messages/unread.php"

    @SuppressLint("StaticFieldLeak")
    private var app: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    private fun ctx(): Context = app ?: error("MessagesApi.init() was not called")

    private inline fun <T> mapErrors(block: () -> T): T = try {
        block()
    } catch (e: ApiClient.ApiException) {
        if (e.code == "LICENSE_INVALID" || e.code == "LICENSE_EXPIRED") throw LicenseException(e.message ?: "Licence not active")
        throw e
    }

    suspend fun list(licenseKey: String): Inbox = mapErrors {
        val json = ApiClient.get(ctx(), LIST, mapOf("license_key" to licenseKey.ifBlank { null }))
        val arr = json.optJSONArray("messages") ?: JSONArray()
        Inbox((0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::parse) }, json.optInt("unread", 0))
    }

    suspend fun detail(licenseKey: String, id: Int): MentorMessage? = mapErrors {
        val json = ApiClient.get(ctx(), DETAIL, mapOf("id" to id.toString(), "license_key" to licenseKey.ifBlank { null }))
        json.optJSONObject("message")?.let(::parse)
    }

    suspend fun markRead(licenseKey: String, messageId: Int? = null, all: Boolean = false): Boolean = mapErrors {
        val body = ApiClient.withIdentity(ctx()).put("license_key", licenseKey)
        if (all) body.put("all", true) else body.put("message_id", messageId ?: 0)
        ApiClient.post(ctx(), MARK_READ, body).optBoolean("success", false)
    }

    suspend fun delete(licenseKey: String, messageId: Int): Boolean = mapErrors {
        val body = ApiClient.withIdentity(ctx()).put("license_key", licenseKey).put("message_id", messageId)
        ApiClient.post(ctx(), DELETE, body).optBoolean("success", false)
    }

    suspend fun unreadSummary(licenseKey: String): UnreadSummary = mapErrors {
        val json = ApiClient.get(ctx(), UNREAD, mapOf("license_key" to licenseKey.ifBlank { null }))
        UnreadSummary(
            count = json.optInt("count", 0),
            hasUrgent = json.optBoolean("has_urgent", false),
            latestId = json.optInt("latest_id", 0),
            latestSubject = json.optString("latest_subject", "")
        )
    }

    fun parse(o: JSONObject): MentorMessage = MentorMessage(
        id = o.optInt("id"),
        licenseKey = o.optString("license_key", ""),
        mentorName = o.optString("mentor_name", "Your mentor"),
        subject = o.optString("subject", ""),
        message = o.optString("message", ""),
        timestamp = o.optString("created_at", ""),
        isRead = o.optBoolean("is_read", false) || o.optInt("is_read", 0) == 1,
        priority = o.optString("priority", "normal"),
        attachmentUrl = o.optString("attachment_url", "").takeIf { it.startsWith("http") },
        epochMillis = o.optLong("timestamp", 0L)
    )

    fun toJson(m: MentorMessage): JSONObject = JSONObject()
        .put("id", m.id)
        .put("license_key", m.licenseKey)
        .put("mentor_name", m.mentorName)
        .put("subject", m.subject)
        .put("message", m.message)
        .put("created_at", m.timestamp)
        .put("is_read", m.isRead)
        .put("priority", m.priority)
        .put("attachment_url", m.attachmentUrl ?: "")
        .put("timestamp", m.epochMillis)
}

/** Last inbox the server returned, so the chat opens instantly and offline. */
object MessageCache {

    private const val PREFS = "mentorapp_messages"
    private const val KEY = "inbox_json"
    private const val KEY_LAST_NOTIFIED = "last_notified_id"

    fun load(context: Context): List<MentorMessage> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { MessagesApi.parse(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, messages: List<MentorMessage>) {
        val arr = JSONArray()
        messages.forEach { arr.put(MessagesApi.toJson(it)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun lastNotifiedId(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_LAST_NOTIFIED, 0)

    fun setLastNotifiedId(context: Context, id: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_LAST_NOTIFIED, id).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
