package com.example

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "AppCheckInit"

data class AppCheckDiagnostic(
    val providerName: String = "Initializing",
    val isReady: Boolean = false,
    val detail: String = "Configuring Firebase App Check...",
    val debugToken: String? = null
)

internal data class AppCheckInstallOutcome(
    val providerName: String,
    val detail: String,
    val isReady: Boolean,
    val debugToken: String? = null
)

object AppCheckStatus {
    private val lock = Any()

    @Volatile
    private var factoryInstalled = false

    @Volatile
    private var lastInstalledProvider: String = "Initializing"

    @Volatile
    private var lastDeviceDebugToken: String? = null

    private val _diagnostic = MutableStateFlow(AppCheckDiagnostic())
    val diagnostic: StateFlow<AppCheckDiagnostic> = _diagnostic.asStateFlow()

    internal fun isInstalled(): Boolean = factoryInstalled

    internal fun lock(): Any = lock

    internal fun markInstalled(
        providerName: String,
        detail: String,
        isReady: Boolean = true,
        debugToken: String? = null
    ) {
        factoryInstalled = true
        lastInstalledProvider = providerName
        lastDeviceDebugToken = debugToken
        _diagnostic.value = AppCheckDiagnostic(
            providerName = providerName,
            isReady = isReady,
            detail = detail,
            debugToken = debugToken
        )
    }

    internal fun markError(providerName: String, detail: String) {
        _diagnostic.value = AppCheckDiagnostic(
            providerName = providerName,
            isReady = false,
            detail = detail,
            debugToken = lastDeviceDebugToken
        )
    }

    fun markRuntimeSuccess() {
        if (factoryInstalled && !_diagnostic.value.isReady) {
            _diagnostic.value = AppCheckDiagnostic(
                providerName = lastInstalledProvider,
                isReady = true,
                detail = "Verified and active for online AI.",
                debugToken = lastDeviceDebugToken
            )
        }
    }

    fun markRuntimeFailure(detail: String) {
        val provider = if (lastInstalledProvider == "Initializing") {
            AppCheckProviderInstaller.providerDisplayName()
        } else {
            lastInstalledProvider
        }
        _diagnostic.value = AppCheckDiagnostic(
            providerName = provider,
            isReady = false,
            detail = detail,
            debugToken = lastDeviceDebugToken
        )
    }

    internal fun resetForTesting() {
        synchronized(lock) {
            factoryInstalled = false
            lastInstalledProvider = "Initializing"
            lastDeviceDebugToken = null
            _diagnostic.value = AppCheckDiagnostic()
        }
    }
}

private fun resolveFirebaseApp(context: Context): FirebaseApp? {
    return try {
        val appContext = context.applicationContext ?: context
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        } else {
            FirebaseApp.getInstance()
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize or retrieve FirebaseApp", e)
        null
    }
}

internal fun appCheckDebugStoreName(persistenceKey: String): String =
    AppCheckProviderInstaller.debugStoreName(persistenceKey)

fun syncAppCheckDebugTokenIfPresent(context: Context, intent: Intent?): Boolean {
    val app = resolveFirebaseApp(context) ?: return false
    return AppCheckProviderInstaller.syncLaunchTokenIfPresent(context, app, intent)
}

/**
 * Ensures Firebase App Check is installed when background entry points (such as HeyShriWakeService
 * after a device reboot) call Firebase AI before MainActivity has opened in the current process.
 * Never call this from Application.onCreate().
 */
fun ensureAppCheckConfiguredIfNeeded(context: Context) {
    if (AppCheckStatus.isInstalled()) return
    configureAppCheck(context, intent = null)
}

/**
 * Initializes FirebaseApp and installs the build-type-appropriate App Check provider:
 * - DEBUG builds: DebugAppCheckProviderFactory (from src/debug) with synchronous token persistence
 * - RELEASE builds: PlayIntegrityAppCheckProviderFactory (from src/release) with no debug SDK
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    synchronized(AppCheckStatus.lock()) {
        val provider = AppCheckProviderInstaller.providerDisplayName()
        try {
            val appContext = context.applicationContext ?: context
            val app = resolveFirebaseApp(appContext)
            if (app == null) {
                AppCheckStatus.markError(
                    providerName = provider,
                    detail = "Firebase configuration could not be loaded. Offline commands remain available."
                )
                return
            }

            val outcome = AppCheckProviderInstaller.install(appContext, app, intent)
            AppCheckStatus.markInstalled(
                providerName = outcome.providerName,
                detail = outcome.detail,
                isReady = outcome.isReady,
                debugToken = outcome.debugToken
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Firebase App Check ($provider)", e)
            AppCheckStatus.markError(
                providerName = provider,
                detail = "Initialization failed: ${e.localizedMessage ?: "unknown error"}"
            )
        }
    }
}
