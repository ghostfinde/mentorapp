package com.mticon.mentorapp.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.mticon.mentorapp.R
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.UiStyle
import com.mticon.mentorapp.utils.tapHaptic

/**
 * Builds themed screens in code for the MentorApp-specific screens, so every
 * colour comes from the active skin and mentor brand at runtime.
 */
class ScreenKit(val context: Context) {

    val colors = ThemeHelper.colors(context)
    private val pal get() = colors
    private val density = context.resources.displayMetrics.density

    fun dp(v: Int): Int = (v * density).toInt()
    fun dpf(v: Float): Float = v * density

    /** A full screen: header (back + title) above a scrolling column. Returns the column. */
    fun scaffold(
        activity: Activity,
        title: String,
        subtitle: String? = null,
        scroll: Boolean = true,
        onBack: (() -> Unit)? = { activity.onBackPressedCompat() }
    ): LinearLayout {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(header(title, subtitle, onBack))

        val column = column().apply { setPadding(dp(16), dp(8), dp(16), dp(32)) }
        if (scroll) {
            val sv = ScrollView(activity).apply {
                isFillViewport = true
                addView(column)
            }
            root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            root.addView(column, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        // Mentor OS backdrop behind every screen built with the kit.
        val stage = FrameLayout(activity)
        stage.addView(com.mticon.mentorapp.views.AuroraView(activity), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        stage.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        activity.setContentView(stage)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = bars.top, bottom = bars.bottom)
            insets
        }
        UiStyle.applyTypeface(root)
        return column
    }

    fun header(title: String, subtitle: String?, onBack: (() -> Unit)?): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(10), dp(16), dp(10))
        }
        if (onBack != null) {
            bar.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_arrow_back)
                imageTintList = ColorStateList.valueOf(colors.primary)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                contentDescription = context.getString(R.string.cd_back)
                setOnClickListener { it.tapHaptic(); onBack() }
            }, LinearLayout.LayoutParams(dp(44), dp(44)))
        }
        val texts = column()
        texts.addView(text(title, 20f, colors.textPrimary, bold = true))
        if (subtitle != null) texts.addView(text(subtitle, 12f, colors.textSecondary))
        bar.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(4)
        })
        return bar
    }

    fun column(): LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun row(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun text(
        value: CharSequence,
        sizeSp: Float = 14f,
        color: Int = colors.textPrimary,
        bold: Boolean = false,
        gravity: Int = Gravity.START
    ): TextView = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        this.gravity = gravity
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
    }

    fun sectionLabel(value: String): TextView = text(value.uppercase(), 11f, colors.textSecondary, bold = true).apply {
        letterSpacing = 0.1f
        setPadding(dp(4), dp(18), 0, dp(8))
    }

    /** A rounded surface in the skin's card colour. */
    fun card(padding: Int = 16): LinearLayout = column().apply {
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        background = cardDrawable()
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        }
    }

    fun cardDrawable(stroke: Int? = null): GradientDrawable {
        val l = com.mticon.mentorapp.tenant.ThemeManager.layout(context)
        val r = dpf(20f * l.cornerScale)
        return GradientDrawable().apply {
            cornerRadius = r
            when (l.cardStyle) {
                "solid" -> setColor(pal.cardBackground)
                "elevated" -> setColor(ThemeHelper.lightenColor(pal.cardBackground, 0.08f))
                "outline" -> setColor(Color.TRANSPARENT)
                else -> setColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.07f))
            }
            val defStroke = if (l.cardStyle == "outline") ThemeHelper.adjustColorAlpha(pal.primary, 0.55f)
                else ThemeHelper.adjustColorAlpha(ThemeHelper.lightenColor(pal.primary, 0.3f), 0.18f)
            setStroke(dp(1), stroke ?: defStroke)
        }
    }

    /** Primary action button in the skin's button shape. */
    fun button(label: String, filled: Boolean = true, onClick: (View) -> Unit): TextView {
        val shape = UiStyle.buttonShape(context)
        return text(label, 15f, Color.WHITE, bold = true, gravity = Gravity.CENTER).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            if (filled) {
                background = shape.background(context) ?: GradientDrawable().apply {
                    cornerRadius = dpf(14f)
                    setColor(pal.primary)
                }
                setTextColor(shape.textColor(context))
            } else {
                background = GradientDrawable().apply {
                    cornerRadius = dpf(shape.cornerDp?.coerceAtMost(28f) ?: 14f)
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), ThemeHelper.adjustColorAlpha(pal.primary, 0.7f))
                }
                setTextColor(colors.primary)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { it.tapHaptic(); onClick(it) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        }
    }

    fun input(hint: String, type: Int = InputType.TYPE_CLASS_TEXT): EditText = EditText(context).apply {
        this.hint = hint
        inputType = type
        setTextColor(colors.textPrimary)
        setHintTextColor(ThemeHelper.adjustColorAlpha(colors.textSecondary, 0.6f))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply {
            cornerRadius = dpf(12f)
            setColor(ThemeHelper.darkenColor(pal.cardBackground, 0.8f))
            setStroke(dp(1), ThemeHelper.adjustColorAlpha(pal.primary, 0.4f))
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        }
    }

    /** Label on the left, value/control on the right; whole row clickable when [onClick] is set. */
    fun settingRow(title: String, summary: String?, trailing: View? = null, onClick: ((View) -> Unit)? = null): LinearLayout {
        val r = row().apply {
            setPadding(dp(4), dp(12), dp(4), dp(12))
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { it.tapHaptic(); onClick(it) }
                val out = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)
                foreground = context.getDrawable(out.resourceId)
            }
        }
        val texts = column()
        texts.addView(text(title, 15f, colors.textPrimary))
        if (summary != null) texts.addView(text(summary, 12f, colors.textSecondary).apply { tag = "summary" })
        r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (trailing != null) r.addView(trailing)
        return r
    }

    fun divider(): View = View(context).apply {
        setBackgroundColor(ThemeHelper.adjustColorAlpha(Color.WHITE, 0.07f))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    }

    fun pill(value: String, color: Int = colors.primary): TextView = text(value, 11f, color, bold = true).apply {
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = GradientDrawable().apply {
            cornerRadius = dpf(999f)
            setColor(ThemeHelper.adjustColorAlpha(color, 0.16f))
            setStroke(dp(1), ThemeHelper.adjustColorAlpha(color, 0.5f))
        }
    }

    fun spinner(): ProgressBar = ProgressBar(context).apply {
        indeterminateTintList = ColorStateList.valueOf(colors.primary)
    }

    /** Centered empty-state block. */
    fun emptyState(title: String, body: String): LinearLayout = column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24), dp(48), dp(24), dp(48))
        addView(text(title, 17f, colors.textPrimary, bold = true, gravity = Gravity.CENTER))
        addView(text(body, 13f, colors.textSecondary, gravity = Gravity.CENTER).apply { setPadding(0, dp(6), 0, 0) })
    }

    fun space(heightDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(heightDp))
    }

    fun overlayLoader(parent: FrameLayout): View = FrameLayout(context).apply {
        setBackgroundColor(ThemeHelper.adjustColorAlpha(Color.BLACK, 0.5f))
        isClickable = true
        addView(spinner(), FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        visibility = View.GONE
        parent.addView(this, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}

@Suppress("DEPRECATION")
fun Activity.onBackPressedCompat() {
    if (this is androidx.activity.ComponentActivity) onBackPressedDispatcher.onBackPressed() else onBackPressed()
}
