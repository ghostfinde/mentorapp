package com.mticon.mentorapp.bot.data

import android.content.Context
import com.mticon.mentorapp.ai.ScanStrategy
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.journal.JournalDatabase
import com.mticon.mentorapp.journal.TradeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

enum class BotState(val label: String) {
    RUNNING("Running"),
    PAUSED("Paused")
}

/** How readily the bot takes a setup. Sets the default confidence floor. */
enum class BotAggression(val label: String, val defaultMinConfidence: Int) {
    CONSERVATIVE("Conservative", 75),
    BALANCED("Balanced", 65),
    AGGRESSIVE("Aggressive", 55)
}

/** What the student set up on the Setup tab. */
data class BotConfig(
    /** Deriv market used for the chart data, e.g. "frxEURUSD". */
    val marketCode: String = DerivSymbols.EURUSD.code,
    /** The symbol exactly as the student's broker names it, e.g. "EURUSDm". */
    val brokerSymbol: String = "EURUSD",
    val timeframe: String = "H1",
    val strategyKey: String = "price_action",
    val aggression: BotAggression = BotAggression.BALANCED,
    val minConfidence: Int = BotAggression.BALANCED.defaultMinConfidence,
    val intervalMinutes: Int = 60,
    val maxTradesPerDay: Int = 3,
    val lotSize: Double = 0.01
) {
    val pairDisplay: String
        get() = DerivSymbols.byCode(marketCode)?.display ?: brokerSymbol

    fun toJson(): JSONObject = JSONObject()
        .put("market", marketCode).put("broker", brokerSymbol).put("tf", timeframe)
        .put("strategy", strategyKey).put("aggr", aggression.name).put("conf", minConfidence)
        .put("interval", intervalMinutes).put("max", maxTradesPerDay).put("lots", lotSize)

    companion object {
        fun fromJson(o: JSONObject?): BotConfig {
            if (o == null) return BotConfig()
            return BotConfig(
                marketCode = o.optString("market", DerivSymbols.EURUSD.code),
                brokerSymbol = o.optString("broker", "EURUSD"),
                timeframe = o.optString("tf", "H1"),
                strategyKey = o.optString("strategy", "price_action"),
                aggression = runCatching { BotAggression.valueOf(o.optString("aggr")) }.getOrDefault(BotAggression.BALANCED),
                minConfidence = o.optInt("conf", 65),
                intervalMinutes = o.optInt("interval", 60).coerceAtLeast(15),
                maxTradesPerDay = o.optInt("max", 3).coerceIn(1, 20),
                lotSize = o.optDouble("lots", 0.01)
            )
        }
    }
}

/** A live run of the bot. Null in the repository means "not running". */
data class BotSession(
    val config: BotConfig,
    val strategy: ScanStrategy,
    val botState: BotState,
    val startedAt: Long,
    val scans: Int,
    val tradesSent: Int,
    val consecutiveFailures: Int,
    val lastScanAt: Long?,
    val lastScanOutcome: String?
) {
    val pairDisplay: String get() = config.pairDisplay
    val timeframe: String get() = config.timeframe
    val aggression: BotAggression get() = config.aggression
    val maxTradesPerDay: Int get() = config.maxTradesPerDay
}

/** One line in the bot's history: a scan and what the bot did with it. */
data class BotEvent(
    val at: Long,
    val kind: Kind,
    val title: String,
    val detail: String
) {
    enum class Kind { TRADE, PASS, FAIL, INFO }
}

/**
 * Persists the bot's config, session and history in SharedPreferences and
 * exposes them as flows. Process-wide state so the home panel, the bot screen
 * and the background scanner all see the same thing.
 */
class BotRepository(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        ensureLoaded(app)
    }

    // ─── Config ─────────────────────────────────────────────────────────────

    fun config(): BotConfig = BotConfig.fromJson(prefs.getString(KEY_CONFIG, null)?.let { runCatching { JSONObject(it) }.getOrNull() })

    fun saveConfig(config: BotConfig) {
        prefs.edit().putString(KEY_CONFIG, config.toJson().toString()).apply()
        session.value?.let { s -> persistSession(s.copy(config = config, strategy = ScanStrategy.resolve(app, config.strategyKey))) }
    }

    fun hasConfig(): Boolean = prefs.contains(KEY_CONFIG)

    // ─── Session ────────────────────────────────────────────────────────────

    fun observeSession(): Flow<BotSession?> = session.asStateFlow()

    fun currentSession(): BotSession? = session.value

    fun startSession(): BotSession {
        val cfg = config()
        val s = BotSession(
            config = cfg,
            strategy = ScanStrategy.resolve(app, cfg.strategyKey),
            botState = BotState.RUNNING,
            startedAt = System.currentTimeMillis(),
            scans = 0,
            tradesSent = 0,
            consecutiveFailures = 0,
            lastScanAt = null,
            lastScanOutcome = null
        )
        persistSession(s)
        log(BotEvent(System.currentTimeMillis(), BotEvent.Kind.INFO, "Bot started", "${cfg.pairDisplay} ${cfg.timeframe} · ${s.strategy.displayName}"))
        return s
    }

    fun setState(state: BotState) {
        session.value?.let { persistSession(it.copy(botState = state)) }
    }

    /** Ends the run. [reason] is logged when given. */
    fun stopSession(reason: String?) {
        if (session.value != null) {
            log(BotEvent(System.currentTimeMillis(), BotEvent.Kind.INFO, "Bot stopped", reason ?: "Stopped by you"))
        }
        prefs.edit().remove(KEY_SESSION).apply()
        session.value = null
    }

    fun recordScan(outcome: String, traded: Boolean, failed: Boolean) {
        val s = session.value ?: return
        persistSession(
            s.copy(
                scans = s.scans + if (failed) 0 else 1,
                tradesSent = s.tradesSent + if (traded) 1 else 0,
                consecutiveFailures = if (failed) s.consecutiveFailures + 1 else 0,
                lastScanAt = System.currentTimeMillis(),
                lastScanOutcome = outcome
            )
        )
    }

    private fun persistSession(s: BotSession) {
        val o = JSONObject()
            .put("config", s.config.toJson())
            .put("strategy", s.strategy.key)
            .put("state", s.botState.name)
            .put("started", s.startedAt)
            .put("scans", s.scans)
            .put("trades", s.tradesSent)
            .put("fails", s.consecutiveFailures)
            .put("lastAt", s.lastScanAt ?: 0L)
            .put("lastOutcome", s.lastScanOutcome ?: "")
        prefs.edit().putString(KEY_SESSION, o.toString()).apply()
        session.value = s
    }

    // ─── Credits (the student's scan balance) ───────────────────────────────

    fun observeCredits(): Flow<Int> = credits.asStateFlow().map { it.coerceAtLeast(0) }

    // ─── Trades today (from the journal, so it agrees with it) ──────────────

    fun observeTradesToday(): Flow<Int> =
        JournalDatabase.getInstance(app).tradeDao().observeBySource(TradeSource.BOT.stored)
            .map { list -> val since = startOfToday(); list.count { it.createdAt >= since } }

    suspend fun tradesToday(): Int =
        JournalDatabase.getInstance(app).tradeDao().countSince(TradeSource.BOT.stored, startOfToday())

    // ─── History ────────────────────────────────────────────────────────────

    fun observeHistory(): StateFlow<List<BotEvent>> = history.asStateFlow()

    fun log(event: BotEvent) {
        val list = (listOf(event) + history.value).take(MAX_HISTORY)
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("at", it.at).put("k", it.kind.name).put("t", it.title).put("d", it.detail))
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
        history.value = list
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
        history.value = emptyList()
    }

    companion object {
        private const val PREFS = "mentorapp_bot"
        private const val KEY_CONFIG = "config"
        private const val KEY_SESSION = "session"
        private const val KEY_HISTORY = "history"
        private const val MAX_HISTORY = 150

        private val session = MutableStateFlow<BotSession?>(null)
        private val history = MutableStateFlow<List<BotEvent>>(emptyList())
        private val credits = MutableStateFlow(-1)

        @Volatile
        private var loaded = false

        /** Called whenever the scan balance changes (ScanManager writes through here). */
        fun publishCredits(balance: Int) {
            credits.value = balance
        }

        private fun startOfToday(): Long = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        private fun ensureLoaded(app: Context) {
            if (loaded) return
            synchronized(this) {
                if (loaded) return
                val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                session.value = prefs.getString(KEY_SESSION, null)?.let { raw ->
                    runCatching {
                        val o = JSONObject(raw)
                        val cfg = BotConfig.fromJson(o.optJSONObject("config"))
                        BotSession(
                            config = cfg,
                            strategy = ScanStrategy.resolve(app, o.optString("strategy", cfg.strategyKey)),
                            botState = runCatching { BotState.valueOf(o.optString("state")) }.getOrDefault(BotState.RUNNING),
                            startedAt = o.optLong("started"),
                            scans = o.optInt("scans"),
                            tradesSent = o.optInt("trades"),
                            consecutiveFailures = o.optInt("fails"),
                            lastScanAt = o.optLong("lastAt").takeIf { it > 0 },
                            lastScanOutcome = o.optString("lastOutcome").takeIf { it.isNotBlank() }
                        )
                    }.getOrNull()
                }
                history.value = prefs.getString(KEY_HISTORY, null)?.let { raw ->
                    runCatching {
                        val arr = JSONArray(raw)
                        (0 until arr.length()).map { i ->
                            val e = arr.getJSONObject(i)
                            BotEvent(
                                e.optLong("at"),
                                runCatching { BotEvent.Kind.valueOf(e.optString("k")) }.getOrDefault(BotEvent.Kind.INFO),
                                e.optString("t"),
                                e.optString("d")
                            )
                        }
                    }.getOrNull()
                } ?: emptyList()
                credits.value = com.mticon.mentorapp.ai.ScanManager(app).cachedBalance()
                loaded = true
            }
        }
    }
}
