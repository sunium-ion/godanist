package io.github.suniumion.godanist.godan

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.ColorUtils

internal class GodanFlickPopup(private val anchorRoot: View) {
    private val context: Context = anchorRoot.context
    private val labelView = TextView(context).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        includeFontPadding = false
    }
    private val backgroundDrawable = GradientDrawable().apply {
        cornerRadius = dp(12f)
        setStroke(dp(1f).toInt().coerceAtLeast(1), 0x22000000)
    }
    private val popupWindow = PopupWindow(
        labelView,
        dp(56f).toInt(),
        dp(46f).toInt(),
        false,
    ).apply {
        isTouchable = false
        isOutsideTouchable = false
        elevation = dp(6f)
        labelView.background = backgroundDrawable
    }

    private val anchorLocation = IntArray(2)
    private val rootLocation = IntArray(2)

    fun updateStyle(
        surfaceColor: Int,
        textColor: Int,
        accentColor: Int,
        typeface: Typeface?,
    ) {
        backgroundDrawable.setColor(surfaceColor)
        backgroundDrawable.setStroke(
            dp(1f).toInt().coerceAtLeast(1),
            ColorUtils.setAlphaComponent(accentColor, 90),
        )
        labelView.setTextColor(textColor)
        labelView.typeface = Typeface.create(typeface ?: Typeface.DEFAULT, Typeface.BOLD)
    }

    fun show(anchorKey: View, text: String, isFlick: Boolean) {
        if (text.isBlank() || !anchorKey.isAttachedToWindow || !anchorRoot.isAttachedToWindow) {
            dismiss()
            return
        }
        val popupWidth = maxOf(anchorKey.width, dp(52f).toInt())
        val popupHeight = dp(46f).toInt()
        labelView.text = text
        labelView.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            when {
                text.length >= 3 -> 16f
                isFlick -> 20f
                else -> 21f
            },
        )

        anchorKey.getLocationInWindow(anchorLocation)
        anchorRoot.getLocationInWindow(rootLocation)

        val minX = rootLocation[0] + dp(4f).toInt()
        val maxX = rootLocation[0] + anchorRoot.width - popupWidth - dp(4f).toInt()
        val rawX = anchorLocation[0] + (anchorKey.width - popupWidth) / 2
        val x = rawX.coerceIn(minX, maxOf(minX, maxX))
        val y = anchorLocation[1] - popupHeight - dp(6f).toInt()

        if (popupWindow.isShowing) {
            popupWindow.update(x, y, popupWidth, popupHeight)
        } else {
            popupWindow.width = popupWidth
            popupWindow.height = popupHeight
            runCatching {
                popupWindow.showAtLocation(anchorRoot, Gravity.NO_GRAVITY, x, y)
            }
        }
    }

    fun dismiss() {
        if (popupWindow.isShowing) {
            runCatching { popupWindow.dismiss() }
        }
    }

    private fun dp(value: Float): Float = value * context.resources.displayMetrics.density
}
