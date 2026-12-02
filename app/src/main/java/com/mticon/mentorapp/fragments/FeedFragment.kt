package com.mticon.mentorapp.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import com.android.volley.toolbox.Volley
import com.mticon.mentorapp.R
import com.mticon.mentorapp.adapters.PostAdapter
import com.mticon.mentorapp.models.Post
import org.json.JSONObject

class FeedFragment : Fragment() {

    private lateinit var rvPosts: RecyclerView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var postAdapter: PostAdapter
    private val posts = mutableListOf<Post>()

    private var currentUserId: Int = 0
    private var isLoading = false
    private var currentOffset = 0
    private val limit = 20

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_feed, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        initViews(view)
        setupRecyclerView()
        loadUserData()
        loadFeed()
    }

    private fun initViews(view: View) {
        rvPosts = view.findViewById(R.id.rvPosts)
        swipeRefresh = view.findViewById(R.id.swipeRefresh)

        swipeRefresh.setOnRefreshListener {
            refreshFeed()
        }
    }

    private fun setupRecyclerView() {
        postAdapter = PostAdapter(
            posts,
            onLikeClick = { post, position -> handleLikeClick(post, position) },
            onCommentClick = { post -> handleCommentClick(post) },
            onShareClick = { post -> handleShareClick(post) },
            onUserClick = { post -> handleUserClick(post) }
        )

        rvPosts.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = postAdapter

            // Pagination
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    super.onScrolled(recyclerView, dx, dy)

                    val layoutManager = recyclerView.layoutManager as LinearLayoutManager
                    val visibleItemCount = layoutManager.childCount
                    val totalItemCount = layoutManager.itemCount
                    val firstVisibleItemPosition = layoutManager.findFirstVisibleItemPosition()

                    if (!isLoading && (visibleItemCount + firstVisibleItemPosition) >= totalItemCount - 5) {
                        loadMorePosts()
                    }
                }
            })
        }
    }

    private fun loadUserData() {
        val prefs = requireContext().getSharedPreferences("community_prefs", android.content.Context.MODE_PRIVATE)
        currentUserId = prefs.getInt("user_id", 0)
    }

    private fun loadFeed() {
        if (currentUserId == 0) {
            Toast.makeText(requireContext(), "Please login first", Toast.LENGTH_SHORT).show()
            return
        }

        isLoading = true
        val url = com.mticon.mentorapp.api.ApiConfig.url("community/get_feed.php") + "?user_id=$currentUserId&limit=$limit&offset=$currentOffset"

        val request = JsonObjectRequest(
            Request.Method.GET, url, null,
            { response ->
                isLoading = false
                swipeRefresh.isRefreshing = false

                val success = response.optBoolean("success", false)
                if (success) {
                    val data = response.optJSONArray("data")
                    if (data != null) {
                        for (i in 0 until data.length()) {
                            val postJson = data.getJSONObject(i)
                            posts.add(parsePost(postJson))
                        }
                        postAdapter.notifyDataSetChanged()
                        currentOffset += limit
                    }
                } else {
                    Toast.makeText(requireContext(), "Failed to load feed", Toast.LENGTH_SHORT).show()
                }
            },
            { error ->
                isLoading = false
                swipeRefresh.isRefreshing = false
                Toast.makeText(requireContext(), "Network error: ${error.message}", Toast.LENGTH_SHORT).show()
            }
        )

        Volley.newRequestQueue(requireContext()).add(request)
    }

    private fun refreshFeed() {
        currentOffset = 0
        posts.clear()
        postAdapter.notifyDataSetChanged()
        loadFeed()
    }

    private fun loadMorePosts() {
        loadFeed()
    }

    private fun parsePost(json: JSONObject): Post {
        return Post(
            postUuid = json.getString("post_uuid"),
            userId = json.getInt("user_id"),
            username = json.getString("username"),
            displayName = json.getString("display_name"),
            avatarUrl = json.optString("avatar_url", null),
            verified = json.optInt("verified", 0) == 1,
            content = "", // Content stored locally, we'll fetch via P2P later
            mediaUrl = json.optString("media_url", null),
            hasMedia = json.optInt("has_media", 0) == 1,
            likeCount = json.getInt("like_count"),
            commentCount = json.getInt("comment_count"),
            createdAt = json.getString("created_at"),
            isLikedByMe = json.optInt("is_liked_by_me", 0) == 1
        )
    }

    private fun handleLikeClick(post: Post, position: Int) {
        val action = if (post.isLikedByMe) "unlike" else "like"
        val url = com.mticon.mentorapp.api.ApiConfig.url("community/like_post.php")

        val params = JSONObject().apply {
            put("post_uuid", post.postUuid)
            put("user_id", currentUserId)
            put("action", action)
        }

        val request = JsonObjectRequest(
            Request.Method.POST, url, params,
            { response ->
                val success = response.optBoolean("success", false)
                if (success) {
                    post.isLikedByMe = !post.isLikedByMe
                    post.likeCount = response.getInt("like_count")
                    postAdapter.notifyItemChanged(position)
                }
            },
            { error ->
                Toast.makeText(requireContext(), "Error: ${error.message}", Toast.LENGTH_SHORT).show()
            }
        )

        Volley.newRequestQueue(requireContext()).add(request)
    }

    private fun handleCommentClick(post: Post) {
        // TODO: Open comments activity
        Toast.makeText(requireContext(), "Comments coming soon", Toast.LENGTH_SHORT).show()
    }

    private fun handleShareClick(post: Post) {
        // TODO: Implement share functionality
        Toast.makeText(requireContext(), "Share functionality coming soon", Toast.LENGTH_SHORT).show()
    }

    private fun handleUserClick(post: Post) {
        // TODO: Open user profile
        Toast.makeText(requireContext(), "Opening ${post.displayName}'s profile", Toast.LENGTH_SHORT).show()
    }

    companion object {
        fun newInstance() = FeedFragment()
    }
}