package com.mticon.mentorapp.api

import android.content.Context
import com.mticon.mentorapp.BuildConfig
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.utils.CredentialsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Small JSON-over-HTTPS client for the MentorApp API.
 *
 * Every request carries the student's identity (mentor code, user id, device
 * id, session token) so the server can scope balances and data per mentor.
 * Responses follow one envelope: `{ "success": bool, "error": "CODE", "message": "..." , ...}`.
 */
object ApiClient {

    /** A failure the server explained. [code] is the machine-readable error, e.g. NO_BALANCE. */
    class ApiException(val code: String, message: String, val httpStatus: Int = 0) : Exception(message)

    /** The server could not be reached at all (no network, DNS, timeout). */
    class UnreachableException(cause: Throwable) : Exception("Can't reach the server. Check your connection and try again.", cause)

    private val JSON = "application/json; charset=utf-8".toMediaType()

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)   // AI scans can take a while
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private fun identityHeaders(context: Context, builder: Request.Builder) {
        val creds = CredentialsManager(context)
        TenantRepository.mentorCode(context)?.let { builder.header("X-Mentor-Code", it) }
        creds.getUserId()?.let { builder.header("X-User-Id", it.toString()) }
        creds.getAuthToken()?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Bearer $it") }
        builder.header("X-Device-Id", ApiService.getDeviceId(context))
        builder.header("X-App-Version", BuildConfig.VERSION_NAME)
        builder.header("User-Agent", "MentorApp-Android/${BuildConfig.VERSION_NAME}")
        builder.header("Accept", "application/json")
    }

    suspend fun get(context: Context, path: String, query: Map<String, String?> = emptyMap()): JSONObject =
        withContext(Dispatchers.IO) {
            val urlBuilder = ApiConfig.url(path).toHttpUrl().newBuilder()
            query.forEach { (k, v) -> if (v != null) urlBuilder.addQueryParameter(k, v) }
            val req = Request.Builder().url(urlBuilder.build()).get()
            identityHeaders(context, req)
            execute(req.build())
        }

    suspend fun post(context: Context, path: String, body: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(ApiConfig.url(path))
                .post(body.toString().toRequestBody(JSON))
            identityHeaders(context, req)
            execute(req.build())
        }

    suspend fun uploadPaymentProof(
        context: Context,
        path: String,
        reference: String,
        bytes: ByteArray,
        requestId: String? = null
    ): JSONObject =
        withContext(Dispatchers.IO) {
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("action", "proof")
                .addFormDataPart("reference", reference)
                .addFormDataPart("supports_usd", "1")
                .apply { if (requestId != null) addFormDataPart("request_id", requestId) }
                .addFormDataPart("proof", "payment-proof", bytes.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            val request = Request.Builder().url(ApiConfig.url(path)).post(form)
            identityHeaders(context, request)
            execute(request.build())
        }

    /** Fills in mentor_code / user_id / device_id on a request body. */
    fun withIdentity(context: Context, body: JSONObject = JSONObject()): JSONObject {
        TenantRepository.mentorCode(context)?.let { body.put("mentor_code", it) }
        CredentialsManager(context).getUserId()?.let { body.put("user_id", it) }
        body.put("device_id", ApiService.getDeviceId(context))
        return body
    }

    private fun execute(request: Request): JSONObject {
        try {
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = try {
                    JSONObject(text)
                } catch (e: Exception) {
                    throw ApiException(
                        "BAD_RESPONSE",
                        if (resp.isSuccessful) "The server sent an unexpected reply." else "Server error (${resp.code}). Try again shortly.",
                        resp.code
                    )
                }
                if (!resp.isSuccessful || !json.optBoolean("success", false)) {
                    throw ApiException(
                        json.optString("error", "HTTP_${resp.code}"),
                        json.optString("message", "Request failed (${resp.code})."),
                        resp.code
                    )
                }
                return json
            }
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            throw UnreachableException(e)
        }
    }
}
