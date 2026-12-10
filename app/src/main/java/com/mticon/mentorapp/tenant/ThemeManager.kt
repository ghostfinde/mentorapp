package com.mticon.mentorapp.tenant

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.utils.AppSkin
import com.mticon.mentorapp.utils.AppTheme
import com.mticon.mentorapp.utils.ThemeHelper

/**
 * Applies the mentor's brand — skin, colours, logo and app name — at runtime.
 *
 * Three layers:
 *  1. [paletteFor] feeds [ThemeHelper.colors], which every themed screen reads.
 *  2. An [Application.ActivityLifecycleCallbacks] pass over each screen's view
 *     tree remaps the legacy hard-coded brand colours (cyan accents, navy
 *     backgrounds) to the mentor's colours, and swaps tagged logos / app-name
 *     text. Trading semantics (buy green, sell red, warnings) are never touched.
 *  3. Helpers ([appName], [loadLogo]) for code that builds UI by hand.
 */
object ThemeManager {

    private const val PREFS = "mentorapp_theme"
    private const val KEY_MENTOR_BRANDING = "mentor_branding"
    private const val KEY_USER_SKIN = "user_skin"

    /** Tag values that mark views ThemeManager should brand. */
    const val TAG_LOGO = "brand_logo"
    const val TAG_APP_NAME = "brand_name"

    @Volatile
    private var generation = 0

    fun invalidate() {
        generation++
        ThemeHelper.clearCache()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ─── Skin & palette resolution ──────────────────────────────────────────

    fun mentorBranding(context: Context): Boolean = prefs(context).getBoolean(KEY_MENTOR_BRANDING, true)

    fun setMentorBranding(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_MENTOR_BRANDING, on).apply()
        invalidate()
    }

    fun setUserSkin(context: Context, skin: AppSkin) {
        prefs(context).edit()
            .putString(KEY_USER_SKIN, skin.key)
            .putBoolean(KEY_MENTOR_BRANDING, false)
            .apply()
        invalidate()
    }

    private fun tenant(context: Context): TenantConfig? = TenantRepository.current(context)

    /** The mentor's layout choices, or null when the student turned mentor branding off. */
    fun mentorLayout(context: Context): TenantConfig.Layout? {
        val t = tenant(context) ?: return null
        return if (mentorBranding(context)) t.layout else null
    }

    /** Layout to render with: the mentor's when branding is on, otherwise defaults. */
    fun layout(context: Context): TenantConfig.Layout = mentorLayout(context) ?: TenantConfig.Layout()

    fun activeSkin(context: Context): AppSkin {
        val t = tenant(context)
        if (mentorBranding(context) && t != null) return AppSkin.fromKey(t.skin)
        val user = prefs(context).getString(KEY_USER_SKIN, null)
        return when {
            user != null -> AppSkin.fromKey(user)
            t != null -> AppSkin.fromKey(t.skin)
            else -> AppSkin.MIDNIGHT
        }
    }

    /**
     * The palette the app should paint with, and a cache key that changes
     * whenever the palette does. Null when the student's own colour choice
     * (Profile colour grid) should win.
     */
    fun paletteFor(context: Context): Pair<String, AppTheme>? {
        val t = tenant(context)
        if (!mentorBranding(context) || t == null) return null
        val skin = AppSkin.fromKey(t.skin)
        val design = t.layout.design
        val smart = design == HomeDesign.SMART
        val base = if (smart) smartPalette else skin.palette
        val accent = t.accentColor
        val bg = t.backgroundColor?.let {
            if (smart) {
                val tint = ColorUtils.blendARGB(Color.parseColor(base.backgroundColor), Color.parseColor(it), 0.22f)
                String.format("#%06X", tint and 0xFFFFFF)
            } else it
        }
        val theme = base.copy(
            name = t.appName,
            primaryColor = accent ?: base.primaryColor,
            accentColor = accent ?: base.accentColor,
            secondaryColor = accent?.let { darken(it, 0.82f) } ?: base.secondaryColor,
            backgroundColor = bg ?: base.backgroundColor,
            backgroundGradientEnd = bg ?: base.backgroundGradientEnd,
            backgroundGradientStart = bg?.let { lighten(it, 0.10f) } ?: base.backgroundGradientStart,
            cardBackgroundColor = bg?.let { lighten(it, 0.07f) } ?: base.cardBackgroundColor
        )
        return "tenant:${t.mentorId}:${skin.key}:${design?.key}:$accent:$bg" to theme
    }

    private val smartPalette = AppTheme(
        name = "Smart",
        primaryColor = "#AC373D",
        secondaryColor = "#802F32",
        backgroundColor = "#000000",
        backgroundGradientStart = "#000000",
        backgroundGradientEnd = "#000000",
        cardBackgroundColor = "#232322",
        textPrimaryColor = "#F5F2EE",
        textSecondaryColor = "#C5BFB7",
        accentColor = "#AC373D"
    )

    private fun darken(hex: String, f: Float): String =
        String.format("#%06X", 0xFFFFFF and ThemeHelper.darkenColor(Color.parseColor(hex), f))

    private fun lighten(hex: String, f: Float): String =
        String.format("#%06X", 0xFFFFFF and ThemeHelper.lightenColor(Color.parseColor(hex), f))

    // ─── Brand assets ───────────────────────────────────────────────────────

    fun appName(context: Context): String =
        tenant(context)?.appName ?: context.getString(R.string.app_name)

    fun scannerName(context: Context): String =
        tenant(context)?.scannerName ?: "AI Chart Scanner"

    fun disclaimer(context: Context): String =
        tenant(context)?.disclaimer ?: TenantConfig.DEFAULT_DISCLAIMER

    /** Loads the mentor's logo into [view], falling back to the bundled logo. */
    fun loadLogo(view: ImageView, fallback: Int = R.drawable.app_logo) {
        val url = ApiConfig.uploadUrl(tenant(view.context)?.logoUrl)
        if (url == null) {
            view.setImageResource(fallback)
            return
        }
        runCatching {
            Glide.with(view).load(url).placeholder(fallback).error(fallback).into(view)
        }.onFailure { view.setImageResource(fallback) }
    }

    // ─── Per-screen application ─────────────────────────────────────────────

    /** Registered once from MentorApp.onCreate. */
    fun register(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = apply(activity)
            override fun onActivityResumed(activity: Activity) = apply(activity)
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /** Brands one screen. Cheap to call repeatedly: it skips work it already did. */
    fun apply(activity: Activity) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val stamp = root.getTag(R.id.tag_theme_generation) as? Int
        if (stamp == generation) return
        root.setTag(R.id.tag_theme_generation, generation)

        val c = ThemeHelper.colors(activity)
        runCatching {
            activity.window.statusBarColor = c.background
            activity.window.navigationBarColor = c.background
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .isAppearanceLightStatusBars = false
        }
        brandTree(activity, root)
        // Mentor OS look for the screens inherited from the original app.
        runCatching { com.mticon.mentorapp.ui.OsSkin.attach(activity) }
    }

    /** Brands a view tree built outside an activity's content (dialogs, overlays). */
    fun brandTree(context: Context, root: View) {
        val c = ThemeHelper.colors(context)
        val map = ColorMap(c.primary, c.background, c.cardBackground)
        walk(root) { v -> brandView(v, map) }
    }

    private class ColorMap(val primary: Int, val background: Int, val card: Int)

    // Legacy brand colours baked into the original layouts (RGB only; alpha is kept).
    private val LEGACY_ACCENT = setOf(
        0x00E5FF, 0x00F0FF, 0x00E5D4, 0x1DCAC3, 0x00B8AA, 0x26C6DA, 0x00BCD4,
        0x667EEA, 0x3D5AFE, 0x00FFFF, 0x18FFFF
    )
    private val LEGACY_BACKGROUND = setOf(
        0x0A0E14, 0x0A1218, 0x0A0E27, 0x0D1020, 0x080810, 0x0D0D1A, 0x0F1419, 0x05070D
    )
    private val LEGACY_CARD = setOf(0x141A22, 0x162330, 0x121A24, 0x10193D, 0x1A1F2E)

    private fun remap(color: Int, map: ColorMap): Int? {
        val rgb = color and 0xFFFFFF
        val alpha = Color.alpha(color)
        val target = when (rgb) {
            in LEGACY_ACCENT -> map.primary
            in LEGACY_BACKGROUND -> map.background
            in LEGACY_CARD -> map.card
            else -> return null
        }
        return (target and 0xFFFFFF) or (alpha shl 24)
    }

    private fun remapList(list: ColorStateList?, map: ColorMap): ColorStateList? {
        if (list == null || list.isStateful) return null
        return remap(list.defaultColor, map)?.let { ColorStateList.valueOf(it) }
    }

    private fun brandView(v: View, map: ColorMap) {
        when (v.tag) {
            TAG_LOGO -> (v as? ImageView)?.let { loadLogo(it) }
            TAG_APP_NAME -> (v as? TextView)?.text = appName(v.context)
        }

        // Background fill
        when (val bg = v.background) {
            is ColorDrawable -> remap(bg.color, map)?.let { v.setBackgroundColor(it) }
            is GradientDrawable -> {
                val colors = bg.colors
                if (colors != null && colors.size > 1) {
                    val mapped = colors.map { remap(it, map) }
                    if (mapped.any { it != null }) {
                        val m = bg.mutate() as GradientDrawable
                        m.colors = colors.mapIndexed { i, old -> mapped[i] ?: old }.toIntArray()
                    }
                } else {
                    bg.color?.let { csl ->
                        remapList(csl, map)?.let { (bg.mutate() as GradientDrawable).color = it }
                    }
                }
            }
        }
        remapList(v.backgroundTintList, map)?.let { v.backgroundTintList = it }

        when (v) {
            is MaterialCardView -> {
                remapList(v.cardBackgroundColor, map)?.let { v.setCardBackgroundColor(it) }
                remap(v.strokeColor, map)?.let { v.strokeColor = it }
            }
            is CardView -> remapList(v.cardBackgroundColor, map)?.let { v.setCardBackgroundColor(it) }
        }
        if (v is TextView) {
            remapList(v.textColors, map)?.let { v.setTextColor(it) }
            remapList(v.hintTextColors, map)?.let { v.setHintTextColor(it) }
            v.compoundDrawableTintList?.let { remapList(it, map) }?.let { v.compoundDrawableTintList = it }
        }
        if (v is ImageView) remapList(v.imageTintList, map)?.let { v.imageTintList = it }
        if (v is ProgressBar) {
            remapList(v.progressTintList, map)?.let { v.progressTintList = it }
            remapList(v.indeterminateTintList, map)?.let { v.indeterminateTintList = it }
        }
    }

    private fun walk(view: View, block: (View) -> Unit) {
        block(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i), block)
    }
}
