package com.fanson.ime

import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.fanson.ime.data.HanjaRepository
import com.fanson.ime.data.LocalStore
import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.HanjaLexicon
import com.fanson.ime.engine.InputLanguage
import com.fanson.ime.ime.HanjaController
import com.fanson.ime.settings.MainActivity
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/** Cross-language and resource-failure probes. All editors/data are synthetic. */
object SharedInputChecks {
    fun run(test: Instrumentation, speedOnly: Boolean = false): List<String> {
        val passed = mutableListOf<String>()
        fun pass(name: String) {
            passed += name
            test.sendStatus(0, Bundle().apply { putString("shared_input_check", name) })
        }
        fun <T> main(block: () -> T): T {
            var result: T? = null
            var failure: Throwable? = null
            test.runOnMainSync { try { result = block() } catch (error: Throwable) { failure = error } }
            failure?.let { throw it }
            @Suppress("UNCHECKED_CAST") return result as T
        }
        fun await(ready: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (!main(ready)) {
                check(SystemClock.uptimeMillis() < deadline) { "Shared input timed out after ${passed.lastOrNull()}" }
                SystemClock.sleep(40)
            }
        }
        fun settle() { SystemClock.sleep(150); test.waitForIdleSync() }
        fun views(view: View): List<View> = listOf(view) + if (view is ViewGroup)
            (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
        fun buttons() = WindowInspector.getGlobalWindowViews().flatMap(::views).filter { it.isShown }
        fun button(label: String) = buttons().first { it.contentDescription?.toString() == label }
        fun tap(label: String) { main { button(label).performClick() }; settle() }
        fun shell(command: String) { test.uiAutomation.executeShellCommand(command).use { fd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
        } }
        val store = LocalStore(test.targetContext)
        val saved = listOf("input_language", "default_language", "last_non_english_language", "number_row", "english_auto_capitalize", "wubi_frequency")
            .associateWith { store.get(it, when (it) { "input_language", "default_language" -> "wubi86"; "last_non_english_language" -> ""; else -> "true" }) }
        val activity = test.startActivitySync(Intent(test.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val manager = activity.getSystemService(InputMethodManager::class.java)
        lateinit var editor: EditText
        lateinit var service: InputMethodService
        var rebound = false
        var gate: CountDownLatch? = null
        fun field(name: String): Any? = service.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(service)
        fun code() = field("currentCode") as String
        fun hanja() = (field("hanja\$delegate") as Lazy<*>).value as HanjaController
        fun setup(mode: InputLanguage, password: Boolean = false, options: Int = 0) {
            store.put("input_language", mode.value); store.put("number_row", "true")
            store.put("english_auto_capitalize", "false"); store.put("wubi_frequency", "false")
            main {
                editor = EditText(activity).apply {
                    inputType = InputType.TYPE_CLASS_TEXT or if (password) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    imeOptions = options
                    isSaveEnabled = false
                }
                activity.setContentView(editor); editor.requestFocus()
            }
            await { editor.hasWindowFocus() && editor.hasFocus() }
            if (!rebound) {
                manager.enabledInputMethodList.firstOrNull { it.packageName != test.targetContext.packageName }?.let { shell("ime set ${it.id}") }
                shell("ime set ${test.targetContext.packageName}/.ime.FansonInputMethodService"); rebound = true
            }
            main { manager.showSoftInput(editor, InputMethodManager.SHOW_FORCED) }
            val expected = if (password) InputLanguage.ENGLISH else mode
            await {
                val key = buttons().firstOrNull { it.contentDescription?.toString() == "退格" } ?: return@await false
                var context: Context = key.context
                while (context !is InputMethodService && context is ContextWrapper) context = context.baseContext
                if (context !is InputMethodService) return@await false
                service = context
                field("ready") == true && field("language") == expected && manager.isActive(editor)
            }
            settle()
        }
        fun choose(mode: InputLanguage) {
            main { service.javaClass.getDeclaredMethod("chooseLanguage", InputLanguage::class.java).apply { isAccessible = true }.invoke(service, mode) }
            await { field("language") == mode }; settle()
        }
        fun keysNow(text: String) { text.forEach { key -> buttons().first { it.tag == key.toString() }.performClick() } }
        fun type(text: String) { main { keysNow(text) }; settle() }
        fun select(text: String) {
            await { buttons().any { (it.tag as? Candidate)?.text == text } }
            main { buttons().first { (it.tag as? Candidate)?.text == text }.performClick() }; settle()
        }
        fun holdWorker() {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            gate = release
            (main { field("worker") } as ExecutorService).execute {
                started.countDown()
                check(release.await(15, TimeUnit.SECONDS)) { "Synthetic worker gate was not released" }
            }
            check(started.await(5, TimeUnit.SECONDS))
        }
        fun releaseWorker() { gate?.countDown(); gate = null }
        try {
            if (speedOnly) {
                // Pace to absolute deadlines. Avoid per-key view traversal or waiting for the IME to settle.
                for (rate in listOf(5, 15)) {
                    setup(InputLanguage.WUBI)
                    val times = if (rate == 5) 150 else 100
                    val actions = "tmwy mprd ".repeat(times)
                    val expected = "微信崇拜".repeat(times)
                    val points = main {
                        actions.toSet().associateWith { key ->
                            val view = if (key == ' ') button("空格") else buttons().first { it.tag == key.toString() }
                            IntArray(2).also {
                                view.getLocationOnScreen(it)
                                it[0] += view.width / 2
                                it[1] += view.height / 2
                            }
                        }
                    }
                    val start = SystemClock.uptimeMillis()
                    var worstLag = 0L
                    actions.forEachIndexed { index, key ->
                        val due = start + 1000L * index / rate
                        SystemClock.sleep((due - SystemClock.uptimeMillis()).coerceAtLeast(0))
                        val down = SystemClock.uptimeMillis()
                        worstLag = maxOf(worstLag, down - due)
                        val point = points.getValue(key)
                        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                            if (action == MotionEvent.ACTION_UP) SystemClock.sleep(18)
                            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                                point[0].toFloat(), point[1].toFloat(), 0)
                            try { test.sendPointerSync(event) } finally { event.recycle() }
                        }
                        if ((index + 1) % 150 == 0) {
                            test.sendStatus(0, Bundle().apply { putInt("injected_actions", index + 1) })
                        }
                    }
                    await { editor.text.length >= expected.length && code().isEmpty() }
                    val elapsed = SystemClock.uptimeMillis() - start
                    settle()
                    check(main { editor.text.toString() == expected && code().isEmpty() })
                    test.sendStatus(0, Bundle().apply {
                        putLong("elapsed_ms", elapsed)
                        putLong("max_injection_lag_ms", worstLag)
                        putInt("verified_characters", expected.length)
                    })
                    check(elapsed <= 1000L * actions.length / rate + 1000L)
                    pass("wubi_system_touch_${rate}_keys_per_second")
                }
                return passed
            }
            // Fresh service, first ever conversion request queued behind a controlled
            // barrier: switch away before the real on-demand repository is opened.
            setup(InputLanguage.KOREAN)
            check(main { field("hanjaRepository") } == null)
            type("gkswk"); holdWorker(); tap("한/漢")
            choose(InputLanguage.WUBI)
            main { keysNow("tmwy"); button("空格").performClick() }
            releaseWorker()
            await { editor.text.toString() == "한자微信" && code().isEmpty() && !hanja().active }
            check(main { field("hanjaRepository") } != null)
            pass("hanja_cold_load_switch_to_wubi_rejects_stale_result_and_keeps_fifo_commit")

            setup(InputLanguage.KOREAN)
            var expected = ""
            repeat(5) {
                choose(InputLanguage.KOREAN); type("gkswk"); tap("한/漢")
                await { hanja().candidates.any { it.text == "漢字" } }; select("漢字")
                expected += "漢字"
                choose(InputLanguage.ENGLISH); type("apple"); select("apple"); expected += "apple"
                choose(InputLanguage.PINYIN); type("weixin"); select("微信"); expected += "微信"
                choose(InputLanguage.WUBI); type("tmwy"); select("微信"); expected += "微信"
                await { editor.text.toString() == expected && code().isEmpty() && !hanja().active }
            }
            pass("four_languages_five_rounds_composing_candidate_and_conversion_isolation")

            for (mode in listOf(InputLanguage.WUBI, InputLanguage.PINYIN)) {
                setup(mode)
                main { repeat(30) { keysNow(if (mode == InputLanguage.WUBI) "tmwy" else "weixin"); button("空格").performClick() } }
                await { editor.text.toString() == "微信".repeat(30) && code().isEmpty() }
                pass(if (mode == InputLanguage.WUBI) "wubi_thirty_queued_words_no_lost_intermediate_commits" else "pinyin_thirty_queued_words_no_lost_intermediate_commits")
            }

            setup(InputLanguage.WUBI)
            type("tmwy")
            await { buttons().any { (it.tag as? Candidate)?.text == "微信" } }
            holdWorker()
            val next = main {
                buttons().first { (it.tag as? Candidate)?.text == "微信" }.performClick()
                buttons().first { it.tag == "t" }
            }
            val xy = IntArray(2)
            main { next.getLocationOnScreen(xy); xy[0] += next.width / 2; xy[1] += next.height / 2 }
            val down = SystemClock.uptimeMillis()
            fun touch(action: Int) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, xy[0].toFloat(), xy[1].toFloat(), 0)
                try { test.sendPointerSync(event) } finally { event.recycle() }
            }
            touch(MotionEvent.ACTION_DOWN)
            try {
                check(main { next.isPressed })
                releaseWorker()
                await { editor.text.length == 2 && code().isEmpty() }
            } finally { touch(MotionEvent.ACTION_UP) }
            settle()
            check(main { code() == "t" && next.isAttachedToWindow }) { "Held next key interrupted by selection" }
            pass("wubi_selection_preserves_next_touch")

            // Simulate delayed resource delivery independently of file and emulator cache state.
            fun delayReady() = service.javaClass.getDeclaredField("ready").apply { isAccessible = true }.setBoolean(service, false)
            fun deliverReady() = service.javaClass.getDeclaredMethod("completeStartup").apply { isAccessible = true }.invoke(service)
            setup(InputLanguage.WUBI)
            main {
                delayReady()
                val first = buttons().first { it.tag == "t" }
                keysNow("tm")
                check(code().isEmpty() && field("startupConnection") != null)
                deliverReady()
                check(first.isAttachedToWindow)
                keysNow("wy")
                button("空格").performClick()
            }
            await { editor.text.toString() == "微信" && code().isEmpty() }
            pass("wubi_delayed_ready_preserves_first_keys_before_live_input")
            main {
                delayReady()
                keysNow("tm")
                service.onStartInput(service.currentInputEditorInfo!!, true)
                check(field("startupConnection") == null)
                deliverReady()
            }
            settle()
            check(main { code().isEmpty() && editor.text.length == 2 })
            pass("wubi_restart_discards_pending_startup_keys")
            setup(InputLanguage.WUBI, options = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
            main {
                delayReady()
                keysNow("t")
                check(field("startupConnection") == null)
                deliverReady()
            }
            settle()
            check(main { code().isEmpty() && editor.text.isEmpty() })
            pass("wubi_private_no_startup_buffer")
            tap("符号")
            await { buttons().any { it.contentDescription == "短语" && !it.isEnabled } }
            tap("返回键盘")
            pass("private_field_disables_phrase_list")

            setup(InputLanguage.WUBI)
            holdWorker()
            main {
                button("符号").performClick()
                keysNow("t")
            }
            releaseWorker()
            await { field("panel") == "symbols" }
            settle()
            check(main { code().isEmpty() && editor.text.isEmpty() })
            pass("wubi_no_old_key_during_panel_transition")

            setup(InputLanguage.WUBI)
            main {
                val left = buttons().first { it.tag == "t" }
                val right = buttons().first { it.tag == "y" }
                check(left.right == right.left)
                left.getLocationOnScreen(xy)
                xy[0] += left.width - 1
                xy[1] += left.height / 2
            }
            val edgeTime = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(edgeTime, SystemClock.uptimeMillis(), action, xy[0].toFloat(), xy[1].toFloat(), 0)
                try { test.sendPointerSync(event) } finally { event.recycle() }
            }
            await { code() == "t" }
            pass("wubi_horizontal_gap_belongs_to_one_letter")

            setup(InputLanguage.WUBI); val oldEditor = editor
            holdWorker(); main { repeat(10) { keysNow("tmwy"); button("空格").performClick() } }
            setup(InputLanguage.PINYIN)
            main { keysNow("weixin"); button("空格").performClick() }; releaseWorker()
            await { editor.text.toString() == "微信" && code().isEmpty() }
            check(main { oldEditor.text.isEmpty() })
            pass("blocked_worker_input_field_switch_never_commits_old_input_to_new_editor")

            for (action in listOf("空格", "换行", "退格", "符号", "收起键盘")) {
                setup(InputLanguage.KOREAN); type("gkswk"); tap("한/漢")
                await { hanja().candidates.isNotEmpty() }
                if (action == "符号" || action == "收起键盘") {
                    // Toolbar is replaced by candidates, so dispatch the same service
                    // action used by its toolbar button while conversion is open.
                    main {
                        if (action == "符号") service.javaClass.getDeclaredMethod("switchPanel", String::class.java).apply { isAccessible = true }.invoke(service, "symbols")
                        else service.requestHideSelf(0)
                    }
                } else tap(action)
                val expectedText = when (action) { "空格" -> "한자 "; "换行" -> "한자\n"; "退格" -> "한ㅈ"; else -> "한자" }
                await { editor.text.toString() == expectedText && !hanja().active }
            }
            pass("hanja_space_enter_delete_panel_hide_cancel_preserve_korean_input")

            setup(InputLanguage.KOREAN, password = true); choose(InputLanguage.KOREAN); type("gkswk"); tap("한/漢")
            check(main { field("password") == true && !hanja().active && editor.text.toString() == "한자" })
            pass("hanja_actual_password_editor_disables_conversion_after_manual_language_choice")
            setup(InputLanguage.KOREAN, options = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
            check(main { field("privateField") } == true)
            type("gkswk"); tap("한/漢"); await { hanja().candidates.isNotEmpty() }; select("漢字")
            check(main { editor.text.toString() == "漢字" })
            pass("hanja_no_personalized_learning_editor_keeps_offline_conversion")

            // Isolated fixture storage: never alter the IME's active dictionary.
            val fixture = File(test.targetContext.cacheDir, "hanja-validation-0.6.0").apply { mkdirs() }
            val fixtureContext = object : ContextWrapper(test.targetContext) { override fun getNoBackupFilesDir() = fixture }
            HanjaRepository(fixtureContext).use { check(it.lookup("한자").any { c -> c.text == "漢字" }) }
            val checksum = test.targetContext.assets.open("data_info.json").bufferedReader().use {
                org.json.JSONObject(it.readText()).getJSONObject("assets").getString("hanja.db")
            }
            File(fixture, "hanja-${checksum.take(12)}.db").writeText("synthetic damaged dictionary")
            HanjaRepository(fixtureContext).use { check(it.lookup("한자").any { c -> c.text == "漢字" }) }
            pass("hanja_existing_corrupt_copy_hash_checked_and_recovered_from_asset")
            val blocked = File(test.targetContext.cacheDir, "hanja-validation-blocked-0.6.0").apply { writeText("synthetic file") }
            val blockedContext = object : ContextWrapper(test.targetContext) { override fun getNoBackupFilesDir() = blocked }
            check(runCatching { HanjaRepository(blockedContext).close() }.isFailure)
            pass("hanja_unwritable_resource_fixture_fails_without_using_unverified_database")
            main {
                val synthetic = EditText(activity).apply { setText("한자"); setSelection(2) }
                val connection = object : BaseInputConnection(synthetic, true) { override fun getEditable() = synthetic.text }
                var fail = true
                val controller = HanjaController({ connection }, Executor { it.run() }, { it() }, { 1L }, { true },
                    { if (fail) error("Synthetic loader failure") else HanjaLexicon { listOf(Candidate("漢字", it)) } },
                    { connection.finishComposingText() }, { connection.commitText(it, 1) }, {}, {})
                controller.toggle(); check(!controller.active && synthetic.text.toString() == "한자")
                fail = false; controller.toggle(); check(controller.candidates.isNotEmpty())
                controller.select(controller.candidates.first()); check(synthetic.text.toString() == "漢字")
            }
            pass("hanja_loader_failure_retains_source_and_next_request_can_retry")
            return passed
        } finally {
            releaseWorker()
            main { runCatching { editor.setText("") }; activity.finish() }
            saved.forEach { (key, value) -> store.put(key, value) }; store.close()
        }
    }
}
