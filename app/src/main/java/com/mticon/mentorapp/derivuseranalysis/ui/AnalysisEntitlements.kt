package com.mticon.mentorapp.derivuseranalysis.ui

import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.data.MarketCategory
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe

/**
 * Everything this feature needs to know about what the user has paid for.
 *
 * Deliberately an interface. MentorApp already has ScanManager doing free /
 * starter / premium tiers with daily caps, and this package should adapt to
 * it rather than invent a second entitlement system that drifts out of sync.
 * Write one adapter (see ScanManagerEntitlements below) and the rest of the
 * package never touches tier logic again.
 */
interface AnalysisEntitlements {

    /** Whether this market is available on the user's current tier. */
    fun isMarketAllowed(symbol: DerivSymbol): Boolean

    /** Whether this timeframe is available on the user's current tier. */
    fun isTimeframeAllowed(timeframe: Timeframe): Boolean

    /** Whether AI narration runs, or the template one is used instead. */
    fun isAiNarrationAllowed(): Boolean

    /** False when a daily cap is exhausted. Checked before any network call. */
    fun canRunAnalysis(): Boolean

    /** Called once per successful run so the cap can be decremented. */
    fun recordAnalysisRun()

    /** Shown when [canRunAnalysis] returns false. */
    val capReachedMessage: String

    /** Shown when a locked market or timeframe is tapped. */
    val lockedMessage: String
}

/**
 * Sensible free tier, and the reference for what an adapter should return.
 *
 * The choices here are a product decision, not a technical one:
 *
 * Majors and volatility indices are open because a gate at the door kills the
 * funnel — most installs are not ready to pay, and someone who never sees the
 * feature work never pays either. What is held back is breadth and speed, not
 * the thing itself.
 *
 * D1 and H4 are free because they need the least data and refresh least often,
 * so the free tier also costs the least to serve. Lower timeframes cost more
 * per user and are worth more to an active trader — those are the ones to
 * charge for.
 */
class FreeTierEntitlements(
    private val dailyLimit: Int = 5
) : AnalysisEntitlements {

    private var runsToday = 0

    override fun isMarketAllowed(symbol: DerivSymbol): Boolean =
        symbol.category == MarketCategory.FOREX_MAJOR ||
                symbol.category == MarketCategory.SYNTHETIC_VOLATILITY

    override fun isTimeframeAllowed(timeframe: Timeframe): Boolean =
        timeframe == Timeframe.H4 || timeframe == Timeframe.D1

    override fun isAiNarrationAllowed(): Boolean = false

    override fun canRunAnalysis(): Boolean = runsToday < dailyLimit

    override fun recordAnalysisRun() {
        runsToday++
    }

    override val capReachedMessage: String
        get() = "You have used your $dailyLimit free analyses for today."

    override val lockedMessage: String
        get() = "This market and timeframe are available on a paid plan."
}

/** Everything open. Use for development and for internal builds. */
class UnlockedEntitlements : AnalysisEntitlements {
    override fun isMarketAllowed(symbol: DerivSymbol) = true
    override fun isTimeframeAllowed(timeframe: Timeframe) = true
    override fun isAiNarrationAllowed() = true
    override fun canRunAnalysis() = true
    override fun recordAnalysisRun() = Unit
    override val capReachedMessage = ""
    override val lockedMessage = ""
}

/*
ADAPTER TEMPLATE — fill in against the real ScanManager and delete this comment.

class ScanManagerEntitlements(
    private val scanManager: ScanManager
) : AnalysisEntitlements {

    override fun isMarketAllowed(symbol: DerivSymbol): Boolean =
        when (scanManager.currentTier()) {
            Tier.FREE -> symbol.category == MarketCategory.FOREX_MAJOR ||
                         symbol.category == MarketCategory.SYNTHETIC_VOLATILITY
            else -> true
        }

    override fun isTimeframeAllowed(timeframe: Timeframe): Boolean =
        when (scanManager.currentTier()) {
            Tier.FREE -> timeframe == Timeframe.H4 || timeframe == Timeframe.D1
            Tier.STARTER -> timeframe != Timeframe.M15
            else -> true
        }

    override fun isAiNarrationAllowed(): Boolean = scanManager.isPremium()

    override fun canRunAnalysis(): Boolean = scanManager.hasScansRemaining()

    override fun recordAnalysisRun() = scanManager.consumeScan()

    override val capReachedMessage get() = scanManager.limitMessage()
    override val lockedMessage get() = "Upgrade to unlock this market."
}

Decide one thing before wiring it: whether an analysis run spends the SAME
daily quota as an image scan, or has its own. They cost very different amounts
to serve — an analysis run is one cached candle fetch plus local maths, a
vision scan is an image upload to a model. Sharing one counter makes the
cheaper feature subsidise the expensive one and will distort the economics as
usage grows.
*/

/** Markets this tier can actually open, for building the picker. */
fun AnalysisEntitlements.availableMarkets(): List<DerivSymbol> =
    DerivSymbols.ALL.filter { isMarketAllowed(it) }

/** Timeframes this tier can actually open, for building the picker. */
fun AnalysisEntitlements.availableTimeframes(): List<Timeframe> =
    Timeframe.DEFAULT_SET.filter { isTimeframeAllowed(it) }