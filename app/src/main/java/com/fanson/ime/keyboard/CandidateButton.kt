package com.fanson.ime.keyboard

import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.widget.Button
import com.fanson.ime.engine.Candidate

/** Two lines inside the existing header; readings never become committed text. */
fun candidateButton(ui: Ui, candidate: Candidate, readings: Boolean, select: () -> Unit): Button {
    return ui.button("", action = select).apply { bindCandidate(ui, candidate, readings) }
}

fun candidateLabel(candidate: Candidate): String = candidate.text + if (candidate.exact) "" else " · ${candidate.code}"

/** Rebind recycled cells without retaining a click closure for an old candidate. */
fun Button.bindCandidate(ui: Ui, candidate: Candidate, readings: Boolean) {
    val annotation = if (readings) candidate.reading.ifEmpty { "暂无读音" } else ""
    val displayText = if (readings) candidate.text.replace(Regex("\\s+"), " ") else candidate.text
    val label = if (readings) displayText + "\n" + annotation else candidateLabel(candidate)
    apply {
        tag = candidate
        text = label
        contentDescription = label
        textSize = 18f
        setPadding(ui.context.dp(12), 0, ui.context.dp(12), 0)
        if (readings) {
            setSingleLine(false); maxLines = 2; ellipsize = null
            includeFontPadding = false
            val start = displayText.length + 1
            text = SpannableString(label).apply {
                setSpan(AbsoluteSizeSpan(12, true), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(ui.palette.muted), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            contentDescription = "${candidate.text}，读音：$annotation"
        } else {
            isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END
        }
    }
}
