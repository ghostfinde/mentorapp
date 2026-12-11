package com.mticon.mentorapp.tenant

import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything a mentor controls about their branded app.
 *
 * Parsed from `GET tenant/config.php?code=XXXX`. Every field has a safe default
 * so an older server, or a mentor who has not filled something in, never
 * crashes the app.
 */
data class TenantConfig(
    val mentorId: Int,
    val code: String,
    val appName: String,
    val logoUrl: String?,
    val splashUrl: String?,
    val skin: String,
    val accentColor: String?,
    val backgroundColor: String?,
    val modules: Modules,
    val scannerName: String,
    val strategies: List<StrategyOption>,
    val brokerLinks: List<BrokerLink>,
    val supportWhatsapp: String?,
    val supportEmail: String?,
    val disclaimer: String,
    val scanPacks: List<ScanPack>,
    val subscriptionPlans: List<SubscriptionPlan>,
    val freeScans: Int,
    val tagline: String?,
    val updatedAt: String?,
    val layout: Layout = Layout(),
    val supportTelegram: String? = null,
    val supportDiscord: String? = null,
    val payfastCheckoutEnabled: Boolean = false
) {

    /** Look-and-layout choices the mentor makes in the portal ("Layout & style"). */
    data class Layout(
        val homeTemplate: String = "command",   // command | compact | focus
        val background: String = "landscape",   // landscape | image | aurora | stars | gradient | solid
        val cardStyle: String = "glass",        // glass | solid | outline | elevated
        val corner: String = "rounded",         // sharp | rounded | pill
        val font: String = "system",            // system | rounded | condensed | serif | mono
        val iconStyle: String = "gradient",     // gradient | outline | solid
        val motion: String = "full",            // full | reduced
        val dock: String = "floating",          // floating | classic
        val showGreeting: Boolean = true,
        val heroLabel: String = "SIGNAL CHANNEL",
        val toolsOrder: List<String> = DEFAULT_TOOLS,
        val toolLabels: Map<String, Pair<String, String>> = emptyMap(),
        val backgroundImageUrl: String? = null,
        val design: HomeDesign? = null,
        val centreImageUrl: String? = null
    ) {
        /** Corner radius multiplier applied to the design's base radii. */
        val cornerScale: Float get() = when (corner) { "sharp" -> 0.3f; "pill" -> 1.6f; else -> 1f }

        fun title(tool: String): String? = toolLabels[tool]?.first?.takeIf { it.isNotBlank() }
        fun subtitle(tool: String): String? = toolLabels[tool]?.second?.takeIf { it.isNotBlank() }

        companion object {
            val DEFAULT_TOOLS = listOf("scanner", "bot", "pulse", "academy")

            private fun pick(o: JSONObject, key: String, allowed: Set<String>, def: String): String =
                o.optString(key, def).lowercase().let { if (it in allowed) it else def }

            fun fromJson(o: JSONObject?): Layout {
                if (o == null) return Layout()
                val order = o.optJSONArray("tools_order")?.let { a ->
                    (0 until a.length()).map { a.optString(it).lowercase() }
                }?.filter { it in DEFAULT_TOOLS }?.distinct().orEmpty()
                val fullOrder = order + DEFAULT_TOOLS.filterNot { it in order }
                val labels = mutableMapOf<String, Pair<String, String>>()
                o.optJSONObject("tool_labels")?.let { l ->
                    DEFAULT_TOOLS.forEach { k ->
                        l.optJSONObject(k)?.let { e -> labels[k] = e.optString("title").take(24) to e.optString("subtitle").take(60) }
                    }
                }
                val background = pick(o, "background", setOf("landscape", "image", "aurora", "stars", "gradient", "solid"), "landscape")
                return Layout(
                    homeTemplate = pick(o, "home_template", setOf("command", "compact", "focus"), "command"),
                    background = background,
                    cardStyle = pick(o, "card_style", setOf("glass", "solid", "outline", "elevated"), "glass"),
                    corner = pick(o, "corner", setOf("sharp", "rounded", "pill"), "rounded"),
                    font = pick(o, "font", setOf("system", "rounded", "condensed", "serif", "mono"), "system"),
                    iconStyle = pick(o, "icon_style", setOf("gradient", "outline", "solid"), "gradient"),
                    motion = pick(o, "motion", setOf("full", "reduced"), "full"),
                    dock = pick(o, "dock", setOf("floating", "classic"), "floating"),
                    showGreeting = o.optBoolean("show_greeting", true),
                    heroLabel = o.optString("hero_label", "SIGNAL CHANNEL").ifBlank { "SIGNAL CHANNEL" }.take(24),
                    toolsOrder = fullOrder,
                    toolLabels = labels,
                    backgroundImageUrl = o.optNullableString("background_image_url").takeIf { background == "image" },
                    design = HomeDesign.fromKey(o.optNullableString("design")),
                    centreImageUrl = o.optNullableString("centre_image_url")
                )
            }
        }
    }

    data class Modules(
        val scanner: Boolean = true,
        val bot: Boolean = true,
        val signals: Boolean = true,
        val education: Boolean = true,
        val news: Boolean = true
    )

    /** A scanner strategy the mentor enabled. [key] is what the server's prompt table is keyed by. */
    data class StrategyOption(
        val key: String,
        val name: String,
        val emoji: String,
        val tagline: String
    )

    data class BrokerLink(
        val name: String,
        val url: String,
        val logoUrl: String?,
        val note: String?
    )

    data class ScanPack(
        val id: String,
        val name: String,
        val scans: Int,
        val priceZar: Double,
        val popular: Boolean,
        val priceUsd: Double? = null
    ) {
        val priceLabel: String get() = if (priceZar % 1.0 == 0.0) "R${priceZar.toInt()}" else "R%.2f".format(priceZar)
    }

    /** A recurring-access plan the mentor sells (unlocks signals, bot and Pair Analysis). */
    data class SubscriptionPlan(
        val id: String,
        val name: String,
        val days: Int,
        val priceZar: Double,
        val description: String?
    ) {
        val priceLabel: String get() = if (priceZar % 1.0 == 0.0) "R${priceZar.toInt()}" else "R%.2f".format(priceZar)
    }

    /** wa.me link for the mentor's support number, or null when none is set. */
    fun whatsappUrl(text: String? = null): String? {
        val digits = supportWhatsapp?.filter { it.isDigit() }?.takeIf { it.length >= 9 } ?: return null
        val intl = if (digits.startsWith("0")) "27" + digits.drop(1) else digits
        val q = text?.let { "?text=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""
        return "https://wa.me/$intl$q"
    }

    companion object {

        const val DEFAULT_DISCLAIMER =
            "Trading forex and CFDs carries a high level of risk and may not be suitable for all investors. " +
                "Nothing in this app is financial advice. Past performance does not guarantee future results."

        /** Accepts either the whole response (`{"tenant": {...}}`) or the tenant object itself. */
        fun fromJson(root: JSONObject): TenantConfig {
            val t = root.optJSONObject("tenant") ?: root
            val m = t.optJSONObject("modules") ?: JSONObject()
            return TenantConfig(
                mentorId = t.optInt("mentor_id", 0),
                code = t.optString("code", "").uppercase(),
                appName = t.optString("app_name", "").ifBlank { "MentorApp" },
                logoUrl = t.optNullableString("logo_url"),
                splashUrl = t.optNullableString("splash_url"),
                skin = t.optString("skin", "midnight").ifBlank { "midnight" },
                accentColor = t.optNullableString("accent_color")?.takeIf { isColor(it) },
                backgroundColor = t.optNullableString("background_color")?.takeIf { isColor(it) },
                modules = Modules(
                    scanner = m.optBoolean("scanner", true),
                    bot = m.optBoolean("bot", true),
                    signals = m.optBoolean("signals", true),
                    education = m.optBoolean("education", true),
                    news = m.optBoolean("news", true)
                ),
                scannerName = t.optString("scanner_name", "").ifBlank { "AI Chart Scanner" },
                strategies = parseStrategies(t.optJSONArray("strategies")),
                brokerLinks = parseBrokers(t.optJSONArray("broker_links")),
                supportWhatsapp = t.optNullableString("support_whatsapp"),
                supportEmail = t.optNullableString("support_email"),
                disclaimer = t.optString("disclaimer", "").ifBlank { DEFAULT_DISCLAIMER },
                scanPacks = parsePacks(t.optJSONArray("scan_packs")),
                subscriptionPlans = parsePlans(t.optJSONArray("subscription_plans")),
                freeScans = t.optInt("free_scans", 0),
                tagline = t.optNullableString("tagline"),
                updatedAt = t.optNullableString("updated_at"),
                layout = Layout.fromJson(t.optJSONObject("layout")),
                supportTelegram = t.optNullableString("support_telegram"),
                supportDiscord = t.optNullableString("support_discord"),
                payfastCheckoutEnabled = t.optBoolean("payfast_checkout_enabled")
            )
        }

        private fun isColor(s: String) = Regex("^#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$").matches(s)

        private fun parseStrategies(arr: JSONArray?): List<StrategyOption> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                when (val item = arr.opt(i)) {
                    is String -> StrategyOption(item, "", "", "")
                    is JSONObject -> StrategyOption(
                        key = item.optString("key").ifBlank { return@mapNotNull null },
                        name = item.optString("name"),
                        emoji = item.optString("emoji"),
                        tagline = item.optString("tagline")
                    )
                    else -> null
                }
            }
        }

        private fun parseBrokers(arr: JSONArray?): List<BrokerLink> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url").takeIf { it.startsWith("http") } ?: return@mapNotNull null
                BrokerLink(o.optString("name", "Broker"), url, o.optNullableString("logo_url"), o.optNullableString("note"))
            }
        }

        private fun parsePacks(arr: JSONArray?): List<ScanPack> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val scans = o.optInt("scans", 0).takeIf { it > 0 } ?: return@mapNotNull null
                ScanPack(
                    id = o.optString("id", i.toString()),
                    name = o.optString("name", "$scans scans"),
                    scans = scans,
                    priceZar = o.optDouble("price_zar", 0.0),
                    popular = o.optBoolean("popular", false),
                    priceUsd = o.optDouble("price_usd").takeIf { it.isFinite() && it > 0 }
                )
            }
        }

        private fun parsePlans(arr: JSONArray?): List<SubscriptionPlan> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val days = o.optInt("days", 0).takeIf { it > 0 } ?: return@mapNotNull null
                SubscriptionPlan(
                    id = o.optString("id", i.toString()),
                    name = o.optString("name", "$days days"),
                    days = days,
                    priceZar = o.optDouble("price_zar", 0.0),
                    description = o.optNullableString("description")
                )
            }
        }

        private fun JSONObject.optNullableString(key: String): String? =
            if (isNull(key)) null else optString(key, "").trim().takeIf { it.isNotEmpty() && it != "null" }
    }
}
