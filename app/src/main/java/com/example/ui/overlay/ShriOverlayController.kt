package com.example.ui.overlay

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.MainActivity
import com.example.data.assistant.OfflineWakeWordEngine

private const val TAG = "ShriOverlayController"

/**
 * Displays the floating Siri-style assistant popup over YouTube, Instagram, Chrome,
 * and the home screen via WindowManager TYPE_APPLICATION_OVERLAY (only after the user
 * grants "Display over other apps" permission).
 */
class ShriOverlayController(
    context: Context,
    private val onMicTap: () -> Unit,
    private val onDismissRequested: () -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var isAttached = false

    fun show(): Boolean {
        if (!OfflineWakeWordEngine.canDrawOverlays(appContext)) {
            return false
        }
        mainHandler.post {
            if (isAttached) return@post
            try {
                val owner = OverlayLifecycleOwner().apply {
                    performCreate()
                    performResume()
                }
                val view = ComposeView(appContext).apply {
                    setViewTreeLifecycleOwner(owner)
                    setViewTreeViewModelStoreOwner(owner)
                    setViewTreeSavedStateRegistryOwner(owner)
                    setContent {
                        val state by SiriOverlayBus.state.collectAsState()
                        MaterialTheme {
                            SiriPopupCard(
                                state = state,
                                onMicTap = onMicTap,
                                onOpenFullApp = {
                                    hide()
                                    onDismissRequested()
                                    val openApp = Intent(appContext, MainActivity::class.java).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                    }
                                    runCatching { appContext.startActivity(openApp) }
                                },
                                onDismiss = {
                                    hide()
                                    onDismissRequested()
                                }
                            )
                        }
                    }
                }
                val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    y = (28f * appContext.resources.displayMetrics.density).toInt()
                }
                windowManager.addView(view, params)
                overlayView = view
                lifecycleOwner = owner
                isAttached = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to attach Siri overlay window", e)
                isAttached = false
                overlayView = null
                lifecycleOwner = null
            }
        }
        return true
    }

    fun hide() {
        mainHandler.post {
            if (!isAttached && overlayView == null) return@post
            try {
                overlayView?.let { windowManager.removeView(it) }
            } catch (_: Exception) {
            } finally {
                lifecycleOwner?.performDestroy()
                overlayView = null
                lifecycleOwner = null
                isAttached = false
            }
        }
    }

    fun release() = hide()

    private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val store = ViewModelStore()
        private val savedStateController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore: ViewModelStore get() = store
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

        fun performCreate() {
            savedStateController.performRestore(null)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }

        fun performResume() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun performDestroy() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            store.clear()
        }
    }
}
