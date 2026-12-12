package com.fanson.ime.handwriting

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupMenu
import com.fanson.ime.R
import com.fanson.ime.keyboard.Ui
import com.fanson.ime.keyboard.dp
import kotlin.math.abs
import kotlin.math.min

@SuppressLint("ViewConstructor") // Created in code with the active pen session.
class HandwritingBoard(private val ui: Ui, private val ink: HandwritingController, private val canWrite: () -> Boolean) : View(ui.context) {
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ui.palette.muted
        alpha = 85
        strokeWidth = context.dp(1).toFloat()
        pathEffect = DashPathEffect(floatArrayOf(context.dp(5).toFloat(), context.dp(6).toFloat()), 0f)
    }
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ui.palette.ink
        style = Paint.Style.STROKE
        strokeWidth = context.dp(3).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val incoming = mutableListOf<InkPoint>()
    private var pointer = MotionEvent.INVALID_POINTER_ID

    init {
        background = ui.round(ui.palette.surface, 12, true)
        contentDescription = "中文手写板"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isSaveEnabled = false
    }

    private val unit get() = min(width, height).coerceAtLeast(1).toFloat()

    override fun onDraw(canvas: Canvas) {
        val inset = context.dp(10).toFloat()
        canvas.drawLine(inset, height / 2f, width - inset, height / 2f, guide)
        canvas.drawLine(width / 2f, inset, width / 2f, height - inset, guide)
        for (stroke in ink.strokes) drawStroke(canvas, stroke)
        drawStroke(canvas, incoming)
    }

    private fun drawStroke(canvas: Canvas, stroke: List<InkPoint>) {
        if (stroke.isEmpty()) return
        val first = stroke.first()
        val size = unit
        val cx = width / 2f
        val cy = height / 2f
        if (stroke.size == 1) {
            canvas.drawPoint(cx + first.x * size, cy + first.y * size, brush)
        } else {
            path.rewind()
            path.moveTo(cx + first.x * size, cy + first.y * size)
            for (i in 1 until stroke.size) path.lineTo(cx + stroke[i].x * size, cy + stroke[i].y * size)
            canvas.drawPath(path, brush)
        }
    }

    private fun append(x: Float, y: Float, last: Boolean = false) {
        val point = InkPoint((x.coerceIn(0f, width.toFloat()) - width / 2f) / unit,
            (y.coerceIn(0f, height.toFloat()) - height / 2f) / unit)
        val previous = incoming.lastOrNull()
        if (previous != null && abs(point.x - previous.x) + abs(point.y - previous.y) < 0.002f) return
        if (incoming.size < 512) incoming.add(point)
        else if (last) incoming[incoming.lastIndex] = point
    }

    @SuppressLint("ClickableViewAccessibility") // The board consumes paths. Selection and controls use accessible buttons.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!canWrite() || !ink.startStroke()) return false
                pointer = event.getPointerId(0)
                parent?.requestDisallowInterceptTouchEvent(true)
                append(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index >= 0) {
                    for (i in 0 until event.historySize) append(event.getHistoricalX(index, i), event.getHistoricalY(index, i))
                    append(event.getX(index), event.getY(index))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) == pointer) {
                    append(event.getX(index), event.getY(index), last = true)
                    val stroke = incoming.toList()
                    endGesture()
                    ink.finishStroke(stroke)
                }
            }
            MotionEvent.ACTION_CANCEL -> cancelGesture()
        }
        invalidate()
        return true
    }

    private fun endGesture() {
        pointer = MotionEvent.INVALID_POINTER_ID
        incoming.clear()
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    internal fun cancelGesture() {
        if (pointer == MotionEvent.INVALID_POINTER_ID) return
        endGesture()
        ink.cancelStroke()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelGesture()
        super.onDetachedFromWindow()
    }
}

fun addHandwritingKeyboard(
    ui: Ui, container: LinearLayout, keyHeight: Int, ink: HandwritingController,
    canWrite: () -> Boolean, setOutput: (HandwritingOutput) -> Unit,
    space: () -> Unit, delete: Button, enter: Button
): HandwritingBoard {
    val board = HandwritingBoard(ui, ink, canWrite)
    container.addView(board, LinearLayout.LayoutParams(-1, ui.context.dp(keyHeight * 4)).apply {
        setMargins(ui.context.dp(2), ui.context.dp(2), ui.context.dp(2), ui.context.dp(2))
    })
    val row = ui.row()
    lateinit var mode: Button
    fun updateMode() {
        mode.text = ink.output.label
        mode.contentDescription = "手写输出模式，${ink.output.label}"
    }
    mode = ui.button(ink.output.label, true) {
        PopupMenu(ui.context, mode).apply {
            HandwritingOutput.entries.forEach { item ->
                menu.add(0, item.ordinal, item.ordinal, item.label).apply { isCheckable = true; isChecked = item == ink.output }
            }
            menu.setGroupCheckable(0, true, true)
            setOnMenuItemClickListener { item ->
                dismiss()
                setOutput(HandwritingOutput.entries[item.itemId])
                updateMode()
                true
            }
            show()
        }
    }.apply { textSize = 14f; isSingleLine = true; setPadding(0, 0, 0, 0) }
    updateMode()
    ui.addWeighted(row, mode, 1.25f, keyHeight)
    ui.addWeighted(row, ui.iconButton(R.drawable.ic_undo_stroke, "撤一笔") {
        board.cancelGesture(); ink.undo(); board.invalidate()
    }, height = keyHeight)
    ui.addWeighted(row, ui.iconButton(R.drawable.ic_clear_ink, "清空笔迹") {
        board.cancelGesture(); ink.clear(); board.invalidate()
    }, height = keyHeight)
    ui.addWeighted(row, ui.iconButton(R.drawable.ic_space, "空格", action = space), height = keyHeight)
    ui.addWeighted(row, delete, height = keyHeight)
    ui.addWeighted(row, enter, height = keyHeight)
    container.addView(row)
    return board
}
