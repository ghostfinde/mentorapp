package com.mticon.mentorapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.material.appbar.MaterialToolbar
import com.github.chrisbanes.photoview.PhotoView
import java.io.File

/**
 * Fullscreen chart viewer with pinch-zoom, pan and double-tap-to-zoom.
 *
 * Takes either a remote URL or a local file path — Glide loads both, and the
 * caller decides. Live Analysis passes the annotated chart image, which is the
 * one place in the app where a user genuinely needs to zoom in: checking whether
 * a stop really sits below a wick is not something a 350dp-wide thumbnail can
 * answer.
 *
 * @see intentForFile
 */
class ChartFullscreenActivity : AppCompatActivity() {

    private lateinit var ivChartFullscreen: PhotoView
    private lateinit var progressBar: ProgressBar
    private lateinit var toolbar: MaterialToolbar

    /** A remote URL or an absolute local path; Glide handles either. */
    private var chartUrl: String? = null

    private var screenTitle: String? = null

    companion object {
        private const val KEY_CHART_URL = "chart_url"
        private const val KEY_TITLE = "chart_title"

        /** Opens a local image file — used by Live Analysis for the annotated chart. */
        fun intentForFile(context: Context, file: File, title: String? = null): Intent =
            Intent(context, ChartFullscreenActivity::class.java)
                .putExtra(KEY_CHART_URL, file.absolutePath)
                .putExtra(KEY_TITLE, title)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chart_fullscreen)

        // Get chart URL from intent or saved instance state
        chartUrl = savedInstanceState?.getString(KEY_CHART_URL)
            ?: intent.getStringExtra(KEY_CHART_URL)
        screenTitle = savedInstanceState?.getString(KEY_TITLE)
            ?: intent.getStringExtra(KEY_TITLE)

        if (chartUrl.isNullOrEmpty()) {
            Toast.makeText(this, "No chart to display", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        initializeViews()
        loadChart()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Save chart source to survive rotation
        outState.putString(KEY_CHART_URL, chartUrl)
        outState.putString(KEY_TITLE, screenTitle)
    }

    private fun initializeViews() {
        ivChartFullscreen = findViewById(R.id.ivChartFullscreen)
        progressBar = findViewById(R.id.progressBar)
        toolbar = findViewById(R.id.toolbar)

        // Setup toolbar
        toolbar.apply {
            setNavigationOnClickListener { finish() }
            title = screenTitle ?: "Chart Analysis"
        }

        // Setup PhotoView (pinch to zoom, pan)
        ivChartFullscreen.apply {
            // Enable zoom
            maximumScale = 5.0f
            mediumScale = 2.5f
            minimumScale = 1.0f

            // Set initial scale type
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
    }

    private fun loadChart() {
        showLoading(true)

        // A local path is handed to Glide as a File so it skips the network
        // stack entirely; a remote string still loads as a URL.
        val source: Any = chartUrl!!.let { path ->
            if (path.startsWith("http", ignoreCase = true)) path else File(path)
        }

        Glide.with(this)
            .load(source)
            // Local files are already on disk and change per scan, so caching a
            // second copy of them would only waste space.
            .diskCacheStrategy(
                if (source is File) DiskCacheStrategy.NONE else DiskCacheStrategy.ALL
            )
            .error(R.drawable.ic_chart_error)
            .into(object : com.bumptech.glide.request.target.CustomTarget<android.graphics.drawable.Drawable>() {
                override fun onResourceReady(
                    resource: android.graphics.drawable.Drawable,
                    transition: com.bumptech.glide.request.transition.Transition<in android.graphics.drawable.Drawable>?
                ) {
                    showLoading(false)
                    ivChartFullscreen.setImageDrawable(resource)
                }

                override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {
                    showLoading(false)
                }

                override fun onLoadFailed(errorDrawable: android.graphics.drawable.Drawable?) {
                    showLoading(false)
                    Toast.makeText(
                        this@ChartFullscreenActivity,
                        "Failed to load chart",
                        Toast.LENGTH_SHORT
                    ).show()
                    errorDrawable?.let { ivChartFullscreen.setImageDrawable(it) }
                }
            })
    }

    private fun showLoading(show: Boolean) {
        progressBar.visibility = if (show) View.VISIBLE else View.GONE
        ivChartFullscreen.visibility = if (show) View.GONE else View.VISIBLE
    }
}