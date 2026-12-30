package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.assistant.ListeningPhase
import com.example.data.local.AppLanguage
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ReminderEntity
import com.example.ui.AiCoreStatus
import com.example.ui.components.AiStatusBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.JarvisOrb
import com.example.ui.components.QuickActionChip
import com.example.ui.components.ShriBrandLogo
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.ShriTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    aiStatus: AiCoreStatus,
    language: AppLanguage,
    isListening: Boolean,
    listeningPhase: ListeningPhase = ListeningPhase.IDLE,
    isSpeaking: Boolean,
    isMuted: Boolean,
    rmsLevel: Float,
    partialTranscript: String,
    voiceError: String?,
    isOnline: Boolean,
    isWakeWordRunning: Boolean,
    isContinuousConversation: Boolean = false,
    wakeEngineModeLabel: String = "",
    onToggleWakeWord: ((Boolean) -> Unit)? = null,
    lastAssistantMessage: ChatMessageEntity?,
    upcomingReminders: List<ReminderEntity>,
    onMicClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onToggleMute: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onOpenChat: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissVoiceError: () -> Unit
) {
    val hud = ShriTheme.hud
    var inputText by remember { mutableStateOf("") }
    var currentTimeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            currentTimeMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val timeFormatted = remember(currentTimeMillis / 1000) {
        SimpleDateFormat("hh:mm:ss", Locale.getDefault()).format(Date(currentTimeMillis))
    }
    val amPm = remember(currentTimeMillis / 60000) {
        SimpleDateFormat("a", Locale.getDefault()).format(Date(currentTimeMillis)).uppercase()
    }
    val dateFormatted = remember(currentTimeMillis / 60000) {
        SimpleDateFormat("EEEE · dd MMMM yyyy", Locale.getDefault()).format(Date(currentTimeMillis)).uppercase()
    }
    val greeting = remember(language, currentTimeMillis / 3600000) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (language) {
            AppLanguage.HINDI -> when {
                hour < 12 -> "सुप्रभात, मैं तैयार हूँ"
                hour < 17 -> "नमस्कार, क्या सहायता करूँ?"
                else -> "शुभ संध्या, आदेश दें"
            }
            AppLanguage.HINGLISH -> when {
                hour < 12 -> "Good Morning! Main ready hoon."
                hour < 17 -> "Namaste! Bataiye kya madad karoon?"
                else -> "Good Evening! Ready for commands."
            }
            AppLanguage.ENGLISH -> when {
                hour < 12 -> "Good Morning. Ready for your command."
                hour < 17 -> "Good Afternoon. How may I assist?"
                else -> "Good Evening. Systems at your service."
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Top HUD Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                ShriBrandLogo(iconSize = 36.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AiStatusBadge(status = aiStatus)
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("dashboard_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = hud.cyanGlow
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Offline / Wake Word / Continuous Status Pills (always accessible for quick ON/OFF wake control)
            AnimatedVisibility(visible = !isOnline || isWakeWordRunning || isContinuousConversation || onToggleWakeWord != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp)
                ) {
                    if (!isOnline) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = hud.warningColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, hud.warningColor.copy(alpha = 0.55f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WifiOff,
                                    contentDescription = null,
                                    tint = hud.warningColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "OFFLINE · LOCAL CONTROLS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = hud.warningColor
                                )
                            }
                        }
                    }
                    if (onToggleWakeWord != null) {
                        Surface(
                            onClick = { onToggleWakeWord(!isWakeWordRunning) },
                            shape = RoundedCornerShape(50),
                            color = if (isWakeWordRunning) hud.cyanGlow.copy(alpha = 0.16f) else hud.glassSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isWakeWordRunning) hud.cyanGlow.copy(alpha = 0.7f) else hud.glassBorder
                            ),
                            modifier = Modifier.testTag("dashboard_wake_toggle_pill")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isWakeWordRunning) Icons.Filled.Mic else Icons.Filled.MicOff,
                                    contentDescription = if (isWakeWordRunning) "Disable Wake Word" else "Enable Wake Word",
                                    tint = if (isWakeWordRunning) hud.cyanGlow else hud.subtleText,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isWakeWordRunning) {
                                        "5 WAKE WORDS · ON"
                                    } else {
                                        "WAKE WORD OFF"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isWakeWordRunning) hud.cyanGlow else hud.subtleText
                                )
                            }
                        }
                    } else if (isWakeWordRunning) {
                        Surface(
                            onClick = onOpenSettings,
                            shape = RoundedCornerShape(50),
                            color = hud.cyanGlow.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, hud.cyanGlow.copy(alpha = 0.55f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Mic,
                                    contentDescription = null,
                                    tint = hud.cyanGlow,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "5 WAKE WORDS · ON",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = hud.cyanGlow
                                )
                            }
                        }
                    }
                    if (isContinuousConversation) {
                        Surface(
                            onClick = onOpenSettings,
                            shape = RoundedCornerShape(50),
                            color = hud.purpleGlow.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, hud.purpleGlow.copy(alpha = 0.55f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = hud.purpleGlow,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "CONTINUOUS VOICE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = hud.purpleGlow
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Welcome + Live Clock Card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = dateFormatted,
                            style = MaterialTheme.typography.labelSmall,
                            color = hud.subtleText
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = timeFormatted,
                                fontFamily = OrbitronFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = hud.cyanGlow
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = amPm,
                                style = MaterialTheme.typography.labelSmall,
                                color = hud.subtleText,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                        Text(
                            text = language.displayName.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = hud.blueGlow
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Center Animated Neon Blue & Purple AI Core Orb
            JarvisOrb(
                status = aiStatus,
                rmsLevel = rmsLevel,
                onClick = onMicClick,
                size = 244.dp
            )

            // Live Speech Transcript or Voice Error Banner
            AnimatedVisibility(visible = isListening || partialTranscript.isNotBlank(), enter = fadeIn(), exit = fadeOut()) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    borderColor = hud.cyanGlow.copy(alpha = 0.7f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = hud.cyanGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = partialTranscript.ifBlank {
                                when (listeningPhase) {
                                    ListeningPhase.PREPARING ->
                                        if (language == AppLanguage.HINDI) "माइक्रोफ़ोन तैयार हो रहा है..." else "Starting microphone..."
                                    ListeningPhase.PROCESSING ->
                                        if (language == AppLanguage.HINDI) "आवाज़ समझ रहा हूँ..." else "Processing speech..."
                                    else ->
                                        if (language == AppLanguage.HINDI) "सुन रहा हूँ... बोलिए" else "Listening... speak now"
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            AnimatedVisibility(visible = !voiceError.isNullOrBlank(), enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    onClick = onDismissVoiceError,
                    shape = RoundedCornerShape(14.dp),
                    color = hud.warningColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, hud.warningColor.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Text(
                        text = voiceError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = hud.warningColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Primary Voice Control Cluster: Mute | Large Mic | Stop Speaking
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Surface(
                    onClick = onToggleMute,
                    shape = CircleShape,
                    color = if (isMuted) hud.warningColor.copy(alpha = 0.18f) else hud.glassSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isMuted) hud.warningColor.copy(alpha = 0.7f) else hud.glassBorder
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("dashboard_mute_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            contentDescription = stringResource(R.string.cd_mute_voice),
                            tint = if (isMuted) hud.warningColor else hud.cyanGlow,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Large futuristic Microphone button
                Surface(
                    onClick = onMicClick,
                    shape = CircleShape,
                    color = if (isListening) hud.cyanGlow else hud.glassSurface,
                    border = BorderStroke(
                        2.dp,
                        Brush.linearGradient(listOf(hud.cyanGlow, hud.blueGlow))
                    ),
                    shadowElevation = if (isListening) 14.dp else 6.dp,
                    modifier = Modifier
                        .size(68.dp)
                        .testTag("dashboard_mic_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isListening) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = stringResource(R.string.cd_mic_button),
                            tint = if (isListening) Color(0xFF030712) else hud.cyanGlow,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Surface(
                    onClick = onStopSpeaking,
                    enabled = isSpeaking,
                    shape = CircleShape,
                    color = if (isSpeaking) hud.errorColor.copy(alpha = 0.18f) else hud.glassSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isSpeaking) hud.errorColor.copy(alpha = 0.75f) else hud.glassBorder.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("dashboard_stop_speaking_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = stringResource(R.string.cd_stop_speaking),
                            tint = if (isSpeaking) hud.errorColor else hud.subtleText.copy(alpha = 0.5f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Direct Chat Input on Smart Dashboard
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                contentPadding = PaddingValues(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = when (language) {
                                    AppLanguage.HINDI -> "SHRI AI से कुछ भी पूछें..."
                                    AppLanguage.HINGLISH -> "SHRI AI se kuch bhi poochhein..."
                                    AppLanguage.ENGLISH -> "Ask SHRI AI anything..."
                                },
                                color = hud.subtleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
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
                                if (inputText.isNotBlank()) {
                                    onSendPrompt(inputText)
                                    inputText = ""
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_prompt_input")
                    )
                    FilledIconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onSendPrompt(inputText)
                                inputText = ""
                            }
                        },
                        enabled = inputText.isNotBlank(),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = hud.cyanGlow,
                            contentColor = Color(0xFF030712),
                            disabledContainerColor = hud.cyanGlow.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.testTag("dashboard_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_message)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Quick Personal Assistant Action Chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                QuickActionChip(
                    label = if (language == AppLanguage.HINDI) "समय क्या है?" else "Time & Date",
                    icon = Icons.Filled.Schedule,
                    onClick = { onSendPrompt("What is the time and date?") }
                )
                QuickActionChip(
                    label = if (language == AppLanguage.HINDI) "टॉर्च चालू" else "Torch On",
                    icon = Icons.Filled.FlashlightOn,
                    onClick = { onSendPrompt("Turn on flashlight") }
                )
                QuickActionChip(
                    label = if (language == AppLanguage.HINDI) "आवाज़ बढ़ाओ" else "Volume Up",
                    icon = Icons.Filled.VolumeUp,
                    onClick = { onSendPrompt("Volume up") }
                )
                QuickActionChip(
                    label = if (language == AppLanguage.HINDI) "कैमरा खोलो" else "Open Camera",
                    icon = Icons.Filled.PhoneAndroid,
                    onClick = { onSendPrompt("Open Camera") }
                )
                QuickActionChip(
                    label = if (language == AppLanguage.HINDI) "बैटरी" else "Battery",
                    icon = Icons.Filled.BatteryStd,
                    onClick = { onSendPrompt("Battery status") }
                )
                QuickActionChip(
                    label = "Search Web",
                    icon = Icons.Filled.Search,
                    onClick = { onSendPrompt("Search latest space news") }
                )
                QuickActionChip(
                    label = "Lock Screen",
                    icon = Icons.Filled.Lock,
                    onClick = { onSendPrompt("Lock screen") }
                )
                QuickActionChip(
                    label = "10 km → mi",
                    icon = Icons.Filled.SwapHoriz,
                    onClick = { onSendPrompt("10 km to miles") }
                )
                QuickActionChip(
                    label = "15% of 2400",
                    icon = Icons.Filled.Calculate,
                    onClick = { onSendPrompt("Calculate 15% of 2400") }
                )
                QuickActionChip(
                    label = "Open YouTube",
                    icon = Icons.Filled.OpenInBrowser,
                    onClick = { onSendPrompt("Open YouTube") }
                )
                QuickActionChip(
                    label = "Reminders",
                    icon = Icons.Filled.Alarm,
                    onClick = onOpenReminders
                )
                QuickActionChip(
                    label = if (language == AppLanguage.HINDI) "तुम कौन हो?" else "Who are you?",
                    icon = Icons.Outlined.AutoAwesome,
                    onClick = { onSendPrompt("Who are you?") }
                )
            }

            // Recent Reply Preview Card (if conversation exists)
            if (lastAssistantMessage != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    onClick = onOpenChat,
                    shape = RoundedCornerShape(18.dp),
                    color = hud.glassSurface,
                    border = BorderStroke(1.dp, hud.glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "LATEST RESPONSE",
                                style = MaterialTheme.typography.labelSmall,
                                color = hud.cyanGlow
                            )
                            Text(
                                text = "OPEN CHAT →",
                                style = MaterialTheme.typography.labelSmall,
                                color = hud.blueGlow
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = lastAssistantMessage.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Active Reminders Preview Strip
            if (upcomingReminders.isNotEmpty()) {
                val nextReminder = upcomingReminders.first()
                val dueTime = SimpleDateFormat("hh:mm a", Locale.getDefault())
                    .format(Date(nextReminder.triggerAtMillis))
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    onClick = onOpenReminders,
                    shape = RoundedCornerShape(16.dp),
                    color = hud.blueGlow.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, hud.blueGlow.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .background(hud.blueGlow.copy(alpha = 0.25f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Alarm,
                                contentDescription = null,
                                tint = hud.cyanGlow,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = nextReminder.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Scheduled for $dueTime · ${upcomingReminders.size} active",
                                style = MaterialTheme.typography.labelSmall,
                                color = hud.subtleText
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}
