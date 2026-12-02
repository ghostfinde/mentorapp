package com.mticon.mentorapp.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.card.MaterialCardView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.views.AuroraView
import com.mticon.mentorapp.views.OrbitView

/**
 * Paints the Mentor OS home screen from the active skin: glass panels with a
 * hairline glow, gradient icon "chips" for each tool, the channel core and
 * the floating dock. Idempotent; called from MainActivity.applyTheme().
 */
object HomeStyler {

    private fun Activity.dp(v: Float) = v * resources.displayMetrics.density

    fun glass(activity: Activity, radiusDp: Float, strokeAlpha: Float = 0.14f, fillAlpha: Float = 0.07f): GradientDrawable {
        val c = ThemeHelper.colors(activity)
        return GradientDrawable().apply {
            cornerRadius = activity.dp(radiusDp)
            setColor(ThemeHelper.adjustColorAlpha(Color.WHITE, fillAlpha))
            setStroke(activity.dp(1f).toInt(), ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(c.primary, 0.3f), strokeAlpha))
        }
    }

    /** A rounded-square gradient behind a line icon. */
    private fun chip(activity: Activity, from: Int, to: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(from, to)).apply {
            cornerRadius = activity.dp(14f)
        }

    fun apply(activity: Activity, nav: BottomNavigationView?) {
        val c = ThemeHelper.colors(activity)
        val primary = c.primary
        val accent = c.accent
        val secondary = c.secondary
        val textSecondary = ThemeHelper.adjustColorAlpha(Color.WHITE, 0.62f)

        activity.findViewById<View>(R.id.main)?.setBackgroundColor(c.background)
        activity.findViewById<AuroraView>(R.id.home_aurora)?.readTheme()

        // ── Channel core ────────────────────────────────────────────────────
        activity.findViewById<CardView>(R.id.header_card)?.let { card ->
            card.setCardBackgroundColor(Color.TRANSPARENT)
            card.cardElevation = 0f
            activity.findViewById<View>(R.id.header_background)?.background =
                GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(
                        ThemeHelper.adjustColorAlpha(primary, 0.34f),
                        ThemeHelper.adjustColorAlpha(c.cardBackground, 0.92f),
                        ThemeHelper.adjustColorAlpha(accent, 0.18f)
                    )
                ).apply {
                    cornerRadius = card.radius
                    setStroke(activity.dp(1f).toInt(), ThemeHelper.adjustColorAlpha(primary, 0.45f))
                }
            activity.findViewById<View>(R.id.text_overlay_gradient)?.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.TRANSPARENT, ThemeHelper.adjustColorAlpha(c.background, 0.55f))
            ).apply { cornerRadius = card.radius }
            activity.findViewById<View>(R.id.vignette_overlay)?.background = null
            activity.findViewById<View>(R.id.hero_backdrop)?.background = null
        }
        activity.findViewById<TextView>(R.id.hero_live_pill)?.setTextColor(ThemeHelper.lightenColor(primary, 0.35f))
        activity.findViewById<TextView>(R.id.product_name_header)?.setTextColor(Color.WHITE)
        activity.findViewById<TextView>(R.id.hero_powered_by)?.setTextColor(textSecondary)
        activity.findViewById<View>(R.id.status_strip)?.background = glass(activity, 16f, 0.18f, 0.06f)
        activity.findViewById<TextView>(R.id.status_text)?.setTextColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.85f))

        // Secondary engine controls are glass; START is coloured by MainActivity.updateServiceStatus.
        listOf(R.id.symbols_button, R.id.signals_button).forEach { id ->
            activity.findViewById<CardView>(id)?.setCardBackgroundColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.10f))
        }

        // ── Tools grid ──────────────────────────────────────────────────────
        val tileGlass = ThemeHelper.adjustColorAlpha(Color.WHITE, 0.06f)
        val tileStroke = ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(primary, 0.3f), 0.18f)
        listOf(R.id.cardAiChartScan, R.id.cardAiAlgoBot, R.id.cardPairAnalysis, R.id.cardLearnForex, R.id.cardCommunity)
            .forEach { id ->
                activity.findViewById<MaterialCardView>(id)?.apply {
                    setCardBackgroundColor(tileGlass)
                    strokeColor = tileStroke
                    strokeWidth = activity.dp(1f).toInt()
                    cardElevation = 0f
                }
            }
        listOf(R.id.mentor_messages_card, R.id.ea_selection_card, R.id.add_robot_button).forEach { id ->
            activity.findViewById<CardView>(id)?.apply {
                setCardBackgroundColor(tileGlass)
                cardElevation = 0f
            }
        }

        // Each tool gets its own gradient so the grid reads at a glance.
        val chips = mapOf(
            R.id.iconScanner to (primary to accent),
            R.id.iconBot to (accent to secondary),
            R.id.iconPairAnalysis to (secondary to primary),
            R.id.iconAcademy to (ThemeHelper.lightenColor(primary, 0.25f) to ThemeHelper.darkenColor(accent, 0.8f)),
            R.id.iconInbox to (primary to secondary),
            R.id.iconCommunity to (accent to primary),
            R.id.iconAddLicence to (secondary to accent)
        )
        chips.forEach { (id, pair) ->
            activity.findViewById<ImageView>(id)?.apply {
                background = chip(activity, pair.first, pair.second)
                imageTintList = ColorStateList.valueOf(Color.WHITE)
            }
        }
        listOf(R.id.tvScannerTag, R.id.tvAlgoBotStatus).forEach { id ->
            activity.findViewById<TextView>(id)?.setTextColor(ThemeHelper.lightenColor(primary, 0.3f))
        }
        activity.findViewById<TextView>(R.id.tools_title)?.setTextColor(textSecondary)

        // ── Dock ────────────────────────────────────────────────────────────
        nav?.let { styleDock(activity, it) }

        applyLayout(activity)
    }

    /** Card fill + outline for the mentor's chosen card style. */
    fun surface(activity: Activity, radiusDp: Float): GradientDrawable {
        val c = ThemeHelper.colors(activity)
        val l = com.mticon.mentorapp.tenant.ThemeManager.layout(activity)
        val r = radiusDp * l.cornerScale
        return when (l.cardStyle) {
            "solid" -> GradientDrawable().apply { cornerRadius = activity.dp(r); setColor(c.cardBackground) }
            "outline" -> GradientDrawable().apply {
                cornerRadius = activity.dp(r)
                setColor(Color.TRANSPARENT)
                setStroke(activity.dp(1.2f).toInt(), ThemeHelper.adjustColorAlpha(c.primary, 0.55f))
            }
            "elevated" -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(ThemeHelper.lightenColor(c.cardBackground, 0.10f), c.cardBackground)).apply { cornerRadius = activity.dp(r) }
            else -> glass(activity, r)
        }
    }

    /** Applies the mentor's card style using CardView's own properties (MaterialCardView ignores backgrounds). */
    fun styleCard(activity: Activity, card: CardView, radiusDp: Float) {
        val c = ThemeHelper.colors(activity)
        val l = com.mticon.mentorapp.tenant.ThemeManager.layout(activity)
        card.radius = activity.dp(radiusDp * l.cornerScale)
        val stroke = activity.dp(1f).toInt()
        when (l.cardStyle) {
            "solid" -> { card.setCardBackgroundColor(c.cardBackground); card.cardElevation = 0f; (card as? MaterialCardView)?.strokeWidth = 0 }
            "outline" -> {
                // Plain CardView can't draw a stroke, so it keeps a faint fill to stay visible.
                card.setCardBackgroundColor(if (card is MaterialCardView) Color.TRANSPARENT else ThemeHelper.adjustColorAlpha(Color.WHITE, 0.05f))
                card.cardElevation = 0f
                (card as? MaterialCardView)?.apply { strokeColor = ThemeHelper.adjustColorAlpha(c.primary, 0.55f); strokeWidth = stroke }
            }
            "elevated" -> {
                card.setCardBackgroundColor(ThemeHelper.lightenColor(c.cardBackground, 0.08f)); card.cardElevation = activity.dp(8f)
                (card as? MaterialCardView)?.strokeWidth = 0
            }
            else -> {
                card.setCardBackgroundColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.06f)); card.cardElevation = 0f
                (card as? MaterialCardView)?.apply {
                    strokeColor = ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(c.primary, 0.3f), 0.18f); strokeWidth = stroke
                }
            }
        }
    }

    private val TOOL_CARDS = linkedMapOf(
        "scanner" to R.id.cardAiChartScan,
        "bot" to R.id.cardAiAlgoBot,
        "pulse" to R.id.cardPairAnalysis,
        "academy" to R.id.cardLearnForex
    )

    /**
     * Template, tool order and labels, card style, corners, icon style, dock —
     * everything the mentor sets under "Layout & style" in the portal.
     */
    fun applyLayout(activity: Activity) {
        val l = com.mticon.mentorapp.tenant.ThemeManager.layout(activity)
        val c = ThemeHelper.colors(activity)
        val k = l.cornerScale

        // Tool order across the two grid rows.
        val row1 = activity.findViewById<android.widget.LinearLayout>(R.id.tools_row_1)
        val row2 = activity.findViewById<android.widget.LinearLayout>(R.id.tools_row_2)
        if (row1 != null && row2 != null) {
            val cards = l.toolsOrder.mapNotNull { key -> TOOL_CARDS[key]?.let { activity.findViewById<MaterialCardView>(it) } }
            cards.forEach { (it.parent as? android.view.ViewGroup)?.removeView(it) }
            val compact = l.homeTemplate == "compact"
            listOf(row1, row2).forEach { it.orientation = if (compact) android.widget.LinearLayout.VERTICAL else android.widget.LinearLayout.HORIZONTAL }
            cards.forEachIndexed { i, card ->
                val lp = if (compact) {
                    android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                } else {
                    android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val m = activity.dp(4f).toInt()
                lp.setMargins(m, m, m, m)
                (if (i < 2) row1 else row2).addView(card, lp)
                (card.getChildAt(0) as? android.widget.LinearLayout)?.minimumHeight = if (compact) 0 else activity.dp(150f).toInt()
            }
        }

        // Focus template: tools first, channel card after them.
        val column = activity.findViewById<android.widget.LinearLayout>(R.id.home_column)
        val toolsTitle = activity.findViewById<View>(R.id.tools_title)
        if (column != null && toolsTitle != null && row1 != null && row2 != null) {
            val brandIndex = column.indexOfChild(activity.findViewById(R.id.mentor_brand_bar))
            val header = activity.findViewById<View>(R.id.no_license_container)
            listOf(toolsTitle, row1, row2).forEach { column.removeView(it) }
            val insertAt = if (l.homeTemplate == "focus") brandIndex + 1
            else column.indexOfChild(activity.findViewById(R.id.panelHomeStats)).takeIf { it >= 0 }?.plus(1)
                ?: (column.indexOfChild(header) + 1)
            column.addView(toolsTitle, insertAt)
            column.addView(row1, insertAt + 1)
            column.addView(row2, insertAt + 2)
        }

        // Labels
        fun label(id: Int, value: String?) { if (value != null) activity.findViewById<TextView>(id)?.text = value }
        label(R.id.tvScannerCardTitle, l.title("scanner"))
        label(R.id.tvScannerSub, l.subtitle("scanner"))
        label(R.id.tvBotTitle, l.title("bot"))
        label(R.id.tvBotSub, l.subtitle("bot"))
        label(R.id.tvPulseTitle, l.title("pulse"))
        label(R.id.tvPulseSub, l.subtitle("pulse"))
        label(R.id.tvAcademyTitle, l.title("academy"))
        activity.findViewById<TextView>(R.id.hero_live_pill)?.text = l.heroLabel.uppercase()

        // Card style + corners
        TOOL_CARDS.values.forEach { id -> activity.findViewById<CardView>(id)?.let { styleCard(activity, it, 22f) } }
        listOf(R.id.mentor_messages_card, R.id.ea_selection_card, R.id.add_robot_button, R.id.cardCommunity)
            .forEach { id -> activity.findViewById<CardView>(id)?.let { styleCard(activity, it, 20f) } }
        activity.findViewById<CardView>(R.id.header_card)?.radius = activity.dp(26f * k)
        listOf(R.id.start_button, R.id.symbols_button, R.id.signals_button, R.id.add_robot_button_centered).forEach { id ->
            activity.findViewById<CardView>(id)?.radius = activity.dp(28f * k)
        }

        // Icon style
        val iconIds = listOf(R.id.iconScanner, R.id.iconBot, R.id.iconPairAnalysis, R.id.iconAcademy,
            R.id.iconInbox, R.id.iconCommunity, R.id.iconAddLicence)
        when (l.iconStyle) {
            "solid" -> iconIds.forEach { id ->
                activity.findViewById<ImageView>(id)?.apply {
                    background = GradientDrawable().apply { cornerRadius = activity.dp(14f * k); setColor(c.primary) }
                    imageTintList = ColorStateList.valueOf(Color.WHITE)
                }
            }
            "outline" -> iconIds.forEach { id ->
                activity.findViewById<ImageView>(id)?.apply {
                    background = GradientDrawable().apply {
                        cornerRadius = activity.dp(14f * k)
                        setColor(Color.TRANSPARENT)
                        setStroke(activity.dp(1.4f).toInt(), ThemeHelper.adjustColorAlpha(c.primary, 0.8f))
                    }
                    imageTintList = ColorStateList.valueOf(ThemeHelper.lightenColor(c.primary, 0.25f))
                }
            }
            else -> iconIds.forEach { id ->
                (activity.findViewById<ImageView>(id)?.background as? GradientDrawable)?.cornerRadius = activity.dp(14f * k)
            }
        }

        // Dock
        activity.findViewById<BottomNavigationView>(R.id.bottom_navigation)?.let { nav ->
            val lp = nav.layoutParams as? android.view.ViewGroup.MarginLayoutParams
            if (l.dock == "classic") {
                lp?.setMargins(0, 0, 0, 0)
                nav.background = GradientDrawable().apply { setColor(ThemeHelper.darkenColor(c.cardBackground, 0.9f)) }
            } else {
                val m = activity.dp(16f).toInt()
                lp?.setMargins(m, 0, m, activity.dp(12f).toInt())
                (nav.background as? GradientDrawable)?.cornerRadius = activity.dp(26f * k)
            }
            lp?.let { nav.layoutParams = it }
        }
    }

    fun styleDock(activity: Activity, nav: BottomNavigationView) {
        val c = ThemeHelper.colors(activity)
        nav.background = GradientDrawable().apply {
            cornerRadius = activity.dp(26f)
            setColor(ThemeHelper.adjustColorAlpha(ThemeHelper.darkenColor(c.cardBackground, 0.9f), 0.94f))
            setStroke(activity.dp(1f).toInt(), ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(c.primary, 0.3f), 0.25f))
        }
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val tint = ColorStateList(states, intArrayOf(ThemeHelper.lightenColor(c.primary, 0.15f), ThemeHelper.adjustColorAlpha(Color.WHITE, 0.55f)))
        nav.itemIconTintList = tint
        nav.itemTextColor = tint
        nav.itemRippleColor = ColorStateList.valueOf(ThemeHelper.adjustColorAlpha(c.primary, 0.18f))
        runCatching {
            nav.isItemActiveIndicatorEnabled = true
            nav.itemActiveIndicatorColor = ColorStateList.valueOf(ThemeHelper.adjustColorAlpha(c.primary, 0.18f))
        }
        nav.elevation = activity.dp(12f)
        nav.removeBadge(R.id.nav_help)
    }

    /** Engine on/off: the orbit speeds up and the power pill changes icon. */
    fun engine(activity: Activity, running: Boolean) {
        activity.findViewById<OrbitView>(R.id.hero_orbit)?.active = running
        activity.findViewById<ImageView>(R.id.btnStartIcon)?.setImageResource(
            if (running) R.drawable.ic_os_pause else R.drawable.ic_os_power
        )
    }
}
