package com.mticon.mentorapp.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.MainActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.lessons.LessonDetailActivity
import com.mticon.mentorapp.lessons.data.LessonRepository
import com.mticon.mentorapp.news.NewsActivity
import com.mticon.mentorapp.store.ScanStoreActivity
import com.mticon.mentorapp.tenant.HomeDesign
import com.mticon.mentorapp.tenant.TenantConfig
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.utils.UiStyle
import com.mticon.mentorapp.utils.tapHaptic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Content used by the home designs. It opens the app's existing feature screens. */
class HomeDesignContent(private val activity: MainActivity) {
    private val shortcuts = activity.findViewById<LinearLayout>(R.id.home_quick_actions)
    private val learning = activity.findViewById<LinearLayout>(R.id.home_featured_lesson)
    private val updates = activity.findViewById<LinearLayout>(R.id.home_updates)

    private val featuredLesson by lazy {
        val lessons = LessonRepository(activity)
        runCatching {
            lessons.curriculum().modules.asSequence().flatMap { it.lessons.asSequence() }
                .firstOrNull { lessons.hasLesson(it.id) }
        }.getOrNull()
    }

    private var newsJob: Job? = null
    private var newsMentor: String? = null
    private var lastRefresh = 0L
    private var headlines: List<String> = emptyList()

    fun bind(tenant: TenantConfig?, design: HomeDesign?) {
        val modules = tenant?.modules ?: TenantConfig.Modules()
        val kit = ScreenKit(activity)
        shortcuts.removeAllViews()
        learning.removeAllViews()
        shortcuts.visibility = View.GONE
        learning.visibility = View.GONE

        val newsCode = tenant?.code?.takeIf { design != null && modules.news }
        if (newsCode != newsMentor) {
            newsJob?.cancel()
            newsJob = null
            headlines = emptyList()
            lastRefresh = 0L
            newsMentor = newsCode
        }
        if (design == null) {
            updates.visibility = View.GONE
            return
        }

        val actions = buildList<Pair<Int, () -> Unit>> {
            if (modules.scanner && design == HomeDesign.WELCOME) {
                add(R.string.design_scan_chart to { activity.findViewById<View>(R.id.cardAiChartScan).performClick() })
            }
            if (modules.education) {
                add(R.string.design_lessons to { activity.findViewById<View>(R.id.cardLearnForex).performClick() })
            }
            if (modules.scanner) {
                add(R.string.design_ai_tokens to { activity.startActivity(Intent(activity, ScanStoreActivity::class.java)) })
            }
            if (!tenant?.subscriptionPlans.isNullOrEmpty()) {
                add(R.string.design_subscriptions to { activity.openSubscriptionActivity() })
            }
        }
        if (actions.isNotEmpty()) {
            shortcuts.visibility = View.VISIBLE
            shortcuts.addView(kit.column().apply {
                layoutParams = margins(kit, design)
                background = supportingSurface(design)
                val shortcutInk = if (design == HomeDesign.SMART) kit.colors.textSecondary else CARD_SECONDARY
                val columns = if (activity.resources.configuration.screenWidthDp >= 390 &&
                    activity.resources.configuration.fontScale <= 1.1f) actions.size else 2
                actions.chunked(columns).forEach { row ->
                    addView(kit.row().apply {
                        row.forEach { (label, open) ->
                            addView(kit.text(activity.getString(label), 13f, shortcutInk).apply {
                                setPadding(kit.dp(6), kit.dp(6), kit.dp(6), kit.dp(6))
                                minHeight = kit.dp(48)
                                gravity = Gravity.CENTER
                                setFeedback(design)
                                isFocusable = true
                                setOnClickListener { it.tapHaptic(); open() }
                            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        }
                    })
                }
            })
        }

        val featured = if (modules.education && design != HomeDesign.DASHBOARD) featuredLesson else null
        if (featured != null) {
            learning.visibility = View.VISIBLE
            val label = activity.getString(R.string.design_featured_lesson)
            val openLesson = {
                activity.startActivity(Intent(activity, LessonDetailActivity::class.java)
                    .putExtra(LessonDetailActivity.EXTRA_LESSON_ID, featured.id))
            }
            val view = if (design == HomeDesign.LIBRARY) {
                lessonCover(kit, design, label, featured.title, openLesson)
            } else {
                supportingRow(kit, design, label, featured.title, openLesson)
            }
            learning.addView(view)
        }

        renderUpdates(kit, design, modules.news)
        if (newsCode != null && newsJob?.isActive != true &&
            (lastRefresh == 0L || SystemClock.elapsedRealtime() - lastRefresh >= 60_000L)
        ) {
            lastRefresh = SystemClock.elapsedRealtime()
            newsJob = activity.lifecycleScope.launch {
                try {
                    val news = ApiClient.get(activity, ApiConfig.NEWS_LIST, mapOf("limit" to "2")).optJSONArray("news")
                    if (newsMentor != newsCode || TenantRepository.mentorCode(activity) != newsCode) return@launch
                    headlines = (0 until minOf(news?.length() ?: 0, 2)).mapNotNull { index ->
                        news?.optJSONObject(index)?.optString("title")?.takeIf(String::isNotBlank)
                    }
                    ThemeManager.layout(activity).design?.let { renderUpdates(ScreenKit(activity), it, true) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep the existing headlines while the news feed is unavailable.
                }
            }
        }
    }

    private fun renderUpdates(kit: ScreenKit, design: HomeDesign, enabled: Boolean) {
        updates.removeAllViews()
        updates.visibility = if (enabled) View.VISIBLE else View.GONE
        if (!enabled) return
        val label = activity.getString(R.string.design_mentor_updates)
        val openUpdates = { activity.startActivity(Intent(activity, NewsActivity::class.java)) }
        val viewUpdates = activity.getString(R.string.design_view_updates)
        if (design != HomeDesign.COMMUNITY) {
            updates.addView(supportingRow(kit, design, label, headlines.firstOrNull() ?: viewUpdates, openUpdates))
            return
        }
        updates.addView(panel(kit, design, 20).apply {
            addView(heading(kit, design, label, 25f).apply { gravity = Gravity.CENTER })
            if (headlines.isEmpty()) {
                addView(kit.text(activity.getString(R.string.design_no_updates), 13f, CARD_SECONDARY).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, kit.dp(8), 0, 0)
                })
            }
            for (headline in headlines) {
                val title = kit.text(headline, 16f, Color.WHITE, bold = true).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }
                addView(kit.row().apply {
                    minimumHeight = kit.dp(51)
                    setPadding(kit.dp(12), kit.dp(8), kit.dp(12), kit.dp(8))
                    background = HomeStyler.glass(activity, 10f, 0.26f)
                    addView(View(activity).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(kit.colors.primary)
                        }
                    }, LinearLayout.LayoutParams(kit.dp(7), kit.dp(7)).apply { marginEnd = kit.dp(10) })
                    addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = kit.dp(8)
                })
            }
            addView(kit.text(viewUpdates, 13f, CARD_SECONDARY).apply {
                setPadding(0, kit.dp(12), 0, 0)
                gravity = Gravity.CENTER
            })
            isFocusable = true
            setOnClickListener { it.tapHaptic(); openUpdates() }
        })
    }

    private fun lessonCover(
        kit: ScreenKit, design: HomeDesign, label: String, title: String, open: () -> Unit
    ): LinearLayout = panel(kit, design, 23).apply {
        val ink = 0xFF243128.toInt()
        val secondary = 0xFF4C5750.toInt()
        val tint = ColorUtils.blendARGB(0xFFF4EFE5.toInt(), kit.colors.primary, 0.08f)
        gravity = Gravity.CENTER_HORIZONTAL
        background = GradientDrawable().apply {
            cornerRadius = kit.dpf(design.tileRadius)
            setColor(tint)
        }
        addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_os_academy)
            imageTintList = ColorStateList.valueOf(ink)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(kit.dp(12), kit.dp(12), kit.dp(12), kit.dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ColorUtils.blendARGB(tint, kit.colors.primary, 0.17f))
            }
        }, LinearLayout.LayoutParams(kit.dp(48), kit.dp(48)).apply { bottomMargin = kit.dp(14) })
        addView(kit.text(label, 12f, secondary, bold = true, gravity = Gravity.CENTER))
        addView(heading(kit, design, title, 29f).apply {
            gravity = Gravity.CENTER
            setTextColor(ink)
        })
        addView(kit.text(activity.getString(R.string.design_open_lesson), 13f, secondary, gravity = Gravity.CENTER).apply {
            setPadding(0, kit.dp(8), 0, 0)
        })
        isFocusable = true
        setOnClickListener { it.tapHaptic(); open() }
    }

    private fun supportingRow(
        kit: ScreenKit, design: HomeDesign, label: String, detail: String, open: () -> Unit
    ): LinearLayout = kit.row().apply {
        layoutParams = margins(kit, design)
        setPadding(kit.dp(12), kit.dp(8), kit.dp(12), kit.dp(8))
        minimumHeight = kit.dp(48)
        background = supportingSurface(design)
        val detailInk = if (design == HomeDesign.SMART) kit.colors.textSecondary else CARD_SECONDARY
        setFeedback(design)
        addView(kit.column().apply {
            addView(kit.text(label, 13f, Color.WHITE, bold = true))
            addView(kit.text(detail, 12f, detailInk).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_os_chevron)
            imageTintList = ColorStateList.valueOf(detailInk)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(kit.dp(18), kit.dp(18)))
        isFocusable = true
        setOnClickListener { it.tapHaptic(); open() }
    }

    private fun supportingSurface(design: HomeDesign) = if (design == HomeDesign.SMART) {
        HomeStyler.surface(activity, 12f)
    } else {
        HomeStyler.glass(activity, 12f, 0.13f, 0f)
    }

    private fun View.setFeedback(design: HomeDesign) {
        if (design == HomeDesign.SMART) {
            HomeStyler.smartFeedback(this, resources.displayMetrics.density * 12f)
            return
        }
        val value = android.util.TypedValue()
        if (activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)) {
            foreground = androidx.core.content.ContextCompat.getDrawable(activity, value.resourceId)
        }
    }

    private fun panel(kit: ScreenKit, design: HomeDesign, padding: Int): LinearLayout = kit.card(padding).apply {
        layoutParams = margins(kit, design)
        background = HomeStyler.designSurface(activity, design.tileRadius)
    }

    private fun margins(kit: ScreenKit, design: HomeDesign) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            val side = kit.dp(16)
            setMargins(side, kit.dp(design.gap * 2), side, 0)
        }

    private companion object {
        val CARD_SECONDARY = Color.rgb(214, 226, 234)
    }
}

internal fun HomeDesign.headingTypeface(context: android.content.Context): Typeface =
    Typeface.create(UiStyle.typeStyle(context).family ?: headingFamily, Typeface.BOLD)

private fun heading(kit: ScreenKit, design: HomeDesign, text: String, size: Float): TextView =
    kit.text(text, size, Color.WHITE, bold = true).apply {
        typeface = design.headingTypeface(context)
        accessibilityHeadingCompat()
    }

private fun TextView.accessibilityHeadingCompat() {
    androidx.core.view.ViewCompat.setAccessibilityHeading(this, true)
}
