package com.mticon.mentorapp.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.mticon.mentorapp.R
import com.mticon.mentorapp.models.Post
import de.hdodenhof.circleimageview.CircleImageView

class PostAdapter(
    private val posts: List<Post>,
    private val onLikeClick: (Post, Int) -> Unit,
    private val onCommentClick: (Post) -> Unit,
    private val onShareClick: (Post) -> Unit,
    private val onUserClick: (Post) -> Unit
) : RecyclerView.Adapter<PostAdapter.PostViewHolder>() {

    inner class PostViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivUserAvatar: CircleImageView = view.findViewById(R.id.ivUserAvatar)
        val tvDisplayName: TextView = view.findViewById(R.id.tvDisplayName)
        val tvUsername: TextView = view.findViewById(R.id.tvUsername)
        val ivVerifiedBadge: ImageView = view.findViewById(R.id.ivVerifiedBadge)
        val tvPostTime: TextView = view.findViewById(R.id.tvPostTime)
        val tvPostContent: TextView = view.findViewById(R.id.tvPostContent)
        val ivPostImage: ImageView = view.findViewById(R.id.ivPostImage)
        val btnLike: View = view.findViewById(R.id.btnLike)
        val ivLikeIcon: ImageView = view.findViewById(R.id.ivLikeIcon)
        val tvLikeCount: TextView = view.findViewById(R.id.tvLikeCount)
        val btnComment: View = view.findViewById(R.id.btnComment)
        val tvCommentCount: TextView = view.findViewById(R.id.tvCommentCount)
        val btnShare: View = view.findViewById(R.id.btnShare)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PostViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_post, parent, false)
        return PostViewHolder(view)
    }

    override fun onBindViewHolder(holder: PostViewHolder, position: Int) {
        val post = posts[position]

        // Load avatar
        if (post.avatarUrl != null) {
            Glide.with(holder.itemView.context)
                .load(post.avatarUrl)
                .placeholder(R.drawable.app_logo)
                .into(holder.ivUserAvatar)
        } else {
            holder.ivUserAvatar.setImageResource(R.drawable.app_logo)
        }

        // Set user info
        holder.tvDisplayName.text = post.displayName
        holder.tvUsername.text = "@${post.username}"
        holder.ivVerifiedBadge.visibility = if (post.verified) View.VISIBLE else View.GONE

        // Set post time
        holder.tvPostTime.text = post.getTimeAgo()

        // Set content
        holder.tvPostContent.text = if (post.content.isNotEmpty()) {
            post.content
        } else {
            "Loading content..." // Will be fetched via P2P
        }

        // Set post image
        if (post.hasMedia && post.mediaUrl != null) {
            holder.ivPostImage.visibility = View.VISIBLE
            Glide.with(holder.itemView.context)
                .load(post.mediaUrl)
                .into(holder.ivPostImage)
        } else {
            holder.ivPostImage.visibility = View.GONE
        }

        // Set like button state
        if (post.isLikedByMe) {
            holder.ivLikeIcon.setImageResource(android.R.drawable.star_big_on)
            holder.ivLikeIcon.setColorFilter(
                ContextCompat.getColor(holder.itemView.context, android.R.color.holo_orange_dark)
            )
            holder.tvLikeCount.setTextColor(
                ContextCompat.getColor(holder.itemView.context, android.R.color.holo_orange_dark)
            )
        } else {
            holder.ivLikeIcon.setImageResource(android.R.drawable.star_big_off)
            holder.ivLikeIcon.setColorFilter(
                ContextCompat.getColor(holder.itemView.context, android.R.color.darker_gray)
            )
            holder.tvLikeCount.setTextColor(
                ContextCompat.getColor(holder.itemView.context, android.R.color.darker_gray)
            )
        }

        holder.tvLikeCount.text = post.likeCount.toString()
        holder.tvCommentCount.text = post.commentCount.toString()

        // Click listeners
        holder.btnLike.setOnClickListener {
            onLikeClick(post, holder.adapterPosition)
        }

        holder.btnComment.setOnClickListener {
            onCommentClick(post)
        }

        holder.btnShare.setOnClickListener {
            onShareClick(post)
        }

        holder.ivUserAvatar.setOnClickListener {
            onUserClick(post)
        }

        holder.tvDisplayName.setOnClickListener {
            onUserClick(post)
        }
    }

    override fun getItemCount() = posts.size
}