package com.mticon.mentorapp.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        LocalPost::class,
        LocalMessage::class,
        LocalComment::class,
        CachedUser::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CommunityDatabase : RoomDatabase() {

    abstract fun postDao(): PostDao
    abstract fun messageDao(): MessageDao
    abstract fun commentDao(): CommentDao
    abstract fun userDao(): UserDao

    companion object {
        @Volatile
        private var INSTANCE: CommunityDatabase? = null

        /**
         * Add a Migration here for every schema bump. Cached posts, comments and
         * messages are what the community screens fall back to when the socket is
         * down, so wiping them turns an offline launch into an empty app.
         */
        private val MIGRATIONS: Array<Migration> = arrayOf()

        fun getDatabase(context: Context): CommunityDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CommunityDatabase::class.java,
                    "community_database"
                )
                    .addMigrations(*MIGRATIONS)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}