package io.github.suniumion.godanist.ime

import android.content.Context
import android.view.ViewGroup
import kotlin.math.roundToInt

/**
 * Wraps the full-width IME shell and uniformly scales all rendering and touch coordinates
 * when one-handed mode is active.
 */
internal class ScaledImeContainer(context: Context) : ViewGroup(context) {

    var contentScale: Float = 1f
        set(value) {
            val clamped = value.coerceIn(0.5f, 1f)
            if (field != clamped) {
                field = clamped
                requestLayout()
            }
        }

    var unscaledWidthPx: Int = 0
        set(value) {
            val normalized = value.coerceAtLeast(0)
            if (field != normalized) {
                field = normalized
                requestLayout()
            }
        }

    private var appliedScale: Float = 1f

    init {
        clipChildren = false
        clipToPadding = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val child = if (childCount > 0) getChildAt(0) else null
        val availableW = MeasureSpec.getSize(widthMeasureSpec)
        val hasBoundedWidth = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && availableW > 0
        val fullW = when {
            unscaledWidthPx > 0 && contentScale < 1f -> unscaledWidthPx
            hasBoundedWidth -> availableW
            unscaledWidthPx > 0 -> unscaledWidthPx
            else -> 1
        }.coerceAtLeast(1)
        val s = if (hasBoundedWidth && fullW * contentScale > availableW) {
            (availableW.toFloat() / fullW.toFloat()).coerceIn(0.1f, 1f)
        } else {
            contentScale
        }
        appliedScale = s
        if (child == null) {
            setMeasuredDimension((fullW * s).roundToInt().coerceAtLeast(1), 0)
            return
        }

        child.measure(
            MeasureSpec.makeMeasureSpec(fullW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        setMeasuredDimension(
            (fullW * s).roundToInt().coerceAtLeast(1),
            (child.measuredHeight * s).roundToInt().coerceAtLeast(1),
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (childCount == 0) return
        val child = getChildAt(0)
        child.layout(0, 0, child.measuredWidth, child.measuredHeight)
        child.pivotX = 0f
        child.pivotY = 0f
        child.scaleX = appliedScale
        child.scaleY = appliedScale
    }
}
