package com.mticon.mentorapp.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import com.bumptech.glide.Glide
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.card.MaterialCardView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.tenant.HomeDesign
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.UiStyle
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

    internal fun designSurface(activity: Activity, radius: Float, accentStrength: Float = 0.14f): GradientDrawable {
        val c = ThemeHelper.colors(activity)
        val radiusScale = ThemeManager.layout(activity).cornerScale
        return GradientDrawable().apply {
            cornerRadius = activity.dp(radius * radiusScale)
            setColor(ColorUtils.blendARGB(0xFF101A25.toInt(), c.primary, accentStrength))
            setStroke(activity.dp(1f).toInt(), ThemeHelper.adjustColorAlpha(c.primary, 0.32f))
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
        val layout = ThemeManager.layout(activity)
        val showChannelArtwork = layout.design == null || layout.design == HomeDesign.WELCOME
        styleChannelPresentation(activity, layout.design)
        val backgroundUrl = ApiConfig.uploadUrl(layout.backgroundImageUrl)
        val requests = Glide.with(activity)
        val backdrop = R.drawable.mentor_lake_background
        for (id in listOf(R.id.welcome_background_image, R.id.channel_background_image)) {
            activity.findViewById<ImageView>(id)?.let { image ->
                image.visibility = if (showChannelArtwork) View.VISIBLE else View.GONE
                if (!showChannelArtwork) {
                    requests.clear(image)
                } else if (backgroundUrl == null) {
                    requests.clear(image)
                    image.setImageResource(backdrop)
                } else {
                    requests.asBitmap().load(backgroundUrl).centerCrop()
                        .placeholder(backdrop).error(backdrop).into(image)
                }
            }
        }
        val channelShade = 0xB80C1518.toInt()
        activity.findViewById<ImageView>(R.id.welcome_background_image)?.foreground =
            android.graphics.drawable.ColorDrawable(if (backgroundUrl == null) 0x490C1518 else channelShade)
        activity.findViewById<View>(R.id.robot_avatar)?.visibility = if (showChannelArtwork) View.VISIBLE else View.GONE
        activity.findViewById<View>(R.id.channel_background_shade)?.apply {
            visibility = if (showChannelArtwork) View.VISIBLE else View.GONE
            setBackgroundColor(if (backgroundUrl == null) 0x660C1518 else channelShade)
        }
        activity.findViewById<CardView>(R.id.header_card)?.let { card ->
            card.setCardBackgroundColor(c.cardBackground)
            card.cardElevation = 0f
        }
        activity.findViewById<View>(R.id.no_license_container)?.let { card ->
            card.background = GradientDrawable().apply {
                cornerRadius = activity.dp(26f * layout.cornerScale)
                setColor(c.cardBackground)
            }
        }
        activity.findViewById<CardView>(R.id.add_robot_button_centered)?.apply {
            setCardBackgroundColor(primary)
            val ink = if (ColorUtils.calculateContrast(Color.WHITE, primary or Color.BLACK) >= 4.5) Color.WHITE else Color.BLACK
            (getChildAt(0) as? LinearLayout)?.children?.forEach { view ->
                when (view) {
                    is TextView -> view.setTextColor(ink)
                    is ImageView -> view.imageTintList = ColorStateList.valueOf(ink)
                }
            }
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

    private fun styleChannelPresentation(activity: Activity, design: HomeDesign?) {
        val centered = design == HomeDesign.WELCOME
        val plainAccessCard = design != null && !centered
        val ringSize = activity.dp(if (centered) 148f else 120f).toInt()

        listOf(R.id.welcome_orbit_frame, R.id.active_orbit_frame).forEach { id ->
            activity.findViewById<View>(id)?.apply {
                visibility = if (plainAccessCard) View.GONE else View.VISIBLE
                val size = if (id == R.id.active_orbit_frame && !centered) activity.dp(92f).toInt() else ringSize
                layoutParams = layoutParams.apply { width = size; height = size }
            }
        }
        listOf(R.id.welcome_orbit_logo, R.id.active_orbit_logo).forEach { id ->
            activity.findViewById<ImageView>(id)?.apply {
                visibility = if (centered) View.VISIBLE else View.GONE
                if (centered) ThemeManager.loadLogo(this)
            }
        }
        listOf(R.id.welcome_channel_content to 22f, R.id.active_channel_content to 18f).forEach { (id, original) ->
            activity.findViewById<View>(id)?.apply {
                val padding = activity.dp(if (plainAccessCard) 13f else original).toInt()
                setPadding(padding, padding, padding, padding)
            }
        }
        activity.findViewById<LinearLayout>(R.id.active_channel_heading)?.let { row ->
            val titles = activity.findViewById<LinearLayout>(R.id.active_channel_titles)
            val orbit = activity.findViewById<View>(R.id.active_orbit_frame)
            row.orientation = if (centered) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            row.gravity = if (centered) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
            titles.gravity = if (centered) Gravity.CENTER_HORIZONTAL else Gravity.START
            titles.layoutParams = LinearLayout.LayoutParams(
                if (centered) ViewGroup.LayoutParams.MATCH_PARENT else 0,
                ViewGroup.LayoutParams.WRAP_CONTENT, if (centered) 0f else 1f
            )
            val last = if (centered) titles else orbit
            if (row.getChildAt(row.childCount - 1) != last) row.bringChildToFront(last)
        }
        activity.findViewById<TextView>(R.id.product_name_header)?.apply {
            gravity = if (centered) Gravity.CENTER else Gravity.START
            textSize = if (plainAccessCard) 18f else 24f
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
        val design = l.design

        // Tool order across the two grid rows.
        val row1 = activity.findViewById<android.widget.LinearLayout>(R.id.tools_row_1)
        val row2 = activity.findViewById<android.widget.LinearLayout>(R.id.tools_row_2)
        if (row1 != null && row2 != null) {
            val cards = l.toolsOrder.mapNotNull { key -> TOOL_CARDS[key]?.let { activity.findViewById<MaterialCardView>(it) } }
            cards.forEach { (it.parent as? android.view.ViewGroup)?.removeView(it) }
            val compact = design == HomeDesign.STUDIO || (design == null && l.homeTemplate == "compact")
            listOf(row1, row2).forEach { it.orientation = if (compact) android.widget.LinearLayout.VERTICAL else android.widget.LinearLayout.HORIZONTAL }
            cards.forEachIndexed { i, card ->
                val lp = if (compact) {
                    android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                } else {
                    val height = if (design == HomeDesign.DASHBOARD) ViewGroup.LayoutParams.MATCH_PARENT
                    else ViewGroup.LayoutParams.WRAP_CONTENT
                    LinearLayout.LayoutParams(0, height, 1f)
                }
                val m = activity.dp((design?.gap ?: 4).toFloat()).toInt()
                lp.setMargins(m, m, m, m)
                (if (i < 2) row1 else row2).addView(card, lp)
                (card.getChildAt(0) as? LinearLayout)?.apply {
                    minimumHeight = activity.dp((design?.tileMinHeight ?: if (compact) 0 else 150).toFloat()).toInt()
                    val pad = activity.dp((design?.tilePadding ?: 16).toFloat()).toInt()
                    setPadding(pad, pad, pad, pad)
                    gravity = if (design == HomeDesign.DASHBOARD) Gravity.CENTER_HORIZONTAL else Gravity.START
                    children.filterIsInstance<TextView>().forEach { text ->
                        text.gravity = if (design == HomeDesign.DASHBOARD) Gravity.CENTER else Gravity.START
                    }
                    getChildAt(0)?.let { icon ->
                        val size = activity.dp(if (design == HomeDesign.DASHBOARD) 34f else if (design == HomeDesign.STUDIO) 48f else 44f).toInt()
                        icon.layoutParams = icon.layoutParams.apply { width = size; height = size }
                    }
                    (getChildAt(1) as? TextView)?.apply {
                        textSize = if (design == HomeDesign.STUDIO) 20f else 15f
                        maxLines = if (design == null) 1 else 2
                        val params = layoutParams as? ViewGroup.MarginLayoutParams
                        if (params != null) {
                            params.topMargin = activity.dp(if (design == HomeDesign.DASHBOARD) 7f else 14f).toInt()
                            layoutParams = params
                        }
                    }
                }
            }
        }

        arrangeHome(activity, design, l.homeTemplate)

        // Labels
        fun label(id: Int, value: String?) { if (value != null) activity.findViewById<TextView>(id)?.text = value }
        label(R.id.tvScannerCardTitle, l.title("scanner"))
        label(R.id.tvScannerSub, l.subtitle("scanner"))
        label(R.id.tvBotTitle, l.title("bot"))
        label(R.id.tvBotSub, l.subtitle("bot"))
        label(R.id.tvPulseTitle, l.title("pulse"))
        label(R.id.tvPulseSub, l.subtitle("pulse"))
        label(R.id.tvAcademyTitle, l.title("academy"))
        if (activity.findViewById<View>(R.id.lessons_progress_bar)?.visibility != View.VISIBLE) {
            label(R.id.lessons_progress_text, l.subtitle("academy") ?: activity.getString(R.string.home_academy_invitation))
        }
        activity.findViewById<TextView>(R.id.hero_live_pill)?.text = l.heroLabel.uppercase()

        // Card style + corners
        TOOL_CARDS.values.forEach { id -> activity.findViewById<CardView>(id)?.let { styleCard(activity, it, design?.tileRadius ?: 22f) } }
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

    private fun arrangeHome(activity: Activity, design: HomeDesign?, template: String) {
        val column = activity.findViewById<LinearLayout>(R.id.home_column) ?: return
        val tools = listOf(R.id.tools_title, R.id.tools_row_1, R.id.tools_row_2)
        val channel = listOf(R.id.no_license_container, R.id.header_card, R.id.subscription_warning_card)
        val activityPanels = listOf(R.id.panelBotLive, R.id.panelHomeStats)
        val connect = listOf(R.id.home_connect_title, R.id.mentor_messages_card, R.id.cardCommunity, R.id.mentor_extras_container)
        val quick = R.id.home_quick_actions
        val featured = R.id.home_featured_lesson
        val updates = R.id.home_updates
        val sections = when (design) {
            HomeDesign.WELCOME -> channel + tools + listOf(quick, updates, featured)
            HomeDesign.DASHBOARD -> tools + channel + listOf(quick, updates)
            HomeDesign.LIBRARY -> listOf(featured) + tools + channel + listOf(quick, updates)
            HomeDesign.COMMUNITY -> listOf(updates) + tools + channel + listOf(quick, featured)
            HomeDesign.STUDIO -> tools + channel + listOf(quick, updates, featured)
            null -> if (template == "focus") tools + channel else channel + activityPanels + tools
        }
        val desiredIds = (listOf(R.id.mentor_brand_bar) + sections + activityPanels + connect).distinct()
        val existing = column.children.toList()
        val known = desiredIds.mapNotNull { id -> existing.find { it.id == id } }
        val desired = known + existing.filterNot { it in known }
        if (existing != desired) desired.forEach(column::bringChildToFront)

        activity.findViewById<TextView>(R.id.tools_title)?.apply {
            setText(when (design) {
                HomeDesign.STUDIO -> R.string.design_studio_tools
                null -> R.string.design_your_tools
                else -> R.string.design_tools
            })
            textSize = if (design == HomeDesign.STUDIO) 23f else if (design == null) 11f else 17f
            letterSpacing = if (design == null) 0.22f else 0f
        }

        val previous = column.getTag(R.id.home_column) as? String
        val next = design?.key.orEmpty()
        column.setTag(R.id.home_column, next)
        if (previous != null && previous != next && column.isLaidOut &&
            UiStyle.motionStyle(activity) != UiStyle.MotionStyle.REDUCED
        ) {
            column.animate().cancel()
            column.alpha = 0.88f
            column.animate().alpha(1f).setDuration(180L).start()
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
