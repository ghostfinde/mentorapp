package com.mticon.mentorapp

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.gson.GsonBuilder
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.api.LoginRequest
import com.mticon.mentorapp.api.LoginResponse
import com.mticon.mentorapp.databinding.ActivityLoginBinding
import com.mticon.mentorapp.utils.CredentialsManager
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.util.concurrent.Executors

class LoginActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_RETURN_TO_STORE = "return_to_store"
    }

    private lateinit var binding: ActivityLoginBinding
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var apiService: ApiService
    private lateinit var credentialsManager: CredentialsManager
    private val apiKey = "new_api_key_12346"

    private var returnToAnalysis = false
    private var returnToStore = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        apiService = createLenientApiService()
        credentialsManager = CredentialsManager(this)

        returnToAnalysis = intent.getBooleanExtra("return_to_analysis", false)
        returnToStore = intent.getBooleanExtra(EXTRA_RETURN_TO_STORE, false)

        // Pre-fill email if passed from RegisterActivity
        val prefilledEmail = intent.getStringExtra("email")
        if (!prefilledEmail.isNullOrEmpty()) {
            binding.emailInput.setText(prefilledEmail)
            binding.passwordInput.requestFocus()
        }

        binding.progressBar.visibility = View.GONE

        binding.loginButton.setOnClickListener {
            loginUser()
        }

        binding.registerLink.setOnClickListener {
            val intent = Intent(this, RegisterActivity::class.java).apply {
                putExtra("return_to_analysis", returnToAnalysis)
                if (returnToStore) {
                    putExtra(EXTRA_RETURN_TO_STORE, true)
                    addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
                }
            }
            startActivity(intent)
            finish()
        }

        binding.forgotPasswordLink.setOnClickListener {
            Toast.makeText(this, "Forgot password functionality coming soon", Toast.LENGTH_SHORT).show()
        }
    }

    /** Lenient Gson, plus the shared client so mentor code / device id headers are sent. */
    private fun createLenientApiService(): ApiService {
        val gson = GsonBuilder()
            .setLenient()
            .create()
        ApiService.create(this, true)
        return retrofit2.Retrofit.Builder()
            .baseUrl(com.mticon.mentorapp.api.ApiConfig.BASE_URL)
            .client(ApiService.sharedClient())
            .addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create(gson))
            .build()
            .create(ApiService::class.java)
    }

    private fun loginUser() {
        val email = binding.emailInput.text.toString().trim()
        val password = binding.passwordInput.text.toString().trim()

        if (email.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.emailInput.error = "Valid email is required"
            return
        }
        if (password.isEmpty()) {
            binding.passwordInput.error = "Password is required"
            return
        }

        binding.loginButton.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE

        // ============================================
        // CRITICAL FIX: Get device ID from ApiService
        // ============================================
        val deviceId = ApiService.getDeviceId(this@LoginActivity)

        val request = LoginRequest(
            email = email,
            password = password,
            apiKey = apiKey,
            deviceId = deviceId  // ✅ NOW INCLUDED!
        )

        Log.d("LoginRequest", "Sending request with device ID: ${deviceId.take(8)}***")

        apiService.loginUser(request).enqueue(object : Callback<LoginResponse> {
            override fun onResponse(call: Call<LoginResponse>, response: Response<LoginResponse>) {
                binding.progressBar.visibility = View.GONE
                binding.loginButton.isEnabled = true

                Log.d("LoginResponse", "HTTP Code: ${response.code()}")
                Log.d("LoginResponse", "Headers: ${response.headers()}")

                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    Log.e("LoginResponse", "Error Body: $errorBody")
                }

                val body = response.body()

                if (response.isSuccessful && body?.success == true) {
                    val userId = body.userId
                    val token = body.token
                    val user = body.user
                    val licenseKey = body.licenseKey

                    if (userId != null) {
                        saveUserIdToPrefs(userId)
                        credentialsManager.saveUserId(userId.toString())

                        token?.let {
                            credentialsManager.saveAuthToken(it)
                            ApiService.setAuthToken(it)
                        }
                        licenseKey?.let {
                            credentialsManager.saveLicenseKey(it)
                            ApiService.setLicenseKey(it)
                        }
                        user?.let {
                            credentialsManager.saveUserName(it.name)
                            credentialsManager.saveUserEmail(it.email)
                        }

                        handleSuccessfulLogin(userId)
                    } else {
                        Log.e("LoginError", "User ID is null despite success")
                        Toast.makeText(this@LoginActivity, "Login succeeded but user ID is missing", Toast.LENGTH_LONG).show()
                    }
                } else {
                    val errorMessage = when {
                        response.code() == 401 -> "Invalid email or password. Please try again."
                        response.code() == 404 -> "Account not found. Please check your email or register."
                        response.code() == 409 -> "This account already exists. Please login instead."
                        body?.error != null -> body.error
                        else -> {
                            try {
                                val errorBody = response.errorBody()?.string()
                                errorBody ?: "Login failed. Please try again."
                            } catch (e: Exception) {
                                "Login failed. Please try again."
                            }
                        }
                    }

                    Log.e("LoginError", "Error: $errorMessage, Code: ${response.code()}")
                    Toast.makeText(this@LoginActivity, errorMessage, Toast.LENGTH_LONG).show()

                    if (response.code() == 401 || response.code() == 404) {
                        binding.emailInput.error = "Check your credentials"
                        binding.passwordInput.error = "Check your credentials"
                        binding.emailInput.requestFocus()
                    }
                }
            }

            override fun onFailure(call: Call<LoginResponse>, t: Throwable) {
                binding.progressBar.visibility = View.GONE
                binding.loginButton.isEnabled = true

                Log.e("LoginError", "Network failure: ${t.message}", t)
                Log.e("LoginError", "Failure type: ${t.javaClass.simpleName}")

                val errorMessage = when {
                    t.message?.contains("JsonReader", ignoreCase = true) == true ->
                        "Server response error. Please try again."
                    t.message?.contains("Unable to resolve host", ignoreCase = true) == true ->
                        "No internet connection. Please check your network."
                    t.message?.contains("timeout", ignoreCase = true) == true ->
                        "Connection timeout. Please try again."
                    else -> "Network error: ${t.message}"
                }

                Toast.makeText(this@LoginActivity, errorMessage, Toast.LENGTH_LONG).show()
            }
        })
    }

    private fun saveUserIdToPrefs(userId: Int) {
        val prefs = getSharedPreferences("user_prefs", MODE_PRIVATE)
        prefs.edit().putInt("user_id", userId).apply()
        Log.d("LoginActivity", "User ID saved to SharedPreferences: $userId")
    }

    private fun handleSuccessfulLogin(userId: Int) {
        // `returnToAnalysis` no longer opens a screen — Live Analysis was
        // rebuilt without a login gate, so there is nothing to return *to*. The
        // flag is still honoured as a result so any caller that launched this
        // screen for-result is released rather than left waiting.
        if (returnToAnalysis || returnToStore) {
            Log.d("LoginActivity", "Login complete for a caller expecting a result")
            Toast.makeText(this, "Login successful!", Toast.LENGTH_SHORT).show()

            val resultIntent = Intent().apply {
                putExtra("return_to_analysis", true)
            }
            setResult(RESULT_OK, resultIntent)
            finish()
        } else {
            Log.d("LoginActivity", "Normal login - going to SubscriptionActivity")
            val intent = Intent(this, SubscriptionActivity::class.java).apply {
                putExtra("userId", userId)
            }
            startActivity(intent)
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}