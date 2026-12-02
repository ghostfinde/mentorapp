package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import kotlin.math.abs

/**
 * Finds price bands that have repeatedly turned price.
 *
 * Two decisions here are deliberate and worth keeping:
 *
 * 1. Highs and lows are clustered TOGETHER, not separately. A level is a
 *    level. Clustering them apart means a broken resistance that price is now
 *    bouncing off gets reported as two unrelated things instead of one flipped
 *    level, which is the more useful read.
 *
 * 2. Support versus resistance is decided by position against the CURRENT
 *    close, not by the swing type that formed the band. A ceiling that price
 *    has climbed above is a floor now.
 */
class LevelDetector(
    private val clusterAtrMultiple: Double = 0.75,
    private val minimumTouches: Int = 2,
    private val maximumLevels: Int = 5
) {

    fun detect(candles: List<Candle>, swings: List<Swing>, atr: Double): List<Level> {
        if (swings.size < 2 || candles.isEmpty() || atr <= 0.0) return emptyList()

        val lastClose = candles.last().close
        val lastIndex = candles.lastIndex
        val tolerance = atr * clusterAtrMultiple

        val clusters = cluster(swings.sortedBy { it.price }, tolerance)

        return clusters
            .filter { it.size >= minimumTouches }
            .map { members -> toLevel(members, lastClose, lastIndex) }
            .sortedByDescending { it.strength }
            .take(maximumLevels)
            .sortedByDescending { it.mid }
    }

    /**
     * Greedy single-pass clustering over price-sorted swings. A swing joins
     * the open cluster while it stays within [tolerance] of that cluster's
     * running mean; otherwise it opens a new one.
     *
     * Comparing against the running mean rather than the previous member
     * prevents drift — without it a long chain of small steps merges an entire
     * trending range into one meaningless band.
     */
    private fun cluster(sortedSwings: List<Swing>, tolerance: Double): List<List<Swing>> {
        val clusters = mutableListOf<MutableList<Swing>>()
        var current = mutableListOf<Swing>()
        var runningMean = 0.0

        for (swing in sortedSwings) {
            if (current.isEmpty()) {
                current.add(swing)
                runningMean = swing.price
                continue
            }

            if (abs(swing.price - runningMean) <= tolerance) {
                current.add(swing)
                runningMean = current.sumOf { it.price } / current.size
            } else {
                clusters.add(current)
                current = mutableListOf(swing)
                runningMean = swing.price
            }
        }

        if (current.isNotEmpty()) clusters.add(current)
        return clusters
    }

    private fun toLevel(members: List<Swing>, lastClose: Double, lastIndex: Int): Level {
        val top = members.maxOf { it.price }
        val bottom = members.minOf { it.price }
        val lastTouchIndex = members.maxOf { it.index }
        val mid = (top + bottom) / 2.0

        return Level(
            type = if (mid >= lastClose) LevelType.RESISTANCE else LevelType.SUPPORT,
            top = top,
            bottom = bottom,
            touches = members.size,
            lastTouchIndex = lastTouchIndex,
            strength = score(members.size, lastTouchIndex, lastIndex)
        )
    }

    /**
     * Touch count carries more weight than recency, but a level untouched for
     * the whole window should not outrank a fresh one on count alone.
     *
     * Touches saturate at five — a band tested eight times is not meaningfully
     * stronger than one tested five, and without the cap a single noisy
     * cluster dominates the whole list.
     */
    private fun score(touches: Int, lastTouchIndex: Int, lastIndex: Int): Double {
        val touchScore = (touches.coerceAtMost(5) / 5.0)
        val recencyScore = if (lastIndex <= 0) 1.0
        else (lastTouchIndex.toDouble() / lastIndex).coerceIn(0.0, 1.0)
        return (touchScore * 0.65 + recencyScore * 0.35).coerceIn(0.0, 1.0)
    }
}