package com.mticon.mentorapp

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.mticon.mentorapp.utils.ThemeHelper

class HelpActivity : AppCompatActivity() {

    // YouTube video ID - replace with your actual video
    private val youtubeVideoId = "vayj2lg&t" // Example: Installation tutorial
    private var isVideoVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_help)

        applyTheme()
        setupBackButton()
        setupContactInfo()
        setupVideoButtons()
        setupBottomNavigation()
    }

    private fun applyTheme() {
        val rootView = findViewById<View>(R.id.helpRoot)
        ThemeHelper.applyThemeToActivity(this, rootView)

        val topBar = findViewById<View>(R.id.topBar)
        ThemeHelper.applyThemeToBottomNav(this, topBar)
    }

    private fun setupBackButton() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }
    }

    private fun setupBottomNavigation() {
        val bottomNav = findViewById<BottomNavigationView>(R.id.bottom_navigation)

        // Set current item as selected
        bottomNav.selectedItemId = R.id.nav_help

        // Apply theme to bottom navigation
        ThemeHelper.applyThemeToBottomNav(this, bottomNav)

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    startActivity(Intent(this, MainActivity::class.java))
                    finish()
                    true
                }
                R.id.nav_metatrader -> {
                    startActivity(Intent(this, MetaTraderActivity::class.java))
                    finish()
                    true
                }
                R.id.nav_profile -> {
                    startActivity(Intent(this, ProfileActivity::class.java))
                    finish()
                    true
                }
                R.id.nav_help -> {
                    // Already on Help page
                    true
                }
                else -> false
            }
        }
    }

    private fun setupContactInfo() {
        // The mentor's own support details from their dashboard.
        val tenant = com.mticon.mentorapp.tenant.TenantRepository.current(this)
        val mentorName = com.mticon.mentorapp.tenant.ThemeManager.appName(this) + " Support"
        val contactEmail = tenant?.supportEmail ?: "support@mentorapp.co.za"
        val contactPhone = tenant?.supportWhatsapp ?: "—"

        findViewById<TextView>(R.id.tvMentorName).text = mentorName
        findViewById<TextView>(R.id.tvContactEmail).text = contactEmail
        findViewById<TextView>(R.id.tvContactPhone).text = contactPhone

        // Email click handler
        findViewById<View>(R.id.layoutEmail).setOnClickListener {
            sendEmail(contactEmail)
            animateClick(it)
        }

        // Phone click handler
        findViewById<View>(R.id.layoutPhone).setOnClickListener {
            callPhone(contactPhone)
            animateClick(it)
        }
    }

    private fun setupVideoButtons() {
        val btnViewGuide = findViewById<CardView>(R.id.btnViewInstallGuide)
        val btnOpenYouTube = findViewById<CardView>(R.id.btnOpenYouTube)

        // View Install Guide button
        btnViewGuide.setOnClickListener { view ->
            toggleVideoPreview()
            animateButtonClick(view)
        }

        // Open in YouTube button
        btnOpenYouTube.setOnClickListener { view ->
            openYouTube()
            animateButtonClick(view)
        }
    }

    private fun toggleVideoPreview() {
        val videoCard = findViewById<CardView>(R.id.videoCard)
        val webView = findViewById<WebView>(R.id.webViewVideo)
        val btnText = findViewById<TextView>(R.id.tvButtonText)

        if (!isVideoVisible) {
            // Show video
            videoCard.visibility = View.VISIBLE
            btnText.text = "Hide Video"

            // Load YouTube video in WebView
            loadYouTubeVideo(webView, youtubeVideoId)

            // Animate slide in
            videoCard.alpha = 0f
            videoCard.translationY = -50f
            videoCard.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(300)
                .start()

            isVideoVisible = true
        } else {
            // Hide video
            btnText.text = "View How to Install"

            // Animate slide out
            videoCard.animate()
                .alpha(0f)
                .translationY(-50f)
                .setDuration(300)
                .withEndAction {
                    videoCard.visibility = View.GONE
                    webView.loadUrl("https://www.youtube.com/watch?v=Nfo-vayj2lg&t=1s")
                }
                .start()

            isVideoVisible = false
        }
    }

    private fun loadYouTubeVideo(webView: WebView, videoId: String) {
        val webSettings: WebSettings = webView.settings
        webSettings.javaScriptEnabled = true
        webSettings.loadWithOverviewMode = true
        webSettings.useWideViewPort = true

        // YouTube embed HTML
        val videoHtml = """
            <html>
            <body style="margin:0;padding:0;background:#000;">
                <iframe 
                    width="100%" 
                    height="100%" 
                    src="https://www.youtube.com/embed/$videoId?autoplay=0&rel=0&modestbranding=1" 
                    frameborder="0" 
                    allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture" 
                    allowfullscreen>
                </iframe>
            </body>
            </html>
        """.trimIndent()

        webView.loadData(videoHtml, "text/html", "utf-8")
    }

    private fun openYouTube() {
        try {
            // Try to open in YouTube app first
            val youtubeIntent = Intent(Intent.ACTION_VIEW,
                Uri.parse("vnd.youtube:$youtubeVideoId"))
            youtubeIntent.putExtra("force_fullscreen", true)
            startActivity(youtubeIntent)
        } catch (e: Exception) {
            // If YouTube app not installed, open in browser
            val browserIntent = Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/watch?v=$youtubeVideoId"))
            startActivity(browserIntent)
        }
    }

    private fun sendEmail(email: String) {
        try {
            val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:$email")
                putExtra(Intent.EXTRA_SUBJECT, "Support Request - Quantum Trade AI")
                putExtra(Intent.EXTRA_TEXT, "Hello,\n\nI need help with...")
            }
            startActivity(Intent.createChooser(emailIntent, "Send Email"))
        } catch (e: Exception) {
            Toast.makeText(this, "No email app found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun callPhone(phoneNumber: String) {
        try {
            val phoneIntent = Intent(Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:$phoneNumber")
            }
            startActivity(phoneIntent)
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot make phone call", Toast.LENGTH_SHORT).show()
        }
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

    private fun animateClick(view: View) {
        view.animate()
            .scaleX(0.98f)
            .scaleY(0.98f)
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
        // Clean up WebView
        findViewById<WebView>(R.id.webViewVideo)?.apply {
            loadUrl("about:blank")
            destroy()
        }
    }
}