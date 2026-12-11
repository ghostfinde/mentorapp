package com.mticon.mentorapp.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanSymbolTest {
    @Test
    fun autoDetectionUsesTheSymbolForEachChart() {
        val gold = ScanResultParser.parse(JSONObject().put("symbol", "Gold"), "Price Action", "AUTO")
        val euro = ScanResultParser.parse(JSONObject().put("symbol", "EUR/USD"), "Price Action", "AUTO")

        assertEquals("XAUUSD", gold.brokerSymbol)
        assertEquals("XAUUSD", gold.pair)
        assertEquals("EURUSD", euro.brokerSymbol)
    }

    @Test
    fun currentChartMetadataOrBrokerSuffixKeepsItsOwnSymbol() {
        val unknown = JSONObject().put("symbol", JSONObject.NULL)
        assertEquals("XAUUSD", ScanResultParser.parse(unknown, "Price Action", "OANDA:XAUUSD").brokerSymbol)
        assertEquals("XAUUSDm", ScanResultParser.parse(unknown, "Price Action", "XAUUSDm").brokerSymbol)
    }

    @Test
    fun unknownInstrumentNeverFallsBackToADefaultPair() {
        for (label in listOf(null, "", "Unknown", "EURUSD or XAUUSD", "2,650")) {
            val payload = JSONObject().put("symbol", label ?: JSONObject.NULL)
            assertNull(ScanResultParser.parse(payload, "Price Action", "AUTO").brokerSymbol)
        }
    }

    @Test
    fun verifiesProtectiveLevelsFollowTheTradeDirection() {
        assertTrue(hasOrderedTradeLevels("BUY", 2650.0, 2640.0, 2670.0))
        assertTrue(hasOrderedTradeLevels("SELL", 2650.0, 2670.0, 2640.0))
        assertFalse(hasOrderedTradeLevels("SELL", 2650.0, 2640.0, 2670.0))
        assertFalse(hasOrderedTradeLevels("BUY", 2650.0, 2650.0, 2670.0))
        assertFalse(hasOrderedTradeLevels("BUY", Double.NaN, 2640.0, 2670.0))
    }
}
