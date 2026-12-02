package com.mticon.mentorapp.lessons.ai

import android.content.Context
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.api.ApiConfig
import org.json.JSONObject

/**
 * The lesson tutor. Questions go to the MentorApp server, which answers with
 * the mentor's own AI key — the app holds no AI keys.
 */
class AiTutorClient(context: Context) {

    private val app = context.applicationContext

    /** Returns the tutor's answer, or throws when the server can't answer. */
    suspend fun ask(question: String, lessonContext: String): String {
        val body = ApiClient.withIdentity(app, JSONObject())
            .put("question", question.take(500))
            .put("context", lessonContext.take(1500))
        return try {
            val json = ApiClient.post(app, ApiConfig.TUTOR_ASK, body)
            json.optString("answer").ifBlank { "The tutor had nothing to add — try rephrasing your question." }
        } catch (e: ApiClient.ApiException) {
            when (e.code) {
                "MENTOR_KEY_LIMIT" -> "The tutor is busy right now. Try again in a few minutes."
                "MENTOR_KEY_INVALID", "AI_DISABLED" -> "The tutor isn't available. Contact your mentor."
                else -> e.message ?: "The tutor couldn't answer right now."
            }
        }
    }
}
