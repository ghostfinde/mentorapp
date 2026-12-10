package com.mticon.mentorapp.tenant

/** Home composition is independent of the mentor's colour palette. */
enum class HomeDesign(
    val key: String,
    val headingFamily: String,
    val brandTitleSp: Float,
    val tileMinHeight: Int,
    val tilePadding: Int,
    val gap: Int,
    val tileRadius: Float
) {
    WELCOME("welcome", "sans-serif", 22f, 126, 14, 5, 24f),
    DASHBOARD("dashboard", "sans-serif-condensed", 20f, 100, 10, 3, 14f),
    LIBRARY("library", "serif", 23f, 106, 12, 4, 16f),
    COMMUNITY("community", "sans-serif-medium", 21f, 116, 13, 5, 20f),
    STUDIO("studio", "sans-serif-black", 32f, 116, 20, 6, 28f),
    SMART("smart", "sans-serif", 21f, 64, 10, 4, 12f);

    companion object {
        fun fromKey(key: String?): HomeDesign? = entries.find { it.key == key }
    }
}
