package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "creator_profile")
data class CreatorProfileEntity(
    @PrimaryKey val id: Int = OFFICIAL_ID,
    val fullName: String = OFFICIAL_FULL_NAME,
    val dateOfBirth: String = OFFICIAL_DOB,
    val village: String = OFFICIAL_VILLAGE,
    val post: String = OFFICIAL_POST,
    val district: String = OFFICIAL_DISTRICT,
    val state: String = OFFICIAL_STATE,
    val country: String = OFFICIAL_COUNTRY,
    val fatherName: String = OFFICIAL_FATHER_NAME,
    val projectTitle: String = OFFICIAL_PROJECT_TITLE,
    val englishIntro: String = OFFICIAL_ENGLISH_INTRO,
    val hinglishIntro: String = OFFICIAL_HINGLISH_INTRO
) {
    companion object {
        const val OFFICIAL_ID = 1
        const val OFFICIAL_FULL_NAME = "Nigam Kumar"
        const val OFFICIAL_DOB = "15 June 2008"
        const val OFFICIAL_VILLAGE = "Banawan"
        const val OFFICIAL_POST = "Mansoor Nagar"
        const val OFFICIAL_DISTRICT = "Hardoi"
        const val OFFICIAL_STATE = "Uttar Pradesh"
        const val OFFICIAL_COUNTRY = "India"
        const val OFFICIAL_FATHER_NAME = "Ajay Pal"
        const val OFFICIAL_PROJECT_TITLE = "SHRI AI – Intelligent Offline + Online Personal AI Assistant"
        const val OFFICIAL_ENGLISH_INTRO =
            "Nigam Kumar is the founder and creator of SHRI AI. He started this project with the dream of creating an intelligent personal AI assistant that can work both offline and online and help people through natural voice commands."
        const val OFFICIAL_HINGLISH_INTRO =
            "Mere creator ka naam Nigam Kumar hai. Unka janm 15 June 2008 ko hua tha. Unka gaon Banawan, Post Mansoor Nagar, Jila Hardoi, Uttar Pradesh mein hai. Unke pita ka naam Ajay Pal hai. Unhone SHRI AI ko ek intelligent offline aur online personal assistant banane ke sapne ke saath shuru kiya."

        fun official(): CreatorProfileEntity = CreatorProfileEntity()
    }
}
