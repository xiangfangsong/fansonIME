package com.fanson.ime.voice

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import com.fanson.ime.keyboard.Ui
import com.fanson.ime.keyboard.dp

internal class VoicePanel(
    private val ui: Ui, parent: LinearLayout, cancel: () -> Unit,
    private val submit: (String) -> Boolean
) {
    private val status = ui.text("正在准备中文离线语音…", 15f, ui.palette.accent)
    private val preview = ui.text("", 21f)
    private val scroll = ScrollView(ui.context)
    private val meter = ProgressBar(ui.context, null, android.R.attr.progressBarStyleHorizontal)
    private val action = ui.button("停止", true) {}

    init {
        val height = parent.height.coerceAtLeast(ui.context.dp(200))
        parent.removeAllViews()
        val content = ui.column()
        parent.addView(content, LinearLayout.LayoutParams(-1, height - parent.paddingTop - parent.paddingBottom))
        status.gravity = Gravity.CENTER
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        content.addView(status, LinearLayout.LayoutParams(-1, ui.context.dp(44)))
        scroll.background = ui.round(ui.palette.surface)
        scroll.addView(preview)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        content.addView(meter, LinearLayout.LayoutParams(-1, ui.context.dp(18)))
        val row = ui.row()
        ui.addWeighted(row, ui.button("取消", action = cancel))
        action.isEnabled = false
        action.alpha = .5f
        ui.addWeighted(row, action)
        content.addView(row)
    }

    private fun button(label: String, click: () -> Unit) {
        action.text = label
        action.contentDescription = label
        action.isEnabled = true
        action.alpha = 1f
        action.setOnClickListener {
            action.isEnabled = false
            click()
        }
    }

    fun listening(stop: () -> Unit) {
        status.text = "正在听写普通话"
        preview.hint = "请说话，停顿后可以继续"
        button("停止") {
            status.text = "正在整理识别结果…"
            stop()
        }
    }

    fun preview(text: String, peak: Int, seconds: Int) {
        if (!action.isEnabled) return
        meter.progress = (peak / 90).coerceAtMost(100)
        meter.contentDescription = "已录音 ${seconds} 秒，最多 60 秒"
        if (seconds >= 50) status.text = "即将达到一分钟，听写会自动停止"
        display(text)
    }

    private fun display(text: String) {
        if (preview.text.toString() == text) return
        preview.text = text
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    fun review(text: String) {
        meter.progress = 0
        display(text)
        if (text.isBlank()) return failure("没有听清，请返回重试")
        status.text = "听写结束，请核对整句"
        button("确认上屏") {
            if (!submit(text)) {
                status.text = "输入框未接受文字，请重试"
                action.isEnabled = true
            }
        }
    }

    fun failure(message: String) {
        status.text = message
        preview.hint = ""
        action.visibility = View.GONE
        meter.visibility = View.INVISIBLE
    }
}
