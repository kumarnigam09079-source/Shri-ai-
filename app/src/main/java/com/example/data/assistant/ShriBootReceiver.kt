package com.example.data.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "ShriBootReceiver"

/**
 * Attempts graceful recovery of hands-free wake-word listening after device reboot or app update,
 * strictly respecting Android 14-16 background microphone foreground-service restrictions.
 */
class ShriBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = PreferencesRepository(appContext).preferences.first()
                if (prefs.wakeWordEnabled && OfflineWakeWordEngine.hasMicPermission(appContext)) {
                    val started = HeyShriWakeService.start(appContext, prefs.language.speechLocaleTag)
                    if (!started) {
                        Log.i(TAG, "Android blocked wake service restart on $action; user can reopen SHRI AI once.")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Boot recovery skipped safely", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
