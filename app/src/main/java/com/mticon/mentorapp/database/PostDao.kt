package com.mticon.mentorapp.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PostDao {
    @Query("SELECT * FROM local_posts ORDER BY createdAt DESC")
    fun getAllPosts(): Flow<List<LocalPost>>

    @Query("SELECT * FROM local_posts WHERE postUuid = :postUuid")
    suspend fun getPostByUuid(postUuid: String): LocalPost?

    @Query("SELECT * FROM local_posts WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun getPostsByUser(userId: Int): List<LocalPost>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPost(post: LocalPost)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPosts(posts: List<LocalPost>)

    @Update
    suspend fun updatePost(post: LocalPost)

    @Query("UPDATE local_posts SET content = :content WHERE postUuid = :postUuid")
    suspend fun updatePostContent(postUuid: String, content: String)

    @Query("UPDATE local_posts SET likeCount = :likeCount, isLikedByMe = :isLikedByMe WHERE postUuid = :postUuid")
    suspend fun updatePostLike(postUuid: String, likeCount: Int, isLikedByMe: Boolean)

    @Delete
    suspend fun deletePost(post: LocalPost)

    @Query("DELETE FROM local_posts WHERE postUuid = :postUuid")
    suspend fun deletePostByUuid(postUuid: String)
}