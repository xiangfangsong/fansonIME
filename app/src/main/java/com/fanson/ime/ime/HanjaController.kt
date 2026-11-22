package com.fanson.ime.ime

import android.view.inputmethod.InputConnection
import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.HanjaConversion
import com.fanson.ime.engine.HanjaLexicon
import com.fanson.ime.engine.HanjaMatch
import com.fanson.ime.engine.HanjaTarget
import java.util.concurrent.Executor

/** Main-thread conversion state. Worker tasks only receive immutable anchors.
 * Does not own Korean composing or perform ordinary key edits. */
class HanjaController(
    private val connection: () -> InputConnection?,
    private val worker: Executor,
    private val publish: (() -> Unit) -> Unit,
    private val session: () -> Long,
    private val allowed: () -> Boolean,
    private val lexicon: () -> HanjaLexicon?,
    private val finishComposition: () -> Boolean,
    private val commit: (String) -> Boolean,
    private val changed: () -> Unit,
    private val hint: (String) -> Unit
) {
    private var revision = 0L
    private var targetSession = -1L
    private var anchor: HanjaTarget? = null
    private var match: HanjaMatch? = null
    val active get() = anchor != null
    val sourceText get() = match?.source ?: anchor?.text.orEmpty()
    val outputLabel get() = anchor?.direction?.outputLabel ?: "汉字"
    val candidates get() = match?.candidates.orEmpty()

    private fun capture(): HanjaTarget? {
        val surrounding = connection()?.getSurroundingText(HanjaConversion.MAX_UTF16, 0, 0) ?: return null
        val a = minOf(surrounding.selectionStart, surrounding.selectionEnd)
        val b = maxOf(surrounding.selectionStart, surrounding.selectionEnd)
        if (surrounding.offset < 0 || a < 0 || b > surrounding.text.length) return null
        return HanjaConversion.target(surrounding.text.subSequence(0, a).toString(),
            surrounding.text.subSequence(a, b).toString(), surrounding.offset + a, surrounding.offset + b)
    }

    fun cancel(notify: Boolean = true) {
        revision++
        val wasActive = active
        anchor = null; match = null; targetSession = -1L
        if (wasActive && notify) changed()
    }

    fun toggle() {
        if (active) { cancel(); return }
        if (!allowed()) { hint("当前输入框不可使用韩汉转换"); return }
        val target = capture() ?: run { hint("请选择韩文或汉字，或将光标放在文字后再转换"); return }
        val token = session()
        val request = ++revision
        anchor = target; match = null; targetSession = token
        changed()
        worker.execute {
            val result = runCatching { lexicon()?.let { HanjaConversion.query(target, it) } }
            publish {
                if (request != revision) return@publish
                if (token != session() || !allowed()) { cancel(); return@publish }
                if (capture() != target) { cancel(); return@publish }
                if (result.isFailure) { cancel(); hint("韩汉词典不可用，请稍后重试") }
                else if (result.getOrNull() == null) { cancel(); hint("没有对应${target.direction.outputLabel}，已保留原文") }
                else { match = result.getOrNull(); changed() }
            }
        }
    }

    /** Callback offsets may describe an older edit. Always check live text and position. */
    fun validate() {
        if (active && (targetSession != session() || !allowed() || capture() != anchor)) cancel()
    }

    fun select(candidate: Candidate) {
        val original = anchor ?: return
        val result = match ?: return
        if (targetSession != session() || !allowed() || candidate !in result.candidates || capture() != original) {
            cancel(); hint("转换目标已更新，请重新选择"); return
        }
        val ic = connection() ?: run { cancel(); return }
        val replacement = original.suffix(result.source)
        // Prevent callbacks caused by our own selection from consuming this request.
        cancel(notify = false)
        var accepted = false
        ic.beginBatchEdit()
        try {
            if (finishComposition() && capture() == original && ic.setSelection(replacement.start, replacement.end)) {
                // Selection must be observable before commit: a lying/unsupported
                // editor must not turn replacement into an insertion elsewhere.
                val selected = capture()
                if (selected?.start == replacement.start && selected.end == replacement.end && selected.text == replacement.text) {
                    accepted = commit(candidate.text)
                }
                if (!accepted) ic.setSelection(if (original.selected) original.start else original.end, original.end)
            }
        } finally { ic.endBatchEdit(); changed() }
        if (!accepted) hint("当前应用未完成替换，已取消转换")
    }
}
