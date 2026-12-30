package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.assistant.AudioPcmMetrics
import com.example.data.assistant.DualWakeWordMatcher
import com.example.data.assistant.OfflineWakeWordEngine
import com.example.data.assistant.VoskModelManager
import com.example.data.assistant.VoskResultParser
import com.example.data.assistant.WakeWordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WakeDiagnosticsAndVoskTest {

    @Before
    fun setUp() {
        DualWakeWordMatcher.resetCooldown()
    }

    @Test
    fun `all five wake phrases trigger with clear hindi reply`() {
        assertEquals(5, WakeWordType.entries.size)
        val cases = listOf(
            "Hey Shri" to WakeWordType.HEY_SHRI,
            "hey shree" to WakeWordType.HEY_SHRI,
            "हे श्री" to WakeWordType.HEY_SHRI,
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
        for ((phrase, expected) in cases) {
            val hit = DualWakeWordMatcher.detect(phrase, sourceEngine = "vosk-test")
            assertNotNull("Expected match for '$phrase'", hit)
            assertEquals("Wrong type for '$phrase'", expected, hit!!.type)
            assertEquals("जी, बताइए।", hit.type.spokenReply)
        }
    }

    @Test
    fun `word boundary and strict list reject removed wake words and false positives`() {
        val nonMatches = listOf(
            "good morning how are you",
            "I saw a shrimp at the market",
            "check battery percentage",
            "hey there friend",
            "please open youtube",
            "hey free",
            "hey three",
            "hey street",
            "hey stream",
            "ok three",
            "ok shri",
            "hey teri",
            "ok teri",
            "ओके श्री",
            "हे तेरी",
            "ओके तेरी",
            "hey diary"
        )
        for (phrase in nonMatches) {
            assertNull("Should NOT trigger on '$phrase'", DualWakeWordMatcher.detect(phrase))
        }
    }

    @Test
    fun `vosk grammar json and word confidence filter prevent low confidence false wakes`() {
        val enGrammar = VoskResultParser.buildWakeGrammarJson("vosk-model-small-en-in-0.4")
        assertTrue(enGrammar.contains("hey shri"))
        assertTrue(enGrammar.contains("hey siri"))
        assertTrue(enGrammar.contains("hey shiri"))
        assertTrue(enGrammar.contains("hey bro"))
        assertTrue(enGrammar.contains("ok bro"))
        assertFalse(enGrammar.contains("ok shri"))
        assertFalse(enGrammar.contains("hey teri"))
        assertFalse(enGrammar.contains("ok teri"))
        assertTrue(enGrammar.contains("[unk]"))

        val hiGrammar = VoskResultParser.buildWakeGrammarJson("vosk-model-small-hi-0.22")
        assertTrue(hiGrammar.contains("हे श्री"))
        assertTrue(hiGrammar.contains("हे सिरी"))
        assertTrue(hiGrammar.contains("हे शिरी"))
        assertTrue(hiGrammar.contains("हे ब्रो"))
        assertTrue(hiGrammar.contains("ओके ब्रो"))
        assertFalse(hiGrammar.contains("ओके श्री"))
        assertFalse(hiGrammar.contains("हे तेरी"))
        assertFalse(hiGrammar.contains("ओके तेरी"))
        assertTrue(hiGrammar.contains("[unk]"))

        val lowConfJson = """{"result":[{"word":"hey","conf":0.30},{"word":"shri","conf":0.36}],"text":"hey shri"}"""
        val lowParsed = VoskResultParser.parseFinalResult(lowConfJson)
        assertNull(
            "Low confidence TV/music hallucination must be rejected",
            DualWakeWordMatcher.detect(lowParsed.text, confidence = lowParsed.confidence)
        )

        val highConfJson = """{"result":[{"word":"hey","conf":0.92},{"word":"bro","conf":0.88}],"text":"hey bro"}"""
        val highParsed = VoskResultParser.parseFinalResult(highConfJson)
        val accepted = DualWakeWordMatcher.detect(highParsed.text, confidence = highParsed.confidence)
        assertNotNull(accepted)
        assertEquals(WakeWordType.HEY_BRO, accepted?.type)
    }

    @Test
    fun `cooldown prevents duplicate wake triggers within window`() {
        val hit1 = DualWakeWordMatcher.detect("OK Bro", nowMs = 1_000L)!!
        assertTrue(DualWakeWordMatcher.shouldAcceptTrigger(hit1, cooldownMs = 3_500L))

        val dup = DualWakeWordMatcher.detect("OK Bro", nowMs = 2_400L)!!
        assertFalse(DualWakeWordMatcher.shouldAcceptTrigger(dup, cooldownMs = 3_500L))

        val crossTooSoon = DualWakeWordMatcher.detect("Hey Shri", nowMs = 1_900L)!!
        assertFalse(DualWakeWordMatcher.shouldAcceptTrigger(crossTooSoon, cooldownMs = 3_500L))

        val afterCooldown = DualWakeWordMatcher.detect("OK Bro", nowMs = 5_000L)!!
        assertTrue(DualWakeWordMatcher.shouldAcceptTrigger(afterCooldown, cooldownMs = 3_500L))
    }

    @Test
    fun `pcm metrics distinguish silence from live voice signal`() {
        val silence = ShortArray(1024) { 0 }
        val silenceMetrics = AudioPcmMetrics.compute(silence, silence.size)
        assertFalse(silenceMetrics.hasNonZeroSignal)
        assertFalse(silenceMetrics.isSpeechEnergy)
        assertEquals(0f, silenceMetrics.rmsNormalized, 0.001f)
        assertEquals(-90f, silenceMetrics.dbFs, 0.1f)

        // Synthetic 440 Hz tone at ~-12 dBFS amplitude
        val tone = ShortArray(1024) { i ->
            (8_000.0 * sin(2.0 * PI * 440.0 * i / 16_000.0)).toInt().toShort()
        }
        val toneMetrics = AudioPcmMetrics.compute(tone, tone.size)
        assertTrue(toneMetrics.hasNonZeroSignal)
        assertTrue(toneMetrics.isSpeechEnergy)
        assertTrue(toneMetrics.rmsNormalized > 0.5f)
        assertTrue(toneMetrics.dbFs > -25f)
    }

    @Test
    fun `vosk model validation checks required acoustic directories`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testDir = File(context.cacheDir, "vosk_val_test").apply {
            deleteRecursively()
            mkdirs()
        }
        assertFalse(VoskModelManager.isValidVoskModelDir(testDir))
        File(testDir, "am").mkdirs()
        File(testDir, "conf").mkdirs()
        assertFalse(VoskModelManager.isValidVoskModelDir(testDir))
        File(testDir, "graph").mkdirs()
        assertTrue(VoskModelManager.isValidVoskModelDir(testDir))
        testDir.deleteRecursively()
    }

    @Test
    fun `vosk unzipSafely blocks zip slip traversal`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val badZip = File(context.cacheDir, "evil.zip")
        val target = File(context.cacheDir, "unzip_target").apply {
            deleteRecursively()
            mkdirs()
        }
        ZipOutputStream(FileOutputStream(badZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escape.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }
        var blocked = false
        try {
            VoskModelManager.unzipSafely(badZip, target)
        } catch (_: SecurityException) {
            blocked = true
        } finally {
            badZip.delete()
            target.deleteRecursively()
        }
        assertTrue("Zip-Slip traversal entry must be rejected", blocked)
    }

    @Test
    fun `offline engine inspect reports missing vosk model honestly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val status = OfflineWakeWordEngine.inspect(context, activeLocaleTag = "en-IN")
        assertFalse(status.isVoskModelInstalled)
        assertNotNull(status.setupHint)
        assertTrue(status.setupHint!!.contains("Vosk", ignoreCase = true))
    }
}
