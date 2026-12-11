package com.mticon.mentorapp.store

import org.junit.Assert.assertEquals
import org.junit.Test

class CheckoutCurrencyTest {
    @Test
    fun registeredNetworkTakesPrecedenceOverDeviceRegion() {
        assertEquals("ZAR", checkoutCurrencyForRegion("za", "US"))
        assertEquals("USD", checkoutCurrencyForRegion("gb", "ZA"))
    }

    @Test
    fun deviceRegionIsUsedWhenNoNetworkCountryIsAvailable() {
        assertEquals("ZAR", checkoutCurrencyForRegion(null, "ZA"))
        assertEquals("USD", checkoutCurrencyForRegion("", "DE"))
        assertEquals("USD", checkoutCurrencyForRegion(null, ""))
    }
}
