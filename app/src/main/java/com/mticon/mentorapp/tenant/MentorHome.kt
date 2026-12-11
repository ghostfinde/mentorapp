package com.mticon.mentorapp.tenant

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.mticon.mentorapp.MainActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.ai.ScanManager
import com.mticon.mentorapp.bot.BotScannerService
import com.mticon.mentorapp.bot.data.BotRepository
import com.mticon.mentorapp.news.NewsActivity
import com.mticon.mentorapp.settings.SettingsActivity
import com.mticon.mentorapp.store.ScanStoreActivity
import com.mticon.mentorapp.ui.HomeStyler
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.ui.headingTypeface
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.tapHaptic

/**
 * Applies the mentor's config to the home screen: the brand bar, which module
 * cards show, the scanner name, news / broker links / WhatsApp, and the
 * disclaimer. Safe to call repeatedly (onCreate, onResume, after a refresh).
 */
object MentorHome {

    /** Module → the home views it owns. */
    private val SCANNER_VIEWS = intArrayOf(R.id.cardAiChartScan, R.id.cardPairAnalysis)
    private val SIGNAL_VIEWS = intArrayOf(
        R.id.header_card, R.id.action_buttons_container, R.id.select_ea_title, R.id.ea_selection_card,
        R.id.add_robot_button, R.id.status_strip
    )
    private val EDUCATION_VIEWS = intArrayOf(R.id.cardLearnForex)
    private val NEWS_VIEWS = intArrayOf(R.id.cardCommunity)

    fun bind(activity: MainActivity) {
        val tenant = TenantRepository.current(activity)
        val layout = ThemeManager.layout(activity)
        val design = layout.design

        buildBrandBar(activity, tenant, layout)
        applyModules(activity, tenant)
        applyTexts(activity, tenant)
        buildExtras(activity, tenant, design)
        activity.homeDesignContent.bind(tenant, design)
        if (design != null) {
            val heading = design.headingTypeface(activity)
            listOf(R.id.tools_title, R.id.tvScannerCardTitle, R.id.tvBotTitle, R.id.tvPulseTitle,
                R.id.tvAcademyTitle, R.id.product_name_header).forEach { id ->
                activity.findViewById<TextView>(id)?.typeface = heading
            }
        }
    }

    fun applyModules(activity: MainActivity, tenant: TenantConfig? = TenantRepository.current(activity)) {
        val m = tenant?.modules ?: TenantConfig.Modules()
        val layout = ThemeManager.layout(activity)
        val smart = layout.design == HomeDesign.SMART
        val channelActive = m.signals && activity.hasActiveSignalLicence
        fun showCards(ids: IntArray, enabled: Boolean) {
            ids.forEach { activity.findViewById<View>(it)?.visibility = if (enabled) View.VISIBLE else View.GONE }
        }
        showCards(SCANNER_VIEWS, m.scanner)
        showCards(intArrayOf(R.id.cardAiAlgoBot), m.bot)
        if (!m.bot) activity.findViewById<View>(R.id.panelBotLive)?.visibility = View.GONE
        showCards(SIGNAL_VIEWS, channelActive)
        if (!channelActive) activity.findViewById<View>(R.id.subscription_warning_card)?.visibility = View.GONE

        val legacyWelcome = !smart && !channelActive && (m.signals || layout.design == HomeDesign.WELCOME)
        activity.findViewById<View>(R.id.no_license_container)?.visibility =
            if (legacyWelcome) View.VISIBLE else View.GONE
        activity.findViewById<View>(R.id.add_robot_button_centered)?.visibility =
            if (legacyWelcome && m.signals) View.VISIBLE else View.GONE
        activity.findViewById<View>(R.id.smart_licence_action)?.visibility =
            if (smart && m.signals && !channelActive) View.VISIBLE else View.GONE
        activity.findViewById<View>(R.id.smart_centre_card)?.visibility =
            if (smart && !channelActive) View.VISIBLE else View.GONE
        showCards(EDUCATION_VIEWS, m.education)
        showCards(NEWS_VIEWS, m.news)
        activity.findViewById<View>(R.id.tools_title)?.visibility =
            if (m.scanner || m.bot || m.education) View.VISIBLE else View.GONE

        // The old Live Analysis card now opens the same Pair Analysis screen; show one entry only.
        activity.findViewById<View>(R.id.cardAnalysis)?.visibility = View.GONE

        // A mentor who switched the bot off must not leave a bot trading.
        if (!m.bot) {
            val repo = BotRepository(activity)
            if (repo.currentSession() != null) {
                repo.stopSession("Your mentor turned the AI bot off")
                BotScannerService.stop(activity)
            }
        }
    }

    private fun applyTexts(activity: Activity, tenant: TenantConfig?) {
        val name = ThemeManager.appName(activity)
        activity.findViewById<TextView>(R.id.hero_powered_by)?.text = "Powered by $name"
        activity.findViewById<TextView>(R.id.welcome_channel_description)?.apply {
            text = if (tenant?.modules?.signals == false) tenant.tagline.orEmpty()
                else activity.getString(R.string.home_channel_invitation)
            visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        }
        activity.findViewById<TextView>(R.id.tvScannerCardTitle)?.text =
            ThemeManager.layout(activity).title("scanner") ?: ThemeManager.scannerName(activity)
        val balance = ScanManager(activity).cachedBalance()
        val freeScans = tenant?.freeScans ?: 0
        val smart = ThemeManager.layout(activity).design == HomeDesign.SMART
        activity.findViewById<TextView>(R.id.tvScannerTag)?.text = if (smart) {
            when {
                balance == 1 -> "1 scan left"
                balance >= 0 -> "$balance scans left"
                freeScans == 1 -> "1 free scan"
                freeScans > 0 -> "$freeScans free scans"
                else -> "Scan credits"
            }
        } else {
            when {
                balance >= 0 -> "✦ $balance scans left · tap to scan"
                freeScans > 0 -> "✦ $freeScans free scans to start"
                else -> "✦ Uses your scan balance"
            }
        }
    }

    private fun greeting(): String = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Markets never sleep"
    }

    private fun buildBrandBar(activity: Activity, tenant: TenantConfig?, layout: TenantConfig.Layout) {
        val bar = activity.findViewById<LinearLayout>(R.id.mentor_brand_bar) ?: return
        bar.removeAllViews()
        val kit = ScreenKit(activity)
        val c = kit.colors

        val design = layout.design
        val studio = design == HomeDesign.STUDIO
        val smart = design == HomeDesign.SMART
        val row = kit.row().apply {
            if (smart) {
                setPadding(kit.dp(12), kit.dp(8), kit.dp(12), kit.dp(4))
            } else {
                setPadding(kit.dp(18), kit.dp(if (studio) 25 else 14), kit.dp(if (studio) 18 else 12), kit.dp(10))
            }
            if (studio) {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        val logoSize = when (design) {
            HomeDesign.STUDIO -> 76
            HomeDesign.WELCOME, HomeDesign.SMART -> 50
            HomeDesign.DASHBOARD -> 40
            else -> 46
        }

        // Smart uses a flat logo plate so the whole mark stays visible.
        val ring = android.widget.FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(kit.dp(logoSize), kit.dp(logoSize))
            background = if (smart) HomeStyler.surface(activity, 12f) else {
                GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c.primary, c.accent)).apply {
                    shape = GradientDrawable.OVAL
                }
            }
            val inset = kit.dp(if (smart) 6 else 2)
            setPadding(inset, inset, inset, inset)
        }
        val logo = ImageView(activity).apply {
            scaleType = if (smart) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
            if (!smart) {
                clipToOutline = true
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c.background)
                }
            }
        }
        ring.addView(logo, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        ThemeManager.loadLogo(logo)
        row.addView(ring)

        val texts = kit.column().apply {
            if (studio) {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, kit.dp(12), 0, 0)
            } else {
                setPadding(kit.dp(12), 0, 0, 0)
            }
        }
        if (layout.showGreeting) texts.addView(kit.text(greeting().uppercase(), 10f, com.mticon.mentorapp.utils.ThemeHelper.lightenColor(c.primary, 0.35f), bold = true).apply {
            letterSpacing = 0.2f
            if (studio) gravity = Gravity.CENTER
        })
        texts.addView(kit.text(ThemeManager.appName(activity), design?.brandTitleSp ?: 18f, Color.WHITE, bold = true).apply {
            maxLines = if (studio || smart) 2 else 1
            gravity = if (studio) Gravity.CENTER else Gravity.START
            ellipsize = android.text.TextUtils.TruncateAt.END
            if (design != null) typeface = design.headingTypeface(activity)
        })
        row.addView(texts, LinearLayout.LayoutParams(
            if (studio) ViewGroup.LayoutParams.MATCH_PARENT else 0,
            ViewGroup.LayoutParams.WRAP_CONTENT, if (studio) 0f else 1f
        ))

        val actions = if (studio) kit.row().apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, kit.dp(17))
        } else row
        bar.layoutParams = (bar.layoutParams as ViewGroup.MarginLayoutParams).apply {
            val inset = if (studio) kit.dp(16) else 0
            setMargins(inset, if (studio) kit.dp(8) else 0, inset, 0)
        }
        if (studio) {
            bar.background = HomeStyler.designSurface(activity, 28f, 0.24f)
            bar.addView(row)
        } else {
            bar.background = null
        }

        fun icon(res: Int, cd: String, onClick: () -> Unit) = ImageView(activity).apply {
            setImageResource(res)
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            contentDescription = cd
            setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10))
            background = com.mticon.mentorapp.ui.HomeStyler.glass(activity, 999f, 0.2f, 0.08f)
            layoutParams = LinearLayout.LayoutParams(kit.dp(40), kit.dp(40)).apply { marginStart = kit.dp(8) }
            setOnClickListener { it.tapHaptic(); onClick() }
        }
        if (tenant?.modules?.scanner != false) {
            actions.addView(icon(R.drawable.ic_os_store, activity.getString(R.string.store_title)) {
                activity.startActivity(Intent(activity, ScanStoreActivity::class.java))
            })
        }
        tenant?.whatsappUrl()?.let { url ->
            actions.addView(icon(R.drawable.ic_os_chat, "WhatsApp your mentor") {
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { UiFeedback.error(activity, "WhatsApp isn't installed") }
            })
        }
        actions.addView(icon(R.drawable.ic_os_settings, activity.getString(R.string.cd_settings)) {
            activity.startActivity(Intent(activity, SettingsActivity::class.java))
        })
        bar.addView(actions)
    }

    private fun buildExtras(activity: Activity, tenant: TenantConfig?, design: HomeDesign?) {
        val box = activity.findViewById<LinearLayout>(R.id.mentor_extras_container) ?: return
        box.removeAllViews()
        val kit = ScreenKit(activity)
        val side = kit.dp(16)
        fun LinearLayout.margins(): LinearLayout = apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(side, kit.dp(12), side, 0)
            }
        }

        if (design == null && tenant?.modules?.news != false) {
            val news = kit.row().apply {
                setPadding(kit.dp(14), kit.dp(14), kit.dp(14), kit.dp(14))
                background = com.mticon.mentorapp.ui.HomeStyler.glass(activity, 20f)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(side, kit.dp(0), side, kit.dp(8))
                }
                isClickable = true
                setOnClickListener { it.tapHaptic(); activity.startActivity(Intent(activity, NewsActivity::class.java)) }
            }
            news.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_os_news)
                imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                setPadding(kit.dp(10), kit.dp(10), kit.dp(10), kit.dp(10))
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(kit.colors.secondary, kit.colors.accent)).apply {
                    cornerRadius = kit.dp(14).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(kit.dp(42), kit.dp(42))
            })
            val t = kit.column().apply { setPadding(kit.dp(14), 0, 0, 0) }
            t.addView(kit.text("Market news", 15f, Color.WHITE, bold = true))
            t.addView(kit.text("Updates and analysis from ${ThemeManager.appName(activity)}", 12f, Color.parseColor("#9FB0C8")))
            news.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            news.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_os_chevron)
                imageTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#7F95B4"))
                layoutParams = LinearLayout.LayoutParams(kit.dp(20), kit.dp(20))
            })
            box.addView(news)
        }

        val brokers = tenant?.brokerLinks.orEmpty()
        if (brokers.isNotEmpty()) {
            box.addView(kit.sectionLabel("Recommended brokers").apply { setPadding(side + kit.dp(4), kit.dp(18), 0, 0) })
            brokers.forEach { b ->
                val card = kit.card(14).margins()
                card.isClickable = true
                card.setOnClickListener {
                    runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(b.url))) }
                        .onFailure { UiFeedback.error(activity, "No browser available") }
                }
                card.addView(kit.row().apply {
                    val t = kit.column()
                    t.addView(kit.text(b.name, 15f, kit.colors.textPrimary, bold = true))
                    b.note?.let { t.addView(kit.text(it, 12f, kit.colors.textSecondary)) }
                    addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(kit.pill("Open account"))
                })
                box.addView(card)
            }
        }

        box.addView(kit.text(ThemeManager.disclaimer(activity), 10f, kit.colors.textSecondary).apply {
            setPadding(side + kit.dp(4), kit.dp(18), side, kit.dp(12))
        })
    }
}
