package io.github.suniumion.godanist.settings

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.appcompat.R as AppCompatR
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import com.google.android.material.R as MaterialR

internal object SettingsUi {
    fun buildScrollContainer(context: Context): Pair<NestedScrollView, LinearLayout> {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 4), dp(context, 8), dp(context, 4), dp(context, 36))
        }
        val scroll = NestedScrollView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(resolveColor(context, MaterialR.attr.colorSurface))
            clipToPadding = false
            isFillViewport = true
            addView(
                container,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        return scroll to container
    }

    fun addSectionHeader(container: LinearLayout, title: CharSequence) {
        val context = container.context
        val topPadding = if (container.childCount == 0) dp(context, 8) else dp(context, 20)
        container.addView(
            TextView(context).apply {
                text = title
                setTextColor(resolveColor(context, AppCompatR.attr.colorPrimary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(context, 16), topPadding, dp(context, 16), dp(context, 6))
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    fun addActionRow(
        container: LinearLayout,
        title: CharSequence,
        summary: CharSequence? = null,
        onClick: () -> Unit,
    ): Pair<View, TextView> {
        val context = container.context
        val row = createSelectableRowContainer(context)
        val (_, summaryView) = addTextColumn(row, title, summary)
        row.setOnClickListener { onClick() }
        container.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        return row to summaryView
    }

    fun addSwitchRow(
        container: LinearLayout,
        title: CharSequence,
        summary: CharSequence? = null,
        initialChecked: Boolean,
        onCheckedChanged: (Boolean) -> Unit,
    ): SwitchCompat {
        val context = container.context
        val row = createSelectableRowContainer(context)
        addTextColumn(row, title, summary)
        val toggle = SwitchCompat(context).apply {
            isChecked = initialChecked
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(
            toggle,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(context, 12)
            },
        )
        row.setOnClickListener {
            val next = !toggle.isChecked
            toggle.isChecked = next
            onCheckedChanged(next)
        }
        container.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        return toggle
    }

    fun addSliderRow(
        container: LinearLayout,
        title: CharSequence,
        min: Int,
        max: Int,
        initial: Int,
        formatValue: (Int) -> String,
        onValueChanged: (Int) -> Unit,
    ) {
        val context = container.context
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = TextView(context).apply {
            text = title
            setTextColor(resolveColor(context, MaterialR.attr.colorOnSurface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueView = TextView(context).apply {
            text = formatValue(initial)
            setTextColor(resolveColor(context, MaterialR.attr.colorOnSurfaceVariant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        header.addView(titleView)
        header.addView(valueView)

        val seekBar = SeekBar(context).apply {
            this.max = max - min
            progress = (initial - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = min + progress
                    valueView.text = formatValue(value)
                    if (fromUser) onValueChanged(value)
                }

                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }

        box.addView(header)
        box.addView(
            seekBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(context, 6)
            },
        )
        container.addView(box)
    }

    private fun createSelectableRowContainer(context: Context): LinearLayout {
        val selectableAttr = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, selectableAttr, true)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            minimumHeight = dp(context, 58)
            setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
            if (selectableAttr.resourceId != 0) {
                setBackgroundResource(selectableAttr.resourceId)
            }
        }
    }

    private fun addTextColumn(
        row: LinearLayout,
        title: CharSequence,
        summary: CharSequence?,
    ): Pair<TextView, TextView> {
        val context = row.context
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val titleView = TextView(context).apply {
            text = title
            setTextColor(resolveColor(context, MaterialR.attr.colorOnSurface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            maxLines = 2
        }
        val summaryView = TextView(context).apply {
            text = summary ?: ""
            isVisible = !summary.isNullOrBlank()
            setTextColor(resolveColor(context, MaterialR.attr.colorOnSurfaceVariant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 3
        }
        column.addView(titleView)
        column.addView(
            summaryView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(context, 2)
            },
        )
        row.addView(
            column,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        return titleView to summaryView
    }

    fun resolveColor(context: Context, @AttrRes attr: Int): Int {
        val value = TypedValue()
        context.theme.resolveAttribute(attr, value, true)
        return if (value.resourceId != 0) {
            ContextCompat.getColor(context, value.resourceId)
        } else {
            value.data
        }
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
