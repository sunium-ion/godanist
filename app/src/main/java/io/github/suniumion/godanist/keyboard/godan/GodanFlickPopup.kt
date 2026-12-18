package io.github.suniumion.godanist.keyboard.godan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.theme.KeyboardKeyIcons

class GodanFlickPopup(private val anchorRoot: View) {
    private val context: Context = anchorRoot.context
    private var iconInkColor: Int = 0xFF000000.toInt()
    private var activeArrowCommand: GodanCommand? = null

    private val labelView = TextView(context).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        includeFontPadding = false
    }

    private val arrowIconView = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cmd = activeArrowCommand ?: return
            val cx = width * 0.5f
            val cy = height * 0.5f
            val r = minOf(width, height) * 0.25f
            val stroke = dp(2.0f)
            when (cmd) {
                GodanCommand.CURSOR_LEFT ->
                    KeyboardKeyIcons.drawArrowHorizontal(canvas, cx, cy, r, pointRight = false, iconInkColor, stroke, paint, path)
                GodanCommand.CURSOR_RIGHT ->
                    KeyboardKeyIcons.drawArrowHorizontal(canvas, cx, cy, r, pointRight = true, iconInkColor, stroke, paint, path)
                GodanCommand.CURSOR_UP ->
                    KeyboardKeyIcons.drawArrowVertical(canvas, cx, cy, r, pointDown = false, iconInkColor, stroke, paint, path)
                GodanCommand.CURSOR_DOWN ->
                    KeyboardKeyIcons.drawArrowVertical(canvas, cx, cy, r, pointDown = true, iconInkColor, stroke, paint, path)
                else -> Unit
            }
        }
    }.apply {
        visibility = View.GONE
    }

    private val backgroundDrawable = GradientDrawable().apply {
        cornerRadius = dp(18f)
        setStroke(dp(1f).toInt().coerceAtLeast(1), 0x1A000000)
    }

    private val contentContainer = FrameLayout(context).apply {
        background = backgroundDrawable
        addView(
            labelView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        addView(
            arrowIconView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
    }

    private val popupWindow = PopupWindow(
        contentContainer,
        dp(58f).toInt(),
        dp(48f).toInt(),
        false,
    ).apply {
        isTouchable = false
        isOutsideTouchable = false
        elevation = dp(8f)
    }

    private val anchorLocation = IntArray(2)
    private val rootLocation = IntArray(2)

    fun updateStyle(
        surfaceColor: Int,
        textColor: Int,
        accentColor: Int,
        typeface: Typeface?,
    ) {
        iconInkColor = textColor
        backgroundDrawable.setColor(surfaceColor)
        backgroundDrawable.setStroke(
            dp(1f).toInt().coerceAtLeast(1),
            ColorUtils.setAlphaComponent(accentColor, 64),
        )
        labelView.setTextColor(textColor)
        labelView.typeface = Typeface.create(typeface ?: Typeface.DEFAULT, Typeface.BOLD)
        arrowIconView.invalidate()
    }

    fun show(anchorKey: View, text: String, isFlick: Boolean) {
        if (text.isBlank() || !anchorKey.isAttachedToWindow || !anchorRoot.isAttachedToWindow) {
            dismiss()
            return
        }
        val scale = effectiveScale(anchorKey)
        activeArrowCommand = null
        arrowIconView.visibility = View.GONE
        labelView.visibility = View.VISIBLE
        labelView.text = text
        val baseSp = when {
            text.length >= 3 -> 16f
            isFlick -> 20f
            else -> 21f
        }
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSp * scale)
        showPopupWindow(anchorKey)
    }

    fun showArrow(anchorKey: View, command: GodanCommand) {
        if (!anchorKey.isAttachedToWindow || !anchorRoot.isAttachedToWindow) {
            dismiss()
            return
        }
        activeArrowCommand = command
        labelView.visibility = View.GONE
        arrowIconView.visibility = View.VISIBLE
        arrowIconView.invalidate()
        showPopupWindow(anchorKey)
    }

    private fun showPopupWindow(anchorKey: View) {
        val scale = effectiveScale(anchorKey)
        val anchorVisualW = (anchorKey.width * scale).toInt()
        val rootVisualW = (anchorRoot.width * scale).toInt()
        val popupWidth = maxOf(anchorVisualW, (dp(52f) * scale).toInt())
        val popupHeight = (dp(46f) * scale).toInt()
        backgroundDrawable.cornerRadius = dp(18f) * scale

        anchorKey.getLocationInWindow(anchorLocation)
        anchorRoot.getLocationInWindow(rootLocation)

        val marginX = (dp(4f) * scale).toInt()
        val minX = rootLocation[0] + marginX
        val maxX = rootLocation[0] + rootVisualW - popupWidth - marginX
        val rawX = anchorLocation[0] + (anchorVisualW - popupWidth) / 2
        val x = rawX.coerceIn(minX, maxOf(minX, maxX))
        val y = anchorLocation[1] - popupHeight - (dp(6f) * scale).toInt()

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

    private fun effectiveScale(view: View): Float {
        var scale = 1f
        var cur: View? = view
        while (cur != null) {
            scale *= cur.scaleX
            cur = cur.parent as? View
        }
        return scale.coerceIn(0.25f, 2f)
    }

    fun dismiss() {
        if (popupWindow.isShowing) {
            runCatching { popupWindow.dismiss() }
        }
    }

    private fun dp(value: Float): Float = value * context.resources.displayMetrics.density
}
