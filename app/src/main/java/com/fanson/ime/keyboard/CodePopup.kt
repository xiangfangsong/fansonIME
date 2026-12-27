package com.fanson.ime.keyboard

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import com.fanson.ime.data.WubiCodes
import com.fanson.ime.engine.Candidate

internal class CodePopup {
    private var window: PopupWindow? = null

    fun dismiss() {
        window?.dismiss()
        window = null
    }

    fun show(ui: Ui, anchor: View, candidate: Candidate, valid: () -> Boolean) {
        dismiss()
        val context = ui.context
        val detail = ui.text("正在查询…", 16f)
        val card = ui.column().apply {
            contentDescription = "五笔编码反查"
            setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8))
            addView(ui.title("五笔编码", 18f))
            addView(ScrollView(context).apply { addView(detail) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(ui.button("关闭") { dismiss() }, LinearLayout.LayoutParams(-1, context.dp(44)))
        }
        val root = anchor.rootView
        // Keep editor focus throughout lookup. A focusable IME popup can trigger restartInput on dismissal.
        val popup = PopupWindow(card, minOf(context.dp(340), root.width - context.dp(12)),
            minOf(context.dp(240), root.height), false).apply {
            setBackgroundDrawable(ui.round(ui.palette.surface, 12, true))
            isOutsideTouchable = true
            elevation = context.dp(8).toFloat()
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            setOnDismissListener { if (window === this) window = null }
        }
        window = popup
        popup.showAtLocation(anchor, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, context.dp(4))
        WubiCodes.queue.execute {
            val result = try { WubiCodes.describe(context, candidate) } catch (_: Exception) { "暂时无法查询五笔编码" }
            context.mainExecutor.execute {
                if (window === popup) {
                    if (anchor.isAttachedToWindow && anchor.tag === candidate && valid()) detail.text = result
                    else dismiss()
                }
            }
        }
    }
}

internal fun android.widget.Button.enableCodeLookup(lookup: ((View, Candidate) -> Unit)?) {
    if (lookup == null) {
        if (isLongClickable) {
            setOnLongClickListener(null)
            isLongClickable = false
        }
    } else if (!isLongClickable) {
        setOnLongClickListener { view ->
            (view.tag as? Candidate)?.let { lookup(view, it) }
            true
        }
    }
}
