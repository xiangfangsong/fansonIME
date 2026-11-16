package com.fanson.ime

import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.SurroundingText
import android.widget.EditText
import com.fanson.ime.data.LocalStore
import com.fanson.ime.engine.InputLanguage
import com.fanson.ime.settings.MainActivity

/** Synthetic editors on the explicitly selected project emulator only. */
object InputRegressionChecks {
    fun run(test: Instrumentation, properNamesOnly: Boolean = false): List<String> {
        fun <T> main(block: () -> T): T {
            var value: T? = null
            var failure: Throwable? = null
            test.runOnMainSync { try { value = block() } catch (error: Throwable) { failure = error } }
            failure?.let { throw it }
            @Suppress("UNCHECKED_CAST")
            return value as T
        }
        fun await(condition: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + 8000
            while (!main(condition)) {
                check(SystemClock.uptimeMillis() < deadline) { "Input regression state timed out" }
                SystemClock.sleep(50)
            }
        }
        fun settle() { SystemClock.sleep(250); test.waitForIdleSync() }
        fun views(root: View): List<View> = listOf(root) +
            if (root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
        fun button(label: String): View = WindowInspector.getGlobalWindowViews().flatMap { views(it) }
            .first { it.isShown && it.contentDescription?.toString() == label }
        fun shell(command: String) {
            test.uiAutomation.executeShellCommand(command).use { fd ->
                android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
            }
        }
        val store = LocalStore(test.targetContext)
        val saved = listOf("english_auto_capitalize", "input_language", "default_language", "last_non_english_language")
            .associateWith { store.get(it, if (it == "english_auto_capitalize") "true" else if (it == "last_non_english_language") "" else "wubi86") }
        val activity = test.startActivitySync(Intent(test.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        lateinit var service: InputMethodService
        var located = false
        lateinit var editor: EditText
        var rebound = false
        fun field(name: String): Any? = service.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(service)
        fun call(name: String) = service.javaClass.getDeclaredMethod(name).apply { isAccessible = true }.invoke(service)
        fun code() = field("currentCode") as String
        fun type(text: String) { main { text.forEach { button(it.toString()).performClick() } }; settle() }
        val passed = mutableListOf<String>()
        fun pass(name: String) {
            passed += name
            test.sendStatus(0, Bundle().apply { putString("input_check", name) })
        }
        fun setup(position: String = "normal", auto: Boolean = true) {
            store.put("english_auto_capitalize", auto.toString())
            store.put("input_language", "english")
            main {
                editor = object : EditText(activity) {
                    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
                        val base = super.onCreateInputConnection(outAttrs) ?: return null
                        return object : InputConnectionWrapper(base, false) {
                            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
                                if (position == "null") return null
                                val surrounding = super.getSurroundingText(beforeLength, afterLength, flags) ?: return null
                                return if (position == "unknown") SurroundingText(surrounding.text, surrounding.selectionStart, surrounding.selectionEnd, -1) else surrounding
                            }
                        }
                    }
                }.apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
                activity.setContentView(editor)
                editor.requestFocus()
            }
            await { editor.hasWindowFocus() && editor.hasFocus() }
            if (!rebound) {
                val manager = test.targetContext.getSystemService(InputMethodManager::class.java)
                manager.enabledInputMethodList.firstOrNull { it.packageName != test.targetContext.packageName }?.let { shell("ime set ${it.id}") }
                shell("ime set ${test.targetContext.packageName}/.ime.FansonInputMethodService")
                rebound = true
            }
            main { activity.getSystemService(InputMethodManager::class.java).showSoftInput(editor, InputMethodManager.SHOW_FORCED) }
            await {
                val key = runCatching { button("退格") }.getOrNull() ?: return@await false
                var context: Context = key.context
                while (context !is InputMethodService && context is ContextWrapper) context = context.baseContext
                if (context !is InputMethodService) return@await false
                service = context
                located = true
                field("ready") == true && field("language") == InputLanguage.ENGLISH &&
                    activity.getSystemService(InputMethodManager::class.java).isActive(editor)
            }
            settle()
        }
        fun touchDelete(hold: Long, cancel: Boolean = false): Pair<Runnable?, View> {
            val key = main { button("退格") }
            val xy = IntArray(2)
            main { key.getLocationOnScreen(xy); xy[0] += key.width / 2; xy[1] += key.height / 2 }
            val down = SystemClock.uptimeMillis()
            fun send(action: Int) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, xy[0].toFloat(), xy[1].toFloat(), 0)
                try { test.sendPointerSync(event) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN)
            val task = main { field("repeatAction") as? Runnable }
            SystemClock.sleep(hold)
            send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP)
            settle()
            main {
                check(field("repeatAction") == null)
                check(task == null || !(field("main") as Handler).hasCallbacks(task)) { "Deletion callback survived release/cancellation" }
            }
            return task to key
        }
        try {
            for (position in listOf("normal", "null", "unknown")) {
                setup(position, auto = false); type("eng")
                main { button("English").performClick() }; settle()
                main { check(code().isEmpty() && editor.text.toString() == "English") }
                setup(position, auto = false); type("england")
                main { button("England").performClick() }; settle()
                main { check(code().isEmpty() && editor.text.toString() == "England") }
                pass("english_proper_names_select_whole_word_$position")
            }
            setup(auto = false)
            main { button("切换大小写").performClick() }; type("eng")
            main { button("ENGLISH").performClick() }; settle()
            main { check(code().isEmpty() && editor.text.toString() == "ENGLISH") }
            pass("english_proper_names_respect_manual_caps")
            setup(auto = false); type("english")
            main { button("空格").performClick() }; settle()
            main { check(editor.text.toString() == "english ") }
            type("eng")
            main { button("自动拼写已开启").performClick() }; settle()
            type("land")
            main { check(code().isEmpty() && editor.text.toString() == "english england") }
            main { button("自动拼写已关闭").performClick() }; settle()
            pass("english_proper_names_keep_raw_space_and_spelling_off_literal")
            if (properNamesOnly) return passed
            for (auto in listOf(true, false)) {
                repeat(5) {
                    setup(auto = auto)
                    type("a")
                    touchDelete(650)
                    type("b")
                    main { check(code().equals("b", true) && editor.text.toString().equals("b", true)) { "New input was deleted after hold" } }
                }
                pass("delete_hold_empty_release_auto_$auto")
            }
            setup(auto = false); type("abcdef")
            touchDelete(40)
            main { check(code().length == 5 && editor.length() == 5) }
            pass("delete_short_touch_once")
            setup(auto = false); type("abcdefghij")
            touchDelete(650, cancel = true)
            val remaining = main { code().length.also { check(it in 1..8) } }
            settle(); main { check(code().length == remaining) }
            pass("delete_repeat_nonempty_cancel_stops")
            for (position in listOf("normal", "null", "unknown")) {
                repeat(5) {
                    setup(position)
                    type("a")
                    main { check(code().equals("a", true) && editor.length() == 1) { "First letter lost its composing state" } }
                    type("pple")
                    main { check(code().equals("apple", true) && editor.text.toString().equals("apple", true)) { "Word anchor changed" } }
                    main { button("换行").performClick() }; settle()
                    main { check(code().isEmpty() && editor.text.toString().equals("apple", true)) }
                }
                pass("english_first_letter_word_commit_$position")
                setup(position); type("apple")
                main { editor.setSelection(1) }; await { code().isEmpty() }
                type("b")
                main { check(code().equals("b", true) && editor.length() == 6) { "Cursor move replaced previous word" } }
                pass("english_real_cursor_move_$position")
                main { editor.setSelection(0, editor.length()) }; await { code().isEmpty() }
                type("cat")
                main { check(code().equals("cat", true) && editor.text.toString().equals("cat", true)) }
                pass("english_selection_replacement_$position")
            }
            return passed
        } finally {
            main { if (located) call("cancelRepeat"); editor.setText(""); activity.finish() }
            saved.forEach { (key, value) -> store.put(key, value) }
            store.close()
        }
    }
}
