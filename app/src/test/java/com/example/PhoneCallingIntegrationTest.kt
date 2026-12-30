package com.example

import com.example.data.assistant.AdvancedCommandParsers
import com.example.data.assistant.ContactMatch
import com.example.data.assistant.LocalCommandProcessor
import com.example.data.assistant.LocalCommandResult
import com.example.data.local.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneCallingIntegrationTest {

    @Test
    fun hindiAndHinglishGenericCallCommandsPromptForContact() {
        val genericPhrases = listOf(
            "Call karo",
            "Phone lagao",
            "Call lagalo",
            "Call laga lo",
            "Isko phone karo",
            "Isko call karo",
            "कॉल करो",
            "फोन लगाओ",
            "कॉल लगालो",
            "इसको फोन करो",
            "hey shri isko phone karo"
        )
        for (phrase in genericPhrases) {
            val result = LocalCommandProcessor.process(phrase, AppLanguage.HINGLISH, isOnline = false)
            assertTrue(
                "Expected PromptForContact for '$phrase', got $result",
                result is LocalCommandResult.PromptForContact
            )
        }
    }

    @Test
    fun hindiAndHinglishContactCallCommandsResolveCorrectNameOffline() {
        val cases = listOf(
            "Mummy ko call karo" to "Mummy",
            "Papa ko call karo" to "Papa",
            "Mummy ko call lagalo" to "Mummy",
            "Papa ko phone lagao" to "Papa",
            "call karo mummy ko" to "mummy",
            "call lagalo papa ko" to "papa",
            "phone lagao Rahul ko" to "Rahul",
            "मम्मी को कॉल करो" to "मम्मी",
            "पापा को कॉल करो" to "पापा",
            "पापा को फोन लगाओ" to "पापा",
            "मम्मी को कॉल लगालो" to "मम्मी",
            "hey shri papa ko call karo" to "papa",
            "ok bro mummy ko call lagalo" to "mummy"
        )
        for ((phrase, expectedName) in cases) {
            val result = LocalCommandProcessor.process(phrase, AppLanguage.HINGLISH, isOnline = false)
            assertTrue(
                "Expected CallContact for '$phrase', got $result",
                result is LocalCommandResult.CallContact
            )
            val actual = (result as LocalCommandResult.CallContact).contactName
            assertEquals("Wrong contact name for '$phrase'", expectedName.lowercase(), actual.lowercase())
        }
    }

    @Test
    fun dualSimHintParsedAlongsideHindiCommand() {
        val result = LocalCommandProcessor.process("Papa ko call karo sim 2 se", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(result is LocalCommandResult.CallContact)
        val call = result as LocalCommandResult.CallContact
        assertEquals("papa", call.contactName.lowercase())
        assertEquals(2, call.simSlot)
    }

    @Test
    fun directNumberCommandQueuesConfirmPhoneCall() {
        val result = LocalCommandProcessor.process("9876543210 ko call lagalo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(result is LocalCommandResult.ConfirmPhoneCall)
        val call = result as LocalCommandResult.ConfirmPhoneCall
        assertEquals("9876543210", call.phoneNumber)
    }

    @Test
    fun multiContactDisambiguationMatchesOrdinalsTypeDigitsAndFullName() {
        val matches = listOf(
            ContactMatch("Rahul Sharma", "9876500001", "Mobile"),
            ContactMatch("Rahul Verma", "9876500002", "Work"),
            ContactMatch("Rahul Home", "9876500003", "Home")
        )

        assertEquals(0, AdvancedCommandParsers.matchDisambiguationChoice("first", matches))
        assertEquals(0, AdvancedCommandParsers.matchDisambiguationChoice("pehla", matches))
        assertEquals(1, AdvancedCommandParsers.matchDisambiguationChoice("2", matches))
        assertEquals(1, AdvancedCommandParsers.matchDisambiguationChoice("doosra", matches))
        assertEquals(2, AdvancedCommandParsers.matchDisambiguationChoice("तीसरा", matches))
        assertEquals(1, AdvancedCommandParsers.matchDisambiguationChoice("work", matches))
        assertEquals(2, AdvancedCommandParsers.matchDisambiguationChoice("0003", matches))
        assertEquals(1, AdvancedCommandParsers.matchDisambiguationChoice("call rahul verma", matches))
        assertNull(AdvancedCommandParsers.matchDisambiguationChoice("hello", matches))
    }

    @Test
    fun affirmativeAndNegativeConfirmationsWorkInHindiAndEnglish() {
        assertTrue(AdvancedCommandParsers.isAffirmativeConfirmation("haan"))
        assertTrue(AdvancedCommandParsers.isAffirmativeConfirmation("हाँ"))
        assertTrue(AdvancedCommandParsers.isAffirmativeConfirmation("yes"))
        assertTrue(AdvancedCommandParsers.isAffirmativeConfirmation("lagalo"))
        assertTrue(AdvancedCommandParsers.isNegativeConfirmation("nahi"))
        assertTrue(AdvancedCommandParsers.isNegativeConfirmation("cancel"))
        assertTrue(AdvancedCommandParsers.isNegativeConfirmation("मत करो"))
        assertNotNull(LocalCommandProcessor.process("redial last number", AppLanguage.ENGLISH, isOnline = false))
    }
}
