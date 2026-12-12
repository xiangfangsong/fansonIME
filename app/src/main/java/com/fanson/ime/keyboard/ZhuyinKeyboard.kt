package com.fanson.ime.keyboard

import android.widget.Button
import android.widget.LinearLayout
import com.fanson.ime.engine.ZhuyinQuery

internal fun addZhuyinRows(
    ui: Ui, parent: LinearLayout, height: Int, delete: Button,
    input: (Char) -> Unit, number: (String) -> Unit
) {
    val rows = listOf("ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦ", "ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ", "ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ", "ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ")
    rows.forEachIndexed { index, symbols ->
        val row = ui.row()
        if (index in 1..2) {
            val inset = ui.context.dp(12)
            row.setPadding(inset, 0, inset, 0)
        }
        symbols.forEachIndexed { column, symbol ->
            val label = symbol.toString()
            val digit = if (index == 0) "1234567890".getOrNull(column)?.toString() else null
            val key = if (digit == null) ui.button(label) { input(symbol) }
            else ui.cornerHintButton(label, digit) { if (it == digit) number(it) else input(symbol) }
            key.apply {
                maxLines = 1
                setPadding(0, if (digit == null) 0 else ui.context.dp(8), 0, 0)
                if (symbol in ZhuyinQuery.TONES) {
                    contentDescription = listOf("一声","二声","三声","四声","轻声")[ZhuyinQuery.TONES.indexOf(symbol)]
                    setTextColor(ui.palette.accent)
                }
                setAutoSizeTextTypeUniformWithConfiguration(13, if (digit == null) 21 else 18, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            ui.addWeighted(row, key, height = height)
        }
        if (index == 3) ui.addWeighted(row, delete, height = height)
        parent.addView(row)
    }
}
