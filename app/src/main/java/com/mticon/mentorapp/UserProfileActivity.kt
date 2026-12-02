package com.mticon.mentorapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import com.android.volley.toolbox.Volley
import com.bumptech.glide.Glide
import com.mticon.mentorapp.adapters.PostAdapter
import com.mticon.mentorapp.models.CommunityUser
import com.mticon.mentorapp.models.Post
import de.hdodenhof.circleimageview.CircleImageView
import org.json.JSONObject

class UserProfileActivity : AppCompatActivity() {

    private lateinit var btnBack: ImageView
    private lateinit var btnSettings: ImageView
    private lateinit var tvToolbarUsername: TextView
    private lateinit var ivProfileAvatar: CircleImageView
    private lateinit var btnEditAvatar: ImageView
    private lateinit var tvDisplayName: TextView
    private lateinit var tvUsername: TextView
    private lateinit var ivVerifiedBadge: ImageView
    private lateinit var tvBio: TextView
    private lateinit var tradingStyleContainer: LinearLayout
    private lateinit var tvTradingStyle: TextView
    private lateinit var tvPostCount: TextView
    private lateinit var tvFollowerCount: TextView
    private lateinit var tvFollowingCount: TextView
    private lateinit var btnPrimaryAction: CardView
    private lateinit var tvPrimaryActionText: TextView
    private lateinit var btnMessage: CardView
    private lateinit var rvUserPosts: RecyclerView
    private lateinit var emptyStateContainer: LinearLayout

    private var profileUserId: Int = 0
    private var currentUserId: Int = 0
    private var isOwnProfile: Boolean = false
    private var isFollowing: Boolean = false

    private lateinit var postAdapter: PostAdapter
    private val posts = mutableListOf<Post>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_user_profile)

        profileUserId = intent.getIntExtra("user_id", 0)

        if (profileUserId == 0) {
            Toast.makeText(this, "Invalid user", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        initViews()
        loadCurrentUser()
        loadUserProfile()
        setupRecyclerView()
    }

    private fun initViews() {
        btnBack = findViewById(R.id.btnBack)
        btnSettings = findViewById(R.id.btnSettings)
        tvToolbarUsername = findViewById(R.id.tvToolbarUsername)
        ivProfileAvatar = findViewById(R.id.ivProfileAvatar)
        btnEditAvatar = findViewById(R.id.btnEditAvatar)
        tvDisplayName = findViewById(R.id.tvDisplayName)
        tvUsername = findViewById(R.id.tvUsername)
        ivVerifiedBadge = findViewById(R.id.ivVerifiedBadge)
        tvBio = findViewById(R.id.tvBio)
        tradingStyleContainer = findViewById(R.id.tradingStyleContainer)
        tvTradingStyle = findViewById(R.id.tvTradingStyle)
        tvPostCount = findViewById(R.id.tvPostCount)
        tvFollowerCount = findViewById(R.id.tvFollowerCount)
        tvFollowingCount = findViewById(R.id.tvFollowingCount)
        btnPrimaryAction = findViewById(R.id.btnPrimaryAction)
        tvPrimaryActionText = findViewById(R.id.tvPrimaryActionText)
        btnMessage = findViewById(R.id.btnMessage)
        rvUserPosts = findViewById(R.id.rvUserPosts)
        emptyStateContainer = findViewById(R.id.emptyStateContainer)

        btnBack.setOnClickListener { finish() }

        btnPrimaryAction.setOnClickListener {
            if (isOwnProfile) {
                // Edit profile
                Toast.makeText(this, "Edit profile coming soon", Toast.LENGTH_SHORT).show()
            } else {
                // Follow/Unfollow
                toggleFollow()
            }
        }

        btnMessage.setOnClickListener {
            Toast.makeText(this, "Messaging coming soon", Toast.LENGTH_SHORT).show()
        }

        btnSettings.setOnClickListener {
            Toast.makeText(this, "Settings coming soon", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadCurrentUser() {
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        currentUserId = prefs.getInt("user_id", 0)
        isOwnProfile = (profileUserId == currentUserId)

        if (isOwnProfile) {
            btnSettings.visibility = View.VISIBLE
            btnEditAvatar.visibility = View.VISIBLE
            tvPrimaryActionText.text = "Edit Profile"
            btnMessage.visibility = View.GONE
        }
    }

    private fun setupRecyclerView() {
        postAdapter = PostAdapter(
            posts,
            onLikeClick = { post, position -> handleLikeClick(post, position) },
            onCommentClick = { post -> handleCommentClick(post) },
            onShareClick = { post -> handleShareClick(post) },
            onUserClick = { post -> /* Already on profile */ }
        )

        rvUserPosts.apply {
            layoutManager = LinearLayoutManager(this@UserProfileActivity)
            adapter = postAdapter
        }
    }

    private fun loadUserProfile() {
        val url = com.mticon.mentorapp.api.ApiConfig.url("community/get_profile.php") + "?user_id=$profileUserId"

        val request = JsonObjectRequest(
            Request.Method.GET, url, null,
            { response ->
                val success = response.optBoolean("success", false)
                if (success) {
                    val userData = response.getJSONObject("data")
                    displayUserProfile(userData)
                    loadUserPosts()
                } else {
                    Toast.makeText(this, "Failed to load profile", Toast.LENGTH_SHORT).show()
                }
            },
            { error ->
                Toast.makeText(this, "Network error: ${error.message}", Toast.LENGTH_SHORT).show()
            }
        )

        Volley.newRequestQueue(this).add(request)
    }

    private fun displayUserProfile(userData: JSONObject) {
        val username = userData.getString("username")
        val displayName = userData.getString("display_name")
        val bio = userData.optString("bio", "")
        val tradingStyle = userData.optString("trading_style", null)
        val avatarUrl = userData.optString("avatar_url", null)
        val verified = userData.optInt("verified", 0) == 1
        val followerCount = userData.getInt("follower_count")
        val followingCount = userData.getInt("following_count")
        val postCount = userData.getInt("post_count")

        tvToolbarUsername.text = "@$username"
        tvDisplayName.text = displayName
        tvUsername.text = "@$username"

        if (bio.isNotEmpty()) {
            tvBio.text = bio
            tvBio.visibility = View.VISIBLE
        } else {
            tvBio.visibility = View.GONE
        }

        if (tradingStyle != null && tradingStyle.isNotEmpty()) {
            tvTradingStyle.text = tradingStyle
            tradingStyleContainer.visibility = View.VISIBLE
        }

        ivVerifiedBadge.visibility = if (verified) View.VISIBLE else View.GONE

        tvPostCount.text = formatCount(postCount)
        tvFollowerCount.text = formatCount(followerCount)
        tvFollowingCount.text = formatCount(followingCount)

        if (avatarUrl != null) {
            Glide.with(this)
                .load(avatarUrl)
                .placeholder(R.drawable.app_logo)
                .into(ivProfileAvatar)
        }

        // TODO: Check if current user is following this user
    }

    private fun loadUserPosts() {
        // TODO: Load user's posts from API
        // For now, show empty state
        if (posts.isEmpty()) {
            emptyStateContainer.visibility = View.VISIBLE
            rvUserPosts.visibility = View.GONE
        }
    }

    private fun toggleFollow() {
        val action = if (isFollowing) "unfollow" else "follow"
        val url = com.mticon.mentorapp.api.ApiConfig.url("community/follow_user.php")

        val params = JSONObject().apply {
            put("follower_id", currentUserId)
            put("following_id", profileUserId)
            put("action", action)
        }

        val request = JsonObjectRequest(
            Request.Method.POST, url, params,
            { response ->
                val success = response.optBoolean("success", false)
                if (success) {
                    isFollowing = !isFollowing
                    updateFollowButton()

                    // Update follower count
                    val currentCount = tvFollowerCount.text.toString().toIntOrNull() ?: 0
                    val newCount = if (isFollowing) currentCount + 1 else currentCount - 1
                    tvFollowerCount.text = formatCount(newCount)
                }
            },
            { error ->
                Toast.makeText(this, "Error: ${error.message}", Toast.LENGTH_SHORT).show()
            }
        )

        Volley.newRequestQueue(this).add(request)
    }

    private fun updateFollowButton() {
        if (isFollowing) {
            tvPrimaryActionText.text = "Following"
            btnPrimaryAction.setCardBackgroundColor(getColor(android.R.color.darker_gray))
        } else {
            tvPrimaryActionText.text = "Follow"
            btnPrimaryAction.setCardBackgroundColor(getColor(R.color.quantum_googblue))
        }
    }

    private fun formatCount(count: Int): String {
        return when {
            count >= 1000000 -> String.format("%.1fM", count / 1000000.0)
            count >= 1000 -> String.format("%.1fK", count / 1000.0)
            else -> count.toString()
        }
    }

    private fun handleLikeClick(post: Post, position: Int) {
        // Same as FeedFragment
    }

    private fun handleCommentClick(post: Post) {
        Toast.makeText(this, "Comments coming soon", Toast.LENGTH_SHORT).show()
    }

    private fun handleShareClick(post: Post) {
        Toast.makeText(this, "Share coming soon", Toast.LENGTH_SHORT).show()
    }

    companion object {
        fun start(context: Context, userId: Int) {
            val intent = Intent(context, UserProfileActivity::class.java).apply {
                putExtra("user_id", userId)
            }
            context.startActivity(intent)
        }
    }
}