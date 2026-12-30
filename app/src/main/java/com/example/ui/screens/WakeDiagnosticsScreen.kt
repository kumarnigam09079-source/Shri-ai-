package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.assistant.VoskModelInstallState
import com.example.data.assistant.VoskModelManager
import com.example.data.assistant.VoskModelSpec
import com.example.data.assistant.WakeDiagnostics
import com.example.data.assistant.WakeEngineMode
import com.example.data.assistant.WakeEngineState
import com.example.ui.components.GlassCard
import com.example.ui.theme.ShriTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WakeDiagnosticsScreen(
    diagnostics: WakeDiagnostics,
    isWakeWordRunning: Boolean,
    voskModelStates: Map<String, VoskModelInstallState>,
    onBack: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onDownloadModel: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onRunMatcherTest: (String) -> String,
    onRefreshStatus: () -> Unit,
    onOpenOfflineSpeechSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit = {},
    onPreviewSiriPopup: () -> Unit = {}
) {
    BackHandler { onBack() }
    val hud = ShriTheme.hud
    val animatedRms by animateFloatAsState(
        targetValue = diagnostics.audioRmsNormalized.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 450f, dampingRatio = 0.8f),
        label = "pcm_rms_meter"
    )
    var lastTestResult by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("diag_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = hud.cyanGlow
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WAKE DIAGNOSTICS",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Live audio, engine state & offline Vosk models",
                        style = MaterialTheme.typography.labelSmall,
                        color = hud.subtleText
                    )
                }
                IconButton(
                    onClick = onRefreshStatus,
                    modifier = Modifier.testTag("diag_refresh_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh status", tint = hud.cyanGlow)
                }
            }

            // Master Wake Toggle & Live State
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                    borderColor = when (diagnostics.engineState) {
                        WakeEngineState.LISTENING_VOSK -> hud.onlineDot.copy(alpha = 0.8f)
                        WakeEngineState.LISTENING_FALLBACK -> hud.warningColor.copy(alpha = 0.7f)
                        WakeEngineState.BLOCKED_BY_ANDROID, WakeEngineState.ERROR -> hud.errorColor.copy(alpha = 0.8f)
                        WakeEngineState.INTERRUPTED -> hud.warningColor.copy(alpha = 0.8f)
                        else -> hud.glassBorder
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Filled.Hearing,
                            contentDescription = null,
                            tint = if (isWakeWordRunning) hud.cyanGlow else hud.subtleText
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Hands-Free Silent Wake", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Hey Shri · Hey Siri · Hey Shiri · Hey Bro · OK Bro",
                                style = MaterialTheme.typography.labelSmall,
                                color = hud.cyanGlow
                            )
                        }
                    }
                    Switch(
                        checked = isWakeWordRunning,
                        onCheckedChange = onToggleWakeWord,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF030712),
                            checkedTrackColor = hud.cyanGlow
                        ),
                        modifier = Modifier.testTag("diag_wake_switch")
                    )
                }
                diagnostics.androidRestrictionNotice?.let { notice ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = hud.errorColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, hud.errorColor.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.labelSmall,
                            color = hud.errorColor,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Live Diagnostic Status Grid (All 6 required diagnostics)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("REAL-TIME DIAGNOSTICS", style = MaterialTheme.typography.labelLarge, color = hud.cyanGlow)
                Spacer(modifier = Modifier.height(10.dp))

                DiagRow(
                    label = "Microphone Permission",
                    value = if (diagnostics.micPermissionGranted) "GRANTED" else "DENIED",
                    valueColor = if (diagnostics.micPermissionGranted) hud.onlineDot else hud.errorColor,
                    icon = if (diagnostics.micPermissionGranted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline
                )
                if (!diagnostics.micPermissionGranted) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = onRequestMicPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = hud.cyanGlow, contentColor = Color(0xFF030712)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("diag_grant_mic_button")
                    ) {
                        Text("Grant Microphone Permission")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                DiagRow(
                    label = "Display Over Other Apps (Siri Popup)",
                    value = if (diagnostics.overlayPermissionGranted) "GRANTED" else "NOT GRANTED (needed over YouTube/Instagram)",
                    valueColor = if (diagnostics.overlayPermissionGranted) hud.onlineDot else hud.warningColor,
                    icon = if (diagnostics.overlayPermissionGranted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (!diagnostics.overlayPermissionGranted) {
                        Button(
                            onClick = onOpenOverlaySettings,
                            colors = ButtonDefaults.buttonColors(containerColor = hud.purpleGlow, contentColor = Color.White),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("diag_grant_overlay_button")
                        ) {
                            Text("Grant Overlay", maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = onPreviewSiriPopup,
                        border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("diag_preview_popup_button")
                    ) {
                        Text("Preview Siri Popup", color = hud.cyanGlow, maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                DiagRow(
                    label = "Microphone Status",
                    value = diagnostics.micStatusLabel + if (diagnostics.isClientSilenced) " · SILENCED BY OS" else "",
                    valueColor = when {
                        diagnostics.isClientSilenced -> hud.errorColor
                        diagnostics.isAudioFlowing -> hud.onlineDot
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    icon = if (diagnostics.isAudioFlowing && !diagnostics.isClientSilenced) Icons.Filled.Mic else Icons.Filled.MicOff
                )
                Text(
                    text = "Mic Lock Owner: ${diagnostics.micOwnerLabel} · Audio FX: ${diagnostics.audioEffectsLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = hud.subtleText,
                    modifier = Modifier.padding(start = 26.dp, top = 2.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))
                DiagRow(
                    label = "Wake Engine Status",
                    value = "${diagnostics.engineMode.label} · ${diagnostics.engineState.label}",
                    valueColor = when {
                        diagnostics.engineState == WakeEngineState.ERROR ||
                            diagnostics.engineState == WakeEngineState.BLOCKED_BY_ANDROID -> hud.errorColor
                        diagnostics.engineState == WakeEngineState.INTERRUPTED -> hud.warningColor
                        diagnostics.engineMode == WakeEngineMode.VOSK_OFFLINE -> hud.onlineDot
                        diagnostics.engineMode == WakeEngineMode.SPEECH_RECOGNIZER_FALLBACK -> hud.warningColor
                        else -> hud.subtleText
                    },
                    icon = Icons.Filled.Hearing
                )
                Text(
                    text = "Source: ${diagnostics.audioSourceLabel} · Locale: ${diagnostics.activeLocaleTag} · Restarts: ${diagnostics.restartCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = hud.subtleText,
                    modifier = Modifier.padding(start = 26.dp, top = 2.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))
                // Audio Input Signal Meter
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = if (diagnostics.isAudioFlowing) hud.cyanGlow else hud.subtleText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Audio Input Status", style = MaterialTheme.typography.bodyMedium)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (diagnostics.isAudioFlowing) hud.onlineDot.copy(alpha = 0.16f) else hud.warningColor.copy(alpha = 0.16f),
                        border = BorderStroke(
                            1.dp,
                            if (diagnostics.isAudioFlowing) hud.onlineDot.copy(alpha = 0.6f) else hud.warningColor.copy(alpha = 0.6f)
                        )
                    ) {
                        Text(
                            text = when {
                                diagnostics.isSpeechDetected -> "SPEECH DETECTED"
                                diagnostics.isAudioFlowing -> "AUDIO FLOWING"
                                else -> "NO SIGNAL"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (diagnostics.isAudioFlowing) hud.onlineDot else hud.warningColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(hud.glassBorder.copy(alpha = 0.4f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedRms)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(hud.cyanGlow, hud.blueGlow, hud.purpleGlow)
                                )
                            )
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "Level: %.1f dBFS · Floor: %.1f dBFS · SNR: %.1f dB · %d Hz · Frames: %d",
                        diagnostics.audioDbFs,
                        diagnostics.noiseFloorDb,
                        diagnostics.snrDb,
                        diagnostics.sampleRateHz,
                        diagnostics.framesProcessed
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = hud.subtleText
                )

                Spacer(modifier = Modifier.height(10.dp))
                DiagRow(
                    label = "Last Detected Wake Word",
                    value = diagnostics.lastDetectedWakeWord?.let { name ->
                        val ts = if (diagnostics.lastDetectedAtMs > 0L) formatTime(diagnostics.lastDetectedAtMs) else ""
                        "$name ($ts) · Total: ${diagnostics.totalWakeDetections}"
                    } ?: "None yet",
                    valueColor = if (diagnostics.lastDetectedWakeWord != null) hud.cyanGlow else hud.subtleText,
                    icon = Icons.Filled.CheckCircle
                )
                diagnostics.lastDetectedTranscript?.let { raw ->
                    Text(
                        text = "Transcript: \"$raw\"",
                        style = MaterialTheme.typography.labelSmall,
                        color = hud.subtleText,
                        modifier = Modifier.padding(start = 26.dp, top = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                DiagRow(
                    label = "Recognition Errors",
                    value = diagnostics.lastErrorMessage?.let { msg ->
                        val codePart = diagnostics.lastErrorCode?.let { "[$it] " }.orEmpty()
                        "$codePart$msg (${diagnostics.consecutiveErrors} consecutive)"
                    } ?: "None",
                    valueColor = if (diagnostics.lastErrorMessage != null) hud.errorColor else hud.onlineDot,
                    icon = if (diagnostics.lastErrorMessage != null) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle
                )
            }

            // Vosk Offline On-Device Models (Apache 2.0, NO API key required)
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = hud.purpleGlow.copy(alpha = 0.55f)
            ) {
                Text("OFFLINE VOSK WAKE MODELS (NO API KEY)", style = MaterialTheme.typography.labelLarge, color = hud.purpleGlow)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "For true continuous AudioRecord wake detection without Android STT silence-stops or beep chimes, install an official Apache 2.0 Vosk model below. Works 100% offline once downloaded.",
                    style = MaterialTheme.typography.labelSmall,
                    color = hud.subtleText
                )
                Spacer(modifier = Modifier.height(10.dp))
                VoskModelManager.ALL_MODELS.forEach { spec ->
                    val state = voskModelStates[spec.id] ?: VoskModelInstallState.NotInstalled
                    VoskModelCardRow(
                        spec = spec,
                        state = state,
                        isActive = diagnostics.activeVoskModelId == spec.id,
                        onDownload = { onDownloadModel(spec.id) },
                        onDelete = { onDeleteModel(spec.id) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onOpenOfflineSpeechSettings,
                        border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = null, tint = hud.cyanGlow, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Speech Packs", color = hud.cyanGlow, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        border = BorderStroke(1.dp, hud.warningColor.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, tint = hud.warningColor, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Battery", color = hud.warningColor, maxLines = 1)
                    }
                }
            }

            // Honest Phrase Matcher Self-Test
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("PHRASE MATCHER SELF-TEST", style = MaterialTheme.typography.labelLarge, color = hud.cyanGlow)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Verifies wake-word text matching logic only (does NOT simulate mic capture). Speak aloud above to test real audio input.",
                    style = MaterialTheme.typography.labelSmall,
                    color = hud.subtleText
                )
                Spacer(modifier = Modifier.height(8.dp))
                listOf(listOf("Hey Shri", "Hey Siri", "Hey Shiri"), listOf("Hey Bro", "OK Bro")).forEach { rowPhrases ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowPhrases.forEach { phrase ->
                            OutlinedButton(
                                onClick = { lastTestResult = onRunMatcherTest(phrase) },
                                border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("diag_selftest_${phrase.lowercase(Locale.ROOT).replace(" ", "_")}")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = hud.cyanGlow, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(phrase, color = hud.cyanGlow, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                OutlinedButton(
                    onClick = {
                        val probes = listOf("ok shri", "hey teri", "ok teri", "hey free", "ok three", "hey street", "let us go to the street")
                        val falseHits = probes.filter { onRunMatcherTest(it).startsWith("Matcher OK", ignoreCase = true) }
                        lastTestResult = if (falseHits.isEmpty()) {
                            "PASS · Rejected all ${probes.size} removed/noise probes (ok shri, hey teri, ok teri, hey free, ok three, hey street, TV chatter)"
                        } else {
                            "FAIL · Unexpected match on: ${falseHits.joinToString()}"
                        }
                    },
                    border = BorderStroke(1.dp, hud.purpleGlow.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("diag_selftest_rejection")
                ) {
                    Text(
                        "Test Noise & Chatter Rejection",
                        color = hud.purpleGlow,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
                lastTestResult?.let { msg ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = msg, style = MaterialTheme.typography.labelSmall, color = hud.onlineDot)
                }
            }

            // Event Log
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("RECENT WAKE ENGINE LOG", style = MaterialTheme.typography.labelLarge, color = hud.cyanGlow)
                Spacer(modifier = Modifier.height(6.dp))
                if (diagnostics.recentEvents.isEmpty()) {
                    Text(
                        text = "No events yet. Turn on Wake Listening to monitor live microphone activity.",
                        style = MaterialTheme.typography.labelSmall,
                        color = hud.subtleText
                    )
                } else {
                    diagnostics.recentEvents.forEach { ev ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 5.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (ev.isError) hud.errorColor else hud.cyanGlow)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${formatTime(ev.timestampMs)} · [${ev.tag}] ${ev.detail}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (ev.isError) hud.errorColor else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}

@Composable
private fun DiagRow(
    label: String,
    value: String,
    valueColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Icon(imageVector = icon, contentDescription = null, tint = valueColor, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = ShriTheme.hud.subtleText)
            Text(text = value, style = MaterialTheme.typography.bodyMedium, color = valueColor, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun VoskModelCardRow(
    spec: VoskModelSpec,
    state: VoskModelInstallState,
    isActive: Boolean,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val hud = ShriTheme.hud
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = hud.glassSurface,
        border = BorderStroke(
            1.dp,
            if (isActive) hud.onlineDot.copy(alpha = 0.7f) else hud.glassBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = spec.displayName + if (isActive) " · ACTIVE" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isActive) hud.onlineDot else MaterialTheme.colorScheme.onSurface
                    )
                    val subtitle = when (state) {
                        is VoskModelInstallState.NotInstalled -> "~${spec.approxSizeMb} MB · Not installed"
                        is VoskModelInstallState.Downloading -> String.format(
                            Locale.US,
                            "Downloading %d%% (%.1f / %.1f MB)...",
                            state.progressPercent,
                            state.downloadedMb,
                            state.totalMb
                        )
                        is VoskModelInstallState.Extracting -> "Extracting & verifying model..."
                        is VoskModelInstallState.Installed -> String.format(
                            Locale.US,
                            "Installed (%.1f MB)%s",
                            state.sizeMb,
                            if (state.fromAssets) " · bundled asset" else ""
                        )
                        is VoskModelInstallState.Error -> "Error: ${state.message}"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state is VoskModelInstallState.Error) hud.errorColor else hud.subtleText
                    )
                }

                when (state) {
                    is VoskModelInstallState.Installed -> {
                        if (!state.fromAssets) {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("diag_delete_model_${spec.id}")
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete model", tint = hud.errorColor)
                            }
                        }
                    }
                    is VoskModelInstallState.Downloading, is VoskModelInstallState.Extracting -> Unit
                    else -> {
                        Button(
                            onClick = onDownload,
                            colors = ButtonDefaults.buttonColors(containerColor = hud.purpleGlow, contentColor = Color.White),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("diag_download_model_${spec.id}")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Get")
                        }
                    }
                }
            }

            if (state is VoskModelInstallState.Downloading) {
                LinearProgressIndicator(
                    progress = { state.progressPercent / 100f },
                    color = hud.cyanGlow,
                    trackColor = hud.glassBorder,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (state is VoskModelInstallState.Extracting) {
                LinearProgressIndicator(
                    color = hud.purpleGlow,
                    trackColor = hud.glassBorder,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun formatTime(timestampMs: Long): String {
    return SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
}
