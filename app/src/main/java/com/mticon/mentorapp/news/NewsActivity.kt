package com.mticon.mentorapp.news

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.ui.ScreenKit
import kotlinx.coroutines.launch
import org.json.JSONArray

/**
 * Market news and updates the mentor posts from their dashboard
 * (the "news" module). Cached for offline reading.
 */
class NewsActivity : AppCompatActivity() {

    data class NewsItem(
        val id: Int,
        val title: String,
        val body: String,
        val imageUrl: String?,
        val linkUrl: String?,
        val category: String,
        val impact: String?,
        val createdAt: String
    )

    private lateinit var kit: ScreenKit
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        val col = kit.scaffold(this, "Market News", "From ${ThemeManager.appName(this)}")
        list = kit.column()
        col.addView(list)
        render(loadCache())
        refresh()
    }

    private fun refresh() {
        if (list.childCount == 0) list.addView(kit.spinner().apply {
            layoutParams = LinearLayout.LayoutParams(kit.dp(40), kit.dp(40)).apply { topMargin = kit.dp(40); gravity = android.view.Gravity.CENTER_HORIZONTAL }
        })
        lifecycleScope.launch {
            try {
                val json = ApiClient.get(this@NewsActivity, ApiConfig.NEWS_LIST)
                val arr = json.optJSONArray("news") ?: JSONArray()
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
                render(parse(arr))
            } catch (e: Exception) {
                if (loadCache().isEmpty()) {
                    list.removeAllViews()
                    list.addView(kit.emptyState("Couldn't load news", e.message ?: "Check your connection and try again."))
                }
            }
        }
    }

    private fun loadCache(): List<NewsItem> =
        runCatching { parse(JSONArray(getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY, "[]"))) }.getOrDefault(emptyList())

    private fun parse(arr: JSONArray): List<NewsItem> = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        NewsItem(
            id = o.optInt("id"),
            title = o.optString("title"),
            body = o.optString("body"),
            imageUrl = ApiConfig.uploadUrl(o.optString("image_url").takeIf { it.isNotBlank() && it != "null" }),
            linkUrl = o.optString("link_url").takeIf { it.startsWith("http") },
            category = o.optString("category", "update"),
            impact = o.optString("impact").takeIf { it.isNotBlank() && it != "null" },
            createdAt = o.optString("created_at")
        )
    }

    private fun render(items: List<NewsItem>) {
        list.removeAllViews()
        if (items.isEmpty()) {
            list.addView(kit.emptyState("No news yet", "Your mentor's market updates will appear here."))
            return
        }
        items.forEach { n ->
            val card = kit.card()
            val top = kit.row()
            top.addView(kit.pill(n.category.uppercase()))
            n.impact?.let {
                top.addView(View(this), LinearLayout.LayoutParams(kit.dp(6), 1))
                val color = when (it.lowercase()) {
                    "high" -> android.graphics.Color.parseColor("#FF5252")
                    "medium" -> android.graphics.Color.parseColor("#FFB300")
                    else -> android.graphics.Color.parseColor("#90A4AE")
                }
                top.addView(kit.pill("${it.uppercase()} IMPACT", color))
            }
            card.addView(top)
            card.addView(kit.text(n.title, 16f, kit.colors.textPrimary, bold = true).apply { setPadding(0, kit.dp(8), 0, 0) })
            card.addView(kit.text(n.createdAt, 11f, kit.colors.textSecondary))
            n.imageUrl?.let { url ->
                val iv = ImageView(this).apply {
                    adjustViewBounds = true
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, kit.dp(170)).apply { topMargin = kit.dp(8) }
                }
                card.addView(iv)
                runCatching { Glide.with(this).load(url).into(iv) }
            }
            card.addView(kit.text(n.body, 14f, kit.colors.textSecondary).apply { setPadding(0, kit.dp(8), 0, 0) })
            n.linkUrl?.let { url ->
                card.addView(kit.text("Read more →", 13f, kit.colors.primary, bold = true).apply {
                    setPadding(0, kit.dp(10), 0, 0)
                    setOnClickListener { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
                })
            }
            list.addView(card)
        }
    }

    companion object {
        private const val PREFS = "mentorapp_news"
        private const val KEY = "news_json"
    }
}
