package com.mticon.mentorapp.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Utility class for image loading and manipulation
 */
object ImageUtils {
    private const val TAG = "ImageUtils"
    private const val DEFAULT_TIMEOUT = 15000 // 15 seconds
    private const val BASE_URL = com.mticon.mentorapp.api.ApiConfig.WEB_URL

    /**
     * Load image from any source (URL, base64, relative path)
     */
    suspend fun loadImageFromAnySource(
        context: Context,
        imageSource: String?,
        cacheDir: String? = null
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (imageSource.isNullOrEmpty()) {
            Log.d(TAG, "Image source is null or empty")
            return@withContext null
        }

        Log.d(TAG, "Loading image from: $imageSource")

        try {
            // Determine the type of image source
            when {
                // Base64 encoded image
                imageSource.startsWith("data:image") -> {
                    loadBase64Image(imageSource)
                }

                // Full URL
                imageSource.startsWith("http") -> {
                    loadImageFromUrl(imageSource)
                }

                // Relative path - construct full URL
                else -> {
                    // Clean up the path
                    val cleanPath = if (imageSource.startsWith("/")) {
                        imageSource.substring(1)
                    } else {
                        imageSource
                    }

                    // Make sure the path includes the proper directory
                    val fullUrl = if (!cleanPath.contains("uploads/")) {
                        "${BASE_URL}uploads/products/$cleanPath"
                    } else {
                        "$BASE_URL/$cleanPath"
                    }

                    Log.d(TAG, "Constructed URL: $fullUrl")
                    loadImageFromUrl(fullUrl)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading image: ${e.message}", e)
            null
        }
    }

    /**
     * Load a Base64 encoded image
     */
    private fun loadBase64Image(base64String: String): Bitmap? {
        try {
            val base64Data = base64String.substringAfter("base64,")
            val imageBytes = Base64.decode(base64Data, Base64.DEFAULT)
            return BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
        } catch (e: Exception) {
            Log.e(TAG, "Error decoding base64 image: ${e.message}")
            return null
        }
    }

    /**
     * Load an image from a URL with proper error handling and timeouts
     */
    private fun loadImageFromUrl(urlString: String): Bitmap? {
        var connection: HttpURLConnection? = null

        try {
            val url = URL(urlString)
            connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = DEFAULT_TIMEOUT
            connection.readTimeout = DEFAULT_TIMEOUT

            // Add proper headers to avoid server rejections
            connection.setRequestProperty("User-Agent", "MTIcon-AndroidApp/1.0")
            connection.setRequestProperty("Accept", "image/*")

            // First try to get content length to check if server is responding correctly
            val contentLength = connection.contentLength
            Log.d(TAG, "Image content length: $contentLength")

            if (contentLength <= 0) {
                Log.w(TAG, "Server returned invalid content length: $contentLength")
            }

            // Read all bytes into memory
            val inputStream = connection.inputStream
            val byteArrayOutputStream = ByteArrayOutputStream()

            // Buffer for reading
            val buffer = ByteArray(8192)
            var bytesRead: Int

            // Read in chunks
            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                byteArrayOutputStream.write(buffer, 0, bytesRead)
            }

            // Get all bytes
            val imageData = byteArrayOutputStream.toByteArray()

            // Close streams
            byteArrayOutputStream.close()
            inputStream.close()

            // Log success
            Log.d(TAG, "Successfully downloaded image data: ${imageData.size} bytes")

            // Check if we have valid image data
            if (imageData.isEmpty()) {
                Log.e(TAG, "Downloaded image data is empty")
                return null
            }

            // Attempt to decode the image
            val options = BitmapFactory.Options().apply {
                // Try to decode the image size first to validate it's an image
                inJustDecodeBounds = true
            }

            BitmapFactory.decodeByteArray(imageData, 0, imageData.size, options)

            // Check if we have valid image dimensions
            if (options.outWidth <= 0 || options.outHeight <= 0) {
                Log.e(TAG, "Invalid image dimensions: ${options.outWidth}x${options.outHeight}")
                return null
            }

            // Reset options and decode the actual bitmap
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeByteArray(imageData, 0, imageData.size, options)

        } catch (e: Exception) {
            Log.e(TAG, "Error loading image from URL: ${e.message}", e)
            return null
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Try various image loading methods in sequence to handle different formats
     */
    suspend fun tryMultipleImageLoadingMethods(
        context: Context,
        imageUrl: String?
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (imageUrl.isNullOrEmpty()) return@withContext null

        var bitmap: Bitmap? = null

        // Try standard loader
        bitmap = loadImageFromAnySource(context, imageUrl)
        if (bitmap != null) return@withContext bitmap

        // If failed, try alternate URL formats
        Log.d(TAG, "Standard loading failed, trying alternatives...")

        // Try direct file name approach
        val fileName = imageUrl.split("/").last()
        val alternateUrl = "${BASE_URL}uploads/products/$fileName"
        Log.d(TAG, "Trying alternate URL: $alternateUrl")

        bitmap = loadImageFromUrl(alternateUrl)
        if (bitmap != null) return@withContext bitmap

        // Last resort - try with image libraries that can handle AVIF/WEBP (would need implementation)
        // This would require adding the AVIF library dependency

        return@withContext null
    }

    /**
     * Resize bitmap to a maximum width/height while maintaining aspect ratio
     */
    fun resizeBitmap(bitmap: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
        var width = bitmap.width
        var height = bitmap.height

        val aspectRatio = width.toFloat() / height.toFloat()

        if (width > maxWidth) {
            width = maxWidth
            height = (width / aspectRatio).toInt()
        }

        if (height > maxHeight) {
            height = maxHeight
            width = (height * aspectRatio).toInt()
        }

        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }
}