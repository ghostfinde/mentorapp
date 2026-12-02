package com.mticon.mentorapp.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_posts")
data class LocalPost(
    @PrimaryKey
    val postUuid: String,
    val userId: Int,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val verified: Boolean,
    val content: String,
    val mediaUrl: String?,
    val hasMedia: Boolean,
    var likeCount: Int,
    val commentCount: Int,
    var isLikedByMe: Boolean,
    val createdAt: Long,
    val syncedToServer: Boolean = false
)