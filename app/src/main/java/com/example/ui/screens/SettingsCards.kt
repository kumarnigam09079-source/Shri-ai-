package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.PhoneForwarded
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.AppCheckDiagnostic
import com.example.ui.components.GlassCard
import com.example.ui.theme.ShriTheme

@Composable
internal fun WakeWordSettingsCard(
    isWakeWordRunning: Boolean,
    onSetWakeWordEnabled: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    val hud = ShriTheme.hud
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (isWakeWordRunning) hud.cyanGlow.copy(alpha = 0.7f) else hud.glassBorder
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Hearing, contentDescription = null, tint = hud.cyanGlow)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "\"Hey Shri\" · \"Hey Siri\" · \"Hey Shiri\" · \"Hey Bro\" · \"OK Bro\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (isWakeWordRunning) {
                            "Silent far-field listening active · Universal voice"
                        } else {
                            "Responds silently to all 5 wake phrases (any voice/accent)"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isWakeWordRunning) hud.onlineDot else hud.subtleText
                    )
                }
            }
            Switch(
                checked = isWakeWordRunning,
                onCheckedChange = onSetWakeWordEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF030712),
                    checkedTrackColor = hud.cyanGlow
                ),
                modifier = Modifier.testTag("settings_wake_word_switch")
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Battery Limitation: Android Doze mode and OEM battery savers may pause background microphone listening. Exclude SHRI AI from battery optimization if you want reliable wake detection, or use the SHRI AI homescreen widget for zero battery drain.",
            style = MaterialTheme.typography.labelSmall,
            color = hud.subtleText
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onOpenBatterySettings,
            border = BorderStroke(1.dp, hud.purpleGlow.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("settings_battery_optimization_button")
        ) {
            Icon(Icons.Filled.BatterySaver, contentDescription = null, tint = hud.purpleGlow)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Battery Optimization Settings", color = hud.purpleGlow)
        }
    }
}

@Composable
internal fun CallingPreferencesCard(
    skipCallConfirmation: Boolean,
    onSetSkipCallConfirmation: (Boolean) -> Unit
) {
    val hud = ShriTheme.hud
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (skipCallConfirmation) hud.cyanGlow.copy(alpha = 0.55f) else hud.glassBorder
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.PhoneForwarded, contentDescription = null, tint = hud.cyanGlow)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Direct Single-Match Calling",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (skipCallConfirmation) {
                            "Enabled · Places exact single matches directly (multiple matches still ask)"
                        } else {
                            "Ask confirmation before placing outgoing calls"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (skipCallConfirmation) hud.onlineDot else hud.subtleText
                    )
                }
            }
            Switch(
                checked = skipCallConfirmation,
                onCheckedChange = onSetSkipCallConfirmation,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF030712),
                    checkedTrackColor = hud.cyanGlow
                ),
                modifier = Modifier.testTag("settings_skip_call_confirm_switch")
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Emergency numbers are never auto-dialed. Duplicate names always ask which contact to call.",
            style = MaterialTheme.typography.labelSmall,
            color = hud.subtleText
        )
    }
}

@Composable
internal fun ScreenLockAndSecurityCards(
    isDeviceAdminActive: Boolean,
    appCheckDiagnostic: AppCheckDiagnostic,
    isOnline: Boolean,
    onRequestDeviceAdmin: () -> Unit
) {
    val hud = ShriTheme.hud

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = hud.purpleGlow)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Screen Lock Permission",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (isDeviceAdminActive) {
                            "Authorized · Say \"Lock screen\" anytime"
                        } else {
                            "Optional Device Admin permission for screen locking"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isDeviceAdminActive) hud.onlineDot else hud.subtleText
                    )
                }
            }
            if (!isDeviceAdminActive) {
                Button(
                    onClick = onRequestDeviceAdmin,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hud.purpleGlow,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("settings_device_admin_button")
                ) {
                    Text("Authorize")
                }
            }
        }
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Security,
                contentDescription = null,
                tint = if (appCheckDiagnostic.isReady) hud.onlineDot else hud.warningColor
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Firebase App Check · ${appCheckDiagnostic.providerName}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = appCheckDiagnostic.detail,
            style = MaterialTheme.typography.bodyMedium,
            color = hud.subtleText
        )
        val deviceDebugToken = appCheckDiagnostic.debugToken
        if (!deviceDebugToken.isNullOrBlank()) {
            val context = LocalContext.current
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Debug Token (register in Firebase Console)",
                        style = MaterialTheme.typography.labelSmall,
                        color = hud.cyanGlow
                    )
                    Text(
                        text = deviceDebugToken,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.testTag("settings_appcheck_debug_token")
                    )
                }
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText("App Check Debug Token", deviceDebugToken)
                        )
                        Toast.makeText(context, "App Check debug token copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("settings_copy_appcheck_token_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy App Check debug token",
                        tint = hud.cyanGlow
                    )
                }
            }
        }
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.OfflineBolt,
                contentDescription = null,
                tint = if (isOnline) hud.cyanGlow else hud.warningColor
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (isOnline) "Offline Controls · Ready" else "Offline Mode · Active Now",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Works without internet: Open Apps · Volume Control · Flashlight · Live Clock & Date · Battery · Math · Unit Converter · Alarms · Reminders · Quick Notes · Authorized Lock Screen.",
            style = MaterialTheme.typography.bodyMedium,
            color = hud.subtleText
        )
    }
}
