package com.mticon.mentorapp.utils

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.cardview.widget.CardView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationBarView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.tenant.ThemeManager

/**
 * The style axes a skin bundles: buttons, cards, menu bar, lettering, motion
 * and spacing.
 *
 * Each axis resolves as: the student's own override for that axis, else the
 * active skin's value. The active skin is the mentor's (from TenantConfig)
 * unless the student turned mentor branding off and picked their own.
 */
object UiStyle {

    private const val PREFS = "mentorapp_style"

    // ─── Axes ───────────────────────────────────────────────────────────────

    enum class ButtonShape(val label: String, val cornerDp: Float?) {
        CLASSIC("Classic", null),
        PILL("Pill", 999f),
        NEON("Neon", 14f),
        GLASS("Glass", 16f),
        SHARP("Sharp", 4f);

        /** Null means "leave the button's own background, only recolour it". */
        fun background(context: Context): Drawable? {
            val c = ThemeHelper.colors(context)
            val d = context.resources.displayMetrics.density
            return when (this) {
                CLASSIC -> null
                PILL, SHARP -> GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(c.primary, c.secondary)
                ).apply { cornerRadius = (cornerDp ?: 12f) * d }
                NEON -> GradientDrawable().apply {
                    cornerRadius = (cornerDp ?: 12f) * d
                    setColor(ThemeHelper.adjustColorAlpha(c.primary, 0.10f))
                    setStroke((2 * d).toInt(), c.primary)
                }
                GLASS -> GradientDrawable().apply {
                    cornerRadius = (cornerDp ?: 12f) * d
                    setColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.12f))
                    setStroke((1 * d).toInt(), ThemeHelper.adjustColorAlpha(c.primary, 0.6f))
                }
            }
        }

        fun textColor(context: Context): Int {
            val c = ThemeHelper.colors(context)
            return when (this) {
                NEON -> c.primary
                GLASS -> Color.WHITE
                else -> if (isLight(c.primary)) Color.parseColor("#111111") else Color.WHITE
            }
        }
    }

    enum class SurfaceStyle(val label: String) {
        CLASSIC("Classic"),
        GLASS("Glass"),
        OUTLINE("Outline"),
        ELEVATED("Elevated");

        fun applyTo(context: Context, card: CardView) {
            val c = ThemeHelper.colors(context)
            when (this) {
                CLASSIC -> card.setCardBackgroundColor(c.cardBackground)
                GLASS -> {
                    card.setCardBackgroundColor(ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(c.cardBackground, 0.12f), 0.78f))
                    card.cardElevation = 0f
                }
                OUTLINE -> {
                    card.setCardBackgroundColor(c.cardBackground)
                    card.cardElevation = 0f
                    if (card is com.google.android.material.card.MaterialCardView) {
                        card.strokeColor = ThemeHelper.adjustColorAlpha(c.primary, 0.55f)
                        card.strokeWidth = (1 * context.resources.displayMetrics.density).toInt()
                    }
                }
                ELEVATED -> {
                    card.setCardBackgroundColor(ThemeHelper.lightenColor(c.cardBackground, 0.06f))
                    card.cardElevation = 10f * context.resources.displayMetrics.density
                }
            }
        }
    }

    enum class NavStyle(val label: String, val onColorContent: Boolean) {
        CLASSIC("Classic", false),
        FLOATING("Floating", false),
        GRADIENT("Gradient", true),
        GLASS("Glass", false)
    }

    enum class TypeStyle(val label: String, val family: String?) {
        SYSTEM("System", null),
        ROUNDED("Rounded", "sans-serif-medium"),
        CONDENSED("Condensed", "sans-serif-condensed"),
        SERIF("Serif", "serif"),
        MONO("Mono", "monospace")
    }

    enum class MotionStyle(val label: String) {
        FULL("Full"),
        REDUCED("Reduced")
    }

    enum class UiDensity(val label: String, val scale: Float) {
        COMFORTABLE("Comfortable", 1f),
        COMPACT("Compact", 0.72f)
    }

    // ─── Resolution ─────────────────────────────────────────────────────────

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun activeSkin(context: Context): AppSkin = ThemeManager.activeSkin(context)

    private inline fun <reified E : Enum<E>> axis(context: Context, key: String, fromSkin: (AppSkin) -> E): E {
        val stored = prefs(context).getString(key, null)
        if (stored != null) runCatching { return enumValueOf<E>(stored) }
        return fromSkin(activeSkin(context))
    }

    private fun mentor(context: Context) = ThemeManager.mentorLayout(context)

    fun buttonShape(context: Context) = axis(context, "button") { skin ->
        when (mentor(context)?.corner) {
            "pill" -> ButtonShape.PILL
            "sharp" -> ButtonShape.SHARP
            else -> skin.button
        }
    }

    fun surfaceStyle(context: Context) = axis(context, "surface") { skin ->
        when (mentor(context)?.cardStyle) {
            "glass" -> SurfaceStyle.GLASS
            "solid" -> SurfaceStyle.CLASSIC
            "outline" -> SurfaceStyle.OUTLINE
            "elevated" -> SurfaceStyle.ELEVATED
            else -> skin.surface
        }
    }

    fun navStyle(context: Context) = axis(context, "nav") { skin ->
        when (mentor(context)?.dock) {
            "floating" -> NavStyle.FLOATING
            "classic" -> NavStyle.CLASSIC
            else -> skin.nav
        }
    }

    fun typeStyle(context: Context) = axis(context, "type") { skin ->
        when (mentor(context)?.font) {
            "system" -> TypeStyle.SYSTEM
            "rounded" -> TypeStyle.ROUNDED
            "condensed" -> TypeStyle.CONDENSED
            "serif" -> TypeStyle.SERIF
            "mono" -> TypeStyle.MONO
            else -> skin.type
        }
    }

    fun motionStyle(context: Context) = axis(context, "motion") { skin ->
        when (mentor(context)?.motion) {
            "reduced" -> MotionStyle.REDUCED
            "full" -> MotionStyle.FULL
            else -> skin.motion
        }
    }

    fun density(context: Context) = axis(context, "density") { skin ->
        if (mentor(context)?.homeTemplate == "compact") UiDensity.COMPACT else skin.density
    }

    fun setAxis(context: Context, axis: String, value: Enum<*>) {
        prefs(context).edit().putString(axis, value.name).apply()
        invalidate()
    }

    fun hasOverrides(context: Context): Boolean =
        listOf("button", "surface", "nav", "type", "motion", "density").any { prefs(context).contains(it) }

    fun clearOverrides(context: Context) {
        prefs(context).edit().clear().apply()
        invalidate()
    }

    /** Called whenever the palette or skin changes. Kept for call-site compatibility. */
    fun invalidate() {
        ThemeManager.invalidate()
    }

    // ─── Application ────────────────────────────────────────────────────────

    /** Re-letters every TextView under [root] in the active type style. Idempotent. */
    fun applyTypeface(root: View) {
        val style = typeStyle(root.context)
        walk(root) { v ->
            if (v is TextView) {
                @Suppress("UNCHECKED_CAST")
                val original = v.getTag(R.id.tag_original_typeface) as? Typeface
                    ?: (v.typeface ?: Typeface.DEFAULT).also { v.setTag(R.id.tag_original_typeface, it) }
                val styleBits = original.style
                v.typeface = if (style.family == null) original else Typeface.create(style.family, styleBits)
            }
        }
    }

    /** Compact geometry for the bottom bar under every style. */
    fun applyNavMetrics(bottomNav: BottomNavigationView) {
        bottomNav.labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
        runCatching { bottomNav.isItemActiveIndicatorEnabled = false }
    }

    fun applyNavStyle(context: Context, bottomNav: BottomNavigationView, style: NavStyle) {
        val c = ThemeHelper.colors(context)
        val d = context.resources.displayMetrics.density
        when (style) {
            NavStyle.CLASSIC -> bottomNav.setBackgroundColor(c.cardBackground)
            NavStyle.FLOATING -> {
                bottomNav.background = GradientDrawable().apply {
                    cornerRadius = 22f * d
                    setColor(c.cardBackground)
                    setStroke((1 * d).toInt(), ThemeHelper.adjustColorAlpha(c.primary, 0.35f))
                }
                bottomNav.elevation = 12f * d
                (bottomNav.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                    val m = (12 * d).toInt()
                    lp.setMargins(m, lp.topMargin, m, m)
                    bottomNav.layoutParams = lp
                }
            }
            NavStyle.GRADIENT -> {
                bottomNav.background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(c.secondary, c.primary)
                )
            }
            NavStyle.GLASS -> {
                bottomNav.background = GradientDrawable().apply {
                    setColor(ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(c.cardBackground, 0.1f), 0.85f))
                    setStroke((1 * d).toInt(), ThemeHelper.adjustColorAlpha(Color.WHITE, 0.12f))
                }
            }
        }
        bottomNav.itemRippleColor = ColorStateList.valueOf(ThemeHelper.adjustColorAlpha(c.primary, 0.2f))
    }

    private fun walk(view: View, block: (View) -> Unit) {
        block(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i), block)
    }

    fun isLight(color: Int): Boolean {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return (0.299 * r + 0.587 * g + 0.114 * b) > 0.7
    }
}
