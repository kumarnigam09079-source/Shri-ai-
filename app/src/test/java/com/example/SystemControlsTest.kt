package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.assistant.DeviceSettingTarget
import com.example.data.assistant.LocalCommandProcessor
import com.example.data.assistant.LocalCommandResult
import com.example.data.assistant.OfflineDeviceController
import com.example.data.assistant.RingerModeAction
import com.example.data.local.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SystemControlsTest {

    @Test
    fun allUserExampleCommandsParseOfflineAcrossLanguages() {
        val connectivityCases = listOf(
            "Bluetooth chalu karo" to Pair(DeviceSettingTarget.BLUETOOTH, true),
            "Bluetooth on kar do" to Pair(DeviceSettingTarget.BLUETOOTH, true),
            "Bluetooth band karo" to Pair(DeviceSettingTarget.BLUETOOTH, false),
            "ब्लूटूथ चालू करो" to Pair(DeviceSettingTarget.BLUETOOTH, true),
            "Wi-Fi band kar do" to Pair(DeviceSettingTarget.WIFI, false),
            "Wi-Fi chalu karo" to Pair(DeviceSettingTarget.WIFI, true),
            "Turn on wifi" to Pair(DeviceSettingTarget.WIFI, true),
            "वाईफाई बंद करो" to Pair(DeviceSettingTarget.WIFI, false),
            "Hotspot chalu karo" to Pair(DeviceSettingTarget.HOTSPOT, true),
            "Hotspot band karo" to Pair(DeviceSettingTarget.HOTSPOT, false),
            "हॉटस्पॉट चालू करो" to Pair(DeviceSettingTarget.HOTSPOT, true),
            "Mobile data off karo" to Pair(DeviceSettingTarget.MOBILE_DATA, false),
            "Mobile data on karo" to Pair(DeviceSettingTarget.MOBILE_DATA, true),
            "Data chalu karo" to Pair(DeviceSettingTarget.MOBILE_DATA, true),
            "मोबाइल डेटा ऑन करो" to Pair(DeviceSettingTarget.MOBILE_DATA, true),
            "Airplane mode laga do" to Pair(DeviceSettingTarget.AIRPLANE_MODE, true),
            "Flight mode band karo" to Pair(DeviceSettingTarget.AIRPLANE_MODE, false),
            "हवाई जहाज मोड चालू करो" to Pair(DeviceSettingTarget.AIRPLANE_MODE, true),
            "Battery bachane wala mode on karo" to Pair(DeviceSettingTarget.BATTERY_SAVER, true),
            "Battery saver off karo" to Pair(DeviceSettingTarget.BATTERY_SAVER, false),
            "बैटरी सेवर चालू करो" to Pair(DeviceSettingTarget.BATTERY_SAVER, true),
            "Location on karo" to Pair(DeviceSettingTarget.LOCATION, true),
            "GPS band karo" to Pair(DeviceSettingTarget.LOCATION, false),
            "लोकेशन बंद करो" to Pair(DeviceSettingTarget.LOCATION, false)
        )

        for ((phrase, expected) in connectivityCases) {
            val result = LocalCommandProcessor.process(phrase, AppLanguage.HINGLISH, isOnline = false)
            assertTrue(
                "Expected ControlConnectivity for '$phrase' but got $result",
                result is LocalCommandResult.ControlConnectivity
            )
            val ctrl = result as LocalCommandResult.ControlConnectivity
            assertEquals("Wrong target for '$phrase'", expected.first, ctrl.target)
            assertEquals("Wrong requestedEnabled for '$phrase'", expected.second, ctrl.requestedEnabled)
        }
    }

    @Test
    fun dndSoundScreenshotRecordingAndThemeCommandsParseOffline() {
        assertEquals(
            LocalCommandResult.SetDoNotDisturb(true),
            LocalCommandProcessor.process("Do not disturb on karo", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.SetDoNotDisturb(false),
            LocalCommandProcessor.process("DND band karo", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.SetDoNotDisturb(true),
            LocalCommandProcessor.process("डू नॉट डिस्टर्ब चालू करो", AppLanguage.HINDI, isOnline = false)
        )

        assertEquals(
            LocalCommandResult.SetRingerMode(RingerModeAction.SILENT),
            LocalCommandProcessor.process("Phone silent kar do", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.SetRingerMode(RingerModeAction.VIBRATE),
            LocalCommandProcessor.process("Vibrate mode lagao", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.SetRingerMode(RingerModeAction.NORMAL),
            LocalCommandProcessor.process("Sound mode on karo", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.SetRingerMode(RingerModeAction.NORMAL),
            LocalCommandProcessor.process("Silent band karo", AppLanguage.HINGLISH, isOnline = false)
        )

        assertEquals(
            LocalCommandResult.TakeScreenshot,
            LocalCommandProcessor.process("Take a screenshot", AppLanguage.ENGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.TakeScreenshot,
            LocalCommandProcessor.process("स्क्रीनशॉट लो", AppLanguage.HINDI, isOnline = false)
        )

        assertEquals(
            LocalCommandResult.StartScreenRecording,
            LocalCommandProcessor.process("Screen recording shuru karo", AppLanguage.HINGLISH, isOnline = false)
        )

        assertEquals(
            LocalCommandResult.SetDarkTheme(enabled = true, systemSettings = false),
            LocalCommandProcessor.process("Dark theme on karo", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.SetDarkTheme(enabled = false, systemSettings = false),
            LocalCommandProcessor.process("Light mode lagao", AppLanguage.HINGLISH, isOnline = false)
        )
        assertEquals(
            LocalCommandResult.SetDarkTheme(enabled = true, systemSettings = true),
            LocalCommandProcessor.process("Phone dark mode on karo", AppLanguage.HINGLISH, isOnline = false)
        )
    }

    @Test
    fun offlineDeviceControllerNeverFakesSuccessForRestrictedControls() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = OfflineDeviceController(context)

        val snapshot = controller.readSystemControlSnapshot()
        assertFalse(snapshot.isTorchOn)

        // Screen recording must honestly explain Quick Settings confirmation instead of pretending
        val recordRes = controller.handleConnectivityOrSystemControl(DeviceSettingTarget.SCREEN_RECORD, true)
        assertFalse("Screen recording must never pretend it started silently", recordRes.succeeded)
        assertTrue(recordRes.message.contains("Screen record", ignoreCase = true))

        // Restricted toggles must not claim direct success when state differs
        val hotspotRes = controller.handleConnectivityOrSystemControl(DeviceSettingTarget.HOTSPOT, true)
        assertFalse("Hotspot toggle must never pretend direct success", hotspotRes.succeeded)

        val mobileDataRes = controller.handleConnectivityOrSystemControl(DeviceSettingTarget.MOBILE_DATA, false)
        assertFalse("Mobile data toggle must never pretend direct success", mobileDataRes.succeeded)

        // DND without policy access must not claim direct success
        val dndRes = controller.setDoNotDisturb(true)
        assertFalse("DND without policy access must not pretend success", dndRes.succeeded)

        // Screenshot without accessibility service must honestly report requirement
        val shotRes = controller.takeScreenshot()
        assertFalse("Screenshot without Accessibility must not pretend success", shotRes.succeeded)

        // Vibrate & Normal ringer modes are directly verified on AudioManager
        val vibRes = controller.setRingerMode(RingerModeAction.VIBRATE)
        assertTrue("Vibrate mode should succeed directly: ${vibRes.message}", vibRes.succeeded)
        assertEquals(RingerModeAction.VIBRATE, controller.getCurrentRingerMode())

        val normRes = controller.setRingerMode(RingerModeAction.NORMAL)
        assertTrue("Normal mode should succeed directly: ${normRes.message}", normRes.succeeded)
        assertEquals(RingerModeAction.NORMAL, controller.getCurrentRingerMode())
    }

    @Test
    fun preservesExistingSettingsAndBatteryQueries() {
        val hotspotOpen = LocalCommandProcessor.process("Hotspot kholo", AppLanguage.HINGLISH, isOnline = false)
        assertTrue(hotspotOpen is LocalCommandResult.OpenDeviceSettings && hotspotOpen.target == DeviceSettingTarget.HOTSPOT)

        val batteryCheck = LocalCommandProcessor.process("Battery kitni hai?", AppLanguage.HINGLISH, isOnline = false)
        assertEquals(LocalCommandResult.CheckBattery, batteryCheck)

        val internetOff = LocalCommandProcessor.process("Internet band karo", AppLanguage.HINGLISH, isOnline = false)
        assertEquals(LocalCommandResult.InternetControlUnavailable, internetOff)
    }
}
