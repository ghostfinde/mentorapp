package com.mticon.mentorapp.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CommentDao {
    @Query("SELECT * FROM local_comments WHERE postUuid = :postUuid ORDER BY createdAt ASC")
    fun getCommentsByPost(postUuid: String): Flow<List<LocalComment>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComment(comment: LocalComment)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComments(comments: List<LocalComment>)

    @Delete
    suspend fun deleteComment(comment: LocalComment)
}