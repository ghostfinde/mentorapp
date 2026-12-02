package com.mticon.mentorapp.models

data class Post(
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
    val createdAt: String,
    var isLikedByMe: Boolean
) {
    fun getTimeAgo(): String {
        // TODO: Implement time ago logic
        return "2h"
    }
}