package com.example.data.assistant

import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ai.AiStreamResult
import com.example.data.ai.ShriAiRepository
import com.example.data.local.AppLanguage
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.ShriAiDatabase
import com.example.ui.overlay.ShriOverlayController
import com.example.ui.overlay.SiriOverlayBus
import com.example.ui.overlay.SiriPopupActivity
import com.example.ui.overlay.SiriPopupPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "HeyShriWakeService"
private const val CHANNEL_WAKE_SERVICE = "shri_ai_wake_silent"
private const val CHANNEL_WAKE_ALERT = "shri_ai_wake_alert"
private const val NOTIFICATION_SERVICE_ID = 4201
private const val NOTIFICATION_WAKE_ALERT_ID = 4202
private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1_000L
private const val WAKE_LOCK_RENEW_INTERVAL_MS = 8 * 60 * 1_000L
private const val FALLBACK_SETTLE_MS = 450L
private const val FALLBACK_WATCHDOG_MS = 28_000L
private const val COMMAND_PAUSE_SAFETY_MS = 30_000L
private const val POPUP_AUTO_DISMISS_MS = 3_000L
private const val MAX_DIAG_EVENTS = 16

private const val ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT = 12
private const val ERROR_LANGUAGE_UNAVAILABLE_COMPAT = 13

const val ACTION_START_WAKE_WORD = "com.example.action.START_WAKE_WORD"
const val ACTION_STOP_WAKE_WORD = "com.example.action.STOP_WAKE_WORD"
const val ACTION_PAUSE_WAKE_WORD = "com.example.action.PAUSE_WAKE_WORD"
const val ACTION_RESUME_WAKE_WORD = "com.example.action.RESUME_WAKE_WORD"
const val ACTION_RELOAD_WAKE_ENGINE = "com.example.action.RELOAD_WAKE_ENGINE"
const val ACTION_POPUP_DISMISSED = "com.example.action.POPUP_DISMISSED"
const val ACTION_POPUP_MIC_TAP = "com.example.action.POPUP_MIC_TAP"
const val ACTION_PREVIEW_POPUP = "com.example.action.PREVIEW_POPUP"
const val EXTRA_LANGUAGE_TAG = "extra_language_tag"

const val EXTRA_START_VOICE_COMMAND = "extra_start_voice_command"
const val EXTRA_INITIAL_COMMAND = "extra_initial_command"
const val EXTRA_WAKE_WORD_TYPE = "extra_wake_word_type"
const val EXTRA_OPEN_TAB = "extra_open_tab"

/**
 * Backward-compatible facade over [DualWakeWordMatcher] supporting ONLY the five universal wake words:
 * Hey Shri, Hey Siri, Hey Shiri, Hey Bro, and OK Bro.
 */
object WakeWordMatcher {
    fun extractCommandIfTriggered(rawTranscript: String): Pair<Boolean, String?> {
        val hit = DualWakeWordMatcher.detect(rawTranscript) ?: return false to null
        return true to hit.trailingCommand
    }

    fun detectWakeWord(rawTranscript: String): WakeWordDetection? =
        DualWakeWordMatcher.detect(rawTranscript)
}

/**
 * Silent, always-on Android 16-compatible foreground microphone service.
 *
 * - Runs continuous offline PCM wake-word detection via [VoskAudioWakeEngine] (NS+AEC+AGC + adaptive noise gate).
 * - Never emits beeps/chimes while passively listening.
 * - Shows a floating Siri-style overlay popup over YouTube, Instagram, Chrome, Home Screen,
 *   or lock screen (via [SiriPopupActivity]) when Hey Shri, Hey Siri, Hey Shiri, Hey Bro, or OK Bro fires.
 * - Captures the complete Hindi/English/Hinglish command directly in the service even when
 *   MainActivity is stopped in the background, executes offline controls or Gemini AI, speaks
 *   the answer naturally, dismisses the popup, and silently resumes wake-word listening.
 */
class HeyShriWakeService : Service() {
    companion object {
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isPausedForActiveMic = MutableStateFlow(false)
        val isPausedForActiveMic: StateFlow<Boolean> = _isPausedForActiveMic.asStateFlow()

        private val _engineStatus = MutableStateFlow(WakeEngineStatus())
        val engineStatus: StateFlow<WakeEngineStatus> = _engineStatus.asStateFlow()

        private val _diagnostics = MutableStateFlow(WakeDiagnostics())
        val diagnostics: StateFlow<WakeDiagnostics> = _diagnostics.asStateFlow()

        private val _wakeEvents = MutableSharedFlow<WakeWordDetection>(extraBufferCapacity = 4)
        val wakeEvents: SharedFlow<WakeWordDetection> = _wakeEvents.asSharedFlow()

        @Volatile
        var isAppInForeground: Boolean = false

        fun refreshEngineStatus(context: Context, localeTag: String = _diagnostics.value.activeLocaleTag) {
            val status = OfflineWakeWordEngine.inspect(
                context = context,
                activeLocaleTag = localeTag,
                isPausedForActiveMic = _isPausedForActiveMic.value,
                lastDetectedLabel = _diagnostics.value.lastDetectedWakeWord
            )
            _engineStatus.value = status
            VoskModelManager.refreshStates(context)
            val micOk = OfflineWakeWordEngine.hasMicPermission(context)
            val overlayOk = OfflineWakeWordEngine.canDrawOverlays(context)
            val mode = when {
                status.isVoskModelInstalled -> WakeEngineMode.VOSK_OFFLINE
                status.isRecognitionAvailable -> WakeEngineMode.SPEECH_RECOGNIZER_FALLBACK
                else -> WakeEngineMode.UNAVAILABLE
            }
            _diagnostics.update {
                it.copy(
                    micPermissionGranted = micOk,
                    overlayPermissionGranted = overlayOk,
                    micOwnerLabel = MicrophoneArbitrator.currentOwner().label,
                    engineMode = mode,
                    activeLocaleTag = localeTag,
                    activeVoskModelId = VoskModelManager.findBestInstalledModel(context, localeTag)?.spec?.id
                )
            }
        }

        fun recordDiagnosticEvent(tag: String, detail: String, isError: Boolean = false) {
            val entry = WakeDiagnosticEvent(tag = tag, detail = detail, isError = isError)
            _diagnostics.update { current ->
                current.copy(recentEvents = (listOf(entry) + current.recentEvents).take(MAX_DIAG_EVENTS))
            }
        }

        fun recordDetection(detection: WakeWordDetection) {
            _engineStatus.value = _engineStatus.value.copy(lastDetectedLabel = detection.type.displayLabel)
            _diagnostics.update { current ->
                current.copy(
                    lastDetectedWakeWord = detection.type.displayLabel,
                    lastDetectedTranscript = detection.rawTranscript,
                    lastDetectedAtMs = detection.timestampMs,
                    totalWakeDetections = current.totalWakeDetections + 1,
                    consecutiveErrors = 0
                )
            }
            recordDiagnosticEvent(
                tag = "WAKE",
                detail = "${detection.type.displayLabel} matched \"${detection.matchedPhrase}\" (${detection.sourceEngine})"
            )
        }

        fun start(context: Context, languageTag: String = "en-IN"): Boolean {
            refreshEngineStatus(context, languageTag)
            val intent = Intent(context, HeyShriWakeService::class.java).apply {
                action = ACTION_START_WAKE_WORD
                putExtra(EXTRA_LANGUAGE_TAG, languageTag)
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                val restrictionMsg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    e is ForegroundServiceStartNotAllowedException
                ) {
                    "Android blocked starting the microphone service from the background. Open SHRI AI once to activate hands-free listening."
                } else {
                    "Could not start wake word service: ${e.localizedMessage ?: e.javaClass.simpleName}"
                }
                Log.w(TAG, restrictionMsg, e)
                _isRunning.value = false
                _diagnostics.update {
                    it.copy(
                        engineState = WakeEngineState.BLOCKED_BY_ANDROID,
                        androidRestrictionNotice = restrictionMsg,
                        lastErrorMessage = restrictionMsg,
                        micStatusLabel = "Blocked by Android"
                    )
                }
                recordDiagnosticEvent("ANDROID16", restrictionMsg, isError = true)
                false
            }
        }

        fun previewSiriPopup(context: Context) {
            val intent = Intent(context, HeyShriWakeService::class.java).apply {
                action = ACTION_PREVIEW_POPUP
            }
            try {
                if (_isRunning.value) {
                    context.startService(intent)
                } else {
                    val isLocked = (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)
                        ?.isKeyguardLocked == true
                    SiriOverlayBus.showWake("Hey Shri", lockScreen = isLocked)
                    SiriOverlayBus.updatePhase(SiriPopupPhase.LISTENING)
                    SiriOverlayBus.updateReply("", offline = false)
                    context.startActivity(
                        Intent(context, SiriPopupActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Preview popup launch failed", e)
            }
        }

        fun reloadEngine(context: Context, languageTag: String = _diagnostics.value.activeLocaleTag) {
            refreshEngineStatus(context, languageTag)
            if (!_isRunning.value) return
            try {
                context.startService(
                    Intent(context, HeyShriWakeService::class.java).apply {
                        action = ACTION_RELOAD_WAKE_ENGINE
                        putExtra(EXTRA_LANGUAGE_TAG, languageTag)
                    }
                )
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, HeyShriWakeService::class.java).apply {
                action = ACTION_STOP_WAKE_WORD
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
                context.stopService(Intent(context, HeyShriWakeService::class.java))
            }
        }

        fun pauseForActiveMic(context: Context, reason: String = "Command mic active") {
            if (!_isRunning.value) return
            _isPausedForActiveMic.value = true
            _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = true)
            _diagnostics.update {
                it.copy(
                    engineState = WakeEngineState.PAUSED_FOR_COMMAND,
                    micStatusLabel = reason,
                    micOwnerLabel = MicrophoneArbitrator.currentOwner().label,
                    isAudioFlowing = false,
                    audioRmsNormalized = 0f,
                    isSpeechDetected = false
                )
            }
            try {
                context.startService(
                    Intent(context, HeyShriWakeService::class.java).apply {
                        action = ACTION_PAUSE_WAKE_WORD
                    }
                )
            } catch (_: Exception) {
            }
        }

        fun pauseForSpeech(context: Context) {
            if (!_isRunning.value) return
            _isPausedForActiveMic.value = true
            _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = true)
            _diagnostics.update {
                it.copy(
                    engineState = WakeEngineState.PAUSED_FOR_TTS,
                    micStatusLabel = "Paused while SHRI speaks",
                    micOwnerLabel = MicOwner.TTS_OUTPUT.label,
                    isAudioFlowing = false,
                    audioRmsNormalized = 0f,
                    isSpeechDetected = false
                )
            }
            try {
                context.startService(
                    Intent(context, HeyShriWakeService::class.java).apply {
                        action = ACTION_PAUSE_WAKE_WORD
                    }
                )
            } catch (_: Exception) {
            }
        }

        fun resumeAfterActiveMic(context: Context) {
            if (!_isRunning.value) {
                _isPausedForActiveMic.value = false
                _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = false)
                return
            }
            _isPausedForActiveMic.value = false
            _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = false)
            try {
                context.startService(
                    Intent(context, HeyShriWakeService::class.java).apply {
                        action = ACTION_RESUME_WAKE_WORD
                    }
                )
            } catch (_: Exception) {
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var voskEngine: VoskAudioWakeEngine? = null
    private var fallbackRecognizer: SpeechRecognizer? = null
    private var commandRecognizer: SpeechRecognizer? = null
    private var serviceTts: TextToSpeech? = null
    private var isServiceTtsReady = false
    private var overlayController: ShriOverlayController? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private lateinit var prefsRepo: PreferencesRepository
    private lateinit var deviceController: OfflineDeviceController
    private lateinit var networkMonitor: NetworkMonitor
    private val aiRepo = ShriAiRepository()

    private var primaryLanguageTag: String = "en-IN"
    private var shouldKeepListening = false
    private var isHandlingPopupSession = false
    private var forceStandardStt = false
    private var forceEnUsLocale = false
    private var cycleToggleHindi = false
    private var fallbackActiveSinceMs = 0L
    private var lastWakeLockRenewMs = 0L
    private var lastMetricUiUpdateMs = 0L
    private var pendingPartialWake: WakeWordDetection? = null
    private var backoffMs = 600L
    private var popupFollowUpCount = 0
    private val backgroundSessionId = "wake_popup_session"

    private var onTtsDoneAction: (() -> Unit)? = null

    private val restartRunnable = Runnable {
        if (shouldKeepListening && !_isPausedForActiveMic.value && !isHandlingPopupSession) {
            startBestWakeEngine()
        }
    }

    private val fallbackWatchdogRunnable = Runnable {
        if (shouldKeepListening && !_isPausedForActiveMic.value && !isHandlingPopupSession && voskEngine?.isActive() != true) {
            val elapsed = System.currentTimeMillis() - fallbackActiveSinceMs
            if (elapsed >= FALLBACK_WATCHDOG_MS) {
                recordDiagnosticEvent("WATCHDOG", "Fallback STT stalled (${elapsed / 1000}s); restarting silently")
                scheduleRestart(FALLBACK_SETTLE_MS)
            }
        }
    }

    private val partialWakeCommitRunnable = Runnable {
        val candidate = pendingPartialWake
        pendingPartialWake = null
        if (candidate != null && shouldKeepListening && !_isPausedForActiveMic.value && !isHandlingPopupSession) {
            if (DualWakeWordMatcher.shouldAcceptTrigger(candidate)) {
                onWakeWordDetected(candidate)
            }
        }
    }

    private val pauseSafetyResumeRunnable = Runnable {
        if (shouldKeepListening && (_isPausedForActiveMic.value || isHandlingPopupSession)) {
            recordDiagnosticEvent("SAFETY", "Auto-resuming silent wake listener after session timeout")
            endPopupSessionAndResumeWake(dismissDelayMs = 0L)
        }
    }

    private val ttsSafetyRunnable = Runnable {
        val next = onTtsDoneAction
        onTtsDoneAction = null
        next?.invoke()
    }

    private val autoDismissPopupRunnable = Runnable {
        overlayController?.hide()
        SiriOverlayBus.dismiss()
        isHandlingPopupSession = false
        _isPausedForActiveMic.value = false
        _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = false)
        if (shouldKeepListening) {
            scheduleRestart(350L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefsRepo = PreferencesRepository(this)
        deviceController = OfflineDeviceController(this)
        networkMonitor = NetworkMonitor(this)
        ensureChannels()
        initServiceTts()

        overlayController = ShriOverlayController(
            context = this,
            onMicTap = {
                mainHandler.post {
                    startBackgroundCommandListening(activeWakeType = WakeWordType.HEY_SHRI)
                }
            },
            onDismissRequested = {
                mainHandler.post {
                    endPopupSessionAndResumeWake(dismissDelayMs = 0L)
                }
            }
        )

        voskEngine = VoskAudioWakeEngine(
            context = this,
            onWakeDetected = { detection ->
                mainHandler.post { onWakeWordDetected(detection) }
            },
            onAudioTelemetry = { t ->
                val now = System.currentTimeMillis()
                renewWakeLockIfNeeded(now)
                if (now - lastMetricUiUpdateMs >= 130L) {
                    lastMetricUiUpdateMs = now
                    _diagnostics.update {
                        it.copy(
                            micPermissionGranted = true,
                            micOwnerLabel = MicrophoneArbitrator.currentOwner().label,
                            micStatusLabel = when {
                                t.isClientSilenced -> "Silenced by Android (another app/call)"
                                t.isSpeech -> "Speech energy detected"
                                else -> "Silent monitoring (PCM active)"
                            },
                            isAudioFlowing = t.hasSignal,
                            isClientSilenced = t.isClientSilenced,
                            audioRmsNormalized = t.rmsNormalized,
                            audioDbFs = t.dbFs,
                            noiseFloorDb = t.noiseFloorDb,
                            snrDb = t.snrDb,
                            isSpeechDetected = t.isSpeech,
                            audioSourceLabel = t.audioSourceLabel,
                            audioEffectsLabel = t.audioEffectsLabel,
                            sampleRateHz = 16_000,
                            framesProcessed = t.framesProcessed,
                            lastAudioTimestampMs = now,
                            androidRestrictionNotice = if (t.isClientSilenced) {
                                "Android muted background mic audio temporarily because a call or another app is recording."
                            } else {
                                null
                            }
                        )
                    }
                }
            },
            onEngineStateChanged = { state, message ->
                mainHandler.post {
                    _diagnostics.update {
                        it.copy(
                            engineMode = WakeEngineMode.VOSK_OFFLINE,
                            engineState = state,
                            micOwnerLabel = MicrophoneArbitrator.currentOwner().label,
                            micStatusLabel = message
                        )
                    }
                    recordDiagnosticEvent("VOSK", message)
                    updateNotification(message)
                }
            },
            onError = { code, message ->
                mainHandler.post {
                    Log.e(TAG, "Vosk engine error ($code): $message")
                    recordError(code, message, "VOSK")
                    if (shouldKeepListening && !_isPausedForActiveMic.value && !isHandlingPopupSession) {
                        val nextDelay = (backoffMs * 2).coerceAtMost(4_500L)
                        backoffMs = nextDelay
                        scheduleRestart(nextDelay)
                    }
                }
            }
        )
        refreshEngineStatus(this, primaryLanguageTag)
    }

    private fun initServiceTts() {
        try {
            serviceTts = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isServiceTtsReady = true
                    serviceTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                mainHandler.removeCallbacks(ttsSafetyRunnable)
                                val next = onTtsDoneAction
                                onTtsDoneAction = null
                                next?.invoke()
                            }
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                mainHandler.removeCallbacks(ttsSafetyRunnable)
                                val next = onTtsDoneAction
                                onTtsDoneAction = null
                                next?.invoke()
                            }
                        }
                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post {
                                mainHandler.removeCallbacks(ttsSafetyRunnable)
                                val next = onTtsDoneAction
                                onTtsDoneAction = null
                                next?.invoke()
                            }
                        }
                    })
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Service TTS init failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_LANGUAGE_TAG)?.let {
            if (it.isNotBlank()) primaryLanguageTag = it
        }

        when (intent?.action) {
            ACTION_STOP_WAKE_WORD -> {
                recordDiagnosticEvent("SERVICE", "Stopped by user")
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_WAKE_WORD -> {
                _isPausedForActiveMic.value = true
                _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = true)
                cancelPendingTimers()
                stopWakeEnginesOnly()
                mainHandler.postDelayed(pauseSafetyResumeRunnable, COMMAND_PAUSE_SAFETY_MS)
                updateNotification("Paused briefly for active command")
                return START_STICKY
            }
            ACTION_RESUME_WAKE_WORD -> {
                _isPausedForActiveMic.value = false
                isHandlingPopupSession = false
                _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = false)
                mainHandler.removeCallbacks(pauseSafetyResumeRunnable)
                if (shouldKeepListening) {
                    recordDiagnosticEvent("SERVICE", "Returning to silent wake-word listening")
                    scheduleRestart(FALLBACK_SETTLE_MS)
                }
                return START_STICKY
            }
            ACTION_RELOAD_WAKE_ENGINE -> {
                if (shouldKeepListening && !_isPausedForActiveMic.value && !isHandlingPopupSession) {
                    recordDiagnosticEvent("SERVICE", "Reloading wake engine with updated model")
                    stopWakeEnginesOnly()
                    forceStandardStt = false
                    forceEnUsLocale = false
                    backoffMs = 600L
                    scheduleRestart(350L)
                }
                return START_STICKY
            }
            ACTION_POPUP_DISMISSED -> {
                endPopupSessionAndResumeWake(dismissDelayMs = 0L)
                return START_STICKY
            }
            ACTION_POPUP_MIC_TAP -> {
                startBackgroundCommandListening(WakeWordType.HEY_SHRI)
                return START_STICKY
            }
            ACTION_PREVIEW_POPUP -> {
                showSiriPopupUi(WakeWordType.HEY_SHRI, isLocked = isDeviceLocked())
                SiriOverlayBus.updatePhase(SiriPopupPhase.LISTENING)
                SiriOverlayBus.updateReply("", offline = false)
                mainHandler.removeCallbacks(autoDismissPopupRunnable)
                mainHandler.postDelayed(autoDismissPopupRunnable, 4_500L)
                return START_STICKY
            }
        }

        if (!OfflineWakeWordEngine.hasMicPermission(this)) {
            val msg = "RECORD_AUDIO permission missing"
            recordError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, msg, "PERM")
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        refreshEngineStatus(this, primaryLanguageTag)

        val notification = buildServiceNotification("Starting silent wake listener...")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_SERVICE_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_SERVICE_ID, notification)
            }
        } catch (e: Exception) {
            val restrictionMsg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                "Android 16 blocked background microphone start. Open SHRI AI to start listening."
            } else {
                "Foreground microphone service blocked: ${e.localizedMessage}"
            }
            Log.e(TAG, restrictionMsg, e)
            _diagnostics.update {
                it.copy(
                    engineState = WakeEngineState.BLOCKED_BY_ANDROID,
                    androidRestrictionNotice = restrictionMsg
                )
            }
            recordError(-10, restrictionMsg, "ANDROID16")
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        acquireBoundedWakeLock()
        shouldKeepListening = true
        _isRunning.value = true
        _isPausedForActiveMic.value = false
        isHandlingPopupSession = false
        forceStandardStt = false
        forceEnUsLocale = false
        backoffMs = 600L
        _diagnostics.update {
            it.copy(
                micPermissionGranted = true,
                androidRestrictionNotice = null,
                engineState = WakeEngineState.STARTING,
                micStatusLabel = "Initializing silent microphone..."
            )
        }
        recordDiagnosticEvent("SERVICE", "Silent foreground wake service active ($primaryLanguageTag)")
        scheduleRestart(120L)
        return START_STICKY
    }

    private fun startBestWakeEngine() {
        if (!shouldKeepListening || _isPausedForActiveMic.value || isHandlingPopupSession) return
        if (!OfflineWakeWordEngine.hasMicPermission(this)) {
            recordError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, "RECORD_AUDIO revoked", "PERM")
            stopSelfCleanly()
            return
        }

        var installedVosk = VoskModelManager.findBestInstalledModel(this, primaryLanguageTag)
        if (installedVosk == null) {
            val preferredSpec = if (primaryLanguageTag.startsWith("hi", ignoreCase = true)) {
                VoskModelManager.HINDI
            } else {
                VoskModelManager.ENGLISH_IN
            }
            val extracted = VoskModelManager.ensureBundledAssetExtracted(this, preferredSpec)
                ?: VoskModelManager.ensureBundledAssetExtracted(this, VoskModelManager.ENGLISH_IN)
                ?: VoskModelManager.ensureBundledAssetExtracted(this, VoskModelManager.HINDI)
            if (extracted != null) {
                installedVosk = VoskModelManager.findBestInstalledModel(this, primaryLanguageTag)
            }
        }

        if (installedVosk != null) {
            destroyFallbackRecognizer()
            _diagnostics.update {
                it.copy(
                    engineMode = WakeEngineMode.VOSK_OFFLINE,
                    activeVoskModelId = installedVosk.spec.id
                )
            }
            if (voskEngine?.start(installedVosk.absolutePath, installedVosk.spec.id) == true) {
                backoffMs = 600L
                return
            }
        }

        startFallbackSpeechRecognizer()
    }

    private fun startFallbackSpeechRecognizer() {
        if (!shouldKeepListening || _isPausedForActiveMic.value || isHandlingPopupSession) return
        voskEngine?.stop()

        if (!MicrophoneArbitrator.tryAcquire(MicOwner.WAKE_SERVICE)) {
            _diagnostics.update {
                it.copy(
                    engineState = WakeEngineState.INTERRUPTED,
                    micOwnerLabel = MicrophoneArbitrator.currentOwner().label,
                    micStatusLabel = "Mic busy (${MicrophoneArbitrator.currentOwner().label})"
                )
            }
            scheduleRestart(1_500L)
            return
        }

        val canUseOnDevice = !forceStandardStt &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(this) }.getOrDefault(false)

        if (!canUseOnDevice && !SpeechRecognizer.isRecognitionAvailable(this)) {
            MicrophoneArbitrator.release(MicOwner.WAKE_SERVICE)
            _diagnostics.update {
                it.copy(
                    engineMode = WakeEngineMode.UNAVAILABLE,
                    engineState = WakeEngineState.ERROR,
                    isAudioFlowing = false,
                    micStatusLabel = "No speech engine installed"
                )
            }
            recordError(-20, "No Vosk or Android SpeechRecognizer available", "ENGINE")
            updateNotification("Install Vosk offline model in Diagnostics")
            scheduleRestart(5_000L)
            return
        }

        destroyFallbackRecognizer()
        MicrophoneArbitrator.tryAcquire(MicOwner.WAKE_SERVICE)

        val activeLocale = when {
            forceEnUsLocale -> "en-US"
            primaryLanguageTag.startsWith("hi", ignoreCase = true) ->
                if (cycleToggleHindi) "en-IN" else "hi-IN"
            else ->
                if (cycleToggleHindi) "hi-IN" else primaryLanguageTag
        }
        cycleToggleHindi = !cycleToggleHindi

        try {
            fallbackRecognizer = if (canUseOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }.apply {
                setRecognitionListener(fallbackListener)
            }

            fallbackActiveSinceMs = System.currentTimeMillis()
            _diagnostics.update {
                it.copy(
                    engineMode = WakeEngineMode.SPEECH_RECOGNIZER_FALLBACK,
                    engineState = WakeEngineState.LISTENING_FALLBACK,
                    activeLocaleTag = activeLocale,
                    micOwnerLabel = MicOwner.WAKE_SERVICE.label,
                    audioSourceLabel = if (canUseOnDevice) "On-Device STT" else "Android STT",
                    micStatusLabel = "Fallback STT ($activeLocale) · install Vosk for silent mode",
                    restartCount = it.restartCount + 1
                )
            }
            updateNotification("Fallback STT ($activeLocale) · Install Vosk for silent wake")

            val listenIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLocale)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLocale)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, canUseOnDevice)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 900L)
            }
            fallbackRecognizer?.startListening(listenIntent)
            mainHandler.removeCallbacks(fallbackWatchdogRunnable)
            mainHandler.postDelayed(fallbackWatchdogRunnable, FALLBACK_WATCHDOG_MS)
        } catch (e: Exception) {
            MicrophoneArbitrator.release(MicOwner.WAKE_SERVICE)
            recordError(-21, "Fallback STT start failed: ${e.localizedMessage}", "STT")
            scheduleRestart(2_200L)
        }
    }

    private val fallbackListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            fallbackActiveSinceMs = System.currentTimeMillis()
            backoffMs = 600L
            _diagnostics.update {
                it.copy(
                    engineState = WakeEngineState.LISTENING_FALLBACK,
                    micStatusLabel = "Listening (Fallback STT)",
                    isAudioFlowing = true,
                    consecutiveErrors = 0,
                    lastAudioTimestampMs = fallbackActiveSinceMs
                )
            }
        }

        override fun onBeginningOfSpeech() {
            fallbackActiveSinceMs = System.currentTimeMillis()
            _diagnostics.update {
                it.copy(
                    isSpeechDetected = true,
                    isAudioFlowing = true,
                    lastAudioTimestampMs = fallbackActiveSinceMs
                )
            }
        }

        override fun onRmsChanged(rmsdB: Float) {
            val now = System.currentTimeMillis()
            if (now - lastMetricUiUpdateMs < 130L) return
            lastMetricUiUpdateMs = now
            val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            val approxDbFs = (-55f + norm * 45f).coerceIn(-90f, 0f)
            _diagnostics.update {
                it.copy(
                    isAudioFlowing = true,
                    audioRmsNormalized = norm,
                    audioDbFs = approxDbFs,
                    isSpeechDetected = norm > 0.35f,
                    lastAudioTimestampMs = now
                )
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() {
            _diagnostics.update { it.copy(isSpeechDetected = false, audioRmsNormalized = 0f) }
        }

        override fun onError(error: Int) {
            mainHandler.removeCallbacks(fallbackWatchdogRunnable)
            mainHandler.removeCallbacks(partialWakeCommitRunnable)
            pendingPartialWake = null
            MicrophoneArbitrator.release(MicOwner.WAKE_SERVICE)

            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                scheduleRestart(FALLBACK_SETTLE_MS)
                return
            }

            recordError(error, speechErrorLabel(error), "STT")
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                stopSelfCleanly()
                return
            }
            if (error == ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT || error == ERROR_LANGUAGE_UNAVAILABLE_COMPAT) {
                if (!forceStandardStt) {
                    forceStandardStt = true
                } else if (!forceEnUsLocale) {
                    forceEnUsLocale = true
                }
                scheduleRestart(1_200L)
                return
            }
            val delay = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 2_200L
                SpeechRecognizer.ERROR_AUDIO -> 2_000L
                SpeechRecognizer.ERROR_CLIENT -> {
                    forceStandardStt = true
                    1_500L
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 3_500L
                else -> (backoffMs * 2).coerceAtMost(4_500L)
            }
            backoffMs = delay
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            mainHandler.removeCallbacks(fallbackWatchdogRunnable)
            mainHandler.removeCallbacks(partialWakeCommitRunnable)
            pendingPartialWake = null
            MicrophoneArbitrator.release(MicOwner.WAKE_SERVICE)

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            for (candidate in matches) {
                val detection = DualWakeWordMatcher.detect(candidate, sourceEngine = "fallback-stt")
                if (detection != null && DualWakeWordMatcher.shouldAcceptTrigger(detection)) {
                    onWakeWordDetected(detection)
                    return
                }
            }
            scheduleRestart(FALLBACK_SETTLE_MS)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            for (candidate in matches) {
                val detection = DualWakeWordMatcher.detect(candidate, sourceEngine = "fallback-stt-partial")
                if (detection != null) {
                    if (detection.trailingCommand.isNullOrBlank()) {
                        pendingPartialWake = detection
                        mainHandler.removeCallbacks(partialWakeCommitRunnable)
                        mainHandler.postDelayed(partialWakeCommitRunnable, 360L)
                    } else if (DualWakeWordMatcher.shouldAcceptTrigger(detection)) {
                        mainHandler.removeCallbacks(partialWakeCommitRunnable)
                        pendingPartialWake = null
                        onWakeWordDetected(detection)
                    }
                    return
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun onWakeWordDetected(detection: WakeWordDetection) {
        if (isHandlingPopupSession) return
        Log.i(TAG, "WAKE DETECTED: ${detection.type.displayLabel} (source=${detection.sourceEngine})")

        isHandlingPopupSession = true
        _isPausedForActiveMic.value = true
        cancelPendingTimers()
        stopWakeEnginesOnly()

        _engineStatus.value = _engineStatus.value.copy(
            isPausedForActiveMic = true,
            lastDetectedLabel = detection.type.displayLabel
        )
        _diagnostics.update {
            it.copy(
                engineState = WakeEngineState.PAUSED_FOR_COMMAND,
                micStatusLabel = "Woke on ${detection.type.displayLabel}",
                isAudioFlowing = false,
                audioRmsNormalized = 0f,
                isSpeechDetected = false
            )
        }
        recordDetection(detection)
        popupFollowUpCount = 0

        val locked = isDeviceLocked()
        val appVisibleAndUnlocked = isAppInForeground && !locked
        val handledByForegroundApp = if (appVisibleAndUnlocked) _wakeEvents.tryEmit(detection) else false

        postWakeAlertNotification(detection)
        updateNotification("${detection.type.displayLabel} · Active")

        // Safety net if session gets interrupted
        mainHandler.postDelayed(pauseSafetyResumeRunnable, COMMAND_PAUSE_SAFETY_MS)

        // When user is actively looking at SHRI AI unlocked, let the in-app Jarvis orb handle it cleanly
        if (handledByForegroundApp) {
            return
        }

        // Otherwise (YouTube, Instagram, Chrome, Home Screen, or Lock Screen), pop up the floating Siri overlay!
        showSiriPopupUi(detection.type, isLocked = locked)

        // If user already spoke the full command in the same breath, execute it immediately!
        val trailing = detection.trailingCommand?.trim()
        if (!trailing.isNullOrBlank()) {
            SiriOverlayBus.updateTranscript(trailing)
            executeBackgroundCommand(trailing, detection.type)
            return
        }

        // Silent wake mode: pop up the tiny glowing circular orb and listen immediately (no beep, no announcement!)
        startBackgroundCommandListening(detection.type)
    }

    private fun showSiriPopupUi(type: WakeWordType, isLocked: Boolean) {
        SiriOverlayBus.showWake(type.displayLabel, lockScreen = isLocked)
        val showedOverlay = !isLocked && overlayController?.show() == true
        if (!showedOverlay) {
            val popupIntent = Intent(this, SiriPopupActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            try {
                startActivity(popupIntent)
            } catch (e: Exception) {
                Log.w(TAG, "Popup activity launch blocked by Android; using notification", e)
            }
        }
    }

    private fun startBackgroundCommandListening(activeWakeType: WakeWordType) {
        if (!OfflineWakeWordEngine.hasMicPermission(this)) {
            SiriOverlayBus.updatePhase(SiriPopupPhase.ERROR, "Microphone permission required.")
            endPopupSessionAndResumeWake(dismissDelayMs = 2_600L)
            return
        }
        stopWakeEnginesOnly()
        destroyCommandRecognizer()
        MicrophoneArbitrator.forceAcquire(MicOwner.COMMAND_MIC)

        SiriOverlayBus.updatePhase(SiriPopupPhase.LISTENING)
        SiriOverlayBus.updateTranscript("")
        SiriOverlayBus.updateReply("")
        _diagnostics.update {
            it.copy(
                engineState = WakeEngineState.PAUSED_FOR_COMMAND,
                micOwnerLabel = MicOwner.COMMAND_MIC.label,
                micStatusLabel = "Listening for command..."
            )
        }

        serviceScope.launch {
            val prefs = runCatching { prefsRepo.preferences.first() }.getOrNull()
            val localeTag = prefs?.language?.speechLocaleTag ?: primaryLanguageTag
            val preferOffline = !networkMonitor.isOnline.value || (prefs?.offlineModeOnly == true)

            mainHandler.post {
                try {
                    val useOnDevice = preferOffline &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(this@HeyShriWakeService) }
                            .getOrDefault(false)

                    commandRecognizer = if (useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SpeechRecognizer.createOnDeviceSpeechRecognizer(this@HeyShriWakeService)
                    } else {
                        SpeechRecognizer.createSpeechRecognizer(this@HeyShriWakeService)
                    }.apply {
                        setRecognitionListener(object : RecognitionListener {
                            var lastPartial = ""
                            override fun onReadyForSpeech(params: Bundle?) {
                                SiriOverlayBus.updatePhase(SiriPopupPhase.LISTENING)
                            }
                            override fun onBeginningOfSpeech() = Unit
                            override fun onRmsChanged(rmsdB: Float) {
                                val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                                SiriOverlayBus.updateRms(norm)
                            }
                            override fun onBufferReceived(buffer: ByteArray?) = Unit
                            override fun onEndOfSpeech() {
                                SiriOverlayBus.updatePhase(SiriPopupPhase.THINKING)
                            }
                            override fun onPartialResults(partialResults: Bundle?) {
                                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull()?.trim().orEmpty()
                                if (partial.isNotBlank()) {
                                    lastPartial = partial
                                    SiriOverlayBus.updateTranscript(partial)
                                }
                            }
                            override fun onResults(results: Bundle?) {
                                destroyCommandRecognizer()
                                MicrophoneArbitrator.release(MicOwner.COMMAND_MIC)
                                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull()?.trim().orEmpty()
                                    .ifBlank { lastPartial }
                                if (text.isNotBlank()) {
                                    SiriOverlayBus.updateTranscript(text)
                                    executeBackgroundCommand(text, activeWakeType)
                                } else {
                                    SiriOverlayBus.updatePhase(SiriPopupPhase.ERROR, "Didn't catch that.")
                                    endPopupSessionAndResumeWake(dismissDelayMs = 1_800L)
                                }
                            }
                            override fun onError(error: Int) {
                                destroyCommandRecognizer()
                                MicrophoneArbitrator.release(MicOwner.COMMAND_MIC)
                                if (lastPartial.isNotBlank() &&
                                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                                ) {
                                    SiriOverlayBus.updateTranscript(lastPartial)
                                    executeBackgroundCommand(lastPartial, activeWakeType)
                                } else {
                                    val msg = speechErrorLabel(error)
                                    recordError(error, msg, "CMD")
                                    SiriOverlayBus.updatePhase(SiriPopupPhase.ERROR, msg)
                                    endPopupSessionAndResumeWake(dismissDelayMs = 2_000L)
                                }
                            }
                            override fun onEvent(eventType: Int, params: Bundle?) = Unit
                        })
                    }

                    val cmdIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_000L)
                    }
                    commandRecognizer?.startListening(cmdIntent)
                } catch (e: Exception) {
                    destroyCommandRecognizer()
                    MicrophoneArbitrator.release(MicOwner.COMMAND_MIC)
                    recordError(-30, "Command recognizer failed: ${e.localizedMessage}", "CMD")
                    SiriOverlayBus.updatePhase(SiriPopupPhase.ERROR, "Could not start voice command mic.")
                    endPopupSessionAndResumeWake(dismissDelayMs = 2_200L)
                }
            }
        }
    }

    private fun executeBackgroundCommand(transcript: String, wakeType: WakeWordType) {
        SiriOverlayBus.updatePhase(SiriPopupPhase.THINKING)
        serviceScope.launch {
            val prefs = runCatching { prefsRepo.preferences.first() }.getOrNull()
            val language = prefs?.language ?: AppLanguage.ENGLISH
            val online = networkMonitor.isOnline.value && prefs?.offlineModeOnly != true
            val locked = isDeviceLocked()

            val dao = ShriAiDatabase.getInstance(this@HeyShriWakeService).dao()
            var allowFollowUp = false

            val (reply, isOffline) = when (val local = LocalCommandProcessor.process(transcript, language, online)) {
                is LocalCommandResult.Handled -> local.replyText to true
                is LocalCommandResult.CheckBattery -> deviceController.getBatteryStatusText() to true
                is LocalCommandResult.ToggleFlashlight -> deviceController.setFlashlight(local.enabled).second to true
                is LocalCommandResult.ControlConnectivity -> {
                    if (locked) "Please unlock your phone to change system settings." to true
                    else {
                        val res = deviceController.handleConnectivityOrSystemControl(local.target, local.requestedEnabled)
                        if (res.confirmationIntent != null) {
                            runCatching {
                                res.confirmationIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                startActivity(res.confirmationIntent)
                            }
                        }
                        res.message to true
                    }
                }
                is LocalCommandResult.SetDoNotDisturb ->
                    deviceController.setDoNotDisturb(local.enabled).message to true
                is LocalCommandResult.SetRingerMode ->
                    deviceController.setRingerMode(local.mode).message to true
                LocalCommandResult.TakeScreenshot ->
                    deviceController.takeScreenshot().message to true
                LocalCommandResult.StartScreenRecording ->
                    deviceController.handleConnectivityOrSystemControl(DeviceSettingTarget.SCREEN_RECORD, true).message to true
                is LocalCommandResult.SetDarkTheme -> {
                    serviceScope.launch { prefsRepo.setDarkTheme(local.enabled) }
                    val msg = if (local.systemSettings && !locked) {
                        deviceController.openDeviceSetting(DeviceSettingTarget.DISPLAY)
                        "SHRI AI switched to ${if (local.enabled) "Dark" else "Light"} theme. Adjust system Dark Mode in the opened Display settings."
                    } else {
                        "SHRI AI switched to ${if (local.enabled) "Dark" else "Light"} theme."
                    }
                    msg to true
                }
                is LocalCommandResult.AdjustVolume -> deviceController.adjustVolume(local.action, local.percent).second to true
                is LocalCommandResult.OpenApp -> {
                    if (locked) "Please unlock your phone to open ${local.appName}." to true
                    else deviceController.openInstalledApp(local.appName).second to true
                }
                is LocalCommandResult.CloseApp -> {
                    if (locked) "Please unlock your phone to close ${local.appName}." to true
                    else deviceController.closeAppPermitted(local.appName).second to true
                }
                is LocalCommandResult.ReelAction ->
                    ShriAccessibilityService.performReelOrScroll(this@HeyShriWakeService, local.command).second to true
                is LocalCommandResult.MediaCommand ->
                    MediaControlHelper.dispatch(this@HeyShriWakeService, local.action).second to true
                is LocalCommandResult.NavigateBack -> {
                    val ok = ShriAccessibilityService.navigateBack()
                    (if (ok) "Going back." else "Enable Accessibility Service for Back navigation.") to true
                }
                is LocalCommandResult.NavigateHome -> {
                    val ok = ShriAccessibilityService.navigateHome()
                    (if (ok) "Going home." else "Could not navigate home.") to true
                }
                is LocalCommandResult.InternetControlUnavailable -> {
                    if (!locked) deviceController.openDeviceSetting(DeviceSettingTarget.WIFI)
                    "Internet control is not available directly. Please use phone settings." to true
                }
                is LocalCommandResult.OpenDeviceSettings -> {
                    if (locked) "Please unlock your phone to open settings." to true
                    else {
                        deviceController.openDeviceSetting(local.target)
                        "Opening ${local.label}." to true
                    }
                }
                is LocalCommandResult.ReadNotifications -> {
                    if (locked) "Notifications remain hidden while your phone is locked." to true
                    else ShriNotificationListenerService.buildReadableSummary(this@HeyShriWakeService) to true
                }
                is LocalCommandResult.SearchWeb -> {
                    if (locked) "Please unlock your phone to search the web." to true
                    else if (online) {
                        deviceController.searchWeb(local.query)
                        "Searching Google for \"${local.query}\"." to false
                    } else {
                        "Web search requires an internet connection." to true
                    }
                }
                is LocalCommandResult.SaveQuickNote -> {
                    runCatching {
                        dao.insertQuickNote(com.example.data.local.QuickNoteEntity(content = local.noteText))
                    }
                    "Saved offline note: \"${local.noteText}\"." to true
                }
                is LocalCommandResult.CreatorQuery -> {
                    val profile = runCatching { dao.getCreatorProfile() }.getOrNull()
                        ?: com.example.data.local.CreatorProfileEntity.official()
                    CreatorProfileMatcher.formatReply(local.topic, profile, language) to true
                }
                is LocalCommandResult.LockScreen -> {
                    val ok = deviceController.lockScreenIfAuthorized()
                    (if (ok) "Locking screen now." else "Enable Screen Lock permission in Settings.") to true
                }
                is LocalCommandResult.CallContact, is LocalCommandResult.ConfirmPhoneCall,
                is LocalCommandResult.PromptForContact -> {
                    // Launch full app safely for outgoing call confirmation or contact picker!
                    val openApp = Intent(this@HeyShriWakeService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(EXTRA_INITIAL_COMMAND, transcript)
                    }
                    if (!locked) runCatching { startActivity(openApp) }
                    "Opening SHRI AI to handle your call safely." to true
                }
                is LocalCommandResult.PassToAi -> {
                    if (!online) {
                        "You're offline. Try volume, torch, time, battery, Reels scroll, or opening an app." to true
                    } else {
                        val history = runCatching {
                            dao.getMessagesOnce(backgroundSessionId).takeLast(10)
                        }.getOrDefault(emptyList())
                        val nowStr = SimpleDateFormat("EEEE, dd MMMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
                        com.example.ensureAppCheckConfiguredIfNeeded(applicationContext)
                        when (val ai = aiRepo.streamReply(history, transcript, language, nowStr) { partial ->
                            SiriOverlayBus.updatePhase(SiriPopupPhase.THINKING)
                            SiriOverlayBus.updateReply(partial, offline = false)
                        }) {
                            is AiStreamResult.Success -> {
                                com.example.AppCheckStatus.markRuntimeSuccess()
                                allowFollowUp = true
                                runCatching {
                                    val nowTs = System.currentTimeMillis()
                                    dao.upsertSession(
                                        ChatSessionEntity(
                                            id = backgroundSessionId,
                                            title = "Hands-Free Voice",
                                            preview = ai.text.take(80),
                                            updatedAt = nowTs
                                        )
                                    )
                                    dao.insertMessage(
                                        ChatMessageEntity(
                                            sessionId = backgroundSessionId,
                                            isUser = true,
                                            content = transcript,
                                            timestamp = nowTs
                                        )
                                    )
                                    dao.insertMessage(
                                        ChatMessageEntity(
                                            sessionId = backgroundSessionId,
                                            isUser = false,
                                            content = ai.text,
                                            timestamp = nowTs + 1,
                                            actionBadge = wakeType.displayLabel
                                        )
                                    )
                                }
                                ai.text to false
                            }
                            is AiStreamResult.Failure -> {
                                if (ai.isAppCheckFailure) {
                                    com.example.AppCheckStatus.markRuntimeFailure(ai.userMessage)
                                }
                                ai.userMessage to true
                            }
                        }
                    }
                }
                else -> {
                    val openApp = Intent(this@HeyShriWakeService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(EXTRA_INITIAL_COMMAND, transcript)
                    }
                    if (!locked) runCatching { startActivity(openApp) }
                    "Handling \"$transcript\" in SHRI AI." to true
                }
            }

            mainHandler.post {
                SiriOverlayBus.updateReply(reply, offline = isOffline)
                SiriOverlayBus.updatePhase(SiriPopupPhase.SPEAKING)
                val shouldSpeak = prefs?.voiceEnabled != false && prefs?.isMuted != true
                val wantsFollowUp = allowFollowUp &&
                    !locked &&
                    prefs?.continuousConversation == true &&
                    popupFollowUpCount < 2
                if (shouldSpeak) {
                    serviceSpeak(
                        text = reply,
                        speechRate = prefs?.speechRate ?: 1.0f,
                        voiceVolume = prefs?.voiceVolume ?: 1.0f
                    ) {
                        if (wantsFollowUp && isHandlingPopupSession) {
                            popupFollowUpCount += 1
                            startBackgroundCommandListening(wakeType)
                        } else {
                            endPopupSessionAndResumeWake(dismissDelayMs = POPUP_AUTO_DISMISS_MS)
                        }
                    }
                } else {
                    endPopupSessionAndResumeWake(dismissDelayMs = POPUP_AUTO_DISMISS_MS + 1_200L)
                }
            }
        }
    }

    private fun serviceSpeak(
        text: String,
        speechRate: Float = 1.0f,
        voiceVolume: Float = 1.0f,
        onFinished: () -> Unit
    ) {
        val clean = text.replace(Regex("[*_`#~>]"), "").trim()
        if (!isServiceTtsReady || clean.isBlank()) {
            mainHandler.postDelayed(onFinished, 200L)
            return
        }
        onTtsDoneAction = onFinished
        mainHandler.removeCallbacks(ttsSafetyRunnable)
        mainHandler.postDelayed(ttsSafetyRunnable, 8_500L)
        MicrophoneArbitrator.forceAcquire(MicOwner.TTS_OUTPUT)
        try {
            val hasDevanagari = clean.any { it in '\u0900'..'\u097F' }
            val preferHindi = hasDevanagari || primaryLanguageTag.startsWith("hi", ignoreCase = true)
            val lang = if (preferHindi) {
                Locale.forLanguageTag("hi-IN")
            } else {
                Locale.forLanguageTag("en-IN")
            }
            serviceTts?.setLanguage(lang)
            serviceTts?.setSpeechRate(speechRate.coerceIn(0.6f, 1.8f))
            // Pick the clearest available on-device Hindi voice when speaking Hindi
            if (preferHindi) {
                val bestHindi = runCatching {
                    serviceTts?.voices?.firstOrNull { v ->
                        v.locale.language == "hi" && !v.isNetworkConnectionRequired
                    } ?: serviceTts?.voices?.firstOrNull { it.locale.language == "hi" }
                }.getOrNull()
                if (bestHindi != null) {
                    runCatching { serviceTts?.voice = bestHindi }
                }
            }
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, voiceVolume.coerceIn(0.2f, 1.0f))
            }
            val res = serviceTts?.speak(clean, TextToSpeech.QUEUE_FLUSH, params, UUID.randomUUID().toString())
            if (res != TextToSpeech.SUCCESS) {
                mainHandler.removeCallbacks(ttsSafetyRunnable)
                onTtsDoneAction = null
                MicrophoneArbitrator.release(MicOwner.TTS_OUTPUT)
                onFinished()
            }
        } catch (_: Exception) {
            mainHandler.removeCallbacks(ttsSafetyRunnable)
            onTtsDoneAction = null
            MicrophoneArbitrator.release(MicOwner.TTS_OUTPUT)
            onFinished()
        }
    }

    private fun endPopupSessionAndResumeWake(dismissDelayMs: Long) {
        mainHandler.removeCallbacks(pauseSafetyResumeRunnable)
        mainHandler.removeCallbacks(autoDismissPopupRunnable)
        destroyCommandRecognizer()
        MicrophoneArbitrator.release(MicOwner.COMMAND_MIC)
        MicrophoneArbitrator.release(MicOwner.TTS_OUTPUT)
        if (dismissDelayMs <= 0L) {
            overlayController?.hide()
            SiriOverlayBus.dismiss()
            isHandlingPopupSession = false
            _isPausedForActiveMic.value = false
            _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = false)
            if (shouldKeepListening) {
                scheduleRestart(350L)
            }
        } else {
            mainHandler.postDelayed(autoDismissPopupRunnable, dismissDelayMs)
        }
    }

    private fun isDeviceLocked(): Boolean =
        runCatching {
            (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        }.getOrDefault(false)

    private fun recordError(code: Int, message: String, tag: String) {
        val now = System.currentTimeMillis()
        _diagnostics.update { current ->
            current.copy(
                engineState = if (current.engineState == WakeEngineState.BLOCKED_BY_ANDROID) {
                    WakeEngineState.BLOCKED_BY_ANDROID
                } else {
                    WakeEngineState.ERROR
                },
                lastErrorCode = code,
                lastErrorMessage = message,
                lastErrorAtMs = now,
                consecutiveErrors = current.consecutiveErrors + 1,
                micStatusLabel = "Error: $message"
            )
        }
        recordDiagnosticEvent(tag, "Code $code: $message", isError = true)
        updateNotification("Recovering wake listener ($message)")
    }

    private fun speechErrorLabel(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error (mic busy or unavailable)"
        SpeechRecognizer.ERROR_CLIENT -> "SpeechRecognizer client error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Missing RECORD_AUDIO permission"
        SpeechRecognizer.ERROR_NETWORK -> "Network error (offline pack missing)"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech matched"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "SpeechRecognizer busy"
        SpeechRecognizer.ERROR_SERVER -> "Speech service server error"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Speech timeout"
        ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT -> "Language not supported on device"
        ERROR_LANGUAGE_UNAVAILABLE_COMPAT -> "Offline language pack not downloaded"
        else -> "Recognition error ($code)"
    }

    private fun cancelPendingTimers() {
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(fallbackWatchdogRunnable)
        mainHandler.removeCallbacks(partialWakeCommitRunnable)
        mainHandler.removeCallbacks(pauseSafetyResumeRunnable)
        mainHandler.removeCallbacks(autoDismissPopupRunnable)
        mainHandler.removeCallbacks(ttsSafetyRunnable)
        pendingPartialWake = null
        onTtsDoneAction = null
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!shouldKeepListening || _isPausedForActiveMic.value || isHandlingPopupSession) return
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private fun stopWakeEnginesOnly() {
        voskEngine?.stop()
        destroyFallbackRecognizer()
        MicrophoneArbitrator.release(MicOwner.WAKE_SERVICE)
    }

    private fun destroyFallbackRecognizer() {
        mainHandler.removeCallbacks(fallbackWatchdogRunnable)
        try {
            fallbackRecognizer?.cancel()
            fallbackRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            fallbackRecognizer = null
        }
    }

    private fun destroyCommandRecognizer() {
        try {
            commandRecognizer?.cancel()
            commandRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            commandRecognizer = null
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireBoundedWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:ShriWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
                lastWakeLockRenewMs = System.currentTimeMillis()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not acquire bounded PARTIAL_WAKE_LOCK", e)
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun renewWakeLockIfNeeded(nowMs: Long) {
        if (!shouldKeepListening) return
        if (nowMs - lastWakeLockRenewMs >= WAKE_LOCK_RENEW_INTERVAL_MS) {
            try {
                wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
                lastWakeLockRenewMs = nowMs
            } catch (_: Exception) {
            }
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
    }

    private fun stopSelfCleanly() {
        shouldKeepListening = false
        isHandlingPopupSession = false
        _isRunning.value = false
        _isPausedForActiveMic.value = false
        _engineStatus.value = _engineStatus.value.copy(isPausedForActiveMic = false)
        _diagnostics.update {
            it.copy(
                engineState = if (it.engineState == WakeEngineState.BLOCKED_BY_ANDROID) {
                    WakeEngineState.BLOCKED_BY_ANDROID
                } else {
                    WakeEngineState.STOPPED
                },
                micStatusLabel = "Idle",
                micOwnerLabel = MicOwner.NONE.label,
                isAudioFlowing = false,
                audioRmsNormalized = 0f,
                isSpeechDetected = false
            )
        }
        cancelPendingTimers()
        overlayController?.release()
        SiriOverlayBus.dismiss()
        destroyCommandRecognizer()
        stopWakeEnginesOnly()
        releaseWakeLock()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }

    override fun onDestroy() {
        shouldKeepListening = false
        isHandlingPopupSession = false
        _isRunning.value = false
        _isPausedForActiveMic.value = false
        cancelPendingTimers()
        overlayController?.release()
        SiriOverlayBus.dismiss()
        destroyCommandRecognizer()
        voskEngine?.releaseModel()
        destroyFallbackRecognizer()
        runCatching {
            serviceTts?.stop()
            serviceTts?.shutdown()
        }
        serviceTts = null
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_WAKE_SERVICE) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_WAKE_SERVICE,
                        "SHRI AI Silent Listening Service",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Silent background wake-word listening for Hey Shri, Hey Siri, Hey Shiri, Hey Bro, and OK Bro"
                        setSound(null, null)
                        enableVibration(false)
                        enableLights(false)
                    }
                )
            }
            if (nm.getNotificationChannel(CHANNEL_WAKE_ALERT) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_WAKE_ALERT,
                        "SHRI AI Wake Activation",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Shows the Siri-style activation popup when SHRI AI wakes up"
                        setSound(null, null)
                        enableVibration(false)
                    }
                )
            }
        }
    }

    private fun updateNotification(statusText: String) {
        if (!_isRunning.value) return
        try {
            NotificationManagerCompat.from(this).notify(
                NOTIFICATION_SERVICE_ID,
                buildServiceNotification(statusText)
            )
        } catch (_: SecurityException) {
        }
    }

    private fun buildServiceNotification(statusText: String) =
        NotificationCompat.Builder(this, CHANNEL_WAKE_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("SHRI AI · Hey Shri / Hey Siri / Hey Shiri / Hey Bro / OK Bro")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    1,
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(
                R.mipmap.ic_launcher,
                "Stop",
                PendingIntent.getService(
                    this,
                    2,
                    Intent(this, HeyShriWakeService::class.java).apply { action = ACTION_STOP_WAKE_WORD },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    private fun postWakeAlertNotification(detection: WakeWordDetection) {
        if (!ReminderScheduler.hasNotificationPermission(this)) return
        val popupIntent = Intent(this, SiriPopupActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            NOTIFICATION_WAKE_ALERT_ID,
            popupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alert = NotificationCompat.Builder(this, CHANNEL_WAKE_ALERT)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${detection.type.displayLabel} · Activated")
            .setContentText(detection.trailingCommand?.let { "Running: \"$it\"" } ?: detection.type.spokenReply)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .setFullScreenIntent(contentPending, true)
            .setTimeoutAfter(8_000L)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_WAKE_ALERT_ID, alert)
        } catch (_: SecurityException) {
        }
    }
}
