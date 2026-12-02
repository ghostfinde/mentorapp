package com.mticon.mentorapp.ai

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ChartScanEntity::class],
    version  = 2,
    exportSchema = false
)
abstract class AiDatabase : RoomDatabase() {

    abstract fun chartScanDao(): ChartScanDao

    companion object {
        @Volatile private var INSTANCE: AiDatabase? = null

        /**
         * Every schema change gets a migration here — scan history is the user's
         * own trading record and must survive an app update.
         *
         * Rules when you bump the version:
         *  1. Add a Migration object below and list it in [MIGRATIONS].
         *  2. Only ever ADD columns, with a DEFAULT, so old rows stay valid.
         *  3. Never reintroduce fallbackToDestructiveMigration() to make a build
         *     pass — that silently deletes every scan the user has taken.
         */
        /**
         * v1 → v2: record the setup and the outcome, not just the read.
         *
         * Additive only. Every new column is nullable or carries a DEFAULT, so
         * scans taken before the update survive intact and simply report an
         * unknown pair, no setup, and a pending outcome.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN pair TEXT")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN strategyUsed TEXT")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN entry TEXT")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN stopLoss TEXT")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN takeProfit TEXT")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN rrRatio TEXT")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN strategyNote TEXT")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN outcome TEXT NOT NULL DEFAULT 'pending'")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN outcomeAt INTEGER")
                db.execSQL("ALTER TABLE chart_scans ADD COLUMN note TEXT")
            }
        }

        private val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)

        fun getInstance(context: Context): AiDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AiDatabase::class.java,
                    "ai_scans.db"
                )
                    .addMigrations(*MIGRATIONS)
                    // Downgrades only (a user sideloading an older APK). An
                    // upgrade with a missing migration fails loudly instead.
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
