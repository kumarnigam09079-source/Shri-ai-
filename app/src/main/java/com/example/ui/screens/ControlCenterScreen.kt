package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.SpeakerPhone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwipeVertical
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.assistant.DeviceSettingTarget
import com.example.data.assistant.MediaKeyAction
import com.example.data.assistant.ReelCommand
import com.example.data.assistant.VolumeAction
import com.example.ui.ControlCenterState
import com.example.ui.components.GlassCard
import com.example.ui.theme.ShriTheme

@Composable
fun ControlCenterScreen(
    state: ControlCenterState,
    isWakeWordRunning: Boolean,
    isListening: Boolean,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onTorchToggle: (Boolean) -> Unit,
    onVolumeAction: (VolumeAction) -> Unit,
    onMediaAction: (MediaKeyAction) -> Unit,
    onOpenApp: (String) -> Unit,
    onCallAction: (String) -> Unit,
    onReelCommand: (ReelCommand) -> Unit,
    onOpenAccessibility: () -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onOpenOfflineSpeechSettings: () -> Unit = {},
    onOpenWakeDiagnostics: () -> Unit = {},
    onPreviewSiriPopup: () -> Unit = {},
    onOpenDeviceSetting: (DeviceSettingTarget, String) -> Unit = { _, _ -> },
    onConnectivityControl: (DeviceSettingTarget, Boolean?) -> Unit = { _, _ -> },
    onToggleDnd: () -> Unit = {},
    onCycleRingerMode: () -> Unit = {},
    onTakeScreenshot: () -> Unit = {},
    onScreenRecord: () -> Unit = {},
    onToggleDarkTheme: () -> Unit = {},
    onMicClick: () -> Unit
) {
    val hud = ShriTheme.hud

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "CONTROL HUB",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                OutlinedButton(
                    onClick = onOpenPermissions,
                    border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("controls_permissions_button")
                ) {
                    Icon(Icons.Filled.Security, contentDescription = null, tint = hud.cyanGlow, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Permissions", color = hud.cyanGlow)
                }
            }

            // Status & Mode Toggles Card (Online/Offline, Wake Word, Mic)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = if (state.isEffectiveOnline) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                            contentDescription = null,
                            tint = if (state.isEffectiveOnline) hud.onlineDot else hud.warningColor
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Offline Mode Only", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (state.isEffectiveOnline) "Online · Gemini AI + local controls"
                                else "Offline · Running local commands only",
                                style = MaterialTheme.typography.bodyMedium,
                                color = hud.subtleText
                            )
                        }
                    }
                    Switch(
                        checked = state.isOfflineModeForced,
                        onCheckedChange = onToggleOfflineMode,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF030712),
                            checkedTrackColor = hud.warningColor
                        ),
                        modifier = Modifier.testTag("controls_offline_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Hearing, contentDescription = null, tint = hud.cyanGlow)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("Wake Words (5 Phrases)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = when {
                                    isWakeWordRunning && state.wakeEngineStatus.isPausedForActiveMic -> "Paused briefly for active command"
                                    isWakeWordRunning -> "Active · ${state.wakeEngineStatus.engineModeLabel}"
                                    else -> "Hey Shri · Hey Siri · Hey Shiri · Hey Bro · OK Bro"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isWakeWordRunning) hud.onlineDot else hud.subtleText
                            )
                            state.wakeEngineStatus.lastDetectedLabel?.let { last ->
                                Text(
                                    text = "Last wake: $last",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = hud.cyanGlow
                                )
                            }
                        }
                    }
                    Switch(
                        checked = isWakeWordRunning,
                        onCheckedChange = onToggleWakeWord,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF030712),
                            checkedTrackColor = hud.cyanGlow
                        ),
                        modifier = Modifier.testTag("controls_wake_switch")
                    )
                }

                if (!state.wakeEngineStatus.setupHint.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = hud.warningColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, hud.warningColor.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = state.wakeEngineStatus.setupHint.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = hud.warningColor
                            )
                            OutlinedButton(
                                onClick = onOpenOfflineSpeechSettings,
                                border = BorderStroke(1.dp, hud.warningColor.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("Speech Packs", color = hud.warningColor, maxLines = 1)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onOpenWakeDiagnostics,
                        border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("controls_wake_diagnostics_button")
                    ) {
                        Text("Wake Diagnostics", color = hud.cyanGlow, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onPreviewSiriPopup,
                        border = BorderStroke(1.dp, hud.purpleGlow.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("controls_preview_popup_button")
                    ) {
                        Text("Preview Popup", color = hud.purpleGlow, maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ControlActionButton(
                        label = if (isListening) "Listening..." else "Tap Mic",
                        icon = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                        accent = if (isListening) hud.errorColor else hud.cyanGlow,
                        onClick = onMicClick,
                        modifier = Modifier.weight(1f)
                    )
                    ControlActionButton(
                        label = if (state.isDeviceLocked) "Locked" else "Read Alerts",
                        icon = if (state.isDeviceLocked) Icons.Filled.Lock else Icons.Filled.Notifications,
                        accent = hud.purpleGlow,
                        onClick = { onCallAction("notifications") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Phone & Media Control Dashboard
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("PHONE & MEDIA CONTROLS", style = MaterialTheme.typography.labelLarge, color = hud.cyanGlow)
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ControlActionButton(
                        label = if (state.isTorchOn) "Torch Off" else "Torch On",
                        icon = if (state.isTorchOn) Icons.Filled.FlashlightOff else Icons.Filled.FlashlightOn,
                        accent = if (state.isTorchOn) hud.warningColor else hud.cyanGlow,
                        onClick = { onTorchToggle(!state.isTorchOn) },
                        modifier = Modifier.weight(1f)
                    )
                    ControlActionButton("Vol -", Icons.Filled.VolumeDown, hud.cyanGlow, { onVolumeAction(VolumeAction.DOWN) }, Modifier.weight(1f))
                    ControlActionButton("Vol +", Icons.Filled.VolumeUp, hud.cyanGlow, { onVolumeAction(VolumeAction.UP) }, Modifier.weight(1f))
                    ControlActionButton("Mute", Icons.Filled.VolumeOff, hud.purpleGlow, { onVolumeAction(VolumeAction.MUTE) }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ControlActionButton("Prev", Icons.Filled.SkipPrevious, hud.blueGlow, { onMediaAction(MediaKeyAction.PREVIOUS) }, Modifier.weight(1f))
                    ControlActionButton("Play", Icons.Filled.PlayArrow, hud.onlineDot, { onMediaAction(MediaKeyAction.PLAY) }, Modifier.weight(1f))
                    ControlActionButton("Pause", Icons.Filled.Pause, hud.warningColor, { onMediaAction(MediaKeyAction.PAUSE) }, Modifier.weight(1f))
                    ControlActionButton("Next", Icons.Filled.SkipNext, hud.blueGlow, { onMediaAction(MediaKeyAction.NEXT) }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    AppLaunchChip("Camera", Icons.Filled.CameraAlt) { onOpenApp("Camera") }
                    AppLaunchChip("Gallery", Icons.Filled.PhotoLibrary) { onOpenApp("Gallery") }
                    AppLaunchChip("Chrome", Icons.Filled.Public) { onOpenApp("Chrome") }
                    AppLaunchChip("Instagram", Icons.Filled.SmartDisplay) { onOpenApp("Instagram") }
                    AppLaunchChip("YouTube", Icons.Filled.PlayArrow) { onOpenApp("YouTube") }
                    AppLaunchChip("WhatsApp", Icons.Filled.Call) { onOpenApp("WhatsApp") }
                    AppLaunchChip("Settings", Icons.Filled.Settings) { onOpenApp("Settings") }
                    AppLaunchChip("Lock Screen", Icons.Filled.Lock) { onCallAction("lock_screen") }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    val sys = state.systemControls
                    AppLaunchChip(
                        label = when (sys.isWifiOn) {
                            true -> "Wi-Fi: ON"
                            false -> "Wi-Fi: OFF"
                            null -> "Wi-Fi"
                        },
                        icon = if (sys.isWifiOn == false) Icons.Filled.WifiOff else Icons.Filled.Wifi,
                        active = sys.isWifiOn == true
                    ) {
                        onConnectivityControl(DeviceSettingTarget.WIFI, sys.isWifiOn?.not())
                    }
                    AppLaunchChip(
                        label = when (sys.isBluetoothOn) {
                            true -> "BT: ON"
                            false -> "BT: OFF"
                            null -> "Bluetooth"
                        },
                        icon = Icons.Filled.Bluetooth,
                        active = sys.isBluetoothOn == true
                    ) {
                        onConnectivityControl(DeviceSettingTarget.BLUETOOTH, if (sys.isBluetoothOn == true) false else true)
                    }
                    AppLaunchChip(
                        label = if (sys.isMobileDataActive) "Data: ON" else "Mobile Data",
                        icon = Icons.Filled.CellTower,
                        active = sys.isMobileDataActive
                    ) {
                        onConnectivityControl(DeviceSettingTarget.MOBILE_DATA, null)
                    }
                    AppLaunchChip(
                        label = "Hotspot",
                        icon = Icons.Filled.WifiTethering
                    ) {
                        onConnectivityControl(DeviceSettingTarget.HOTSPOT, null)
                    }
                    AppLaunchChip(
                        label = if (sys.isAirplaneModeOn) "Airplane: ON" else "Airplane",
                        icon = Icons.Filled.AirplanemodeActive,
                        active = sys.isAirplaneModeOn
                    ) {
                        onConnectivityControl(DeviceSettingTarget.AIRPLANE_MODE, !sys.isAirplaneModeOn)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    val sys = state.systemControls
                    AppLaunchChip(
                        label = if (sys.isBatterySaverOn) "Saver: ON" else "Battery Saver",
                        icon = Icons.Filled.BatterySaver,
                        active = sys.isBatterySaverOn
                    ) {
                        onConnectivityControl(DeviceSettingTarget.BATTERY_SAVER, !sys.isBatterySaverOn)
                    }
                    AppLaunchChip(
                        label = if (sys.isDndOn) "DND: ON" else "DND",
                        icon = Icons.Filled.DoNotDisturbOn,
                        active = sys.isDndOn
                    ) {
                        onToggleDnd()
                    }
                    AppLaunchChip(
                        label = if (sys.isLocationOn) "Location: ON" else "Location",
                        icon = Icons.Filled.LocationOn,
                        active = sys.isLocationOn
                    ) {
                        onConnectivityControl(DeviceSettingTarget.LOCATION, !sys.isLocationOn)
                    }
                    AppLaunchChip(
                        label = "Mode: ${sys.ringerMode.label}",
                        icon = when (sys.ringerMode) {
                            com.example.data.assistant.RingerModeAction.NORMAL -> Icons.Filled.VolumeUp
                            com.example.data.assistant.RingerModeAction.VIBRATE -> Icons.Filled.Notifications
                            com.example.data.assistant.RingerModeAction.SILENT -> Icons.Filled.VolumeOff
                        },
                        active = sys.ringerMode != com.example.data.assistant.RingerModeAction.NORMAL
                    ) {
                        onCycleRingerMode()
                    }
                    AppLaunchChip("Screenshot", Icons.Filled.Screenshot) {
                        onTakeScreenshot()
                    }
                    AppLaunchChip("Screen Record", Icons.Filled.Videocam) {
                        onScreenRecord()
                    }
                    AppLaunchChip(
                        label = if (state.isDarkTheme) "Dark Theme" else "Light Theme",
                        icon = if (state.isDarkTheme) Icons.Filled.DarkMode else Icons.Filled.LightMode,
                        active = state.isDarkTheme
                    ) {
                        onToggleDarkTheme()
                    }
                }
            }

            // Call Control Dashboard (Telecom APIs)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("CALL CONTROL DASHBOARD", style = MaterialTheme.typography.labelLarge, color = hud.cyanGlow)
                    Text(
                        text = if (state.simStatus.canPlaceSimCall) "SIM READY" else "NO SIM / SIGNAL",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.simStatus.canPlaceSimCall) hud.onlineDot else hud.warningColor,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${state.simStatus.statusMessage} · Works completely offline without Gemini or internet.",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.simStatus.canPlaceSimCall) hud.subtleText else hud.warningColor
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ControlActionButton("Redial", Icons.Filled.Call, hud.cyanGlow, { onCallAction("redial") }, Modifier.weight(1f))
                    ControlActionButton("Recents", Icons.Filled.History, hud.blueGlow, { onCallAction("recent") }, Modifier.weight(1f))
                    ControlActionButton("Answer", Icons.Filled.Call, hud.onlineDot, { onCallAction("answer") }, Modifier.weight(1f))
                    ControlActionButton("Reject", Icons.Filled.CallEnd, hud.warningColor, { onCallAction("reject") }, Modifier.weight(1f))
                    ControlActionButton("End", Icons.Filled.CallEnd, hud.errorColor, { onCallAction("end") }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ControlActionButton(
                        label = if (state.isSpeakerOn) "Speaker ON" else "Speaker",
                        icon = Icons.Filled.SpeakerPhone,
                        accent = if (state.isSpeakerOn) hud.onlineDot else hud.purpleGlow,
                        onClick = { onCallAction("speaker_toggle") },
                        modifier = Modifier.weight(1f)
                    )
                    ControlActionButton(
                        label = if (state.isCallMicMuted) "Mic Muted" else "Mute Mic",
                        icon = if (state.isCallMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        accent = if (state.isCallMicMuted) hud.warningColor else hud.purpleGlow,
                        onClick = { onCallAction("mic_mute_toggle") },
                        modifier = Modifier.weight(1f)
                    )
                    if (!state.permissions.isDefaultDialer) {
                        ControlActionButton("Dialer Role", Icons.Filled.Security, hud.cyanGlow, onRequestDefaultDialer, Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Offline voice: \"Mummy ko call karo\", \"Papa ko call karo\", \"Call lagalo\", \"Phone lagao\", \"Isko phone karo\", \"Redial last number\", \"Answer/Reject/End call\", \"Speaker on/off\". Emergency numbers are never automated.",
                    style = MaterialTheme.typography.labelSmall,
                    color = hud.subtleText
                )
            }

            // Reels & Shorts Accessibility Control Dashboard
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (state.permissions.accessibilityEnabled) hud.purpleGlow.copy(alpha = 0.7f) else hud.glassBorder
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SwipeVertical, contentDescription = null, tint = hud.purpleGlow)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("REELS & SHORTS CONTROL", style = MaterialTheme.typography.labelLarge, color = hud.purpleGlow)
                    }
                    Text(
                        text = if (state.permissions.accessibilityEnabled) "READY" else "OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.permissions.accessibilityEnabled) hud.onlineDot else hud.warningColor,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (!state.permissions.accessibilityEnabled) {
                    Button(
                        onClick = onOpenAccessibility,
                        colors = ButtonDefaults.buttonColors(containerColor = hud.purpleGlow, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("controls_enable_accessibility")
                    ) {
                        Text("Enable Accessibility Scroll Service")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ControlActionButton("Next Reel", Icons.Filled.ArrowDownward, hud.purpleGlow, { onReelCommand(ReelCommand.NEXT) }, Modifier.weight(1f))
                    ControlActionButton("Prev Reel", Icons.Filled.ArrowUpward, hud.purpleGlow, { onReelCommand(ReelCommand.PREVIOUS) }, Modifier.weight(1f))
                    ControlActionButton("Pause", Icons.Filled.Pause, hud.warningColor, { onReelCommand(ReelCommand.PAUSE) }, Modifier.weight(1f))
                    ControlActionButton("Play", Icons.Filled.PlayArrow, hud.onlineDot, { onReelCommand(ReelCommand.PLAY) }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ControlActionButton("Scroll Down", Icons.Filled.ArrowDownward, hud.cyanGlow, { onReelCommand(ReelCommand.SCROLL_DOWN) }, Modifier.weight(1f))
                    ControlActionButton("Scroll Up", Icons.Filled.ArrowUpward, hud.cyanGlow, { onReelCommand(ReelCommand.SCROLL_UP) }, Modifier.weight(1f))
                    ControlActionButton("Stop", Icons.Filled.Stop, hud.errorColor, { onReelCommand(ReelCommand.STOP_SCROLLING) }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Only performs explicit scroll/play/pause actions on Instagram Reels & YouTube Shorts. Never auto-likes, comments, follows, or shares.",
                    style = MaterialTheme.typography.labelSmall,
                    color = hud.subtleText
                )
            }

            // Lock Screen Safety Note Card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = hud.cyanGlow, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Lock Screen Privacy", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "While locked, SHRI supports time/date, media controls, incoming call alerts, and permitted call actions. Private notifications remain hidden until you unlock using your PIN, password, or biometrics.",
                    style = MaterialTheme.typography.labelSmall,
                    color = hud.subtleText
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ControlActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hud = ShriTheme.hud
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier.height(62.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AppLaunchChip(
    label: String,
    icon: ImageVector,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val hud = ShriTheme.hud
    val accent = if (active) hud.onlineDot else hud.cyanGlow
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (active) hud.onlineDot.copy(alpha = 0.14f) else hud.glassSurface,
        border = BorderStroke(1.dp, if (active) hud.onlineDot.copy(alpha = 0.65f) else hud.glassBorder),
        modifier = Modifier.height(48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}
