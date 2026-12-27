package com.fanson.ime.keyboard

import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import com.fanson.ime.engine.Candidate

/** Stable native scrolling/recycling. A page opens 40 entries, not 40 new Buttons. */
@android.annotation.SuppressLint("ViewConstructor")
class ExpandedCandidateList(
    private val ui: Ui,
    candidates: List<Candidate>,
    private val readings: Boolean,
    private val lookup: ((View, Candidate) -> Unit)? = null,
    private val select: (Candidate) -> Unit
) : ListView(ui.context) {
    private val snapshot = candidates.toList()
    private val pages = CandidatePages(snapshot.size, if (readings) 2 else 3)
    val loadedCandidateCount get() = pages.loaded
    val totalCandidateCount get() = snapshot.size
    val columnCount get() = pages.columns
    private var loadPending = false
    private var active = false
    private val cells = object : BaseAdapter() {
        override fun getCount() = pages.rows
        override fun getItem(position: Int) = position
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = true
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as? LinearLayout ?: createRow()
            for (column in 0 until pages.columns) {
                val cell = row.getChildAt(column)
                val button = if (cell is HorizontalScrollView) cell.getChildAt(0) as Button else cell as Button
                val index = pages.index(position, column)
                cell.visibility = if (index == null) INVISIBLE else VISIBLE
                cell.isEnabled = index != null
                if (index == null) { button.tag = null; button.isEnabled = false }
                else {
                    if (button.tag !== snapshot[index]) {
                        button.bindCandidate(ui, snapshot[index], readings)
                        if (!readings) { button.textSize = 16f; button.setPadding(context.dp(3), 0, context.dp(3), 0) }
                        if (cell is HorizontalScrollView) cell.scrollTo(0, 0)
                    }
                    button.isEnabled = true
                }
            }
            return row
        }
    }
    private val loadNext = Runnable {
        loadPending = false
        if (active && isAttachedToWindow && pages.append()) cells.notifyDataSetChanged()
    }

    init {
        contentDescription = "展开候选列表"
        divider = null; dividerHeight = 0
        setSelector(android.R.color.transparent)
        setItemsCanFocus(true)
        isVerticalScrollBarEnabled = true
        overScrollMode = OVER_SCROLL_NEVER
        adapter = cells
        setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, state: Int) = Unit
            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                if (active && visible > 0 && first + visible >= total - 2 && pages.hasMore && !loadPending) {
                    loadPending = true
                    postOnAnimation(loadNext)
                }
            }
        })
    }
    private fun createRow(): LinearLayout = ui.row().apply {
        layoutParams = AbsListView.LayoutParams(-1, context.dp(56))
        repeat(pages.columns) {
            val button = candidateButton(ui, Candidate("", ""), readings) {}
            button.enableCodeLookup(lookup)
            button.setOnClickListener { view -> if (active) (view.tag as? Candidate)?.let(select) }
            val cell = if (readings) HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false; isFillViewport = true
                addView(button, ViewGroup.LayoutParams(-2, -1))
            } else button
            addView(cell, LinearLayout.LayoutParams(0, context.dp(52), 1f).apply { setMargins(context.dp(2), context.dp(2), context.dp(2), context.dp(2)) })
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); active = true }
    /** A newer engine result can invalidate this snapshot before its container is rebuilt. */
    fun invalidateSnapshot() {
        active = false; loadPending = false; removeCallbacks(loadNext)
    }
    override fun onDetachedFromWindow() {
        invalidateSnapshot()
        super.onDetachedFromWindow()
    }
}
