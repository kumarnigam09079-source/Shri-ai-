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
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VoiceChat
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.AppCheckDiagnostic
import com.example.data.assistant.VoiceOption
import com.example.data.local.AppLanguage
import com.example.data.local.UserPreferences
import com.example.ui.components.GlassCard
import com.example.ui.theme.ShriTheme
import java.util.Locale

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    availableVoices: List<VoiceOption>,
    hasNotificationPermission: Boolean,
    isWakeWordRunning: Boolean,
    isDeviceAdminActive: Boolean,
    appCheckDiagnostic: AppCheckDiagnostic,
    isOnline: Boolean,
    sessionCount: Int,
    onSetDarkTheme: (Boolean) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetVoiceEnabled: (Boolean) -> Unit,
    onSetContinuousConversation: (Boolean) -> Unit,
    onSetSelectedVoice: (String?) -> Unit,
    onSetSpeechRate: (Float) -> Unit,
    onSetVoiceVolume: (Float) -> Unit = {},
    onSetWakeWordEnabled: (Boolean) -> Unit,
    onSetSkipCallConfirmation: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onTestVoice: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onClearAllHistory: () -> Unit
) {
    val hud = ShriTheme.hud
    var showClearAllDialog by remember { mutableStateOf(false) }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text("Clear all conversation history?") },
            text = { Text("This will permanently remove all $sessionCount saved chat sessions from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearAllDialog = false
                        onClearAllHistory()
                    }
                ) { Text("Delete All", color = hud.errorColor) }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) { Text("Cancel") }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "SYSTEM SETTINGS",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )

            // Appearance Card
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = if (preferences.isDarkTheme) Icons.Filled.DarkMode else Icons.Filled.LightMode,
                            contentDescription = null,
                            tint = hud.cyanGlow
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "HUD Appearance",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = if (preferences.isDarkTheme) "Dark Black · Neon Blue & Purple" else "Light Hologram Mode",
                                style = MaterialTheme.typography.bodyMedium,
                                color = hud.subtleText
                            )
                        }
                    }
                    Switch(
                        checked = preferences.isDarkTheme,
                        onCheckedChange = onSetDarkTheme,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF030712),
                            checkedTrackColor = hud.cyanGlow
                        ),
                        modifier = Modifier.testTag("settings_theme_switch")
                    )
                }
            }

            // Language Selection Card
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Language, contentDescription = null, tint = hud.cyanGlow)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Assistant Language",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Applies to AI replies, voice recognition & speech",
                            style = MaterialTheme.typography.bodyMedium,
                            color = hud.subtleText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppLanguage.entries.forEach { lang ->
                        val selected = preferences.language == lang
                        Surface(
                            onClick = { onSetLanguage(lang) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) hud.cyanGlow else Color.Transparent,
                            border = BorderStroke(1.dp, if (selected) hud.cyanGlow else hud.glassBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_lang_${lang.code}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = lang.nativeLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color(0xFF030712) else MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }
            }

            // Voice Controls, Continuous Mode & Voice Selection Card
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = hud.cyanGlow)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Voice Output",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Speak AI responses aloud automatically",
                                style = MaterialTheme.typography.bodyMedium,
                                color = hud.subtleText
                            )
                        }
                    }
                    Switch(
                        checked = preferences.voiceEnabled,
                        onCheckedChange = onSetVoiceEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF030712),
                            checkedTrackColor = hud.cyanGlow
                        ),
                        modifier = Modifier.testTag("settings_voice_switch")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = hud.purpleGlow)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Continuous Conversation",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Listen automatically after SHRI finishes speaking",
                                style = MaterialTheme.typography.bodyMedium,
                                color = hud.subtleText
                            )
                        }
                    }
                    Switch(
                        checked = preferences.continuousConversation,
                        onCheckedChange = onSetContinuousConversation,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = hud.purpleGlow
                        ),
                        modifier = Modifier.testTag("settings_continuous_switch")
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.VoiceChat, contentDescription = null, tint = hud.cyanGlow, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Voice Selection", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    val isDefaultSelected = preferences.selectedVoiceName.isNullOrBlank()
                    Surface(
                        onClick = { onSetSelectedVoice(null) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDefaultSelected) hud.purpleGlow else Color.Transparent,
                        border = BorderStroke(1.dp, if (isDefaultSelected) hud.purpleGlow else hud.glassBorder),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("settings_voice_default")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                            Text(
                                text = "Auto (System)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isDefaultSelected) Color.White else MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                    availableVoices.forEach { voice ->
                        val selected = preferences.selectedVoiceName == voice.name
                        Surface(
                            onClick = { onSetSelectedVoice(voice.name) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) hud.cyanGlow else Color.Transparent,
                            border = BorderStroke(1.dp, if (selected) hud.cyanGlow else hud.glassBorder),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                Text(
                                    text = voice.displayLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) Color(0xFF030712) else MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                    }
                }
                if (availableVoices.isEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Additional device TTS voices will appear once the speech engine finishes loading.",
                        style = MaterialTheme.typography.labelSmall,
                        color = hud.subtleText
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Speed, contentDescription = null, tint = hud.cyanGlow, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Speech Speed", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = String.format(Locale.US, "%.1fx", preferences.speechRate),
                        style = MaterialTheme.typography.labelLarge,
                        color = hud.cyanGlow
                    )
                }

                Slider(
                    value = preferences.speechRate,
                    onValueChange = onSetSpeechRate,
                    valueRange = 0.6f..1.8f,
                    colors = SliderDefaults.colors(
                        thumbColor = hud.cyanGlow,
                        activeTrackColor = hud.cyanGlow,
                        inactiveTrackColor = hud.cyanGlow.copy(alpha = 0.22f)
                    ),
                    modifier = Modifier.testTag("settings_speech_rate_slider")
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = hud.purpleGlow, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Voice Volume", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "${(preferences.voiceVolume * 100).toInt()}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = hud.purpleGlow
                    )
                }

                Slider(
                    value = preferences.voiceVolume,
                    onValueChange = onSetVoiceVolume,
                    valueRange = 0.2f..1.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = hud.purpleGlow,
                        activeTrackColor = hud.purpleGlow,
                        inactiveTrackColor = hud.purpleGlow.copy(alpha = 0.22f)
                    ),
                    modifier = Modifier.testTag("settings_voice_volume_slider")
                )

                OutlinedButton(
                    onClick = onTestVoice,
                    border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_test_voice_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = hud.cyanGlow)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test Voice Response", color = hud.cyanGlow)
                }
            }

            // Extracted Wake Word + Battery Optimization Card
            WakeWordSettingsCard(
                isWakeWordRunning = isWakeWordRunning,
                onSetWakeWordEnabled = onSetWakeWordEnabled,
                onOpenBatterySettings = onOpenBatterySettings
            )

            // Direct Calling Preference Card
            CallingPreferencesCard(
                skipCallConfirmation = preferences.skipCallConfirmation,
                onSetSkipCallConfirmation = onSetSkipCallConfirmation
            )

            // Extracted Screen Lock Admin, App Check Diagnostics, and Offline Summary Cards
            ScreenLockAndSecurityCards(
                isDeviceAdminActive = isDeviceAdminActive,
                appCheckDiagnostic = appCheckDiagnostic,
                isOnline = isOnline,
                onRequestDeviceAdmin = onRequestDeviceAdmin
            )

            // Notifications Permission Card
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = hud.cyanGlow)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Reminder Alerts",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = if (hasNotificationPermission) "Notifications enabled" else "Allow notifications for scheduled reminders",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (hasNotificationPermission) hud.onlineDot else hud.warningColor
                            )
                        }
                    }
                    if (!hasNotificationPermission) {
                        Button(
                            onClick = onRequestNotificationPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = hud.cyanGlow,
                                contentColor = Color(0xFF030712)
                            ),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }

            // Clear Conversation History Card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = hud.errorColor.copy(alpha = 0.45f)
            ) {
                Text(
                    text = "Data & History",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "$sessionCount saved conversation session(s) stored locally on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = hud.subtleText
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { showClearAllDialog = true },
                    enabled = sessionCount > 0,
                    border = BorderStroke(
                        1.dp,
                        if (sessionCount > 0) hud.errorColor.copy(alpha = 0.7f) else hud.glassBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_clear_history_button")
                ) {
                    Icon(
                        Icons.Filled.DeleteForever,
                        contentDescription = null,
                        tint = if (sessionCount > 0) hud.errorColor else hud.subtleText
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Clear Conversation History",
                        color = if (sessionCount > 0) hud.errorColor else hud.subtleText
                    )
                }
            }

            // About Card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp)
            ) {
                Text(
                    text = "SHRI AI · VOICE ASSISTANT",
                    style = MaterialTheme.typography.labelLarge,
                    color = hud.cyanGlow
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Hands-free AI voice assistant supporting English, हिन्दी, and Hinglish with wake word detection, continuous conversation, phone controls, and Gemini AI.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = hud.subtleText
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
