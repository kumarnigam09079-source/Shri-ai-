package com.example.data.assistant

import java.util.Locale

internal object AdvancedCommandParsers {
    private val genericCallPhrases = setOf(
        "call lagao", "call lagalo", "call laga lo", "call lagana",
        "call karo", "call kar do", "call karna",
        "phone karo", "phone kar do", "phone lagao", "phone lagalo", "phone laga lo", "phone laga do",
        "isko phone karo", "isko call karo", "isko call lagao", "isko call lagalo", "isko call laga lo",
        "isko phone lagao", "isko phone lagalo", "isko dial karo",
        "inhe call karo", "inhe phone karo", "unhe call karo", "unhe phone karo",
        "call mila do", "number mila do", "kisi ko phone karo", "kisi ko call karo",
        "is number par call karo", "is number pe call karo",
        "make a call", "call someone", "dial a number", "phone someone",
        "कॉल लगाओ", "कॉल लगालो", "कॉल लगा लो", "कॉल करो", "कॉल कर दो",
        "फोन करो", "फोन लगाओ", "फोन लगालो", "फोन लगा लो", "फोन लगा दो",
        "इसको फोन करो", "इसको कॉल करो", "इसको कॉल लगाओ", "इसको कॉल लगालो",
        "इन्हें कॉल करो", "उन्हें कॉल करो", "नंबर मिला दो", "किसी को फोन करो"
    )

    private val yesConfirmPhrases = setOf(
        "haan", "ha", "han", "haan ji", "yes", "yes please", "yeah", "yep",
        "kar do", "call kar do", "laga do", "lagalo", "ok", "okay", "sure", "confirm", "go ahead",
        "हाँ", "हां", "हा", "जी", "कर दो", "लगा दो", "लगालो"
    )

    private val noCancelPhrases = setOf(
        "nahi", "na", "nahin", "no", "nope", "cancel", "stop", "mat karo",
        "rehne do", "don't call", "do not call", "नहीं", "ना", "मत करो", "रद्द"
    )

    fun isAffirmativeConfirmation(rawInput: String): Boolean {
        val cleaned = rawInput.trim().lowercase(Locale.ROOT).trimEnd('.', '!', '?', ',')
        return cleaned in yesConfirmPhrases ||
            yesConfirmPhrases.any { cleaned == it || cleaned.startsWith("$it ") }
    }

    fun isNegativeConfirmation(rawInput: String): Boolean {
        val cleaned = rawInput.trim().lowercase(Locale.ROOT).trimEnd('.', '!', '?', ',')
        return cleaned in noCancelPhrases ||
            noCancelPhrases.any { cleaned == it || cleaned.startsWith("$it ") }
    }

    /**
     * Resolves a spoken choice when multiple contacts share the same name
     * (e.g., "first", "second", "pehla", "doosra", "2", "work", "home", or last 4 digits).
     */
    fun matchDisambiguationChoice(rawInput: String, matches: List<ContactMatch>): Int? {
        if (matches.size <= 1) return null
        val cleaned = rawInput.trim().lowercase(Locale.ROOT).trimEnd('.', '!', '?', ',')
        val ordinalMap = listOf(
            listOf("first", "1st", "one", "1", "pehla", "pahla", "pehle", "number 1", "पहला", "एक") to 0,
            listOf("second", "2nd", "two", "2", "doosra", "dusra", "doosre", "number 2", "दूसरा", "दो") to 1,
            listOf("third", "3rd", "three", "3", "teesra", "tisra", "number 3", "तीसरा", "तीन") to 2,
            listOf("fourth", "4th", "four", "4", "chautha", "number 4", "चौथा", "चार") to 3,
            listOf("fifth", "5th", "five", "5", "paanchva", "panchva", "number 5", "पांचवा", "पाँचवा", "पांच") to 4,
            listOf("sixth", "6th", "six", "6", "chhatha", "number 6", "छठा", "छह") to 5
        )
        for ((aliases, idx) in ordinalMap) {
            if (idx in matches.indices && aliases.any { cleaned == it || cleaned.contains(" $it") || cleaned.startsWith("$it ") }) {
                return idx
            }
        }
        // Check last-4-digits match
        val spokenDigits = cleaned.filter { it.isDigit() }
        if (spokenDigits.length >= 3) {
            val digitIdx = matches.indexOfFirst { m ->
                m.phoneNumber.filter { it.isDigit() }.endsWith(spokenDigits)
            }
            if (digitIdx >= 0) return digitIdx
        }
        // Check label/type match (e.g., "work", "home", "mobile", "office")
        val typeIdx = matches.indexOfFirst { m ->
            m.phoneTypeLabel.isNotBlank() && cleaned.contains(m.phoneTypeLabel.lowercase(Locale.ROOT))
        }
        if (typeIdx >= 0) return typeIdx
        // Check full display name distinction (e.g., "Rahul Sharma" vs "Rahul Verma")
        val nameHits = matches.mapIndexedNotNull { idx, m ->
            val lowerName = m.displayName.lowercase(Locale.ROOT)
            if (lowerName == cleaned || cleaned.contains(lowerName)) idx else null
        }
        if (nameHits.size == 1) return nameHits.first()
        return null
    }

    fun parseNavigationAndLimits(lower: String): LocalCommandResult? {
        // Direct internet / mobile data toggle isn't allowed for regular Android apps
        val internetOffPhrases = listOf(
            "internet band karo", "internet off", "turn off internet", "disable internet",
            "इंटरनेट बंद करो"
        )
        if (internetOffPhrases.any { lower.contains(it) }) {
            return LocalCommandResult.InternetControlUnavailable
        }

        // Back navigation
        val backPhrases = listOf(
            "back jao", "piche jao", "peeche jao", "go back", "navigate back",
            "press back", "पिछली स्क्रीन", "पीछे जाओ", "बैक जाओ"
        )
        if (backPhrases.any { lower == it || lower.contains(it) }) {
            return LocalCommandResult.NavigateBack
        }

        // Home screen navigation
        val homePhrases = listOf(
            "home screen kholo", "home screen par jao", "home jao", "go home",
            "go to home", "open home screen", "show home screen",
            "होम स्क्रीन खोलो", "होम जाओ"
        )
        if (homePhrases.any { lower == it || lower.contains(it) }) {
            return LocalCommandResult.NavigateHome
        }
        return null
    }

    fun parseCallControl(input: String, lower: String): LocalCommandResult? {
        // Answer / Reject / End call
        val answerPhrases = listOf(
            "answer call", "answer incoming call", "pick up call", "accept call",
            "receive call", "call uthao", "phone uthao", "incoming call uthao", "कॉल उठाओ", "फोन उठाओ"
        )
        if (answerPhrases.any { lower.contains(it) }) return LocalCommandResult.AnswerCall

        val rejectPhrases = listOf(
            "reject call", "reject incoming call", "decline call", "cut call",
            "call kaato", "call kaat do", "phone kaat do", "phone kaato", "call mat uthao",
            "कॉल काटो", "फोन काटो", "फोन काट दो"
        )
        if (rejectPhrases.any { lower.contains(it) }) return LocalCommandResult.RejectCall

        val endPhrases = listOf(
            "end call", "end the current call", "hang up", "disconnect call",
            "call band karo", "call kaat do", "phone kaat do", "कॉल बंद करो"
        )
        if (endPhrases.any { lower.contains(it) }) return LocalCommandResult.EndCall

        // Redial & recent calls
        if (listOf(
                "redial", "call last number", "dobara call", "last number par",
                "last number pe", "दोबारा कॉल", "आखिरी नंबर"
            ).any { lower.contains(it) }
        ) {
            return LocalCommandResult.RedialLastNumber
        }
        if (listOf("recent calls", "call history", "call log", "missed calls", "पिछली कॉल").any { lower.contains(it) }) {
            return LocalCommandResult.ShowRecentCalls
        }

        // Speakerphone
        if (lower.contains("speakerphone") || lower.contains("speaker")) {
            val turnOff = listOf("off", "band", "disable", "बंद").any { lower.contains(it) }
            val turnOn = listOf("on", "chalu", "enable", "चालू").any { lower.contains(it) }
            if (turnOff) return LocalCommandResult.SetSpeakerphone(false)
            if (turnOn) return LocalCommandResult.SetSpeakerphone(true)
        }

        // In-call microphone mute/unmute
        if ((lower.contains("mic") || lower.contains("microphone")) && (lower.contains("mute") || lower.contains("unmute"))) {
            return if (lower.contains("unmute")) LocalCommandResult.SetCallMute(false)
            else LocalCommandResult.SetCallMute(true)
        }

        // Strip optional wake prefix and SIM hint
        val simHintRegex = Regex("""(?i)\b(?:from|on|using|via|se)\s+sim\s*([12])\b|\bsim\s*([12])\s+se\b""")
        val simHintMatch = simHintRegex.find(input)
        val simSlot = simHintMatch?.let { m ->
            (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull()
        }
        val stripped = input
            .replace(Regex("""(?i)^(?:hey\s+shri|hey\s+shiri|hey\s+siri|hey\s+bro|ok\s+bro|okay\s+bro|shri)[,\s]+"""), "")
            .replace(Regex("""(?i)^(?:please|pls|ab|zara|yaar)\s+"""), "")
            .replace(Regex("""(?i)^bhai\s+(?!(?:ko|se|par|pe)\b)"""), "")
            .let { if (simHintMatch != null) it.replace(simHintRegex, " ") else it }
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.', '!', '?')
        val strippedLower = stripped.lowercase(Locale.ROOT)

        // Generic call phrases (ask the user who to call instead of guessing!)
        if (strippedLower in genericCallPhrases ||
            strippedLower == "call" ||
            strippedLower == "phone" ||
            strippedLower == "dial" ||
            strippedLower == "कॉल" ||
            strippedLower == "फोन"
        ) {
            return LocalCommandResult.PromptForContact
        }

        // Hindi/Hinglish subject-first contact call patterns:
        // e.g. "Papa ko call karo", "Bhai ko mila do", "Mummy ko call lagalo", "Rahul ko phone lagao"
        val hindiCall = Regex(
            """^(.+?)\s+(?:ko\s+(?:call\s+karo|call\s+kar\s+do|call\s+lagao|call\s+lagalo|call\s+laga\s+lo|call\s+laga\s+do|call\s+mila\s+do|phone\s+karo|phone\s+kar\s+do|phone\s+lagao|phone\s+lagalo|phone\s+laga\s+lo|phone\s+laga\s+do|mila\s+do|mila\s+de|dial\s+karo|number\s+mila\s+do)|se\s+baat\s+karao|par\s+call\s+karo|pe\s+call\s+karo|को\s+(?:कॉल\s+करो|कॉल\s+कर\s+दो|कॉल\s+लगाओ|कॉल\s+लगालो|कॉल\s+लगा\s+लो|कॉल\s+लगा\s+दो|फोन\s+करो|फोन\s+कर\s+दो|फोन\s+लगाओ|फोन\s+लगालो|फोन\s+लगा\s+लो|फोन\s+लगा\s+दो|मिला\s+दो|डायल\s+करो)|से\s+बात\s+कराओ)$""",
            RegexOption.IGNORE_CASE
        ).find(stripped)
        if (hindiCall != null) {
            val target = hindiCall.groupValues[1].trim()
            if (target.isNotBlank()) {
                val lowerTarget = target.lowercase(Locale.ROOT)
                if (isPlaceholderTarget(lowerTarget)) {
                    return LocalCommandResult.PromptForContact
                }
                return classifyCallTarget(target, simSlot)
            }
        }

        // Hindi/Hinglish verb-first contact call patterns:
        // e.g. "call karo papa ko", "phone lagao mummy ko", "call lagalo rahul ko", "कॉल लगाओ पापा को"
        val verbFirstHindi = Regex(
            """^(?:call\s+karo|call\s+kar\s+do|call\s+lagao|call\s+lagalo|call\s+laga\s+lo|call\s+laga\s+do|phone\s+karo|phone\s+kar\s+do|phone\s+lagao|phone\s+lagalo|phone\s+laga\s+lo|phone\s+laga\s+do|कॉल\s+करो|कॉल\s+लगाओ|कॉल\s+लगालो|फोन\s+करो|फोन\s+लगाओ|फोन\s+लगालो)\s+(.+?)(?:\s+(?:ko|को))?$""",
            RegexOption.IGNORE_CASE
        ).find(stripped)
        if (verbFirstHindi != null) {
            val target = verbFirstHindi.groupValues[1].trim()
            if (target.isNotBlank()) {
                if (isPlaceholderTarget(target.lowercase(Locale.ROOT))) {
                    return LocalCommandResult.PromptForContact
                }
                return classifyCallTarget(target, simSlot)
            }
        }

        // English prefix patterns: "Call Papa", "Phone Rahul", "Dial 9876543210", "Make a call to Papa"
        val callPrefix = Regex("""(?i)^(?:make\s+a\s+call\s+to|call|dial|phone|ring)\s+(.+)$""").find(stripped)
        if (callPrefix != null) {
            val target = callPrefix.groupValues[1].trim().trimEnd('.', '!', '?')
            val lowerTarget = target.lowercase(Locale.ROOT)
            val isDeviceCommand = stripped.lowercase(Locale.ROOT).startsWith("phone ") &&
                listOf("lock", "settings", "band", "mute", "unmute", "silent", "battery", "charge", "volume", "off", "ko lock", "storage")
                    .any { lowerTarget == it || lowerTarget.startsWith("$it ") }
            if (target.isNotBlank() && !isDeviceCommand) {
                if (isPlaceholderTarget(lowerTarget)) {
                    return LocalCommandResult.PromptForContact
                }
                return classifyCallTarget(target, simSlot)
            }
        }
        return null
    }

    private fun isPlaceholderTarget(lowerTarget: String): Boolean {
        return lowerTarget in setOf(
            "someone", "a number", "contact", "number",
            "is number", "kisi", "isko", "inhe", "unhe", "usko",
            "इसको", "इन्हें", "उन्हें", "उसको", "किसी"
        )
    }

    private fun classifyCallTarget(target: String, simSlot: Int?): LocalCommandResult {
        val cleanTarget = target
            .replace(Regex("""(?i)^my\s+"""), "")
            .trim()
        val normalizedTarget = when (cleanTarget.lowercase(Locale.ROOT)) {
            "father", "dad", "papa ji" -> "Papa"
            "mother", "mom", "mum", "mummy ji" -> "Mummy"
            else -> cleanTarget
        }
        val digitsOnly = normalizedTarget.filter { it.isDigit() || it == '+' }
        val compact = normalizedTarget.replace(" ", "").replace("-", "").replace("(", "").replace(")", "")
        return if (digitsOnly.length >= 3 && digitsOnly.length == compact.length) {
            LocalCommandResult.ConfirmPhoneCall(
                displayTarget = normalizedTarget,
                phoneNumber = digitsOnly,
                simSlot = simSlot
            )
        } else {
            LocalCommandResult.CallContact(contactName = normalizedTarget, simSlot = simSlot)
        }
    }

    fun parseReelOrScroll(lower: String): LocalCommandResult.ReelAction? {
        val cleaned = lower
            .removePrefix("hey shri").removePrefix("hey shiri").removePrefix("hey siri")
            .removePrefix("hey bro").removePrefix("okay bro").removePrefix("ok bro")
            .removePrefix("shri")
            .trim(',', '.', '!', ' ', ':')

        return when {
            listOf("stop scrolling", "scroll band", "ruko", "रुक जाओ").any { cleaned.contains(it) } ->
                LocalCommandResult.ReelAction(ReelCommand.STOP_SCROLLING)
            listOf("next reel", "next short", "next video", "agli reel", "अगली रील", "reels scroll karo", "reel scroll karo", "रील स्क्रॉल").any { cleaned.contains(it) } ->
                LocalCommandResult.ReelAction(ReelCommand.NEXT)
            listOf("previous reel", "previous short", "prev reel", "last reel", "pichli reel", "pichhli reel", "पिछली रील").any { cleaned.contains(it) } ->
                LocalCommandResult.ReelAction(ReelCommand.PREVIOUS)
            listOf("scroll down", "swipe up", "niche scroll", "नीचे स्क्रॉल").any { cleaned.contains(it) } ->
                LocalCommandResult.ReelAction(ReelCommand.SCROLL_DOWN)
            listOf("scroll up", "swipe down", "upar scroll", "ऊपर स्क्रॉल").any { cleaned.contains(it) } ->
                LocalCommandResult.ReelAction(ReelCommand.SCROLL_UP)
            listOf("pause video", "pause reel", "video roko", "वीडियो रोको").any { cleaned.contains(it) } ->
                LocalCommandResult.ReelAction(ReelCommand.PAUSE)
            listOf("play video", "resume video", "play reel", "video chalao", "वीडियो चलाओ").any { cleaned.contains(it) } ->
                LocalCommandResult.ReelAction(ReelCommand.PLAY)
            else -> null
        }
    }

    fun parseMediaPlayback(lower: String): LocalCommandResult.MediaCommand? {
        return when {
            listOf("next song", "next track", "skip song", "agla gaana").any { lower.contains(it) } ->
                LocalCommandResult.MediaCommand(MediaKeyAction.NEXT)
            listOf("previous song", "previous track", "pichla gaana", "pichhla gaana").any { lower.contains(it) } ->
                LocalCommandResult.MediaCommand(MediaKeyAction.PREVIOUS)
            listOf("pause music", "pause song", "gaana roko", "stop music").any { lower.contains(it) } ->
                LocalCommandResult.MediaCommand(MediaKeyAction.PAUSE)
            listOf("play music", "resume music", "gaana chalao").any { lower.contains(it) } ->
                LocalCommandResult.MediaCommand(MediaKeyAction.PLAY)
            else -> null
        }
    }

    fun parseNotifications(lower: String): LocalCommandResult.ReadNotifications? {
        val phrases = listOf(
            "read notifications", "my notifications", "check notifications",
            "new notifications", "notifications padho", "नोटिफिकेशन पढ़ो"
        )
        return if (phrases.any { lower.contains(it) }) LocalCommandResult.ReadNotifications else null
    }

    fun parseCloseApp(input: String, lower: String): LocalCommandResult.CloseApp? {
        val match = Regex("""(?i)^(?:close|exit|stop|quit)\s+(?:the\s+)?(.+?)(?:\s+app)?$""").find(input)
        if (match != null) {
            val target = match.groupValues[1].trim()
            val excluded = listOf("flashlight", "torch", "call", "scrolling", "volume", "screen", "internet", "wifi", "data")
            if (target.isNotBlank() && excluded.none { target.lowercase(Locale.ROOT).contains(it) }) {
                return LocalCommandResult.CloseApp(target)
            }
        }
        val hindiMatch = Regex("""^(.+?)\s+(?:band karo|बंद करो)$""", RegexOption.IGNORE_CASE).find(input)
        if (hindiMatch != null) {
            val target = hindiMatch.groupValues[1].trim()
            val excluded = listOf("torch", "flashlight", "टॉर्च", "call", "कॉल", "speaker", "volume", "screen", "internet", "इंटरनेट", "wifi", "वाईफाई", "data", "डेटा")
            if (target.isNotBlank() && excluded.none { lower.contains(it) }) {
                return LocalCommandResult.CloseApp(target)
            }
        }
        return null
    }
}
