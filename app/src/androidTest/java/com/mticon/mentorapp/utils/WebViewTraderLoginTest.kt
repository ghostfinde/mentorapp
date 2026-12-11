package com.mticon.mentorapp.utils

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.ValueCallback
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mticon.mentorapp.ai.ScanResultParser
import com.mticon.mentorapp.api.models.Signal
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class WebViewTraderLoginTest {
    @Test
    fun preservesLoginVerificationAcrossBrokerRedirectAndDispatchesOnce() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val completed = CountDownLatch(1)
        val scan = ScanResultParser.parse(JSONObject().put("symbol", "Gold"), "Price Action", "AUTO")
        val signal = Signal(
            id = -1, ticket = -1, symbol = requireNotNull(scan.brokerSymbol), type = "BUY",
            price = 2650.0, tp = 2670.0, sl = 2640.0, lots = 0.01,
            comment = "", created_at = "", updated_at = ""
        )
        lateinit var terminal: RedirectingTerminal
        lateinit var trader: WebViewTrader
        var loginFailure: String? = null
        var loginCount = 0

        instrumentation.runOnMainSync {
            terminal = RedirectingTerminal(instrumentation.targetContext, completed)
            val credentials = TradingCredentials(
                credentialId = "test", platformType = "MT5",
                server = "https://broker.test/terminal", accountId = "fixture",
                password = "test-only", serverName = "Fixture"
            )
            trader = WebViewTrader(terminal, credentials, object : WebViewTraderCallback {
                override fun onLoginSuccess() {
                    loginCount++
                    trader.executeTrade(signal, 1)
                    trader.executeTrade(signal, 1)
                }

                override fun onLoginFailure(errorMessage: String) {
                    loginFailure = errorMessage
                    completed.countDown()
                }

                override fun onTradeSuccess(message: String) = Unit
                override fun onTradeFailure(errorMessage: String) = Unit
            })
            trader.loadTradingTerminal()
        }
        try {
            assertTrue("The order should reach the fake terminal after the login redirect", completed.await(35, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                assertNull(loginFailure)
                assertEquals(1, loginCount)
                assertEquals(1, terminal.orderScriptCount)
                assertTrue(terminal.orderScript.contains("xauusd"))
                assertTrue(!terminal.orderScript.contains("eurusd"))
            }
        } finally {
            instrumentation.runOnMainSync {
                trader.dispose()
                terminal.destroy()
            }
        }
    }

    private class RedirectingTerminal(
        context: Context,
        private val dispatched: CountDownLatch
    ) : WebView(context) {
        var orderScriptCount = 0
            private set
        private var redirected = false
        var orderScript = ""
            private set

        override fun loadUrl(url: String) {
            webViewClient.onPageStarted(this, url, null)
            webViewClient.onPageFinished(this, url)
        }

        override fun evaluateJavascript(script: String, resultCallback: ValueCallback<String>?) {
            when {
                script.contains("tradeClickCount") -> {
                    orderScript = script
                    orderScriptCount++
                    dispatched.countDown()
                }
                script.contains("Login attempt initiated") -> {
                    resultCallback?.onReceiveValue(JSONObject.quote("""{"success":true}"""))
                    Handler(Looper.getMainLooper()).post {
                        redirected = true
                        loadUrl("https://broker.test/terminal/account")
                    }
                }
                else -> {
                    val confidence = if (redirected) 100 else 0
                    val response = """{"isLoggedIn":$redirected,"confidence":$confidence}"""
                    resultCallback?.onReceiveValue(JSONObject.quote(response))
                }
            }
        }
    }
}
