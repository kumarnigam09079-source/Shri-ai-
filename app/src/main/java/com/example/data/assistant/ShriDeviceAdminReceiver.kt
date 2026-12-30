package com.example.data.assistant

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

private const val TAG = "ShriDeviceAdmin"

/**
 * Opt-in DeviceAdminReceiver used strictly for the authorized "Lock screen" voice command.
 * SHRI AI only requests <force-lock /> and never enables device locking without user consent.
 */
class ShriDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        Log.d(TAG, "SHRI AI Lock Screen Device Admin enabled by user")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Log.d(TAG, "SHRI AI Lock Screen Device Admin disabled by user")
    }
}
