package com.example.data.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.core.content.ContextCompat
import org.json.JSONObject

private const val TAG = "WebViewVoiceBridge"

/**
 * Provides full Android WebView compatibility for microphone capture and SpeechRecognition.
 *
 * 1. Handles WebChromeClient.onPermissionRequest(RESOURCE_AUDIO_CAPTURE) securely by verifying
 *    Android's runtime RECORD_AUDIO permission first.
 * 2. Exposes window.ShriVoiceBridge backed by Android's native SpeechRecognizer.
 * 3. Injects a standards-compatible SpeechRecognition / webkitSpeechRecognition polyfill
 *    whenever the WebView lacks Web Speech API support.
 */
class ShriWebChromeClient(
    private val context: Context,
    private val onRequestRecordAudioPermission: (onResult: (Boolean) -> Unit) -> Unit
) : WebChromeClient() {

    override fun onPermissionRequest(request: PermissionRequest) {
        val wantsAudio = request.resources.any { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }
        if (!wantsAudio) {
            request.deny()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
        } else {
            onRequestRecordAudioPermission { userGranted ->
                if (userGranted) {
                    request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                } else {
                    request.deny()
                }
            }
        }
    }
}

class ShriWebViewVoiceBridge(
    context: Context,
    private val webView: WebView,
    private val onRequestRecordAudioPermission: (onResult: (Boolean) -> Unit) -> Unit,
    private val onTranscriptReady: ((String) -> Unit)? = null
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isListeningNow = false

    companion object {
        const val JS_INTERFACE_NAME = "ShriVoiceBridge"

        /**
         * Injects a native-backed window.SpeechRecognition / webkitSpeechRecognition polyfill
         * when Web Speech API is missing inside Android WebView.
         */
        val WEB_SPEECH_POLYFILL_JS: String = """
            (function() {
              if (!window.$JS_INTERFACE_NAME) return;
              if (window.__shriVoicePolyfillInstalled) return;
              window.__shriVoicePolyfillInstalled = true;

              var activeInstance = null;
              window.__shriOnNativeVoiceEvent = function(jsonStr) {
                if (!activeInstance) return;
                try {
                  var ev = JSON.parse(jsonStr);
                  if (ev.type === 'start' && typeof activeInstance.onstart === 'function') {
                    activeInstance.onstart({});
                  } else if (ev.type === 'result' && typeof activeInstance.onresult === 'function') {
                    var item = { 0: { transcript: ev.transcript || '', confidence: ev.isFinal ? 0.95 : 0.7 }, isFinal: !!ev.isFinal, length: 1 };
                    activeInstance.onresult({ resultIndex: 0, results: [item] });
                  } else if (ev.type === 'error' && typeof activeInstance.onerror === 'function') {
                    activeInstance.onerror({ error: ev.error || 'audio-capture', message: ev.message || '' });
                  } else if (ev.type === 'end' && typeof activeInstance.onend === 'function') {
                    var done = activeInstance;
                    activeInstance = null;
                    done.onend({});
                  }
                } catch (e) {}
              };

              if (!window.SpeechRecognition && !window.webkitSpeechRecognition) {
                function NativeSpeechRecognition() {
                  this.lang = 'en-IN';
                  this.continuous = false;
                  this.interimResults = true;
                  this.onstart = null;
                  this.onresult = null;
                  this.onerror = null;
                  this.onend = null;
                }
                NativeSpeechRecognition.prototype.start = function() {
                  activeInstance = this;
                  window.$JS_INTERFACE_NAME.startListening(this.lang || 'en-IN');
                };
                NativeSpeechRecognition.prototype.stop = function() {
                  window.$JS_INTERFACE_NAME.stopListening();
                };
                NativeSpeechRecognition.prototype.abort = function() {
                  window.$JS_INTERFACE_NAME.cancelListening();
                };
                window.SpeechRecognition = NativeSpeechRecognition;
                window.webkitSpeechRecognition = NativeSpeechRecognition;
              }
            })();
        """.trimIndent()

        @SuppressLint("SetJavaScriptEnabled")
        fun attachTo(
            webView: WebView,
            context: Context,
            onRequestRecordAudioPermission: (onResult: (Boolean) -> Unit) -> Unit,
            onTranscriptReady: ((String) -> Unit)? = null
        ): ShriWebViewVoiceBridge {
            val bridge = ShriWebViewVoiceBridge(
                context = context,
                webView = webView,
                onRequestRecordAudioPermission = onRequestRecordAudioPermission,
                onTranscriptReady = onTranscriptReady
            )
            webView.settings.javaScriptEnabled = true
            webView.settings.mediaPlaybackRequiresUserGesture = false
            webView.webChromeClient = ShriWebChromeClient(context, onRequestRecordAudioPermission)
            webView.addJavascriptInterface(bridge, JS_INTERFACE_NAME)
            return bridge
        }
    }

    fun injectPolyfill() {
        mainHandler.post {
            try {
                webView.evaluateJavascript(WEB_SPEECH_POLYFILL_JS, null)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to inject SpeechRecognition polyfill", e)
            }
        }
    }

    @JavascriptInterface
    fun isNativeSpeechAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    @JavascriptInterface
    fun isOnDeviceWakeAvailable(): Boolean =
        OfflineWakeWordEngine.inspect(appContext).isOnDeviceEngineAvailable

    @JavascriptInterface
    fun getWakeEngineStatus(): String {
        val status = OfflineWakeWordEngine.inspect(appContext)
        return JSONObject().apply {
            put("isRunning", HeyShriWakeService.isRunning.value)
            put("isOnDeviceAvailable", status.isOnDeviceEngineAvailable)
            put("isVoskModelInstalled", status.isVoskModelInstalled)
            put("engineMode", status.engineModeLabel)
            put("setupHint", status.setupHint ?: "")
            put("lastDetected", status.lastDetectedLabel ?: "")
        }.toString()
    }

    @JavascriptInterface
    fun getWakeDiagnosticsJson(): String {
        val diag = HeyShriWakeService.diagnostics.value
        return JSONObject().apply {
            put("micPermissionGranted", diag.micPermissionGranted)
            put("micStatus", diag.micStatusLabel)
            put("engineMode", diag.engineMode.label)
            put("engineState", diag.engineState.label)
            put("isAudioFlowing", diag.isAudioFlowing)
            put("audioRms", diag.audioRmsNormalized.toDouble())
            put("audioDbFs", diag.audioDbFs.toDouble())
            put("isSpeechDetected", diag.isSpeechDetected)
            put("audioSource", diag.audioSourceLabel)
            put("framesProcessed", diag.framesProcessed)
            put("restartCount", diag.restartCount)
            put("lastDetectedWakeWord", diag.lastDetectedWakeWord ?: "")
            put("lastDetectedTranscript", diag.lastDetectedTranscript ?: "")
            put("totalWakeDetections", diag.totalWakeDetections)
            put("lastErrorCode", diag.lastErrorCode ?: JSONObject.NULL)
            put("lastErrorMessage", diag.lastErrorMessage ?: "")
            put("consecutiveErrors", diag.consecutiveErrors)
            put("activeLocaleTag", diag.activeLocaleTag)
            put("activeVoskModelId", diag.activeVoskModelId ?: "")
            put("overlayPermissionGranted", diag.overlayPermissionGranted)
            put("micOwner", diag.micOwnerLabel)
            put("noiseFloorDb", diag.noiseFloorDb.toDouble())
            put("snrDb", diag.snrDb.toDouble())
            put("audioEffects", diag.audioEffectsLabel)
            put("isClientSilenced", diag.isClientSilenced)
            put("androidRestrictionNotice", diag.androidRestrictionNotice ?: "")
        }.toString()
    }

    @JavascriptInterface
    fun setWakeWordEnabled(enabled: Boolean, languageTag: String) {
        mainHandler.post {
            if (enabled) {
                HeyShriWakeService.start(appContext, languageTag.ifBlank { "en-IN" })
            } else {
                HeyShriWakeService.stop(appContext)
            }
        }
    }

    fun emitWakeWordEvent(detection: WakeWordDetection) {
        val payload = JSONObject().apply {
            put("wakeWord", detection.type.id)
            put("label", detection.type.displayLabel)
            put("reply", detection.type.spokenReply)
            put("trailingCommand", detection.trailingCommand ?: "")
        }.toString()
        val quoted = JSONObject.quote(payload)
        mainHandler.post {
            try {
                webView.evaluateJavascript("window.__shriOnWakeWord && window.__shriOnWakeWord($quoted);", null)
            } catch (_: Exception) {
            }
        }
    }

    @JavascriptInterface
    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @JavascriptInterface
    fun startListening(languageTag: String) {
        mainHandler.post {
            val lang = languageTag.ifBlank { "en-IN" }
            if (!hasMicPermission()) {
                onRequestRecordAudioPermission { granted ->
                    if (granted) {
                        beginNativeListening(lang)
                    } else {
                        emitEvent("error", error = "not-allowed", message = "Microphone permission denied.")
                        emitEvent("end")
                    }
                }
                return@post
            }
            beginNativeListening(lang)
        }
    }

    @JavascriptInterface
    fun stopListening() {
        mainHandler.post {
            try {
                recognizer?.stopListening()
            } catch (_: Exception) {
                emitEvent("end")
            }
        }
    }

    @JavascriptInterface
    fun cancelListening() {
        mainHandler.post {
            cleanupRecognizer()
            isListeningNow = false
            emitEvent("end")
        }
    }

    @JavascriptInterface
    fun getStatus(): String = if (isListeningNow) "listening" else "idle"

    private fun beginNativeListening(languageTag: String) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            emitEvent("error", error = "service-not-allowed", message = "Android SpeechRecognizer unavailable.")
            emitEvent("end")
            return
        }
        HeyShriWakeService.pauseForActiveMic(appContext)
        MicrophoneArbitrator.forceAcquire(MicOwner.WEBVIEW_MIC)
        cleanupRecognizer()
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListeningNow = true
                        emitEvent("start")
                    }

                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            emitEvent("result", transcript = partial, isFinal = false)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        isListeningNow = false
                        val finalText = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (finalText.isNotBlank()) {
                            emitEvent("result", transcript = finalText, isFinal = true)
                            onTranscriptReady?.invoke(finalText)
                        }
                        emitEvent("end")
                        HeyShriWakeService.resumeAfterActiveMic(appContext)
                    }

                    override fun onError(error: Int) {
                        isListeningNow = false
                        val jsCode = when (error) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network"
                            SpeechRecognizer.ERROR_NO_MATCH -> "no-speech"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"
                            else -> "audio-capture"
                        }
                        emitEvent("error", error = jsCode, message = "Speech error code $error")
                        emitEvent("end")
                        HeyShriWakeService.resumeAfterActiveMic(appContext)
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "WebView native SpeechRecognizer failed to start", e)
            isListeningNow = false
            emitEvent("error", error = "audio-capture", message = e.localizedMessage.orEmpty())
            emitEvent("end")
            HeyShriWakeService.resumeAfterActiveMic(appContext)
        }
    }

    private fun emitEvent(
        type: String,
        transcript: String? = null,
        isFinal: Boolean = false,
        error: String? = null,
        message: String? = null
    ) {
        val payload = JSONObject().apply {
            put("type", type)
            if (transcript != null) put("transcript", transcript)
            put("isFinal", isFinal)
            if (error != null) put("error", error)
            if (message != null) put("message", message)
        }.toString()
        val quoted = JSONObject.quote(payload)
        mainHandler.post {
            try {
                webView.evaluateJavascript("window.__shriOnNativeVoiceEvent && window.__shriOnNativeVoiceEvent($quoted);", null)
            } catch (_: Exception) {
            }
        }
    }

    private fun cleanupRecognizer() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            recognizer = null
            MicrophoneArbitrator.release(MicOwner.WEBVIEW_MIC)
        }
    }

    fun release() {
        mainHandler.post {
            cleanupRecognizer()
            isListeningNow = false
        }
    }
}
