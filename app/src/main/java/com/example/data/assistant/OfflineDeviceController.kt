package com.example.data.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

private const val TAG = "OfflineDeviceController"

enum class DeviceSettingTarget {
    WIFI,
    BLUETOOTH,
    HOTSPOT,
    MOBILE_DATA,
    AIRPLANE_MODE,
    BATTERY_SAVER,
    DND_ACCESS,
    LOCATION,
    SCREEN_RECORD,
    DISPLAY,
    SOUND,
    BATTERY,
    ACCESSIBILITY,
    NOTIFICATION_LISTENER,
    SETTINGS
}

enum class VolumeAction {
    UP,
    DOWN,
    MAX,
    MUTE,
    UNMUTE,
    SET_PERCENT
}

enum class RingerModeAction(val label: String) {
    NORMAL("Normal"),
    VIBRATE("Vibrate"),
    SILENT("Silent")
}

data class SystemControlSnapshot(
    val isBluetoothOn: Boolean? = null,
    val isWifiOn: Boolean? = null,
    val isMobileDataActive: Boolean = false,
    val isAirplaneModeOn: Boolean = false,
    val isTorchOn: Boolean = false,
    val isBatterySaverOn: Boolean = false,
    val isDndOn: Boolean = false,
    val hasDndAccess: Boolean = false,
    val isLocationOn: Boolean = false,
    val ringerMode: RingerModeAction = RingerModeAction.NORMAL,
    val isSystemDarkTheme: Boolean = false,
    val hasBluetoothConnectPermission: Boolean = false,
    val hasAccessibilityForScreenshot: Boolean = false
)

data class SystemControlActionResult(
    val succeeded: Boolean,
    val openedSystemUi: Boolean = false,
    val message: String,
    val badge: String,
    val confirmationIntent: Intent? = null,
    val missingRuntimePermission: String? = null
)

class OfflineDeviceController(context: Context) {
    private val appContext = context.applicationContext

    @Volatile
    private var torchEnabled = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            torchEnabled = enabled
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            torchEnabled = false
        }
    }

    init {
        runCatching {
            val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cameraManager.registerTorchCallback(torchCallback, null)
        }
    }

    private val devicePolicyManager: DevicePolicyManager by lazy {
        appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    }

    private val adminComponent: ComponentName by lazy {
        ComponentName(appContext, ShriDeviceAdminReceiver::class.java)
    }

    private val knownAppPackages = mapOf(
        "instagram" to "com.instagram.android",
        "insta" to "com.instagram.android",
        "youtube" to "com.google.android.youtube",
        "whatsapp" to "com.whatsapp",
        "chrome" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "settings" to "com.android.settings"
    )

    private val knownAppFallbacks = mapOf(
        "instagram" to "https://www.instagram.com",
        "youtube" to "https://www.youtube.com"
    )

    fun isKeyguardLocked(): Boolean {
        return try {
            val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.isKeyguardLocked
        } catch (_: Exception) {
            false
        }
    }

    fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun isBluetoothEnabled(): Boolean? {
        return try {
            val bm = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothConnectPermission()) {
                // On API 31+ adapter.isEnabled requires BLUETOOTH_CONNECT on strict builds
                runCatching { adapter.isEnabled }.getOrNull()
            } else {
                adapter.isEnabled
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun isWifiEnabled(): Boolean? {
        return try {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wm?.isWifiEnabled
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun isMobileDataActive(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        } catch (_: Exception) {
            false
        }
    }

    fun isAirplaneModeOn(): Boolean {
        return try {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.AIRPLANE_MODE_ON,
                0
            ) != 0
        } catch (_: Exception) {
            false
        }
    }

    fun isBatterySaverOn(): Boolean {
        return try {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }
    }

    fun hasDndPolicyAccess(): Boolean {
        return try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.isNotificationPolicyAccessGranted == true
        } catch (_: Exception) {
            false
        }
    }

    fun isDndEnabled(): Boolean {
        return try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        } catch (_: Exception) {
            false
        }
    }

    fun isLocationEnabled(): Boolean {
        return try {
            val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm.isLocationEnabled
            } else {
                @Suppress("DEPRECATION")
                Settings.Secure.getInt(
                    appContext.contentResolver,
                    Settings.Secure.LOCATION_MODE,
                    Settings.Secure.LOCATION_MODE_OFF
                ) != Settings.Secure.LOCATION_MODE_OFF
            }
        } catch (_: Exception) {
            false
        }
    }

    fun getCurrentRingerMode(): RingerModeAction {
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return RingerModeAction.NORMAL
            when (audio.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> RingerModeAction.SILENT
                AudioManager.RINGER_MODE_VIBRATE -> RingerModeAction.VIBRATE
                else -> RingerModeAction.NORMAL
            }
        } catch (_: Exception) {
            RingerModeAction.NORMAL
        }
    }

    fun isSystemDarkThemeActive(): Boolean {
        val mask = appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    fun readSystemControlSnapshot(): SystemControlSnapshot {
        return SystemControlSnapshot(
            isBluetoothOn = isBluetoothEnabled(),
            isWifiOn = isWifiEnabled(),
            isMobileDataActive = isMobileDataActive(),
            isAirplaneModeOn = isAirplaneModeOn(),
            isTorchOn = torchEnabled,
            isBatterySaverOn = isBatterySaverOn(),
            isDndOn = isDndEnabled(),
            hasDndAccess = hasDndPolicyAccess(),
            isLocationOn = isLocationEnabled(),
            ringerMode = getCurrentRingerMode(),
            isSystemDarkTheme = isSystemDarkThemeActive(),
            hasBluetoothConnectPermission = hasBluetoothConnectPermission(),
            hasAccessibilityForScreenshot = ShriAccessibilityService.isEnabledInSettings(appContext)
        )
    }

    /**
     * Handles connectivity/system targets strictly using official Android 16 APIs.
     * Never silently fakes success for restricted OS controls.
     */
    fun handleConnectivityOrSystemControl(
        target: DeviceSettingTarget,
        requestedEnabled: Boolean?
    ): SystemControlActionResult {
        return when (target) {
            DeviceSettingTarget.BLUETOOTH -> handleBluetoothControl(requestedEnabled)
            DeviceSettingTarget.WIFI -> handleWifiControl(requestedEnabled)
            DeviceSettingTarget.MOBILE_DATA -> handleMobileDataControl(requestedEnabled)
            DeviceSettingTarget.HOTSPOT -> handleHotspotControl(requestedEnabled)
            DeviceSettingTarget.AIRPLANE_MODE -> handleAirplaneModeControl(requestedEnabled)
            DeviceSettingTarget.BATTERY_SAVER -> handleBatterySaverControl(requestedEnabled)
            DeviceSettingTarget.LOCATION -> handleLocationControl(requestedEnabled)
            DeviceSettingTarget.DND_ACCESS -> {
                val ok = openDeviceSetting(DeviceSettingTarget.DND_ACCESS)
                SystemControlActionResult(
                    succeeded = false,
                    openedSystemUi = ok,
                    message = if (ok) "Opened Do Not Disturb access settings. Allow SHRI AI to toggle DND or Silent mode."
                    else "Could not open Do Not Disturb access settings.",
                    badge = "DND Access"
                )
            }
            DeviceSettingTarget.SCREEN_RECORD -> SystemControlActionResult(
                succeeded = false,
                openedSystemUi = false,
                message = "Android requires your manual confirmation for Screen Recording. Swipe down Quick Settings twice and tap 'Screen record' to start.",
                badge = "Screen Record"
            )
            else -> {
                val ok = openDeviceSetting(target)
                SystemControlActionResult(
                    succeeded = false,
                    openedSystemUi = ok,
                    message = if (ok) "Opened system settings." else "Could not open system settings on this device.",
                    badge = "Settings"
                )
            }
        }
    }

    private fun handleBluetoothControl(requestedEnabled: Boolean?): SystemControlActionResult {
        val current = isBluetoothEnabled()
        if (requestedEnabled != null && current == requestedEnabled) {
            return SystemControlActionResult(
                succeeded = true,
                message = if (current) "Bluetooth is already ON." else "Bluetooth is already OFF.",
                badge = "Bluetooth"
            )
        }
        // On Android 12–16, apps can ask the user to turn Bluetooth ON via official ACTION_REQUEST_ENABLE.
        // Turning Bluetooth OFF requires user interaction in Android Bluetooth Settings.
        if (requestedEnabled == true) {
            val bm = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            if (bm?.adapter == null) {
                return SystemControlActionResult(
                    succeeded = false,
                    message = "Bluetooth hardware is not available on this device.",
                    badge = "Bluetooth"
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothConnectPermission()) {
                val opened = openDeviceSetting(DeviceSettingTarget.BLUETOOTH)
                return SystemControlActionResult(
                    succeeded = false,
                    openedSystemUi = opened,
                    missingRuntimePermission = Manifest.permission.BLUETOOTH_CONNECT,
                    message = "Bluetooth confirmation needs Nearby Devices permission. Grant it or switch Bluetooth ON in the opened settings screen.",
                    badge = "Bluetooth"
                )
            }
            val enableIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            return SystemControlActionResult(
                succeeded = false,
                openedSystemUi = true,
                confirmationIntent = enableIntent,
                message = "Please tap Allow in Android's dialog to turn Bluetooth ON.",
                badge = "Bluetooth"
            )
        }
        val opened = openDeviceSetting(DeviceSettingTarget.BLUETOOTH)
        val stateNote = when (current) {
            true -> " Currently ON."
            false -> " Currently OFF."
            null -> ""
        }
        return SystemControlActionResult(
            succeeded = false,
            openedSystemUi = opened,
            message = if (opened) {
                "Android 16 restricts apps from switching Bluetooth directly.$stateNote Toggle Bluetooth in the opened Settings screen."
            } else {
                "Could not open Bluetooth Settings on this device."
            },
            badge = "Bluetooth"
        )
    }

    private fun handleWifiControl(requestedEnabled: Boolean?): SystemControlActionResult {
        val current = isWifiEnabled()
        if (requestedEnabled != null && current == requestedEnabled) {
            return SystemControlActionResult(
                succeeded = true,
                message = if (current) "Wi-Fi is already ON." else "Wi-Fi is already OFF.",
                badge = "Wi-Fi"
            )
        }
        val opened = openWifiPanelOrSettings()
        val stateNote = when (current) {
            true -> " Currently ON."
            false -> " Currently OFF."
            null -> ""
        }
        return SystemControlActionResult(
            succeeded = false,
            openedSystemUi = opened,
            message = if (opened) {
                "Android does not allow apps to toggle Wi-Fi silently.$stateNote Use the opened Wi-Fi panel to switch it ${requestedEnabledLabel(requestedEnabled)}."
            } else {
                "Could not open Wi-Fi panel on this device."
            },
            badge = "Wi-Fi"
        )
    }

    private fun handleMobileDataControl(requestedEnabled: Boolean?): SystemControlActionResult {
        val active = isMobileDataActive()
        val opened = openMobileDataPanelOrSettings()
        val stateNote = if (active) " Mobile data connection is currently active." else " Mobile data is not currently active."
        return SystemControlActionResult(
            succeeded = false,
            openedSystemUi = opened,
            message = if (opened) {
                "Android restricts normal apps from changing Mobile Data directly.$stateNote Toggle it in the opened Internet/Data settings."
            } else {
                "Could not open Mobile Data settings on this device."
            },
            badge = "Mobile Data"
        )
    }

    private fun handleHotspotControl(requestedEnabled: Boolean?): SystemControlActionResult {
        val opened = openDeviceSetting(DeviceSettingTarget.HOTSPOT)
        return SystemControlActionResult(
            succeeded = false,
            openedSystemUi = opened,
            message = if (opened) {
                "Android requires manual confirmation to turn Hotspot ${requestedEnabledLabel(requestedEnabled)}. Toggle it in the opened Hotspot & Tethering screen."
            } else {
                "Could not open Hotspot settings on this device."
            },
            badge = "Hotspot"
        )
    }

    private fun handleAirplaneModeControl(requestedEnabled: Boolean?): SystemControlActionResult {
        val current = isAirplaneModeOn()
        if (requestedEnabled != null && current == requestedEnabled) {
            return SystemControlActionResult(
                succeeded = true,
                message = if (current) "Airplane Mode is already ON." else "Airplane Mode is already OFF.",
                badge = "Airplane Mode"
            )
        }
        val opened = openDeviceSetting(DeviceSettingTarget.AIRPLANE_MODE)
        return SystemControlActionResult(
            succeeded = false,
            openedSystemUi = opened,
            message = if (opened) {
                "Android restricts apps from toggling Airplane Mode directly. Currently ${if (current) "ON" else "OFF"}. Switch it in the opened settings screen."
            } else {
                "Could not open Airplane Mode settings on this device."
            },
            badge = "Airplane Mode"
        )
    }

    private fun handleBatterySaverControl(requestedEnabled: Boolean?): SystemControlActionResult {
        val current = isBatterySaverOn()
        if (requestedEnabled != null && current == requestedEnabled) {
            return SystemControlActionResult(
                succeeded = true,
                message = if (current) "Battery Saver is already ON." else "Battery Saver is already OFF.",
                badge = "Battery Saver"
            )
        }
        val opened = openDeviceSetting(DeviceSettingTarget.BATTERY_SAVER)
        return SystemControlActionResult(
            succeeded = false,
            openedSystemUi = opened,
            message = if (opened) {
                "Android requires toggling Battery Saver in system settings. Currently ${if (current) "ON" else "OFF"}."
            } else {
                "Could not open Battery Saver settings on this device."
            },
            badge = "Battery Saver"
        )
    }

    private fun handleLocationControl(requestedEnabled: Boolean?): SystemControlActionResult {
        val current = isLocationEnabled()
        if (requestedEnabled != null && current == requestedEnabled) {
            return SystemControlActionResult(
                succeeded = true,
                message = if (current) "Location is already ON." else "Location is already OFF.",
                badge = "Location"
            )
        }
        val opened = openDeviceSetting(DeviceSettingTarget.LOCATION)
        return SystemControlActionResult(
            succeeded = false,
            openedSystemUi = opened,
            message = if (opened) {
                "Android restricts apps from changing Location directly. Currently ${if (current) "ON" else "OFF"}. Toggle it in the opened Location settings."
            } else {
                "Could not open Location settings on this device."
            },
            badge = "Location"
        )
    }

    fun setDoNotDisturb(enabled: Boolean): SystemControlActionResult {
        return try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.isNotificationPolicyAccessGranted) {
                val opened = openDeviceSetting(DeviceSettingTarget.DND_ACCESS)
                return SystemControlActionResult(
                    succeeded = false,
                    openedSystemUi = opened,
                    message = if (opened) {
                        "Grant Do Not Disturb access to SHRI AI in the opened settings so it can turn DND ${if (enabled) "ON" else "OFF"}."
                    } else {
                        "Do Not Disturb access is required to change DND mode."
                    },
                    badge = "DND Access"
                )
            }
            val filter = if (enabled) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            nm.setInterruptionFilter(filter)
            val actualOn = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
            if (actualOn == enabled) {
                SystemControlActionResult(
                    succeeded = true,
                    message = if (actualOn) "Do Not Disturb turned ON." else "Do Not Disturb turned OFF.",
                    badge = "DND"
                )
            } else {
                SystemControlActionResult(
                    succeeded = false,
                    message = "Android did not change Do Not Disturb mode. Check your DND settings.",
                    badge = "DND"
                )
            }
        } catch (se: SecurityException) {
            val opened = openDeviceSetting(DeviceSettingTarget.DND_ACCESS)
            SystemControlActionResult(
                succeeded = false,
                openedSystemUi = opened,
                message = "Do Not Disturb access is blocked. Allow SHRI AI in Do Not Disturb settings.",
                badge = "DND Access"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to change Do Not Disturb", e)
            SystemControlActionResult(
                succeeded = false,
                message = "Could not change Do Not Disturb on this device.",
                badge = "DND"
            )
        }
    }

    fun setRingerMode(mode: RingerModeAction): SystemControlActionResult {
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (mode == RingerModeAction.SILENT && !nm.isNotificationPolicyAccessGranted) {
                val opened = openDeviceSetting(DeviceSettingTarget.DND_ACCESS)
                return SystemControlActionResult(
                    succeeded = false,
                    openedSystemUi = opened,
                    message = if (opened) {
                        "Android requires Do Not Disturb access for Silent mode. Allow SHRI AI in the opened settings (or use Vibrate mode)."
                    } else {
                        "Grant Do Not Disturb access in Settings to enable Silent mode."
                    },
                    badge = "DND Access"
                )
            }

            val androidMode = when (mode) {
                RingerModeAction.NORMAL -> AudioManager.RINGER_MODE_NORMAL
                RingerModeAction.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                RingerModeAction.SILENT -> AudioManager.RINGER_MODE_SILENT
            }
            audio.ringerMode = androidMode
            val actual = getCurrentRingerMode()
            if (actual == mode) {
                SystemControlActionResult(
                    succeeded = true,
                    message = when (actual) {
                        RingerModeAction.NORMAL -> "Phone switched to Sound (Normal) mode."
                        RingerModeAction.VIBRATE -> "Phone switched to Vibrate mode."
                        RingerModeAction.SILENT -> "Phone switched to Silent mode."
                    },
                    badge = "Sound Mode"
                )
            } else {
                SystemControlActionResult(
                    succeeded = false,
                    message = "Android kept ringer mode as ${actual.label}. Adjust it manually in Sound settings.",
                    badge = "Sound Mode"
                )
            }
        } catch (se: SecurityException) {
            val opened = openDeviceSetting(DeviceSettingTarget.DND_ACCESS)
            SystemControlActionResult(
                succeeded = false,
                openedSystemUi = opened,
                message = "Android blocked changing Silent mode without Do Not Disturb access.",
                badge = "DND Access"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set ringer mode", e)
            SystemControlActionResult(
                succeeded = false,
                message = "Could not change sound mode on this device.",
                badge = "Sound Mode"
            )
        }
    }

    fun takeScreenshot(): SystemControlActionResult {
        val (ok, msg) = ShriAccessibilityService.takeScreenshot()
        if (ok) {
            return SystemControlActionResult(
                succeeded = true,
                message = msg,
                badge = "Screenshot"
            )
        }
        val opened = if (!ShriAccessibilityService.isEnabledInSettings(appContext)) {
            openDeviceSetting(DeviceSettingTarget.ACCESSIBILITY)
        } else {
            false
        }
        return SystemControlActionResult(
            succeeded = false,
            openedSystemUi = opened,
            message = msg,
            badge = "Screenshot"
        )
    }

    private fun requestedEnabledLabel(enabled: Boolean?): String = when (enabled) {
        true -> "ON"
        false -> "OFF"
        null -> "ON/OFF"
    }

    private fun openWifiPanelOrSettings(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            launchIntent(Intent(Settings.Panel.ACTION_WIFI)) ||
                launchIntent(Intent(Settings.ACTION_WIFI_SETTINGS)) ||
                launchIntent(Intent(Settings.ACTION_SETTINGS))
        } else {
            launchIntent(Intent(Settings.ACTION_WIFI_SETTINGS)) ||
                launchIntent(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openMobileDataPanelOrSettings(): Boolean {
        val panelOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            launchIntent(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        } else {
            false
        }
        return panelOk ||
            launchIntent(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)) ||
            launchIntent(Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS)) ||
            launchIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS)) ||
            launchIntent(Intent(Settings.ACTION_SETTINGS))
    }

    fun getBatteryStatusText(): String {
        val intentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val statusIntent = appContext.registerReceiver(null, intentFilter)
        val level = statusIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = statusIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (level < 0 || scale <= 0) {
            return "Unable to read battery level right now."
        }
        val pct = (level * 100) / scale
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val chargingLabel = if (charging) " (charging)" else " (on battery)"
        val saverNote = if (isBatterySaverOn()) " Battery Saver is ON." else ""
        return "Battery is at $pct%$chargingLabel.$saverNote"
    }

    fun setFlashlight(enabled: Boolean): Pair<Boolean, String> {
        return try {
            val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false to "This device does not have a flashlight."

            cameraManager.setTorchMode(cameraId, enabled)
            torchEnabled = enabled
            true to if (enabled) "Flashlight turned ON." else "Flashlight turned OFF."
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle flashlight", e)
            false to "Could not control flashlight right now."
        }
    }

    fun isTorchEnabled(): Boolean = torchEnabled

    fun adjustVolume(action: VolumeAction, percent: Int? = null): Pair<Boolean, String> {
        return try {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val stream = AudioManager.STREAM_MUSIC
            val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
            val current = audio.getStreamVolume(stream)

            when (action) {
                VolumeAction.UP -> {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    val pct = ((audio.getStreamVolume(stream) * 100f) / max).roundToInt()
                    true to "Media volume increased to $pct%."
                }
                VolumeAction.DOWN -> {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    val pct = ((audio.getStreamVolume(stream) * 100f) / max).roundToInt()
                    true to "Media volume decreased to $pct%."
                }
                VolumeAction.MAX -> {
                    audio.setStreamVolume(stream, max, AudioManager.FLAG_SHOW_UI)
                    true to "Media volume set to 100%."
                }
                VolumeAction.MUTE -> {
                    audio.setStreamVolume(stream, 0, AudioManager.FLAG_SHOW_UI)
                    true to "Media volume muted."
                }
                VolumeAction.UNMUTE -> {
                    val target = if (current == 0) (max * 0.5f).roundToInt().coerceAtLeast(1) else current
                    audio.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
                    val pct = ((target * 100f) / max).roundToInt()
                    true to "Media volume restored to $pct%."
                }
                VolumeAction.SET_PERCENT -> {
                    val clampedPct = (percent ?: 50).coerceIn(0, 100)
                    val target = ((clampedPct / 100f) * max).roundToInt().coerceIn(0, max)
                    audio.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
                    true to "Media volume set to $clampedPct%."
                }
            }
        } catch (se: SecurityException) {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val msg = if (!nm.isNotificationPolicyAccessGranted) {
                "Do Not Disturb policy blocked volume change. Grant Do Not Disturb access or adjust in Sound Settings."
            } else {
                "Android restricted changing volume right now."
            }
            Log.w(TAG, "Volume security exception", se)
            false to msg
        } catch (e: Exception) {
            Log.e(TAG, "Failed to adjust volume", e)
            false to "Could not adjust volume on this device."
        }
    }

    fun openInstalledApp(appQuery: String): Pair<Boolean, String> {
        val cleanedQuery = appQuery.trim().lowercase(Locale.ROOT)
        if (cleanedQuery.isBlank()) {
            return false to "Please tell me which app you want to open."
        }

        if (cleanedQuery == "camera" || cleanedQuery == "कैमरा") {
            if (launchIntent(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))) {
                return true to "Opening Camera."
            }
        }
        if (cleanedQuery == "gallery" || cleanedQuery == "photos" || cleanedQuery == "गैलरी") {
            val galleryIntent = Intent(Intent.ACTION_VIEW).apply {
                type = "image/*"
            }
            val (foundPhotos, msg) = openByPackageOrLabel("photos")
            if (foundPhotos) return true to msg
            val (foundGallery, gMsg) = openByPackageOrLabel("gallery")
            if (foundGallery) return true to gMsg
            if (launchIntent(galleryIntent)) return true to "Opening Gallery."
        }
        if (cleanedQuery == "settings" || cleanedQuery == "सेटिंग्स") {
            if (openDeviceSetting(DeviceSettingTarget.SETTINGS)) {
                return true to "Opening Settings."
            }
        }

        knownAppPackages[cleanedQuery]?.let { pkg ->
            val launch = appContext.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null && launchIntent(launch)) {
                val pretty = cleanedQuery.replaceFirstChar { it.uppercaseChar() }
                return true to "Opening $pretty."
            }
        }

        val (launched, msg) = openByPackageOrLabel(cleanedQuery)
        if (launched) return true to msg

        knownAppFallbacks[cleanedQuery]?.let { url ->
            if (launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
                return true to "App not installed; opening $cleanedQuery in your browser."
            }
        }

        return false to "I couldn't find an installed app matching \"$appQuery\"."
    }

    private fun openByPackageOrLabel(cleanedQuery: String): Pair<Boolean, String> {
        return try {
            val pm = appContext.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    mainIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }

            data class Candidate(val pkg: String, val label: String, val score: Int)
            val best = apps.mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == appContext.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString().trim()
                val labelLower = label.lowercase(Locale.ROOT)
                val score = when {
                    labelLower == cleanedQuery -> 100
                    labelLower.startsWith(cleanedQuery) -> 80
                    labelLower.contains(cleanedQuery) -> 60
                    cleanedQuery.contains(labelLower) && labelLower.length >= 3 -> 40
                    else -> 0
                }
                if (score > 0) Candidate(pkg, label, score) else null
            }.maxByOrNull { it.score } ?: return false to ""

            val launchIntent = pm.getLaunchIntentForPackage(best.pkg) ?: return false to ""
            if (launchIntent(launchIntent)) {
                true to "Opening ${best.label}."
            } else {
                false to ""
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open installed app: $cleanedQuery", e)
            false to ""
        }
    }

    fun closeAppPermitted(appQuery: String): Pair<Boolean, String> {
        val cleaned = appQuery.trim().lowercase(Locale.ROOT)
        val pkg = knownAppPackages[cleaned]
        if (!pkg.isNullOrBlank()) {
            try {
                val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.killBackgroundProcesses(pkg)
            } catch (_: Exception) {
            }
        }
        val wentHome = ShriAccessibilityService.navigateHome()
        return if (wentHome) {
            true to "Closed $appQuery and returned to the homescreen."
        } else {
            val home = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (launchIntent(home)) {
                true to "Returned to homescreen. Android does not allow silently force-stopping third-party foreground apps."
            } else {
                false to "Enable Accessibility Service to exit apps hands-free."
            }
        }
    }

    fun searchWeb(query: String): Boolean {
        val clean = query.trim()
        if (clean.isBlank()) return false
        return try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open web search", e)
            false
        }
    }

    fun isDeviceAdminActive(): Boolean {
        return try {
            devicePolicyManager.isAdminActive(adminComponent)
        } catch (_: Exception) {
            false
        }
    }

    fun createDeviceAdminIntent(): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Enable Screen Lock permission so SHRI AI can lock your phone only when you explicitly ask."
            )
        }
    }

    fun lockScreenIfAuthorized(): Boolean {
        return try {
            if (devicePolicyManager.isAdminActive(adminComponent)) {
                devicePolicyManager.lockNow()
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to lock screen", e)
            false
        }
    }

    fun openDeviceSetting(target: DeviceSettingTarget): Boolean {
        if (target == DeviceSettingTarget.HOTSPOT) {
            val tetherComponent = Intent().apply {
                component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
            }
            return launchIntent(tetherComponent) ||
                launchIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS)) ||
                launchIntent(Intent(Settings.ACTION_SETTINGS))
        }
        if (target == DeviceSettingTarget.MOBILE_DATA) {
            return openMobileDataPanelOrSettings()
        }
        if (target == DeviceSettingTarget.WIFI) {
            return openWifiPanelOrSettings()
        }
        if (target == DeviceSettingTarget.BATTERY_SAVER) {
            return launchIntent(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) ||
                launchIntent(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) ||
                launchIntent(Intent(Settings.ACTION_SETTINGS))
        }
        if (target == DeviceSettingTarget.AIRPLANE_MODE) {
            return launchIntent(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) ||
                launchIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS)) ||
                launchIntent(Intent(Settings.ACTION_SETTINGS))
        }
        val action = when (target) {
            DeviceSettingTarget.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            DeviceSettingTarget.DND_ACCESS -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            DeviceSettingTarget.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            DeviceSettingTarget.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
            DeviceSettingTarget.SOUND -> Settings.ACTION_SOUND_SETTINGS
            DeviceSettingTarget.BATTERY -> Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
            DeviceSettingTarget.ACCESSIBILITY -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            DeviceSettingTarget.NOTIFICATION_LISTENER -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            DeviceSettingTarget.SETTINGS -> Settings.ACTION_SETTINGS
            DeviceSettingTarget.WIFI,
            DeviceSettingTarget.HOTSPOT,
            DeviceSettingTarget.MOBILE_DATA,
            DeviceSettingTarget.AIRPLANE_MODE,
            DeviceSettingTarget.BATTERY_SAVER,
            DeviceSettingTarget.SCREEN_RECORD -> Settings.ACTION_SETTINGS
        }
        return launchIntent(Intent(action)) ||
            (target != DeviceSettingTarget.SETTINGS && launchIntent(Intent(Settings.ACTION_SETTINGS)))
    }

    fun openBatteryOptimizationSettings(): Boolean = openDeviceSetting(DeviceSettingTarget.BATTERY)
    fun openAccessibilitySettings(): Boolean = openDeviceSetting(DeviceSettingTarget.ACCESSIBILITY)
    fun openNotificationListenerSettings(): Boolean = openDeviceSetting(DeviceSettingTarget.NOTIFICATION_LISTENER)

    fun setDeviceAlarm(hour: Int, minute: Int, label: String): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "SHRI AI Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(intent)
    }

    private fun launchIntent(intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch intent: ${intent.action}", e)
            false
        }
    }
}
