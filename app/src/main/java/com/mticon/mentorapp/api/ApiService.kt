package com.mticon.mentorapp.api

import android.content.Context
import android.util.Log
import com.google.gson.GsonBuilder
import com.google.gson.annotations.SerializedName
import com.mticon.mentorapp.BuildConfig
import com.mticon.mentorapp.api.models.Signal
import com.mticon.mentorapp.models.SymbolsResponse
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

sealed class ApiResponse {
    data class Success<T>(val data: T) : ApiResponse()
    data class Error(val message: String, val code: Int? = null) : ApiResponse()
}

data class SignalsResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("signals") val signals: List<Signal>,
    @SerializedName("error") val error: String? = null
)

data class Signal(
    @SerializedName("id") val id: Long,
    @SerializedName("ticket") val ticket: Long,
    @SerializedName("symbol") val symbol: String,
    @SerializedName("type") val type: String,
    @SerializedName("price") val price: Double,
    @SerializedName("tp") val tp: Double?,
    @SerializedName("sl") val sl: Double?,
    @SerializedName("lots") val lots: Double,
    @SerializedName("comment") val comment: String?,
    @SerializedName("created_at") val createdAt: String?,
    @SerializedName("updated_at") val updatedAt: String?
)

data class LicenseResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("error") val error: String? = null,
    @SerializedName("license_id") val licenseId: Int? = null,
    @SerializedName("product_id") val productId: Int? = null,
    @SerializedName("productName") val productName: String? = null,
    @SerializedName("expiryDate") val expiryDate: String? = null,
    @SerializedName("device_limit") val deviceLimit: Int? = null,
    @SerializedName("devices_used") val devicesUsed: Int? = null,
    @SerializedName("api_code") val apiCode: String? = null,
    @SerializedName("user_name") val userName: String? = null,
    @SerializedName("user_email") val userEmail: String? = null,
    @SerializedName("product_image") val productImage: String? = null,
    @SerializedName("product_logo") val productLogo: String? = null,
    @SerializedName("product_description") val productDescription: String? = null,
    @SerializedName("platform") val platform: String? = null,

    // New subscription fields
    @SerializedName("requires_subscription") val requiresSubscription: Boolean = false,
    @SerializedName("subscription_active") val subscriptionActive: Boolean? = null,
    @SerializedName("license_type") val licenseType: String? = null // "perpetual" or "subscription"
)

data class ProductDetails(
    @SerializedName("product_id") val productId: Int?,
    @SerializedName("product_name") val productName: String?,
    @SerializedName("product_description") val productDescription: String?,
    @SerializedName("product_image") val productImage: String?,
    @SerializedName("product_logo") val productLogo: String?,
    @SerializedName("platform") val platform: String?,
    @SerializedName("price") val price: Double?,
    @SerializedName("api_code") val apiCode: String?,
    @SerializedName("success") val success: Boolean = true,
    @SerializedName("error") val error: String? = null
)

data class ProductImagesResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("product_id") val productId: Int? = null,
    @SerializedName("product_name") val productName: String? = null,
    @SerializedName("product_description") val productDescription: String? = null,
    @SerializedName("main_image") val mainImage: String? = null,
    @SerializedName("logo") val logo: String? = null,
    @SerializedName("platform") val platform: String? = null,
    @SerializedName("price") val price: Double? = null,
    @SerializedName("api_code") val apiCode: String? = null,
    @SerializedName("error") val error: String? = null
)

data class RegisterResponse(
    val success: Boolean,
    val message: String?,
    @SerializedName("id")
    val userId: Int?,
    @SerializedName("license_key")
    val licenseKey: String?,
    @SerializedName("subscription_expiry")
    val subscriptionExpiry: String?,
    @SerializedName("device_registered")
    val deviceRegistered: Boolean? = null,
    val error: String?
)

data class SubscriptionResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("message") val message: String,
    @SerializedName("error") val error: String? = null
)

data class SubscriptionStatusResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("is_active") val isActive: Boolean,
    @SerializedName("subscription_expiry") val subscriptionExpiry: String? = null,
    @SerializedName("error") val error: String? = null
)

data class RegisterRequest(
    @SerializedName("name") val name: String,
    @SerializedName("email") val email: String,
    @SerializedName("password") val password: String,
    @SerializedName("mentor_id") val mentorId: String? = null,
    @SerializedName("api_key") val apiKey: String? = null,
    @SerializedName("device_id") val deviceId: String? = null  // ✅ ADDED
)

data class LoginRequest(
    @SerializedName("email") val email: String,
    @SerializedName("password") val password: String,
    @SerializedName("api_key") val apiKey: String? = null,
    @SerializedName("device_id") val deviceId: String? = null  // ✅ ADDED
)

data class LoginResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("message") val message: String? = null,
    @SerializedName("error") val error: String? = null,
    @SerializedName("id") val userId: Int? = null,
    @SerializedName("token") val token: String? = null,
    @SerializedName("user") val user: User? = null,
    @SerializedName("license_key") val licenseKey: String? = null,
    @SerializedName("subscription_expiry") val subscriptionExpiry: String? = null
)

data class User(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("email") val email: String,
    @SerializedName("mentor_id") val mentorId: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("device_registered") val deviceRegistered: Boolean = false
)

data class SubscriptionRequest(
    @SerializedName("userId") val userId: Int,
    @SerializedName("expiryDate") val expiryDate: Long,
    @SerializedName("apiKey") val apiKey: String = "new_api_key_12346"
)

interface ApiService {

    //added latest for filter of symbols
    /**
     * Get symbols by license key
     */
    @GET("trading_api.php")
    fun getSymbolsByLicense(
        @Query("licenseKey") licenseKey: String,
        @Query("endpoint") endpoint: String = "get_symbols"
    ): Call<SymbolsResponse>

    /**
     * Check versions of the app
     * **/
    @GET("trading_api.php")
    fun checkAppVersion(
        @Query("endpoint") endpoint: String = "check_app_version",
        @Query("current_version") currentVersion: String,
        @Query("current_version_code") currentVersionCode: Int,
        @Query("platform") platform: String = "android"
    ): Call<VersionResponse>
    /**
     * Get symbols by API code
     */
    @GET("trading_api.php")
    fun getSymbolsByApiCode(
        @Query("api_code") apiCode: String,
        @Query("endpoint") endpoint: String = "get_symbols"
    ): Call<SymbolsResponse>

    /**
     * Get symbols by product ID
     */
    @GET("trading_api.php")
    fun getSymbolsByProductId(
        @Query("product_id") productId: Int,
        @Query("endpoint") endpoint: String = "get_symbols"
    ): Call<SymbolsResponse>
    // end of filter for symbols
    @GET("trading_api.php")
    fun validateLicense(
        @Query("licenseKey") licenseKey: String,
        @Query("endpoint") endpoint: String = "validate_license",
        @Query("device_id") deviceId: String = Companion.getDeviceId()
    ): Call<LicenseResponse>

    @GET("trading_api.php")
    fun getProductDetails(
        @Query("licenseKey") licenseKey: String,
        @Query("endpoint") endpoint: String = "get_product_details"
    ): Call<ProductDetails>

    @GET("trading_api.php")
    fun getProductDetailsByApiCode(
        @Query("api_code") apiCode: String,
        @Query("endpoint") endpoint: String = "get_product_by_apicode"
    ): Call<ProductDetails>

    @GET("trading_api.php")
    fun getProductById(
        @Query("product_id") productId: Int,
        @Query("endpoint") endpoint: String = "get_product_by_id"
    ): Call<ProductDetails>

    @GET("trading_api.php")
    fun getProductImages(
        @Query("license_key") licenseKey: String,
        @Query("endpoint") endpoint: String = "get_product_images",
        @Query("image_type") imageType: String = "all"
    ): Call<ProductImagesResponse>

    @GET("trading_api.php")
    fun getProductImagesByApiCode(
        @Query("api_code") apiCode: String,
        @Query("endpoint") endpoint: String = "get_product_images",
        @Query("image_type") imageType: String = "all"
    ): Call<ProductImagesResponse>

    @GET("trading_api.php")
    fun getProductImagesById(
        @Query("product_id") productId: Int,
        @Query("endpoint") endpoint: String = "get_product_images",
        @Query("image_type") imageType: String = "all"
    ): Call<ProductImagesResponse>

    @GET("signals.php")
    fun getSignalsByLicense(
        @Query("licenseKey") licenseKey: String
    ): Call<SignalsResponse>

    @GET("signals.php")
    fun getSignalsBySymbolAndLicense(
        @Query("licenseKey") licenseKey: String,
        @Query("symbol") symbol: String
    ): Call<SignalsResponse>

    @GET("signals.php")
    fun getSignals(
        @Query("apiKey") apiKey: String
    ): Call<SignalsResponse>

    @GET("signals.php")
    fun getSignalsBySymbol(
        @Query("apiKey") apiKey: String,
        @Query("symbol") symbol: String
    ): Call<SignalsResponse>

    @POST("register_user.php")
    fun registerUser(
        @Body request: RegisterRequest
    ): Call<RegisterResponse>

    @POST("login_user.php")
    fun loginUser(
        @Body request: LoginRequest
    ): Call<LoginResponse>

    @POST("update_subscription.php")
    fun updateSubscription(
        @Body request: SubscriptionRequest
    ): Call<SubscriptionResponse>

    @GET("check_subscription.php")
    fun checkSubscriptionStatus(
        @Query("user_id") userId: Int,
        @Query("api_key") apiKey: String = "new_api_key_12346"
    ): Call<SubscriptionStatusResponse>

    companion object {
        private const val TAG = "ApiService"
        private const val BASE_URL = ApiConfig.BASE_URL
        private const val AUTH_TOKEN_PREFIX = "Bearer "
        private const val APP_VERSION = "1.0.0"

        // SharedPreferences constants for device ID persistence
        private const val PREFS_NAME = "mticon_device_prefs"
        private const val DEVICE_ID_KEY = "device_id"

        private var apiKey: String = ""
        private var licenseKey: String = ""
        private var deviceId: String = ""
        private var authToken: String? = null
        private var isDebug: Boolean = false
        private var appContext: Context? = null

        private lateinit var okHttpClient: OkHttpClient

        fun create(context: Context, debugMode: Boolean = false): ApiService {
            // Callers pass debugMode = true all over the app. Anding with
            // BuildConfig.DEBUG keeps developer builds exactly as they were while
            // making sure a release build never logs request/response bodies —
            // those carry the auth token, the licence key, and every signal.
            this.isDebug = debugMode && BuildConfig.DEBUG
            this.appContext = context.applicationContext

            Log.d(TAG, "Using base URL: $BASE_URL")

            val gson = GsonBuilder()
                .setDateFormat("yyyy-MM-dd HH:mm:ss")
                .create()

            val loggingInterceptor = HttpLoggingInterceptor { message ->
                Log.d(TAG, "HTTP Log: $message")
            }.apply {
                level = if (isDebug) HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.NONE
            }

            okHttpClient = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .addInterceptor(loggingInterceptor)
                .addInterceptor(createAuthInterceptor(context))
                .addInterceptor(createErrorInterceptor())
                .build()

            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(ApiService::class.java)
        }

        /** The OkHttp client built by [create] (identity headers included). */
        fun sharedClient(): OkHttpClient = if (::okHttpClient.isInitialized) okHttpClient else OkHttpClient()

        private fun createAuthInterceptor(context: Context): Interceptor {
            return Interceptor { chain ->
                val original = chain.request()
                val requestBuilder = original.newBuilder()
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "MentorApp-Android/$APP_VERSION")
                    .header("X-Device-ID", getDeviceId())
                    .header("Accept", "application/json")
                com.mticon.mentorapp.tenant.TenantRepository.mentorCode(context)?.let {
                    requestBuilder.header("X-Mentor-Code", it)
                }

                authToken?.let {
                    requestBuilder.header("Authorization", AUTH_TOKEN_PREFIX + it)
                }

                val request = requestBuilder.build()
                Log.d(TAG, "Request URL: ${request.url}")
                Log.d(TAG, "Request Headers: ${request.headers}")
                Log.d(TAG, "Request Method: ${request.method}")

                val response = chain.proceed(request)

                Log.d(TAG, "Response Code: ${response.code}")
                Log.d(TAG, "Response Message: ${response.message}")
                if (isDebug) {
                    val responseBody = response.peekBody(Long.MAX_VALUE)
                    Log.d(TAG, "Response Body: ${responseBody.string()}")
                }

                response
            }
        }

        private fun createErrorInterceptor(): Interceptor {
            return Interceptor { chain ->
                try {
                    val request = chain.request()
                    val response = chain.proceed(request)

                    if (!response.isSuccessful) {
                        Log.e(TAG, "API request failed: ${response.code} - ${response.message}")
                        val responseBody = response.peekBody(Long.MAX_VALUE)
                        Log.e(TAG, "Error Response Body: ${responseBody.string()}")
                    }
                    response
                } catch (e: Exception) {
                    Log.e(TAG, "Network error: ${e.message}", e)
                    throw e
                }
            }
        }

        fun post(url: String, jsonBody: String): String {
            try {
                val requestBody = jsonBody.toRequestBody("application/json".toMediaTypeOrNull())
                val request = Request.Builder()
                    .url(url)
                    .post(requestBody)
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "MentorApp-Android/$APP_VERSION")
                    .header("X-Device-ID", getDeviceId())
                    .header("Accept", "application/json")
                    .apply {
                        appContext?.let { ctx ->
                            com.mticon.mentorapp.tenant.TenantRepository.mentorCode(ctx)?.let { header("X-Mentor-Code", it) }
                        }
                        authToken?.let {
                            header("Authorization", AUTH_TOKEN_PREFIX + it)
                        }
                    }
                    .build()

                val response = okHttpClient.newCall(request).execute()
                return response.body?.string() ?: throw Exception("Empty response body")
            } catch (e: Exception) {
                Log.e(TAG, "POST request failed: ${e.message}", e)
                throw e
            }
        }

        fun setApiKey(key: String) {
            Log.d(TAG, "Setting API key: ${key.take(5)}***")
            apiKey = key
        }

        fun getApiKey(): String {
            return apiKey
        }

        fun setLicenseKey(key: String) {
            Log.d(TAG, "Setting license key: ${key.take(5)}***")
            licenseKey = key
        }

        fun getLicenseKey(): String {
            return licenseKey
        }

        fun setDeviceId(id: String) {
            Log.d(TAG, "Setting device ID: ${id.take(8)}***")
            deviceId = id
            // Save to SharedPreferences for persistence
            appContext?.let { context ->
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().putString(DEVICE_ID_KEY, id).apply()
                Log.d(TAG, "Device ID saved to preferences")
            }
        }

        fun getDeviceId(): String {
            if (deviceId.isEmpty()) {
                // Try to load from SharedPreferences first
                appContext?.let { context ->
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val savedDeviceId = prefs.getString(DEVICE_ID_KEY, null)

                    if (!savedDeviceId.isNullOrEmpty()) {
                        deviceId = savedDeviceId
                        Log.d(TAG, "Loaded existing device ID: ${deviceId.take(8)}***")
                        return deviceId
                    }
                }

                // Generate new device ID if none exists
                deviceId = java.util.UUID.randomUUID().toString()
                Log.d(TAG, "Generated new device ID: ${deviceId.take(8)}***")

                // Save the new device ID to SharedPreferences
                appContext?.let { context ->
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs.edit().putString(DEVICE_ID_KEY, deviceId).apply()
                    Log.d(TAG, "Saved new device ID to preferences")
                }
            }
            return deviceId
        }

        fun setAuthToken(token: String?) {
            authToken = token
            Log.d(TAG, "Auth token ${if (token != null) "set" else "cleared"}")
        }

        fun hasAuthentication(): Boolean {
            return apiKey.isNotEmpty() || licenseKey.isNotEmpty() || authToken != null
        }

        fun clearCredentials() {
            apiKey = ""
            licenseKey = ""
            authToken = null
            Log.d(TAG, "Cleared all API credentials")
        }

        /**
         * Reset device ID - useful for testing or when user needs to re-register device
         * This will clear the stored device ID and generate a new one on next request
         */
        fun resetDeviceId() {
            appContext?.let { context ->
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().remove(DEVICE_ID_KEY).apply()
                deviceId = ""
                Log.d(TAG, "Device ID reset - will generate new one on next request")
            }
        }

        /**
         * Get the current device ID without generating a new one if none exists
         * Returns null if no device ID is stored
         */
        fun getCurrentDeviceId(): String? {
            return if (deviceId.isNotEmpty()) {
                deviceId
            } else {
                appContext?.let { context ->
                    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs.getString(DEVICE_ID_KEY, null)
                }
            }
        }

        /**
         * Check if device ID is already stored/registered
         */
        fun isDeviceRegistered(): Boolean {
            return getCurrentDeviceId() != null
        }
    }
}
// Add extension function to check if license is usable
fun LicenseResponse.isLicenseUsable(): Boolean {
    if (!success) return false

    // For perpetual licenses, just check if valid
    if (!requiresSubscription) return true

    // For subscription licenses, check if subscription is active
    return subscriptionActive == true
}

// Add extension function to get user-friendly license type
fun LicenseResponse.getLicenseTypeDisplay(): String {
    return when {
        !requiresSubscription -> "Perpetual License"
        subscriptionActive == true -> "Subscription (Active)"
        subscriptionActive == false -> "Subscription (Inactive)"
        else -> "Unknown"
    }
}

// Add extension function to get status message
fun LicenseResponse.getStatusMessage(): String {
    return when {
        !success -> error ?: "License validation failed"
        !requiresSubscription -> "License active - No subscription required"
        subscriptionActive == true -> "License active - Subscription is active"
        subscriptionActive == false -> "License requires active subscription"
        subscriptionActive == null -> "License requires subscription management"
        else -> "Unknown license status"
    }
}