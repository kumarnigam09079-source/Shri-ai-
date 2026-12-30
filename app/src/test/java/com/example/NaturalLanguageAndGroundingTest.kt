package com.example

import com.example.data.ai.SearchGroundingPolicy
import com.example.data.assistant.DeviceSettingTarget
import com.example.data.assistant.LocalCommandProcessor
import com.example.data.assistant.LocalCommandResult
import com.example.data.assistant.VolumeAction
import com.example.data.local.AppLanguage
import com.example.data.local.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalLanguageAndGroundingTest {

    @Test
    fun lockScreen_recognizesHindiHinglishAndSlangSynonyms() {
        val phrases = listOf(
            "Phone lock karo",
            "Mobile lock kar do",
            "Mera phone lock kar do",
            "Screen band kar do",
            "Phone ko lock maar do",
            "Ab phone lock kar do",
            "Yaar lock the phone please"
        )
        phrases.forEach { phrase ->
            val result = LocalCommandProcessor.process(phrase, AppLanguage.HINGLISH, isOnline = false)
            assertEquals("Failed for: $phrase", LocalCommandResult.LockScreen, result)
        }
    }

    @Test
    fun flashlight_recognizesNaturalAndFollowUpSynonyms() {
        assertEquals(
            LocalCommandResult.ToggleFlashlight(true),
            LocalCommandProcessor.process("Light jala do", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.ToggleFlashlight(true),
            LocalCommandProcessor.process("Flashlight chalu karo", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.ToggleFlashlight(false),
            LocalCommandProcessor.process("Torch bhi band kar do", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.ToggleFlashlight(false),
            LocalCommandProcessor.process("Light off kar do", AppLanguage.HINGLISH, isOnline = false)
        )
    }

    @Test
    fun volume_recognizesHindiHinglishSynonyms() {
        assertEquals(
            LocalCommandResult.AdjustVolume(VolumeAction.UP),
            LocalCommandProcessor.process("Awaaz tez karo", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.AdjustVolume(VolumeAction.DOWN),
            LocalCommandProcessor.process("Awaaz kam karo", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.AdjustVolume(VolumeAction.MUTE),
            LocalCommandProcessor.process("Awaaz band kar do", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.AdjustVolume(VolumeAction.UP),
            LocalCommandProcessor.process("Volume badhao", AppLanguage.HINGLISH, isOnline = false)
        )
    }

    @Test
    fun deviceSettings_opensHotspotAndMobileDataHonestly() {
        val hotspot1 = LocalCommandProcessor.process("Hotspot kholo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(hotspot1 is LocalCommandResult.OpenDeviceSettings && hotspot1.target == DeviceSettingTarget.HOTSPOT)

        val hotspot2 = LocalCommandProcessor.process("Open hotspot settings", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(hotspot2 is LocalCommandResult.OpenDeviceSettings && hotspot2.target == DeviceSettingTarget.HOTSPOT)

        val mobileData = LocalCommandProcessor.process("Mobile data settings kholo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(mobileData is LocalCommandResult.OpenDeviceSettings && mobileData.target == DeviceSettingTarget.MOBILE_DATA)

        // Direct "turn off internet/wifi" must still return honest unavailable notice instead of claiming success
        val directOff = LocalCommandProcessor.process("Internet band karo", AppLanguage.HINGLISH, isOnline = false)
        assertEquals(LocalCommandResult.InternetControlUnavailable, directOff)
    }

    @Test
    fun callControls_handleNaturalHindiAndEnglishPhrases() {
        val bhai = LocalCommandProcessor.process("Bhai ko mila do", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(bhai is LocalCommandResult.CallContact && bhai.contactName.equals("Bhai", ignoreCase = true))

        val father = LocalCommandProcessor.process("Call my father", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(father is LocalCommandResult.CallContact && father.contactName == "Papa")

        val mother = LocalCommandProcessor.process("Call my mother", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(mother is LocalCommandResult.CallContact && mother.contactName == "Mummy")

        assertEquals(
            LocalCommandResult.RedialLastNumber,
            LocalCommandProcessor.process("Last number par dobara call karo", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.AnswerCall,
            LocalCommandProcessor.process("Incoming call uthao", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.RejectCall,
            LocalCommandProcessor.process("Phone kaat do", AppLanguage.HINGLISH, isOnline = false)
        )
    }

    @Test
    fun searchGroundingPolicy_detectsCurrentInfoQueriesAndValidatesUrls() {
        assertTrue(SearchGroundingPolicy.shouldUseWebSearch("What is the latest cricket score today?"))
        assertTrue(SearchGroundingPolicy.shouldUseWebSearch("Aaj Delhi ka mausam kaisa hai"))
        assertTrue(SearchGroundingPolicy.shouldUseWebSearch("Who is the current CEO of Google?"))
        assertFalse(SearchGroundingPolicy.shouldUseWebSearch("Write a short poem about stars"))
        assertFalse(SearchGroundingPolicy.shouldUseWebSearch("hi"))

        assertTrue(SearchGroundingPolicy.isSafeWebUrl("https://example.com/article"))
        assertTrue(SearchGroundingPolicy.isSafeWebUrl("http://example.org/info"))
        assertFalse(SearchGroundingPolicy.isSafeWebUrl("javascript:alert(1)"))
        assertFalse(SearchGroundingPolicy.isSafeWebUrl("file:///etc/passwd"))
    }

    @Test
    fun userPreferences_defaultVoiceVolumeIsFullAndValid() {
        val prefs = UserPreferences()
        assertEquals(1.0f, prefs.voiceVolume, 0.001f)
        assertTrue(prefs.voiceVolume in 0.2f..1.0f)
    }
}
