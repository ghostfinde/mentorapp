package com.mticon.mentorapp.api

import android.content.Context
import android.util.Log
import com.mticon.mentorapp.api.models.Signal
import com.mticon.mentorapp.utils.LicenseValidator
import com.mticon.mentorapp.utils.SymbolsManager
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.text.SimpleDateFormat
import java.util.*
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

// Interface for signal callback
interface SignalCallback {
    fun onNewSignal(signal: Signal)
    fun onError(message: String)
}

// Signal Listener Class
class SignalListener(
    private val context: Context,
    private val callback: SignalCallback,
    private var productName: String
) {
    private val TAG = "SignalListener"
    private val apiService = ApiService.create(context)
    private val symbolsManager = SymbolsManager(context)

    private var apiKey: String? = null
    private var lastSignalId: Long = 0
    private val knownSignalIds = mutableSetOf<Long>()
    private var scheduler: ScheduledExecutorService? = null
    private var isRunning = false
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private var consecutiveFailures = 0
    private val MAX_CONSECUTIVE_FAILURES = 5

    init {
        Log.d(TAG, "Initializing SignalListener with productName: '$productName' (length: ${productName.length})")
        try {
            val licenseValidator = LicenseValidator(context)
            apiKey = licenseValidator.getApiCode() ?: ApiService.getApiKey()
            if (!apiKey.isNullOrEmpty()) {
                ApiService.setApiKey(apiKey!!)
                Log.d(TAG, "Initialized with API key: ${apiKey!!.take(5)}***, listening for productName: '$productName'")
            } else {
                Log.w(TAG, "No API key available during initialization, productName: '$productName'")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing with license validator: ${e.message}, productName: '$productName'", e)
        }
    }

    fun setApiKey(newApiKey: String) {
        this.apiKey = newApiKey
        ApiService.setApiKey(newApiKey)
        Log.d(TAG, "API key updated: ${newApiKey.take(5)}***, listening for productName: '$productName'")
    }

    fun updateProductName(newProductName: String) {
        val previousProductName = this.productName
        this.productName = newProductName.trim().takeIf { it.isNotEmpty() } ?: "Trading Robot"
        Log.d(TAG, "Updated productName from '$previousProductName' to '$this.productName'")
    }

    private fun isSignalAllowed(signal: Signal): Boolean {
        // Normalize comment and productName for comparison
        val signalComment = signal.comment?.trim()?.replace(Regex("[\\p{Cntrl}\\s]+"), " ") ?: ""
        val expectedProductName = productName.trim().replace(Regex("[\\p{Cntrl}\\s]+"), " ")

        // Log comment details
        Log.d(TAG, "Checking signal comment: '$signalComment' (length: ${signalComment.length}) against productName: '$expectedProductName' (length: ${expectedProductName.length})")

        // Check if signal's comment matches the productName (case-insensitive)
        if (signalComment.isEmpty() || !signalComment.equals(expectedProductName, ignoreCase = true)) {
            Log.w(TAG, "Signal filtered out: comment='$signalComment' does not match productName='$expectedProductName'")
            return false
        }
        Log.d(TAG, "Signal passed comment filter: comment='$signalComment' matches productName='$expectedProductName'")

        // Check symbol preferences
        val useAllSymbols = symbolsManager.getUseAllSymbols()
        Log.d(TAG, "Checking symbol: ${signal.symbol}, useAllSymbols=$useAllSymbols, productName: '$productName'")
        if (!useAllSymbols) {
            val isAllowed = symbolsManager.isSymbolSelected(signal.symbol)
            Log.d(TAG, "Symbol ${signal.symbol} allowed: $isAllowed, productName: '$productName'")
            if (!isAllowed) {
                Log.w(TAG, "Signal filtered out: symbol=${signal.symbol} not selected in user preferences, productName: '$productName'")
                return false
            }
        }
        Log.d(TAG, "Signal passed symbol filter: symbol=${signal.symbol}, productName: '$productName'")
        return true
    }

    private fun adjustLotSize(signal: Signal): Signal {
        Log.d(TAG, "Adjusting lot size for signal ID=${signal.id}, symbol=${signal.symbol}, current lots=${signal.lots}, productName: '$productName'")
        val lotSize = symbolsManager.getLotSizeForSymbol(signal.symbol, null, signal)
        if (lotSize != null && lotSize != signal.lots) {
            Log.d(TAG, "Adjusted lot size for ${signal.symbol} from ${signal.lots} to $lotSize, productName: '$productName'")
            return signal.copy(lots = lotSize)
        }
        Log.d(TAG, "Kept original lot size for ${signal.symbol}: ${signal.lots}, productName: '$productName'")
        return signal
    }

    @Synchronized
    private fun updateSignalTracking(signalId: Long) {
        Log.d(TAG, "Updating signal tracking: signalId=$signalId, lastSignalId=$lastSignalId, productName: '$productName'")
        if (signalId > lastSignalId) {
            lastSignalId = signalId
        }
        knownSignalIds.add(signalId)
        Log.d(TAG, "Known signal IDs: ${knownSignalIds.size}, latest ID: $lastSignalId, productName: '$productName'")
    }

    @Synchronized
    private fun isKnownSignal(signalId: Long): Boolean {
        val isKnown = knownSignalIds.contains(signalId)
        Log.d(TAG, "Checking if signal ID=$signalId is known: $isKnown, productName: '$productName'")
        return isKnown
    }

    fun startListening(intervalSeconds: Int = 5) {
        if (isRunning) {
            Log.w(TAG, "Signal listener already running, productName: '$productName'")
            return
        }

        val currentApiKey = apiKey ?: ApiService.getApiKey()
        if (currentApiKey.isNullOrEmpty()) {
            Log.e(TAG, "No API key available, cannot start listener, productName: '$productName'")
            callback.onError("Authentication error: No API key available")
            return
        }

        Log.d(TAG, "Starting signal listener with API key: ${currentApiKey.take(5)}***, interval: $intervalSeconds seconds, productName: '$productName'")
        isRunning = true
        consecutiveFailures = 0

        fetchInitialSignals()

        scheduler = Executors.newSingleThreadScheduledExecutor()
        scheduler?.scheduleAtFixedRate({
            fetchSignals()
        }, intervalSeconds.toLong(), intervalSeconds.toLong(), TimeUnit.SECONDS)
        Log.d(TAG, "Scheduled signal polling every $intervalSeconds seconds, productName: '$productName'")
    }

    fun stopListening() {
        Log.d(TAG, "Stopping signal listener, productName: '$productName'")
        isRunning = false
        scheduler?.let { sched ->
            sched.shutdown()
            try {
                if (!sched.awaitTermination(5, TimeUnit.SECONDS)) {
                    Log.w(TAG, "Scheduler did not terminate gracefully, forcing shutdown, productName: '$productName'")
                    sched.shutdownNow()
                }
            } catch (e: InterruptedException) {
                Log.e(TAG, "Interrupted while shutting down scheduler: ${e.message}, productName: '$productName'", e)
                sched.shutdownNow()
                Thread.currentThread().interrupt()
            }
        }
        scheduler = null
        consecutiveFailures = 0
        Log.d(TAG, "Signal listener stopped, productName: '$productName'")
    }

    private fun fetchInitialSignals() {
        val currentApiKey = apiKey ?: ApiService.getApiKey()
        if (currentApiKey.isNullOrEmpty()) {
            Log.e(TAG, "No API key available for initial signals fetch, productName: '$productName'")
            callback.onError("Authentication error: No API key available")
            return
        }

        Log.d(TAG, "Fetching initial signals with API key: ${currentApiKey.take(5)}***, productName: '$productName'")

        apiService.getSignals(currentApiKey).enqueue(object : Callback<SignalsResponse> {
            override fun onResponse(call: Call<SignalsResponse>, response: Response<SignalsResponse>) {
                if (!isRunning) {
                    Log.d(TAG, "Listener stopped, ignoring initial signals response, productName: '$productName'")
                    return
                }

                Log.d(TAG, "Initial signals API response: code=${response.code()}, body=${response.body()?.toString()}, productName: '$productName'")
                if (response.isSuccessful) {
                    val signalsResponse = response.body()
                    if (signalsResponse?.success == true) {
                        val signals = signalsResponse.signals
                        Log.d(TAG, "Received ${signals.size} initial signals, productName: '$productName'")

                        synchronized(this@SignalListener) {
                            signals.forEach { signal ->
                                Log.d(TAG, "Initial signal: ID=${signal.id}, comment='${signal.comment}', symbol=${signal.symbol}, productName: '$productName'")
                                knownSignalIds.add(signal.id)
                                if (signal.id > lastSignalId) {
                                    lastSignalId = signal.id
                                }
                            }
                        }

                        Log.d(TAG, "Initialized with ${knownSignalIds.size} known signals, latest ID: $lastSignalId, productName: '$productName'")
                        consecutiveFailures = 0
                    } else {
                        val errorMsg = "API Error: Failed to get initial signals, response=${signalsResponse?.toString()}"
                        Log.e(TAG, errorMsg + ", productName: '$productName'")
                        handleError(errorMsg)
                    }
                } else {
                    val errorMsg = "API Error: ${response.code()} - ${response.message()}"
                    Log.e(TAG, errorMsg + ", productName: '$productName'")
                    if (response.code() == 401) {
                        Log.e(TAG, "Authentication error! API Key: ${currentApiKey.take(5)}***, URL: ${call.request().url}, productName: '$productName'")
                    }
                    handleError(errorMsg)
                }
            }

            override fun onFailure(call: Call<SignalsResponse>, t: Throwable) {
                if (!isRunning) {
                    Log.d(TAG, "Listener stopped, ignoring initial signals failure, productName: '$productName'")
                    return
                }
                val errorMsg = "Network Error: ${t.message}"
                Log.e(TAG, errorMsg + ", productName: '$productName'", t)
                handleError(errorMsg)
            }
        })
    }

    private fun fetchSignals() {
        val currentApiKey = apiKey ?: ApiService.getApiKey()
        if (currentApiKey.isNullOrEmpty()) {
            Log.e(TAG, "No API key available for signals fetch, productName: '$productName'")
            handleError("Authentication error: No API key available")
            return
        }

        Log.d(TAG, "Polling for new signals at ${dateFormat.format(Date())} with API key: ${currentApiKey.take(5)}***, productName: '$productName'")

        apiService.getSignals(currentApiKey).enqueue(object : Callback<SignalsResponse> {
            override fun onResponse(call: Call<SignalsResponse>, response: Response<SignalsResponse>) {
                if (!isRunning) {
                    Log.d(TAG, "Listener stopped, ignoring signals response, productName: '$productName'")
                    return
                }

                Log.d(TAG, "Signals API response: code=${response.code()}, body=${response.body()?.toString()}, productName: '$productName'")
                if (response.isSuccessful) {
                    val signalsResponse = response.body()
                    if (signalsResponse?.success == true) {
                        val signals = signalsResponse.signals
                        Log.d(TAG, "Received ${signals.size} signals in polling, productName: '$productName'")

                        signals.forEach { signal ->
                            Log.d(TAG, "Processing signal: ID=${signal.id}, comment='${signal.comment}', symbol=${signal.symbol}, type=${signal.type}, price=${signal.price}, tp=${signal.tp}, sl=${signal.sl}, lots=${signal.lots}, productName: '$productName'")
                            synchronized(this@SignalListener) {
                                if (!isKnownSignal(signal.id)) {
                                    if (isSignalAllowed(signal)) {
                                        if (isValidSignal(signal)) {
                                            val adjustedSignal = adjustLotSize(signal)
                                            updateSignalTracking(signal.id)
                                            Log.d(TAG, "Accepted signal: ID=${signal.id}, Symbol=${adjustedSignal.symbol}, Type=${adjustedSignal.type}, Price=${adjustedSignal.price}, TP=${adjustedSignal.tp}, SL=${adjustedSignal.sl}, Lots=${adjustedSignal.lots}, Comment='${adjustedSignal.comment}', productName: '$productName'")
                                            callback.onNewSignal(adjustedSignal)
                                        } else {
                                            Log.w(TAG, "Invalid signal ignored: ID=${signal.id}, Symbol=${signal.symbol}, Type=${signal.type}, Price=${signal.price}, TP=${signal.tp}, SL=${signal.sl}, Lots=${signal.lots}, productName: '$productName'")
                                        }
                                    }
                                }
                            }
                        }
                        consecutiveFailures = 0
                    } else {
                        val errorMsg = "API Error: Failed to get signals, response=${signalsResponse?.toString()}"
                        Log.e(TAG, errorMsg + ", productName: '$productName'")
                        handleError(errorMsg)
                    }
                } else {
                    val errorMsg = "API Error: ${response.code()} - ${response.message()}"
                    Log.e(TAG, errorMsg + ", productName: '$productName'")
                    if (response.code() == 401) {
                        Log.e(TAG, "Authentication error! API Key: ${currentApiKey.take(5)}***, URL: ${call.request().url}, productName: '$productName'")
                    }
                    handleError(errorMsg)
                }
            }

            override fun onFailure(call: Call<SignalsResponse>, t: Throwable) {
                if (!isRunning) {
                    Log.d(TAG, "Listener stopped, ignoring signals failure, productName: '$productName'")
                    return
                }
                val errorMsg = "Network Error: ${t.message}"
                Log.e(TAG, errorMsg + ", productName: '$productName'", t)
                handleError(errorMsg)
            }
        })
    }

    private fun isValidSignal(signal: Signal): Boolean {
        val isValid = signal.symbol.isNotEmpty() &&
                signal.type.isNotEmpty() &&
                signal.price > 0 &&
                signal.tp >= 0 &&
                signal.sl >= 0 &&
                signal.lots > 0
        Log.d(TAG, "Validating signal ID=${signal.id}: isValid=$isValid, symbol=${signal.symbol}, type=${signal.type}, price=${signal.price}, tp=${signal.tp}, sl=${signal.sl}, lots=${signal.lots}, productName: '$productName'")
        return isValid
    }

    private fun handleError(errorMsg: String) {
        consecutiveFailures++
        Log.w(TAG, "Error occurred: $errorMsg, consecutive failures: $consecutiveFailures, productName: '$productName'")
        if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
            Log.e(TAG, "Max consecutive failures ($MAX_CONSECUTIVE_FAILURES) reached, stopping listener, productName: '$productName'")
            callback.onError("Critical error: Too many consecutive failures ($errorMsg)")
            stopListening()
        } else {
            callback.onError(errorMsg)
        }
    }
}
