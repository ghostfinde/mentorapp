package com.mticon.mentorapp

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.gson.JsonParser
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.databinding.ActivityRegisterBinding
import com.mticon.mentorapp.utils.CredentialsManager
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONObject
import java.util.concurrent.Executors

class RegisterActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRegisterBinding
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var credentialsManager: CredentialsManager
    private val apiKey = "new_api_key_12346"

    private var returnToAnalysis = false
    private var returnToStore = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        credentialsManager = CredentialsManager(this)

        // CRITICAL: Initialize ApiService to generate device ID
        ApiService.create(this, true)

        returnToAnalysis = intent.getBooleanExtra("return_to_analysis", false)
        returnToStore = intent.getBooleanExtra(LoginActivity.EXTRA_RETURN_TO_STORE, false)

        binding.progressBar.visibility = View.GONE

        binding.registerButton.setOnClickListener {
            registerUser()
        }

        binding.loginLink.setOnClickListener {
            val intent = Intent(this, LoginActivity::class.java).apply {
                putExtra("return_to_analysis", returnToAnalysis)
                forwardStoreLogin(this)
            }
            startActivity(intent)
            finish()
        }
    }

    private fun registerUser() {
        val name = binding.nameInput.text.toString().trim()
        val email = binding.emailInput.text.toString().trim()
        val password = binding.passwordInput.text.toString()
        val mentorId = binding.mentorIdInput.text.toString().trim()

        // Validation
        var hasError = false

        if (name.isEmpty()) {
            binding.nameInput.error = "Name is required"
            hasError = true
        }

        if (email.isEmpty()) {
            binding.emailInput.error = "Email is required"
            hasError = true
        } else if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.emailInput.error = "Please enter a valid email"
            hasError = true
        }

        if (password.isEmpty()) {
            binding.passwordInput.error = "Password is required"
            hasError = true
        } else if (password.length < 8) {
            binding.passwordInput.error = "Password must be at least 8 characters"
            hasError = true
        }

        if (hasError) {
            return
        }

        binding.registerButton.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE

        // Get device ID
        val deviceId = ApiService.getDeviceId(this@RegisterActivity)

        Log.d("REG_FIX", "==========================================")
        Log.d("REG_FIX", "Device ID: $deviceId")
        Log.d("REG_FIX", "Device ID length: ${deviceId.length}")

        // Try all possible field name variations
        val jsonObject = JSONObject().apply {
            put("name", name)
            put("email", email)
            put("password", password)
            put("api_key", apiKey)
            com.mticon.mentorapp.tenant.TenantRepository.mentorCode(this@RegisterActivity)?.let { put("mentor_code", it) }

            if (mentorId.isNotEmpty()) {
                put("mentor_id", mentorId)
            }

            // TRY ALL VARIATIONS OF DEVICE ID FIELD
            put("device_id", deviceId)      // Snake case (most common)
            put("deviceId", deviceId)       // Camel case
            put("deviceID", deviceId)       // Camel case with caps
            put("device", deviceId)         // Short form
            put("device_uuid", deviceId)    // UUID variant
        }

        val jsonString = jsonObject.toString()

        Log.d("REG_FIX", "JSON to send:")
        Log.d("REG_FIX", jsonString)
        Log.d("REG_FIX", "==========================================")

        makeRegistrationCall(jsonString, email)
    }

    private fun makeRegistrationCall(jsonBody: String, email: String) {
        executor.execute {
            try {
                val url = com.mticon.mentorapp.api.ApiConfig.url("register_user.php")
                val deviceId = ApiService.getDeviceId(this@RegisterActivity)

                val client = okhttp3.OkHttpClient.Builder()
                    .addInterceptor(HttpLoggingInterceptor { message ->
                        Log.d("HTTP_LOG", message)
                    }.apply {
                        level = HttpLoggingInterceptor.Level.BODY
                    })
                    .build()

                val requestBody = jsonBody.toRequestBody("application/json".toMediaTypeOrNull())

                val request = okhttp3.Request.Builder()
                    .url(url)
                    .post(requestBody)
                    .header("Content-Type", "application/json")
                    // ALSO TRY IN HEADERS (different variations)
                    .header("X-Device-ID", deviceId)
                    .header("Device-ID", deviceId)
                    .header("DeviceID", deviceId)
                    .header("Device-Id", deviceId)
                    .header("X-Device-Id", deviceId)
                    .build()

                Log.d("REG_FIX", "Request headers:")
                request.headers.forEach { (name, value) ->
                    if (name.contains("Device", ignoreCase = true)) {
                        Log.d("REG_FIX", "$name: ${value.take(8)}...")
                    }
                }

                val response = client.newCall(request).execute()
                val responseBody = response.body?.string()

                Log.d("REG_FIX", "==========================================")
                Log.d("REG_FIX", "Response Code: ${response.code}")
                Log.d("REG_FIX", "Response Body: $responseBody")
                Log.d("REG_FIX", "==========================================")

                runOnUiThread {
                    binding.progressBar.visibility = View.GONE
                    binding.registerButton.isEnabled = true

                    handleResponse(response.code, responseBody, email)
                }

            } catch (e: Exception) {
                Log.e("REG_FIX", "Request failed", e)
                runOnUiThread {
                    binding.progressBar.visibility = View.GONE
                    binding.registerButton.isEnabled = true
                    showError("Network error: ${e.message}")
                }
            }
        }
    }

    private fun handleResponse(statusCode: Int, responseBody: String?, email: String) {
        if (responseBody == null) {
            showError("Empty response from server")
            return
        }

        try {
            val json = JsonParser.parseString(responseBody).asJsonObject
            val success = json.get("success")?.asBoolean ?: false

            if (success) {
                // Success!
                val userId = json.get("id")?.asInt
                    ?: json.get("userId")?.asInt

                if (userId != null) {
                    Toast.makeText(this, "✅ Registration successful!", Toast.LENGTH_SHORT).show()

                    // Save user ID
                    val prefs = getSharedPreferences("user_prefs", MODE_PRIVATE)
                    prefs.edit().putInt("user_id", userId).apply()
                    credentialsManager.saveUserId(userId.toString())

                    // Save license key if present
                    json.get("license_key")?.asString?.let {
                        credentialsManager.saveLicenseKey(it)
                        ApiService.setLicenseKey(it)
                    }

                    navigateAfterRegistration(userId)
                } else {
                    showError("Registration succeeded but no user ID received")
                }
            } else {
                // Error from API
                val error = json.get("error")?.asString
                    ?: json.get("message")?.asString
                    ?: "Registration failed"

                Log.e("REG_FIX", "API Error: $error")

                // Check if user already exists
                if (error.contains("already", ignoreCase = true) ||
                    error.contains("exists", ignoreCase = true) ||
                    error.contains("duplicate", ignoreCase = true)) {
                    showAccountExistsDialog(email)
                } else {
                    // Show the actual error from API
                    AlertDialog.Builder(this)
                        .setTitle("Registration Failed")
                        .setMessage("API says:\n\n$error\n\nStatus Code: $statusCode")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        } catch (e: Exception) {
            Log.e("REG_FIX", "Error parsing response", e)
            showError("Server response:\n$responseBody")
        }
    }

    private fun showAccountExistsDialog(email: String) {
        AlertDialog.Builder(this)
            .setTitle("Account Already Exists")
            .setMessage("An account with $email already exists.\n\nWould you like to login instead?")
            .setPositiveButton("Login") { _, _ ->
                val intent = Intent(this, LoginActivity::class.java).apply {
                    putExtra("return_to_analysis", returnToAnalysis)
                    putExtra("email", email)
                    forwardStoreLogin(this)
                }
                startActivity(intent)
                finish()
            }
            .setNegativeButton("Try Different Email", null)
            .show()
    }

    private fun showError(message: String) {
        AlertDialog.Builder(this)
            .setTitle("Error")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun navigateAfterRegistration(userId: Int) {
        // See LoginActivity.handleSuccessfulLogin: Live Analysis no longer gates
        // on login, so this branch only releases a for-result caller.
        if (returnToStore) {
            startActivity(Intent(this, LoginActivity::class.java).apply {
                putExtra("email", binding.emailInput.text.toString().trim())
                forwardStoreLogin(this)
            })
            finish()
        } else if (returnToAnalysis) {
            val resultIntent = Intent().apply {
                putExtra("return_to_analysis", true)
            }
            setResult(RESULT_OK, resultIntent)
            finish()
        } else {
            val intent = Intent(this, SubscriptionActivity::class.java).apply {
                putExtra("userId", userId)
            }
            startActivity(intent)
            finish()
        }
    }

    private fun forwardStoreLogin(intent: Intent) {
        if (returnToStore) {
            intent.putExtra(LoginActivity.EXTRA_RETURN_TO_STORE, true)
            intent.addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}