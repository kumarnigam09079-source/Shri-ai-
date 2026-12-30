package com.example.data.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.util.Locale

enum class WakeWordType(
    val id: String,
    val displayLabel: String,
    val spokenReply: String
) {
    HEY_SHRI(
        id = "hey_shri",
        displayLabel = "Hey Shri",
        spokenReply = "जी, बताइए।"
    ),
    HEY_SIRI(
        id = "hey_siri",
        displayLabel = "Hey Siri",
        spokenReply = "जी, बताइए।"
    ),
    HEY_SHIRI(
        id = "hey_shiri",
        displayLabel = "Hey Shiri",
        spokenReply = "जी, बताइए।"
    ),
    HEY_BRO(
        id = "hey_bro",
        displayLabel = "Hey Bro",
        spokenReply = "जी, बताइए।"
    ),
    OK_BRO(
        id = "ok_bro",
        displayLabel = "OK Bro",
        spokenReply = "जी, बताइए।"
    )
}

enum class WakeEngineMode(val label: String) {
    VOSK_OFFLINE("VOSK ON-DEVICE OFFLINE"),
    SPEECH_RECOGNIZER_FALLBACK("FALLBACK SPEECH RECOGNIZER"),
    UNAVAILABLE("ENGINE UNAVAILABLE")
}

enum class WakeEngineState(val label: String) {
    STOPPED("STOPPED"),
    STARTING("STARTING"),
    LOADING_MODEL("LOADING VOSK MODEL"),
    LISTENING_VOSK("SILENT LISTENING (PCM + VOSK)"),
    LISTENING_FALLBACK("LISTENING (FALLBACK)"),
    PAUSED_FOR_COMMAND("PAUSED FOR COMMAND"),
    PAUSED_FOR_TTS("PAUSED FOR SPEECH"),
    BLOCKED_BY_ANDROID("BLOCKED BY ANDROID"),
    INTERRUPTED("INTERRUPTED (MIC IN USE)"),
    ERROR("ERROR · RETRYING")
}

data class WakeDiagnosticEvent(
    val timestampMs: Long = System.currentTimeMillis(),
    val tag: String,
    val detail: String,
    val isError: Boolean = false
)

data class WakeWordDetection(
    val type: WakeWordType,
    val matchedPhrase: String,
    val trailingCommand: String?,
    val rawTranscript: String = matchedPhrase,
    val sourceEngine: String = "unknown",
    val timestampMs: Long = System.currentTimeMillis(),
    val confidence: Double? = null
)

data class WakeDiagnostics(
    val micPermissionGranted: Boolean = false,
    val overlayPermissionGranted: Boolean = false,
    val micStatusLabel: String = "Idle",
    val micOwnerLabel: String = "None",
    val engineMode: WakeEngineMode = WakeEngineMode.SPEECH_RECOGNIZER_FALLBACK,
    val engineState: WakeEngineState = WakeEngineState.STOPPED,
    val isAudioFlowing: Boolean = false,
    val isClientSilenced: Boolean = false,
    val audioRmsNormalized: Float = 0f,
    val audioDbFs: Float = -90f,
    val noiseFloorDb: Float = -56f,
    val snrDb: Float = 0f,
    val isSpeechDetected: Boolean = false,
    val audioSourceLabel: String = "None",
    val audioEffectsLabel: String = "Standard",
    val sampleRateHz: Int = 16_000,
    val framesProcessed: Long = 0L,
    val lastAudioTimestampMs: Long = 0L,
    val restartCount: Int = 0,
    val lastDetectedWakeWord: String? = null,
    val lastDetectedTranscript: String? = null,
    val lastDetectedAtMs: Long = 0L,
    val totalWakeDetections: Int = 0,
    val lastErrorCode: Int? = null,
    val lastErrorMessage: String? = null,
    val lastErrorAtMs: Long = 0L,
    val consecutiveErrors: Int = 0,
    val androidRestrictionNotice: String? = null,
    val activeLocaleTag: String = "en-IN",
    val activeVoskModelId: String? = null,
    val recentEvents: List<WakeDiagnosticEvent> = emptyList()
)

data class WakeEngineStatus(
    val isOnDeviceEngineAvailable: Boolean = false,
    val isVoskModelInstalled: Boolean = false,
    val isRecognitionAvailable: Boolean = false,
    val isPausedForActiveMic: Boolean = false,
    val engineModeLabel: String = "Checking wake engine...",
    val activeLocaleTag: String = "en-IN",
    val setupHint: String? = null,
    val lastDetectedLabel: String? = null
)

/**
 * Universal, accent-resilient, word-boundary-safe matcher for ONLY the five approved wake phrases:
 * "Hey Shri", "Hey Siri", "Hey Shiri", "Hey Bro", and "OK Bro".
 * All legacy wake phrases (OK Shri, Hey Teri, OK Teri) are completely removed.
 * Rejects loose homophones (free/tree/street/stream/three/diary/very/fairy/berry) and
 * long mid-sentence chatter to prevent false activations from TV, YouTube, songs, and conversations.
 * Universal voice support: no owner registration, gender, or pitch restriction.
 */
object DualWakeWordMatcher {
    const val DEFAULT_MIN_CONFIDENCE: Double = 0.52
    private const val MAX_LEADING_WORDS: Int = 2
    private const val MAX_WORDS_IF_NOT_LEADING: Int = 8

    val heyShriEnglishGrammarPhrases: List<String> = listOf(
        "hey shri", "hey shree", "hey sri", "hey shrii", "hey sree",
        "hey shrey", "hay shri", "hay shree"
    )

    val heySiriEnglishGrammarPhrases: List<String> = listOf(
        "hey siri", "hey siree", "hey seeri", "hey ciri",
        "hay siri", "hay siree"
    )

    val heyShiriEnglishGrammarPhrases: List<String> = listOf(
        "hey shiri", "hey shiree", "hey sheeri",
        "hay shiri", "hay shiree"
    )

    val heyBroEnglishGrammarPhrases: List<String> = listOf(
        "hey bro", "hay bro", "hey broh", "hey brah"
    )

    val okBroEnglishGrammarPhrases: List<String> = listOf(
        "ok bro", "okay bro", "o k bro", "ok broh", "okay broh"
    )

    val heyShriHindiGrammarPhrases: List<String> = listOf(
        "हे श्री", "ए श्री", "हे श्रीय"
    )

    val heySiriHindiGrammarPhrases: List<String> = listOf(
        "हे सिरी", "ए सिरी", "हे सीरी"
    )

    val heyShiriHindiGrammarPhrases: List<String> = listOf(
        "हे शिरी", "ए शिरी", "हे शीरी"
    )

    val heyBroHindiGrammarPhrases: List<String> = listOf(
        "हे ब्रो", "ए ब्रो"
    )

    val okBroHindiGrammarPhrases: List<String> = listOf(
        "ओके ब्रो", "ओ के ब्रो"
    )

    private val orderedPatterns: List<Pair<WakeWordType, List<String>>> = listOf(
        WakeWordType.HEY_SHIRI to (heyShiriEnglishGrammarPhrases + listOf("he shiri", "he shiree") + heyShiriHindiGrammarPhrases),
        WakeWordType.HEY_SIRI to (heySiriEnglishGrammarPhrases + listOf("he siri", "he siree") + heySiriHindiGrammarPhrases),
        WakeWordType.HEY_SHRI to (heyShriEnglishGrammarPhrases + listOf("he shri", "he shree") + heyShriHindiGrammarPhrases),
        WakeWordType.OK_BRO to (okBroEnglishGrammarPhrases + listOf("ok brah", "okay brah") + okBroHindiGrammarPhrases),
        WakeWordType.HEY_BRO to (heyBroEnglishGrammarPhrases + listOf("he bro") + heyBroHindiGrammarPhrases)
    )

    @Volatile
    private var lastTriggerTimeMs: Long = 0L

    @Volatile
    private var lastTriggerType: WakeWordType? = null

    fun detect(
        rawTranscript: String,
        sourceEngine: String = "matcher",
        nowMs: Long = System.currentTimeMillis(),
        confidence: Double? = null,
        minConfidence: Double = DEFAULT_MIN_CONFIDENCE
    ): WakeWordDetection? {
        if (confidence != null && confidence < minConfidence) {
            return null
        }
        val cleaned = rawTranscript
            .replace(Regex("""[.,!?;:"'()\[\]{}]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isEmpty()) return null
        val lower = cleaned.lowercase(Locale.ROOT)
        val totalWords = lower.split(" ").count { it.isNotBlank() }

        for ((type, phrases) in orderedPatterns) {
            for (phrase in phrases) {
                val matchIndex = findBoundaryMatch(lower, phrase)
                if (matchIndex >= 0) {
                    val leadingText = lower.substring(0, matchIndex).trim()
                    val leadingWords = if (leadingText.isEmpty()) 0 else leadingText.split(" ").count { it.isNotBlank() }
                    // Anti-false-activation: ignore wake words buried inside long TV/YouTube/conversation sentences
                    if (leadingWords > MAX_LEADING_WORDS) continue
                    if (leadingWords > 0 && totalWords > MAX_WORDS_IF_NOT_LEADING) continue

                    val trailing = cleaned
                        .substring((matchIndex + phrase.length).coerceAtMost(cleaned.length))
                        .trim(',', '.', '!', '?', ' ', ':', '-')
                        .takeIf { it.isNotBlank() }
                    return WakeWordDetection(
                        type = type,
                        matchedPhrase = phrase,
                        trailingCommand = trailing,
                        rawTranscript = rawTranscript.trim(),
                        sourceEngine = sourceEngine,
                        timestampMs = nowMs,
                        confidence = confidence
                    )
                }
            }
        }
        return null
    }

    private fun findBoundaryMatch(haystack: String, needle: String): Int {
        var searchFrom = 0
        while (searchFrom <= haystack.length - needle.length) {
            val idx = haystack.indexOf(needle, searchFrom)
            if (idx < 0) return -1
            val end = idx + needle.length
            val startOk = idx == 0 || !isWordChar(haystack[idx - 1])
            val endOk = end == haystack.length || !isWordChar(haystack[end])
            if (startOk && endOk) {
                return idx
            }
            searchFrom = idx + 1
        }
        return -1
    }

    private fun isWordChar(c: Char): Boolean {
        return c.isLetterOrDigit() && c.code < 128
    }

    /**
     * Prevents duplicate triggers within [cooldownMs] for the same phrase or rapid cross-triggers.
     */
    fun shouldAcceptTrigger(
        detection: WakeWordDetection,
        cooldownMs: Long = 3_500L
    ): Boolean {
        val prevType = lastTriggerType
        if (prevType != null) {
            val elapsed = detection.timestampMs - lastTriggerTimeMs
            if (prevType == detection.type && elapsed in 0 until cooldownMs) {
                return false
            }
            if (elapsed in 0 until 1_500L) {
                return false
            }
        }
        lastTriggerType = detection.type
        lastTriggerTimeMs = detection.timestampMs
        return true
    }

    fun resetCooldown() {
        lastTriggerTimeMs = 0L
        lastTriggerType = null
    }
}

object OfflineWakeWordEngine {
    fun hasMicPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun canDrawOverlays(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    fun inspect(
        context: Context,
        activeLocaleTag: String = "en-IN",
        isPausedForActiveMic: Boolean = false,
        lastDetectedLabel: String? = null
    ): WakeEngineStatus {
        val installedVosk = VoskModelManager.findBestInstalledModel(context, activeLocaleTag)
        val onDeviceStt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        val generalStt = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

        return when {
            installedVosk != null -> WakeEngineStatus(
                isOnDeviceEngineAvailable = true,
                isVoskModelInstalled = true,
                isRecognitionAvailable = true,
                isPausedForActiveMic = isPausedForActiveMic,
                engineModeLabel = "VOSK OFFLINE (${installedVosk.spec.shortLabel})",
                activeLocaleTag = activeLocaleTag,
                setupHint = null,
                lastDetectedLabel = lastDetectedLabel
            )
            onDeviceStt -> WakeEngineStatus(
                isOnDeviceEngineAvailable = true,
                isVoskModelInstalled = false,
                isRecognitionAvailable = true,
                isPausedForActiveMic = isPausedForActiveMic,
                engineModeLabel = "ANDROID STT FALLBACK",
                activeLocaleTag = activeLocaleTag,
                setupHint = "Using Android SpeechRecognizer fallback (it auto-stops after silence). Download the free Vosk Offline Model (~36 MB, no API key) in Wake Diagnostics for silent continuous PCM wake detection.",
                lastDetectedLabel = lastDetectedLabel
            )
            generalStt -> WakeEngineStatus(
                isOnDeviceEngineAvailable = false,
                isVoskModelInstalled = false,
                isRecognitionAvailable = true,
                isPausedForActiveMic = isPausedForActiveMic,
                engineModeLabel = "CLOUD/FALLBACK STT",
                activeLocaleTag = activeLocaleTag,
                setupHint = "No offline Vosk model installed yet. Open Wake Diagnostics to download the Apache 2.0 Vosk model (English India ~36 MB or Hindi ~42 MB, no API key needed).",
                lastDetectedLabel = lastDetectedLabel
            )
            else -> WakeEngineStatus(
                isOnDeviceEngineAvailable = false,
                isVoskModelInstalled = false,
                isRecognitionAvailable = false,
                isPausedForActiveMic = isPausedForActiveMic,
                engineModeLabel = "NO ENGINE INSTALLED",
                activeLocaleTag = activeLocaleTag,
                setupHint = "No Android speech service found. Download the offline Vosk model in Wake Diagnostics so SHRI AI can listen directly from the microphone.",
                lastDetectedLabel = lastDetectedLabel
            )
        }
    }

    fun openOfflineSpeechSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    fun openOverlayPermissionSettings(context: Context): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
