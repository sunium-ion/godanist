package io.github.suniumion.godanist.ime

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import io.github.suniumion.godanist.settings.PreferencesRepository

internal class ImeFeedbackController(
    private val context: Context,
    private val prefs: PreferencesRepository,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var deleteRepeatRunnable: Runnable? = null
    private var lastHapticMs: Long = 0L

    fun performKeyFeedback(hapticHost: View?) {
        if (prefs.vibrationEnabled && hapticHost != null) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastHapticMs >= 16L) {
                lastHapticMs = now
                val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    HapticFeedbackConstants.KEYBOARD_PRESS
                } else {
                    HapticFeedbackConstants.KEYBOARD_TAP
                }
                hapticHost.performHapticFeedback(effect)
            }
        }
        if (prefs.keySoundEnabled) {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audio?.playSoundEffect(AudioManager.FX_KEY_CLICK, -1f)
        }
    }

    fun performStepFeedback(hapticHost: View?) {
        if (!prefs.vibrationEnabled || hapticHost == null) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastHapticMs < 32L) return
        lastHapticMs = now
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        hapticHost.performHapticFeedback(effect)
    }

    fun setDeleteRepeat(
        active: Boolean,
        hapticHost: View?,
        onDeleteTick: () -> Unit,
    ) {
        deleteRepeatRunnable?.let { mainHandler.removeCallbacks(it) }
        deleteRepeatRunnable = null
        if (!active) return
        val runnable = object : Runnable {
            override fun run() {
                onDeleteTick()
                performStepFeedback(hapticHost)
                mainHandler.postDelayed(this, DELETE_REPEAT_INTERVAL_MS)
            }
        }
        deleteRepeatRunnable = runnable
        runnable.run()
    }

    fun cancel() {
        setDeleteRepeat(active = false, hapticHost = null) {}
        mainHandler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val DELETE_REPEAT_INTERVAL_MS = 65L
    }
}
