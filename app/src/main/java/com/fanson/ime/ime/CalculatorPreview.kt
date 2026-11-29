package com.fanson.ime.ime

import android.os.Handler
import android.view.inputmethod.InputConnection
import com.fanson.ime.engine.Arithmetic

/** Main-thread preview of editor text. No input events or document history are retained. */
internal class CalculatorPreview(
    private val handler: Handler,
    private val connection: () -> InputConnection?,
    private val allowed: () -> Boolean,
    private val changed: () -> Unit
) {
    data class Suggestion(val cursor: Int, val result: Arithmetic.Result)

    private val position = EnglishEditorPosition()
    private var enabled = false
    private var needsCheck = false
    private var pendingEdit = false
    private var editRevision = 0L
    private var task: Runnable? = null
    var suggestion: Suggestion? = null
        private set

    fun start(enabled: Boolean, start: Int, end: Int) {
        reset()
        this.enabled = enabled
        if (!enabled) return
        position.reset(start, end)
        refresh()
    }

    fun reset() {
        enabled = false
        needsCheck = false
        pendingEdit = false
        editRevision++
        position.reset(-1, -1)
        clearPreview()
    }

    fun refresh() {
        if (!enabled) return
        needsCheck = true
        schedule()
    }

    fun beginEdit(): Long {
        if (!enabled) return 0L
        pendingEdit = true
        clearPreview()
        return ++editRevision
    }

    fun endEdit(revision: Long, recheck: Boolean = false) {
        if (!enabled || revision != editRevision) return
        pendingEdit = false
        if (recheck) needsCheck = true
        schedule()
    }

    fun committed(text: String) {
        if (!enabled) return
        position.commit(text.length)
        prepareCheck(text.isEmpty() || Arithmetic.couldEndExpression(text.last()))
    }

    fun composing(text: String) {
        if (!enabled) return
        position.compose(text.length)
        prepareCheck(text.isEmpty())
    }

    fun finishComposing() {
        if (enabled) position.finishComposing()
    }

    fun deleted(count: Int?) {
        if (!enabled) return
        if (count == null) position.reset(-1, -1) else position.deleteBefore(count)
        prepareCheck(true)
    }

    fun selectionChanged(start: Int, end: Int) {
        if (!enabled || position.matches(start, end)) return
        position.reset(start, end)
        prepareCheck(true)
    }

    fun choose(item: Suggestion, commit: (String) -> Boolean): Boolean {
        if (suggestion !== item || !canRead()) return false
        val revision = beginEdit()
        try {
            return capture() == item && commit(item.result.addition)
        } finally {
            needsCheck = false
            endEdit(revision)
        }
    }

    private fun prepareCheck(value: Boolean) {
        needsCheck = value
        clearPreview()
        schedule()
    }

    private fun canRead(): Boolean = enabled && !pendingEdit && position.collapsedAtOrAfter(3) && allowed()

    private fun schedule() {
        if (!needsCheck || !canRead()) return
        task?.let(handler::removeCallbacks)
        val request = Runnable {
            task = null
            if (!canRead()) return@Runnable
            needsCheck = false
            val match = capture() ?: return@Runnable
            position.reset(match.cursor, match.cursor)
            needsCheck = true
            suggestion = match
            changed()
        }
        task = request
        handler.postDelayed(request, 120)
    }

    private fun clearPreview() {
        task?.let(handler::removeCallbacks)
        task = null
        if (suggestion == null) return
        suggestion = null
        changed()
    }

    private fun capture(): Suggestion? {
        val nearby = connection()?.getSurroundingText(Arithmetic.LOOK_BEHIND, 1, 0) ?: return null
        val end = nearby.selectionEnd
        if (nearby.offset < 0 || end != nearby.selectionStart || end != nearby.text.length ||
            end !in 1..Arithmetic.LOOK_BEHIND || nearby.offset > Int.MAX_VALUE - end) return null
        val result = Arithmetic.atEnd(nearby.text, nearby.offset == 0) ?: return null
        return Suggestion(nearby.offset + end, result)
    }
}
