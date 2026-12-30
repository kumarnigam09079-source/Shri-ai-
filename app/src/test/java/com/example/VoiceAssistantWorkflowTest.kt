package com.example

import android.app.Application
import android.speech.RecognizerIntent
import androidx.test.core.app.ApplicationProvider
import com.example.data.assistant.ListeningPhase
import com.example.data.assistant.ShriWebViewVoiceBridge
import com.example.data.assistant.VoiceAssistantManager
import com.example.data.local.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceAssistantWorkflowTest {

    @Test
    fun `missing microphone permission sets error phase and triggers permission callback`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(android.Manifest.permission.RECORD_AUDIO)

        var permissionRequested = false
        val manager = VoiceAssistantManager(
            context = app,
            onFinalTranscript = {},
            onMicPermissionMissing = { permissionRequested = true }
        )

        assertFalse(manager.hasRecordAudioPermission())
        manager.startListening(AppLanguage.ENGLISH)

        assertTrue("Expected permission callback to be triggered", permissionRequested)
        assertFalse(manager.isListening.value)
        assertEquals(ListeningPhase.ERROR, manager.listeningPhase.value)
        assertNotNull(manager.voiceError.value)

        manager.clearVoiceError()
        assertNull(manager.voiceError.value)
        assertEquals(ListeningPhase.IDLE, manager.listeningPhase.value)
        manager.release()
    }

    @Test
    fun `buildSpeechIntent configures Hindi, English, and Hinglish locales with offline flag`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val manager = VoiceAssistantManager(context = app, onFinalTranscript = {})

        val hindiIntent = manager.buildSpeechIntent(AppLanguage.HINDI, preferOffline = true)
        assertEquals("hi-IN", hindiIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertTrue(hindiIntent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
        assertTrue(hindiIntent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))

        val engIntent = manager.buildSpeechIntent(AppLanguage.ENGLISH, preferOffline = false)
        assertEquals("en-IN", engIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertFalse(engIntent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))

        val fallbackIntent = manager.buildSpeechIntent(AppLanguage.HINDI, overrideLocaleTag = "en-US")
        assertEquals("en-US", fallbackIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        manager.release()
    }

    @Test
    fun `recognized speech forwards cleanly to assistant and ends session`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var captured: String? = null
        var sessionEnded = false

        val manager = VoiceAssistantManager(
            context = app,
            onFinalTranscript = { captured = it },
            onMicSessionEnded = { sessionEnded = true }
        )

        manager.handleSystemDialogResult("  नमस्ते श्री समय क्या है  ")
        assertEquals("नमस्ते श्री समय क्या है", captured)
        assertTrue(sessionEnded)
        assertFalse(manager.isListening.value)
        assertEquals(ListeningPhase.IDLE, manager.listeningPhase.value)
        manager.release()
    }

    @Test
    fun `webView polyfill defines SpeechRecognition and webkitSpeechRecognition fallback`() {
        val js = ShriWebViewVoiceBridge.WEB_SPEECH_POLYFILL_JS
        assertTrue(js.contains("window.SpeechRecognition"))
        assertTrue(js.contains("window.webkitSpeechRecognition"))
        assertTrue(js.contains(ShriWebViewVoiceBridge.JS_INTERFACE_NAME))
        assertTrue(js.contains("startListening"))
        assertTrue(js.contains("stopListening"))
        assertTrue(js.contains("cancelListening"))
    }
}
