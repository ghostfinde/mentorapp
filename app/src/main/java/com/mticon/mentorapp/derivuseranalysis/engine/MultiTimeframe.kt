package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.CandleRepository
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbol
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Runs the same engine on H4, H1 and M15 and reports whether they agree.
 * Purely local maths on public candle data — no AI call, no scan spent.
 */
object MultiTimeframe {

    val TIMEFRAMES = listOf(Timeframe.H4, Timeframe.H1, Timeframe.M15)

    data class Leg(
        val timeframe: Timeframe,
        val confluence: ConfluenceResult?,
        val error: Throwable?
    )

    data class Verdict(val legs: List<Leg>, val headline: String, val aligned: Boolean)

    suspend fun analyze(repository: CandleRepository, symbol: DerivSymbol): Verdict = coroutineScope {
        val legs = TIMEFRAMES.map { tf ->
            async {
                runCatching {
                    val candles = repository.getCandles(symbol, tf).getOrThrow()
                    val analysis = PriceActionEngine.analyzeOrNull(candles, symbol, tf).getOrThrow()
                    ConfluenceScorer.score(candles, analysis)
                }.fold(
                    onSuccess = { Leg(tf, it, null) },
                    onFailure = { Leg(tf, null, it) }
                )
            }
        }.map { it.await() }

        val directions = legs.mapNotNull { it.confluence?.direction }.filter { it != SignalDirection.NEUTRAL }
        val aligned = directions.size == legs.size && directions.distinct().size == 1
        val headline = when {
            legs.all { it.confluence == null } -> "Couldn't load the timeframes"
            aligned -> "All timeframes agree · ${directions.first().label()}"
            else -> "Timeframes disagree"
        }
        Verdict(legs, headline, aligned)
    }
}
