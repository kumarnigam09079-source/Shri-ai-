package com.example.data.assistant

import com.example.data.local.AppLanguage
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface LocalCommandResult {
    data class Handled(val replyText: String, val actionBadge: String) : LocalCommandResult
    data class OpenUrl(val url: String, val label: String, val replyText: String) : LocalCommandResult
    data class OpenApp(val appName: String) : LocalCommandResult
    data class CloseApp(val appName: String) : LocalCommandResult
    data class AdjustVolume(val action: VolumeAction, val percent: Int? = null) : LocalCommandResult
    data class ConfirmPhoneCall(
        val displayTarget: String,
        val phoneNumber: String,
        val simSlot: Int? = null
    ) : LocalCommandResult
    data class CallContact(
        val contactName: String,
        val simSlot: Int? = null
    ) : LocalCommandResult
    data object RedialLastNumber : LocalCommandResult
    data object ShowRecentCalls : LocalCommandResult
    data object AnswerCall : LocalCommandResult
    data object RejectCall : LocalCommandResult
    data object EndCall : LocalCommandResult
    data class SetSpeakerphone(val enabled: Boolean) : LocalCommandResult
    data class SetCallMute(val muted: Boolean) : LocalCommandResult
    data class ReelAction(val command: ReelCommand) : LocalCommandResult
    data class MediaCommand(val action: MediaKeyAction) : LocalCommandResult
    data object ReadNotifications : LocalCommandResult
    data class SearchWeb(val query: String) : LocalCommandResult
    data object LockScreen : LocalCommandResult
    data object NavigateBack : LocalCommandResult
    data object NavigateHome : LocalCommandResult
    data object PromptForContact : LocalCommandResult
    data object InternetControlUnavailable : LocalCommandResult
    data class CreateReminder(val title: String, val delayMillis: Long, val replyText: String) : LocalCommandResult
    data object CheckBattery : LocalCommandResult
    data class ToggleFlashlight(val enabled: Boolean) : LocalCommandResult
    data class ControlConnectivity(
        val target: DeviceSettingTarget,
        val requestedEnabled: Boolean?
    ) : LocalCommandResult
    data class SetDoNotDisturb(val enabled: Boolean) : LocalCommandResult
    data class SetRingerMode(val mode: RingerModeAction) : LocalCommandResult
    data object TakeScreenshot : LocalCommandResult
    data object StartScreenRecording : LocalCommandResult
    data class SetDarkTheme(val enabled: Boolean, val systemSettings: Boolean = false) : LocalCommandResult
    data class OpenDeviceSettings(val target: DeviceSettingTarget, val label: String) : LocalCommandResult
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : LocalCommandResult
    data class SaveQuickNote(val noteText: String) : LocalCommandResult
    data object ShowQuickNotes : LocalCommandResult
    data class CreatorQuery(val topic: CreatorQueryTopic) : LocalCommandResult
    data object PassToAi : LocalCommandResult
}

object LocalCommandProcessor {
    private val supportedSites = listOf(
        Triple(listOf("wikipedia", "wiki", "विकिपीडिया"), "https://www.wikipedia.org", "Wikipedia"),
        Triple(listOf("github", "गिटहब"), "https://github.com", "GitHub"),
        Triple(listOf("maps", "google maps", "मैप्स"), "https://maps.google.com", "Google Maps"),
        Triple(listOf("gmail", "जीमेल"), "https://mail.google.com", "Gmail"),
        Triple(listOf("translate", "google translate", "ट्रांसलेट"), "https://translate.google.com", "Google Translate"),
        Triple(listOf("news", "google news", "समाचार"), "https://news.google.com", "Google News"),
        Triple(listOf("reddit"), "https://www.reddit.com", "Reddit"),
        Triple(listOf("stackoverflow", "stack overflow"), "https://stackoverflow.com", "Stack Overflow"),
        Triple(listOf("linkedin"), "https://www.linkedin.com", "LinkedIn"),
        Triple(listOf("weather", "मौसम"), "https://www.google.com/search?q=weather", "Weather"),
        Triple(listOf("google", "गूगल"), "https://www.google.com", "Google")
    )

    private val numberFormat = DecimalFormat("#,##0.######")

    fun process(rawInput: String, language: AppLanguage, isOnline: Boolean = true): LocalCommandResult {
        val input = rawInput.trim()
        val lower = input.lowercase(Locale.ROOT)
        if (input.isEmpty()) return LocalCommandResult.PassToAi

        // 1. Authorized device controls, lock screen & system toggles before generic "phone ..." dialing
        parseLockScreen(lower)?.let { return it }
        SystemControlCommandParser.parse(lower)?.let { return it }
        AdvancedCommandParsers.parseReelOrScroll(lower)?.let { return it }
        AdvancedCommandParsers.parseMediaPlayback(lower)?.let { return it }
        AdvancedCommandParsers.parseNotifications(lower)?.let { return it }
        AdvancedCommandParsers.parseCallControl(input, lower)?.let { return it }
        CreatorProfileMatcher.matchTopic(input)?.let { return LocalCommandResult.CreatorQuery(it) }

        // 2. Device controls & navigation (offline-ready)
        AdvancedCommandParsers.parseNavigationAndLimits(lower)?.let { return it }
        parseFlashlight(lower)?.let { return it }
        parseVolumeCommand(lower)?.let { return it }
        parseBattery(lower)?.let { return it }
        parseDeviceSettings(lower)?.let { return it }
        parseAlarmCommand(input, lower)?.let { return it }

        // 3. Offline quick notes & web search
        parseQuickNoteCommand(input, lower)?.let { return it }
        parseWebSearch(input, lower)?.let { return it }

        // 4. Close app / Open website / Open installed app (Instagram, YouTube, WhatsApp, Camera, Gallery, Chrome, Settings)
        AdvancedCommandParsers.parseCloseApp(input, lower)?.let { return it }
        parseOpenWebsite(input, lower, language)?.let { return it }
        parseOpenApp(input, lower)?.let { return it }

        // 5. Reminders, clock, unit conversions & math (all offline-ready)
        parseReminderCommand(input, lower, language)?.let { return it }
        parseDateTimeCommand(lower, language)?.let { return it }
        parseUnitConversion(lower, language)?.let { return it }
        parseCalculation(input, lower, language)?.let { return it }
        parseAssistantIdentityAndGreeting(lower, language)?.let { return it }

        if (!isOnline) {
            return parseOfflineFallback(lower, language)
        }
        return LocalCommandResult.PassToAi
    }

    private fun normalizeNaturalCommand(lower: String): String {
        return lower
            .replace(Regex("""^(?:hey\s+shri|hey\s+shiri|hey\s+siri|hey\s+bro|ok\s+bro|okay\s+bro|shri)[,\s]+"""), "")
            .replace(Regex("""^(?:please|pls|plz|ab|abhi|zara|jara|yaar|arre|are|sun|suno|bhaiya)\s+"""), "")
            .replace(Regex("""^bhai\s+(?!(?:ko|se|par|pe)\b)"""), "")
            .replace(Regex("""\s+(?:please|pls|plz|yaar|bhai|ab|abhi|zara|jara)$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', '!', '?')
    }

    private fun parseLockScreen(lower: String): LocalCommandResult.LockScreen? {
        val norm = normalizeNaturalCommand(lower)
        val lockPhrases = listOf(
            "lock screen", "lock the screen", "lock phone", "lock my phone", "lock the phone",
            "lock mobile", "lock my mobile", "lock device",
            "screen lock", "phone lock", "mobile lock", "phone ko lock", "mobile ko lock",
            "lock maar", "lock mar", "screen band kar", "screen band karo", "screen band",
            "screen off", "phone band kar do", "lock kar do", "lock karo",
            "स्क्रीन लॉक", "फोन लॉक", "मोबाइल लॉक", "स्क्रीन बंद"
        )
        return if (lockPhrases.any { norm.contains(it) }) LocalCommandResult.LockScreen else null
    }

    private fun parseFlashlight(lower: String): LocalCommandResult.ToggleFlashlight? {
        val norm = normalizeNaturalCommand(lower)
        val mentionsLight = listOf(
            "flashlight", "torch", "flash light", "flash", "light",
            "टॉर्च", "फ्लैशलाइट", "लाइट", "बत्ती"
        ).any { word ->
            if (word == "light" || word == "flash") {
                Regex("""\b$word\b""").containsMatchIn(norm) &&
                    !listOf("brightness", "theme", "mode", "weight", "traffic", "flight", "night").any { norm.contains(it) }
            } else {
                norm.contains(word)
            }
        }
        if (!mentionsLight) return null
        val turnOff = listOf("off", "band", "stop", "close", "disable", "bujha", "बंद", "बुझा").any { norm.contains(it) }
        val turnOn = listOf("on", "chalu", "jala", "jalao", "start", "open", "enable", "चालू", "जला").any { norm.contains(it) }
        return when {
            turnOff -> LocalCommandResult.ToggleFlashlight(false)
            turnOn -> LocalCommandResult.ToggleFlashlight(true)
            else -> null
        }
    }

    private fun parseVolumeCommand(lower: String): LocalCommandResult.AdjustVolume? {
        val norm = normalizeNaturalCommand(lower)
        if (norm.contains("open sound") || norm.contains("sound settings") || norm.contains("volume settings")) {
            return null
        }
        val pctMatch = Regex("""(?:set\s+)?(?:volume|sound|awaaz|awaz|आवाज़|आवाज)\s+(?:to\s+|at\s+|par\s+|pe\s+)?(\d{1,3})\s*%?""").find(norm)
        if (pctMatch != null) {
            val pct = pctMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
            if (pct != null) return LocalCommandResult.AdjustVolume(VolumeAction.SET_PERCENT, pct)
        }
        val mentionsVolume = listOf("volume", "sound", "audio", "awaaz", "awaz", "आवाज़", "आवाज", "वॉल्यूम").any { norm.contains(it) }
        return when {
            norm == "mute" || (mentionsVolume && listOf("mute", "silent", "zero", "band", "chup", "बंद", "म्यूट").any { norm.contains(it) }) ->
                LocalCommandResult.AdjustVolume(VolumeAction.MUTE)
            norm == "unmute" || (mentionsVolume && listOf("unmute", "restore", "chalu", "on", "चालू").any { norm.contains(it) }) ->
                LocalCommandResult.AdjustVolume(VolumeAction.UNMUTE)
            mentionsVolume && listOf("max", "full", "100", "poora", "pura", "पूरा").any { norm.contains(it) } ->
                LocalCommandResult.AdjustVolume(VolumeAction.MAX)
            mentionsVolume && listOf("up", "increase", "raise", "louder", "high", "tez", "tej", "badha", "badhao", "बढ़ा", "तेज़", "तेज").any { norm.contains(it) } ->
                LocalCommandResult.AdjustVolume(VolumeAction.UP)
            mentionsVolume && listOf("down", "decrease", "lower", "quieter", "slow", "dhima", "dheema", "kam", "कम", "धीमा").any { norm.contains(it) } ->
                LocalCommandResult.AdjustVolume(VolumeAction.DOWN)
            else -> null
        }
    }

    private fun parseBattery(lower: String): LocalCommandResult.CheckBattery? {
        if (lower.contains("battery settings") || lower.contains("battery optimization")) return null
        val asksBattery = listOf("battery", "charge", "charging", "बैटरी").any { lower.contains(it) }
        return if (asksBattery) LocalCommandResult.CheckBattery else null
    }

    private fun parseDeviceSettings(lower: String): LocalCommandResult.OpenDeviceSettings? {
        val norm = normalizeNaturalCommand(lower)
        val hasOpenWord = listOf(
            "open", "show", "kholo", "khol", "खोलो", "go to", "manage", "settings", "setting", "सेटिंग्स",
            "on", "off", "chalu", "band", "toggle", "enable", "disable"
        ).any { norm.contains(it) }
        if (!hasOpenWord) return null
        // Let InternetControlUnavailable handle explicit "turn off internet/wifi/data" only when no settings keyword is present
        val explicitlyAskedSettings = norm.contains("setting") || norm.contains("kholo") || norm.contains("open") || norm.contains("show") || norm.contains("सेटिंग")
        return when {
            norm.contains("accessibility") ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.ACCESSIBILITY, "Accessibility Settings")
            norm.contains("notification access") || norm.contains("notification listener") ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.NOTIFICATION_LISTENER, "Notification Access")
            norm.contains("battery optimization") || norm.contains("battery settings") ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.BATTERY, "Battery Settings")
            norm.contains("hotspot") || norm.contains("tethering") || norm.contains("हॉटस्पॉट") ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.HOTSPOT, "Hotspot Settings")
            (norm.contains("mobile data") || norm.contains("cellular data") || norm.contains("data settings") || norm.contains("internet settings") || norm.contains("मोबाइल डेटा")) && explicitlyAskedSettings ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.MOBILE_DATA, "Mobile Data Settings")
            (norm.contains("wifi") || norm.contains("wi-fi") || norm.contains("वाईफाई")) && explicitlyAskedSettings ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.WIFI, "Wi-Fi Settings")
            norm.contains("bluetooth") || norm.contains("ब्लूटूथ") ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.BLUETOOTH, "Bluetooth Settings")
            norm.contains("display") || norm.contains("brightness") ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.DISPLAY, "Display Settings")
            norm.contains("sound") || norm.contains("volume") ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.SOUND, "Sound Settings")
            norm.contains("phone settings") || norm.contains("device settings") || norm == "open settings" || norm == "settings kholo" ->
                LocalCommandResult.OpenDeviceSettings(DeviceSettingTarget.SETTINGS, "Device Settings")
            else -> null
        }
    }

    private fun parseAlarmCommand(input: String, lower: String): LocalCommandResult.SetAlarm? {
        if (!lower.contains("alarm") && !lower.contains("अलार्म")) return null
        val match = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?""", RegexOption.IGNORE_CASE)
            .find(lower) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val meridiem = match.groupValues[3].lowercase(Locale.ROOT).replace(".", "")

        if (meridiem == "pm" && hour in 1..11) hour += 12
        if (meridiem == "am" && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59) return null

        val label = input
            .replace(Regex("""(?i)set (an )?alarm( for| at)?"""), "")
            .replace(Regex("""(?i)alarm( lagao| set karo)?"""), "")
            .replace(Regex("""\d{1,2}(?::\d{2})?\s*(am|pm|a\.m\.|p\.m\.)?""", RegexOption.IGNORE_CASE), "")
            .replace("अलार्म", "")
            .trim()
            .ifBlank { "SHRI AI Alarm" }

        return LocalCommandResult.SetAlarm(hour = hour, minute = minute, label = label)
    }

    private fun parseQuickNoteCommand(input: String, lower: String): LocalCommandResult? {
        if (listOf("show notes", "my notes", "read notes", "all notes", "notes dikhao", "मेरे नोट्स").any { lower.contains(it) }) {
            return LocalCommandResult.ShowQuickNotes
        }
        val noteMatch = Regex("""(?i)^(save\s+)?(a\s+)?(quick\s+)?note(\s+that|\s*:\s*|\s+)(.+)""").find(input)
        if (noteMatch != null) {
            val body = noteMatch.groupValues[5].trim()
            if (body.isNotBlank()) return LocalCommandResult.SaveQuickNote(body)
        }
        if (lower.startsWith("note karo ")) {
            val body = input.substringAfter(" ").substringAfter(" ").trim()
            if (body.isNotBlank()) return LocalCommandResult.SaveQuickNote(body)
        }
        return null
    }

    private fun parseWebSearch(input: String, lower: String): LocalCommandResult.SearchWeb? {
        val searchRegex = Regex("""(?i)^(?:search(?:\s+(?:the\s+)?(?:web|internet|google))?(?:\s+for)?|google)\s+(.+)""")
        val match = searchRegex.find(input)
        if (match != null) {
            val query = match.groupValues[1].trim()
            if (query.isNotBlank()) return LocalCommandResult.SearchWeb(query)
        }
        if (lower.endsWith(" search karo") || lower.endsWith(" google karo")) {
            val query = input.replace(Regex("""(?i)\s+(search|google)\s+karo$"""), "").trim()
            if (query.isNotBlank()) return LocalCommandResult.SearchWeb(query)
        }
        return null
    }

    private fun parseOpenWebsite(input: String, lower: String, language: AppLanguage): LocalCommandResult.OpenUrl? {
        val isOpenIntent = listOf("open ", "launch ", "go to ", "visit ", "kholo", "खोलो")
            .any { lower.contains(it) }
        if (!isOpenIntent) return null

        val urlMatch = Regex("""(https?://[^\s]+)""", RegexOption.IGNORE_CASE).find(input)
        if (urlMatch != null) {
            val url = urlMatch.groupValues[1].trimEnd('.', ',', ')', '"')
            val label = url.removePrefix("https://").removePrefix("http://").substringBefore("/")
            val msg = when (language) {
                AppLanguage.HINDI -> "$label खोल रहा हूँ।"
                AppLanguage.HINGLISH -> "$label open kar raha hoon."
                AppLanguage.ENGLISH -> "Opening $label now."
            }
            return LocalCommandResult.OpenUrl(url = url, label = "Opened $label", replyText = msg)
        }

        for ((aliases, url, label) in supportedSites) {
            if (aliases.any { lower.contains(it) }) {
                val msg = when (language) {
                    AppLanguage.HINDI -> "$label खोल रहा हूँ।"
                    AppLanguage.HINGLISH -> "$label open kar raha hoon."
                    AppLanguage.ENGLISH -> "Opening $label for you."
                }
                return LocalCommandResult.OpenUrl(url = url, label = "Opened $label", replyText = msg)
            }
        }
        return null
    }

    private fun parseOpenApp(input: String, lower: String): LocalCommandResult.OpenApp? {
        val prefixMatch = Regex("""(?i)^(?:open|launch|start)\s+(?:the\s+)?(.+?)(?:\s+app)?$""").find(input)
        if (prefixMatch != null) {
            val candidate = prefixMatch.groupValues[1].trim().trimEnd('.', '!', '?')
            if (candidate.isNotBlank() && candidate.length <= 40 && !lower.contains("http")) {
                return LocalCommandResult.OpenApp(candidate)
            }
        }
        val hindiMatch = Regex("""^(.+?)\s+(?:kholo|खोलो|open karo)$""", RegexOption.IGNORE_CASE).find(input)
        if (hindiMatch != null) {
            val candidate = hindiMatch.groupValues[1].trim()
            if (candidate.isNotBlank() && candidate.length <= 40) {
                return LocalCommandResult.OpenApp(candidate)
            }
        }
        return null
    }

    private fun parseReminderCommand(
        input: String,
        lower: String,
        language: AppLanguage
    ): LocalCommandResult.CreateReminder? {
        val hasReminderWord = listOf("remind me", "set reminder", "set a reminder", "reminder", "याद दिलाओ", "याद दिलाना")
            .any { lower.contains(it) }
        if (!hasReminderWord) return null

        val match = Regex(
            """(\d+)\s*(second|seconds|sec|s|minute|minutes|min|m|hour|hours|hr|h|मिनट|सेकंड|घंटा|घंटे)""",
            RegexOption.IGNORE_CASE
        ).find(lower) ?: return null
        val amount = match.groupValues[1].toLongOrNull()?.coerceIn(1, 10080) ?: return null
        val unit = match.groupValues[2].lowercase(Locale.ROOT)
        val multiplier = when (unit) {
            "second", "seconds", "sec", "s", "सेकंड" -> 1_000L
            "hour", "hours", "hr", "h", "घंटा", "घंटे" -> 3_600_000L
            else -> 60_000L
        }
        val title = input
            .replace(Regex("""(?i)remind me( to| about)?"""), "")
            .replace(Regex("""(?i)set (a )?reminder( for| to| in)?"""), "")
            .replace(Regex("""(?i)reminder( lagao| set karo)?"""), "")
            .replace(Regex("""(?i)in\s+\d+\s*(second|seconds|sec|s|minute|minutes|min|m|hour|hours|hr|h)"""), "")
            .replace(Regex("""\d+\s*(मिनट|सेकंड|घंटा|घंटे)(\s*बाद)?"""), "")
            .replace(Regex("""(?i)\b(to|for|after|baad|mein)\b"""), "")
            .replace("याद दिलाओ", "")
            .replace("याद दिलाना", "")
            .replace(Regex("\\s+"), " ")
            .trim().trim(',', '.', ':')
            .ifBlank { if (language == AppLanguage.HINDI) "व्यक्तिगत रिमाइंडर" else "Personal reminder" }

        val unitLabel = when (multiplier) {
            1_000L -> if (amount == 1L) "second" else "seconds"
            3_600_000L -> if (amount == 1L) "hour" else "hours"
            else -> if (amount == 1L) "minute" else "minutes"
        }
        val reply = when (language) {
            AppLanguage.HINDI -> "ठीक है, मैंने \"$title\" के लिए रिमाइंडर सेट कर दिया है।"
            AppLanguage.HINGLISH -> "Done! Maine $amount $unitLabel baad \"$title\" ka reminder set kar diya hai."
            AppLanguage.ENGLISH -> "Reminder set for $amount $unitLabel from now: \"$title\"."
        }
        return LocalCommandResult.CreateReminder(title = title, delayMillis = amount * multiplier, replyText = reply)
    }

    private fun parseDateTimeCommand(lower: String, language: AppLanguage): LocalCommandResult.Handled? {
        val asksTime = listOf(
            "what is the time", "what's the time", "current time", "tell me the time",
            "time kya hai", "kya time hai", "kitna time hua", "time kitna hua",
            "kitne baje", "samay kya", "समय क्या", "टाइम क्या", "कितना टाइम हुआ", "kitna baja"
        ).any { lower.contains(it) } || lower == "time"
        val asksDate = listOf(
            "what is the date", "what's the date", "today's date", "todays date",
            "what day is it", "aaj ki date", "aaj kya date", "aaj ki tarikh", "आज की तारीख", "आज क्या तारीख", "आज क्या दिन"
        ).any { lower.contains(it) } || lower == "date"
        if (!asksTime && !asksDate) return null

        val now = Date()
        val timeStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now)
        val dateStr = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault()).format(now)
        val reply = when {
            asksTime && asksDate -> when (language) {
                AppLanguage.HINDI -> "अभी समय $timeStr है और आज की तारीख $dateStr है।"
                AppLanguage.HINGLISH -> "Abhi time $timeStr hai aur aaj ki date $dateStr hai."
                AppLanguage.ENGLISH -> "It is currently $timeStr on $dateStr."
            }
            asksTime -> when (language) {
                AppLanguage.HINDI -> "अभी समय $timeStr है।"
                AppLanguage.HINGLISH -> "Abhi time $timeStr ho raha hai."
                AppLanguage.ENGLISH -> "The current time is $timeStr."
            }
            else -> when (language) {
                AppLanguage.HINDI -> "आज की तारीख $dateStr है।"
                AppLanguage.HINGLISH -> "Aaj $dateStr hai."
                AppLanguage.ENGLISH -> "Today is $dateStr."
            }
        }
        return LocalCommandResult.Handled(replyText = reply, actionBadge = "Offline Clock")
    }

    private fun parseUnitConversion(lower: String, language: AppLanguage): LocalCommandResult.Handled? {
        val match = Regex(
            """(-?\d+(?:\.\d+)?)\s*(km|kilometers?|mi|miles?|m|meters?|cm|ft|feet|inch|inches|kg|g|grams?|lbs?|pounds?|c|celsius|f|fahrenheit|k|kelvin|l|liters?|ml)\s+(?:to|in|into)\s+(km|kilometers?|mi|miles?|m|meters?|cm|ft|feet|inch|inches|kg|g|grams?|lbs?|pounds?|c|celsius|f|fahrenheit|k|kelvin|l|liters?|ml)""",
            RegexOption.IGNORE_CASE
        ).find(lower) ?: return null

        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        val from = normalizeUnit(match.groupValues[2])
        val to = normalizeUnit(match.groupValues[3])
        val converted = convertUnit(value, from, to) ?: return null
        val resultStr = numberFormat.format(converted)
        val inputStr = numberFormat.format(value)
        val reply = if (language == AppLanguage.HINGLISH) "$inputStr $from hota hai $resultStr $to." else "$inputStr $from = $resultStr $to"
        return LocalCommandResult.Handled(replyText = reply, actionBadge = "Offline Convert")
    }

    private fun normalizeUnit(raw: String): String = when (raw.lowercase(Locale.ROOT)) {
        "kilometer", "kilometers" -> "km"
        "mile", "miles" -> "mi"
        "meter", "meters" -> "m"
        "feet" -> "ft"
        "inches" -> "inch"
        "gram", "grams" -> "g"
        "lb", "pound", "pounds" -> "lbs"
        "celsius" -> "c"
        "fahrenheit" -> "f"
        "kelvin" -> "k"
        "liter", "liters" -> "l"
        else -> raw.lowercase(Locale.ROOT)
    }

    private fun convertUnit(v: Double, from: String, to: String): Double? {
        if (from == to) return v
        return when ("$from->$to") {
            "km->mi" -> v * 0.621371
            "mi->km" -> v * 1.60934
            "km->m" -> v * 1000.0
            "m->km" -> v / 1000.0
            "m->cm" -> v * 100.0
            "cm->m" -> v / 100.0
            "m->ft" -> v * 3.28084
            "ft->m" -> v / 3.28084
            "ft->inch" -> v * 12.0
            "inch->ft" -> v / 12.0
            "inch->cm" -> v * 2.54
            "cm->inch" -> v / 2.54
            "kg->g" -> v * 1000.0
            "g->kg" -> v / 1000.0
            "kg->lbs" -> v * 2.20462
            "lbs->kg" -> v / 2.20462
            "l->ml" -> v * 1000.0
            "ml->l" -> v / 1000.0
            "c->f" -> (v * 9.0 / 5.0) + 32.0
            "f->c" -> (v - 32.0) * 5.0 / 9.0
            "c->k" -> v + 273.15
            "k->c" -> v - 273.15
            "f->k" -> (v - 32.0) * 5.0 / 9.0 + 273.15
            "k->f" -> (v - 273.15) * 9.0 / 5.0 + 32.0
            else -> null
        }
    }

    private fun parseCalculation(input: String, lower: String, language: AppLanguage): LocalCommandResult.Handled? {
        val percentOfMatch = Regex("""(\d+(?:\.\d+)?)\s*%\s*of\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE).find(lower)
        if (percentOfMatch != null) {
            val pct = percentOfMatch.groupValues[1].toDoubleOrNull() ?: return null
            val base = percentOfMatch.groupValues[2].toDoubleOrNull() ?: return null
            val formatted = numberFormat.format((pct / 100.0) * base)
            val reply = when (language) {
                AppLanguage.HINDI -> "$base का $pct% = $formatted"
                AppLanguage.HINGLISH -> "$base ka $pct% hota hai $formatted."
                AppLanguage.ENGLISH -> "$pct% of $base is $formatted."
            }
            return LocalCommandResult.Handled(replyText = reply, actionBadge = "Offline Calc")
        }

        val stripped = input
            .replace(Regex("""(?i)^(calculate|compute|solve|what is|what's|calc|evaluate|kitna hoga)\s+"""), "")
            .replace("×", "*").replace("÷", "/").replace("−", "-")
            .replace(Regex("""(?i)\bplus\b"""), "+")
            .replace(Regex("""(?i)\bminus\b"""), "-")
            .replace(Regex("""(?i)\btimes\b"""), "*")
            .replace(Regex("""(?i)\bmultiplied by\b"""), "*")
            .replace(Regex("""(?i)\bdivided by\b"""), "/")
            .trim().trimEnd('?', '=').trim()

        val hasOperator = stripped.any { it in "+-*/^" } || stripped.contains("sqrt(", ignoreCase = true)
        val isMathExpression = hasOperator && Regex("""^[0-9+\-*/^().\s]+$|^sqrt\([0-9+\-*/^().\s]+\)$""", RegexOption.IGNORE_CASE).matches(stripped)
        if (!isMathExpression) return null

        val result = SafeMathParser.evaluate(stripped) ?: return null
        if (result.isNaN() || result.isInfinite()) return null
        val formatted = numberFormat.format(result)
        val reply = when (language) {
            AppLanguage.HINDI -> "$stripped का उत्तर है $formatted।"
            AppLanguage.HINGLISH -> "$stripped ka result hai $formatted."
            AppLanguage.ENGLISH -> "$stripped = $formatted"
        }
        return LocalCommandResult.Handled(replyText = reply, actionBadge = "Offline Calc")
    }

    private fun parseAssistantIdentityAndGreeting(lower: String, language: AppLanguage): LocalCommandResult.Handled? {
        val norm = lower
            .replace(Regex("""^(?:hello|hi|hey|namaste|नमस्ते|ok|okay)[,\s!]+(?:shri\s*ai|shri|shiri|siri|bro)[,\s!.?]*"""), "")
            .replace(Regex("""^(?:hey\s+shri|hey\s+shiri|hey\s+siri|hey\s+bro|ok\s+bro|okay\s+bro|shri\s*ai|shri)[,\s!.?]*"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('?', '.', '!')

        val exactGreetings = setOf(
            "", "hello", "hi", "hey", "hii", "hiii", "namaste", "namaskar",
            "नमस्ते", "हैलो", "हेलो", "गुड मॉर्निंग", "good morning", "good evening", "good afternoon"
        )
        val identityPhrases = setOf(
            "who are you", "what are you", "what is your name", "what's your name",
            "introduce yourself", "tell me about yourself", "what can you do",
            "tum kaun ho", "aap kaun ho", "apka naam kya hai", "tumhara naam kya hai",
            "aapka naam kya hai", "apna parichay do", "tum kya kar sakte ho",
            "aap kya kar sakte ho", "तुम कौन हो", "आप कौन हो", "आपका नाम क्या है",
            "तुम्हारा नाम क्या है", "तुम क्या कर सकते हो"
        )

        val isIdentity = norm in identityPhrases
        val isStandaloneGreeting = norm in exactGreetings && (
            lower.trim().trimEnd('?', '.', '!') in exactGreetings ||
                lower.contains("shri") || lower.contains("hey siri") || lower.contains("hey shiri") ||
                    lower.contains("hey bro") || lower.contains("ok bro") || lower.contains("okay bro")
            )

        if (!isIdentity && !isStandaloneGreeting) return null

        val reply = if (isIdentity) {
            when (language) {
                AppLanguage.HINDI -> "नमस्ते! मैं SHRI AI हूँ — आपका हैंड्स-फ़्री पर्सनल AI असिस्टेंट। मैं हिंदी, हिंग्लिश और अंग्रेज़ी में ऑफ़लाइन कॉल, टॉर्च, वॉल्यूम, ऐप्स, रील्स स्क्रॉल, रिमाइंडर, नोट्स और क्रिएटर जानकारी तुरंत संभाल सकता हूँ।"
                AppLanguage.HINGLISH -> "Hello! Main SHRI AI hoon — aapka hands-free personal AI assistant. Main calls, torch, volume, apps open/close, Reels scroll, media, reminders, notes, battery, math aur creator profile bina internet ke turant handle kar sakta hoon."
                AppLanguage.ENGLISH -> "Hello! I am SHRI AI, your hands-free personal AI assistant. I handle calls, flashlight, volume, app control, Reels scrolling, media, reminders, notes, battery, math, and creator details offline right away, plus Gemini answers when online."
            }
        } else {
            when (language) {
                AppLanguage.HINDI -> "नमस्ते! मैं SHRI AI हूँ। बताइए, मैं आपकी क्या मदद कर सकता हूँ?"
                AppLanguage.HINGLISH -> "Hello! Main SHRI AI hoon. Bataiye, kya madad karoon?"
                AppLanguage.ENGLISH -> "Hello! I'm SHRI AI. How can I help you today?"
            }
        }
        return LocalCommandResult.Handled(replyText = reply, actionBadge = "SHRI AI")
    }

    private fun parseOfflineFallback(lower: String, language: AppLanguage): LocalCommandResult.Handled {
        val isGreeting = listOf("hello", "hi", "hey", "namaste", "नमस्ते", "who are you", "tum kaun ho").any { lower.contains(it) }
        val reply = if (isGreeting) {
            when (language) {
                AppLanguage.HINDI -> "नमस्ते! मैं SHRI AI हूँ (ऑफ़लाइन मोड)। बिना इंटरनेट के मैं कॉल, टॉर्च, वॉल्यूम, ऐप्स खोलना/बंद करना, रील्स स्क्रॉल, मीडिया, समय, बैटरी, अलार्म और नोट्स संभाल सकता हूँ।"
                AppLanguage.HINGLISH -> "Hello! Main SHRI AI hoon (Offline Mode). Bina internet ke aap calls, torch, volume, apps open/close, Reels scroll, media, time, battery, alarm aur notes use kar sakte hain."
                AppLanguage.ENGLISH -> "Hello! I am SHRI AI in Offline Mode. I handle calls, flashlight, volume, app launch/exit, Reels scrolling, media, time, battery, alarms, and notes without internet."
            }
        } else {
            when (language) {
                AppLanguage.HINDI -> "इस AI प्रश्न के लिए इंटरनेट कनेक्शन आवश्यक है। ऑफ़लाइन मोड में आप कॉल, टॉर्च, वॉल्यूम, कैमरा/ऐप्स, रील्स स्क्रॉल, मीडिया, समय, बैटरी और नोट्स चला सकते हैं।"
                AppLanguage.HINGLISH -> "Is AI sawaal ke liye internet connection zaroori hai. Offline Mode mein aap call, torch, volume, open camera, next reel, play/pause music, time, battery aur notes use kar sakte hain."
                AppLanguage.ENGLISH -> "This AI question requires an internet connection. While offline, you can still use call controls, flashlight, volume, open apps, Reels scrolling, media playback, time/date, battery, math, alarms, and notes."
            }
        }
        return LocalCommandResult.Handled(replyText = reply, actionBadge = "Offline Mode")
    }
}
