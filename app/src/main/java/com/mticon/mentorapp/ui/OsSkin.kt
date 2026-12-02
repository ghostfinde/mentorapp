package com.mticon.mentorapp.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import com.google.android.material.card.MaterialCardView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.views.AuroraView

/**
 * Mentor OS skin for the screens inherited from the original app.
 *
 * Rather than rewriting ~25 layouts (and risking ids the code depends on),
 * this pass re-skins them at runtime:
 *  - the mentor's backdrop (aurora / stars / gradient / solid) goes behind the screen;
 *  - neutral surfaces, light or dark, become the mentor's card style;
 *  - dark neutral text becomes light text, so white screens read on the dark OS;
 *  - colourful elements (buy/sell, warnings, brand buttons) are left alone;
 *  - charts, web views and anything tagged "os_keep" are never touched.
 * It re-runs (debounced) on layout, so recycler rows and late-bound views are covered.
 */
object OsSkin {

    private const val TAG_KEEP = "os_keep"

    /** Screens that must keep their own look (trading terminals, payment pages). */
    private val SKIP = setOf(
        "com.mticon.mentorapp.TradingActivity",
        "com.mticon.mentorapp.ChartFullscreenActivity",
        "com.mticon.mentorapp.MainActivity",
        "com.mticon.mentorapp.store.PayFastCheckoutActivity",
        "com.mticon.mentorapp.api2trade.ApiTradeExecutionActivity"
    )

    /** Custom drawn views whose internal colours are deliberate. */
    private val KEEP_CLASSES = listOf(
        "AnalysisChartView", "RiskRewardView", "ChartView", "InfographicView", "TradeSimView",
        "ScanRadarView", "ConfidenceGaugeView", "AiPanelBgView", "OrbitView", "AuroraView",
        "PhotoView", "CircleImageView", "EnergyCoreBgView", "HolographicGlowView"
    )

    fun attach(activity: Activity) {
        if (activity.javaClass.name in SKIP) return
        if (activity.javaClass.name.startsWith("com.mticon.mentorapp").not()) return
        val content = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        val screen = content.getChildAt(0) ?: return
        // ScreenKit screens already carry an AuroraView: only (re)skin them.
        val hasAurora = findAurora(content) != null

        if (!hasAurora) {
            content.addView(AuroraView(activity).apply { tag = TAG_KEEP }, 0,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            content.setBackgroundColor(ThemeHelper.colors(activity).background)
        } else {
            findAurora(content)?.readTheme()
        }
        if (content.getTag(R.id.tag_os_skin) == null) {
            content.setTag(R.id.tag_os_skin, true)
            var pending = false
            content.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (pending) return
                    pending = true
                    content.postDelayed({ pending = false; skinTree(activity, screen, isRoot = true) }, 120)
                }
            })
        }
        skinTree(activity, screen, isRoot = true)
    }

    private fun findAurora(v: View): AuroraView? {
        if (v is AuroraView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findAurora(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun lum(c: Int): Double = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0

    private fun sat(c: Int): Float = FloatArray(3).also { Color.colorToHSV(c, it) }[1]

    /** Neutral = grey-ish, so it's a surface or plain text, not a meaningful colour. */
    private fun neutral(c: Int) = sat(c) < 0.22f || lum(c) > 0.93 || lum(c) < 0.10

    private fun isLightSurface(c: Int) = Color.alpha(c) > 160 && lum(c) > 0.70 && neutral(c)
    private fun isDarkSurface(c: Int) = Color.alpha(c) > 160 && lum(c) < 0.22 && neutral(c)

    private fun keep(v: View): Boolean =
        v.tag == TAG_KEEP || v is WebView || KEEP_CLASSES.any { v.javaClass.simpleName == it }

    fun skinTree(activity: Activity, root: View, isRoot: Boolean = false) {
        val c = ThemeHelper.colors(activity)
        val textHi = Color.WHITE
        val textLo = ThemeHelper.adjustColorAlpha(Color.WHITE, 0.66f)
        val layout = ThemeManager.layout(activity)
        val radiusScale = layout.cornerScale

        fun glassFor(v: View, radius: Float): GradientDrawable =
            HomeStyler.surface(activity, (radius / v.resources.displayMetrics.density / radiusScale).coerceAtLeast(10f))

        fun visit(v: View, depth: Int) {
            if (keep(v)) return

            // ── Surfaces ─────────────────────────────────────────────────────
            when (val bg = v.background) {
                is ColorDrawable -> {
                    val col = bg.color
                    if ((isRoot && depth <= 1) && (isLightSurface(col) || isDarkSurface(col))) {
                        v.setBackgroundColor(Color.TRANSPARENT)
                    } else if (isLightSurface(col) && v !is TextView) {
                        v.background = glassFor(v, 0f)
                    } else if (isLightSurface(col) && v is TextView) {
                        v.setBackgroundColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.06f))
                    }
                }
                is GradientDrawable -> {
                    val col = bg.color?.defaultColor
                    val colors = bg.colors
                    val allNeutral = colors?.all { (isLightSurface(it) || isDarkSurface(it)) } ?: false
                    if (isRoot && depth <= 1 && (allNeutral || (col != null && (isLightSurface(col) || isDarkSurface(col))))) {
                        v.setBackgroundColor(Color.TRANSPARENT)
                    } else if (col != null && (isLightSurface(col) || isDarkSurface(col)) && v !is EditText) {
                        v.background = glassFor(v, bg.cornerRadius)
                    } else if (col != null && isLightSurface(col) && v is EditText) {
                        v.background = GradientDrawable().apply {
                            cornerRadius = bg.cornerRadius.coerceAtLeast(10f * v.resources.displayMetrics.density)
                            setColor(ThemeHelper.adjustColorAlpha(Color.BLACK, 0.25f))
                            setStroke((1 * v.resources.displayMetrics.density).toInt(), ThemeHelper.adjustColorAlpha(c.primary, 0.45f))
                        }
                    }
                }
            }
            if (v is CardView) {
                val col = v.cardBackgroundColor.defaultColor
                if (isLightSurface(col) || isDarkSurface(col)) HomeStyler.styleCard(activity, v, v.radius / v.resources.displayMetrics.density / radiusScale)
            }
            if (v is MaterialCardView && isLightSurface(v.strokeColor)) v.strokeColor = ThemeHelper.adjustColorAlpha(Color.WHITE, 0.12f)

            // ── Text ─────────────────────────────────────────────────────────
            if (v is com.google.android.material.chip.Chip && v.getTag(R.id.tag_os_skin) == null) {
                v.setTag(R.id.tag_os_skin, true)
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                v.chipBackgroundColor = ColorStateList(states, intArrayOf(
                    ThemeHelper.adjustColorAlpha(c.primary, 0.45f), ThemeHelper.adjustColorAlpha(Color.WHITE, 0.08f)))
                runCatching {
                    com.google.android.material.chip.ChipDrawable::class.java.getDeclaredMethod("setChipSurfaceColor", ColorStateList::class.java)
                        .apply { isAccessible = true }.invoke(v.chipDrawable, ColorStateList.valueOf(Color.TRANSPARENT))
                }
                v.chipStrokeColor = ColorStateList.valueOf(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.16f))
                v.chipStrokeWidth = v.resources.displayMetrics.density
                v.setTextColor(ColorStateList(states, intArrayOf(Color.WHITE, ThemeHelper.adjustColorAlpha(Color.WHITE, 0.75f))))
                v.checkedIconTint = ColorStateList.valueOf(Color.WHITE)
            }
            if (v is com.google.android.material.bottomnavigation.BottomNavigationView && v.getTag(R.id.tag_os_skin) == null) {
                v.setTag(R.id.tag_os_skin, true)
                HomeStyler.styleDock(activity, v)
                v.background = GradientDrawable().apply { setColor(ThemeHelper.darkenColor(c.cardBackground, 0.9f)) }
            }
            if (v is TextView) {
                val tc = v.currentTextColor
                // Dark "ink" never reads on the dark OS, whatever its tint (navy, slate, charcoal).
                if (lum(tc) < 0.32 && Color.alpha(tc) > 60) {
                    v.setTextColor(textHi)
                } else if (neutral(tc) && lum(tc) < 0.55) {
                    v.setTextColor(textLo)
                }
                val hint = v.currentHintTextColor
                if (neutral(hint) && lum(hint) < 0.6) v.setHintTextColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.4f))
                v.compoundDrawableTintList?.defaultColor?.let { if (neutral(it) && lum(it) < 0.5) v.compoundDrawableTintList = ColorStateList.valueOf(textLo) }
            }
            if (v is ImageView) {
                v.imageTintList?.defaultColor?.let { if (neutral(it) && lum(it) < 0.45) v.imageTintList = ColorStateList.valueOf(textLo) }
            }

            if (v is ViewGroup) for (i in 0 until v.childCount) visit(v.getChildAt(i), depth + 1)
        }
        visit(root, 0)
    }
}
