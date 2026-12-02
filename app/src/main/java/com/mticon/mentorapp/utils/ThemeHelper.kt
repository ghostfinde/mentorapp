package com.mticon.mentorapp.utils

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.TextView
import com.mticon.mentorapp.R
import androidx.cardview.widget.CardView
import androidx.constraintlayout.widget.ConstraintLayout
import com.google.android.material.bottomnavigation.BottomNavigationView

data class AppTheme(
    val name: String,
    val primaryColor: String,
    val secondaryColor: String,
    val backgroundColor: String,
    val backgroundGradientStart: String,
    val backgroundGradientEnd: String,
    val cardBackgroundColor: String,
    val textPrimaryColor: String,
    val textSecondaryColor: String,
    val accentColor: String
)

object ThemeHelper {

    /** Default palette key: the Midnight skin. */
    const val DEFAULT_KEY = "skin_midnight"

    private val legacyThemes = mapOf(
        "red" to AppTheme(
            name = "Crimson Fire",
            primaryColor = "#FF0A54",
            secondaryColor = "#FF1744",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#330011",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#2D1B1F",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FFB3C1",
            accentColor = "#FF4D7D"
        ),
        "blue" to AppTheme(
            name = "Ocean Deep",
            primaryColor = "#00B4FF",
            secondaryColor = "#0091FF",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#002B4D",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#1A2A3D",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#7DD3FC",
            accentColor = "#38BDF8"
        ),
        "cyan" to AppTheme(
            name = "Neon Cyan",
            primaryColor = "#00FFFF",
            secondaryColor = "#00E5FF",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#003D4D",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#1A3A42",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#67E8F9",
            accentColor = "#22D3EE"
        ),
        "green" to AppTheme(
            name = "Matrix Code",
            primaryColor = "#00FF41",
            secondaryColor = "#00E676",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#003311",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#1A3D27",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#4ADE80",
            accentColor = "#22C55E"
        ),
        "purple" to AppTheme(
            name = "Royal Purple",
            primaryColor = "#D946EF",
            secondaryColor = "#A855F7",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#2D0A4D",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#2D1B42",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#E9D5FF",
            accentColor = "#F0ABFC"
        ),
        "orange" to AppTheme(
            name = "Sunset Blaze",
            primaryColor = "#FF6A00",
            secondaryColor = "#FF5722",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#4D1F00",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#3D2617",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FDBA74",
            accentColor = "#FB923C"
        ),
        "pink" to AppTheme(
            name = "Hot Pink",
            primaryColor = "#FF0080",
            secondaryColor = "#FF1493",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#4D0026",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#3D1A2D",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#F9A8D4",
            accentColor = "#F472B6"
        ),
        "yellow" to AppTheme(
            name = "Golden Hour",
            primaryColor = "#FFD600",
            secondaryColor = "#FFC400",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#4D3D00",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#3D3317",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FEF08A",
            accentColor = "#FACC15"
        ),
        "lime" to AppTheme(
            name = "Electric Lime",
            primaryColor = "#CCFF00",
            secondaryColor = "#AEEA00",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#334D00",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#2D3D17",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#D9F99D",
            accentColor = "#BEF264"
        ),
        "deepred" to AppTheme(
            name = "Deep Crimson",
            primaryColor = "#EF4444",
            secondaryColor = "#DC2626",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#4D0000",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#3D1717",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FCA5A5",
            accentColor = "#F87171"
        ),
        "teal" to AppTheme(
            name = "Teal Splash",
            primaryColor = "#14B8A6",
            secondaryColor = "#0D9488",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#003D3A",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#1A3A38",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#5EEAD4",
            accentColor = "#2DD4BF"
        ),
        "gold" to AppTheme(
            name = "Golden Palace",
            primaryColor = "#FFD700",
            secondaryColor = "#FFA500",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#4D3300",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#3D2F17",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FDE047",
            accentColor = "#FBBF24"
        ),
        "neongreen" to AppTheme(
            name = "Neon Green",
            primaryColor = "#00FF11",
            secondaryColor = "#00E676",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#002200",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#1A2D17",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#B2FF59",
            accentColor = "#76FF03"
        ),
        "purered" to AppTheme(
            name = "Pure Red",
            primaryColor = "#FF0000",
            secondaryColor = "#D50000",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#330000",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#2D1B1B",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FF8A80",
            accentColor = "#FF1744"
        ),
        "pureblue" to AppTheme(
            name = "Pure Blue",
            primaryColor = "#0000FF",
            secondaryColor = "#0000CC",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#000033",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#1B1B2D",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#82B1FF",
            accentColor = "#2979FF"
        ),
        "indigo" to AppTheme(
            name = "Deep Indigo",
            primaryColor = "#6366F1",
            secondaryColor = "#4F46E5",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#1E1B4B",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#2D2A4D",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#A5B4FC",
            accentColor = "#818CF8"
        ),
        "magenta" to AppTheme(
            name = "Vivid Magenta",
            primaryColor = "#FF00FF",
            secondaryColor = "#C800C8",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#330033",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#2D1B2D",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FF80FF",
            accentColor = "#FF33FF"
        ),
        "coral" to AppTheme(
            name = "Coral Reef",
            primaryColor = "#FF7F50",
            secondaryColor = "#FF6B40",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#4D2600",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#3D2617",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FF9E80",
            accentColor = "#FF8A65"
        ),
        "turquoise" to AppTheme(
            name = "Turquoise Wave",
            primaryColor = "#40E0D0",
            secondaryColor = "#20B2AA",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#003D3D",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#1A3A3A",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#80FFF5",
            accentColor = "#4DD0E1"
        ),
        "amber" to AppTheme(
            name = "Amber Glow",
            primaryColor = "#F59E0B",
            secondaryColor = "#D97706",
            backgroundColor = "#0A0A0A",
            backgroundGradientStart = "#4D2D00",
            backgroundGradientEnd = "#0A0A0A",
            cardBackgroundColor = "#3D2617",
            textPrimaryColor = "#FFFFFF",
            textSecondaryColor = "#FCD34D",
            accentColor = "#FBBF24"
        ),
    )

    /** Every selectable palette: the five skins first, then the classic colours. */
    val themes: Map<String, AppTheme> =
        AppSkin.values().associate { it.paletteKey!! to it.palette } + legacyThemes

    /**
     * Parsed form of the active theme.
     *
     * Every helper below used to call Color.parseColor() on a hex string each
     * time it ran — a single screen doing cards, text and a bottom bar could
     * parse the same six strings dozens of times per frame. The strings never
     * change at runtime, so they are parsed once per theme and reused.
     */
    data class ThemeColors(
        val primary: Int,
        val secondary: Int,
        val background: Int,
        val gradientStart: Int,
        val gradientEnd: Int,
        val cardBackground: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val accent: Int
    )

    private val colorCache = HashMap<String, ThemeColors>()

    @Volatile
    private var activeKey: String? = null

    private fun parse(theme: AppTheme): ThemeColors = ThemeColors(
        primary = Color.parseColor(theme.primaryColor),
        secondary = Color.parseColor(theme.secondaryColor),
        background = Color.parseColor(theme.backgroundColor),
        gradientStart = Color.parseColor(theme.backgroundGradientStart),
        gradientEnd = Color.parseColor(theme.backgroundGradientEnd),
        cardBackground = Color.parseColor(theme.cardBackgroundColor),
        textPrimary = Color.parseColor(theme.textPrimaryColor),
        textSecondary = Color.parseColor(theme.textSecondaryColor),
        accent = Color.parseColor(theme.accentColor)
    )

    /** Resolved colours for the saved theme. Parsed once, then served from memory. */
    fun colors(context: Context): ThemeColors {
        // The mentor's brand wins unless the student turned it off.
        com.mticon.mentorapp.tenant.ThemeManager.paletteFor(context)?.let { (key, theme) ->
            return synchronized(colorCache) { colorCache.getOrPut(key) { parse(theme) } }
        }
        val key = savedKey(context)
        return synchronized(colorCache) {
            colorCache.getOrPut(key) { parse(themes[key] ?: themes[DEFAULT_KEY]!!) }
        }
    }

    /** Drops parsed palettes so the next [colors] call re-resolves. */
    fun clearCache() {
        synchronized(colorCache) { colorCache.clear() }
    }

    private fun savedKey(context: Context): String {
        activeKey?.let { return it }
        val key = context.getSharedPreferences("AppTheme", Context.MODE_PRIVATE)
            .getString("theme_key", null)
            ?: com.mticon.mentorapp.tenant.ThemeManager.activeSkin(context).paletteKey
            ?: DEFAULT_KEY
        return key.also { activeKey = it }
    }

    /** Warm the cache during Application.onCreate so the first screen never parses. */
    fun preload(context: Context) {
        colors(context)
    }

    fun getSavedTheme(context: Context): AppTheme {
        com.mticon.mentorapp.tenant.ThemeManager.paletteFor(context)?.let { return it.second }
        val key = savedKey(context)
        return themes[key] ?: themes[DEFAULT_KEY]!!
    }

    /**
     * The saved palette's key rather than its colours.
     *
     * [AppSkin] needs to compare which palette is active, and comparing
     * [AppTheme] values would make two skins that happen to share a palette
     * indistinguishable. Public because the key is the identity.
     */
    fun savedThemeKey(context: Context): String = savedKey(context)

    fun saveTheme(context: Context, themeKey: String) {
        val prefs = context.getSharedPreferences("AppTheme", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_key", themeKey).apply()
        activeKey = themeKey

        // A colour the student picks themselves overrides the mentor's brand.
        com.mticon.mentorapp.tenant.ThemeManager.setMentorBranding(context, false)

        // Shapes are derived from the palette (fills, strokes, contrast), so a
        // palette change has to drop the style cache or the next button is drawn
        // with the previous theme's accent.
        UiStyle.invalidate()
    }

    /** Stores a palette key without touching the mentor-branding switch (skin picks). */
    fun saveThemeKeyOnly(context: Context, themeKey: String) {
        context.getSharedPreferences("AppTheme", Context.MODE_PRIVATE)
            .edit().putString("theme_key", themeKey).apply()
        activeKey = themeKey
        clearCache()
    }

    /** Forgets the student's own palette so the skin's palette applies again. */
    fun clearSavedThemeKey(context: Context) {
        context.getSharedPreferences("AppTheme", Context.MODE_PRIVATE).edit().remove("theme_key").apply()
        activeKey = null
        clearCache()
    }

    fun applyThemeToActivity(context: Context, rootView: View) {
        val c = colors(context)

        // Apply gradient background
        if (rootView is ConstraintLayout) {
            val gradient = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(c.gradientStart, c.gradientEnd)
            )
            rootView.background = gradient
        }
    }

    /**
     * Colours a content card, and applies the user's chosen surface style.
     *
     * The [UiStyle] hook is here rather than at the call sites because every
     * screen in the app already calls this function. That makes the style
     * system opt-in by construction: a view gets restyled exactly to the extent
     * it already opted into theming, and a view this was never called on cannot
     * be touched. See the rules on [UiStyle].
     *
     * `isPrimary = true` means "this is an accent surface, not content" (an
     * avatar ring, a highlighted tile) and is left on the flat primary fill —
     * running those through a surface treatment would wash out the one thing
     * they exist to emphasise.
     */
    fun applyThemeToCard(context: Context, card: CardView, isPrimary: Boolean = true) {
        val c = colors(context)

        if (isPrimary) {
            card.setCardBackgroundColor(c.primary)
            return
        }

        when (val surface = UiStyle.surfaceStyle(context)) {
            UiStyle.SurfaceStyle.CLASSIC -> card.setCardBackgroundColor(c.cardBackground)
            else -> surface.applyTo(context, card)
        }

        applyDensity(context, card)
    }

    /**
     * Scales a card's margins by the user's spacing choice.
     *
     * ### Why the original margins are remembered
     * The theme is re-applied on every `onResume`. Scaling the *current* margins
     * would compound — a Compact card would shrink by 0.72 on every resume until
     * it had no margins at all. So the layout's own values are stashed in a tag
     * the first time and every scale is computed from those.
     *
     * COMFORTABLE is 1.0 and returns before touching anything, so an install on
     * the default never has its layout params rewritten at all.
     */
    private fun applyDensity(context: Context, card: CardView) {
        val density = UiStyle.density(context)
        val params = card.layoutParams as? ViewGroup.MarginLayoutParams ?: return

        @Suppress("UNCHECKED_CAST")
        val original = card.getTag(R.id.tag_original_margins) as? IntArray
            ?: intArrayOf(
                params.leftMargin, params.topMargin, params.rightMargin, params.bottomMargin
            ).also { card.setTag(R.id.tag_original_margins, it) }

        if (density == UiStyle.UiDensity.COMFORTABLE) {
            // Still restore, so switching back from Compact actually returns the
            // layout to where it started rather than leaving it tightened.
            params.setMargins(original[0], original[1], original[2], original[3])
        } else {
            params.setMargins(
                (original[0] * density.scale).toInt(),
                (original[1] * density.scale).toInt(),
                (original[2] * density.scale).toInt(),
                (original[3] * density.scale).toInt()
            )
        }

        card.layoutParams = params
    }

    /**
     * Applies the user's chosen button shape.
     *
     * CLASSIC returns a null background from [UiStyle.ButtonShape.background],
     * which is read here as "touch nothing but the colour" — so an install that
     * never opens the style picker is pixel-identical to before this existed.
     */
    fun applyThemeToButton(context: Context, button: CardView) {
        val shape = UiStyle.buttonShape(context)
        val background = shape.background(context)

        if (background == null) {
            button.setCardBackgroundColor(colors(context).primary)
            return
        }

        // The CardView becomes a transparent container for the styled drawable.
        // Its own radius has to follow, or a PILL background gets clipped square
        // by the card it sits in.
        button.setCardBackgroundColor(Color.TRANSPARENT)
        shape.cornerDp?.let {
            button.radius = it * context.resources.displayMetrics.density
        }
        if (shape == UiStyle.ButtonShape.NEON || shape == UiStyle.ButtonShape.GLASS) {
            // Outlined styles have no fill to cast a believable shadow.
            button.cardElevation = 0f
        }

        (button.getChildAt(0) ?: button).background = background
    }

    /**
     * The text colour that is readable on a button styled by [applyThemeToButton].
     *
     * Exposed separately because a CardView holds its label in a child TextView
     * the helper cannot reliably find — the call site knows which view it is.
     */
    fun buttonTextColor(context: Context): Int =
        UiStyle.buttonShape(context).textColor(context)

    fun applyThemeToBottomNav(context: Context, navBar: View) {
        navBar.setBackgroundColor(colors(context).cardBackground)
    }

    /**
     * Colours the bottom bar, and applies the user's chosen [UiStyle.NavStyle].
     *
     * Only presentation is touched — background, margins, elevation, tints,
     * label visibility and Material's active indicator. The menu, the item ids
     * and the selection listener are never involved, so navigation behaves
     * identically under every style. CLASSIC takes the early return and is
     * byte-for-byte the original behaviour.
     */
    fun applyThemeToBottomNavigation(context: Context, bottomNav: BottomNavigationView) {
        val c = colors(context)

        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),   // Selected state
            intArrayOf(-android.R.attr.state_checked)   // Unselected state
        )

        val style = UiStyle.navStyle(context)

        // Icons and labels have to read against whatever fill the style puts
        // behind them — on a saturated GRADIENT bar the usual primary-on-surface
        // pair disappears.
        val selected = if (style.onColorContent) Color.WHITE else c.primary
        val unselected = if (style.onColorContent) {
            adjustColorAlpha(Color.WHITE, 0.72f)
        } else {
            c.textSecondary
        }

        bottomNav.itemIconTintList = ColorStateList(states, intArrayOf(selected, unselected))
        bottomNav.itemTextColor = ColorStateList(states, intArrayOf(selected, unselected))
        bottomNav.itemRippleColor = ColorStateList.valueOf(adjustColorAlpha(selected, 0.2f))

        // Compact geometry for EVERY style, Classic included. Material 3's
        // default bar is 80dp tall with a large indicator pill; that is the M3
        // spec and it is simply too heavy here.
        UiStyle.applyNavMetrics(bottomNav)

        if (style == UiStyle.NavStyle.CLASSIC) {
            bottomNav.setBackgroundColor(c.cardBackground)
            // M3 enables the indicator by default. On the stock bar it adds
            // visual weight without saying anything the tint does not already.
            runCatching { bottomNav.isItemActiveIndicatorEnabled = false }
            return
        }

        UiStyle.applyNavStyle(context, bottomNav, style)
    }

    // Apply gradient background to bottom navigation
    fun applyGradientToBottomNav(context: Context, navBar: View) {
        val c = colors(context)
        val gradient = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(c.cardBackground, adjustColorAlpha(c.primary, 0.1f))
        )
        navBar.background = gradient
    }

    fun getThemeColor(context: Context, colorType: String): Int {
        val c = colors(context)
        return when (colorType) {
            "primary" -> c.primary
            "secondary" -> c.secondary
            "accent" -> c.accent
            "text_primary" -> c.textPrimary
            "text_secondary" -> c.textSecondary
            "card_background" -> c.cardBackground
            "background" -> c.background
            else -> c.primary
        }
    }

    fun applyThemeToText(context: Context, textView: TextView, isSecondary: Boolean = false) {
        val c = colors(context)
        textView.setTextColor(if (isSecondary) c.textSecondary else c.textPrimary)
    }

    // Apply gradient glow border to card with animation
    fun applyGlowBorderToCard(context: Context, outerCard: CardView, useGradient: Boolean = false) {
        val c = colors(context)

        if (useGradient) {
            // Create animated gradient glow effect
            val primaryColor = c.primary
            val accentColor = c.accent
            val secondaryColor = c.secondary

            // Start with primary color
            outerCard.setCardBackgroundColor(primaryColor)

            // Create gradient color animation cycling through theme colors
            val colorAnimator = ValueAnimator.ofArgb(
                primaryColor,
                adjustColorBrightness(primaryColor, 1.3f),
                accentColor,
                adjustColorBrightness(accentColor, 1.2f),
                secondaryColor,
                adjustColorBrightness(secondaryColor, 1.3f),
                primaryColor
            )

            colorAnimator.addUpdateListener { animator ->
                outerCard.setCardBackgroundColor(animator.animatedValue as Int)
            }

            colorAnimator.duration = 4000
            colorAnimator.interpolator = AccelerateDecelerateInterpolator()
            colorAnimator.repeatCount = ValueAnimator.INFINITE
            colorAnimator.repeatMode = ValueAnimator.RESTART
            colorAnimator.start()
        } else {
            // Solid color border
            outerCard.setCardBackgroundColor(c.primary)
        }
    }

    // Helper function to adjust color brightness
    fun adjustColorBrightness(color: Int, factor: Float): Int {
        val r = ((Color.red(color) * factor).coerceAtMost(255f)).toInt()
        val g = ((Color.green(color) * factor).coerceAtMost(255f)).toInt()
        val b = ((Color.blue(color) * factor).coerceAtMost(255f)).toInt()
        return Color.rgb(r, g, b)
    }

    // Helper function to adjust color alpha
    fun adjustColorAlpha(color: Int, alpha: Float): Int {
        val alphaInt = (alpha * 255).toInt().coerceIn(0, 255)
        return Color.argb(
            alphaInt,
            Color.red(color),
            Color.green(color),
            Color.blue(color)
        )
    }

    // Create gradient drawable for static display
    fun createGradientDrawable(context: Context): GradientDrawable {
        val c = colors(context)
        val gradient = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                c.primary,
                c.accent,
                c.secondary
            )
        )
        gradient.cornerRadius = 16f
        return gradient
    }

    // Create header card gradient background with theme colors
    fun createHeaderCardGradient(context: Context): GradientDrawable {
        val c = colors(context)
        val gradient = GradientDrawable(
            GradientDrawable.Orientation.BL_TR,
            intArrayOf(
                c.primary,
                c.secondary,
                adjustColorBrightness(c.accent, 0.8f)
            )
        )
        gradient.cornerRadius = 20f
        return gradient
    }

    // Create text overlay gradient - ONLY dark at bottom for text, crystal clear picture above
    fun createTextOverlayGradient(context: Context): GradientDrawable {
        val c = colors(context)
        val baseColor = c.cardBackground

        val gradient = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(
                adjustColorAlpha(darkenColor(baseColor, 0.15f), 1.0f), // Dark at very bottom - 100% opacity
                adjustColorAlpha(darkenColor(baseColor, 0.25f), 0.92f), // Very dark - 92% opacity (for text)
                adjustColorAlpha(baseColor, 0.70f),                     // Medium dark - 70% opacity (at product name)
                adjustColorAlpha(baseColor, 0.35f),                     // Getting lighter - 35% opacity
                adjustColorAlpha(baseColor, 0.12f),                     // Almost clear - 12% opacity
                Color.TRANSPARENT,                                       // Fully transparent (starts around 35%)
                Color.TRANSPARENT,                                       // Fully transparent
                Color.TRANSPARENT,                                       // Fully transparent
                Color.TRANSPARENT,                                       // Fully transparent
                Color.TRANSPARENT,                                       // Fully transparent
                Color.TRANSPARENT,                                       // Fully transparent
                Color.TRANSPARENT,                                       // Fully transparent
                Color.TRANSPARENT,                                       // Fully transparent
                Color.TRANSPARENT                                        // Fully transparent (rest of image)
            )
        )
        gradient.cornerRadius = 20f
        return gradient
    }

    // Create side edge vignette overlay for more dramatic effect
    fun createVignetteOverlay(context: Context): GradientDrawable {
        val c = colors(context)
        val baseColor = c.cardBackground

        // This creates a gradient from center (transparent) to edges (dark)
        val gradient = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.TRANSPARENT,                                      // Center - fully transparent
                Color.TRANSPARENT,                                      // Center area
                adjustColorAlpha(baseColor, 0.15f),                    // Starting to darken
                adjustColorAlpha(darkenColor(baseColor, 0.6f), 0.40f) // Edges darker - 40% opacity
            )
        )
        gradient.cornerRadius = 20f
        return gradient
    }

    // Create a lighter version for better card visibility
    fun createCardVisibilityGradient(context: Context): GradientDrawable {
        val c = colors(context)
        val primaryColor = c.primary
        val cardColor = c.cardBackground

        val gradient = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                adjustColorAlpha(primaryColor, 0.15f),     // Subtle primary at top
                adjustColorAlpha(cardColor, 0.8f),          // Card color in middle
                adjustColorAlpha(darkenColor(cardColor, 0.4f), 0.9f) // Darker at bottom
            )
        )
        gradient.cornerRadius = 20f
        return gradient
    }

    // Darken a color by a factor (0.0 = black, 1.0 = original)
    fun darkenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    // Lighten a color by a factor
    fun lightenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    // Apply theme with better card visibility
    fun applyThemeToHeaderCard(context: Context, card: CardView) {
        card.background = createCardVisibilityGradient(context)
    }
}