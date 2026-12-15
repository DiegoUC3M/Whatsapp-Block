package com.diegouc3m.whatsappblock.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import androidx.annotation.StringRes
import com.diegouc3m.whatsappblock.R
import java.util.Locale

internal class ScheduleTimePicker(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val hours = createSpinner(23, R.string.slot_hours)
    private val minutes = createSpinner(59, R.string.slot_minutes)

    var hour: Int
        get() = hours.value
        set(value) { hours.value = value }

    var minute: Int
        get() = minutes.value
        set(value) { minutes.value = value }

    init {
        orientation = HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        addView(hours, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(TextView(context).apply {
            text = ":"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(minutes, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    private fun createSpinner(max: Int, @StringRes label: Int) = NumberPicker(context).apply {
        maxValue = max
        wrapSelectorWheel = true
        setFormatter { String.format(Locale.getDefault(), "%02d", it) }
        contentDescription = context.getString(label)
    }

    fun setOnTimeChangedListener(listener: () -> Unit) {
        hours.setOnValueChangedListener { _, _, _ -> listener() }
        minutes.setOnValueChangedListener { _, _, _ -> listener() }
    }
}
