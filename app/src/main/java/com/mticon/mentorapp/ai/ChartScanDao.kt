package com.mticon.mentorapp.ai

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/**
 * Win/loss tally for one strategy.
 *
 * [marked] counts only scans the user actually graded — a strategy with two wins
 * out of two marked scans and forty unmarked ones is not a 100% strategy, and the
 * UI needs the sample size to say so honestly.
 */
data class StrategyStat(
    val strategyUsed: String?,
    val total: Int,
    val marked: Int,
    val wins: Int,
    val losses: Int
) {
    /** Null when nothing has been graded — the caller must not render 0%. */
    val winRate: Int?
        get() = if (wins + losses == 0) null else (wins * 100) / (wins + losses)
}

@Dao
interface ChartScanDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(scan: ChartScanEntity): Long

    @Query("SELECT * FROM chart_scans ORDER BY timestamp DESC")
    fun observeAllScans(): Flow<List<ChartScanEntity>>

    @Query("SELECT * FROM chart_scans ORDER BY timestamp DESC")
    suspend fun getAllScans(): List<ChartScanEntity>

    @Query("SELECT * FROM chart_scans WHERE id = :id")
    suspend fun getScan(id: Int): ChartScanEntity?

    @Query("SELECT COUNT(*) FROM chart_scans")
    suspend fun getTotalCount(): Int

    @Query("DELETE FROM chart_scans WHERE id = :id")
    suspend fun deleteScan(id: Int)

    @Query("DELETE FROM chart_scans")
    suspend fun clearAll()

    // ── Search & filter ───────────────────────────────────────────────────

    /**
     * One query drives the whole filter bar.
     *
     * Every filter is nullable and skipped when null, so the UI can combine any
     * subset without needing a query per permutation. The LIKE runs against the
     * pair, the bias sentence and the pattern JSON, because users search for
     * "gold", "order block" and "XAU" interchangeably.
     */
    @Query(
        """
        SELECT * FROM chart_scans
        WHERE (:query IS NULL OR :query = ''
               OR pair         LIKE '%' || :query || '%'
               OR bias         LIKE '%' || :query || '%'
               OR patternsJson LIKE '%' || :query || '%')
          AND (:trend    IS NULL OR trend        = :trend)
          AND (:strategy IS NULL OR strategyUsed = :strategy)
          AND (:outcome  IS NULL OR outcome      = :outcome)
          AND (:since    IS NULL OR timestamp   >= :since)
        ORDER BY timestamp DESC
        """
    )
    fun observeFiltered(
        query: String? = null,
        trend: String? = null,
        strategy: String? = null,
        outcome: String? = null,
        since: Long? = null
    ): Flow<List<ChartScanEntity>>

    /** Distinct pairs seen, most recent first — populates the filter chips. */
    @Query("SELECT DISTINCT pair FROM chart_scans WHERE pair IS NOT NULL AND pair != '' ORDER BY timestamp DESC")
    suspend fun distinctPairs(): List<String>

    @Query("SELECT DISTINCT strategyUsed FROM chart_scans WHERE strategyUsed IS NOT NULL ORDER BY timestamp DESC")
    suspend fun distinctStrategies(): List<String>

    /** Most recent scan for a pair — the "before" side of a re-scan comparison. */
    @Query("SELECT * FROM chart_scans WHERE pair = :pair ORDER BY timestamp DESC LIMIT 1")
    suspend fun latestForPair(pair: String): ChartScanEntity?

    // ── Journal ───────────────────────────────────────────────────────────

    @Query("UPDATE chart_scans SET outcome = :outcome, outcomeAt = :at WHERE id = :id")
    suspend fun setOutcome(id: Int, outcome: String, at: Long = System.currentTimeMillis())

    @Query("UPDATE chart_scans SET note = :note WHERE id = :id")
    suspend fun setNote(id: Int, note: String?)

    /**
     * Win rate per strategy, computed in SQL rather than by loading every row.
     * History is unbounded, so the aggregate belongs in the database.
     */
    @Query(
        """
        SELECT strategyUsed                                       AS strategyUsed,
               COUNT(*)                                           AS total,
               SUM(CASE WHEN outcome IN ('win','loss') THEN 1 ELSE 0 END) AS marked,
               SUM(CASE WHEN outcome = 'win'  THEN 1 ELSE 0 END)  AS wins,
               SUM(CASE WHEN outcome = 'loss' THEN 1 ELSE 0 END)  AS losses
        FROM chart_scans
        GROUP BY strategyUsed
        ORDER BY total DESC
        """
    )
    fun observeStrategyStats(): Flow<List<StrategyStat>>

    /** Overall record across every strategy. */
    @Query(
        """
        SELECT NULL                                               AS strategyUsed,
               COUNT(*)                                           AS total,
               SUM(CASE WHEN outcome IN ('win','loss') THEN 1 ELSE 0 END) AS marked,
               SUM(CASE WHEN outcome = 'win'  THEN 1 ELSE 0 END)  AS wins,
               SUM(CASE WHEN outcome = 'loss' THEN 1 ELSE 0 END)  AS losses
        FROM chart_scans
        """
    )
    fun observeOverallStats(): Flow<StrategyStat>

    // ── Streak ────────────────────────────────────────────────────────────

    /**
     * Distinct local days that have at least one scan, newest first.
     *
     * 'unixepoch' plus 'localtime' groups by the user's own calendar day, so a
     * scan at 23:50 and one at 00:10 correctly count as two separate days rather
     * than being bucketed by UTC.
     */
    @Query(
        """
        SELECT DISTINCT date(timestamp / 1000, 'unixepoch', 'localtime') AS day
        FROM chart_scans
        ORDER BY day DESC
        """
    )
    suspend fun scanDays(): List<String>

    @Query("SELECT COUNT(*) FROM chart_scans WHERE date(timestamp / 1000, 'unixepoch', 'localtime') = date('now', 'localtime')")
    fun observeTodayCount(): Flow<Int>
}
