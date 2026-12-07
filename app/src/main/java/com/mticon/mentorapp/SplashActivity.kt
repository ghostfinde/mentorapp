package com.mticon.mentorapp

import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.DrawableImageViewTarget
import com.mticon.mentorapp.api.ApiConfig
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.tenant.ui.MentorCodeActivity
import com.mticon.mentorapp.ui.headingTypeface
import com.mticon.mentorapp.utils.ThemeHelper
import com.mticon.mentorapp.utils.UiStyle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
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
        const val ARTWORK_VISIBLE_MS = 1_000L
        const val REFRESH_BUDGET_MS = 2_500L
        const val STARTUP_BUDGET_MS = 3_000L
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
        val cachedUrl = splashUrl()
        val cachedImage = loadSplashImage(cachedUrl)

        lifecycleScope.launch {
            // Keep the refresh running for home if the startup wait expires.
            val app = application as MentorApp
            val refresh = app.appScope.async { TenantRepository.refresh(app) }
            withTimeoutOrNull(REFRESH_BUDGET_MS) { refresh.await() }
            if (TenantRepository.isRevoked(this@SplashActivity)) {
                startActivity(Intent(this@SplashActivity, MentorCodeActivity::class.java)
                    .putExtra(MentorCodeActivity.EXTRA_REVOKED, true))
                finish()
                return@launch
            }

            val updatedUrl = splashUrl()
            val artwork = if (updatedUrl == cachedUrl) cachedImage else loadSplashImage(updatedUrl)
            val remaining = (shownAt + STARTUP_BUDGET_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            val artworkVisibleAt = withTimeoutOrNull(remaining) { artwork.await() }
            val finishAt = maxOf(
                shownAt + MINIMUM_VISIBLE_MS,
                artworkVisibleAt?.plus(ARTWORK_VISIBLE_MS) ?: 0L
            )
            delay((finishAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L))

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
        findViewById<com.mticon.mentorapp.views.OrbitView>(R.id.splashOrbit)?.active = true

        if (UiStyle.motionStyle(this) != UiStyle.MotionStyle.REDUCED) {
            listOf(R.id.splashLogo, R.id.splashName, R.id.splashTagline).forEachIndexed { i, id ->
                findViewById<View>(id)?.apply {
                    alpha = 0f
                    translationY = 8f * resources.displayMetrics.density
                    animate().alpha(1f).translationY(0f).setStartDelay(i * 36L).setDuration(220L).start()
                }
            }
        }
        findViewById<TextView>(R.id.splashName).apply {
            text = ThemeManager.appName(this@SplashActivity)
            ThemeManager.layout(this@SplashActivity).design?.let { design ->
                typeface = design.headingTypeface(this@SplashActivity)
                textSize = design.brandTitleSp + 5f
            }
        }
        findViewById<TextView>(R.id.splashTagline).apply {
            TenantRepository.current(this@SplashActivity)?.tagline?.let { text = it }
        }
        ThemeManager.loadLogo(findViewById(R.id.splashLogo))
    }

    private fun splashUrl() = ApiConfig.uploadUrl(TenantRepository.current(this)?.splashUrl)

    private fun loadSplashImage(url: String?): Deferred<Long?> {
        val image = findViewById<ImageView>(R.id.splashImage)
        val glide = Glide.with(this)
        glide.clear(image)
        image.visibility = View.INVISIBLE
        if (url == null) return CompletableDeferred(null)

        val visibleAt = CompletableDeferred<Long?>()
        glide.load(url).centerCrop().into(object : DrawableImageViewTarget(image) {
            override fun setResource(resource: Drawable?) {
                super.setResource(resource)
                image.visibility = if (resource == null) View.INVISIBLE else View.VISIBLE
                if (resource != null) visibleAt.complete(SystemClock.elapsedRealtime())
            }

            override fun onLoadFailed(errorDrawable: Drawable?) {
                super.onLoadFailed(errorDrawable)
                visibleAt.complete(null)
            }
        })
        return visibleAt
    }
}
