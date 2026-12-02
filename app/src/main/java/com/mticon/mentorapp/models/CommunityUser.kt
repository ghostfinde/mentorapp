package com.mticon.mentorapp.models

data class CommunityUser(
    val userId: Int,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val bio: String?,
    val tradingStyle: String?,
    val verified: Boolean,
    val isOnline: Boolean,
    val followerCount: Int,
    val followingCount: Int,
    val postCount: Int,
    val createdAt: String
)