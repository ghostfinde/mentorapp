package com.mticon.mentorapp.utils

/**
 * The five built-in skins a mentor can choose for their app.
 *
 * A skin is a complete look: a colour palette plus one choice on every style
 * axis in [UiStyle]. The mentor picks one in the dashboard (`skin` in
 * TenantConfig) and may override the accent and background colours on top.
 * Students can pick another skin in Profile unless they leave
 * "Use my mentor's branding" on (the default).
 */
enum class AppSkin(
    val key: String,
    val skinName: String,
    val tagline: String,
    val palette: AppTheme,
    val button: UiStyle.ButtonShape,
    val surface: UiStyle.SurfaceStyle,
    val nav: UiStyle.NavStyle,
    val type: UiStyle.TypeStyle,
    val motion: UiStyle.MotionStyle,
    val density: UiStyle.UiDensity
) {
    MIDNIGHT(
        key = "midnight",
        skinName = "Midnight",
        tagline = "Calm, dark and focused",
        palette = AppTheme(
            name = "Midnight",
            primaryColor = "#3B82F6",
            secondaryColor = "#2563EB",
            backgroundColor = "#0B1220",
            backgroundGradientStart = "#13203A",
            backgroundGradientEnd = "#0B1220",
            cardBackgroundColor = "#141E30",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#9FB3D1",
            accentColor = "#60A5FA"
        ),
        button = UiStyle.ButtonShape.CLASSIC,
        surface = UiStyle.SurfaceStyle.CLASSIC,
        nav = UiStyle.NavStyle.CLASSIC,
        type = UiStyle.TypeStyle.SYSTEM,
        motion = UiStyle.MotionStyle.FULL,
        density = UiStyle.UiDensity.COMFORTABLE
    ),
    NEON(
        key = "neon",
        skinName = "Neon",
        tagline = "Glowing edges, trading-floor energy",
        palette = AppTheme(
            name = "Neon",
            primaryColor = "#00E5FF",
            secondaryColor = "#00B8D4",
            backgroundColor = "#05070D",
            backgroundGradientStart = "#071A24",
            backgroundGradientEnd = "#05070D",
            cardBackgroundColor = "#0D1520",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#7FDBFF",
            accentColor = "#00FFA3"
        ),
        button = UiStyle.ButtonShape.NEON,
        surface = UiStyle.SurfaceStyle.OUTLINE,
        nav = UiStyle.NavStyle.FLOATING,
        type = UiStyle.TypeStyle.CONDENSED,
        motion = UiStyle.MotionStyle.FULL,
        density = UiStyle.UiDensity.COMFORTABLE
    ),
    GLASS(
        key = "glass",
        skinName = "Glass",
        tagline = "Frosted panels and soft light",
        palette = AppTheme(
            name = "Glass",
            primaryColor = "#A78BFA",
            secondaryColor = "#8B5CF6",
            backgroundColor = "#0E0B1A",
            backgroundGradientStart = "#2A1E4A",
            backgroundGradientEnd = "#0E0B1A",
            cardBackgroundColor = "#1B1530",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#C4B5FD",
            accentColor = "#F0ABFC"
        ),
        button = UiStyle.ButtonShape.GLASS,
        surface = UiStyle.SurfaceStyle.GLASS,
        nav = UiStyle.NavStyle.GLASS,
        type = UiStyle.TypeStyle.ROUNDED,
        motion = UiStyle.MotionStyle.FULL,
        density = UiStyle.UiDensity.COMFORTABLE
    ),
    ROYAL(
        key = "royal",
        skinName = "Royal Gold",
        tagline = "Black and gold, premium mentor feel",
        palette = AppTheme(
            name = "Royal Gold",
            primaryColor = "#F5B700",
            secondaryColor = "#D49A00",
            backgroundColor = "#0A0906",
            backgroundGradientStart = "#2A2109",
            backgroundGradientEnd = "#0A0906",
            cardBackgroundColor = "#1A170E",
            textPrimaryColor = "#FFF8E1",
            textSecondaryColor = "#E8CF8A",
            accentColor = "#FFD54F"
        ),
        button = UiStyle.ButtonShape.PILL,
        surface = UiStyle.SurfaceStyle.ELEVATED,
        nav = UiStyle.NavStyle.GRADIENT,
        type = UiStyle.TypeStyle.SERIF,
        motion = UiStyle.MotionStyle.FULL,
        density = UiStyle.UiDensity.COMFORTABLE
    ),
    CARBON(
        key = "carbon",
        skinName = "Carbon",
        tagline = "Minimal, compact, all business",
        palette = AppTheme(
            name = "Carbon",
            primaryColor = "#22C55E",
            secondaryColor = "#16A34A",
            backgroundColor = "#0C0C0C",
            backgroundGradientStart = "#161616",
            backgroundGradientEnd = "#0C0C0C",
            cardBackgroundColor = "#171717",
            textPrimaryColor = "#F5F5F5",
            textSecondaryColor = "#A3A3A3",
            accentColor = "#4ADE80"
        ),
        button = UiStyle.ButtonShape.SHARP,
        surface = UiStyle.SurfaceStyle.CLASSIC,
        nav = UiStyle.NavStyle.CLASSIC,
        type = UiStyle.TypeStyle.MONO,
        motion = UiStyle.MotionStyle.REDUCED,
        density = UiStyle.UiDensity.COMPACT
    );

    /** The [ThemeHelper.themes] key holding this skin's palette. */
    val paletteKey: String? get() = "skin_$key"

    companion object {
        fun fromKey(key: String?): AppSkin =
            values().firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: MIDNIGHT
    }
}
