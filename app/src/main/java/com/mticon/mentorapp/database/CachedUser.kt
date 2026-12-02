package com.mticon.mentorapp.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_users")
data class CachedUser(
    @PrimaryKey
    val userId: Int,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val bio: String?,
    val verified: Boolean,
    val cachedAt: Long
)