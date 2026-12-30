package com.example.ui.overlay

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.data.assistant.ACTION_POPUP_DISMISSED
import com.example.data.assistant.ACTION_POPUP_MIC_TAP
import com.example.data.assistant.HeyShriWakeService
import com.example.ui.theme.ShriAiTheme

/**
 * Lock-screen compatible floating Siri-style popup presentation.
 * Uses showWhenLocked + turnScreenOn only — never bypasses PIN, password, or biometric unlock.
 */
class SiriPopupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            val state by SiriOverlayBus.state.collectAsStateWithLifecycle()

            LaunchedEffect(state.isVisible) {
                if (!state.isVisible) {
                    finish()
                }
            }

            ShriAiTheme(darkTheme = true) {
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            notifyService(ACTION_POPUP_DISMISSED)
                            SiriOverlayBus.dismiss()
                            finish()
                        }
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = 18.dp)
                ) {
                    SiriPopupCard(
                        state = state,
                        onMicTap = { notifyService(ACTION_POPUP_MIC_TAP) },
                        onOpenFullApp = {
                            SiriOverlayBus.dismiss()
                            startActivity(
                                Intent(this@SiriPopupActivity, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                }
                            )
                            finish()
                        },
                        onDismiss = {
                            notifyService(ACTION_POPUP_DISMISSED)
                            SiriOverlayBus.dismiss()
                            finish()
                        }
                    )
                }
            }
        }
    }

    private fun notifyService(action: String) {
        try {
            startService(Intent(this, HeyShriWakeService::class.java).apply { this.action = action })
        } catch (_: Exception) {
        }
    }
}
