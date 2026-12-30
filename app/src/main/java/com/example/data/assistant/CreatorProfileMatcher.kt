package com.example.data.assistant

import com.example.data.local.AppLanguage
import com.example.data.local.CreatorProfileEntity
import java.util.Locale

enum class CreatorQueryTopic {
    FULL_INTRO,
    WHO_CREATED,
    BIRTHDAY,
    FATHER_NAME,
    LOCATION
}

/**
 * Strict, offline creator-profile intent matcher and response formatter.
 *
 * Privacy & accuracy invariants:
 * - Only matches explicit questions about the creator/founder/developer (Nigam Kumar) or who created SHRI AI.
 * - Never matches questions about the current app user ("who am I?", "mera birthday kab hai?").
 * - Never invents additional personal information beyond the stored [CreatorProfileEntity].
 */
object CreatorProfileMatcher {

    fun matchTopic(rawInput: String): CreatorQueryTopic? {
        val norm = rawInput
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("""^(?:hey\s+shri|hey\s+shiri|hey\s+siri|hey\s+bro|ok\s+bro|okay\s+bro|shri)[,\s]+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('?', '.', '!')

        if (norm.isBlank()) return null

        val mentionsNigam = listOf("nigam kumar", "nigam", "निगम कुमार", "निगम").any { norm.contains(it) }
        val mentionsCreatorRole = listOf(
            "creator", "founder", "developer", "maker", "author", "owner",
            "क्रिएटर", "डेवलपर", "फाउंडर", "बनाने वाले", "मालिक", "किसने बनाया",
            "kisne banaya", "banaya hai", "banaya tha", "who made", "who created",
            "who built", "who developed", "who founded", "built you", "made you",
            "created you", "developed you"
        ).any { norm.contains(it) }

        // Guard: never confuse the current app user with the creator
        if (!mentionsNigam && !mentionsCreatorRole) {
            return null
        }

        val asksBirthday = listOf(
            "birthday", "bday", "birth day", "date of birth", "dob", "janm", "janam",
            "born", "age", "बर्थडे", "जन्मदिन", "जन्म", "पैदा"
        ).any { norm.contains(it) }
        if (asksBirthday) return CreatorQueryTopic.BIRTHDAY

        val asksFather = listOf(
            "father", "papa", "pita", "dad", "पिता", "पापा"
        ).any { norm.contains(it) }
        if (asksFather) return CreatorQueryTopic.FATHER_NAME

        val asksLocation = listOf(
            "kahan rehte", "kaha rehte", "kahan ke", "kaha ke", "rehta hai", "rehte hain",
            "where does", "where is", "live", "lives", "from", "address", "village", "gaon",
            "post", "district", "jila", "state", "city", "home town", "hometown",
            "कहां रहते", "कहाँ रहते", "गांव", "गाँव", "जिला", "पता"
        ).any { norm.contains(it) }
        if (asksLocation) return CreatorQueryTopic.LOCATION

        val asksWhoMadeApp = listOf(
            "shri ai kisne", "kisne banaya", "who made shri", "who created shri",
            "who built shri", "who developed shri", "who founded shri",
            "made you", "created you", "built you", "developed you",
            "creator ka naam", "developer ka naam", "founder ka naam",
            "developer kaun", "creator kaun", "founder kaun", "owner kaun",
            "क्रिएटर", "डेवलपर", "किसने बनाया"
        ).any { norm.contains(it) }
        if (asksWhoMadeApp) return CreatorQueryTopic.WHO_CREATED

        if (mentionsNigam) {
            return CreatorQueryTopic.FULL_INTRO
        }

        return CreatorQueryTopic.WHO_CREATED
    }

    fun formatReply(
        topic: CreatorQueryTopic,
        profile: CreatorProfileEntity,
        language: AppLanguage
    ): String {
        return when (topic) {
            CreatorQueryTopic.FULL_INTRO -> when (language) {
                AppLanguage.ENGLISH ->
                    "${profile.englishIntro} Date of birth: ${profile.dateOfBirth}. Father's name: ${profile.fatherName}. Address: Village ${profile.village}, Post ${profile.post}, District ${profile.district}, ${profile.state}, ${profile.country}."
                AppLanguage.HINDI ->
                    "मेरे क्रिएटर का नाम ${profile.fullName} है। उनका जन्म ${profile.dateOfBirth} को हुआ था। उनका गाँव ${profile.village}, पोस्ट ${profile.post}, जिला ${profile.district}, ${profile.state}, ${profile.country} में है। उनके पिता का नाम ${profile.fatherName} है। उन्होंने SHRI AI को एक इंटेलिजेंट ऑफ़लाइन और ऑनलाइन पर्सनल असिस्टेंट बनाने के सपने के साथ शुरू किया।"
                AppLanguage.HINGLISH -> profile.hinglishIntro
            }

            CreatorQueryTopic.WHO_CREATED -> when (language) {
                AppLanguage.ENGLISH -> profile.englishIntro
                AppLanguage.HINDI ->
                    "SHRI AI के संस्थापक और क्रिएटर ${profile.fullName} हैं। उन्होंने इसे एक इंटेलिजेंट ऑफ़लाइन और ऑनलाइन पर्सनल AI असिस्टेंट बनाने के सपने के साथ शुरू किया।"
                AppLanguage.HINGLISH -> profile.hinglishIntro
            }

            CreatorQueryTopic.BIRTHDAY -> when (language) {
                AppLanguage.ENGLISH ->
                    "${profile.fullName}'s date of birth is ${profile.dateOfBirth}."
                AppLanguage.HINDI ->
                    "${profile.fullName} का जन्मदिन ${profile.dateOfBirth} को है।"
                AppLanguage.HINGLISH ->
                    "${profile.fullName} ka birthday ${profile.dateOfBirth} ko hai."
            }

            CreatorQueryTopic.FATHER_NAME -> when (language) {
                AppLanguage.ENGLISH ->
                    "${profile.fullName}'s father's name is ${profile.fatherName}."
                AppLanguage.HINDI ->
                    "${profile.fullName} के पिता का नाम ${profile.fatherName} है।"
                AppLanguage.HINGLISH ->
                    "${profile.fullName} ke papa ka naam ${profile.fatherName} hai."
            }

            CreatorQueryTopic.LOCATION -> when (language) {
                AppLanguage.ENGLISH ->
                    "${profile.fullName} is from Village ${profile.village}, Post ${profile.post}, District ${profile.district}, ${profile.state}, ${profile.country}."
                AppLanguage.HINDI ->
                    "${profile.fullName} गाँव ${profile.village}, पोस्ट ${profile.post}, जिला ${profile.district}, ${profile.state}, ${profile.country} में रहते हैं।"
                AppLanguage.HINGLISH ->
                    "${profile.fullName} gaon ${profile.village}, Post ${profile.post}, Jila ${profile.district}, ${profile.state}, ${profile.country} mein rehte hain."
            }
        }
    }
}
