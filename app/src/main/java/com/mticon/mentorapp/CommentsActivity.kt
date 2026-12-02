package com.mticon.mentorapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.mticon.mentorapp.adapters.CommentAdapter
import com.mticon.mentorapp.database.CommunityDatabase
import com.mticon.mentorapp.database.LocalComment
import com.mticon.mentorapp.models.Post
import com.mticon.mentorapp.socket.SocketManager
import de.hdodenhof.circleimageview.CircleImageView
import kotlinx.coroutines.launch
import java.util.*

class CommentsActivity : AppCompatActivity() {

    private lateinit var btnBack: ImageView
    private lateinit var rvComments: RecyclerView
    private lateinit var emptyStateContainer: LinearLayout
    private lateinit var ivUserAvatar: CircleImageView
    private lateinit var etComment: EditText
    private lateinit var btnSendComment: ImageView

    private lateinit var commentAdapter: CommentAdapter
    private val comments = mutableListOf<LocalComment>()

    private lateinit var database: CommunityDatabase
    private lateinit var socketManager: SocketManager

    private var postUuid: String = ""
    private var postUserId: Int = 0
    private var currentUserId: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_comments)

        postUuid = intent.getStringExtra("post_uuid") ?: ""
        postUserId = intent.getIntExtra("post_user_id", 0)

        if (postUuid.isEmpty()) {
            Toast.makeText(this, "Invalid post", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        database = CommunityDatabase.getDatabase(this)
        socketManager = SocketManager.getInstance(this)

        initViews()
        loadCurrentUser()
        setupRecyclerView()
        loadComments()
        setupSocketListeners()
    }

    private fun initViews() {
        btnBack = findViewById(R.id.btnBack)
        rvComments = findViewById(R.id.rvComments)
        emptyStateContainer = findViewById(R.id.emptyStateContainer)
        ivUserAvatar = findViewById(R.id.ivUserAvatar)
        etComment = findViewById(R.id.etComment)
        btnSendComment = findViewById(R.id.btnSendComment)

        btnBack.setOnClickListener { finish() }
        btnSendComment.setOnClickListener { sendComment() }
    }

    private fun loadCurrentUser() {
        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        currentUserId = prefs.getInt("user_id", 0)
        val avatarUrl = prefs.getString("avatar_url", null)

        if (avatarUrl != null) {
            Glide.with(this)
                .load(avatarUrl)
                .placeholder(R.drawable.app_logo)
                .into(ivUserAvatar)
        }
    }

    private fun setupRecyclerView() {
        commentAdapter = CommentAdapter(comments)
        rvComments.apply {
            layoutManager = LinearLayoutManager(this@CommentsActivity)
            adapter = commentAdapter
        }
    }

    private fun loadComments() {
        lifecycleScope.launch {
            database.commentDao().getCommentsByPost(postUuid).collect { commentList ->
                comments.clear()
                comments.addAll(commentList)
                commentAdapter.notifyDataSetChanged()

                if (comments.isEmpty()) {
                    emptyStateContainer.visibility = View.VISIBLE
                    rvComments.visibility = View.GONE
                } else {
                    emptyStateContainer.visibility = View.GONE
                    rvComments.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun setupSocketListeners() {
        socketManager.onNewComment = { commentUuid, commentPostUuid ->
            if (commentPostUuid == postUuid) {
                // Reload comments
                loadComments()
            }
        }
    }

    private fun sendComment() {
        val content = etComment.text.toString().trim()

        if (content.isEmpty()) {
            Toast.makeText(this, "Please write a comment", Toast.LENGTH_SHORT).show()
            return
        }

        val prefs = getSharedPreferences("community_prefs", Context.MODE_PRIVATE)
        val username = prefs.getString("username", "") ?: ""
        val displayName = prefs.getString("display_name", username) ?: username
        val avatarUrl = prefs.getString("avatar_url", null)

        val commentUuid = UUID.randomUUID().toString()

        val comment = LocalComment(
            commentUuid = commentUuid,
            postUuid = postUuid,
            userId = currentUserId,
            username = username,
            displayName = displayName,
            avatarUrl = avatarUrl,
            content = content,
            createdAt = System.currentTimeMillis(),
            syncedToServer = false
        )

        lifecycleScope.launch {
            // Save locally
            database.commentDao().insertComment(comment)

            // Broadcast via socket
            socketManager.sendComment(commentUuid, postUuid, postUserId)

            // Clear input
            etComment.setText("")
            Toast.makeText(this@CommentsActivity, "Comment added", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        fun start(context: Context, postUuid: String, postUserId: Int) {
            val intent = Intent(context, CommentsActivity::class.java).apply {
                putExtra("post_uuid", postUuid)
                putExtra("post_user_id", postUserId)
            }
            context.startActivity(intent)
        }
    }
}