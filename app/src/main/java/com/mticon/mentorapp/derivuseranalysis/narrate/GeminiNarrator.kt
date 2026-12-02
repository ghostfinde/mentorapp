package com.mticon.mentorapp.derivuseranalysis.narrate

import com.mticon.mentorapp.derivuseranalysis.engine.AnalysisResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Carries the HTTP status so 429 can trigger the fallback model. */
class GeminiHttpException(val statusCode: Int, message: String) : IOException(message)

/**
 * How much explanation the user gets.
 *
 * EDUCATIONAL is the default for iTradeBot's audience — it explains why each
 * observation matters rather than only stating it, which is the same job the
 * lessons module does.
 */
enum class NarrationTone {
    CONCISE,
    EDUCATIONAL
}

/**
 * Turns a finished AnalysisResult into readable prose using Gemini.
 *
 * TEXT ONLY. This class must never send an image. The chart is rendered on
 * device from data the app already holds, so there is nothing to photograph —
 * and shipping an image would multiply the token cost for no gain.
 *
 * The model receives the conclusions, not the chart. It cannot invent a level,
 * because it is not looking for one. That property is the reason the whole
 * package is built the way it is, and it is worth protecting: if someone later
 * "improves" this by attaching a chart image, the guarantee is gone.
 *
 * INTEGRATION NOTE: if iTradeBot already has a shared Gemini HTTP layer, make
 * this delegate to it rather than keeping a second OkHttpClient. The prompt
 * construction below is the part worth keeping either way.
 */
class GeminiNarrator(
    context: android.content.Context
) {

    /** Server-side narration: the MentorApp API calls the AI with the mentor's own key. */
    private val app = context.applicationContext

    private class GeminiHttpException(val statusCode: Int, message: String) : IOException(message)

    /**
     * Falls back to the lite model on a quota error and returns a failure on
     * anything else. The caller should fall back to [TemplateNarrator] if this
     * fails — the explanation should never simply be missing, since the chart
     * is already drawn and an unexplained chart is worse than a plainly
     * explained one.
     */
    suspend fun narrate(
        result: AnalysisResult,
        tone: NarrationTone = NarrationTone.EDUCATIONAL
    ): Result<Narration> = withContext(Dispatchers.IO) {
        val payload = AnalysisJson.toJson(result)

        try {
            val text = requestModel(payload, tone)
            Result.success(toNarration(result, text))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ----------------------------------------------------------------------

    private fun requestModel(
        payload: JSONObject,
        tone: NarrationTone
    ): String {
        val body = com.mticon.mentorapp.api.ApiClient.withIdentity(app, JSONObject())
            .put("system", systemInstruction(tone))
            .put("prompt", userPrompt(payload, tone))
            .put("max_tokens", if (tone == NarrationTone.CONCISE) 300 else 550)
        val json = kotlinx.coroutines.runBlocking {
            com.mticon.mentorapp.api.ApiClient.post(app, com.mticon.mentorapp.api.ApiConfig.NARRATE, body)
        }
        return json.optString("text").trim().takeIf { it.isNotEmpty() }
            ?: throw IOException("Narration server returned no text")
    }

    /**
     * The constraints here are the whole product, not boilerplate.
     *
     * "Use only the numbers given" is what makes the prose and the drawn chart
     * agree. "Describe, do not recommend" is what keeps the output educational
     * rather than a signal, which matters for how the app is regulated and for
     * how it reads to a beginner who will take it literally.
     */
    private fun systemInstruction(tone: NarrationTone): String = buildString {
        append(
            "You explain a completed technical analysis to a retail trader. " +
                    "The analysis has already been performed by a deterministic engine. " +
                    "Your job is to explain it clearly, not to redo it.\n\n"
        )
        append("Rules:\n")
        append("- Use ONLY the prices, levels and figures in the supplied JSON. ")
        append("Never introduce a price, level or pattern that is not in it.\n")
        append("- Do not calculate new prices. Every number you need is provided.\n")
        append("- Describe what the chart shows. Do not recommend an action. ")
        append("Never write buy, sell, enter, exit, target, stop loss, or should.\n")
        append("- Do not predict. You may say what a level holding or breaking would mean, ")
        append("but not what will happen.\n")
        append("- Write plain prose in short paragraphs. No headings, no bullet points, ")
        append("no markdown, no emoji.\n")
        append("- If the analysis is thin, say so briefly rather than padding it.\n")
        when (tone) {
            NarrationTone.CONCISE ->
                append("- Two short paragraphs maximum. Assume the reader knows the terms.\n")

            NarrationTone.EDUCATIONAL ->
                append(
                    "- Three short paragraphs maximum. Briefly explain why each " +
                            "observation matters, as if to someone six months into learning. " +
                            "Explain a term the first time you use it.\n"
                )
        }
    }

    private fun userPrompt(payload: JSONObject, tone: NarrationTone): String =
        "Explain this analysis.\n\n$payload"

    private fun toNarration(result: AnalysisResult, text: String): Narration {
        val paragraphs = text
            .split(Regex("\n\\s*\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val template = TemplateNarrator().narrate(result)

        return Narration(
            headline = template.headline,
            paragraphs = paragraphs,
            // Facts stay deterministic even on the AI path. The chip row is
            // where a user checks a number, so it must never come from a model.
            facts = template.facts,
            source = Narration.Source.AI
        )
    }
}

/**
 * Picks the AI narrator when available and falls back to the template one on
 * any failure, so the user always gets an explanation.
 *
 * Wire the [aiEnabled] flag to the existing ScanManager tier check rather than
 * inventing a second entitlement system.
 */
class NarrationProvider(
    private val templateNarrator: TemplateNarrator = TemplateNarrator(),
    private val geminiNarrator: GeminiNarrator? = null,
    private val aiEnabled: () -> Boolean = { false }
) {
    suspend fun narrate(
        result: AnalysisResult,
        tone: NarrationTone = NarrationTone.EDUCATIONAL
    ): Narration {
        val ai = geminiNarrator
        if (aiEnabled() && ai != null) {
            ai.narrate(result, tone).getOrNull()?.let { return it }
        }
        return templateNarrator.narrate(result)
    }
}