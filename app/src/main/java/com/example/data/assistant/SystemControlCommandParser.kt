package com.example.data.assistant

import java.util.Locale

/**
 * Offline natural-language parser for Android 16 connectivity & system controls
 * in English, Hindi (Devanagari), and Hinglish.
 */
object SystemControlCommandParser {

    fun parse(rawLower: String): LocalCommandResult? {
        val norm = rawLower
            .replace(Regex("""^(?:hey\s+shri|hey\s+shiri|hey\s+siri|hey\s+bro|ok\s+bro|okay\s+bro|shri)[,\s]+"""), "")
            .replace(Regex("""^(?:please|pls|plz|ab|abhi|zara|jara|yaar|arre|are|sun|suno|bhaiya)\s+"""), "")
            .replace(Regex("""\s+(?:please|pls|plz|yaar|bhai|ab|abhi|zara|jara)$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', '!', '?')

        if (norm.isBlank()) return null

        val explicitSettingsOnly = listOf("settings", "setting", "kholo", "khol", "खोलो", "open ", "show ")
            .any { norm.contains(it) } &&
            !listOf(" on", " off", "chalu", "band", "lagao", "laga", "enable", "disable", "turn ", "चालू", "बंद", "ऑन", "ऑफ", "लगा")
                .any { norm.contains(it) }

        // If user explicitly asked to just open a settings screen without toggling, let parseDeviceSettings handle it
        if (explicitSettingsOnly) return null

        // 1. Screenshot
        val screenshotPhrases = listOf(
            "screenshot", "screen shot", "capture screen", "take a shot",
            "स्क्रीनशॉट", "स्क्रीन शॉट"
        )
        if (screenshotPhrases.any { norm.contains(it) }) {
            return LocalCommandResult.TakeScreenshot
        }

        // 2. Screen recording
        val screenRecordPhrases = listOf(
            "screen record", "screen recording", "record screen", "record my screen",
            "start recording screen", "screen video record",
            "स्क्रीन रिकॉर्डिंग", "स्क्रीन रिकॉर्ड", "स्क्रीन वीडियो"
        )
        if (screenRecordPhrases.any { norm.contains(it) }) {
            return LocalCommandResult.StartScreenRecording
        }

        // 3. Dark theme / Light theme (word boundaries prevent "flight mode" matching "light mode")
        val mentionsDark = Regex("""\b(?:dark\s+theme|dark\s+mode|night\s+mode)\b""").containsMatchIn(norm) ||
            listOf("डार्क थीम", "डार्क मोड", "नाइट मोड").any { norm.contains(it) }
        val mentionsLight = Regex("""\b(?:light\s+theme|light\s+mode|day\s+mode)\b""").containsMatchIn(norm) ||
            listOf("लाइट थीम", "लाइट मोड").any { norm.contains(it) }
        if (mentionsDark || mentionsLight) {
            val isSystemLevel = listOf("phone", "system", "android", "device", "मोबाइल", "सिस्टम", "फोन")
                .any { norm.contains(it) }
            val turnOff = detectOff(norm)
            val turnOn = detectOn(norm)
            val enableDark = when {
                mentionsLight && turnOff -> true
                mentionsLight -> false
                turnOff -> false
                turnOn -> true
                else -> true
            }
            return LocalCommandResult.SetDarkTheme(enabled = enableDark, systemSettings = isSystemLevel)
        }

        // 4. Do Not Disturb (DND)
        val mentionsDnd = listOf(
            "do not disturb", "dnd", "disturb mat karo", "disturb mode",
            "डू नॉट डिस्टर्ब", "डीएनडी", "डिस्टर्ब मत करो"
        ).any { norm.contains(it) }
        if (mentionsDnd) {
            val enable = when {
                detectOff(norm) -> false
                detectOn(norm) -> true
                else -> true
            }
            return LocalCommandResult.SetDoNotDisturb(enabled = enable)
        }

        // 5. Sound / Silent / Vibrate Mode (avoid hijacking media mute or call mute)
        val mentionsSilent = listOf(
            "silent mode", "phone silent", "mobile silent", "silent kar", "silent laga",
            "put phone on silent", "turn on silent", "make phone silent", "make silent",
            "साइलेंट मोड", "फोन साइलेंट", "मोबाइल साइलेंट", "साइलेंट कर", "साइलेंट लगा"
        ).any { norm.contains(it) } || norm == "silent" || norm == "silence"
        val mentionsVibrate = listOf(
            "vibrate mode", "vibration mode", "phone vibrate", "mobile vibrate", "vibrate kar",
            "vibrate laga", "put phone on vibrate", "वाइब्रेट मोड", "फोन वाइब्रेट", "वाइब्रेट कर"
        ).any { norm.contains(it) } || norm == "vibrate"
        val mentionsNormalSound = listOf(
            "sound mode", "ring mode", "normal mode", "ringer on", "ring on",
            "sound on", "unsilent", "un-silent", "silent off", "silent band", "silent hata",
            "phone normal", "साउंड मोड", "रिंग मोड", "नॉर्मल मोड", "साइलेंट बंद", "साइलेंट हटा", "साउंड ऑन"
        ).any { norm.contains(it) }
        if (mentionsSilent && !detectOff(norm)) {
            return LocalCommandResult.SetRingerMode(RingerModeAction.SILENT)
        }
        if (mentionsVibrate && !detectOff(norm)) {
            return LocalCommandResult.SetRingerMode(RingerModeAction.VIBRATE)
        }
        if (mentionsNormalSound || (mentionsSilent && detectOff(norm)) || (mentionsVibrate && detectOff(norm))) {
            return LocalCommandResult.SetRingerMode(RingerModeAction.NORMAL)
        }

        // 6. Battery Saver (distinct from "battery kitni hai?" and "battery settings")
        val mentionsBatterySaver = listOf(
            "battery saver", "power saver", "power saving", "energy saver",
            "battery bachane wala mode", "battery bachao mode", "battery save mode",
            "low power mode", "बैटरी सेवर", "पावर सेवर", "बैटरी बचाने वाला"
        ).any { norm.contains(it) }
        if (mentionsBatterySaver) {
            return LocalCommandResult.ControlConnectivity(
                target = DeviceSettingTarget.BATTERY_SAVER,
                requestedEnabled = detectRequestedState(norm)
            )
        }

        // 7. Airplane / Flight Mode
        val mentionsAirplane = listOf(
            "airplane mode", "aeroplane mode", "flight mode", "airplane", "aeroplane",
            "air plane mode", "एयरप्लेन मोड", "फ्लाइट मोड", "हवाई जहाज मोड", "एयरप्लेन"
        ).any { norm.contains(it) }
        if (mentionsAirplane) {
            return LocalCommandResult.ControlConnectivity(
                target = DeviceSettingTarget.AIRPLANE_MODE,
                requestedEnabled = detectRequestedState(norm)
            )
        }

        // 8. Hotspot / Tethering
        val mentionsHotspot = listOf(
            "hotspot", "hot spot", "tethering", "portable hotspot", "mobile hotspot",
            "हॉटस्पॉट", "हॉट स्पॉट"
        ).any { norm.contains(it) }
        if (mentionsHotspot) {
            return LocalCommandResult.ControlConnectivity(
                target = DeviceSettingTarget.HOTSPOT,
                requestedEnabled = detectRequestedState(norm)
            )
        }

        // 9. Bluetooth
        val mentionsBluetooth = listOf("bluetooth", "blue tooth", "bt mode", "ब्लूटूथ")
            .any { norm.contains(it) }
        if (mentionsBluetooth) {
            return LocalCommandResult.ControlConnectivity(
                target = DeviceSettingTarget.BLUETOOTH,
                requestedEnabled = detectRequestedState(norm)
            )
        }

        // 10. Mobile Data (keep generic "internet band karo" for InternetControlUnavailable)
        val mentionsMobileData = listOf(
            "mobile data", "cellular data", "sim data", "net data", "data connection",
            "मोबाइल डेटा", "सेलुलर डेटा"
        ).any { norm.contains(it) } ||
            Regex("""\bdata\s+(?:on|off|chalu|band|enable|disable|karo|kar\s+do|laga)\b""").containsMatchIn(norm) ||
            Regex("""\b(?:turn\s+on|turn\s+off|enable|disable|switch\s+on|switch\s+off)\s+data\b""").containsMatchIn(norm) ||
            norm.contains("डेटा ऑन") || norm.contains("डेटा ऑफ") || norm.contains("डेटा चालू") || norm.contains("डेटा बंद")
        if (mentionsMobileData) {
            return LocalCommandResult.ControlConnectivity(
                target = DeviceSettingTarget.MOBILE_DATA,
                requestedEnabled = detectRequestedState(norm)
            )
        }

        // 11. Wi-Fi
        val mentionsWifi = listOf("wi-fi", "wifi", "wi fi", "वाईफाई", "वाई-फाई")
            .any { norm.contains(it) }
        if (mentionsWifi) {
            return LocalCommandResult.ControlConnectivity(
                target = DeviceSettingTarget.WIFI,
                requestedEnabled = detectRequestedState(norm)
            )
        }

        // 12. Location / GPS
        val mentionsLocation = listOf("location", "gps", "लोकेशन", "जीपीएस")
            .any { norm.contains(it) } &&
            !listOf("where is", "kahan", "share location", "my location", "send location", "weather", "mausam")
                .any { norm.contains(it) }
        if (mentionsLocation && (detectOn(norm) || detectOff(norm) || norm == "location" || norm == "gps")) {
            return LocalCommandResult.ControlConnectivity(
                target = DeviceSettingTarget.LOCATION,
                requestedEnabled = detectRequestedState(norm)
            )
        }

        return null
    }

    private fun detectRequestedState(norm: String): Boolean? = when {
        detectOff(norm) -> false
        detectOn(norm) -> true
        else -> null
    }

    private fun detectOff(norm: String): Boolean {
        return listOf(
            "band", "off", "disable", "stop", "close", "deactivate", "hatao", "hata",
            "बंद", "ऑफ", "हटाओ", "हटा", "बन्द"
        ).any { token ->
            if (token.all { it.code < 128 }) {
                Regex("""\b$token\b""").containsMatchIn(norm)
            } else {
                norm.contains(token)
            }
        }
    }

    private fun detectOn(norm: String): Boolean {
        return listOf(
            "on", "chalu", "enable", "start", "activate", "lagao", "laga", "shuru",
            "चालू", "ऑन", "लगाओ", "लगा", "शुरू"
        ).any { token ->
            if (token.all { it.code < 128 }) {
                Regex("""\b$token\b""").containsMatchIn(norm)
            } else {
                norm.contains(token)
            }
        }
    }
}
