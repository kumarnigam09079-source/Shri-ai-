package com.example

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import java.util.UUID

private const val TAG = "AppCheckInit"

// Firebase App Check debug contract keys — do not rename.
internal const val APP_CHECK_DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
internal const val APP_CHECK_DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
internal const val APP_CHECK_DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val APP_CHECK_DEBUG_SOURCE_KEY = "shri_ai_appcheck_debug_source"
private const val SOURCE_LAUNCH = "launch"
private const val SOURCE_DEVICE = "device"

internal object AppCheckProviderInstaller {
    fun providerDisplayName(): String = "Debug Provider"

    fun debugStoreName(persistenceKey: String): String =
        "$APP_CHECK_DEBUG_STORE_PREFIX$persistenceKey"

    fun syncLaunchTokenIfPresent(context: Context, app: FirebaseApp, intent: Intent?): Boolean {
        val launchToken = intent?.getStringExtra(APP_CHECK_DEBUG_TOKEN_EXTRA)?.trim()
        if (launchToken.isNullOrEmpty()) return false
        return try {
            val appContext = context.applicationContext ?: context
            val prefs = appContext.getSharedPreferences(
                debugStoreName(app.persistenceKey),
                Context.MODE_PRIVATE
            )
            // CRITICAL: commit() writes synchronously before DebugAppCheckProviderFactory reads it.
            val committed = prefs.edit()
                .putString(APP_CHECK_DEBUG_SECRET_KEY, launchToken)
                .putString(APP_CHECK_DEBUG_SOURCE_KEY, SOURCE_LAUNCH)
                .commit()
            Log.d(
                TAG,
                "App Check launch debug token synchronized (committed=$committed, suffix=...${launchToken.takeLast(4)})."
            )
            committed
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist App Check launch debug token", e)
            false
        }
    }

    private fun readOrCreateDeviceDebugToken(context: Context, app: FirebaseApp): Pair<String, Boolean> {
        val appContext = context.applicationContext ?: context
        val prefs = appContext.getSharedPreferences(
            debugStoreName(app.persistenceKey),
            Context.MODE_PRIVATE
        )
        val existing = prefs.getString(APP_CHECK_DEBUG_SECRET_KEY, null)?.trim()
        val isFromLaunch = prefs.getString(APP_CHECK_DEBUG_SOURCE_KEY, null) == SOURCE_LAUNCH

        if (!existing.isNullOrEmpty()) {
            return existing to isFromLaunch
        }

        // No token exists yet on this device: generate a real random UUID v4 (never hardcoded)
        // and persist it synchronously before DebugAppCheckProviderFactory initializes.
        val generated = UUID.randomUUID().toString()
        prefs.edit()
            .putString(APP_CHECK_DEBUG_SECRET_KEY, generated)
            .putString(APP_CHECK_DEBUG_SOURCE_KEY, SOURCE_DEVICE)
            .commit()
        return generated to false
    }

    fun install(context: Context, app: FirebaseApp, intent: Intent?): AppCheckInstallOutcome {
        val tokenUpdated = syncLaunchTokenIfPresent(context, app, intent)
        val (activeToken, isLaunchSource) = readOrCreateDeviceDebugToken(context, app)

        if (!AppCheckStatus.isInstalled()) {
            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
        }

        return if (isLaunchSource || tokenUpdated) {
            Log.d(
                TAG,
                "DebugAppCheckProviderFactory active with launch debug token (suffix=...${activeToken.takeLast(4)})."
            )
            AppCheckInstallOutcome(
                providerName = providerDisplayName(),
                detail = if (tokenUpdated) {
                    "Debug provider active with launch debug token."
                } else {
                    "Debug provider active using cached launch debug token."
                },
                isReady = true,
                debugToken = null
            )
        } else {
            // Only log the raw token in DEBUG builds when it was generated on this device
            // (never logged for launch tokens or in release builds).
            Log.d(
                TAG,
                "Register this App Check debug token in Firebase Console " +
                    "(App Check > Apps > Manage debug tokens): $activeToken"
            )
            AppCheckInstallOutcome(
                providerName = providerDisplayName(),
                detail = "Register this device's debug token in Firebase Console > App Check > Apps > Manage debug tokens to enable Online AI on this debug APK.",
                isReady = true,
                debugToken = activeToken
            )
        }
    }
}
