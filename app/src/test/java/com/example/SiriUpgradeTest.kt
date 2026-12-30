package com.example

import com.example.data.assistant.AdaptiveNoiseGate
import com.example.data.assistant.AdvancedCommandParsers
import com.example.data.assistant.AudioPcmMetrics
import com.example.data.assistant.DualWakeWordMatcher
import com.example.data.assistant.FarFieldPcmGain
import com.example.data.assistant.MicOwner
import com.example.data.assistant.MicrophoneArbitrator
import com.example.data.assistant.ReelCommand
import com.example.data.assistant.WakeWordType
import com.example.ui.overlay.SiriOverlayBus
import com.example.ui.overlay.SiriPopupPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SiriUpgradeTest {

    @Before
    fun setUp() {
        DualWakeWordMatcher.resetCooldown()
        MicrophoneArbitrator.resetForTest()
        SiriOverlayBus.dismiss()
    }

    @Test
    fun allFiveWakeWordsDetectedWithExpectedReply() {
        assertEquals(5, WakeWordType.entries.size)
        val cases = listOf(
            "hey shri" to WakeWordType.HEY_SHRI,
            "Hey Shree" to WakeWordType.HEY_SHRI,
            "हे श्री" to WakeWordType.HEY_SHRI,
            "hey siri" to WakeWordType.HEY_SIRI,
            "Hey Siree" to WakeWordType.HEY_SIRI,
            "हे सिरी" to WakeWordType.HEY_SIRI,
            "hey shiri" to WakeWordType.HEY_SHIRI,
            "Hey Shiree" to WakeWordType.HEY_SHIRI,
            "हे शिरी" to WakeWordType.HEY_SHIRI,
            "hey bro" to WakeWordType.HEY_BRO,
            "Hey Broh" to WakeWordType.HEY_BRO,
            "हे ब्रो" to WakeWordType.HEY_BRO,
            "ok bro" to WakeWordType.OK_BRO,
            "okay bro" to WakeWordType.OK_BRO,
            "ओके ब्रो" to WakeWordType.OK_BRO
        )

        var clock = 10_000L
        for ((phrase, expectedType) in cases) {
            DualWakeWordMatcher.resetCooldown()
            val hit = DualWakeWordMatcher.detect(phrase, nowMs = clock, sourceEngine = "unit-test")
            assertNotNull("Expected wake match for '$phrase'", hit)
            assertEquals("Wrong type for '$phrase'", expectedType, hit?.type)
            assertEquals("जी, बताइए।", hit?.type?.spokenReply)
            clock += 5_000L
        }

        // Removed legacy wake words and noisy lookalikes must never trigger
        listOf("ok shri", "hey teri", "ok teri", "ओके श्री", "हे तेरी", "ओके तेरी", "hey free", "ok three", "hey street", "hey diary").forEach {
            assertNull("Must reject '$it'", DualWakeWordMatcher.detect(it, nowMs = clock))
            clock += 1_000L
        }
    }

    @Test
    fun okBroAndHeyBroPrefixesStrippedForCallsAndReels() {
        val callHit = DualWakeWordMatcher.detect("ok bro call papa", nowMs = 2_000L)
        assertNotNull(callHit)
        assertEquals(WakeWordType.OK_BRO, callHit?.type)
        assertEquals("call papa", callHit?.trailingCommand?.lowercase())

        val reelCmd = AdvancedCommandParsers.parseReelOrScroll("ok bro next reel")
        assertEquals(ReelCommand.NEXT, reelCmd?.command)

        val callRaw = "hey bro redial last number"
        val callCmd = AdvancedCommandParsers.parseCallControl(callRaw, callRaw.lowercase())
        assertNotNull(callCmd)
    }

    @Test
    fun farFieldPcmGainBoostsDistantSpeechAndProtectsLoudAndSilence() {
        val preamp = FarFieldPcmGain()
        // Quiet distant voice (~-40 dBFS above -58 dBFS noise floor) should be boosted smoothly
        val distantVoice = ShortArray(512) { if (it % 2 == 0) 320 else -320 }
        val gainAfterDistant = preamp.processInPlace(distantVoice, distantVoice.size, frameDbFs = -40f, noiseFloorDb = -58f)
        assertTrue("Expected positive far-field boost, got $gainAfterDistant", gainAfterDistant > 1.6f)
        assertTrue("Distant PCM amplitude should be lifted", distantVoice[0] > 320)

        // Loud near-field voice (~-8 dBFS) must reduce gain to avoid clipping
        val loudVoice = ShortArray(512) { if (it % 2 == 0) 14_000 else -14_000 }
        repeat(6) {
            preamp.processInPlace(loudVoice, loudVoice.size, frameDbFs = -8f, noiseFloorDb = -58f)
        }
        assertTrue("Loud speech gain must settle near 1.0x", preamp.lastGain() < 1.3f)

        // Pure room silence (SNR < 3 dB) must NOT boost noise floor
        val quietFloor = ShortArray(512) { 10 }
        repeat(10) {
            preamp.processInPlace(quietFloor, quietFloor.size, frameDbFs = -65f, noiseFloorDb = -64f)
        }
        assertTrue("Silence must not be amplified", preamp.lastGain() < 1.15f)
    }

    @Test
    fun duplicateWakeTriggersRespectCooldown() {
        val first = DualWakeWordMatcher.detect("ok bro", nowMs = 1_000L)
        assertNotNull(first)
        assertTrue(DualWakeWordMatcher.shouldAcceptTrigger(first!!, cooldownMs = 3_500L))

        val dup = DualWakeWordMatcher.detect("ok bro", nowMs = 1_400L)
        assertNotNull(dup)
        assertFalse("Duplicate trigger inside cooldown must be ignored", DualWakeWordMatcher.shouldAcceptTrigger(dup!!, cooldownMs = 3_500L))

        val afterCooldown = DualWakeWordMatcher.detect("ok bro", nowMs = 5_000L)
        assertNotNull(afterCooldown)
        assertTrue("Trigger after cooldown should fire", DualWakeWordMatcher.shouldAcceptTrigger(afterCooldown!!, cooldownMs = 3_500L))
    }

    @Test
    fun adaptiveNoiseGateHandlesQuietAndNoisyRooms() {
        // Quiet room baseline
        val quietGate = AdaptiveNoiseGate()
        repeat(15) {
            assertFalse(quietGate.evaluate(dbFs = -58.0, peakAmplitude = 60))
        }
        assertTrue("Sustained silence should enable throttling", quietGate.isSustainedSilence(12))
        assertTrue("Natural speech in quiet room should trigger VAD", quietGate.evaluate(dbFs = -34.0, peakAmplitude = 1_200))
        assertFalse("Speech must reset silence streak", quietGate.isSustainedSilence(12))

        // Noisy room baseline (~ -36 dBFS steady fan/traffic)
        val noisyGate = AdaptiveNoiseGate()
        repeat(60) {
            noisyGate.evaluate(dbFs = -36.0, peakAmplitude = 500)
        }
        assertTrue(
            "Noise floor should adapt upward above quiet baseline",
            noisyGate.currentNoiseFloorDb() > -46.0
        )
        assertTrue(
            "Clear wake word above noise floor should still trigger speech",
            noisyGate.evaluate(dbFs = -18.0, peakAmplitude = 4_500)
        )
    }

    @Test
    fun pcmMetricsReportNoiseFloorAndSnr() {
        val gate = AdaptiveNoiseGate()
        val loudFrame = ShortArray(320) { if (it % 2 == 0) 6000 else -6000 }
        val quietFrame = ShortArray(320) { 20 }
        repeat(10) {
            AudioPcmMetrics.compute(quietFrame, quietFrame.size, noiseGate = gate)
        }
        val speechMetrics = AudioPcmMetrics.compute(loudFrame, loudFrame.size, noiseGate = gate)
        assertTrue(speechMetrics.hasNonZeroSignal)
        assertTrue(speechMetrics.isSpeechEnergy)
        assertTrue("SNR should be strongly positive on speech frame", speechMetrics.snrDb > 12f)
    }

    @Test
    fun microphoneArbitratorEnforcesSingleSession() {
        assertTrue(MicrophoneArbitrator.tryAcquire(MicOwner.WAKE_SERVICE))
        assertEquals(MicOwner.WAKE_SERVICE, MicrophoneArbitrator.currentOwner())
        // Second concurrent acquire must fail
        assertFalse(MicrophoneArbitrator.tryAcquire(MicOwner.COMMAND_MIC))
        assertFalse(MicrophoneArbitrator.tryAcquire(MicOwner.WEBVIEW_MIC))
        // Wrong owner cannot release
        assertFalse(MicrophoneArbitrator.release(MicOwner.COMMAND_MIC))
        assertEquals(MicOwner.WAKE_SERVICE, MicrophoneArbitrator.currentOwner())
        // User tap/wake preemption succeeds cleanly
        val prev = MicrophoneArbitrator.forceAcquire(MicOwner.COMMAND_MIC)
        assertEquals(MicOwner.WAKE_SERVICE, prev)
        assertEquals(MicOwner.COMMAND_MIC, MicrophoneArbitrator.currentOwner())
        assertTrue(MicrophoneArbitrator.release(MicOwner.COMMAND_MIC))
        assertEquals(MicOwner.NONE, MicrophoneArbitrator.currentOwner())
    }

    @Test
    fun siriOverlayBusTransitionsCleanly() {
        SiriOverlayBus.showWake("OK Bro", lockScreen = false)
        assertTrue(SiriOverlayBus.state.value.isVisible)
        assertEquals("OK Bro", SiriOverlayBus.state.value.wakeWordLabel)
        assertEquals(SiriPopupPhase.WAKING, SiriOverlayBus.state.value.phase)
        assertEquals("", SiriOverlayBus.state.value.assistantReply)

        SiriOverlayBus.updatePhase(SiriPopupPhase.LISTENING)
        SiriOverlayBus.updateRms(0.72f)
        SiriOverlayBus.updateTranscript("open youtube")
        assertEquals(SiriPopupPhase.LISTENING, SiriOverlayBus.state.value.phase)
        assertEquals("open youtube", SiriOverlayBus.state.value.userTranscript)
        assertEquals(0.72f, SiriOverlayBus.state.value.rmsLevel, 0.001f)

        SiriOverlayBus.updatePhase(SiriPopupPhase.THINKING)
        assertEquals(0f, SiriOverlayBus.state.value.rmsLevel, 0.001f)

        SiriOverlayBus.updateReply("Opening YouTube.", offline = true)
        SiriOverlayBus.updatePhase(SiriPopupPhase.SPEAKING)
        assertTrue(SiriOverlayBus.state.value.isOfflineReply)
        assertEquals("Opening YouTube.", SiriOverlayBus.state.value.assistantReply)

        SiriOverlayBus.dismiss()
        assertFalse(SiriOverlayBus.state.value.isVisible)
        assertEquals(SiriPopupPhase.HIDDEN, SiriOverlayBus.state.value.phase)
    }
}
