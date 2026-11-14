package com.fanson.ime

import android.app.Activity
import android.app.AlertDialog
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.view.inspector.WindowInspector
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import com.fanson.ime.data.LocalStore
import com.fanson.ime.data.PinyinRepository
import com.fanson.ime.engine.Candidate
import com.fanson.ime.keyboard.*
import com.fanson.ime.settings.MainActivity
import org.json.JSONObject
import java.io.File

/** Fixed public dictionary probes and synthetic fixtures, only on the isolated test emulator. */
object CandidatePerformanceChecks {
    private fun views(root: View): List<View> = listOf(root) + if (root is ViewGroup)
        (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun windows() = WindowInspector.getGlobalWindowViews().flatMap(::views)
    private fun visible(view: View) = view.isShown && view.windowVisibility == View.VISIBLE && view.getGlobalVisibleRect(Rect())
    private fun await(test: Instrumentation, ready: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < end) {
            var result = false
            test.runOnMainSync { result = ready() }
            if (result) return
            SystemClock.sleep(40)
        }
        error("Candidate performance UI condition timed out")
    }
    fun run(test: Instrumentation): List<String> {
        val passed = mutableListOf<String>()
        fun mark(name: String) {
            passed += name
            test.sendStatus(0, Bundle().apply { putString("candidate_check", name) })
        }
        val context = test.targetContext
        val report = JSONObject().put("environment", "API31 debug emulator; fixed public/synthetic data; UI construction/measurement only; not phone latency")
        val probes = PinyinRepository(context).use { dictionary ->
            listOf("zhi", "shi", "qi", "wei").associateWith { dictionary.lookup(it) }.also {
                check(it.values.map(List<Candidate>::size) == listOf(604, 404, 536, 434))
                check(dictionary.lookup("pinyi").any { row -> row.text == "拼音" && !row.exact })
            }
        }
        mark("candidate_original_dictionary_counts_and_prefix_completion_unchanged")
        test.runOnMainSync {
            val ui = Ui(context, Palette.of(context, "light"))
            for ((code, rows) in probes) {
                fun measure(strip: CandidateStrip) {
                    strip.measure(View.MeasureSpec.makeMeasureSpec(context.dp(320), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(context.dp(44), View.MeasureSpec.EXACTLY))
                    strip.layout(0, 0, strip.measuredWidth, strip.measuredHeight)
                }
                fun samples(operation: () -> Unit): JSONObject {
                    repeat(2) { operation() }
                    val times = List(5) { val start = System.nanoTime(); operation(); (System.nanoTime() - start) / 1e6 }.sorted()
                    return JSONObject().put("median_ms", times[2]).put("max_ms", times.last())
                }
                val baseline = samples {
                    // Reproduce the old full-control strategy, not a benchmark of a historical APK.
                    val container = FrameLayout(context)
                    rows.forEach { candidate ->
                        val button = candidateButton(ui, candidate, false) {}
                        container.addView(button)
                        button.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(context.dp(44), View.MeasureSpec.EXACTLY))
                    }
                    check(container.childCount == rows.size)
                }
                val optimized = samples {
                    val strip = CandidateStrip(ui, {}, {}, {}, {})
                    strip.submit(rows, false, "", "拼音：$code"); measure(strip)
                    check(strip.visibleCandidateCount in 1..10 && strip.childCount <= 12)
                }
                val strip = CandidateStrip(ui, {}, {}, {}, {})
                strip.submit(rows, false, "", "拼音：$code"); measure(strip)
                val buttons = views(strip).filterIsInstance<Button>().filter { it.tag is Candidate }
                strip.submit(rows, true, "", "拼音：$code"); measure(strip)
                check(views(strip).filterIsInstance<Button>().filter { it.tag is Candidate } == buttons)
                check(views(strip).filterIsInstance<Button>().any { it.contentDescription == "收起候选" })
                check(views(strip).filterIsInstance<Button>().first { it.contentDescription == "收起候选" }.tooltipText == "收起候选")
                report.put(code, JSONObject().put("total_candidates", rows.size).put("visible_buttons", buttons.size)
                    .put("old_strategy_all_buttons", baseline).put("new_visible_strip", optimized))
            }
        }
        mark("candidate_strip_only_builds_visible_buttons_and_reuses_them_on_expand")

        val activity = test.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        test.waitForIdleSync()
        try {
            var list: ExpandedCandidateList? = null
            var dialog: AlertDialog? = null
            var selected: Candidate? = null
            val synthetic = List(125) { Candidate("合成候选$it", "aa") }
            fun open(rows: List<Candidate>, readings: Boolean = false) {
                test.runOnMainSync {
                    val ui = Ui(activity, Palette.of(activity, "light"))
                    val next = ExpandedCandidateList(ui, rows, readings) { selected = it }
                    list = next
                    val frame = FrameLayout(activity).apply { addView(next, ViewGroup.LayoutParams(-1, context.dp(224))) }
                    dialog = AlertDialog.Builder(activity).setTitle("合成候选回归").setView(frame).setNegativeButton("关闭", null).show()
                }
                await(test) { list!!.childCount >= minOf(3, (rows.size + list!!.columnCount - 1) / list!!.columnCount) }
            }
            open(synthetic)
            var allocated = 0
            test.runOnMainSync {
                check(list!!.loadedCandidateCount == 40 && list!!.totalCandidateCount == 125)
                allocated = views(list!!).filterIsInstance<Button>().size
                check(allocated in 9..24)
                list!!.setSelectionFromTop(9, -17)
            }
            await(test) { list!!.loadedCandidateCount == 80 }
            test.runOnMainSync {
                check(list!!.firstVisiblePosition == 9 && list!!.getChildAt(0).top == list!!.paddingTop - 17) {
                    "Synthetic scroll anchor: row=${list!!.firstVisiblePosition}, top=${list!!.getChildAt(0).top}, padding=${list!!.paddingTop}"
                }
                check(views(list!!).filterIsInstance<Button>().size <= 24)
            }
            mark("candidate_expanded_first40_then80_preserves_scroll_anchor_and_bounds_controls")
            while (list!!.loadedCandidateCount < 125) {
                val before = list!!.loadedCandidateCount
                await(test) {
                    if (list!!.loadedCandidateCount == before) list!!.scrollListBy(context.dp(180))
                    list!!.loadedCandidateCount > before
                }
                check(list!!.loadedCandidateCount <= minOf(125, before + 40))
            }
            test.runOnMainSync { list!!.setSelection(41) }
            await(test) { views(list!!).filterIsInstance<Button>().any { it.tag === synthetic.last() && visible(it) } }
            test.runOnMainSync {
                check(list!!.loadedCandidateCount == 125)
                views(list!!).filterIsInstance<Button>().first { it.tag === synthetic.last() }.performClick()
                check(selected === synthetic.last())
                list!!.setSelection(0)
            }
            await(test) { list!!.firstVisiblePosition == 0 }
            test.runOnMainSync {
                views(list!!).filterIsInstance<Button>().first { it.tag === synthetic.first() }.performClick()
                check(selected === synthetic.first())
                check(views(list!!).filterIsInstance<Button>().size <= 24)
                dialog!!.dismiss()
            }
            mark("candidate_all_pages_reachable_tail_selection_and_recycled_rows_bind_correct_candidates")
            open(synthetic)
            val oldList = list!!
            test.runOnMainSync {
                selected = null
                val oldButton = views(oldList).filterIsInstance<Button>().first()
                repeat(3) { oldList.scrollListBy(context.dp(224)) }
                check(oldList.firstVisiblePosition + oldList.childCount >= oldList.adapter.count - 2)
                dialog!!.dismiss()
                oldButton.performClick()
                check(selected == null)
            }
            val stoppedAt = oldList.loadedCandidateCount
            test.waitForIdleSync(); SystemClock.sleep(100)
            check(oldList.loadedCandidateCount == stoppedAt)
            open(List(3) { Candidate("新快照$it", "b") })
            test.runOnMainSync {
                check(list!!.totalCandidateCount == 3 && list!!.loadedCandidateCount == 3)
                check(views(list!!).filterIsInstance<Button>().all { (it.tag as? Candidate)?.code == "b" })
                dialog!!.dismiss()
            }
            mark("candidate_detached_load_is_cancelled_and_new_snapshot_has_no_old_rows")
            open(List(85) { Candidate("合成读音$it", "a", reading = "first / second / third / fourth / fifth") }, true)
            test.runOnMainSync {
                check(list!!.columnCount == 2 && list!!.loadedCandidateCount == 40)
                check(views(list!!).filterIsInstance<android.widget.HorizontalScrollView>().isNotEmpty())
                check(views(list!!).filterIsInstance<Button>().all { it.maxLines == 2 && it.ellipsize == null })
                dialog!!.dismiss()
            }
            mark("candidate_reading_two_columns_keep_full_horizontal_polyphones")
            report.put("synthetic_expanded", JSONObject().put("total", 125).put("initial_available", 40).put("attached_buttons", allocated))
            actualInput(test, activity, probes)
            mark("candidate_real_pinyin_hot_syllables_expand_scroll_select_after40_and_prefix_completion")
            mark("candidate_pending_chinese_query_closes_stale_expansion_without_losing_input")
            renderIcon(test)
            mark("candidate_offline_keyboard_icon_adaptive_and_vector_preview_rendered")
        } finally { test.runOnMainSync { activity.finish() }; test.waitForIdleSync() }
        val directory = File(context.externalCacheDir, "qa").apply { mkdirs() }
        File(directory, "candidate-performance-0.5.2.json").writeText(report.toString(2))
        return passed
    }
    private fun actualInput(test: Instrumentation, activity: Activity, probes: Map<String, List<Candidate>>) {
        val context = test.targetContext
        val manager = context.getSystemService(InputMethodManager::class.java)
        var editor: EditText? = null
        test.runOnMainSync { editor = views(activity.window.decorView).filterIsInstance<EditText>().first() }
        val previous = LocalStore(context).use { store -> store.get("input_language", "wubi86").also { store.put("input_language", "pinyin") } }
        fun reset(spaceLabel: String = "␣ 全拼26键") {
            test.runOnMainSync {
                manager.hideSoftInputFromWindow(editor!!.windowToken, 0)
                editor!!.setText(""); editor!!.requestFocus()
            }
            // A same-language restart has no changed label to serve as a session barrier.
            await(test) { windows().filterIsInstance<Button>().none { visible(it) && it.contentDescription == "切换语言" } }
            await(test) { editor!!.hasFocus() && editor!!.hasWindowFocus() && manager.isActive(editor) }
            test.runOnMainSync {
                manager.restartInput(editor)
                manager.showSoftInput(editor, InputMethodManager.SHOW_FORCED)
            }
            await(test) {
                windows().filterIsInstance<Button>().any { visible(it) && it.text.toString() == spaceLabel } &&
                    windows().filterIsInstance<Button>().any { visible(it) && it.contentDescription == "切换语言" && it.isEnabled }
            }
        }
        fun click(label: String) {
            await(test) { windows().filterIsInstance<Button>().any { visible(it) && (it.text.toString() == label || it.contentDescription?.toString() == label) } }
            test.runOnMainSync { windows().filterIsInstance<Button>().first { visible(it) && (it.text.toString() == label || it.contentDescription?.toString() == label) }.performClick() }
        }
        fun type(code: String) {
            for (index in code.indices) {
                click(code[index].toString())
                await(test) { windows().filterIsInstance<CandidateStrip>().any { visible(it) && it.composingLabel.text.toString() == "拼音：${code.take(index + 1)}" } }
            }
        }
        try {
            for ((code, candidates) in probes) {
                reset(); type(code)
                test.runOnMainSync { check(windows().filterIsInstance<CandidateStrip>().first { visible(it) }.childCount <= 12) }
                click("展开候选")
                await(test) { windows().filterIsInstance<ExpandedCandidateList>().any { visible(it) && it.loadedCandidateCount == 40 } }
                val list = windows().filterIsInstance<ExpandedCandidateList>().first { visible(it) }
                check(list.totalCandidateCount == candidates.size)
                test.runOnMainSync { list.setSelection(12) }
                await(test) { list.loadedCandidateCount == 80 }
                val target = candidates[60]
                test.runOnMainSync { list.setSelection(20) }
                await(test) { views(list).filterIsInstance<Button>().any { (it.tag as? Candidate)?.text == target.text && visible(it) } }
                test.runOnMainSync { views(list).filterIsInstance<Button>().first { (it.tag as? Candidate)?.text == target.text }.performClick() }
                await(test) { editor!!.text.toString() == target.text }
            }
            reset(); type("pinyi")
            await(test) { windows().filterIsInstance<Button>().any { visible(it) && (it.tag as? Candidate)?.text == "拼音" } }
            reset(); type("zhi"); click("展开候选")
            await(test) { windows().filterIsInstance<ExpandedCandidateList>().any { visible(it) && it.childCount > 0 } }
            SystemClock.sleep(220)
            test.uiAutomation.takeScreenshot()?.let { bitmap ->
                val directory = File(context.externalCacheDir, "qa").apply { mkdirs() }
                File(directory, "61-pinyin-recycled-candidates-0.5.2.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            click("收起候选"); click("a")
            await(test) {
                windows().none { it is ExpandedCandidateList && visible(it) } &&
                    windows().filterIsInstance<CandidateStrip>().any { visible(it) && it.composingLabel.text.toString() == "拼音：zhia" }
            }
            for ((language, prefix, suffix) in listOf(Triple("pinyin", "zh", "i"), Triple("wubi86", "w", "q"))) {
                LocalStore(context).use { it.put("input_language", language) }
                val heading = if (language == "pinyin") "拼音：" else "编码："
                reset(if (language == "pinyin") "␣ 全拼26键" else "␣ 五笔86")
                for (index in prefix.indices) {
                    click(prefix[index].toString())
                    await(test) { windows().filterIsInstance<CandidateStrip>().any { visible(it) && it.composingLabel.text.toString() == heading + prefix.take(index + 1) } }
                }
                var stale: ExpandedCandidateList? = null
                await(test) { windows().filterIsInstance<Button>().any { visible(it) && it.contentDescription == "展开候选" } }
                // Both clicks happen in one main-thread turn; worker publication must follow.
                test.runOnMainSync {
                    val key = requireNotNull(windows().filterIsInstance<Button>().firstOrNull { visible(it) && (it.tag == suffix || it.contentDescription?.toString() == suffix) }) { "Synthetic letter unavailable" }
                    val expand = requireNotNull(windows().filterIsInstance<Button>().firstOrNull { visible(it) && it.contentDescription == "展开候选" }) { "Synthetic expansion unavailable" }
                    key.performClick(); expand.performClick()
                    stale = requireNotNull(windows().filterIsInstance<ExpandedCandidateList>().firstOrNull { it.isAttachedToWindow }) { "Synthetic old list unavailable" }
                }
                await(test) {
                    windows().filterIsInstance<CandidateStrip>().any { visible(it) && it.composingLabel.text.toString() == heading + prefix + suffix }
                }
                var stillAttached = false
                test.runOnMainSync { stillAttached = stale!!.isAttachedToWindow }
                test.sendStatus(0, Bundle().apply { putBoolean("old_expansion_attached_after_new_result", stillAttached) })
                await(test) { windows().none { it is ExpandedCandidateList && visible(it) } }
                test.runOnMainSync { check(stale?.isAttachedToWindow == false && editor!!.text.isEmpty()) }
            }
        } finally {
            LocalStore(context).use { it.put("input_language", previous) }
            test.runOnMainSync { manager.hideSoftInputFromWindow(editor!!.windowToken, 0); editor!!.setText("") }
        }
    }
    private fun renderIcon(test: Instrumentation) {
        val context = test.targetContext
        test.runOnMainSync {
            val icon = context.packageManager.getApplicationIcon(context.packageName)
            check(icon is AdaptiveIconDrawable)
            val bitmap = Bitmap.createBitmap(1000, 420, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap); canvas.drawColor(Color.rgb(238, 244, 241))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 55, 43); textSize = 22f }
            val sizes = listOf(240, 128, 64, 48)
            var x = 30
            for (size in sizes) {
                icon.setBounds(x, 40, x + size, 40 + size); icon.draw(canvas)
                canvas.drawText("$size px", x.toFloat(), 320f, paint); x += size + 35
            }
            val fallback = context.getDrawable(R.drawable.ic_launcher)!!
            fallback.setBounds(660, 40, 724, 104); fallback.draw(canvas)
            canvas.drawText("Legacy", 650f, 320f, paint)
            val monochrome = context.getDrawable(R.drawable.ic_launcher_monochrome)!!
            canvas.drawRect(780f, 40f, 972f, 232f, Paint().apply { color = Color.rgb(36, 119, 107) })
            monochrome.setBounds(780, 40, 972, 232); monochrome.draw(canvas)
            canvas.drawText("Monochrome", 780f, 320f, paint)
            val directory = File(context.externalCacheDir, "qa").apply { mkdirs() }
            File(directory, "60-offline-keyboard-icon-0.5.2.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
