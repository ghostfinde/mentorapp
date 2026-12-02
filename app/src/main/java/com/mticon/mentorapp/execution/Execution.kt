package com.mticon.mentorapp.execution

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.util.Log
import com.mticon.mentorapp.MetaTraderActivity
import com.mticon.mentorapp.TradingActivity
import com.mticon.mentorapp.api.models.Signal
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.TradeLogManager
import com.mticon.mentorapp.utils.WebViewTrader

/**
 * How orders reach the broker.
 *  - WEBVIEW: the in-app MT4/MT5 web terminal driven by [WebViewTrader] (built-in brokers).
 *  - API: the student's own api2trade connection (any MT4/MT5 broker).
 */
enum class ExecutionMode(val label: String) {
    WEBVIEW("WebView Terminal"),
    API("API Connection (api2trade)");
}

class ExecutionModeManager(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** API only sticks while an api2trade connection is saved; otherwise WEBVIEW. */
    var mode: ExecutionMode
        get() {
            val stored = runCatching { ExecutionMode.valueOf(prefs.getString(KEY_MODE, ExecutionMode.WEBVIEW.name)!!) }
                .getOrDefault(ExecutionMode.WEBVIEW)
            return if (stored == ExecutionMode.API && !com.mticon.mentorapp.api2trade.Api2TradeCredentialsStore(app).hasCredentials)
                ExecutionMode.WEBVIEW else stored
        }
        set(value) {
            prefs.edit().putString(KEY_MODE, value.name).apply()
        }

    val isApiMode: Boolean get() = mode == ExecutionMode.API

    companion object {
        private const val PREFS = "mentorapp_execution"
        private const val KEY_MODE = "mode"
    }
}

/**
 * One order instruction, whatever produced it (server signal, AI scan, bot).
 *
 * AI-scanner and bot orders use a NEGATIVE [signalId] (a local timestamp) and
 * may have [entryPrice] 0.0, meaning "at market".
 */
data class TradeRequest(
    val symbol: String,
    val tradeType: String,
    val entryPrice: Double,
    val takeProfit: Double,
    val stopLoss: Double,
    val lotSize: Double,
    val signalId: Long,
    val comment: String,
    val trades: Int,
    val credentialId: String? = null,
    val isAiScanner: Boolean = false
) {

    /** Enough information to place an order? */
    val isExecutable: Boolean
        get() {
            if (symbol.isBlank()) return false
            // The web-terminal automation places MARKET orders only and treats
            // anything that is not "BUY" as SELL, so only exact BUY/SELL pass.
            val type = tradeType.trim().uppercase()
            if (type != "BUY" && type != "SELL") return false
            if (lotSize <= 0.0 || trades <= 0) return false
            if (entryPrice < 0.0) return false
            return isAiScanner || signalId > 0
        }

    fun toSignal(): Signal = Signal(
        id = signalId,
        ticket = 0L,
        symbol = symbol,
        type = tradeType,
        price = entryPrice,
        tp = takeProfit,
        sl = stopLoss,
        lots = lotSize,
        comment = comment,
        created_at = "",
        updated_at = ""
    )

    /** The extras [TradingActivity] and [com.mticon.mentorapp.BackgroundTradingService] read. */
    fun putInto(intent: Intent): Intent = intent.apply {
        putExtra(EXTRA_CREDENTIAL_ID, credentialId)
        putExtra(EXTRA_SIGNAL_ID, signalId)
        putExtra(EXTRA_SYMBOL, symbol)
        putExtra(EXTRA_TRADE_TYPE, tradeType)
        putExtra(EXTRA_ENTRY_PRICE, entryPrice)
        putExtra(EXTRA_TAKE_PROFIT, takeProfit)
        putExtra(EXTRA_STOP_LOSS, stopLoss)
        putExtra(EXTRA_LOT_SIZE, lotSize)
        putExtra(EXTRA_COMMENT, comment)
        putExtra(EXTRA_TRADES, trades)
        putExtra(EXTRA_IS_AI_SCANNER, isAiScanner)
    }

    companion object {
        const val EXTRA_CREDENTIAL_ID = "CREDENTIAL_ID"
        const val EXTRA_SIGNAL_ID = "SIGNAL_ID"
        const val EXTRA_SYMBOL = "SYMBOL"
        const val EXTRA_TRADE_TYPE = "TRADE_TYPE"
        const val EXTRA_ENTRY_PRICE = "ENTRY_PRICE"
        const val EXTRA_TAKE_PROFIT = "TAKE_PROFIT"
        const val EXTRA_STOP_LOSS = "STOP_LOSS"
        const val EXTRA_LOT_SIZE = "LOT_SIZE"
        const val EXTRA_COMMENT = "COMMENT"
        const val EXTRA_TRADES = "TRADES"
        const val EXTRA_IS_AI_SCANNER = "IS_AI_SCANNER"

        /** Rebuilds a request from a launch intent; null when it carries no trade. */
        fun fromIntent(intent: Intent?): TradeRequest? {
            if (intent == null) return null
            val symbol = intent.getStringExtra(EXTRA_SYMBOL) ?: return null
            val type = intent.getStringExtra(EXTRA_TRADE_TYPE) ?: return null
            return TradeRequest(
                symbol = symbol,
                tradeType = type,
                entryPrice = intent.getDoubleExtra(EXTRA_ENTRY_PRICE, 0.0),
                takeProfit = intent.getDoubleExtra(EXTRA_TAKE_PROFIT, 0.0),
                stopLoss = intent.getDoubleExtra(EXTRA_STOP_LOSS, 0.0),
                lotSize = intent.getDoubleExtra(EXTRA_LOT_SIZE, 0.01),
                signalId = intent.getLongExtra(EXTRA_SIGNAL_ID, 0L),
                comment = intent.getStringExtra(EXTRA_COMMENT) ?: "",
                trades = intent.getIntExtra(EXTRA_TRADES, 1),
                credentialId = intent.getStringExtra(EXTRA_CREDENTIAL_ID),
                isAiScanner = intent.getBooleanExtra(EXTRA_IS_AI_SCANNER, false)
            )
        }
    }
}

/** Progress callbacks for an executor. Results from the WebView path arrive on WebViewTraderCallback. */
interface TradeExecutionListener {
    fun onExecuted(message: String) {}
    fun onFailed(message: String) {}

    companion object {
        val NONE = object : TradeExecutionListener {}
    }
}

interface TradeExecutor {
    fun executeTrade(signal: Signal, totalTrades: Int, listener: TradeExecutionListener)
}

/** The WebView executor: forwards to [WebViewTrader] unchanged. */
class WebViewTradeExecutor(private val trader: WebViewTrader) : TradeExecutor {
    override fun executeTrade(signal: Signal, totalTrades: Int, listener: TradeExecutionListener) {
        trader.executeTrade(signal, totalTrades)
    }
}

/**
 * The single decision point every order goes through.
 *
 * It launches [TradingActivity] with the order (which itself hands off to
 * BackgroundTradingService when the student hides the trading UI). Returns
 * false when the order could not be sent: incomplete, or no broker login saved.
 */
object TradeExecutionRouter {

    private const val TAG = "TradeExecutionRouter"

    fun route(context: Context, request: TradeRequest, fromBackground: Boolean = false): Boolean {
        if (!request.isExecutable) {
            Log.w(TAG, "Refusing incomplete trade request: $request")
            TradeLogManager.warning(context, "Trade request incomplete for ${request.symbol}; not sent")
            return false
        }

        // API mode: the student's api2trade connection places the order directly.
        if (ExecutionModeManager(context).isApiMode) {
            return try {
                val intent = com.mticon.mentorapp.api2trade.ApiTradeExecutionActivity.intent(context, request)
                if (context !is Activity || fromBackground) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                TradeLogManager.info(context, "Routed ${request.symbol} ${request.tradeType} x${request.trades} to api2trade")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Could not start API execution", e)
                TradeLogManager.error(context, "Could not start API execution: ${e.message}")
                false
            }
        }

        val creds = CredentialsManager(context)
        if (!creds.hasCredentials()) {
            TradeLogManager.warning(context, "No MetaTrader login saved — add one to place trades")
            if (!fromBackground) {
                val setup = Intent(context, MetaTraderActivity::class.java)
                if (context !is Activity) setup.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(setup)
            }
            return false
        }

        return try {
            val intent = request.putInto(Intent(context, TradingActivity::class.java))
            if (context !is Activity || fromBackground) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(intent)
            TradeLogManager.info(context, "Routed ${request.symbol} ${request.tradeType} x${request.trades} to the web terminal")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not start the trading screen", e)
            TradeLogManager.error(context, "Could not open the trading terminal: ${e.message}")
            false
        }
    }
}
