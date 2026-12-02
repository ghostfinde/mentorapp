package com.mticon.mentorapp.derivuseranalysis.engine

import com.mticon.mentorapp.derivuseranalysis.data.Candle
import com.mticon.mentorapp.derivuseranalysis.data.DerivSymbols
import com.mticon.mentorapp.derivuseranalysis.data.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.random.Random

/**
 * Phase 2 verification. Runs on the JVM with `./gradlew test` — no emulator.
 *
 * Place under: app/src/test/java/com/mticon/itradebot/derivuseranalysis/engine/
 *
 * The engine is deterministic, so these tests use a seeded generator and are
 * safe to assert on exactly. If one of these starts failing after a change to
 * a detector, the detector changed behaviour — that is the point.
 */
class PriceActionEngineTest {

    private val symbol = DerivSymbols.USDCAD
    private val timeframe = Timeframe.M15

    // ----------------------------------------------------------------------
    // Synthetic data
    // ----------------------------------------------------------------------

    /**
     * Builds a candle series with a controllable drift and a sine wave, so the
     * result has genuine swing structure rather than a straight line.
     *
     * [driftPerBar] positive makes an uptrend, negative a downtrend, zero a
     * range.
     */
    private fun buildSeries(
        count: Int,
        startPrice: Double = 1.3700,
        driftPerBar: Double = 0.00008,
        waveAmplitude: Double = 0.0018,
        wavePeriod: Double = 22.0,
        noise: Double = 0.00012,
        seed: Int = 42
    ): List<Candle> {
        val random = Random(seed)
        val out = ArrayList<Candle>(count)
        var epoch = 1_700_000_000L

        for (i in 0 until count) {
            val centre = startPrice +
                    driftPerBar * i +
                    waveAmplitude * sin(i / wavePeriod * 2 * Math.PI)

            val open = centre + (random.nextDouble() - 0.5) * noise
            val close = centre + (random.nextDouble() - 0.5) * noise
            val high = maxOf(open, close) + random.nextDouble() * noise
            val low = minOf(open, close) - random.nextDouble() * noise

            out.add(Candle(epoch, open, high, low, close))
            epoch += timeframe.granularitySeconds
        }
        return out
    }

    // ----------------------------------------------------------------------
    // Guard rails
    // ----------------------------------------------------------------------

    @Test
    fun `rejects a series that is too short`() {
        val candles = buildSeries(count = 20)
        val result = PriceActionEngine.analyzeOrNull(candles, symbol, timeframe)
        assertTrue("Short series should fail", result.isFailure)
        assertTrue(result.exceptionOrNull() is InsufficientDataException)
    }

    @Test
    fun `rejects out of order candles`() {
        val candles = buildSeries(count = 200).reversed()
        val result = PriceActionEngine.analyzeOrNull(candles, symbol, timeframe)
        assertTrue("Reversed series should fail validation", result.isFailure)
    }

    // ----------------------------------------------------------------------
    // Core behaviour
    // ----------------------------------------------------------------------

    @Test
    fun `produces a complete result on a healthy series`() {
        val candles = buildSeries(count = 300)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)

        assertEquals(300, result.candleCount)
        assertEquals(candles.last().close, result.lastClose, 1e-9)
        assertEquals(candles.first().epoch, result.firstEpoch)
        assertEquals(candles.last().epoch, result.lastEpoch)
        assertTrue("ATR must be positive", result.atr > 0.0)
        assertTrue("Should find swings", result.swings.isNotEmpty())
        assertTrue("Should find levels", result.levels.isNotEmpty())
    }

    @Test
    fun `swings strictly alternate high and low`() {
        val candles = buildSeries(count = 400)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)

        result.swings.zipWithNext { a, b ->
            assertTrue(
                "Two ${a.type} swings in a row at index ${a.index} and ${b.index}",
                a.type != b.type
            )
        }
    }

    @Test
    fun `swing indices ascend and stay in bounds`() {
        val candles = buildSeries(count = 400)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)

        result.swings.zipWithNext { a, b ->
            assertTrue("Swing indices must ascend", b.index > a.index)
        }
        result.swings.forEach {
            assertTrue(it.index in candles.indices)
        }
    }

    @Test
    fun `detects a bullish trend`() {
        val candles = buildSeries(count = 400, driftPerBar = 0.00020)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)
        assertEquals(Bias.BULLISH, result.structure.bias)
    }

    @Test
    fun `detects a bearish trend`() {
        val candles = buildSeries(count = 400, driftPerBar = -0.00020)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)
        assertEquals(Bias.BEARISH, result.structure.bias)
    }

    @Test
    fun `levels are classified against the current close`() {
        val candles = buildSeries(count = 300)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)

        result.levels.forEach { level ->
            if (level.type == LevelType.RESISTANCE) {
                assertTrue(
                    "Resistance must sit at or above the close",
                    level.mid >= result.lastClose
                )
            } else {
                assertTrue(
                    "Support must sit below the close",
                    level.mid < result.lastClose
                )
            }
            assertTrue("Level top must be at or above bottom", level.top >= level.bottom)
            assertTrue("Strength must be normalised", level.strength in 0.0..1.0)
            assertTrue("Levels need at least two touches", level.touches >= 2)
        }
    }

    @Test
    fun `zones report correct geometry and fill state`() {
        val candles = buildSeries(count = 400, noise = 0.00060)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)

        result.zones.forEach { zone ->
            assertTrue("Zone top must exceed bottom", zone.top > zone.bottom)
            assertTrue(zone.startIndex in candles.indices)
            if (zone.filled) {
                assertNotNull("A filled zone must record where", zone.filledAtIndex)
                assertTrue(zone.filledAtIndex!! > zone.startIndex)
            } else {
                assertEquals(null, zone.filledAtIndex)
            }
        }
    }

    @Test
    fun `trendlines lean the right way and project correctly`() {
        val candles = buildSeries(count = 400, driftPerBar = 0.00020)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)

        result.trendlines.forEach { line ->
            when (line.type) {
                TrendlineType.ASCENDING_SUPPORT ->
                    assertTrue("Ascending support must rise", line.slopePerBar > 0.0)

                TrendlineType.DESCENDING_RESISTANCE ->
                    assertTrue("Descending resistance must fall", line.slopePerBar < 0.0)
            }
            assertEquals(line.startPrice, line.priceAt(line.startIndex), 1e-9)
            assertEquals(line.endPrice, line.priceAt(line.endIndex), 1e-6)
        }
    }

    @Test
    fun `patterns carry a correct barsAgo`() {
        val candles = buildSeries(count = 300)
        val result = PriceActionEngine.analyze(candles, symbol, timeframe)

        result.patterns.forEach { pattern ->
            assertEquals(candles.lastIndex - pattern.index, pattern.barsAgo)
            assertEquals(candles[pattern.index].epoch, pattern.epoch)
        }
    }

    @Test
    fun `detects a hand built bullish engulfing`() {
        val base = buildSeries(count = 200).toMutableList()
        val lastEpoch = base.last().epoch
        val price = base.last().close

        // A small bearish bar, then a large bullish bar swallowing its body.
        base[base.lastIndex - 1] = Candle(
            epoch = lastEpoch - timeframe.granularitySeconds,
            open = price + 0.0010,
            high = price + 0.0012,
            low = price + 0.0004,
            close = price + 0.0006
        )
        base[base.lastIndex] = Candle(
            epoch = lastEpoch,
            open = price + 0.0004,
            high = price + 0.0026,
            low = price + 0.0002,
            close = price + 0.0024
        )

        val result = PriceActionEngine.analyze(base, symbol, timeframe)
        assertTrue(
            "Expected a bullish engulfing on the final bar",
            result.patterns.any {
                it.type == PatternType.BULLISH_ENGULFING && it.barsAgo == 0
            }
        )
    }

    @Test
    fun `is deterministic`() {
        val candles = buildSeries(count = 300)
        val a = PriceActionEngine.analyze(candles, symbol, timeframe)
        val b = PriceActionEngine.analyze(candles, symbol, timeframe)

        assertEquals(a.swings, b.swings)
        assertEquals(a.levels, b.levels)
        assertEquals(a.zones, b.zones)
        assertEquals(a.trendlines, b.trendlines)
        assertEquals(a.structure.bias, b.structure.bias)
    }

    @Test
    fun `handles a flat series without dividing by zero`() {
        val flat = (0 until 200).map { i ->
            Candle(
                epoch = 1_700_000_000L + i * timeframe.granularitySeconds,
                open = 1.3700, high = 1.3700, low = 1.3700, close = 1.3700
            )
        }
        val result = PriceActionEngine.analyzeOrNull(flat, symbol, timeframe)
        // Must not throw. Either it analyses to an empty read or it reports
        // insufficient data — both are acceptable, a crash is not.
        assertTrue(result.isSuccess || result.exceptionOrNull() is InsufficientDataException)
        result.getOrNull()?.let {
            assertTrue("ATR must never be zero", it.atr > 0.0)
        }
    }
}