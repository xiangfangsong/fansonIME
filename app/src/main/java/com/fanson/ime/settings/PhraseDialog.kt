package com.fanson.ime.settings

import android.app.Activity
import android.app.AlertDialog
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.EditText
import android.widget.ScrollView
import android.widget.Toast
import com.fanson.ime.data.LocalStore
import com.fanson.ime.data.WubiCodes
import com.fanson.ime.keyboard.Ui
import com.fanson.ime.keyboard.dp

internal class PhraseDialog(private val activity: Activity, ui: Ui, private val store: LocalStore) {
    private val phrase = EditText(activity).apply {
        hint = "要输入的短语（最多 200 字符）"
        isSaveEnabled = false
    }
    private val code = EditText(activity).apply {
        hint = "五笔编码（a-y，1～4 码）"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        isSaveEnabled = false
    }
    private val description = ui.text("输入短语后自动取码，也可手填", 14f)
    private val retry = ui.button("重新取码") { manual = false; refresh() }
    private val valid = Regex("[a-y]{1,4}")
    private val content = ui.column().apply {
        val pad = activity.dp(16)
        setPadding(pad, 0, pad, pad)
        addView(phrase); addView(code); addView(description); addView(retry)
    }
    private val dialog = AlertDialog.Builder(activity).setTitle("添加常用短语")
        .setView(ScrollView(activity).apply { addView(content) })
        .setNegativeButton("取消", null).setPositiveButton("保存", null).create()
    private val save get() = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
    private var manual = false
    private var filling = false
    private var revision = 0
    private var preview: String? = null
    private val calculate = Runnable { calculate(false) }

    fun show() {
        dialog.setOnDismissListener { revision++; content.removeCallbacks(calculate) }
        dialog.show()
        save.isEnabled = false
        save.setOnClickListener { calculate(true) }
        listOf(phrase, code).forEach { field ->
            field.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (filling) return
                    if (field === code) manual = true
                    refresh()
                }
            })
        }
    }

    private fun fill(value: String) {
        filling = true
        try { code.setText(value) } finally { filling = false }
    }

    private fun refresh() {
        revision++
        content.removeCallbacks(calculate)
        save.isEnabled = false
        if (!manual) fill("")
        val length = phrase.text.toString().trim().length
        description.text = when {
            length == 0 -> "输入短语后自动取码，也可手填"
            length > 200 -> "请输入 1～200 字符的短语"
            else -> "正在核对编码…"
        }
        if (length in 1..200) content.postDelayed(calculate, 180)
    }

    private fun calculate(saving: Boolean) {
        val version = ++revision
        val text = phrase.text.toString().trim()
        val typed = code.text.toString().trim().lowercase()
        val useTyped = manual || saving
        save.isEnabled = false
        WubiCodes.queue.execute {
            val suggestion = try { WubiCodes.suggest(activity, text) }
                catch (_: Exception) { WubiCodes.Suggestion(null, "暂时无法取码，请手填编码") }
            val selected = if (useTyped) typed else suggestion.code.orEmpty()
            val check = if (!valid.matches(selected)) null else try {
                WubiCodes.preview(activity, store, selected, text)
            } catch (_: Exception) { "无法核对重码，请确认后保存" }
            activity.runOnUiThread {
                if (version != revision || activity.isDestroyed || !dialog.isShowing) return@runOnUiThread
                if (!useTyped) fill(selected)
                description.text = listOfNotNull(suggestion.message, check ?:
                    if (useTyped) "请输入 1～4 个 a-y 字母" else null).joinToString("\n")
                save.isEnabled = check != null && check != "这条短语已保存"
                if (saving && save.isEnabled && check == preview) {
                    try {
                        store.addPhrase(selected, text)
                        Toast.makeText(activity, "短语已保存", Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                    } catch (_: Exception) { description.text = "保存失败，请重试" }
                }
                preview = check
            }
        }
    }
}
