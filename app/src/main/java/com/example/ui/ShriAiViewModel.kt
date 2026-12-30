package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppCheckDiagnostic
import com.example.AppCheckStatus
import com.example.data.ai.AiStreamResult
import com.example.data.ai.ShriAiRepository
import com.example.data.ai.WebSource
import com.example.data.assistant.AdvancedCommandParsers
import com.example.data.assistant.CallLookupResult
import com.example.data.assistant.ContactMatch
import com.example.data.assistant.CreatorProfileMatcher
import com.example.data.assistant.DeviceSettingTarget
import com.example.data.assistant.HeyShriWakeService
import com.example.data.assistant.ListeningPhase
import com.example.data.assistant.LocalCommandProcessor
import com.example.data.assistant.LocalCommandResult
import com.example.data.assistant.MediaControlHelper
import com.example.data.assistant.MediaKeyAction
import com.example.data.assistant.NetworkMonitor
import com.example.data.assistant.OfflineDeviceController
import com.example.data.assistant.OfflineWakeWordEngine
import com.example.data.assistant.PhoneCallController
import com.example.data.assistant.ReelCommand
import com.example.data.assistant.ReminderScheduler
import com.example.data.assistant.RingerModeAction
import com.example.data.assistant.ShriAccessibilityService
import com.example.data.assistant.ShriNotificationListenerService
import com.example.data.assistant.SimAccountOption
import com.example.data.assistant.VoiceAssistantManager
import com.example.data.assistant.VoiceOption
import com.example.data.assistant.VolumeAction
import com.example.data.assistant.VoskModelInstallState
import com.example.data.assistant.VoskModelManager
import com.example.data.assistant.WakeDiagnostics
import com.example.data.assistant.WakeEngineStatus
import com.example.data.assistant.WakeWordDetection
import com.example.data.assistant.WakeWordType
import com.example.data.assistant.DualWakeWordMatcher
import com.example.data.local.AppLanguage
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.CreatorProfileEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.QuickNoteEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ShriAiDatabase
import com.example.data.local.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "ShriAiViewModel"

enum class AiCoreStatus {
    ONLINE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

data class PendingPhoneCall(
    val matches: List<ContactMatch>,
    val selectedMatchIndex: Int = 0,
    val simOptions: List<SimAccountOption> = emptyList(),
    val selectedSimIndex: Int = 0,
    val simWarning: String? = null,
    val hasCallPhonePermission: Boolean = false
) {
    val selectedMatch: ContactMatch
        get() = matches.getOrNull(selectedMatchIndex) ?: matches.first()

    val selectedSim: SimAccountOption?
        get() = simOptions.getOrNull(selectedSimIndex)

    val displayTarget: String
        get() = selectedMatch.labelWithType

    val phoneNumber: String
        get() = selectedMatch.phoneNumber
}

data class PermissionPromptState(
    val permission: String,
    val title: String,
    val explanation: String,
    val settingsSteps: String,
    val isDeniedGuidance: Boolean = false
)

sealed interface UiEvent {
    data class OpenUrl(val url: String) : UiEvent
    data class ShowMessage(val message: String) : UiEvent
    data class LaunchSystemSpeechDialog(val intent: Intent) : UiEvent
    data class RequestDeviceAdmin(val intent: Intent) : UiEvent
    data class RequestRoleIntent(val intent: Intent) : UiEvent
    data class RequestRuntimePermissions(val permissions: Array<String>) : UiEvent
    data class RequestSinglePermission(val permission: String) : UiEvent
    data class LaunchSystemConfirmation(val intent: Intent) : UiEvent
    data object RequestContinuousListen : UiEvent
    data object RequestMicPermission : UiEvent
    data object RequestNotificationPermission : UiEvent
    data object NavigateToChat : UiEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class ShriAiViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val dao = ShriAiDatabase.getInstance(appContext).dao()
    private val prefsRepo = PreferencesRepository(appContext)
    private val aiRepo = ShriAiRepository()
    private val networkMonitor = NetworkMonitor(appContext)
    private val deviceController = OfflineDeviceController(appContext)
    private val callController = PhoneCallController(appContext)

    private val voiceManager = VoiceAssistantManager(
        context = appContext,
        onFinalTranscript = { transcript ->
            sendMessage(prompt = transcript, fromVoice = true, navigateToChat = true)
        },
        onFallbackToSystemDialog = { intent ->
            _events.tryEmit(UiEvent.LaunchSystemSpeechDialog(intent))
        },
        onSpeechCompleted = { forceListen ->
            val prefs = preferences.value
            if ((forceListen || prefs.continuousConversation) &&
                !prefs.isMuted &&
                !isListening.value &&
                !_isGenerating.value
            ) {
                _events.tryEmit(UiEvent.RequestContinuousListen)
            }
        },
        onMicPermissionMissing = {
            _events.tryEmit(UiEvent.RequestMicPermission)
        },
        onMicSessionEnded = {
            if (!isListening.value && !isSpeaking.value && !_isGenerating.value) {
                HeyShriWakeService.resumeAfterActiveMic(appContext)
            }
        }
    )

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline
    val isWakeWordRunning: StateFlow<Boolean> = HeyShriWakeService.isRunning
    val wakeEngineStatus: StateFlow<WakeEngineStatus> = HeyShriWakeService.engineStatus
    val wakeDiagnostics: StateFlow<WakeDiagnostics> = HeyShriWakeService.diagnostics
    val voskModelStates: StateFlow<Map<String, VoskModelInstallState>> = VoskModelManager.modelStates
    val isAccessibilityConnected: StateFlow<Boolean> = ShriAccessibilityService.isConnected
    val isNotificationListenerConnected: StateFlow<Boolean> = ShriNotificationListenerService.isConnected
    val foregroundAppPackage: StateFlow<String?> = ShriAccessibilityService.foregroundPackage
    val availableVoices: StateFlow<List<VoiceOption>> = voiceManager.availableVoices
    val appCheckDiagnostic: StateFlow<AppCheckDiagnostic> = AppCheckStatus.diagnostic

    private val _pendingPhoneCall = MutableStateFlow<PendingPhoneCall?>(null)
    val pendingPhoneCall: StateFlow<PendingPhoneCall?> = _pendingPhoneCall.asStateFlow()

    private val _permissionPrompt = MutableStateFlow<PermissionPromptState?>(null)
    val permissionPrompt: StateFlow<PermissionPromptState?> = _permissionPrompt.asStateFlow()

    private val _isDeviceAdminActive = MutableStateFlow(deviceController.isDeviceAdminActive())
    val isDeviceAdminActive: StateFlow<Boolean> = _isDeviceAdminActive.asStateFlow()

    private val _controlState = MutableStateFlow(ControlCenterState())
    val controlState: StateFlow<ControlCenterState> = _controlState.asStateFlow()

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserPreferences()
    )

    val sessions: StateFlow<List<ChatSessionEntity>> = dao.observeSessions().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val reminders: StateFlow<List<ReminderEntity>> = dao.observeReminders().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val quickNotes: StateFlow<List<QuickNoteEntity>> = dao.observeQuickNotes().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _activeSessionId = MutableStateFlow(UUID.randomUUID().toString())
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    val activeMessages: StateFlow<List<ChatMessageEntity>> = _activeSessionId
        .flatMapLatest { id -> dao.observeMessages(id) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _lastErrorMessage = MutableStateFlow<String?>(null)
    val lastErrorMessage: StateFlow<String?> = _lastErrorMessage.asStateFlow()

    private val _lastFailedPrompt = MutableStateFlow<String?>(null)

    private val _messageSources = MutableStateFlow<Map<Long, List<WebSource>>>(emptyMap())
    val messageSources: StateFlow<Map<Long, List<WebSource>>> = _messageSources.asStateFlow()

    private var appCheckAlertShownOnce = false

    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val listeningPhase: StateFlow<ListeningPhase> = voiceManager.listeningPhase
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val rmsLevel: StateFlow<Float> = voiceManager.rmsLevel
    val voiceError: StateFlow<String?> = voiceManager.voiceError

    val aiStatus: StateFlow<AiCoreStatus> = combine(
        isListening,
        isGenerating,
        isSpeaking,
        _lastErrorMessage
    ) { listening, generating, speaking, error ->
        when {
            listening -> AiCoreStatus.LISTENING
            generating -> AiCoreStatus.THINKING
            speaking -> AiCoreStatus.SPEAKING
            !error.isNullOrBlank() -> AiCoreStatus.ERROR
            else -> AiCoreStatus.ONLINE
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AiCoreStatus.ONLINE
    )

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var activeGenerationJob: Job? = null
    private var awaitingContactForCall: Boolean = false
    private var pendingContactQueryAfterPermission: Pair<String, Int?>? = null
    private var pendingDirectCallAfterPermission: PendingPhoneCall? = null

    init {
        ReminderScheduler.ensureChannel(appContext)
        HeyShriWakeService.refreshEngineStatus(appContext, preferences.value.language.speechLocaleTag)
        refreshPermissionsAndStatus()
        viewModelScope.launch {
            preferences.collect { prefs ->
                voiceManager.updateSpeechConfig(
                    language = prefs.language,
                    speechRate = prefs.speechRate,
                    voiceName = prefs.selectedVoiceName,
                    voiceVolume = prefs.voiceVolume
                )
                HeyShriWakeService.refreshEngineStatus(appContext, prefs.language.speechLocaleTag)
                _controlState.value = _controlState.value.copy(
                    isEffectiveOnline = isOnline.value && !prefs.offlineModeOnly,
                    isOfflineModeForced = prefs.offlineModeOnly
                )
            }
        }
        viewModelScope.launch {
            isOnline.collect { online ->
                _controlState.value = _controlState.value.copy(
                    isEffectiveOnline = online && !preferences.value.offlineModeOnly
                )
            }
        }
        viewModelScope.launch {
            combine(
                isAccessibilityConnected,
                isNotificationListenerConnected
            ) { a11y, notif -> a11y to notif }.collect {
                refreshPermissionsAndStatus()
            }
        }
        viewModelScope.launch {
            HeyShriWakeService.wakeEvents.collect { detection ->
                handleWakeWordActivated(detection)
            }
        }
        viewModelScope.launch {
            HeyShriWakeService.engineStatus.collect { status ->
                _controlState.value = _controlState.value.copy(wakeEngineStatus = status)
            }
        }
    }

    fun handleWakeWordActivatedById(wakeWordTypeId: String?, trailingCommand: String? = null) {
        val type = WakeWordType.entries.firstOrNull { it.id == wakeWordTypeId } ?: WakeWordType.HEY_SHRI
        handleWakeWordActivated(
            WakeWordDetection(
                type = type,
                matchedPhrase = type.displayLabel,
                trailingCommand = trailingCommand
            )
        )
    }

    fun handleWakeWordActivated(detection: WakeWordDetection) {
        val trailing = detection.trailingCommand?.trim()
        if (!trailing.isNullOrBlank()) {
            HeyShriWakeService.pauseForSpeech(appContext)
            sendMessage(prompt = trailing, fromVoice = true, navigateToChat = false)
            return
        }
        // Silent Siri-style activation: start command listening immediately with no spoken wake announcement
        HeyShriWakeService.pauseForActiveMic(appContext)
        val offline = !isOnline.value || preferences.value.offlineModeOnly
        voiceManager.startListening(
            language = preferences.value.language,
            preferOffline = offline,
            afterWakePause = true
        )
    }

    fun openOfflineSpeechSettings() {
        if (!OfflineWakeWordEngine.openOfflineSpeechSettings(appContext)) {
            _events.tryEmit(UiEvent.ShowMessage("Open Android Settings → System → Languages → Voice Input to install offline packs."))
        }
    }

    fun downloadVoskModel(modelId: String) {
        viewModelScope.launch {
            val spec = VoskModelManager.getModelSpec(modelId)
            _events.emit(UiEvent.ShowMessage("Downloading ${spec?.displayName ?: modelId}..."))
            val result = VoskModelManager.downloadAndInstall(appContext, modelId)
            result.onSuccess { installed ->
                HeyShriWakeService.reloadEngine(appContext, preferences.value.language.speechLocaleTag)
                HeyShriWakeService.recordDiagnosticEvent(
                    tag = "MODEL",
                    detail = "Installed ${installed.spec.displayName} (${String.format(Locale.US, "%.1f", installed.sizeMb)} MB)"
                )
                _events.emit(UiEvent.ShowMessage("${installed.spec.displayName} installed! Offline wake engine ready."))
            }.onFailure { err ->
                HeyShriWakeService.recordDiagnosticEvent(
                    tag = "MODEL",
                    detail = "Download failed: ${err.localizedMessage ?: "unknown error"}",
                    isError = true
                )
                _events.emit(UiEvent.ShowMessage("Model download failed: ${err.localizedMessage ?: "Check internet"}"))
            }
        }
    }

    fun deleteVoskModel(modelId: String) {
        VoskModelManager.deleteModel(appContext, modelId)
        HeyShriWakeService.reloadEngine(appContext, preferences.value.language.speechLocaleTag)
        HeyShriWakeService.recordDiagnosticEvent("MODEL", "Deleted model $modelId")
        _events.tryEmit(UiEvent.ShowMessage("Removed offline Vosk model ($modelId)."))
    }

    /**
     * Runs an honest phrase-matcher self-test (does NOT fake microphone capture).
     */
    fun runMatcherSelfTest(phrase: String): String {
        DualWakeWordMatcher.resetCooldown()
        val hit = DualWakeWordMatcher.detect(phrase, sourceEngine = "matcher-self-test")
        return if (hit != null) {
            HeyShriWakeService.recordDiagnosticEvent(
                tag = "SELF-TEST",
                detail = "Matcher recognized \"${phrase}\" → ${hit.type.displayLabel} (reply: \"${hit.type.spokenReply}\")"
            )
            "Matcher OK: \"$phrase\" → ${hit.type.displayLabel}"
        } else {
            HeyShriWakeService.recordDiagnosticEvent(
                tag = "SELF-TEST",
                detail = "Matcher did NOT recognize \"$phrase\"",
                isError = true
            )
            "No match for \"$phrase\""
        }
    }

    fun startNewChat() {
        activeGenerationJob?.cancel()
        _isGenerating.value = false
        _streamingReply.value = null
        _lastErrorMessage.value = null
        _lastFailedPrompt.value = null
        voiceManager.stopSpeaking()
        _activeSessionId.value = UUID.randomUUID().toString()
    }

    fun openSession(sessionId: String) {
        activeGenerationJob?.cancel()
        _isGenerating.value = false
        _streamingReply.value = null
        _lastErrorMessage.value = null
        _activeSessionId.value = sessionId
        _events.tryEmit(UiEvent.NavigateToChat)
    }

    fun clearCurrentChat() {
        val sessionId = _activeSessionId.value
        activeGenerationJob?.cancel()
        _isGenerating.value = false
        _streamingReply.value = null
        _lastErrorMessage.value = null
        voiceManager.stopSpeaking()
        viewModelScope.launch {
            dao.clearSessionMessages(sessionId)
            dao.deleteSession(sessionId)
            _activeSessionId.value = UUID.randomUUID().toString()
            _events.emit(UiEvent.ShowMessage("Conversation cleared"))
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            dao.deleteSession(sessionId)
            if (_activeSessionId.value == sessionId) {
                startNewChat()
            }
        }
    }

    fun clearAllHistory() {
        activeGenerationJob?.cancel()
        _isGenerating.value = false
        _streamingReply.value = null
        _lastErrorMessage.value = null
        voiceManager.stopSpeaking()
        viewModelScope.launch {
            dao.clearAllSessions()
            _activeSessionId.value = UUID.randomUUID().toString()
            _events.emit(UiEvent.ShowMessage("All chat history cleared"))
        }
    }

    fun retryLastPrompt() {
        val prompt = _lastFailedPrompt.value ?: return
        _lastErrorMessage.value = null
        sendMessage(prompt = prompt, fromVoice = false, navigateToChat = false)
    }

    fun dismissError() {
        _lastErrorMessage.value = null
    }

    fun sendMessage(prompt: String, fromVoice: Boolean = false, navigateToChat: Boolean = false) {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty()) return

        if (navigateToChat) {
            _events.tryEmit(UiEvent.NavigateToChat)
        }

        activeGenerationJob?.cancel()
        _lastErrorMessage.value = null
        voiceManager.stopSpeaking()
        voiceManager.clearVoiceError()

        val sessionId = _activeSessionId.value
        val currentPrefs = preferences.value

        activeGenerationJob = viewModelScope.launch {
            try {
                // Capture prior context before inserting current message
                val existingMessages = dao.getMessagesOnce(sessionId)
                val now = System.currentTimeMillis()
                val sessionTitle = if (existingMessages.isEmpty()) {
                    cleaned.take(36).let { if (cleaned.length > 36) "$it..." else it }
                } else {
                    sessions.value.firstOrNull { it.id == sessionId }?.title ?: cleaned.take(36)
                }

                if (existingMessages.isEmpty()) {
                    dao.upsertSession(
                        ChatSessionEntity(
                            id = sessionId,
                            title = sessionTitle,
                            preview = cleaned.take(80),
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                }

                dao.insertMessage(
                    ChatMessageEntity(
                        sessionId = sessionId,
                        isUser = true,
                        content = cleaned,
                        timestamp = now
                    )
                )

                val effectiveOnline = isOnline.value && !currentPrefs.offlineModeOnly

                // Check verbal disambiguation ("first"/"second"/"pehla"/"doosra"/"work"/digits) or confirmation ("Haan"/"Yes"/"Nahi"/"Cancel")
                val pendingCall = _pendingPhoneCall.value
                if (pendingCall != null) {
                    val chosenIdx = if (pendingCall.matches.size > 1) {
                        AdvancedCommandParsers.matchDisambiguationChoice(cleaned, pendingCall.matches)
                    } else null
                    if (chosenIdx != null) {
                        val updated = pendingCall.copy(selectedMatchIndex = chosenIdx)
                        _pendingPhoneCall.value = updated
                        val picked = updated.selectedMatch
                        val reply = when (currentPrefs.language) {
                            AppLanguage.HINDI -> "ठीक है, ${picked.labelWithType} (${picked.phoneNumber}) को कॉल करूँ? हाँ बोलिए।"
                            AppLanguage.HINGLISH -> "Theek hai, ${picked.labelWithType} (${picked.phoneNumber}) ko call karun? Haan boliye."
                            AppLanguage.ENGLISH -> "Selected ${picked.labelWithType} (${picked.phoneNumber}). Say Yes to place the call."
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Contact Selected")
                        speakIfAllowed(reply, currentPrefs, continueAfter = true, forceListenAfter = true)
                        return@launch
                    } else if (AdvancedCommandParsers.isAffirmativeConfirmation(cleaned)) {
                        _pendingPhoneCall.value = null
                        val reply = executeConfirmedOutgoingCall(pendingCall, useDirectCall = true)
                        saveAssistantMessage(sessionId, sessionTitle, reply, if (callController.hasCallPhonePermission()) "Direct Call" else "Dialer")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                        return@launch
                    } else if (AdvancedCommandParsers.isNegativeConfirmation(cleaned)) {
                        _pendingPhoneCall.value = null
                        val reply = if (currentPrefs.language == AppLanguage.ENGLISH) {
                            "Call cancelled."
                        } else {
                            "Theek hai, call cancel kar diya."
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Call Cancelled")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                        return@launch
                    }
                }

                // If the user previously asked "Call lagao" without a name, treat this utterance as the contact name/number
                if (awaitingContactForCall) {
                    awaitingContactForCall = false
                    if (!AdvancedCommandParsers.isNegativeConfirmation(cleaned)) {
                        val reply = resolveAndQueueContactCall(cleaned, simSlot = null)
                        val shouldConfirmByVoice = _pendingPhoneCall.value != null
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Offline Call")
                        speakIfAllowed(
                            reply,
                            currentPrefs,
                            continueAfter = shouldConfirmByVoice,
                            forceListenAfter = shouldConfirmByVoice
                        )
                        return@launch
                    } else {
                        val reply = "Call cancelled."
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Call Cancelled")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                        return@launch
                    }
                }

                // Check real offline/native personal assistant commands first
                when (val local = LocalCommandProcessor.process(cleaned, currentPrefs.language, effectiveOnline)) {
                    is LocalCommandResult.Handled -> {
                        saveAssistantMessage(sessionId, sessionTitle, local.replyText, local.actionBadge)
                        speakIfAllowed(local.replyText, currentPrefs, continueAfter = fromVoice)
                    }

                    is LocalCommandResult.CheckBattery -> {
                        val batteryText = deviceController.getBatteryStatusText()
                        saveAssistantMessage(sessionId, sessionTitle, batteryText, "Offline Battery")
                        speakIfAllowed(batteryText, currentPrefs, continueAfter = fromVoice)
                    }

                    is LocalCommandResult.ToggleFlashlight -> {
                        val (ok, torchText) = deviceController.setFlashlight(local.enabled)
                        if (ok) {
                            _controlState.value = _controlState.value.copy(
                                isTorchOn = local.enabled,
                                systemControls = deviceController.readSystemControlSnapshot()
                            )
                        }
                        saveAssistantMessage(sessionId, sessionTitle, torchText, "Offline Torch")
                        speakIfAllowed(torchText, currentPrefs, continueAfter = fromVoice)
                    }

                    is LocalCommandResult.ControlConnectivity -> {
                        val res = deviceController.handleConnectivityOrSystemControl(local.target, local.requestedEnabled)
                        if (res.confirmationIntent != null) {
                            _events.emit(UiEvent.LaunchSystemConfirmation(res.confirmationIntent))
                        } else if (res.missingRuntimePermission != null) {
                            _events.emit(UiEvent.RequestSinglePermission(res.missingRuntimePermission))
                        }
                        _controlState.value = _controlState.value.copy(
                            systemControls = deviceController.readSystemControlSnapshot()
                        )
                        saveAssistantMessage(sessionId, sessionTitle, res.message, res.badge)
                        speakIfAllowed(res.message, currentPrefs, continueAfter = fromVoice && res.succeeded)
                    }

                    is LocalCommandResult.SetDoNotDisturb -> {
                        val res = deviceController.setDoNotDisturb(local.enabled)
                        _controlState.value = _controlState.value.copy(
                            systemControls = deviceController.readSystemControlSnapshot()
                        )
                        saveAssistantMessage(sessionId, sessionTitle, res.message, res.badge)
                        speakIfAllowed(res.message, currentPrefs, continueAfter = fromVoice && res.succeeded)
                    }

                    is LocalCommandResult.SetRingerMode -> {
                        val res = deviceController.setRingerMode(local.mode)
                        _controlState.value = _controlState.value.copy(
                            systemControls = deviceController.readSystemControlSnapshot()
                        )
                        saveAssistantMessage(sessionId, sessionTitle, res.message, res.badge)
                        speakIfAllowed(res.message, currentPrefs, continueAfter = fromVoice && res.succeeded)
                    }

                    LocalCommandResult.TakeScreenshot -> {
                        val res = deviceController.takeScreenshot()
                        saveAssistantMessage(sessionId, sessionTitle, res.message, res.badge)
                        speakIfAllowed(res.message, currentPrefs, continueAfter = fromVoice && res.succeeded)
                    }

                    LocalCommandResult.StartScreenRecording -> {
                        val res = deviceController.handleConnectivityOrSystemControl(DeviceSettingTarget.SCREEN_RECORD, true)
                        saveAssistantMessage(sessionId, sessionTitle, res.message, res.badge)
                        speakIfAllowed(res.message, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.SetDarkTheme -> {
                        setDarkTheme(local.enabled)
                        _controlState.value = _controlState.value.copy(isDarkTheme = local.enabled)
                        val reply = if (local.systemSettings) {
                            val opened = deviceController.openDeviceSetting(DeviceSettingTarget.DISPLAY)
                            if (opened) {
                                "SHRI AI switched to ${if (local.enabled) "Dark" else "Light"} theme. Android requires changing system-wide Dark Mode in the opened Display settings."
                            } else {
                                "SHRI AI switched to ${if (local.enabled) "Dark" else "Light"} theme."
                            }
                        } else {
                            "SHRI AI switched to ${if (local.enabled) "Dark" else "Light"} theme."
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Theme")
                        speakIfAllowed(reply, currentPrefs, continueAfter = fromVoice)
                    }

                    is LocalCommandResult.OpenDeviceSettings -> {
                        val ok = deviceController.openDeviceSetting(local.target)
                        val manualNote = if (local.target in setOf(
                                DeviceSettingTarget.WIFI,
                                DeviceSettingTarget.BLUETOOTH,
                                DeviceSettingTarget.HOTSPOT,
                                DeviceSettingTarget.MOBILE_DATA,
                                DeviceSettingTarget.AIRPLANE_MODE,
                                DeviceSettingTarget.BATTERY_SAVER,
                                DeviceSettingTarget.LOCATION
                            )
                        ) {
                            " Android requires toggling this setting directly."
                        } else {
                            ""
                        }
                        val reply = if (ok) {
                            "Opening ${local.label}.$manualNote"
                        } else {
                            "Could not open ${local.label} on this device."
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, local.label)
                        speakIfAllowed(reply, currentPrefs)
                    }

                    is LocalCommandResult.SetAlarm -> {
                        val ok = deviceController.setDeviceAlarm(local.hour, local.minute, local.label)
                        val formatted = String.format(Locale.getDefault(), "%02d:%02d", local.hour, local.minute)
                        val reply = if (ok) {
                            "Opening Clock app to set alarm for $formatted (${local.label})."
                        } else {
                            "No clock app available to set alarms."
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Offline Alarm")
                        speakIfAllowed(reply, currentPrefs)
                    }

                    is LocalCommandResult.SaveQuickNote -> {
                        dao.insertQuickNote(QuickNoteEntity(content = local.noteText))
                        val reply = when (currentPrefs.language) {
                            AppLanguage.HINDI -> "नोट सेव हो गया: \"${local.noteText}\""
                            AppLanguage.HINGLISH -> "Note save ho gaya: \"${local.noteText}\""
                            AppLanguage.ENGLISH -> "Saved offline note: \"${local.noteText}\""
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Offline Note")
                        speakIfAllowed(reply, currentPrefs)
                    }

                    is LocalCommandResult.ShowQuickNotes -> {
                        val notes = dao.getRecentQuickNotes()
                        val reply = if (notes.isEmpty()) {
                            "You have no saved offline notes yet. Say \"note buy milk\" to save one."
                        } else {
                            "Your recent offline notes:\n" + notes.mapIndexed { idx, n ->
                                "${idx + 1}. ${n.content}"
                            }.joinToString("\n")
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Offline Notes")
                        speakIfAllowed(reply, currentPrefs)
                    }

                    is LocalCommandResult.OpenApp -> {
                        val (_, reply) = deviceController.openInstalledApp(local.appName)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "App Launch")
                        speakIfAllowed(reply, currentPrefs, continueAfter = fromVoice)
                    }

                    is LocalCommandResult.CloseApp -> {
                        val (_, reply) = deviceController.closeAppPermitted(local.appName)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "App Control")
                        speakIfAllowed(reply, currentPrefs, continueAfter = fromVoice)
                    }

                    is LocalCommandResult.AdjustVolume -> {
                        val (_, reply) = deviceController.adjustVolume(local.action, local.percent)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Volume")
                        speakIfAllowed(reply, currentPrefs, continueAfter = fromVoice)
                    }

                    is LocalCommandResult.ConfirmPhoneCall -> {
                        if (callController.isEmergencyNumber(local.phoneNumber)) {
                            val blocked = "Emergency numbers cannot be automated. Please dial ${local.phoneNumber} manually."
                            saveAssistantMessage(sessionId, sessionTitle, blocked, "Safety Block")
                            speakIfAllowed(blocked, currentPrefs, continueAfter = false)
                        } else {
                            val pending = buildPendingPhoneCall(
                                matches = listOf(ContactMatch(local.displayTarget, local.phoneNumber)),
                                requestedSimSlot = local.simSlot
                            )
                            _pendingPhoneCall.value = pending
                            val simNote = pending.selectedSim?.let { " using ${it.displayLabel}" }.orEmpty()
                            val warnNote = pending.simWarning?.let { " Note: $it" }.orEmpty()
                            val reply = "Ready to call ${pending.displayTarget} (${pending.phoneNumber})$simNote. Please confirm.$warnNote"
                            saveAssistantMessage(sessionId, sessionTitle, reply, "Offline Call")
                            speakIfAllowed(reply, currentPrefs, continueAfter = false)
                        }
                    }

                    is LocalCommandResult.PromptForContact -> {
                        awaitingContactForCall = true
                        val reply = when (currentPrefs.language) {
                            AppLanguage.HINDI -> "किसको कॉल करूँ? संपर्क का नाम या नंबर बताइए।"
                            AppLanguage.HINGLISH -> "Kisko call karun? Contact ka naam ya number bataiye."
                            AppLanguage.ENGLISH -> "Who would you like to call? Please say a contact name or phone number."
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Offline Call")
                        speakIfAllowed(reply, currentPrefs, continueAfter = true, forceListenAfter = true)
                    }

                    is LocalCommandResult.CallContact -> {
                        val reply = resolveAndQueueContactCall(local.contactName, local.simSlot)
                        val shouldConfirmByVoice = _pendingPhoneCall.value != null
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Offline Call")
                        speakIfAllowed(
                            reply,
                            currentPrefs,
                            continueAfter = shouldConfirmByVoice,
                            forceListenAfter = shouldConfirmByVoice
                        )
                    }

                    is LocalCommandResult.RedialLastNumber -> {
                        val reply = resolveAndQueueRedial()
                        val shouldConfirmByVoice = _pendingPhoneCall.value != null
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Offline Redial")
                        speakIfAllowed(
                            reply,
                            currentPrefs,
                            continueAfter = shouldConfirmByVoice,
                            forceListenAfter = shouldConfirmByVoice
                        )
                    }

                    is LocalCommandResult.ShowRecentCalls -> {
                        val reply = handleShowRecentCalls()
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Recent Calls")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.AnswerCall -> {
                        val (_, reply) = callController.answerIncomingCall()
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Call Control")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.RejectCall -> {
                        val (_, reply) = callController.rejectIncomingCall()
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Call Control")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.EndCall -> {
                        val (_, reply) = callController.endOrRejectCall()
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Call Control")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.SetSpeakerphone -> {
                        val (ok, reply) = callController.setSpeakerphone(local.enabled)
                        if (ok) _controlState.value = _controlState.value.copy(isSpeakerOn = local.enabled)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Speakerphone")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.SetCallMute -> {
                        val (ok, reply) = callController.setCallMicrophoneMuted(local.muted)
                        if (ok) _controlState.value = _controlState.value.copy(isCallMicMuted = local.muted)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Call Mic")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.ReelAction -> {
                        val (_, reply) = ShriAccessibilityService.performReelOrScroll(appContext, local.command)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Reels Control")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.MediaCommand -> {
                        val (_, reply) = MediaControlHelper.dispatch(appContext, local.action)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Media Control")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.ReadNotifications -> {
                        val reply = ShriNotificationListenerService.buildReadableSummary(appContext)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Notifications")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.NavigateBack -> {
                        val ok = ShriAccessibilityService.navigateBack()
                        val reply = if (ok) {
                            "Going back."
                        } else {
                            "Enable 'SHRI AI Scroll Control' in Android Accessibility Settings to use the Back command."
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Navigation")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.NavigateHome -> {
                        val ok = ShriAccessibilityService.navigateHome() || runCatching {
                            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            appContext.startActivity(homeIntent)
                            true
                        }.getOrDefault(false)
                        val reply = if (ok) "Opening home screen." else "Could not open home screen."
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Home Screen")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.InternetControlUnavailable -> {
                        val reply = "Internet control is not available directly. Please use phone settings."
                        deviceController.openDeviceSetting(DeviceSettingTarget.WIFI)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "System Limit")
                        speakIfAllowed(reply, currentPrefs, continueAfter = false)
                    }

                    is LocalCommandResult.SearchWeb -> {
                        val ok = if (effectiveOnline) deviceController.searchWeb(local.query) else false
                        val reply = when {
                            !effectiveOnline -> "Web search for \"${local.query}\" requires an internet connection (or turn off Offline Mode)."
                            ok -> "Searching Google for \"${local.query}\"."
                            else -> "Could not open browser for web search."
                        }
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Web Search")
                        speakIfAllowed(reply, currentPrefs, continueAfter = fromVoice && !ok)
                    }

                    is LocalCommandResult.LockScreen -> {
                        if (deviceController.isDeviceAdminActive()) {
                            _isDeviceAdminActive.value = true
                            val locked = deviceController.lockScreenIfAuthorized()
                            val reply = if (locked) "Locking screen now." else "Unable to lock screen."
                            saveAssistantMessage(sessionId, sessionTitle, reply, "Screen Lock")
                        } else {
                            _isDeviceAdminActive.value = false
                            val reply = "Screen Lock requires your authorization. Enable SHRI AI Screen Lock in the dialog or Settings."
                            saveAssistantMessage(sessionId, sessionTitle, reply, "Admin Required")
                            _events.emit(UiEvent.RequestDeviceAdmin(deviceController.createDeviceAdminIntent()))
                            speakIfAllowed(reply, currentPrefs, continueAfter = false)
                        }
                    }

                    is LocalCommandResult.OpenUrl -> {
                        if (!effectiveOnline) {
                            val offlineMsg = "This website requires internet. Turn off Offline Mode or connect to Wi-Fi/data to open ${local.label.removePrefix("Opened ")}."
                            saveAssistantMessage(sessionId, sessionTitle, offlineMsg, "Offline Mode")
                            speakIfAllowed(offlineMsg, currentPrefs, continueAfter = fromVoice)
                        } else {
                            saveAssistantMessage(sessionId, sessionTitle, local.replyText, local.label)
                            _events.emit(UiEvent.OpenUrl(local.url))
                            speakIfAllowed(local.replyText, currentPrefs, continueAfter = false)
                        }
                    }

                    is LocalCommandResult.CreateReminder -> {
                        val triggerAt = System.currentTimeMillis() + local.delayMillis
                        val id = dao.insertReminder(
                            ReminderEntity(title = local.title, triggerAtMillis = triggerAt)
                        )
                        ReminderScheduler.schedule(appContext, id, local.title, triggerAt)
                        if (!ReminderScheduler.hasNotificationPermission(appContext)) {
                            _events.emit(UiEvent.RequestNotificationPermission)
                        }
                        saveAssistantMessage(sessionId, sessionTitle, local.replyText, "Reminder Set")
                        speakIfAllowed(local.replyText, currentPrefs, continueAfter = fromVoice)
                    }

                    is LocalCommandResult.CreatorQuery -> {
                        val profile = dao.getCreatorProfile() ?: CreatorProfileEntity.official()
                        val reply = CreatorProfileMatcher.formatReply(local.topic, profile, currentPrefs.language)
                        saveAssistantMessage(sessionId, sessionTitle, reply, "Creator Profile")
                        speakIfAllowed(reply, currentPrefs, continueAfter = fromVoice)
                    }

                    LocalCommandResult.PassToAi -> {
                        _isGenerating.value = true
                        _streamingReply.value = ""
                        val formattedDateTime = SimpleDateFormat(
                            "EEEE, dd MMMM yyyy, hh:mm a",
                            Locale.getDefault()
                        ).format(Date())

                        val result = aiRepo.streamReply(
                            historyMessages = existingMessages,
                            userPrompt = cleaned,
                            language = currentPrefs.language,
                            currentDateTime = formattedDateTime,
                            onPartialText = { partial ->
                                _streamingReply.value = partial
                            }
                        )

                        _isGenerating.value = false
                        _streamingReply.value = null

                        when (result) {
                            is AiStreamResult.Success -> {
                                _lastFailedPrompt.value = null
                                appCheckAlertShownOnce = false
                                AppCheckStatus.markRuntimeSuccess()
                                val badge = if (result.usedWebSearch) "Web Grounded" else null
                                val insertedId = saveAssistantMessage(sessionId, sessionTitle, result.text, badge)
                                if (result.sources.isNotEmpty() && insertedId > 0L) {
                                    _messageSources.value = _messageSources.value + (insertedId to result.sources)
                                }
                                if (fromVoice || currentPrefs.voiceEnabled) {
                                    speakIfAllowed(result.text, currentPrefs, continueAfter = fromVoice)
                                }
                            }

                            is AiStreamResult.Failure -> {
                                _lastFailedPrompt.value = cleaned
                                val displayMessage = result.userMessage
                                if (result.isAppCheckFailure) {
                                    appCheckAlertShownOnce = true
                                    AppCheckStatus.markRuntimeFailure(result.userMessage)
                                }
                                _lastErrorMessage.value = displayMessage
                                dao.insertMessage(
                                    ChatMessageEntity(
                                        sessionId = sessionId,
                                        isUser = false,
                                        content = displayMessage,
                                        timestamp = System.currentTimeMillis(),
                                        actionBadge = if (result.isAppCheckFailure) "App Check" else "Alert",
                                        isError = true
                                    )
                                )
                                dao.updateSessionMeta(
                                    sessionId = sessionId,
                                    title = sessionTitle,
                                    preview = if (result.isAppCheckFailure) "App Check required" else "Connection issue",
                                    updatedAt = System.currentTimeMillis()
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                _isGenerating.value = false
                _streamingReply.value = null
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error sending message", e)
                _isGenerating.value = false
                _streamingReply.value = null
                _lastErrorMessage.value = e.localizedMessage ?: "An unexpected error occurred."
            }
        }
    }

    private suspend fun saveAssistantMessage(
        sessionId: String,
        title: String,
        text: String,
        badge: String?
    ): Long {
        val now = System.currentTimeMillis()
        val insertedId = dao.insertMessage(
            ChatMessageEntity(
                sessionId = sessionId,
                isUser = false,
                content = text,
                timestamp = now,
                actionBadge = badge
            )
        )
        dao.updateSessionMeta(
            sessionId = sessionId,
            title = title,
            preview = text.replace("\n", " ").take(90),
            updatedAt = now
        )
        return insertedId
    }

    private fun speakIfAllowed(
        text: String,
        prefs: UserPreferences,
        continueAfter: Boolean = false,
        forceListenAfter: Boolean = false
    ) {
        if (prefs.voiceEnabled && !prefs.isMuted) {
            if (HeyShriWakeService.isRunning.value) {
                HeyShriWakeService.pauseForSpeech(appContext)
            }
            voiceManager.speak(
                text = text,
                continueListeningAfter = forceListenAfter || (continueAfter && prefs.continuousConversation),
                forceListenFlag = forceListenAfter
            )
        } else if (forceListenAfter) {
            // Even when muted, still listen for the user's command / "Haan" confirmation
            _events.tryEmit(UiEvent.RequestContinuousListen)
        } else {
            HeyShriWakeService.resumeAfterActiveMic(appContext)
        }
    }

    fun speakMessage(text: String) {
        if (preferences.value.isMuted) {
            _events.tryEmit(UiEvent.ShowMessage("Voice is muted. Tap the speaker icon to unmute."))
            return
        }
        voiceManager.speak(text)
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
    }

    fun toggleListening() {
        when (listeningPhase.value) {
            ListeningPhase.PREPARING, ListeningPhase.LISTENING -> {
                voiceManager.stopListening()
            }
            ListeningPhase.PROCESSING -> {
                voiceManager.cancelListening()
            }
            ListeningPhase.IDLE, ListeningPhase.ERROR -> {
                val wasWakeRunning = HeyShriWakeService.isRunning.value
                if (wasWakeRunning) {
                    HeyShriWakeService.pauseForActiveMic(appContext)
                }
                val offline = !isOnline.value || preferences.value.offlineModeOnly
                voiceManager.startListening(
                    language = preferences.value.language,
                    preferOffline = offline,
                    afterWakePause = wasWakeRunning
                )
            }
        }
    }

    fun onMicPermissionGranted() {
        val wasWakeRunning = HeyShriWakeService.isRunning.value
        if (wasWakeRunning) {
            HeyShriWakeService.pauseForActiveMic(appContext)
        }
        val offline = !isOnline.value || preferences.value.offlineModeOnly
        voiceManager.startListening(
            language = preferences.value.language,
            preferOffline = offline,
            afterWakePause = wasWakeRunning
        )
    }

    fun onHostStopped() {
        if (isListening.value && !voiceManager.isSystemDialogInFlight()) {
            voiceManager.cancelListening()
        }
    }

    fun clearVoiceError() {
        voiceManager.clearVoiceError()
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setWakeWordEnabled(enabled)
            if (enabled) {
                val started = HeyShriWakeService.start(appContext, preferences.value.language.speechLocaleTag)
                if (started) {
                    _events.emit(UiEvent.ShowMessage("Silent listening active for Hey Shri, Hey Siri, Hey Shiri, Hey Bro & OK Bro"))
                } else {
                    _events.emit(UiEvent.ShowMessage("Could not start background mic (Android restriction or missing permission). Check Wake Diagnostics."))
                }
            } else {
                HeyShriWakeService.stop(appContext)
                _events.emit(UiEvent.ShowMessage("Hands-free wake listening paused"))
            }
        }
    }

    fun openOverlayPermissionSettings() {
        if (!OfflineWakeWordEngine.openOverlayPermissionSettings(appContext)) {
            _events.tryEmit(UiEvent.ShowMessage("Open Android Settings → Apps → SHRI AI → Display over other apps."))
        }
    }

    fun previewSiriPopup() {
        HeyShriWakeService.previewSiriPopup(appContext)
        if (!OfflineWakeWordEngine.canDrawOverlays(appContext)) {
            _events.tryEmit(UiEvent.ShowMessage("Grant 'Display Over Other Apps' to show this popup above YouTube & Instagram."))
        }
    }

    fun addQuickNote(content: String) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            dao.insertQuickNote(QuickNoteEntity(content = clean))
            _events.emit(UiEvent.ShowMessage("Offline note saved"))
        }
    }

    fun deleteQuickNote(note: QuickNoteEntity) {
        viewModelScope.launch {
            dao.deleteQuickNote(note.id)
        }
    }

    fun onSystemSpeechResult(transcript: String?) {
        voiceManager.handleSystemDialogResult(transcript)
    }

    fun onSystemSpeechUnavailable() {
        voiceManager.handleSystemDialogUnavailable()
    }

    fun stopListeningIfActive() {
        if (isListening.value) {
            voiceManager.cancelListening()
        }
    }

    fun createReminder(title: String, delayMinutes: Long) {
        val cleanTitle = title.trim().ifBlank { "SHRI AI Reminder" }
        val triggerAt = System.currentTimeMillis() + (delayMinutes.coerceAtLeast(1) * 60_000L)
        viewModelScope.launch {
            val id = dao.insertReminder(ReminderEntity(title = cleanTitle, triggerAtMillis = triggerAt))
            ReminderScheduler.schedule(appContext, id, cleanTitle, triggerAt)
            if (!ReminderScheduler.hasNotificationPermission(appContext)) {
                _events.emit(UiEvent.RequestNotificationPermission)
            }
            _events.emit(UiEvent.ShowMessage("Reminder set for $delayMinutes min from now"))
        }
    }

    fun toggleReminderCompleted(reminder: ReminderEntity) {
        val next = !reminder.isCompleted
        viewModelScope.launch {
            dao.setReminderCompleted(reminder.id, next)
            if (next) {
                ReminderScheduler.cancel(appContext, reminder.id)
            } else if (reminder.triggerAtMillis > System.currentTimeMillis()) {
                ReminderScheduler.schedule(appContext, reminder.id, reminder.title, reminder.triggerAtMillis)
            }
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            ReminderScheduler.cancel(appContext, reminder.id)
            dao.deleteReminder(reminder.id)
        }
    }

    fun setDarkTheme(isDark: Boolean) {
        viewModelScope.launch { prefsRepo.setDarkTheme(isDark) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsRepo.setLanguage(language) }
    }

    fun setVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setVoiceEnabled(enabled)
            if (!enabled) voiceManager.stopSpeaking()
        }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { prefsRepo.setSpeechRate(rate) }
    }

    fun setVoiceVolume(volume: Float) {
        viewModelScope.launch { prefsRepo.setVoiceVolume(volume) }
    }

    fun setContinuousConversation(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setContinuousConversation(enabled)
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) "Continuous voice conversation enabled" else "Continuous conversation disabled"
                )
            )
        }
    }

    fun setSkipCallConfirmation(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSkipCallConfirmation(enabled)
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) {
                        "Single-match calls will dial directly (multiple matches still ask)"
                    } else {
                        "Call confirmation re-enabled before outgoing calls"
                    }
                )
            )
        }
    }

    fun setSelectedVoiceName(voiceName: String?) {
        viewModelScope.launch {
            prefsRepo.setSelectedVoiceName(voiceName)
            voiceManager.updateSpeechConfig(preferences.value.language, preferences.value.speechRate, voiceName)
        }
    }

    fun selectPendingCallMatch(index: Int) {
        val current = _pendingPhoneCall.value ?: return
        if (index in current.matches.indices) {
            _pendingPhoneCall.value = current.copy(selectedMatchIndex = index)
        }
    }

    fun selectPendingCallSim(index: Int) {
        val current = _pendingPhoneCall.value ?: return
        if (index in current.simOptions.indices) {
            _pendingPhoneCall.value = current.copy(selectedSimIndex = index)
        }
    }

    fun confirmPendingCall(useDirectCall: Boolean = true) {
        val pending = _pendingPhoneCall.value ?: return
        _pendingPhoneCall.value = null
        val msg = executeConfirmedOutgoingCall(pending, useDirectCall = useDirectCall)
        _events.tryEmit(UiEvent.ShowMessage(msg))
    }

    private fun executeConfirmedOutgoingCall(pending: PendingPhoneCall, useDirectCall: Boolean): String {
        if (useDirectCall && !callController.hasCallPhonePermission()) {
            pendingDirectCallAfterPermission = pending
            requestSinglePermissionWithRationale(
                permission = android.Manifest.permission.CALL_PHONE,
                forceShowRationale = true
            )
            return "Phone calling permission is needed to place a direct call to ${pending.selectedMatch.displayName}. You can also use Dialer."
        }
        val outcome = callController.placeCall(
            rawNumber = pending.phoneNumber,
            simOption = pending.selectedSim,
            useDirectCall = useDirectCall
        )
        return outcome.message
    }

    fun dismissPendingCall() {
        _pendingPhoneCall.value = null
    }

    fun dismissRecentCallsDialog() {
        _controlState.value = _controlState.value.copy(showRecentCallsDialog = false)
    }

    fun selectRecentCallToDial(name: String, number: String) {
        _controlState.value = _controlState.value.copy(showRecentCallsDialog = false)
        if (callController.isEmergencyNumber(number)) {
            _events.tryEmit(UiEvent.ShowMessage("Emergency numbers must be dialed manually."))
        } else {
            _pendingPhoneCall.value = buildPendingPhoneCall(
                matches = listOf(ContactMatch(displayName = name, phoneNumber = number)),
                requestedSimSlot = null
            )
        }
    }

    fun setOfflineModeOnly(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setOfflineModeOnly(enabled)
            refreshPermissionsAndStatus()
            _events.emit(
                UiEvent.ShowMessage(
                    if (enabled) "Offline Mode enabled · Using local commands only" else "Online Mode enabled · Gemini AI + local controls"
                )
            )
        }
    }

    fun setLockScreenAssistEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setLockScreenAssistEnabled(enabled) }
    }

    fun triggerDirectReelCommand(command: ReelCommand) {
        val (_, msg) = ShriAccessibilityService.performReelOrScroll(appContext, command)
        _events.tryEmit(UiEvent.ShowMessage(msg))
    }

    fun triggerDirectMediaCommand(action: MediaKeyAction) {
        val (_, msg) = MediaControlHelper.dispatch(appContext, action)
        _events.tryEmit(UiEvent.ShowMessage(msg))
    }

    fun triggerDirectVolume(action: VolumeAction) {
        val (_, msg) = deviceController.adjustVolume(action)
        _events.tryEmit(UiEvent.ShowMessage(msg))
    }

    fun triggerDirectTorch(enabled: Boolean) {
        val (ok, msg) = deviceController.setFlashlight(enabled)
        if (ok) _controlState.value = _controlState.value.copy(isTorchOn = enabled)
        _events.tryEmit(UiEvent.ShowMessage(msg))
    }

    fun triggerDirectOpenApp(appName: String) {
        val (_, msg) = deviceController.openInstalledApp(appName)
        _events.tryEmit(UiEvent.ShowMessage(msg))
    }

    fun triggerDirectOpenDeviceSetting(target: DeviceSettingTarget, label: String) {
        val ok = deviceController.openDeviceSetting(target)
        val msg = if (ok) {
            "Opening $label (Android requires manual toggle)."
        } else {
            "Could not open $label on this device."
        }
        _events.tryEmit(UiEvent.ShowMessage(msg))
    }

    fun triggerDirectConnectivityControl(target: DeviceSettingTarget, requestedEnabled: Boolean? = null) {
        val res = deviceController.handleConnectivityOrSystemControl(target, requestedEnabled)
        if (res.confirmationIntent != null) {
            _events.tryEmit(UiEvent.LaunchSystemConfirmation(res.confirmationIntent))
        } else if (res.missingRuntimePermission != null) {
            _events.tryEmit(UiEvent.RequestSinglePermission(res.missingRuntimePermission))
        }
        _controlState.value = _controlState.value.copy(
            systemControls = deviceController.readSystemControlSnapshot()
        )
        _events.tryEmit(UiEvent.ShowMessage(res.message))
    }

    fun triggerDirectDndToggle() {
        val current = deviceController.isDndEnabled()
        val res = deviceController.setDoNotDisturb(!current)
        _controlState.value = _controlState.value.copy(
            systemControls = deviceController.readSystemControlSnapshot()
        )
        _events.tryEmit(UiEvent.ShowMessage(res.message))
    }

    fun triggerDirectRingerModeCycle() {
        val next = when (deviceController.getCurrentRingerMode()) {
            RingerModeAction.NORMAL -> RingerModeAction.VIBRATE
            RingerModeAction.VIBRATE -> RingerModeAction.SILENT
            RingerModeAction.SILENT -> RingerModeAction.NORMAL
        }
        val res = deviceController.setRingerMode(next)
        _controlState.value = _controlState.value.copy(
            systemControls = deviceController.readSystemControlSnapshot()
        )
        _events.tryEmit(UiEvent.ShowMessage(res.message))
    }

    fun triggerDirectScreenshot() {
        val res = deviceController.takeScreenshot()
        _events.tryEmit(UiEvent.ShowMessage(res.message))
    }

    fun triggerDirectScreenRecord() {
        val res = deviceController.handleConnectivityOrSystemControl(DeviceSettingTarget.SCREEN_RECORD, true)
        _events.tryEmit(UiEvent.ShowMessage(res.message))
    }

    fun triggerDirectDarkThemeToggle() {
        val next = !preferences.value.isDarkTheme
        setDarkTheme(next)
        _controlState.value = _controlState.value.copy(isDarkTheme = next)
        _events.tryEmit(UiEvent.ShowMessage("SHRI AI switched to ${if (next) "Dark" else "Light"} theme."))
    }

    fun triggerDirectCallAction(action: String) {
        when (action) {
            "redial" -> _events.tryEmit(UiEvent.ShowMessage(resolveAndQueueRedial()))
            "recent" -> {
                val msg = handleShowRecentCalls()
                if (!_controlState.value.showRecentCallsDialog) _events.tryEmit(UiEvent.ShowMessage(msg))
            }
            "answer" -> _events.tryEmit(UiEvent.ShowMessage(callController.answerIncomingCall().second))
            "reject" -> _events.tryEmit(UiEvent.ShowMessage(callController.rejectIncomingCall().second))
            "end" -> _events.tryEmit(UiEvent.ShowMessage(callController.endOrRejectCall().second))
            "speaker_toggle" -> {
                val next = !_controlState.value.isSpeakerOn
                val (ok, msg) = callController.setSpeakerphone(next)
                if (ok) _controlState.value = _controlState.value.copy(isSpeakerOn = next)
                _events.tryEmit(UiEvent.ShowMessage(msg))
            }
            "mic_mute_toggle" -> {
                val next = !_controlState.value.isCallMicMuted
                val (ok, msg) = callController.setCallMicrophoneMuted(next)
                if (ok) _controlState.value = _controlState.value.copy(isCallMicMuted = next)
                _events.tryEmit(UiEvent.ShowMessage(msg))
            }
            "lock_screen" -> {
                if (deviceController.isDeviceAdminActive()) {
                    deviceController.lockScreenIfAuthorized()
                } else {
                    requestDeviceAdminActivation()
                }
            }
            "notifications" -> {
                val summary = ShriNotificationListenerService.buildReadableSummary(appContext)
                _events.tryEmit(UiEvent.ShowMessage(summary.take(120)))
                speakIfAllowed(summary, preferences.value, continueAfter = false)
            }
        }
    }

    fun requestDefaultDialerRole() {
        val intent = callController.createDefaultDialerRoleIntent()
        if (intent != null) {
            _events.tryEmit(UiEvent.RequestRoleIntent(intent))
        } else {
            _events.tryEmit(UiEvent.ShowMessage(
                if (callController.isDefaultDialer()) "SHRI AI is already set as your Default Dialer."
                else "Default Dialer role is unavailable on this device."
            ))
        }
    }

    fun requestPhonePermissions() {
        val perms = buildList {
            if (!callController.hasReadContactsPermission()) add(android.Manifest.permission.READ_CONTACTS)
            if (!callController.hasReadCallLogPermission()) add(android.Manifest.permission.READ_CALL_LOG)
            if (!callController.hasCallPhonePermission()) add(android.Manifest.permission.CALL_PHONE)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                !callController.hasAnswerCallsPermission()
            ) {
                add(android.Manifest.permission.ANSWER_PHONE_CALLS)
            }
        }.toTypedArray()
        if (perms.isNotEmpty()) {
            _events.tryEmit(UiEvent.RequestRuntimePermissions(perms))
        } else {
            _events.tryEmit(UiEvent.ShowMessage("All calling permissions are already granted."))
        }
    }

    fun requestContactsPermissionOnly() {
        requestSinglePermissionWithRationale(android.Manifest.permission.READ_CONTACTS, forceShowRationale = true)
    }

    fun requestCallPhonePermissionOnly() {
        requestSinglePermissionWithRationale(android.Manifest.permission.CALL_PHONE, forceShowRationale = true)
    }

    fun requestPhoneStatePermissionOnly() {
        requestSinglePermissionWithRationale(android.Manifest.permission.READ_PHONE_STATE, forceShowRationale = true)
    }

    private fun permissionSpec(permission: String): PermissionPromptState = when (permission) {
        android.Manifest.permission.READ_CONTACTS -> PermissionPromptState(
            permission = permission,
            title = "Allow Contacts Access",
            explanation = "SHRI AI needs Contacts permission to search saved names like Mummy, Papa, or Rahul completely offline.",
            settingsSteps = "To enable later: Open Android Settings → Apps → SHRI AI → Permissions → Contacts → Allow."
        )
        android.Manifest.permission.CALL_PHONE -> PermissionPromptState(
            permission = permission,
            title = "Allow Direct Phone Calls",
            explanation = "SHRI AI needs Phone permission to start direct SIM calls (ACTION_CALL) after you confirm. Without it, SHRI AI safely opens the dialer instead.",
            settingsSteps = "To enable later: Open Android Settings → Apps → SHRI AI → Permissions → Phone → Allow."
        )
        android.Manifest.permission.READ_PHONE_STATE -> PermissionPromptState(
            permission = permission,
            title = "Allow Phone State (Optional)",
            explanation = "Only needed to detect dual-SIM cards and check cellular signal strength before calling.",
            settingsSteps = "To enable later: Open Android Settings → Apps → SHRI AI → Permissions → Phone → Allow."
        )
        else -> PermissionPromptState(
            permission = permission,
            title = "Permission Required",
            explanation = "This permission is required for the requested Android calling action.",
            settingsSteps = "To enable later: Open Android Settings → Apps → SHRI AI → Permissions."
        )
    }

    private fun requestSinglePermissionWithRationale(permission: String, forceShowRationale: Boolean = false) {
        val alreadyGranted = androidx.core.content.ContextCompat.checkSelfPermission(
            appContext, permission
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (alreadyGranted) {
            viewModelScope.launch { prefsRepo.recordPermissionResult(permission, true) }
            return
        }
        val askedBefore = permission in preferences.value.askedPermissionsOnce
        val spec = permissionSpec(permission)
        if (!forceShowRationale && askedBefore) {
            // Respect user's previous denial — do not repeatedly nag with OS popup; show concise settings hint
            _events.tryEmit(UiEvent.ShowMessage(spec.settingsSteps))
            return
        }
        _permissionPrompt.value = spec.copy(isDeniedGuidance = false)
    }

    fun confirmPermissionPromptAllow() {
        val prompt = _permissionPrompt.value ?: return
        _permissionPrompt.value = null
        _events.tryEmit(UiEvent.RequestSinglePermission(prompt.permission))
    }

    fun dismissPermissionPrompt() {
        val fallbackCall = pendingDirectCallAfterPermission
        pendingDirectCallAfterPermission = null
        pendingContactQueryAfterPermission = null
        _permissionPrompt.value = null
        if (fallbackCall != null) {
            val dialOutcome = callController.openDialerWithNumber(
                rawNumber = fallbackCall.phoneNumber,
                phoneAccountHandle = fallbackCall.selectedSim?.phoneAccountHandle
            )
            _events.tryEmit(UiEvent.ShowMessage(dialOutcome.message))
        }
    }

    fun openAppSettingsFromPrompt() {
        _permissionPrompt.value = null
        if (!callController.openAppPermissionSettings()) {
            _events.tryEmit(UiEvent.ShowMessage("Open Android Settings → Apps → SHRI AI → Permissions."))
        }
    }

    fun onSinglePermissionResult(permission: String, granted: Boolean) {
        viewModelScope.launch {
            prefsRepo.recordPermissionResult(permission, granted)
        }
        refreshPermissionsAndStatus()
        if (granted) {
            // Immediately resume the exact call or contact search the user asked for!
            val queuedSearch = pendingContactQueryAfterPermission
            pendingContactQueryAfterPermission = null
            if (permission == android.Manifest.permission.READ_CONTACTS && queuedSearch != null) {
                val (name, simSlot) = queuedSearch
                val reply = resolveAndQueueContactCall(name, simSlot)
                _events.tryEmit(UiEvent.ShowMessage(reply))
                speakIfAllowed(reply, preferences.value, continueAfter = _pendingPhoneCall.value != null, forceListenAfter = _pendingPhoneCall.value != null)
                return
            }
            val queuedCall = pendingDirectCallAfterPermission
            pendingDirectCallAfterPermission = null
            if (permission == android.Manifest.permission.CALL_PHONE && queuedCall != null) {
                val outcome = callController.placeCall(
                    rawNumber = queuedCall.phoneNumber,
                    simOption = queuedCall.selectedSim,
                    useDirectCall = true
                )
                _events.tryEmit(UiEvent.ShowMessage(outcome.message))
                return
            }
            _events.tryEmit(UiEvent.ShowMessage("Permission granted and saved."))
        } else {
            val spec = permissionSpec(permission)
            _permissionPrompt.value = spec.copy(
                title = "${spec.title} Denied",
                explanation = "Without this permission, SHRI AI respects Android security and will not bypass it.",
                isDeniedGuidance = true
            )
        }
    }

    fun openAccessibilitySettings() {
        deviceController.openAccessibilitySettings()
    }

    fun openNotificationListenerSettings() {
        deviceController.openNotificationListenerSettings()
    }

    fun openBatteryOptimizationSettings() {
        if (!deviceController.openBatteryOptimizationSettings()) {
            _events.tryEmit(UiEvent.ShowMessage("Could not open battery settings on this device."))
        }
    }

    fun requestDeviceAdminActivation() {
        _events.tryEmit(UiEvent.RequestDeviceAdmin(deviceController.createDeviceAdminIntent()))
    }

    fun refreshDeviceAdminStatus() {
        _isDeviceAdminActive.value = deviceController.isDeviceAdminActive()
        refreshPermissionsAndStatus()
    }

    fun refreshPermissionsAndStatus() {
        val mic = androidx.core.content.ContextCompat.checkSelfPermission(
            appContext, android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val snapshot = PermissionSnapshot(
            microphoneGranted = mic,
            notificationsGranted = ReminderScheduler.hasNotificationPermission(appContext),
            contactsGranted = callController.hasReadContactsPermission(),
            callLogGranted = callController.hasReadCallLogPermission(),
            phoneStateGranted = callController.hasPhoneStatePermission(),
            callPhoneGranted = callController.hasCallPhonePermission(),
            answerCallsGranted = callController.hasAnswerCallsPermission(),
            isDefaultDialer = callController.isDefaultDialer(),
            accessibilityEnabled = ShriAccessibilityService.isEnabledInSettings(appContext),
            notificationListenerEnabled = ShriNotificationListenerService.isAccessGranted(appContext),
            deviceAdminActive = deviceController.isDeviceAdminActive(),
            overlayGranted = OfflineWakeWordEngine.canDrawOverlays(appContext)
        )
        // Keep DataStore remembered permission set synced with real OS grant state
        val grantedSet = buildSet {
            if (snapshot.contactsGranted) add(android.Manifest.permission.READ_CONTACTS)
            if (snapshot.callPhoneGranted) add(android.Manifest.permission.CALL_PHONE)
            if (snapshot.phoneStateGranted) add(android.Manifest.permission.READ_PHONE_STATE)
        }
        viewModelScope.launch { prefsRepo.syncGrantedPermissions(grantedSet) }

        _isDeviceAdminActive.value = snapshot.deviceAdminActive
        _controlState.value = _controlState.value.copy(
            isEffectiveOnline = isOnline.value && !preferences.value.offlineModeOnly,
            isOfflineModeForced = preferences.value.offlineModeOnly,
            isDeviceLocked = deviceController.isKeyguardLocked(),
            isTorchOn = deviceController.isTorchEnabled(),
            isDarkTheme = preferences.value.isDarkTheme,
            isSpeakerOn = callController.isSpeakerphoneOn(),
            isCallMicMuted = callController.isCallMicrophoneMuted(),
            simStatus = callController.getSimNetworkStatus(),
            systemControls = deviceController.readSystemControlSnapshot(),
            permissions = snapshot
        )
    }

    private fun buildPendingPhoneCall(
        matches: List<ContactMatch>,
        requestedSimSlot: Int?
    ): PendingPhoneCall {
        val simStatus = callController.getSimNetworkStatus()
        val simOptions = simStatus.simAccounts
        val defaultSimIdx = if (requestedSimSlot != null) {
            simOptions.indexOfFirst { it.slotNumber == requestedSimSlot }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }
        val warning = if (!simStatus.canPlaceSimCall) simStatus.statusMessage else null
        return PendingPhoneCall(
            matches = matches,
            selectedMatchIndex = 0,
            simOptions = simOptions,
            selectedSimIndex = defaultSimIdx,
            simWarning = warning,
            hasCallPhonePermission = callController.hasCallPhonePermission()
        )
    }

    private fun resolveAndQueueContactCall(nameQuery: String, simSlot: Int? = null): String {
        val lang = preferences.value.language
        // Request READ_PHONE_STATE ONLY when the user explicitly requests dual-SIM selection
        if (simSlot != null && !callController.hasPhoneStatePermission()) {
            requestSinglePermissionWithRationale(android.Manifest.permission.READ_PHONE_STATE, forceShowRationale = false)
        }
        return when (val res = callController.findContactsByName(nameQuery)) {
            is CallLookupResult.Found -> {
                val pending = buildPendingPhoneCall(res.allMatches, simSlot)
                val warnNote = pending.simWarning?.let { " Note: $it" }.orEmpty()
                if (res.allMatches.size > 1) {
                    _pendingPhoneCall.value = pending
                    val numberedList = res.allMatches.take(4).mapIndexed { i, m ->
                        "${i + 1}. ${m.labelWithType}"
                    }.joinToString(", ")
                    when (lang) {
                        AppLanguage.HINDI -> "\"$nameQuery\" के ${res.allMatches.size} संपर्क मिले: $numberedList। किसे कॉल करूँ? नंबर बोलें या टैप करें।$warnNote"
                        AppLanguage.HINGLISH -> "\"$nameQuery\" ke ${res.allMatches.size} contacts mile: $numberedList. Kise call karun? Number bolein ya tap karein.$warnNote"
                        AppLanguage.ENGLISH -> "I found ${res.allMatches.size} contacts for \"$nameQuery\": $numberedList. Which one should I call? Say the number or tap it.$warnNote"
                    }
                } else if (
                    preferences.value.skipCallConfirmation &&
                    callController.hasCallPhonePermission() &&
                    !callController.isEmergencyNumber(res.match.phoneNumber) &&
                    pending.simWarning == null
                ) {
                    // User explicitly opted into skipping repeated confirmation for unambiguous single-match calls
                    executeConfirmedOutgoingCall(pending, useDirectCall = true)
                } else {
                    _pendingPhoneCall.value = pending
                    val name = res.match.displayName
                    when (lang) {
                        AppLanguage.HINDI -> "क्या मैं $name (${res.match.phoneNumber}) को कॉल करूँ? हाँ बोलिए।$warnNote"
                        AppLanguage.HINGLISH -> "Kya main $name (${res.match.phoneNumber}) ko call karun? Haan boliye.$warnNote"
                        AppLanguage.ENGLISH -> "Should I call $name (${res.match.phoneNumber})? Say Yes to place the call.$warnNote"
                    }
                }
            }
            is CallLookupResult.BlockedEmergency ->
                "Emergency number ${res.number} cannot be automated. Please dial it manually."
            is CallLookupResult.MissingPermission -> {
                pendingContactQueryAfterPermission = nameQuery to simSlot
                requestSinglePermissionWithRationale(
                    permission = android.Manifest.permission.READ_CONTACTS,
                    forceShowRationale = false
                )
                if (android.Manifest.permission.READ_CONTACTS in preferences.value.askedPermissionsOnce) {
                    "Contacts permission is disabled. Enable it in Android Settings → Apps → SHRI AI → Permissions → Contacts."
                } else {
                    "Contacts permission is needed to search saved contacts offline. Please tap Continue to allow it."
                }
            }
            is CallLookupResult.NotFound ->
                "Could not find a saved contact matching \"$nameQuery\". Please check the name and try again."
        }
    }

    private fun resolveAndQueueRedial(): String {
        return when (val res = callController.getLastCallMatch()) {
            is CallLookupResult.Found -> {
                val pending = buildPendingPhoneCall(res.allMatches, requestedSimSlot = null)
                _pendingPhoneCall.value = pending
                val warnNote = pending.simWarning?.let { " Note: $it" }.orEmpty()
                "Ready to redial ${res.match.displayName} (${res.match.phoneNumber}). Please confirm.$warnNote"
            }
            is CallLookupResult.BlockedEmergency ->
                "Cannot automate emergency number ${res.number}."
            is CallLookupResult.MissingPermission -> {
                requestPhonePermissions()
                "Call Log permission is required to redial your last called number."
            }
            is CallLookupResult.NotFound ->
                "No recent outgoing calls found to redial."
        }
    }

    private fun handleShowRecentCalls(): String {
        if (!callController.hasReadCallLogPermission()) {
            requestPhonePermissions()
            return "Call Log permission is required to view recent calls."
        }
        val entries = callController.getRecentCalls(limit = 10)
        return if (entries.isEmpty()) {
            "No recent calls found in your call log."
        } else {
            _controlState.value = _controlState.value.copy(
                recentCalls = entries,
                showRecentCallsDialog = true
            )
            "Showing your ${entries.size} most recent calls."
        }
    }

    fun toggleMuted() {
        val nextMuted = !preferences.value.isMuted
        viewModelScope.launch {
            prefsRepo.setMuted(nextMuted)
            if (nextMuted) voiceManager.stopSpeaking()
        }
    }

    fun testVoice() {
        val sample = when (preferences.value.language) {
            AppLanguage.HINDI -> "नमस्ते, मैं श्री एआई हूँ। सभी सिस्टम ऑनलाइन हैं।"
            AppLanguage.HINGLISH -> "Hello! Main SHRI AI hoon, aapka personal AI assistant. Sab systems online hain."
            AppLanguage.ENGLISH -> "Hello. I am SHRI AI, your personal assistant. All systems are online."
        }
        voiceManager.speak(sample)
    }

    fun launchSafeUrl(url: String) {
        try {
            val parsed = Uri.parse(url)
            val scheme = parsed.scheme?.lowercase(Locale.ROOT)
            if (scheme != "https" && scheme != "http") {
                _events.tryEmit(UiEvent.ShowMessage("Unsupported link scheme"))
                return
            }
            val intent = Intent(Intent.ACTION_VIEW, parsed).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open URL: $url", e)
            _events.tryEmit(UiEvent.ShowMessage("Could not open browser for this link"))
        }
    }

    override fun onCleared() {
        super.onCleared()
        networkMonitor.unregister()
        voiceManager.release()
    }
}
