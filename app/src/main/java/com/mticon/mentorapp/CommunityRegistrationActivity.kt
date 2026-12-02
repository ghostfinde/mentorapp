package com.mticon.mentorapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import com.android.volley.toolbox.Volley
import org.json.JSONObject

class CommunityRegistrationActivity : AppCompatActivity() {

    private lateinit var etUsername: EditText
    private lateinit var etDisplayName: EditText
    private lateinit var etRecoveryEmail: EditText
    private lateinit var ivUsernameStatus: ImageView
    private lateinit var progressUsername: ProgressBar
    private lateinit var tvUsernameError: TextView
    private lateinit var btnCreateAccount: CardView
    private lateinit var progressCreate: ProgressBar
    private lateinit var tvCreateButtonText: TextView
    private lateinit var btnBack: ImageView

    private var usernameCheckHandler = Handler(Looper.getMainLooper())
    private var usernameCheckRunnable: Runnable? = null
    private var isUsernameAvailable = false

    private val TAG = "CommunityRegistration"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_community_registration)

        initViews()
        setupListeners()
        checkExistingAccount()
    }

    private fun initViews() {
        etUsername = findViewById(R.id.etUsername)
        etDisplayName = findViewById(R.id.etDisplayName)
        etRecoveryEmail = findViewById(R.id.etRecoveryEmail)
        ivUsernameStatus = findViewById(R.id.ivUsernameStatus)
        progressUsername = findViewById(R.id.progressUsername)
        tvUsernameError = findViewById(R.id.tvUsernameError)
        btnCreateAccount = findViewById(R.id.btnCreateAccount)
        progressCreate = findViewById(R.id.progressCreate)
        tvCreateButtonText = findViewById(R.id.tvCreateButtonText)
        btnBack = findViewById(R.id.btnBack)
    }

    private fun setupListeners() {
        btnBack.setOnClickListener { finish() }

        etUsername.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(s: Editable?) {
                val username = s.toString().trim().lowercase()

                // Cancel previous check
                usernameCheckRunnable?.let { usernameCheckHandler.removeCallbacks(it) }

                // Reset UI
                ivUsernameStatus.visibility = View.GONE
                tvUsernameError.visibility = View.GONE
                isUsernameAvailable = false

                if (username.length < 3) {
                    progressUsername.visibility = View.GONE
                    return
                }

                // Validate format locally first
                if (!username.matches(Regex("^[a-z0-9_]{3,20}$"))) {
                    tvUsernameError.text = "Only letters, numbers, and underscore allowed"
                    tvUsernameError.visibility = View.VISIBLE
                    ivUsernameStatus.setImageDrawable(ContextCompat.getDrawable(this@CommunityRegistrationActivity, android.R.drawable.ic_delete))
                    ivUsernameStatus.setColorFilter(ContextCompat.getColor(this@CommunityRegistrationActivity, android.R.color.holo_red_dark))
                    ivUsernameStatus.visibility = View.VISIBLE
                    progressUsername.visibility = View.GONE
                    return
                }

                // Check reserved words
                val reserved = listOf("admin", "support", "moderator", "system", "mentorapp", "official")
                if (reserved.any { username.contains(it) }) {
                    tvUsernameError.text = "Username contains reserved word"
                    tvUsernameError.visibility = View.VISIBLE
                    ivUsernameStatus.setImageDrawable(ContextCompat.getDrawable(this@CommunityRegistrationActivity, android.R.drawable.ic_delete))
                    ivUsernameStatus.setColorFilter(ContextCompat.getColor(this@CommunityRegistrationActivity, android.R.color.holo_red_dark))
                    ivUsernameStatus.visibility = View.VISIBLE
                    progressUsername.visibility = View.GONE
                    return
                }

                // Show loading
                progressUsername.visibility = View.VISIBLE

                // Debounce username check (500ms)
                usernameCheckRunnable = Runnable {
                    checkUsernameAvailability(username)
                }
                usernameCheckHandler.postDelayed(usernameCheckRunnable!!, 500)
            }
        })

        btnCreateAccount.setOnClickListener {
            createAccount()
        }

        findViewById<TextView>(R.id.tvAlreadyHaveAccount).setOnClickListener {
            // TODO: Navigate to login activity
            Toast.makeText(this, "Login feature coming soon", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkExistingAccount() {
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        val existingUsername = prefs.getString("username", null)

        Log.d(TAG, "Checking existing account - username: $existingUsername")

        if (existingUsername != null && existingUsername.isNotEmpty()) {
            // User already has account, go to community
            Log.d(TAG, "User already registered, navigating to community")
            navigateToCommunity()
        }
    }

    private fun checkUsernameAvailability(username: String) {
        val url = com.mticon.mentorapp.api.ApiConfig.url("community/check_username.php") + "?username=$username"

        Log.d(TAG, "Checking username: $username at URL: $url")

        val request = JsonObjectRequest(
            Request.Method.GET, url, null,
            { response ->
                progressUsername.visibility = View.GONE

                Log.d(TAG, "Username check response: $response")

                val available = response.optBoolean("available", false)
                val success = response.optBoolean("success", true)

                if (!success) {
                    val error = response.optString("error", "Unknown error")
                    tvUsernameError.text = error
                    tvUsernameError.visibility = View.VISIBLE
                    return@JsonObjectRequest
                }

                isUsernameAvailable = available

                if (available) {
                    ivUsernameStatus.setImageDrawable(ContextCompat.getDrawable(this, android.R.drawable.checkbox_on_background))
                    ivUsernameStatus.setColorFilter(ContextCompat.getColor(this, android.R.color.holo_green_dark))
                    ivUsernameStatus.visibility = View.VISIBLE
                    tvUsernameError.visibility = View.GONE
                } else {
                    ivUsernameStatus.setImageDrawable(ContextCompat.getDrawable(this, android.R.drawable.ic_delete))
                    ivUsernameStatus.setColorFilter(ContextCompat.getColor(this, android.R.color.holo_red_dark))
                    ivUsernameStatus.visibility = View.VISIBLE
                    tvUsernameError.text = "Username already taken"
                    tvUsernameError.visibility = View.VISIBLE
                }
            },
            { error ->
                progressUsername.visibility = View.GONE
                Log.e(TAG, "Error checking username: ${error.message}", error)
                Log.e(TAG, "Network response code: ${error.networkResponse?.statusCode}")
                Log.e(TAG, "Network response data: ${error.networkResponse?.data?.let { String(it) }}")

                val errorMessage = when {
                    error.networkResponse == null -> "No internet connection"
                    error.networkResponse.statusCode == 404 -> "API endpoint not found. Contact support."
                    error.networkResponse.statusCode == 500 -> "Server error. Try again later."
                    else -> "Cannot verify username (${error.networkResponse.statusCode})"
                }

                tvUsernameError.text = errorMessage
                tvUsernameError.visibility = View.VISIBLE
            }
        )

        // Set timeout
        request.setRetryPolicy(
            com.android.volley.DefaultRetryPolicy(
                10000, // 10 seconds timeout
                0, // no retries
                1f
            )
        )

        Volley.newRequestQueue(this).add(request)
    }

    private fun createAccount() {
        val username = etUsername.text.toString().trim().lowercase()
        val displayName = etDisplayName.text.toString().trim()
        val recoveryEmail = etRecoveryEmail.text.toString().trim()

        // Validation
        if (username.length < 3) {
            Toast.makeText(this, "Username must be at least 3 characters", Toast.LENGTH_SHORT).show()
            return
        }

        if (!isUsernameAvailable) {
            Toast.makeText(this, "Please choose an available username", Toast.LENGTH_SHORT).show()
            return
        }

        // Show loading
        progressCreate.visibility = View.VISIBLE
        tvCreateButtonText.text = "Creating..."
        btnCreateAccount.isEnabled = false

        // Get user ID
        val userId = getUserId()

        Log.d(TAG, "Retrieved user_id: $userId")

        if (userId == 0) {
            Toast.makeText(this, "Please log in to your account first", Toast.LENGTH_LONG).show()
            progressCreate.visibility = View.GONE
            tvCreateButtonText.text = "Create Account & Join Community"
            btnCreateAccount.isEnabled = true
            finish()
            return
        }

        val url = com.mticon.mentorapp.api.ApiConfig.url("community/register.php")

        val params = JSONObject().apply {
            put("user_id", userId)
            put("username", username)
            put("display_name", if (displayName.isEmpty()) username else displayName)
            if (recoveryEmail.isNotEmpty()) {
                put("recovery_email", recoveryEmail)
            }
        }

        Log.d(TAG, "Sending registration request with params: $params")

        val request = JsonObjectRequest(
            Request.Method.POST, url, params,
            { response ->
                progressCreate.visibility = View.GONE
                tvCreateButtonText.text = "Create Account & Join Community"
                btnCreateAccount.isEnabled = false  // Keep disabled until navigation

                Log.d(TAG, "Registration response: $response")

                val success = response.optBoolean("success", false)

                if (success) {
                    // Save to SharedPreferences - BOTH locations for compatibility
                    val communityPrefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
                    communityPrefs.edit().apply {
                        putString("username", username)
                        putString("display_name", if (displayName.isEmpty()) username else displayName)
                        putInt("user_id", userId)
                        putBoolean("is_registered", true)  // Add flag
                        apply()
                    }

                    // Also save to main prefs for easy access
                    val mainPrefs = getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
                    mainPrefs.edit().apply {
                        putString("community_username", username)
                        putBoolean("has_community_account", true)
                        apply()
                    }

                    Log.d(TAG, "Saved to SharedPreferences - navigating to community")

                    // Small delay to ensure SharedPreferences are saved
                    Handler(Looper.getMainLooper()).postDelayed({
                        Toast.makeText(this, "Welcome @$username! 🎉", Toast.LENGTH_SHORT).show()
                        navigateToCommunity()
                    }, 200)

                } else {
                    val message = response.optString("message", "Registration failed")
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    btnCreateAccount.isEnabled = true
                }
            },
            { error ->
                progressCreate.visibility = View.GONE
                tvCreateButtonText.text = "Create Account & Join Community"
                btnCreateAccount.isEnabled = true

                Log.e(TAG, "Registration error: ${error.message}", error)

                val errorMsg = when {
                    error.networkResponse?.statusCode == 404 -> "Server endpoint not found. Please contact support."
                    error.networkResponse?.statusCode == 500 -> "Server error. Please try again later."
                    error.message?.contains("timeout", true) == true -> "Connection timeout. Check your internet."
                    else -> "Network error: ${error.message}"
                }

                Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show()
            }
        )

        Volley.newRequestQueue(this).add(request)
    }

    /**
     * Try to get user ID from various possible SharedPreferences locations
     */
    private fun getUserId(): Int {
        // Try 1: user_prefs
        val userPrefs = getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
        var userId = userPrefs.getInt("user_id", 0)

        if (userId > 0) {
            Log.d(TAG, "Found user_id in user_prefs: $userId")
            return userId
        }

        // Try 2: Check if stored as string
        val userIdStr = userPrefs.getString("user_id", "0")
        userId = userIdStr?.toIntOrNull() ?: 0

        if (userId > 0) {
            Log.d(TAG, "Found user_id as string in user_prefs: $userId")
            return userId
        }

        // Try 3: Default SharedPreferences
        val defaultPrefs = getSharedPreferences(packageName + "_preferences", Context.MODE_PRIVATE)
        userId = defaultPrefs.getInt("user_id", 0)

        if (userId > 0) {
            Log.d(TAG, "Found user_id in default prefs: $userId")
            return userId
        }

        // Try 4: app_prefs (common naming)
        val appPrefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        userId = appPrefs.getInt("user_id", 0)

        if (userId > 0) {
            Log.d(TAG, "Found user_id in app_prefs: $userId")
            return userId
        }

        // Try 5: Look for any key that might contain user/id
        val allPrefs = listOf(userPrefs, defaultPrefs, appPrefs)
        for (prefs in allPrefs) {
            val allKeys = prefs.all
            for ((key, value) in allKeys) {
                if (key.contains("user", true) && key.contains("id", true)) {
                    when (value) {
                        is Int -> {
                            if (value > 0) {
                                Log.d(TAG, "Found user_id with key '$key': $value")
                                return value
                            }
                        }
                        is String -> {
                            val intValue = value.toIntOrNull()
                            if (intValue != null && intValue > 0) {
                                Log.d(TAG, "Found user_id as string with key '$key': $intValue")
                                return intValue
                            }
                        }
                    }
                }
            }
        }

        Log.e(TAG, "Could not find user_id in any SharedPreferences")
        return 0
    }

    private fun navigateToCommunity() {
        Log.d(TAG, "Navigating to CommunityActivity")
        val intent = Intent(this, CommunityActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}