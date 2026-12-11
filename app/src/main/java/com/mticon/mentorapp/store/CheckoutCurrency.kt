package com.mticon.mentorapp.store

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

internal fun preferredCheckoutCurrency(context: Context): String {
    val networkCountry = runCatching {
        context.getSystemService(TelephonyManager::class.java)?.networkCountryIso
    }.getOrNull()
    return checkoutCurrencyForRegion(networkCountry, Locale.getDefault().country)
}

internal fun checkoutCurrencyForRegion(networkCountry: String?, deviceRegion: String): String {
    val country = networkCountry?.takeIf { it.isNotBlank() } ?: deviceRegion
    return if (country.equals("ZA", ignoreCase = true)) "ZAR" else "USD"
}
