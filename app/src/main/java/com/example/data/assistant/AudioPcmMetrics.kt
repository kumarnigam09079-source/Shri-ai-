package com.example.data.assistant

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

data class PcmFrameMetrics(
    val rmsNormalized: Float,
    val dbFs: Float,
    val peakAmplitude: Int,
    val hasNonZeroSignal: Boolean,
    val isSpeechEnergy: Boolean,
    val noiseFloorDb: Float = -56f,
    val snrDb: Float = 0f
)

/**
 * Adaptive noise-floor estimator (pure Kotlin) for quiet and noisy environments.
 * Slowly tracks ambient noise (fans, traffic, media) and keeps the speech-detection
 * gate comfortably above the floor without missing natural spoken wake words.
 */
class AdaptiveNoiseGate(
    initialNoiseFloorDb: Double = -58.0,
    private val snrMarginDb: Double = 6.0,
    private val minThresholdDb: Double = -54.0,
    private val maxThresholdDb: Double = -22.0
) {
    private var noiseFloorDb: Double = initialNoiseFloorDb.coerceIn(-75.0, -25.0)
    private var consecutiveQuietFrames: Int = 0
    private var initialized: Boolean = false

    fun currentNoiseFloorDb(): Double = noiseFloorDb

    fun currentThresholdDb(): Double =
        (noiseFloorDb + snrMarginDb).coerceIn(minThresholdDb, maxThresholdDb)

    fun evaluate(dbFs: Double, peakAmplitude: Int): Boolean {
        if (!initialized && dbFs > -89.0) {
            noiseFloorDb = dbFs.coerceIn(-72.0, -28.0)
            initialized = true
        }
        val threshold = currentThresholdDb()
        val isSpeech = dbFs >= threshold && peakAmplitude > 65
        if (!isSpeech && dbFs > -88.0) {
            consecutiveQuietFrames += 1
            // Track quieter levels faster; adapt upward slowly for sustained background noise
            val alpha = if (dbFs < noiseFloorDb) 0.14 else 0.025
            noiseFloorDb = (noiseFloorDb * (1.0 - alpha) + dbFs * alpha).coerceIn(-75.0, -25.0)
        } else if (isSpeech) {
            consecutiveQuietFrames = 0
        }
        return isSpeech
    }

    fun isSustainedSilence(framesThreshold: Int = 12): Boolean =
        consecutiveQuietFrames >= framesThreshold

    fun reset(initialFloorDb: Double = -58.0) {
        noiseFloorDb = initialFloorDb.coerceIn(-75.0, -25.0)
        consecutiveQuietFrames = 0
        initialized = false
    }
}

/**
 * Adaptive far-field software makeup preamp for 16-bit PCM audio.
 * Fixes Android background mic attenuation where distant voices arrive very quietly
 * while preventing loud near-field voices from clipping or boosting pure silence.
 */
class FarFieldPcmGain(
    private val targetSpeechDb: Double = -22.0,
    private val minGain: Float = 1.0f,
    private val maxGain: Float = 4.5f
) {
    private var currentGain: Float = 1.4f

    fun lastGain(): Float = currentGain

    fun reset() {
        currentGain = 1.4f
    }

    fun processInPlace(
        samples: ShortArray,
        count: Int,
        frameDbFs: Float,
        noiseFloorDb: Float
    ): Float {
        val safeCount = count.coerceAtMost(samples.size)
        if (safeCount <= 0) return currentGain

        val snr = frameDbFs - noiseFloorDb
        val desiredGain = when {
            // Do not amplify dead silence or steady low room hiss
            frameDbFs < -60f || snr < 3.0f -> minGain
            // Soft/distant speech: lift smoothly toward targetSpeechDb
            frameDbFs < targetSpeechDb -> {
                val deficitDb = (targetSpeechDb - frameDbFs).coerceIn(0.0, 14.0)
                Math.pow(10.0, deficitDb / 20.0).toFloat().coerceIn(minGain, maxGain)
            }
            else -> minGain
        }

        // Fast downward attack to avoid clipping sudden loud speech; gentle upward release
        val alpha = if (desiredGain < currentGain) 0.45f else 0.16f
        currentGain = (currentGain * (1f - alpha) + desiredGain * alpha).coerceIn(minGain, maxGain)

        if (currentGain <= 1.02f) return currentGain

        val gain = currentGain
        for (i in 0 until safeCount) {
            val scaled = samples[i] * gain
            // Soft-clip clamp to valid signed 16-bit PCM range
            val clamped = when {
                scaled > 30_000f -> 30_000f + (scaled - 30_000f) * 0.12f
                scaled < -30_000f -> -30_000f + (scaled + 30_000f) * 0.12f
                else -> scaled
            }.coerceIn(-32_767f, 32_767f)
            samples[i] = clamped.toInt().toShort()
        }
        return currentGain
    }
}

/**
 * Pure-Kotlin 16-bit signed mono PCM metrics & adaptive VAD calculator.
 * Verifies the hardware microphone is genuinely delivering live audio frames.
 */
object AudioPcmMetrics {
    private const val MAX_PCM_16BIT = 32768.0
    private const val MIN_DB_FS = -90.0
    private const val SPEECH_DB_THRESHOLD = -46.0

    fun compute(
        samples: ShortArray,
        count: Int,
        speechThresholdDb: Double = SPEECH_DB_THRESHOLD,
        noiseGate: AdaptiveNoiseGate? = null
    ): PcmFrameMetrics {
        if (count <= 0 || samples.isEmpty()) {
            return PcmFrameMetrics(
                rmsNormalized = 0f,
                dbFs = MIN_DB_FS.toFloat(),
                peakAmplitude = 0,
                hasNonZeroSignal = false,
                isSpeechEnergy = false,
                noiseFloorDb = (noiseGate?.currentNoiseFloorDb() ?: -58.0).toFloat(),
                snrDb = 0f
            )
        }
        val safeCount = count.coerceAtMost(samples.size)
        var sumSquares = 0.0
        var peak = 0
        for (i in 0 until safeCount) {
            val s = samples[i].toInt()
            val absVal = abs(s)
            if (absVal > peak) peak = absVal
            val norm = s / MAX_PCM_16BIT
            sumSquares += norm * norm
        }
        val rms = sqrt(sumSquares / safeCount)
        val db = if (rms > 1e-6) {
            (20.0 * log10(rms)).coerceIn(MIN_DB_FS, 0.0)
        } else {
            MIN_DB_FS
        }
        val isSpeech = if (noiseGate != null) {
            noiseGate.evaluate(db, peak)
        } else {
            db >= speechThresholdDb && peak > 65
        }
        val floor = noiseGate?.currentNoiseFloorDb() ?: -58.0
        val snr = (db - floor).coerceAtLeast(0.0)
        // Map -62 dBFS .. -10 dBFS to 0f .. 1f for smooth UI orb glow animation
        val visualNormalized = ((db + 62.0) / 52.0).toFloat().coerceIn(0f, 1f)
        return PcmFrameMetrics(
            rmsNormalized = visualNormalized,
            dbFs = db.toFloat(),
            peakAmplitude = peak,
            hasNonZeroSignal = peak > 0,
            isSpeechEnergy = isSpeech,
            noiseFloorDb = floor.toFloat(),
            snrDb = snr.toFloat()
        )
    }
}
