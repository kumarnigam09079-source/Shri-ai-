package com.example.ui

import com.example.data.assistant.RecentCallEntry
import com.example.data.assistant.SimNetworkStatus
import com.example.data.assistant.SystemControlSnapshot
import com.example.data.assistant.WakeEngineStatus

data class PermissionSnapshot(
    val microphoneGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val contactsGranted: Boolean = false,
    val callLogGranted: Boolean = false,
    val phoneStateGranted: Boolean = false,
    val callPhoneGranted: Boolean = false,
    val answerCallsGranted: Boolean = false,
    val isDefaultDialer: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val deviceAdminActive: Boolean = false,
    val overlayGranted: Boolean = false
)

data class ControlCenterState(
    val isEffectiveOnline: Boolean = true,
    val isOfflineModeForced: Boolean = false,
    val isDeviceLocked: Boolean = false,
    val isTorchOn: Boolean = false,
    val isDarkTheme: Boolean = true,
    val isSpeakerOn: Boolean = false,
    val isCallMicMuted: Boolean = false,
    val simStatus: SimNetworkStatus = SimNetworkStatus(),
    val wakeEngineStatus: WakeEngineStatus = WakeEngineStatus(),
    val systemControls: SystemControlSnapshot = SystemControlSnapshot(),
    val recentCalls: List<RecentCallEntry> = emptyList(),
    val showRecentCallsDialog: Boolean = false,
    val permissions: PermissionSnapshot = PermissionSnapshot()
)
