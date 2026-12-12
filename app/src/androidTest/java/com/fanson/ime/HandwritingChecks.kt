package com.fanson.ime

import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import com.fanson.ime.data.LocalStore
import com.fanson.ime.engine.Candidate
import com.fanson.ime.handwriting.HandwritingBoard
import com.fanson.ime.keyboard.CandidateStrip
import com.fanson.ime.keyboard.ExpandedCandidateList
import com.fanson.ime.settings.MainActivity
import java.io.DataInputStream
import java.io.File

/** Uses synthetic MotionEvents and the packaged templates, with emulator networking disabled. */
@Suppress("DEPRECATION") // SHOW_FORCED makes the IME appear with the emulator hardware keyboard enabled.
internal object HandwritingChecks {
    fun run(test: Instrumentation): List<String> {
        fun <T> main(action: () -> T): T {
            var result: Result<T>? = null
            test.runOnMainSync { result = runCatching(action) }
            return checkNotNull(result).getOrThrow()
        }
        fun await(label: String, condition: () -> Boolean) {
            val end = SystemClock.uptimeMillis() + 8000
            while (!main(condition)) {
                check(SystemClock.uptimeMillis() < end) { "Handwriting check timed out: $label" }
                SystemClock.sleep(25)
            }
        }
        fun descendants(view: View): Sequence<View> = sequence {
            if (!view.isShown || !view.isAttachedToWindow || view.windowVisibility != View.VISIBLE) return@sequence
            yield(view)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
            }
        }
        fun views() = WindowInspector.getGlobalWindowViews().asSequence().flatMap(::descendants)
        fun button(label: String) = views().filterIsInstance<Button>().firstOrNull {
            it.contentDescription?.toString() == label || it.text.toString() == label
        }
        fun tap(label: String) {
            await(label) { button(label) != null }
            main { check(checkNotNull(button(label)).performClick()) }
        }
        fun board() = views().filterIsInstance<HandwritingBoard>().firstOrNull()
        fun candidates() = views().filterIsInstance<Button>().filter { it.tag is Candidate }.toList()
        fun candidate(text: String) = candidates().firstOrNull { (it.tag as Candidate).text == text }
        fun mode(label: String) {
            await("mode button") { views().filterIsInstance<Button>().any { it.contentDescription?.toString()?.startsWith("手写输出模式，") == true } }
            main { views().filterIsInstance<Button>().first { it.contentDescription?.toString()?.startsWith("手写输出模式，") == true }.performClick() }
            await("mode menu $label") { views().filterIsInstance<ListView>().any { list -> descendants(list).filterIsInstance<TextView>().any { it.text.toString() == label } } }
            main {
                val list = views().filterIsInstance<ListView>().first { descendants(it).filterIsInstance<TextView>().any { item -> item.text.toString() == label } }
                val i = (0 until list.childCount).first { index -> descendants(list.getChildAt(index)).filterIsInstance<TextView>().any { it.text.toString() == label } }
                val position = list.firstVisiblePosition + i
                check(list.performItemClick(list.getChildAt(i), position, list.adapter.getItemId(position)))
            }
            await("mode selected $label and popup closed") {
                button("手写输出模式，$label") != null &&
                    views().filterIsInstance<ListView>().none { list -> descendants(list).filterIsInstance<TextView>().any { it.text.toString() == label } }
            }
        }
        val templates = test.targetContext.assets.open("handwriting.bin").use { raw ->
            val input = DataInputStream(raw.buffered())
            check(input.readInt() == 0x46494d31)
            input.readUTF()
            buildMap {
                repeat(input.readInt()) {
                    val text = String(Character.toChars(input.readInt()))
                    val strokes = List(input.readUnsignedByte()) { IntArray(10) { input.readUnsignedByte() } }
                    if (text in setOf("一", "龙", "龍", "行")) put(text, strokes)
                }
            }
        }
        fun write(text: String) = main {
            val surface = checkNotNull(board())
            val scale = minOf(surface.width, surface.height) * .88f
            for (stroke in checkNotNull(templates[text])) {
                val down = SystemClock.uptimeMillis()
                for (i in 0 until 5) {
                    val x = surface.width / 2f + scale * (stroke[2 * i] / 255f - .5f)
                    val y = surface.height / 2f + scale * (stroke[2 * i + 1] / 255f - .5f)
                    val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; 4 -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
                    val event = MotionEvent.obtain(down, down, action, x, y, 0)
                    try { check(surface.dispatchTouchEvent(event)) } finally { event.recycle() }
                }
            }
        }
        val store = LocalStore(test.targetContext)
        val saved = mapOf("input_language" to "wubi86", "last_non_english_language" to "", "handwriting_output" to "ORIGINAL",
            "calculation_candidates" to "false").mapValues { (key, default) -> store.get(key, default) }
        store.put("input_language", "wubi86")
        store.put("handwriting_output", "ORIGINAL")
        store.put("calculation_candidates", "false")
        val activity = test.startActivitySync(Intent(test.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val manager = activity.getSystemService(InputMethodManager::class.java)
        fun openEditor() = main {
            EditText(activity).apply {
                id = View.generateViewId()
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                activity.setContentView(this)
                check(requestFocus())
            }
        }
        val editor = openEditor()
        val passed = mutableListOf<String>()
        fun pass(label: String) { passed += label; test.sendStatus(0, Bundle().apply { putString("handwriting_check", label) }) }
        try {
            await("editor focus") { editor.hasWindowFocus() && manager.isActive(editor) }
            main { manager.showSoftInput(editor, InputMethodManager.SHOW_FORCED) }
            await("language key enabled") { button("切换语言")?.isEnabled == true }
            main { check(checkNotNull(button("切换语言")).performLongClick()) }
            await("language menu") { button("中文手写") != null }
            main {
                val popup = views().first { it.contentDescription == "输入语言列表" }
                check(descendants(popup).filterIsInstance<Button>().map { it.text.toString() }.toList() ==
                    listOf("English", "五笔86", "全拼26键", "中文手写", "한국어"))
            }
            tap("中文手写")
            await("handwriting keyboard") { board()?.width?.let { it > 0 } == true }
            main {
                for (label in listOf("撤一笔", "清空笔迹", "空格", "退格", "换行")) {
                    val key = checkNotNull(button(label))
                    check(key.text.isEmpty() && key.foreground != null && key.width > 0)
                }
                val modeKey = checkNotNull(button("手写输出模式，原字"))
                check(modeKey.layout.getEllipsisCount(0) == 0)
            }
            pass("handwriting_menu_order_and_icon_only_accessible_keys")

            val firstStrokeAt = SystemClock.elapsedRealtime()
            write("一")
            await("first stroke") { candidate("一") != null }
            test.sendStatus(0, Bundle().apply { putLong("handwriting_first_stroke_to_visible_ms", SystemClock.elapsedRealtime() - firstStrokeAt) })
            main {
                check(candidates().size > 1)
                check(views().filterIsInstance<CandidateStrip>().single().visibleCandidateCount == candidates().size)
                check(checkNotNull(candidate("一")).text.contains("yī"))
                check(editor.text.isEmpty())
            }
            tap("展开候选")
            await("bounded expanded matches") { views().filterIsInstance<ExpandedCandidateList>().any { it.totalCandidateCount in 2..24 } }
            tap("收起候选")
            await("board restored") { board() != null && candidate("一") != null }
            tap("撤一笔")
            await("undo last trace") { candidates().isEmpty() }
            pass("handwriting_first_stroke_readings_bounded_candidates_and_undo")

            write("龙")
            await("original glyph") { candidate("龙") != null }
            mode("繁體")
            await("converted traditional candidate") { candidate("龍") != null && candidate("龙") == null }
            main { check(checkNotNull(candidate("龍")).performClick()) }
            await("one traditional character committed") { editor.text.toString() == "龍" && candidates().isEmpty() }
            mode("简体")
            write("龍")
            await("converted simplified candidate") { candidate("龙") != null && candidate("龍") == null }
            main { check(checkNotNull(candidate("龙")).performClick()) }
            await("one simplified character committed") { editor.text.toString() == "龍龙" }
            check(store.get("handwriting_output", "") == "SIMPLIFIED")
            tap("空格"); await("host space") { editor.text.toString() == "龍龙 " }
            tap("退格"); await("host backspace") { editor.text.toString() == "龍龙" }
            tap("换行"); await("host enter") { editor.text.toString() == "龍龙\n" }
            pass("handwriting_script_modes_commit_displayed_glyph_and_editor_keys")

            mode("原字")
            write("行")
            await("polyphone") { candidate("行")?.text?.let { it.contains("xíng") && it.contains("háng") } == true }
            SystemClock.sleep(200) // Allow the mode popup exit animation to finish before capture.
            test.waitForIdleSync()
            test.uiAutomation.takeScreenshot()?.let { bitmap ->
                val directory = File(test.targetContext.externalCacheDir, "qa").apply { mkdirs() }
                File(directory, "handwriting-${bitmap.width}.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            val old = main { checkNotNull(candidate("行")) }
            tap("清空笔迹")
            main { old.performClick() }
            await("clear rejects old candidate") { candidates().isEmpty() && editor.text.toString() == "龍龙\n" }
            write("行")
            val next = openEditor()
            await("new editor focused") { next.hasFocus() && next.hasWindowFocus() }
            main { manager.restartInput(next); manager.showSoftInput(next, InputMethodManager.SHOW_FORCED) }
            await("new editor active") { manager.isActive(next) }
            await("handwriting in the new editor") { board() != null }
            await("new editor discards ink") { candidates().isEmpty() }
            main { check(next.text.isEmpty()) }
            pass("handwriting_polyphones_clear_and_editor_session_isolation")
            return passed
        } finally {
            saved.forEach(store::put)
            store.close()
            main { activity.finish() }
        }
    }
}
