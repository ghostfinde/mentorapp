package com.mticon.mentorapp.database

import androidx.room.*

@Dao
interface UserDao {
    @Query("SELECT * FROM cached_users WHERE userId = :userId")
    suspend fun getCachedUser(userId: Int): CachedUser?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun cacheUser(user: CachedUser)

    @Query("DELETE FROM cached_users WHERE cachedAt < :expiryTime")
    suspend fun deleteExpiredCache(expiryTime: Long)
}