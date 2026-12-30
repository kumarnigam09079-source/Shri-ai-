package com.example

import com.example.data.assistant.AdvancedCommandParsers
import com.example.data.assistant.DeviceSettingTarget
import com.example.data.assistant.DualWakeWordMatcher
import com.example.data.assistant.LocalCommandProcessor
import com.example.data.assistant.LocalCommandResult
import com.example.data.assistant.ReelCommand
import com.example.data.assistant.VolumeAction
import com.example.data.assistant.WakeWordType
import com.example.data.local.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DualWakeWordAndCommandsTest {

    @Before
    fun setUp() {
        DualWakeWordMatcher.resetCooldown()
    }

    @Test
    fun testHeyShriEnglishAndHindiSeparately() {
        val en = DualWakeWordMatcher.detect("Hey Shri", nowMs = 1_000L)
        assertNotNull(en)
        assertEquals(WakeWordType.HEY_SHRI, en!!.type)
        assertEquals("जी, बताइए।", en.type.spokenReply)
        assertNull(en.trailingCommand)

        val enWithCmd = DualWakeWordMatcher.detect("Hey Shri what is the time", nowMs = 2_000L)
        assertNotNull(enWithCmd)
        assertEquals(WakeWordType.HEY_SHRI, enWithCmd!!.type)
        assertEquals("what is the time", enWithCmd.trailingCommand)

        val hi = DualWakeWordMatcher.detect("हे श्री टॉर्च चालू करो", nowMs = 3_000L)
        assertNotNull(hi)
        assertEquals(WakeWordType.HEY_SHRI, hi!!.type)
        assertEquals("जी, बताइए।", hi.type.spokenReply)
        assertEquals("टॉर्च चालू करो", hi.trailingCommand)
    }

    @Test
    fun testAllFiveNewWakeWordsEnglishAndHindi() {
        val cases = listOf(
            "Hey Siri" to WakeWordType.HEY_SIRI,
            "hey siree" to WakeWordType.HEY_SIRI,
            "हे सिरी" to WakeWordType.HEY_SIRI,
            "Hey Shiri" to WakeWordType.HEY_SHIRI,
            "hey shiree" to WakeWordType.HEY_SHIRI,
            "हे शिरी" to WakeWordType.HEY_SHIRI,
            "Hey Bro" to WakeWordType.HEY_BRO,
            "hey broh" to WakeWordType.HEY_BRO,
            "हे ब्रो" to WakeWordType.HEY_BRO,
            "OK Bro" to WakeWordType.OK_BRO,
            "okay bro" to WakeWordType.OK_BRO,
            "ओके ब्रो" to WakeWordType.OK_BRO
        )
        var t = 1_000L
        for ((phrase, expectedType) in cases) {
            val hit = DualWakeWordMatcher.detect(phrase, nowMs = t)
            assertNotNull("Expected match for '$phrase'", hit)
            assertEquals("Wrong type for '$phrase'", expectedType, hit!!.type)
            assertEquals("जी, बताइए।", hit.type.spokenReply)
            t += 1_000L
        }

        val withCmd = DualWakeWordMatcher.detect("ओके ब्रो पापा को कॉल करो", nowMs = 20_000L)
        assertNotNull(withCmd)
        assertEquals(WakeWordType.OK_BRO, withCmd!!.type)
        assertEquals("पापा को कॉल करो", withCmd.trailingCommand)

        val shiriWithCmd = DualWakeWordMatcher.detect("हे शिरी होम स्क्रीन खोलो", nowMs = 21_000L)
        assertNotNull(shiriWithCmd)
        assertEquals(WakeWordType.HEY_SHIRI, shiriWithCmd!!.type)
        assertEquals("होम स्क्रीन खोलो", shiriWithCmd.trailingCommand)
    }

    @Test
    fun testOldWakeWordsAndFalsePositivesRejected() {
        val rejected = listOf(
            // Completely removed old wake words
            "OK Shri",
            "okay shri",
            "ok shree",
            "ओके श्री",
            "Hey Teri",
            "hey terry",
            "हे तेरी",
            "OK Teri",
            "okay teri",
            "ओके तेरी",
            // Loose noise / homophones / bare "bro" / TV chatter
            "hey free",
            "hey tree",
            "hey street",
            "hey stream",
            "hey shreya",
            "ok three",
            "ok free",
            "bro what is up",
            "my brother is home",
            "hey diary",
            "ok very",
            "good evening friend",
            "watching youtube videos with my friend and then hey shri said hello everyone at home"
        )
        for (phrase in rejected) {
            assertNull("Must REJECT '$phrase'", DualWakeWordMatcher.detect(phrase, nowMs = 1_000L))
        }
    }

    @Test
    fun testWakeWordCooldownDeduplication() {
        val first = DualWakeWordMatcher.detect("Hey Shri", nowMs = 10_000L)!!
        assertTrue(DualWakeWordMatcher.shouldAcceptTrigger(first, cooldownMs = 3_500L))

        val duplicate = DualWakeWordMatcher.detect("Hey Shri", nowMs = 12_000L)!!
        assertFalse(DualWakeWordMatcher.shouldAcceptTrigger(duplicate, cooldownMs = 3_500L))

        val differentTooSoon = DualWakeWordMatcher.detect("OK Bro", nowMs = 10_800L)!!
        assertFalse(DualWakeWordMatcher.shouldAcceptTrigger(differentTooSoon, cooldownMs = 3_500L))

        val differentAfterShortGap = DualWakeWordMatcher.detect("OK Bro", nowMs = 12_500L)!!
        assertTrue(DualWakeWordMatcher.shouldAcceptTrigger(differentAfterShortGap, cooldownMs = 3_500L))

        val sameAfterCooldown = DualWakeWordMatcher.detect("OK Bro", nowMs = 16_500L)!!
        assertTrue(DualWakeWordMatcher.shouldAcceptTrigger(sameAfterCooldown, cooldownMs = 3_500L))

        DualWakeWordMatcher.resetCooldown()
        val afterReset = DualWakeWordMatcher.detect("OK Bro", nowMs = 16_600L)!!
        assertTrue(DualWakeWordMatcher.shouldAcceptTrigger(afterReset, cooldownMs = 3_500L))
    }

    @Test
    fun testGenericCallPromptsAskWhoToCall() {
        val genericPhrases = listOf(
            "Call lagao",
            "Call karo",
            "Phone karo",
            "Phone lagao",
            "Number mila do",
            "Call mila do",
            "Phone laga do",
            "Kisi ko phone karo",
            "Make a call",
            "Call someone",
            "Dial a number",
            "OK Bro call lagao",
            "Hey Shri make a call"
        )
        for (phrase in genericPhrases) {
            val result = LocalCommandProcessor.process(phrase, AppLanguage.HINGLISH, isOnline = false)
            assertTrue("Expected PromptForContact for '$phrase', got $result", result is LocalCommandResult.PromptForContact)
        }
    }

    @Test
    fun testNamedHindiHinglishAndEnglishCallCommands() {
        val cases = listOf(
            "Papa ko call karo" to "Papa",
            "Mummy ko phone lagao" to "Mummy",
            "Rahul ko call karo" to "Rahul",
            "Rahul se baat karao" to "Rahul",
            "Rahul ko dial karo" to "Rahul",
            "Call Papa" to "Papa",
            "Phone Rahul" to "Rahul"
        )
        for ((phrase, expectedName) in cases) {
            val result = LocalCommandProcessor.process(phrase, AppLanguage.HINGLISH, isOnline = false)
            assertTrue("Expected CallContact for '$phrase', got $result", result is LocalCommandResult.CallContact)
            assertEquals(expectedName, (result as LocalCommandResult.CallContact).contactName)
        }
    }

    @Test
    fun testVerbalCallConfirmations() {
        assertTrue(AdvancedCommandParsers.isAffirmativeConfirmation("Haan"))
        assertTrue(AdvancedCommandParsers.isAffirmativeConfirmation("Yes"))
        assertTrue(AdvancedCommandParsers.isAffirmativeConfirmation("Kar do"))
        assertTrue(AdvancedCommandParsers.isAffirmativeConfirmation("हाँ"))
        assertFalse(AdvancedCommandParsers.isAffirmativeConfirmation("Nahi"))

        assertTrue(AdvancedCommandParsers.isNegativeConfirmation("Nahi"))
        assertTrue(AdvancedCommandParsers.isNegativeConfirmation("No"))
        assertTrue(AdvancedCommandParsers.isNegativeConfirmation("Cancel"))
        assertTrue(AdvancedCommandParsers.isNegativeConfirmation("नहीं"))
        assertFalse(AdvancedCommandParsers.isNegativeConfirmation("Yes"))
    }

    @Test
    fun testVoicePhoneControlsAndLimits() {
        val yt = LocalCommandProcessor.process("YouTube kholo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(yt is LocalCommandResult.OpenApp)
        assertEquals("YouTube", (yt as LocalCommandResult.OpenApp).appName)

        val ig = LocalCommandProcessor.process("Instagram kholo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(ig is LocalCommandResult.OpenApp)
        assertEquals("Instagram", (ig as LocalCommandResult.OpenApp).appName)

        val cam = LocalCommandProcessor.process("Camera kholo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(cam is LocalCommandResult.OpenApp)
        assertEquals("Camera", (cam as LocalCommandResult.OpenApp).appName)

        val settings = LocalCommandProcessor.process("Settings kholo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(settings is LocalCommandResult.OpenDeviceSettings)
        assertEquals(DeviceSettingTarget.SETTINGS, (settings as LocalCommandResult.OpenDeviceSettings).target)

        val volUp = LocalCommandProcessor.process("Volume badhao", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(volUp is LocalCommandResult.AdjustVolume)
        assertEquals(VolumeAction.UP, (volUp as LocalCommandResult.AdjustVolume).action)

        val volDown = LocalCommandProcessor.process("Volume kam karo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(volDown is LocalCommandResult.AdjustVolume)
        assertEquals(VolumeAction.DOWN, (volDown as LocalCommandResult.AdjustVolume).action)

        val back = LocalCommandProcessor.process("Back jao", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(back is LocalCommandResult.NavigateBack)

        val home = LocalCommandProcessor.process("Home screen kholo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(home is LocalCommandResult.NavigateHome)

        val scrollReels = LocalCommandProcessor.process("Reels scroll karo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(scrollReels is LocalCommandResult.ReelAction)
        assertEquals(ReelCommand.NEXT, (scrollReels as LocalCommandResult.ReelAction).command)

        val agliReel = LocalCommandProcessor.process("Agli reel dikhao", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(agliReel is LocalCommandResult.ReelAction)
        assertEquals(ReelCommand.NEXT, (agliReel as LocalCommandResult.ReelAction).command)

        val pichhliReel = LocalCommandProcessor.process("Pichhli reel dikhao", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(pichhliReel is LocalCommandResult.ReelAction)
        assertEquals(ReelCommand.PREVIOUS, (pichhliReel as LocalCommandResult.ReelAction).command)

        val internetOff = LocalCommandProcessor.process("Internet band karo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(internetOff is LocalCommandResult.InternetControlUnavailable)

        val timeHinglish = LocalCommandProcessor.process("Abhi kitna time hua?", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(timeHinglish is LocalCommandResult.Handled)

        val dateHinglish = LocalCommandProcessor.process("Aaj kya date hai?", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(dateHinglish is LocalCommandResult.Handled)

        val callPapa = LocalCommandProcessor.process("Papa ko phone lagao", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(callPapa is LocalCommandResult.CallContact)
        assertEquals("Papa", (callPapa as LocalCommandResult.CallContact).contactName)
    }
}
