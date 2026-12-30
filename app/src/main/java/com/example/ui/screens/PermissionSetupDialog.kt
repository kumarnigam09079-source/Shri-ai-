package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.assistant.RecentCallEntry
import com.example.ui.PendingPhoneCall
import com.example.ui.PermissionSnapshot
import com.example.ui.theme.ShriTheme

@Composable
fun PermissionSetupDialog(
    permissions: PermissionSnapshot,
    onDismiss: () -> Unit,
    onRequestMicrophone: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestPhonePermissions: () -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenNotificationListener: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit = {},
    onRequestContactsOnly: () -> Unit = onRequestPhonePermissions,
    onRequestCallPhoneOnly: () -> Unit = onRequestPhonePermissions,
    onRequestPhoneStateOnly: () -> Unit = onRequestPhonePermissions
) {
    val hud = ShriTheme.hud
    data class PermItem(
        val title: String,
        val detail: String,
        val granted: Boolean,
        val actionLabel: String,
        val onAction: () -> Unit
    )

    val items = listOf(
        PermItem("Microphone", "Silent always-on wake word & voice commands", permissions.microphoneGranted, "Grant", onRequestMicrophone),
        PermItem("Display Over Other Apps", "Show floating Siri-style popup over YouTube, Instagram & apps", permissions.overlayGranted, "Grant", onOpenOverlaySettings),
        PermItem("Contacts (Offline Search)", "Find saved names like Mummy or Papa offline", permissions.contactsGranted, "Grant", onRequestContactsOnly),
        PermItem("Direct Calling (ACTION_CALL)", "Place outgoing calls directly after you confirm", permissions.callPhoneGranted, "Grant", onRequestCallPhoneOnly),
        PermItem("Phone State (Optional)", "Only needed for dual-SIM selection & signal status", permissions.phoneStateGranted, "Grant", onRequestPhoneStateOnly),
        PermItem("Call Log & Answer Calls", "Optional for redial, recent calls & voice answer/reject", permissions.callLogGranted && permissions.answerCallsGranted, "Grant", onRequestPhonePermissions),
        PermItem("Notifications", "Reminders & silent persistent wake indicator", permissions.notificationsGranted, "Grant", onRequestNotifications),
        PermItem("Default Dialer Role", "Optional for enhanced Telecom call management", permissions.isDefaultDialer, "Set Role", onRequestDefaultDialer),
        PermItem("Accessibility Service", "Explicit gesture scroll for Reels & Shorts", permissions.accessibilityEnabled, "Enable", onOpenAccessibility),
        PermItem("Notification Access", "Read notifications (hidden while locked)", permissions.notificationListenerEnabled, "Enable", onOpenNotificationListener),
        PermItem("Device Admin (Screen Lock)", "Optional for authorized 'Lock screen' command", permissions.deviceAdminActive, "Authorize", onRequestDeviceAdmin),
        PermItem("Battery Optimization", "Prevent Android Doze from pausing wake service", false, "Open", onOpenBatterySettings)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Security, contentDescription = null, tint = hud.cyanGlow)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Permission Setup")
            }
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            ) {
                items(items) { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = hud.glassSurface,
                        border = BorderStroke(
                            1.dp,
                            if (item.granted) hud.onlineDot.copy(alpha = 0.55f) else hud.glassBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = if (item.granted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (item.granted) hud.onlineDot else hud.warningColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.detail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = hud.subtleText
                                    )
                                }
                            }
                            if (!item.granted) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Button(
                                    onClick = item.onAction,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = hud.purpleGlow,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(item.actionLabel, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("permissions_dialog_close")) {
                Text("Done", color = hud.cyanGlow)
            }
        }
    )
}

@Composable
fun RecentCallsDialog(
    calls: List<RecentCallEntry>,
    onDismiss: () -> Unit,
    onSelectCall: (String, String) -> Unit
) {
    val hud = ShriTheme.hud
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Call, contentDescription = null, tint = hud.cyanGlow)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Recent Calls")
            }
        },
        text = {
            if (calls.isEmpty()) {
                Text("No recent calls found.", color = hud.subtleText)
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(calls) { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = hud.glassSurface,
                            border = BorderStroke(1.dp, hud.glassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCall(entry.name, entry.number) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${entry.typeLabel} · ${entry.formattedTime()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = hud.subtleText
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.Call,
                                    contentDescription = "Call ${entry.name}",
                                    tint = hud.cyanGlow,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = hud.cyanGlow) }
        }
    )
}

@Composable
fun ConfirmCallDialog(
    pending: PendingPhoneCall,
    onSelectMatch: (Int) -> Unit,
    onSelectSim: (Int) -> Unit,
    onConfirmDirectCall: () -> Unit,
    onConfirmOpenDialer: () -> Unit,
    onDismiss: () -> Unit
) {
    val hud = ShriTheme.hud
    val selected = pending.selectedMatch
    val canCallNow = pending.simWarning == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Call, contentDescription = null, tint = hud.cyanGlow)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Confirm Offline SIM Call")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = hud.glassSurface,
                    border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = selected.labelWithType,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selected.phoneNumber,
                            style = MaterialTheme.typography.bodyMedium,
                            color = hud.cyanGlow
                        )
                        if (!pending.hasCallPhonePermission) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Grant 'Call Phone' permission for instant SIM dialing, or tap Dialer.",
                                style = MaterialTheme.typography.labelSmall,
                                color = hud.subtleText
                            )
                        }
                    }
                }

                if (pending.matches.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Multiple contacts match — choose one:",
                            style = MaterialTheme.typography.labelMedium,
                            color = hud.cyanGlow,
                            fontWeight = FontWeight.SemiBold
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            pending.matches.forEachIndexed { idx, match ->
                                val isSel = idx == pending.selectedMatchIndex
                                Surface(
                                    onClick = { onSelectMatch(idx) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSel) hud.cyanGlow.copy(alpha = 0.16f) else hud.glassSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSel) hud.cyanGlow else hud.glassBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("confirm_call_match_$idx")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${idx + 1}. ${match.labelWithType}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSel) hud.cyanGlow else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = match.phoneNumber,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = hud.subtleText
                                            )
                                        }
                                        if (isSel) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = hud.cyanGlow,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (pending.simOptions.size >= 2) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Choose SIM card",
                            style = MaterialTheme.typography.labelMedium,
                            color = hud.subtleText
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            pending.simOptions.forEachIndexed { idx, sim ->
                                val isSel = idx == pending.selectedSimIndex
                                FilterChip(
                                    selected = isSel,
                                    onClick = { onSelectSim(idx) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.SimCard,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text(sim.displayLabel, maxLines = 1) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = hud.purpleGlow.copy(alpha = 0.24f),
                                        selectedLabelColor = hud.purpleGlow
                                    ),
                                    modifier = Modifier.height(48.dp)
                                )
                            }
                        }
                    }
                } else if (pending.simOptions.size == 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.SimCard,
                            contentDescription = null,
                            tint = hud.purpleGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Using ${pending.simOptions.first().displayLabel} (Cellular)",
                            style = MaterialTheme.typography.labelSmall,
                            color = hud.subtleText
                        )
                    }
                }

                if (pending.simWarning != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = hud.warningColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, hud.warningColor.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = hud.warningColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = pending.simWarning,
                                style = MaterialTheme.typography.labelSmall,
                                color = hud.warningColor
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDirectCall,
                enabled = canCallNow,
                colors = ButtonDefaults.buttonColors(
                    containerColor = hud.onlineDot,
                    contentColor = Color(0xFF030712)
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("confirm_call_now_button")
            ) {
                Text(if (pending.hasCallPhonePermission) "Call Now" else "Allow & Call")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp).testTag("confirm_call_cancel_button")
                ) {
                    Text("Cancel")
                }
                TextButton(
                    onClick = onConfirmOpenDialer,
                    modifier = Modifier.height(48.dp).testTag("confirm_call_dialer_button")
                ) {
                    Text("Dialer", color = hud.cyanGlow)
                }
            }
        }
    )
}

@Composable
fun SinglePermissionPromptDialog(
    title: String,
    explanation: String,
    settingsSteps: String,
    isDeniedGuidance: Boolean,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val hud = ShriTheme.hud
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isDeniedGuidance) Icons.Filled.WarningAmber else Icons.Filled.Security,
                    contentDescription = null,
                    tint = if (isDeniedGuidance) hud.warningColor else hud.cyanGlow
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(title)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = explanation,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (isDeniedGuidance) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = hud.warningColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, hud.warningColor.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = settingsSteps,
                            style = MaterialTheme.typography.labelSmall,
                            color = hud.warningColor,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isDeniedGuidance) {
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hud.cyanGlow,
                        contentColor = Color(0xFF030712)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("permission_prompt_open_settings")
                ) {
                    Text("Open Settings")
                }
            } else {
                Button(
                    onClick = onAllow,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hud.purpleGlow,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("permission_prompt_allow")
                ) {
                    Text("Continue")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("permission_prompt_dismiss")
            ) {
                Text("Not Now")
            }
        }
    )
}
