package io.github.suniumion.godanist.ui

import android.content.Context
import android.view.View

internal fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

internal fun Context.dp(value: Float): Float =
    value * resources.displayMetrics.density

internal fun Context.dpF(value: Float): Float =
    value * resources.displayMetrics.density

internal fun View.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

internal fun View.dp(value: Float): Float =
    value * resources.displayMetrics.density

internal fun View.dpF(value: Float): Float =
    value * resources.displayMetrics.density
