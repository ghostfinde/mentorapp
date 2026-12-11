package com.mticon.mentorapp.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.cardview.widget.CardView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import com.bumptech.glide.Glide
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.card.MaterialCardView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.tenant.HomeDesign
import com.mticon.mentorapp.tenant.TenantRepository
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
        val smart = layout.design == HomeDesign.SMART
        val signals = TenantRepository.current(activity)?.modules?.signals != false
        val legacyArtwork = layout.design == null || layout.design == HomeDesign.WELCOME
        val showChannelArtwork = legacyArtwork || (smart && signals)
        styleChannelPresentation(activity, layout.design, c.cardBackground)
        val artworkUrl = ApiConfig.uploadUrl(if (smart) layout.centreImageUrl else layout.backgroundImageUrl)
        val requests = Glide.with(activity)
        val backdrop = if (smart) R.drawable.smart_robot_centre_red else R.drawable.mentor_lake_background

        fun bindArtwork(image: ImageView, visible: Boolean) {
            image.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) {
                requests.asBitmap().load(artworkUrl).centerCrop()
                    .placeholder(backdrop).fallback(backdrop).error(backdrop).into(image)
            } else {
                requests.clear(image)
            }
        }

        activity.findViewById<CardView>(R.id.smart_centre_card)?.apply {
            radius = activity.dp(18f * layout.cornerScale)
            setCardBackgroundColor(c.cardBackground)
            bindArtwork(findViewById(R.id.smart_centre_image), smart)
        }
        activity.findViewById<ImageView>(R.id.welcome_background_image)?.let { bindArtwork(it, legacyArtwork) }
        activity.findViewById<ImageView>(R.id.channel_background_image)?.let { bindArtwork(it, showChannelArtwork) }
        activity.findViewById<TextView>(R.id.smart_licence_action)?.apply {
            val inset = activity.dp(8f).toInt()
            val radius = activity.dp(16f)
            setTextColor(Color.WHITE)
            val key = compoundDrawablesRelative[0]
            val iconSize = activity.dp(16f).toInt()
            key?.setBounds(0, 0, iconSize, iconSize)
            setCompoundDrawablesRelative(key, null, null, null)
            compoundDrawableTintList = ColorStateList.valueOf(Color.WHITE)
            background = InsetDrawable(GradientDrawable().apply {
                cornerRadius = radius
                setColor(0xD91A1A1A.toInt())
            }, 0, inset, 0, inset)
            smartFeedback(this, radius, Color.WHITE, verticalInset = inset)
        }
        val channelShade = 0xB80C1518.toInt()
        activity.findViewById<ImageView>(R.id.welcome_background_image)?.foreground = if (smart) null else {
            ColorDrawable(if (artworkUrl == null) 0x490C1518 else channelShade)
        }
        activity.findViewById<View>(R.id.robot_avatar)?.visibility = if (legacyArtwork) View.VISIBLE else View.GONE
        activity.findViewById<View>(R.id.channel_background_shade)?.apply {
            visibility = if (legacyArtwork) View.VISIBLE else View.GONE
            setBackgroundColor(if (artworkUrl == null) 0x660C1518 else channelShade)
        }
        activity.findViewById<CardView>(R.id.header_card)?.let { card ->
            card.setCardBackgroundColor(c.cardBackground)
            card.cardElevation = 0f
        }
        activity.findViewById<View>(R.id.no_license_container)?.let { card ->
            card.background = GradientDrawable().apply {
                cornerRadius = activity.dp((if (smart) 18f else 26f) * layout.cornerScale)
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
        val channelLabel = if (smart) Color.WHITE else ThemeHelper.lightenColor(primary, 0.35f)
        activity.findViewById<TextView>(R.id.hero_live_pill)?.setTextColor(channelLabel)
        activity.findViewById<TextView>(R.id.product_name_header)?.setTextColor(Color.WHITE)
        activity.findViewById<TextView>(R.id.hero_powered_by)?.setTextColor(textSecondary)
        activity.findViewById<View>(R.id.status_strip)?.background = if (smart) {
            GradientDrawable().apply {
                cornerRadius = activity.dp(20f)
                setColor(c.cardBackground)
                setStroke(activity.dp(1f).toInt(), 0x40FFFFFF)
            }
        } else glass(activity, 16f, 0.18f, 0.06f)
        activity.findViewById<TextView>(R.id.status_text)?.setTextColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.85f))

        // Secondary engine controls are glass; START is coloured by MainActivity.updateServiceStatus.
        listOf(R.id.symbols_button, R.id.signals_button).forEach { id ->
            val fill = if (smart) Color.TRANSPARENT else ThemeHelper.adjustColorAlpha(Color.WHITE, 0.10f)
            activity.findViewById<CardView>(id)?.setCardBackgroundColor(fill)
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
        activity.findViewById<TextView>(R.id.tools_title)?.setTextColor(if (smart) c.textSecondary else textSecondary)
        activity.findViewById<TextView>(R.id.home_connect_title)?.setTextColor(if (smart) c.textSecondary else 0xFF7F95B4.toInt())

        // ── Dock ────────────────────────────────────────────────────────────
        nav?.let { styleDock(activity, it) }

        applyLayout(activity)
    }

    /** Card fill + outline for the mentor's chosen card style. */
    fun surface(activity: Activity, radiusDp: Float): GradientDrawable {
        val c = ThemeHelper.colors(activity)
        val l = com.mticon.mentorapp.tenant.ThemeManager.layout(activity)
        val r = radiusDp * l.cornerScale
        return when (if (l.design == HomeDesign.SMART && l.cardStyle != "outline") "solid" else l.cardStyle) {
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
        when (if (l.design == HomeDesign.SMART && l.cardStyle != "outline") "solid" else l.cardStyle) {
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

    internal fun smartFeedback(view: View, radius: Float, ink: Int = Color.WHITE, verticalInset: Int = 0) {
        fun shape(fill: Int) = GradientDrawable().apply {
            cornerRadius = radius
            setColor(fill)
        }

        val focus = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(Color.TRANSPARENT).apply {
                val stroke = (2f * view.resources.displayMetrics.density + 0.5f).toInt()
                setStroke(stroke, ink)
            })
            addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        }
        val press = ThemeHelper.adjustColorAlpha(ink, 0.18f)
        val ripple = RippleDrawable(ColorStateList.valueOf(press), focus, shape(Color.WHITE))
        view.foreground = if (verticalInset == 0) ripple else InsetDrawable(ripple, 0, verticalInset, 0, verticalInset)
    }

    private fun defaultFeedback(activity: Activity, view: View) {
        val value = TypedValue()
        if (activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)) {
            view.foreground = AppCompatResources.getDrawable(activity, value.resourceId)
        }
    }

    private fun styleChannelPresentation(activity: Activity, design: HomeDesign?, cardColor: Int) {
        val centered = design == HomeDesign.WELCOME
        val smart = design == HomeDesign.SMART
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
                val vertical = if (smart) activity.dp(10f).toInt() else padding
                setPadding(padding, vertical, padding, vertical)
                background = if (smart) ColorDrawable(cardColor) else null
            }
        }
        placeChannelContent(activity, smart)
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
        listOf(R.id.hero_live_pill, R.id.product_name_header, R.id.hero_powered_by).forEach { id ->
            activity.findViewById<TextView>(id)?.gravity = if (centered) Gravity.CENTER else Gravity.START
        }
        activity.findViewById<TextView>(R.id.hero_live_pill)?.apply {
            textSize = if (smart) 9f else 10f
            letterSpacing = if (smart) 0.16f else 0.22f
        }
        activity.findViewById<TextView>(R.id.product_name_header)?.apply {
            textSize = if (plainAccessCard) 18f else 24f
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                topMargin = activity.dp(if (smart) 3f else 6f).toInt()
            }
        }
        activity.findViewById<TextView>(R.id.hero_powered_by)?.visibility = if (smart) View.GONE else View.VISIBLE
        styleChannelControls(activity, smart)
    }

    private fun placeChannelContent(activity: Activity, smart: Boolean) {
        val active = activity.findViewById<LinearLayout>(R.id.active_channel_content)
        val welcome = activity.findViewById<LinearLayout>(R.id.welcome_channel_content)
        val artwork = active.parent as ConstraintLayout
        val heading = activity.findViewById<LinearLayout>(R.id.active_channel_heading)
        val status = activity.findViewById<View>(R.id.status_strip)
        val actions = activity.findViewById<LinearLayout>(R.id.action_buttons_container)
        val start = activity.findViewById<View>(R.id.start_button)
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        // Reuse the same views so licence visibility, signal counts and button actions continue to apply.
        if (smart && actions.parent === active) {
            actions.removeView(start)
            heading.addView(start, LinearLayout.LayoutParams(wrap, wrap))
            active.removeView(actions)
            artwork.addView(actions, artwork.indexOfChild(active), ConstraintLayout.LayoutParams(wrap, wrap))
            active.removeView(status)
            artwork.addView(status, artwork.indexOfChild(active), ConstraintLayout.LayoutParams(wrap, wrap))
        } else if (!smart && actions.parent === artwork) {
            heading.removeView(start)
            actions.addView(start, 0, LinearLayout.LayoutParams(0, wrap))
            artwork.removeView(status)
            active.addView(status, LinearLayout.LayoutParams(wrap, wrap))
            artwork.removeView(actions)
            active.addView(actions, LinearLayout.LayoutParams(wrap, wrap))
        }

        val photoHeight = if (smart) activity.dp(260f).toInt() else 0
        artwork.minHeight = photoHeight
        listOf(active, welcome).forEach { content ->
            content.layoutParams = (content.layoutParams as ConstraintLayout.LayoutParams).apply {
                verticalBias = if (smart) 1f else 0.5f
                topToTop = if (smart && content === active) ConstraintLayout.LayoutParams.UNSET else ConstraintLayout.LayoutParams.PARENT_ID
                topToBottom = if (smart && content === active) R.id.action_buttons_container else ConstraintLayout.LayoutParams.UNSET
                topMargin = if (smart && content === active) activity.dp(36f).toInt() else 0
            }
        }
    }

    private fun styleChannelControls(activity: Activity, smart: Boolean) {
        fun dp(value: Float) = activity.dp(value).toInt()

        activity.findViewById<View>(R.id.status_strip)?.apply {
            val horizontal = dp(if (smart) 10f else 14f)
            val vertical = dp(if (smart) 3f else 10f)
            setPadding(horizontal, vertical, horizontal, vertical)
            layoutParams = if (smart) {
                (layoutParams as ConstraintLayout.LayoutParams).apply {
                    topToTop = R.id.action_buttons_container
                    bottomToBottom = R.id.action_buttons_container
                    startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                    endToStart = R.id.action_buttons_container
                    horizontalBias = 0f
                    constrainedWidth = true
                    marginStart = dp(10f)
                    marginEnd = dp(6f)
                }
            } else {
                (layoutParams as LinearLayout.LayoutParams).apply {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    gravity = Gravity.START
                    topMargin = dp(14f)
                    marginStart = 0
                }
            }
        }
        activity.findViewById<View>(R.id.status_dot)?.apply {
            val size = dp(if (smart) 6f else 10f)
            layoutParams = layoutParams.apply {
                width = size
                height = size
            }
        }
        activity.findViewById<TextView>(R.id.status_text)?.apply {
            textSize = if (smart) 10.5f else 12f
            maxLines = if (smart) 2 else 1
            ellipsize = if (smart) TextUtils.TruncateAt.END else null
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                width = if (smart) ViewGroup.LayoutParams.WRAP_CONTENT else 0
                marginStart = dp(if (smart) 7f else 10f)
            }
        }
        activity.findViewById<LinearLayout>(R.id.action_buttons_container)?.apply {
            gravity = Gravity.START
            layoutParams = if (smart) {
                (layoutParams as ConstraintLayout.LayoutParams).apply {
                    topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                    endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                    topMargin = dp(4f)
                    marginEnd = dp(10f)
                }
            } else {
                (layoutParams as LinearLayout.LayoutParams).apply {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    topMargin = dp(12f)
                }
            }
        }
        listOf(R.id.start_button, R.id.symbols_button, R.id.signals_button).forEach { id ->
            val primary = id == R.id.start_button
            activity.findViewById<View>(id)?.apply {
                layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                    width = if (smart) ViewGroup.LayoutParams.WRAP_CONTENT else 0
                    height = dp(if (smart) 48f else 56f)
                    weight = when {
                        smart -> 0f
                        primary -> 1.6f
                        else -> 1f
                    }
                    marginStart = when (id) {
                        R.id.start_button -> if (smart) dp(8f) else 0
                        R.id.symbols_button -> if (smart) 0 else dp(8f)
                        else -> dp(8f)
                    }
                }
                minimumWidth = if (smart) dp(48f) else 0
                if (smart && !primary) smartFeedback(this, activity.dp(8f), verticalInset = dp(9f))
                if (!smart) defaultFeedback(activity, this)
            }
        }
        val faceIds = listOf(R.id.start_button_face, R.id.symbols_button_face, R.id.signals_button_face)
        val size = if (smart) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
        val horizontal = if (smart) dp(8f) else 0
        val vertical = if (smart) dp(5f) else 0
        val colours = ThemeHelper.colors(activity)
        faceIds.forEach { id ->
            val primary = id == R.id.start_button_face
            activity.findViewById<View>(id)?.apply {
                setPadding(horizontal, vertical, horizontal, vertical)
                layoutParams = (layoutParams as FrameLayout.LayoutParams).apply {
                    width = size
                    height = size
                    gravity = if (primary) Gravity.END or Gravity.CENTER_VERTICAL else Gravity.CENTER
                }
                background = if (smart) {
                    GradientDrawable().apply {
                        cornerRadius = activity.dp(8f)
                        setColor(if (primary) Color.WHITE else colours.cardBackground)
                        if (!primary) setStroke(dp(1f), 0x28FFFFFF)
                    }
                } else null
            }
        }
        val feedFace = activity.findViewById<LinearLayout>(R.id.signals_button_face)
        val feedFrame = feedFace.parent as FrameLayout
        feedFrame.layoutParams = feedFrame.layoutParams.apply { width = size }
        activity.findViewById<TextView>(R.id.signals_today_badge)?.apply {
            minimumWidth = dp(if (smart) 14f else 18f)
            textSize = if (smart) 8f else 10f
            val side = dp(if (smart) 3f else 5f)
            setPadding(side, 0, side, 0)
            val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
            val target: ViewGroup = if (smart) feedFace else feedFrame
            val params = if (smart) {
                LinearLayout.LayoutParams(wrap, dp(14f)).apply { marginStart = dp(4f) }
            } else {
                FrameLayout.LayoutParams(wrap, dp(18f), Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(6f)
                    marginEnd = dp(10f)
                }
            }
            if (parent !== target) {
                (parent as ViewGroup).removeView(this)
                target.addView(this, params)
            } else {
                layoutParams = params
            }
        }
        listOf(R.id.btnStartIcon to 20f, R.id.symbols_icon to 18f, R.id.signals_icon to 18f).forEach { (id, original) ->
            activity.findViewById<View>(id)?.apply {
                val iconSize = dp(if (smart) 14f else original)
                layoutParams = layoutParams.apply {
                    width = iconSize
                    height = iconSize
                }
            }
        }
        activity.findViewById<View>(R.id.startLiveDot)?.apply {
            val size = dp(if (smart) 7f else 10f)
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                width = size
                height = size
                marginEnd = dp(if (smart) 4f else 8f)
            }
        }
        activity.findViewById<TextView>(R.id.btnStartText)?.apply {
            textSize = if (smart) 11f else 15f
            letterSpacing = if (smart) 0f else 0.12f
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = dp(if (smart) 4f else 8f)
            }
        }
        listOf(R.id.symbols_button_text, R.id.signals_button_text).forEach { id ->
            activity.findViewById<TextView>(id)?.apply {
                (parent as LinearLayout).orientation = if (smart) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                textSize = 11f
                layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                    marginStart = if (smart) dp(4f) else 0
                    topMargin = if (smart) 0 else dp(2f)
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

    private fun styleToolTile(activity: Activity, card: MaterialCardView, design: HomeDesign?, stacked: Boolean, customSubtitle: Boolean) {
        val body = card.getChildAt(0) as LinearLayout
        val icon = body.getChildAt(0)
        val labels = body.getChildAt(1) as LinearLayout
        val smart = design == HomeDesign.SMART
        val dashboard = design == HomeDesign.DASHBOARD

        fun dp(value: Int) = activity.dp(value.toFloat()).toInt()

        body.orientation = if (smart) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        body.gravity = when {
            smart -> Gravity.CENTER_VERTICAL
            dashboard -> Gravity.CENTER_HORIZONTAL
            else -> Gravity.START
        }
        body.minimumHeight = dp(design?.tileMinHeight ?: if (stacked) 0 else 150)
        val pad = dp(design?.tilePadding ?: 16)
        body.setPadding(pad, pad, pad, pad)
        val iconSize = when {
            smart -> 32
            dashboard -> 34
            design == HomeDesign.STUDIO -> 48
            else -> 44
        }
        icon.layoutParams = icon.layoutParams.apply {
            width = dp(iconSize)
            height = dp(iconSize)
        }
        val iconPadding = dp(if (smart) 8 else 11)
        icon.setPadding(iconPadding, iconPadding, iconPadding, iconPadding)
        labels.gravity = if (dashboard) Gravity.CENTER_HORIZONTAL else Gravity.START
        labels.layoutParams = (labels.layoutParams as LinearLayout.LayoutParams).apply {
            width = if (smart) 0 else ViewGroup.LayoutParams.MATCH_PARENT
            weight = if (smart) 1f else 0f
            marginStart = if (smart) dp(8) else 0
        }

        val title = labels.getChildAt(0) as TextView
        val subtitle = labels.getChildAt(1) as TextView
        val extra = labels.getChildAt(2)
        title.gravity = if (dashboard) Gravity.CENTER else Gravity.START
        subtitle.gravity = title.gravity
        title.textSize = when (design) {
            HomeDesign.SMART -> 13f
            HomeDesign.STUDIO -> 20f
            else -> 15f
        }
        title.maxLines = if (design == null) 1 else 2
        title.layoutParams = (title.layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = dp(if (smart) 0 else if (dashboard) 7 else 14)
        }
        subtitle.visibility = if (!smart || customSubtitle || card.id == R.id.cardLearnForex) View.VISIBLE else View.GONE
        subtitle.textSize = if (smart) 11f else 12f
        val colours = ThemeHelper.colors(activity)
        subtitle.setTextColor(if (smart) colours.textSecondary else 0xFF9FB0C8.toInt())
        subtitle.maxLines = if (smart) 1 else Int.MAX_VALUE
        subtitle.ellipsize = if (smart) TextUtils.TruncateAt.END else null

        if (extra is TextView) {
            extra.gravity = title.gravity
            extra.setTypeface(extra.typeface, if (smart) Typeface.NORMAL else Typeface.BOLD)
            val statusColour = when {
                smart -> colours.textSecondary
                extra.id == R.id.tvScannerTag || extra.id == R.id.tvAlgoBotStatus -> ThemeHelper.lightenColor(colours.primary, 0.3f)
                else -> 0xFF7FA6FF.toInt()
            }
            extra.setTextColor(statusColour)
            extra.maxLines = if (smart) 1 else 2
            extra.ellipsize = if (smart) TextUtils.TruncateAt.END else null
        }
        extra.layoutParams = (extra.layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = dp(if (smart) 3 else 10)
        }
    }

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
            val cards = l.toolsOrder.mapNotNull { key ->
                TOOL_CARDS[key]?.let { activity.findViewById<MaterialCardView>(it) }?.let { key to it }
            }
            cards.forEach { (_, card) -> (card.parent as? ViewGroup)?.removeView(card) }
            val smart = design == HomeDesign.SMART
            val config = activity.resources.configuration
            val smartStack = smart && (config.screenWidthDp < 360 || config.fontScale >= 1.3f)
            val stacked = smartStack || design == HomeDesign.STUDIO || (design == null && l.homeTemplate == "compact")
            listOf(row1, row2).forEach { it.orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
            cards.forEachIndexed { i, (key, card) ->
                val lp = if (stacked) {
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                } else {
                    val height = if (design == HomeDesign.DASHBOARD || smart) ViewGroup.LayoutParams.MATCH_PARENT
                        else ViewGroup.LayoutParams.WRAP_CONTENT
                    LinearLayout.LayoutParams(0, height, 1f)
                }
                val m = activity.dp((design?.gap ?: 4).toFloat()).toInt()
                lp.setMargins(m, m, m, m)
                (if (i < 2) row1 else row2).addView(card, lp)
                styleToolTile(activity, card, design, stacked, l.subtitle(key) != null)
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
            val invitation = if (design == HomeDesign.SMART) R.string.design_lessons else R.string.home_academy_invitation
            label(R.id.lessons_progress_text, l.subtitle("academy") ?: activity.getString(invitation))
        }
        activity.findViewById<TextView>(R.id.hero_live_pill)?.text = l.heroLabel.uppercase()

        // Card style + corners
        TOOL_CARDS.values.forEach { id ->
            activity.findViewById<MaterialCardView>(id)?.apply {
                styleCard(activity, this, design?.tileRadius ?: 22f)
                if (design == HomeDesign.SMART) {
                    if (l.cardStyle != "outline") {
                        strokeColor = ThemeHelper.adjustColorAlpha(Color.WHITE, 0.12f)
                        strokeWidth = activity.dp(1f).toInt()
                    }
                    smartFeedback(this, radius)
                } else {
                    defaultFeedback(activity, this)
                }
            }
        }
        listOf(R.id.mentor_messages_card, R.id.ea_selection_card, R.id.add_robot_button, R.id.cardCommunity)
            .forEach { id ->
                activity.findViewById<CardView>(id)?.let { card ->
                    styleCard(activity, card, 20f)
                    if (design == HomeDesign.SMART) smartFeedback(card, card.radius) else defaultFeedback(activity, card)
                }
            }
        activity.findViewById<CardView>(R.id.add_robot_button_centered)?.let { card ->
            if (design == HomeDesign.SMART) {
                val ink = if (ColorUtils.calculateContrast(Color.WHITE, c.primary) >= 4.5) Color.WHITE else Color.BLACK
                smartFeedback(card, activity.dp(28f * k), ink)
            } else {
                defaultFeedback(activity, card)
            }
        }
        activity.findViewById<CardView>(R.id.header_card)?.radius = activity.dp((if (design == HomeDesign.SMART) 18f else 26f) * k)
        listOf(R.id.start_button, R.id.symbols_button, R.id.signals_button, R.id.add_robot_button_centered).forEach { id ->
            val radius = if (design == HomeDesign.SMART && id != R.id.add_robot_button_centered) 12f else 28f
            activity.findViewById<CardView>(id)?.radius = activity.dp(radius * k)
        }

        // Icon style
        val iconIds = listOf(R.id.iconScanner, R.id.iconBot, R.id.iconPairAnalysis, R.id.iconAcademy,
            R.id.iconInbox, R.id.iconCommunity, R.id.iconAddLicence)
        val iconStyle = if (design == HomeDesign.SMART && l.iconStyle != "outline") "solid" else l.iconStyle
        when (iconStyle) {
            "solid" -> iconIds.forEach { id ->
                activity.findViewById<ImageView>(id)?.apply {
                    val smart = design == HomeDesign.SMART
                    val tone = if (smart) {
                        when (id) {
                            R.id.iconBot -> 0xFFB77669.toInt()
                            R.id.iconPairAnalysis -> 0xFF8B9A9E.toInt()
                            R.id.iconAcademy -> 0xFFB7A17E.toInt()
                            else -> c.primary
                        }
                    } else c.primary
                    background = GradientDrawable().apply {
                        cornerRadius = activity.dp((if (smart) 11f else 14f) * k)
                        setColor(if (smart) ColorUtils.blendARGB(c.cardBackground, tone, 0.23f) else c.primary)
                    }
                    val ink = if (smart) ThemeHelper.lightenColor(tone, 0.55f) else Color.WHITE
                    imageTintList = ColorStateList.valueOf(ink)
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
        val smart = design == HomeDesign.SMART
        val horizontal = activity.dp(if (smart) 12f else 16f).toInt()
        channel.forEach { id ->
            activity.findViewById<View>(id)?.apply {
                layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                    marginStart = horizontal
                    marginEnd = horizontal
                    if (id != R.id.subscription_warning_card) topMargin = activity.dp(if (smart) 4f else 8f).toInt()
                }
            }
        }
        listOf(R.id.tools_row_1, R.id.tools_row_2).forEach { id ->
            activity.findViewById<View>(id)?.apply {
                val outer = activity.dp(if (smart) 8f else 12f).toInt()
                layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                    marginStart = outer
                    marginEnd = outer
                }
            }
        }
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
            HomeDesign.SMART -> listOf(R.id.smart_centre_card) + channel + tools + listOf(updates, featured, quick)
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
            textSize = when (design) {
                HomeDesign.STUDIO -> 23f
                HomeDesign.SMART -> 15f
                null -> 11f
                else -> 17f
            }
            letterSpacing = if (design == null) 0.22f else 0f
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                marginStart = activity.dp(if (smart) 12f else 20f).toInt()
                topMargin = activity.dp(if (smart) 12f else 22f).toInt()
                bottomMargin = activity.dp(if (smart) 4f else 8f).toInt()
            }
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
        val smart = ThemeManager.layout(activity).design == HomeDesign.SMART
        nav.background = GradientDrawable().apply {
            cornerRadius = activity.dp(26f)
            val fill = if (smart) c.cardBackground else ThemeHelper.adjustColorAlpha(ThemeHelper.darkenColor(c.cardBackground, 0.9f), 0.94f)
            setColor(fill)
            val border = if (smart) ColorUtils.blendARGB(fill, Color.WHITE, 0.16f) else {
                ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(c.primary, 0.3f), 0.25f)
            }
            setStroke(activity.dp(1f).toInt(), border)
        }
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val activeInk = ThemeHelper.lightenColor(c.primary, if (smart) 0.44f else 0.15f)
        val inactiveInk = if (smart) c.textSecondary else ThemeHelper.adjustColorAlpha(Color.WHITE, 0.55f)
        val tint = ColorStateList(states, intArrayOf(activeInk, inactiveInk))
        nav.itemIconTintList = tint
        nav.itemTextColor = tint
        nav.itemRippleColor = ColorStateList.valueOf(ThemeHelper.adjustColorAlpha(c.primary, 0.18f))
        runCatching {
            nav.isItemActiveIndicatorEnabled = true
            val selectedFill = if (smart) ColorUtils.blendARGB(c.cardBackground, c.primary, 0.20f)
                else ThemeHelper.adjustColorAlpha(c.primary, 0.18f)
            nav.itemActiveIndicatorColor = ColorStateList.valueOf(selectedFill)
        }
        nav.elevation = if (smart) 0f else activity.dp(12f)
        nav.removeBadge(R.id.nav_help)
    }

    /** Updates the orbit and action icon to reflect the engine state. */
    fun engine(activity: Activity, running: Boolean) {
        activity.findViewById<OrbitView>(R.id.hero_orbit)?.active = running
        val smart = ThemeManager.layout(activity).design == HomeDesign.SMART
        val icon = when {
            smart -> if (running) R.drawable.ic_stop else R.drawable.ic_os_play
            running -> R.drawable.ic_os_pause
            else -> R.drawable.ic_os_power
        }
        activity.findViewById<ImageView>(R.id.btnStartIcon)?.setImageResource(icon)
    }
}
