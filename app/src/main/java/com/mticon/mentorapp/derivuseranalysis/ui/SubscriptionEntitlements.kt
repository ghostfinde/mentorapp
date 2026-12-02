package com.mticon.mentorapp.derivuseranalysis.ui

import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe
import com.mticon.mentorapp.utils.SubscriptionManager

/**
 * Gates the analysis feature behind the existing app subscription.
 *
 * This is an ADAPTER, not a second entitlement system. Every decision defers
 * to SubscriptionManager, which stays the single source of truth for what a
 * user has paid for. Nothing here writes subscription state, sets an expiry,
 * or knows how payment works — if the subscription rules change, they change
 * in one place and this follows automatically.
 *
 * All or nothing by design: an active subscription unlocks every market, every
 * timeframe, AI narration and unlimited runs. No subscription unlocks nothing.
 * There is no partial tier to keep in sync.
 *
 * PERFORMANCE NOTE: hasActiveSubscription() reads SharedPreferences and parses
 * a date on every call, and availableMarkets() asks about every symbol in the
 * table — that would be twenty-five date parses to populate one picker. The
 * result is cached per instance and cleared by refresh(), which the Activity
 * calls in onResume and after returning from checkout.
 */
class SubscriptionEntitlements(
    private val subscriptionManager: SubscriptionManager
) : AnalysisEntitlements {

    private var cachedActive: Boolean? = null

    private val isSubscribed: Boolean
        get() = cachedActive
            ?: subscriptionManager.hasActiveSubscription().also { cachedActive = it }

    /**
     * Drops the cache so the next check hits SubscriptionManager again.
     * Call after returning from checkout and in onResume — a subscription can
     * also expire while the screen is open.
     */
    fun refresh() {
        cachedActive = null
    }

    override fun isMarketAllowed(symbol: DerivSymbol): Boolean = isSubscribed

    override fun isTimeframeAllowed(timeframe: Timeframe): Boolean = isSubscribed

    override fun isAiNarrationAllowed(): Boolean = isSubscribed

    override fun canRunAnalysis(): Boolean = isSubscribed

    /** Subscribers have no daily cap, so there is nothing to decrement. */
    override fun recordAnalysisRun() = Unit

    override val capReachedMessage: String get() = LOCK_MESSAGE

    override val lockedMessage: String get() = LOCK_MESSAGE

    // ----------------------------------------------------------------------

    /** True when a subscription exists and is inside its final week. */
    fun isExpiringSoon(): Boolean =
        isSubscribed && subscriptionManager.isExpiringSoon()

    fun daysRemaining(): Int = subscriptionManager.getDaysRemaining()

    fun subscriptionType(): String? = subscriptionManager.getSubscriptionType()

    companion object {
        const val LOCK_MESSAGE =
            "Pair Analysis is part of the app subscription."
    }
}