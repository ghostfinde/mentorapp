package com.mticon.mentorapp.utils

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Implementation of screen capture and UI detection for overlay automation
 * This uses MediaProjection API to capture screen content for analysis
 */
class UIDetectionHelper(
    private val context: Context,
    private val callback: UIDetectionCallback
) {
    private val TAG = "UIDetectionHelper"

    // Media projection components
    private var mediaProjectionManager: MediaProjectionManager? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    // Screen metrics
    private var screenDensity = 0
    private var screenWidth = 0
    private var screenHeight = 0

    // UI element detection results
    private val detectedElements = mutableMapOf<String, Rect>()

    // Handler for background processing
    private val handler = Handler(HandlerThread("UIDetectionThread").apply { start() }.looper)

    // Interface for callbacks
    interface UIDetectionCallback {
        fun onUIElementsDetected(elements: Map<String, Rect>)
        fun onDetectionError(message: String)
    }

    init {
        // Initialize screen metrics
        val displayMetrics = DisplayMetrics()
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager.defaultDisplay.getMetrics(displayMetrics)
        screenDensity = displayMetrics.densityDpi
        screenWidth = displayMetrics.widthPixels
        screenHeight = displayMetrics.heightPixels

        // Initialize media projection manager
        mediaProjectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    /**
     * Start screen capture with the projection result from activity
     */
    fun startScreenCapture(resultCode: Int, data: Intent) {
        try {
            mediaProjection = mediaProjectionManager?.getMediaProjection(resultCode, data)

            if (mediaProjection == null) {
                callback.onDetectionError("Unable to get media projection")
                return
            }

            // Setup image reader for screen capture
            imageReader = ImageReader.newInstance(
                screenWidth, screenHeight, PixelFormat.RGBA_8888, 2
            )

            // Create virtual display to capture screen content
            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "ScreenCapture",
                screenWidth, screenHeight, screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface, null, handler
            )

            // Start capturing frames
            imageReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage()
                if (image != null) {
                    processScreenCapture(image)
                    image.close()
                }
            }, handler)

        } catch (e: Exception) {
            Log.e(TAG, "Error starting screen capture: ${e.message}")
            callback.onDetectionError("Error starting screen capture: ${e.message}")
        }
    }

    /**
     * Process the captured screen image to detect UI elements
     */
    private fun processScreenCapture(image: Image) {
        try {
            // Convert Image to Bitmap for processing
            val bitmap = imageToBitmap(image)

            // Run UI element detection on the bitmap
            detectUIElements(bitmap)

            // Cleanup
            bitmap.recycle()

        } catch (e: Exception) {
            Log.e(TAG, "Error processing screen capture: ${e.message}")
        }
    }

    /**
     * Convert Image to Bitmap for processing
     */
    private fun imageToBitmap(image: Image): Bitmap {
        val planes = image.planes
        val buffer = planes[0].buffer
        val pixelStride = planes[0].pixelStride
        val rowStride = planes[0].rowStride
        val rowPadding = rowStride - pixelStride * image.width

        val bitmap = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888
        )
        bitmap.copyPixelsFromBuffer(buffer)
        return bitmap
    }

    /**
     * Detect UI elements in the captured screen
     * This implementation uses color detection and basic UI heuristics
     */
    private fun detectUIElements(bitmap: Bitmap) {
        // Clear previous results
        detectedElements.clear()

        // Example implementation using color detection for buttons
        // Real implementation would use more sophisticated techniques like ML

        // Detect green buy button (simplified)
        val buyButton = detectButtonByColor(bitmap, Color.GREEN, "buy_button")
        if (buyButton != null) {
            detectedElements["buy_button"] = buyButton
        }

        // Detect red sell button (simplified)
        val sellButton = detectButtonByColor(bitmap, Color.RED, "sell_button")
        if (sellButton != null) {
            detectedElements["sell_button"] = sellButton
        }

        // Detect input fields (simplified)
        detectInputFields(bitmap)

        // Notify results
        if (detectedElements.isNotEmpty()) {
            callback.onUIElementsDetected(detectedElements)
        }
    }

    /**
     * Detect buttons by their dominant color
     */
    private fun detectButtonByColor(bitmap: Bitmap, targetColor: Int, elementName: String): Rect? {
        val width = bitmap.width
        val height = bitmap.height

        // For a real implementation, this would use more sophisticated algorithms
        // This is a simplified example that scans for color regions

        // Variables to track potential button region
        var minX = width
        var minY = height
        var maxX = 0
        var maxY = 0
        var found = false

        // Sample the bitmap at intervals for efficiency
        val sampleStep = 10
        for (y in 0 until height step sampleStep) {
            for (x in 0 until width step sampleStep) {
                val pixel = bitmap.getPixel(x, y)

                // Check if pixel color is close to target color
                if (isColorSimilar(pixel, targetColor)) {
                    minX = min(minX, x)
                    minY = min(minY, y)
                    maxX = max(maxX, x)
                    maxY = max(maxY, y)
                    found = true
                }
            }
        }

        // If we found matching pixels, create a rectangle
        return if (found) {
            // Expand slightly to ensure we cover the whole button
            Rect(
                max(0, minX - sampleStep),
                max(0, minY - sampleStep),
                min(width, maxX + sampleStep),
                min(height, maxY + sampleStep)
            )
        } else null
    }

    /**
     * Check if two colors are similar
     */
    private fun isColorSimilar(color1: Int, color2: Int): Boolean {
        val r1 = Color.red(color1)
        val g1 = Color.green(color1)
        val b1 = Color.blue(color1)

        val r2 = Color.red(color2)
        val g2 = Color.green(color2)
        val b2 = Color.blue(color2)

        // Calculate color distance (simplified)
        val distance = sqrt(
            (r1 - r2).toDouble().pow(2) +
                    (g1 - g2).toDouble().pow(2) +
                    (b1 - b2).toDouble().pow(2)
        )

        // Consider colors similar if distance is below threshold
        return distance < 50
    }

    /**
     * Detect input fields (simplified implementation)
     */
    private fun detectInputFields(bitmap: Bitmap) {
        // In a real implementation, this would use edge detection, OCR,
        // or ML techniques to identify input fields

        // For demo purposes, we'll just set some hard-coded regions
        detectedElements["symbol_search"] = Rect(50, 100, 200, 150)
        detectedElements["volume_input"] = Rect(300, 400, 450, 450)
    }

    /**
     * Stop screen capture and release resources
     */
    fun stopScreenCapture() {
        try {
            imageReader?.setOnImageAvailableListener(null, null)
            virtualDisplay?.release()
            mediaProjection?.stop()

            virtualDisplay = null
            mediaProjection = null

            handler.removeCallbacksAndMessages(null)
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping screen capture: ${e.message}")
        }
    }
}