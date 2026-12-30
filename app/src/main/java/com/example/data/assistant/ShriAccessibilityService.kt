package com.example.data.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "ShriAccessibility"

enum class ReelCommand {
    NEXT,
    PREVIOUS,
    SCROLL_DOWN,
    SCROLL_UP,
    PAUSE,
    PLAY,
    STOP_SCROLLING
}

/**
 * Explicit user-enabled AccessibilityService strictly for voice-controlled vertical
 * scrolling (Instagram Reels, YouTube Shorts, general lists) and permitted global Home navigation.
 *
 * Privacy & Policy Guarantees:
 * - canRetrieveWindowContent="false" (never reads passwords, messages, or screen text).
 * - Never performs automatic likes, comments, follows, shares, or account interactions.
 */
class ShriAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        private var instance: ShriAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _foregroundPackage = MutableStateFlow<String?>(null)
        val foregroundPackage: StateFlow<String?> = _foregroundPackage.asStateFlow()

        private val _isAutoScrolling = MutableStateFlow(false)
        val isAutoScrolling: StateFlow<Boolean> = _isAutoScrolling.asStateFlow()

        fun isEnabledInSettings(context: Context): Boolean {
            val expected = "${context.packageName}/${ShriAccessibilityService::class.java.name}"
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabled.contains(expected) || _isConnected.value
        }

        fun performReelOrScroll(context: Context, command: ReelCommand): Pair<Boolean, String> {
            return when (command) {
                ReelCommand.STOP_SCROLLING -> {
                    val active = instance?.stopAutoScroll() ?: false
                    _isAutoScrolling.value = false
                    true to if (active) "Auto-scrolling stopped." else "Scrolling stopped."
                }
                ReelCommand.PAUSE -> {
                    val (ok, _) = MediaControlHelper.dispatch(context, MediaKeyAction.PAUSE)
                    if (!ok) {
                        instance?.tapCenter()
                    }
                    true to "Paused video playback."
                }
                ReelCommand.PLAY -> {
                    val (ok, _) = MediaControlHelper.dispatch(context, MediaKeyAction.PLAY)
                    if (!ok) {
                        instance?.tapCenter()
                    }
                    true to "Resumed video playback."
                }
                ReelCommand.NEXT, ReelCommand.SCROLL_DOWN -> {
                    val service = instance
                        ?: return false to "Enable 'SHRI AI Scroll Control' in Android Accessibility Settings to scroll Reels and Shorts."
                    val ok = service.swipeVertical(swipeUpToAdvance = true)
                    val label = when (_foregroundPackage.value) {
                        "com.instagram.android" -> "Scrolled to next Instagram Reel."
                        "com.google.android.youtube" -> "Scrolled to next YouTube Short."
                        else -> "Scrolled down."
                    }
                    if (ok) true to label else false to "Could not dispatch scroll gesture right now."
                }
                ReelCommand.PREVIOUS, ReelCommand.SCROLL_UP -> {
                    val service = instance
                        ?: return false to "Enable 'SHRI AI Scroll Control' in Android Accessibility Settings to scroll Reels and Shorts."
                    val ok = service.swipeVertical(swipeUpToAdvance = false)
                    val label = when (_foregroundPackage.value) {
                        "com.instagram.android" -> "Returned to previous Instagram Reel."
                        "com.google.android.youtube" -> "Returned to previous YouTube Short."
                        else -> "Scrolled up."
                    }
                    if (ok) true to label else false to "Could not dispatch scroll gesture right now."
                }
            }
        }

        fun navigateHome(): Boolean {
            val service = instance ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_HOME)
        }

        fun navigateBack(): Boolean {
            val service = instance ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_BACK)
        }

        fun takeScreenshot(): Pair<Boolean, String> {
            val service = instance
                ?: return false to "Enable 'SHRI AI Scroll Control' in Android Accessibility Settings to take screenshots by voice."
            return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val ok = service.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
                if (ok) true to "Screenshot captured."
                else false to "Could not trigger screenshot right now."
            } else {
                false to "Voice screenshots require Android 9 or newer. Use Power + Volume Down."
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var autoScrollRunnable: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.d(TAG, "SHRI AI AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank() && pkg != packageName) {
                _foregroundPackage.value = pkg
            }
        }
    }

    override fun onInterrupt() {
        stopAutoScroll()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        stopAutoScroll()
        instance = null
        _isConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopAutoScroll()
        instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    private fun stopAutoScroll(): Boolean {
        val hadPending = autoScrollRunnable != null
        autoScrollRunnable?.let { handler.removeCallbacks(it) }
        autoScrollRunnable = null
        _isAutoScrolling.value = false
        return hadPending
    }

    private fun getScreenDimensions(): Pair<Float, Float> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().toFloat() to bounds.height().toFloat()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getMetrics(metrics)
            metrics.widthPixels.toFloat() to metrics.heightPixels.toFloat()
        }
    }

    private fun swipeVertical(swipeUpToAdvance: Boolean): Boolean {
        return try {
            val (w, h) = getScreenDimensions()
            val x = w * 0.5f
            val startY = if (swipeUpToAdvance) h * 0.78f else h * 0.24f
            val endY = if (swipeUpToAdvance) h * 0.20f else h * 0.78f
            val path = Path().apply {
                moveTo(x, startY)
                lineTo(x, endY)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
                .build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.e(TAG, "dispatchGesture swipe failed", e)
            false
        }
    }

    private fun tapCenter(): Boolean {
        return try {
            val (w, h) = getScreenDimensions()
            val path = Path().apply {
                moveTo(w * 0.5f, h * 0.5f)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
                .build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {
            Log.e(TAG, "dispatchGesture tap failed", e)
            false
        }
    }
}
