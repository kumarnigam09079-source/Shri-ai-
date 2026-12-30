package com.example.data.assistant

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent

private const val TAG = "MediaControlHelper"

enum class MediaKeyAction {
    PLAY,
    PAUSE,
    PLAY_PAUSE,
    NEXT,
    PREVIOUS,
    STOP
}

/**
 * Dispatches standard Android media key events that work 100% offline
 * and on the lock screen across music/video apps.
 */
object MediaControlHelper {
    fun dispatch(context: Context, action: MediaKeyAction): Pair<Boolean, String> {
        val keyCode = when (action) {
            MediaKeyAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaKeyAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaKeyAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaKeyAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaKeyAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            MediaKeyAction.STOP -> KeyEvent.KEYCODE_MEDIA_STOP
        }
        val label = when (action) {
            MediaKeyAction.PLAY -> "Playback resumed."
            MediaKeyAction.PAUSE -> "Playback paused."
            MediaKeyAction.PLAY_PAUSE -> "Toggled media play/pause."
            MediaKeyAction.NEXT -> "Skipped to next track."
            MediaKeyAction.PREVIOUS -> "Returned to previous track."
            MediaKeyAction.STOP -> "Media playback stopped."
        }
        return try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
            val up = KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0)
            audio.dispatchMediaKeyEvent(down)
            audio.dispatchMediaKeyEvent(up)
            true to label
        } catch (e: Exception) {
            Log.e(TAG, "Failed to dispatch media key event $action", e)
            false to "Could not control media playback right now."
        }
    }
}
