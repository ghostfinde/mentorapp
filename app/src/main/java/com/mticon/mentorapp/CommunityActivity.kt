package com.mticon.mentorapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import com.mticon.mentorapp.adapters.CommunityPagerAdapter
import com.mticon.mentorapp.socket.SocketManager
import de.hdodenhof.circleimageview.CircleImageView

class CommunityActivity : AppCompatActivity() {

    private lateinit var tabLayout: TabLayout
    private lateinit var viewPager: ViewPager2
    private lateinit var fabCreatePost: FloatingActionButton
    private lateinit var btnSearch: ImageView
    private lateinit var btnNotifications: ImageView
    private lateinit var tvNotificationBadge: TextView
    private lateinit var ivProfileAvatar: CircleImageView

    private val TAG = "CommunityActivity"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Check if user has community account FIRST
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        val username = prefs.getString("username", null)

        Log.d(TAG, "CommunityActivity started - username: $username")

        if (username.isNullOrEmpty()) {
            Log.d(TAG, "No username found, redirecting to registration")
            // Not registered, go back to registration
            val intent = Intent(this, CommunityRegistrationActivity::class.java)
            startActivity(intent)
            finish()
            return
        }

        setContentView(R.layout.activity_community)

        initViews()
        setupViewPager()
        loadUserProfile()
        initializeSocket()
    }

    private fun initViews() {
        tabLayout = findViewById(R.id.tabLayout)
        viewPager = findViewById(R.id.viewPager)
        fabCreatePost = findViewById(R.id.fabCreatePost)
        btnSearch = findViewById(R.id.btnSearch)
        btnNotifications = findViewById(R.id.btnNotifications)
        tvNotificationBadge = findViewById(R.id.tvNotificationBadge)
        ivProfileAvatar = findViewById(R.id.ivProfileAvatar)

        fabCreatePost.setOnClickListener {
            val intent = Intent(this, CreatePostActivity::class.java)
            startActivity(intent)
        }

        btnSearch.setOnClickListener {
            // TODO: Open search activity
            Toast.makeText(this, "Search coming soon", Toast.LENGTH_SHORT).show()
        }

        btnNotifications.setOnClickListener {
            // TODO: Open notifications activity
            Toast.makeText(this, "Notifications coming soon", Toast.LENGTH_SHORT).show()
        }

        ivProfileAvatar.setOnClickListener {
            // Open own profile
            val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
            val userId = prefs.getInt("user_id", 0)

            if (userId > 0) {
                UserProfileActivity.start(this, userId)
            } else {
                Toast.makeText(this, "Profile error", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupViewPager() {
        val adapter = CommunityPagerAdapter(this)
        viewPager.adapter = adapter

        TabLayoutMediator(tabLayout, viewPager) { tab, position ->
            tab.text = when (position) {
                0 -> "Feed"
                1 -> "Discover"
                2 -> "Following"
                else -> ""
            }
        }.attach()
    }

    private fun loadUserProfile() {
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        val avatarUrl = prefs.getString("avatar_url", null)
        val username = prefs.getString("username", "")

        Log.d(TAG, "Loading profile - username: $username, avatarUrl: $avatarUrl")

        if (avatarUrl != null && avatarUrl.isNotEmpty()) {
            Glide.with(this)
                .load(avatarUrl)
                .placeholder(R.drawable.app_logo)
                .error(R.drawable.app_logo)
                .into(ivProfileAvatar)
        } else {
            ivProfileAvatar.setImageResource(R.drawable.app_logo)
        }

        // TODO: Load notification count from API
        loadNotificationCount()
    }

    private fun loadNotificationCount() {
        // For now, show badge if > 0
        val notificationCount = 0
        if (notificationCount > 0) {
            tvNotificationBadge.text = notificationCount.toString()
            tvNotificationBadge.visibility = View.VISIBLE
        } else {
            tvNotificationBadge.visibility = View.GONE
        }
    }

    private fun initializeSocket() {
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        val userId = prefs.getInt("user_id", 0)

        // For now, use a dummy auth token - you can implement proper token generation later
        val authToken = "temp_token_${userId}"

        Log.d(TAG, "Initializing socket for user_id: $userId")

        if (userId > 0) {
            try {
                SocketManager.getInstance(this).connect(userId, authToken)
                Log.d(TAG, "Socket connection initiated")
            } catch (e: Exception) {
                Log.e(TAG, "Error initializing socket: ${e.message}", e)
                // Don't crash the app if socket fails
                Toast.makeText(this, "Real-time features may be limited", Toast.LENGTH_SHORT).show()
            }
        } else {
            Log.e(TAG, "Cannot initialize socket - invalid user_id")
        }
    }

    override fun onResume() {
        super.onResume()

        // Refresh notification count when returning to activity
        loadNotificationCount()

        // Update user online status
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        val userId = prefs.getInt("user_id", 0)

        if (userId > 0) {
            // TODO: Update online status via API
            Log.d(TAG, "User $userId is now active")
        }
    }

    override fun onPause() {
        super.onPause()

        // Update last seen when leaving activity
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        val userId = prefs.getInt("user_id", 0)

        if (userId > 0) {
            // TODO: Update last seen via API
            Log.d(TAG, "User $userId is now inactive")
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        // Only disconnect socket if activity is finishing (not just rotating)
        if (isFinishing) {
            try {
                SocketManager.getInstance(this).disconnect()
                Log.d(TAG, "Socket disconnected")
            } catch (e: Exception) {
                Log.e(TAG, "Error disconnecting socket: ${e.message}", e)
            }
        }
    }

    /**
     * Handle logout from community
     */
    private fun logoutFromCommunity() {
        // Disconnect socket
        try {
            SocketManager.getInstance(this).disconnect()
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting socket on logout: ${e.message}", e)
        }

        // Clear community preferences
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().apply()

        // Go back to registration
        val intent = Intent(this, CommunityRegistrationActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}