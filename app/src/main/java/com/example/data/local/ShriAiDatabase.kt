package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        ReminderEntity::class,
        QuickNoteEntity::class,
        CreatorProfileEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class ShriAiDatabase : RoomDatabase() {
    abstract fun dao(): ShriAiDao

    companion object {
        @Volatile
        private var INSTANCE: ShriAiDatabase? = null

        private const val CREATE_CREATOR_PROFILE_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS `creator_profile` (
                `id` INTEGER NOT NULL,
                `fullName` TEXT NOT NULL,
                `dateOfBirth` TEXT NOT NULL,
                `village` TEXT NOT NULL,
                `post` TEXT NOT NULL,
                `district` TEXT NOT NULL,
                `state` TEXT NOT NULL,
                `country` TEXT NOT NULL,
                `fatherName` TEXT NOT NULL,
                `projectTitle` TEXT NOT NULL,
                `englishIntro` TEXT NOT NULL,
                `hinglishIntro` TEXT NOT NULL,
                PRIMARY KEY(`id`)
            )
        """

        private fun seedOfficialCreatorProfile(db: SupportSQLiteDatabase) {
            db.execSQL(CREATE_CREATOR_PROFILE_TABLE_SQL)
            db.execSQL(
                """
                INSERT OR IGNORE INTO `creator_profile` (
                    `id`, `fullName`, `dateOfBirth`, `village`, `post`,
                    `district`, `state`, `country`, `fatherName`,
                    `projectTitle`, `englishIntro`, `hinglishIntro`
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any>(
                    CreatorProfileEntity.OFFICIAL_ID,
                    CreatorProfileEntity.OFFICIAL_FULL_NAME,
                    CreatorProfileEntity.OFFICIAL_DOB,
                    CreatorProfileEntity.OFFICIAL_VILLAGE,
                    CreatorProfileEntity.OFFICIAL_POST,
                    CreatorProfileEntity.OFFICIAL_DISTRICT,
                    CreatorProfileEntity.OFFICIAL_STATE,
                    CreatorProfileEntity.OFFICIAL_COUNTRY,
                    CreatorProfileEntity.OFFICIAL_FATHER_NAME,
                    CreatorProfileEntity.OFFICIAL_PROJECT_TITLE,
                    CreatorProfileEntity.OFFICIAL_ENGLISH_INTRO,
                    CreatorProfileEntity.OFFICIAL_HINGLISH_INTRO
                )
            )
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                seedOfficialCreatorProfile(db)
            }
        }

        private val seedCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                seedOfficialCreatorProfile(db)
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                seedOfficialCreatorProfile(db)
            }
        }

        fun getInstance(context: Context): ShriAiDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ShriAiDatabase::class.java,
                    "shri_ai_db"
                )
                    .addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .addCallback(seedCallback)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
