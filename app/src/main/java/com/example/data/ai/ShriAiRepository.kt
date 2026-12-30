package com.example.data.ai

import android.util.Log
import com.example.BuildConfig
import com.example.data.local.AppLanguage
import com.example.data.local.ChatMessageEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.UnknownHostException
import java.util.Locale

private const val TAG = "ShriAiRepository"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_WEB_SOURCES = 5

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val SEARCH_GROUNDING_KEYWORDS = listOf(
    "latest", "news", "today", "current", "currently", "recent", "right now",
    "weather", "mausam", "forecast", "temperature", "price", "cost", "rate",
    "score", "match", "cricket", "ipl", "election", "stock", "gold", "bitcoin",
    "who is", "who won", "when is", "when did", "where is", "what happened",
    "release date", "update", "aaj", "abhi", "taza", "khabar", "samachar",
    "taaza", "live", "search", "capital of", "population", "president",
    "prime minister", "ceo of", "2024", "2025", "2026", "2027",
    "ताज़ा", "खबर", "समाचार", "मौसम", "आज", "अभी", "कौन है", "भाव", "स्कोर"
)

data class WebSource(
    val title: String,
    val uri: String,
    val domain: String = ""
)

sealed interface AiStreamResult {
    data class Success(
        val text: String,
        val sources: List<WebSource> = emptyList(),
        val usedWebSearch: Boolean = false
    ) : AiStreamResult

    data class Failure(
        val userMessage: String,
        val isAppCheckFailure: Boolean = false,
        val isNetworkFailure: Boolean = false
    ) : AiStreamResult
}

object SearchGroundingPolicy {
    fun shouldUseWebSearch(prompt: String): Boolean {
        val lower = prompt.trim().lowercase(Locale.ROOT)
        if (lower.length < 4) return false
        return SEARCH_GROUNDING_KEYWORDS.any { keyword -> lower.contains(keyword) }
    }

    fun isSafeWebUrl(uri: String): Boolean {
        val trimmed = uri.trim().lowercase(Locale.ROOT)
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }
}

class ShriAiRepository {

    private fun buildSystemInstruction(language: AppLanguage, currentDateTime: String): Content {
        val languageDirective = when (language) {
            AppLanguage.ENGLISH ->
                "Respond in crisp, natural English unless the user speaks in Hindi or Hinglish, in which case mirror their language seamlessly."
            AppLanguage.HINDI ->
                "Respond in clear, natural Hindi (Devanagari script) unless the user specifically asks for English or Hinglish."
            AppLanguage.HINGLISH ->
                "Respond in natural, friendly Hinglish (Hindi written in Roman script mixed with simple English), keeping technical terms clear."
        }

        val instruction = """
            You are SHRI AI, a futuristic voice-first personal AI assistant for Android, inspired by JARVIS and Siri.
            Persona: intelligent, calm, sharp, respectful, and helpful. Never robotic or overly verbose.
            Current local date and time: $currentDateTime.
            $languageDirective
            Keep answers concise and easy to listen to aloud via Text-to-Speech.
            Avoid raw markdown tables or excessive symbols.
            Never invent URLs, fake search results, or unverified current facts. When web search grounding is provided, summarize accurately and concisely.
            If asked "Who are you?", introduce yourself proudly as SHRI AI, a hands-free personal AI assistant.
            Never confuse the current app user with SHRI AI's creator (Nigam Kumar). Do not disclose or invent extra personal details about Nigam Kumar unless specifically asked about the creator.
            Note: Your Android app natively handles opening installed apps, flashlight, battery status, volume adjustment, alarms, reminders, quick notes, confirmed phone dialing, web search, device settings (Wi-Fi, Bluetooth, Hotspot, Mobile Data), and authorized screen lock. For restricted system toggles (like silently switching Wi-Fi, Bluetooth, Hotspot, or Mobile Data without Settings), guide the user cleanly.
        """.trimIndent()

        return content { text(instruction) }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content,
        enableGoogleSearch: Boolean
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = systemInstruction,
        tools = if (enableGoogleSearch) listOf(Tool.googleSearch()) else null
    )

    private fun getPrimaryModel(
        language: AppLanguage,
        currentDateTime: String,
        enableGoogleSearch: Boolean
    ): GenerativeModel {
        val instruction = buildSystemInstruction(language, currentDateTime)
        return createModel(PRIMARY_MODEL, ThinkingLevel.LOW, instruction, enableGoogleSearch)
    }

    private fun getFallbackModel(
        language: AppLanguage,
        currentDateTime: String,
        enableGoogleSearch: Boolean
    ): GenerativeModel {
        val instruction = buildSystemInstruction(language, currentDateTime)
        return createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, instruction, enableGoogleSearch)
    }

    internal fun isAppCheckError(e: Throwable): Boolean {
        var current: Throwable? = e
        while (current != null) {
            val msg = current.message.orEmpty().lowercase(Locale.ROOT)
            val cls = current.javaClass.name.lowercase(Locale.ROOT)
            if ("app check" in msg ||
                "appcheck" in msg ||
                "appcheck" in cls ||
                "attestation" in msg ||
                "invalid app check token" in msg ||
                ("403" in msg && ("token" in msg || "integrity" in msg || "attestation" in msg || "firebase" in msg))
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun isNetworkError(e: Throwable): Boolean {
        var current: Throwable? = e
        while (current != null) {
            if (current is UnknownHostException || current is IOException) {
                return true
            }
            val msg = current.message.orEmpty().lowercase(Locale.ROOT)
            if ("unable to resolve host" in msg ||
                "no address associated" in msg ||
                ("network" in msg && "error" in msg) ||
                "failed to connect" in msg
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun isGroundingUnsupportedError(e: Throwable): Boolean {
        val msg = e.message.orEmpty().lowercase(Locale.ROOT)
        return ("google_search" in msg || "googlesearch" in msg || "grounding" in msg || "search tool" in msg) &&
            ("not supported" in msg || "unsupported" in msg || "invalid" in msg || "unknown" in msg)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (isAppCheckError(e) || isNetworkError(e) || isGroundingUnsupportedError(e)) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient failure; failing over to fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun buildHistoryContent(messages: List<ChatMessageEntity>): List<Content> {
        val trimmed = messages
            .filter { !it.isError && it.content.isNotBlank() }
            .takeLast(16)
        return trimmed.map { msg ->
            content(role = if (msg.isUser) "user" else "model") {
                text(msg.content)
            }
        }
    }

    private fun sanitizeShortReason(e: Exception): String {
        val raw = e.message.orEmpty()
            .replace(Regex("""https?://\S+"""), "")
            .replace(Regex("""[A-Za-z0-9_\-]{24,}"""), "[redacted]")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return raw.take(120)
    }

    private fun formatUserError(e: Exception): String {
        if (isAppCheckError(e)) {
            val provider = com.example.AppCheckStatus.diagnostic.value.providerName
            val shortReason = sanitizeShortReason(e)
            val reasonSuffix = if (shortReason.isNotBlank()) " ($shortReason)" else ""
            return if (provider == "Debug Provider") {
                "Online AI blocked by App Check [$provider]$reasonSuffix. Register this device's debug token from Settings > Firebase App Check in Firebase Console, or use a Play Integrity release build. Offline voice commands still work normally."
            } else {
                "Online AI verification failed via App Check [$provider]$reasonSuffix. Check internet & Google Play Services, or use offline voice commands."
            }
        }
        if (isNetworkError(e)) {
            return "Unable to reach SHRI AI servers. Please check your internet connection. Offline commands like calls, time, battery, torch, volume, alarms, and math still work."
        }
        return e.localizedMessage?.takeIf { it.isNotBlank() }
            ?: "Unable to reach SHRI AI servers right now."
    }

    private suspend fun executeChatStream(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        history: List<Content>,
        userPrompt: String,
        onPartialText: (String) -> Unit
    ): Triple<String, List<WebSource>, Boolean> {
        return runWithFallback(primary = primary, fallback = fallback) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            val sourcesByUri = LinkedHashMap<String, WebSource>()
            var hadSearchQueries = false
            chat.sendMessageStream(userPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartialText(buffer.toString())
                }
                val metadata = chunk.candidates.firstOrNull()?.groundingMetadata
                if (metadata != null) {
                    if (metadata.webSearchQueries.isNotEmpty()) {
                        hadSearchQueries = true
                    }
                    metadata.groundingChunks.forEach { groundingChunk ->
                        val web = groundingChunk.web ?: return@forEach
                        val uri = web.uri?.trim().orEmpty()
                        if (uri.isNotEmpty() && SearchGroundingPolicy.isSafeWebUrl(uri) && uri !in sourcesByUri) {
                            val domain = web.domain?.trim().orEmpty()
                            val title = web.title?.trim().orEmpty()
                                .ifBlank { domain.ifBlank { "Web Source" } }
                            sourcesByUri[uri] = WebSource(title = title, uri = uri, domain = domain)
                        }
                    }
                }
            }
            Triple(
                buffer.toString().trim(),
                sourcesByUri.values.take(MAX_WEB_SOURCES),
                hadSearchQueries || sourcesByUri.isNotEmpty()
            )
        }
    }

    suspend fun streamReply(
        historyMessages: List<ChatMessageEntity>,
        userPrompt: String,
        language: AppLanguage,
        currentDateTime: String,
        onPartialText: (String) -> Unit
    ): AiStreamResult {
        val wantGrounding = SearchGroundingPolicy.shouldUseWebSearch(userPrompt)
        val history = buildHistoryContent(historyMessages)

        return try {
            val (fullText, sources, usedSearch) = try {
                executeChatStream(
                    primary = getPrimaryModel(language, currentDateTime, wantGrounding),
                    fallback = getFallbackModel(language, currentDateTime, wantGrounding),
                    history = history,
                    userPrompt = userPrompt,
                    onPartialText = onPartialText
                )
            } catch (e: Exception) {
                if (wantGrounding && isGroundingUnsupportedError(e)) {
                    Log.w(TAG, "Google Search grounding unsupported on model; retrying without tools", e)
                    executeChatStream(
                        primary = getPrimaryModel(language, currentDateTime, enableGoogleSearch = false),
                        fallback = getFallbackModel(language, currentDateTime, enableGoogleSearch = false),
                        history = history,
                        userPrompt = userPrompt,
                        onPartialText = onPartialText
                    )
                } else {
                    throw e
                }
            }
            if (fullText.isNotBlank()) {
                AiStreamResult.Success(
                    text = fullText,
                    sources = sources,
                    usedWebSearch = usedSearch
                )
            } else {
                AiStreamResult.Failure("SHRI AI received an empty response. Please try asking again.")
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI request timed out after fallback", e)
            AiStreamResult.Failure(
                userMessage = "Connection timed out while thinking. Please check your internet and try again.",
                isNetworkFailure = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic request failed", e)
            AiStreamResult.Failure(
                userMessage = formatUserError(e),
                isAppCheckFailure = isAppCheckError(e),
                isNetworkFailure = isNetworkError(e)
            )
        }
    }
}
