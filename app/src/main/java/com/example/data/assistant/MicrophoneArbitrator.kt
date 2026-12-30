package com.example.data.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

enum class MicOwner(val label: String) {
    NONE("None"),
    WAKE_SERVICE("Wake Engine"),
    COMMAND_MIC("Command Recognition"),
    WEBVIEW_MIC("WebView Voice"),
    TTS_OUTPUT("TTS Speaking")
}

/**
 * Guarantees strictly single-owner microphone access across the wake service,
 * active command recognizer, WebView voice bridge, and TTS output so two
 * simultaneous hardware microphone sessions can never conflict.
 */
object MicrophoneArbitrator {
    private val ownerRef = AtomicReference(MicOwner.NONE)
    private val _activeOwner = MutableStateFlow(MicOwner.NONE)
    val activeOwner: StateFlow<MicOwner> = _activeOwner.asStateFlow()

    fun currentOwner(): MicOwner = ownerRef.get()

    /**
     * Attempts to acquire exclusive ownership if free or already owned by [requester].
     */
    fun tryAcquire(requester: MicOwner): Boolean {
        if (requester == MicOwner.NONE) return false
        while (true) {
            val current = ownerRef.get()
            if (current == MicOwner.NONE || current == requester) {
                if (ownerRef.compareAndSet(current, requester)) {
                    _activeOwner.value = requester
                    return true
                }
            } else {
                return false
            }
        }
    }

    /**
     * Preempts lower-priority wake listening when the user explicitly speaks a wake word
     * or taps the microphone button.
     */
    fun forceAcquire(requester: MicOwner): MicOwner {
        val previous = ownerRef.getAndSet(requester)
        _activeOwner.value = requester
        return previous
    }

    /**
     * Releases ownership only if [requester] currently holds it.
     */
    fun release(requester: MicOwner): Boolean {
        if (ownerRef.compareAndSet(requester, MicOwner.NONE)) {
            _activeOwner.value = MicOwner.NONE
            return true
        }
        return false
    }

    fun resetForTest() {
        ownerRef.set(MicOwner.NONE)
        _activeOwner.value = MicOwner.NONE
    }
}
