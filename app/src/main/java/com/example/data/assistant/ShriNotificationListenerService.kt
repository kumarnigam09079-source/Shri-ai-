package com.example.data.assistant

import android.app.KeyguardManager
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "ShriNotificationSvc"

data class NotificationSummary(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTimeMillis: Long,
    val isCallCategory: Boolean
)

/**
 * Explicit user-authorized NotificationListenerService.
 * Strictly respects Android lock screen security: private message contents are NEVER read aloud
 * when KeyguardManager.isKeyguardLocked is true — only non-sensitive incoming call announcements.
 */
class ShriNotificationListenerService : NotificationListenerService() {
    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _recentNotifications = MutableStateFlow<List<NotificationSummary>>(emptyList())
        val recentNotifications: StateFlow<List<NotificationSummary>> = _recentNotifications.asStateFlow()

        fun isAccessGranted(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val expected = ComponentName(context, ShriNotificationListenerService::class.java).flattenToString()
            return flat.contains(expected) || _isConnected.value
        }

        fun buildReadableSummary(context: Context): String {
            if (!isAccessGranted(context)) {
                return "Notification Access is not enabled yet. Enable it in Permission Setup to let SHRI read notifications."
            }
            val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            val locked = keyguard.isKeyguardLocked
            val list = _recentNotifications.value

            if (locked) {
                val calls = list.filter { it.isCallCategory }
                return if (calls.isNotEmpty()) {
                    "Your phone is locked, so private notifications are hidden. Latest call alert: ${calls.first().title}."
                } else {
                    "Your phone is locked. Please unlock your device with your PIN, password, or biometrics to read private notifications."
                }
            }

            if (list.isEmpty()) {
                return "You have no recent notifications right now."
            }
            val top = list.take(5)
            return "Here are your latest notifications: " + top.joinToString(". ") { item ->
                if (item.text.isNotBlank()) "${item.appLabel}: ${item.title} — ${item.text}"
                else "${item.appLabel}: ${item.title}"
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        Log.d(TAG, "SHRI AI NotificationListenerService connected")
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == packageName) return
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val isCall = notification.category == Notification.CATEGORY_CALL
        val appLabel = try {
            val info = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            sbn.packageName.substringAfterLast('.')
        }

        val entry = NotificationSummary(
            packageName = sbn.packageName,
            appLabel = appLabel,
            title = title,
            text = text.take(120),
            postTimeMillis = sbn.postTime,
            isCallCategory = isCall
        )
        val updated = (listOf(entry) + _recentNotifications.value.filterNot {
            it.packageName == entry.packageName && it.title == entry.title
        }).take(10)
        _recentNotifications.value = updated
    }
}
