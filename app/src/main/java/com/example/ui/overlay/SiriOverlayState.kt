package com.example.ui.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class SiriPopupPhase(val label: String) {
    HIDDEN("IDLE"),
    WAKING("ACTIVATING..."),
    LISTENING("LISTENING..."),
    THINKING("THINKING..."),
    SPEAKING("SPEAKING"),
    ERROR("ERROR")
}

data class SiriOverlayState(
    val isVisible: Boolean = false,
    val wakeWordLabel: String = "Hey Shri",
    val phase: SiriPopupPhase = SiriPopupPhase.HIDDEN,
    val userTranscript: String = "",
    val assistantReply: String = "",
    val rmsLevel: Float = 0f,
    val isOfflineReply: Boolean = false,
    val isLockScreenMode: Boolean = false,
    val errorText: String? = null
)

/**
 * Shared real-time UI state for the floating Siri-style overlay popup and the
 * lock-screen SiriPopupActivity.
 */
object SiriOverlayBus {
    private val _state = MutableStateFlow(SiriOverlayState())
    val state: StateFlow<SiriOverlayState> = _state.asStateFlow()

    fun showWake(wakeWordLabel: String, lockScreen: Boolean = false) {
        _state.value = SiriOverlayState(
            isVisible = true,
            wakeWordLabel = wakeWordLabel,
            phase = SiriPopupPhase.WAKING,
            userTranscript = "",
            assistantReply = "",
            rmsLevel = 0.25f,
            isLockScreenMode = lockScreen,
            errorText = null
        )
    }

    fun updatePhase(phase: SiriPopupPhase, errorText: String? = null) {
        _state.update {
            it.copy(
                phase = phase,
                errorText = errorText,
                rmsLevel = if (phase == SiriPopupPhase.LISTENING) it.rmsLevel else 0f
            )
        }
    }

    fun updateTranscript(text: String) {
        _state.update { it.copy(userTranscript = text) }
    }

    fun updateRms(rms: Float) {
        _state.update { it.copy(rmsLevel = rms.coerceIn(0f, 1f)) }
    }

    fun updateReply(text: String, offline: Boolean = false) {
        _state.update {
            it.copy(
                assistantReply = text,
                isOfflineReply = offline,
                errorText = null
            )
        }
    }

    fun dismiss() {
        _state.value = SiriOverlayState(isVisible = false, phase = SiriPopupPhase.HIDDEN)
    }
}
