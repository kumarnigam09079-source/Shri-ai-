package com.example.data.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.local.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceAssistantManager"
private const val LISTEN_SETTLE_AFTER_TTS_MS = 280L
private const val LISTEN_SETTLE_AFTER_WAKE_PAUSE_MS = 220L
private const val STOP_SAFETY_TIMEOUT_MS = 1_200L

// Android 12+ (API 31) SpeechRecognizer error constants referenced numerically for minSdk 24 compatibility
private const val ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT = 12
private const val ERROR_LANGUAGE_UNAVAILABLE_COMPAT = 13

enum class ListeningPhase {
    IDLE,
    PREPARING,
    LISTENING,
    PROCESSING,
    ERROR
}

data class VoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOffline: Boolean
)

class VoiceAssistantManager(
    context: Context,
    private val onFinalTranscript: (String) -> Unit,
    private val onFallbackToSystemDialog: (Intent) -> Unit = {},
    private val onSpeechCompleted: (Boolean) -> Unit = {},
    private val onMicPermissionMissing: () -> Unit = {},
    private val onMicSessionEnded: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var isTtsReady = false
    private var currentSpeechRate = 1.0f
    private var currentVoiceVolume = 1.0f
    private var currentLanguage = AppLanguage.ENGLISH
    private var selectedVoiceName: String? = null

    private var hasAttemptedStandardFallback = false
    private var hasAttemptedLocaleFallback = false
    private var hasAttemptedSystemFallback = false
    private var resultDeliveredForTurn = false
    private var isSystemDialogActive = false

    private var pendingStartRunnable: Runnable? = null
    private var stopTimeoutRunnable: Runnable? = null
    private var ttsSafetyRunnable: Runnable? = null
    private var notifyContinueForCurrentUtterance = false
    private var forceListenForCurrentUtterance = false

    private val _listeningPhase = MutableStateFlow(ListeningPhase.IDLE)
    val listeningPhase: StateFlow<ListeningPhase> = _listeningPhase.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    init {
        initTts()
    }

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun initTts() {
        try {
            textToSpeech = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true
                    loadAvailableVoices()
                    applyTtsConfig(currentLanguage, currentSpeechRate, selectedVoiceName)
                    textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                            clearTtsSafetyTimer()
                            val shouldContinue = notifyContinueForCurrentUtterance
                            val forceListen = forceListenForCurrentUtterance
                            notifyContinueForCurrentUtterance = false
                            forceListenForCurrentUtterance = false
                            if (shouldContinue || forceListen) {
                                mainHandler.postDelayed({
                                    onSpeechCompleted(forceListen)
                                }, 260L)
                            } else {
                                mainHandler.post { onMicSessionEnded() }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            clearTtsSafetyTimer()
                            val forceListen = forceListenForCurrentUtterance
                            notifyContinueForCurrentUtterance = false
                            forceListenForCurrentUtterance = false
                            if (forceListen) {
                                mainHandler.postDelayed({ onSpeechCompleted(true) }, 180L)
                            } else {
                                mainHandler.post { onMicSessionEnded() }
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                            clearTtsSafetyTimer()
                            val forceListen = forceListenForCurrentUtterance
                            notifyContinueForCurrentUtterance = false
                            forceListenForCurrentUtterance = false
                            if (forceListen) {
                                mainHandler.postDelayed({ onSpeechCompleted(true) }, 180L)
                            } else {
                                mainHandler.post { onMicSessionEnded() }
                            }
                        }
                    })
                } else {
                    Log.w(TAG, "TTS initialization returned status: $status")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
        }
    }

    private fun loadAvailableVoices() {
        val tts = textToSpeech ?: return
        try {
            val voices = tts.voices.orEmpty()
                .filter { voice ->
                    val lang = voice.locale?.language?.lowercase(Locale.ROOT).orEmpty()
                    lang == "en" || lang == "hi"
                }
                .sortedWith(
                    compareBy<android.speech.tts.Voice>(
                        { if (it.locale?.country.equals("IN", ignoreCase = true)) 0 else 1 },
                        { it.locale?.toLanguageTag().orEmpty() },
                        { it.name }
                    )
                )
                .take(12)
                .mapIndexed { idx, voice ->
                    val tag = voice.locale?.toLanguageTag() ?: "en-US"
                    val langLabel = when {
                        tag.startsWith("hi", ignoreCase = true) -> "Hindi"
                        tag.equals("en-IN", ignoreCase = true) -> "English (IN)"
                        tag.equals("en-GB", ignoreCase = true) -> "English (UK)"
                        tag.equals("en-US", ignoreCase = true) -> "English (US)"
                        else -> voice.locale?.displayName ?: tag
                    }
                    val mode = if (voice.isNetworkConnectionRequired) "Online" else "Offline"
                    VoiceOption(
                        name = voice.name,
                        displayLabel = "$langLabel · Voice ${idx + 1} ($mode)",
                        localeTag = tag,
                        isOffline = !voice.isNetworkConnectionRequired
                    )
                }
            _availableVoices.value = voices
        } catch (e: Exception) {
            Log.w(TAG, "Could not enumerate TTS voices", e)
        }
    }

    fun updateSpeechConfig(
        language: AppLanguage,
        speechRate: Float,
        voiceName: String? = selectedVoiceName,
        voiceVolume: Float = currentVoiceVolume
    ) {
        currentLanguage = language
        currentSpeechRate = speechRate.coerceIn(0.6f, 1.8f)
        currentVoiceVolume = voiceVolume.coerceIn(0.2f, 1.0f)
        selectedVoiceName = voiceName?.takeIf { it.isNotBlank() }
        if (isTtsReady) {
            applyTtsConfig(currentLanguage, currentSpeechRate, selectedVoiceName)
        }
    }

    private fun applyTtsConfig(language: AppLanguage, rate: Float, voiceName: String?) {
        val tts = textToSpeech ?: return
        val chosenVoice = if (!voiceName.isNullOrBlank()) {
            tts.voices?.firstOrNull { it.name == voiceName }
        } else {
            null
        }
        if (chosenVoice != null) {
            tts.voice = chosenVoice
        } else {
            val preferredLocale = when (language) {
                AppLanguage.HINDI -> Locale.forLanguageTag("hi-IN")
                AppLanguage.HINGLISH -> Locale.forLanguageTag("en-IN")
                AppLanguage.ENGLISH -> Locale.forLanguageTag("en-IN")
            }
            val langResult = tts.setLanguage(preferredLocale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.US)
            }
        }
        tts.setSpeechRate(rate)
        tts.setPitch(0.98f)
    }

    fun speak(
        text: String,
        continueListeningAfter: Boolean = false,
        forceListenFlag: Boolean = false
    ) {
        val clean = sanitizeForSpeech(text)
        if (clean.isBlank()) return
        if (!isTtsReady) {
            Log.w(TAG, "TTS not ready yet")
            if (forceListenFlag) {
                mainHandler.postDelayed({ onSpeechCompleted(true) }, 120L)
            }
            return
        }
        mainHandler.post {
            try {
                notifyContinueForCurrentUtterance = continueListeningAfter
                forceListenForCurrentUtterance = forceListenFlag
                clearTtsSafetyTimer()
                if (forceListenFlag) {
                    val watchdog = Runnable {
                        if (forceListenForCurrentUtterance) {
                            Log.w(TAG, "TTS safety timeout fired; activating command mic")
                            notifyContinueForCurrentUtterance = false
                            forceListenForCurrentUtterance = false
                            _isSpeaking.value = false
                            onSpeechCompleted(true)
                        }
                    }
                    ttsSafetyRunnable = watchdog
                    mainHandler.postDelayed(watchdog, 4_500L)
                }
                applyTtsConfig(currentLanguage, currentSpeechRate, selectedVoiceName)
                val utteranceId = UUID.randomUUID().toString()
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVoiceVolume)
                }
                val res = textToSpeech?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                if (res != TextToSpeech.SUCCESS && forceListenFlag) {
                    clearTtsSafetyTimer()
                    notifyContinueForCurrentUtterance = false
                    forceListenForCurrentUtterance = false
                    mainHandler.postDelayed({ onSpeechCompleted(true) }, 160L)
                }
            } catch (e: Exception) {
                Log.e(TAG, "TTS speak failed", e)
                clearTtsSafetyTimer()
                val force = forceListenForCurrentUtterance
                notifyContinueForCurrentUtterance = false
                forceListenForCurrentUtterance = false
                _isSpeaking.value = false
                if (force) {
                    mainHandler.postDelayed({ onSpeechCompleted(true) }, 160L)
                }
            }
        }
    }

    fun stopSpeaking() {
        clearTtsSafetyTimer()
        notifyContinueForCurrentUtterance = false
        forceListenForCurrentUtterance = false
        mainHandler.post {
            try {
                textToSpeech?.stop()
            } catch (_: Exception) {
            }
            _isSpeaking.value = false
        }
    }

    private fun clearTtsSafetyTimer() {
        ttsSafetyRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsSafetyRunnable = null
    }

    fun clearVoiceError() {
        _voiceError.value = null
        if (_listeningPhase.value == ListeningPhase.ERROR) {
            _listeningPhase.value = ListeningPhase.IDLE
        }
    }

    fun isSystemDialogInFlight(): Boolean = isSystemDialogActive

    fun buildSpeechIntent(
        language: AppLanguage,
        forSystemDialog: Boolean = false,
        preferOffline: Boolean = false,
        overrideLocaleTag: String? = null
    ): Intent {
        val localeTag = overrideLocaleTag?.takeIf { it.isNotBlank() } ?: language.speechLocaleTag
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 900L)
            if (forSystemDialog) {
                putExtra(
                    RecognizerIntent.EXTRA_PROMPT,
                    when (language) {
                        AppLanguage.HINDI -> "SHRI AI से बोलिए..."
                        AppLanguage.HINGLISH -> "SHRI AI se boliye..."
                        AppLanguage.ENGLISH -> "Speak to SHRI AI..."
                    }
                )
            }
        }
    }

    fun startListening(
        language: AppLanguage,
        preferOffline: Boolean = false,
        afterWakePause: Boolean = false
    ) {
        currentLanguage = language
        if (!hasRecordAudioPermission()) {
            _isListening.value = false
            _rmsLevel.value = 0f
            _listeningPhase.value = ListeningPhase.ERROR
            _voiceError.value = "Microphone permission is required. Tap Allow to speak with SHRI AI."
            onMicPermissionMissing()
            return
        }

        hasAttemptedStandardFallback = false
        hasAttemptedLocaleFallback = false
        hasAttemptedSystemFallback = false
        resultDeliveredForTurn = false
        isSystemDialogActive = false
        _voiceError.value = null
        _partialTranscript.value = ""
        _listeningPhase.value = ListeningPhase.PREPARING
        _isListening.value = true

        val wasSpeaking = _isSpeaking.value
        stopSpeaking()
        clearPendingRunnables()

        val delayMs = when {
            wasSpeaking -> LISTEN_SETTLE_AFTER_TTS_MS
            afterWakePause -> LISTEN_SETTLE_AFTER_WAKE_PAUSE_MS
            else -> 0L
        }

        val startRunnable = Runnable {
            startInlineRecognizer(
                language = language,
                preferOffline = preferOffline,
                forceStandard = false,
                overrideLocaleTag = null
            )
        }
        pendingStartRunnable = startRunnable
        if (delayMs > 0L) {
            mainHandler.postDelayed(startRunnable, delayMs)
        } else {
            mainHandler.post(startRunnable)
        }
    }

    private fun startInlineRecognizer(
        language: AppLanguage,
        preferOffline: Boolean,
        forceStandard: Boolean,
        overrideLocaleTag: String?
    ) {
        pendingStartRunnable = null

        val useOnDevice = !forceStandard &&
            preferOffline &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }.getOrDefault(false)

        if (!useOnDevice && !SpeechRecognizer.isRecognitionAvailable(appContext)) {
            Log.w(TAG, "Inline SpeechRecognizer unavailable; trying system voice dialog fallback")
            triggerSystemDialogFallback(language, preferOffline, overrideLocaleTag)
            return
        }

        MicrophoneArbitrator.forceAcquire(MicOwner.COMMAND_MIC)
        try {
            cleanupRecognizer()

            speechRecognizer = if (useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Log.i(TAG, "Starting on-device offline SpeechRecognizer (${overrideLocaleTag ?: language.speechLocaleTag})")
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                Log.i(TAG, "Starting standard SpeechRecognizer (${overrideLocaleTag ?: language.speechLocaleTag})")
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }.apply {
                setRecognitionListener(
                    createRecognitionListener(
                        language = language,
                        preferOffline = preferOffline,
                        usingOnDevice = useOnDevice,
                        activeLocaleTag = overrideLocaleTag
                    )
                )
            }

            if (speechRecognizer == null) {
                triggerSystemDialogFallback(language, preferOffline, overrideLocaleTag)
                return
            }

            val intent = buildSpeechIntent(
                language = language,
                forSystemDialog = false,
                preferOffline = preferOffline,
                overrideLocaleTag = overrideLocaleTag
            )
            _listeningPhase.value = ListeningPhase.PREPARING
            _isListening.value = true
            speechRecognizer?.startListening(intent)
        } catch (e: SecurityException) {
            Log.e(TAG, "Microphone permission denied when starting SpeechRecognizer", e)
            finishWithError("Microphone permission denied. Enable Microphone access in Settings.")
            onMicPermissionMissing()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start inline SpeechRecognizer", e)
            cleanupRecognizer()
            if (useOnDevice && !hasAttemptedStandardFallback) {
                hasAttemptedStandardFallback = true
                startInlineRecognizer(language, preferOffline = false, forceStandard = true, overrideLocaleTag = overrideLocaleTag)
            } else {
                triggerSystemDialogFallback(language, preferOffline, overrideLocaleTag)
            }
        }
    }

    private fun triggerSystemDialogFallback(
        language: AppLanguage,
        preferOffline: Boolean = false,
        overrideLocaleTag: String? = null
    ) {
        if (hasAttemptedSystemFallback) {
            finishWithError("Speech recognition service unavailable. Install Google Speech Services or type your command.")
            return
        }
        hasAttemptedSystemFallback = true
        isSystemDialogActive = true
        _isListening.value = true
        _listeningPhase.value = ListeningPhase.LISTENING
        _rmsLevel.value = 0f
        onFallbackToSystemDialog(
            buildSpeechIntent(
                language = language,
                forSystemDialog = true,
                preferOffline = preferOffline,
                overrideLocaleTag = overrideLocaleTag
            )
        )
    }

    fun handleSystemDialogResult(text: String?) {
        isSystemDialogActive = false
        clearPendingRunnables()
        _isListening.value = false
        _rmsLevel.value = 0f
        val cleaned = text?.trim().orEmpty()
        _partialTranscript.value = ""
        if (cleaned.isNotBlank()) {
            _voiceError.value = null
            _listeningPhase.value = ListeningPhase.IDLE
            deliverFinalTranscriptOnce(cleaned)
        } else {
            _listeningPhase.value = ListeningPhase.IDLE
        }
        onMicSessionEnded()
    }

    fun handleSystemDialogUnavailable() {
        isSystemDialogActive = false
        finishWithError("Voice input is unavailable on this device. Install Google app / Speech Services or type your command.")
    }

    fun stopListening() {
        clearPendingRunnables()
        mainHandler.post {
            if (!_isListening.value) return@post
            _listeningPhase.value = ListeningPhase.PROCESSING
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            val timeout = Runnable {
                if (_isListening.value && !isSystemDialogActive) {
                    val savedPartial = _partialTranscript.value.trim()
                    cleanupRecognizer()
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    _partialTranscript.value = ""
                    _listeningPhase.value = ListeningPhase.IDLE
                    if (savedPartial.isNotBlank()) {
                        deliverFinalTranscriptOnce(savedPartial)
                    }
                    onMicSessionEnded()
                }
            }
            stopTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, STOP_SAFETY_TIMEOUT_MS)
        }
    }

    fun cancelListening() {
        notifyContinueForCurrentUtterance = false
        isSystemDialogActive = false
        clearPendingRunnables()
        mainHandler.post {
            cleanupRecognizer()
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialTranscript.value = ""
            if (_listeningPhase.value != ListeningPhase.ERROR) {
                _listeningPhase.value = ListeningPhase.IDLE
            }
            onMicSessionEnded()
        }
    }

    private fun deliverFinalTranscriptOnce(text: String) {
        if (resultDeliveredForTurn) return
        resultDeliveredForTurn = true
        onFinalTranscript(text)
    }

    private fun finishWithError(message: String) {
        cleanupRecognizer()
        _isListening.value = false
        _rmsLevel.value = 0f
        _partialTranscript.value = ""
        _listeningPhase.value = ListeningPhase.ERROR
        _voiceError.value = message
        onMicSessionEnded()
    }

    private fun clearPendingRunnables() {
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
        stopTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        stopTimeoutRunnable = null
    }

    private fun cleanupRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
            MicrophoneArbitrator.release(MicOwner.COMMAND_MIC)
        }
    }

    private fun createRecognitionListener(
        language: AppLanguage,
        preferOffline: Boolean,
        usingOnDevice: Boolean,
        activeLocaleTag: String?
    ) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
            _listeningPhase.value = ListeningPhase.LISTENING
            _voiceError.value = null
        }

        override fun onBeginningOfSpeech() {
            _isListening.value = true
            _listeningPhase.value = ListeningPhase.LISTENING
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _rmsLevel.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _rmsLevel.value = 0f
            if (_isListening.value) {
                _listeningPhase.value = ListeningPhase.PROCESSING
            }
        }

        override fun onError(error: Int) {
            clearPendingRunnables()
            val savedPartial = _partialTranscript.value.trim()
            Log.w(
                TAG,
                "SpeechRecognizer onError code=$error onDevice=$usingOnDevice preferOffline=$preferOffline locale=${activeLocaleTag ?: language.speechLocaleTag}"
            )

            // If user already spoke usable words before timeout/no-match, process them!
            if (savedPartial.isNotBlank() &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                _isListening.value = false
                _rmsLevel.value = 0f
                _partialTranscript.value = ""
                _listeningPhase.value = ListeningPhase.IDLE
                deliverFinalTranscriptOnce(savedPartial)
                onMicSessionEnded()
                return
            }

            // 1. If on-device offline recognizer failed, retry with standard recognizer first
            if (usingOnDevice && !hasAttemptedStandardFallback &&
                (error == ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT ||
                    error == ERROR_LANGUAGE_UNAVAILABLE_COMPAT ||
                    error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_AUDIO ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
            ) {
                hasAttemptedStandardFallback = true
                cleanupRecognizer()
                mainHandler.postDelayed({
                    startInlineRecognizer(language, preferOffline = false, forceStandard = true, overrideLocaleTag = activeLocaleTag)
                }, 150L)
                return
            }

            // 2. If regional language pack (e.g., hi-IN / en-IN) is missing, retry with fallback en-US
            if (!hasAttemptedLocaleFallback &&
                (error == ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT || error == ERROR_LANGUAGE_UNAVAILABLE_COMPAT) &&
                (activeLocaleTag ?: language.speechLocaleTag) != "en-US"
            ) {
                hasAttemptedLocaleFallback = true
                cleanupRecognizer()
                mainHandler.postDelayed({
                    startInlineRecognizer(language, preferOffline = preferOffline, forceStandard = true, overrideLocaleTag = "en-US")
                }, 150L)
                return
            }

            // 3. Last-resort fallback to Android's system voice recognition activity
            val shouldSystemFallback = error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                error == SpeechRecognizer.ERROR_SERVER ||
                error == ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT ||
                error == ERROR_LANGUAGE_UNAVAILABLE_COMPAT

            if (shouldSystemFallback && !hasAttemptedSystemFallback) {
                cleanupRecognizer()
                triggerSystemDialogFallback(language, preferOffline, activeLocaleTag)
                return
            }

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                finishWithError("Microphone permission is required. Grant Microphone access to use voice.")
                onMicPermissionMissing()
                return
            }

            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Close other mic apps or pause Hey SHRI and retry."
                SpeechRecognizer.ERROR_CLIENT -> "Microphone could not start. Tap the mic to try again."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    if (preferOffline) {
                        "Offline speech pack unavailable. Download Hindi/English offline speech data in Android settings."
                    } else {
                        "Network error during voice recognition. Check internet or download an offline speech pack."
                    }
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the mic and speak clearly."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice engine is busy. Wait a second and tap the mic again."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic and speak."
                SpeechRecognizer.ERROR_SERVER -> "Speech server error. Please try again."
                ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT, ERROR_LANGUAGE_UNAVAILABLE_COMPAT ->
                    "Selected language pack is unavailable. Download Hindi/English voice data in Android Speech Settings."
                else -> "Voice recognition failed (code $error). Please try again."
            }
            finishWithError(message)
        }

        override fun onResults(results: Bundle?) {
            clearPendingRunnables()
            _isListening.value = false
            _rmsLevel.value = 0f
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
                .ifBlank { _partialTranscript.value.trim() }
            _partialTranscript.value = ""
            _listeningPhase.value = ListeningPhase.IDLE
            if (text.isNotBlank()) {
                _voiceError.value = null
                deliverFinalTranscriptOnce(text)
            } else {
                _voiceError.value = "Didn't catch that. Tap the mic and try again."
                _listeningPhase.value = ListeningPhase.ERROR
            }
            onMicSessionEnded()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
            if (partial.isNotBlank()) {
                _partialTranscript.value = partial
                if (_isListening.value) {
                    _listeningPhase.value = ListeningPhase.LISTENING
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun sanitizeForSpeech(raw: String): String {
        return raw
            .replace(Regex("[*_`#~>]"), "")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun release() {
        notifyContinueForCurrentUtterance = false
        isSystemDialogActive = false
        clearPendingRunnables()
        mainHandler.post {
            cleanupRecognizer()
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
            } catch (_: Exception) {
            } finally {
                textToSpeech = null
            }
        }
    }
}
