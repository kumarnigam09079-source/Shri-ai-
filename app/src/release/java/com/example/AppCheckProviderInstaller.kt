package com.example

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

private const val TAG = "AppCheckInit"

/**
 * Production RELEASE App Check provider.
 * Strictly uses Google Play Integrity with zero debug SDK or debug token logic included.
 */
internal object AppCheckProviderInstaller {
    fun providerDisplayName(): String = "Play Integrity"

    fun debugStoreName(persistenceKey: String): String =
        "com.google.firebase.appcheck.debug.store.$persistenceKey"

    fun syncLaunchTokenIfPresent(context: Context, app: FirebaseApp, intent: Intent?): Boolean = false

    fun install(context: Context, app: FirebaseApp, intent: Intent?): AppCheckInstallOutcome {
        if (!AppCheckStatus.isInstalled()) {
            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "PlayIntegrityAppCheckProviderFactory installed for release build.")
        }
        return AppCheckInstallOutcome(
            providerName = providerDisplayName(),
            detail = "Production Play Integrity App Check enabled.",
            isReady = true,
            debugToken = null
        )
    }
}
