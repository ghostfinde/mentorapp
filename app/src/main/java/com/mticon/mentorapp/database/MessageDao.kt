package com.mticon.mentorapp.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM local_messages WHERE roomUuid = :roomUuid ORDER BY createdAt ASC")
    fun getMessagesByRoom(roomUuid: String): Flow<List<LocalMessage>>

    @Query("SELECT * FROM local_messages WHERE messageUuid = :messageUuid")
    suspend fun getMessageByUuid(messageUuid: String): LocalMessage?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: LocalMessage)

    @Update
    suspend fun updateMessage(message: LocalMessage)

    @Query("UPDATE local_messages SET isRead = 1 WHERE roomUuid = :roomUuid AND isSentByMe = 0")
    suspend fun markRoomMessagesAsRead(roomUuid: String)

    @Query("UPDATE local_messages SET deliveryStatus = :status WHERE messageUuid = :messageUuid")
    suspend fun updateMessageStatus(messageUuid: String, status: String)
}