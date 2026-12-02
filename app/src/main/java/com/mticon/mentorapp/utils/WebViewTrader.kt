package com.mticon.mentorapp.utils
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import com.mticon.mentorapp.api.models.Signal
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import org.json.JSONObject
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import androidx.annotation.RequiresApi

/**
 * Callback interface for WebViewTrader operations
 */
interface WebViewTraderCallback {
    fun onLoginSuccess()
    fun onLoginFailure(errorMessage: String)
    fun onTradeSuccess(message: String)
    fun onTradeFailure(errorMessage: String)
}

/**
 * WebViewTrader class to automate trading operations in MT4/MT5 web terminals
 */
@RequiresApi(Build.VERSION_CODES.O)
class WebViewTrader(
    private val webView: WebView,
    private val credentials: TradingCredentials,
    private var callback: WebViewTraderCallback? = null
) {
    private val TAG = "WebViewTrader"
    private val handler = Handler(Looper.getMainLooper())
    private var loginAttemptCount = 0
    private val MAX_LOGIN_ATTEMPTS = 3
    private var tradeRetryCount = 0
    private val MAX_TRADE_RETRIES = 10
    private val RETRY_DELAY_MS = 3000L
    private var isPageLoaded = false
    private var pendingSignal: Signal? = null
    private var totalTradesToExecute = 0
    private var tradesExecuted = 0
    private var isProcessingLogin = false
    private var loginRecheckAttempts = 0
    private val MAX_RECHECK_ATTEMPTS = 5
    private val PAGE_STABILITY_DELAY = 2000L
    private var lastPageLoadTime = 0L
    private var isPageStable = false
    private val MT4_DEFAULT_URL = "https://trade.mql5.com/trade"

    init {
        setupWebView()
        setupWebViewClient()
        setupJavaScriptInterface()
    }


    @RequiresApi(Build.VERSION_CODES.O)
    private fun setupWebView() {
        Log.d(TAG, "========== SETTING UP WEBVIEW ==========")
        Log.d(TAG, "Credentials Platform: ${credentials.platformType}")
        Log.d(TAG, "Credentials Server: ${credentials.server}")
        Log.d(TAG, "Credentials AccountId: ${credentials.accountId}")
        Log.d(TAG, "Credentials ServerName: ${credentials.serverName}")

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            allowContentAccess = true
            allowFileAccess = true
            databaseEnabled = true
            domStorageEnabled = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                allowUniversalAccessFromFileURLs = true
                allowFileAccessFromFileURLs = true
            }
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            cacheMode = WebSettings.LOAD_DEFAULT
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                @Suppress("DEPRECATION")
                setPluginState(WebSettings.PluginState.ON)
            }
            setGeolocationEnabled(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }
            if (credentials.platformType == "MT4") {
                userAgentString =
                    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
                Log.d(TAG, "Set macOS Chrome user agent for MT4: $userAgentString")
            } else {
                userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36"
                Log.d(TAG, "Set Windows Chrome user agent for MT5: $userAgentString")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        // ✅ DO NOT LOAD URL HERE - let loadTradingTerminal() handle it
        Log.d(TAG, "WebView configured (URL will be loaded by loadTradingTerminal())")

        webView.setWebChromeClient(object : WebChromeClient() {
            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                Log.d(TAG, "JS Alert: $message")
                result?.confirm()
                return true
            }

            override fun onJsConfirm(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                Log.d(TAG, "JS Confirm: $message")
                result?.confirm()
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                Log.d(TAG, "JS Prompt: $message, default: $defaultValue")
                result?.confirm(defaultValue)
                return true
            }
        })
        Log.d(TAG, "WebView initialized with enhanced settings for compatibility")
    }

    private fun setupWebViewClient() {
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                Log.d(TAG, "Page loading started: $url")
                isPageLoaded = false
                isPageStable = false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                Log.d(TAG, "Page loading finished: $url")
                lastPageLoadTime = System.currentTimeMillis()
                isPageLoaded = true
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({
                    if (System.currentTimeMillis() - lastPageLoadTime >= PAGE_STABILITY_DELAY && isPageLoaded && !isPageStable) {
                        Log.d(TAG, "Page load stabilized after $PAGE_STABILITY_DELAY ms")
                        isPageStable = true
                        if (!isProcessingLogin) {
                            Log.d(TAG, "Initiating login after page stabilization")
                            login()
                        }
                    }
                }, PAGE_STABILITY_DELAY)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                Log.e(TAG, "WebView error: ${error?.description}")
                isPageLoaded = false
                isPageStable = false
                callback?.onLoginFailure("WebView error: ${error?.description}")
            }
        }
    }

    private fun setupJavaScriptInterface() {
        webView.addJavascriptInterface(object : Any() {
            @JavascriptInterface
            fun onTradeSuccess(message: String) {
                handler.post {
                    Log.d(TAG, "Trade Success: $message")
                    tradeRetryCount = 0
                    tradesExecuted++
                    callback?.onTradeSuccess(message)
                    if (tradesExecuted < totalTradesToExecute) {
                        Log.d(
                            TAG,
                            "Trade $tradesExecuted/$totalTradesToExecute completed, executing next trade"
                        )
                        executeNextTrade()
                    } else {
                        Log.d(TAG, "All $totalTradesToExecute trades completed")
                        pendingSignal = null
                    }
                }
            }

            @JavascriptInterface
            fun onTradeFailure(errorMessage: String) {
                handler.post {
                    Log.e(TAG, "Trade Failure: $errorMessage")
                    tradeRetryCount = 0
                    callback?.onTradeFailure(errorMessage)
                    if (tradesExecuted < totalTradesToExecute) {
                        Log.d(
                            TAG,
                            "Trade $tradesExecuted/$totalTradesToExecute failed, retrying next trade"
                        )
                        executeNextTrade()
                    } else {
                        Log.d(TAG, "All $totalTradesToExecute trades attempted, stopping")
                        pendingSignal = null
                    }
                }
            }

            @JavascriptInterface
            fun logMessage(message: String) {
                handler.post {
                    Log.d(TAG, "JavaScript Log: $message")
                }
            }
        }, "AndroidTrader")
        Log.d(TAG, "JavaScript interface set up for trade execution")
    }

    fun loadTradingTerminal() {
        val url = if (credentials.platformType == "MT4") {
            MT4_DEFAULT_URL
        } else {
            val serverUrl = credentials.server
            if (serverUrl.startsWith("http://") || serverUrl.startsWith("https://")) {
                serverUrl
            } else if (serverUrl.contains(".") && !serverUrl.contains(" ")) {
                "https://$serverUrl"
            } else {
                "https://mt5-demo-web.deriv.com/terminal"
            }
        }

        Log.d(TAG, "========== LOADING TRADING TERMINAL ==========")
        Log.d(TAG, "Platform: ${credentials.platformType}")
        Log.d(TAG, "Server URL from credentials: ${credentials.server}")
        Log.d(TAG, "Server Name: ${credentials.serverName}")
        Log.d(TAG, "Account ID: ${credentials.accountId}")
        Log.d(TAG, "Final URL to load: $url")
        Log.d(TAG, "==============================================")

        webView.loadUrl(url)
    }

    fun login() {
        if (isProcessingLogin) {
            Log.d(TAG, "Login already in progress, skipping duplicate attempt")
            return
        }
        if (!isPageLoaded || !isPageStable) {
            Log.d(TAG, "Page not stable yet, delaying login attempt")
            handler.postDelayed({ login() }, 2000)
            return
        }
        isProcessingLogin = true
        loginAttemptCount++
        Log.d(
            TAG,
            "Step 1 - Attempting login with account: ${credentials.accountId} (Attempt $loginAttemptCount/$MAX_LOGIN_ATTEMPTS)"
        )

        if (loginAttemptCount > MAX_LOGIN_ATTEMPTS) {
            Log.e(TAG, "Maximum login attempts reached")
            callback?.onLoginFailure("Maximum login attempts reached. Please verify your credentials.")
            isProcessingLogin = false
            return
        }

        val isMT4 = webView.url?.contains("trade.mql5.com") == true ||
                credentials.platformType == "MT4"
        val isMT5 = webView.url?.contains("mt5-demo-web.deriv.com") == true ||
                (credentials.platformType == "MT5" && !isMT4)

        if (!isMT4 && !isMT5) {
            Log.e(TAG, "WebView not ready or unrecognized URL: ${webView.url}")
            handler.postDelayed({ login() }, 2000)
            isProcessingLogin = false
            return
        }

        if (isMT4) {
            loginMT4()
        } else {
            loginMT5()
        }
    }

    private fun loginMT4() {
        Log.d(TAG, "Step 2 - Executing MT4 login script with ENHANCED VERIFICATION")
        Log.d(TAG, "MT4 Credentials - Login: ${credentials.accountId}, Server: ${credentials.serverName}")

        val loginScript = """
        (function() {
            try {
                console.log('=== MT4 LOGIN SCRIPT STARTED ===');
                console.log('Login ID: ${credentials.accountId}');
                console.log('Server: ${credentials.serverName}');
                console.log('Password length: ${credentials.password.length}');
                
                // Step 1: Find all login elements
                var loginInput = document.querySelector('input#login');
                var passwordInput = document.querySelector('input#password');
                var serverInput = document.querySelector('input#server');
                var connectButton = null;
                
                // Try finding buttons with text like OK, Login, or Connect
                var allButtons = document.querySelectorAll('button, input[type="button"], input[type="submit"]');
                connectButton = Array.from(allButtons).find(function(btn) {
                    var text = (btn.textContent || btn.value || '').toLowerCase();
                    return text.includes('ok') || text.includes('login') || text.includes('connect');
                });
                
                console.log('Initial element search:',
                    'login:', !!loginInput,
                    'password:', !!passwordInput,
                    'server:', !!serverInput,
                    'button:', !!connectButton);
                
                // Fallback selectors if missing
                if (!loginInput)
                    loginInput = document.querySelector('input[type="text"][placeholder*="Login"], input[name="login"]');
                if (!passwordInput)
                    passwordInput = document.querySelector('input[type="password"], input[name="password"]');
                if (!serverInput)
                    serverInput = document.querySelector('input[type="text"][placeholder*="Server"], input[name="server"]');

                if (!connectButton) {
                    var btnCandidates = document.querySelectorAll('button, input');
                    connectButton = Array.from(btnCandidates).find(function(b) {
                        var t = (b.textContent || b.value || '').toLowerCase();
                        return t.includes('ok') || t.includes('connect') || t.includes('login');
                    });
                }

                if (!loginInput || !passwordInput || !serverInput || !connectButton) {
                    console.error('Missing required elements');
                    return JSON.stringify({ success: false, error: 'Missing required elements' });
                }

                // Step 2: Clear all fields
                loginInput.value = '';
                passwordInput.value = '';
                serverInput.value = '';

                // Step 3: Set login
                loginInput.focus();
                loginInput.value = '${credentials.accountId}';
                loginInput.dispatchEvent(new Event('input', { bubbles: true }));
                loginInput.dispatchEvent(new Event('change', { bubbles: true }));
                loginInput.blur();

                // Step 4: Set password
                setTimeout(function() {
                    passwordInput.focus();
                    passwordInput.value = '${credentials.password}';
                    passwordInput.dispatchEvent(new Event('input', { bubbles: true }));
                    passwordInput.dispatchEvent(new Event('change', { bubbles: true }));
                    passwordInput.blur();
                }, 300);

                // Step 5: Set server
                setTimeout(function() {
                    serverInput.focus();
                    serverInput.value = '${credentials.serverName}';
                    serverInput.dispatchEvent(new Event('input', { bubbles: true }));
                    serverInput.dispatchEvent(new Event('change', { bubbles: true }));
                    serverInput.blur();
                }, 600);

                // Step 6: Click OK (or Login/Connect)
                setTimeout(function() {
                    connectButton.disabled = false;
                    connectButton.click();
                    console.log('MT4 OK button clicked successfully');
                }, 1000);

                return JSON.stringify({ success: true, message: 'MT4 login attempt initiated' });
            } catch (e) {
                console.error('MT4 login error:', e);
                return JSON.stringify({ success: false, error: e.message });
            }
        })();
    """.trimIndent()

        webView.evaluateJavascript(loginScript) { result ->
            Log.d(TAG, "Step 3 - MT4 login script result: $result")
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else result

                val jsonResult = JSONObject(cleanedResult)
                val success = jsonResult.optBoolean("success", false)

                if (success) {
                    Log.d(TAG, "Step 4 - MT4 login form submitted successfully, checking login status...")
                    handler.postDelayed({
                        checkMT4LoginStatus { isLoggedIn ->
                            if (isLoggedIn) {
                                Log.d(TAG, "Step 5 - MT4 login successful")
                                callback?.onLoginSuccess()
                                executeTradeAfterLogin()
                            } else {
                                Log.e(TAG, "Step 5 - MT4 login failed, retrying...")
                                if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                                    isProcessingLogin = false
                                    login()
                                } else {
                                    callback?.onLoginFailure("MT4 login failed after all attempts")
                                }
                            }
                        }
                    }, 8000)
                } else {
                    Log.e(TAG, "Step 4 - MT4 login script failed: ${jsonResult.optString("error")}")
                    if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                        isProcessingLogin = false
                        handler.postDelayed({ login() }, 3000)
                    } else {
                        callback?.onLoginFailure("MT4 login script failed: ${jsonResult.optString("error")}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Step 4 - Error processing MT4 login result: ${e.message}")
                if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                    isProcessingLogin = false
                    handler.postDelayed({ login() }, 3000)
                } else {
                    callback?.onLoginFailure("Error processing MT4 login result: ${e.message}")
                }
            }
        }
    }

    private fun checkMT4LoginStatus(callback: (Boolean) -> Unit) {
        if (!isPageLoaded) {
            Log.d(TAG, "Page not loaded for MT4 login status check, delaying...")
            handler.postDelayed({ checkMT4LoginStatus(callback) }, 2000)
            return
        }

        Log.d(TAG, "Checking MT4 login status (Attempt $loginRecheckAttempts/$MAX_RECHECK_ATTEMPTS)")

        val checkLoginScript = """
        (function() {
            try {
                var indicators = {
                    accountPanel: document.querySelector('#accountPanel, .account-panel') !== null,
                    balanceDisplay: document.querySelector('#balance, .balance, [data-field="balance"]') !== null,
                    marketWatchPanel: document.querySelector('#marketWatchPanel, .market-watch, .symbol-list') !== null,
                    ordersPanel: document.querySelector('#historyPanel, .order-history, .trades') !== null,
                    loginFormAbsent: document.querySelector('#login, #password, #server') === null,
                    userInfo: document.body.innerText.match(/Balance:|Account:|Trading|Chart|Market|History/) !== null,
                    tradingButtons: document.querySelectorAll('button, .button, [role="button"]').length > 5
                };
                
                var confidence = 0;
                if (indicators.accountPanel) confidence += 20;
                if (indicators.balanceDisplay) confidence += 20;
                if (indicators.marketWatchPanel) confidence += 20;
                if (indicators.ordersPanel) confidence += 20;
                if (indicators.loginFormAbsent) confidence += 20;
                if (indicators.userInfo) confidence += 20;
                if (indicators.tradingButtons) confidence += 10;
                
                console.log('MT4 login check confidence:', confidence, JSON.stringify(indicators));
                
                return JSON.stringify({
                    isLoggedIn: confidence >= 40,
                    confidence: confidence,
                    indicators: indicators
                });
            } catch (e) {
                return JSON.stringify({ isLoggedIn: false, error: e.message });
            }
        })();
    """.trimIndent()

        webView.evaluateJavascript(checkLoginScript) { result ->
            Log.d(TAG, "MT4 login status check result: $result")
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else result

                val jsonResult = JSONObject(cleanedResult)
                val isLoggedIn = jsonResult.optBoolean("isLoggedIn", false)
                val confidence = jsonResult.optInt("confidence", 0)

                if (isLoggedIn) {
                    loginRecheckAttempts = 0
                    callback(true)
                } else if (loginRecheckAttempts < MAX_RECHECK_ATTEMPTS) {
                    loginRecheckAttempts++
                    handler.postDelayed({ checkMT4LoginStatus(callback) }, RETRY_DELAY_MS)
                } else {
                    loginRecheckAttempts = 0
                    callback(false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error parsing MT4 login check result: ${e.message}")
                if (loginRecheckAttempts < MAX_RECHECK_ATTEMPTS) {
                    loginRecheckAttempts++
                    handler.postDelayed({ checkMT4LoginStatus(callback) }, RETRY_DELAY_MS)
                } else {
                    loginRecheckAttempts = 0
                    callback(false)
                }
            }
        }
    }

    private fun loginMT5() {
        checkLoginStatus { isLoggedIn ->
            if (isLoggedIn) {
                Log.d(TAG, "Step 2 - User is already logged in, proceeding with trade")
                callback?.onLoginSuccess()
                executeTradeAfterLogin()
            } else {
                Log.d(TAG, "Step 2 - User not logged in, performing login")
                performLogin()
            }
            isProcessingLogin = false
        }
    }

    private fun checkLoginStatus(callback: (Boolean) -> Unit) {
        if (!isPageLoaded || !isPageStable) {
            Log.d(TAG, "Page not stable for login status check, delaying...")
            handler.postDelayed({ checkLoginStatus(callback) }, RETRY_DELAY_MS)
            return
        }

        Log.d(
            TAG,
            "Step 1 - Checking login status (Attempt $loginRecheckAttempts/$MAX_RECHECK_ATTEMPTS)"
        )
        val checkLoginScript = """
        (function() {
            try {
                var indicators = {
                    accountInTitle: document.title.includes('${credentials.accountId}'),
                    tradingButtons: Array.from(document.querySelectorAll('button, [role="button"]')).some(btn => 
                        btn.textContent.toLowerCase().includes('new order') ||
                        btn.textContent.toLowerCase().includes('symbol')),
                    balanceElement: document.body.innerText.match(/\d+\.\d{2}/) && 
                                   document.body.innerText.toLowerCase().includes('balance'),
                    searchBar: Array.from(document.querySelectorAll('input')).some(input => 
                        input.placeholder.toLowerCase().includes('search symbol')),
                    loginFormAbsent: document.querySelector('input[placeholder*="Account ID" i], input[placeholder*="Login" i], input[type="password"]') === null,
                    logoutButton: document.querySelector('[class*="logout"], [id*="logout"]') !== null,
                    chartElement: document.querySelector('[class*="chart"], [id*="chart"]') !== null
                };
                var confidence = 0;
                if (indicators.accountInTitle) confidence += 20;
                if (indicators.tradingButtons) confidence += 20;
                if (indicators.balanceElement) confidence += 20;
                if (indicators.searchBar) confidence += 20;
                if (indicators.loginFormAbsent) confidence += 20;
                if (indicators.logoutButton) confidence += 10;
                if (indicators.chartElement) confidence += 20;
                return JSON.stringify({
                    isLoggedIn: confidence >= 20,
                    confidence: confidence,
                    indicators: indicators
                });
            } catch (e) {
                return JSON.stringify({ isLoggedIn: false, error: e.message });
            }
        })();
        """.trimIndent()

        webView.evaluateJavascript(checkLoginScript) { result ->
            Log.d(TAG, "Step 2 - Raw login status result: $result")
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else {
                    result
                }
                Log.d(TAG, "Step 2 - Cleaned login status result: $cleanedResult")
                val jsonResult = JSONObject(cleanedResult)
                val isLoggedIn = jsonResult.optBoolean("isLoggedIn", false)
                val confidence = jsonResult.optInt("confidence", 0)
                Log.d(
                    TAG,
                    "Step 2 - Parsed login status: isLoggedIn=$isLoggedIn, confidence=$confidence"
                )
                if (isLoggedIn || confidence >= 20) {
                    loginRecheckAttempts = 0
                    callback(true)
                } else if (loginRecheckAttempts < MAX_RECHECK_ATTEMPTS) {
                    Log.d(TAG, "Step 3 - Login confidence too low ($confidence), rechecking...")
                    loginRecheckAttempts++
                    handler.postDelayed({
                        checkLoginStatus(callback)
                    }, RETRY_DELAY_MS)
                } else {
                    Log.d(TAG, "Step 3 - Login not confirmed after $MAX_RECHECK_ATTEMPTS attempts")
                    loginRecheckAttempts = 0
                    callback(false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Step 2 - Error parsing login check result: ${e.message}")
                if (loginRecheckAttempts < MAX_RECHECK_ATTEMPTS) {
                    Log.d(
                        TAG,
                        "Step 3 - Rechecking due to parsing error (Attempt $loginRecheckAttempts/$MAX_RECHECK_ATTEMPTS)"
                    )
                    loginRecheckAttempts++
                    handler.postDelayed({
                        checkLoginStatus(callback)
                    }, RETRY_DELAY_MS)
                } else {
                    Log.d(
                        TAG,
                        "Step 3 - Login check failed after $MAX_RECHECK_ATTEMPTS attempts due to parsing error"
                    )
                    loginRecheckAttempts = 0
                    callback(false)
                }
            }
        }
    }

    private fun performLogin() {
        Log.d(TAG, "Step 3 - Executing login script")
        val loginScript = """
        (function() {
            try {
                var elements = {
                    login: document.querySelector('input[placeholder*="Account ID" i], input[placeholder*="Login" i], input[name*="login" i]'),
                    password: document.querySelector('input[type="password"], input[placeholder*="Password" i], input[name*="password" i]'),
                    server: document.querySelector('input[placeholder*="Server" i], input[name*="server" i], select[name*="server" i]'),
                    connectButton: Array.from(document.querySelectorAll('button')).find(btn => 
                        btn.textContent.toLowerCase().includes('connect') || 
                        btn.textContent.toLowerCase().includes('login') || 
                        btn.textContent.toLowerCase().includes('sign in') || 
                        btn.textContent.toLowerCase().includes('submit'))
                };
                console.log('Found elements:', JSON.stringify(elements));
                if (!elements.login || !elements.password || !elements.connectButton) {
                    return JSON.stringify({
                        success: false,
                        error: 'Missing required elements: ' + 
                               (!elements.login ? 'login ' : '') +
                               (!elements.password ? 'password ' : '') +
                               (!elements.connectButton ? 'connect button' : '')
                    });
                }
                elements.login.focus();
                elements.login.value = '${credentials.accountId}';
                elements.login.dispatchEvent(new Event('input', { bubbles: true }));
                elements.password.focus();
                elements.password.value = '${credentials.password}';
                elements.password.dispatchEvent(new Event('input', { bubbles: true }));
                if (elements.server && '${credentials.server}'.length > 0) {
                    elements.server.focus();
                    elements.server.value = '${credentials.server}';
                    elements.server.dispatchEvent(new Event('input', { bubbles: true }));
                }
                elements.connectButton.click();
                return JSON.stringify({ success: true, message: 'Login attempt initiated' });
            } catch (e) {
                console.error('Login error:', e);
                return JSON.stringify({ success: false, error: 'Exception: ' + e.message });
            }
        })();
        """.trimIndent()

        webView.evaluateJavascript(loginScript) { result ->
            Log.d(TAG, "Step 4 - Raw login script result: $result")
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else {
                    result
                }
                Log.d(TAG, "Step 4 - Cleaned login script result: $cleanedResult")
                val jsonResult = JSONObject(cleanedResult)
                val success = jsonResult.optBoolean("success", false)
                if (success) {
                    Log.d(
                        TAG,
                        "Step 5 - Login form submitted, waiting for page to reload and recheck..."
                    )
                    handler.postDelayed({
                        checkLoginStatus { isLoggedIn ->
                            if (isLoggedIn) {
                                Log.d(
                                    TAG,
                                    "Step 6 - Login successful after recheck, proceeding with trade"
                                )
                                callback?.onLoginSuccess()
                                executeTradeAfterLogin()
                            } else {
                                Log.e(TAG, "Step 6 - Login failed after recheck")
                                if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                                    login()
                                } else {
                                    callback?.onLoginFailure("Login failed after all attempts")
                                }
                            }
                        }
                    }, 5000L)
                } else {
                    Log.e(TAG, "Step 5 - Login script failed: ${jsonResult.optString("error")}")
                    if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                        handler.postDelayed({ login() }, 3000)
                    } else {
                        callback?.onLoginFailure("Login script failed: ${jsonResult.optString("error")}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Step 5 - Error processing login result: ${e.message}")
                if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                    handler.postDelayed({ login() }, 3000)
                } else {
                    callback?.onLoginFailure("Error processing login result: ${e.message}")
                }
            }
        }
    }

    fun executeTrade(signal: Signal, totalTrades: Int) {
        Log.d(TAG, "Initiating $totalTrades trade(s) with signal: $signal")
        pendingSignal = signal
        totalTradesToExecute = totalTrades.coerceIn(1, 100) // Ensure reasonable bounds
        tradesExecuted = 0
        if (isPageLoaded && isPageStable) {
            Log.d(TAG, "Page already loaded and stable, proceeding with login check")
            login()
        } else {
            Log.d(TAG, "Page not loaded or not stable, loading terminal")
            loadTradingTerminal()
        }
    }

    private fun executeTradeAfterLogin() {
        val signal = pendingSignal
        if (signal == null) {
            Log.e(TAG, "No pending signal to execute trade")
            callback?.onTradeFailure("No pending signal to execute trade")
            return
        }

        if (totalTradesToExecute <= 0) {
            Log.e(TAG, "Invalid number of trades to execute: $totalTradesToExecute")
            callback?.onTradeFailure("Invalid number of trades: $totalTradesToExecute")
            return
        }

        Log.d(TAG, "Starting execution of $totalTradesToExecute trade(s) for signal: $signal")
        executeNextTrade()
    }

    private fun executeNextTrade() {
        val signal = pendingSignal ?: return
        if (tradesExecuted >= totalTradesToExecute) {
            Log.d(TAG, "All $totalTradesToExecute trades completed or attempted")
            pendingSignal = null
            return
        }

        if (tradeRetryCount >= MAX_TRADE_RETRIES) {
            Log.e(
                TAG,
                "Max trade retries ($MAX_TRADE_RETRIES) reached for trade ${tradesExecuted + 1}, proceeding to next trade"
            )
            tradeRetryCount = 0
            callback?.onTradeSuccess("Trade ${tradesExecuted + 1}/$totalTradesToExecute skipped after max retries")
            tradesExecuted++
            executeNextTrade()
            return
        }

        tradeRetryCount++
        Log.d(
            TAG,
            "Step 7 - Executing trade ${tradesExecuted + 1}/$totalTradesToExecute, attempt $tradeRetryCount/$MAX_TRADE_RETRIES for signal: $signal"
        )

        val isMT5 = webView.url?.contains("mt5-demo-web.deriv.com") == true
        val isMT4 = webView.url?.contains("trade.mql5.com") == true ||
                credentials.platformType == "MT4"

        val tradeScript = if (isMT4 || credentials.platformType == "MT4") {
            createImprovedMT4TradingScript(signal)
        } else {
            createImprovedMT5TradingScript(signal)
        }

        webView.evaluateJavascript(tradeScript) { result ->
            Log.d(TAG, "Step 8 - Trade execution result: $result")
            // JavascriptInterface handles everything - don't duplicate!
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else { result }
                Log.d(TAG, "JavaScript return value: $cleanedResult")
            } catch (e: Exception) {
                Log.e(TAG, "Error logging result: ${e.message}")
            }
        }
    }

    /**
     * Generates improved JavaScript for MT5 trading automation with multi-broker support.
     */
    private fun createImprovedMT5TradingScript(signal: Signal): String {
        val isBuy = signal.type.uppercase() == "BUY"
        val actionType = if (isBuy) "Buy by Market" else "Sell by Market"
        val symbol = signal.symbol.trim().lowercase().replace(Regex("\\s+"), " ")
        val takeProfit = if (signal.tp >= 0) signal.tp.toString() else "0.0"
        val stopLoss = if (signal.sl >= 0) signal.sl.toString() else "0.0"
        val lotSize = if (signal.lots > 0) signal.lots.toString() else "0.01"
        val comment = signal.comment?.take(100)?.replace("'", "\\'") ?: ""
        Log.d(TAG, "DEBUG - Comment: '$comment' | Signal: ${signal.id} | Symbol: ${signal.symbol}")
        return """
(function() {
    try {
        const MAX_TRADE_ATTEMPTS = 5;
        const RETRY_DELAY_MS = 2000;
        const INPUT_CHECK_DELAY_MS = 500;
        const MAX_INPUT_RETRIES = 3;
        const TOTAL_TRADES = ${totalTradesToExecute};
        let tradeClickCount = 0;

        function safeLog(message) {
            try {
                if (typeof AndroidTrader !== 'undefined' && typeof AndroidTrader.logMessage === 'function') {
                    AndroidTrader.logMessage(message);
                } else {
                    console.log(message);
                }
            } catch (e) {
                console.log('Logging failed: ' + (e.message || 'Unknown error'));
            }
        }

        safeLog('Step 1 - JavaScript execution started for trade: ${symbol}');
        safeLog('Signal details: ID=${signal.id}, Symbol=${symbol}, Type=${signal.type}, Price=${signal.price}, TP=${takeProfit}, SL=${stopLoss}, Lots=${lotSize}, Comment=${comment}, Total Trades=${totalTradesToExecute}');

        function debugDOM(selector, context) {
            try {
                if (!context) context = 'Debug';
                const elements = document.querySelectorAll(selector || '*');
                safeLog(context + ': Found ' + elements.length + ' elements');
                if (elements.length > 0) {
                    const sampleSize = Math.min(5, elements.length);
                    for (let i = 0; i < sampleSize; i++) {
                        const el = elements[i];
                        const classes = Array.from(el.classList || []).join('.');
                        const text = (el.textContent || '').trim().substring(0, 50);
                        safeLog(context + ' Element ' + i + ': Tag=' + el.tagName +
                              ', Classes=' + classes +
                              ', Text=' + text +
                              ', Title=' + (el.getAttribute('title') || 'none'));
                    }
                }
            } catch (e) {
                safeLog(context + ' debug failed: ' + (e.message || 'Unknown error'));
            }
        }

        function inspectContextMenu() {
            safeLog('=== INSPECTING CONTEXT MENU ===');
            
            // Look for any recently appeared menus
            var recentMenus = document.querySelectorAll('.context-menu, .menu, [role="menu"], .popup-menu, ul[style*="display"]');
            safeLog('Found ' + recentMenus.length + ' potential context menus');
            
            if (recentMenus.length > 0) {
                Array.from(recentMenus).forEach(function(menu, idx) {
                    safeLog('Menu ' + idx + ': ' + menu.tagName + ', class: ' + menu.className);
                    var items = menu.querySelectorAll('a, li, div, span');
                    safeLog('Menu ' + idx + ' has ' + items.length + ' items');
                    
                    Array.from(items).slice(0, 10).forEach(function(item, itemIdx) {
                        safeLog('  Item ' + itemIdx + ': "' + item.textContent.trim().substring(0, 30) + '" (title: ' + (item.getAttribute('title') || 'none') + ')');
                    });
                });
            }
            
            safeLog('=== END CONTEXT MENU INSPECTION ===');
        }

        function removeObstructions() {
            try {
                var overlays = document.querySelectorAll('.overlay, .modal-backdrop, [class*="overlay"]');
                overlays.forEach(function(el) {
                    if (el.style.display !== 'none') {
                        safeLog('Removing overlay: ' + el.className);
                        el.style.display = 'none';
                    }
                });
                
                var disabledParents = document.querySelectorAll('[disabled], [aria-disabled="true"]');
                disabledParents.forEach(function(el) {
                    var tradeButton = document.querySelector('button.trade-button');
                    if (tradeButton && el.contains(tradeButton)) {
                        safeLog('Removing disabled state from parent');
                        el.removeAttribute('disabled');
                        el.removeAttribute('aria-disabled');
                    }
                });
            } catch (e) {
                safeLog('Could not remove obstructions: ' + (e.message || 'Unknown error'));
            }
        }

        function waitForElement(selector, timeout, delayAfter) {
            if (timeout === undefined) timeout = 30000;
            if (delayAfter === undefined) delayAfter = 500;
            return new Promise(function(resolve, reject) {
                var startTime = Date.now();
                safeLog('Waiting for element: ' + selector);
                function check() {
                    var elements = document.querySelectorAll(selector);
                    if (elements.length > 0) {
                        safeLog('Found ' + elements.length + ' elements for: ' + selector);
                        setTimeout(function() { resolve(elements); }, delayAfter);
                    } else if (Date.now() - startTime > timeout) {
                        debugDOM('body > *', 'Timeout DOM - ' + selector);
                        reject(new Error('Element not found after ' + timeout + 'ms: ' + selector));
                    } else {
                        setTimeout(check, 300);
                    }
                }
                check();
            });
        }

        function waitForElementMultiSelector(selectors, timeout, delayAfter) {
            if (timeout === undefined) timeout = 30000;
            if (delayAfter === undefined) delayAfter = 500;
            return new Promise(function(resolve, reject) {
                var startTime = Date.now();
                safeLog('Waiting for element with multiple selectors: ' + JSON.stringify(selectors));
                
                function check() {
                    for (var i = 0; i < selectors.length; i++) {
                        var selector = selectors[i];
                        var elements = null;
                        
                        try {
                            if (selector.type === 'xpath') {
                                var result = document.evaluate(selector.value, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null);
                                var element = result.singleNodeValue;
                                if (element) {
                                    elements = [element];
                                    safeLog('Found element using XPath: ' + selector.value);
                                }
                            } else {
                                elements = document.querySelectorAll(selector.value);
                                if (elements.length > 0) {
                                    safeLog('Found ' + elements.length + ' elements using CSS selector: ' + selector.value);
                                }
                            }
                        } catch (e) {
                            safeLog('Selector failed: ' + selector.value + ' - ' + (e.message || 'Unknown error'));
                            continue;
                        }
                        
                        if (elements && elements.length > 0) {
                            setTimeout(function() { resolve(elements); }, delayAfter);
                            return;
                        }
                    }
                    
                    if (Date.now() - startTime > timeout) {
                        debugDOM('body > *', 'Timeout DOM - Multi selector');
                        reject(new Error('Element not found after ' + timeout + 'ms with any selector'));
                    } else {
                        setTimeout(check, 300);
                    }
                }
                check();
            });
        }

        function delay(ms) {
            return new Promise(function(resolve) { setTimeout(resolve, ms); });
        }

        function safeClick(element, description) {
            return new Promise(function(resolve, reject) {
                var attempts = 0;
                var MAX_RETRIES = 3;
                function tryClick() {
                    attempts++;
                    try {
                        safeLog('Attempting to click ' + description + ' (attempt ' + attempts + ')');
                        if (!element || typeof element.click !== 'function') {
                            throw new Error('Invalid element for clicking');
                        }
                        element.click();
                        safeLog('Successfully clicked ' + description);
                        if (description.includes('trade button') || description.includes('Buy by Market') || description.includes('Sell by Market')) {
                            tradeClickCount++;
                            safeLog('Trade button click count incremented to: ' + tradeClickCount);
                        }
                        resolve(true);
                    } catch (e) {
                        if (attempts >= MAX_RETRIES) {
                            safeLog('Failed to click ' + description + ' after ' + MAX_RETRIES + ' attempts: ' + (e.message || 'Unknown error'));
                            reject(new Error('Failed to click ' + description + ': ' + (e.message || 'Unknown error')));
                        } else {
                            safeLog('Click failed, retrying in 500ms: ' + (e.message || 'Unknown error'));
                            setTimeout(tryClick, 500);
                        }
                    }
                }
                tryClick();
            });
        }

        function advancedClick(element, description) {
            return new Promise(function(resolve, reject) {
                safeLog('Advanced click for: ' + description);
                
                if (!element) {
                    return reject(new Error('Element is null for: ' + description));
                }
                
                if (element.disabled || element.hasAttribute('disabled')) {
                    safeLog('WARNING: Button is disabled, attempting to enable...');
                    element.disabled = false;
                    element.removeAttribute('disabled');
                }
                
                try {
                    element.scrollIntoView({ behavior: 'smooth', block: 'center' });
                    safeLog('Scrolled button into view');
                } catch (e) {
                    safeLog('Scroll failed: ' + (e.message || 'Unknown error'));
                }
                
                delay(300).then(function() {
                    var clickSuccess = false;
                    
                    try {
                        safeLog('Attempt 1: Standard click()');
                        element.click();
                        clickSuccess = true;
                        safeLog('✓ Standard click successful');
                    } catch (e) {
                        safeLog('Standard click failed: ' + (e.message || 'Unknown error'));
                    }
                    
                    if (!clickSuccess) {
                        try {
                            safeLog('Attempt 2: MouseEvent click');
                            var clickEvent = new MouseEvent('click', {
                                view: window,
                                bubbles: true,
                                cancelable: true,
                                buttons: 1
                            });
                            element.dispatchEvent(clickEvent);
                            clickSuccess = true;
                            safeLog('✓ MouseEvent click successful');
                        } catch (e) {
                            safeLog('MouseEvent click failed: ' + (e.message || 'Unknown error'));
                        }
                    }
                    
                    if (!clickSuccess) {
                        try {
                            safeLog('Attempt 3: Direct mousedown/mouseup');
                            element.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
                            element.dispatchEvent(new MouseEvent('mouseup', { bubbles: true }));
                            element.dispatchEvent(new MouseEvent('click', { bubbles: true }));
                            clickSuccess = true;
                            safeLog('✓ Direct event dispatch successful');
                        } catch (e) {
                            safeLog('Direct event dispatch failed: ' + (e.message || 'Unknown error'));
                        }
                    }
                    
                    if (!clickSuccess) {
                        try {
                            safeLog('Attempt 4: PointerEvent click');
                            element.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true }));
                            element.dispatchEvent(new PointerEvent('pointerup', { bubbles: true }));
                            element.dispatchEvent(new PointerEvent('click', { bubbles: true }));
                            clickSuccess = true;
                            safeLog('✓ PointerEvent click successful');
                        } catch (e) {
                            safeLog('PointerEvent click failed: ' + (e.message || 'Unknown error'));
                        }
                    }
                    
                    if (clickSuccess) {
                        if (description.includes('trade button') || description.includes('Buy by Market') || description.includes('Sell by Market')) {
                            tradeClickCount++;
                            safeLog('Trade button click count incremented to: ' + tradeClickCount);
                        }
                        safeLog('Trade button clicked successfully');
                        resolve(true);
                    } else {
                        reject(new Error('All click methods failed for: ' + description));
                    }
                });
            });
        }

        function setInputValueWithRetry(selectorInfo, value, description, maxAttempts) {
            if (maxAttempts === undefined) maxAttempts = MAX_INPUT_RETRIES;
            return new Promise(function(resolve, reject) {
                var attempts = 0;
                function trySetValue() {
                    attempts++;
                    safeLog('Attempt ' + attempts + ' to set ' + description + ' to: ' + value);
                    var input = null;
                    
                    if (selectorInfo.selectors) {
                        for (var i = 0; i < selectorInfo.selectors.length; i++) {
                            var sel = selectorInfo.selectors[i];
                            try {
                                if (sel.type === 'xpath') {
                                    var result = document.evaluate(sel.value, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null);
                                    input = result.singleNodeValue;
                                    if (input) {
                                        safeLog('Found input using XPath: ' + sel.value);
                                        break;
                                    }
                                } else {
                                    input = document.querySelector(sel.value);
                                    if (input) {
                                        safeLog('Found input using CSS selector: ' + sel.value);
                                        break;
                                    }
                                }
                            } catch (e) {
                                safeLog('Selector failed: ' + sel.value);
                            }
                        }
                    }
                    
                    if (!input) {
                        if (attempts >= maxAttempts) {
                            debugDOM('input, textarea', 'Available inputs - ' + description);
                            return reject(new Error(description + ' input not found after ' + maxAttempts + ' attempts'));
                        }
                        return delay(INPUT_CHECK_DELAY_MS).then(trySetValue);
                    }
                    
                    try {
                        safeLog(description + ' input found. Current value: ' + (input.value || 'empty'));
                        input.focus();
                        input.select();
                        input.value = value;
                        input.dispatchEvent(new Event('input', { bubbles: true, cancelable: true }));
                        input.dispatchEvent(new Event('change', { bubbles: true, cancelable: true }));
                        input.dispatchEvent(new Event('blur', { bubbles: true, cancelable: true }));
                        delay(200).then(function() {
                            var actualValue = input.value;
                            safeLog(description + ' value after setting: ' + actualValue);
                            var valuesMatch = actualValue === value.toString() ||
                                             (value === "0" && actualValue === "0.0000") ||
                                             (value === 0 && actualValue === "0.0000") ||
                                             (description === 'volume' && parseFloat(actualValue) === parseFloat(value));
                            if (!valuesMatch) {
                                if (attempts >= maxAttempts) {
                                    safeLog('ERROR: Failed to set ' + description + ' - Expected: ' + value + ', Actual: ' + actualValue);
                                    return reject(new Error('Failed to set ' + description + ' value after ' + maxAttempts + ' attempts'));
                                } else {
                                    safeLog('Value not set correctly, retrying... (Expected: ' + value + ', Got: ' + actualValue + ')');
                                    return delay(INPUT_CHECK_DELAY_MS).then(trySetValue);
                                }
                            } else {
                                safeLog('SUCCESS: ' + description + ' successfully set to ' + value);
                                resolve(actualValue);
                            }
                        });
                    } catch (error) {
                        if (attempts >= maxAttempts) {
                            return reject(new Error('Error setting ' + description + ': ' + (error.message || 'Unknown error')));
                        }
                        safeLog('Error setting value, retrying: ' + (error.message || 'Unknown error'));
                        delay(INPUT_CHECK_DELAY_MS).then(trySetValue);
                    }
                }
                trySetValue();
            });
        }

        function attemptTrade(attemptNumber) {
            return new Promise(function(resolve, reject) {
                if (tradeClickCount >= TOTAL_TRADES) {
                    safeLog('Trade cap reached: ' + tradeClickCount + '/' + TOTAL_TRADES + ' trades executed');
                    AndroidTrader.onTradeSuccess('All ' + TOTAL_TRADES + ' trades executed successfully');
                    return resolve({ success: true, message: 'All ' + TOTAL_TRADES + ' trades executed successfully' });
                }
                safeLog('Trade Attempt ' + attemptNumber + ' of ' + MAX_TRADE_ATTEMPTS + ' for ${symbol} (Trade count: ' + tradeClickCount + '/' + TOTAL_TRADES + ')');
                
                // Step 3: Find search input with multiple selectors for different brokers
                var searchInputSelectors = [
                    { type: 'xpath', value: '/html/body/div[2]/div[4]/div/label/input' },  // Deriv
                    { type: 'xpath', value: '/html/body/div/div[4]/div/label/input' },     // Exness
                    { type: 'css', value: 'label.search input[placeholder*="Search"]' },
                    { type: 'css', value: 'label.search input' },
                    { type: 'css', value: 'input[placeholder*="Search symbol" i]' },
                    { type: 'css', value: 'input[placeholder*="symbol" i]' },
                    { type: 'css', value: 'div[class*="search"] input' },
                    { type: 'css', value: '.search-input, #search-input' }
                ];
                
                waitForElementMultiSelector(searchInputSelectors, 30000, 500)
                    .then(function(searchInput) {
                        safeLog('Step 4 - Search input found, focusing');
                        if (!searchInput[0]) throw new Error('Search input element is null');
                        return safeClick(searchInput[0], 'search input').then(() => searchInput[0]);
                    })
                    .then(function(searchInput) {
                        safeLog('Step 5 - Clearing existing value...');
                        searchInput.value = '';
                        searchInput.dispatchEvent(new Event('input', { bubbles: true }));
                        return delay(300).then(() => searchInput);
                    })
                    .then(function(searchInput) {
                        safeLog('Step 6 - Setting symbol value to: ${symbol}');
                        searchInput.value = '${symbol}';
                        searchInput.dispatchEvent(new Event('input', { bubbles: true }));
                        searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
                        searchInput.blur();
                        return delay(1000);
                    })
                    .then(function() {
                        safeLog('Step 7 - Waiting for symbol search result...');
                        debugDOM('.name, [class*="symbol"], [class*="instrument"]', 'Search results DOM');
                        
                        var symbolResultSelectors = [
                            { type: 'css', value: '.name.svelte-19bwscl' },  // Deriv
                            { type: 'css', value: '.name' },
                            { type: 'css', value: '[class*="symbol-name"]' },
                            { type: 'css', value: '[class*="instrument"]' },
                            { type: 'css', value: 'li[class*="symbol"], div[class*="symbol"]' }
                        ];
                        
                        return waitForElementMultiSelector(symbolResultSelectors, 15000, 500);
                    })
                    .then(function(symbolElements) {
                        safeLog('Step 8 - Processing symbol search results... Found ' + symbolElements.length + ' elements');
                        var symbolLower = '${symbol}'.toLowerCase().trim().replace(/\s+/g, ' ');
                        
                        var matchingElement = Array.from(symbolElements).find(function(el) {
                            var text = (el.textContent || '').toLowerCase().trim().replace(/\s+/g, ' ');
                            var symbolSpan = el.querySelector('.symbol, [class*="symbol"]');
                            if (symbolSpan) {
                                var spanText = symbolSpan.textContent.toLowerCase().trim().replace(/\s+/g, ' ');
                                return spanText === symbolLower || spanText.includes(symbolLower);
                            }
                            return text === symbolLower || text.includes(symbolLower);
                        });
                        
                        if (!matchingElement) {
                            safeLog('Exact match not found, trying partial match...');
                            matchingElement = Array.from(symbolElements).find(function(el) {
                                var text = (el.textContent || '').toLowerCase();
                                return text.includes(symbolLower.replace(/\s+/g, ''));
                            });
                        }
                        
                        if (!matchingElement) {
                            throw new Error('No matching symbol found in search results for: ${symbol}');
                        }
                        
                        safeLog('Step 9 - Performing double-click on symbol search result...');
                        return safeClick(matchingElement, 'symbol search result first click')
                            .then(() => delay(200))
                            .then(() => safeClick(matchingElement, 'symbol search result second click'));
                    })
                    .then(function() {
                        safeLog('Step 10 - Waiting for chart to load...');
                        return waitForElement('canvas, .chart-container, div[class*="chart"]', 10000, 500);
                    })
                    .then(function(chartElements) {
                        safeLog('Step 11 - Chart loaded, waiting for New Order button...');
                        debugDOM('button[class*="icon"], .icon-button, button[title*="Order"]', 'New Order button DOM');
                        
                        var newOrderSelectors = [
                            { type: 'css', value: '.icon-button.svelte-1iwf8ix.withText' },  // Deriv
                            { type: 'css', value: '.icon-button.withText' },
                            { type: 'css', value: 'button[title*="Trade Form" i]' },
                            { type: 'css', value: 'button[title*="New Order" i]' },
                            { type: 'css', value: 'button:has(.button-text)' }
                        ];
                        
                        return waitForElementMultiSelector(newOrderSelectors, 10000, 500);
                    })
                    .then(function(newOrderElements) {
                        safeLog('Step 12 - Clicking New Order button...');
                        var newOrderButton = Array.from(newOrderElements).find(function(el) {
                            var title = el.getAttribute('title') || '';
                            var text = (el.textContent || '').trim();
                            return title.toLowerCase().includes('trade form') || 
                                   title.toLowerCase().includes('new order') ||
                                   text.toLowerCase().includes('new order');
                        });
                        if (!newOrderButton) {
                            newOrderButton = newOrderElements[0];
                        }
                        return safeClick(newOrderButton, 'New Order button');
                    })
                    .then(function() {
                        safeLog('Step 13 - Waiting for trade form...');
                        
                        var volumeInputSelectors = [
                            { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[1]/div/div/label/input' },  // Deriv
                            { type: 'css', value: 'div.market input[type="text"][inputmode="decimal"]:not([class*="tp"]):not([class*="sl"])' },
                            { type: 'css', value: 'input[class*="volume"]' },
                            { type: 'css', value: 'input[name*="volume" i]' },
                            { type: 'css', value: 'input[placeholder*="volume" i]' },
                            { type: 'css', value: 'label:has-text("Volume") input, label:has-text("Lot") input' }
                        ];
                        
                        return waitForElementMultiSelector(volumeInputSelectors, 10000, 500);
                    })
                    .then(function() {
                        safeLog('Step 14 - Setting trade parameters...');
                        debugDOM('input, div[class*="form"]', 'Trade form inputs');
                        
                        var setVolumePromise = setInputValueWithRetry({
                            selectors: [
                                { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[1]/div/div/label/input' },
                                { type: 'css', value: 'div.market input[type="text"][inputmode="decimal"]:not([class*="tp"]):not([class*="sl"])' },
                                { type: 'css', value: 'input[class*="volume"]' },
                                { type: 'css', value: 'input[name*="volume" i]' }
                            ]
                        }, ${lotSize}, 'volume')
                        .catch(function(error) {
                            safeLog('Error setting volume: ' + (error.message || 'Unknown error'));
                            return setInputValueWithRetry({
                                selectors: [
                                    { type: 'css', value: 'div.market input[type="text"][inputmode="decimal"]' },
                                    { type: 'css', value: 'input[type="text"][inputmode="decimal"]' }
                                ]
                            }, "0.01", 'volume (fallback)')
                            .catch(function(fallbackError) {
                                throw new Error('Failed to set volume: ' + (error.message || 'Unknown error'));
                            });
                        });
                        
                        var setTakeProfitPromise = setInputValueWithRetry({
                            selectors: [
                                { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[3]/div/label/input' },
                                { type: 'css', value: 'div.tp input[type="text"][inputmode="decimal"]' },
                                { type: 'css', value: 'input[class*="take-profit"]' },
                                { type: 'css', value: 'input[name*="tp" i]' }
                            ]
                        }, ${takeProfit}, 'take profit')
                        .catch(function(error) {
                            safeLog('Error setting take profit: ' + (error.message || 'Unknown error'));
                            return Promise.resolve();
                        });
                        
                        var setStopLossPromise = setInputValueWithRetry({
                            selectors: [
                                { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[2]/div/label/input' },
                                { type: 'css', value: 'div.sl input[type="text"][inputmode="decimal"]' },
                                { type: 'css', value: 'input[class*="stop-loss"]' },
                                { type: 'css', value: 'input[name*="sl" i]' }
                            ]
                        }, ${stopLoss}, 'stop loss')
                        .catch(function(error) {
                            safeLog('Error setting stop loss: ' + (error.message || 'Unknown error'));
                            return Promise.resolve();
                        });
                        
                        var setCommentPromise = delay(300).then(function() {
                            return waitForElementMultiSelector([
                                { type: 'css', value: 'div.comment input[type="text"]' },
                                { type: 'css', value: 'input[class*="comment"]' },
                                { type: 'css', value: 'textarea' }
                            ], 5000, 500)
                                .then(function(commentInput) {
                                    safeLog('Comment field found, setting value');
                                    var commentValue = '${comment}'.length > 0 ? '${comment}-MentorApp' : '-MentorApp';
                                    commentInput[0].focus();
                                    commentInput[0].value = commentValue;
                                    commentInput[0].dispatchEvent(new Event('input', { bubbles: true }));
                                    commentInput[0].dispatchEvent(new Event('change', { bubbles: true }));
                                    safeLog('Comment set to: ' + commentValue);
                                    return delay(500);
                                })
                                .catch(function(error) {
                                    safeLog('Comment field not found: ' + (error.message || 'Unknown error'));
                                    return Promise.resolve();
                                });
                        });
                        
                        return Promise.all([
                            setVolumePromise,
                            setCommentPromise,
                            setTakeProfitPromise,
                            setStopLossPromise
                        ]);
                    })
                    .then(function() {
                        safeLog('Step 15 - Verifying trade parameters...');
                        
                        var volumeInput = null;
                        var volumeSelectors = [
                            { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[1]/div/div/label/input' },
                            { type: 'css', value: 'div.market input[type="text"][inputmode="decimal"]:not([class*="tp"]):not([class*="sl"])' },
                            { type: 'css', value: 'input[class*="volume"]' }
                        ];
                        
                        for (var i = 0; i < volumeSelectors.length; i++) {
                            try {
                                if (volumeSelectors[i].type === 'xpath') {
                                    volumeInput = document.evaluate(volumeSelectors[i].value, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null).singleNodeValue;
                                } else {
                                    volumeInput = document.querySelector(volumeSelectors[i].value);
                                }
                                if (volumeInput) break;
                            } catch (e) {}
                        }
                        
                        if (volumeInput) {
                            var volumeValue = volumeInput.value;
                            safeLog('VOLUME CHECK: Expected=${lotSize}, Actual=' + volumeValue);
                            var parsedVolume = parseFloat(volumeValue);
                            var expectedVolume = parseFloat(${lotSize});
                            if (isNaN(parsedVolume) || parsedVolume <= 0) {
                                throw new Error('Invalid volume set: ' + volumeValue);
                            } else if (Math.abs(parsedVolume - expectedVolume) > 0.001) {
                                throw new Error('Volume mismatch: Expected ${lotSize}, got ' + volumeValue);
                            }
                            safeLog('✓ VOLUME VERIFIED: ' + volumeValue);
                        } else {
                            throw new Error('Volume input not found during verification');
                        }
                        
                        return delay(300);
                    })
                    .then(function() {
                        safeLog('Step 15.5 - Removing any obstructions...');
                        removeObstructions();
                        return delay(300);
                    })
                    .then(function() {
                        safeLog('Step 16 - Locating and clicking trade button...');
                        debugDOM('button.trade-button, button[class*="trade"]', 'Available trade buttons');
                        
                        var tradeButtonSelectors = ${isBuy} 
                            ? [
                                { type: 'css', value: 'button.trade-button.svelte-ailjot:not(.red)' },
                                { type: 'css', value: 'button.trade-button:not(.red):not([class*="sell"])' },
                                { type: 'css', value: 'button[class*="buy"]' },
                                { type: 'css', value: 'button:has-text("Buy by Market")' },
                                { type: 'css', value: 'button:has-text("Buy")' }
                            ]
                            : [
                                { type: 'css', value: 'button.trade-button.svelte-ailjot.red' },
                                { type: 'css', value: 'button.trade-button.red' },
                                { type: 'css', value: 'button[class*="sell"]' },
                                { type: 'css', value: 'button:has-text("Sell by Market")' },
                                { type: 'css', value: 'button:has-text("Sell")' }
                            ];
                        
                        return waitForElementMultiSelector(tradeButtonSelectors, 10000, 500)
                            .catch(function() {
                                safeLog('Selector-based search failed, trying text-based search...');
                                var allButtons = document.querySelectorAll('button.trade-button, button[class*="trade"]');
                                var actionButton = Array.from(allButtons).find(function(btn) {
                                    var text = (btn.textContent || '').trim().toLowerCase();
                                    return (${isBuy} && (text === 'buy by market' || text === 'buy')) ||
                                           (!${isBuy} && (text === 'sell by market' || text === 'sell'));
                                });
                                
                                if (actionButton) {
                                    return [actionButton];
                                }
                                throw new Error('Trade button not found');
                            });
                    })
                    .then(function(actionButtons) {
                        var actionButton = actionButtons[0];
                        
                        if (!actionButton) {
                            debugDOM('button', 'All buttons available');
                            throw new Error('Trade button not found for ${actionType}');
                        }
                        
                        safeLog('Found trade button: ' + actionButton.className + ' - "' + actionButton.textContent.trim() + '"');
                        
                        return advancedClick(actionButton, '${actionType} trade button');
                    })
                    .then(function() {
                        safeLog('Step 17 - Waiting for trade confirmation...');
                        
                        var confirmationSelectors = [
                            { type: 'css', value: '.trade-confirmation.svelte-1mvz7f' },
                            { type: 'css', value: '.trade-confirmation' },
                            { type: 'css', value: '.success-message' },
                            { type: 'css', value: 'div[class*="success"]' },
                            { type: 'css', value: 'div[class*="notification"]' },
                            { type: 'css', value: 'div[class*="error"]' },
                            { type: 'css', value: 'div[class*="message"]' }
                        ];
                        
                        return waitForElementMultiSelector(confirmationSelectors, 25000, 500);
                    })
                    .then(function(elements) {
                        safeLog('Step 18 - Trade confirmation elements found: ' + elements.length);
                        var errorElement = Array.from(elements).find(function(el) {
                            var text = (el.textContent || '').toLowerCase();
                            return text.includes('error') || text.includes('invalid') || text.includes('failed') || text.includes('rejected');
                        });
                        if (errorElement) {
                            var errorText = (errorElement.textContent || '').trim();
                            safeLog('Trade error detected: ' + errorText);
                            throw new Error('Trade failed: ' + errorText);
                        }
                        var successElement = Array.from(elements).find(function(el) {
                            var text = (el.textContent || '').toLowerCase();
                            return text.includes('success') || text.includes('executed') || text.includes('order') || text.includes('confirmation');
                        });
                        var message = successElement ? (successElement.textContent || '').trim() : 'Trade executed successfully';
                        safeLog('Trade successful: ' + message);
                        AndroidTrader.onTradeSuccess('Trade executed successfully for ${symbol} ${signal.type}');
                        resolve({ success: true, message: message });
                    })
                    .catch(function(error) {
                        safeLog('Trade attempt ' + attemptNumber + ' failed: ' + (error.message || 'Unknown error'));
                        reject(error);
                    });
            });
        }

        function executeTradeWithRetries() {
            return new Promise(function(resolve, reject) {
                var lastError = null;
                var attempt = 1;
                function tryNextAttempt() {
                    if (tradeClickCount >= TOTAL_TRADES) {
                        safeLog('Trade cap reached: ' + tradeClickCount + '/' + TOTAL_TRADES + ' trades executed');
                        AndroidTrader.onTradeSuccess('All ' + TOTAL_TRADES + ' trades executed successfully');
                        return resolve(JSON.stringify({ success: true, message: 'All ' + TOTAL_TRADES + ' trades executed successfully' }));
                    }
                    if (attempt > MAX_TRADE_ATTEMPTS) {
                        safeLog('All trade attempts failed');
                        AndroidTrader.onTradeFailure('Trade execution failed: ' + (lastError ? lastError.message : 'Unknown error'));
                        return resolve(JSON.stringify({ success: false, error: lastError ? lastError.message : 'Unknown error' }));
                    }
                    attemptTrade(attempt)
                        .then(function(result) {
                            resolve(JSON.stringify(result));
                        })
                        .catch(function(error) {
                            lastError = error;
                            safeLog('Attempt ' + attempt + ' failed: ' + (error.message || 'Unknown error'));
                            attempt++;
                            setTimeout(tryNextAttempt, RETRY_DELAY_MS);
                        });
                }
                tryNextAttempt();
            });
        }

        safeLog('Step 2 - Starting trade execution with retries');
        return executeTradeWithRetries()
            .then(function(result) {
                safeLog('Step 19 - Trade execution completed');
                return result;
            })
            .catch(function(error) {
                safeLog('Step 20 - Uncaught error in trade execution: ' + (error.message || 'Unknown error'));
                AndroidTrader.onTradeFailure('Trade execution failed: ' + (error.message || 'Unknown error'));
                return JSON.stringify({ success: false, error: error.message || 'Unknown error' });
            });
    } catch (error) {
        safeLog('Step 21 - Uncaught error in script: ' + (error.message || 'Unknown error'));
        AndroidTrader.onTradeFailure('Trade execution failed: ' + (error.message || 'Unknown error'));
        return JSON.stringify({ success: false, error: error.message || 'Unknown error' });
    }
})();
""".trimIndent()
    }


    /**
     * Generates improved JavaScript for MT4 trading automation.
     * FIX: SL/TP are now located by label context (not hardcoded ids) and set
     * via the native value setter so the web terminal's framework registers them.
     * Adds verification, retry, and full input logging for debugging.
     */
    /**
     * Generates improved JavaScript for MT4 trading automation.
     * FIX: SL/TP are set on the terminal's real fields (input#sl / input#tp)
     * using the native value setter so the spin-edit framework registers them.
     * Includes verification, retry, and a context-based fallback finder.
     */
    private fun createImprovedMT4TradingScript(signal: Signal): String {
        val isBuy = signal.type.uppercase() == "BUY"
        val symbol = signal.symbol.trim().uppercase()
        val takeProfit = if (signal.tp >= 0) signal.tp.toString() else "0.00000"
        val stopLoss = if (signal.sl >= 0) signal.sl.toString() else "0.00000"
        val lotSize = if (signal.lots > 0) signal.lots.toString() else "0.01"
        val comment = signal.comment?.take(150)?.replace("'", "\\'") ?: ""

        return """
(function() {
    try {
        const MAX_TRADE_ATTEMPTS = 5;
        const RETRY_DELAY_MS = 1500;

        function safeLog(message) {
            try {
                if (typeof AndroidTrader !== 'undefined' && typeof AndroidTrader.logMessage === 'function') {
                    AndroidTrader.logMessage(message);
                } else {
                    console.log(message);
                }
            } catch (e) {
                console.log('Logging failed: ' + (e.message || 'Unknown error'));
            }
        }

        safeLog('=== MT4 TRADING SCRIPT STARTED ===');
        safeLog('Symbol: ${symbol}, Type: ${if (isBuy) "BUY" else "SELL"}, Lots: ${lotSize}, TP: ${takeProfit}, SL: ${stopLoss}');

        function delay(ms) {
            return new Promise(resolve => setTimeout(resolve, ms));
        }

        function waitForElement(selector, timeout = 2000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                function check() {
                    const elements = document.querySelectorAll(selector);
                    if (elements.length > 0) {
                        resolve(elements);
                    } else if (Date.now() - start > timeout) {
                        reject(new Error('Element not found: ' + selector));
                    } else {
                        setTimeout(check, 300);
                    }
                }
                check();
            });
        }

        function waitForSymbolsToLoad(minSymbols, timeout = 10000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                safeLog('Waiting for symbols to load (need at least ' + minSymbols + ' symbols)...');
                function check() {
                    const symbolCount = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                    if (symbolCount >= minSymbols) {
                        safeLog('Symbols loaded! Found ' + symbolCount + ' symbols');
                        resolve(symbolCount);
                    } else if (Date.now() - start > timeout) {
                        safeLog('Timeout waiting for symbols, proceeding with ' + symbolCount + ' symbols');
                        resolve(symbolCount);
                    } else {
                        setTimeout(check, 500);
                    }
                }
                check();
            });
        }

        function pressKeyAdvanced(key, code, keyCode) {
            const mk = (type) => new KeyboardEvent(type, {
                key: key, code: code, keyCode: keyCode, which: keyCode,
                bubbles: true, cancelable: true, view: window
            });
            document.dispatchEvent(mk('keydown'));
            document.dispatchEvent(mk('keypress'));
            document.dispatchEvent(mk('keyup'));
            if (document.activeElement) {
                document.activeElement.dispatchEvent(mk('keydown'));
                document.activeElement.dispatchEvent(mk('keyup'));
            }
            window.dispatchEvent(mk('keydown'));
            safeLog('Pressed key: ' + key + ' (keyCode: ' + keyCode + ')');
        }

        function simulateRightClick(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const cx = rect.left + rect.width / 2;
                    const cy = rect.top + rect.height / 2;
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    const opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
                    el.dispatchEvent(new MouseEvent('mousedown', Object.assign({ button: 2, buttons: 2 }, opts)));
                    el.dispatchEvent(new MouseEvent('mouseup', Object.assign({ button: 2, buttons: 0 }, opts)));
                    el.dispatchEvent(new MouseEvent('contextmenu', Object.assign({ button: 2, buttons: 0 }, opts)));
                    safeLog('Right-click executed on row');
                    resolve(true);
                } catch (e) { reject(e); }
            });
        }

        function simulateDoubleClickOnElement(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const cx = rect.left + rect.width / 2;
                    const cy = rect.top + rect.height / 2;
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, clientX: cx, clientY: cy }));
                    setTimeout(() => {
                        el.dispatchEvent(new MouseEvent('dblclick', { bubbles: true, cancelable: true, clientX: cx, clientY: cy }));
                        safeLog('Double-click executed on symbol row');
                        resolve(true);
                    }, 200);
                } catch (e) { reject(e); }
            });
        }

        function forceClick(el) {
            try {
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                const rect = el.getBoundingClientRect();
                const x = rect.left + rect.width / 2;
                const y = rect.top + rect.height / 2;
                el.focus();
                el.click();
                ['mousedown', 'mouseup', 'click'].forEach(t => {
                    el.dispatchEvent(new MouseEvent(t, { bubbles: true, cancelable: true, view: window, clientX: x, clientY: y }));
                });
            } catch (e) {
                safeLog('Force-click failed: ' + (e.message || 'Unknown'));
            }
        }

        function findSymbolVariations(targetSymbol) {
            return [
                targetSymbol, targetSymbol + 'm', targetSymbol + 'M',
                targetSymbol + '.m', targetSymbol + '.M',
                targetSymbol.replace('USD', 'USDm'),
                targetSymbol + 'pro', targetSymbol + 'Pro'
            ];
        }

        // ============================================================
        // ROBUST FIELD HANDLING (the SL/TP fix)
        // ============================================================

        // Write through the prototype's native setter so the spin-edit
        // framework registers the value (plain .value = gets reverted).
        function setNativeValue(el, value) {
            try {
                var protoDesc = Object.getOwnPropertyDescriptor(
                    (el instanceof HTMLTextAreaElement) ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype,
                    'value'
                );
                if (protoDesc && protoDesc.set) {
                    protoDesc.set.call(el, value);
                    return;
                }
            } catch (e) {}
            try { el.value = value; } catch (e) {}
        }

        function fireInputEvents(el) {
            ['input', 'change', 'blur', 'keyup'].forEach(function(t) {
                try { el.dispatchEvent(new Event(t, { bubbles: true, cancelable: true })); } catch (e) {}
            });
        }

        // Focus, clear, set via native setter, fire events, verify (numeric-tolerant).
        function setField(el, value, name) {
            return new Promise(function(resolve) {
                if (!el) { safeLog('FIELD ' + name + ' not found - skipped'); return resolve(false); }
                try {
                    if (el.hasAttribute('readonly')) el.removeAttribute('readonly');
                    if (el.disabled) el.disabled = false;
                    el.scrollIntoView({ block: 'center' });
                    el.focus();
                    try { el.click(); } catch (e) {}
                    try { el.setSelectionRange && el.setSelectionRange(0, (el.value || '').length); } catch (e) {}
                    setNativeValue(el, '');
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                } catch (e) {
                    safeLog(name + ' pre-set error: ' + (e.message || 'Unknown'));
                }

                setTimeout(function() {
                    setNativeValue(el, String(value));
                    try { el.dispatchEvent(new KeyboardEvent('keydown', { bubbles: true, key: 'Process' })); } catch (e) {}
                    fireInputEvents(el);

                    setTimeout(function() {
                        var actual = el.value;
                        var ok;
                        var nA = parseFloat(actual);
                        var nV = parseFloat(value);
                        if (!isNaN(nA) && !isNaN(nV)) {
                            ok = Math.abs(nA - nV) < 0.000001;
                        } else {
                            ok = String(actual) === String(value);
                        }
                        safeLog((ok ? 'OK ' : 'WARN ') + name + ' -> expected "' + value + '", got "' + actual + '"');
                        resolve(ok);
                    }, 150);
                }, 80);
            });
        }

        // Direct id lookup (the real terminal markup) with a context-based fallback.
        function findField(kind) {
            var byId = {
                volume:  '#volume, input[name="volume"], input.lots',
                sl:      '#sl, input[name="sl"]',
                tp:      '#tp, input[name="tp"]',
                comment: '#comment, textarea[name="comment"]'
            }[kind];
            if (byId) {
                var el = document.querySelector(byId);
                if (el) return el;
            }
            // Fallback: scan visible inputs and match by surrounding context.
            var all = Array.from(document.querySelectorAll('input, textarea')).filter(function(inp) {
                var type = (inp.type || 'text').toLowerCase();
                if (type === 'hidden' || type === 'checkbox' || type === 'radio') return false;
                var r = inp.getBoundingClientRect();
                return r.width > 0 && r.height > 0;
            });
            function ctxOf(inp) {
                var c = [inp.id, inp.name, inp.className, inp.placeholder,
                         inp.getAttribute('aria-label'), inp.title].filter(Boolean).join(' ');
                var lab = inp.closest ? inp.closest('label') : null;
                if (lab) c += ' ' + (lab.textContent || '');
                return c.toLowerCase();
            }
            var pred = {
                volume:  function(c) { return c.indexOf('volume') !== -1 || c.indexOf('lot') !== -1; },
                sl:      function(c) { return c.indexOf('stoploss') !== -1 || c.indexOf('stop loss') !== -1 || /\bs\s*\/?\s*l\b/.test(c); },
                tp:      function(c) { return c.indexOf('takeprofit') !== -1 || c.indexOf('take profit') !== -1 || /\bt\s*\/?\s*p\b/.test(c); },
                comment: function(c) { return c.indexOf('comment') !== -1; }
            }[kind];
            for (var i = 0; i < all.length; i++) {
                if (pred(ctxOf(all[i]))) return all[i];
            }
            return null;
        }

        async function clickShowAllUsingKeyboard() {
            try {
                safeLog('Step 1: Looking for Market Watch panel...');
                await delay(300);

                safeLog('Step 2: Finding any visible symbol row...');
                const symbolRows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                if (symbolRows.length === 0) throw new Error('No symbol rows found in Market Watch');

                let anyVisibleSymbol = null;
                for (const row of symbolRows) {
                    const symbolCell = row.querySelector('td.symbol');
                    if (symbolCell && symbolCell.textContent.trim().length > 0) {
                        const bidCell = row.querySelectorAll('td')[1];
                        if (bidCell && bidCell.textContent.trim() !== '0.00000' &&
                            bidCell.textContent.trim() !== '0.000' &&
                            bidCell.textContent.trim() !== '0.00' &&
                            bidCell.textContent.trim() !== '0') {
                            anyVisibleSymbol = row;
                            break;
                        }
                    }
                }
                if (!anyVisibleSymbol) {
                    safeLog('No loaded symbol found, using first row...');
                    anyVisibleSymbol = symbolRows[0];
                }

                const symbolsBeforeShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                safeLog('Symbols before Show All: ' + symbolsBeforeShowAll);

                safeLog('Step 3: Right-clicking on symbol row...');
                await simulateRightClick(anyVisibleSymbol);
                await delay(1000);

                safeLog('Step 4: Pressing Down 6 times...');
                for (let i = 1; i <= 6; i++) {
                    await delay(150);
                    pressKeyAdvanced('ArrowDown', 'ArrowDown', 40);
                }
                await delay(400);

                safeLog('Step 5: Pressing Enter to activate Show All...');
                pressKeyAdvanced('Enter', 'Enter', 13);
                await delay(1500);

                const expectedMinSymbols = Math.max(symbolsBeforeShowAll + 10, 30);
                await waitForSymbolsToLoad(expectedMinSymbols, 8000);

                const symbolsAfterShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                if (symbolsAfterShowAll > symbolsBeforeShowAll) {
                    safeLog('Show All worked! Symbols: ' + symbolsBeforeShowAll + ' -> ' + symbolsAfterShowAll);
                } else {
                    safeLog('Symbol count did not increase (' + symbolsBeforeShowAll + ' -> ' + symbolsAfterShowAll + ')');
                }
            } catch (e) {
                safeLog('Show All process failed: ' + e.message);
                try { pressKeyAdvanced('Escape', 'Escape', 27); await delay(300); } catch (e2) {}
            }
        }

        function attemptTrade(attemptNumber) {
            return new Promise(function(resolve, reject) {
                safeLog('=== MT4 Trade Attempt ' + attemptNumber + ' of ' + MAX_TRADE_ATTEMPTS + ' ===');
                waitForElement('table.symbols-table, .page-block table, table tbody tr', 15000)
                    .then(async function() {
                        if (attemptNumber === 1) {
                            await clickShowAllUsingKeyboard();
                        }

                        safeLog('Step 6: Searching for symbol "${symbol}" and variations...');
                        await delay(300);

                        const rows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                        const foundSymbols = rows.map(row => {
                            const cell = row.querySelector('td.symbol');
                            return cell ? cell.textContent.trim() : '';
                        }).filter(s => s.length > 0);
                        safeLog('Total symbols in Market Watch: ' + foundSymbols.length);

                        const variations = findSymbolVariations('${symbol}');
                        safeLog('Looking for variations: ' + variations.join(', '));

                        let targetRow = null;
                        let foundSymbol = '';
                        for (const variation of variations) {
                            for (const row of rows) {
                                const cell = row.querySelector('td.symbol');
                                if (cell && cell.textContent.trim().toUpperCase() === variation.toUpperCase()) {
                                    targetRow = row;
                                    foundSymbol = cell.textContent.trim();
                                    break;
                                }
                            }
                            if (targetRow) break;
                        }
                        if (!targetRow) {
                            throw new Error('Symbol ${symbol} (or variations) not found. Found ' + foundSymbols.length + ' symbols total.');
                        }

                        safeLog('Found symbol: ' + foundSymbol + ' (searched for ${symbol})');
                        safeLog('Step 7: Double-clicking symbol row to open order form...');
                        await simulateDoubleClickOnElement(targetRow);

                        safeLog('Waiting for order form...');
                        await waitForElement('#volume, input[name="volume"], #sl, #tp, input', 15000);
                        await delay(400);
                        safeLog('Order form detected. Filling parameters...');

                        // ---- Order type: market execution (set before values) ----
                        const typeSelect = document.querySelector('select#ordertype, select[name="type"]');
                        if (typeSelect) {
                            const options = Array.from(typeSelect.options);
                            const marketOpt = options.find(o => (o.text || '').toLowerCase().includes('market'));
                            if (marketOpt) {
                                typeSelect.value = marketOpt.value;
                                typeSelect.dispatchEvent(new Event('change', { bubbles: true }));
                                safeLog('Order type set to Market Execution');
                                await delay(300);
                            }
                        }

                        // ---- Volume ----
                        await setField(findField('volume'), '${lotSize}', 'Volume');

                        // ---- Stop Loss (input#sl) ----
                        if (parseFloat('${stopLoss}') > 0) {
                            let slOk = await setField(findField('sl'), '${stopLoss}', 'Stop Loss');
                            if (!slOk) {
                                await delay(300);
                                slOk = await setField(findField('sl'), '${stopLoss}', 'Stop Loss (retry)');
                            }
                            if (!slOk) safeLog('WARNING: Stop Loss could NOT be set.');
                        } else {
                            safeLog('Stop Loss is 0 - skipping (no SL requested)');
                        }

                        // ---- Take Profit (input#tp) ----
                        if (parseFloat('${takeProfit}') > 0) {
                            let tpOk = await setField(findField('tp'), '${takeProfit}', 'Take Profit');
                            if (!tpOk) {
                                await delay(300);
                                tpOk = await setField(findField('tp'), '${takeProfit}', 'Take Profit (retry)');
                            }
                            if (!tpOk) safeLog('WARNING: Take Profit could NOT be set.');
                        } else {
                            safeLog('Take Profit is 0 - skipping (no TP requested)');
                        }

                        // ---- Comment ----
                        await setField(findField('comment'), '${comment}-MentorApp', 'Comment');

                        // ---- Final verification before executing ----
                        await delay(200);
                        var slCheck = findField('sl');
                        var tpCheck = findField('tp');
                        if (parseFloat('${stopLoss}') > 0 && slCheck) safeLog('FINAL SL value in form: ' + slCheck.value);
                        if (parseFloat('${takeProfit}') > 0 && tpCheck) safeLog('FINAL TP value in form: ' + tpCheck.value);
                        await delay(150);

                        // ---- Execute ----
                        safeLog('Step 8: Executing ${if (isBuy) "BUY" else "SELL"} order...');
                        let actionBtn = null;
                        if (${isBuy}) {
                            actionBtn = document.querySelector('button.input-button.blue') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('buy'));
                        } else {
                            actionBtn = document.querySelector('button.input-button.red') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('sell'));
                        }
                        if (!actionBtn) throw new Error('Order button not found');

                        forceClick(actionBtn);
                        safeLog('${if (isBuy) "BUY" else "SELL"} button clicked.');

                        await delay(300);
                        const txt = document.body.innerText.toLowerCase();
                        if (txt.includes('success') || txt.includes('executed') || txt.includes('order')) {
                            safeLog('Trade executed successfully.');
                            AndroidTrader.onTradeSuccess('MT4 trade executed for ' + foundSymbol + ' | SL: ${stopLoss} | TP: ${takeProfit}');
                            resolve({ success: true });
                        } else if (txt.includes('error') || txt.includes('failed') || txt.includes('invalid')) {
                            throw new Error('Trade failed or invalid');
                        } else {
                            safeLog('No explicit message, assuming trade success.');
                            AndroidTrader.onTradeSuccess('MT4 trade completed for ' + foundSymbol + ' | SL: ${stopLoss} | TP: ${takeProfit}');
                            resolve({ success: true });
                        }
                    })
                    .catch(err => {
                        safeLog('Attempt ' + attemptNumber + ' failed: ' + err.message);
                        reject(err);
                    });
            });
        }

        function executeTradeWithRetries() {
            return new Promise(resolve => {
                let attempt = 1;
                let lastError = null;
                const tryNext = () => {
                    if (attempt > MAX_TRADE_ATTEMPTS) {
                        AndroidTrader.onTradeFailure('MT4 trade failed: ' + (lastError ? lastError.message : 'Unknown'));
                        return resolve(JSON.stringify({ success: false }));
                    }
                    attemptTrade(attempt)
                        .then(result => resolve(JSON.stringify(result)))
                        .catch(e => {
                            lastError = e;
                            safeLog('Retrying in ' + RETRY_DELAY_MS + 'ms...');
                            attempt++;
                            setTimeout(tryNext, RETRY_DELAY_MS);
                        });
                };
                tryNext();
            });
        }

        return executeTradeWithRetries();

    } catch (e) {
        safeLog('Unexpected error: ' + (e.message || 'Unknown'));
        if (typeof AndroidTrader !== 'undefined' && AndroidTrader.onTradeFailure)
            AndroidTrader.onTradeFailure('Unexpected error: ' + e.message);
        return JSON.stringify({ success: false, error: e.message });
    }
})();
""".trimIndent()
    }
    /**
     * Generates improved JavaScript for MT4 trading automation.
     * OPTIMIZED VERSION: Reduced delays, immediate element availability checks
     */
    /*private fun createImprovedMT4TradingScript(signal: Signal): String {
        val isBuy = signal.type.uppercase() == "BUY"
        val symbol = signal.symbol.trim().uppercase()
        val takeProfit = if (signal.tp >= 0) signal.tp.toString() else "0.00000"
        val stopLoss = if (signal.sl >= 0) signal.sl.toString() else "0.00000"
        val lotSize = if (signal.lots > 0) signal.lots.toString() else "0.01"
        val comment = signal.comment?.take(150)?.replace("'", "\\'") ?: ""

        return """
(function() {
    try {
        const MAX_TRADE_ATTEMPTS = 5;
        const RETRY_DELAY_MS = 1500;

        function safeLog(message) {
            try {
                if (typeof AndroidTrader !== 'undefined' && typeof AndroidTrader.logMessage === 'function') {
                    AndroidTrader.logMessage(message);
                } else {
                    console.log(message);
                }
            } catch (e) {
                console.log('Logging failed: ' + (e.message || 'Unknown error'));
            }
        }

        safeLog('=== MT4 TRADING SCRIPT STARTED ===');
        safeLog('Symbol: ${symbol}, Type: ${if (isBuy) "BUY" else "SELL"}, Lots: ${lotSize}, TP: ${takeProfit}, SL: ${stopLoss}');

        function delay(ms) {
            return new Promise(resolve => setTimeout(resolve, ms));
        }

        function waitForElement(selector, timeout = 2000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                function check() {
                    const elements = document.querySelectorAll(selector);
                    if (elements.length > 0) {
                        resolve(elements);
                    } else if (Date.now() - start > timeout) {
                        reject(new Error('Element not found: ' + selector));
                    } else {
                        setTimeout(check, 300);
                    }
                }
                check();
            });
        }

        function waitForSymbolsToLoad(minSymbols, timeout = 10000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                safeLog('⏳ Waiting for symbols to load (need at least ' + minSymbols + ' symbols)...');
                
                function check() {
                    const symbolCount = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                    
                    if (symbolCount >= minSymbols) {
                        safeLog('✓ Symbols loaded! Found ' + symbolCount + ' symbols');
                        resolve(symbolCount);
                    } else if (Date.now() - start > timeout) {
                        safeLog('⚠️ Timeout waiting for symbols, proceeding with ' + symbolCount + ' symbols');
                        resolve(symbolCount);
                    } else {
                        setTimeout(check, 500);
                    }
                }
                check();
            });
        }

        function pressKeyAdvanced(key, code, keyCode) {
            const event1 = new KeyboardEvent('keydown', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            const event2 = new KeyboardEvent('keypress', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            const event3 = new KeyboardEvent('keyup', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            document.dispatchEvent(event1);
            document.dispatchEvent(event2);
            document.dispatchEvent(event3);
            
            if (document.activeElement) {
                document.activeElement.dispatchEvent(new KeyboardEvent('keydown', {
                    key: key,
                    code: code,
                    keyCode: keyCode,
                    which: keyCode,
                    bubbles: true,
                    cancelable: true
                }));
                document.activeElement.dispatchEvent(new KeyboardEvent('keyup', {
                    key: key,
                    code: code,
                    keyCode: keyCode,
                    which: keyCode,
                    bubbles: true,
                    cancelable: true
                }));
            }
            
            window.dispatchEvent(new KeyboardEvent('keydown', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true
            }));
            
            safeLog('✓ Pressed key: ' + key + ' (code: ' + code + ', keyCode: ' + keyCode + ')');
        }

        function simulateRightClick(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const centerX = rect.left + rect.width / 2;
                    const centerY = rect.top + rect.height / 2;
                    
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    
                    const mouseDown = new MouseEvent('mousedown', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 2,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    const mouseUp = new MouseEvent('mouseup', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 0,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    const contextMenu = new MouseEvent('contextmenu', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 0,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    el.dispatchEvent(mouseDown);
                    el.dispatchEvent(mouseUp);
                    el.dispatchEvent(contextMenu);
                    
                    safeLog('✓ Right-click executed on TR element');
                    resolve(true);
                } catch (e) {
                    reject(e);
                }
            });
        }

        function simulateDoubleClickOnElement(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const centerX = rect.left + rect.width / 2;
                    const centerY = rect.top + rect.height / 2;
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    const click1 = new MouseEvent('click', { bubbles: true, cancelable: true, clientX: centerX, clientY: centerY });
                    const click2 = new MouseEvent('dblclick', { bubbles: true, cancelable: true, clientX: centerX, clientY: centerY });
                    el.dispatchEvent(click1);
                    setTimeout(() => {
                        el.dispatchEvent(click2);
                        safeLog('✓ Double-click executed on symbol row');
                        resolve(true);
                    }, 200);
                } catch (e) {
                    reject(e);
                }
            });
        }

        function forceClick(el) {
            try {
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                const rect = el.getBoundingClientRect();
                const x = rect.left + rect.width / 2;
                const y = rect.top + rect.height / 2;
                
                el.focus();
                el.click();
                
                const mouseEvents = ['mousedown', 'mouseup', 'click'];
                mouseEvents.forEach(eventType => {
                    const evt = new MouseEvent(eventType, {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        clientX: x,
                        clientY: y
                    });
                    el.dispatchEvent(evt);
                });
            } catch (e) {
                safeLog('Force-click failed: ' + (e.message || 'Unknown'));
            }
        }

        function findSymbolVariations(targetSymbol) {
            const variations = [
                targetSymbol,
                targetSymbol + 'm',
                targetSymbol + 'M',
                targetSymbol + '.m',
                targetSymbol + '.M',
                targetSymbol.replace('USD', 'USDm'),
                targetSymbol + 'pro',
                targetSymbol + 'Pro'
            ];
            return variations;
        }

        async function clickShowAllUsingKeyboard() {
            try {
                safeLog('Step 1: Looking for Market Watch panel...');
                await delay(300);

                safeLog('Step 2: Finding any visible symbol row in Market Watch...');
                const symbolRows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                
                if (symbolRows.length === 0) {
                    throw new Error('No symbol rows found in Market Watch');
                }

                let anyVisibleSymbol = null;
                for (const row of symbolRows) {
                    const symbolCell = row.querySelector('td.symbol');
                    if (symbolCell && symbolCell.textContent.trim().length > 0) {
                        const bidCell = row.querySelectorAll('td')[1];
                        if (bidCell && bidCell.textContent.trim() !== '0.00000' && 
                            bidCell.textContent.trim() !== '0.000' && 
                            bidCell.textContent.trim() !== '0.00' &&
                            bidCell.textContent.trim() !== '0') {
                            anyVisibleSymbol = row;
                            break;
                        }
                    }
                }

                if (!anyVisibleSymbol) {
                    safeLog('⚠️ No loaded symbol found, using first row anyway...');
                    anyVisibleSymbol = symbolRows[0];
                }

                const symbolName = anyVisibleSymbol.querySelector('td.symbol')?.textContent.trim() || 'Unknown';
                safeLog('✓ Found visible symbol row: ' + symbolName);

                const symbolsBeforeShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                safeLog('DEBUG: Symbols visible BEFORE Show All: ' + symbolsBeforeShowAll);

                safeLog('Step 3: Right-clicking on symbol row (TR element)...');
                await simulateRightClick(anyVisibleSymbol);
                await delay(1000);

                safeLog('Step 4: Navigating menu with keyboard - pressing Down 6 times...');
                
                // Press Down arrow 6 times to reach "Show All"
                for (let i = 1; i <= 6; i++) {
                    await delay(150);
                    pressKeyAdvanced('ArrowDown', 'ArrowDown', 40);
                    safeLog('DEBUG: ⬇️  Down key press ' + i + '/6');
                }
                
                await delay(400);
                
                safeLog('Step 5: Pressing Enter to activate "Show All"...');
                pressKeyAdvanced('Enter', 'Enter', 13);
                safeLog('DEBUG: ⏎ Enter key pressed');
                
                safeLog('⏳ Waiting for menu to close and symbols to load...');
                await delay(1500);
                
                const expectedMinSymbols = Math.max(symbolsBeforeShowAll + 10, 30);
                await waitForSymbolsToLoad(expectedMinSymbols, 8000);
                
                const symbolsAfterShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                
                if (symbolsAfterShowAll > symbolsBeforeShowAll) {
                    safeLog('✓✓✓ SUCCESS! Show All worked! Symbols: ' + symbolsBeforeShowAll + ' → ' + symbolsAfterShowAll);
                } else {
                    safeLog('⚠️ WARNING: Symbol count did not increase (' + symbolsBeforeShowAll + ' → ' + symbolsAfterShowAll + ')');
                }

            } catch (e) {
                safeLog('⚠️ Show All process failed: ' + e.message);
                try {
                    pressKeyAdvanced('Escape', 'Escape', 27);
                    await delay(300);
                } catch (e2) {}
            }
        }

        function attemptTrade(attemptNumber) {
            return new Promise(function(resolve, reject) {
                safeLog('=== MT4 Trade Attempt ' + attemptNumber + ' of ' + MAX_TRADE_ATTEMPTS + ' ===');
                waitForElement('table.symbols-table, .page-block table, table tbody tr', 15000)
                    .then(async function() {
                        if (attemptNumber === 1) {
                            await clickShowAllUsingKeyboard();
                        }

                        safeLog('Step 6: Searching for target symbol "${symbol}" and variations...');
                        await delay(300);
                        
                        const rows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                        
                        const foundSymbols = rows.map(row => {
                            const cell = row.querySelector('td.symbol');
                            return cell ? cell.textContent.trim() : '';
                        }).filter(s => s.length > 0);
                        
                        safeLog('DEBUG: Total symbols in Market Watch: ' + foundSymbols.length);
                        
                        const variations = findSymbolVariations('${symbol}');
                        safeLog('DEBUG: Looking for variations: ' + variations.join(', '));
                        
                        let targetRow = null;
                        let foundSymbol = '';
                        
                        for (const variation of variations) {
                            for (const row of rows) {
                                const cell = row.querySelector('td.symbol');
                                if (cell && cell.textContent.trim().toUpperCase() === variation.toUpperCase()) {
                                    targetRow = row;
                                    foundSymbol = cell.textContent.trim();
                                    break;
                                }
                            }
                            if (targetRow) break;
                        }

                        if (!targetRow) {
                            throw new Error('Symbol ${symbol} (or variations) not found in Market Watch. Found ' + foundSymbols.length + ' symbols total.');
                        }

                        safeLog('✓ Found symbol: ' + foundSymbol + ' (searched for ${symbol})');
                        safeLog('Step 7: Double-clicking on symbol row to open order form...');
                        await simulateDoubleClickOnElement(targetRow);

                        safeLog('⏳ Waiting for order form to appear...');
                        await waitForElement('select#symbol, select[name="symbol"], input#volume, input[name="volume"]', 15000);
                        safeLog('✓ Order form detected. Filling parameters...');

                        const volume = document.querySelector('input#volume, input[name="volume"], input.lots');
                        if (volume) {
                            volume.focus();
                            volume.value = '${lotSize}';
                            volume.dispatchEvent(new Event('input', { bubbles: true }));
                            volume.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Volume set to ${lotSize}');
                        }

                        const sl = document.querySelector('input#stoploss, input[name="stoploss"], input[name="sl"]');
                        if (sl) {
                            sl.focus();
                            sl.value = '${stopLoss}';
                            sl.dispatchEvent(new Event('input', { bubbles: true }));
                            sl.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Stop Loss set to ${stopLoss}');
                        }

                        const tp = document.querySelector('input#takeprofit, input[name="takeprofit"], input[name="tp"]');
                        if (tp) {
                            tp.focus();
                            tp.value = '${takeProfit}';
                            tp.dispatchEvent(new Event('input', { bubbles: true }));
                            tp.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Take Profit set to ${takeProfit}');
                        }

                        const commentField = document.querySelector('input#comment, textarea[name="comment"]');
                        if (commentField) {
                            commentField.focus();
                            commentField.value = '${comment}-MentorApp';
                            commentField.dispatchEvent(new Event('input', { bubbles: true }));
                            commentField.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Comment set.');
                        }

                        const typeSelect = document.querySelector('select#ordertype, select[name="type"]');
                        if (typeSelect) {
                            const options = Array.from(typeSelect.options);
                            const marketOpt = options.find(o => (o.text || '').toLowerCase().includes('market'));
                            if (marketOpt) {
                                typeSelect.value = marketOpt.value;
                                typeSelect.dispatchEvent(new Event('change', { bubbles: true }));
                                safeLog('✓ Order type set to Market Execution');
                            }
                        }

                        await delay(100);

                        safeLog('Step 8: Executing ${if (isBuy) "BUY" else "SELL"} order...');
                        let actionBtn = null;
                        if (${isBuy}) {
                            actionBtn = document.querySelector('button.input-button.blue') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('buy'));
                        } else {
                            actionBtn = document.querySelector('button.input-button.red') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('sell'));
                        }

                        if (!actionBtn) throw new Error('Order button not found');

                        forceClick(actionBtn);
                        safeLog('✓ ${if (isBuy) "BUY" else "SELL"} button clicked.');

                        await delay(300);
                        const txt = document.body.innerText.toLowerCase();
                        if (txt.includes('success') || txt.includes('executed') || txt.includes('order')) {
                            safeLog('✓ Trade executed successfully.');
                            AndroidTrader.onTradeSuccess('MT4 trade executed for ' + foundSymbol);
                            resolve({ success: true });
                        } else if (txt.includes('error') || txt.includes('failed') || txt.includes('invalid')) {
                            throw new Error('Trade failed or invalid');
                        } else {
                            safeLog('⚠️ No explicit message, assuming trade success.');
                            AndroidTrader.onTradeSuccess('MT4 trade completed for ' + foundSymbol);
                            resolve({ success: true });
                        }
                    })
                    .catch(err => {
                        safeLog('Attempt ' + attemptNumber + ' failed: ' + err.message);
                        reject(err);
                    });
            });
        }

        function executeTradeWithRetries() {
            return new Promise(resolve => {
                let attempt = 1;
                let lastError = null;
                const tryNext = () => {
                    if (attempt > MAX_TRADE_ATTEMPTS) {
                        AndroidTrader.onTradeFailure('MT4 trade failed: ' + (lastError ? lastError.message : 'Unknown'));
                        return resolve(JSON.stringify({ success: false }));
                    }
                    attemptTrade(attempt)
                        .then(result => resolve(JSON.stringify(result)))
                        .catch(e => {
                            lastError = e;
                            safeLog('Retrying in ' + RETRY_DELAY_MS + 'ms...');
                            attempt++;
                            setTimeout(tryNext, RETRY_DELAY_MS);
                        });
                };
                tryNext();
            });
        }

        return executeTradeWithRetries();

    } catch (e) {
        safeLog('Unexpected error: ' + (e.message || 'Unknown'));
        if (typeof AndroidTrader !== 'undefined' && AndroidTrader.onTradeFailure)
            AndroidTrader.onTradeFailure('Unexpected error: ' + e.message);
        return JSON.stringify({ success: false, error: e.message });
    }
})();
""".trimIndent()
    }*/
    /*private fun createImprovedMT4TradingScript(signal: Signal): String {
        val isBuy = signal.type.uppercase() == "BUY"
        val symbol = signal.symbol.trim().uppercase()
        val takeProfit = if (signal.tp >= 0) signal.tp.toString() else "0.00000"
        val stopLoss = if (signal.sl >= 0) signal.sl.toString() else "0.00000"
        val lotSize = if (signal.lots > 0) signal.lots.toString() else "0.01"
        val comment = signal.comment?.take(150)?.replace("'", "\\'") ?: ""

        return """
(function() {
    try {
        const MAX_TRADE_ATTEMPTS = 5;
        const RETRY_DELAY_MS = 500;

        function safeLog(message) {
            try {
                if (typeof AndroidTrader !== 'undefined' && typeof AndroidTrader.logMessage === 'function') {
                    AndroidTrader.logMessage(message);
                } else {
                    console.log(message);
                }
            } catch (e) {
                console.log('Logging failed: ' + (e.message || 'Unknown error'));
            }
        }

        safeLog('=== MT4 TRADING SCRIPT STARTED ===');

        function delay(ms) {
            return new Promise(resolve => setTimeout(resolve, ms));
        }

        function waitForElement(selector, timeout = 10000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                function check() {
                    const elements = document.querySelectorAll(selector);
                    if (elements.length > 0) {
                        resolve(elements);
                    } else if (Date.now() - start > timeout) {
                        reject(new Error('Element not found: ' + selector));
                    } else {
                        setTimeout(check, 1);
                    }
                }
                check();
            });
        }

        function waitForSymbolsToLoad(minSymbols, timeout = 6000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                function check() {
                    const symbolCount = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                    if (symbolCount >= minSymbols) {
                        resolve(symbolCount);
                    } else if (Date.now() - start > timeout) {
                        resolve(symbolCount);
                    } else {
                        setTimeout(check, 1);
                    }
                }
                check();
            });
        }

        function pressKeyAdvanced(key, code, keyCode) {
            const event1 = new KeyboardEvent('keydown', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            const event2 = new KeyboardEvent('keyup', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            document.dispatchEvent(event1);
            document.dispatchEvent(event2);
            
            if (document.activeElement) {
                document.activeElement.dispatchEvent(event1);
                document.activeElement.dispatchEvent(event2);
            }
        }

        function simulateRightClick(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const centerX = rect.left + rect.width / 2;
                    const centerY = rect.top + rect.height / 2;
                    
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    
                    // Fire contextmenu event
                    const contextMenu = new MouseEvent('contextmenu', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 0,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    el.dispatchEvent(contextMenu);
                    
                    safeLog('Right-click event dispatched on element');
                    resolve(true);
                } catch (e) {
                    safeLog('Right-click error: ' + e.message);
                    reject(e);
                }
            });
        }

        function simulateDoubleClickOnElement(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const centerX = rect.left + rect.width / 2;
                    const centerY = rect.top + rect.height / 2;
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    const dblclick = new MouseEvent('dblclick', { bubbles: true, cancelable: true, clientX: centerX, clientY: centerY });
                    el.dispatchEvent(dblclick);
                    resolve(true);
                } catch (e) {
                    reject(e);
                }
            });
        }

        function forceClick(el) {
            try {
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                el.focus();
                el.click();
                
                const evt = new MouseEvent('click', {
                    bubbles: true,
                    cancelable: true,
                    view: window
                });
                el.dispatchEvent(evt);
            } catch (e) {}
        }

        function findSymbolVariations(targetSymbol) {
            return [
                targetSymbol,
                targetSymbol + 'm',
                targetSymbol + 'M',
                targetSymbol + '.m',
                targetSymbol + '.M',
                targetSymbol.replace('USD', 'USDm'),
                targetSymbol + 'pro',
                targetSymbol + 'Pro'
            ];
        }

        async function clickShowAllUsingKeyboard() {
            try {
                safeLog('Starting Show All Symbols procedure...');
                
                const symbolRows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                
                if (symbolRows.length === 0) {
                    safeLog('ERROR: No symbol rows found');
                    throw new Error('No symbol rows found');
                }

                safeLog('Found ' + symbolRows.length + ' symbol rows initially');

                let anyVisibleSymbol = symbolRows[0];
                for (const row of symbolRows) {
                    const symbolCell = row.querySelector('td.symbol');
                    if (symbolCell && symbolCell.textContent.trim().length > 0) {
                        const bidCell = row.querySelectorAll('td')[1];
                        if (bidCell && bidCell.textContent.trim() !== '0.00000') {
                            anyVisibleSymbol = row;
                            break;
                        }
                    }
                }

                const symbolsBeforeShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                safeLog('Symbols before Show All: ' + symbolsBeforeShowAll);

                // Step 1: Right click on symbol row
                safeLog('Step 1: Right-clicking on symbol row...');
                await simulateRightClick(anyVisibleSymbol);
                await delay(500); // Wait for context menu to fully appear

                // Step 2: Navigate down to "Show All" option
                safeLog('Step 2: Navigating down in menu...');
                const arrowPresses = 7; // Adjust this if needed (6-8 usually works)
                for (let i = 0; i < arrowPresses; i++) {
                    await delay(80); // Small delay between presses
                    pressKeyAdvanced('ArrowDown', 'ArrowDown', 40);
                }
                
                // Step 3: Press Enter to activate
                await delay(250); // Wait a bit longer before Enter
                safeLog('Step 3: Pressing Enter to activate Show All...');
                pressKeyAdvanced('Enter', 'Enter', 13);
                
                // Step 4: Wait for symbols to load
                await delay(800); // Longer wait for symbols to populate
                
                const expectedMinSymbols = Math.max(symbolsBeforeShowAll + 10, 30);
                safeLog('Step 4: Waiting for at least ' + expectedMinSymbols + ' symbols...');
                await waitForSymbolsToLoad(expectedMinSymbols, 10000); // Increased timeout to 10s
                
                const symbolsAfterShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                safeLog('Symbols after Show All: ' + symbolsAfterShowAll);
                
                if (symbolsAfterShowAll > symbolsBeforeShowAll) {
                    safeLog('✓ SUCCESS: Show All worked! Added ' + (symbolsAfterShowAll - symbolsBeforeShowAll) + ' symbols');
                } else {
                    safeLog('⚠ WARNING: Show All may not have worked. Symbol count unchanged.');
                }

            } catch (e) {
                safeLog('✗ ERROR in clickShowAllUsingKeyboard: ' + e.message);
                try {
                    safeLog('Pressing Escape to close any open menus...');
                    pressKeyAdvanced('Escape', 'Escape', 27);
                    await delay(200);
                } catch (e2) {
                    safeLog('Could not press Escape: ' + e2.message);
                }
            }
        }

        async function tryAlternativeShowAll() {
            try {
                safeLog('Trying alternative Show All method...');
                
                // Try to find and click "Show All" link directly
                const showAllLinks = Array.from(document.querySelectorAll('a, button, span')).filter(el => 
                    (el.textContent || '').toLowerCase().includes('show all') || 
                    (el.textContent || '').toLowerCase().includes('showall')
                );
                
                if (showAllLinks.length > 0) {
                    safeLog('Found Show All link, clicking it...');
                    forceClick(showAllLinks[0]);
                    await delay(1000);
                    return true;
                }
                
                return false;
            } catch (e) {
                safeLog('Alternative Show All failed: ' + e.message);
                return false;
            }
        }

        function attemptTrade(attemptNumber) {
            return new Promise(function(resolve, reject) {
                waitForElement('table.symbols-table, .page-block table, table tbody tr', 10000)
                    .then(async function() {
                        safeLog('=== TRADE ATTEMPT #' + attemptNumber + ' ===');
                        
                        if (attemptNumber === 1) {
                            // Try keyboard method first
                            await clickShowAllUsingKeyboard();
                            await delay(500);
                            
                            // If symbols still low, try alternative method
                            const currentSymbolCount = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                            if (currentSymbolCount < 20) {
                                safeLog('Symbol count still low (' + currentSymbolCount + '), trying alternative...');
                                await tryAlternativeShowAll();
                                await delay(500);
                            }
                        }
                        
                        const rows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                        safeLog('Total rows available: ' + rows.length);
                        
                        const variations = findSymbolVariations('${symbol}');
                        safeLog('Looking for symbol variations: ' + variations.join(', '));
                        
                        let targetRow = null;
                        let foundSymbol = '';
                        
                        for (const variation of variations) {
                            for (const row of rows) {
                                const cell = row.querySelector('td.symbol');
                                if (cell && cell.textContent.trim().toUpperCase() === variation.toUpperCase()) {
                                    targetRow = row;
                                    foundSymbol = cell.textContent.trim();
                                    safeLog('✓ MATCH FOUND: ' + foundSymbol + ' (variation: ' + variation + ')');
                                    break;
                                }
                            }
                            if (targetRow) break;
                        }

                        if (!targetRow) {
                            // Log all available symbols for debugging
                            const availableSymbols = rows
                                .map(r => r.querySelector('td.symbol'))
                                .filter(c => c && c.textContent.trim().length > 0)
                                .map(c => c.textContent.trim())
                                .slice(0, 20);
                            
                            safeLog('Available symbols (first 20): ' + availableSymbols.join(', '));
                            throw new Error('Symbol ${symbol} not found. Total symbols: ' + rows.length);
                        }

                        safeLog('Found symbol: ' + foundSymbol + ', double-clicking...');
                        await simulateDoubleClickOnElement(targetRow);
                        await delay(300);

                        await waitForElement('select#symbol, input#volume, input[name="volume"]', 10000);

                        // Helper function to set field value with proper events and delays
                        async function setFieldValue(selector, value, fieldName) {
                            const field = document.querySelector(selector);
                            if (field) {
                                field.focus();
                                await delay(100);
                                
                                // Clear existing value first
                                field.value = '';
                                field.dispatchEvent(new Event('input', { bubbles: true }));
                                await delay(50);
                                
                                // Set new value
                                field.value = value;
                                field.dispatchEvent(new Event('input', { bubbles: true }));
                                field.dispatchEvent(new Event('change', { bubbles: true }));
                                field.blur();
                                await delay(150);
                                
                                // Verify the value was set
                                const actualValue = field.value;
                                safeLog(fieldName + ' set to: ' + actualValue + ' (expected: ' + value + ')');
                                return actualValue === value;
                            }
                            safeLog('Warning: ' + fieldName + ' field not found');
                            return false;
                        }

                        // Set volume/lot size
                        await setFieldValue('input#volume, input[name="volume"], input.lots', '${lotSize}', 'Volume');

                        // Set Stop Loss - CRITICAL
                        const slSet = await setFieldValue('input#stoploss, input[name="stoploss"], input[name="sl"]', '${stopLoss}', 'Stop Loss');
                        if (!slSet && '${stopLoss}' !== '0.00000') {
                            safeLog('WARNING: Stop Loss may not have been set correctly!');
                        }
                        
                        // Set Take Profit - CRITICAL
                        const tpSet = await setFieldValue('input#takeprofit, input[name="takeprofit"], input[name="tp"]', '${takeProfit}', 'Take Profit');
                        if (!tpSet && '${takeProfit}' !== '0.00000') {
                            safeLog('WARNING: Take Profit may not have been set correctly!');
                        }

                        // Set Comment
                        await setFieldValue('input#comment, textarea[name="comment"]', '${comment}-MentorApp', 'Comment');
                        
                        // Extra delay to ensure all values are registered in the MT4 system
                        await delay(400);

                        const typeSelect = document.querySelector('select#ordertype, select[name="type"]');
                        if (typeSelect) {
                            const options = Array.from(typeSelect.options);
                            const marketOpt = options.find(o => (o.text || '').toLowerCase().includes('market'));
                            if (marketOpt) {
                                typeSelect.value = marketOpt.value;
                                typeSelect.dispatchEvent(new Event('change', { bubbles: true }));
                                await delay(100);
                            }
                        }

                        let actionBtn = null;
                        if (${isBuy}) {
                            actionBtn = document.querySelector('button.input-button.blue') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('buy'));
                        } else {
                            actionBtn = document.querySelector('button.input-button.red') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('sell'));
                        }

                        if (!actionBtn) throw new Error('Order button not found');

                        safeLog('All parameters set. Clicking trade button...');
                        forceClick(actionBtn);
                        safeLog('Trade button clicked for ' + foundSymbol + ' with SL: ${stopLoss}, TP: ${takeProfit}');

                        // Trade button clicked! Immediately report success and continue
                        AndroidTrader.onTradeSuccess('MT4 trade executed for ' + foundSymbol + ' | SL: ${stopLoss} | TP: ${takeProfit}');
                        resolve({ success: true });
                    })
                    .catch(err => {
                        reject(err);
                    });
            });
        }

        function executeTradeWithRetries() {
            return new Promise(resolve => {
                let attempt = 1;
                let lastError = null;
                const tryNext = () => {
                    if (attempt > MAX_TRADE_ATTEMPTS) {
                        AndroidTrader.onTradeFailure('MT4 trade failed: ' + (lastError ? lastError.message : 'Unknown'));
                        return resolve(JSON.stringify({ success: false }));
                    }
                    attemptTrade(attempt)
                        .then(result => resolve(JSON.stringify(result)))
                        .catch(e => {
                            lastError = e;
                            attempt++;
                            setTimeout(tryNext, RETRY_DELAY_MS);
                        });
                };
                tryNext();
            });
        }

        return executeTradeWithRetries();

    } catch (e) {
        if (typeof AndroidTrader !== 'undefined' && AndroidTrader.onTradeFailure)
            AndroidTrader.onTradeFailure('Unexpected error: ' + e.message);
        return JSON.stringify({ success: false, error: e.message });
    }
})();
""".trimIndent()
    }*/
}
/*package com.mticon.mentorapp.utils
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import com.mticon.mentorapp.api.models.Signal
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import org.json.JSONObject
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import androidx.annotation.RequiresApi

/**
 * Callback interface for WebViewTrader operations
 */
interface WebViewTraderCallback {
    fun onLoginSuccess()
    fun onLoginFailure(errorMessage: String)
    fun onTradeSuccess(message: String)
    fun onTradeFailure(errorMessage: String)
}

/**
 * WebViewTrader class to automate trading operations in MT4/MT5 web terminals
 */
@RequiresApi(Build.VERSION_CODES.O)
class WebViewTrader(
    private val webView: WebView,
    private val credentials: TradingCredentials,
    private var callback: WebViewTraderCallback? = null
) {
    private val TAG = "WebViewTrader"
    private val handler = Handler(Looper.getMainLooper())
    private var loginAttemptCount = 0
    private val MAX_LOGIN_ATTEMPTS = 3
    private var tradeRetryCount = 0
    private val MAX_TRADE_RETRIES = 10
    private val RETRY_DELAY_MS = 3000L
    private var isPageLoaded = false
    private var pendingSignal: Signal? = null
    private var totalTradesToExecute = 0
    private var tradesExecuted = 0
    private var isProcessingLogin = false
    private var loginRecheckAttempts = 0
    private val MAX_RECHECK_ATTEMPTS = 5
    private val PAGE_STABILITY_DELAY = 2000L
    private var lastPageLoadTime = 0L
    private var isPageStable = false
    private val MT4_DEFAULT_URL = "https://trade.mql5.com/trade"

    init {
        setupWebView()
        setupWebViewClient()
        setupJavaScriptInterface()
    }


    @RequiresApi(Build.VERSION_CODES.O)
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            allowContentAccess = true
            allowFileAccess = true
            databaseEnabled = true
            domStorageEnabled = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                allowUniversalAccessFromFileURLs = true
                allowFileAccessFromFileURLs = true
            }
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            cacheMode = WebSettings.LOAD_DEFAULT
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                @Suppress("DEPRECATION")
                setPluginState(WebSettings.PluginState.ON)
            }
            setGeolocationEnabled(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }
            if (credentials.platformType == "MT4") {
                userAgentString =
                    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
                Log.d(TAG, "Set macOS Chrome user agent for MT4: $userAgentString")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        // Load the URL
        webView.loadUrl(MT4_DEFAULT_URL)

        // **CALL THE SETUPWEBVIEWCLIENT FUNCTION HERE:**
        setupWebViewClient()

        webView.setWebChromeClient(object : WebChromeClient() {
            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                Log.d(TAG, "JS Alert: $message")
                result?.confirm()
                return true
            }

            override fun onJsConfirm(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                Log.d(TAG, "JS Confirm: $message")
                result?.confirm()
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                Log.d(TAG, "JS Prompt: $message, default: $defaultValue")
                result?.confirm(defaultValue)
                return true
            }
        })
        Log.d(TAG, "WebView initialized with enhanced settings for compatibility")
    }

    private fun setupWebViewClient() {
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                Log.d(TAG, "Page loading started: $url")
                isPageLoaded = false
                isPageStable = false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                Log.d(TAG, "Page loading finished: $url")
                lastPageLoadTime = System.currentTimeMillis()
                isPageLoaded = true
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({
                    if (System.currentTimeMillis() - lastPageLoadTime >= PAGE_STABILITY_DELAY && isPageLoaded && !isPageStable) {
                        Log.d(TAG, "Page load stabilized after $PAGE_STABILITY_DELAY ms")
                        isPageStable = true
                        if (!isProcessingLogin) {
                            Log.d(TAG, "Initiating login after page stabilization")
                            login()
                        }
                    }
                }, PAGE_STABILITY_DELAY)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                Log.e(TAG, "WebView error: ${error?.description}")
                isPageLoaded = false
                isPageStable = false
                callback?.onLoginFailure("WebView error: ${error?.description}")
            }
        }
    }

    private fun setupJavaScriptInterface() {
        webView.addJavascriptInterface(object : Any() {
            @JavascriptInterface
            fun onTradeSuccess(message: String) {
                handler.post {
                    Log.d(TAG, "Trade Success: $message")
                    tradeRetryCount = 0
                    tradesExecuted++
                    callback?.onTradeSuccess(message)
                    if (tradesExecuted < totalTradesToExecute) {
                        Log.d(
                            TAG,
                            "Trade $tradesExecuted/$totalTradesToExecute completed, executing next trade"
                        )
                        executeNextTrade()
                    } else {
                        Log.d(TAG, "All $totalTradesToExecute trades completed")
                        pendingSignal = null
                    }
                }
            }

            @JavascriptInterface
            fun onTradeFailure(errorMessage: String) {
                handler.post {
                    Log.e(TAG, "Trade Failure: $errorMessage")
                    tradeRetryCount = 0
                    callback?.onTradeFailure(errorMessage)
                    if (tradesExecuted < totalTradesToExecute) {
                        Log.d(
                            TAG,
                            "Trade $tradesExecuted/$totalTradesToExecute failed, retrying next trade"
                        )
                        executeNextTrade()
                    } else {
                        Log.d(TAG, "All $totalTradesToExecute trades attempted, stopping")
                        pendingSignal = null
                    }
                }
            }

            @JavascriptInterface
            fun logMessage(message: String) {
                handler.post {
                    Log.d(TAG, "JavaScript Log: $message")
                }
            }
        }, "AndroidTrader")
        Log.d(TAG, "JavaScript interface set up for trade execution")
    }

    fun loadTradingTerminal() {
        val url = if (credentials.platformType == "MT4") {
            MT4_DEFAULT_URL
        } else {
            val serverUrl = credentials.server
            if (serverUrl.startsWith("http://") || serverUrl.startsWith("https://")) {
                serverUrl
            } else if (serverUrl.contains(".") && !serverUrl.contains(" ")) {
                "https://$serverUrl"
            } else {
                "https://mt5-demo-web.deriv.com/terminal"
            }
        }
        Log.d(
            TAG,
            "Loading trading terminal: $url (Platform: ${credentials.platformType}, ServerName: ${credentials.serverName})"
        )
        webView.loadUrl(url)
    }

    fun login() {
        if (isProcessingLogin) {
            Log.d(TAG, "Login already in progress, skipping duplicate attempt")
            return
        }
        if (!isPageLoaded || !isPageStable) {
            Log.d(TAG, "Page not stable yet, delaying login attempt")
            handler.postDelayed({ login() }, 2000)
            return
        }
        isProcessingLogin = true
        loginAttemptCount++
        Log.d(
            TAG,
            "Step 1 - Attempting login with account: ${credentials.accountId} (Attempt $loginAttemptCount/$MAX_LOGIN_ATTEMPTS)"
        )

        if (loginAttemptCount > MAX_LOGIN_ATTEMPTS) {
            Log.e(TAG, "Maximum login attempts reached")
            callback?.onLoginFailure("Maximum login attempts reached. Please verify your credentials.")
            isProcessingLogin = false
            return
        }

        val isMT4 = webView.url?.contains("trade.mql5.com") == true ||
                credentials.platformType == "MT4"
        val isMT5 = webView.url?.contains("mt5-demo-web.deriv.com") == true ||
                (credentials.platformType == "MT5" && !isMT4)

        if (!isMT4 && !isMT5) {
            Log.e(TAG, "WebView not ready or unrecognized URL: ${webView.url}")
            handler.postDelayed({ login() }, 2000)
            isProcessingLogin = false
            return
        }

        if (isMT4) {
            loginMT4()
        } else {
            loginMT5()
        }
    }

    private fun loginMT4() {
        Log.d(TAG, "Step 2 - Executing MT4 login script with ENHANCED VERIFICATION")
        Log.d(TAG, "MT4 Credentials - Login: ${credentials.accountId}, Server: ${credentials.serverName}")

        val loginScript = """
        (function() {
            try {
                console.log('=== MT4 LOGIN SCRIPT STARTED ===');
                console.log('Login ID: ${credentials.accountId}');
                console.log('Server: ${credentials.serverName}');
                console.log('Password length: ${credentials.password.length}');
                
                // Step 1: Find all login elements
                var loginInput = document.querySelector('input#login');
                var passwordInput = document.querySelector('input#password');
                var serverInput = document.querySelector('input#server');
                var connectButton = null;
                
                // Try finding buttons with text like OK, Login, or Connect
                var allButtons = document.querySelectorAll('button, input[type="button"], input[type="submit"]');
                connectButton = Array.from(allButtons).find(function(btn) {
                    var text = (btn.textContent || btn.value || '').toLowerCase();
                    return text.includes('ok') || text.includes('login') || text.includes('connect');
                });
                
                console.log('Initial element search:',
                    'login:', !!loginInput,
                    'password:', !!passwordInput,
                    'server:', !!serverInput,
                    'button:', !!connectButton);
                
                // Fallback selectors if missing
                if (!loginInput)
                    loginInput = document.querySelector('input[type="text"][placeholder*="Login"], input[name="login"]');
                if (!passwordInput)
                    passwordInput = document.querySelector('input[type="password"], input[name="password"]');
                if (!serverInput)
                    serverInput = document.querySelector('input[type="text"][placeholder*="Server"], input[name="server"]');

                if (!connectButton) {
                    var btnCandidates = document.querySelectorAll('button, input');
                    connectButton = Array.from(btnCandidates).find(function(b) {
                        var t = (b.textContent || b.value || '').toLowerCase();
                        return t.includes('ok') || t.includes('connect') || t.includes('login');
                    });
                }

                if (!loginInput || !passwordInput || !serverInput || !connectButton) {
                    console.error('Missing required elements');
                    return JSON.stringify({ success: false, error: 'Missing required elements' });
                }

                // Step 2: Clear all fields
                loginInput.value = '';
                passwordInput.value = '';
                serverInput.value = '';

                // Step 3: Set login
                loginInput.focus();
                loginInput.value = '${credentials.accountId}';
                loginInput.dispatchEvent(new Event('input', { bubbles: true }));
                loginInput.dispatchEvent(new Event('change', { bubbles: true }));
                loginInput.blur();

                // Step 4: Set password
                setTimeout(function() {
                    passwordInput.focus();
                    passwordInput.value = '${credentials.password}';
                    passwordInput.dispatchEvent(new Event('input', { bubbles: true }));
                    passwordInput.dispatchEvent(new Event('change', { bubbles: true }));
                    passwordInput.blur();
                }, 300);

                // Step 5: Set server
                setTimeout(function() {
                    serverInput.focus();
                    serverInput.value = '${credentials.serverName}';
                    serverInput.dispatchEvent(new Event('input', { bubbles: true }));
                    serverInput.dispatchEvent(new Event('change', { bubbles: true }));
                    serverInput.blur();
                }, 600);

                // Step 6: Click OK (or Login/Connect)
                setTimeout(function() {
                    connectButton.disabled = false;
                    connectButton.click();
                    console.log('MT4 OK button clicked successfully');
                }, 1000);

                return JSON.stringify({ success: true, message: 'MT4 login attempt initiated' });
            } catch (e) {
                console.error('MT4 login error:', e);
                return JSON.stringify({ success: false, error: e.message });
            }
        })();
    """.trimIndent()

        webView.evaluateJavascript(loginScript) { result ->
            Log.d(TAG, "Step 3 - MT4 login script result: $result")
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else result

                val jsonResult = JSONObject(cleanedResult)
                val success = jsonResult.optBoolean("success", false)

                if (success) {
                    Log.d(TAG, "Step 4 - MT4 login form submitted successfully, checking login status...")
                    handler.postDelayed({
                        checkMT4LoginStatus { isLoggedIn ->
                            if (isLoggedIn) {
                                Log.d(TAG, "Step 5 - MT4 login successful")
                                callback?.onLoginSuccess()
                                executeTradeAfterLogin()
                            } else {
                                Log.e(TAG, "Step 5 - MT4 login failed, retrying...")
                                if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                                    isProcessingLogin = false
                                    login()
                                } else {
                                    callback?.onLoginFailure("MT4 login failed after all attempts")
                                }
                            }
                        }
                    }, 8000)
                } else {
                    Log.e(TAG, "Step 4 - MT4 login script failed: ${jsonResult.optString("error")}")
                    if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                        isProcessingLogin = false
                        handler.postDelayed({ login() }, 3000)
                    } else {
                        callback?.onLoginFailure("MT4 login script failed: ${jsonResult.optString("error")}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Step 4 - Error processing MT4 login result: ${e.message}")
                if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                    isProcessingLogin = false
                    handler.postDelayed({ login() }, 3000)
                } else {
                    callback?.onLoginFailure("Error processing MT4 login result: ${e.message}")
                }
            }
        }
    }

    private fun checkMT4LoginStatus(callback: (Boolean) -> Unit) {
        if (!isPageLoaded) {
            Log.d(TAG, "Page not loaded for MT4 login status check, delaying...")
            handler.postDelayed({ checkMT4LoginStatus(callback) }, 2000)
            return
        }

        Log.d(TAG, "Checking MT4 login status (Attempt $loginRecheckAttempts/$MAX_RECHECK_ATTEMPTS)")

        val checkLoginScript = """
        (function() {
            try {
                var indicators = {
                    accountPanel: document.querySelector('#accountPanel, .account-panel') !== null,
                    balanceDisplay: document.querySelector('#balance, .balance, [data-field="balance"]') !== null,
                    marketWatchPanel: document.querySelector('#marketWatchPanel, .market-watch, .symbol-list') !== null,
                    ordersPanel: document.querySelector('#historyPanel, .order-history, .trades') !== null,
                    loginFormAbsent: document.querySelector('#login, #password, #server') === null,
                    userInfo: document.body.innerText.match(/Balance:|Account:|Trading|Chart|Market|History/) !== null,
                    tradingButtons: document.querySelectorAll('button, .button, [role="button"]').length > 5
                };
                
                var confidence = 0;
                if (indicators.accountPanel) confidence += 20;
                if (indicators.balanceDisplay) confidence += 20;
                if (indicators.marketWatchPanel) confidence += 20;
                if (indicators.ordersPanel) confidence += 20;
                if (indicators.loginFormAbsent) confidence += 20;
                if (indicators.userInfo) confidence += 20;
                if (indicators.tradingButtons) confidence += 10;
                
                console.log('MT4 login check confidence:', confidence, JSON.stringify(indicators));
                
                return JSON.stringify({
                    isLoggedIn: confidence >= 40,
                    confidence: confidence,
                    indicators: indicators
                });
            } catch (e) {
                return JSON.stringify({ isLoggedIn: false, error: e.message });
            }
        })();
    """.trimIndent()

        webView.evaluateJavascript(checkLoginScript) { result ->
            Log.d(TAG, "MT4 login status check result: $result")
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else result

                val jsonResult = JSONObject(cleanedResult)
                val isLoggedIn = jsonResult.optBoolean("isLoggedIn", false)
                val confidence = jsonResult.optInt("confidence", 0)

                if (isLoggedIn) {
                    loginRecheckAttempts = 0
                    callback(true)
                } else if (loginRecheckAttempts < MAX_RECHECK_ATTEMPTS) {
                    loginRecheckAttempts++
                    handler.postDelayed({ checkMT4LoginStatus(callback) }, RETRY_DELAY_MS)
                } else {
                    loginRecheckAttempts = 0
                    callback(false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error parsing MT4 login check result: ${e.message}")
                if (loginRecheckAttempts < MAX_RECHECK_ATTEMPTS) {
                    loginRecheckAttempts++
                    handler.postDelayed({ checkMT4LoginStatus(callback) }, RETRY_DELAY_MS)
                } else {
                    loginRecheckAttempts = 0
                    callback(false)
                }
            }
        }
    }

    private fun loginMT5() {
        checkLoginStatus { isLoggedIn ->
            if (isLoggedIn) {
                Log.d(TAG, "Step 2 - User is already logged in, proceeding with trade")
                callback?.onLoginSuccess()
                executeTradeAfterLogin()
            } else {
                Log.d(TAG, "Step 2 - User not logged in, performing login")
                performLogin()
            }
            isProcessingLogin = false
        }
    }

    private fun checkLoginStatus(callback: (Boolean) -> Unit) {
        if (!isPageLoaded || !isPageStable) {
            Log.d(TAG, "Page not stable for login status check, delaying...")
            handler.postDelayed({ checkLoginStatus(callback) }, RETRY_DELAY_MS)
            return
        }

        Log.d(
            TAG,
            "Step 1 - Checking login status (Attempt $loginRecheckAttempts/$MAX_RECHECK_ATTEMPTS)"
        )
        val checkLoginScript = """
        (function() {
            try {
                var indicators = {
                    accountInTitle: document.title.includes('${credentials.accountId}'),
                    tradingButtons: Array.from(document.querySelectorAll('button, [role="button"]')).some(btn => 
                        btn.textContent.toLowerCase().includes('new order') ||
                        btn.textContent.toLowerCase().includes('symbol')),
                    balanceElement: document.body.innerText.match(/\d+\.\d{2}/) && 
                                   document.body.innerText.toLowerCase().includes('balance'),
                    searchBar: Array.from(document.querySelectorAll('input')).some(input => 
                        input.placeholder.toLowerCase().includes('search symbol')),
                    loginFormAbsent: document.querySelector('input[placeholder*="Account ID" i], input[placeholder*="Login" i], input[type="password"]') === null,
                    logoutButton: document.querySelector('[class*="logout"], [id*="logout"]') !== null,
                    chartElement: document.querySelector('[class*="chart"], [id*="chart"]') !== null
                };
                var confidence = 0;
                if (indicators.accountInTitle) confidence += 20;
                if (indicators.tradingButtons) confidence += 20;
                if (indicators.balanceElement) confidence += 20;
                if (indicators.searchBar) confidence += 20;
                if (indicators.loginFormAbsent) confidence += 20;
                if (indicators.logoutButton) confidence += 10;
                if (indicators.chartElement) confidence += 20;
                return JSON.stringify({
                    isLoggedIn: confidence >= 20,
                    confidence: confidence,
                    indicators: indicators
                });
            } catch (e) {
                return JSON.stringify({ isLoggedIn: false, error: e.message });
            }
        })();
        """.trimIndent()

        webView.evaluateJavascript(checkLoginScript) { result ->
            Log.d(TAG, "Step 2 - Raw login status result: $result")
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else {
                    result
                }
                Log.d(TAG, "Step 2 - Cleaned login status result: $cleanedResult")
                val jsonResult = JSONObject(cleanedResult)
                val isLoggedIn = jsonResult.optBoolean("isLoggedIn", false)
                val confidence = jsonResult.optInt("confidence", 0)
                Log.d(
                    TAG,
                    "Step 2 - Parsed login status: isLoggedIn=$isLoggedIn, confidence=$confidence"
                )
                if (isLoggedIn || confidence >= 20) {
                    loginRecheckAttempts = 0
                    callback(true)
                } else if (loginRecheckAttempts < MAX_RECHECK_ATTEMPTS) {
                    Log.d(TAG, "Step 3 - Login confidence too low ($confidence), rechecking...")
                    loginRecheckAttempts++
                    handler.postDelayed({
                        checkLoginStatus(callback)
                    }, RETRY_DELAY_MS)
                } else {
                    Log.d(TAG, "Step 3 - Login not confirmed after $MAX_RECHECK_ATTEMPTS attempts")
                    loginRecheckAttempts = 0
                    callback(false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Step 2 - Error parsing login check result: ${e.message}")
                if (loginRecheckAttempts < MAX_RECHECK_ATTEMPTS) {
                    Log.d(
                        TAG,
                        "Step 3 - Rechecking due to parsing error (Attempt $loginRecheckAttempts/$MAX_RECHECK_ATTEMPTS)"
                    )
                    loginRecheckAttempts++
                    handler.postDelayed({
                        checkLoginStatus(callback)
                    }, RETRY_DELAY_MS)
                } else {
                    Log.d(
                        TAG,
                        "Step 3 - Login check failed after $MAX_RECHECK_ATTEMPTS attempts due to parsing error"
                    )
                    loginRecheckAttempts = 0
                    callback(false)
                }
            }
        }
    }

    private fun performLogin() {
        Log.d(TAG, "Step 3 - Executing login script")
        val loginScript = """
        (function() {
            try {
                var elements = {
                    login: document.querySelector('input[placeholder*="Account ID" i], input[placeholder*="Login" i], input[name*="login" i]'),
                    password: document.querySelector('input[type="password"], input[placeholder*="Password" i], input[name*="password" i]'),
                    server: document.querySelector('input[placeholder*="Server" i], input[name*="server" i], select[name*="server" i]'),
                    connectButton: Array.from(document.querySelectorAll('button')).find(btn => 
                        btn.textContent.toLowerCase().includes('connect') || 
                        btn.textContent.toLowerCase().includes('login') || 
                        btn.textContent.toLowerCase().includes('sign in') || 
                        btn.textContent.toLowerCase().includes('submit'))
                };
                console.log('Found elements:', JSON.stringify(elements));
                if (!elements.login || !elements.password || !elements.connectButton) {
                    return JSON.stringify({
                        success: false,
                        error: 'Missing required elements: ' + 
                               (!elements.login ? 'login ' : '') +
                               (!elements.password ? 'password ' : '') +
                               (!elements.connectButton ? 'connect button' : '')
                    });
                }
                elements.login.focus();
                elements.login.value = '${credentials.accountId}';
                elements.login.dispatchEvent(new Event('input', { bubbles: true }));
                elements.password.focus();
                elements.password.value = '${credentials.password}';
                elements.password.dispatchEvent(new Event('input', { bubbles: true }));
                if (elements.server && '${credentials.server}'.length > 0) {
                    elements.server.focus();
                    elements.server.value = '${credentials.server}';
                    elements.server.dispatchEvent(new Event('input', { bubbles: true }));
                }
                elements.connectButton.click();
                return JSON.stringify({ success: true, message: 'Login attempt initiated' });
            } catch (e) {
                console.error('Login error:', e);
                return JSON.stringify({ success: false, error: 'Exception: ' + e.message });
            }
        })();
        """.trimIndent()

        webView.evaluateJavascript(loginScript) { result ->
            Log.d(TAG, "Step 4 - Raw login script result: $result")
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else {
                    result
                }
                Log.d(TAG, "Step 4 - Cleaned login script result: $cleanedResult")
                val jsonResult = JSONObject(cleanedResult)
                val success = jsonResult.optBoolean("success", false)
                if (success) {
                    Log.d(
                        TAG,
                        "Step 5 - Login form submitted, waiting for page to reload and recheck..."
                    )
                    handler.postDelayed({
                        checkLoginStatus { isLoggedIn ->
                            if (isLoggedIn) {
                                Log.d(
                                    TAG,
                                    "Step 6 - Login successful after recheck, proceeding with trade"
                                )
                                callback?.onLoginSuccess()
                                executeTradeAfterLogin()
                            } else {
                                Log.e(TAG, "Step 6 - Login failed after recheck")
                                if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                                    login()
                                } else {
                                    callback?.onLoginFailure("Login failed after all attempts")
                                }
                            }
                        }
                    }, 5000L)
                } else {
                    Log.e(TAG, "Step 5 - Login script failed: ${jsonResult.optString("error")}")
                    if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                        handler.postDelayed({ login() }, 3000)
                    } else {
                        callback?.onLoginFailure("Login script failed: ${jsonResult.optString("error")}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Step 5 - Error processing login result: ${e.message}")
                if (loginAttemptCount < MAX_LOGIN_ATTEMPTS) {
                    handler.postDelayed({ login() }, 3000)
                } else {
                    callback?.onLoginFailure("Error processing login result: ${e.message}")
                }
            }
        }
    }

    fun executeTrade(signal: Signal, totalTrades: Int) {
        Log.d(TAG, "Initiating $totalTrades trade(s) with signal: $signal")
        pendingSignal = signal
        totalTradesToExecute = totalTrades.coerceIn(1, 100) // Ensure reasonable bounds
        tradesExecuted = 0
        if (isPageLoaded && isPageStable) {
            Log.d(TAG, "Page already loaded and stable, proceeding with login check")
            login()
        } else {
            Log.d(TAG, "Page not loaded or not stable, loading terminal")
            loadTradingTerminal()
        }
    }

    private fun executeTradeAfterLogin() {
        val signal = pendingSignal
        if (signal == null) {
            Log.e(TAG, "No pending signal to execute trade")
            callback?.onTradeFailure("No pending signal to execute trade")
            return
        }

        if (totalTradesToExecute <= 0) {
            Log.e(TAG, "Invalid number of trades to execute: $totalTradesToExecute")
            callback?.onTradeFailure("Invalid number of trades: $totalTradesToExecute")
            return
        }

        Log.d(TAG, "Starting execution of $totalTradesToExecute trade(s) for signal: $signal")
        executeNextTrade()
    }

    private fun executeNextTrade() {
        val signal = pendingSignal ?: return
        if (tradesExecuted >= totalTradesToExecute) {
            Log.d(TAG, "All $totalTradesToExecute trades completed or attempted")
            pendingSignal = null
            return
        }

        if (tradeRetryCount >= MAX_TRADE_RETRIES) {
            Log.e(
                TAG,
                "Max trade retries ($MAX_TRADE_RETRIES) reached for trade ${tradesExecuted + 1}, proceeding to next trade"
            )
            tradeRetryCount = 0
            callback?.onTradeSuccess("Trade ${tradesExecuted + 1}/$totalTradesToExecute skipped after max retries")
            tradesExecuted++
            executeNextTrade()
            return
        }

        tradeRetryCount++
        Log.d(
            TAG,
            "Step 7 - Executing trade ${tradesExecuted + 1}/$totalTradesToExecute, attempt $tradeRetryCount/$MAX_TRADE_RETRIES for signal: $signal"
        )

        val isMT5 = webView.url?.contains("mt5-demo-web.deriv.com") == true
        val isMT4 = webView.url?.contains("trade.mql5.com") == true ||
                credentials.platformType == "MT4"

        val tradeScript = if (isMT4 || credentials.platformType == "MT4") {
            createImprovedMT4TradingScript(signal)
        } else {
            createImprovedMT5TradingScript(signal)
        }

        webView.evaluateJavascript(tradeScript) { result ->
            Log.d(TAG, "Step 8 - Trade execution result: $result")
            // JavascriptInterface handles everything - don't duplicate!
            try {
                val cleanedResult = if (result.startsWith("\"") && result.endsWith("\"")) {
                    result.substring(1, result.length - 1).replace("\\\"", "\"")
                } else { result }
                Log.d(TAG, "JavaScript return value: $cleanedResult")
            } catch (e: Exception) {
                Log.e(TAG, "Error logging result: ${e.message}")
            }
        }
    }


    /**
     * Generates improved JavaScript for MT5 trading automation with multi-broker support.
     */
    private fun createImprovedMT5TradingScript(signal: Signal): String {
        val isBuy = signal.type.uppercase() == "BUY"
        val actionType = if (isBuy) "Buy by Market" else "Sell by Market"
        val symbol = signal.symbol.trim().lowercase().replace(Regex("\\s+"), " ")
        val takeProfit = if (signal.tp >= 0) signal.tp.toString() else "0.0"
        val stopLoss = if (signal.sl >= 0) signal.sl.toString() else "0.0"
        val lotSize = if (signal.lots > 0) signal.lots.toString() else "0.01"
        val comment = signal.comment?.take(100)?.replace("'", "\\'") ?: ""
        Log.d(TAG, "DEBUG - Comment: '$comment' | Signal: ${signal.id} | Symbol: ${signal.symbol}")
        return """
(function() {
    try {
        const MAX_TRADE_ATTEMPTS = 5;
        const RETRY_DELAY_MS = 2000;
        const INPUT_CHECK_DELAY_MS = 500;
        const MAX_INPUT_RETRIES = 3;
        const TOTAL_TRADES = ${totalTradesToExecute};
        let tradeClickCount = 0;

        function safeLog(message) {
            try {
                if (typeof AndroidTrader !== 'undefined' && typeof AndroidTrader.logMessage === 'function') {
                    AndroidTrader.logMessage(message);
                } else {
                    console.log(message);
                }
            } catch (e) {
                console.log('Logging failed: ' + (e.message || 'Unknown error'));
            }
        }

        safeLog('Step 1 - JavaScript execution started for trade: ${symbol}');
        safeLog('Signal details: ID=${signal.id}, Symbol=${symbol}, Type=${signal.type}, Price=${signal.price}, TP=${takeProfit}, SL=${stopLoss}, Lots=${lotSize}, Comment=${comment}, Total Trades=${totalTradesToExecute}');

        function debugDOM(selector, context) {
            try {
                if (!context) context = 'Debug';
                const elements = document.querySelectorAll(selector || '*');
                safeLog(context + ': Found ' + elements.length + ' elements');
                if (elements.length > 0) {
                    const sampleSize = Math.min(5, elements.length);
                    for (let i = 0; i < sampleSize; i++) {
                        const el = elements[i];
                        const classes = Array.from(el.classList || []).join('.');
                        const text = (el.textContent || '').trim().substring(0, 50);
                        safeLog(context + ' Element ' + i + ': Tag=' + el.tagName +
                              ', Classes=' + classes +
                              ', Text=' + text +
                              ', Title=' + (el.getAttribute('title') || 'none'));
                    }
                }
            } catch (e) {
                safeLog(context + ' debug failed: ' + (e.message || 'Unknown error'));
            }
        }

        function inspectContextMenu() {
            safeLog('=== INSPECTING CONTEXT MENU ===');
            
            // Look for any recently appeared menus
            var recentMenus = document.querySelectorAll('.context-menu, .menu, [role="menu"], .popup-menu, ul[style*="display"]');
            safeLog('Found ' + recentMenus.length + ' potential context menus');
            
            if (recentMenus.length > 0) {
                Array.from(recentMenus).forEach(function(menu, idx) {
                    safeLog('Menu ' + idx + ': ' + menu.tagName + ', class: ' + menu.className);
                    var items = menu.querySelectorAll('a, li, div, span');
                    safeLog('Menu ' + idx + ' has ' + items.length + ' items');
                    
                    Array.from(items).slice(0, 10).forEach(function(item, itemIdx) {
                        safeLog('  Item ' + itemIdx + ': "' + item.textContent.trim().substring(0, 30) + '" (title: ' + (item.getAttribute('title') || 'none') + ')');
                    });
                });
            }
            
            safeLog('=== END CONTEXT MENU INSPECTION ===');
        }

        function removeObstructions() {
            try {
                var overlays = document.querySelectorAll('.overlay, .modal-backdrop, [class*="overlay"]');
                overlays.forEach(function(el) {
                    if (el.style.display !== 'none') {
                        safeLog('Removing overlay: ' + el.className);
                        el.style.display = 'none';
                    }
                });
                
                var disabledParents = document.querySelectorAll('[disabled], [aria-disabled="true"]');
                disabledParents.forEach(function(el) {
                    var tradeButton = document.querySelector('button.trade-button');
                    if (tradeButton && el.contains(tradeButton)) {
                        safeLog('Removing disabled state from parent');
                        el.removeAttribute('disabled');
                        el.removeAttribute('aria-disabled');
                    }
                });
            } catch (e) {
                safeLog('Could not remove obstructions: ' + (e.message || 'Unknown error'));
            }
        }

        function waitForElement(selector, timeout, delayAfter) {
            if (timeout === undefined) timeout = 30000;
            if (delayAfter === undefined) delayAfter = 500;
            return new Promise(function(resolve, reject) {
                var startTime = Date.now();
                safeLog('Waiting for element: ' + selector);
                function check() {
                    var elements = document.querySelectorAll(selector);
                    if (elements.length > 0) {
                        safeLog('Found ' + elements.length + ' elements for: ' + selector);
                        setTimeout(function() { resolve(elements); }, delayAfter);
                    } else if (Date.now() - startTime > timeout) {
                        debugDOM('body > *', 'Timeout DOM - ' + selector);
                        reject(new Error('Element not found after ' + timeout + 'ms: ' + selector));
                    } else {
                        setTimeout(check, 300);
                    }
                }
                check();
            });
        }

        function waitForElementMultiSelector(selectors, timeout, delayAfter) {
            if (timeout === undefined) timeout = 30000;
            if (delayAfter === undefined) delayAfter = 500;
            return new Promise(function(resolve, reject) {
                var startTime = Date.now();
                safeLog('Waiting for element with multiple selectors: ' + JSON.stringify(selectors));
                
                function check() {
                    for (var i = 0; i < selectors.length; i++) {
                        var selector = selectors[i];
                        var elements = null;
                        
                        try {
                            if (selector.type === 'xpath') {
                                var result = document.evaluate(selector.value, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null);
                                var element = result.singleNodeValue;
                                if (element) {
                                    elements = [element];
                                    safeLog('Found element using XPath: ' + selector.value);
                                }
                            } else {
                                elements = document.querySelectorAll(selector.value);
                                if (elements.length > 0) {
                                    safeLog('Found ' + elements.length + ' elements using CSS selector: ' + selector.value);
                                }
                            }
                        } catch (e) {
                            safeLog('Selector failed: ' + selector.value + ' - ' + (e.message || 'Unknown error'));
                            continue;
                        }
                        
                        if (elements && elements.length > 0) {
                            setTimeout(function() { resolve(elements); }, delayAfter);
                            return;
                        }
                    }
                    
                    if (Date.now() - startTime > timeout) {
                        debugDOM('body > *', 'Timeout DOM - Multi selector');
                        reject(new Error('Element not found after ' + timeout + 'ms with any selector'));
                    } else {
                        setTimeout(check, 300);
                    }
                }
                check();
            });
        }

        function delay(ms) {
            return new Promise(function(resolve) { setTimeout(resolve, ms); });
        }

        function safeClick(element, description) {
            return new Promise(function(resolve, reject) {
                var attempts = 0;
                var MAX_RETRIES = 3;
                function tryClick() {
                    attempts++;
                    try {
                        safeLog('Attempting to click ' + description + ' (attempt ' + attempts + ')');
                        if (!element || typeof element.click !== 'function') {
                            throw new Error('Invalid element for clicking');
                        }
                        element.click();
                        safeLog('Successfully clicked ' + description);
                        if (description.includes('trade button') || description.includes('Buy by Market') || description.includes('Sell by Market')) {
                            tradeClickCount++;
                            safeLog('Trade button click count incremented to: ' + tradeClickCount);
                        }
                        resolve(true);
                    } catch (e) {
                        if (attempts >= MAX_RETRIES) {
                            safeLog('Failed to click ' + description + ' after ' + MAX_RETRIES + ' attempts: ' + (e.message || 'Unknown error'));
                            reject(new Error('Failed to click ' + description + ': ' + (e.message || 'Unknown error')));
                        } else {
                            safeLog('Click failed, retrying in 500ms: ' + (e.message || 'Unknown error'));
                            setTimeout(tryClick, 500);
                        }
                    }
                }
                tryClick();
            });
        }

        function advancedClick(element, description) {
            return new Promise(function(resolve, reject) {
                safeLog('Advanced click for: ' + description);
                
                if (!element) {
                    return reject(new Error('Element is null for: ' + description));
                }
                
                if (element.disabled || element.hasAttribute('disabled')) {
                    safeLog('WARNING: Button is disabled, attempting to enable...');
                    element.disabled = false;
                    element.removeAttribute('disabled');
                }
                
                try {
                    element.scrollIntoView({ behavior: 'smooth', block: 'center' });
                    safeLog('Scrolled button into view');
                } catch (e) {
                    safeLog('Scroll failed: ' + (e.message || 'Unknown error'));
                }
                
                delay(300).then(function() {
                    var clickSuccess = false;
                    
                    try {
                        safeLog('Attempt 1: Standard click()');
                        element.click();
                        clickSuccess = true;
                        safeLog('✓ Standard click successful');
                    } catch (e) {
                        safeLog('Standard click failed: ' + (e.message || 'Unknown error'));
                    }
                    
                    if (!clickSuccess) {
                        try {
                            safeLog('Attempt 2: MouseEvent click');
                            var clickEvent = new MouseEvent('click', {
                                view: window,
                                bubbles: true,
                                cancelable: true,
                                buttons: 1
                            });
                            element.dispatchEvent(clickEvent);
                            clickSuccess = true;
                            safeLog('✓ MouseEvent click successful');
                        } catch (e) {
                            safeLog('MouseEvent click failed: ' + (e.message || 'Unknown error'));
                        }
                    }
                    
                    if (!clickSuccess) {
                        try {
                            safeLog('Attempt 3: Direct mousedown/mouseup');
                            element.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
                            element.dispatchEvent(new MouseEvent('mouseup', { bubbles: true }));
                            element.dispatchEvent(new MouseEvent('click', { bubbles: true }));
                            clickSuccess = true;
                            safeLog('✓ Direct event dispatch successful');
                        } catch (e) {
                            safeLog('Direct event dispatch failed: ' + (e.message || 'Unknown error'));
                        }
                    }
                    
                    if (!clickSuccess) {
                        try {
                            safeLog('Attempt 4: PointerEvent click');
                            element.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true }));
                            element.dispatchEvent(new PointerEvent('pointerup', { bubbles: true }));
                            element.dispatchEvent(new PointerEvent('click', { bubbles: true }));
                            clickSuccess = true;
                            safeLog('✓ PointerEvent click successful');
                        } catch (e) {
                            safeLog('PointerEvent click failed: ' + (e.message || 'Unknown error'));
                        }
                    }
                    
                    if (clickSuccess) {
                        if (description.includes('trade button') || description.includes('Buy by Market') || description.includes('Sell by Market')) {
                            tradeClickCount++;
                            safeLog('Trade button click count incremented to: ' + tradeClickCount);
                        }
                        safeLog('Trade button clicked successfully');
                        resolve(true);
                    } else {
                        reject(new Error('All click methods failed for: ' + description));
                    }
                });
            });
        }

        function setInputValueWithRetry(selectorInfo, value, description, maxAttempts) {
            if (maxAttempts === undefined) maxAttempts = MAX_INPUT_RETRIES;
            return new Promise(function(resolve, reject) {
                var attempts = 0;
                function trySetValue() {
                    attempts++;
                    safeLog('Attempt ' + attempts + ' to set ' + description + ' to: ' + value);
                    var input = null;
                    
                    if (selectorInfo.selectors) {
                        for (var i = 0; i < selectorInfo.selectors.length; i++) {
                            var sel = selectorInfo.selectors[i];
                            try {
                                if (sel.type === 'xpath') {
                                    var result = document.evaluate(sel.value, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null);
                                    input = result.singleNodeValue;
                                    if (input) {
                                        safeLog('Found input using XPath: ' + sel.value);
                                        break;
                                    }
                                } else {
                                    input = document.querySelector(sel.value);
                                    if (input) {
                                        safeLog('Found input using CSS selector: ' + sel.value);
                                        break;
                                    }
                                }
                            } catch (e) {
                                safeLog('Selector failed: ' + sel.value);
                            }
                        }
                    }
                    
                    if (!input) {
                        if (attempts >= maxAttempts) {
                            debugDOM('input, textarea', 'Available inputs - ' + description);
                            return reject(new Error(description + ' input not found after ' + maxAttempts + ' attempts'));
                        }
                        return delay(INPUT_CHECK_DELAY_MS).then(trySetValue);
                    }
                    
                    try {
                        safeLog(description + ' input found. Current value: ' + (input.value || 'empty'));
                        input.focus();
                        input.select();
                        input.value = value;
                        input.dispatchEvent(new Event('input', { bubbles: true, cancelable: true }));
                        input.dispatchEvent(new Event('change', { bubbles: true, cancelable: true }));
                        input.dispatchEvent(new Event('blur', { bubbles: true, cancelable: true }));
                        delay(200).then(function() {
                            var actualValue = input.value;
                            safeLog(description + ' value after setting: ' + actualValue);
                            var valuesMatch = actualValue === value.toString() ||
                                             (value === "0" && actualValue === "0.0000") ||
                                             (value === 0 && actualValue === "0.0000") ||
                                             (description === 'volume' && parseFloat(actualValue) === parseFloat(value));
                            if (!valuesMatch) {
                                if (attempts >= maxAttempts) {
                                    safeLog('ERROR: Failed to set ' + description + ' - Expected: ' + value + ', Actual: ' + actualValue);
                                    return reject(new Error('Failed to set ' + description + ' value after ' + maxAttempts + ' attempts'));
                                } else {
                                    safeLog('Value not set correctly, retrying... (Expected: ' + value + ', Got: ' + actualValue + ')');
                                    return delay(INPUT_CHECK_DELAY_MS).then(trySetValue);
                                }
                            } else {
                                safeLog('SUCCESS: ' + description + ' successfully set to ' + value);
                                resolve(actualValue);
                            }
                        });
                    } catch (error) {
                        if (attempts >= maxAttempts) {
                            return reject(new Error('Error setting ' + description + ': ' + (error.message || 'Unknown error')));
                        }
                        safeLog('Error setting value, retrying: ' + (error.message || 'Unknown error'));
                        delay(INPUT_CHECK_DELAY_MS).then(trySetValue);
                    }
                }
                trySetValue();
            });
        }

        function attemptTrade(attemptNumber) {
            return new Promise(function(resolve, reject) {
                if (tradeClickCount >= TOTAL_TRADES) {
                    safeLog('Trade cap reached: ' + tradeClickCount + '/' + TOTAL_TRADES + ' trades executed');
                    AndroidTrader.onTradeSuccess('All ' + TOTAL_TRADES + ' trades executed successfully');
                    return resolve({ success: true, message: 'All ' + TOTAL_TRADES + ' trades executed successfully' });
                }
                safeLog('Trade Attempt ' + attemptNumber + ' of ' + MAX_TRADE_ATTEMPTS + ' for ${symbol} (Trade count: ' + tradeClickCount + '/' + TOTAL_TRADES + ')');
                
                // Step 3: Find search input with multiple selectors for different brokers
                var searchInputSelectors = [
                    { type: 'xpath', value: '/html/body/div[2]/div[4]/div/label/input' },  // Deriv
                    { type: 'xpath', value: '/html/body/div/div[4]/div/label/input' },     // Exness
                    { type: 'css', value: 'label.search input[placeholder*="Search"]' },
                    { type: 'css', value: 'label.search input' },
                    { type: 'css', value: 'input[placeholder*="Search symbol" i]' },
                    { type: 'css', value: 'input[placeholder*="symbol" i]' },
                    { type: 'css', value: 'div[class*="search"] input' },
                    { type: 'css', value: '.search-input, #search-input' }
                ];
                
                waitForElementMultiSelector(searchInputSelectors, 30000, 500)
                    .then(function(searchInput) {
                        safeLog('Step 4 - Search input found, focusing');
                        if (!searchInput[0]) throw new Error('Search input element is null');
                        return safeClick(searchInput[0], 'search input').then(() => searchInput[0]);
                    })
                    .then(function(searchInput) {
                        safeLog('Step 5 - Clearing existing value...');
                        searchInput.value = '';
                        searchInput.dispatchEvent(new Event('input', { bubbles: true }));
                        return delay(300).then(() => searchInput);
                    })
                    .then(function(searchInput) {
                        safeLog('Step 6 - Setting symbol value to: ${symbol}');
                        searchInput.value = '${symbol}';
                        searchInput.dispatchEvent(new Event('input', { bubbles: true }));
                        searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
                        searchInput.blur();
                        return delay(1000);
                    })
                    .then(function() {
                        safeLog('Step 7 - Waiting for symbol search result...');
                        debugDOM('.name, [class*="symbol"], [class*="instrument"]', 'Search results DOM');
                        
                        var symbolResultSelectors = [
                            { type: 'css', value: '.name.svelte-19bwscl' },  // Deriv
                            { type: 'css', value: '.name' },
                            { type: 'css', value: '[class*="symbol-name"]' },
                            { type: 'css', value: '[class*="instrument"]' },
                            { type: 'css', value: 'li[class*="symbol"], div[class*="symbol"]' }
                        ];
                        
                        return waitForElementMultiSelector(symbolResultSelectors, 15000, 500);
                    })
                    .then(function(symbolElements) {
                        safeLog('Step 8 - Processing symbol search results... Found ' + symbolElements.length + ' elements');
                        var symbolLower = '${symbol}'.toLowerCase().trim().replace(/\s+/g, ' ');
                        
                        var matchingElement = Array.from(symbolElements).find(function(el) {
                            var text = (el.textContent || '').toLowerCase().trim().replace(/\s+/g, ' ');
                            var symbolSpan = el.querySelector('.symbol, [class*="symbol"]');
                            if (symbolSpan) {
                                var spanText = symbolSpan.textContent.toLowerCase().trim().replace(/\s+/g, ' ');
                                return spanText === symbolLower || spanText.includes(symbolLower);
                            }
                            return text === symbolLower || text.includes(symbolLower);
                        });
                        
                        if (!matchingElement) {
                            safeLog('Exact match not found, trying partial match...');
                            matchingElement = Array.from(symbolElements).find(function(el) {
                                var text = (el.textContent || '').toLowerCase();
                                return text.includes(symbolLower.replace(/\s+/g, ''));
                            });
                        }
                        
                        if (!matchingElement) {
                            throw new Error('No matching symbol found in search results for: ${symbol}');
                        }
                        
                        safeLog('Step 9 - Performing double-click on symbol search result...');
                        return safeClick(matchingElement, 'symbol search result first click')
                            .then(() => delay(200))
                            .then(() => safeClick(matchingElement, 'symbol search result second click'));
                    })
                    .then(function() {
                        safeLog('Step 10 - Waiting for chart to load...');
                        return waitForElement('canvas, .chart-container, div[class*="chart"]', 10000, 500);
                    })
                    .then(function(chartElements) {
                        safeLog('Step 11 - Chart loaded, waiting for New Order button...');
                        debugDOM('button[class*="icon"], .icon-button, button[title*="Order"]', 'New Order button DOM');
                        
                        var newOrderSelectors = [
                            { type: 'css', value: '.icon-button.svelte-1iwf8ix.withText' },  // Deriv
                            { type: 'css', value: '.icon-button.withText' },
                            { type: 'css', value: 'button[title*="Trade Form" i]' },
                            { type: 'css', value: 'button[title*="New Order" i]' },
                            { type: 'css', value: 'button:has(.button-text)' }
                        ];
                        
                        return waitForElementMultiSelector(newOrderSelectors, 10000, 500);
                    })
                    .then(function(newOrderElements) {
                        safeLog('Step 12 - Clicking New Order button...');
                        var newOrderButton = Array.from(newOrderElements).find(function(el) {
                            var title = el.getAttribute('title') || '';
                            var text = (el.textContent || '').trim();
                            return title.toLowerCase().includes('trade form') || 
                                   title.toLowerCase().includes('new order') ||
                                   text.toLowerCase().includes('new order');
                        });
                        if (!newOrderButton) {
                            newOrderButton = newOrderElements[0];
                        }
                        return safeClick(newOrderButton, 'New Order button');
                    })
                    .then(function() {
                        safeLog('Step 13 - Waiting for trade form...');
                        
                        var volumeInputSelectors = [
                            { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[1]/div/div/label/input' },  // Deriv
                            { type: 'css', value: 'div.market input[type="text"][inputmode="decimal"]:not([class*="tp"]):not([class*="sl"])' },
                            { type: 'css', value: 'input[class*="volume"]' },
                            { type: 'css', value: 'input[name*="volume" i]' },
                            { type: 'css', value: 'input[placeholder*="volume" i]' },
                            { type: 'css', value: 'label:has-text("Volume") input, label:has-text("Lot") input' }
                        ];
                        
                        return waitForElementMultiSelector(volumeInputSelectors, 10000, 500);
                    })
                    .then(function() {
                        safeLog('Step 14 - Setting trade parameters...');
                        debugDOM('input, div[class*="form"]', 'Trade form inputs');
                        
                        var setVolumePromise = setInputValueWithRetry({
                            selectors: [
                                { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[1]/div/div/label/input' },
                                { type: 'css', value: 'div.market input[type="text"][inputmode="decimal"]:not([class*="tp"]):not([class*="sl"])' },
                                { type: 'css', value: 'input[class*="volume"]' },
                                { type: 'css', value: 'input[name*="volume" i]' }
                            ]
                        }, ${lotSize}, 'volume')
                        .catch(function(error) {
                            safeLog('Error setting volume: ' + (error.message || 'Unknown error'));
                            return setInputValueWithRetry({
                                selectors: [
                                    { type: 'css', value: 'div.market input[type="text"][inputmode="decimal"]' },
                                    { type: 'css', value: 'input[type="text"][inputmode="decimal"]' }
                                ]
                            }, "0.01", 'volume (fallback)')
                            .catch(function(fallbackError) {
                                throw new Error('Failed to set volume: ' + (error.message || 'Unknown error'));
                            });
                        });
                        
                        var setTakeProfitPromise = setInputValueWithRetry({
                            selectors: [
                                { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[3]/div/label/input' },
                                { type: 'css', value: 'div.tp input[type="text"][inputmode="decimal"]' },
                                { type: 'css', value: 'input[class*="take-profit"]' },
                                { type: 'css', value: 'input[name*="tp" i]' }
                            ]
                        }, ${takeProfit}, 'take profit')
                        .catch(function(error) {
                            safeLog('Error setting take profit: ' + (error.message || 'Unknown error'));
                            return Promise.resolve();
                        });
                        
                        var setStopLossPromise = setInputValueWithRetry({
                            selectors: [
                                { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[2]/div/label/input' },
                                { type: 'css', value: 'div.sl input[type="text"][inputmode="decimal"]' },
                                { type: 'css', value: 'input[class*="stop-loss"]' },
                                { type: 'css', value: 'input[name*="sl" i]' }
                            ]
                        }, ${stopLoss}, 'stop loss')
                        .catch(function(error) {
                            safeLog('Error setting stop loss: ' + (error.message || 'Unknown error'));
                            return Promise.resolve();
                        });
                        
                        var setCommentPromise = delay(300).then(function() {
                            return waitForElementMultiSelector([
                                { type: 'css', value: 'div.comment input[type="text"]' },
                                { type: 'css', value: 'input[class*="comment"]' },
                                { type: 'css', value: 'textarea' }
                            ], 5000, 500)
                                .then(function(commentInput) {
                                    safeLog('Comment field found, setting value');
                                    var commentValue = '${comment}'.length > 0 ? '${comment}-MentorApp' : '-MentorApp';
                                    commentInput[0].focus();
                                    commentInput[0].value = commentValue;
                                    commentInput[0].dispatchEvent(new Event('input', { bubbles: true }));
                                    commentInput[0].dispatchEvent(new Event('change', { bubbles: true }));
                                    safeLog('Comment set to: ' + commentValue);
                                    return delay(500);
                                })
                                .catch(function(error) {
                                    safeLog('Comment field not found: ' + (error.message || 'Unknown error'));
                                    return Promise.resolve();
                                });
                        });
                        
                        return Promise.all([
                            setVolumePromise,
                            setCommentPromise,
                            setTakeProfitPromise,
                            setStopLossPromise
                        ]);
                    })
                    .then(function() {
                        safeLog('Step 15 - Verifying trade parameters...');
                        
                        var volumeInput = null;
                        var volumeSelectors = [
                            { type: 'xpath', value: '/html/body/div[2]/div[3]/div/div[2]/div/div[2]/div[1]/div[1]/div[1]/div/div/label/input' },
                            { type: 'css', value: 'div.market input[type="text"][inputmode="decimal"]:not([class*="tp"]):not([class*="sl"])' },
                            { type: 'css', value: 'input[class*="volume"]' }
                        ];
                        
                        for (var i = 0; i < volumeSelectors.length; i++) {
                            try {
                                if (volumeSelectors[i].type === 'xpath') {
                                    volumeInput = document.evaluate(volumeSelectors[i].value, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null).singleNodeValue;
                                } else {
                                    volumeInput = document.querySelector(volumeSelectors[i].value);
                                }
                                if (volumeInput) break;
                            } catch (e) {}
                        }
                        
                        if (volumeInput) {
                            var volumeValue = volumeInput.value;
                            safeLog('VOLUME CHECK: Expected=${lotSize}, Actual=' + volumeValue);
                            var parsedVolume = parseFloat(volumeValue);
                            var expectedVolume = parseFloat(${lotSize});
                            if (isNaN(parsedVolume) || parsedVolume <= 0) {
                                throw new Error('Invalid volume set: ' + volumeValue);
                            } else if (Math.abs(parsedVolume - expectedVolume) > 0.001) {
                                throw new Error('Volume mismatch: Expected ${lotSize}, got ' + volumeValue);
                            }
                            safeLog('✓ VOLUME VERIFIED: ' + volumeValue);
                        } else {
                            throw new Error('Volume input not found during verification');
                        }
                        
                        return delay(300);
                    })
                    .then(function() {
                        safeLog('Step 15.5 - Removing any obstructions...');
                        removeObstructions();
                        return delay(300);
                    })
                    .then(function() {
                        safeLog('Step 16 - Locating and clicking trade button...');
                        debugDOM('button.trade-button, button[class*="trade"]', 'Available trade buttons');
                        
                        var tradeButtonSelectors = ${isBuy} 
                            ? [
                                { type: 'css', value: 'button.trade-button.svelte-ailjot:not(.red)' },
                                { type: 'css', value: 'button.trade-button:not(.red):not([class*="sell"])' },
                                { type: 'css', value: 'button[class*="buy"]' },
                                { type: 'css', value: 'button:has-text("Buy by Market")' },
                                { type: 'css', value: 'button:has-text("Buy")' }
                            ]
                            : [
                                { type: 'css', value: 'button.trade-button.svelte-ailjot.red' },
                                { type: 'css', value: 'button.trade-button.red' },
                                { type: 'css', value: 'button[class*="sell"]' },
                                { type: 'css', value: 'button:has-text("Sell by Market")' },
                                { type: 'css', value: 'button:has-text("Sell")' }
                            ];
                        
                        return waitForElementMultiSelector(tradeButtonSelectors, 10000, 500)
                            .catch(function() {
                                safeLog('Selector-based search failed, trying text-based search...');
                                var allButtons = document.querySelectorAll('button.trade-button, button[class*="trade"]');
                                var actionButton = Array.from(allButtons).find(function(btn) {
                                    var text = (btn.textContent || '').trim().toLowerCase();
                                    return (${isBuy} && (text === 'buy by market' || text === 'buy')) ||
                                           (!${isBuy} && (text === 'sell by market' || text === 'sell'));
                                });
                                
                                if (actionButton) {
                                    return [actionButton];
                                }
                                throw new Error('Trade button not found');
                            });
                    })
                    .then(function(actionButtons) {
                        var actionButton = actionButtons[0];
                        
                        if (!actionButton) {
                            debugDOM('button', 'All buttons available');
                            throw new Error('Trade button not found for ${actionType}');
                        }
                        
                        safeLog('Found trade button: ' + actionButton.className + ' - "' + actionButton.textContent.trim() + '"');
                        
                        return advancedClick(actionButton, '${actionType} trade button');
                    })
                    .then(function() {
                        safeLog('Step 17 - Waiting for trade confirmation...');
                        
                        var confirmationSelectors = [
                            { type: 'css', value: '.trade-confirmation.svelte-1mvz7f' },
                            { type: 'css', value: '.trade-confirmation' },
                            { type: 'css', value: '.success-message' },
                            { type: 'css', value: 'div[class*="success"]' },
                            { type: 'css', value: 'div[class*="notification"]' },
                            { type: 'css', value: 'div[class*="error"]' },
                            { type: 'css', value: 'div[class*="message"]' }
                        ];
                        
                        return waitForElementMultiSelector(confirmationSelectors, 25000, 500);
                    })
                    .then(function(elements) {
                        safeLog('Step 18 - Trade confirmation elements found: ' + elements.length);
                        var errorElement = Array.from(elements).find(function(el) {
                            var text = (el.textContent || '').toLowerCase();
                            return text.includes('error') || text.includes('invalid') || text.includes('failed') || text.includes('rejected');
                        });
                        if (errorElement) {
                            var errorText = (errorElement.textContent || '').trim();
                            safeLog('Trade error detected: ' + errorText);
                            throw new Error('Trade failed: ' + errorText);
                        }
                        var successElement = Array.from(elements).find(function(el) {
                            var text = (el.textContent || '').toLowerCase();
                            return text.includes('success') || text.includes('executed') || text.includes('order') || text.includes('confirmation');
                        });
                        var message = successElement ? (successElement.textContent || '').trim() : 'Trade executed successfully';
                        safeLog('Trade successful: ' + message);
                        AndroidTrader.onTradeSuccess('Trade executed successfully for ${symbol} ${signal.type}');
                        resolve({ success: true, message: message });
                    })
                    .catch(function(error) {
                        safeLog('Trade attempt ' + attemptNumber + ' failed: ' + (error.message || 'Unknown error'));
                        reject(error);
                    });
            });
        }

        function executeTradeWithRetries() {
            return new Promise(function(resolve, reject) {
                var lastError = null;
                var attempt = 1;
                function tryNextAttempt() {
                    if (tradeClickCount >= TOTAL_TRADES) {
                        safeLog('Trade cap reached: ' + tradeClickCount + '/' + TOTAL_TRADES + ' trades executed');
                        AndroidTrader.onTradeSuccess('All ' + TOTAL_TRADES + ' trades executed successfully');
                        return resolve(JSON.stringify({ success: true, message: 'All ' + TOTAL_TRADES + ' trades executed successfully' }));
                    }
                    if (attempt > MAX_TRADE_ATTEMPTS) {
                        safeLog('All trade attempts failed');
                        AndroidTrader.onTradeFailure('Trade execution failed: ' + (lastError ? lastError.message : 'Unknown error'));
                        return resolve(JSON.stringify({ success: false, error: lastError ? lastError.message : 'Unknown error' }));
                    }
                    attemptTrade(attempt)
                        .then(function(result) {
                            resolve(JSON.stringify(result));
                        })
                        .catch(function(error) {
                            lastError = error;
                            safeLog('Attempt ' + attempt + ' failed: ' + (error.message || 'Unknown error'));
                            attempt++;
                            setTimeout(tryNextAttempt, RETRY_DELAY_MS);
                        });
                }
                tryNextAttempt();
            });
        }

        safeLog('Step 2 - Starting trade execution with retries');
        return executeTradeWithRetries()
            .then(function(result) {
                safeLog('Step 19 - Trade execution completed');
                return result;
            })
            .catch(function(error) {
                safeLog('Step 20 - Uncaught error in trade execution: ' + (error.message || 'Unknown error'));
                AndroidTrader.onTradeFailure('Trade execution failed: ' + (error.message || 'Unknown error'));
                return JSON.stringify({ success: false, error: error.message || 'Unknown error' });
            });
    } catch (error) {
        safeLog('Step 21 - Uncaught error in script: ' + (error.message || 'Unknown error'));
        AndroidTrader.onTradeFailure('Trade execution failed: ' + (error.message || 'Unknown error'));
        return JSON.stringify({ success: false, error: error.message || 'Unknown error' });
    }
})();
""".trimIndent()
    }
    /**
     * Generates improved JavaScript for MT4 trading automation with corrected flow.
     * Flow: 1) Right-click market watch to show all symbols
     *       2) Click New Order button
     *       3) Select symbol from dropdown in order form
     *       4) Set lot size, TP, SL, comment
     *       5) Execute trade
     */
    /**private fun createImprovedMT4TradingScript(signal: Signal): String {
        val isBuy = signal.type.uppercase() == "BUY"
        val symbol = signal.symbol.trim().uppercase()
        val takeProfit = if (signal.tp >= 0) signal.tp.toString() else "0.00000"
        val stopLoss = if (signal.sl >= 0) signal.sl.toString() else "0.00000"
        val lotSize = if (signal.lots > 0) signal.lots.toString() else "0.01"
        val comment = signal.comment?.take(150)?.replace("'", "\\'") ?: ""

        return """
(function() {
    try {
        const MAX_TRADE_ATTEMPTS = 5;
        const RETRY_DELAY_MS = 2000;

        function safeLog(message) {
            try {
                if (typeof AndroidTrader !== 'undefined' && typeof AndroidTrader.logMessage === 'function') {
                    AndroidTrader.logMessage(message);
                } else {
                    console.log(message);
                }
            } catch (e) {
                console.log('Logging failed: ' + (e.message || 'Unknown error'));
            }
        }

        safeLog('=== MT4 TRADING SCRIPT STARTED ===');
        safeLog('Symbol: ${symbol}, Type: ${if (isBuy) "BUY" else "SELL"}, Lots: ${lotSize}, TP: ${takeProfit}, SL: ${stopLoss}');

        function delay(ms) {
            return new Promise(resolve => setTimeout(resolve, ms));
        }

        function waitForElement(selector, timeout = 15000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                function check() {
                    const elements = document.querySelectorAll(selector);
                    if (elements.length > 0) {
                        resolve(elements);
                    } else if (Date.now() - start > timeout) {
                        reject(new Error('Element not found: ' + selector));
                    } else {
                        setTimeout(check, 300);
                    }
                }
                check();
            });
        }

        function waitForSymbolsToLoad(minSymbols, timeout = 10000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                safeLog('⏳ Waiting for symbols to load (need at least ' + minSymbols + ' symbols)...');
                
                function check() {
                    const symbolCount = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                    
                    if (symbolCount >= minSymbols) {
                        safeLog('✓ Symbols loaded! Found ' + symbolCount + ' symbols');
                        resolve(symbolCount);
                    } else if (Date.now() - start > timeout) {
                        safeLog('⚠️ Timeout waiting for symbols, proceeding with ' + symbolCount + ' symbols');
                        resolve(symbolCount);
                    } else {
                        setTimeout(check, 500);
                    }
                }
                check();
            });
        }

        function pressKeyAdvanced(key, code, keyCode) {
            // Try multiple methods to ensure keyboard events work
            
            // Method 1: Standard KeyboardEvent
            const event1 = new KeyboardEvent('keydown', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            const event2 = new KeyboardEvent('keypress', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            const event3 = new KeyboardEvent('keyup', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            // Dispatch to multiple targets
            document.dispatchEvent(event1);
            document.dispatchEvent(event2);
            document.dispatchEvent(event3);
            
            if (document.activeElement) {
                document.activeElement.dispatchEvent(new KeyboardEvent('keydown', {
                    key: key,
                    code: code,
                    keyCode: keyCode,
                    which: keyCode,
                    bubbles: true,
                    cancelable: true
                }));
                document.activeElement.dispatchEvent(new KeyboardEvent('keyup', {
                    key: key,
                    code: code,
                    keyCode: keyCode,
                    which: keyCode,
                    bubbles: true,
                    cancelable: true
                }));
            }
            
            window.dispatchEvent(new KeyboardEvent('keydown', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true
            }));
            
            safeLog('✓ Pressed key: ' + key + ' (code: ' + code + ', keyCode: ' + keyCode + ')');
        }

        function simulateRightClick(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const centerX = rect.left + rect.width / 2;
                    const centerY = rect.top + rect.height / 2;
                    
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    
                    const mouseDown = new MouseEvent('mousedown', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 2,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    const mouseUp = new MouseEvent('mouseup', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 0,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    const contextMenu = new MouseEvent('contextmenu', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 0,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    el.dispatchEvent(mouseDown);
                    el.dispatchEvent(mouseUp);
                    el.dispatchEvent(contextMenu);
                    
                    safeLog('✓ Right-click executed on TR element');
                    resolve(true);
                } catch (e) {
                    reject(e);
                }
            });
        }

        function simulateDoubleClickOnElement(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const centerX = rect.left + rect.width / 2;
                    const centerY = rect.top + rect.height / 2;
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    const click1 = new MouseEvent('click', { bubbles: true, cancelable: true, clientX: centerX, clientY: centerY });
                    const click2 = new MouseEvent('dblclick', { bubbles: true, cancelable: true, clientX: centerX, clientY: centerY });
                    el.dispatchEvent(click1);
                    setTimeout(() => {
                        el.dispatchEvent(click2);
                        safeLog('✓ Double-click executed on symbol row');
                        resolve(true);
                    }, 200);
                } catch (e) {
                    reject(e);
                }
            });
        }

        function forceClick(el) {
            try {
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                const rect = el.getBoundingClientRect();
                const x = rect.left + rect.width / 2;
                const y = rect.top + rect.height / 2;
                
                el.focus();
                el.click();
                
                const mouseEvents = ['mousedown', 'mouseup', 'click'];
                mouseEvents.forEach(eventType => {
                    const evt = new MouseEvent(eventType, {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        clientX: x,
                        clientY: y
                    });
                    el.dispatchEvent(evt);
                });
            } catch (e) {
                safeLog('Force-click failed: ' + (e.message || 'Unknown'));
            }
        }

        function findSymbolVariations(targetSymbol) {
            const variations = [
                targetSymbol,
                targetSymbol + 'm',
                targetSymbol + 'M',
                targetSymbol + '.m',
                targetSymbol + '.M',
                targetSymbol.replace('USD', 'USDm'),
                targetSymbol + 'pro',
                targetSymbol + 'Pro'
            ];
            return variations;
        }

        async function clickShowAllUsingKeyboard() {
            try {
                safeLog('Step 1: Looking for Market Watch panel...');
                await delay(500);

                safeLog('Step 2: Finding any visible symbol row in Market Watch...');
                const symbolRows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                
                if (symbolRows.length === 0) {
                    throw new Error('No symbol rows found in Market Watch');
                }

                let anyVisibleSymbol = null;
                for (const row of symbolRows) {
                    const symbolCell = row.querySelector('td.symbol');
                    if (symbolCell && symbolCell.textContent.trim().length > 0) {
                        const bidCell = row.querySelectorAll('td')[1];
                        if (bidCell && bidCell.textContent.trim() !== '0.00000' && 
                            bidCell.textContent.trim() !== '0.000' && 
                            bidCell.textContent.trim() !== '0.00' &&
                            bidCell.textContent.trim() !== '0') {
                            anyVisibleSymbol = row;
                            break;
                        }
                    }
                }

                if (!anyVisibleSymbol) {
                    safeLog('⚠️ No loaded symbol found, using first row anyway...');
                    anyVisibleSymbol = symbolRows[0];
                }

                const symbolName = anyVisibleSymbol.querySelector('td.symbol')?.textContent.trim() || 'Unknown';
                safeLog('✓ Found visible symbol row: ' + symbolName);

                const symbolsBeforeShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                safeLog('DEBUG: Symbols visible BEFORE Show All: ' + symbolsBeforeShowAll);

                safeLog('Step 3: Right-clicking on symbol row (TR element)...');
                await simulateRightClick(anyVisibleSymbol);
                await delay(1500);

                safeLog('Step 4: Navigating menu with keyboard - pressing Down 6 times...');
                
                // Press Down arrow 6 times to reach "Show All"
                for (let i = 1; i <= 6; i++) {
                    await delay(300);
                    pressKeyAdvanced('ArrowDown', 'ArrowDown', 40);
                    safeLog('DEBUG: ⬇️  Down key press ' + i + '/6');
                }
                
                await delay(600);
                
                safeLog('Step 5: Pressing Enter to activate "Show All"...');
                pressKeyAdvanced('Enter', 'Enter', 13);
                safeLog('DEBUG: ⏎ Enter key pressed');
                
                safeLog('⏳ Waiting for menu to close and symbols to load...');
                await delay(2500);
                
                const expectedMinSymbols = Math.max(symbolsBeforeShowAll + 10, 30);
                await waitForSymbolsToLoad(expectedMinSymbols, 10000);
                
                const symbolsAfterShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                
                if (symbolsAfterShowAll > symbolsBeforeShowAll) {
                    safeLog('✓✓✓ SUCCESS! Show All worked! Symbols: ' + symbolsBeforeShowAll + ' → ' + symbolsAfterShowAll);
                } else {
                    safeLog('⚠️ WARNING: Symbol count did not increase (' + symbolsBeforeShowAll + ' → ' + symbolsAfterShowAll + ')');
                }

            } catch (e) {
                safeLog('⚠️ Show All process failed: ' + e.message);
                try {
                    pressKeyAdvanced('Escape', 'Escape', 27);
                    await delay(500);
                } catch (e2) {}
            }
        }

        function attemptTrade(attemptNumber) {
            return new Promise(function(resolve, reject) {
                safeLog('=== MT4 Trade Attempt ' + attemptNumber + ' of ' + MAX_TRADE_ATTEMPTS + ' ===');
                waitForElement('table.symbols-table, .page-block table, table tbody tr', 15000)
                    .then(async function() {
                        if (attemptNumber === 1) {
                            await clickShowAllUsingKeyboard();
                        }

                        safeLog('Step 6: Searching for target symbol "${symbol}" and variations...');
                        await delay(500);
                        
                        const rows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                        
                        const foundSymbols = rows.map(row => {
                            const cell = row.querySelector('td.symbol');
                            return cell ? cell.textContent.trim() : '';
                        }).filter(s => s.length > 0);
                        
                        safeLog('DEBUG: Total symbols in Market Watch: ' + foundSymbols.length);
                        
                        // Show first 30 symbols for debugging
                        if (foundSymbols.length > 30) {
                            safeLog('DEBUG: First 30 symbols: ' + foundSymbols.slice(0, 30).join(', '));
                        } else {
                            safeLog('DEBUG: All symbols: ' + foundSymbols.join(', '));
                        }
                        
                        const variations = findSymbolVariations('${symbol}');
                        safeLog('DEBUG: Looking for variations: ' + variations.join(', '));
                        
                        let targetRow = null;
                        let foundSymbol = '';
                        
                        for (const variation of variations) {
                            for (const row of rows) {
                                const cell = row.querySelector('td.symbol');
                                if (cell && cell.textContent.trim().toUpperCase() === variation.toUpperCase()) {
                                    targetRow = row;
                                    foundSymbol = cell.textContent.trim();
                                    break;
                                }
                            }
                            if (targetRow) break;
                        }

                        if (!targetRow) {
                            throw new Error('Symbol ${symbol} (or variations) not found in Market Watch. Found ' + foundSymbols.length + ' symbols total.');
                        }

                        safeLog('✓ Found symbol: ' + foundSymbol + ' (searched for ${symbol})');
                        safeLog('Step 7: Double-clicking on symbol row to open order form...');
                        await simulateDoubleClickOnElement(targetRow);

                        safeLog('⏳ Waiting for order form to appear...');
                        await waitForElement('select#symbol, select[name="symbol"], input#volume, input[name="volume"]', 15000);
                        safeLog('✓ Order form detected. Filling parameters...');

                        const volume = document.querySelector('input#volume, input[name="volume"], input.lots');
                        if (volume) {
                            volume.focus();
                            volume.value = '${lotSize}';
                            volume.dispatchEvent(new Event('input', { bubbles: true }));
                            volume.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Volume set to ${lotSize}');
                        }

                        const sl = document.querySelector('input#stoploss, input[name="stoploss"], input[name="sl"]');
                        if (sl) {
                            sl.focus();
                            sl.value = '${stopLoss}';
                            sl.dispatchEvent(new Event('input', { bubbles: true }));
                            sl.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Stop Loss set to ${stopLoss}');
                        }

                        const tp = document.querySelector('input#takeprofit, input[name="takeprofit"], input[name="tp"]');
                        if (tp) {
                            tp.focus();
                            tp.value = '${takeProfit}';
                            tp.dispatchEvent(new Event('input', { bubbles: true }));
                            tp.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Take Profit set to ${takeProfit}');
                        }

                        const commentField = document.querySelector('input#comment, textarea[name="comment"]');
                        if (commentField) {
                            commentField.focus();
                            commentField.value = '${comment}-MentorApp';
                            commentField.dispatchEvent(new Event('input', { bubbles: true }));
                            commentField.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Comment set.');
                        }

                        const typeSelect = document.querySelector('select#ordertype, select[name="type"]');
                        if (typeSelect) {
                            const options = Array.from(typeSelect.options);
                            const marketOpt = options.find(o => (o.text || '').toLowerCase().includes('market'));
                            if (marketOpt) {
                                typeSelect.value = marketOpt.value;
                                typeSelect.dispatchEvent(new Event('change', { bubbles: true }));
                                safeLog('✓ Order type set to Market Execution');
                            }
                        }

                        await delay(500);

                        safeLog('Step 8: Executing ${if (isBuy) "BUY" else "SELL"} order...');
                        let actionBtn = null;
                        if (${isBuy}) {
                            actionBtn = document.querySelector('button.input-button.blue') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('buy'));
                        } else {
                            actionBtn = document.querySelector('button.input-button.red') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('sell'));
                        }

                        if (!actionBtn) throw new Error('Order button not found');

                        forceClick(actionBtn);
                        safeLog('✓ ${if (isBuy) "BUY" else "SELL"} button clicked.');

                        await delay(3000);
                        const txt = document.body.innerText.toLowerCase();
                        if (txt.includes('success') || txt.includes('executed') || txt.includes('order')) {
                            safeLog('✓ Trade executed successfully.');
                            AndroidTrader.onTradeSuccess('MT4 trade executed for ' + foundSymbol);
                            resolve({ success: true });
                        } else if (txt.includes('error') || txt.includes('failed') || txt.includes('invalid')) {
                            throw new Error('Trade failed or invalid');
                        } else {
                            safeLog('⚠️ No explicit message, assuming trade success.');
                            AndroidTrader.onTradeSuccess('MT4 trade completed for ' + foundSymbol);
                            resolve({ success: true });
                        }
                    })
                    .catch(err => {
                        safeLog('Attempt ' + attemptNumber + ' failed: ' + err.message);
                        reject(err);
                    });
            });
        }

        function executeTradeWithRetries() {
            return new Promise(resolve => {
                let attempt = 1;
                let lastError = null;
                const tryNext = () => {
                    if (attempt > MAX_TRADE_ATTEMPTS) {
                        AndroidTrader.onTradeFailure('MT4 trade failed: ' + (lastError ? lastError.message : 'Unknown'));
                        return resolve(JSON.stringify({ success: false }));
                    }
                    attemptTrade(attempt)
                        .then(result => resolve(JSON.stringify(result)))
                        .catch(e => {
                            lastError = e;
                            safeLog('Retrying in ' + RETRY_DELAY_MS + 'ms...');
                            attempt++;
                            setTimeout(tryNext, RETRY_DELAY_MS);
                        });
                };
                tryNext();
            });
        }

        return executeTradeWithRetries();

    } catch (e) {
        safeLog('Unexpected error: ' + (e.message || 'Unknown'));
        if (typeof AndroidTrader !== 'undefined' && AndroidTrader.onTradeFailure)
            AndroidTrader.onTradeFailure('Unexpected error: ' + e.message);
        return JSON.stringify({ success: false, error: e.message });
    }
})();
""".trimIndent()
    }**/
    private fun createImprovedMT4TradingScript(signal: Signal): String {
        val isBuy = signal.type.uppercase() == "BUY"
        val symbol = signal.symbol.trim().uppercase()
        val takeProfit = if (signal.tp >= 0) signal.tp.toString() else "0.00000"
        val stopLoss = if (signal.sl >= 0) signal.sl.toString() else "0.00000"
        val lotSize = if (signal.lots > 0) signal.lots.toString() else "0.01"
        val comment = signal.comment?.take(150)?.replace("'", "\\'") ?: ""

        return """
(function() {
    try {
        const MAX_TRADE_ATTEMPTS = 5;
        const RETRY_DELAY_MS = 1500;

        function safeLog(message) {
            try {
                if (typeof AndroidTrader !== 'undefined' && typeof AndroidTrader.logMessage === 'function') {
                    AndroidTrader.logMessage(message);
                } else {
                    console.log(message);
                }
            } catch (e) {
                console.log('Logging failed: ' + (e.message || 'Unknown error'));
            }
        }

        safeLog('=== MT4 TRADING SCRIPT STARTED ===');
        safeLog('Symbol: ${symbol}, Type: ${if (isBuy) "BUY" else "SELL"}, Lots: ${lotSize}, TP: ${takeProfit}, SL: ${stopLoss}');

        function delay(ms) {
            return new Promise(resolve => setTimeout(resolve, ms));
        }

        function waitForElement(selector, timeout = 2000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                function check() {
                    const elements = document.querySelectorAll(selector);
                    if (elements.length > 0) {
                        resolve(elements);
                    } else if (Date.now() - start > timeout) {
                        reject(new Error('Element not found: ' + selector));
                    } else {
                        setTimeout(check, 300);
                    }
                }
                check();
            });
        }

        function waitForSymbolsToLoad(minSymbols, timeout = 10000) {
            return new Promise((resolve, reject) => {
                const start = Date.now();
                safeLog('⏳ Waiting for symbols to load (need at least ' + minSymbols + ' symbols)...');
                
                function check() {
                    const symbolCount = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                    
                    if (symbolCount >= minSymbols) {
                        safeLog('✓ Symbols loaded! Found ' + symbolCount + ' symbols');
                        resolve(symbolCount);
                    } else if (Date.now() - start > timeout) {
                        safeLog('⚠️ Timeout waiting for symbols, proceeding with ' + symbolCount + ' symbols');
                        resolve(symbolCount);
                    } else {
                        setTimeout(check, 500);
                    }
                }
                check();
            });
        }

        function pressKeyAdvanced(key, code, keyCode) {
            const event1 = new KeyboardEvent('keydown', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            const event2 = new KeyboardEvent('keypress', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            const event3 = new KeyboardEvent('keyup', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true,
                view: window
            });
            
            document.dispatchEvent(event1);
            document.dispatchEvent(event2);
            document.dispatchEvent(event3);
            
            if (document.activeElement) {
                document.activeElement.dispatchEvent(new KeyboardEvent('keydown', {
                    key: key,
                    code: code,
                    keyCode: keyCode,
                    which: keyCode,
                    bubbles: true,
                    cancelable: true
                }));
                document.activeElement.dispatchEvent(new KeyboardEvent('keyup', {
                    key: key,
                    code: code,
                    keyCode: keyCode,
                    which: keyCode,
                    bubbles: true,
                    cancelable: true
                }));
            }
            
            window.dispatchEvent(new KeyboardEvent('keydown', {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true
            }));
            
            safeLog('✓ Pressed key: ' + key + ' (code: ' + code + ', keyCode: ' + keyCode + ')');
        }

        function simulateRightClick(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const centerX = rect.left + rect.width / 2;
                    const centerY = rect.top + rect.height / 2;
                    
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    
                    const mouseDown = new MouseEvent('mousedown', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 2,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    const mouseUp = new MouseEvent('mouseup', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 0,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    const contextMenu = new MouseEvent('contextmenu', {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        button: 2,
                        buttons: 0,
                        clientX: centerX,
                        clientY: centerY
                    });
                    
                    el.dispatchEvent(mouseDown);
                    el.dispatchEvent(mouseUp);
                    el.dispatchEvent(contextMenu);
                    
                    safeLog('✓ Right-click executed on TR element');
                    resolve(true);
                } catch (e) {
                    reject(e);
                }
            });
        }

        function simulateDoubleClickOnElement(el) {
            return new Promise((resolve, reject) => {
                try {
                    const rect = el.getBoundingClientRect();
                    const centerX = rect.left + rect.width / 2;
                    const centerY = rect.top + rect.height / 2;
                    el.scrollIntoView({ behavior: 'instant', block: 'center' });
                    const click1 = new MouseEvent('click', { bubbles: true, cancelable: true, clientX: centerX, clientY: centerY });
                    const click2 = new MouseEvent('dblclick', { bubbles: true, cancelable: true, clientX: centerX, clientY: centerY });
                    el.dispatchEvent(click1);
                    setTimeout(() => {
                        el.dispatchEvent(click2);
                        safeLog('✓ Double-click executed on symbol row');
                        resolve(true);
                    }, 200);
                } catch (e) {
                    reject(e);
                }
            });
        }

        function forceClick(el) {
            try {
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                const rect = el.getBoundingClientRect();
                const x = rect.left + rect.width / 2;
                const y = rect.top + rect.height / 2;
                
                el.focus();
                el.click();
                
                const mouseEvents = ['mousedown', 'mouseup', 'click'];
                mouseEvents.forEach(eventType => {
                    const evt = new MouseEvent(eventType, {
                        bubbles: true,
                        cancelable: true,
                        view: window,
                        clientX: x,
                        clientY: y
                    });
                    el.dispatchEvent(evt);
                });
            } catch (e) {
                safeLog('Force-click failed: ' + (e.message || 'Unknown'));
            }
        }

        function findSymbolVariations(targetSymbol) {
            const variations = [
                targetSymbol,
                targetSymbol + 'm',
                targetSymbol + 'M',
                targetSymbol + '.m',
                targetSymbol + '.M',
                targetSymbol.replace('USD', 'USDm'),
                targetSymbol + 'pro',
                targetSymbol + 'Pro'
            ];
            return variations;
        }

        async function clickShowAllUsingKeyboard() {
            try {
                safeLog('Step 1: Looking for Market Watch panel...');
                await delay(300);

                safeLog('Step 2: Finding any visible symbol row in Market Watch...');
                const symbolRows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                
                if (symbolRows.length === 0) {
                    throw new Error('No symbol rows found in Market Watch');
                }

                let anyVisibleSymbol = null;
                for (const row of symbolRows) {
                    const symbolCell = row.querySelector('td.symbol');
                    if (symbolCell && symbolCell.textContent.trim().length > 0) {
                        const bidCell = row.querySelectorAll('td')[1];
                        if (bidCell && bidCell.textContent.trim() !== '0.00000' && 
                            bidCell.textContent.trim() !== '0.000' && 
                            bidCell.textContent.trim() !== '0.00' &&
                            bidCell.textContent.trim() !== '0') {
                            anyVisibleSymbol = row;
                            break;
                        }
                    }
                }

                if (!anyVisibleSymbol) {
                    safeLog('⚠️ No loaded symbol found, using first row anyway...');
                    anyVisibleSymbol = symbolRows[0];
                }

                const symbolName = anyVisibleSymbol.querySelector('td.symbol')?.textContent.trim() || 'Unknown';
                safeLog('✓ Found visible symbol row: ' + symbolName);

                const symbolsBeforeShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                safeLog('DEBUG: Symbols visible BEFORE Show All: ' + symbolsBeforeShowAll);

                safeLog('Step 3: Right-clicking on symbol row (TR element)...');
                await simulateRightClick(anyVisibleSymbol);
                await delay(1000);

                safeLog('Step 4: Navigating menu with keyboard - pressing Down 6 times...');
                
                // Press Down arrow 6 times to reach "Show All"
                for (let i = 1; i <= 6; i++) {
                    await delay(150);
                    pressKeyAdvanced('ArrowDown', 'ArrowDown', 40);
                    safeLog('DEBUG: ⬇️  Down key press ' + i + '/6');
                }
                
                await delay(400);
                
                safeLog('Step 5: Pressing Enter to activate "Show All"...');
                pressKeyAdvanced('Enter', 'Enter', 13);
                safeLog('DEBUG: ⏎ Enter key pressed');
                
                safeLog('⏳ Waiting for menu to close and symbols to load...');
                await delay(1500);
                
                const expectedMinSymbols = Math.max(symbolsBeforeShowAll + 10, 30);
                await waitForSymbolsToLoad(expectedMinSymbols, 8000);
                
                const symbolsAfterShowAll = document.querySelectorAll('table.symbols-table tbody tr td.symbol').length;
                
                if (symbolsAfterShowAll > symbolsBeforeShowAll) {
                    safeLog('✓✓✓ SUCCESS! Show All worked! Symbols: ' + symbolsBeforeShowAll + ' → ' + symbolsAfterShowAll);
                } else {
                    safeLog('⚠️ WARNING: Symbol count did not increase (' + symbolsBeforeShowAll + ' → ' + symbolsAfterShowAll + ')');
                }

            } catch (e) {
                safeLog('⚠️ Show All process failed: ' + e.message);
                try {
                    pressKeyAdvanced('Escape', 'Escape', 27);
                    await delay(300);
                } catch (e2) {}
            }
        }

        function attemptTrade(attemptNumber) {
            return new Promise(function(resolve, reject) {
                safeLog('=== MT4 Trade Attempt ' + attemptNumber + ' of ' + MAX_TRADE_ATTEMPTS + ' ===');
                waitForElement('table.symbols-table, .page-block table, table tbody tr', 15000)
                    .then(async function() {
                        if (attemptNumber === 1) {
                            await clickShowAllUsingKeyboard();
                        }

                        safeLog('Step 6: Searching for target symbol "${symbol}" and variations...');
                        await delay(300);
                        
                        const rows = Array.from(document.querySelectorAll('table.symbols-table tbody tr, .page-block table tbody tr'));
                        
                        const foundSymbols = rows.map(row => {
                            const cell = row.querySelector('td.symbol');
                            return cell ? cell.textContent.trim() : '';
                        }).filter(s => s.length > 0);
                        
                        safeLog('DEBUG: Total symbols in Market Watch: ' + foundSymbols.length);
                        
                        const variations = findSymbolVariations('${symbol}');
                        safeLog('DEBUG: Looking for variations: ' + variations.join(', '));
                        
                        let targetRow = null;
                        let foundSymbol = '';
                        
                        for (const variation of variations) {
                            for (const row of rows) {
                                const cell = row.querySelector('td.symbol');
                                if (cell && cell.textContent.trim().toUpperCase() === variation.toUpperCase()) {
                                    targetRow = row;
                                    foundSymbol = cell.textContent.trim();
                                    break;
                                }
                            }
                            if (targetRow) break;
                        }

                        if (!targetRow) {
                            throw new Error('Symbol ${symbol} (or variations) not found in Market Watch. Found ' + foundSymbols.length + ' symbols total.');
                        }

                        safeLog('✓ Found symbol: ' + foundSymbol + ' (searched for ${symbol})');
                        safeLog('Step 7: Double-clicking on symbol row to open order form...');
                        await simulateDoubleClickOnElement(targetRow);

                        safeLog('⏳ Waiting for order form to appear...');
                        await waitForElement('select#symbol, select[name="symbol"], input#volume, input[name="volume"]', 15000);
                        safeLog('✓ Order form detected. Filling parameters...');

                        const volume = document.querySelector('input#volume, input[name="volume"], input.lots');
                        if (volume) {
                            volume.focus();
                            volume.value = '${lotSize}';
                            volume.dispatchEvent(new Event('input', { bubbles: true }));
                            volume.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Volume set to ${lotSize}');
                        }

                        const sl = document.querySelector('input#stoploss, input[name="stoploss"], input[name="sl"]');
                        if (sl) {
                            sl.focus();
                            sl.value = '${stopLoss}';
                            sl.dispatchEvent(new Event('input', { bubbles: true }));
                            sl.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Stop Loss set to ${stopLoss}');
                        }

                        const tp = document.querySelector('input#takeprofit, input[name="takeprofit"], input[name="tp"]');
                        if (tp) {
                            tp.focus();
                            tp.value = '${takeProfit}';
                            tp.dispatchEvent(new Event('input', { bubbles: true }));
                            tp.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Take Profit set to ${takeProfit}');
                        }

                        const commentField = document.querySelector('input#comment, textarea[name="comment"]');
                        if (commentField) {
                            commentField.focus();
                            commentField.value = '${comment}-MentorApp';
                            commentField.dispatchEvent(new Event('input', { bubbles: true }));
                            commentField.dispatchEvent(new Event('change', { bubbles: true }));
                            safeLog('✓ Comment set.');
                        }

                        const typeSelect = document.querySelector('select#ordertype, select[name="type"]');
                        if (typeSelect) {
                            const options = Array.from(typeSelect.options);
                            const marketOpt = options.find(o => (o.text || '').toLowerCase().includes('market'));
                            if (marketOpt) {
                                typeSelect.value = marketOpt.value;
                                typeSelect.dispatchEvent(new Event('change', { bubbles: true }));
                                safeLog('✓ Order type set to Market Execution');
                            }
                        }

                        await delay(100);

                        safeLog('Step 8: Executing ${if (isBuy) "BUY" else "SELL"} order...');
                        let actionBtn = null;
                        if (${isBuy}) {
                            actionBtn = document.querySelector('button.input-button.blue') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('buy'));
                        } else {
                            actionBtn = document.querySelector('button.input-button.red') ||
                                        Array.from(document.querySelectorAll('button, input[type="button"]')).find(b => (b.textContent || '').toLowerCase().includes('sell'));
                        }

                        if (!actionBtn) throw new Error('Order button not found');

                        forceClick(actionBtn);
                        safeLog('✓ ${if (isBuy) "BUY" else "SELL"} button clicked.');

                        await delay(300);
                        const txt = document.body.innerText.toLowerCase();
                        if (txt.includes('success') || txt.includes('executed') || txt.includes('order')) {
                            safeLog('✓ Trade executed successfully.');
                            AndroidTrader.onTradeSuccess('MT4 trade executed for ' + foundSymbol);
                            resolve({ success: true });
                        } else if (txt.includes('error') || txt.includes('failed') || txt.includes('invalid')) {
                            throw new Error('Trade failed or invalid');
                        } else {
                            safeLog('⚠️ No explicit message, assuming trade success.');
                            AndroidTrader.onTradeSuccess('MT4 trade completed for ' + foundSymbol);
                            resolve({ success: true });
                        }
                    })
                    .catch(err => {
                        safeLog('Attempt ' + attemptNumber + ' failed: ' + err.message);
                        reject(err);
                    });
            });
        }

        function executeTradeWithRetries() {
            return new Promise(resolve => {
                let attempt = 1;
                let lastError = null;
                const tryNext = () => {
                    if (attempt > MAX_TRADE_ATTEMPTS) {
                        AndroidTrader.onTradeFailure('MT4 trade failed: ' + (lastError ? lastError.message : 'Unknown'));
                        return resolve(JSON.stringify({ success: false }));
                    }
                    attemptTrade(attempt)
                        .then(result => resolve(JSON.stringify(result)))
                        .catch(e => {
                            lastError = e;
                            safeLog('Retrying in ' + RETRY_DELAY_MS + 'ms...');
                            attempt++;
                            setTimeout(tryNext, RETRY_DELAY_MS);
                        });
                };
                tryNext();
            });
        }

        return executeTradeWithRetries();

    } catch (e) {
        safeLog('Unexpected error: ' + (e.message || 'Unknown'));
        if (typeof AndroidTrader !== 'undefined' && AndroidTrader.onTradeFailure)
            AndroidTrader.onTradeFailure('Unexpected error: ' + e.message);
        return JSON.stringify({ success: false, error: e.message });
    }
})();
""".trimIndent()
    }
}*/