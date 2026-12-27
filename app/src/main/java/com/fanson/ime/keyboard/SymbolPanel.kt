package com.fanson.ime.keyboard

import android.content.res.ColorStateList
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import com.fanson.ime.engine.Candidate
import android.widget.*

/** Keeps the category rail intact while only replacing the fixed-order grid. */
@android.annotation.SuppressLint("ViewConstructor")
class SymbolPanel(
    private val ui: Ui,
    private val keyHeight: Int,
    private val insert: (String) -> Unit,
    private val loadPhrases: (((List<Candidate>?) -> Unit) -> Unit)?,
    private val insertPhrase: (Candidate) -> Unit
) : LinearLayout(ui.context) {
    private val buttons = linkedMapOf<String, Button>()
    private val grid = GridLayout(context).apply { columnCount = 6; contentDescription = "符号网格" }
    private val gridScroll = scroll("符号列表").apply { addView(grid) }
    var selectedCategory: String = "常用"
        private set

    private var revision = 0

    init {
        orientation = HORIZONTAL
        val rail = ui.column()
        (SymbolCatalog.categories.map { it.name } + "短语").forEach { name ->
            val key = ui.button(name) { selectCategory(name) }.apply {
                isEnabled = name != "短语" || loadPhrases != null
                textSize = 14f
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_selected), ui.round(ui.palette.accent, 8))
                    addState(intArrayOf(android.R.attr.state_pressed), ui.round(ui.palette.background, 8))
                    addState(intArrayOf(), ui.round(ui.palette.key, 8, true))
                }
                setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()), intArrayOf(ui.palette.accentInk, ui.palette.ink)))
            }
            buttons[name] = key
            rail.addView(key, LayoutParams(-1, context.dp(40)).apply { setMargins(context.dp(2), context.dp(2), context.dp(4), context.dp(2)) })
        }
        addView(scroll("符号分类").apply { addView(rail) }, LayoutParams(context.dp(64), -1))
        addView(gridScroll, LayoutParams(0, -1, 1f))
        selectCategory("常用")
    }

    private fun scroll(description: String) = ScrollView(context).apply {
        contentDescription = description
        isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
    }

    private fun selectCategory(name: String) {
        val request = ++revision
        selectedCategory = name
        buttons.forEach { (label, button) -> button.isSelected = label == name }
        if (childCount > 2) removeViewAt(2)
        if (name == "短语") {
            gridScroll.visibility = GONE
            val loading = ui.text("正在读取短语…")
            addView(loading, LayoutParams(0, -1, 1f))
            loadPhrases?.invoke { items ->
                if (request == revision && isAttachedToWindow) {
                    if (items.isNullOrEmpty()) {
                        loading.text = if (items == null) "短语读取失败，请重试" else "暂无短语，请在设置中添加"
                    } else {
                        removeView(loading)
                        addView(phraseList(items, request), LayoutParams(0, -1, 1f))
                    }
                }
            }
            return
        }
        gridScroll.visibility = VISIBLE
        val category = SymbolCatalog.categories.first { it.name == name }
        grid.removeAllViews()
        category.symbols.forEach { symbol ->
            val button = ui.button(symbol) { insert(symbol) }.apply { textSize = if (symbol.length > 3) 14f else 20f }
            grid.addView(button, GridLayout.LayoutParams().apply {
                width = 0; height = context.dp(keyHeight)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(context.dp(2), context.dp(2), context.dp(2), context.dp(2))
            })
        }
        gridScroll.scrollTo(0, 0)
    }

    private fun phraseList(items: List<Candidate>, request: Int) = ListView(context).apply {
        contentDescription = "常用短语列表"
        adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(position: Int) = items[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView as? LinearLayout ?: ui.column().apply {
                    addView(ui.text(""))
                    addView(ui.text("", 12f, ui.palette.muted))
                }
                val item = getItem(position)
                (row.getChildAt(0) as TextView).text = item.text
                (row.getChildAt(1) as TextView).text = item.code
                return row
            }
        }
        setOnItemClickListener { _, _, position, _ ->
            if (isAttachedToWindow && request == revision) insertPhrase(items[position])
        }
    }
}
