package com.fanson.ime.voice

import android.view.MotionEvent
import android.widget.Button
import com.fanson.ime.keyboard.dp

@android.annotation.SuppressLint("ClickableViewAccessibility") // Normal taps still use Button.onTouchEvent and performClick.
internal fun Button.attachVoiceGesture(cursor: () -> Unit, voice: () -> Unit) {
    var touching = false
    var armed = false
    var startY = 0f
    val original = text
    val icon = foreground
    val distance = context.dp(32)
    fun reset() {
        touching = false
        if (armed) {
            foreground = icon
            text = original
            isPressed = false
        }
        armed = false
    }
    tooltipText = null
    setOnLongClickListener {
        if (touching) {
            armed = true
            foreground = null
            text = if (icon == null) "↑ 语音" else "↑"
        } else cursor()
        true
    }
    setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                startY = event.rawY
            }
            MotionEvent.ACTION_MOVE -> if (armed) {
                if (icon == null) text = if (startY - event.rawY >= distance) "松开听写" else "↑ 语音"
                return@setOnTouchListener true
            }
            MotionEvent.ACTION_UP -> {
                val held = armed
                val slide = startY - event.rawY >= distance
                reset()
                if (held) {
                    if (slide) voice() else cursor()
                    return@setOnTouchListener true
                }
            }
            MotionEvent.ACTION_CANCEL -> reset()
        }
        false
    }
}
