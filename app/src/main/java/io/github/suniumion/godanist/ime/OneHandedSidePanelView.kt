package io.github.suniumion.godanist.ime

import android.content.Context
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.settings.OneHandedMode

internal class OneHandedSidePanelView(context: Context) : LinearLayout(context) {

    var onExit: () -> Unit = {}
    var onSwitchSide: () -> Unit = {}
    var onResize: () -> Unit = {}

    private val exitBtn: ImageButton
    private val switchSideBtn: ImageButton
    private val resizeBtn: LinearLayout
    private val resizeIcon: ImageView
    private val resizeLabel: TextView

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        isVisible = false
        setPadding(dp(2), dp(8), dp(2), dp(8))

        val borderlessRippleBg = TypedValue().also {
            context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }.resourceId

        exitBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_one_handed_active_24)
            setBackgroundResource(borderlessRippleBg)
            contentDescription = context.getString(R.string.one_handed_exit)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { onExit() }
        }

        switchSideBtn = ImageButton(context).apply {
            setImageResource(R.drawable.ic_arrow_forward_24)
            setBackgroundResource(borderlessRippleBg)
            contentDescription = context.getString(R.string.one_handed_switch_side)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { onSwitchSide() }
        }

        resizeIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_one_handed_resize_24)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        resizeLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            maxLines = 1
            gravity = Gravity.CENTER
        }
        resizeBtn = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setBackgroundResource(borderlessRippleBg)
            contentDescription = context.getString(R.string.one_handed_resize)
            setPadding(dp(4), dp(6), dp(4), dp(6))
            addView(resizeIcon, LayoutParams(dp(22), dp(22)))
            addView(
                resizeLabel,
                LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(2)
                },
            )
            setOnClickListener { onResize() }
        }

        addView(exitBtn, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(switchSideBtn, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(resizeBtn, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun bind(
        mode: OneHandedMode,
        emptyWidthPx: Int,
        scalePercent: Int,
        toolbarIconColor: Int,
    ) {
        val panelLp = layoutParams as FrameLayout.LayoutParams
        when (mode) {
            OneHandedMode.OFF -> {
                isVisible = false
            }
            OneHandedMode.LEFT -> {
                isVisible = true
                panelLp.width = emptyWidthPx
                panelLp.gravity = Gravity.BOTTOM or Gravity.END
                switchSideBtn.setImageResource(R.drawable.ic_arrow_forward_24)
            }
            OneHandedMode.RIGHT -> {
                isVisible = true
                panelLp.width = emptyWidthPx
                panelLp.gravity = Gravity.BOTTOM or Gravity.START
                switchSideBtn.setImageResource(R.drawable.ic_arrow_back_24)
            }
        }
        val iconTint = ColorStateList.valueOf(toolbarIconColor)
        exitBtn.imageTintList = iconTint
        switchSideBtn.imageTintList = iconTint
        resizeIcon.imageTintList = iconTint
        resizeLabel.setTextColor(toolbarIconColor)
        resizeLabel.text = "${scalePercent}%"
        layoutParams = panelLp
    }

    fun updateHeightIfVisible(totalHeightPx: Int) {
        if (!isVisible) return
        val panelLp = layoutParams as FrameLayout.LayoutParams
        if (panelLp.height != totalHeightPx) {
            panelLp.height = totalHeightPx
            layoutParams = panelLp
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
