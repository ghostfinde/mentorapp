package com.mticon.mentorapp.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.mticon.mentorapp.R
import com.mticon.mentorapp.database.LocalComment
import de.hdodenhof.circleimageview.CircleImageView

class CommentAdapter(
    private val comments: List<LocalComment>
) : RecyclerView.Adapter<CommentAdapter.CommentViewHolder>() {

    inner class CommentViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivUserAvatar: CircleImageView = view.findViewById(R.id.ivUserAvatar)
        val tvDisplayName: TextView = view.findViewById(R.id.tvDisplayName)
        val tvUsername: TextView = view.findViewById(R.id.tvUsername)
        val tvCommentTime: TextView = view.findViewById(R.id.tvCommentTime)
        val tvCommentContent: TextView = view.findViewById(R.id.tvCommentContent)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CommentViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_comment, parent, false)
        return CommentViewHolder(view)
    }

    override fun onBindViewHolder(holder: CommentViewHolder, position: Int) {
        val comment = comments[position]

        if (comment.avatarUrl != null) {
            Glide.with(holder.itemView.context)
                .load(comment.avatarUrl)
                .placeholder(R.drawable.app_logo)
                .into(holder.ivUserAvatar)
        }

        holder.tvDisplayName.text = comment.displayName
        holder.tvUsername.text = "@${comment.username}"
        holder.tvCommentContent.text = comment.content
        holder.tvCommentTime.text = getTimeAgo(comment.createdAt)
    }

    override fun getItemCount() = comments.size

    private fun getTimeAgo(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val diff = now - timestamp

        return when {
            diff < 60000 -> "Just now"
            diff < 3600000 -> "${diff / 60000}m"
            diff < 86400000 -> "${diff / 3600000}h"
            diff < 604800000 -> "${diff / 86400000}d"
            else -> "${diff / 604800000}w"
        }
    }
}