package com.mticon.mentorapp.journal

import android.content.Context
import android.util.Log
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Where a journalled trade came from. [stored] is the value kept in the database. */
enum class TradeSource(val stored: String, val label: String) {
    AI_SCAN("ai_scan", "AI Scan"),
    BOT("bot", "AI Bot"),
    SIGNAL("signal", "Signal"),
    MANUAL("manual", "Manual");

    companion object {
        fun from(stored: String?): TradeSource = values().firstOrNull { it.stored == stored } ?: MANUAL
    }
}

/** What the student recorded about how a trade ended. The app never sees the account. */
enum class TradeOutcome(val stored: String, val label: String) {
    OPEN("open", "Open"),
    WIN("win", "Win"),
    LOSS("loss", "Loss"),
    BREAKEVEN("be", "Breakeven");

    companion object {
        fun from(stored: String?): TradeOutcome = values().firstOrNull { it.stored == stored } ?: OPEN
    }
}

@Entity(tableName = "journal_trades", indices = [Index("created_at"), Index("source")])
data class JournalTrade(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val direction: String,
    val lots: Double,
    @ColumnInfo(name = "entry_price") val entryPrice: Double,
    @ColumnInfo(name = "stop_loss") val stopLoss: Double,
    @ColumnInfo(name = "take_profit") val takeProfit: Double,
    val source: String,
    val note: String?,
    val outcome: String = TradeOutcome.OPEN.stored,
    val pnl: Double? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
) {
    val sourceEnum: TradeSource get() = TradeSource.from(source)
    val outcomeEnum: TradeOutcome get() = TradeOutcome.from(outcome)
}

/** Aggregates computed in SQL. */
data class JournalStats(
    val total: Int,
    val wins: Int,
    val losses: Int,
    val pnl: Double
)

@Dao
interface JournalTradeDao {

    @Insert
    suspend fun insertAll(trades: List<JournalTrade>)

    @Query("SELECT * FROM journal_trades ORDER BY created_at DESC LIMIT 500")
    fun observeAll(): Flow<List<JournalTrade>>

    @Query("SELECT * FROM journal_trades WHERE source = :source ORDER BY created_at DESC LIMIT 500")
    fun observeBySource(source: String): Flow<List<JournalTrade>>

    @Query(
        "SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(CASE WHEN outcome = 'win' THEN 1 ELSE 0 END), 0) AS wins, " +
            "COALESCE(SUM(CASE WHEN outcome = 'loss' THEN 1 ELSE 0 END), 0) AS losses, " +
            "COALESCE(SUM(pnl), 0) AS pnl FROM journal_trades"
    )
    fun observeStats(): Flow<JournalStats>

    @Query(
        "SELECT COUNT(*) AS total, " +
            "COALESCE(SUM(CASE WHEN outcome = 'win' THEN 1 ELSE 0 END), 0) AS wins, " +
            "COALESCE(SUM(CASE WHEN outcome = 'loss' THEN 1 ELSE 0 END), 0) AS losses, " +
            "COALESCE(SUM(pnl), 0) AS pnl FROM journal_trades WHERE source = :source"
    )
    fun observeStatsForSource(source: String): Flow<JournalStats>

    @Query("SELECT COUNT(*) FROM journal_trades WHERE source = :source AND created_at >= :since")
    suspend fun countSince(source: String, since: Long): Int

    @Query("UPDATE journal_trades SET outcome = :outcome, pnl = :pnl WHERE id = :id")
    suspend fun setResult(id: Long, outcome: String, pnl: Double?)

    @Query("DELETE FROM journal_trades WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [JournalTrade::class], version = 1, exportSchema = false)
abstract class JournalDatabase : RoomDatabase() {

    abstract fun tradeDao(): JournalTradeDao

    companion object {
        @Volatile
        private var INSTANCE: JournalDatabase? = null

        fun getInstance(context: Context): JournalDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JournalDatabase::class.java,
                    "mentorapp_journal.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
    }
}

/**
 * Records what the app attempted on the student's behalf. Fire-and-forget:
 * a journal failure must never block or fail a trade.
 */
object TradeJournal {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun recordBatch(
        context: Context,
        symbol: String,
        direction: String,
        lots: Double,
        count: Int,
        source: TradeSource,
        entryPrice: Double,
        stopLoss: Double,
        takeProfit: Double,
        note: String? = null
    ) {
        val app = context.applicationContext
        scope.launch {
            try {
                val rows = (0 until count.coerceIn(1, 50)).map {
                    JournalTrade(
                        symbol = symbol.uppercase(),
                        direction = direction.uppercase(),
                        lots = lots,
                        entryPrice = entryPrice,
                        stopLoss = stopLoss,
                        takeProfit = takeProfit,
                        source = source.stored,
                        note = note
                    )
                }
                JournalDatabase.getInstance(app).tradeDao().insertAll(rows)
            } catch (e: Exception) {
                Log.w("TradeJournal", "Could not journal trade: ${e.message}")
            }
        }
    }
}
