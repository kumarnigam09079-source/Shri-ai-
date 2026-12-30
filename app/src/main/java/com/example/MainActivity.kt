package com.example

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.assistant.EXTRA_INITIAL_COMMAND
import com.example.data.assistant.EXTRA_OPEN_TAB
import com.example.data.assistant.EXTRA_START_VOICE_COMMAND
import com.example.data.assistant.EXTRA_WAKE_WORD_TYPE
import com.example.data.assistant.HeyShriWakeService
import com.example.data.assistant.ReminderScheduler
import com.example.ui.ShriAiViewModel
import com.example.ui.UiEvent
import com.example.ui.components.ShriHudBackground
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ConfirmCallDialog
import com.example.ui.screens.ControlCenterScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PermissionSetupDialog
import com.example.ui.screens.RecentCallsDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SinglePermissionPromptDialog
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.WakeDiagnosticsScreen
import com.example.ui.theme.ShriAiTheme
import com.example.ui.theme.ShriTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

enum class ShriTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD("dashboard", R.string.nav_dashboard, Icons.Filled.Home, Icons.Outlined.Home, "nav_dashboard"),
    CONTROLS("controls", R.string.nav_controls, Icons.Filled.Tune, Icons.Outlined.Tune, "nav_controls"),
    CHAT("chat", R.string.nav_chat, Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chat"),
    HISTORY("history", R.string.nav_history, Icons.Filled.History, Icons.Outlined.History, "nav_history"),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

data class ExternalLaunchRequest(
    val id: Long = System.nanoTime(),
    val startVoice: Boolean = false,
    val initialCommand: String? = null,
    val wakeWordTypeId: String? = null,
    val openTab: String? = null
)

class MainActivity : ComponentActivity() {
    private val launchRequestFlow = MutableStateFlow<ExternalLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        handleExternalIntent(intent)

        // STEP 2: Enable edge-to-edge rendering
        enableEdgeToEdge()

        // STEP 3: Render Compose UI
        setContent {
            val externalRequest by launchRequestFlow.collectAsStateWithLifecycle()
            ShriAiAppRoot(
                externalRequest = externalRequest,
                onExternalRequestConsumed = { launchRequestFlow.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
        handleExternalIntent(intent)
    }

    private fun handleExternalIntent(intent: Intent?) {
        if (intent == null) return
        val startVoice = intent.getBooleanExtra(EXTRA_START_VOICE_COMMAND, false)
        val initialCommand = intent.getStringExtra(EXTRA_INITIAL_COMMAND)?.takeIf { it.isNotBlank() }
        val wakeWordTypeId = intent.getStringExtra(EXTRA_WAKE_WORD_TYPE)?.takeIf { it.isNotBlank() }
        val openTab = intent.getStringExtra(EXTRA_OPEN_TAB)?.takeIf { it.isNotBlank() }
        if (startVoice || initialCommand != null || wakeWordTypeId != null || openTab != null) {
            launchRequestFlow.value = ExternalLaunchRequest(
                startVoice = startVoice,
                initialCommand = initialCommand,
                wakeWordTypeId = wakeWordTypeId,
                openTab = openTab
            )
            intent.removeExtra(EXTRA_START_VOICE_COMMAND)
            intent.removeExtra(EXTRA_INITIAL_COMMAND)
            intent.removeExtra(EXTRA_WAKE_WORD_TYPE)
            intent.removeExtra(EXTRA_OPEN_TAB)
        }
    }
}

@Composable
fun ShriAiAppRoot(
    vm: ShriAiViewModel = viewModel(),
    externalRequest: ExternalLaunchRequest? = null,
    onExternalRequestConsumed: () -> Unit = {}
) {
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val aiStatus by vm.aiStatus.collectAsStateWithLifecycle()
    val isOnline by vm.isOnline.collectAsStateWithLifecycle()
    val isWakeWordRunning by vm.isWakeWordRunning.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val quickNotes by vm.quickNotes.collectAsStateWithLifecycle()
    val messages by vm.activeMessages.collectAsStateWithLifecycle()
    val isGenerating by vm.isGenerating.collectAsStateWithLifecycle()
    val streamingReply by vm.streamingReply.collectAsStateWithLifecycle()
    val isListening by vm.isListening.collectAsStateWithLifecycle()
    val listeningPhase by vm.listeningPhase.collectAsStateWithLifecycle()
    val isSpeaking by vm.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by vm.partialTranscript.collectAsStateWithLifecycle()
    val rmsLevel by vm.rmsLevel.collectAsStateWithLifecycle()
    val voiceError by vm.voiceError.collectAsStateWithLifecycle()
    val availableVoices by vm.availableVoices.collectAsStateWithLifecycle()
    val pendingPhoneCall by vm.pendingPhoneCall.collectAsStateWithLifecycle()
    val permissionPrompt by vm.permissionPrompt.collectAsStateWithLifecycle()
    val isDeviceAdminActive by vm.isDeviceAdminActive.collectAsStateWithLifecycle()
    val appCheckDiagnostic by vm.appCheckDiagnostic.collectAsStateWithLifecycle()
    val controlState by vm.controlState.collectAsStateWithLifecycle()
    val wakeDiagnostics by vm.wakeDiagnostics.collectAsStateWithLifecycle()
    val voskModelStates by vm.voskModelStates.collectAsStateWithLifecycle()
    val messageSources by vm.messageSources.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showSplash by rememberSaveable { mutableStateOf(true) }
    var currentTab by rememberSaveable { mutableStateOf(ShriTab.DASHBOARD) }
    var historyInitialTab by rememberSaveable { mutableIntStateOf(0) }
    var showPermissionsDialog by rememberSaveable { mutableStateOf(false) }
    var showWakeDiagnostics by rememberSaveable { mutableStateOf(false) }
    var hasNotificationPermission by remember {
        mutableStateOf(ReminderScheduler.hasNotificationPermission(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    HeyShriWakeService.isAppInForeground = true
                    hasNotificationPermission = ReminderScheduler.hasNotificationPermission(context)
                    vm.refreshPermissionsAndStatus()
                }
                Lifecycle.Event.ON_STOP -> {
                    HeyShriWakeService.isAppInForeground = false
                    vm.onHostStopped()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            HeyShriWakeService.isAppInForeground = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val deviceAdminLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        vm.refreshDeviceAdminStatus()
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        vm.refreshPermissionsAndStatus()
    }

    val systemConfirmationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        vm.refreshPermissionsAndStatus()
    }

    val phonePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        vm.refreshPermissionsAndStatus()
    }

    val lastSinglePermission = remember { mutableStateOf<String?>(null) }
    val singlePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val perm = lastSinglePermission.value
        lastSinglePermission.value = null
        if (perm != null) {
            vm.onSinglePermissionResult(perm, granted)
        } else {
            vm.refreshPermissionsAndStatus()
        }
    }

    val systemSpeechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            vm.onSystemSpeechResult(matches?.firstOrNull())
        } else {
            vm.onSystemSpeechResult(null)
        }
    }

    val pendingWakeWordToggle = remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val wasForWakeWord = pendingWakeWordToggle.value
        pendingWakeWordToggle.value = false
        if (granted) {
            if (wasForWakeWord) {
                vm.setWakeWordEnabled(true)
            } else {
                vm.onMicPermissionGranted()
            }
        } else {
            val activity = context as? Activity
            val permanentlyDenied = activity != null &&
                !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.RECORD_AUDIO
                )
            scope.launch {
                val msg = if (permanentlyDenied) {
                    "Microphone permission is blocked. Enable it in App Settings to talk to SHRI AI."
                } else {
                    "Microphone permission is required for voice commands."
                }
                val res = snackbarHostState.showSnackbar(
                    message = msg,
                    actionLabel = "Settings",
                    duration = SnackbarDuration.Long
                )
                if (res == SnackbarResult.ActionPerformed) {
                    val settingsIntent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    context.startActivity(settingsIntent)
                }
            }
        }
        vm.refreshPermissionsAndStatus()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        vm.refreshPermissionsAndStatus()
        if (!granted) {
            scope.launch {
                snackbarHostState.showSnackbar("Enable notifications to receive reminder alerts.")
            }
        }
    }

    val triggerVoiceInput: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            vm.toggleListening()
        } else {
            pendingWakeWordToggle.value = false
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val toggleWakeWord: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            vm.setWakeWordEnabled(false)
        } else {
            val micGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (micGranted) {
                vm.setWakeWordEnabled(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !ReminderScheduler.hasNotificationPermission(context)
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                pendingWakeWordToggle.value = true
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            hasNotificationPermission = true
        }
    }

    LaunchedEffect(externalRequest?.id) {
        val req = externalRequest ?: return@LaunchedEffect
        showSplash = false
        when (req.openTab) {
            "controls" -> currentTab = ShriTab.CONTROLS
            "chat" -> currentTab = ShriTab.CHAT
            "history" -> currentTab = ShriTab.HISTORY
            "settings" -> currentTab = ShriTab.SETTINGS
            else -> currentTab = ShriTab.DASHBOARD
        }
        if (!req.wakeWordTypeId.isNullOrBlank()) {
            vm.handleWakeWordActivatedById(req.wakeWordTypeId, req.initialCommand)
        } else if (!req.initialCommand.isNullOrBlank()) {
            vm.sendMessage(req.initialCommand, fromVoice = true, navigateToChat = true)
        } else if (req.startVoice) {
            delay(250L)
            triggerVoiceInput()
        }
        onExternalRequestConsumed()
    }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is UiEvent.OpenUrl -> vm.launchSafeUrl(event.url)
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.LaunchSystemSpeechDialog -> {
                    try {
                        systemSpeechLauncher.launch(event.intent)
                    } catch (_: ActivityNotFoundException) {
                        vm.onSystemSpeechUnavailable()
                    } catch (_: Exception) {
                        vm.onSystemSpeechUnavailable()
                    }
                }
                is UiEvent.RequestDeviceAdmin -> {
                    try {
                        deviceAdminLauncher.launch(event.intent)
                    } catch (_: Exception) {
                        snackbarHostState.showSnackbar("Device Admin settings unavailable on this device.")
                    }
                }
                is UiEvent.RequestRoleIntent -> {
                    try {
                        roleLauncher.launch(event.intent)
                    } catch (_: Exception) {
                        snackbarHostState.showSnackbar("Default Dialer role prompt unavailable on this device.")
                    }
                }
                is UiEvent.RequestRuntimePermissions -> {
                    try {
                        phonePermissionsLauncher.launch(event.permissions)
                    } catch (_: Exception) {
                        snackbarHostState.showSnackbar("Could not request phone permissions.")
                    }
                }
                is UiEvent.RequestSinglePermission -> {
                    try {
                        lastSinglePermission.value = event.permission
                        singlePermissionLauncher.launch(event.permission)
                    } catch (_: Exception) {
                        lastSinglePermission.value = null
                        snackbarHostState.showSnackbar("Could not launch permission dialog.")
                    }
                }
                is UiEvent.LaunchSystemConfirmation -> {
                    try {
                        systemConfirmationLauncher.launch(event.intent)
                    } catch (_: Exception) {
                        snackbarHostState.showSnackbar("System confirmation dialog unavailable on this device.")
                    }
                }
                UiEvent.RequestContinuousListen -> {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        vm.onMicPermissionGranted()
                    }
                }
                UiEvent.RequestMicPermission -> {
                    pendingWakeWordToggle.value = false
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
                UiEvent.RequestNotificationPermission -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                UiEvent.NavigateToChat -> currentTab = ShriTab.CHAT
            }
        }
    }

    BackHandler(enabled = !showSplash && (showWakeDiagnostics || currentTab != ShriTab.DASHBOARD)) {
        if (showWakeDiagnostics) showWakeDiagnostics = false else currentTab = ShriTab.DASHBOARD
    }

    val callConfirmation = pendingPhoneCall
    if (callConfirmation != null) {
        ConfirmCallDialog(
            pending = callConfirmation,
            onSelectMatch = vm::selectPendingCallMatch,
            onSelectSim = vm::selectPendingCallSim,
            onConfirmDirectCall = { vm.confirmPendingCall(useDirectCall = true) },
            onConfirmOpenDialer = { vm.confirmPendingCall(useDirectCall = false) },
            onDismiss = vm::dismissPendingCall
        )
    }

    if (showPermissionsDialog) {
        PermissionSetupDialog(
            permissions = controlState.permissions,
            onDismiss = { showPermissionsDialog = false },
            onRequestMicrophone = {
                pendingWakeWordToggle.value = false
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onRequestNotifications = requestNotifications,
            onRequestPhonePermissions = vm::requestPhonePermissions,
            onRequestDefaultDialer = vm::requestDefaultDialerRole,
            onOpenAccessibility = vm::openAccessibilitySettings,
            onOpenNotificationListener = vm::openNotificationListenerSettings,
            onRequestDeviceAdmin = vm::requestDeviceAdminActivation,
            onOpenBatterySettings = vm::openBatteryOptimizationSettings,
            onOpenOverlaySettings = vm::openOverlayPermissionSettings,
            onRequestContactsOnly = vm::requestContactsPermissionOnly,
            onRequestCallPhoneOnly = vm::requestCallPhonePermissionOnly,
            onRequestPhoneStateOnly = vm::requestPhoneStatePermissionOnly
        )
    }

    val activePermissionPrompt = permissionPrompt
    if (activePermissionPrompt != null) {
        SinglePermissionPromptDialog(
            title = activePermissionPrompt.title,
            explanation = activePermissionPrompt.explanation,
            settingsSteps = activePermissionPrompt.settingsSteps,
            isDeniedGuidance = activePermissionPrompt.isDeniedGuidance,
            onAllow = vm::confirmPermissionPromptAllow,
            onOpenSettings = vm::openAppSettingsFromPrompt,
            onDismiss = vm::dismissPermissionPrompt
        )
    }

    if (controlState.showRecentCallsDialog) {
        RecentCallsDialog(
            calls = controlState.recentCalls,
            onDismiss = vm::dismissRecentCallsDialog,
            onSelectCall = vm::selectRecentCallToDial
        )
    }

    ShriAiTheme(darkTheme = prefs.isDarkTheme) {
        AnimatedContent(
            targetState = showSplash,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "splash_transition"
        ) { inSplash ->
            if (inSplash) {
                SplashScreen(onFinished = { showSplash = false })
            } else {
                val hud = ShriTheme.hud
                val lastAssistant = remember(messages) {
                    messages.lastOrNull { !it.isUser && !it.isError }
                }
                val activeReminders = remember(reminders) {
                    reminders.filter { !it.isCompleted }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    ShriHudBackground(showBackdropArt = currentTab == ShriTab.DASHBOARD || currentTab == ShriTab.CHAT) {
                        Scaffold(
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets.safeDrawing,
                            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                            bottomBar = {
                                if (!useRail) {
                                    NavigationBar(
                                        containerColor = hud.glassSurface,
                                        tonalElevation = 0.dp,
                                        windowInsets = WindowInsets.navigationBars
                                    ) {
                                        ShriTab.entries.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = {
                                                    if (tab == ShriTab.HISTORY) historyInitialTab = 0
                                                    currentTab = tab
                                                },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = stringResource(tab.labelRes)
                                                    )
                                                },
                                                label = { Text(stringResource(tab.labelRes)) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = hud.cyanGlow,
                                                    selectedTextColor = hud.cyanGlow,
                                                    indicatorColor = hud.cyanGlow.copy(alpha = 0.16f),
                                                    unselectedIconColor = hud.subtleText,
                                                    unselectedTextColor = hud.subtleText
                                                ),
                                                modifier = Modifier.testTag(tab.testTag)
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                if (useRail) {
                                    NavigationRail(
                                        containerColor = hud.glassSurface,
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .statusBarsPadding()
                                            .windowInsetsPadding(WindowInsets.navigationBars)
                                    ) {
                                        ShriTab.entries.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = {
                                                    if (tab == ShriTab.HISTORY) historyInitialTab = 0
                                                    currentTab = tab
                                                },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = stringResource(tab.labelRes)
                                                    )
                                                },
                                                label = { Text(stringResource(tab.labelRes)) },
                                                colors = NavigationRailItemDefaults.colors(
                                                    selectedIconColor = hud.cyanGlow,
                                                    selectedTextColor = hud.cyanGlow,
                                                    indicatorColor = hud.cyanGlow.copy(alpha = 0.16f),
                                                    unselectedIconColor = hud.subtleText,
                                                    unselectedTextColor = hud.subtleText
                                                ),
                                                modifier = Modifier
                                                    .padding(vertical = 4.dp)
                                                    .testTag(tab.testTag)
                                            )
                                        }
                                    }
                                }

                                Box(modifier = Modifier.weight(1f)) {
                                    if (showWakeDiagnostics) {
                                        WakeDiagnosticsScreen(
                                            diagnostics = wakeDiagnostics,
                                            isWakeWordRunning = isWakeWordRunning,
                                            voskModelStates = voskModelStates,
                                            onBack = { showWakeDiagnostics = false },
                                            onToggleWakeWord = toggleWakeWord,
                                            onRequestMicPermission = {
                                                pendingWakeWordToggle.value = false
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            },
                                            onDownloadModel = vm::downloadVoskModel,
                                            onDeleteModel = vm::deleteVoskModel,
                                            onRunMatcherTest = vm::runMatcherSelfTest,
                                            onRefreshStatus = vm::refreshPermissionsAndStatus,
                                            onOpenOfflineSpeechSettings = vm::openOfflineSpeechSettings,
                                            onOpenBatterySettings = vm::openBatteryOptimizationSettings,
                                            onOpenOverlaySettings = vm::openOverlayPermissionSettings,
                                            onPreviewSiriPopup = vm::previewSiriPopup
                                        )
                                    } else AnimatedContent(
                                        targetState = currentTab,
                                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                                        label = "tab_content"
                                    ) { tab ->
                                        when (tab) {
                                            ShriTab.DASHBOARD -> DashboardScreen(
                                                aiStatus = aiStatus,
                                                language = prefs.language,
                                                isListening = isListening,
                                                listeningPhase = listeningPhase,
                                                isSpeaking = isSpeaking,
                                                isMuted = prefs.isMuted,
                                                rmsLevel = rmsLevel,
                                                partialTranscript = partialTranscript,
                                                voiceError = voiceError,
                                                isOnline = controlState.isEffectiveOnline,
                                                isWakeWordRunning = isWakeWordRunning,
                                                isContinuousConversation = prefs.continuousConversation,
                                                wakeEngineModeLabel = controlState.wakeEngineStatus.engineModeLabel,
                                                onToggleWakeWord = toggleWakeWord,
                                                lastAssistantMessage = lastAssistant,
                                                upcomingReminders = activeReminders,
                                                onMicClick = triggerVoiceInput,
                                                onStopSpeaking = vm::stopSpeaking,
                                                onToggleMute = vm::toggleMuted,
                                                onSendPrompt = { prompt ->
                                                    vm.sendMessage(prompt, fromVoice = false, navigateToChat = true)
                                                },
                                                onOpenChat = { currentTab = ShriTab.CHAT },
                                                onOpenReminders = {
                                                    historyInitialTab = 1
                                                    currentTab = ShriTab.HISTORY
                                                },
                                                onOpenSettings = { currentTab = ShriTab.SETTINGS },
                                                onDismissVoiceError = vm::clearVoiceError
                                            )

                                            ShriTab.CONTROLS -> ControlCenterScreen(
                                                state = controlState,
                                                isWakeWordRunning = isWakeWordRunning,
                                                isListening = isListening,
                                                onToggleOfflineMode = vm::setOfflineModeOnly,
                                                onToggleWakeWord = toggleWakeWord,
                                                onOpenPermissions = {
                                                    vm.refreshPermissionsAndStatus()
                                                    showPermissionsDialog = true
                                                },
                                                onTorchToggle = vm::triggerDirectTorch,
                                                onVolumeAction = vm::triggerDirectVolume,
                                                onMediaAction = vm::triggerDirectMediaCommand,
                                                onOpenApp = vm::triggerDirectOpenApp,
                                                onCallAction = vm::triggerDirectCallAction,
                                                onReelCommand = vm::triggerDirectReelCommand,
                                                onOpenAccessibility = vm::openAccessibilitySettings,
                                                onRequestDefaultDialer = vm::requestDefaultDialerRole,
                                                onOpenOfflineSpeechSettings = vm::openOfflineSpeechSettings,
                                                onOpenWakeDiagnostics = {
                                                    vm.refreshPermissionsAndStatus()
                                                    showWakeDiagnostics = true
                                                },
                                                onPreviewSiriPopup = vm::previewSiriPopup,
                                                onOpenDeviceSetting = vm::triggerDirectOpenDeviceSetting,
                                                onConnectivityControl = vm::triggerDirectConnectivityControl,
                                                onToggleDnd = vm::triggerDirectDndToggle,
                                                onCycleRingerMode = vm::triggerDirectRingerModeCycle,
                                                onTakeScreenshot = vm::triggerDirectScreenshot,
                                                onScreenRecord = vm::triggerDirectScreenRecord,
                                                onToggleDarkTheme = vm::triggerDirectDarkThemeToggle,
                                                onMicClick = triggerVoiceInput
                                            )

                                            ShriTab.CHAT -> ChatScreen(
                                                messages = messages,
                                                streamingReply = streamingReply,
                                                isGenerating = isGenerating,
                                                aiStatus = aiStatus,
                                                language = prefs.language,
                                                isListening = isListening,
                                                listeningPhase = listeningPhase,
                                                isSpeaking = isSpeaking,
                                                isMuted = prefs.isMuted,
                                                partialTranscript = partialTranscript,
                                                voiceError = voiceError,
                                                messageSources = messageSources,
                                                onSendMessage = { prompt ->
                                                    vm.sendMessage(prompt, fromVoice = false, navigateToChat = false)
                                                },
                                                onNewChat = vm::startNewChat,
                                                onClearChat = vm::clearCurrentChat,
                                                onMicClick = triggerVoiceInput,
                                                onStopSpeaking = vm::stopSpeaking,
                                                onToggleMute = vm::toggleMuted,
                                                onSpeakMessage = vm::speakMessage,
                                                onRetryLast = vm::retryLastPrompt,
                                                onDismissVoiceError = vm::clearVoiceError,
                                                onCopiedFeedback = {
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("Copied to clipboard")
                                                    }
                                                }
                                            )

                                            ShriTab.HISTORY -> HistoryScreen(
                                                sessions = sessions,
                                                reminders = reminders,
                                                quickNotes = quickNotes,
                                                initialTab = historyInitialTab,
                                                onOpenSession = vm::openSession,
                                                onDeleteSession = vm::deleteSession,
                                                onCreateReminder = vm::createReminder,
                                                onToggleReminder = vm::toggleReminderCompleted,
                                                onDeleteReminder = vm::deleteReminder,
                                                onAddNote = vm::addQuickNote,
                                                onDeleteNote = vm::deleteQuickNote
                                            )

                                            ShriTab.SETTINGS -> SettingsScreen(
                                                preferences = prefs,
                                                availableVoices = availableVoices,
                                                hasNotificationPermission = hasNotificationPermission,
                                                isWakeWordRunning = isWakeWordRunning,
                                                isDeviceAdminActive = isDeviceAdminActive,
                                                appCheckDiagnostic = appCheckDiagnostic,
                                                isOnline = isOnline,
                                                sessionCount = sessions.size,
                                                onSetDarkTheme = vm::setDarkTheme,
                                                onSetLanguage = vm::setLanguage,
                                                onSetVoiceEnabled = vm::setVoiceEnabled,
                                                onSetContinuousConversation = vm::setContinuousConversation,
                                                onSetSelectedVoice = vm::setSelectedVoiceName,
                                                onSetSpeechRate = vm::setSpeechRate,
                                                onSetVoiceVolume = vm::setVoiceVolume,
                                                onSetWakeWordEnabled = toggleWakeWord,
                                                onSetSkipCallConfirmation = vm::setSkipCallConfirmation,
                                                onOpenBatterySettings = vm::openBatteryOptimizationSettings,
                                                onRequestDeviceAdmin = vm::requestDeviceAdminActivation,
                                                onTestVoice = vm::testVoice,
                                                onRequestNotificationPermission = requestNotifications,
                                                onClearAllHistory = vm::clearAllHistory
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
