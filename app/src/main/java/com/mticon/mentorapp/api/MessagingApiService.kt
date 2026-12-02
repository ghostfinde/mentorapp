package com.mticon.mentorapp.api

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Separate API service specifically for mentor messaging features
 * This does not interfere with the existing ApiService
 */
object MessagingApiService {

    private const val TAG = "MessagingApiService"
    const val BASE_URL = ApiConfig.BASE_URL + "messages"

    /**
     * Perform GET request
     */
    suspend fun get(urlString: String): String = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            Log.d(TAG, "GET Request to: $urlString")

            val url = URL(urlString)
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("User-Agent", "MentorApp-Android/1.0")

            val responseCode = connection.responseCode
            Log.d(TAG, "Response code: $responseCode")

            if (responseCode == HttpURLConnection.HTTP_OK) {
                val reader = BufferedReader(InputStreamReader(connection.inputStream))
                val response = StringBuilder()
                var line: String?

                while (reader.readLine().also { line = it } != null) {
                    response.append(line)
                }
                reader.close()

                val responseString = response.toString()
                Log.d(TAG, "Response: ${responseString.take(200)}")
                responseString
            } else {
                val errorStream = connection.errorStream
                val errorMessage = if (errorStream != null) {
                    BufferedReader(InputStreamReader(errorStream)).use { it.readText() }
                } else {
                    "HTTP Error: $responseCode"
                }
                Log.e(TAG, "Error response: $errorMessage")
                throw Exception(errorMessage)
            }
        } catch (e: Exception) {
            Log.e(TAG, "GET request failed: ${e.message}", e)
            throw e
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Perform POST request with JSON body
     */
    suspend fun post(urlString: String, params: Map<String, String>): String = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val jsonBody = buildJsonString(params)
            Log.d(TAG, "POST Request to: $urlString")
            Log.d(TAG, "POST Body: $jsonBody")

            val url = URL(urlString)
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("User-Agent", "MentorApp-Android/1.0")
            connection.doOutput = true

            // Write body
            val writer = OutputStreamWriter(connection.outputStream)
            writer.write(jsonBody)
            writer.flush()
            writer.close()

            val responseCode = connection.responseCode
            Log.d(TAG, "Response code: $responseCode")

            if (responseCode == HttpURLConnection.HTTP_OK) {
                val reader = BufferedReader(InputStreamReader(connection.inputStream))
                val response = StringBuilder()
                var line: String?

                while (reader.readLine().also { line = it } != null) {
                    response.append(line)
                }
                reader.close()

                val responseString = response.toString()
                Log.d(TAG, "Response: ${responseString.take(200)}")
                responseString
            } else {
                val errorStream = connection.errorStream
                val errorMessage = if (errorStream != null) {
                    BufferedReader(InputStreamReader(errorStream)).use { it.readText() }
                } else {
                    "HTTP Error: $responseCode"
                }
                Log.e(TAG, "Error response: $errorMessage")
                throw Exception(errorMessage)
            }
        } catch (e: Exception) {
            Log.e(TAG, "POST request failed: ${e.message}", e)
            throw e
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Build JSON string from Map
     */
    private fun buildJsonString(params: Map<String, String>): String {
        val jsonBuilder = StringBuilder("{")
        params.entries.forEachIndexed { index, entry ->
            // Escape quotes in values
            val escapedValue = entry.value.replace("\"", "\\\"")
            jsonBuilder.append("\"${entry.key}\":\"${escapedValue}\"")
            if (index < params.size - 1) {
                jsonBuilder.append(",")
            }
        }
        jsonBuilder.append("}")
        return jsonBuilder.toString()
    }

    /**
     * Helper function to parse JSON response
     */
    fun parseJsonResponse(response: String): JSONObject {
        return try {
            JSONObject(response)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse JSON: ${e.message}")
            throw e
        }
    }

    /**
     * Check if response indicates success
     */
    fun isSuccessResponse(response: String): Boolean {
        return try {
            val json = JSONObject(response)
            json.optBoolean("success", false)
        } catch (e: Exception) {
            false
        }
    }
}