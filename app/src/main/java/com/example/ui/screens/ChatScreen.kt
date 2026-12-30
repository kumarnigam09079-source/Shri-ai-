package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.WebSource
import com.example.data.assistant.ListeningPhase
import com.example.data.local.AppLanguage
import com.example.data.local.ChatMessageEntity
import com.example.ui.AiCoreStatus
import com.example.ui.components.AiStatusBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.TypingWaveIndicator
import com.example.ui.theme.ShriTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    messages: List<ChatMessageEntity>,
    streamingReply: String?,
    isGenerating: Boolean,
    aiStatus: AiCoreStatus,
    language: AppLanguage,
    isListening: Boolean,
    listeningPhase: ListeningPhase = ListeningPhase.IDLE,
    isSpeaking: Boolean,
    isMuted: Boolean,
    partialTranscript: String,
    voiceError: String?,
    messageSources: Map<Long, List<WebSource>> = emptyMap(),
    onSendMessage: (String) -> Unit,
    onNewChat: () -> Unit,
    onClearChat: () -> Unit,
    onMicClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onToggleMute: () -> Unit,
    onSpeakMessage: (String) -> Unit,
    onRetryLast: () -> Unit,
    onDismissVoiceError: () -> Unit,
    onCopiedFeedback: () -> Unit
) {
    val hud = ShriTheme.hud
    var inputText by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val clipboardManager = LocalClipboardManager.current

    val totalItems = messages.size + (if (isGenerating || !streamingReply.isNullOrEmpty()) 1 else 0)
    LaunchedEffect(totalItems, streamingReply?.length) {
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear current chat?") },
            text = { Text("All messages in this conversation will be permanently removed.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearChat()
                    }
                ) { Text("Clear", color = hud.errorColor) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .imePadding()
        ) {
            // Chat Top Header Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "SHRI CHAT",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AiStatusBadge(status = aiStatus)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSpeaking) {
                        IconButton(onClick = onStopSpeaking, modifier = Modifier.testTag("chat_stop_speaking")) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = stringResource(R.string.cd_stop_speaking),
                                tint = hud.errorColor
                            )
                        }
                    }
                    IconButton(onClick = onToggleMute, modifier = Modifier.testTag("chat_mute_button")) {
                        Icon(
                            imageVector = if (isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            contentDescription = stringResource(R.string.cd_mute_voice),
                            tint = if (isMuted) hud.warningColor else hud.cyanGlow
                        )
                    }
                    IconButton(onClick = onNewChat, modifier = Modifier.testTag("chat_new_button")) {
                        Icon(
                            imageVector = Icons.Filled.AddComment,
                            contentDescription = stringResource(R.string.cd_new_chat),
                            tint = hud.cyanGlow
                        )
                    }
                    IconButton(
                        onClick = { if (messages.isNotEmpty()) showClearDialog = true },
                        enabled = messages.isNotEmpty(),
                        modifier = Modifier.testTag("chat_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = stringResource(R.string.cd_clear_chat),
                            tint = if (messages.isNotEmpty()) hud.subtleText else hud.subtleText.copy(alpha = 0.35f)
                        )
                    }
                }
            }

            // Messages area
            if (messages.isEmpty() && !isGenerating) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(hud.cyanGlow.copy(alpha = 0.14f))
                                .border(1.dp, hud.cyanGlow.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = hud.cyanGlow,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "How can SHRI AI help?",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Ask in English, हिन्दी, or Hinglish. Try commands for time, math, websites, or reminders.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = hud.subtleText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        val suggestions = listOf(
                            "Hello SHRI AI! Who are you?",
                            "Explain quantum computing simply",
                            "Remind me in 5 minutes to drink water",
                            "Aaj ki date aur time batao"
                        )
                        suggestions.forEach { prompt ->
                            Surface(
                                onClick = { onSendMessage(prompt) },
                                shape = RoundedCornerShape(14.dp),
                                color = hud.glassSurface,
                                border = BorderStroke(1.dp, hud.glassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(
                                    text = prompt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(messages, key = { it.id }) { msg ->
                        ChatBubble(
                            message = msg,
                            sources = messageSources[msg.id].orEmpty(),
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(msg.content))
                                onCopiedFeedback()
                            },
                            onSpeak = { onSpeakMessage(msg.content) },
                            onRetry = if (msg.isError) onRetryLast else null
                        )
                    }

                    if (isGenerating || !streamingReply.isNullOrEmpty()) {
                        item(key = "streaming_indicator") {
                            StreamingBubble(partialText = streamingReply.orEmpty())
                        }
                    }
                }
            }

            // Live voice transcript bar while listening
            AnimatedVisibility(visible = isListening) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = hud.cyanGlow.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = partialTranscript.ifBlank {
                            when (listeningPhase) {
                                ListeningPhase.PREPARING -> "Starting microphone (${language.displayName})..."
                                ListeningPhase.PROCESSING -> "Processing speech..."
                                else -> "Listening (${language.displayName})... Tap mic to finish"
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = hud.cyanGlow,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            AnimatedVisibility(visible = !voiceError.isNullOrBlank()) {
                Surface(
                    onClick = onDismissVoiceError,
                    shape = RoundedCornerShape(12.dp),
                    color = hud.warningColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, hud.warningColor.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("chat_voice_error_banner")
                ) {
                    Text(
                        text = voiceError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = hud.warningColor,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            // Bottom composer bar
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    IconButton(
                        onClick = onMicClick,
                        modifier = Modifier.testTag("chat_mic_button")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = stringResource(R.string.cd_mic_button),
                            tint = if (isListening) hud.errorColor else hud.cyanGlow
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = when (language) {
                                    AppLanguage.HINDI -> "अपना संदेश लिखें..."
                                    AppLanguage.HINGLISH -> "Apna message likhein..."
                                    AppLanguage.ENGLISH -> "Message SHRI AI..."
                                },
                                color = hud.subtleText
                            )
                        },
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedTextColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                            cursorColor = hud.cyanGlow
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank() && !isGenerating) {
                                    onSendMessage(inputText)
                                    inputText = ""
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_message_input")
                    )

                    FilledIconButton(
                        onClick = {
                            if (inputText.isNotBlank() && !isGenerating) {
                                onSendMessage(inputText)
                                inputText = ""
                            }
                        },
                        enabled = inputText.isNotBlank() && !isGenerating,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = hud.cyanGlow,
                            contentColor = Color(0xFF030712),
                            disabledContainerColor = hud.cyanGlow.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_message)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessageEntity,
    sources: List<WebSource> = emptyList(),
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
    onRetry: (() -> Unit)?
) {
    val hud = ShriTheme.hud
    val uriHandler = LocalUriHandler.current
    val timeLabel = remember(message.timestamp) {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(message.timestamp))
    }

    val bubbleShape = if (message.isUser) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    } else {
        RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    }

    val borderColor = when {
        message.isError -> hud.errorColor.copy(alpha = 0.7f)
        message.isUser -> hud.blueGlow.copy(alpha = 0.55f)
        else -> hud.glassBorder
    }

    val containerColor = when {
        message.isError -> hud.errorColor.copy(alpha = 0.14f)
        message.isUser -> hud.userBubble
        else -> hud.aiBubble
    }

    Column(
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            shape = bubbleShape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                if (!message.isUser) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        if (message.isError) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = hud.errorColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = if (message.isError) "SYSTEM ALERT" else "SHRI AI",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (message.isError) hud.errorColor else hud.cyanGlow
                        )
                        if (!message.actionBadge.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        (if (message.isError) hud.errorColor else hud.cyanGlow).copy(alpha = 0.16f)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = message.actionBadge.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (message.isError) hud.errorColor else hud.cyanGlow
                                )
                            }
                        }
                    }
                }

                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                if (sources.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Sources",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = hud.cyanGlow
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        sources.forEach { source ->
                            Surface(
                                onClick = {
                                    runCatching { uriHandler.openUri(source.uri) }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = hud.cyanGlow.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.4f)),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.OpenInNew,
                                        contentDescription = "Open source",
                                        tint = hud.cyanGlow,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = source.title.take(28),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = hud.subtleText
                    )
                    if (!message.isUser && !message.isError) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onSpeak) {
                                Icon(
                                    imageVector = Icons.Filled.VolumeUp,
                                    contentDescription = stringResource(R.string.cd_speak_message),
                                    tint = hud.cyanGlow,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onCopy) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.cd_copy_message),
                                    tint = hud.subtleText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (message.isError && onRetry != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onRetry,
                        border = BorderStroke(1.dp, hud.errorColor.copy(alpha = 0.65f)),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = hud.errorColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", color = hud.errorColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingBubble(partialText: String) {
    val hud = ShriTheme.hud
    Surface(
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
        color = hud.aiBubble,
        border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.5f)),
        modifier = Modifier.widthIn(max = 310.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = "SHRI AI",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = hud.cyanGlow
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (partialText.isBlank()) {
                TypingWaveIndicator()
            } else {
                Text(
                    text = partialText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}
