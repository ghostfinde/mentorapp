package com.mticon.mentorapp.tenant.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.mticon.mentorapp.PermissionActivity
import com.mticon.mentorapp.MainActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.ai.ScanManager
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.messages.MessageCache
import com.mticon.mentorapp.tenant.TenantConfig
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.ui.ScreenKit
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.confirmHaptic
import kotlinx.coroutines.launch

/**
 * First launch (and "Change mentor"): the student enters their mentor's code.
 * On success the whole app re-brands to that mentor.
 */
class MentorCodeActivity : AppCompatActivity() {

    private lateinit var kit: ScreenKit
    private lateinit var input: android.widget.EditText
    private lateinit var button: TextView
    private lateinit var error: TextView
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kit = ScreenKit(this)
        val changing = intent.getBooleanExtra(EXTRA_CHANGING, false)

        val root = ScrollView(this).apply { isFillViewport = true }
        val col = kit.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(kit.dp(28), kit.dp(48), kit.dp(28), kit.dp(32))
        }
        root.addView(col)
        val stage = android.widget.FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#070B14")) }
        stage.addView(com.mticon.mentorapp.views.AuroraView(this), android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        stage.addView(root)
        setContentView(stage)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.updatePadding(top = bars.top, bottom = bars.bottom)
            insets
        }

        if (changing) {
            col.addView(kit.text("← Back", 14f, Color.parseColor("#60A5FA")).apply {
                setOnClickListener { finish() }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            })
        }

        col.addView(android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(kit.dp(180), kit.dp(180)).apply { topMargin = kit.dp(8) }
            addView(com.mticon.mentorapp.views.OrbitView(context).apply { active = true },
                android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(ImageView(context).apply { setImageResource(R.drawable.app_logo) },
                android.widget.FrameLayout.LayoutParams(kit.dp(84), kit.dp(84), Gravity.CENTER))
        })
        col.addView(kit.text(if (changing) "Change mentor" else "Welcome", 28f, Color.WHITE, bold = true, gravity = Gravity.CENTER).apply {
            setPadding(0, kit.dp(20), 0, 0)
        })
        col.addView(kit.text(
            "Enter the code your mentor gave you. Your app will load their scanner, lessons, signals and look.",
            15f, Color.parseColor("#9FB3D1"), gravity = Gravity.CENTER
        ).apply { setPadding(0, kit.dp(8), 0, kit.dp(28)) })

        if (intent.getBooleanExtra(EXTRA_REVOKED, false)) {
            col.addView(kit.text(
                "Your previous mentor's app is no longer available. Enter a new mentor code to continue.",
                13f, Color.parseColor("#FFB300"), gravity = Gravity.CENTER
            ).apply { setPadding(0, 0, 0, kit.dp(16)) })
        }

        input = kit.input("MENTOR CODE").apply {
            gravity = Gravity.CENTER
            textSize = 22f
            letterSpacing = 0.2f
            filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(20))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, action, event ->
                if (action == EditorInfo.IME_ACTION_GO || event?.keyCode == KeyEvent.KEYCODE_ENTER) { submit(); true } else false
            }
            intent.data?.getQueryParameter("code")?.let { setText(it) }
        }
        col.addView(input)

        error = kit.text("", 13f, Color.parseColor("#FF6B81"), gravity = Gravity.CENTER).apply {
            visibility = View.GONE
            setPadding(0, kit.dp(10), 0, 0)
        }
        col.addView(error)

        button = kit.button("Continue") { submit() }
        col.addView(button)

        col.addView(kit.text(
            "Don't have a code? Ask your mentor — it's on their MentorApp dashboard.",
            12f, Color.parseColor("#7F95A8"), gravity = Gravity.CENTER
        ).apply { setPadding(0, kit.dp(24), 0, 0) })

        input.requestFocus()
    }

    private fun submit() {
        if (busy) return
        val code = input.text.toString()
        if (TenantRepository.normalise(code).length < 3) {
            showError("Enter the code your mentor gave you.")
            return
        }
        busy = true
        error.visibility = View.GONE
        button.text = "Checking…"
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)

        val previous = TenantRepository.mentorCode(this)
        lifecycleScope.launch {
            when (val r = TenantRepository.join(this@MentorCodeActivity, code)) {
                is TenantRepository.Result.Success -> {
                    if (previous != null && previous != r.config.code) onMentorChanged()
                    button.confirmHaptic()
                    confirm(r.config)
                }
                is TenantRepository.Result.InvalidCode -> showError(r.message)
                is TenantRepository.Result.Offline -> showError("You're offline. Connect to the internet and try again.")
                is TenantRepository.Result.Failure -> showError(r.message)
            }
            busy = false
            button.text = "Continue"
        }
    }

    /** Data from the previous mentor must not leak into the new mentor's app. */
    private fun onMentorChanged() {
        MessageCache.clear(this)
        ThemeManager.setMentorBranding(this, true)
    }

    private fun confirm(cfg: TenantConfig) {
        val view = kit.column().apply { setPadding(kit.dp(24), kit.dp(16), kit.dp(24), 0); gravity = Gravity.CENTER_HORIZONTAL }
        val logo = ImageView(this).apply { layoutParams = LinearLayout.LayoutParams(kit.dp(72), kit.dp(72)) }
        view.addView(logo)
        ThemeManager.loadLogo(logo)
        view.addView(kit.text(cfg.appName, 20f, kit.colors.textPrimary, bold = true, gravity = Gravity.CENTER).apply { setPadding(0, kit.dp(10), 0, 0) })
        cfg.tagline?.let { view.addView(kit.text(it, 13f, kit.colors.textSecondary, gravity = Gravity.CENTER)) }
        if (cfg.freeScans > 0) {
            view.addView(kit.text("🎁 ${cfg.freeScans} free AI scans to start", 13f, kit.colors.primary, gravity = Gravity.CENTER).apply {
                setPadding(0, kit.dp(10), 0, 0)
            })
        }
        AlertDialog.Builder(this)
            .setView(view)
            .setCancelable(false)
            .setPositiveButton("Open my app") { _, _ -> proceed() }
            .show()
        lifecycleScope.launch { runCatching { ScanManager(this@MentorCodeActivity).refreshBalance() } }
    }

    private fun proceed() {
        val next = if (PermissionActivity.isOverlayPermissionGranted(this)) MainActivity::class.java else PermissionActivity::class.java
        startActivity(Intent(this, next).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private fun showError(message: String) {
        error.text = message
        error.visibility = View.VISIBLE
        input.background = (input.background as? GradientDrawable)?.mutate()?.also {
            (it as GradientDrawable).setStroke(kit.dp(1), Color.parseColor("#FF6B81"))
        } ?: input.background
    }

    companion object {
        const val EXTRA_CHANGING = "changing"
        const val EXTRA_REVOKED = "revoked"

        fun changeMentor(context: Context): Intent =
            Intent(context, MentorCodeActivity::class.java).putExtra(EXTRA_CHANGING, true)

        @Suppress("unused")
        val JOIN_LINK_HINT = ApiConfig.WEB_URL + "join?code="
    }
}
