package com.mticon.mentorapp.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.cardview.widget.CardView
import com.mticon.mentorapp.R
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.utils.AppSkin
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.UiStyle
import com.mticon.mentorapp.utils.tapHaptic

private fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/**
 * The five-skin gallery in Profile. Each tile is a miniature painted from the
 * skin's own palette, so it can never drift from the real result.
 */
object SkinGalleryBinder {

    fun bind(activity: Activity, onPicked: (AppSkin) -> Unit) = refresh(activity, onPicked)

    fun refresh(activity: Activity, onPicked: (AppSkin) -> Unit) {
        val grid = activity.findViewById<GridLayout>(R.id.gridAppSkins) ?: return
        grid.removeAllViews()
        val active = ThemeManager.activeSkin(activity)
        val untouched = !UiStyle.hasOverrides(activity)
        val mentorSkin = TenantRepository.current(activity)?.skin?.let { AppSkin.fromKey(it) }

        AppSkin.values().forEach { skin ->
            val p = skin.palette
            val selected = skin == active && untouched
            val tile = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(activity.dp(12), activity.dp(12), activity.dp(12), activity.dp(12))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.parseColor(p.backgroundGradientStart), Color.parseColor(p.backgroundColor))
                ).apply {
                    cornerRadius = activity.dp(14).toFloat()
                    setStroke(
                        activity.dp(if (selected) 2 else 1),
                        if (selected) Color.parseColor(p.primaryColor) else Color.parseColor("#33FFFFFF")
                    )
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    it.tapHaptic()
                    ThemeManager.setUserSkin(activity, skin)
                    UiStyle.clearOverrides(activity)
                    ThemeHelper.saveThemeKeyOnly(activity, skin.paletteKey!!)
                    onPicked(skin)
                }
            }

            // Mini "card" with a mini "button"
            val mini = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(activity.dp(8), activity.dp(8), activity.dp(8), activity.dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = activity.dp(8).toFloat()
                    setColor(Color.parseColor(p.cardBackgroundColor))
                }
            }
            mini.addView(TextView(activity).apply {
                text = activity.getString(R.string.style_swatch_sample)
                setTextColor(Color.parseColor(p.textPrimaryColor))
                textSize = 14f
            })
            mini.addView(View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(14)).apply {
                    topMargin = activity.dp(6)
                }
                background = GradientDrawable().apply {
                    cornerRadius = activity.dp(skin.button.cornerDp?.toInt()?.coerceAtMost(7) ?: 4).toFloat()
                    if (skin.button == UiStyle.ButtonShape.NEON || skin.button == UiStyle.ButtonShape.GLASS) {
                        setStroke(activity.dp(1), Color.parseColor(p.primaryColor))
                        setColor(Color.TRANSPARENT)
                    } else {
                        setColor(Color.parseColor(p.primaryColor))
                    }
                }
            })
            tile.addView(mini)

            tile.addView(TextView(activity).apply {
                text = skin.skinName + if (skin == mentorSkin) "  ★" else ""
                setTextColor(Color.WHITE)
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, activity.dp(8), 0, 0)
            })
            tile.addView(TextView(activity).apply {
                text = skin.tagline
                setTextColor(Color.parseColor(p.textSecondaryColor))
                textSize = 10f
            })

            val lp = GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(activity.dp(4), activity.dp(4), activity.dp(4), activity.dp(4))
            }
            grid.addView(tile, lp)
        }
    }
}

/** The fine-tune rows: one chip per value on each style axis. */
object StylePickerBinder {

    fun bind(activity: Activity, onChanged: (String) -> Unit) {
        activity.findViewById<View>(R.id.btnResetStyle)?.setOnClickListener {
            it.tapHaptic()
            UiStyle.clearOverrides(activity)
            ThemeHelper.clearSavedThemeKey(activity)
            ThemeManager.setMentorBranding(activity, true)
            onChanged(activity.getString(R.string.style_reset_done))
        }
        rebuildAll(activity, onChanged)
    }

    fun rebuildAll(activity: Activity, onChanged: (String) -> Unit) {
        row(activity, R.id.rowButtonStyles, "button", UiStyle.ButtonShape.values(), UiStyle.buttonShape(activity), { it.label }, onChanged)
        row(activity, R.id.rowSurfaceStyles, "surface", UiStyle.SurfaceStyle.values(), UiStyle.surfaceStyle(activity), { it.label }, onChanged)
        row(activity, R.id.rowNavStyles, "nav", UiStyle.NavStyle.values(), UiStyle.navStyle(activity), { it.label }, onChanged)
        row(activity, R.id.rowTypeStyles, "type", UiStyle.TypeStyle.values(), UiStyle.typeStyle(activity), { it.label }, onChanged)
        row(activity, R.id.rowMotionStyles, "motion", UiStyle.MotionStyle.values(), UiStyle.motionStyle(activity), { it.label }, onChanged)
        row(activity, R.id.rowDensityStyles, "density", UiStyle.UiDensity.values(), UiStyle.density(activity), { it.label }, onChanged)
    }

    private fun <E : Enum<E>> row(
        activity: Activity,
        rowId: Int,
        axis: String,
        values: Array<E>,
        current: E,
        label: (E) -> String,
        onChanged: (String) -> Unit
    ) {
        val row = activity.findViewById<LinearLayout>(rowId) ?: return
        row.removeAllViews()
        val c = ThemeHelper.colors(activity)
        values.forEach { value ->
            val on = value == current
            row.addView(TextView(activity).apply {
                text = label(value)
                textSize = 12f
                setTextColor(if (on) Color.WHITE else Color.parseColor("#B0BEC5"))
                setPadding(activity.dp(14), activity.dp(8), activity.dp(14), activity.dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = activity.dp(12).toFloat()
                    setColor(if (on) ThemeHelper.adjustColorAlpha(c.primary, 0.35f) else Color.parseColor("#10FFFFFF"))
                    setStroke(activity.dp(1), if (on) c.primary else Color.parseColor("#22FFFFFF"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = activity.dp(8) }
                setOnClickListener {
                    it.tapHaptic()
                    UiStyle.setAxis(activity, axis, value)
                    onChanged(activity.getString(R.string.style_applied, label(value)))
                }
            })
        }
    }
}

/**
 * Share codes ("MA-xxxxx") that reproduce a look on another phone, and the
 * "Use my mentor's branding" switch.
 */
object SkinSharing {

    private const val PREFIX = "MA-"

    fun bindShareCode(activity: Activity, onApplied: () -> Unit) {
        refreshShareCode(activity)
        activity.findViewById<View>(R.id.btnCopySkinCode)?.setOnClickListener {
            val code = encode(activity)
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Skin code", code))
            UiFeedback.success(activity, activity.getString(R.string.skin_code_copied))
        }
        activity.findViewById<View>(R.id.btnEnterSkinCode)?.setOnClickListener {
            val input = EditText(activity).apply {
                hint = activity.getString(R.string.skin_code_hint).replace("ITB-", PREFIX)
                filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(16))
                gravity = Gravity.CENTER
            }
            AlertDialog.Builder(activity)
                .setTitle(R.string.skin_code_enter)
                .setView(input)
                .setNegativeButton(R.string.bot_cancel, null)
                .setPositiveButton(R.string.bot_ok) { _, _ ->
                    if (decode(activity, input.text.toString())) {
                        onApplied()
                        UiFeedback.success(activity, activity.getString(R.string.skin_code_ok))
                    } else {
                        UiFeedback.error(activity, activity.getString(R.string.skin_code_bad))
                    }
                }
                .show()
        }
    }

    fun refreshShareCode(activity: Activity) {
        activity.findViewById<TextView>(R.id.tvSkinCode)?.text = encode(activity)
    }

    fun bindMentorBranding(activity: Activity) {
        val row = activity.findViewById<View>(R.id.rowMentorBranding) ?: return
        val state = activity.findViewById<TextView>(R.id.tvMentorBrandingState)
        val hasMentor = TenantRepository.current(activity) != null
        row.visibility = if (hasMentor) View.VISIBLE else View.GONE
        fun render() {
            val on = ThemeManager.mentorBranding(activity)
            state?.text = activity.getString(if (on) R.string.mentor_branding_on else R.string.mentor_branding_off)
            state?.setTextColor(if (on) ThemeHelper.colors(activity).primary else Color.parseColor("#90A4AE"))
        }
        render()
        row.setOnClickListener {
            it.tapHaptic()
            val turnOn = !ThemeManager.mentorBranding(activity)
            ThemeManager.setMentorBranding(activity, turnOn)
            if (turnOn) {
                UiStyle.clearOverrides(activity)
                ThemeHelper.clearSavedThemeKey(activity)
            }
            activity.recreate()
        }
    }

    /** Skin index + one digit per axis, base-36. */
    private fun encode(context: Context): String {
        val digits = listOf(
            ThemeManager.activeSkin(context).ordinal,
            UiStyle.buttonShape(context).ordinal,
            UiStyle.surfaceStyle(context).ordinal,
            UiStyle.navStyle(context).ordinal,
            UiStyle.typeStyle(context).ordinal,
            UiStyle.motionStyle(context).ordinal,
            UiStyle.density(context).ordinal
        )
        return PREFIX + digits.joinToString("") { it.toString(36) }.uppercase()
    }

    private fun decode(context: Context, raw: String): Boolean {
        val body = raw.trim().uppercase().removePrefix(PREFIX).removePrefix("ITB-")
        if (body.length != 7) return false
        val d = body.map { it.toString().toIntOrNull(36) ?: return false }
        val skin = AppSkin.values().getOrNull(d[0]) ?: return false
        val button = UiStyle.ButtonShape.values().getOrNull(d[1]) ?: return false
        val surface = UiStyle.SurfaceStyle.values().getOrNull(d[2]) ?: return false
        val nav = UiStyle.NavStyle.values().getOrNull(d[3]) ?: return false
        val type = UiStyle.TypeStyle.values().getOrNull(d[4]) ?: return false
        val motion = UiStyle.MotionStyle.values().getOrNull(d[5]) ?: return false
        val density = UiStyle.UiDensity.values().getOrNull(d[6]) ?: return false

        ThemeManager.setUserSkin(context, skin)
        ThemeHelper.saveThemeKeyOnly(context, skin.paletteKey!!)
        UiStyle.clearOverrides(context)
        if (button != skin.button) UiStyle.setAxis(context, "button", button)
        if (surface != skin.surface) UiStyle.setAxis(context, "surface", surface)
        if (nav != skin.nav) UiStyle.setAxis(context, "nav", nav)
        if (type != skin.type) UiStyle.setAxis(context, "type", type)
        if (motion != skin.motion) UiStyle.setAxis(context, "motion", motion)
        if (density != skin.density) UiStyle.setAxis(context, "density", density)
        return true
    }
}

/**
 * Gives the home screen's header card the active skin's hero treatment:
 * a gradient from the primary colour into the background. Idempotent.
 */
object HeroStyler {

    fun apply(activity: Activity) {
        val header = activity.findViewById<CardView>(R.id.header_card) ?: return
        val c = ThemeHelper.colors(activity)
        val skin = ThemeManager.activeSkin(activity)
        if (skin == AppSkin.CARBON) {
            header.setCardBackgroundColor(c.cardBackground)
            return
        }
        header.setCardBackgroundColor(Color.TRANSPARENT)
        val target = header.getChildAt(0) ?: return
        target.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                ThemeHelper.adjustColorAlpha(c.primary, 0.55f),
                ThemeHelper.darkenColor(c.secondary, 0.35f),
                c.cardBackground
            )
        ).apply { cornerRadius = header.radius }
    }
}
