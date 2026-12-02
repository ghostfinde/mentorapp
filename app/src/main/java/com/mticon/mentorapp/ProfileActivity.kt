package com.mticon.mentorapp

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.mticon.mentorapp.ui.SkinGalleryBinder
import com.mticon.mentorapp.ui.SkinSharing
import com.mticon.mentorapp.utils.AppSkin
import com.mticon.mentorapp.ui.StylePickerBinder
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.UiFeedback
import com.mticon.mentorapp.utils.UiStyle
import com.mticon.mentorapp.utils.TradingPreferences

class ProfileActivity : AppCompatActivity() {

    private var selectedThemeKey = "red" // Default
    private val themeKeys = listOf(
        "red", "blue", "cyan", "green", "purple", "orange", "pink", "yellow",
        "lime", "deepred", "teal", "gold",
        "neongreen", "purered", "pureblue", "indigo", "magenta", "coral", "turquoise", "amber"
    )

    private val colorCardIds = listOf(
        R.id.colorRed, R.id.colorBlue, R.id.colorCyan, R.id.colorGreen,
        R.id.colorPurple, R.id.colorOrange, R.id.colorPink, R.id.colorYellow,
        R.id.colorLime, R.id.colorDeepRed, R.id.colorTeal, R.id.colorGold,
        R.id.colorNeonGreen, R.id.colorPureRed, R.id.colorPureBlue, R.id.colorIndigo,
        R.id.colorMagenta, R.id.colorCoral, R.id.colorTurquoise, R.id.colorAmber
    )

    private val checkMarkIds = listOf(
        R.id.checkRed, R.id.checkBlue, R.id.checkCyan, R.id.checkGreen,
        R.id.checkPurple, R.id.checkOrange, R.id.checkPink, R.id.checkYellow,
        R.id.checkLime, R.id.checkDeepRed, R.id.checkTeal, R.id.checkGold,
        R.id.checkNeonGreen, R.id.checkPureRed, R.id.checkPureBlue, R.id.checkIndigo,
        R.id.checkMagenta, R.id.checkCoral, R.id.checkTurquoise, R.id.checkAmber
    )

    private var currentAnimator: ValueAnimator? = null
    private lateinit var tradingPreferences: TradingPreferences
    private var bottomNavigationView: BottomNavigationView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        // Hide the action bar
        supportActionBar?.hide()

        // Initialize preferences
        tradingPreferences = TradingPreferences(this)

        loadSavedTheme()
        applyThemeToActivity()
        setupBackButton()
        setupBottomNavigation()
        setupManageLicensesButton()
        setupColorPickers()
        setupSaveButton()
        setupTradingUIToggle()
        setupStylePickers()
    }

    /**
     * The skin gallery and the fine-tune rows beneath it.
     *
     * Both are built from their enums rather than from layout ids, so adding a
     * skin or a style is an enum case and never an XML edit — there is no list
     * that can fall out of step with the UI.
     *
     * Everything applies immediately rather than on Save. That is what makes a
     * skin feel like a skin: the controls the user is looking at change under
     * their finger. The Save button still exists for the colour grid above,
     * which keeps its original preview-then-save behaviour.
     */
    /**
     * The mentor sets colours from the portal; students pick from the five
     * Mentor OS skins below instead of the old 20-colour grid.
     */
    private fun hideLegacyColourGrid() {
        listOf(R.id.tvThemeLabel, R.id.legacyColorGrid, R.id.tvPreviewLabel, R.id.previewCard, R.id.btnSaveTheme)
            .forEach { findViewById<View>(it)?.visibility = View.GONE }
    }

    private fun setupStylePickers() {
        hideLegacyColourGrid()
        SkinGalleryBinder.bind(this, onSkinPicked)
        StylePickerBinder.bind(this, onStyleChanged)
        SkinSharing.bindShareCode(this) { refreshStyleUi() }
        SkinSharing.bindMentorBranding(this)
    }

    /**
     * A skin was tapped.
     *
     * Hoisted into a field rather than written inline at each call site: both
     * binders are re-bound by [refreshStyleUi], and inline lambdas there would
     * capture a fresh closure on every refresh, chaining one per tap for as long
     * as the screen lives.
     */
    private val onSkinPicked: (AppSkin) -> Unit = { skin ->
        // A skin owns the palette too, so the colour grid's selection has to
        // follow it — otherwise the ticked swatch would contradict the app.
        skin.paletteKey?.let { selectedThemeKey = it }

        refreshStyleUi()
        UiFeedback.success(this, getString(R.string.skin_applied, skin.skinName))
    }

    /**
     * A single axis was tweaked.
     *
     * The gallery is rebuilt so its tick disappears: the look is no longer any
     * named skin, and leaving a skin ticked would be a lie.
     */
    private val onStyleChanged: (String) -> Unit = { message ->
        refreshStyleUi()
        UiFeedback.info(this, message)
    }

    /** Repaints everything a skin or style change can affect on this screen. */
    private fun refreshStyleUi() {
        applyThemeToActivity()
        updatePreview()
        updateCheckmarks()
        SkinGalleryBinder.refresh(this, onSkinPicked)
        StylePickerBinder.rebuildAll(this, onStyleChanged)
        SkinSharing.refreshShareCode(this)

        // The whole screen re-letters itself, so the typeface choice is visible
        // on the control that selected it.
        findViewById<View>(R.id.profileRoot)?.let { UiStyle.applyTypeface(it) }
    }

    private fun applyThemeToActivity() {
        // Apply current theme to profile activity
        val rootView = findViewById<View>(R.id.profileRoot)
        ThemeHelper.applyThemeToActivity(this, rootView)

        val topBar = findViewById<View>(R.id.topBar)
        ThemeHelper.applyThemeToBottomNav(this, topBar)

        // Apply theme to top bar title
        findViewById<TextView>(R.id.tvTopBarTitle)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }

        // Apply theme to avatar card
        findViewById<CardView>(R.id.avatarCard)?.let { card ->
            ThemeHelper.applyThemeToButton(this, card)
        }

        // Apply theme to subtitle
        findViewById<TextView>(R.id.tvSubtitle)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = false)
        }

        // Apply theme to manage licenses button
        findViewById<CardView>(R.id.btnManageLicenses)?.let { card ->
            card.setCardBackgroundColor(ThemeHelper.getThemeColor(this, "card_background"))
        }

        // Apply theme to trading UI card
        findViewById<CardView>(R.id.tradingUICard)?.let { card ->
            card.setCardBackgroundColor(ThemeHelper.getThemeColor(this, "card_background"))
        }

        // Apply theme to all label text views
        findViewById<TextView>(R.id.tvTradingLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        findViewById<TextView>(R.id.tvThemeLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }
        findViewById<TextView>(R.id.tvPreviewLabel)?.let { tv ->
            ThemeHelper.applyThemeToText(this, tv, isSecondary = true)
        }

        // Apply theme to save button
        findViewById<CardView>(R.id.btnSaveTheme)?.let { card ->
            ThemeHelper.applyThemeToButton(this, card)

            // Update button text color based on theme
            val linearLayout = card.getChildAt(0) as? android.widget.LinearLayout
            linearLayout?.let { layout ->
                val textView = layout.getChildAt(1) as? TextView
                val imageView = layout.getChildAt(0) as? ImageView

                // Set contrasting text color for button
                val theme = ThemeHelper.getSavedTheme(this)
                val primaryColor = android.graphics.Color.parseColor(theme.primaryColor)
                val brightness = (android.graphics.Color.red(primaryColor) * 299 +
                        android.graphics.Color.green(primaryColor) * 587 +
                        android.graphics.Color.blue(primaryColor) * 114) / 1000
                val textColor = if (brightness > 128) android.graphics.Color.BLACK else android.graphics.Color.WHITE

                textView?.setTextColor(textColor)
                imageView?.setColorFilter(textColor)
            }
        }
    }

    private fun setupBackButton() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }
    }

    private fun setupBottomNavigation() {
        bottomNavigationView = findViewById(R.id.bottom_navigation)
        bottomNavigationView?.selectedItemId = R.id.nav_profile

        // Apply theme to bottom navigation
        bottomNavigationView?.let { navView ->
            ThemeHelper.applyThemeToBottomNav(this, navView)
        }

        bottomNavigationView?.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    finish() // Go back to MainActivity
                    true
                }
                R.id.nav_metatrader -> {
                    try {
                        startActivity(Intent(this, MetaTraderActivity::class.java))
                        finish()
                    } catch (e: Exception) {
                        Log.e("ProfileActivity", "Error opening MetaTrader", e)
                        Toast.makeText(this, "MetaTrader not available", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                R.id.nav_profile -> {
                    // Already here
                    true
                }
                R.id.nav_help -> {
                    try {
                        startActivity(Intent(this, HelpActivity::class.java))
                        finish()
                    } catch (e: Exception) {
                        Log.e("ProfileActivity", "Error opening help", e)
                        Toast.makeText(this, "Help not available", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun setupManageLicensesButton() {
        findViewById<CardView>(R.id.btnManageLicenses).setOnClickListener { view ->
            animateButtonClick(view)
            view.postDelayed({
                val intent = Intent(this, ManageLicensesActivity::class.java)
                startActivity(intent)
            }, 150)
        }
    }

    private fun setupTradingUIToggle() {
        val switchTradingUI = findViewById<Switch>(R.id.switchTradingUI)

        // Load saved preference
        switchTradingUI.isChecked = tradingPreferences.shouldShowTradingUI()

        // Set up click listener
        switchTradingUI.setOnCheckedChangeListener { _, isChecked ->
            tradingPreferences.setShowTradingUI(isChecked)
            val message = if (isChecked) {
                "Trading UI will be shown during execution"
            } else {
                "Trades will run in background with logs"
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadSavedTheme() {
        val theme = ThemeHelper.getSavedTheme(this)
        selectedThemeKey = themeKeys.find { ThemeHelper.themes[it]?.name == theme.name } ?: "red"
        updatePreview()
        updateCheckmarks()
    }

    private fun setupColorPickers() {
        colorCardIds.forEachIndexed { index, cardId ->
            findViewById<CardView>(cardId).setOnClickListener {
                selectedThemeKey = themeKeys[index]
                updatePreview()
                updateCheckmarks()
                animateColorSelection(it)
            }
        }
    }

    private fun updateCheckmarks() {
        // Hide all checkmarks
        checkMarkIds.forEach { checkId ->
            findViewById<ImageView>(checkId).visibility = View.GONE
        }

        // Show checkmark for selected theme
        val selectedIndex = themeKeys.indexOf(selectedThemeKey)
        if (selectedIndex != -1) {
            findViewById<ImageView>(checkMarkIds[selectedIndex]).visibility = View.VISIBLE
        }
    }

    private fun updatePreview() {
        val theme = ThemeHelper.themes[selectedThemeKey] ?: return

        // Update preview card with gradient background
        val previewCard = findViewById<CardView>(R.id.previewCard)
        val gradient = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor(theme.backgroundGradientStart),
                Color.parseColor(theme.backgroundGradientEnd)
            )
        )
        previewCard.background = gradient

        // Update theme name
        val themeNameText = findViewById<TextView>(R.id.tvThemeName)
        themeNameText.text = theme.name
        themeNameText.setTextColor(Color.parseColor(theme.primaryColor))

        // Update preview button with GRADIENT GLOW ANIMATION
        val previewButton = findViewById<CardView>(R.id.previewButton)
        animatePreviewButtonGlow(previewButton, theme)

        // Update info card
        val infoCard = findViewById<CardView>(R.id.previewInfoCard)
        infoCard.setCardBackgroundColor(Color.parseColor(theme.cardBackgroundColor))
    }

    private fun animatePreviewButtonGlow(button: CardView, theme: com.mticon.mentorapp.utils.AppTheme) {
        // Cancel any existing animation
        currentAnimator?.cancel()

        val primaryColor = Color.parseColor(theme.primaryColor)
        val accentColor = Color.parseColor(theme.accentColor)
        val secondaryColor = Color.parseColor(theme.secondaryColor)

        // Create gradient color animation for preview
        currentAnimator = ValueAnimator.ofArgb(
            primaryColor,
            ThemeHelper.adjustColorBrightness(primaryColor, 1.3f),
            accentColor,
            ThemeHelper.adjustColorBrightness(accentColor, 1.2f),
            secondaryColor,
            primaryColor
        )

        currentAnimator?.addUpdateListener { animator ->
            button.setCardBackgroundColor(animator.animatedValue as Int)
        }

        currentAnimator?.duration = 3000
        currentAnimator?.interpolator = AccelerateDecelerateInterpolator()
        currentAnimator?.repeatCount = ValueAnimator.INFINITE
        currentAnimator?.repeatMode = ValueAnimator.RESTART
        currentAnimator?.start()
    }

    private fun animateColorSelection(view: View) {
        view.animate()
            .scaleX(0.9f)
            .scaleY(0.9f)
            .setDuration(100)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(100)
                    .start()
            }
            .start()
    }

    private fun setupSaveButton() {
        findViewById<CardView>(R.id.btnSaveTheme).setOnClickListener { view ->
            animateButtonClick(view)
            saveTheme(view)
        }
    }

    private fun saveTheme(view: View) {
        ThemeHelper.saveTheme(this, selectedThemeKey)

        Toast.makeText(this, "Theme saved! Changes applied.", Toast.LENGTH_SHORT).show()

        // Refresh current activity theme
        applyThemeToActivity()

        // Finish activity after a delay
        view.postDelayed({
            finish()
        }, 800)
    }

    private fun animateButtonClick(view: View) {
        view.animate()
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(100)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(100)
                    .start()
            }
            .start()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Cancel animation when activity is destroyed
        currentAnimator?.cancel()
    }
}