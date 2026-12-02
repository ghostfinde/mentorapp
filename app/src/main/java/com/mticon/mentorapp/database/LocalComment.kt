package com.mticon.mentorapp.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_comments")
data class LocalComment(
    @PrimaryKey
    val commentUuid: String,
    val postUuid: String,
    val userId: Int,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val content: String,
    val createdAt: Long,
    val syncedToServer: Boolean = false
)