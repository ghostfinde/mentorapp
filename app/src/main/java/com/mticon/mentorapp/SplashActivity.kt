package com.mticon.mentorapp

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.tenant.ui.MentorCodeActivity
import com.mticon.mentorapp.utils.ThemeHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Entry point.
 *
 * No mentor yet → mentor-code screen. Otherwise show the mentor's splash
 * (from cache, instantly), refresh the config briefly in the background, then
 * continue to the overlay-permission screen or home.
 */
class SplashActivity : AppCompatActivity() {

    private companion object {
        const val MINIMUM_VISIBLE_MS = 650L
        const val REFRESH_BUDGET_MS = 2500L
    }

    private val shownAt = SystemClock.elapsedRealtime()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!TenantRepository.hasMentor(this) || TenantRepository.isRevoked(this)) {
            startActivity(Intent(this, MentorCodeActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_splash)
        brand()

        lifecycleScope.launch {
            // A fresh config means the latest logo/modules on this launch;
            // capped so a slow network never holds the student at the splash.
            withTimeoutOrNull(REFRESH_BUDGET_MS) { TenantRepository.refresh(this@SplashActivity) }
            if (TenantRepository.isRevoked(this@SplashActivity)) {
                startActivity(Intent(this@SplashActivity, MentorCodeActivity::class.java)
                    .putExtra(MentorCodeActivity.EXTRA_REVOKED, true))
                finish()
                return@launch
            }

            val elapsed = SystemClock.elapsedRealtime() - shownAt
            delay((MINIMUM_VISIBLE_MS - elapsed).coerceAtLeast(0L))

            val destination = if (PermissionActivity.isOverlayPermissionGranted(this@SplashActivity)) {
                MainActivity::class.java
            } else {
                PermissionActivity::class.java
            }
            if (!isFinishing && !isDestroyed) {
                startActivity(Intent(this@SplashActivity, destination))
                finish()
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
        }
    }

    private fun brand() {
        val c = ThemeHelper.colors(this)
        findViewById<View>(R.id.splashRoot).setBackgroundColor(c.background)
        findViewById<com.mticon.mentorapp.views.AuroraView>(R.id.splashAurora)?.readTheme()
        findViewById<com.mticon.mentorapp.views.OrbitView>(R.id.splashOrbit)?.active = true

        // Logo and name rise in, the orbit is already turning.
        listOf(R.id.splashLogo, R.id.splashName, R.id.splashTagline).forEachIndexed { i, id ->
            findViewById<View>(id)?.apply {
                alpha = 0f
                translationY = 24f * resources.displayMetrics.density
                animate().alpha(1f).translationY(0f).setStartDelay(120L + i * 110L).setDuration(520).start()
            }
        }
        findViewById<TextView>(R.id.splashName).text = ThemeManager.appName(this)
        findViewById<TextView>(R.id.splashTagline).apply {
            setTextColor(c.textSecondary)
            TenantRepository.current(this@SplashActivity)?.tagline?.let { text = it }
        }
        ThemeManager.loadLogo(findViewById(R.id.splashLogo))
        ApiConfig.uploadUrl(TenantRepository.current(this)?.splashUrl)?.let { url ->
            val iv = findViewById<ImageView>(R.id.splashImage)
            iv.visibility = View.VISIBLE
            runCatching { Glide.with(this).load(url).into(iv) }
        }
    }
}
