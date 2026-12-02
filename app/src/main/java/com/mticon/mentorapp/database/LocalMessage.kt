package com.mticon.mentorapp.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_messages")
data class LocalMessage(
    @PrimaryKey
    val messageUuid: String,
    val roomUuid: String,
    val senderId: Int,
    val receiverId: Int,
    val content: String,
    val mediaUrl: String?,
    val createdAt: Long,
    val isRead: Boolean,
    val isSentByMe: Boolean,
    val deliveryStatus: String // pending, sent, delivered, failed
)