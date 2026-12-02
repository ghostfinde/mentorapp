package com.mticon.mentorapp.derivuseranalysis.data

import android.content.Context

/** Markets the student pinned in Pair Analysis. Setup alerts scan these. */
class Watchlist(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun codes(): List<String> =
        prefs.getString(KEY, "")!!.split(',').filter { it.isNotBlank() }

    fun entries(): List<DerivSymbol> = codes().mapNotNull { DerivSymbols.byCode(it) }

    fun contains(symbol: DerivSymbol): Boolean = codes().contains(symbol.code)

    fun isFull(): Boolean = codes().size >= MAX_ENTRIES

    /** Pins or unpins [symbol]; returns true when it is now pinned. */
    fun toggle(symbol: DerivSymbol): Boolean {
        val list = codes().toMutableList()
        val pinned = if (list.remove(symbol.code)) {
            false
        } else {
            if (list.size >= MAX_ENTRIES) return false
            list.add(symbol.code)
            true
        }
        prefs.edit().putString(KEY, list.joinToString(",")).apply()
        return pinned
    }

    companion object {
        const val MAX_ENTRIES = 8
        private const val PREFS = "mentorapp_watchlist"
        private const val KEY = "codes"
    }
}
