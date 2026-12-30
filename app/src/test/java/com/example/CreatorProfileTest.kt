package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.assistant.CreatorProfileMatcher
import com.example.data.assistant.CreatorQueryTopic
import com.example.data.assistant.LocalCommandProcessor
import com.example.data.assistant.LocalCommandResult
import com.example.data.local.AppLanguage
import com.example.data.local.CreatorProfileEntity
import com.example.data.local.ShriAiDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CreatorProfileTest {

    @Test
    fun userSpecifiedHinglishQuestionsMatchOfflineCreatorTopics() {
        val expectations = listOf(
            "Nigam Kumar kaun hai?" to CreatorQueryTopic.FULL_INTRO,
            "SHRI AI kisne banaya?" to CreatorQueryTopic.WHO_CREATED,
            "Tumhare creator ka naam kya hai?" to CreatorQueryTopic.WHO_CREATED,
            "Tumhare developer kaun hain?" to CreatorQueryTopic.WHO_CREATED,
            "Nigam Kumar ki birthday kab hai?" to CreatorQueryTopic.BIRTHDAY,
            "Nigam Kumar ke papa ka naam kya hai?" to CreatorQueryTopic.FATHER_NAME,
            "Nigam Kumar kahan rehte hain?" to CreatorQueryTopic.LOCATION
        )

        for ((question, expectedTopic) in expectations) {
            val result = LocalCommandProcessor.process(question, AppLanguage.HINGLISH, isOnline = false)
            assertTrue(
                "Expected CreatorQuery for '$question' but got $result",
                result is LocalCommandResult.CreatorQuery
            )
            assertEquals(
                "Wrong topic for '$question'",
                expectedTopic,
                (result as LocalCommandResult.CreatorQuery).topic
            )
        }
    }

    @Test
    fun englishAndHindiCreatorQueriesMatchWithWakeWordStripped() {
        val cases = listOf(
            "Hey Shri, who created you?" to CreatorQueryTopic.WHO_CREATED,
            "OK Bro, who is Nigam Kumar?" to CreatorQueryTopic.FULL_INTRO,
            "When is Nigam Kumar's birthday?" to CreatorQueryTopic.BIRTHDAY,
            "Who is Nigam Kumar's father?" to CreatorQueryTopic.FATHER_NAME,
            "Where does Nigam Kumar live?" to CreatorQueryTopic.LOCATION,
            "निगम कुमार कौन हैं?" to CreatorQueryTopic.FULL_INTRO,
            "SHRI AI किसने बनाया?" to CreatorQueryTopic.WHO_CREATED,
            "निगम कुमार का जन्मदिन कब है?" to CreatorQueryTopic.BIRTHDAY,
            "निगम कुमार के पिता का नाम क्या है?" to CreatorQueryTopic.FATHER_NAME,
            "निगम कुमार कहाँ रहते हैं?" to CreatorQueryTopic.LOCATION
        )

        for ((query, expectedTopic) in cases) {
            val result = LocalCommandProcessor.process(query, AppLanguage.ENGLISH, isOnline = false)
            assertTrue("Expected CreatorQuery for '$query' but got $result", result is LocalCommandResult.CreatorQuery)
            assertEquals(expectedTopic, (result as LocalCommandResult.CreatorQuery).topic)
        }
    }

    @Test
    fun privacyGuardNeverConfusesUserWithCreatorAndPreservesCalling() {
        val nonCreatorQueries = listOf(
            "Who am I?",
            "Mera naam kya hai?",
            "Mera birthday kab hai?",
            "Mere papa ka naam kya hai?",
            "Main kahan rehta hoon?",
            "What is the weather today?"
        )
        for (query in nonCreatorQueries) {
            assertNull("Should not match creator profile for '$query'", CreatorProfileMatcher.matchTopic(query))
            val offlineResult = LocalCommandProcessor.process(query, AppLanguage.HINGLISH, isOnline = false)
            assertTrue(
                "Offline non-creator query '$query' must not return CreatorQuery but got $offlineResult",
                offlineResult !is LocalCommandResult.CreatorQuery
            )
            val onlineResult = LocalCommandProcessor.process(query, AppLanguage.HINGLISH, isOnline = true)
            assertEquals("Expected PassToAi for '$query'", LocalCommandResult.PassToAi, onlineResult)
        }

        val callResult = LocalCommandProcessor.process("Nigam ko call karo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue("Expected CallContact for 'Nigam ko call karo' but got $callResult", callResult is LocalCommandResult.CallContact)
        assertEquals("nigam", (callResult as LocalCommandResult.CallContact).contactName.lowercase())
    }

    @Test
    fun formattedResponsesContainExactOfficialProfileDetailsOnly() {
        val profile = CreatorProfileEntity.official()

        val expectedHinglishIntro =
            "Mere creator ka naam Nigam Kumar hai. Unka janm 15 June 2008 ko hua tha. Unka gaon Banawan, Post Mansoor Nagar, Jila Hardoi, Uttar Pradesh mein hai. Unke pita ka naam Ajay Pal hai. Unhone SHRI AI ko ek intelligent offline aur online personal assistant banane ke sapne ke saath shuru kiya."
        assertEquals(
            expectedHinglishIntro,
            CreatorProfileMatcher.formatReply(CreatorQueryTopic.FULL_INTRO, profile, AppLanguage.HINGLISH)
        )
        assertEquals(
            expectedHinglishIntro,
            CreatorProfileMatcher.formatReply(CreatorQueryTopic.WHO_CREATED, profile, AppLanguage.HINGLISH)
        )

        val expectedEnglishIntro =
            "Nigam Kumar is the founder and creator of SHRI AI. He started this project with the dream of creating an intelligent personal AI assistant that can work both offline and online and help people through natural voice commands."
        assertEquals(
            expectedEnglishIntro,
            CreatorProfileMatcher.formatReply(CreatorQueryTopic.WHO_CREATED, profile, AppLanguage.ENGLISH)
        )

        assertEquals(
            "Nigam Kumar ka birthday 15 June 2008 ko hai.",
            CreatorProfileMatcher.formatReply(CreatorQueryTopic.BIRTHDAY, profile, AppLanguage.HINGLISH)
        )
        assertEquals(
            "Nigam Kumar ke papa ka naam Ajay Pal hai.",
            CreatorProfileMatcher.formatReply(CreatorQueryTopic.FATHER_NAME, profile, AppLanguage.HINGLISH)
        )
        assertEquals(
            "Nigam Kumar gaon Banawan, Post Mansoor Nagar, Jila Hardoi, Uttar Pradesh, India mein rehte hain.",
            CreatorProfileMatcher.formatReply(CreatorQueryTopic.LOCATION, profile, AppLanguage.HINGLISH)
        )

        val hindiLocation = CreatorProfileMatcher.formatReply(CreatorQueryTopic.LOCATION, profile, AppLanguage.HINDI)
        assertTrue(hindiLocation.contains("Banawan"))
        assertTrue(hindiLocation.contains("Mansoor Nagar"))
        assertTrue(hindiLocation.contains("Hardoi"))
        assertTrue(hindiLocation.contains("Uttar Pradesh"))
        assertTrue(hindiLocation.contains("India"))
    }

    @Test
    fun roomDatabaseSeedsOfficialCreatorProfileOnFreshInstallAndMigration() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "creator_profile_test.db"
        context.deleteDatabase(dbName)

        // Fresh install via ShriAiDatabase singleton factory path (with seed callback)
        val db = ShriAiDatabase.getInstance(context)
        try {
            val stored = db.dao().getCreatorProfile()
            assertNotNull("Creator profile must be seeded automatically", stored)
            assertEquals(CreatorProfileEntity.OFFICIAL_ID, stored!!.id)
            assertEquals("Nigam Kumar", stored.fullName)
            assertEquals("15 June 2008", stored.dateOfBirth)
            assertEquals("Banawan", stored.village)
            assertEquals("Mansoor Nagar", stored.post)
            assertEquals("Hardoi", stored.district)
            assertEquals("Uttar Pradesh", stored.state)
            assertEquals("India", stored.country)
            assertEquals("Ajay Pal", stored.fatherName)
            assertEquals(CreatorProfileEntity.OFFICIAL_HINGLISH_INTRO, stored.hinglishIntro)
            assertEquals(CreatorProfileEntity.OFFICIAL_ENGLISH_INTRO, stored.englishIntro)
        } finally {
            db.close()
        }

        // Verify MIGRATION_2_3 creates and seeds creator_profile without losing v2 tables
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `chat_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                        )
                        db.execSQL("INSERT INTO `chat_sessions` (`title`, `createdAt`) VALUES ('Saved Chat', 12345)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val rawDb = helper.writableDatabase
            ShriAiDatabase.MIGRATION_2_3.migrate(rawDb)

            rawDb.query("SELECT `title` FROM `chat_sessions`").use { cursor ->
                assertTrue("Existing v2 data must survive MIGRATION_2_3", cursor.moveToFirst())
                assertEquals("Saved Chat", cursor.getString(0))
            }

            rawDb.query("SELECT `fullName`, `dateOfBirth`, `village`, `post`, `district`, `state`, `country`, `fatherName` FROM `creator_profile` WHERE `id` = 1").use { cursor ->
                assertTrue("Creator profile must exist after MIGRATION_2_3", cursor.moveToFirst())
                assertEquals("Nigam Kumar", cursor.getString(0))
                assertEquals("15 June 2008", cursor.getString(1))
                assertEquals("Banawan", cursor.getString(2))
                assertEquals("Mansoor Nagar", cursor.getString(3))
                assertEquals("Hardoi", cursor.getString(4))
                assertEquals("Uttar Pradesh", cursor.getString(5))
                assertEquals("India", cursor.getString(6))
                assertEquals("Ajay Pal", cursor.getString(7))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun inMemoryDaoInsertIgnorePreservesSingleOfficialRecord() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ShriAiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.dao().insertCreatorProfileIfMissing(CreatorProfileEntity.official())
            val second = CreatorProfileEntity.official().copy(fullName = "Should Not Overwrite")
            db.dao().insertCreatorProfileIfMissing(second)
            val stored = db.dao().getCreatorProfile()
            assertNotNull(stored)
            assertEquals("Nigam Kumar", stored!!.fullName)
        } finally {
            db.close()
        }
    }
}
