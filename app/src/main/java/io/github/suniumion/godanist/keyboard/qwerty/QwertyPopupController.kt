package io.github.suniumion.godanist.keyboard.qwerty

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.github.suniumion.godanist.keyboard.godan.GodanCommand
import io.github.suniumion.godanist.keyboard.godan.GodanFlickPopup
import io.github.suniumion.godanist.theme.GboardDefaultPalette

internal class QwertyPopupController(
    private val hostView: View,
    private val renderState: QwertyRenderState,
) {
    private val context = hostView.context
    private val arrowPopup by lazy(LazyThreadSafetyMode.NONE) { GodanFlickPopup(hostView) }

    var isInAccentPicker: Boolean = false
        private set
    private var accentVariants: List<Char> = emptyList()
    private var accentSelectedIndex: Int = 0
    private var accentPopupLeftInView: Float = 0f
    private var accentPopupScale: Float = 1f
    private var accentPadPx: Float = 0f
    private var accentCellWPx: Float = 1f

    private val popupLabel = TextView(context).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        includeFontPadding = false
    }
    private val popupBg = GradientDrawable().apply {
        cornerRadius = dp(18f)
    }
    private val popupWindow = PopupWindow(
        popupLabel,
        dp(48f).toInt(),
        dp(48f).toInt(),
        false,
    ).apply {
        isTouchable = false
        isOutsideTouchable = false
        elevation = dp(8f)
        popupLabel.background = popupBg
    }
    private val anchorLocation = IntArray(2)
    private val rootLocation = IntArray(2)

    private val accentContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val accentPopupBg = GradientDrawable().apply {
        cornerRadius = dp(14f)
    }
    private val accentPopupWindow = PopupWindow(
        accentContainer,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        dp(46f).toInt(),
        false,
    ).apply {
        isTouchable = false
        isOutsideTouchable = false
        elevation = dp(8f)
        accentContainer.background = accentPopupBg
    }
    private val accentCellViews = mutableListOf<TextView>()

    fun applyPalette(palette: GboardDefaultPalette.Palette) {
        popupBg.setColor(palette.popupSurface)
        popupBg.setStroke(dp(1f).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(palette.accent, 64))
        popupLabel.setTextColor(palette.text)
        accentPopupBg.setColor(palette.popupSurface)
        accentPopupBg.setStroke(dp(1f).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(palette.accent, 64))
        refreshAccentCellStyles()
    }

    fun setTypeface(typeface: Typeface?) {
        popupLabel.typeface = Typeface.create(typeface ?: Typeface.SANS_SERIF, Typeface.BOLD)
        refreshAccentCellStyles()
    }

    fun showKeyPopup(anchor: View, label: String, showPopup: Boolean) {
        if (!showPopup || !anchor.isAttachedToWindow || !hostView.isAttachedToWindow) return
        val scale = effectiveScale(anchor)
        popupLabel.text = label
        popupLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f * scale)
        popupBg.cornerRadius = dp(18f) * scale
        val anchorVisualW = (anchor.width * scale).toInt()
        val hostVisualW = (hostView.width * scale).toInt()
        val pw = maxOf(anchorVisualW, (dp(44f) * scale).toInt())
        val ph = (dp(48f) * scale).toInt()
        anchor.getLocationInWindow(anchorLocation)
        hostView.getLocationInWindow(rootLocation)
        val marginX = (dp(2f) * scale).toInt()
        val minX = rootLocation[0] + marginX
        val maxX = rootLocation[0] + hostVisualW - pw - marginX
        val x = (anchorLocation[0] + (anchorVisualW - pw) / 2).coerceIn(minX, maxOf(minX, maxX))
        val y = anchorLocation[1] - ph - (dp(6f) * scale).toInt()

        if (popupWindow.isShowing) {
            popupWindow.update(x, y, pw, ph)
        } else {
            popupWindow.width = pw
            popupWindow.height = ph
            runCatching { popupWindow.showAtLocation(hostView, Gravity.NO_GRAVITY, x, y) }
        }
    }

    fun updateKeyPopupText(label: String) {
        popupLabel.text = label
    }

    fun showAccentPopup(anchor: View, variants: List<Char>) {
        if (!anchor.isAttachedToWindow || !hostView.isAttachedToWindow) return
        if (popupWindow.isShowing) {
            runCatching { popupWindow.dismiss() }
        }
        val scale = effectiveScale(anchor)
        accentPopupScale = scale
        isInAccentPicker = true
        accentVariants = variants
        accentSelectedIndex = 0

        val pad = (dp(4f) * scale).toInt().coerceAtLeast(1)
        val cellW = (dp(38f) * scale).toInt().coerceAtLeast(1)
        val cellH = (dp(38f) * scale).toInt().coerceAtLeast(1)
        accentPadPx = pad.toFloat()
        accentCellWPx = cellW.toFloat()
        accentPopupBg.cornerRadius = dp(14f) * scale
        accentContainer.setPadding(pad, pad, pad, pad)
        accentContainer.removeAllViews()
        accentCellViews.clear()
        for (ch in variants) {
            val tv = TextView(context).apply {
                text = ch.toString()
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f * scale)
                includeFontPadding = false
            }
            accentCellViews += tv
            accentContainer.addView(tv, LinearLayout.LayoutParams(cellW, cellH))
        }
        refreshAccentCellStyles()

        val totalW = pad * 2 + cellW * variants.size
        val totalH = (dp(46f) * scale).toInt().coerceAtLeast(1)
        val anchorVisualW = (anchor.width * scale).toInt()
        val hostVisualW = (hostView.width * scale).toInt()
        anchor.getLocationInWindow(anchorLocation)
        hostView.getLocationInWindow(rootLocation)
        val marginX = (dp(4f) * scale).toInt()
        val minX = rootLocation[0] + marginX
        val maxX = rootLocation[0] + hostVisualW - totalW - marginX
        val x = (anchorLocation[0] + (anchorVisualW - totalW) / 2).coerceIn(minX, maxOf(minX, maxX))
        val y = anchorLocation[1] - totalH - (dp(6f) * scale).toInt()
        accentPopupLeftInView = (x - rootLocation[0]).toFloat()

        if (accentPopupWindow.isShowing) {
            accentPopupWindow.update(x, y, totalW, totalH)
        } else {
            accentPopupWindow.width = totalW
            accentPopupWindow.height = totalH
            runCatching { accentPopupWindow.showAtLocation(hostView, Gravity.NO_GRAVITY, x, y) }
        }
    }

    fun updateAccentSelectionForX(xInHost: Float): Boolean {
        if (!isInAccentPicker || accentVariants.isEmpty()) return false
        val xScaled = xInHost * accentPopupScale
        val newIdx = ((xScaled - accentPopupLeftInView - accentPadPx) / accentCellWPx)
            .toInt()
            .coerceIn(0, accentVariants.lastIndex)
        if (newIdx != accentSelectedIndex) {
            accentSelectedIndex = newIdx
            refreshAccentCellStyles()
            return true
        }
        return false
    }

    fun selectedAccentOrNull(): Char? =
        if (isInAccentPicker) accentVariants.getOrNull(accentSelectedIndex) else null

    fun showArrowPopup(anchor: View, cmd: QwertyCommand, showPopup: Boolean) {
        if (!showPopup || !anchor.isAttachedToWindow || !hostView.isAttachedToWindow) return
        val godanCmd = when (cmd) {
            QwertyCommand.CURSOR_LEFT -> GodanCommand.CURSOR_LEFT
            QwertyCommand.CURSOR_RIGHT -> GodanCommand.CURSOR_RIGHT
            QwertyCommand.CURSOR_UP -> GodanCommand.CURSOR_UP
            QwertyCommand.CURSOR_DOWN -> GodanCommand.CURSOR_DOWN
            else -> return
        }
        arrowPopup.updateStyle(
            surfaceColor = renderState.palette.popupSurface,
            textColor = renderState.palette.text,
            accentColor = renderState.palette.accent,
            typeface = renderState.customTypeface,
        )
        arrowPopup.showArrow(anchor, godanCmd)
    }

    fun dismissArrowPopup() {
        arrowPopup.dismiss()
    }

    fun dismissAll() {
        isInAccentPicker = false
        accentVariants = emptyList()
        accentSelectedIndex = 0
        if (popupWindow.isShowing) {
            runCatching { popupWindow.dismiss() }
        }
        if (accentPopupWindow.isShowing) {
            runCatching { accentPopupWindow.dismiss() }
        }
        arrowPopup.dismiss()
    }

    private fun refreshAccentCellStyles() {
        val baseTf = renderState.customTypeface ?: Typeface.SANS_SERIF
        val boldTf = Typeface.create(baseTf, Typeface.BOLD)
        val palette = renderState.palette
        accentCellViews.forEachIndexed { index, tv ->
            val selected = index == accentSelectedIndex
            tv.setTextColor(palette.text)
            tv.typeface = if (selected) boldTf else baseTf
            tv.background = if (selected) {
                GradientDrawable().apply {
                    cornerRadius = dp(10f) * accentPopupScale
                    setColor(palette.candidateHighlight)
                }
            } else {
                null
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

    private fun dp(value: Float): Float = value * hostView.resources.displayMetrics.density
}
