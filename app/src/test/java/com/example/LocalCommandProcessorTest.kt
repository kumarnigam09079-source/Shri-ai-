package com.example

import com.example.data.assistant.DeviceSettingTarget
import com.example.data.assistant.LocalCommandProcessor
import com.example.data.assistant.LocalCommandResult
import com.example.data.assistant.MediaKeyAction
import com.example.data.assistant.ReelCommand
import com.example.data.assistant.WakeWordMatcher
import com.example.data.local.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandProcessorTest {

    @Test
    fun testTimeAndDateQueries() {
        val timeResult = LocalCommandProcessor.process("What is the time?", AppLanguage.ENGLISH)
        assertTrue(timeResult is LocalCommandResult.Handled)
        assertEquals("Offline Clock", (timeResult as LocalCommandResult.Handled).actionBadge)

        val hindiTime = LocalCommandProcessor.process("समय क्या है", AppLanguage.HINDI)
        assertTrue(hindiTime is LocalCommandResult.Handled)

        val hinglishDate = LocalCommandProcessor.process("Aaj ki date batao", AppLanguage.HINGLISH)
        assertTrue(hinglishDate is LocalCommandResult.Handled)
    }

    @Test
    fun testCalculationsAndUnitConversions() {
        val pct = LocalCommandProcessor.process("Calculate 15% of 2400", AppLanguage.ENGLISH)
        assertTrue(pct is LocalCommandResult.Handled)
        assertTrue((pct as LocalCommandResult.Handled).replyText.contains("360"))

        val expr = LocalCommandProcessor.process("25 * (4 + 6)", AppLanguage.ENGLISH)
        assertTrue(expr is LocalCommandResult.Handled)
        assertTrue((expr as LocalCommandResult.Handled).replyText.contains("250"))

        val kmToMi = LocalCommandProcessor.process("10 km to miles", AppLanguage.ENGLISH)
        assertTrue(kmToMi is LocalCommandResult.Handled)
        assertTrue((kmToMi as LocalCommandResult.Handled).replyText.contains("6.21"))

        val cToF = LocalCommandProcessor.process("100 c to f", AppLanguage.ENGLISH)
        assertTrue(cToF is LocalCommandResult.Handled)
        assertTrue((cToF as LocalCommandResult.Handled).replyText.contains("212"))
    }

    @Test
    fun testOfflineDeviceCommands() {
        val battery = LocalCommandProcessor.process("Battery status", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(battery is LocalCommandResult.CheckBattery)

        val torchOn = LocalCommandProcessor.process("Turn on flashlight", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(torchOn is LocalCommandResult.ToggleFlashlight)
        assertTrue((torchOn as LocalCommandResult.ToggleFlashlight).enabled)

        val torchOff = LocalCommandProcessor.process("Torch band karo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(torchOff is LocalCommandResult.ToggleFlashlight)
        assertFalse((torchOff as LocalCommandResult.ToggleFlashlight).enabled)

        val wifi = LocalCommandProcessor.process("Open wifi settings", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(wifi is LocalCommandResult.OpenDeviceSettings)
        assertEquals(DeviceSettingTarget.WIFI, (wifi as LocalCommandResult.OpenDeviceSettings).target)

        val alarm = LocalCommandProcessor.process("Set alarm for 7:30 pm", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(alarm is LocalCommandResult.SetAlarm)
        assertEquals(19, (alarm as LocalCommandResult.SetAlarm).hour)
        assertEquals(30, alarm.minute)

        val saveNote = LocalCommandProcessor.process("Note buy milk", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(saveNote is LocalCommandResult.SaveQuickNote)
        assertEquals("buy milk", (saveNote as LocalCommandResult.SaveQuickNote).noteText)

        val showNotes = LocalCommandProcessor.process("Show notes", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(showNotes is LocalCommandResult.ShowQuickNotes)
    }

    @Test
    fun testOfflineFallbackWhenNoInternet() {
        val offlineChat = LocalCommandProcessor.process("Explain black holes", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(offlineChat is LocalCommandResult.Handled)
        assertEquals("Offline Mode", (offlineChat as LocalCommandResult.Handled).actionBadge)

        val onlineChat = LocalCommandProcessor.process("Explain black holes", AppLanguage.ENGLISH, isOnline = true)
        assertTrue(onlineChat is LocalCommandResult.PassToAi)
    }

    @Test
    fun testOpenWebsiteAndReminders() {
        val yt = LocalCommandProcessor.process("Open YouTube", AppLanguage.ENGLISH)
        assertTrue(yt is LocalCommandResult.OpenApp)
        assertEquals("YouTube", (yt as LocalCommandResult.OpenApp).appName)

        val wiki = LocalCommandProcessor.process("Open Wikipedia", AppLanguage.ENGLISH)
        assertTrue(wiki is LocalCommandResult.OpenUrl)
        assertEquals("https://www.wikipedia.org", (wiki as LocalCommandResult.OpenUrl).url)

        val rem = LocalCommandProcessor.process("Remind me in 5 minutes to drink water", AppLanguage.ENGLISH)
        assertTrue(rem is LocalCommandResult.CreateReminder)
        assertEquals(300_000L, (rem as LocalCommandResult.CreateReminder).delayMillis)
    }

    @Test
    fun testWakeWordMatcher() {
        val (hit1, cmd1) = WakeWordMatcher.extractCommandIfTriggered("Hey Shri")
        assertTrue(hit1)
        assertNull(cmd1)

        val (hit2, cmd2) = WakeWordMatcher.extractCommandIfTriggered("Hey Shri what is the time")
        assertTrue(hit2)
        assertEquals("what is the time", cmd2)

        val (hit3, cmd3) = WakeWordMatcher.extractCommandIfTriggered("हे श्री टॉर्च चालू करो")
        assertTrue(hit3)
        assertEquals("टॉर्च चालू करो", cmd3)

        val (hit4, cmd4) = WakeWordMatcher.extractCommandIfTriggered("OK Bro volume up")
        assertTrue(hit4)
        assertEquals("volume up", cmd4)

        val (hit5, cmd5) = WakeWordMatcher.extractCommandIfTriggered("Hey Siri battery status")
        assertTrue(hit5)
        assertEquals("battery status", cmd5)

        val (hit6, cmd6) = WakeWordMatcher.extractCommandIfTriggered("Hey Shiri open youtube")
        assertTrue(hit6)
        assertEquals("open youtube", cmd6)

        val (hit7, cmd7) = WakeWordMatcher.extractCommandIfTriggered("Hey Bro torch on")
        assertTrue(hit7)
        assertEquals("torch on", cmd7)

        val (removedOkShri, _) = WakeWordMatcher.extractCommandIfTriggered("OK Shri volume up")
        assertFalse(removedOkShri)
        val (removedHeyTeri, _) = WakeWordMatcher.extractCommandIfTriggered("Hey Teri")
        assertFalse(removedHeyTeri)
        val (removedOkTeri, _) = WakeWordMatcher.extractCommandIfTriggered("OK Teri")
        assertFalse(removedOkTeri)

        val (miss, _) = WakeWordMatcher.extractCommandIfTriggered("good morning friend")
        assertFalse(miss)
    }

    @Test
    fun testNewPhoneControls() {
        val openApp = LocalCommandProcessor.process("Open WhatsApp", AppLanguage.ENGLISH)
        assertTrue(openApp is LocalCommandResult.OpenApp)
        assertEquals("WhatsApp", (openApp as LocalCommandResult.OpenApp).appName)

        val volUp = LocalCommandProcessor.process("Volume up", AppLanguage.ENGLISH)
        assertTrue(volUp is LocalCommandResult.AdjustVolume)
        assertEquals(com.example.data.assistant.VolumeAction.UP, (volUp as LocalCommandResult.AdjustVolume).action)

        val volPct = LocalCommandProcessor.process("Set volume to 65%", AppLanguage.ENGLISH)
        assertTrue(volPct is LocalCommandResult.AdjustVolume)
        assertEquals(65, (volPct as LocalCommandResult.AdjustVolume).percent)

        val call = LocalCommandProcessor.process("Call 9876543210", AppLanguage.ENGLISH)
        assertTrue(call is LocalCommandResult.ConfirmPhoneCall)
        assertEquals("9876543210", (call as LocalCommandResult.ConfirmPhoneCall).phoneNumber)

        val search = LocalCommandProcessor.process("Search latest Mars rover news", AppLanguage.ENGLISH)
        assertTrue(search is LocalCommandResult.SearchWeb)
        assertEquals("latest Mars rover news", (search as LocalCommandResult.SearchWeb).query)

        val lock = LocalCommandProcessor.process("Lock screen", AppLanguage.ENGLISH)
        assertTrue(lock is LocalCommandResult.LockScreen)

        val batSettings = LocalCommandProcessor.process("Open battery settings", AppLanguage.ENGLISH)
        assertTrue(batSettings is LocalCommandResult.OpenDeviceSettings)
        assertEquals(DeviceSettingTarget.BATTERY, (batSettings as LocalCommandResult.OpenDeviceSettings).target)
    }

    @Test
    fun testAdvancedCallControlCommands() {
        val callRahul = LocalCommandProcessor.process("Call Rahul", AppLanguage.ENGLISH)
        assertTrue(callRahul is LocalCommandResult.CallContact)
        assertTrue((callRahul as LocalCommandResult.CallContact).contactName.equals("rahul", ignoreCase = true))

        val callPapa = LocalCommandProcessor.process("Papa ko call karo", AppLanguage.HINGLISH)
        assertTrue(callPapa is LocalCommandResult.CallContact)
        assertTrue((callPapa as LocalCommandResult.CallContact).contactName.equals("papa", ignoreCase = true))

        assertTrue(LocalCommandProcessor.process("Redial last number", AppLanguage.ENGLISH) is LocalCommandResult.RedialLastNumber)
        assertTrue(LocalCommandProcessor.process("Show recent calls", AppLanguage.ENGLISH) is LocalCommandResult.ShowRecentCalls)
        assertTrue(LocalCommandProcessor.process("Answer incoming call", AppLanguage.ENGLISH) is LocalCommandResult.AnswerCall)
        assertTrue(LocalCommandProcessor.process("Reject incoming call", AppLanguage.ENGLISH) is LocalCommandResult.RejectCall)
        assertTrue(LocalCommandProcessor.process("End the current call", AppLanguage.ENGLISH) is LocalCommandResult.EndCall)

        val speakerOn = LocalCommandProcessor.process("Turn speakerphone on", AppLanguage.ENGLISH)
        assertTrue(speakerOn is LocalCommandResult.SetSpeakerphone)
        assertTrue((speakerOn as LocalCommandResult.SetSpeakerphone).enabled)

        val speakerOff = LocalCommandProcessor.process("Turn speaker off", AppLanguage.ENGLISH)
        assertTrue(speakerOff is LocalCommandResult.SetSpeakerphone)
        assertFalse((speakerOff as LocalCommandResult.SetSpeakerphone).enabled)

        val muteMic = LocalCommandProcessor.process("Mute microphone during call", AppLanguage.ENGLISH)
        assertTrue(muteMic is LocalCommandResult.SetCallMute)
        assertTrue((muteMic as LocalCommandResult.SetCallMute).muted)

        val sim2Call = LocalCommandProcessor.process("Call Rahul from SIM 2", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(sim2Call is LocalCommandResult.CallContact)
        assertEquals("Rahul", (sim2Call as LocalCommandResult.CallContact).contactName)
        assertEquals(2, sim2Call.simSlot)

        val sim1Hindi = LocalCommandProcessor.process("Sim 1 se Papa ko call karo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(sim1Hindi is LocalCommandResult.CallContact)
        assertEquals("Papa", (sim1Hindi as LocalCommandResult.CallContact).contactName)
        assertEquals(1, sim1Hindi.simSlot)

        val sim2Num = LocalCommandProcessor.process("Call 9876543210 on SIM 2", AppLanguage.ENGLISH, isOnline = false)
        assertTrue(sim2Num is LocalCommandResult.ConfirmPhoneCall)
        assertEquals("9876543210", (sim2Num as LocalCommandResult.ConfirmPhoneCall).phoneNumber)
        assertEquals(2, sim2Num.simSlot)
    }

    @Test
    fun testReelsMediaAppsAndNotifications() {
        val nextReel = LocalCommandProcessor.process("next reel", AppLanguage.ENGLISH)
        assertEquals(ReelCommand.NEXT, (nextReel as LocalCommandResult.ReelAction).command)

        val prevReel = LocalCommandProcessor.process("previous reel", AppLanguage.ENGLISH)
        assertEquals(ReelCommand.PREVIOUS, (prevReel as LocalCommandResult.ReelAction).command)

        val scrollDown = LocalCommandProcessor.process("scroll down", AppLanguage.ENGLISH)
        assertEquals(ReelCommand.SCROLL_DOWN, (scrollDown as LocalCommandResult.ReelAction).command)

        val scrollUp = LocalCommandProcessor.process("scroll up", AppLanguage.ENGLISH)
        assertEquals(ReelCommand.SCROLL_UP, (scrollUp as LocalCommandResult.ReelAction).command)

        val pauseVid = LocalCommandProcessor.process("pause video", AppLanguage.ENGLISH)
        assertEquals(ReelCommand.PAUSE, (pauseVid as LocalCommandResult.ReelAction).command)

        val playVid = LocalCommandProcessor.process("play video", AppLanguage.ENGLISH)
        assertEquals(ReelCommand.PLAY, (playVid as LocalCommandResult.ReelAction).command)

        val stopScroll = LocalCommandProcessor.process("stop scrolling", AppLanguage.ENGLISH)
        assertEquals(ReelCommand.STOP_SCROLLING, (stopScroll as LocalCommandResult.ReelAction).command)

        val nextSong = LocalCommandProcessor.process("next song", AppLanguage.ENGLISH)
        assertEquals(MediaKeyAction.NEXT, (nextSong as LocalCommandResult.MediaCommand).action)

        val pauseMusic = LocalCommandProcessor.process("pause music", AppLanguage.ENGLISH)
        assertEquals(MediaKeyAction.PAUSE, (pauseMusic as LocalCommandResult.MediaCommand).action)

        assertTrue(LocalCommandProcessor.process("Read notifications", AppLanguage.ENGLISH) is LocalCommandResult.ReadNotifications)

        val gallery = LocalCommandProcessor.process("Open Gallery", AppLanguage.ENGLISH)
        assertTrue(gallery is LocalCommandResult.OpenApp)

        val chrome = LocalCommandProcessor.process("Open Chrome", AppLanguage.ENGLISH)
        assertTrue(chrome is LocalCommandResult.OpenApp)

        val closeIg = LocalCommandProcessor.process("Close Instagram", AppLanguage.ENGLISH)
        assertTrue(closeIg is LocalCommandResult.CloseApp)
        assertEquals("Instagram", (closeIg as LocalCommandResult.CloseApp).appName)
    }
}
