package com.example.islwordapp.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.sign

/**
 * Draws a letter grid and lets the user drag across a straight line of
 * adjacent cells to select a word. Reports the selected path on release;
 * the caller decides whether it matches a real placed word.
 */
class WordSearchGridView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    constructor(context: Context) : this(context, null)

    var onSelectionFinished: ((List<Pair<Int, Int>>) -> Unit)? = null

    private var grid: WordSearchGrid? = null
    private var foundCells: MutableSet<Pair<Int, Int>> = mutableSetOf()

    private var startCell: Pair<Int, Int>? = null
    private var currentPath: List<Pair<Int, Int>> = emptyList()

    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#33FFFFFF")
    }
    private val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5599CCFF")
    }
    private val foundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5566CC88")
    }

    fun setGrid(newGrid: WordSearchGrid) {
        grid = newGrid
        foundCells = mutableSetOf()
        startCell = null
        currentPath = emptyList()
        invalidate()
    }

    fun markFound(cells: List<Pair<Int, Int>>) {
        foundCells.addAll(cells)
        invalidate()
    }

    private fun cellSize(): Float {
        val g = grid ?: return 0f
        return minOf(width, height).toFloat() / g.size
    }

    private fun cellAt(x: Float, y: Float): Pair<Int, Int>? {
        val g = grid ?: return null
        val size = cellSize()
        if (size <= 0f) return null
        val col = (x / size).toInt()
        val row = (y / size).toInt()
        if (row !in 0 until g.size || col !in 0 until g.size) return null
        return row to col
    }

    /** Straight line from [start] to [end] (horizontal/vertical/diagonal only), inclusive. */
    private fun lineBetween(start: Pair<Int, Int>, end: Pair<Int, Int>): List<Pair<Int, Int>>? {
        val dr = end.first - start.first
        val dc = end.second - start.second
        if (dr == 0 && dc == 0) return listOf(start)
        if (dr != 0 && dc != 0 && abs(dr) != abs(dc)) return null // not a straight line

        val steps = maxOf(abs(dr), abs(dc))
        val stepR = sign(dr.toFloat()).toInt()
        val stepC = sign(dc.toFloat()).toInt()

        return (0..steps).map { i -> start.first + stepR * i to start.second + stepC * i }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = grid ?: return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val cell = cellAt(event.x, event.y) ?: return false
                startCell = cell
                currentPath = listOf(cell)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val start = startCell ?: return false
                val cell = cellAt(event.x, event.y) ?: return true
                val line = lineBetween(start, cell)
                if (line != null) {
                    currentPath = line
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val finished = currentPath
                startCell = null
                currentPath = emptyList()
                invalidate()
                if (finished.size > 1) {
                    onSelectionFinished?.invoke(finished)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = grid ?: return
        val size = cellSize()
        letterPaint.textSize = size * 0.55f

        val pathSet = currentPath.toSet()

        for (row in 0 until g.size) {
            for (col in 0 until g.size) {
                val left = col * size
                val top = row * size
                val cell = row to col

                val paint = when {
                    cell in pathSet -> pathPaint
                    cell in foundCells -> foundPaint
                    else -> cellPaint
                }
                canvas.drawRect(left, top, left + size, top + size, paint)

                canvas.drawText(
                    g.letters[row][col].toString(),
                    left + size / 2f,
                    top + size / 2f - (letterPaint.ascent() + letterPaint.descent()) / 2f,
                    letterPaint
                )
            }
        }
    }
}
