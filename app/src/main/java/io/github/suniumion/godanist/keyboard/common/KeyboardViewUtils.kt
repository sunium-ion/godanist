package io.github.suniumion.godanist.keyboard.common

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.MotionEvent
import android.view.View

internal object KeyboardViewUtils {

    fun roundedRectDrawable(
        fillColor: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
        strokeWidth: Int = 0,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fillColor)
        if (strokeWidth > 0) {
            setStroke(strokeWidth, strokeColor)
        }
    }

    fun roundedStateDrawable(
        normalColor: Int,
        pressedColor: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
        strokeWidth: Int = 0,
    ): StateListDrawable {
        val normal = roundedRectDrawable(normalColor, radiusPx, strokeColor, strokeWidth)
        val pressed = roundedRectDrawable(pressedColor, radiusPx, strokeColor, strokeWidth)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }
}

/**
 * Reusable key-repeat controller for Backspace and directional navigation buttons.
 */
internal class KeyRepeatController(
    private val hostView: View,
    private val initialDelayMs: Long = 400L,
    private val intervalMs: Long = 55L,
    private val onTick: () -> Unit,
) {
    private var active = false

    private val repeatRunnable = object : Runnable {
        override fun run() {
            if (!active) return
            onTick()
            hostView.postDelayed(this, intervalMs)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachToTouchView(view: View, onDownImmediate: () -> Unit) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    active = true
                    onDownImmediate()
                    hostView.removeCallbacks(repeatRunnable)
                    hostView.postDelayed(repeatRunnable, initialDelayMs)
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    cancel()
                    true
                }

                else -> false
            }
        }
    }

    fun cancel() {
        active = false
        hostView.removeCallbacks(repeatRunnable)
    }
}
