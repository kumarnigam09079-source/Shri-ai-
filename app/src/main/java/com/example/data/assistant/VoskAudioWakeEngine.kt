package com.example.data.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "VoskAudioWakeEngine"
private const val SAMPLE_RATE = 16_000
private const val CHUNK_SAMPLES = 2_048 // ~128 ms PCM frame
private const val MIN_PARTIAL_SNR_DB = 3.5f

/**
 * Pure Kotlin helper for Vosk keyword grammar JSON & word-level confidence parsing (unit-testable).
 */
object VoskResultParser {
    data class ParsedResult(val text: String, val confidence: Double?)

    fun buildWakeGrammarJson(modelId: String): String {
        val phrases = if (modelId.lowercase(Locale.ROOT).contains("hi")) {
            DualWakeWordMatcher.heyShriHindiGrammarPhrases +
                DualWakeWordMatcher.heySiriHindiGrammarPhrases +
                DualWakeWordMatcher.heyShiriHindiGrammarPhrases +
                DualWakeWordMatcher.heyBroHindiGrammarPhrases +
                DualWakeWordMatcher.okBroHindiGrammarPhrases
        } else {
            DualWakeWordMatcher.heyShriEnglishGrammarPhrases +
                DualWakeWordMatcher.heySiriEnglishGrammarPhrases +
                DualWakeWordMatcher.heyShiriEnglishGrammarPhrases +
                DualWakeWordMatcher.heyBroEnglishGrammarPhrases +
                DualWakeWordMatcher.okBroEnglishGrammarPhrases
        }
        val array = JSONArray()
        phrases.distinct().forEach { array.put(it) }
        array.put("[unk]")
        return array.toString()
    }

    fun parseFinalResult(json: String?): ParsedResult {
        if (json.isNullOrBlank()) return ParsedResult("", null)
        return try {
            val obj = JSONObject(json)
            val rawText = obj.optString("text", "")
                .replace("[unk]", " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val words = obj.optJSONArray("result")
            var sum = 0.0
            var count = 0
            if (words != null) {
                for (i in 0 until words.length()) {
                    val w = words.optJSONObject(i) ?: continue
                    val wordText = w.optString("word", "").trim()
                    if (wordText.isBlank() || wordText == "[unk]") continue
                    if (w.has("conf")) {
                        sum += w.optDouble("conf", 0.0)
                        count += 1
                    }
                }
            }
            val avgConf = if (count > 0) sum / count else null
            ParsedResult(rawText, avgConf)
        } catch (_: Exception) {
            ParsedResult("", null)
        }
    }

    fun extractPartialText(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return try {
            JSONObject(json).optString("partial", "")
                .replace("[unk]", " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        } catch (_: Exception) {
            ""
        }
    }
}

data class VoskAudioTelemetry(
    val rmsNormalized: Float,
    val dbFs: Float,
    val noiseFloorDb: Float,
    val snrDb: Float,
    val isSpeech: Boolean,
    val hasSignal: Boolean,
    val isClientSilenced: Boolean,
    val audioSourceLabel: String,
    val audioEffectsLabel: String,
    val framesProcessed: Long
)

/**
 * Silent, always-on, continuous 16 kHz PCM wake word engine powered by Android AudioRecord + Vosk.
 * - Acquires exclusive ownership via [MicrophoneArbitrator] so two mic sessions never overlap.
 * - Attaches hardware NoiseSuppressor, AcousticEchoCanceler, and AutomaticGainControl when available.
 * - Uses [AdaptiveNoiseGate] to handle both quiet and noisy rooms (YouTube/Instagram/traffic).
 * - Throttles partial-result JSON decoding during sustained silence to save CPU & battery.
 * - Monitors Android 10+ `isClientSilenced` to report honestly when Android mutes background mic capture.
 * - Plays zero beeps or chimes.
 */
class VoskAudioWakeEngine(
    private val context: Context,
    private val onWakeDetected: (WakeWordDetection) -> Unit,
    private val onAudioTelemetry: (VoskAudioTelemetry) -> Unit,
    private val onEngineStateChanged: (WakeEngineState, String) -> Unit,
    private val onError: (code: Int, message: String) -> Unit
) {
    private val isRunning = AtomicBoolean(false)
    private val noiseGate = AdaptiveNoiseGate()
    private val farFieldGain = FarFieldPcmGain()
    private var workerThread: Thread? = null
    private var cachedModel: Model? = null
    private var cachedModelPath: String? = null

    fun isActive(): Boolean = isRunning.get()

    @SuppressLint("MissingPermission")
    fun start(modelPath: String, modelId: String): Boolean {
        if (!OfflineWakeWordEngine.hasMicPermission(context)) {
            onError(-1, "RECORD_AUDIO permission not granted")
            return false
        }
        val modelDir = File(modelPath)
        if (!VoskModelManager.isValidVoskModelDir(modelDir)) {
            onError(-2, "Invalid Vosk model directory: $modelPath")
            return false
        }
        if (isRunning.get()) {
            return true
        }
        if (!MicrophoneArbitrator.tryAcquire(MicOwner.WAKE_SERVICE)) {
            onEngineStateChanged(
                WakeEngineState.INTERRUPTED,
                "Mic busy (${MicrophoneArbitrator.currentOwner().label})"
            )
            return false
        }
        if (isRunning.getAndSet(true)) {
            return true
        }

        workerThread = Thread({
            // URGENT_AUDIO keeps PCM capture responsive in background & screen-off without dropping frames
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            runAudioLoop(modelPath, modelId)
        }, "ShriVoskWakeThread").apply {
            isDaemon = true
            start()
        }
        return true
    }

    fun stop() {
        isRunning.set(false)
        val t = workerThread
        workerThread = null
        if (t != null && t !== Thread.currentThread()) {
            try {
                t.join(1_000L)
            } catch (_: InterruptedException) {
            }
        }
        MicrophoneArbitrator.release(MicOwner.WAKE_SERVICE)
    }

    fun releaseModel() {
        stop()
        try {
            cachedModel?.close()
        } catch (_: Exception) {
        } finally {
            cachedModel = null
            cachedModelPath = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun runAudioLoop(modelPath: String, modelId: String) {
        var audioRecord: AudioRecord? = null
        var recognizer: Recognizer? = null
        var noiseSuppressor: NoiseSuppressor? = null
        var echoCanceler: AcousticEchoCanceler? = null
        var gainControl: AutomaticGainControl? = null
        var recordingCallback: AudioManager.AudioRecordingCallback? = null
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val clientSilencedFlag = AtomicBoolean(false)

        try {
            noiseGate.reset()
            farFieldGain.reset()
            onEngineStateChanged(WakeEngineState.LOADING_MODEL, "Loading Vosk model ($modelId)...")
            val model = synchronized(this) {
                if (cachedModel != null && cachedModelPath == modelPath) {
                    cachedModel!!
                } else {
                    cachedModel?.close()
                    Model(modelPath).also {
                        cachedModel = it
                        cachedModelPath = modelPath
                    }
                }
            }

            if (!isRunning.get()) return

            // Use constrained wake-word grammar JSON with [unk] to drastically reduce TV/YouTube/music false wakes
            // and cut CPU use. Safely fall back to open vocabulary if a downloaded model rejects any phrase.
            val grammarJson = VoskResultParser.buildWakeGrammarJson(modelId)
            var activeModeTag = "grammar"
            recognizer = try {
                Recognizer(model, SAMPLE_RATE.toFloat(), grammarJson).apply {
                    setMaxAlternatives(0)
                    setWords(true)
                }
            } catch (grammarErr: Throwable) {
                Log.w(TAG, "Grammar mode unavailable for $modelId, falling back to open recognizer", grammarErr)
                activeModeTag = "open"
                Recognizer(model, SAMPLE_RATE.toFloat()).apply {
                    setMaxAlternatives(0)
                    setWords(true)
                }
            }

            val minBufBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBufBytes <= 0) {
                onError(-3, "Device reported unsupported 16 kHz PCM AudioRecord buffer ($minBufBytes)")
                isRunning.set(false)
                return
            }
            val bufferBytes = maxOf(minBufBytes * 3, CHUNK_SAMPLES * 2 * 4)

            // Prefer AudioSource.MIC over VOICE_RECOGNITION so OEMs do not apply near-field attenuation
            // when SHRI AI runs in the background — yields consistent far-field sensitivity!
            val candidateSources = listOf(
                MediaRecorder.AudioSource.MIC to "MIC",
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION"
            )
            var activeSourceLabel = "None"
            for ((source, label) in candidateSources) {
                val candidate = try {
                    AudioRecord(
                        source,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferBytes
                    )
                } catch (_: Exception) {
                    null
                }
                if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                    audioRecord = candidate
                    activeSourceLabel = label
                    break
                } else {
                    candidate?.release()
                }
            }

            val recorder = audioRecord
            if (recorder == null) {
                onError(-4, "Failed to initialize AudioRecord (mic may be held by another app)")
                isRunning.set(false)
                return
            }

            // Attach hardware audio preprocessing effects thoughtfully for far-field pickup:
            // - AGC always enabled to boost distant speakers consistently in foreground & background.
            // - NS enabled gently for fans/traffic.
            // - AEC only when media audio is actively playing (idle AEC can squash soft distant speech!).
            val fxLabels = mutableListOf("FarField")
            val sessionId = recorder.audioSessionId
            if (AutomaticGainControl.isAvailable()) {
                runCatching {
                    AutomaticGainControl.create(sessionId)?.apply {
                        enabled = true
                        gainControl = this
                        fxLabels.add("AGC")
                    }
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                runCatching {
                    NoiseSuppressor.create(sessionId)?.apply {
                        enabled = true
                        noiseSuppressor = this
                        fxLabels.add("NS")
                    }
                }
            }
            if (audioManager?.isMusicActive == true && AcousticEchoCanceler.isAvailable()) {
                runCatching {
                    AcousticEchoCanceler.create(sessionId)?.apply {
                        enabled = true
                        echoCanceler = this
                        fxLabels.add("AEC")
                    }
                }
            }
            val fxSummary = fxLabels.joinToString("+")

            // Detect Android 10+ silent muting when another app or call grabs microphone focus
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && audioManager != null) {
                recordingCallback = object : AudioManager.AudioRecordingCallback() {
                    override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                        val mine = configs?.firstOrNull { it.clientAudioSessionId == sessionId }
                        clientSilencedFlag.set(mine?.isClientSilenced == true)
                    }
                }
                try {
                    audioManager.registerAudioRecordingCallback(recordingCallback, null)
                } catch (_: Exception) {
                }
            }

            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                onError(-5, "AudioRecord did not enter RECORDING state")
                isRunning.set(false)
                return
            }

            Log.i(TAG, "Silent Vosk PCM wake engine running (model=$modelId, mode=$activeModeTag, source=$activeSourceLabel, fx=$fxSummary)")
            onEngineStateChanged(
                WakeEngineState.LISTENING_VOSK,
                "Silent Vosk ($modelId · $activeModeTag · $activeSourceLabel · $fxSummary)"
            )

            val pcmBuffer = ShortArray(CHUNK_SAMPLES)
            var framesProcessed = 0L
            var lastPartialCheckMs = 0L
            var wasSilenced = false

            while (isRunning.get()) {
                val readCount = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                if (readCount < 0) {
                    onError(readCount, "AudioRecord read error ($readCount)")
                    break
                }
                if (readCount == 0) {
                    try {
                        Thread.sleep(20L)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }

                framesProcessed += 1
                val metrics = AudioPcmMetrics.compute(pcmBuffer, readCount, noiseGate = noiseGate)
                val silenced = clientSilencedFlag.get()
                if (silenced != wasSilenced) {
                    wasSilenced = silenced
                    if (silenced) {
                        onEngineStateChanged(
                            WakeEngineState.INTERRUPTED,
                            "Android silenced mic (call or another app is recording)"
                        )
                    } else {
                        onEngineStateChanged(
                            WakeEngineState.LISTENING_VOSK,
                            "Silent Vosk ($modelId · $activeSourceLabel · $fxSummary)"
                        )
                    }
                }

                // Apply adaptive far-field gain makeup AFTER measuring true raw room noise floor
                val appliedGain = if (!silenced) {
                    farFieldGain.processInPlace(
                        samples = pcmBuffer,
                        count = readCount,
                        frameDbFs = metrics.dbFs,
                        noiseFloorDb = metrics.noiseFloorDb
                    )
                } else 1.0f

                onAudioTelemetry(
                    VoskAudioTelemetry(
                        rmsNormalized = metrics.rmsNormalized,
                        dbFs = metrics.dbFs,
                        noiseFloorDb = metrics.noiseFloorDb,
                        snrDb = metrics.snrDb,
                        isSpeech = metrics.isSpeechEnergy && !silenced,
                        hasSignal = metrics.hasNonZeroSignal && !silenced,
                        isClientSilenced = silenced,
                        audioSourceLabel = activeSourceLabel,
                        audioEffectsLabel = "$fxSummary x${String.format(Locale.US, "%.1f", appliedGain)}",
                        framesProcessed = framesProcessed
                    )
                )

                // Avoid burning CPU decoding zeros when Android muted the client
                if (silenced) {
                    try {
                        Thread.sleep(150L)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }

                val acceptedFinal = recognizer.acceptWaveForm(pcmBuffer, readCount)
                val now = System.currentTimeMillis()
                if (acceptedFinal) {
                    val parsed = VoskResultParser.parseFinalResult(recognizer.result)
                    if (parsed.text.isNotBlank()) {
                        val hit = DualWakeWordMatcher.detect(
                            rawTranscript = parsed.text,
                            sourceEngine = "vosk:$modelId:$activeModeTag",
                            nowMs = now,
                            confidence = parsed.confidence
                        )
                        if (hit != null && DualWakeWordMatcher.shouldAcceptTrigger(hit)) {
                            onWakeDetected(hit)
                            isRunning.set(false)
                            break
                        }
                    }
                } else {
                    // Battery & anti-false-activation: only check partials when clear speech rises above room noise floor
                    val hasClearSpeech = metrics.isSpeechEnergy || metrics.snrDb >= MIN_PARTIAL_SNR_DB
                    val checkInterval = if (noiseGate.isSustainedSilence(10)) 500L else 150L
                    if (hasClearSpeech && now - lastPartialCheckMs >= checkInterval) {
                        lastPartialCheckMs = now
                        val partialText = VoskResultParser.extractPartialText(recognizer.partialResult)
                        if (partialText.isNotBlank()) {
                            val hit = DualWakeWordMatcher.detect(
                                rawTranscript = partialText,
                                sourceEngine = "vosk:$modelId:$activeModeTag-partial",
                                nowMs = now
                            )
                            if (hit != null && DualWakeWordMatcher.shouldAcceptTrigger(hit)) {
                                try {
                                    recognizer.reset()
                                } catch (_: Exception) {
                                }
                                onWakeDetected(hit)
                                isRunning.set(false)
                                break
                            }
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Vosk wake engine error", t)
            onError(-99, t.localizedMessage ?: "Vosk native engine error (${t.javaClass.simpleName})")
        } finally {
            isRunning.set(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && audioManager != null && recordingCallback != null) {
                runCatching { audioManager.unregisterAudioRecordingCallback(recordingCallback) }
            }
            runCatching { noiseSuppressor?.release() }
            runCatching { echoCanceler?.release() }
            runCatching { gainControl?.release() }
            runCatching { audioRecord?.stop() }
            runCatching { audioRecord?.release() }
            runCatching { recognizer?.close() }
            MicrophoneArbitrator.release(MicOwner.WAKE_SERVICE)
        }
    }
}
