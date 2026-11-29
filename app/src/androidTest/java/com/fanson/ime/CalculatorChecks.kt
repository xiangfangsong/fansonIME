package com.fanson.ime

import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.SurroundingText
import android.widget.Button
import android.widget.EditText
import com.fanson.ime.data.BackupPreferences
import com.fanson.ime.data.LocalStore
import com.fanson.ime.engine.Arithmetic
import com.fanson.ime.settings.MainActivity

/** Exercises the real IME and a synthetic editor that counts calculator-specific reads. */
internal object CalculatorChecks {
    fun run(test: Instrumentation): List<String> {
        fun <T> main(action: () -> T): T {
            var result: Result<T>? = null
            test.runOnMainSync { result = runCatching(action) }
            return checkNotNull(result).getOrThrow()
        }
        fun await(label: String, condition: () -> Boolean) {
            val end = SystemClock.uptimeMillis() + 8000
            while (!main(condition)) {
                check(SystemClock.uptimeMillis() < end) { "Calculator check timed out: $label" }
                SystemClock.sleep(30)
            }
        }
        fun settle() { SystemClock.sleep(300); test.waitForIdleSync() }
        fun buttons(view: View): Sequence<Button> = when (view) {
            is Button -> sequenceOf(view).filter(View::isShown)
            is ViewGroup -> (0 until view.childCount).asSequence().flatMap { buttons(view.getChildAt(it)) }
            else -> emptySequence()
        }
        fun button(label: String) = WindowInspector.getGlobalWindowViews().asSequence().flatMap(::buttons)
            .firstOrNull { it.contentDescription?.toString() == label }
        fun tap(label: String) { await(label) { button(label) != null }; main { checkNotNull(button(label)).performClick() } }
        val store = LocalStore(test.targetContext)
        val saved = mapOf("calculation_candidates" to "false", "input_language" to "wubi86", "default_language" to "wubi86",
            "number_row" to "true", "symbol_auto_return" to "true").mapValues { (key, default) -> store.get(key, default) }
        val activity = test.startActivitySync(Intent(test.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val manager = activity.getSystemService(InputMethodManager::class.java)
        var rebound = false
        val passed = mutableListOf<String>()
        fun pass(label: String) {
            passed += label
            test.sendStatus(0, Bundle().apply { putString("calculator_check", label) })
        }
        lateinit var editor: EditText
        var reads = 0
        var largestBefore = 0
        var largestAfter = 0
        fun shell(command: String) = test.uiAutomation.executeShellCommand(command).use { output ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
        }
        fun open(enabled: Boolean, type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                 language: String = "english", unknownOffset: Boolean = false) {
            store.put("calculation_candidates", enabled.toString())
            store.put("input_language", language)
            store.put("default_language", language)
            store.put("number_row", "true")
            store.put("symbol_auto_return", "true")
            main {
                editor = object : EditText(activity) {
                    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
                        val target = super.onCreateInputConnection(outAttrs) ?: return null
                        return object : InputConnectionWrapper(target, false) {
                            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
                                val result = super.getSurroundingText(beforeLength, afterLength, flags)
                                if (beforeLength > 0 && afterLength > 0) {
                                    reads++
                                    largestBefore = maxOf(largestBefore, beforeLength)
                                    largestAfter = maxOf(largestAfter, afterLength)
                                    if (unknownOffset && result != null) return SurroundingText(result.text, result.selectionStart, result.selectionEnd, -1)
                                }
                                return result
                            }
                        }
                    }
                }.apply { inputType = type }
                activity.setContentView(editor)
                editor.requestFocus()
            }
            await("editor focus") { editor.hasFocus() && editor.hasWindowFocus() }
            if (!rebound) {
                manager.enabledInputMethodList.firstOrNull { it.packageName != test.targetContext.packageName }?.let { shell("ime set ${it.id}") }
                shell("ime set ${test.targetContext.packageName}/.ime.FansonInputMethodService")
                rebound = true
            }
            main { manager.showSoftInput(editor, InputMethodManager.SHOW_FORCED) }
            await("IME binding") { manager.isActive(editor) && button("退格") != null && button("切换语言")?.isEnabled == true }
            settle()
            main { reads = 0; largestBefore = 0; largestAfter = 0 }
        }
        fun setText(text: String) = main {
            editor.text.replace(0, editor.length(), text)
            editor.setSelection(editor.length())
        }
        try {
            check(BackupPreferences.defaults["calculation_candidates"] == "false")
            check(BackupPreferences.valid("calculation_candidates", "true"))
            open(false)
            setText("1+1")
            settle()
            main { check(button("1+1=2") == null && reads == 0) }
            pass("calculator_disabled_no_reads")

            open(true)
            main { "hello".forEach { checkNotNull(button(it.toString())).performClick() } }
            settle()
            main { check(editor.text.toString().equals("hello", true) && reads == 0) }
            pass("calculator_regular_english_zero_reads")

            open(true, language = "wubi86")
            tap("123")
            await("numeric keypad") { button("+") != null }
            main { listOf("1", "+", "1").forEach { checkNotNull(button(it)).performClick() } }
            await("calculator preview") { button("1+1=2") != null }
            settle()
            main { check(editor.text.toString() == "1+1" && reads == 1 && largestBefore == Arithmetic.LOOK_BEHIND && largestAfter == 1) }
            tap("1+1=2")
            await("calculation append") { editor.text.toString() == "1+1=2" }
            settle()
            main { check(reads == 2 && button("1+1=2") == null) }
            pass("calculator_numeric_burst_one_read_then_revalidate_append")

            open(true)
            tap("1"); tap("符号"); tap("+"); tap("3")
            await("number row and symbol formula") { button("1+3=4") != null && button("符号") != null }
            tap("符号"); tap("*"); tap("2")
            await("continued formula from candidate state") { button("1+3*2=7") != null }
            pass("calculator_number_row_symbol_entry_stays_available")

            open(true)
            setText("1+1aaa")
            settle()
            main { check(button("1+1=2") == null) }
            main { repeat(3) { checkNotNull(button("退格")).performClick() } }
            await("restore after deletion") { button("1+1=2") != null }
            main { editor.setSelection(1) }
            await("moving into a formula") { button("1+1=2") == null }
            main { editor.text.replace(0, 1, "4"); editor.setSelection(editor.length()) }
            await("return after editing in the middle") { button("4+1=5") != null }
            main { editor.setSelection(0, 2) }
            await("selection disables preview") { button("4+1=5") == null }
            pass("calculator_delete_restore_and_real_cursor_selection")

            open(true)
            tap("123")
            await("new editor numeric keypad") { button("+") != null }
            main { listOf("1", "+", "1").forEach { checkNotNull(button(it)).performClick() } }
            await("initial stale-selection fixture") { button("1+1=2") != null }
            main {
                val old = checkNotNull(button("1+1=2"))
                editor.text.replace(2, 3, "5")
                old.performClick()
                check(editor.text.toString() == "1+5")
            }
            pass("calculator_stale_candidate_never_appends")

            setText("正".repeat(1000) + "1/3")
            await("external input and long text") { button("1/3≈0.333333333333") != null }
            tap("1/3≈0.333333333333")
            await("approximation append") { editor.text.endsWith("1/3≈0.333333333333") }
            pass("calculator_external_suffix_and_approximation")

            for (type in listOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)) {
                open(true, type)
                setText("1+1")
                settle()
                main { check(button("1+1=2") == null && reads == 0) }
            }
            open(true, unknownOffset = true)
            setText("1+1")
            settle()
            main { check(button("1+1=2") == null && reads > 0) }
            pass("calculator_no_reads_for_numeric_or_password_and_unknown_offset_is_safe")
        } finally {
            main { activity.finish() }
            saved.forEach(store::put)
            store.close()
        }
        return passed
    }
}
