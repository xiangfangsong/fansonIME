package com.fanson.ime

import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.SurroundingText
import android.widget.EditText
import com.fanson.ime.data.HanjaRepository
import com.fanson.ime.data.LocalStore
import com.fanson.ime.data.WubiRepository
import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.HanjaLexicon
import com.fanson.ime.engine.InputLanguage
import com.fanson.ime.engine.KoreanEngine
import com.fanson.ime.engine.WubiEngine
import com.fanson.ime.ime.HanjaController
import com.fanson.ime.settings.MainActivity
import java.util.concurrent.Executor

/** Focused real resources, controlled failures, and synthetic editor UI. Emulator only. */
object LexiconHanjaChecks {
    fun run(test: Instrumentation): List<String> {
        val passed = mutableListOf<String>()
        fun pass(name: String) {
            passed += name
            test.sendStatus(0, Bundle().apply { putString("lexicon_hanja_check", name) })
        }
        fun <T> main(block: () -> T): T {
            var value: T? = null
            var failure: Throwable? = null
            test.runOnMainSync { try { value = block() } catch (error: Throwable) { failure = error } }
            failure?.let { throw it }
            @Suppress("UNCHECKED_CAST") return value as T
        }
        fun await(condition: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + 8000
            while (!main(condition)) {
                check(SystemClock.uptimeMillis() < deadline) { "Lexicon/Hanja state timed out after ${passed.lastOrNull()}" }
                SystemClock.sleep(50)
            }
        }
        fun settle() { SystemClock.sleep(200); test.waitForIdleSync() }
        fun views(root: View): List<View> = listOf(root) + if (root is ViewGroup)
            (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
        fun button(label: String) = WindowInspector.getGlobalWindowViews().flatMap { views(it) }
            .first { it.isShown && it.contentDescription?.toString() == label }
        fun tap(label: String) { main { button(label).performClick() }; settle() }
        fun screenshot(name: String) {
            test.waitForIdleSync(); SystemClock.sleep(180)
            val bitmap = test.uiAutomation.takeScreenshot() ?: return
            val directory = java.io.File(test.targetContext.externalCacheDir, "qa").apply { mkdirs() }
            java.io.File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        val store = LocalStore(test.targetContext)
        val saved = listOf("input_language", "number_row", "wubi_frequency").associateWith { store.get(it, if (it == "input_language") "wubi86" else "true") }
        WubiRepository(test.targetContext, store).use { repository ->
            for ((word, code) in listOf("微信" to "tmwy", "迪拜" to "mprd", "支付宝" to "fwpg", "高铁" to "ymqr", "人工智能" to "watc")) {
                check(repository.lookup(code).any { it.text == word }) { "Missing common Wubi word" }
            }
            check(repository.lookup("tmwy").first().text == "微信")
            check(repository.lookup("mprd").take(2).map { it.text } == listOf("崇拜", "迪拜"))
            check(repository.lookup("a").first().text == "工")
            pass("wubi_real_common_words_rank_collision_and_short_code")
            val placeEngine = WubiEngine(repository)
            for ((code, first, place) in listOf(Triple("rajf", "撒野", "拱墅"), Triple("wtsy", "叙述", "余杭"))) {
                code.forEach { check(placeEngine.letter(it).commits.isEmpty()) }
                check(placeEngine.candidates.take(2).map { it.text } == listOf(first, place))
                check(placeEngine.select(1).commits == listOf(place))
            }
            for ((code, place) in listOf("rjaq" to "拱墅区", "wsaq" to "余杭区", "qqiy" to "铜锣湾",
                    "khni" to "路氹", "ckym" to "台中市", "fdad" to "雷克雅未克")) {
                check(repository.lookup(code).any { it.text == place && it.exact })
            }
            pass("wubi_place_name_exact_selection_and_prior_first_candidate")
            val engine = WubiEngine(repository)
            "tmwy".forEach { check(engine.letter(it).commits.isEmpty()) }
            check(engine.letter('a').commits == listOf("微信") && engine.code == "a")
            engine.reset(); engine.letter('z')
            check(engine.space().commits.isEmpty() && engine.code == "z")
            pass("wubi_real_fifth_key_and_no_match_preservation")
            store.addPhrase("tmwy", "合成短语")
            check(repository.lookup("tmwy").first().text == "合成短语")
            store.removePhrase("tmwy", "合成短语")
            pass("wubi_custom_phrase_priority_after_resource_upgrade")
            val times = mutableListOf<Long>()
            repeat(10) {
                for (code in listOf("t", "tm", "tmw", "tmwy", "m", "mp", "mpr", "mprd", "w", "wa", "wat", "watc")) {
                    val start = System.nanoTime(); repository.lookup(code); times += System.nanoTime() - start
                }
            }
            times.sort()
            test.sendStatus(0, Bundle().apply { putLong("wubi_lookup_p95_us", times[(times.size * .95).toInt()] / 1000) })
            pass("wubi_expanded_resource_bounded_lookup_measurement")
            for (first in 'a'..'y') {
                val code = first.toString()
                repository.cachePrefixes = false
                val expected = repository.lookup(code)
                repository.cachePrefixes = true
                check(repository.lookup(code) == expected && repository.lookup(code) == expected)
            }
            val extra = "合成缓存核对"
            store.addPhrase("t", extra)
            try { check(repository.lookup("t").first().text == extra) }
            finally { store.removePhrase("t", extra) }
            check(repository.lookup("t").none { it.text == extra })
            pass("wubi_all_initial_prefixes_equivalent_and_phrases_live")
        }
        HanjaRepository(test.targetContext).use { repository ->
            for ((text, reading) in listOf("韓國" to "한국", "韩国" to "한국", "漢字" to "한자", "汉字" to "한자", "中国" to "중국", "银行" to "은행")) {
                val results = repository.reverse(text)
                check(results.any { it.text == reading } && results.all { it.code == text })
                check(results.map { it.text }.distinct().size == results.size)
            }
            check(repository.reverse("女").map { it.text }.containsAll(listOf("녀", "여")))
            check(repository.reverse("干").map { it.text }.containsAll(listOf("간", "건")))
            check(repository.reverse("樂").map { it.text } == repository.reverse("樂").map { it.text })
            check(repository.reverse("𠀀").isEmpty())
            pass("hanja_reverse_dictionary_simplified_multireading_normalization")
            check(repository.lookup("한국").any { it.text == "韓國" })
            check(repository.lookup("한자").any { it.text == "漢字" })
            check(repository.lookup("가").take(2).map { it.text } == listOf("可", "家"))
            check(repository.lookup("힣힣").isEmpty())
            pass("hanja_real_dictionary_words_single_order_no_match")
        }
        val activity = test.startActivitySync(Intent(test.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        lateinit var editor: EditText
        lateinit var service: InputMethodService
        var rebound = false
        fun field(name: String): Any? = service.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(service)
        fun code() = field("currentCode") as String
        fun candidates() = field("hanja\$delegate").let { (it as Lazy<*>).value as HanjaController }.candidates
        fun setup(position: String = "normal", numberRow: Boolean = true) {
            store.put("input_language", "korean"); store.put("number_row", numberRow.toString())
            main {
                editor = object : EditText(activity) {
                    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
                        val base = super.onCreateInputConnection(outAttrs) ?: return null
                        return object : InputConnectionWrapper(base, false) {
                            override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
                                if (position == "null") return null
                                val value = super.getSurroundingText(beforeLength, afterLength, flags) ?: return null
                                return if (position == "unknown") SurroundingText(value.text, value.selectionStart, value.selectionEnd, -1) else value
                            }
                        }
                    }
                }.apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
                activity.setContentView(editor); editor.requestFocus()
            }
            await { editor.hasWindowFocus() && editor.hasFocus() }
            if (!rebound) {
                val manager = test.targetContext.getSystemService(InputMethodManager::class.java)
                fun shell(command: String) { test.uiAutomation.executeShellCommand(command).use { fd ->
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
                } }
                manager.enabledInputMethodList.firstOrNull { it.packageName != test.targetContext.packageName }?.let { shell("ime set ${it.id}") }
                shell("ime set ${test.targetContext.packageName}/.ime.FansonInputMethodService"); rebound = true
            }
            main { activity.getSystemService(InputMethodManager::class.java).showSoftInput(editor, InputMethodManager.SHOW_FORCED) }
            await {
                val key = runCatching { button("退格") }.getOrNull() ?: return@await false
                var context: Context = key.context
                while (context !is InputMethodService && context is ContextWrapper) context = context.baseContext
                if (context !is InputMethodService) return@await false
                service = context
                field("ready") == true && field("language") == InputLanguage.KOREAN
            }
            settle()
        }
        fun type(keys: String) { main { keys.forEach { button(KoreanEngine.keyLabel(it).toString()).performClick() } }; settle() }
        try {
            for ((source, reading, traditional) in listOf(
                Triple("韓國", "한국", "韓國"), Triple("韩国", "한국", "韓國"),
                Triple("汉字", "한자", "漢字"), Triple("中国", "중국", "中國"), Triple("银行", "은행", "銀行")
            )) {
                setup(); main { editor.setText(source); editor.setSelection(source.length) }; settle()
                tap("한/漢"); await { candidates().any { it.text == reading } }
                tap(reading); await { editor.text.toString() == reading && code().isEmpty() }
                tap("한/漢"); await { candidates().any { it.text == traditional } }
                tap(traditional); await { editor.text.toString() == traditional }
            }
            pass("hanja_reverse_ui_traditional_simplified_roundtrip")
            setup(); main { editor.setText("😀 汉字 末"); editor.setSelection(3, 5) }; settle()
            tap("한/漢"); await { candidates().any { it.text == "한자" } }
            screenshot("hanja-reverse-0.6.1")
            tap("한자"); await { editor.text.toString() == "😀 한자 末" && editor.selectionStart == 5 }
            setup(); main { editor.setText("𠀀漢字"); editor.setSelection(4) }; settle()
            tap("한/漢"); await { candidates().any { it.text == "한자" } }
            tap("한자"); await { editor.text.toString() == "𠀀한자" }
            pass("hanja_reverse_ui_selection_and_astral_suffix_offsets")
            for (source in listOf("漢한", "漢\uFE00", "甲漢字")) {
                setup(); main { editor.setText(source); editor.setSelection(0, source.length) }; settle()
                tap("한/漢"); check(main { candidates().isEmpty() && editor.text.toString() == source })
            }
            pass("hanja_reverse_ui_mixed_variation_unknown_selection_preserved")
            setup(); main { editor.setText("女"); editor.setSelection(1) }; settle()
            tap("한/漢"); await { candidates().any { it.text == "여" } && candidates().any { it.text == "녀" } }
            tap("여"); type("rk"); await { editor.text.toString() == "여가" }
            pass("hanja_reverse_ui_multireading_and_continue_composing")
            setup(); main { editor.setText("汉字"); editor.setSelection(2) }; settle()
            tap("한/漢"); await { candidates().isNotEmpty() }
            main { editor.setSelection(0) }; await { candidates().isEmpty() }
            type("rk"); await { editor.text.toString() == "가汉字" }
            pass("hanja_reverse_ui_cursor_move_invalidates_anchor")
            for (position in listOf("null", "unknown")) {
                setup(position); main { editor.setText("汉字"); editor.setSelection(2) }; settle()
                tap("한/漢"); check(main { candidates().isEmpty() && editor.text.toString() == "汉字" })
            }
            pass("hanja_reverse_ui_unreliable_host_preserves_source")
            setup(); type("gksrnr")
            check(main { editor.text.toString() } == "한국")
            tap("한/漢"); await { candidates().any { it.text == "韓國" } }
            screenshot("hanja-word-0.6.0")
            tap("韓國"); await { editor.text.toString() == "韓國" && code().isEmpty() }
            type("gkswk"); tap("한/漢"); await { candidates().any { it.text == "漢字" } }
            tap("漢字"); await { editor.text.toString() == "韓國漢字" }
            pass("hanja_ui_composing_whole_word_suffix_and_continue")
            setup(numberRow = false)
            main { editor.setText("😀 한국 끝"); editor.setSelection(3, 5) }; settle()
            tap("한/漢"); await { candidates().any { it.text == "韓國" } }
            tap("韓國"); await { editor.text.toString() == "😀 韓國 끝" }
            pass("hanja_ui_selection_surrogate_prefix_number_row_off")
            setup(); type("rk"); tap("한/漢"); await { candidates().isNotEmpty() }
            tap("展开候选"); screenshot("hanja-expanded-0.6.0"); tap("家"); await { editor.text.toString() == "家" }
            pass("hanja_ui_single_syllable_expanded_candidate")
            setup(); type("gkswk"); tap("한/漢"); await { candidates().isNotEmpty() }
            tap("한/漢"); type("r"); await { editor.text.toString() == "한작" }
            pass("hanja_ui_cancel_keeps_composing_history")
            setup(); type("gkswk"); tap("한/漢"); await { candidates().isNotEmpty() }
            type("r"); await { editor.text.toString() == "한작" && candidates().isEmpty() }
            pass("hanja_ui_continue_typing_cancels_candidates")
            setup(); main { editor.setText("힣힣"); editor.setSelection(2) }; settle()
            tap("한/漢"); await { candidates().isEmpty() }
            check(main { editor.text.toString() } == "힣힣")
            pass("hanja_ui_no_match_preserves_source")
            setup(); type("gkswk"); tap("한/漢"); await { candidates().isNotEmpty() }
            main { editor.setSelection(0) }; await { candidates().isEmpty() && code().isEmpty() }
            type("rk"); await { editor.text.toString() == "가한자" }
            pass("hanja_ui_real_cursor_move_invalidates_anchor")
            setup(); type("gkswk"); tap("한/漢"); await { candidates().isNotEmpty() }
            tap("切换语言"); await { field("language") == InputLanguage.ENGLISH && candidates().isEmpty() }
            pass("hanja_ui_language_switch_invalidates_candidates")
            for (position in listOf("null", "unknown")) {
                setup(position); type("gkswk"); tap("한/漢")
                check(main { editor.text.toString() == "한자" && candidates().isEmpty() })
                pass("hanja_ui_no_position_preserves_text_$position")
            }
            setup(); type("gkswk")
            val point = IntArray(2)
            main { val key = button("한/漢"); key.getLocationOnScreen(point); point[0] += key.width / 2; point[1] += key.height / 2 }
            val down = SystemClock.uptimeMillis()
            fun touch(action: Int) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point[0].toFloat(), point[1].toFloat(), 0)
                try { test.sendPointerSync(event) } finally { event.recycle() }
            }
            touch(MotionEvent.ACTION_DOWN); SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 180L); touch(MotionEvent.ACTION_UP); settle()
            await { editor.text.toString() == "한자\"" && candidates().isEmpty() }
            pass("hanja_ui_quote_long_press_keeps_original_action")
            main {
                val synthetic = EditText(activity)
                val pending = ArrayDeque<Runnable>()
                var epoch = 1L
                var reject = false
                var selectionAccepted = true
                var allowed = true
                val ic = object : BaseInputConnection(synthetic, true) {
                    override fun getEditable() = synthetic.text
                    override fun setSelection(start: Int, end: Int): Boolean = selectionAccepted && super.setSelection(start, end)
                }
                val controller = HanjaController({ ic }, Executor { pending.add(it) }, { it() }, { epoch }, { allowed },
                    { HanjaLexicon { listOf(Candidate("漢字", it)) } }, { ic.finishComposingText() },
                    { if (reject) false else ic.commitText(it, 1) }, {}, {})
                fun prepare() { controller.cancel(); synthetic.setText("한자"); synthetic.setSelection(2); controller.toggle() }
                prepare(); controller.cancel(); pending.removeFirst().run(); check(!controller.active)
                prepare(); epoch++; pending.removeFirst().run(); check(controller.candidates.isEmpty()); controller.cancel()
                prepare(); synthetic.setText("가나"); synthetic.setSelection(2); pending.removeFirst().run(); check(!controller.active)
                pass("hanja_control_delayed_cancel_session_and_text_revision")
                for (failure in listOf("commit", "selection")) {
                    prepare(); pending.removeFirst().run()
                    reject = failure == "commit"; selectionAccepted = failure != "selection"
                    controller.select(controller.candidates.first())
                    check(synthetic.text.toString() == "한자" && synthetic.selectionStart == 2 && synthetic.selectionEnd == 2)
                    reject = false; selectionAccepted = true
                }
                pass("hanja_control_rejected_commit_selection_preserves_source")
                prepare(); pending.removeFirst().run(); val stale = controller.candidates.first(); epoch++
                controller.select(stale); check(synthetic.text.toString() == "한자" && !controller.active)
                allowed = false; controller.toggle(); check(!controller.active && pending.isEmpty())
                pass("hanja_control_session_recheck_and_password_policy")
            }
            return passed
        } finally {
            main { editor.setText(""); activity.finish() }
            saved.forEach { (key, value) -> store.put(key, value) }; store.close()
        }
    }
}
