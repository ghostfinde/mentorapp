package com.mticon.mentorapp.api


import android.content.Context
import android.util.Log
import com.mticon.mentorapp.models.SymbolsResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response

/**
 * Helper class for making API calls with proper error handling
 */
class ApiHelper(private val context: Context) {
    private val TAG = "ApiHelper"
    private val apiService = ApiService.create(context, debugMode = true)

    /**
     * Get symbols by API code
     */
    suspend fun getSymbolsByApiCode(apiCode: String): ApiResponse {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Getting symbols for API code: $apiCode")
                val response = apiService.getSymbolsByApiCode(apiCode).execute()
                handleSymbolsResponse(response)
            } catch (e: Exception) {
                Log.e(TAG, "Exception getting symbols by API code: ${e.message}", e)
                ApiResponse.Error("Network error: ${e.message}")
            }
        }
    }

    /**
     * Get symbols by license key
     */
    suspend fun getSymbolsByLicense(licenseKey: String): ApiResponse {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Getting symbols for license: $licenseKey")
                val response = apiService.getSymbolsByLicense(licenseKey).execute()
                handleSymbolsResponse(response)
            } catch (e: Exception) {
                Log.e(TAG, "Exception getting symbols by license: ${e.message}", e)
                ApiResponse.Error("Network error: ${e.message}")
            }
        }
    }

    /**
     * Get symbols by product ID
     */
    suspend fun getSymbolsByProductId(productId: Int): ApiResponse {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Getting symbols for product ID: $productId")
                val response = apiService.getSymbolsByProductId(productId).execute()
                handleSymbolsResponse(response)
            } catch (e: Exception) {
                Log.e(TAG, "Exception getting symbols by product ID: ${e.message}", e)
                ApiResponse.Error("Network error: ${e.message}")
            }
        }
    }

    /**
     * Helper method to handle symbols API response
     */
    private fun handleSymbolsResponse(response: Response<SymbolsResponse>): ApiResponse {
        return if (response.isSuccessful) {
            val symbolsResponse = response.body()
            if (symbolsResponse != null) {
                if (symbolsResponse.success) {
                    // Log the specific symbols received
                    val symbolNames = symbolsResponse.symbols.map { it.name }.joinToString(", ")
                    Log.d(TAG, "Successfully fetched ${symbolsResponse.symbols.size} symbols: $symbolNames")
                    ApiResponse.Success(symbolsResponse)
                } else {
                    Log.e(TAG, "API returned error: ${symbolsResponse.error}")
                    ApiResponse.Error("API error: ${symbolsResponse.error}")
                }
            } else {
                Log.e(TAG, "Empty symbols response")
                ApiResponse.Error("Empty response")
            }
        } else {
            Log.e(TAG, "Error fetching symbols: ${response.code()} - ${response.message()}")
            ApiResponse.Error("API error: ${response.code()}", response.code())
        }
    }

    /**
     * Get product images by API code
     */
    suspend fun getProductImagesByApiCode(apiCode: String): ApiResponse {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Getting product images for API code: $apiCode")
                val response = apiService.getProductImagesByApiCode(apiCode).execute()

                if (response.isSuccessful) {
                    val body = response.body()
                    if (body?.success == true) {
                        Log.d(TAG, "Successfully retrieved product images: ${body.productName}")
                        ApiResponse.Success(body)
                    } else {
                        val errorMsg = body?.error ?: "Unknown error occurred"
                        Log.e(TAG, "API error: $errorMsg")
                        ApiResponse.Error(errorMsg)
                    }
                } else {
                    val errorMsg = "Server error: ${response.code()} - ${response.message()}"
                    Log.e(TAG, errorMsg)
                    ApiResponse.Error(errorMsg, response.code())
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception getting product images: ${e.message}", e)
                ApiResponse.Error("Network error: ${e.message}")
            }
        }
    }

    /**
     * Get product images by license key
     */
    suspend fun getProductImagesByLicense(licenseKey: String): ApiResponse {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Getting product images for license: $licenseKey")
                val response = apiService.getProductImages(licenseKey).execute()

                if (response.isSuccessful) {
                    val body = response.body()
                    if (body?.success == true) {
                        Log.d(TAG, "Successfully retrieved product images: ${body.productName}")
                        ApiResponse.Success(body)
                    } else {
                        val errorMsg = body?.error ?: "Unknown error occurred"
                        Log.e(TAG, "API error: $errorMsg")
                        ApiResponse.Error(errorMsg)
                    }
                } else {
                    val errorMsg = "Server error: ${response.code()} - ${response.message()}"
                    Log.e(TAG, errorMsg)
                    ApiResponse.Error(errorMsg, response.code())
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception getting product images: ${e.message}", e)
                ApiResponse.Error("Network error: ${e.message}")
            }
        }
    }

    /**
     * Get product images by product ID
     */
    suspend fun getProductImagesById(productId: Int): ApiResponse {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Getting product images for product ID: $productId")
                val response = apiService.getProductImagesById(productId).execute()

                if (response.isSuccessful) {
                    val body = response.body()
                    if (body?.success == true) {
                        Log.d(TAG, "Successfully retrieved product images: ${body.productName}")
                        ApiResponse.Success(body)
                    } else {
                        val errorMsg = body?.error ?: "Unknown error occurred"
                        Log.e(TAG, "API error: $errorMsg")
                        ApiResponse.Error(errorMsg)
                    }
                } else {
                    val errorMsg = "Server error: ${response.code()} - ${response.message()}"
                    Log.e(TAG, errorMsg)
                    ApiResponse.Error(errorMsg, response.code())
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception getting product images: ${e.message}", e)
                ApiResponse.Error("Network error: ${e.message}")
            }
        }
    }

    /**
     * Validate license key
     */
    suspend fun validateLicense(licenseKey: String): ApiResponse {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Validating license: $licenseKey")
                val deviceId = ApiService.getDeviceId()
                val response = apiService.validateLicense(licenseKey, deviceId = deviceId).execute()

                if (response.isSuccessful) {
                    val body = response.body()
                    if (body?.success == true) {
                        Log.d(TAG, "License validation successful: ${body.productName}")
                        // Store the license key for future use
                        ApiService.setLicenseKey(licenseKey)
                        body.apiCode?.let { ApiService.setApiKey(it) }
                        ApiResponse.Success(body)
                    } else {
                        val errorMsg = body?.error ?: "Unknown error occurred"
                        Log.e(TAG, "License validation error: $errorMsg")
                        ApiResponse.Error(errorMsg)
                    }
                } else {
                    val errorMsg = "Server error: ${response.code()} - ${response.message()}"
                    Log.e(TAG, errorMsg)
                    ApiResponse.Error(errorMsg, response.code())
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception validating license: ${e.message}", e)
                ApiResponse.Error("Network error: ${e.message}")
            }
        }
    }
    suspend fun getSignalsByApiCode(apiCode: String): ApiResponse {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "Getting signals for API code: $apiCode")
                val response = apiService.getSignals(apiCode).execute()
                val signalsResponse = response.body()
                if (signalsResponse?.success == true) {
                    val signals = signalsResponse.signals
                    Log.d(TAG, "Successfully fetched ${signals.size} signals: ${signals.joinToString { it.symbol }}")
                    ApiResponse.Success(signals)
                } else {
                    ApiResponse.Error(signalsResponse?.error ?: "Unknown error")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Exception getting signals by API code: ${e.message}", e)
                ApiResponse.Error("Network error: ${e.message}")
            }
        }
    }
}